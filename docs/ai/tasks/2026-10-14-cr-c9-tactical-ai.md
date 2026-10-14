# C9 规则/效用 AI 战术层（替代暂停的强化学习路线）

- 类型：**代码**｜优先：中高｜状态：占用中｜owner：Grok（进行中，2026-10-14）｜reviewer：非作者
- 依赖：[C8](2026-10-14-cr-c8-ship-damage-event.md)；验收数据来自 [G6](2026-10-14-cr-g6-ai-benchmark.md)（改前先跑基线）
- 来源：[D2](2026-10-14-cr-d2-learning-brain.md) 方案 1；学习脑设计 01–04 中“用户想看到的行为”部分

## 用户可见目标
1. 多架 AI 不再都扑同一个目标：**目标预约/去重**。
2. AI 会按局势**继续 / 脱离 / 重整 / 换目标**，不再咬死一个目标直到坠毁。
3. 队友被击落或失联后，剩余 AI **重新分配目标**。
4. 不比现在更“全知”，也不更耗服务器。

## 现状（main）
- 选目标：`FighterAirPilot.tickCommit`（`:482-512`）每 `SCAN_INTERVAL` 调 `pick`，各机独立选最近/更小目标；导弹舰 `AiMissileTargeting`（`:55/87/177/237`）每次调 `ArenaAiTargeting.collectEnemyShips` 遍历全部船。没有队伍层的协调。
- `DsShipBrain` 每 tick 遍历时 `n++ >= 32` 即 break（第 38 行附近），第 33 艘以后的船永远轮不到。
- 失目标/脱离：只有 `still(...)` 判定与固定机动链，没有“受损/弹药/燃料/敌我比”评分。

## 设计
- 新顶层类：
  - `TeamContactTable`：**每队每 tick 只建一次**的共享目标表（复用现有 `collectEnemyShips` 结果或雷达/传感缓存，按队伍过滤），单机只查表，消除每机全量扫描。
  - `TargetReservations`：按队伍记 `targetId → 预约机列表 + 到期 tick`；`pick` 改为“效用最高且未被预约满”的目标；预约上限按目标大小（小型 1–2、大型 2–4）。机毁/脱离/超时自动释放。
  - `TacticalUtility`：输入只用该机**当前已有的**信息（自身受损比、弹药、燃料、与目标距离/接近率、`ShipDamageLedger` 近期受伤、友方附近数量），输出 `CONTINUE/DISENGAGE/REGROUP/RETARGET` 与评分；带滞回（进入/退出阈值不同、最短保持 5 s），防抖。
  - `WingReassign`：订阅 `ShipLostEvent`，释放其预约并让同队空闲机重新选择。
- 接入点：`FighterAirPilot.tickCommit` 的 `pick/adopt`、`BvrAirPilot` 选目标处、`AiMissileTargeting` 选目标处；脱离/重整复用现有机动（拉开距离 = 现有 EXTEND/NOTCH 路径，重整 = 飞向队伍质心）。
- `DsShipBrain`：32 上限改为**轮转游标**，每 tick 处理 32 艘但从上次停下的位置继续。
- 预算：每 tick 全部战术评估 ≤ 0.5 ms（用 `System.nanoTime` 计并在 `/radar_diag ai` 显示）；超出时降频（每 4 tick 评估一次）。

## 约束
- 不改导弹/机炮的物理、伤害、命中判定；不加新的真值读取（只用现有 AI 已经在用的信息源）。
- 所有新状态按维度/世界清理；`ServerStopped` 清空（同 PR #1 的静态表清理思路）。
- 参数集中在一个配置类，便于 G6 调参；正确性修改与参数调整分开提交。

## 验收
- 代码：预约去重、释放、滞回、轮转游标、预算降频的单元测试（纯 Java，不依赖 MC）；`TeamContactTable` 每队每 tick 只构建一次的计数测试。
- 游戏实测：G6 基准中 AI 方（使用 C9）对照基线：击杀/损失比、同一目标同时被追的平均架数、平均交战时长、MSPT。必须给出数字；指标没有改善就不合并，写清原因。
