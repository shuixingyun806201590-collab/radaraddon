# TK-009 武器破坏队列卡死（不破坏、不掉块，重启才好）

- 状态：已缓解，实测待验｜首次：2026-10-27（BLAST-2/3"晚 5 分钟"）｜最近复发：2026-10-29 夜（0.1.4C 专用服）｜耗时：约 4 轮
- 关键词：卡死 一直不破坏 打船不掉块 重启才好 F1 让行 停车 租约 `stalled` `watchdog` `/radar_destruction` `ticks=` `rays=128`
- 牵涉模块：destruction（WeaponDestructionService/DestructionJob/HoldIndex）、munition/terrain（AmmoChunkLeases）、VsPhysics
- 相关任务卡 / 经验：[BLAST-6 卡死](../../docs/ai/tasks/2026-10-30-blast6-destruction-wedge.md)、[BLAST-3](../../docs/ai/tasks/2026-10-27-blast3-exact-destruction-scheduler.md)、[调度晚到](../lessons/destruction-queue-latency.md)、[卡死经验](../lessons/destruction-wedge.md)、[TK-001](TK-001-vs-shipyard-blast.md)

## 症状
武器爆炸后方块不破、船不掉块，持续到重启。本模组不出任何日志（0.1.4C 之前）。新爆炸可能都降到 `rays=128`。

## 根因（读码 + 替身复现，0.1.4C 行号）
- 等待无上限：提交时船块卸载（`commit` 469-472 缺 TK-001 船域上限）、船无变换（483）、殉爆脉冲船未加载（`prepareCookoff` 174-180）、维度没了、地形租约被拒或票加不上（`ready` 302-314 + `AmmoChunkLeases` 512/2048 满表）。
- 放大：F1 让行（`DestructionJob.holds`）——卡住的任务挡住所有后来的重叠爆炸，被挡的又挡更晚的，整片交战区停住；卡住的任务一直续租（`renew`），租约表越占越满。

## 不变量（以后改代码不能破坏）
- 破坏任务的每一种等待都有上限：船域等待 `SHIP_WAIT_TICKS`；其余由停滞超时（`DestructionSchedule.stallTicks`，默认 60 s）兜底，超时后跳过够不着的格子并做完。
- 停滞计时只数**连续无进展**的等待，任一步进展清零；存档任务排队等租约名额不计时。
- 停车的任务不步进，超时必须在 `plan` 里也检查；过期任务不再停车、不再申请租约。
- 新增等待点必须设 `job.waitReason`，并在 `job.expired` 时给出不等待的出路。
- 卡死不能静默：过期 WARN + 60 s 看门狗 WARN + `/radar_destruction status|kick|timeout`。

## 无效试法
- 卡住 10 秒就放行 F1、20 分钟丢任务、加预算（BLAST-2）→ 用户否决：改顺序/丢效果/加卡。
- 只在步进时续租或查超时 → 停车任务永远不被看（BLAST-3 / 本卡变异）。
- 按创建时间超时 → 卡顿服上的大坑合法地要几分钟，会误杀。

## 回归保护
- `tools/ai/test_weapon_destruction_wedge.py`：ship/lease/loads/cookoff/dimension/kick/watchdog/slow + 4 变异 + 0.1.4C 反例。
- 日志：`[weapon-destruction] job … stalled: waited …s on <reason>`、`[weapon-destruction] watchdog: …`。

## 复发记录
- 10-27｜队列转队尾、租约过期（晚 5 分钟）｜BLAST-3
- 10-29｜无上限等待 + F1 让行链（卡死到重启）｜BLAST-6 卡死
