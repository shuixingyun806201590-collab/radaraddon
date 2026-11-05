# RIG-9 扁平吊机的绳子能爬：起升钢索 + 吊索，人跟着吊机动、跟着转

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡，审完才写代码）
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
  - 常量：`GRAB = 0.45`（人轴到绳 ≤ 这个能抓）、`HOLD = 0.3`（抓着时人轴离绳最多这么远）、`LET_GO = 1.0`（离开这么远就算脱手，防表错位）、`SERVER_NEAR = 0.75`、`SLACK = 0.15`、`TOP_GAP = 1.9`（钢索顶下留出人高，头不顶进滑轮）、`FACE_COS = 0.5`（地上抓绳要面朝绳 ±60°）、`CHEST = 0.9`、`AXIS_LO = 0.1`、`AXIS_HI = 1.7`、`COOLDOWN = 10`。
  - `closest(a, b, p, q)`：线段 ab（绳，a 顶 b 底）与线段 pq（人轴，脚 +0.1 到 +1.7）最近点，返回 {t（绳上从 b 量的比例 0..1）, u（人轴上）, 距离}；平行时取人轴中点投影（Ericson 5.1.9）。
  - `follow(a0, b0, a1, b1, hoist, pos, dYaw)`：旧绳上人脚投影点 Q0（从底量 t0），新点 Q1：钢索（`hoist`）保持**离底（吊钩）的距离** s = t0·|a0−b0|，夹到 [0, max(0, |a1−b1| − TOP_GAP)]；吊索保持比例 t0。人相对 Q0 的水平偏移按 dYaw 绕竖轴转（y 不变），返回位移 Q1 + 转后偏移 − pos。
  - `yawOf(x, z)` = `atan2(−x, z)` 度（MC 朝向）；`wrap`；`rotYaw(x, z, deg)`：使 `yawOf` 加 deg 的转动（x' = x cos − z sin，z' = x sin + z cos）。
  - `taut(chord, length)` = chord ≥ length − SLACK。
  - `grab(dist, onGround, forward, jump, faceCos, ropeY, feetY)`：dist ≤ GRAB 且（不在地上 或 按跳 或（按前进 且 faceCos ≥ FACE_COS 且 ropeY ≥ feetY + CHEST））。
  - `hold(ox, oz)`：水平偏移长于 HOLD 时缩到 HOLD，返回要补的位移。
- `crane/CraneRopeSeg`：一根可爬的绳（数据类）：回转座位置 `long base`、行 `row`、`leg`（−1 = 起升钢索）、世界端点 `top` / `bottom`、吊钩回转朝向 `heading`（MC 度）。
- `crane/CraneRopeGrip`：客户端本地玩家抓绳状态（普通字段，不含客户端类引用，所以能放 common）：玩家 id、`CraneRopeSeg` 的键（base/row/leg）、上一 tick 的 top/bottom/heading、冷却。只在客户端线程读写。
- `crane/CraneRopeClimb`（common，`@Mod.EventBusSubscriber` FORGE 总线）：
  - **登记**：`track(CraneBaseBlockEntity)`，每侧一个弱引用集合（`Collections.newSetFromMap(new WeakHashMap<>())`），回转座 tick 里调；取用时滤掉 `isRemoved()`、`!assembled()`、关卡不同的。`ServerStoppedEvent` 清服务端集合。
  - **`segments(Level, List<CraneRopeSeg> out)`**：对该侧登记的每台吊机、每个 HOIST 行（父行有效、两个部件都 `boundPart` 到）：起升钢索按第 2 段几何（高差 ≥ 0.02 才算）；吊索 = 吊钩眼到每根 leg 的挂点（挂点所在船找不到就跳过；`taut` 才算）；腿表服务端 `base.ropes(row)`、客户端解析 `ropeSync()` 里该吊钩的 `Legs`。吊机所在船 `VsPhysics.shipAt(level, base.getBlockPos())` 不为空时端点用 `pointToWorld(crane, p, false)`、朝向用 `directionToWorld`。只走 `VsPhysics`。
  - **`climbing(Player)`**（给 `ContraptionClimb` 调）：客户端 = `CraneRopeGrip` 抓着且是这个玩家；服务端 = 人轴离任一绳 ≤ `SERVER_NEAR`（每侧每 tick 缓存一个答案，同 `ContraptionClimb`）。
  - **服务端 `PlayerTickEvent` END**：合格玩家（非旁观 / 飞行 / 坐着 / 睡觉 / 鞘翅 / 死亡）离绳 ≤ `SERVER_NEAR` 时 `resetFallDistance()` 并把 `aboveGroundTickCount` 清零（照抄 BoardingLadder 的反射：`f_9737_`、找不到 warn 一次后不再试，不吞成静默）。
- `client/CraneRopeClimbClient`（`Dist.CLIENT`，FORGE 总线），只处理 `event.player == Minecraft.getInstance().player`：
  - **`PlayerTickEvent` START**（在原版 `travel` 之前）：不合格 → 松手。算 `segments`。抓着：按键找回那根绳，找不到或人轴离它 > `LET_GO` → 松手；否则用上一 tick 记下的端点 / 朝向 `follow` 出位移，`move(MoverType.SHULKER, d)`（和世界方块碰撞），`dYaw` 加到 `yRot`、`yHeadRot`、`yBodyRot`；记下本 tick 端点 / 朝向。没抓、冷却为 0：取最近的、满足 `grab` 的那根抓住（只记端点，本 tick 不移动）。
  - **`PlayerTickEvent` END**（`travel` 之后）：抓着时：后退（`zza < 0`）→ 离绳 > `GRAB` 就松手并进冷却；否则 `hold` 把人拉回 `HOLD` 以内（`move(MoverType.SHULKER, …)`）；站到东西上（`onGround`）且没按前进 / 跳 → 松手（踩到吊钩、甲板、地面）。
  - `ClientPlayerNetworkEvent.LoggingOut` 和换关卡时清 `CraneRopeGrip`。
### 改的地方（各一行，只加不删）
- `ContraptionClimb.climbing`：在第 30 行的排除之后、缓存之前加 `if (CraneRopeClimb.climbing(p)) return true;`（不进结构梯子的缓存，抓住的当 tick 就生效）。现有两个 Mixin 不改，客户端"按前进补 horizontalCollision"对绳子自动生效。
- `CraneBaseBlockEntity.tick`：在 :569–572 的守卫之后加 `CraneRopeClimb.track(this);`。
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
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7）
- [ ] 相关测试全跑，各自通过数
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服 / 退出时清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件
- [ ] 没有违反 TK-013 / TK-005 的不变量

## 6 结果
（执行者填）

## 7 风险与未知
- **船自己在动时**：跟随算的是绳点的世界位移，含吊机所在船的平移 / 转动；刚从甲板抓绳的前一会儿 VS 自己的"站船拖人"可能还在拖，会叠加一点（实机 G4 看）。不碰 VS 的拖人逻辑。
- **视角一 tick 一跳**：本地玩家视角不插值，回转最快 30°/s 时每 tick 1.5°，看着是小步跳；嫌跳再另做逐帧插值。
- **跟随撞机械动力结构**：`move` 只和世界方块碰撞，不和吊机自己的部件碰撞（那是机械动力自己的碰撞在实体 tick 里推人）。回转把人往吊机别的部件里带时，以机械动力的推开为准。
- **服务端 `onClimbable`**：服务端按"离绳 ≤ 0.75"答真，只影响摔落 / 飞行计数，与结构梯子同一做法；离绳近但没抓的人在服务端也不累计摔落（只在离绳 0.75 以内，可接受）。
- **腿序号**：抓绳按 (回转座, 行, 腿号) 认绳，腿被摘掉后序号可能错位，用 `LET_GO` 距离兜底松手。

## 8 审查结论
（Fable 5.1 填）
