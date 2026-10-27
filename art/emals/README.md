# 电磁弹射器（EM-1 P2）美术资产

弹射轨道段（起点 / 中段 / 末端）、弹射控制台、储能飞轮、梭车与飞轮转子（partial），原创几何与像素贴图；前起落架的弹射杆在
`art/landing_gear/`（骨骼 `launch_bar`）。任务卡：`docs/ai/tasks/2026-10-27-emals-deck.md`。

## 参考的公开资料（只取结构与数量级，不取任何图像）
- 福特级 EMALS：直线感应电机约 91 m，45 t 加速到约 67 m/s（130 节），4 台盘式交流发电机每台最多 121 MJ，2–3 s 放能、约 45 s 充满，
  闭环保持恒定拖曳力，效率约 90%（[Wikipedia](https://en.wikipedia.org/wiki/Electromagnetic_Aircraft_Launch_System)、GA 资料页）。
- 甲板上可见的是槽（梭车在槽里跑）、槽边中线灯、起点的牵制杆座与挂钩线、末端制动区；弹射杆从前起落架斜向下伸到梭车的夹爪，
  牵制杆按预设载荷释放（RRHB，专利 US4101099）。
- 画法按 [TK-ART-001](../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)：每种材质自己的色阶，大面安静，功能件承担对比。

## 目录
| 路径 | 内容 |
|---|---|
| `texture.py` | 128×64 像素贴图（8×4 格材质，每格 16×16，全不透明，确定性） |
| `build.py` | 唯一几何源 → 下面全部文件；`--check` 只核对（与仓库逐字节一致 + 几何校验） |
| `assets/radaraddon/models/block/emals_track_{start,mid,end}.json` | 轨道段（整块，顶面 y 16 = 甲板；槽 x 6..10 深 4 px，槽底两侧导轨） |
| `assets/radaraddon/models/block/emals_controller.json` | 控制台（机柜 + −22.5° 斜面操作台 + 速度剖面显示屏 + 三色灯） |
| `assets/radaraddon/models/block/emals_storage.json` | 飞轮（端板 + 八角轴承座 + 黄色防护笼；轴沿 Z，贯通轴由 Create 画） |
| `assets/radaraddon/models/block/emals_{shuttle,rotor}.json` | partial：梭车（y 0 = 甲板顶面，朝北）、转子（绕方块中心转） |
| `assets/…/blockstates/`、`models/item/`、`data/…/loot_tables/` | 方块状态（轨道 4 朝向 × 3 段、控制台 4 朝向、飞轮 3 轴）、物品模型、掉落表 |
| `validation.json` | 校验结果 |
| `preview/index.html` | 自包含 3D 演示（Three.js r128）：设备模型 + 弹射回放（速度 / 拖曳曲线） |
| `preview/template.html`、`preview/replays.json` | 模板与回放数据（`python tools/ai/test_emals_sim.py --dump art/emals/preview/replays.json`） |

## 约定（改模型必须遵守）
- Java 方块模型空间 0..16 px = 1 格；模型正面 / 弹射方向 = 北（−Z），方块状态按 FACING 转 y；只用合法旋转（单轴 0/±22.5/±45）。
- 梭车中心在前轮轮轴前 `SHUTTLE_REACH_M`（= `CatapultTuning.SHUTTLE_REACH`），弹射杆挂头必须落在梭车后部夹爪里（横向 + 纵向都校验）。
- 转子八角外接圆不能扫到防护笼立柱，轴向在两轴承座之间；转速 ∝ √储能（画面满能 3 圈/秒，护目镜显示真实 rpm）。
- 物理侧的弹射杆夹角（`CatapultTuning.LAUNCH_BAR_LENGTH`）与模型放下角一致（`tools/ai/test_emals_assets.py` 核对）。
