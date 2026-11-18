# CREW-P3S T0 炮镜改为车组专用：车上炮挂了 T0 炮镜，乘员座轻按 Shift 就用它瞄准；可切鼠标 / 手动转炮

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：进行中（11-18）。审卡 §8.7 复核通过、独立抽查 §8.8 复核通过，两边都同意开工；N2 已在开工时写定（§3.1 客户端、§4.1 层契约）。
- 改卡 2（11-18，独立抽查 §8.6，整合会话定 B1 用 (b′)）：车组**不占用**炮镜，删 `holdScope / releaseScope`、车组占用者表、`scopeOwner` 例外；§4 中与占用有关的三条按 (b′) 申请改写（原文划掉保留）；M2′ 手动转炮按炮座本地角累加、镜头 = 期望方向；M3′ 目镜点由客户端按客户端炮实体逐帧合成；M4′ 鼠标模式刻线只作参考、手动模式服务端不加弹道修正（炮管 = 镜线 + 归零）；L1′–L4′ 照改。原文改动处都标了“抽查 B1 / M2′ / …”。
- 改卡（11-18，审卡 §8.4）：H1 → §3.1 `CrewGun` 第 3 点、§3.1 后端、§4.1 加一条纯测试 + 一条变异；M1 → §2 标题、§2“车组侧”第 2 条、§3.1；M2 → §3.3、§7（新炮塔归联合卡 CREW-P3T）；L1 → §2 行号；L2 → §4.2 S1 的证明方式。原文改动处都标了“审卡 H1 / M1 / …”。
- 来源：
  - 用户 11-18 原话：“我们 mod 之前做过两个炮镜……他们几乎没什么关联性，差不多就只能专门一个使用，比如没有和我们的炮手视角挂钩，无法 Shift 进入使用不了”。
  - 拍板：“s1 不保留了，炮镜就专门给车组使用了；s2 这个可以保留，就是换成开关；s3 现代炮镜估计完全重置，专门补设定的时候给你；s4 一个炮手只能用一个炮镜，并且也只能操纵一门炮和并列机枪，之后再做多炮手多炮管”。
  - 依赖 CREW-P3：[P3 卡](2026-11-18-crew-p3-gunner.md)，已合线（`172001867`，Opus 复审 r4 通过）。
- 范围：**只做 T0 光学炮镜（`cannon_scope`）**。现代炮镜（`cannonscope_1/2`）等用户补设定后另开卡重做，本卡不碰它的代码与行为。
- 执行：建议 CREW 会话（P3 作者，`crew/` 与 `CrewGunView` 的 owner）在 P3 合线后接，Claude Opus 5.5 / 高；允许替代：新开 Opus 5.5 会话（须先读 P3 卡全文）。**由用户 / 整合会话指定，不自动派发。**
- 准入：能推送 GitHub、能在 TK-017 容器真客户端跑（台上装 CBC；没有 TAOV）
- 审查：Opus 5.5 审查子会话（写卡人可审代码；不是执行会话）
- 基线：`integrate-20261014@09904ea42`（含 P3 合并 `172001867`）｜分支：`feat/crew-p3s-scope`
- 部署：本卡不部署；合线后由 Grok 构建部署
- 相关技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)（不变量 0、1、3、6、10、12、14、15、16）、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)；技术卡索引按“镜 / scope”搜过，没有炮镜专卡
- 不许碰：
  - 已有 Registry ID（`cannon_scope`、`cannonscope_1`、`cannonscope_2`）、炮镜方块实体 NBT 键、存档 `radaraddon_cannon_scopes`（读可以，格式不改）；
  - 主通道 `RadarAddonNetwork` 的炮镜包：不加、不删、不改字段、不升协议，单独进镜只在服务端拒绝；
  - 现代炮镜全部代码（`ModernCannonScope*`、`GunnerSeatOps` 的现代炮镜自动进镜）；
  - `GroundGunnery` 开火闸。

## 1 玩家可见结果
1. **车组专用（S1）**：T0 炮镜不再能单独使用。
   - 走到炮旁空手右键挂件、点旧的放置方块、点炮的构件，一律进不了镜，提示“炮镜只能在车组乘员座上用（轻按 Shift）”。
   - 挂、取、左右翻转炮镜（Shift + 空手 / 扳手）照旧。
2. 车上的炮挂了 T0 炮镜，坐在任一乘员座**轻按 Shift** → 打开的炮手视角就是这具炮镜：
   - 眼点在目镜；
   - 十字线用挂件设置的分划（`de_tzf` / `de_88` / `su_tsh` / `us_m70` / `us_tel`），带按当前弹种算的密位表；
   - 倍率用挂件设置的范围和默认值，滚轮调；归零距离照挂件设置显示。
   - 车上没有炮镜 → 仍是 P3 的通用瞄准视角，不变。
3. **两种转炮方式，按键切换（S2，默认 V，可改键）**：
   - **鼠标瞄准**（默认）：同 P3，看哪里，炮手就限速把炮转过去，并按准星下的距离抬炮。
   - **手动转炮**：同炮镜原来的手感（抽查 M2′ 写死：镜头 = 你用 WASD 转出的期望方向，按炮座本地角度累加，车体倾斜时随车体一起倾斜；炮管以炮塔转速跟上，屏上标出炮管实际指向）；W / S 抬、压炮管，A / D 左右转塔；速度用挂件设置的灵敏度（默认 0.4°/刻，Ctrl + 滚轮调）。仍经炮手限速，不超过炮塔转速。**手动转炮时你的 WASD 不开车**，你是唯一能开车的人时，车会松油门滑停，屏上提示。
   - 左键开火、R 换弹种、弹药扣车上实物，两种方式都一样（同 P3）。
4. **一个炮手一具炮镜、一门炮（S4）**：车组只认这辆车上的那一门炮（P3 已定：一船一门、一个操炮者），只用挂在这门炮上的那具 T0 炮镜。其他炮上的炮镜不参与，打开视角时不提示、不报错。并列机枪本卡不做，见 §3.3。
5. 兜底：车组从不占用炮镜（抽查 B1，(b′)），没有要放开的占用；退出视角、下车、掉线、死亡、删船、回池时，炮镜视角与手动状态照 P3 的出口清掉；多人同车时只有一人在镜里（P3 的控制者规则）。

## 2 已证事实（初稿读 `integrate-20261014@7fbac5b7` + `feat/crew-p3-gunner@5d4f5909e`；11-18 对着基线 `09904ea42` 复核，审卡 §8.1 逐条 grep；审卡 M1）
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
- 单独使用时的镜头：`client/CannonScopeClientController` 用客户端相机实体 `PeriscopeCameraEntity` + `mc.setCameraEntity`（L346），每刻重新设回（L440；审卡 L1 改正行号）；WASD 改 `steerYaw/Pitch`，按住鼠标右键退出（L560）。
- HUD：`client/CannonScopeHudRenderer`（L45-102），分划由 `client/CannonScopeOptics.render(GuiGraphics, Minecraft, String reticleId)`（L32，public）画，密位表来自 `CannonScopeBallistics`。
- 转炮与开火：
  - `ScopeTaovBridge.applySteer` 只在有 TAOV 玩家炮控器、且由本玩家操作并认领时才转炮（`ScopeTaovBridgeInner.java:55-98`）。
  - `tryFire`（L104-117）**只查 `CannonScopeOccupancy.isOccupiedBy`、不要求认领**，主审亲查：注释原话“仅光学进镜也能开火”。
- 占用登记：`CannonScopeOccupancy.tryOccupy / isOccupiedBy / releasePlayer`；释放走退出包、登出（`ServerEvents.java:58-72`）、离开 `Seat2Entity`（`GunnerSeatOps.java:39-68`）。**死亡不释放**，距离只在客户端判。
- 座位：炮镜只认 `bread/entity/Seat2Entity`（`GunnerSeatOps.isGunnerVehicle`），不认我们的 `CrewSeatEntity`。
- 包：全部在主通道（`RadarAddonNetwork` L308-338、L485-487）。

**车组侧（CREW-P3）**
- `CrewGunView` 自己接管镜头（`ComputeCameraAngles` + `CameraPositions.set`）。眼点 = 状态包里相对座位方块的偏移，后端 `sightLocal` = 炮耳轴 + 0.8（`GroundGunBackend.java:222-231`）。倍率 3× / 8×，Shift 轻按 / 视角键开关。
- ~~`GroundGunBackend.owner` 只认 `claimForPlayer`，单独占用炮镜时车组看到 FREE~~：**已在 P3 修**（审卡 M1）。`GroundGunBackend.scopeHeld`（基线 L210-213）用 `CannonScopeOccupancy.occupant` 每刻现查，**任何人**占着这门炮座的炮镜都判 HAND；`tryFire` 本身没改（单独占用的人仍能开火，车组让位）。本卡只加“车组自己占用”的例外（§3.1，审卡 H1）。
- 通道 `radaraddon:crew`，P3 后协议为 `"2"`（id 0–2）。
- `CameraOwnership.detachedWorldCamera()` 已列入 `CrewGunView`（L56）和 `CannonScopeClientController`（L28 / L47）。

**TK-018 不变量（本卡涉及，违反 = 阻断）**：0、1（按船号缓存回池 / 删船清）、3（跨刻占用要有释放路径：停服、删船、回池、掉线、死亡）、6（每门炮一个写者，玩家亲手优先）、10（眼点、射线过 `inWorld`）、12（只读已加载区块 / 已有方块实体）、14（车组包走 `radaraddon:crew`，只带意图）、15（顶层类，客户端类不进专用服）、16。

## 3 设计（定死；§3.0 为用户 11-18 拍板）
### 3.0 用户 11-18 已拍板
- **S1 不保留单独使用**：T0 炮镜只给车组用，单独进镜的入口在服务端拒绝。
  - 改的入口：`CannonScopeInteract.tryEnter`（L255，所有挂件进镜都经过它：客户端请求 L223、构件交互 L188-220），以及旧方块 `CannonScopeBlock.use`（L73）的进镜分支。
  - 客户端仍会发 `RequestEnterCannonScopePacket`，服务端拒绝并发提示；包本身不改。
  - **用户 11-18 已确认接受**：没有乘员座的固定炮位（不在 VS 船上的炮）从此用不了 T0 炮镜（P3 的乘员座要求在船上）；老存档里的挂件不丢，只是进不了镜。
- **S2 保留 WASD 手动转炮，做成开关**：新键 `key.radaraddon.crew_gun_aim_mode`（默认 V），鼠标瞄准 ⇄ 手动转炮，状态只在客户端，切换时提示。手感按炮镜原样（`CannonScopeClientController` 的 `steerSens`，默认 0.4、范围 0.05–4.0、步长 0.05，L55-58）。
  - **用户 11-18 已确认**：手动转炮时 WASD 改为转炮、不开车。
- **S3 现代炮镜**：等用户补设定后整体重做，本卡不碰。
- **S4 一个炮手一具炮镜，只操纵一门炮和并列机枪**：一门炮挂多具 T0 炮镜不可能（挂件按炮座索引，一座一个），所以不用选。并列机枪留给下一张卡 CREW-P3C，多炮手、多炮管以后再做。

### 3.1 分层
**职能层 `crew/`（不 import `ai.ground`、TAOV）**
- `CrewGunOptics`（record，顶层）：`boolean present`、`String reticle`、`float magMax, magDefault`、`int rangeZero`、`int poceId`（炮实体 id，客户端合成目镜用）、`int side`。
  - 抽查 L1′：T0 挂件只有 `DefaultMag / MaxMag / Reticle / RangeZero`。`magMin` 写死为常量，取 `CannonScopeClientController` 的最小倍率；灵敏度 `steerSens` 只在客户端（默认 0.4，0.05–4.0），不进 S2C 包。服务端组包前把 NBT 值夹到合法范围：有限，`MaxMag ≥ magMin`，`magMin ≤ DefaultMag ≤ MaxMag`。
- `CrewGunBackend` 新增：
  - `@Nullable CrewGunOptics optics(level, ship)`；
  - ~~`holdScope / releaseScope`~~：**删（抽查 B1，(b′)）**。车组不经 `CannonScopeOccupancy` 占用，否则主通道的 `CannonScopeFirePacket` / `CannonScopeRangeZeroPacket` 会对车组炮手开放（`tryFire` 只查 `isOccupiedBy`），绕过 `GroundGunnery` 开火闸和弹药记账。S1 之后 T0 已没有单独进镜的入口，现存的“亲手”占用只有现代炮镜，P3 的 `scopeHeld` 已把它判 HAND；
  - `NONE` 后端给“无炮镜”。
- `CrewGunIntent` 加 `boolean manual`（手动转炮）。
  - 抽查 M2′：手动模式下，客户端在**炮座本地**的方位 / 俯仰上按 WASD 累加，俯仰夹在炮座 `pitchRange` 内；每刻用船的姿态换成世界方向，填进 `yaw / pitch` 发出。镜头 = 这个期望方向（不等炮管）。
  - 抽查 M4′：
    - 鼠标模式：服务端照 P3（射线、`aimPoint`、按准星下距离加弹道修正）；HUD 只突出中心点，距离刻线 / 密位表变暗，只作参考；
    - 手动模式：服务端不按准星下的距离加修正，瞄准点取“镜线原点 + 方向 × `RangeZero`”，交给 P3 原有火控解算（§8.7 复核建议，`crew/` 不另写抬高角，也不引用 `GroundGunSpec`）。炮管因此 = 镜线 + 归零距离的抬高角，刻线照常有效；经炮手限速不变。
- `CrewGun`：
  - ~~进 GUN 时 `holdScope`；离开时各 `releaseScope` 恰好一次；车组自身占用的例外（审卡 H1，方案 a）~~：**删（抽查 B1，(b′)）**。owner 判定照 P3 不改：有任何人占着这门炮座的炮镜 → HAND（`scopeHeld` L210-213）。车组从不占用，所以不会自己锁死（审卡 H1 的问题随之消失）。
  - 抽查 L4′：视角状态（optics 缓存、手动模式）的清理按 P3 已有的四个出口：玩家不在已加载船的乘员座上（离座 / 死亡 / 跨维度 / 掉线 / 区块卸载）→ `tickEnd` 出口；删船 / 回池 → `shipGone → forget`；停服 → `clear`；炮座被拆 / 解体 → `present = false` 的“后端变了”出口。
- `CrewGunRules`（纯函数）：
  - `steer(yaw, pitch, keys, sens, pitchMin, pitchMax)`：手动转炮一步，俯仰夹在炮座 `pitchRange` 内，`pitchRange` 由状态包带回；
  - ~~`scopeRelease(...)`：释放路径表~~（抽查 B1 删：没有占用要放）；
  - `steer` 在炮座本地角上累加（抽查 M2′），世界方向由胶水按船姿态换算；
  - `manualAim(origin, dir, rangeZero)`：手动模式的瞄准点 = 原点 + 方向 × 归零距离（抽查 M4′，按 §8.7 复核建议，不另写 `zeroElevation`）。

**后端 `crew/backend/GroundGunBackend`（本包可引用 `cannon.*`）**
- `optics`：`CannonScopeAttachments.peek(yard, mountAt)`，读挂件物品的 `CannonScope{DefaultMag, MaxMag, Reticle, RangeZero}` 设置；按船缓存 20 刻，回池 / 删船清（#1）。抽查 L2′：炮镜取下后 ≤ 20 刻回到 P3 通用视角，翻面后 ≤ 20 刻更新（不新增挂件变动回调）。
- `sightLocal`：有挂件时返回目镜点：`CannonScopeAttachments.eyeWorldOnPoce(poce, side, …)` 换成船坞坐标；读不到就退回炮耳轴 + 0.8，并记一次日志。
- ~~`holdScope / releaseScope`、车组占用者表、`scopeOwner`~~：**删（抽查 B1，(b′)）**。

**共享文件（交接登记）**
- `CannonScopeInteract.tryEnter`：开头加一个服务端拒绝分支（S1），发提示后返回。挂、取、翻转分支不改。
- `CannonScopeBlock.use`：进镜分支改为拒绝并提示；绑定分支不改。
- `CannonScopeOccupancy`：不改，也不新增（(b′) 后不需要）。
- 渲染复用：`CannonScopeOptics.render(g, mc, reticle)`（public，L32）和 `CannonScopeBallistics` 的密位表。若需要从 `CannonScopeHudRenderer` 抽出静态方法，只加不改，单独使用的渲染路径照旧（以后可删）。

**客户端 `crew/client/`**
- `CrewGunView`：
  - 有 optics 时，眼点由客户端按**客户端的炮实体**（`poceId`）逐帧用 `eyeWorldOnPoce` 同一算式合成（抽查 M3′：状态包 5 刻一次，用它转炮时眼点会滞后）。客户端炮实体在船坞坐标，算出的点再经船的渲染变换换到世界（抽查 N2，同 P3 的 sight 处理），倍率在 `magMin..magMax` 内连续调（滚轮）；
  - 切换键在两种转炮方式间切换。手动模式下：
    - 镜头方向 = 本地维护的期望方向（`steer` 结果，炮座本地角，抽查 M2′），开模式那一刻从当前炮管方向初始化；屏上另画炮管实际指向的标记；
    - 用 `MovementInputUpdateEvent` 把 WASD 从车辆输入里清零；
    - Ctrl + 滚轮调灵敏度。
  - 不用 `CannonScopeClientController` 的相机实体（避免两套相机抢镜头）。
- `CrewGunHud`：有 optics 时画炮镜分划和密位表，加归零距离；鼠标模式下距离刻线 / 密位表变暗（抽查 M4′）；转炮方式写在屏上；其余同 P3。

### 3.2 网络 / 存档
- `radaraddon:crew` 协议 `"2"` → `"3"`：
  - `CrewGunPacket` 加 `flags` 位 `manual`（放进现有那个字节的 bit1，`view` 在 bit0；含义变了，仍升到 3）；
  - 新增 id 3 `CrewGunOpticsPacket`（S2C）：optics 变化或视角打开时发，带 reticle、`magMax`、`magDefault`、归零、炮座俯仰范围、`poceId`、`side`（不带灵敏度，抽查 L1′）；
  - 抽查 L3′：`CrewNetwork` 两端都用 `PROTOCOL::equals`，2 / 3 混用时 Forge 在登录握手就拒连，不会出现半通；服务端校验沿用 P3（在座、在船、每刻 ≤ 3 包、seq 递增、yaw / pitch 有限），`manual` 不需新增校验。
- 主通道不加包、不改包、不升协议；无新 Registry ID / NBT / SavedData；语言键只加（`crew.radaraddon.scope_*`）；新按键 1 个（V，转炮方式）。

### 3.3 明确不做
- 现代炮镜（等用户补设定，另开卡整体重做）；
- 并列机枪（下一张卡 CREW-P3C：同一炮手、同一视角里第二种武器）；
- 多炮手、多炮管；
- `Seat2Entity` 与 `CrewSeatEntity` 合并；
- 炮队镜（`BatteryTelescope*`）、RCWS；
- 车长指示目标（P4）；
- 旧放置方块迁移成挂件。
- **T0 炮镜挂到 TURRET 新炮塔（耳轴）上**（审卡 M2）：T0 炮镜只能挂在 CBC `cannon_mount` 上（按炮座 BlockPos 索引），新炮塔挂不了。这部分归联合卡 **CREW-P3T**（用户 11-18：炮手、炮塔、炮镜由 CREW 牵头整合；TURRET 会话提供 `turret/TurretGunPort`，新后端实现 `optics` 即可）。

### 3.4 用户 11-18 拍板：归零两种都要（代码审查 U1 的答复，在 P3S 内做）
- 拍板原话：
  - 用户直接答 CREW：“两种都要”，即车组视角里能调，T0 炮镜物品的设置界面里也能预设；
  - 整合会话转达车组视角这一半：“键位和步长 CREW 定，避开 E/T/LCtrl+T/LCtrl+E，屏幕显示当前归零”。
- 车组视角（A）：
  - 有 T0 炮镜时，按住 X + 滚轮，按 `CannonScopeBallistics.RANGE_STEPS`（0/50/…/500）一格一格调。这和原来单独进镜时的键一样，用原始按键判 X；X 避开了 SCOPE-M1 的 E、T、LCtrl+T、LCtrl+E。
  - 滚轮的优先级（纯函数 `CrewGunRules.wheel`）：手动模式 + Ctrl 调转炮速度 → X 调归零 → 有炮镜调倍率 → 没有炮镜是 P3 的缩放。
  - 客户端连拨两格时，以自己上一次请求为底（`zeroBase`，20 刻内有效，光学包到了就以光学包为准）。
- 物品设置界面（B）：`CannonScopeConfigScreen` 加一行“归零距离 [-] 250 格 [+]”。数值从手里那件物品读，按 `RANGE_STEPS` 调；只在数值改过时，经 `crew/client/CrewScopeZero.sendHand` 发出。倍率、分划照旧走主通道原来的包，不改。
- 网络：一个包两用。`radaraddon:crew` id 4 `CrewGunZeroPacket(byte target, InteractionHand hand, int rangeZero)`，C2S：
  - target 0 = GUN，车组视角；
  - target 1 = HAND，物品界面。
  
  这是 P3S 合线前在卡内加的，所以 `crew` 协议仍为 `"3"`；下一个空 id 是 5，SCOPE-M1 用协议 4、id 5。**主通道不动**（审查：卡上“不许碰”）：`CannonScopeSettingsPacket`、`RadarAddonNetwork`、主协议、`ModernCannonScopeConfigScreen` 零改动。
- 服务端（`CrewGun.onZero`，两种目标都要过）：
  - 每人每刻最多 `ZERO_PER_TICK` = 4 个；
  - 数值夹到 0..500。
  - GUN：
    - 只认这条船上、本船车组 GUN 会话里正在瞄准的那名炮手（`zeroGun`：在座、有会话、状态 GUN、本人在瞄准位）；
    - 炮座上要确实挂着 T0 炮镜（`CrewScopeRead.setZero` 用 `peek` 判断不为空），再用 `updateRangeZero` 写回挂件；
    - **同一刻**让光学缓存失效（`CrewGunOpticsCache.stale`，保留上次的弹道数据），重新读，推给本船所有在座玩家。所以 HUD 的归零行、刻线、手动瞄点当刻就变。
  - HAND：在**收包时**判断那只手里的东西。只有 T0 `CannonScopeItem` 才写 `RangeZero`；现代炮镜、别的物品、空手一律拒绝。
  - 每次改动和拒绝都记日志；拒绝每人每 20 刻最多记一行，后面合计“n more”。
  - 玩家在动作栏看到结果：成功显示新值，失败显示原因。
- 分层：
  - 判断 T0 物品、写挂件都在 `crew/backend/CrewScopeRead`，因为 `crew/` 不能引用炮镜类；
  - `CrewGunBackend` 末尾加两个默认方法 `zero` / `zeroHand`，默认返回 false；`GroundGunBackend` 委托给 `CrewScopeRead`。
- 不新增 NBT 键：沿用炮镜物品原有的 `CannonScope.RangeZero`。`install` 存的是整件物品，所以物品上的预设挂上炮座后照样生效。

## 4 验收（不许删改；要改先在卡上申请）
1. 纯测试 `tools/ai/test_crew_rules.py`（真实 `crew/` 类）：
   - `steer`：WASD 各方向的步长 = 灵敏度，俯仰夹在 `pitchRange` 内；
   - ~~释放路径表：GUN→离座 / 掉线 / 死亡 / 删船 / 回池 / 停服，每条恰好 1 次 `releaseScope`；~~
     **申请改写（抽查 B1，(b′)）**：清理路径表按 P3 的四个出口（离座类 / 删船回池 / 停服 / 后端变了），每条清 optics 缓存与手动状态恰好 1 次；
   - 别人占着炮镜 → HAND；
   - ~~车组自己占着炮镜 → 仍为 FREE / 车组，不判 HAND；去掉这个例外的变异要被杀（审卡 H1 加）；~~
     **申请改写（抽查 B1，(b′)）**：`steer` 在炮座本地角上累加：车体前倾 10°、压到底时，本地俯仰停在 `pitchMin`（不按世界俯仰提前卡住），去掉本地换算的变异要被杀；`manualAim` 的瞄准点 = 镜线原点 + 方向 × `RangeZero`（±0.01 格），靶距不同时不变；
   - 变异 ≥ 6 全杀，原有用例照过；
   - 层契约：`crew/`、`crew/client/` 不 import `ai.ground`、TAOV。`crew/client/` 允许引用 `cannon.CannonScopeAttachments`（只用 `eyeWorldOnPoce` 的算式）、`cannon.CannonScopeOptics`、`cannon.CannonScopeBallistics`（抽查 N2 写明）。
2. 容器真客户端（TK-017，CBC 炮座 + 真实的 `CannonScopeAttachments` / `CannonScopeOccupancy`，炮仍用 P3 的记录用后端）：
   - **S1**：给船上的炮座挂 T0 炮镜，站在旁边空手右键 → 进不了镜，收到提示（日志与截图），没有发 `EnterCannonScopePacket`（证明：服务端 `tryEnter` 打拒绝日志一行，测试台在客户端主通道数 `EnterCannonScopePacket` 收包为 0；审卡 L2 补）；挂、取、翻转照旧可用。
   - **视角**：坐车长座轻按 Shift → 视角打开：镜头与 `eyeWorldOnPoce` 换算点距离 ≤ 0.05 格（**申请补注（抽查 M3′）**：炮静止时测；转炮中（30°/秒）与同刻服务端换算点 ≤ 0.3 格）；HUD 分划 id 与挂件设置一致（截图 + 日志）；滚轮倍率不超出 `magMin..magMax`。
   - **S2**：按 V 切手动 → 按住 W 20 刻，记录后端收到的俯仰增量 = 20 × 灵敏度（±0.1°，未到限位时）；同期车辆输入为 0（P2 日志）。再按 V 切回鼠标 → 瞄准点与视线夹角 ≤ 0.5°。**申请补充（抽查 M2′ / M4′）**：车体前倾 ≥ 10° 时手动压到底，后端俯仰停在炮座下限 ±0.5°；手动模式下，靶距 100 格和 400 格两次，炮管相对镜线的抬高角都等于归零距离对应的角（±0.1°），与靶距无关；鼠标模式下抬高角随准星下距离变化（P3 原样）。
   - ~~**占用与兜底**：视角开着时炮镜被车组占用（日志）；退出视角、`/kill`、删船后都放开（日志），且各只放开一次。~~
     **申请改写（抽查 B1，(b′)）**：视角开着时 `CannonScopeOccupancy` 里没有车组炮手（日志查询）；有人用现代炮镜占用同一炮座 → 车组让位 HAND（日志）；测试台以车组炮手身份伪造 `CannonScopeFirePacket(mount)` 和 `CannonScopeRangeZeroPacket` → 不开火、弹数不变、归零值不变（容器直接发包）。
   - **回归**：没挂炮镜的车 → 视角、眼点、倍率与 P3 一致（P3 的 16 项照跑全过）。
   - **新增 Z1（用户 11-18“两种都要”，§3.4，车组视角）**：
     - 真 X 键 + 真滚轮一格：挂件归零 250 → 300（服务端 `peek`）；客户端光学 300，自发出起 ≤ 20 刻；手动瞄点 = 目镜 + 方向 × 300（±0.01）；HUD 归零行与动作栏显示 300（截图）。
     - 不按 X 时滚轮只改倍率，归零不变。
     - 车组炮手伪造 `CrewGunZeroPacket(GUN, 9999)` → 夹到 500。
     - 视角关着（不在瞄准位）发 GUN → 拒绝，不变。
     - 离座后发 GUN → 拒绝，不变。
     - 以上都在日志里各有一行。
   - **新增 Z2（同上，物品界面）**：
     - 手持 T0 炮镜、打开真设置界面点 + → 物品 `RangeZero` 350；挂上炮座 → 挂件 350。
     - 界面打开后，手里换成泥土（或现代炮镜）再发 → 拒绝；两件物品的 NBT 都不变。
     - 空手发 → 拒绝。
     - 一刻内 50 个包 → 只接受 4 个（`ZERO_PER_TICK`）。
     - 主通道、主协议、`CannonScopeSettingsPacket`、`ModernCannonScopeConfigScreen` 零改动（源码 diff）。
3. 源码检查：主通道与炮镜包零改动；Registry ID、NBT、存档格式零改动；`ModernCannonScope*`、`GunnerSeatOps`、`CannonScopeClientController` 零改动；`crew` 协议为 `"3"`。
- 游戏内检查（运行待验，整模组构建后）：真 TAOV 炮塔上经 T0 炮镜鼠标 / 手动两种方式瞄准，开火扣实物；单独进镜确实被拒；专用服启动不加载客户端类。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：（本地提交，待 CREW 主会话推送）
- [x] 编译通过（测试台真 MC 类路径 + CBC 5.8.2；整模组待 Grok）
- [x] 纯测试 298/298、变异 134/134、`--old-shift` 回归照旧失败；容器真客户端 30/30（§6.2）、P3 回归 21/21
- [x] 归零增量（§3.4）与审查 L1 / L2：纯测试 308/308、变异 147/147；容器 42/42（原 30 项 + Z1 7 项 + Z2 5 项）、P3 回归 21/21（§6.5）
- [x] 回归测试在旧代码上失败：S1 在 `09904ea42` 上 FAIL（进镜包发 1 收 1，占用者 = 玩家；`tools/ai/crew/logs/p3s-old-code-s1.txt`）
- [x] 无吞异常（`CrewScopeRead` 读弹药失败记一次日志后用默认弹道，`RuntimeException | LinkageError`）；按船的光学缓存 / 只记一次的集合在 `forget` / `clear` 里清；车组从不占用炮镜（容器：视角开着时 `occupant` 为 null，`isHeldBy(玩家)` 为假）
- [x] 协议：`radaraddon:crew` 2 → 3；主通道包 / 存档键 / 注册 ID 未改（归零增量：`crew` id 4 仍在协议 3 内；主通道、主协议、`CannonScopeSettingsPacket`、`RadarAddonNetwork`、`ModernCannonScopeConfigScreen` 零改动）
- [x] 与整合线冲突文件：对 `origin/integrate-20261014@a27233256` 只有 `lang/en_us.json`、`lang/zh_cn.json`（两边都在末尾加键），合并时两边都留
- [x] TK-018 不变量：#1 `CrewScopeRead.forget/clear`；#3 无跨刻占用；#6 有人占着炮镜 → HAND（容器验）；#10 目镜点过 `inWorld`；#12 只读已有方块实体（`ExistingBlockEntities.get`）；#14 新包走 `radaraddon:crew` 只带光学数据；#15 新类都是顶层类，客户端类只在 `crew/client/`

## 6 结果（执行者填）
### 6.1 交付内容
- 实现：本地提交 `3fa3d94a9`（主体，20 个文件），之后是容器核验提交。核验提交的内容：
  - 炮镜读取抽成 `crew/backend/CrewScopeRead`（光学、目镜眼点、`handHeld`），不引地面 AI、不引 TAOV，层契约测试覆盖（变异：加一个 `ai.ground` import → LAYER 报错、退出码 1）。`GroundGunBackend` 改为委托，行为不变；测试台也用这同一份读取。CREW-P3T 的炮塔后端以后也能直接用。
  - **容器发现并修好两处 HUD 问题**（§6.3 A、B）。
  - 测试台（`tools/ai/crew/realvs/p3s/`）和日志节选（`tools/ai/crew/logs/p3s-*.txt`）。
- 运行已验：容器真客户端（TK-017，真 Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j + CBC 5.8.2，llvmpipe）。
- 运行待验：
  - 真 TAOV 炮塔上的完整开火链（`GroundGunBackend` 不在台上，炮仍是记录用后端）；
  - 手动模式下炮管实际的归零抬高角（台上验的是交给火控的瞄准点，见 §6.2）；
  - 专用服启动；
  - 旧放置炮镜方块的拒绝分支（台上没有这个方块）。

### 6.2 容器结果（`-Dcrew.p3s=gun`，30/30 通过；`tools/ai/crew/logs/p3s-gun.txt`）
测试台：P1c 仿真坦克（VS 船），炮塔顶上放真 CBC 炮座和铸铁炮，在船坞里组装出真 `PitchOrientedContraptionEntity`（俯仰 −30..60）。炮镜设置 `su_tsh`、×4 / ×8、归零 250。归零故意不取 300，因为 300 是鼠标模式射线没打中时的远点 `AIM_FAR`，取 300 就分不出是归零还是没打中。
- **S1**：
  - 挂、扳手翻面（−1 → 1）、Shift 空手取下（回背包）、再挂，都走服务端真右键路径，照旧可用；
  - 站在炮塔顶空手右键：客户端真射线找到这座炮座，请求到了服务端（1 个）；
  - 日志 `[CREW] T0 scope entry refused`；主通道发出和收到的 `EnterCannonScopePacket` 都是 0；没有占用者；炮镜仍挂着；有截图。
  - **旧代码 `09904ea42` 上同一场景 FAIL**：进镜包发 1 收 1，占用者 = 玩家。
- **视角**：
  - 光学数据与挂件一致（分划、倍率、归零、炮实体 id、左右侧）；客户端 HUD 用的分划 = `su_tsh`；默认 ×4。
  - 炮静止：镜头与服务端目镜点、与客户端炮实体上的 `eyeWorldOnPoce`，距离都是 0.0000。
  - 炮座以 30°/秒转 40 刻再转回（目镜移动 0.82 格）：镜头与同刻服务端目镜点最大 0.035 格（≤ 0.3，74 帧）。
  - 滚轮上 15 次：最大 ×8.00，从未超过；下 15 次：最小 ×1.00，从未低于。
- **S2**：
  - 鼠标模式，视线上 100 / 400 格放墙：瞄准点距目镜 99.1 / 399.1，随准星下距离变；
  - V 切手动：墙在 400 和墙在 100 两次，瞄准点都是 250.000（±0.01），与靶距无关；
  - 手动按住 W 20 刻：本地俯仰 +8.000°（20 × 0.40）。同期 P2 驾驶意图油门 + 转向 = 0.00；对照：鼠标模式按 W 时为 0.56。
  - V 切回鼠标：瞄准点与视线夹角 0.002°，与手动最后方向夹角 0.000°。
  - 车体静止前倾 12.0°，手动按住 S 100 刻：本地俯仰停在 −30.00（炮座下限 −30.00，±0.5）；世界俯仰 −42.00，说明不是按世界角提前卡住。
  - 手动模式炮管实际抬高角：台上炮是记录用后端，验的是交给火控的点 = 目镜 + 方向 × 归零（两个靶距都对）。抬高角由 P3 的 `GroundGunnery` 按这个点解，运行待验（真 TAOV）。
- **占用与兜底**：
  - 视角开着时 `CannonScopeOccupancy` 里没有车组炮手。
  - 用 `tryOccupy` 代替现代炮镜进镜（台上只有一个在线玩家，就用他）：owner = HAND，状态 HAND_OWNED；放开后车组重新瞄准。
  - 车组炮手经主通道发伪造的 `CannonScopeFirePacket`、`CannonScopeRangeZeroPacket(450)`，服务端各收到 1 个、真处理器照跑：不开火，弹数 3/2/4 不变，归零 250 不变，炮手不是占用者。台上没有 TAOV，`tryFire` 停在 `isPresent`；真 TAOV 路径的闸 `isOccupiedBy` 已直接查为假。
  - `/radar_crew leave` 后视角关、手动关、客户端光学状态为 null（L4′ 离座出口）。
- **回归**：同一个 jar 跑 P3 场景（`-Dcrew.p3=gun`，坦克上没有炮座）21/21 通过，镜头与瞄准点 0.000（`p3s-p3-regression.txt`）。
- 截图：`tools/ai/crew/realvs/p3s/p3s-{s1-refused,sight-mouse,sight-manual,tilt-manual}.jpg`。

### 6.3 容器发现、已修
- **A（中）鼠标模式刻线没有变暗（M4′）。**
  - 现象（修前一轮，检查项全过）：截图上零位刻线鼠标模式 (6,6,6)、手动 (14,14,14)，都是不透明的黑。
  - 根因：`renderBattery` 先画镜框，并把着色颜色设回不透明；刻线的 fill / 文字每换一次渲染类型就把上一批刷出去。所以在 `drawManaged` 末尾才设 `DIM` 只作用到最后一批。
  - 修法：`CannonScopeOptics` 只新增两个方法：`renderVignette` 和 `renderBatteryReticle`（就是 `renderBattery` 去掉镜框，原方法不改）。`CrewGunHud` 先画镜框和遮罩，刷一次，设 `DIM`，再画刻线，刷一次，最后恢复。
  - 修后：鼠标模式 (56,73,105)（天空上 40%），手动 (14,14,14)；见 `p3s-sight-mouse.jpg` 与 `p3s-sight-manual.jpg`。
- **B（低）HUD 文字压住炮镜的距离刻线。** P3 的状态文字在屏幕中下方，正好盖住 `su_tsh` 的 300 / 350 刻度。修法：有炮镜时文字改到左边距、左对齐；没有炮镜时仍居中，和 P3 一样，P3 回归 21/21。

### 6.4 与 §3 设计的出入（实现时，请审查者确认）
1. HUD 用 `CannonScopeOptics.renderBattery` 系列（参数是车组自己的密位表、归零、视场），不用读单独使用控制器状态的 `render`。只新增方法，见 §6.3 A。
2. 归零为 0（挂件没设）时，手动模式在 50 格处交会（`MANUAL_MIN_RANGE`），HUD 显示 50。
3. ~~**待定（需用户 / 整合会话拍板）：S1 之后没有任何地方能改归零距离。** 归零原来只能在单独进镜时由占用者改（`CannonScopeClientController` 发 `CannonScopeRangeZeroPacket`）；物品设置界面不含归零；车组又不占用（B1 (b′)）。手动模式按归零定瞄准点，等于归零被锁死在挂上去时的值。建议：车组视角里加一个调归零的键，经 `radaraddon:crew` 新增一个 C2S 包，服务端校验是这条船的炮手、这座炮座的挂件后写入。需要改卡，本卡未做。~~
   **已拍板（用户 11-18：两种都要），见 §3.4。** 做法跟着拍板和审查定：
   - 车组视角和物品界面合用一个 `radaraddon:crew` id 4 的包；
   - 这是 P3S 合线前在卡内加的，`crew` 协议仍为 `"3"`，不升 4（审查 U1 建议的“升 4”是按另开一张卡算的）；
   - SCOPE-M1 顺延，用协议 4、消息 id 5；
   - 主通道不动。
4. `CrewGunOptics` 比 §3.1 多带了炮座俯仰范围和弹道参数（装药、重力、阻力、二次阻力）。俯仰范围是 §3.2 包里写明要带的；弹道参数供客户端算密位表，取自炮膛里的弹，炮膛空时沿用上次的。
5. 手动转炮在没挂炮镜时也能用（P3 通用视角，按 V）。按卡，手动是转炮方式开关，不限于有炮镜的炮。
6. 测试台 S1 只验了挂件路径；旧放置方块（`CannonScopeBlock.use`）的拒绝分支只过了编译，运行待验。
7. 旧有现象，不是本卡引入，记录在案：截图 `p3s-sight-mouse` 上 350 的距离刻线画在 300 上面。
   - 原因：台上 `MunitionProbe` 是桩，读不到炮膛里的弹，用默认弹道（装药 4、重力 −0.05、线性阻力 0.01）。
   - 用同一份生产代码算密位表（`CannonScopeBallistics.buildMilTable` → `FireControlSolver.solveCbc`），各距离仰角如下：

     | 距离（格） | 250 | 300 | 350 | 400、500 |
     |---|---|---|---|---|
     | 仰角 | 33.5° | 38.0° | 35.75° | 无解，记 0 |

     默认弹道射程只有约 350 格；在射程边缘，低弧解不单调。
   - 单独使用的炮镜用同一套解算，参数相同时会画成一样。真弹的装药射程远大于 500 格，碰不到这个边缘。
   - 归火控模块，本卡不改。

### 6.5 归零增量（用户 11-18“两种都要”，§3.4）与代码审查 L1 / L2
- 改动：
  - 新类 `crew/CrewGunZeroPacket`（`crew` id 4）、`crew/client/CrewScopeZero`；
  - `CrewGun.onZero` / `pushOptics`；
  - `CrewGunRules` 加 `zeroValue` / `zeroGun` / `zeroRate` / `zeroBase` / `wheel`；
  - `CrewGunOpticsCache.stale`；
  - `CrewGunBackend` 末尾加 `zero` / `zeroHand` 两个默认方法；
  - `CrewScopeRead.setZero` / `setHandZero`；
  - `GroundGunBackend` 委托；
  - `CrewGunView` 滚轮走 `wheel`；
  - `CannonScopeConfigScreen` 加归零一行；
  - 语言键：只加 `scope_zero_*`，`scope_hud_zero` 的文字补上“（X+滚轮）”。
- 审查 L1：`CannonScopeInteract.tryEnter` 只剩拒绝。原来的进镜代码（占用、TAOV 认领、`EnterCannonScopePacket`）删了，注释里指向本卡 §8.8，旧代码在 `3fa3d94a9` 之前的历史里。行为不变：S1 容器 8 项照过。
- 审查 L2：`refuseAlone` 的提示每次都发；日志每人每 100 刻最多一行，后面合计。容器：S1 那次拒绝记一行；3 刻后再拒 5 次，不记；200 刻后再拒 1 次，记一行“- 5 more refused since the last line”。
- 纯测试：
  - 308/308（新增 10 项：缓存 `stale`、夹取、`zeroGun` 四种拒绝、50 包只收 4、连拨两格的底、滚轮优先级 3 项）；
  - 变异 147/147（新增 13 项全杀）；
  - 层契约照过：`crew/` 不引用炮镜类，`crew/client/CrewScopeZero` 只引用允许的 `CannonScopeBallistics`。
- 容器（`-Dcrew.p3s=gun`，`run_xkey.sh` 用 XTest 发真 X 键；42/42，连跑两轮都过；`tools/ai/crew/logs/p3s-zero.txt`）：
  - Z1：
    - 真 X + 真滚轮一格：挂件 250 → 300；服务端光学 300；手动瞄点 300.000；后端写入 1 次；
    - 客户端光学 300，比发出晚 1 刻；HUD 归零行和动作栏都是 300（`p3s-zero-300.jpg`）；
    - 不按 X 滚轮：倍率 4.0 → 3.5，归零仍是 300；
    - 伪造 9999 → 500；
    - 关视角后发 100：拒绝（原因 3），仍是 500；
    - 离座后发 450：拒绝（原因 1），仍是 350。
  - Z2：
    - 真界面点 + 7 次 → 物品 350（接受 1 次）；挂上炮座 → 挂件 350；车组光学 20 刻内变 350；
    - 界面打开后，服务端把主手换成泥土：拒绝（原因 7），泥土没有 NBT，移到第 9 格的 T0 炮镜仍是 350；
    - 空副手：拒绝；
    - 一刻 50 包：只接受 4 个，物品最后是 150，46 次限速拒绝合成一行日志。
  - 回归：P3 场景 21/21，镜头与瞄准点夹角 0.43°，和以前一样（`p3s-zero-p3-regression.txt`）。
    - 注：负载约 9（另一个分支的变异测试在跑）时，P3 有两轮因按刻计时的检查失败（“每刻收到意图” 88–91/100、换弹检查早了），负载降下来以后照过。
- 运行待验：
  - 现代炮镜物品拒绝：台上没有注册的现代炮镜物品，1.20 也不能在运行时再造物品。代码判断是 `instanceof CannonScopeItem`，而 `ModernCannonScopeItem` 是另一个 `BlockItem` 子类，所以按代码已证；
  - 专用服；
  - 真 TAOV 炮上手动模式随归零改变的实际抬高角（同 §6.2）。
- 键位说明：X 也是本模组 `HUD_FIRE`（机载 HUD）、`MANPADS_AIM` 的默认键，也是原版“加载快捷栏”的激活键。这几处都不在车组炮镜视角里用；原来单独进镜调归零也是 X + 滚轮。

## 7 风险与未知
- S1 的后果：不在船上的炮位用不了 T0 炮镜。已经挂了炮镜的老存档，炮镜还在，只是进不了镜，没有数据丢失。
- `CannonScopeOccupancy` 死亡不释放、距离只在客户端判（§2）。S1 之后 T0 单独进镜关掉了，车组又不占用（抽查 B1），T0 炮镜不再有占用来源；现代炮镜的占用照旧判 HAND。
- 手动转炮时把客户端移动输入清零，P2 会理解为松油门。这辆车如果由别的玩家在驾驶座开，不受影响（P2 一船只取一个输入者，驾驶座优先）；需要在容器里确认。
- 旧放置的 `cannon_scope` 方块（`CannonScopeBlock`）只关掉进镜，不迁移成挂件；要不要自动迁移另行再定。
- 用户若很快全面换成 TURRET 新炮塔，本卡只对 CBC 炮座有效；新炮塔上的炮镜由 CREW-P3T 补（审卡 M2，整合会话派单前告诉用户）。

## 8 审查结论（审查者填，写明实际模型）
- 审查者：Opus 5.5 审卡会话（11-18，整合会话指派）。**独立性说明**：这张卡的草稿是我写的，按 ROSTER 的流程，任务卡最好由 Fable 审。我这次只按 REVIEW 逐条核对基线事实和用户拍板，不替自己的设计背书；整合会话认为需要时，可以请 Fable 抽查 §3。
- 交付物：`card/crew-p3s-scope@23cc253e1`，基线 `integrate-20261014@09904ea42` 确实在整合线上，且含 P3 合并 `172001867`；本分支只改了卡。
- **结论：修后可开工。** 1 高、2 中、2 低，都只需改卡。执行者（CREW）改完，我复看差异一次即可开工。

### 8.1 核对一：§2 代码引用（对着 `09904ea42` 逐条 grep）
- 对得上：
  - `CannonScopeItem.useOn` → `install`（L54）；
  - 存档键 `Scopes / Pos / Side`（`CannonScopeAttachments` L422-438）；
  - `has / peek / allClient / syncAllTo / eyeWorldOnPoce / EYE_FORWARD`（L179 / 185 / 245 / 280 / 107 / 56）；
  - `CannonScopeBlock.use`（L73）；
  - `ModernCannonScopeBind.TAG`（L18）；
  - 方块实体键 `MountX / CamFwd / Rcws`（L109-115）；
  - `enterAt`（L118）；
  - `CannonScopeOptics.render`（L32）；
  - `ScopeTaovBridgeInner.applySteer / tryFire`（L55 / L104，注释原文在 L102）；
  - 登出释放（`ServerEvents` L66-72）；
  - `GroundGunBackend.sightLocal`（L222-231）；
  - `CrewNetwork` 协议 `"2"`；
  - `CameraOwnership`（L28 / 47 / 56）；
  - `CannonScopeInteract.tryEnter`（L255）。
- 有偏差的：
  - `CannonScopeClientController` 的 `setCameraEntity` 实际在 L346 / L440（卡写的是 L337-347 / L439），差一两行；
  - §2 标题还写着旧基线 `7fbac5b7 + 5d4f5909e`；
  - **“车组侧”第 2 条已经过时**，见 8.3。

### 8.2 核对二：用户 11-18 的拍板是否都落实
| 拍板 | 卡上位置 | 状态 |
|---|---|---|
| S1 炮镜改为车组专用，单独进镜在服务端拒绝 | §1.1、§3.0、§3.1 共享文件、§4.2 S1 | 已落实 |
| S2 保留 WASD 手动转炮，V 切换 | §1.3、§3.0、§3.1 `steer`、§4.2 S2 | 已落实 |
| 确认一：手动转炮时 WASD 不开车 | §3.0 “用户 11-18 已确认”、§4.2（车辆输入为 0） | 已落实 |
| S3 只做 T0，现代炮镜以后整体重做 | 卡头“范围”、“不许碰”、§3.3 | 已落实 |
| S4 一个炮手一具炮镜、一门炮 | §1.4、§3.0 | 已落实 |
| S4 并列机枪 | §3.3 放到下一张卡 CREW-P3C | 用户只说“炮手操纵一门炮和并列机枪”，没说本卡就做。拆到 P3C 是我写卡时定的，用户看过没有异议；**整合会话转告用户一句即可，不阻塞** |
| 确认二：不在 VS 船上的固定炮位不能再用 T0 炮镜 | §3.0、§7 | 已落实 |

### 8.3 核对三：P3 的 `tryFire` 漏洞
- **P3 里已经修好**：`GroundGunBackend.scopeHeld`（基线 L210-213）用 `CannonScopeOccupancy.occupant` 每刻现查，只要有人占用这门炮座的炮镜就算 HAND，不再只认 TAOV 认领。`tryFire` 本身没改（单独占用的人仍能开火，但车组会让位），这是单写者的正确做法。P3S 实施 S1 之后，单独进镜的入口也关掉了。
- 因此卡上要改两处（见 H1、M1）。

### 8.4 问题
**高**
- **H1 车组占用炮镜会把自己判成“亲手”，结果自己锁死。** §3.1 的设计是进 GUN 时 `holdScope` → `CannonScopeOccupancy.tryOccupy(车组玩家)`。可是 P3 已合线的 `scopeHeld`（L212-213）对**任何**占用者都返回 HAND。车组一占用，下一刻 owner 就变成 HAND → 状态 HAND_OWNED → 车组 release → `releaseScope` → 再下一刻 FREE → 又进 GUN → 又占用……来回闪烁，视角每两刻就被关一次。§3.1 里“有人占着且不是车组 → HAND”这句话只写了要求，没写怎么判断“是车组”。修法写死在卡上（二选一）：
  - (a) 后端按船号记下车组占用者的 UUID，`scopeHeld` 在 `occupant` 等于它时不算 HAND；
  - (b) 车组不经 `CannonScopeOccupancy` 占用，S1 之后已经没有单独进镜的入口，`holdScope` 只用来防旧档残留的占用。若选 (b)，§3.1 的 `holdScope / releaseScope` 和 §4 里与之相关的验收要一并申请修改。
  - 推荐 (a)。并在 §4.1 加一条纯测试：车组自己占用时 owner 仍为 FREE / 车组；别人占用时为 HAND。再加一条变异（去掉例外），要被杀。

**中**
- **M1 §2 和 §3.1 有过时内容。** §2“车组侧”第 2 条还写着“`owner` 只认 `claimForPlayer`、漏洞……”，P3 合线时已修（8.3）。§3.1 的 `CrewGun` 第 3 点“owner 判定加上 P3 审查 R1-M5”也已在 P3 里做完。这两处改成“已在 P3 修（`scopeHeld` L210-213），本卡只加车组自身占用的例外（H1）”；§2 标题改为 `09904ea42` 复核。
- **M2 和 TURRET 新炮塔的关系没写。** 整合线已合入 TURRET-P1 / P2b（`turret/*`）。PL-023 计划在 P3 把它注册成新的 `CrewGunBackend`，AI 坦克也改用新座圈。T0 炮镜只能挂在 CBC `cannon_mount` 上（`CannonScopeItem.useOn` → 按炮座 BlockPos 索引），新炮塔上挂不了。本卡的 `optics` 已经放在后端接口里，方向是对的，但 §3.3 / §7 要写明两点：
  - “T0 炮镜挂到新炮塔耳轴上”不在本卡，留给 TURRET-P3（新后端实现 `optics` 即可）；
  - 用户若很快全面换成新炮塔，本卡只对 CBC 炮座有效。
  - 这一点请整合会话在派单前让用户知道。

**低**
- **L1** 改正 8.1 的两处行号偏差。
- **L2** §4.2 的“S1 没有发 `EnterCannonScopePacket`”要写清怎么证明：客户端包日志计数，或在服务端 `tryEnter` 打拒绝日志。

### 8.5 复看（11-18，Opus 5.5 审卡会话；`94290f48a`，差异 `7ace7f5f8..94290f48a`，只改了卡）
- H1：按方案 (a) 写死，覆盖了以下各点，**已改**：
  - 后端按船号记下车组占用者 UUID：`holdScope` 成功时写，`releaseScope`、回池、删船、停服时删；
  - `scopeHeld` 排除这个占用者；
  - 判断放进纯函数 `scopeOwner(occupant, crewHolder)`；
  - §4.1 加了一条纯测试和一条去掉例外的变异。
  - 我另外核了一种情况：车组玩家登出时，P3 的 `ServerEvents` 会经 `CannonScopeOccupancy.releasePlayer` 清掉占用，后端表里剩下的占用者记录不会再对上任何占用，不影响判定。
- M1：§2 标题已改成 `09904ea42` 复核，“车组侧”的过时条目已划掉并注明“已在 P3 修”，§3.1 改为只加车组自身占用的例外。**已改。**
- M2：§3.3、§7 写明新炮塔上的炮镜归联合卡 CREW-P3T（TURRET 提供 `turret/TurretGunPort`），并注明“派单前告诉用户”。**已改。**
- L1：行号改为 L346 / L440。L2：S1 的证明写成服务端拒绝日志加客户端收包计数为 0。**已改。**
- §4 新增的验收是开工前按审卡意见加的，不算删改验收。
- **结论：可开工。** 卡头写明整合会话还会另开一个独立的 Opus 会话抽查 §3，这一步由整合会话安排；派单前要把 M2（T0 炮镜只对 CBC 炮座有效）告诉用户。

### 8.6 独立抽查 §3（11-18，Opus 5.5 抽查会话，整合会话指派；先审后读 §8.1–8.5）
- 对象：`card/crew-p3s-scope@d8a9ae635`，基线 `integrate-20261014@09904ea42`（merge-base 一致，本分支只改卡）。用户拍板 S1–S4 与两项确认按事实处理，未重议。
- 读过的代码（基线）：`GroundGunBackend`（`scopeHeld` L205-214）、`CrewGun`（`onIntent` L87-109、`tickEnd` L119-146、`release / letGo` L273-290、`shipGone` L339）、`CrewGunPacket`、`CrewNetwork`、`CannonScopeOccupancy`（全文）、`ScopeTaovBridgeInner.applySteer / tryFire`（L55-117）、`CannonScopeFirePacket`、`CannonScopeRangeZeroPacket`、`GunnerSeatOps.forceRelease`、`ModernCannonScopeOps`（L144、L166）、`CannonScopeAttachments.eyeWorldOnPoce`（L101-110）。
- **结论：修后可开工。B1 必须先改卡再开工**；1 阻断、1 高、4 中、4 低，全是改卡。

**阻断**
- **B1 车组占用炮镜会给炮手打开主通道的旧开火口，绕过车组开火闸和弹药记账（TK-018 #6、#13、#14）。**
  - 场景：§3.1 / §3.1 后端写定 `holdScope` 经 `CannonScopeOccupancy.tryOccupy(level, mount, 炮手UUID)`。`ScopeTaovBridgeInner.tryFire`（L104-117）只查 `isOccupiedBy`，`CannonScopeFirePacket.handle`（L29-34）不查座位、距离、速率；炮手一进 GUN，任何（改过的）客户端发 `CannonScopeFirePacket(mount)` 就直接 `taov$fire(15→0)`。
  - 错误结果：同一门炮出现第二个开火写者，不过 `GroundGunnery` 开火闸；打掉的是车组装进膛的弹，`CrewAmmoPort.takeOwnShot` 记账错位（下一发被当成“AI 的弹”去扣 AI 弹匣，或膛内状态与实物不符）。同理 `CannonScopeRangeZeroPacket`（L41）让炮手经主通道改挂件存档里的归零值，`tickSync` 每 10 刻向他推 `CannonScopeLoadoutPacket`。
  - §8.3 原审的判断“`tryFire` 没改、车组让位，是单写者的正确做法”只对“别人占用”成立；车组自己占用后，占用者就是车组炮手，这条口子是本卡新开的。
  - 修法（二选一，写死）：
    - **(b′，推荐)** 车组不经 `CannonScopeOccupancy` 占用。S1 之后 T0 的占用入口只剩 `CannonScopeInteract.tryEnter`（L270）一处，已被拒；现存唯一的“亲手”占用是现代炮镜 `ModernCannonScopeOps.enterAt`（L144），P3 的 `scopeHeld` 已把它判 HAND、车组让位，正合 #6“玩家亲手优先”。于是 `holdScope / releaseScope`、H1 的车组占用者表和 `scopeOwner` 例外都可删，§4.1 第 2、4 条和 §4.2“占用与兜底”按此申请改写成“视角开着时 `CannonScopeOccupancy` 中无车组炮手；现代炮镜占用同一炮座 → HAND”。
    - (a′) 坚持占用：须在 `ScopeTaovBridgeInner.tryFire / applySteer` 与 `CannonScopeRangeZeroPacket` 加“该炮座被车组持有则拒绝”（新增只读查询，不改包字段），并加验收：车组炮手伪造 `CannonScopeFirePacket` → 不开火、弹数不变（容器测试台直接发包）。
- 这条不改，B1 本身就是 §2 所列不变量的违反，按卡头约定算阻断。

**高**
- **H1′ 占用按“玩家”记、车组按“船”记，交接与释放没写清（仅在 B1 选 (a′) 时适用）。**
  - 控制者 `ctl` 会在同车多名观看者之间换（`CrewGunRules.pick` 按座位等级 / 先坐者）。A 持有时 B 接手：`tryOccupy(B)` 在 A 仍在线时返回 false（`CannonScopeOccupancy` L29），卡没写失败后怎么办（不进 GUN？视角关？）。
  - `releaseScope` 若用 `releasePlayer`，会清掉该玩家所有炮座的占用并清 `CannonScopeGps`；`shipGone`（`CrewGun` L339）只删会话不走 release，若 `forget` 只删车组占用者表而不放占用，占用就留在一个在线玩家名下（叠加 B1 = 开火口常开）。
  - 修法：后端在持有时记 `{dimKey, mountYard, uuid}`；释放一律 `CannonScopeOccupancy.release(level, mount, uuid)` 定点放；`forget / clear` 也放；换控制者同一刻先放旧再占新；ship 已卸载时只凭记录放，不读船。

**中**
- **M1′ 车组占用会改变现代炮镜行为，与卡头“不碰现代炮镜行为”冲突（仅 (a′)）。** 车组持有时，坐 `Seat2Entity` 的玩家用绑定同一炮座的现代炮镜进镜会被 `tryOccupy` 拒（L144），亲手让位给车组，和 #6 相反。选 (b′) 自然消失。
- **M2′ 手动转炮在倾斜车体上的坐标系没定。** §3.1 说客户端累加“世界方向”、俯仰夹在 `pitchRange` 内；`pitchRange` 是炮座本地限位，车体俯仰 / 侧倾时拿世界俯仰去夹会提前卡住或越限；车转向时世界稳定的方向也不再“跟着炮管走”（原炮镜是炮座本地手感）。修法：`steer` 在炮座本地 yaw/pitch 上累加并夹限位，每刻用船的姿态换成世界方向再填 `yaw / pitch`；“镜头 = 期望方向还是实际炮管方向”二选一写死（§1.3 写“镜头跟着炮管走”，§3.1 写“镜头 = 本地维护的期望方向”，炮塔限速时两者不同）。§4.2 加一条：车体前倾 ≥10° 时手动压到底，后端俯仰停在炮座下限 ±0.5°。
- **M3′ 目镜点会随炮转动，状态包每 5 刻一次，转炮时眼点滞后。** `eyeWorldOnPoce` = 模型中心 + 侧偏 + 开火方向 × `EYE_FORWARD`（L101-110），随炮的方位 / 俯仰变；`CrewGun.status` 每 `STATUS_EVERY = 5` 刻发一次。转炮中眼点最多落后 5 刻，§4.2“≤ 0.05 格”只在炮静止时成立。修法：optics 包带目镜在炮身系下的偏移（侧、前），客户端按炮的当前角度合成；或验收写明“炮静止时测，转炮中误差 ≤ X 格”。
- **M4′ 分划在两种模式下的含义没定。** 鼠标模式下服务端已按准星下距离加高低修正（P3 `aimPoint`），T0 分划的距离刻线 / 密位表若照常显示，玩家再按刻线提前量会修两次。手动模式下 §3.1 说“服务端路径不变：射线、`aimPoint`、经炮手限速”，即服务端仍沿镜线测距并加弹道修正，W/S 抬的是镜线不是炮管，刻线同样失去意义。修法：写死“鼠标模式只用中心点，距离刻线作参考 / 变暗”；手动模式要么服务端不加弹道修正（炮管 = 镜线 + 归零距离），要么 HUD 不画距离刻线。二选一，§4.2 S2 相应加一条可量的判据。

**低**
- **L1′ optics 字段来源**：T0 挂件设置只有 `DefaultMag / MaxMag / Reticle / RangeZero`，没有 `magMin` 和灵敏度。写死 `magMin` 常量（同旧控制器），`steerSens` 为客户端本地值（默认 0.4、0.05–4.0），不进 S2C 包；服务端组包前把 NBT 值夹到合法范围（有限、`MaxMag ≥ magMin`）。
- **L2′ 炮镜被取下 / 翻面时**：optics 按船缓存 20 刻，期间眼点和分划是旧的；写明取下后回到 P3 通用视角，翻面后 ≤20 刻更新（或挂件变动时清缓存）。
- **L3′ 协议不一致**：`CrewNetwork` 两端都是 `PROTOCOL::equals`，2/3 混用时 Forge 在登录握手就拒连，不会出现半通；写进 §3.2。`manual` 可放进现有那个字节的 bit1（`view` 在 bit0），但含义变了仍要升 3。服务端校验沿用 P3：在座、在船（`onIntent` L88-90）、每刻 ≤3 包（L98）、seq 递增、yaw/pitch 有限（`CrewGunRules` L88）；`manual` 只进日志 / 状态，不需新增校验。
- **L4′ 释放路径的覆盖**：死亡、下车、跨维度、掉线、区块卸载都归结为“玩家不在已加载船的 `CrewSeatEntity` 上”→ `tickEnd` L138-146 的一条出口；删船 / 回池走 `shipGone → forget`；停服走 `clear`；炮座被拆 / 解体走 `present=false` →“后端变了”出口。§4.1 的释放路径表按这四个出口列即可。选 (b′) 后这一整块只剩 P3 已有的路径。

**验收可量化性**
- §4.1 全可量。§4.2：S1、视角眼点（静止时）、倍率范围、S2 俯仰增量、占用 / 释放日志都可量；需补：B1 的伪造开火包（选 (a′) 时）、M2′ 斜坡限位、M4′ 模式判据。
- 只能进游戏看的：分划图样和密位表画得对不对（截图人工比对）、手感、真 TAOV 炮塔（容器没有 TAOV）、专用服不加载客户端类。

**与原审卡（§8.1–8.5）不一致处**
1. 原 §8.3 认为 `tryFire` 不改、车组让位即满足单写者；我认为车组自己占用后这个口子归车组炮手所有，是新漏洞（B1，阻断）。
2. 原 H1 推荐方案 (a)（记车组占用者、`scopeHeld` 例外）；我推荐原文提过的 (b)，因为 (a) 正是 B1 的来源，还带出 H1′、M1′。
3. 原 §8.5 结论“可开工”；我的结论“修后可开工，先改 B1”。
4. 原审未涉及：控制者交接（H1′）、倾斜车体的转炮坐标系（M2′）、眼点滞后（M3′）、两种模式下分划含义（M4′）、optics 字段来源（L1′）。
5. 一致处：§2 事实、S1 入口（`tryEnter` L255 / L270、`CannonScopeBlock.use`）、协议 2→3、M2（新炮塔归 CREW-P3T）、L2 证明方式。

### 8.7 原审卡者复核（11-18，Opus 5.5 审卡会话；差异 `be6669fda..78277d49b`，只改了卡）
- **认可抽查 B1，原 H1 方案 (a) 是我推荐错了。** 我在 §8.3 只考虑了“别人占用 → 车组让位”，漏看了一点：车组自己占用后，`tryFire` 只查 `isOccupiedBy`，主通道的 `CannonScopeFirePacket` / `CannonScopeRangeZeroPacket` 就对车组炮手开放了，可以绕过开火闸和弹药记账。改用 (b′)（车组不占用）是对的；顺带 H1′、M1′ 和车组自锁的问题也一起消失。
- 逐条核对差异：
  - **B1**：已改。`holdScope / releaseScope`、占用者表、`scopeOwner` 都已删；owner 判定照 P3 不变；`CannonScopeOccupancy` 不改。§4 里的三条按 (b′) 划掉原文、申请改写：新增“视角开着时占用表里没有车组炮手”，以及伪造开火包、伪造归零包的两条反例，验收没有变弱。
  - **M2′**：已改。手动转炮在炮座本地角上累加并夹限位，镜头 = 期望方向，屏上另画炮管实际指向；新增斜坡（前倾 ≥ 10°）限位验收。
  - **M3′**：已改。客户端按 `poceId` 对应的炮实体逐帧合成目镜点；验收补注“炮静止时 ≤ 0.05 格，转炮中 ≤ 0.3 格”。
  - **M4′**：已改。鼠标模式下刻线变暗只作参考；手动模式下不加弹道修正，只加归零抬高角，并有两个靶距的量化判据。
  - **L1′–L4′**：已改。`magMin` 写死为常量，灵敏度只在客户端，NBT 值组包前夹到合法范围，取下 / 翻面后 ≤ 20 刻更新，写明协议握手拒连，清理路径按四个出口列。
- **低（建议，不阻塞）**：M4′ 手动模式的“归零抬高角”最简单的做法是把瞄准点设为 `镜线原点 + 方向 × RangeZero`，交给 P3 原来的火控去解，这样自动和 P3 用同一个弹道解，不必在 `crew/` 里另写 `zeroElevation`（`crew/` 本来也不能引用 `ai.ground` 的 `GroundGunSpec`）。若保留 `zeroElevation`，要确认它只依赖 `firecontrol` 包，并在层契约测试里覆盖。
- **结论：通过（可开工）。** 整合会话要求抽查会话也确认通过，由抽查会话复核后开工。

### 8.8 抽查复核（11-18，Opus 5.5 抽查会话；复核 `78277d49b` 与 `7b74dbbbe`，只改卡）
- **B1 已关闭**：车组不占用，`holdScope / releaseScope`、车组占用者表、`scopeOwner` 已删，`CannonScopeOccupancy` 不改；`scopeHeld` 照 P3 判 HAND。由此 H1′、M1′ 不再适用。§4 三条改写申请（原文划掉保留）覆盖了 B1 的反证（无车组占用、现代炮镜 → HAND、伪造 `CannonScopeFirePacket` / `CannonScopeRangeZeroPacket` 无效），**作为抽查方同意这三条改写**。
- M2′、M3′、M4′、L1′–L4′ 已按建议写死，验收补了斜坡、转炮中眼点、靶距 100 / 400 判据，均可量。
- 新发现两条，不影响开工，不需再复审：
  - **N1（中）手动模式“不加弹道修正”在接口上没落点。** `CrewGunBackend` 只有 `aim(level, ship, worldPoint, tick)`（`CrewGunBackend.java:29`），后端经 `GroundGunnery.aimAt` 按点解弹道。**`7b74dbbbe` 已按此改（`manualAim`），与 §8.7 原审建议一致，已关闭：**手动模式下胶水取 **瞄准点 = 目镜 + 镜线方向 × `RangeZero`**（世界坐标、过 `inWorld`）走原 `aim`，弹道解自然给出归零抬高角；不新增后端方法、不绕开 `GroundGunnery`（GV-17）。`zeroElevation` 已从 `crew/` 去掉。
  - **N2（低）客户端合成目镜的坐标与分层。** 客户端炮实体在船坞坐标，`eyeWorldOnPoce` 的结果要再经船的渲染变换到世界（同 P3 `CrewGunView` 处理 sight 的做法）；`crew/client/` 引 `cannon.CannonScopeAttachments` 时，在 §4.1 层契约里写明允许（只引这一个公共静态算式），或经 `CrewGunBackend` 一侧的客户端适配类转一手。
- **结论：可开工。** 抽查方与原审卡方（§8.7）一致；§4 三条改写申请抽查方同意。N2 由执行者开工时在卡上写定。

### 8.8 代码审查（11-18，Opus 5.5 审卡会话；`feat/crew-p3s-scope@ba522c457`）
- 交付物：基线是整合线 `773ba11ce`，也就是当前整合线头；`git merge-tree` 无冲突。
- 本审查环境复跑：
  - `test_crew_rules.py`：298/298，变异 134/134（`--mutate`）；
  - 层契约：`crew/`、`crew/client/` 不引用地面 AI、TAOV，也不越界引用炮镜类。
  - 容器 30/30 和 P3 回归 21/21 是执行者在 TK-017 台上的结果，日志在 `tools/ai/crew/logs/p3s-*.txt`，本环境没有复跑。
- **结论：通过，可以合线。** 没有阻断、高、中问题；有 1 条需用户拍板（不挡合线）、2 条低。

**逐项核对**
1. **S1**：
   - `CannonScopeInteract.tryEnter` 开头拒绝。客户端请求、炮实体交互、炮的构件三条进镜路径都经过它。拒绝时只发提示和一行日志，不发 `EnterCannonScopePacket`。
   - `CannonScopeBlock.use`：保留存档里旧占用者自己退出的分支，其余进镜一律拒绝；绑定分支（潜行右键）没动。
   - 挂上、取下、扳手翻面在 `CannonScopeInteract` 的其他分支里，没改。
   - 现代炮镜没碰。
2. **B1 (b′)**：
   - 全分支没有任何 `tryOccupy` / 占用写入。
   - 我核了两条主通道包的服务端拦截：`ScopeTaovBridgeInner.tryFire` 第一行就查 `isOccupiedBy`（L105），`CannonScopeRangeZeroPacket` 也查（handle L41 附近）。车组从不占用，所以车组炮手伪造这两个包都会在第一行被拒。按代码已证，“真 TAOV 路径拦截”这一条的运行待验可以降为一般游戏内检查。
   - 手动瞄点 `layPoint / manualAim`：原点 + 方向 × max(RangeZero, 50)，交给 P3 原有的火控去解，**同一个弹道解**（采纳 §8.7 的建议）。
   - `steer` 在炮座本地角上累加并夹限位；`localToWorld / worldToLocal` 用船的三根轴做基，归一化后可以容许缩放的船。
3. **`CrewScopeRead` 抽取**：
   - `handHeld` 与原 `GroundGunBackend.scopeHeld` 逐行相同（占用者在船所在维度或船坞维度、TAOV 认领）。
   - 新增的 optics 读取符合要求：20 刻缓存；炮膛空时沿用上次弹道，第一次读不到则用默认值；读弹异常和读眼点失败都按船只记一次日志；`forget / clear` 会清这些表。
   - 不引用地面 AI 和 TAOV（`ScopeTaovBridge.claimForPlayer` 只读静态表，不会加载 `ScopeTaovBridgeInner`）。
4. **协议 / 包**：
   - `crew` 协议 3；optics 包 id 3（S2C）；`CrewGunPacket` 的 flags 第 1 位为 manual，原字节不变；
   - `CrewGunOptics` 紧凑构造器做全量夹取：分划名截断、倍率、归零 0–500、侧边 ±1、俯仰范围、弹道参数；网络解码同样经过夹取；
   - 服务端校验沿用 P3。客户端伪造 `manual` 位也只是改用归零距离当瞄准点，不会多出任何能力。
5. **客户端**：
   - 手动模式经 `MovementInputUpdateEvent` 清零移动输入，转炮读的是按键本身，不受影响；
   - 切回鼠标模式时，把玩家视角对到期望方向；
   - `CannonScopeOptics` 只新增两个方法，原 `renderBattery` 没动；
   - `CrewGunSightBook` 按四个出口清理（离座类、删船 / 回池、停服、后端变了）。
6. **§6.4 的七条偏离**：
   - 1、2、4、5、7 认可。第 7 条是火控在默认弹道射程边缘时低弧解不单调，与本卡无关，我同意不在本卡改。
   - 第 6 条（旧放置方块的拒绝分支只过了编译）列入运行待验即可，这个分支只是两行。
   - **第 3 条须用户拍板，见下。**

**须用户拍板（不挡合线）**
- **U1 归零距离改不了**：S1 之后没有任何地方能改 T0 炮镜的归零，手动模式就固定按挂上时的归零（未设为 50 格）。两种做法：
  - (a) 车组视角里加一个“调归零”键，`radaraddon:crew` 新增一个 C2S 包（协议升 4），服务端校验这名玩家是这条船的炮手、这座炮座上确实挂着炮镜，再写回挂件；
  - (b) 在 T0 炮镜物品的设置界面里加归零，挂上之前设好，不动协议，但改的时候要取下来重挂。
  - 我倾向 (a)，手感接近原来的炮镜；可作为一张小卡。

**低**
- **L1** `CannonScopeInteract` 里 `ALONE_ENTRY=false` 之后保留了整段旧进镜代码“供参考”，成了死代码。建议删掉，在注释里指向本卡和提交号即可；不删也不影响行为。
- **L2** `refuseAlone` 每次点击都打一行 INFO 日志，玩家连点会刷屏。改成按玩家每 5 秒最多一次，或降为 DEBUG。

**运行待验（整模组构建后）**：
- 真 TAOV 炮上手动模式的抬高角；
- 旧放置方块的拒绝提示；
- 专用服启动不加载客户端类；
- 夜视 / 热像不涉及（只做 T0）。

### 8.9 归零增量复审（11-18，Opus 5.5 审卡会话；差异 `b5b8e16ba..a99376b60`）
- 本审查环境复跑：`test_crew_rules.py` 308/308，`--mutate` 147/147，层契约通过；`git merge-tree` 对当前整合线无冲突。
- **主通道没动**（核对 diff 属实）：`CannonScopeSettingsPacket`、`RadarAddonNetwork`、主协议都没改。设置界面只有归零这一行改走 crew 通道。
- 新包 `CrewGunZeroPacket`：crew 通道 id 4，C2S。P3S 还没合线，所以协议仍是 3，这样处理可以接受。在 `enqueueWork` 里处理。
- **GUN 路径（Z1）**，以下各项都已做到：
  - 每人每刻最多 4 个包，数值夹在 0–500；
  - `zeroGun` 要求发包者坐在本船的乘员座上、本船有会话、状态为 GUN、而且他就是在瞄准的那个人；
  - 后端 `setZero` 先确认 `peek` 到 T0 炮镜，再调 `updateRangeZero`，并让 optics 缓存失效；
  - 同一刻 `pushOptics` 推给本船乘员。
- **HAND 路径（Z2）**：以收包时那只手里的物品为准。只认 `instanceof CannonScopeItem`；现代炮镜的物品类 `ModernCannonScopeItem extends BlockItem`，不是它的子类，所以会被拒。手里换成别的东西也拒绝。**已做到。**
- 日志：每次修改都记；拒绝按人节流，并带上被略过的条数。L1（删掉旧进镜死代码）、L2（`refuseAlone` 日志节流）：**已修。**
- **低（不挡合线）**：`CannonScopeInteract.REFUSE_LOGGED` 的注释写“登出时丢弃”，但代码里没有任何地方移除它的条目，也没在停服时清。每个玩家只占一条，影响很小。可以在 `ServerEvents` 的登出处理里顺手 `remove`，或者把注释改掉。
- **结论：通过，可以合线**（连同 §8.8）。运行待验同执行者所列：现代炮镜物品的拒绝（台上没有这个物品，目前靠 `instanceof`）、专用服、改归零后真 TAOV 炮的抬高角。
