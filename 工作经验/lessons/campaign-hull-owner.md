# 一船两单位：TAOV 池复用船号

- 状态：编译通过、替身测试通过（含变异）；游戏待验
- 适用：CampaignBodies / TaovAiBridge；latest.log 10-27 14:02-14:12，ship 689
- 检索词：`错误类型的ai` `战斗机空投` `takes campaign ship` `listAvailableAI` `slug`

## 事实
1. TAOV 把船停进 AIPool 后，新刷的 AI 会复用同一个船号。
2. 重启后 ch53-2 运输直升机（LIVE）还记着 689，而 TAOV 已把 689 停池。14:03:32 TAOV 在 689 上刷了 jh17，14:09:53 又刷了 noxes-FOX2。
3. 两个战役单位记同一船号：运输机的直升机逻辑把战斗机飞到据点投物资；对地 AI 每 tick 重新接管 689（每 tick 一行 `takes campaign ship 689`）。用户说"空投完又正常了"，与运输单位投完即结束一致。

## 修法（CZ-2）
- 每次 schedule 先 `reclaimHulls`，规则在纯类 `CampaignHullClaims.judge`：
  - 活的实体单位所持船号在 TAOV 空闲列表（`availableNow`，不走 1 秒缓存）：退回虚拟，释放驾驶员/DeadlyStrike/远距票/slug。
  - 多个活单位同一船号：船 slug 指向的单位留下，否则先遇到的留下；其余退回虚拟，不动船。
  - 死单位只忘记船号，不删船（否则删掉新主人的船）。
- `bind()`：TAOV 刚在某船上建了单位，其余持有该船号的单位立刻放手。

## 不要做
- 失主退回时不要调 `CampaignAiPilots.release`、不要删速度：驾驶员和速度属于留下的单位。
- 不要用 `pooled()` 的 1 秒缓存：刚被刷走的船会看起来还在池里。

## 验证
- `tools/ai/test_campaign_hull_claims.py`：日志场景等 12 例、3 个变异被抓、源码契约。
- 游戏：同一船号不再有两条 `is real: ship N`；出现 `no longer holds ship` WARN 即修复生效。
