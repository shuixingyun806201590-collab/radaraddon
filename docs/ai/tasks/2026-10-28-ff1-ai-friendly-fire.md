# FF-1 AI 飞机打自己人：同队 noxes 不再按蓝图名互判为敌

- 状态：待审（编译通过（改动文件）；替身测试通过；游戏待验）
- 来源：紧急 bug（用户 10-28："而且莫名奇妙ai飞机会打自己人"，截图："诺克斯FOX-2战斗机 / 海盗" 与 "诺克斯FOX-3战斗机 / 海盗" 同属海盗，FOX-3 血条掉了一截）
- 执行：Claude Opus 5.5（本会话）；允许替代：无
- 准入：能推送 GitHub、能跑 `tools/ai` 替身测试
- 审查：GPT 或 Claude Fable（不是本会话）；专责验收：无
- 基线：`integrate-20261014@45268d2a`｜分支：`fix/ai-friendly-fire`（只推这个分支；不合整合线、不动 main、不开 PR、不部署，用户等履带做完统一合线）
- 部署：本卡不部署。协议、存档键、注册 ID、SavedData、mixin 列表不变；只改服务端判断
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（不变量："让两艘同队 AI 互打只经 AiFeud，不写死蓝图名对手"）；前序 [AI-LR1](2026-10-25-ai-legacy-restore.md)、[王牌](2026-10-25-campaign-ace.md)
- 不许碰：TAOV 自身选敌（`nativeTargets`/targeter）、`isLegalBvr` 的判定、实体武器路径、战役单位行为

## 1 目标与玩家可见结果
- 同一 TAOV 队（海盗等）/同 IFF 的 AI 飞机不再互相选为目标、开炮或发弹；对别队、玩家载具照常交战；`/radar_ai feud` 指定的一对照常互打。

## 2 已证事实
**选敌/开火路径与敌我依据（逐条核对）**
| 路径 | 敌我依据 | 结论 |
|---|---|---|
| `FighterAirPilot.pickNearestGun`（图路径，noxes 默认，机炮+虚空导弹目标） | `rival = DsNoxesSpar.rivals`；`!rival && (IffRegistry.isFriend ‖ TaovAllyIff.isSameTeamOrAlly)` 才跳过；**rival 排在所有接触之前** | **根因** |
| `composedHostile`/`composedLegal`/`surfaceLegal`、`AcmSense.hostile`、`AiNoseGun.allyOnLine`、`DsGunWindow.ally` | 同式 `rivals ‖ !(友军 ‖ 同队)` | 跟着根因 |
| `FighterAirPilot.pick`/`still`、`BvrAirPilot`、`TacSense`（TAC）、`HeliSense`、`GaSense`、`AiMissileShip`、`DsShipBrain` | `AiMissileTargeting.stillLegalBvr/isLegalBvr`：feud→敌；IFF、同队、TAOV `faction` 相同→拒 | 正确 |
| 图路径发射 `launch`→`launchLegacy`（虚空）/`tryAirRackExact`（实体） | 不再核对目标合法性，打 `targetShipId` | 放大根因（选错即打） |
| `DsGunWindow.sharedEnemy` | 只问"发布者是不是友机"，不问"它的目标是不是我的友军" | 次要缺口（feud 外溢） |
| 战役单位 | `CampaignBodies.permits`：只打 focus 玩家载具 | 无关 |
| TAOV 原生 ai_air（`MixinTaovAirTargeter`） | 战役→`nativeTargets`；竞技场→`ArenaAiTargeting`；否则 TAOV 自身（不打同队） | 无关 |
| 受击/伤害 | `ShipDamageEvents` 只进击杀播报、战役记功 | 无"打伤我即敌"机制 |
| feud | 按船 id，换蓝图即结束（`AiFeud.endReason`），仅指令开启 | 非本次来源 |

- 旧 `DsNoxesSpar.rivals(String,String)`：FOX2 对任何非 FOX2、BVR(FOX3) 对任何非 BVR、noxes 对 noxes2、同型 "-2" 对不带都算对手。`noxes-FOX2` vs `noxes-FOX3`：`fox2(a) && !fox2(b)` → true，越过同队 IFF。替身复现：6 型同队 30 个异型组合全是对手（第 5 段）。
- 该规则来自早期 `/cai spawn` noxes 对打试验；10-25 AI-LR1 恢复 10-23 基线时留下，TK-006 的不变量已规定只经 AiFeud。

## 3 设计（已实现）
- `deadlystrike/DsNoxesSpar.rivals(ServerLevel,a,b)`：只返回 `AiFeud.active(a,b)`；删 `rivals(String,String)`。蓝图识别（`fox2`/`bvr`/`two`/`named`/`label`，接触分类、挂载、`aroundFox2/Bvr`）不变。
- `deadlystrike/DsGunWindow.sharedEnemy`：友机目标 `tgt == me` 或 `ally(me,tgt)`（同队/友军且非 feud）时不采用。
- 明确不做：不改 TAOV 选敌、`isLegalBvr`、各闸门的写法；不在发射处再加一次合法性检查（选敌已正确，改发射路径会触碰 AI-LR1 逐字保护的旧原文）。

## 4 验收（不许删改）
- 4.1 `python tools/ai/test_ai_friendly_fire.py` 全过：真实 `DsNoxesSpar`/`DsGunWindow`/`AiFeud` 在世界桩上——截图那对（海盗 FOX-2 / FOX-3）双向不敌对；6 型同队全部组合不敌对；对另一队 6 型、无队载具仍敌对；feud 那一对双向敌对、旁观同队不受影响、清除后恢复；`sharedEnemy` 不把 feud 对象/自己分享给同队，真实敌人照常分享。
- 4.2 同一测试 `--base 45268d2a`（修前）FAIL。
- 4.3 回归：`test_ai_feud`、`test_campaign_ace`、`test_ai_legacy_restore`、`test_campaign_capture`、`test_tac_planner`、`test_heli_planner`、`test_taov_campaign_separation`、`test_acm_integration`/`a1a2`/`a3a4`、`test_bench_acm` 照过。
- 4.4 游戏内（部署后）：
  1. `/cai spawn default noxes-FOX2`、`noxes-FOX3`、`noxes` 各一架（同队），附近飞 5 分钟：互不开炮、不发弹，血量不掉。
  2. 再刷别队 AI 或玩家开飞机靠近：它们照常锁定、开炮、发弹。
  3. `/radar_ai feud near noxes-FOX2 noxes-FOX3 1500 60`：60 秒内只这对互打，旁边 noxes 不参与；到期停。

## 5 自检
- [x] 推送：`fix/ai-friendly-fire`（提交号见第 6 段）；未合整合线、未部署
- [x] 编译：临时 ForgeGradle 6 工程（Forge 1.20.1-47.2.0、official 映射；Maven Central 首次 429 限流，第 2 次重试取到 compileClasspath），`javac -sourcepath src/main/java` 编 `DsNoxesSpar`、`DsGunWindow`：**两文件 0 错误**；其余 1142 个错误全在其他文件（本机无 `libs/` 的 VS/TAOV/CBC jar）。反证：两处改动行故意写错均被报出。完整 `reobfJar`/`sealCores` 未跑（无 libs、按卡不部署）
- [x] 测试：`test_ai_friendly_fire` PASS 10（运行时 77/77）；`--base 45268d2a` FAIL 4（运行时 42/77）；只换回旧 `DsGunWindow` 时 FAIL 2（sharedEnemy 3 条）
- [x] 回归：`test_ai_feud` 7、`test_campaign_ace` 42、`test_ai_legacy_restore` 37、`test_campaign_capture` 113、`test_tac_planner` 60、`test_heli_planner` 68、`test_taov_campaign_separation` 17、`test_acm_integration`/`a1a2`/`a3a4` ok、`test_bench_acm` SOURCE PASS 14、`test_tactical` 43、`test_ds_learning_b2_link`、`test_acm_r2_decoys` 3（后三个写死 Windows JDK，本机用临时 javac.exe 链接跑）。`test_acm_r2_mounted_guns`（11 错）/`test_acm_r3_joint_tasks`（1 错）桩编译失败，基线上错误逐条相同（桩缺 `GunPodCbc`/`fleet` 包），与本卡无关
- [x] 无吞异常；无新静态状态
- [x] 协议 / 存档键 / 注册 ID / SavedData：未改
- [x] 不违反 TK-006 不变量（本卡正是把遗留的名字规则按该不变量删掉）

## 6 结果
- 编译通过（改动文件）；替身测试通过；**游戏未验**（按用户要求不部署）。
- 提交：`aa45f119`（修复+测试+文档），后续提交补编译结果。

## 7 风险与未知
- 用户若还想看"noxes 同机体对打"试验，改用 `/radar_ai feud near …`（默认 5 分钟，需 OP 2）。
- feud 按船 id；TAOV 池化后同蓝图复用同一 id 时 feud 不会因"换蓝图"结束，只会到期或卸载结束（仅指令开启后才有，本次截图不涉及）。
- `AiMissileTargeting.isLegal`（`AIMissileBlockEntity` 导弹船自寻）只用 `isAlly`（雇佣友军），对野生同队不拒；不是飞机路径，本卡未改，留观察。

## 8 审查结论
（审查者填）
