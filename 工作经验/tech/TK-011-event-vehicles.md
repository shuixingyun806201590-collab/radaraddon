# TK-011 活动载具防复制（免费刷车 → 刷物品/刷船）

- 状态：设计已实现（EV-1，分支 feat/event-vehicles），编译/实机待验
- 模块：eventveh、shipyard/FullShipIO、VsPhysics
- 关键词：活动 召唤 绑定 阵亡 残骸 冷却 防复制 免费车 vsphys 活动页

## 不变量
- 活动实例 id（主船 + ControlCraft 附属船）必须在 `EventVehIndex`；任何捕获走 `FullShipIO.captureKeepItems/snapshotKeepItems`，这两处对索引内的船返回 null。新增捕获入口必须走这两个方法之一。
- 删活动车只用 `VS2ShipOps.deleteShipConfirmed`，在 `ShipYardCaptureGuard` 窗口里删并清新掉落；删不掉就保留登记（不脱离索引）且不放新车。
- 刷出默认 `BlueprintImportScan.sanitize` 剥空；"保留物品"开关等于免费发放。
- 蓝图只在服务器文件（UUID 文件名），不进物品 NBT、不整包发客户端。
- 阵亡删车延后 1 tick，避免把阵亡掉落当成删车掉落清掉。

## 已知缺口
- Eureka 舵拆解、VMOD 复制工具枪可绕过（需 mixin）。
- 掉落兜底依赖物品入世界时仍在船坞坐标。

## 无效试法
- 召唤点按 `max(sizeX,sizeZ)/2` 前推：斜向看会压到玩家（离线测试抓到），改为视线方向支撑长度。

## 证据
[EV-1](../../docs/ai/tasks/2026-11-03-event-vehicles.md) · [PL-010](../../docs/ai/plans/PL-010-event-vehicles-20261103.md) · `tools/ai/test_event_vehicles.py`
