# FX-02 碰撞快照：抛射物碰撞前速度与真实命中面（Minecraft 模组玩法机制）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。
> 本卡是 Minecraft 1.20.1 Forge 模组的游戏玩法：抛射物实体碰到方块/实体时记录一份碰撞数据，供体素方块破坏任务定位中心点和方向。所有数值都是游戏平衡用的抽象值。

- 状态：**已合整合线** `integrate-20261014@1dc0e3c`（2026-10-16 Opus 合入 `8a043ef`）；Fable 代码审查通过、Astra B1 通过、B2 消费端修复（GPT 执行）经 Opus 独立复核通过；Grok 4.6 本地合测包 `d8f57ce3` **编译通过**；游戏 8①④⑤ / S1 S4 **未运行**（用户 10-16 取消船上实测）；未部署
- 来源：GPT 6 Astra 对 OP-01 的专责验收 2026-10-16（[OP-01 卡](2026-10-16-op01-backface-effect.md)第 8 段"GPT 专责验收"，阻塞 OP01-B1 / OP01-B2）。根源在 FX-01 A 的入口数据（已合 `integrate-20261014@03d7cca`），FX-01 的核心阶段和 OP-01 的背面阶段都要用，所以单独开卡，OP-01 叠在本卡之后合
- 执行：Claude Opus 5.5 / 最高（写代码 + 纯函数/任务级测试，同 FX-01 分工）；编译与游戏实测：Grok 4.6 / xhigh；允许替代：无
- 准入：执行者能推送 GitHub、能跑 `tools/ai/test_weapon_destruction.py`；编译者能在 `D:/5` `compileJava --offline` 并进复制实例
- 审查：审卡 Claude Fable 5.1 / 最高；代码审查 Claude Fable 5.1 / 最高（A 档：`destruction` 包、TK-001、新 Mixin）；专责验收：GPT 6 Astra（只核入射方向和命中面两项，不定 power 数值）；都不是执行会话
- 基线：`integrate-20261014@03d7cca`｜分支名：`fx02-impact-snapshot`
- 部署：本卡不部署；审查与专责验收通过后合整合线，随下一次部署（Grok 4.6）
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（事件中心点一律经 `BlastWorldPoint.worldOrNull`；船坞坐标 ~2.8e7；整格计剂量）
- 不许碰：抛射物的飞行/追踪逻辑；`AgmVsBlastHelper.coneBlast` 使用的锥形方向；贯通阶段（`penetration`）沿用的方向；power 数值；`BackfaceEffect` 及 OP-01 的任何文件；`MunitionNetwork` 协议；CBC/TAOV 自有抛射物（走 `mixin/cbc/*`，本卡不管）

## 1 目标与玩家可见结果
抛射物碰到东西那一刻，把**碰撞前的世界速度**和**真实命中点、命中面**存下来，方块破坏任务优先用它：
- 核心阶段往回量"前方方块层"时，沿抛射物真实飞来的方向，而不是"朝目标船中心"或被父类改写后的速度；
- 事件中心点放在真实被击面外 0.25 格（沿面法线），斜向擦过时不再算成从侧面进入。

玩家看到的是：低角度擦过船体侧面、斜落到甲板、高速斜射时，破坏出现在真正被碰到的那一面，往里的方向对。没有碰撞快照的情况（非接触触发、定时触发、钻入后延迟触发）行为不变。

## 2 已证事实（基线 `integrate-20261014@03d7cca`）
- **破坏入口**：`destruction/WeaponDestruction.submitChecked`（约 `:56-86`）：先 `ImpactPoint.refine` 改中心点；有船就把方向转世界、中心点转世界；然后 `source!=null` 时取 `source.getDeltaMovement()`，**只在传入方向为空时**用它填 `direction`，并据此算贯通预算。`DestructionRequest` 只有一个 `direction` 字段，同时给锥形方向、贯通阶段、核心阶段（`DestructionJob.core()` 里 `request.direction()`）三处用。
- **`Agm2tanshe` 实体的方向不是飞行方向**：`bread/procedures/Agm2explodeProcedure.java` 的 `resolveJetDirection` 优先用 `target_ship` 船中心 − 中心点，再经 `AgmVsBlastHelper.coneBlast` 显式传入方向，真实速度不会覆盖它（Astra 4-1）。该实体默认 power 14，已过 OP-01 的 13 门槛。
- **父类改写速度**：bread 包的抛射物多为 `AbstractArrow` 子类，`onHitEntity` / `onHitBlock` 先调 `super` 再触发破坏事件（例：`bread/entity/Agm2tansheEntity.java:69-77`，同类共 64 个文件覆写这两个方法）。Forge 1.20.1 的 `AbstractArrow.onHitEntity` 在目标拒绝受伤时把速度 ×(−0.1)；`onHitBlock` 把速度改成 `hit.location − position` 并后退 0.05（Astra 4-2/4-3，已对 mapped sources 核对）。触发时读到的 `getDeltaMovement()` 不是碰撞前速度。
- **命中面靠猜**：`destruction/ImpactPoint.refine` 只处理整数角中心点，拿**实体当前位置 → 方块中心**这条线交方块（`ImpactGeometry.entry`），不是实际运动段；STANDOFF 0.25 沿这条猜测线退，不是沿面法线。Astra 复现：格 (0,0,0)、上一位置 (−2,2,.5)、速度 (3,−1.1,0)，真实从顶面 (.72727,1,.5) 进入，`entry` 却给出 (−.214373,.928624,.5)，在左面外。
- **runtime 路径**：`munition/runtime/MunitionRuntime.java` 终端提交（约 `:385-395`）先 `RepresentationAdapter.apply`（把 `state.velocity/20` 写回实体，方向不变），再 `definition.impact().commit(...)`。此时 `r.contact` 有 `from/to` 世界扫掠段和 `WorldShipRayHit(location, kind, shipId, blockPos)`；**`WorldShipRayHit` 没有命中面**（`toBlockHit()` 固定写 `Direction.UP`）。
- 已有 Mixin 都在 `mixin/` 包、注册在 `mixins.radaraddon.json`；还没有对原版 `Projectile` 的 Mixin。

## 3 设计（定死）

### A 快照数据（新顶层类，包 `com.yourname.radaraddon.destruction`）
- `ImpactSnapshot`（record）：`Vec3 velocity`（碰撞前世界速度，格/拍）、`@Nullable Vec3 hit`（命中点，**与 `blockPos` 同一坐标系**）、`@Nullable Direction face`（命中面，与 `blockPos` 同一坐标系）、`@Nullable BlockPos blockPos`、`long tick`。
- `ImpactSnapshotStore<K>`：纯泛型存取（无 MC 依赖，方便测试）：`put(K, ImpactSnapshot)`、`take(K, long now)`（取出即删；`now − tick > 2` 视为过期返回 null）、`clear()`。
- `ImpactSnapshots`：服务端单例 `ImpactSnapshotStore<Entity>`，底层 `WeakHashMap`，只在服务端主线程读写；停服 / 换存档时 `clear()`。**不写实体 NBT、不进存档。**

### B 采集点（两处，只采集，不改原有行为）
1. **原版抛射物**：新 Mixin `mixin/MixinProjectileImpactSnapshot`，`@Inject(method = onHit(HitResult), at = HEAD)` 注入 `net.minecraft.world.entity.projectile.Projectile`。只在服务端、且 `this` 的类名以 `com.yourname.radaraddon.` 开头时执行（其他模组的抛射物一律不管）。此刻 `getDeltaMovement()` 还没被父类改：
   - `BlockHitResult`：记 `velocity`、`hit=getLocation()`、`face=getDirection()`、`blockPos=getBlockPos()`；
   - `EntityHitResult`：记 `velocity`、`hit=getLocation()`，`face`/`blockPos` 为 null；
   - `MISS` 不记。
   - **坐标系由执行者实测确认**（VS 替换 clip 后，`location` 和 `blockPos` 可能一个世界、一个船坞）：写进第 6 段。代码里统一成"`hit`、`face` 与 `blockPos` 同一坐标系"再存；做不到就只存 `velocity`，`hit/face` 置 null。
2. **runtime 抛射物**：`MunitionRuntime` 终端提交里，在 `RepresentationAdapter.apply` **之前**，`r.contact != null && !r.contact.hit().miss()` 时，用 `state.velocity/20` 作 `velocity`，命中面用新纯函数 `ImpactGeometry.segmentEntry(from, to, bx, by, bz)` 求（见 C）：船上命中先把 `from/to` 经 `VsPhysics.pointToLocal(ship, …, false)` 转进船坐标再求，`blockPos` 用 `WorldShipRayHit.blockPos()`。求不出（段不穿过该格）就只存 `velocity`。存到 `r.representation` 这个实体名下。

### C 纯几何（`ImpactGeometry` 新增，旧 `entry` 保留不动作兜底）
- `static ImpactFace segmentEntry(Vec3 from, Vec3 to, int bx, int by, int bz)`：运动段与单位方块的第一个交点和进入面（slab 法）；段起点已在格内或段不交格返回 null。`ImpactFace(Vec3 point, Direction face)` 为同包新顶层 record（纯测试里 `Direction` 用桩）。
- `static Vec3 standoff(Vec3 point, Direction face)`：`point + 面法线 × STANDOFF`。**STANDOFF 定义为沿面法线 0.25**（与 OP-01 层数表"法向入射、面外 0.25"一致），写进类注释。

### D 入口消费（`WeaponDestruction.submitChecked`）
- 开头 `ImpactSnapshot snap = source == null ? null : ImpactSnapshots.take(source, level.getGameTime())`。
- **入射方向 `incident`**（新纯函数 `ImpactIncident.resolve(snap, currentDelta)`，同包顶层类）：快照有效且 `velocity` 长度² > 1e-6 → 用它；否则 `currentDelta` 长度² > 1e-6 → 用 `currentDelta`（没发生碰撞时速度没被父类改过）；都没有 → null。归一化后，有船时与 `direction` 一样转世界。（Fable 代码审查裁定 10-16：抛射物速度本来就是世界系，**只在抛射物自己位于某船船坞内时**才转世界，不按被击船转；实现 `worldVector` 正确，本句以此为准。）
- **中心点**（新纯函数 `ImpactIncident.center(snap, submitted)`）：快照有 `hit` 和 `face`，且 `hit` 与传入中心点相距 ≤ 2 格（同一坐标系下比较，防止把快照套到子事件/别处的事件上）→ 中心点 = `standoff(hit, face)`，**跳过 `ImpactPoint.refine`**；否则照旧走 `ImpactPoint.refine`。之后的"有船转世界"不变（TK-001）。
- `direction` 的填法改一处：原来"传入方向为空时用 `getDeltaMovement()` 归一化"，改成用 `incident`（修掉被父类改写的情况）。**传入方向非空时 `direction` 不变**（锥形方向、贯通阶段语义都不动）。
- `DestructionRequest` 新增字段 `@Nullable Vec3 incident`（世界坐标，单位向量）；`DestructionJob` 存读档加键 `incident`（旧档没有这个键 → null）。
- `DestructionJob.core()` 的前方方块层方向改为：`incident` 非 null 用它；否则沿用现有"朝碰撞点往回看"的兜底（**不再拿 `request.direction()` 当入射方向**）。

### E OP-01 的衔接（本卡不改 OP-01 文件）
- 本卡合入后，OP-01 执行者把背面阶段的入射方向改读 `request.incident()`，为 null 时不触发并在日志写原因；这一步在 OP-01 分支上做，按 OP-01 卡的审查流程走。本卡第 6 段写明 `incident()` 的语义，供 OP-01 引用。

### 明确不做
- 不改 `direction` 在锥形方向和贯通阶段上的语义；要不要让贯通阶段也改用 `incident`，写第 7 段，另议。
- 不给没有碰撞的事件（非接触触发、定时触发、钻入后延迟触发、子事件）编造命中面。钻入型抛射物首次 `onHit` 的快照会在 2 拍后过期，不会被延迟触发误用。
- 不改 64 个抛射物类，只靠 Mixin 和 runtime 两个采集点。
- 不碰 CBC/TAOV 自有抛射物。

## 4 验收（不许删改；要改先在卡上申请）
测试一律编译真实生产类（沿用 `test_weapon_destruction.py` 的桩做法）；标"演示"的交付时贴旧代码或改坏后失败的输出。
1. **斜向擦过**（**演示**）：`ImpactGeometry.segmentEntry((-2,2,.5), (1,0.9,.5), 0,0,0)` → 面 = UP、点 ≈ (.72727,1,.5)（误差 ≤1e-6）；`standoff` → (.72727,1.25,.5)。同一输入用旧 `entry` 得到左面外的点（贴出来作对照）。再加：正对面垂直命中、棱边/角点（取先进入的面，平局按 x→y→z 固定顺序，写进注释）、段起点在格内 → null、段不交格 → null。
2. **入射方向选择**（**演示**）：`ImpactIncident.resolve`：
   - 快照速度 (3,−1.1,0)、当前速度被父类改成 (−.3,.11,0) → 结果沿 (3,−1.1,0)；
   - 快照过期（`now − tick = 3`）→ 用当前速度；
   - 快照速度近零但当前速度有效 → 用当前速度；两者都近零 → null。
   - 演示：把实现改成"总用当前速度"后第一条失败。
3. **锥形方向 ≠ 飞行方向**（任务级）：构造一个 `DestructionRequest`，`direction` = 朝船心 (0,0,1)，`incident` = 真实飞行方向 (1,0,0)，四层 T=9 方块沿 x 排列：核心阶段的打通层按 x 方向数（与 FX-01 A 已有的"p18、T=9 轴上 x=0..2 打通、x=3 否"一致），沿 z 方向不打通。旧逻辑（用 `direction`）对照失败，贴输出。
4. **中心点选择**：`ImpactIncident.center`：快照 `hit` 距传入点 ≤2 → `standoff` 结果；>2 → 返回 null（交给旧 `refine`）；`face` 为 null → null。
5. **存读档**：带 `incident` 的任务存读后 `incident` 相同；旧档（无 `incident` 键）读入为 null，核心阶段走兜底，且 FX-01 A 的全部既有断言照过。
6. **快照存取**：`ImpactSnapshotStore` 取出即删、过期返回 null、`clear()` 后为空。
7. **原有测试**：`test_weapon_destruction.py`（基线 3186）、`test_destruction_drops.py`、`test_munition_runtime.py`、`test_munition_registry.py`、`test_munition_farflight_runtime.py` 全过，报通过数。
8. **游戏内**（复制实例，Grok 4.6 实测；Astra 看 ①②③ 的日志）：
   - ① `Agm2tanshe` 实体低角度擦过一艘船的侧面：`[weapon-destruction]` 行里中心点在侧面外、核心阶段沿飞行方向进入侧面，不是朝船中心；
   - ② `Bombtanshe` 实体（power 18）以约 45° 斜落到甲板：破坏在甲板面，不在侧面；
   - ③ 创造模式玩家贴墙站，让一个先 `super.onHitEntity` 的抛射物（如 `Agm2tanshe`）碰到他：破坏任务往墙的方向找方块层，不是往反方向；
   - ④ 船以 ≥10 m/s 航行时被碰到：破坏在被碰的那面（TK-001 回归）；
   - ⑤ 非接触触发的抛射物：行为与基线一致。
9. 编译：`compileJava --offline` 末几行；对整合线 `merge-tree` 无冲突；与 `op01-backface` 试合后列出冲突文件（供 OP-01 后续调整）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`fx02-impact-snapshot@c607866`（从 `integrate-20261014@b581de5` 拉出，含 K3；卡写基线 `03d7cca` 是它的祖先）
- [ ] 编译通过——待 Grok 4.6（本机无 Forge 依赖）
- [x] 相关测试全跑：`test_weapon_destruction.py` PASS 3210（基线 3186 + 24）；`test_destruction_drops.py` 6；`test_munition_runtime.py` 70；`test_munition_registry.py` 65；`test_munition_farflight_runtime.py` 17；`test_munition_spatial_index.py` 170038；`test_eo_weapons.py` 72+4（与基线同）；`test_ship_damage.py` 源码契约 ok（Java 段要 Windows JDK）
- [x] 回归在旧代码/改坏后失败（第 6 段）
- [x] 无吞异常；`ImpactSnapshots` 在 `ServerStoppedEvent` 清空；存储是 `WeakHashMap`，不写 NBT
- [x] 协议 / 注册 ID：未改；存档键：`DestructionJob` 新增 `incident`（`incidentX/Y/Z`），旧档无此键读为 null，核心阶段走"朝碰撞点往回看"兜底
- [x] 与整合线：`merge-tree` 无冲突（基于其头）
- [x] TK-001：中心点仍经 `worldCenter`→`BlastWorldPoint.worldOrNull`；快照中心点在快照坐标系，交给原有"有船转世界"
- [x] Mixin 只对类名以 `com.yourname.radaraddon.` 开头的抛射物生效；runtime 托管的弹跳过（由 runtime 采集）

## 6 结果（执行者填）
**2026-10-16 Opus 5.5：代码 `fx02-impact-snapshot@c607866`。编译通过=待 Grok；运行已验=无；运行待验=第 4 段 8 ①–⑤。**

**新增**（`destruction` 包，均顶层类）：`ImpactSnapshot`（record，`MAX_AGE=2`）、`ImpactSnapshotStore<K>`（纯存取）、`ImpactFace`（record）、`ImpactIncident`（`resolve`/`center` 纯函数）、`ImpactSnapshots`（服务端采集与取用，`@Mod.EventBusSubscriber` 停服清空）；`mixin/MixinProjectileImpactSnapshot`（注册在 `mixins.radaraddon.json` 公共段）。`ImpactGeometry` 新增 `segmentEntry`、`standoff`，旧 `entry` 不动。

**采集点**
- B1 Mixin：`Projectile`，`method={"onHit","m_6532_"}`、`at=HEAD`、`remap=false, require=0`（照 `MixinAbstractArrowMunitionLife`）。只服务端、只本模组类名、跳过 runtime 托管实体。方块命中：`from=position()`、`to=position()+getDeltaMovement()`（HEAD 时都是碰撞前值），`blockPos` 在船上（`VsPhysics.shipAt`）就把两点 `pointToLocal` 进船坞再 `segmentEntry`——**按 Fable 审卡第 1 条，船命中不信 `BlockHitResult.getDirection()`**；地形命中 `segmentEntry` 求不出时退回原版 `getLocation()/getDirection()`（地形 clip 与方块同一坐标系）。实体命中只记速度与命中点、无面。
- B2 runtime：**真实终端提交点 `MunitionRuntime.commitImpact` 的 `r.committing=true` 之后、`RepresentationAdapter.apply` 之前**（合并后约 `:386-392`；卡上写的 `:385-395` 段落不存在，按 Fable 第 2 条重定位）。速度 = `state.velocity/20`；有 `r.contact` 且非 MISS 时用 `from/to` 与 `WorldShipRayHit.blockPos()`（SHIP 命中 `blockPos` 是船坞、`location` 是世界，所以同样把段转进 `blockPos` 的坐标系求面）；实体命中（`contact==null`）只记速度——这是对卡的小扩展：runtime 实体命中回调里会调 `onHitEntity`，拒伤时父类同样反向，速度快照照样有用。runtime 的回调走 `onHitEntity`/爆炸过程，不走 `onHit`，两个采集点不会互相覆盖。

**入口消费**（`WeaponDestruction.submitChecked`）
- `take` 快照（取出即删、>2 拍过期）。中心点：快照有 `hit/face/blockPos` 时，把传入点换到快照坐标系再比距离（bread 过程传船坞整数角，`withEntityDamage`/`atStorage` 传已转好的世界点，两种都要能比）；≤2 格用 `standoff`，否则照旧 `ImpactPoint.refine`。之后"有船转世界"不变。
- `incident = ImpactIncident.resolve(snap, getDeltaMovement(), now)`，再经 `worldVector`：**与卡措辞的差异**——卡写"有船时与 `direction` 一样转世界"，但抛射物速度本来就是世界系，按命中船转会转错；实现是"只有抛射物自己在某船船坞里飞（被 VS 拖进去）时才把速度转世界"。
- `direction` 只在传入为空时用 `incident` 填（语义同原来，只是不再拿被改写的速度）；贯通预算的判断条件随之改为 `incident!=null`（原来是速度长度²>1e-6，等价）。
- `DestructionRequest` 加第 8 个字段 `incident`，保留 7 参构造（=null），只有 `submitChecked` 传值；服务里重建 request（`:149`）带上 `incident`。`DestructionJob.core()` 的前方层方向改读 `incident`，null 走原兜底。存档键 `incident`。
- `resolve` 签名比卡多一个 `now` 参数（验收 2 要判过期）。

**演示输出**
- 验收 1：`fx02 oblique: segmentEntry=UP 0.7272727272727271,1.0 old entry=-0.21437323142813602,0.9286239388568814,0.5`
- 验收 2（把 `resolve` 改成总用当前速度）：`AssertionError: fx02-2 the snapshot beats the parent-reversed velocity`
- 验收 3（核心阶段改回读 `direction`）：`fx02 cone!=flight: axis broken x0..3=false,false,false,false` → `AssertionError: fx02-3 core goes three layers deep along the flight (x), cone direction (z) ignored`；正确实现为 `true,true,true,false`。
- 演示后均已还原，最终 PASS 3210。

**测试改动说明**：FX-01 A 的 `coreJob` 夹具原来把射线方向放在 `direction`；核心阶段改读 `incident` 后，夹具同时把它作为 `incident` 传入（夹具语义就是"沿该线飞来的抛射物"），断言一条未改。`test_munition_farflight_runtime.py` 编译真实 `MunitionRuntime`，给它加了 `ImpactSnapshots` 的空桩。

**与 `op01-backface` 试合**：冲突文件 `DestructionJob.java`（存读档行）、`tools/ai/test_weapon_destruction.py`（两边都追加测试块）。已在 OP-01 分支解决并改读 `incident()`，见 OP-01 卡第 6 段（`op01-backface@0ab6611`）。

**`incident()` 语义（供 OP-01 引用）**：世界坐标单位向量 = 抛射物碰撞前的真实飞行方向；来源依次为碰撞快照速度（2 拍内）、当前速度、null。与 `direction`（锥形/贯通方向）独立，`direction` 非空时两者可以不同（例：`Agm2tanshe` 的 `direction` 指向目标船心）。

### 本会话补记（Grok 4.6 / xhigh，`fx02-impact-snapshot@a9b8cec`；上一份 `c607866` **作废**）
**编译通过；运行已验=映射 `m_6532_`、桩测 3278、地形 8② `snap=face`、8③ `snap=vel`；运行待验=8① 偏航≥45° 的船、8④ 船≥10 m/s、8⑤ 非接触。本卡不部署。不推送 integrate。**

- 工作区 `D:/5` 在 `cr-offline-20261014` 且脏，源码 `D:/5-fx02` detach `a9b8cec`。`GRADLE_USER_HOME=C:\Users\3k9s\.gradle`。`compileJava --offline --no-daemon --rerun-tasks`：
```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 1m 3s
1 actionable task: 1 executed
```
- **核对③ 映射**（`mcp_config/1.20.1-20230612.114412/srg_to_official_1.20.1.tsrg`）：**是 `m_6532_`**。
```
144611 net/minecraft/world/entity/projectile/Projectile net/minecraft/world/entity/projectile/Projectile
144655 	m_6532_ (Lnet/minecraft/world/phys/HitResult;)V onHit
```
同文件还有 `m_5790_`=`onHitEntity`、`m_8060_`=`onHitBlock`。Mixin `@Inject(method={"onHit","m_6532_"}, … remap=false, require=0)` 与映射一致。
- 游戏包与 OP-01 同一次本地合测（`op01-backface@becb149` 合入 `integrate-20261014@b581de5` → `99152b4`，**不推送**）。隔离实例 `D:\5-tests\OP01-instance`，jar `early-warning-1.0.0.jar` 58555585 字节 SHA256 `998B3AEC4CA25BDF661207DADC9252495780691D860F7E1ABD5EF5119ED3BEE5`。身份：`Early Warning 1.0.0 build=99152b4d0544 dirty=false protocols main=356 eo=4 munition=7 …`。未写 EW-TEST-FX01 与三包。
- 桩测（`D:/5-op01` detach `becb149`，含本卡）：`test_weapon_destruction.py` **PASS 3278** + `PASS munition network contract: protocol 7, message 1 = BackfaceFxPacket`；drops 6；runtime 70；registry 65；farflight 17。
- 游戏内（隔离 `op01world`，竖直 >50 格 `Motion:[0,-1.5,0]`，45° `Motion:[1.5,-1.5,0]`，AGM-2 打铁傀儡）：
  - 8② 航弹 45° 斜落垫面：`snap=face`。`[weapon-destruction] blast e8b9a230 at 297.8 83.1 250.5 power=18.0 rays=1536 jet=0 ships=[] dropped=[] dosed=241 shipDosed=0 filtered=0 stale=181 broken=181 shipBroken=0 peak=795/T9.0 sub=2 bf=4.11/0.76 inc=0.49,-0.87,0.00 snap=face ticks=4 -> ok`
  - 直接撞方块（竖直垫）：`snap=face`，`inc=0.00,-1.00,0.00`（与召唤 `Motion 0,-1.5,0` 同向）。`[weapon-destruction] blast fee12c37 at 250.5 84.3 250.5 power=18.0 rays=1536 jet=0 ships=[] dropped=[] dosed=1114 shipDosed=0 filtered=0 stale=851 broken=851 shipBroken=0 peak=817/T9.0 sub=12 bf=2.70/0.50 inc=0.00,-1.00,0.00 snap=face ticks=14 -> ok`
  - 8③ AGM-2 打实体：`snap=vel`。`[weapon-destruction] blast 6db81a30 at 345.9 76.9 250.5 power=14.0 rays=1536 jet=60 ships=[] dropped=[] dosed=10 shipDosed=0 filtered=0 stale=5 broken=5 shipBroken=0 peak=228/T11.0 sub=0 bf=1.26/0.30 inc=1.00,-0.02,0.00 snap=vel ticks=2 -> ok`
  - 45° 的 `inc=0.49,-0.87,0.00` 不是召唤瞬间归一化的 `(0.71,-0.71,0)`：快照取的是**碰撞前**速度，下落中重力把竖向分量加大。竖直发 `inc=0.00,-1.00,0.00` 仍与召唤同向。
  - 8① 偏航≥45° 的船、8④ 船≥10 m/s、8⑤ 非接触：本轮未运行（等 TEST-01/02）。

### 2026-10-16 Grok 4.6 本地合测包（用户取消船上实测）
**编译通过；运行已验=无新游戏证据；运行待验=8①④⑤（S1/S4）。不部署。不推送 `test-ship-20261016`。**

- 本地分支 `test-ship-20261016` HEAD `d8f57ce30a97`（不推送）：`origin/integrate-20261014@70621cc` ← `origin/op01-backface@77b52d1`（已含 `fx02-impact-snapshot@f64df87`）← `origin/fx03-legacy-occlusion@c927c10`。测试-only 提交：FX-03 夹具 `fromRuntime` 改为 `putRuntime` + `RuntimeImpactFreeze.freeze`，并把该类加入编译列表。
- 桩测：`test_weapon_destruction.py` **PASS 3285** + `PASS munition network contract: protocol 7, message 1 = BackfaceFxPacket`；`test_munition_farflight_runtime.py` **PASS 22**；`test_legacy_blast_shield.py` **PASS 83**（demo 按预期失败 full-wall）；`test_ship_damage.py` checks 31 + source ok；`python tools/ai/workspace.py check` PASS。
- `reobfJar --offline` + `sealCores`：BUILD SUCCESSFUL 2m 31s。封存工具指纹与本分支 `SealLoad.KEY` `555c3802` 一致（未改源码 KEY）。产物 `early-warning-1.0.0.jar` 58611162 字节 SHA256 `704483096CAFAC7C9BFA607E8550D9DB3B537385C60DAC789022BBC206D58D6A`。身份：`Early Warning 1.0.0 build=d8f57ce30a97 dirty=false protocols main=356 eo=4 munition=7 …`
- 隔离实例 `D:\5-tests\SHIP-20261016` 已装该 jar。未写三包、未写 EW-TEST-FX01。
- S1（8① 偏航船侧面）/ S2（8③ 创造贴墙）/ S4（8⑤ 非接触）：**未运行**。原因：用户 2026-10-16 14:48「不用测了直接过」。无新 `[weapon-destruction]` 行，不把取消写成 PASS。

## 7 风险与未知
- VS 替换 clip 后 `BlockHitResult` 的 `location`/`blockPos` 坐标系（世界还是船坞）未证，第 3 段 B1 要求执行者实测；搞不清时只存速度，命中面退回旧兜底。
- 贯通阶段（`penetration`）现在沿 `direction`；对 `Agm2tanshe` 来说是朝船心而不是飞行方向。要不要改用 `incident` 是玩法问题，交用户和 Astra 另议，本卡不动。
- `onHit` 在 Forge 的 `ProjectileImpactEvent` 被取消时不会调用，此时没有快照，走兜底，可接受。
- 采集点只在服务端主线程；runtime 终端提交在服务端 tick 内（`commitImpact`），没发现异步提交路径。
- 快照"取出即删"：同一实体一次撞击若提交多个破坏事件（主爆 + 子事件），只有第一个拿到快照，后面的回到当前速度/旧 `refine`。子事件有自己的中心点，通常不受影响；若实测发现主爆不是第一个提交，再改成同拍内可重复读。
- 船以 ≥10 m/s 航行时，`incident` 是世界速度而非相对船的入射，差几度（审卡非阻塞意见），不做。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-16 Fable 5.1 / 最高：通过，可开工**（作者改四处文字，不复审）。事实核对（`03d7cca`）：
- `WeaponDestruction.submitChecked :56-86`：先 `ImpactPoint.refine`，有船转世界，`source!=null` 时只在传入方向为空才用 `getDeltaMovement()` 填 `direction` ✓；`DestructionRequest` 只有一个 `direction` 字段，锥形/贯通/核心三处共用 ✓（新增 `incident` 会动 10 处构造，含测试）。
- `Agm2explodeProcedure :54,:65,:81-93`：`resolveJetDirection` 先取 `target_ship` 船心方向，经 `AgmVsBlastHelper.coneBlast :37-45` 显式传给 `WeaponDestruction.directed` ✓；无目标船时回落到 `getDeltaMovement()`（已被父类改写）——这是锥形方向语义，本卡不碰，记第 7 段交 Astra。
- `Agm2tansheEntity :68-77` 先 `super` 再炸 ✓；覆写 `onHitBlock/onHitEntity` 的 bread 实体是 **59** 个（卡写 64），**没有**实体直接覆写 `onHit(HitResult)`，所以 `Projectile.onHit` HEAD 注入对所有 bread 抛射物都在父类改写之前生效 ✓。1.20.1 `AbstractArrow.onHitEntity` 拒伤后 `scale(-0.1)`、`onHitBlock` 把速度改成 `location−position` 并后退 0.05，与卡一致。
- `ImpactPoint :23,:27` 用实体当前位置连格心 ✓；Astra 反例我复算：`entry` 给 (−.2144,.9286,.5)（左面外），运动段真进入点 (.7273,1,.5) 在顶面 ✓。
- `WorldShipRayHit.toBlockHit()` 固定 `Direction.UP`（`:23`）✓；没有对 `Projectile` 的 Mixin，`MixinAbstractArrowMunitionLife` 只注入 `setPos/lerpTo/shoot/tick/tickDespawn`，runtime 接管的弹会在 `tick` HEAD 被取消，不会走原版 `onHit`——所以 B2 是它们唯一的采集点 ✓。
- 0.25 沿**面法线**与 OP-01 层数表（法向入射、面外 0.25、层心 0.75/1.75…）一致；斜向时中心点沿面平移到真实进入点，层距不变。空爆/延迟内爆/钻地/格内碰撞四种都写死了（无快照或 2 拍过期走旧兜底；段起点在格内 `segmentEntry` 为 null、中心退回 `refine` 的格心）。验收 1/2/3 覆盖 Astra 的三个回归与斜向反例。不许碰清单完整。
四处改：
1. **B1 船命中的 `face` 不要信 `BlockHitResult.getDirection()`**：VS 替换 clip 后 `location` 是世界、`blockPos` 是船坞、`face` 是哪个坐标系无法从本仓库核实。改为与 B2 同一条路：`from=position()`、`to=position()+getDeltaMovement()`（HEAD 时都还是碰撞前值），有船就 `pointToLocal` 转进 `blockPos` 的坐标系，`segmentEntry(from,to,blockPos)` 求点和面；地形命中可直接用 `getDirection()`，但也建议走同一函数做对照。这样一套几何、一种坐标系，第 7 段第 1 条风险自然消掉。
2. **B2 行号核不上**：`03d7cca` 的 `MunitionRuntime` 里 `RepresentationAdapter.apply` 在 `:139/:185/:345`，`commitImpact` 从 `:340` 起，没有"`:385-395` 先 apply 再 commit"这一段。执行者开工时定位真实的终端提交点，采集放在该路径的 `apply` 之前，行号写进第 6 段。
3. **新 Mixin 照现有写法**：`method={"onHit","m_6532_"}`（SRG 名执行者用映射核）、`remap=false, require=0`，和 `MixinAbstractArrowMunitionLife` 一致；注册进 `mixins.radaraddon.json`；类名过滤 `com.yourname.radaraddon.` 保留。
4. 第 2 段数字 64 → 59。
非阻塞：船以 ≥10 m/s 航行时，世界速度与"相对船的入射"差几度，核心阶段的前方层用世界速度可接受；要精确可减去 `VS2ReflectionHelper.getPointWorldVelocity`，记第 7 段不做。`incident` 走 `BlastWorldPoint.worldOrNull` 之后的世界系，TK-001 不变量保住。

**代码审查 2026-10-16 Fable 5.1 / 最高（`fx02-impact-snapshot@c607866`，基于 `b581de5`；A 档：destruction 包、TK-001、新 Mixin）：修后合，待编译。合前必改 2 处、核对 1 处。**

本机复跑（Linux JDK 21）：`test_weapon_destruction.py` PASS 3210、`test_destruction_drops.py` 6、`test_munition_runtime.py` 70、`test_munition_registry.py` 65、`test_munition_farflight_runtime.py` 17，与第 5 段一致；演示 3 我自己复现：核心阶段改回读 `direction` → `axis broken x0..3=false,false,false,false` → `AssertionError: fx02-3 …`，还原后全过。

**合前必改 ①（阻断）：快照中心点换到船坞系后，`direction` 被当成船坐标二次旋转。** 路径：`Agm2tansheEntity.onHitBlock :75-77` 传的是 `getX/Y/Z()`（**世界**实体位置），`Agm2explodeProcedure :58` 的 `jetDir = 船心世界位置 − origin`（世界向量）→ `coneBlast :45` → `directed` → `submitChecked`。改前：世界中心点经 `ImpactPoint.refine` 不动（非整数角 `:19`），`shipAt(世界点)` 为 null，`direction` 不转。改后：船上方块命中有快照 → `snapshotCenter :96-103` 把世界 `submitted` 转进船坞比距离（弹体位置离命中面 ≤ 弹速，通常 ≤2），返回**船坞系**的 `standoff` → `:63-68` 的 `ship!=null` 分支把世界系的 `direction` 再过一次 `directionToWorld(ship, …)`（`VsPhysics :107-113` 是船变换的旋转+缩放）。船只要有偏航/横滚，锥形方向与 FX-01 射流方向就转错——正是验收 8 ① 的场景。**改法**：`snapshotCenter` 返回与传入点同一坐标系的点——转进船坞比完距离后，若传入点原是世界点，用 `VsPhysics.pointToWorld(ship, c, false)` 转回（null → 返回 null 走旧 `refine`）；传入点本是船坞整数角的照旧返回船坞点。这样 `:63` 的分支只在原来会进的情况进，TK-001 不受影响（`pointToWorld(…,false)` 就是 `worldOrNull` 的第一条路）。验收 8 ① 请在**偏航 ≥45° 的船**上做，用 ② 加的字段核方向。

**合前必改 ②（可核性）：`[weapon-destruction]` 行加 `inc=x,y,z` 与 `snap=face|vel|none`。** 验收 8 ①②③ 要 Astra 从日志判"中心点在侧面外、核心沿飞行方向、往墙的方向"，现在的 trace（`DestructionTrace :40`）只有中心点，没有方向，也看不出快照有没有生效。`inc=` 取 `request.incident()`；`snap=` 在 `submitChecked` 决定（`snapped!=null` → `face`，只拿到速度 → `vel`，无 → `none`），随 request 或 job 带到 trace。接在 `peak=… sub=…` 之后、`-> ok` 之前，不动已有字段。

**合前核对 ③：`m_6532_` 必须在构建机用映射核。** 仓库里没有 SRG 映射文件，我无法核；`remap=false, require=0` 意味着名字错了 Mixin 在 reobf 包里**静默不生效**，dev 环境却因 `onHit` 正常。Grok 4.6 在 `D:/5` 的 ForgeGradle 缓存（`mcp_config` 的 `joined.tsrg` / `srg_to_official`）grep `Projectile` 的 `onHit`，把映射行贴第 6 段；游戏实测 ③ 的 trace 必须出现 `snap=vel`（或 ①② 的 `snap=face`），这是 Mixin 在生产包生效的唯一证据。

**六个重点逐条**
1. Mixin：`@Mixin(Projectile.class)`、`{"onHit","m_6532_"}`、HEAD、`remap=false, require=0`，与 `MixinAbstractArrowMunitionLife :62-179` 同款；只服务端、只 `com.yourname.radaraddon.` 类名、`MunitionRuntime.managed` 跳过 ✓。仓库没有实体覆写 `onHit(HitResult)`，HEAD 注入先于 `AbstractArrow.onHitEntity/onHitBlock` 改速度 ✓。方块命中走 `faceOf :66-74`：`from=position()`、`to=position()+delta`（HEAD 时都是碰撞前值），`shipAt(blockPos)` 非空就 `pointToLocal(…,false)` 转进船坞再 `segmentEntry`，不信 VS 的 `getDirection()`；地形才退回原版面 ✓（审卡第 1 条落实）。实体命中只记速度 ✓。
2. runtime：`commitImpact :386-391`，`committing=true` 之后、`RepresentationAdapter.apply` 之前 ✓；速度 `state.velocity/20` 与 `RepresentationAdapter :29` 同单位 ✓；`contact.from/to` 世界扫掠、`hit().blockPos()` 船坞，同一 `faceOf` 转系 ✓；`contact==null`（实体命中）只记速度，与 Mixin 两点互不覆盖（runtime 弹的原版 `tick` 在 `MixinAbstractArrowMunitionLife` 被取消，不走 `onHit`）✓。
3. `submitChecked`：`snapshotCenter` 先换系再比距离的思路对，但返回的坐标系与传入不同 → 必改 ①。`worldVector` 裁定：**实现对、卡措辞错**，已在第 3 段 D 加注；`incident` 只在弹体自己处于船坞时转世界。`direction` 只在为空时填 `incident`、贯通预算条件等价 ✓。`DestructionRequest` 第 8 字段 + 7 参构造 ✓；`WeaponDestructionService :149` 重建带 `incident` ✓；`:66/:82` 两处 7 参构造是地形/测试事件，`incident=null` 正确。存档 `incidentX/Y/Z`（`DestructionDomain.put :25`），`load` 按 `contains("incidentX")` ✓。
4. `DestructionJob.core :164-168` 改读 `incident`，null 走"朝碰撞点往回看"兜底 ✓；`bore()` 射流仍沿 `direction`（卡定不动）✓。`coreJob` 夹具同时传 `incident=shot.normalize()`，FX-01 A 的断言一条未改，3186→3210 全是新增 ✓。
5. 第 7 段"取出即删、只有第一个事件拿到快照"：**可以接受**。同一来源的主爆 id 固定为 `sourceId:main-blast`，第二次提交会被服务按 id 拒掉（`WeaponDestructionService :110` `duplicates++`）；`submit(…, childEvent)` 现在没有调用方传非 null；`withEntityDamage` 还有 `radaraddon_destruction_living` 一次性门。所以当前每个来源本来就只有一个破坏事件会被接受，快照给它正好。
6. 验收 1–7：1 的斜向擦过、垂直、侧面、棱/角平局（`segmentEntry :51` 用 `near>enter` 严格比较，平局 x 先，注释写明）、格内/不交/短段 null、船坞量级坐标 ✓；2 的四种选择 ✓（`freshAt` 的 `now−tick≤2`，3 拍过期）；3 的 x 轴三层/第四层否 + 旧逻辑全 false ✓（"沿 z 不打通"不能单独断言——外露面规则下 z 向表面格本来就会破，x 向层数模式已经区分开，视为满足）；4 ✓；5 旧档无键读 null ✓；6 ✓；7 五个数与第 5 段一致 ✓。

**非阻塞**：`MAX_CENTER_GAP=2` 对快弹偏紧（`AbstractArrow` 命中时实体位置还在面前最多一个弹速，`atStorage` 传实体位置的炮弹会因 >2 退回旧路，无回归只是没用上），可改 `2+|velocity|`，不在本卡硬要求。`segmentEntry` 把 `enter==0`（起点恰在面上）当格内，可接受。`Agm2explodeProcedure` 无目标船时 `fallbackDir` 读已改写的速度是锥形方向语义，第 7 段已交 Astra，不在本卡。

**作者返修 2026-10-16 Opus 5.5（`fx02-impact-snapshot@a9b8cec`）**：
1. 必改①：中心点交回**与传入点同一坐标系**。纯函数 `ImpactIncident.centerFor(snap, submitted, worldEntry, toSnapshotFrame, toWorld)`：世界入口先转进快照坐标系比距离，结果再 `pointToWorld` 转回世界；船坞入口不转。`snapshotCenter` 只做 `shipAt` 判断后调它。新断言 2 条（世界入口拿回世界点、船坞入口留在船坞）；**演示**：去掉"转回世界"后 `AssertionError: fx02 review-1: world entry gets the centre back in world`。
2. 必改②：`[weapon-destruction]` 行在 `ticks=` 前加 ` inc=x,y,z`（无则 `inc=-`）与 ` snap=face|vel|none`（`face`=中心点与入射都来自快照，`vel`=只用了快照速度，`none`=无快照）。`DestructionRequest` 加第 9 字段 `snapshot`（7/8 参构造默认 `none`），存档键 `snap`（旧档读 `none`）；格式化为纯函数 `DestructionTrace.withImpact`，`line` 签名不动。新断言 3 条。
3. 核对③交 Grok：`m_6532_` 在 ForgeGradle 映射缓存里对 `Projectile.onHit` 的名字，贴第 6 段；实测 8③ 的 trace 要出现 `snap=vel`。
4. 非阻塞 `MAX_CENTER_GAP` 加弹速：不改（验收 4 写死"距传入点 >2 → null"，改要先申请改验收）。
`test_weapon_destruction.py` PASS 3215；farflight 17。对整合线 `b581de5` 无冲突。`op01-backface` 已并入（`DestructionJob` 存读档行与服务 trace 两处冲突已解），见 OP-01 卡。

**复看 2026-10-16 Fable 5.1（`a9b8cec`）：代码审查通过，待编译；核对③仍由 Grok 在构建机做。** 必改①：`ImpactIncident.centerFor :41-48` 世界入口转进快照系比距离、结果 `pointToWorld` 转回，`pointToWorld` 为 null 时整体返回 null 走旧 `refine`；船坞入口原样——`snapshotCenter :98-104` 只剩 `shipAt` 判定，`:64` 的船分支回到"只有船坞入口才进"，方向不再二次旋转 ✓。必改②：`DestructionTrace.withImpact :48-55` 插在 `ticks=` 前、`-> 结论` 仍在末尾；`snapUsed`（`face`/`vel`/`none`）随 `DestructionRequest` 第 9 字段走到 `WeaponDestructionService :397-398`，`:149` 重建带上，存档键 `snap`、旧档 `none` ✓；7/8 参构造默认 `none`，`:66/:82` 两处地形事件与测试夹具都不受影响 ✓。本机复跑：`test_weapon_destruction.py` PASS 3215（3210 + 5）、`test_munition_farflight_runtime.py` 17、`test_destruction_drops.py` 6。`MAX_CENTER_GAP` 不改：同意，理由成立。非阻塞：快照有面但距传入点 >2 时 `snapUsed` 记 `vel`，含义仍对（入射确实来自快照速度）。**合入条件**：Grok `compileJava --offline` 过 + 第 6 段贴 `m_6532_` 映射行；实测 8①（偏航 ≥45° 的船）trace 出现 `snap=face`、8③ 出现 `snap=vel`。


### GPT 专责复核（2026-10-16，`fx02-impact-snapshot@a9b8cec`）

**结论：修后合。OP01-B1 的碰撞前入射轴来源在 FX-02 输入层已修；OP01-B2 的地形斜向反例已修，但移动船延迟提交仍有一处必改，不能将 B1/B2 一并宣布全部关闭。** 本轮只审入射轴、命中面；不重审通道、不定 power，不改源码、不部署。与 Fable 已通过结论的差异是下述跨拍船变换路径，不否定其已验证的同拍路径。

**B1 入射轴：输入层通过。** `MixinProjectileImpactSnapshot.java:18-24` 在 `Projectile.onHit` HEAD 采集，先于子类调用的 `AbstractArrow.onHitEntity/onHitBlock`；`ImpactSnapshots.fromProjectile` 保存当时 delta。runtime 在 `MunitionRuntime.java:389-392`、回写实体与 legacy impact callback 之前保存 state velocity/20，父类拒伤反向或方块命中缩短 delta 不再覆盖这份值。`ImpactIncident.resolve` 优先有效快照，过期/无效才按卡回落当前速度，再无则 null；`WeaponDestruction` 单独传 incident，不覆盖非空 directed。`worldVector` 只在弹体自己处于船坞坐标时换系，不因目标是船而二次旋转。碰前瞬时世界速度可以代表本卡定义的入射轴（不等于相对移动船速度）。现有 AGM-2 船心方向与飞行方向分离的核心断言通过；临时补测“碰前速度有效、碰后 delta 为零”仍保留碰前轴。

**B2 命中面：地形/同拍有效快照通过，移动船跨拍路径修后合。** `ImpactGeometry.segmentEntry` 按运动段求进入面，standoff 沿法线 .25；原反例 from=(-2,2,.5)、v=(3,-1.1,0) 现在命中 UP，点=(.7272727,1,.5)，中心=(.7272727,1.25,.5)，旧算法的左面外结果不再使用。船域先把段换到 blockPos 的坐标系再求面，`centerFor` 保持调用者坐标系，解决 Fable 指出的世界 directed 二次旋转。格内/不交/短段返回 null；没有快照不新增假表面，仍走卡规定的旧 refine 兜底。超过 2 格距离限制也会退回旧路，因此不能声称所有高速弹入口都已保证面外 .25；此项按卡既定边界记录，不擅改验收。

**必改 FX02-ASTRA-B2 [P1]：碰撞与消费跨拍时使用了不同的船变换。**
- **文件:行：** `munition/runtime/MunitionRuntime.java:353-354,389-391`；`destruction/ImpactSnapshots.java:57-71`；`destruction/WeaponDestruction.java:98-104`。
- **触发与错误：** runtime 已在碰撞时保留 contact 的世界 from/to 与船坞 blockPos，但 eventAreaReady 不满足可以等待多拍；默认 DETONATE 不走后面的重新扫掠。直到终端提交才调用 fromRuntime，faceOf 使用此时船的新变换把旧世界段转入船坞。船移动/转动后会得到错误面或 null；null 又退回旧中心定位，未满足 OP01-B2 要求的“同一碰撞时刻变换”。快照 tick 也记为提交时刻，2 拍 TTL 检不出这段等待。
- **复现证据：** 实际 `ImpactGeometry.segmentEntry` 临时探针：碰撞时船块在世界单位格，世界段 (-2,.5,.5)→(1,.5,.5) 得 WEST；提交前船沿 +z 移动 2 格，按新变换得到本地段 (-2,.5,-1.5)→(1,.5,-1.5)，同一 blockPos 返回 null。该探针证明变换时序的几何后果；结合上面的生产调用次序定位问题，**不是已完成真实 VS 移动船实测**。
- **最小修法（交 Opus）：** 在确认碰撞的那次查询中冻结该事件的命中数据：世界入射轴、世界命中点及世界法向（或船局部命中点/法向加同一时刻不可变变换），随 pending contact 保留。提交时消费它，不用新船变换重算旧段；若实现选择重新确认碰撞，则必须把段、命中格、变换、中心和事件时间作为一组更新，不能只更新一半。等待超时的丢弃/降级语义应明确，不把旧事件重新标成刚碰撞。继续/贯通恢复飞行时清掉对应 pending 数据。
- **返修验证：** 补真实 runtime 入口测试：碰撞后 EVENT 区块暂缺，船平移/旋转，稍后提交；默认 DETONATE 和需要重新确认接触的路径分别覆盖。断言命中点/面/中心及 incident 保持所选同一时刻语义，旧实现必须失败。再做卡 8① 偏航船与 8④ 航行船实测。

**本机复跑与证据边界：** 原树 `test_weapon_destruction.py` **PASS 3215**，`test_munition_farflight_runtime.py` **PASS 17**（stubbed world/VS）。另在内存测试夹具中增加上述跨拍变换两条断言与近零碰后 delta 一条断言，实际生产几何/incident 类 **PASS 3218**，未改仓库测试或源码。这些不是 Forge 入口/真实船集成测试。另对已含 a9b8cec 的 OP-01 `becb149` 实际复跑破坏测试 **PASS 3278**，附协议契约 PASS（由该脚本一并输出，不代表重审 A 通道）；该树的背面候选与走格已读 incident、射流仍读 direction，但不能消除上述输入时序缺陷。第 6 段 Grok 的编译和隔离包运行证据作为已有证据引用，本会话没有重新编译或进游戏。

**运行结论：** Grok 已贴竖直、4 层与斜落地形 `snap=face`、AGM-2 铁傀儡 `snap=vel`。斜落的 inc=(.49,-.87,0) 是落地前受重力影响的速度，不要求等于召唤初始 45°。铁傀儡只能证明实体路径取到了快照，不能代替“拒绝受伤触发父类 ×−.1”的验证；8③ 的这一子场景仍待验。8① 偏航船、8④ 航行船、8⑤ 非接触仍运行待验，不写整卡运行通过。

**OP-01 接入 incident 后的回归清单（不重开 A 通道审查）：**
1. AGM-2 的 directed/贯通仍沿目标船心，背面选点、轴线与推力只沿 incident；覆盖两向不一致，不能只看构造器或文本搜索。
2. 真实碰撞入口分别经过实体拒伤反向、方块命中近零位移，再进入背面阶段，确认仍沿碰前轴；无有效 incident 则无背面效果并有 noincident 原因。现有纯函数/任务级断言不能替代这两条入口回归。
3. 本卡返修后，重新跑移动/偏航船与跨拍等待的背面入口，确保 .25 法向偏置、中心换系与 directed 不串用；保留 2.8e7 船坞量级、斜擦顶面、格内和高速多格边界。
4. 空爆、延迟内爆、钻地与恢复飞行，不消费过往表面快照；补一次真实非接触路径。无 incident 的旧存档不产生背面效果，新存档的 incident/快照标识重载保持一致。
5. FX-02 先返修并复核，OP-01 后合最新 FX-02；由 OP-01 执行者在最终合并树重跑破坏测试并贴通过数，再由 Grok 补上述运行项。不得沿用旧树通过数给新合并树背书。

**作者返修 FX02-ASTRA-B2（2026-10-16 Opus 5.5，`fx02-impact-snapshot@f64df87`）**：按 Astra 最小修法——**在确认碰撞的那一拍冻结命中数据，提交时只释放、不再用新船变换重算**。
- 新顶层类 `destruction/RuntimeImpactFreeze`：`freeze(level, velocity, from, to, hit, tick)` 在**当拍**把世界段转进 `blockPos` 坐标系求面（船坞系的点/面/格随船移动仍正确，中心点在提交时经当时的船变换转世界 = 那块船壳此刻的位置）；`release(frozen, currentVelocity, now, maxWait)` 是提交时交出的语义，写死三种：① 等待 ≤ `EVENT_WAIT_LIMIT_TICKS+1`（41 拍）→ 原样交出碰撞拍数据，`tick=now`、`collidedAt` 保留碰撞拍（不把旧事件改标成刚碰撞）；② 超过（引信扣住而非等区块）→ 只交冻结时的速度，**丢弃面**，不套到可能已变的船壳上；③ 没有冻结数据（读档恢复的待提交撞击）→ 只交当前速度。`ImpactSnapshot` 加 `collidedAt` 字段（5 参构造 = 同拍）与 `waited()`；trace 的 `snap=` 带等待拍数（如 `snap=face+3t`）。
- `MunitionRuntime`：`requestImpact`（所有确认撞击的汇合点，已待提交则早退）末尾冻结；非 DETONATE 的精确复查改写 `r.contact` 后**整组重冻结**（段、格、变换、时间一起更新）；`resumeAfterContact`（继续/贯通恢复飞行）与 `cleanup` 清掉；终端提交改为 `ImpactSnapshots.putRuntime(rep, RuntimeImpactFreeze.release(...))`。冻结表是实例内 `IdentityHashMap`，不进存档。
- **测试**：`test_weapon_destruction.py` PASS 3222（+7）：Astra 的移动船几何——碰撞拍冻结得局部 UP 面，船沿 z 移 2 格后按新变换重算为 null（输出 `astra-b2 moved ship: frozen=UP recomputed-at-commit=null`），`release` 交出碰撞拍数据、超时丢面、无冻结只交当前速度、实体命中/无段只交速度。`test_munition_farflight_runtime.py` PASS 22（+5）：**真实 runtime 入口**（真实 `MunitionRuntime` 飞行循环，`WorldShipRayClip.forced` 造接触，`entitiesReady=false` 卡住事件区块 3 拍）——接触当拍冻结且带扫掠段与命中、等待期间不提交不重冻结、提交只交一次且 `collidedAt` = 接触拍。**演示**：去掉 `requestImpact` 里的冻结（旧行为）→ `AssertionError: fx02 b2: snapshot frozen on the contact tick with its sweep and hit`。全部 14 个 `test_munition_*` 通过；对整合线 `70621cc`（含 VS-01、EW-10、W1）试合后 weapon_destruction 3222、farflight 22、final 52、g4_runtime 19、stress、vs_shipyard_band、drops 全过。
- **未覆盖、照实写**：现有目录里没有任何弹种用非 DETONATE 的接触处理（`MunitionDefinition.java:22` 是唯一用处），"重新确认接触"路径只能按构造保证（改写 `r.contact` 后紧跟一次 `freezeImpact`），没有 runtime 入口测试；farflight 桩的命中是地形桩，船的移动几何由前一组纯几何测试覆盖，两者合起来覆盖"时机 + 几何"，**不是真实 VS 移动船实测**——8① 偏航船、8④ 航行船仍待 Grok 实测。
- `op01-backface` 已并入（`77b52d1`），在合并后的树上 `test_weapon_destruction.py` PASS 3285。


### GPT 返修复看 FX02-ASTRA-B2（2026-10-16，`f64df87`；OP-01 合并树 `77b52d1`）

**结论：仍为修后合，FX02-ASTRA-B2 暂不关闭。冻结时机这部分已修好；剩余问题在消费端，而非要求重新实现已通过的冻结逻辑。** 本轮不改源码、不部署，未重审通道和 power。

1. **冻结时机：通过。** `MunitionRuntime.java:327-344` 的 requestImpact 对已 pending/terminated 早退，首次确认末尾 freezeImpact；精确查询有新命中时 `:380-381` 替换 contact 并重新冻结；resumeAfterContact `:418` 和 cleanup `:435` 清除。终端 `:404-406` remove 后 release，只交一次，不再调用旧 fromRuntime 重算面。这解决了上一轮指出的“提交时才求面”。但“冻结到最终爆心全链已修”还不成立，见下方消费端阻塞。

2. **release 三种语义：作为交接策略可接受，不能据此保证最终用了该面。** ≤41 拍保留冻结字段，tick 为交接拍、collidedAt 为碰撞拍，waited 与 trace +Nt 保留等待事实；这不是悄悄抹掉碰撞时间。>41 拍保留碰前速度、丢面；无冻结只交当前速度，不编造碰前面，均有明确降级。这里接受“跟随已命中船壳局部点、在提交时换成世界位置”的作者语义；它与“固定碰撞时世界点”是不同方案，需保证消费端也一致。不能再用碰撞时的旧世界点通过当前船变换去判断这个局部面是否属于本事件。

3. **测试属实，但未覆盖最后一段。** 本机原树实跑：破坏 **PASS 3222**、farflight **PASS 22**；OP-01 `77b52d1` 破坏 **PASS 3285**，脚本附协议契约 PASS。另在临时编译夹具中去掉 requestImpact 首次 freeze，亲自得到 `AssertionError: fx02 b2: snapshot frozen on the contact tick with its sweep and hit`；仓库源码未改。移动船纯几何的 frozen=UP / recomputed=null 复现；farflight 编译实际 runtime，但 RuntimeImpactFreeze/ImpactSnapshots 是记录调用时机的桩，未贯通真实 WeaponDestruction 消费。现有 `ImpactIncident.center(released, 船坞格点)` 断言避开了旧世界点进入 centerFor 的关键路径。

**剩余阻塞 FX02-ASTRA-B2 [P1]（同一问题的未完成消费端）：**
- **文件:行：** `destruction/WeaponDestruction.java:98-104` → `destruction/ImpactIncident.java:32,44-47`；调用来源 `munition/runtime/MunitionRuntime.java:408-411`、`MunitionTypes.java:35-37`。
- **具体场景：** 默认航弹记录的 r.impact 是碰撞时世界点，等待后提交仍传这个旧点；航弹爆炸入口将它传给 WeaponDestruction。冻结面虽在船局部系保留了，snapshotCenter 却用**当前船变换**将旧 submitted 世界点变成本地 compare；船在等待期间平移超过 2 格时，center 的 MAX_CENTER_GAP 判成“另一事件”，返回 null，最终回到旧 refine/旧世界点。正常航行船在 41 拍以内完全可以移动 3 格。这不是上一轮已接受的“高速弹碰撞当拍实体离面超过 2 格”边界，而是本轮新增冻结机制的消费失配。
- **本机探针：** 沿用新增测试的 shipHit、frozen、released（waited=5），把提交时船变换设为平移 3 格，调用实际 `ImpactIncident.centerFor(released, shipHit.location(), true, 当前toLocal, 当前toWorld)`；输出 `ASTRA consumer probe: released.face=UP waited=5; world-entry center after 3-block drift=null`。增加这一复现断言后 **PASS 3223**。这是实际纯函数消费路径复现，不冒称真实 VS 实机。
- **期望最小改法（Opus）：** 冻结时同时保留用于归属校验的碰撞时世界点或碰撞时本地 submitted，并把事件身份/碰撞数据一起带到消费端；校验使用同一时刻、同一坐标系。按作者选定的随船壳语义，校验通过后再把冻结的局部命中点与法向偏置转换到当前世界；不要只删除所有来源的 2 格校验或放大常量掩盖时序失配。若改为冻结世界爆心方案，也须点、面法向、校验基准统一，不混两种方案。
- **必补断言：** 世界入口→release→snapshotCenter/centerFor→最终爆心，船在允许等待内平移 3 格、旋转、船坞量级坐标均覆盖。断言结果非 null 且为选定语义下正确的面外 .25，而不只断言 release.face 非空；当前 f64df87 应在该期望断言上失败。

4. **两处缺口裁定：**
   - **非 DETONATE 路径不能免测。** “没有弹种使用”的依据不成立：`munition/runtime/MunitionTypes.java:69-75` 注册 `radaraddon:ordinance_missile`，最后参数就是 `OrdinanceContact::commit`，不等于 DETONATE 单例。`ordnance/OrdinanceContact.java:19-25` 对 AP 进入 MunitionPenetrationAdapter，其余返回 DETONATE，但两者都先走 runtime 的非单例精确复查分支。因此须补真实 runtime 重确认测试：新命中整组替换、无命中恢复飞行清除、CONTINUE/PENETRATE 后下一次碰撞不复用旧快照；这属于已存在生产路径，不是未来功能。并更正作者回复中“唯一用处/没有弹种”的事实。
   - **没有真实 VS 移动船实测，可作为运行待验保留，不能写运行通过。** 我接受用真实逻辑加受控变换桩先给代码结论，不要求审查者在本轮进游戏。但目前几何与时机两组测试之间缺真实消费衔接，且已复现上面的失配，故本轮不能借“实机留后”关闭代码阻塞。补齐消费端与非 DETONATE 回归后可再做代码复核；8① 偏航、8④ 航行、8⑤ 非接触及拒伤子场景仍按前次结论由 Grok 补运行证据。

**返修范围收口：** 保留已通过的冻结/释放逻辑，只修消费归属校验与补齐上述入口测试；FX-02 复核后再同步 OP-01，在最终合并树重跑，不能拿本轮 3285 代替下一版合并树结果。


### 用户授权 GPT 接手返修（2026-10-16；FX-02 `8a043ef9`，OP-01 `ac98b43a`）

**交付状态：源码修复与自动回归已完成，待独立复核；本会话从审查转为执行，不自签独立验收通过。未合整合线、未部署。** 用户在本会话明确要求“帮他修了”，本轮执行者由 GPT 接手，保留原验收项，不再要求 Opus 重做已完成的部分。

- 消费端：`ImpactSnapshot.contactWorld` 保存 runtime 碰撞当拍的世界命中点；`RuntimeImpactFreeze` 冻结/释放时连同局部面一起传递，超 41 拍丢面时也丢弃此锚点。`ImpactIncident.centerFor` 对 runtime 世界入口先以 **submitted 世界点对碰撞世界锚点**作原 2 格归属校验，再将冻结的局部面外 .25 点经当前船变换转世界。船移动不再让同一事件被误判为另一事件，其他来源仍沿原校验路径；5/6 参构造保留，未改网络/NBT/飞行/power。
- 新增消费回归 6 项：平移 3 格、旋转后的面法向、大坐标 2.8e7、其他事件拒收、变换失败退回、41/42 拍释放边界。都调用实际 freeze/release/centerFor 逻辑，断言最终世界爆心，未仅检查快照 face。
- 非 DETONATE 回归补齐：实际 MunitionTypes 的自定义弹药注册 + 实际 runtime tick；只用可控接触处理桩提供决策，覆盖精确复查命中点更新并重冻结、无命中恢复、CONTINUE/PENETRATE 恢复后下一次碰撞重新冻结、终端只交一次与清理。测试原 22 → **41**。这是 runtime 入口回归，不声称已经模拟真实 AP 贯穿物理。
- **纠正前作者说明：** `MunitionTypes` 已有 `OrdinanceContact::commit` 注册，非 DETONATE 分支原本就在使用；“没有弹种”的说法错误，本轮已补该分支测试。
- 实跑：FX-02 破坏 **3228**、farflight **41**、runtime **70**、registry **65**、drops **6**。合入 OP-01 `ac98b43a` 后破坏 **3291**（含协议契约 PASS）、farflight **41**。
- 反向验证：临时夹具恢复 f64df87 的旧 centerFor，新“3-block drift”断言失败；删除精确复查的 freeze，新“changed contact…new point/time”断言失败；删除恢复飞行时的清理，新“miss/continue/penetrate…previous face”断言失败。均未在仓库保留变异代码。
- 游戏证据边界保持：8① 偏航船、8④ 航行船、8⑤ 非接触及拒伤子场景仍待 Grok 实测；纯几何/边界桩不是实际 VS 运行通过。正式独立复核应沿 `WeaponDestruction.snapshotCenter` 看新锚点消费，再核上面的反例与非 DETONATE 回归。

- **本机完整编译：** FX-02 `8a043ef9` 与 OP-01 `ac98b43a` 均 `compileJava --offline --no-daemon` **BUILD SUCCESSFUL**（分别 1m27s / 1m3s，77 warnings）。新隔离目录首次未链接本地 libs，编译失败；补与既有工作树相同的 `libs → D:/5/libs` 后重跑通过，未修改依赖或关闭检查。未打包、未覆盖运行实例。

**独立复核 2026-10-16 Claude Opus 5.5（`f64df87..8a043ef`，GPT 接手的消费端返修；我不是该返修的执行者）：通过，已合 `integrate-20261014@1dc0e3c`。** `ImpactSnapshot` 加 `contactWorld`（runtime 碰撞拍的世界命中点，`RuntimeImpactFreeze.freeze` 记、`release` 在 ≤41 拍时原样带、超时与面一起丢）；`ImpactIncident.centerFor` 对 runtime 世界入口先用"提交的世界点 vs 碰撞拍世界锚点"做 2 格归属校验（同一时刻、同一坐标系），通过后把冻结的局部面外 .25 点经**当前**船变换转世界——即 Astra 要求的"随船壳"语义一致化；非 runtime 入口（`contactWorld==null`）走原路径。审查环境实跑：`test_weapon_destruction` 3228、`test_munition_farflight_runtime` 41、`test_munition_runtime` 70、`test_destruction_drops` 6；反证：把 `ImpactIncident.java` 换回 `f64df87` → `AssertionError: astra-b2 consumer: 3-block drift keeps the frozen hull face and .25 outward offset`。编译采信 GPT 本机 `compileJava --offline` BUILD SUCCESSFUL。合后整合线 stress ALL PASS。FX-03 随后合入（`5784e79`），OP-01 待改读 `incident()` 并经 Astra 复看后合。
