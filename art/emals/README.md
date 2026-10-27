# 电磁弹射器（EM-1 P2）美术资产

弹射轨道段（起点 / 中段 / 末端）、弹射控制台、梭车（partial），原创几何与像素贴图；前起落架的弹射杆在
`art/landing_gear/`（骨骼 `launch_bar`）。任务卡：`docs/ai/tasks/2026-10-27-emals-deck.md`。
R1（用户 10-27）：储能飞轮方块太抽象，去掉了（电源不设上限）；弹射器本体在轨道起点段，控制台是绑定式遥控面板。
R2（用户 10-27，弹射杆和梭车穿模）：改成真实啮合——挂头落在梭车推块**前面**，梭车从后面顶；推块是贴着杆臂下沿的低阶梯楔。

## 参考的公开资料（只取结构与数量级，不取任何图像）
- 福特级 EMALS：直线感应电机约 91 m，45 t 加速到约 67 m/s（130 节），闭环保持恒定拖曳力，效率约 90%（[Wikipedia](https://en.wikipedia.org/wiki/Electromagnetic_Aircraft_Launch_System)、GA 资料页）。
- 甲板上可见的是槽（梭车在槽里跑）、槽边中线灯、起点的牵制杆座与挂钩线、末端制动区；弹射杆从前起落架斜向下伸，
  挂头越过梭车落在推块（spreader）前面，行程末端梭车刹停、挂头自己脱出、弹簧把杆收起（专利 US3155345）；
  牵制杆按预设载荷释放（RRHB，专利 US4101099）。
- 画法按 [TK-ART-001](../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)：每种材质自己的色阶，大面安静，功能件承担对比。

## 目录
| 路径 | 内容 |
|---|---|
| `texture.py` | 128×64 像素贴图（8×4 格材质，每格 16×16，全不透明，确定性；16–22 格空着） |
| `build.py` | 唯一几何源 → 下面全部文件；`--check` 只核对（与仓库逐字节一致 + 几何校验） |
| `assets/radaraddon/models/block/emals_track_{start,mid,end}.json` | 轨道段（整块，顶面 y 16 = 甲板；槽 x 6..10 深 4 px，槽底两侧导轨） |
| `assets/radaraddon/models/block/emals_controller.json` | 控制台（机柜 + −22.5° 斜面操作台 + 速度剖面显示屏 + 三色灯） |
| `assets/radaraddon/models/block/emals_shuttle.json` | partial：梭车（y 0 = 甲板顶面，朝北），由轨道起点段的方块实体画 |
| `assets/…/blockstates/`、`models/item/`、`data/…/loot_tables/` | 方块状态（轨道 4 朝向 × 3 段、控制台 4 朝向 × 通电）、物品模型、掉落表 |
| `validation.json` | 校验结果 |
| `preview/index.html` | 自包含 3D 演示（Three.js r128）：设备模型 + 弹射回放（速度 / 拖曳曲线） |
| `preview/template.html`、`preview/replays.json` | 模板与回放数据（`python tools/ai/test_emals_sim.py --dump art/emals/preview/replays.json`） |

## 约定（改模型必须遵守）
- Java 方块模型空间 0..16 px = 1 格；模型正面 / 弹射方向 = 北（−Z），方块状态按 FACING 转 y；只用合法旋转（单轴 0/±22.5/±45）。
- 梭车中心在前轮轮轴前 `SHUTTLE_REACH_M`（= `CatapultTuning.SHUTTLE_REACH`，静载正对）；推块前面离挂头后棱 `PUSH_GAP`；
  推块各级顶面 = 该级前缘处杆臂下沿 − `PUSH_MARGIN`（由 `push_steps()` 从弹射杆几何算，改杆就自动跟）。
- 不穿模校验（`clash_scan`）：R4 起挂上后前轮随动（转角 = −机头偏航），转向叉 / 机轮 / 弹射杆顺着轨道。包络 = 机身偏航 ±`ALIGN_YAW_DEG`
  × 随动残差 ±`CASTER_RESID_DEG`（画面同步滞后）× 行程中挂头横偏 ±`CLASH_LATERAL_M` × 俯仰 ±`CLASH_PITCH_DEG` × 弹射杆放下 0..1，
  前起落架全部块 × 梭车推块 / 底板、弹射杆 × 槽里车架与槽两侧甲板板做 OBB 分离轴检查（机轮压过槽口不算）；`ALIGN_*` 与
  `CatapultTuning` 相同，`CLASH_LATERAL_M` / 残差与 `test_emals_sim.py` 门限同源（资源契约测试核对）。
  梭车画面在游戏里锁到画面上的挂头（`EmalsTrackBlockEntity.lockedS`，杆方向含随动转角），所以按挂头为基准摆梭车。
- 挂钩最靠后（轮轴在起点后 `HOOK_BEHIND_M`）时梭车车架后端仍在起点段槽里。
- 物理侧的弹射杆夹角（`CatapultTuning.LAUNCH_BAR_LENGTH`）与模型放下角一致（`tools/ai/test_emals_assets.py` 核对）。
