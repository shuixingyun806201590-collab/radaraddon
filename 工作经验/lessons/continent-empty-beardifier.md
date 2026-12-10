# 大陆独立采样不要直接构造空 Beardifier

- 适用：MC 1.20.1，Integrated API 1.5.3，ContinentNativeColumns；2026-12-10。
- 症状：EnhancedBeardifierData.getEnhancedRigidIterator() 为 null；大陆过渡高度查询、DH 世界生成、保存、停服均可沿相同调用链失败。
- 证据：海猴当次 latest.log 16033、16254、17494、21567；实际 Integrated API jar 的 BeardifierMixin/EnhancedBeardifierHelper 字节码，任务卡 [记录](../../docs/ai/tasks/2026-12-10-continent-beardifier-crash.md)。
- 原因：直接 `new Beardifier(empty iterators)` 在纯原版等效零贡献，但结构模组会向该类注入额外状态，只有 `forStructuresInChunk` 工厂路径才初始化。空原版迭代器不能保证模组扩展状态有效。
- 修复：只有独立、无结构的采样使用无状态 `DensityFunctions.BeardifierOrMarker` 零实现；单点/数组/上下界均为零，与原版独立高度查询的 BeardifierMarker 一致。真实区块仍正常走结构工厂。
- 不采用：吞异常返回假高度、关闭全部结构/线程模组、给第三方字段反射补丁；这些会隐藏失败或扩大影响。
- 验证：真实 MC 噪声专项 40 项通过，含原版/放大化、负坐标、区块边界、日志附近、反向访问、4 线程共享采样器。纯 Java 检查未加载 Integrated API Mixin，整合包进入大陆/退出仍需实机复测。
- 同次 PalettedContainer 并发异常在矿物生成和异步保存期间出现；未证明同根因，不宣称随此修复消除。
