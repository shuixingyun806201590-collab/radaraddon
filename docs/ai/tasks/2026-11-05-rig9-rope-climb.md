# RIG-9 扁平吊机的绳子能爬：起升钢索 + 吊索，人跟着吊机动、跟着转

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1 11-05：修后可开工；第 8 段必须改 1–4、建议 5–11 已补进第 3 段，不再审一轮）
- 来源：用户 11-05："然后吊机的吊绳可以让玩家攀爬 同时当吊臂移动时在绳子上的玩家也能跟着一起动和旋转"。追问后用户选定绳子 = "起升钢索（吊臂头→吊钩）" + "吊索（吊钩→货物）"；手感按提问里写的：像梯子——靠上去按前进/跳往上爬，潜行停在绳上不滑，没动作慢慢往下滑；变幅、回转、伸缩、收放绳时人跟着绳子走，回转时视角也跟着转。
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏（含专用服 `allow-flight=false` 一项）
- 审查：Claude Fable 5.1 / 最高；不是执行会话（碰玩家移动、双端）
- 基线：`feat/crane-rig@dc4fe4190`｜分支名：`feat/crane-rig`（续提交）
- 部署：经 `integrate-*` 由 Grok 4.6 部署
- 相关技术卡：[TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)；[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)（结构梯子 `ContraptionClimb`）；[RIG-5](2026-11-04-rig5-lift.md)；[RIG-7](2026-11-05-rig7-field-fixes.md)
- 不许碰：VS 物理线程 5 个钉哈希的类、`CraneLiftOps`、`ordinance_tel` / `OrdinanceTelNest*`（旧转台吊机的绳子本卡不做）、`wingman/*`、`BoardingLadderEntity`（只照抄它的防飞行踢做法）；RIG-2 同步（`sendData();` 仍 4 处）；Registry ID、NBT 键、SavedData；不加通道 / 包 / 方块 / Mixin。

## 1 目标与玩家可见结果
1. **起升钢索能爬**：吊臂头导向滑轮到吊钩顶那根竖绳。走到绳边面朝它按前进（或在空中碰到它、或按跳）就抓住；抓着时：前进 / 跳 = 往上爬，潜行 = 停住不滑，不按 = 慢慢往下滑（都是原版梯子的速度），左右键绕着绳子挪，后退 = 松手掉下去。
2. **吊索能爬**：吊钩到货物挂点的每根吊索，吊着货（绳子绷紧）时同样能爬；货落地、吊索松了（画成下垂）时不能抓（直线和画面对不上）。
3. **人跟着绳子走**：抓着绳时回转、变幅、伸缩、收放绳，人跟着手里那一点一起动：收绳时跟着吊钩一起上升，放绳时一起下降；回转时人的朝向（视角）跟着转同样的角度，人相对吊臂的方位不变。吊机装在 VS 船上也一样。
4. **抓着绳不掉血、不被踢**：抓着、滑下去都不摔伤；松手后从松手的高度起算摔落；专用服 `allow-flight=false` 时在绳上挂多久都不被"飞行"踢出。
5. **旧东西不变**：机械动力结构上的梯子 / 藤蔓 / 脚手架照旧能爬；没抓绳时人在吊机下走动不受影响（在地上不按前进、或背对绳子走过去不会被抓住）。
- 明确不做：从绳顶翻上吊臂；旧转台吊机（`ordinance_tel`）的绳子；塔顶滑轮钢索；玩家手里拉着的那截绳（Holders）；船自身平移带人（见第 7 段）。

## 2 已证事实
- **结构梯子已有一套**：`contraption/ContraptionClimb.climbing(LivingEntity)`（:29–44）只对玩家、排除旁观 / 飞行 / 坐着（:30），每侧每 tick 缓存一个答案；`mixin/MixinLivingEntityContraptionClimb` 在 `onClimbable`/`m_6147_` RETURN 上把它并进来（双端）；客户端 `mixin/client/MixinLocalPlayerContraptionLadder` 在 `move`/`m_6478_` RETURN、`MoverType.SELF`、`zza > 0` 且 `ContraptionClimb.climbing` 时补 `horizontalCollision = true`，原版 `travel` 随后的 `(horizontalCollision || jumping) && onClimbable()` 就把 y 速度设成 0.2（往上爬）。`tools/ai/test_tel_gunner.py` 第 1 段按文本钉了这三处（只查包含，不查整段）。
- **原版梯子物理**（1.20.1 `LivingEntity.handleOnClimbable`）：`onClimbable()` 为真时水平速度夹到 ±0.15、y 不低于 −0.15、玩家潜行时 y 不低于 0，且清摔落距离。只要客户端本地玩家的 `onClimbable()` 为真，第 1 条的手感（除"抓住 / 松手 / 绕绳"外）原版就有。
- **起升钢索的几何**：`client/CraneRigRenderer.rope`（:172–187）顶 = 父部件 `renderPoint(head + (0, −PIVOT_DOWN, 0)) − (0, SHEAVE_RADIUS, 0)`，head = `centerOf(row.jointRel − parentRow.pivotRel)`；底 = 吊钩 `renderPoint(center + (0, HOOK_TOP, 0))`；高差 < 0.02 不画。`CranePartEntity.renderPoint`（:140）在 pt = 1 时就是这一 tick 的位姿，双端都有（服务端 `xo` / `prevRot` 照常更新）。
- **吊索的几何**：吊钩眼 = 吊钩 `renderPoint(center − (0, HOOK_EYE_DOWN, 0))`（`CraneRigRenderer`:105–107，`CraneRigLift.publishHook`:123 同一点）；挂点 = `CraneRopeLeg.attach`（被吊船的船坞坐标），世界点 `VsPhysics.pointToWorld(shipAt(attach), attach, false)`（`CraneRigLift`:282–283）。服务端 `CraneBaseBlockEntity.ropes(row)`（:365）；客户端 `ropeSync()`（:397）里 `{Hook, Legs, Holders}`（`CraneRopeOps.writeSync`:334–356），Legs 是 `CraneRopeLeg.saveAll`。Holders 是手里拉着绳头的玩家，不是挂好的吊索。
- **吊钩只随回转转**：`CraneRigKinematics.solve` HOIST（:107–119）挂着时 q = q0（回转座的回转），所以吊钩本地 +X 的水平朝向就是吊机的回转朝向（吊机在船上时再乘船的转动）。
- **坐标系**：部件实体和回转座在同一坐标里（吊机在 VS 船上时是船坞坐标）；`CraneRigLift.publishHook`（:123–127）先取船坞点再 `VsPhysics.pointToWorld(crane, p, false)` 转世界。玩家在世界坐标。
- **回转座双端 tick**：`CraneBaseBlockEntity.tick`（:549）在 `assembled && servo && isLiveMinecraftLevel`（:569–572）之后双端算位姿、`setPose` 给每个部件；方块实体在实体之后 tick，所以玩家 tick 时部件位姿是上一 tick 末的——本卡的跟随只用"本卡自己上一 tick 记下的世界端点"做差，不依赖实体 tick 顺序。
- **防飞行踢**：`ServerGamePacketListenerImpl.aboveGroundTickCount`（SRG `f_9737_`）；`vehicle/ladder/BoardingLadderEntity.ground`（:235–247）用 `ObfuscationReflectionHelper.findField` 清零，找不到时 warn 一次、以后不再试。
- **速度上限**：RIG-8 后回转最快 30°/s（`CraneRigDrive.TURN_MAX`），半径 24 格时绳上一点每 tick 走 ≤ 0.63 格，远低于服务端"移动过快"的阈值。

## 3 设计（定死）
### 新类（全是顶层类）
- `crane/CraneRopeClimbMath`（纯 double，无 MC 依赖，离线测试直接 javac）：
  - 常量：`GRAB = 0.45`（人轴到绳 ≤ 这个能抓）、`HOLD = 0.3`（抓着时人轴离绳最多这么远）、`LET_GO = 1.0`（离开这么远就算脱手，防表错位）、`SERVER_NEAR = 0.75`、`SLACK = 0.3`（审查 4：与 `CraneLiftOps.SLACK` 同值，源码检查钉住）、`TOP_GAP = 1.9`（钢索顶下留出人高，头不顶进滑轮）、`FACE_COS = 0.5`（地上抓绳要面朝绳 ±60°）、`CHEST = 0.9`、`CHEST_TOL = 0.25`、`KNEE = 0.5`、`FOOT_UNDER = 0.2`、`LET_GO_BACK = HOLD + 0.05`、`AXIS_LO = 0.1`、`AXIS_HI = 1.7`、`COOLDOWN = 10`。
  - `closest(a, b, p, q)`：线段 ab（绳，a 顶 b 底）与线段 pq（人轴，脚 +0.1 到 +1.7）最近点，返回 {t（绳上从 b 量的比例 0..1）, u（人轴上）, 距离}；平行时取人轴中点投影（Ericson 5.1.9）。
  - `follow(a0, b0, a1, b1, hoist, pos, dYaw)`：旧绳上人脚投影点 Q0（从底量 t0），新点 Q1：钢索（`hoist`）保持**离底（吊钩）的距离** s = t0·|a0−b0|，夹到 [0, max(0, |a1−b1| − TOP_GAP)]；吊索保持比例 t0。人相对 Q0 的水平偏移按 dYaw 绕竖轴转（y 不变），返回位移 Q1 + 转后偏移 − pos，第 4 个数 = 1 表示钢索被 TOP_GAP 压住了（审查 10）。
  - `ropeY(a, b, feet)`：绳上离胸口点（脚 + CHEST）最近那点的 y（审查 3，绳斜时也对）。
  - `yawOf(x, z)` = `atan2(−x, z)` 度（MC 朝向）；`wrap`；`rotYaw(x, z, deg)`：使 `yawOf` 加 deg 的转动（x' = x cos − z sin，z' = x sin + z cos）。
  - `taut(chord, length)` = chord ≥ length − SLACK。
  - `grab(dist, onGround, forward, faceCos, ropeY, feetY, minFeetY)`：dist ≤ GRAB、feetY ≥ minFeetY，且 地上：按前进、faceCos ≥ FACE_COS、ropeY ≥ feetY + CHEST − CHEST_TOL（审查 3）；空中：ropeY ≥ feetY + KNEE（审查 7，甲板挂点边跳一下不被粘住）。按跳 = 先跳起来、空中再按空中规则抓。钢索 minFeetY = 绳底（吊钩顶）− FOOT_UNDER（审查 10：人不和吊钩方块重叠，要先站上吊钩）；吊索 = −∞。
  - `hold(ox, oz)`：水平偏移长于 HOLD 时缩到 HOLD，返回要补的位移。
- `crane/CraneRopeSeg`：一根可爬的绳（数据类）：回转座位置 `long base`、行 `row`、`leg`（−1 = 起升钢索）、世界端点 `top` / `bottom`、吊钩回转朝向 `heading`（MC 度）。
- `crane/CraneRopeGrip`：客户端本地玩家抓绳状态（普通字段，不含客户端类引用，所以能放 common）：玩家 id、`CraneRopeSeg` 的键（base/row/leg）、上一 tick 的 top/bottom/heading、冷却。只在客户端线程读写。
- `crane/CraneRopeClimb`（common，`@Mod.EventBusSubscriber` FORGE 总线）：
  - **登记**：`track(CraneBaseBlockEntity)`，每侧一个弱引用集合（`Collections.newSetFromMap(new WeakHashMap<>())`），回转座 tick 里调；取用时滤掉 `isRemoved()`、`!assembled()`、关卡不同的。`ServerStoppedEvent` 清服务端集合；客户端 `LevelEvent.Unload`（客户端关卡）和登出清客户端集合（审查 11）。
  - **服务端缓存**（审查 5）：`segments` 服务端每关卡每 tick 算一次（按 gameTime 缓存）；客户端不缓存（START 一次、回转座摆位后一次只算那一台）。
  - **`segments(Level, List<CraneRopeSeg> out)`**：对该侧登记的每台吊机、每个 HOIST 行（父行有效、两个部件都 `boundPart` 到）：起升钢索按第 2 段几何（高差 ≥ 0.02 才算）；吊索 = 吊钩眼到每根 leg 的挂点（挂点所在船找不到就跳过；`taut` 才算）；腿表服务端 `base.ropes(row)`、客户端解析 `ropeSync()` 里该吊钩的 `Legs`。吊机所在船 `VsPhysics.shipAt(level, base.getBlockPos())` 不为空时端点用 `pointToWorld(crane, p, false)`、朝向用 `directionToWorld`。只走 `VsPhysics`。
  - **`climbing(Player)`**（给 `ContraptionClimb` 调）：客户端 = `CraneRopeGrip` 抓着且是这个玩家；服务端 = 人轴离任一绳 ≤ `SERVER_NEAR` 且上一 tick 起下落 ≤ 0.2 格（审查 6，从吊臂头掉下、贴着钢索坠落的人照样摔伤）。
  - **服务端 `PlayerTickEvent` END**：合格玩家（非旁观 / 飞行 / 坐着 / 睡觉 / 鞘翅 / 死亡 / 水中 / 游泳，审查 9）`climbing` 为真时 `resetFallDistance()` 并把 `aboveGroundTickCount` 清零（照抄 BoardingLadder 的反射：`f_9737_`、找不到 warn 一次后不再试，不吞成静默）。
- `client/CraneRopeClimbClient`（`Dist.CLIENT`，FORGE 总线），只处理 `event.player == Minecraft.getInstance().player`：
  - **`PlayerTickEvent` START**（在原版 `travel` 之前）：不合格 → 松手。抓着：本 tick 的 `segments` 里找不到那根绳 → 松手。没抓、冷却为 0：算 `segments`，取最近的、满足 `grab` 的那根抓住（只记端点 / 朝向，不移动）。
  - **跟随在回转座摆位之后**（审查 1）：`CraneBaseBlockEntity.tick` 摆位循环（:590–599）之后加一行 `CraneRopeClimb.posed(this)`；客户端且本地玩家正抓着这台吊机的绳时，经 `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, …)` 调 `CraneRopeClimbClient.posed(base)`：只算这一台的绳，找回那根（找不到 → 松手），用记下的端点 / 朝向和本 tick 刚摆好的端点 `follow`，`move(MoverType.SHULKER, d)`（和世界方块碰撞），`dYaw` 加到 `yRot` / `yRotO`、`yHeadRot(O)`、`yBodyRot(O)`；被 TOP_GAP 压住时 `deltaMovement.y` 夹到 ≤ 0（审查 10）；人轴离绳 > `LET_GO` → 松手；记下本 tick 端点 / 朝向。这样人和绳用同一帧端点（渲染都在 lerp(N−1, N)），不慢一 tick。
  - **`PlayerTickEvent` END**（`travel` 之后）：抓着时：按后退（`input.forwardImpulse < 0`）→ 这 tick 不 `hold`，偏移 > `LET_GO_BACK`（HOLD + 0.05）就松手并进冷却（审查 2：原版每 tick 最多退 0.15，从 0.3 一 tick 就过线）；否则 `hold` 把人拉回 `HOLD` 以内（`move(MoverType.SHULKER, …)`）；站到东西上（`onGround`）且没按前进 → 松手（踩到吊钩、甲板、地面）。
  - `ClientPlayerNetworkEvent.LoggingOut` 和换关卡时清 `CraneRopeGrip`。
### 改的地方（各一行，只加不删）
- `ContraptionClimb.climbing`：在第 30 行的排除之后、缓存之前加 `if (CraneRopeClimb.climbing(p)) return true;`（不进结构梯子的缓存，抓住的当 tick 就生效）。现有两个 Mixin 不改，客户端"按前进补 horizontalCollision"对绳子自动生效。
- `CraneBaseBlockEntity.tick`：在 :569–572 的守卫之后加 `CraneRopeClimb.track(this);`，摆位循环（:590–599）之后加 `CraneRopeClimb.posed(this);`（审查 1）。
### 存档 / 网络
- 不加 NBT 键、不加包、不改协议：移动本来就是客户端说了算，服务端只收位置包；服务端那一侧只管摔落和飞行计数。
### 明确不做
- 第 1 段"明确不做"各条；不加新 Mixin；吊索的下垂形状（只在绷紧时可爬，按直线）。

## 4 验收（不许删改）
离线（`tools/ai/test_crane_rope_climb.py`，javac 跑真的 `CraneRopeClimbMath`；改动后的旧测试全过）：
1. 最近点：竖绳，人轴在 0.3 / 0.5 外 → 距离 0.3 / 0.5（能抓 / 不能抓）；斜绳、绳端在人轴上下方、平行段各一例，与暴力采样差 < 1e-6。
2. 跟随（钢索）：回转（顶、底一起绕竖轴转 10°）→ 人位移等于手里那点的位移加偏移转 10°；收绳（底升 1、顶不动）→ 人升 1；放绳（底降 1）→ 人降 1；人离钩已大于 `长度 − TOP_GAP` 时收绳 → 人被压到 `长度 − TOP_GAP`。
3. 跟随（吊索）：两端各自移动 → 保持比例（同一绳上 t 不变）。
4. 朝向：吊钩 +X 绕 +Y 右手转 +θ → MC 朝向变 −θ；偏移按同一 dYaw 转后，人相对吊臂的方位（人到绳的方向与吊钩 +X 的夹角）不变。
5. 抓绳规则：空中靠近 → 抓；地上不按键 → 不抓；地上按前进、面朝、绳点在胸口以上 → 抓；背对 → 不抓；吊索在甲板挂点附近（绳点低于脚 + 0.9）→ 不抓；超过 `GRAB` → 不抓。
6. 抓着：`hold` 后偏移 ≤ `HOLD`；`taut`：弦 ≥ 长 − 0.15 可爬，更松不可爬。
7. 闭环：半径 20 格、30°/s 回转 100 tick，每 tick `follow` + `hold`，人始终离绳 ≤ `HOLD`，累计转向 −150°（±1e-6）。
8. 变异：钢索改成保持比例、或 dYaw 符号反、或偏移不转 → 第 2 / 4 / 7 条至少一条失败（交付时贴输出）。
9. 源码：`ContraptionClimb` 在缓存前调 `CraneRopeClimb.climbing`；回转座 tick 守卫后 `track(this)`；新事件类顶层、客户端类只在 `Dist.CLIENT`；反射清零照 BoardingLadder（`f_9737_`、warn 一次）；`mixins.radaraddon.json` 不变；没有新 NBT 键 / 包；`sendData();` 仍 4 处；`test_tel_gunner.py` 第 1 段照旧通过。
游戏内（交整合卡）：
- G1 起升钢索：面朝绳按前进 → 往上爬；松键 → 慢慢滑；潜行 → 停；后退 → 松手掉下；在钩下地面走过、背对绳 → 不被抓。
- G2 抓着绳回转 / 变幅 / 伸缩 / 收放绳：人跟着走，回转时视角跟着转；收绳到顶时头不顶进吊臂头。
- G3 吊着货时爬吊索；货落地吊索松了不能抓；手里拉着的绳头不算。
- G4 吊机在 VS 船上时 G1–G3 照样。
- G5 专用服 `allow-flight=false`：在绳上停 10 秒以上不被踢；滑下来不摔伤；从 5 格以上松手正常摔伤。
- G6 机械动力结构上的梯子照旧能爬（回归）。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [ ] 编译通过（Grok 4.7；本会话无 Minecraft / Forge 依赖，未编译）
- [x] 相关测试全跑：`test_crane_rope_climb` 31/31；`test_crane_base_faces` 36、`test_crane_cable` 65、`test_crane_hook` 93、`test_crane_lift` 90、`test_crane_rig` 36、`test_crane_rig_assembly` 56、`test_crane_rig_drive` 26、`test_crane_rig_fixes` 41、`test_crane_rig_kinematics` 18、`test_crane_rig_layout` 22、`test_crane_rig_lift` 43、`test_crane_rig_probe` 19、`test_crane_rig_probes` 42、`test_tel_gunner` 25，全过
- [x] 回归测试在旧代码上失败：`dc4fe4190` 上跑 `test_crane_rope_climb.py` → `FileNotFoundError: …/crane/CraneRopeClimbMath.java`（功能不存在）
- [x] 无吞异常（反射失败 warn 一次带栈，照 BoardingLadder）；新增静态状态：服务端集合 / 缓存 / 上一 tick 高度 `ServerStoppedEvent` 清，客户端集合与抓绳状态登出、客户端关卡卸载清，全是弱引用表
- [x] 协议 / 存档键 / 注册 ID：未改（源码检查钉住无 `put*("…")`、无通道；`mixins.radaraddon.json` 与基线逐项相同）
- [x] 与整合线冲突文件：`git merge-tree --write-tree origin/integrate-20261014 HEAD`、`origin/integrate/all-prs-20261025` 均无冲突
- [x] 没有违反 TK-013 / TK-005 的不变量（TK-013 新增第 11 条"爬绳"、无效试法 3 条）

## 6 结果
- 提交：卡改 193b90060，代码 + 测试 + TK-013 0080086eb（`feat/crane-rig`）。
- 代码（Claude Opus 5.5）：新顶层类 `crane/CraneRopeClimbMath`（纯数学）、`crane/CraneRopeSeg`、`crane/CraneRopeGrip`、`crane/CraneRopeClimb`（common：登记、绳段、`climbing`、`posed`、服务端摔落 / 飞行计数）、`client/CraneRopeClimbClient`（抓绳、跟随、拉回、松手）；`ContraptionClimb.climbing` 加 1 行（排除之后、缓存之前）；`CraneBaseBlockEntity.tick` 加 `track(this)`（守卫后）、`posed(this)`（摆位后）各 1 行。`sendData();` 仍 4 处。
- 审查 1–4 与建议 5–11 全部落实（第 3 段已改）。第 4 段验收第 6 条的 `taut` 数值按审查 4 用 0.3 写（`taut(9.75, 10)` 可爬、`taut(9.65, 10)` 不可爬），第 4 段原文未动。
- 离线：`tools/ai/test_crane_rope_climb.py` 31 条：第 1–7 条在真 `CraneRopeClimbMath` 上（含审查 8：t0 = 0.4、偏移 (0.3, 0.1)，闭环断言方位恒定）；第 8 条 8 个变异（钢索改比例、dYaw 反号、偏移不转、后退阈值回 0.45、SLACK 回 0.15、ropeY 用最近点、空中抓不看膝、无 TOP_GAP）全被抓到；第 9 条源码检查。
- 编译通过：待 Grok 4.7；运行已验：无；运行待验：第 4 段 G1–G6 全部。

## 7 风险与未知
- **船自己在动时**：跟随算的是绳点的世界位移，含吊机所在船的平移 / 转动；刚从甲板抓绳的前一会儿 VS 自己的"站船拖人"可能还在拖，会叠加一点（实机 G4 看）。不碰 VS 的拖人逻辑。
- **视角一 tick 一跳**：本地玩家视角不插值，回转最快 30°/s 时每 tick 1.5°，看着是小步跳；嫌跳再另做逐帧插值。
- **跟随撞机械动力结构**：`move` 只和世界方块碰撞，不和吊机自己的部件碰撞（那是机械动力自己的碰撞在实体 tick 里推人）。回转把人往吊机别的部件里带时，以机械动力的推开为准。
- **服务端 `onClimbable`**：服务端按"离绳 ≤ 0.75"答真，只影响摔落 / 飞行计数，与结构梯子同一做法；离绳近但没抓的人在服务端也不累计摔落（只在离绳 0.75 以内，可接受）。
- **腿序号**：抓绳按 (回转座, 行, 腿号) 认绳，腿被摘掉后序号可能错位，用 `LET_GO` 距离兜底松手。

## 8 审查结论
（Fable 5.1 填）

**结论：修后可开工**（审的是卡，不是代码；基线 `dc4fe4190` 是 `6212c6145` 的父提交，核对无误；`sendData();` 现为 4 处；`test_tel_gunner.py` 第 1 段只按文本钉 `ContraptionClimb` 的 toLocalVector / CLIMBABLE / isPassenger / flying，第 3 段加一行不会碰到）。第 2 段的已证事实逐条对过源码，都成立：`ContraptionClimb.climbing` :30 排除、:36–43 缓存；`MixinLocalPlayerContraptionLadder` :22 条件；钢索几何 `CraneRigRenderer` :178–181；吊钩眼 :105–107 与 `CraneRigLift.publishHook` :123 同点；挂点世界化 `CraneRigLift` :282–283 走 `VsPhysics.pointToWorld(…, false)`；HOIST 只随回转 `CraneRigKinematics` :113–118（`q = q0`，回转座永远朝上）；回转座 tick 守卫 :569–572、摆位 :590–599；`BoardingLadderEntity.ground` :239–248；`CranePartEntity.renderPoint` :140–145 双端可用。设计不加 Mixin / 包 / NBT / 注册项，不碰禁区，VS 只走 `VsPhysics`（:186、:215），顶层类，守卫后才 `track`，与 TK-013 第 3 / 10 条和 TK-005"回退点"规则不冲突。下面 4 条必须改的都是设计层面的，改第 3 段文字即可，验收第 4 段不动。

### 必须改
1. **跟随慢一 tick，30°/s 时人看着离绳 0.6 格（高）。** 依据：客户端先 tick 实体再 tick 方块实体（TK-013 架构、卡 §2 第 8 条）；部件位姿在 `CraneBaseBlockEntity.tick` :590–599 写，渲染用的是部件的 `rot/prevRot`（`CranePartEntity` :131–145，`prevRot` 在 :164 实体 tick 开头记）。第 3 段把 follow 放在玩家 `PlayerTickEvent` START：第 N tick 玩家读到的是第 N−1 次回转座 tick 的端点，位移 = P(N−1) − P(N−2)，而同一帧绳子画的是 lerp(P(N−1), P(N))，人永远落后一 tick；§2 第 10 条自己算过绳上一点每 tick 走到 0.63 格，`hold` 只拉向旧端点，拉不掉这个差。改法：客户端的 follow（含记端点 / 朝向、转 yRot）放到 `CraneBaseBlockEntity.tick` 客户端分支摆位循环（:599）之后，再加一行 `CraneRopeClimb.posed(this)` 之类（和 `track(this)` 一样各一行），用本 tick 刚 setPose 的端点做差；START 只保留"不合格 → 松手"和抓绳判定，END 的 `hold` / 松手不动（它看的端点与上次 follow 用的同一份，自洽）。位置包在 `LocalPlayer.tick` 末尾已发，follow 晚一 tick 到服务端与机械动力结构推人同一情况。
2. **直着后退永远松不了手（阻断 G1"后退 = 松手"）。** 依据：原版 `handleOnClimbable` 把 x/z 速度各夹到 ±0.15/tick（§2 第 2 条）；第 3 段 END 先判"离绳 > GRAB(0.45) 才松手"，否则 `hold` 缩回 HOLD(0.3)。每 tick 从 ≤0.3 出发最多走 0.15，到 0.45，`> 0.45` 永远不成立（斜着退 0.15×√2 才过线），人在 0.3 / 0.45 间来回抖。改法：松手阈值与 HOLD 挂钩，例如 `zza < 0` 且本 tick 偏移 > HOLD + 0.05 就松手，并且按后退键的那 tick 不做 `hold`；或改成"后退键连续 ≥3 tick 即松手"。离线第 6 条的 `hold` 不受影响；变异清单加一条"阈值改回 0.45 → 第 7 段新加的后退用例失败"由执行者在测试里自补。
3. **"绳点在胸口以上"用线段最近点，绳一斜就抓不到（高，直接打 G3 / G4）。** 依据：`closest` 返回人轴与绳的最近点对，只有严格平行才取人轴中点；HOIST 行的绳在回转座坐标系里铅垂（`CraneRigKinematics` :117 直接减 y），吊机在横摇的 VS 船上时世界里就是斜的（`VsPhysics.pointToWorld` :186 整体转），吊索永远是斜的。绳稍向人头顶倾，最近点在人轴顶（1.7，能抓）；稍向脚倾，最近点在人轴底（0.1 < 0.9，地上按前进不抓），五五开。改法：`grab` 的 `ropeY` 改为"绳上离胸口点（脚 + CHEST）最近的点"的 y，规则 `ropeY ≥ feetY + CHEST − 0.25`；甲板挂点附近那条（绳的低端在脚下）仍判不抓，验收第 5 条原样能测。
4. **`SLACK = 0.15` 与起吊判定的 `CraneLiftOps.SLACK = 0.3` 不一致（中）。** 依据：`CraneRigLift.loadResting` :281–288 以"每根弦 < 长 − 0.3"判货落地，即弦 ≥ 长 − 0.3 的腿就在吊着货；卡用 0.15，弦在 [长−0.3, 长−0.15) 的吊索明明吊着货却不能爬，与目标第 2 条"吊着货时同样能爬"对不上，画面上这段 Verlet 绳也近乎直线。改法：`taut` 直接用 `CraneLiftOps.SLACK`（纯数学类里写同值常量并在源码检查里钉住两者相等），验收第 6 条的数值由执行者按 0.3 写。

### 建议改
5. `segments` 每侧每 tick 缓存一次结果：服务端 END 事件对每个玩家都算，`onClimbable` 每 tick 又被调多次，每根吊索一次 `pointToWorld` 是 4 次 `worldPosToShipyard` + 求逆（`VsPhysics` :189–197）。
6. 服务端清摔落只在"像在爬"时做：本 tick 服务端位置较上 tick 下落 ≤ 0.2 格才 `resetFallDistance`。不然从吊臂头掉下、沿钢索 0.75 内坠落的人零伤；客户端那侧空中 0.45 内会自动抓住，服务端这样收紧后两边仍一致。
7. 空中自动抓也要求绳过膝（第 3 条的 `ropeY ≥ feetY + 0.5`）：被吊船甲板上挨着挂点跳一下就被吊索粘住，是误抓。
8. 执行者写离线测试时：第 2 条钢索用例取 t0 = 0.4 左右、偏移非零（如 (0.3, 0.1)），否则"改成保持比例"在 t0 = 0 时不会失败；第 7 条闭环除 `≤ HOLD` 外再断言"人到绳方向与吊钩 +X 夹角恒定"，不然"dYaw 反号 / 偏移不转"被 `hold` 每 tick 拉回 0.3 以内，第 7 条抓不到，只剩第 2 / 4 条兜底。
9. 不合格条件加 `isInWater()` / `isSwimming()`：原版 `travel` 水中分支不走梯子物理，抓住了只会被 follow 拖着走。
10. 收绳到顶 `follow` 每 tick 把人压回 `长 − TOP_GAP`，而 `travel` 又给 +0.2 上爬，人会 0.2 格上下抖；END 里检测到被压过顶就把 `deltaMovement.y` 夹到 ≤ 0。抓钢索时脚低于吊钩顶（胸口齐绳底）人体与吊钩方块重叠，靠机械动力推开会抖，抓绳时要求脚 ≥ 绳底 − 0.2。
11. 客户端弱引用集合在 `LoggingOut` / 关卡卸载时也清一下（与 `CraneRigRenderer.LOGGED` :59–68 同做法）。

### 未核实
- 原版 / Forge 1.20.1 行为按记忆判断，未开反编译源码：`LivingEntity.travel` 外层 `isControlledByLocalInstance()`；`handleOnClimbable` 的 ±0.15 / −0.15 / 潜行归零；`ServerGamePacketListenerImpl.tick` 里 `doTick()` → `absMoveTo(firstGood…)` → 再 `++aboveGroundTickCount`，因此服务端 `PlayerTickEvent` END 清零有效（`BoardingLadder.carry` 在实体 tick 清，同一相对顺序，实机已验）；`noBlocksAround` 只看脚下 0.55 内方块；`PlayerTickEvent` START / END 分别在 `Player.tick` 首尾、`LocalPlayer.sendPosition` 在 END 之后。
- 机械动力碰撞器站在部件上会 `setOnGround(true)`（"踩到吊钩就松手"靠它）。
- VS 站船拖人在离开甲板后还拖几 tick（卡 §7 第 1 条），叠加量实机看。
- 本次只审卡，未做 REVIEW.md 第 5 步试合并；代码交付时按第 1–5 步再审。
