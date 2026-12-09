> **未采用的实验记录。** 本文保留当时整 16×16 预计算版本的结果；最终生产选择已验证的 4×4 延迟批次。最终结论见 [正式审查报告](../../native-cache-review.md)。

# 精确原生列缓存：独立审查与接入验证

日期：2026-12-09。审查者：continent_history。工作树真实远端基线：`0d2afa2a68483f0a8768df924c93a751f4087068`。

## 结果与适用范围

最终生产 `ContinentNativeColumns` / `ContinentNoiseChunk` 的**每16×16 tile 一次按X正序完整求顶、完成后只保留整数高度**实现通过独立精确性检查；接入 `ContinentTransitionSampler` 后，针对本次缓存变化的最小回归也通过。最终证据已替换此前按请求逐个4×4 cell 填充的中间版本。

- 独立 helper：**24,301 项断言通过**，14.097秒。
- 实际 sampler 接入：**10,773 项断言通过**，5.521秒。
- 测试前、编译后、运行后自动核对源码 SHA 相同，避免并发改源与编译时点不一致。计数/耗时来自各自归档日志。

这些耗时属于整套正确性测试，**不是 FarMesh 冷 tile 性能指标**。冷 tile 速度由实现者在其他 Java 测试全部退出后独占测量，不能用本报告的运行总时长替代。完整 tile 预计算会增加“一个tile只查一列”的工作量；必须同时评估密集真实 tile 的收益与稀疏请求成本，不能只凭构图次数减少推断所有场景更快。

## 必须保持的原生语义

审查以本会话官方 Minecraft 1.20.1 jar 的 `NoiseBasedChunkGenerator.iterateNoiseColumn`、`NoiseChunk`、`NoiseChunk.CacheOnce` 实际 bytecode 为依据。

1. 噪声对象可变。每线程独立 LRU，单分支最多64个16格高度 tile；构造期间的 NoiseChunk/interpolator/aquifer 只属于当前线程，成功后丢弃，缓存只保存完整结果。
2. 一个 buffer 只 `initializeForFirstCellX` 一次，保持同一次 interpolation 生命周期。原版初始化会把 point counter 重置为0，却不重置既有 CacheOnce 值；不能逐列 stop/reinitialize 后假定缓存自动失效。
3. 最终构造只按X正序 swap+advance，每个X切片只填一次；不再让随机请求驱动可变切片往返。之后的乱序请求只索引已经完整计算的高度数组。
4. 负坐标仍用 floorDiv/floorMod。下降高度、OCEAN_FLOOR_WG predicate、null→defaultBlock、空列返回、海平面与严格 lava cutoff 与原版列采样一致。
5. public 空 Beardifier 提供与原版 protected 零贡献 marker 等价的结果；生产路径不通过反射或新增 access transformer 访问该 marker。
6. 一次原生 selectCellYZ 已经计算 cell 内密度。新实现沿原生 NoiseChunk / aquifer 下降，先求每个水平 cell 的准确顶面，依次完成 tile 全部256列后才发布；不是插值邻列高度，也不缩减精度。
7. 构造期间发生 RuntimeException 或 Error，未完成的 tile 不进入 LRU；后续请求必须新建状态。全部256个 tops 完成后才调用 stopInterpolation、清空 NoiseChunk 引用并发布。已发布对象不存在未求得的 sentinel 高度，也不保留原生噪声图。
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
- 检查全部已发布 tile 的256项高度均已完成，且 `noise == null`。

原始结果：[native-cache-checks.txt](native-cache-checks.txt)、[native-cache-compile.txt](native-cache-compile.txt)、[native-cache-source-sha256.txt](native-cache-source-sha256.txt)。

## sampler 接入后的最小回归

不重复已通过的1,156列广覆盖窗口；检查新缓存能影响的入口与状态：

- 四个见证中心各3×3，共36个实际生产 combined native columns；无可见顶壳、无高悬流体，中心高度仍为83/66/106/145。
- 两套原生成器各12个近内/外边界列，共24列的完整384高度 BlockState/流体与对应原分支相同。
- sampler 高度与分别独立采得的原生两分支高度组合逐位相同。
- 四线程共享一个 sampler，256个唯一列产生256项不可变结果；原生 buffer 共8个（每线程/每分支各1），主线程0个，不借用 worker 的可变对象。
- 继续验证2048项结果 LRU、淘汰后准确重采、INITIAL不启动native采样、同列384个 FINAL 高度只采1 pair。
- 在真实 native worker 中途切换世界，旧任务取消且旧结果不进入缓存；关闭快照拒绝区域 sampler。
- 针对完整构造加入**第129次密度调用故障**：反射只用于测试观察，确认构造尚未完成时 LRU 内没有该 tile；异常后仍没有半成品，重建后的结果与原生相同。这里验证新的“完成后发布”契约，没有强求旧版本“已发布部分tops可见”的行为。未在生产算法中增加测试分支。

原始结果：[native-integration-checks.txt](native-integration-checks.txt)、[native-integration-compile.txt](native-integration-compile.txt)、[native-integration-source-sha256.txt](native-integration-source-sha256.txt)。独立 helper 与 integration 均基于同一冻结的最终 eager 源码，分别验证完整 oracle 与实际调用链。

## 复现

```text
python tools/ai/islands_transition_review/run_production.py --native-cache --runtime <official-1.20.1-runtime> --output <scratch-output>
python tools/ai/islands_transition_review/run_production.py --native-integration --runtime <official-1.20.1-runtime> --output <scratch-output>
```

源码：`NativeHeightCacheReview.java`、`NativeSamplerIntegrationReview.java`，并复用已经验证的 `PrivateTerrainFixture` 与 `ProductionTransitionReview` oracle 工具。正式测试依赖 Mojang 官方 jar、官方映射与原始 bundled libraries，没有替换 Minecraft runtime 类。

所有最终复现工具（含 Python 驱动）的冻结指纹另存 [review-tools-sha256.txt](review-tools-sha256.txt)；各轮实际编译的 Java 文件指纹分别保存于对应 source-sha256 文件。

编译仍为 `-source 17 -target 17`；Forge 全启动、整包 reobf/部署、用户原始群岛生成器不在本模块证据范围。原始过渡图广覆盖及其限制见 [production-review.md](../../production-review.md)。
