# PL008-A0 空战测量：基准旁加 `-acm.csv`（空空弹发射/命中/击落、来袭/生还、交战时长）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（代码与测试已推送，游戏内未跑）
- 来源：策划卡 PL-008（`docs/ai/plans/PL-008-acm-brain-20261017.md`，提交 `3b665129`，未在本基线上）第 4 段 A0 行
- 执行：Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub、能用 JDK 17+ 跑 `python3 tools/ai/test_*.py`；`compileJava`/`reobfJar` 由 Grok 4.6 本机跑
- 审查：待用户指定（不是执行会话）；基线运行：Grok 4.6
- 基线：`integrate-20261014@e2e467dc`｜分支名：`acm-a0-metrics`
- 部署：本卡不部署；审查通过合整合线，随下一次部署后由 Grok 4.6 跑基线
- 相关技术卡：已查，无
- 不许碰：主 CSV 29 列（[EW-11](2026-10-15-ew11-ai-benchmark.md) 第 3 段 F）、`-w3.csv` 9 列；`ai/` 决策代码（并行任务在重写 `ai/acm`/`FighterAirPilot`）；协议、存档键、注册 ID

## 1 目标与玩家可见结果
只量不调：给 A1–A4 一个"旧大脑基线"。玩家看不到任何变化；跑 `/radar_bench run <场景>` 后，`<世界>/radaraddon/bench/` 下比原来多一份 `<场景>-<时间>-acm.csv`，`_SUMMARY.txt` 末尾多一组 `acm.*` 行。

## 2 已证事实（`e2e467dc`）
- AI 空空弹三条发射路径：`FighterAirPilot.launch` 直接生成 `BvrAirShot.FAR/CLOSE`（`ai/FighterAirPilot.java:1259-1315`）、非制导时先走 `DsFireGate.tryAirRack`（`:1253`，`deadlystrike/DsFireGate.java:126`）、只有制导弹才 `MissileGuidanceSystem.register`（`:1327`）——所以 register 漏掉非制导近弹，不能当统一发射点；三条路径都经过 `addFreshEntity` → `EntityJoinLevelEvent`。
- 发射船：`RackVsLaunch.stampShipVelocityBeforeSpawn` → `BreadMissileVsSafety.rememberLaunchContextAt` 在生成前写 `launch_ship`（`BreadMissileVsSafety.java:40,111-125`）；目标写在 `target_ship`。
- 损伤来源：`ShipDamageEvent.sourceEntityType` = 来源实体注册名（`combat/ShipDamageEvents.java` `typeOf`）；空空弹爆炸以弹本身为来源（`FarMissileexplodeProcedure.java:43`、`CloseMissileexplodeProcedure.java:43-48` → `TaovHeBlast.strike` → `AiCombatMass.onBurst`）；AI 机炮弹是 `createbigcannons:ap_autocannon/flak_autocannon`，带 `radaraddon_host_ship`（`ai/AiNoseGun.java:46-47,267`）；CIWS/RCWS hitscan 与沉没事件来源为空（`AiCombatMass.java:71,276-289`）。
- **发现（不在本卡修）**：AI 空空弹没有 owner、也没写 `radaraddon_host_ship`，`ShipDamageEvents.attackerShip` 只读这两个，所以空空弹伤害的 `attackerShipId` 多为 0，EW-11 主 CSV 会把它记成"未归属"。本卡的 `-acm.csv` 不依赖攻击船：按弹的实体类型 + `target_ship` + 消失时刻自己对号。要不要给空空弹补 `radaraddon_host_ship`（会改主 CSV 口径和 `DsLearnHits`）由用户定。
- 同拍同目标同攻击船同类损伤会被 `ShipDamageLedger` 合并，`type` 取第一条（`combat/ShipDamageLedger.java:29-35`）。

## 3 设计（已实现）
**新类（`bench/`，全部顶层类）**：纯类 `BenchAcmLaunch`（record）、`BenchAcmGate`（arm/disarm 开关 + 收件箱，同 `BenchShotCounter` 模式）、`BenchAcmWeapon`（按注册名分 AAM/GUN/OTHER）、`BenchAcmMissile`、`BenchAcmEvent`（record）、`BenchAcmTally`（每轮计数与对号）、`BenchAcmCsv`（锁定表头、行、汇总行）；游戏侧 `BenchAcmHooks`（实体进世界钩子与按 id 取弹）。

**钩子（全部在 bench/，不碰 `ai/`、`combat/`、`DsFireGate`、`MissileGuidanceSystem`）**：
- 发射：`BenchEvents.join`（`bench/BenchEvents.java:44-46`，`EntityJoinLevelEvent`，`LOWEST` 优先级、不收已取消）→ `BenchAcmHooks.onJoin`（`bench/BenchAcmHooks.java:26`）。第一行 `if (!BenchAcmGate.armed()) return;`；再按类名 `AamKind.isAamClassName` 过滤，才读 `launch_ship/target_ship`，交给 `BenchAcmGate.offer`（发射船已知且不是本轮基准船 → 丢）。不取消事件、不写 NBT。
- arm/disarm：`BenchRunner.tickSettle` 进 FIGHT 时 `BenchAcmGate.arm(liveIds)`（`BenchRunner.java:304`）；`writeRow` 第一步 `disarm`（`:404`）；每轮开始、会话结束 `clear`。
- FIGHT 每拍 `drainAcmLaunches()`（`:315`，收件箱空就返回；取走时弹已不在或发射船不是本轮基准船就丢，并在当拍取目标位置记发射距离）；每 5 拍 `sampleAcm(true)`（`:316`）：本轮船位置（按 id）、交战距离、对每枚在飞弹 `ActiveMissileIndex.resolve`（含逻辑弹）判消失/读 `target_ship`/来袭距离，最后 `step()` 按到达顺序结算排队的损伤与损失。
- 损伤/损失：`BenchRunner.onDamage/onLost` 原有转发旁边各加一行给 `acm`（`:164-165,178`）。
- 轮末 `writeAcmRow`（`:426` 调用，`:430` 起）：最后一次取件+采样（异常记堆栈后照写），`endRound()`，写一行；非 ABORT 轮进汇总。

**`-acm.csv` 表头（锁死，27 列）**：
```
scenario,round,seed,blueAamLaunched,redAamLaunched,blueAamHits,redAamHits,blueAamKills,redAamKills,blueAamFratricide,redAamFratricide,blueInboundEvents,redInboundEvents,blueInboundSurvived,redInboundSurvived,blueKilledByAam,redKilledByAam,blueKilledByGun,redKilledByGun,blueKilledByOther,redKilledByOther,blueFirstShotTick,redFirstShotTick,blueEngagementTicks,redEngagementTicks,blueMeanLaunchRange,redMeanLaunchRange
```
口径（`blue*` = 蓝队的数；FIGHT 内拍数）：
- `AamLaunched`：本队基准船打出的空空弹实体数（任一发射路径）。
- `AamHits`：至少伤到一条敌方基准船的本队弹枚数；`AamFratricide`：至少伤到一条己方基准船的本队弹枚数。
- 对号：空空弹类损伤（来源类型是本轮见过的弹类型或名字像空空弹）在下一次采样时对到"同类型、瞄着该船、已消失且消失拍与事件拍相差 ≤20 拍"的弹；其次是同一枚的后续伤害、瞄着别的船的弹、还没判消失的弹；对不上计 `acm.unmatchedAamDamage`（只在汇总）。
- `AamKills`：击落敌机且该机最后一次受伤（600 拍内、不含 SINK）来自本队空空弹。`KilledByAam/Gun/Other`：本队损失按最后一次受伤的武器大类（GUN = 注册名含 autocannon/bullet/machine_gun/machinegun/gatling/minigun；空来源、超 600 拍、无伤害 = Other）；同一船只算一次，`DELETED_BY_SHIPYARD` 不算。
- `InboundEvents`：敌弹的 `target_ship` 是本队某架、且采样时离它 ≤1500 格（每枚只算一次）；`InboundSurvived`：其中已消失、没伤到本队任何船、且被瞄的那架没在弹消失前先损失的；轮末还在飞的不算。
- `FirstShotTick`：本队第一枚弹的 FIGHT 拍数，无为 -1；`EngagementTicks`：本队有船与敌船 ≤3000 格的拍数（每 5 拍采样一次、每次加 5，两队通常相等）；`MeanLaunchRange`：发射点到目标船的平均距离（目标位置取于发射当拍；目标不是基准船则不计），无为 -1。
- 汇总：`acm.csv`、`acm.writeError`（有才写）、`acm.n`、每列 `.mean/.stddev/.n`（有效轮；-1 不进均值）、`acm.pooled.{blue,red}{AamLaunched,InboundEvents,HitRate,SurvivalRate,AamPerKill}`、`acm.unmatchedAamDamage`。

**明确不做**：不改 AI、不改主 CSV/W3 CSV、不给空空弹补攻击船、不量"弹种别命中率"（A2 再加列需新卡）。

## 4 验收（不许删改）
1. `python3 tools/ai/test_bench_acm.py`：编译真实 bench 纯类 + ACM 纯类跑 Harness（表头逐字、gate 只在 arm 时收且只收基准船、FIGHT 外不计、来袭 ≤1500 只算一次、消失未命中 = 生还/命中 = 不生还/目标先损失 = 不生还/轮末在飞 = 不生还、按武器分击落、误伤、交战距离、发射距离、CSV 行与汇总行）；用桩编译真实 `BenchAcmHooks` + 真实 `AamKind` 跑 HookHarness；用桩编译真实 `BenchRunner`；五处变异各自失败。
2. `python3 tools/ai/test_bench.py` 原样通过（主 29 列、W3 不变）；`python3 tools/ai/workspace.py check` PASS。
3. `git diff e2e467dc --stat -- src/main/java/com/yourname/radaraddon/ai src/main/java/com/yourname/radaraddon/combat src/main/java/com/yourname/radaraddon/deadlystrike` 为空。
4. Grok 4.6 本机 `compileJava --offline`、`reobfJar --offline`（sealCores）输出末几行。
5. 游戏内（部署后，Grok 4.6）：见第 6 段"基线步骤"。

## 5 自检
- [x] 已推送：见第 6 段
- [ ] 编译通过（Grok 4.6 本机）——仅桩编译通过
- [x] 测试：test_bench_acm 63 + 9 + 13 源码检查 + 5 变异；test_bench 93 + 11
- [x] 无吞异常（轮末采样异常 `LOGGER.warn` 带堆栈）；新静态状态 `BenchAcmGate` 在每轮开始/会话结束/停服（经 `finishSession`）清空
- [x] 协议 / 存档键 / 注册 ID：未改

## 6 结果
- 提交：`52f5b73c`（分支 `acm-a0-metrics`，已推送）。
- 编译：仅在测试里对桩编译通过；真实 Forge 编译待 Grok 4.6。运行：未跑。
- 基线步骤（Grok 4.6，部署后）：
  1. 场景单位还是 `unset`：先 `/radar_bench units` 选 2 种带本模组空空弹的 TAOV 战斗机，写进 `s1_2v2_fighter.properties` 的 `blue.units/red.units`（另一张卡或用户定，合线重部署）。
  2. 单人存档进 `radaraddon:arena_sea`，站在场景中心 512 格内，无竞技场比赛。
  3. `/radar_bench probe <A> <B>`：看 `-acm.csv` 一行里 `blueAamLaunched+redAamLaunched > 0`；为 0 说明钩子没抓到发射（贴 `latest.log` 与 `status` 输出），停。
  4. `/radar_bench run s1_2v2_fighter 20 1001`（旧大脑基线），跑完交主 CSV、`-acm.csv`、`_SUMMARY.txt` 路径与 `acm.*` 行；ABORT 超过 2 轮逐轮写原因。
  5. 核对：`acm.unmatchedAamDamage` 远小于 `Σ AamHits`；若主 CSV 里空空弹造成的击落大量落在 `unattributedKills`，与第 2 段"发现"一致，记下即可。

## 7 风险与未知
- 发射钩子按类名认空空弹（`AamKind.isAamClassName`）；新大脑若改用别的实体类发射，需要扩这里。
- 损伤合并时类型取第一条：同拍同攻击船同目标的弹+炮会被记成先到的那种（攻击船多为 0 时更易合并）；影响击落分类，不影响发射计数。
- 交战/来袭按 5 拍采样，1500 格内停留不足 5 拍的高速弹可能漏计来袭。
- `ActiveMissileIndex.resolve` 对逻辑弹（MunitionRuntime）返回逻辑实体；若某类弹被移出世界又不在运行时里，会被当作"已消失"。

## 8 审查结论（审查者填）
