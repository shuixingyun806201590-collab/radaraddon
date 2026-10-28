# 履带（TR-1）美术资产

轻型 / 重型两种**模块式**履带：一格 = 一个带减震的负重轮，同朝向、同侧排成一排就连成一条履带，原创几何与像素贴图。
任务卡：`docs/ai/tasks/2026-10-28-tracks.md`。方块内侧是一块 **Create 齿轮箱外形的安装板**（上下机壳板 + 内缩 0.95 px 的芯，
内侧面 `create:block/gearbox` 轴孔）；内侧面接 Create 传动杆，渲染器画 Create 原版半截轴（`AllPartialModels.SHAFT_HALF`，沿轴向缩到板里 1 px）。

## 目录
| 路径 | 内容 |
|---|---|
| `geometry.py` | 唯一几何源（MC 模型空间，像素）+ 姿态公式（与 `vehicle/wheel/TrackPose.java` 同式）+ 正向运动学 |
| `texture.py` | 64×64 像素贴图（全不透明；端轮 / 负重轮侧面圆图按轮径画，1 模型像素 ≈ 1 贴图像素） |
| `build.py` | 生成下面所有文件；`--check` 只核对（确定性、与仓库逐字节一致） |
| `animcheck.py` | 动画常识检查：压缩全程 × 行驶距离 × 四种格（中间 / −Z 端 / +Z 端 / 单独）× 左右、相邻格、履带板等距、三种姿态贴图闪烁 |
| `assets/radaraddon/geo/track_{light,heavy}.geo.json` | 游戏用 GeckoLib 模型（活动件；同时复制到 `src/main/resources`） |
| `assets/radaraddon/models/block/track_{light,heavy}_plate.json` | 静态安装板（Java 方块模型，区块渲染；轻 / 重厚度不同） |
| `assets/radaraddon/models/item/track_*.json` | 物品图标（安装板 + 中间格静载姿态，按尺寸缩放、包围盒居中，只用合法旋转） |
| `assets/radaraddon/blockstates/track_*.json` | 32 个变体（车头 × 左右 × 前后连接；前后只影响活动件，安装板同一个模型） |
| `assets/radaraddon/animations/track.animation.json` | 演示动画（游戏里不播放，骨骼由代码驱动） |
| `blockbench/track_*.bbmodel` | 可编辑 Blockbench 工程（活动件；`roll` / `bounce` 演示） |
| `preview/index.html` | 自包含 3D 演示（Three.js r128）：一排履带 + 传动杆 + 减震 / 行驶，整车仿真回放（起步刹车、差速转弯、原地转向、上台阶） |
| `preview/template.html`、`preview/replays.json` | 演示模板与回放（`python tools/ai/test_track_sim.py --dump art/track/preview/replays.json`） |

## 约定（改模型必须遵守）
- 16 px = 1 格；原点 = 方块底面中心；车头 = −Z；**外侧 = +X**（按右侧履带做，左侧由渲染器绕 Y 转 180°、方块状态 `y + 180`）。
- 静载负重轮心 = (x_c, 2, 0)：方块底上 2 px；接地半径 R = 负重轮 + 履带板（轻 5 + 2 / 重 7 + 3 px）→ 履带底在方块下 5 / 8 px（离地 0.31 / 0.5 m）；
  x_c = 履带宽度中线 = `WheelKind.anchorSide` × 16（轻 4 / 重 3 px）；挂点高 `anchorY = 2/16 + 行程 × (1 − 下沉比例)`。测试核对与物理一致。
- 端轮（主动轮 / 诱导轮）外圈 = 主动轮半径 `driveRadius`（轻 8.5 / 重 12 px），外圈底 = 履带底、外圈顶 = 上段履带外表面（总高轻 17 / 重 24 px）。
  端轮侧面圆图最外一圈画成履带、多边形端面贴履带板 → 端轮转起来就是包过去的履带在走。重型端轮比半格大，端格里中心向外移 4 px（`TrackPose.endZ`），
  不压相邻格的负重轮（端格向外伸出 0.52 格）；单独一格时居中。
- 骨骼名是代码契约：`susp`（posY = 压缩 − 静载压缩，夹在 −静载 .. 0.75 行程）→ `road`（负重轮 8 边形 + 轮毂 + 轮轴，rotX：右侧 −距离/负重轮半径、
  左侧 +；中间格显示）、`endw`（端轮 16 边形 + 轮毂 + 轮轴，rotX 按主动轮半径，posZ = 端轮外移；端格显示）、`link_b0..3` / `link_t0..3`
  （下 / 上各 4 块履带板，节距 4 / 板长 3 px；整段移 ±(距离 × 16 mod 4)，每块中心按格长回绕到本格 [−8, 8)，端轮中心外侧的藏起来）。
- 整排相位：各格用排尾那一格的行驶距离（`TrackBlockEntity.renderDistance`），相邻格履带板同相、缝 = 1 px；各格减震独立（相邻格压缩不同时履带有台阶）。
- 负重轮 8 边形外接圆 = 负重轮半径（转到哪都不压进履带板）；端轮 16 边形内切圆 = 主动轮半径 − 0.1 px、两侧缩 0.06 px（履带板滑进端轮时不共面）。
  多边形各块侧面逐块错开 0.04 px（ZF-1）。animcheck 只允许"履带板滑进端轮""轮轴插进安装板"两种相交。
- 重型压到 0.75 行程时上段履带高出本格 2.6 px（上面一格是实心方块就藏在里面）。
- 安装板贴图引用 Create（`create:block/andesite_casing`、`create:block/gearbox`）；活动件用本目录贴图。网页预览里安装板是自绘示意色块，不嵌 Create 原图。
- 渲染用 `entityCutoutNoCull`；GeckoLib 贴图 `textures/block/track.png` 也被物品模型引用（进方块图集）。

## 重建
```
python art/track/build.py          # 需要 Pillow
python art/track/build.py --check
python art/track/animcheck.py
python tools/ai/test_track_assets.py
```

## 状态
离线检查通过；Blockbench 实际导入、游戏内朝向 / 左右两侧 / 整排传动 / 履带板走向待验（见任务卡第 6 段）。
