# CZ-2 控制区刷错 AI（一船两单位）＋ BLAST-2 爆炸破坏晚到 5 分钟

- 状态：待审（编译通过；替身测试通过；游戏待验）。**BLAST-2 部分已被 [BLAST-3](2026-10-27-blast3-exact-destruction-scheduler.md) 取代**（用户 10-27 "不牺牲原效果"）：丢弃、放行、加预算三条已撤，第 5 段验收 2、3 改按 BLAST-3 卡第 5 段验；CZ-2 部分不变。
- 来源：用户 2026-10-27 "控制区的争夺 有时候会刷出错误类型的ai…战斗机能空投物资到节点而且是直升机的逻辑 但是他空投完又正常了。其次那个爆炸 还是很卡 要等5分钟才能等到破坏造成伤害 同样也是看看能不能技术突破"；附 latest.log（10-27 14:02-14:23）。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`integrate-20261014@347a3357`｜分支：`fix/boom-observer-cam`（续），合入 `integrate-20261014`。
- 部署：本卡不部署；由 Grok 4.6 从整合线部署。协议、存档键、注册 ID、SavedData 格式不变（`stalledSince` 是瞬态字段）。只改服务端行为。
- 相关技术卡：已查，无。经验：[一船两单位](../../../工作经验/lessons/campaign-hull-owner.md)、[爆炸晚到](../../../工作经验/lessons/destruction-queue-latency.md)、[互不删怪](../../../工作经验/lessons/taov-campaign-separation.md)、[破坏边界](../../../工作经验/lessons/weapon-destruction.md)。

## 1 目标
- 控制区里每个战役单位飞自己的船：战斗机不再按直升机逻辑去据点投物资。
- 爆炸几 tick 内造成破坏；存档里的旧爆炸不再拖住新爆炸；卡顿时破坏追得上。

## 2 已证事实（latest.log）
**CZ-2**
- 14:02:30 起 ch53-2 运输直升机（单位记着 ship 689）还在飞，而 TAOV 已把 689 停进 AIPool。
- 14:03:32 `Campaign unit 4846154674027368956 FIGHTER default:jh17 task ENGAGE is real: ship 689`；之后每 tick 一行 `Ground-attack AI takes campaign ship 689`：两个单位抢同一船的驾驶权。
- 14:09:53 TAOV 又在 689 上刷了 noxes-FOX2，同样情况。
- 原因：TAOV 池复用船号；运输单位重启后没发现自己的船已停池，`bind()` 也不管别的单位是否还记着这个船号。
- 用户"空投完又正常了"：运输单位投完物资结束后，只剩战斗机单位，与此一致。

**BLAST-2**
- 68 条破坏结算日志 `ticks=`（结算时距爆炸的 tick）中 30 条超过 24000，最大 2817670：存档里的旧爆炸在重启后继续跑。
- 这些旧任务的格子在远处未加载块，每 tick 申请 EVENT 区块租约并等待；按 EW-08 F1 到达顺序，它们挡住同一节点上所有新爆炸。
- `Can't keep up` 多次，最多落后 34488ms；`budgetNanos` 在卡顿 tick 只给 2ms，一轮齐射摊到几分钟。

## 3 改动
**CZ-2**
- `TaovAiBridge.availableNow()`：直接读 TAOV `listAvailableAI`（不用 `pooled()` 的 1 秒缓存）。
- 新纯类 `campaign/CampaignHullClaims`：`judge(ship, alive, real, slugged, parked)` 给每个单位一个结论 KEEP / LOSE_POOLED / LOSE_TAKEN / FORGET。
- `CampaignBodies.reclaimHulls`（`schedule()` 第一步）：
  - LOSE_POOLED：`lose(...,true)`，即 POOLED、释放驾驶员、`release`（DeadlyStrike、远距票、slug 还给 TAOV）、`revert`，然后 `REPOOL_DELAY` 后重建。
  - LOSE_TAKEN：`lose(...,false)`，只退回虚拟，不动留下的单位的驾驶员和速度。
  - FORGET：死单位只把 shipId 清 0，不删船。
- `bind()`：其余持有同一船号的单位立刻放手（活的实体单位 `lose(...,false)`，其余只清 shipId）。
- `revert(l,d,u,ownHull)`：`ownHull=false` 时不删 `KinematicShipVelocity`。

**BLAST-2**
- `DestructionSchedule`：`STALE_TICKS`=24000、`HOLD_TICKS`=200、`LATE_TICKS`=100、`CATCH_UP_MAX_NANOS`=10ms；`stale`、`holds`、`catchUp`。
- `DestructionJob.stalledSince`（瞬态）；`heldBack` 跳过卡住超过 HOLD_TICKS 的前任。
- `WeaponDestructionService.tick`：
  - 先 `expire` 丢弃过期任务（已碎船块照常上报、索引移除、记去重、归还租约、一行日志）。
  - 步进等待时记 `stalledSince`，有进展回 -1。
  - 预算 = `catchUp(budgetNanos, 最早到期非接触任务的迟到 tick)`。

## 4 验证
- 编译：Forge classpath javac 编改动文件，改动行只剩 VS jar 缺失（与未改动行同类）；`CampaignHullClaims`、`DestructionSchedule`、`DestructionJob`、`TaovAiBridge`、`WeaponDestructionService` 改动行 0 错误。
- `tools/ai/test_campaign_hull_claims.py`（新）：真实 `CampaignHullClaims` 12 例（日志场景、slug、三持有者、死单位、虚拟单位）；3 个变异（不查池 / 不看 slug / 不 FORGET）都被抓；源码契约 9 项。
- `tools/ai/test_weapon_destruction_queue.py`：新增 stale / stalled / schedule 场景，52 项通过；stale、stalled 在 `347a3357` 的 Service+Job 上失败（旧代码永远挡住新爆炸）。原 future/starvation 反例仍成立。
- 回归通过：weapon_destruction_commit 42、parent_veto 11、campaign_shell 62、capture 113、arrival 17、ace 42、intruders 18、nuke_mission 81、ai_legacy_restore 37、taov_campaign_separation 17、pool_guard。
- 夹具改动（`test_weapon_destruction_commit.py`）：区块可按坐标卸载、Logger 记录 info、租约桩记录持有；`execute` 增加 `old_rev`。

## 5 游戏验收（Grok 部署后，运行待验）
1. 控制区争夺：战斗机不再飞到据点空投；日志同一船号不再有两条 `is real: ship N`。若出现 `Campaign unit … no longer holds ship …` WARN，说明修复处理了一次冲突。
2. 重启后（存档有旧爆炸时）日志一行 `[weapon-destruction] dropped N blast(s) …`；之后炮击/导弹在几 tick 内造成破坏。
3. 卡顿时（`Can't keep up`）一轮齐射的破坏在数秒内落地，而不是几分钟。
4. 同一位置连续爆炸，坑和船伤与以前一致（F1 短等待仍有效）。

## 6 未做 / 风险
- TAOV `AiBoundFakePlayer` 按真玩家挂视距票（PERF-1 发现），改动会影响 TAOV 野生 AI，等用户同意。
- 一个任务卡住超过 10 秒后，重叠的新爆炸会先于它提交；它恢复后按方块当时状态提交（状态不符记 stale），不会重复破坏同一块，但坑形可能与严格先后不同。
