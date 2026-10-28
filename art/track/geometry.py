"""TR-1 履带原创几何（轻型 / 重型，R1 仿 M1 艾布拉姆斯），模型空间、像素单位。

坐标：原点 = 方块底面中心，y 向上，车头 = −Z，外侧 = +X（按右侧履带做；左侧由渲染器绕 Y 转 180°，姿态里 z 取反）；16 px = 1 格。
- 模块式：一格一个接地点；同朝向同侧排成一排连成一条履带。格的种类（按车头方向，与左右无关）：
  中间格 = 双负重轮 + 下段 / 上段履带板；**车头那一格 = 抬高的诱导轮**，**车尾那一格 = 抬高的带齿主动轮**（艾布拉姆斯后驱），
  两端的履带从下段斜着包上去；单独一格 = 主动轮外包一整圈履带。
- 静态方块模型（区块渲染）：内侧安装板（内侧面画传动轴孔）+ 外侧装甲侧裙 + 顶上挡泥板；侧裙盖住上段履带和负重轮上半，
  车头格的侧裙前下角斜切、车尾格的侧裙只留前面一截（露出主动轮）。
- 活动件（GeckoLib，骨骼名是代码契约，见 client.TrackRenderer / vehicle.wheel.TrackPose）：
  road（双负重轮 + 轮毂贴花 + 轮轴，posY = 减震，按地速滚转）、idler（诱导轮，静止位在 z −16，posZ +16 放到本格）、
  sprocket（主动轮 + 齿，静止位在 z +16，posZ −16；单独一格还要 posY）、link0..N−1（履带板池：每块按本格的履带路径放到
  弧长位置，posY / posZ 相对静止位 + rotX = 切线角）。
- 履带路径（右侧坐标，前进时履带沿路径方向走）：中间格下段 +z、上段 −z；车头格从上段入口绕诱导轮前沿下到斜段、出口在下段格界；
  车尾格从下段格界入口斜上主动轮、绕后沿上去、上段出口。下段相位在每个格界连续（各格同一个 p），上段格界藏在侧裙后面。
- 物理尺寸来自 WheelKind.TRACK_*（接地半径、主动轮半径、行程、下沉比例、挂点）与 CarTireMount，测试核对。
"""
import math

PX = 16.0
HUB_Y = 2.0        # 静载负重轮心高（方块底上 2 px）
TEX = 64           # 贴图边长（R2：每模型像素 1 个贴图像素，同 MC / 迷彩面包现代战争模组的密度）
DENS = 1.0
ZF_DISC = 0.04     # 多边形各块侧面逐块错开
LINK_PITCH = 4.0
P0 = 2.0           # 行驶距离 0 时下段履带板中心 z = −6, −2, 2, 6
SHOE_HALF = 1.6    # 履带板半长（节距 4，缝 0.8）
CONN = (1.25, 2.75, 0.5)   # 端连接器：z 范围（跨到下一块）、伸出履带边 px
AXLE_R = 1.0
GAP = 0.75         # 双轮中间缝半宽（导向齿走这里）
HORN_HALF = 0.6
SKIRT = (6.0, 8.0, 3.0)    # 侧裙 x 范围、下沿 y
FENDER_Y = 15.0
REST_Z = 16.0      # 诱导轮 / 主动轮静止位离本格中心
REAR_SKIRT_Z = -4.0   # 车尾格侧裙只留前面一截（到 z −4，露出主动轮）
BEVEL_Z = -4.0        # 车头格侧裙下半截从这里开始，前面是 45° 斜切
# TR-3 扭杆悬挂（艾布拉姆斯式）：每个负重轮一根拖曳摆臂，枢轴在轮子前面（arm_len 远、整根臂在本格里，相邻格的臂碰不上；液气升降时
# 枢轴随支柱一起平移、摆臂只随减震摆；
# 比静载轮心低 −arm_dy：压到底时枢轴 + 端头仍在下段履带上面）；
# 诱导轮另有一根曲柄臂，枢轴在诱导轮后面（idler_pivot = (往后, 比诱导轮心高)；按环带余量扫出来的，轻型马克外形下只剩 0.1 px），装在可调的诱导轮座上：随扳手 / 界面的 dy dz 与液气升降
# 一起挪，曲柄只随减震摆（船体固定的枢轴在液气 + 减震 11 px 的范围里出不了环带）。枢轴处是扭杆端头（八角，随臂转），臂在安装板外侧面与内侧轮片之间。
ARM_X = (0.6, 1.4)    # 摆臂 x（相对安装板外侧面；内侧轮片从 +1.5 开始）
BOOM_X = (-2.6, -0.6) # 诱导轮内侧撑臂 x（相对安装板外侧面，在履带内侧：诱导轮挪出方块时看得见，默认位置藏在安装板里）
BOOM_Z = 6.5          # 撑臂枢轴在车头格前沿往里 1.5 px（船体固定，撑臂转到指向诱导轮心并拉伸）
BOOM_HALF = 1.0
ARM_HALF = 0.75       # 摆臂半厚（y）
TBAR_R = 1.2          # 扭杆端头外接圆

KINDS = {
    "light": {"id": "track_l", "block": "track_light", "radius": 7.0 / 16, "travel": 0.30, "sag": 0.35, "lat_grip": 0.6,
              "belt": 2.0, "x0": -3.0, "x1": 5.0, "plate": -4.0, "top_y": 11.0, "idler_rho": 6.0, "teeth": 10,
              "horn": 1.5, "tooth": 1.4, "item_scale": 0.9, "arm_len": 6.5, "arm_dy": -0.3, "idler_pivot": (4.0, -0.5)},
    "heavy": {"id": "track_h", "block": "track_heavy", "radius": 10.0 / 16, "travel": 0.40, "sag": 0.35, "lat_grip": 0.6,
              "belt": 3.0, "x0": -5.0, "x1": 5.0, "plate": -6.0, "top_y": 12.7, "idler_rho": 8.5, "teeth": 14,
              "horn": 2.0, "tooth": 1.8, "item_scale": 0.66, "arm_len": 6.5, "arm_dy": -3.0, "idler_pivot": (4.0, -0.5)},
}
MID, FRONT_END, REAR_END, SINGLE = 0, 1, 2, 3
FACES = ("north", "south", "east", "west", "up", "down")


# ---------------- 尺寸 ----------------

def r_px(kind):
    return KINDS[kind]["radius"] * PX


def belt(kind):
    return KINDS[kind]["belt"]


def road_r(kind):
    """负重轮半径 px（16 边形外接圆，转到哪都不压进履带板）。"""
    return r_px(kind) - belt(kind)


def x_c(kind):
    k = KINDS[kind]
    return (k["x0"] + k["x1"]) / 2.0


def anchor_side(kind):
    return x_c(kind) / PX


def anchor_y(kind):
    k = KINDS[kind]
    return HUB_Y / PX + k["travel"] * (1.0 - k["sag"])


def static_comp(kind):
    k = KINDS[kind]
    return k["sag"] * k["travel"]


def y_b0(kind):
    """下段履带中心线（静载）。"""
    return HUB_Y - r_px(kind) + belt(kind) / 2.0


def sprocket_rho(kind):
    """主动轮节圆（履带中心线）半径 px：齿数 × 节距 / 2π（一圈正好整数块履带板）。= WheelKind.driveRadius × 16。"""
    return KINDS[kind]["teeth"] * LINK_PITCH / (2.0 * math.pi)


def drive_radius(kind):
    return sprocket_rho(kind) / PX


def idler_y(kind):
    k = KINDS[kind]
    return k["top_y"] - k["idler_rho"]


def sprocket_y(kind):
    return KINDS[kind]["top_y"] - sprocket_rho(kind)


def discs(kind):
    """双轮两片的 x 范围（内片、外片），中间留导向齿的缝。"""
    k = KINDS[kind]
    c = x_c(kind)
    return (k["x0"] + 0.5, c - GAP), (c + GAP, k["x1"] - 0.5)


def susp_max(kind):
    """减震画面上限 px：TR-3 = 整个物理行程（原来 0.75 行程，压到底时画面比物理低、陷进障碍）；负重轮顶上的履带顶到挡泥板时截住
    （road_fender_max：只有重型压到最底那 1.8 px）。"""
    k = KINDS[kind]
    return min((k["travel"] - static_comp(kind)) * PX, road_fender_max(kind))


def road_fender_max(kind):
    """负重轮往上顶到它上面那段履带（外表面 + 连接器在弧上翘起的角，同 fender_dy_max）离挡泥板 0.05 px 时的减震 px。"""
    h = contact_r(kind) + belt(kind) / 2.0 + 0.25
    return FENDER_Y - 0.05 - HUB_Y - math.sqrt(h * h + CONN[1] * CONN[1])


def hydro_max(kind):
    """TR-3 液气悬挂最大升高 m（TrackPose.hydroMax）：轻 6 px、重 8 px。"""
    return (8.0 if kind == "heavy" else 6.0) / PX


def lift_px(kind, compression, hydro=0.0):
    """本格轮心画面相对静载位上移 px = 减震 − 液气升高 × 16（TrackPose.lift）。"""
    h = max(0.0, min(hydro_max(kind), hydro))
    return susp_px(kind, compression) - h * PX


def susp_px(kind, compression):
    sc = static_comp(kind)
    return max(-sc * PX, min(susp_max(kind), (compression - sc) * PX))


# ---------------- 端轮可调 + 整圈履带（TR-2；vehicle/wheel/TrackLoop.java / TrackPose.java 同式） ----------------

END_DY = (-2, 32)    # 端轮（车头格诱导轮 / 车尾格主动轮）上下可调 px，正 = 向上（扳手，同挂架武器的微调）
END_DZ = (0, 24)     # 前后可调 px，正 = 向排外（诱导轮往前、主动轮往后）；不许往里收（重型两格时诱导轮会碰主动轮）
LINK_MIN = 6
EPS = 1e-9
TWO_PI = 2.0 * math.pi
CLIMB_GAIN, CLIMB_MAX = 0.9, 2.0
# 扳手点外侧面循环的预设 (dy, dz)：默认（R2 艾布拉姆斯）/ 前伸（诱导轮前移，端格也有负重轮）/ 马克（一战菱形，两头高翘）
PRESETS = {"light": ((0, 0), (2, 11), (24, 22)), "heavy": ((0, 0), (0, 15), (22, 20))}


def cell_type(front, back):
    """front / back：前 / 后一格是同一条履带（方块状态 front / back）。"""
    if front and back:
        return MID
    if back:
        return FRONT_END
    if front:
        return REAR_END
    return SINGLE


def contact_r(kind):
    """负重轮外包的履带中心线半径 px（接地圆半径；端格在格界处的接地圆同半径，不画轮子）。"""
    return r_px(kind) - belt(kind) / 2.0


def single_centre(kind, u):
    """单独一格：主动轮外包一圈，圈底贴地（随减震），圈顶不碰挡泥板（压到底时整圈封顶）。"""
    rho = sprocket_rho(kind)
    return min(y_b0(kind) + u + rho, FENDER_Y - 0.8 - belt(kind) / 2.0 - rho)


def clamp_end(dy, dz):
    return max(END_DY[0], min(END_DY[1], int(dy))), max(END_DZ[0], min(END_DZ[1], int(dz)))


def fender_dy_max(kind):
    """装着侧裙 / 挡泥板时端轮最多抬几 px：履带外表面（连接器在弧上翘起的角也算：√((ρ + 半厚)² + 连接器远端²)）离挡泥板 ≥ 0.05；
    再高就自动拆侧裙。"""
    h, a = belt(kind) / 2.0 + 0.25, CONN[1]
    ri, rs = KINDS[kind]["idler_rho"] + h, sprocket_rho(kind) + h
    top = max(idler_y(kind) + math.sqrt(ri * ri + a * a), sprocket_y(kind) + math.sqrt(rs * rs + a * a))
    return int(math.floor(FENDER_Y - 0.05 - top))


def climb_blocks(kind, front, dy):
    """端轮抬高后的越障高度（格）：端轮中心离地 × 0.9，夹在 1..2 格（默认 = 原台阶辅助 1 格）。前进看诱导轮、倒车看主动轮。"""
    cy = (idler_y(kind) if front else sprocket_y(kind)) + dy
    return max(1.0, min(CLIMB_MAX, CLIMB_GAIN * (cy + r_px(kind) - HUB_Y) / PX))


def end_wheel_r(kind, front):
    """端轮最外缘半径 px（诱导轮轮缘 / 主动轮齿尖）。"""
    rho = KINDS[kind]["idler_rho"] if front else sprocket_rho(kind)
    return rho - belt(kind) / 2.0 - 0.05


def end_road(kind, front, dy, dz):
    """端格也画负重轮（端格接地外形多一个格中心的圆）：端轮挪开到碰不到本格负重轮（留 0.3 px）。TR-3 起端轮与负重轮同挂本格扭杆、
    一起上下，只看相对位置。默认位置不画（R2 外形）。"""
    ey = (idler_y(kind) if front else sprocket_y(kind)) + dy - HUB_Y
    return math.sqrt(float(dz) * dz + ey * ey) >= road_r(kind) + end_wheel_r(kind, front) + 0.3


FLAT_HALF = 7.5    # TR-3 每格接地圆在格中心 ±7.5 px：整格下段履带平着压地，与物理接地外形（TrackPose.shoe）同一组圆


def end_lift(kind, dy, u, skirt):
    """TR-3 端轮随本格减震上下多少 px：装着挡泥板时往上顶到 fender_dy_max 为止（端格压得很深时画面比物理低 ≤ 1 px），往下不限。"""
    return min(u, max(0.0, fender_dy_max(kind) - dy)) if skirt else u


def arm_pivot(kind):
    """负重轮摆臂枢轴 (z, y)（右侧坐标，船体固定）：轮子前面 arm_len、静载轮心下 −arm_dy。"""
    k = KINDS[kind]
    return -k["arm_len"], HUB_Y + k["arm_dy"]


def idler_pivot(kind):
    """诱导轮曲柄枢轴 (z, y)（右侧坐标，端轮偏移 0、液气 0 时；随诱导轮座 dy dz 与液气一起挪）。"""
    ip, idy = KINDS[kind]["idler_pivot"]
    return ip, idler_y(kind) + idy


def arm_aim(pz, py, hz, hy, length):
    """摆臂骨骼（建模：枢轴 (pz, py) 起沿 +z 长 length）转到指向轮心 (hz, hy) 并沿臂拉伸：(rotX, scaleZ)。
    GeckoLib 绕 +X 右手转 θ 把 (0, 0, 1) 转到 (0, −sin θ, cos θ)。"""
    dz, dy = hz - pz, hy - py
    return math.atan2(-dy, dz), math.sqrt(dz * dz + dy * dy) / length


def shoe(kind, ctype, dy, dz):
    """TR-3 物理接地外形 [(s, y, r)]（m，相对本格轮心，s 正 = 车头，按 s 从后到前）；TrackPose.shoe 同式。单独一格 → None（圆轮）。"""
    if ctype == SINGLE:
        return None
    r, l = KINDS[kind]["radius"], FLAT_HALF / PX
    if ctype == MID:
        return [(-l, 0.0, r), (l, 0.0, r)]
    front = ctype == FRONT_END
    ey = ((idler_y(kind) if front else sprocket_y(kind)) + dy - HUB_Y) / PX
    er = ((KINDS[kind]["idler_rho"] if front else sprocket_rho(kind)) + belt(kind) / 2.0) / PX
    es = (dz if front else -dz) / PX
    road = end_road(kind, front, dy, dz)
    if front:
        return [(-l, 0.0, r)] + ([(0.0, 0.0, r)] if road else []) + [(es, ey, er)]
    return [(es, ey, er)] + ([(0.0, 0.0, r)] if road else []) + [(l, 0.0, r)]


def row_circles(kind, us, front_off=(0, 0), rear_off=(0, 0), lifts=None):
    """整排履带要包住的圆 [(z, y, ρ, 角色)]（右侧坐标：排尾格中心 z 0，车头格 z −16(n−1)，车头 −z）。us[i]：第 i 格（0 = 车头）减震 px。
    一格：主动轮一整圈。多格（从车头到车尾）：诱导轮（+ 可调 dy / dz，随车头格上下）、车头格（[格中心] + 靠里格界）、
    中间格（格中心 ±7.5 px 两个）、车尾格（靠里格界 + [格中心]）、主动轮（随车尾格上下）。接地圆半径 = 接地半径 − 半个履带厚；
    端轮挪开后（end_road）端格多一个格中心的圆并画负重轮。lifts = (车头端轮, 车尾端轮) 上下 px（end_lift），默认 = 两端格减震。"""
    n = len(us)
    if n == 1:
        return [(0.0, single_centre(kind, us[0]), sprocket_rho(kind), "sprocket")]
    rr, h = contact_r(kind), FLAT_HALF
    zc = [-16.0 * (n - 1 - i) for i in range(n)]
    (dyf, dzf), (dyr, dzr) = front_off, rear_off
    lf, lr = lifts if lifts is not None else (us[0], us[n - 1])
    rf, rb = end_road(kind, True, dyf, dzf), end_road(kind, False, dyr, dzr)
    out = [(zc[0] - dzf, idler_y(kind) + dyf + lf, KINDS[kind]["idler_rho"], "idler")]
    for i in range(n):
        y = HUB_Y + us[i]
        if i == 0:
            out += ([(zc[i], y, rr, "road")] if rf else []) + [(zc[i] + h, y, rr, "contact")]
        elif i == n - 1:
            out += [(zc[i] - h, y, rr, "contact")] + ([(zc[i], y, rr, "road")] if rb else [])
        else:
            out += [(zc[i] - h, y, rr, "contact"), (zc[i] + h, y, rr, "contact")]
    out.append((zc[n - 1] + dzr, sprocket_y(kind) + dyr + lr, sprocket_rho(kind), "sprocket"))
    return out


def _wrap(a):
    a = math.fmod(a, TWO_PI)
    return a + TWO_PI if a < 0 else a


def _tangent(c1, c2):
    """外公切线法向角 φ（沿 c1 → c2 走、环在左手边，切点 = 圆心 + ρ(cos φ, sin φ)）；一个圆包住另一个 → None。"""
    dz, dy = c2[0] - c1[0], c2[1] - c1[1]
    dist = math.sqrt(dz * dz + dy * dy)
    dr = c1[2] - c2[2]
    if dist <= abs(dr) + EPS:
        return None
    return math.atan2(dy, dz) - math.acos(dr / dist)


def loop(circles):
    """圆组的凸包环带（逆时针：z 向右、y 向上，下段沿 +z = 前进时履带相对车身的走向）。
    包裹法：从最低点所在的圆（并列取最靠前）出发，每次取外公切线转角最小的下一个圆（并列取最远）。
    返回 {"els": [(种类, 起点弧长, 长度, 参数...)], "len": 总长}：弧 ("arc", s, l, z, y, ρ, φ入)，直段 ("seg", s, l, z0, y0, tz, ty)。"""
    n = len(circles)
    els = []
    if n == 1:
        z, y, r = circles[0][:3]
        els.append(("arc", 0.0, TWO_PI * r, z, y, r, -math.pi / 2))
        return {"els": els, "len": TWO_PI * r}
    start = 0
    for i in range(1, n):
        bi, bs = circles[i][1] - circles[i][2], circles[start][1] - circles[start][2]
        if bi < bs - EPS or (abs(bi - bs) <= EPS and circles[i][0] < circles[start][0]):
            start = i
    seq, cur, phi = [], start, -math.pi / 2
    for _ in range(n + 1):
        best, bt, bl, bphi = -1, 0.0, 0.0, 0.0
        for j in range(n):
            if j == cur:
                continue
            t = _tangent(circles[cur], circles[j])
            if t is None:
                continue
            turn = _wrap(t - phi)
            if turn > TWO_PI - 1e-7:
                turn = 0.0
            ez, ey = circles[j][0] - circles[cur][0], circles[j][1] - circles[cur][1]
            dl = math.sqrt(ez * ez + ey * ey)
            if best < 0 or turn < bt - EPS or (abs(turn - bt) <= EPS and dl > bl):
                best, bt, bl, bphi = j, turn, dl, t
        if best < 0:
            break
        seq.append((cur, bphi))
        cur, phi = best, bphi
        if cur == start:
            break
    if not seq:   # 圆全套在一个里（不会出现；防御）：按出发圆一整圈
        z, y, r = circles[start][:3]
        els.append(("arc", 0.0, TWO_PI * r, z, y, r, -math.pi / 2))
        return {"els": els, "len": TWO_PI * r}
    s = 0.0
    m = len(seq)
    for idx in range(m):
        c, phi_out = seq[idx]
        phi_in = seq[idx - 1][1]
        z, y, r = circles[c][:3]
        span = _wrap(phi_out - phi_in)
        if span > TWO_PI - 1e-7:
            span = 0.0
        els.append(("arc", s, r * span, z, y, r, phi_in))
        s += r * span
        nz, ny, nr = circles[seq[(idx + 1) % m][0]][:3]
        cz, sy = math.cos(phi_out), math.sin(phi_out)
        z0, y0 = z + r * cz, y + r * sy
        z1, y1 = nz + nr * cz, ny + nr * sy
        seg = math.sqrt((z1 - z0) * (z1 - z0) + (y1 - y0) * (y1 - y0))
        els.append(("seg", s, seg, z0, y0, -sy, cz))
        s += seg
    return {"els": els, "len": s}


def loop_point(lp, s):
    """弧长 s 处的 (y, z, ty, tz)（s 取模总长）。"""
    total = lp["len"]
    s = math.fmod(s, total)
    if s < 0:
        s += total
    els = lp["els"]
    e = els[-1]
    for cand in els:
        if s < cand[1] + cand[2]:
            e = cand
            break
    f = s - e[1]
    if e[0] == "arc":
        _, _, _, z, y, r, phi0 = e
        a = phi0 + f / r
        return y + r * math.sin(a), z + r * math.cos(a), math.cos(a), -math.sin(a)
    _, _, _, z0, y0, tz, ty = e
    return y0 + ty * f, z0 + tz * f, ty, tz


def loop_ref(lp, zref):
    """下段（沿 +z 走）经过 z = zref 处的弧长（凸环只穿过一次）；履带板相位从这里量，减震变化时这附近的板不滑动。"""
    for e in lp["els"]:
        if e[0] == "seg":
            _, s0, l, z0, y0, tz, ty = e
            if tz > EPS and z0 - EPS <= zref <= z0 + tz * l + EPS:
                return s0 + max(0.0, min(l, (zref - z0) / tz))
        else:
            _, s0, l, z, y, r, phi0 = e
            if l <= 0:
                continue
            a = -math.acos(max(-1.0, min(1.0, (zref - z) / r)))
            off = _wrap(a - phi0)
            if off <= l / r + EPS:
                return s0 + min(l, off * r)
    return 0.0


def link_count(kind, n, front_off=(0, 0), rear_off=(0, 0)):
    """整排履带板块数：静载（各格减震 0）环长 / 节距取整；减震变化时块数不变，节距随环长微伸缩。"""
    total = loop(row_circles(kind, [0.0] * n, front_off, rear_off))["len"]
    return max(LINK_MIN, int(math.floor(total / LINK_PITCH + 0.5)))


def link_angle(ty, tz):
    """履带板 rotX：本地 +z → 切线、本地 −y（外表面）→ 外法线 (−tz, ty)。"""
    return math.atan2(-ty, tz)


def loop_links(kind, us, front_off=(0, 0), rear_off=(0, 0), d=0.0, count=None, lifts=None):
    """整排的履带板 [(y, z, rotX)]（右侧坐标，相对排尾格）。d：行驶距离 m（前进为正，下段相对车身向 +z 走）。"""
    n = len(us)
    lp = loop(row_circles(kind, us, front_off, rear_off, lifts))
    if count is None:
        count = link_count(kind, n, front_off, rear_off)
    ref = loop_ref(lp, -8.0 * (n - 1)) if n > 1 else 0.0
    step = lp["len"] / count
    out = []
    for k in range(count):
        y, z, ty, tz = loop_point(lp, ref + P0 + distance_px(d) + k * step)
        out.append((y, z, link_angle(ty, tz)))
    return out


def distance_px(d):
    return d * PX


def link_rest(kind):
    """唯一的履带板骨骼 link 的静止位 (y, z)：下段、本格中心。"""
    return y_b0(kind), 0.0


def pose(kind, compression, distance, right=True, front=True, back=True, off=(0, 0), skirt=False, hydro=0.0):
    """渲染器同式：本格轮子骨骼 (posY, posZ, rotX, 显示)。off = 本格端轮 (dy, dz)（车头格 = 诱导轮、车尾格 = 主动轮）；
    TR-3 端轮随本格减震上下（end_lift，skirt = 装着挡泥板）。履带板不在这里：整排由排尾格按 loop_links 画（link_pose）。"""
    k = KINDS[kind]
    ctype = cell_type(front, back)
    u = lift_px(kind, compression, hydro)
    sign = -1.0 if right else 1.0
    mz = 1.0 if right else -1.0
    d16 = distance * PX
    dy, dz = off
    single = ctype == SINGLE
    road = ctype == MID or (ctype in (FRONT_END, REAR_END) and end_road(kind, ctype == FRONT_END, dy, dz))
    lift = end_lift(kind, dy, u, skirt)
    # TR-3 扭杆：负重轮拖曳臂（枢轴在轮前，左侧 z 取反；车头格反过来）、诱导轮曲柄（枢轴在车头格靠后）；臂转到指向轮心并沿臂拉伸
    # 车头格的负重轮（端轮挪开后才有）臂反过来、枢轴在轮后：轮前是斜着包上诱导轮的那段履带
    # 枢轴骑在液气支柱上：液气升降时整组（枢轴 + 臂 + 轮）一起平移，摆臂只随减震摆（环带上段由端轮撑着，跟着液气降，
    # 船体固定的枢轴会露到环带外面）
    h16 = max(0.0, min(hydro_max(kind), hydro)) * PX
    apz, apy = arm_pivot(kind)
    pz = (-1.0 if ctype == FRONT_END else 1.0) * mz * apz
    ra, rs = arm_aim(pz, apy - h16, 0.0, HUB_Y + u, k["arm_len"])
    ipz, ipy = idler_pivot(kind)
    iz, iy = mz * ipz - mz * dz, ipy + dy - h16
    ia, isc = arm_aim(iz, iy, -mz * dz, idler_y(kind) + dy + lift, ipz)
    # 诱导轮内侧撑臂：枢轴船体固定（在履带内侧，不受环带限制），转到指向诱导轮心并拉伸
    bz = -mz * BOOM_Z
    ba, bs = arm_aim(bz, idler_y(kind), -mz * dz, idler_y(kind) + dy + lift, BOOM_Z)
    return {"type": ctype, "u": u,
            "idler_boom": (0.0, bz + BOOM_Z, ba, ctype == FRONT_END, bs),
            "road_arm": (-h16, pz - apz, ra, road, rs),
            "road_tbar": (-h16, pz - apz, ra, road),
            "idler_arm": (iy - ipy, iz - ipz, ia, ctype == FRONT_END, isc),
            "idler_tbar": (iy - ipy, iz - ipz, ia, ctype == FRONT_END),
            "road": (u, 0.0, sign * d16 / road_r(kind), road),
            "idler": (dy + lift, REST_Z - mz * dz, sign * d16 / (k["idler_rho"] - belt(kind) / 2.0), ctype == FRONT_END),
            "sprocket": ((single_centre(kind, u) - sprocket_y(kind)) if single else dy + lift, -REST_Z + (0.0 if single else mz * dz),
                         sign * d16 / sprocket_rho(kind), ctype in (REAR_END, SINGLE)),
            "link": (0.0, 0.0, 0.0, False)}


def link_pose(kind, link, right=True):
    """一块履带板 (y, z, rotX)（右侧坐标）→ link 骨骼 (posY, posZ, rotX, 显示)。"""
    y, z, a = link
    mz = 1.0 if right else -1.0
    ry, rz = link_rest(kind)
    return y - ry, mz * z - rz, mz * a, True


def row_us(kind, comps):
    return [susp_px(kind, c) for c in comps]


def bone_xform(name, p):
    """(rx, posY, posZ)：GeckoLib 骨骼约定（模型空间右手）。"""
    v = p.get(name)
    if isinstance(v, tuple):
        return v[2], v[0], v[1]
    return 0.0, 0.0, 0.0


def bone_scale(name, p):
    """骨骼沿 z 拉伸（TR-3 扭杆摆臂；其余 1）。"""
    v = p.get(name)
    return v[4] if isinstance(v, tuple) and len(v) > 4 else 1.0


def bone_visible(name, p):
    v = p.get(name)
    return v[3] if isinstance(v, tuple) else True


# ---------------- 模型 ----------------

def mats(all=None, **kw):
    m = {f: all for f in FACES}
    for key, v in kw.items():
        if key == "ends":
            for f in ("up", "down"):
                m[f] = v
        elif key == "z":
            m["north"] = m["south"] = v
        else:
            m[key] = v
    return m


class Model:
    def __init__(self, kind):
        self.kind = kind
        self.bones = []
        self.cubes = []

    def bone(self, name, parent, pivot):
        self.bones.append({"name": name, "parent": parent, "pivot": [float(v) for v in pivot]})

    def box(self, bone, lo, hi, m, rot=None, pivot=None, part=None, uvmode="tile", diam=None, item=False):
        """uvmode：tile（从材质区域中间截取，每 px 4 贴图像素）/ disc（东西面按整张圆图铺，圆图直径 = diam px）/ decal（整张贴满）。
        item = True：物品模型也画这一块（只能绕 X 转 0 / ±22.5 / ±45）。"""
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": [float(v) for v in pivot] if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "part": part or bone, "uvmode": uvmode, "diam": diam, "item": item})


def polygon(mdl, bone, cy, cz, circ, x0, x1, side_mat, tread_mat, part, item=False, sides=8):
    """正多边形（外接圆 circ，中心 (·, cy, cz)）：sides/2 块过中心的长方块，第 k 块转 180°k/(sides/2)（q = 1 的块横放 + ψ）。
    东西面和沿长边两面用 disc 贴法；两端是胎面。ZF-1：第 k 块两侧各缩 k × ZF_DISC。R2 默认 8 边形（粗块风格）。"""
    ins = circ * math.cos(math.pi / sides)
    e = 2 * ins * math.tan(math.pi / sides)
    cx = (x0 + x1) / 2.0
    for k in range(sides // 2):
        phi = 180.0 * k / (sides // 2)
        q = int(round(phi / 90.0)) % 2
        psi = phi - 90.0 * round(phi / 90.0)
        dd = k * ZF_DISC
        if q == 0:
            lo, hi = [x0 + dd, cy - ins, cz - e / 2], [x1 - dd, cy + ins, cz + e / 2]
            m = mats(side_mat, ends=tread_mat)
        else:
            lo, hi = [x0 + dd, cy - e / 2, cz - ins], [x1 - dd, cy + e / 2, cz + ins]
            m = mats(side_mat, z=tread_mat)
        mdl.box(bone, lo, hi, m, rot=(psi, 0, 0) if psi else None, pivot=[cx, cy, cz] if psi else None,
                part=part, uvmode="disc", diam=2 * circ, item=item)


def hub_cap(mdl, bone, x0, cy, cz, h, mat, cx, item=False):
    """八角轮毂盖：方块 + 转 45° 的方块（后一块薄 0.05，外表面不共面），凸出外片 0.75 px。"""
    mdl.box(bone, [x0, cy - h, cz - h], [x0 + 0.75, cy + h, cz + h], mats(mat), part="hub", item=item)
    mdl.box(bone, [x0, cy - h, cz - h], [x0 + 0.7, cy + h, cz + h], mats(mat), rot=(45.0, 0, 0), pivot=[cx, cy, cz],
            part="hub", item=item)


def dual_wheel(mdl, bone, kind, cy, cz, circ, rim_mat, hub_mat, part, item=False, axle_x0=None):
    """双轮（R2 叠层风格）：两片黑胶 8 边形 + 外片外侧凸 0.3 px 的沙色轮盘 8 边形（外接圆 0.74）+ 八角轮毂盖 + 轮轴。纯色面，不画同心圈。"""
    k = KINDS[kind]
    (a0, a1), (b0, b1) = discs(kind)
    polygon(mdl, bone, cy, cz, circ, a0, a1, "rubber_flat", "rubber", part, item)
    polygon(mdl, bone, cy, cz, circ, b0, b1, "rubber_flat", "rubber", part, item)
    polygon(mdl, bone, cy, cz, 0.74 * circ, b1 - 0.1, b1 + 0.3, rim_mat, rim_mat, "rim", item)
    hub_cap(mdl, bone, b1 + 0.2, cy, cz, 0.3 * circ, hub_mat, x_c(kind), item)
    x0 = k["plate"] - 1.0 if axle_x0 is None else axle_x0
    mdl.box(bone, [x0, cy - AXLE_R, cz - AXLE_R], [x_c(kind), cy + AXLE_R, cz + AXLE_R], mats("axle"), part="axle", item=item)


def build(kind):
    k = KINDS[kind]
    m = Model(kind)
    cx = x_c(kind)
    b = belt(kind)
    s = kind[0]
    m.bone("root", None, [0, 0, 0])
    apz, apy = arm_pivot(kind)
    ipz, ipy = idler_pivot(kind)
    m.bone("road_tbar", "root", [k["plate"], apy, apz])
    m.bone("road_arm", "root", [k["plate"], apy, apz])
    m.bone("idler_tbar", "root", [k["plate"], ipy, ipz])
    m.bone("idler_arm", "root", [k["plate"], ipy, ipz])
    m.bone("idler_boom", "root", [k["plate"], idler_y(kind), -BOOM_Z])
    m.bone("road", "root", [cx, HUB_Y, 0])
    m.bone("idler", "root", [cx, idler_y(kind), -REST_Z])
    m.bone("sprocket", "root", [cx, sprocket_y(kind), REST_Z])
    ry, rz = link_rest(kind)
    m.bone("link", "root", [cx, ry, rz])

    # TR-3 扭杆：端头（八角，贴安装板外侧面）+ 摆臂（静止建模沿 +z，按姿态转到轮心并拉伸）；轮轴只伸到摆臂里
    pl, (ax0, ax1) = k["plate"], ARM_X
    for bone, (pz, py), length in (("road", (apz, apy), k["arm_len"]), ("idler", (ipz, ipy), ipz)):
        polygon(m, bone + "_tbar", py, pz, TBAR_R, pl, pl + ax0, "tbar", "tbar", "tbar")
        m.box(bone + "_arm", [pl + ax0, py - ARM_HALF, pz], [pl + ax1, py + ARM_HALF, pz + length], mats("arm", z="arm_end"), part="arm")
    iy0 = idler_y(kind)
    m.box("idler_boom", [pl + BOOM_X[0], iy0 - BOOM_HALF, -BOOM_Z], [pl + BOOM_X[1], iy0 + BOOM_HALF, 0.0], mats("arm", z="arm_end"),
          part="boom")
    # 负重轮：双片 16 边形（外接圆 = 负重轮半径），胶圈 + 碟形轮毂画在侧面圆图上，外片外侧贴轮毂螺栓贴花
    # TR-3 负重轮 / 诱导轮的轮轴只伸到扭杆摆臂里（摆臂随减震摆，轮轴不再插进安装板）
    dual_wheel(m, "road", kind, HUB_Y, 0.0, road_r(kind), "rim_road", "hub", "road", item=True, axle_x0=pl + ax0 + 0.2)
    # 诱导轮：外接圆比履带内表面小 0.05，抬高
    dual_wheel(m, "idler", kind, idler_y(kind), -REST_Z, k["idler_rho"] - b / 2 - 0.05, "rim_idler", "hub_dark", "idler",
               axle_x0=pl + BOOM_X[0] + 0.2)
    # 主动轮：双片齿盘（根圆 16 边形 + 每片 teeth 个齿，齿尖不碰履带板）+ 轮毂贴花
    rho = sprocket_rho(kind)
    tip = rho - b / 2 - 0.05
    root = tip - k["tooth"]
    sy = sprocket_y(kind)
    (a0, a1), (b0_, b1_) = discs(kind)
    polygon(m, "sprocket", sy, REST_Z, root, a0, a1, "spr_root", "steel", "sprocket")
    polygon(m, "sprocket", sy, REST_Z, root, b0_, b1_, "spr_root", "steel", "sprocket")
    tw = 2.0 * rho * math.sin(math.pi / k["teeth"]) * 0.45
    for x0d, x1d in ((a0, a1), (b0_, b1_)):
        for t in range(k["teeth"]):
            m.box("sprocket", [x0d + 0.3, sy + root - 0.3, REST_Z - tw / 2], [x1d - 0.3, sy + tip, REST_Z + tw / 2],
                  mats("tooth"), rot=(360.0 * t / k["teeth"], 0, 0), pivot=[cx, sy, REST_Z], part="tooth")
    hub_cap(m, "sprocket", b1_ - 0.1, sy, REST_Z, 0.55 * root, "hub_dark", cx)
    m.box("sprocket", [k["plate"] - 1.0, sy - AXLE_R, REST_Z - AXLE_R], [cx, sy + AXLE_R, REST_Z + AXLE_R], mats("axle"),
          part="axle")
    # 履带板（一块，整排由排尾格按环带重复画）：板（外表面胶垫）+ 两侧端连接器（跨到下一块）+ 内侧导向齿；本地朝向 = 下段（外表面朝 −y）
    c0, c1, co = CONN
    ry, rz = link_rest(kind)
    m.box("link", [k["x0"], ry - b / 2, rz - SHOE_HALF], [k["x1"], ry + b / 2, rz + SHOE_HALF],
          mats("shoe_side", up="shoe_in", down="pad"), part="link", item=True)
    for xa, xb in ((k["x0"] - co, k["x0"] - 0.02), (k["x1"] + 0.02, k["x1"] + co)):
        m.box("link", [xa, ry - b / 2 - 0.25, rz + c0], [xb, ry + b / 2 + 0.25, rz + c1], mats("conn"), part="conn", item=True)
    m.box("link", [cx - HORN_HALF, ry + b / 2, rz - 1.0], [cx + HORN_HALF, ry + b / 2 + k["horn"], rz + 1.0], mats("horn"),
          part="horn", item=True)
    return m


# ---------------- 静态方块模型（安装板 / 侧裙 / 挡泥板；右侧坐标，左侧 z 镜像） ----------------

BLOCK_VARIANTS = ("mid", "front", "rear", "single", "bare")   # bare：拆了侧裙 / 挡泥板（方块状态 skirt=false，只剩安装板，四种格同一份）


def statics(kind, variant, mirror=False):
    """[{"from","to","faces": {面: 材质}, "rot": 绕 X 角度, "origin", "part"}]（模型坐标）。"""
    k = KINDS[kind]
    p = k["plate"]
    sx0, sx1, sy0 = SKIRT
    els = []

    def el(lo, hi, faces, part, rot=0.0, origin=None):
        els.append({"from": list(lo), "to": list(hi), "faces": faces, "part": part, "rot": rot,
                    "origin": origin or [(lo[i] + hi[i]) / 2 for i in range(3)]})

    # 安装板：内侧面画轴孔（Create 传动杆从这里进来）
    el([-8, 0, -8], [p, 16, 8], {"west": "plate_in", "east": "plate_out", "up": "tan_top", "down": "tan_dark",
                                  "north": "tan_edge", "south": "tan_edge"}, "casing")
    if variant == "bare":
        return els
    # 挡泥板兼侧裙顶边：从安装板一直盖到方块外侧（比侧裙面凸 0.5 px，叠层感）
    fz0 = -9.0 if variant in ("front", "single") else -8.0
    el([p, FENDER_Y, fz0], [sx1, 16, 8], {"up": "fender", "east": "rail", "down": "tan_dark", "north": "tan_edge", "south": "tan_edge"},
       "casing")
    pan = {"east": "skirt", "west": "tan_dark", "down": "tan_edge", "north": "tan_edge", "south": "tan_edge"}
    lip = {"east": "lip", "west": "tan_dark", "up": "tan_top", "down": "tan_dark", "north": "tan_edge", "south": "tan_edge"}
    px1 = sx1 - 0.5   # 侧裙面
    if variant == "mid":
        el([sx0, sy0 + 1, -8], [px1, FENDER_Y, 8], dict(pan), "skirt")
        el([sx0, sy0, -8], [sx1 - 0.25, sy0 + 1, 8], dict(lip), "skirt")
    elif variant == "rear":
        el([sx0, sy0 + 1, -8], [px1, FENDER_Y, REAR_SKIRT_Z], dict(pan), "skirt")
        el([sx0, sy0, -8], [sx1 - 0.25, sy0 + 1, REAR_SKIRT_Z], dict(lip), "skirt")
    else:
        el([sx0, 8, -9], [px1, FENDER_Y, 8.0 if variant == "front" else -6.0], dict(pan), "skirt")
        if variant == "front":
            # 前下角斜切（TR-2 修：斜边 (z −4, y 3) — (z −9, y 8) 正好接上板前下角，原来差 1 px 留了缺口 + 一道亮边）
            el([sx0, sy0 + 1, BEVEL_Z], [px1, 8, 8], dict(pan), "skirt")
            el([sx0, sy0, BEVEL_Z], [sx1 - 0.25, sy0 + 1, 8], dict(lip), "skirt")
            # 45° 斜板，比侧裙面薄 0.05 不与它共面；外侧面用不带边框的素板（斜着贴边框会断成亮线）
            h = 5.0 * math.sqrt(2.0)
            mz, my = BEVEL_Z - 2.5, sy0 + 2.5
            el([sx0 + 0.05, my, mz - h / 2], [px1 - 0.05, my + h / 2, mz + h / 2],
               {"east": "skirt_plain", "west": "tan_dark", "down": "lip"}, "skirt", rot=45.0, origin=[(sx0 + px1) / 2, my, mz])
    if mirror:
        swap = {"north": "south", "south": "north"}
        for e in els:
            lo, hi = e["from"], e["to"]
            e["from"], e["to"] = [lo[0], lo[1], -hi[2]], [hi[0], hi[1], -lo[2]]
            e["faces"] = {swap.get(f, f): v for f, v in e["faces"].items()}
            e["origin"] = [e["origin"][0], e["origin"][1], -e["origin"][2]]
            e["rot"] = -e["rot"]
    return els


def static_boxes(kind, variant, mirror=False):
    """检查用：方块模型元素 → 立方体（与 Model.cubes 同格式，骨骼 root）。"""
    out = []
    for e in statics(kind, variant, mirror):
        lo, hi = e["from"], e["to"]
        out.append({"bone": "root", "min": [float(v) for v in lo], "size": [float(hi[i] - lo[i]) for i in range(3)],
                    "mats": None, "rot": [e["rot"], 0.0, 0.0], "pivot": [float(v) for v in e["origin"]],
                    "part": e["part"], "faces": set(e["faces"])})
    return out


def variant_of(ctype, skirt=True):
    if not skirt:
        return "bare"
    return {MID: "mid", FRONT_END: "front", REAR_END: "rear", SINGLE: "single"}[ctype]


# ---------------- 正向运动学（animcheck / 测试 / 网页同式） ----------------

def _rx(a):
    c, s = math.cos(a), math.sin(a)
    return ((1, 0, 0), (0, c, -s), (0, s, c))


def _ry(a):
    c, s = math.cos(a), math.sin(a)
    return ((c, 0, s), (0, 1, 0), (-s, 0, c))


def _rz(a):
    c, s = math.cos(a), math.sin(a)
    return ((c, -s, 0), (s, c, 0), (0, 0, 1))


def mm(a, b):
    return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))


def mv(a, v):
    return tuple(sum(a[i][k] * v[k] for k in range(3)) for i in range(3))


def bone_frames(mdl, p):
    bones = {b["name"]: b for b in mdl.bones}
    out = {}

    def get(name):
        if name in out:
            return out[name]
        b = bones[name]
        rx, py, pz = bone_xform(name, p)
        R = mm(_rx(rx), [[1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 0.0, bone_scale(name, p)]])
        piv = b["pivot"]
        rp = mv(R, piv)
        t = (piv[0] - rp[0], piv[1] - rp[1] + py, piv[2] - rp[2] + pz)
        if b["parent"]:
            PR, Pt = get(b["parent"])
            out[name] = (mm(PR, R), tuple(mv(PR, t)[i] + Pt[i] for i in range(3)))
        else:
            out[name] = (R, t)
        return out[name]

    for b in mdl.bones:
        get(b["name"])
    return out


def world_point(mdl, bone, point, p):
    R, t = bone_frames(mdl, p)[bone]
    return tuple(mv(R, point)[i] + t[i] for i in range(3))


def obbs(cubes, frames, shift=(0.0, 0.0, 0.0)):
    res = []
    for i, c in enumerate(cubes):
        R, t = frames[c["bone"]]
        CR = mm(_rz(math.radians(c["rot"][2])), mm(_ry(math.radians(c["rot"][1])), _rx(math.radians(c["rot"][0]))))
        ctr = [c["min"][j] + c["size"][j] / 2 for j in range(3)]
        cp = c["pivot"]
        local = mv(CR, [ctr[j] - cp[j] for j in range(3)])
        local = [local[j] + cp[j] for j in range(3)]
        centre = tuple(mv(R, local)[j] + t[j] + shift[j] for j in range(3))
        RR = mm(R, CR)
        cols = [tuple(RR[r][col] for r in range(3)) for col in range(3)]
        norms = [math.sqrt(sum(x * x for x in cvec)) for cvec in cols]
        axes = tuple(tuple(x / max(n, 1e-12) for x in cvec) for cvec, n in zip(cols, norms))
        half = tuple(c["size"][j] / 2 * norms[j] for j in range(3))
        res.append((i, centre, axes, half))
    return res


# 允许相交：轮轴插进安装板（主动轮）/ 插进扭杆摆臂（负重轮、诱导轮，TR-3）/ 穿过诱导轮内侧撑臂；撑臂在方块里的那段藏在安装板里
ALLOWED = {frozenset(("axle", "casing")), frozenset(("axle", "arm")), frozenset(("axle", "boom")), frozenset(("boom", "casing"))}
