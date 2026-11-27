# 远景网格开着移动掉到 3 fps：环计算走整棵四叉树 + 取色在客户端线程；水面钢蓝与真区块成硬线

- 状态：已验证（模块台架）；整游戏帧时与截图待用户实机
- 适用范围：FAR-MESH 客户端（`dhground/client`、`DhGroundRings`），1.20.1 / Forge 47.2.0；最后核验 2026-11-24
- 检索词：卡顿 333 ms 最低 3 fps、`DhGroundRings.split`、`DhGroundMesh.rings`、`DhGroundMeshColours.put`、accept、水色 交界线 钢蓝
- 来源：[任务卡](../../docs/ai/tasks/2026-11-24-farmesh-client-stutter-water.md)、`tools/ai/farmesh/modbench/frames-result.txt`、`tools/ai/farmesh/waterborder.py`

## 事实与根因
1. `DhGroundRings.split(key)` 对每个瓦片递归问四个子片“在环内或还要再分”，没有剪枝：顶档每片下有 4^8 个节点，远处的片全树走完才返回 false。`rings()` 每 10 tick（0.5 s）在客户端线程算一次：wanted≈1100 时均值 208 ms、最长 284 ms。这就是用户实机的 333 ms 级停顿（最低 3 fps），status 里从没计过它。
2. `accept()` 收包后在客户端线程逐片 `DhGroundMeshColours.put`：每片 32×32 texel，粗档每 texel 最多 36 点噪声 + 13 次 height，粗档每片均值 6–7 ms、最长 19 ms，每秒最多 200 片。
3. 已有计时项（上传 17.77 ms、线程外建缓冲 46 ms、cover 4.41 ms）都不是主因。
4. 水：meshArt 的水是固定钢蓝（`DhGroundPalette.water`），原版是“群系水色 × 水纹理（灰 0.694、alpha 0.706）叠在按深度变暗的海床上”，深海≈0.49×群系色。交界处模型色差均值 dE 22。另外着色器对水做了饱和度 +15%、近处就有天空反射和云影，原版水都没有。

## 修复与无效尝试
- `split` 先判“该片方块到相机的切比雪夫距离 > 所有更细档的最大半径”就返回 false（精确剪枝；126 组相机/档位输出与旧版逐元素相同，134→0.2 ms）。
- 取色拆成 `pixels()`（纯计算，取色线程）与 `put(t, px, …)`（渲染线程只拷像素+上传），按帧预算分帧，每帧最多建一档纹理；瓦片在上传颜色后才进 HAVE（保持旧不变量），处理中的片不重复请求。逐 texel 与旧版相同（46 万个）。
- 帧预算扣掉本帧 tick 已花的时间；回收的 VertexBuffer 隔 3 帧再用；分片按位置 4×4、原点在 2048 格内不动、字节哈希相同的分片不重传。
- 水：texel 用原版俯视模型（`DhGroundPalette.vanillaWater`）除以水面顶点光；着色器里水不做饱和度提升，空气、天空反射、云影按 `smoothstep(0, 0.35, 1-T)` 从交界处的 0 渐入。模型色差 dE 均值 0.3–1.2、最大 ≤2.0。
- 没用的方向：只看已有 status 计时项排序（主因根本不在其中）；降距离/降画质（用户禁止）。

## 下次如何验证
1. `tools/ai/farmesh/modbench`：`RingsSame`（与旧版相同、耗时）、`BenchFrames old|new 250 40 0`（5 s 后 p99 ≤2 ms、最大 ≤4 ms）。
2. 实机 `/radar_farmesh resetstats`，飞 1 分钟，`/radar_farmesh status` 看 `render thread a frame, this mod` 的 p99 与 at most。
3. 水：晴天正午、高度 200/700 看真区块与网格交界；`python3 tools/ai/farmesh/waterborder.py` 给模型数值。

## 定位入口
`DhGroundRings.Rings.split`、`DhGroundMesh.accept/colourOne/upload/uploadOne/fill`、`DhGroundMeshColours.pixels/put/seenWater`、`DhGroundPalette.vanillaWater`、`DhGroundFrameClock`、`far_mesh.fsh`（airW）。

## FM2-1a dhprobe 反射名被全局改名误伤（11-25，台架 C 整机发现）
- 现象：`dhprobe` 回 "terrain data API not usable"，日志 NoSuchMethodException `getDhGroundDhColumnDataAtBlockPos`；DH 2.4.5-b 真名 `getColumnDataAtBlockPos`。
- 根因：引入提交 37cb4c87a 当时就错——提交前把类 Column 全局改名为 DhGroundDhColumn，替换波及反射字符串。首报"反射名逐一对 jar 解析通过"不实：核对的是 Check.java.txt 里手抄的一份名字，不是源码，源码从未被核对过。
- 修复：26dbdadaa 改回真名；`tools/ai/farmesh/dhcheck/reflect_check.py` 从源码抽出全部 DH 反射（类、方法+参数类型、字段、构造器、DhSettings 配置键及其 entry 方法），用 javap 对 jar 逐一解析；`workspace.py check` 用 --auto 跑（DH_JAR / --fetch 缓存 / bench/pack-jars），无 jar 时明示 NOT RUN。旧手抄清单已删。变异：错名、错签名、错配置键均 FAIL。
- 教训：检查必须读被检查的东西本身，不另抄一份；全局改名后跑 reflect_check 并 grep 字符串字面量；"已核对"要写明核对对象。

11-27 海猴 JFR 的渲染线程命中 DhGroundCover.askOrder 的 Long.valueOf。请求端用仅渲染线程维护的原生 long 索引，后台覆盖计算读并发瓦片表的 keySet。4096 片全命中的每次扫描分配从 627184 降至 496 字节，500 组增删及在途组合的请求顺序一致。整机帧时另看[实测](../../docs/ai/tasks/2026-11-27-hse-integration.md)。
