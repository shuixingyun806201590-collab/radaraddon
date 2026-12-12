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

加速慢帧另查客户端。同一帧先联接 JFR 的 `SafepointBegin` 与 `ExecuteVMOperation` 的同一 `safepointId`，再区分 spark 请求线程快照、GC 和实际区块到达。进入安全点的区间可能只有部分时间停住了渲染线程。用同一 jar、同一航线切换自动采样，比较 1% low 和超过 50 ms 的帧数。[实机数据与复核方法](../../docs/ai/tasks/2026-11-27-hse-integration.md#2026-11-29-减回常速时的区块回填与加速慢帧)


建造高度外的玩家碰撞仍可先按 X/Z 索取列。Canary 的本版世界方块读取也会先取列再判高度。核对实际查询坐标、乘员所占世界列、船坞坐标和真实列就绪状态。真实急刹可提前交还乘员已有的一张前方原生票，留出区块达到 FULL 的时间；同一 tick 完成多列原版水后处理也会造成尖峰。分开测主线程墙钟、CPU、外层同步等待和水回调，逐笔核对票的来源。Forge 水源事件和 Create 水轮钩子在部分看似无变化的源水更新中仍会运行。

Embeddium 0.3.31 创建地表渲染区段需要中心及相邻八列的地形和光照。核对脚下 3×3 是否能实际绘制时，记录完整 5×5 依赖，包含机尾与角落，并在视距之内看向地表。区块已到客户端，仍可能没有可提交的渲染区段。[变速实飞记录](../../docs/ai/tasks/2026-11-27-hse-integration.md#2026-11-30-高速刹车与进入新地形)

### 2026-12-12 飞行长帧 289a03d0a
1797059563201 最慢帧 305.97ms，CPU 281.25ms、GC 0、加载 24 区块，采样含 Copycats 碎块模型取材。阶段耗时存在嵌套，不可相加或用单个堆栈归因。使用 tools/ai/FlightPressureCheck.java 回放真实 t_ms，单次 65ms 就降档会让正常区间大量降档，改为连续慢帧、移动平均和分档恢复。FlightFramePressure 只在同 JVM 反馈，专服没有远端帧数据。按任务卡复测并核实碎屑注入计数，离线回放仅验证策略。

### 2026-12-12 FarMesh 跨世界颜色目标
切档后剩海色底与山形时，区分地形请求、几何提交和主画面颜色附件。GL 名称和尺寸可能复用，旧 FBO 仍可完整但写入旧对象。tools/ai/farmesh/RejoinColourCheck.java 在独立 GL 上下文重现。用 FarMeshWorld 的 answered、tiles、parts 和 composite 区分阶段，/radar_farmesh rebind 保留地形缓存。DH 2.4.5-b 软缓存只有 clear()，接口错误用 tools/ai/farmesh/dhcheck/reflect_check.py 对实包验证。

### 2026-12-12 远景上传与长帧 e915aad2f
1797068326245 采样中 4873/2606ms 两条各跨 563/300 次交换。比较单次交换帧，360–395 秒平均分配 12.2 MB/帧，18.2 FPS，采到 ItemEntity 碰撞和 SpriteContents。glGetError 是上下文累积状态，上传前应有界排空并记录旧错误，上传后检查新错误。独立验证见 tools/ai/farmesh/ClientStallCheck.java。两项可选 Mixin 计数需进游戏确认，策略命中率不能替代帧率测量。

- [交战后 ItemEntity、容器掉落与收轮零半径](combat-terrain.md)
