# CVBG-RAIL-1 滑轨：把 VS 船"装"上地面滑轨变成 Create 结构，在轨上有重力/驱动/推撞，可随时或滑出尽头变回 VS 船

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（§2.1 已取证；交 Fable 审卡）
- 来源：策划卡 [PL-017](../plans/PL-017-cvbg-transition-carrier-group-20261112.md) P1 的第一个切片；用户 11-12 直接指定"目前先做一个东西：滑轨方块"（原话见第 1 段）
- 执行：Claude Opus 5.5 / 高（CVBG 会话 session_01AcTM7N5CF8tNpLYrLo5bzp）；允许替代：无
- 准入：能推送 GitHub；能跑 javac 离线测试；能用 mapped Forge/Create/VS jar 做本卡文件的类型检查（`scratchpad/mcenv/check.sh`，做不到须在第 6 段写明并降级为"仅替身编译"）
- 审查：审卡 + 审代码均为 Claude Fable 5.2 / 最高（独立子会话）；专责验收：无
- 构建负责人：Grok 4.6（`reobfJar --offline` + sealCores，整合后）；本会话不构建游戏 jar、不部署
- 基线：`integrate-20261014@bf416f07`（+ `feat/cvbg-p0-cards@72e79b4c` 两张卡，仅文档）｜分支名：`feat/cvbg-p1-rail1`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-016](../../../工作经验/tech/TK-016-vs-contraption-transition.md)（全部不变量适用）、[TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)、[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)
- 不许碰：钉哈希 5 类（`vs2/CraneLoadRegistry`、`CraneLoadLink`、`CraneLoadStep`、`VsCraneLoadInducer`、`VsDeckInducer`）；`FullShipIO`、`VS2ShipOps` 现有方法（只许新增，不改旧方法行为）；`RadarAddonNetwork` 主通道；已有 Registry ID / NBT 键 / SavedData；`crane/rig/*`（只读复用，不改）

## 1 目标与玩家可见结果
用户 11-12 原话："目前先做一个东西 也就是滑轨方块 差不多就是vs实体下方和地面上各有滑轨方块 玩家可以点击vs实体上的滑轨方块 然后把vs实体"安装到"目标滑轨方块上 也就是把vs结构变成机械动力结构 且这个结构还带有一定的物理效果"。
用户 11-12 选择：物理 = **重力下滑+摩擦、机械动力驱动、可被推/撞停**；变回 VS 船 = **滑出尽头自动变回 + 随时点击变回（两种都要）**；安装 = **必须先把船开到轨道旁**（距离限制内）再平滑落轨。

进游戏：
1. 在船底放一个"滑轨"方块，在地面铺一排"滑轨"（可以带台阶做坡）。
2. 把船开到轨道旁（≤8 格）停稳；空手右键船上的滑轨 → 提示"已选中"；30 s 内空手右键地面一条滑轨 → 船约 1 s 平滑移动、摆正、落到轨上，变成一个 Create 结构（船从 VS 消失，方块、箱子物品、朝向一个不少）。
3. 坡轨上它顺坡滑、平轨上慢慢停；轨道里有"滑轨驱动座"接传动轴 → 按转速开、0 转速刹住；玩家能推动轻的、推不动重的；撞到方块会"咣"地停下。
4. 空手右键结构上的滑轨 → 原地变回 VS 船（继承当时速度）；滑出没设车挡的轨道尽头 → 自动变回 VS 船（如下水）。设了车挡的尽头 → 撞停不变。

## 2 已证事实（文件:行号）
（行号按 `bf416f07`；✓ = 本卡作者打开源码核对）
- 自有结构实体先例：`CranePartEntity`（四元数姿态，`applyRotation/reverseRotation/applyLocalTransforms/getRotationState` 全用同一四元数；忽略原版移动包；`snapPose` 同写上一刻）✓`R/crane/rig/CranePartEntity.java:39-398`；`CranePartContraption.fillFromWorld` 直接吃船坞坐标、先设 `bounds=AABB(ZERO)`、`rotationBounds` 外包任意朝向 ✓`R/crane/rig/CranePartContraption.java:92-139`；注册：`RadarAddonMod.java:877`（实体）、`RadarAddonContraptionTypes.java:35`（结构类型）、`ClientSetup.java:168`（渲染器）。
- 四元数工具 `CraneRigMath`（`axisAngle/mul/conjugate/normalize/slerp/rotate/unrotate/createAngles/singleAxisQuarter`）✓`R/crane/rig/CraneRigMath.java:24-301`；客户端跟服务端进度 `CraneRigFollow`（`DELAY_TICKS=4`、`CATCH_UP=2.0`、`CAP_TICKS=40`、`BIAS=0.95`）✓`R/crane/rig/CraneRigFollow.java:24-38`。
- 传动读速：`CraneBaseFaces.rpm(level, pos, face)` 读贴面传动轴转速 ✓`R/crane/rig/CraneBaseFaces.java:83`；速度换算按 Create 活塞 20/512 格/s/RPM、上限 8 ✓`R/crane/rig/CraneRigDrive.java:8`（文档）。
- 重轨先例 `CraneRailBlock`（AXIS、实形 12 px 床 + 轨、`PushReaction.BLOCK` 防被 Create 搬走、`noOcclusion`）✓`R/crane/rig/CraneRailBlock.java`。
- 船与世界：`VsPhysics.shipAt/shipId/inertiaMass/rotation/worldPos/localBounds/linearVelocity/angularVelocity/clearShipDrag/isStaticHeld/wake/applyDeltaV` ✓`R/vs2/VsPhysics.java:47-475`；`VS2ShipOps.deleteShipConfirmed(level, ship, reason)`（删不掉就不能另生一份）✓`R/vs2/VS2ShipOps.java:124`；`deleteShip` 触发 `ShipDamageEvents.lost` 与 `InsuranceHooks.onModDeleted` ✓`:66-109`；`ShipLostReason{UNKNOWN,DISCARDED,DELETED_BY_SHIPYARD,SUNK}`，战役按 `DISCARDED|DELETED_BY_SHIPYARD` 视为非击沉 ✓`R/combat/ShipLostReason.java:4-8`、`R/campaign/CampaignEvents.java:39`；`teleportKinematic(level, ship, pos, rot, vel)` 一次写位姿+速度 ✓`R/vs2/VS2ShipOps.java:394`。
- 入库事务先例（本卡照抄其守卫顺序）：`deleteReady` 先拒 → `snapshotItemEntities` → `ShipYardCaptureGuard.begin` → 捕获 → `deleteShipConfirmed`，删不掉"原船保留、不入库" → `removeNewItemEntities` ✓`R/shipyard/ShipYardOps.java:660-689`。
- 身份/占用判定入口：`ShipYardSavedData.worldClaims / insuredLive`（按船号）✓`R/shipyard/ShipYardSavedData.java:24,41`；`ShipYardOps.isAiOrSystemShip` ✓`:297`；`AiCombatMass.isTaovAi(shipId)` ✓`R/munitions/AiCombatMass.java:447`；`VsPhysics.isStaticHeld` ✓`R/vs2/VsPhysics.java:273`；`CampaignShell.isShell`、`CampaignGroundTanks.byShip` ✓；`BlueprintControlCraft.discoverCompanionShipIds` ✓`R/blueprint/BlueprintControlCraft.java:293`；`BlueprintShipEntities.belongsToShip` ✓`R/blueprint/BlueprintShipEntities.java:873`。
- 读世界：`LoadedBlocks.chunkLoaded/state`、`ExistingBlockEntities.get` ✓`R/world/LoadedBlocks.java:48-104`。
- 反例（不得照抄）：僚机 `placeBackOnShip` 吞 `addBlocksToWorld` 异常后照样 `discard`、`dest.getChunk` 同步加载 ✓`R/wingman/LoyalWingmanLaunch.java:229,247-257`。
- 外部 API：见 §2.1（已取证）。

### 2.1 外部 API 取证（11-12，CFR 0.152 反编译 + javap；jar：Create `create-1.20.1:0.5.1.j-55`（modmaven.dev，fg.deobf 官方映射）、VS `valkyrienskies-120-forge:2.3.0-beta.10`（含 core 1.1.0+cf6990a85d）；行号 = CFR 输出行号，存于会话 scratchpad `decomp/`）
**VS**
- V1 `ShipAssemblyKt.createNewShipWithBlocks(BlockPos, DenseBlockPosSet, ServerLevel)` 是唯一公开方法：内部 `getShipObjectWorld(level).createNewShipAtBlock(toJOML(center), false, 1.0, dimId)`（:111）→ 逐块 `RelocationUtilKt.relocateBlock`（:249,:304，同区块内偏移、Y 不变）→ 读 `ship.getInertiaData().getCenterOfMassInShip()`，把 `positionInWorld` 改成 `COM − centerInShip + 旧 positionInWorld` 后 `ShipData.setTransform`（:425-433）→ 区块全 ticking 后发 `PacketRestartChunkUpdates`（:436-490）。
- V2 `ShipObjectServerWorld.createNewShipAtBlock(Vector3ic, boolean createShipObjectImmediately, double scaling, String dim)`（core impl :589+）：分配新区块认领与船号，`positionInWorld = 方块+0.5`、`positionInShip = 认领中心方块+0.5`，返回 **未加载的 `ShipData`**；`createShipObjectImmediately=true` 直接抛 `NotImplementedError` → **只能传 false，新船同 tick 不是已加载船**（`VS2ShipOps.deleteReady/deleteLoaded` 需要已加载 ✓`R/vs2/VS2ShipOps.java:116-119,183`）。
- V3 `ShipTeleportDataImpl(Vector3dc newPos, Quaterniondc newRot, Vector3dc newVel, Vector3dc newOmega, String dim, Double scale)`；`createNewShipTransform(old)` 用 `newPos` 作 `positionInWorld`、沿用 `old.getPositionInShip()`（:100-114）——即"位置"是 `positionInShip` 那一点的世界坐标。
- V4 `ShipDataCommon.getPhysicsData()` → `ShipPhysicsData.setLinearVelocity/setAngularVelocity(Vector3dc)`；`ShipDataCommon.setTransform(ShipTransform)`；`ShipTransformImpl(Vector3dc posInWorld, Vector3dc posInShip, Quaterniondc rot, Vector3dc scaling)`（javap）——未加载新船可直接写位姿与速度（VS 自己的组装即如此写位姿）。
- 未核实：VS 是否自动删除无方块的船；船对象在第几 tick 创建。
**Create**
- C1 `Contraption.capture`（:561-589）会改状态：`REDSTONE_CONTACT` POWERED=true、`POWERED_SHAFT`→`SHAFT`、按钮/压力板 POWERED=false 并排程刻、滑门 VISIBLE=false；BE NBT 来自 `getBlockEntityNBT`。
- C2 `Contraption.addBlock`（:591-610）：`storage.addBlock(localPos, be)` 只登记 `MountedStorage`，此时 handler 仍是 dummy。
- C3 `removeBlocksFromWorld`（:880-941）：先 `storage.removeStorageFromWorld()`——箱子：从 NBT 复制；`ItemStackHandler` 型：**共享同一 handler 对象**；其他 `IItemHandlerModifiable`：复制后**清空源 BE**（`MountedStorage.java:94-137`）；随后删 BE、置空气（含水方块留水），flags 122（含 SUPPRESS_DROPS、MOVE_BY_PISTON）；胶实体 `glueToRemove` 丢弃并记入 `superglue`。
- C4 `addBlocksToWorld`（:943-1027）**有损**：`disassembled=true` 后才写；非脆方块按邻居 `updateShape`；目标格不可破坏或"自己无碰撞而目标有碰撞" → `Block.dropResources` 掉成物品并跳过；WATERLOGGED 按目标格流体重设；`world.destroyBlock(target, true)`（目标有方块即掉落）；传动轴按邻居改型；BE NBT 经 `NBTProcessors.process(state, be, tag, false)` 过滤；再 `storage.addStorageToWorld`（复制，不清 handler，`MountedStorage.java:139+`）；重生胶；最后 `storage.clear()`。→ 证实 TK-016 8e：**不用它做写入**。
- C5 `AbstractContraptionEntity.remove(reason)`（:647-655）只 `contraption.stop` + `onEntityRemoved`，**不落块**；`disassemble()`（:608-640）才调 `addBlocksToWorld`。`kill()` 只弹出乘客后移除（方块随之消失）。
- C6 签名（javap）：`addSittingPassenger(Entity,int)`、`handlePlayerInteraction(Player,BlockPos,Direction,InteractionHand)`、`SeatBlock.sitDown(Level,BlockPos,Entity)`；`Contraption.storage` 为 protected 字段（子类可用），`MountedStorageManager.addStorageToWorld(StructureBlockInfo, BlockEntity)` public。

### TK-016 不变量（抄录，逐条适用）
1 一 tick 原子、全捕获→校验→提交；2 删不掉旧的不生成新的，失败写回源；3 不用 discard 代替提交，丢弃前清空方块表；4 区块未全加载整体拒绝、只读已加载；5 BE 按 id 校验、动能剥离再重接、包在捕获守卫里；6 不掉落不触发 onPlace；7 战役基地/工业维拒绝，不加船尺寸上限；8 船号状态迁移或拒绝；9 质量用 inertiaMass；10 服务端权威、客户端跟进度；12 实体先 tick；13 客户端锁渲染变换；14 自有 buffer、客户端类不进服务端路径、`isLiveMinecraftLevel`；15 施力只走 VsPhysics；16 不碰钉哈希 5 类。无效试法：客户端 20 Hz 自跑、"挡住就改目标"、欧拉角相加、discard 代替 disassemble。

## 3 设计（定死）

### 3.1 新增（全部顶层类；包 `com.yourname.radaraddon.transition` 与 `.transition.rail`）
| 类 | 侧 | 职责 |
|---|---|---|
| `transition.ShipEligibility` | 纯 | 输入 `ShipFacts`（record，顶层）→ 拒绝理由列表；离线可测 |
| `transition.ShipFacts` | 纯 | 船号、名字、是否 TAOV AI、认领/绑定/保险、静态锁持有、战役壳/坦克、伴随船数、船上结构实体数、方块数、未加载区块数、线/角速度、维度/战役基地标志、禁入方块计数 |
| `transition.TransitionLedger` | 纯 | 守恒指纹，三部分：① 方块：安装比较"方块 id"多重集（Create `capture` 会改按钮/传动轴等状态，§2.1 C1），变回与回滚比较完整方块状态字符串（含 WATERLOGGED，写入器逐字写）；② BE：去 `x,y,z` 及动能键 `Speed`、`Network`、`Source`、`Overstressed`、`OverStressed`、`Stress`、`Capacity` 后的 NBT（键排序、物品列表另算）多重集；③ 物品/流体：(物品 id + 去 Count 的 tag, 数量) 求和，**取各自真相源**（船坞侧 = BE 的 `Items` 等；结构侧 = Create 挂载存储当前值）；胶框数。`diff(a,b)` 列差异 |
| `transition.CarriageSnapshot` | 纯/服务端 | 不可变快照：局部格 → (方块状态, 合并了挂载存储当前内容的 BE NBT)、胶框；写入器只读它 |
| `transition.PendingShipDeletes` | 服务端 | 变回失败留下的空新船：下 1–40 tick 内删除；停服清 |
| `transition.ShipyardBlockWriter` | 服务端 | 自有静默写入：`LevelChunk.setBlockState` + `BlockEntity.loadStatic` 重灌（参照 `BlueprintBlockNbt.placeWithBe`），不触发 onPlace/邻居更新/掉落；静默清除同理；**只复制，不改快照来源** |
| `transition.ShipToCarriage` | 服务端 | 安装事务（3.3） |
| `transition.CarriageToShip` | 服务端 | 变回事务（3.4） |
| `transition.rail.SlideRailBlock` | 双端 | 滑轨：`HORIZONTAL_AXIS`、`END_STOP`(bool，扳手/潜行空手右键切换)；实形同 `CraneRailBlock`；`PushReaction.BLOCK`；右键：船上=选中、地面=安装 |
| `transition.rail.SlideRailDriveBlock` | 双端 | 滑轨驱动座：本身算一节滑轨；读两侧/下方贴面传动轴转速（`CraneBaseFaces.rpm`）；无 BE |
| `transition.rail.RailPath` | 纯 | 轨道折线：节点 = 等高连续段中点，s ↦ 点、切向、坡度；两端、车挡；序列化为 long[] |
| `transition.rail.RailPathScan` | 服务端 | 从一节滑轨沿轴两向走（每步 dy∈{-1,0,1}），只读已加载区块，≤256 节 |
| `transition.rail.CarriageDynamics` | 纯 | 一维积分：重力分量、滚阻/静摩擦、驱动伺服（限力）、推力、碰撞（恢复系数）、尽头/车挡事件 |
| `transition.rail.CarriageSweep` | 纯 | 结构沿 ± 轴的"前沿格"预计算；给定位姿与 Δs，列出要检查的世界格 |
| `transition.rail.RailSelection` | 服务端 | 玩家 → (船号, 船上滑轨船坞坐标, 到期 gameTime)；登出/换维/停服清 |
| `transition.rail.RailCarriageContraption` | 双端 | `Contraption` 子类，新 `ContraptionType` `rail_carriage`；`fillFromShipyard`；`rotationBounds` 同 CranePart；`makeLighter` 自有 |
| `transition.rail.RailCarriageEntity` | 双端 | `AbstractContraptionEntity` 子类，**自身是唯一 tick 源**；状态 SETTLING / ON_RAIL；四元数姿态规则照 `CranePartEntity` |
| `transition.rail.RailCarriageFollow` | 纯 | 客户端显示 s 跟服务端进度（只往前、≤2 倍速追、超前等待） |
| `transition.rail.RailCarriageLighter` | 客户端 | 光盒跟随，裁到已加载区块（照 `CranePartLighter`） |
| `client.RailCarriageRenderer` | 客户端 | 注册 Create `ContraptionEntityRenderer`（照 `CranePartRenderer`） |

注册（新增，不改旧）：方块/物品 `slide_rail`、`slide_rail_drive`；实体 `rail_carriage`（`clientTrackingRange` ≥ 10 区块、`updateInterval` 1）；结构类型 `rail_carriage`；语言、方块状态、模型、战利品表、配方（照 `crane_rail`）。

### 3.2 数值（配置项，默认值）
- 安装距离：船上滑轨世界中心 → 目标落点（地面滑轨上方一格中心）≤ **8** 格；船线速度 ≤ **3 m/s**、角速度 ≤ **30°/s**（"先停稳"）。选中有效 **30 s**。
- 平滑落轨：**20 tick**，位置 smoothstep 插值、姿态 slerp；期间不积分、不扫碰撞。
- 轨道：≤ **256** 节；相邻节沿轴前进 1 格、高差 −1/0/+1；坡度由等高段中点连线决定（1:4 台阶 → 恒坡 0.25）；拐点 ±0.5 格内俯仰线性过渡。
- 重力 g = **9.81** m/s²；滚阻 μr = **0.01**；静摩擦 μs = **0.03**（|v|<0.01 且 |合外力| ≤ μs·m·g·cosθ → v=0）。
- 驱动：目标速度 = rpm × 20/512 m/s，上限 **8 m/s**；多个驱动座取 `CraneRigDrive.pick` 规则；伺服 F = clamp(m·(v_t−v)/0.5 s, ±F_max·n)，F_max = **2.0e5 N**/座；0 RPM = 刹车（v_t = 0）；轨上无驱动座 = 自由滑行。
- 推：与结构 ±轴端面接触、朝结构移动的活体，每个 **400 N**（按碰撞箱宽 /0.6 缩放），坐/站在结构上的不算。
- 碰撞：|v| > 1 m/s 时 v ← −0.2·v，否则 v ← 0；音量 ∝ |v|；不破坏方块。前沿格所在区块未加载 = 障碍（静默停）。
- 尽头：锚点越过末节外缘 0.5 格 → 末节 `END_STOP` 为真按碰撞处理，否则**自动变回**；锚点下的滑轨被拆 → 自动变回（脱轨）。
- 质量 m = 安装时 `VsPhysics.inertiaMass`（读不到 → 拒绝安装）。结构方块数上限 **4096**（= `CranePartContraption.MAX_BLOCKS`；超了只拒绝安装，不改船）。

### 3.3 安装事务 `ShipToCarriage.install(ServerPlayer, ServerLevel, sel, groundRailPos)`（服务端主线程，玩家交互事件内）
> 顺序按 PL-017 §6.0 写死：捕获 → 静默移除源 → 生成实体（失败→写回、中止）→ `deleteShipConfirmed`（失败→写回船坞格、清空并丢弃实体、中止）。
1. 取船：`VsPhysics.shipAt(level, sel.shipRailPos)`，船号须等于 `sel.shipId`；`VS2ShipOps.deleteReady` 为假 → 拒。
2. 扫描：船坞 AABB（`VsPhysics.localBounds`）内所有非空气格，**区块必须全部已加载**（`LoadedBlocks.chunkLoaded`），否则拒；只读，不改世界。
3. `ShipFacts` → `ShipEligibility`：任一理由即拒（理由原文给玩家）：AI/系统名、TAOV AI、`worldClaims`/绑定（首版不迁移认领）、`insuredLive`、他人静态锁、战役壳/战役坦克、ControlCraft 伴随船、**船坞 AABB（外扩 1）内有胶以外的任何实体**（Create 结构实体、展示框、矿车、掉落物、生物、TAOV 已装配炮；TK-016 8c）、禁入方块（`ship_ai_core`、`ai_helm`、TAOV ai_manager）、方块数 > 4096、未加载区块、速度超限、战役基地/工业维、`inertiaMass` 读不到。
4. 落轨位姿：`RailPathScan` 得路径；船上滑轨的局部轴 → 选 k·90° 偏航使之与地面轨轴平行且相对船当前偏航转角最小；目标姿态 q1 = q_slope(s0)·q_yaw，锚点 = 轨面点(s0) + 上方 1 格；**目标位姿下结构的所有格（按 `CarriageSweep` 全格）除船自身原占格外须无实心方块**，否则拒；距离 ≤ 8 格。
5. 捕获：`snapshotItemEntities`；`ShipYardCaptureGuard.begin()`；`TransitionLedger before`（船坞 BE 当前物品）；`RailCarriageContraption.fillFromShipyard(level, anchor=船上滑轨, positions)`（Create `capture/addBlock`，§2.1 C1/C2）；胶实体登记进 `glueToRemove`。
6. 移除源：Create `removeBlocksFromWorld(level, BlockPos.ZERO)`（§2.1 C3：物品转入挂载存储、置空气、不掉落、胶入结构）。从此刻起物品真相源 = 挂载存储；回滚用 `ShipyardBlockWriter` + `MountedStorageManager.addStorageToWorld` 写回原船坞格（§2.1 C4 说明为何不用 `addBlocksToWorld`）。
7. 生成：`RailCarriageEntity` 位姿 = 船当前精确位姿（q0、锚点世界坐标），`settleFrom(q0,p0)→(q1,p1)` 20 tick；`addFreshEntity` 为假 → `ShipyardBlockWriter.write(快照)` 写回 + 重生胶 + 中止（ERROR+堆栈）。
8. 删船：`deleteShipConfirmed(level, ship, DELETED_BY_SHIPYARD)`；为假 → 写回船坞格、清空结构方块表与存储后丢弃实体、中止。
9. 迁移：`unclaimedSeenSince`、`bayProtectUntil` 旧船号的值存进实体（`RailUnclaimedSince`、`RailBayProtect`）并从表中删去；附近实体 `clearShipDrag`。坐着的乘客：首版 `stopRiding` 后原地站立（重新入座留给 P1-1c）。
10. 收尾：`ShipYardCaptureGuard.end()`；`removeNewItemEntities`（被移除数 > 0 记 WARN，作为 bug 信号）；`TransitionLedger after`（结构侧真相源）与 before 不等 → ERROR。
- 第 6 步前任一失败：世界未动。之后任一失败：按上列回滚并校验 ledger。

### 3.4 变回事务 `CarriageToShip.release(RailCarriageEntity, cause)`（服务端主线程；cause = CLICK / RAIL_END / DERAIL）
1. SETTLING 期间拒绝点击（尽头事件不会在 SETTLING 发生）。
2. 建快照 `CarriageSnapshot`（合并挂载存储当前内容）与 ledger；建船（§2.1 V2）：新增 `VS2ShipOps.createEmptyShipAt(level, BlockPos)`（只新增；反射 `createNewShipAtBlock(pos, false, 1.0, dim)`，异常打堆栈）；锚点船坞格 S0 = 新船 `positionInShip` 向下取整（认领中心）；`ShipyardBlockWriter.write` 把局部格 L 写到 S0+L（**不做 90° 吸附**）并重生胶。
3. 位姿与速度（§2.1 V1/V4，照 VS 自己的组装写法）：读 COM；`positionInWorld = E + 0.5 + q·(COM − S0 − 0.5)`（E = 结构实体位置），`positionInShip = COM`、旋转 q → 新增 `VS2ShipOps.setUnloadedShipPose(ship, posWorld, posShip, q, vLin, vAng)`（只新增；写 transform 与 prevTickTransform、`getPhysicsData().setLinearVelocity(v·切向)`、角速度 0）。新船同 tick 未加载，**不调用** `teleportKinematic`。之后施力只走 `VsPhysics`。
4. 迁移：把实体里存的 `RailUnclaimedSince`、`RailBayProtect` 写到新船号；乘客：坐着的先 `stopRiding` 原地站立（P1-1c 再做入座），站着的 `clearShipDrag` 后交 VS。
5. 提交：ledger（船坞侧）与快照相等 → 清空结构方块表与挂载存储 → 丢弃实体。
6. 失败：写格或设位姿抛异常 → 静默清掉已写的新船船坞格，**结构实体原样保留**（快照只复制，从未改动结构）；空船因同 tick 未加载删不掉 → 交给 `PendingShipDeletes`（新增顶层类，服务端 tick，下 1–40 tick 内对"已加载"的该船号 `deleteShipConfirmed(DELETED_BY_SHIPYARD)`，停服清队列，残留空船只记 WARN）。

### 3.5 运动（服务端，`RailCarriageEntity.tickContraption`；实体 tick 内即为唯一源）
- 顺序：记上一刻姿态 → 读驱动（每 tick 读驱动座两侧/下方转速，驱动座节点在 `RailPath` 里登记）→ 收集推力 → `CarriageDynamics.step(dt=0.05)` 得候选 s' → `CarriageSweep` 检查 [s, s'] 前沿格（只读已加载区块）→ 截到接触点并按碰撞处理 → 写 s、v → 由 `RailPath` 求锚点与 q → `setPos` + 四元数 → 写同步数据。
- 轨道复核：每 20 tick 或锚点所在节的方块状态变化时重扫路径；锚点下无滑轨 → DERAIL 变回。
- 同步：`SynchedEntityData`：`S`(float，自上次同步变化 > 1e-4)、`V`(float)、`T`(int 服务端 gameTime)、`MODE`(byte)、`PATH`(CompoundTag，仅路径变化时)、`SETTLE`(CompoundTag：q0、p0、q1、p1、起始 T)；无新网络包、无协议变更。
- 客户端：`RailCarriageFollow` 用 (S,V,T) 推显示 s（只往前、≤2 倍速追、领先就等），再由同一 `RailPath` 求姿态；`lerpTo/teleportTo` 忽略（照 `CranePartEntity`）。

### 3.6 存档 / 网络 / 线程
- 存档：仅新实体 `rail_carriage` 的 NBT（Create 结构 NBT + `RailS`、`RailV`、`RailMode`、`RailPath`、`RailSettle`、`RailMass`、`RailShipRail`(局部)、`RailYawK`、`RailUnclaimedSince`、`RailBayProtect`、`RailFromShip`）；新方块无 BE。旧档无这些实体/方块 → 无影响。读档时若 `RailFromShip` 船号在 VS 里仍存在（崩溃导致两份）→ 记 ERROR（两个 id），实体拒绝变回，等管理员处理；不自动删任何一方。
- 网络：只用原版实体同步 + Create 结构生成包；**不新增包、不改任何通道协议**。
- 线程：全部主线程；不进 VS 物理线程；不新增 `ShipForcesInducer`。
- 静态状态：`RailSelection` 在 `ServerStoppingEvent`、玩家登出、换维度时清。

### 3.7 明确不做
- 外部结构（Create 轴承/活塞、ControlCraft、TAOV 炮塔）上轨；带身份状态的船（认领/保险/AI/战役）的迁移；结构与 VS 船之间的碰撞；弯轨/道岔；平滑模式的"运动接力"（PL-017 P1-2）；客户端交接幽灵（PL-017 P1-1 后续卡，本卡用探针记录空窗帧数）。

## 4 验收（不许删改；要改先在卡上申请）
离线（`tools/ai/test_cvbg_rail1.py`，javac 编译真实生产纯类 + 替身；输出通过数）：
1. `RailPath`：平直 10 节 → 坡度 0；1:4 台阶 12 节 → 中段坡度 = 0.25 ±1e-9；高差 2 → 断线；>256 → 截断；两端外缘位置正确；long[] 往返相等。
2. `CarriageDynamics`：平轨 v=0 无外力 → 600 tick 后 s 不变；1:4 坡 → a = g(sinθ − μr·cosθ) ±1e-6；μs 足以挡住的缓坡（tanθ < μs）→ 不动；驱动 64 RPM → 收敛到 2.5 m/s ±1%；F_max 不足以抵坡（m·g·sinθ > F_max）→ 倒滑；0 RPM 驱动 → 刹停；400 N 推 1 t 静止结构能动、推 100 t 不动；撞墙 5 m/s → v = −1.0、0.5 m/s → v = 0；越尽头 → RAIL_END 事件；末节车挡 → 碰撞不变回。
3. `CarriageSweep`：L 形结构沿 ±轴的前沿格集合正确；台阶处检查到的格包含上一层；障碍在 0.3 格外 → 截到接触点 ±1e-6。
4. `ShipEligibility`：§3.3 第 3 步每一条理由各一个正例（被拒、理由文本正确）+ 全通过的反例。
5. `TransitionLedger`：同一清单平移坐标指纹不变；少一块 / 箱内少一个物品 / BE NBT 改一位 / 胶框少一个 → `diff` 指出；动能键 `Speed` 等不同 → 仍相等；WATERLOGGED 不同 → 不等；**结构侧以挂载存储为准**：方块表 NBT 是旧库存、挂载存储是新库存时，指纹取新库存。
6. 位姿：船任意 q0 → 选出的 k 使偏航转角最小（含 ±45° 边界判定确定）；落轨后船上滑轨中心 = 地面滑轨中心 + (0,1,0)（平轨）±1e-9；结构局部 → 世界 → 船坞 往返 ≤1e-6。
6a. 变回位姿公式（§3.4 第 3 步）：任意 q、任意 COM、任意 S0，按 `positionInWorld = E + 0.5 + q·(COM − S0 − 0.5)` 设船后，每个局部格中心经船变换得到的世界点 = 结构实体渲染同一格的世界点 ±1e-9；安装公式（船 → E）与之互逆 ±1e-9。
7. `RailCarriageFollow`：服务端 TPS 12、20、抖动包序列 → 显示 s 单调不减、追赶速度 ≤2 倍、领先时等待。
8. **变异**（脚本自动改生产类副本后重跑）：去掉静摩擦判定、重力取反号、去掉前沿格扫描、去掉 8 格距离判定、去掉"区块未加载即拒"、去掉"丢弃前清空方块表"——每一个都必须让上面至少一项失败（贴输出）。
9. **替身注入测试**（审卡要求改名，原称"旧码失败演示"）：同一 ledger/失败注入套到"吞异常后照样 discard"的流程替身上必须失败；事务失败注入覆盖：删船失败、实体生成失败、写回时置 AIR（变异）、建船成功但设位姿失败——每种失败后方块/物品/胶总数等于失败前。
9a. `ShipDamageLedger`（真实类）：以 `DELETED_BY_SHIPYARD` 记一次损失后，不判为击沉（`sunkRecently` 为假、`rank` 低于 `SUNK`）。
10. 类型检查：本卡新增/修改的每个 Java 文件在 mapped Forge 1.20.1-47.2.0 + Create 0.5.1.j + VS 2.3.0-beta.10 类路径下 0 个错误（`check.sh` 输出）；做不到写明原因。

游戏内（运行待验，交整合卡清单；单人 + 专用服各一次）：
11. 30–300 块、含箱子（满物品）、一根带转速的传动轴、一个座椅（坐人）的船：安装 → 平轨推/驱动 → 坡上滑 → 撞停 → 点击变回 → 再安装 → 滑出尽头变回，往返 5 次：方块数、箱内物品数不变，地面无多出的掉落物，服务端日志无 ledger ERROR、无 `removeNewItemEntities` WARN。
12. 客户端：安装/变回瞬间是否闪（录屏或目视，照实记录；本卡不做交接幽灵）；落轨 1 s 内画面连续不跳（位姿跳变 ≤1/16 格）。
13. 拒绝路径：TAOV AI 船、已认领船、船上挂展示框/有掉落物、距离 9 格、船在动、区块未加载、目标处有方块——各自提示且世界不变。
13a. 未认领船：安装后再变回，新船号的未认领计时沿用旧值（`unclaimedSeenSince` 未被重置）。
14. 驱动座 0 RPM 时停在 1:4 坡上不溜；断开传动后顺坡滑下。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 类型检查（命令 + 输出末几行）
- [ ] 离线测试全跑，通过数；失败照实写
- [ ] 变异与旧码失败演示（贴输出）
- [ ] 无吞异常（catch 必须记日志 + 堆栈或说明为何安全）；新增静态状态在停服/登出/换维清理
- [ ] 协议 / 存档键 / 注册 ID：仅新增（列出）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 逐条对照 TK-016 不变量

## 6 结果（执行者填）

## 7 风险与未知
- VS 建空船 API 已证（§2.1 V2），但新船同 tick 未加载：设位姿/速度走未加载 `ShipData` 直写（与 VS 自己组装同法，运行待验）；VS 是否自动删空船、船对象第几 tick 创建未核实（`PendingShipDeletes` 兜底）。
- Create `addBlocksToWorld` 有损（§2.1 C4）→ 本卡不用；自有写入器 + `addStorageToWorld` 复制物品，运行待验各类 BE（箱子、保险库、流体罐、动能 BE）。
- `kill`/`/kill` 结构实体会连方块一起消失（Create 通病，§2.1 C5）；本卡覆盖 `kill()` → 改为变回 VS 船（失败则记 ERROR 并保持存活）。
- 客户端空窗：没有交接幽灵，安装/变回瞬间预计有 1 帧以上空窗；本卡只记录，不承诺 0。
- 结构与 VS 船无碰撞：船上停着的其他 VS 船在安装后会掉下去（提示玩家，本卡不处理）。
- 崩溃一致性：实体、区块、VS 船数据分开落盘，只保证正常停服无半态；崩溃可能两份/零份（读档对账只记 ERROR）。
- 本卡体量偏大（方块 + 实体 + 物理 + 双向事务）。执行时按三步提交：① 纯类与测试；② 方块/实体/安装；③ 变回；每步测试全过再进下一步。
- 大结构生成包体积（4096 块上限下的 Create 结构 NBT）可能接近单包上限——未测。
- 首版拒绝"已认领/绑定/投保"的船：船坞部署的玩家船暂不能上轨，迁移放 P1-ID 卡（**用户 11-12 已同意**，经整合会话转达）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
### 8.1 Fable 审卡
（待填）
### 8.2 Fable 审代码
（待填）
