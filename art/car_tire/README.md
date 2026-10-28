# 汽车轮胎（CT-1）美术资产

小 / 中 / 大三种汽车轮胎（半径 12 / 16 / 24 px = 0.75 / 1.0 / 1.5 格），原创几何与像素贴图。任务卡：`docs/ai/tasks/2026-10-28-car-tires.md`。
方块是一格 **Create 机壳驱动单元**（外形仿 Create 齿轮箱：上下机壳板 + 内缩 0.95 px 的芯，内侧面 `create:block/gearbox` 轴孔），
轮胎挂在外侧；内侧面接 Create 传动杆，渲染器画 Create 原版半截轴（`AllPartialModels.SHAFT_HALF`，转角 / 相位同相邻传动杆）。

## 目录
| 路径 | 内容 |
|---|---|
| `geometry.py` | 唯一几何源（MC 模型空间，像素）+ 姿态公式（与 `vehicle/wheel/CarTirePose.java` 同式）+ 正向运动学 |
| `texture.py` | 128×128 像素贴图（全不透明，1 模型像素 = 1 贴图像素；大面基色 + 胎面人字块） |
| `build.py` | 生成下面所有文件；`--check` 只核对（确定性、与仓库逐字节一致） |
| `animcheck.py` | 动画常识检查：压缩全程 × 满舵 × 滚转的穿模、关节脱开、三种姿态的贴图闪烁 |
| `assets/radaraddon/geo/car_tire_{small,medium,large}.geo.json` | 游戏用 GeckoLib 模型（活动件；同时复制到 `src/main/resources`） |
| `assets/radaraddon/models/block/car_tire_unit.json` | 静态机壳（Java 方块模型，三种共用，区块渲染） |
| `assets/radaraddon/models/item/car_tire_*.json` | 物品图标（机壳 + 静载姿态的轮胎，按尺寸缩放、包围盒居中，只用合法旋转） |
| `assets/radaraddon/animations/car_tire.animation.json` | 演示动画（游戏里不播放，骨骼由代码驱动） |
| `blockbench/car_tire_*.bbmodel` | 可编辑 Blockbench 工程（活动件；`roll` / `bounce` / `steer_sweep` 演示） |
| `preview/index.html` | 自包含 3D 演示（Three.js r128）：模型 + 传动杆 + 减震 / 转向 / 滚转，整车仿真回放 |
| `preview/template.html`、`preview/replays.json` | 演示模板与回放（`python tools/ai/test_car_tire_sim.py --dump art/car_tire/preview/replays.json`） |

## 约定（改模型必须遵守）
- 16 px = 1 格；原点 = 方块底面中心；车头 = −Z；**外侧 = +X**（按右侧轮胎做，左侧由渲染器绕 Y 转 180°、方块状态 `y + 180`）。
- 静载轮心 = (x_c, 8, 0)：正在方块中心高度（与传动杆同高）；x_c = 8 + gap + 胎宽/2 = `WheelKind.anchorSide` × 16；
  挂点高 `anchorY = 0.5 + 行程 × (1 − 下沉比例)`。测试核对轮心 / 接地点与物理一致。
- 骨骼名是代码契约：`carrier`（托架 + 摆臂，posY = 压缩 − 静载压缩，夹在滑槽 ±4 px）→ `steer`（立柱 + 短轴，rotY = −转角，主销在轮心）
  → `wheel`（胎体、轮辋、轮毂、螺栓，rotX：右侧 −滚转、左侧 +滚转）；`spring_u` / `spring_l`（弹簧，按长度缩放，铰点在滑槽顶 / 底）。
- **MC 像素画法**（用户 10-28：斜转块拼的 16 边形"和 mc 风格有点远"，1 px 一格又"太精细"）：胎体 / 轮辋 / 轮毂都是像素圆
  （格子中心离轮心 ≤ 半径就算），三种轮胎同一张半径 8 格的图（格边长 小 1.5 / 中 2 / 大 3 px），贪心合并成轴对齐、互不重叠的长方块
  （轮子 43 块；共面不重叠 → 不闪）。胎面带 7..8 格全宽 + 胎侧 4..7 格两边各窄 0.5 px，轮辋盘 5 格凹 1 px，2×2 格轮毂凸 1 px + 黄铜中心盖。
  大面只用基色（各块从材质中间截取，随机点会拼成花斑），胎面只有中间一道纵槽。摆臂 / 立柱从环的内孔进到轮心，转动 / 转向不碰胎。
- 满舵时胎侧向内扫到 x_c − (w/2)/cosθ − |z|·tanθ：gap 按"机壳中线 ±3.5 px 内不越过外侧面"取（三种都 4 px，轮心外移 16 / 18 / 20 px），
  更外的前后两角机壳开**轮拱缺口**（板到 x 5、芯再凹 0.95 px）。`animcheck.py` 守门。
- 机壳贴图引用 Create（`create:block/andesite_casing`、`create:block/gearbox`）；滑槽底与活动件用本目录贴图。网页预览里机壳是自绘示意色块，不嵌 Create 原图。
- 渲染用 `entityCutoutNoCull`；GeckoLib 贴图 `textures/block/car_tire.png` 也被物品 / 方块模型引用（进方块图集）。

## 重建
```
python art/car_tire/build.py          # 需要 Pillow
python art/car_tire/build.py --check
python art/car_tire/animcheck.py
python tools/ai/test_car_tire_assets.py
```

## 状态
离线检查通过；Blockbench 实际导入、游戏内朝向 / 左右两侧 / 传动杆对接与转向方向待验（见任务卡第 6 段）。
