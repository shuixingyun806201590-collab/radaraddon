# PC-7 NPC 伞降接口：PC-6 的静态拉绳、自动开伞、伞下降落对生物成立

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡）
- 来源：策划卡 PL-021（`feat/para-p0-plan`@66433e0e3 的 `docs/ai/plans/PL-021-paratrooper-npc-20261117.md`）§3 拆卡 PC-7；用户 11-17 在本会话确认 PC-7 由本会话做。接口清单与 CREW 会话（`session_01AcTM7PVjPjDZbNL42FkLrE`）11-17 往来商定。
- 执行：Claude Opus 5.5（CR-1，`session_01AcTM7PBK7ujiyuffYrC6zX`）；允许替代：无
- 准入：能推送 GitHub。本机没有 `libs/`，不能整模组 compileJava，编译交整合；运行验证见 §4 A11
- 审查：Fable（审卡 + 审代码）；不是执行会话
- 基线：`origin/integrate-20261014`@85aef2a71 ｜ 分支名：`feat/pc7-npc-parachute`
- 部署：本卡不部署；合并整合线后由整合会话打包
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)。有关的是 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（容器里跑真游戏，用于 A11）；其余无。PC-6 卡 [2026-11-14-pc6-t5-static-line](2026-11-14-pc6-t5-static-line.md) 的不变量见 §2.4。
- 不许碰：
  - 玩家路径的现有方法体（§2.3 列出的被旧测试按原文钉住的方法），只能在旁边加分支或加行，不能改钉住的文本；
  - 旧测试断言；
  - `StaticLineMath` 的阈值；
  - Registry ID、存档键（`ParachuteEntity` 的 `Color/State/Kind/Age`）、`radaraddon:parachute` 通道。
  - CREW 的文件：伞兵实体、运兵座、寻路、空投区、跳伞队列、`/radar_para`。

## 1 目标与玩家可见结果
伞兵 NPC（PathfinderMob，胸甲栏穿 T-5 背包）和玩家走同一套伞降流程：
1. CREW 的队列把它挂到机舱钢索上，NPC 走出舱门。
2. 拉绳拉直后背包解锁（拉绳和包盖留在门外），NPC 自由落体。
3. 落下约 50 格，或离地太近时，背包自动打开。
4. NPC 吊在圆伞下（悬挂姿势、背包、伞绳都画出来），慢慢落下。
5. 落地后伞塌，NPC 下伞；硬着陆照常掉血。
6. CREW 收到落地事件，接管集合。

玩家的伞降行为一点不变。

## 2 已证事实（integrate@85aef2a71，文件:行号）
### 2.1 只认玩家、会直接卡住 NPC 的地方
- `parachute/ParachuteEntity.java`
  - `:265`：`serverFlying()` 里乘客不是玩家，就弹下乘客、`setState(CUT)`。NPC 一坐上伞，下一 tick 就算割伞。
  - `:180`：只有存在控制乘客时才 `fly()`；`:409` `getControllingPassenger()` 只返回玩家。NPC 坐着，服务端既不飞也不插值，伞停在空中。
  - `:299-300`：下沉速度和静止计数只从 `MoverType.PLAYER` 的移动里取（玩家的客户端在飞伞）。服务端自己飞时这两样是空的，落地伤害算不出来。
  - `:307`：`land(Player)`。
  - `:115`：`deploy(Level, Player, …)`。
  - `:437`：`positionRider` 用 `getPassengersRidingOffset()=0.35` 加乘客的 `getMyRidingOffset()`。玩家是 -0.35，正好脚在伞的位置；一般生物是 0，会高出 0.35。
- `parachute/StaticLineHooks.java`
  - `:78` `hook(ServerPlayer…)`、`:87` `unhook(ServerPlayer…)`、`:116` `tick(ServerPlayer)`、`:193` `tickFall(ServerPlayer)`，状态表 `HOOKED` / `ARMED` 按 UUID 存。
  - `:72` `hookedTo` 只查 `HOOKED`。钢索方块实体每 tick 用它丢掉"服务端不记得"的钩（`StaticLineCableBlockEntity.serverTick` 里 `StaticLineHooks.hookedTo(id, level.dimension(), pos)`）。所以 NPC 的钩必须让 `hookedTo` 认得，否则下一 tick 被丢。
- `parachute/StaticLineEvents.java:21-22`：只在 `PlayerTickEvent` 里驱动；登出、死亡、换维度只处理 `ServerPlayer`。
- `parachute/ParachutePacks.java`：`:19` `worn(Player)`、`:31` `pull(ServerPlayer, auto)`（用到玩家的物品冷却）。
- `parachute/ParachuteItem.java:44`：`canDeploy(Player)` 用到 `getAbilities()`。
- `client/StaticLineCableRenderer.java`：`:65` 用 `getPlayerByUUID` 找被钩的人；`:136` `packTop(Player…)`。挂着的 NPC 画不出拉绳。
- `client/T5PackLayer.java:21`：固定为 `RenderLayer<AbstractClientPlayer, PlayerModel<…>>`。

### 2.2 已经对生物成立的
- 悬挂姿势：`mixin/client/MixinHumanoidModelParachute` 打在 `HumanoidModel.setupAnim` 的 TAIL，`ParachutePose.apply(model, LivingEntity, …)`。任何调用了 `HumanoidModel.setupAnim` 的人形模型都会生效；挂钩时的"门口姿势"也是（`StaticLineClient.hooked(UUID)`）。
- 背包模型：`T5PackModel.pose(HumanoidModel<?>…)` 只复制 body / 腿。
- 钢索同步：`Hooks` 列表按 UUID（`StaticLineCableBlockEntity:176`），只同步、不存盘；拉绳尾迹 `hookToTrail(UUID…)` 也只认 UUID。
- 落地：`ParachuteMath.landingDamage`（纯）；`onGroundProbe()`；`VsPhysics.entityShip(Entity)` 对任何实体可用。
- 伞实体：`clientTrackingRange(10).updateInterval(2)`，客户端有 `lerpTo`（4 步）。服务端驱动时其他客户端照样插值。
- 下伞保护 `ParachuteEvents.onMount` 只拦按住潜行的玩家。生物自己 `stopRiding` 会直接下伞，伞判为割伞。

### 2.3 旧测试按原文钉住的玩家路径（只能加，不能改）
- `test_parachute.py` 16–17：
  - `tick` 里 `if (isControlledByLocalInstance() && getControllingPassenger() != null) {\n\t\t\t\tfly();`；
  - `isControlledByLocalInstance` 的返回式；
  - `serverFlying` 里的 `land((Player) rider);`、`setState(CUT);`、下沉三连；
  - `move` 里的 `type == MoverType.PLAYER && !level().isClientSide()`；
  - `land(Player rider)` 方法体的顺序与内容。
- `test_t5_static_line.py` A9 / 变异：
  - `tick(ServerPlayer p)` 方法体；`unhook(` 的第一个重载里有 `cable.removeHook(p.getUUID())`；
  - `pull(` 方法体；`hookedTo` 的调用；
  - 第一个 `public static void tick(` 里有 `isLiveMinecraftLevel`；
  - 变异锚点必须唯一：`belowDeck, ParachuteItem.canDeploy(p), onCableShip)`、`getChunkNow(ref.cable…` 那一行、`\t\t\tsetState(CUT);\n\t\t\tcoolCutPack();`、` || player.getCooldowns().isOnCooldown(item)` 等；
  - `new T5PackLayer(r, e.getEntityModels())`；
  - 钢索方块实体源码里不能出现 `saveAdditional` / `setChanged` / `deck`。
- `test_static_line_freefall.py` F4：
  - `tick(ServerPlayer p)` / `tickFall(ServerPlayer p)` 方法体；
  - `StaticLineEvents` 里 `StaticLineHooks.disarm(p);` **恰好 3 次**；
  - 变异锚点 `\t\t\tARMED.put(p.getUUID(), new StaticLineFall(level.dimension(), p.getY()));` 唯一。

结论：玩家路径一字不动。NPC 走自己的胶水代码，判定调用同一组纯函数（`StaticLineMath`），由新的纯类 `NpcJumpRules` 按玩家路径的顺序组合，这样有真实生产类可测。

### 2.4 PC-6 不变量（抄自 PC-6 卡）
- 先 `isLiveMinecraftLevel()`；
- 只读已加载区块，钢索区块用 `getChunkNow`，不加载；
- VS 只经 `VsPhysics`；
- 钢索的"世界"是它自己的坐标系（船上是船坞坐标，用 `VsPhysics.pointToLocal`）；
- 顶层类；
- 不吞异常；
- 静态状态在停服时清空；
- 不新增网络包。

## 3 设计（定死）
### 3.1 新增类（都在 `com.yourname.radaraddon.parachute`，顶层类）
- **`NpcJumpRules`**（纯，无 import）：把 NPC 每 tick 的判定按玩家路径的顺序组合起来。
  ```java
  public static final int KEEP = 0, UNHOOK = 1, ARM = 2;
  /** 挂着：背包没穿或在骑乘 → UNHOOK；StaticLineMath.unhooks → UNHOOK；StaticLineMath.opens → ARM；否则 KEEP */
  public static int hooked(boolean packWorn, boolean riding, double dist, boolean onGround, int airborne, double belowDeck,
                           boolean canDeploy, boolean onCableShip)
  public static final int FALL = 0, DISARM = 1, OPEN = 2;
  /** 已解锁：换了维度、骑乘、着地、在水或岩浆里、背包没穿 → DISARM；StaticLineMath.opensFree → OPEN；否则 FALL */
  public static int falling(boolean sameDim, boolean riding, boolean onGround, boolean inFluid, boolean packWorn,
                            double drop, double groundBelow, double speed, boolean canDeploy)
  ```
- **`NpcParachutes`**（服务端门面，`@Mod.EventBusSubscriber`）：给 CREW 调用。
  - `hook(LivingEntity, StaticLineCableBlockEntity)`：玩家转给 `StaticLineHooks.hook((ServerPlayer) e, …)`；生物先摘掉旧钩，记入 `HOOKED`（UUID → `StaticLineRef`），`cable.addHook(uuid, entityId)`。
  - `unhook(LivingEntity)`，以及 `hooked(LivingEntity)` / `armed(LivingEntity)`：玩家同样转给 `StaticLineHooks`。
  - `pull(LivingEntity)`：现在就开伞。条件是穿着背包且 `ParachuteItem.canDeploy(LivingEntity)`；生物没有物品冷却；背包耗 1 点耐久；返回伞或 null。玩家转给 `ParachutePacks.pull`。
  - `static boolean hookedTo(UUID, dim, BlockPos)`：给 `StaticLineHooks.hookedTo` 一起查。
  - `static void clear()`。
  - 驱动 `onLevelTick(LevelTickEvent)`：服务端、Phase.END。只处理 `ref.dim == level.dimension()` 的条目，遍历键的快照。
    - `level.getEntity(uuid)` 不是活着的 `LivingEntity` 时丢掉条目（钢索已加载就同步摘钩）。
    - 否则先跑 `tickHooked(mob, ref, level)`，再跑 `tickFall(mob, f, level)`。
  - `tickHooked`：照 `StaticLineHooks.tick` 的顺序。
    1. 先 `isLiveMinecraftLevel`。
    2. 钢索区块用 `getChunkNow`，没加载就等，超过 `UNLOADED_MAX` 放手。
    3. 钢索方块实体不在、或已经没有这个钩，就丢掉条目。
    4. 定位钢索所在的船；脚的位置换到钢索坐标系；`snapPoint`；量距离；`onCableShip`；甲板和离甲板 tick 数。
    5. `NpcJumpRules.hooked(...)`：
       - `UNHOOK`：摘钩，不发消息。
       - `ARM`：从 `HOOKED` 移除，`hookToTrail(…, false)`，记入 `ARMED`（`StaticLineFall`）。
    6. 不发口令。
  - `tickFall`：速度取自上一 tick 的高度，`groundBelow` 沿自己这一列往下找。然后按 `NpcJumpRules.falling(...)`：
    - `DISARM`：移除；
    - `OPEN`：移除，再 `pull(mob)`。
    - 不显示倒数。
  - 清理：
    - `EntityLeaveLevelEvent`（卸载、移除、换维度都会触发），非玩家 → `unhook` + `disarm`；
    - `LivingDeathEvent`，非玩家 → 同上；
    - `ServerStoppingEvent` → `clear()`。
  - `NpcParachutes` 自己的方法里都用变量名 `mob`。`StaticLineEvents` 不改，`disarm(p);` 仍然是 3 次。
- **`ParachuteLandEvent extends net.minecraftforge.eventbus.api.Event`**：不可取消，写法照 `combat/ShipLostEvent`（公开 final 字段加带参构造）。
  - 字段：`@Nullable LivingEntity jumper`、`UUID jumperId`、`ParachuteEntity chute`、`byte outcome`（`ParachuteEntity.LANDED` / `CUT`）、`float damage`、`Vec3 at`。
  - 只在服务端发，玩家和生物都发，每顶伞只发一次（伞上加一个 `ended` 标志）。

### 3.2 修改（玩家路径的钉住文本不动，只加）
- `ParachuteEntity`
  - `deploy(Level, Player, …)` 的参数类型改成 `LivingEntity`，方法体不变。调用处传的都是 `Player`，可以照常编译。
  - 新增 `@Nullable LivingEntity mobRider()`：第一个乘客如果是 `LivingEntity` 且不是 `Player` 就返回它。
  - `tick`：在钉住的 `if … fly();` 和 `else if (level().isClientSide())` 之间插入 `} else if (!level().isClientSide() && mobRider() != null) {\n\t\t\t\tfly();`。服务端自己飞；没有输入，所以前后左右都是 0；起飞速度取 `deploy` 时设的生物速度。
  - `move`：条件写成 `if (type == MoverType.PLAYER && !level().isClientSide() || mobFlown(type)) {`。`mobFlown` 指：服务端、`MoverType.SELF`、正在飞、有生物乘客。
  - `serverFlying`：在 `if (!(rider instanceof Player)) {` 里面最前面加 `if (rider instanceof LivingEntity mob) { mobFlying(mob); return; }`，后面的割伞代码一字不动；割伞之后补一行发 CUT 事件。
  - 新增 `mobFlying(LivingEntity)`：记下 `serverRider`；条件与玩家相同（`age > 2` 且 着地探测 / 静止 / 水 / 岩浆）→ `land(LivingEntity)`。
  - 新增重载 `private void land(LivingEntity rider)`：内容同 `land(Player)`（先 LANDED 再弹下乘客、重置摔落、按下沉算伤害、音效），最后发 LANDED 事件。`land(Player)` 末尾也加一行发事件。
  - `positionRider`：`super` 之后，乘客不是 `Player` 时把它放到伞的位置（`move.accept(passenger, getX(), getY(), getZ())`），和玩家一样脚在伞的位置。
- `ParachuteItem`：新增重载 `public static boolean canDeploy(LivingEntity e)`。玩家转给 `canDeploy(Player)`；其他：不在地上、不在骑乘、不在水或岩浆里、不在鞘翅飞行、不是旁观者。用变量名 `e`，不和锚点重复。
- `ParachutePacks.worn(Player)` 的参数改成 `LivingEntity`（读胸甲栏）。客户端背包层和服务端共用。
- `StaticLineHooks`
  - `hookedTo` 末尾加 `|| NpcParachutes.hookedTo(id, dim, pos)`。
  - 新增 `public static int light(ServerLevel level, BlockPos cable)`，返回 `StaticLineMath.LIGHT_NONE / RED / GREEN`：
    - 灯的位置按钢索缓存，`LIGHT_RESCAN` tick 重扫一次（`findLights`）；
    - 灯的状态每次都现读，只读已加载的；
    - 缓存表停服时清空；超过 `4 × LIGHT_RESCAN` 没人问的条目顺手删掉。
  - 读灯的循环抽成 `static int readLights(ServerLevel, List<BlockPos>)`，`commands()` 和 `light()` 共用（`level.isLoaded(lp)` 留在这里面）。
- `StaticLineHook` 新增字段 `int entity`（玩家为 -1）。
  - `StaticLineCableBlockEntity`：新增 `addHook(UUID, int entity)`，原来的 `addHook(UUID)` 转调它并传 -1。
  - 同步标签每个钩写一个 `"E"`（只写 ≥0 的）；只同步、不存盘，不出现 `saveAdditional` / `setChanged` / `deck` 字样。
- 客户端
  - `StaticLineCableRenderer`：`entity ≥ 0` 时用 `level.getEntity(id)`，并核对 UUID、确认是 `LivingEntity`；否则仍用 `getPlayerByUUID`。`packTop` 的参数改成 `LivingEntity`。
  - 新增 `client/T5PackHumanoidLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M>`，渲染逻辑从 `T5PackLayer` 搬过来。
  - `T5PackLayer` 改为 `extends T5PackHumanoidLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>`，构造签名不变，所以 `new T5PackLayer(r, e.getEntityModels())` 不变。
  - CREW 在伞兵渲染器里 `addLayer(new T5PackHumanoidLayer<>(this, ctx.getModelSet()))`。

### 3.3 存档 / 网络
- 不新增网络包，不改通道，不改实体存档键，不改 Registry。
- 钢索同步标签多一个 `"E"`。只同步不存盘；旧客户端读不到就当 -1。
- NPC 的钩和解锁状态只在内存里：停服、实体卸载后清掉，重启后要重新挂钩（CREW 已同意）。

### 3.4 明确不做
- NPC 在伞下转向、着陆侧滚、割伞、备份伞；
- 沿钢索走到门口（CREW）、空投区和队列（CREW）；
- 改 PC-6 的阈值（`LINE`、`AIRBORNE`、`BELOW_DECK`、`FREEFALL`、`safeHeight`）。PA-0 的 S6 实测离机速度和位置后，如果 NPC 需要不同阈值，另开修订，加 NPC 专用常量，不动玩家的。

## 4 验收（不许删改；要改先在卡上申请）
新测试 `tools/ai/test_pc7_npc_parachute.py`。纯类通过 javac 测试工具跑真类；胶水代码用源码检查加变异。
- **A1** `NpcJumpRules.hooked`：真类逐条
  - 背包没穿或在骑乘 → UNHOOK；
  - 甲板上走动（距离 ≤ `LINE`）→ KEEP；
  - 离钢索超过 `FAR` → UNHOOK；
  - 在别的地面上、超过 `LINE` → UNHOOK；
  - 在钢索所在的船上，距离再远也不按距离摘；
  - 出舱：离甲板 4 tick、低于甲板 0.5 以上、超过 `LINE`、能开伞 → ARM；
  - 不能开伞 → KEEP（不 ARM）。
  - 和同样输入下 `StaticLineMath.unhooks / opens` 的组合逐条一致。
- **A2** `NpcJumpRules.falling`：真类逐条
  - 换维度、骑乘、着地、在液体里、背包没穿 → DISARM；
  - 落下 50 → OPEN；
  - 高空、下落快、离地 < `safeHeight` → OPEN；
  - 落 20 格、离地很远 → FALL；
  - 不能开伞 → 不 OPEN；
  - 速度或高度是 NaN → 不 OPEN。
- **A3** `NpcParachutes` 源码：
  - 驱动是 LevelTickEvent 的 END、服务端；只看本维度的条目，遍历快照；
  - 先 `isLiveMinecraftLevel`；钢索区块用 `getChunkNow`，不加载；
  - 量距离用 `VsPhysics.pointToLocal`；判定只经 `NpcJumpRules`；
  - ARM 时把拉绳留在门外（`hookToTrail(…, false)`）、记入 `ARMED`；OPEN 时调用 `pull`；
  - 离开世界、死亡时摘钩并解除；停服清空；
  - 不发任何消息；玩家全部转给原来的 API。
- **A4** `ParachuteEntity` 源码：
  - NPC 乘客走 `mobFlying`，不走割伞；服务端调用 `fly()`；
  - `mobFlown` 记录下沉；`land(LivingEntity)` 的顺序与玩家的相同；
  - `positionRider` 把非玩家乘客放到伞的位置；
  - LANDED / CUT 事件每顶伞一次。
- **A5** `ParachuteLandEvent`：
  - 顶层类、不可取消、字段齐全；
  - 只在服务端发；`land(Player)`、`land(LivingEntity)` 和割伞三处都发，且有 `ended` 保护。
- **A6** `StaticLineHooks.light`：
  - 灯的位置按 `LIGHT_RESCAN` 缓存；状态每次现读、只读已加载的；
  - `commands()` 和它共用 `readLights`；停服清缓存；
  - 有绿灯算绿、只有红灯算红、没有灯算 NONE。用纯函数或方块状态替身测这三种情况。
- **A7** 钢索：
  - `hookedTo` 也认 NPC 的钩（否则下一 tick 被丢）；
  - 同步标签有 `"E"`，只同步；
  - 渲染器能按实体 id 找到挂钩的生物，并核对 UUID。
- **A8** 客户端：
  - `T5PackHumanoidLayer` 是泛型的；`T5PackLayer` 是它的子类、构造签名不变；
  - `ParachutePacks.worn(LivingEntity)`；悬挂姿势的 mixin 不改。
- **A9** 旧测试一字不改、全部通过：`test_parachute.py`、`test_t5_static_line.py`、`test_static_line_freefall.py`，以及 `test_t5_static_line` 里 OLD 列表的其余测试。交付时贴出各自的通过数。
- **A10** 回归：新测试在基线 85aef2a71 上失败（缺 `NpcJumpRules`，`serverFlying` 对 NPC 割伞），交付时贴输出；每类关键改动都配变异，并全部抓到：
  - NPC 乘客仍割伞；
  - 服务端不飞；
  - `hookedTo` 不认 NPC；
  - 不先查 live；
  - 加载钢索区块；
  - 事件发两次；
  - `positionRider` 不调整；
  - ARM 时直接开伞。
- **A11** 运行：尽量按 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md) 在容器真游戏里跑一个不带船的场景：
  - 高台上一段钢索，一个原版人形生物（例如穿上 T-5 的僵尸，或测试模组里的 PathfinderMob）挂钩后走出高台；
  - 日志逐 tick 出现 ARM → 落 50 格 OPEN → 伞下降 → LANDED 事件（带伤害和落点），截图里能看到伞、背包和悬挂姿势。
  - 搭不起来就照实写"运行待验"，并写明卡在哪一步。
- 游戏内检查项（交整合）：
  - `/radar_para` 的伞兵（CREW）在 VS 运输机上挂钩出舱，自动开伞、落地、集合；
  - 玩家同机伞降不受影响；
  - 多人服务器里其他玩家看到 NPC 的伞平滑下降。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：本机做不到整模组编译；改动的类做 javac 语法检查（ParseOnly）；纯类真编译
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增的静态状态（NPC 的 `HOOKED` / `ARMED`、灯缓存）停服时清理
- [ ] 协议 / 存档键 / 注册 ID：未改（钢索同步标签加 `"E"`，只同步）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反 §2.4 的不变量

## 6 结果（执行者填）

## 7 风险与未知
- 服务端驱动的伞在客户端插值：`updateInterval(2)` 加 `lerpTo` 4 步，按理平滑；待真机看。
- VS 机身上出舱：NPC 的 `onGround()` 和船上的甲板接触是服务端算的（玩家是客户端），出舱判定可能比玩家早或晚几 tick。等 PA-0 S6 实测再定是否加 NPC 专用阈值（§3.4）。
- 落到行驶中的船甲板上：服务端 `move(SELF)` 走 VS 的实体碰撞，`onGround` 应该成立；待验。
- `EntityLeaveLevelEvent` 也会在区块卸载时触发：伞兵在卸载区块里会掉钩。重启或卸载后需要重新挂钩，CREW 已同意。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
