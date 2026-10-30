# GV-9 AI 坦克改走 TAOV 链路：结构炮塔蓝图 → ai_schematic 存档 → TAOV 生成 → GV AI 驾驶与火控

> 给执行者：第 4 段验收不许删改。

- 状态：阶段 1 已交付待审（蓝图重排 + 游戏内摆放指令），阶段 2 等用户存的 .nbt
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
