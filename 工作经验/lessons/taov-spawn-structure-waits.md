# TAOV 刷船：中心 FULL 仍可能同步等待结构起点

- 2026-12-03；MC 1.20.1 / TAOV 0.7.21。状态：源码反例与实际依赖单类编译通过，游戏待验。
- 检索词：404ms 刷船 isInAvoidedStructure STRUCTURE_REFERENCES STRUCTURE_STARTS 邻区块 FULL。
- 依据：[四项性能卡](../../docs/ai/tasks/2026-12-03-ai-runtime-perf-four.md)、test_taov_spawn_nonblocking.py。

TAOV 的保护结构查询使用 StructureManager.getStructureWithPieceAt。中心区块的结构引用会指向其他区块；fillStartsForStructure 随后同步取那些起点的 STRUCTURE_STARTS。因此只在中心 getChunkNow 非空后放行，不能保证整个调用不等待。

修复先读中心的已加载引用，只对保护标签匹配的结构检查起点。任何必需区块未就绪都保持 avoided=true 并异步发票；全部已加载再交回原版，让原版决定结构片段是否覆盖刷船点。未知不能当安全，也不能禁掉所有结构查询。

请求必须有待处理数、每 tick 数和寿命上限，否则随机候选不断变化会把同步尖峰变成后台生成洪峰。本补丁每世界 2 新请求/tick、32 待处理、200 tick 超时，不重复续期。预算拒绝仍不可刷。

测试运行真实 Mixin 方法体，旧中心检查在“中心已加载、结构起点未加载”失败；新补丁通过标签筛选、负坐标、重复/过期/回拨、跨世界、预算耗尽等情况。受控世界不是游戏织入，也不证明刷船 TPS；AISchematic 单次建船仍可能很重。

## 同次刷机的其他路径（12-03）
原生采样还命中 AIPool.create1Block 的 VS 组装、AISchematic.repairFullChunk 的 getChunkBlocking；保护结构就绪并不代表这两处不会等块。池预热错峰也不等于拆开单次组装。

TaovAiBridge.forceTeleportTo 曾自行构造 ShipTeleportDataImpl，将 minecraft:overworld 传入要求 VS 维度编号的接口；实机出现 destLevel=null 后走回退。原有 VS2ShipOps 统一路径已处理 minecraft:dimension:minecraft:overworld。桥接改走 VsPhysics.teleportPose，保留完整姿态，拒绝/异常时不再重复写姿态。18项方法体接线检查及旧代码反例通过；新桥接运行待验。该异常不证明存档维度损坏，也没有证据说明它解释数秒组装或 FPS 降低。
