# PERF-1 区块系统开销：全表扫描、c2me toDrop、CBC 同步加载、残骸/舵机扫描、AI 票滞回

- 状态：待审（编译通过；替身测试通过；游戏待验）
- 来源：用户 2026-10-27 spark https://spark.lucko.me/w3zWH1LOrx "为什么tps会降低这么多"；分析后用户"都修了 看能不能有什么技术突破的方法修复"。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`integrate-20261014@3f851a06`｜分支：`fix/boom-observer-cam`（续），合入 `integrate-20261014`。
- 部署：本卡不部署；由 Grok 4.6 从整合线部署。协议、存档键、注册 ID 不变。只改服务端行为（客户端同 jar 也无影响）。
- 相关技术卡：已查，无。经验：[区块系统开销](../../../工作经验/lessons/chunk-holder-scans.md)、[地形票](../../../工作经验/lessons/ai-terrain-tickets.md)（AI 票不变量）。

## 1 目标
- 服务端主线程在区块管理上的固定开销大幅下降，TPS 更稳；玩法不变。
- 进游戏看：日志出现一次 `[ChunkIndex] on: X of Y chunk holders loaded`；无 `[ChunkIndex]`、`[ChunkDropFast]`、`[CbcDamageUnloaded]` 的 WARN。

## 2 已证事实（spark w3zWH1LOrx，服务端线程占比）
- **全表扫描**：
  - `ServerChunkCache.tickChunks`（经 c2me `includeAccessibleChunks`）每 tick 对 `getChunks()` 的每个 holder 调 `getNow`，占 7.7%。
  - VS 2.3 `ServerLevel.postTick` 经 `ChunkMapAccessor.callGetChunks` 做同样的事，占 7.6%。
  - profile 里 `getChunks` 只有这两个调用者。
  - 每张票外圈 11 级都是不加载的 holder：玩家视距、VS 船坞强制票、AI 票的外圈占了全表大半。
- **c2me toDrop**：
  - `ChunkMap$DistanceManager.isChunkToRemove` → c2me `LongHashSet.contains`，内部是 `java.util.HashSet<Long>`，占 4.7%；其中 `HashMap$TreeNode.find` 占 3.2%。
  - 原因：区块键 hashCode = x^z，大片区块同桶，桶变红黑树。
  - 它来自 `ChunkTicketTracker.getLevel`：票传播每读一个邻居就问一次。
  - 原版字节码（1.20.1）：`updateChunkScheduling` 只在 holder 非空且新等级 > `ChunkLevel.MAX_LEVEL` 时加入 toDrop，等级回落即移出；`processUnloads` 把 toDrop 和 updatingChunkMap 一起移除。
- **CBC 裂纹**：
  - `PartialBlockDamageManager.tick` 占 1.24%，全部在 `Level.getChunkAt → getChunkBlocking` 里 park。
  - CBC 5.8.2 字节码：每 20 tick 对每条裂纹 `getChunkAt(pos).getBlockState(pos)`，愈合 3，按维度存表。
  - 未加载块被同步加载，一 tick 票后卸掉，20 tick 后再来。
- **本模组**：
  - `AiWreckOps.onChunkLoad` 每次区块加载扫所有过期残骸的全部方块，占 1.38%。
  - `TaovHelmPenaltyFix.rescanTaovHelms` → `LoadedChunkScan` 对全表每个 key 调 `getChunkNow`，占 0.64%。
- **ChunkHolder 字节码**：`fullChunkFuture`/`tickingChunkFuture`/`entityTickingChunkFuture` 只在构造（哨兵）和 `updateFutures` 里赋值；`updateFutures` 唯一的 return 前执行 `oldTicketLevel = ticketLevel`。
- **其余大头不是本模组能动的**：票传播本身约 6.5%、c2me `SchedulingManager.updatePriorityFromLevel`（每次等级变化提交线程池）2.9%、`promoteChunkMap` 克隆 1.2%、c2me NoTickSystem 约 1.8%、66 次 Full GC（平均 1.45 s）。

## 3 设计（已实现）
- **`world/ChunkHolderIndex`**（每个 ChunkMap 一个，`mixin/perf/MixinChunkMapHolderIndex` 挂上）：
  - `MixinChunkHolderIndex` 在 `updateFutures` RETURN 记录：等级为 FULL 的进 full 集合，为 BLOCK_TICKING 的进 ticking 集合。
  - `getChunks` HEAD：`world/ChunkScanCaller` 用 StackWalker 认调用者。
    - `ServerChunkCache.tickChunks/m_8490_`：只给 full 集合里的 holder。
    - `ChunkMap.callGetChunks` ← `ServerLevel.*$postTick`：只给 ticking 集合。
    - 其他调用者：原版。
  - 自检：前 64 次每次、之后每 256 次，先遍历全表。只要有一个 future 已完成的 holder 不在索引里，就记一次 WARN 并永久回原版。
  - 两次核对都不在可见表的位置从索引删除。`-Dradaraddon.chunkIndex=false` 关闭。
- **`world/ChunkDropFast` + `MixinChunkMapDistanceDrop`**（`ChunkMap$DistanceManager.isChunkToRemove`）：
  - 无 holder，或 holder 等级在加载范围内：直接答 false。
  - 其余（等级超 MAX_LEVEL）照问集合。
  - 自检：前 65536 次和之后每 1024 次让集合回答并在 RETURN 比对，不一致就关。`-Dradaraddon.dropFast=false` 关闭。
- **`destruction/CbcDamageUnloaded` + `cbc/MixinPartialBlockDamageUnloaded`**：
  - CBC tick 前把本维度未加载块的裂纹取出，tick 后放回。
  - 取出期间按 CBC 速率每 20 tick 愈合 3（Integer/Float/Double；其他类型只暂停），愈合完就删除。
  - 全部未加载时跳过 CBC 的 tick，有愈合就 `markDirty`。
  - 上次 tick 抛错时，下次调用先放回。
  - 字段/键型不对就记一次并永久交还 CBC。`-Dradaraddon.cbcDamagePause=false` 关闭。
- **`AiWreckSite`**：新增只增不减的块包围盒（不存档）；`onChunkLoad` 先判 `mayTouchChunk`；`clearChunk` 不再每次分配集合。
- **`LoadedChunkScan`**：索引预热过后改走已加载坐标。受益的有舵机重扫、EMP、IFF、TAOV 控制负载。
- **`AiFarKeep`**：跟随票和前导票在目标点 1 格（切比雪夫距离）内不挪；VS 地形票不变。
- **明确不做**：
  - 不改 TAOV 假玩家的区块注册（见第 7 段）；
  - 不改弹药飞行票（profile 0.01%）；
  - 不改 VS/c2me 代码；不改原版票传播算法。

## 4 验收
- 4.1 `test_chunk_index.py` PASS 41：
  - 模拟世界按原版规则跑 160 tick（移动的票，含 updateChunkScheduling、toDrop、pendingUnloads、updateFutures、晋升、卸载）。
  - 每 tick tickChunks / VS / LoadedChunkScan 处理的集合与全表答案**完全相同**；两条循环只走全表的 4% / 2%。其他调用者仍拿全表。
  - isChunkToRemove 与 `toDrop.contains` 每次都相同，89% 不查集合。
  - 变异一：漏记 holder → 自检关索引并记录，之后都正确。
  - 变异二：toDrop 混入已加载等级的位置 → 抽样在 ≤1024 次内发现并关闭。
  - CBC：照 5.8.2 字节码重建的 tick，同步加载 420 次 → 0；结束时伤害表与 CBC 自跑一致；已加载裂纹的包相同；全未加载时跳过并 markDirty；抛错不丢；Float 照愈合；未知结构交还 CBC。
  - 残骸包围盒不漏块。
- 4.2 `test_ai_terrain_tickets.py` PASS 22：
  - 原有 19 项照过。
  - 与 d80e5dcd 对比：100 m/s 战机跟随/前导票挪动 81/80 → 46/45 次；每次脉冲仍在机体/前导点 1 格内。
- 4.3 旧代码反例：
  - CBC 原样 tick 有 420 次同步加载。
  - 原 AiFarKeep 挪票 81/80 次。
  - 原版 getChunks 每次给全表（测试里 100%，新路径 4%/2%）。
- 游戏内检查：
  1. 日志：开服后出现 `[ChunkIndex] on`，全程无三类 WARN。
  2. 区块：新区块正常加载/卸载，远处 VS 船、AI 机、残骸清理正常。
  3. CBC 裂纹：近处照常显示和消退；飞远再回来，裂纹按时间消退，没有卡顿。
  4. AI：飞出视距再回来不在边界减速（10-25 问题不复发）。
  5. 再录一份 spark，对比本卡第 2 段各项。

## 5 自检
- [x] 推送并合入整合线（见第 6 段）
- [x] 编译：Forge 1.20.1 类路径 javac，13 个改动文件 0 错误。CBC mixin 与 AiWreckOps 仅缺 CBC/TAOV/VS jar 的既有报错，不在改动行。
- [x] 测试：上述两个；以及 23 个相关回归全过（campaign、ga/heli/tac planner、cc_sync、vs_dense、weapon_destruction_commit 等）。
- [x] 无吞异常代替修复：自检失败都 WARN 并回退原版；静态状态只有开关和计数。
- [x] 协议、存档键、注册 ID 未改；`mixins.radaraddon.json` 新增 4 项（common）。

## 6 结果
编译通过、替身测试通过；**游戏未验**。提交见分支历史（`fix/boom-observer-cam`，已合入 `integrate-20261014`）。

## 7 风险与未知
- **c2me 等改过的地方看不到源码**：
  - 若与原版不变量不同，自检会关掉对应路径（WARN 一次）。之后与原版相同，只是不省时间。
  - toDrop 抽样期间最多约 1024 次答案可能有偏差：只影响即将卸载块的票等级读数。
- **未改：TAOV `AiBoundFakePlayer` 按真玩家注册区块**：
  - 现状：`tick → ServerChunkCache.move → DistanceManager.addPlayer`，每个 AI 驾驶员按视距挂票，c2me 不 tick 视距可能也算。
  - 这可能是票传播 19% 的大头之一，但 profile 分不出比例。
  - 改成不按玩家注册会影响 TAOV 野生 AI 的加载和 tick（`FarCoordEntityGuard` 依赖它的票），需要用户同意后做开关实测。
- **CBC 5.8.3edited 愈合速率**：取自 5.8.2 字节码（3/20 tick）；若改过，只影响未加载期间的愈合速度。
- **AiFarKeep 滞回**：理论上地形票不受影响；仍需实机确认 10-25 的边界减速不复发。
- **服务器设置（不改代码）**：
  - `ConcGCThreads=1` 太少，建议 2–3，`ParallelGCThreads` 6–8。
  - 查清 21 GB 虚拟内存占用。
  - 跑 `/spark heapsummary`。
  - 视距 / c2me 不 tick 视距越大，票传播越重。
