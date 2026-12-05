## 判定：局部GPU收益成立，稳定low收益未成立

三对G+W整段查询均值分别为1.747→1.397、1.734→1.187、1.757→1.490ms，约降低20.0%、31.5%、15.2%。但是三对整段与加速段low均只有1/3改善，候选最长帧达到93.26ms。正式包不替换，PR26不自动合并。允许将其保留为局部GPU降耗候选，不能宣称解决普通飞行卡顿。

六轮地图采样路径只在A2、B3各观察到1个WorldMapSampler.sampleRange执行样本，其他轮未采到；这些嵌套方法来自同一条样本，不能相加。未采到不等于没执行，也不能定量证明实机地图成本下降。离线读取减少的证据仍有效，但与实际帧率收益是两件事。

## 本轮长帧实际等待链

- B3 row13611、阶段6、93.2582ms：19:16:00附近画面线程在Flywheel WaitGroup.await / ParallelTaskEngine.syncPoint等待49.8766ms。同一窗口Flywheel 3在CBC More Shells的ProjectileRackQuickfiringBreechInstance.transformModels分配时出现54.1415ms的ZAllocationStall；服务端、DH生成与传播、VS工作线程也同时发生分配等待。不能只把它归因于Flywheel锁，更不能跳过syncPoint绘制未完成的数据。
- B3 row14980、阶段7、85.0681ms：画面线程ZAllocationStall 65.9586ms，触发路径是BufferBuilder → ImmediatelyFast → GuiGraphics → RadarGuiTheme.drawBorder → EventVehTarget.onRenderGui；同窗口C2ME、DH、服务端等也等待分配。这是触发/受害路径，不证明这个HUD就是最大分配者。
- A2 row10227、阶段3、55.2083ms：DH 2.4.5读锁等待32.96ms，路径MovableGridRingList.forEachPosOrdered → QuadTree迭代器 → RenderBufferHandler.buildRenderList。它是独立的锁竞争证据；上一轮DH3.2对照未稳定胜出，不能据此直接升级。
- 对齐原始行号、UTC时段、调用栈及其他线程重叠见setup/stall-evidence.json、setup/stall-concurrency.json，各轮dh-waits.tsv。没有捕获到足够证据的其他长帧不强行归类。

## 分配诊断：不是堆泄漏或占用183GB

额外诊断用同候选、同航线，单独开启100/s分配采样与每秒线程分配计数；不计入FPS比较。有效航段UTC11:21:43.034—11:23:50.929，线程计数主要覆盖127.33秒。近似累计分配182.727GB（十进制），样本权重估计183.221GB，两者相互佐证；这些对象被持续回收，不是同时存活的堆。记录了12,146个分配样本、28个分配等待事件；未观察到JFR DataLoss，但不代表完备无偏覆盖，部分深栈被截断。

按实际执行线程分组的累计分配：DH世界生成66.557GB/36.42%，服务端34.853GB/19.07%，C2ME33.060GB/18.09%，其他DH线程20.666GB/11.31%，光照9.563GB/5.23%，主线程id1（JFR名main）7.934GB/4.34%，GPS种子线程6.647GB/3.64%。这是分配来源分组，不是CPU/GPU占比，也不表示线程名所属模组独自造成全部分配。

聚合同分配触发点的样本权重：DensityFunctions$Ap2.m_207362_的double[]约15.844GB，ForgeEventFactory.canCreateFluidSource事件对象约9.035GB，NoiseChunk绑定lambda约7.495GB。权重估计不能当作逐对象精确字节，也不能将独立诊断的分布直接当成B3那一帧的精确分配者。

特别注意：PR26改的是读取已加载客户端区块的WorldMapSampler；本轮自研后台大项却是另一条GpsSeedSampler/NoiseBasedChunkGenerator.getBaseColumn链。它们都用于地图，但不是同一个成本入口。

## 留给下一轮的优化方向（按优先级）

### 1. 优先减少地形生成临时分配，并控制同一时刻的生成压力

入口：DensityFunctions$Ap2.fillArray（SRG m_207362_）、NoiseChunk绑定与NoiseBasedChunkGenerator；DH生成、C2ME、服务端新块后处理一起观察。先为一个明确热点做可关闭的候选，例如按实际嵌套调用生命周期借还double[]，或避免已失效/重复的远景生成任务继续执行。裸ThreadLocal单数组会被嵌套噪声计算覆盖，不能这样实现；缓存必须有重入保护、长度/生命周期约束并证明结果一致。

验证：相同seed/坐标/维度/线程数下逐列密度、高度、地形哈希等价；再跑相同冷航线，记录分配GB/s、ZAllocationStall、>50ms帧和low，及近景13圈恢复与远景补齐。任务调度可做“基线并发/较低峰值并发”的隔离控制，不修改正式配置；如果只是少生成、补景拖长或永久不恢复，拒绝。水源事件与已加载块水判定不能跳过，也不能通过强制同步加载未知区块来换结果。

### 2. 自研优先查GPS种子列，而非继续只优化已加载块取色

入口：gps/GpsSeedWorker.java、GpsSeedSampler.java、GpsSeedNoisePlan.java。实际种子线程约52MB/s累计分配，sample调用getBaseColumn及噪声树绑定。这里已经有按epoch保留的sampler/RandomState及NoisePlan，不能再笼统提出“加缓存”。先记录已有计划的命中/退回、同坐标重复请求、getBaseColumn的数组和图绑定开销，再决定列结果去重或可复用工作数据。

验证：保留维度/seed/epoch隔离、取消与退出清理；颜色/高度/材质结果一致，不能拿降低地图采样精度或停掉后台功能当优化。只占本轮约3.6%的分配，不能承诺单修它就消除所有长帧。

### 3. 保留DH读锁专项，Flywheel先追上游任务而非拆同步

DH入口已由A2的33ms等待定位；下一步同时抓持锁写线程，缩短锁内工作或使用有明确资源生命周期的快照。前次交接报告指出，尝试把关闭/清理移出锁外会读到已关闭资源（本轮未复验该失败候选），不重复该未经生命周期验证的改法。旧/新DH的完整对照证据在98747da2217e3e4853a44137650a18ba73b607f0，升级仍须满足low和画面共同门槛。

Flywheel本轮已追到工作线程分配等待，先减少整体分配压力，再看等待是否随之减少。若仍独立存在，才测该CBC挂架实例transformModels的临时对象和工作任务时长；不能跳过同步点、隐藏动态结构或降低其更新质量。

## 限制与未验项

- 没有本轮GPU频率/温度记录；系统调度和时序波动仍可能影响结果。两项改动打在同一候选中，未做分别关闭的实机归因。
- 原台架保留VMod结构选框/F7提示；这部分HUD负载两边存在，不直接外推到所有普通飞行场景。
- 独立诊断是在六轮FPS完成后进行；分析工具仅在其启动阶段读取前六轮证据，未与有效诊断航段重叠。独立截图轮不用于帧率或精确补景耗时判定。
- 本轮只交付证据和下一步试验方向，未实施上述新优化，未证明帧率始终≥30。

退出稳定性：六轮性能和独立分配诊断正常退出；截图轮END并保存后仍有模组后台线程，确认Render/Server线程已退出后按用户授权清理，实际退出码4294967295。不能记成自然退出；原始exit-threads和cleanup-receipt一并归档。
