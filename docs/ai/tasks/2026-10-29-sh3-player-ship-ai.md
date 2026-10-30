# SH-3 玩家放上 `ship_ai_core` 就能当 AI 舰：主人/敌我、命令界面、真实 CBC 火炮（含 TAOV 结构炮塔、ordinance_tel）、虚空导弹

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付（编译：纯核心与桩世界 javac 通过，整树无语法错误；离线测试通过；游戏内运行待验）
- 来源：用户 10-29 "我刚刚试了一下这个 AI 舰船块完全没有集成到任何功能"（SH-1/SH-2 只接管战役刷出的舰船）；拍板：① 任何 VS 船放一个核心就由舰船 AI 驾驶，战役接管照旧；② 火炮用船上真实 CBC 炮（含 TAOV 结构炮塔、我们的 `ordinance_tel` 多级转台），导弹用虚空弹
- 执行：Claude Fable 5.1 / 最高（本会话）；允许替代：无
- 准入：能读本仓库与 `origin/research/taov-controlcraft-ai-20261025`；JDK 17+、python3
- 审查：主会话（Claude Opus 5.5 / 高）；专责验收：无
- 基线：`origin/integrate-20261014@996b2d94`｜分支：`feat/sh3-player-ship-ai`（只推这个分支；不合线、不开 PR、不部署）
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)（多级转台只经一级 BE 驱动、服务端唯一伺服权威）、[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（不改 TAOV 自身选敌、驾驶只走带 owner 的桥）
- 不许碰：战役舰船现有接管语义（`CampaignAiPilots.ship`）、TAOV 自己的 AI 船、Registry ID / 已有 NBT / SavedData、主通道协议（本卡新包走 `radaraddon:ext`）、CBC/TAOV 自有炮弹坐标

## 1 目标与玩家可见结果
- 在自己的 VS 船上放一个 `radaraddon:ship_ai_core`（箭头朝船头），日志出现 `Ship AI takes player ship <id> for <uuid>`，船立刻开始绕放置点 400 m 巡逻；右键核心打开界面（雷达工作站风格）可改：命令（巡逻 / 跟随我 / 前往坐标 / 停泊）、交战规则（自由开火 / 只还击 / 禁止开火）、巡逻半径、目标点、巡逻中心、启停、"打无 IFF"开关；界面显示 AI 状态、航向航速、模式、目标、火炮 总/装填/瞄准（本局发数）、导弹、本船 IFF、是否正被攻击。
- 船上的 CBC 炮座、TAOV 结构炮塔（炮座 + `cannon_companion` 轴承外壳）、`ordinance_tel` 转台会自己转向目标并在膛内有弹时开火；空膛不打、不凭空装弹；射线上有友军不打。
- 只有主人或 OP 能改设置；没放核心的船、TAOV 自己的 AI 船、战役舰船行为不变。

## 2 已证事实（文件:行号）
- SH-1/SH-2 只接管战役 SHIP：`ShipDriver.adopt` 只由 `CampaignAiPilots.ship` 调用（`campaign/CampaignAiPilots.java:87-98`）；核心 BE 无数据不 tick（旧 `ShipCoreBlockEntity`）。用户 10-29 log（build `920b099e2e37`）整段无 `Ship AI takes` 行，即玩家放核心无任何反应。
- **TAOV 结构炮塔怎么组成**（研究分支反编译 TAOV 0.7.21，详见本卡末尾附录）：TAOV 没用 ControlCraft 舵机/关节或 Create 轴承做瞄准；炮塔 = CBC `CannonMountBlockEntity`（炮座）+ 其 `PitchOrientedContraptionEntity`；TAOV 用 `@Pseudo @Mixin(CannonMountBlockEntity) implements ICannonAccess` 把炮座鸭子化（`taov/mixin/MixinCannonMountBlockEntity.java:40-105`）；`cannon_companion` 是 Create `BearingContraption` 外壳，只在客户端 `setAngle(-taov$getYaw())` 跟随炮座偏航（`CannonCompanionBlockEntity.java:81,175`），**不参与瞄准**。
- **TAOV 自己怎么驱动/开火**：火控方块（`ai_big_cannon_controller` 等 4 个 `CannonControllerBlockEntity` 子类）按相对坐标 `sub_links` 链接若干炮座，每服务端 tick `tickRotation()`：`speed = clamp(-rotationSpeed·wrap(target-current)/smoothAngle, ±rotationSpeed)`（默认 100/20，单位度），yaw 减母船角速度，pitch 按炮座初始朝向翻号，写入 CBC `taov$getYawInterface()/taov$getPitchInterface().setSpeed(float)`（`CannonControllerBlockEntity.java:199-236`）；开火 = `taov$fire(15,true)` 再 `taov$fire(0,true)` 的红石脉冲（`:89-92` → CBC `onRedstoneUpdate`）；角度约定 `yaw=atan2(-x,z)`、`pitch=asin(y)`（船局部，度；`PlayerCannonControllerBlockEntity.java:200-214`）。AI 火控的弹道用配置 `charge×40` 初速、**不读膛内实际装药**，并用库存样本弹 `taov$reloadCannon` 无限装填（`AIBigCannonControllerBlockEntity.java:283-309,532-542`）。
- 本仓库已有同样的驱动复刻：`cannon/ScopeTaovBridgeInner.java:70-95`、`mixin/taov/MixinCannonControllerTelDrive.java:49-111`；我们的 `ordnance/OrdinanceTelBlockEntity.java:31` 直接 `implements ICannonAccess`（接口为 null，角度直设，自带伺服）。
- 膛内装药读取：`firecontrol/MunitionProbe.probeFromPoce`（`MunitionProbe.java:104-140,345-432`）返回 `MunitionLoadout(charge 格/tick, gravity, cd, quadratic, label "CBC药<power>×<pieces> <shell> …", fromCbc, mountPos, muzzleHint=炮口世界坐标)`；空膛 label "空膛"。
- 单位：`FireControlSolver.solveCbc(gun, gunVel 格/tick, target, targetVel m/s, charge 格/tick, g, drag, quadratic, maxTicks)`，提前量 = targetVel×tof 秒（10-29 修过的 ShipWeapons 提前量 bug，`ShipWeapons.java:623-625`）。
- 原版 `ClientboundContainerSetDataPacket` 的值是 16 位；主通道 251 个包已近 256 上限（`network/ExtNetwork.java:12`）。

## 3 设计（定死）
- 纯规则 `ai/ship/`：`ShipOrder`（PATROL/FOLLOW/GOTO/HOLD）、`ShipRoe`（FREE/RETURN_FIRE/HOLD_FIRE）、`ShipIffFacts`+`ShipIffVerdict`+`ShipIffRule`（敌我矩阵，顺序：自己/主人/同主人姐妹核心/豁免者→FRIEND；双方 IFF 码相同→FRIEND；TAOV 友军→FRIEND；向我开火者→HOSTILE；战役单位→HOSTILE；非友 TAOV AI→HOSTILE；双方码不同→HOSTILE；一方无码→仅"打无 IFF"开时 HOSTILE，否则 NEUTRAL）、`ShipGunMath`（四元数转船局部、TAOV 角度约定、就位判据、单位换算）。`ShipPicture` 加 `order/patrolRadius/goal/mayFire`；`ShipPlanner`：HOLD 停船、GOTO 走航线到点后停、FOLLOW 守槽位（火炮自行交战）、`mayFire=false` 时不开火也不对目标机动；`ShipMode` 加 GOTO/HOLD。
- 游戏侧：`ShipTargetPolicy`（接口）→ `ShipCampaignPolicy`（战役原规则）/ `ShipOwnerPolicy`（主人规则，经 `ShipIff` 取世界事实：IffRegistry、CampaignPlayerShip、ShipCores.ownerOf、CampaignRuntime.unit、AiInfoName+TaovAllyIff、ShipAttackLog）；`ShipAttackLog`（出膛打 `ShipAiFrom`=生成所在船；每 10 tick 扫船盒 48 m 内逼近的他船弹 → 记攻击者 30 s）；`ShipGunAccess`（一门炮：CBC 炮座 / 结构炮塔 / tel；装药探测、炮口、按 TAOV 律写 setSpeed 或 tel 直设角、就位、脉冲开火）；`ShipGunCollector`+`ShipGuns`（每 100 tick 用 `ExistingBlockEntities.forEachBox` 扫船坞盒内已加载 `ICannonAccess` BE，每 tick 对目标各炮解算→船局部角→伺服，装填好+就位+装填间隔到+射线无友军才开火；无目标/禁火则停驱动）。
- `ShipPilot`：加 `policy/owner/guns`；主人船每 tick 读核心设置（命令、ROE、半径、中心首次设为当前位置、目标点、打无 IFF），扫描目标用 policy（被攻击时优先攻击者）；`fire()` 先真实火炮，战役船无炮才用虚空主炮；虚空导弹照旧（主人船弹药缓慢回复：反舰 120 s/发，防空 20 s/发）。
- `ShipDriver`：每 20 tick `ShipCores.owned(level)` → `adoptOwned`（拒绝：无主人、停用、战役单位、TAOV AI 船、无舵机）；核心停用/拆除 → `coreGone` 交还（可再接管）；`fleets()` 增加同主人 FOLLOW 分组：主人在某艘受控船上则它当旗舰，否则以主人的船/主人本人为外部领队（`escorts()` 每 tick 刷新位置/航向/航速），槽位走 `ShipFleet.slot`；`ownedStatus` 给界面。
- 核心方块：`ShipCoreBlock.setPlacedBy` 记主人；右键 `NetworkHooks.openScreen`；`ShipCoreBlockEntity` 只加可选 NBT：`ShipAiOwner`(UUID)、`ShipAiOrder`、`ShipAiRoe`、`ShipAiRadius`、`ShipAiCX/CZ`、`ShipAiGoalX/Z`、`ShipAiUnset`、`ShipAiOn`；旧核心（战役蓝图）读档照旧。
- 界面：`menu/ShipCoreMenu`+`ShipCoreData`（32 个 short 槽，坐标拆高/低半）+`ShipCoreMenuProvider`+`ShipCoreMenuData`；`client/screen/ShipCoreScreen`（`RadarWorkstationUi`/`RadarGuiTheme`）；改设置走 `network/ShipCoreCommandPacket`（**ext 通道协议 6→7**，C2S；服务端只认主人/OP、12 格内、已加载核心）；`RadarAddonMod.SHIP_AI_CORE_MENU`（新菜单 id `ship_ai_core`）；`ClientSetup` 注册 Screen；语言键 `gui.radaraddon.ship_ai_core.*`。
- 明确不做：CBC 自动装填（由 CBC/TAOV 自己的机构完成）；TAOV 火控方块的链接/运行状态（我们直接驱动炮座，同 tick 内本层在 BE tick 之后写，后写的赢）；鱼雷；玩家船的虚空主炮；修改 TAOV 自身选敌。

## 4 验收（不许删改；要改先在卡上申请）
1. `python tools/ai/test_ship_ai_player.py` 全过：桩世界里真实 `ShipDriver/ShipPilot/ShipSense/ShipIff/ShipGuns/ShipCores/ShipCoreData/ShipCoreCommandPacket`：有主核心的船被接管；无核心的船舵机从未写入、炮从未驱动/开火；战役船、TAOV AI 船、无主核心不接管；三类炮位（炮座、炮座+companion、一级 tel）都识别、瞄准并开火，空膛炮与嵌套 tel 不开火，同炮两发 ≥ 装填时间；炮的指令角与真实 `FireControlSolver` 用正确单位（船速格/tick、目标速度 m/s）的解一致（差 <0.6°），错单位的解可区分；友军在射线上停火、移开后恢复；HOLD_FIRE 不开火不驱动不机动，RETURN_FIRE 被打后才还击且优先攻击者；逼近的他船弹被记为攻击；无 IFF 船默认不打、开关后打；HOLD 推力 0、GOTO 走航线、FOLLOW 守主人船后槽位；界面数据 16 位拆分还原、只有主人/OP 可改；命令包权限、半径夹限、无主认领一次；NBT 可选键往返；停用交还、启用再接管；敌我矩阵 13 例；纯闭环：HOLD 60 s 内停、GOTO 到点后 HOLD（距 <80 m）、半径 1000 m 巡逻不超 1300 m、跟随移动领队槽位误差中位 ≤100 m；≥6 个变异各杀死 ≥1 项。
2. `python tools/ai/test_ship_ai.py`、`test_ship_nav.py` 回归全过（战役舰船行为不变：同一闭环数据）。
3. 编译：改动文件 javac + Forge 类路径零错误；本机无 Forge/CBC/TAOV jar 时：纯核心单独编译通过，游戏侧对桩世界编译通过，整树 javac 只有缺外部库的解析错误、无语法错误，并与基线比对。
4. 协议：ext 通道 6→7；主通道不加包；无 Registry ID/旧 NBT/SavedData 改动（新菜单 id、新可选 NBT 键）。`python tools/ai/workspace.py check` PASS。
5. 游戏内（用户实测，交整合卡）：
   - a 创造拿"舰船 AI 核心"放到自己的 VS 船上（箭头朝船头）：日志 `Ship AI takes player ship … for …`，船开始巡逻；拆掉核心后日志 `lets player ship … go`，船停下（舵机释放），玩家手动驾驶恢复。
   - b 右键核心：界面显示"AI 驾驶中"、航向航速、模式；改"停泊"船停，改"前往坐标"填 X/Z 点 → 船开过去到点后停；"跟随我"：主人开自己的船，AI 船在后方 260 m 侧 220 m 槽位跟随。
   - c 火炮：船上放 CBC 炮座 + 大炮（装好药和弹）、或 TAOV 结构炮塔（炮座 + cannon_companion）、或 `ordinance_tel` 带 CBC 炮座；给另一艘船设不同 IFF 码（搜索雷达"IFF 绑定"）或放一艘战役敌舰：炮塔转向目标，装好弹后开火，`/radar_ai ship show <id>` 看"火炮 N 门（装填 x，已瞄准 y，本局 z 发）"；拿掉弹药→不开火（"空膛"）；装弹后恢复。
   - d 交战规则：禁止开火→炮塔不动；只还击→对方开炮后才还击；自由开火→见敌即打；未设 IFF 的玩家船默认不被打，开"打无 IFF"后被打；同 IFF 码的船在射线上时停火（"射线上有友军"）。
   - e 不受影响：没核心的船手动驾驶/手动开炮照旧；TAOV 自己的 AI 船（xgetl 等）照旧；战役舰船真实化后仍由战役接管（日志 `Ship AI takes campaign ship`），界面显示"战役舰船（战役接管）"。
   - f 另一玩家右键核心：按钮灰、改不了；OP 可改；无主核心（战役蓝图里放的）界面有"认领"。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见第 6 段
- [x] 编译通过：`javac` 纯核心 16+nav 文件零错误；`test_ship_ai_player.py` 桩世界编译通过；整树 `javac -proc:none @files`（无 Forge 类路径）只报 `package … does not exist / cannot find symbol`，与基线同类（本机无 Forge/VS/CBC/TAOV jar）
- [x] 相关测试全跑：见第 6 段
- [x] 回归测试在旧代码上失败：`test_ship_ai_player.py` 在基线上无 `ShipOrder` 等类，编译即失败；变异检查 10 个全部被杀
- [x] 无吞异常；新增静态状态（`ShipAttackLog.LAST`、`ShipCores.SPOTS`、`ShipDriver.PILOTS`）在停服清理，核心停用/拆除交还
- [x] 协议 / 存档键 / 注册 ID：ext 6→7；新可选 NBT 键 `ShipAi*`；新菜单 id `radaraddon:ship_ai_core`；旧 ID 未改
- [x] 与整合线冲突文件：基于 `integrate-20261014@996b2d94` 写，无冲突
- [x] 没有违反 TK-005（只驱动一级 tel 的 `taov$setYaw/Pitch`，嵌套级不单独列）、TK-006（不改 TAOV 选敌；战役接管经原桥）

## 6 结果（执行者填）
- 新增：`ai/ship/{ShipOrder,ShipRoe,ShipIffFacts,ShipIffVerdict,ShipIffRule,ShipGunMath,ShipTargetPolicy,ShipCampaignPolicy,ShipOwnerPolicy,ShipIff,ShipAttackLog,ShipIncomingFilter,ShipGunAccess,ShipGunCollector,ShipGuns}`、`menu/{ShipCoreMenu,ShipCoreData,ShipCoreMenuProvider,ShipCoreMenuData}`、`network/{ShipCoreCommandPacket,ShipCoreCommandWork}`、`client/screen/ShipCoreScreen`、`tools/ai/test_ship_ai_player.py`。
- 修改：`ai/ship/{ShipMode,ShipPicture,ShipPlanner,ShipSense,ShipPilot,ShipDriver,ShipCommands}`、`ai/ship/core/{ShipCoreBlock,ShipCoreBlockEntity,ShipCores,ShipCoreSpot}`、`network/ExtNetwork`（协议 7）、`RadarAddonMod`（菜单）、`client/screen/ClientSetup`、`lang/{zh_cn,en_us}`、`tools/ai/test_ship_ai.py`（纯核心文件表）。
- 测试：`test_ship_ai_player.py` 60 过 0 败（含 10 个变异全部被杀：M1→D1,J2；M2→B2,C1,C5,D1,F1,J3；M3→C5,C7,D1；M4→D1；M5→C3；M6→A3；M7→K5；M8→C5,C6；M9→I1；M10→C8）；`test_ship_ai.py` 155 过 0 败（战役行为不变）；`test_ship_nav.py` 27 过 1 败（唯一失败是本机缺 matplotlib 画 PNG，与代码无关）。
- 测试中抓到并修掉的 bug：`ShipGunAccess.probe` 用 `Long.MIN_VALUE` 当"未探测"哨兵，`now - MIN_VALUE` 溢出为负导致永不探测装药、所有炮"无弹道解"；改为 -1 哨兵。
- 运行待验：第 4 段 5a–f 全部（本机无游戏）。

## 7 风险与未知
- 10-29 用户实测①：自己的（TAOV 蓝图造的）船显示"未接管：TAOV AI 船"。根因：按 AI_INFO 名字非空拒收；已改为只拒 TAOV 池中且非玩家雇佣的船（`ShipDriver.taovOwned`），测试 A4b。若该船还带 `naval_navigator`+`ai_helm`，TAOV 脑未静音会与核心争舵，待验。
- 10-29 用户实测②"没有浮力管制"：核心不管浮力（SH-2 设计），`VsHelmInducer` 驱动时关闭 VS 流体阻力但不碰浮力；具体现象待用户说明（下沉/上浮/潜艇深度？）后另开卡。
- CBC 炮座 `setSpeed` 的量纲与实际转速由 CBC 决定（未反编译 CBC）；本层照抄 TAOV 的律（100/20），若实机转得过快/过慢可调 `ShipGunAccess.ROT_SPEED/SMOOTH`。就位容差 3°，CBC 自己的 pitch 限位会让解算超限的炮永远"转向中"而不开火（符合"打不到不打"）。
- `taov$fire` 脉冲在空膛时 CBC 是否会空放药：本层先读膛（`MunitionProbe`）空膛不发脉冲；若探测标签格式变化（`CBC药…×n shell`），`loaded()` 会把带 `×0` 或 `?` 弹种判为未装填。
- 玩家船若同时放了 TAOV 火控方块链接同一炮座，两者都写 setSpeed，本层在 LevelTick END 后写、赢一拍；建议别同时用。
- "被攻击"只认带 `radaraddon_host_ship`/`ShipAiFrom` 的弹（出膛时在船上生成的弹都会打上 `ShipAiFrom`）；岸上玩家手持武器的弹若不在船上生成则记不到攻击者（只还击时不会对其还击）。
- FOLLOW 时主人在非受控船上：领队航向取船速方向（<1.5 m/s 时用主人视线），停船时槽位会随视线摆动。
- 虚空导弹回复节奏（120 s/20 s）是默认值，未与用户确认。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

## 附录：TAOV 结构炮塔研究结论（反编译 TAOV 0.7.21，研究分支 `research/taov-controlcraft-ai-20261025`）
- 方块：`taov_core:ai_big_cannon_controller`（`AIBigCannonControllerBlockEntity`）、`experimental_big_cannon_controller`、`player_cannon_controller`、`auto_player_cannon_controller`，基类 `CannonControllerBlockEntity extends TaovLinkController<ICannonAccess>`；链接存 `sub_links{offsets:[BlockPos…]}`（按火控朝向旋转后的相对偏移，`ILinkController.java:28-87`）；`cannon_companion`（`CannonCompanionBlockEntity`）= 轴承外壳，跟随左邻 `ICannonAccess` 的组装状态与 yaw。
- 在 AI 船上枚举炮塔：`AIBlockNetwork.get(ship).forEachObject(CannonControllerBlockEntity.class, …)`（只对 `persistent` 登记的 AI 船）；玩家船没有登记表，只能扫区块 BE（`ShipSummarizer.java:112-126` 同法）——本卡用 `ExistingBlockEntities.forEachBox` 直接找 `ICannonAccess`。
- 旧 AI 火控：每 80 tick 搜目标（`AITarget`）、每 2 tick `flatSecant` 割线解算（船局部系，自身速度/角速度补偿，初速 `40×charge`），容差 yaw<5°/pitch<3°，火线有友军不打，`scheduleReload` 用库存样本弹 `TaovCannonUtils.bigCannonInsert`→CBC `CannonMountPoint.loadProjectile/loadCartridge` 不扣减。
- 实验海军火控：订单驱动（`NavalBatteryOrder`/`NavalTargetTrack`），`TwoStageStandardBallisticAimSolver`，muzzleSpeed 160、drag 0.01、g 0.05。
- 可调用面：`ICannonAccess.taov$setYaw/Pitch/getYaw/getPitch/fire/isAssembled/getContraption/getYawInterface/getPitchInterface/getReloadTime/canAutoControl`；`CannonControllerBlockEntity.setTargetYaw/Pitch/triggerFire/all()`。
