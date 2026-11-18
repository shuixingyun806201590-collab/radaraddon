# CREW-P3S 炮镜接入车组炮手视角：车上炮装了炮镜，乘员座轻按 Shift 就用那具炮镜瞄准

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待用户拍板 §3.0 的 S1–S4；待 CREW-P3 合线后写死基线）
- 来源：用户 11-18 原话：“我们 mod 之前做过两个炮镜……他们几乎没什么关联性，差不多就只能专门一个使用，比如没有和我们的炮手视角挂钩，无法 Shift 进入使用不了”。依赖 CREW-P3（卡 `docs/ai/tasks/2026-11-18-crew-p3-gunner.md`，在分支 `feat/crew-p3-gunner`，未合线）（车组炮手：轻按 Shift 进视角、经炮手限速瞄准、实物弹药），本卡在它之上加“用这门炮已装的炮镜当炮手视角”。
- 执行：建议 CREW 会话（P3 作者，`crew/` 与 `CrewGunView` 的 owner）在 P3 合线后接，Claude Opus 5.5 / 高；允许替代：新开 Opus 5.5 会话（须先读 P3 卡全文）。**由用户 / 整合会话指定，不自动派发。**
- 准入：能推送 GitHub、能在 TK-017 容器真客户端跑（台上装 CBC；没有 TAOV）
- 审查：Opus 5.5 审查子会话（写卡人可审代码；不是执行会话）
- 基线：P3 合线后的 `integrate-20261014@<开工时写死>`｜分支：`feat/crew-p3s-scope`
- 部署：本卡不部署；合线后由 Grok 构建部署
- 相关技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)（不变量 0、1、3、6、10、12、14、15、16）、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)；技术卡索引按“镜 / scope”搜过，没有炮镜专卡
- 不许碰：已有 Registry ID（`cannon_scope`、`cannonscope_1`、`cannonscope_2`）、炮镜方块实体 NBT 键、`radaraddon_cannon_scopes` 存档；主通道 `RadarAddonNetwork` 的炮镜包（不加、不改、不升协议）；炮镜**单独使用**的现有行为（走到炮旁右键进镜、WASD 经 TAOV 玩家炮控器转炮、红石脉冲开火）；`GroundGunnery` 开火闸

## 1 玩家可见结果
1. 车上的炮装了炮镜（T0 光学炮镜挂在炮座上，或现代炮镜方块 / 物品绑定了这门炮），坐在任一乘员座**轻按 Shift** → 打开的炮手视角就是这具炮镜：
   - 眼点在炮镜的目镜位置（不再是“炮耳轴上方 0.8 格”）；
   - 十字线是这具炮镜自己的分划（`de_tzf` / `de_88` / `su_tsh` / `us_m70` / `us_tel`），带按弹种算的密位表；
   - 倍率范围、默认倍率用这具炮镜的设置，滚轮调；
   - 现代炮镜额外有：日间 / 夜视 / 热像切换（N）、距离读数、GPS 点。
2. 瞄准、开火、装填照 CREW-P3：鼠标看哪里，炮手就限速把炮转过去并按距离抬炮；左键开火要等对准和装填；弹药扣车上实物。炮镜单独使用时的 WASD 操炮在车组模式里不起作用。
3. 车上没有炮镜 → 仍是 P3 的通用瞄准视角，行为不变。
4. 互斥（TK-018 #6）：
   - 有人正在**单独使用**这具炮镜 → 车组不碰这门炮，提示“炮镜有人在用”；
   - 车组正在经这具炮镜瞄准 → 别人走过去右键进这具炮镜会被拒（提示同上）；
   - 车组退出视角、下车、掉线、死亡、删船或回池 → 炮镜立即可以再单独使用。
5. 炮镜单独使用的玩法完全不变（离开车组座位也能照旧用）。

## 2 已证事实（`integrate-20261014@7fbac5b7` + `feat/crew-p3-gunner@5d4f5909e`；审卡会话 11-18 读，子代理逐行核对，关键处主审亲查）
**两套炮镜（各自独立，和车组无任何引用）**
- T0 光学炮镜 `cannon_scope`：
  - 主路径是把物品挂在 CBC 炮座上（`item/CannonScopeItem.java:34-60` → `CannonScopeAttachments.install`）。存档 `radaraddon_cannon_scopes`，键 `Scopes[{Pos, Item, Side}]`，按“维度 + 炮座 BlockPos”索引；船上用的是船坞坐标（`cannon/CannonScopeAttachments.java:414-443`）。
  - 已同步到客户端：`allClient`（L245）、`syncAllTo`（L280）。查询用 `has / peek`（L179 / L185）。
  - 眼点：`eyeWorldOnPoce(poce, side, …)`（L107）、`EYE_FORWARD`（L56）。
  - 旧放置方块路径 `block/CannonScopeBlock.java:73-121` 不经占用登记。
- 现代炮镜 `cannonscope_1/2`：
  - 物品绑定 `ModernCannonScope{Dim,X,Y,Z,Side,Fwd,Rcws,Sens}` + `CannonScope{DefaultMag,MaxMag,Reticle,RangeZero}`（`cannon/ModernCannonScopeBind.java:18-26`）。
  - 方块实体键 `MountX/Y/Z, CamFwd, CamSide, Rcws`（`block/entity/ModernCannonScopeBlockEntity.java:109-129`）。
  - 进镜入口 `ModernCannonScopeOps.enterAt`（L118-155）。
  - 激光测距最远 384 m，射线跳过本船（`ModernCannonScopeLase`）。
- 单独使用时的镜头：`client/CannonScopeClientController` 用客户端相机实体 `PeriscopeCameraEntity` + `mc.setCameraEntity`（L337-347），每刻重新设回（L439）；WASD 改 `steerYaw/Pitch`，按住鼠标右键退出（L560）。
- HUD：`client/CannonScopeHudRenderer`（L45-102），分划由 `client/CannonScopeOptics.render(GuiGraphics, Minecraft, String reticleId)`（L32，public）画，密位表来自 `CannonScopeBallistics`。
- 转炮与开火：
  - `ScopeTaovBridge.applySteer` 只在有 TAOV 玩家炮控器、且由本玩家操作并认领时才转炮（`ScopeTaovBridgeInner.java:55-98`）。
  - `tryFire`（L104-117）**只查 `CannonScopeOccupancy.isOccupiedBy`、不要求认领**，主审亲查：注释原话“仅光学进镜也能开火”。
- 占用登记：`CannonScopeOccupancy.tryOccupy / isOccupiedBy / releasePlayer`；释放走退出包、登出（`ServerEvents.java:58-72`）、离开 `Seat2Entity`（`GunnerSeatOps.java:39-68`）。**死亡不释放**，距离只在客户端判。
- 座位：炮镜只认 `bread/entity/Seat2Entity`（`GunnerSeatOps.isGunnerVehicle`），不认我们的 `CrewSeatEntity`。
- 包：全部在主通道（`RadarAddonNetwork` L308-338、L485-487）。

**车组侧（CREW-P3）**
- `CrewGunView` 自己接管镜头（`ComputeCameraAngles` + `CameraPositions.set`）。眼点 = 状态包里相对座位方块的偏移，后端 `sightLocal` = 炮耳轴 + 0.8（`GroundGunBackend.java:188-197`）。倍率 3× / 8×，Shift 轻按 / 视角键开关。
- `GroundGunBackend.owner` 只认 `ScopeTaovBridge.claimForPlayer`（TAOV 认领）为 HAND。**漏洞：有人单独占用炮镜、没有 TAOV 认领时照样能 `tryFire`，车组却看到 FREE**（已作为 P3 审查补充发给执行者）。
- 通道 `radaraddon:crew`，P3 后协议为 `"2"`（id 0–2）。
- `CameraOwnership.detachedWorldCamera()` 已列入 `CrewGunView`（L56）和 `CannonScopeClientController`（L28 / L47）。

**TK-018 不变量（本卡涉及，违反 = 阻断）**：0、1（按船号缓存回池 / 删船清）、3（跨刻占用要有释放路径：停服、删船、回池、掉线、死亡）、6（每门炮一个写者，玩家亲手优先）、10（眼点、射线过 `inWorld`）、12（只读已加载区块 / 已有方块实体）、14（车组包走 `radaraddon:crew`，只带意图）、15（顶层类，客户端类不进专用服）、16。

## 3 设计（定死；§3.0 待用户拍板）
### 3.0 待用户拍板（按推荐先写）
- **S1 保留单独使用？** 推荐保留：离开车组座位走过去右键照旧能用，只是同一时刻和车组互斥。
- **S2 车组模式怎么操炮？** 推荐鼠标瞄准，经炮手限速转炮（和 P3 一样）。炮镜原有的 WASD 操炮只在单独使用时保留；车组模式里 WASD 仍是开车（P2）。
- **S3 现代炮镜的测距怎么做？** 推荐车组模式里**持续测距**：P3 每刻本来就从瞄准点打一条射线，直接显示那个距离，最远按炮镜的 384 m 封顶，不需要按键。原来的 R 测距键在车组模式里不用，R 仍是 P3 的换弹种，避免同键冲突。
- **S4 一门炮挂了多具炮镜（比如左右各一具）用哪具？** 推荐：优先坐在炮手座、并且绑定这门炮的现代炮镜方块（离炮手座最近的那具），其次 T0 挂件，再其次物品绑定（物品绑定要求玩家手里拿着才算）。

### 3.1 分层
**职能层 `crew/`（不 import `cannon.*` 的 TAOV 部分 / `ai.ground`）**
- `CrewGunOptics`（record，顶层）：`int kind`（NONE / T0 / MODERN）、`String reticle`、`float magMin, magMax, magDefault`、`int rangeZero`、`boolean nv`（现代：夜视 / 热像可用）、`boolean rangefinder`、`int maxRange`。
- `CrewGunBackend` 新增：`@Nullable CrewGunOptics optics(level, ship)`；`boolean scopeBusy(level, ship, UUID except)`（有别人单独占用）；`boolean holdScope(level, ship, UUID player)` / `void releaseScope(level, ship)`（车组占用 / 释放）。`NONE` 后端给默认值。
- `CrewGun`：
  - owner 判定加一条：`scopeBusy` → HAND（顺带补上 §2 所说的漏洞）。
  - 进 GUN 时 `holdScope(controller)`。离开 GUN / IDLE 的所有路径（视角关、离座、掉线、死亡、删船、回池、停服）`releaseScope` 一次。
  - 视角开着时，每刻把射线距离写进状态（持续测距）。
- `CrewGunRules` 纯函数：`pickOptics(candidates…)`（S4 优先级）、`scopeOwner(...)`、`clampRange(hit, maxRange)`。

**后端 `crew/backend/GroundGunBackend`（本包可引用 `cannon.*`）**
- `optics`：按 `mountAt` 的炮座位置查。
  - T0：`CannonScopeAttachments.peek(yard, mount)`，读挂件物品的 `CannonScope{…}` 设置。
  - 现代：用 `ExistingBlockEntities` 扫本船 `localBounds` 里 `ModernCannonScopeBlockEntity` 的 `MountX/Y/Z == mount`。
  - 结果按船缓存 20 刻，回池 / 删船清（#1）。
- `sightLocal`：有炮镜时返回炮镜目镜点（T0：`eyeWorldOnPoce` 换船坞；现代：方块位置 + `CamFwd / CamSide` 偏移，与 `ModernCannonScopeOps` 的眼点同一算法，抽成共用静态方法，**只加不改行为**），没有炮镜时仍返回炮耳轴 + 0.8。
- `scopeBusy / holdScope / releaseScope`：经 `CannonScopeOccupancy` 的现有方法；**不新增存档**，只在内存里占用。

**共享文件（只加，默认行为不变；交接登记）**
- `CannonScopeOccupancy`：如缺“按 UUID 释放某炮座”或“查占用者”的只读方法则新增。现有方法不改。
- `CannonScopeInteract.tryEnter` / `ModernCannonScopeOps.enterAt`：现有 `tryOccupy` 失败分支已经会拒绝；车组占着时就自然被拒，**不改代码**，只核对提示语。
- `ScopeTaovBridgeInner.tryFire`：不改（车组模式不走它）。

**客户端 `crew/client/`**
- `CrewGunView`：状态带了 optics 时，倍率范围改为炮镜的 `magMin..magMax`（滚轮连续调），HUD 交给 `CrewGunHud` 按 optics 画；现代炮镜按 N 切日间 / 夜视 / 热像，复用 `ModernCannonScopeNvEffects` 的后处理，只调用它的开关接口，不改行为。
- `CrewGunHud`：`CannonScopeOptics.render(g, mc, reticle)` 画分划；密位表复用 `CannonScopeBallistics`，弹种用 P3 状态里的 AP / HE；现代炮镜加距离读数（4 位）和 GPS 点。
- **不用** `CannonScopeClientController` 的相机实体，避免两套相机同时抢镜头；只复用它的纯渲染部件，需要时抽成静态方法，只加不改。

### 3.2 网络 / 存档
- `radaraddon:crew` 协议 `"2"` → `"3"`：新增 id 3 `CrewGunOpticsPacket`（S2C，optics 变化或视角打开时发）。`CrewGunStatusPacket` 加 `short rangeM`（持续测距，−1 = 无），因为字段变了所以一起升协议。
- 主通道不加包、不升协议；无新 Registry ID / NBT / SavedData；语言键只加（`crew.radaraddon.scope_*`）；新按键：N（夜视 / 热像，只在车组视角里生效，可改键）。

### 3.3 明确不做
- 炮镜单独使用的任何改动（S1 选“保留”时）；
- `Seat2Entity` 与 `CrewSeatEntity` 合并；
- 炮镜的 WASD / TAOV 操炮接入车组；
- 炮队镜（`BatteryTelescope*`）、RCWS 画面；
- 车长指示目标（P4）。

## 4 验收（不许删改；要改先在卡上申请）
1. 纯测试 `tools/ai/test_crew_rules.py`（真实 `crew/` 类）：
   - `pickOptics` 各优先级分支（S4）；
   - 有人单独占用 → HAND；
   - `clampRange` 封顶 / 未中；
   - 释放路径表：GUN→离座 / 掉线 / 死亡 / 删船 / 回池 / 停服，每条恰好 1 次 `releaseScope`；
   - 变异 ≥ 6 全杀，原有用例照过；
   - 层契约：`crew/`、`crew/client/` 不 import `ai.ground`、TAOV。
2. 容器真客户端（TK-017，CBC 炮座，后端用记录用后端加上**真实的** `CannonScopeAttachments` / `CannonScopeOccupancy` / 现代炮镜方块实体）：
   - **T0**：给炮座挂上 T0 炮镜，坐车长座轻按 Shift → 视角打开：镜头在目镜点（与 `eyeWorldOnPoce` 换算点距离 ≤ 0.05 格），HUD 分划 id 与挂件设置一致（截图 + 日志），滚轮倍率在 `magMin..magMax` 内。
   - **现代**：现代炮镜方块绑定这门炮，轻按 Shift → 分划 `us_m70`；按 N 三档循环；瞄准 40 m 处的墙，距离读数在 40 ± 1 m；瞄天空显示无读数。
   - **互斥一**：另一名玩家（测试台第二客户端，做不到时由服务端假玩家调用 `tryEnter` 代替，写明用的哪种）在车组视角开着时右键进这具炮镜 → 被拒。
   - **互斥二**：车组退出视角后 1 刻内，同一玩家能进镜。
   - **互斥三**：有人单独占用炮镜时，车组状态为 HAND_OWNED，视角打不开。
   - **兜底**：车组视角开着时，玩家被 `/kill` → 占用释放（日志 + 再进镜成功）；删船 → 释放。
   - **回归**：没有炮镜的车 → 视角、眼点、倍率与 P3 完全一致（P3 的 16 项照跑全过）。
   - 炮镜单独使用：离开座位后右键 T0 / 现代炮镜照常能进、能退（不需要 TAOV 的部分）。
3. 源码检查：主通道与炮镜包零改动；炮镜方块实体 NBT / 存档键 / Registry ID 零改动；`CannonScopeClientController`、`ScopeTaovBridgeInner.tryFire` 零改动；`crew` 协议为 `"3"`。
- 游戏内检查（运行待验，整模组构建后）：真 TAOV 炮塔上 T0 / 现代炮镜经车组限速瞄准、开火扣实物；夜视 / 热像画面；与 TAOV 玩家炮控器、炮镜单独使用互斥；专用服启动不加载客户端类。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（测试台真 MC 类路径；整模组待 Grok）
- [ ] 纯测试 / 变异 / 回归通过数；容器真客户端通过数
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服 / 回池 / 删船时清；炮镜占用在所有路径释放
- [ ] 协议：`radaraddon:crew` 2 → 3；主通道 / 存档键 / 注册 ID 未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] TK-018 不变量逐条对照

## 6 结果（执行者填）

## 7 风险与未知
- `CannonScopeOccupancy` 死亡不释放、距离只在客户端判（§2）。车组模式由 `CrewGun` 的释放路径兜住，单独使用时的这个旧问题本卡不修，只记录；要修另开卡。
- 现代炮镜的眼点算法（`sampleModernSight`）读的是客户端渲染变换。服务端算的 `sightLocal` 与客户端可能差一帧插值，容器里量一下。
- 夜视 / 热像后处理与 CAM-1 / 其他镜头同时开着的冲突：`CameraOwnership` 只保证同一时刻一个镜头，后处理开关要随视角关闭一起关。
- 旧放置的 `cannon_scope` 方块（`CannonScopeBlock`）不经占用登记，本卡只认挂件与现代炮镜，旧方块当作“没有炮镜”。

## 8 审查结论（审查者填，写明实际模型）
