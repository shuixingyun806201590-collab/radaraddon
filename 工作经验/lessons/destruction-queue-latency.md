# 爆炸破坏晚到：存档旧任务、卡住的前任、卡顿预算

- 状态：编译通过、替身测试通过（含旧代码反例）；游戏待验
- 适用：WeaponDestructionService / DestructionJob（EW-08 F1 到达顺序）；latest.log 10-27 14:02-14:23
- 检索词：`炸了5分钟才坏` `ticks=` `heldBack` `waits` `Can't keep up` `budgetNanos` `radaraddon_weapon_destruction_v1`

## 事实
1. 破坏任务存进 SavedData，重启后接着跑。日志 68 条 `ticks=`（结算时距爆炸的 tick）有 30 条超过 24000，最大 2817670。
2. 这些旧任务的格子在远处未加载块：每 tick 要 EVENT 区块租约，一直 waits。
3. F1：重叠区内已开始或更早的任务挡住新任务。旧任务永远等，同一节点的新爆炸就永远排在后面。
4. 卡顿时 `budgetNanos`=45ms−本 tick 已用，夹到 2..15ms。日志最多落后 34 秒，每 tick 只给 2ms，一轮齐射摊到几分钟。

## 修法（BLAST-2）
- `stale`：爆炸（或殉爆脉冲到期）后 24000 tick 仍排队的非接触任务丢弃。已碎船块照常上报，租约立刻归还，id 记入去重，日志一行 `dropped N blast(s)`。
- `stalledSince`（瞬态）：步进等待时记首次等待 tick，有进展回 -1。卡住超过 `HOLD_TICKS`=200（10 秒）的旧任务不再挡重叠的新任务。
- `catchUp`：最早到期任务迟到 ≥100 tick 时，预算至少 2ms×(1+迟到/100)，上限 10ms，不低于原预算。

## 不要做
- 不要去掉 F1：10 秒内的等待仍要挡，防止新旧爆炸交错提交同一块。
- 过期不要只看 `createdTick`：殉爆脉冲的 `notBeforeTick` 可在未来，取两者较大者。
- 预算不要拉满：卡顿服要留时间给其它系统。

## 验证
- `tools/ai/test_weapon_destruction_queue.py`：stale/stalled 两场景在 347a3357 上失败（永远挡住），新代码 52 项通过。
- 游戏：重启后若存档有旧任务，日志一行 `dropped N blast(s)`；新爆炸几 tick 内落地。
