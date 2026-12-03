# FarMesh 颜色临时数组：复用工作区，保留结果所有权

检索词：pixels、depthKnown、颜色线程、临时数组、ThreadLocal、ZAllocationStall。

## 适用范围与确定事实

基线 `e52c57610489900b770c9147ffafee49d3c2769d` 的 `DhGroundMeshColours.pixels()` 对每个 32×32 tile 分配一个输出 int[2048]、三个临时 double[1024]、一个临时 boolean[1024]。四个临时数组 payload 为 25,600 B/调用，不含数组头。这是源码可确定的分配量，不能当成实机每秒分配率。

已核对的初次取色和 recolour 都在 `DhGroundMesh` 的同一个 1–3 线程颜色池执行。输出经 COLOURED/RECOLOURED 等队列交给渲染，可能延后消费；它必须逐任务独立，不能当线程工作区反复覆盖。

## 最小改法与不变量

新顶层 `DhGroundColourScratch` 每调用线程持有三个 double[]、一个 boolean[]。`pixels()` 使用它们并仍新建输出数组；原四参数 `depthKnown()` 保留任意 side 行为，私有重载才接受复用 near 数组。

复用前必须沿所有读写路径证明：depth、bedDepth、isWater 全量重写；near 只排序/读取本次填充的前缀。异常后下一任务仍从完整重写开始。scratch 只保留原始类型数组，不持有 world、tile、biome 或已发布结果。当前颜色池最多三份 payload 76,800 B；其他线程直接调用会有自己的工作区，不能声称全进程永久只会有三份。若以后引入同线程递归取色，必须重新审所有权。

## 验证与边界

固定验收、实际生产类编译与逐整数输出对照、异常/并发/保留输出、ThreadMXBean 分配计数、旧版预算反例及全部结果，见 [R4 任务卡](../../docs/ai/tasks/2026-12-03-render-memory-pressure-r4.md)。外部 Minecraft/Forge/GPU API 边界替身不等于完整 Forge 构建或游戏画面验收；计量包含完整 pixels CPU 方法，但不能换算 FPS。

不要用复用输出数组来换取分配下降，也不要用替代算法的微基准证明生产方法改善。不要把受阻分配栈当成占满堆的最大分配者：本轮实机中的 DH/VS 分配等待与 177ms 长帧尚不能归因于这四个数组，未明根因和下一步取证只保留在任务卡。

源码入口：`dhground/client/DhGroundMeshColours.java`、`DhGroundColourScratch.java`；调用/队列入口 `DhGroundMesh.accept0()`、`recolour()`。不改云、HUD、地形覆盖、取色数学或上传流程。
