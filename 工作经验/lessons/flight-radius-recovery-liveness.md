# 飞行后个人地形不恢复：范围选择与队列互等

关键词：CHUNK-R1、长飞后落地、重连恢复、个人缺区块、Chunk Sending、扩圈永久等待。
适用：Minecraft 1.20.1、Chunk Sending 1.20.1-4.1，radaraddon 飞行按玩家缩圈。

## 已确认的代码缺陷

发送视图 keySet 只选当前有效圈，完整 entrySet 却包含未来圈；若恢复条件等待完整队列清空，就会等待一条扩圈前永远不可能发送的区块。实际模组在 playerLoadedChunk 处提前入队并取消，早于我们的 trackChunk 已知账本，不能假定 known 清理能消除所有未来圈条目。持续 MSPT>40 也曾每tick重置扩圈计时，导致永不恢复。

每玩家状态重连重建，与“他人正常、本人重连恢复”相符，但这不是对具体截图的唯一根因证明。客户端地形没显示也可能源于服务端给这个玩家的发送策略，不能仅因别人正常便排除服务端。

## 最小修复及证据

868d2e55c：仅统计当前原生范围内已驻留待发地形；保留未来圈条目。繁忙为每100tick最多一圈的节奏，真实当前圈欠账仍阻塞。没有强制全视距刷新，没有删除外部队列或改存档。

生产策略/选择视图/原样谓词的替身回归：旧版12000tick仍5圈，新版恢复13；16项新断言和28项原策略回归通过。不是完整Forge双人实测；用户那次具体异常仍需现场状态佐证。

## 复测

专用服两玩家，飞行者5圈长飞后停止/落地/下座椅；记录原始与有效半径、recoveryDebt、recoveryBusy、eligibleExternalQueue、externalQueue。外圈有待发项时仍能逐圈恢复；本圈真欠账不能越过；持续负载仍有进展；旁观玩家不受影响。更新客户端而不更新服务端无法修复该策略。

源码入口：world/FlightChunkRadius、FlightChunkSendingBridge、FlightChunkSendingMap、FlightRadiusState。
[任务及未验项](../../docs/ai/tasks/2026-12-03-player-chunk-recovery-investigation.md)
