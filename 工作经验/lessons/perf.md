# 性能经验汇总（spark 系列）

INDEX 预算满，性能条目集中在这里；每篇自带检索词。

- `VS 地形转换 ControlCraft 同步 存档尖峰 airHeight 每tick挂载扫描`→[服务端补丁](server-perf-patches.md)
- `getNow 全表 toDrop c2me CBC 同步加载 摄像头测距 机械臂塞炮`→[区块索引](chunk-holder-scans.md)
- `票传播 ChunkTicketTracker 谁挂的票 /radar_chunks`→[普查](chunk-ticket-census.md)
- `genHeight ShipDepth 刷船尖峰 ensure 退避`→[地形与刷船](perf2-terrain-spawn.md)
- `chunksFor 走栈 holder 列表 飞机地高预取 GPS dirtyCount getDouble`→[11-03](spark1103b.md)
- `PhysTPS 掉帧 战役舰 OUT_OF_RANGE 回池 换船号 反射 getLevel SRG`→[舰船回池](perf-ship-phys-pool.md)

## 高速 VS 飞机减速回填区块、加速掉低帧（Forge 47.3.32 / Windows）

同一种子每轮从只含 `level.dat` 的世界开始。实测载机进入未生成区后再变速，记录真速度、乘骑状态、区块是否驻留、视野票交还数，以及每个服务端 tick 和每个渲染帧的单调时钟。按时间对齐 JFR；一帧可能读到上一拍的耗时，不能从相同帧记录的次数推 TPS。过渡要连同紧接着的匀速段一起看，避免把卡顿提前或推迟一拍算作改善。

海猴的减速航线出现过一秒以上的 tick。先按服务器线程查实际等 FULL 的调用者，再看请求的区块；峰值与一批票交还可能相隔数拍。原版玩家视野票在恢复常速时按近到远分批交还。EngineersDecor 梯子检测与骑乘实体的脚底支撑检测分别核对：已驻留方块保留原判定，越过建造高度的支撑查询可直接判空。

加速慢帧另查客户端。同一帧先联接 JFR 的 `SafepointBegin` 与 `ExecuteVMOperation` 的同一 `safepointId`，再区分 spark 取全线程快照、GC 和实际区块到达。进入安全点的区间可能只有部分时间停住了渲染线程。用同一 jar、同一航线切换自动采样，比较 1% low 和超过 50 ms 的帧数。[实机数据与复核方法](../../docs/ai/tasks/2026-11-27-hse-integration.md#2026-11-29-减回常速时的区块回填与加速慢帧)
