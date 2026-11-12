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
# 诱导轮另有一根曲柄臂，枢轴在诱导轮后面（idler_pivot = (往后, 比诱导轮心高)；按环带余量扫出来的，轻型马克外形下只剩 0.1 px），装在可调的诱导轮座上：随扳手调的 dy dz 与液气升降
# 一起挪，曲柄只随减震摆（船体固定的枢轴在液气 + 减震 11 px 的范围里出不了环带）。枢轴处是扭杆端头（八角，随臂转），臂在安装板外侧面与内侧轮片之间。
ARM_X = (0.6, 1.4)    # 摆臂 x（相对安装板外侧面；内侧轮片从 +1.5 开始）
BOOM_X = (-2.6, -0.6) # 诱导轮内侧撑臂 x（相对安装板外侧面，在履带内侧：诱导轮挪出方块时看得见，默认位置藏在安装板里）
BOOM_Z = 6.5          # 撑臂枢轴在车头格前沿往里 1.5 px（船体固定，撑臂转到指向诱导轮心并拉伸）
BOOM_HALF = 1.0
ARM_HALF = 0.75       # 摆臂半厚（y）
TBAR_R = 1.2          # 扭杆端头外接圆
# TR-6 R1 液气支柱（用户 10-29：液气升起来扭杆和车体分开）：扭杆 / 曲柄端头与平衡肘支架随液气往下平移（环带跟着降，船体固定的枢轴会被
# 降下来的上段扫到），从安装板里伸一根支柱下去接住它们：建模沿 +z 长 1 px、骨骼转 90° 朝下、沿 z 拉到液气升程。x 在安装板里
# （方块高度内藏住，只有降到方块底下的那段露出来），履带进不到安装板里，碰不上。
STRUT_X = (-0.6, 0.0)  # 支柱 x（相对安装板外侧面）
STRUT_HALF = 0.6
STRUT_MIN = 0.05       # 升程 px 不到这么多就不画
STRUT_ROT = math.pi / 2
STRUT_UP = TBAR_R      # 支柱上端比静止枢轴高这么多（= 静止端头上沿，插在安装板里）
# M1（用户 10-30「悬空在底盘上」）：枢轴都在安装板外侧面里（方块高 0..PLATE_TOP、前后 ±PLATE_HALF；八角端头整个在板面里）。重型扭杆
# 枢轴原来 arm_dy −3（端头 −2.2..0.2 px 挂在板下面、液气 0 没支柱），改 −0.3 同轻型；诱导轮座（曲柄枢轴）夹在板面里（seat_z / seat_y），
# 端轮挪出方块 / 抬到方块上面时曲柄从板边拉长到轮心。
PLATE_TOP, PLATE_HALF = 16.0, 8.0
# TR-6 F 平衡肘双轮转向架（VVSS 式；TrackPose.bogie* 同式）：本排中间格从车头起两两一组挂一个车体支架，组内车头那格画整组。
# 支架在两格的格界（组内车头格 z +8）、贴安装板外侧面（x 安装板 .. +ARM_X[0]，同扭杆端头那层）；支架下两个销离格界 ±BOGIE_PIN_DZ、
# 比静载轮心高 bogie_pin_dy；两根摆臂（同扭杆摆臂那层 x）从销转到各自轮心并沿臂拉伸（轮心仍竖直走，与物理一致）；弹簧挂在两臂上
# 离销 BOGIE_SPRING_AT 处，两臂张开 / 收拢时跟着伸缩。液气：支架随两格液气升高的平均值整组平移（同扭杆枢轴骑在液气支柱上）。
BOGIE_PIN_DZ = 1.5
BOGIE_SPRING_AT = 3.0
BOGIE_HALF_Z = 2.5             # 支架沿车头半宽
BOGIE_LOW, BOGIE_HIGH = 1.5, 1.9   # 支架从销往下 / 往上（上沿：端轮 dy −2 + 全车下垂时上段离它还有 ≥ 0.1 px）
BOGIE_EYE_R = 1.1              # 摆臂销孔端（八角）外接圆
SPRING_R = 0.8                 # 弹簧圈半高
SPRING_X = (0.7, 1.3)          # 弹簧 x（相对安装板外侧面，夹在两臂那层里、不与臂面共面）
SPRING_COILS = 5
BOGIE_BONES = ("bogie_bracket", "bogie_arm_f", "bogie_arm_r", "bogie_spring", "bogie_strut")
STRUT_BONES = ("road_strut", "idler_strut")
# IL-1 交错负重轮（用户 11-02「做一下交错负重轮」「新增履带方块，属于重型履带类型」：新方块 track_heavy_interleave，种类 = 重型，
# 物理 / 损伤 / 调校全同重型、只跟同种方块连成一排；画法 = 下面这些骨骼，TrackBones / TrackRenderer 按方块切）：
# R1（用户 11-02「不太行，参考虎王重型坦克的设计图」）：虎王式行走机构——每格两个轮位（格中心前后 ±IL_DZ，整排轮距处处 8 px，5 格一排
# 8–10 个轮位，同虎王一侧 9 组），每个轮位一组双片钢缘负重轮（两片夹着导向齿，钢胎 + 沙色轮盘），相邻轮位分内外两排错开、重叠一大截
# （重型外接圆 7 px、心距 8 → 叠 6 px，≈ 虎王 800 mm 轮、轮距 ≈ 0.5 m 的叠法）：车头那个轮位 il_a = 外排（IL_LAYERS 第 2 / 4 层，最外那片
# 带一圈 8 颗螺栓 + 轮毂盖），车尾那个 il_b = 内排（第 1 / 3 层，从外面看在外排轮子后面露出来）。两层之间留 0.1 px。
# 两轮位轮轴插在扭杆臂那层（ARM_X）的短梁上（前后两半 il_beam_f / il_beam_r，沿 z 拉到够着本格的轮位），扭杆臂改到安装板
# 那层（IL_ARM_X，端头那层，不碰轮轴）接梁中点。轮位怎么排（两头挨着端轮那段等距排满）见 il_layout。
# 轮轴半宽 0.6：转起来的方角离轴 0.85，邻轮位那一层的轮片（外接圆 7、心距 ≥ 8）还隔 0.15 px；梁半高 0.9 包住转着的轮轴。
IL_DZ = 4.0
IL_AXLE_R = 0.6
IL_BEAM_HALF = 0.9
IL_BEAM_END = IL_DZ + 1.0      # 梁建模时从中点往前 / 后伸多远（渲染时沿 z 拉到够着本格轮位）
IL_BEAM_OVER = 0.8             # 梁伸过最外那个轮位轮心多少 px（包住转着的轮轴 0.6 × √2 ≈ 0.85 的大半；相邻格的梁之间 ≥ 轮距 − 1.6）
IL_ARM_X = (0.05, 0.55)        # 交错样式的扭杆臂 x（相对安装板外侧面；端头 0..ARM_X[0] 那层里）
IL_BONES = ("il_a", "il_b", "il_beam_f", "il_beam_r", "il_arm")
IL_TIRE = 0.15      # 钢胎比轮盘面缩进多少 px（侧面看出一圈钢胎）
IL_FACE = 0.84      # 轮盘外接圆 / 钢胎外接圆
IL_BOLT_R, IL_BOLT = 0.62, 0.35   # 螺栓圈半径（× 轮半径）、螺栓半边长 px


def il_layers(kind):
    """IL-1 R1 虎王式双片轮的四层 x 范围（由里到外 1..4）：内侧轮片那半、外侧轮片那半各劈两层（中间留 0.1 px）。
    外排轮位用第 2 / 4 层，内排用第 1 / 3 层：相邻轮位重叠的那截不在同一层。"""
    (a0, a1), (b0, b1) = discs(kind)
    am, bm = (a0 + a1) / 2.0, (b0 + b1) / 2.0
    return (a0, am - 0.05), (am + 0.05, a1), (b0, bm - 0.05), (bm + 0.05, b1)
IL_KIND, IL_BLOCK = "heavy", "track_heavy_interleave"
# CH-1 克里斯蒂悬挂履带（用户 11-02「做一下克里斯蒂悬挂，特点是履带断了还能跑」，轻 / 重各一个新方块；物理同轻 / 重型，断带 / 甩掉后负重轮直接驱动）：
# 负重轮画成 BT / T-34 式大胶胎轮——每片一圈厚胶胎 + 稍凸出的沙色轮盘（一圈 8 个减重孔）+ 大轮毂，骨骼 ch_road 跟 road 同枢轴同姿态
# （渲染器照搬 road 的值、road 不画）；轮径同本型负重轮（下段接地 / 上段环带按它，物理不变）。
CH_BONES = ("ch_road",)
CH_FACE = 0.72      # 轮盘外接圆 / 胶胎外接圆（胶胎圈厚 0.28 R）
CH_DISH = 0.2       # 轮盘凸出胶胎侧面多少 px
CH_HOLE_R, CH_HOLE = 0.55, 0.45  # 减重孔圈半径（× 轮半径）、孔半边长 px（孔从轮盘面里 0.05 起，不跟轮毂盖底面共面）
CH_BLOCKS = {"light": "track_light_christie", "heavy": "track_heavy_christie"}   # 新方块（种类同重型、方块模型同重型，只有物品图标和活动件画法不同）
# VV-1 谢尔曼 VVSS 履带（用户 11-10「做一个谢尔曼 VVSS 那种悬挂」→「另做 VVSS 履带方块」，新方块 track_heavy_vvss，种类 = 重型，物理同重型平衡肘
# （整排强制成组、扳手切不回扭杆），不画静态方块模型）。
# VV-2（用户 11-10「VVSS 悬挂太小了，估计要比轮都大，大概 2x2x1」→「长 2 高 2 宽 1，实际碰撞是 2x1x1，轮子模型可以接到下面，和悬挂联动」）：
# 一组 = 两格长、方块里是大支架（填满方块高），负重轮整排挂到方块下面：VVSS 排自带负重轮下移 VV_DROP（同 TU-1 下移，物理接地跟着往下，车身抬高），
# 支架不随这段自带下移（玩家再加的下移整组照 TU-1 一起往下）。组内车头格画整组（vvss_pose，TrackPose.vvss 同式）——
# 大铸造支架（安装板那层往里到方块内侧面，格界 ±VV_BR_HALF_Z，VV_PIN_Y − VV_BR_LOW .. VV_BR_TOP）+ 立柱顶着托带轮（VV_ROLLER_Y，双片小轮，
# 进环带：上段履带从托带轮上面过，TrackLoop / 预览同式）；两臂从支架底部的销（格界 ±VV_PIN_DZ、高 VV_PIN_Y）斜着往下转到各自轮心并拉伸；
# 中间两根竖的蜗卷弹簧（扭杆摆臂那层）坐在弹簧座上、顶着支架帽：两轮平均上移 × VV_SEAT_GAIN = 弹簧座升高（夹在 −VV_SEAT_LOW .. 弹簧留 VV_SEAT_GAP）。
# 配对按有负重轮的格从车头起两两一组（端格装了大端轮、有负重轮时从第 0 格起，vv_range）。VVSS 不做液气升降（液气目标恒 0：支架 / 托带轮
# 船体固定，升起来上段履带在最外侧托带轮上折得太急，导向齿互碰；谢尔曼本来也没有）。
VV_DROP = 5   # VV-3 原来 9：轮子挂太低，整组又高又窄（托带轮被上段履带高度卡着）；5 时托带轮高正好 1.57 轮径（TM 1.56）
# VV-3（用户 11-10「这个悬挂太丑了，去搜索历史照片」→「也不对，你都没参考清楚」）：照 TM 9-731 图 13-6「Vertical suspension assembly (7520794)」
# + 晚期 VVSS 装配图（theshermantank.com）重做：
# - 负重轮比实车大太多（轮距只比轮径大 2 px）→ VVSS 画小一号的轮（VV_WHEEL_R，轮距 ≈ 1.7 轮径，同实车），轮心往下 VV_WHEEL_DY，
#   底边仍贴着同一条履带（物理 / 环带的圆不变，小轮内切在大圆里）；
# - 支架 = 上面一个宽的方箱 + 下面一条带 3 条竖筋、往下收窄的腿，腿底下是两个臂销（格界 ±VV_PIN_DZ、比轮心高 3.5 = 0.37 轮径）；
# - 两臂从销往外斜向下到轮心（实车约 27°），在轮子外侧，轮心端一颗大螺母；
# - 托带轮装在支架顶后侧的叉形支臂上（正好在后轮上方，VV_ROLLER_DZ）；晚期这套是螺栓装的、两边都能装，
#   左侧整组转 180° 时这一件（骨骼 vv_seat）自己再绕竖轴转 180°，托带轮仍在后面；蜗卷弹簧在支架里（侧面看不见，vv_spring 不画）。
# 比例照 TM 图按轮径 D 量（用户「和原图的轮和悬挂比例都不一样」）：组内轮距 1.73 D、销比轮心高 0.33 D、支架顶比轮心高 1.41 D（这里 1.33 D，再高端轮压低时上段导向齿压到顶板）、方箱宽 1.05 D、
# 腿底宽 0.48 D。格距 16 px 定死 → D = 11（r 5.5），组内两轮各往外挪 VV_WHEEL_DZ 1.2（组内轮距 18.4 = 1.67 D，相邻两组轮子还隔 2.6 px）。
VV_WHEEL_R, VV_WHEEL_DY, VV_WHEEL_DZ = 5.5, 1.5, 1.2            # VVSS 负重轮胶胎外接圆 / 轮心比物理轮心低（7 − 5.5，底边同高）/ 组内往外挪
VV_PIN_Y, VV_PIN_DZ = HUB_Y - VV_DROP - VV_WHEEL_DY + 3.6, 1.3
VV_LEG_Y, VV_LEG_HALF = (-1.9, 5.0), (2.65, 3.7)                # 支架腿：底 / 顶高、底 / 顶半宽（格界 ±；外轮廓线一直延到方箱顶）
VV_BOX_Y, VV_BOX_HALF, VV_TOP_HALF = (7.3, 9.7), 6.1, 6.3      # 上面方箱 + 顶板（沙色，9.7..10.1；顶比轮心高 1.33 D、宽 1.1 D；再高端轮压低时上段履带导向齿压到顶板）
VV_BOX_CH = 1.5               # 方箱 / 顶板上角 45° 倒角（实车铸件圆角；端轮压低时上段履带的导向齿从角上过）
VV_BR_IN = 2.0                 # 支架从车体那侧（安装板外侧面往里）伸多少 px（VVSS 没有安装板）
VV_ARM_OUT, VV_FACE_OUT = (0.3, 1.1), (1.15, 1.6)              # 两臂 / 支架外侧面板 x（相对外片胶胎外侧面 b1；臂夹在支架芯和外侧面板之间）
VV_RIB_Z, VV_RIB_HALF, VV_RIB_Y = (-1.45, 0.0, 1.45), 0.4, (0.1, 9.5)    # 外侧面板 3 条竖筋
VV_ARM_HALF = 1.2              # 下臂（TM 图 K，销 → 轮心那条线居中）半高；原来 0.85 太细（用户「连接杆太小了」）
VV_RIB_TOP, VV_RIB_END, VV_RIB_T, VV_ARM_EYE = 3.0, 0.85, 2.2, 1.5   # 补强筋（TM 图 G，用户「不是分开的而是补强、不要圆形」）：销前 0.6 处比那条线高 3、
#   斜着收到臂长 0.85 处并进下臂上沿；斜块厚 2.2（下沿埋在下臂里）；轮心端圆眼半径
VV_SHOULDER_Y = 5.0            # 方箱底下两肩斜着收到腿上（实车方箱下沿是斜的；负重轮压到顶轮顶 3.34）
VV_ROLLER_DZ = 9.0             # 托带轮在格界后面多远（正好在后轮上方；车尾大端轮往里也让得开）
VV_WEDGE = 3.0                 # 梯形斜边那块的厚度（转 ±φ，盖住中间块的边）
VV_ROLLER_Y, VV_ROLLER_R = 12.6, 3.0   # 托带轮顶 = 上段履带内表面 15.6；半径够大（2.8 时相邻导向齿在轮上互碰 0.06），导向齿（2 px）从轮轴上面过、相邻履带板在它上面不互碰
VV_ROLLER_TOUCH = 0.05         # 上段履带中心线离托带轮圆 ≤ 这么多 px（压在它上面）才画托带轮 + 支臂（TrackPose 同值）
VV_CAP_Y, VV_CAP, VV_CAP_HALF_Z = 8.6, 0.8, 2.4
VV_SEAT_Y, VV_SEAT_HALF = 1.4, (2.3, 0.35)
VV_SEAT_GAIN, VV_SEAT_GAP, VV_SEAT_LOW = 0.4, 0.5, 1.5
VV_SPRING_DZ, VV_SPRING_R, VV_COILS = 1.15, 1.0, 6
VV_BONES = ("vv_bracket", "vv_arm_f", "vv_arm_r", "vv_seat", "vv_spring", "vv_roller")
# 谢尔曼式负重轮（骨骼 vv_road，同 road 枢轴同姿态，渲染器照搬 road 的值、road 不画；VVSS 整排都换）：每片一圈胶胎 + 外片外侧一圈暗色凹面、
# 6 根沙色辐条（VV_SPOKES 根过轮心的条 = 6 根）+ 轮毂盖；轮径同本型负重轮（下段接地 / 上段环带 / 物理不变）。
VV_ROAD_BONES = ("vv_road",)
VV_FACE, VV_SPOKES, VV_SPOKE_HALF = 0.76, 3, 0.45
VV_KIND, VV_BLOCK = "heavy", "track_heavy_vvss"
# VB-1 大号 VVSS（新方块 track_heavy_vvss_big，配 BE-1 的 0.75 半径大端轮；用户 11-11「一组跨 4 格」）：小号整组（支架 / 两臂 / 托带轮支臂 / 托带轮 /
# 辐条轮）在侧视平面（y、z）放大 VVB_S，x 不放大（履带宽度不变）；两只大轮正好在格界上（组头格 z +8 / +40），支架在 +24。物理照旧每格一个负重轮、
# VVSS 两两配对；画面上相邻两对 = 一大组（组头画整组，两只大轮的高 = 各自那对两格的平均）；凑不成大组的照小号画。
VVB_S = 16.0 / (8.0 + VV_WHEEL_DZ)                     # 小号轮心离组中心 9.2 → 16
VVB_WHEEL_R = VV_WHEEL_R * VVB_S                         # 9.57：大轮胶胎外接圆
VVB_WHEEL_DY = VV_WHEEL_R + VV_WHEEL_DY - VVB_WHEEL_R    # 大轮轮心比物理轮心低多少（负 = 高 2.57）：底边贴物理轮底
VVB_DROP = 24                                            # 自带负重轮下移 px（托带轮顶仍在方块顶下面；整条约 2.8 格高）
VV_HUB = HUB_Y - VV_DROP - VV_WHEEL_DY                   # 小号组的放大参考点：静止小轮轮心高、组中心 z 8
VVB_HUB = HUB_Y - VVB_DROP - VVB_WHEEL_DY                # 大号：静止大轮轮心高、组中心 z 24
VVB_PIN_Y, VVB_PIN_DZ = VVB_HUB + VVB_S * (VV_PIN_Y - VV_HUB), VVB_S * VV_PIN_DZ
VVB_ROLLER_Y, VVB_ROLLER_R, VVB_ROLLER_Z = VVB_HUB + VVB_S * (VV_ROLLER_Y - VV_HUB), VVB_S * VV_ROLLER_R, 24.0 + VVB_S * VV_ROLLER_DZ
VVB_BONES = ("vvb_bracket", "vvb_arm_f", "vvb_arm_r", "vvb_seat", "vvb_roller", "vvb_road_f", "vvb_road_r")
VVB_BLOCK = "track_heavy_vvss_big"
VVB_BOX_CH = 2.3               # 大号方箱 / 顶板上角倒角（小号尺寸，放大前）：上段从第一组托带轮斜着下到低的大端轮时从支架前上角过
# IB-1 大号交错负重轮（新方块 track_heavy_interleave_big；用户 11-12「做一个大号的交错负重轮，玩家能自己叠几层，但不超过履带宽度，越多开的越稳」
# →「同大端轮（半径 12 px）」「颠簸更小 + 更重」「就用负重轮方块点一下就行了」）：虎式（Schachtellaufwerk）大胶胎负重轮：胶胎外接圆 IB_R、
# 轮心比物理轮心高 IB_DY（底边贴物理轮底）。轮轴同 IL-1 R2 排法（ib_layout）：两头离端轮心（只看前后距离）≥ IB_R + 端轮外缘 + 0.3 之间等距排满、
# 轮距 ≥ ib_min_gap（邻轴从对面那排的层里穿过、让开那排轮缘），第 k 根归最近的有轮格（每格最多两根，挂在本格短梁上、同本格高）；k 偶数 = 外排
# （第 0 / 2 层）、奇数 = 内排（第 1 / 3 层）（层 = 导向齿两边各劈 L 片，由外往里数；同一层隔一根轴 ≥ 25.9 > 24 不碰）。L = 整排最少的层数（1–4，
# 方块状态 layers，拿同一个方块点一下加一层）：1 层只有外排。自带负重轮下移 IB_DROP（扭杆枢轴不随这段）。物理照旧每格一个负重轮。
IB_R, IB_DY, IB_DROP = 12.0, 5.0, 10   # IB_DY = IB_R − road_r(heavy)；IB_DROP：压到底时上段外表面 ≈ 方块顶（16.2）
IB_SIDES, IB_MAX, IB_GAP = 16, 4, 0.1  # 16 边形（同大端轮）；最多 4 层（一层 ≈ 0.86 px）；相邻两层之间留 0.1 px
IB_BOLTS = 10                 # 外排最外那片一圈螺栓（内排不加：邻轴的外排轮缘离这根轴只有轮距 − IB_R ≈ 1 px）
IB_HUB = ((3.6, 0.3, "rim_idler"), (2.3, 0.7, "rim_road"))   # 外排轮毂：法兰（外接圆、凸出外片 px、纯色材质）+ 轮毂盖，16 边形整面平
IB_HUB_BOLTS, IB_HUB_BOLT = 8, 0.22   # 法兰上的小螺栓：颗数、半边长 px
IB_TIRE = 0.2                 # 胶胎侧面比轮盘面缩进
# 纯色材质（texture.py 整格一个颜色）：多边形 flat 时各块侧面共面也看不出闪（同色同法线），不用逐块错开（错开的台阶从斜面看是一条条白细线）
FLAT_MATS = ("rubber_flat", "rim_road", "rim_idler", "spr_root", "arm_end", "vv_cast")
IB_BONES = ("ib1a", "ib2a", "ib2b", "ib3a", "ib3b", "ib4a", "ib4b")
# 用户「这么大个轮子配这么小的扭杆悬挂太抽象了」「扭杆悬挂太丑、斑点一样的东西是什么，看历史照片」：照 tiger1.info（Suspension-main-axes /
# Torsion-bars / Hub-for-wheel-2）的虎式车体侧壁 + 摇臂：侧壁上大圆孔带铜色衬套圈，伸出粗圆柱摇臂轴（ib_piv_a / ib_piv_b：只平移，不跟臂拉伸），
# 实心杠杆摇臂往后下方斜着接到轮轴（ib_arm_a / ib_arm_b：转到指向轮心、沿臂拉伸），轮端圆柱轮毂座随轮转（在大轮骨骼里）；扭杆在车体里看不见，
# 素钢色、不用扭杆端头的格子贴图。枢轴在轴前 IB_ARM_DZ、高 IB_PIV_Y（只随玩家再加的下移）。不做液气（同 VVSS）。
IB_ARM_BONES = ("ib_arm_a", "ib_arm_b", "ib_piv_a", "ib_piv_b")
IB_ARM_DZ, IB_PIV_Y = 8.0, 2.0
IB_LEVER_X = (-6.4, -4.75)    # 摇臂 x（右侧坐标；车体侧壁 −8、里侧轮片从 −4.5 起）
IB_ARM_HALF, IB_PIV_R, IB_RING_R, IB_SPIN_R = 1.4, 2.4, 3.2, 1.9   # 摇臂半高、摇臂轴 / 衬套圈 / 轮毂座外接圆（16 边；最小轮距时邻轴的轴和轮毂座还隔 0.6 px）
IB_KIND, IB_BLOCK = "heavy", "track_heavy_interleave_big"
IB_PEG_GAP = 0.01             # 大轮抬到接地外形的峰上方这么多（漏斗留缝）
IB_PEG_R = 4.0                # 抬大轮时峰当成这么大的小圆（一节履带板）：过峰角的折角压在板互碰（≈ 30°）以内
IB_DAMP = 0.35                 # 阻尼 × (1 + IB_DAMP × (层 − 1))（WheelTune.damp）
IB_MASS, IB_MASS_LAYER = 1000.0, 400.0   # VS 方块质量 kg = IB_MASS + IB_MASS_LAYER × (层 − 1)
# BE-1 大诱导轮 / 大主动轮（用户 11-10「做更大的履带主动轮和诱导轮，半径大概 0.75，不用做侧裙，只要悬挂和轮主体」「也不需要内侧的那个板子」；
# 「单独的端轮方块」「主动轮玩家自定义想放哪放哪」「物理同重型履带」）：新方块 track_big_idler / track_big_sprocket，放在重型履带排车头格正前方 /
# 车尾格正后方一格（同朝向同侧）→ 那一头的端轮换成大轮（角色按方块：车头放大主动轮 = 前驱）。端轮参数按端可换（end_rho / end_y / end_dz0 /
# end_is_idler，code 0 = 原来的小端轮、BIG_IDLER / BIG_SPROCKET = 大轮；TrackPose / TrackLoop / 预览同式）：
# 节圆 = BIG_TEETH × 节距 / 2π（轮缘 / 齿尖 ≈ 11.8 px ≈ 0.75 格），轮心在大轮方块中心（离端格中心 BIG_DZ = 16 px，再加扳手 dz）、高 BIG_Y（+ 扳手 dy）：
# 端格负重轮刚好让开、履带底离地 ≈ 5.6 px（谢尔曼式抬高的前轮）。大轮随端格上下（同小端轮 end_lift）。只有重型排能装（轮片 x 按重型）。
BIG_TEETH, BIG_Y, BIG_DZ = 21, 12.5, 16.0
BIG_IDLER, BIG_SPROCKET = 1, 2
BIG_KIND = "heavy"
BIG_BLOCKS = {BIG_IDLER: "track_big_idler", BIG_SPROCKET: "track_big_sprocket"}
# 用户 11-10「其实也不需要内侧的那个板子」：VVSS 方块不画静态方块模型（没有安装板 / 侧裙 / 挡泥板，方块状态 skirt 恒 false），只剩悬挂和轮子（GeckoLib）。

KINDS = {
    "light": {"id": "track_l", "block": "track_light", "radius": 7.0 / 16, "travel": 0.30, "sag": 0.35, "lat_grip": 0.6,
              "belt": 2.0, "x0": -3.0, "x1": 5.0, "plate": -4.0, "top_y": 11.0, "idler_rho": 6.0, "teeth": 10,
              "horn": 1.5, "tooth": 1.4, "item_scale": 0.9, "arm_len": 6.5, "arm_dy": -0.3, "idler_pivot": (4.0, -0.5),
              "bogie_pin_dy": 2.0},
    "heavy": {"id": "track_h", "block": "track_heavy", "radius": 10.0 / 16, "travel": 0.40, "sag": 0.35, "lat_grip": 0.6,
              "belt": 3.0, "x0": -5.0, "x1": 5.0, "plate": -6.0, "top_y": 12.7, "idler_rho": 8.5, "teeth": 14,
              "horn": 2.0, "tooth": 1.8, "item_scale": 0.66, "arm_len": 6.5, "arm_dy": -0.3, "idler_pivot": (4.0, -0.5),
              "bogie_pin_dy": 2.5},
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
    """减震 px（TrackPose.susp）：下限 = 全伸 − 平衡肘臂下垂行程 bogie_droop（TR-6 F R3：平衡肘格压缩可为负；其他格压缩 ≥ 0，不受影响）。"""
    sc = static_comp(kind)
    return max(-sc * PX - bogie_droop(kind), min(susp_max(kind), (compression - sc) * PX))


BOGIE_DROOP = 3.0


def bogie_droop(kind):
    """平衡肘臂下垂行程 px（TrackPose.bogieDroop 同式）：TR-6 F R4 两型都 3 px（过 1 格台阶时组内另一轮要比独立臂全伸再往下够 2.5–3 px
    才着得到地；R3 按镜像几何轻 1.44 / 重 0.5 px 时轻型组内离地比例 0.176、重型离地次数 178，扭杆 0.012 / 160）。"""
    return BOGIE_DROOP


# ---------------- 端轮可调 + 整圈履带（TR-2；vehicle/wheel/TrackLoop.java / TrackPose.java 同式） ----------------

END_DY = (-2, 32)    # 端轮（车头格诱导轮 / 车尾格主动轮）上下可调 px，正 = 向上（扳手，同挂架武器的微调）
END_DZ = (0, 24)     # 前后可调 px，正 = 向排外（诱导轮往前、主动轮往后）；不许往里收（重型两格时诱导轮会碰主动轮）
DROP_MIN, DROP_MAX = 0, 512   # TU-1 A 负重轮整排下移 px（TrackPose.DROP_MIN / DROP_MAX）：负重轮连同扭杆 / 平衡肘 / 液气往下，端轮留在方块上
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


def big_rho():
    """BE-1 大端轮节圆（履带中心线）半径 px：BIG_TEETH 齿 × 节距 / 2π（大诱导轮同径）。"""
    return BIG_TEETH * LINK_PITCH / (2.0 * math.pi)


def end_rho(kind, front, code=0):
    """端轮处履带中心线半径 px：code 0 = 原来的小端轮（车头诱导轮 / 车尾主动轮），否则大端轮（TrackPose.endRho 同式）。"""
    return big_rho() if code else (KINDS[kind]["idler_rho"] if front else sprocket_rho(kind))


def end_y(kind, front, code=0):
    """端轮心高 px（扳手 dy 0、液气 0）。"""
    return BIG_Y if code else (idler_y(kind) if front else sprocket_y(kind))


def end_dz0(code=0):
    """端轮心离端格中心往排外多远 px（扳手 dz 0）：大端轮在相邻那格（大轮方块）中心。"""
    return BIG_DZ if code else 0.0


def end_is_idler(front, code=0):
    """这一头的端轮是诱导轮（否则主动轮）：小端轮按位置（车头诱导轮），大端轮按方块。"""
    return code == BIG_IDLER or (code == 0 and front)


def climb_blocks(kind, front, dy, code=0):
    """端轮抬高后的越障高度（格）：端轮中心离地 × 0.9，夹在 1..2 格（默认 = 原台阶辅助 1 格）。前进看诱导轮、倒车看主动轮。"""
    cy = end_y(kind, front, code) + dy
    return max(1.0, min(CLIMB_MAX, CLIMB_GAIN * (cy + r_px(kind) - HUB_Y) / PX))


def end_wheel_r(kind, front, code=0):
    """端轮最外缘半径 px（诱导轮轮缘 / 主动轮齿尖）。"""
    return end_rho(kind, front, code) - belt(kind) / 2.0 - 0.05


def end_road(kind, front, dy, dz, code=0):
    """端格也画负重轮（端格接地外形多一个格中心的圆）：端轮挪开到碰不到本格负重轮（留 0.3 px）。TR-3 起端轮与负重轮同挂本格扭杆、
    一起上下，只看相对位置。默认位置不画（R2 外形）；大端轮默认位置画。"""
    ey = end_y(kind, front, code) + dy - HUB_Y
    ez = dz + end_dz0(code)
    return math.sqrt(float(ez) * ez + ey * ey) >= road_r(kind) + end_wheel_r(kind, front, code) + 0.3


def loop_dy(dy, drop=0, code=0):
    """TU-1 A 端轮在环带系里的 dy（TrackPose.loopDy 同式）：扳手 dy + 下移（小端轮留在方块上）；BE-1 大端轮跟负重轮一起下移，不加。"""
    return dy if code else dy + drop


def ib_layer_x(kind, layers, j):
    """IB-1 L 层时第 j 层（由外往里数，0 = 最外）的两片 x 范围（导向齿里侧那半、外侧那半）：每半边等分 L 片、片间留 IB_GAP。"""
    out = []
    for h0, h1 in discs(kind):
        w = (h1 - h0 - IB_GAP * (layers - 1)) / layers
        x1 = h1 - j * (w + IB_GAP)
        out.append((x1 - w, x1))
    return tuple(out)


def ib_bone(layers, i):
    """IB-1 第 i 格（车头起）画哪个模板骨骼：偶数格 ib{L}a（第 0 / 2 层，外排），奇数格 ib{L}b（第 1 / 3 层）；1 层的奇数格没有轮 → None。"""
    p = i % 2
    return "ib%d%s" % (layers, "ab"[p]) if 1 <= layers <= IB_MAX and p < layers else None


def ib_arm_len():
    """IB-1 拖曳臂建模长度 = 静载（减震 0、玩家没下移）时枢轴到大轮轮心的距离（静载不拉伸）。"""
    return math.hypot(IB_ARM_DZ, HUB_Y + IB_DY - IB_DROP - IB_PIV_Y)


def ib_min_gap():
    """IB-1 最小轮距 px：邻轴（半宽 IL_AXLE_R，转起来方角离轴 √2 倍）穿过对面那排的层，让开那排轮缘（IB_R）+ 0.1（同 il_min_gap）。"""
    return IB_R + IL_AXLE_R * math.sqrt(2.0) + 0.1


def ib_layout(kind, n, rf, rb, dzf, dzr, big=(0, 0)):
    """IB-1 一排的大轮轮轴 [(外排那根的格内 z, 内排那根的格内 z, 外排没有, 内排没有)]（下标 = 格，0 = 车头，右侧坐标车头 −z）；
    TrackPose.ibLayout / 预览 ibLayout 同式。两头离端轮心 ≥ IB_R + 端轮外缘 + 0.3（只看前后距离：端轮、大轮随不同格上下也碰不到）之间等距排满，
    轮距 ≥ ib_min_gap；第 k 根（车头起）归最近的有轮格（有负重轮：中间格、端格要 rf / rb；单调、每格最多两根，满了往后一格），k 偶数 = 外排。"""
    road = [0 < i < n - 1 or (i == 0 and rf) or (i == n - 1 and rb) for i in range(n)] if n > 1 else [False]
    cells = [i for i in range(n) if road[i]]
    out = [(0.0, 0.0, True, True) for _ in range(n)]
    if not cells:
        return out
    zc = [-16.0 * (n - 1 - i) for i in range(n)]
    first = zc[0] - dzf - end_dz0(big[0]) + IB_R + end_wheel_r(kind, True, big[0]) + 0.3
    last = zc[n - 1] + dzr + end_dz0(big[1]) - IB_R - end_wheel_r(kind, False, big[1]) - 0.3
    if last < first:
        return out
    m = min(2 * len(cells), int(math.floor((last - first) / ib_min_gap() + 1e-9)) + 1)
    pos = [(first + last) / 2.0] if m == 1 else [first + k * (last - first) / (m - 1) for k in range(m)]
    slots = {i: [0.0, 0.0, True, True] for i in cells}
    used = {i: 0 for i in cells}
    j = 0
    for k, z in enumerate(pos):
        while j + 1 < len(cells) and (abs(z - zc[cells[j + 1]]) < abs(z - zc[cells[j]]) or used[cells[j]] >= 2):
            j += 1
        i = cells[j]
        used[i] += 1
        r = k % 2
        slots[i][r] = z - zc[i]
        slots[i][2 + r] = False
    for i in cells:
        out[i] = tuple(slots[i])
    return out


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


def seat_z(z):
    """M1 诱导轮座（曲柄枢轴，液气 0）前后 z 夹在安装板面里（TrackPose.seatZ）。"""
    return max(-(PLATE_HALF - TBAR_R), min(PLATE_HALF - TBAR_R, z))


def seat_y(y):
    """M1 诱导轮座高 y 夹在安装板面里（TrackPose.seatY）。"""
    return max(TBAR_R, min(PLATE_TOP - TBAR_R, y))


def arm_aim(pz, py, hz, hy, length):
    """摆臂骨骼（建模：枢轴 (pz, py) 起沿 +z 长 length）转到指向轮心 (hz, hy) 并沿臂拉伸：(rotX, scaleZ)。
    GeckoLib 绕 +X 右手转 θ 把 (0, 0, 1) 转到 (0, −sin θ, cos θ)。"""
    dz, dy = hz - pz, hy - py
    return math.atan2(-dy, dz), math.sqrt(dz * dz + dy * dy) / length


def shoe(kind, ctype, dy, dz, code=0):
    """TR-3 物理接地外形 [(s, y, r)]（m，相对本格轮心，s 正 = 车头，按 s 从后到前）；TrackPose.shoe 同式。单独一格 → None（圆轮）。
    code：BE-1 这一头的大端轮（0 = 小端轮）。"""
    if ctype == SINGLE:
        return None
    r, l = KINDS[kind]["radius"], FLAT_HALF / PX
    if ctype == MID:
        return [(-l, 0.0, r), (l, 0.0, r)]
    front = ctype == FRONT_END
    ey = (end_y(kind, front, code) + dy - HUB_Y) / PX
    er = (end_rho(kind, front, code) + belt(kind) / 2.0) / PX
    ez = dz + end_dz0(code)
    es = (ez if front else -ez) / PX
    road = end_road(kind, front, dy, dz, code)
    if front:
        return [(-l, 0.0, r)] + ([(0.0, 0.0, r)] if road else []) + [(es, ey, er)]
    return [(es, ey, er)] + ([(0.0, 0.0, r)] if road else []) + [(l, 0.0, r)]


def row_circles(kind, us, front_off=(0, 0), rear_off=(0, 0), lifts=None, lost=None, big=(0, 0), vv=False, vvb=False, ib=0):
    """整排履带的圆 [(z, y, ρ, 角色, 格号)]（右侧坐标：排尾格中心 z 0，车头格 z −16(n−1)，车头 −z；格号 0 = 车头格）。us[i]：第 i 格
    （0 = 车头）减震 px；ρ = 履带中心线半径（接地圆 = 接地半径 − 半个履带厚）。
    一格：主动轮一整圈。多格（从车头到车尾）：诱导轮（+ 可调 dy / dz，随车头格上下）、车头格（[格中心] + 靠里格界）、
    中间格（格界 ±7.5 px 两个接地圆 + 格中心负重轮）、车尾格（靠里格界 + [格中心]）、主动轮（随车尾格上下）。
    角色：idler / sprocket；contact = 物理接地外形（TrackPose.shoe）的圆，那里没有轮子；road = 端格挪开端轮后画的负重轮（也在接地外形里）；
    wheel = 中间格的负重轮（压着履带，不在接地外形里）。lifts = (车头端轮, 车尾端轮) 上下 px（end_lift），默认 = 两端格减震。
    TR-5 lost[i] = 第 i 格负重轮打坏（TRACK_LOST，不接地）：这格不出接地圆 / 负重轮（端轮照旧）。
    BE-1 big = (车头, 车尾) 大端轮 code（0 = 小端轮）：那一头的端轮圆换成大轮（半径 / 高 / 往排外的距离 / 角色按 end_*）。
    VV-2 vv = VVSS 排：每组（vv_range 从车头两两一组）组内车头格后面加一个托带轮圆（角色 roller，格界、环带系高 VV_ROLLER_Y + VV_DROP，
    船体固定、不随减震 / 液气；不压下段、不进接地外形，上段凸包从它上面过）。
    VB-1 vvb = 大号 VVSS 排（vv 也是 True）：大组（vvb_lead）里的格不往外挪、不加小托带轮；组头格后面加一个大托带轮圆（组中心后、放大的高 / 半径）。
    IB-1 ib = 大号交错负重轮排的层数（0 = 不是）：每根画出来的大轮轴（ib_layout；1 层只有外排）在本格圆后面加一个大轮圆（角色 wheel：
    压下段、不进接地外形、上段凸包从它上面过；本格高 + IB_DY、半径 IB_R + 半个履带厚，底边同负重轮圆）。"""
    n = len(us)
    if n == 1:
        return [(0.0, single_centre(kind, us[0]), sprocket_rho(kind), "sprocket", 0)]
    rr, h = contact_r(kind), FLAT_HALF
    zc = [-16.0 * (n - 1 - i) for i in range(n)]
    (dyf, dzf), (dyr, dzr) = front_off, rear_off
    lf, lr = lifts if lifts is not None else (us[0], us[n - 1])
    bf, bb = big
    rf, rb = end_road(kind, True, dyf, dzf, bf), end_road(kind, False, dyr, dzr, bb)
    rollers, ws, brollers, uy = set(), [0.0] * n, set(), list(us)
    if vv:
        lo, hi = vv_range(n, rf and bf != 0, rb and bb != 0)
        inbig = {i for i in range(n) if vvb and vvb_lead(i, lo, hi) >= 0}
        brollers = {i for i in inbig if vvb_lead(i, lo, hi) == i}
        rollers = {i for i in range(n) if bogie_mate(i, n, lo, hi) > i and i not in inbig}
        # VV-3 成组的两只轮各往外挪 VV_WHEEL_DZ（组内车头那格往车头）：负重轮圆跟着挪，履带绕着画出来的轮子（VB-1 大组不挪）
        ws = [0.0 if bogie_mate(i, n, lo, hi) < 0 or i in inbig else (-VV_WHEEL_DZ if bogie_mate(i, n, lo, hi) > i else VV_WHEEL_DZ) for i in range(n)]
        # VB-1 大组的一对 = 一只大轮：两格的圆都按这对的平均高（同画出来的大轮；物理照旧每格各自）
        for i in inbig:
            a = i if bogie_mate(i, n, lo, hi) > i else i - 1
            uy[i] = (us[a] + us[a + 1]) / 2.0
    lay = ib_layout(kind, n, rf, rb, dzf, dzr, big) if ib else None
    ins = []
    out = [(zc[0] - dzf - end_dz0(bf), end_y(kind, True, bf) + dyf + lf, end_rho(kind, True, bf), "idler" if end_is_idler(True, bf) else "sprocket", 0)]
    for i in range(n):
        if lost is not None and lost[i]:
            if i in rollers:   # 托带轮船体固定，负重轮打坏照旧
                out.append((zc[i] + 8.0 + VV_ROLLER_DZ, VV_ROLLER_Y + VV_DROP, VV_ROLLER_R + belt(kind) / 2.0, "roller", i))
            if i in brollers:
                out.append((zc[i] + VVB_ROLLER_Z, VVB_ROLLER_Y + VVB_DROP, VVB_ROLLER_R + belt(kind) / 2.0, "roller", i))
            continue
        y = HUB_Y + uy[i]
        zs = []
        if lay is not None:
            oa, ob, ha, hb = lay[i]
            zs = sorted(([oa] if not ha else []) + ([ob] if not hb and ib >= 2 else []))
        if i == 0:
            out += ([(zc[i] + ws[i], y, rr, "road", i)] if rf else []) + [(zc[i] + h, y, rr, "contact", i)]
        elif i == n - 1:
            out += [(zc[i] - h, y, rr, "contact", i)] + ([(zc[i] + ws[i], y, rr, "road", i)] if rb else [])
        else:   # IB-1 有大轮的中间格不出本格负重轮圆（大轮圆压下段；两个圆底贴同一条线时漏斗会在它们之间来回）
            out += [(zc[i] - h, y, rr, "contact", i)] + ([] if zs else [(zc[i] + ws[i], y, rr, "wheel", i)]) + [(zc[i] + h, y, rr, "contact", i)]
        if zs:
            ins.append((len(out), i, y, zs))
        if i in rollers:
            out.append((zc[i] + 8.0 + VV_ROLLER_DZ, VV_ROLLER_Y + VV_DROP, VV_ROLLER_R + belt(kind) / 2.0, "roller", i))
        if i in brollers:
            out.append((zc[i] + VVB_ROLLER_Z, VVB_ROLLER_Y + VVB_DROP, VVB_ROLLER_R + belt(kind) / 2.0, "roller", i))
    out.append((zc[n - 1] + dzr + end_dz0(bb), end_y(kind, False, bb) + dyr + lr, end_rho(kind, False, bb),
                "idler" if end_is_idler(False, bb) else "sprocket", n - 1))
    if ins:
        # IB-1 大轮按本格高；骑在格界上、旁边那格接地外形更高时，抬到刚好在那格地面的峰（_pegs，同环带）上方 IB_PEG_GAP（大轮压着履带，
        # 不抬的话要履带同时在大轮下面、峰上面，没解）
        R, pegs = IB_R + belt(kind) / 2.0, _pegs(out)
        for at, i, y, zs in reversed(ins):
            add = []
            for o in zs:
                z, yc = zc[i] + o, y + IB_DY + IB_PEG_GAP   # 底边比本格负重轮 / 接地圆高一点：两个压履带的圆不贴同一条线（漏斗会在它们之间来回）
                for pz, py in pegs:   # 峰按半径 IB_PEG_R 的小圆让开（顶在峰上）：履带过峰角最多折一点，不贴着大轮陡的那段急折
                    Rq = R + IB_PEG_R
                    if abs(pz - z) < Rq:
                        yc = max(yc, py - IB_PEG_R + math.sqrt(Rq * Rq - (pz - z) * (pz - z)) + IB_PEG_GAP)
                add.append((z, yc, R, "wheel", i))
            out[at:at] = add
    return out


def ib_lifts(kind, circles, us, lay):
    """IB-1 每格两根大轮轴比本格高（+ IB_DY）多抬了多少 px：[(外排, 内排)]（row_circles 抬到峰上方那份；渲染器按它画）。
    us = 环带用的各格减震 px，lay = ib_layout()；外排 / 内排按格内 z 认（外排那根在 lay 里没被挂掉、格内 z 相同）。TrackLoop.ibLifts 同式。"""
    n = len(us)
    out = [[0.0, 0.0] for _ in range(n)]
    for c in circles:
        if c[3] != "wheel" or c[2] <= contact_r(kind) + EPS:
            continue
        i = c[4]
        o = c[0] + 16.0 * (n - 1 - i)
        r = 0 if not lay[i][2] and abs(o - lay[i][0]) < 1e-6 else 1
        out[i][r] = c[1] - (HUB_Y + us[i] + IB_DY)
    return [tuple(v) for v in out]


def shadowed(circles):
    """IB-1 跟更大的负重轮圆（大轮）相交、前后又整个落在大圆跨度里（|Δz| + r ≤ R）的小 road / wheel / 接地圆：不压履带、不画（只留在
    接地外形里）。返回这些圆的下标。这种小圆底部从大圆下面露出来时下段包络是 大 → 小 → 大，漏斗在两者之间来回（端格接地圆 / 没挂大轮那格的
    负重轮圆挨着邻格大轮时）；伸出大圆前后的小圆照常压（被顶高的格要靠它把下段压成圆弧，不然只剩接地外形的尖峰、履带板急折互碰）。
    这些小圆在大号交错排里本来就不画；圆全一样大的排（其余所有履带）没有这种圆。TrackLoop.shadowed 同式。"""
    big = [c for c in circles if c[3] in ("road", "wheel")]
    out = set()
    for i, c in enumerate(circles):
        if c[3] not in ("road", "wheel", "contact"):
            continue
        for b in big:
            if b[2] > c[2] + EPS and math.hypot(b[0] - c[0], b[1] - c[1]) < b[2] + c[2] and abs(b[0] - c[0]) + c[2] <= b[2]:
                out.add(i)
                break
    return out


def loop_presses(circles):
    """TR-5 压着履带的圆（履带从它们下面过、不许进去）：诱导轮 / 主动轮 / 负重轮；端格没画负重轮时它靠里那个接地圆也压
    （端格下段照原来平着压地，静载环带与 TR-4 同形）。IB-1 跟大轮圆相交 / 被它包住的小圆不压（shadowed）。"""
    wheeled = {c[4] for c in circles if c[3] in ("road", "wheel")}
    sh = shadowed(circles)
    return [i for i, c in enumerate(circles)
            if (c[3] in ("idler", "sprocket", "road", "wheel") or (c[3] == "contact" and c[4] not in wheeled)) and i not in sh]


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


def _gtan(a, b):
    """a → b 的公切线走向角 θ（a、b = (z, y, R)：R > 0 = 圆在线左侧（履带从它下面过），R = 0 = 点）；点在圆上 / 圆里 → 过最近圆周点的切线；重合 → None。"""
    dz, dy = b[0] - a[0], b[1] - a[1]
    dist = math.sqrt(dz * dz + dy * dy)
    if dist < 1e-12:
        return None
    return math.atan2(dy, dz) - math.asin(max(-1.0, min(1.0, (b[2] - a[2]) / dist)))


def _hull_next(circles, cur, phi, skip=None):
    """包裹法一步：从圆 cur（进来时外法线角 phi）出发，取外公切线转角最小的下一个圆（并列取最远）；没有 → (-1, None)。"""
    best, bt, bl, bphi = -1, 0.0, 0.0, None
    for j in range(len(circles)):
        if j == cur or (skip is not None and j in skip):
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
    return best, bphi


def _convex(circles):
    """圆组的凸包圆序（包裹法：从最低点所在的圆出发，并列取最靠前），退化时用。"""
    n = len(circles)
    start = 0
    for i in range(1, n):
        bi, bs = circles[i][1] - circles[i][2], circles[start][1] - circles[start][2]
        if bi < bs - EPS or (abs(bi - bs) <= EPS and circles[i][0] < circles[start][0]):
            start = i
    seq, cur, phi = [], start, -math.pi / 2
    for _ in range(n + 1):
        nxt, t = _hull_next(circles, cur, phi)
        if nxt < 0:
            break
        seq.append(cur)
        cur, phi = nxt, t
        if cur == start:
            break
    return seq


def _dir(phi):
    """外法线角 phi 的切线走向 (tz, ty)（环在左手边）。"""
    return -math.sin(phi), math.cos(phi)


def _kink(c, phi_in, phi_out):
    """凹折点：进来、出去两条外公切线的交点 (z, y)；近平行 → None。"""
    z, y, r = c[:3]
    pz, py = z + r * math.cos(phi_in), y + r * math.sin(phi_in)
    qz, qy = z + r * math.cos(phi_out), y + r * math.sin(phi_out)
    az, ay = _dir(phi_in)
    bz, by = _dir(phi_out)
    den = az * by - ay * bz
    if abs(den) < 1e-9:
        return None
    a = ((qz - pz) * by - (qy - py) * bz) / den
    return pz + az * a, py + ay * a


def _shoe(circles, idx):
    """一格物理接地外形（相邻两圆的凸包连成一串，TrackPose.shoe 同式）的下轮廓：(圆号, 切线法角, 出点, 入点, 峰, 是不是折点)。
    中间的圆右转 → 两条切线交点折弯（峰）；一个圆包住另一个 / 折点越过前后切点 → 去掉那个圆（不去两头）重算；去不掉 → None。"""
    idx = list(idx)
    while len(idx) >= 2:
        m = len(idx)
        phis, drop = [], -1
        for j in range(m - 1):
            t = _tangent(circles[idx[j]], circles[idx[j + 1]])
            if t is None:
                drop = j + 1 if circles[idx[j + 1]][2] <= circles[idx[j]][2] else j
                drop = max(1, min(m - 2, drop))
                break
            phis.append(t)
        if drop < 0:
            ext, ent, peaks, kinked = [None] * m, [None] * m, [], [False] * m
            for j in range(m):
                z, y, r = circles[idx[j]][:3]
                if j > 0:
                    ent[j] = (z + r * math.cos(phis[j - 1]), y + r * math.sin(phis[j - 1]))
                if j < m - 1:
                    ext[j] = (z + r * math.cos(phis[j]), y + r * math.sin(phis[j]))
                if 0 < j < m - 1 and math.pi < _wrap(phis[j] - phis[j - 1]) < TWO_PI - 1e-7:
                    k = _kink(circles[idx[j]], phis[j - 1], phis[j])
                    if k is None:
                        drop = j
                        break
                    ent[j] = ext[j] = k
                    kinked[j] = True
                    peaks.append(k)
            if drop < 0:
                for j in range(m - 1):
                    tz, ty = _dir(phis[j])
                    if (ent[j + 1][0] - ext[j][0]) * tz + (ent[j + 1][1] - ext[j][1]) * ty < -1e-9:
                        drop = j if kinked[j] else j + 1 if kinked[j + 1] else 0
                        break
                if drop < 0:
                    return idx, phis, ext, ent, peaks, kinked
        if drop <= 0 or drop >= m - 1:
            return None
        del idx[drop]
    return None


def _seg_piece(p0, p1, phi):
    tz, ty = _dir(phi)
    return ("seg", p0[0], p0[1], tz, ty, max(0.0, (p1[0] - p0[0]) * tz + (p1[1] - p0[1]) * ty))


def _shoe_fn(circles, sh, cut_left, cut_right):
    """一格接地外形下轮廓当 z 的函数（地面高度剖面：这一列地形不会高过它）：[(z0, z1, 种类, 参数)]，
    弧 ("arc", cz, cy, ρ)：y = cy − √(ρ² − (z − cz)²)；直线 ("seg", z0, y0, k)：y = y0 + k (z − z0)。两头从首圆最左点 / 末圆最右点起止；
    cut_left / cut_right（挨着断开处）→ 不要那头的圆弧（从平段端点起止：打坏的格那边不知道地形，不拿圆头去顶下段）。"""
    idx, phis, ext, ent, peaks, kinked = sh
    m = len(idx)
    out = []
    c = circles[idx[0]]
    if not cut_left:
        out.append((c[0] - c[2], ext[0][0], "arc", (c[0], c[1], c[2])))
    for j in range(m - 1):
        p0, p1 = ext[j], ent[j + 1]
        if p1[0] - p0[0] > 1e-12:
            out.append((p0[0], p1[0], "seg", (p0[0], p0[1], (p1[1] - p0[1]) / (p1[0] - p0[0]))))
        if j + 1 < m - 1 and not kinked[j + 1]:
            c = circles[idx[j + 1]]
            out.append((ent[j + 1][0], ext[j + 1][0], "arc", (c[0], c[1], c[2])))
    c = circles[idx[m - 1]]
    if not cut_right:
        out.append((ent[m - 1][0], c[0] + c[2], "arc", (c[0], c[1], c[2])))
    return out


def _fn_at(pc, z):
    if pc[2] == "seg":
        z0, y0, k = pc[3]
        return y0 + k * (z - z0)
    cz, cy, r = pc[3]
    return cy - math.sqrt(max(0.0, r * r - (z - cz) * (z - cz)))


def _fn_slope(pc, z):
    if pc[2] == "seg":
        return pc[3][2]
    cz, cy, r = pc[3]
    q = math.sqrt(max(0.0, r * r - (z - cz) * (z - cz)))
    if q < 1e-12:
        return math.inf if z > cz else -math.inf
    return (z - cz) / q


def _fn_eval(fn, z):
    """函数 fn 在 z 处的 (高, 那一段)：盖住 z 的各段取最低（端轮正上方竖着下来的那一列取下面那个圆）；不在定义域 → (None, None)。"""
    best, bp = None, None
    for pc in fn:
        if pc[0] - 1e-12 <= z <= pc[1] + 1e-12:
            v = _fn_at(pc, z)
            if best is None or v < best:
                best, bp = v, pc
    return best, bp


def _fn_roots(p, q):
    """两段下轮廓（同为 z 的函数）的交点 z。"""
    lo, hi = max(p[0], q[0]), min(p[1], q[1])
    if lo > hi + 1e-12:
        return []
    zs = []
    if p[2] == "seg" and q[2] == "seg":
        (pz, py, pk), (qz, qy, qk) = p[3], q[3]
        if abs(pk - qk) > 1e-15:
            zs.append(((qy - qk * qz) - (py - pk * pz)) / (pk - qk))
    elif p[2] == "seg" or q[2] == "seg":
        (z0, y0, k), (cz, cy, r) = (p[3], q[3]) if p[2] == "seg" else (q[3], p[3])
        aa = cy - y0 - k * (cz - z0)
        disc = r * r * (1.0 + k * k) - aa * aa
        if disc >= 0.0:
            sq = math.sqrt(disc)
            for u in ((aa * k - sq) / (1.0 + k * k), (aa * k + sq) / (1.0 + k * k)):
                if aa - k * u >= -1e-9:
                    zs.append(cz + u)
    else:
        (z1, y1, r1), (z2, y2, r2) = p[3], q[3]
        dz, dy = z2 - z1, y2 - y1
        d = math.sqrt(dz * dz + dy * dy)
        if 1e-12 < d <= r1 + r2 and d >= abs(r1 - r2):
            a = (r1 * r1 - r2 * r2 + d * d) / (2.0 * d)
            h = math.sqrt(max(0.0, r1 * r1 - a * a))
            mz, my = z1 + a * dz / d, y1 + a * dy / d
            for sg in (1.0, -1.0):
                pz, py = mz - sg * h * dy / d, my + sg * h * dz / d
                if py <= y1 + 1e-9 and py <= y2 + 1e-9:
                    zs.append(pz)
    return [z for z in zs if lo - 1e-9 <= z <= hi + 1e-9]


LOOP_TAU = 0.03    # TR-5 下段可以比接地外形的峰低这么多 px（静载格界两圆之间 0.02 px 的小凹不算峰，静载下段与原来同形）


def _pegs(circles):
    """TR-5 下段必须从上面过的点 [(z, y)]（已减 LOOP_TAU）：各格物理接地外形（TrackPose.shoe 同一组圆）下轮廓取最低 = 地面高度剖面
    （这一列地形不会高过它；画面履带不低于它 = 不陷进物理接地挡住的地形），剖面的峰：一格里的凹折点、相邻两格下轮廓的凹交点
    （格界凹口）、相邻两格定义域端点处的台阶（高的那边）、挨着断开处（负重轮打坏的格 / 端轮单独一组）的平段端点。"""
    groups = []
    for i, c in enumerate(circles):
        cell = c[4] if len(c) > 4 else i
        if groups and groups[-1][0] == cell:
            groups[-1][1].append(i)
        else:
            groups.append((cell, [i]))
    shoes = []
    for cell, idx in groups:
        sh = [i for i in idx if circles[i][3] not in ("wheel", "roller")]
        ok = any(circles[i][3] in ("contact", "road") for i in sh) and len(sh) >= 2
        shoes.append((cell, _shoe(circles, sh) if ok else None))
    ng = len(shoes)

    def joined(g, h):
        return 0 <= g < ng and 0 <= h < ng and shoes[g][1] is not None and shoes[h][1] is not None and shoes[h][0] == shoes[g][0] + 1

    fns = [None] * ng
    pegs = []
    for g in range(ng):
        sh = shoes[g][1]
        if sh is None:
            continue
        idx, phis, ext, ent, peaks, kinked = sh
        cut_l = g > 0 and not joined(g - 1, g)
        cut_r = g < ng - 1 and not joined(g, g + 1)
        fns[g] = _shoe_fn(circles, sh, cut_l, cut_r)
        pegs += peaks
        if cut_l:
            pegs.append(ext[0])
        if cut_r:
            pegs.append(ent[len(idx) - 1])
    for g in range(ng - 1):
        if not joined(g, g + 1):
            continue
        fg, fh = fns[g], fns[g + 1]
        zs = []
        for p in fg:
            for q in fh:
                for z in _fn_roots(p, q):
                    if all(abs(z - w) > 1e-9 for w in zs):
                        zs.append(z)
                        # 凹交点：本格这边升得快 → 往右换成下一格更低（剖面在这里由升变降）
                        if _fn_slope(p, z) > _fn_slope(q, z):
                            pegs.append((z, _fn_at(p, z)))
        # 定义域端点的台阶：下一格从左头起时比本格低 → 本格那头（高）是峰；本格到右头止时下一格比它高 → 下一格那头是峰
        z = fh[0][0]
        yg, _ = _fn_eval(fg, z)
        if yg is not None and _fn_at(fh[0], z) < yg - 1e-12:
            pegs.append((z, yg))
        z = fg[-1][1]
        yh, _ = _fn_eval(fh, z)
        if yh is not None and yh > _fn_at(fg[-1], z) + 1e-12:
            pegs.append((z, yh))
    return [(z, y - LOOP_TAU) for z, y in pegs]


def _turn(a):
    """角度差折到 [−π, π)。"""
    return a - TWO_PI * math.floor(a / TWO_PI + 0.5)


def _seg_clear(p, q, c):
    """线段 p → q 离圆 c 的圆心不近于半径（差 1e-7 内算贴着）。"""
    dz, dy = q[0] - p[0], q[1] - p[1]
    ll = dz * dz + dy * dy
    t = 0.0 if ll < 1e-24 else max(0.0, min(1.0, ((c[0] - p[0]) * dz + (c[1] - p[1]) * dy) / ll))
    ez, ey = p[0] + dz * t - c[0], p[1] + dy * t - c[1]
    return ez * ez + ey * ey >= (c[2] - 1e-7) ** 2


def _soft_lift(c, peg):
    """端格压地接地圆（没画轮子，虚的）半径不变、往上挪到让开反弯圆 peg：真履带从棱上斜着搭下去，不贴着虚圆绕上去（缩半径会让
    凸弯太急，相邻两块板的导向齿相撞）。只在它比峰那边低（悬空 / 下垂那格）时才会碰上，抬起来是离开它的接地底点，不往地里扎。"""
    if peg[2] >= 0.0:
        return c
    dz, dy, rr = c[0] - peg[0], c[1] - peg[1], c[2] - peg[2]
    if dz * dz + dy * dy >= rr * rr or dz * dz >= rr * rr:
        return c
    t = math.sqrt(rr * rr - dz * dz) - dy
    return c if t <= 0.0 else (c[0], c[1] + t, c[2])


def _chain_ok(ch, lo, hi, uppers, lows):
    """接触链 ch[lo..hi] 一段：相邻两接触有公切线、中间各接触转向对（压着的圆左转、反弯圆右转），各直段不穿进任何压着的圆
    uppers、不从任何峰 lows 下面过（反弯圆弧上也不）。"""
    th = []
    for i in range(lo, hi):
        a, b = ch[i], ch[i + 1]
        dz, dy = b[0] - a[0], b[1] - a[1]
        if math.sqrt(dz * dz + dy * dy) < abs(b[2] - a[2]) - 1e-9:
            return False
        t = _gtan(a, b)
        if t is None:
            return False
        th.append(t)
    for i in range(lo + 1, hi):
        r = ch[i][2]
        turn = _turn(th[i - lo] - th[i - lo - 1])
        if (r > 0.0 and turn < -1e-9) or (r < 0.0 and turn > 1e-9):
            return False
        if r < 0.0:
            # 反弯圆上用到的那段弧（外法线角从 th入 − π/2 顺时针转到 th出 − π/2）：峰不许在弧外面
            for qz, qy in lows:
                ez, ey = qz - ch[i][0], qy - ch[i][1]
                if ez * ez + ey * ey <= r * r + 1e-9:
                    continue
                off = _turn(math.atan2(ey, ez) - (th[i - lo - 1] + math.pi / 2))
                if -1e-9 <= -off <= _turn(th[i - lo - 1] - th[i - lo]) + 1e-9 or abs(off) < 1e-12:
                    return False
    for i in range(lo, hi):
        a, b, t = ch[i], ch[i + 1], th[i - lo]
        p = (a[0] + a[2] * math.sin(t), a[1] - a[2] * math.cos(t))
        q = (b[0] + b[2] * math.sin(t), b[1] - b[2] * math.cos(t))
        for c in uppers:
            if not _seg_clear(p, q, c):
                return False
        dz, dy = q[0] - p[0], q[1] - p[1]
        ll = dz * dz + dy * dy
        for qz, qy in lows:
            u = (qz - p[0]) * dz + (qy - p[1]) * dy
            if 0.0 <= u <= ll and dz * (qy - p[1]) - dy * (qz - p[0]) > 1e-9 * math.sqrt(ll):
                return False
    return True


def _round_pegs(circles, ch, soft, lows):
    """TR-5 下段在峰上尖折（点峰漏斗的结果 ch：(z, y, R) 接触链，soft[i] = 端格压地接地圆）→ 换成过峰的反弯圆 (z, y, −ρ)：
    整块刚体板过尖棱会顶进轮子、相邻两块胶垫相撞，真履带按几块板分摊着反弯。ρ 最大 = 接地圆半径（一个负重轮大小），圆在峰处的
    切向在进出走向之间取让画出来的轮子（诱导轮 / 负重轮 / 主动轮）和端格压地点最松的；再二分到整条链合法（有公切线、转向对、
    直段不穿压着的圆）。端格压地接地圆（没画轮子，虚的）半径不变往上挪到让开反弯圆（真履带从棱上斜着搭下去），挪到不贴就从链上
    拿掉。反弯圆只会把下段往上抬，照旧不低于接地外形。"""
    rho = max([c[2] for c in circles if c[3] in ("contact", "road", "wheel")] or [circles[0][2]])
    pidx, sh = set(loop_presses(circles)), shadowed(circles)
    ib_row = any(c[3] == "wheel" and c[2] >= IB_R for c in circles)   # IB-1 有大号交错大轮圆的排（别的排逐位不变）
    # IB-1 被大轮圆罩住的小圆（shadowed：不画、不压）不算：它底边可能比大轮圆低一点，算进来时进出大轮的直段处处"穿"它、反弯圆一个都做不成
    hard = [c[:3] for i, c in enumerate(circles) if c[3] in ("road", "wheel", "idler", "sprocket") and i not in sh]
    pts = [(c[0], c[1] - c[2]) for i, c in enumerate(circles) if c[3] == "contact" and i in pidx]
    softs = [c[:3] for i, c in enumerate(circles) if c[3] == "contact" and i in pidx]
    ch, soft = list(ch), list(soft)
    k = 1
    while k < len(ch) - 1:
        a = ch[k]
        if a[2] != 0.0:
            k += 1
            continue
        t_in, t_out = _gtan(ch[k - 1], a), _gtan(a, ch[k + 1])
        if t_in is None or t_out is None or _turn(t_in - t_out) <= 1e-9:
            k += 1
            continue
        z, y = a[0], a[1]

        def bound(tm):
            uz, uy = -math.sin(tm), math.cos(tm)
            r = rho
            for c in hard:
                dz, dy = c[0] - z, c[1] - y
                du = dz * uz + dy * uy
                if du < c[2]:
                    r = min(r, max(0.0, (dz * dz + dy * dy - c[2] * c[2]) / (2.0 * (c[2] - du))))
            for bz, by in pts:
                ez, ey = bz - z, by - y
                eu = ez * uz + ey * uy
                if eu < 0.0:
                    r = min(r, (ez * ez + ey * ey) / (-2.0 * eu))
            return r

        # 切向：黄金分割找 bound 最大（各约束对切向单峰）
        g = (math.sqrt(5.0) - 1.0) / 2.0
        x0, x1 = t_out, t_in
        xa, xb = x1 - g * (x1 - x0), x0 + g * (x1 - x0)
        fa, fb = bound(xa), bound(xb)
        for _ in range(30):
            if fa < fb:
                x0, xa, fa = xa, xb, fb
                xb = x0 + g * (x1 - x0)
                fb = bound(xb)
            else:
                x1, xb, fb = xb, xa, fa
                xa = x1 - g * (x1 - x0)
                fa = bound(xa)
        tm = (x0 + x1) / 2.0
        uz, uy = -math.sin(tm), math.cos(tm)
        r_hi = bound(tm)

        def trial(lam):
            # lam ∈ [0, 1]：反弯圆半径 lam × r_hi；挨着的端格压地接地圆按 lam × rho 的虚圆抬（硬约束把反弯圆卡小时，虚的接地圆照样
            # 让开、履带斜着搭过来，折角本身变小）。lam = 0 = 原来的尖折（合法）
            r = lam * r_hi
            peg = (z - r * uz, y - r * uy, -r)
            virt = (z - lam * rho * uz, y - lam * rho * uy, -lam * rho)
            near = {ch[k - 1][0] if soft[k - 1] else None, ch[k + 1][0] if soft[k + 1] else None}
            sc = [_soft_lift(_soft_lift(c, virt) if c[0] in near else c, peg) for c in softs]
            c2, s2 = ch[:k] + [peg] + ch[k + 1:], soft[:k] + [False] + soft[k + 1:]
            for i in range(len(c2)):
                if s2[i]:
                    c2[i] = next(d for d in sc if d[0] == c2[i][0])
            # 缩了以后不贴（转向反了）的端格压地接地圆、整条从上面过去的反弯圆从链上拿掉
            j, has, moved = k, True, True
            while moved:
                moved = False
                for i in (j - 1, j, j + 1):
                    is_peg = has and i == j
                    # IB-1 前一个峰已做好的反弯圆（转角 ≈ 0 时）被这个反弯圆一顶就成左转：履带从它上面过、不再贴，同样拿掉（lows 照样查）；
                    # 只在大号交错排上（普通排没有大轮圆，原样）
                    prev_rev = ib_row and i == j - 1 and c2[i][2] < 0.0
                    if not (0 < i < len(c2) - 1) or not (s2[i] or is_peg or prev_rev):
                        continue
                    ta, tb = _gtan(c2[i - 1], c2[i]), _gtan(c2[i], c2[i + 1])
                    if ta is None or tb is None:
                        continue
                    turn = _turn(tb - ta)
                    if (s2[i] and turn < -1e-9) or ((is_peg or prev_rev) and turn > 1e-9):
                        del c2[i], s2[i]
                        if is_peg:
                            has = False
                        elif i < j:
                            j -= 1
                        moved = True
                        break
            ok = _chain_ok(c2, max(0, j - 3), min(len(c2) - 1, j + 3), hard + sc, lows)
            # 反弯圆拿掉了 → 下一个接触挪到了 j，回来接着看它
            return (c2, s2, j if has else j - 1, sc) if ok else None

        res = trial(1.0)
        if res is None:
            lo_r, hi_r = 0.0, 1.0
            for _ in range(30):
                mid = (lo_r + hi_r) / 2.0
                t = trial(mid)
                if t is None:
                    hi_r = mid
                else:
                    lo_r, res = mid, t
        if res is not None:
            ch, soft, k, softs = res
        k += 1
    return ch


def _funnel(obs):
    """拉紧的下段：从 obs[0]（诱导轮）到 obs[-1]（主动轮）的最短路，从每个圆下面过（R > 0）、从每个点上面过（R = 0）。
    漏斗法：从当前接触出发，往前的各接触按落点 z 排序，依次收紧走向的上限（圆）/ 下限（点），收不拢就换到定那条限的接触。返回接触序号。"""
    m = len(obs)
    seq, a = [0], 0
    for _ in range(2 * m + 2):
        if a == m - 1:
            return seq
        cand = []
        for j in range(m):
            if j == a:
                continue
            t = _gtan(obs[a], obs[j])
            if t is None or math.cos(t) < -1e-9:
                continue
            cand.append((obs[j][0] + obs[j][2] * math.sin(t), j, t))
        cand.sort(key=lambda c: (c[0], c[1]))
        lo, lo_j, hi, hi_j, nxt = -math.inf, -1, math.inf, -1, -1
        for _, j, t in cand:
            if obs[j][2] <= 0.0:
                if t > hi + 1e-12:
                    nxt = hi_j
                    break
                if t > lo:
                    lo, lo_j = t, j
            else:
                if t < lo - 1e-12:
                    nxt = lo_j
                    break
                if t < hi:
                    hi, hi_j = t, j
        if nxt < 0:
            nxt = hi_j if hi_j >= 0 else m - 1
        seq.append(nxt)
        a = nxt
    seq.append(m - 1)
    return seq


def _top_wrap(circles, phi0):
    """上段：从主动轮（进来时外法线角 phi0）沿凸包绕回诱导轮 → (经过的圆, 各段切线法角)；绕不回去 → None。"""
    n = len(circles)
    cur, phi, top, phis = n - 1, phi0, [], []
    for _ in range(n + 1):
        nxt, t = _hull_next(circles, cur, phi)
        if nxt < 0 or nxt in top or nxt == n - 1:
            return None
        phis.append(t)
        if nxt == 0:
            return top, phis
        top.append(nxt)
        cur, phi = nxt, t
    return None


def _arc_el(s, c, phi0, turn):
    if turn > TWO_PI - 1e-7:
        turn = 0.0
    return ("arc", s, c[2] * turn, c[0], c[1], c[2], phi0)


def _hull_loop(circles):
    """凸包环带（退化时）。"""
    cyc = _convex(circles)
    m = len(cyc)
    if m < 2:
        z, y, r = circles[cyc[0] if cyc else 0][:3]
        return {"els": [("arc", 0.0, TWO_PI * r, z, y, r, -math.pi / 2)], "len": TWO_PI * r, "bottom": TWO_PI * r}
    phis = [_tangent(circles[cyc[i]], circles[cyc[(i + 1) % m]]) for i in range(m)]
    els, s = [], 0.0
    for i in range(m):
        c = circles[cyc[i]]
        e = _arc_el(s, c, phis[i - 1], _wrap(phis[i] - phis[i - 1]))
        els.append(e)
        s += e[2]
        n2 = circles[cyc[(i + 1) % m]]
        p0 = (c[0] + c[2] * math.cos(phis[i]), c[1] + c[2] * math.sin(phis[i]))
        p1 = (n2[0] + n2[2] * math.cos(phis[i]), n2[1] + n2[2] * math.sin(phis[i]))
        sg = _seg_piece(p0, p1, phis[i])
        els.append(("seg", s, sg[5], p0[0], p0[1], sg[3], sg[4]))
        s += sg[5]
    return {"els": els, "len": s, "bottom": s}


def loop(circles):
    """整排环带（逆时针：z 向右、y 向上，下段沿 +z = 前进时履带相对车身的走向）。
    TR-5 下段 = 拉紧的履带：从诱导轮到主动轮，从每个压着履带的圆（loop_presses：诱导轮 / 负重轮 / 主动轮）下面过、从接地外形的每个峰
    （_pegs：格界凹口等）上面过的最短路——压在每个负重轮底下；某格被顶起时下段沿它的平段走到格界凹口、再斜着垂到下一个负重轮，
    不陷进物理接地挡住的地形（原来取所有圆的凸包：从被顶起那格下面直线穿过去）。上段从主动轮沿凸包绕回诱导轮。静载与原来同形。
    返回 {"els": [(种类, 起点弧长, 长度, 参数...)], "len": 总长, "bottom": 下段（诱导轮上段入点 → 主动轮上段出点）弧长}：
    弧 ("arc", s, l, z, y, ρ, φ入)（点 = 圆心 + ρ(cos, sin)(φ入 + 弧长 / ρ)；ρ < 0 = 反弯圆，顺时针），直段 ("seg", s, l, z0, y0, tz, ty)。"""
    n = len(circles)
    if n == 1:
        z, y, r = circles[0][:3]
        return {"els": [("arc", 0.0, TWO_PI * r, z, y, r, -math.pi / 2)], "len": TWO_PI * r, "bottom": TWO_PI * r}
    c0, c1 = circles[0], circles[n - 1]
    press = [circles[i] for i in loop_presses(circles) if 0 < i < n - 1]
    obs = [(c[0], c[1], c[2]) for c in [c0] + press] + [(z, y, 0.0) for z, y in _pegs(circles)] + [(c1[0], c1[1], c1[2])]
    seq = _funnel(obs)
    soft = [0 < k <= len(press) and press[k - 1][3] == "contact" for k in seq]
    cs = _round_pegs(circles, [obs[k] for k in seq], soft, [(o[0], o[1]) for o in obs[1 + len(press):-1]])
    m = len(cs)
    th = [_gtan(cs[k], cs[k + 1]) for k in range(m - 1)]
    if any(t is None for t in th):
        return _hull_loop(circles)
    top = _top_wrap(circles, th[-1] - math.pi / 2)
    if top is None:
        return _hull_loop(circles)
    tops, tphis = top
    els, s = [], 0.0

    def point(c, t):
        return c[0] + c[2] * math.sin(t), c[1] - c[2] * math.cos(t)

    e = _arc_el(s, c0, tphis[-1], _wrap(th[0] - math.pi / 2 - tphis[-1]))
    els.append(e)
    s += e[2]
    for k in range(m - 1):
        p0, p1 = point(cs[k], th[k]), point(cs[k + 1], th[k])
        tz, ty = math.cos(th[k]), math.sin(th[k])
        ln = max(0.0, (p1[0] - p0[0]) * tz + (p1[1] - p0[1]) * ty)
        els.append(("seg", s, ln, p0[0], p0[1], tz, ty))
        s += ln
        if 0 < k + 1 < m - 1 and cs[k + 1][2] > 0.0:
            # 压着的圆：左转绕弧（漏斗只会在圆上左转）；点（峰）：不占弧长，下一段直接接着走
            turn = _wrap(th[k + 1] - th[k])
            e = _arc_el(s, cs[k + 1], th[k] - math.pi / 2, 0.0 if math.pi < turn < TWO_PI - 1e-7 else turn)
            els.append(e)
            s += e[2]
        elif 0 < k + 1 < m - 1 and cs[k + 1][2] < 0.0:
            # 反弯圆：右转绕弧（ρ < 0：弧长 = ρ × 转角，两个负数）
            turn = _wrap(th[k] - th[k + 1])
            e = _arc_el(s, cs[k + 1], th[k] - math.pi / 2, 0.0 if math.pi < turn else -turn)
            els.append(e)
            s += e[2]
    e = _arc_el(s, c1, th[-1] - math.pi / 2, _wrap(tphis[0] - (th[-1] - math.pi / 2)))
    els.append(e)
    s += e[2]
    bottom = s
    prev = circles[n - 1]
    for j in range(len(tphis)):
        nxt = circles[tops[j]] if j < len(tops) else c0
        p0 = (prev[0] + prev[2] * math.cos(tphis[j]), prev[1] + prev[2] * math.sin(tphis[j]))
        p1 = (nxt[0] + nxt[2] * math.cos(tphis[j]), nxt[1] + nxt[2] * math.sin(tphis[j]))
        sg = _seg_piece(p0, p1, tphis[j])
        els.append(("seg", s, sg[5], p0[0], p0[1], sg[3], sg[4]))
        s += sg[5]
        if j < len(tops):
            e = _arc_el(s, nxt, tphis[j], _wrap(tphis[j + 1] - tphis[j]))
            els.append(e)
            s += e[2]
        prev = nxt
    return {"els": els, "len": s, "bottom": bottom}


def loop_point(lp, s):
    """弧长 s 处的 (y, z, ty, tz)（s 取模总长）。"""
    total = lp["len"]
    s = math.fmod(s, total)
    if s < 0:
        s += total
    els = lp["els"]
    lo, hi = 0, len(els) - 1
    while lo < hi:
        mid = (lo + hi) // 2
        if s < els[mid][1] + els[mid][2]:
            hi = mid
        else:
            lo = mid + 1
    e = els[lo]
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
            off = _wrap(a - phi0) if r > 0 else _wrap(phi0 - a)
            if off <= l / abs(r) + EPS:
                return s0 + min(l, off * abs(r))
    return 0.0


def link_count(kind, n, front_off=(0, 0), rear_off=(0, 0), big=(0, 0), vv=False, vvb=False, ib=0):
    """整排履带板块数：静载（各格减震 0）环长 / 节距取整；减震变化时块数不变，节距随环长微伸缩。"""
    total = loop(row_circles(kind, [0.0] * n, front_off, rear_off, big=big, vv=vv, vvb=vvb, ib=ib))["len"]
    return max(LINK_MIN, int(math.floor(total / LINK_PITCH + 0.5)))


def link_angle(ty, tz):
    """履带板 rotX：本地 +z → 切线、本地 −y（外表面）→ 外法线 (−tz, ty)。"""
    return math.atan2(-ty, tz)


def loop_links(kind, us, front_off=(0, 0), rear_off=(0, 0), d=0.0, count=None, lifts=None, lost=None, interleave=False, big=(0, 0), vv=False,
               vvb=False, ib=0):
    """整排的履带板 [(y, z, rotX)]（右侧坐标，相对排尾格）。d：行驶距离 m（前进为正，下段相对车身向 +z 走）。lost：负重轮打坏的格。
    interleave：IL-1 交错负重轮（板让开的画出来的轮子按交错摆）。big：BE-1 两头的大端轮。ib：IB-1 大号交错负重轮的层数。"""
    n = len(us)
    circles = row_circles(kind, us, front_off, rear_off, lifts, lost, big, vv, vvb, ib)
    lp = loop(circles)
    if count is None:
        count = link_count(kind, n, front_off, rear_off, big, vv, vvb, ib)
    ref = loop_ref(lp, -8.0 * (n - 1)) if n > 1 else 0.0
    step = lp["len"] / count
    wheels = drawn_wheels(kind, circles, interleave, front_off[1], rear_off[1], big, us if vvb else None)
    return [link_place(lp, ref + P0 + distance_px(d) + k * step, step, wheels, belt(kind) / 2.0) for k in range(count)]


def il_layout(kind, n, rf, rb, dzf, dzr, big=(0, 0)):
    """IL-1 R2 一排的轮位（用户 11-02「这个空隙都能再塞入一个轮了」）：[(外排那个轮位的格内 z, 内排那个的格内 z, 外排不画, 内排不画)]，
    下标 = 格（0 = 车头格），右侧坐标（车头 −z）。TrackPose.ilLayout / 预览 ilLayout 同式。
    有负重轮的格（中间格；端格要端轮挪开 rf / rb）理想轮位 = 格中心 ∓IL_DZ（轮距 8）；两头够不着端轮的那段（离诱导轮 / 主动轮心
    ≥ 负重轮 + 端轮外缘 + 0.3，只看前后距离）里能放几个放几个：轮距 ≥ IL_MIN_GAP（邻轮位轮轴穿过对面那排的层，要让开那排的轮片），
    不够理想排法就在这段里等距排满（原来两头各整只不画，空出一个轮的位置）。第 k 个轮位（车头起）归最近的有轮格（单调、每格最多两个）、k 偶数 = 外排（同一格的两个轮位挨着，外内各一）。
    一个轮位都没分到的有轮格不画梁和扭杆臂。"""
    road = [0 < i < n - 1 or (i == 0 and rf) or (i == n - 1 and rb) for i in range(n)] if n > 1 else [False]
    cells = [i for i in range(n) if road[i]]
    out = [(0.0, 0.0, True, True) for _ in range(n)]
    if not cells:
        return out
    zc = [-16.0 * (n - 1 - i) for i in range(n)]
    ideal = [zc[i] + d for i in cells for d in (-IL_DZ, IL_DZ)]
    rr = road_r(kind)
    first = max(ideal[0], zc[0] - dzf - end_dz0(big[0]) + rr + end_wheel_r(kind, True, big[0]) + 0.3)
    last = min(ideal[-1], zc[n - 1] + dzr + end_dz0(big[1]) - rr - end_wheel_r(kind, False, big[1]) - 0.3)
    if first == ideal[0] and last == ideal[-1]:
        cands = [ideal]
    elif last < first:
        cands = [[]]
    else:
        m = min(len(ideal), int(math.floor((last - first) / il_min_gap(kind) + 1e-9)) + 1)
        cands = [[(first + last) / 2.0] if m == 1 else [first + k * (last - first) / (m - 1) for k in range(m)]]
    for pos in cands:
        slots = {i: [0.0, 0.0, True, True] for i in cells}
        used = {i: 0 for i in cells}
        j = 0
        for k, z in enumerate(pos):
            # 归最近的有轮格（从车头往车尾单调走；一格最多两个，满了往后一格）
            while j + 1 < len(cells) and (abs(z - zc[cells[j + 1]]) < abs(z - zc[cells[j]]) or used[cells[j]] >= 2):
                j += 1
            i = cells[j]
            used[i] += 1
            r = k % 2
            slots[i][r] = z - zc[i]
            slots[i][2 + r] = False
    for i in cells:
        out[i] = tuple(slots[i])
    return out


def il_min_gap(kind):
    """IL-1 R2 最小轮距 px：邻轮位轮轴（半宽 IL_AXLE_R，转起来方角离轴 √2 倍）穿过对面那排的层，要让开那排的轮片（外接圆 road_r）+ 0.1；
    同排隔一个轮位（2 × 轮距 ≥ 2 × road_r）自然够。"""
    return road_r(kind) + IL_AXLE_R * math.sqrt(2.0) + 0.1


def drawn_wheels(kind, circles, interleave=False, dzf=0, dzr=0, big=(0, 0), vvb_us=None):
    """TR-5 画出来的轮子 [(z, y, 画面半径)]：诱导轮轮缘 / 主动轮齿尖（离履带内表面 0.05）、负重轮（16 边形外接圆 = 履带内表面）。
    IL-1 交错：负重轮换成 il_layout 排的轮位（右侧坐标车头 −z），履带板过格界时让开它们。dzf / dzr = 两端端轮前后偏移。
    VB-1 vvb_us = 大号 VVSS 排各格减震 px：大组里的格不画自己的负重轮，换成两只大轮（各对两格中点、平均高、轮心高 −VVB_WHEEL_DY、半径 VVB_WHEEL_R）。"""
    out = []
    n = max((c[4] for c in circles), default=0) + 1
    inbig = set()
    if vvb_us is not None and len(vvb_us) > 1:
        has = {c[4] for c in circles if c[3] == "road"}
        n = len(vvb_us)
        lo, hi = vv_range(n, 0 in has and big[0] != 0, (n - 1) in has and big[1] != 0)
        for i in range(n):
            if vvb_lead(i, lo, hi) >= 0:
                inbig.add(i)
            if vvb_lead(i, lo, hi) == i:
                for a in (i, i + 2):
                    out.append((-16.0 * (n - 1 - a) + 8.0, HUB_Y + (vvb_us[a] + vvb_us[a + 1]) / 2.0 - VVB_WHEEL_DY, VVB_WHEEL_R))
    lay = None
    if interleave:
        has = {c[4] for c in circles if c[3] == "road"}
        lay = il_layout(kind, n, 0 in has, (n - 1) in has, dzf, dzr, big)
    sh = shadowed(circles)
    for k, c in enumerate(circles):
        if k in sh:   # IB-1 本格画的是大轮
            continue
        if c[3] in ("idler", "sprocket"):
            out.append((c[0], c[1], c[2] - belt(kind) / 2.0 - 0.05))
        elif c[3] == "roller":   # VV-2 托带轮（VB-1 大托带轮同式）
            out.append((c[0], c[1], c[2] - belt(kind) / 2.0))
        elif c[3] in ("road", "wheel") and c[4] in inbig:
            continue
        elif c[3] == "wheel" and c[2] > contact_r(kind) + EPS:   # IB-1 大轮（大圆）
            out.append((c[0], c[1], IB_R))
        elif c[3] in ("road", "wheel"):
            if lay is None:
                out.append((c[0], c[1], road_r(kind)))
                continue
            oa, ob, ha, hb = lay[c[4]]
            if not ha:
                out.append((c[0] + oa, c[1], road_r(kind)))
            if not hb:
                out.append((c[0] + ob, c[1], road_r(kind)))
    return out


PUSH_TOL = 0.04   # TR-5 履带板内表面可以碰进画出来的轮子外接圆这么多 px（负重轮 16 边形的平边本来就在外接圆里 0.1 px；推得越多、过渡处板角越往地里扎）


def link_place(lp, s, step, wheels=(), half=0.0):
    """TR-5 弧长 s 处的一块履带板 (y, z, rotX)：两头的销在环带 s ∓ 节距/2 上，板朝两销连线（过弯连续转、不跳）；板心在环带上，
    凸弯（绕轮子）处往里挪到两销连线中点（刚性板两头不伸出环带外面），凹弯（反弯）处留在环带上（两头往里收）。
    再沿板法线往外推到内表面（半厚 half）让开每个画出来的轮子 wheels（真履带是轮子顶着每块板中间、销在轮外：刚性板绕轮子时两销
    连线比环带往里一个弓高，不推就压进轮缘）。"""
    y, z, ty, tz = loop_point(lp, s)
    y1, z1, _, _ = loop_point(lp, s - step / 2.0)
    y2, z2, _, _ = loop_point(lp, s + step / 2.0)
    cz, cy = z2 - z1, y2 - y1
    ln = math.sqrt(cz * cz + cy * cy)
    if ln > EPS:
        cz, cy = cz / ln, cy / ln
    else:
        cz, cy = tz, ty
    o = ((z1 + z2) / 2.0 - z) * -ty + ((y1 + y2) / 2.0 - y) * tz
    if o > 0.0:
        z, y = z - ty * o, y + tz * o
    push = 0.0
    for wz, wy, rw in wheels:
        u = (wz - z) * cz + (wy - y) * cy
        v = (wy - y) * cz - (wz - z) * cy
        e = max(0.0, abs(u) - SHOE_HALF)
        if v > 0.0 and e < rw:
            push = max(push, math.sqrt(rw * rw - e * e) + half - v - PUSH_TOL)
    if push > 0.0:
        z, y = z + cy * push, y - cz * push
    return y, z, link_angle(cy, cz)


def loop_rest(lp, z, r):
    """TR-5 圆心在 z、半径 r（履带中心线）的轮子搭在下段履带上（不压进去）的最低圆心高 y：下段沿 +z 走的部分每 0.25 px 取点；
    够不着 → None。打坏的负重轮（TRACK_LOST，不进环带）按它画。"""
    best, q, end = None, 0, lp["bottom"]
    while True:
        s = min(end, 0.25 * q)
        y, zz, ty, tz = loop_point(lp, s)
        dz = zz - z
        if tz > 0.0 and abs(dz) < r:
            v = y + math.sqrt(r * r - dz * dz)
            if best is None or v > best:
                best = v
        if s >= end:
            return best
        q += 1


def loop_top_gap(lp, z, y, r):
    """VV-3 上段（弧长 bottom → 总长里沿 −z 走的部分）每 0.25 px 取点离圆心 (z, y) 的最近距离 − r（r = 履带中心线半径）：
    上段压在这个圆上 → ≈ 0，从上面过 → 正。没有上段点 → inf。TrackLoop.topGap 同式。"""
    best, q, total, s0 = math.inf, 0, lp["len"], lp["bottom"]
    while True:
        s = min(total, s0 + 0.25 * q)
        py, pz, _, tz = loop_point(lp, s)
        if tz < 0.0:
            best = min(best, math.hypot(pz - z, py - y) - r)
        if s >= total:
            return best
        q += 1


def vv_rollers_up(circles, lp):
    """VV-3 用户「上段履带跟着两端的主动轮和诱导轮走；它们低于悬挂时才画托带轮」：环带里每个托带轮圆（角色 roller）上段压在它上面
    （loop_top_gap ≤ VV_ROLLER_TOUCH）→ 这组（组内车头格号）画托带轮 + 支臂；两端端轮高、上段从上面过 → 不画。TrackLoop.rollerUp 同式。"""
    return {c[4] for c in circles if c[3] == "roller" and loop_top_gap(lp, c[0], c[1], c[2]) <= VV_ROLLER_TOUCH}


def distance_px(d):
    return d * PX


def link_rest(kind):
    """唯一的履带板骨骼 link 的静止位 (y, z)：下段、本格中心。"""
    return y_b0(kind), 0.0


def pose(kind, compression, distance, right=True, front=True, back=True, off=(0, 0), skirt=False, hydro=0.0, drop=0, big=0):
    """渲染器同式：本格轮子骨骼 (posY, posZ, rotX, 显示)。off = 本格端轮 (dy, dz)（车头格 = 诱导轮、车尾格 = 主动轮）；
    TR-3 端轮随本格减震上下（end_lift，skirt = 装着挡泥板）。履带板不在这里：整排由排尾格按 loop_links 画（link_pose）。
    TU-1 A drop = 负重轮整排下移 px（TrackPose.of 同式：负重轮 / 摆臂 / 端头 / 支柱往下，端轮不动，端格画不画负重轮按 dy + drop）；
    BE-1 big = 本格这一头装的大端轮 code（小端轮 / 曲柄 / 撑臂不画，端格负重轮按大端轮让开）。"""
    k = KINDS[kind]
    ctype = cell_type(front, back)
    u = lift_px(kind, compression, hydro)
    sign = -1.0 if right else 1.0
    mz = 1.0 if right else -1.0
    d16 = distance * PX
    dy, dz = off
    single = ctype == SINGLE
    big = big if ctype in (FRONT_END, REAR_END) else 0
    road = ctype == MID or (ctype in (FRONT_END, REAR_END) and end_road(kind, ctype == FRONT_END, loop_dy(dy, drop, big), dz, big))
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
    sy = seat_y(ipy + dy)
    iz, iy = seat_z(mz * ipz - mz * dz), sy - h16
    ia, isc = arm_aim(iz, iy, -mz * dz, idler_y(kind) + dy + lift, ipz)
    # 诱导轮内侧撑臂：枢轴船体固定（在履带内侧，不受环带限制），转到指向诱导轮心并拉伸
    bz = -mz * BOOM_Z
    ba, bs = arm_aim(bz, idler_y(kind), -mz * dz, idler_y(kind) + dy + lift, BOOM_Z)
    fr = ctype == FRONT_END and not big
    return {"type": ctype, "u": u, "drop": drop, "big": big,
            "idler_boom": (0.0, bz + BOOM_Z, ba, fr, bs),
            "road_arm": (-h16 - drop if drop else -h16, pz - apz, ra, road, rs),
            "road_tbar": (-h16 - drop if drop else -h16, pz - apz, ra, road),
            "road_strut": (-drop if drop else 0.0, pz - apz, STRUT_ROT, road and h16 > STRUT_MIN, h16 + STRUT_UP if h16 > STRUT_MIN else 1.0),
            "idler_strut": (sy - ipy, iz - ipz, STRUT_ROT, fr and h16 > STRUT_MIN, h16 + STRUT_UP if h16 > STRUT_MIN else 1.0),
            "idler_arm": (iy - ipy, iz - ipz, ia, fr, isc),
            "idler_tbar": (iy - ipy, iz - ipz, ia, fr),
            "road": (u - drop if drop else u, 0.0, sign * d16 / road_r(kind), road),
            "idler": (dy + lift, REST_Z - mz * dz, sign * d16 / (k["idler_rho"] - belt(kind) / 2.0), fr),
            "sprocket": ((single_centre(kind, u) - sprocket_y(kind)) if single else dy + lift, -REST_Z + (0.0 if single else mz * dz),
                         sign * d16 / sprocket_rho(kind), ctype in (REAR_END, SINGLE) and not big),
            "link": (0.0, 0.0, 0.0, False)}


def link_pose(kind, link, right=True):
    """一块履带板 (y, z, rotX)（右侧坐标）→ link 骨骼 (posY, posZ, rotX, 显示)。"""
    y, z, a = link
    mz = 1.0 if right else -1.0
    ry, rz = link_rest(kind)
    return y - ry, mz * z - rz, mz * a, True


def bogie_mate(i, n, lo=1, hi=None):
    """TR-6 F 本排第 i 格（0 = 车头格）平衡肘的同组格（TrackBogie.mate 同式）：中间格从车头起两两一组 (1, 2)(3, 4)…，
    两端格、奇数剩下的那格 → −1（照旧扭杆独立）。VV-2：lo..hi = 参加配对的格（vv_range），从 lo 起两两一组。"""
    hi = n - 2 if hi is None else hi
    if i < lo or i > hi:
        return -1
    j = i + 1 if (i - lo) % 2 == 0 else i - 1
    return j if lo <= j <= hi else -1


def vv_range(n, rf, rb):
    """VV-2 VVSS 排参加配对的格 (lo, hi)：有负重轮的格从车头起两两一组（TrackPose.vvRange 同式）。rf / rb = 端格参加：装了大端轮（BE-1，
    小端轮 / 曲柄不在）且端格有负重轮；挂着小端轮的端格不参加（诱导轮曲柄座在支架那块地方）。"""
    return (0 if rf else 1), (n - 1 if rb else n - 2)


def vvb_lead(i, lo, hi):
    """VB-1 大号 VVSS：第 i 格所在大组（lo 起每 4 格 = 相邻两对）的组头格；凑不成整 4 格的 → −1（照小号画）。TrackPose.vvbLead 同式。"""
    if i < lo or i > hi:
        return -1
    g = lo + 4 * ((i - lo) // 4)
    return g if g + 3 <= hi else -1


def bogie_pin_y(kind):
    """支架两个销的高 px（液气 0）：静载轮心上方 bogie_pin_dy。"""
    return HUB_Y + KINDS[kind]["bogie_pin_dy"]


def _bogie_geo(kind, u_f, u_r, h16, mz):
    """组内车头格模型空间（右侧坐标 × mz）：销高、前 / 后销 z、前 / 后臂（销 → 轮心）向量与长、前 / 后弹簧挂点 (z, y)。"""
    py = bogie_pin_y(kind) - h16
    pfz, prz = mz * (8.0 - BOGIE_PIN_DZ), mz * (8.0 + BOGIE_PIN_DZ)
    dfz, dfy = 0.0 - pfz, HUB_Y + u_f - py
    drz, dry = mz * 16.0 - prz, HUB_Y + u_r - py
    lf, lr = math.sqrt(dfz * dfz + dfy * dfy), math.sqrt(drz * drz + dry * dry)
    s = BOGIE_SPRING_AT
    sa = (pfz + s * dfz / lf, py + s * dfy / lf)
    sb = (prz + s * drz / lr, py + s * dry / lr)
    return py, pfz, prz, dfz, dfy, lf, drz, dry, lr, sa, sb


def bogie_pose(kind, u_f, u_r, hydro_f=0.0, hydro_r=0.0, right=True):
    """TR-6 F 平衡肘一组的骨骼（组内车头格画，TrackPose.bogie 同式）：{骨骼: (posY, posZ, rotX, 显示[, scaleZ])}。
    u_f / u_r = 前 / 后格轮心画面上移 px（lift_px，已含液气）；hydro_f / hydro_r = 两格液气升高 m（支架按平均值平移）。
    静止建模（右侧、u 0、液气 0）：前臂从销沿 −z、后臂沿 +z、弹簧从前挂点沿 +z（都水平），姿态转到实际方向并沿长度拉伸。"""
    mz = 1.0 if right else -1.0
    hm = hydro_max(kind)
    h16 = (max(0.0, min(hm, hydro_f)) + max(0.0, min(hm, hydro_r))) / 2.0 * PX
    py0, pfz0, prz0, _, _, lf0, _, _, lr0, sa0, sb0 = _bogie_geo(kind, 0.0, 0.0, 0.0, 1.0)
    py, pfz, prz, dfz, dfy, lf, drz, dry, lr, sa, sb = _bogie_geo(kind, u_f, u_r, h16, mz)
    sz, sy = sb[0] - sa[0], sb[1] - sa[1]
    ls0 = sb0[0] - sa0[0]
    return {"bogie_bracket": (py - py0, mz * 8.0 - 8.0, 0.0, True),
            "bogie_arm_f": (py - py0, pfz - pfz0, math.atan2(dfy, -dfz), True, lf / lf0),
            "bogie_arm_r": (py - py0, prz - prz0, math.atan2(-dry, drz), True, lr / lr0),
            "bogie_spring": (sa[1] - sa0[1], sa[0] - sa0[0], math.atan2(-sy, sz), True, math.sqrt(sz * sz + sy * sy) / ls0),
            # TR-6 R1 液气支柱：支架随液气平均升程往下平移，从安装板里伸下来接住它
            "bogie_strut": (0.0, mz * 8.0 - 8.0, STRUT_ROT, h16 > STRUT_MIN, h16 + STRUT_UP if h16 > STRUT_MIN else 1.0)}


def _vv_geo(kind, u_f, u_r, mz):
    """VV-2 组内车头格模型空间（右侧坐标 × mz；支架不随自带下移，轮心在 HUB_Y − VV_DROP + u）：(销高, 前 / 后销 z, 前臂 dz, dy, 长,
    后臂 dz, dy, 长, 弹簧座中心高, 弹簧长)。u = 两格轮心画面上移 px（lift_px，含液气）。"""
    py = VV_PIN_Y
    pfz, prz = mz * (8.0 - VV_PIN_DZ), mz * (8.0 + VV_PIN_DZ)
    hy = HUB_Y - VV_DROP - VV_WHEEL_DY   # VV-3 小轮的轮心
    dfz, dfy = -mz * VV_WHEEL_DZ - pfz, hy + u_f - py   # VV-3 组内两轮各往外挪 VV_WHEEL_DZ
    drz, dry = mz * (16.0 + VV_WHEEL_DZ) - prz, hy + u_r - py
    lf, lr = math.sqrt(dfz * dfz + dfy * dfy), math.sqrt(drz * drz + dry * dry)
    l0 = VV_CAP_Y - (VV_SEAT_Y + VV_SEAT_HALF[1])
    rise = max(-VV_SEAT_LOW, min(VV_SEAT_GAIN * (u_f + u_r) / 2.0, l0 - VV_SEAT_GAP))
    seat = VV_SEAT_Y + rise
    return py, pfz, prz, dfz, dfy, lf, drz, dry, lr, seat, VV_CAP_Y - (seat + VV_SEAT_HALF[1])


def vvss_pose(kind, u_f, u_r, right=True, roller=True):
    """VV-2 谢尔曼 VVSS 一组的骨骼（组内车头格画，TrackPose.vvss 同式）：{骨骼: (posY, posZ, rotX, 显示[, scaleZ])}（玩家再加的下移由 render_pose 整组平移）。
    静止建模（右侧、u 0）：前臂从销沿 −z、后臂沿 +z（水平），姿态转到指向轮心并拉伸；弹簧从弹簧座上面沿 +z（转 −90° 朝上、沿 z 伸缩）；
    支架 / 托带轮在方块里不动（托带轮滚转在 render_pose 按负重轮）。roller = 上段压在这组的托带轮上（vv_rollers_up）：不然托带轮 + 支臂不画。"""
    mz = 1.0 if right else -1.0
    _, pfz0, prz0, _, _, lf0, _, _, lr0, seat0, sl0 = _vv_geo(kind, 0.0, 0.0, 1.0)
    _, pfz, prz, dfz, dfy, lf, drz, dry, lr, seat, sl = _vv_geo(kind, u_f, u_r, mz)
    zc = mz * 8.0 - 8.0
    return {"vv_bracket": (0.0, zc, 0.0, True),
            "vv_arm_f": (0.0, pfz - pfz0, math.atan2(dfy, -dfz), True, lf / lf0),
            "vv_arm_r": (0.0, prz - prz0, math.atan2(-dry, drz), True, lr / lr0),
            "vv_seat": (0.0, zc, 0.0, roller),   # VV-3 托带轮支臂（左侧另转 180°，render_pose）
            "vv_spring": (seat - seat0, zc, -math.pi / 2.0, True, sl / sl0),
            "vv_roller": (0.0, zc * (8.0 + VV_ROLLER_DZ) / 8.0, 0.0, roller),
            "bogie_strut": (0.0, zc, STRUT_ROT, False, 1.0)}


def _vvb_geo(u_f, u_r, mz):
    """VB-1 大组组头格模型空间（右侧坐标 × mz；支架不随自带下移，大轮轮心在 VVB_HUB + u）：(前 / 后销 z, 前臂 dz, dy, 长, 后臂 dz, dy, 长)。
    u_f / u_r = 前 / 后大轮那对两格画面上移 px 的平均。"""
    pfz, prz = mz * (24.0 - VVB_PIN_DZ), mz * (24.0 + VVB_PIN_DZ)
    dfz, dfy = mz * 8.0 - pfz, VVB_HUB + u_f - VVB_PIN_Y
    drz, dry = mz * 40.0 - prz, VVB_HUB + u_r - VVB_PIN_Y
    return pfz, prz, dfz, dfy, math.hypot(dfz, dfy), drz, dry, math.hypot(drz, dry)


def vvb_pose(kind, us4, right=True, roller=True):
    """VB-1 大号 VVSS 一大组的骨骼（组头格画，TrackPose.vvb 同式）：{骨骼: (posY, posZ, rotX, 显示[, scaleZ])}。us4 = 组里 4 格画面上移 px
    （lift_px）；前 / 后大轮 = 前 / 后那对的平均。支架 / 托带轮在方块里不动（玩家再加的下移、大轮 / 托带轮滚转在 render_pose）；
    roller = 上段压在这组的托带轮上（vv_rollers_up）。左侧模型绕竖轴转 180°：枢轴在 z 处的骨骼 posZ = (mz − 1)·z。"""
    mz = 1.0 if right else -1.0
    uf, ur = (us4[0] + us4[1]) / 2.0, (us4[2] + us4[3]) / 2.0
    pfz0, prz0, _, _, lf0, _, _, lr0 = _vvb_geo(0.0, 0.0, 1.0)
    pfz, prz, dfz, dfy, lf, drz, dry, lr = _vvb_geo(uf, ur, mz)
    sh = lambda z: (mz - 1.0) * z
    return {"vvb_bracket": (0.0, sh(24.0), 0.0, True),
            "vvb_arm_f": (0.0, pfz - pfz0, math.atan2(dfy, -dfz), True, lf / lf0),
            "vvb_arm_r": (0.0, prz - prz0, math.atan2(-dry, drz), True, lr / lr0),
            "vvb_seat": (0.0, sh(24.0), 0.0, roller),
            "vvb_roller": (0.0, sh(VVB_ROLLER_Z), 0.0, roller),
            "vvb_road_f": (uf, sh(8.0), 0.0, True),
            "vvb_road_r": (ur, sh(40.0), 0.0, True),
            "bogie_strut": (0.0, 0.0, STRUT_ROT, False, 1.0)}


DEAD_TILT = 0.22   # 打坏的轮子歪在轴上多少 rad（≈ 原来外倾 0.2 + 前束 0.1 合起来；TrackBones 同值），歪的方向见 dead_tilt
# 打坏的轮子顺轴往外滑多少 px：沿臂转的轴两边总有一半轮片往里，臂宽 ±0.75 那一条最多往里 0.16 px（内侧轮片离臂只有 0.1）；
# 滑 0.2 后轮轴仍插在臂里 ≥ 0.3 px、臂远端离轮轴 ≤ 0.3 px。GeckoLib posX 取反：骨骼 posX = −DEAD_SLIDE。
DEAD_SLIDE = 0.2
ARM_MID_X, BOOM_MID_X = (ARM_X[0] + ARM_X[1]) / 2.0, (BOOM_X[0] + BOOM_X[1]) / 2.0   # 臂 / 撑臂与轮轴的接点 x（相对安装板外侧面）
RENDER_BONES = ("road", "road_arm", "road_tbar", "road_strut", "idler", "idler_arm", "idler_tbar", "idler_boom", "idler_strut", "sprocket",
                "bogie_bracket", "bogie_arm_f", "bogie_arm_r", "bogie_spring", "bogie_strut") + IL_BONES + CH_BONES + VV_BONES + VV_ROAD_BONES \
    + VVB_BONES + IB_BONES + IB_ARM_BONES


def dead_tilt(dz, dy):
    """M1 打坏的轮子歪在轴上（TrackBones.tilt）：绕轮心、绕 y-z 面里沿臂方向（轮心 → 臂枢轴 (dz, dy)；没有臂 = 车头方向 −z）的轴转 DEAD_TILT，
    上沿往外（外倾）。沿臂那一条不动、臂那一层的轮轴接点往轮片往外走的那一边挪 → 内侧轮片（离扭杆臂只有 0.1 px）不切进臂；原来固定
    rotZ −0.2 / rotY +0.1：右侧负重轮前缘往里 0.5 px、诱导轮下缘往里切曲柄（马克外形 0.8 px）。
    返回 (rotX 加多少（滚转相位，看不出）, rotY, rotZ, R10, R20)：GeckoLib Rz(rotZ)·Ry(rotY)·Rx(Δ) = 这个转动，R10 / R20 = 它把轮轴 (1, 0, 0) 转到的 y / z。"""
    n = math.hypot(dz, dy)
    uz, uy = (dz / n, dy / n) if n > 1e-9 else (-1.0, 0.0)
    th = DEAD_TILT if uz <= 0.0 else -DEAD_TILT
    s, c = math.sin(th), math.cos(th)
    return math.atan2((1.0 - c) * uy * uz, c + (1.0 - c) * uz * uz), math.asin(s * uy), math.atan2(s * uz, c), s * uz, -s * uy


def tilt_joint(hz, hy, dx, tilt=None):
    """轮心 (hz, hy) 的轮子上离轮心 dx px（沿轮轴，往里为负）那一点画出来的 (z, y)；tilt = dead_tilt(...)（None = 不歪）。TrackBones.joint。"""
    if not tilt:
        return hz, hy
    return hz + dx * tilt[4], hy + dx * tilt[3]


def render_pose(kind, p, right=True, paired=False, bogie=None, road_dead=False, road_rest=None, end_dead=False, end_gone=False,
                interleave=False, il_slot=(-IL_DZ, IL_DZ, False, False), christie=False, vvss=False, vv_big=False, ib=None):
    """M1 渲染器最终骨骼姿态（vehicle.wheel.TrackBones 同式，test_track_assets 逐值核对）：{骨骼: (posY, posZ, rotX, 显示, scaleZ, rotY, rotZ, posX)}
    （posX 按 GeckoLib：模型里往 −posX 挪）
    + "stub"（端轮掉了只画轮轴的骨骼名 / None）。p = pose()；paired = 平衡肘组里；bogie = 组内车头格的 bogie_pose()（其余 None）；
    road_rest = 打坏的负重轮搭在下段履带上的轮心高 px（loop_rest；None = 照本格减震）。所有臂对准画出来的轮轴上自己那层的接点（歪的轮子按歪后的轴）。
    interleave = IL-1 交错负重轮（不画 road / road_arm，画 IL_BONES；打坏了只搭在履带上、不歪）；il_slot = il_layout() 给本格的 (外排格内 z, 内排格内 z, 外排不画, 内排不画)（右侧坐标）。
    christie = CH-1 克里斯蒂悬挂履带：ch_road 照搬 road 的姿态（含打坏歪、搭在履带上），road 不画。
    vvss = VV-1 谢尔曼 VVSS 履带：bogie 是 vvss_pose() 的（画 VV_BONES，不画平衡肘那几根；液气支柱共用 bogie_strut）；
    vv_road（谢尔曼式负重轮）照搬 road 的姿态（含打坏歪、搭在履带上），road 不画。
    vv_big = VB-1 本格在大号 VVSS 的大组里（vvb_lead ≥ 0）：vv_road 不画（两只大轮组头画）；组头格的 bogie 是 vvb_pose() 的（画 VVB_BONES）。
    ib = IB-1 大号交错负重轮排（None = 不是）：(层数, ib_layout() 给本格的 (外排格内 z, 内排格内 z, 外排没有, 内排没有)[, ib_lifts() 给本格的
    (外排, 内排) 抬高 px])。road / road_arm /
    road_tbar / road_strut 不画；ib{L}a / ib{L}b 照搬 road 的高和滚转（按大轮放大）、挪到各自的格内 z（左侧取反；打坏了只搭在履带上、不歪：
    road_rest 由调用方按大轮算好、减 IB_DY），1 层没有内排；每根轴一根粗拖曳臂 ib_arm_a / ib_arm_b（枢轴在轴前 IB_ARM_DZ、高 IB_PIV_Y − 玩家下移）。"""
    k = KINDS[kind]
    ctype, cx, pl = p["type"], x_c(kind), k["plate"]
    big = p.get("big", 0)   # BE-1 这一头装着大端轮：小端轮 / 曲柄 / 撑臂不画、不歪、不断轴
    front, spr = ctype == FRONT_END and not big, ctype in (REAR_END, SINGLE) and not big
    end_tilt = ctype != MID and end_dead and not end_gone and not big
    out = {"stub": ("idler" if front else "sprocket") if ctype != MID and end_gone and not big else None}

    def put(name, y, z, rx, vis, sc=1.0, tilt=None):
        out[name] = (y, z, rx + (tilt[0] if tilt else 0.0), vis, sc, tilt[1] if tilt else 0.0, tilt[2] if tilt else 0.0,
                     -DEAD_SLIDE if tilt else 0.0)

    def arm(name, y, z, pz, py, j, length, vis):
        ra, rs = arm_aim(pz, py, j[0], j[1], length)
        put(name, y, z, ra, vis, rs)

    road, ra = p["road"], p["road_arm"]
    il = interleave and not paired
    ibs = ib is not None and not il and not christie and not vvss and not paired
    road_y = road_rest - HUB_Y if road_dead and road[3] and road_rest is not None else road[0]
    apz, apy = arm_pivot(kind)
    ay = ra[0] + IB_DROP if ibs else ra[0]   # IB-1 扭杆枢轴不随自带的 IB_DROP
    pz, py = ra[1] + apz, apy + ay
    # VV-3 VVSS 画小一号的轮、轮心低 VV_WHEEL_DY：歪的轴、扭杆臂接点都按小轮的轮心（IB-1 大轮轮心高 IB_DY）
    vdy = VV_WHEEL_DY if vvss and not il and not christie else (-IB_DY if ibs else 0.0)   # IB-1 端头对准梁中点（大轮轮心高）
    rt = dead_tilt(pz, py - HUB_Y - road_y + vdy) if road_dead and not il and not ibs else None
    put("road", road_y, 0.0, road[2], road[3] and not il, tilt=rt)
    j = tilt_joint(0.0, HUB_Y + road_y - vdy, pl + ARM_MID_X - cx, rt)
    arm_vis = road[3] and not paired
    ib_l, (iba, ibb, iha, ihb), (ila, ilb) = (ib + ((0.0, 0.0),))[:3] if ibs else (0, (0.0, 0.0, True, True), (0.0, 0.0))
    iva, ivb = ibs and road[3] and not iha, ibs and road[3] and not ihb and ib_l >= 2
    arm("road_arm", ay, ra[1], pz, py, j, k["arm_len"], arm_vis and not il and not ibs)
    arm("road_tbar", ay, ra[1], pz, py, j, k["arm_len"], arm_vis and not ibs)
    out["road_tbar"] = out["road_tbar"][:4] + (1.0,) + out["road_tbar"][5:]
    # IL-1 交错：两只轮跟负重轮同高同转角（右侧坐标车头 −z；左侧模型 z 取反，挪回车头那只仍在车头）；扭杆臂（安装板那层）对准梁中点
    mz = 1.0 if right else -1.0
    oa, ob = il_slot[0], il_slot[1]
    va, vb = il and road[3] and not il_slot[2], il and road[3] and not il_slot[3]
    # 轮位挪到 il_layout 排的格内 z（左侧模型 z 取反）；梁前后两半沿 z 拉到够着本格最前 / 最后那个轮位（+IL_BEAM_OVER），至少 1 px
    offs = ([oa] if va else []) + ([ob] if vb else [])
    lf = max(1.0, IL_BEAM_OVER - min(offs)) if offs else 1.0
    lr = max(1.0, max(offs) + IL_BEAM_OVER) if offs else 1.0
    put("il_a", road_y, mz * oa + IL_DZ, road[2], va)
    put("il_b", road_y, mz * ob - IL_DZ, road[2], vb)
    put("il_beam_f", road_y, lf * (1.0 - mz) / 2.0, 0.0, va or vb, lf / IL_BEAM_END)
    put("il_beam_r", road_y, -lr * (1.0 - mz) / 2.0, 0.0, va or vb, lr / IL_BEAM_END)
    arm("il_arm", ra[0], ra[1], pz, py, (0.0, HUB_Y + road_y), k["arm_len"], va or vb)
    # IB-1 每根大轮轴一根粗拖曳臂：枢轴（右侧坐标）在轴前 IB_ARM_DZ、高 IB_PIV_Y − 玩家下移（左侧 z 取反），转到指向大轮轮心并沿臂拉伸
    pvy = IB_PIV_Y - (p.get("drop", 0) - IB_DROP)
    for sl, o, vis, lift in (("a", iba, iva, ila), ("b", ibb, ivb, ilb)):
        pzm = mz * (o - IB_ARM_DZ)
        rxa, sca = arm_aim(pzm, pvy, mz * o, HUB_Y + road_y + IB_DY + lift, ib_arm_len())
        put("ib_arm_" + sl, pvy - IB_PIV_Y, pzm + IB_ARM_DZ, rxa, vis, sca)
        put("ib_piv_" + sl, pvy - IB_PIV_Y, pzm + IB_ARM_DZ, 0.0, vis)
    rv = out["road"]
    out["ch_road"] = rv[:3] + (rv[3] and christie and not il,) + rv[4:]
    # VV-3 小轮按同一地速滚（滚转多 road_r / VV_WHEEL_R 倍；只加纯滚那份，歪的部分不动）
    # 成组的两只轮各往外挪 VV_WHEEL_DZ（组内车头那格往车头、后一格往车尾；左侧模型 z 取反）
    vsh = (-1.0 if bogie is not None else 1.0) * (1.0 if right else -1.0) * VV_WHEEL_DZ if vvss and paired and not vv_big else 0.0
    out["vv_road"] = (rv[0], rv[1] + vsh, rv[2] + (road_r(kind) / VV_WHEEL_R - 1.0) * road[2],
                      rv[3] and vvss and not il and not christie and not vv_big) + rv[4:]
    if christie or vvss or ibs:
        out["road"] = rv[:3] + (False,) + rv[4:]
    for name in IB_BONES:   # IB-1 大轮照搬 road 的高（不歪），按大轮放大滚转，挪到 ib_layout 的格内 z
        a = ibs and name == ib_bone(ib_l, 0)
        b = ibs and name == ib_bone(ib_l, 1)
        out[name] = (rv[0] + (ila if a else ilb if b else 0.0), mz * (iba if a else ibb if b else 0.0), road[2] * road_r(kind) / IB_R,
                     (a and iva) or (b and ivb), 1.0, 0.0, 0.0, 0.0)
    idl, ia = p["idler"], p["idler_arm"]
    ihz, ihy = idl[1] - REST_Z, idler_y(kind) + idl[0]
    ipz, ipy = idler_pivot(kind)
    it = dead_tilt(ipz + ia[1] - ihz, ipy + ia[0] - ihy) if end_tilt and front else None
    put("idler", idl[0], idl[1], idl[2], idl[3], tilt=it)
    jc = tilt_joint(ihz, ihy, pl + ARM_MID_X - cx, it)
    arm("idler_arm", ia[0], ia[1], ipz + ia[1], ipy + ia[0], jc, ipz, front)
    arm("idler_tbar", ia[0], ia[1], ipz + ia[1], ipy + ia[0], jc, ipz, front)
    out["idler_tbar"] = out["idler_tbar"][:4] + (1.0,) + out["idler_tbar"][5:]
    bm = p["idler_boom"]
    jb = tilt_joint(ihz, ihy, pl + BOOM_MID_X - cx, it)
    arm("idler_boom", 0.0, bm[1], bm[1] - BOOM_Z, idler_y(kind), jb, BOOM_Z, front)
    sp = p["sprocket"]
    put("sprocket", sp[0], sp[1], sp[2], sp[3], tilt=dead_tilt(-1.0, 0.0) if end_tilt and spr else None)
    # TU-1 A 负重轮下移：平衡肘整组跟着往下；VV-2 VVSS 支架不随自带的 VV_DROP（只随玩家再加的那段）
    dr = p.get("drop", 0)
    for name in BOGIE_BONES[:4] + VV_BONES:
        v = (bogie.get(name) if bogie and (name in VV_BONES) == vvss else None) or (0.0, 0.0, 0.0, False)
        sh = 0.0 if not v[3] else (dr - VV_DROP if name in VV_BONES else dr)
        put(name, v[0] - sh if sh else v[0], v[1], v[2], v[3], v[4] if len(v) > 4 else 1.0)
    # VB-1 大组（组头格画）：支架不随自带的 VVB_DROP（只随玩家再加的那段）；大轮 / 托带轮按负重轮的地速滚
    for name in VVB_BONES:
        v = (bogie.get(name) if bogie and vvss and vv_big else None) or (0.0, 0.0, 0.0, False)
        sh = 0.0 if not v[3] else dr - VVB_DROP
        put(name, v[0] - sh if sh else v[0], v[1], v[2], v[3], v[4] if len(v) > 4 else 1.0)
    if out["vvb_seat"][3] and not right:
        out["vvb_seat"] = out["vvb_seat"][:5] + (math.pi, 0.0, 0.0)
    for name, rw in (("vvb_road_f", VVB_WHEEL_R), ("vvb_road_r", VVB_WHEEL_R), ("vvb_roller", VVB_ROLLER_R)):
        if out[name][3]:
            out[name] = out[name][:2] + (road[2] * road_r(kind) / rw,) + out[name][3:]
    if out["vv_seat"][3] and not right:   # VV-3 托带轮支臂 / 托板：左侧整组转了 180°，这一件再绕竖轴转回来，托带轮仍在后面
        out["vv_seat"] = out["vv_seat"][:5] + (math.pi, 0.0, 0.0)
    if out["vv_roller"][3]:   # 托带轮按负重轮的地速滚（同面速）
        rv0 = out["vv_roller"]
        out["vv_roller"] = rv0[:2] + (road[2] * road_r(kind) / VV_ROLLER_R,) + rv0[3:]
    bs = bogie.get("bogie_strut", (0.0, 0.0, STRUT_ROT, False, 1.0)) if bogie else (0.0, 0.0, STRUT_ROT, False, 1.0)
    put("bogie_strut", bs[0] - dr if dr else bs[0], bs[1], bs[2], bs[3], bs[4])
    rs, ist = p["road_strut"], p["idler_strut"]
    put("road_strut", rs[0], rs[1], rs[2], rs[3] and not paired and not ibs, rs[4])
    put("idler_strut", ist[0], ist[1], ist[2], ist[3], ist[4])
    return out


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

    def box(self, bone, lo, hi, m, rot=None, pivot=None, part=None, uvmode="tile", diam=None, item=False, grp=None):
        """uvmode：tile（从材质区域中间截取，每 px 4 贴图像素）/ disc（东西面按整张圆图铺，圆图直径 = diam px）/ decal（整张贴满）。
        item = True：物品模型也画这一块（只能绕 X 转 0 / ±22.5 / ±45）。"""
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": [float(v) for v in pivot] if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "part": part or bone, "uvmode": uvmode, "diam": diam, "item": item, "grp": grp})


def polygon(mdl, bone, cy, cz, circ, x0, x1, side_mat, tread_mat, part, item=False, sides=8, zf=ZF_DISC, flat=False):
    """正多边形（外接圆 circ，中心 (·, cy, cz)）：sides/2 块过中心的长方块，第 k 块转 180°k/(sides/2)（q = 1 的块横放 + ψ）。
    东西面和沿长边两面用 disc 贴法；两端是胎面。ZF-1：第 k 块两侧各缩 k × ZF_DISC。R2 默认 8 边形（粗块风格）。
    flat（IB-1）：各块不错开、两个侧面整面平（侧面材质须是纯色 FLAT_MATS），各块记同一个 grp，闪烁检查不查同 grp 的块对。"""
    if flat:
        assert side_mat in FLAT_MATS, side_mat
        zf, grp = 0.0, len(mdl.cubes)
    else:
        grp = None
    ins = circ * math.cos(math.pi / sides)
    e = 2 * ins * math.tan(math.pi / sides)
    cx = (x0 + x1) / 2.0
    for k in range(sides // 2):
        phi = 180.0 * k / (sides // 2)
        q = int(round(phi / 90.0)) % 2
        psi = phi - 90.0 * round(phi / 90.0)
        dd = k * zf
        if q == 0:
            lo, hi = [x0 + dd, cy - ins, cz - e / 2], [x1 - dd, cy + ins, cz + e / 2]
            m = mats(side_mat, ends=tread_mat)
        else:
            lo, hi = [x0 + dd, cy - e / 2, cz - ins], [x1 - dd, cy + e / 2, cz + ins]
            m = mats(side_mat, z=tread_mat)
        mdl.box(bone, lo, hi, m, rot=(psi, 0, 0) if psi else None, pivot=[cx, cy, cz] if psi else None,
                part=part, uvmode="disc", diam=2 * circ, item=item, grp=grp)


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


def strut(m, bone, py, pz, pl):
    """TR-6 R1 液气支柱：从静止枢轴上方 STRUT_UP（py, pz）沿 +z 长 1 px（姿态转 90° 朝下、沿 z 拉到升程 + STRUT_UP），x 在安装板里。"""
    m.box(bone, [pl + STRUT_X[0], py - STRUT_HALF, pz], [pl + STRUT_X[1], py + STRUT_HALF, pz + 1.0], mats("arm", z="arm_end"), part="strut")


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
    m.bone("road_strut", "root", [k["plate"], apy + STRUT_UP, apz])
    m.bone("idler_strut", "root", [k["plate"], ipy + STRUT_UP, ipz])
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
        strut(m, bone + "_strut", py + STRUT_UP, pz, pl)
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
    # TR-5 齿尖方块的角（不是齿尖中点）离轴 = 履带内表面 − 0.05：绕主动轮的板按轮子顶着板中间摆（link_place），角也不碰板
    rho = sprocket_rho(kind)
    tw = 2.0 * rho * math.sin(math.pi / k["teeth"]) * 0.45
    tip = math.sqrt((rho - b / 2 - 0.05) ** 2 - (tw / 2) ** 2)
    root = tip - k["tooth"]
    sy = sprocket_y(kind)
    (a0, a1), (b0_, b1_) = discs(kind)
    polygon(m, "sprocket", sy, REST_Z, root, a0, a1, "spr_root", "steel", "sprocket")
    polygon(m, "sprocket", sy, REST_Z, root, b0_, b1_, "spr_root", "steel", "sprocket")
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
    # TR-6 F 平衡肘（组内车头格画整组；静止建模 = 右侧、减震 0、液气 0）：支架贴安装板外侧面（扭杆端头那层）；两臂（扭杆摆臂那层）
    # 建模沿水平（前臂朝 −z、后臂朝 +z），销孔端八角稍凸出臂面；弹簧从前挂点沿 +z：一根芯杆 + 几圈弹簧圈（骨骼沿 z 拉伸 = 伸缩）
    py, pfz, prz, _, _, lf, _, _, lr, sa, sb = _bogie_geo(kind, 0.0, 0.0, 0.0, 1.0)
    m.bone("bogie_bracket", "root", [pl, py, 8.0])
    m.bone("bogie_arm_f", "root", [pl, py, pfz])
    m.bone("bogie_arm_r", "root", [pl, py, prz])
    m.bone("bogie_spring", "root", [pl, sa[1], sa[0]])
    m.bone("bogie_strut", "root", [pl, py + STRUT_UP, 8.0])
    strut(m, "bogie_strut", py + STRUT_UP, 8.0, pl)
    m.box("bogie_bracket", [pl, py - BOGIE_LOW, 8.0 - BOGIE_HALF_Z], [pl + ax0, py + BOGIE_HIGH, 8.0 + BOGIE_HALF_Z],
          mats("tan_edge", east="plate_out", up="tan_top", down="tan_dark"), part="bracket")
    for bone, pz, z0, z1 in (("bogie_arm_f", pfz, pfz - lf, pfz), ("bogie_arm_r", prz, prz, prz + lr)):
        m.box(bone, [pl + ax0, py - ARM_HALF, z0], [pl + ax1, py + ARM_HALF, z1], mats("arm", z="arm_end"), part="barm")
        polygon(m, bone, py, pz, BOGIE_EYE_R, pl + ax0 + 0.05, pl + ax1 + 0.1, "tbar", "tbar", "barm")
    ls = sb[0] - sa[0]
    m.box("bogie_spring", [pl + 0.85, sa[1] - 0.35, sa[0]], [pl + 1.15, sa[1] + 0.35, sb[0]], mats("axle"), part="spring")
    for c in range(SPRING_COILS):
        zc = sa[0] + ls * (c + 1) / (SPRING_COILS + 1)
        m.box("bogie_spring", [pl + SPRING_X[0], sa[1] - SPRING_R, zc - 0.3], [pl + SPRING_X[1], sa[1] + SPRING_R, zc + 0.3],
              mats("tbar"), part="spring")
    # IL-1 R1 虎王式（静止建模 = 右侧、减震 0：车头那个轮位 il_a = 外排在 −IL_DZ、车尾那个 il_b = 内排在 +IL_DZ）：每个轮位两片钢缘轮
    # （钢胎 8 边形 + 稍凸出的沙色轮盘，面朝外那一侧露出一圈钢胎），外排最外那片再加 8 颗螺栓 + 轮毂盖；轮轴从梁里（ARM_X 那层）伸到最外那片
    rr = road_r(kind)
    lay = il_layers(kind)
    m.bone("il_a", "root", [cx, HUB_Y, -IL_DZ])
    m.bone("il_b", "root", [cx, HUB_Y, IL_DZ])
    m.bone("il_beam_f", "root", [pl, HUB_Y, 0.0])
    m.bone("il_beam_r", "root", [pl, HUB_Y, 0.0])
    m.bone("il_arm", "root", [pl, apy, apz])
    for bone, z, (l0, l1) in (("il_a", -IL_DZ, (lay[1], lay[3])), ("il_b", IL_DZ, (lay[0], lay[2]))):
        for d0, d1 in (l0, l1):
            polygon(m, bone, HUB_Y, z, rr, d0, d1 - IL_TIRE, "spr_root", "steel", "iltire")
            polygon(m, bone, HUB_Y, z, IL_FACE * rr, d0 + IL_TIRE, d1, "rim_road", "rim_road", "ilrim")
    o1 = lay[3][1]
    for kb in range(8):
        t = kb * math.pi / 4.0
        bz, by = -IL_DZ + IL_BOLT_R * rr * math.cos(t), HUB_Y + IL_BOLT_R * rr * math.sin(t)
        m.box("il_a", [o1, by - IL_BOLT, bz - IL_BOLT], [o1 + 0.2, by + IL_BOLT, bz + IL_BOLT], mats("arm_end"), part="hub")
    hub_cap(m, "il_a", o1, HUB_Y, -IL_DZ, 0.3 * rr, "hub", cx)
    m.box("il_a", [pl + ax0 + 0.2, HUB_Y - IL_AXLE_R, -IL_DZ - IL_AXLE_R], [lay[3][0] + 0.3, HUB_Y + IL_AXLE_R, -IL_DZ + IL_AXLE_R],
          mats("axle"), part="axle")
    m.box("il_b", [pl + ax0 + 0.2, HUB_Y - IL_AXLE_R, IL_DZ - IL_AXLE_R], [lay[2][0] + 0.3, HUB_Y + IL_AXLE_R, IL_DZ + IL_AXLE_R],
          mats("axle"), part="axle")
    m.box("il_beam_f", [pl + ax0, HUB_Y - IL_BEAM_HALF, -IL_BEAM_END], [pl + ax1, HUB_Y + IL_BEAM_HALF, 0.0], mats("arm", z="arm_end"),
          part="beam")
    m.box("il_beam_r", [pl + ax0, HUB_Y - IL_BEAM_HALF, 0.0], [pl + ax1, HUB_Y + IL_BEAM_HALF, IL_BEAM_END], mats("arm", z="arm_end"),
          part="beam")
    m.box("il_arm", [pl + IL_ARM_X[0], apy - ARM_HALF, apz], [pl + IL_ARM_X[1], apy + ARM_HALF, apz + k["arm_len"]], mats("arm", z="arm_end"),
          part="ilarm")
    christie_wheel(m, kind)
    vvss_parts(m, kind)
    sherman_wheel(m, kind)
    vvss_big_parts(m, kind)
    if kind == IB_KIND:
        ib_wheels(m, kind)
    else:   # 轻型没有大号交错（轮片太窄劈不了 4 层）：骨骼留空（渲染器按 TrackBones.NAMES 逐个照搬，geo 里要有）
        for bone in IB_BONES + IB_ARM_BONES:
            m.bone(bone, "root", [x_c(kind), HUB_Y + IB_DY, 0.0])
    return m


def ib_wheels(m, kind):
    """IB-1 大号交错负重轮模板（骨骼 IB_BONES，枢轴 = 大轮轮心：物理轮心 + IB_DY、格中心；姿态照搬 road）：L 层时偶数格那只（ib{L}a）
    装第 0 / 2 层、奇数格那只（ib{L}b）装第 1 / 3 层（ib_layer_x，由外往里数）；每层导向齿两边各一片：胶胎 16 边形（外接圆 IB_R）
    + 往外缩一点的沙色轮盘（外侧露一圈胶胎，同 IL-1 钢胎画法）。外排（a）最外那片加一圈螺栓 + 轮毂盖；轮轴从扭杆摆臂那层穿到最外那片。"""
    k = KINDS[kind]
    cx, pl, (ax0, _) = x_c(kind), k["plate"], ARM_X
    hy = HUB_Y + IB_DY
    for layers in range(1, IB_MAX + 1):
        for p in range(min(2, layers)):
            bone = ib_bone(layers, p)
            m.bone(bone, "root", [cx, hy, 0.0])
            for j in range(p, layers, 2):
                for d0, d1 in ib_layer_x(kind, layers, j):   # 胶胎两面都比轮盘缩进 IB_TIRE：里外两面都是沙色轮盘 + 一圈胶胎
                    polygon(m, bone, hy, 0.0, IB_R, d0 + IB_TIRE, d1 - IB_TIRE, "rubber_flat", "rubber", "ibtire", sides=IB_SIDES, flat=True)
                    polygon(m, bone, hy, 0.0, IL_FACE * IB_R, d0, d1, "rim_road", "rim_road", "ibrim", sides=IB_SIDES, flat=True)
            (_, _), (o0, o1) = ib_layer_x(kind, layers, p)
            if p == 0:
                for kb in range(IB_BOLTS):
                    t = kb * TWO_PI / IB_BOLTS
                    bz, by = IL_BOLT_R * IB_R * math.cos(t), hy + IL_BOLT_R * IB_R * math.sin(t)
                    m.box(bone, [o1, by - IL_BOLT, bz - IL_BOLT], [o1 + 0.2, by + IL_BOLT, bz + IL_BOLT], mats("arm_end"), part="hub")
                for hr, hx, hm in IB_HUB:   # 轮毂法兰 + 轮毂盖（纯色、整面平；不用 hub 那格带亮边 / 暗方块的贴图）
                    polygon(m, bone, hy, 0.0, hr, o1 - 0.1, o1 + hx, hm, hm, "hub", sides=IB_SIDES, flat=True)
                (fr, fx, _), (cr, _, _) = IB_HUB   # 法兰上一圈 IB_HUB_BOLTS 颗小螺栓（法兰和轮毂盖之间）
                for kb in range(IB_HUB_BOLTS):
                    t = (kb + 0.5) * TWO_PI / IB_HUB_BOLTS
                    br = (fr + cr) / 2.0
                    bz, by = br * math.cos(t), hy + br * math.sin(t)
                    m.box(bone, [o1 + fx - 0.05, by - IB_HUB_BOLT, bz - IB_HUB_BOLT], [o1 + fx + 0.15, by + IB_HUB_BOLT, bz + IB_HUB_BOLT],
                          mats("arm_end"), part="hub")
            m.box(bone, [pl + ax0 + 0.2, hy - IL_AXLE_R, -IL_AXLE_R], [o0 + 0.3, hy + IL_AXLE_R, IL_AXLE_R], mats("axle"), part="axle")
            # 轮端圆柱轮毂座（摇臂末端插在里面）
            polygon(m, bone, hy, 0.0, IB_SPIN_R, IB_LEVER_X[0] - 0.1, IB_LEVER_X[1] + 0.15, "arm_end", "vv_cast", "axle", sides=IB_SIDES, flat=True)
    # 摇臂轴（车体侧壁伸出来的粗圆柱 + 侧壁上的铜色衬套圈）、杠杆摇臂（静载建模：枢轴 (z −IB_ARM_DZ, y IB_PIV_Y) 沿 +z 长 ib_arm_len，两头埋在
    # 摇臂轴 / 轮毂座里）；素钢
    ln = ib_arm_len()
    for sl in ("a", "b"):
        m.bone("ib_piv_" + sl, "root", [cx, IB_PIV_Y, -IB_ARM_DZ])
        polygon(m, "ib_piv_" + sl, IB_PIV_Y, -IB_ARM_DZ, IB_RING_R, pl - 2.0, pl - 1.6, "rim_idler", "rim_idler", "ibpiv", sides=IB_SIDES, flat=True)
        polygon(m, "ib_piv_" + sl, IB_PIV_Y, -IB_ARM_DZ, IB_PIV_R, pl - 1.95, IB_LEVER_X[1] + 0.05, "arm_end", "vv_cast", "ibpiv", sides=IB_SIDES, flat=True)
        m.bone("ib_arm_" + sl, "root", [cx, IB_PIV_Y, -IB_ARM_DZ])
        m.box("ib_arm_" + sl, [IB_LEVER_X[0], IB_PIV_Y - IB_ARM_HALF, -IB_ARM_DZ], [IB_LEVER_X[1], IB_PIV_Y + IB_ARM_HALF, -IB_ARM_DZ + ln],
              mats("vv_cast"), part="ibarm")


def sherman_wheel(m, kind):
    """VV-1 / VV-3 谢尔曼式负重轮（骨骼 vv_road；姿态照搬 road，滚转按小轮放大）：VV-3 画小一号（VV_WHEEL_R，轮心比 road 低 VV_WHEEL_DY，
    骨骼枢轴在小轮轮心，底边仍贴同一条履带）。两片胶胎（夹着导向齿，同 discs）；外片外侧一圈暗色凹面（VV_FACE 倍半径）+ VV_SPOKES 根过轮心的
    沙色辐条（= 6 根）；里片里侧同样一圈凹面。轮轴从里侧扭杆摆臂那层一直穿到外侧两臂那层，外端一颗大螺母（实车臂的轮端轴头）。
    物品图标画它（辐条按 0 / ±22.5 / ±45 以外的角，不进物品图标）。"""
    k = KINDS[kind]
    cx, rr, pl, (ax0, _) = x_c(kind), VV_WHEEL_R, k["plate"], ARM_X
    (a0, a1), (b0, b1) = discs(kind)
    hy = HUB_Y - VV_WHEEL_DY
    m.bone("vv_road", "root", [cx, hy, 0])
    for d0, d1 in ((a0, a1), (b0, b1)):
        polygon(m, "vv_road", hy, 0.0, rr, d0, d1, "rubber_flat", "rubber", "vvtire", True)
    polygon(m, "vv_road", hy, 0.0, VV_FACE * rr, b1 - 0.2, b1 + 0.05, "arm_end", "arm_end", "vvface", True)
    polygon(m, "vv_road", hy, 0.0, VV_FACE * rr, a0 - 0.05, a0 + 0.2, "arm_end", "arm_end", "vvface", True)
    ins = VV_FACE * rr * math.cos(math.pi / 8) - 0.1
    for kb in range(VV_SPOKES):
        phi = 180.0 * kb / VV_SPOKES
        q = int(round(phi / 90.0)) % 2
        psi = phi - 90.0 * round(phi / 90.0)
        if q == 0:
            lo, hi = [b1, hy - VV_SPOKE_HALF, -ins], [b1 + 0.2, hy + VV_SPOKE_HALF, ins]
        else:
            lo, hi = [b1, hy - ins, -VV_SPOKE_HALF], [b1 + 0.2, hy + ins, VV_SPOKE_HALF]
        m.box("vv_road", lo, hi, mats("rim_road"), rot=(psi, 0, 0) if psi else None, pivot=[cx, hy, 0.0] if psi else None, part="vvspoke")
    vx1 = b1 + VV_ARM_OUT[1]
    m.box("vv_road", [pl + ax0 + 0.2, hy - AXLE_R, -AXLE_R], [vx1 + 0.05, hy + AXLE_R, AXLE_R], mats("axle"), part="axle", item=True)
    polygon(m, "vv_road", hy, 0.0, 0.85, vx1 + 0.05, vx1 + 0.4, "hub", "hub", "hub", True)


def vv_arm_x(kind):
    """VV-3 两臂 x 范围（模型坐标，在外片胶胎外面、支架外侧面板里面）。"""
    b1 = discs(kind)[1][1]
    return b1 + VV_ARM_OUT[0], b1 + VV_ARM_OUT[1]


def _vv_half(y):
    """VV-3 支架腿 / 外侧面板外轮廓的半宽（格界 ±），沿 VV_LEG_Y / VV_LEG_HALF 那条斜线（往上一直延到方箱顶）。"""
    (y0, y1), (h0, h1) = VV_LEG_Y, VV_LEG_HALF
    return h0 + (h1 - h0) * (y - y0) / (y1 - y0)


def _vv_trap(m, bone, x0, x1, y0, h0, y1, h1, mat, part="bracket"):
    """VV-3 一段梯形（格界 z 8 对称；下端 y0 半宽 h0、上端 y1 半宽 h1）：中间一块（窄的那头的半宽）+ 两侧各一块转 ±φ 的厚板，外表面正好是斜边；
    斜板在 x 上各缩 0.05（不与中间块共面）。"""
    phi = math.atan2(h1 - h0, y1 - y0)
    hn = min(h0, h1)
    m.box(bone, [x0, y0, 8.0 - hn], [x1, y1, 8.0 + hn], mat, part=part)
    ln = math.hypot(y1 - y0, h1 - h0)
    for sg in (-1.0, 1.0):
        a = sg * phi
        my, mz = (y0 + y1) / 2.0, 8.0 + sg * (h0 + h1) / 2.0
        cy, cz = my + sg * VV_WEDGE / 2.0 * math.sin(a), mz - sg * VV_WEDGE / 2.0 * math.cos(a)
        m.box(bone, [x0 + 0.05, cy - ln / 2.0, cz - VV_WEDGE / 2.0], [x1 - 0.05, cy + ln / 2.0, cz + VV_WEDGE / 2.0], mat,
              rot=(math.degrees(a), 0, 0), pivot=[(x0 + x1) / 2.0, cy, cz], part=part)


def _vv_trapezoid(m, bone, x0, x1, y0, y1, mat, part="bracket"):
    """VV-3 往下收窄的一段（格界 z 8 对称，外轮廓 = _vv_half 在 y0..y1 那段）：中间一块（下端半宽）+ 两侧各一块转 ±φ 的厚板，外表面正好是斜边；
    斜板在 x 上各缩 0.05（不与中间块共面）。斜板的角往上 / 往下凸出 ≤ VV_WEDGE·sinφ，在轮廓里面。"""
    (ly0, ly1), (lh0, lh1) = VV_LEG_Y, VV_LEG_HALF
    phi = math.atan2(lh1 - lh0, ly1 - ly0)
    h0, h1 = _vv_half(y0), _vv_half(y1)
    m.box(bone, [x0, y0, 8.0 - h0], [x1, y1, 8.0 + h0], mat, part=part)
    ln = math.hypot(y1 - y0, h1 - h0)
    for sg in (-1.0, 1.0):
        a = sg * phi
        my, mz = (y0 + y1) / 2.0, 8.0 + sg * (h0 + h1) / 2.0
        cy, cz = my + sg * VV_WEDGE / 2.0 * math.sin(a), mz - sg * VV_WEDGE / 2.0 * math.cos(a)
        m.box(bone, [x0 + 0.05, cy - ln / 2.0, cz - VV_WEDGE / 2.0], [x1 - 0.05, cy + ln / 2.0, cz + VV_WEDGE / 2.0], mat,
              rot=(math.degrees(a), 0, 0), pivot=[(x0 + x1) / 2.0, cy, cz], part=part)


def _seg(m, bone, x0, x1, za, ya, zb, yb, half, mat, part):
    """VV-3 一根 x 方向厚 x0..x1 的直杆：从 (za, ya) 到 (zb, yb)，半宽 half（沿杆长度方向建模、绕 x 转到那个方向）。"""
    ln = math.hypot(zb - za, yb - ya)
    a = math.atan2(zb - za, yb - ya)   # 绕 x 转 a：+y 转向 +z
    cz, cy = (za + zb) / 2.0, (ya + yb) / 2.0
    m.box(bone, [x0, cy - ln / 2.0, cz - half], [x1, cy + ln / 2.0, cz + half], mat,
          rot=(math.degrees(a), 0, 0) if abs(a) > 1e-9 else None, pivot=[(x0 + x1) / 2.0, cy, cz] if abs(a) > 1e-9 else None, part=part)


def vvss_parts(m, kind, ch=VV_BOX_CH, plate=True):
    """VV-3 谢尔曼 VVSS 一组（照 TM 9-731 图 13-6 + 晚期 VVSS 装配图；组内车头格画，静止建模 = 右侧、减震 0，格界 z +8，小轮轮心
    HUB_Y − VV_DROP − VV_WHEEL_DY）：
    支架（骨骼 vv_bracket，沙色铸件）：芯（车体那侧到外片胶胎外面）= 腿（往下收窄，坐在两轮之间）+ 上面方箱；外侧面板（臂外面）沿同一条轮廓
    从腿底一直到方箱顶，3 条竖筋、底下两个臂销头；顶上沙色顶板。两臂（vv_arm_f / vv_arm_r，夹在支架芯和外侧面板之间）：建模水平（前臂朝 −z、
    后臂朝 +z），姿态转到斜着往下指向小轮轮心并拉伸；销孔 / 轮心端八角。托带轮支臂（vv_seat，枢轴在格界中线上、左右对称，左侧再转 180°）：
    两片叉形支臂从方箱顶后角伸到托带轮轴（格界后 VV_ROLLER_DZ）、轴头八角。用户「简约一点」：不画履带托板 / 杠杆 / 耐磨板 / 斜撑 / 底盖。托带轮（vv_roller）
    双片小轮夹着导向齿 + 轮轴穿过两片支臂。弹簧藏在支架里（vv_spring 不画）。"""
    k = KINDS[kind]
    pl, cx = k["plate"], x_c(kind)
    py, pfz, prz, dfz0, dfy0, lf, drz0, dry0, lr, seat, sl = _vv_geo(kind, 0.0, 0.0, 1.0)
    st = seat + VV_SEAT_HALF[1]
    (a0, a1), (b0, b1) = discs(kind)
    ax0, ax1 = vv_arm_x(kind)
    fx0, fx1 = b1 + VV_FACE_OUT[0], b1 + VV_FACE_OUT[1]
    xin0, core1 = pl - VV_BR_IN, b1 + 0.25
    (ly0, ly1), (by0, by1) = VV_LEG_Y, VV_BOX_Y
    ry, rz = VV_ROLLER_Y, 8.0 + VV_ROLLER_DZ
    m.bone("vv_bracket", "root", [pl, py, 8.0])
    m.bone("vv_arm_f", "root", [ax0, py, pfz])
    m.bone("vv_arm_r", "root", [ax0, py, prz])
    m.bone("vv_seat", "root", [cx, by1, 8.0])
    m.bone("vv_spring", "root", [pl, st, 8.0])
    m.bone("vv_roller", "root", [cx, ry, rz])
    cast = mats("skirt_plain", up="tan_top", down="tan_dark")
    tan = mats("tan_edge", up="tan_top", down="tan_dark")
    # 支架芯：腿（两轮之间）+ 方箱；外侧面板（同一条轮廓从腿底到方箱顶）+ 3 条竖筋 + 两个臂销头；顶板
    _vv_trapezoid(m, "vv_bracket", xin0, core1, ly0, ly1, cast)
    m.box("vv_bracket", [xin0, by0, 8.0 - VV_BOX_HALF], [fx0, by1 - ch, 8.0 + VV_BOX_HALF], cast, part="bracket")
    _vv_trap(m, "vv_bracket", xin0 + 0.03, fx0 - 0.03, by1 - ch - 0.05, VV_BOX_HALF - 0.1, by1, VV_BOX_HALF - ch, cast)
    # 方箱下沿两肩斜着收到腿上（轮子升到顶也在它下面）
    _vv_trap(m, "vv_bracket", xin0 + 0.1, fx0 - 0.1, VV_SHOULDER_Y, _vv_half(VV_SHOULDER_Y) + 0.2, by0 + 0.05, VV_BOX_HALF - 0.1, cast)
    _vv_trapezoid(m, "vv_bracket", fx0, fx1, ly0, by1, cast)
    th = VV_TOP_HALF - ch
    if plate:   # VB-1 大号不画顶板（方箱顶面本来就是沙色顶面贴图；放大后顶板 0.7 px 厚，上段从第一组托带轮斜着下到大端轮时擦到它前上角）
        m.box("vv_bracket", [xin0 - 0.05, by1, 8.0 - th], [fx1 + 0.05, by1 + 0.4, 8.0 + th], tan, part="bracket")
    for rzr in VV_RIB_Z:
        m.box("vv_bracket", [fx1 - 0.05, VV_RIB_Y[0], 8.0 + rzr - VV_RIB_HALF], [fx1 + 0.3, VV_RIB_Y[1], 8.0 + rzr + VV_RIB_HALF],
              mats("rail", up="tan_top", down="tan_dark"), part="bracket")
    for pz in (pfz, prz):
        polygon(m, "vv_bracket", py, pz, 0.75, fx1 - 0.05, fx1 + 0.3, "hub", "hub", "bracket")
    # 两臂（素色铸件）+ 补强筋 + 两端八角
    armc = mats("vv_cast")
    for bone, pz, sg, ln, dz0, dy0 in (("vv_arm_f", pfz, -1.0, lf, dfz0, dfy0), ("vv_arm_r", prz, 1.0, lr, drz0, dry0)):
        z0, z1 = (pz - ln, pz) if sg < 0 else (pz, pz + ln)
        m.box(bone, [ax0, py - VV_ARM_HALF, z0], [ax1, py + VV_ARM_HALF, z1], armc, part="barm")
        # 补强筋：一块转 sg·φ 的斜块，上沿从（销前 0.6，线上 VV_RIB_TOP）斜着到（臂长 VV_RIB_END，下臂上沿），下沿埋在下臂里 → 和下臂连成一体、
        # 往轮子那头收没；销那头藏在支架外侧面板后面（伸到销后面的话一个轮子顶到头、两边尾巴互碰）。x 两边各缩 0.08（不与下臂 / 圆眼共面）
        z0r, y0r = pz + sg * 0.6, py + VV_RIB_TOP
        z1r, y1r = pz + sg * VV_RIB_END * ln, py + VV_ARM_HALF
        phi = math.atan2(y0r - y1r, abs(z1r - z0r))
        rl = math.hypot(z1r - z0r, y1r - y0r)
        rcz = (z0r + z1r) / 2.0 - sg * math.sin(phi) * VV_RIB_T / 2.0
        rcy = (y0r + y1r) / 2.0 - math.cos(phi) * VV_RIB_T / 2.0
        m.box(bone, [ax0 + 0.08, rcy - VV_RIB_T / 2.0, rcz - rl / 2.0], [ax1 - 0.08, rcy + VV_RIB_T / 2.0, rcz + rl / 2.0], armc,
              rot=(math.degrees(sg * phi), 0, 0), pivot=[(ax0 + ax1) / 2.0, rcy, rcz], part="barm")
        polygon(m, bone, py, pz, 1.1, ax0 + 0.05, ax1 - 0.05, "vv_cast", "vv_cast", "barm")
        polygon(m, bone, py, pz + sg * ln, VV_ARM_EYE, ax0 + 0.05, ax1 - 0.05, "vv_cast", "vv_cast", "barm")
    # 托带轮支臂（叉形，左右对称）+ 轴头；托带轮：双片小轮夹着导向齿 + 轮轴穿过两片支臂。用户「上段跟着两端主动轮 / 诱导轮走，它们低于悬挂时
    # 才画托带轮」：上段压在这组的托带轮圆上才画 vv_seat / vv_roller（vv_rollers_up），不然履带从上面过、这两根骨骼藏起来
    for xa, xb in ((b1 + 0.3, b1 + 1.0), (-(b1 + 1.0), -(b1 + 0.3))):
        _seg(m, "vv_seat", xa, xb, 8.0 + VV_BOX_HALF - 1.6, by1 - 0.6, rz, ry, 0.85, cast, "vvseat")
        polygon(m, "vv_seat", ry, rz, 1.1, xa - 0.05, xb + 0.05, "hub", "hub", "vvseat")
    for d0, d1 in ((a0, a1), (b0, b1)):
        polygon(m, "vv_roller", ry, rz, VV_ROLLER_R, d0, d1, "spr_root", "steel", "vvroller", True)
    m.box("vv_roller", [-(b1 + 1.1), ry - 0.5, rz - 0.5], [b1 + 1.1, ry + 0.5, rz + 0.5], mats("axle"), part="axle", item=True)


def vvss_big_parts(m, kind):
    """VB-1 大号 VVSS 一组（骨骼 vvb_*，组头格画）：小号的支架 / 两臂 / 托带轮支臂 / 托带轮（vvss_parts）和辐条轮（sherman_wheel）在侧视平面（y、z）
    整体放大 VVB_S（x 不放大）——绕转都是绕 x 轴的、y / z 等比放大，斜边 / 收窄 / 八角都照原样。支架那几件以小号组中心（VV_HUB, z 8）→
    大号（VVB_HUB, z 24）；辐条轮以小轮轮心（HUB_Y − VV_WHEEL_DY, z 0）→ 两只大轮（VVB_HUB, z 8 / 40）。不进物品图标。"""
    tmp = Model(kind)
    vvss_parts(tmp, kind, VVB_BOX_CH, plate=False)
    sherman_wheel(tmp, kind)
    whub = HUB_Y - VV_WHEEL_DY
    maps = {"vv_bracket": [("vvb_bracket", VV_HUB, 8.0, 24.0)], "vv_arm_f": [("vvb_arm_f", VV_HUB, 8.0, 24.0)],
            "vv_arm_r": [("vvb_arm_r", VV_HUB, 8.0, 24.0)], "vv_seat": [("vvb_seat", VV_HUB, 8.0, 24.0)],
            "vv_roller": [("vvb_roller", VV_HUB, 8.0, 24.0)],
            "vv_road": [("vvb_road_f", whub, 0.0, 8.0), ("vvb_road_r", whub, 0.0, 40.0)]}

    def tf(v, y0, z0, z1):
        return [v[0], VVB_HUB + VVB_S * (v[1] - y0), z1 + VVB_S * (v[2] - z0)]

    for b in tmp.bones:
        for name, y0, z0, z1 in maps.get(b["name"], []):
            m.bone(name, "root", tf(b["pivot"], y0, z0, z1))
    for c in tmp.cubes:
        for name, y0, z0, z1 in maps.get(c["bone"], []):
            lo = tf(c["min"], y0, z0, z1)
            m.cubes.append(dict(c, bone=name, min=lo, size=[c["size"][0], VVB_S * c["size"][1], VVB_S * c["size"][2]],
                                pivot=tf(c["pivot"], y0, z0, z1), diam=None if c["diam"] is None else VVB_S * c["diam"], item=False))


def christie_wheel(m, kind):
    """CH-1 克里斯蒂大胶胎负重轮（骨骼 ch_road，枢轴 = road）：两片（夹着导向齿，同 discs），每片一圈胶胎（外接圆 = 负重轮半径）+ 两侧各凸出
    CH_DISH 的沙色轮盘；外片外侧一圈 8 个暗色减重孔 + 大轮毂；轮轴同 road（伸到扭杆摆臂里）。物品图标也画它（item）。"""
    k = KINDS[kind]
    cx, rr, pl, (ax0, _) = x_c(kind), road_r(kind), k["plate"], ARM_X
    (a0, a1), (b0, b1) = discs(kind)
    m.bone("ch_road", "root", [cx, HUB_Y, 0])
    for d0, d1 in ((a0, a1), (b0, b1)):
        polygon(m, "ch_road", HUB_Y, 0.0, rr, d0 + CH_DISH, d1 - CH_DISH, "rubber_flat", "rubber", "chtire", True)
        polygon(m, "ch_road", HUB_Y, 0.0, CH_FACE * rr, d0, d1, "rim_road", "rim_road", "chdisc", True)
    for kb in range(8):
        t = kb * math.pi / 4.0
        hz, hy = CH_HOLE_R * rr * math.cos(t), HUB_Y + CH_HOLE_R * rr * math.sin(t)
        m.box("ch_road", [b1 - 0.05, hy - CH_HOLE, hz - CH_HOLE], [b1 + 0.1, hy + CH_HOLE, hz + CH_HOLE], mats("arm_end"), part="hub", item=True)
    hub_cap(m, "ch_road", b1, HUB_Y, 0.0, 0.32 * rr, "hub", cx, True)
    m.box("ch_road", [pl + ax0 + 0.2, HUB_Y - AXLE_R, -AXLE_R], [cx, HUB_Y + AXLE_R, AXLE_R], mats("axle"), part="axle", item=True)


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
        v = p.get(name)
        if isinstance(v, tuple) and len(v) > 6 and (v[5] or v[6]):
            R = mm(_rz(v[6]), mm(_ry(v[5]), R))   # M1 render_pose：GeckoLib Rz·Ry·Rx·缩放（打坏的轮子歪在轴上）
        px = v[7] if isinstance(v, tuple) and len(v) > 7 else 0.0   # GeckoLib posX 取反
        piv = b["pivot"]
        rp = mv(R, piv)
        t = (piv[0] - rp[0] - px, piv[1] - rp[1] + py, piv[2] - rp[2] + pz)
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
ALLOWED = {frozenset(("axle", "ibarm")), frozenset(("ibpiv", "ibarm")),   # IB-1 摇臂两头埋在轮毂座（随轮转）/ 摇臂轴里
           frozenset(("axle", "casing")), frozenset(("axle", "arm")), frozenset(("axle", "boom")), frozenset(("boom", "casing")),
           # TR-6 F 平衡肘：负重轮轮轴插进各自的摆臂端；弹簧两头挂在两臂上
           frozenset(("axle", "barm")), frozenset(("barm", "spring")),
           # TR-6 R1 液气支柱在安装板里、下端接住扭杆 / 曲柄端头和平衡肘支架
           frozenset(("strut", "casing")), frozenset(("strut", "tbar")), frozenset(("strut", "bracket")),
           # IL-1 交错：两只轮的轮轴插在短梁里；安装板那层的扭杆臂从八角端头里伸出来
           frozenset(("axle", "beam")), frozenset(("ilarm", "tbar")),
           # VV-1 VVSS：弹簧两头坐在弹簧座上、顶着支架帽
           frozenset(("vvseat", "vvspring")), frozenset(("vvcap", "vvspring")),
           # VV-2 托带轮轮轴插进立柱
           frozenset(("axle", "bracket")),
           # VV-3 托带轮支臂 / 托板螺栓装在支架顶上；托带轮轮轴穿过叉形支臂
           frozenset(("vvseat", "bracket")), frozenset(("axle", "vvseat")),
           # BE-1 大端轮轮轴插进不转的轮毂座；曲柄根部在端轮座里
           frozenset(("axle", "bighub")), frozenset(("bigarm", "bigseat"))}
