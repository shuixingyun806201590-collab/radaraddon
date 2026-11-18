# PC-7 NPC 伞降接口：PC-6 的静态拉绳、自动开伞、伞下降落对生物成立

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**审查通过**（Fable 代码 r3 b04a4ed1e："通过，可合"；建议项 N1 已按原样补上）→ 待整合合并；编译（整模组）和 VS 机身上的部分实机待验。卡 r1：Fable "修后可做"，13 条已并入；PL-021 审查 R11/R13/R15/R16/R18 已并入。
- 来源：PL-021（`feat/para-p0-plan` 上的 `docs/ai/plans/PL-021-paratrooper-npc-20261117.md`）§3 拆卡 PC-7，以及 §9.2 审查条目 R11、R13、R15、R16、R18。
  - 用户 11-17 在本会话确认 PC-7 由本会话做。
  - 接口与 CREW 会话（`session_01AcTM7PVjPjDZbNL42FkLrE`）11-17 往来商定。
- 执行：Claude Opus 5.5（CR-1，`session_01AcTM7PBK7ujiyuffYrC6zX`）；允许替代：无
- 准入：
  - 能推送 GitHub；
  - 能按 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md) 在容器里用真 Forge 47.2.0 类路径编改动的类（A11a 必做）。做不到不交。
- 审查：Fable（卡 + 代码）；不是执行会话
- 基线：`origin/integrate-20261014`@85aef2a71 ｜ 分支名：`feat/pc7-npc-parachute`
- 部署：本卡不部署；合并整合线后由整合会话打包
- 相关技术卡：
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)：容器里跑真游戏，用于 A11；
  - PC-6 卡 [2026-11-14-pc6-t5-static-line](2026-11-14-pc6-t5-static-line.md)：不变量见 §2.4；
  - 其余已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无。
- 交接：用户规定本会话不改 `AGENTS_HANDOFF.md`。owner 与文件范围（`parachute/*`、本卡列出的 client 文件）请整合会话代为登记；推送时附建议行。
- 不许碰：
  - 玩家路径中被旧测试按原文钉住的文本（§2.3），只能在旁边加分支或加行；
  - 旧测试断言；
  - `StaticLineMath` 的阈值；
  - Registry ID、方块状态（跳伞灯仍是 8 个变体）、已有存档键、`radaraddon:parachute` 通道；
  - CREW 的文件：伞兵实体、运兵座、寻路、空投区、跳伞队列、`/radar_para`。

## 1 目标与玩家可见结果
伞兵 NPC（PathfinderMob，胸甲栏穿 T-5 背包）和玩家走同一套伞降流程：
1. CREW 的队列把它挂到机舱钢索上，NPC 走出舱门。
2. 拉绳拉直，背包解锁，拉绳和包盖留在门外。NPC 带着飞机在门口的速度离开，不再被船拖着走。
3. 自由落体约 50 格，或离地太近时，背包自动打开。
4. NPC 吊在圆伞下慢慢落下，悬挂姿势、背包、伞绳都画出来。
5. 落地后伞塌、NPC 下伞，硬着陆照常掉血。落在地面或船甲板上都算。
6. CREW 收到落地事件，接管集合。

中途存档退出或区块卸载，读回来以后接着走流程，不会摔死，也不会被割伞。

空投区可以把舱门附近的跳伞灯自动点绿（和红石取或）。玩家的伞降行为一点不变。

## 2 已证事实（integrate@85aef2a71，文件:行号）
### 2.1 只认玩家、会直接卡住 NPC 的地方
- `parachute/ParachuteEntity.java`
  - `:265`：`serverFlying()` 里乘客不是玩家，就弹下乘客、`setState(CUT)`。NPC 一坐上伞，下一 tick 就算割伞。
  - `:180`：只有存在控制乘客时才 `fly()`；`:409` `getControllingPassenger()` 只返回玩家。NPC 坐着，服务端不飞，伞停在空中。
  - `:299-300`：下沉速度和静止计数只取 `MoverType.PLAYER` 的移动，服务端自己飞时为空，落地伤害算不出来。
  - `:307` `land(Player)`；`:115` `deploy(Level, Player, …)`，不查 `startRiding` 的返回值（`:122`）。
  - `:437`：`positionRider` 按"伞 Y + 0.35 + 乘客自己的骑乘偏移"放人。玩家是 -0.35，正好脚在伞的位置；其他生物各不相同（凭记忆：僵尸约 -0.45，骷髅约 -0.6，动物约 0.14，待证），所以会偏。
  - `:140-144`：客户端对任何乘客的落地都调 `LandingRoll.start(uuid)`。这个条目只在渲染该玩家时清掉（`client/LandingRoll.java:24-34`、`LandingRollRender.java:46`），NPC 的会留到登出。
  - 落地探测 `onGroundProbe()` 只用 `noCollision`，看不见 VS 船。玩家的伞是客户端飞的，停在甲板上时靠"静止"判落地；服务端飞的伞没有这条退路。
- `parachute/StaticLineHooks.java`
  - `:78` `hook(ServerPlayer…)`、`:87` `unhook`、`:116` `tick(ServerPlayer)`、`:193` `tickFall(ServerPlayer)`。
  - `:72` `hookedTo` 只查 `HOOKED`。钢索方块实体每 tick 用它丢掉"服务端不记得"的钩（`StaticLineCableBlockEntity.serverTick`），NPC 的钩必须让它认得。
  - `:190-191` 往下找地面时假定玩家那一列的区块一定已加载。NPC 没有这个保证。
- `parachute/StaticLineEvents.java:21-22`：只在 `PlayerTickEvent` 里驱动；登出、死亡、换维度只处理 `ServerPlayer`。
- `parachute/StaticLineCableBlock.java:106-113`：玩家挂钩前先查是否穿着背包、是否在骑乘。
- `parachute/ParachutePacks.java`：`:19` `worn(Player)`；`:31` `pull(ServerPlayer, auto)`，用到物品冷却。
- `parachute/ParachuteItem.java:44`：`canDeploy(Player)` 用到 `getAbilities()`。
- `parachute/JumpLightBlock.java`：`neighborChanged` 只读 `hasNeighborSignal`。系统直接改 `GO` 会被下一次红石更新覆盖。
- `client/StaticLineCableRenderer.java`：`:65` 用 `getPlayerByUUID` 找人；`:136` `packTop(Player…)`。
- `client/T5PackLayer.java:21`：固定为 `RenderLayer<AbstractClientPlayer, PlayerModel<…>>`。
- `vs2/VsEntityShip.java:21-30`：只有 `onGround` 且 `ticksSinceStoodOnShip == 0` 时才认为实体站在船上。NPC 在 LevelTick END 读这个值，可能比玩家（PlayerTick END）晚一拍，待证。
- VS 会在实体离船后继续拖它约 20 tick（PL-021 R15）。RP-1、`CraneRopeClimb:323` 用 `VsPhysics.clearShipDrag` 清掉。

### 2.2 已经对生物成立的
- 悬挂姿势：`MixinHumanoidModelParachute` 打在 `HumanoidModel.setupAnim` 的 TAIL，`ParachutePose.apply(…, LivingEntity, …)`。挂钩时的门口姿势按 UUID 判断（`StaticLineClient.hooked`）。前提是 CREW 的模型调用了 `HumanoidModel.setupAnim`。
- `T5PackModel.pose(HumanoidModel<?>…)`。
- 钢索同步：`Hooks` 按 UUID（`StaticLineCableBlockEntity:176`），只同步不存盘；`hookToTrail(UUID…)`。
- 服务端驱动成立（Fable 已核）：
  - NPC 乘客时 `getControllingPassenger()` 为 null；服务端 `isControlledByLocalInstance()` 为 true，客户端为 false。
  - `fly()` 先于 `serverFlying()`；`move(SELF)` 的位移当 tick 进 `sink0`。
  - `deploy` 把生物速度抄给伞（`:118`），`fly()` 无控制乘客时取伞自身的速度（`:220`）。
  - `clientTrackingRange(10).updateInterval(2)`，客户端 `lerpTo` 分 4 步插值。
  - 乘客的 `rideTick` 会清摔落距离。
- `ParachuteEvents.onMount` 只拦按住潜行的玩家。生物自己 `stopRiding` 会直接下伞，伞判为割伞。
- 项目里的 Forge 事件写法：`combat/ShipLostEvent.java`（带参构造，`campaign/CampaignEvents.java:35` 有订阅）。

### 2.3 旧测试按原文钉住的玩家路径（只能加，不能改）
- `test_parachute.py`
  - 16–17：
    - `tick` 里的 `if (isControlledByLocalInstance() && getControllingPassenger() != null) {\n\t\t\t\tfly();`；
    - `isControlledByLocalInstance` 的返回式；
    - `serverFlying` 里的 `land((Player) rider);`、`setState(CUT);`、下沉三连；
    - `move` 里的 `type == MoverType.PLAYER && !level().isClientSide()`；
    - `land(Player rider)` 方法体。
  - `:627`：`ParachuteEntity` 全文（含注释）不得出现 `yo - getY()`。
  - `:610-611`：common 类全文不得出现 `net.minecraft.client`、`SimpleChannel`、`registerMessage`、`PacketDistributor`。
- `test_t5_static_line.py`
  - `tick(ServerPlayer p)` 方法体；第一个 `unhook(`、第一个 `public static void tick(`（要含 `isLiveMinecraftLevel`）、第一个 `pull(`。所以同名的新重载只能写在原方法之后，或者放在新类里。
  - `new T5PackLayer(r, e.getEntityModels())`。
  - 钢索方块实体源码里不能出现 `saveAdditional`、`setChanged`、`deck`（任何大小写）。
  - `:383,444`：
    - `serverFlying` 里 `\t\t\tsetState(CUT);\n\t\t\tcoolCutPack();` 必须连着且唯一；
    - 发 CUT 事件那行只能放在 `coolCutPack();` 之后；
    - `serverRider = rider.getUUID();` 要留在 `serverFlying` 里。
  - `:350`：`StaticLineHooks` 里要有 `level.isLoaded(m)` 和 `level.isLoaded(lp)`。
  - `:394`：渲染器里要有 `snap.distanceTo(pack) > StaticLineMath.FAR`。
  - 22 个变异锚点在各自文件里必须唯一，例如：
    - `belowDeck, ParachuteItem.canDeploy(p), onCableShip)`；
    - `getChunkNow(ref.cable…` 那一行；
    - ` || player.getCooldowns().isOnCooldown(item)`。
- `test_static_line_freefall.py`
  - `tick(ServerPlayer p)` 和 `tickFall(ServerPlayer p)` 方法体；
  - `StaticLineEvents` 里 `StaticLineHooks.disarm(p);` 恰好 3 次；
  - 变异锚点 `\t\t\tARMED.put(p.getUUID(), new StaticLineFall(…));` 唯一；
  - `:147`：`clear()` 体内要有 `ARMED.clear();`。

结论：
- 玩家路径一字不动。NPC 走新类里的胶水代码，判定交给新的纯类 `NpcJumpRules`，它按玩家路径的顺序组合同一组 `StaticLineMath` 纯函数，所以有真实的生产类可测。
- `NpcJumpRules` 的方法名、变量名都不用旧锚点里的文字。

### 2.4 PC-6 不变量（抄自 PC-6 卡）
- 先 `isLiveMinecraftLevel()`；
- 只读已加载区块，钢索区块用 `getChunkNow`，不加载；
- VS 只经 `VsPhysics` / `WorldShipRayClip`；
- 钢索的"世界"是它自己的坐标系（船上是船坞坐标，用 `VsPhysics.pointToLocal`）；
- 顶层类；
- 不吞异常；
- 静态状态停服时清空；
- 不加网络包。

## 3 设计（定死）
### 3.1 新增类（都在 `com.yourname.radaraddon.parachute`，顶层类）
- **`NpcJumpRules`**（纯，无 import）：
  ```java
  public static final int KEEP = 0, UNHOOK = 1, ARM = 2;
  /** 挂着：背包没穿 / 在骑乘 → UNHOOK；StaticLineMath.unhooks → UNHOOK；StaticLineMath.opens → ARM；否则 KEEP。 */
  public static int hooked(boolean packWorn, boolean riding, double dist, boolean onGround, int airborne, double belowDeck,
                           boolean canDeploy, boolean onCableShip)
  public static final int FALL = 0, DISARM = 1, OPEN = 2;
  /** 已解锁：换维度 / 骑乘 / 着地 / 在液体里 / 背包没穿 → DISARM；StaticLineMath.opensFree → OPEN；否则 FALL。 */
  public static int falling(boolean sameDim, boolean riding, boolean onGround, boolean inFluid, boolean packWorn,
                            double drop, double groundBelow, double speed, boolean canDeploy)
  /** 最近站在钢索所在船上的 tick 数不超过 SHIP_GRACE：NPC 的"在钢索船上"按最近站过算（Fable #3 待证的滞后）。 */
  public static final int SHIP_GRACE = 5;
  public static boolean onCableShip(boolean nowOnIt, long ticksSinceOnIt)
  /** 飞机在门口的速度（VS 点速度，每秒）换成每 tick，叠加到生物自己的速度上（PL-021 R15）。 */
  public static double[] exitVelocity(double ownX, double ownY, double ownZ, double shipX, double shipY, double shipZ)
  /** 读档恢复：0 什么也不做，1 重新挂钩，2 解锁（按存下的出舱高度继续下落），3 立即开伞。 */
  public static int resume(int phase, boolean riding, boolean onGround, boolean cableThere)
  ```
  - `resume` 的规则：
    - 在骑乘 → 0（原版已经把伞和乘客一起恢复了）；
    - 在地上：挂钩阶段且钢索在 → 1，否则 0；
    - 在空中：解锁阶段 → 2，挂钩阶段 → 3（钩已经丢了，立即开伞）；
    - 阶段非法 → 0。
- **`NpcParachutes`**（服务端门面，`@Mod.EventBusSubscriber`）。它的方法里一律用变量名 `mob`，`StaticLineEvents` 不改。
  - `boolean hook(LivingEntity, StaticLineCableBlockEntity)`：
    - 玩家转给 `StaticLineHooks.hook`。
    - 生物要满足：服务端、和钢索在同一个 level、活着、未移除、穿着背包、未骑乘、钢索未移除、通过 `isLiveMinecraftLevel`。
    - 满足才先摘旧钩，再记 `HOOKED`、`cable.addHook(uuid, entityId)`，写持久数据（§3.3），返回 true；否则返回 false，什么都不改。
  - `void unhook(LivingEntity)`；`boolean hooked(LivingEntity)`；`boolean armed(LivingEntity)`。
    - 掉钩（UNHOOK）不发通知，CREW 轮询 `hooked()`。
  - `@Nullable ParachuteEntity pull(LivingEntity)`：现在就开伞。
    - 条件：穿着背包，且 `ParachuteItem.canDeploy(LivingEntity)`。生物没有物品冷却。
    - 背包耗 1 点耐久；清掉持久数据。
    - 玩家转给 `ParachutePacks.pull`。
  - `void greenLight(ServerLevel, BlockPos cable, boolean go)`（PL-021 R13）：把这条钢索附近的跳伞灯设成自动绿或取消自动；灯的位置来自 §3.2 的灯缓存。
  - 驱动 `onLevelTick(LevelTickEvent)`：
    - 只在服务端、Phase.END 跑，先 `isLiveMinecraftLevel`；
    - 只处理 `dim == level.dimension()` 的条目，遍历键的快照；
    - 每个条目：
      1. `level.getEntity(uuid)` 不是活着的 `LivingEntity` → 丢掉条目（钢索已加载就同步摘钩），不清持久数据；
      2. 生物所在区块 `getChunkNow` 为 null，或者 `!level.isPositionEntityTicking(pos)` → 整条跳过，不涨 `airborne`（Fable #5）；
      3. 否则 `tickHooked`，然后 `tickFall`。
  - `tickHooked(mob, ref, level)`：照 `StaticLineHooks.tick` 的顺序。
    1. 钢索区块用 `getChunkNow`，没加载就等，超过 `UNLOADED_MAX` 放手。
    2. 钢索方块实体不在、或已经没有这个钩 → 丢条目。
    3. 钢索是船坞方块但找不到船 → 摘钩。
    4. 脚的位置 `pointToLocal` 为 null → 摘钩。
    5. 量 `snapPoint` 和距离。
    6. `onCableShip = NpcJumpRules.onCableShip(当前站在钢索船上, 距上次站在上面的 tick 数)`，上次站在钢索船上的时刻记在 ref 上。
    7. 甲板高度和离甲板 tick 数。
    8. `NpcJumpRules.hooked(...)`：
       - `UNHOOK`：摘钩，清持久数据；
       - `ARM`：从 `HOOKED` 移除，`hookToTrail(…, false)`，记 `ARMED`，持久数据改成阶段 2 并写出舱高度；
         然后若在钢索船上，`VsPhysics.clearShipDrag(mob)`，速度设为 `NpcJumpRules.exitVelocity(自己的速度, VsPhysics.pointVelocity(船, 生物位置))`（R15）。
    - 不发口令。
  - `tickFall(mob, f, level)`：
    - 速度取自上一 tick 的高度；`groundBelow` 沿生物自己这一列往下找；
    - `NpcJumpRules.falling(...)`：`DISARM` → 移除并清持久数据；`OPEN` → 移除，再 `pull(mob)`。
    - 不显示倒数。
  - 清理与恢复（每个处理器第一行：不是 `ServerLevel` 就返回，Fable #1）：
    - `EntityLeaveLevelEvent`，非玩家 → 从内存表移除（钢索已加载就同步摘钩），**不清**持久数据（卸载或存档后要能恢复）；
    - `LivingDeathEvent`，非玩家 → 移除并清持久数据；
    - `EntityJoinLevelEvent`，非玩家且有持久数据 → `NpcJumpRules.resume(...)`：
      - 1 → 钢索加载着且方块实体在，就重新挂钩；
      - 2 → `ARMED.put`，用存下的出舱高度；
      - 3 → `ARMED.put`，出舱高度 = 当前高度 + `FREEFALL`，下一 tick 就会 OPEN；
      - 0 → 清持久数据。
      - 加入事件时实体还没完全进世界，所以这里只登记，不当场开伞。
    - `ServerStoppingEvent` → `clear()`。
- **`ParachuteLandEvent extends net.minecraftforge.eventbus.api.Event`**：不可取消，写法照 `ShipLostEvent`。
  - 字段：`@Nullable LivingEntity jumper`、`@Nullable UUID jumperId`、`ParachuteEntity chute`、`byte outcome`（LANDED / CUT）、`float damage`、`Vec3 at`。
  - 每顶伞**至多一次**（伞上的 `ended` 标志），只在服务端发，玩家和生物都发。
  - 不发的情况：伞或生物随区块卸载、`/kill`、`discard`。CREW 必须自己加超时或轮询 `getVehicle()`（卡和接口注释写明，Fable #4）。
  - CUT 时 `jumper` = 按 `serverRider` 找到的实体：玩家用 `getPlayerByUUID`，生物用 `ServerLevel.getEntity(uuid)`，找不到就是 null。
  - 从来没有乘客（`serverRider == null`）时不发。
- **`StaticLineLights`**：灯缓存的值。字段：灯的位置列表、扫描时刻、最后一次被问的时刻。
- **`JumpLightAuto`**（PL-021 R13）：自动绿灯来源，内存里的 `Set<维度+坐标>`，停服清空，不存盘。
  - 重启以后灯回到只看红石，由 CREW 在下一趟重新设。

### 3.2 修改（玩家路径的钉住文本不动，只加）
- `ParachuteEntity`
  - `deploy(Level, Player, …)` 的参数类型改成 `LivingEntity`，方法体不变。调用处传的都是 `Player`，可以照常编译。
  - 新增 `@Nullable LivingEntity mobRider()`：第一个乘客如果是 `LivingEntity` 且不是 `Player` 就返回它。
  - `tick`：在钉住的 `if … fly();` 与 `else if (level().isClientSide())` 之间插入 `} else if (!level().isClientSide() && mobRider() != null) {\n\t\t\t\tfly();`。
  - `move`：条件改为 `if (type == MoverType.PLAYER && !level().isClientSide() || mobFlown(type)) {`。`mobFlown` 要求：服务端、`MoverType.SELF`、FLYING、有生物乘客。
  - `serverFlying`：在 `if (!(rider instanceof Player)) {` 里的最前面加 `if (rider instanceof LivingEntity mob) { mobFlying(mob); return; }`。后面的割伞代码一字不动，`coolCutPack();` 之后加一行发 CUT 事件。
  - 新增 `mobFlying(LivingEntity)`：
    - `serverRider = …`；
    - 生物已死或已移除 → 当作割伞（弹下、CUT、发事件），不发 LANDED；
    - 否则满足 `age > 2` 且（`onGroundProbe()`、或 `deckBelow()`、或静止、或在水或岩浆里）→ `land(LivingEntity)`。
    - `deckBelow()` 用 `StaticLineHooks.groundBelow` 从脚上方 0.5 往下找 `0.5 + GROUND_PROBE + 0.1`，能看到 VS 船甲板（R11）。只给生物用，玩家路径不动。
  - 新增重载 `private void land(LivingEntity rider)`：顺序同 `land(Player)`（先 LANDED 再弹下乘客、重置摔落、按三拍下沉的最大值算伤害、音效），最后发 LANDED 事件。`land(Player)` 末尾也加一行发事件。
  - `positionRider`：`super` 之后，若 `hasPassenger(passenger)` 且乘客不是 `Player`，就 `move.accept(passenger, getX(), getY(), getZ())`。
  - 客户端那段：记 `lastRider` 时同时记 `lastRiderPlayer = rider instanceof Player`；`LandingRoll.start` 只在 `lastRiderPlayer` 时调用（Fable #10）。
- `ParachuteItem`：在 `canDeploy(Player)` 之后新增重载 `public static boolean canDeploy(LivingEntity e)`。玩家转给 `canDeploy(Player)`；其他生物要求：不在地上、未骑乘、不在水或岩浆里、不在鞘翅飞行、不是旁观者。
- `ParachutePacks.worn(Player)` 的参数改成 `LivingEntity`。
- `StaticLineHooks`
  - `hookedTo` 末尾加 `|| NpcParachutes.hookedTo(id, dim, pos)`。
  - 新增 `public static int light(ServerLevel level, BlockPos cable)`，写在 `commands` 之后，返回 `StaticLineMath.LIGHT_*`：
    - 先 `isLiveMinecraftLevel`，钢索区块 `getChunkNow` 为 null 就返回 NONE；
    - 灯的位置缓存在 `Map<维度+坐标, StaticLineLights>` 里，按 `LIGHT_RESCAN` 重扫（`findLights`）；
    - 灯的状态每次现读，只读已加载的；
    - 超过 `4 × LIGHT_RESCAN` 没人问的缓存条目顺手删；停服清空。
  - 读灯的循环抽成 `static int readLights(ServerLevel, List<BlockPos>)`，`commands()` 和 `light()` 共用；`level.isLoaded(lp)` 留在这里面。
  - 新增 `static List<BlockPos> lightsNear(ServerLevel, BlockPos cable)`，给 `greenLight` 用，走同一份缓存。
- `JumpLightBlock`
  - `neighborChanged` 里 `on = level.hasNeighborSignal(pos) || JumpLightAuto.on(level, pos)`，仍然先 live 判断。
  - 新增 `static void refresh(Level, BlockPos)`：按同一条规则重算 `GO`，给 `greenLight` 调用。
- `StaticLineHook` 新增字段 `int entity`（玩家为 -1）。
  - `StaticLineCableBlockEntity`：新增 `addHook(UUID, int)`，原来的 `addHook(UUID)` 转调它并传 -1。
  - 同步标签每个钩写 `"E"`（只写 ≥0 的），只同步不存盘，标识符里不出现 deck。
- 客户端
  - `StaticLineCableRenderer`：`entity ≥ 0` 时用 `level.getEntity(id)`，并核对 UUID、确认是 `LivingEntity`；否则仍用 `getPlayerByUUID`。`packTop(LivingEntity…)`。
  - 新增 `client/T5PackHumanoidLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M>`，不是 final，渲染逻辑从 `T5PackLayer` 搬过来。
  - `T5PackLayer` 改成 `public final class T5PackLayer extends T5PackHumanoidLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>`，构造签名不变，文件里仍只有一个顶层声明。
  - CREW 在伞兵渲染器里调用 `addLayer(new T5PackHumanoidLayer<>(this, ctx.getModelSet()))`。

### 3.3 存档 / 网络
- 不加网络包，不改通道，不改 Registry，不改方块状态，不改已有存档键。
- 新存档键（R11）：非玩家跳伞者的 Forge 持久数据 `getPersistentData()` 下新增 `radaraddon_jump`：
  - `Phase`：1 = 挂钩，2 = 解锁；
  - `Dim`：维度 id；
  - `Cable`：`BlockPos.asLong()`；
  - `ExitY`：出舱高度，阶段 2 才有。
  - 只在跳伞期间存在：落地、开伞、摘钩、解除、死亡时删掉。没有这个键的旧存档和玩家都不受影响。
- 钢索同步标签多一个 `"E"`，只同步不存盘，旧客户端读不到就当 -1。
- 伞下的 NPC 由原版"载具带乘客"存档恢复；读回来后由 `mobFlying` 接着飞。

### 3.5 代码审查 r1 后的修订（申请审查者认可）
- `tickHooked` 第 2 步：钢索方块实体在但没有这个钩（钩不存盘，区块重载会丢）时，**补回**钩，不丢条目（Fable 代码 #3 认为补钩更合理）。方块实体不在仍按原样摘钩。
- `resume` 增加参数 `nearCable`，在空中、挂钩阶段时：
  - 钢索在，且按钢索坐标系量（`withinLine`：`pointToLocal` 加上新增的 `StaticLineCableBlockEntity.runFor`）在拉绳长度内 → 重新挂钩（存档那一拍正在机舱里迈步，代码 #8）；
  - 否则立即开伞。
  - 对应 A2 的取值相应调整：地上和骑乘不变，空中挂钩多一种"近钢索 → 重新挂钩"。
- 跳伞灯（代码 #1、#2）：
  - 新增纯类 `JumpLightBook`，按钢索记下自动点亮过的灯，计数取或。`JumpLightAuto` 包装它：关灯时只关这条钢索点亮过的那些，不管当时是否加载；有变化的灯一律重读。
  - 停服时先把它点亮过、且已加载的灯按纯红石重读，然后清空。
  - `findLights` 扫到灯时顺手 `refresh`：崩服后残留的绿灯、或关灯时没加载的灯，下次被找到时就自愈。玩家路径扫灯时也会顺带纠正。
- `pull` 成功后用 `forget`：钢索上的钩一起摘掉（代码 #4）。
- OPEN 时如果上伞被拒，就放回 `ARMED`，下一 tick 再试（代码 #5）。
- `deckBelow` 的射线加上本拍下沉量 `sink0`（代码 #6）。实测落地点比地面高约 0.1 格，下伞后自己落下。
- 出舱只在离船 `NpcJumpRules.EXIT_WINDOW = 20` tick 以内才继承机速；清拖拽照做（代码 #7，按 R15 的 20 刻；待 S6 核实）。
- `ParachuteLandEvent` 的注释写明 `jumper` 可能已死，先查 `isAlive()`（代码 #9）。
- 代码 r2：
  - R1：空中重新挂钩时在 ref 上记 `resumedInAir`。甲板未知时，`NpcJumpRules.belowDeck` 把他当作已经低于甲板：超过拉绳长度就照常解锁；在机舱里、拉绳长度以内则不解锁；一站上甲板，甲板就重新已知。
  - R2：开伞被拒后每 `PULL_RETRY = 5` tick 才重试一次。
  - R3：`refresh` 只要六个邻居里有一个没加载，就不读红石。
- **PA-0 S6（CREW 11-17 实测）**：
  - 问题：保留 VS 拖拽时，NPC 越过门口后在机身坐标里一直停在门外 0.4 格往下掉，要到 +12–15 tick 才解锁，期间约 0.6 秒贴着门外往下挂，门下有机腹就可能穿进去。
  - 改法：离机（清拖拽、继承机速）提前到"离开飞机"的那一拍。条件见 `NpcJumpRules.leftAircraft`：离开甲板、最近在钢索的船上、脚下 `EXIT_CLEAR = 3` 格内没有甲板或地面（机舱里跳起，脚下仍有地板）。
  - 每次跳伞只做一次（`StaticLineRef.exited`）。解锁时如果还没离机，就在解锁时补做。拉绳拉直、开伞的时机照旧按距离算。

### 3.4 明确不做
- NPC 在伞下转向、着陆侧滚、割伞、备份伞；
- 沿钢索走到门口、空投区、队列（都归 CREW）；
- 伞兵死亡不掉伞包（R16，由 CREW 把伞兵胸甲栏的掉落率设为 0）；
- 改 PC-6 的阈值。PA-0 的 S6 实测离机速度和位置后，如果 NPC 需要不同阈值，另开修订，加 NPC 专用常量；
- 玩家出舱时清 VS 拖拽（玩家路径不动）；
- PC-6 玩家路径的实机验证（R18）：由整合会话安排，不阻塞本卡离线工作。

## 4 验收（不许删改；要改先在卡上申请）
新测试 `tools/ai/test_pc7_npc_parachute.py`：纯类通过 javac 测试工具跑真类，胶水代码用源码检查加变异。编译和运行见 A11。
- **A1** `NpcJumpRules.hooked`（真类逐条）：
  - 背包没穿、在骑乘 → UNHOOK；
  - 甲板上走动（距离 ≤ `LINE`）→ KEEP；
  - 超过 `FAR` → UNHOOK；
  - 在别的地面上、超过 `LINE` → UNHOOK；
  - 在钢索船上，距离再远也不按距离摘；
  - 出舱：离甲板 ≥4 tick、低于甲板超过 0.5、超过 `LINE`、能开伞 → ARM；
  - 不能开伞 → 不 ARM；
  - 在网格上与 `StaticLineMath.unhooks / opens` 的组合逐条一致。
- **A2** `NpcJumpRules.falling`（真类逐条）：
  - 五种 DISARM（换维度、骑乘、着地、在液体里、背包没穿）；
  - 落下 50 → OPEN；离地 < `safeHeight` → OPEN；落 20 格、离地远 → FALL；
  - 不能开伞 → 不 OPEN；NaN → 不 OPEN。
  - 另外三个函数：
    - `onCableShip`：当前站在上面 → true；离开 ≤ `SHIP_GRACE` → true；超过 → false；
    - `exitVelocity`：船的速度除以 20 后叠加；
    - `resume`：骑乘、地上、空中各阶段的取值，非法阶段 → 0。
- **A3** `NpcParachutes` 源码：
  - 驱动是 LevelTickEvent 的 END、服务端、先查 live、只看本维度、遍历快照、生物区块未加载或不 tick 实体就跳过；
  - 钢索区块用 `getChunkNow`，`UNLOADED_MAX`；
  - 船坞方块无船 → 摘；`pointToLocal` 为 null → 摘；实体不在 → 同步摘钢索上的钩；
  - 判定只经 `NpcJumpRules`；
  - ARM：拉绳留在门外、记 `ARMED`、`clearShipDrag`、出舱速度；OPEN 调 `pull`；
  - `hook` 的前置校验并返回 boolean；
  - 三个事件处理器都先判 `ServerLevel`；离开世界不清持久数据，死亡清；加入世界按 `resume` 恢复；
  - 停服清空；不发消息；玩家全部转给原来的 API。
- **A4** `ParachuteEntity` 源码：
  - NPC 乘客走 `mobFlying`；非生物乘客或没有乘客仍走割伞；
  - 服务端 `fly()`；`mobFlown` 只在服务端、SELF、FLYING 时成立；
  - 死了的乘客不发 LANDED；`deckBelow` 用 `groundBelow`；
  - `land(LivingEntity)` 的顺序与玩家的相同，伤害取三拍下沉的最大值；
  - `positionRider` 有 `hasPassenger` 判断；`LandingRoll` 只给玩家。
- **A5** `ParachuteLandEvent`：
  - 顶层类、不可取消、字段齐全；
  - 三处发事件且有 `ended` 保护；无乘客记录时不发；CUT 时 jumper 的取法；
  - 接口注释写明"至多一次"。
- **A6** 灯：
  - `light()` 先查 live、`getChunkNow`，缓存键含维度，值是顶层类 `StaticLineLights`；
  - 按 `LIGHT_RESCAN` 重扫，状态每次现读、只读已加载的，有清理；
  - `commands()` 和 `light()` 共用 `readLights`；
  - 绿 / 红 / 无三种结果用纯函数测；
  - `JumpLightBlock.neighborChanged` 是"红石或自动"，`refresh` 也是同一条规则；
  - `JumpLightAuto` 停服清空；方块状态仍是 8 个变体（旧测试）。
- **A7** 钢索：
  - `hookedTo` 认 NPC 的钩；
  - 同步标签有 `"E"`，只同步；
  - 渲染器按实体 id 找人并核对 UUID，`FAR` 的判断仍在。
- **A8** 客户端：
  - `T5PackHumanoidLayer` 是泛型、不是 final；`T5PackLayer` 是 final 子类，构造签名不变，文件里只有一个顶层声明；
  - `ParachutePacks.worn(LivingEntity)`；悬挂姿势的 mixin 不改。
- **A9** 旧测试一字不改、全部通过：`test_parachute.py`、`test_t5_static_line.py`（含 OLD 列表）、`test_static_line_freefall.py`。交付时贴各自的通过数。
- **A10** 回归与变异：
  - 新测试在基线 85aef2a71 上失败，贴输出。
  - 以下变异全部抓到：
    - NPC 乘客仍割伞；服务端不飞；`mobFlown` 不记下沉；
    - `hookedTo` 不认 NPC；不先查 live；加载钢索区块；生物区块不 tick 也照跑；
    - 事件处理器不判端；离开世界不清内存表；离开世界清掉持久数据；
    - 事件发两次；`positionRider` 不调整；ARM 时直接开伞；出舱不清拖拽；
    - `"E"` 不写；渲染器不核 UUID；`readLights` 不查 `isLoaded`；
    - 自动灯不和红石取或；`resume` 在空中挂钩阶段不开伞。
- **A11** 编译与运行（按 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)）：
  - **A11a 必做**：用真 Forge 47.2.0 官方名类路径，加 `RadarAddonMod` 和 `vs2` 的替身，javac 编译 `parachute/*`、改动的 client 类和 mixin。贴出无 error 的输出。
  - **A11b 尽量**：容器真游戏里跑一个不带船的场景。
    - 布置：高台和一段钢索；一只带 AI 的僵尸（戴头盔，不会被晒着火），胸甲栏穿 T-5。
    - 过程：挂钩后撤掉它脚下的方块，让它出台。
    - 日志逐 tick 应该出现：ARM、落 50 格、OPEN、伞下降、LANDED 事件（带伤害和落点）。
    - 再做一次"出舱后存档退出、读回"：它接着落下并开伞。
    - 截图看伞、背包、悬挂姿势。
    - 搭不起来就照实写"运行待验"，并写明卡在哪一步。
  - 报告分开写：编译通过（容器）/ 运行已验 / 运行待验。
- 游戏内检查项（交整合）：
  - `/radar_para` 的伞兵在 VS 运输机上挂钩，在飞行中的机舱里站 10 秒不掉钩（Fable #3），出舱、自动开伞、落在地面和船甲板上、集合；
  - 玩家同机伞降不受影响；
  - 多人服务器里其他人看到 NPC 的伞平滑下降；
  - 空投区点亮的绿灯和红石取或。
  - 用 `/setblock` 或结构直接放成 `go=true` 而没有红石的灯，会在有人挂钩扫灯时被纠正为红（代码 r2 R4，已认可）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号见 §6（代码 r1 修正后的提交）
- [x] 编译（容器，A11a）：`test_pc7_npc_parachute.py --compile <目录>` 调用 `pc7compile.sh`，末行 `javac exit 0`
- [x] 相关测试全跑：
  - 新测试 82/82（带 `--compile`，含 A9 和 A11a，变异 47 个）；
  - 旧测试原样：`test_parachute` 123/123、`test_t5_static_line` 109/109、`test_static_line_freefall` 27/27
- [x] 回归：在基线 85aef2a71 的工作树上跑（`--root`），35 项失败、退出码 1；其中包括"NPC 乘客被割伞"那一项
- [x] 无吞异常；新增静态状态（NPC 的 `HOOKED` / `ARMED`、灯缓存、自动灯）停服时清理，自动灯清理前先按红石重读
- [x] 协议 / 注册 ID / 方块状态：未改；存档：只新增 `radaraddon_jump`（§3.3）
- [x] 与整合线冲突：Fable 代码审查时试合并无冲突
- [x] 没有违反 §2.4 的不变量

## 6 结果（执行者填）
- **做了**：§3 全部，加上 §3.5 的修订。
  - 新增类：`NpcJumpRules`、`NpcParachutes`、`ParachuteLandEvent`、`StaticLineLights`、`JumpLightAuto`、`JumpLightBook`、`client/T5PackHumanoidLayer`。
  - 修改：`ParachuteEntity`、`StaticLineHooks`、`JumpLightBlock`、`StaticLineCableBlockEntity`、`StaticLineHook`、`StaticLineRef`、`ParachutePacks`、`ParachuteItem`、`StaticLineMath`（只新增纯函数 `lightWith`）、`client/StaticLineCableRenderer`、`client/T5PackLayer`。
  - 玩家路径一字不动，三个旧测试原样通过。
- **编译通过（容器）**：真 MC 1.20.1（官方名）+ Forge 47.2.0，模组其余部分用替身（A11a）。整模组编译交给整合。
- **运行已验（容器真游戏，不带 VS，A11b，11-17 共跑三轮）**：用三只戴头盔、胸甲栏穿 T-5 的僵尸，各在一座 80 格高台的钢索下。
  - 挂钩：A、B、C 都返回 true；没穿背包的那只返回 false。
  - 站在高台上一直挂着，`phase=1`。
  - 灯：A 那根钢索旁有灯，查询先是 1（红）；`greenLight(true)` 后变 2（绿），方块 `GO=true`；`greenLight(false)` 后回到 1。B 旁边没有灯，返回 0。
  - 撤掉高台后第 9 tick 出舱：不再挂钩、转为已解锁，`phase=2`，拉绳留在门外。
  - 自由落体约 1.5 秒后开伞：落了约 45 格，低于 50 格，因为高台只有 80 格，地面落在安全高度以内（PC-6 规则）。伞下 `dyFeet=0.000`（脚正好在伞的位置）。
  - 约 3.3 秒后两只都落地，伤害 0，每只各一次 LANDED，`jumper` 还活着，持久数据已清。
  - B 在下落 20 格时按自己的 NBT 卸载再读回：读回后仍是已解锁，按存下的出舱高度接着落下、开伞、落地。
  - C 在机舱里跳起，悬空时按 NBT 卸载再读回：重新挂钩，没有开伞（代码 #8）。
  - 截图：拉绳从钢索连到 NPC（渲染器按实体 id 找到了人）；T-5 背包画在僵尸背上（泛型层）；伞、伞绳、落地后的伞都正常。汇总图 `docs/ai/previews/parachute/pc7-npc-jump-realgame.png`。
  - 观察：僵尸模型在 `HumanoidModel.setupAnim` 之后会自己改手臂，所以截图里看不到抓伞带的手势。CREW 的伞兵模型挂在伞下时不能覆盖手臂（已告知）。
  - 脚本、替身、驱动都在 `tools/ai/pc7/realgame/`（`README.md`），可复现。
- 第四轮（代码 r2，11-17）：新增 D，撤台后第 2 tick（在空中、仍挂着钩）按 NBT 卸载再读回。读回后重新挂钩（`resumedInAir`），t=110 解锁（比 A 晚 1 tick，因为离甲板计数重新开始），开伞，落地伤害 0，有 LANDED 事件（R1 的回归已修）。A、B、C 结果与第三轮相同。
- **运行待验**：
  - VS 机身上出舱：机舱里站着不掉钩（`SHIP_GRACE`）、清拖拽加继承机速（S6 已证实需要这样做）、落在船甲板上；
  - 多人服务器里客户端的插值；
  - 停服时自动灯按红石重读；
  - 整合包整模组编译。

### PA-2 前置 P1：`hookAtDoor`（11-17，CREW 请求，用户同意由本会话做；分支 `feat/pc7-hook-at-door`，基线 integrate@a614559e3）
- 原因（PA-2 卡 §0，用户 11-17 选方案 A：伞兵在门口挂钩）：伞兵到门口才下 CREW 的载体，服务端看不见他脚下的 VS 甲板。用 `hook` 挂上后：
  - `ref.deck` 为空，`belowDeck` 为 0，静力绳永不解锁；
  - 掉到离钢索 32 格时摘钩，不开伞；
  - `onShipAt` 从没设过，`leaveAircraft` 不走。
- 加了 `NpcParachutes.hookAtDoor(mob, cable, sillLocal)`：
  - 条件、副作用同 `hook`，另外设三个字段：
    - `ref.deck = sillLocal`：门槛上的脚点，钢索那一帧的坐标——钢索在船上用船本地坐标，否则用世界坐标，与 `tickHooked` 一致；
    - `ref.onShipAt = 当前刻`；
    - `ref.airborne = 0`。
  - 玩家、门槛点为空或不是有限数时，返回 false，什么都不改。玩家走 PC-6，有自己的甲板记录。
  - `hook`、`tickHooked` 一字未改，之后全由 `tickHooked` 接手：出舱 → `leaveAircraft` → 离船 → 解锁 → 静力绳开伞。
- 测试 `tools/ai/test_pa2_hook_at_door.py` 11/11：
  - 纯规则（javac 跑真类）：从门外一格往下掉。门口挂钩的第 9 tick 解锁；普通挂钩永不解锁，第 28 tick 在 32 格处摘钩；
  - 源码检查：先拒绝再挂钩、三条记录、`hook` 和 `tickHooked` 与基线相同；
  - 变异 5/5；
  - `test_pc7_npc_parachute.py --quick --compile`：79/79，含 A11a 真 MC 1.20.1 + Forge 47.2.0 编译；
  - 在基线代码上跑：新检查 FAIL。
- 运行已验（11-18，容器真客户端加 VS，`tools/ai/pc7/realvs/`，用户经整合会话要求补录像）：
  - 场景：VS 静止木板机舱，离地 70 格。穿 T-5 的僵尸站在门槛上，调 `hookAtDoor`，再被放到门外一格。
  - 结果：第 9 tick 解锁，约 48 格后开伞，落地 LANDED，伤害 0。
  - 对照：用普通 `hook` 时一直不解锁，约 32 格处摘钩，不开伞，摔死。
  - 录像：`video/pc7-door-hookatdoor.mp4`（13.8 秒）、`video/pc7-door-control.mp4`（10.4 秒）。
- 运行待验：
  - 飞行中的机身（继承机速）；
  - CREW 载体交接的整条流程（PA-2 验收）。

### 俯冲出门照样解锁（11-18，`feat/pc7-dive-exit`；证据来自 PA-2）
- 问题：PA-2 实测（`feat/para-p2-jump` 的 `tools/ai/para/logs/pa2-jump-descend-dive-on-exit.txt`）发现，出门那一刻飞机开始俯冲：
  - 飞机比人掉得快，按船本地坐标他一直在门槛上方，`belowDeck` < 0.5，静力绳不解锁；
  - 飞机拉平时离地只剩 9 格才开伞，摔死。
- 修法：出门以后，"在门下多远"取两者中较大的——船本地坐标下低于门槛的量，和世界坐标下比出门时低了多少（新增纯函数 `NpcJumpRules.belowAfterExit`）。
  - 平飞时两者相等，结果不变；爬升时船本地那个更大，结果也不变；没出门时只看船本地，在机舱里跳一下不会解锁。
  - 落实方式：`NpcParachutes.deckAfterExit` 在主循环里先于 `tickHooked` 跑，把他的甲板高度在钢索坐标系里往上抬（只抬不降）。`StaticLineRef.exitY` 记下他出门后第一 tick 的世界高度，回到甲板就清掉。
  - `tickHooked` 一字未动，因为 PA-2 P1 的测试钉住了它。
- 已知副作用：俯冲出门时，解锁那一刻拉绳的门口点在门正上方，高出飞机已下降的那段距离，只影响画面。
- 测试 `tools/ai/test_pc7_dive_exit.py` 13/13：
  - 纯规则（javac 跑真类）：
    - 俯冲：旧规则在第 26 tick 摘钩，不开伞；新规则第 9 tick 解锁；
    - 平飞、爬升：解锁时刻和以前相同；
  - 源码检查，变异 6/6；
  - `test_pc7_npc_parachute.py`（78/78）、`test_pa2_hook_at_door.py`（11/11）原样通过；
  - 容器里用真 MC + Forge 编译通过（79/79）。
- 运行已验（容器真客户端 + VS，`tools/ai/pc7/realvs/` 的 `-Dpc7.dive=true`）：
  - 修复前：一直不解锁，摔死，受伤 51.8；
  - 修复后：第 9 tick 解锁，开伞，伤害 0。
  - 有录像。
- 没改：玩家路径（PC-6 `StaticLineHooks`）用的是同一条船本地规则，玩家俯冲出门理论上也会不开伞。那段代码被旧测试按原文钉着，另提。

### 空中失去静力绳时上保险（11-18，`fix/pc7-line-lost`；CREW 在 PA-3 实测发现，TK-019 7c）
- 问题：飞行中删掉飞机（K4），钢索随船消失。还挂在绳上的伞兵被 `tickHooked` 按"钢索没了"摘钩，伞包没上保险，于是无伞坠落 70 格。CREW 侧已加兜底：离绳、未上保险、不在伞下，连续 3 刻就 `pullNow`。是否在伞降侧根治，由本会话决定。
- 决定：在空中、人在飞机外失去静力绳时，按门口出舱上保险，相当于真人拉备份伞。之后照 `StaticLineFall` 规则：自由落体 50 格或接近地面时开伞。
  - "失去"指三种情况：钢索所在区块不在；钢索方块实体没了；钢索的船坞方块已经没有船。
  - "人在飞机外"指两种情况：已出门（`exited`）；或者脚下 `EXIT_CLEAR` 格内没东西——整架飞机没了，舱里挂着绳的人也算。
  - 以下情况照旧，由 `tickHooked` 摘钩或等待：站在甲板或地板上、在舱里跳起时脚下有地板、骑着东西、伞包不能开。
- 落实：
  - 纯规则 `NpcJumpRules.armsOnLostLine`。
  - `NpcParachutes.lineLostInAir` 在主循环里排在 `ticking → deckAfterExit → tickHooked` 那三行之前；上保险后跳过这三行。顺序是先 `forget`，再 `armAgain`，最后存 `PHASE_ARMED`。必须先 forget，否则 `tickHooked` 接着摘钩，会连保险一起清掉。
  - `tickHooked` 和被旧测试钉住的主循环三行，一字未动。
- 测试 `tools/ai/test_pc7_line_lost.py` 19/19：
  - 纯规则 8 种情形，javac 跑真类；
  - 源码检查，变异 7/7；
  - `test_pc7_npc_parachute`（--quick）、`test_pc7_dive_exit` 13/13、`test_pa2_hook_at_door` 11/11、`test_static_line_freefall` 原样通过。
- 编译通过：容器里用真 MC + Forge 编译伞降包，测试台 jar 编译成功。
- 运行已验（容器真客户端 + VS，`tools/ai/pc7/realvs/`）：
  - `-Dpc7.lost=true`：A 用 `hookAtDoor` 出门，C 用普通 `hook` 站在舱内两格处；A 出门 3 刻后删船。
    - 修复前：A、C 都离绳，不上保险，不开伞，摔死。
    - 修复后：A、C 都上保险，开伞，落地，活着。
  - `-Dpc7.cut=true`（反例）：C 站在舱内地板上挂着绳，拆掉钢索方块。修复后 C 只是离绳，没上保险，没开伞，仍站在地板上，活着。
  - 有录像。
- 没改：玩家路径（PC-6 `StaticLineHooks`）在钢索消失时仍只摘钩。玩家可以自己拉开伞包；要不要也改成自动上保险，由用户定。
  - 用户 11-18 决定不做："飞机在空中被删这个概率很小，其实不用考虑"。
- K4 实测（PA-3 接手会话，容器真 VS，30 m/s，11-18）：
  - 不会两边都开伞。删机时，门外挂在绳上的人先由 `lineLostInAir` 上保险；PA-3 的"离绳 3 刻 pullNow"只对既未挂钩、也未上保险的人计数，所以 0 次触发，每人只有一顶伞。
  - 开伞高度：k4low（门槛 43.6）出门 1.15 秒开伞，离地 24.7 格；k4（门槛 72.6）离地 30.3 / 31.9 格。伤害都是 0。
  - 决定（本会话，11-18）：维持现状，上保险后照 `StaticLineFall` 开伞，即 PC-6 r3 用户定的"自由落体 50 格，或提前进入安全高度就开"，不改成失去静力绳就立即开伞。理由三条：安全高度留有余量（PC-6 测试 F1：各下落速度下都比实际减速距离多 ≥ 7.6 格）；实测伤害为 0；用户说过空中删机概率很小。

### 伞在未编译区段被原版漏画：补画（11-18，`fix/chute-skip-draw`；CREW 的 PA-3 探针发现）
- 现象：CREW 的探针统计，伞在视野里 775 帧，有 31 帧因所在区段未编译被原版跳过。骑伞的伞兵由 CREW 的 `para.client.ParatrooperShipDraw` 补画，伞本身没人补。
- 根因：原版 `LevelRenderer.renderLevel` 只画所在区段已编译（或在建筑高度外）的实体。从没进过视野的天空区段，要进了视野几帧后才编译，伞在这几帧里不画。这一点核对过 1.20.1 的字节码。
- 修法：新增 `client.ParachuteSkippedDraw`。
  - 在 `AFTER_ENTITIES` 阶段，对分发器判"该画"、但原版因区段未编译而跳过的 `ParachuteEntity`，照原版的变换补画一次，用自有 buffer。
  - 判定和原版完全相同。区段在实体循环之前编译，到这个阶段之间不会再编译，所以不会画两次。
- 测试 `tools/ai/test_chute_skip_draw.py` 7/7（源码检查，变异 6/6）。
- 编译通过：容器里用真 MC + Forge 编译。
- 运行已验（容器真客户端，`tools/ai/pc7/realvs/` 的 `-Dpc7.skip2=true`）：一顶伞放在镜头从没看过的天空里，20 刻后镜头转向它。
  - 修复前：转向后 65 帧里有 3 帧伞没画。
  - 修复后：76 帧里原版跳过 4 帧，补画正好 4 帧。
- 运行待验：飞行中跟着飞机拍的视角，也就是 CREW 那 31 帧的场景，待 PA-3 下次录像时由探针再计一次。

## 7 风险与未知
- 【待证，Fable #3】VS 的 `ticksSinceStoodOnShip` 在 LevelTick END 时是否已经累加：已用 `SHIP_GRACE` 缓解。A11 日志打出 `onCableShip` 和 `dist`；游戏内检查"机舱里站 10 秒不掉钩"。
- 【待证】`pointVelocity` 的单位按每秒算（除以 20）；PA-0 的 S6 会测清拖拽与不清拖拽两种，数据回来再核。
- 服务端驱动的伞在客户端插值：`updateInterval(2)` 加 `lerp` 4 步，按理平滑，待真机看。
- 落在行驶中的船甲板上：`deckBelow` 能看见甲板，但甲板在动，伞落下的那一拍可能穿过薄甲板，待验。
- 区块卸载会让内存表丢条目，靠持久数据恢复。恢复时钢索可能还没加载（阶段 1 在地上会被清掉，在空中立即开伞）。
- 落地事件至多一次：卸载、`/kill`、`discard` 时 CREW 要靠超时或轮询。
- R18：PC-6 玩家路径本身还没实机验证，A11b 只覆盖 NPC 路径。
- 灯的自愈（代码 r2 R5）：关灯或停服时没有加载的灯，要等下次有人在那条钢索挂钩、或查询 `light()` 才纠正，在那之前看上去仍是绿的。
- `leftAircraft` 靠脚下 3 格内有没有甲板来判断，门下面紧贴着机腹或尾翼时可能晚判，这时退回到解锁时再离机。待 VS 实测。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
### Fable 卡 r1：修后可做；13 条全部并入
| # | 要点 | 并入 |
|---|---|---|
| 1 | 单机里客户端线程改服务端钩表 | §3.1 三个处理器先判 `ServerLevel`；A3、A10 |
| 2 | 交付可能从未编译 | 准入改为必须能在容器编译；A11a 必做 |
| 3 | 机舱里 NPC 被误摘钩（待证） | `SHIP_GRACE`；§7；游戏内"站 10 秒" |
| 4 | 落地事件至多一次、无乘客、死了的乘客 | §3.1 事件条；`mobFlying` 判死；A4、A5 |
| 5 | NPC 所在区块可能未加载或不 tick 实体 | 驱动跳过；A3、A10 |
| 6 | 灯缓存跨维度、值类型、先 live | `StaticLineLights`；A6 |
| 7 | `hook` 无前置校验、掉钩静默 | 返回 boolean，掉钩靠轮询；A3 |
| 8 | 验收漏的反例和变异 | A3、A4、A8、A10 补齐 |
| 9 | 漏列的旧钉子 | §2.3 补齐 |
| 10 | NPC 落地留下侧滚条目 | `lastRiderPlayer`；A4 |
| 11 | 骑乘偏移描述不精确 | §2.1 改掉；`hasPassenger` |
| 12 | A11 场景细节 | 带 AI 的僵尸戴头盔，撤方块出台 |
| 13 | 交接未登记 | 卡头"交接"：请整合会话代为登记 |

### Fable 代码 r1（70e918d7a）：修后合；10 条处理如下
| # | 要点 | 处理 |
|---|---|---|
| 1 | 重启后灯一直绿 | 停服时先按红石重读再清空；`findLights` 扫到即自愈；按钢索记账（§3.5） |
| 2 | `greenLight(false)` 可能关不掉 | `JumpLightBook` 按钢索记账，关的就是点亮过的那些；`refresh` 无条件调用（§3.5） |
| 3 | 补钩偏离了卡 | 采纳为修订（§3.5），申请认可 |
| 4 | `pull` 后钩残留 | 改用 `forget` |
| 5 | 开伞被拒后不重试 | 放回 `ARMED`，下一 tick 再试 |
| 6 | 初期可能穿过薄甲板 | `deckBelow` 加上 `sink0` |
| 7 | 机速可能叠加两次或叠晚了 | 加 `EXIT_WINDOW = 20`；待 S6 核实 |
| 8 | 读档时可能在机舱里开伞 | `resume` 加 `nearCable`（§3.5）；真游戏 C 已验 |
| 9 | 摔死时事件里的 `jumper` 是死的 | 注释写明 |
| 10 | §5、§6 未填 | 已填 |
| 测试 | 胶水代码只做文本检查；变异不全 | 灯的记账抽成纯类 `JumpLightBook` 用真类测；变异补到 40 个（refresh 不取或、join / death 不判端、`pull` 不清持久数据、`pull` 留钩、`hook` 漏一项校验、去掉 `deckBelow`、`mobFlown` 不判 FLYING、记账错误、不重试、机速不限窗口、机舱内开伞、不自愈、射线不加下沉） |

### Fable 代码 r2（d72a78c70）：修后合；§3.5 认可
| # | 要点 | 处理 |
|---|---|---|
| R1 | 出舱头几拍卸载再读回：重新挂钩但甲板未知，永不解锁，摔死 | `resumedInAir` + `NpcJumpRules.belowDeck`（真类测试，加变异）；真游戏第四轮 D 已验 |
| R2 | 开伞被拒时每 tick 重试 | 每 `PULL_RETRY = 5` tick 一次 |
| R3 | `refresh` 读红石可能加载相邻区块 | 六个邻居有一个没加载就跳过 |
| R4 | 玩家路径扫灯时会纠正无红石的绿灯 | 写进游戏内检查项 |
| R5 | 没加载的灯要等下次被扫才自愈 | 写进 §7 |
| S6 | （CREW 数据，不是审查条目）离机提前到离开飞机那一拍 | `leftAircraft` + `exited`（§3.5），请一并复审 |

### Fable 代码 r3（b04a4ed1e）：通过，可合
- R1–R3 和提前离机都认可。
- N1（低）：`exited` 站回甲板时复位。已按审查者给的修法补上，加了一个变异；`leftAircraft` 改为传入真实的 `onGround` 和 `onShip`（审查提到的测试缺口）。
- 交给整合的游戏内检查项另加三条：
  - VS 运输机上出舱，越过门口当拍就脱离机身，不贴门外下滑；门下紧贴机腹的机型另看一次；
  - 出舱途中存档退出再读回，接着解锁、开伞；
  - 停服重启后，空投区点过的灯回到按红石显示。

### PL-021 审查（第 9 段）落在本卡的条目
- R11 → §3.3 持久数据、`resume`、`deckBelow`；
- R13 → `JumpLightAuto` 和 `greenLight`；
- R15 → ARM 时 `clearShipDrag` 并按出舱速度起跳；
- R16 → §3.4（CREW）；
- R18 → §3.4、§7。
