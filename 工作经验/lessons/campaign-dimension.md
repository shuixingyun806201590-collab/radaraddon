# 战役船跑到工业维：VS 船号全局，战役查船必须核维度

- 状态：已改（DIM-1），替身测试+语法过；gradle 未编译，游戏待验
- 适用范围：`campaign/CampaignBodies`、`CampaignShell`、`vs2/VsPhysics`、`VS2ShipOps.teleportKinematic`；VS 2.3、TAOV 0.7.21；2026-10-29
- 检索词：`[DIM-1]` 工业维 industry CH-53 ch53 运输机 维度 `getChunkClaimDimension` `shipById` 池船 `dimensionOf`
- 来源：[DIM-1 卡](../../docs/ai/tasks/2026-10-29-dim1-campaign-dimension.md)；用户 10-29 09:36 截图

## 事实与根因
- 确认：`VsPhysics.shipById/allShips(overworld)` 会返回别的维度的船；战役（bind/update/shell/MATERIALIZING 认船/reconcile）此前无一处核维度，而 Tac/Ga/Heli/Ace 驾驶都核了。战役船一旦在别的维度，就被认领、改名、驾驶。
- 确认：战役刷出 `spawnVehicleFromUnit` 不控制 TAOV 用哪条池船；竞技场代码证明 TAOV 池刷出保持池船原维度。`teleportKinematic` 写的是**调用方 level** 的维度 id。
- 未确认：船怎么进的工业维（异维池船复用 / 跨维摆位 / 客户端幽灵）。工业维禁组船、有玩家时每秒删船，与截图持续存在矛盾，待 `[DIM-1]` 日志区分。

## 修复与无效尝试
- `ShipDimGuard.foreign`：两边都已知且不同才算异维；**未知不算**（否则反射失败会赶走所有战役船）。
- 活单位：放手（驾驶员、DS 程序、远距票、slug）→ 带我们 team/slug 才 `discardAi` 交还 TAOV（不 deleteShip；有人在船上不动）→ 回虚拟+退避。死/虚拟单位只忘船号。每 600 tick 扫无人持有的 `ai_campaign_*` 异维残留。
- `teleportKinematic` 拒绝跨维。
- 不要：按列表删异维船；拦玩家刷怪器；改 bundled weight（ch53 已是 0）。

## 下次如何验证
`python tools/ai/test_campaign_dimension.py`；游戏内进工业维停 2 分钟无战役机；出现即有 `[DIM-1]` 行（来源 schedule/bind/orphan/forget/reconcile/teleportKinematic）。

## 定位入口
`CampaignBodies.exiles/exile/giveBack/sweepForeign/dimLog`、`vs2/ShipDimGuard`、`VsPhysics.knownElsewhere`。
