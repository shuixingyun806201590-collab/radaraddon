# NG-E1 巨炮重置：登陆舱审计

- 状态：审计完成（只读；未改 Java、未构建、未部署）
- 执行（owner）：Claude 执行会话 NG（审计）；审查：重置主会话
- 基线：integrate-20261014@5aea2d02（工作分支 feat/naval-gun-reset）
- 范围：`munitions/big_cannon/NavalLandingPod{Ops,Projectile,Block,BlockEntity,Seats,Adopt}.java`；登陆舱专用的 `client/NavalLandingPodCabinClient`、`mixin/*LandingPod*`、`NavalShellBreach`、`data/radaraddon/munition_properties/projectiles/naval_landing_pod.json`、`RadarAddonMod.java:499-520`
- 并行：E2（火控，`2026-10-26-naval-gun-reset-e2-naval-fc-audit.md`）已登记 CBC 阻力模型存疑（E2-B1），本卡不再重复
- 行号默认按基线；“待验”表示未在游戏里复现。审计期间 N1（`f29bde5d`）已入库：`NavalLandingPodProjectile` 去掉了反射块，第 140 行以后行号整体减 80（如 768→688、459→379、365→285），前段 51→47、53→49、69→64、173→93、177→97。其余登陆舱文件行号不变。

## 1 问题清单
| # | 严重 | 证据（文件:行） | 失败场景 | 处理 |
|---|---|---|---|---|
| L1 | 高 | `NavalLandingPodProjectile.java:768-774`；`NavalShellBreach.java:9` | `punchLayers` 不管 `layers` 是几，只打第一格（`if(layers>0)punchLayer(first)`），舱体却被 `setPos` 到 `hit + inward*(layers-1)`。穿甲设 2-5 层时，舱和乘员会停进 1-4 格没打掉的实心方块里。乘员在舱内时 `onAttack` 屏蔽 IN_WALL（`Ops:918`），60 s 后 `expireLanded`（`Projectile:311-316`）把人弹出。`getDismountLocationForPassenger`（`:583-595`）只往上找 4 格，找不到就退回舱顶 +0.35，人仍在实心块里，会窒息。类注释 `:51` 写“穿 1～5 层 3×3”，与实现不符。 | **小修可顺手**：P1 |
| L2 | 中 | `NavalLandingPodProjectile.java:768-770`；对照 `NavalApImpact.java:63,109` | 登陆舱破块不检查 `projectileContext.griefState()`。CBC 设成 NO_DAMAGE 时，AP 弹不会破块，登陆舱照样破块。 | **小修可顺手**：并入 P1 |
| L3 | 中（待验） | `NavalLandingPodProjectile.java:772-773`；对照 `Ops.onLaunchShip:793`（用命中格调 `getShipManagingPos`，即默认命中格可以是船坞坐标）、`Ops.toWorld:395-419` 的注释 | 命中别的 VS 船时，`dest` 是船坞格，`setPos` 直接把舱和乘员放到 2.8e7 船坞坐标。`toWorld` 正是为避免这种情况写的，但这里没有调用。 | **小修可顺手**：并入 P1（`toWorld`，失败退回命中点） |
| L4 | 中 | `NavalLandingPodProjectile.java:459-464`；`Ops.canVoluntaryExit:352-358`；`Ops.onMount:838-841` | 座舱找不到锚点时，只要舱里有人，就一直把 `orphanTicks` 压在 200，永不放人。服务端出舱又要求 `findWorldBlockAnchor != null`。炮装配体被打掉、拆装后跑出 2048 格或船被删除时，乘员会永久卡在隐形座舱里，只能 /kill。 | **后续卡**：超时（如 30 s）后在世界坐标安全点 `permitDismount + eject`；确保乘员不会落进船坞坐标 |
| L5 | 中 | `NavalLandingPodProjectile.java:365-383` | 落地态 `noPhysics`、速度清零，也不跟随船。舱落在别的 VS 船甲板上（L1/L3 路径）后，船开走，舱和乘员悬停在海上，60 s 后被弹出，可能掉海或掉空。 | **后续卡**：落地记录 shipId 和船坞锚点，用 `toWorld` 每 tick 跟随（同座舱做法），只走 `VsPhysics`/反射，不 pin CBC 弹 |
| L6 | 低 | `NavalLandingPodOps.java:808-817` | `onJoin` 没先调 `isLiveMinecraftLevel`，违反 AGENTS 的 FakeLevel 约束；也没排除 `loadedFromDisk`。区块重载时，落地舱或飞行舱会再次 `transferRiders(atSpawn=true)`，从 256 格内同 PodId 的座舱里抢人（需要复制过的 PodId，概率低）。 | **小修可顺手**：P2 |
| L7 | 低 | `NavalLandingPodOps.java:224` | `podBe` 用 `level.getChunkAt(pos)`，违反“扫描只读已加载块”。前面有 `ExistingBlockEntities.blockState` 守着，实际不会加载区块；但 `getProjectile(level,pos,state)`（`Block.java:187`）和 `setPlacedBy`（`:76`）可能收到非实机 Level。 | **小修可顺手**：P3 |
| L8 | 低 | `client/NavalLandingPodCabinClient.java:94-106` | `phase()` 对座舱返回 `PHASE_LAND`，从不返回 `PHASE_TUBE`。所以 HUD 的“IN TUBE”（`CabinHud:69`）、`FOV_TUBE`，以及 `:346` 的 TUBE→FLY 分支都是死代码。出膛冲击靠 `id != lastPodId`（`:334-338`）补上，不影响功能。 | 后续卡（设计取舍：地上方块座舱不能显示 IN TUBE） |
| L9 | 低 | `NavalLandingPodProjectile.java:384-393` | `ignoreNearbyCannon` 只在乘客为空时执行，有人的舱从不执行。无害：`canHitEntity:720` 已排除装配体和其他舱，`onHitEntity:727-732` 恒返回 false。 | 不修，仅登记 |
| L10 | 低（待验） | `mixin/MixinEntityLandingPodKeep.java:30-36`；`MixinLivingEntityLandingPodKeep.java:163-169` | 舱活着、人活着且未 `permitDismount` 时取消一切 `stopRiding`。`/tp`、跨维度和 `unRide` 也会被拦下，人可能被 `positionRider` 拉回，或成为跨维度的残留乘客。 | 后续卡：放行 `isRemoved`、换维度和传送路径 |
| L11 | 低（待验） | `mixin/cbc/MixinAbstractBigCannonProjectile.java:44-62`；`NavalLandingPodProjectile.java:748`（重写且不调 super） | 战役节点部件的“按弹速扣血/记功、不抹块”钩子织在 `AbstractBigCannonProjectile.calculateBlockPenetration` 的 HEAD 上，登陆舱的重写绕过了它，会经 `damageCell` 直接破部件方块且不记功。 | 后续卡（与 NavalWarhead 收口一并定） |
| X1 | 规则（范围外） | `MixinAbstractBigCannonProjectile.java:3-4,64,71` | 这是 CBC Mixin，却硬引用 `RadarAddonMod`、`MagazineBlockEntity`，与“外部 Mixin 不硬引本模组实现”冲突。N1 的 NavalCbcBridge 只覆盖开火/装填/接面三个 Mixin，没有覆盖它。登陆舱自身的 Mixin 都织在原版 `Entity/LivingEntity/Player/LocalPlayer/Camera`，注释写明允许硬引，不算违规。 | 后续卡（弹药库/战役命中钩子走桥） |

其他规则核对：登陆舱各文件没有内部类（只有 lambda）。EventBus 订阅类 `NavalLandingPodOps`、`NavalLandingPodCabinClient` 都是顶层 final 类。没有自定义网络包（`HoldClient:187-224` 走原版 interact 和 PlayerCommand）。没有 pin/discard CBC/TAOV 自有弹：`discard` 只作用于本模组座舱和落地舱，`setPos` 只作用于本模组舱体。

## 2 小修补丁（编译待验、运行待验）
**P1**：`NavalLandingPodProjectile.java:768-773`（N1 后为 `:688-693`；修 L1+L2+L3）。需新增 import `rbasamoyai.createbigcannons.config.CBCCfgMunitions`。
```java
// old
		int layers = this.getPen();
		Direction face = blockHitResult.getDirection();
		NavalShellBreach.punchLayers(this.level(), blockHitResult.getBlockPos(), face, layers);
		Direction inward = face.getOpposite();
		BlockPos dest = blockHitResult.getBlockPos().relative(inward, Math.max(0, layers - 1));
		this.setPos(dest.getX() + 0.5, dest.getY() + 0.5, dest.getZ() + 0.5);
// new：逐层打，停在最后一个真打通的格；打不穿就停在命中面外一格；转世界坐标
		int layers = this.getPen();
		Direction face = blockHitResult.getDirection();
		Direction inward = face.getOpposite();
		BlockPos hit = blockHitResult.getBlockPos();
		BlockPos dest = hit.relative(face);
		boolean grief = projectileContext.griefState() != CBCCfgMunitions.GriefState.NO_DAMAGE;
		for (int i = 0; grief && i < layers; i++) {
			BlockPos p = hit.relative(inward, i);
			NavalShellBreach.punchLayer(this.level(), p, face);
			if (!com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(this.level().getBlockState(p))) break;
			dest = p;
		}
		Vec3 at = NavalLandingPodOps.toWorld(this.level(), Vec3.atCenterOf(dest));
		if (at == null) at = blockHitResult.getLocation();
		this.setPos(at.x, at.y, at.z);
```
注：`punchLayers` 改后再无调用者，可保留。`blockHitResult.getLocation()` 在 VS 下是不是世界坐标待验。

**P2**：`NavalLandingPodOps.java:810`（修 L6）
```java
// old
		if (event.getLevel().isClientSide()) {
// new
		if (event.getLevel().isClientSide() || event.loadedFromDisk()
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(event.getLevel())) {
```
**P3**：`NavalLandingPodOps.java:224`（修 L7）
```java
// old
			BlockEntity be = level.getChunkAt(pos).getBlockEntity(pos);
// new
			BlockEntity be = ExistingBlockEntities.get(level, pos);
```
验收（运行待验）：穿甲 1/3/5 层分别打土墙、黑曜石、别人的 VS 船；乘员不进实心块，也不进船坞坐标；NO_DAMAGE 下不破块；区块重载后落地舱不抢座舱乘员。

## 3 接口：重置对登陆舱的影响
**初速（a）**
- 服务端没有任何“约 48 格/tick”的硬编码。落地只由命中触发（`Projectile:405-413,734-777`），穿甲按层数算，与速度无关。也没有按速度算的展开时机或到达时间。飞行中无寿命上限：飞行分支不会 discard。
- 按 tick 计的窗口：`MUZZLE_GRACE_TICKS=5`（`:69,173-175`），`ignoreNearbyCannon` 为 5+2 tick（`:701,707`），`transferTries<60`（`:385`）。速度减半后，这些窗口覆盖的距离也减半（5 tick 从 240 格变为 120 格）。实体命中本来就是空操作，无需改。
- `keepClearOfLauncher`（`:671-678`）：舱在发射舰包围盒内时，每 tick 把速度恢复成 tick 前的值，期间不受重力和阻力。在盒内的 tick 数等于舰长 ÷ 速度，速度减半后翻倍，与火控解的偏差随之变大，但量级很小（重力 ÷4 后反而更小）。
- 客户端：`rumble = 0.18 + |v|·0.55` 没有上限（`CabinClient:407`），48 格/tick 时视角抖动约 ±4.3°，24 时约 ±2.1°。建议加 `Math.min(..., 3f)`（可选）。`impactWarn` 固定 AGL<40（`:389-392`），预警时间等于 40/|vy| tick。G 值和速度 HUD（`:364,386-387`）用相邻 tick 的速度差算，显示会随阻力和重力缩放而变，不用改代码。
- clamp 的落点在开火 redirect（N1 后为 `MixinMountedBigCannonFire` → `NavalCbcBridge.muzzleVelocity:49-51`，目前是原样返回的桩）。登陆舱走同一条开火路径（`Block.getProjectile:137-155`）。如果钳速条件用 `isNavalProjectile`，登陆舱会被一并钳速。

**重力和阻力**
- `naval_landing_pod.json`：gravity=-0.05，drag=0.012，非二次。`getAllProperties` 读不到配置时退回 CBC DEFAULT（`:862-875`）。
- 如果登陆舱也 clamp 到 24，必须按炮弹同比例改这个 json，否则射程会大降：真空上界 v²/g 从 46080 降到 11520 格。E2 记录的计划是 g×1/4、drag×1/2，阻力模型见 E2-B1。等射程下飞行时间约翻倍（真空 45° 估算从约 68 s 到约 136 s），乘员在空中的时间也翻倍，需要实机确认体验。
- 如果缩放写在代码里（不改 json），必须双端都生效。CBC 弹在客户端也会自己积分，登陆舱 `updateInterval(1)`，乘员镜头直接看客户端轨迹。CBC 是否把弹药属性同步到客户端，待验。

**NavalBurst / WeaponDestruction（b）**
- 登陆舱不调用 `NavalBurst`，也不直接调用 `WeaponDestruction`。唯一破坏路径是 `NavalShellBreach.punchLayer`（`Breach:10-11`）→ `BlastDestroyPass.breakSolid`（`:13-21`）→ `WeaponDestructionService.damageCell(..., immediate=true)`。
- `NavalShellBreach` 同时被 HE（`NavalHeShellProjectile:43`）和 AP（`NavalApImpact:110`）调用。NavalWarhead 收口时：炮弹的 `punchLayer` 归入 NavalWarhead；登陆舱保留一个“只做接触破块、不爆、不触发弹头特效”的入口（保留 `NavalShellBreach.punchLayer` 或新建登陆舱专用方法）。不要删掉或改签名而不同步 P1。L11 的战役部件绕过问题在这里一起定。

**isNavalProjectile（d）**
- 基线：全仓没有调用者，只有定义 `NavalCannonIds.java:95`。字符串规则会匹配登陆舱：`navallandingpodprojectile` 以 naval 开头且含 landing。
- `NavalLandingPodProjectile extends AbstractBigCannonProjectile`（`:53`），不是 `NavalFuzedShellProjectile` 的子类。N1 已改成 instanceof，并显式列入 `NavalLandingPodProjectile`，语义与旧字符串规则一致，核对无误。
- 结论建议：登陆舱纳入 clamp，并同步改 json（上一节）。如果改为排除登陆舱，要在 `muzzleVelocity` 里写明原因，并保证 json 不改。

**clientTrackingRange**
- 登陆舱是 32 区块（`RadarAddonMod.java:509`），HE/AP/核弹/实心弹都是 16（`:456,466,476,498`）。乘员是玩家，追踪范围本来就会按乘客放大；实际可见距离还受服务器视距截断（具体公式待验）。
- 重置不需要改这一项。如果要统一巨炮弹的追踪范围，登陆舱不要低于炮弹：船上其他乘员要能收到座舱到飞行舱的换乘 SetPassengers。

**占位方块（e）**
- 登陆舱用 `isCannonStructure`（`Projectile:177-183`，只认 `BigCannonBlock || NavalCannonIds.isNavalBlock`）判断“自家炮身”，涉及 `clearingLauncher:655-656`、`stoppedOnImpact:663-666`、`calculateBlockPenetration:754`、`onImpactFluid:737`。
- 新占位块要被 `isCannonStructure` 认成炮身，否则舱在炮口碰到占位块会就地落地，或被当成可破坏块。但不要把占位块塞进 `isNavalBlock`：`classify:85-89` 用它判断 KIND_ALL（安全药量），`MixinBigCannonNavalMunition:95` 也在用。
- 建议新增 `NavalCannonIds.isNavalPlaceholder(Block)`，由 `isCannonStructure` 一并认。占位块不能有 `IBigCannonBlockEntity`：座舱锚点扫描只认这个接口（`Ops:584,676,728`）。
- 占位块是世界方块还是装配体成员、是否伸到炮口外，待验。座舱乘员的移动已被 `MixinEntityLandingPodMove` 取消，占位块的碰撞箱不会把人挤下车。

## 4 处理结果（NG 主会话，2026-10-26）
- 已顺手修（编译待验、运行待验）：P1（L1+L2+L3，`calculateBlockPenetration` 逐层打/NO_DAMAGE/`toWorld`）、P2（L6 `onJoin` 加 `loadedFromDisk` 与 FakeLevel 判）、P3（L7 `podBe` 用 `ExistingBlockEntities.get`）。锁在 `test_naval_gun_reset.py` 的 e1e2 段。
- 接口已落实：登陆舱随 `isNavalProjectile` 一并钳到 24 格/tick，`naval_landing_pod.json` 同步 −0.0129/0.006（30° 射程误差 <1%）；`isCannonStructure` 认占位 `NavalCannonHullBlock`（未塞进 `isNavalBlock`）；`NavalShellBreach.punchLayer(level,pos,face)` 旧签名保留给登陆舱，只接触破块、不爆。
- 列后续卡（未做）：L4 座舱无锚点永不放人、L5 落地舱不跟船、L8 TUBE 相位死码、L10 拦截 /tp 与换维度、L11 绕过战役部件钩子、X1 `MixinAbstractBigCannonProjectile` 硬引用（应改走 `NavalCbcBridge` 式反射桥）；客户端 `rumble` 加上限（可选）。
