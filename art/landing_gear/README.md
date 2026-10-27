# 起落架（VW-1）美术资产

前起落架、主起落架、尾轮、半砖平收主轮、重型串列双轮（苏-34 式）、重型侧边多轮（C-17 式）六种，加 VW-2 大轮三件套（大轮前起落架 / 大轮主起落架 / 大轮尾轮，摇臂减震）共九种，原创几何与像素贴图（参考了常见军机/运输机起落架的外形结构：油气减震支柱、扭力臂、收放作动筒、双轮、红边舱门；没有使用任何第三方网格或贴图）。
任务卡：`docs/ai/tasks/2026-10-26-landing-gear.md`；大轮三件套 `docs/ai/tasks/2026-10-27-big-wheel-gear.md`。

## 动手前读过的建模资料
- integrate：`工作经验/lessons/fleet-model-rendering.md`（`entityCutoutNoCull`、正缩放、小件剔除距离）、`naval-model-integration.md`（导出器要校验坐标/UV、用真实依赖编译）、`fixed-array-modeling.md`（模型/动画/物理同一变换、BB 动画 X/Y 符号、图集登记）。
- art 分支：`origin/art/catfae-20261025:art/README.md`、`art/catfae/`（pixel_atlas 1 模型像素 = 1 贴图像素、validation.json）、`origin/art/cranes-20261021:art/cranes/README.md`（16 px = 1 格、旋转中心、Java 坐标 −16..32、Blockbench 导入复核）。
- `src/main/resources/assets/radaraddon/blockbench/README.md`（GeckoLib 骨骼名是代码契约）。
- 技术卡索引与经验索引里没有单独的"建模技术卡"；所有远端分支按文件名/内容搜过"建模/model/bbmodel"，最直接的是以上几份，以它们为准。

## 目录
| 路径 | 内容 |
|---|---|
| `geometry.py` | 唯一几何源（MC 模型空间，像素）+ 程序化姿态公式（与 `LandingGearPose.java` 同式）+ 正向运动学 |
| `texture.py` | 64×64 像素贴图（16 格材质，全不透明） |
| `build.py` | 生成下面所有文件；`--check` 只核对（确定性、与仓库逐字节一致） |
| `blockbench/landing_gear_{nose,main,tail,flat,tandem,pod,nose_big,main_big,tail_big}.bbmodel` | 可编辑 Blockbench 工程（GeckoLib 动画模型格式），含演示动画：`gear_cycle` 收放、`oleo_compress` 减震、`wheel_roll` 滚转、`steer_sweep` 转向 |
| `assets/radaraddon/geo/*.geo.json` | 游戏用 GeckoLib 模型（同时复制到 `src/main/resources`） |
| `assets/radaraddon/animations/landing_gear.animation.json` | 同上动画（游戏里不播放，骨骼由代码驱动；供导入/预览） |
| `assets/radaraddon/textures/block/landing_gear.png` | 贴图 |
| `assets/radaraddon/models/item/*.json` | 物品图标（Java 方块模型，放下静载姿态，只用合法旋转） |
| `validation.json` | 校验结果 |
| `animcheck.py` | 动画常识检查（穿模、关节脱开、瞬移），按游戏时序与物理回放逐帧 |
| `preview/index.html` | 自包含 3D 演示（Three.js r128）：模型与收放/减震/转向/滚转动画 + 离线物理仿真回放 |
| `preview/template.html`、`preview/replays.json` | 演示模板与回放数据（`python tools/ai/test_landing_gear_sim.py --dump art/landing_gear/preview/replays.json`） |

## 约定（改模型必须遵守）
- 16 px = 1 格；原点 = 方块底面中心；车头 = −Z；铰点 T = (0, 8, 0) = 方块中心 = 物理挂点。
- 尺寸与物理一致：前轮半径 0.35 / 行程 1.3，主轮 0.45 / 1.2，尾轮 0.25 / 1.1（`WheelKind`）。放下时轮心在挂点下方 (行程 − 压缩)，测试会核对轮底落在物理接地点上。
- 收起：前轮向前、主轮向后折进**相邻一格**，折叠时支柱缩短 6 px（那格放不透明机身块就能遮住；放玻璃会看到轮子）。
- 半砖平收（flat）：下半砖，铰点 y 4 px；向后折 90° 同时 `twist` 骨骼绕支柱轴转 90°，收起后机轮平躺在后方一格的半砖厚度里。
  VW-3：方块状态 `half` = bottom（默认、旧存档）/ top；上半装法由渲染器把 `root` 骨骼上移 8 px、物理挂点上移 0.5 格，模型文件只有一份。
- 支柱加长（前/主/半砖平收；半砖的撑杆 4.2 px、铰点在耳轴下 1.2 px，`lower` 是 `twist` 的父骨骼）：`ext` 撑杆（5.2 px 方管 + 加强筋 + 法兰，铰点在耳轴下 2.2 px）16 px 长、按格数沿 Y 缩放，`lower` 骨骼（筒、活塞、轮、扭力臂）下移 16 px/格；0..3 格，VW-3 起按 0.1 格调（空手右键点方块下半 +0.1、上半 −0.1）。收起前先缩回 0 再折叠（`StrutExtender`），收好只占两格。
- 重型：自带短舱（`KINDS[*]["nacelle"]` 给 z 范围：串列本格 + 前 1 格，侧边多轮前后各 1 格）与整条长门；串列两轮前后串列、支柱在轮子一侧（`strut_x`，模型按设计不对称），`bogie` 骨骼收放时反转保持水平、先缩后折，铰点前移 `anchor_z`；轮轴单独 part `axle`（轮子只许碰轴）；侧边多轮 `lower` 整套沿导轨（bay 里 part `guide`）上升（收起 + 压缩），机轮骨骼 `wheel_1..6`。物品图标缩一半。
- 舱门：放下后保持打开（主轮门向下外翻 95°，前轮门向上内翻 90° 贴侧墙），收起后关上。作动筒推拉耳轴上朝收起方向伸出的杠杆。
- 动画常识检查：`python art/landing_gear/animcheck.py`（穿模 / 关节脱开 / 单帧瞬移，含物理回放），`build.py --check` 不含它，测试 `test_landing_gear_assets.py` 含。
- 左右对称；内外材质不同的板拆成两层；每个立方体东西两面同材质（GeckoLib x 镜像安全）。最薄 0.4 px，没有零厚度面。
- 骨骼名是代码契约：`bay`、`door_l`/`door_r`、`leg`、`collar`、`piston`、`steer`、`link_upper`/`link_lower`、`actuator`/`actuator_rod`、`wheel`/`wheel_l`/`wheel_r`；半砖另有 `twist`；前/主/半砖另有 `ext`、`lower`。
- 前起落架弹射杆（EM-1）：`launch_bar`（父 `steer`），两臂跨在下扭力臂接耳两侧、铰座 part `lb_mount`；收起贴支柱前面朝上，挂头对正坐进梭车时绕 X 转到 `lb_seated(俯仰)`（挂头最低棱停在甲板上方 `LB_SEAT`、落在梭车推块前面；放下角随机体相对甲板俯仰修正，静载 = `LB_DEPLOY`），0.6 s 放到位；两臂之间不能加横梁（减震压缩时转向套接耳 / 上扭力臂会扫过）；animcheck 在 12–15 s 段放下并与满舵、液压伸缩、颠簸叠加检查。
- VW-2 大轮三件套（`KINDS[*]["big"]`，`build_big`）：轮径 前 1.1 / 主 1.4 / 尾 0.9 m；挂点（耳轴）在方块底上 3.5 px。
  - 支柱前倾：竖直段到弯折点 K，再 45° 前下到摇臂铰点 P（合法立方体转角）。
  - 摇臂 `arm` 向后拖到轮轴，静载水平、轮轴正在挂点下方；压缩时摇臂上摆，轮轴竖直位移与物理一致，前后偏差 La(1 − cos θ)。
  - 机轮反转摇臂角，只按滚转转。主 / 尾的油气减震器 `shock` / `shock_rod` 在摇臂那一层（外侧是支柱侧板）；前轮是扭簧筒，双轮中间留给弹射杆。
  - 收起：向前折 90°，同时摇臂上翻 `shrink` px。机轮进前一格，下半露在机腹外（半埋），任意滚转角下轮顶 ≤ 16 px。舱门只盖支柱那段（`door_z`），前轮门窄（`door_w`），内翻时不扫到低处的支柱。
  - 收放作动筒推朝上的杠杆，铰在舱顶后方（`lever_up`）。
  - 弹射杆挂在轮轴上保持水平的吊架 `yoke` 上，铰点离甲板与标准前轮同高（`lb_drop`）；`art/emals/build.py` 对两种前起落架都做对正包络扫描，并核对挂头位置相同。
  - 物品图标缩到 3/4。
- 渲染用 `entityCutoutNoCull`；贴图由 GeckoLib 直接绑定，不进方块图集。

## 重建
```
python art/landing_gear/build.py          # 需要 Pillow
python art/landing_gear/build.py --check
python tools/ai/test_landing_gear_assets.py
```
演示：直接用浏览器打开 `preview/index.html`（需联网加载 cdnjs 的 three.js r128 与 jsDelivr 的 OrbitControls）。

## 状态
美术自检与离线一致性检查通过；Blockbench 实际导入、游戏内朝向/折叠方向/舱门方向待验（见任务卡第 4 段）。
