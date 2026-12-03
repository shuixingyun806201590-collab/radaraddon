# 性能经验汇总（spark 系列）

INDEX 预算满，性能条目集中在这里；每篇自带检索词。

- `VS 地形转换 ControlCraft 同步 存档尖峰 airHeight 每tick挂载扫描`→[服务端补丁](server-perf-patches.md)
- `getNow 全表 toDrop c2me CBC 同步加载 摄像头测距 机械臂塞炮`→[区块索引](chunk-holder-scans.md)
- `票传播 ChunkTicketTracker 谁挂的票 /radar_chunks`→[普查](chunk-ticket-census.md)
- `genHeight ShipDepth 刷船尖峰 ensure 退避`→[地形与刷船](perf2-terrain-spawn.md)
- `chunksFor 走栈 holder 列表 飞机地高预取 GPS dirtyCount getDouble`→[11-03](spark1103b.md)
- `PhysTPS 掉帧 战役舰 OUT_OF_RANGE 回池 换船号 反射 getLevel SRG`→[舰船回池](perf-ship-phys-pool.md)

- `TAOV刷船 保护结构 中心FULL仍等邻区块`→[结构查询](taov-spawn-structure-waits.md)

## 高速 VS 飞机减速回填区块、加速掉低帧（Forge 47.3.32 / Windows）

同一种子每轮从只含 `level.dat` 的世界开始。实测载机进入未生成区后再变速，记录真速度、乘骑状态、区块是否驻留、视野票交还数，以及每个服务端 tick 和每个渲染帧的单调时钟。按时间对齐 JFR；一帧可能读到上一拍的耗时，不能从相同帧记录的次数推 TPS。过渡要连同紧接着的匀速段一起看，避免把卡顿提前或推迟一拍算作改善。

海猴的减速航线出现过一秒以上的 tick。先按服务器线程查实际等 FULL 的调用者，再看请求的区块；峰值与一批票交还可能相隔数拍。原版玩家视野票在恢复常速时按近到远分批交还。EngineersDecor 梯子检测与骑乘实体的脚底支撑检测分别核对：已驻留方块保留原判定，越过建造高度的支撑查询可直接判空。

加速慢帧另查客户端。同一帧先联接 JFR 的 `SafepointBegin` 与 `ExecuteVMOperation` 的同一 `safepointId`，再区分 spark 请求线程快照、GC 和实际区块到达。进入安全点的区间可能只有部分时间停住了渲染线程。用同一 jar、同一航线切换自动采样，比较 1% low 和超过 50 ms 的帧数。[实机数据与复核方法](../../docs/ai/tasks/2026-11-27-hse-integration.md#2026-11-29-减回常速时的区块回填与加速慢帧)


建造高度外的玩家碰撞仍可先按 X/Z 索取列。Canary 的本版世界方块读取也会先取列再判高度。核对实际查询坐标、乘员所占世界列、船坞坐标和真实列就绪状态。真实急刹可提前交还乘员已有的一张前方原生票，留出区块达到 FULL 的时间；同一 tick 完成多列原版水后处理也会造成尖峰。分开测主线程墙钟、CPU、外层同步等待和水回调，逐笔核对票的来源。Forge 水源事件和 Create 水轮钩子在部分看似无变化的源水更新中仍会运行。

Embeddium 0.3.31 创建地表渲染区段需要中心及相邻八列的地形和光照。核对脚下 3×3 是否能实际绘制时，记录完整 5×5 依赖，包含机尾与角落，并在视距之内看向地表。区块已到客户端，仍可能没有可提交的渲染区段。[变速实飞记录](../../docs/ai/tasks/2026-11-27-hse-integration.md#2026-11-30-高速刹车与进入新地形)

AI 高速“只请求已存盘区块”仍会触发读取、票更新和区块运行，不等于不加载。AiFarKeep 的飞行票之外，还要核对 CampaignBodies 的 REPRESENTATION 租约。VS 高速地形保护有效后可停止新飞行票，保留逻辑归属以抑制假玩家视距票；ChunkPos 票可能共用，切换时停止续期、让旧票按 TTL 到期，勿直接撤掉其他单位仍用的票。出生准备和失去保护时回退另验。[12-03 四项性能卡](../../docs/ai/tasks/2026-12-03-ai-runtime-perf-four.md)

多机掉帧要同时验证“部件是否还被绘制”和堆配置。VS 的船体部件可在背向镜头时仍进入 Create SuperByteBuffer；使用当前 projection × model-view × 已含 VS 变换的部件 pose，按尾焰/动态襟翼尺寸保守裁剪，不能直接拿船坞坐标剔除。实测正面不剔、背面十万余次调用消除；但8GB台架与用户15GB不同，ZGC allocation stall使FPS对照失效，不能把预热恢复当收益。[离屏修复与验证限制](../../docs/ai/tasks/2026-12-03-ai-runtime-perf-four.md)
- `AI高速停票仍等块 VS Addition getBiomeInWorldSpace BIOMES可空回退`→[船体生物群系查询](ai-biome-sync-load.md)（调用链已证，补丁运行待验）
