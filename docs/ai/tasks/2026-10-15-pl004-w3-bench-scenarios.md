# PL004-W3 对战基准：命令入口 + SEAD/DEAD 与鱼雷两个场景（预备件）

> 给执行者：这是"量尺"，不是 AI 改动。没有它，W4–W9 的任何效果都只是感觉。先把 G6 第 0 步的命令做出来，再加两个场景并跑出**现状基线**（现在的 AI 还不会 SEAD，基线就是它现在的样子）。
> 零返工一次通过 +10；只挑好看的场景报数 −8。

- 状态：驳回（2026-10-15 Opus 审卡）：按"依赖 EW-11"重写后交 Fable 复审
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W3；吸收 [G6](2026-10-14-cr-g6-ai-benchmark.md) 第 0 步（至今无人实现）
- 执行：Grok 4.7 / xhigh（本机，要开竞技场维度跑局）；允许替代：无
- 准入：本机能 `reobfJar --offline` 并进单人世界；有竞技场维度与至少两份可用的 AI 蓝图（战斗机、雷达船、驱逐舰）
- 审查：Claude Opus 5.5 / 高
- 基线：`integrate-20261014@b1008b4`（含 C8 损伤事件、C9 战术层）｜分支名：`pl004-w3-bench`
- 部署：不部署；基准结果只在本机跑，CSV 入库
- 相关技术卡：已查，无
- 不许碰：任何 AI 决策代码、武器、雷达；竞技场的玩家对战规则

## 1 目标与玩家可见结果
管理员一条命令就能在竞技场维度按场景自动布置双方 AI、开打、超时或一方全灭结束、自动下一轮，结束后在 `logs/radar_bench/` 出一份 CSV。本卡交付时附两个新场景的**现状基线**表。

## 2 已证事实（`b1008b4`）
- 没有 `/radar_bench`；只有物理对比 `.../bench`（`vs2/PhysicsDiagCommands.java:520`，`PhysBenchExperiment`），与本卡无关。
- 生成 AI 船：`arena/TaovAiBridge.spawn(level, fullKey, pos, errOut)`（`:168`）按 TAOV 原理图键生成；`forceTeleportTo`（`:270`）、`setShipStatic`（`:312`）、`looksLikeAircraft`（`:328`）可用；`listLoadedKeys`（`:129`）列可用键。
- 竞技场：`arena/ArenaOps.start`（`:278`）是玩家对战入口，本卡不用它，只借竞技场维度。
- 统计源：`combat/ShipDamageEvent`（`targetShipId, attackerShipId, attackerPlayer, kind, amount`）、`ShipDamageEvents.lost(level,id,reason)`、`ShipDamageLedger`（内存，停服清空）；辐射源状态 `guidance/RadiatingEmitterIndex.all(level)`（每条含 `radiating`）。
- 战术层预算 `ai/TacticalBudget`（每拍纳秒计量）可读。
- MSPT：`MinecraftServer` 自带每拍耗时数组（1.20.1 为 `tickTimes`），`getAverageTickTime()` 可用；不要自己在 tick 里再计时。

## 3 设计（定死）
**A. 命令（新顶层类 `diag/RadarBenchCommand` + `diag/RadarBenchRun`）**：`/radar_bench run <scenario> <rounds> [seed]`、`/radar_bench stop`、`/radar_bench status`。OP 2 级。只在竞技场维度允许；开跑前清场（删掉上一轮残留的 AI 船，走 `VS2ShipOps.deleteShip`）。

**B. 场景文件**：`config/radaraddon/bench/<scenario>.json`（服务端读，`/radar_bench run` 时重读）：
```
{ "name": "sead_4v1", "timeoutTicks": 6000,
  "sides": [ { "team": 1, "units": [ { "key": "<蓝图键>", "x":0,"y":120,"z":0, "yaw":90, "role":"sead" }, ... ] },
             { "team": 2, "units": [ { "key": "<雷达船键>", "x":1500,"y":64,"z":0, "yaw":270, "static": true } ] } ] }
```
`seed` 决定每轮在 ±64 格内的位置抖动与朝向抖动；`static` 的船用 `setShipStatic(true)`。`role` 字段本卡只记录不解释（给 W6 用）。

**C. 两个场景（文件入库，蓝图键由执行者从 `listLoadedKeys` 选并写进卡第 6 段）**：
- `sead_4v1`：4 架攻击机（带 AGM/反辐射弹的蓝图，现有 AI）对 1 艘开着搜索 + 跟踪雷达的静止船。
- `torpedo_2v1`：2 架带鱼雷管的飞机对 1 艘慢速直航的驱逐舰（`static:false`，蓝图自带 AI）。
- 保留 G6 原场景 1（2v2 战斗机）作为回归对照。

**D. 每轮指标（CSV 一行一轮）**：`scenario, round, seed, ticks, winner, kills_t1, kills_t2, losses_t1, losses_t2, dmg_blocks_t1, dmg_blocks_t2, shots_arm, shots_pgm, shots_torpedo, radar_radiating_ticks, radar_silent_windows, radar_destroyed_tick, first_hit_tick, max_concurrent_pursuers, mspt_p50, mspt_p95, tactical_ns_p95`。
- `radar_radiating_ticks`：每拍统计 team 2 船上 `radiating==true` 的辐射源数 > 0 的拍数；`radar_silent_windows`：radiating 从有到无的次数。
- `shots_*`：按发射事件计（现有射击门调用处加计数钩子，只计数不改行为；若没有统一发射事件，就在 `DsFireGate.tryAgm/tryLittleBomb` 与 W2 的 `airDrop` 成功分支各加一行计数）。
- `mspt_*` 取服务器自带拍时数组在本轮内的分位数。

**E. 汇总**：`/radar_bench run` 结束后再写一份 `<scenario>-summary.csv`：每个指标的均值 ± 标准差；本卡交付时把两个新场景 + 场景 1 各 20 轮的 summary 贴进第 6 段，作为**现状基线**。

**明确不做**：不改 AI；不做图形界面；不做自动回归触发；不保证物理可复现（所以每场景 ≥ 20 轮）。

## 4 验收（不许删改）
1. `tools/ai/test_radar_bench.py`（新，编译真实 `RadarBenchRun` 的纯逻辑部分：场景解析、seed 抖动、指标累计、分位数、CSV 行）：坏 JSON 报错不崩；同 seed 两次布置位置相同；分位数对已知数组正确；CSV 列名与 D 段逐字一致。**演示**：分位数实现改错 → 失败。
2. 游戏内：`/radar_bench run sead_4v1 3 7` 跑完 3 轮，`logs/radar_bench/` 有 3 行 + summary；`status` 在跑时显示轮次；`stop` 能中止并清场；跑完竞技场维度无残留 AI 船（`/vs ships` 或等价命令截图）。
3. 两个新场景 + 场景 1 各 20 轮的 summary 贴第 6 段；写明 jar SHA256 与提交号；`sead_4v1` 的 `radar_silent_windows` 现状应为 0 或接近 0（现在 AI 不会压制），这是基线不是失败。
4. 计数钩子只加计数：`git diff` 中射击门函数的其他行未变。
5. `compileJava --offline`；`python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1 输出与演示失败；验收 2 截图/日志路径；验收 3 三张 summary 表
- [ ] 清场逻辑只删本命令生成的船（按记录的 id），不删别的
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）
- 蓝图键：
- 现状基线（三个场景 summary）：

## 7 风险与未知
- 竞技场维度的区块加载与 AI 船物理唤醒可能让前几拍 MSPT 异常，分位数统计从第 100 拍开始。
- TAOV 原理图键在三包里不一定一致；场景文件记键名，缺键时命令报错并列出可用键。
- 鱼雷场景在 W2 合入前只能跑出"0 发鱼雷"的基线，这是预期。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：驳回，按"依赖 EW-11"重写**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。用户已定基准命令归 EW-11，第 1–3 段大部分要删改。阻断：EW-11 生成器只出 TAOV 飞机（`StrikeInterceptOps.java:474`），W3 要在 `BenchTaovSpawner` 上加舰船目标生成路径，并让"全部 piloted"按场景配置——W3 要改代码。高：删 `max_concurrent_pursuers`、`tactical_ns_p95`；`shots_*` 钩子会把 AGM 记成反辐射、小炸弹记成 PGM，改名并改钩子位置。中：辐射口径（索引无 `radiating` 字段、要滤 JAMMER）、清场用 `release`、新列如何接 EW-11 锁死的表头。
