# 破坏队列卡死到重启：等待无上限 + F1 让行链

- 状态：编译见卡；替身通过（含 0.1.4C 反例与变异）；游戏待验
- 适用：WeaponDestructionService / DestructionJob / DestructionHoldIndex / AmmoChunkLeases；卡 BLAST-6 卡死、TK-009
- 检索词：`卡死` `重启才好` `不破坏` `打船不掉块` `stalled` `watchdog` `/radar_destruction` `f1-hold` `terrain-lease`

## 事实
1. 0.1.4C 有 6 处等待永不超时：提交中途船卸载（`commit` 缺船域上限）、船无变换、殉爆脉冲船未加载、维度没了、地形租约被拒、票加不上。
2. 卡住的任务已"开始"，F1 挡住所有后来的重叠爆炸，被挡的又挡更晚的 → 整片交战区停住；它还一直续租。
3. 卡住时本模组一行日志都不打；实体伤害（`withEntityDamage`）是同步的，不经队列。

## 修法
- `commit` 补船域上限；每个任务记连续等待起点和原因，超过 60 s（可配、可关）就过期：跳过够不着的格子、做完、释放租约和让行。
- 过期 WARN、60 s 看门狗 WARN、`/radar_destruction status|kick|timeout`。

## 不要做
- 不要放行 F1 或丢任务（BLAST-2 已被否决）；不要按创建时间超时；不要只在步进时查超时（停车任务不步进）。

## 验证
- `test_weapon_destruction_wedge.py` 26 项 + 4 变异 + 3 个 0.1.4C 反例；BLAST-3/5、settle、PERF 回归全过。
- 游戏：人为卸船/卸区块后 60 s 内出现 `stalled` WARN 且附近恢复破坏。
