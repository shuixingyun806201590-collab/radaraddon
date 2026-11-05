# RIG-7 扁平吊机实机修正：光照、吊钩/吊索穿模、滑轮钢索、变幅被自己挡

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 5.1 审）
- 来源：用户 11-05 实机（构建 c473821f7，含 2899f2a31 / 551bc7f7f / 5c8504c6f），截图两张、`latest.log`；用户原话："好像能将就用了 但还有很多bug""还有渲染有奇怪的阴影 并且绳子和VS实体互动部分时候（向下）会穿模 而且链接的那个绳子不见了"。追问后用户选定：
  - 阴影 = "方块本身发黑/明暗不对" + "吊臂根部/伸缩节发黑"；
  - 穿模 = "吊钩扎进被吊的船" + "吊索穿过被吊的船"；
  - 链接的绳子 = "塔顶到吊臂头那根"（旧转台吊机滑轮之间自动连的钢索）。
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话（碰 VS 交互与渲染）
- 基线：`feat/crane-rig@dfd4a761d` 之后含本卡的提交（代码基线 5c8504c6f）｜分支名：`feat/crane-rig`（续提交）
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
6. **变幅、伸缩、回转不被自己吊着的货挡**：吊着的船不再挡住吊臂；吊臂真的压到它时，由已有的伪碰撞把船推开。起升仍按第 2 条。
- 明确不做：拆回时回转对齐 90°、其余关节归零（RIG-2 设计，用户另说再改）；吊索不等长导致吊起来歪（收到顶时已有的"收紧吊索"会把它们收到一样短，第 4 段实机项核）。

## 2 已证事实
- **实机日志**（`latest.log`，11-05 20:21–20:43）：
  - 组装 / 拆回几十次都成功，胶每次放回（551bc7f7f 生效）；在 VS 船 170 / 172 上组装、回转、吊 VS 船 171 / 173 都走通；无吊机相关异常。
  - `stall ... joint 1 luff stopped at 0.0 (wanted -9.0): block.radaraddon.crane_base at <回转座自己>`（20:23:33、20:41:03）；`... block.create.hand_crank at 404, 68, -279`（20:23:08、20:35:05，贴在回转座侧面）。
  - `stall ... joint 1 luff stopped at 76.1 (wanted 75.8): VS ship 173`（20:41:30，173 就是这台吊钩吊着的船，`lift ... craft 173`）。
  - 吊索挂上时长度 4.05 / 1.63 / 1.39 / 4.07（20:36:33–37）。
- **部件光照**：`CranePartContraption` 没有覆写 `makeLighter`，Create `Contraption.makeLighter()` 默认 `new EmptyLighter(this)`（javap）。本仓 `wingman/WingmanContraptionLighter.java` 头注释记过同一问题："基类 Contraption.makeLighter 是 EmptyLighter（1×1×1）……机翼上表面会发黑"，并记了第二个坑：光照体积超过 Create `maxContraptionLightVolume`（默认 16384）时 `NonStationaryLighter.tickLightListener` 直接返回（javap 核过），光盒钉住不动、整体发黑。
  - `NonStationaryLighter.getContraptionBounds()` = `contraption.bounds` 平移到 `entity.blockPosition()`（javap）。部件的 `bounds` 是绕转心、能装下任何朝向的立方体（`rotationBounds`），长吊臂（半径 ≥ 12）就超上限。
- **附加画面的光照**：`CraneRigRenderer.light(level, at)` = `LevelRenderer.getLightColor(level, 该点所在格)`（:204–206）。吊臂根部取的是铰座那一格的中心（:131），铰座是实心方块，格内光为 0 → 发黑；内节取内节中点那一格，伸缩时常在吊臂自己的方块格里。
- **吊钩扎进被吊的船**：起升探测把这只钩吊着的船放进 `ignoreShips`（`CraneBaseBlockEntity.probe` → `probeStep` → `heldShips(i)`，RIG-5），吊钩碰到它不停；伪碰撞 `CraneRigLift.contact` 只拿部件方块的**中心**做体素测试（:234–244），吊钩半截插进船里时中心还在外面，推不开。
- **吊索穿船**：吊索是客户端的小链条模拟（`CraneCableRenderer.drawSling` → `CraneRopeSim.step`，两端钉住），不和任何方块碰撞，船倾斜时直线穿过船体。
- **滑轮钢索**：旧转台吊机由 `CraneCableRenderer.render(OrdinanceTelBlockEntity…)`（:47–100）画：每级结构里的滑轮（`CraneCableSheaveBlock.isSheave`，吊臂头也算）用 `CraneCableMath.link(level, parent, pos)` 连到祖先级上最近的滑轮，两端过各自结构的 `toGlobalVector(anchor(...))`，再画两头绳轮（`drum`）。扁平吊机的 `CraneRigRenderer` 没有这一段。
- **变幅被自己挡**：`CraneRigProbe.frameBlocks`（:89–110）对每个采样点所在格，只要方块非空气且碰撞形状非空就算挡住：不排除回转座本身，也不看采样点是否真在形状里（手摇曲柄只占格子一部分）。

## 3 设计（定死）
### 3.1 部件光照
- 新类 `crane/rig/CranePartLighter`（顶层，`extends NonStationaryLighter<CranePartContraption>`），`CranePartContraption.makeLighter()` 返回它。
- 光盒 = 部件方块的**当前姿态**包围盒（部件本地方块的最小/最大格，8 个角经当前四元数转到世界、平移到锚点），外扩 1 格；体积超过 `maxContraptionLightVolume` 的 1/2 时，以包围盒中心为心等比缩到上限内（留余量给 `growBoundsForEdgeData`）。
- 覆写 `tickLightListener`：包围盒变化（`sameAs(…, 1)` 不等）才 `assign` → `growBoundsForEdgeData` → `lightVolume.move`；不做上限早退（已在算盒时保证）。
- 纯计算放 `crane/rig/CraneRigLightMath.box(...)`（纯 Java，离线测）。

### 3.2 附加画面的光照
- `CraneRigRenderer.light(level, at)` 改为：该点所在格与它上面一格取亮的（方块光、天空光各取最大，`LightTexture.pack`）。根部、内节、起升钢索、吊索、滑轮钢索都走它。

### 3.3 吊钩不扎进被吊的船
- `probeStep` 对 HOIST 行：先"落地"判断（原样，在前）；之后 `ignoreShips` 传**空集**（被吊的船也会挡）。
- `CraneRigProbe.rays`：起点已经在某条船体素里的射线，那条船不算这条射线的障碍（不会被叠在一起卡死；可以收绳拉开）。

### 3.4 吊索不穿过被吊的船（只改画法）
- `CraneRopeSim` 加 `collide(CellTest test, double upX, double upY, double upZ)`：每个中间节点（两端不动），若在实心格里，沿 up 方向推到该格上表面外 1/32；`step` 不改。
- `CraneCableRenderer.drawSling` 加参数 `craft`（Object，可空）：非空时在 `step` 之后调 `collide`，格判断 = 节点点（吊机坐标系 → 世界 → 船本地）所在方块有碰撞形状，up = 船本地 +Y 转到吊机坐标系。只有扁平吊机的 `slingRopes` 调用传 `craft`；旧转台吊机的调用传 `null`（行为不变）。

### 3.5 滑轮钢索
- `CraneRigRenderer` 每个部件渲染时：该部件里的滑轮（`CraneCableSheaveBlock.isSheave`，结果按部件缓存），用 `CraneCableMath.link` 连到祖先部件上最近的滑轮（`level` = 行号，`parent` = 行的 parent，`pos` = 组装姿态下的回转座坐标 = 部件转心相对回转座 + 本地格）；**每对只由深的那一端所在部件画**；两端点 = 各自部件 `renderPoint(CraneCableRenderer.anchor(...))`，`cable(..., SOCKET_A | SOCKET_B)`；两头绳轮用 `drum` 的 `Level` 重载。
- 剔除盒：有钢索的部件的 `cullBox` 并上另一端部件的实体框。
- `CraneCableRenderer` 里只加包内可见的重载（`anchor` 接受 `Contraption`、`drum` 接受 `Level`），旧路径原样。

### 3.6 变幅不被自己挡
- `frameBlocks`：跳过回转座本身那一格；碰撞形状改为"采样点在形状任一 AABB（外扩 1/16）里"才算挡。
- 3.3 的 HOIST 外，其余行（ROOT / LUFF / SLIDE）的 `ignoreShips` = 它子树里所有吊钩吊着的船（`heldShips` 并集）。

### 明确不做
拆回姿态（RIG-2 设计）；吊索等长；吊索物理碰撞（只改画法）；伪碰撞改成按方块面采样（3.3 已在探测上挡住）。

## 4 验收（不许删改）
### 离线
`tools/ai/test_crane_rig_fixes.py` 经 javac 跑真 `CraneRigLightMath`、`CraneRopeSim`（及依赖）：
1. **光盒**：单方块部件、绕 Y / X 转 0° / 45° / 90°，盒包住所有方块的 8 角且外扩 1 格；长 30 格的吊臂 45° 时体积 ≤ 上限的 1/2，盒心不变。
2. **吊索推出**：链条一段穿过一个实心格 → 该段节点都在格外、在格上表面之上；两端节点位置不变；不在实心格里的节点不动；up 为斜向时沿 up 推出。
3. **变异至少 4 个并逐个列出**：光盒不随姿态转；不缩到上限内；推出时动了端点；推出方向反了。
源码检查（辅助）：
- `CranePartContraption.makeLighter` 返回 `CranePartLighter`；`tickLightListener` 不含上限早退；
- `CraneRigRenderer.light` 取本格与上一格的最大值；
- HOIST 行 `ignoreShips` 为空，落地判断仍在探测之前；`rays` 对起点在体素里的船跳过；其余行 `ignoreShips` = 子树吊钩所吊船的并集；
- `frameBlocks` 跳过回转座、按形状 AABB 判断；
- `drawSling` 旧调用传 `null`；`CraneRopeSim.step` 原文未改（哈希）；
- 滑轮钢索每对只画一次、用 `CraneCableMath.link`；`cullBox` 并上另一端；
- 公共类不引客户端类（`CranePartLighter` 只在 `makeLighter` 里构造，同僚机）；`sendData();` 仍 4 处。
回归：`test_crane_rig*`、`test_crane_base_faces`、`test_kinetic_drive`、`test_crane_lift`、`test_crane_hook`、`test_crane_cable`、`test_telescopic_boom`、`test_boom_luff`、`test_log1_server_log` 全过；会翻转的已推断言逐条写进第 6 段。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**：
  1. 白天、晚上、在 VS 船上各看一次：吊机方块明暗与旁边世界方块一致；变幅 60° 时吊臂上表面不发黑；铰座里的吊臂根部、伸出的内节、钢索不发黑。Flywheel 开 / 关各一次。
  2. 吊钩吊着一条 VS 船往下放到另一条船 / 码头上：落地后吊钩停在被吊的船上表面，不插进去；再收绳能拉起。
  3. 被吊的船倾斜 20° 以上：吊索绕过船边，不从船体中间穿过。
  4. 塔顶放钢索滑轮、吊臂头在前：两者之间有钢索，回转、变幅、伸缩时跟着走，两头绳轮转；拆回后钢索消失，再组装重新出现。旧转台吊机的滑轮钢索照旧（回归）。
  5. 铰座直接坐在回转座上、侧面贴手摇曲柄：变幅能降到 −10°（吊臂不真碰到曲柄时）。
  6. 吊着货变幅到 80°：不被货挡；货被吊臂推开，不穿进吊臂。
  7. 回归：RIG-6 硬项 2、4、5（红石组装、底面回转、三面驱动）。
- **软项**：吊索不等长时收到顶能否把货放平；明暗是否自然。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7）
- [ ] 相关测试全跑
- [ ] 回归项：新纯类用变异清单代替
- [ ] 无吞异常
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 流程：本卡审过之前不推代码
- [ ] 不违反 TK-013 / TK-005

## 6 结果
（执行者填）

## 7 风险与未知
- **光盒按姿态每 tick 重算**：只有盒子变了才搬光照体积（`sameAs` 容差 1 格），变幅中每隔一两 tick 搬一次，Create 自己的会动结构也是这样。
- **吊钩与被吊的船**：吊索极短、挂点离吊钩远时，吊钩一放就会碰到船（物理上就是吊钩压在货上）；这时收绳正常、放绳停住。
- **吊索推出只沿船的上方向**：挂在船侧面、船底的吊索推出方向不理想（会被推到上表面）；实机项 3 只核挂在上表面的情形。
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
