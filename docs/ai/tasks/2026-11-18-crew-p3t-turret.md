# CREW-P3T 车组炮手操纵自制炮塔（座圈 + 耳轴炮），T0 炮镜挂到耳轴炮上

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：B 段实现、离线与容器验证完（§6，11-18），待 B 段代码审查；推送按整合会话安排排在 TURRET P5 之后。原状态：审卡修后可开工（§8，`0afcc1c94`）；H1、H2、M1–M4、L1–L3 已改卡（11-18），待审卡会话复看差异。Q-T2 用户 11-18 已定（离炮手座位最近的那座，§3.1 / §3.2 已写死）；Q-T1 按 A3 机械判定，不挡开工；Q-T3 已由整合会话派给 TURRET 作 P5。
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
  - ROSTER 例外（整合会话 11-18 认可）：A 段执行者是 Fable 5.2，审查仍由 Opus 5.5 做。依据是用户 11-17 原话“不要用 fable 去审查卡了 fable 额度不够了”；TURRET P1–P4 也是这样审的。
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
  - 审卡 H2，写死三点：
    1. 只有 `/radar_turret`（`TurretCommands`）按 HAND 进租约。炮塔内部的写入（收起时放平炮 `t.command(0, NaN)`，`TurretRingBlockEntity` L297；以后的殉爆、残骸、修理）走**不进租约**的内部方法，不计为 HAND；
    2. 耳轴的 who 版本 `command / fire` 在所属座圈 `!active || stowing` 时一律拒绝；
    3. `nearest / all` 只返回 `active && !stowing` 的座圈。
- 续租（审卡 H1）：`static void hold(TurretRingBlockEntity ring, int who, long now)`。只 `claim` 租约，不改转向和俯仰的目标。车组持炮期间每刻都调，GUN 和 IDLE 状态都调（`GroundGunnery` 对端口的 `command` 有节流，IDLE 时又不发命令，只靠 `command` 续租会在 40 刻后丢掉）。
- 机关炮扳机（审卡 L3）：`fire(CREW)` 每刻续扳机。租约一丢（holder 不是 CREW 或座圈收起），A 立即 `ceaseFire`，不让 CBC 按 `TRIGGER_TICKS` 打完一串（`TurretTrunnionBlockEntity.fire` L198-216）。
- `long shots()`：单调递增的出膛计数（逐刻累计炮闩、弹匣、缓冲的减少量）。大炮的 `fire(who)` 返回 true 也表示这一发真出膛。
- 弹药：`ammoUnits(ring)`、`ammoStacks(ring)`（只读）、`ItemStack takeAmmo(ring, Predicate<ItemStack>, int n)`（从炮塔挂载存储取出）。
- 炮镜挂件（审卡 L2）：耳轴是“留位方块”，炮塔激活时仍是原位真方块。拿 T0 炮镜点耳轴时，激活状态下的点击经 `TurretLiveInteraction` 转给原方块（`CannonScopeItem.useOn` 拿到耳轴真实的 BlockPos），收起状态下直接点。挂件按耳轴 BlockPos 索引，收起、再激活后位置不变，仍然认得到。A 段在实现时核对 `TurretLiveInteraction` 现有的转发是否已覆盖这种情况，不够就补。
- **新增（CREW 提议，TURRET 核签名）**：`static GroundTurretPort groundPort(ServerLevel level, Object ship, TurretRingBlockEntity ring, TurretTrunnionBlockEntity gun)`。让 P3 的 `GroundGunnery` 原样驱动耳轴炮：
  - `command(yawLocal, pitchLocal, slew, urgent)` → `ring.command(CREW, …)` + `gun.command(CREW, …)`，船本地 → 座圈搭建朝向的换算在 A 内；
  - `bore / insert` → `GroundGunLoader.bore / insert(cannon, poce, …)`，与 `GroundTurretMount` 同一套 CBC 速射炮闩装填。A 要在容器里证明它对耳轴上的 POCE 有效（§4 A3）；
  - `insertItem(stack, simulate)`：同 `GroundTurretMount.insertItem`，给车组装填用；
  - `fire()` → `gun.fire(CREW)`，出膛才 true；
  - `pitchRange()` → `gun.pitchRange()`；`trunnionWorld` 读耳轴；
  - `gunYawLocal / gunPitchLocal`（审卡 M2）：从 POCE 读**炮膛实际朝向**，换成船本地角，不读伺服设定值或座圈的 `yaw()`。`GroundGunnery` 的“已对准”开火闸靠读回角与想要角的差，读设定值的话命令一下就算对准，开火闸形同虚设；
  - `alive()` → 座圈激活、炮已装、船在本 level。

### 3.2 B 段：`crew/backend/TurretGunBackend`（CREW）
- 注册优先级 1，高于 `GroundGunBackend` 的 0。一条船同时有 CBC 炮座和自制炮塔时，取炮塔。
- 选哪座（用户 11-18，Q-T2）：P3 的当前控制者（`CrewGun` 会话里的 `ctl`）所坐的乘员座 → `TurretGunPort.nearest(level, ship, 座位)`。控制者换人或换座、座圈收起 / 激活时重选，其余时间按船缓存；没有控制者时用船上第一个乘员座（只为 `present` 判定）。
- 改选交接（审卡 M4）：改选的同一刻，先对旧炮塔 `letGo`（停转、放租约），再对新炮塔 `take`，同一刻不能两座都持有 CREW 租约。
- `present`：`nearest(...) != null && gun(ring) != null`。
- `owner`：映射 `ring.lease().holder(gameTime)`：FREE → `OWNER_FREE`，AI → AI，**CREW → `OWNER_FREE`**（P3 的 `CrewGunRules` 没有“车组”这个 owner 值，审卡 H1），HAND → HAND。战役单位照 P3 规则不接管（复用 `GroundGunBackend.campaignUnit` 的判定，抽成共用静态方法）。
- `take()`（审卡 H1）：每刻调 `TurretGunPort.hold(ring, CREW, now)`，GUN 和 IDLE 都调。`letGo()` = `ring.halt(CREW)` + `gun.halt(CREW)` + `gun.ceaseFire(CREW)`（holder 已不是 CREW 时，`halt` 本来就不写）。`TurretGunBackend.take / letGo` **不碰** `GroundGunHold`：那是 P3 给 CBC 炮座上的 AI 用的，同船若还有 AI 的 CBC 炮，车组接管炮塔时不能让那门炮也静音。
- 机关炮扳机受 P3 的 `mayWrite`（接管当刻不写）和租约约束（审卡 L3）。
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
- 生命周期事件表（审卡 M1；§4.5 的“释放路径每条恰好一次”按此逐行列）：

| 事件 | 车组看到的状态 | 调用 | 碰不碰已失效的方块实体 |
|---|---|---|---|
| 激活（`present` 由假变真） | 可接管 | 下一次 `pickBackend` 选中，`take` | — |
| 开始收起（`stowing`） | `present = false` | 这一刻 `letGo`（收起中座圈的 `halt` 本来就不写） | 方块实体还在，可调用 |
| 收起完成 | `present = false` | 已 `letGo`，不再调 | — |
| 殉爆 / 残骸（座圈或耳轴方块实体被移除） | `present = false` | 只丢缓存，**不调** `letGo` | 先查 `isRemoved()`，不调用已移除方块实体的任何方法 |
| 炮被拆（`gun() == null`） | `present = false` | 座圈还在 → `ring.halt(CREW)`；耳轴已无炮 → 不调 | 只调座圈 |
| 入库 / 删船 | 会话结束 | `shipGone → forget`，不写 | 不碰 |
| 区块卸载 | 会话暂停或结束（P3 出口） | `forget`，不写 | 不碰 |
| 停服 | 全清 | `clear`，不写 | 不碰 |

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
   - `hold` 续租：只调 `hold`、不发命令 60 刻，租约仍归 CREW（审卡 H1）；
   - 收起过程中 CREW 的耳轴命令被拒，租约不变成 HAND（审卡 H2）；
   - `bearing` 在船转 0 / 90 / 180°、炮塔转 30° 时的换算；另加一组车体前倾 10°、侧倾 10°、炮塔转 30°（审卡 L1）；
   - 变异 ≥ 4 全杀。
2. 容器：`/radar_turret` 手动（HAND）照旧，旧行为回归通过。
3. 容器：`groundPort` 对耳轴上的 CBC 大炮完成 `insert`（弹 + 药筒）→ `bore() == BORE_READY` → `fire()` 为 true，同一刻 `shots()` +1。日志写明炮型。
   审卡 M3 拆成 4 个可判子项，全部通过才并入车组装填（Q-T1）：
   - (a) 弹丸 `insert` 后同一刻 `bore()` 由 EMPTY 变 SHOT，药筒同理 SHOT → READY（顺带在容器里证掉 P3 留下的必查项 R1-M4：同刻判膛）；
   - (b) CBC 冷却中 `insertItem(simulate)` 返回原栈；
   - (c) 车组装填一次后，车上实物恰好 −1；
   - (d) `fire(CREW)` 为真时，同一刻 `shots()` +1。
4. 容器：机关炮按住扳机 40 刻，`shots()` 增量 = 弹匣实际减少的发数。

**B 段（CREW）**
5. 纯测试（`tools/ai/test_crew_rules.py`，真实 `crew/` 类）：
   - owner 映射四种（CREW → `OWNER_FREE`）；
   - 续租：瞄准静止 60 刻后、IDLE 状态 60 刻后，租约仍归 CREW；去掉续期的变异要被杀（审卡 H1）；
   - 改选交接：同一刻先 `letGo` 旧炮塔再 `take` 新炮塔，任何一刻两座都持有 CREW 租约的情况都不出现（审卡 M4）；
   - 多座炮塔选离控制者座位最近的那座，距离相等取船坞坐标最小的；控制者换座后重选（用户 11-18，Q-T2）；
   - 选后端：炮塔 > 炮座 > 无；
   - 释放路径每条恰好一次，按 §3.2 生命周期事件表逐行列（审卡 M1）；
   - 弹源顺序：先炮塔存储，再车上箱子；
   - 变异 ≥ 6 全杀，P3 原用例照过。
6. 容器真客户端（TK-017，台上用真 `turret/*`）。车上一座自制炮塔，耳轴装 CBC 大炮：
   - 坐车长座轻按 Shift → 视角打开，`TurretGunBackend` 被选中（日志）；
   - 看向 200 格外的靶：炮塔转到位，`gunYawLocal` 与视线夹角 ≤ 1°；
   - 开火：弹击中靶子 5 格内（截图 + 日志）；
   - 弹从炮塔存储扣，存储空了再从车上箱子扣（日志计数）；
   - `/radar_turret` 介入 → 车组让位（HAND），屏上提示；放开 40 刻后车组可再接。
7. 容器：耳轴装机关炮，按住左键 2 秒 → 发数 = `shots()` 增量，屏上计数一致。
8. 容器：耳轴挂 T0 炮镜 → 视角眼点与 `eyeWorldOnPoce` 距离 ≤ 0.05 格；手动转炮的俯仰限位 = `pitchRange()`。炮塔收起、再激活后，炮镜仍在、仍认得到（审卡 L2）。
9. 回归：只有 CBC 炮座的车 → P3 的 16 项照跑全过（`GroundGunBackend` 不受影响）。删掉 `TurretGunBackend` 的注册 → 第 6 项失败（旧代码失败演示）。
10. 源码检查：Registry ID、NBT、存档格式零改动；`GroundGunBackend` 的行为零改动（`GroundTurretMount` 只加 `implements CrewBreech`）。

11. （A 段代码审查 AM3 要求新增，11-18；原有各项不改）弹从炮塔挂载存储取出的数量对得上，容器里证明：
    - 炮塔箱子里放 N 发，车组装填取 1 发 → 存储剩 N−1；
    - 收起后，世界里那只箱子剩的数和收起前存储里的一样；
    - 炮塔激活状态下存档、真退出重进（停服后重新载入同一存档）之后，存储里还是同样的数；再收起，箱子里还是同样的数。不多不少。
12. （A 段代码审查偏离 ⑥ 要求新增）不是闭合速射炮闩的大炮（`bore()` 为 UNKNOWN）：屏上提示“这种炮闩不支持车组装填”（理由码 10），不能一直显示“装填中”。

- 游戏内检查（运行待验，整模组构建后）：
  - 真车上的自制炮塔，鼠标和手动两种方式瞄准、开火，扣实物；
  - 多人同车时只有一人在操炮；
  - 专用服启动不加载客户端类。

## 5 自检（交付前逐条勾）
- [x] A 已合整合线（`2d43bcebe`）；B 本地 `feat/crew-p3t-turret`，按整合会话安排：TURRET P5 先合，B 后推。
- [x] 编译通过：测试台真 MC / Create / CBC 类路径，整套炮塔 + 车组；整模组待 Grok。
- [x] 纯测试 335/335；变异 163/163；容器 B 段 turret 25/25（两轮）、reload 2/2（两轮）、auto 5/5；P3 21 项、P3S 全过；短炮管命中不稳的记录见 6.4 第 1 条。
- [x] 旧代码失败：`p3told.jar`（去掉 B 段后端），接管炮塔一项失败（日志 `p3t-old.txt`）。
- [x] 无吞异常。后端的按船表（picks、guns、holds、takenAt、bursts、owners、炮镜缓存）在 `forget`（删船 / 回池 / 区块卸载走 `shipGone`）和 `clear`（停服）时清；座圈收起由选炮时排除收起中的座圈处理。
- [x] 协议 / 存档键 / 注册 ID 未改（`radaraddon:crew` 仍是 "3"，无新包；理由码只追加 10、11）。
- [x] 与整合线：已合入 `4b4287b83`，无冲突。与 SCOPE-M1：`CrewGunBackend.heldMount`、`GroundGunBackend.heldMount` 两边写法相同，后合的一方去重即可。
- [x] TK-018：0 / 1 / 3 / 6 / 10 / 12 / 14 / 15 对照过。TK-022：炮的姿态只经座圈、耳轴伺服；开火只经耳轴（CBC）；租约不存档。


## 6 结果（执行者填）
### 6.1 B 段交付（`feat/crew-p3t-turret`，本地，CREW 会话分出的子任务；基线已合 `origin/integrate-20261014@4b4287b83`，含 P3S + 归零增量、A 段）
- `crew/backend/TurretGunBackend`（优先级 1，通用设置时自注册）：
  - 选哪座：车组选炮的座位（`CrewGun.gunnerSeat`）→ 本船激活、有炮的座圈里最近的那座（`TurretCrewRules.nearest`，距离相等按船坞顺序 y、z、x）；
  - owner 映射、战役单位不接管（`CrewCampaignUnits`，从 `GroundGunBackend` 原样抽出）；
  - 大炮：P3 自己的 `GroundGunnery` 驱动 A 段的 `groundPort`，装填走 `CrewAmmoPort`（先炮塔存储，再车上箱子）；炮闩车组装不了（`bore()` UNKNOWN）→ 理由码 10；
  - 机关炮：按 `bearing` 直接转塔，没有弹道修正、没有“对准”闸；每次按键续扳机，按住时客户端每刻重按；发数按 `shots()`；弹匣空 → 理由码 11；
  - T0 炮镜挂在耳轴上时，视点、光学读 `CrewScopeRead`（耳轴位置）；俯仰范围改用耳轴 `pitchRange()`；
  - `heldMount` = 车组火控所在炮塔的耳轴（SCOPE-M1 的 `crewHolds` 用它比对）；`zero / zeroHand` 同 `GroundGunBackend`。
- `crew/backend/TurretCrewHold`（纯）：每刻续租；改选时先放旧的、再握新的；每条释放路径只停一次；方块实体已移除就不碰；`forget` 与被高位写者接管时什么都不写。
- `crew/backend/TurretCrewRules`（纯）：owner 映射、最近炮塔、弹源顺序、计数合计、连发发数。
- `CrewAmmoPort` 改成“任意炮的端口 + `CrewBreech` + 可选的 `CrewOwnStores`”；P3 的 CBC 炮座路径不变（原构造器包一层）。
- `CrewGun`：选后端之前先定“选炮座位”（控制者的；没开视角时，上一位控制者还坐着就用他的；否则船坞顺序第一个有人的乘员座，`CrewGunRules.gunSeat`）；状态包里的弹数可由后端给（`rounds`，炮塔存储 + 车上）。
- `CrewGunBackend` 新增默认方法 `heldMount`（按 SCOPE-M1 的签名，放在 `aim` 后）、`rounds`；都不在接口末尾。
- 客户端：机关炮按住左键时每刻重按（炮种由 optics 里的炮实体 id 判断，**不加包、不改协议**）。
- `CannonScopeAim.contraptionOf` 认耳轴，新增 `isScopeMount`；`CannonScopeItem.useOn` 改用它（卡 3.3）。
- 语言：理由码 10、11（中英）。

### 6.2 离线（运行已验·离线）
- `tools/ai/test_crew_rules.py`：335 过 0 失败（P3S 308 + B 段 27：owner 四种、静止 / IDLE 各 60 刻续租、改选顺序与“任何一刻两座都持 CREW”、最近炮塔与平局、换座重选、后端顺序、生命周期 7 行、弹源顺序、计数、连发）。
- `--mutate`：163 / 163 全杀，其中 B 段 16 个（去掉续租、CREW 不映射为 free、HAND 不映射、改选不放旧的、先握新的、取最远、平局取后一个、不按 y 决胜、同一路径停两次、碰已移除方块实体、无炮也停耳轴、`forget` 不丢炮塔、`lost` 仍写、弹源先车后塔、选座忽略控制者、忘记上一位控制者）。`--old-shift` 照旧失败。
- 分层：`TurretCrewRules / TurretCrewHold` 只引 `CrewGunRules` 和 `TurretLease`；`TurretGunBackend` 不引 TAOV、`ScopeTaovBridge`、`GroundGunHold`、`GroundGunBackend`（测试里检查）。
- 编译：容器测试台用真 MC / Create / CBC 类路径编过整套炮塔 + 车组；整模组 gradle 待 Grok。

### 6.3 容器真客户端（运行已验·容器；`tools/ai/crew/realvs/p3t/`，日志 `tools/ai/crew/logs/p3t-*.txt`）
台上一条船：两座炮塔、两个车长座、一个炮手座。A 炮是钢制速射炮闩 + 药室 + 6 节炮管，B 炮是铸铁炮。真炮塔类 + 真车组类 + 真 `TurretGunBackend`。最终两轮 `p3t-turret-long1/2`，各 25 项全过。
- §4.6
  - 坐车长座 C1 轻按 Shift → 视角打开，`TurretGunBackend` 被选中，`heldMount` = A 的耳轴；A 的租约 CREW，B 的 FREE（离座位最近的那座）。
  - 200 格外的石墙：炮管读回偏航与视线差 0.03°（≤ 1）。
  - 开火：`shots()` +1。弹穿过靶墙面的位置离瞄准点 0.16 格、0.04 格（两轮，≤ 5）。实测出膛 7.917 格/刻（火控按 8.0 算）。
  - 弹源：第一次装填弹丸和药筒都从 A 的存储出（3/0/1 → 2/0/0），车上不动；第二次弹丸仍从存储出（2 → 1），药筒存储已空，从车上箱子出（4 → 3）。
  - `/radar_turret` 的 HAND（直接调该命令自己调的 `ring.command(HAND, …)`）：状态 HAND_OWNED，客户端视角关闭；HAND 最后一次写入后 35 刻仍归 HAND；40 刻后车组（炮手坐着、视角关着，IDLE 照样持有）重新拿到租约，再按 Shift 回到 GUN。
- §4.5 在游戏里：玩家从 C1 换到 C2 → A 的租约放掉、B 的成 CREW，整段没有一刻两座同时 CREW；车组正在用 B 时收起 B → 转到 A，同样没有重叠。
- §4.7（`-Dcrew.p3t=auto`，铸铁机关炮、32 发弹匣）：按住左键 40 刻 → `shots()` +3 = 弹匣 32 → 29；后端日志“3 round(s) left the barrel”；松开后 40 刻内不再出膛。
- §4.8
  - T0 炮镜物品用在激活炮塔的耳轴上（Create 装置交互的真入口 `TurretLiveInteraction.handlePlayerInteraction`，物品标签 `turret_live_use`）→ 挂上；
  - 车组光学读到它（su_tsh、归零 200、炮实体 id），客户端换成炮镜视角；
  - 炮静止时镜头与服务端目镜点差 0.0000 格（20 帧，≤ 0.05）；
  - 手动按住 S 到底：镜线停在 −10.00° = 耳轴 `pitchRange()` 下限；炮管 −4.73°，高出镜线的部分就是归零距离的抬高角（P3S M4′）；
  - 收起后炮镜仍在；再激活后仍挂着、仍读得到。
- §4.9
  - P3 回归（同一 jar，`-Dcrew.p3=gun`）：21 项全过；P3S 回归（`-Dcrew.p3s=gun`，含归零增量）：全过。
  - 旧代码（同一棵树去掉 B 段后端，`p3told.jar`）：车组接管炮塔这一项失败（状态 1 = 无炮，租约 FREE），符合预期。
- §4.11（AM3）：
  - 取 1 发 → 存储 N−1（AP 3 → 2）；
  - 收起前存储“1/0/0” → 收起后世界箱子“1/0/0”；再激活，存储“1/0/0”；
  - 激活状态下存档，游戏进程退出；新进程载入同一存档（`-Dcrew.p3t=reload`，两轮）→ 存储仍“1/0/0”；收起 → 箱子“1/0/0”。不多不少。
- §4.12：B 的铸铁炮 → 车组读到理由码 10，“未装填”，B 的存储一发没动。

### 6.4 与卡的出入（请审查者确认）
1. §4.6 命中取决于炮。
   - 台上最初用 A 段 A3 那门炮（2 节炮管），4 轮落点离瞄准点 4.0、6.5、11.6、16.8 格（`tools/ai/crew/logs/p3t-short-barrel.txt`）。
   - 实测出膛 7.84 格/刻；出膛仰角与炮管读回仰角相差 −1.9° 和 +4.5°；横向偏 4–10 格。这期间炮管读回角始终对准视线（0.03°）。
   - 判断：这是 CBC 短炮管的散布，不是车组算错。换成 6 节炮管后两轮都中：0.16 格、0.04 格。
   - 另：B 段的 `spec` 和 `GroundGunBackend.spec` 一样用 T-72 常数（初速 8、阻力 0.01），没有按炮型读初速（卡 §3.2 原意）。这和 P3 相同；炮型差太多时会偏，留作后续。
2. `TurretGunPort.nearest` 没有直接调用。后端用 `TurretGunPort.all()` + `gun() != null` + 纯函数 `TurretCrewRules.nearest`（可离线测）。容器里核对了它与 A 段 `nearest` 结果一致（set-up 第 2 项）。
3. `CrewBreech`：卡写的是让 `GroundTurretMount` 和 A 段端口去 `implements` 它。实际在两个后端里各包一层适配，两个类都没动。§4.10 要求“只加 implements”，现在连这一处都没改。
4. 选炮座位：卡写“没有控制者时用船上第一个乘员座”。实现细化为：视角关了，但上一位控制者还坐着，就用他的座位；否则取船坞顺序第一个有人的乘员座。这样关镜时不会换炮塔。格子坐标固定，不会来回跳，不需要滞后。
5. 缓存：每刻取一次（从激活座圈登记表筛，不扫方块），炮塔对象不同就换新火控；没有做“20 刻复核”，比卡更严。
6. 机关炮（A 段审查 ①）：没有弹道修正，也没有“对准”闸。**§4.7 的“屏上计数一致”做不到**：状态包里没有弹匣字段，B 段不加包、不改协议（SCOPE-M1 占了 id 5 和协议 4）。现在只有日志计数一致。申请改写 §4.7 末句为“日志计数一致”；屏上弹匣数另开卡。
7. 从炮塔存储取出、但炮闩不收的弹，放回车上箱子（`CrewAmmoStore.putBack`），没放回炮塔；放不下就掉在耳轴处。
8. 炮镜挂在耳轴上之后，空手潜行取下、扳手翻面仍只认 CBC 炮座（`isMount` 没改，卡 3.3 只要求“可挂”）。挂在耳轴上的炮镜，现在不能用手取下。
9. 容器里的 `/radar_turret`：直接调用命令执行时的那一句 `ring.command(HAND, …)`，跳过了命令前面“看向座圈”的射线。

## 7 风险与未知（含待用户定）
- **Q-T1（按 A3 机械判定，结果告知用户；审卡 M3 二选一取前者）**：大炮的装填。
  - A3 的 (a)–(d) 四项全过：并入车组装填。弹先从炮塔存储取，再从车上箱子取，推进 CBC 速射炮闩；
  - 任一项不过：B 段删去装填，按 §4 的规矩申请把 §4.6 第 4 小项（“弹从炮塔存储扣……”）改为“只打膛内已装的一发”，装填另开卡（TURRET 建议单独卡，涉及 CBC 构件里的活方块实体）。
- **Q-T2（用户 11-18 已定）**：一条船上有多座炮塔时，炮手操**离他座位最近的那座**。TURRET 原先的默认提议（船坞坐标最小的那座）不用，只在距离相等时用来决胜负。
- **Q-T3（整合会话派）**：炮塔方块不计船质量。
  - 炮塔激活后，这部分质量从 VS 船上消失（T72 例约 41%）：悬挂会变，TAOV 池船有 2 秒判死的风险；
  - 玩家自己的车上，后果是车变轻；接 AI 坦克之前必须修；
  - 要经 `VsPhysics` 给船补质量，TURRET 没在做，需整合会话另派。
- `bearing` 的偏航约定（相对搭建朝向）和 `GroundGunnery` 的船本地约定不同，换算放在 A 的 `groundPort` 里。B 只看 `GroundTurretPort`，避免两边各算一遍。
- 机关炮的 `GroundGunSpec`（射速、弹匣）P3 是否覆盖，执行时核对；不覆盖就只给“按住连发”，不给弹道修正，并写在 §6。
  - 结果（11-18，B 段）：不覆盖。A 段 `groundPort` 对机关炮返回 null（A 段审查 ① 认可）。机关炮由车组按 `bearing` 直接转塔、按住扳机：没有弹道修正，也没有“对准”闸。
- Q-T1 判定结果（11-18）：A3 (a)–(d) 四项全过（A 段第 33、35 轮），车组装填已并入。只对闭合速射炮闩成立，其他炮闩显示理由码 10（§4.12）。
- 炮塔暂不支持提前量：SCOPE-M1 的带速度 `aim(…, velMps, …)` 和 `maxRange`，`TurretGunBackend` 用接口默认实现（丢掉速度）。
- 命中精度取决于 `GroundGunSpec`（T-72 常数）和炮型是否相符；CBC 短炮管散布大（§6.4 第 1 条）。按炮型读初速另开卡。

## 8 审查结论
- 审查者：Opus 5.5 审卡会话（11-18，整合会话指派）。对象 `card/crew-p3t-turret@db3dc37d4`，卡基线 `1ca425ec7` 在整合线上（整合线现为 `34369cf67`），本分支只改卡。
- 读过的代码（基线）：`turret/TurretLease`（全文）、`TurretRingBlockEntity`（`command / halt / toggle` L236-330）、`TurretTrunnionBlockEntity`（`command / halt / fire / ceaseFire` L165-230）、`TurretCommands`；P3 已合的 `CrewGun / GroundGunBackend / GroundGunnery / GroundGunHold`；PL-023、TK-022 不变量。
- **结论：修后可开工。** 无阻断；2 高、4 中、3 低，全部只需改卡。修完我复看差异一次。
- **流程提醒（交整合会话）**：A 段执行者是 Fable 5.2，卡头写的审查者是 Opus 5.5。ROSTER 规定“审查者档位不低于执行者”，A 段的代码审查应改派 Fable，或由整合会话写明例外。B 段（Opus 执行）不受影响。

### 8.1 高
- **H1 租约会在车组持炮期间过期，IDLE 时也续不上（单写者交接，重点 1）。**
  - `TurretLease` 只在 `ring.command(who, …)` 里续期，40 刻不写就让出（`TurretLease.TIMEOUT`）。但 `GroundGunnery` 对端口的 `command` 有节流（P3 卡 §2：`send()` 节流调 `port.command`），炮已瞄准、目标不动时可能 40 刻以上不发命令；IDLE 状态（玩家坐炮手座、没开视角）车组根本不发命令。
  - 场景：车组炮手瞄着一个静止目标 2 秒，租约让出，AI（以后的 AI 炮塔）或别人此时一写就拿走炮，车组下一发 `fire(CREW)` 被拒；Q9 要求的“玩家坐上炮手座就接管”在 IDLE 时也只维持 40 刻。
  - 修法：
    - A 段加只读以外的续期口 `TurretGunPort.hold(ring, who, now)`（只 `claim`，不改目标）；
    - B 段在 P3 的 `take()` 里每刻调用它（GUN 和 IDLE 都调）；
    - `letGo()` = `ring.halt(CREW)` + `gun.halt(CREW)` + `gun.ceaseFire(CREW)`（holder 已不是 CREW 时，`halt` 本来就不写，见 `TurretRingBlockEntity` L262-270）。
    - 写明 `TurretGunBackend.take / letGo` **不碰** `GroundGunHold`：那是 P3 给 CBC 炮座 AI 用的，同船若还有 AI 的 CBC 炮，车组接管炮塔时不能让那门炮也静音。
    - owner 映射里 lease holder 为 `CREW` 时要明确映射到 `OWNER_FREE`（P3 的 `CrewGunRules` 没有“车组”这个 owner 值）。
    - §4.5 加纯测试：瞄准静止 60 刻后租约仍归 CREW；IDLE 状态 60 刻后仍归 CREW；去掉续期的变异要被杀。
- **H2 旧的不带 who 方法“按 HAND 走”会误伤炮塔自己的内部写入；耳轴的 who 版本没写收起时拒绝（重点 1、2）。**
  - 证据：炮塔收起时，座圈自己调 `t.command(0.0, NaN)` 把炮放平（`TurretRingBlockEntity` L297），这是旧的不带 who 方法。按 §3.1“旧方法保留，按 HAND 走”，收起这一下会以 HAND 身份拿走租约：车组会显示“有人在手动操炮”。以后若有别的内部调用（殉爆、残骸、修理）走旧方法，也一样。
  - 另外，座圈的 `command(who, …)` 在 `stowing` 时拒绝（L243），但 §3.1 没写耳轴的 who 版本也要拒；收起过程中车组若继续给耳轴下俯仰命令，就和“炮放平”抢写。
  - 修法：§3.1 写死三点：
    1. 只有 `/radar_turret`（`TurretCommands`）按 HAND 进租约；炮塔内部的写入（收起放平等）走不进租约的内部方法，或用单独的 SYSTEM 写者，不计为 HAND；
    2. 耳轴的 `command / fire(who)` 在所属座圈 `!active || stowing` 时一律拒绝；
    3. `TurretGunPort.nearest` 只返回 `active && !stowing` 的座圈。
  - A1 加一条纯测试：收起过程中 CREW 的耳轴命令被拒，且租约不变成 HAND。

### 8.2 中
- **M1 各生命周期事件下的释放没列全（重点 2）。** §3.2 只写了“回池、删船、座圈收起、停服时清缓存”。请在 §3.2 写成一张表，每行写明：事件 → 车组看到的状态 → 调不调 `release` / `letGo` → 碰不碰已失效的方块实体。至少包括：
  - 激活（`present` 由假变真）；
  - 开始收起（`stowing`：`present = false`，这一刻 `letGo`；收起中座圈的 `halt` 本来就不写）；
  - 收起完成；
  - 殉爆或残骸（座圈 / 耳轴方块实体被移除：只丢缓存，**不调用**已移除方块实体的任何方法，先查 `isRemoved()`）；
  - 炮被拆（`gun() == null`）；
  - 入库或删船（走 `shipGone → forget`，不写）；
  - 区块卸载；
  - 停服。
  - §4.5 的“释放路径每条恰好一次”要按这张表逐行列出来。
- **M2 `gunYawLocal / gunPitchLocal` 要读炮管实际朝向，不能读伺服的设定值（重点 3）。** §3.1 写的是“读耳轴与座圈”。`GroundGunnery` 判断“对准”靠的是读回角与想要角的差（P3 卡 §2：“从 CBC 构件读回的炮膛方向”）；若读的是伺服设定值或座圈的 `yaw()`，命令一下就“对准”了，开火闸形同虚设，炮还在转就开火。修法：`groundPort` 与 `GroundTurretMount.boreLocal` 同法，从耳轴 POCE 的 `toGlobalVector` 量出炮膛方向，再换到船本地。TURRET 已确认 POCE 的偏航含炮塔转角。§4 A1 加一条：炮塔在转动中时，`gunYawLocal` 和伺服设定值不同，`GroundGunnery.ready()` 为假。
- **M3 Q-T1 “A3 证明可用就并入”目前不可机械判定（重点 4）。** 修法：
  - A3 拆成可判的子项，全部过 = 并入：
    - (a) 弹丸 `insert` 后同一刻 `bore()` 由 EMPTY 变 SHOT，药筒同理 SHOT→READY。这条正好在容器里证掉 P3 留下的必查项 R1-M4（同刻判膛），台上有 CBC；
    - (b) CBC 冷却中 `insertItem(simulate)` 返回原栈；
    - (c) 车组装填一次后车上实物恰好 −1；
    - (d) `fire(CREW)` 为真时，同一刻 `shots()` +1。
  - 任一项不过 = 不并入：B 段删去装填，按 §4 规矩申请把 §4.6 第 4 小项（“弹从炮塔存储扣……”）改为“只打膛内已装的一发”。
  - 另外，§7 写“Q-T1（用户定）”和 §5 的“按 A3 结果定”互相矛盾：要么写“按 A3 机械判定，结果告知用户”，要么写“A3 过了仍由用户拍板”，二选一。
- **M4 多座炮塔时，控制者换座和 `present` 判定会改选另一座炮塔，交接没写。** §3.2 说“没有控制者时用船上第一个乘员座做 `present` 判定”；控制者一出现就可能换到另一座炮塔。改选那一刻，旧炮塔必须先 `letGo`（停转、放租约），新炮塔再 `take`，同一刻不能两座都持有 CREW 租约。§4.5 的“控制者换座后重选”要加断言：旧座圈的租约当刻放掉。

### 8.3 低
- **L1** A1 的 `bearing` 测试再加一组：车体前倾 10°、侧倾 10°，炮塔转 30°。座圈轴随车体倾斜，只测船偏航覆盖不到。
- **L2** T0 炮镜挂到耳轴上：要写明激活状态下点耳轴是走 `TurretLiveInteraction` 还是只能在收起时挂；收起、再激活之后挂件仍按同一个耳轴 BlockPos 认得到（耳轴是“留位方块”，位置不变）。§4.8 加一条“收起、再激活后炮镜仍在”。
- **L3** 机关炮的扳机也要受 P3 的 `mayWrite`（接管当刻不写）和租约约束；“按住连发”每刻续的 `fire(CREW)` 在租约丢失时要立即 `ceaseFire`，免得 CBC 按 `TRIGGER_TICKS` 继续打完一串（`TurretTrunnionBlockEntity.fire` L198-216）。

### 8.4 复看（11-18，Opus 5.5 审卡会话；差异 `0afcc1c94..5c0e2d8ff`，只改了卡，`15545bc7b` 的 ROSTER 例外保留）
- H1：已改。新增 `hold(ring, who, now)` 只续租；`take()` 在 GUN 和 IDLE 都每刻调；`letGo` 写明；不碰 `GroundGunHold`；CREW 映射到 `OWNER_FREE`；A1 / §4.5 加了续租测试和变异。
- H2：已改。三点写死：只有 `/radar_turret` 算 HAND、内部写入不进租约；耳轴的 who 版本在 `!active || stowing` 时拒绝；`nearest / all` 只返回激活且没在收起的座圈。A1 加了收起中的反例。
- M1：已改。8 行生命周期事件表；殉爆 / 残骸先查 `isRemoved()`、只丢缓存；§4.5 按表逐行列。
- M2：已改。`gunYawLocal / gunPitchLocal` 从 POCE 读炮膛实际朝向，并写明原因。
- M3：已改。A3 拆成 (a)–(d) 四项，全过才并入；不过就按规矩申请改 §4.6 第 4 小项；§7 统一为“按 A3 机械判定，结果告知用户”。
- M4：已改。改选时先 `letGo` 旧的、再 `take` 新的，§4.5 加了测试。
- L1–L3：已改。
- **低（建议，不阻塞）**：H2 第 2 点只拒绝 `command / fire`，这是对的。实施时注意 `halt(who)` 和 `ceaseFire(who)` 在收起中**不能**一起被拒：它们要照常放掉租约、松开扳机，收起中的 `halt` 本来就不写目标。§3.2 表中“开始收起 → 这一刻 `letGo`”依赖这一点。
- **结论：通过，可以开工**（A 段先行，或 A 推送后 B 合入 A 的分支）。ROSTER 例外已在卡头写明。

### 8.5 B 段代码审查（11-18，Opus 5.5 审卡会话；`feat/crew-p3t-turret@6cdbf8705`）
- 交付物：`merge-base` = 整合线 `bb0e5e23c`，即当前整合线头；`git merge-tree` 无冲突；没有改动 `turret/*`（核对 diff 属实）。
- 本审查环境复跑：`test_crew_rules.py` 335/335；`--old-shift` 334/1，按预期失败；`--mutate` 163/163；层契约通过。容器结果（4.5–4.12）采信日志，本环境没有复跑。
- **结论：通过，可以合线。** 无阻断、无高；2 条中、1 条低，可以合后另行处理（见下）。

**逐项核对**
- **单写者 / 租约（审卡 H1、H2、M4）**：
  - `take()` 每刻经 `TurretCrewHold.take` 续租，GUN 和 IDLE 都续；换炮塔时同一刻先放开旧的再持有新的（`free` 在先）。
  - 接管当刻不写（`mayWrite`，`aim` 和 `fire` 都受它管）。
  - 被手动接管时走 `lost()`，什么都不写；`letGo` 只停转一次。
  - 不碰 `GroundGunHold`。
  - 租约持有者是 CREW 时映射为 FREE（`TurretCrewRules.owner`）。
  - 战役单位走共用的 `CrewCampaignUnits`，永不接管。
- **生命周期（M1）**：
  - 殉爆或残骸：先查 `isRemoved()`，不调用已移除的方块实体；
  - 炮被拆：只让座圈停转；
  - 删船、卸区块、停服：`forget / clear`，不写；
  - 收起中：A 段的 `halt / ceaseFire` 照常放租约。
- **开火闸（M2）**：
  - 大炮走 P3 的 `GroundGunnery`，端口经 `TurretGroundPort` 从 POCE 读炮膛；
  - 机关炮按 A 段偏离 ① 写明：无弹道修正、无“对准”闸，`fire(CREW)` 受租约约束，按住期间每刻续扳机。
- **弹药（经济类，最高强度）**：
  - 弹源顺序：炮塔自带存储 → 车上箱子（`TurretCrewRules.source`）；
  - 装填整串仍是 P3 的 `CrewLoadStep`；没装进去的弹退回车上箱子（不是炮塔存储），只是换个地方，不刷不丢；
  - 炮塔上没有 AI 弹匣，`takeOwnShot` 只清标记；
  - 4.11 做了**真实存档重启两遍**，补上了 A 段 AM3 只做实体往返的缺口。
- **非速射炮闩**：显示原因 10（`R_BREECH`），不显示成“装填中”，不动存储（4.12）。
- **炮镜挂到耳轴**：`CannonScopeAim.isScopeMount` 只用于挂炮镜；进镜、取下、翻面仍用 `isMount`，P3S 的 S1 不受影响。
- **§6.4 偏离裁定**：
  1. §4.7 的申请（“屏上计数”改为“日志计数”）**同意**。状态包加弹匣字段需要升协议，留给后续卡。
  2. 选炮塔不加滞回：认可，座位和座圈格子都是固定的。
  3. 在后端里做适配：认可，`GroundTurretMount / TurretGroundPort` 零改动。
  4. 耳轴上的炮镜不能手动取下或翻面：认可为已知限制，但附带一个后果，见 M1。
  5. 两节炮管散布大：认可，原因是 CBC 短管本身的发射偏差，与本卡无关。

**中**
- **M1 耳轴上的炮镜在炮塔被打爆时会丢。**
  - 取下炮镜只能靠玩家敲掉耳轴（`CannonScopeInteract.onBreak` 会掉落挂件）。但殉爆、残骸、爆炸、删船都不触发 `BreakEvent`：挂件留在 `radaraddon_cannon_scopes` 里成了孤儿，炮镜物品就这么丢了。CBC 炮座上本来也有同样的问题，但炮塔被打爆要频繁得多。
  - 同一位置以后再放一个耳轴，会“继承”那具炮镜。
  - 修法（另开小卡，或并入 TURRET P5）：炮塔的毁坏路径（`TurretWrecks`、殉爆、`breakBlock`）在耳轴消失时调用 `CannonScopeAttachments.remove` 并掉落物品；同时补上耳轴的“空手潜行取下”。不挡本卡合线。
- **M2 `optics()` 每刻用 `level.getBlockEntity(at)` 取耳轴（`TurretGunBackend` L322 / L325），违反 TK-018 #12 的写法。** 这一格在激活炮塔上，实际已加载，所以不会真的加载区块。但要按项目约束改成 `ExistingBlockEntities.get`，或直接用 `pick` 得到的 `TurretGunPort.gun(ring)` 对象。改动一行，合后顺手改即可。

**低**
- **L1** 和 `feat/scope-m1` 的两处文字冲突（`CrewGunBackend.heldMount` 重复、`CrewGunSession` 末尾都加了字段）：按执行者说的“后合线的一方处理”。处理时要确认 `heldMount` 只保留一个定义，且炮塔返回耳轴位置的语义保留。

**运行待验**：完整 gradle 构建；专用服；真 VS 角速度；真 `MunitionProbe`；`/radar_turret` 走玩家视线射线的那条路径（测试台直接调了 `ring.command(HAND)`）。
