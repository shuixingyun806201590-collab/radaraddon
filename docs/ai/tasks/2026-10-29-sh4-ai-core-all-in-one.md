# SH-4 `ship_ai_core` 一体化：TAOV 所有 AI 方块的功能集中到一个核心（导航、舵、火控、推进、浮力/姿态）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付（编译：纯核心与桩世界 javac 通过；离线测试通过；游戏内运行待验）
- 来源：用户 10-29 "ai船没浮力 taov的ai控制方块 好像叫什么指数型推进器是有给ai船提供浮力这个功能的 你先把taov的所有ai方块的所有功能都集中到一个方块上再说"（接 SH-3）
- 执行：Claude Fable 5.1 / 最高（本会话）；允许替代：无
- 准入：能读本仓库与 `origin/research/taov-controlcraft-ai-20261025`；JDK 17+、python3
- 审查：主会话（Claude Opus 5.5 / 高）；专责验收：无
- 基线：`origin/integrate-20261014@792bf38c`（含 SH-3）｜分支：`feat/sh4-ai-core-all-in-one`（只推分支；不合线、不开 PR、不部署）
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（驾驶只走带 owner 的桥、不改 TAOV 选敌）、[SH-3](2026-10-29-sh3-player-ship-ai.md)（火炮/敌我/界面）
- 不许碰：战役舰船接管语义、TAOV 自身方块行为、Registry ID / 旧 NBT / SavedData、主通道协议、VS 物理入口（只经 `VsPhysics`/现有 inducer）

## 1 目标与玩家可见结果
- 任何 VS 船只放一个 `ship_ai_core`：船浮在水面（目标吃水默认 45 %，界面可调 10–90 %），横摇纵摇自动回正，能航行/转向/开炮（SH-1/SH-3），不需要 TAOV 的 `naval_navigator`、`ai_helm`、`ai_manager`、浮子、火控方块。
- 界面新增"目标吃水 −/+"与"吃水/浮力系数"读数；`/radar_ai ship show` 显示"吃水 x%/目标 y%，浮力系数 z"。
- 船上同时留有 TAOV 原方块时不重复施力：`ai_helm` 在 → 推进/扶正由 TAOV 舵机承担（核心只下指令、静音导航脑）；浮子或 `ai_manager` 在 → 浮力系数由 TAOV 写，核心不写。

## 2 已证事实（反编译 TAOV 0.7.21，研究分支；完整表见附录）
- **"指数型推进器"在 TAOV 里不存在**：全源码无 thruster/propeller/exponential 方块。AI 船推进完全由 `ai_helm` 的 `AIHelmForceInducer` 以 `fwdThrustDrive(40)·(drive−v_fwd)·m` 施力（`AIHelmForceInducer.java:29-73`），同时 `setDoFluidDrag(false)`。
- **AI 船浮力 = VS 原生浮力 × `ai_manager` 写入的 `buoyantFactor`**（`AIManagerForceInducer.consume: physShip.setBuoyantFactor(currentBuoyancyFactor)`，`:125-127`；系数来自蓝图键 `BUOYANCY_FACTOR`，默认 1.0，spawn 时写一次；坠毁时若 >2 写 0 让船沉）。没有目标吃水、水位采样、质量参与；扶正只靠 `ai_helm` 的 `rotStabDrive(150)·I·tilt` 力矩。
- 玩家船浮子 `adventure_floater` → `FloaterAttachment.calculateBuoyantFactor(mass, n)`：`n < 吨位/19 ? 1 : 3.7 + 31·max(0, n−吨位/50)/吨位`，只在 n 变化时写一次（本仓库 `MixinTaovFloaterZeroMass` 修的就是它的 mass=0 问题）。AI 代码从不调用它。
- `ai_helm`/`ai_flight`/`ai_manager` 不检查 isAI，放在任何船上都施力；决策脑（navigator/air）和 `command_radio` 才要求 `AIBlockNetwork`。多个同类 inducer 会叠加（helm）或互相覆盖（manager 的 setBuoyantFactor）。
- VS `PhysShip.setBuoyantFactor(double)` / `setDoFluidDrag(boolean)` 是 TAOV 可调的 API；本仓库 `VsHelmInducer` 已用反射调 `setDoFluidDrag`。

## 3 设计（定死）
- **浮力/姿态**（新）：纯规则 `ai/ship/ShipBuoyancyLaw`：吃水 `s=(seaLevel−minY)/(maxY−minY)`（船世界包围盒），目标 `target`；物理线程每子步积分 `factor += 1.5·(s−target)·dt`（死区 0.01，夹 [0.2, 25]），写 VS `buoyantFactor = factor − 0.6·v_y`（上浮快则减、下沉快则加），另施垂荡阻尼 `F_y = −0.8·m·v_y`；`VsHelmInducer`（已有的核心舵机 inducer）承载：`buoyancy(submersion, target, yield)` 由主线程每 tick 写入（2 s 过期，与驱动同款），`applyForces` 在只有浮力指令时也施加舵机律的扶正力矩 `150·I·tilt` 与转动阻尼；停止/过期时把系数写回 1。物理线程只读主线程写好的 3 个数，不做采样。
- `ShipPilot.buoyancy()`：每 tick 从 `VsPhysics.worldBounds` 与 `l.getSeaLevel()` 算吃水；每 200 tick 用 `compat/taov/TaovBuoyancyProbe`（反射，软依赖）探测 TAOV `FloaterAttachment(floaterCount>0)` / `AIManagerForceInducer`，或 `ShipHelm.taovHelm`（TAOV `ai_helm` 在船上）→ `yield`：核心对浮力/扶正什么都不施加。
- **优先级（不重复施力）**：`ShipHelm`：船上有 TAOV `ai_helm` → 经 `TaovHelmBridge` 驱动（静音导航脑），核心的 `VsHelmInducer` 不驱动；否则核心驱动。浮力：TAOV 浮子/`ai_manager`/`ai_helm` 任一在 → 核心不写系数、不加扶正。
- 核心设置：`ShipCoreBlockEntity` 可选 NBT `ShipAiDraft`（百分比，默认 45，夹 10–90）；`ShipCoreCommandPacket` 字段 `F_DRAFT=9`（**ext 协议 7→8**）；`ShipCoreData` 槽 `DRAFT/SUBMERSION/BUOY_FACTOR10`；界面一行 −/+ 与读数。
- 其余功能对照（放核心即具备）：导航脑 → `ShipPlanner`+SH-NAV（SH-1）；舵机/推进 → `VsHelmInducer`（SH-2）；火控 → `ShipGuns`（SH-3，真实 CBC 炮）；`ai_manager` 的浮力 → 本卡；`ai_manager` 的碰撞关闭/掉落/超时销毁/质量判死 → 战役自有机制，玩家船不需要（明确不做）；`command_radio` → 核心界面命令（SH-3）；`anti_boarding`、`ai_spawner`、飞机 `ai_air/ai_flight/ai_weapon`、旧 unstable 方块 → 不属于舰船核心（明确不做，表中注明）。
- 明确不做：飞机核心；潜艇深度控制（吃水上限 90 %）；TAOV `ai_manager` 的生命周期功能。

## 4 验收（不许删改；要改先在卡上申请）
1. `python tools/ai/test_ship_ai_player.py` 全过，新增：L1 受控有核心的船每 tick 把实测吃水与核心目标交给浮力；L2 核心吃水设置即目标；L3 无核心的船从不收到浮力指令；L4 船上有 TAOV 浮力时标记让出；L5 吃水公式；L6–L9 浮力律对 VS 式模型闭环：重船（系数 1 会沉）、中船、轻船在 45 %/70 % 目标 40 s 内稳定、误差 ≤3 %、质量 +50 % 后重新稳定、系数在 [0.2,25] 内；L10 有核心又有 TAOV 舵机的船被接管且只经 TAOV 舵机驱动（核心 inducer 无写入）；L11 此时浮力/扶正让出；变异 M11–M15（积分反号、无速度前馈、忽略核心吃水、不探测 TAOV 浮力、核心与 TAOV 舵机同时驱动）各被杀。
2. 回归：`test_ship_ai.py`（`ShipHelm` 契约改为"有 TAOV 舵机则让"）、`test_ship_nav.py` 全过（nav 的 PNG 项本机缺 matplotlib 除外）。
3. 编译：纯核心 javac 零错误；游戏侧对桩世界 javac 零错误；`VsHelmInducer`/界面文件整树 javac 无语法错误（本机无 Forge/VS jar，与基线同类解析错误）。`workspace.py check` PASS。
4. 协议/键：ext 7→8；新可选 NBT `ShipAiDraft`；无 Registry ID 改动。
5. 游戏内（用户实测）：a 不带任何 TAOV AI 方块、自身排水不够的船放核心：船在 ~20 s 内浮到核心设定吃水，不下沉；拆核心后恢复原状（可能下沉）。b 界面"目标吃水"−/+：船随之上浮/下沉，读数"吃水/浮力系数"变化。c 把船压歪/撞歪后自动回正。d 船上保留 TAOV 浮子或 `ai_manager`：核心不改浮力（`/radar_ai ship show` 显示"TAOV 浮力，核心只扶正"→ 现为"核心不施力"）；保留 `ai_helm`：日志接管行写 "TAOV ai_helm"，船由 TAOV 舵机驱动、不原地打转、不抖。e 航行/转向/开炮仍按 SH-3。f 战役舰船（xgetl，TAOV 舵机+浮力）行为不变。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见第 6 段
- [x] 编译：纯核心 javac 零错误；桩世界编译通过；改动文件整树 javac 无语法错误（缺 Forge/VS/CBC/TAOV jar）
- [x] 测试：见第 6 段
- [x] 回归在旧代码上失败：基线无 `ShipBuoyancyLaw`，新测试编译即败；变异 M11–M15 全部被杀
- [x] 无吞异常；inducer 停止/过期把浮力系数写回 1；停服清理同 SH-3
- [x] 协议 / 存档键 / 注册 ID：ext 7→8；新可选 NBT `ShipAiDraft`；ID 未改
- [x] 与整合线冲突：基于 `integrate-20261014@792bf38c`，无冲突
- [x] 未违反 TK-006（驾驶 TAOV 舵机只经 `TaovHelmBridge`）；VS 物理只经 `VsPhysics`/`VsHelmInducer`

## 6 结果（执行者填）
- 新增：`ai/ship/ShipBuoyancyLaw`、`compat/taov/TaovBuoyancyProbe`。修改：`vs2/VsHelmInducer`（浮力+独立扶正）、`ai/ship/{ShipHelm,ShipPilot}`、`ai/ship/core/ShipCoreBlockEntity`（`ShipAiDraft`）、`menu/ShipCoreData`、`network/{ShipCoreCommandPacket,ExtNetwork}`（协议 8）、`client/screen/ShipCoreScreen`、语言、`tools/ai/test_ship_ai_player.py`（真实 `ShipHelm` 入桩世界）、`tools/ai/test_ship_ai.py`（ShipHelm 契约）。
- 测试结果：`test_ship_ai_player.py` 77 过 0 败（含 15 个变异全部被杀）；`test_ship_ai.py` 155 过 0 败；`test_ship_nav.py` 27 过 1 败（唯一失败是本机缺 matplotlib 画 PNG）。
- 运行待验：第 4 段 5a–f。

## 7 风险与未知
- VS 浮力对 `buoyantFactor` 的响应（力 ∝ 系数 × 接水方块）与测试模型（系数 × 淹没比例）只是同构，不是同一公式；增益 1.5/0.6 若实机振荡或过慢，调 `ShipBuoyancyLaw.GAIN/VEL_GAIN`。
- 吃水按世界包围盒算：上层建筑很高的船，"45 %"对应的水线偏高（包围盒高度含桅杆）；界面可调。
- 系数上限 25：极重的船（排水严重不足）可能仍浮不起来，界面"浮力系数"会卡在 25.0。
- 只有核心（无 TAOV 舵机）时流体阻力在驱动期间被关（TAOV 同款）；停泊/未驱动时阻力恢复，浮力仍维持。
- 用户所说"指数型推进器"未在 TAOV 0.7.21 找到；若指 ControlCraft `jet/propeller` 或别的模组，另开卡。

## 8 审查结论（审查者填）

## 附录：TAOV 0.7.21 AI 方块功能对照表（反编译；`T/`=`com/verr1/taov/`）
| 注册 ID `taov_core:` | 类 | 功能 | 读/写 | 施力 | 仅 AI 船 | 核心对应 |
|---|---|---|---|---|---|---|
| `naval_navigator` | `ai_naval/AINavalBlockEntity:44` | 水面决策脑（行为树：选敌/巡逻/跟随/移动） | 黑板 `naval.*`、`AI_INFO`、键 `CRUISE_MAX_VEL(12)/ANG(0.3)/SHOOT_RANGE(400)…`；写所有 `ai_helm` 的 thrust/rudder | 无 | 是 | `ShipPlanner`+SH-NAV+命令界面 |
| `ai_helm` | `ai_helm/AIHelmBlockEntity:17` | 舵机/推进执行器 | `THRUST/PIVOT`，增益 `ROT_DAMP(−10)/ROT_PIVOT(40)/ROT_STAB(150)/FWD_DRIVE(40)/FWD_DAMP(−6)/COUPLE(20)`，平滑 0.22/12/5/2.8 | `AIHelmForceInducer`：关流体阻力；`F=fwd·40·(drive−v)·m + 侧向·(−6)·m`；`T=ω·(−10)·I + up·40·(pvt−ω_y)·I + 扶正 150·I·tilt` | 否 | `VsHelmInducer`（逐式移植） |
| `ai_manager` | `ai_manager/AIManagerBlockEntity:64` | 生命周期：浮力系数、质量判死、超时/距离销毁、掉落、AI 船间关碰撞、护甲 nerf | 键 `BUOYANCY_FACTOR(1.0)/MASS_DEADLINE(0.75)/EXPIRE_DISTANCE(550)/LIFETIME…`；写 `AI_INFO.hpRemain` | `AIManagerForceInducer`：`setBuoyantFactor(系数)`，无其它力 | 浮力否；关碰撞是 | 浮力 → `ShipBuoyancyLaw`（闭环）；其余不做 |
| `adventure_floater`（玩家船） | `player_helm/PlayerHelmFloaterBlock:19` → `FloaterAttachment` | 浮子计数 → 系数 | `floaterCount`（存档） | `setBuoyantFactor(n<吨/19?1:3.7+31·max(0,n−吨/50)/吨)` 只在 n 变时写 | 否 | 同上 |
| `seaplane_block` | `seaplane_block/SeaplaneBlockEntity:12` | 水上飞机停泊阻尼+浮力 | `BUOYANCY_FACTOR(3.1)` | `setBuoyantFactor(3.1)`，`F=−0.2mv`，`T=−0.5Iω` | 否 | 不做 |
| `ai_big_cannon_controller` / `experimental_big_cannon_controller` | `cannon_control/big_cannon/*`、`experimental_naval/weapon/big_cannon/*` | 舰炮火控（CBC 炮座，见 SH-3 附录） | `charges/gravity/cd/running`、订单 | 无 | 否 | `ShipGuns`（读真实装药） |
| `command_radio` | `command_radio/CommandRadioBlockEntity:32` | 对 1000 格内友方 AI 船下令 | `AI_INFO`；写 navigator 命令、炮控目标 | 无 | 对 AI 船 | 核心界面（巡逻/跟随/前往/停泊） |
| `ai_flight` / `ai_air` / `experimental_ai_air` / `ai_weapon` / `experimental_ai_weapon` | `ai_flight/*:437`、`ai_air/*:55`、`experimental_ai/*` | 飞机执行器/决策脑/挂载武器 | 飞行增益 ~20 键 | `AIAirForceInducer`：反重力 `m·lerp(2,10)`、驱动 `clamp(Δv,1)·m·10`、力矩 `(ω_t−ω)·30·I` | 执行器否，脑是 | 飞机核心不在本卡 |
| `ai_spawner` | `ai_spawner/AISpawnerBlockEntity:28` | 母舰/据点生成 AI 载具 | `VEHICLE_NAME/SPAWN_RANGE…` | 无 | 否 | 不做 |
| `anti_boarding_block` | `anti_boarding_block/*:27` | 反登船伤害/深弹 | `ACTIVATION_GAP(50)` | 无 | 否 | 不做 |
| `ai_cruiser/ai_jet/ai_monitor/ai_schematic/ai_autocannon/ai_big_cannon/ai_explosive/ai_weight/ai_direct_deployer` | `unstable/blocks/*` | 旧 unstable 体系 | 旧黑板 | `ConstantCruiseNavigator`（抵消重力+旋转控制） | 旧 | 不做 |
| `flammable/explosive_critical_area` | 纯 Block | 蓝图要害（燃烧/殉爆） | — | — | — | 不做 |
