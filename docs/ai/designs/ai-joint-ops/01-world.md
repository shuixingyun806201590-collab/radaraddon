# 01 战场与单位

## 1 单位有哪几种（按"谁在开、谁在打"分）
| 类型 | 开船/开飞机 | 开火 | 你能改什么 |
|---|---|---|---|
| **AI 飞机 · 脑方块路线** | 我们的 `FighterAirPilot`，通过脑方块 `radaraddon:bvr_air_brain` 每拍接管 TAOV 的 `ai_flight`（静音 `ai_air`，写 `setManual(false)`、理想速度、目标方向，`compat/taov/TaovAirFlightBridge.java:49-63, 82-132`） | 机炮、近/远距弹、AGM、小航弹、尾炮、干扰弹 | 脑方块里的 V1 程序 `prog`、策略 `pol`、CFG 节点；V2 脑资产 |
| **AI 飞机 · 幽灵路线** | 没有脑方块、但机上有我们的 `far_missile`/`close_missile`/`tracking_radar`/`*aesa*`/`heli_rotor` 之一，`BvrAirGhost` 挂上同一个驾驶员（`ai/BvrAirGhost.java:57-75`、`BvrAirFitScan.java:20-43`） | 同上 | 只能靠蓝图名字选默认程序，没有 `prog` |
| **TAOV AI 水面船** | TAOV（`ai_helm`、`naval_navigator`、`ai_manager`） | 我们的船脑：每 10 拍对最近合法目标把允许的挂架按 `salvo` 打出去（`deadlystrike/DsShipBrain.java:84-121`） | 策略 `pol`（难度预设）、挂架、雷达 |
| **导弹驱逐舰 `xgetl`** | TAOV | `AiMissileShip` 专用：3 发虚拟弹、30 秒冷却、烟幕（`ai/AiMissileShip.java:49-60`） | 几乎不能改；PL-006 J2 退役它 |
| 玩家工坊编程船 | 玩家 | 船脑同上（`DsPolicyStore.hasOverride`） | — |

飞机的"机体"也由 TAOV 定义：`looksLikeAircraft` = AI 网络里有 `ai_air` 或 `CruiserBlockEntity`（`arena/TaovAiBridge.java:328-350`）。

## 2 武器：AI 认 kind，不认名字
挂架种类号在 `LaserPodRackScan.java:187-232`（名字 `:241-285`）。AI 侧的识别表：
| 用途 | kind | AI 识别（`deadlystrike/DsWeaponSlot.java`） | 谁会用 |
|---|---|---|---|
| 近距空空 | 13、16 | `closeAam()` | 飞机 |
| 远/中距空空 | 14、17、20 | `farAam()`；舰队弹 AIM-54/AIM-260/R-37M 映射到 17 | 飞机 |
| AGM | 7、8、9、18、19 | `agm()` | 飞机（要光学锁）、船 |
| 小航弹 | 44 | `littleBomb()` | 飞机（唯一会投的炸弹） |
| 铁炸弹 | 22–27 | 无 | 只有船脑泛用路径 |
| JDAM/激光/滑翔/电视 | 3、4、0、30、33 | 无 | 同上（飞机不投） |
| 巡航/反舰 | 5、28；Harpoon/Oniks/Termit/ESSM/SM6 映射到 5（`fleet/FleetRound.java:36`） | 无 | 船泛用路径 |
| 反辐射 | 15；LD-10/Kh-58/Kh-31P 映射到 15 | 无 | 船泛用路径（无"源在辐射"判断） |
| SAM/VLS | 10、11、12、21 | `samLike()` | 船对空 |
| 空投水雷 | 36–38 | 当铁炸弹 | 船泛用路径；飞机无 |
| 舰用水雷导轨 | 1（MK62） | 无 | 船泛用路径 |
| 鱼雷管 | 方块，不是挂架 | 无 | **没有 AI 触发**（只有红石/ticker，`torpedo/TorpedoOps.java:135-196`） |
| 干扰弹 | 34 | 扫描时丢弃 | `dumpChaff` 走 `CountermeasureLauncherOps`（`FighterAirPilot.java:1644-1677`） |

**虚拟弹**（没挂架也能发）：FOX2/FOX3 6+2 发、AGM、小航弹、直升机导弹 16 发（`FighterAirPilot.java:97-107, 1251-1301`、`DsFireGate.java:235-262, 326-344`、`ai/AiHeliAgm.java:30-35`）。这是旧兜底，**新设计不许依赖**（[边界约定](../../BOUNDARIES.md)："武器与弹药以蓝图挂架事实为准"）；V2 动作走 `tryAirRackExact/tryAgmMounted/tryLittleBomb`，只认真挂架（`FighterAirPilot.java:3032-3053`）。

## 3 感知：AI 知道什么
- **目标**：最近的合法船，每 20 拍重选；空中目标 800 格内，地面在 BVR 扫描距离（2500）内；IFF 友军、TAOV 同盟、干扰中的目标不合法（`FighterAirPilot.java:2941-2959, 2994-3003`；`ai/AiMissileTargeting.java:167-176`）。船脑用 `pickBvrShip(min,max)`，不要求雷达真的照到（`DsShipBrain.java:84`）。
- **被锁 / 来袭**：`fcLock`（火控照射，走 RWR 同款）、`inbound`（来袭导弹，640 格内）（`deadlystrike/DsAirSense.java:22-70`）。
- **RWR**：`ai/AiRwrSense.sense` 每 10 拍采一次，给种类（搜索/火控）、八扇区、是否定位、距离档；只在被锁时给精确源（`AiRwrSense.java:54-72`）。它已进 V2 快照的 `rwr*` 五个字段，**但没有任何脚本节点能读**。
- **AI 发出的锁定**会进 `SensorIlluminateIndex`，玩家 RWR 看得见（`ai/AiLockWarnServer.java:28-49`）。
- **队友**：只知道"这个目标有几架在追"（`TargetReservations.holders`），不知道队友在哪、打谁、是否被咬。

## 4 红线（审查按阻断处理）
- AI 对雷达辐射源的认知只能走玩家同款告警采样；**禁止**读 `RadiatingEmitterIndex`、`RadarRegistry`、导弹目标 NBT 等全知表做目标选择（[边界约定](../../BOUNDARIES.md)「AI 感知公平」，守卫脚本 `tools/ai/check_ai_sense_guard.py`）。
- 武器弹药以挂架为准，不凭空生成。
- 船坞坐标（约 2.8e7）不当世界坐标用；鱼雷/反舰命中船体先经 `BlastWorldPoint.worldOrNull`（[TK-001](../../../../工作经验/tech/TK-001-vs-shipyard-blast.md)）。
- EventBus/Screen/tick/网络用到的数据类型是顶层类（根 AGENTS）。

## 5 雷达与导弹的硬要求（驱逐舰设计必读）
- 半主动空空/舰空弹要有本舰跟踪雷达持续照射，否则导弹 `LOST` 转弹道（`MissileGuidanceSystem.java:749-790`、`AamSeekerLogic.java:352-361`）。所以防空驱逐舰最少要：搜索雷达 + 跟踪雷达 + 装填的 SAM 挂架或军火核心。
- AI 船的雷达靠 `SensorAiLease` 每 100 拍续租才在没玩家时继续转（`radar/SensorAiLease.java:15-61`）；船脑每拍续（`DsShipBrain.java:65`）。
- 被反辐射弹盯上时 AI 船会关雷达再开（W5，`ai/AiRadarEvade.java:26-123`）；只对 TAOV AI 船生效。
- 舰队发射器的目标来自 `DsLaunchContext` 在实体生成时盖的 `ai_target_ship/target_ship`（`deadlystrike/DsLaunchContext.java:29-47`、`DsServerTick.java:25-31`）；开盖延迟（VLS 12–36 拍）的发射器会在这个作用域之外生成，目标可能丢（代码推断，未实测，`fleet/FleetLauncherKind.java:5-25`）。
