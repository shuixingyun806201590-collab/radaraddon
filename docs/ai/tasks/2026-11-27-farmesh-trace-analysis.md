# FAR-MESH 实机帧迹 + Spark 分析（b9e701f43，给 GPT）
状态：Claude 分析完毕（2026-11-27），仅文档；未改代码、未跑台架。用户反馈：“效果做好了，但优化变差了”。
数据：用户实机 build=b9e701f43058（日志自报，dirty=false）、无光影；`/radar_farmesh trace` 两段（T1 245.1 s / 16845 帧，T2 42.0 s / 3579 帧，T2 含慢帧栈）；Spark `t6FAfQrK0G`；latest.log。原始文件含本机路径/账号，不入库。

## 0. 一句话
**平均帧率没问题，问题是卡顿；卡顿的三个来源都不在你这 144 个提交调的地方。** 上传/调度/环/请求这些被反复打磨的环节合计只占 0.6 ms/帧；慢帧来自 GC、DH 读锁、帧尾（tick/flip）。继续微调调度器不会让用户感觉变好。

## 0a. 更正（Claude 复核，同日）
- §0 “都不在你调的地方”对 **DH 读锁**说得过满，撤回该项。11-26 Spark A（同为无光影）里渲染线程停在同一把锁（`MovableGridRingList.forEachPosOrdered` 的 `Unsafe.park`）只占 **0.39 %**；本次稳态巡航中 sky→solid >20 ms 的慢帧其 solid 段合计 T1 5.12 s / 约 155 s、T2 1.35 s / 42 s，即 **约 3.2–3.3 %，约 8 倍**。两次航速不同（本次 ~980 格/秒），无法区分是“飞得更快”还是“期间改动（含我方 DH 读取路径，如 7762c8d78）”所致。**此项升为第一优先级**：同航线同速度，用 3f16d7d06 与 b9e701f43 各录一段 trace 对比 DH 阶段慢帧，再配 §4-2b 的持锁线程栈。
- GC 结论逐帧复核成立：稳态 209 个慢帧中 160 帧含 GC，132 帧扣除 gc_ms 后 <25 ms；176 次 GC 有 160 次落成慢帧（T2：45 慢帧 36 含 GC，39 次 GC 有 36 次落成慢帧）。频率/时长与 11-26 持平，非本轮引入。
- “网格自身没变慢”仅指无证据显示变慢；没有同航线旧版 trace，不是已证明。

## 1. 实测（T1；括号内 T2）
- 整体：均值 14.55 ms（11.75），中位 11.94（10.49），P99 55.6（43.3），最长 743 ms（362）。>33 ms 583 帧（45），>100 ms 28 帧（4）。
- 稳态高速巡航（T1 90 s 起，估算速度 ~200→980 格/秒，海拔 85）：**80–86 fps**，中位 10–11 ms。
- 起飞前后（T1 15–75 s，速度≈0，海拔 10→85）：39–52 fps；此时帧内每一段都放大约 1.6–2 倍（渲染线程 CPU 19.0 ms/帧 对 稳态 10.7），本模组渲染阶段不变（2.2–2.6 ms）→ 不是远景网格造成，场景本身重（原因未采）。
- 本模组渲染线程开销（每帧均值 ms）：render stage 2.58，其中 **水面合成 1.05、地面合成 0.58**；颜色写入 0.11、部件上传 0.17、换档 0.15、移交 0.06、环 0.06、请求 0.06、tick 0.13。part_draws 中位 392 / shader_applies 18（OPT-4 生效）。pacer 置位帧很少，backlog 中位 3–5。
- 对比 11-26 的 Spark A（无光影，OPT 前）：远景网格占渲染线程 33 %；现在 render stage ≈ 17.7 % 帧时（2.58/14.55）。场景不同不可严格比，但**没有证据表明网格自身变慢**。

## 2. 慢帧归因（T1 的 583 帧 >33 ms，按超出 12 ms 的部分计）
| 类别 | 帧数 | 超时合计 | 判据 |
|---|---|---|---|
| 帧尾（level 之后，无 GC） | 247 | 10.1 s | level 后 >50 % 帧时；慢帧里 flip+tick 段均 19 ms（其中 flip 仅 6.8） |
| DH 阶段 | 93 | 7.5 s | sky→solid >50 % 帧时 |
| GC | 174（含 GC 的慢帧共 249） | 7.3 s | 该帧 gc_ms >40 % 帧时 |
| 其他 | 69 | 2.3 s | |
- **GC**：T1 276 次 / 8.37 s = 3.4 % 时间，均 30.3 ms，每 0.89 s 一次（T2：39 次，均 33.5 ms，每 1.08 s）。稳态巡航每 15 s 约 20 个慢帧，而同期 GC 约 17 次——**巡航时的周期性顿挫基本就是 Young GC**。与 11-26 两份 Spark 的 JVM 累计值（每秒一次 32–36 ms）一致，是老问题，不是这轮引入，但也一直没人处理。
- **DH 读锁**：>100 ms 的 28 帧里 sky→solid 段均 137 ms。T2 抓到的 7 个慢帧栈有 **6 个是渲染线程停在** `MovableGridRingList.forEachPosOrdered`（ReadLock）← `QuadTree.nodeIteratorWithStoppingFilter` ← `RenderBufferHandler.buildRenderList` ← `LodRenderer.renderLodPass`，即 DH 某线程持写锁 100–540 ms。持锁者没抓到（`lock-owner: wait changed during capture`）。另 1 个是原版动画贴图 `glTexSubImage2D`。
- **帧尾**：flip+tick 段在慢帧里 19 ms，现有列分不出是客户端 tick、主线程任务（区块包）、还是 swap。慢帧与集成服长 tick 有相关（服务端 tick >100 ms 的 66 帧里 35 帧慢），机制未证实（共享堆/GC、CPU 争用都可能）。

## 3. Spark t6FAfQrK0G —— 采的是 Server thread，答不了客户端帧率
- 只采了 `Server thread`（10 ms 间隔，393 s）。47.5 % 在 `Unsafe.park`（空闲）；tick 占 29 %，MSPT 中位 8–15 ms，TPS 20（第 2 窗 16.7），msptMax 837–986 ms。已加载区块 9047–11856。
- **radaraddon 占服务端线程 12.4 %（后三窗 17.8–18.0 %）= tick 工作量的 43–53 %**。大项（inclusive）：`DhGroundServer.onServerTick` 2.65（`heightsTick` 0.98、`DhGroundTruthHeights.overlay/add` 0.9、**`DhGroundTruthDisk.get` 0.75 —— 服务端线程上读盘**、`DhGroundAsker.sentSnapshot` 0.64 self）；`VsTerrainAhead.onLevelTick` 2.60（`ask` 1.96；**`VsAheadConfig.threads`→`Runtime.availableProcessors` 0.71 —— 每次 ask 都问一遍核数**，`DhGroundConfig.threads` 同病 0.09）；`GpsAtlasService.tick` 1.02（`GpsTileStore.poll` 0.6）；`ChunkDemand.*`/`ChunkHolderIndex.chunksFor` ~1.5；`ServerEvents.onLevelTick` 0.78；`DsServerTick` 0.41。
- 原版 `ServerChunkCache.m_8490_`（tickChunks）6.1 %，其中 `redirect…includeAccessibleChunks`→`CompletableFuture.getNow` 1.68（遍历近万个已加载区块）。
- 服务端有余量，这些不直接等于掉帧；但它们在同一个堆里分配，且长 tick 与慢帧相关。

## 4. 给 GPT 的方案（先量后改，按顺序）
1. **停掉调度器/上传微调线**（R1–R13 这一类）。数据：那部分合计 0.6 ms/帧，backlog 个位数，pacer 几乎不触发。再改只增加回归面。
2. **给 trace 补三样东西**（都便宜，一次实机就能定因）：
   a. 每秒各线程分配量：`ThreadMXBean.getThreadAllocatedBytes(ids)` 全线程，输出每秒 top 10（线程名、MB/s）。这是找“谁在喂 Young GC”的直接证据；现在没有任何分配数据。
   b. DH 锁持有者：渲染线程在该读锁上等待超过 30 ms 时，dump 名字含 `DH-`/`DistantHorizons` 的线程栈（`getThreadInfo(ids, maxDepth)`，限频），而不是只查 owner id（会在抓取中变化）。目的：判断写锁是 DH 自己移动四叉树，还是被我方 `DhGroundL1Feed`/DH 数据读取间接拖住（7762c8d78 说明我方确有 DH 读流量）。
   c. 把 flip+tick 段拆开：客户端 tick 起止、`runAllTasks`（区块包）起止、swap 起止各打一个戳。
3. **确定能省、风险低的**：
   - 无光影合成：水面遍 1.05 + 地面遍 0.58 是本模组渲染线程最大两项（合计 63 %）。看两遍能否共用一次深度/状态准备，或水面遍在视野内无水时整遍跳过。须过 V8 日落与海岸像素对照。
   - 服务端：`availableProcessors` 结果缓存成常量；`DhGroundTruthDisk.get` 移出服务端线程（异步取、当帧无则跳过）；`sentSnapshot` 避免每 tick 整份复制。
4. **GC（最大的单一顿挫源）**：拿到 2a 的数据后，对我方排名靠前的线程做对象复用。同时可请用户做一次**只改启动参数的对照**（不改任何游戏/模组设置）：Java 21 下 `-XX:+UseZGC -XX:+ZGenerational` 替换 `-XX:+UseG1GC`，再录一段同航线 trace。若 30 ms 级停顿消失，巡航顿挫问题即定性为 GC，而非渲染。
5. **DH 读锁**：这是 DH 2.4.5-b 内部锁，不能改 DH 库和用户设置。若 2b 证明与我方读取有关，则把我方 DH 读取让路（渲染线程等待期间暂停）；若是 DH 自己，按已知限制记录，别在网格侧找补。
6. 下一份 Spark 请用 `/sparkc profiler start --thread *`（本次只有服务端线程，上次只有渲染线程，两次都看不到 worker）。

## 5. 证据强弱
- 强：帧时分布、分段均值、GC 次数/时长、DH 读锁等待栈、服务端线程占比。
- 中：慢帧分类（阈值法，类别间有重叠）；“巡航顿挫≈GC”（计数吻合，非逐帧因果）。
- 未知：GC 的分配来源；DH 写锁持有者；帧尾慢的具体环节；起飞阶段为何整体慢；GPU 耗时。
