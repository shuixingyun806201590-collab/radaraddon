# 远景网格：顶点格式加字段 / 颜色哨兵值（2026-11-24）

## 现象
- 42–44：雾盘一开，客户端就崩：`IllegalStateException: Not filled all elements of the vertex`，位置在 `DhGroundMesh.drawDisk`。
- 43–47：近处丢整包瓦片：`NullPointerException ... "material" because "<parameter1>" is null`，位置在 `DhGroundMeshColours.area`，日志里伴随 `DhGroundClientHooks.tiles failed`。

## 根因
1. 694809fc6 给 `DhGroundMeshShader.FORMAT` 加了 UV2，`DhGroundMeshBuild.put` 改了，但同格式的第二个写入点 `drawDisk` 漏改。
2. c93f1c7de 在 `put` 里先给 rgb 赋哨兵 `AREA_GROUND`，表示"按位置延后算"；而 `area()` 的 look 参数按 `truth == 0` 决定传不传。真值是开放水面时，rgb 没被改写，仍是哨兵，传进去的 look 却是 null。

## 修复与验证
- `drawDisk` 的顶点写 `uv2(0,-1)`，vsh 里遇到 -1 不渐变（b8861d31f）。
- 只要 rgb 还是哨兵就传 look（03354f726）。
- 两处都由台架真游戏发现；修好后的 48 待台架复跑。

## 不变量 / 做法
- 改顶点格式前，先 `grep 格式常量` 找出全部 `begin(...)` 写入点，逐个补字段。
- 哨兵值的"是否已改写"要用哨兵本身判断，不要用另一个条件代理。
- 台架每趟都加门槛：日志出现 `tiles failed` 或任何 Exception 就停下（bench 6eb9606f2）。

## 天空渐变顶点提交（2026-11-28）

把相邻四边形连成三角带时，逐个验证绕向、原对角线和连接处的退化三角形。游戏内读取相同输入的 RGBA，对照清屏统计实际覆盖像素，避免把两张都被裁掉的帧算作可见画面验收。GPU 提交耗时和整机 1% low 分别报告。[测量](../../docs/ai/tasks/2026-11-27-hse-integration.md)

## 高速飞行时的远景临时对象（2026-11-28）

纹理图集按瓦片分配槽位，同一网格线程会为一块瓦片的许多顶点反复读取同一个槽。单线程更新槽位时发布版本号，工作线程可复用最近一次读取；回收、槽号重用、清空和负坐标需覆盖。自适应地形有有限种三角形索引，可从原算法生成只读模板。验收同时看超过 50 ms 的整机帧、JFR 中的分配来源、旧新网格的索引顺序。JFR 下的帧时单列。[同航线对照](../../docs/ai/tasks/2026-11-27-hse-integration.md)

## 导弹尾烟与爆炸的遮挡（2026-11-28）

远景地形的颜色已经合成到画面时，原版主深度仍可能没有那座山。把远处顶点沿视线拉近会丢失区分山前山后的距离。用当前帧的地形深度、对应近远裁剪面，以及特效片元的真实相机轴向距离比较；保留原版近景深度测试与粒子原贴图。证明部分遮挡时，同一帧画同一朵烟两次，核对远景挡住的像素全部消失，其余像素的 RGB 不变。覆盖原生粒子、远景烟带、纹理烟团三条路径。

## 高速航线长帧归因（2026-11-28）

用同一条航线记录逐帧起止，再把 JVM 安全点和渲染线程栈对齐。JFR 按 safepointId 连接 SafepointBegin 与 ExecuteVMOperation，后者能定位请求线程。Windows 的 spark Java 后台采样曾使一帧两次等全线程到达安全点，共 91.20 ms。远景合成墙钟时间包含这些等待。另一类可重复的尖峰中，渲染线程在 DH 的 buildRenderList 遍历四叉树时等待读锁；定位持锁者仍需单独证据。计分使用无额外栈探针的新旧各三轮，诊断独立运行。[帧记录](../../docs/ai/tasks/evidence/hse-20261127/lowframes-1128.txt)

## Forge 47.3.32 转镜头时尾烟偏移

对照已安装客户端的 GameRenderer.renderLevel 字节码，传给 LevelRenderer 的是带相机旋转的 PoseStack，AFTER_LEVEL 事件却拿到构造投影的另一份 PoseStack。需要等待远景深度的世界特效可在 AFTER_PARTICLES 留存本帧视图与投影，在 AFTER_LEVEL 恢复这对矩阵绘制。限定主世界和当前镜头，画完恢复调用者状态。用固定世界坐标的烟段测试镜头左右转、滚转、转身和回望。只在单位矩阵下测深度遮挡覆盖不到这类错误。
