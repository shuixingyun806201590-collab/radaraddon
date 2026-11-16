# VS 2.3.0-beta.10 取证摘要（AIRC，2026-11-15）

来源：Modrinth `https://cdn.modrinth.com/data/V5ujR2yw/versions/qK4XQIdv/valkyrienskies-120-2.3.0-beta.10.jar`，sha1 `967582ebe64132988052626b22c2305b4fc0733f`。方法：`unzip` + `javap -p`。只记签名，不含反编译代码。

## 浮力相关符号（全包搜索）
- 含 `buoyan` 的类只有 4 个：`physics_api/PhysicsBodyReference`、`physics_api/dummy_impl/DummyPhysicsBodyReference`、`core/impl/game/ships/PhysShipImpl`、`physics_api_krunch/KrunchNativeRigidBodyReference`。
- 含 `pocket` 的类：0 个。
- `PhysicsBodyReference`：`double getBuoyantFactor()` / `void setBuoyantFactor(double)`、`boolean getDoFluidDrag()` / `void setDoFluidDrag(boolean)`、`addInvariantForceToNextPhysTick(Vector3dc)`、`addInvariantTorqueToNextPhysTick(Vector3dc)`、`addInvariantForceAtPosToNextPhysTick(Vector3dc, Vector3dc)`、`boolean getAABB(AABBd)`。
- `physics_api/voxel/Lod1LiquidBlockState`：字段 `boundingBox`、`float density`、`float dragCoefficient`、`Vector3f fluidVel`。液体密度与阻力是按液体方块状态登记给原生库的；怎样与船体素相交在 native 内，Java 侧不可见。
- `KrunchPhysicsWorldSettingsc`：只有求解器参数（subSteps、iterations、collisionCompliance 等），没有浮力或重力开关。

## 施力接口（内置 `META-INF/jars/api-1.1.0+cf6990a85d.jar`）
- `PhysShip`：`getId`、`isStatic/setStatic`、`getBuoyantFactor/setBuoyantFactor`、`getDoFluidDrag/setDoFluidDrag`、`getTransform`、`applyInvariantForce(Vector3dc)`、`applyInvariantTorque(Vector3dc)`、`applyInvariantForceToPos(Vector3dc, Vector3dc)`、`applyRotDependentForce/Torque/ForceToPos`。
- `ShipForcesInducer`：`void applyForces(PhysShip)`；默认方法 `applyForcesAndLookupPhysShips(PhysShip, Function1<Long, PhysShip>)`。
- `ShipInertiaData`：`getMomentOfInertiaTensor()`、`getCenterOfMassInShip()`、`getMass()`。
- `PhysShipImpl`：力先入 `invForces / invTorques / invPosForces` 等队列，`applyQueuedForces()` 刷入刚体（本模组 `MixinPhysShipApplyQueuedForces` 已钩此处）。

## 方块变化入口
含 `onSetBlock` 的类：`mod/mixin/world/chunk/MixinLevelChunk`、`mod/common/BlockStateInfo`、`core/apigame/world/ShipWorldCore`、`core/impl/game/ships/ShipObject*`、`ShipObjectWorld`。即 VS 自己从 `LevelChunk` 写方块处通知船；AIRC-3 选定钩点时再取调用链。

## 质量表（`data/valkyrienskies/vs_mass/*.json` 抽样，kg/格）
iron_block 7840、copper_block 8960、netherite_block 89680、stone 2600、deepslate 2900、concrete 2360、terracotta 2000、glass 2000、glass_pane 250、oak_planks 600、wool 450、stone_slab 1300、stone_stairs 1950。

## 未证
- 原生浮力公式；`buoyantFactor = 0` 是否完全关闭原生浮力；此时流体阻力是否仍工作。
- 重力常数：含 `gravity` 字样的只有混淆类与 `KrunchNativePhysicsWorld*`，数值未取到；AIRC-3 从 `VsWheelInducer` 现用口径与实机标定确认。

## 实体水中判定与相机（2026-11-15 补，给“水下舱内无水”）
来源同上（`javap -p -v` 与包内 refmap `valkyrienskies-refmap.json`、`valkyrienskies-120-common-refmap.json`）。
- `mod/forge/mixin/feature/water_in_ships_entity/MixinEntity`（目标 `net.minecraft.world.entity.Entity`）：
  - `getFluidStateRedirect(Level, BlockPos, Operation<FluidState>)`：MixinExtras `@WrapOperation`，包住 `Level.getFluidState(BlockPos)`（`m_6425_`）；refmap 里登记的目标方法有 `updateFluidOnEyes`（`Entity.m_20323_()V`）。
  - `fluidHeightOverride(FluidState, BlockGetter, BlockPos, Operation<Float>)`：包住 `FluidState.getHeight`（`m_76155_`）。
  - `afterFluidStateUpdate(CallbackInfo)`：`@Inject`，常量池里有 `HEAD`；用到 `setFluidTypeHeight(FluidType, double)`、`isPushedByFluid`、`getFluidMotionScale`、`getDeltaMovement / setDeltaMovement`（`m_20184_ / m_20256_`）。即 VS 2.3 把**船坞里的水**算进世界里实体的流体高度与推力。
- `mod/mixin/feature/fluid_camera_fix/MixinCamera`（目标 `net.minecraft.client.Camera`）：`@WrapOperation` 包住 `getFluidInCamera`（`m_167685_()Lnet/minecraft/world/level/material/FogType;`）里的 `BlockGetter.getFluidState`。
- VS 2.3 内置 `META-INF/jars/mixinextras-forge-0.2.0.jar`。
- 结论（给 AIRC-3 的设计输入，未实现）：VS 2.3 只处理“船坞里有水方块”的情形，不处理“船的舱在世界的海水里应当是干的”。要做舱内无水，需要自己在 `Entity` 的流体状态更新之后、`Camera.getFluidInCamera` 返回之后改写结果；用 `@Inject`（不依赖 MixinExtras）即可与 VS 的 `@WrapOperation` 共存。Forge 的 `updateFluidHeightAndDoFluidPushing()` 无参版本与 `forgeFluidTypeHeight / forgeFluidTypeOnEyes` 的确切签名本容器没有 Forge 映射包，未取证，开 AIRC-3 卡前要取。

## Forge 与 Oculus（2026-11-15 补，给舱内无水与水体效果）
- Forge 1.20.1-47.2.0 userdev（`maven.minecraftforge.net/.../forge-1.20.1-47.2.0-userdev.jar`，sha1 `96baab22df9f81e97e173c6f25c7594cec23b355`），`patches/net/minecraft/world/entity/Entity.java.patch`：
  - `m_20073_`（updateInWaterStateAndDoFluidPushing）开头 `forgeFluidTypeHeight.clear()`，再调 `m_20074_`；
  - `m_204031_(TagKey, double)` 改为先调 `updateFluidHeightAndDoFluidPushing()`，再按 `isInFluidType(WATER_TYPE)` 返回；
  - 新增 `public void updateFluidHeightAndDoFluidPushing(Predicate<FluidState> shouldUpdate)`（Forge 方法，不混淆），末尾对每种流体 `setFluidTypeHeight(fluidType, 高度)`；
  - 字段 `protected Object2DoubleMap<FluidType> forgeFluidTypeHeight`、`private FluidType forgeFluidTypeOnEyes`；`m_20323_`（updateFluidOnEyes）里先置 `EMPTY_TYPE`，眼睛在流体内时置为该流体的类型。
- Oculus 1.8.0（Modrinth，sha512 前 16 位 `1bb4ac77400d6684`，与 SHD-2 卡记录一致）：
  - `pipeline/programs/ShaderKey` 有 `TERRAIN_SOLID / TERRAIN_CUTOUT / TERRAIN_TRANSLUCENT / MOVING_BLOCK`、`HAND_WATER_BRIGHT / HAND_WATER_DIFFUSE` 等；
  - `vertices/BlockSensitiveBufferBuilder`：`beginBlock(short, short, int, int, int)`、`endBlock()`；`vertices/ImmediateState`：`isRenderingLevel`、`renderWithExtendedVertexFormat`；
  - `shaderpack/materialmap/WorldRenderingSettings.INSTANCE.getBlockStateIds()`：`Object2IntMap<BlockState>`（光影包 `block.properties` 给方块状态的编号）。
  - 推断（未证，AIRC-4 开卡前要读 Oculus 的 `MixinBufferBuilder` 与 BSL 的 `gbuffers_water` 核实）：用方块半透明层自绘的面，若经 `beginBlock` 标上“水”的编号，会被光影包按真正的水处理（折射、反射、水下吸收）。
- 上条推断的核实（2026-11-15）：
  - Oculus `iris/mixin/vertices/MixinBufferBuilder`：字段 `extending`、`iris$isTerrain`、`currentBlock`；`beginBlock(short block, short renderType, int x, int y, int z)` 写入 `currentBlock / currentRenderType / currentLocalPos*`；`iris$beforeNext`（每个顶点结束前）在 `extending && iris$isTerrain` 时把 `currentBlock` 作为 short 写进顶点（`m_5586_(int, short)`），即 `mc_Entity`。所以用 BLOCK 顶点格式自绘、绘制前调 `beginBlock(编号, …)`，顶点会带上该方块编号。
  - BSL v8.4（Modrinth `BSL_v8.4.zip`，sha512 前 16 位 `f7e9c8af14f674d2`，与 SHD-2 卡同一个包）：`shaders/block.properties` 的 `block.10300 = minecraft:water minecraft:flowing_water`；`shaders/program/gbuffers_water.glsl:749` `blockID = int(mod(max(mc_Entity.x - 10000, 0), 10000))`，`:244` `water = float(mat > 0.98 && mat < 1.02)`；`:623` 在“眼睛不在水里且该面是水”时做水后的吸收与雾；`composite.glsl:262` 在 `isEyeInWater == 1` 时做整屏水下处理。
  - 仍未证：`extending / iris$isTerrain` 对“世界渲染阶段里从 `MultiBufferSource` 取的 `RenderType.translucent()` buffer”是否为真（`ImmediateState.renderWithExtendedVertexFormat` 何时置位）；方块半透明层的自绘在 Oculus 下落到 `TERRAIN_TRANSLUCENT` 还是 `MOVING_BLOCK`。AIRC-4a 开卡前读 `iris$extendFormat`、`ShaderMap` 的调用点核实。
