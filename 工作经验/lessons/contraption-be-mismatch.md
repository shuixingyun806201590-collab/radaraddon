# 吊舱发射 KH38 后每 tick 崩服：接触结构挂架换块带错方块实体

- 状态：根因已由真实 ContraptionBlockEntitySwap 替身复现（旧代码造出错配实体）；游戏内复测待验（2026-10-25）
- 适用范围：Create 0.5.1 接触结构上的面包挂架 / Fleet 发射架换块；服务端（单人内置服同样）
- 检索词：ClassCastException MissilerackBlock FleetLauncherBlock FleetLauncherBlockEntity.kind samAt denyReason eoFireReady 挂架换块 错配BE loadStatic
- 来源：玩家崩溃包 10-25 18:48（build d57c1736，main=363）；日志 `[LaserPod] fire rack=… kind=5` 后 3 s 崩；测试 `tools/ai/test_launcher_entity_mismatch.py`

## 事实与根因
- 栈：`LaserTargetingPodBlockEntity.eoFireReady → MunitionLoad.denyReason → samAt → FleetLauncherBlockEntity.kind()` 把方块强转成 FleetLauncherBlock，而那格是面包激光导弹架 MissilerackBlock。
- 接触结构换块（装弹 `ContraptionRackAccess` 第 447 行附近、发射后 `nextAfterFire`）沿用旧 `StructureBlockInfo.nbt`；`ContraptionBlockEntitySwap.sync` 用 `BlockEntity.loadStatic`，**类型取自 NBT 的 id 而不是方块**，于是激光导弹架下生成了 FleetLauncherBlockEntity。吊舱每 tick 查挂架 → 每 tick 崩。
- 未知：玩家这格具体经历的换块序列（日志没有逐次换块记录）；修复覆盖所有沿用旧 NBT 的换块点。

## 修复与无效尝试
- `ContraptionBlockEntitySwap.fit`：NBT 只有能载成"对该方块有效"的实体才沿用，否则用新方块的新实体 NBT（保留 ForgeData）；`sync`、装弹、发射后换块都先 fit。
- `ContraptionRackAccess.blockEntityAt`：发现错配就按方块重建实体并写回 fit 后的 NBT（已中招的存档自愈）。
- `FleetLauncherBlockEntity.intact()`；`kind()` 不再强转（错配时返回上次的类型）；`advance`/`reconcile`/渲染/`samAt` 对错配实体直接跳过。
- 不采用：catch ClassCastException（掩盖错配，实体仍错，存档重载照样坏）。

## 下次如何验证
1. `python tools/ai/test_launcher_entity_mismatch.py`（9 项）；`--old` 在旧代码上失败（造出 fleet_launcher）。
2. 游戏：接触结构上空挂架装 KH38 → 吊舱发射 → 再装激光导弹 → 吊舱继续瞄准，不崩；存档重进仍不崩。
3. 用该玩家存档进入：之前错配的挂架被自愈为激光导弹架实体。

## 定位入口
`contraption/ContraptionBlockEntitySwap#fit/sync`、`bread/cannon/ContraptionRackAccess#blockEntityAt/tryInsertAt/fireHitNow`、`fleet/FleetLauncherBlockEntity#intact/kind`、`munition/MunitionLoad#samAt`
