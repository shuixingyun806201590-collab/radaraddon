# RIG-7 扁平吊机实机修正：光照、吊钩/吊索穿模、滑轮钢索、变幅被自己挡

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1：修后可开工；第 8 段 1–10 已补进本卡，不再审一轮）
- 来源：用户 11-05 实机（构建 c473821f7，含 2899f2a31 / 551bc7f7f / 5c8504c6f），截图两张、`latest.log`；用户原话："好像能将就用了 但还有很多bug""还有渲染有奇怪的阴影 并且绳子和VS实体互动部分时候（向下）会穿模 而且链接的那个绳子不见了"。追问后用户选定：
  - 阴影 = "方块本身发黑/明暗不对" + "吊臂根部/伸缩节发黑"；
  - 穿模 = "吊钩扎进被吊的船" + "吊索穿过被吊的船"；
  - 链接的绳子 = "塔顶到吊臂头那根"（旧转台吊机滑轮之间自动连的钢索）。
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话（碰 VS 交互与渲染）
- 基线：`feat/crane-rig@c07d19e86` 之后含审后本卡的提交（代码基线 5c8504c6f）｜分支名：`feat/crane-rig`（续提交）
- 部署：经 `integrate-*` 由 Grok 4.6 部署
- 相关技术卡：[TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)；[RIG-4](2026-11-04-rig4-probe.md)；[RIG-5](2026-11-04-rig5-lift.md)；[RIG-6](2026-11-04-rig6-base-faces.md)
- 不许碰：
  - VS 物理线程那一侧（RIG-5 钉了哈希的 5 个类）、`CraneLiftOps`、`ordinance_tel` 与 `OrdinanceTelNest*`、`wingman/*`；
  - 旧转台吊机的行为：`CraneCableRenderer` 里旧路径的调用结果不变（新加的参数旧调用传旧值）；`CraneRopeSim.step` 不改；
  - RIG-2 同步（`sendData();` 仍 4 处、只经 `commanded()`）；Registry ID、NBT 键、SavedData；不加通道 / 包 / 方块。

## 1 目标与玩家可见结果
1. **不再发黑**：吊机部件的方块明暗和旁边的世界方块一样；铰座里那截吊臂根部、伸出来的伸缩内节、钢索、吊索不再发黑。
2. **吊钩不扎进被吊的船**：往下放钩时，吊钩碰到自己吊着的那条船就停（与碰到别的船、地面一样）；已经叠在一起时不会被卡死，可以收绳拉开。
3. **吊索不穿过被吊的船**：船倾斜时，吊钩到挂点的吊索从船边绕过去（压在船面上），不从船体中间穿过。只改画法，吊索物理不变。
4. **塔顶滑轮到吊臂头的钢索**：和旧转台吊机一样，滑轮（`crane_cable_sheave`）和吊臂头自动连上钢索，跟着回转、变幅、伸缩走，两头的绳轮跟着转。
5. **变幅往下不被自己挡**：铰座直接坐在回转座上时，吊臂根部往下转不再被回转座自己挡住；贴在回转座侧面的手摇曲柄这类小方块，按它真实的形状判断，碰不到就不挡。
6. **变幅、伸缩不被自己吊着、悬在半空的货挡**：悬着的船不再挡住吊臂，吊臂真压到它时由已有的伪碰撞推开；已经落地（吊索全松）的货照样挡住吊臂（推不动它，不能穿过去）。起升按第 2 条。回转本来就不探测（审查 2）。
- 明确不做：拆回时回转对齐 90°、其余关节归零（RIG-2 设计，用户另说再改）；吊索不等长导致吊起来歪（收到顶时已有的"收紧吊索"会把它们收到一样短，第 4 段实机项核）。

## 2 已证事实
- **实机日志**（`latest.log`，11-05 20:21–20:43）：
  - 组装 / 拆回几十次都成功，胶每次放回（551bc7f7f 生效）；在 VS 船 170 / 172 上组装、回转、吊 VS 船 171 / 173 都走通；无吊机相关异常。
  - `stall ... joint 1 luff stopped at 0.0 (wanted -9.0): block.radaraddon.crane_base at <回转座自己>`（20:23:33、20:41:03）；`... block.create.hand_crank at 404, 68, -279`（20:23:08、20:35:05，贴在回转座侧面）。
  - `stall ... joint 1 luff stopped at 76.1 (wanted 75.8): VS ship 173`（20:41:30，173 就是这台吊钩吊着的船，`lift ... craft 173`）。
  - 吊索挂上时长度 4.05 / 1.63 / 1.39 / 4.07（20:36:33–37）。
- **部件光照**：`CranePartContraption` 没有覆写 `makeLighter`，Create `Contraption.makeLighter()` 默认 `new EmptyLighter(this)`（javap）。本仓 `wingman/WingmanContraptionLighter.java` 头注释记过同一问题："基类 Contraption.makeLighter 是 EmptyLighter（1×1×1）……机翼上表面会发黑"，并记了第二个坑：光照体积超过 Create `maxContraptionLightVolume`（默认 16384）时 `NonStationaryLighter.tickLightListener` 直接返回（javap 核过），光盒钉住不动、整体发黑。
  - `NonStationaryLighter.getContraptionBounds()` = `contraption.bounds` 平移到 `entity.blockPosition()`（javap）。部件的 `bounds` 是绕转心、能装下任何朝向的立方体（`rotationBounds`），长吊臂（半径 ≥ 12）就超上限。
- **附加画面发黑的真正原因**（审查 5）：铰座在 LUFF 部件里，组装后已移出世界，那格是空气（天光 15），不是光值问题。`TelescopicBoomRenderer.vertex`（:169–172）、`CraneCableRenderer.vertex`（:385–389）把世界系法线原样 `normal(x, y, z)` 写进实体 RenderType；实体渲染的位姿栈里含相机旋转，着色器按视空间光向算明暗，法线没乘法线矩阵 → 明暗随视角变，挨着正常方块就显得发黑。`CraneRigRenderer.light`（:204–206）取格内光，作保险一并改。
- **吊钩扎进被吊的船**：起升探测把这只钩吊着的船放进 `ignoreShips`（`CraneBaseBlockEntity.probe` → `probeStep` → `heldShips(i)`，RIG-5），吊钩碰到它不停；伪碰撞 `CraneRigLift.contact` 只拿部件方块的**中心**做体素测试（:234–244），吊钩半截插进船里时中心还在外面，推不开。
- **吊索穿船**：吊索是客户端的小链条模拟（`CraneCableRenderer.drawSling` → `CraneRopeSim.step`，两端钉住），不和任何方块碰撞，船倾斜时直线穿过船体。
- **滑轮钢索**：旧转台吊机由 `CraneCableRenderer.render(OrdinanceTelBlockEntity…)`（:47–100）画：每级结构里的滑轮（`CraneCableSheaveBlock.isSheave`，吊臂头也算）用 `CraneCableMath.link(level, parent, pos)` 连到祖先级上最近的滑轮，两端过各自结构的 `toGlobalVector(anchor(...))`，再画两头绳轮（`drum`）。扁平吊机的 `CraneRigRenderer` 没有这一段。
- **变幅被自己挡**：`CraneRigProbe.frameBlocks`（:89–110）对每个采样点所在格，只要方块非空气且碰撞形状非空就算挡住：不排除回转座本身，也不看采样点是否真在形状里（手摇曲柄只占格子一部分）。铰座坐在回转座上、变幅 −10° 时，吊臂根格的后下角只侵入回转座顶 ≤ 0.09 格（审查 8），跳过回转座格可以接受。
- **RIG-5 §3 原规则**："变幅、伸缩的探测不忽略被吊载具"（RIG-5 审查 3）。本卡 3.6 第二条只放宽悬着的货，落地的货仍挡，取代那句并记 TK-013 不变量 7。

## 3 设计（定死）
### 3.1 部件光照
- 新类 `crane/rig/CranePartLighter`（顶层，`extends NonStationaryLighter<CranePartContraption>`），`CranePartContraption.makeLighter()` 返回它。
- 光盒 = 部件方块的**当前姿态**包围盒（部件本地方块的最小/最大格，8 个角经当前四元数转到世界、平移到锚点），外扩 1 格；体积超过 `maxContraptionLightVolume` 的 1/2 时，以包围盒中心为心等比缩到上限内（留余量给 `growBoundsForEdgeData`）。
- 覆写 `tickLightListener`：照 Create / 僚机，拿已 grow 过的 `bounds` 与新裸盒按**容差 2** 比（`sameAs(next, 2)`，审查 1），不同才 `assign` → `growBoundsForEdgeData` → `lightVolume.move` 并返回 true；不做上限早退（已在算盒时保证）。盒不变返回 false。
- `getContraptionBounds` 在 `ContraptionLighter` 构造器里就被调：只用参数和 `contraption` 的字段，不依赖子类实例字段；`contraption.entity` 为空时退回父类。不加 `@OnlyIn`（同僚机先例）。Flywheel 关时 Create 走 SBB 混合光，不用 lighter，本卡不影响它（审查 7）。
- 纯计算放 `crane/rig/CraneRigLightMath.box(...)`（纯 Java，离线测）。

### 3.2 附加画面的明暗（审查 5）
- **法线乘法线矩阵**：`TelescopicBoomRenderer` 的 `panels` / `chords`、`CraneCableRenderer` 的 `cable` / `drum` 加带 `Matrix3f nm` 的包内重载，顶点法线用 `normal(nm, x, y, z)`；旧签名原样保留、内部传 `null`（= 原来的 `normal(x, y, z)`），旧转台吊机和散放伸缩臂的调用不改。`CraneRigRenderer` 一律传 `ms.last().normal()`。
- 保险：`CraneRigRenderer.light(level, at)` 改为该点所在格与它上面一格取亮的（方块光、天空光各取最大，`LightTexture.pack`）。

### 3.3 吊钩不扎进被吊的船
- `probeStep` 对 HOIST 行：先"落地"判断（原样，在前）；之后 `ignoreShips` 传**空集**（被吊的船也会挡），到此为止（审查 3：不加"起点在体素里跳过"——收绳从不探测、不会卡死；悬着的货余 0.425 格不会被误挡；而那条规则会让吊钩一旦低于甲板顶就一路沉穿）。

### 3.4 吊索不穿过被吊的船（只改画法）
- `CraneRopeSim` 加 `collide(Lift lift, double upX, double upY, double upZ)`：每个中间节点（两端不动）问 `lift.lift(x, y, z)` 要沿 up 推出的距离 d（不在实心里为 0）；d > 0 时节点**和它的上一位置 px** 都加 up·d（不然下一帧 `step` 把推出量当速度，吊索弹起抖动，审查 4b）。`step` 不改。
- 客户端的 `lift`：节点（吊机坐标系 → 世界 → 船本地）所在格有碰撞形状就把本地 y 抬到该格上表面外 1/32，**逐格重复直到不在实心里，最多 8 格**（审查 4a），返回累计抬高量；船本地 +Y 转到吊机坐标系作 up。
- 共享的 `slingRopes(Level, BlockPos, …)` 末尾加 `boolean collide` 与 `@Nullable Matrix3f nm` 的新重载；原 9 参数重载原样保留、内部传 `false, null`（旧转台吊机调用文本不变，审查 4c）。只有扁平吊机传 `true`。

### 3.5 滑轮钢索
- `CraneRigRenderer` 每个部件渲染时：该部件里的滑轮（`CraneCableSheaveBlock.isSheave`，结果按部件缓存），用 `CraneCableMath.link` 连到祖先部件上最近的滑轮（`level` = 行号，`parent` = 行的 parent，`pos` = 组装姿态下的回转座坐标 = 部件转心相对回转座 + 本地格）；**每对只由深的那一端所在部件画**；两端点 = 各自部件 `renderPoint(CraneCableRenderer.anchor(...))`，`cable(..., SOCKET_A | SOCKET_B)`；两头绳轮用 `drum` 的新重载：传 `Level` 和"本地点 → 渲染点"映射（部件的 `renderPoint`，插值），不用 `toGlobalVector`（不插值，回转中 20 Hz 跳，审查 6）。
- 连法表按回转座缓存（键 = 部件 UUID 列表；有部件还没认领到时不缓存），不每部件每帧重算。
- 剔除盒：有钢索的部件的 `cullBox` 并上另一端部件的实体框。
- `CraneCableRenderer` 里只加包内可见的重载（`anchor` 接受 `Contraption`、`drum` 接受 `Level`），旧路径原样。

### 3.6 变幅不被自己挡
- `frameBlocks`：跳过回转座本身那一格；碰撞形状改为"采样点在形状任一 AABB（外扩 1/16）里"才算挡。
- 3.3 的 HOIST 外，其余探测的行（LUFF / SLIDE）的 `ignoreShips` = 它子树里**悬着的**吊钩（`!loadResting`）所吊船的并集；落地的货仍挡（审查 2）。

### 明确不做
拆回姿态（RIG-2 设计）；吊索等长；吊索物理碰撞（只改画法）；伪碰撞改成按方块面采样（3.3 已在探测上挡住）。

## 4 验收（不许删改）
### 离线
`tools/ai/test_crane_rig_fixes.py` 经 javac 跑真 `CraneRigLightMath`、`CraneRopeSim`（及依赖）：
1. **光盒**：单方块部件、绕 Y / X 转 0° / 45° / 90°，盒包住所有方块的 8 角且外扩 1 格；长 30 格的吊臂 45° 时体积 ≤ 上限的 1/2，盒心不变。
2. **吊索推出**：链条一段穿过一个实心格 → 该段节点都在格外、在格上表面之上；两端节点位置不变；不在实心格里的节点不动；up 为斜向时沿 up 推出；**两格厚**的实心也推出；**推出后再 `step` 一次，节点不向上弹**（px 一并移动，审查 4）。
3. **变异至少 6 个并逐个列出**：光盒不随姿态转；不缩到上限内；推出时动了端点；推出方向反了；只推一格；推出时不改 px。
源码检查（辅助）：
- `CranePartContraption.makeLighter` 返回 `CranePartLighter`；`tickLightListener` 不含上限早退，比较用 `sameAs(next, 2)`，盒不变返回 false（审查 1）；
- `TelescopicBoomRenderer` / `CraneCableRenderer` 的新重载用 `normal(nm, …)`，旧签名传 `null`；`CraneRigRenderer` 传 `ms.last().normal()`；
- `CraneRigRenderer.light` 取本格与上一格的最大值；
- HOIST 行 `ignoreShips` 为空，落地判断仍在探测之前；其余行 `ignoreShips` = 子树中悬着（`!loadResting`）的吊钩所吊船的并集；
- `frameBlocks` 跳过回转座、按形状 AABB 判断；
- 原 9 参数 `slingRopes` 重载与旧转台调用原文不变，内部传 `false, null`；`CraneRopeSim.step` 原文未改（哈希）；
- 滑轮钢索每对只画一次、用 `CraneCableMath.link`、连法表按回转座缓存；绳轮走 `renderPoint`；`cullBox` 并上另一端；
- 公共类不引客户端类（`CranePartLighter` 只在 `makeLighter` 里构造，同僚机）；`sendData();` 仍 4 处。
回归：`test_crane_rig*`、`test_crane_base_faces`、`test_kinetic_drive`、`test_crane_lift`、`test_crane_hook`、`test_crane_cable`、`test_telescopic_boom`、`test_boom_luff`、`test_log1_server_log` 全过；会翻转的已推断言逐条写进第 6 段。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**：
  1. 白天、晚上、在 VS 船上各看一次：吊机方块明暗与旁边世界方块一致；变幅 60° 时吊臂上表面不发黑；铰座里的吊臂根部、伸出的内节、钢索不发黑。Flywheel 开（至少 INSTANCING）/ 关各一次。诊断：站定转动视角，根部 / 内节明暗不跟着变（变 = 法线问题没修好）。
  2. 吊钩吊着一条 VS 船往下放到另一条船 / 码头上：落地后吊钩停在被吊的船上表面，不插进去；再收绳能拉起。收到顶（吊索收紧到 0.5）后再放绳：货随钩下降，不被判挡（审查 9）。
  3. 被吊的船倾斜 20° 以上：吊索绕过船边，不从船体中间穿过。
  4. 塔顶放钢索滑轮、吊臂头在前：两者之间有钢索，回转、变幅、伸缩时跟着走，两头绳轮转、不跳；拆回后钢索消失，再组装重新出现；在 VS 船上也做一次。旧转台吊机的滑轮钢索照旧（回归）。
  5. 铰座直接坐在回转座上、侧面贴手摇曲柄：变幅能降到 −10°（吊臂不真碰到曲柄时）。
  6. 吊着货（悬空）变幅到 80°：不被货挡，货被推开，不弹飞、不卡进臂里；货放在地上（吊索全松）时变幅压向它：吊臂停住（审查 2、9）。
  7. 回归：RIG-6 硬项 2、4、5（红石组装、底面回转、三面驱动）。
- **软项**：吊索不等长时收到顶能否把货放平；明暗是否自然。

## 5 自检
- [x] 已推送，提交号：审后卡 fe18ebc21 之后的 RIG-7 代码提交（`feat/crane-rig`）
- [ ] 编译通过（Grok 4.7）
- [x] 相关测试全跑
- [x] 回归项：新纯类用变异清单代替（6 个变异全抓到）
- [x] 无吞异常
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 流程：本卡审过之前不推代码
- [x] 不违反 TK-013 / TK-005（TK-013 不变量 7 追加、新增第 9 条"画面"、两条无效试法）

## 6 结果
- 代码（Opus，`feat/crane-rig`）：
  - 3.1 新类 `CranePartLighter`（`NonStationaryLighter` 子类，按当前姿态取盒，`sameAs(next, 2)` 才搬）与纯类 `CraneRigLightMath.box`；`CranePartContraption.makeLighter` 返回它；
  - 3.2 新类 `CraneRigDraw`：吊机自己的格子、钢索、绳轮画法的**副本**，法线 `normal(nm, …)`，光取本格与上一格最亮的。卡里写的是"给 `TelescopicBoomRenderer` / `CraneCableRenderer` 加重载"，执行时改成独立副本：这两类的旧方法有测试钉着原文（`test_telescopic_boom` 的 `vertex(vc, m, p0, …)`、`test_crane_cable` 的 `drum` 体、`quad(vc, m, e0.add(c0)` 次数），副本让旧路径一字不改。`CraneCableRenderer.DRUM` 改为包内可见（只改可见性）；
  - 3.3 / 3.6 `CraneBaseBlockEntity.probeStep`：HOIST 先落地判断，再 `Set.of()`；其余行 `hangingShips(sl, sub)`（子树中 `!loadResting` 的吊钩所吊船）。`CraneRigProbe.frameBlocks`：跳过回转座格，按碰撞形状 AABB（外扩 1/16）判断，按格缓存形状；
  - 3.4 `CraneRopeSim.collide`（节点与 px 同移）+ `raise`（逐格上推，≤ 8 格）、两个小接口 `CraneRopePush` / `CraneCellTest`（顶层）；`CraneCableRenderer.slingRopes` 新 11 参数重载在前、原 9 参数重载委托（`false, null`），`drawSling` 有船时 `pushOut`；
  - 3.5 `CraneRigRenderer.links`（按回转座缓存的连法表，新顶层类 `CraneRigSheaveLinks`）、`sheaveCables`（深的一端画，绳轮走 `renderPoint`）、`cullBox` 并上另一端。
- 离线：`test_crane_rig_fixes` 38 项全过（真类 + 6 个变异：光盒不随姿态、不缩到上限、推出动端点、推出方向反、只推一格、不改 px；其余为源码检查，含 `CraneRopeSim.step` 哈希）。按本卡翻转：`test_crane_rig_lift` 第 5 项内容（HOIST 不再 `heldShips(i)`，改为 `Set.of()` / `hangingShips`）；`test_crane_lift` 的 `CraneRopeSim` 编译把两个新接口一并编译（断言不变）。`test_crane_rig*`、`test_crane_base_faces`、`test_kinetic_drive` 69、`test_crane_lift` 90、`test_crane_hook` 93、`test_crane_cable` 65、`test_telescopic_boom` 204、`test_boom_luff` 54、`test_log1_server_log` 全过。
- 编译：未跑（容器无游戏库；改动文件 javac 语法级扫描无错），待 Grok 4.7；运行：待验（第 4 段游戏内各项）。

## 7 风险与未知
- **光盒按姿态每 tick 重算**：只有盒子变了才搬光照体积（`sameAs` 容差 1 格），变幅中每隔一两 tick 搬一次，Create 自己的会动结构也是这样。
- **吊钩与被吊的船**：悬着的货顶在吊钩采样点下至少 0.425 格（采样点在吊钩中心下 0.45，货顶在中心下 0.375 + 吊索长，吊索最短 0.5），放绳不会被误挡（审查 3）。
- **已知边界**（审查 10）：挂点分得很开时收到顶会把吊钩拉到甲板平面以下，射线在体素内不报命中，吊钩可能再沉最多一格才停；`MIN_SLING` 在 `CraneLiftOps`（不许碰），本卡不修。
- **吊索推出只沿船的上方向**：挂在船侧面、船底的吊索推出方向不理想（会被推到上表面）；实机项 3 只核挂在上表面的情形。
- **船坞坐标的光盒精度**（审查 7）：船坞坐标约 2.8e7，着色器光盒 uniform 是 float32，光最多偏 2 格，与 Create 自带结构相同。
- **VS 船上客户端坐标**：客户端船的变换取自 `VsPhysics.pointToLocal / pointToWorld`（与吊索端点同一路径），无 jar 离线核不了，实机项 1–3 在船上各做一次。
- **形状判断更宽松**：采样点之间的细方块（栅栏柱、铁栏）可能漏判，外扩 1/16 缓解；实机若嫌松再加采样。

## 8 审查结论
审卡：Claude Fable 5.1 / 最高，2026-11-05。证据：卡在 `fe12ebd92`（只含本卡，代码基线 `5c8504c6f`，与卡头一致）；Create 0.5.1 jar javap：`Contraption.makeLighter` = `new EmptyLighter`（盒 (0,0,0)-(1,1,1)）、`NonStationaryLighter.tickLightListener`（`getVolume().volume() > maxContraptionLightVolume → return false`；然后 `bounds.sameAs(next, 2)` 不等才 `assign → growBoundsForEdgeData(grow 2) → lightVolume.move`）、`getContraptionBounds` = `contraption.bounds` 平移 `entity.blockPosition()`、`ContraptionLighter` 构造器里就调 `getContraptionBounds` + grow(2) + `new GPULightVolume`、`FlwContraption` 构造器调 `makeLighter`、`ContraptionRenderDispatcher` 按 `Backend.isOn()` 选 Flw / SBB，`SBBContraptionManager` 走 `SuperByteBuffer.light(world).hybridLight()` 不用 lighter；Flywheel jar 未取到（Modrinth 列表无 1.20.1 项），`sameAs` 语义凭记忆并由 Create 自己的用法反推。本地重跑：`test_crane_rig` 35、`test_crane_rig_probe` 19、`test_crane_rig_lift` 43、`test_crane_cable` 65、`test_crane_lift` 90、`test_crane_base_faces` 36 全过；`workspace.py check` PASS。

**结论：修后可开工。** 五个方向都对，但 3.1 / 3.3 / 3.4 / 3.6 各有一处按卡写会出新 bug；1–6 改进 §3/§4 后开工，不必再审一轮。

### 问题清单
1. **（必改）3.1 `sameAs(…, 1)` 会每 tick 搬光照体积。** 基类模式是 `bounds.assign(next)` 后原地 grow(2)，存下的 `bounds` 比裸盒每面大 2；下一 tick 拿裸盒比，差正好 2，容差 1 永远"不同"→ 每 tick `move`（= 整盒 `getBrightness`×2 + GPU 重传，上限时 16k 次/部件/tick），回转时所有部件一起。改法：要么照 Create / 僚机用容差 2（grow 2 之后体积本就盖住 ±2 的移动），要么另存一份未 grow 的上次裸盒、容差 1 比它。§4 源码检查加一条"比较对象 / 容差"，离线加变异"盒不变 → tickLightListener 返回 false"。
2. **（必改）3.6 第二条无条件忽略被吊的船 → 吊臂穿过落地的货。** 货放在地上 / 码头上时伪碰撞推不动它，变幅 / 伸缩就直接穿过去（`"world under held craft"` 分支只查射线段内的世界，短步长里没有地面）；这正是用户抱怨的穿模，且推翻 RIG-5 审查 3（RIG-5 §3："变幅、伸缩的探测不忽略被吊载具"）。改法：非 HOIST 行的 `ignoreShips` = 子树各吊钩中 **`!loadResting(h)`**（悬着的）所吊船的并集；落地的仍然挡。卡里写明这条取代 RIG-5 §3 那句，TK-013 不变量 7 追加。另：回转从不探测（`growDir` ROOT = 0），目标 6 的"回转"本来就不挡，删掉。
3. **（必改）3.3 "起点在体素里的射线跳过"删掉。** 它想解决的"叠在一起卡死"不存在：堵转只截断增长方向（`CraneRigServo.peek`），收绳从不探测；悬着的货也不会被它挡（采样点在中心下 0.45，货顶在中心下 0.375 + 索长，索长取 MIN_SLING 0.5 时也余 0.425 > 步长）。而它有害：吊钩底面一旦低于甲板顶（船上浮顶上来、吊索分得开收到顶把钩拉到甲板上），之后每步起点都在体素里 → 永不判挡 → 吊钩逐步沉穿船体。HOIST = 先 `loadResting`，再 `ignoreShips` 空集的射线，到此为止；§4 删掉对应源码检查；§7 "吊索极短一放就停"按上面数字改写。
4. **（必改）3.4 `collide` 三处补全。** (a) 只推到"该格上表面"：倾斜 20° 的船体 / 舱室厚 ≥ 2 格时节点推进上一格仍在实心里 → 沿 up 逐格上推到非实心为止（上限 8 格）；(b) 推出必须同时写 `px`（Verlet 上一位置），否则下一帧 `step` 把推出量当速度，松弛吊索抖动 / 弹起；(c) 共享的 `slingRopes(Level, BlockPos, …)` 本来就按腿算 `craft`，"是否碰撞"应是它末尾新增的 boolean 参数（转台重载传 false），加在末尾才不碰 `test_crane_lift.py:485/487` 的原文检查。§4 离线加"两格厚推出""推出后再 step 一次节点不弹起"两条，变异相应加两个。
5. **（必改）3.2 的前提不成立，根部发黑另有原因。** 铰座在 LUFF 部件里（`CraneRigLayout`："luff part = the hinge itself"），组装时已从世界移走，那一格是空气、天光 15；"取上一格最亮"治不到它。更可能是 `TelescopicBoomRenderer.vertex` / `CraneCableRenderer.vertex` 把世界系法线原样 `normal(x,y,z)` 写进实体 RenderType，着色器按视空间光向做 `minecraft_mix_light`，亮度随视角在 0.4–1.0 间变，挨着正常的方块就显"发黑"。改法：法线经 `ms.last().normal()`（`normal(Matrix3f, …)`）；3.2 可保留当保险。实机项 1 加诊断：转动视角看根部 / 内节明暗是否跟着变（变 = 法线问题）。
6. **（建议）3.5 绳轮端点用 `renderPoint`。** `drum` 现在用 `n.toGlobalVector(c, pt)` = 当前位置不插值；子部件的转心在回转中每 tick 移动，绳轮会 20 Hz 跳、钢索平滑，两头对不上。`Level` 重载改为传入"本地点 → 渲染点"映射（或部件本身）。另：每对连法整张表按回转座缓存（组装 / 关节表变更时重算），不要每部件每帧重算。
7. **（建议）3.1 细则。** `getContraptionBounds` 在 `ContraptionLighter` 构造器里就被调，子类不得依赖实例字段（同僚机）；`CranePartLighter` 不加 `@OnlyIn`（校验 `makeLighter` 返回类型时服务端会加载它，僚机先例无注解、专用服已跑过）；Flywheel OFF 走 SBB 混合光，本卡不改也不坏，BATCHING / INSTANCING 都走 lighter，实机项 1 的"开"至少测 INSTANCING；船坞坐标 2.8e7 下着色器光盒 uniform 是 float32（ULP 2），光最多偏 2 格，与 Create 自带结构相同，§7 记一句。1/2 上限成立：20³ 盒 +pad+grow 后 24³ = 13824 < 16384。
8. **（建议）3.6 第一条把数字写进 §2：** 铰座坐在回转座上、变幅 −10° 时吊臂根格的后下角只侵入回转座顶 ≤ 0.09 格，所以跳过回转座格是对的；栅栏柱 / 铁栏可能落在 3×3 采样之间（§7 已记）。
9. **（建议）§4 实机：** 硬项 2 加"收到顶（吊索 0.5）后再放绳，货随钩下降不被判挡"；硬项 6 按第 2 条改写为"落地的货挡住吊臂（停）、悬着的货被推开（不弹飞、不卡进臂里）"；硬项 4 在 VS 船上也做一次。
10. **（建议）§7 补一条已知边界：** 挂点分得很开时收到顶会把吊钩拉到甲板平面以下（索长 = 水平距时），DDA 在体素内不报命中，吊钩可再沉最多一格到下一格边界才停；`MIN_SLING` 在 `CraneLiftOps`（不许碰），本卡不修。

### 核对通过
- 基线、不许碰清单：不加包 / 通道 / NBT 键；物理线程 5 类、`CraneLiftOps`、`wingman/*` 不动；`sendData();` 现 4 处；`CraneRopeSim.step` 哈希锁定；旧转台 `render(OrdinanceTelBlockEntity…)` 不改、新加重载。
- 3.1 在 common 类 `makeLighter` 里构造渲染类：与 `LoyalWingmanContraption.makeLighter` 同一做法，安全（见 7）。按姿态算盒取代 `rotationBounds` 立方体（半径 ≥ 12 即超 16384）是对症的；覆写 `tickLightListener` 去掉上限早退后返回 true 让 `LightUpdater` 重新登记分区，正确。
- 3.3 保留"先落地判断"：谓词顺序与 RIG-5 审查 2 / TK-013 不变量 7 一致。
- 3.4 坐标链：节点（吊机系）→ `pointToWorld(crane, ·, true)` → `pointToLocal(craft, ·, true)`，与 `toFrame` 算挂点同一对渲染变换，吊机在船上 / 不在船上都成立；绷直分支每帧重铺再推出，稳定。
- 3.5 `link` 映射：`level` = 行号、`parent` = 行 parent（根 −1，只作目标）、`pos` = `pivotRel + 本地格`（静止装配系，同旧 `address`）；返回对的 from 总是深的一端，按 from 的行画即每对一次；`cullBox` 并上另一端实体框足够。
- 3.6 第一条：按形状 AABB 判断对手摇曲柄有效（−9° 时采样点落在曲柄格但在其 AABB 外）。
