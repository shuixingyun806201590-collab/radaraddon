# 区域大陆过渡：生产图广覆盖验证

日期：2026-12-09。审查者：continent_history。真实远端基线：`0d2afa2a68483f0a8768df924c93a751f4087068`。

后续精确原生列缓存替换了逐点重建原生噪声对象的实现。本文记录该性能改动前生产区域图的广覆盖结果；图的 FINAL/INITIAL 语义未改，新增缓存的逐列等价性、并发/异常/epoch及实际 sampler 最小回归见 [native-cache-review.md](native-cache-review.md)。没有将本文耗时作为缓存优化后的 FarMesh 性能证明。

## 结论

最终生产实现通过本次独立真实 Minecraft 1.20.1 模块验证：**293,598 项断言，2,312 次完整 native column 读取，49.810 秒**。四个直接混合密度会产生明显顶壳/悬空断层的区域，共 1,156 列，采用当前生产 `ContinentWorldOverlay.combine`、`ContinentRegionDensity`、`ContinentTransitionSampler` 后无可见顶壳，无高于地面和海平面的悬空流体。

这里没有复制生产混合算法或替换生成器。测试直接解码实际19个私有 density JSON 和私有 settings，绑定原 seed=12345 的 guide.bin，在官方 Minecraft 的 `NoiseBasedChunkGenerator`、`RandomState`、`NoiseChunk`、aquifer、`getBaseColumn`、`getBaseHeight` 上调用真正生产图。全局 `ZoneTerrain`/`ContinentTerrain` 被清空，区域图必须使用已捕获的快照。

官方 OVERWORLD 和 AMPLIFIED 是明确标识的两个原生成器测试输入；**它们不是用户尚未提供的破碎群岛整合包**。本结果不能证明缺失整包的真实配置、其额外 feature/carver 或 Forge mixin 启动时序已实测。

## 与被否定方案的关系

[transition-density-counterexample.md](transition-density-counterexample.md) 保存了最早的直接最终密度混合反例和实验性高度剖面结果。该候选曾产生1格厚顶盖，最大额外相邻落差197格，不适合仅凭权重端点/有限密度值验收。

最终生产版本只在 `64 < d < 240` 的 **FINAL** 使用独立原生分支高度的单调剖面。**INITIAL 保留廉价的两图标量混合**；它没有为 aquifer 辅助高度查询重复启动原生高度采样。该决定与曾通过的实验设计一致，但下表是重新运行最终生产实现所得，不以实验候选冒充生产证明。

| 原生成器 | 旧反例中心 x,z | 原始顶面 | 大陆顶面 | 最终生产顶面 | 可见顶壳 |
| --- | --- | ---: | ---: | ---: | --- |
| OVERWORLD | -33175,3825 | 110 | 49 | 83 | 无 |
| OVERWORLD | -32781,2761 | 80 | 47 | 66 | 无 |
| AMPLIFIED | -32213,11177 | 117 | 56 | 106 | 无 |
| AMPLIFIED | -31519,2545 | 268 | 52 | 145 | 无 |

每个中心检查17×17窗口，各生成器578列。OVERWORLD 最大额外相邻高差1格；AMPLIFIED 为3格；四窗口均无高悬流体。“可见顶壳”指地面顶部实心层下存在海平面以上、露出相邻地表的至少2格空气间隙；这是具体反例检验，不能扩大为任意地形三维连通性的数学证明。

## 端点与原世界保持

每个原生成器检查288个完整端点列：12条多边形边，每边取三个沿边位置，覆盖近似距离240.25、244、248、256、272的外侧列，以及0、32、63.75的内侧列。坐标依真实距离表筛选到正确一侧，不用理想解析距离冒充实际采样分支。

- 每列完整384高度的 `BlockState` 与对应原始/完整大陆分支相同：**0方块差异，0流体差异**。
- 同列15个 router 分量，在8个高度逐位比较相同。
- 实际 `OCEAN_FLOOR_WG` 高度相同。
- 原生成器的 noise settings、默认方块/液体、surface rule、spawn target 对象保持原引用。

近边界的 native NoiseChunk 会预取相邻列，端点检验仍触发442次辅助 native pair/生成器。不能据此宣称“区外原生列完全不计算过渡邻列”；被证明的是这些实际端点列的最终完整方块与流体未改变。远区分支跳过和 marker visitor 的专项计数由另一个生产专项负责。

差异 TSV 只含表头，原始证据见 [production-overworld-endpoints.tsv](production-overworld-endpoints.tsv)、[production-amplified-endpoints.tsv](production-amplified-endpoints.tsv)。

## 缓存、取消与关闭范围

实际生产 sampler/图验证：

1. 同一列384个高度的 INITIAL 计算产生0次 native height pair；FINAL 384次只产生1 pair，且剖面随高度单调。
2. 连续2,051个位置后，实际 LRU 缓存大小恰为2,048。最近位置命中不增加采样；已淘汰的首项恰增加1 pair。
3. 在实际 native worker 的分支密度计算中用测试同步点阻塞，主线程切换 active world，再放行计算。旧任务抛出 `CancellationException`，旧采样器没有将结果加入缓存，cache size=0。同步 wrapper 只协调测试时序，包裹的密度图和 native generator 仍是真实实现。
4. 发布空 table/guide 的关闭快照后，不能构造区域 sampler；绑定关闭快照时 `full`/`affected` 均为 false，不借用其他世界全局地形。

## 复现与界限

```text
python tools/ai/islands_transition_review/run_production.py --runtime <official-1.20.1-runtime> --output <scratch-output>
```

工具：`ProductionTransitionReview.java`、`PrivateTerrainFixture.java`、`run_production.py`。本机依赖目录 `/workspace/scratch/9486b68cb995/continent-real-runtime`，含 Mojang 官方 server jar 的官方映射版本和原始 bundled libraries。未伪造 Minecraft runtime 类。

- [production-checks.txt](production-checks.txt)：完整运行输出。
- [production-compile.txt](production-compile.txt)：实际模块编译输出。
- [production-source-sha256.txt](production-source-sha256.txt)：本次验证的关键生产与测试源码指纹。

编译使用 `-source 17 -target 17`（当前 JDK 缺 `ct.sym`，没有把此结果写成 `--release 17` 验证）。没有 Forge 全启动、getter mixin 注入、整合包完整构建/部署、用户原群岛包或存量区块重生成证据。过渡带内部使用单调高度剖面，因此该带内部的原有洞穴密度形态不承诺保留；外侧/完整大陆端点使用真实原分支。
