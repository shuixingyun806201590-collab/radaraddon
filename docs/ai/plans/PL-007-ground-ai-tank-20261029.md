# PL-007 地面物理 AI 坦克（替换战役 T-72）：总体规划与拆卡

- 类型：新系统架构｜规划：Claude Opus 5.5 / 高（用户 10-29 指定"由你来规划"）｜拍板：用户｜状态：已拍板（第 7 段），GV-1/2/3 已派
- 用户原话（10-29）："再同步研发一个东西 地面物理ai敌人 用于替换我们的t72实体 使用我们的履带和车轮系统 ai敌人是真的会移动 寻路 转弯 寻找敌人 而且和那个ai舰一样的ai单方块控制系统 这东西会非常难 要保证物理不卡的同时研发一系列的巡路巡敌系统 由你来规划 基于我们现有环境 我非常完美主义"
- 用户问答（10-29）：车体蓝图 = **我们程序生成**；主炮 = **真实 CBC 穿甲弹**；炮塔 = **真实转动结构**；范围 = **只接战役敌人**（玩家自用 AI 车以后再说）。

## 1 现状（已核源码）
- 战役 T-72 = `CampaignVehicleBlock`/`CampaignVehicleBlockEntity`（`CampaignKind.T72`）：一个方块 + BER 画炮塔，只转炮塔不会动；`CampaignTankGun` 已用 CBCMS 标准穿甲弹 + `FireControlSolver.solveCbc` 开火；`CampaignVehicles` 在节点周围摆位。
- 车轮/履带：`vehicle/wheel/*` + `vs2/VsWheelInducer`（物理线程）+ `WheelVehicleSolver`；TR-1…TR-4 已合整合线（自动档 `TrackGearbox`、整宽地形采样、穿甲打断履带 `TrackDamage`）。**动力只来自 Create 转速**（`WheelBlockEntityBase` 里 `getSpeed()` → `WheelTuning.driveSpeed`），刹车/转向/左右来自红石总线 `WheelControlBus`。→ AI 的接入点：每船一条"AI 驱动覆盖"，替换 rpm 与红石量，物理求解器不动。
- 舰船 AI：SH-1（`ai/ship/*` Sense/Picture/Memory/Planner/Mode/Driver/Pilot/Weapons）、SH-2 单方块核心 `ship_ai_core`（`ShipCores` 报到、`VsHelmInducer`）、SH-NAV（`ai/ship/nav/*` 海图/规划/平滑/跟线/编队/预算）。地面 AI 照这套分层与命名做，不复用水面专用逻辑。
- 多级转台：TK-005 `ordinance_tel` 嵌套 Create 结构（一级方位 → CBC 炮座俯仰，服务端权威伺服、同步、存档、拆装都已做）。真实炮塔走它。
- 离线仿真：`tools/ai/test_track_sim.py`（297 门）已有履带闭环；AI 闭环在它之上扩。

## 2 不变量（所有 GV 卡共守，审查逐条查）
1. **物理不卡**：物理线程上不新增每子步工作；AI 只在主线程 20 Hz 写"驱动覆盖"，物理线程只读。覆盖超过 2 tick 不更新 → 回到原有 Create/红石逻辑；超过 2 s 没有 AI 心跳 → 刹车。
2. **主线程预算**：每辆车平均 ≤ 0.15 ms/tick；全部车辆寻路合计 ≤ 1 ms/tick（时间片，跨 tick 续算）；视线射线有全局配额与缓存。spark 下 8 辆同时活动 MSPT 增量 ≤ 3 ms。
3. **只读已加载**：地形只读已加载区块（AGENTS 扫描规则），未加载 = 未知，不当可通行；需要远行时沿路径走廊加有上限的票（复用 `AiFarKeep` 规则），不整片加载。
4. **VS 业务走 `VsPhysics`**；FakeLevel 先 `isLiveMinecraftLevel()`；战役单位只在主世界（DIM-1 规则）。
5. 不改现有 Registry ID / NBT 键语义 / SavedData 格式（只加可选键）；新包走独立通道，不往主通道追加。
6. 炮弹自有实体不 pin/discard 修坐标（AGENTS）。EventBus/tick/render/网络数据用顶层类。
7. 每层都有离线可复现的测试与变异检查；游戏内只做最终验收，不靠实机调参。

## 3 架构（分层，自下而上）
| 层 | 名字（建议） | 线程/频率 | 职责 |
|---|---|---|---|
| L0 物理 | 现有 `WheelVehicleSolver` + 新 `GroundDriveOverride` | 物理只读 | 每船左右履带目标地速、刹车（档位仍由 `TrackGearbox` 自动） |
| L1 驱动 | `GroundDriver` + `GroundModel` | 主 20 Hz | 期望速度/航向/曲率 → 左右速度；原地转向、倒车、坡道直上直下、侧倾/俯仰保护、卡住判定与脱困脚本 |
| L2 局部 | `GroundLocal` | 主 10 Hz | 8–12 s 轨迹采样（DWA 类），局部高度格 + 动态障碍（VS 船、实体、友车预约） |
| L3 全局 | `GroundNav*` | 时间片 | 可通行格（坡度、台阶、水深、方块类别：树叶/玻璃/栅栏/岩浆/悬崖）、分层 A*（区块入口图 + 区块内 A*）、方块变化增量失效、路径平滑成可行轨迹、道路偏好 |
| L4 编队 | `GroundPlatoon` | 主 | 2–4 车：开阔楔形/横队，窄路纵队，间距 12–20 m，共享路径、位置预约防互撞 |
| L5 感知 | `GroundSense`/`GroundPicture`/`GroundMemory` | 主 5 Hz | 目标（步行玩家、玩家车辆/船、低空直升机，按 `CampaignIntel` 规则）、视线（高度图粗判 + 方块射线终判，配额）、记忆衰减、排内共享 |
| L6 战术 | `GroundMode`/`GroundPlanner` | 主 5 Hz | 巡逻、行军、交战（找有视线的射击位、尽量车体掩蔽、正面装甲对威胁 ±30°、保持 150–600 m）、打几发换位、侧翼包抄、受损/断履带原地死战、搜索最后位置 |
| L7 炮塔火控 | `GroundGunnery` | 主 20 Hz | `ordinance_tel` 方位 + CBC 炮座俯仰；世界系目标每 tick 换到车体系（稳定器）；`solveCbc` 含本车速度与目标提前量；瞄准稳定 + 车体角速度小才开火；装填（AI 弹仓） |
| L8 战役 | `CampaignGround*` | 主 | 虚拟单位 ↔ 实体化 VS 坦克；远离玩家回虚拟（粗粒度沿路网移动）；击杀/残骸/旧静态 T-72 迁移；配置开关可回退静态 |
| L9 蓝图 | `GroundBlueprintGen` | 离线 | 程序生成 T-72 外形车体：两侧履带、核心方块、转台 + CBC 炮、装甲；离线校验（两侧对称、重心、核心朝前、炮塔全向不干涉） |

单方块核心：`radaraddon:ground_ai_core`（水平朝向 = 车头），与 `ship_ai_core` 同法报到；打掉核心 = AI 放手、车停。

## 4 难点与对策
- **履带车能力边界**：坡度/台阶/转向率/侧滑由 GV-1 用真实求解器闭环辨识，写成 `GroundModel` 常数表，GV-2 寻路代价与 L1 控制都只用这张表（单一事实来源）。
- **卡住**：判据 = 指令速度与实际速度、路径进度三者；脱困 = 倒车 → 偏移重规划 → 标记该格高代价（有过期）；连续失败上报战术层换目标点。
- **炮塔在移动 VS 船上**：TK-005 结构在船坞里，碰撞/渲染/同步按其不变量；GV-3 先做"静止车 → 匀速 → 颠簸"三级验证。若真实炮座装填 API 不可用，退路 = 从真实炮管口用 `CbcMsTankShot` 发真弹（炮塔仍真实转动）。
- **性能**：远处车辆不跑物理（回虚拟），近处才实体化；寻路分层 + 缓存 + 增量；视线配额；一切跨 tick 续算。

## 5 离线验证体系
- Java 闭环台：真实 `WheelVehicleSolver` + `WheelGround` 跑合成体素地形（丘陵、台阶、陡坡、树林、墙、水、村庄、弹坑、桥），物理 60 Hz / AI 20 Hz。
- 场景库 ≥ 30 张图，指标：到达率、卡住率、用时、碰撞、翻车、MSPT 估算；回归门写进测试。
- 回放导出 JSON，给用户一页俯视回放查看器（后续发布）。

## 6 拆卡（顺序与并行）
| 卡 | 目标 | 执行 / 分支 | 依赖 |
|---|---|---|---|
| GV-1 驱动层 | 核心方块、驱动覆盖、`GroundModel` 辨识、`GroundDriver`、卡住脱困、Java 闭环台、OP 调试指令（开到坐标） | Opus｜`feat/gv1-drive` | 无（现在开） |
| GV-2 寻路 | L2 局部 + L3 全局 + L4 编队，纯规则 + 地形接口；用 GV-1 的模型表（先用临时值，接口固定） | Fable 最高｜`feat/gv2-nav` | 接口与 GV-1 约定（现在开） |
| GV-3 车体与炮塔 | L9 蓝图生成 + 校验；L7 炮塔/火控/装填在移动 VS 车上可用 | Opus｜`feat/gv3-turret` | 现在开（核心方块 id 与 GV-1 约定） |
| GV-4 感知战术 | L5 + L6，排内协同 | 待 GV-1/2 | 后开 |
| GV-5 战役接入与性能 | L8、虚拟化、票、8 车压测、spark | 待 1–4 | 后开 |
| GV-6 回放查看器 | 俯视回放页 | 待 GV-2 | 后开 |

**接口约定（GV-1/2/3 共同遵守，改动需在本卡登记）**
- `GroundModel`（GV-1 拥有）：`maxSpeed(gear)`、`accel`、`brakeDecel`、`pivotRate(speed)`、`maxClimbSlopeDeg`、`maxStepBlocks`、`maxSideSlopeDeg`、`fordDepth`、`length/width/height`、`turnRadius(speed)`。
- `GroundTerrain`（GV-2 拥有）：`height(x,z)`、`cellClass(x,z)`（可通行/水/树叶/硬障碍/未知）、`version(chunk)`；游戏实现只读已加载区块，测试实现是合成地形。
- `GroundDriveIntent`（GV-2 → GV-1）：期望速度 m/s（可负）、期望航向或曲率、停车点；GV-1 负责执行与保护。
- 方块 id：`ground_ai_core`（GV-1 注册）；GV-3 生成蓝图时引用它。
- **GV-2 登记（10-29，Fable）**：
  - `GroundModel` 签名按 GV-2 分支 `ai/ground/GroundModel.java` 的临时版写死（方法：`maxSpeed(gear)`/`maxSpeed()`/`maxReverse()`、`pivotRate(speed)`、`turnRadius(speed)`、`tanClimb()`/`tanSide()`；字段：`accel`、`brakeDecel`、`pivotRateStill`、`maxClimbSlopeDeg`、`maxStepBlocks`、`maxSideSlopeDeg`、`fordDepth`、`length/width/height`、**新增 `lateralAccel`**（转弯侧向加速度上限，`turnRadius = v²/lateralAccel`）。合并 feat/gv1-drive 时以 GV-1 文件为准，但请保留这些签名与单位（m、s、rad）。
  - `GroundTerrain` 新增 `waterDepth(x,z)`（水面到水底的格数；`height` 为履带所压表面的 Y，水下取水底）；`cellClass` 取值 `GroundCell`：UNKNOWN/OPEN/ROAD/SOFT/WATER/TREE/SOLID/LAVA。
  - `GroundDriveIntent` 定稿：`mode`（STOP/DRIVE/PIVOT）、`speed`（m/s，负 = 倒车）、`curvature`（1/m，正 = 航向增大；偏航率 = `curvature × max(|v|, 1 m/s)`）、`heading`（DRIVE 下 1 s 后期望航向，PIVOT 下目标航向）、`stopX/stopZ/stopDistance`、`urgent`、`why`。航向约定 `atan2(dx,dz)`。
  - GV-1 要喂回 `GroundNavState`（x、z、y、heading、speed、yawRate、`driverStuck`）；`driverStuck` = 指令速度 ≥ 0.5 而实际 < 0.1 持续 3 s。

## 7 拍板（用户 10-29）
蓝图程序生成｜真实 CBC 穿甲弹｜真实转动炮塔｜只接战役敌人。其余按本卡推荐执行。

## 8 回顾（实测后补）
