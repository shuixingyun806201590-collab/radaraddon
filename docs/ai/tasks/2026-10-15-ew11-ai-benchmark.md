# EW-11 AI 对战基准入口 + 场景 1

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**已合整合线** `integrate-20261014@c75a74f`（2026-10-16 Opus 代码审查通过 `6f78756`）；B1 等用户用 `/radar_bench units` 选场景 1 单位后再部署跑
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #11；正式化旧卡 [G6](archive/2026-10-14-cr-g6-ai-benchmark.md) 的第 0 步与场景 1；[PL-004](../plans/PL-004-ai-strike-20261015.md) W3 在本卡第 0 步上加场景
- 执行：Grok 4.7 / xhigh（本机）（用户 2026-10-16：无 Sonnet/Haiku，改由 Grok）；允许替代：无
- 准入：执行者能推送 GitHub、能在检出根目录用 JDK 17 跑 `python3 tools/ai/test_*.py`；`compileJava --offline` / `reobfJar --offline`（含 sealCores）执行者在本机 `D:/5` 自己跑，输出贴第 6 段。做不到不许接
- 审查：Claude Opus 5.5 / 高；不是本卡规格作者，也不是执行会话；专责验收：无
- 实测：用户；Grok 4.6 整理 CSV 与日志
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew11-ai-benchmark`
- 部署：本卡不部署；审查通过合整合线，随下一次 EW-02 式部署后再做第 4 段 B
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无 AI/对战相关技术卡；经验读 [运行边界](../../../工作经验/lessons/runtime-boundaries.md)
- 不许碰：**只量不调**。`ai/` 整个包（含 `TacticalConfig`、`FighterAirPilot`、`BvrAirGhost`、`AiMissileTargeting`）、`deadlystrike/DsShipBrain`、`AiCombatMass` 数值只读；C8 的 `combat/` 只订阅事件不改；竞技场 `ArenaRoom`/`ArenaTeamRegistry`/`ArenaOps` 的状态不改；`TaovAiBridge`、`StrikeInterceptOps` 只调用不改；协议、存档键、注册 ID 不改。基准代码**不许引用 C9 的类**（`Tactical*`、`TargetReservations`、`TeamContactTable`、`WingReassign`、`ShipBrainCursor`），好让同一份基准在"去掉 C9"的对照树上也能编译

## 1 目标与玩家可见结果
一条命令在竞技场维度把一组固定场景跑 N 轮，每轮自动布船、开打、计分、清场，结果写成 CSV。作为以后任何 AI 改动（C9、C10 返修、PL-004 任务包）唯一的效果依据。**只量，不调任何 AI 参数。**

**C9 合 main 以此为门槛**：C9（战术层，提交 `b9b4ce0`）合进 main 之前，必须用本卡场景 1 跑出"C9 开"和"C9 关"两组各 20 轮的数字；C9 开不比 C9 关差才合（[C9 卡](archive/2026-10-14-cr-c9-tactical-ai.md)验收原文："指标没有改善就不合并"）。判定由用户和 C9 的审查者做，本卡只交数字。

看得见：`/radar_bench run s1_2v2_fighter` 后，竞技场里自动出现 2 对 2 的 AI 战斗机开打，一轮结束自动清场下一轮；跑完 `logs/radar_bench/` 下有一份 CSV 和一份汇总。

## 2 已证事实（`integrate-20261014@b1008b4`）
- 没有基准命令：全部命令里没有 `radar_bench`。整合线 `75ba113`"keep both diag commands"保留的两条诊断命令是 `/radardiag pack|profile|irtrace`（`diag/RadarDiagCommands.java:24-31`）和 `/radar_diag shipdamage <id>`（`:32-36`，读 `ShipDamageLedger.describe`，`combat/ShipDamageLedger.java:121`）。C9 卡里写的 `/radar_diag ai` 不存在。
- C8 事件：`ShipDamageEvent` 字段 `level/targetShipId/attackerShipId/attackerPlayer/sourceEntityType/kind/amount/gameTime`（`combat/ShipDamageEvent.java:9-16`）；`ShipLostEvent` 字段 `targetShipId/reason/attackerShipId/gameTime`（`combat/ShipLostEvent.java:8-12`）。`kind` ∈ `BLOCKS/MASS_FRACTION/SINK`（`ShipDamageKind.java:4-8`）；`reason` ∈ `UNKNOWN/DISCARDED/DELETED_BY_SHIPYARD/SUNK`（`ShipLostReason.java:4-8`）。
- 事件在每个维度 tick 末统一发出（`combat/ShipDamageEvents.java:68-98`），同 tick 同目标同攻击者同类已合并。发出点：TAOV AI 船质量扣减 `AiCombatMass.java:299`（MASS_FRACTION）、沉没 `:71`（SINK）、丢弃 `:98`；方块破坏 `WeaponDestructionService.java:393`（BLOCKS）；删船 `VS2ShipOps.java:71`（lost）。
- C8 和 C9 是两个提交：`85e7179`（C8：combat/ 全套）→ `b9b4ce0`（C9：`ai/Tactical*` 等 + `DsShipBrain` + 少量 `ShipDamageLedger`/`AiCombatMass`/新 `ShipDamageFraction`）→ `2deb661`；`75ba113` 一起合进整合线。`origin/main` 不含它们。
- 敌我：C9 取队伍 `TacticalWing.team`——竞技场比赛进行中用竞技场席位，否则用 `IffRegistry` 码，都没有就用船 id（`ai/TacticalWing.java:26-42`）。竞技场是否在比赛 `ArenaTeamRegistry.isActive()`（`arena/ArenaTeamRegistry.java:35`）。`IffRegistry.set(level,shipId,code)`，`code=0` 清除（`IffRegistry.java:30-39`）；两船同非零码即友军（`:49-55`）；它只在内存里。
- 空战脑：TAOV 的 `ai_air` 飞机没带本模组脑方块时，由 `BvrAirGhost` 挂上同一套 `FighterAirPilot`，条件是"没有脑方块且有本模组武器"（`ai/BvrAirGhost.java:34-56,58-75`）；`BvrAirGhost.isPiloted(shipId)` 公开只读（`:30`）。带脑方块的船走 `FighterAirBrainBlockEntity`（`block/entity/FighterAirBrainBlockEntity.java:19`）。
- 生成 AI 飞机的现成路径（战区拦截）：从 `AIVehicleUnitList` 的几个类别筛出飞机单位（`strike/StrikeInterceptOps.java:459-480`），填黑板（`team`、`isFriendly=false`、`isInBattle=true`、`maxTime=-1`，`:494-509`），`TaovAISpawningUtils.spawnVehicleFromUnit(unit,pos,level,bb)`（`:417`）；用前先查 `ModList.isLoaded("taov_core")`（`:544-548`）。导弹机按名字含 `krwqm`/`noxes` 区分（`:483-492`）。
- 竞技场工具：`TaovAiBridge.forceTeleportTo(level,id,pos,rot)`（`arena/TaovAiBridge.java:270`）、`setShipStatic`（`:312`）、`looksLikeAircraft`（`:328`）、`release` 回收回池（`:431`）。竞技场维度 `radaraddon:arena_sea`（`arena/ArenaConfig.java:32`），水面约 107（`:12`），两队间距 2000（`:10`），开战后静止保护 100 tick（`:45`）。
- MSPT：现有写法有两种——`ServerTickEvent` START/END 取 `nanoTime`，只量事件区间、不是整拍（`munition/runtime/MunitionServerTiming.java:9,15-22`）；`server.getAverageTickTime()`（如 `destruction/DestructionDiagnostics.java:17`）。
- 同一目标被几架同时追：`FighterAirPilot` 没有公开的"当前目标"读取方法（`ai/FighterAirPilot.java` 公开方法只有 `tick/onRemoved/save/load`，`:267,3797,3809,3830`）；`TargetReservations.holders`（`ai/TargetReservations.java:53`）只反映 C9 预约，C9 关时不存在。所以本卡**不量**这一项（见第 7 段）。
- 构建身份：EW-01 会把 `radaraddon/build.properties` 打进 jar（[EW-01](2026-10-15-ew01-identity-formal.md) 第 3 段 A），整合线上还没有——本卡读资源文件，不依赖 EW-01 的类。

## 3 设计（定死）
新包 `com.yourname.radaraddon.bench`，全部顶层类。纯 Java 类不 import `net.minecraft`/`net.minecraftforge`/`com.verr1`。

**A. 场景文件（W3 在这里加场景；W3 的舰船目标需要另加生成路径，见第 7 段更正）**
- 放 `src/main/resources/radaraddon/bench/<id>.properties`，随 jar 走、进版本库。用 `java.util.Properties` 读（纯 JDK，好测）。
- 键：
  ```
  id=s1_2v2_fighter
  version=1
  dimension=radaraddon:arena_sea
  durationTicks=4800          # 一轮最长 4 分钟
  settleTicks=100             # 生成后静止
  rounds=20
  seedBase=1001               # 第 i 轮 seed = seedBase + i
  jitterPos=40                # 每船水平随机偏移 ±40 格
  jitterHeadingDeg=10
  blue.team=radaraddon_bench_blue
  blue.iff=101
  blue.origin=0,200,-1000
  blue.headingDeg=0           # 0 = 朝 +Z
  blue.spacing=80,0,0         # 同队第 n 架 = origin + n*spacing
  blue.units=<单位A>*2         # namespace:name*数量；多种用 ; 分隔
  blue.static=false           # 舰船目标（W3）可设 true，全程静止
  red.team=radaraddon_bench_red
  red.iff=202
  red.origin=0,200,1000
  red.headingDeg=180
  red.spacing=80,0,0
  red.units=<单位B>*2
  red.static=false
  ```
- 纯类 `BenchScenario.parse(Properties)` → 顶层 record；缺键、数量 ≤0、单位名不是 `ns:name`、两队 iff 相同 → `IllegalArgumentException`（消息写哪个键）。`BenchUnitSpec` 顶层 record `(String unit,int count)`。

**B. 场景 1 定义（`s1_2v2_fighter`）**
- 2 对 2 战斗机，机炮 + 近距红外（沿用旧 G6 场景 1）。蓝红双方各 2 架，**单位名由用户定**（第 4 段 B1 先用 `/radar_bench units` 列出），双方同型或指定异型都写进文件；文件里单位名未定时 `run` 直接拒绝。
- 位置：竞技场维度，蓝队 (0,200,-1000) 朝 +Z，红队 (0,200,+1000) 朝 −Z，僚机横向 80 格；每轮按 seed 加 ±40 格、±10° 抖动。高度 200（水面上约 93 格）。
- 时长：生成后静止 100 tick，然后最长 4800 tick（4 分钟），一方全灭提前结束。
- 轮数：一次 20 轮（seed 1001–1020）。同一个 jar 再跑一次 10 轮（`seedBase=2001`）看波动。

**C. 命令 `/radar_bench`**
- `run <scenario> [rounds] [seedBase]`（权限 3）；`stop`（权限 3，清场后写汇总，结束原因 ABORT）；`status`（权限 2：第几轮、阶段、双方存活、当前计数）；`units`（权限 2：列出可用 TAOV 飞机单位 `ns:name`，标出导弹机）；`probe <单位A> <单位B>`（权限 3：1 对 1 跑 1 轮 60 秒，场景 id 记 `probe`，用来确认两队真的会互打）。
- `run` 拒绝条件：没装 `taov_core`；`ArenaTeamRegistry.isActive()` 为真（比赛中，C9 会改用竞技场席位）；场景维度不存在；场景维度里没有执行者本人，或执行者离场景中心水平超过 512 格（区块和实体要在 tick）；已有基准在跑。

**D. 一轮的流程（`BenchRunner`，服务端线程，`ServerTickEvent` END 推进；静态状态停服/维度卸载清空）**
1. SPAWN：按 `BenchSpawnPlan`（纯类，输入场景+seed，输出每架的位置与航向）每 tick 最多生成 2 架。TAOV 调用只在 `BenchTaovSpawner` 一个类里（唯一 import `com.verr1.taov` 的类）：按单位名在与 `StrikeInterceptOps.refreshPools` 相同的类别里找 `AIVehicleUnit`，黑板照 `StrikeInterceptOps.blackboard` 填，但 `team` 用场景的队名、`dropLoots=false`；生成后 `forceTeleportTo` 摆航向，`IffRegistry.set(level,id,iff)`，`static` 或静止期内 `setShipStatic(id,true)`。生成失败或 100 tick 内船没加载 → 本轮 `ABORT_SPAWN`。
2. SETTLE：静止 `settleTicks`，然后解除静止。解除时记每队 `piloted` 数（`BvrAirGhost.isPiloted(id)` 为真的架数）；场景 1 要求 4 架都为真，否则本轮 `ABORT_NOT_PILOTED`（说明打的不是本模组空战脑）。
3. FIGHT：开始计数。每 20 tick 查一次各船是否还在（按 id 查，**不每 tick 全表扫**）。一方存活 0 → 结束；到 `durationTicks` → `TIMEOUT`。
4. CLEANUP：**先停止计数**，再对剩下的船 `TaovAiBridge.release(id)`、`IffRegistry.set(level,id,0)`；等 100 tick 进下一轮。

**E. 计分（`BenchTally`，纯类；`BenchEvents` 订阅 C8 事件后转给它，只在 FIGHT 阶段收）**
- 只看目标是本轮基准船的事件。攻击方 = `attackerShipId` 属于哪队；不属于任何基准船 → 记"未归属"；同队 → 记"误伤"。
- 伤害：`MASS_FRACTION` 的 `amount` 按攻击方累加成 `dmgMass`；`BLOCKS` 累加成 `dmgBlocks`；两种分开列，不相加。
- 损失：一条船第一次出现 `SINK` 伤害或 `ShipLostEvent`（任何原因）即算损失，**之后同一条船再来的 SINK/LOST 不重复计**；击杀记给 `ShipLostEvent.attackerShipId`（SINK 先到则用该事件的攻击方）所在的队，查不到记"未归属击杀"。`DELETED_BY_SHIPYARD` 单独计 `removedOther`，不算击杀。
- MSPT：FIGHT 期间每 100 tick 拷一次服务器自带的整拍耗时数组 `server.tickTimes`（100 格），存进本轮样本（上限 `durationTicks` 个），轮末算 p50/p95/max；不自己在 tick 里加计时。轮末再记一次 `getAverageTickTime()` 作对照。SETTLE 期间的拍不计（船刚生成、物理唤醒）。

**F. 输出（`BenchCsv` 纯类定列；`BenchWriter` 单个守护线程写盘，tick 线程只交字符串）**
- 文件：`<游戏目录>/logs/radar_bench/<scenario>-<yyyyMMdd-HHmmss>.csv`，每轮结束写一行；跑完写同名 `-summary.txt`。
- 列（顺序固定）：
  ```
  scenario,scenarioVersion,build,round,seed,dim,startGameTime,fightTicks,endReason,bluePiloted,redPiloted,blueAlive,redAlive,blueKills,redKills,blueLosses,redLosses,unattributedKills,removedOther,blueDmgMass,redDmgMass,blueDmgBlocks,redDmgBlocks,friendlyDmgMass,unattributedDmgMass,msptP50,msptP95,msptMax,avgTickMs
  ```
  `blueKills` = 蓝队打掉的红船数；`blueDmgMass` = 蓝队打给红队的质量比例之和。`build` 读 jar 内 `radaraddon/build.properties` 的 `commit`（有 `dirty=true` 时写 `<commit>+dirty`），读不到写 `unknown`。`endReason` ∈ `BLUE_WIN/RED_WIN/TIMEOUT/ABORT_SPAWN/ABORT_NOT_PILOTED/ABORT`。
- 汇总：每个数值列在有效轮（非 ABORT）上的 n、均值、标准差；另列 ABORT 轮数。纯类 `BenchStats` 计算。

**G. C9 关的对照树（给审查者/合并者，不是执行者的活）**
本卡合并后，由 Opus 在单独分支 `ew11-bench-noc9` 上把 `b9b4ce0` 对 `ai/` 和 `deadlystrike/DsShipBrain.java` 的改动反做（`ShipDamageFraction`、`ShipDamageLedger`、`AiCombatMass` 的计分改动保留，两边计分口径一致），编译通过后推送，由 Grok 4.6 出包。这个包在哪里跑待用户决定（写卡人已上报）——**不许进三包**。

**明确不做**：调任何 AI 参数；场景 2–4；专用服；"同一目标同时被追几架"；弹药消耗；Spark 采样。

## 4 验收（不许删改；要改先在卡上申请）
**A. 代码（审查者逐条核）**
1. 新增 `tools/ai/test_bench.py`，javac 编译**真实的** `BenchScenario`、`BenchUnitSpec`、`BenchSpawnPlan`、`BenchTally`、`BenchCsv`、`BenchStats` 及其用到的顶层 record/枚举（不许写替身）：
   - 场景：直接读仓库里的 `s1_2v2_fighter.properties` 能解析（单位名未定时得到"未定"状态而不是崩溃）；缺键、数量 0、两队 iff 相同分别抛异常且消息含键名。
   - 布阵：同场景同 seed 两次逐项相等；第 1 轮与第 2 轮不同；所有位置在 origin+spacing 的 ±jitterPos 内，航向在 ±jitterHeadingDeg 内。
   - 计分：同一条船先 SINK 再 `ShipLostEvent(DISCARDED)` 只算 1 次损失；误伤进 `friendlyDmgMass` 不进击杀；攻击方不是基准船 → 进未归属；FIGHT 以外收到的事件不计；击杀记给攻击方所在队；`DELETED_BY_SHIPYARD` 进 `removedOther`。
   - 统计与 CSV：固定数据的均值/标准差；表头与第 3 段 F 逐字相等；每行列数 = 表头列数。
   - **回归演示**：去掉"同一条船只计一次"，第一条计分断言失败；把 FIGHT 外事件也计入，对应断言失败。失败输出贴第 6 段。
2. `tools/ai/test_ship_damage.py`、`tools/ai/test_tactical.py` 原样通过，写通过数。
3. `git diff b1008b4 --stat -- src/main/java/com/yourname/radaraddon/ai src/main/java/com/yourname/radaraddon/combat src/main/java/com/yourname/radaraddon/arena src/main/java/com/yourname/radaraddon/strike src/main/java/com/yourname/radaraddon/deadlystrike` 为空；`bench/` 下只有 `BenchTaovSpawner` import `com.verr1.taov`；`bench/` 不引用第 1 段卡头列出的 C9 类。
4. 没有 tick 内全表扫描或文件 IO（存活每 20 tick 查一次、写盘走 `BenchWriter`）；新静态状态在停服、维度卸载时清空。
5. Grok 4.6 本机 `compileJava --offline` 与 `reobfJar --offline`（sealCores 成功）输出末几行。

**B. 实测（合并部署后；用户跑，Grok 4.6 整理）**
- B1. 单人存档，进竞技场维度，确认没有比赛在进行。`/radar_bench units` 输出贴第 6 段；用户选定场景 1 双方单位，执行者（或审卡同意的任何会话）把单位名提交进 `s1_2v2_fighter.properties`，合整合线重新部署后再往下。
- B2. `/radar_bench probe <A> <B>`：CSV 一行，`bluePiloted=1`、`redPiloted=1`，`blueDmgMass+redDmgMass+blueDmgBlocks+redDmgBlocks > 0`。为 0 就停，写第 6 段（两队不互打或打不到），**不跑 B3**。
- B3. 场景 1 跑 20 轮（C9 开，即整合线包）：交 CSV 与汇总路径；CSV 20 行；ABORT 超过 2 轮要逐轮写原因。
- B4. 同一个 jar 再跑 10 轮（`seedBase=2001`）：汇总里与 B3 均值并列，只记录，不设线。
- B5. C9 关对照组：按用户对"对照包在哪跑"的决定执行；同样 20 轮，汇总与 B3 并列成一张表（场景 × 指标，均值 ± 标准差，差值）。用户未决定前标"未运行"。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.6 本机命令 + 输出末几行）
- [ ] 验收 1 通过数；两条回归演示的失败输出
- [ ] 验收 2 通过数；失败照实写
- [ ] 无吞异常（TAOV 反射/调用失败 `LOGGER.warn` 带堆栈并让本轮 ABORT）；新静态状态停服/卸载清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 冲突列表
- [ ] 验收 3 的 `git diff --stat` 与 import 检查输出

## 6 结果（执行者填）

2026-10-16 Grok 4.7。基线开工时 `origin/integrate-20261014@b581de5`。分支 `ew11-ai-benchmark@6f78756d` 已推。worktree `D:/5-ew11`。未改 `D:/5`。不部署。

**编译通过。** `compileJava --offline` BUILD SUCCESSFUL 49s。`reobfJar --offline`（含 sealCores）BUILD SUCCESSFUL 1m 31s（此头烘焙钥匙与本机构建工具一致）。

**测试。** `python tools/ai/test_bench.py`：DEMO 后 ALL PASS 21（CSV 29 列名、缺键抛 key 名、units unset、同 seed 同姿态、seed+i 不同、jitter 界内、SETTLE 不计、一次损失、船坞删除非击杀、未归属、ABORT 不进均值）。

**场景 1 单位。** `s1_2v2_fighter.properties` 的 `blue.units`/`red.units` 为 `unset`；`/radar_bench run` 会拒绝，**未编数字**。`/radar_bench units` 与 10 轮 CSV **运行待验**（需用户选定飞机并写进本段）。未进游戏。

**范围。** 只新增 `bench/` 与 `radaraddon/bench/*.properties`、`tools/ai/test_bench.py`。未改 `ai/` `combat/` `arena/` `strike/` `deadlystrike/`。生成器只刷 TAOV AIRCRAFT，拒 krwqm/noxes。CSV 29 列锁定。`server.tickTimes` 编译通过。

## 7 风险与未知
- 两个不同 TAOV 队名的 AI 飞机会不会互相攻击，TAOV 侧的目标选择不在本仓库，没法从源码核；第 4 段 B2 的 probe 就是为它设的。打不起来就停，不要改黑板字段去试。
- `BvrAirGhost` 只给"有本模组武器、没有脑方块"的 TAOV 飞机挂空战脑；哪些整合包单位满足条件不知道。场景 1 用 `piloted` 列把"打的不是我们的 AI"挡在外面。
- 对照树反做 `b9b4ce0` 时，`FighterAirPilot`/`BvrAirPilot`/`AiMissileTargeting` 在 C9 之后可能又被别的提交改过，反做可能冲突；冲突时由 Opus 判断，不能为了编译过去改行为。
- 物理不能完全复现，同 seed 两轮结果也会不同；所以只比均值与标准差，至少 20 轮。
- 舰船类损伤：TAOV AI 船走 `MASS_FRACTION/SINK`，带本模组方块的船被打碎走 `BLOCKS`，两者不可换算，本卡分列不合并。
- `IffRegistry` 只在内存（N0 卡要改它的持久化）；本卡只调用 `set`，不依赖它跨重启。
- 不量"同一目标同时被追几架"：要么读 C9 的预约表（C9 关时没有，两组不可比），要么给 `FighterAirPilot` 加只读 getter（碰 AI 文件）。待用户决定（写卡人已上报）。
- PL-004 W3 的两个新场景（4 机 SEAD/DEAD 对雷达船、2 鱼雷机对驱逐舰）需要 `static=true` 的舰船目标和攻击机单位；**更正（写卡人 2026-10-15，审 W3 时发现）**：本卡生成器只从 TAOV 的 AIRCRAFT 单位里挑（`StrikeInterceptOps.java:474`），生成不了雷达船、驱逐舰这类舰船目标；`static=true` 只管静止，不管能不能生成。W3 要在 `BenchTaovSpawner` 上加舰船目标路径并让"全部 piloted"按场景配置，这部分代码归 W3，本卡不做、验收不变。是否还要新的结束条件（如"目标船被毁即结束"）也留给 W3。

- **与 [PL004-W3 卡](2026-10-15-pl004-w3-bench-scenarios.md) 重叠**：W3 卡（Fable 写，状态"待开工"）也自己实现 `/radar_bench` 与 G6 第 0 步，设计不同（`diag/RadarBench*`、`config/` 下 JSON 场景、`TaovAiBridge.spawn` 按原理图键生成、`VS2ShipOps.deleteShip` 清场、CSV 列不同、要读 `TacticalBudget` 纳秒——该类目前没有读取方法，`ai/TacticalBudget.java:12-31`）。两张卡只能留一个第 0 步，审卡时先定；本卡按 PL-004 W3"依赖 G6 第 0 步"写，W3 应只加场景文件和它需要的指标。
- `server.tickTimes` 在 1.20.1 是公开的 100 格数组，这是按版本推断，仓库里没有用到它的代码可核；执行者编译时确认，不行就改用 START/END 计时并在第 6 段说明。
**已定（用户 2026-10-15 同意写卡人建议）**：
- 基准命令（G6 第 0 步，`/radar_bench`）**归本卡**（1.0，PL-001 #11）。[PL004-W3](2026-10-15-pl004-w3-bench-scenarios.md) 只在本卡的命令上加场景，不再自己做第 0 步；W3 卡由写它的会话按此改。
- 场景 1 的两种 TAOV 战斗机：部署后用 `/radar_bench units` 列出可用机型，由用户选定后写进第 6 段。
- "同一目标被几架同时追"本版不量，不给 `FighterAirPilot` 加 getter。
- "C9 关"的对照包不进三包，只在本机单独实例里跑，结果标"对照包，非整合线"。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：通过，可开工**（[记录](../reviews/2026-10-15-cards-ew08-ew10-ew11-fable.md)）。C8 事件字段、队伍解析、空战脑判据、TAOV 生成路径、竞技场工具全部核实；`server.tickTimes` 在 1.20.1 官方映射里是公开 `long[100]`，可用。"只量不调"、不引 C9 类、`piloted` 挡非本模组 AI，这三条让数字能当门槛用。W3 第 0 步归本卡：W3 卡头已记，等本卡合入后由 Fable 按 `.properties` 格式改写 W3 第 3/4 段（两个场景、`static=true` 船目标、追加 `radarRadiatingTicks`/`radarSilentWindows` 两列、"目标船被毁即结束"条件）。

**代码审查 2026-10-16 Claude Opus 5.5 / 高：通过，已合 `integrate-20261014@c75a74f`。** A1：`test_bench.py` ALL PASS 21，"同一条船只计一次""FIGHT 外事件计入"两个演示按预期失败；A2：`test_ship_damage`/`test_tactical` 写死 `javac.exe`，审查环境换成 Linux 路径的副本跑 `source checks ok`（原文件未改，旧工具问题，不算本卡）；A3：本分支只新增 `bench/` 21 个文件与 `test_bench.py`，`ai/ combat/ arena/ strike/ deadlystrike/` 无本卡改动（相对 `b1008b4` 的差异来自其他已合卡），只有 `BenchTaovSpawner` 引用 TAOV；A4：存活每 20 拍查一次，写盘走 `BenchWriter`，停服 `onServerStop` 清状态。低：`BenchScenario.ParsedUnits` 是内部类，只在命令解析时用，不在 tick/事件路径；任一 `ServerLevel` 卸载都会停止基准（正常只在停服时发生）。
