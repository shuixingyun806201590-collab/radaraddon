# spark 11-03：区块索引走栈/重建列表、飞机地高、GPS、VS 读数

- 状态：离线台通过（chunk_index 55、spark_1103b 36，共 12 变异体），未编译、实机待验
- 适用：Forge 1.20.1、VS 2.3、c2me；卡 [PERF-2b](../../docs/ai/tasks/2026-11-03-perf2-spark-hotspots.md)
- 检索词：`chunksFor` `StackWalker` `holders` `ChunkHolderList` `airHeight` `AirHeightAhead` `dirtyCount` `String.matches` `getDouble`
- 来源：用户 11-03 spark（集成服 1 人，MSPT 9）

## 事实与根因
1. PERF-1 的 `chunksFor` 每次新建 holder 列表（3.70%）并 StackWalker 认调用者（1.03%）；列表只在索引或 visible map 变时才会变。
2. `genHeight` 备忘录对同一键已去重；剩下 1.51% 是飞机每 5 s 探一个**新** 64 格格心，在主线程建噪声列。"同一批列反复算"不成立。
3. GPS 每列重数常驻图块 dirty；`dimension` 每次编译正则；`getDouble` 每次拼类名键；`getShipPos` 白读两种坐标。

## 修复与无效尝试
- tickChunks 的 getChunks 调用点前标记后清除（ThreadLocal，chunksFor 第一行取走）；VS/其他仍走栈。列表键＝索引 version+visible 实例+size，自检那次重建比较。
- 飞机下一次探针的格心交给 ShipDepthWorker 预算；genHeight 照旧计额度、入备忘录，只换"谁来建这条列"，前 64 个与活生成器比。
- 不要：整个 tickChunks 期间置标记（随机刻里别人的 getChunks 会拿错答案）；只看 visible 实例（就地改 map 会漏）；后台答案不计额度（改飞机行为）；舵扫描改用 holder 的 full future（过渡期与 getChunkNow 不等价）；缓存 DsSurfaceSense（读联合态，同 tick 会变）。

## 下次如何验证
1. `python tools/ai/test_chunk_index.py`、`test_spark_1103b.py`（`--no-mutations` 快跑）。
2. 同场景 spark：chunksFor、genHeight、GpsAtlasCache.observe、getDouble 降；出现 `radaraddon-base-height-ship` 线程算 AIR。
3. 日志无 `[ChunkIndex] reused holder list differs`、无 `[AirHeightAhead] … off`。

## 定位入口
`world/ChunkHolderIndex.java`、`world/ChunkHolderList.java`、`world/ChunkScanCaller.java`、`mixin/perf/MixinServerChunkCacheScanMark.java`、`ai/ship/AirHeight*.java`、`campaign/CampaignTerrain.java` genHeight/offerAir、`gps/GpsAtlasCache.java`、`vs2/VS2ReflectionHelper.java` getDouble。
