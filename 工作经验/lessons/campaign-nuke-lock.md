# 核弹打战役节点：原地修复，重型武器锁 3 小时

- 状态：已改（NK-1），源码契约过；游戏内待验
- 适用范围：`campaign/CampaignNuke|CampaignRuntime|CampaignNode|CampaignSavedData`；2026-10-26
- 检索词：`nuked` `heavyLockUntil` `LOCK_TICKS` `ruins` `ruinUntil` `repairComponents` `scuttle`
- 来源：用户 10-26 “玩家使用核弹炸了后3个小时内节点重型武器比如PAC恢复不了 但道尔和猎豹这种还是可以修复”

## 原来
核心 300 格内节点全毁并标 `nuked`：不就地修复、不成据点，随后整体换址重建；600 格核污染区永久禁止修复/建点/开据点。

## 10 月版本
- `CampaignNuke.strike` 改为给节点设 `heavyLockUntil = clock + LOCK_TICKS`（3 h 战役时钟），节点留在原地；`holds()` 期间 `updateNode` 不 scuttle、不判失守（不换址、不开据点）。
- `repairComponents`：只有 `heavy()`（PAC-2/PAC-3/ASM）在锁定期或污染区内跳过；雷达对任何类型的被核节点都补（原来只补 PAC/岸防）；道尔、猎豹、T-72、近防、指挥、补给照常按 component/vehicle_recovery 补。
- 污染区带到期时刻 `ruinUntil`（存档键 `until`，旧档读档起算 3 h），`prune()` 每秒清理。
- 据点被核打仍按原规则毁掉（`destroyByNuke` + 其节点 `nuked`）。

## 注意
战役时钟只在有玩家在线、未暂停时走，“3 小时”是在线游戏时间。节点在锁定期全毁也不会开据点；到期后若仍全毁按常规失守。

## 10 月验证
`python tools/ai/test_campaign_nuke.py`（30 项）及 component_repair/capture/vehicles/nuke_mission/ciws。游戏内：核打 PAC 节点 → 15 分钟后雷达等轻型件回来、10 分钟后道尔/猎豹回来，3 小时内 PAC 不回；3 小时后污染区消失、PAC 补回。


## 12 月 26 日更新

海猴 40f939ab59e9，campaign 29，见[任务与验收](../../docs/ai/tasks/2026-12-26-nuke-fallout.md)。原来 prune 删除污染圈会连同免拦截区一起清掉。现在 ruins/until 只表示环境期，grayZones 独立保留野战禁刷。重型武器修复和发射检查都走环境期限，不能拿 grayZones 永久锁重武器。重叠污染圈取最大强度，城心取最长剩余时间。旧档只补录还存在的污染区。

排查颜色不恢复先检查战役时钟和客户端收到的清空包，再查已加载区段重烘。只改原版 ClientLevel.getBlockTint 会漏掉 Embeddium 的 WorldSlice 两个取色入口，云杉和桦木还走定色。只读混入的返回值，不写群系缓存，过期和新爆炸都刷新旧新圆覆盖的区段，跨批次中途更新须重置首列游标。NukeCampaignChecks、NukeFalloutCheck 及离线演出检查通过，游戏内恢复和远景仍待验证。
