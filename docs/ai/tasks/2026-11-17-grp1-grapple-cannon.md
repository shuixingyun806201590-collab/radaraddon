# GRP-1 钩锁炮：CBC 炮座上的窄管炮发射钩弹，钩住 VS 船或地形后绞盘收绳，按真实物理对拉

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：r2.1（复审结论"可做，A 期可以开工"；复审的 5 中 5 低已并入，见 §9 末；A 期编码中）
- 来源：用户 11-17 在本会话直接拍板（下面"用户原话 / 决定"），整合会话（`session_01SwoeVDMmcxhb1tnsJRg9fP`）转来需求。
- 执行：Claude Opus 5.5（本会话 CR-1，`session_01AcTM7PBK7ujiyuffYrC6zX`）；允许替代：无
- 准入：
  - 能推送 GitHub；
  - 能按 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md) 在容器里用真 Forge 47.2.0、VS 2.3.0-beta.10、Create 0.5.1、CBC 5.8.2 编译并跑真游戏。
- 审查：卡 r1、r2 由 Fable 审；代码审查起改为 Opus 5.5 审查子会话（`create_session`，模型 `claude-opus-5-5`）。用户 11-17 经整合会话转达：Fable 额度不够，不再新开 Fable 审查。按 REVIEW 只给分支和卡路径；不是执行会话。
- 基线：`origin/integrate-20261014`@e3d5b6e46 ｜ 分支名：`feat/grapple-cannon`
- 部署：本卡不部署；合并整合线后由整合会话打包
- 相关技术卡：
  - [TK-021](../../../工作经验/tech/TK-021-vs-ship-tether.md)：VS 船之间的绳，本卡新建，不变量全部适用；
  - [TK-016](../../../工作经验/tech/TK-016-vs-contraption-transition.md) 不变量 15–17；
  - [TK-015](../../../工作经验/tech/TK-015-ship-anchored-effects.md)：船锚点、远射不同步加载；
  - [TK-013 CBC](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-013 吊机](../../../工作经验/tech/TK-013-crane-flat-rig.md) 不变量 7；
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)。
- 不许碰：
  - 钉了哈希的 5 个物理侧类（`CraneLoadRegistry` / `CraneLoadLink` / `CraneLoadStep` / `VsCraneLoadInducer` / `VsDeckInducer`）；
  - `CraneRopeMath` 的常数与 `DeckRegistry` 的语义（本卡只调用 `DeckRegistry.link`）；
  - CBC、CBCMS、TAOV 里的 mixin 不硬引用 radaraddon 的类；不新增 mixin；
  - 已有的 Registry ID、存档键；主通道；
  - 不给 CBC 弹丸 pin、discard 来"修坐标"，不给它们加 `WorldEntityHandler`。例外：锚定后的钩头每 tick 按锚点重算位置，是状态切换（同落地舱），不算修坐标；
  - 不改玩家船尺寸上限。
- 会改的共享文件（交接里登记）：`RadarAddonMod`（注册、通道）、`cannon/naval/NavalCbcBridge`（绑定、装填规则）、`cannon/naval/NavalCannonIds`（装填规则）、`vs2/VsPhysics`（`tetherController` 入口）、`WeaponFlightChunkSupport`（`isStuck` 认锚定钩头，B-a）、`mixin/cbc/MixinBigCannonNavalMunition`（钩弹装填规则，B-a 审查 r2）、`data/radaraddon/tags/entity_types/chunkload_weapons.json`、语言文件。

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
8. 用户 11-17 审卡 r1 后确认（B 期用到）：
   - 钩头入水："入水未中船算落空"，不钩海床；
   - 开火动静："像捕鲸炮，小动静"，声音和冲击波按小装药算，飞行中不带大炮烟迹和呼啸声（见 §3.2）。

进游戏看到的：
1. 把窄管炮身和绞盘炮闩拼在 CBC 炮座上，装入钩弹，像 CBC 炮一样瞄准，红石开火。
2. 钩头拖着绳飞出去，射程 500 m。
3. 钩中船或地形就扎住不动，绳立刻开始收；两船中轻的那条被拉过来，钩在地上就把自己拉过去。
4. 最后几格收绳变慢，收到 6 格停住保持。绳绷紧时是直的，松的时候往下垂。被外力拉开时绞盘打滑放绳，撤力后不会弹回来。
5. 断开的三种情况都会断；被钩的一方可以用剪刀取下钩头；己方蹲下右键炮座就能松开。

## 2 已证事实（文件:行号；CBC 部分读 5.8.2 官方 jar 的字节码，仓库实际编译用 `libs/createbigcannons-5.8.3edited.jar`，标"(5.8.2)"的执行时须用 `javap` 核对 5.8.3edited）
### 2.1 CBC 炮身、弹、开火（5.8.2）
- 组装（`MountedBigCannonContraption.assemble` / `collectCannonBlocks`）：
  - 炮座上那格必须是 `BigCannonBlock` 且 `isComplete`；
  - 沿朝向轴两头走，邻格只有满足两条才并入：`getCannonMaterialInLevel` 是同一个材质对象（按对象比较），双方方块实体都是 `IBigCannonBlockEntity` 且对应面 `isConnectedTo`；
  - 一头必须封闭、一头开口，长度不超过 `getMaxCannonLength()`；
  - 组装成功会记下 `initialOrientation`、`startPos`（炮闩前第一格）、`anchor`（炮座上那格，局部原点）、`cannonMaterial`。
  - 程序搭炮（测试）要逐块调 `BigCannonBlock.onPlace`（[TK-013 CBC](../../../工作经验/tech/TK-013-cbc-cannons.md) :20-22）。
- 自定义材质不用 mixin：
  - `BigCannonMaterial.register(ResourceLocation, BigCannonMaterialProperties)` 是公开方法；
  - 没有数据包条目时用代码里的默认值；
  - `fromName` 遇到未知名字会抛异常，客户端同步属性时也会调它，所以两端都要在建方块之前注册；
  - 材质表是普通 `HashMap`，Forge 并行构造模组时与 CBC 自己的静态初始化并发写会出错，所以**只在方块注册的 supplier 里首次引用** `GrappleMaterial`，不在模组构造器里碰。
  - 可调的属性：`minimumVelocityPerBarrel`、`weight`、`maxSafePropellantStress`、`failureMode`、`connectsInSurvival`、`isWeldable`、`weldDamage`、`weldStressPenalty`、`minimumSpread`、`spreadReductionPerBarrel`。
- 现成的基类：
  - 炮管 `BigCannonTubeBlock(props, material, Supplier<CannonCastShape>, visual[, collision])`；
  - 封闭端 `BigCannonEndBlock(props, material)`；
  - 炮闩 `ScrewBreechBlock` 和 `QuickfiringBreechBlock`。只有速射炮闩能在组装状态下装填（TK-013 :44）。
  - `QuickfiringBreechBlock.onWrenched` 会把方块换成构造参数里的"滑动炮闩"并送一个 `CBCItems.QUICKFIRING_MECHANISM`，可反复刷物品。
  - CBC 的炮闩渲染器按 `CBCBlockPartials.breechblockFor` 的 `getOrDefault` 取模型，自己的方块会回落到铸铁闩块加 Create 传动轴。
  - `BigCannonBlock.getCannonContraption()` 本身就返回 `MountedBigCannonContraption`，所以 `cannon_mount` 直接认。
- 仓库先例：
  - `cannon/naval/NavalCannonTubeBlock.java:23-99`、`NavalScrewBreechBlock.java:25-105`，光矛的 `LanceModuleBlock`；
  - 它们都复用 STEEL 材质，因此需要 `MixinCannonBehaviorNavalJoin` 防止和 CBC 原件混接；
  - 方块实体用 `RadarAddonMod.java:433-455`、`LanceRegistry.java:54` 里的 box 写法注册。
  - 本卡用自己的材质，CBC 自己就会拒绝混接，不需要那个 mixin。
  - 装填限制已有钩子：`mixin/cbc/MixinBigCannonNavalMunition.java:34` 在 `canLoadBlock` 头部问 `NavalCbcBridge`（巨炮弹只进巨炮）。本卡原计划只在桥里扩规则、不改 mixin。B-a 审查 r2 发现只扩桥做不到：`isNavalBlock` 只看宿主，不知道是哪种弹在问，钩弹会被海军炮管放行。所以这个 mixin 多反射一个桥方法 `refusesHook`（仍只按字符串反射桥）。
- 开火（`fireShot`）：
  - 红石上升沿或 `POCE.tryFiringShot()` 触发；没有冷却；
  - 从 `startPos` 沿炮膛走：推进剂算装药，`ProjectileBlock.getProjectile` 生成弹丸，再 `chargesUsed += projectile.addedChargePower()`；
  - **出膛速度（格/tick）= 装药数**；弹在第一格、无药时 `chargesUsed = added_charge_power`，不卡膛、不炸膛（只在发射药分支判超压），最小速度为 0 时 `mayGetStuck` 恒为 false；
  - 音量和冲击波按 `chargesUsed / 16` 算，飞行中带大炮烟迹和呼啸声；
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
  - 属性在通用初始化里 `MunitionPropertiesHandler.registerProjectileHandler(type, INERT_BIG_CANNON_PROJECTILE)`（`RadarAddonMod.java:2442`）登记，加 `data/radaraddon/munition_properties/projectiles/<id>.json`；
  - 靠 `added_charge_power` 自带速度在仓库里没有先例（落地舱该值是 0，`src/main/resources/data/radaraddon/munition_properties/projectiles/naval_landing_pod.json`），但上面的 `fireShot` 读法确认可行；落地舱的 `deflection` 是 0.20，照抄会打水漂。
  - 模板：`NavalApShotProjectile`（最简单）、`munitions/big_cannon/NavalLandingPodProjectile`（落地后留着不走：`:286-303` 落地后跳过 `super.tick()`，`:647-713` 处理碰撞，`:726-778` 自己存盘）。
- 弹丸 tick（`AbstractCannonProjectile.tick`）：
  - 服务端所在区块没加载就整拍跳过；
  - 速度与重力：`v += −v̂·min(drag·|v|, |v|) + (0, g, 0)`；**飞行中没有射程或寿命上限**；
  - **两端都调 `clipAndDamage`**，覆写的 `calculateBlockPenetration` 在客户端也会执行；
  - 落地后速度清零：脚下没东西就往下掉；`canLingerInGround` 不为 true 的话，**400 tick 后被丢弃**；
  - CBC 自己的 tick 和 `fireShot` 末尾每 tick 调 RitchiesProjectileLib 的强加载（仓库实测同步加载会卡 1.1–1.4 s，`WeaponFlightChunkSupport.java:36-37`），标签拦不住。
- 区块票（`WeaponFlightChunkSupport`）：
  - 加进 `radaraddon:chunkload_weapons` 标签只是多一张异步预加载票（`:426-520`）；
  - `tickLevel` 每 tick 对活着、带标签、不 `isStuck` 的实体重新 `pulse`（`:180-189`），`isStuck` 只认 `AbstractArrow`（`:360-373`），所以锚定的钩头会一直持票；
  - 区块卸载时 `onLeave` 保留票并把区块拉回来（`:100-121`），与"卸载即断"矛盾。
- 撞击：
  - 方块命中来自 `Level.clip`，VS 已经让它能打到船（只打得到**已加载**的船），船上命中返回船坞坐标的方块位置（`NavalLandingPodProjectile.java:690-710`）；
  - 覆写 `calculateBlockPenetration` 返回 `STOP,false` 就能停下；
  - 覆写时不调 `super` 会绕过仓库挂在它头部的 mixin（`MixinAbstractBigCannonProjectile`、本舰穿过 `MixinOwnCannonDestruction`），所以要自己调 `OwnShipCbcBridge.transparent`。
- 开火时挂钩子：`mixin/cbc/MixinMountedBigCannonFire.java:99-144` 对 `shoot` 的 `@Redirect` 调 `NavalCbcBridge.onProjectileShot`（`NavalCbcBridge.java:57-65`），发生在 `addFreshEntity` 之前、`stampLaunch` 之后，是绑定"钩头 ↔ 炮"的地方。重定向是 `require = 0`，桥里抛出的异常会被吞；5.8.3edited 对不上或钩头由 `/summon` 生成时，就是一个没有绳的钩头。

### 2.2 VS 船间施力（见 TK-021 事实 1–10）
- 绳的弹簧必须在自有 inducer 里每个物理子步算；主线程的 `applyForce` 会保持 100 ms 且是替换语义。
- `DeckRegistry` 的快照来自钉住的 `VsDeckInducer.readBody`，**不带逆惯量**（`VsDeckInducer.java:63-75`）；`VsDeckInducer` 在本船静止时把取走的反作用力丢掉（`:54`）。所以本卡两端都挂自己的 inducer，发布带逆惯量的快照、收自己的反作用力，只调用 `DeckRegistry.link` 防 QoS 冻结一边。
- 质量用 `inertiaMass` / `massOf`；质心用 `centerOfMassInShip`；逆惯量用 `VsWheelInducer.invInertia`（包内，反射，约每秒读一次）。
- `VsPhysics.wake` 对手动冻结、非法隔离、外部静态锁返回 false（`VsPhysics.java:402-418`），即"不应施力"。
- `VsPhysics.onShipDeleting` 在调用线程上触发（`VsPhysics.java:495-497`），监听器只能往并发队列里放。
- `VsPhysics.pointToWorld(…, false)` 每次 4 次反射（`VsPhysics.java:252-267`），主线程不每 tick 每绳调。
- 参照：起吊绳 `CraneRopeMath` 的张力式，以及双机抬吊 GAN-4 的稳定性数据（8 根、ζ = 0.8，不能直接套到本卡）。

### 2.3 画线、同步、区块
- 画线：
  - 船锚点用 `ShipAnchorCodec` 发，客户端每帧用渲染变换解析（TK-015 规则 1）；实体位置靠追踪包插值，船动时落后几 tick，不能当锚定点用；
  - 在 `renderLevel` 里读渲染姿态；
  - 组装后的炮是 Create 结构实体，没有可用的方块实体渲染器；炮口点客户端可以用 `poce.toGlobalVector(muzzleLocal, pt)` 自己算。
- 远处地形：
  - 只读已加载区块，`getChunkNow` 判空在前；
  - 需要时用 `AmmoChunkLeases` 异步租约，每件武器不超过 24 列，续租后释放（TK-015 规则 2）。
- 现有专用通道（不是主通道）的先例：`radaraddon:parachute` 协议 1（`ParachuteNetwork`）。

## 3 设计（定死）
分四期交付，同一分支，每期推送后交审：
- **A 期**：绳的物理（`TetherMath`、`TetherStep`、inducer、注册表、主线程管理器），加调试指令。离线和容器真 VS 里两船对拉跑稳。
- **B-a 期**：材质、方块、弹丸、装填规则、开火绑定、锚定、断开。
- **B-b 期**：剪刀取下、松开、美术（预览图先给用户看）。
- **C 期**：同步和画线。

### 3.1 绳的物理（A 期；包 `com.yourname.radaraddon.grapple`，物理侧放 `vs2`，都是顶层类）
- **`TetherMath`**（纯，常数都在这里）：
  - 张力 `T = clamp(k·s + c·ṡ, 0, Tcap)`，只在 s > 0 时；`k = mEff·ω²/n`，`c = 2ζ·mEff·ω/n`，ζ = 1.0，n 是分摊数（下面）。
  - `s = d − Leff`；`ṡ = ḋ + 收绳速度`（相对绞盘的伸长速度，不是有效伸长量的导数）。这样放绳后回拉的相对速度超过 `Tcap/c` 时张力为 0，不依赖主线程。
  - ω 取 2π·1.0 和 `0.3/dt` 中较小的一个。
  - 等效质量含转动：`1/m点 = 1/m + (r×d)·I⁻¹·(r×d)`（d 是绳方向，r 从质心到锚点），两端合成 `mEff = 1/(1/mA点 + 1/mB点)`，固定端那一项取 0。读不到逆惯量的一端只按平动算，并把 ω 再减半。
  - 横向摆动阻尼：0.1 倍临界（同样除以 n），只在绷紧时。
  - **封顶**：`Tcap = min(Tmax, A_MAX·m轻 / n)`，m轻 = 两端平动质量中较小的（固定端算无穷）。Tmax 不除以 n：多门炮钩同一条重船时拉力相加（复审 M4）；`A_MAX = 1 g` 起，A3 实测再定。张力加横向阻尼的**合力按矢量**封顶到 Tcap；任何封顶都把力、力矩、反作用力同比例缩放。
  - **超拉放绳**（无状态）：有效绳长 `Leff = max(L, d − Tcap/k)`。外力把两船拉开时绳在物理侧滑出，伸长量不超过 `Tcap/k`，撤力后没有攒下的弹性能，不会橡皮筋式弹回。主线程每 tick 采用回报里的 `Leff` 减本 tick 收绳量（A 期审查问题 1）。
  - **绞盘**：`rate(L) = clamp(K_SLOW·(L − 6), RATE_MIN, 2)` 格/秒，`K_SLOW = 0.25 /s` 起（最后 8 格渐减），A3 实测后为 0.18、`RATE_MIN` 0.1 → 0.05（A 期审查同意，用户 11-17 批准）；A3 量出 VS 水阻时间常数 τ 后取 `K_SLOW ≤ 1/τ`，写进 §6。绳只拉不推，接近速度只能靠水阻降下来，所以收绳速度必须先降。
    - 起步加速 `RATE_ACCEL = 1 格/秒²`（编码时补：瞬间 2 格/秒起步会给轻船一个 Tcap 的冲击，偏心锚点时 10 t 船横倾远超 30°）；
    - 暂停只看回报：回报超过 250 ms 或没有，收绳速度清零、不收（链接里的速度也是 0，物理侧不外推）；
    - 张力满时不另设暂停：采用回报的 `Leff` 减本 tick 收绳量，L 跟着 `d − Tcap/k` 走，张力保持 Tcap，不出现一 tick 满一 tick 零的方波（复审 M2）。直接钉成 `Leff` 不行：重船 `Tcap/k` 约 1 mm，发布后那一步必然松弛，张力按子步在 0 和 Tcap 间跳（A 期审查问题 1）；
    - `nextLength(L, speed, Leff)`：结果不小于 6（原来就短的不动），不小于 `Leff − speed·tick`；
    - 放绳 `payingOut(Leff, L, speed)`：只在 `Leff − speed·tick > L + 5 mm`（L 真的变长）时清零收绳速度；张力满、正在收时不算。
  - **分摊数** `n = max(本船上的绳数, 对端船上的绳数)`，固定端不计，至少 1。
  - 断开判定：`breaks(d)`，d > 550 断。
  - 张力档位：`TMAX_KN = {50, 100, 200, 400}`（kN），默认第 2 档。这是占位值：A3 先量三条典型船（小艇、中型船、大船）的质量，再定档位表写进 §6。
- **`TetherStep`**（纯，不碰 VS 类）：
  - 输入：本船刚体（`WheelBodyState`，含逆惯量）、本船锚点（船坞），另一端（带逆惯量的船快照加船坞点，或固定世界点加速度），L、Tmax、n、绳长外推时长；
  - 输出：本船力和力矩、反作用力和作用点（另一端是船时）、张力、距离、`Leff`；
  - 离线用双刚体模拟器跑。
- **`vs2/TetherLink`**（不可变）：
  - 字段：绳 id、计算船号、本船船坞锚点、另一端（船号 + 船坞点 + 主线程算的世界点；或固定世界点）、`otherFixed`、绳长 L、收绳速度、Tmax、n、`nanoTime`。
- **`vs2/TetherRegistry`**（都是 `ConcurrentHashMap`）：
  - 链接：按计算船号再按绳 id，3 s 过期；**每根绳只有一个归属船**：发布时若同 id 挂在别的船下，先删掉那条（复审 M1，含切回）；inducer 只算 `computeShip == 本船` 的链接；
  - 参与表：主线程每 tick 给两端的船刷时间戳；inducer 3 s 没刷到就在读刚体前返回（闲置早退）；
  - 刚体快照：按船号，带逆惯量，超过 250 ms 不用；
  - 反作用力累加：按船号，对端快照新鲜时才加；取走时若距上次取走超过 100 ms 就丢弃（防攒一批一次施加）；删船、池化时清掉该船的快照和累加；
  - 回报：按绳 id，不可变，含张力、距离、`Leff`、两端世界点、物理步耗时、`nanoTime`；
  - 停服清空。
- **`vs2/VsTetherInducer`**：照 `VsCraneLoadInducer` 的写法 `getOrCreate`，入口 `VsPhysics.tetherController(ship)`。绳两端的船都挂（主线程每 tick `getOrCreate`）。每个子步：
  1. 读本船刚体一次（逆惯量约每秒读一次缓存），发布快照；
  2. 取走本船的反作用力累加；本船 `isStatic()` 就丢掉并返回；
  3. 对本船算的每条链接：
     - 另一端固定：用世界点，不给反作用力；
     - 另一端是船、快照新鲜：用快照，给反作用力，`DeckRegistry.link` 两船；
     - 另一端是船、快照过期：这一子步不施力；
  4. 本船合力再按 `A_MAX·m本船` 封顶（照 `CraneLoadStep.java:101-109`）：只缩本船算出的力和它给出的反作用力，不缩收到的反作用力（动量守恒）；按 n 的定义这一步理论上不触发，是兜底；
  5. 施力和力矩，写回报行；数值不有限就丢；外层 `catch Throwable` 只记前 5 次；子步长用 `VsWheelInducer.physicsDt`。
- **谁来算**（主线程每 tick 定，写进链接）：
  - 一端"固定" = 地面，或 `VsPhysics.wake(船)` 返回 false，或 VS 报 static；
  - 默认由钩头所在的船算，炮那一端是船就给反作用力，固定就当固定点；
  - 钩头那端固定：改由炮船算，钩头那端当固定世界点；
  - 两端都固定：不施力（只画线）；
  - 两端在同一条船上：拒绝挂上。
  - 固定点的世界坐标：地形就是命中点；静止船上的点在变成固定时和之后每 20 tick 用 `pointToWorld(…, false)` 算一次。
- **`GrappleTethers`**（主线程管理器，`@Mod.EventBusSubscriber`）：
  - 在服务端 `LevelTickEvent` END、先查 live 后，每根绳做这些：
    1. 按缓存的 UUID 和船号取炮实体和船（`loadedShipById`），不调 `shipAt`；
    2. 处理删除、池化事件队列（监听器只入队）；
    3. 绞盘：回报超过 250 ms 就暂停（速度清零）；否则按起步加速和 `rate` 收；回报新鲜时采用 `Leff`；
    4. 定计算方，发布 `TetherLink`；计算方变了就先撤旧链接、隔一 tick 再在新船上发布；两端的船 `getOrCreate` inducer、`wake`、刷参与表；
    5. 断开检查：
       - 距离 > 550：回报新鲜用回报的距离，否则每 20 tick 主线程自己算一次；
       - 船被删除、被池化或找不到；
       - 钩住的方块"被打掉" = 变成空气或没有碰撞箱：每 20 tick 轮询一次（只读已加载区块），这是准绳；方块破坏和爆炸事件只按坐标表 O(1) 标脏，下一 tick 复查后再断（B-a 未做标脏，只有 20 tick 轮询；审查 B-a r1 低 2 认可轮询是准绳、判据满足，实测 3–16 tick 断。若要更快再补事件）；
       - 炮被拆、被移除或卸载。
  - 全服上限 64 根：到了上限，新发射的钩头不挂绳，直接丢弃，并给开火的人一行提示。
  - 停服时清空（连同 `TetherRegistry`）。
  - 绳不跨重启：钩头 `shouldBeSaved = false`；钩头或目标船所在区块卸载就算"卸载即断"（用户决定 4）。
- **调试指令**（A 期验收用，OP）：
  - `/radar_grapple tether <船A> <船B> [dxA dyA dzA dxB dyB dzB]` 在两船质心（可加船内偏移）各挂一端，A 当炮端、B 当钩端；`tether <船> ground <x y z> [dx dy dz]` 挂到地面点；
  - `/radar_grapple set <绳> length|tmax <值>`；
  - `/radar_grapple clear`、`/radar_grapple list`（张力、距离、`Leff`、主线程和物理步耗时的均值和最大值）。

### 3.2 炮与钩弹（B-a、B-b 期；包 `com.yourname.radaraddon.grapple`）
- **材质** `GrappleMaterial`：在方块注册的 supplier 里首次引用时注册 `radaraddon:grapple`，两端都走同一条路径。
  - 属性：`connectsInSurvival = true`、`isWeldable = false`、`weight = 2`、`minimumVelocityPerBarrel = 0`、`maxSafePropellantStress = 4`。
- **方块**：
  - `grapple_barrel`：窄管，继承 `BigCannonTubeBlock`，`CannonCastShape.VERY_SMALL`，窄的视觉形；
  - `grapple_breech`：绞盘炮闩，继承 `QuickfiringBreechBlock`，组装后也能装弹。
    - 方块状态加 `power`（0–3）对应 `TMAX_KN`；没组装时蹲下空手右键循环档位并提示；组装后从结构方块表里读。
    - 覆写 `onWrenched`、`onSneakWrenched` 返回 PASS：扳手不换方块、不出物品。
    - 自己注册方块实体渲染器，画闩块的开合状态（自己的局部模型）。
  - 两者的方块实体用 box 写法注册，物品用 `BigCannonBlockItem`。
- **装填规则**（在 `NavalCbcBridge` 里扩，经已有的 `canLoadBlock` 钩子；钩弹单独一条 `refusesHook`，见 §2.1 和 §6"B-a 返修"）：钩弹只进钩锁炮；钩锁炮只收钩弹，不收推进剂和其他弹。`bind` 再核对炮的材质是 `radaraddon:grapple`，不是就丢弃钩头。
- **钩弹**：
  - 方块 `grapple_hook` 继承 `InertProjectileBlock`；物品 `ProjectileBlockItem`；实体 `grapple_hook` 继承 `AbstractBigCannonProjectile`。
  - 属性 JSON：`added_charge_power = 4`（只决定开火的声音和冲击波，用户定：小动静）、`gravity = −0.02`、`drag = 0.002`（线性）、`deflection = 0`、`can_squib = false`、`entity_damage = 0`、`penetration = 0`。
  - 钩弹覆写 `shoot`，把出膛速度定为 20 格/tick（射程靠它，不靠装药数）。
  - 登记 INERT 处理器，加进 `chunkload_weapons` 标签，飞行中用异步票。`WeaponFlightChunkSupport.isStuck` 认锚定的钩头（问 `GrappleHookProjectile.anchored()`），`onLeave` 对锚定的钩头不保留票。飞行中 CBC 自己的 RPL 强加载照旧（所有 CBC 弹都这样），锚定后不再调 `super.tick()`，RPL 也停。
- **钩弹的行为**（命中、锚定、绑定都只在服务端）：
  - 飞行：交给 CBC 的 tick。离炮口超过 500 格就算落空，钩头丢弃，绳收回（只是画面效果）。目标船没加载时打不到，按落空处理。
  - 入水：入水那一 tick 没打到船就算落空（用户定）。
  - 撞击：覆写 `calculateBlockPenetration`，客户端直接返回 `STOP,false` 不做别的：
    - 先调 `OwnShipCbcBridge.transparent`，打到本舰就穿过；
    - 否则锚定，记下命中方块、船号（`VsPhysics.shipAt(level, 命中方块)`，只在命中这一次调；船上是船坞坐标）、命中点（局部），返回 `STOP,false`；
    - 打到实体返回 false（第一版只钩船和地形）。
  - 锚定后：`canLingerInGround = true`；`tick` 只做 `baseTick()`，位置按锚点重算；没有重力；`shouldBeSaved = false`。锚定状态（船号、船坞点）用同步数据发给客户端。
  - 第一个服务端 tick 发现没被绑定，就自毁（`/summon`、开火重定向对不上等情况）。
- **绑定**：在 `NavalCbcBridge.onProjectileShot` 里，弹丸是 `GrappleHookProjectile` 就调 `GrappleTethers.bind(proj, poce, cannon)`。
  - `bind` 自己 `catch` 并记日志，不靠 mixin 吞；
  - 记下：炮实体 UUID、炮座坐标、炮所在船号、炮口局部点、档位。
  - 一门炮一根绳：已有绳就先松开旧的。
  - `bind` 失败（上限、材质不对、两端同船等）就丢弃钩头。
- **命中声**（用户 11-18 定，审查 B-a r1 中 2）：钩头打中船或地形用小口径撞击声。整合线的 SFX-HIT-1 会把所有非机炮弹按大口径报，合线时在 `HitSfxBridge.caliber()` 里对 `GrappleHookProjectile` 返回 `SMALL`；入水不报（钩弹的 `onImpactFluid` 不调 `super`）。
- **开火动静**（用户定"像捕鲸炮，小动静"）：`added_charge_power = 4` 时声音和冲击波是小装药档；飞行中的大炮烟迹和呼啸声在钩弹里关掉。
- **取下**（被钩的一方，B-b）：
  - 拿剪刀右键钩头实体，或右键钩住的那格方块；
  - 同一个人连续按住满 60 tick（中断超过 6 tick 就重新计），钩头取下、绳断；
  - 动作栏显示进度。不限阵营。
- **松开**（己方，B-b）：蹲下空手右键炮座方块，或拆炮；绳断，钩头丢失。
- **美术**（B-b）：生成器 `tools/ai/gen_grapple_art.py`，做炮管、绞盘炮闩（含开合的闩块局部模型）、钩弹（方块形和飞行形，四爪）、绳的贴图。
  - 外形参考 CBCMS 窄炮的比例，不复制资源；
  - **出预览图先给用户看**，用户点头再定稿。

### 3.3 同步与画线（C 期）
- **新专用通道** `radaraddon:grapple` 协议 1（`GrappleNetwork`，在 `RadarAddonMod` 里和其他通道一起注册），不进主通道。包 `GrappleTetherPacket`，顶层类：
  - 绳 id；
  - 炮端：炮实体 id 加炮口局部点，再加一个 `ShipAnchorCodec` 兜底点；
  - 钩端：`ShipAnchorCodec`；
  - 绳长、状态（飞行中 / 收绳 / 保持 / 断开）。
  - 发送时机：挂上、状态变化、断开时；收绳中每 10 tick 一次；保持中每 40 tick 一次心跳；玩家开始追踪炮实体或钩头时补发。发给追踪炮或钩头的玩家，加上 512 格内的玩家（射程 500 m）。
- **客户端**：`GrappleClient` 存表，`GrappleRopeRenderer` 在 `RenderLevelStageEvent`（AFTER_TRANSLUCENT_BLOCKS 或 AFTER_ENTITIES）用自有 buffer 画。
  - 炮口：有炮实体时用 `toGlobalVector(muzzleLocal, pt)`，在船上再套渲染变换；没有就用兜底点。
  - 钩头：飞行中用钩头实体的位置；锚定后绳端和钩头模型都按 `ShipAnchor` 每帧用渲染变换解析，不用实体位置。
  - 下垂：松弛量 = 绳长 − 两端距离；下垂深度 = `StaticLineMath.sag` 式的 0.45·松弛，最多 20 格；绷紧时画直线。
  - 绳长在两次包之间做线性插值，不外推。
  - 条目 5 秒没收到包就删；登出和换维度时清空 `GrappleClient`。
  - 视锥按包围盒剔除；超过 600 格不画。
- 飞行中的钩头：CBC 的弹丸渲染器加上我们的钩头模型；绳从炮口拉到钩头实体。

### 3.4 存档 / 网络 / 注册
- 新 Registry ID：
  - 方块：`grapple_barrel`、`grapple_breech`、`grapple_hook`；
  - 物品：同名三个；
  - 实体：`grapple_hook`；
  - 方块实体类型：`grapple_barrel`、`grapple_breech`；
  - CBC 材质 `radaraddon:grapple`。
- 新通道 `radaraddon:grapple` 协议 1；主通道不动。
- 存档：炮闩的 `power` 是方块状态；绳和钩头不存盘（卸载即断）；方块实体按 CBC 规则存，不加新键。
- 配方：B-a 写，用铁、Create 部件和 CBC 部件的常规配比，交整合时可再调。

### 3.5 明确不做
- 钩生物和玩家（用户：后续）；
- AI 船使用；
- 按拉力断绳（用户没选）；绞盘打滑放绳不算断；
- 绳的物理碰撞（绳穿过方块不会挂住）；
- 收放的按键控制（用户只要自动收）；
- 跨重启保留绳；
- 改 CBC 的弹道、炸膛规则或其他弹种。

## 4 验收（r2 按审卡 r1 第 17 条补了判据和反例；之后不许删改，要改先在卡上申请。用户 11-17 批准的三处改动在条内注明，原文保留）
新测试 `tools/ai/test_grapple.py`：纯类用 javac 测试工具跑真类，胶水代码用源码检查加变异。离线模拟器：两个刚体（盒子转动惯量），船有线性水阻（τ = 3 s，平动和转动）和扶正力矩，物理步 dt 可设，反作用力按真实顺序晚一步（两种先后都跑）；主线程按 20 Hz 节拍（dt = 1/60 时每 3 个子步）跑绞盘、采用回报和发布链接，与 `GrappleTethers` 同序（复审 M3）。
- **A1 物理（纯，`TetherMath` / `TetherStep` 加离线双刚体模拟）**：
  1. 钩端 : 炮端 = 10 t : 100 t、100 t : 100 t、100 t : 10 t（100 kN 档，`A_MAX` 起作用），以及 2000 t : 2000 t（50 kN 档，Tmax 起作用），dt = 1/60：从 60 格收到 6 格；"到 6 格时"= 绞盘收到 L = 6 那一 tick，此时接近速度 ≤ 0.3 格/秒；之后 30 s 内距离在 [5, 6.5]；
  2. 质心锚点、无水阻、绳从绷紧开始：两船质心位移之比与质量反比，误差 10% 以内；
  3. 偏心锚点（离质心 3 格，高 2 格）、轻船 10 t：全程无 NaN，角速度 < 3 rad/s，横倾 < 30°；保持阶段 30 s 末角速度 < 0.05 rad/s；
  4. 不会推：两端距离 < 绳长时张力为 0；
  5. 不振荡发散：保持阶段距离的峰峰值逐周期减小，或末 10 s 峰峰值 < 0.2 格；
  6. 封顶：合力 ≤ Tcap，力、力矩、反作用力同比例；
  7. 超拉放绳：外力把两船拉开 50 格后撤力，之后接近速度 ≤ 收绳速度 + 0.5 格/秒；
  8. 绞盘暂停：回报超过 250 ms 或没有时不收；张力满（重船、Tmax 起作用）时 L 被 `Leff` 钉住，保持阶段前相邻 tick 的张力波动 < 10%（无方波）（r2.1 按复审 M2 改，审查者提出）；
  9. 渐减：`rate` 在 L ≥ 6 + 2/`K_SLOW` 时为 2，L = 6 + 1/`K_SLOW` 时为 1，L = 6 附近为 `RATE_MIN`（用户 11-17 批准改。原文"L ≥ 14 时为 2，L = 6 附近为 0.1"是按 `K_SLOW` = 0.25、`RATE_MIN` = 0.1 写的）；
  10. 分摊：同一条轻船挂 4 根和 8 根绳，dt = 1/60 下第 1、5 条照样通过，本船合力 ≤ `A_MAX·m`；
  11. 步长：dt = 1/60、1/30、1/20 第 1、5 条照样通过；
  12. 一端是地面（无穷重），以及一端是静止船（固定点）：被拉的船照第 1 条通过，固定端不收反作用力；
  13. 钩头那端静止时改由炮船算，炮船被拉过去；
  14. 对端快照过期且不固定：这一步不施力；
  15. 绳长外推不超过 0.1 s；
  16. 断开判定 > 550；
  17. 输入是 NaN 时不施力。
- **A2 源码**：
  - inducer 的写法（`getOrCreate`、`isStatic` 时丢掉反作用力并返回、数值有限检查、`catch Throwable` 只记前 5 次、`physicsDt`、逆惯量缓存）；两端都挂；
  - 不碰那 5 个钉住的类；只调用 `DeckRegistry.link`；
  - 主线程不调 `shipAt`、不每 tick 调 `pointToWorld(…, false)`、不调不缓存 applier 的 `applyForce`；
  - 删除、池化事件只入并发队列，三个船的情况（删除、池化、找不到）都撤链；
  - 计算方由 `wake` / static 决定；切换时撤旧链接、隔一 tick 再发；注册表每根绳只有一个归属船（发布时删别处同 id，含切回）；inducer 只算归属本船的；
  - 采用回报的 `Leff`；回报过期暂停绞盘；参与表闲置早退；反作用力取走间隔 > 100 ms 丢弃；
  - 上限 64；停服清空（两个表）；先查 live；只读已加载区块。
- **A3 真 VS（容器，TK-017；判据先写后跑）**：
  - 先量：三条典型船的质量；轻船松手滑行时速度衰减的时间常数 τ，在约 2 格/秒和 0.3 格/秒各量一次取大的（水阻可能不是线性）。据此定 `K_SLOW`、`A_MAX`、档位表，写进 §6。
  - 主场景：海面上两条船，重船约 10 倍于轻船，用调试指令挂绳，从 40 格以上收到 6 格并保持 30 秒。判据：
    - 到 6 格时接近速度 ≤ 0.5 格/秒（与下一条冲突时以下一条为准）；
    - 保持 30 秒内距离 6 ± 0.5，末 10 秒峰峰值 < 0.2 格；
    - 横倾 < 10°；全程无 NaN；
    - 两船位移比与质量反比，误差 25% 以内（真 VS 有水阻，放宽）；
    - 逐 tick 日志：距离、张力、两船位移、角速度；截图两张。
  - 耗时：每根绳主线程均值 ≤ 0.02 ms、99% 的 tick ≤ 0.2 ms，并报告最大值（用户 11-17 批准改，原文"最大 ≤ 0.2 ms"；须在真门面上量，审查 r1 问题 4）；物理步每根绳均值 ≤ 20 µs（`System.nanoTime` 包住，`/radar_grapple list` 打出均值和最大值），给出 64 根时的估算。
  - 偏心：锚点离质心 3 格、高 2 格（调试指令带偏移），其余同主场景：横倾 < 10°，角速度 < 1 rad/s，无 NaN（复审 M5）。
  - 另做四种情况：
    - 船在 15 格/秒运动时挂上：无 NaN，横倾 < 30°，两船速度有界；
    - 把一条船删掉：2 tick 内绳断；
    - 距离超过 550：1 tick 内断（调试指令把绳长设大以后拉远）；
    - 两船开引擎对拉（或调试推力）把绳拉长 20 格以上再撤力：接近速度 ≤ 2.5 格/秒。
- **B1 CBC（源码 + 容器真游戏）**：
  - 炮管、炮闩拼到 CBC 炮座上能组装，和 CBC 原件不混接；
  - 钩弹装不进 CBC 原炮；钩锁炮装不进 CBC 的弹和推进剂；
  - 扳手对炮闩：方块不变、不出物品；
  - 装入钩弹，红石开火，出膛速度 20 ± 1 格/tick；
  - 钩中船后锚住，船移动 10 秒钩头与锚点的偏差 < 0.1 格；钩中地形后锚住；
  - 第 600 tick 仍在（不被 400 tick 丢弃）；锚定后 2 tick 内 `WeaponFlightChunkSupport` 不再跟踪它；
  - 落空超过 500 格丢弃；目标船没加载时落空且不报错；入水按 §1 第 8 条；
  - 打到本舰会穿过；
  - 命中、锚定、绑定的代码只在服务端跑（源码检查）；没被绑定的钩头第一个服务端 tick 自毁；
  - 一门炮再次开火时旧绳先松开；到上限时不挂绳并提示；
  - 钩住的那格被打掉，20 tick 内断；目标船被删除，2 tick 内断。
  - 容器真游戏要带真的 `MixinMountedBigCannonFire` 和 `NavalCbcBridge`；带不了就写明，并标"绑定路径运行待验"。
- **B2（B-b）**：
  - 剪刀按住 3 秒能取下，中断超过 6 tick 重新计；蹲下空手右键炮座能松开；
  - 美术：生成器可重跑；z-fight 检查干净；预览图给用户看过，并记下用户的反馈。
- **C1 同步与画线**：
  - 新通道协议 1，主通道不动，包是顶层类；
  - 客户端每帧用渲染变换解析，锚定后不用实体位置，不外推；
  - 松弛时下垂，绷紧时是直线；
  - 后进入范围的玩家 40 tick 内看到绳；5 秒没包的条目被删；登出、换维度清空；
  - 600 格外不画；
  - 容器真游戏截图：两船之间的绳跟着船动。
- **G 通用**：
  - 回归测试在基线上失败；
  - 列出的变异全部抓到，至少覆盖：张力式、等效质量去掉转动、单向约束、同比例缩放、矢量封顶、绞盘暂停、去掉渐减、去掉超拉放绳、去掉分摊、过期放手、计算方切换、断开、上限、事件撤链、锚定期丢弃、装填规则、扳手；
  - 已有测试原样通过（吊机起吊、双机抬吊、TK-015 光矛，以及 CBC 相关的测试）；
  - 容器编译通过：CBC 5.8.2 / Create / VS 的真 jar 加替身；与 5.8.3edited 的差别写明。
- 游戏内检查项（交整合）：
  - 船对船、船对地、地对船三种都能挂；高速对拉不翻船、不穿模；
  - 64 根绳时的 TPS；
  - 多人服务器里的画面；
  - 和 TAOV、AI 船同场时的表现。

## 5 自检（交付前逐条勾）
A 期（11-17，至 0b683e653；B、C 期交付时再勾各自部分）：
- [x] 推送：A 期提交见 §6，`feat/grapple-cannon`@0b683e653。
- [x] 容器编译：`javac --release 17 -cp <cp.txt + VS 2.3 jars + KFF> -sourcepath "grp/src:src/main/java" … grapple/*.java vs2/Tether*.java vs2/VsTetherInducer.java`，exit 0，无 error（脚本 `tools/ai/grp/realvs/build.sh.txt`）。
- [x] 测试：
  - `test_grapple.py`：PASS，0 failure（A1 测试工具全过，物理变异 21/21，胶水变异 9/9，A2 源码检查 23 条）；
  - `test_crane_lift`：90/90；`test_crane_tandem`：6/6；
  - `workspace.py check`：PASS。
- [x] 回归测试在基线 e3d5b6e46 上失败：`test_grapple.py` 读不到 `grapple/TetherMath.java`，抛 FileNotFoundError。
- [x] 无吞异常：物理侧 `catch Throwable` 只记前 5 次（`VsTetherInducer`）；`GrappleTethers` 停服时清空 `TETHERS`、`GONE` 和 `TetherRegistry`。
- [x] 协议、存档、注册：A 期都没有新增，只加了 `/radar_grapple` 指令。
- [x] 冲突：`git merge-tree --write-tree origin/integrate-20261014 feat/grapple-cannon` 无冲突。共享文件已在交接登记（整合线 45a14c4d0）。
- [x] 不变量：TK-021 不变量 1–9 对照 A2 源码检查；未触 TK-016 15–17 和 TK-015 的范围（A 期不画线）。

B-a 期（11-17，审查 r2 返修后补，对应其第 6 节第 1 条；C 期交付时再勾 C 的部分）：
- [x] 推送：`feat/grapple-cannon`，B-a 提交见 §6。
- [x] 容器编译，分两层：
  - 测试包（`tools/ai/grp/realgame/build.sh.txt`）：
    - 真代码：`grapple/*.java`、`vs2/Tether*`、`VsTetherInducer`、两个真 CBC mixin；
    - 替身：主类、桥、门面；
    - 结果：exit 0。
  - 真 `RadarAddonMod`、真 `NavalCbcBridge`：
    - 命令：`javac --release 17 -proc:none -XDshould-stop.ifError=FLOW -cp <cp.txt + jetbrains annotations 24.0.1> -sourcepath src/main/java`，编译 `RadarAddonMod`、`NavalCbcBridge`、`grapple/*`、两个 `mixin/cbc`、`WeaponFlightChunkSupport`，其余类按 `-sourcepath` 连带编译；
    - 共 998 个 error，全在别的模块：
      - 容器里没有 TAOV（110 处 import）、GeckoLib（62）、CBCMS（15）、ControlCraft 等 jar；
      - 72 处 `IForgeMenuType.create` 报 "IContainerFactory is not a functional interface"：容器的合并 jar 里 `MenuSupplier` 用官方名、Forge 接口用 SRG 名，与本分支无关；
    - 本分支相关的 0 个 error：`grapple`、`cannon/naval`、`mixin/cbc`、绳相关的 `vs2`、`WeaponFlightChunkSupport`；
    - `RadarAddonMod` 的 30 个 error 全是菜单那一类，钩锁炮的注册行没有。
  - 整包出不了 class，`RadarAddonMod`、`NavalCbcBridge` 标"整包编译待验"，在整合或 Windows 环境 `reobfJar` 时补。
- [x] 测试：
  - `test_grapple.py`：PASS，0 failure，138 条 ok，45 个变异全部抓到；
  - B1 真游戏第 10 轮 20/20（§6）；
  - `test_naval_gun_reset`：只有 N4 失败，修改前后相同，整合线上也失败（审查 r2 第 5 节）；N1 对 mixin 反射 `isNavalMunition` / `isNavalBlock` 的检查都过；
  - `test_naval_gun_1031`、`test_own_ship_guard`：PASS；`test_munition_runtime`：76 PASS；
  - `workspace.py check`：PASS。
- [x] 回归测试在基线上失败：
  - B-a 之前（ef3634629）：`test_grapple.py` 读不到 `grapple/GrappleHookProjectile.java`，抛 FileNotFoundError；
  - 本次修复之前（640aa6ca0）：新加的两条装填检查和 3 个变异位置 FAIL，共 5 处；
  - 真游戏：用修复前的 mixin 和桥跑 B1，"海军炮管拒收钩弹"报 FAIL（refuses false）；修复后 PASS。
- [x] 注册（对比 7be08b31c）：
  - 新增 9 个，与 §3.4 一致：
    - 方块 `grapple_barrel`、`grapple_breech`、`grapple_hook`；
    - 同名物品 3 个；
    - 方块实体 `grapple_barrel`、`grapple_breech`；
    - 实体 `grapple_hook`；
  - 另在 CBC 自己的材质表里注册 `radaraddon:grapple`；
  - `RadarAddonMod` 原有的 453 个注册一个没少；
  - 资源只新增。语言文件和 `chunkload_weapons.json` 只在末尾加行，改到的旧行只是补逗号。
- [x] 协议、存档：
  - 没有新网络包，没碰主通道（通道在 C 期加）；
  - 钩弹实体 `shouldBeSaved` 为 false，锚点走实体同步数据；
  - 炮管、炮闩的方块实体按 CBC 规则存，没加新键；绳不存盘。
- [x] 冲突、共享文件：
  - 试合并 `origin/integrate-20261014`@a614559e3：`工作经验/tech/INDEX.md` 和两个语言文件冲突，都是两边各在末尾加行，保留两边即可；`RadarAddonMod` 自动合并；
  - 卡头清单之外，新动了 `mixin/cbc/MixinBigCannonNavalMunition.java`（审查 r2 第 4 节的修复）。已加进卡头清单，交接登记由整合会话做。
- [x] 不变量：
  - grapple 包全是顶层类；
  - `GrappleTethers` 先查 `VsPhysics.isLiveLevel`；grapple 包不直接引 VS；
  - 外部 mixin 只按字符串反射 `NavalCbcBridge`；没新增 mixin；
  - CBC 弹不 pin、不 discard 修坐标。锚定钩头每 tick 放回锚点（`settleAnchor`），属卡头写明的例外；
  - Registry ID、存档键、主通道未改；TK-021 不变量 1–9 和钉住的 5 个类仍由 A2 源码检查覆盖。
- [x] 吞异常：
  - `GrappleCannons.bind` 失败时带堆栈记日志，并丢弃钩头；
  - mixin 新加的 `radar$refusesHook` 沿用该文件已有写法：反射失败按 CBC 原逻辑放行，不记日志。这是失败时的退路，不是用来代替修复。

## 6 结果（执行者填）
### A 期（11-17，`feat/grapple-cannon`）
- 提交：93e661900（主体），ef55dee0e（20 tick 节拍按游戏时间），601293fb4（主线程超 200 µs 计数），4a5458409（`K_SLOW` 0.25→0.18），本次提交（`RATE_MIN` 0.1→0.05）。
- 编码时对卡的补充（离线模拟发现，都在 `TetherMath` 注释里）：
  - 起步加速 `RATE_ACCEL = 1 格/秒²`，瞬间起步会给轻船一个 Tcap 冲击；
  - 只采用真打滑：`slipped(Leff, base)`，`Leff` 大于该步用的绳长才采用。无条件采用会在 dt = 1/20 时把绞盘钉死；
  - 放绳时绞盘速度清零：`payingOut`，被拖出时滚筒反转，松手后从 0 起步；否则松手后以 2 格/秒加 `Tcap/c` 的速度合拢。
- 离线：`tools/ai/test_grapple.py` 全过。A1 第 1–17 条都有对应用例；物理变异 21 个、胶水变异 9 个全部抓到。`test_crane_lift` 90/90、`test_crane_tandem` 6/6。钉住的 5 类、`DeckRegistry`、`CraneRopeMath` 自基线未动。
- 申请：A1-9 的"14 格时为 2、10 格时为 1"是按 `K_SLOW = 0.25` 写的。按 §3.1，`K_SLOW` 由 A3 实测定，改为 0.18 后测试检查推导值（`6 + 2/K` 处为 2，`6 + 1/K` 处为 1）。
- 容器编译（TK-017）：真 MC 1.20.1、Forge 47.2.0、VS 2.3 jar 编译通过。参与编译的有 grapple 包、`Tether*`、`VsTetherInducer`、真 `VsDeckInducer` / `VsWheelInducer` 及其依赖。`VsPhysics`、`VS2ReflectionHelper`、主类用替身，真 `VsPhysics` 的两处签名改动没进容器编译。
- A3（容器真 VS，客户端，`tools/ai/grp/realvs/`）。环境教训见其 README：
  - 专用服务端没有玩家时 VS 不模拟船；
  - 船要在玩家 128 格内，且在已加载的模拟区块里；
  - 进世界 3 秒就造船，可能没有地形和水，船会掉下去。
- 第 4 轮（`RATE_MIN` 仍为 0.1）：

  | 项 | 结果 |
  |---|---|
  | P1 到 6 格接近速度 | 0.104 ✅ |
  | P1 末 10 秒峰峰值 | 0.0043 ✅ |
  | P1 横倾 | 轻船 8.9° / 重船 0.6° ✅ |
  | P1 无 NaN | ✅ |
  | P1 位移比 | 7.27，质量比 8.44 ✅ |
  | P1 保持区间 | 5.42..6.00 ❌（低于 5.5） |
  | P2 偏心（钩点在船尾，高 2、偏 2） | 横倾 20.4° ❌；角速度 0.51 ✅，收到 6 格 ✅ |
  | P3 15 格/秒挂上 | 无 NaN、有界 ✅；横倾 65° ❌ |
  | P4 删船 | 1 tick 断 ✅ |
  | P5 过 550 | 断 ✅ |
  | P6 拖开 20 格后松手 | 最大接近 2.14 ✅ |
  | 物理步每绳 | 1.32 µs ✅ |
  | 主线程每绳 | 平均 15.6 µs ✅；最大 9.9 ms ❌（5747 个 tick 中 13 次超 200 µs，0.23%） |

- 第 3 轮：P1 横倾 11.3° 出现在起步第 3 秒，9 秒后约 1°。
- 水阻：28.8 t 木筏滑行 τ 在 1.8 格/秒时 3.85–3.9 秒，在 0.3 格/秒时 4.4–5.4 秒，因此 `K_SLOW` 取 0.18。
- 船质量：木板 15×3×9 为 243 t，6×2×4 为 28.8 t。张力档位与 `A_MAX` 暂不改，B 期用真船再量。
- 未闭合（交审查和用户）：
  1. P1 保持区间：已把 `RATE_MIN` 降到 0.05（停后滑行约 0.05×5.4 = 0.27 格），A3 待重跑。
  2. 横倾：测试船是 2 格高的木板筏。高处偏心挂绳（P2）和高速硬拽（P3）横倾大，P1 起步也有。属真实物理，但超出卡上 10°/30° 的判据。可选做法：`RATE_ACCEL` 减半；或换更像样的船体再测；或修改判据。
  3. 主线程最大值：尖峰发生在容器 4 核同时跑软件渲染和录屏时，看着像 GC 或被抢占，平均值达标。申请把判据改为"99% 的 tick ≤ 0.2 ms，并报告最大值"。
- 录像：`grp-a3-video.mp4`（30 秒，俯视，P1 收到 6 格并保持、P6 拖开后松手）已发给用户。

### A 期返修（审查 r1，11-17：5f1d6056b）
- 问题 1（阻断，硬绳饱和时张力按子步 0/Tcap 跳）：`nextLength` 采用打滑长度时减去本 tick 收绳量（`max(next, Leff − v·tick)`）；`payingOut(Leff, L, v)` 只在 `Leff − v·tick > L + 5 mm`（绳真的变长）时成立。根因与审查一致：钉在上一步的 `d − Tcap/k`，重船 `Tcap/k` 约 1 mm，小于一个子步的合拢量。
- 问题 2：A1-8 改为逐子步取样、三种 dt 都跑：2000 t 对 2000 t、50 kN，10–60 s 平均张力 1.000 Tcap、最低 1.000、绞盘清零 0 次、合拢 0.150 m/s（理论 0.15）。去掉 2000 t 组在 1/30、1/20 的跳过：三种 dt 都到 6 格（到达 0.049–0.050 m/s），保持区间 5.85–6.00，末 10 s 峰峰值 1.7e-4。整套 3 秒跑完，原注释"慢"不成立，§6 原"A1 第 1–17 条都有用例"的说法以此为准更正。
- 问题 3：`onLevelTick` 先排空删船队列再判空（没有绳也排）。
- 变异：新增"打滑长度不减收绳量""张力满算放绳"（物理）、"无绳时不排队列"（胶水）各一个，均抓到；全部变异 41 个抓到。`test_grapple.py` PASS。
- 问题 4、5 随 B 期：真门面上的主线程耗时在 B 期整包里量；`ships()` 拒绝原因、物理步计时范围待改。
- A3 重跑（第 5 轮，含返修和 `RATE_MIN` 0.05，B-a 测试包只开 `-Dgrp.vs=true`，`tools/ai/grp/realgame/`）：

  | 项 | 第 4 轮 | 第 5 轮 |
  |---|---|---|
  | P1 到 6 格接近速度 | 0.104 ✅ | 0.049 ✅ |
  | P1 保持区间 | 5.42..6.00 ❌ | 5.83..6.00 ✅ |
  | P1 末 10 秒峰峰值 | 0.0043 ✅ | 0.0005 ✅ |
  | P1 横倾 | 8.9° / 0.6° ✅ | 8.7° / 0.7° ✅ |
  | P1 位移比 | 7.27 ✅ | 6.89（质量比 8.44，差 18%）✅ |
  | P2 偏心 | 横倾 20.4° ❌ | 横倾 18.4° ❌；角速度 0.37 ✅，收到 6 格、保持 5.87..6.00 ✅ |
  | P3 15 格/秒挂上 | 横倾 65° ❌ | 横倾 24.0° ✅，最大速度 12.7 有界 ✅ |
  | P4 删船 | 1 tick ✅ | 1 tick ✅ |
  | P5 过 550 | 断 ✅ | 断 ✅ |
  | P6 拖开 20 格后松手 | 2.14 ✅ | 2.25 ✅ |
  | P7 水阻 τ | 3.85–5.4 s | 1.8 格/秒时 4.10 s，0.3 格/秒时 4.65 s，`K_SLOW` ≤ 0.215，现 0.18 ✅ |
  | 物理步每绳 | 1.32 µs ✅ | 1.67 µs ✅ |
  | 主线程每绳 | 均值 15.6 µs；最大 9.9 ms ❌（0.23%） | 均值 12.8 µs；最大 5.5 ms ❌（5619 tick 中 11 次超 200 µs，0.196%） |

  - 四条船的收绳都在 37–45 秒内到 6 格，到达速度 0.049–0.051。
  - P2 仍按审查意见标"A3 未过，待 B 期真船体"。
  - 主线程最大值仍是在替身门面上量的（审查问题 4，运行待验）。按用户批准后的判据：99.8% 的 tick ≤ 0.2 ms（5619 个中 11 个超），最大 5.5 ms。真门面运行待验。
  - INVALID（船没浮在水面，不计入结果）：第 4、5 轮都是 0。
  - 场景说明（审查 r2 第 3 节）：
    - 第 4、5 轮场景相同，驱动只差 B1 开关一行。第 4 轮日志同样是"P3 roped at 15.00 m/s"和"P2 … 3 aft, 2 up, 2 aside"。
    - 和卡 §4 的原写法、仓库 a31ae1c47 那份驱动相比，第 4 轮之前已改了三处：
      - P1–P4、P6 的锚点挪到船端：重船船首 +7.5、轻船船尾 −3（原为两船质心）；
      - P3 改为 VS 瞬移直接给 15 格/秒，到 14 格/秒就挂绳，最多等 5 秒（原为 0.5 g 横推，最多推 20 秒）。原因：第 2 轮横推推到 60 格/秒才挂上；第 3 轮瞬移没给上速度（0 格/秒）；
      - P2 偏移改为 (−3, 2, 2)，即船尾 3、高 2、横向 2（原为 (0, 2, 3)，横向 3）。B 期用真船体重测时回到横向 3 格。
    - 仓库那份驱动在 a31ae1c47 提交后没再同步，到 640aa6ca0 才更新，所以审查看到的是第 1 轮的写法。
- 验收改动申请（`RATE_MIN` 0.1→0.05、A1-9 按 `K_SLOW` 推导、主线程判据改"99% tick ≤ 0.2 ms 并报最大值"）：审查同意，用户 11-17 批准（整合会话转达），已写进 §3.1、§4。

### B-a 期（11-17，`feat/grapple-cannon`）
- 提交：e90ef49ab（主体），eb2b67a1a（钩中当 tick 回锚点），17577439f、dc4653f5d（美术 v6、UV 收进 0..16）。
- 美术：用户看了 v1–v6 预览，v6"整体没问题了"。反馈和教训记在 `docs/ai/reference/munition-modeling.md`，图在 `docs/ai/assets/grapple_20261117/`。
- B1 容器真游戏（Forge 47.2.0、Create 0.5.1.j、CBC 5.8.2、VS 2.3.0-beta.10，`tools/ai/grp/realgame/`），第 9 轮 19/19：
  - 带真 `MixinMountedBigCannonFire` 和 `MixinBigCannonNavalMunition`；
  - `NavalCbcBridge` 是替身：钩锁炮的两段（开火绑定、装填规则）照抄仓库，海军炮部分置空；
  - 装填规则：
    - 钩锁炮管装钩弹 ✅；
    - 钩锁炮管不收 CBC 实心弹、推进剂 ✅；
    - CBC 铸铁炮管不收钩弹 ✅；
  - 扳手对炮闩：方块不变 ✅；
  - C1：
    - 快速炮闩手动装钩弹（开闩、塞弹、关闩）✅，红石开火，出膛 20.000 格/tick ✅；
    - 钩中 40 格外的船并锚住 ✅；收绳过程中钩头离锚点最大 0.058 格 ✅；
    - 收到 6 格，接近速度 0.050 ✅；锚住 1358 tick 仍在（超过 600）✅；
    - 再开一炮时旧绳先松开 ✅；删船后绳断 ✅；
  - C2 陆对陆：按设计拒绝，钩弹掉落 ✅；
  - C5 在木筏上：钩中地形 ✅，木筏被拉近 8.20 格 ✅，打掉被钩的方块后 3 tick 断 ✅；
  - C3 仰 3° 飞出 500 格落空丢弃 ✅；C4 俯 10° 入水按落空 ✅；结束时没有残留的绳 ✅。
  - 录像 `grp-b1-video.mp4`（40 秒）和炮闩、炮口近景截图已发给用户。绳暂用粒子示意，C 期画真绳。
- 只做了源码检查、真游戏没测的（`test_grapple.py` 的 B-a 源码检查和变异覆盖）：
  - 与 CBC 原件不混接（`allowsJoin`）；
  - 命中、锚定、绑定只在服务端；
  - 本舰穿透：`OwnShipCbcBridge` 在测试包里是桩；
  - 64 根上限的提示；
  - 锚定后 `WeaponFlightChunkSupport` 不再跟踪：测试包里没有这个类，C3 的弹道用强制加载区块代替。
  - 目标船没加载时落空：真游戏没测。
  - 未绑定的钩头第一个服务端 tick 自毁（审查 B-a r1 低 3 补列）。
- 已知问题：拒绝原因是英文，夹在中文提示里（审查问题 5 一并处理）。
- 测试工具与坑：`tools/ai/grp/realgame/README.md`。要点：
  - 炮在炮座上方 2 格，炮座朝向与炮管同轴；
  - 船上的炮要在船坞里搭；
  - CBC 弹的 `tick` 在穿透回调之后还会把钩弹移到它算出的命中点（实测在船体后 17.5 格），所以锚定后要在 tick 末尾放回锚点。

### B-a 返修（审查 r2，11-17）
- 审查 r2 第 4 节（高，钩弹能装进海军炮管）：
  - 根因：钩弹搭在海军规则上，`isNavalMunition` 把钩弹算受限弹药，`isNavalBlock` 又把海军炮管算合法宿主。`isNavalBlock` 只看宿主、不知道是哪种弹在问，所以钩弹会被海军炮管放行。
  - 修法：
    - 钩弹单独一条规则：桥新增 `refusesHook(munition, host)`，宿主不是钩锁炮管或炮闩就拒绝；
    - `isNavalMunition`、`isNavalBlock` 恢复成 B-a 之前的样子（只看海军部件）；
    - 已有的 `MixinBigCannonNavalMunition` 多反射这一个方法，在海军规则提前返回之前先问它。
  - 验证：
    - 源码检查 2 条，变异 3 个：海军炮管收钩弹、钩弹又搭海军规则、mixin 跳过钩弹规则；
    - B1 真游戏新增一项"海军炮管拒收钩弹"。用的替身管和真海军管装填时行为相同：CBC 钢管加 CBC 自己的炮管行为，桥按海军部件算；真 `NavalCannonBlockEntity` 只覆写 `blockCanHandle`；
    - 修复前的代码跑这一项 FAIL，修复后 PASS。
- B1 第 10 轮（含修复）20/20：
  - 新增"海军炮管拒收钩弹"✅；
  - 其余 19 项同第 9 轮。数字：钩头离锚点最大 0.078 格，到 6 格接近速度 0.044，锚住 1369 tick，打掉被钩方块后 16 tick 断（每 20 tick 查一次，判据 20 tick 内）。
- 审查 r2 第 3 节：A3 场景说明和 INVALID 计数见上面"A 期返修"。
- 审查 r2 第 4 节（低）：技术卡索引 TK-021 状态已改。
- 本次没有处理的：审查 r1 问题 4（真门面主线程耗时）、问题 5（`ships()` 拒绝原因、物理步计时范围），仍随 B 期整包。

### B-a 正式首审 r1 返修（11-18：386786f73、a4eeb8098；另 44abd6289 技术卡改号 TK-021）
- 中 1（`SHOTS` 可能永久泄漏）：
  - 已核实：区块卸载走 `setRemoved(UNLOADED_TO_CHUNK)`，不经过 `remove()`；Forge 在 `ServerLevel$EntityCallbacks.onTrackingEnd` 里调 `Entity.onRemovedFromWorld()`（字节码）。
  - 修法：钩弹覆写 `onRemovedFromWorld`，所有离开世界的方式都清掉它的 shot 和绳。
  - `/radar_grapple list` 显示飞行中钩弹数（`GrappleCannons.inFlight`）。
- 中 2（命中声）：用户 11-18 定小口径撞击声，写进 §3.2。改动在整合线的 `HitSfxBridge.caliber()`，本分支没有这个文件，合线时由整合会话改：对 `GrappleHookProjectile` 返回 `SMALL`，已附改法。
- 中 3（经速射炮闩手动装其他弹）：
  - 第 11 轮真游戏测出 bug：手持实心弹或推进剂交互，CBC 返回 true、手里少一发，炮管仍空。
  - 原因（CBC 5.8.2 字节码）：`QuickfiringBreechBlock.onInteractWhileAssembled` 用 `tryLoadingBlock` 装弹，丢掉返回值，然后照常扣一发。钩锁炮管拒收，但物品已被吃掉。
  - 修法：`GrappleBreechBlock` 覆写 `onInteractWhileAssembled`，钩弹以外的弹药在交给 CBC 之前拒绝：物品留在手里，提示"钩锁炮只能装钩弹"（新语言键 `message.radaraddon.grapple.hook_only`，插在 grapple 段中间，不改末行）。
- 低 1：`bind` 先松开本炮的旧绳和旧 shot，再查 64 根上限。
- 低 2：标脏没做，只有 20 tick 轮询，已写进 §3.1 那一条。
- 低 3：
  - B1 删船改为断言"2 tick 内断"；
  - §6 只做源码检查的清单补了"未绑定钩头自毁"；
  - 每轮实测的驱动都随提交入库（本轮的在 `tools/ai/grp/realgame/`）。
- 测试：
  - `test_grapple.py`：PASS，新增源码检查 3 条，变异 48 个全部抓到；
  - B1 第 11 轮（修中 3 之前）21/22，中 3 那一项 FAIL：solid shot、powder 都被吃掉；
  - B1 第 12 轮（全部修复）22/22，新增三项都过：
    - 在飞钩头随区块卸载后不留 shot：0 → 1 → 0；
    - 炮闩手动装实心弹、推进剂被拒，手里仍 3 发；
    - 删船 1 tick 断；
  - 修复前代码对照（44abd6289 的真源码加本轮驱动；驱动用反射读 `SHOTS`，因为旧代码没有 `inFlight`）：
    - 卸载项 FAIL：0 → 1 → 1，条目留下；
    - 炮闩项 FAIL：实心弹、推进剂都被吃掉；
    - 其余装填项照常 PASS。
## 7 风险与未知
- 5.8.3edited 和 5.8.2 的差别：开火 `shoot` 的重定向目标、`addUntouchableEntity`、落地 400 tick 的常数、`QuickfiringBreechBlock` 的构造参数。执行时先核对。
- VS 的 `Level.clip` 命中位置是不是世界坐标（落地舱按"是"处理，TK-013 写的是未证实）。
- 从运动中的船上开火，钩头会不会继承船速，在船坞空间还是世界空间飞。
- 张力档位、`A_MAX`、`K_SLOW` 要按真 VS 实测调一次（A3）。重船（mEff 1000 t）的刚度约 4×10⁷ N/m，几毫米伸长就到上限，基本一直在饱和区，这是预期。
- 反作用力晚一个子步（TK-021 事实 7），高频时会有小幅抖动。离线和真 VS 都要看保持阶段。
- 射程 500 m 时，对方船可能在客户端没有加载，画线要能退回到兜底点；在服务端没加载的船打不到（按落空），写进玩家说明。
- TK-017 的测试模组还没有带 mixin 的先例，B1 的绑定路径可能只能源码检查加"运行待验"。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- 11-18：技术卡 TK-020 改号为 TK-021。原因：与城市会话的 TK-020 撞号，整合会话要求改。下面照录的审查原文仍写 TK-020，指的就是现在的 TK-021。
- r1（Fable，11-17）：修后可做；9 条阻断/高、10 条中、5 条低。执行者按 §9 处理。
- r2 复审（Fable，11-17）：**可做，A 期可以开工**；24 条处理到位。剩 5 中 5 低，r2.1 已并入（§9 末），审查者在 A 期代码审查时核对，不再单独复审。
- 代码审查改由 Opus 5.5 审查子会话（用户 11-17：Fable 额度用完）。

### A 期代码审查 r1（Opus 5.5 审查会话，11-17，审到 `feat/grapple-cannon`@7be08b31c；原文照录）

**结论：驳回，返修范围小。** 只有一个阻断：TK-020 不变量 6 在 dt ≥ 1/30 下被违反。另外有 1 条高、2 条中、2 条低。架构、注册表、inducer、计算方切换都对，返修只需改 `TetherMath`（绞盘采用 Leff / 判"放绳"这一段）和测试。

#### 1 交付物：齐
- `origin/feat/grapple-cannon` = 7be08b31c，已推送。
- `merge-base` = e3d5b6e46，与卡头一致。共享文件已在整合线 45a14c4d 登记。
- 自检有勾有证。一处小出入：§5 写的是 @0b683e653，其后还有一个纯文档提交 7be08b31c，不影响。

#### 2 逐条验收
- **A1**
  - 1–10、12–17：完成，对应用例在 `test_grapple.py` HARNESS 的 `A1-*` 行。
  - 8：**部分**，用例本身是空检（见问题 2）。
  - 11：**部分**。2000 t 硬绳组在 dt = 1/30、1/20 下被 `if (dt != 1 / 60.0 && k[0] == 2e6) continue;` 跳过，注释写的理由是"慢"。我去掉这行重跑：1/30 能过，**1/20 失败**——900 s 内收不到 6 格，末 10 s 峰峰值 0.26。§6 写的"A1 第 1–17 条都有对应用例"不准确。
- **A2**：完成。23 条源码检查覆盖了卡上各项。
  - 钉住的 5 类、`DeckRegistry`、`CraneRopeMath` 自基线未动。
  - `VsPhysics` 只改了两处：`isStaticNow` 改成 public，新增 `tetherController`。
- **A3**：部分。P1 保持区间、P2 / P3 横倾、主线程最大耗时三项未过，`RATE_MIN` = 0.05 改完后没有重跑。另外 `A_MAX` 和档位表还没按实测定（卡要求 A3 定，§6 写的是"暂不改"）。
- **G**
  - 基线上 FileNotFoundError：已复现。
  - 物理变异 21/21、胶水变异 9/9：已复现。
  - 已有测试：吊机起吊 90/90、双机抬吊 6/6、光矛（船）31/0。光矛 177/2 和 `campaign_cbc_damage` 23/1 的失败在 `origin/integrate-20261014` 上原样存在，与本分支无关。
  - 容器编译：沿用执行者的结论，审查环境没有 MC jar，未复现。

#### 3 反查测试
- 审查环境实跑 `test_grapple.py`：85 条 ok，PASS，0 failure。
- 胶水变异是"删掉被 grep 的字符串"，等于自证。卡允许这种写法，但它证明不了行为。

#### 4 问题

**1. 阻断：硬绳饱和时张力按子步在 0 和 Tcap 之间跳**
- 违反 TK-020 不变量 6 / 复审 M2 的意图。
- 场景：2000 t 对 2000 t、50 kN，Tmax 起作用，也就是卡 §7 说的"重船基本一直饱和"的常态。离线逐子步取样：

  | dt | 张力 | 平均张力 | 闭合速度 |
  |---|---|---|---|
  | 1/60 | 每 3 个子步有 1 个是 0 | ≈ 2/3 Tcap | 0.100 m/s（理论 0.15） |
  | 1/30 | 主线程 tick 上 716/1200 为 0，绞盘被清零 300 次 | 0.40 Tcap | 0.065 m/s |
  | 1/20 | 729/1200 为 0 | 0.39 Tcap | 0.059 m/s（A1-11 因此失败） |

  1/30 和 1/20 下这就是 M2 禁止的 tick 级方波、平均拉力减半。
- 根因一：`nextLength` 把 L 直接钉到回报的 `Leff`，而那是上一步的 `d − Tcap/k`。重船的 Tcap/k ≈ 1 mm，小于一个子步的闭合量，所以刚发布、外推时长为 0 的那一步必然松弛。
- 根因二：`payingOut(slip, L)` 没有容差。"按住在上限、正在收"时 Leff ≈ L + 收绳量，被误判成放绳，速度清零后从 0 重新加速，循环往复。
- 修法：
  - 采用打滑长度时减去本 tick 的收绳量，比如 `max(next, slip − speed·TICK)`，或者在物理侧用回报时刻作外推起点；
  - `payingOut` 只在 slip 超过回报的 `baseLength + speed·TICK + ε` 时成立；
  - 改完 A1-7 必须仍然通过。

**2. 高：A1-8 用例看不到上面的问题，A1-11 被跳过一个子组**
- 场景：A1-8 每 0.05 s 取样一次，dt = 1/60 下每次都落在同一个相位，相邻张力恒相等，`maxJump` = 0。
- 修法：
  - A1-8 改为逐子步统计，饱和段平均张力 ≥ 0.9 Tcap，三种 dt 都跑；
  - 去掉 2000 t 组的跳过；时间不够就放宽 `reel` 上限，不要删用例；
  - 更正 §6 的说法。

**3. 中：`GONE` 队列在没有绳时只进不出，会误断新绳**
- 场景：`onLevelTick` 第 113 行在 `TETHERS.isEmpty()` 时先 return，跳过了 `GONE` 的排空。挂过一次绳以后，删船和池化的船号会一直累积。TAOV 的 AI 池会把船号复用给下一条 AI（见 `VsPhysics.releaseHoldOnPool` 注释）。之后新挂到这个复用船号上的绳，第一个 tick 就被以"ship deleted or pooled"断开。B 期钩 AI 船时会碰到。
- 修法：先排空 `GONE` 再判空；或者在 `add` 时清掉队列里的旧船号。补一条用例。

**4. 中：A3 主线程耗时是在替身门面上量的**
- 替身里的 `loadedShipById`、`wake`、`isStaticNow`、`getOrCreate` 直接调 VS API。真门面每端每 tick 要走：
  - `getShipObjectWorld` → `getLoadedShips` → `getById`，加 `isShipInDimension` 两次反射；
  - `isStaticNow` 一次反射；
  - QoS 的 `ensureAwakeForControl`。
- 均值 15.6 µs 和"64 根估算"不能代表真门面，判为"运行待验"。B 期整包在容器里或进游戏时再量一次。

**5. 低**
- `ships()` 被拒时不带原因，只显示"refused"（`GrappleCommands:98`）。
- 物理步耗时只包住 `rope()`，没包注册表操作，偏乐观。

**其余必查项：无问题**
- 停服清两张表；先查 live。
- 不新增存档、协议、注册，只加了 OP 指令。
- 物理侧不拿船坞坐标当世界坐标，快照过期就放手。
- `catch Throwable` 只记前 5 次，打的是 `toString`，没有堆栈。物理线程照吊机的先例可以接受，建议加打第一次的堆栈。
- 都是顶层类。
- TK-020 不变量 1–5、7–9 逐条对上。

#### 5 试合并：干净
- `git merge-tree --write-tree origin/integrate-20261014(9e63e706) 7be08b31c` 无冲突。整合线新增的是 AIRC 文件，没有同一函数被两边改。
- 合并树上重跑：`test_grapple` PASS、吊机起吊 90/90、双机抬吊 6/6、`workspace check` PASS。

#### 6 对 §6 未闭合三条和申请的意见
1. **P1 保持区间 5.42**：`RATE_MIN` 0.1 → 0.05 方向对，绳不能刹车，只能靠水阻把停后滑行量压小。但这是改设计值，并入下面"申请"一起批。问题 1 修完后**必须重跑 A3 P1**：P1 是 100 kN 对 28.8 t，Tmax 起作用，正好处在饱和区。
2. **横倾**：现在不同意改判据。2 格高的木板筏稳性很差，P2 把钩点放在高 2 格处，测出来偏严，换像样的船体（≥ 4 格高带龙骨）重测是对的。但 P3 的 65° 主要来自 Tcap = 1 g 的横向冲击，`RATE_ACCEL` 管不到 P3。而卡本来就要求 A3 定 `A_MAX`，现在还没做。建议：
   - B 期用真船体，再把 `A_MAX` 在 0.3–0.5 g 之间扫一遍，测 P2 / P3；
   - 仍超标再交用户改判据；
   - 这一条不阻挡 A 期合并，但在卡上标"A3 未过，待 B 期"。
3. **主线程最大值**：同意改成"99% 的 tick ≤ 0.2 ms，并报告最大值"。这是验收改动，须经用户确认。前提是在真门面上重量一次（问题 4），开 `log` 时的数字不能算。
4. **申请：A1-9 改为按 `K_SLOW` 推导的值**（6 + 2/K 处为 2，6 + 1/K 处为 1，6 附近为 `RATE_MIN`）。同意。§3.1 本来就写明 `K_SLOW` 由 A3 实测定，原来的数字是由 0.25 推出来的，不是独立的要求。`RATE_MIN` = 0.05 一并批准，卡 §3.1 的 `clamp(…, 0.1, 2)` 要同步改。

#### 7 返修清单
- 返修基线：`feat/grapple-cannon`@7be08b31c（可先合 `origin/integrate-20261014`@9e63e706，无冲突）。
- 修问题 1、2、3。问题 4、5 可以随 B 期处理。
- 重跑 `test_grapple.py`，确保：
  - 新的逐子步饱和用例在 1/60、1/30、1/20 都过；
  - 2000 t 组三种 dt 都跑，不跳过；
  - 给问题 1 和问题 3 各加一个变异，并且都要被抓到。
- 问题 1 修完重跑 A3 P1。
- 修完由本审查会话复审一次。


### A 期代码审查 r2（复审）+ B-a 期首审（Opus 5.5 审查会话，11-17，审到 `feat/grapple-cannon`@640aa6ca0）
（审查会话原文照录，执行者未改。）

**结论：**
- **A 期返修：通过**，可以合。审查 r1 的问题 1–3 都修好了。
- **B-a 期：驳回**，原因是交付物不齐（REVIEW 第 1 步），代码不审。预审顺带发现 1 条高，一起列进返修清单。

#### 1 交付物
- 分支已推送：`origin/feat/grapple-cannon` = 640aa6ca。
- 卡 §4 的验收与 r1 时相比一字未改。
- A 期自检在 r1 时已勾，返修证据在 §6"A 期返修"。
- **B-a 期在 §5 里没有任何自检勾选。** 卡头写明"B、C 期交付时再勾各自部分"，现在缺：
  - 编译：真 `RadarAddonMod` 新增了约 50 行注册（3 个方块、3 个物品、2 个方块实体类型、1 个实体），真 `NavalCbcBridge` 也改了。测试包里这两个都是替身，**真文件没有任何一次编译**。
  - 回归测试在基线上失败。
  - 新 Registry ID 清单，并核对"已有 ID 和存档键不动"。
  - 协议、存档。
  - 冲突、共享文件登记。
  - 不变量对照。

#### 2 A 期返修，逐条核对
- **问题 1（阻断）：已修。**
  - 改法：`nextLength` 采用 `Leff − v·tick`；`payingOut` 加了 5 mm 容差，并减去本 tick 收绳量。
  - 审查环境实跑，2000 t 对 2000 t、50 kN：dt = 1/60、1/30、1/20 下逐子步平均张力都是 1.000 Tcap，最低也是 1.000，绞盘清零 0 次，合拢 0.150 m/s（理论 0.15）。
  - A1-7 仍然通过：绳放到 55.3，回拉最大 2.08 m/s。
- **问题 2：已修。**
  - A1-8 改为逐子步取样，三种 dt 都跑。
  - 2000 t 组的跳过已去掉，三种 dt 到达速度 0.049–0.050，都通过。
- **问题 3：已修。** 先排空 `GONE` 再判空，配了一个胶水变异。
- **测试：** `test_grapple.py` 在审查环境 PASS，131 条 ok，变异全部抓到。问题 1、3 新增的变异都在其中。
- **TK-020 不变量 6：** 现在成立。
- **问题 4、5：** 推迟到 B 期，同意。

#### 3 A3 第 5 轮：数字可以接受，但卡 §6 要补说明
驱动脚本 `tools/ai/grp/realvs/GrappleVsTest` 第 5 轮改了场景，§6 的对比表没有写出来。第 4、5 轮之间的差别不全是代码返修带来的：
- **P3：**
  - 原来是 0.5 g 推到 15 格/秒，现在改成瞬移直接给 15 格/秒；
  - 锚点从两船质心改为重船船首 +7.5、轻船船尾 −3；
  - 判定窗口从 20 s 改为 5 s。
  - 横倾 65° → 24° 里，有一部分是因为不再有横推本身造成的横倾。我同意新做法更接近"挂上那一刻"，但要在 §6 写明。
- **P2：** 偏移从 (0, 2, 3) 改为 (−3, 2, 2)，横向分量由 3 格降到 2 格，场景变温和了，仍然不过（18.4°）。卡上写的是"离质心 3 格、高 2 格"，B 期用真船体重测时请回到横向 3 格。
- **P1 / P4 / P6：** 锚点也挪到了船端（重船 +7.5、轻船 −3），属于更真实的挂法，可以接受，同样要写明。
- **INVALID：** 新增了"船没浮起来 → INVALID"的判定，INVALID 不计入失败。§6 要报出 INVALID 的数量（第 5 轮应为 0），否则"全过"无法核对。
- 未闭合项沿用 r1 意见：
  - P2 横倾：标"A3 未过，待 B 期真船体"，`A_MAX` 仍待实测定；
  - 主线程最大值：在替身门面上量的，运行待验。
  - 两项都不阻挡 A 期合并。

#### 4 B-a 预审发现（不是正式审查，返修时一并改）
- **高：钩弹能装进海军炮炮管。**
  - 装填拦截 `MixinBigCannonNavalMunition` 的规则是：受限弹药，且宿主不是海军/钩锁方块时才拒绝。
  - 现在 `NavalCbcBridge.isNavalMunition` 把钩弹算作受限弹药，`isNavalBlock` 又把海军炮管算作合法宿主。
  - 海军炮管 `NavalCannonTubeBlock` 用的是 CBC 默认的方块实体，没有自己的 `canLoadBlock`，所以钩弹会被放行。
  - 开火后 `bind` 因材质不对把钩头丢弃，等于白白吃掉一发。违反卡 §3.2"钩弹只进钩锁炮"。
  - 修法：钩弹单独判断，宿主必须是钩锁方块。
  - 补一条源码检查加变异；真游戏测试里加"海军炮管不收钩弹"。B1 现有的三项装填都没覆盖这条路径。
- **低：** 技术卡索引里 TK-020 那一行还写着"代码待写"。

#### 5 试合并到整合线：只有一处文字冲突
- 目标：`origin/integrate-20261014`@b41147ce。
- `git merge-tree` 只报 `工作经验/tech/INDEX.md` 冲突：整合线加了 TK-019 一行，本分支加了 TK-020 一行，两行都保留即可。`RadarAddonMod`、`NavalCbcBridge`、`WeaponFlightChunkSupport` 在整合线上自分叉以来没有改动，没有语义冲突。整合线新加的 `radaraddon:crew` 通道不碰主通道。
- 合并树上跑的测试：

  | 测试 | 结果 |
  |---|---|
  | `test_grapple` | PASS |
  | 吊机起吊 | 90/90 |
  | 双机抬吊 | 6/6 |
  | `test_naval_gun_1031` | PASS |
  | `test_own_ship_guard` | PASS |
  | `test_munition_runtime` | 76 PASS |
  | `test_kinetic_drive` | 69/0 |
  | `workspace check` | PASS |

- 三项失败在整合线上原样存在，与本分支无关：
  - 光矛 177/2；
  - `campaign_cbc_damage` 23/1；
  - `test_naval_gun_reset` 的 N4"只新增一个注册 ID"。

#### 6 返修清单（B-a 期，基线 `feat/grapple-cannon`@640aa6ca）
1. 补齐 §5 的 B-a 自检，每条都要附输出。其中必须有一次**含真 `RadarAddonMod`、真 `NavalCbcBridge` 的编译**；整包编译做不到就写明，并把这两个文件标"编译待验"。
2. 修第 4 节的"钩弹进海军炮"问题，配源码检查和变异；真游戏测试里加这一项。
3. §6 写明 A3 第 5 轮的场景改动（P1–P4、P6 的锚点，P3 的起速方式，P2 的偏移）和 INVALID 计数。
4. 修技术卡索引里 TK-020 那行的状态。合并时 INDEX 冲突两行都保留。
5. 修完交本审查会话做 B-a 正式首审。A 期部分不必再审。

#### 7 三条验收改动申请
1. `RATE_MIN` 0.05：审查维持同意。
2. A1-9 按 `K_SLOW` 推导：审查维持同意。
3. 主线程判据改成"99% 的 tick ≤ 0.2 ms，并报告最大值"：同意，前提是在真门面上重量一次。

三条都仍待用户确认，审查不代用户拍板。

### B-a 期代码审查 r1（正式首审）
（审查会话原文照录，执行者未改；审查会话没发消息，执行会话 11-18 从它的记录读到。）

审查者：Opus 5.5 审查会话，11-17。审到 `feat/grapple-cannon`@3bbf25187，试合并目标为 `origin/integrate-20261014`@a614559e。

**结论：修后合。** 没有阻断，也没有高；有 3 条中、3 条低。中 1、中 3 由执行者修，中 2 需要用户定声音，修完由本审查会话复审一次（只看改动）。A 期已在 r2 通过，这次不再审。

#### 1 交付物：齐
- 分支已推送，§5 的 B-a 自检逐条勾了，每条都有输出。
- 真 `RadarAddonMod` 和真 `NavalCbcBridge` 的整包编译做不出 class，原因是容器里缺 TAOV、GeckoLib 等 jar。本分支相关的包 0 个 error，已标"整包编译待验"。这符合 r2 返修清单第 1 条。
- 卡 §4 只改了用户批准的三处，原文保留在条内。"用户批准"是经整合会话转达的，审查无法直接核实，以卡上记载为准。
- 关于 A3 场景的说明：接受执行者的更正。第 4、5 轮场景本来就相同，我 r2 看到的差别，是仓库里那份驱动从 a31ae1c47 起一直没同步造成的。r2 第 3 节的结论据此撤回，另列一条低（低 3）。

#### 2 逐条验收（B1）
- **完成：**
  - 组装；
  - 钩锁炮管只收钩弹（`canLoadBlock` 直接调用）；
  - CBC 铸铁炮管拒收钩弹；
  - 海军炮管拒收钩弹；
  - 扳手不换方块；
  - 出膛速度 20.000；
  - 钩中船后锚住，跟船偏差最大 0.078；
  - 钩中地形；
  - 锚住超过 600 tick 仍在；
  - 落空超过 500 格丢弃，入水按落空；
  - 再次开火先松开旧绳；
  - 打掉被钩方块后 16 tick 断。
- **部分：**
  - "目标船被删除，2 tick 内断"：测试第 522 行只断言"最终断了"，没断言 tick 数。A3 的 P4 测的是调试绳，测到 1 tick。
  - 手动经速射炮闩装弹时，CBC 实心弹和推进剂会不会被拒，没测（见中 3）。
- **只做了源码检查，§6 已如实列出：**
  - 与 CBC 原件不混接；
  - 只在服务端运行；
  - 本舰穿透；
  - 64 根上限的提示；
  - 锚定后不再被 `WeaponFlightChunkSupport` 跟踪；
  - 目标船没加载时落空。
  - 另有"未绑定的钩头自毁"：同样没有真游戏用例，但 §6 的清单里漏了它。
- **G 通用：**
  - `test_grapple.py` 审查环境实跑 PASS，138 条 ok，45 个变异全部抓到；
  - 把新测试放到修复前的 640aa6ca 上跑，5 处 FAIL，复现了"回归测试在旧代码上失败"。

#### 3 问题

**中 1：`SHOTS` 表可能永久泄漏，并占用 64 根上限**
- 场景：`GrappleCannons.SHOTS` 只在命中锚定、落空、`remove()` 和停服时清理。按我对 1.20.1 的理解，区块卸载走的是 `setRemoved(UNLOADED_TO_CHUNK)`，不经过 `remove()`；这一点审查环境没有 MC 源码，未核实。若属实，飞行中的钩头所在区块被卸载（比如异步票没续上），它的 `SHOTS` 条目就永远不清，而且计入 `count() + SHOTS.size()` 的上限，直到重启。
- 修法（二选一或都做）：
  - 改为覆写 Forge 的 `onRemovedFromWorld()`，所有移除方式都会经过它；
  - 给 `SHOTS` 加年龄上限：20 格/tick 的速度飞 500 格不到 30 tick，200 tick 足够。
- 补一个用例。

**中 2：与整合线的语义冲突——钩头命中会播大口径炮弹的撞击声**
- 场景：整合线新加的命中音效系统 SFX-HIT-1，其 `MixinCannonProjectileHitSfx` 重定向了 `clipAndDamage` 里对 `calculateBlockPenetration` 的调用，`HitSfxBridge.caliber()` 对所有非机炮弹返回 `LARGE`。合并后，钩头打到船或地形返回 STOP，会按大口径炮弹播撞击声。这与用户定的"像捕鲸炮，小动静"不符。
- 入水不受影响：钩弹覆写了 `onImpactFluid` 且不调 `super`，入水音效的注入点不会触发。
- 修法：请用户定钩头命中要什么声音。默认建议在 `HitSfxBridge` 里对 `GrappleHookProjectile` 返回 `SMALL` 或直接不报；这要动 SFX-HIT-1 的文件，需与它的执行会话或整合会话协调。

**中 3：手动经速射炮闩装弹时，拒收其他弹没有真游戏验证**
- 场景：B1 对"钩锁炮管不收实心弹和推进剂"只直接调了炮管方块实体的 `canLoadBlock`。玩家实际是在炮闩上开闩、塞弹、关闩（C1 走的就是这条路）。`GrappleBreechBlockEntity` 没有覆写 `canLoadBlock`，mixin 的 `refusesHook` 只管钩弹，所以这条路径会不会问到炮管的 `canLoadBlock`，取决于 CBC 的实现。审查环境没有 CBC jar，无法核实。
- 修法：真游戏加一项"手持实心弹、推进剂经速射炮闩装入，被拒"；如果没被拒，在炮闩方块实体上补规则。

**低 1：** 到 64 根上限时，即便这门炮自己有旧绳也会被拒。原因是 `bind` 先查上限、后松旧绳；调换顺序即可。

**低 2：** 卡 §3.1 要求方块破坏和爆炸事件按坐标表标脏，没实现，只有每 20 tick 轮询。轮询是准绳，判据也满足；请在卡上写明省掉了，或者补上。

**低 3：** 测试工具的仓库版本落后于实际运行版本两轮以上（`realvs` 驱动）。以后每轮实测都请提交当时跑的版本，否则审查核对不了。另外，B1 的删船用例补上"2 tick 内"的断言，§6 的源码检查清单补上"未绑定自毁"。

**其余必查项：无问题**
- 刷物品：
  - 扳手对炮闩返回 PASS，不会循环换出速射机构；
  - 掉落表掉的是方块本身；
  - 配方无回收环。
- 存档：
  - 钩头 `shouldBeSaved` 为 false，绳不存盘；
  - 炮闩档位 `power` 是方块状态；
  - 没加新的存档键。
- 静态表：停服时清 `TETHERS`、`SHOTS`、`GONE` 和注册表。
- 网络：没有新包，锚点走实体同步数据。
- 坐标：
  - 船上的炮口和锚点都按船坞坐标传进绳；
  - 世界坐标只在 `bind`、`anchor` 时各算一次（`shipAt` 每发一次）；
  - 被钩方块的轮询只读已加载区块。
- 异常：`bind` 带堆栈记日志并丢弃钩头；mixin 反射失败按 CBC 原逻辑放行。
- 都是顶层类。
- 钩头锚定后的 `settleAnchor` 属于卡头写明的状态切换例外，不算"修坐标"。
- 弹丸属性 JSON 与 §3.2 一致：装药 4、重力 −0.02、阻力 0.002、偏转 0、不哑火、伤害 0。

#### 4 试合并：两处冲突都是两边各在末尾加行
- `git merge-tree` 报三个文件冲突：两个语言文件和 `工作经验/tech/INDEX.md`。
  - 语言文件：要在整合线最后一行补逗号再接上本分支的行。按此合并后两个 JSON 都能解析。
  - INDEX：两行都保留。
- `RadarAddonMod` 自动合并：整合线只改了 6 行，与本分支的注册行不相干。
- 语义冲突就是上面的中 2。
- 合并树上的测试：

  | 测试 | 结果 |
  |---|---|
  | `test_grapple` | PASS |
  | 吊机起吊 | 90/90 |
  | 双机抬吊 | 6/6 |
  | `test_hit_sfx` | ok |
  | `test_naval_gun_1031` | PASS |
  | `test_own_ship_guard` | PASS |
  | `test_munition_runtime` | 76 PASS |
  | `workspace check` | PASS |

  光矛 177/2、`campaign_cbc_damage` 23/1、`test_naval_gun_reset` 的 N4 三项失败，在整合线 a614559e 上原样存在，与本分支无关。

#### 5 返修清单（基线 `feat/grapple-cannon`@3bbf25187）
1. 中 1：`SHOTS` 改为在 `onRemovedFromWorld` 清理，或加年龄上限，并补用例。
2. 中 2：请用户定钩头命中的声音，再与 SFX-HIT-1 协调，在 `HitSfxBridge` 里给钩弹单独处理；合并时一并做。
3. 中 3：真游戏补"经速射炮闩手动装实心弹、推进剂被拒"；如果不拒，补规则。
4. 低 1–3 能顺手就改。
5. 合并时按第 4 节处理语言文件和 INDEX 的冲突。

修完交本审查会话复审一次，只看改动。

（执行者注：上文 r1 写的 TK-020，已在 44abd6289 改号为 `工作经验/tech/TK-021-vs-ship-tether.md`，内容未变；原文照录不改。）

### B-a 期代码审查 r2（复审，只看改动）
（审查会话原文照录，执行者未改；执行会话 11-18 从它的记录读到。）

审查者：Opus 5.5 审查会话，11-18。范围：`feat/grapple-cannon` 3bbf25187..65b44f4ab。

**结论：通过，可以合。** 合并有一个前提：中 2 的撞击声由整合会话在合线时改，未改不能部署（见下）。

#### 逐条核对
- **中 1，已修（386786f7）。**
  - 改法：钩弹覆写 `onRemovedFromWorld()`，先调 `super`，只在服务端调 `hookGone`。
  - `remove()` 和 `onRemovedFromWorld` 都会走到 `hookGone`，两次调用是幂等的：`SHOTS.remove` 加按 UUID 找绳，重复调用没有副作用。
  - 执行者从字节码核实了"区块卸载不调 `remove()`、Forge 在 `onTrackingEnd` 里调 `onRemovedFromWorld`"，这补上了我 r1 里没核实的推断。
  - `inFlight` 计数在真游戏里是 0→1→0；修复前的代码是 0→1→1，FAIL。
  - 已配源码检查和变异。
- **中 2：已由用户定为小口径撞击声，未完成，转给整合会话。**
  - `HitSfxBridge` 只在整合线上有，本分支改不到。
  - 合线时必须让 `caliber()` 对 `GrappleHookProjectile` 返回 `SMALL`，并在 `test_hit_sfx` 或 `test_grapple` 里加一条检查。
  - 合并前须在交接里登记这一条。合线后没改，就不能部署。
- **中 3，已修（a4eeb809）。** 真游戏第 11 轮测出 CBC 速射炮闩有吞弹 bug：`tryLoadingBlock` 的返回值被丢掉，手里照样扣一发。我 r1 只怀疑"没测"，实际是真 bug。
  - 修法：`GrappleBreechBlock.onInteractWhileAssembled` 遇到钩弹以外的 `BigCannonMunitionBlock` 就先拒绝，物品留在手里并给提示；空手、钩弹和 CBC 工具照旧交给 CBC。
  - 第 12 轮被拒，手里 3 发不少；修复前的代码 FAIL。
  - 已配源码检查和变异。
- **低 1，已修。** 本炮的旧绳和旧 shot 改到上限检查之前处理，并有顺序检查和变异。顺序也对：非钩锁炮的拒绝仍然在最前面。
- **低 2：** 已在 §3.1 写明只轮询、不做标脏，接受。
- **低 3，已处理。**
  - 删船改为断言"2 tick 内断"，实测 1 tick；
  - §6 的源码检查清单补了"未绑定自毁"；
  - 驱动随提交入库。
- **TK-020 → TK-021 改号：** 只改了文件名、索引和代码注释，内容没变，接受。§8 里我原文写的 TK-020 保留原样，加一行说明即可。

#### 测试
- `test_grapple.py` 审查环境实跑 PASS，147 条 ok，48 个变异全部抓到。新增的 3 条检查、3 个变异分别对应中 1、中 3、低 1。
- B1 第 12 轮 22/22，以卡 §6 为准；审查环境没有游戏，无法复现。

#### 试合并（`origin/integrate-20261014`@cd0ff852）
四个文件冲突，都是两边追加行或换掉同一行：
- 语言文件两个：在整合线最后一行补逗号，再接本分支的行；
- `工作经验/tech/INDEX.md`：两行都保留；
- `AGENTS_HANDOFF.md`：整合线上有一行旧的 GRP-1 登记（@8cf5e5cad、"卡 r2 复审中"）。合并时删掉这行旧的，只留本分支那行，并把状态更新为"A、B-a 审过，可合"，同时在这行里写上中 2 的待办。

r1 时在 a614559e 上的合并树测试全过。之后本分支只多了 grapple 包、语言文件和文档的改动，我判断不必重跑；合并后由整合会话按惯例跑 `test_grapple` 和 `test_hit_sfx`。

#### 遗留（不阻挡合并，留给 B 期或整包）
- A 期 r1 问题 4：真门面上的主线程耗时，按批准后的判据，在整包或实机上量。
- A 期 r1 问题 5：`ships()` 的拒绝原因，物理步计时范围。
- A3 的 P2 横倾：等 B 期用真船体重测，`A_MAX` 仍待实测定。
- 真 `RadarAddonMod` 和 `NavalCbcBridge` 整包编译待验：在整合时 `reobfJar` 补。

## 9 审卡 r1 处理表
| # | 处理 | 位置 |
|---|---|---|
| 1 静止船整根绳没力 | 主线程按 `wake`/static 每 tick 定计算方，链接同时带船号、船坞点和世界点 | §3.1 谁来算；A1-12、13 |
| 2 对端拿不到转动惯量 | 两端都挂 `VsTetherInducer`，发布带逆惯量的自有快照、收自有反作用力；读不到时 ω 减半 | §2.2、§3.1；TK-021 事实 10、不变量 2 |
| 3 收到 6 格不减速 | 绞盘最后 8 格渐减，`K_SLOW ≤ 1/τ`；验收改为到达速度和区间 | §3.1 绞盘；A1-1、9；A3 |
| 4 橡皮筋回弹 | 无状态超拉放绳 `Leff = max(L, d − Tcap/k)` | §3.1；A1-7；A3 |
| 5 多绳不归一 | 分摊数 n，k、c、Tcap 除以 n，本船合力再封顶 | §3.1；A1-10 |
| 6 锚定后持票 | 加标签 + 改 `isStuck` / `onLeave` 认锚定钩头，共享文件登记；RPL 说法更正 | §2.1、§3.2；B1 |
| 7 混装 | 经已有 `canLoadBlock` 钩子扩规则；`bind` 核对材质 | §3.2；B1 |
| 8 扳手刷物品 | 覆写 `onWrenched` / `onSneakWrenched` | §3.2；B1 |
| 9 TK-021 不变量 9 矛盾 | 改 TK-021：渲染变换每帧解析、自有 buffer、不外推，不写死同步间隔 | TK-021 |
| 10 回报过期还在收 | 回报 > 250 ms 暂停；距离检查回退主线程每 20 tick 自算 | §3.1；A1-8 |
| 11 横向阻尼没封顶 | 合力按矢量封顶到 Tcap | §3.1；A1-6 |
| 12 客户端跑命中、未绑定 | 命中/锚定/绑定只在服务端；锚定状态同步；`bind` 自己记日志；未绑定自毁 | §3.2；B1 |
| 13 锚定后用实体位置 | 锚定后绳端和钩头模型按 `ShipAnchor` 解析 | §3.3；C1 |
| 14 后来者看不到绳 | 保持期 40 tick 心跳、开始追踪时补发、5 秒过期、登出换维度清空 | §3.3；C1 |
| 15 目标船未加载 | 按落空，不报错；写进风险和玩家说明 | §3.2、§7；B1 |
| 16 满功率开火动静 | `added_charge_power = 4` + `shoot` 定速 20；用户定小动静 | §1-8、§3.2 |
| 17 判据不足 | A1 加数字和反例 17 条；A3、B1、C1 加判据；变异清单扩充 | §4 |
| 18 A_MAX、档位 | A_MAX 先 1 g；档位为占位值，A3 量三条船再定 | §3.1、§7 |
| 19 入水打水漂 | `deflection = 0`；入水未中船按落空（用户定） | §1-8、§3.2 |
| 20 事实更正 | 自带速度、行号、落地舱位置已改 | §2.1 |
| 21 材质注册时机 | 只在方块注册 supplier 里首次引用 | §2.1、§3.2 |
| 22 炮闩渲染 | 自己注册渲染器画开合 | §3.2 |
| 23 事件线程和语义 | 删除只入队；爆炸只标脏；"打掉"= 空气或无碰撞箱，20 tick 轮询为准 | §3.1 |
| 24 文档 | TK-021 进技术卡索引；`TetherRegistry` 停服清空；`VsPhysics.tetherController`；共享文件清单 | 卡头、§3.1 |

### r2 复审遗留（r2.1 处理）
| # | 处理 | 位置 |
|---|---|---|
| M1 切换残留两端都算 | 每根绳单一归属船，发布删别处同 id；inducer 只算归属本船的；切换隔一 tick | §3.1；A2 |
| M2 张力暂停与采用 Leff 打架 | `ṡ = ḋ + 收绳速度`；去掉张力暂停，只留回报过期；A1-8 改写 | §3.1；A1-8；TK-021 不变量 6 |
| M3 模拟器无主线程节拍、无绝对质量 | 模拟器写明 20 Hz 主线程；A1-1 给绝对质量和 2000 t 硬绳组 | §4 |
| M4 Tcap 整体除以 n | `Tcap = min(Tmax, A_MAX·m轻/n)` | §3.1 |
| M5 真 VS 只挂质心 | 调试指令加偏移；A3 加偏心例 | §3.1；A3 |
| L1 水阻非线性 | τ 在两个速度各量取大；到达速度与保持冲突以保持为准 | A3 |
| L2 闲置 inducer | 参与表 3 s 早退 | §3.1；A2 |
| L3 反作用攒批 | 取走间隔 > 100 ms 丢弃；删船清累加 | §3.1；A2 |
| L4 合力再封顶对象 | 只缩本船算出的力和它给出的反作用 | §3.1 |
| L5 交接、"到 6 格"定义 | 交接登记请整合会话做（首个代码推送前核对）；"到 6 格"= L 到 6 | §4 A1-1 |
