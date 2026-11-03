# PERF-2b spark 11-03 本模组热点：同样结果，少算

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 11-03 spark（集成服 1 人，平均 MSPT 9，29 次 >50 ms 尖峰）；"这次只优化和我们模组直接有关的代码"
- 执行：Claude（PERF-2 子会话）；允许替代：无
- 准入：推送 GitHub；离线 javac 台（本容器无 gradle/MC）
- 审查：主会话 Claude；不是执行会话
- 基线：`integrate-20261014@1ea59fab`（在 7c1cab55 上开发，交付前变基）｜ 分支：`perf/spark-1103b`
- 构建负责人：Grok 4.6（合整合线后 `reobfJar --offline` 含 sealCores）
- 部署：本卡不部署、不合线、不开 PR
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无区块索引/地形条目；经验：[chunk-holder-scans](../../../工作经验/lessons/chunk-holder-scans.md)、[perf2-terrain-spawn](../../../工作经验/lessons/perf2-terrain-spawn.md)
- 不许碰：VS 物理 preTick、ControlCraft、TAOV、Create 自身开销；Registry ID、NBT、SavedData、网络协议；上一轮已修的 ChunkLineLoaded / CampaignRoadJournal

## 1 目标与玩家可见结果
spark 里本模组的 6 个热点降下来；区块 tick、战役飞机、TAOV 舵、DS 舰、GPS、VS 读数的**结果与改前一致**（同样的 holder 集合、地高、舵、读数）。玩家只看到 MSPT 降。

## 2 已证事实（基线文件:行）
| # | spark（忙碌时间 %） | 根因 |
|---|---|---|
| 1 | `ChunkHolderIndex.chunksFor` 4.96：`holders` 3.70、`ChunkScanCaller.classify` 1.03 | 每次调用新建 ArrayList、逐个从 visible map 取 holder（`ChunkHolderIndex.java` holders）；每次 `StackWalker.walk` 认调用者（`ChunkScanCaller.java`）。调用者 tickChunks 4.40、VS postTick 0.56，每 tick 每维度各一次 |
| 2 | `CampaignRuntime.move→clearStep/airHeight→genHeight→getBaseHeight` 1.51 | genHeight 备忘录**已去重**同一 4 格键；剩下的是飞机每 100 tick 探一次**新**的 64 格格心（异步高度服务没覆盖时），每次未命中在主线程建一条噪声列。"同一批列反复算"在代码里找不到证据（键与备忘录都对） |
| 3 | `TaovHelmPenaltyFix.rescanTaovHelms→LoadedChunkScan→getChunkNow` 1.09 | 每 30 tick 对所有已加载区块 `getChunkNow` 找舵 |
| 4 | `DsSurfaceSense.of` 1.23（picture 0.35、clearLos 0.34、pickBvrShip 0.31） | 每舰每 tick 现算；`DsShipBrain.tickShip` 里 `tickSurface` 返回 false 后 engaged 分支会**同 tick 再算一次** |
| 5 | `GpsAtlasService.sample` 0.79：`observe` 0.46（`dirtyCount` 0.14、`tile` 0.15）、`String.matches` 0.10 | 每列 observe 重数全部常驻图块的 dirty；`GpsMapRules.dimension` 每次编译正则 |
| 6 | `VS2ReflectionHelper.getDouble` 0.79、`getShipPos` 0.45 | getDouble 每次拼 `className#name` 当键；getShipPos 船坞值非空时仍白读 transform 和 AABB |

## 3 设计（定死）
1. `mixin/perf/MixinServerChunkCacheScanMark`：tickChunks 里 `ChunkMap.getChunks()` 的 INVOKE 前标记（ThreadLocal 存该 ChunkMap）、后清除（dev+SRG，`require=0`）。`chunksFor` **第一行**取走标记；有标记即 TICK_CHUNKS，无标记（VS、其他人、未织入）照旧走栈。`ChunkHolderList`（顶层）缓存 holder 列表，键＝索引 version（每次 note、每次遗忘位置都 +1）＋visibleChunkMap 实例＋size；自检的那次（前 64、之后每 256）同时重建并逐个比较（同一对象同顺序），不一致记一次 WARN、从此每次重建。保留 PERF-1 预热检查与 `-Dradaraddon.chunkIndex`；复用另有 `-Dradaraddon.chunkIndexReuse=false`。
2. `ai/ship/AirHeightPrefetch`（纯类）+`AirHeightAhead`+`AirHeightLive`：clearStep 在探针被推迟时、以及每次拿到高度后（下次探针的位置 p+v·5 s）把那个 64 格格心交给 `ShipDepthWorker`（新 job kind AIR，算 WORLD_SURFACE_WG；RD-1 原版门控，自建生成器）。genHeight 未命中时照旧先 `chargeProbe`、后 `memo.put`，只把"建这条列"换成精确列号对上的后台答案；前 64 个及之后每 256 个与活生成器比对，一次不同就本世界关闭。上限 1024 答案/1024 排队；随 `ShipDepth.forget/clear`（卸载/停服）清。`-Dradaraddon.airHeightAhead=false`。备忘录加只读 `contains`（不计数、不搬代）。
5. `GpsAtlasCache` 维护 dirty 计数（只在 observe 置脏、save 清脏处变；脏块从不被淘汰）；`GpsMapRules.dimension` 预编译 Pattern。
6. `getDouble` 访问器表改 `ClassValue`（`NumAccessByClass`）按名查；`getShipPos` 船坞值非空直接返回，另两个读取只在需要时做。
- 明确不做：3、4（见第 6 段）；不改任何决策逻辑、额度、频率。

## 4 验收（不许删改）
- 1：`test_chunk_index.py` 55 项：tickChunks/VS/LoadedChunkScan 每 tick 与全表一致；标记的 tickChunks 不走栈（`walksAfterWarm ≤ 2·ticks`）；未织入时仍精确；标记没进我们 hook 时下一个调用者拿 vanilla；就地改 visible map 也精确；静止世界大部分复用。变异体：note 不加版本、缓存不看 visible、标记泄漏 → 必须测出。
- 2：`test_spark_1103b.py` air：真实 genHeight/offerAir/备忘录 + 真实 AirHeightPrefetch + 模拟后台（随机延迟、丢弃、失败）与旧 genHeight 比：每次答案、每 tick 探针计数逐位相同；飞机探针主线程建列数下降；坏后台被自检抓住且答案仍同。变异体：无自检、键丢 z、后台答案不计额度、不入备忘录 → 必须测出。
- 5/6：`test_spark_1103b.py`：dirty 计数每步＝重数（含写入预算拒绝）；正则 20 万随机串相同；getDouble 2 万随机接收者值/异常相同；getShipPos 500 组合相同且懒读。各带变异体。
- 回归：`test_perf2_iteration`、`test_perf2_terrain_spawn`、`test_spark_1103`、`test_perf_spark_1101`、GPS 各测试不退。
- 游戏内：再录一份 spark（同场景），对比上表 1/2/5/6 各项百分比；日志有 `[ChunkIndex] on`，无 `[ChunkIndex] reused holder list differs`、无 `[AirHeightAhead] … off`。

## 5 自检
- [x] 已推送：`perf/spark-1103b`（提交见第 6 段）
- [ ] 编译通过：**未跑 gradle**（容器无 MC）；javac 桩编译：PERF-1 全部生产类+新 mixin、GpsAtlas 全部、ai/ship 深度/预取类、抽取的 genHeight/getDouble/getShipPos
- [x] 相关测试全跑（第 6 段）
- [x] 变异体在缺闸门时失败（相当于旧/错代码失败）
- [x] 无吞异常；新静态状态：ThreadLocal 标记每次调用后清；AirHeightAhead 随卸载/停服清
- [x] 协议 / 存档键 / 注册 ID：未改（mixin 配置加一项 perf）
- [x] 不违反 PERF-1 不变量（索引仍自检、出错回 vanilla）

## 6 结果
- 做了 1、2、5、6。预计省（忙碌时间）：1 约 4.5%（复用省 holders 3.70 的大部分，tickChunks 不走栈省 classify 约一半）；2 约 1%（台架里飞机探针主线程建列 −69%，视航线与预取命中）；5 约 0.25%；6 约 0.6%。**均为估计，运行待验。**
- 测试：`test_chunk_index` 55/0（含 3 个变异体）；`test_spark_1103b` 36/0（含 9 个变异体）；`test_perf2_iteration` 6/0；`test_perf2_terrain_spawn` 42/0；`test_spark_1103`、`test_perf_spark_1101`、`test_campaign_ensure_backoff`、`test_vs_dense_terrain`、GPS atlas/engine/storage/seed/shared 全过。`test_ai_terrain_tickets`（缺老提交 d80e5dcd）与 `test_campaign_threat_hud`（launchers face）各 1 项失败，**基线同样失败**，与本卡无关。
- 没做 3：结果要"同样找到的舵"。精确又便宜的办法只有按 BE 增删事件维护舵所在区块（LevelChunk.setBlockEntity 钩子+定期全扫自检），这要再加一个热路径 mixin，且 getBlockEntities() 是可变 map、别的模组可直接改；直接拿 holder 的 full future 代替 getChunkNow 在加载/卸载过渡期不等价。留待单独卡。
- 没做 4：`DsSurfaceSense.of` 读世界（射线、船位、RWR）与 `DsJointTasks.publish` 刚写入的 WORLDS 联合态，同 tick 两次调用之间状态会变，缓存无法证明不变；纯函数部分占比小。建议单独卡：先证明 `tickSurface` 返回 false 时第二次调用的输入不变，再复用快照。
- 交接：AGENTS_HANDOFF 已满（6142/6144），本卡结果请主会话登记。
- 运行未验：全部。

## 7 风险与未知
- 1 假设 visibleChunkMap 只整表替换（LoadedChunkScan 同样假设）；若 c2me 就地改且同时"未登记地换 holder"，只能靠抽样自检发现（测试 inplace 模式覆盖了有登记的情况）。
- 1 的标记只覆盖 tickChunks；VS postTick 仍走栈（VS 的 invoker 由 Mixin 生成，不好安全挂钩）。
- 2 的收益取决于预取位置命中（转弯、服务命中时预取浪费在后台线程）；后台队列与舰船共用 4096。
- getDouble 旧表按类名做键：同名不同加载器的类原来会互相串（抛异常→null），现在各自正确；实际不存在这种类。

## 8 审查结论
（待主会话）
