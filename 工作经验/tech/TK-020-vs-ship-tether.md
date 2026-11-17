# TK-020 VS 船与船（或船与地）之间的绳：拉力怎么算、在哪算、怎么画

- 状态：方法卡（钩锁炮 GRP 首用，先验，代码待写）｜首次：2026-11-17
- 关键词：钩锁炮 拖船 系留 绳 拉力 单向约束 阻尼 弹簧振荡 拉翻 穿模 两船对拉 轻的动 DeckRegistry addReaction inducer 物理子步 applyForce 100 ms 保持 inertiaMass 质心 renderTransform ShipAnchor
- 牵涉模块：`vs2/VsPhysics`、`vs2/facade/ForceBus`、`vs2/RadarShipForceInducer`、`vs2/DeckRegistry` + `VsDeckInducer`、吊机起吊（`CraneLoadStep` / `CraneRopeMath`，参照不改）、`vs2/ShipAnchor*`（TK-015）
- 相关：[TK-016](TK-016-vs-contraption-transition.md) 不变量 15–17、[TK-013 吊机](TK-013-crane-flat-rig.md) 不变量 7、[TK-015](TK-015-ship-anchored-effects.md)、[TK-017](TK-017-real-game-test-in-container.md)、LIFT 卡 `docs/ai/tasks/2026-11-03-crane-lift.md`、GAN-4 `docs/ai/tasks/2026-11-05-gan4-tandem-lift.md`

## 为什么要单独一张卡
绳的拉力是硬弹簧，每个物理子步都要按两端当下的相对位置和速度重算，主线程每 tick 算一次一定振荡。仓库里已有一份能用的做法（吊机起吊），但它的物理侧 5 个类钉了哈希，不能改，只能照着另写。

## 事实（读代码确认，2026-11-17，integrate@e3d5b6e46）
1. 单位是国际单位，1 格 = 1 m：力 N、质量 kg、速度 m/s（`crane/CraneRopeMath.java:4-5`）。
2. **主线程 `VsPhysics.applyForce` 不适合当弹簧**：
   - 只作用在质心上；
   - 先进 `RadarShipForceInducer` 的待处理表，被物理线程拷成"保持"后每个子步都施加，`HOLD_NANOS` = 100 ms 后失效（`vs2/RadarShipForceInducer.java:26-27,165-205`）；
   - 一个 tick 中途被消耗时，待处理值是被替换而不是累加（`:171-183`）；
   - 极端负载时 `PhysicsLoadGovernor` 可能整拍跳过或缩放（`vs2/facade/ForceBus.java:54-83`）。
   - 结论：主线程的力只是"约一 tick 的恒力"。
3. 两参版 `applyForce` 每次都调 `attachApplier`；在 VS 2.3 上它走 `getMethods()`，没有缓存（`ForceBus:26-45,337-380`）。要用就把 applier 缓存在字段里（`parachute/DragCanopyEntity.java:302-304`）。
4. 质量：`VsPhysics.mass()` 在 VS 2.3 上恒为 100 t（`VsPhysics.java:94-96`）。
   - 主线程用 `inertiaMass`，没有时回退 100 t；
   - 物理线程用 `VsWheelInducer.massOf(physShip, fallback)`（`vs2/VsWheelInducer.java:570-580`）。
5. 质心与点速度：
   - `worldPos` 是船坞包围盒中心，不是质心。真质心是 `pointToWorld(ship, centerOfMassInShip(ship), false)`（`VsPhysics.java:230-234`）。
   - 主线程的 `pointVelocity` 力臂也是从包围盒中心量的，船转动时略偏（`:248-250`）。
6. 物理线程 inducer 的写法（`VsCraneLoadInducer.java:31-80`、`VsWheelInducer:103-118`、`VsDeckInducer:28-75`）：
   - 挂载：`getOrCreate` → `getAttachment` / `setAttachment`。不存盘，船卸载就没了，所以主线程每 tick 都要 `getOrCreate`。
   - 主线程交给物理线程的，是不可变快照或整块替换的数组，带 `System.nanoTime()` 时间戳，存在 `ConcurrentHashMap` 或 volatile 字段里。
   - 物理线程不读世界、不打射线；`isStatic()` 时跳过；施力前检查数值有限；`applyForces` 外层包 `catch Throwable`，只记前几次。
   - 子步时长从 VS 配置读：`VsWheelInducer.physicsDt`（`:505-537`），不写死 1/60；包内可复用 `kinematics`、`invInertia`、`massOf`。
7. 两船成对的力（`vs2/DeckRegistry.java:31-68` + `VsDeckInducer:45-75`）：
   - "甲板"船的 `VsDeckInducer` 每个物理子步发布自己的刚体快照，并把攒下的反作用力取出施加；
   - 另一条船调用 `DeckRegistry.addReaction(甲板船 id, −F, 作用点)`，力矩按快照里的质心算；
   - **快照不存在时反作用力被静默丢弃**（`:38-39`）。所以只在快照新鲜时才加，并且主线程要先给对方挂好 `deckController`；
   - VS 调用各船 `applyForces` 的先后不定，反作用力可能晚一个子步；
   - `link(a, b)` 让 QoS 在 2 s 内不把任一方冻结；
   - `readBody` 不带逆惯量（`VsDeckInducer:63-75`）。
8. 吊机起吊绳（`CraneRopeMath` / `CraneLoadStep`，只参照，不改）：
   - 张力 `T = max(0, k·s + c·ṡ)`，只在伸长量 s > 0（绷紧）时有；`k = mEff·ω²`，`c = 2ζ·mEff·ω`，ω = 2π·1.2，ζ = 0.8；`mEff = mA·mB/(mA+mB)`，地面一端算无穷重。
   - 总拉力封顶，封顶时力、力矩、反作用力同比例缩放。
   - 吊钩点按年龄外推，外推最多 0.1 s。
   - 链接 3 s 过期：250 ms 会在每次卡顿时掉货（`CraneLoadRegistry:15-19`）。
   - 同一个载荷挂两根以上绳：张力相加，刚度升高 √2 倍；离线测过 8 根，60 Hz 下仍稳（GAN-4）。
9. 画线（TK-015 规则 1）：
   - 船上的点按"船号 + 船坞坐标"发（`ShipAnchorCodec`），客户端每帧用渲染变换解析；
   - 吊机吊索画法：`client/CraneCableRenderer.java:246-297`；弯垂用客户端 Verlet 链 `crane/CraneRopeSim`；
   - 在 `renderLevel` 里读渲染姿态，从方块实体渲染器画，渲染框不设上限。

## 不变量（钩锁炮及以后的系留绳都适用）
1. 绳的拉力只在**自有的物理线程 inducer** 里每个子步算并施加，主线程只登记不可变链接。不碰钉了哈希的 5 个类，也不改 `CraneRopeMath` 的常数和 `DeckRegistry` 的语义（它们喂给被钉住的吊机）。
2. 每根绳只由一端计算：钩头所在的船算；另一端是船就经 `DeckRegistry.addReaction` 给 −F，是地面就当无穷重、不给反作用力。两端在同一条船上，拒绝。
3. 只拉不推：伸长量 s ≤ 0 时张力为 0。阻尼只在绷紧时有。任何封顶都对力、力矩、反作用力同比例缩放。
4. 等效质量包含转动：`1/m_点 = 1/m + (r×n)·I⁻¹·(r×n)`，两端合成 `mEff = 1/(1/mA点 + 1/mB点)`。频率限制在 `ω·dt ≤ 0.3`（dt 用 `physicsDt`）。不含转动的话，偏心锚点在显式积分下会发散。
5. 对方的快照不新鲜、又不是静止船时，这一子步不施力（放手），绝不把船坞坐标当世界坐标。
6. 主线程的绞盘收绳在张力达到上限时暂停（看物理线程回报的张力），不让伸长量越攒越多后像橡皮筋一样弹回。
7. 每根绳每 tick 主线程不调 `shipAt`、`pointToWorld(…, false)`、不缓存 applier 的 `applyForce`；按缓存的船号 `loadedShipById` 取船。
8. 船被删除（`onShipDeleting`）、被池化复用（`onShipPooled`）、找不到时立即撤链；主线程停止发布后 3 s 过期；停服时清空。
9. 画线用渲染变换、在方块实体渲染器里画；绳长、锚点有变化才同步（收绳中约每 4 tick 一次），不在客户端外推。

## 无效试法（不得重复）
- 主线程每 tick `applyForce` 当弹簧：100 ms 保持加替换语义，力按 20 Hz 一档一档跳，两端不对称，硬绳振荡（事实 2）。
- 链接 250 ms 过期：卡顿一次就放手掉货（LIFT）。
- 力臂用 `worldPos`、质量用 `VsPhysics.mass()`：一个是包围盒中心，一个恒为 100 t（事实 4、5）。
- 只按平动质量算等效质量：偏心锚点上转动模态发散（车轮抖动经验 `工作经验/lessons/wheel-jitter.md`）。
- 嵌套伺服、松软或过期的绳步：橡皮筋式回弹（TK-016 无效试法）。

## 回归保护
（待 GRP 落地后补：离线 javac 测试，覆盖质量比 1:10 到 10:1、偏心锚点、收绳暂停、过期放手；容器真 VS 两船对拉。）

## 复发记录
（无）
