# CZ-3 控制区 AI 性能与区块票专项：量化、区块票普查、反射热点

- 状态：待审（编译通过（改动行）；替身测试通过；游戏待验）
- 来源：用户 2026-10-28："做昨天应该是给了你一个spark报告 你看看我们的控制区我们控制区的ai有没有优化问题（今天早上还说有相关区块问题）专项调查处理 可以搜索网上的技术资源或者讨论 还有成功的开源技术去优化修复"。长期要求：不牺牲原效果。
- 执行：Claude Opus 5.5（本会话）；审查：GPT 或 Fable（不是本会话）
- 基线：`integrate-20261014@b6ddde54`｜分支：`perf/cz-ai-chunks`（只推这个分支；不合整合线、不动 main、不开 PR、不部署，用户稍后统一合线）
- 部署：本卡不部署。协议、存档键、注册 ID、SavedData 不变；只改服务端；`mixins.radaraddon.json` 新增 2 项（common）
- 相关技术卡：已查，无。经验：[区块系统开销](../../../工作经验/lessons/chunk-holder-scans.md)、[地形票](../../../工作经验/lessons/ai-terrain-tickets.md)、[服务端补丁](../../../工作经验/lessons/server-perf-patches.md)；前序卡 [PERF-1](2026-10-27-perf1-chunk-index.md)、[CZ-2](2026-10-27-cz2-blast2-hull-owner-destruction-queue.md)
- 不许碰：TAOV 假玩家区块注册（只给方案）、AiFarKeep/租约的票（10-25 交界减速不能复发）、PERF-1 的索引/自检

## 1 目标与玩家可见结果
- 弄清控制区 AI 到底花多少、区块票谁在挂、谁在动；结果不变的直接修，改效果的列方案等用户拍板。
- 进游戏看：日志每 5 分钟一行 `[ChunkCensus]`（票按类型分组的独占 holder 数、每秒等级变化/加载/卸载、真假玩家数）；`/radar_chunks` 出整张表。

## 2 已证事实（spark 原始 protobuf 复算，服务端线程占比）
**w3zWH1LOrx**（10-27 20:23，41 分钟，**4 人**（上一轮写的“1 人”不对），jar 0.1.4 = 源码 `705981b7`，**不含 PERF-1** `347a3357`）
- 战役（控制区）合计 **0.72%**：全程无实体战役机（`CampaignBodies.update`/`CampaignShell` 为 0，`AiFarKeep` 0.006%，租约 0.07%）。其中虚拟单位移动 0.44%，内含生成器噪声高度 `genHeight` 0.27%。→ 本份报告里控制区 AI 既不贵、也没挂票。
- 本模组合计 9.46%：`AiWreckOps.clearChunk` 1.38%、`TaovHelmPenaltyFix` 0.84%（其中全表扫描 0.64%）——这两项 PERF-1 已修待部署；DS 舰船大脑 1.0%；WeaponDestruction 0.63%；VS 地形加速 0.59%；Create 幽灵转速 0.54%；**反射热点 0.37%**（本卡修）。
- 区块系统（不是本模组代码）：
  - `DistanceManager.runAllUpdates` **19.2%**：`ChunkTicketTracker` 14.2%（c2me toDrop `LongHashSet` 4.6%——PERF-1 已修；c2me `updatePriorityFromLevel` 每次等级变化提交线程池 2.9%）、c2me 持有者遍历 2.5%、NoTick 1.9%、玩家模拟距离票只有 0.39%。
  - 全表 getNow：tickChunks 7.66% + VS postTick 7.61%（PERF-1 已修）；`processUnloads` 2.5%；CBC 裂纹同步加载 1.24%（PERF-1 已修）。
  - 合计 PERF-1 覆盖约 **23%**（尚未部署，昨天的卡顿里这部分还在）。
- holder 数（spark 窗口 `chunks` = `getLoadedChunksCount`，含外圈）**30k–160k**，分钟间剧烈跳动。
- **GC**：G1 Old（Full GC）66 次，平均 **1447 ms**，约每 37 s 一次（41 分钟共约 95 s 停顿）；`ConcGCThreads=1`、`ParallelGCThreads=4`；物理内存 21.7/33.4 GB，**swap 已用 21 GB**（堆被换出时 Full GC 更慢）。mspt 最大 1581 ms 与此吻合。
- 外圈不是“空 holder”：等级 34–44 的 holder 会把区块按 EMPTY..LIGHT 状态从盘读出（`scheduleChunkLoad`），票外 11 圈都有读盘+反序列化（c2me 异步做），主线程付的是记账与等级传播。

**对比 fXYy5oywOx**（10-21，74 分钟，**9 人**，jar 0.1.2）
- `runAllUpdates` 只有 3.2%：其中玩家模拟距离 1.1%，`ChunkTicketTracker` 仅 0.75%，`updateChunkScheduling`（每次等级变化一次）0.21%。
- w3z 的 `updateChunkScheduling` 3.61%（其中 c2me 提交 2.9%）是它的 **17 倍**，人更少 → 10-27 的票等级变化次数约是 10-21 的十几倍，且不是玩家模拟距离票（那部分反而更小）。候选：c2me notickvd 的视距票（真玩家或 TAOV 假玩家开快机）、AI 票、VS 票。profile 分不出，所以本卡加普查。
- 窗口相关：w3z 里票传播占比与在线人数相关 0.53，与假玩家 tick 占比 0.10；37Nvso2YpU 与 holder 数相关 0.86。

**37Nvso2YpU**（10-25，7 分钟，1 人）：战役 3.29%（虚拟移动 0.99%，其中 `genHeight` 0.67%；实体化 0.75% 几乎全在 TAOV `AIPool.repairAI`；实体单位 update 0.23%，`AiFarKeep.pulse` 0.085%）；票传播 8.6%；假玩家 tick 0.84%。
- NesnlCCoTj、8XQWPdM1IK：下载时代理断流（8XQ 只得到不完整文件，Nesnl 仍很慢），未纳入；结论不依赖它们。

**模型（真实等级规则：level = min(票等级 + 切比雪夫距离)，≤44 有 holder）**，一架战役战斗机直飞，每秒 holder 等级变化次数：

| 票 | 100 m/s | 250 m/s |
|---|---|---|
| 我方：跟随+前导（r3，滞回 1）+ 1 Hz 租约 + 地形 r1 | 1443 | 4230 |
| 我方去掉 1 Hz 租约 | 1458 | 4276 |
| TAOV 假玩家视距 8 | 5180 | 12880 |
| 两者叠加（实际情形） | 3923 | 10961 |

- 结论：快机的票成本大头是 TAOV 假玩家的视距票；**去掉战役 1 Hz 租约毫无收益**（被跟随票遮住），不做。

**本模组反射热点（w3z）**
- `VS2ReflectionHelper.getShipyardLevel` 每次 `getMethod` 抛 NoSuchMethodException（VS 2.3 船没有这两个方法）：0.157%（CIWS 射线裁剪、DS 视线）。`getShipSlug` 同类 0.028%。
- `ServerEvents.onLevelTick` 每 tick `Class.forName`+`getMethod` 两次：0.088%。
- `MixinCannonControllerTelDrive`（织进 TAOV 炮控）每次 tickRotation 做 `ModList` 查找+`forName`+`getMethod`：0.09%。

## 3 设计（已实现）
- **区块票普查**（只读，不改任何票）：
  - `world/ChunkTicketCensus`：计数（按票类型：新增/续期/移除/消失，新增按影响面积加权；holder 等级变化、新 holder、区块加载/卸载事件）；每 6000 tick 和 `/radar_chunks`（OP 2）在主线程复制各维度票表（位置、等级、分组）与玩家注册（真/假玩家、假玩家类名、已移除、登记在多于一个区块＝泄漏迹象），交给低优先级守护线程计算并写日志。玩家驱动的票（PLAYER、c2me no_tick）按是否在真玩家视距+2 内分 real/other（other≈假玩家）。
  - `world/ChunkTicketCoverage`（纯类）：按原版规则（8 邻、每步 +1、≤44 holder、≤33 FULL）用桶 BFS 算每组覆盖与**独占**的 holder/FULL 数；`world/ChunkCensusSnapshot` 组织一行摘要与整表。
  - `mixin/perf/MixinDistanceManagerCensus`（`addTicket`/`removeTicket(long,Ticket)` HEAD/RETURN，SRG `m_140784_`/`m_140818_`）、`mixin/perf/MixinChunkMapCensus`（`updateChunkScheduling` HEAD，`m_140176_`）：只计数，`require = 0`。
  - 字段经 `ObfuscationReflectionHelper`：`DistanceManager.tickets f_140761_`、`playersPerChunk f_140760_`、`ChunkMap.distanceManager f_140145_`、`pendingUnloads f_140131_`。开关 `-Dradaraddon.chunkCensus=false`。
- **反射缓存（答案不变）**：`getShipyardLevel`/`getShipSlug` 改走 `ReflectCache`（未命中也缓存；缺方法/抛错照旧回退）；`ServerEvents` 与 TAOV 炮控 mixin 只缓存**找到的** Method，找不到下次照旧重试。
- **明确不做**：不改 TAOV 假玩家（第 7 段方案）；不动 AiFarKeep/租约票（模型证明去租约无益，10-25 不复发）；不改 c2me/VS/原版传播；不改战役 `genHeight` 同步兜底（改异步会改变虚拟机等待时机）。

## 4 验收（不许删改）
- 4.1 `python tools/ai/test_chunk_census.py` 全过：
  - 真实 `ChunkTicketCoverage` 在 40 个随机票世界×2 个上限下，覆盖/独占数与按定义暴力枚举完全相同；变异（4 邻传播）被抓。
  - 真实 `ChunkCensusSnapshot` 摘要含模型并集、真/假玩家与类名、按独占数排序；速率按秒/分钟。
  - `getShipyardLevel`/`getShipSlug` 新旧方法体（新从源码切出，旧为原文）对 6 种船形 ×（有/无 m_getShipyard）×3 轮答案逐条相同；新方法体无 `getMethod`。
  - 契约：普查 mixin 不 cancel/不改返回值，SRG 名与 1.20.1 映射一致，两项已登记，普查不增删票、不读区块；两处 Method 缓存只在成功后写入。
- 4.2 回归：`test_chunk_index.py`、`test_ai_terrain_tickets.py`、`test_cc_sync_tracking.py`、`test_vs_dense_terrain.py` 及战役相关替身照过（第 5 段）。
- 4.3 游戏内（部署后，运行待验）：
  1. 开服 5 分钟内日志出现 `[ChunkCensus] rates over …` 与每维度一行；无 `[ChunkCensus] field … not found`。
  2. `/radar_chunks` 返回整张表；数值量级与 spark 窗口的 holder 数一致（模型并集 ≤ holders，差额为待卸载/c2me）。
  3. 有 TAOV AI 飞行时，`players … other N {AiBoundFakePlayer=N}` 出现，`player(other)`/`c2me_no_tick…(other)` 的独占 holder 与每分钟新增票给出假玩家实际占比——据此决定第 7 段方案。
  4. 再录 spark：`getShipyardLevel`、`onLevelTick` 下不再有 `Class.getMethod`/`NoSuchMethodException`；普查 mixin 总占比 <0.1%。

## 5 自检
- [x] 推送：`perf/cz-ai-chunks`（提交号见第 6 段）；未合整合线、未部署
- [x] 编译：本机临时 ForgeGradle 6 工程（Forge 1.20.1-47.2.0、official 映射、Temurin 17）取 compileClasspath，javac 编 8 个改动文件：普查 5 个、`ServerEvents`、`VS2ReflectionHelper` **0 错误**；`MixinCannonControllerTelDrive` 18 个错误全在未改动行（缺 TAOV/ControlCraft/CBC jar，本机没有 `libs/`），改动行 0 错误。反证：故意写错一行能报出来（确认做了类型检查）。完整 `reobfJar`/`sealCores` 未跑（无 libs、按卡不部署）。
- [x] 测试：`test_chunk_census.py` PASS 46；回归 `test_chunk_index` 41、`test_ai_terrain_tickets` 22、`test_cc_sync_tracking` 33、`test_vs_dense_terrain` 14、`test_campaign_shell` 62、`test_campaign_capture` 113、`test_campaign_arrival` 17、`test_taov_campaign_separation` 17、`test_campaign_hull_claims`/`test_campaign_pool_guard` 全过
- [x] 旧代码上失败：把 `VS2ReflectionHelper` 换回 `b6ddde54` 版，`test_chunk_census.py` FAIL 2（每次调用 `getMethod`、未走 ReflectCache）；新旧答案相同那组在旧代码上自然也相同（它证明的是“结果不变”）
- [x] 无吞异常代替修复：普查字段缺失 WARN 一次、该部分跳过；后台计算出错 WARN 带堆栈；反射回退与原逻辑一致
- [x] 协议、存档键、注册 ID、SavedData 未改；新静态状态只有计数与缓存（`/radar_chunks` 与周期报告会清零计数）

## 6 结果
- 编译通过（改动行）；替身测试通过；**游戏未验**（未部署，按用户要求等统一合线）。
- 提交：`ba03de69`（实现+文档），后续提交补编译结果与一个装箱警告修正。

## 7 风险、方案与待用户决定
- **方案 A（待拍板，影响 TAOV AI）：战役/我方机体上的 TAOV 假玩家不按玩家挂视距票**。
  - 现状：`AiBoundFakePlayer` 在世界实体表里，被 ChunkMap 当真玩家登记，c2me 给它挂视距 8 的票（17×17 FULL + 外圈，约 1849 个 holder），随机体移动。模型里它是快机票成本的 3–4 倍。
  - 做法：mixin `ChunkMap.skipPlayer`，对“战役单位/我方 AI 驾驶的船上的 AiBoundFakePlayer”返回 true（原版旁观者不生成区块的同一路径），机体仍由 AiFarKeep 跟随/前导/地形票保住。
  - 会变的：这些 AI 周围不再刷怪、也不再抬高全局怪物上限（假玩家目前被算作“附近有玩家”）；AI 周围 8 格视距内的实体/方块不再 tick；`FarCoordEntityGuard` 依赖的票要改由 AiFarKeep 票提供。TAOV 野生 AI 不动（除非选 A2：所有 TAOV AI）。
  - 先看普查数据：若 `(other)` 组独占 holder/新增票占大头再做；否则无意义。
- **方案 B（研究，不建议本轮做）**：照 Paper/Moonrise 换掉原版票等级传播器（Paper 称约 4 倍快）。最终等级相同，但等级变化的回调顺序不同（c2me 优先级、holder 创建顺序会变），且与 c2me 的多处 mixin 叠加，风险大。
- **方案 C（c2me）**：`updatePriorityFromLevel` 每次等级变化唤醒线程池（2.9%），可合批；属 c2me 代码，改了影响区块加载顺序，不建议我们做，可向 c2me 反馈。
- **服务器设置（不改代码，建议用户/服主）**：
  - 先解决内存：物理 33 GB、已用 21.7 GB、swap 21 GB——同机还有别的大进程（客户端/第二个服？），堆页被换出是 1.4 s Full GC 的直接原因。确保 `Xmx` + 其他进程 < 物理内存，或关 swap。
  - `ConcGCThreads=1` 太少（并发标记跟不上就退化成 Full GC）：建议 2–3；`ParallelGCThreads` 4→6；可考虑 `-Xms` = `-Xmx`、`-XX:+AlwaysPreTouch`。
  - 跑一次 `/spark heapsummary` 看谁占堆（66 次 Full GC 后堆仍 12/14 GB）。
- **需要用户补的**：今早说的“区块问题”具体现象（哪里/什么时候/截图或 latest.log）；部署 PERF-1+本卡后的新 spark（10 分钟以上，有 AI 战斗）和含 `[ChunkCensus]` 的 latest.log。
- 普查本身：每 5 分钟主线程复制票表（数万张票，约数毫秒）；计算在后台线程。c2me 若改过票表结构，字段读取失败只 WARN 一次并跳过。

## 8 来源
- Paper「Replace ticket level propagator」补丁说明（原版传播器基于光照引擎工具类，替换后玩家移动场景约 4 倍快；占 tick ~10%）：https://ayakael.net/mirrors/papermc/src/commit/2b0d4da807eb63f36df399a10dedcf3fecd812e6/patches/server/Replace-ticket-level-propagator.patch
- Paper「Rewrite chunk system」（Moonrise 前身，分段票传播）：https://ayakael.net/mirrors/papermc/src/commit/c42850dbcc0497afe7be7b2cca9fe421ad6e098e/patches/server/Rewrite-chunk-system.patch
- spark 世界统计取 `getLoadedChunksCount`：https://github.com/lucko/spark/blob/master/spark-minecraft/src/main/java/me/lucko/spark/minecraft/MinecraftWorldInfoProvider.java
- spark protobuf 结构：https://github.com/lucko/spark/tree/master/spark-common/src/main/proto/spark
- C2ME（notickvd、调度）：https://github.com/RelativityMC/C2ME-fabric
