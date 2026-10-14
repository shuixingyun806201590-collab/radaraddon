# 保险刷船 / 漏斗吞物 / 锁船越距 / 火炮界面卡住

- 状态：源码已修，游戏待验
- 适用范围：船坞保险、弹药库漏斗、火控锁船、AI炮击 GUI；2026-10-14
- 检索词：insureClaim storageId 漏斗 attachZone LockShipPacket sourcePos AIArtillery getUpdatePacket
- 来源：[G4 返修卡](../../docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)

## 事实与根因
- 理赔用 `primaryBoundId` 且保管库原船仍在也能赔，可刷第二艘。
- 弹药库 `LazyOptional.of(() -> items)` 钉死本 BE 库存，区合并后漏斗仍读写旧 handler。
- 锁船距离门看客户端 `sourcePos`，`findTracking` 可改绑到约 190 格外的他人火控。
- `sendBlockUpdated` 没有 `getUpdatePacket`，客户端 `getState()` 停在冷却/锁定。
- 当前 main 没有 `/radar_munition salvo` / `AiProbeCommands`，未移植。

## 修复与无效尝试
- 保单绑定 `storageId`/`liveShipId`；保管库仍有该记录则拒赔；残骸按投保船 ID 删除，不按船名跳过。
- 漏斗走委托 `getItems()`，`attachZone` 失效重建 cap。
- 先解析真实跟踪雷达，再 `allowSensorC2S(玩家, 该雷达坐标)`。
- 火炮补 `getUpdatePacket`/`onDataPacket`，开着菜单时再发状态包。
- 不合入 `g4-pr1-regression`（编译不过、基线落后）。

## 下次如何验证
1. 投保保管船，未出库理赔应拒；出库便宜船再理赔不得刷出投保船体。
2. 两区合并后漏斗送入，界面与重进数量一致。
3. 距他人火控 >96 格锁船被拒；站在自己雷达旁正常。
4. AI 炮击冷却结束界面回到待机。未运行必须标待验。

## 定位入口
`ShipYardOps.insureClaim`、`HullInsurancePolicy`、`MagazineBlockEntity`、`LockShipPacket`、`AIArtilleryBlockEntity`
