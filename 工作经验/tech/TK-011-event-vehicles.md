# TK-011 活动载具：VMod 服务器蓝图接法 + 超距回收

- 状态：已实现（EV-1，分支 feat/event-vehicles），编译/实机待验
- 模块：eventveh（EventVehVModBackend、EventVehOps）、VsPhysics
- 关键词：活动 召唤 绑定 阵亡 超距 300 冷却 VMod vschem makeFrom placeAt 服务器蓝图 vsphys 活动页

## 不变量
- VMod 只反射接入（`EventVehVModBackend`），不 import `net.spaceeye`；缺失/签名不符 → `unavailableReason` 禁用功能，不崩。
- 采集/放出走 `VModShipSchematicV2Kt.makeFrom/placeAt`，player 传 null（纯服务端）；优先 `$default`（1.9.x：掩码 0x10/0x20，默认带容器），退回 6/7 参（1.3.0）。
- 字节 = `ShipSchematic.writeSchematicToBuffer`，与 VMod 客户端 `VMod-Schematics/*.vschem` 同格式；只存服务器，不发客户端。
- 回调异步：每人同时只一个请求（60 s 超时）；回调里 `server.execute` 回主线程。
- 单实例：新召唤先删旧（删不掉拒绝）。超距判定只对在线玩家，取各船世界包围盒最近点；跨维度算超距。
- 用户定：不做防复制，不拦其他系统。

## 无效试法
- 召唤点前推按 `max(sizeX,sizeZ)/2` 或半径 r：斜向看会压到玩家；前推须是保守方盒在视线方向的支撑长度 r(|dx|+|dz|)。

## 证据
[EV-1](../../docs/ai/tasks/2026-11-03-event-vehicles.md) · [PL-010 §4 取证](../../docs/ai/plans/PL-010-event-vehicles-20261103.md) · `tools/ai/test_event_vehicles.py`
