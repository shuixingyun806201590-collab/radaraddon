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
