# 精确原生列缓存：独立审查与接入验证

日期：2026-12-09。审查者：continent_history。工作树真实远端基线：`0d2afa2a68483f0a8768df924c93a751f4087068`。

## 结果与适用范围

最终生产采用 `ContinentNativeColumns` / `ContinentNoiseChunk` 的**16×16空间buffer内按需计算4×4水平cell**版本，复用每线程独立的原生NoiseChunk。独立精确性检查与接入 `ContinentTransitionSampler` 后的最小回归均通过。最终恢复的全部23个编译Java文件，与此前4×4接入轮冻结SHA完全相同；因此复用该轮证据，没有重跑不变的广覆盖测试。对照见 [恢复指纹核对](native-batch-restoration-sha256.txt)。

- 独立 helper：**23,654 项断言通过**，10.507秒。
- 实际 sampler 接入：**10,770 项断言通过**，4.924秒。
- 测试前、编译后、运行后自动核对源码 SHA 相同，避免并发改源与编译时点不一致。计数/耗时来自各自归档日志。

这些耗时属于正确性测试。**真实FarMesh冷过渡tile仍约1.824秒，尚未回到直接旧TERR2参考约98.6毫秒的量级；精确性通过不等于完整性能验收。**同一次独占CPU测量中，立即复访约2.77毫秒且没有新高度对/建图，区外约19.4毫秒且不启动原生过渡采样。原始结果见 [实际Maker计时](../continent-islands-20261209/farmesh-native-cell-timing-output.txt)，不等同海猴整包FPS/TPS。

整16×16提前求顶候选虽然精确性通过，密集冷tile只改善约18%，但稀疏单列成本约为独立原生列的8倍，因此不采用。其原始报告、日志、SHA及专属测试contract单独保存在 [未采用实验](experiments/eager-16x16/README.md)，不计入最终通过数。

## 必须保持的原生语义

审查以本会话官方 Minecraft 1.20.1 jar 的 `NoiseBasedChunkGenerator.iterateNoiseColumn`、`NoiseChunk`、`NoiseChunk.CacheOnce` 实际 bytecode 为依据。

1. 噪声对象可变。每线程独立LRU，单分支最多64个16格buffer；NoiseChunk/interpolator/aquifer在buffer存活期间保留，始终只属于当前线程。
2. 一个 buffer 只 `initializeForFirstCellX` 一次，保持同一次 interpolation 生命周期。原版初始化会把 point counter 重置为0，却不重置既有 CacheOnce 值；不能逐列 stop/reinitialize 后假定缓存自动失效。
3. 相邻X cell前进使用swap+advance；后退或跳跃必须依次填目标左片、swap、填目标右片。仅advance不会补齐左片。该切片顺序已经随机访问与cache_once反例核对。
4. 负坐标仍用 floorDiv/floorMod。下降高度、OCEAN_FLOOR_WG predicate、null→defaultBlock、空列返回、海平面与严格 lava cutoff 与原版列采样一致。
5. public 空 Beardifier 提供与原版 protected 零贡献 marker 等价的结果；生产路径不通过反射或新增 access transformer 访问该 marker。
6. 一次原生selectCellYZ已经计算cell内密度。每个水平cell首次被请求时，沿真实NoiseChunk/aquifer一次下降求出该cell的16列准确顶面；其他cell继续保留未计算sentinel直到被请求。没有插值邻列高度或缩减精度。
7. RuntimeException或Error会传播，并移除整个损坏buffer，包括此前已经写入的部分tops；后续请求必须新建原生状态，不能只清失败的一列。
8. ThreadLocal 的 value 类型为静态实现类，值不反向持有外层 helper/ThreadLocal key；不会因这个引用环阻止旧实例回收。helper 输入为 detached settings/RandomState，不保留 ServerLevel/ChunkAccess。
9. sampler 在构造与采样阶段绑定同一不可变快照，完成后再次检查 current；共享的2048项结果缓存只写完整、仍属于当前世界的两分支高度。

## helper 的独立 oracle

`NativeHeightCacheReview` 直接构造生产 helper，以每点真正调用的原版 `NoiseBasedChunkGenerator.getBaseHeight(OCEAN_FLOOR_WG)-1` 为 oracle，没有复制生产扫描实现。

测试5套有效输入图：官方 OVERWORLD、官方 AMPLIFIED、实际私有 TERR2-v2，以及两个专门破坏缓存假设的测试密度图（cache_once；interpolated+cache_once）。后两者在319顶层、无实心列及中间高度之间剧烈变化，用于暴露顺序/旧计数/切片问题，不代表用户群岛整包。

每套图655个唯一位置，涵盖四个旧过渡反例、大陆高山/河流附近、正负坐标和16格边界：

- 三轮随机次序和重复读取，所有高度与 oracle 精确相同。
- 同一 helper 被四线程同时使用，每线程不同次序，结果精确相同；worker 不改变主线程的 buffer 集合。
- 超过64 tile 的访问序列逐步检查容量；淘汰后回访负坐标 tile 只重建一次，仍与原生相同。
- RuntimeException 与 Error 都会传播并删除失败 buffer；重试与原生相同。

原始结果：[native-cache-checks.txt](native-cache-checks.txt)、[native-cache-compile.txt](native-cache-compile.txt)、[native-cache-source-sha256.txt](native-cache-source-sha256.txt)。随后测试工具增加API初始化复用与部分batch故障反例，生产helper没有变化；新增测试在下述integration轮执行。因此最终工具重新单跑helper的断言数可能多于该历史轮，未倒改归档计数。

## sampler 接入后的最小回归

不重复已通过的1,156列广覆盖窗口；检查新缓存能影响的入口与状态：

- 四个见证中心各3×3，共36个实际生产 combined native columns；无可见顶壳、无高悬流体，中心高度仍为83/66/106/145。
- 两套原生成器各12个近内/外边界列，共24列的完整384高度 BlockState/流体与对应原分支相同。
- sampler 高度与分别独立采得的原生两分支高度组合逐位相同。
- 四线程共享一个 sampler，256个唯一列产生256项不可变结果；原生 buffer 共8个（每线程/每分支各1），主线程0个，不借用 worker 的可变对象。
- 继续验证2048项结果 LRU、淘汰后准确重采、INITIAL不启动native采样、同列384个 FINAL 高度只采1 pair。
- 在真实 native worker 中途切换世界，旧任务取消且旧结果不进入缓存；关闭快照拒绝区域 sampler。
- 针对延迟批次加入**第129次密度调用故障**：反射仅用于测试观察，确认异常前真实tops已部分写入；异常后整个buffer从LRU删除，重建后与原生相同。未在生产算法中增加测试分支。

原始结果：[native-integration-checks.txt](native-integration-checks.txt)、[native-integration-compile.txt](native-integration-compile.txt)、[native-integration-source-sha256.txt](native-integration-source-sha256.txt)。两轮采用相同的生产4×4源码；最终生产及测试工具逐字节恢复到integration轮实际编译与运行的版本。

## 复现

```text
python tools/ai/islands_transition_review/run_production.py --native-cache --runtime <official-1.20.1-runtime> --output <scratch-output>
python tools/ai/islands_transition_review/run_production.py --native-integration --runtime <official-1.20.1-runtime> --output <scratch-output>
```

源码：`NativeHeightCacheReview.java`、`NativeSamplerIntegrationReview.java`，并复用已经验证的 `PrivateTerrainFixture` 与 `ProductionTransitionReview` oracle 工具。正式测试依赖 Mojang 官方 jar、官方映射与原始 bundled libraries，没有替换 Minecraft runtime 类。

所有最终复现工具（含 Python 驱动）的冻结指纹另存 [review-tools-sha256.txt](review-tools-sha256.txt)；各轮实际编译的 Java 文件指纹分别保存于对应 source-sha256 文件。

编译仍为 `-source 17 -target 17`；Forge 全启动、整包 reobf/部署、用户原始群岛生成器不在本模块证据范围。原始过渡图广覆盖及其限制见 [production-review.md](production-review.md)。
