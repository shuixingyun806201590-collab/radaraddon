# 当前交接（短索引，禁止追加长流水）
- 舰载/SAM / GPT：D:/5-build-repair@b5511fc8，integrate-sam-batteries-20261018 已推；S400/PAC2/PAC3五弹九架已接入，F504B9A0封存包已覆盖海猴，旧4A0DE721已备份；fleet=13，实机待验。

更新时间：2026-10-15；维护本页前先重读，只修改自己的条目。
旧会话长指令可能仍在上下文：请重新读根 AGENTS。

## 当前任务与范围
- ACM-R2/3：D:/5-acm-r2-mounted。
- ACM / GPT：[红方不开火/配对选拔](docs/ai/tasks/2026-10-19-acm-training-fairness.md)，aba1e49e已推；31/83/159项等回归通过；只推GitHub，未部署，实机待验。
- ACM 训练 / 本会话：[mix/coop/hall](docs/ai/tasks/2026-10-18-acm-train-mix-coop-hall.md) 海猴 `CA6D00D0…`。须新开 start。
- ACM 机动牌 / 本会话：三九1+3 + [夹击](docs/ai/tasks/2026-10-18-acm-pair-pincer.md)+[夹心](docs/ai/tasks/2026-10-18-acm-pair-sandwich.md)。角色协调已实现；飞控/武器/实战待验。
- 整合包 / 本会话：三包 SHA `6BA05597…` 59645231 @`9867662c`。合入 Claude ACM `9e499e21`（`/radar_acm` 默认关）、GPT 尾烟 `860fe238`、GPT Oniks VLS `c6478765`；保留 FOX/地形/转弯掉速。seal 过。须双端全退再进。运行待验。专用服未同步。
- 策划 / Claude Fable（**只写策划卡、审查任务卡**，用户 10-15 定）：[PL-001](docs/ai/plans/PL-001-review-20261015.md) **已拍板**（2026-10-15）：版本 Early Warning 1.0.0「Devastating Strike」，A 线方案二，B 线 B1+B2，内部 id 不改。等 Opus 按第 6 段写卡。[PL-002 武器站](docs/ai/plans/PL-002-rcws-20261015.md) 已拍板（方案一，R0 座椅交互 bug 可先开卡）。 [PL-003 战术网](docs/ai/plans/PL-003-tacnet-20261015.md) **已拍板**：N0 IFF 持久化 1.0 内热修，1.1 主题「联合火力」，电台改名随正式化。 [PL-004 AI 任务扩展](docs/ai/plans/PL-004-ai-strike-20261015.md) **已拆卡** W1–W5（Fable 写，待 Opus 审卡）；W6–W10 等 1.1。 [PL-005 雷达内核](docs/ai/plans/PL-005-radar-core-20261015.md) **已拍板**（K1–K3 现在开，K4–K7 进 1.2）。分支 `docs-agent-workflow`，未合 main。**裁决（10-15）**：R3 执行者 Grok 代 Opus 用户接受，已记卡头/积分表；K1 首录 L 波段网格延到 5500、批准重录 S1，射线长度口径维持 r0（见 K1 卡第 8 段）。**R3 复核通过可合**（`25295df`，`RcwsNetwork` 冲突解法见 R3 卡第 8 段）。**K2 验收 2b 裁决**：选①改山厚度（≥ 该 B 的最大步长），设计与成本上界不动，见 K2 卡第 8 段。**审卡（10-15）**：EW-06 复核通过可合（`4ec0b78`，表②已按用户决定改）；EW-09/EW-12/EW-07/EW-14/EW-08/EW-10/EW-11 可开工（EW-08 准入仍要 EW-03 通过；W3 待按 EW-11 改写），R6 已合，K2 2b 同意 Opus 修订，见[记录](docs/ai/reviews/2026-10-15-cards-ew08-ew10-ew11-fable.md)与[记录](docs/ai/reviews/2026-10-15-cards-ew09-ew07-ew14-r6-ew12-fable.md)。EW-03/EW-04 通过可开工；EW-05 修后开工（第 2 段 GPS 事实写反：对天按 M 会装定到 5000 格天上，C2 第 1 步预计不通过），见[记录](docs/ai/reviews/2026-10-15-cards-ew03-04-05-fable.md)。
- Opus 10-22：[CS-01](docs/ai/tasks/2026-10-22-campaign-shell-verify.md)静态壳、[KH-01](docs/ai/tasks/2026-10-22-campaign-kill-notice.md)击杀提示(通道8)、[WC-01](docs/ai/tasks/2026-10-22-weapon-cam.md)武器视角；删船见KH-01，待测。
- 红外/光电 / Opus：[IR-R1](docs/ai/tasks/2026-10-19-ir-seeker-reset.md)+[R2](docs/ai/tasks/2026-10-19-ir-seeker-r2.md)+[EO-R1](docs/ai/tasks/2026-10-19-eo-reset.md) 待审；旧码 `archive/pre-ir-eo-reset-20261019`。
- `integrate-20261014` / Claude：[整合包卡](docs/ai/tasks/2026-10-14-integrate-jar.md)。main+cr-rework-half+ds-blocks-core+红外返修+C8/C9，协议356；**不含** G4。待 Grok 构建。
- 吊舱：[G1–G6](docs/ai/tasks/2026-10-14-eo-tgp-feel-grok.md) 已合 main，运行待验。
- 本会话 / Grok C：EW-02 第 7 步日志+崩溃已填第 6 段（`build=d79d78ddb019`）。下一步 R0 四格对照，用三包现 jar、不改代码。不覆盖三包。
- 本会话 / Grok 4.6：R6 已推 `origin/r6-rcws-naming` `28dc557`，已合 integrate `25854d8`，**未部署三包**。隔离 `r6-rcws-test` 用基线 jar 建档再换 R6 jar 读入，无 `laser_targeting_pod` 缺块；6a/b/d/e/f 与 VS 组装仍运行待验。EW-12 复核仍无新类加载崩溃（仅 EW-02 F3+C）。
- `cr-rework-half`：C1/C2/C3/C10(3/4/6)/C7 审查通过，已进整合分支 `integrate-20261014`；[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md) 部分通过。运行待验。
- G4 / 他会话：[进行中](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。勿抢。
- C8 / C9 / 破坏 EO / 工坊 V2 / 导弹红外返修：勿抢。
- 弹药 G0–G4 已交付无占用：[归档](docs/ai/archive/2026-10-14-handoff-completed.md)。
- 动共享文件前核对变化；不以旧职责表当实时锁。

- 写卡 / Claude Opus（10-15）：EW-01…EW-14 + R6 已拆卡；W3/UI-002 待作者改卡，详见[归档](docs/ai/archive/2026-10-14-handoff-completed.md)。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 10-25 Claude：机载自锁/AESA性能 [卡](docs/ai/tasks/2026-10-25-airborne-radar-selflock-aesa.md)；替身过，未部署。
- 10-25：[WR-1](docs/ai/tasks/2026-10-25-wrench-fleet-launchers.md)扳手调Fleet小发射架，待部署
- 10-25 Opus：AI-LR1、[AI-S0](docs/ai/tasks/2026-10-25-ai-s0-pilot-authority.md)、[TAC-1](docs/ai/tasks/2026-10-25-tac1-tactical-fighter-ai.md)+王牌、[GA-1](docs/ai/tasks/2026-10-25-ga1-ground-attack-ai.md)jh17、[HA-1](docs/ai/tasks/2026-10-25-ha1-attack-helicopter-ai.md)直升机待测

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
