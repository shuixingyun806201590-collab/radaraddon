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
