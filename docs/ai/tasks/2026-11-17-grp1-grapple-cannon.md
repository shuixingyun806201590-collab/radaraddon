# GRP-1 钩锁炮：CBC 炮座上的窄管炮发射钩弹，钩住 VS 船或地形后绞盘收绳，按真实物理对拉

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡）
- 来源：用户 11-17 在本会话直接拍板（下面"用户原话 / 决定"），整合会话（`session_01SwoeVDMmcxhb1tnsJRg9fP`）转来需求。
- 执行：Claude Opus 5.5（本会话 CR-1，`session_01AcTM7PBK7ujiyuffYrC6zX`）；允许替代：无
- 准入：
  - 能推送 GitHub；
  - 能按 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md) 在容器里用真 Forge 47.2.0、VS 2.3.0-beta.10、Create 0.5.1、CBC 5.8.2 编译并跑真游戏。
- 审查：Fable（卡 + 代码）；不是执行会话
- 基线：`origin/integrate-20261014`@e3d5b6e46 ｜ 分支名：`feat/grapple-cannon`
- 部署：本卡不部署；合并整合线后由整合会话打包
- 相关技术卡：
  - [TK-020](../../../工作经验/tech/TK-020-vs-ship-tether.md)：VS 船之间的绳，本卡新建，不变量全部适用；
  - [TK-016](../../../工作经验/tech/TK-016-vs-contraption-transition.md) 不变量 15–17；
  - [TK-015](../../../工作经验/tech/TK-015-ship-anchored-effects.md)：船锚点、远射不同步加载；
  - [TK-013 CBC](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-013 吊机](../../../工作经验/tech/TK-013-crane-flat-rig.md) 不变量 7；
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)。
- 不许碰：
  - 钉了哈希的 5 个物理侧类（`CraneLoadRegistry` / `CraneLoadLink` / `CraneLoadStep` / `VsCraneLoadInducer` / `VsDeckInducer`）；
  - `CraneRopeMath` 的常数与 `DeckRegistry` 的语义；
  - CBC、CBCMS、TAOV 里的 mixin 不硬引用 radaraddon 的类；
  - 已有的 Registry ID、存档键；主通道；
  - 不给 CBC 弹丸 pin、discard 来"修坐标"，不给它们加 `WorldEntityHandler`；
  - 不改玩家船尺寸上限。

## 1 目标与玩家可见结果
用户原话（整合会话转述）："做一个东西，钩锁炮。这个东西类似于捕鲸枪，差不多就是能发射出去后能钩中目标 VS 实体，然后会开始慢慢回收绳子，直到把目标或者自己拉到靠近位置。这个有点困难，而且要做好优化。"

用户 11-17 的决定：
1. 新的多方块炮：外形参考 CBCMS 的窄炮模型（只参考形状，模型和贴图自己画，不搬他们的资源），装在 CBC 炮座上，发射特制钩弹。瞄准和开火几乎和 CBC 火炮一样，红石发射。
2. 射程 500 m。先做能钩 VS 船和地形方块，生物和玩家后续再做。
3. 按真实物理拉动，轻的那边动得多。每秒收 2 格，收到两端相距 6 格时停住并保持。最大拉力固定一个值，炮上可以调档。
4. 断开条件：绳超过 550 格、目标船被删除或卸载、钩住的那格方块被打掉。用户没选"拉力超限断绳"，所以不做。
5. 一门炮一根绳，一条船可以装多门；全服同时最多约 64 根。
6. 命中后自动收绳。被钩的一方用剪刀右键钩头约 3 秒能取下；己方随时可以松开。
7. 用户 11-17 追加确认："钩弹像 CBC 弹药一样装进炮闩""AI 船第一版不会用钩锁炮"。
   - 钩弹发射即消耗，取下、断开、落空时钩头丢失；
   - 性能目标（未答，按推荐）为每根绳主线程每 tick ≤ 0.02 ms。

进游戏看到的：
1. 把窄管炮身和绞盘炮闩拼在 CBC 炮座上，装入钩弹，像 CBC 炮一样瞄准，红石开火。
2. 钩头拖着绳飞出去，射程 500 m。
3. 钩中船或地形就扎住不动，绳立刻开始收；两船中轻的那条被拉过来，钩在地上就把自己拉过去。
4. 收到 6 格停住保持。绳绷紧时是直的，松的时候往下垂。
5. 断开的三种情况都会断；被钩的一方可以用剪刀取下钩头；己方蹲下右键炮座就能松开。

## 2 已证事实（文件:行号；CBC 部分读 5.8.2 官方 jar 的字节码，仓库实际编译用 `libs/createbigcannons-5.8.3edited.jar`，标"(5.8.2)"的执行时须用 `javap` 核对 5.8.3edited）
### 2.1 CBC 炮身、弹、开火（5.8.2）
- 组装（`MountedBigCannonContraption.assemble` / `collectCannonBlocks`）：
  - 炮座上那格必须是 `BigCannonBlock` 且 `isComplete`；
  - 沿朝向轴两头走，邻格只有满足两条才并入：`getCannonMaterialInLevel` 是同一个材质对象（按对象比较），双方方块实体都是 `IBigCannonBlockEntity` 且对应面 `isConnectedTo`；
  - 一头必须封闭、一头开口，长度不超过 `getMaxCannonLength()`；
  - 组装成功会记下 `initialOrientation`、`startPos`（炮闩前第一格）、`anchor`（炮座上那格，局部原点）、`cannonMaterial`。
- 自定义材质不用 mixin：
  - `BigCannonMaterial.register(ResourceLocation, BigCannonMaterialProperties)` 是公开方法；
  - 没有数据包条目时用代码里的默认值；
  - `fromName` 遇到未知名字会抛异常，客户端同步属性时也会调它，所以要**在两端、建方块之前**的静态初始化里注册。
  - 可调的属性：`minimumVelocityPerBarrel`、`weight`、`maxSafePropellantStress`、`failureMode`、`connectsInSurvival`、`isWeldable`、`weldDamage`、`weldStressPenalty`、`minimumSpread`、`spreadReductionPerBarrel`。
- 现成的基类：
  - 炮管 `BigCannonTubeBlock(props, material, Supplier<CannonCastShape>, visual[, collision])`；
  - 封闭端 `BigCannonEndBlock(props, material)`；
  - 炮闩 `ScrewBreechBlock` 和 `QuickfiringBreechBlock`。只有速射炮闩能在组装状态下装填（TK-013 :44）。
  - `BigCannonBlock.getCannonContraption()` 本身就返回 `MountedBigCannonContraption`，所以 `cannon_mount` 直接认。
- 仓库先例：
  - `cannon/naval/NavalCannonTubeBlock.java:23-99`、`NavalScrewBreechBlock.java:25-105`，光矛的 `LanceModuleBlock`；
  - 它们都复用 STEEL 材质，因此需要 `MixinCannonBehaviorNavalJoin` 防止和 CBC 原件混接；
  - 方块实体用 `RadarAddonMod.java:433-455`、`LanceRegistry.java:54` 里的 box 写法注册。
  - 本卡用自己的材质，CBC 自己就会拒绝混接，不需要那个 mixin。
- 开火（`fireShot`）：
  - 红石上升沿或 `POCE.tryFiringShot()` 触发；没有冷却；
  - 从 `startPos` 沿炮膛走：推进剂算装药，`ProjectileBlock.getProjectile` 生成弹丸，再 `chargesUsed += projectile.addedChargePower()`；
  - **出膛速度（格/tick）= 装药数**；
  - 生成点是最后一格炮膛的中心，方向 = `normalize(P − toGlobalVector(原点))`，由 `toGlobalVector(local, pt)` 算出；
  - 不叠加炮座或船的速度（TK-013 :84）；
  - 炮在 VS 船上时，这套坐标是**船坞坐标**。
- 随时求炮口：照 `cannon/lance/LanceServer.java:213-240` 的 `pose`。
  1. 从 `startPos` 沿朝向在 `getBlocks()` 里走到最后一格；
  2. `muzzleLocal = atCenterOf(L) + 轴 × 0.5`，再 `poce.toGlobalVector(muzzleLocal, pt)`；
  3. 在船上就用 `VsPhysics.pointToWorld`。
  4. 区块重载后，炮实体 tick 之前 `mount.getContraption()` 是 null（TK-013 :26,:111），所以要另存炮实体 UUID 和炮座坐标。
- 新弹种（5.8.2）：
  - 实体继承 `AbstractBigCannonProjectile`，方块继承 `InertProjectileBlock`，物品用 `ProjectileBlockItem`；
  - 属性在通用初始化里 `MunitionPropertiesHandler.registerProjectileHandler(type, INERT_BIG_CANNON_PROJECTILE)`（`RadarAddonMod.java:2442`）登记，加 `data/radaraddon/munition_properties/projectiles/<id>.json`（照抄 `naval_landing_pod.json`）；
  - 弹丸可以靠 `added_charge_power` 自带速度。
  - 模板：`NavalApShotProjectile`（最简单）、`NavalLandingPodProjectile`（落地后留着不走：`:286-303` 落地后跳过 `super.tick()`，`:647-713` 处理碰撞，`:726-778` 自己存盘）。
- 弹丸 tick（`AbstractCannonProjectile.tick`）：
  - 服务端所在区块没加载就整拍跳过；
  - 速度与重力：`v += −v̂·min(drag·|v|, |v|) + (0, g, 0)`；**飞行中没有射程或寿命上限**；
  - 落地后速度清零：脚下没东西就往下掉；`canLingerInGround` 不为 true 的话，**400 tick 后被丢弃**；
  - 每 tick 都会调 RitchiesProjectileLib 的强加载（仓库实测 RPL 同步加载会卡 1.1–1.4 s，`WeaponFlightChunkSupport.java:36-37`）；
  - 加进 `radaraddon:chunkload_weapons` 标签后，飞行期间走异步票（`WeaponFlightChunkSupport.java:426-520`），但对卡住的弹丸只认 `AbstractArrow`，会一直持票。
- 撞击：
  - 方块命中来自 `Level.clip`，VS 已经让它能打到船，船上命中返回船坞坐标的方块位置（`NavalLandingPodProjectile.java:690-710`）；
  - 覆写 `calculateBlockPenetration` 返回 `STOP,false` 就能停下；
  - 覆写时不调 `super` 会绕过仓库挂在它头部的 mixin（`MixinAbstractBigCannonProjectile`、本舰穿过 `MixinOwnCannonDestruction`），所以要自己调 `OwnShipCbcBridge.transparent`。
- 开火时挂钩子：`MixinMountedBigCannonFire` 对 `shoot` 的 `@Redirect` 会调 `NavalCbcBridge.onProjectileShot(sl, poce, cannon, proj, vel)`（`:99-144`），发生在 `addFreshEntity` 之前，是绑定"钩头 ↔ 炮"的地方。这是 radaraddon 自己的代码，不改 mixin。

### 2.2 VS 船间施力（见 TK-020 事实 1–9）
- 绳的弹簧必须在自有 inducer 里每个物理子步算；主线程的 `applyForce` 会保持 100 ms 且是替换语义。
- 成对的力走 `DeckRegistry.addReaction`；快照不新鲜时反作用力会被丢掉。
- 质量用 `inertiaMass` / `massOf`；质心用 `centerOfMassInShip`。
- 参照：起吊绳 `CraneRopeMath` 的张力式，以及双机抬吊 GAN-4 的稳定性数据。

### 2.3 画线、同步、区块
- 画线：
  - 船锚点用 `ShipAnchorCodec` 发，客户端每帧用渲染变换解析（TK-015 规则 1）；
  - 在 `renderLevel` 里读渲染姿态；
  - 炮的模型由 Create 结构实体画，炮口点客户端可以用 `poce.toGlobalVector(muzzleLocal, pt)` 自己算。
- 远处地形：
  - 只读已加载区块，`getChunkNow` 判空在前；
  - 需要时用 `AmmoChunkLeases` 异步租约，每件武器不超过 24 列，续租后释放（TK-015 规则 2）。
- 现有专用通道（不是主通道）的先例：`radaraddon:parachute` 协议 1（`ParachuteNetwork`）。

## 3 设计（定死）
分三期交付，同一分支，每期推送后交审：
- **A 期**：绳的物理（`TetherMath`、`TetherStep`、inducer、主线程管理器），加一个调试指令。在容器真 VS 里先把两船对拉跑稳。
- **B 期**：炮和钩弹（CBC 材质、方块、弹丸、开火绑定、取下、松开），加美术，美术先给用户看预览图。
- **C 期**：同步和画线。

### 3.1 绳的物理（A 期；包 `com.yourname.radaraddon.grapple`，物理侧放 `vs2`，都是顶层类）
- **`TetherMath`**（纯）：
  - 张力 `T = clamp(mEff·ω²·s + 2ζ·mEff·ω·ṡ, 0, Tmax)`，只在 s > 0 时；ζ = 1.0。
  - ω 取 2π·1.0 和 `0.3/dt` 中较小的一个。
  - 等效质量含转动：`1/m点 = 1/m + (r×n)·I⁻¹·(r×n)`；地面一端那一项取 0。
  - 横向摆动阻尼：0.1 倍临界，只在绷紧时。
  - 轻的那端加速度封顶 `A_MAX = 3 g`。任何封顶都把力、力矩、反作用力同比例缩放。
  - 绞盘：`nextLength(L, Lmin, rate, stalled)`。
  - 断开判定：`breaks(distance)`，distance > 550 断。
  - 张力档位：`TMAX_KN = {50, 100, 200, 400}`（kN），默认第 2 档（100 kN）。按船的质量量级（10 t 到 1000 t）定，执行时可按真 VS 实测调一次并写进 §6。
- **`TetherStep`**（纯，不碰 VS 类）：
  - 输入：本船刚体（位置、四元数、质心、速度、角速度、质量、逆惯量），以及另一端（船的快照，或固定的世界点）；
  - 输出：这一子步的 F、作用点、反作用力、张力和距离；
  - 离线用双刚体模拟器跑。
- **`vs2/TetherLink`**（不可变）：
  - 字段：绳 id、本船船坞锚点、另一端（船号 + 船坞点，或世界点）、绳长 L、`Lmin = 6`、收绳速度、`Tmax`、`nanoTime`。
  - **`vs2/TetherRegistry`**（`ConcurrentHashMap`，按船号再按绳 id）：链接 3 s 过期；回报行为不可变，含张力、距离、时间。
- **`vs2/VsTetherInducer`**：照 `VsCraneLoadInducer` 的写法 `getOrCreate`。每个子步：
  - 读本船刚体一次，逆惯量约每秒缓存一次；
  - 每条链接找另一端：
    - 对方船：快照新鲜才用；
    - 地面：用世界点；
    - 对方船快照过期且不是静止船：这一子步不施力；
  - 绳长外推不超过 0.1 s；
  - 用 `TetherStep` 算出 F，施力和力矩，`DeckRegistry.addReaction`，`link`，再写回报行；
  - `isStatic()` 时跳过；数值不有限就丢；外层 `catch Throwable` 只记前 5 次。
- **谁来算**：
  - 钩在船上：钩头所在的船算，炮那一端给反作用力（炮在船上）或当固定点（炮在地上）；
  - 钩在地形上、炮在船上：炮船算，另一端是固定世界点；
  - 两端都不在船上：不施力（只画线）；
  - 两端在同一条船上：拒绝挂上。
- **`GrappleTethers`**（主线程管理器，`@Mod.EventBusSubscriber`）：
  - 在服务端 `LevelTickEvent` END、先查 live 后，每根绳做这些：
    1. 按缓存的 UUID 和船号取炮实体和船（`loadedShipById`），不调 `shipAt`；
    2. 绞盘：张力 ≥ 0.95·Tmax 时暂停，否则每 tick 收 0.1 格（2 格/秒），直到 6 格；
    3. 发布 `TetherLink`；给另一端的船挂 `deckController`；`wake` 算的那条船；
    4. 断开检查：物理回报的距离 > 550；船在 `onShipDeleting`、`onShipPooled` 或找不到；钩住的方块被打掉；炮被拆、被移除或卸载；
       - 方块检查：每 20 tick 一次，并且只读已加载区块；另外订阅方块破坏和爆炸事件，按坐标表 O(1) 查到对应的绳。
  - 全服上限 64 根：到了上限，新发射的钩头不挂绳，直接丢弃，并给开火的人一行提示。
  - 停服时清空。
  - 绳不跨重启：钩头实体 `shouldBeSaved = false`，钩头或目标船所在区块卸载就算"卸载即断"（用户决定 4）。
- **调试指令**（A 期验收用，OP）：`/radar_grapple tether <船A> <船B>` 在两船质心各挂一端；`/radar_grapple clear`、`/radar_grapple list` 列出张力、距离和 ms。

### 3.2 炮与钩弹（B 期；包 `com.yourname.radaraddon.grapple`）
- **材质** `GrappleMaterial`：在两端的静态初始化里、建方块之前注册 `radaraddon:grapple`。
  - 属性：`connectsInSurvival = true`、`isWeldable = false`、`weight = 2`、`minimumVelocityPerBarrel = 0`（不会因为没装药卡膛）、`maxSafePropellantStress = 4`。不推荐装推进剂；装了也按 CBC 规则算。
- **方块**：
  - `grapple_barrel`：窄管，继承 `BigCannonTubeBlock`，`CannonCastShape.VERY_SMALL`，窄的视觉形；
  - `grapple_breech`：绞盘炮闩，继承 `QuickfiringBreechBlock`，组装后也能装弹。方块状态加 `power`（0–3）对应 `TMAX_KN`；没组装时蹲下空手右键循环档位并提示；组装后从结构方块表里读。
  - 两者的方块实体用 box 写法注册，物品用 `BigCannonBlockItem`。
- **钩弹**：
  - 方块 `grapple_hook` 继承 `InertProjectileBlock`；物品 `ProjectileBlockItem`；实体 `grapple_hook` 继承 `AbstractBigCannonProjectile`。
  - 属性 JSON：`added_charge_power = 20`（20 格/tick）、`gravity = −0.02`、`drag = 0.002`（线性）、`can_squib = false`、`entity_damage = 0`、`penetration = 0`。
  - 登记 INERT 处理器，加进 `chunkload_weapons` 标签，飞行中用异步票。
- **钩弹的行为**：
  - 飞行：交给 CBC 的 tick。离炮口超过 500 格就算落空，钩头丢弃，绳收回（只是画面效果）。
  - 撞击：覆写 `calculateBlockPenetration`：
    - 先调 `OwnShipCbcBridge.transparent`，打到本舰就穿过；
    - 否则锚定，记下命中方块、船号（`VsPhysics.shipAt(level, 命中方块)`，船上是船坞坐标）、命中点（局部），返回 `STOP,false`；
    - 打到实体返回 false（第一版只钩船和地形）。
  - 锚定后：`canLingerInGround = true`；`tick` 只做 `baseTick()`，位置按锚点重算；没有重力；离开 `chunkload_weapons` 的票；`shouldBeSaved = false`。
- **绑定**：在 `NavalCbcBridge.onProjectileShot` 里，弹丸是 `GrappleHookProjectile` 就调 `GrappleTethers.bind(proj, poce, cannon)`。
  - 记下：炮实体 UUID、炮座坐标、炮所在船号、炮口局部点、档位。
  - 一门炮一根绳：已有绳就先松开旧的。
  - `bind` 失败（上限、两端同船等）就丢弃钩头。
- **取下**（被钩的一方）：
  - 拿剪刀右键钩头实体，或右键钩住的那格方块；
  - 同一个人连续按住满 60 tick（中断超过 6 tick 就重新计），钩头取下、绳断；
  - 动作栏显示进度。不限阵营。
- **松开**（己方）：蹲下空手右键炮座方块，或拆炮；绳断，钩头丢失。
- **美术**：生成器 `tools/ai/gen_grapple_art.py`，做炮管、绞盘炮闩、钩弹（方块形和飞行形，四爪）、绳的贴图。
  - 外形参考 CBCMS 窄炮的比例，不复制资源；
  - **出预览图先给用户看**，用户点头再定稿。

### 3.3 同步与画线（C 期）
- **新专用通道** `radaraddon:grapple` 协议 1（`GrappleNetwork`，在 `RadarAddonMod` 里和其他通道一起注册），不进主通道。包 `GrappleTetherPacket`，顶层类：
  - 绳 id；
  - 炮端：炮实体 id 加炮口局部点，再加一个 `ShipAnchorCodec` 兜底点；
  - 钩端：`ShipAnchorCodec`；
  - 绳长、状态（飞行中 / 收绳 / 保持 / 断开）。
  - 发送时机：挂上、状态变化、断开时；收绳中每 10 tick 一次。发给追踪炮或钩头的玩家，加上 512 格内的玩家（射程 500 m）。
- **客户端**：`GrappleClient` 存表，`GrappleRopeRenderer` 在 `RenderLevelStageEvent`（AFTER_TRANSLUCENT_BLOCKS 或 AFTER_ENTITIES）用自有 buffer 画。
  - 炮口：有炮实体时用 `toGlobalVector(muzzleLocal, pt)`，在船上再套渲染变换；没有就用兜底点。
  - 钩头：有钩头实体时用它的位置，否则用锚点解析。
  - 下垂：松弛量 = 绳长 − 两端距离；下垂深度 = `StaticLineMath.sag` 式的 0.45·松弛，最多 20 格；绷紧时画直线。
  - 绳长在两次包之间做线性插值，不外推。
  - 视锥按包围盒剔除；超过 600 格不画。
- 飞行中的钩头：CBC 的弹丸渲染器加上我们的钩头模型；绳从炮口拉到钩头实体。

### 3.4 存档 / 网络 / 注册
- 新 Registry ID：
  - 方块：`grapple_barrel`、`grapple_breech`、`grapple_hook`；
  - 物品：同名三个；
  - 实体：`grapple_hook`；
  - CBC 材质 `radaraddon:grapple`。
- 新通道 `radaraddon:grapple` 协议 1；主通道不动。
- 存档：炮闩的 `power` 是方块状态；绳和钩头不存盘（卸载即断）；方块实体按 CBC 规则存，不加新键。
- 配方：B 期写，用铁、Create 部件和 CBC 部件的常规配比，交整合时可再调。

### 3.5 明确不做
- 钩生物和玩家（用户：后续）；
- AI 船使用；
- 按拉力断绳（用户没选）；
- 绳的物理碰撞（绳穿过方块不会挂住）；
- 收放的按键控制（用户只要自动收）；
- 跨重启保留绳；
- 改 CBC 的弹道、炸膛规则或其他弹种。

## 4 验收（不许删改；要改先在卡上申请）
新测试 `tools/ai/test_grapple.py`：纯类用 javac 测试工具跑真类，胶水代码用源码检查加变异。
- **A1 物理（纯，`TetherMath` / `TetherStep` 加离线双刚体模拟，含转动）**：
  - 质量比 1:10、1:1、10:1，锚点偏心：从 60 格收到 6 格并保持，误差 < 0.5 格；
  - 轻的那端位移和重的那端之比与质量反比，误差 10% 以内；
  - 不会推：两端距离 < 绳长时张力为 0；
  - 不振荡发散：保持阶段能量单调不增，或者峰峰值逐周期减小；
  - 不翻船：偏心锚点时角速度有上限；
  - 封顶时力和反作用力同比例；
  - 张力到上限时绞盘暂停；
  - 一端是地面（无穷重）也能工作；
  - 对方快照过期时这一步不施力；
  - 绳长外推不超过 0.1 s；
  - 断开判定 > 550；
  - 输入是 NaN 时不施力。
- **A2 源码**：
  - inducer 的写法（`getOrCreate`、`isStatic` 跳过、数值有限检查、`catch Throwable` 只记前 5 次、`physicsDt`）；
  - 不碰那 5 个钉住的类；
  - 主线程不调 `shipAt`、`pointToWorld(…, false)`、不缓存 applier 的 `applyForce`；
  - 三个船的事件（删除、池化、找不到）都撤链；
  - 上限 64；停服清空；先查 live；只读已加载区块。
- **A3 真 VS（容器，TK-017）**：
  - 场景：海面上两条船，重船约 10 倍于轻船，用调试指令挂绳，从 40 格以上收到 6 格并保持 30 秒；
  - 逐 tick 日志：距离、张力、两船位移比、角速度；
  - 截图；
  - 每根绳主线程的 ms 和物理步的 µs（`System.nanoTime` 包住，`/radar_grapple list` 打出均值和最大值），给出 64 根绳时的估算；
  - 另做三种情况：船在高速运动时挂上；把一条船删掉，绳立即断；距离超过 550 时断（调试指令把绳长设大以后拉远）。
- **B1 CBC（源码 + 容器真游戏）**：
  - 炮管、炮闩拼到 CBC 炮座上能组装，和 CBC 原件不混接；
  - 装入钩弹，红石开火，出膛速度约 20 格/tick；
  - 钩中船后锚住，跟着船动；钩中地形后锚住；
  - 400 tick 后不会被丢弃；锚住以后不再强加载区块；
  - 落空超过 500 格丢弃；
  - 打到本舰会穿过；
  - 一门炮再次开火时旧绳先松开；到上限时不挂绳；
  - 剪刀按住 3 秒能取下；蹲下右键炮座能松开；钩住的那格被打掉就断；目标船被删除就断。
- **B2 美术**：生成器可重跑；z-fight 检查干净；预览图给用户看过，并记下用户的反馈。
- **C1 同步与画线**：
  - 新通道协议 1，主通道不动，包是顶层类；
  - 客户端每帧用渲染变换解析，不外推；
  - 松弛时下垂，绷紧时是直线；
  - 600 格外不画；
  - 容器真游戏截图：两船之间的绳跟着船动。
- **G 通用**：
  - 回归测试在基线上失败；
  - 列出的变异全部抓到（至少覆盖张力式、等效质量去掉转动、单向约束、同比例缩放、绞盘暂停、过期放手、断开、上限、事件撤链、锚定期丢弃）；
  - 已有测试原样通过（吊机起吊、双机抬吊、TK-015 光矛，以及 CBC 相关的测试）；
  - 容器编译通过：CBC 5.8.2 / Create / VS 的真 jar 加替身；与 5.8.3edited 的差别写明。
- 游戏内检查项（交整合）：
  - 船对船、船对地、地对船三种都能挂；高速对拉不翻船、不穿模；
  - 64 根绳时的 TPS；
  - 多人服务器里的画面；
  - 和 TAOV、AI 船同场时的表现。

## 5 自检（交付前逐条勾）
- [ ] 每一期都推送了，写明提交号
- [ ] 编译（容器）：命令和末几行输出
- [ ] 相关测试全跑，各自通过数
- [ ] 回归测试在基线上失败
- [ ] 无吞异常（物理侧 `catch Throwable` 只记录，计入 TK-020 的写法）；静态表停服清空
- [ ] 协议 / 存档 / 注册：只新增 §3.4 列出的
- [ ] 与整合线冲突的文件
- [ ] 没有违反 TK-020、TK-016 15–17、TK-015 的不变量

## 6 结果（执行者填）

## 7 风险与未知
- 5.8.3edited 和 5.8.2 的差别：开火 `shoot` 的重定向目标、`addUntouchableEntity`、落地 400 tick 的常数。执行时先核对。
- VS 的 `Level.clip` 命中位置是不是世界坐标（落地舱按"是"处理，TK-013 写的是未证实）。
- 从运动中的船上开火，钩头会不会继承船速，在船坞空间还是世界空间飞。
- 张力档位的数值要按真 VS 里常见船的质量实测调一次。
- 反作用力可能晚一个子步（TK-020 事实 7），高频时会有小幅抖动。离线和真 VS 都要看保持阶段。
- 射程 500 m 时，对方船可能在客户端没有加载，画线要能退回到兜底点。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
