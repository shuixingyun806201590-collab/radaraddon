# CVBG-RAIL-1 滑轨：把 VS 船"装"上地面滑轨变成 Create 结构，在轨上有重力/驱动/推撞，可随时或滑出尽头变回 VS 船

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：闸门 1、2、3 全部通过（§8.2，闸门 3 于 `b55c1af3`）；可交付整合（整合线已含到 `a746e70f`，须补合 `b55c1af3` 后再构建部署）；游戏内验收 11–16 全部运行待验
- 来源：策划卡 [PL-017](../plans/PL-017-cvbg-transition-carrier-group-20261112.md) P1 的第一个切片；用户 11-12 直接指定"目前先做一个东西：滑轨方块"（原话见第 1 段）
- 执行：Claude Opus 5.5 / 高（CVBG 会话 session_01AcTM7N5CF8tNpLYrLo5bzp）；允许替代：无
- 准入：能推送 GitHub；能跑 javac 离线测试；能用 mapped Forge/Create/VS jar 做本卡文件的类型检查（`scratchpad/mcenv/check.sh`，做不到须在第 6 段写明并降级为"仅替身编译"）
- 审查：审卡 + 审代码均为 Claude Fable 5.2 / 最高（独立子会话）；专责验收：无
- 构建负责人：Grok 4.6（`reobfJar --offline` + sealCores，整合后）；本会话不构建游戏 jar、不部署
- 基线：`integrate-20261014@0509ec8e`（分支 merge-base；审卡 N4）｜分支名：`feat/cvbg-p1-rail1`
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
（行号按 `0509ec8e`；`bf416f07..0509ec8e` 只改了 `crane/rig/CraneRigAssembler`、`CraneRigLayout` 等本节未引用的文件，本节引用行号不变；✓ = 本卡作者打开源码核对）
- 自有结构实体先例：`CranePartEntity`（四元数姿态，`applyRotation/reverseRotation/applyLocalTransforms/getRotationState` 全用同一四元数；忽略原版移动包；`snapPose` 同写上一刻）✓`R/crane/rig/CranePartEntity.java:39-398`；`CranePartContraption.fillFromWorld` 直接吃船坞坐标、先设 `bounds=AABB(ZERO)`、`rotationBounds` 外包任意朝向 ✓`R/crane/rig/CranePartContraption.java:92-139`；注册：`RadarAddonMod.java:877`（实体）、`bread/cannon/RadarAddonContraptionTypes.java:35`（结构类型）、`client/screen/ClientSetup.java:169`（渲染器）。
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
- V5 VS `MixinLevelChunk` 在 `LevelChunk.setBlockState` 尾部注入 `BlockStateInfo.INSTANCE.onSetBlock(level, pos, prev, state)`（CFR :63-66）→ 静默写入（直接 `LevelChunk.setBlockState`）同样更新船的质量/体素/质心。
- 未核实：VS 是否自动删除无方块/零质量的船；船对象在第几 tick 创建；未加载 `ShipData` 写入的速度是否被物理体采用（验收 12a 兜底）。
**Create**
- C1 `Contraption.capture`（:561-589）会改状态：`REDSTONE_CONTACT` POWERED=true、`POWERED_SHAFT`→`SHAFT`、按钮/压力板 POWERED=false 并排程刻、滑门 VISIBLE=false；BE NBT 来自 `getBlockEntityNBT`。
- C2 `Contraption.addBlock`（:591-610）：`storage.addBlock(localPos, be)` 只登记 `MountedStorage`，此时 handler 仍是 dummy。
- C3 `removeBlocksFromWorld`（:880-941）：先 `storage.removeStorageFromWorld()`——箱子：从 NBT 复制；`ItemStackHandler` 型：**共享同一 handler 对象**；其他 `IItemHandlerModifiable`：复制后**清空源 BE**（`MountedStorage.java:94-137`）；随后删 BE、置空气（含水方块留水），flags 122（含 SUPPRESS_DROPS、MOVE_BY_PISTON）；胶实体 `glueToRemove` 丢弃并记入 `superglue`。
- C4 `addBlocksToWorld`（:943-1027）**有损**：`disassembled=true` 后才写；非脆方块按邻居 `updateShape`；目标格不可破坏或"自己无碰撞而目标有碰撞" → `Block.dropResources` 掉成物品并跳过；WATERLOGGED 按目标格流体重设；`world.destroyBlock(target, true)`（目标有方块即掉落）；传动轴按邻居改型；BE NBT 经 `NBTProcessors.process(state, be, tag, false)` 过滤；再 `storage.addStorageToWorld`（复制，不清 handler，`MountedStorage.java:139+`）；重生胶；最后 `storage.clear()`。→ 证实 TK-016 8e：**不用它做写入**。
- C5 `AbstractContraptionEntity.remove(reason)`（:647-655）只 `contraption.stop` + `onEntityRemoved`，**不落块**；`disassemble()`（:608-640）才调 `addBlocksToWorld`。`kill()` 只弹出乘客后移除（方块随之消失）。
- C7 `Contraption.captureMultiblock`（:614-628，`addBlock` 内调用）：`IMultiBlockEntityContainer` 的 NBT `Controller` 被改成**结构局部坐标**；1×1 控制器写 `LastKnownPos` 远端哨兵，其余删 `LastKnownPos` 并登记 `capturedMultiblocks`。`addBlocksToWorld` 用 `translateMultiblockControllers`（:1029-1056）把 `Controller` 改回目标世界坐标（包围盒最小角）、有 `LastKnownPos` 的写哨兵并删 `Controller`（:995-998）。传送带等非多方块 BE 的绝对坐标不经此换算（Create 靠 `transform.apply(be)`）。
- C6 签名（javap）：`addSittingPassenger(Entity,int)`、`handlePlayerInteraction(Player,BlockPos,Direction,InteractionHand)`、`SeatBlock.sitDown(Level,BlockPos,Entity)`；`Contraption.storage` 为 protected 字段（子类可用），`MountedStorageManager.addStorageToWorld(StructureBlockInfo, BlockEntity)` public。

### TK-016 不变量（抄录，逐条适用）
1 一 tick 原子、全捕获→校验→提交；2 删不掉旧的不生成新的，失败写回源；3 不用 discard 代替提交，丢弃前清空方块表；4 区块未全加载整体拒绝、只读已加载（本卡唯一例外见 §3.4-2）；5 BE 按 id 校验、动能剥离再重接、包在捕获守卫里；6 不掉落不触发 onPlace；7 战役基地/工业维拒绝，不加船尺寸上限；8/8a–8f 船号状态、删船理由、所有权、船上实体、物品真相源、自有写入器；9 质量用 inertiaMass；10 服务端权威、客户端跟进度；12 实体先 tick；13 客户端锁渲染变换；14 自有 buffer、客户端类不进服务端路径、`isLiveMinecraftLevel`；15 施力只走 VsPhysics；16 不碰钉哈希 5 类。无效试法：客户端 20 Hz 自跑、"挡住就改目标"、欧拉角相加、discard 代替 disassemble。

## 3 设计（定死）

### 3.0 分步与审查闸门（审卡 M9）
- **步骤①** 纯类 + 离线测试 + 变异（§3.1 标"纯"的类，含事务编排 `TransitionSteps`）→ **Fable 审代码闸门 1**。
- **步骤②** 方块、结构实体（落轨 + 静止在轨）、安装事务、点击变回、`disassemble/kill` 改道、写入器、`PendingShipDeletes`、注册与资源 → **闸门 2**。
- **步骤③** 轨上运动：动力学接线、驱动、推、结构间碰撞、尽头/脱轨自动变回 → **闸门 3**，审过才交付整合。
- 每步：`check.sh` 类型检查 0 错 + 离线测试全过后再请审。

### 3.1 新增（全部顶层类；包 `com.yourname.radaraddon.transition` 与 `.transition.rail`）
| 类 | 侧 | 职责 |
|---|---|---|
| `transition.TransitionSteps` | 纯 | **事务编排**（审卡 H5）：安装/变回的步骤顺序、校验点、回滚分支全在这里；通过 `TransitionPort` 调世界/船/实体；生产与测试共用 |
| `transition.TransitionPort` | 纯（接口） | 端口：`snapshotSource()`、`captureIntoCarriage()`、`removeSource()`、`ledgerSource()/ledgerCarriage()/ledgerTarget()`、`spawnCarriage()`、`deleteShip()`、`writeBack()`、`createShip()`、`writeShip()`、`setShipPose()`、`clearShipCells()`、`queueDeleteShip()`、`clearAndDiscardCarriage()`、`movePassengersToWorld()`、`migrateShipKeyedState()`、`checkPacketSize()` 等；每个返回成功/失败或抛异常 |
| `transition.ShipFacts` | 纯 | 船号、名字、TAOV AI、认领/绑定/保险、他人静态锁、战役壳/坦克、伴随船数、**船坞内胶与座椅以外的实体数**、**白名单外方块（前 5 个 id）**、方块数、未加载区块数、线/角速度、**倾角**、**安装距离**、维度/战役基地、质量（可为 NaN） |
| `transition.ShipEligibility` | 纯 | `ShipFacts` → 拒绝理由列表（每条理由有固定玩家提示文本） |
| `transition.TransitionLedger` | 纯 | 守恒指纹（3.7） |
| `transition.rail.RailPath` | 纯 | 轨道折线（3.2） |
| `transition.rail.RailPose` | 纯 | 落轨姿态（k·90° 选择、坡度俯仰）、安装公式（船 → E,q）、变回公式（E,q → 船 `positionInWorld`）；四元数用 `CraneRigMath` |
| `transition.rail.CarriageDynamics` | 纯 | 一维受力积分（3.3） |
| `transition.rail.CarriageSweep` | 纯 | 前沿格预计算 + [s,s'] 检查格列表；他结构包围盒的一维间隔判定 |
| `transition.rail.RailCarriageFollow` | 纯 | 客户端显示 s 跟服务端进度（只往前、≤2 倍速追、领先等待） |
| `transition.rail.RailCarriageState` | 纯 | 实体状态编解码（long/double 数组 ↔ 字段），供 NBT 往返测试 |
| `transition.ShipyardBlockWriter` | 服务端 | 自有静默写入/清除（3.6） |
| `transition.ItemEntityGuard` | 服务端 | 捕获前后掉落物快照与清除（自写，不改 `ShipYardOps` 私有方法；清除数 > 0 记 WARN + 堆栈） |
| `transition.PendingShipDeletes` | 服务端 | 变回失败留下的空新船：下 1–40 tick 内在其"已加载"后 `deleteShipConfirmed(DELETED_BY_SHIPYARD)`；停服清队列（残留空船记 WARN，§7） |
| `transition.TransitionPortImpl` | 服务端 | `TransitionPort` 的游戏实现（只做单步动作，不含步骤顺序） |
| `transition.ShipToCarriage` / `CarriageToShip` | 服务端 | 入口：收集 `ShipFacts`、调 `TransitionSteps`、给玩家提示 |
| `transition.rail.SlideRailBlock` | 双端 | 滑轨：`HORIZONTAL_AXIS`、`END_STOP`(bool，**只用 Create 扳手切换**)；实形同 `CraneRailBlock`；`PushReaction.BLOCK`；空手右键：船上 = 选中、地面 = 安装 |
| `transition.rail.SlideRailDriveBlock` | 双端 | 滑轨驱动座：本身算一节滑轨；读左右/下方贴面传动轴转速（`CraneBaseFaces.rpm`）；无 BE |
| `transition.rail.RailSelection` | 服务端 | 玩家 → (船号, 船上滑轨船坞坐标, 到期 gameTime)；登出/换维/停服清 |
| `transition.rail.RailPathScan` | 服务端 | 从一节滑轨沿轴两向走，只读已加载区块，≤256 节；目标轨不得在任何 VS 船上 |
| `transition.rail.RailCarriageContraption` | 双端 | `Contraption` 子类，新 `ContraptionType` `rail_carriage`；**`fillFromShipyard` 不调 Create `capture`**（3.5-5）；`rotationBounds` 同 CranePart；自有 lighter |
| `transition.rail.RailCarriageEntity` | 双端 | `AbstractContraptionEntity` 子类，**自身唯一 tick 源**；SETTLING / ON_RAIL；四元数姿态规则照 `CranePartEntity`；`disassemble()`、`kill()` 改道变回（3.8） |
| `transition.rail.RailCarriageLighter`、`client.RailCarriageRenderer` | 客户端 | 光盒（照 `CranePartLighter`）；渲染器注册（照 `CranePartRenderer`） |
| `vs2.VsPhysics.inertiaMassOrNaN(ship)` | 服务端 | **新增**只读：读不到返回 NaN（审卡 H8；不改旧 `inertiaMass`） |
| `vs2.VS2ShipOps.createEmptyShipAt(level, pos)`、`setUnloadedShipPose(...)`、`setShipSlug(ship, name)` | 服务端 | **新增**（只新增，不改旧方法）：反射 `createNewShipAtBlock(pos,false,1.0,dim)`；写未加载 `ShipData` 的 transform/prevTickTransform 与 `physicsData` 速度；设船名。异常一律打堆栈并返回失败 |

注册（新增，不改旧）：方块/物品 `slide_rail`、`slide_rail_drive`；实体 `rail_carriage`（`clientTrackingRange` ≥ 10 区块、`updateInterval` 1）；结构类型 `rail_carriage`；语言、方块状态、模型、战利品表、配方（照 `crane_rail`）。新代码放 `transition/`，**不在 AI 感知守卫扫描范围内也不读任何辐射源表**。

### 3.2 轨道
- ≤ **256** 节；相邻节沿轴前进 1 格、高差 −1/0/+1；坡度由"等高段中点"连线决定（1:4 台阶 → 恒坡 0.25）；拐点 ±0.5 格内俯仰线性过渡。
- 驱动座节点在 `RailPath` 里登记（下标）；末节/首节的 `END_STOP` 记入路径。
- 路径变化（每 20 tick 复核或锚点所在节方块状态变化）→ 重扫；锚点下无滑轨 → 脱轨自动变回（步骤③）。

### 3.3 受力与数值（配置项，默认值；审卡 B1 修订）
记号：沿轨切向为正；θ = 当地坡角；m = 安装时 `inertiaMassOrNaN`（NaN → 拒绝安装）；dt = 0.05 s。
- 重力分量 G = −m·g·sinθ，g = **9.81**。
- 滚阻 R(v) = −sign(v)·μr·m·g·cosθ（|v| > 0.01 时），μr = **0.01**。
- 空阻 D(v) = −c·m·v·|v|，c = **0.006 /m**（1:4 长坡末速约 20 m/s；审卡 M7）。
- 推力 P = Σ **1000 N** × (实体碰撞箱宽 / 0.6)，只算与结构 ±轴端面接触且朝结构移动、不在结构上的活体。
- 驱动（轨上 n ≥ 1 个驱动座）：目标速度 v_t = rpm × 20/512 m/s，上限 **8 m/s**；多座取 `CraneRigDrive.pick`；
  **F_d = clamp( m·(v_t − v)/τ − (G + R(v) + D(v) + P), ±F_max·n )**，τ = **0.5 s**，F_max = **2.0e5 N**/座（带前馈，限力内稳态精确 = v_t）。
  0 RPM = 刹车：v_t = 0；当 |v| < **0.05** 且 |G + P| ≤ F_max·n + μs·m·g·cosθ → **锁死 v = 0**。
- 无驱动（自由）：当 |v| < 0.01 且 |G + P| ≤ μs·m·g·cosθ → v = 0；μs = **0.012**（一人约推得动 ≤ 8.5 t）。
- 积分：半隐式欧拉；滚阻/空阻使 v 过零时取 0，不反向。
- 碰撞（障碍：实心方块、未加载区块、**其他 `RailCarriageEntity`**；审卡 M1）。**本路径自己的滑轨/驱动座不算障碍**（`RailPath.isRailBlock`；轨面按段中点连线，台阶处比上层轨块顶低至多 0.5 格——闸门 1 M3）；比轨宽的船，轨道两侧地形须比轨面低，否则按障碍撞停（写在 §7）。撞方块/未加载 → |v| > 1 m/s 时 v ← −0.2·v，否则 v ← 0；音量 ∝ |v|；不破坏方块。同一路径上两结构相撞 → 一维非弹性碰撞（恢复系数 0.2，按质量），**只由实体 id 较小的一方结算、双方同 tick 生效**；不同路径 → 对方视为静止障碍。
- 尽头：锚点越过末节外缘 0.5 格 → `END_STOP` 为真按碰撞处理，否则自动变回。

### 3.4 落轨与位姿
- 安装距离：船上滑轨世界中心 → 目标落点（地面滑轨上方一格中心）≤ **8** 格；船线速度 ≤ **3 m/s**、角速度 ≤ **30°/s**；**倾角（船上方向与竖直夹角）≤ 30°**（审卡 M10）。选中有效 **30 s**；安装时复核"选中格仍是滑轨、船号未变、目标轨不在任何 VS 船上"。
- 落轨姿态：船上滑轨局部轴 → 选 k·90° 偏航使之与地面轨轴平行且相对当前姿态转角最小（平局——如当前偏航 ±90° 时 k=0 与 k=2 都转 90°——取 k 较小者；闸门 1 审查更正原"±45°"措辞）；q1 = q_slope(s0)·q_yaw；锚点 = 轨面点(s0) + 上方 1 格。
- 平滑落轨 **20 tick**：位置 smoothstep、姿态 slerp；期间不积分、不扫碰撞（倾角 ≤30° 与 8 格限制兜底）。
- 安装公式：E = `pointToWorld(ship, S_rail + 0.5, false)` − 0.5，q0 = 船旋转。变回公式：`positionInWorld = E + 0.5 + q·(COM − S0 − 0.5)`、`positionInShip = COM`。

### 3.5 安装事务（`TransitionSteps.install`；服务端主线程，玩家交互事件内）
1. 复核选中；`VS2ShipOps.deleteReady` 为假 → 拒。
2. 扫描船坞 AABB 全部非空气格，**区块必须全部已加载**（`LoadedBlocks.chunkLoaded`），只读。
3. `ShipFacts` → `ShipEligibility`；任一理由即拒：AI/系统名、TAOV AI、认领/绑定、保险、他人静态锁、战役壳/坦克、ControlCraft 伴随船、**船坞 AABB（外扩 1）内除胶、Create 座椅实体及其乘客外的任何实体**（8c；审卡 H4）、**方块白名单**：只允许命名空间 `minecraft`、`create` 与本模组 `slide_rail`、`slide_rail_drive`，其余拒绝并列出前 5 个 id（审卡 H6）、方块数 > **4096**、**含坐标引用的 BE**（审卡 N1：多方块按 C7 处理后，NBT 里仍有落在源船坞 AABB 内的 `X/Y/Z` 坐标复合标签 → 拒绝并列出方块 id；`create:belt` 显式拒绝）、未加载区块、速度/倾角/距离超限、战役基地/工业维、质量 NaN。
4. 落轨目标体积：q1/锚点下结构全部格（`CarriageSweep` 全格）除船自身原占格外无实心方块、无其他结构 → 否则拒。
5. 捕获：`ShipYardCaptureGuard` 与 `ItemEntityGuard` 以 try/finally 包住第 5–12 步**含全部回滚分支**（审卡 M5、N3）；`ItemEntityGuard.snapshot`；`ledgerSource`（3.7）；`fillFromShipyard`：**逐格读原始 `BlockState` + `saveWithFullMetadata`（去 x/y/z）建 `StructureBlockInfo`，调 `addBlock`（登记挂载存储）**，不调 Create `capture`（审卡 B2）；胶实体登记进 `glueToRemove`；**序列化体积**（结构生成包 NBT）> **900 KB** → 拒（审卡 M3）。
6. 移除源：Create `removeBlocksFromWorld(level, BlockPos.ZERO)`（§2.1 C3：物品转入挂载存储、置空气、不掉落、胶入结构）。物品真相源自此 = 挂载存储。
7. **校验**：`ledgerCarriage` 与 `ledgerSource` 不等 → 写回（3.6）+ 中止（审卡 H1）。
8. 生成：`RailCarriageEntity`（位姿 = 船当前精确位姿，SETTLING 20 tick）；`addFreshEntity` 为假 → 写回 + 中止。
9. 乘客：座椅乘客 `stopRiding`，按**安装前快照**的船变换把其座椅位置换算到世界坐标（+0.5 Y，过世界范围校验）传送；丢弃座椅实体（审卡 H4）。
10. 删船：`deleteShipConfirmed(level, ship, DELETED_BY_SHIPYARD)`；为假 → 写回 + 清空结构方块表与存储后丢弃实体 + 中止。
11. 迁移：船名、`unclaimedSeenSince`、`bayProtectUntil` 旧值存进实体（`RailShipName`、`RailUnclaimedSince`、`RailBayProtect`）并从表中删旧船号；附近实体 `clearShipDrag`。
12. 收尾：`ItemEntityGuard.removeNew`；质量写日志（"质量 xx t"）。
- 第 6 步前任一失败：世界未动。第 6 步后任一失败：写回并以 `ledgerTarget` 校验写回结果，不等记 ERROR。**第 8 步（实体已生成）之后的任一失败，另须清空结构方块表与存储并丢弃实体**（审卡 N 低项）。
- 自有捕获仍经 `addBlock` 登记 Create actor（钻头、收割机、部署器等）：**首版结构实体不 tick actor**（`tickActors` 不调用），轨上不工作；写在 §7。

### 3.6 写入器 `ShipyardBlockWriter`（审卡 H3）
- **坐标键换算**（审卡 N1，纯函数 `transition.MultiblockNbt`，离线测）：多方块 `Controller`（结构局部）→ S0 + 局部；带 `LastKnownPos` 的写远端哨兵并删 `Controller`（同 C7 的 Create 规则）。
- 写一格：`LevelChunk.setBlockState(pos, state, false)`（V5：VS 照常记质量）→ 有 BE：`ContraptionBlockEntitySwap.fit(local, state, nbt)` 校验/修正 NBT 的 BE id → `CreateKineticRedeploy.sanitizeNbt` → 设 x/y/z → `newBlockEntity` → `beforeLoad` → `addAndRegisterBlockEntity` → `load` → `afterLoad` → **有挂载存储的格**：`MountedStorageManager.addStorageToWorld(info, be)` 覆盖物品/流体（复制，不清 handler）→ `setChanged`；按钮/压力板通电态原样写并排一次方块刻；每格 `getChunkSource().blockChanged(pos)`；写完整批后对每格 `getLightEngine().checkBlock(pos)`。
- 清一格：移除 BE、`setBlockState(AIR)`、`blockChanged`、光照检查。
- 任一步异常 → **抛出**（不吞；`placeWithBe:231-233` 吞异常的写法不得照抄），由 `TransitionSteps` 走回滚。
- 新船船坞区块：写入前预检 S0.y+L.y 在建筑高度内；新认领的区块由 `getChunkAt` 建立——**这是 TK-016 不变量 4 的唯一例外**，只限本次新分配认领内（VS 自己组装同法，审卡 M2）。
- 写回原船坞格（安装回滚）：同一写入器，目标即刚清空的原格。

### 3.7 守恒指纹 `TransitionLedger`（审卡 H2、B2）
- ① 方块：完整方块状态字符串（含 WATERLOGGED 等全部属性）多重集——三处（安装、变回、回滚）都按完整状态比（不再用"按 id 比"）。
- ② 无挂载存储的 BE：去 `x,y,z` 与动能键 `Speed, Network, Source, Overstressed, OverStressed, Stress, Capacity` 后的规范化 NBT（键排序）多重集。
- ③ 有挂载存储（`MountedStorage.canUseAsStorage` / `MountedFluidStorage.canUseAsStorage`）的 BE：**只比物品/流体**，其 NBT 不进②。船坞侧与 Create 同口径取数（审卡 N2）：原版容器（`Container` 实现，含箱子各半）读**该 BE 自身格子**（`getContainerSize/getItem`），不走 capability（Forge 每半个大箱子各建一个包合并容器的 handler，按身份去重不成立）；其余经 capability（`ITEM_HANDLER`/`FLUID_HANDLER`，side=null）读，`ItemStackHandler` 型按对象身份去重（多格保险库）；结构侧读挂载存储当前 handler。物品键 = 物品 id + 去 `Count` 的 tag；流体键 = 流体 id + tag。
- ④ 胶框数量。
- `diff(a,b)` 列差异；任何差异都算不等。

### 3.8 结构实体运动与保护（步骤②③）
- 顺序（服务端 `tickContraption`）：记上一刻姿态 → SETTLING：按插值摆位，到点转 ON_RAIL → ON_RAIL（步骤③）：读驱动 → 收集推力 → `CarriageDynamics.step` → `CarriageSweep` 检查 [s,s'] 前沿格（只读已加载）与他结构 → 截到接触点按碰撞处理 → 写 s、v → `RailPath` 求锚点与 q → `setPos` + 四元数 → 写同步数据。步骤②阶段 ON_RAIL 静止不动。
- 同步：`SynchedEntityData`：`S`(float)、`V`(float)、`T`(int 服务端 gameTime)、`MODE`(byte)、`PATH`(CompoundTag，变化时)、`SETTLE`(CompoundTag)；无新包、无协议变更。客户端 `RailCarriageFollow`；`lerpTo/teleportTo` 忽略。
- 点击变回：空手右键结构上的 `slide_rail` 格（`handlePlayerInteraction`）；SETTLING 期间拒绝。
- **`disassemble()` 覆盖为调 `CarriageToShip`**（失败 → 记 ERROR，实体保持），绝不走 Create 的 `addBlocksToWorld`；**`kill()` 同样改道变回**（失败则不移除）；`onBelowWorld` 记 ERROR 并尝试变回（审卡 M4）。

### 3.9 变回事务（`TransitionSteps.release`；cause = CLICK / RAIL_END / DERAIL / KILL / DISASSEMBLE）
> 第 3–8 步（含回滚）整体包在 `ShipYardCaptureGuard` + `ItemEntityGuard` 的 try/finally 内（审卡 N3）。
1. SETTLING 期间拒绝（KILL/DISASSEMBLE 除外：等落轨完成后再执行）。读档时 `RailFromShip` 船号仍存在 → 拒绝（§3.10）。
2. 建快照：结构方块表 + 挂载存储当前内容；`ledgerCarriage`。
3. 建船：`createEmptyShipAt(level, 锚点所在方块)`（§2.1 V2）；S0 = 新船 `positionInShip` 向下取整；`ShipyardBlockWriter.write(S0+L)` 全部格 + 重生胶。
4. 校验：`ledgerTarget`（新船坞格经 capability）与第 2 步不等 → 回滚。
5. 位姿与速度：读 COM（V5 已随写入更新）；`setUnloadedShipPose(ship, E + 0.5 + q·(COM − S0 − 0.5), COM, q, v·切向, 0)`；`setShipSlug(ship, RailShipName)`。
6. 迁移：`RailUnclaimedSince`、`RailBayProtect` 写到新船号；乘客：坐着的 `stopRiding` 原地站立（P1-1c 再做入座），站着的 `clearShipDrag`。
7. 提交：清空结构方块表与挂载存储 → 丢弃实体。
8. 回滚（第 3–5 步任一失败）：清掉已写的新船船坞格 → `PendingShipDeletes` 排队删空新船 → **结构实体原样保留**（第 2 步快照只复制，从未改动结构）。

### 3.10 存档 / 网络 / 线程
- 存档：仅新实体 `rail_carriage` 的 NBT（Create 结构 NBT + `RailState`（`RailCarriageState` 编码：s、v、mode、路径、落轨插值、k、质量）、`RailShipRail`、`RailShipName`、`RailUnclaimedSince`、`RailBayProtect`、`RailFromShip`）；新方块无 BE。旧档无影响。
- 读档对账（安装方向）：`RailFromShip` 船号在 VS 里仍存在 → 记 ERROR（两个 id），实体拒绝变回，等管理员；不自动删任何一方。**变回方向无对账**（新船无持久标记，§7）。
- 网络：只用原版实体同步 + Create 结构生成包；**不新增包、不改任何通道协议**。
- 线程：全部主线程；不进 VS 物理线程；不新增 `ShipForcesInducer`。
- 静态状态：`RailSelection`、`PendingShipDeletes` 在 `ServerStoppingEvent` 清；`RailSelection` 另在登出/换维清。

### 3.12 步骤③细化（落实闸门 2 给闸门 3 的提醒；11-14 执行者补，Fable 设计核对 1 高 4 中已改入，闸门 3 按此核）
- 同步拆字段（§3.8 的同步清单以本条为准）：`STATE`（模式、路径、落轨插值）只在模式变化/重扫后路径变化时发，客户端变了才解；运动量另用小字段 `U_BLOCK`(int，u 整格)、`U_FRAC`(float)、`SPEED`(float)、`SAMPLE_T`(long 服务端 gameTime)，有变化才脏。客户端在 tick 里比较 `SAMPLE_T` 取样 → `RailCarriageFollow.sample`，按 `shown()` 摆位（不外推）；小字段还是默认值时用生成包里的 u。
- 截断端：`RailPathScan` 区分"真尽头"（下一格已加载且无同轴滑轨）与"截断"（256 节上限或下一格未加载），截断写进路径标志；`endAt`/`clampToStops` 在截断端按车挡（停在已知末节外缘），不自动变回。扫描窗口两头均衡（各至多 127 节，余量补给另一头）。
- 重扫：每 20 tick（按实体 id 错开）从锚点所在节重扫，同列上下各一格也算（轨被重铺高/低一格只换高度）；三格任一未加载 → 本次跳过、沿用旧路径并停住（不判脱轨，TK-016 不变量 4）；都不是同轴滑轨 → `DERAIL`。尽头变回前当场再重扫一次。u 是世界轴向坐标，重扫不跳。
- 自动变回（尽头、脱轨）的重试（`ReleaseRetry`）：失败后该端当车挡（u 夹在外缘 +0.5，v=0）；REFUSED（世界未动）冷却 200 tick 后可再试；ROLLED_BACK / ROLLBACK_FAILED 不再自动试，只有玩家点击能试；脱轨失败同规则并冻结；每种原因只记一次 WARN。
- 驱动座：n 只数至少一面接着传动轴（`CraneBaseFaces.shaftAt` 非空）的驱动座；全都没轴 = 自由滑行（"断开传动后顺坡滑下"，验收 14）。
- 同一条线：同轴、同 lateral，且对方锚点脚下的轨块属于本路径（`isRailBlock`）→ 一维非弹性碰撞；"间隔 ≤ 1e-3 且相对速度在逼近"时由实体 id 较小的一方结算双方速度（谁撞谁都一样），扫掠截停只夹位置；不在同一条线 → 对方各格当实心障碍。
- 推力判定：活体（非骑乘、非旁观、脚低于锚点底 + 0.5）贴在结构沿轴端面 0.35 格内、横向/竖向与端面重叠、且朝结构——玩家按水平视线（点积 > 0.7、未潜行；顶着端面时服务端拿不到按键与位移，是对 §3.3"朝结构移动"的修订），其他活体按水平速度朝结构 > 0.01；每个实体只算一次。撞击音效同一结构 10 tick 内至多一次。
- 每 tick 运动逻辑放纯类 `CarriageMotion`（动力学、障碍截停、端点、截断、`holdAtEnd`、`meeting`），世界查询经接口注入，离线可测；实体只负责接线（`RailCarriageMotionDriver`）。
- 删除：原写的"战役基地边界"——`CampaignBases.at` 是逐格查询（该格是否为战役方块），不是区域；战役方块是实心块，前沿扫描已拦住（设计核对 M1，闸门 2 提醒前提有误）。

### 3.11 明确不做
外部结构（Create 轴承/活塞、ControlCraft、TAOV 炮塔）上轨；白名单外方块；带身份状态的船（认领/保险/AI/战役）的迁移；结构与 VS 船之间的碰撞；弯轨/道岔；平滑模式运动接力（P1-2）；客户端交接幽灵（P1-1b）；乘客重新入座（P1-1c）。

## 4 验收（不许删改；要改先在卡上申请）
离线（`tools/ai/test_cvbg_rail1.py`，javac 编译真实生产纯类 + 替身；输出通过数）：
1. `RailPath`：平直 10 节 → 坡度 0；1:4 台阶 12 节 → 中段坡度 = 0.25 ±1e-9；高差 2 → 断线；>256 → 截断；两端外缘位置正确；编码往返相等。
2. `CarriageDynamics`（m 单位 kg）：
   a. 平轨 v=0 无外力 600 tick → s 不变；
   b. 1:4 坡自由、v=0⁺ 时加速度 = g(sinθ − μr·cosθ) ±1e-6；长坡末速 = √(g(sinθ − μr·cosθ)/c) ±2%；
   c. tanθ < μs 的缓坡 → 不动；
   d. 驱动 64 RPM 平轨 → 5 s 内收敛到 2.5 m/s ±1%；1:4 上坡、m = 50 000、1 座 → 2.5 m/s ±1%；
   e. 0 RPM 刹车、1:4 坡、1 座：m = 80 000 → 锁死后 600 tick s 变化 ≤ 1e-9；m = 90 000 → 倒滑；
   f. 推：1000 N 推 m = 1 000 静止平轨 → 动；推 m = 100 000 → 不动；
   g. 撞墙 5 m/s → v = −1.0；0.5 m/s → v = 0；同路径两结构（10 t、5 m/s 撞 10 t 静止）→ 动量守恒、相对速度按 0.2 反向；
   h. 越尽头 → RAIL_END 事件；末节车挡 → 碰撞不变回。
3. `CarriageSweep`：L 形结构沿 ±轴的前沿格集合正确；台阶处检查格包含上一层；障碍在 0.3 格外 → 截到接触点 ±1e-6；他结构间隔判定正确。
4. `ShipEligibility`：§3.5-3 每一条理由各一个正例（被拒、提示文本正确，含座椅实体豁免与白名单列 id）+ 全通过反例。
5. `TransitionLedger`：同一清单平移坐标不变；少一块 / 箱内少一个物品 / 无存储 BE 的 NBT 改一位 / 胶框少一个 → 不等并指出；动能键不同 → 相等；WATERLOGGED 不同 → 不等；有存储 BE 的 NBT 里是旧库存而 handler 是新库存 → 按 handler 计；**大箱子两半 handler 是不同对象但内容相同（合并 54 格）→ 船坞侧按各半自身 27 格计，不重复**；保险库多格共享同一 `ItemStackHandler` → 只计一次。
5a. `MultiblockNbt`：2×2 保险库、3 格高流体罐的 `Controller` 局部 → S0+局部 往返正确；1×1 控制器写哨兵并删 `Controller`；含源 AABB 内 `X/Y/Z` 的其他 NBT 被识别为坐标引用。
6. `RailPose`：任意 q0 选出的 k 使转角最小（含平局取小 k 规则，用例在 ±90°）；平轨落轨后船上滑轨中心 = 地面滑轨中心 + (0,1,0) ±1e-9。
6a. 变回公式：任意 q、COM、S0 下，每个局部格中心经船变换的世界点 = 结构实体渲染同一格的世界点 ±1e-9；安装公式与之互逆 ±1e-9。
7. `RailCarriageFollow`：服务端 TPS 12、20、抖动包序列 → 显示 s 单调不减、追赶 ≤2 倍速、领先等待。
7a. `RailCarriageState` 编解码往返逐字段相等（含 SETTLING 中途与 ON_RAIL）。
8. **变异**（脚本改生产纯类副本后重跑，每个都须让上面至少一项失败，贴输出）：去掉静摩擦判定、去掉驱动前馈、重力取反号、去掉前沿格扫描、去掉 8 格距离判定、去掉倾角判定、去掉"区块未加载即拒"、`TransitionSteps` 里去掉"安装第 7 步校验"、去掉"丢弃前清空方块表"、把"删船失败 → 写回"改成"置 AIR"。
9. **失败注入**（`TransitionSteps` + 替身端口）：安装在第 5、6、7、8、9、10 步各注入失败，变回在第 3、4、5 步各注入失败 → 每次之后（替身世界 + 替身结构 + 替身船）方块、物品、胶总数等于失败前；替身"吞异常后照样 discard"流程必须被同一断言判失败。
9a. `ShipDamageLedger`（真实类）：以 `DELETED_BY_SHIPYARD` 记一次损失后不判为击沉。
10. 类型检查：本卡新增/修改的每个 Java 文件在 mapped Forge 1.20.1-47.2.0 + Create 0.5.1.j-55 + VS 2.3.0-beta.10 类路径下 0 个错误（`check.sh` 输出）。

游戏内（运行待验，交整合卡清单；单人 + 专用服各一次）：
11. 30–300 块、含箱子（满物品）、**大箱子、2×2 物品保险库、多格流体罐（有液体）**、一根带转速的传动轴、一个座椅（坐人）的白名单船：安装 → 平轨推/驱动 → 坡上滑 → 撞停 → 点击变回 → 再安装 → 滑出尽头变回，往返 5 次：方块数、箱内物品数不变，保险库与流体罐往返后仍是一个整体、内容不变，地面无多出的掉落物，服务端日志无 ledger ERROR、无 `ItemEntityGuard` WARN。另：轨上经 Create 可移动存储接口取出半箱物品 → 变回 → 数量正确、无复制（若该接口对本实体不生效，记 N/A 与原因）。
12. 客户端：安装/变回瞬间是否闪（录屏或目视，照实记录；本卡不做交接幽灵）；落轨 1 s 内画面连续不跳（位姿跳变 ≤1/16 格）。
12a. 变回后 1 s 内新船速度与结构变回前速度相差 ≤20%（日志或 F3）。
13. 拒绝路径：TAOV AI 船、已认领船、船上挂展示框/有掉落物、白名单外方块、距离 9 格、船在动、倾角 >30°、区块未加载、目标处有方块/有另一结构——各自提示且世界不变；坐在座椅上安装后玩家坐标在世界范围内（非船坞 2.8e7）。
13a. 未认领船：安装后再变回，新船号的未认领计时沿用旧值；新船名 = 原船名。
14. 1:4 坡、1 个驱动座、0 RPM：质量 < 80 t 的结构停住不溜；质量 > 90 t 的结构倒滑（质量看安装日志）；断开传动后顺坡滑下。
15. 存档：ON_RAIL 静止、ON_RAIL 运动中、SETTLING 中途各存档退出重进 → 可继续、可变回、守恒（同 11 的判定）。
16. `/kill` 结构实体、其他模组调用 `disassemble` → 变回 VS 船而非落块/消失。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：分支 `feat/cvbg-p1-rail1` 头（闸门 3 返修提交，`6839c6fc` 之后一个提交；以 `git ls-remote` 为准）。
- [x] 类型检查：`bash scratchpad/mcenv/check.sh $(git diff --name-only 0509ec8e -- '*.java' | grep -v RadarAddonMod/ClientSetup/RadarAddonContraptionTypes)` → 42 个文件 `errors in given files: 0`；那 3 个文件的既有错误（缺 CBC/geckolib jar）与基线逐条相同（闸门 2/3 审查独立复现）。
- [x] 离线测试：`python tools/ai/test_cvbg_rail1.py` → `RESULT pass=176 fail=0`。
- [x] 变异与失败注入：`MUTATIONS 40/40 caught`；安装 400 组 / 变回 168 组全表失败注入全部守恒（两处窄例外按卡写死并断言 `ROLLBACK_FAILED`）。
- [x] 无吞异常：所有 catch 记日志并带堆栈；唯一不记的是两个端口 `log()` 内的 `catch (RuntimeException ignored)`（日志本身失败时无处可记，约定"不抛"）。新增静态状态：`RailSelection`（登出/换维/停服清）、`PendingShipDeletes`（停服清并逐条 WARN）、`ShipYardCaptureGuard` 取消计数（ThreadLocal 单调计数，只比较差值，无需清）。
- [x] 协议 / 存档键 / 注册 ID 仅新增：方块/物品 `slide_rail`、`slide_rail_drive`；实体 `rail_carriage`；结构类型 `radaraddon:rail_carriage`；实体 NBT `RailState`、`RailPath`、`RailShipName`、`RailUnclaimedSince`、`RailBayProtect`、`RailFromShip`，结构 NBT `RailStorageCells`；实体同步字段（本实体私有）。无新包、无通道协议变更、无 SavedData 字段变更。
- [x] 与整合线冲突：`git merge-tree --write-tree --name-only origin/integrate-20261014 HEAD` → 仅 `AGENTS_HANDOFF.md`（CVBG 行；整合时保留整合线其他行、CVBG 行取分支）。
- [x] TK-016 不变量：1/2/3（一 tick 事务、删不掉不生成、丢弃前清空）、4（只读已加载，未加载不判脱轨）、5/6（BE 按 id、动能剥离、写回两段顺序）、7（基地/工业维拒绝）、8（船号状态迁移或拒绝）、9（`inertiaMassOrNaN`）、10（服务端权威、客户端跟随不外推）、14（`isLiveMinecraftLevel`、客户端类不进服务端路径）、15/16（不施 VS 力、不碰钉哈希 5 类）逐条对照通过；11/12/13/17–21 不涉及。

## 6 结果（执行者填）
### 步骤③ 闸门 3 第 3 轮返修（M3 当 tick 判定）——编译通过（类型检查），运行待验
- 纯类 `CarriageMotion.readDrives` + `DriveProbe`/`DriveState`/`DriveRead`：每 tick 现读驱动节点——节点区块未加载，或节点已加载但没找到轴且三个轴侧邻格有未加载的 → `UNKNOWN`；带轴 → 计入（大 |RPM| 优先，同 `CraneRigDrive.pick`）。`tick`/`lineTick` 新重载吃 `DriveRead`；不起动规则改为"静止、无推力、无带轴驱动，且（驱动未知 或 路径带未加载端标志）"。驱动器改用它（`SlideRailDriveBlock.shaftSidesLoaded` 新增）。
- 新增断言：1:4 坡、0 转刹车稳住 20 tick 后区块卸载，重扫分别在卸载后 0/1/5/19 tick 到来，120 tick 内结构始终不动；`readDrives` 计数与取值规则。变异："未知状态等重扫才生效"。
- 验证：`check.sh` 改动文件 0 错；`RESULT pass=185 fail=0`、`MUTATIONS 43/43 caught`；`workspace.py check` PASS。

### 步骤③ 闸门 3 复核返修（M3、M1 余项）——编译通过（类型检查），运行待验
- 先合入 `origin/integrate-20261014@5c849bb4`（含本分支到 `d6b73da9`；`AGENTS_HANDOFF.md` 保留整合线其他行、CVBG 行用分支），合并后测试同下。
- M3：去掉驱动座读数记忆（重扫截断后失效）。`RailPath` 新增"未加载端"标志（编码第 5、6 位，蕴含截断）；`RailPathScan` 区分三种停因（节点上限 / 真尽头 / 未加载）。`CarriageMotion.tick`：结构静止、无推力、无带轴驱动座且线路某端被未加载截断 → 本 tick 不起动（重启后也成立）。新增断言（1:4 坡静止 40 tick 不动、推力仍能推动、标志往返）+ 变异。TK-016 补"按路径节点读的状态会随路径截断一起消失"。
- M1 余项：`lineTick` 中小 id 一方本 tick 被对方截停且仍在逼近 → 当场结算。新增断言：5 m/s 追 1 m/s，两种 id 顺序都把前车推到 > 2.5 m/s、全程不重叠 + 变异。
- 验证：`check.sh` 改动文件 0 错；`RESULT pass=180 fail=0`、`MUTATIONS 42/42 caught`；`workspace.py check` PASS。

### 步骤③ 闸门 3 返修（H1、M1–M3 + 低项）——编译通过（类型检查），运行待验
- H1：`CarriageSweep.contact` 未被挡时先在前方 `PROBE`=1e-7 探一次，被挡即返回（顶墙稳态不再二分）；面点按方向预算（`faces`）、`CarriageMotion.Leads` 按方向缓存；位姿每个位置只算一次（memo）。新增断言"被驱动顶墙时每 tick 世界查询 ≤ 3×5×前沿格数、停在接触点"+ 变异。
- M1：两结构顺序挪进纯类 `CarriageMotion.lineTick`（小 id 判 `meeting` → `collide` 双方 → `tick` → 只夹位置、保留速度）；驱动器只做映射与回写。新增断言：10 t 5 m/s 撞 10 t 静止，两种实体先后顺序都只结算一次、撞后约 2 / 3 m/s、全程不重叠 + 变异。
- M2：他线结构占格表改为扫掠第一次查询时才建。M3（本轮做法复核未过、已被下一轮替换）：带轴驱动座最后读到的转速按方块位置记在实体里——重扫截断后失效。
- 低：重扫 OK 时清 `derailHeld`；开放端不许自动试时直接按住、不重扫、仅变化时同步；`autoRelease` 兜 RuntimeException（记堆栈、按住、只许点击）；`SlideRailDriveBlock.rpm/hasShaft` 先用 `LoadedBlocks` 判邻格已加载再读轴。推力端面近似、落轨占格、8 m/s 封顶写入 §7。
- 验证：`check.sh` 42 个文件 0 错；`RESULT pass=176 fail=0`、`MUTATIONS 40/40 caught`；`workspace.py check` PASS；§5 自检已勾。

### 步骤③（轨上运动）——编译通过（类型检查），运行待验
- 新纯类：`rail/CarriageMotion`（每 tick：`CarriageDynamics.step` → `CarriageSweep` 前沿格截停（本路径滑轨不挡）→ 端点/截断；`holdAtEnd`、`meeting`、`localDir`、`extents`）、`rail/ReleaseRetry`（自动变回重试规则）。`RailPath` 加截断标志（编码第 3 位、第 4 位；`endAt`/`clampToStops` 截断端按车挡）。
- 游戏侧：`rail/RailCarriageMotionDriver`（重扫/脱轨、带轴驱动座、推力、同线碰撞与他线占格、尽头当场重扫、自动变回与重试、音效限频）；`RailCarriageEntity` ON_RAIL 每 tick 调它，拆出 `U_BLOCK/U_FRAC/SPEED/SAMPLE_T` 四个小同步字段，客户端 `RailCarriageFollow` 跟随；`RailPathScan` 均衡窗口 + 截断判定；`SlideRailDriveBlock.hasShaft`。
- 验证：`check.sh` 改动 Java 文件 `errors in given files: 0`；`python tools/ai/test_cvbg_rail1.py` → `RESULT pass=173 fail=0`、`MUTATIONS 38/38 caught`（新增"14."组：截断端、localDir、extents、1:4 自由下滑、台阶处本路径轨不挡、撞墙截停与 0.2 反弹、开放端变回、车挡、截断端只停不变回、单驱动座平轨达目标速度、驱动顶住开放端时自动变回在 300 tick 内 REFUSED 试 2 次 / ROLLED_BACK 试 1 次、meeting 判定；新变异 6 条）；`workspace.py check` PASS。
- 未做：进游戏验证（验收 11、12a、14、15 运动部分全部运行待验）；§5 自检清单交付前勾。

### 步骤② 闸门 2 第 3 轮返修（N1–N4）——编译通过（类型检查），运行待验
- N1：`DENY` 加 `minecraft:fire`、`minecraft:soul_fire`（提示即"先灭火"）。N3：`DENY` 加 `minecraft:tnt`。
- N2：`WriteOrder.byRank`（稳定）替换 `brittleLast`；`placementOrder` 排名：雕刻南瓜/南瓜灯 0 → 非脆性 1 → 脆性 2。
- N4：`ShipyardBlockWriter.needsReleaseTick`：按钮/压力板、通电的侦测器与避雷针、有输出的标靶、非静止的幽匿感测体写入时排 1 刻；`restoreStates` 写回这类状态后若无计划刻也补排（未通电的侦测器不排，否则会自发脉冲）。
- TK-016：更正"`chunk.setBlockState` 不触发 onPlace"的旧说法（事实 4、不变量 6），补写回顺序不变量与无效试法。
- 验证：`check.sh` 改动文件 0 错；`RESULT pass=151 fail=0`、`MUTATIONS 32/32 caught`（写入顺序断言改为测 `byRank`，含南瓜；拒火/拒 TNT 断言与变异）；`workspace.py check` PASS。

### 步骤② 闸门 2 复审返修（R1–R3 + 低项）——编译通过（类型检查），运行待验
- R1：新纯类 `WriteOrder.brittleLast`，`ShipyardBlockWriter.placementOrder` 按 Create `BlockMovementChecks.isBrittle` 先写非脆、后写脆性格（同 Create `addBlocksToWorld` 两段）；变回 `writeShip` 与安装回滚 `writeBack` 都走；`restoreStates` 保留。
- R2：`writeBack` 对仍在世界里的格回写存储后 `forget` 掉结构里的这格存储（保险库/工具箱的 handler 就是方块实体自己的库存），并记入 `storageReturned`；`reconcileRemainder` 对这些格判"世界保留"。
- R3：`create:display_link` 进 `DENY`。
- 低：丢弃重试包 try/catch、只记一次；往返探针只探白名单内的格、日志按 id 去重；`packetBytes` 拼上 `RailState`/`RailPath` 再量；`deleteReady` 拒绝改用新理由 `NOT_READY`，`path == null` 用 `RAIL_UNREADABLE`；`boxVolume` 按 AABB 本身算（上沿开区间），恰好 64³ 不再被拒。
- 验证：`check.sh` 8 个改动文件 `errors in given files: 0`；`RESULT pass=151 fail=0`、`MUTATIONS 31/31 caught`（新增写入顺序断言与变异、显示链接拒绝断言）；`workspace.py check` PASS。

### 步骤② 闸门 2 返修（Fable 审代码"修后合"，见 §8.2）——编译通过（类型检查），运行待验
- H1：`InstallPortImpl.captureIntoCarriage` 填充后调 `startMoving(level)`（抛异常 = 捕获失败、世界未动）。
- H2：① `TransitionLedger.KINETIC_KEYS` 补 `NeedsSpeedUpdate/AddedStress/AddedCapacity`；② `ShipyardBlockWriter.restoreStates`：全部格写完后，状态被别格 `onPlace` 改掉的同方块格原样再写一次（变回与安装回滚写回都走）；③ 新 `BlockEntityRoundTrip`：安装前对每个非存储 BE 走写入器同一路径（共用 `prepareTag`）在另一位置（1024, y+1, 1024）脱离世界读入再存出，指纹不等或抛异常 → 新拒绝理由 `NOT_ROUND_TRIP` 并列出 id。
- H3：`ReleasePortImpl.setShipPose` 质心取 `centerOfMassInShip + 0.5` 再代入公式与 positionInShip。
- H4：捕获时另存只读快照 `captured`，写回/对账读快照；`removeSource` 后结构表大小变了即抛 → 回滚；扫描叠加 Create `BlockMovementChecks.isMovementAllowed`（自家滑轨除外），不搬的方块按白名单外拒绝。
- M1：变回回滚当场 `deleteShipConfirmed` 删新船（VS 能删未加载船），失败才排队；`PendingShipDeletes` 去掉"已加载"门槛，船表已无则算完成。M2：`packetBytes` 先按 Create `ContraptionData.isTooLargeForSync` 判（超 → 拒），再算字节。M3：移除后把"捕获时含水、现为水"的格静默清掉。M4：`RailCarriageContraption.minimiseGlue` 照抄 Create 裁剪规则，捕获时预裁剪；`ledgerSource` 每次按世界里现存胶实体重算（同规则）；回滚只重生已消失的原胶实体，失败清掉。M5：结构记"捕获时可作存储"的格集合（新 NBT 键 `RailStorageCells`，仅本新实体），`LedgerReader.carriage` 按它分类。M6：`shipStillExists` 改 `VS2ShipOps.shipPresence`，UNKNOWN 按还在。M7：客户端落轨进度单调不减。
- 低：两种滑轨 `PushReaction.BLOCK`；`deleteReady` 前置拒绝（§3.5-1）；`clearAll` 直接清空各挂载 handler（不依赖合并库存）；`ShipYardCaptureGuard` 计被取消的掉落（`ShipYardCaptureDropEvents` 加一行计数），`ItemEntityGuard` 报差值；只认主手且主手空；他结构判定逐格（落点反变换进对方结构局部坐标查表）；包围盒 >64³ 拒（`TOO_LARGE`，不扫描）；变回基点 = positionInShip − 结构中心，任何不超建筑高度的结构都放得下；乘客换算失败兜底到起始轨上方；`released` 实体下 tick 重试丢弃；`RailPath.decode` 坏数据返回 null（不按未校验的节点数分配）；缩放 ≠1 拒（`SCALED`，`VS2ShipOps.hasUnitScale` 新增）；`path == null` 按位置报理由；`VsPhysics` 注释归位。写入器 `moved=true`（§3.6 原写 false）：保留，理由同审查——不触发移动方块以外的放置逻辑。
- 验证：`check.sh` 对全部 21 个改动 Java 文件 `errors in given files: 0`；`python tools/ai/test_cvbg_rail1.py` → `RESULT pass=150 fail=0`、`MUTATIONS 30/30 caught`（新增：解码坏数据、`NeedsSpeedUpdate` 不比较、往返拒绝、64³、缩放；新变异 3 条）；`workspace.py check` PASS。
- 仍运行待验：H1–H3 的游戏内效果（座椅船往返、带转速传动轴往返、变回不偏）、`BlockEntityRoundTrip` 对常见 Create BE 的误拒率、M7 低 TPS 表现。

### 步骤②（游戏侧：方块、结构实体、安装/变回事务、写入器、注册与资源）——编译通过（类型检查），运行待验
- 新增 `transition/`：`ShipToCarriage`（只读收集选中/轨线/船事实/落轨位姿与体积 → `TransitionSteps.install`）、`InstallPortImpl`、`CarriageToShip`（`Cause` = CLICK/DISASSEMBLE/KILL/RAIL_END/DERAIL）、`ReleasePortImpl`、`LedgerReader`、`NbtTree`、`ShipyardBlockWriter`、`ItemEntityGuard`、`PendingShipDeletes`；`transition/rail/`：`SlideRailBlock`、`SlideRailDriveBlock`、`RailSelection`、`RailPathScan`、`RailStorageManager`、`RailCarriageContraption`、`RailCarriageLighter`、`RailCarriageEntity`；`client/RailCarriageRenderer`。只新增：`VsPhysics.inertiaMassOrNaN`，`VS2ShipOps.createEmptyShipAt/positionInShip/centerOfMassInShip/setUnloadedShipPose/setShipSlug`；`RadarAddonContraptionTypes.RAIL_CARRIAGE`。
- 注册（只新增）：方块/物品 `slide_rail`、`slide_rail_drive`（创造栏挨着龙门吊重轨）；实体 `rail_carriage`（`clientTrackingRange` 160 区块、`updateInterval` 1，同 `crane_part` 的范围）；结构类型 `radaraddon:rail_carriage`；渲染器在 `ClientSetup`。资源：方块状态（multipart：轨 + `end_stop` 时挡车器）、模型（沿用 `crane_rail` 外形，驱动轨换安山机壳底座）、物品模型、战利品表、配方（滑轨 8 个；驱动轨 = 滑轨 + 安山机壳 + 传动轴）、中英文语言 10 条。
- 闸门 1 低项处理：`discardCarriage`/`log` 不抛（捕 RuntimeException，Error 照抛）；`relativeForLedger` 已接入两侧取数（`LedgerReader.relative`）；空壳船由 `PendingShipDeletes` 排队删；`RailPath.decode` 坏数据 → 实体记 `broken`（冻结，仍可变回，以当前位置与姿态建船，记 WARN）。
- 补的保护：安装扫描船坞格**含 AABB 上沿**（VS `shipAABB` 上沿是否闭区间未证实，漏一排会随旧船删掉；与 `CampaignGroundTanks.findTel` 同法）；`deleteShip` 前再查船坞 AABB 外扩 1 格全空，否则拒删 → 回滚写回。`SETTLING` 中 KILL/DISASSEMBLE 延到落轨后执行（§3.9-1，不存档，重启丢失记日志）。变回速度 = v·沿坡切向，限 8 m/s；步骤②内 v 恒 0。
- 验证：`check.sh` 对上述 22 个新/改 Java 文件 `errors in given files: 0`（`RadarAddonMod`/`ClientSetup` 的既有错误为缺 CBC/geckolib 等 jar，改前改后错误集逐条相同 123=123）；`python tools/ai/test_cvbg_rail1.py` → `RESULT pass=144 fail=0`、`MUTATIONS 27/27 caught`（纯类未改）；`workspace.py check` PASS。
- 未做：编译游戏 jar、进游戏验证（全部运行待验，含验收 4 座椅豁免、验收 5 三条取数规则、验收 12a 速度是否被物理体采用）；步骤③运动接线。

### 步骤① 闸门 1 返修（Fable 审代码"修后合"，见 §8.2）
- `TransitionSteps` 重写错误处理：世界改动后**任何 Throwable**（校验/复核抛异常、`Error`）都走回滚，`Error` 回滚后再抛（H1–H3、M1）；写回成功后**先清空/丢弃结构再复核指纹**，复核抛异常记 `ROLLBACK_MISMATCH`（H2）；写回失败兜底：清已全写格 → `reconcileRemainder`（源剩余格：结构已接管存储的清世界格，否则从结构剔除）→ 保管结构并 `forgetSourceShip`（M2、M6）；`deleteShip` 抛异常后查 `shipStillExists`，船已不在按已提交（M5）；`guardEnd` 抛异常不盖结果；`createShip` 抛异常也排队删半成品船；变回的 `ledgerTarget` 等包进回滚（H3）。新端口方法：`InstallPort.shipStillExists/reconcileRemainder/forgetSourceShip`；新理由 `CHECK_FAILED`。
- `RailCarriageFollow` 改为**不外推**：目标 = 最新样本，只朝运动方向、≤2 倍速追、停止时 ≤0.2 格/tick 收敛；急停不倒退、任何时刻不超前服务端（H4）。
- `MultiblockNbt.relativeForLedger`：指纹里多方块 `Controller` 改为相对本格偏移、去 `LastKnownPos`（M4，已反编译证实 `MountedFluidStorage.canUseAsStorage` = 仅控制器，非控制器罐格 NBT 进指纹②）。
- `RailPath.isRailBlock`：本路径滑轨不算障碍（M3），真实 `RailPath+RailPose` 1:4 台阶爬坡用例。
- 测试：**全表失败注入**——安装 20 个端口方法 × {RuntimeException, Error} × {第 1、2 次调用} × 5 种底景 = 400 组，变回 14 × 2 × 2 × 3 = 168 组，全部守恒、无两份、守卫配平、保管结构可变回；两处"做不到更好"的组合（清空结构抛异常后丢弃已写回的结构；排队删空船抛异常留下无物品空船）按卡写死为允许并须报 `ROLLBACK_FAILED`。补：俯仰过渡、86 t 刹车靠静摩擦锁死、过零取 0（缓坡上行窗口）、8 m/s 上限、乱序包丢弃、四个前置拒绝、6a 容差收紧到 1e-9、平局改 ±90°。变异只认 FAIL 行。
- 结果：`RESULT pass=144 fail=0`；`MUTATIONS 27/27 caught`（原 10 条 + 审查列出的 9 条未捕获 + M1/M2/M4/M5/M6/M3 等 8 条）；`check.sh` 14 文件 `errors in given files: 0`。
- **移交闸门 2 实测**（不按步骤①完成计）：验收 4 的座椅豁免（游戏侧计数器）、验收 5 的三条取数规则（按各半格子计、`ItemStackHandler` 身份去重、保险库）。

### 步骤①（纯类 + 离线测试 + 变异）
- 新增（全部纯 Java，无 MC 依赖）：`transition/TransitionLedger`、`MultiblockNbt`、`ShipFacts`、`ShipEligibility`、`TransitionOutcome`、`InstallPort`、`ReleasePort`（卡上原称 `TransitionPort`，按安装/变回拆成两个顶层接口）、`TransitionSteps`；`transition/rail/RailPath`、`CarriageDynamics`、`CarriageSweep`、`RailPose`、`RailCarriageFollow`、`RailCarriageState`。测试 `tools/ai/test_cvbg_rail1.py`。
- **离线测试**：`python tools/ai/test_cvbg_rail1.py` → `RESULT pass=149 fail=0`（验收 1、2a–2h、3、4、5、5a、6、6a、7、7a、9、9a 各项；9 为真实 `TransitionSteps` + 替身端口 + 玩具世界，安装 12 种失败注入、变回 8 种）。
- **变异**（验收 8）：`MUTATIONS 10/10 caught`——无静摩擦、无驱动前馈、重力反号、无前沿格扫描、无 8 格距离、无倾角、无未加载拒绝、去掉安装第 7 步指纹校验、丢弃前不清空、删船失败回滚改成置空气。
- **替身注入**（验收 9 后半）："吞异常后照样 discard"流程被同一守恒断言判失败（`9. 'swallow and discard' flow is caught`）。
- **类型检查**（验收 10，步骤①范围）：`check.sh` 对 `transition/**` 14 个文件 → `errors in given files: 0`（mapped Forge 1.20.1-47.2.0 + Create 0.5.1.j-55 + VS 2.3.0-beta.10）。
- 测试发现并修正的设计点：`InstallPort.writeBack` 契约写死"缺失格全写；仍在的格只回写已被接管的存储"——Create `removeBlocksFromWorld` 先整体接管存储再逐格移除，若中途失败，旧写法会把未移除格的物品覆盖成空（玩具世界 REMOVE/REMOVE_STORAGE 用例）。`TransitionOutcome` 的实例判定改名 `isOk()`。
- 未做：步骤②③（游戏侧类、注册、资源）；编译游戏 jar、运行验证均未做。

## 7 风险与未知
- 闸门 2 证实（审查实测，回填）：VS 写入船坞格后质心同步更新；但物理帧按"惯量质心 +0.5"回写变换，故变回必须传 COM+0.5（原"对任意 posInShip 自洽"只在物理接管前成立，已作废）。`shipAABB` 上沿开区间。质量恰为 0 的未加载船永不加载、每 tick 一条 VS WARN → 回滚当场删。
- `BlockEntityRoundTrip` 是脱离世界的读入/存出：读档时就要 level 的 BE 会抛异常而被拒（宁拒不错放）；误拒率运行待验。
- 验收 13"船上有掉落物"的口径（申请澄清，未改 §4）：实体拒绝按 TK-016 8c 只扫船坞坐标，甲板上的掉落物在世界坐标、不触发拒绝；本卡按"船坞内掉落物拒绝"执行。
- 闸门 2 第 4 轮不阻断项：脆性段红石线连接重算可能给发射器/投掷器/音符盒一个瞬时信号（不丢不刷，同 Create 拆解）；幽匿感测体、尖啸体 Create 拆装时不 `load`（Contraption.java:1116-1137），我们 `load` 后是否还响应振动待运行验证，必要时首版拒绝；上轨瞬间挂起的计划刻（延时中的中继器/火把）不随结构保存，变回后可能需手动触发一次，同 Create。
- 给闸门 3：同步数据把整条路径放在一个标签里，运动时不能每 tick 发（拆出小字段）；被 256 节或未加载区块截断的端头不能当"尽头变回"。（原第三条"结构滑进战役基地后会变不回"前提有误，已撤：`CampaignBases.at` 是逐格查询，见 §3.12。）——均已在步骤③落实。
- 闸门 3 记入（运行待验）：推力端面用结构整体沿轴范围、只算偏航——坡上长船推力判定偏差、尖船头旁的空气也算端面；落轨中的结构只占当前插值位置的格、不占落点，20 tick 内别的结构可开进落点；变回继承速度封顶 8 m/s（§3.9），自由下滑更快时验收 12a"相差 ≤20%"达不到，实机按此记录；线路被未加载区块截断时静止结构不自行起动（远处刹车所在区块卸载时不会溜走；代价：没有刹车的坡上静止结构，也要等那头区块加载、或被推/驱动才会起动）。
- 步骤③设计取舍（运行待验）：玩家站在端面前看着结构就会一直推，轻结构会自己滑到尽头变回；`v` 按沿坡速度、`u` 按水平坐标推进（1:4 坡上约 3% 的差，沿用步骤①纯类口径）；同一路径碰撞由小 id 结算，大 id 先动时最多晚一 tick 结算。
- 步骤②其余未证项（运行待验）：捕获 NBT 里仍带存储方块的旧 `Items`，写回时由 `addStorageToWorld` 覆盖（槽数不同则 Create 跳过 → 指纹比对会拦下并回滚）；坐乘客由 Create `removePassenger` 放到座位处站起。
- 未加载 `ShipData` 直写位姿/速度（与 VS 自己组装同法）：速度是否被物理体采用未核实（验收 12a）；VS 是否自动删空船、船对象第几 tick 创建未核实（`PendingShipDeletes` 兜底；停服时队列丢失 → 可能残留无方块空船，记 WARN）。
- 自有捕获不做 Create `capture` 的状态改写：传动轴的 `POWERED_SHAFT` 等原样进结构，其结构内渲染/行为未测；按钮/压力板通电态原样保存，写回后排一次方块刻复位。
- 客户端空窗：没有交接幽灵，安装/变回瞬间预计有 1 帧以上空窗；本卡只记录，不承诺 0。
- 结构与 VS 船无碰撞：船上停着的其他 VS 船在安装后会掉下去（提示玩家，本卡不处理）。
- 崩溃一致性：实体、区块、VS 船数据分开落盘，只保证正常停服无半态；安装方向读档对账只记 ERROR；**变回方向无对账**（崩溃可能两份/零份）。
- 结构生成包 900 KB 上限是估计值；Create 自身"过大不发"的判定凭记忆，未核实。
- 首版结构实体不运行 Create actor（钻头、部署器等在轨上不工作）。
- 坐标引用检测是启发式（只认 `X/Y/Z` 复合标签且落在源船坞 AABB 内），长整型编码坐标认不出——白名单只含 `minecraft`/`create` 降低风险，仍可能漏（运行待验）。
- 白名单很严：首版只收 `minecraft`/`create` 方块与两种滑轨，大多数改装船会被拒；放宽留给 P1-ID。
- 未认领船在轨期间不计 24 h 回收（计时冻结在实体里），属设计取舍。
- 首版拒绝"已认领/绑定/投保"的船：船坞部署的玩家船暂不能上轨，迁移放 P1-ID 卡（**用户 11-12 已同意**，经整合会话转达）。
- 推力按 1000 N/人：一人约推得动 ≤8.5 t，大船推不动（物理上合理，数值可配）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
### 8.1 Fable 审卡
- 会话 `session_01AcTM7QkkKDEx7Pg6RDLnJd`；配置/实际服务模型均为 `claude-fable-5-2`；审的是 `594bf140`。
- **结论：修后可开工**（阻断 2、高 8、中 10、低若干）。处理（第 2 轮修订，本版）：
  - B1 驱动伺服与验收互斥、推力过小 → §3.3 前馈 + 刹车锁死 + 数值重定；验收 2d/2e/2f/14 改为可证伪的质量门槛。**已修**。
  - B2 `capture` 改写方块 → §3.5-5 自有捕获，指纹全按完整状态。**已修**。
  - H1 校验在删船后 → §3.5-7、§3.9-4。**已修**。
  - H2 物品真相源提取 → §3.7-③。**已修**。
  - H3 写入器缺动能/BE id/同步/光照 → §3.6。**已修**。
  - H4 座椅与实体拒绝互斥、船坞坐标泄漏 → §3.5-3/9、验收 13。**已修**。
  - H5 失败注入测不到生产事务 → `TransitionSteps` + `TransitionPort`，验收 8/9。**已修**。
  - H6 手写黑名单 → 白名单。**已修**。
  - H7 存档往返/崩溃对账 → 验收 7a/15、§3.10、§7。**已修**。
  - H8 `inertiaMass` 回落 100 t → `inertiaMassOrNaN`。**已修**。
  - M1 结构间碰撞、M2 新认领区块例外、M3 包体积、M4 `disassemble/kill`、M5 守卫 finally、M6 自写掉落物守卫、M7 速度继承与限速、M8 结构态改箱子、M9 分步闸门、M10 倾角 → §3.0/3.3/3.4/3.5/3.6/3.8、验收 11/12a/13/16。**已修**。
  - 低：路径/行号、船名迁移、选中复核、`PendingShipDeletes` 停服、未认领计时冻结、扳手切车挡 → **已修**。V5（静默写入是否更新质量）已补证（§2.1）。
- 审查要求"改完后只需复审 §3.2–3.4 与 §4 的差异"：已送同一会话复审。
- **复审（`0fe3427f`）结论：修后可开工**；上轮全部阻断/高项确认已修；新增 N1（高，多方块/绝对坐标 NBT）、N2（高，大箱子 handler 去重）、N3（中，守卫范围）、N4（中，基线过期）+ 3 条低项 → 本版已修（§2.1 C7、§3.5、§3.6、§3.7、§3.9、验收 5/5a/11、§7）。审查明示"改进卡后即可开工步骤①，不需第三轮审卡，闸门 1、2 核对"。
### 8.2 Fable 审代码
**闸门 1（`6b63ede8`）**：会话 `session_01AcTM7NY2HPvit2tvUtCiLt`，配置/实际服务模型均为 `claude-fable-5-2`。结论 **修后合**（复审一次）。交付物核对通过（推送、基线 `0509ec8e`、范围、试合并无冲突、实跑 149/10）。逐条：1/2a–d/2f/2g/5a/7a/8/9a 完成；2e/2h/3/4/5/6/6a/7/9 部分。问题：H1 安装校验抛异常 → 整船丢；H2 回滚复核抛异常 → 两份；H3 变回 `ledgerTarget` 抛异常 → 两份；H4 客户端跟随冲过头再倒退；M1 只接 RuntimeException；M2 移除一半 + 写回失败 → 方块两份；M3 真实台阶被自家轨挡死；M4 非控制器流体罐指纹必不等；M5 删船抛异常一律当没删；M6 保管结构永远变不回；低若干；另列 9 条未捕获变异。→ 已全部修（§6"闸门 1 返修"），待复审。
**闸门 1 复审（`6d6869da`）**：同一会话，`claude-fable-5-2`。结论 **通过**，可进步骤②。H1–H4、M1–M6、测试缺口逐条确认已修；实跑 `pass=144 fail=0`、`MUTATIONS 27/27`；全表注入与两处窄例外认可；149→144 不是放宽（逐例并入全表、验收 7 断言更严）；§3.4/§4-6 平局措辞更正不算删改验收。审查环境无 mapped jar，`check.sh` 以执行者报告为准。
**移交闸门 2 的低项**：① 删船被拒且写回失败时保管结构旁留空壳旧船——`forgetSourceShip` 的游戏实现排队删它或至少 WARN；② 端口 `discardCarriage`/`log` 必须守"不抛异常"，否则外层 catch 会二次回滚——加"已回滚"标记或守住约定；③ 提交后迁移抛 `Error`：入口按"已提交"处理，不得再回滚；④ `RailPath.decode` 坏数据仍抛异常——实体读档兜住；⑤ `relativeForLedger` 必须真的接进两侧指纹（验收 11 实测）；⑥ 验收 4 座椅豁免、验收 5 三条取数规则按未完成项核对。
**闸门 2（`e69a9631`）**：会话 `session_01AcTM7NU2vapw2aXueEHrf1`，配置/实际服务模型均为 `claude-fable-5-2`。结论 **修后合**（复审一次，修前不进步骤③、不交整合）。独立复现：类型检查 21 文件 0 错、既有错误集逐条相同；`144/0`、`27/27`；试合并 `integrate-20261014@3cfa2e70` 无冲突。
- 高：H1 带 Create 执行器方块（座椅、发射器、钻头…）`writeNBT` 空指针 → 永远装不上（未调 `startMoving`）；H2 新写入动能 BE 带 `NeedsSpeedUpdate`、红石链接 `LastKnownPosition`、信标 `Levels`、`onPlace` 写入顺序改状态 → 装得上、永远变不回；H3 VS 惯量质心以方块中心为整数、物理帧用"质心 +0.5" → 变回偏半格；H4 Create 移除时会从结构表删掉"世界已不符"的格（活塞头带走底座）→ 回滚写回漏格丢方块。
- 中：M1 质量恰为 0 的未加载船永不加载 → `PendingShipDeletes` 等不到；M2 900 KB 字节闸 ≠ Create `isTooLargeForSync`（计量约 8–9 倍）→ 客户端看不见结构；M3 含水方块留水 → 删前复查拒删 → 必回滚；M4 Create 移除时裁剪/丢弃胶框 → 计数不等、回滚丢胶；M5 无效挂载存储不存档 → 重载后两侧取数口径不对称；M6 `shipStillExists` 走每 tick 缓存；M7 落轨进度客户端自跑、低 TPS 回跳。
- 低：滑轨缺 `PushReaction.BLOCK`；缺 `deleteReady` 前置；`clearAll` 未生成实体时空指针；`ItemEntityGuard` 在捕获守卫内恒 0；空手判定按当前手；他结构判定用整个旋转立方体；扫描无体积上限；新船 S0.y 越界；乘客无兜底位置；丢弃失败留空壳；`decode` 不校验节点数；未拒缩放船；`path == null` 理由错；`VsPhysics` 注释错位；写入器 `moved=true` 与 §3.6 不同（审查认为更好，记一笔）。
- 顺带证实：VS `shipAABB` 上沿开区间（多扫一排无害）；写入船坞格后质心同步更新；VS 自动删"已加载且质量 <1e-8"的船，质量恰为 0 的未加载船永不加载。闸门 3 提醒见 §7。
- 验收：10 完成；11 未达成（H1/H2/H3）；12 部分；12a、13a、16 运行待验；13、15 部分；移交 4 被 H1 挡住、5 静态核对通过。
→ 已全部修（§6"闸门 2 返修"），待复审。
**闸门 2 复审（`0e2f4321`）**：同一会话，`claude-fable-5-2`。结论 **修后合**（仍未过）。H1/H3/H4/M1–M7/低项确认已修；实跑 150/0、30/30，类型检查 0 错，试合并 `adec6298` 无冲突。遗留：R1（高）写入顺序——脆性方块先于支撑块写入自毁，变回必回滚、回滚写回丢块（审查说明上轮建议的"第二遍恢复状态"本身不够）；R2（中，本轮引入）回滚 `emptyAll` 清掉仍在世界里的保险库/工具箱共享库存；R3（中/低）显示链接 `Source` 被当动能键清掉；低项 5 条。R1、R2 修后只复核这两处。→ 已修（§6"闸门 2 复审返修"），待复核。
**闸门 2 第 3 轮（`30eb2cd3`）**：同一会话，`claude-fable-5-2`（回信卡在该会话的发信权限确认，结论从其记录读取）。结论 **修后合**：R2 ✅；R1 脆性族 ✅（实测红石线先于脚下方块 0/100）；复现 151/0、31/31，试合并 `adec6298` 无冲突。放行条件 N1（中）：火不在 Create 脆性表、过得了 `isMovementAllowed`，先于支撑写入在 `onPlace` 自毁 → 永远变回不了（45/100 位置）。低：N2 雕刻南瓜补全傀儡图样（每次回滚并在船坞留傀儡）；N3 TNT 挨着带电红石线可被重算的连接点燃；N4 `restoreStates` 写回被复位的 POWERED 却无计划刻 → 常亮；要求 TK-016 补不变量/无效试法。修完只看那一个提交。→ 已修（§6"闸门 2 第 3 轮返修"），待复核。
**闸门 2 第 4 轮（`d6b73da9`）**：同一会话，`claude-fable-5-2`。结论 **合（闸门 2 通过）**，步骤③可开工；整合仍等闸门 3。N1–N4、TK-016 核对通过；复现 151/0、32/32；试合并 `integrate@3f6260ad` 代码无冲突，仅 `AGENTS_HANDOFF.md` CVBG 行文字冲突（整合时保留整合线 SHD-2 行、CVBG 行用分支最新）。不阻断、记入 §7：红石线重算给发射器/音符盒瞬时脉冲；幽匿感测体/尖啸体 Create 特殊处理（不 load），我们 load 后是否还响应待运行验证；挂起计划刻不随结构保存；§5 自检清单交付前勾上并贴输出。
**步骤③设计核对（`1d01305e` 的 §3.12）**：同一会话，`claude-fable-5-2`。结论：改完 1 高 4 中再写（卡上文字级，不再送审卡，闸门 3 按改后口径核）。H1 自动变回失败无冷却 → 每 tick 烧船号/船坞认领；M1 战役基地边界前提有误（逐格查询）→ 删；M2 滑动窗口下"同一路径"不成立、小 id 静止时无人结算；M3 重扫读不到（未加载）不能判脱轨；M4 无轴驱动座应算自由滑行。低：尽头变回前当场重扫、`T` 用 LONG、客户端 tick 内取样、推力排除骑乘/旁观、音效限频、重扫错开、§3.8 注明以 §3.12 为准。→ 已全部改入 §3.12 与代码。
**闸门 3（`6839c6fc`）**：同一会话，`claude-fable-5-2`。结论 **修后合**（修完只复核这四处）。复现：类型检查 0 错、173/0、38/38，试合并无代码冲突。H1 被顶在方块上时每 tick 完整二分（3540 格坡底顶墙 10.2 ms/tick，稳态持续）；M1 同线相撞不结算（截停时把速度改成对方的，`meeting` 永不成立，动量 50000 → 0）；M2 邻近结构占格表每 tick 重建；M3 刹车/驱动座区块卸载后 n=0，坡上结构溜走、开放端自动变回。低：`derailHeld` 只置不清；顶在开放端被按住时每 tick 重扫并发同步；自动变回在实体 tick 里跑需兜异常；读轴走 `shaftAt` 可能同步等区块；推力端面用整体包围且只算偏航；落轨中只占插值格；变回速度封顶 8 m/s 与验收 12a。→ 已修（§6"闸门 3 返修"），待复核。
**闸门 3 复核（`ac896628`）**：同一会话，`claude-fable-5-2`。结论 **修后合**（修完只看两处）。H1 ✅（3540 格坡底顶墙 10.2 → 0.15 ms/tick，停点不变）、M2 ✅、低项 ✅；复现 176/0、40/40，试合并 `integrate@5c849bb4` 无代码冲突。遗留：M3 记忆只管到下一次重扫（路径在未加载处截断后节点消失，最多 1 秒后照样溜走）——推荐改为"线路被未加载截断、结构静止无推力无带轴驱动时不起动"；M1 余项：追上仍在运动的结构时是否结算取决于 id（小 id 只在 tick 开始判间隔，前车每 tick 先走开）——建议小 id 被截停且仍逼近时当场结算。另请确认：整合线 `5c849bb4` 已含本分支到 `d6b73da9`（步骤②状态，合并提交 `b01c1225`）——执行者注：这是用户 11-14"他们做过的都合线"的指示、经整合会话执行，合入的是闸门 2 已过的步骤②，步骤③仍等闸门 3。→ 已修（§6"闸门 3 复核返修"），待复核。
**闸门 3 第 3 轮（`a746e70f`）**：同一会话，`claude-fable-5-2`。结论 **修后合**（只看 M3 一处）。M1 余项 ✅（撞静止 / 追运动 / 驱动顶自由车三种情形四种 id 顺序结果一致、不重叠）；复现 180/0、42/42，试合并 `integrate@6e4ca883` 无冲突；分支相对整合线净改动只有步骤③自己的 12 个文件。M3 仍差一步：规则只看路径"未加载端"标志，而标志要等重扫才写（最多旧 20 tick）——刹车区块刚卸载、重扫前结构当 tick 就起动，起动后规则不再适用（实测重扫在卸载后 1/5/19 tick 都滑走，0 tick 才不动；读档同理）。建议驱动节点读不到或轴侧邻格未加载记"未知"，规则改"未知或未加载标志"，放进纯类加时机断言。→ 已修（§6"闸门 3 第 3 轮返修"），待复核。
**闸门 3 第 4 轮（`b55c1af3`）**：同一会话，`claude-fable-5-2`。结论 **合（闸门 3 通过）**，闸门 3 问题全部关闭。复现 185/0、43/43（新变异被时机断言抓到），类型检查 42/45 文件 0 错、另 3 个与整合线逐字相同；试合并 `integrate@21e2c3e2` 无冲突、合并树同样 185/0、43/43。M3 ✅：每 tick 现读、未知判定、规则含"未知或未加载端"；审查自测"刹车稳住→卸载→重扫→重新加载→再重扫"整周期、重扫滞后 0/1/5/19 tick 全程不动；无轴且邻格已加载照样自由下滑（验收 14 末句成立），未知但有推力推得动，带轴驱动 + 未知节点照常驱动。验收 1–10 完成，11–16 全部运行待验（上线前单人与专用服各跑一次）。待办：整合线停在 `a746e70f`（`21e2c3e2`），须合入 `b55c1af3` 后再构建部署；已部署 jar 不含滑轨代码。
