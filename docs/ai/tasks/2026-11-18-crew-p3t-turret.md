# CREW-P3T 车组炮手操纵自制炮塔（座圈 + 耳轴炮），T0 炮镜挂到耳轴炮上

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿，待审卡。Q-T2 用户 11-18 已定（离炮手座位最近的那座，§3.1 / §3.2 已写死）；Q-T1 按 A3 结果定，不挡开工；Q-T3 交整合会话另派。
- 来源：
  - 用户 11-18 原话：“炮手的相关 炮塔 和炮镜应该都在做了 你整合他们的工作”。由 CREW 牵头整合。
  - [PL-023](../plans/PL-023-turret-loader-20261118.md) P3：“`CrewGunBackend` 后端、租约”。
  - [PL-020](../plans/PL-020-crew-control-20261117.md)：[CREW-P3](2026-11-18-crew-p3-gunner.md) 已合（`172001867`）；CREW-P3S（`card/crew-p3s-scope`，卡 `docs/ai/tasks/2026-11-18-crew-p3s-scope.md`）审卡修后可开工。
- 分工（TURRET 会话 11-18 已同意：`crew/*` 归 CREW，`turret/*` 的口子归 TURRET）：
  - **A 段**：TURRET 会话（Fable 5.2），分支 `feat/turret-p3-port`。改 `turret/*`，提供 §3.1 的接口。
  - **B 段**：CREW 会话（Opus 5.5 / 高），分支 `feat/crew-p3t-turret`。改 `crew/*`，以及 §3.3 列出的 `cannon/` 两处。
  - B 依赖 A 的签名。A 先合，或 A 推送后 B 合入 A 的分支开工。
  - 都由整合会话派单，不自动派发。
- 准入：能推送 GitHub；能在 TK-017 容器真客户端跑（台上装 CBC；没有 TAOV）。
- 审查：Opus 5.5 审查子会话，不是 CREW 或 TURRET 执行会话。审卡和代码审查都由它做；A、B 两段分别审。
- 基线：`integrate-20261014@1ca425ec7`（含 P3 `172001867`、TURRET P1/P1b/P2/P4、P2b `09904ea42`）。B 在 P3S 合线后要 rebase 到含 P3S 的整合线。
- 部署：本卡不部署；合线后由 Grok 构建部署。
- 相关技术卡：
  - [TK-018](../../../工作经验/tech/TK-018-crew-control.md)：不变量 0、1、3、6、10、12、14、15；
  - [TK-022](../../../工作经验/tech/TK-022-turret-ring.md)：炮塔座圈；
  - [TK-013](../../../工作经验/tech/TK-013-cbc-cannons.md)：CBC 大炮。
- 不许碰：
  - Registry ID、方块实体 NBT 键、SavedData（含 `radaraddon_cannon_scopes` 的格式；只许多认一种炮座方块，见 §3.3）；
  - `GroundGunBackend` 的行为（P3 已合）；
  - `/radar_turret` 的行为（仍按 HAND 写）；
  - CBC 源码与它的弹；
  - 主通道协议。

## 1 玩家可见结果
1. 车体上的乘员座里**轻按 Shift**，打开 P3 的炮手视角。车上有装好炮的自制炮塔（座圈激活、耳轴上装着 CBC 炮）时，视角操纵的就是这门炮：
   - 看哪里，炮塔就限速转过去（座圈转速），炮管按准星下的距离抬起（耳轴俯仰速度，含弹道修正）；
   - 左键开火：大炮“出膛才算一发”；机关炮按住连发，发数按真实出膛计；
   - 弹药扣真实物品（同 P3：车上箱子；另加炮塔自己挂载的存储，见 §3.2）。
2. 让位：有人用 `/radar_turret` 手动转炮（HAND）时，车组让出，屏上显示“有人在手动操炮”。这和 P3 遇到 TAOV 炮控时的让位一样。
3. 炮镜（接 P3S）：T0 炮镜可以挂到耳轴炮上。挂了之后，轻按 Shift 打开的就是这具炮镜（目镜眼点、分划、倍率），也能切 WASD 手动转炮（P3S S2）。
4. 一条船一个炮手、一门炮（P3 / S4）：车上有多座炮塔时，炮手操**离他座位最近的那座**（用户 11-18，Q-T2）。

## 2 已证事实（`1ca425ec7`；CREW 11-18 读 + 子代理逐处核对 + TURRET 会话回信）
**车组侧（P3 已合）**
- `crew/CrewGunBackend.java:14-64`：后端合同。
  - 方法：`present / owner / sightLocal / aim(worldPoint) / fire / he / readout / release(stopMount) / take / letGo / forget / clear`；
  - `fire` 返回 true 表示一发出膛（:31）；
  - 注册与选择：`CrewGun.register(b, priority)`（:57-64），`pickBackend` 留用当前后端，否则取优先级最高、`present` 的那个（:79-85）。
- 唯一实现是 `crew/backend/GroundGunBackend`（优先级 0）：
  - 找炮座经 `GroundTankBuild.findMount`；
  - 火控 `new GroundGunnery(port, spec, id, MAX).crewOwned()`（:125-126），弹道和装填全在 `GroundGunnery`；
  - 装填走 `CrewAmmoPort implements GroundTurretPort, CrewLoadOps`：从车上箱子取弹，经 `GroundTurretMount.insertItem` 推进炮闩，CBC 自己完成装填（`GroundGunLoader.insert(cannon, poce, …)`）。
- `ai/ground/gun/GroundTurretPort`：`GroundGunnery` 对一门真炮的全部要求。
  - 方法：`alive / gameTime / shipRotation / shipOmega / shipWorld / pointVelocity / trunnionWorld / gunYawLocal / gunPitchLocal / command(yaw, pitch, slew, urgent) / bore / insert / fire / pitchRange`；
  - 实现只有 `GroundTurretMount`（CBC 炮座 + TEL）。
- `CrewAmmoPort` 绑死在 `GroundTurretMount` 上（`mount.ship()`、`mount.insertItem`）。

**炮塔侧（PL-023，已合部分）**
- 炮塔是 Create 装置：座圈上胶粘的结构整体变成一个 `CranePartEntity`，由 `TurretRingBlockEntity` 每刻摆姿态，不是 VS 子船。
- 偏航：`ring.command(who, yawDeg, slew)`，经 `TurretLease`，顺序 HAND 3 > CREW 2 > AI 1，40 刻不写自动让出；`halt(who)`。
- 耳轴：`TurretTrunnionBlockEntity` 是 CBC 的俯仰控制器（`ControlPitchContraption.Block`），炮是 CBC 的 `PitchOrientedContraptionEntity`（POCE）。
  - 现有 `command(deg, rate)` 没有租约；
  - `fire()` 走 CBC 红石入口，返回“已下令”，不是“已出膛”；
  - 俯仰范围：大炮 −10..+60，机关炮 −10..+85。
- 炮塔里的箱子在装置内部，`CrewAmmoStore` 只读世界里的方块实体，看不到。`TurretAmmo` 能读装置存储（殉爆用）。
- 炮塔方块不计船质量（P1 卡 :106），**未修**，见 §7。
- T0 炮镜只认 CBC `cannon_mount / fixed_cannon_mount`（`cannon/CannonScopeAim.java:185-187`、`CannonScopeItem.java:40`），耳轴挂不上。
  - 眼点由 `CannonScopeAttachments.eyeWorldOnPoce(poce, side, …)` 按 POCE 算。耳轴炮也是 POCE，TURRET 确认它的偏航已含炮塔转角。

**TK-018 不变量（违反 = 阻断）**：
- 0；
- 1：按船号缓存，回池、删船时清；
- 3：跨刻占用要有释放路径；
- 6：每门炮一个写者，玩家亲手优先；
- 10：眼点、射线过 `inWorld`；
- 12：只读已加载区块、已有方块实体；
- 14：车组包走 `radaraddon:crew`，只带意图；
- 15：顶层类，客户端类不进专用服。

**TK-022 不变量**：
- 炮的姿态只有耳轴伺服 + 座圈伺服两个来源；
- 开火只调 CBC 的 `fireShot`；
- 状态存座圈方块实体 NBT，不挂船号。

## 3 设计（定死）
### 3.1 A 段：`turret/TurretGunPort`（TURRET，签名照 TURRET 11-18 回信写死）
新顶层类，静态方法，服务端线程；只读方法无副作用。
- ~~`static @Nullable TurretRingBlockEntity primary(ServerLevel level, Object ship)`~~ → `static @Nullable TurretRingBlockEntity nearest(ServerLevel level, Object ship, BlockPos seatYard)`（用户 11-18，Q-T2）：这条船上装着炮的激活座圈里，离炮手座位（船坞坐标）最近的那座；距离相等取船坞坐标最小的。没有激活座圈或没有装好炮 → null。按船号从激活座圈登记表里筛，不扫方块。
- `static List<TurretRingBlockEntity> all(ServerLevel level, Object ship)`：留给以后多炮塔。
- `static @Nullable TurretTrunnionBlockEntity gun(TurretRingBlockEntity ring)`：主炮耳轴，`running()` 且炮实体已加载。
- `static double[] bearing(ring, gun, Vec3 worldPoint)` → `{yawDeg, pitchDeg}`：从炮枢轴看向世界点，换算到座圈的搭建朝向偏航（与 `ring.command` 同一约定），以及几何仰角。船的姿态已算进去，弹道不含。
- `static Vec3 sightLocal(ring, gun)`：炮枢轴上方一点，船本地坐标，随炮塔转角变化。
- 耳轴加 who 版本：`boolean command(int who, double deg, double rateDps)`、`void halt(int who)`、`boolean fire(int who)`、`void ceaseFire(int who)`。
  - 炮塔上的耳轴和座圈**共用一个租约**（一座炮塔一个写者）；
  - 不带 who 的旧方法保留，按 HAND 走（`/radar_turret` 不变）。
- `long shots()`：单调递增的出膛计数（逐刻累计炮闩、弹匣、缓冲的减少量）。大炮的 `fire(who)` 返回 true 也表示这一发真出膛。
- 弹药：`ammoUnits(ring)`、`ammoStacks(ring)`（只读）、`ItemStack takeAmmo(ring, Predicate<ItemStack>, int n)`（从炮塔挂载存储取出）。
- **新增（CREW 提议，TURRET 核签名）**：`static GroundTurretPort groundPort(ServerLevel level, Object ship, TurretRingBlockEntity ring, TurretTrunnionBlockEntity gun)`。让 P3 的 `GroundGunnery` 原样驱动耳轴炮：
  - `command(yawLocal, pitchLocal, slew, urgent)` → `ring.command(CREW, …)` + `gun.command(CREW, …)`，船本地 → 座圈搭建朝向的换算在 A 内；
  - `bore / insert` → `GroundGunLoader.bore / insert(cannon, poce, …)`，与 `GroundTurretMount` 同一套 CBC 速射炮闩装填。A 要在容器里证明它对耳轴上的 POCE 有效（§4 A3）；
  - `insertItem(stack, simulate)`：同 `GroundTurretMount.insertItem`，给车组装填用；
  - `fire()` → `gun.fire(CREW)`，出膛才 true；
  - `pitchRange()` → `gun.pitchRange()`；`trunnionWorld / gunYawLocal / gunPitchLocal` 读耳轴与座圈；
  - `alive()` → 座圈激活、炮已装、船在本 level。

### 3.2 B 段：`crew/backend/TurretGunBackend`（CREW）
- 注册优先级 1，高于 `GroundGunBackend` 的 0。一条船同时有 CBC 炮座和自制炮塔时，取炮塔。
- 选哪座（用户 11-18，Q-T2）：P3 的当前控制者（`CrewGun` 会话里的 `ctl`）所坐的乘员座 → `TurretGunPort.nearest(level, ship, 座位)`。控制者换人或换座、座圈收起 / 激活时重选，其余时间按船缓存；没有控制者时用船上第一个乘员座（只为 `present` 判定）。
- `present`：`nearest(...) != null && gun(ring) != null`。
- `owner`：映射 `ring.lease().holder(gameTime)`：FREE → FREE，AI → AI，CREW → 车组，HAND → HAND。战役单位照 P3 规则不接管（复用 `GroundGunBackend.campaignUnit` 的判定，抽成共用静态方法）。
- 火控：`new GroundGunnery(new CrewTurretAmmoPort(level, groundPort), spec, id, MAX).crewOwned()`，与 P3 同一条路径，弹道修正和装填照旧。
  - `spec`：从耳轴炮的 CBC 类型读口径和初速，与 `GroundGunBackend.spec` 同法。
- 装填：
  - `CrewAmmoPort` 抽出接口 `CrewBreech { Object ship(); ItemStack insertItem(ItemStack, boolean); double[] trunnionWorld(); }`；
  - `GroundTurretMount` 和 A 的 `groundPort` 返回对象都实现它（`GroundTurretMount` 只加 `implements`，行为不变）；
  - 弹源顺序：先炮塔挂载存储（`TurretGunPort.takeAmmo`），再车上箱子（P3 的 `CrewAmmoStore`）。
- 机关炮：`fire` = 按住扳机（`gun.fire(CREW)` 每刻续）；发数取 `shots()` 的差值；弹匣打空就在屏上显示“弹匣空”，不自动换弹匣（§3.4）。
- `he`：大炮按 P3 的 HE / AP 换弹种（装填走 `insert(cartridge, he)`）；机关炮为空操作，提示“机关炮不能换弹种”。
- `release(stopMount)`：`ring.halt(CREW)`、`gun.halt(CREW)`、`gun.ceaseFire(CREW)`，每条释放路径恰好一次（TK-018 #3）。
- `sightLocal`：`TurretGunPort.sightLocal(ring, gun)`；挂了炮镜时用目镜点（§3.3）。
- 缓存：按船号缓存 `ring / gun / gunnery`，20 刻复核一次；回池、删船、座圈收起（`!active`）、停服时清（TK-018 #1）。

### 3.3 B 段：T0 炮镜挂到耳轴炮上（接 P3S，共享文件只加不改）
- `CannonScopeItem.useOn` / `CannonScopeAim`：可挂的方块多认一种 `turret_trunnion`。挂件仍按“维度 + 方块 BlockPos”索引，存档格式不变。
- 眼点：`eyeWorldOnPoce(gun.poce(), side, …)`，同一个函数。
- `TurretGunBackend.optics`：与 P3S 在 `GroundGunBackend` 上的实现同法。**车组不占用炮镜**（P3S 独立抽查 B1 定 (b′)），没有 `holdScope / releaseScope`。
- 目镜点：客户端按耳轴炮的客户端炮实体（POCE）逐帧合成（P3S 抽查 M3′）。
- 手动转炮（P3S S2）：按炮座本地角累加（P3S 抽查 M2′），俯仰限位取 `gun.pitchRange()`；手动模式下服务端不加弹道修正，炮管 = 镜线 + 归零距离（P3S 抽查 M4′）。

### 3.4 明确不做
- 乘员座放进炮塔里（PL-023 P5，TURRET 同意）；
- 一船多座炮塔各配炮手（S4：一个炮手一门炮；`all()` 留口）；
- 机关炮自动换弹匣、自动装填机（PL-023 P5 弹药架）；
- AI 坦克改用新座圈（PL-023 P3 的另一半，另开卡）；
- 炮塔方块计入船质量（§7 Q-T3，另派）；
- 炮管被车体挡住的探测；并列机枪（CREW-P3C）。

### 3.5 网络 / 存档
- `radaraddon:crew` 协议：B 段不加包。炮塔沿用 P3 的状态包和 P3S 的 optics 包，版本号随 P3S。
- 无新 Registry ID、NBT、SavedData。耳轴的租约只存在内存（座圈的租约本来如此）。

## 4 验收（不许删改；要改先在卡上申请）
**A 段（TURRET）**
1. 纯测试（`tools/ai/turret/test_turret_pure.sh`）：
   - 座圈 + 耳轴共用租约：CREW 写入时 AI 写不进，HAND 抢占后 CREW 写不进，40 刻后让出；
   - `bearing` 在船转 0 / 90 / 180°、炮塔转 30° 时的换算；
   - 变异 ≥ 4 全杀。
2. 容器：`/radar_turret` 手动（HAND）照旧，旧行为回归通过。
3. 容器：`groundPort` 对耳轴上的 CBC 大炮完成 `insert`（弹 + 药筒）→ `bore() == BORE_READY` → `fire()` 为 true，同一刻 `shots()` +1。日志写明炮型。
4. 容器：机关炮按住扳机 40 刻，`shots()` 增量 = 弹匣实际减少的发数。

**B 段（CREW）**
5. 纯测试（`tools/ai/test_crew_rules.py`，真实 `crew/` 类）：
   - owner 映射四种；
   - 多座炮塔选离控制者座位最近的那座，距离相等取船坞坐标最小的；控制者换座后重选（用户 11-18，Q-T2）；
   - 选后端：炮塔 > 炮座 > 无；
   - 释放路径每条恰好一次；
   - 弹源顺序：先炮塔存储，再车上箱子；
   - 变异 ≥ 6 全杀，P3 原用例照过。
6. 容器真客户端（TK-017，台上用真 `turret/*`）。车上一座自制炮塔，耳轴装 CBC 大炮：
   - 坐车长座轻按 Shift → 视角打开，`TurretGunBackend` 被选中（日志）；
   - 看向 200 格外的靶：炮塔转到位，`gunYawLocal` 与视线夹角 ≤ 1°；
   - 开火：弹击中靶子 5 格内（截图 + 日志）；
   - 弹从炮塔存储扣，存储空了再从车上箱子扣（日志计数）；
   - `/radar_turret` 介入 → 车组让位（HAND），屏上提示；放开 40 刻后车组可再接。
7. 容器：耳轴装机关炮，按住左键 2 秒 → 发数 = `shots()` 增量，屏上计数一致。
8. 容器：耳轴挂 T0 炮镜 → 视角眼点与 `eyeWorldOnPoce` 距离 ≤ 0.05 格；手动转炮的俯仰限位 = `pitchRange()`。
9. 回归：只有 CBC 炮座的车 → P3 的 16 项照跑全过（`GroundGunBackend` 不受影响）。删掉 `TurretGunBackend` 的注册 → 第 6 项失败（旧代码失败演示）。
10. 源码检查：Registry ID、NBT、存档格式零改动；`GroundGunBackend` 的行为零改动（`GroundTurretMount` 只加 `implements CrewBreech`）。

- 游戏内检查（运行待验，整模组构建后）：
  - 真车上的自制炮塔，鼠标和手动两种方式瞄准、开火，扣实物；
  - 多人同车时只有一人在操炮；
  - 专用服启动不加载客户端类。

## 5 自检（交付前逐条勾）
- [ ] A / B 各自已推送，提交号：
- [ ] 编译通过（测试台真 MC 类路径；整模组待 Grok）
- [ ] 纯测试 / 变异 / 回归通过数；容器真客户端通过数
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服 / 回池 / 删船 / 座圈收起时清
- [ ] 协议 / 存档键 / 注册 ID 未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] TK-018、TK-022 不变量逐条对照

## 6 结果（执行者填）

## 7 风险与未知（含待用户定）
- **Q-T1（用户定，不挡开工）**：大炮的装填。
  - 本卡用 P3 的车组装填：弹从炮塔存储或车上箱子取，推进 CBC 速射炮闩。前提是 A3 证明 `GroundGunLoader` 对耳轴炮有效；
  - 无效时，这次只能打掉膛里已装的那一发，装填另开卡（TURRET 建议单独卡，涉及 CBC 构件里的活方块实体）。
- **Q-T2（用户 11-18 已定）**：一条船上有多座炮塔时，炮手操**离他座位最近的那座**。TURRET 原先的默认提议（船坞坐标最小的那座）不用，只在距离相等时用来决胜负。
- **Q-T3（整合会话派）**：炮塔方块不计船质量。
  - 炮塔激活后，这部分质量从 VS 船上消失（T72 例约 41%）：悬挂会变，TAOV 池船有 2 秒判死的风险；
  - 玩家自己的车上，后果是车变轻；接 AI 坦克之前必须修；
  - 要经 `VsPhysics` 给船补质量，TURRET 没在做，需整合会话另派。
- `bearing` 的偏航约定（相对搭建朝向）和 `GroundGunnery` 的船本地约定不同，换算放在 A 的 `groundPort` 里。B 只看 `GroundTurretPort`，避免两边各算一遍。
- 机关炮的 `GroundGunSpec`（射速、弹匣）P3 是否覆盖，执行时核对；不覆盖就只给“按住连发”，不给弹道修正，并写在 §6。
