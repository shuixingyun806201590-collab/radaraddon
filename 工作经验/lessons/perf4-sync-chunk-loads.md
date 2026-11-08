# hasChunk 守卫挡不住同步加载；UNKNOWN 票不等于加载

- 状态：类型检查与替身过，游戏待验（2026-11-08）
- 适用范围：Forge 1.20.1 服务端主线程；本模组 tick / 扫描 / BE 路径
- 检索词：`TicketType.UNKNOWN` `getChunkBlocking` `hasChunk` `hasChunkAt` `isLoaded` `getChunkNow` `LoadedBlocks` `m_8602_`
- 来源：[PERF-4](../../docs/ai/tasks/2026-11-08-perf4-sync-chunk-loads.md)；spark k4o903l3G9 / FbogwVWBFr；javap `ServerChunkCache.getChunkFutureMainThread`

## 事实与根因
1. `Level.hasChunk/hasChunkAt/isLoaded` 只看票等级。正在加载的区块也能通过，之后的 `getBlockState/getHeight/getChunk(x,z)` 在 `getChunkBlocking` 里等。Forge 的 `Entity.setPosRaw` 也会同步取区块。
2. 主线程 `getChunk(..., load=true)` 只要没命中 4 格缓存，就先挂一张 UNKNOWN 票，不管区块是否已经 FULL。所以 UNKNOWN 计数里混着普通读；只有“未 FULL”的那部分是加载或生成。
3. forced 票 459 张，但 `/forceload query` 只有 17 个：多数 forced 票不是 `setChunkForced` 来的。

## 修复与无效尝试
- `world/LoadedBlocks`：在服务端主线程上走 `getChunkNow`，直接读 `LevelChunk`；客户端、假世界、非主线程照旧读（`getChunkNow` 在非主线程总是 null）。
- 6 个 spark 点按卡退化；12 处 BE 扫描改走 `LoadedBlocks.chunk`。
- 无效试法：把服务端路径上其余 174 处守卫一次性机械替换。类型检查通过，但很多模块测试各带一套替身，编译真实源文件时找不到 `LoadedBlocks`，还有“函数体不变”的源码契约，所以已撤回。这批守卫要分模块随测试一起改（PERF-4 第 6 段）。
- 普查：UNKNOWN、forced 票、`setChunkForced(true)` 分别按每秒 20 次预算抽样调用方类名。UNKNOWN 分“全部 / 未 FULL”两列排名。forced 按 32×32 区块区域聚合。同名不同实例的票类型用 `#hash` 区分。
- 没做：守卫通过后用 `Level.getBlockState` 读已加载区块仍会挂 UNKNOWN 票（只记账、不加载），所以“全部”那列里本模组仍会出现，要看“未 FULL”那列。

## 下次如何验证
1. `python tools/ai/test_perf4_sync_chunk_loads.py`；`PERF4_ROOT=<基线检出>` 可在旧代码上看到失败。
2. 游戏内 `/radar_chunks`：看 “chunk not FULL” 排名里是否还有 `com.yourname.radaraddon`，以及 forced ticket adds 的来源。

## 定位入口
`world/LoadedBlocks`、`world/ChunkTicketSources`、`world/ChunkTicketCensus`、`mixin/perf/MixinDistanceManagerCensus`、`mixin/perf/MixinServerLevelForcedCensus`
