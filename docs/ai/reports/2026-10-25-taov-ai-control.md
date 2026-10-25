> 来源：Opus 10-25 只读分析（为 [PL-006](../plans/PL-006-ai-layered-upgrade-20261025.md) 准备），行号以 `c1bb5e1c` 为准；之后 [AI-LR1](../tasks/2026-10-25-ai-legacy-restore.md) 只动了 FighterAirPilot/枪/仇恨相关行。TAOV jar 不在云端容器，TAOV 内部一律是推断，第 4 节待在 D:/5 反编译核实。

# TAOV AI / 飞机 AI 与控制学解析（按 radaraddon 源码可证）

- 基线：`/home/user/wt-arm`（HEAD c1bb5e1c）。路径缩写：`R/` = `src/main/java/com/yourname/radaraddon/`。
- 标记：【源码可证】= 我方代码/Mixin 签名直接证明；【推断】= 由方法名、注释、任务卡日志归纳，未见 TAOV 源码。容器内无 TAOV jar，TAOV 内部算法一律不是定论。
- 版本：编译对照 `The Adventure of Valkyrien-Skies ... 0.7.2-all.jar`（build.gradle:335），本机运行 0.7.21（JAR-AI-BLUEPRINTS.md），mods.toml 只要求 `[0.4,)`。反编译请对**运行用 jar**。
- 「控制学」在本仓库另有一层含义：build.gradle:340 注释"控制学（ControlCraft）"，即 `com.verr1.controlcraft`，与 TAOV 同作者 verr1，是 TAOV 的底座（`AIManagerBlockEntity` 继承 `OnShipBlockEntity`，见 MixinAIManagerCombatMass.java:63；施力走 `PhysShipWrapper`）。下文第 3 节讲控制理论，第 1.7 节讲 ControlCraft。

---

## 1. TAOV AI 的组成

### 1.1 骨架：每艘 VS 船挂一个 AI 方块网络 + 黑板
- 【源码可证】船上 AI 由 VS attachment `com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork` 承载：`AIBlockNetwork.get(ServerShip)`、`forEachObject(Class, Consumer)` 按方块实体类型遍历（TaovAirFlightBridge.java:17,216-217；DsTaovTuneApply.java:18,497-498）。也有 `getOrCreate`（CampaignBodies.java:355,409）。
- 【源码可证】网络带黑板 `getAttachedData()` → `unstable.ai.core.Blackboard`，键为 `Address(String, Class)`，`get/set(Address, Object)`（TaovAiBridge.java:78-79,106-108，tagArenaSide 用 `new Address("radaraddon:arena_side", String.class)` 写自定义键，TaovAiBridge.java:455-470）。
- 【源码可证】身份块 `TaovAISpawningUtils.AI_INFO` → `foundation.data.battles.AIVehicleBlackboard`，字段：`name/namespace/type/profession/strength/team/allies/hired/isFriendly/isInBattle/hasBelonging/dropLoots/maxTime/targetingType/generateDistance`，`getDefault()`（CampaignBodies.java:356-359,383；TaovAllyIff.java:259-269；TaovAiBridge.java:487-491；AiInfoName.java:14-23）。
- 【源码可证】池化复用船号：同一 ship id 会换蓝图，按 id 持久的名字会过期，必须读实时 AI_INFO（AiInfoName.java:5-9 注释 + 10-25 日志证据）。

### 1.2 方块分工（类名均出自我方反射/ Mixin 目标）
| 方块 | 类 | 已知 API | 作用 |
|---|---|---|---|
| ai_manager | `blocks.ai_manager.AIManagerBlockEntity` | `getShipOrGroundID, aiNetwork(), tickAI, hasPlayersAround, evaluateDiscardCondition, discardOnCondition, scheduleDiscardEvaluation, mass(), massDeadline(), initialMass, scheduleCrash, selfExplode, sendDestructionMessage(AIDestroyType), clearItems()→Runnable, setExpireDistance, setLifetime, 字段 noPlayerCounts` | 生存/回收【源码可证】(MixinAIManager*.java、AiFarKeep.java:229-238) |
| ai_air | `blocks.ai_air.AIAirBlockEntity`（新版 `experimental_ai.AiAirBlockEntity`） | `setShouldAITick(boolean)` + 24 个攻击参数 setter | 原生空战/投弹行为树【源码可证 API；行为为推断】 |
| ai_flight | `blocks.ai_flight.AIFlightBlockEntity` | `overrideTargetDirection(Vector3dc), setSpeed, setIdealSpeed, setManual, yawManual/pitchManual/rollManual(double)` + 14 个飞控 setter；方块 `facing` = 机头 | 飞控（方向+速度→力/力矩）【源码可证 API】 |
| ai_air_weapon | `blocks.ai_air_weapon.AIWeaponBlockEntity`(+`AIWeaponEnum`)；`experimental_ai.weapon.block.ExperimentalAIWeaponBlockEntity`(+`ExperimentalAirWeaponType.fromDefinitionId`) | `setCurrentWeapon/setWeaponType/setDefinitionId, setLifeTime, setMuzzleVelocity, setSpread, setMaxRemains, setFireCooldown, setReloadCooldown, setAddShipVelocity, setAddShipAngularVelocity, setNoGravity, setTossOffset` | 机载武器（FLAK/AP 机炮、鱼雷、HE 火箭）（DsTaovTuneApply.java:22-25,334-373；DsTuneSheet.java:131-161） |
| gun | `blocks.gun.single.GunBlockEntity` + `gun.ammo.GunAmmoBlockEntity` | `shouldFire(), trackedAmmoOffset(), tossPosition(), tossVelocity()`；弹箱 `poll()`→CBC `AbstractAutocannonProjectile` | 单管炮+链接弹箱（DsTaovGuns.java:66-75,94-157） |
| 舰炮 | `cannon_control.big_cannon.AIBigCannonControllerBlockEntity`（及 experimental 版） | `getTargetablePlayers/Ships, validateTarget, searchForTarget, scheduleAim(TickCallback), scheduleFire(TickCallback), getAITarget(), 字段 randh/randy` | AI 主炮瞄/射（MixinAIBigCannonTargeting.java:52-122；MixinTaovAiCannonWeather.java:38-69） |
| 索敌 | `blocks.ai_air.TaovAirTargeter`、`blocks.ai_naval.TaovNavalTargeter` | `getTargetableShips/Players`；海军另有 `scheduleSearch(TickCallback)`、字段 `delegate`(宿主 BE, `getShipOn`)、`selected`(`setAsShip/setAsPlayer/clear`) | 目标列表/选择（MixinTaovAirTargeter.java:51-91,105-123；MixinTaovNavalTargeter.java:68-171） |
| 基类 | `blocks.TaovAIBase.tickServer` | — | 所有 AI 方块的服务器 tick 入口（MixinTaovAiBaseBvr.java:15,23-30） |

### 1.3 刷出 / 蓝图 / 池
- 【源码可证】蓝图表：`unstable.data.schematic.AIServerSchematics.loadSchematics(MinecraftServer)` 读完后我们注入 jar 内蓝图（MixinAIServerSchematics.java:16,24-44）；键 `SchematicKey(namespace,name)`，`AIServer.SCHEMATICS_MANAGER.getLoaded/getAvailableNames`（TaovAiBridge.java:76-94）。
- 【源码可证】池：`unstable.management.AIPool`（`AIServer.MANAGER`）：`joinPool(key, level)`（预装配空壳，`taov-blank`）、`spawn(key,pos,rot)`/`spawn(id,key,pos,rot,v,w)`→`AISpawnResult{status,id}`、`discard(id)` 回池、`listAvailableAI()`、`dimensionOf(id)`、`getShipOf/getLevelOf(id)`、`unMarkAI(id)`，私有 `persistent`(Map)/`availableAI`(Set)（TaovAiBridge.java:96-121,208-243,256-272,534-611）。
- 【源码可证】高层刷出：`TaovAISpawningUtils.spawnVehicleFromUnit(AIVehicleUnit, Vec3, ServerLevel, AIVehicleBlackboard)`（CampaignBodies.java:384）；模板来自 `AIVehicleUnitList`（`COMMON_AIRCRAFT/RAIDS/...`，CampaignBodies.java:493-500），含 `namespace/name/vehicleType/profession/strengthReference`（CampaignBodies.java:357）。
- 【源码可证】自然刷新：`workers.ShipGenerator.onServerTick` 读静态 `generationGap/playersPerAI`（MixinTaovAiSpawnBoost.java:24-50）；`battleGeneration` 用 `filterVehicleFromBattleType(BattleType, List)`，我们在战区 `strength>=700` 时 45% 改抽 `AIRCRAFT`（MixinTaovHighScoreAir.java:23-24,26-54）。安全区 `isInSafeSpot(level,pos,TaovSafeSpotStorage,ignore)`（MixinTaovAiSafeSpot.java:18-41）。
- 【推断｜日志】池中船体停在地下（CampaignBodies.java:82 注释），回池不删 VS 船，下一次刷出原 id 复用（AiInfoName 注释、TaovAiBridge.java:531-533 purge 注释"战损船体回池后下一局会原船传送"）。

### 1.4 回收 / 毁伤（ai_manager）
- 【源码可证】三种销毁类型 `AIDestroyType`：日志可见 `OUT_OF_RANGE / NO_MASS / TIME_OUT`（MixinAIManagerDestroyNote.java:13-14,26-38）。
- 【源码可证】距离回收：`hasPlayersAround` + `noPlayerCounts` 计数 + `expireDistance`（默认 550，MixinAIManagerFarKeep.java:14）；我们对战役/空战机强制 `hasPlayersAround=true`、清零计数、`setExpireDistance(8000)`、`setLifetime(-1)`（MixinAIManagerArenaKeep.java:30-45；AiFarKeep.java:30,229-238）。
- 【推断，强】质量判毁：`mass() < massDeadline × initialMass` 即 NO_MASS → `scheduleCrash`（血条跨度 `initial − massDeadline·initial`，MixinAIManagerCombatMass.java:181；`belowDeadline(id, vsMass, initialMass, massDeadline)` 签名 L132-133）。飞机另走 `AiPlaneBase.tickHealth`（VS 质量比，MixinOnShipCombatMass.java:14 注释）。
- 【源码可证】`clearItems` 在 125 tick 后执行、`discard` 120 tick 后才掉块的时序问题由我们兜底（MixinAIManagerClearItems.java:9-14；MixinAIPoolDiscardNoDrops.java:18-28,63-119）。战斗结算钩子 `TaovBattleUtils.updateDestruction(bb, type, level, shipId, pos)`（MixinTaovBattleDestruction.java:34-53）。

### 1.5 索敌与敌我识别
- 【源码可证】三类 AI（空中索敌、海军索敌、舰炮）都通过 `getTargetableShips/Players` 拿候选列表，我们在 HEAD 整体替换为战役/竞技场名单，RETURN 再按 IFF 过滤（MixinTaovAirTargeter.java:51-91；MixinTaovNavalTargeter.java:68-165；MixinAIBigCannonTargeting.java:52-96）。
- 【源码可证】海军索敌是**节拍器**驱动：`scheduleSearch(VariableTicker.TickCallback)`，回调 `setCooldownTicks`；选中后把同网络每门 `AIBigCannonControllerBlockEntity.getAITarget()` 同步 `setAsShip/Player`（MixinTaovNavalTargeter.java:100-145,226-279；我方重选 40 tick、空 10 tick，L64-66）。舰炮自己还有 `searchForTarget/validateTarget/scheduleAim/scheduleFire` 节拍（MixinAIBigCannonTargeting.java:98-122）。
- 【源码可证·重要】`TaovAirTargeter.getTargetablePlayers` 在非战役时 **HEAD 无条件返回空表**（MixinTaovAirTargeter.java:67-71），所以原生空中 AI 经此目标器永远拿不到"人"。ACE 卡 10-25 "TAOV 原生 AI 会打玩家"的判断与此冲突，需反编译确认空中 AI 是否另有打人路径（见 §4）。
- 【源码可证】TAOV 敌我规则字段：`team`(字符串)、`allies`(List)、`hired`/`isFriendly`（雇佣/友好）；队伍注册表 `foundation.data.TaovTeamShipsStorage.get(level).get(shipId).teamId`（TaovAllyIff.java:142-217,244-264）。战役给每架机独立 team `campaign_<阵营>_<id>`、`isFriendly=false`、`targetingType=AITargetingTypes.NORMAL`（CampaignBodies.java:358），并每 20 tick 回写防 TAOV 改写（L335,355）。
- 【推断｜卡片】"TAOV 不打同队 AI"（ACE 卡；AcePilot.java:142-143 注释），故 FV-80 打 noxes2 需我方飞。

### 1.6 武器
- 【源码可证】机载武器种类与参数见 1.2；我方 kind 0–3 映射 TAOV 枚举 `FLAK_AUTOCANNON/AP_AUTOCANNON/TORPEDO/HE_ROCKET`，4–11 是本模组武器（不写 TAOV）（DsTuneSheet.java:127-161）。
- 【源码可证】TAOV 单管炮物理：炮口 `tossPosition()`、炮口速度 `tossVelocity()`（**格/拍**：射程按 `|v|×80` 拍寿命估算，DsTaovGuns.java:115-116），弹从链接弹箱 `poll()`；`shouldFire()` 为真表示 TAOV 自己在打（L97）；载机速度按 m/s÷20 叠加（L140-142）。
- 【源码可证】舰炮散布字段 `randh/randy`，每次 `scheduleFire` 后重算，我们按昼夜天气乘倍率（MixinTaovAiCannonWeather.java:49-69）。
- 【推断】ai_air 行为树决定何时打/投；`ai_air_weapon` 的触发锥与距离未知。战役轰炸机"飞行由战役控制、TAOV 只瞄炮"（CampaignBodies.java:109-111）意味着武器瞄准不依赖 ai_air tick，但 tickTakeover 会 mute ai_air，运行待验。

### 1.7 飞控链与 ControlCraft 底座
- 【源码可证】物理线程飞控：`foundation.vs.attachments.AIAirForceInducer` 静态方法 `aiAirControlLinear(IPhysObject, LogicalAir)` 与 `aiAirCrash(IPhysObject, LogicalAir)`；其中调用 `wm(Vector3dc vel, Vector3dc omega, Quaterniondc s2w, IAirParamsContext)` 返回 double，参数上下文有 `maxPitchOmega()/maxYawOmega()`（MixinAIAirHoverYaw.java:23,39-65,68-83）。
- 【源码可证】我方注释："`wm()` 按前向速度把偏航上限打成 0，直升机零速就不能原地转"（MixinAIAirHoverYaw.java:20）→ wm 是**随速度调度的角速度上限**。
- 【推断】`IPhysObject`(getMass/getVelocity/getTransform/getId) 是 TAOV 自己的物理包装；是否经 ControlCraft `PhysShipWrapper.applyInvariantForce/Torque` 施力未知。若经过，则受我方削峰影响（§3.6）。
- 【推断｜日志】TAOV 日志 "AI Air Force Inducer applying excessive force"（ACE 卡 10-25：1e9–1e10 N，质量 53 t）证明飞控是**力/力矩闭环**，不是运动学摆位。
- ControlCraft 部分：TAOV 战船舵 `PlayerHelmForceInducer.playerHelmControl` 用 `up × target_up`（叉乘得力矩轴）与 `angle(up, target_up)`（误差大小）构成轴角误差（MixinPlayerHelmGyroTarget.java:32-77）【源码可证：用了 cross 与 angle】→ 推断 AI 飞控同样用"轴角误差→力矩"结构【推断】。

---

## 2. TAOV 飞机 AI 的控制回路

### 2.1 TAOV 每拍大概在算什么【推断，依据 setter 名与注释】
```
ai_air(行为树, 服务器 tick, 可 mute) ──目标方向 d*、理想速度──▶ ai_flight(参数+模式)
                                                                │
VS 物理线程: AIAirForceInducer.aiAirControlLinear(obj, LogicalAir)
  e  = 轴角误差(机头 n, d*)            ← 机头 = ai_flight 方块 facing（TaovAirFlightBridge.java:82-111）
  ω* = clamp(总增益·[偏航增益,俯仰增益]·e, ±maxYaw/PitchOmega, wm(v,ω,姿态))   ← wm: 速度调度上限
  横滚 = 激进横滚(转弯压坡) + 平衡横滚(回平)；最大扭转 maxTwistOmega
  τ  = f(ω* − ω)                         ← signature 带当前 ω，像速率回路（PD 的 D 项来源）
  F  = 速度增益·(idealSpeed − v_fwd) 限幅 maxDeltaVelocity，+ 前进阻 basicFwdDrag
       + w2vExtraDrag（推断：把速度矢量拉向机头 = "升力"，所以机头跟着速度走）
```
- 依据【源码可证】：ai_flight 14 个 setter 顺序与中文标签 `总增益/偏航增益/俯仰增益/激进横滚/平衡横滚/角度容差/最大扭转/最大偏航/最大俯仰/速度/速度增量/速度增益/角阻(w2vExtraDrag)/前进阻`（DsTaovTuneApply.java:246-263；DsTuneSheet.java:249-252）；三档推荐值（DsTuneSheet.java:445-451）。
- 旁证【推断｜注释+轨迹】：外加推力被 TAOV 抵消（AcePilot.java:316-318 "A force lost to TAOV's own controller"）→ 有速度/姿态反馈；"TAOV 飞控压制任何超过航迹的抬头"（AcePilot.java:36）→ 机头被拉向速度矢量；新刷出机静止→机头下压俯冲 243 m→0（AcePilot.java:66-67,295-296；ACE 卡）→ 低速时 wm 上限≈0 + 重力 + 机头追速度。
- ai_air 攻击树参数（DsTaovTuneApply.java:265-290；DsTuneSheet.java:255-259）：`理想速度/俯冲/离开距离/离开高度/平飞(俯冲)接近速率/平飞(俯冲)高度/最终高度/攻击安全高/逃逸安全高/激进·保守攻击起点/规避最小·最大转/变向概率/启发距离/接近软化/最小·最大RW/转向角(pvtDegree)/追击安全距·离开距·离开高`。【推断】原生战术 = 接近(平飞或俯冲)→攻击→脱离爬升→再进入，规避为随机角速度蛇形；没有能量、没有导弹防御。

### 2.2 可调旋钮与单位
| 量 | 写入点 | 单位 |
|---|---|---|
| 速度 `setSpeed/setIdealSpeed`（flight）、`setSpeed`（air） | TaovAirFlightBridge.java:167-170；DsTaovTuneApply.java:223-230 | **格/秒 = m/s**【源码可证：AcmUnits.java:9-11,31-34；AcmEnergy.java:6；DsTaovGuns.java:140-142 证明 VS 速度为 m/s】 |
| ACM 契约速度 | AcmCommand/AcmSelf/AcmContact | **格/拍**，执行器处 ×20（FighterAirPilot.java:4838；AcmUnits.java:32-34） |
| `setMaxYawOmega/setMaxPitchOmega` | DsTaovTuneApply.java:108-133,140-151 | **TAOV 内部单位未知**。我方约定 `CFG_YAW_RATE`（名义"度/拍"）÷5，下限 0.1；`CFG_PITCH_RATE ≤0.01 → 0.05` |
| `yawManual(x)` | TaovAirFlightBridge.java:182-204 | 未知；我方传 ±1 饱和量（FighterAirPilot.java:2675；CampaignHeliSteer.java:101-102） |
| 默认值 | 空战程序 `CFG_SPEED 52 / YAW 12 / PITCH 6`（DsGraphProgram.java:419-421）→ omega 2.4/1.2；王牌 `90/18/10`（AcePilot.java:64）→ 3.6/2.0；新建 CFG_PITCH_RATE 节点默认 0（DsTuneSheet.java:512-513）→ 俯仰 omega 0.05（极弱）【源码可证】 |
- 【推断】若 omega 为 rad/s，名义 5 度/拍(=100°/s) 实得 1.0 rad/s(≈57°/s)；"÷5"只是比例约定，绝对值别当真。ACM 只写**比值**（AcmTurnLimit.java:49-59，`ratio=能量转弯率/机体峰值`），所以限幅比例正确，但能量账的绝对转弯半径（AcmEnergy.turnRadius）不可信，需实测（§5-5）。

### 2.3 我们怎么接管（TaovAirFlightBridge）【源码可证】
- `tickTakeover(level, ship, dx,dy,dz, speed)`（L49-63）：活世界检查 → `AIBlockNetwork.get` → **mute**：对 ai_air 与 experimental AiAir 调 `setShouldAITick(false)`（L113-116）→ 对每个 ai_flight：`setManual(false)`、`setIdealSpeed(spd)`、`overrideTargetDirection(单位向量)`、`setSpeed(spd)`（L149-180）。每拍重写，无内部状态。
- `tickHoverYaw(level, ship, yawOmega)`（L66-80）：mute 后 `setManual(true)`、速度 0、`yawManual(yaw)`、俯仰/横滚 0（L182-204）→ ai_flight 有**两种模式**：自动=姿态/方向指令；manual=速率指令。
- `release`（L119-133）：只把 ai_air `setShouldAITick(true)`；**不清 override、不改 manual**。override 是否锁存、多久失效，未知（§4）。
- 直升机零速原地转：Mixin 把 `wm()` 换成 `hypot(maxPitchOmega, maxYawOmega)`（MixinAIAirHoverYaw.java:48-65），触发条件 `HeliAirHover.anyLive()` 是**全局**的（HeliAirHover.java:23-31）：任一 AI 直升机 400 ms 内脉冲过，**所有** AI 飞机的速度包线都被取消；按船判断的 `allows(ship)`（L33-48）未被使用【源码可证】。

### 2.4 谁握杆：入口与优先级【源码可证】
A. 入口（同一船可能多处调 tickTakeover）
1. `MixinTaovAiBaseBvr`：`TaovAIBase.tickServer` HEAD → `BvrAirGhost.tickFromAiBase`（只对 ai_air 类，L85-89）→ 无本模组脑方块且有本模组装备（挂架/雷达/旋翼）才建 `FighterAirPilot`（BvrAirGhost.java:65-83）。脑方块 `FighterAirBrainBlockEntity/BvrAirBrainBlockEntity` 自带同一 pilot；`DsAirPilotClaim.tryOnce` 保证每船每 game tick 只跑一次（DsAirPilotClaim.java:15-21）。HEAD 注入 = 我们在 TAOV 本拍 ai_air 逻辑之前写。
2. `CampaignBodies.update`：无 ghost 的战役机由战役驾驶，`holdsPilot`→`CampaignSteer`/`CampaignHeliSteer`→tickTakeover，放手时 `release`（CampaignBodies.java:344-347,151-174）。
3. `AcePilot.onLevelTick`（LevelTick END）：FV-80 机动期间 `setStatic`+`teleportKinematic` 运动学摆位（完全绕过 TAOV），间隙 `dogfight` 走 tickTakeover（AcePilot.java:117-149,209-224,399-455）。
4. `CampaignShell`（静态壳，传送飞行）、`CampaignWreck`（坠落螺旋，CampaignWreck.java:47）、`BomberRaidOps.steer`（32 m/s，BomberRaidOps.java:49,156）。

B. `FighterAirPilot.tick` 内的顺序（FighterAirPilot.java:316-581）
1. L318 `CampaignBodies.holdsPilot` 为真 → 让给战役（坠落/直升机/非攻击任务）。
2. L320 `DsStagingGate`、L321-324 `DsRtbRefresh.holding` → 返回。
3. L339-354 编队空袭成员 → `BomberRaidOps.steer` 后返回。
4. L356 `tickJoint`（联合任务；ACM 开且合格时跳过，L3573）。
5. L357 `tickComposed`（V2 `DsBrainRuntime` → `steerComposed`，L3880-3953，俯仰角限 `maxPitchDeg`，速度 m/s）。
6. L360 `tickAcm`（`/radar_acm on` 且合格：非直升机、非 AGM/轰炸图，L4897-4915）：每 40 拍重写机体调参（L4826-4828），`AcmPilot` 每拍写能量限制后的 omega（AcmPilot.java:198-220），执行 `tickTakeover(..., toTaovSpeed(cmd.speed))`（L4838）。
7. 旧逻辑：`refreshGraph`→轰炸图 `flyBomberGraph`（L377-380）→ 相位机/机动选择（L383-488）→ `applyGraphMotion` 生成图指令（L489-491）→ `drive()` **唯一一次执行器写入**：有图指令写图指令，否则 `FighterManeuver.aim(move)`（L1647-1679）。
- 结论：单船单拍在 FighterAirPilot 内只有一个写者；跨系统（战役/王牌/空袭）靠"先判断对方是否持杆再 return"协调，没有统一仲裁对象。

---

## 3. 控制学要点（对应本仓库代码）

### 3.1 对象模型：速率受限的一阶航向系统
- 可把 TAOV 飞机近似为：`ψ̇ = clamp(K·(ψ*−ψ), ±ω_max(v))`，速度 `v̇ = clamp(k_v·(v*−v), ±Δv_max)`【推断】。小误差时一阶（时间常数 1/K），大误差时恒速转（饱和）。
- 我们在上面又套了一层**胡萝卜限速**：`step = copySign(min(yawStep, |diff|), diff)`，指令方向 = 当前机头 + step（FighterAirPilot.java:1780,1959,2401,2999；BOMBER_YAW_STEP=5，L149）。含义：TAOV 永远只看到 ≤yawStep 的误差 → 实际转速 ≈ min(K·yawStep, ω_max)。yawStep 实际是"增益调度"，不是转速；若 TAOV 的 `angleTolerance`（默认 40）是死区且大于 yawStep，胡萝卜会失效——需反编译确认（§4）。
- 直升机原地转：`yawOmega = sign(diff)·min(1, |diff|/18°)`，即 P 控制 + 18° 饱和（FighterAirPilot.java:2675；CampaignHeliSteer.java:101-102）；无 D 项，靠 TAOV 内环阻尼。

### 3.2 高度回路：P + 饱和 + 分段门
- 旧战斗机：`dy = (wantY − y)·0.045`，方向向量 (ax,dy,az) 归一化 → tanγ≈dy，`ḣ≈V·0.045·Δh` → 外环时间常数 τ=1/(48×0.045)≈**0.46 s**；|Δh|>14 m 即饱和到 0.62（≈32°），下降限 −0.32（FighterManeuver.java:145-150；AiAltitude.java:72-100）。外环比 TAOV 俯仰内环（maxPitchOmega 限速）还快，违反"外环带宽 ≪ 内环"规则 → 易海豚跳/抽搐。
- 战役：`climb = clamp(Δh/150, ±0.35)` → τ≈150/V≈3 s（CampaignSteer.java:58），10-23 改成"平飞为主"就是降外环增益。直升机 `clamp(Δh·0.04, −0.4, 0.5)`（CampaignHeliSteer.java:92）。
- `AiAltitude.pitch` 分段门（<floor+28 → ≥0.58；<perch → ≥0.28；perch 带内禁止下压；>perch+80 才许降）是**不连续、无滞回**的（AiAltitude.java:77-98），而 floor 每拍按机头方向 5×6 扇形前视重算（L17-18,23-54），航向一变 floor 就跳 → dy 跳变。

### 3.3 追踪几何（纯追/提前/滞后）
- 纯追：瞄目标当前位置（PURE，FighterManeuver.java:132-134）；对机动目标会被甩到后方（滞后），近距离转速需求→∞。
- 提前追：瞄拦截点。ACM 解 `|T+v_T t−O| = s t` 求最小正根，有单位一致的格/秒×秒（AcmGeometry.java:67-104）；王牌用 `fp + fv·min(1.5, d/300)` 秒（AcePilot.java:215）。
- 滞后追：瞄目标后方航迹点（AcmGeometry.java:111-113）。
- 【源码可证·疑似单位错位】旧 `FighterManeuver.aim` 的 LEAD/LAG：`ax = bx·horiz + v.x·20`、`− v.x·28`（L71-77），v 来自 `VsShipCache`=VS 原始速度 **m/s**（VsShipCache.java:37,58；AcmUnits.java:4 "VS ship velocity m/s"）。若作者按格/拍写，×20 应是 1 s；按 m/s 实为 **20 s 提前 / 28 s 滞后**（50 m/s 目标=1000/1400 格），中近距方向几乎完全由目标速度方向决定。LEAD 是旧逻辑默认机动（L167,592-816）。ACM 卡曾记"差 20 倍"同类问题（pl008 卡第 2 段）。属 OFF 路径"逐字不变"范围，只登记不改，需实测确认（`steerComposed` 传 `Vec3.ZERO` 不受影响，L3947）。

### 3.4 导弹比例导引
- `a = N·Vc·(ω×û)`，PN N=4、APN N=5 并加 (N/2)·a_t⊥；`closing<0.5` 直接滑翔不导引（ProportionalNav.java:13-16,55-73,60-62；TK-002"负闭合 PN"）。加速度→期望速度：`v_des = v_m + a·0.05·2.2`（L77），与 TAOV 一样是"给方向"接口。
- ACM 有 LOS 角速度 `losRateDeg`（AcmGeometry.java:52-62），可供飞机防御时判断"导弹 LOS 不转=在撞击航线"（未用于飞控）。

### 3.5 能量与转弯
- 转弯率曲线：角点速度前随 v 线性升，角点后 `r_max·v_c/v` 降；诱导掉速 `inducedK·ω²`；持续转弯 `sqrt(推力/inducedK)`；爬升 `v·dv=−g·dh`（AcmEnergy.java:3-17,66-69,94-143,187）。转弯半径 `R=V/ω`（L146-152）。
- 旧逻辑无能量：速度表固定 44–58（FighterManeuver.java:33-38）；TAOV 本身无能量（AcmEnergy.java:4）。ACM 是唯一把能量约束写回 TAOV 的层（AcmPilot.java:198-220）。
- 王牌加力只在目标位于机头 37° 内且 >250 格时开：全程加力 → V↑ → R↑ → 冲过头（AcePilot.java:57-62,309-314）。这就是"速度换转弯率"的实战规则。

### 3.6 为什么会过冲/振荡（"抽搐"）——逐条对应代码
1. **饱和 + 高增益 → 极限环**：TAOV 内环限速、我方外环（0.045 高度增益、胡萝卜）每拍重算 → 误差大时 bang-bang，误差小时过冲（3.1/3.2）。
2. **不连续指令**：AiAltitude 分段门与 floor 跳变（3.2）；机动选择阈值（GUN_RANGE 100、EXTEND_IN 300/OUT 500、TAIL_OUT 600，FighterAirPilot.java:103-108）部分有滞回、部分没有；CRANK/NOTCH 侧向 `sign` 翻转使目标方向瞬跳 40–90°（FighterManeuver.java:88-100）。
3. **持杆者来回切换**：战役 `holdsPilot` 依赖 `clock − trackSeen ≤ 80` 等条件（CampaignBodies.java:154），条件抖动时每拍在"战役 steer + mute"与"release 交还 TAOV"之间切换（L346-347）【推断】。王牌机动开始/结束在运动学与物理之间切换，出口姿态跳变（ACE 卡风险）。
4. **执行器被我方削掉**：`PhysShipWrapper` 力/力矩若超 `mass×5000 m/s²` 或 1e12 → 置零；高负载时按拍丢弃或缩放（MixinPhysShipWrapperForceScale.java:136-182；ShipQosManager.java:52-53,815-822）。日志 1e9–1e10 N/53 t ≈ 2e4–2e5 m/s²，**若** TAOV 飞控经此路径施力，就会"满推→清零→满推"跳变【推断】。
5. **全局悬停包线**：任一 AI 直升机活着，固定翼的低速偏航上限也被放开（2.3 末），低速大角速度→翻滚/甩尾【推断】。
6. **非控制原因**也表现为抽搐：池船复用 id 后程序/王牌身份错（AiInfoName）；RTB 删除重生循环（ACE 卡 10-25，`DsRtbRefresh`）；空池 blank 壳 100 kg 被全推力推走（JAR-AI-BLUEPRINTS.md 已知事项）。

### 3.7 撞地
- 物理要求：拉起所需前视距离 ≳ V·t_反应 + V/ω_pitch（拉起半径）。俯仰 omega 未知且可能被设成 0.05（2.2），此时无论前视多远都拉不起来。
- 现有对策：
  - 旧逻辑：wantY ≥ floor+PERCH(88)、前视 48–560 格扇形、未知地形按高障碍（AiAltitude.java:13-54；FighterManeuver.java:145）。
  - V2：地面目标瞄点 y ≥ floor+30，俯仰角限（FighterAirPilot.java:3887,3949-3951）。
  - 王牌：预测 `agl + v_y·3s < 35` 且下沉 → 直接设速度（水平≥60 m/s、+12 m/s、抬头 10°），因为施力会被 TAOV 抵消（AcePilot.java:66-72,316-330）；机动中下一拍离地 <12 格即拉出（L424-431）；新刷出静止机先水平弹射 60 m/s（L295-306）。
- 根因归纳【推断】：TAOV 低速包线（wm）+ 机头追速度 → 刚刷出/失速时机头必然下沉；我方高度外环只改"方向"，内环拉不动时不会升级为速度/推力手段。

---

## 4. 未知点：需在 Windows（D:/5，运行用 TAOV jar 0.7.21）反编译确认

按优先级；括号内为我方引用位置。
1. `com.verr1.taov.foundation.vs.attachments.AIAirForceInducer`
   - `aiAirControlLinear(IPhysObject, LogicalAir)`：误差定义（轴角？分偏航/俯仰？）、是否用当前 ω 做阻尼（PD）、各增益相乘方式、`angleTolerance` 是死区还是满舵角、横滚两项公式、推力/速度律、`w2vExtraDrag`/`basicFwdDrag` 含义、"excessive force" 阈值与处理（MixinAIAirHoverYaw.java:39-83）。
   - `wm(Vector3dc, Vector3dc, Quaterniondc, IAirParamsContext)`：速度→ω 上限公式（定出失速/包线）。
   - `aiAirCrash`：坠机逻辑。
   - 施力 API：是否经 `com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper`（决定 §3.6-4 是否成立）；物理线程调用频率。
2. `foundation.ai.context.air.IAirParamsContext`（全部方法）与 `foundation.vs.contexts.LogicalAir`（字段：目标方向、manual、速度从哪来）。
3. `blocks.ai_flight.AIFlightBlockEntity`：`overrideTargetDirection` 是否锁存/超时、何时被 ai_air 覆盖；`setSpeed` 与 `setIdealSpeed` 区别；`setManual` 与 `yawManual/pitchManual/rollManual` 单位（归一化还是 rad/s）；`maxYaw/PitchOmega` 单位与是否写 NBT；是否有 getter `getMaxYawOmega/maxYawOmega`（DsTaovTuneApply.java:157-172 依赖）；facing 怎么定义机头（TaovAirFlightBridge.java:82-111）。
4. `blocks.ai_air.AIAirBlockEntity` 与 `experimental_ai.AiAirBlockEntity`：`setShouldAITick(false)` 后跳过哪些逻辑（只停决策，还是也停武器/索敌）；行为树状态与 24 个参数的语义（接近/攻击/脱离/规避）；是否有打"人"的目标源（对照 MixinTaovAirTargeter.java:67-71）。
5. `blocks.ai_air.TaovAirTargeter` 与 `blocks.ai_naval.TaovNavalTargeter`：`delegate` 类型、目标排序、`scheduleSearch` 默认冷却；`blocks.TaovAIBase.tickServer` 调用顺序（决定我们 HEAD 写入与 TAOV 本拍的先后）。
6. 武器：`blocks.ai_air_weapon.AIWeaponBlockEntity`（开火条件锥角/距离/冷却，`AIWeaponEnum`），`experimental_ai.weapon.block.ExperimentalAIWeaponBlockEntity`，`blocks.gun.single.GunBlockEntity.shouldFire/tossVelocity` 单位。
7. `blocks.cannon_control.big_cannon.AIBigCannonControllerBlockEntity.scheduleAim/scheduleFire`：弹道解与 `randh/randy` 含义。
8. `blocks.ai_manager.AIManagerBlockEntity`：`evaluateDiscardCondition/discardOnCondition/scheduleDiscardEvaluation` 的 noPlayerCounts 阈值、默认 expireDistance、NO_MASS 判据、lifetime/TIME_OUT；以及 `AiPlaneBase.tickHealth`（MixinOnShipCombatMass.java:14）。
9. `unstable.management.AIPool`：`discard` 调用者（我们已记调用栈，CampaignBodies.java:60-67）、池船停放位置、`spawn` 是否重置黑板/调参（omega 被 ACM 限过后回池是否残留）。
10. `util.TaovAISpawningUtils.spawnVehicleFromUnit`、`workers.ShipGenerator.battleGeneration`（刷出时初速/姿态，解释"静止刷出→俯冲"）。
11. 对照：`foundation.vs.attachments.PlayerHelmForceInducer.playerHelmControl`（人驾舵的控制律，可能与 AI 同构）。

---

## 5. 后续分层升级建议（不改旧 AI 默认行为）

1. **统一持杆仲裁（先只记日志）**：在 `R/compat/taov/` 加顶层类（如 `TaovStickLease`），把 `tickTakeover/tickHoverYaw/release` 的调用方标上 owner（campaign/ace/fighter/raid/wreck）与优先级，同一船同一 tick 第二个写者只记一行冲突日志、照常执行。用它证实/否定 §3.6-3 的"来回切换"，再决定是否强制仲裁。
2. **单位安全的执行器入口**：给新层一个只收 m/s 的命令类型（方向单位向量 + `speedMps`），ACM 已在 `FighterAirPilot.tickAcm` 处换算（L4838）。旧 `FighterManeuver` LEAD/LAG 的 v×20/×28 只登记、加诊断（例如在 `drive()` 记一次 lead 距离），确认后由用户决定是否修 OFF 路径。
3. **执行器前置的"安全后滤波器"**（新层默认开、旧层默认关）：在 `tickTakeover` 之前对任意层的方向做连续、有滞回的地形/俯仰限制（复用 `AiAltitude.floorAhead`，把分段门改成平滑饱和，外环 τ ≥ 2–3 s，参考 CampaignSteer 1/150）；能量不足时才升级到王牌式速度设定（AcePilot.java:316-330）。接口挂在 `AcmSteer` 输出与 `TaovAirFlightBridge` 之间，不碰 `FighterManeuver`。
4. **直升机包线按船生效（加开关）**：`MixinAIAirHoverYaw` 在 `aiAirControlLinear` HEAD 已拿到 `IPhysObject obj`（L75-76），可存入 ThreadLocal，`wm` 重定向改问 `HeliAirHover.allows(id)`（现成未用，HeliAirHover.java:33-48）。默认保持现状（anyLive），配置开关打开后再对比固定翼表现。
5. **系统辨识台**：用 `/radar_bench` 或 AceTrace NDJSON 机制做阶跃测试（航向 30°/90°、俯仰 15°、速度 48→90，固定调参），每拍记机头、角速度、速度，拟合 K、τ、ω_max(v) 与 omega 的真实单位；结果填进 `AcmEnergy` 常数与 `AcmTurnLimit` 映射，替代"÷5"名义值。纯观测，不改行为。
6. **反编译结论回写**：§4 第 1、3 项确认后，若 override 锁存，`TaovAirFlightBridge.release` 需同时 `setManual(false)` 并清/交还方向；结论按项目规则写入 `工作经验/tech/` 新技术卡（TAOV 飞控律、单位、锁存），以后所有飞行 AI 任务卡先查这张卡。

---

## 6. 10-25 第二轮：Opus 亲自核实（不依赖 TAOV jar 的部分）

标记：【反编译证实】= ControlCraft 2.24.13（Modrinth 公开版，SHA-256 `2af29ccf…742a`，与 build.gradle 编译依赖同版）CFR 反编译，产物只在本地；【蓝图证实】= 读仓库内 TAOV 蓝图 NBT；【轨迹拟合】= `tools/ai/fixtures/ace` 两份实测轨迹（每 5 tick 一点，速率粗）；【源码证实】= 我们自己的代码。TAOV 内部算法仍待 [TAOV-DN](../tasks/2026-10-25-taov-decompile-notes.md)。

### 6.1 控制学（ControlCraft，`vscontrolcraft`）怎么施力、怎么控制【反编译证实；运行版 2.25.6 逐条复核一致】
- 施力链：VS 每个物理步调用各附件的 `ShipForcesInducer.applyForces(PhysShip)`；ControlCraft 所有施力附件（Jet / Flap / Propeller / Spatial / Anchor / DynamicMotor / DynamicSlider）都先 `PhysShipWrapper.of(physShip)` 再施力。`PhysShipWrapper` 只是 VS `PhysShipImpl` 的薄包装（record），`applyInvariantForce/Torque/ToPos`、`applyRotDependent*` 直通 VS。→ 我们的 `MixinPhysShipWrapperForceScale` 作用于**全部** ControlCraft 推力：力 > 质量×5000 m/s²（或 ≥1e12 N）整个清零；力矩只拦 ≥1e12 与非有限值。
- 物理步长：控制器一律按 `ts = 0.01667 s`（60 Hz）离散。
- 控制上下文寿命：`ExpirableForceInducer.replace(pos, provider)` 每次刷新给 10 条命；每 30 个物理步扣 1 条 → 停止刷新后**约 5 s**（300 物理步）才失效。
- `DynamicController`（伺服电机/滑轨）：离散 PID，`u = P·e + D·Δe/ts + I·∫e`，积分限幅 ±100，角度误差回绕到 ±π；"带限速"版本在 |ω| 超限且 |e| ≥ 0.2 rad 时关掉 P（防冲过），Δe 突跳超过 3·|ω|·ts 时丢掉 D。
- `SpatialSchedule`（空间锚，姿态+位置）：四元数姿态 PD——`τ = I·(pq·sgn(w)·q_err.xyz + dq·(−2/ts)·(q_err⁻¹q_prev).xyz)`；位置 PD——`F = m·(pp·e + dp·Δe/ts + ip·∫e_y + (0,10,0))`，默认 pp 18、dp 12、pq 25、dq 8；`(0,10,0)` 说明 VS 重力取 10 m/s²。
- 舵面（`compact_flap`，FV-80 的 4 片就是它）：迎角 α = 相对气流与舵面平面夹角；升力 = L·sin2α·|v⊥|²（方向：气流切向，旧版为法向），阻力 = D·(1−cos2α)·|v|²，作用在舵面位置（力矩 r×F），单项限幅 1e12。→ FV-80 的舵面在 TAOV 飞控之外**另加**气动力和力矩。
- 喷口：推力限到配置上限、按方块方向在其位置施力；螺旋桨：推力与反扭矩都 ∝ 转速。

### 6.2 TAOV 飞机的飞控参数【蓝图证实】
noxes 全系、il-28 全系、FV-80、krwqm、rseji 的 `ai_flight` 完全相同：理想速度 48 m/s、最大偏航/俯仰 omega 1.0、最大扭转 8、总增益 0.7、偏航增益 3、俯仰增益 8、激进横滚 15、平衡横滚 3、角度容差 40、速度增益 15、最大速度增量 1.4、角阻 0.05、前进阻 0.05。TAOV 自带 sparrow：35 m/s、1.0/1.2；goliah：39 m/s、0.5/0.62。`ai_air` 的理想速度也是 48。

### 6.3 TAOV 飞机飞控律【反编译证实：TAOV 0.7.21，`research/taov-controlcraft-ai-20261025@36b8bfea`】
源码：`foundation/vs/attachments/AIAirForceInducer`、`foundation/ai/context/air/AirController`、`blocks/ai_flight/AIFlightBlockEntity`、`foundation/vs/PhysShipExtension`（同分支 `docs/ai/reference/decompiled/taov-0.7.21/`）。
- **指令**（服务器 tick 写，物理步读）：目标方向写入后**一直保持、无超时**；manual 时改用写入的角速度。机体系视线 v（目标在身后时 `coerceZ` 压到侧面）：偏航 = gainYaw·g·v.x，俯仰 = −gainPitch·g·v.y，横滚在视线角 0→angleTolerance 之间从"回平 −gainLevelingRoll·g·右翼高度"过渡到"激进 −gainAggressiveRoll·g·v.x"。蓝图值（g=0.7）即 P 增益 2.1 / 5.6 / 10.5（回平 2.1）。
- **上限** `wm`：hypot(maxPitchOmega, maxYawOmega)，机头方向速度低于 0.75×理想速度时再乘 (v / 0.75 理想)²；俯仰限 wm，偏航限 maxYaw·wm/maxPitch，横滚限 maxTwist·wm/maxPitch。蓝图 1.0/1.0 → 1.41 / 1.41 / 11.3 rad/s；静止时全部为 0（所以刚刷出的飞机转不动）。
- **力**（每个 VS 物理步 60 Hz，各项都 ∝ 质量，所以与质量无关）：
  - 前向推力 clamp(目标速度 − vz, ±maxΔv)·gainVel → 最多 1.4×15 = 21 m/s²。
  - 转弯诱导阻力 clamp(−vz, ±maxΔv)·wf；转得越猛 wf 越接近 gainVel，硬转时与推力抵消 → 稳定在"目标速度 − 1.4"。
  - ω×v 转弯力（z 分量清零）→ 速度矢量贴着机头。
  - 横/竖向阻尼 −0.05·|v|·v_xy。
  - 抗重力 2→10 m/s²（随 vz/理想速度）→ 理想速度平飞恰好不掉高，静止时净下沉 8 m/s²。
  - 力矩 = (ω目标 − ω)·30·I00（速率环，时间常数约 33 ms；只用 I00，真实惯量张量会让三轴响应不同）。
- **保护**：合加速度或角加速度 > 1000 时只记日志（"applying excessive force/torque"，torque 那条打印的是力的数值），**整步什么都不施加，连抗重力也没有**。
- **施力入口**：TAOV 自己的 `PhysShipExtension`，**不经过** ControlCraft `PhysShipWrapper` → 我们的削峰不作用于 TAOV 飞控。
- `setSpeed(s) = min(idealSpeed, s)`；我们的 `writeSpeed` 同时写 idealSpeed 与 speed。

### 6.4 与实测轨迹对照（`tools/ai/test_taov_flight_model.py`）
- 07:49（蓝图参数、TAOV 自飞）从 2.5 s 起，以记录的下一时刻机头为目标方向回放移植模型：速度误差 ≤1.9 m/s、爬升率 ≤3.9 m/s、俯仰 ≤4.3°。移植与游戏一致。
- **未解**：两份轨迹从静止起步的前 ~2 s，加速度约 30 m/s²，比方程上限 21 m/s² 多约 12 m/s²（不是王牌加力，轨迹里 boost 全为 false）。候选：FV-80 的 12 个 ControlCraft 喷口（蓝图存 thrust=0，但机上 Lua 电路可能驱动）、15 片舵面气动力。一条 noxes2（4 喷口 thrust=0、无 Lua）的轨迹即可区分。
- **更正上一轮【轨迹拟合】**：① 起步加速度不是"1.4 × 20 tick"，方程是 1.4 × gainVelocity 15 = 21，多出部分见上；② 蓝图转速上限是 √2 = 1.41 rad/s，不是 1.0；07:49 机头角速度 p90 0.84 只是指令没到上限。
- 调参换算：王牌 18/10 → omega 3.6/2.0 → wm 4.12，偏航限 7.4、横滚限 16.5；机炮格斗程序 12/6 → 2.4/1.2 → wm 2.68，偏航限 5.4、横滚限 17.9。P 增益不变，所以实际偏航速率由 2.1×视线 x 封顶（≤2.1 rad/s）。

### 6.5 离线模型与 3D 机动台
- `tools/ai/taov_flight_model.py`：`LAW = "taov-0.7.21"`，逐行移植（保留 Java 的 NaN/除零语义、断言、超限跳过）；12 条测试全过；把 `WM_KNEE` 0.75 改 0.70 即 FAIL。
- `tools/ai/ace_viewer.html` 内嵌同一份 JavaScript（`taov_flight_model` 块），node 对拍与 Python 最大差 5.7e-14。对手 noxes2 现由这套方程驾驶，可选"蓝图 48 m/s · 1.0/1.0"或"机炮程序 52 m/s · 2.4/1.2"；导弹仍是示意。
- 机动台给出的事实：进入速度 100 m/s 时 noxes2（48/52 m/s）被甩开，距离 150 → ~360 m、以约 50 m/s 拉开。也就是说**王牌调到 90 m/s 后 noxes 追不上它**，眼镜蛇/库尔比特"让对手冲过头"的前提在这组参数下不成立。
- 不含：真实惯量张量、坠毁分支、ControlCraft 舵面/喷口、碰撞与地面。

## 7. 六个疑点结论（终版，10-25）
| 疑点 | 结论 | 依据 | 影响 |
|---|---|---|---|
| a `FighterManeuver` LEAD/LAG ×20/×28 | **证实**：VS 速度为 m/s → 瞄 20 s 后 / 28 s 前的位置 | `ai/FighterManeuver.java:71-77`；巡航 48 = 理想 48 m/s | 旧图路径近战机头几乎只看目标速度方向；10-18 前旧逻辑，按用户规则不改 |
| b 直升机悬停包线全局放开 | **证实**（GPT 03c 第 1 条同结论） | `MixinAIAirHoverYaw` 反射调全局 `HeliAirHover.anyLive`，按船 `allows` 未用；被替换的正是上面的 `wm` | 有直升机在飞时，所有固定翼低速/静止也能满速转 |
| c 非战役 TAOV 空中 AI 拿不到玩家 | **证实**（10-12 导入时就如此，有意只打船） | `MixinTaovAirTargeter.java:67-71` | 打不了徒步/非 VS 载具里的人；坐在 VS 船里的人按船算 |
| d 力被削峰清零导致抽搐 | **对 TAOV 飞控否定**：TAOV 用自己的 `PhysShipExtension`；日志里的 excessive force 是 TAOV 自己 >1000 m/s² 整步跳过。**对 ControlCraft 舵面/喷口成立**（>5000 m/s² 清零） | 6.3、6.1 | 王牌运动学摆位结束时 ω×v 突跳 → TAOV 整步不施力（含抗重力） |
| e 俯仰速率节点默认 0 | **更正**：omega 0.05 时俯仰上限仍 ≈ hypot(0.05, 偏航) ≈ 偏航值，偏航上限 ×20、横滚上限 ×160 → 不是"拉不起来"，而是偏航/横滚几乎不限幅，只靠 P 增益兜底 | 6.3 上限公式；`DsTaovTuneApply` `pitch <= 0.01 ? 0.05` | 带空俯仰节点的程序：偏航可到 2.1 rad/s、横滚 10.5 rad/s |
| f 交还后方向残留 | **证实**：AirController 的目标方向无超时，release 不清不复原 | `AirController`、`TaovAirFlightBridge.release` | 放手后 TAOV 行为树重新写入前，飞机按最后方向飞 |
| （GPT 03c 第 2 条）接管顺序 | **证实**：`tickTakeover` 先静音原 AI，再写飞控；写失败时原 AI 已停、无人驾驶 | `TaovAirFlightBridge.java:49-63` | 缺 ai_flight 或反射失败时飞机"无人驾驶"，可能就是部分抽搐/坠落 |

## 8. 修复建议（10-25 用户"直接全部做完"：#1–#6、#8、#9 已实施，#7 按规则不改旧路径；见 [AI-S0](../tasks/2026-10-25-ai-s0-pilot-authority.md)，运行待验）
| # | 问题 | 改法 | 玩家能感到的变化 | 风险 |
|---|---|---|---|---|
| 1 | e 空俯仰节点 | `DsTaovTuneApply`：≤0.01 视为未设置，不写俯仰 omega | 带空俯仰节点的程序不再出现极快偏航/横滚 | 低 |
| 2 | 接管顺序 | `TaovAirFlightBridge.tickTakeover`：先确认 ai_flight 存在且写入成功，再静音原 AI | 缺飞控块/反射失败时 TAOV 继续自己飞，不再"无人驾驶" | 低–中；所有接管路径都经过它 |
| 3 | f 交还残留 | release 时把方向设为当前机头、恢复进入前的 manual/速度（只恢复自己保存的值） | 战役/王牌/ACM 放手后不再朝旧方向多飞 | 中；需按持杆者记录 |
| 4 | b 直升机包线全局 | `MixinAIAirHoverYaw` 按当前船判断 | 有直升机在场时固定翼行为不变 | 中；物理线程 |
| 5 | 王牌出口突跳 | AcePilot 机动结束交还 TAOV 前把角速度归零、速度限到合理值 | 机动结束后不再"那一步失重下坠" | 低；只影响 FV-80 |
| 6 | 王牌太快 | 若要 FV-80 与 noxes2 缠斗：王牌理想速度回到 48–60，或给 noxes 调速 | 双方能真正咬尾 | 设计取舍，用户定 |
| 7 | a 旧 LEAD/LAG | 不改旧路径；新层用 `AcmGeometry` 秒制拦截点 | 无 | 无 |
| 8 | c 不打人 | 现状有意；要它打徒步玩家时加默认关开关 | 开了才变 | 低 |
| 9 | ÷5 约定 | DS 界面注明 `CFG_YAW_RATE`/`CFG_PITCH_RATE` ×0.2 = rad/s，且实际上限还要乘 wm 比例 | 调参时知道真实转速 | 无 |

## 9. 对 GPT S0–S4 建议的看法
- **同意先做 S0（控制权唯一 + 失败恢复）**：第 7 节的 b、f 和接管顺序都是"谁在握杆、交还后剩什么"，也是抽搐的头号嫌疑；修好之前训练没有意义。
- S1 武器合同要尊重用户 10-25 的两种模式：非战役虚空武器（[AI-LR1](../tasks/2026-10-25-ai-legacy-restore.md)）、战役实体武器；GPT 03c 第 6 条也要求按模式分桶。
- S2"按机型校准方向/速度响应"可直接用本次的离线模型 + 机动台（参数从蓝图读，再用轨迹回放校）。
- 建议下一张卡 = S0 最小闭环：第 8 节 #2 + #3 + #4，对旧 AI 默认行为无变化，用持杆日志（谁、何时、写了什么、写成功否）验收。等用户拍板。

## 10. 10-25 12:18 实测回放：FV-80 王牌对 noxes2（战术 AI），王牌胜
记录 `tools/ai/fixtures/ace/ace_20261025_121856.ndjson`（王牌 ship 310，noxes2 ship 371 由 `/radar_ai tac blueprint add noxes2` 交给战术 AI），已内置进 [机动台](../../../tools/ai/ace_viewer.html)（打开即回放，"间距分析"面板）。
- **间距**【轨迹】飞行中 1123 个采样：中心距中位 113 m、最近 12 m；按两机半径和 30 m 估，机身间隙 < 10 m 占 8%、< 30 m 占 28%。两段缠斗（99–150 s、230–290 s）中心距中位 55–65 m，王牌平均在 noxes2 上方 34–39 m ⇒ 机身之间只剩二三十米、观感"不到 10 m"。原因【我们代码】`AcePilot.dogfight` 在 90 m 内瞄"目标上方 40 m"、速度 = 对方 + 10（同速骑在上面）；战术 AI 的 70/120 m 也是中心距。
- **开局撞机**【日志+轨迹，推断】两船都是 TAOV 池里停放的船（12:15:54 "TAOV takes ship 310/371 back into its pool"），相距约 31 m。12:18:31 战术 AI 接管池船 371，1 s 后 noxes2（53 t）连续 "excessive force/torque" 约 10 s ＝从静止向前加速撞上邻船；王牌也对池船"发射 60 m/s"，并对速度为 0 的 noxes2 在 25–34 m/s 起筋斗/眼镜蛇；13–93 s 两船速度 0（池又把它们停住），约 93 s 起才正常飞。
- **机动出口**【日志】"TAOV dropped 148 physics steps after kulbit"（25 m/s 出口）——#5 计数器第一次实测命中：低速出口时 TAOV 整步不施力约 2.5 s。
- **修改（TAC-1 第 2 轮）**：仇恨默认 300 s；战术 AI 与王牌层都不碰池船（`TaovAiBridge.pooled`）；王牌对静止/慢速（< 20 m/s）对手、自身 < 45 m/s 时不起机动；间距一律按机身间隙（中心距 − 两机半径，取 shipyard AABB）：机炮时保持约 80 m（用户 10-25"在机炮使用下80m左右最好"），间隙 25–150 m 才开炮，接近中间隙 < 40 m + 接近率×1 s 即拉开，任何邻船（僚机、停放船）同样避让。机动台闭环：开炮时间隙中位 84–106 m，所有场景最小间隙 > 20 m。
- **王牌第 3 轮（用户 10-25"给王牌发近距离空空导弹 并且在做响尾蛇机动时 可以把机头瞄准目标机炮射击目标"，＝眼镜蛇；虚空 8 枚）**：`AcePilot.missiles` 用与战斗机同一虚空红外弹（`TacWeapons.missile` close），85–800 m、机头 18° 内、对手离地 > 20 m、间隔 4 s、30 s 无对手补满，不碰挂架；眼镜蛇 t 0.15→0.35 渐入、0.8→1 渐出，把脚本姿态球面插值到机炮提前量点（与 `guns` 同一 `gunLead`），速度轨迹不变、出口姿态＝脚本。机动台：眼镜蛇中机炮锥内判定 0 → 16 次（9 种速度/距离中 8 种），出口姿态差 0。
