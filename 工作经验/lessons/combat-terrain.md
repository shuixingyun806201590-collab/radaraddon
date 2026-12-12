# 交战后 ItemEntity 与收轮地形
1.20.1 Forge 47.3.32，3e4479f7e。旧采样 1797068326245 第 362457 ms 后 2543 ms 内 16 个单次交换帧平均分配 43.44 MB。栈见 ItemEntity 移动查询。不能由此推断物品占全部开销。
- DestructionDrops.roll 拒绝 VS 方块本体，setBlock 的 onRemove 仍可触发箱子掉落，邻接更新也可能创建物品。只改 loot 概率无法覆盖。按爆炸快照判定，在对应移除及邻接回调内用线程局部计数拦截新物品并 finally 复原，勿清扫周围物品。新事件钩子不覆盖其他模组稍后自发的抛物。
- ChunkMap 半径零需要显式排除中心。LocalPlayer.tick 首个 hasChunkAt 会跳过乘客更新，需核对正式方法名及真实乘坐输入。实体移交和地形恢复分开测试。
- 离线测试、例外、采样命令和实机待验见[任务卡](../../docs/ai/tasks/2026-12-12-combat-terrain.md)。单次交换少于 100 帧只看均值和尖峰，另取长窗口测 1% low。

- DH 2.4.5b 的 GLProxy 每次提交展开 Thread.getStackTrace，只在异常时消费。可保留 Throwable 延迟展开，不能重试失败任务。GLVertexBuffer 首次 BUFFER_STORAGE 上传允许沿用新建空 ID，但已分配的不可变存储、映射或类型切换不得套用。用真实 GL 读回及 ID 生命周期核验。队列微测不代表整帧。

- 共享 endBatch 的调用者未必生成全部顶点。按 usage 和实际剩余字节拆开测，保留原绑定、索引、绘制顺序和静态存储。5060 Laptop 大批次命名上传局部收益见任务卡，不能据此推断整帧。近景仅全 null 窗口可短暂复用，已加载空块可能原地更新，需逐帧重查。

- [C2ME 主线程等待与地形计算](../../docs/ai/tasks/2026-12-12-server-chunk-waits.md)。beforeAwaitChunk 标记同步目标后仍要等待。检查整个前缀调用链，不能仅凭 park 归因到 C2ME，也不要把多 worker 汇总时间当墙钟。刚失座时要看玩家同维度的近期移动记录，只延后缺列的那次湿空气检查。区域密度批量采样复用可变上下文，比较坐标值，跨界逐点处理，保留 marker 结构等价和世界过期检查。
