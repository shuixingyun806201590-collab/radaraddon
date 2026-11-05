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
- **GV-1 定稿登记（10-29，GV-1 执行者；只改本段）**：① 方块 id 定为 `radaraddon:ground_ai_core`（`ai/ground/core/GroundCoreRegistry.ID`，方块 / 物品 / 方块实体同名），水平 FACING = 车头（放置时朝玩家视线方向，同 `ship_ai_core`），无 NBT；蓝图里一车一个，与履带同向。② `GroundDriveIntent(speed, heading, curvature, stopX, stopZ)`：航向约定 yaw = atan2(前.x, −前.z)（0 = 北 −Z，右转为正），曲率右转为正，NaN = 不指定；优先级 停车点 > 航向 > 曲率 > 直行；停车点模式 speed 取绝对值为巡航上限、负 = 倒车开过去。上层每拍调 `GroundPilots.post(shipId, intent, gameTime)` = 心跳（2 s 不来就刹）；读结果 `GroundPilots.pilot(id).lastOutput()`（状态 IDLE/DRIVE/PIVOT/ARRIVED/ESCAPE/STUCK/NO_HEARTBEAT、脱困次数、STUCK 时的卡住位置给 GV-2 标高代价）；重规划后调 `GroundPilots.reset(shipId)` 清卡住 / 脱困状态。③ `GroundModel` 另有 `maxSpeed()`、`stopDistance(v)`、`effTrack`、`tipSlopeDeg/tipLatG`、`accel10`；表由 `tools/ai/test_ground_ai.py --write` 生成，GV-3 换真蓝图（方块质量 / 履带格数）后按卡 [GV-1](../tasks/2026-10-29-gv1-ground-drive.md) 第 3 段重辨识。
- **GV-3 登记（10-29，执行者 Opus）**：
  - 蓝图 `data/radaraddon/ground_blueprints/t72.nbt`（原版结构格式 + `gv` 元数据），车头 = 南（+z），核心 `radaraddon:ground_ai_core[facing=south]` 放在结构 (1,0,4)（炮塔正下方右侧，GV-1 未注册时读成空气、蓝图照建）；两侧各 7 格 `track_heavy`（右 = 结构 x 0，左 = x 4），**没有 Create 传动**：GV-1 的驱动覆盖必须在没有动力网络时也给履带地速。质量（VS 表）组装后 51 t（炮塔是结构实体不计入），组装前 76 t；重心在转台后 0.21 m、离地 1.0 m。
  - 生成：`GroundTankSpawner.request(level, "t72", 地面点, 车头MC偏航)` → 数 tick 建成（放方块 → 建船 → 转向 → 补胶 → 组转台）；`GroundGunRegistry.attach(level, 船号, 转台船坞坐标, 蓝图)` 接管火控（读档后 GV-5 要重新 attach，GV-3 不存盘）。
  - 火控（GV-4）：`GroundGunnery.aimAt(世界点, 速度m/s[, 半径])`、`hold()`、`ready()`、`fire()`、`aimError()`（°）、`ammo()`、`blockReason()`；`GroundGunRegistry.external(船号, true)` 后注册表只 tick 不再自己瞄。**射界**：+14° 平地约 390 m（8 格/tick、g −0.05），超出报 `above elevation limit`；近处低于俯角报 `below depression limit`；L6 的 150–600 m 请改为 ≤ 380 m 或抢高地。
- **GV-2 登记（10-29，Fable）**：
  - `GroundModel` 签名按 GV-2 分支 `ai/ground/GroundModel.java` 的临时版写死（方法：`maxSpeed(gear)`/`maxSpeed()`/`maxReverse()`、`pivotRate(speed)`、`turnRadius(speed)`、`tanClimb()`/`tanSide()`；字段：`accel`、`brakeDecel`、`pivotRateStill`、`maxClimbSlopeDeg`、`maxStepBlocks`、`maxSideSlopeDeg`、`fordDepth`、`length/width/height`、**新增 `lateralAccel`**（转弯侧向加速度上限，`turnRadius = v²/lateralAccel`）。合并 feat/gv1-drive 时以 GV-1 文件为准，但请保留这些签名与单位（m、s、rad）。
  - `GroundTerrain` 新增 `waterDepth(x,z)`（水面到水底的格数；`height` 为履带所压表面的 Y，水下取水底）；`cellClass` 取值 `GroundCell`：UNKNOWN/OPEN/ROAD/SOFT/WATER/TREE/SOLID/LAVA。
  - `GroundDriveIntent` 定稿：`mode`（STOP/DRIVE/PIVOT）、`speed`（m/s，负 = 倒车）、`curvature`（1/m，正 = 航向增大；偏航率 = `curvature × max(|v|, 1 m/s)`）、`heading`（DRIVE 下 1 s 后期望航向，PIVOT 下目标航向）、`stopX/stopZ/stopDistance`、`urgent`、`why`。航向约定 `atan2(dx,dz)`。
  - GV-1 要喂回 `GroundNavState`（x、z、y、heading、speed、yawRate、`driverStuck`）；`driverStuck` = 指令速度 ≥ 0.5 而实际 < 0.1 持续 3 s。
- **合并登记（10-29，主会话，`feat/gv-int`）**：`GroundModel` 以 GV-1 文件为准，补 GV-2 要的 `lateralAccel`（速度表 v²/最小半径的最小值）、`maxReverse()`、`tanClimb()/tanSide()`、`placeholder()`（= `T72`）。**未统一**：GV-2 的导航意图（航向 `atan2(dx,dz)`，0 = 南 +Z，曲率正 = 航向增大）与 GV-1 `GroundDriveIntent`（航向 0 = 北 −Z，右转为正）约定不同，`GroundNavState` 的回喂也未接——由 GV-4 写适配层并加换算测试。
- **GV-INT 登记（10-29，Fable，`feat/gv-int`；只加本条，卡 [GV-INT](../tasks/2026-10-29-gv-int.md)）**：
  - `GroundModel.T72` 按 GV-3 真蓝图重辨识（`tools/ai/ground/T72Hull.java` 由 `ground_blueprint.py gen` 生成）：8.0 × 5.0 × 2.69 m（含车尾油桶）、50 950 kg、质心离地 1.00 m、轮距 4 m；原地转向 0.52 rad/s；侧翻 66°、规划侧坡 49° **高于直上坡 26.6°**——侧坡规则对这辆车不起约束（纯规则仍在，`GroundModel.withSideSlope(deg)` 给保守变体 / GV-4 受损载重车）。
  - GV-1 曲率意图定稿与 GV-2 一致：偏航率 = 曲率 × max(|实际速度|, 1 m/s)，倒车不反号。GV-1 下坡刹车只在发动机制动（RAMP 0.6）顶不住时用，且与差速转向隔拍交替（刹着的履带不驱动）。
  - 适配层 `ai/ground/GroundNavBridge`（纯）+ `GroundNavLink`（游戏侧，按船号）：航向 `yaw = π − h`、曲率 / 偏航率反号；STOP → 刹停、PIVOT → 航向意图速度 0、DRIVE → 曲率意图，离终点 ≤ 10 m 或导航已 ARRIVED → GV-1 停车点意图（停到 0.5 m）；回喂 `GroundNavState`（driverStuck = GV-1 三次脱困失败的 STUCK；驾驶员 ESCAPE 中导航 `follower.touchProgress`）；导航换路 → `GroundPilots.reset`。GV-4/5 每拍：`GroundNavLink.feed` → `pilot.tick` → `GroundNavLink.post(…, pilot.arrived(), gameTime)`。
  - `GroundTerrainLevel.cellClass`：`CampaignRoadQuery.builtClass` ≠ NONE 的列一律 ROAD（铺装块无关）；护栏是石砖墙 → SOLID，桥面横向离不开。
  - **桥宽改定**：RD-1 桥面 = 路宽 7 + 每侧 1 列 = 净宽 9，护栏在第 11 列（原"最外铺装列放护栏"净宽只有 3，5 m 车过不去）；`CampaignRoadBuilder` 的 BRIDGE 掩膜半径 `halfWidth + 2.5`。GV-2 门 / 桥场景按 7 格门、9 格桥 + 护栏重做。
  - GV-2 预算门按机器校准折算（`CALIB` 行，本机慢 1.8×）；游戏内由 GV-5 设 `GroundNavBudget.nanosPerTick = 1 ms`。闭环台 `tools/ai/test_ground_chain.py`（真车跑 GV-2 场景）。
  - **留给 GV-4**：目标 → `pilot.goTo(x,z)` / `halt()`；战术层每拍只调 `GroundNavLink` 三个入口；射击位 ≤ 380 m（GV-3）；`GroundModel.withSideSlope` 做受损变体。**留给 GV-5**：按船号创建 `GroundNavPilot`（`GroundTerrainLevel.of(level)` 一世界一份、`GroundNavBudget` 全服一份且 `nanosPerTick` 1 ms、`GroundReservations` 一份）、读档后重新 attach、`onBlockChanged` 钩子、虚拟行军沿 `CampaignRoadQuery.graph`。
- **GV-4 登记（10-29，Fable，`feat/gv4-tactics`；只加本条，卡 [GV-4](../tasks/2026-10-29-gv4-tactics.md)）**：
  - 纯规则 `ai/ground/tac/*`：`GroundTactician`（门面，每拍 `tick(picture, obs, nObs, sight, sightBudget, drivable, roads, net, member, gun, nav)`）、`GroundSense`（5 Hz）/ `GroundTrack` / `GroundMemory`、`GroundPlanner`（模式 `GroundMode`：PATROL / MARCH / FOLLOW / CLOSE / ENGAGE / SCOOT / FLANK / HOLD / SEARCH）、`GroundFirePos`、`GroundLos` + `GroundSightBudget`（**全服一份**，每 tick `beginTick()`，默认 6 射线 / 48 粗判）、`GroundPlatoonNet`（**一排一份**）、`GroundBallistics.maxRange(dh)`（+14° 弹道表）、`GroundRoadGraph`、`GroundTacRules`（每车型一份常数）。端口：`GroundSight`（高度图 + 射线）、`GroundDrivable`、`GroundGunPort`、`GroundNavPort`。
  - 游戏侧 `ai/ground/GroundTacUnit`（**一船一个，GV-5 创建 / 读档后重建**）：`new GroundTacUnit(船号, tacId, GroundNavPilot, GroundTacRules, GroundGunRegistry.get(船号), GroundNavBudget)`（构造即 `GroundGunRegistry.external(船号,true)`）；`home(x,z)`、`march(x,z)`（NaN = 巡逻）、`rank`（0 领车）、`zone`、`immobile`（GV-5 从 TR-4 `TrackDamage` 钩子置位；否则按导航"stuck limit"推断）；每拍 `tick(level, gameTime, contacts, n, navBudget, sightBudget, GroundTacSight.of(level)（一世界一份）, obs, nObs, GroundRoadNet.graph（一区一份，`refresh(level, zone)` 几秒一次）, GroundPlatoonNet, member, GroundPlatoon, mates[], nMates)`，内部按序 `GroundNavLink.feed → 战术 → GroundTacNav.drive（导航 → 限速 / `GroundNavLink.face` / `post`）`；`status()` 一行给 `/radar_ai ground status`。候选目标一排一拍 `GroundTacSense.gather(level, homeX, homeZ, reach, obs)`（豁免 / 空中 / 据点半径规则在此）。顺序要求：`GroundPlatoon.update` 在各车 `tick` 之前（本单位交战时自置 `platoon.detached[rank−1]`）；`GroundGunRegistry` 仍在服务端 tick 末尾 tick 火控。
  - 新入口：`GroundNavBridge.face(navHeading)` / `cap(intent, cap)`、`GroundNavLink.face(船号, navHeading, gameTime)`（车停着时代替 `post`，驾驶员原地转向）；`GroundPlatoon.detached[]`（可选，默认 false）。GV-1/2/3 语义未改。
  - 规则值（`GroundTacRules`）：步行 700 / 车船 900 / 直升机 700 m 且 ≤ 60 m AGL；射程 ≤ 380 m 或弹道表（高差）；偏好 300 m、最近 60 m；正面 ±30°；3 发换位 ≥ 25 m；包抄 ±70°、250 m；丢失 8 s 搜索、到位 20 s 放弃；记忆 30 s；误伤走廊 7 m。**开火三闸**：本车视线 ≤ 0.6 s 内确认 + 射程表内 + 走廊无友车；排内共享的位置只能开过去。
  - **留给 GV-5**：创建 / 销毁 `GroundTacUnit` 与 `GroundPlatoonNet`、`GroundSightBudget`（全服）与 `GroundTacSight`（一世界）；`TrackDamage` → `immobile`；每拍 `gather` + 各车 `tick`；按战役单位给 `home/march/rank`；8 车压测时若射线不够把 `raysPerTick` 提到 8–12；读档后 `GroundGunRegistry.attach` 再建单位。**留给 GV-6**：回放扩展 `gv4-tactics-1`（`docs/ai/assets/ground_nav/replay-format.md`）。
- **GV-5 登记（10-29，Claude Opus，`feat/gv5-campaign`；只加本条，卡 [GV-5](../tasks/2026-10-29-gv5-campaign.md)）**：
  - 游戏侧总管 `campaign/CampaignGroundTanks`（主世界、`CampaignRuntime.run` 每 tick 调，随战役暂停；顶层类、无 lambda）：节点 T-72 按合同号排序后均分成 ≤ 4 车的排（`GroundCampPlatoons`），**排整体**实体 / 虚拟（`GroundCampPlan`：玩家 ≤ 800 m 实体化；全部 > 1100 m 满 30 s 且无交战、30 s 内未挨打才回虚拟；实体 + 在建 ≤ 8 车，不够时可让出一个闲置远排）；每车 GV-3 蓝图（出生点 = 虚拟位置附近 4 圈 × 8 向找能放的平地，脚印里的旧 T-72 残骸照旧清掉）+ `GroundTacUnit` + 排的 `GroundPlatoon` / `GroundPlatoonNet`；home = 单位家位，march = 节点受攻击时节点坐标；票 = `AiFarKeep.touch`（跟随 / 前探 / 地形票，回虚拟时 `release`）。全服一份 `GroundNavBudget`（`nanosPerTick` 1 ms）、`GroundSightBudget`（**`raysPerTick` 8**，8 车台证明与不限射线等效）、一世界一份 `GroundTerrainLevel` / `GroundNavMap` / `GroundReservations(16)` / `GroundTacSight`、一区一份 `GroundRoadNet`；排与车每拍轮转起点（共享局部预算公平）。
  - 生命周期纯规则 `ai/ground/camp/GroundCampLedger`（游戏与替身同一份）；存档只加 `CampaignUnit` 可选键 `gvTel`（炮塔 TEL 船坞坐标）/ `gvBuild`（在途建造船号，读档删半成品）；断履带 = `vehicle/wheel/TrackRowWatch`（TR-4 排尾格状态变化时报到）→ `GroundTacUnit.immobile`（不再从卡住推断），并存为单位 task `GV_HOLD`；配置 `ground_ai`（1 默认 / 0 回退静态方块）。
  - 击杀等价：车体吃 CBC 动能弹走 `CampaignCbcHits.kinetic` 同一伤害式（履带格交 TR-4）；死亡 → 删船体（先拆炮塔结构）→ 原 `campaign_t72[wreck=true]` 残骸一次；本车炮弹出膛打 `CampaignSource`。
  - 改既有：GV-2 `GroundNavPilot`：局部（避撞）决策不再受 1 ms 墙钟上限（上限只限寻路 / 建图），计数预算拒掉的到期决策 `localStarveTicks` 2 拍后照做——8 车台互撞的根因是末位车的避撞决策被共享预算饿死；GV-2 / GV-4 / chain 台无墙钟上限，行为不变、GV-3 `GroundTankSpawner.done/footprint`、GV-4 `GroundTacSight.own`（本车射线跳过 `GroundRayTrim`）与 `GroundTacUnit.immobile` 语义、`GroundCommands`（`campaign/platoon/spawn/clear/reset_stats`）。
  - **留给 GV-6 / 后续**：回放未加战役层；虚拟行军只沿路网粗走，不模拟虚拟交战；玩家非 VS 载具仍按步行（GV-4 规则）。
- **GV-7 登记（10-29，Claude，`feat/gv7-tr6-retune`；只加本条，卡 [GV-7](../tasks/2026-10-29-gv7-tr6-retune.md)）**：`GroundModel` 未改（TR-6 后重辨识与表一致）。GV-2 `GroundDriveIntent` 新增 `stopClear`（`GroundNavPilot.tick` 填：本车到停车点线段 + 半对角线扫掠离所有 contact ≥ `stopClearMargin` 1 m）；`GroundNavBridge` 的 GV-1 停车点模式（终点 10 m 内 / 导航到达后停准）只在 `stopClear` 时用，导航到达后停车点 > `ARRIVE_SETTLE_MAX` 3 m 或不通 → 刹停。`GroundLocal` 贴着的友车除中心距不缩外，盒间隙（`GroundNavMath.boxGap`）≥ min(`touchFloor` 0.15 m, 当前)，采样点间 `touchSubSteps` 4 分点。GV-1 慢判据参考速度按 `GroundModel.accel` 爬升。GV-4 `GroundTacRules.atPosRadius` 4 m：射击位候选 ≥ `rangeMin + atPosRadius`（推出去）、到位须最近射程外且看得见或导航已到点。
- **RD-1 路网登记（10-29，RD-1 执行者；只加本条）**：`campaign/CampaignRoadQuery`（主线程、只读、O(1)/列、不碰区块）：`builtClass(level,x,z)` = NONE/ROAD/BRIDGE（已施工完的铺装）、`isPlanned(level,x,z)`（已规划含未施工）、`graph(level,zone)`（`RoadGraph`：顶点 id = 战役节点号 / 1000+据点号 / 200+区号的区入口；边 = 粗路点 + 每点 kind）、`centerline(edge)`（1 格采样 x,z,y,kind,航向）、`nearest(level,x,z,maxDist)`（偶发调用，线性）。约定：GV-2 `cellClass` 把 ROAD/BRIDGE 记为低代价可通行，BRIDGE 上不允许横向离开；路宽 7（铺装 5 + 路肩 2）、纵坡 ≤ 1:4（每 ≥4 格最多一级 1 格台阶，低于 GV-1 的 26°/1 格）、桥面 = 水面上 2 格、护栏石砖墙在最外铺装列（车宽按 5 算正好）；GV-5 沿 `graph` 的边做虚拟行军，边 state FERRY 处有 GAP 不通车。路面方块见 `CampaignRoadStyle.roadBlock`。卡：[RD-1](../tasks/2026-10-29-rd1-campaign-roads.md)。

## 7 拍板（用户 10-29）
蓝图程序生成｜真实 CBC 穿甲弹｜真实转动炮塔｜只接战役敌人。其余按本卡推荐执行。

## 8 回顾（实测后补）
- 11-03 用户："可玩性比较低"——转到 [PL-009 可玩性](PL-009-ground-ai-fun-20261103.md)（公平层 / 性格 / 节奏），待拍板。
