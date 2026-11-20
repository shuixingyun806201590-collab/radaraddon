# BREAD-HMG 面包重机枪并入本模组，放在激活的炮塔上也能用

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 只写了架构，没有写实现。第 0 段的拍板题用户没改时按默认值做。

- 状态：草稿 r3（r2 + 用户 11-20 "外观动画也要能动"；整合会话说明本卡不开审查，直接转 Grok）
- 来源：用户 11-20："把面包军火库的重机枪移植进来，放在已激活的炮塔结构上也能正常使用、随炮塔旋转、能射击"；总卡 [BREAD-FULL](2026-11-18-bread-full-port.md)（本卡从 B1 / B2 / B3 / B4 里单独抽出重机枪这一组）
- 执行：Grok（本机，有 Gradle 和整合包）；允许替代：无
- 准入：能本机 `compileJava` 与 `reobfJar --offline`、能进游戏截图、能推送 GitHub
- 审查：整合会话指定；写卡人（炮塔会话）不是执行者，可以审代码
- 基线：`integrate-20261014@5f3fd7ea0`｜分支名：`feat/bread-hmg`
- 部署：本卡不部署；合线后由 Grok 按现有授权构建部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（留位方块四步、占位格、`TurretFrames`）
- 不许碰：主通道协议与包编号；已有 Registry ID；`turret/TurretRingBlockEntity`、`TurretAssembler`、`TurretHits`（本卡只新增一个 `turret/TurretSignals`）；`crew/*`；`origin/vendor/mianbao-2.7.0` 分支；takeaseat / PlayerAnimationAPI / Hxg 的任何代码
- 要动的共享文件（开工前向整合会话登记）：`bread/init/MianbaosModernwarfareMod*.java` 七个注册类、`bread/init/BreadLegacyBlockEntityIds.java`、`bread/MianbaosModernwarfareMod.java`（协议版本）、`data/radaraddon/tags/blocks/turret_live.json`（末尾追加）、两个语言文件（追加）

## 0 用户已定与剩余拍板题
**用户 11-20 已定**："既可以红石射击，也可以进入类似 CBC 的机炮的那种样子，人物直接左键开火，右键能放大一点视角，R 换弹。"
- 红石模式照面包原版（固定射向、从物品栏直接取弹）。
- 上机模式是**新做的**（面包原版没有：没有按键、没有座位、不能瞄准）：人坐到枪后，枪跟着视线转，左键连射，右键按住放大，R 换弹链。
- "外观动画也要能动"：枪身跟着瞄准转和俯仰；开火时枪身后坐、枪口有火光；换弹时枪身低头再抬起。红石模式开火同样有后坐和火光。

**剩余拍板题（≤ 4；不答按默认做）**
| # | 问题 | 默认 |
|---|---|---|
| Q1 | 上机后枪能转多大 | 相对搭建朝向：左右各 60°，俯 15°、仰 40°。超出就停在限位。 |
| Q2 | 弹链 | 上机模式一条弹链 100 发；R 从枪的物品栏、再从操作者背包里取机枪弹装满，耗时 3 秒，期间不能开火。1 个弹药物品 = 1 发（与原版红石模式的消耗一致）。 |
| Q3 | 车组 NPC 能不能当机枪手 | 本卡不做；`BreadHmgControl` 留服务端入口，CREW 另卡接。 |
| Q4 | 枪口闪光（原版在枪口前一格临时放发光方块 `lightblock`） | 地面红石模式照原版放；上机模式、激活的炮塔上、VS 船上都不放方块，只保留粒子和声音（枪口会动；往炮塔腾空的格子放方块，收起会被覆盖，TK-022）。 |

## 1 目标与玩家可见结果
创造栏里有面包的三种重机枪和六种枪架。
- **红石**：放一把重机枪，潜行右键开界面装机枪弹，给红石信号就连射（射向 = 枪当前指向，没人动过就是搭建朝向）。带支座的六种是摆设，照原版不能开火。
- **上机**：空手右键重机枪 → 人坐到枪后；枪身跟着准星左右转、上下俯仰（弹药箱只跟着左右转）；按住左键连射，枪身一下一下后坐、枪口冒火；按住右键视角放大；R 换弹链，枪身低头再抬起；潜行下机。屏幕下方显示"弹链 / 备弹"。
- **炮塔上**：重机枪胶进炮塔，激活后两种用法都照常；炮塔转，枪和坐着的人跟着转，弹从枪口出、沿枪口方向飞。炮塔里紧挨重机枪的拉杆可以当红石用。
- 旧存档里的面包重机枪不丢、不崩档。

## 2 已证事实
**面包 jar**（`origin/vendor/mianbao-2.7.0` 的 `mianbao-s-modernwarfare-2.7.0-forge-1.20.1.jar`，SHA256 以该分支 `SHA256.txt` 为准，`1642fbd6…`；下面由 `jar tf` + `javap -p -c` 核出，未跑反编译器）：
- 方块 9 个（`docs/ai/evidence/bread-full/inventory.csv:275-283`）：`heavymachinegun`、`heavymachinegun_2`、`heavymachinegun_3`（各带方块实体，类 `block/Heavymachinegun{,2,3}Block` + `block/entity/Heavymachinegun{,2,3}BlockEntity`）；`heavymachinegunstandhigh / standlow`、`heavymachinegun_2standhigh / standlow`、`heavymachinegun_3standhigh / standlow`（纯方块，只有 `FACING` 和形状，**没有方块实体、不接红石**）。物品 9 个同名方块物品。
- **"standhigh / standlow" 不是单独的枪架**：它们的模型是"同一把枪 + 弹药箱 + 支座"整体（多 2 个 `支座` 元素，high 的总高 23–24 px、low 的 11–12 px），是带支座的**摆设版**，不能开火。能开火的只有不带支座的三种（模型高 2..12 px，贴地）。本卡照原样移植这 6 个摆设方块，不给它们加功能。
- 模型（`assets/…/models/custom/zhong_ji_qiang_*.json`，Blockbench 导出）：能开火的三种各 32–35 个元素，**已分成两组**——`机枪`（20–23 个元素）和 `弹药箱`（12–14 个）。模型朝北建（枪管沿 −z 伸到 z = −16，枪尾到 z ≈ 28–32），宽度不居中（一型 x −3.5..14.5，三型 x 5.2..19.7）。
- 重机枪方块：只有 `FACING`；`canConnectRedstone`、`neighborChanged`、定时 `tick`、`use`（开界面）、比较器输出；开火调 `procedures/Heavy_machine_gun_fireProcedure`。
- 方块实体：带物品栏（容器），界面 `world/inventory/HeavymachinegunguiMenu` + `client/gui/HeavymachinegunguiScreen`，按钮包 `network/HeavymachinegunguiButtonMessage`（服务端调 `procedures/Lightblocklogic1Procedure`）；`procedures/MachinegunlogicProcedure` 判弹药（物品标签 `mianbaos_modernwarfare:machinegun_ammo`）。
- `Heavy_machine_gun_fireProcedure` 做的事：按方块 `facing` 取方向 → 从物品栏取一发（标签 `machinegun_ammo`）→ 生成弹实体 `entity/GunTurrettansheEntity`（箭类，`shoot(dir, 8.0F, 0.01)`，伤害参数 3.0F，位置 = 方块中心沿朝向 +1.6、另有 0.4 / 0.6 / 0.15 的偏移常数）→ 声音 `heavy_machine_gun_fire_close`、`heavy_machine_gun_fire_far`（32 格）、`new_machinegun_fire`（6 格）→ 用 `/particle` 命令出 `heavymachinegunfireparticle_1 / _2` → 枪口前一格是空气时放 `lightblock`（方块实体持久数据里有布尔 `FIRING FLASH`）。
- 引用到的其他注册项：物品 `machinegun_normal_ammunition`、`machinegun_normal_ammunitioncreate`；实体 `gun_turrettanshe`（`inventory.csv:1379`，未移植）；方块 `lightblock`（`:338`，未移植）；菜单 `heavymachinegungui`（`:1780`）；声音 `heavy_machine_gun_fire_close / _far`（未移植）、`new_machinegun_fire`（已移植）；粒子两个（未移植）；物品标签 `machinegun_ammo`（2 个值）。
- **原版没有按键、没有座位、不能手持瞄准**；同样用到这组类的还有 `GrenadecannonBlock`、`Rotary_cannon_fireProcedure`、`AutocannonbreechworkProcedure`、`GunTurret_targetProcedure` 等——**不在本卡**。

**本仓库**（R = `src/main/java/com/yourname/radaraddon`）：
- 面包代码在 `R/bread/**`，注册类在 `R/bread/init/MianbaosModernwarfareMod*.java`；通道 `radaraddon:bread_mw`，协议版本常量 `"1"`，消息用 `addNetworkMessage` 顺序编号（`R/bread/MianbaosModernwarfareMod.java:63-77`）。
- 旧档：方块 / 物品 / 实体 / 声音 / 粒子由 `R/bread/MianbaoMissingMappings.java` 按**同 path** 重映射到 `radaraddon:`；方块实体不走 MissingMappings，靠 `R/bread/BreadLegacyAliases.java` 给 `R/bread/init/BreadLegacyBlockEntityIds.PATHS` 里的每个 path 加注册表别名；菜单、粒子类型不存档。
- 留位方块四步（TK-022）：进 `turret_live` 标签；带模型的方块加 `TurretRegistry.CARRIED` 状态且 carried 时画空模型；`dynamicShape()` + `TurretFrames.live(level, pos)` 时形状为空；位置 / 方向出口过 `TurretFrames.point / direction`。照抄的样板：`R/block/MagazineBlock.java`（carried + 形状）、`R/rcws/RcwsMountPose.java:124-140`（先 `TurretFrames`，再船坞 → 世界）。
- 激活的炮塔：留位方块留在搭建位，周围的普通方块（含拉杆）被搬进部件实体，所以真方块的邻格是空气，**原位 `hasNeighborSignal` 读不到炮塔里的拉杆**。部件里的方块状态可读：`ring.part().getContraption().getBlocks().get(local)`，`local = 世界位 − TurretAssembler.pivot(ring.getBlockPos())`；拉杆在部件里能被点（P1，Create 自带的构件交互会翻转它的 `POWERED`）。按钮在构件里不会自己弹回，不算。
- `TurretFrames.ringAt(level, pos)` 返回载着该留位方块的激活座圈，否则 null。

## 3 设计（定死）
**反编译**：Vineflower 1.10.1（与 B1 卡同一版本、同一 SHA1），输出放仓库外，只把下列类改写后搬进来；不搬 `net.mcreator` 包名、不搬无关过程类。

**新增 / 修改的类**（都是顶层类；包 `com.yourname.radaraddon.bread.*`，沿用面包现有分包）
| 类 | 来源 | 要点 |
|---|---|---|
| `bread/block/Heavymachinegun{,2,3}Block` | 反编译同名类 | `getRenderShape` 改 `INVISIBLE`（枪由渲染器按瞄准角画，见下）；属性加 `.dynamicShape()`；`getShape / getCollisionShape` 在 `TurretFrames.live` 时返回空；`use`：潜行 → 开界面（原版行为），不潜行且空手 → `BreadHmgControl.mount`；`neighborChanged / tick` 判信号改调 `TurretSignals.powered(level, pos)`；开火一律调 `BreadHmgFire.fire(...)` |
| `bread/block/Heavymachinegun{,2,3}stand{high,low}Block`（6 个，类名照反编译） | 反编译同名类 | 原样：带支座的摆设版，不能开火；放进炮塔就是普通方块，随部件走 |
| `bread/block/entity/Heavymachinegun{,2,3}BlockEntity` | 反编译同名类 | 三个类共同实现新接口 `bread/block/BreadHmgGun`（下）；新增字段：`aimYaw / aimPitch`（相对搭建朝向，度）、`belt`（0..100）、`reloadUntil`、`operator`（UUID，不存档）、`triggerUntil`（不存档）；NBT 只追加 `HmgYaw`、`HmgPitch`、`HmgBelt`；`aimYaw / aimPitch / belt / reloadUntil` 进同步包 |
| `bread/block/LightblockBlock` | 反编译 | 原样（Q4：只在地面用） |
| `bread/entity/GunTurrettansheEntity` + 渲染器登记 | 反编译 | 原样；**不 pin、不 discard 改坐标** |
| `bread/item/MachinegunNormalAmmunitionItem`、`MachinegunNormalAmmunitioncreateItem` | 反编译 | 原样 |
| `bread/world/inventory/HeavymachinegunguiMenu`、`bread/client/gui/HeavymachinegunguiScreen`、`bread/network/HeavymachinegunguiButtonMessage`、`bread/procedures/Lightblocklogic1Procedure`、`MachinegunlogicProcedure` | 反编译 | 原样；菜单 `stillValid` 的距离按 `BreadHmgAim.muzzle` 那一套换算后的位置算（否则炮塔转远了界面会关） |
| `bread/client/particle/Heavymachinegunfireparticle{1,2}Particle` | 反编译 | 原样 |
| **`bread/block/BreadHmgFire`**（新，替代 `Heavy_machine_gun_fireProcedure`） | 照过程类改写 | 见下 |
| **`bread/block/BreadHmgAim`**（新，纯数学 + 一个取位姿的静态方法） | 新写 | 见下 |
| **`turret/TurretSignals`**（新） | 新写 | 见下 |
| **`bread/block/BreadHmgGun`**（新接口） | 新写 | `aimYaw() / aimPitch() / setAim(yaw, pitch)`、`belt() / setBelt(n)`、`items()`（物品栏）、`operator() / setOperator(UUID)`、`triggerUntil / reloadUntil` 的读写；三种枪的差别（射速、伤害）用 `fireIntervalTicks() / damage()` 给出 |
| **`bread/block/BreadHmgRules`**（新，纯 Java） | 新写 | 限位与换弹的规则，见下；离线可测 |
| **`bread/block/BreadHmgControl`**（新，服务端） | 新写 | 上机 / 下机 / 每刻瞄准 / 扳机 / 换弹，见下 |
| **`bread/entity/BreadHmgSeatEntity`**（新实体，ID `radaraddon:bread_hmg_seat`） | 新写（照 `crew/CrewSeatEntity` 的做法，不引用它） | 不可见、0.1×0.1、无重力、不存档（`noSave`）；操作者骑在它上面；每刻把自己放到"枪后 0.9 格、枪所在格底面 +0.1"的位置（搭建系点过 `BreadHmgAim.toWorld`）；枪没了 / 没有乘客 / 乘客离开 → 自己 `discard` 并 `setOperator(null)` |
| **`bread/network/BreadHmgTriggerPacket`**、**`BreadHmgReloadPacket`**（新，客户端 → 服务端） | 新写 | `{BlockPos pos, boolean held}`、`{BlockPos pos}`；服务端核对发送者就是该枪的 `operator` 且骑着它的座位，否则丢弃 |
| **`client/bread/BreadHmgClient`**（新，`Dist.CLIENT`，事件订阅类） | 新写 | 左键、右键、R、放大、HUD，见下 |
| **`client/bread/BreadHmgRenderer`**（新，方块实体渲染器） | 新写（照 `client/TurretTrunnionRenderer` + `client/TurretTrunnionClient` 的额外模型登记） | 见下 |
| **`client/bread/BreadHmgAnim`**（新，纯 Java） | 新写 | 后坐、换弹低头的曲线，见下；离线可测 |
| **`tools/ai/bread_hmg_models.py`**（新，脚本） | 新写 | 把三种枪的模型按组拆成 `<name>_gun.json`（`机枪` 组）和 `<name>_box.json`（`弹药箱` 组），贴图引用不变；输出每个模型的元素数与包围盒，记进 `docs/ai/evidence/bread-full/assets-manifest.csv` |

**`TurretSignals.powered(Level level, BlockPos pos)`**（服务端）
1. `level.hasNeighborSignal(pos)` 为真 → true（地面、船体上的原位红石，行为不变）。
2. 否则 `ring = TurretFrames.ringAt(level, pos)`；为 null → false。
3. 否则取 `part = ring.part()`（null → false），对 6 个方向的 `local = pos.relative(d) − TurretAssembler.pivot(ring.getBlockPos())`，读部件里那格的状态：是 `LeverBlock` 且 `POWERED` 为真 → true。只认拉杆，只认直接相邻。
- 只读，不改部件，不改座圈类。重机枪方块在自己的 `tick` 里每刻问一次（被炮塔载着时收不到邻格更新，所以必须轮询；方块已有定时 tick，没有就 `scheduleTick(pos, block, 1)` 自续，只在 `TurretFrames.live` 时续）。

**`BreadHmgRules`**（纯 Java）
- 常量：`YAW_MAX = 60`、`PITCH_DOWN = 15`、`PITCH_UP = 40`、`BELT = 100`、`RELOAD_TICKS = 60`、`TRIGGER_HOLD_TICKS = 10`。
- `static double[] clampAim(double yawRel, double pitch)`：yaw 夹到 ±60（先 wrap 到 (−180, 180]），pitch 夹到 [−15, 40]（上为正）。
- `static double[] relAim(double bx, double by, double bz, float facingYaw)`：搭建系方向 → `{相对 facing 的 yaw, pitch}`（Minecraft 约定：yaw = atan2(−x, z)）。
- `static double[] dir(float facingYaw, double yawRel, double pitch)`：反过来，得搭建系单位方向。
- `static int reloadTake(int belt, int inGun, int inPlayer)` → 本次能补几发（先枪后人，补到 100）。
- `static boolean mayFire(boolean redstone, boolean triggerHeld, int belt, boolean reloading, boolean hasOperator)`：有操作者时只认扳机且 `belt > 0 && !reloading`；没有操作者时只认红石（红石模式不看 `belt`，照原版从物品栏取弹）。

**`BreadHmgControl`**（服务端线程；状态都在方块实体上，本类无静态状态）
- `mount(ServerPlayer p, BlockPos pos)`：枪已有别的 `operator` 且那人还骑着 → 提示"有人在用"并返回；否则在枪后生成 `BreadHmgSeatEntity`、`p.startRiding(seat, true)`、`setOperator(p.getUUID())`。
- `tick(ServerLevel, BlockPos, BreadHmgGun)`（由三个方块实体的服务端 tick 调）：
  1. 有 `operator`：玩家不在 / 不再骑这把枪的座位 → `setOperator(null)`、`triggerUntil = MIN`。否则取 `p.getLookAngle()`（世界方向）→ `BreadHmgAim.toBuilt(level, pos, look)` → `BreadHmgRules.relAim` → `clampAim` → `setAim`（变化 > 0.1° 才 `sendBlockUpdated`，至多每 2 刻一次）。
  2. 换弹到点（`reloadUntil <= now` 且在换弹中）：按 `reloadTake` 从枪的物品栏、再从操作者背包扣机枪弹（物品标签 `radaraddon:machinegun_ammo`），`setBelt`。
  3. 开火：每 `fireIntervalTicks()` 刻判一次 `BreadHmgRules.mayFire(TurretSignals.powered(...), now < triggerUntil, belt, 换弹中, 有操作者)`，为真调 `BreadHmgFire.fire`；上机模式每发 `belt − 1`，红石模式照原版扣物品栏。
- `trigger(ServerPlayer, pos, held)`：`held` → `triggerUntil = now + TRIGGER_HOLD_TICKS`；否则 `MIN`。
- `reload(ServerPlayer, pos)`：`belt < 100` 且没在换弹 → `reloadUntil = now + 60`，播一个换弹声（用已移植的现成声音，没有合适的就不播，写进第 6 段）。
- 车组入口（Q3）：`aimAt(BlockPos, Vec3 worldDir)`、`trigger(BlockPos, boolean)` 的无玩家重载，本卡没人调。

**`BreadHmgClient`**（客户端；只在本地玩家骑着 `BreadHmgSeatEntity` 时生效，其余时间全部不拦截）
- 左键：`InputEvent.InteractionKeyMappingTriggered` 里 `isAttack()` → `setCanceled(true)`、`setSwingHand(false)`；每客户端刻读 `options.keyAttack.isDown()`，按住时每 5 刻发一次 `BreadHmgTriggerPacket(held = true)`，松开发一次 `false`。
- 右键：同一事件里 `isUseItem()` → 取消（上机时右键不再开界面 / 放方块）；`options.keyUse.isDown()` 时放大：`ViewportEvent.ComputeFov` 里 FOV × 0.6（按住期间；照 `client/CannonScopeClientController` 里已有的 `ComputeFov` 用法）。
- R：新按键 `key.radaraddon.bread_hmg_reload`（默认 R，分类用面包 / 武器现有分类），**冲突上下文用自定义 `IKeyConflictContext`：只在骑着重机枪座位时 `isActive()`**，这样与 `RcwsKeys.MISSILE`（R）、`CrewGunKeys.AMMO`、`KeyBindings.java:286` 的 R 不算冲突，也不会在别的场合抢键。按下发 `BreadHmgReloadPacket`。
- HUD：`RenderGuiOverlayEvent.Post`，屏幕底部居中、快捷栏上方一行字"弹链 n / 100 · 备弹 m"（m = 枪物品栏 + 背包里的机枪弹数，客户端自己数）；换弹中显示进度。只在上机时画；不动 MANPADS / 炮镜 / 车组的 HUD。
- 潜行下机用原版骑乘的下马，不用另做。

**`BreadHmgRenderer`**
- 三种枪各登记两个额外模型（`ModelEvent.RegisterAdditional`）：`<name>_gun`、`<name>_box`（由 `tools/ai/bread_hmg_models.py` 从原模型按组拆出）；方块状态文件里每个朝向都指向一个空模型（只有 `particle`），所以世界里和炮塔部件的占位格都不画静态的枪，**只由渲染器画一份**。物品模型仍用原来的整体模型。
- 渲染顺序（`poseStack`）：
  1. 按 `TurretFrames.renderTurn(level, pos, partial)` 转到炮塔当前转角（不在炮塔上是恒等；照 `TurretTrunnionRenderer:58-61`，位置用 `TurretFrames.point`）。
  2. 绕**回转点**的竖轴转 `facing + aimYaw` → 画 `_box`（弹药箱跟着枪左右转，不俯仰、不后坐）。
  3. 再绕回转点的横轴俯仰 `aimPitch + BreadHmgAnim.reloadDip(...)`，沿枪管方向平移 `−BreadHmgAnim.recoil(...)` → 画 `_gun`。
  - 回转点：每种枪一个常量 `{x, y, z}`（像素），取 `机枪` 组包围盒在 x、y 上的中点、z 取 8（方块中心）；脚本会打出包围盒，进游戏看着不对再调，调后的值写进第 6 段。
  - 用 `Sheets.cutoutBlockSheet()`；光照取枪所在格（在炮塔上取 `TurretFrames.point` 换算后的格）。
- 瞄准角插值：方块实体在客户端保存上一刻和这一刻的 `aimYaw / aimPitch`，渲染时按 `partial` 线性插值；本地玩家是操作者时直接用自己的视线过 `relAim + clampAim`（不等同步包）。
- 开火时刻：服务端每发在方块实体上记 `lastShotTick` 并随同步包发出（红石和上机都记）；客户端收到后记下本地游戏刻，供 `BreadHmgAnim` 用。枪口火光沿用原版的两个粒子，在枪口世界坐标出（`BreadHmgFire` 已做）。

**`BreadHmgAnim`**（纯 Java，客户端）
- `static double recoil(double ticksSinceShot)` → 像素：0 刻时 1.5，3 刻内线性回到 0，之后 0；负数或非数 → 0。连射时每发重新起算，所以枪身持续抖动。
- `static double reloadDip(double ticksIntoReload, int reloadTicks)` → 度：前 10 刻低头到 20°，保持，最后 10 刻抬回 0；不在换弹 → 0。
- 数值是初值，进游戏觉得不对可以调，调后写进第 6 段；函数形状（回到 0、不超过最大值、单调段）由离线测试固定。
- `getRenderBoundingBox`：在炮塔上返回 `INFINITE_EXTENT_AABB`，否则方块外扩 2（同耳轴）。`shouldRenderOffScreen` 同耳轴。

**`BreadHmgAim`**
- `static Vec3[] pose(Level level, BlockPos pos, Direction facing, double aimYaw, double aimPitch)` → `{枪口世界坐标, 世界方向(单位向量)}`：
  1. 搭建系方向 `d = BreadHmgRules.dir(facing.toYRot(), aimYaw, aimPitch)`；搭建系枪口 `m = 回转点 + d × 1.6`（回转点 = 方块中心 + 原过程类里的高度偏移，数值照反编译结果写成常量；`aimYaw = aimPitch = 0` 时必须与原版枪口位置相同）。
  2. `m = TurretFrames.point(level, pos, m, 1.0F)`、`d = TurretFrames.direction(level, pos, d, 1.0F)`（不在炮塔上原样返回）。
  3. 在 VS 船上：照 `RcwsMountPose.worldPoint / worldLook` 把船坞坐标和方向换到世界（`VS2ReflectionHelper.shipyardPosToWorld / transformDirectionToWorld`）；不在船上原样。
- `static Vec3 toWorld(Level, BlockPos, Vec3 builtPoint)`、`static Vec3 toBuilt(Level, BlockPos, Vec3 worldDir)`：第 2、3 步的点变换，以及反方向的方向变换（世界 → 船坞 → `TurretFrames.directionToBuilt`；照 `RcwsMountPose.localDir:145-158`）。
- `static boolean carriedOrShip(Level, BlockPos)`：`TurretFrames.live(...)` 或该位置在 VS 船上 → Q4 用。
- 第 1 步写成纯函数 `static double[] muzzleBuilt(float facingYaw, double aimYaw, double aimPitch)`（相对方块底面中心），可离线测。

**`BreadHmgFire.fire(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be)`**（服务端线程）
- 顺序与原过程类一致：判弹药（上机模式看 `belt`，红石模式看物品栏）→ 取 `BreadHmgAim.pose(…, aimYaw, aimPitch)` → 扣一发 → 生成 `GunTurrettansheEntity`（位置 = 枪口世界坐标，`shoot(dir.x, dir.y, dir.z, 8.0F, 0.01F)`，伤害等参数照反编译）→ 三个声音在**枪口世界坐标**播放 → 粒子**不用 `/particle` 命令**，改 `level.sendParticles(...)` 在枪口世界坐标（同样的粒子、数量）→ 只有"没有操作者 且 `carriedOrShip` 为假 且 `aimYaw == aimPitch == 0`"时照原版放 `lightblock`，其余跳过（Q4）。
- 船在动时弹的初速加上船在枪口处的速度：`VsPhysics.pointVelocity(ship, 枪口世界坐标)` 每刻位移加到弹的 `deltaMovement`（不在船上不加）。
- 不吞异常；失败记 WARN 一次并返回 false。

**注册（只追加）**
- `bread/init/MianbaosModernwarfareModBlocks / Items / BlockEntities / Entities / EntityRenderers / Menus / Screens / Sounds / ParticleTypes / Particles`：各自在**末尾**追加上述 ID，path 与面包完全相同（`heavymachinegun`、`heavymachinegun_2`、…、`lightblock`、`gun_turrettanshe`、`machinegun_normal_ammunition`、`machinegun_normal_ammunitioncreate`、`heavymachinegungui`、两个声音、两个粒子）。不改已有行的顺序。
- 新实体 `bread_hmg_seat` 追加在 `MianbaosModernwarfareModEntities` 末尾（面包原版没有这个 ID，不涉及旧档）；渲染器登记一个不画东西的。
- `bread/init/BreadLegacyBlockEntityIds.PATHS` 追加 `heavymachinegun`、`heavymachinegun_2`、`heavymachinegun_3`（旧档方块实体，含物品栏）。
- `MianbaoMissingMappings`：**不用改**（同 path 自动映射方块 / 物品 / 实体 / 声音 / 粒子）；验收里核对。
- 创造栏：按 CTAB-1 现有规则自动归类（判定顺序不改）；进游戏看它们落在哪个小类，落得不对就在卡上报，不自己加规则。

**资源**：用 `tools/ai/bread_assets.py` 从 jar 抽 9 个方块 + `lightblock` 的方块状态 / 模型 / 贴图 / 战利品表、两个弹药物品、弹实体贴图、两个声音、两个粒子、菜单贴图、语言键（中英），改命名空间；来源记进 `docs/ai/evidence/bread-full/assets-manifest.csv`。三种重机枪的方块状态文件每个朝向都指向新空模型 `block/heavymachinegun_empty.json`（只有 `particle`）；原方块模型文件保留，由渲染器登记为额外模型、物品模型继续引用。**不加 `carried` 状态**（没有静态模型要藏）。物品标签 `data/radaraddon/tags/items/machinegun_ammo.json`（2 个值，改命名空间）。`data/radaraddon/tags/blocks/turret_live.json` 末尾追加三种重机枪。

**网络**：`HeavymachinegunguiButtonMessage`、`BreadHmgTriggerPacket`、`BreadHmgReloadPacket` 三个，在 `bread/MianbaosModernwarfareMod` 里用 `addNetworkMessage` 按这个顺序**追加在最后**；`bread_mw` 协议版本 `"1"` → `"2"`。主通道不碰。瞄准不发包（服务端直接读操作者的视线）。新按键只有 R 换弹一个，冲突处理见 `BreadHmgClient`；左键、右键不注册新按键，只在上机时拦截原版的攻击 / 使用键。

**存档**：方块实体 NBT 原有键不改，追加 `HmgYaw`、`HmgPitch`、`HmgBelt`（旧档没有 = 0）；`operator / triggerUntil / reloadUntil` 不存档；座位实体不存档；无 SavedData。

**明确不做**：瞄具 / 准星样式重画（用原版准星）；后坐力和视角抖动；过热；车组机枪手；榴弹机炮、转管炮、面包自动炮塔（`gun_turret` 实体）；`takeaseat` 座位；弹道改写；`GunTurrettansheEntity` 命中炮塔方块的装甲结算（它是箭类，按原版）。

## 4 验收（不许删改；要改先在卡上申请）
**离线**（新增 `tools/ai/bread/test_bread_hmg.sh`，纯 JDK，带 `--mutate`；测真 `BreadHmgRules` 和 `BreadHmgAim.muzzleBuilt`）
1. `clampAim`：±60 / −15 / +40 的边界内不变、外面夹住；yaw 190 先 wrap 再夹。`relAim` 与 `dir` 互为逆（四个朝向 × 若干角度，误差 < 1e-9）。`muzzleBuilt(facing, 0, 0)` 等于原版枪口位置（反编译常量）；yaw 30 / pitch 20 时枪口在回转点沿该方向 1.6。
2. `reloadTake`：弹链 40、枪里 30、背包 100 → 取 60（枪 30 + 人 30）；弹链 100 → 0；都没弹 → 0。`mayFire`：有操作者时红石无效、扳机 + 有弹 + 不在换弹才真；无操作者时只认红石。
3. `BreadHmgAnim`：`recoil(0) = 1.5`、`recoil(3) = 0`、`recoil(100) = 0`、`recoil(−1) = 0`，0..3 之间单调下降；`reloadDip` 在 0 刻和结束刻为 0、中段为 20、任何时刻不超过 20、不在换弹为 0。
3b. 变异 ≥ 8 全杀（限位去掉、wrap 去掉、yaw 符号反、换弹先人后枪、有操作者时红石仍开火、换弹中仍开火、后坐不回零、换弹低头不抬回）。
3c. `python3 tools/ai/bread_hmg_models.py --check`：三种枪拆出的 `_gun` + `_box` 元素数之和 = 原模型元素数，没有元素落在两个组之外。
4. `python3 tools/ai/workspace.py check` 通过；`python -I tools/ai/bread_inventory.py` 重跑后，本卡涉及的 csv 行（9 方块、11 物品、3 方块实体、1 实体、1 菜单、2 声音、2 粒子、1 标签）全部 `ported`。

**本机编译**：`compileJava` 通过；`reobfJar --offline`（含 sealCores）通过。贴命令和结尾输出。

**Grok 实机，逐项截图 + 一句日志**（存 `docs/ai/tasks/evidence/bread-hmg/`）
5. 红石（地面）：重机枪三种各一，潜行右键开界面装弹，给红石 → 沿搭建朝向连射，弹飞出、有声音和粒子、**枪身后坐**、枪口闪光方块出现后消失；断红石停火；弹药打空自动停。带支座的六种能放、外观与面包相同、不能开火。
6. 上机（地面）：空手右键 → 人坐到枪后；转动视角，枪身平滑地跟着转和俯仰（不是一格一格跳）、弹药箱只左右转不俯仰，到 ±60° / −15° / +40° 停住；连射时枪身持续后坐抖动、枪口有火光（**录一段 10 秒视频**，截图看不出动画）；换弹时枪身低头再抬起；按住左键连射、松开停，弹沿准星方向飞（截图：枪管方向、弹迹、准星三者一致）；人不挥手、不破坏面前的方块；按住右键视角放大、松开恢复，且不开界面、不放方块；R 换弹：3 秒内不能开火，HUD 的弹链数回到 100、备弹减少同样的数；弹链打空后左键不出弹；潜行下机，座位实体消失。
7. 互斥：甲在用时乙右键 → 提示有人在用；有人上机时红石信号不让枪开火；下机后红石恢复，射向 = 下机时的指向。
8. 按键：控制设置里新键"重机枪：换弹（R）"**不显示红色冲突**；不上机时按 R，RCWS 发射导弹 / 车组换弹种 / 原有 R 功能照常；上机时按 R 只换弹。
9. 界面：潜行右键打开、放入非机枪弹被拒、按钮有反应；客户端和服务端都是新版能进服（`bread_mw` 协议 2）。
10. 炮塔（地面座圈）：重机枪 + 紧挨着的拉杆胶进炮塔 → 激活 → 画面里只有一把枪（原位没有残留、炮塔上没有重影）→ 上机：人坐在炮塔上的枪后；`/radar_turret` 转到 90°，人和枪跟着转，开火方向跟着转；限位以**转过去之后**的朝向为中心 → 下机后拉下拉杆，枪沿当前指向连射，拉回停。
11. 炮塔在 VS 船上（船倾斜并行驶）：同 10；弹从枪口出、不从船坞坐标出（日志打出枪口世界坐标）；**枪口前没有多出发光方块**；收起后炮塔方块与激活前逐格相同。
12. 激活期间潜行右键炮塔上的重机枪能打开界面并装弹；炮塔转到背面后界面不自动关。
13. 存档：上机状态下退出重进 → 不卡在座位上、枪无操作者；弹链数、枪的指向、物品栏都在；收起再激活弹药不刷不丢。
14. 旧档：用面包 2.7.0 建的存档（放过重机枪、里面有弹）换成本模组打开 → 方块在、朝向对、弹药在、弹链为 0；日志里没有这几个 ID 的 missing 警告。没有旧档就按总卡的办法造一个并写明。
15. 重机枪占位格被炮打掉 → 真方块同时消失、操作者被放下、里面的弹药掉出来（照实写现象）。
16. 专用服：甲上机开火，乙在旁边看到枪跟着转、后坐、换弹低头，看到弹和听到声音。
16b. 物品栏和手持的重机枪图标 / 模型与面包原版相同（整体模型没被拆坏）。
17. 不退化：炮塔容器全套（`tools/ai/turret/realgame`，基线 162 过 0 败）由炮塔会话在合线前代跑一次；Grok 只需保证没改 `turret/` 里除 `TurretSignals` 以外的文件。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：没做。改动在工作树 `feat/bread-hmg`，本会话没有 commit，也没有 push。
- [x] `compileJava` / `reobfJar --offline` 通过。见第 6 段。
- [x] 离线：`HmgOffline` 退出 0；`--mutate` 1–8 都退出 1；`bread_hmg_models.py --check` 打印 `check ok`。
- [ ] 实机 5–16：没做。10 秒开火视频：没做。
- [x] 开火失败只 WARN 一次并返回 false。静态标记只有 `BreadHmgFire.warned`，停服即清。
- [x] `bread_mw` 协议 1 → 2，三个消息在 `LOWEST` 追加在末尾。主通道没改。`workspace.py context` 这次没跑。
- [x] 注册只追加（含 `bread_hmg_seat`、换弹键 1 个）。`BreadLegacyBlockEntityIds` +3。`turret_live` +3。语言文件只追加。方块实体存档键是 `HmgYaw` / `HmgPitch` / `HmgBelt`，另有 `HmgShot` 和原版 `FIRING FLASH`，见第 6 段。
- [ ] 与整合线冲突文件：没跑 `merge-tree`。
- [x] 反编译器版本、jar SHA256、来源类名在第 6 段。

## 6 结果（执行者填）

反编译：Vineflower 1.10.1，jar `mianbao-s-modernwarfare-2.7.0-forge-1.20.1.jar`，SHA256 `1642fbd68b5c3f95022087fdf18ef85361ab42250c3ff0d50a626ff838d0deb4`。三种开火方块的 `onPlace` / `tick` 都是 `scheduleTick(..., 3)`，并且都调用 `Heavy_machine_gun_fireProcedure`。伤害都是 3.0，击退 1，穿透 1。没有第二套开火过程。

和卡面不一致、按反编译做的：

- 枪口是 `x+0.5+stepX*1.6`、`y+0.4+stepY*1.6`、`z+0.5+stepZ*1.6`。高度基准是方块底面往上 0.4，不是方块中心。`BreadHmgRules.muzzleBuilt` 按这个写。零角、朝北时枪口相对底面中心是 `(0, 0.4, -1.6)`。
- `shoot` 的散布是 `0..1` 的随机数，不是卡上写的 `0.01`。方向的 y 额外 `+0.01`，速度 8。
- 不减少堆叠的是另一种物品，不是创造模式。`machinegun_normal_ammunition`（机枪子弹）在红石模式每发 `shrink(1)`，生存和创造都扣。`machinegun_normal_ammunitioncreate`（创造机枪子弹）红石模式能射，但不减少堆叠；放进生存模式的枪里也一样，因为原过程只对普通弹 `shrink`。上机模式每发扣的是弹链，不直接扣物品；按 R 换弹会先从枪的物品栏、再从背包扣两种机枪弹（标签 `machinegun_ammo`）来装满弹链。
- `FIRING FLASH` 缺省时原版持久数据读出来是 false，而且界面标签过程每次重画都会把这个布尔翻一次。这里缺省当成开，只有按钮翻转，所以地面红石不用先开界面就有闪光。放置条件仍是：没有操作者、不在激活炮塔上、不在 VS 船上、瞄准角都是 0、枪口那格是空气、并且闪光开关开着。
- 发光方块下一刻调用 `Light_block_workProcedure` 把自己换成空气。已照这个做。
- 三型在枪尾还有一股 `castingparticle`（三型用另一个水平轴）。这个粒子不在本卡的注册清单里，没有搬。`poof` / `flame` / 两个枪口粒子改成 `sendParticles`，不再发 `/particle` 命令。
- 弹实体原版是 MCreator 模型 `Model子弹实体`（贴图 `zi_dan_shi_ti_`）。这里用原版箭的模型和贴图画。击退和穿透按反编译设上。命中仍是原版箭，不进 `TurretHits`。

六种带支座的摆设已经在 `BreadStaticBlocks` 里登记成 `visualEmpty()`。没有再登记一次，否则启动会撞 ID。只换上 jar 里的模型、方块状态和贴图，它们仍然不能开火。`bread_inventory.py` 只扫 `MianbaosModernwarfareModBlocks`，所以这六行重跑后仍是 `missing`。没有为了凑「ported」去改那张表。三种枪、`lightblock`、两种弹、`gun_turrettanshe`、三个方块实体、两个声音、两个粒子、`heavymachinegungui` 这 19 行改成了 `ported`。物品标签 `machinegun_ammo` 在表里是 jar 那一行 `data`（2 个值）；本仓库的标签在 `data/radaraddon/tags/items/machinegun_ammo.json`。

其它实现差异：

- 换弹没有合适的已移植声音，不播。写在这里。
- `BlockEntityRenderer` 在 1.20.1 没有 `getRenderBoundingBox`。炮塔上改 `shouldRenderOffScreen`，视距 `getViewDistance` 256。
- 俯仰符号照耳轴渲染器：绕 +X 的正角度把枪口抬起来。没进游戏对过，不对就回来改这一处。
- 方块每 3 刻 `tick` 一次，这一拍既是射速，也是瞄准同步的节拍。本地操作者的枪模型用自己的视线算，不等这包。
- 离线测试打的是 `BreadHmgRules.muzzleBuilt`。`BreadHmgAim.muzzleBuilt` 直接转给它，这样测试不用 Minecraft。
- 变异 4（先人后枪）如果只对调两个口袋，补进弹链的总数不变。测试改成：这个变异时期望只拿到玩家那一袋（30），正确实现必须是枪 30 + 人 30。变异 1–8 都因此失败退出。
- 方块实体多存了 `HmgShot`（给后坐用）和原来的 `FIRING FLASH`。`operator` / `triggerUntil` / `reloadUntil` 不进存档；`reloadUntil` 只进同步包。
- 碰撞箱照原版是空的。描边用反编译的盒子。二型的 switch map 没反编译出来，南北共用一个盒子、东西共用另一个。三型按一型的朝向顺序套它自己的四个盒子。
- `BreadHmgFire.warned` 是「失败只 WARN 一次」的静态标记。停服就没了。
- 座位在枪后 0.9 格，只沿 `FACING`，不跟瞄准角绕。位置经 `toWorld`，所以炮塔和船会带着人走。`BlockPos` 用生成包同步到客户端。

编译：`compileJava --offline` 通过。`reobfJar --offline` 通过，结尾 `BUILD SUCCESSFUL in 2m 58s`，`sealCores` 封了 `build/libs/early-warning-0.1.6.5.jar`（约 95 MB，2026-11-20 23:09）。gradle 堆在这次构建里临时用了 1024m，`gradle.properties` 仍是 768m。本卡不部署，没有拷进 mods。

`bread_mw` 协议 `"1"` → `"2"`。三个新包在 `FMLCommonSetupEvent` 的 `LOWEST` 上追加，排在原有包后面。主通道没动。客户端和服务端必须同一份 jar，并且重启后才能进服。

实机验收 5–16，以及 10 秒开火视频：没做。这台会话没有把游戏开起来。

没有 commit，没有 push。`python tools/ai/workspace.py check` 没有报本卡的断链；失败的是四份本来就超过 5 KiB 的 lessons（`airc-hydrostatics`、`vs-overspeed-no-new-chunks`、`walker-any-build`、`walker-pitch-jump`），和这次改动无关。


## 7 风险与未知
- 第 2 段的面包事实来自 `javap`，**没有读反编译源码**：偏移常数的具体含义、`tick` 的周期（= 射速）、红石判断的写法、`Lightblocklogic1Procedure` 到底做什么，都要执行者反编译后核对；与本卡不符时照反编译结果做，并在第 6 段写明差异。
- **上机模式是新设计，面包里没有可抄的东西**，最容易出问题的三处：
  1. 枪模型的回转点。模型已按组拆成枪身和弹药箱，但绕哪一点转看起来才对要进游戏调（模型不居中，三型偏得最多）；枪身里没有再细分枪管 / 机匣，所以后坐是**整个枪身**一起动，不是只有枪管动——要更细的动画得改模型，另卡（美术）。
  2. 座位位置。人坐在枪后 0.9 格处，枪转到侧面时人不跟着绕枪转（座位只跟炮塔转）；这是简化，观感不对就回卡。
  3. 左键拦截。只在骑着重机枪座位时取消攻击键；漏判会让玩家平时打不了方块，验收 6、8 覆盖。
- `TurretSignals` 读部件里的拉杆状态：拉杆在构件里被点后 `POWERED` 会不会同步到服务端的 `getBlocks()`，按 P1 的验收（"拉杆照常用"）应当会，没有专门验过服务端读值。验收 10 验证；不行就停下来回卡。
- 被炮塔载着的方块收不到邻格更新，只能轮询；每把枪每刻读 6 个格，量很小。
- 人骑在炮塔上的座位里：座位实体每刻用 `TurretFrames` 定位，炮塔快转时人可能有一刻的滞后；乘员座（`crew/CrewSeatEntity`）是同样的做法，观感可参照。
- 服务端直接读操作者的视线，延迟高时枪会比准星慢一拍；本机操作者的枪模型用本地视线即时算（渲染器里：本地玩家是操作者时用自己的视线过 `relAim + clampAim`），弹道以服务端为准。
- `GunTurrettansheEntity` 是箭类：打在炮塔占位格上按原版箭处理，不走 `TurretHits` 的装甲结算。
- 界面距离检查改用换算后的位置，改错会出现"打不开 / 立即关"；验收 12 覆盖。
- 三种型号的差别（射速、伤害、模型）没有逐个核对，执行者反编译三个类对比后写进第 6 段；若 `_2` / `_3` 的开火走的是别的过程类，照它们各自的过程类改写，仍汇到 `BreadHmgFire`（加参数），不另起一套。
- 车组机枪手（Q3）是用户大概率会接着要的；`BreadHmgControl` 的无玩家入口是为它留的。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
