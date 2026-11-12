"""BE-1 大诱导轮 / 大主动轮方块（track_big_idler / track_big_sprocket）的活动件模型与姿态（GeckoLib，骨骼名是代码契约，
见 client.TrackBigEndRenderer / vehicle.wheel.TrackBigEnd）。

用户 11-10「做更大的履带主动轮和诱导轮，半径大概 0.75，不用做侧裙之类的，只需要悬挂和轮主体」「其实也不需要内侧的那个板子」：
不画静态方块模型，只有轮子 + 曲柄（悬挂）。方块放在重型履带排车头格正前方 / 车尾格正后方一格（同朝向同侧），那一头的端轮就换成大轮
（几何 / 环带 / 物理接地按 geometry.end_*，code = BIG_IDLER / BIG_SPROCKET）。

模型空间同履带（原点 = 方块底面中心，外侧 +x，车头 −z，按右侧做；左侧绕 Y 转 180°，姿态里 z 取反）。模型前后对称（曲柄竖直），装在车头格前面 /
车尾格后面只差姿态里 z 往哪边挪（扳手 dz 往排外）。轮心静止在方块中心、高 BIG_Y；姿态 = 端格的扳手 dy / dz + 端格减震（end_lift）− 总下移
（大端轮跟负重轮一起下移，loop_dy 不加下移）。曲柄枢轴（端轮座）在轮心下 MOUNT_DY，随 dy / dz / 下移一起挪，曲柄只随减震伸缩。
"""
import math

import geometry as G

KIND = G.BIG_KIND
MOUNT_DY = 6.0        # 曲柄枢轴（端轮座）在轮心下多少 px（静止）
SEAT_R = 1.6          # 端轮座（八角）外接圆
HUB_R = 2.6           # 不转的轮毂座（终传动壳 / 轴承座）外接圆
FACE, SPOKES, SPOKE_HALF = 0.78, 3, 0.55   # 大诱导轮：凹面外接圆 / 轮缘、过轮心的辐条数（= 6 根）、辐条半宽
BONES = ("big_sprocket", "big_idler", "big_hub", "big_arm", "big_seat")


def rim_r():
    """大端轮轮缘 / 齿尖外接圆 px（离履带内表面 0.05，同 end_wheel_r）。"""
    return G.end_wheel_r(KIND, True, G.BIG_IDLER)


def build():
    """大端轮方块的 GeckoLib 模型（两种方块共用一份，渲染器按方块藏掉另一只轮子）。"""
    k = G.KINDS[KIND]
    m = G.Model(KIND)
    cx, pl, (ax0, ax1), b = G.x_c(KIND), k["plate"], G.ARM_X, G.belt(KIND)
    (a0, a1), (b0, b1) = G.discs(KIND)
    y0, rho = G.BIG_Y, G.big_rho()
    m.bone("root", None, [0, 0, 0])
    for name in ("big_sprocket", "big_idler"):
        m.bone(name, "root", [cx, y0, 0.0])
    m.bone("big_hub", "root", [pl, y0, 0.0])
    m.bone("big_arm", "root", [pl, y0 - MOUNT_DY, 0.0])
    m.bone("big_seat", "root", [pl, y0 - MOUNT_DY, 0.0])
    # 大主动轮：双片齿盘（根圆 16 边形 + 每片 BIG_TEETH 个齿，齿尖方块的角离轴 = 履带内表面 − 0.05）+ 轮毂盖 + 轮轴（插进不转的轮毂座）
    tw = 2.0 * rho * math.sin(math.pi / G.BIG_TEETH) * 0.45
    tip = math.sqrt((rho - b / 2 - 0.05) ** 2 - (tw / 2) ** 2)
    root = tip - k["tooth"]
    for d0, d1 in ((a0, a1), (b0, b1)):
        G.polygon(m, "big_sprocket", y0, 0.0, root, d0, d1, "spr_root", "steel", "bigwheel", True, sides=16, flat=True)
        for t in range(G.BIG_TEETH):
            m.box("big_sprocket", [d0 + 0.3, y0 + root - 0.3, -tw / 2], [d1 - 0.3, y0 + tip, tw / 2], G.mats("tooth"),
                  rot=(360.0 * t / G.BIG_TEETH, 0, 0), pivot=[cx, y0, 0.0], part="tooth")
    # 轮毂法兰 + 轮毂盖：纯色 16 边形、整面平（IB-1：不用 hub_dark 那格带亮边 / 暗方块的贴图，不逐块错开）
    G.polygon(m, "big_sprocket", y0, 0.0, 0.36 * root, b1 - 0.1, b1 + 0.35, "spr_root", "spr_root", "hub", True, sides=16, flat=True)
    G.polygon(m, "big_sprocket", y0, 0.0, 0.22 * root, b1 - 0.1, b1 + 0.65, "arm_end", "arm_end", "hub", True, sides=16, flat=True)
    m.box("big_sprocket", [pl + ax0 + 0.2, y0 - G.AXLE_R, -G.AXLE_R], [cx, y0 + G.AXLE_R, G.AXLE_R], G.mats("axle"), part="axle", item=True)
    # 大诱导轮：双片钢缘轮（16 边形）+ 外片一圈暗色凹面 + 6 根沙色辐条 + 轮毂盖；里片里侧同样一圈凹面
    rr = rim_r()
    for d0, d1 in ((a0, a1), (b0, b1)):
        G.polygon(m, "big_idler", y0, 0.0, rr, d0, d1, "spr_root", "steel", "bigwheel", True, sides=16, flat=True)
    G.polygon(m, "big_idler", y0, 0.0, FACE * rr, b1 - 0.4, b1 + 0.05, "arm_end", "arm_end", "bigface", True, flat=True)
    G.polygon(m, "big_idler", y0, 0.0, FACE * rr, a0 - 0.05, a0 + 0.4, "arm_end", "arm_end", "bigface", True, flat=True)
    ins = FACE * rr * math.cos(math.pi / 8) - 0.15
    for kb in range(SPOKES):
        phi = 180.0 * kb / SPOKES
        q = int(round(phi / 90.0)) % 2
        psi = phi - 90.0 * round(phi / 90.0)
        if q == 0:
            lo, hi = [b1, y0 - SPOKE_HALF, -ins], [b1 + 0.2, y0 + SPOKE_HALF, ins]
        else:
            lo, hi = [b1, y0 - ins, -SPOKE_HALF], [b1 + 0.2, y0 + ins, SPOKE_HALF]
        m.box("big_idler", lo, hi, G.mats("rim_road"), rot=(psi, 0, 0) if psi else None, pivot=[cx, y0, 0.0] if psi else None, part="bigspoke")
    G.polygon(m, "big_idler", y0, 0.0, 0.3 * rr, b1 + 0.1, b1 + 0.5, "rim_idler", "rim_idler", "hub", True, sides=16, flat=True)
    G.polygon(m, "big_idler", y0, 0.0, 0.18 * rr, b1 + 0.1, b1 + 0.9, "rim_road", "rim_road", "hub", True, sides=16, flat=True)
    m.box("big_idler", [pl + ax0 + 0.2, y0 - G.AXLE_R, -G.AXLE_R], [cx, y0 + G.AXLE_R, G.AXLE_R], G.mats("axle"), part="axle", item=True)
    # 不转的轮毂座（扭杆摆臂那层到里片前 0.1）：曲柄远端接在这里
    G.polygon(m, "big_hub", y0, 0.0, HUB_R, pl + ax0, a0 - 0.1, "tbar", "tbar", "bighub", True)
    # 曲柄（安装板那层，建模沿 +z 长 MOUNT_DY，姿态转到指向轮心并拉伸）+ 端轮座（八角，方块内侧面到安装板外侧面那层）
    # 外侧面比端轮座缩进 0.1（不共面闪烁）
    m.box("big_arm", [pl, y0 - MOUNT_DY - G.ARM_HALF, 0.0], [pl + ax0 - 0.1, y0 - MOUNT_DY + G.ARM_HALF, MOUNT_DY], G.mats("arm", z="arm_end"),
          part="bigarm")
    G.polygon(m, "big_seat", y0 - MOUNT_DY, 0.0, SEAT_R, pl - 2.0, pl + ax0, "tbar", "tbar", "bigseat", True)
    return m


def pose(code, front_attached, right, dy, dz, lift, drop, distance):
    """大端轮方块的骨骼 {骨骼: (posY, posZ, rotX, 显示[, scaleZ])}（TrackBigEndPose 同式）。
    code = BIG_IDLER / BIG_SPROCKET；front_attached = 装在车头格前面（排在本块 +z）；dy / dz = 端格扳手偏移；lift = 端格端轮随减震上下 px
    （end_lift）；drop = 端格总下移 px（大端轮跟负重轮一起下移）；distance = 行驶距离 m（轮子按履带速度滚：主动轮按节圆、诱导轮按轮缘）。"""
    mz = 1.0 if right else -1.0
    sign = -1.0 if right else 1.0
    out_z = -dz if front_attached else dz           # 往排外挪（右侧坐标）
    wz, wy = mz * out_z, dy + lift - drop            # 轮心相对静止位
    sy = dy - drop                                   # 端轮座（曲柄枢轴）只随 dy / 下移
    d16 = distance * G.PX
    spr = code == G.BIG_SPROCKET
    rot = sign * d16 / (G.big_rho() if spr else rim_r())
    ra, rs = G.arm_aim(0.0, G.BIG_Y - MOUNT_DY + sy, 0.0, G.BIG_Y + wy, MOUNT_DY)
    return {"big_sprocket": (wy, wz, rot, spr), "big_idler": (wy, wz, rot, not spr), "big_hub": (wy, wz, 0.0, True),
            "big_arm": (sy, wz, ra, True, rs), "big_seat": (sy, wz, 0.0, True)}
