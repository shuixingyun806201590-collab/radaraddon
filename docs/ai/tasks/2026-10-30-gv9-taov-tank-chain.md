# GV-9 AI 坦克改走 TAOV 链路：结构炮塔蓝图 → ai_schematic 存档 → TAOV 生成 → GV AI 驾驶与火控

> 给执行者：第 4 段验收不许删改。

- 状态：阶段 3 已推待审（读透 TAOV 0.7.21 源码后修一条线：炮座 + companion + TAOV 质量线、TAOV 控制律、车轮卡顿过期）；运行待验
- 来源：用户 10-30 实机（GV-8 诊断后）："蓝图就是错的……炮塔要动起来是先用 taov_core:cannon_companion 贴着 createbigcannons:cannon_mount，还要用 create:super_glue 把炮管沾上……火炮底座是本格往上的第 3 格才构建那一层的火炮，目前低了一层……要用 taov_core:ai_schematic 这个方块保存成蓝图他才能变成 TAOV 的 ai 野怪"。用户拍板（同日问答）：①开车 / 寻路 / 战术 / 瞄准开火仍由 GV AI；②TAOV 格式蓝图由我出摆放指令、用户在游戏里用 ai_schematic 保存；③companion 贴炮座侧面，炮塔装甲粘在 companion 上
- 执行：Claude（GV-8 同会话）；审查：主会话 Claude
- 基线：`feat/gv8-turret-assemble`（GV-8 之上）｜分支同名
- 部署：不部署、不合线、不开 PR
- 相关：[GV-8](2026-10-30-gv8-turret-assemble.md)、[SH-3](2026-10-29-sh3-player-ship-ai.md)（TAOV 结构炮塔 `ICannonAccess` 驱动）、经验 [ship-ai-player-core](../../../工作经验/lessons/ship-ai-player-core.md)、`docs/ai/JAR-AI-BLUEPRINTS.md`（jar 内 TAOV 蓝图打包）

## 1 为什么改
GV-8 的诊断行（用户 10-30 19:18 latest.log）给出确切原因：`create-exception … unmovableBlock … steel_cannon_chamber`——整合包的改版 CBC 不让 Create 轴承搬"没被炮座组装过的"炮身块，所以 `ordinance_tel` 一级转台吃炮身那条路在这个包里根本走不通。用户给的正确搭法就是 TAOV 自己的"结构炮塔"（jar 内 `default-xgetl` 实证：炮座在 y、y+1 普通方块、炮在 y+2；`cannon_companion` 只跟随方位）。

## 2 新链路
1. **蓝图**（阶段 1，本次）：`tools/ai/ground_blueprint.py` 重排 T-72——车体层 (0,0,0) CBC 炮座（垂直朝下、朝南）、(-1,0,0) `cannon_companion`（朝上）、(1,0,0) 地面 AI 核心；炮塔地板 u=1（炮座正上方一格是地板，炮闩 / 药筒室下方留空）、两颊 u=2；炮 u=2（炮闩 f=-2、药筒室、弹室 = 耳轴 f=0、炮管 f=1..5，共 8 格，Connections 互指）；车尾 (-1,0,-3) `ai_schematic`、(1,0,-3) `ai_manager`。胶 5 块：companion↔地板、地板层、左颊、右颊、炮管一块；地板 / 两颊与炮不同盒 → companion 只带装甲，炮由炮座组。不再有 `ordinance_tel`。
2. **游戏内摆放**（阶段 1，本次）：OP `/radar_gv3 layout` 在前方 12 格按蓝图放方块（带炮身 BE 数据）和胶实体，不建船。用户检查后右键 `ai_schematic` 存为 TAOV 蓝图，把 `ai_schematics/<namespace>-<name>.nbt` 发回。
3. **打包**（阶段 2）：`python tools/ai/jar_ai_blueprint.py add <文件> --type ship --no-pool`（只进 jar，不进 TAOV 随机生成池）。
4. **生成**（阶段 2）：`CampaignGroundTanks` 不再 `createShipWithBlocks`，改走 `CampaignBodies` 已用的 `TaovAISpawningUtils.spawnVehicleFromUnit(template, pos, level, blackboard)`；TAOV 负责放方块、写 BE、胶、组炮座与 companion。
5. **控制**（阶段 2）：GV-1/2/4 照旧（`ground_ai_core` 在蓝图里）；GV-3 火控的炮塔端口从 `ordinance_tel` 换成 TAOV `ICannonAccess`（SH-3 `ShipGuns` 同一驱动：`YawInterface/PitchInterface.setSpeed`、`taov$fire`），装填仍走 CBC `bigCannonInsert`。TAOV 自己的 AI 方块（ai_helm 等）不放，避免和 GV 抢方向盘。
6. **熔断 / 诊断**：GV-8 的熔断与 `[GV-8]` 诊断保留，阶段 2 把诊断换成"炮座 / companion 是否组装、炮是否在"。

## 3 阶段 1 现状（过渡期行为）
- 战役（`ground_ai=1`）和 `/radar_gv3 spawn` 仍走旧建造路径；新蓝图没有 `ordinance_tel`，炮塔必失败（`tel-missing`），GV-8 熔断后节点退回静态 T-72。这与当前实机（unmovableBlock 必失败）结果相同，只是原因换了；阶段 2 接上 TAOV 生成后消失。
- 车高 3.5 m（炮在炮座上 2 格，比原 T-72 高一层）；炮口 3.0 m；俯角全向 −6°（炮高过车体）。

## 4 验收（不许删改）
1. 蓝图离线校验全过，含新增：companion 水平贴炮座、ai_schematic / ai_manager 各一、炮座上 1 格非炮身且上 2 格为耳轴弹室、companion 泛洪恰好只吃炮塔装甲、炮座从耳轴组成 8 格炮、炮管胶盒只含炮身；变异"炮低一层""companion 不贴炮座"被抓。
2. GV-3 / GV-1 / 战役台在新蓝图上不回归（俯角表、车体表重生成）。
3. `/radar_gv3 layout` 摆出的方块与胶和蓝图一致（游戏内待验）。
4. 阶段 2：TAOV 生成 → GV AI 接管 → 炮塔转、CBC 炮开火（游戏内待验）。

## 5 结果（阶段 1）
- 提交：`e1e85583`（蓝图 + layout 指令）、`ec56bef7`（swing 用固定不平俯角表）、`ef695608`（`GroundModel.T72` 按新车体重辨识）；中间 `288480a5` 试过让 8 车固定顺序跑用旧俯角表，无效，已 `73f37309` 撤回。
- 蓝图：`ground_blueprint.py gen` 35 项全过；车高 3.50 m、炮口高 3.00 m、炮口在转台前 5.5 m、俯角全向 −6°、组装后 50.0 t、重心 h 1.00 m（组装前 98.1 t、h 1.74 m，门放宽到 2.0 m：只在生成到组装那一下）。
- 测试：`test_ground_blueprint` 49 项、变异 14/14（新增"炮低一层""companion 不贴炮座"）；`test_ground_gunnery` 73、变异 11/11（swing 改用固定的 GV-3 不平俯角表——T-72 表变平后"不按扫过区间夹俯角"的变异等价，测不出）；`test_ground_ai` 189（`--write` 重辨识后）；`test_ground_tac` 208；`test_ground_chain` 134；`test_ground_nav` 60/60。
- **`test_ground_campaign` 121/122**：所有真实门全过（8 车各跑互撞 0、误伤 0、翻车 0），挂的是变异"撤掉 GV-5 防饿死"不再被抓。GV-8 末端提交上能抓到（16/16）；换成新车体后，8 车固定顺序跑在没有防饿死时也不再互撞（时序复现依赖车重 / 炮塔高度 / 开火时机）。改用旧俯角表无效（已撤）。防饿死代码未动；这是回归守卫变弱，不是行为回归。待办：为 GV-2 饿死另做不依赖蓝图的确定性复现（例如台架里直接把局部预算设成必然先耗尽的顺序），本阶段未做。
- 编译：临时 Forge 类路径编 `GroundGunCommands / GroundTankLayout / GroundGunSpec / GroundTankBuild`：与基线同为 249 错（全在未改文件），GV 文件 0 错。非整包。
- 过渡期：战役与 `/radar_gv3 spawn` 仍走旧建造，新蓝图没有 `ordinance_tel` → `tel-missing`，GV-8 熔断后退回静态 T-72（与实机现状同结果）。

## 6 用户游戏内步骤（阶段 1）
1. 平地上 `/radar_gv3 layout`：前方 12 格出现 T-72（车头朝南）。看：炮座在车体层中间，左边贴 cannon_companion，炮座正上方一格是炮塔地板，炮在再上一格，两颊装甲；胶可见。
2. 不对的地方直接在游戏里改（摆法以你的为准），改了告诉我改了哪几格，我同步回生成器。
3. 右键车尾左侧 `ai_schematic` 存蓝图（名字建议 `t72`，命名空间 `radaraddon`），把 `ai_schematics` 文件夹下对应 .nbt 发回。

## 7 阶段 2（用户存的 default:T72 已打包；GV 接管）
**证据**
- 用户 10-30 存的 `default-T72.nbt` 与生成器逐格一致（63 格；炮座 / companion / 核心 / 炮位置相同）；胶只差一块：用户删了 companion↔地板那块、加了 u=2 f=0 一排（两颊 + 耳轴）。以用户文件为准打包：`jar_ai_blueprint.py add --type ship`（weight 0：只供指令 / GV，不自然刷新），提交 `ad25d104`。
- 用户 10-30 22:55 实机（jar `build=6e073c50`，整合线，**不含**本阶段 `405c8443`）：`/radar_gv3 spawn` → `[GV-8] … tel-missing | … at telYard CannonMountBlockEntity`。根因：GV-9 蓝图已没有 ordinance_tel（bp.tel 处是 CBC 炮座），旧建造路径仍去那里找 OrdinanceTelBlockEntity。同一行也证明炮座落在预期位置。
- 同日 `/cai spawn default T72`（船 20）：生成成功、GV 地面核心挂上（`[GroundAI] core removed on ship 20` 发生在用户 `/cai reset` 时）；没人开车、没人组炮座 = 旧 jar 预期。"蹦蹦跳跳" 日志里没有可定位的信息，待新 jar 再看。

**改动（`405c8443` 起）**
- `GroundTaovSpawn`：`CampaignBodies.find("default:T72")` + `TaovAISpawningUtils.spawnVehicleFromUnit`（与 `/cai spawn`、战役飞机同一入口；先 `TaovAiBridge.ensurePoolSlot`）。
- `GroundTankBuild` TAOV 模式（`GroundTankSpawner` 对 t72 且 TAOV 认得 default:T72 时开）：生成 → 等船体（≤ 10 s）→ 转向 → 在船坞盒里找 CBC 炮座（`ICannonAccess`、非 tel，≤ 2 s）→ `taov$assemble()` → 炮座组装且有 CBC 炮才算成；失败一行写炮座状态 / 组装 / 炮 / CBC 最后的 AssemblyException / 炮座上 2 格方块。TAOV 不认得蓝图时退回旧路径（必然 tel-missing → GV-8 熔断）。
- `GroundTurretMount`：炮座（非 tel）时按炮座 yaw / pitch 接口转速瞄准，闭环在读回的炮膛方向上，`GroundMountServo` 自学两轴方向（不依赖 TAOV / CBC 角度与转速正负约定）；装填 / 开火照旧（CBC `bigCannonInsert` / `fireShot`）。不用 `ai_big_cannon_controller`、不填炮弹 nbt。
- `/radar_gv3 adopt`：把 32 m 内带 CBC 炮座的船（如 `/cai spawn default T72`）交给 GV-3（组装炮座、登记火控）。
- `CampaignGroundTanks.findTel / deleteHull` 认 CBC 炮座。

**测试**
- `test_ground_blueprint`：新增 `build:legacy-tel-missing-repro`（蓝图 bp.tel 处是炮座、无 tel → 旧路径必然 tel-missing）与 `build:t72-takes-taov-path`（spawner 把 t72 交给 TAOV 路径；taovTick 生成 → 转向 → 找炮座 → 组装 → 炮在）；变异"t72 留在 tel 路径""TAOV 路径找 tel"被抓。部署 jar 对应的 `6e073c50` 上 `build:t72-takes-taov-path` 不过（复现实机）。
- `test_ground_campaign`：新增静态 `gv9:campaign-builds-taov-t72`、`gv9:campaign-mount-hooks`。
- GV-5 防饿死变异：新增 `camp_eight_8_starve`（局部决策计数预算每拍 0，每次到期决策都被拒）：有 `localStarveTicks` 互撞 0 拍、撤掉 140 拍——不依赖蓝图 / 开火时机 / tick 顺序；原固定顺序门保留；其它门未放宽。该变异两处都列。
- `test_ground_gunnery`：`mount_servo`（方位转向与速度相反、俯仰同向，两次换命令）误差 ≤ 0.5°、只翻一次；变异"永不学方向"被抓。
- 编译：临时 Forge 类路径；本阶段文件只剩缺 TAOV jar 的错误（本机没有 TAOV），其余 0 错——TAOV 调用照抄 `CampaignBodies` / `ShipGunAccess` 现有写法，**整包编译交 Grok**。
- 最终结果（代码 `e674b3e9`；串行跑，非并行）：`test_ground_blueprint` **51/51、变异 16/16**；`test_ground_gunnery` **81/81、变异 12/12**；`test_ground_campaign` **126/126**（含全部变异，防饿死变异由 `camp_eight_8_starve` 与固定顺序两处都抓到）；`test_ground_tac` 208/208；`test_ground_ai` 189/189；`test_ground_chain` 134/134；`test_ground_nav` 60/60；`workspace.py check` PASS。`mount_servo` 第一版第二个命令恰好是第一个命令的对跖点（−120°），未学方向的变异停在那里假过，已改为 −150°（`e674b3e9`）。

**待用户实机（需要含 `405c8443` 的 jar）**：`/cai spawn default T72` → `/radar_gv3 adopt` → `target me` / `fire`；`/radar_gv3 spawn`；日志找 `[GV-9]`。
- 审查补充（主会话 15:54：合入 integrate@5923fea2 的 405c8443 上 `mount-servo-never-learns` 存活）：原因是 `mount_servo` 第二个命令 −120° 恰为第一个命令 60° 的对跖点，未学方向的伺服反向转到那里误差为 0。`e674b3e9` 改为 −150°；`859cf9d3` 再加门 `mount_servo:flips ≥ 1`（方位轴初始方向反，必须学到），变异按两道门检查。`test_ground_gunnery` **82/82、变异 12/12**（被 yawErr 与 flips 两门同时抓到）；`workspace.py check` PASS；战役台本次无改动（上一轮 126/126）。

## 8 阶段 3（用户 10-30："先把东西跑通，排查一条线的故障，保证 90% 没问题，研究透 TAOV 到底怎么工作"）
事实全部来自 TAOV 0.7.21 / ControlCraft 2.25.6 反编译（`research/taov-controlcraft-ai-20261025` 分支，不进主线）、CBC 5.8.2 反编译与用户日志 `7272e497`；结论写在 [TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)。

**目标线**：战役排变实体 / `/radar_gv3 spawn` → `GroundTaovSpawn`（TAOV 池船 + 用户 `default:T72`）→ 转向 → 找 CBC 炮座 → `GroundTaovTurret.bringUp` → GV-3 火控 → GV-4 开车打仗；手动线 `/cai spawn default T72 <坐标>` → `/radar_gv3 adopt`。

**查到的四个问题（证据）**
1. TAOV 不会自己装炮：只有 `ai_big_cannon_controller` 的 lazyTick 会 `tryAssembleAll`；`taov$assemble` 吞 AssemblyException；`cannon_companion` 只在它左手边（ControlCraft `leftDirection`）的炮座装好后才在自己下一 tick 装。用户蓝图：companion (0,0,3) 朝上、对齐第一轴、不翻 → 左 = 西 → 炮座 (-1,0,3) ✓；炮座 +2 是弹室、8 节炮身沿炮座朝向 ✓；锚点 (-1,1,3) 有胶 ✓（`taov:*` 检查读随包文件）。
2. "炮实体化几秒消失"：`AIManagerBlockEntity` 出生时记 `initialMass`，每 40 tick 比 0.75 线，过线 → 杀船上玩家、6 s 后回收。用户蓝图炮塔 18 + 炮 8 = 63 块里 41%，组装后必过线。本场日志没有 `no mass`（那次没拿到日志）——按源码推出的机制，**运行待验**。
3. "一直蹦蹦跳跳 / 不会开"：同一时段日志 `Can't keep up … 22327ms / 16999ms / 20443ms behind`，战役每拍 300+ ms。车轮原来按墙钟判 0.5 s 过期 → 主线程一卡全船履带断开 → 车身掉到方块上、恢复时弹起。离线复现（18.9 t、每侧 7 格重型履带）：不卡 20/6.7/3.3 TPS 静止；3.3 TPS + 每 10 刻卡 1 s 上下 2.2 m、|vy| 6 m/s；卡 2 s 2.9 m。悬挂本身无关（18.9/30/51 t 嵌地 0.4 m、离地 1 m 都 1 s 内静止）。另：车在卡顿中开出采样条带 6 m 后 `WheelGround.closest` 窗口只剩外延点 → 掉。
4. 炮座伺服：初版靠读回炮管学符号，要先动才学到；TAOV 符号是确定的（`CannonControllerBlockEntity.tickRotation`，SH-3 `ShipGunAccess.lay` 同式），CBC `tick` 积分式对得上：方位 `cannonYaw −= 0.0375·v`，俯仰 `+= 0.0375·v·s`，s 与 TAOV 取反条件同一判据 → 两轴误差每 tick 缩 0.1875。

**改动**
- `GroundTaovTurret.bringUp`（新）：炮座 `taov$assemble` → 炮在 → 左手边 companion `assemble()`（反射，兼容 0.7.2 编译 jar / 0.7.21）→ 量 VS 质量 → 所有 ai_manager `initialMass` ← 现在质量；同一调用、中间没有 ai_manager tick；一行 `[GV-9] … hull mass A -> B kg …`。`GroundTankBuild` TAOV 第 3 步和 `/radar_gv3 adopt` 都走它。
- `GroundTurretProbe.dryRun`：CBC `collectCannonBlocks` 只读试组 + 炮座朝向 / 炮身轴向检查（CBC 不同轴静默不装），补进失败行。
- `GroundMountServo` 改为 TAOV 控制律（clamp(−100·wrap(误差)/20, ±100)，方位减船体偏航率，俯仰按初始朝向取反），读炮座自己的 `taov$getYaw/Pitch`；`GroundTurretMount` 到位后把读回炮膛方向和炮座角比一次写日志（约定不一致 = WARN）。
- 车轮（`WheelTuning.fresh/lagging`、`TrackBogie.newestRefresh`、`WheelVehicleSolver`）：过期按同船最新刷新比、整船停刷 60 s 才放手；主线程卡顿时悬挂照撑、Create 驱动松开滑行。`WheelGround.closest`：窗口在条带外时保留最后一个真采样点。

**测试（串行）**
- `test_track_sim` 新增 `lag_rest_*`/`lag_drive`/`lag_unplugged`：改前 `lag_rest` 2.2–2.9 m（复现），改后 0；`lag_drive` 在只改过期时仍掉（6 m 出条带）→ 修 `WheelGround` 后 0。全量 8841 门挂 40，与干净基线（同机同脚本 8830 门挂 40）逐条相同（TR-5/TR-6 既有），新增门全过。
- 车轮其余：`test_car_tire_sim` 350、`test_vs_wheel_sim` 116、`test_deck_wheel_sim` 40、`test_track_crush` 154、`test_track_wheel_debris` 233、`test_track_assets` 616 全过。
- `test_ground_gunnery` 90/90、变异 15/15（新 `mount_servo_{south,west,north,east}` 按 CBC 积分；变异：俯仰不取反 / 取反判据错 / 速度反号 / 不 wrap；旧"永不学方向"变异随学习逻辑删除）。
- `test_ground_blueprint` 59/59、变异 20/20（新 `taov:*` 6 项 + 变异"TAOV 路径不调 bringUp""不重设质量""先量质量再装 companion""companion 认错边"）。
- 其余地面台（共用车轮求解器 / 建造源码）：`test_ground_ai` 189、`test_ground_chain` 134、`test_ground_tac` 208、`test_ground_campaign` 126（含变异）全过；`workspace.py check` PASS。
- 编译：Forge 类路径 + 按 0.7.21 签名写的 `ICannonAccess` 替身，改动的 10 个文件 0 错；`OrdinanceTelBlockEntity` 也 0 错（它实现了替身全部方法 = 与 0.7.2 编译 jar 的接口一致）；其余错误是本机缺 geckolib / TAOV jar 的既有错。**整包编译交 Grok**。

- 合入 integrate `8e3f6f20`（WP-1 P1–P4 车轮性能；冲突只在 `WheelGround` 窗口夹取，改到 P4 的 `closestInto`）后重跑：`test_track_sim` 9985 门挂 47，与 integrate 头同机同脚本（9974 门挂 47）逐条相同，新增 11 门全过；车轮 6 台、`test_track_assets` 618、gunnery 90 / 变异 15、blueprint 59 / 变异 20、ai 189、chain 134、tac 208、campaign 126、nav 60/60 全过；改动文件 + `VsWheelInducer` 编译 0 错；`workspace.py check` PASS。
- 文件范围（与 WP-1 共用，已在其合并之上改）：`vehicle/wheel/WheelTuning`、`TrackBogie`、`WheelVehicleSolver`、`WheelGround`；`ai/ground/body/GroundTaovTurret`（新）、`GroundTankBuild`、`GroundTurretProbe`；`ai/ground/gun/GroundMountServo`、`GroundTurretMount`、`GroundTankAdopt`。

**还没做 / 不保证**：`/cai spawn` 的船没有 GV-4（只有战役建 `GroundTacUnit`）→ 不会自己开车找人打，`adopt` 后只有火控；炮塔在服务端不转（TAOV 设计，只客户端按炮座 yaw 画）；`deleteHull` 拆炮座后 companion 来不及在同 tick 拆（船随即删除）。

**用户实机步骤（需要含本阶段的 jar）**
1. 战役线：`ground_ai` 开、站在坦克排附近 `/radar_ai ground spawn`；或单车 `/radar_gv3 spawn` 后 `/radar_gv3 target me`、`/radar_ai ground goto ~ ~ ~20`。
2. 手动线：`/cai spawn default T72 ~ ~2 ~`（注意大写 T72）→ `/radar_gv3 adopt` → `/radar_gv3 target me` → `/radar_gv3 fire`。
3. 看日志：`[GV-9] tank ship N: mount … assembled; companion assembled at …; hull mass A -> B kg, TAOV full-health mass reset on 1 ai_manager(s)`；`[GV-9] … mount laid at yaw … bore read back differs by …`；不应再出现 `.Mama, I just killed a ship(no mass)`；服务器卡顿时坦克不该再弹。

## 9 阶段 3 实机复测（用户 10-31 `6d843012`，build `d81e2c5a`）
- 通的：`/radar_gv3 spawn` 7 次都 `spawn … with mass: 18937.5` → `[GV-9] … mount assembled; companion assembled` → `build done`；`mount laid at yaw 0.0 pitch 0.0 (gun south); bore read back differs by yaw -0.0 pitch 0.0` = 炮座角与读回炮膛同一约定；船 13 按 `goto` 以 6 m/s 开出。
- 不通的：每次约 2 s 后 `.Mama, I just killed a ship(no mass)`、6 s 后 `NO_MASS` 回池。同一行写着 `hull mass 100000 -> 100000 kg`：`VsPhysics.mass` 在 VS 2.3 恒回默认 100000（`Ship` 没有 `getMass()`），满血质量被设成 100 t。不重设也会死（约 11 t < 0.75 × 18.9 t），重设方向没错，读法错了。
- 修复：`GroundTaovTurret.inertiaMass` = `ServerShip.getInertiaData().getMass()`（TAOV ai_manager / 我们的 mixin 同一读法，VS 同步更新）；读不到不重设；日志改为 `hull mass A -> B kg; TAOV full-health mass <旧> -> <新> kg on N ai_manager(s)`。
- 测试：`test_ground_blueprint` 60/60、变异 22/22（新 `taov:mass-read-like-taov`；变异"改回 VsPhysics.mass""任何质量都重设"被抓）。编译：改动文件 0 错。
- 复测看：那一行旧值应约 18938、新值约 11000（不是 100000）；之后不应出现 `no mass`。

### GPT 小版本部署（10-31）
用户要求包含edffb9e5的小版本：基于最新整合ba796131取该修复为07ba87c1，版本0.1.5.1，构建提交28072855af22。完整reobfJar含sealCores通过，版本/提交/dirty=false/CRC/三个封存核心/无Work.class、真实CBC Flak链接校验通过。海猴已覆盖，旧0.1.5在radaraddon-jar-backups/20261031-before-0151-28072855，专服未同步，实机待验。
本机test_ground_blueprint：59/60，22/22变异被抓到，脚本退出1；唯一失败nbt:reproducible（要求gzip压缩字节完全相同）。额外复核：原件/重生成均1083字节，gzip头一致，但压缩流不同；解压后的NBT逐字节相同，解析对象也相同。因此不改蓝图、不放宽测试、不声称整套全过，质量读取与拒绝非法质量检查已过。游戏仍须看[GV-9]前后质量与NO_MASS是否消失。

## 10 实机 10-31 第二轮（`0f2ce92c`，build `28072855`）
- **质量修复已验**：`hull mass 18938 -> 14081 kg; TAOV full-health mass 18938 -> 14081 kg`（组装后 74.4%，不重设必判死）；17 号坦克从 18:51 活到 19:04 用户移除核心，没有 `no mass`。`too old` 两行是战役轰炸机 / 战斗机，与坦克无关；`IllegalStateException` 是客户端 AsyncParticles。
- **"没开火：below depression limit"**（`坦克 17 瞄准你` 之后两次）：GV-3 俯角下限是真 T-72 的 −6°，TAOV 结构炮塔炮高一层，站在车边的人要 −12° 左右。改为按车体挡不挡炮管算每个方位的下限、最低到 CBC 炮座自己的 30°（`cannon_mount` `vertical_direction=down` `big_cannon.json`）：正前 −24°…后角 −13°。炮塔外壳是 companion 装配体，不挡 CBC 炮也不挡弹（炮口 5.5 m 外），低于 −7.25° 只是画面上炮管插进炮塔前沿；出膛点 + 首 tick 8 m 仍 0 次落在车体里。`ground_blueprint.py gen` 重生成 `t72.nbt` / `GroundGunSpec.T72_DEPRESSION`（下限 −30）；炮座到位日志多打 CBC 实际俯仰范围（整合包数据小于表时 WARN）。gunnery 92/92、变异 16/16（新 `close_low_25` 前方 25 m 低 4 m 必须开火、`below_60` 低于 30° 拒射；变异"下限改回 −6"被抓）。提交 `3983d63e`。
- **"不会从较缓、障碍最少的坡上去目标点"**：`/radar_ai ground goto` 原来是 GV-1 调试指令——`GroundDriveIntent.toPoint` 直线开向目标，根本不经过 GV-2 寻路（只有战役坦克接了寻路）。新 `GroundNavGoto`：前进的 goto 走 GV-2（`GroundNavPilot`，与战役同一规划器：坡度 / 台阶 / 水 / 障碍代价、堵了重规划），每拍顺序照抄 `GroundTacNav.drive`（feed → 脱困续进度 → tick → 限速 → 换路清驾驶员 → post）；自有地图 / 预约 / 1 ms 预算，战役接管的车让给战役；负速度仍直线倒车；`stop` 同时取消寻路；`status` 多一行路线。日志 `[GV-9] goto ship N: 规划中 / 沿路线开 / 到达 / 找不到路`。
- 真履带闭环（`test_ground_chain`）新增 `cliff_terrace` / `ledge` / `stairs`（直线方向是 3 格悬崖 / 1.5 格台阶 / 4 格台阶，旁边有坡道）：寻路开全部到达、终点误差 ≤ 6 cm、0 撞硬格 0 翻车、路程 / 最短参考 0.99–1.003；对照"不寻路直线开"（旧 goto）三个都停在离终点约 134 m 处到不了。接线按源码查 + 3 个变异（goto 退回直线 / 不交给驾驶员 / stop 不取消寻路）全抓到。链路台 170/170。
