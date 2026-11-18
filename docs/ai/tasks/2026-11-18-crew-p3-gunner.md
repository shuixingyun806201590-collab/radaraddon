# CREW-P3 车组炮手：任一乘员座按 Shift 进炮手视角，经炮手瞄准、开火

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：审卡 8“修后可开工”已按 §3.4 改完，待审卡者复看 §3 / §4 差异，并做代码审查（实现按用户 11-18“赶紧做”与审卡同时进行；编译通过于测试台，容器运行已验，真 TAOV 炮塔运行待验）
- 来源：[PL-020](../plans/PL-020-crew-control-20261117.md) 阶段 P3。用户 11-17 原话：“按 Shift 打开炮手视角，用鼠标操控炮手视角”；11-18：“做完赶紧开始做炮手”。PL-020 7.1 中本阶段涉及、用户未单独拍板的题（Q6 Shift、Q8 弹药、Q10 视角、Q9 互斥）按 PL-020 建议执行，见 3.0；用户可随时改。
- 执行：CREW 会话（Claude Opus 5.5 / 高）；允许替代：无
- 准入：能推送 GitHub、能在 TK-017 容器真客户端跑；整模组 `compileJava` 本容器做不到（缺 TAOV 等 libs），合线后 Grok 构建
- 审查：Opus 5.5 审查子会话（用户 11-17 指示；实际模型写进 §8）
- 基线：`integrate-20261014@959a12920`（含 P1→P2、UI1、CAM-1）｜分支：`feat/crew-p3-gunner`
- 部署：本卡不部署；合线后由 Grok 构建部署
- 相关技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)（不变量 0、1、3、4b、6、10–17）、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)、[TK-013](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)；经验 [地面炮塔](../../../工作经验/lessons/ground-turret.md)、[GV-12 船号复用](../../../工作经验/lessons/ground-reuse.md)、[GV-21](../../../工作经验/lessons/ground-wot-duel.md)、[GV-15 IFV](../../../工作经验/lessons/ground-ifv.md)
- 不许碰：已有 Registry ID / NBT / SavedData；主通道 `RadarAddonNetwork`；`GroundGunnery` 的稳像与开火闸（GV-17 定为不改；用户 11-18 Q9 后只加被 hold 时的门和 `chargeRound`，见 §4 末申请）；`GroundTactician` / `GroundPlanner`；`GroundDriver` / `GroundPilots` 行为；TAOV（不写 Mixin）

## 1 玩家可见结果
1. 坐在本模组任一乘员座（驾驶 / 炮手 / 车长）上，车上有炮（CBC 炮座，经 TAOV 结构炮塔或 GV-3 同款炮座），炮手座有活着的炮手（我们的乘员、TAOV 乘员或玩家本人）→ **轻按 Shift** 进炮手视角，再轻按回到本座视角。
2. 炮手视角：镜头在炮耳轴上方，随鼠标看哪里，炮塔就**限速**转过去、炮管抬到能打到准星下那一点（虚拟火控按距离装定，同 AI 坦克）；中心准星，炮没对准或在装填时白色，对准且已装填时绿色；屏上显示弹种、车内 AP / HE 发数、装填状态、准星距离；滚轮切 2 档倍率（3× / 8×）。
3. 左键开火：炮对准、已装填、车体转速不过快时立刻发射；没到位就等最多 2 秒，到位就发，超时作废并提示原因（“未对准”“装填中”“超出俯仰限位”等）。R 在穿甲 / 高爆之间切换（下一发起效）；车里没有那种弹就不切并提示。
4. 弹药用车上容器（箱子、木桶等）里真实的 CBC 炮弹与药筒，装一发扣一发，打完就打不了（提示“车内没有弹药”）；不凭空生成。
5. **按住 Shift 约 0.6 秒**下车；轻按不下车。死亡、座位被打掉、船被删、`/radar_crew leave` 照常下车（兜底）。
6. 炮手座空着或炮手死了 → 进不了炮手视角（提示“没有炮手”）；正在瞄时炮手死了 → 退出视角、炮塔停住。车上有地面 AI 核心或战役 AI 在管这门炮、有玩家正用炮镜 / TEL 炮位亲手操作这门炮 → 车组不碰炮并提示。
7. WASD 在炮手视角里照样经驾驶员开车（P2 不变）。

## 2 已证事实（`integrate-20261014@959a12920`；子代理逐行读，行号为该提交）
**火控与炮座（复用，不改行为）**
- `ai/ground/gun/GroundGunnery`：`GroundGunnery(GroundTurretPort port, GroundGunSpec spec, long tankId, int ammo)`（L88）；`aimAt(double[] worldPos, double[] velMps, double radius)`（L103，非有限 → `hold()`，目标跳 > 5 m 重置）；`hold()`（L125，回车头水平）；`tick()`（L237：目标外推、视线从 CBC 出弹点起、`FireControlSolver` 每 4 刻解一次、`GroundGunFrame.localAim` 换船体系、俯仰夹 `spec.minElev/maxElev`、扫掠时先抬炮、俯仰每刻限 `elevSlewDps/20`、`send()` 节流调 `port.command`）；`fire()`（L140：`why()==null` 才 `port.fire()`，成功后 `reloadDone = now + spec.reloadTicks`）；`ready()`（L135）；`loadHe(boolean)`（L217，下一发起效）；`blockReason()`；`aimError()`、`limited()`、`muzzle()`（L212）。
- “对准”= 从 CBC 构件读回的炮膛方向与想要方向夹角 ≤ `errLimit()`（0.05°–0.6°）连续 `STABLE_TICKS=2` 刻，且有解、未超限、车体角速度 ≤ 8°/s（`why()` L368）。
- `reload()`（L354）：`ammo>0`、膛内非 READY / UNKNOWN、距上次开火 ≥ 20 刻 → `port.insert(bore==BORE_SHOT, wantHe)`；**弹从哪来由端口决定**。现成端口 `GroundTurretMount.insert` → `GroundGunLoader.insert(cannon, poce, cartridge, he)`（L77）按注册表**凭空造**弹（`ap_shot`、带 `impact_fuze` 的 `he_shell`、4 级药筒），与 TK-018 #17“弹药以车上实物为准”冲突 → 本卡不能直接用它装弹。
- `ai/ground/gun/GroundTurretPort`：`command(yawLocal, pitchLocal, yawSlewDps, urgent)`、`bore()`（`BORE_EMPTY/SHOT/READY/UNKNOWN`）、`insert(boolean cartridge)` / `insert(cartridge, he)`、`fire()`、`pitchRange()`、`trunnionWorld()`、`gunYawLocal()/gunPitchLocal()`、`shipRotation()/shipOmega()/shipWorld()/pointVelocity()`。
- `ai/ground/gun/GroundTurretMount implements GroundTurretPort`：`GroundTurretMount(ServerLevel level, long shipId, BlockPos telYard, double yawSlewDps)`（L63）；`resolve()`（L104）每刻重找引用；TAOV 结构炮塔路径 `layMount()`（L215）按 `GroundMountServo.step`（TAOV 控制律 clamp(−100·err/20, ±100)，减车体角速度、俯仰翻转）写 `CannonMountInterfaceBlockEntity.setSpeed()`；`fire()`（L305）要 `bore()==BORE_READY` 才 `cannon.fireShot`。**没有停转路径**：不再 tick 时炮座接口保持最后写的转速（`ShipGunAccess.idle()` 有，`GroundTurretMount` 没有）。
- `GroundGunSpec.t72(double[] depression)`（L65）：方位 24°/s、俯仰 6°/s、−30…+14、每 5° 方位一个俯角、装填 150 刻、初速 8 格/刻、`spawnOffset` 4.0；`mountRange` 每刻由 `port.pitchRange()`（读 CBC `maximumDepression/Elevation`）喂入。
- 找炮：`body/GroundTankBuild.findMountPublic(ServerLevel yard, Object ship)`（L411，`ExistingBlockEntities` 扫 `localBounds`，第一个非 TEL 的 `ICannonAccess`）；炮塔装配 `body/GroundTaovTurret.bringUp(...)`（L49）/`isAssembled`（L42）。
- 单写者现状：`GroundGunRegistry.TANKS`（静态，按船号；`ServerStoppedEvent`、`forget`、`GroundShipReset.pooled` 清）；`external(shipId, on)`（L61）让外部接管；`get(shipId)`（L52）。玩家亲手的炮路径：`cannon/ScopeTaovBridge`（`claimForPlayer`、`claimedMountFor(level, controllerPos)` L78、`shouldSkipScheduleAim` L84）、`ordnance/OrdinanceTelGunner`（只认坐着的 `ServerPlayer`）。**炮塔没有统一租约**（TK-018 现状 5）。
- 射线：`vs2/WorldShipRayClip.clip(Level, Vec3 from, Vec3 to, long skipShipId)`（L126）跳过本船。

**车组现状（P1–P2、UI1）**
- 座位职能 `CrewSeatAssign.ROLE_DRIVER=0, ROLE_GUNNER=1, ROLE_COMMANDER=2, ROLE_OTHER=3`（L20），`CrewSeatBlock.role()`（L52）；同车座位 `CrewBoarding.vehicleSeats(level, seat)`（L37）；`CrewSeats.seatEntityAt`（L114）；“某职能座位有活人”的写法 `CrewDrive.driverPresent`（包内）。
- `CrewDrive.tickEnd`（ServerTick END）：每船一个输入者（`CrewDriveRules.pick`，`controlRank` 驾驶 0 / 车长 1 / 炮手 2）、`backend.aiCore` 互斥、离座 / 掉线 / 驾驶员死驻车一次；后端接口 `CrewDriveBackend`，实现 `crew/backend/TrackDriveBackend`（`FMLCommonSetupEvent` 自注册），测试台不编 `crew/backend`、换记录用后端。
- 通道 `radaraddon:crew`（`CrewNetwork`，`PROTOCOL = "1"`，L14）只有 id 0 `CrewOrderPacket`（C2S）。驾驶输入走原版乘客输入包。
- 船生命周期钩子：`VsPhysics.onShipDeleting` / `onShipPooled`（`CrewContent` L38–42）。
- 原版下车（审卡 H1 后，javap 核对 1.20.1 官方名 jar `mcdev/mc-forge-official-at.jar`）：
  - `Player.wantsToStopRiding()`（SRG `m_36342_`）返回 `isShiftKeyDown()`；`LocalPlayer` 没有覆盖它，其 `isShiftKeyDown()` 读的是 `input.shiftKeyDown`。
  - `Player.rideTick()`：`if (!level().isClientSide && wantsToStopRiding() && isPassenger()) { stopRiding(); setShiftKeyDown(false); }`，即只有服务端会下车。
  - `LocalPlayer.rideTick()`：`super.rideTick(); if (wantsToStopRiding() && isPassenger()) input.shiftKeyDown = false;`。客户端**不会本地下车**，只清掉本刻的 Shift；下一刻 `KeyboardInput.tick` 按键位重读，乘客输入包每刻照样带上 Shift。`MixinLocalPlayerLandingPodSneak` 注释里“客户端会本地 stopRiding”与此不符。
  - 容器实测：轻按 3 刻、10 刻，服务端分别看到连续 3 刻、10 刻，两端都仍骑乘；按住 25 刻，服务端在第 12 刻下车（§6.2）。
- 镜头：`client/CameraOwnership.detachedWorldCamera()`（L53）列出所有接管镜头的模式（CAM-1 `VehicleChaseCam` 在内）；位置经 `client/CameraPositions.set`，角度在 `ViewportEvent.ComputeCameraAngles` 设（CAM-1 做法）。

**TK-018 不变量（本卡涉及，违反 = 阻断）**：0 乘员实体只判死与沉浸，瞄准 / 开火是虚拟计算；1 按船号的运行期缓存在回池（`GroundShipReset.pooled`）与删船时清，新车先删同号旧条目；3 跨刻租约有释放路径（停服、卸区块、删船、回池、掉线、死亡）；4b 职能层只发通用意图，后端翻译，`crew/` 与 `crew/client/` 不 import `ai.ground`；6 每门炮一个写者，玩家亲手操作优先于 NPC；10 炮口、准星点参与距离 / 射线前换世界坐标并过 `inWorld`；11 炮座只按 TAOV 控制律，“打不打得着”含俯仰限位；12 只读已加载区块与已有方块实体；13 开火只走 CBC/TAOV 原入口，以扣弹 / 膛空为发出凭据；14 车组包走 `radaraddon:crew`，只带意图，服务端校验；15 事件 / Screen / tick / 渲染 / 网络字段的类型全顶层，客户端类不进专用服路径；16 新键可改键，Shift 冲突有方案且有兜底下车；17 弹药以车上实物为准，不凭空生成。

**无效试法（抄自 TK-018 / 经验，不得重复）**：NPC 坐 Create 座椅指望 `OrdinanceTelGunner` 认炮手（只认玩家）；只把状态挂船号（回池后新车继承）；RCWS `aimWorld` 瞬间到位不限速（GV-15）；炮线 2 m 采样（GV-21 改 0.5 m）；用墙钟判过期（用游戏刻）；只用假船验证座位 / 视角类问题（须 TK-017 真客户端）。

## 3 设计（定死）
### 3.0 按 PL-020 建议定下的题（用户未单独拍板）
- Q6：乘员座上**轻按 Shift（< 12 刻松开）= 切炮手视角**，**按住 ≥ 12 刻 = 下车**。视角键另设可改键（默认左 Shift）；改掉以后 Shift 仍是“按住下车”。（审卡 L1 后：不再另注册一个 Shift 键，直接读原版潜行键；另给一个默认未绑定的“炮手视角”键。）
- Q8：弹药取车上容器实物，换弹时间固定（`GroundGunSpec` 150 刻，无装填手职能）；R 切弹种，没有就不切。
- Q10：炮手视角 = 炮瞄镜（贴炮耳轴、2 档倍率、十字线、距离读数）；无热像。车长视角与指示目标（T）留 P4。
- Q9：车组与 AI 核心 / 战役 AI 同车互斥，AI 优先（同 P2）。**已被用户 11-18 改定，见 §3.5。**
- **用户 11-18 拍板（整合会话转达，审卡 §8.6 的 ★ 题）**：
  - Q6：同意。车组座上按住 Shift 0.6 秒下车，轻按进炮手视角，保留 `/radar_crew leave`。与现实现一致。
  - Q8a：HE 打光不自动改装 AP，只提示按 R 换弹种。与现实现一致（§3.4 H6）。
  - Q8b：**没装引信的 HE 也算可用弹**，照常装、照常打。与审卡建议相反，按用户的来：`CrewAmmoStore.kind` 不再看 `BlockEntityTag.Fuze`（§3.4 M2 相应改）。
  - Q9：**带 AI 核心的车，玩家坐上炮手座就由玩家接管炮**。与审卡建议相反，按用户的来，设计见 §3.5。
  - 接管范围（11-18 05:31，整合会话转达）：**战役单位一律不可接管**，只有玩家自己放了 AI 核心的车才行；**驾驶位维持原状**，仍让位 AI，不开 P2b。审查 R2-M1 要的“待用户确认”两题就此定了。
- 本卡**不做** NPC 炮手自己找目标或自动开火（Q7 属 P4：车长指示 + 开火权限），不做并列机枪。

### 3.1 分层（TK-018 4b）
**职能层 `crew/*`（不 import `ai.ground` / `vehicle.wheel`；纯类离线测）**
- `CrewGunIntent`（record，顶层）：`boolean view`、`double yawDeg, pitchDeg`（世界系视线，MC 约定）、`int fireSeq`、`int ammoSeq`、`int seq`。
- `CrewGunRules`（纯）：
  - `controlRank(role)`：炮手 0 / 车长 1 / 驾驶 2 / 其他 3；`pick(...)` 每船一个操炮者（同级先到）。
  - `shift(heldTicks, released)` → `NONE / TAP / HOLD`，阈值 `SHIFT_HOLD_TICKS = 12`。
  - `decide(gunPresent, owner, gunnerAlive, controllerPresent)` → `GUN / NO_GUN / AI_OWNED / HAND_OWNED / NO_GUNNER / IDLE`。
  - `aimPoint(origin, dir, hitDist)`：命中 → 命中点；未中 → `origin + dir·AIM_FAR`（`AIM_FAR = 300`，在炮的射程内）；非有限 → null。
  - `fireWindow`：新 `fireSeq` 开一个 `FIRE_WINDOW = 40` 刻的待发；窗口内第一刻 `ready` 就发；超时作废、记原因。
  - `ammoToggle(wantHe, ap, he)`：要切的那种没有就不切。
  - `CrewAmmoRules.pick(cartridge, he, ap, heCount, carts)` → 取哪类物品或 NONE（HE 没了不自动改装 AP，提示）。
- `CrewAmmoStore`（MC + Forge 物品能力，无 `ai.ground`）：每 20 刻用 `ExistingBlockEntities` 扫本船 `localBounds` 里有物品能力的方块实体，按物品 id 数 `createbigcannons:ap_shot`、`he_shell`、装满的 `big_cartridge`；`take(kind)` 取出 1 个（`extractItem` 真扣，返回拷贝）。
- `CrewGun`（胶水，服务端 ServerTick END，在 `CrewDrive.tickEnd` 之后）：会话表 `Map<Long, Session>`（按船号；回池 / 删船 / 停服清，新车先删旧条目）；收 `CrewGunPacket` 存最新意图（游戏刻，`INTENT_FRESH = 4`）；每刻：操炮者仍在本船乘员座、视角开着、意图新鲜 → 判 `decide` → `GUN` 时用 `WorldShipRayClip.clip`（跳本船，起点为炮耳轴世界点，过 `inWorld`）求 `aimPoint` → `backend.aim`；处理开火窗口与弹种；否则对该船 `backend.release` **一次**（显式停转）。每 5 刻给本船坐在乘员座上的玩家发 `CrewGunStatusPacket`。
- `CrewGunBackend`（接口，顶层）：`boolean present(level, ship)`；`int owner(level, ship)`（FREE / AI / HAND）；`Vec3 sightLocal(level, ship)`；`void aim(level, ship, Vec3 worldPoint, long tick)`；`boolean fire(level, ship, long tick)`（就绪才发，返回是否发出）；`void he(level, ship, boolean he)`；`CrewGunReadout readout(level, ship)`（record：laid、loaded、he、limitKey、reasonKey）；`void release(level, ship, long tick)`；`NONE`。
- `CrewShiftGate`：服务端按玩家记 Shift 按住刻数（每刻读 `isShiftKeyDown()`）；`holds(Player)`：骑 `CrewSeatEntity`、活着、座位实体未移除、按住 < 12 刻 → true。表在掉线 / 停服清。
- 新子命令 `/radar_crew leave`（`CrewCommands`，玩家自己）：骑乘员座就 `stopRiding` 并按座位的下车点放下（兜底下车，TK-018 #16）；现有子命令（status / dismiss / forget）不变。

**后端 `crew/backend/*`（本包才 import `ai.ground`）**
- `GroundGunBackend implements CrewGunBackend`（`FMLCommonSetupEvent` 自注册，`CrewGun.setBackend`）：每船一个 `GroundGunnery`，端口为 `CrewAmmoPort`。
  - 找炮 `GroundTankBuild.findMountPublic`；未装配就不接管（不替玩家 `bringUp`），`present=false`。
  - 规格：`GroundGunSpec.t72(平俯角表)`，俯角表每格取炮座 `pitchRange()` 下限（玩家车没有 T-72 车体轮廓）；`spawnOffset` 按炮管实际长度（CBC 构件沿 `initialOrientation` 的块数），读不到用 4.0 并记日志。
  - `owner`：`GroundPilots.pilot(shipId) != null` 或 `GroundGunRegistry.get(shipId) != null` → AI；`ScopeTaovBridge` 已认领这门炮，或 TEL 炮位上坐着玩家 → HAND。
  - `aim` → `gunnery.aimAt(point, 0, 1.5)` 并 `gunnery.tick()`；`fire` → `gunnery.fire()`；`he` → `gunnery.loadHe`。
  - `release` → `gunnery.hold()` 不再 tick，并调 `GroundTurretMount.idle()` 把炮座接口转速写 0（新增，见下）。
- `CrewAmmoPort implements GroundTurretPort`：除 `insert` 外全部转给 `GroundTurretMount`；`insert(cartridge, he)` → `CrewAmmoRules.pick` → `CrewAmmoStore.take` 取到实物才调 `GroundGunLoader.insertStack(cannon, poce, stack)`（新增），取不到返回 false。CBC 推出的空药筒放回本车有空位的容器，放不下就在炮耳轴世界点（过 `inWorld`）掉落；CBC 没收下的那一发原样放回容器。`GroundGunnery` 的 `ammo` 给 `Integer.MAX_VALUE`（实际以容器为准）。

**共享文件（只加，默认行为不变；交接登记）**
- `GroundTurretMount.idle()`：解析到炮座时把方位 / 俯仰接口 `setSpeed(0)`。AI 现有调用不受影响。
- `GroundGunLoader.insertStack(MountedBigCannonContraption, PitchOrientedContraptionEntity, ItemStack)`：返回 {是否收下, 推出的空药筒}；现有 `insert` 改为先造物品再调它，AI 照旧丢弃空药筒（行为不变）。
- `mixin/MixinPlayerCrewShift`（新，进 `mixins.radaraddon.json`）：`@Inject(method = "wantsToStopRiding", at = HEAD, cancellable = true)` 于 `Player`，`CrewShiftGate.holds(this)` 时返回 false。只拦原版 Shift 下车；代码里调 `stopRiding` 的下车（座位被打掉、删船、死亡、`leave`）不经过这里，照常。
- `client/vehcam/VehicleChaseCam.eligibleShip`：炮手视角开着时返回 null（CAM-1 让位）；`CameraOwnership.detachedWorldCamera()` 加上炮手视角。

**客户端 `crew/client/*`（`Dist.CLIENT`，顶层）**
- `CrewGunView`：
  - 按键：`key.radaraddon.crew_gun_view`（默认左 Shift）、`key.radaraddon.crew_gun_ammo`（默认 R）。只在骑 `CrewSeatEntity`、且最近一次状态包说有炮时生效；轻按 / 按住按同一阈值在客户端判。
  - 视角：`ComputeCameraAngles` 把镜头放在 `sightLocal` 经客户端船渲染变换的世界点，角度 = 玩家视线；`ComputeFov` 两档倍率；滚轮在视角内切倍率并取消原版快捷栏滚动；左键在视角内取消原版攻击，`fireSeq++`。
  - 视角开着时每个客户端刻发 `CrewGunPacket`；关掉时发一次 `view=false`。
- `CrewGunHud`：中心十字（白 / 绿）、弹种与 AP / HE 发数、装填中 / 已装填、准星距离（客户端射线）、原因文字（语言键）。

### 3.2 网络 / 存档
- `radaraddon:crew` 协议 `"1"` → `"2"`（两端同升，旧客户端连不上新服即提示协议不符）：
  - id 1 `CrewGunPacket`（C2S）：`int seq`、`byte flags`（view）、`float yaw, pitch`、`short fireSeq`、`short ammoSeq`。服务端校验：发送者骑本模组乘员座、该船有会话、角度有限且俯仰 ∈ [−90, 90]、`seq` 递增；`fireSeq` / `ammoSeq` 只认变化。
  - id 2 `CrewGunStatusPacket`（S2C）：`long shipId`、`byte state`、`byte flags`（laid / loaded / he）、`short ap, he, carts`、`float sx, sy, sz`（`sightLocal`）、`byte reason`。
- 主通道不加包、不升协议；无新 Registry ID / NBT / SavedData；新语言键只加（`crew.radaraddon.gun_*`）；新按键 2 个；新子命令 `/radar_crew leave`。

### 3.3 明确不做
NPC 炮手自主交战、车长指示目标、开火权限（P4）；并列机枪、热像、装填手、导弹 / 武器站 / 多级转台；炮塔统一租约（只在车组侧判 owner 让位）；`OrdinanceTelGunner` 认 NPC。

### 3.4 审卡 8 后的修改（11-18，执行者；对应 §8 各条）
- **B1** 后端拆成两条路径。
  - `present` / `owner` 只读：`findMountPublic` + `GroundTaovTurret.isAssembled` + 各种 owner 判定，**不创建、不调用** `GroundTurretMount`。
  - 只有车组持炮时（`CrewGunRules.holdsMount`：GUN / IDLE）才创建 `GroundGunnery` / `GroundTurretMount`。
  - 交出炮按新状态分两种（`CrewGunRules.stopOnRelease`）：炮手死、视角关、没人瞄 → 停转（`idle()`：命令清成 NaN 并写 0，之后 resolve 只会写 0）；被 AI / 亲手 / TAOV 炮控器接管 → 只丢掉火控，**什么都不写**（`CrewGunBackend.release(..., stopMount)`）。
- **H1** 事实已写进 §2。客户端不本地下车，不另加客户端门；两端轻按 / 按住都在容器核对（8.5-D）。
- **H2** Mixin 改 `require = 0`。注入方法每次在服务端被调用就置 `CrewShiftGate.hooked`；有人坐乘员座 20 刻仍未置位 → WARN 一次，并提示该玩家去给“炮手视角”键绑键。此时 Shift 按原版一按下车，视角键照常可用。容器去掉 mixin 跑过：WARN 出现，Shift 照原版下车。
- **H3** `owner` 增加 TAOV 炮控器判定：`ScopeTaovBridge.taovHold(yard, mount)`（实现在 `ScopeTaovBridgeInner`，那里本来就能引用 TAOV，`crew/` 里不加 TAOV 引用）。
  - 范围：炮座附近已加载区块里绑了这门炮的 `CannonControllerBlockEntity`；
  - AI / 自动炮控器 → AI；玩家炮控器正在运行，或炮控器类型不认识、读不出来 → HAND（宁可不接管）；
  - 每船 20 刻重判一次。
- **H4** 状态包里的瞄准点改为“相对接收玩家座位实体所在方块的偏移”（float 足够精确）。客户端加上自己座位的方块坐标，再经船渲染变换到世界。服务端射线起点用同一个点（M4）。
- **H5** 装弹判据改为膛状态变化（`CrewAmmoRules.accepted`：EMPTY→SHOT 或 SHOT→READY）：
  1. 先查膛状态，必须是这件物品该进的状态；
  2. 用 CBC 的 `bigCannonInsert(simulate=true)` 预检（拿 `peek` 出的拷贝，不取实物）；
  3. 再真取一件，留一份拷贝；
  4. 真装后膛状态没按预期变化 → 把拷贝放回容器；
  5. 返回的不是原栈且非空 → 当作推出的空药筒留在车上。
  共享改动：`GroundGunLoader.insertStack` / `GroundTurretMount.insertItem` 加 `simulate` 参数；AI 的 `insert` 照旧。
- **H6 / Q8a** 选了 HE、车上没有 → 不装，不自动换 AP；原因“车内没有高爆（按 R 换回穿甲）”。验收申请见 §4 末。“没有弹药 / 没有高爆”这类原因按 `CrewAmmoStore` 的计数给，不来自 `GroundGunnery.why()`。
- **M1** 车上有满药筒才取弹丸（`CrewAmmoRules.pick`），不会把一发弹卡在膛里。
- **M2 / Q8b** 药筒只认 `Power == 4`（与 `GroundGunLoader.CARTRIDGE_POWER` 同值）。~~HE 弹要有引信才算可用~~ → 用户 11-18 Q8b：有没有引信都算 HE。
- **M3** 每玩家每刻最多处理 3 个意图包，多的丢弃并计数（每 200 刻记一次）。登出、换维度时清掉该玩家的意图和序号（`PlayerLoggedOutEvent` / `PlayerChangedDimensionEvent`），客户端登出时序号归零。上一次是 `view=false` 时，新的 `view=true` 不比较序号。会话在该船有人坐乘员座时建立。
- **M4** 见 H4。
- **M5** `CrewGun.tickEnd` 和 `CrewDrive.tickEnd` 在同一个订阅者里先后调用，顺序固定。
- **M6** 已并入整合线 `6d0b11a6b`（含 CAM-1b、PA-2）。`VehicleChaseCam.eligibleShip` / `CameraOwnership` 的让位行照旧生效（容器核对）。
- **M7** `GroundGunBackend` 的炮表、炮座位置表、owner 缓存在删船 / 回池时清（`forget`），停服时清（`clear`，由 `CrewGun.clear` 调用）。`take` 每次重新找方块实体和物品能力。
- **L1** 见 §3.0 Q6。**L2** 只认容器：`BaseContainerBlockEntity`（不含熔炉、酿造台、漏斗）和 Create 保险库。**L3** `INTENT_FRESH` = 20 刻。**L4** HUD 计数每 20 刻更新。

### 3.5 用户 11-18 Q9：玩家坐炮手座接管 AI 的炮（单写者交接）
**谁算“AI”、谁能被接管**
- **战役单位**（用户 11-18）→ `OWNER_CAMPAIGN` / 状态 `CAMPAIGN_OWNED`，永不接管，车上有乘员座也一样。按战役身份认，不按“有没有乘员座”推断：
  - `CampaignGroundTanks.byShip(船号)`：运行中的战役坦克表；
  - 主世界存档里绑定这个船号的战役单位：`DimensionDataStorage.get(CampaignSavedData::load, "radaraddon_campaign").byShip(船号)`，只读，不会新建数据；不查 contact 号，以免和船号撞号。
- 其余我们自己的 AI（`GroundPilots` 有驾驶员，即玩家放的 AI 核心车；或 `GroundGunRegistry` 有这门炮，即 GV 火控 / `adopt`）→ `OWNER_AI`。车上**玩家**坐在炮手座（任一 `ROLE_GUNNER` 座）→ 车组接管。只有 NPC 坐炮手座，或玩家坐车长 / 驾驶座开着瞄准镜 → AI 继续用炮，状态 `AI_OWNED`，提示“坐到炮手座上即可接管”。用户原话是“玩家坐上炮手座时由玩家接管”，只认炮手座。
- TAOV 自己的 AI / 自动炮控器（`ScopeTaovBridge.taovHold` = AI）→ 新的 `OWNER_TAOV` / 状态 `TAOV_OWNED`，**不接管**：它的写入在 TAOV 里，我们关不掉，接管就会两个写者。
- 玩家亲手 → `HAND_OWNED`，也不接管（TK-018 #6）。包括：炮镜 TAOV 认领；**单独占用光学炮镜**（审查 R1-M5：光学镜不认领也能发红石开火；`CannonScopeOccupancy.occupant` 新增的只读查询，占用者须在线）；正在用的 TAOV 玩家炮控器。这些都每刻现查，不缓存。
- 判定（纯函数）：`CrewGunRules.decide(gunPresent, owner, gunnerAlive, controllerPresent, playerGunner)`：HAND → HAND_OWNED；TAOV → TAOV_OWNED；CAMPAIGN → CAMPAIGN_OWNED；AI 且没有玩家炮手 → AI_OWNED；之后同前（无炮手 → NO_GUNNER；有人开镜 → GUN，否则 IDLE）。

**AI 怎么交出写权**（新增共享类 `ai/ground/gun/GroundGunHold`，纯，按船号的租约）
- 车组持炮（`holdsMount`：GUN / IDLE）的每一刻，`CrewGunBackend.take` → `GroundGunHold.hold(船号, 当刻)`。玩家坐上炮手座、还没开镜（IDLE）也算持炮，AI 当刻起就不写。
- 被 hold 期间，AI 一侧全部不写这门炮：
  - `GroundGunnery.tick` 直接返回：不瞄、不装填、不发命令；`why()` 给“crew has the gun”，`fire()` 不开火；`aimAt / hold` 照收，只记目标。
  - AI 的 `GroundTurretMount.resolve` 不再每刻驱动炮座（不 `layMount`、不改 TEL 转速）。
  - 战术层的同轴机枪 `GroundTacGun.coax` 不打。
  - 车组自己那一套 `GroundTurretMount` / `GroundGunnery` 用 `crewOwned()` 标记，不受 hold 影响，是唯一写者。
- **同一刻只有一个写者**（审查复审要点 1）：
  - 车组的 `CrewGun.tickEnd` 和 AI 的 `GroundGunRegistry` 都在服务端刻 END，先后不定。
  - 所以接管那一刻 T，车组只登记租约，**什么都不写**（`CrewGunRules.mayWrite(takenAt, now)`：now > takenAt 才写；`aim` / `fire` 都受它管）。T 这一刻 AI 可能已经写过；从 T+1 起，不管谁先跑，AI 都已停。
  - T+1：车组先 `idle()`（命令清成 NaN、转速写 0、TEL 停在当前角度），AI 留下的转速不会继续转，之后照 GUN / IDLE 的老路走。
  - 不用 `GroundGunRegistry.external`：那个开关只停注册表自己的瞄准和开火，`gunnery.tick` 照跑、照写炮座；而且它属于 GV-4 战术层，车组不该改它。

**AI 怎么无缝收回**
- 玩家离开炮手座（下车、阵亡、登出、换维度）→ 状态回到 AI_OWNED（或会话结束）→ 车组 `release(stop=false)`，什么都不写；然后 `CrewGunBackend.letGo` → `GroundGunHold.release`。
- AI 下一刻恢复：
  - `GroundTurretMount` 丢掉被 hold 之前的旧命令（转速先写 0）；
  - `GroundGunnery` 重新从炮的**当前**姿态起算（`cmdInit` 重置，上次发送的角度清空 → 当刻立即发新命令，重新解算）；
  - 目标在 hold 期间一直照收，所以直接转回 AI 的目标。
  - 离线台：目标在 3 km 外，车组把炮转开 20°。放手当刻 AI 就发命令，17 刻后重新瞄上。
  - 如果不清上次发送的角度，AI 想要的角度只差约 0.03°，小于 0.05° 的发送阈值，AI 就一直不发，TEL 停在车组留下的角度上（变异 `q9-no-resync-on-resume` 证）。
- 兜底：`hold` 是租约，40 刻（`LEASE_TICKS`）没续就自动失效（车组会话异常消失时 AI 2 s 后收回）；时间戳来自别的存档（比当前时间还晚）不算 hold。停服 `GroundGunHold.clear()`。
- 放手那一刻：车组 `release(stop=false)` 不写，`letGo` 放租约；AI 当刻（若排在后面）或下一刻写，同一刻仍只有一个写者。
- 交回的全部路径（#3）：
  - 玩家离开炮手座、阵亡、登出、换维度：状态回 AI_OWNED（或会话结束），`release(stop=false)` + `letGo`；
  - 会话结束时，上一刻的 owner 是 AI → 也按“交回 AI”处理，不写停转；
  - 删船 / 回池：`shipGone` → 后端 `forget` → `GroundGunHold.release`；
  - 停服：`clear`；
  - 兜底：租约 40 刻不续自动失效。
  - 关镜（IDLE）不交回：玩家还坐在炮手座上，炮仍归他。
- 车组的火控状态不留给 AI：车组用的是自己那一套 `GroundGunnery` / `GroundTurretMount`，交回时丢掉；AI 一直用它自己那一套，只是被 hold 期间不写。

**两套弹药的边界**（审查复审要点 3、R2-H2）
- 接管期间，车组只从车上容器装实物（`CrewLoadStep`）；AI 被 hold 时不装填，它的虚拟弹匣（`GroundGunnery.ammo`）不动。
- 膛里那一发归打出它的人：
  - 车组打出一发，若弹丸不是这次接管里车组自己装的（`CrewLoadStep.takeOwnShot` 为假，即接管时膛里已有 AI 装的弹），记到 AI 弹匣上（`GroundGunnery.chargeRound`，减 1，到 0 为止）。反复坐下、打、离座，白打的发数以 AI 本来的弹匣为上限。离线台：AI 弹匣 3 发、车上没有实物，接管 / 放开 10 次，只打出 3 发，AI 弹匣剩 0（变异：不记账、每发都算自己装的，都被杀）。
  - 车组装的实物弹，交回后被 AI 打出去：AI 弹匣照它自己的规则减 1，玩家亏一件实物。审查认为可以接受。
- 车组选的弹种不交给 AI：收回后 AI 按炮膛实际状态、用自己的弹种设置装填。
- `GroundTactician` / 战役 AI 不改：
  - 战役单位根本不会被接管；
  - 对玩家的 AI 核心车，战术层被 hold 期间照常调 `aimAt / fire / loadHe`：`aimAt` 只记目标，`fire` 因 “crew has the gun” 被拒、不减弹匣，同轴不打；
  - 装填只发生在 `tick` 里，已被关住。

**战役单位**：用户 11-18 定为一律不可接管，见上。

**驾驶位**：用户 11-18 定为维持原状，仍让位 AI 核心（P2 `CrewDriveRules.decide`：有 AI 核心 → `AI_CORE`），不开 P2b。这样 AI 核心开车、玩家当炮手是一种合法组合。TK-018 #6 已加注：炮手位按 Q9 接管，驾驶位让位，战役单位都不接管。

**后端可挂多个**（TURRET 会话请求）
- `CrewGun.register(backend, priority)`：可注册多个后端。每条船的会话只挂一个后端，所以每门炮只有一个后端在写。
- 选法是纯函数 `CrewGunRules.pickIndex(current, present[])`：正在用的后端仍 present 就一直用它；否则按优先级取第一个 present 的；换后端前先 release + letGo 旧的。有纯测试和变异。
- `setBackend` 只留给测试台，作用是替换全部。
- `GroundGunBackend` 优先级 0；TURRET 的新炮塔后端用更高的优先级注册即可。
- 会话里的数据类型改为顶层类：`CrewGunSession`、`CrewGunLast`、`CrewGunCand`（项目约束：tick 数据用顶层类）。

### 3.6 代码审查 r1（§8.7）后的修改（11-18，执行者）
- **R1-H1** `GroundGunBackend.owner`：
  - 炮镜认领每刻现查（只遍历在线玩家），不进缓存；
  - TAOV 炮控器扫描结果仍缓存，车组正在用这门炮时只缓存 2 刻（`CrewGunRules.ownerCacheTicks`：用炮时 2，否则 20），玩家启动炮控器后 2 刻内车组让位；
  - 纯测试 + 变异 `p3-r1-owner-cache-long-while-laying`。
  - 状态由 FREE 变 HAND 后不再瞄准：容器“接管”项已证（记录用后端无缓存，下一刻 state = HAND_OWNED，release 不写）。
- **R1-M1** `CrewAmmoStore.handler`：
  - 原版容器只经 `InvWrapper` 读本格的格子（双箱子两半各算自己的一半，不再各返回合并后的整箱）；
  - Create 保险库只认控制器（`isController()`，javap 核过 0.5.1.j）；
  - 取弹、放回走同一套处理器。
  - 容器台改成双箱子：修前计数 6 / 4 / 8（翻倍），修后 3 / 2 / 4（§6.2）。
- **R1-M2** “预检 → 取 → 装 → 判膛 → 放回 / 留空药筒”整串抽成纯类 `crew/CrewLoadStep`，经 `crew/CrewLoadOps` 注入容器与炮闩操作：
  - 游戏里 `CrewAmmoPort` 就是它的 `CrewLoadOps`；
  - GV 台架的 `CrewSim` 也实现 `CrewLoadOps`，直接驱动同一段真代码（不再仿写）；
  - 台架断言每次装填的结果码（车上没有 / 预检被拒 / 没收下 / 装上）。
- **R1-M3** `ScopeTaovBridge.taovHold` 出异常仍按“占用”让位，但带堆栈 WARN 一次。
- **R1-M4** 同刻判膛：真 CBC 里是否同刻改膛未验，列入 §6.4 必查。若实测是延后的，改成挂起一刻再判。
- **R1-L1** `reason` 把 “above elevation limit” / “below depression limit” 也映射到“超出俯仰限位”（R_REACH）。纯测试 + 变异。
- **R1-L2** 没收下时，CBC 交回的若是我们那发弹就放回它（不再另放拷贝，免得多出一发）；交回的是别的东西（推出的空药筒）就和拷贝一起留在车上。在 `CrewLoadStep` 里，台架门 `crew-cancel-keeps-pushed-case`。
- **R1-L3** 见 §6.2：门在刻 START 计数，第 12 刻放行下车；测试台在刻 END 只数“仍在座且按着”的刻，所以日志写 11。阈值仍是 12，离线 11 / 12 边界已覆盖。
- **R1-L4** 已并入整合线 `7fbac5b7d`，交接文件冲突已手工合并。

### 3.7 代码审查 r2（§8.8）与用户接管范围后的修改（11-18，执行者）
- **R2-H1** 卡头“不许碰”加注；§4 末尾申请改第 4 条，代码不变。整合会话已批准，逐位不变的测试见 §4 末。
- **R2-H2** 白打 AI 的弹：车组打出非自己装的弹 → 记到 AI 弹匣（§3.5“两套弹药的边界”）。共享改动只多 `GroundGunnery.chargeRound()`。
- **R2-M1** 两题已由用户 11-18 定下（§3.0），不再是“建议”。
- **审查复审要点 1**：接管那一刻车组不写（`mayWrite`），见 §3.5。
- **审查复审要点 2、3、4** 见 §3.5：交回路径、弹药边界、只认炮手座、驾驶位让位。
- **R1-M5** 单独占用光学炮镜也算亲手：新增只读的 `CannonScopeOccupancy.occupant`，原有方法不动。
- **用户接管范围**：战役单位 `OWNER_CAMPAIGN` / `CAMPAIGN_OWNED`（新语言键 `gun_state.7`）。
- **后端选择**：抽成 `CrewGunRules.pickIndex`，有纯测试和变异。

## 4 验收（不许删改；要改先在卡上申请）
1. 纯测试 `tools/ai/test_crew_rules.py`（真实 `crew/` 纯类经 javac）：
   - `shift`：11 刻松开 = TAP、12 刻 = HOLD；`decide` 全分支；`pick` 炮手优先、同级先到；`aimPoint` 命中 / 未中 / 非有限；`fireWindow` 就绪即发、40 刻超时、同一 `fireSeq` 不重发；`ammoToggle` 没有就不切；`CrewAmmoRules.pick` 各分支。
   - 变异 ≥ 8，全杀；原有 206 条照过；源码契约：`crew/`、`crew/client/` 不 import `ai.ground` / `vehicle.wheel`。
   - 回归：把 `shift` 改回“一按即下车”（`--old-shift`）至少一条失败。
2. `tools/ai/test_ground_gunnery.py`（真实 `GroundGunnery`，假炮座 + 按 `CrewAmmoRules` 计数的假容器）新增：
   - 容器里 2 发 AP + 2 个药筒 → 正好打出 2 发后不再装填，原因“没有弹药”；
   - 要 HE 但车里没有 → 仍装 AP，不凭空出 HE；
   - 未对准时 `fire()` 不发；对准稳定 2 刻后才发（开火闸未改）；
   - 原有各项照过（基线：变异 16/16、TAOV 替身 7/7）；新变异（“端口凭空造弹”）被杀。
3. 容器真客户端（TK-017 台；台上没有 TAOV，炮用记录用后端，同 P2）：
   - 场景：仿真坦克上驾驶员 / 炮手乘员各坐其位，玩家坐车长座；车内箱子放 CBC 炮弹与药筒（台上装 CBC 5.8.x + RPL；装不上就降级为假物品 id，写明）。
   - 测试客户端模组按真按键：轻按 Shift → 炮手视角开（日志 / 截图：镜头在炮耳轴世界点、角度 = 视线）、不下车；转动视线 → 服务端逐刻收到意图，记录后端收到世界坐标瞄准点（有限、在世界、方向与视线一致）；左键 → 一次开火请求（记录后端就绪后发出 1 次，`fireSeq` 不重发）；R → 弹种切换记录；HUD 截图显示车内 AP / HE / 药筒数与实际放入的一致。
   - 炮手被杀 → 状态 `NO_GUNNER`、视角退出、`release` 正好 1 次、之后左键不再发；按住 Shift 0.6 s → 下车；`/radar_crew leave` 下车。
   - 炮手视角开着时 `VehicleChaseCam.active()` 为 false。
4. 源码检查：不改已有 ID / NBT / 主通道；`crew` 通道协议为 `"2"`；`git diff` 中 `GroundGunnery`、`GroundTactician`、`GroundPlanner`、`GroundDriver`、`GroundPilots` 零改动；`GroundTurretMount`、`GroundGunLoader` 只有新增方法（现有 `insert` 委托新方法，行为不变）。
- 游戏内检查（运行待验，整模组构建后）：真 TAOV 结构炮塔 / CBC 炮座限速转动、按距离抬炮、开火扣实物、打完停火；与 AI 核心 / 炮镜互斥；炮手死后炮塔停住不乱转；多人同车只有一人操炮；专用服启动不加载客户端类。
- **审卡 8 申请（11-18，执行者；以上原文保留不动）**：
  - 第 2 条第 2 项（“要 HE 但车里没有 → 仍装 AP”）按审卡 H6 / Q8a 建议改为：**要 HE 但车里没有 → 不装填、不自动改装 AP、不凭空出 HE，原因“车内没有高爆”**。用户 11-18 Q8a 已确认不自动改装 AP。
  - 新增：
    - **A**：GV 台架里，交出后的炮座（命令清空）在任何角度下转速都是 0；车组侧只在 GUN / IDLE 碰炮座，被接管时不写（纯测试 + 容器“接管”核对）。
    - **B**：非车组座位（原版船）上 Shift 仍是一按即下车。
    - **C**：瞄准点方向与视线夹角 ≤ 0.5°；100 刻内意图到达 ≥ 95 次。
    - **D**：轻按 10 刻两端都仍骑乘（服务端日志记录看到的连续刻数）。
    - 另：GV 台架补 H5 两条，CBC 拒收 → 容器数不变；装填被取消 → 容器数、膛都不变。
  - **审查 R2-H1 申请**：第 4 条里“`GroundGunnery` 零改动”改为：“`GroundGunnery` 只允许 Q9 的改动：被 `GroundGunHold` hold 时不瞄、不装、不发（`tick` 提前返回、`why` 给 ‘crew has the gun’）；存 `tankId`；`crewOwned()`；`chargeRound()`。没被 hold 时行为不变，台架原有各门照过。” 原文保留。**整合会话 11-18 已批准**，条件是“不被 hold 时 AI 行为逐位不变，用测试钉住”：
    - 新门 `static:q9-unheld-ai-bitwise-identical`：同一条确定的轨迹（偏航的车体、移动目标、中途换目标、一段无目标、装填与开火），分别用 `origin/integrate-20261014` 的 `GroundGunnery` 和本分支的跑，逐行比较每条命令、每次装填、每发、每 25 刻的原因 / 误差 / 弹数；
    - 结果 1507 行逐字相同（命令 1138、装填 266、开火 6、原因 96）；
    - 两条改坏未 hold 行为的变异（放开重同步每刻都做、未 hold 时也给 “crew has the gun”）都被这一门杀掉。
  - **用户 11-18 Q8b / Q9 后新增**：
    - **E**：没装引信的 HE 计入可用 HE、照常装填（容器：箱里 1 发有引信 + 1 发无引信，计数 HE = 2）。
    - **F**：AI 的炮，NPC 炮手或玩家只坐车长座 → AI_OWNED、不接管；玩家坐炮手座 → 接管（IDLE / GUN），每刻 `take`；TAOV 炮控器 → TAOV_OWNED，不接管；玩家离开炮手座 → AI_OWNED，`letGo`，不写停转（容器 + 纯测试）。
    - **G**：离线台：被 hold 时 AI 火控 0 条命令、0 次装填、0 发；放开当刻 AI 立即发命令并重新瞄上；租约 40 刻未续自动失效；车组自己的火控不受影响；未来时间戳不算 hold。
    - **H**（用户 11-18 接管范围）：战役单位上玩家坐炮手座 → CAMPAIGN_OWNED，不接管、不 `take`，不写停转（纯测试 + 容器）。
    - **I**（R2-H2）：接管 / 放开循环 10 次，车组打出的 AI 弹不超过 AI 弹匣余量，AI 弹匣相应减少；不记账的变异要被杀（离线台）。
    - **J**（复审要点 1）：接管那一刻车组不写炮座（纯测试 `mayWrite` + 变异）。
  - 不改的地方：第 3 条“`release` 正好 1 次”是指炮手阵亡那一次停转；本次场景另加了“接管”，所以总计 2 次 release、其中 1 次停转，§6.2 照实写。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号见 `git log feat/crew-p3-gunner`（§6.0）
- [x] 编译通过：测试台真 MC 类路径（`crew/`、`crew/client/`、mixin、`client/vehcam`）；`crew/backend` 与 `ai/ground/gun` 的新增方法只在整模组编（容器缺 TAOV），**待 Grok 构建**
- [x] 纯测试 / 变异 / 回归、GV 台架通过数（§6.1，`tools/ai/crew/logs/p3-offline.txt`）
- [x] 回归测试在旧代码上失败：离线 `--old-shift`；容器去掉 Shift mixin 的对照（§6.2）
- [x] 无吞异常（镜头失败沿用 CAM-1 的“停用 + 带堆栈记一次日志”）；`CrewGun` / `CrewShiftGate` / `CrewAmmoStore` / 后端的表在停服、删船、回池时清
- [x] 协议：`radaraddon:crew` 1 → 2；存档键 / 注册 ID 未改
- [x] 与整合线冲突文件（§6.0）
- [x] TK-018 不变量逐条对照（§6.3）

## 6 结果（执行者填）
### 6.0 提交与改动
- 基线 `integrate-20261014@959a12920`，分支 `feat/crew-p3-gunner`：卡 `95699b969`，第一版实现 `803b343d3`，审卡 `6c53dcf68`，并入整合线 `6d0b11a6b`，按审卡修改 `5d4f5909e`；按用户 11-18 Q8b / Q9 修改见本卡所在提交。
- 新增（`crew/`）：`CrewGunIntent`、`CrewGunRules`、`CrewAmmoRules`、`CrewAmmoStore`、`CrewGun`、`CrewGunBackend`、`CrewGunReadout`、`CrewGunPacket`、`CrewGunStatusPacket`、`CrewShiftGate`；`crew/client/`：`CrewGunKeys`、`CrewGunView`、`CrewGunHud`；`crew/backend/`：`GroundGunBackend`、`CrewAmmoPort`；`mixin/MixinPlayerCrewShift`。
- 修改：`CrewNetwork`（协议 2，id 1 / 2）、`CrewEvents`（Shift 计数在刻 START，`CrewGun.tickEnd` 在 `CrewDrive` 之后，停服清）、`CrewSeats`（删船 / 回池时 `CrewGun.shipGone`；`log` 改 public 供后端用）、`CrewCommands`（`leave`）、`mixins.radaraddon.json`（加一行）、`client/CameraOwnership`、`client/vehcam/VehicleChaseCam`（炮手视角让位，各一行）、语言键 zh / en 各 23 条。
- 共享文件（只加，默认行为不变）：
  - `GroundTurretMount.idle()`；
  - `GroundTurretMount.insertItem(ItemStack, boolean simulate)`：卡里没列，是 `CrewAmmoPort` 需要的薄封装，转调 `GroundGunLoader.insertStack`；
  - `GroundGunLoader.insertStack(..., simulate)`：原 `insert` 改为先造物品再调它（simulate = false），返回值判定同前；
  - `ScopeTaovBridge.taovHold` + `ScopeTaovBridgeInner.taovHold`（H3，只读）。
- **共享文件，用户 11-18 Q9（AI 侧的门；不被 hold 时行为与原来一致）**：
  - 新增 `ai/ground/gun/GroundGunHold`（纯，按船号的租约）；
  - `GroundGunnery`：存 `tankId`；被 hold 时 `tick` 直接返回、`why` 给 “crew has the gun”；放开后从当前姿态重新起算；`crewOwned()`；
  - `GroundTurretMount`：被 hold 时 AI 的端口不驱动炮座、不改 TEL 转速，放开后丢掉旧命令；`crewOwned()`；
  - `GroundTacGun.coax`：被 hold 时不打。
- 后端可挂多个：`CrewGun.register(backend, priority)`；`CrewGunBackend` 加 default `take` / `letGo`。
- 会话的 tick 数据改为顶层类：`CrewGunSession`、`CrewGunLast`、`CrewGunCand`。
- 新状态 `TAOV_OWNED`（6）、owner `OWNER_TAOV`（3）；语言键 `gun_state.2` 改文本、`gun_state.6` 新增（zh / en）。
- 与卡的出入（§3 未改，记在这里）：
  - `INTENT_FRESH` 4 → 20 刻。容器第一次跑时，视角刚开客户端卡了一下，4 刻窗口把炮释放了一次；关视角本来就会显式发包。
  - 后端只接 CBC 炮座（`findMountPublic` 本来就排除 TEL），所以 HAND 只判炮镜认领；TEL 炮位不在本卡范围。
  - 选了 HE 但车上没有：第一版装 AP（验收 2 原文），审卡后改为不装（§3.4 H6，已在 §4 末申请；用户 11-18 Q8a 确认）。
  - 无引信 HE：审卡后一度不计，用户 11-18 Q8b 定为照算。
- 测试台用 CBC 5.8.2（Modrinth，自带 RPL），没有降级。

### 6.1 离线（编译通过 + 台架；`tools/ai/crew/logs/p3-offline.txt`；审卡修改后重跑）
- `test_crew_rules.py`：248/248（P3 新增 42 条，含 Q9 4 条、r1 2 条、r2 / 战役 3 条）。变异 115/115 全杀，P3 新增 31 条：
  - Shift 轻按 / 按住边界；AI / 亲手优先；无炮手；炮手优先；
  - 未中点；方向未归一；yaw 符号；开火窗口超时 / 未就绪 / 无按键；
  - 弹种切换；HE / 药筒凭空出；HE 用完改装 AP；无药筒先取弹；
  - 膛状态判收下；`holdsMount` / `stopOnRelease`；“没有高爆”原因；意图俯仰限位；
  - Q9：玩家炮手不接管、TAOV 被接管、玩家炮手压过亲手；
  - r1：俯仰限位原因落到“暂时不能开火”、用炮时 owner 缓存仍 20 刻；
  - r2：战役单位被接管、接管当刻就写、后端仍在时也换。
  - 层契约通过：`crew/`、`crew/client/` 不引用 `ai.ground` / `vehicle.wheel`，`crew/` 不引用 TAOV。
- `--old-shift`（一按即下车）：失败 1 条，符合预期。
- `test_ground_gunnery.py`：ALL PASSED (118 gates)。新增 19 门（Q9 6 门、r1 2 门、未 hold 逐位不变 1 门见下）。装填一律经真的 `CrewLoadStep`（R1-M2），台架只模拟容器与 CBC 炮闩：
  - 2 发弹 + 2 个药筒正好 2 发；弹 3 个、药筒 1 个只打 1 发，不多取弹；
  - HE 用完不装；HE 有就装 HE；
  - 未对准不发（第一发在第 101 刻，未对准就打出的 0 发）；
  - CBC 拒收 → 容器数不变、一件都没取、400 刻内预检 80 次（按 5 刻重试）；装填被取消 80 次 → 容器数、膛都不变，结果码全是“没收下”；
  - r1：取消时 CBC 推出空药筒 → 弹放回、空药筒也留车上；正常装填推出的空药筒留车上；
  - 膛里已有弹、无药筒 → 等待，不造药筒；
  - 交出后的炮座转速为 0（8.5-A）。
  - Q9（`GroundGunHold` 真类）：
    - 被 hold 300 刻：AI 火控 0 条命令、0 发、空膛不装；`fire` 被拒，原因 “crew has the gun”；
    - 放开当刻 AI 发命令，17 刻后重新瞄上（目标 3 km，车组转开 20°）；
    - 租约只续 1 次 → 第 41 刻 AI 重新写；
    - 车组自己的火控（`crewOwned`）被 hold 时照常瞄准；
    - 未来时间戳不算 hold；
    - R2-H2：AI 弹匣 3 发、车上没有实物，接管 / 放开 10 次 → 只打出 3 发，全记到 AI 弹匣上，剩 0。
  - 未 hold 时与整合线逐位相同：1507 行轨迹逐字一致（§4 末 R2-H1）。
  - 变异 36/36，新增 20 条都被杀：
    - 造药筒、造 HE、HE 改 AP、无药筒取弹、任何回包都算收下（这几条改由装填结果码杀：库存本身挡住了凭空造弹，计数看不出差别）；
    - r1：弹和拷贝都放回、丢推出的空药筒、丢正常的空药筒、不做预检、不按 5 刻重试；
    - Q9：tick 不看 hold、fire 不看 hold、放开不重新起算、车组也被 hold、租约不过期、未来时间戳算 hold；
    - r2：AI 的弹白打（不记账）、每发都算车组自己装的；
    - 未 hold 行为被改：放开重同步每刻都做、未 hold 时也给 “crew has the gun”。

### 6.2 容器真客户端（运行已验，TK-017；`tools/ai/crew/logs/p3-gun.txt`，测试台 `tools/ai/crew/realvs/p3/`；审卡修改后重跑）
场景：P1c 仿真坦克，车内**双箱子**（R1-M1）放 3 发穿甲、2 发高爆（1 发有引信、1 发没有）、4 个满药筒；驾驶员、炮手乘员入座，玩家坐车长座；镜头为第三人称（CAM-1 跟车镜头在工作）。测试客户端按真键位。炮用记录用后端，弹药计数与取弹走真实的 `CrewAmmoStore`。**21 项全部 PASS**：
- 箱子计数 3 / 2 / 4，与状态包、HUD 一致；无引信那发也算 HE（Q8b，验收 E）。
- **R1-M1 回归**：同一驱动换回修前的 `CrewAmmoStore`，双箱子计成 6 / 4 / 8，判 FAIL（`tools/ai/crew/logs/p3-gun-double-chest-before-fix.txt`）。
- 另有一轮与火控变异测试同时跑、CPU 被抢：首次轻按服务端只看到 1 刻，开火推迟，“意图到达”92/100、“换弹取实物”比检查晚 66 ms，两项 FAIL。单独重跑 20/20 PASS（即上面这轮）。
- 轻按 Shift（原版潜行键按 3 刻）：服务端看到连续 3 刻，视角开，两端都没下车；镜头与瞄准点距离 0.000；`VehicleChaseCam.active()` 由 true 变 false。
- 转视线 30°：瞄准点与玩家视线差 0.43°（≤ 0.5°，8.5-C）；100 刻内意图到达 100 次（8.5-C）。
- 左键一次 → 开火 1 发，`fireSeq` 不重发；R → 下一发 HE；开火 60 刻后装填从箱子取出 1 发高爆和 1 个药筒（剩 3 / 1 / 3）。
- 接管（8.5-A / B1 / H3）：记录用后端把 owner 改成“亲手”5 刻 → 状态 HAND_OWNED，release 1 次、**不写停转**；视角自动关。
- 炮手被杀 → 状态 NO_GUNNER，视角保持关闭，跟车镜头恢复；release 再 1 次，这次停转（共 2 次 / 1 次停转）；之后左键不开火。
- 8.5-D：轻按 10 刻 → 服务端看到连续 10 刻，客户端、服务端都仍骑乘。按住 25 刻 → 服务端门在第 12 刻放行下车（测试台在刻 END 只数“仍在座且按着”的刻，日志记到 11 刻，见 R1-L3）。重新坐上后 `/radar_crew leave` → 下车。
- 8.5-B：原版船上 Shift 3 刻 → 立刻下船（mixin 只拦乘员座）。
- **Q9（验收 F）**：记录用后端把 owner 设成我们的 AI，原炮手已阵亡。
  - 玩家坐车长座 → AI_OWNED，不接管；
  - 坐炮手座 → IDLE，15 刻里 `take` 15 次，不瞄准，不写停转；
  - 换成 TAOV 炮控器 → TAOV_OWNED，`letGo`，不写停转；换回 AI → 又接管；
  - 换成战役单位（用户 11-18，验收 H），玩家仍坐炮手座 → CAMPAIGN_OWNED，`take` 0 次，`letGo`，不写停转；换回 AI → 又接管；
  - `/radar_crew leave` 离座 → 车上已没有玩家，会话结束（状态 −1）；`letGo`，不写停转。
- HUD 截图：`tools/ai/crew/realvs/p3/p3-sight.jpg`（第一版实现时截，HUD 布局没变）。
- **回归 + H2 降级**：同一驱动，测试台 mixin 配置去掉 `MixinPlayerCrewShift`。服务端 WARN“Shift hold hook is not woven”；轻按 Shift 直接下车，之后瞄准、开火、换弹、接管、炮手阵亡、10 刻轻按各项随之 FAIL（`tools/ai/crew/logs/p3-gun-without-shift-mixin.txt`）。

### 6.3 TK-018 不变量对照
- 0：炮手实体只用来判存活；瞄准和开火都是 `GroundGunnery` 的虚拟计算。
- 1 / 3：会话、意图、Shift 计数、弹数缓存、后端炮表在停服、删船、回池时清；意图过期 20 刻释放。
- 4b：`crew/` 只经 `CrewGunBackend`，层契约测试通过。
- 6：炮镜认领、TAOV 炮控器绑定并在用 → 让位；AI 核心或 GV 火控 → 只有 NPC 炮手时让位，玩家坐炮手座则接管，AI 经 `GroundGunHold` 不写（用户 11-18 Q9，单写者）；让位时不写炮座（B1）；一船一个瞄准者。
- 10：瞄准点与瞄准原点都过 `inWorld`。
- 11：炮座仍由 `GroundTurretMount` 按 TAOV 控制律驱动；俯仰限位走 `GroundGunnery`。
- 12：容器只经 `ExistingBlockEntities` 扫描。
- 13：开火走 `fireShot`。
- 14：通道 2，服务端校验在座、同船、有限值、`seq` 递增（重开视角 / 登出后重置），每刻最多 3 包。
- 15：新类全部顶层；客户端只经 `DistExecutor` 进入。
- 16：键可改（Shift 读原版潜行键，另有未绑定的视角键），按住下车 + `leave` 兜底，代码下车不经 mixin；mixin 未织入时 WARN 并按原版下车。
- 17：弹药取实物。

### 6.4 运行待验（整模组构建后，游戏内）
- 真 TAOV 结构炮塔 / CBC 炮座：限速转动、按距离抬炮、开火扣实物、空药筒回箱、打完停火、炮手死后炮座停转（`idle`）。
- 与 AI 核心 / 炮镜 / TAOV 炮控器互斥（`taovHold` 认的类型：AI、自动、玩家炮控器；它们是否都继承 `CannonControllerBlockEntity` 待游戏内确认）；多人同车；专用服启动。
- CBC 拒收、我们的 `MixinCannonMountPointInsert` 取消装填时容器数不变。GV 台架驱动的是真的 `CrewLoadStep`（R1-M2），CBC 一侧是台架模型，真 CBC 待验。
- **必查（R1-M4）**：正常装填时容器少 1，膛状态在同一刻变化，日志里没有 `not taken by the breech`。若 CBC 延后一刻才改膛，`CrewLoadStep` 改成挂起一刻再判。
- 两格以上的 Create 保险库只计一次（R1-M1；容器台只测了双箱子）。
- `crew/backend` 与 `GroundTurretMount` / `GroundGunLoader` / `GroundGunnery` / `GroundTacGun` 改动的整模组编译（Grok）。
- Q9 真 AI：带 AI 核心 / GV 火控的车，玩家坐炮手座后 AI 不再转炮、不开火、同轴不打；接管那一刻车组不写，下一刻停住炮座再瞄；离座后 AI 立即重新瞄准；车组打出 AI 装的那发后 AI 弹匣减 1。
- 战役单位识别（`CampaignGroundTanks.byShip` + 存档只读查询）：在真战役坦克上坐炮手座，不接管。
- 单独占用光学炮镜时，车组让位（R1-M5）。

## 7 风险与未知
- 用户 11-18：炮塔判定以后改用自制“炮塔装载器”，不再用 CBC 原装炮座，由新会话 TURRET-1 做（session_01AcTM7NnnYVpQoXMGdj6qam，分支 `feat/turret-loader`）。本卡职能层只经 `CrewGunBackend` 接口，到时加一个后端即可；`GroundGunBackend` 是过渡后端。
- TAOV 炮控器：审卡 H3 后，凡是绑了这门炮的炮控器都按“占用”处理（玩家炮控器没运行的除外）。玩家自造的 TAOV 炮塔若常设一个 AI / 自动炮控器，车组就一直不接管；需要时再细分。
- 炮手视角里鼠标灵敏度不随倍率缩放（8× 时偏快），本卡不做，玩家可调灵敏度；不合适再开卡。
- `spawnOffset` 按炮管长度算，CBC 构件 API 的块遍历若在本版本不可用，回落 4.0，出弹点与准星会差一节炮管长，游戏内看。
- 台上没有 TAOV：真炮的转动与开火只能整模组构建后游戏内验（运行待验），容器只证输入链、视角、HUD、弹药计数与会话生命周期。

- **R3-L1 已知行为（审查 r3 允许写明）**：车组自己装进膛的弹，如果中途交出炮（关视角或离座，`release` 丢掉 `Gun`）后再接回，新建的 `CrewLoadStep` 不知道这发是车组装的，打出时会多扣 AI 弹匣一发。玩家不吃亏，AI 少一发，属于安全方向。没有跨接管保留“自己装的”标记，因为交出期间 AI 也可能已经打掉、换过膛里的弹，保留反而可能让 AI 的弹被白打。
- **R3-M1**：已按整合会话的条件加了逐位比对门（§4 末 R2-H1）：整合线基线的 `GroundGunnery` 在单独的进程里编译运行，效果等同于放到另一个包。审查建议的变异“未 hold 时也重置 `nextSolve`”被“每刻都重同步”这条覆盖（它每刻重置 `nextSolve`、`cmdInit` 和上次发送的角度），由该门杀掉。

## 8 审查结论（审查者填，写明实际模型）
- 审查者：Opus 5.5 审卡会话（claude-code 远程，11-18），只审卡、未写代码。读：本卡、PL-020、TK-018、`GroundTurretMount` / `GroundGunLoader` / `GroundGunnery` / `GroundMountServo`、`WorldShipRayClip`、`CrewNetwork`、`ScopeTaovBridge`、`MixinLocalPlayerLandingPodSneak`、`MixinCannonMountPointInsert`、`mixins.radaraddon.json`。
- 交付物：`feat/crew-p3-gunner@95699b969`，`merge-base` = `959a12920` 与卡头一致；`git merge-tree` 对 `origin/integrate-20261014@49d054e2` 无文字冲突。整合线已前进（CAM-1b，`VehicleChaseCam` +93 行）。
- **结论：修后可开工。** 架构（职能层 / 后端分层、复用 `GroundGunnery` 不改开火闸、独立通道升 2、Mixin 只拦轻按）方向对；下面 1 条阻断 + 5 条高须先在卡上改掉（改卡即可，不用写代码），执行者改完由本审查者复看 §3 / §4 差异一次再开工。

### 8.1 阻断
- **B1 `GroundTurretMount.idle()` 停不住炮塔，且只读也会写炮座（TK-018 #6 单写者）。** 证据：`GroundTurretMount.resolve()`（L104 起）每刻首次被任何 getter（`bore()`、`gun()`、`pitchRange()`、`ship()`…）调用时都会走 `layMount()`（L215），按 `servo.cmdYaw/cmdPitch` **写** `setSpeed`。场景①：炮手死 → `release` → `idle()` 写 0；下一刻 `readout`/状态包/`present` 经同一实例读 `bore()` → `layMount` 按旧命令把转速写回 → 炮塔继续转到旧角度，违反 §1.6“炮塔停住”。场景②：AI 核心或炮镜接管后，车组仍每 5 刻经自己的 `GroundTurretMount` 实例读状态 → 每刻写 0 或旧命令，和 AI / 玩家炮镜抢同一个炮座接口。修法（写进 §3.1 / 共享文件条）：`idle()` = 清 `servo.cmdYaw/cmdPitch = NaN` **并**写 0（`GroundMountServo.step` 对 NaN 已输出 0，之后 resolve 也只会写 0）；TEL 路径把目标角设为当前角；车组侧 **只在 owner==FREE 且本车组持有会话时** 才持有 / 调用 `GroundTurretMount`；`present` / `owner` / 状态包读数一律走无副作用路径（`findMountPublic` + `GroundGunLoader.bore(cannon)` + `poce` 角度），不经 `GroundTurretMount`；owner 由 FREE 变为 AI / HAND 时只丢弃 `GroundGunnery`，**不再写** `idle()`（新写者已在写）。验收补一条（见 8.5-A）。

### 8.2 高
- **H1 Shift 链的事实与本仓经验冲突，客户端路径没设计。** 卡 §2 写“服务端 `rideTick` 见到就 `stopRiding`”，但仓里 `mixin/client/MixinLocalPlayerLandingPodSneak` 注释为“客户端 `LocalPlayer.rideTick` 潜行会本地 `stopRiding`”，并对 `LocalPlayer.wantsToStopRiding`（`m_203429_` / `m_6149_`，`require=0`）单独拦截。若客户端有本地路径：只拦 `Player` 而服务端表 `CrewShiftGate` 在客户端为空 → 轻按时客户端本地下车 / 清 `input.shiftKeyDown`，服务端仍坐着，镜头与座位不同步，或服务端永远数不到 12 刻。修法：开工前用 `mcdev/official2srg.tsrg` + 反编译核实 1.20.1 `Player.rideTick` / `LocalPlayer.rideTick` / `LocalPlayer.wantsToStopRiding` 的真实分支并写进 §2；客户端也要拦（客户端门 = `CrewGunView` 自己的按住计数，坐 `CrewSeatEntity` 且 < 12 刻 → false），服务端门照旧；两端用同一常量。§4.3 加“轻按 11 刻：客户端与服务端都仍骑乘（两端 `getVehicle()` 日志）”。
- **H2 Mixin 降级没写。** `mixins.radaraddon.json` 为 `required: true`、`defaultRequire: 1`：签名对不上会在 `Player` 类加载时整服崩溃。修法：`require = 0`，用 `@Unique` 标记接口（Mixin 给 `Player` 加接口）在启动时检测是否织入；未织入 → 打一条 WARN，车组侧把“轻按 = 视角”关掉（Shift 恢复原版一按即下车），视角键改用非 Shift 键并提示玩家改键。这样任何情况下玩家都能下车（TK-018 #16）。
- **H3 owner 漏了 TAOV 自己的炮控器（#6 单写者）。** 卡只把 `ScopeTaovBridge` 认领、TEL 炮位坐人算 HAND；TAOV 的 `CannonControllerBlockEntity` 在**玩家坐 TAOV 炮控座**时、以及 `AutoPlayerCannonController` / AI 炮控（仓里 `MixinAutoPlayerCannonTargeting`、`MixinAIBigCannonTargeting` 已在改它们）自动瞄时都会写同一炮座接口。§7 只推断了“没玩家时不写”。修法：§3.1 `owner` 增加“本炮座绑定的 TAOV 炮控器有玩家乘坐或处于自动 / AI 瞄准 → HAND / AI”，经已有的 TAOV 反射桥判（不新写 TAOV Mixin，遵守“不许碰”）；判不出来时按“占用”处理（车组让位、提示原因），宁可不接管也不双写。游戏内检查项加“TAOV 炮控座坐人时车组不转炮”。
- **H4 状态包 `float sx, sy, sz` 装船坞坐标会丢精度。** `sightLocal` 是船坞坐标（2.8e7 量级），float 只有 24 位尾数，精度约 2 格 → 镜头每次刷新跳 1–2 格（REVIEW 必查“船坞 / 世界坐标混用 2.8e7”）。修法：改发相对船 `positionInShip`（或炮座方块）的偏移（float 足够），或直接发 double；客户端再经船渲染变换到世界。同理服务端射线起点必须是同一个瞄准点（见 M4）。
- **H5 装弹“是否收下”的判据会吞弹 / 刷弹。** 现有 `GroundGunLoader.insert` 用 `left != stack` 判收下；本仓 `MixinCannonMountPointInsert` 会在 `loadProjectile` / `loadCartridge` HEAD 取消（void 方法，`bigCannonInsert` 继续往下走并返回非原栈）→ 弹实际没进膛却报“收下”。AI 虚拟弹匣无所谓，实物弹会**从箱子扣掉后消失**。反向：CBC 改了入参栈（shrink）再原样返回 → 判“没收下”放回容器 → 膛里一发 + 箱里一发 = 刷弹。修法：`insertStack` 以**膛状态变化**为准（调用前后 `GroundGunLoader.bore`：EMPTY→SHOT 或 SHOT→READY 才算收下），先 `bigCannonInsert(simulate=true)` 预检再 `take`；调用前留拷贝，未收下只放回拷贝；返回的非原栈只有在膛状态确有变化时才当作推出的空药筒。`insert`（AI）照旧丢弃，行为不变。§4.2 加两条：“CBC 拒收（加载冷却中）→ 容器数不变”“Mixin 取消 `loadProjectile` → 容器数不变、膛不变”。
- **H6 §4.2 第 2 条与 §1.3 / §3.1 自相矛盾。** §4.2“要 HE 但车里没有 → 仍装 AP”；§1.3“没有那种弹就不切”、§3.1 `CrewAmmoRules.pick`“HE 没了不自动改装 AP，提示”。另 §4.2 第 1 条要原因“没有弹药”，但 `GroundGunnery` 的 `ammo` 给了 `Integer.MAX_VALUE`，`why()` 永远不会报 `out of ammo`（只会报 `reloading`）。修法：按 §3.0 申请改验收：统一为“选了 HE 但 HE 用完 → 不自动改装 AP、不装填、原因‘车内没有高爆’；R 切回 AP 即恢复”（或用户定为自动改 AP，见 8.6 Q8a），并写明“没有弹药”原因由 `CrewGunReadout.reasonKey` 按 `CrewAmmoStore` 计数给出，不来自 `GroundGunnery.why()`。验收改动须在卡上记录申请。

### 8.3 中
- **M1 装弹要成对。** `reload()` 先插弹丸再插药筒；车里有弹无药筒时会取出一发弹丸卡在膛里（`BORE_SHOT`），HUD 计数少 1。`CrewAmmoRules.pick` 在 `BORE_EMPTY` 时要求“弹丸与满药筒都有”才取弹丸。
- **M2 药筒与引信。** “装满的 `big_cartridge`”写死为 `Power == GroundGunLoader.CARTRIDGE_POWER`（4）；低装药会让实际初速 ≠ `spec.muzzleBpt`，火控必偏。`he_shell` 没有 `BlockEntityTag.Fuze` 是哑弹：计数时分开（无引信 HE 不计入可用 HE，HUD 提示），或用户定可用（8.6 Q8b）。
- **M3 `seq` 递增在重连 / 重开视角后会锁死。** 客户端重连后 seq 从 0 起，服务端按玩家记的旧 seq 会拒收所有包。规定：每玩家 seq 在登出、换维度、视角 view=false→true 时重置；会话由合法的 `view=true` 包创建（写明“该船有会话”是什么时候建立的）。另加速率上限：每玩家每刻只保留最新一包，超过 ~3 包 / 刻丢弃并计数。
- **M4 视差。** 客户端准星在 `sightLocal`（炮耳轴上方），服务端射线起点写的是“炮耳轴世界点”；两条射线不重合，近距离（< 50 m）瞄准点与准星明显错开。统一：服务端射线起点 = 同一个 `sightLocal` 世界点，`aimPoint` 再交给火控（火控本身从炮口算）。
- **M5 `CrewGun` 与 `CrewDrive.tickEnd` 的先后。** 两个 ServerTick END 订阅者之间 Forge 不保证顺序；改为 `CrewDrive.tickEnd` 末尾调用 `CrewGun.tick`，或给出 `EventPriority`。
- **M6 基线已旧。** 整合线已到 `49d054e2`（CAM-1b 改 `VehicleChaseCam` / `VehicleCamRules`）。开工前 rebase，并按新代码重核 §2 的 `eligibleShip` / `CameraOwnership` 行号与让位写法。
- **M7 后端按船号的静态表也要清。** §3.1 只写了 `CrewGun` 会话表；`GroundGunBackend` 每船一个 `GroundGunnery` / `GroundTurretMount` 的表、`CrewAmmoStore` 缓存（方块实体位置）同样按 #1 在回池 / 删船 / 停服清、新车先删旧条目；`CrewShiftGate`、seq 表在登出 / 停服清。`take` 必须当场重新取方块实体与物品能力，不用缓存句柄。

### 8.4 低
- **L1** 视角键默认左 Shift 与原版潜行键同键，控制设置里会标红；建议不另注册 Shift 键，直接读 `options.keyShift`，额外提供一个默认未绑定的“炮手视角”键，玩家想换时再绑。
- **L2** 只扫“有物品能力的方块实体”太宽（炮座本身、漏斗、熔炉、Create 机构都可能暴露能力；空药筒可能被塞进奇怪的槽）。建议限定 `Container` 类方块实体 + Create 保险库，排除炮座与 CBC 结构。
- **L3** `INTENT_FRESH = 4` 刻：卡顿 > 200 ms 时会 release→重接管来回，`release` 次数会多于 1；§4.3“正好 1 次”只在炮手死亡场景成立，写清楚。
- **L4** 状态包 HUD 计数每 20 刻扫一次，§4.3“HUD 与实际放入一致”应允许 20 刻沉降时间。

### 8.5 验收与容器台能证到哪
- 补验收（须在卡上申请后加入）：**A** GV / TAOV 替身台：`idle()` 后连续 3 刻再调 `bore()`，两个接口转速都保持 0；owner 变 AI 后车组不再写接口。**B** 真客户端：非车组座位（Create 座椅 / VS 船上座椅、登陆仓）上 Shift 仍是原版一按即下车（防 Mixin 误伤）。**C** 瞄准点方向量化：`(point − 瞄准点原点)` 与视线夹角 ≤ 0.5°；“逐刻收到意图”量化为 5 s 内 ≥ 95 刻。**D** 轻按 11 刻 / 按住 12 刻在真客户端（集成服）两端日志都核对。
- 容器台（TK-017，无 TAOV，记录用后端）能证：按键与 Shift 门（含客户端路径）、视角位置 / 角度、C2S / S2C 包与服务端校验、会话生命周期（炮手死、离座、回池、删船、掉线）、`release` 次数、HUD、`CrewAmmoStore` 计数（台上装了 CBC 时是真物品）、CAM-1 让位。**证不到**：限速转塔、按距离抬炮、真开火、`CrewAmmoPort` → `insertStack` 的扣实物 / 空药筒回收 / 拒收不吞弹（后端不在台上编）、与 AI 核心 / 炮镜 / TAOV 炮控器的真实互斥、专用服不加载客户端类。这些只能整模组构建后进游戏，报告里写“运行待验”；H5 的吞弹 / 刷弹两条至少要在 GV 台架用 `CrewAmmoRules` 假容器 + 假 `bigCannonInsert`（模拟拒收、模拟取消）先证。
- 射线开销：每操炮者每刻一条 ≤ 300 格射线；`WorldShipRayClip.clipWorld` 已按 `loadedChunk` 判、不加载区块（L92/L112/L330），满足 #12；未加载段按未命中 → 落到 `AIM_FAR`，可接受。

### 8.6 §3.0 各题建议（标★的须用户拍板）
- **Q6** 同意“轻按 = 视角，按住 0.6 s = 下车”，阈值 12 刻放常量。★用户确认：原版“一按即下车”的手感在车组座上变成 0.6 s 按住（坦克被打着火时下车也慢 0.6 s）。不阻塞开工，用户改阈值只改常量。
- **Q8** 同意车上实物、固定换弹时间、R 切弹种没有就不切。★Q8a：选了 HE 打光后要不要自动改装 AP（建议不自动，提示；H6 依此改验收）。★Q8b：没引信的 HE 算不算可用弹（建议不算，提示“缺引信”）。只认满装药药筒、空药筒回箱 / 掉落按卡执行，不需用户定。
- **Q9** 同意同车 AI 核心 / 战役 AI 优先、车组让位（与 P2 一致，单写者最简单）。★用户确认：玩家坐进带 AI 核心的车时是“车组让位”而不是“玩家接管 AI 的炮”（TK-018 #6“玩家亲手优先于 NPC”在这里不适用，因为车组炮手本身也是 NPC 代打）。不阻塞开工。
- **Q10** 同意炮瞄镜、贴炮耳轴、3× / 8×、无热像，车长视角留 P4。8× 下鼠标灵敏度偏快（§7）可留后卡。不需用户定。

### 8.7 复看 §3 / §4 与代码审查 r1（11-18，Opus 5.5 审卡会话；`feat/crew-p3-gunner@5d4f5909e`）
- **卡复看：通过。** §3.4 逐条对上 8.1–8.4；H1 以 javap 事实和容器日志为据（`p3-gun.txt`：轻按 3 刻、10 刻两端都还坐着），我这边容器里没有 `mc-forge-official-at.jar`，未亲自复跑 javap，按日志采信。§4 末的验收申请（第 2 条第 2 项改为“要 HE、车里没有 → 不装”，新增 8.5 A–D）**同意**；Q8a 用户若定为“自动改 AP”再改回。
- 交付物：基线 `merge-base` = `6d0b11a6b`（整合线现为 `7fbac5b7`）；`git merge-tree` 只有 `AGENTS_HANDOFF.md` 文字冲突（文档，合线时处理）。
- 本审查环境复跑：`test_crew_rules.py` 239/239，`--old-shift` 238/1（按预期失败）；`test_ground_gunnery.py` ALL PASSED（106 门），变异 21/21。`crew/backend`、`GroundTurretMount` / `GroundGunLoader` / `ScopeTaovBridgeInner` 新增部分本容器编不了（缺 TAOV），我按源码核过签名：`GroundGunSpec` 15 个参数顺序对、`GroundTurretMount.gun()/trunnionWorld()/shipId()`、`VsPhysics.pointToLocal/localBounds`、`ScopeTaovBridge.Claim` 均存在；TAOV 侧 `CannonControllerBlockEntity.all()`、`PlayerCannonControllerBlockEntity.running()` 只能等 Grok 编译。
- **代码结论：修后合。** 无阻断；1 高、4 中、4 低，由执行者修，修完我复审一次。

**高**
- **R1-H1 owner 缓存 20 刻，接管瞬间会两方同时写炮座（TK-018 #6）。** `GroundGunBackend.owner`（L162–174）把炮镜认领 `scopeHeld` 和 TAOV 炮控器扫描一起缓存了 `OWNER_TICKS = 20` 刻。玩家拿起炮镜，或启动 TAOV 玩家炮控器时，车组最多再按 GUN 写 20 刻（或在 IDLE 写 0），和 `ScopeTaovBridge` / TAOV 控制器抢同一个炮座接口，炮塔会抖约 1 s。修法：`scopeHeld` 每刻现查（只遍历在线玩家，开销很小）；TAOV 扫描可以继续缓存，但车组处于 GUN 时缩短到 ≤ 2 刻，或在缓存有效期内只要炮座角度出现非本车组命令造成的偏移就立即重扫。补一条纯测试或 GV 台架：owner 由 FREE 变 HAND 后，下一刻 `aim` 不再被调用。

**中**
- **R1-M1 弹数重复计数。** `CrewAmmoStore.handlers` 对每个方块实体取 `ITEM_HANDLER`：双箱子的两半在 Forge 1.20.1 下都会返回合并后的整箱处理器；Create 保险库多方块里每一块都返回整个保险库的处理器。结果 HUD 显示的 AP / HE / 药筒数会翻 2 倍到 N 倍，`R_NO_AMMO` 判断也会偏晚（`take` / `putBack` 取放的是真物品，不刷物品）。容器台只放了单箱，所以没测出来。修法：双箱只取主半边，或改用 `new InvWrapper((Container) be)` 只读本格；保险库只取控制器（`ItemVaultBlockEntity.isController()`），或按处理器身份 / 底层库存去重。§4.3 补一条双箱场景。
- **R1-M2 H5 的台架测的是仿写，不是真端口。** `test_ground_gunnery.py` 的 `CrewSim.insert`（L571–582）把 `CrewAmmoPort.insert` 的步骤用真实的 `CrewAmmoRules` 重写了一遍；真 `CrewAmmoPort` 的这些分支都没被执行过：`peek`、`insertItem(probe, true) == probe` 的身份判断、`copy` / `back` 处理、`RETRY_TICKS`。§6.1 的“GV 台架已证 H5”要改成“规则已证，端口逻辑为仿写”。建议把“预检 → 取 → 装 → 判膛 → 放回 / 留空药筒”这串步骤抽成 `crew/` 下的纯类，用函数接口注入炮座和容器操作，台架直接驱动这段真代码（REVIEW §3：断言的必须是真实代码）。
- **R1-M3 `ScopeTaovBridge.taovHold` 吞了 `Throwable`。** L46–50 遇到 TAOV 类签名变化（`NoSuchMethodError` 等）时静默返回 HELD，车组就永远让位，而且没有任何日志，无从排查。宁可让位的做法保留，但要带堆栈打一次 WARN（`warnOnce` 写法）。
- **R1-M4 正常装填的“同刻判膛”待验，判错会刷弹。** `CrewAmmoPort` 在 `insertItem` 之后同一刻读 `bore()`。如果 CBC 在真游戏里把弹写进膛要延后一刻，`accepted` 会判 false，把拷贝放回箱子，结果膛里一发、箱里一发。台架的 `Sim` 是同刻改膛，证明不了这一点。§6.4 运行待验要加一条必查：“正常装填：容器 −1、膛状态同刻变化、日志无 `not taken by the breech`”。若实测是延后的，就改成判定挂起一刻（留着拷贝，下一刻再判，判完再决定放回还是丢弃）。

**低**
- **R1-L1** `CrewGunRules.reason` 没映射 `GroundGunnery` 的 `"above elevation limit"` / `"below depression limit"`（`GroundGunnery` L287），会落到 `R_OTHER`“暂时不能开火”，而 §1.3 要的是“超出俯仰限位”。加两条 case 到 `R_REACH`，或新增一个原因并补语言键。
- **R1-L2** 装填被取消的那条路径里，CBC 若已推出空药筒（`back` 非空），现在只放回 `copy`，空药筒就丢了。在不收下的分支里，`back` 非空且不是原栈时同样 `keep`。
- **R1-L3** §6.2 说“按住 25 刻，服务端在第 12 刻下车”，日志 `p3-gun.txt` L162 却是“Shift press seen for 11 t (still riding false)”。请写清测试台计数和门计数的差一（门在刻 START 计数，台在下车前一刻停止计数），确认真实阈值仍是 12；离线 11 / 12 边界已覆盖。
- **R1-L4** `AGENTS_HANDOFF.md` 与整合线 `7fbac5b7` 有文字冲突，合线前 rebase 或由合线者处理。

**已核实无问题（摘要）**：`present` / `owner` 不碰 `GroundTurretMount`，`release(stop=false)` 什么都不写，`idle()` 清命令后 `resolve` 只会写 0（B1 修好）；Mixin `require = 0`，未织入时 WARN 加提示，有对照日志（H2）；客户端只经 `DistExecutor` 进入，键位默认未绑定，Shift 读原版潜行键（L1）；C2S 包每刻限 3 个，`seq` 在登出 / 换维度 / 重开视角时重置（M3）；瞄准点以座位方块为偏移，服务端射线起点与客户端准星同点，容器测得偏差 0.000（H4 / M4）；射线经 `WorldShipRayClip` 只读已加载区块（#12）；`CrewGun` 的表在删船 / 回池 / 停服时清（#1 / #3）；主通道未动，`crew` 协议为 2。

### 8.8 代码审查 r2（11-18，Opus 5.5 审卡会话；`feat/crew-p3-gunner@233c150ea`）
- 交付物：`merge-base` = 整合线 `7fbac5b7d`；整合线现为 `f561754fe`，`git merge-tree` 只有 `AGENTS_HANDOFF.md` 文字冲突（文档，合线时处理）。
- 本审查环境复跑：`test_crew_rules.py` 245/245，`--old-shift` 按预期失败；`test_ground_gunnery.py` ALL PASSED（116 门），变异 32/32；层契约通过。`crew/backend`、`ai/ground` 改动仍待 Grok 整模组编译。
- **r1 各条（§3.6）核对：全部已修。**
  - H1：炮镜每刻现查，TAOV 扫描在车组用炮时只缓存 2 刻。
  - M1：容器只读本格（`InvWrapper`），保险库只认控制器；容器台换成双箱子后计数正确（修前 6/4/8，修后 3/2/4）。
  - M2：装填整串在 `crew/CrewLoadStep`，游戏端口和台架跑同一段代码。我逐分支读过：不收下时只放回一件（CBC 交回的那件是我们的就放回它，否则放回拷贝），推出的空药筒留在车上，没有吞弹或刷弹的路径。
  - M3：异常时带堆栈 WARN 一次。
  - M4：已列入 §6.4 必查。
  - L1：俯仰限位映射到 R_REACH。L2–L4 已修。
- **Q9 接管设计（§3.5）核对**：
  - 租约 `GroundGunHold` 按船号存，删船 / 回池经 `CrewGun.shipGone` → 各后端 `forget` → `release` 清掉，停服 `clear`（#1 / #3 满足）。
  - 被 hold 时，AI 一侧的写入点全被关住：`GroundGunnery.tick` / `why`、`GroundTurretMount.layMount` 与 TEL `setServo`、`GroundTacGun.coax`。我用 grep 核过 `ai/` 下没有别的路径直接调 `command / fire / insert`。
  - 交接当刻至多各写一次，没有持续双写；放开后重新同步有变异测试守着。
  - TAOV 炮控器不接管。
- **结论：修后合。** 无阻断；2 高、1 中，执行者修，我复审一次。

**高**
- **R2-H1 改了 `GroundGunnery`，但验收第 4 条和卡头“不许碰”都没申请改。** 卡头写着“不许碰 `GroundGunnery` 的稳像与开火闸（GV-17 定为不改）”，§4 第 4 条写着“`git diff` 中 `GroundGunnery` … 零改动”。现在的改动：`tick` 开头被 hold 时提前返回，`why()` 多一条“crew has the gun”，构造函数多存 `tankId`，新增 `crewOwned()`。没被 hold 时行为不变（台架原有各门照过），而且这是 Q9 的必要改动，方向我认可。但 REVIEW 规定验收不得删改，要改须先在卡上申请。修法：在 §4 末尾补申请，把第 4 条改成“`GroundGunnery` 只允许 Q9 的 hold 门（被 hold 时不瞄、不装、不发；没被 hold 时行为不变，台架原有各门照过）”，卡头“不许碰”同步加注，交整合会话认可。不用改代码。
- **R2-H2 AI 装进膛的那发，车组可以白打，坐下 / 离座反复刷能无限白打（违反 TK-018 #17）。** 场景：AI 坦克膛里是 AI 用虚拟弹匣装的 READY 弹，玩家坐上炮手座接管。车组火控是新建的，`reloadDone` 为初值，`loaded()` 为真，直接把这发打出去。AI 的 `ammo` 只在 AI 自己开火时才减，所以玩家离座后 AI 照常再装一发虚拟弹。这样坐下、打一发、离座、等 AI 装好，可以无限循环，每轮白得一发真伤害的炮弹，既不扣车上实物，也不扣 AI 弹匣（反方向：车组装的实物弹被 AI 打出去，玩家亏一件，可以接受）。修法任选一种：
  - (a) 车组打出一发不是自己装的弹时，记到 AI 弹匣上：给 `GroundGunnery` 加一个只减 `ammo` 的方法，或在 `GroundGunEntry` 记账，放开时扣掉。AI 弹匣打空后就不再装，白打的总数以 AI 本来就有的弹匣为上限；
  - (b) 接管时膛里不是车组装的弹，就不让车组开火，提示“膛内为 AI 装填”。这样玩家打不出去，体验差，不推荐。
  - 补测试：接管 / 放开循环 N 次，车组白打的发数 ≤ AI 弹匣余量，且 AI 弹匣相应减少；加一条变异（不记账）要被杀。
  - 经济类问题，修后复审按最高强度。

**中**
- **R2-M1 §3.5 的两条建议要用户定，不能当成已定。** “战役 AI 的车同样可被接管”和“驾驶位仍让位 AI 核心”都写着“交整合会话问用户”。请在 §3.0 标成“待用户确认”，用户回答前合线照现在的实现走，并在 §7 记一笔。

### 8.9 代码审查 r3（11-18，Opus 5.5 审卡会话；`feat/crew-p3-gunner@65911856a`；R2-H2 属经济类，按最高强度审）
- 交付物：`merge-base` = 整合线 `46177db41`（即当前整合线头）；`git merge-tree` 无冲突。
- 本审查环境复跑：
  - `test_crew_rules.py` 248/248，`--old-shift` 按预期失败 1 条；
  - `test_ground_gunnery.py` ALL PASSED（117 门），变异 34/34。Q9 的 8 条变异都被杀，其中 `q9-ai-round-fired-free` 和 `load-every-shot-own` 由 `q9-ai-rounds-charged` 杀掉；
  - 层契约通过。
  - 整模组编译仍待 Grok。
- **R2-H2 白打 AI 弹（逐路径核对）**：
  - 只有 `GroundGunRegistry.attach` 登记的 AI（战役坦克、`adopt`）才会用虚拟弹匣装弹。车组打出一发不是自己装的弹（`CrewLoadStep.takeOwnShot` 为假）时，就扣这台 AI 的弹匣（`GroundGunnery.chargeRound`），只在真打出去之后才扣。
  - 反复坐下、离座：白打的总数以 AI 弹匣为上限（台架 3 发 / 10 轮）。
  - 接管时膛里只有 AI 的弹丸、没有药筒：车组补上实物药筒后打出，仍扣 AI 一发（弹丸是 AI 的），对。
  - 没有登记的 AI 核心车不会装虚拟弹，所以也没有可白打的弹。
  - **已修。**
- **R2-H1**：申请已写在 §4 末，整合会话已认可，附带条件是“没被 hold 时 AI 行为逐位不变，并有测试钉住”，见 R3-M1。
- **用户 11-18 两题**：
  - 战役单位按战役身份判（`CampaignGroundTanks.byShip`，加上存档只读查询 `DimensionDataStorage.get`：它不会新建数据，空结果也会缓存，只在第一次时读一次盘），状态为 `CAMPAIGN_OWNED`，排在 AI 判定之前；纯测试和容器都覆盖了。
  - 驾驶位让位已写进 §3.0 和 TK-018 #6 的注。
- **单写者**：接管当刻车组只登记租约、不写（`mayWrite`，`aim` / `fire` 都受它管），下一刻先 `idle` 再瞄准；放手当刻不写。AI 在租约当刻起停写。全程没有同一刻两方都写的路径。
- **R1-M5**：`CannonScopeOccupancy.occupant` 只读、只认同一维度在线的玩家，原有方法没动，每刻现查。
- **结论：修后合。** 只剩 1 条中、1 条低，执行者修；我复审时只看新增的测试，不再全审。

**中**
- **R3-M1 整合会话认可 R2-H1 的条件还没做到。** 现在的依据是“台架原有各门照过”，但原有各门断言的是结果（打没打中、发数），不是 AI 每刻的命令。修法：在 GV 台架加一门，把整合线基线上的 `GroundGunnery` 编到另一个包里，和本分支的 `GroundGunnery`（`GroundGunHold` 从不 hold）跑同一条轨迹，逐刻比对 `port.command` 的参数、`insert` / `fire` 的调用序列，要求逐位相同；再加一条变异（例如没被 hold 时也重置 `nextSolve`），要被这门杀掉。

**低**
- **R3-L1** 车组自己装进膛的弹丸，如果中途交出炮（关视角或离座，`release` 会丢掉 `Gun`）后再接回来，新建的 `CrewLoadStep` 里 `ownShot` 为假，打出这发时会多扣一次 AI 弹匣（玩家不吃亏，只是 AI 少一发）。可以把 `ownShot` 按船号挂在后端，跟着 `forget` 一起清；或者在 §7 写明这是已知行为。

### 8.10 复审 r4（11-18，Opus 5.5 审卡会话；`feat/crew-p3-gunner@b78e9a3e4`）
- **R3-M1 已修。**
  - 新门 `static:q9-unheld-ai-bitwise-identical`：用 `git show` 取出整合线上的 `GroundGunnery`，和本分支版本分别编译，跑同一条确定的轨迹，逐行比对命令、装填、开火和原因。
  - 本审查环境复跑 `test_ground_gunnery.py`：ALL PASSED（118 门），变异 36/36。`q9-unheld-resync-every-tick`、`q9-unheld-why-changed` 两条都被这门杀掉。
  - 整合会话认可 R2-H1 时附的条件已经满足。
- **R3-L1**：写进 §7，作为已知行为。执行者的理由成立：交出期间 AI 可能已经换过膛里的弹，跨接管保留“自己装的”标记，反而会让 AI 的弹被白打。多扣 AI 一发属于安全方向。
- `git merge-tree` 与整合线无冲突。
- **结论：通过，可以合线。** 合线后仍须做的事：
  - Grok 整模组编译 `crew/backend`、`ai/ground` 和 `ScopeTaovBridgeInner`；
  - §6.4 的游戏内必查项，其中“正常装填同刻判膛”属于经济类，必须查；
  - 建议（低，不阻塞）：新门比对的基线是 `origin/integrate-20261014`，合线后它就变成和自己比较，失去意义。合线时把基线钉在 `46177db41`（P3 合入前的整合线头）。
