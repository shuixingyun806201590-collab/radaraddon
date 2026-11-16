# AIRC：接上真 VS 才看得到的问题（2026-11-16）

状态：容器里真 Forge 47.2.0 + 真 VS 2.3.0-beta.10 跑过；用户整合包未验。任务卡：`docs/ai/tasks/2026-11-16-airc3a-dry-cabins.md`。

## 结论
用“同签名的假船”在真 Forge 里跑，能验混入、分舱、同步、存档；**验不了任何与 VS 自己的混入、同步时序、物理有关的事**。这轮四个真问题里三个只有真 VS 才出现，其中一个独立审查读了 VS 反编译代码仍判成“没问题”。

## 坑
1. **VS 把世界的水也写进实体的流体高度表**。`water_in_ships_entity.MixinEntity` 注入在 Forge `updateFluidHeightAndDoFluidPushing()`（无参）开头，用 `transformFromWorldToNearbyShipsAndWorld` 对“附近每条船 + 世界本身”各算一遍并 `setFluidTypeHeight`。所以在带 Predicate 的重载开头取消、只“取较大值”不够：表里已经有世界的水。要先清表（船上自己的流体方块除外）。现象：干舱里的猪 `isInWater = true`。
2. **客户端的船方块是整区块到的**。船刚装配、刚进视野时，客户端先知道有这条船（甚至区块对象已在），方块随后整块到达，不经过 `LevelChunk.setBlockState`。只靠方块变更标脏的话，客户端会一直用读早了的结果（空船体）。要听 `ChunkEvent.Load`，并且读到空船体要定时再读。现象：服务端一切正常，客户端没有舱、海面穿舱，直到船上有方块变化。
3. **往深度缓冲写“遮罩”会挡住之后画的自己的东西**。遮海面在海平面写深度，舱里低于海面的水面在它之后画就全部深度失败。自己的水要在遮罩之前画；原版粒子在遮罩之后，穿过海平面看会被挡（水花因此自己画）。
4. **世界的水在船窗外没有面**。原版水只在与非水方块相邻处有面；VS 船的玻璃不在世界里，窗外的水邻居都是水。镜头在干舱里又没有水下雾，于是水线下的窗看出去是空气。要自己在透明水密方块 / 对外开口后面画水面（`block/water_overlay`，朝干的一侧，裁到水位以下）。
5. **常驻的力不要走共用的“保持”施力器**。那里新值整体替换旧值、任何大于 1 N 的力都会唤醒 QoS 冻结的船。常驻载荷用自己的 `ShipForcesInducer`（`setAttachment`，物理线程每步施加，`physShip.isStatic()` 跳过）。力矩用物理线程当步的 `ShipTransform` 算：`arm = rot * (形心 − positionInShip)`。
6. **VS 装配后船坞里的 y 与世界里相同**，x、z 才搬到远处；装配时刻的 `worldToShip` 不能拿来定位方块（质心随后重算），用 `ship.getShipAABB()`。

## 怎样在容器里跑真 VS
- Modrinth 可下：`valkyrienskies-120-2.3.0-beta.10.jar`、`kotlinforforge-4.11.0-all.jar`；Forge 安装器装服务端 / 客户端库。Krunch 的 linux x64 原生库在 VS jar 里，能起。
- 测试模组 = 仓库里 airc 的真源码 + 真 `VsFloodInducer` + 一个直接调 VS API 的 `VsPhysics`（十来个方法）+ 测试驱动；对官方名编译，再用 ForgeAutoRenamingTool 改成 SRG 名。VS jar 解开后的目录、`META-INF/jars/*.jar`、KFF jar 根目录（kotlin 标准库）进编译类路径。
- 客户端：`xvfb-run` + `LIBGL_ALWAYS_SOFTWARE=1`，`--quickPlaySingleplayer` 直进存档，测试驱动自己造船、凿洞、`Screenshot.grab`。一轮约 2 分钟。
- 造船：`ShipAssemblyKt.createNewShipWithBlocks(中心, DenseBlockPosSet, level)`；造完把原位置补回水。
- 适配层与驱动的源码在 `tools/ai/airc/realvs/`。

## 无效试法
- 读 VS 反编译代码判断“混入不冲突”（漏看 `AndWorld`）。
- 在替身船所在的同一片世界水里测眼睛 / 镜头（世界的水会被当成“船上自己的流体”，要把替身的方块放到别处）。

## 回归保护
`tools/ai/airc/realvs/` 的驱动每秒记：龙骨高度、横倾、各舱水量、猪是否在水里；凿洞前猪必须不在水里、镜头 `FogType.NONE`、客户端 `report` 有舱。
