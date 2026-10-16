# FX-02 命中快照：真实入射轴与真实命中面

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：草稿（2026-10-16 Opus 写），待 Fable 审卡
- 来源：GPT 6 Astra 对 OP-01 的专责验收 2026-10-16（[OP-01 卡](2026-10-16-op01-backface-effect.md)第 8 段"GPT 专责验收"，阻塞 OP01-B1 / OP01-B2）。根源在 FX-01 A 的入口数据（已合 `integrate-20261014@03d7cca`），FX-01 的直击核心和 OP-01 的背面效果都要用，所以单独开卡，OP-01 叠在本卡之后合
- 执行：Claude Opus 5.5 / 最高（写代码 + 纯函数/任务级测试，同 FX-01 分工）；编译与游戏实测：Grok 4.6 / xhigh；允许替代：无
- 准入：执行者能推送 GitHub、能跑 `tools/ai/test_weapon_destruction.py`；编译者能在 `D:/5` `compileJava --offline` 并进复制实例
- 审查：审卡 Claude Fable 5.1 / 最高；代码审查 Claude Fable 5.1 / 最高（A 档：爆炸破坏、TK-001、新 Mixin）；专责验收：GPT 6 Astra（只核入射轴和命中面两项，不定威力数值）；都不是执行会话
- 基线：`integrate-20261014@03d7cca`｜分支名：`fx02-impact-snapshot`
- 部署：本卡不部署；审查与专责验收通过后合整合线，随下一次部署（Grok 4.6）
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（爆心一律经 `BlastWorldPoint.worldOrNull`；船坞坐标 ~2.8e7；整格计剂量）
- 不许碰：制导律、PN、攻顶/掠海参数；AGM-2 锥形定向爆炸用的方向（`AgmVsBlastHelper.coneBlast` 的 `jetDir`）；射流（`penetration`）沿用的方向；威力数值；`BackfaceEffect` 及 OP-01 的任何文件；`MunitionNetwork` 协议；CBC/TAOV 自有炮弹（它们走 `mixin/cbc/*`，本卡不管）

## 1 目标与玩家可见结果
弹体撞上东西那一刻，把**碰撞前的真实世界速度**和**真实命中点、命中面**存下来，破坏入口优先用它：
- 直击核心往里量"前方装甲"时，沿弹体真实飞来的方向，而不是"朝目标船中心"或被父类反向后的速度；
- 爆心放在真实被击面外 0.25 格（沿面法线），斜向擦角不再算成从侧面进去。

玩家看到的是：AGM-2 掠海擦舷、炸弹斜着砸甲板、火箭高速斜射，坑开在真正被打的那一面，往里打的深度方向对。没有命中快照的情况（空爆、近炸、延迟内爆、钻地后引爆）行为不变。

## 2 已证事实（基线 `integrate-20261014@03d7cca`）
- **破坏入口**：`destruction/WeaponDestruction.submitChecked`（约 `:56-86`）：先 `ImpactPoint.refine` 改爆心；有船就把方向转世界、爆心转世界；然后 `source!=null` 时取 `source.getDeltaMovement()`，**只在传入方向为空时**用它填 `direction`，并据此算射流。`DestructionRequest` 只有一个 `direction` 字段，同时给定向爆炸、射流、直击核心（`DestructionJob.core()` 里 `request.direction()`）三处用。
- **AGM-2 方向不是飞行方向**：`bread/procedures/Agm2explodeProcedure.java` 的 `resolveJetDirection` 优先用 `target_ship` 船中心 − 爆心，再经 `AgmVsBlastHelper.coneBlast` 显式传入方向，真实速度不会覆盖它（Astra 4-1）。AGM-2 默认威力 14，已经过 OP-01 的 13 门槛。
- **父类改速度**：bread 弹体多为 `AbstractArrow` 子类，`onHitEntity` / `onHitBlock` 先调 `super` 再引爆（例：`bread/entity/Agm2tansheEntity.java:69-77`，同类共 64 个文件覆写这两个方法）。Forge 1.20.1 的 `AbstractArrow.onHitEntity` 在目标拒绝受伤时把速度 ×(−0.1)；`onHitBlock` 把速度改成 `hit.location − position` 并后退 0.05（Astra 4-2/4-3，审查者已对 mapped sources 核对）。引爆时读到的 `getDeltaMovement()` 不是碰撞前速度。
- **命中面靠猜**：`destruction/ImpactPoint.refine` 只处理整数角爆心，拿**实体当前位置 → 方块中心**这条线交方块（`ImpactGeometry.entry`），不是实际运动段；STANDOFF 0.25 沿这条猜测线退，不是沿面法线。Astra 复现：格 (0,0,0)、上一位置 (−2,2,.5)、速度 (3,−1.1,0)，真实从顶面 (.72727,1,.5) 进入，`entry` 却给出 (−.214373,.928624,.5)，在左面外。
- **runtime 路径**：`munition/runtime/MunitionRuntime.java` 终端提交（约 `:385-395`）先 `RepresentationAdapter.apply`（把 `state.velocity/20` 写回实体，方向不变），再 `definition.impact().commit(...)`。此时 `r.contact` 有 `from/to` 世界扫掠段和 `WorldShipRayHit(location, kind, shipId, blockPos)`；**`WorldShipRayHit` 没有命中面**（`toBlockHit()` 固定写 `Direction.UP`）。
- 已有 Mixin 都在 `mixin/` 包、注册在 `mixins.radaraddon.json`；还没有对原版 `Projectile` 的 Mixin。

## 3 设计（定死）

### A 快照数据（新顶层类，包 `com.yourname.radaraddon.destruction`）
- `ImpactSnapshot`（record）：`Vec3 velocity`（碰撞前世界速度，格/拍）、`@Nullable Vec3 hit`（命中点，**与 `blockPos` 同一坐标系**）、`@Nullable Direction face`（命中面，与 `blockPos` 同一坐标系）、`@Nullable BlockPos blockPos`、`long tick`。
- `ImpactSnapshotStore<K>`：纯泛型存取（无 MC 依赖，方便测试）：`put(K, ImpactSnapshot)`、`take(K, long now)`（取出即删；`now − tick > 2` 视为过期返回 null）、`clear()`。
- `ImpactSnapshots`：服务端单例 `ImpactSnapshotStore<Entity>`，底层 `WeakHashMap`，只在服务端主线程读写；停服 / 换存档时 `clear()`。**不写实体 NBT、不进存档。**

### B 采集点（两处，只采集，不改原有行为）
1. **原版弹体**：新 Mixin `mixin/MixinProjectileImpactSnapshot`，`@Inject(method = onHit(HitResult), at = HEAD)` 注入 `net.minecraft.world.entity.projectile.Projectile`。只在服务端、且 `this` 的类名以 `com.yourname.radaraddon.` 开头时执行（外部模组的弹体一律不管）。此刻 `getDeltaMovement()` 还没被父类改：
   - `BlockHitResult`：记 `velocity`、`hit=getLocation()`、`face=getDirection()`、`blockPos=getBlockPos()`；
   - `EntityHitResult`：记 `velocity`、`hit=getLocation()`，`face`/`blockPos` 为 null；
   - `MISS` 不记。
   - **坐标系由执行者实测确认**（VS 的 clip 替换后，`location` 和 `blockPos` 可能一个世界、一个船坞）：写进第 6 段。代码里统一成"`hit`、`face` 与 `blockPos` 同一坐标系"再存；做不到就只存 `velocity`，`hit/face` 置 null。
2. **runtime 弹药**：`MunitionRuntime` 终端提交里，在 `RepresentationAdapter.apply` **之前**，`r.contact != null && !r.contact.hit().miss()` 时，用 `state.velocity/20` 作 `velocity`，命中面用新纯函数 `ImpactGeometry.segmentEntry(from, to, bx, by, bz)` 求（见 C）：船上命中先把 `from/to` 经 `VsPhysics.pointToLocal(ship, …, false)` 转进船坐标再求，`blockPos` 用 `WorldShipRayHit.blockPos()`。求不出（段不穿过该格）就只存 `velocity`。存到 `r.representation` 这个实体名下。

### C 纯几何（`ImpactGeometry` 新增，旧 `entry` 保留不动作兜底）
- `static Hit segmentEntry(Vec3 from, Vec3 to, int bx, int by, int bz)`：运动段与单位方块的第一个交点和进入面（slab 法）；段起点已在格内或段不交格返回 null。`Hit` 为新顶层 record `ImpactFace(Vec3 point, Direction face)`（同包；纯测试里 `Direction` 用桩）。
- `static Vec3 standoff(Vec3 point, Direction face)`：`point + face 法线 × STANDOFF`。**STANDOFF 定义为沿面法线 0.25**（与 OP-01 层数表"法向入射、面外 0.25"一致），写进类注释。

### D 入口消费（`WeaponDestruction.submitChecked`）
- 开头 `ImpactSnapshot snap = source == null ? null : ImpactSnapshots.take(source, level.getGameTime())`。
- **入射轴 `incident`**（新纯函数 `ImpactIncident.resolve(snap, currentDelta)`，同包顶层类）：快照有效且 `velocity` 长度² > 1e-6 → 用它；否则 `currentDelta` 长度² > 1e-6 → 用 `currentDelta`（没发生碰撞时速度没被父类改过）；都没有 → null。归一化后，有船时与 `direction` 一样转世界。
- **爆心**（新纯函数 `ImpactIncident.center(snap, submitted)`）：快照有 `hit` 和 `face`，且 `hit` 与传入爆心相距 ≤ 2 格（同一坐标系下比较，防止把快照套到子弹药/别处的事件上）→ 爆心 = `standoff(hit, face)`，**跳过 `ImpactPoint.refine`**；否则照旧走 `ImpactPoint.refine`。之后的"有船转世界"不变（TK-001）。
- `direction` 的填法改一处：原来"传入方向为空时用 `getDeltaMovement()` 归一化"，改成用 `incident`（修掉被父类反向的情况）。**传入方向非空时 `direction` 不变**（AGM-2 锥形定向、射流语义都不动）。
- `DestructionRequest` 新增字段 `@Nullable Vec3 incident`（世界坐标，单位向量）；`DestructionJob` 存读档加键 `incident`（旧档没有这个键 → null）。
- `DestructionJob.core()` 的前方装甲方向改为：`incident` 非 null 用它；否则沿用现有"朝撞击点往回看"的兜底（**不再拿 `request.direction()` 当入射轴**）。

### E OP-01 的衔接（本卡不改 OP-01 文件）
- 本卡合入后，OP-01 执行者把背面阶段的入射轴改读 `request.incident()`，为 null 时不触发并在日志写原因；这一步在 OP-01 分支上做，按 OP-01 卡的审查流程走。本卡第 6 段写明 `incident()` 的语义，供 OP-01 引用。

### 明确不做
- 不改 `direction` 在定向爆炸和射流上的语义（AGM-2 仍朝船心锥形爆、射流仍沿 `direction`）；要不要让射流也改用 `incident`，写第 7 段，另议。
- 不给没有碰撞的事件（空爆、近炸、定时、钻地后延迟引爆、集束子弹药）编造命中面。钻地弹首次 `onHit` 的快照会在 2 拍后过期，不会被延迟引爆误用。
- 不改 64 个弹体类，只靠 Mixin 和 runtime 两个采集点。
- 不碰 CBC/TAOV 自有炮弹。

## 4 验收（不许删改；要改先在卡上申请）
测试一律编译真实生产类（沿用 `test_weapon_destruction.py` 的桩做法）；标"演示"的交付时贴旧代码或改坏后失败的输出。
1. **斜向擦角**（**演示**）：`ImpactGeometry.segmentEntry((-2,2,.5), (1,0.9,.5), 0,0,0)` → 面 = UP、点 ≈ (.72727,1,.5)（误差 ≤1e-6）；`standoff` → (.72727,1.25,.5)。同一输入用旧 `entry` 得到左面外的点（贴出来作对照）。再加：正对面垂直命中、棱边/角点（取先进入的面，平局按 x→y→z 固定顺序，写进注释）、段起点在格内 → null、段不交格 → null。
2. **入射轴选择**（**演示**）：`ImpactIncident.resolve`：
   - 快照速度 (3,−1.1,0)、当前速度被父类反向成 (−.3,.11,0) → 结果沿 (3,−1.1,0)；
   - 快照过期（`now − tick = 3`）→ 用当前速度；
   - 快照速度近零但当前速度有效 → 用当前速度；两者都近零 → null。
   - 演示：把实现改成"总用当前速度"后第一条失败。
3. **AGM-2 船心方向 ≠ 速度**（任务级）：构造一个 `DestructionRequest`，`direction` = 朝船心 (0,0,1)，`incident` = 真实飞行方向 (1,0,0)，四层铁（T=9）沿 x 排列：直击核心的打通层按 x 方向数（与 FX-01 A 已有的"p18 打铁轴上 x=0..2 打通、x=3 否"一致），沿 z 方向不打通。旧逻辑（用 `direction`）对照失败，贴输出。
4. **爆心选择**：`ImpactIncident.center`：快照 `hit` 距传入点 ≤2 → `standoff` 结果；>2 → 返回 null（交给旧 `refine`）；`face` 为 null → null。
5. **存读档**：带 `incident` 的任务存读后 `incident` 相同；旧档（无 `incident` 键）读入为 null，核心走兜底，且 FX-01 A 的全部既有断言照过。
6. **快照存取**：`ImpactSnapshotStore` 取出即删、过期返回 null、`clear()` 后为空。
7. **原有测试**：`test_weapon_destruction.py`（基线 3186）、`test_destruction_drops.py`、`test_munition_runtime.py`、`test_munition_registry.py`、`test_munition_farflight_runtime.py` 全过，报通过数。
8. **游戏内**（复制实例，Grok 4.6 实测；Astra 看 ①②③ 的日志）：
   - ① AGM-2 掠海擦一艘船的舷侧：`[weapon-destruction]` 行里爆心在舷侧外、核心沿飞行方向打进舷侧，不是朝船中心；
   - ② 重航弹（`BombtansheEntity`，威力 18）以约 45° 斜砸甲板：坑在甲板面，不在舷侧；
   - ③ 创造模式玩家贴墙站，向他射一枚会先 `super.onHitEntity` 的弹（如 AGM-2）：爆炸往墙的方向找层，不是往反方向；
   - ④ 船以 ≥10 m/s 航行时被命中：坑在被打的那面（TK-001 回归）；
   - ⑤ 空爆/近炸弹种（如防空导弹近炸）：行为与基线一致。
9. 编译：`compileJava --offline` 末几行；对整合线 `merge-tree` 无冲突；与 `op01-backface` 试合后列出冲突文件（供 OP-01 后续调整）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；`ImpactSnapshots` 停服/换存档清空
- [ ] 协议 / 注册 ID：未改；存档键：`DestructionJob` 新增 `incident`（写明旧档行为）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`）
- [ ] 没有违反 TK-001 不变量（爆心仍经 `BlastWorldPoint.worldOrNull`）
- [ ] Mixin 只作用于本模组弹体类，不硬引外部模组实现

## 6 结果（执行者填）

## 7 风险与未知
- VS clip 替换后 `BlockHitResult` 的 `location`/`blockPos` 坐标系（世界还是船坞）未证，第 3 段 B1 要求执行者实测；搞不清时只存速度，命中面退回旧兜底。
- 射流（`penetration`）现在沿 `direction`；对 AGM-2 来说是朝船心而不是飞行方向。要不要改用 `incident` 是玩法问题，交用户和 Astra 另议，本卡不动。
- `onHit` 在 Forge 的 `ProjectileImpactEvent` 被取消时不会调用，此时没有快照，走兜底，可接受。
- 采集点只在服务端主线程；runtime 若有异步提交路径，执行者写第 6 段。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
