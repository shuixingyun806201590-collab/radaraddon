# 服务端性能补丁（VS 2.3 地形转换 / ControlCraft 同步）

2026-10-21，用户要求“不损害游戏效果”地优化，并做 ControlCraft 补丁和 VS 2.3 地形转换优化。证据来自 spark NesnlCCoTj（35 分钟，7 人）。两项都只改服务端；编译待 Grok，实机待验。

## VS 2.3 `toDenseVoxelUpdate`（456272e9）
- 热点：VS 加载区块时，对一个 section 的 4096 个体素逐个查 `BlockStateInfo` 缓存。
- 做法：`vs2/VsDenseTerrainFast` 以 HEAD mixin 接管。builder 调用、体素顺序、`?.second ?: air` 兜底都不变；同一状态只查一次。
- 自检：前 64 个 section 同时按原法再算一遍，逐体素比较。有差异或报错时记一次日志，然后永久交还 VS。
- 开关：`-Dradaraddon.vsDenseFast=false`。仅 VS 2.3（门控 `BlockStateInfo$Cache`）。

## ControlCraft 2.25.6 同步广播
- 热点：以下同步都发 `PacketDistributor.ALL`，开销几乎全在逐连接 send，共约 3.9%：
  - 襟翼字段同步（每 tick flush）；
  - `NetworkHandler.syncForAllPlayers`；
  - 摄像头 / 滑轨 / 螺旋桨 / 喷口舵的 `syncClient`。
- 依据：客户端处理器在区块未加载时直接丢包（`isLoaded` / `getExistingBlockEntity`）。所以能用上这个包的玩家，正好是该区块的追踪者。
- 追踪者来自 `ChunkMap.getPlayers`，两处扩展已在字节码中核实：VS（TAIL）加入船区块观察者，ControlCraft camera mixin 加入远程摄像头观看者。
- 做法：`compat/controlcraft/ControlCraftSyncTargets` 把 ALL 换成 `TRACKING_CHUNK`。
  - 区块用 `getChunkNow` 取，绝不加载区块；不在主线程时取到 null，退回原目标。
  - 三个 `@Pseudo` mixin（`remap=false`、`require=0`）只 redirect `noArg()`。
  - 门控按 2.25 字节码特征检查（`flushQueued`、`SmartBlockEntity delegate`）。
- 开关：`-Dradaraddon.ccSyncTracking=false`。
- 测试：`test_cc_sync_tracking.py`。设 `CC_JAR` 时会再核对真实 jar。

## 不要做
- 不要为了省同步去掉值或降低频率：会让襟翼、摄像头动画变卡，属于损害游戏效果。
- 不要改用 `NEAR` 半径：远程摄像头和大船上的观察者会收不到。
- 8.6% 的 optical sensor 射线是 Create Propulsion（`com.deltasf.createpropulsion`），不是 ControlCraft。

## spark rQynPgudQC（10-22，本模组约占服务端线程 16%）
- 战役虚拟机 `airHeight` 仍占 3%：改为读异步高度服务、提前一程排队，只在路径上全无缓存时同步采样。
- `DsConsoleOps.push` 每 tick 调 `defaultProgram` → 挂载扫描（0.9%）；`FighterAirPilot.refreshGraph` 每 tick 扫机身挂载：都改为每秒一次。
- `TaovHelmPenaltyFix` 每舵每 tick `getMethod`：缓存 Method。无弹药维度每 tick 丢弃高度缓存、又被重建：只丢一次。
- PERF-2：每 5 分钟 1–1.5 s 尖峰是自动存档的 SavedData 压缩；本模组的改后台写（`AsyncSavedData`，停服同步）。
