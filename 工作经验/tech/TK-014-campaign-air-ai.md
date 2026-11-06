# TK-014 战役 / 控制区空中 AI：战斗机、对地攻击机、直升机、队友机

- 状态：已缓解（多数修复离线台架 + 源码契约已验）；**编译待验、游戏内待验**的项见第 9 段｜首次：2026-10-14（C9）｜最近复发：2026-11-05（AGGR-1、CZ-3 来袭、R6、AI FOX2）｜耗时：约 25 张卡
- 负责：空中 AI 负责会话（接手整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP` 10-25～11-05 的 TAC/GA/HA/GF/CZ 系列）；改本卡所列文件前先读本卡
- 关键词：战斗机 noxes FOX2 FOX3 FV-80 王牌 jh17 jh17-s25 jdam bomb nuke rseji rsAGM rseji-aa rseji-rk 队友机 支援 控制区 据点 栏位 来袭 TacPlanner GaPlanner HeliPlanner HeliBody FighterAirPilot CampaignFighterPress BvrAirGhost CampaignBodies CampaignAiPilots holdsPilot schedule live_limit mustBeReal OVER_LIMIT TaovPilotAuthority PROGRAM AiFarKeep 虚空武器 打不准 拉开距离 不开炮 打自己人 提前引爆 打地面 一船两单位 交界减速 赶过去没有
- 牵涉模块：`ai/FighterAirPilot`、`ai/CampaignFighterPress`、`ai/tac/`（Tac* / Ga* / Heli* / Support*）、`ai/AiFarKeep`、`ai/AiNoseGun`、`compat/taov/`（TaovAirFlightBridge、TaovPilotAuthority）、`campaign/`（CampaignFront、CampaignBodies、CampaignRuntime、CampaignAiPilots、CampaignAce、AcePilot、CampaignHerald、HeraldRules、NukeMission、CampaignSiege、CampaignShell）、`guidance/ir/`（IrSeekerFlight、AiIrGuidance）、`radionet/AirSupport*`
- 相关技术卡 / 任务卡 / 经验：[TK-006](TK-006-taov-ai-flight-control.md)（TAOV 飞控律、持杆者 S0——本卡的底座，先读）、[TK-004](TK-004-campaign-seated-player-position.md)（座椅玩家船坞坐标）、[TK-008](TK-008-game-scale-speeds.md)（速度口径）；卡：[C9](../../docs/ai/tasks/2026-10-14-cr-c9-tactical-ai.md)、[TAC-1](../../docs/ai/tasks/2026-10-25-tac1-tactical-fighter-ai.md)、[ACE](../../docs/ai/tasks/2026-10-25-campaign-ace.md)、[GA-1](../../docs/ai/tasks/2026-10-25-ga1-ground-attack-ai.md)、[JH-1](../../docs/ai/tasks/2026-10-28-jh1-ga-aim.md)、[JH-2](../../docs/ai/tasks/2026-10-29-jh2-multipass.md)、[GF-1](../../docs/ai/tasks/2026-10-27-gf1-ground-attack-formation.md)、[HA-1](../../docs/ai/tasks/2026-10-25-ha1-attack-helicopter-ai.md)、[HA-2](../../docs/ai/tasks/2026-10-28-ha2-heli-aim.md)、[HA-3/GA-B](../../docs/ai/tasks/2026-10-29-air-strike-accuracy.md)、[CZ-1](../../docs/ai/tasks/2026-10-25-cz1-campaign-new-aircraft-nuke-intercept.md)、[CZ-2](../../docs/ai/tasks/2026-10-27-cz2-blast2-hull-owner-destruction-queue.md)、[CZ-3 区块普查](../../docs/ai/tasks/2026-10-28-cz3-ai-chunk-census.md)、[CZ-3 来袭](../../docs/ai/tasks/2026-11-05-cz3-incoming-spawn.md)、[AGGR-1](../../docs/ai/tasks/2026-11-05-aggr1-campaign-fighter.md)、[R6](../../docs/ai/tasks/2026-11-05-r6-ai-wingman-support.md)、[特殊弹+AI FOX2](../../docs/ai/tasks/2026-11-05-special-bombs-ir.md)；经验见第 5 段末

## 1 症状（用户可见问题 → 落到哪张卡）
| 日期 | 用户原话（摘） | 卡 | 状态 |
|---|---|---|---|
| 10-24/25 | noxes 控制区外抽搐、几秒被删；不发弹；FV-80 撞地、无攻击性 | AI-LR1 / ACE / TK-006 | 虚空武器恢复；运行待验 |
| 10-25 | AI 导弹总提前引爆、伤不了玩家载具 | MF-1 | 已改，游戏待验 |
| 10-25 | AI 机在加载/未加载区块交界减速 | 地形票 | 已部署，用户"正常很多了" |
| 10-26 | noxes（所有机型）近距不开机炮 | GUN-1 | 已改，游戏待验 |
| 10-26 | 红外弹很弱、射程近 | IR-1 | 已改，游戏待验 |
| 10-26 | 两套独立运行，你不删我的怪我也不删你的 | SP-1 | 已改，游戏待验 |
| 10-27 | 控制区刷错 AI：战斗机按直升机逻辑空投 | CZ-2 | 已改，游戏待验 |
| 10-28 | jh17 落点离玩家 70 多格 | JH-1 | 替身已验，游戏待验 |
| 10-28 | 控制区直升机打不中船上玩家 / AGM 提前落地 | HA-2 | 离线已验，游戏待验 |
| 10-28 | 同队 noxes 互射 | FF-1 | 替身过，游戏待验 |
| 10-29 | jh17 第 1 轮好、后面打高 / 不开火 | JH-2 | 机动台已验，游戏待验 |
| 11-04 | 空空弹打掉 PAC / 坦克 | AIR-GND-1 | 离线已验，编译/游戏待验 |
| 11-05 | 战区 noxes 总保持距离发射，进攻性弱 | AGGR-1 | 台架过，编译/游戏待验 |
| 11-05 | 提示从某方向来，赶过去什么都没有 | CZ-3 来袭 | 桩台架过，编译/游戏待验 |
| 11-05 | 召唤队友机（四机型、油量、绿名、轮盘入口） | R6-0～8 | 离线闭环过，编译/游戏待验 |
| 11-05 | AI FOX2 不发弹 → 用户定"AI 不需要完整红外机制" | 特殊弹+FOX2 | 编译过（GPT 机），游戏待验 |

## 2 架构总图

### 2.1 通用链：Sense → Picture → Memory → Mode → Planner → Command → Driver → Weapons
- **纯规则核心**（`ai/tac/`，无 Minecraft 类型、无随机，`TacV` 向量）：`*Picture`（这一拍看见什么）+ `*Memory`（跨拍记忆）→ `*Planner.plan(p, m)` → `*Command`（方向、速度、开火位、干扰弹、瞄准点）+ `*Mode`（枚举，追加在末尾）。这层每一行都有机动台 JS 镜像（`tools/ai/tac_viewer.html` 的 `// BEGIN <块>` … `// END <块>`），测试逐局面对拍。
- **游戏侧**：`*Sense`（读世界：自身、地形、目标、来弹）→ `*Pilot`（每架一份：调用规划器、持杆、开火、补弹、`show` 日志 24 条）→ `*Driver`（每 tick 驾驶、每 2 s 按名单接管/交还、`adopt`/`support`/`disown`/`returnedToPool`）→ `*Weapons`（虚空弹实体）；`*Roster`（默认蓝图名单）、`*Commands`（`/radar_ai tac|strike|heli`）。
- **持杆**：固定翼一律 `TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.PROGRAM, dir, speed)`（`compat/taov/TaovAirFlightBridge.java:67`）；每船一个持杆者 `TaovPilotAuthority`（`compat/taov/TaovPilotAuthority.java:22`，`LEASE_TICKS`=100：过期类 owner 停驾 5 s 自动交还；交还只限持杆者）。owner：LEGACY（FighterAirPilot/BvrAirPilot）、CAMPAIGN（`CampaignBodies.holdsPilot` 里的 CampaignSteer）、ACE、BOMBER_RAID、PROGRAM（全部新 AI）、SHIP（`compat/taov/TaovPilotOwner.java:10-22`）。注意 `TaovHelmBridge` 是**舰船** `ai_helm` 的同规则桥（ShipDriver / SHIP），空中 AI 不经它。直升机不写飞控：`HeliPilot` 以 PROGRAM 静音持租约后 `VsPhysics.setStatic(true)` + 每 tick `VS2ShipOps.teleportKinematic`（`ai/tac/HeliPilot.java:83,120`），交还时解静态（`:294`）。
- **区块票**：TAC/GA/HA 每 5 tick `AiFarKeep.touch`（`ai/tac/TacPilot.java:61`），战役每 5 tick `AiFarKeep.pulse`（`ai/AiFarKeep.java:229`）；地形票 `AiFarKeep.terrain`（`:305`）+ 纯函数 `AiTerrainChunks.select`；`AiFarKeep.keepFromManager`（`:110`）只给我们自己的船续命。

### 2.2 三类机型
| 机型 | 规则核心 | 游戏侧 | 默认接管 | 武器（全虚空） |
|---|---|---|---|---|
| 战术战斗机 TAC-1 | `TacPlanner`（13 模式）`TacPicture/Memory/Command/Mode` | `TacSense`、`TacPilot`、`TacDriver`（`eligible`：非战役、非突袭、非池船、有 ai_flight，`:73-78`）、`TacRoster`、`TacWeapons` | **默认关**；`/radar_ai tac on/near/blueprint add`；R6 制空队友机经 `TacDriver.support` | 雷达弹 4 + 红外弹 4（30 s 无目标补满）、机炮无限、诱饵云 |
| 对地攻击机 GA-1 | `GaPlanner`（俯冲/AGM/火箭/S-25O/JDAM 抛投/高阻弹通场/集束罐一字（GA-8）/核弹过肩）、`GaBallistics`（JH-1 逐 tick 弹道牛顿法）、`GaFlight`+`GaFlightBook`（GF-1 编队）、`GaBombGuide`、`JdamTrack` | `GaSense`、`GaPilot`、`GaDriver`、`GaRoster`（默认 jh17 系、`loadout`）、`GaWeapons`、`GaAgmStock`（JH-2 补弹） | jh17 / jh17-s25 / jh17-jdam / noxes-jdam / jh17-bomb / noxes-bomb / jh17-cbu / jh17-nuke 一出现即接管；战役经 `GaDriver.adopt`（`ai/tac/GaDriver.java:186`）；核弹机 `nukeAt`（`:172`） | AGM 8、火箭/机炮无限、S-25O 每轮 4、JDAM 每轮 1、高阻弹每轮 6、核弹 1 |
| 攻击直升机 HA-1 | `HeliPlanner`（11 模式，KIND_GUN/AGM/AA/RK，`ai/tac/HeliPlanner.java:31`）、`HeliBody`（运动学机体：偏航 ≤45°/s、角加速度 ≤90°/s²、倾斜 ≤30°） | `HeliSense`、`HeliPilot`、`HeliDriver`（连续两次扫描合格才接管；击毁名单；关服交还）、`HeliRoster`、`HeliWeapons`、`HeliAgmAim`/`HeliAgmGuidance`（HA-2） | rseji / rsAGM / rseji-aa / rseji-rk；ch53 运输机不接；战役经 `HeliDriver.adopt`（`ai/tac/HeliDriver.java:90`） | 机炮、AGM 16（700–900 m）、近距空空 4、吊舱火箭 |

旧脑：`FighterAirPilot.tick` 首行 `TacRoster.flies` 让位（`ai/FighterAirPilot.java:336`），`AcePilot` 同（`campaign/AcePilot.java:162`）；`TacRoster.flies` 同时认 GA/HA 名单；TAC/GA/HA 的 refusal 互斥（一船一种新 AI）。

### 2.3 战役（控制区）里谁在飞
- **虚拟 → 真实**：`CampaignRuntime.newUnit` 只建**虚拟**单位；真实 TAOV 船体由 `CampaignBodies.schedule`（`campaign/CampaignBodies.java:229`）挑候选实体化：玩家在 `materialize`=1800 内、≥`SPAWN_MIN_AIR`=500、退避到期；物理预算 `live_limit`=6（`campaign/CampaignConfig.java:11`）；预算满时只有 `mustBeReal`（运输机、编队、核弹机，`CampaignBodies.java:33`）可超 `OVER_LIMIT`=4（`:28,308`）；CZ-3 后据点单位可让位一个非据点、未交战的安静实体（`:299-303`）。每次 schedule 先 `reclaimHulls`（`:431`，纯规则 `CampaignHullClaims.judge`）。静态壳 `CampaignShell` 默认关（`shell`=0）。
- **持杆分配**：`CampaignBodies.holdsPilot`（`:193`）：坠落 → CampaignWreck；`CampaignAiPilots.flies` → 新 AI；FIGHTER/攻击类 ENGAGE + 盯玩家载具 + 航迹新鲜（≤80 tick）→ 返回 false，让旧脑（`BvrAirGhost` → `FighterAirPilot`，BVR 图 + AGGR-1 `CampaignFighterPress`）飞；直升机 → `CampaignHeliSteer`；其余 → `CampaignSteer` 以 CAMPAIGN 持杆。
- **新 AI 机种**：`CampaignSiege.newAi(type)` = 2、3、≥8（`campaign/CampaignSiege.java:39`；TYPES=14，下标只追加）；`CampaignAiPilots.tick`（`campaign/CampaignAiPilots.java:69`）每 tick adopt 到 `GaDriver`/`HeliDriver`/`ShipDriver`，RETURN/坠落/壳/暂停交还；目标只经 `legalShip`/`legalPlayer`/`legalHeliPlayer`（`:118,127,134`）；开火过 `CampaignEvents.joined` 直接放行（`campaign/CampaignEvents.java:57`）、不扣战役弹药。
- **战区 noxes 栏位 0/1**（FOX2/FOX3）：不是新 AI；AGGR-1 叠加层 `CampaignFighterPress`（`ai/CampaignFighterPress.java`，`FighterAirPilot.java:1003,1477,1758,3004-3064` 的 `pressAct` 守卫）。关闭：`-Dradaraddon.campaignFighterStandoff=true`。
- **王牌**：`CampaignAce.site`（末波 FV-80，`u.ace`，hp×2，奖励×3）+ `AcePilot`（运动学机动：眼镜蛇/库尔比特/桶滚/破 S/殷麦曼）；FV-80 对手只经 `AiFeud`（FF-1 后 `DsNoxesSpar.rivals` 只认 feud，`deadlystrike/DsNoxesSpar.java:34`；ACE 卡里"FV-80 与 -2 方互为敌"已作废）。
- **来袭提示**：`CampaignHerald.expect`（派出只发"集结"，`campaign/CampaignHerald.java:51`）→ `tick`（`u.live()` 后按真实位置报方位，`:70`）；纯规则 `HeraldRules.step`（`campaign/HeraldRules.java:39`）；HUD `inbound` 只收实体。
- **核弹支线**：`NukeMission`（第 4 波后），核弹机由 GA-7 过肩抛投打节点中心 → `CampaignFront.nukeHit`（不走 `CampaignNuke`，不留核污染）。

### 2.4 R6 队友机（玩家方）
- 电台侧唯一入口 `ai/tac/SupportDrivers`；`AirSupportOps/Sortie/Ledger/Spawn/Catalog/Events/Fuel/Wheel/Identity/Hulls`（`radionet/`）。
- 复用三套驾驶员（目录 `AirSupportCatalog`，只追加：0 jh17、1 noxes-FOX2、2 noxes-jdam、3 rseji-AGM、4 jh17-cbu（GA-8））：jh17 / noxes-jdam / jh17-cbu → `GaDriver.support`（`:206`）；noxes-FOX2 → `TacDriver.support`（`:114`）；rseji-AGM → `HeliDriver.support`（`:164`）。各 Pilot 只多一个 `support` 字段 + 一处扫描分流（`GaSupport.scan`，`ai/tac/GaSupport.java:355`；`tacTarget` `:391`）；名单扫描/编队簿跳过 `SUPPORT`（`GaDriver.java:293-294`）。
- `GaSupport`：只打本网新鲜敌对标记 `ENGAGE_R`=600 m 内敌方 AI（制空 `AIR_R`=3000），过 `stillLegalBvr`（`:379`），永不收玩家/玩家载具（PvP 开关除外）/队友机；呼叫"打出过弹的一轮"才完成，`CALL_GIVE_UP`=120 s。`SupportOrbit`：油尽离场点外推 `EGRESS_DIST`=4000，离召唤点 ≥`GONE_DIST`=2500 或 60 s 删船；就位圆 `SETUP_JET`=1700 / `SETUP_FIGHTER`=2000 / `SETUP_HELI`=1100、方位差 ≤25°。
- 黑板按 TAOV `createAllyVehicle`：team=allies[0]=召唤者键、`hired=true`、`isFriendly=true`（`radionet/AirSupportIdentity`），否则红名。

## 3 根因汇总（已证，按问题）
- 不发弹 / 被删：10-18 `8eb16ce7` 让非战役 AI 只认实体挂架，noxes 挂架是装饰 → 无弹 → RTB 删除循环；已按 AI-LR1 恢复虚空（`AiWeaponMode.legacyVirtual`）。
- 提前引爆：近炸测 `VsPhysics.worldBounds`（世界 AABB）→ 爆点离船块十几格（MF-1）；雷达弹从不被照射 → 惯性飞（`TacPilot.java:27-31` 的 `GUIDE_TICKS`）。
- 近距不开炮：四层（包线逼跑、战役 noxes 无可驱动炮座、学习租约死锁、默认程序 100 m 才算机炮）（GUN-1）。
- 同队互射：`DsNoxesSpar.rivals` 按蓝图名判敌的旧对打规则（FF-1）。
- 空空打地：机载雷达 overlay 推全部战役虚拟单位，锁定/注册/红外场景无"在空中"判断（AIR-GND-1）。
- 一船两单位：TAOV 池复用船号，运输单位重启后不知自己的船已停池（CZ-2）。
- jh17 打不准：机炮沿机头、火箭燃尽下坠未计、玩家速度读 `getDeltaMovement`（站立 −1.57 m/s）、S-25O 引信离地 5 格（JH-1）。
- 多轮打高：盘旋→转入几何的正反馈（越陡→拉起越高→更陡），俯角 >35° 后机头够不到瞄点（JH-2）。
- 直升机：座椅玩家 position 是船坞坐标被判越界；AGM 同时写固定 GPS 与跟船标签（HA-2）。
- 保持距离：`applyBvrEnvelope` 的 SEPARATE 档 + 固定距离档 + CHAFF→TURN_BEAM 无上限循环（AGGR-1）。
- 来袭方位假：先播报后生成、栏位机不享超额而一直虚拟（CZ-3 来袭）。
- 交界减速：VS 只给票表里有键的区块装物理地形；`hasChunkAt` ≠ 已加载导致主线程等生成（地形票）。

## 4 不变量（审查逐条对照，违反算阻断）
1. **只用虚空武器**：TAC/GA/HA/R6 只生成虚空弹实体并打 `ai_controlled`（`ai/tac/TacWeapons.java:55`、`GaWeapons.java:87,207,245,269`、`HeliWeapons.java:54`），从不读挂架/火箭巢/发射器；旧脑按 `AiWeaponMode.legacyVirtual` 分两路（非战役 = 虚空，战役/联合/V2/ACM = 实体），两条路径方法文本互不改写（`test_ai_legacy_restore`）；例外仅 `launchLegacy` 尾部的 AI FOX2 简化两处（用户 11-05 拍板 A，AIR-1，见 TK-006）。`AiHeliGunLegacy`/`AiHeliAgmLegacy`/`AiNoseGun.spawnAlong` 逐字旧版不改。
2. **AiMissilePath.clear**：任何 AI 导弹生成前先过视线（`TacWeapons.java:44`、`FighterAirPilot.java:1532,1546`、`BvrAirPilot.java:572`）；诊断读它不得推进导引头。
3. **MX-1 同一发射者的弹不互相引爆**：`combat/MunitionAirburst.sameLauncher`（`:117,124`：同发射船，否则同主人）覆盖空爆、线段扫描、`MixinProjectileSameLauncher`（`mixin/MixinProjectileSameLauncher.java:24`）、箭类互撞、CBC 炮弹（反射）。别家的弹照旧能打爆。（代码里无 "MX-1" 字样，出处是 GA-1 第 4 轮。）
4. **MF-1 引信认真实船体**：对 VS 船近炸用 `vs2/ShipHullRange`（`contactToward`/`toHull`，`:19,33`）量真实体素，不用世界 AABB；红外"掠过"只在离船块 ≤1.6×半径后算并在最近点起爆（`guidance/ir/IrSeekerFlight.java:246`）；战役弹进 6 格壳后要求真实船体 6 格内（`campaign/CampaignCombat.java:157,275`）。不得为"打中"抬近炸或在目标处补炸。
5. **GUN-1 机炮包线**：≤250 m（`AiNoseGun.FIRE_HORIZ`）开炮排在所有脱离规则之前，<25 m 只防撞；IR 最小射程 85 不变；默认图 node 50 为 25（`deadlystrike/DsGraphProgram.java:475,519`）；无可驱动炮座的 TAOV AI 机体走虚拟 CBC AP+flak 弹；`[AiGun]` 拒绝原因每机 10 s 一条（`FighterAirPilot.java:115,390,410,3318`）。
6. **IR-1 红外 G / 近炸**：红外弹过载 ×max(1, 速度倍率)（`flight/MissileTuning.irGScale`，`:28`）；引信按相邻采样线段求最近点 `sweptClosest` 再量真实船体（≤5 格起爆、≤8 格掠过）；MEMORY 保留引信继续导引；`CLOSE_AAM_FLY`=2500（`ai/acm/AcmMissileSpec.java:66`）。通用 `MissileFlightScale.apply` 不动。
7. **AI FOX2 简化制导（用户 11-05 定）**：虚拟 AI 红外弹同时有 `ai_controlled` 且弹种 IR_FOX2 才走 `AiIrGuidance`（`guidance/ir/AiIrGuidance.java:18`；`TacWeapons.java:82`、`FighterAirPilot.java:1615`、`IrSeekerFlight.java:101,115`）：直接跟指定船，不跑热源扫描/冷热门槛/太阳；保留 FLARE 诱偏与翼尖 IRCM。玩家弹仍全机制。**不得把预观察做成虚拟 AI 原本没有的禁射门槛**（11-05 回归教训）。
8. **AAM 只锁空中**（AIR-GND-1）：统一判定 `radar/AirTargetRule.air`（`:34`）+ `AirTargetCheck`（世界侧）；空空弹 register/join 在 `MissileGuidanceSystem.java:149,407` 拒地面目标；R2 用户裁决：闸只在选中空空弹（aamFamily 13/14/16/17/20）时作用于座舱雷达。保留 `test_airborne_iff` 的 `applyLock` 4 参签名与 `test_ir_seeker_reset` 的 `IrSeekerFlight.cue(entity, shipId);` 原行。TAOV/战役直升机永远算空中。
9. **IFF / 友伤**：选敌合法性只经 `AiMissileTargeting.stillLegalBvr` / `stillLegalBvrPlayer`（`ai/AiMissileTargeting.java:167,217`，含 IFF、同队、仇恨、干扰）或战役的 `CampaignAiPilots.legal*`；同队互为友军 `TaovAllyIff.isSameTeamOrAlly`（`compat/taov/TaovAllyIff.java:73`）；同队互打**只经** `AiFeud`（`ai/AiFeud.java:34`，`DsNoxesSpar.rivals` 只认 feud，`:34-40`），不按蓝图名写死对手；`DsGunWindow.sharedEnemy` 跳过友军目标。不改 TAOV 自身选敌。
10. **TAOV 与战役互不删船**（SP-1）：`CampaignBodies.blocksPoolDiscard`（`:70`）只在调用栈命中 `TAOV_SWEEPS`（`:107`）时拒绝回收在场健康战役船；开服 `AIPool.reset` 不拦；`MixinTaovAiSpawnBoost` 从 TAOV 上限里减掉战役船（`mixin/taov/MixinTaovAiSpawnBoost.java:62,80`）；`AiFarKeep` 只给我们自己的船续命；`DsRtbRefresh.begin` 不处理池中船；交还 TAOV 时 `release()` 清程序、远距票、slug 改回 `ai_<id>`。
11. **船号不是身份**（CZ-2、HA-3）：同一船号可被 TAOV 池复用；`reclaimHulls` 每次 schedule 先跑；失主退回时**不**调 `CampaignAiPilots.release`、不删速度；用 `TaovAiBridge.availableNow()`，不用 `pooled()` 的 1 s 缓存；回池后清两类驾驶员/名单/编队并重新按蓝图建（`GaDriver/HeliDriver.returnedToPool`，`GaDriver.java:337`、`HeliDriver.java:218`），**不得**恢复旧驾驶快照。蓝图名只读实时 `AI_INFO`（`AiInfoName.of`）。
12. **持杆**：只经 `TaovAirFlightBridge` 带 owner 的接口；新逻辑一律 PROGRAM；不在别处调 `setShouldAITick`；交还不得覆盖后来的持杆者；不驾驶 TAOV 池里的船（`TacDriver.java:78`）；转速上限只按 `TaovFlightEnvelope`（与 `tools/ai/taov_flight_model.py` 同式）；近距间隔按机身间隙（中心距 − 两机 AABB 半径）。
13. **FakeLevel 先 isLiveMinecraftLevel**：三个 Driver 的 tick 首行（`GaDriver.java:53`、`HeliDriver.java:51`、`TacDriver.java:41`）、`FighterAirPilot.java:338`、R6 `AirSupportOps.java:145,299`；`HeliSense`/`HeliWeapons` 用 `VsPhysics.isLiveLevel`（`HeliSense.java:26`、`HeliWeapons.java:21,34`）；`legalHeliPlayer` 同（`CampaignAiPilots.java:135`）。
14. **地形读取不等块**：`TacSense.ground` 未加载按海平面（`ai/tac/TacSense.java:43-47`，`CampaignChunks.loaded`）；`GaSense.blocked/breakSide` 只读已加载高度图；地形票不往前多生成区块（走廊 = `速度×2 s`，每架 ≤96，全局每 tick ≤256 新票）。
15. **坐标**：战役里玩家位置用 `CampaignIntel.playerPos`（`campaign/CampaignIntel.java:24`，座椅玩家 `position()` 可达 2.8e7），船速用 `VsPhysics.pointVelocity`；徒步玩家速度用位置差分（`GaSense.playerVel`，`ai/tac/GaSense.java:139`），不读 `getDeltaMovement`。不查隐藏目标真值（HA-2）。
16. **顶层类**：EventBus/Screen/tick/render/网络字段用到的数据类型全是顶层类；`ai/tac`、`CampaignFighterPress`、`CampaignHerald/HeraldRules`、`radionet/AirSupport*` 无嵌套类型（检查：`grep -nE "^\s+(public |private |static |final )*(class|enum|record|interface) "` 为空）。新 `*Mode` 值只追加在末尾。
17. **规划器边界**：`GaPlanner` 只允许"加输入/输出字段"（GF-1 `hold`、JH-1 `strikeAt/heavyAt`），不改飞行与开火门决策；开火门不放宽（JH-1/JH-2/HA-2 都试过放宽或收紧，都是错的）。改纯核心必须同步机动台 JS 镜像（第 7 段）。
18. **AGGR-1 隔离**：`applyBvrEnvelope`/`applyFox2Envelope`/`fireBvrFar`/`fireFox2`/`launch` 函数体、默认图、`save/load` 不改；`pressAct` 每拍先置 −1，只有战役 FIGHTER noxes（非 ace、BVR 图、空中目标）置位。
19. **R6 隔离**：`TacPlanner/HeliPlanner/HeliBody/TacSense/HeliSense/GaSense/GaPlanner` 对队友机零差异；非队友机 `support == null`，所有新分支 null 不进。
20. **存档/协议**：机种下标 0–13 只追加；`CampaignSite` 只加可选键；战役通道 `radaraddon:campaign` 版本 10（CZ-1）；`radaraddon:radionet` 现为 4（RW-3）；名单只在内存（重启回默认）。

## 5 无效试法与教训（去重汇总，写卡人不得重复）
- 池船跳过 FighterAirPilot / `everArmed` / `AiVirtualAam` / `stationless` 回退 / RTB 拒池船 → noxes 仍 0 发且被删（TK-006）。
- `DsNoxesSpar` 写死 FV-80 对手、或按蓝图名判敌 → 影响全体 noxes、同队互射（TK-006、FF-1）。逐个闸门加仇恨判断 → 桩编译失败，改单点 `TaovAllyIff`。
- 让 `FighterAirPilot` 接管 FV-80 → 它只遍历 VS 船，玩家步行时无目标，"更笨了"（ACE）。
- 王牌对手直接取最近玩家 → 把站在机体上/旁边的玩家当敌（自己为敌、0 次机动）；`onLevelTick` 每维度各跑一次 → 每 tick 6 行（ACE）。
- 收紧机头开火门（GA 机炮、直升机机炮）→ 机头跟不准时永远不开火；放宽门 → 掩盖解算错误（JH-1、JH-2、HA-2、HA-3）。在玩家处生成爆炸/目标补炸/抬近炸 = 作弊，不做。
- 直线提前量 / 恒速 68 m/s 近似火箭 / "火箭无下坠" → 落点 70 m 外（JH-1）。
- JH-2 复现不出的：降转速、指令延迟 20 tick、加下沉、洼地/盆地/高楼地形——TAOV 律把扰动吃掉；真正因素是盘旋→转入几何。
- 只换普通光电 PN 修直升机 AGM → 低仰角仍提前数百格落地；只提高 AGM 的 G（实际没走新飞控）（HA-2、HA-3）。
- 只测自由落体自洽，漏了制导接缝（JDAM 预测接旧固定速度 LOS）（HA-3）；回池后解除静态 / 恢复旧快照 → 污染池（HA-3）。
- GF-1：楔形 60 m 槽位 + 进场再拉开 → 僚机要被长机超越、SEPARATE 来回切；槽位跟长机航向 → 转入时僚机甩到前面；直线截获盘旋长机 → 永远追不上；2.5 km 外直接转入俯冲 → 太浅；把编队成员排除出避撞 → 几何一错即相撞。
- R6：只在单元替身里手动 `passes++` 验"呼叫=一轮" → 替身不飞，看不到"一发没打就飞越"；替身 `p.last` 没填速度 → 就位判据从未成立（旧数字全是 150 s 兜底）；只接了地图菜单 → 漏了对讲机轮盘入口；只写 team/isFriendly → 红名（名牌看 `allies`）。
- AGGR-1：只放开距离档不加发射节奏 → 雷达弹几秒内在 2200 附近打光；改 `applyBvrEnvelope`/图节点 → 波及 DS、/cai、野生 noxes 且 `test_ai_close_guns` 钉着。
- CZ-3 来袭：单纯调大 `live_limit`/`OVER_LIMIT` 掩盖（用户明确不要）；在派出处用 `entry()` 计划点报方位。
- 区块：10-19 拦开服 `AIPool.reset`（b0ee944a）→ 名额卡死，已放开；原计划 3 s / 1.5 km 地形走廊 → 多生成大量区块；去掉战役 1 Hz 租约 → 模型证明无收益（被跟随票遮住）。
- AI FOX2（GPT 机 11-05）：只修旧 `FighterAirPilot` 而实际是 `TacDriver` 接管；拿 MANPADS 冷目标日志解释 AI 对 AI；四秒采一次捕获（预热永远失效）；加 `p.close=0` 与生成前拒绝 → 禁射回归。R6 "开火"统计含机炮，不能当导弹发射证据。
- 旧 deploy-log 不能证明正在运行的包：看日志 `build=` 标识与 jar 内容（JH-2）。
- GA-8b：规划器里"本拍飞过多远"的窗口按 1/20 s 写死 → 服务器卡顿时（VS 照样按真实时间飞）通场落点跳过窗口、整轮不投；要用真实拍长（`GaPicture.dt`），且替身要模拟主线程卡顿才看得到。
- 测试写法：**不要写"diff 某个固定基线提交"的范围/逐字检查**——AGGR-1（`test_campaign_fighter_press.py:24,141-160` 钉 `b7c1eed4`）与 heli_ircm（`test_heli_ircm.py:23,416-420` 钉 `b7c1eed4`）都在后续合线后误报（CZ-3 来袭卡第 6 段）；浅克隆缺基线时只会 SKIP（见第 8 段）。改为按引用/接口检查：钉函数体文本（从当前源码切出与守护常量比较）、钉调用点存在、钉"新字段只在一处置位"。
- 经验条目：[ga-aim](../lessons/ga-aim.md)、[ga-formation](../lessons/ga-formation.md)、[ga-multipass](../lessons/ga-multipass.md)、[heli-aim](../lessons/heli-aim.md)、[air-strike-lifecycle](../lessons/air-strike-lifecycle.md)、[ai-close-guns](../lessons/ai-close-guns.md)、[ai-friendly-fire](../lessons/ai-friendly-fire.md)、[ai-missile-fuze-hull](../lessons/ai-missile-fuze-hull.md)、[ir-aam-weak](../lessons/ir-aam-weak.md)、[aam-air-only](../lessons/aam-air-only.md)、[taov-campaign-separation](../lessons/taov-campaign-separation.md)、[campaign-identity](../lessons/campaign-identity.md)、[campaign-hull-owner](../lessons/campaign-hull-owner.md)、[campaign-shell](../lessons/campaign-shell.md)、[ai-terrain-tickets](../lessons/ai-terrain-tickets.md)、[ir-ai-vehicle-capture](../lessons/ir-ai-vehicle-capture.md)、[r6-wingman](../lessons/r6-wingman.md)、[cz3-herald](../lessons/cz3-herald.md)、[aggr1](../lessons/aggr1.md)、[heli-ircm](../lessons/heli-ircm.md)。

## 6 可调参数表（改前看来源；"用户"= 用户拍板值，改要问）
| 参数 | 值 | 位置 | 来源 |
|---|---|---|---|
| TAC 雷达弹窗口 / 机头锥 / 间隔 | 800–2200 m / 25° / 8 s，打完偏置 50° 6 s | `TacPlanner.java:40` | TAC-1 设计 |
| TAC 红外弹窗口 / 锥 / 间隔 | 85–800 m / 18° / 4 s | `TacPlanner.java:41` | TAC-1 |
| TAC 机炮 | ≤320 m、锥 6°、保持间隙 80 m、开炮间隙 25–150 m | `TacPlanner.java:42-44` | TAC-1 第 2 轮实测 |
| TAC 来弹 | 6 s 横切、4 s 干扰弹、地板 60 m / 4 s 预判 | `TacPlanner.java:37-39` | TAC-1 |
| TAC 弹量 | 雷达 4、红外 4、30 s 无目标补满 | `TacPilot.java:24-25` | 用户"只用虚空" |
| GA 巡航 | 55 m/s（拉开 80） | `GaPilot.java:34` `CRUISE` | **用户**"强行 55 m/s" |
| GA AGM | 250–600 m、锥 30°、间隔 1 s 双发、8 发 | `GaPlanner.java:57`、`GaPilot.java:30` | **用户**"600 m 打 AGM" |
| GA 火箭 / 机炮 | 200–400 m；火箭锥 4°、机炮锥 8° | `GaPlanner.java:59,62` | **用户**"400 m 打火箭和机炮" |
| GA 拉起 | 200 m；遮挡提前 100 m（300 m）侧转 75° | `GaPlanner.java:77` | **用户**"200 m 拉起""提前 100 m" |
| GA 俯冲 | 1500 m 起、≤35°、转入 ≤30°、盘旋 800 m / 450 m、换角 90° | `GaPlanner.java:58,79,89` | GA-1 / JH-2 |
| GA 打击面 | 50×20 m（长边沿进入方向），扫 1.2 s | `GaPlanner.java:76` | **用户**"不超过 50 m" |
| S-25O | 每轮 4、5 tick 一发、200–400 m | `GaPilot.java:32`、`GaPlanner.java:69` | **用户**"一次 4 发" |
| JDAM | 100 m 低空进场、600 m 拉起 45°、高 300 m 保底、每次 1 枚、1500 m 盘旋 | `GaPlanner.java:90-92,105` | **用户**"只需一颗" |
| 高阻弹 | 80 m 通场、6 颗、每 10 m、加速 +45 m/s、音爆 | `GaPlanner.java:93-94` | **用户**"一共 6 颗" |
| 集束弹 jh17-cbu（GA-8） | 走高阻弹同一套 80 m 加速通场；每轮 8 枚 500kg 集束罐（KG CLUSTER500）、间隔 20 m（一字约 160 m）；罐离机 30 tick 开罐（约 67 m 高），16 子弹/罐、落区约 20×20 m；投放时机按 `clusterImpact`（罐 NORMAL 阻力 30 tick + 中间子弹） | `GaPlanner` `CBU_STICK`/`CBU_STEP`/`BOMBLET_*`、`clusterImpact`；`GaWeapons.cluster` | **用户**"8 枚 500kg 一字"、选约 160 m、jh17-bomb 飞法 |
| 核弹 | 100 m 进场、拉起 30 m、投弹 90–135°、3 km / 90 s 后删船 | `GaPlanner.java:103`、`GaPilot.java:53` | **用户**"只有一发""投完消失" |
| GA 编队 | 1500 格内、≤4 架、航线/纵距 俯冲 20/250、高阻 30/120、JDAM 30/300、集结 ≤90 s、远离 3 km 30 s 退出 | `GaFlight.java:39,50` | **用户**"1500 格内同大类" |
| GA AGM 补弹 | 每 20 s 补 1、上限 8 | `GaAgmStock.java:11-12` | JH-2 |
| 直升机 机体 | 偏航 45°/s、角加速度 90°/s²、倾斜 30°、极速 65 | `HeliBody.java:13-17` | HA-1 |
| 直升机 AGM | 700–900 m、锥 10°、间隔 6 s… 16 发 | `HeliPlanner.java:43` | **用户**"700–900 m 发 AGM" |
| 直升机 机炮 | 60–600 m（悬停）/ 500 m（通场）、锥 2.5° | `HeliPlanner.java:41` | HA-1 |
| 直升机 防空 | 1.2 km、85–800 m、锥 18°、间隔 4 s、4 发 | `HeliPlanner.java:45` | **用户**"4 发近距空空" |
| AGGR-1 | 机炮 ≤250、防撞 <25、最小射程 85、红外 ≤800（机头 ≥0.95）、雷达 ≤2200（≥cos18°）、下一发 range/200×20 tick 夹 30–200、规避 ≤3 次 / 冷却 200 / 40–200 tick / 拉开 ≤300 | `CampaignFighterPress.java:29-58` | AGGR-1（用户可调 `MAX_EVADES`/`FLIGHT_SPEED`） |
| 战役实体化 | materialize 1800、virtualize 2400、live_limit 6、OVER_LIMIT 4、SPAWN_MIN_AIR 500 | `CampaignConfig.java:10-11`、`CampaignBodies.java:28` | 战役默认；**用户**不许调大来掩盖 |
| 来袭放弃 | 未播报卡 90 s、播报后虚拟 60 s、换入场方位每 30 s ≤2 次、栏位 30 s 重派 | `HeraldRules` | CZ-3 来袭 |
| R6 | 20 券 / 8 分钟 / 每人 1 架 / 每网 2 架、召唤点上空 300 m、ENGAGE 600 / AIR 3000 / LOCK 80、离场 4000 / 消失 2500 或 60 s | `GaSupport.java:39-41`、`SupportOrbit.java:10-52` | **用户** E1–E8、R6-4/5 |
| 王牌 | 眼镜蛇 125°、GAP 60、冷却 220（桶滚 120）、追尾 650、加力 37° 内 >250、速度旋钮 90 / 偏航 18 / 俯仰 10 | `AcePilot` | ACE 迭代 |
| 旋翼推力（11-05，整合 6009b9bf） | 玩家旋翼上限 `THRUST_VS_JET` 1.25→**2.0**×CC 喷口；AI 怠速 60%/25% × `LEGACY_SCALE`=1.25/2.0（实际 38%，绝对推力≈旧值 +1%） | `rotor/HeliRotorBlockEntity.java:45`、`ai/AiHeliRotor.java:19,46-47` | **用户**"螺旋桨推力有点小"；只影响 TAOV 驾驶/旧脑的直升机——HA-1 的 HeliPilot 是静态运动学摆位，不吃旋翼推力 |
| 持杆租约 | 5 s（100 tick） | `TaovPilotAuthority.java:24` | S0 |
| 游戏尺度 | 喷气机约 100 m/s、音速 100 m/s（**AI 速度未按此改**） | [TK-008](TK-008-game-scale-speeds.md) | 用户 10-30 |

## 7 测试地图（怎么跑、镜像、已知环境性失败）
全部 `cd <仓库根> && python3 tools/ai/<脚本>`（Linux 用 `/usr/bin/javac`；需要 node 的对拍用 `node`）。多数支持 `--old`/`--before`（旧代码必须失败）。
| 模块 | 测试 | 说明 |
|---|---|---|
| 战术战斗机 | `test_tac_planner.py` | Java↔机动台 `tac_planner` 块对拍 + 闭环 + 接线；变异 `FAR_MIN` 700 |
| 对地机规划 | `test_ga_planner.py` | Java↔`ga_planner` 块；变异 `AGM_MIN`、`LOFT_RANGE`、`NUKE_LEAD` 等 |
| 对地机集束弹 | `test_ga_cbu.py` | 常量钉 ClusterBombletKinematics/AIRBURST_TICKS；Java↔机动台 800 局面（含 36 次真实投放）；独立 Python 罐+子弹弹道；`ga_sim` 三场景闭环（每轮 8 枚、一字 ~160 m、目标在线内）；接线；7 变异体 |
| 对地机弹道 | `test_ga_aim.py` | 3000 局逐 tick 弹道；`--old` 必须失败 |
| 对地机编队 | `test_ga_flight.py` | Java↔`ga_flight` 块 + javac 规则 32 条 + 7 局闭环；变异 `LANE_BOMB` 30→32 |
| 对地机多轮 | `test_ga_multipass.py`、`test_ga_multipass_external.py`、`test_jh2_review.py` | JH-2；external 需 gradle 类路径文件 |
| 直升机 | `test_heli_planner.py`、`test_heli_aim.py`、`test_heli_ircm.py`、`test_heli_ircm_effect.py` | heli_aim 需 gradle 类路径（`tools/ai/heli_aim_checks.gradle`） |
| 战区战斗机 | `test_campaign_fighter_press.py`、`test_ai_close_guns.py`、`test_ai_friendly_fire.py`、`test_ai_feud.py`、`test_ai_legacy_restore.py` | AGGR-1 BEFORE 模型必须失败 + 10 变异体 |
| 导弹 | `test_ai_missile_fuze.py`、`test_ir_aam_hit.py`、`test_aam_air_only.py`（`--mutants`）、`test_ai_fox2_launch.py`、`test_ir_vehicle_capture.py` | |
| 王牌 | `test_campaign_ace.py` | 查看器 `tools/ai/ace_viewer.html` 常数对拍 |
| 战役接入 | `test_contest_front.py`、`test_campaign_nuke_mission.py`、`test_campaign_hull_claims.py`、`test_campaign_pool_guard.py`、`test_campaign_shell.py`、`test_taov_campaign_separation.py`、`test_cz3_incoming_herald.py`、`test_campaign_capture.py` | |
| R6 | `test_r6_wingman.py`、`test_r6_sim.py`（闭环：真实三套规划器 + HeliBody + GaSupport + AirSupportOps） | |
| 底座 | `test_taov_flight_model.py`、`test_taov_pilot_authority.py`、`test_ai_terrain_tickets.py`、`test_chunk_census.py` | |

- **镜像必须同步**：`tools/ai/tac_viewer.html` 里 `taov_flight_model`/`tac_planner`/`tac_sim`/`ga_planner`/`ga_sim`/`ga_flight`/`ga_flight_sim`/`heli_planner`/`heli_sim` 九块（`// BEGIN x` … `// END x`）是 Java 逐行镜像；改 `TacPlanner`/`GaPlanner`/`GaFlight`/`HeliPlanner`/`HeliBody` 任何常量或分支，同一提交改 JS，否则对拍 FAIL。`ace_viewer.html` 镜像 `AcePilot.pose`/`AceManeuver.LENGTH`。
- **已知环境性失败**（不是回归，对比基线时逐条相同即可）：写死 Windows JDK 路径的测试（`test_ds_learning_*`、`test_acm_r2_mounted_guns`）；缺 gradle 类路径文件（`test_air_strike_accuracy`、`test_heli_aim`、`test_ga_multipass_external`、`test_fab_umpk`、`test_strafe_fx`）；缺 fastutil 的城镇测试；缺 matplotlib（`test_ship_nav`）；`test_ship_ai_player` ext 协议契约 2 条旧失败；`test_taov_campaign_separation` `touch(ours=false)` 1 条；`test_ga_multipass` 旧规划器对比 1 条；挂钟门（`test_ground_nav` p99、`test_ground_tac`）并跑负载抖动，单独重跑。
- 基线结果见第 8 段。

## 8 基线（integrate-20261014@86e2a7a6，2026-11-05，本容器 Linux JDK、无 Gradle、完整历史）
只跑离线测试，未编译游戏 jar。53 个脚本：**41 过、12 不过**；12 个不过全部是环境或文本钉漂移，没有一条指向空中 AI 行为回归，但其中 2 条是真实的契约冲突（下表 ★）。
- 通过（括号内为项数）：tac_planner 60、ga_planner 202、heli_planner 68、campaign_fighter_press 118（含 BEFORE 9 项失败演示 + 10 变异体）、r6_wingman（全部 CONTRACT OK + 变异体）、r6_sim（9 个变异体按预期失败）、aam_air_only 96、ai_fox2_launch（含 08b16f981 旧码反例）、ir_vehicle_capture（含编译后变异体）、cz3_incoming_herald 55、campaign_ace 42、contest_front 17、ga_aim 29、ga_flight 28、jh2_review 10、heli_ircm_effect（47/47 变异）、ai_close_guns 24、ai_friendly_fire 10、ai_feud 7、ai_missile_fuze 11、ir_aam_hit 22、ai_terrain_tickets 22、campaign_hull_claims 17、campaign_nuke_mission 81、campaign_nuke 30、campaign_capture 113、campaign_arrival 17、campaign_intruders 18、campaign_dimension 34、contest_strike 21、aam_fire_gate 36、ai_aircraft_hp 14、ai_radar_evade、ai_rwr_sense、ai_ship_damage 15、taov_flight_model 12、taov_pilot_authority 15、chunk_census 29（SKIP 1）、munition_same_launcher 15、jar_ai_blueprint 70。
- 不过：
| 脚本 | 失败点 | 判断 |
|---|---|---|
| ★ `test_ai_legacy_restore` 35/2 | ①`launchLegacy` 不再等于 `8eb16ce7^` 原文；②`dumpDecoys(sl, ship, worldPosition);` 计数期望 5、实为 7 | ① GPT 11-05 AI FOX2 简化在 `launchLegacy` 里插了 `AiIrGuidance.arm`（`FighterAirPilot.java:1615`），与 TK-006"旧路径方法文本不改写"冲突，用户 11-05 方向在后——需 AI-LR1 owner/用户定是否更新钉子；② AGGR-1 新增两处 `dumpDecoys`（`:3044,3098`），语义仍"全部经 dumpDecoys"，是计数钉太死。AGGR-1 交付时本测试在浅克隆里缺 `8eb16ce7^` 跑不了，所以漏报 |
| `test_campaign_pool_guard` | 钉的整行 `if(u.hp<=0){…!CampaignBodies.discarding…}` 被 GV-5 插入 T72 分支拆成两行（`campaign/CampaignCombat.java:310-311`） | 语义仍在，文本漂移 |
| `test_campaign_shell` 61/1 | `shell` 0/1 校验移进 `key.matches(...)` 正则（`CampaignConfig.java:97,101`） | 语义仍在，文本漂移 |
| `test_campaign_threat_hud` | 发射架朝向（非空中 AI） | CZ-3 来袭卡已记为基线失败 |
| `test_taov_campaign_separation` 16/1 | `touch(ours=false)` | R6 卡已记为基线失败 |
| `test_heli_ircm` | 白名单 vs 固定基线 `b7c1eed4`：`工作经验/lessons/observer-weapon-cam.md` 被别的卡改过 | 正是"diff 固定基线"易碎点 |
| `test_ga_multipass` 40/1 | 旧/新规划器 2606 局面 67 个不同（盘旋分支外 7 个） | R6 卡已记为基线失败 |
| `test_ga_multipass_external`、`test_heli_aim`、`test_air_strike_accuracy` | 缺 `build/tasklogs/*-classpath.txt`（需 Gradle） | 环境 |
| `test_tactical` | 写死 `javac.exe` | 环境 |
| `test_r6_naming` | RCWS 英文名旧值 | 非空中 AI，R6-8 已记 |
- 复跑：`for t in <名单>; do python3 tools/ai/test_$t.py; done`，日志逐条与本表比对；新增失败才算回归。
- **AIR-1 后（`fix/air1-seated-player-pos`，基于 integrate@6009b9bf，2026-11-05）**：56 个脚本（上表 53 + `air1_seated_player`、`contest_hud`、`campaign_vehicles`、`original_rotors`）**45 过、11 不过**；`test_ai_legacy_restore` 37/37 转绿（决定 A）；其余 11 个失败点与上表逐条相同（`test_heli_ircm` 只是白名单检查报出的第一个文件换成 `ai/tac/TacDriver.java`，同一固定基线易碎点）。零新增失败。

## 9 未决 / 风险 / 待实机验证
### 9.1 本次交接发现的风险与矛盾（未改代码）
1. ~~座椅玩家的载具可能打不到~~ → **AIR-1 已修**（[卡](../../docs/ai/tasks/2026-11-05-air1-seated-player-pos.md)，编译/游戏待验；`roles` 补位同修）。原记录：`CampaignAiPilots.legalShip`/`legalPlayer` 用 `p.position()` 算到据点的距离（`campaign/CampaignAiPilots.java:122,130`）；座椅玩家的 `position()` 可达 2.8e7 船坞坐标（TK-004、HA-2 已证），距离判越界 → `GaSense.scan`（`ai/tac/GaSense.java:53`）、`HeliSense` 对空（`HeliSense.java:63`）、`ShipCampaignPolicy` 全部拒绝该船。HA-2 只给直升机打人路径加了 `legalHeliPlayer`（用 `CampaignIntel.playerPos`）。**未实测**：要看实机里控制区 jh17 是否对"坐在自己 VS 车/船上的玩家"开火；修法候选是 `legalShip` 改用 `CampaignIntel.playerPos(p)`（一行，需开卡并补替身）。
2. ~~★ `test_ai_legacy_restore` 两条失败~~ → **AIR-1 按用户决定 A 处理**（新钉只放行 AI FOX2 两处改动；诱饵按调用位置查）。原记录：TK-006 不变量"旧路径文本不改写"与用户 11-05"AI 不需要完整红外"冲突，需拍板后由 AI-LR1 owner 更新钉子；不要靠删断言过。
3. 文本钉易碎：`test_campaign_pool_guard`、`test_campaign_shell`、`test_heli_ircm`、`test_ai_legacy_restore` 计数——以后写测试按第 5 段末条。
4. 卡号撞名：两张都叫 CZ-3（10-28 区块普查、11-05 来袭提示）；引用时写全文件名。
5. 已作废的旧结论：ACE 卡"`DsNoxesSpar.rivals` 让 FV-80 与 -2 方互为敌"——FF-1 后只认 `AiFeud`；FV-80 对 noxes2 需 `/radar_ai feud`。
6. AGGR-1 台架是平面点质量模型；战区 noxes 是战役单位走**实体挂架**（`legacyVirtual`=false），它的红外弹走完整红外机制而不是 `AiIrGuidance`——台架里的命中/被命中数不代表游戏。
7. CZ-3 来袭：`live_limit`=6 长期被节点增援占满时，栏位机每约 2 分钟"排队→放弃"循环（只写日志）；是否调 `live_limit` 属服主配置，用户不许用调大来掩盖。
8. TAOV 假玩家视距票（CZ-3 区块普查方案 A）待用户拍板；`[ChunkCensus]` 数据未回收。
9. 任务简报里"TaovHelmBridge / 驾驶权租约"：空中 AI 实际走 `TaovAirFlightBridge` + `TaovPilotAuthority`；`TaovHelmBridge` 是舰船 `ai_helm` 版。

10. **耦合（GA-8 ↔ CLU-1，CLU-1 已落地）**：集束罐定高引信 HOB 只由诺顿瞄准器写弹上可选键 `cl_hob`（`bombsight/NordenHobStamp`）；AI/CCIP/红石投放不写，`ClusterHobFuze.opens` 在 hob≤0 时仍按 `TIMER_TICKS`=30 开罐、`eject(0)`=0 不外抛，所以 `GaPlanner.clusterImpact` 与 jh17-cbu 投放解算不变（`ClusterSubOps.AIRBURST_TICKS` 现引用 `ClusterHobFuze.TIMER_TICKS`，`test_ga_cbu` 已改为钉这个引用，55/0）。若以后要让 AI 用 HOB：`GaWeapons.cluster` 写 `cl_hob`，`p.burst` 改按开罐高度换算，子弹外抛速度 `eject` 计入落点，并同步机动台与 `test_ga_cbu`。

### 9.2 待编译 / 待实机（逐卡；本容器无 Gradle，全部"编译待验、游戏内待验"除非注明）
- TAC-1：第 4 段运行①–⑥（Grok）。
- ACE：验收 1–5；FV-80 舵面 `AiContraptions` 挂接是否被 ControlCraft 接受；眼镜蛇时机炮是否对准。
- GA-1～7：运行①–⑪；jh17 能否以约 70 m 半径拉完核弹筋斗；加速到 100 m/s、音爆观感。
- JH-1：第 4 段第 4 条 a–e；JH-2：`/radar_ai strike show` 每轮俯角与弹数。
- GF-1：第 4 段第 6 条 a–f（SEPARATE 来回切换频度）。
- HA-1：运行①–⑧（整段 static 的长期碰撞表现）；HA-2：地面/静止甲板/移动甲板/座椅四种站位的机炮与 AGM。
- HA-3/GA-B：真实池回调钩子、JDAM/BOMB/RK 偏投。
- CZ-1：游戏内 1–6（核弹支线、警报、15 s 倒计时）；CZ-2：日志不再有同一船号两条 `is real`；CZ-3 区块普查：4.3 的 1–4。
- MF-1 / IR-1 / GUN-1 / FF-1 / AIR-GND-1：各卡游戏内项。
- AGGR-1：编译 + 游戏内（距离一路缩短、<800 也发弹、第 4 发起不侧飞、`-D` 开关）。
- CZ-3 来袭：第 6 段 1–5。
- R6-0～8 + RW-1/3：`selftest <0-3> <iff>` PASS、电台/轮盘入口、绿名、油量提示、8 分钟离场。
- AIR-1：卡第 4 段第 5 条 a–e（坐进 VS 车/船/飞机后 jh17、舰船、rseji-aa 会打；补位按座椅驾驶的飞机给战斗机）。
- AI FOX2（GPT）：同一 NOXES 对敌机复测 `[ai-fox2-launch]`/`ir-flight`，热焰诱偏与翼尖 IRCM 生效。

## 回归保护
第 7 段全部；游戏内日志：`Ground-attack AI takes`、`Attack-helicopter AI takes`、`Campaign unit … flown by`、`no longer holds ship`、`[AiGun]`、`[ai-fox2-launch]`、`[ai-fox2-gate]`、`CZ-3 herald`、`[R6]`、`[ChunkCensus]`；命令 `/radar_ai pilot|tac show|strike show|heli show`、`/radar_support probe|selftest`。

## 复发记录
- 2026-10-25｜noxes 不发弹被删、FV-80 撞地｜AI-LR1 / ACE / TK-006
- 2026-10-27｜一船两单位｜CZ-2
- 2026-10-28｜jh17 落点 70 格｜JH-1
- 2026-10-29｜多轮打高 / 池复用串型号｜JH-2 / HA-3
- 2026-11-05｜战区 noxes 保持距离｜AGGR-1；来袭方位假｜CZ-3；AI FOX2 禁射回归｜特殊弹+FOX2
