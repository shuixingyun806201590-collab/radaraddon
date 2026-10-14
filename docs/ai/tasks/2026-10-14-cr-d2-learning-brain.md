# D2 学习脑路线 —— 已决定：暂停强化学习

- 类型：**决策（已定，2026-10-14）**｜决定：**暂停 RL**（B2 分支不合并、不再推进 B3 及以后）｜相关：[学习脑卡](2026-10-13-ds-learning-brain-grok.md)、`docs/ai/designs/ds-learning-brain/`、分支 `ds-learning-b2`

## 审查结论（对照分支代码）
1. **没有可用的奖励信号**：命中/击毁只挂在 `LivingDamageEvent/LivingDeathEvent`；AI 的主要目标是 VS 船，被打坏不触发这些事件（`DsLearnHits.onDamage/onDeath`，导弹爆炸 `damageNearbyLiving` 只遍历 LivingEntity）。奖励只剩时间/弹药负项。
2. **训练环境不能用**：游戏环境只能实时跑（5Hz，100 万步约 55 小时）；近似环境 `DsApproxEnv.act` 距离每步加减 50、目标不动、命中恒 UNKNOWN。在上面训 PPO 的最优解是“不开火、尽快脱离”。
3. **学在已知坏掉的物理上**：导弹机动/红外仍在[返修](2026-10-14-missile-authority-ir-rework.md)，学到的发射时机修完即作废。
4. **规模远超产能、回报不明**：8 阶段、64 项检查、5 层架构 + MAPPO/对手池/热切换；落地的观察只有 7 字段（其中 threatened/closing 在 `AiNoseGun.fireLearned` 写死常量）、6 个离散动作——决策表即可解决。
5. **数据形状不匹配**：单局上限 32 行（`DsLearnBudget.MAX_EPISODE_ROWS`），PPO 序列 32+burn-in 8 至少 40 行；且只在调用机炮门时记录一行。
6. **合法观测与现有全知 AI 冲突**：现有选目标遍历服务器船表（`AiMissileTargeting.java:87`）、雷达读真实坐标（`AirborneRadarBlockEntity.java:266/288/523`）；学习 AI 被设计成信息劣势，对比不公平。
7. **验收可全过而 AI 毫无进步**：64 项都是契约/接线检查；T/G 门 PENDING。
8. 设计 04 §1 的技术债清单准确，值得单独按 bug 修（`DsAgmLock` q=1.0、`AamSalvoCoordinator.onMissileDone` 空、`setRadarBand` 无效等）。

## 用户已选：方案 1；以下保留原选项供追溯
1. **暂停 RL，先做可见效果**（已选）：用脚本/效用 AI 做继续/脱离/重整/换目标、目标预约去重、队友失联重分配；同时建立固定种子“脚本 AI 对脚本 AI”对战基准（击杀/损失/弹药/用时）和船体损伤权威事件。导弹 F5 通过、基准显示规则有上限后再评估 RL。
2. **继续 RL 但先补前置**：B0 加船体损伤事件、对战基准、近似环境保真门（复用 FighterAirPilot 包线的 3DOF + 弹道命中，用游戏轨迹校准）；导弹课程以 missile-authority F5 为硬前置；撤掉 B3 第二闭环。
3. **按原计划继续**：不建议。

无论选哪条：04 §1 技术债按普通 bug 拆给雷达/导弹 owner；学习卡不再修改 MGS/TrackFile/SeekerBrain 等共享文件。

## 暂停后的处理
- `ds-learning-b2` 分支冻结保留，不合并 main；学习卡状态改“paused”。工坊 V2 不得依赖 `deadlystrike/learn/`（C5 要求拆分提交）。
- 用户确认按方案 1 立卡（2026-10-14）：[C8 船体损伤事件](2026-10-14-cr-c8-ship-damage-event.md) → [G6 对战基准](2026-10-14-cr-g6-ai-benchmark.md)（先跑基线）→ [C9 战术 AI](2026-10-14-cr-c9-tactical-ai.md)；技术债见 [C10](2026-10-14-cr-c10-radar-missile-debt.md)。

