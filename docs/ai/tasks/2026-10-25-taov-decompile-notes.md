# TAOV-DN TAOV 0.7.21 本机反编译要点（只交笔记，不交源码）

> 给执行者：这张卡就是你的提示词。第 3 段的做法已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：关闭（被替代：用户另让 GPT/Codex 完成完整反编译，见第 6 段；Grok 未执行）
- 来源：用户 10-25："算了还是你来解析TAOV和控制学"；jar 方式拍板"让 Grok 本机反编译"
- 执行：Grok 4.6 / xhigh；允许替代：Grok 4.7 / xhigh
- 准入：本机有运行用 jar `The Adventure of Valkyrien-Skies Forge-1.20.1-0.7.21-all.jar`（整合包 mods 目录）、能跑 Java 17+ 与 Python、能推 GitHub
- 审查：Claude Opus 5.5 / 高（用笔记做解析与离线飞控模型）；专责验收：无
- 基线：`feat/arm-seeker@1db68c4c` ｜分支名：`feat/arm-seeker`（推完照常并 `integrate-20261014`）
- 部署：本卡不部署（仅文档）
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)；背景：[解析报告](../reports/2026-10-25-taov-ai-control.md) 第 4 节
- 不许碰：任何游戏代码；**不许把反编译出的 .java / .class / jar 放进仓库或推 GitHub**（TAOV 版权保留）

## 1 目标与玩家可见结果
把 TAOV 造 AI、开飞机的真实算法写成笔记推上来，让 Opus 按真实控制律做离线飞控模型（3D 机动台预演），并核实 TK-006 的 6 个疑点。玩家暂时看不到变化。

## 2 已证事实
- 运行版是 0.7.21（10-25 latest.log 堆栈里的文件名）；我们编译对照的是 0.7.2（build.gradle）。**以 0.7.21 为准。**
- Opus 已用同一脚本反编译 ControlCraft 2.24.13（Modrinth 公开版，SHA-256 `2af29ccf…`），本卡不用做 ControlCraft，只需报告 mods 目录里 ControlCraft 的**实际文件名**。

## 3 做法（定死）
1. 下载 CFR 0.152：`https://github.com/leibnitz27/cfr/releases/download/0.152/cfr-0.152.jar`（放仓库外）。
2. 运行（输出目录必须在仓库外，脚本会拒绝仓库内路径）：
   `python tools/ai/taov_decompile.py --jar "<mods>/The Adventure of Valkyrien-Skies Forge-1.20.1-0.7.21-all.jar" --cfr <cfr.jar> --out D:/5-taov-decomp`
   `manifest.txt` 里标 `MISSING` 的目标，在 jar 里按类名搜一下（可能改了包名），找到就写进笔记并注明新路径。
3. 读反编译结果，写 `docs/ai/reports/2026-10-25-taov-decompile-notes.md`，格式：
   - 开头：jar 文件名、大小、SHA-256（抄 manifest）；ControlCraft 在 mods 里的实际文件名。
   - 每个类一节：完整类名｜作用一句话｜字段（名、类型、**默认值**）｜每个相关方法：签名 + **伪代码或公式**（写清变量含义与单位，能看出是格/秒还是格/拍、弧度还是度）｜常量｜NBT 键｜谁调用它、在哪个线程（服务器 tick / VS 物理线程）、多久一次。
   - 公式可短引原文一两行；**不许贴整段方法体或整个类**。
4. 必答 12 问（每问一段，答"是/否/数值 + 依据类.方法"）：
   1. `AIAirForceInducer.aiAirControlLinear`：机头误差怎么算（轴角？分偏航/俯仰？）；用不用当前角速度做阻尼；总增益/偏航增益/俯仰增益怎么乘；横滚两项（激进/平衡）公式。
   2. `angleTolerance` 是死区、满舵角，还是别的？
   3. `wm(...)` 的完整公式：速度→角速度上限，零速时为何偏航上限为 0。
   4. 推力/速度律：`idealSpeed`、`maxDeltaVelocity`、`speedGain`、`w2vExtraDrag`、`basicFwdDrag` 各自怎么进公式；"applying excessive force" 的阈值和之后怎么处理。
   5. 力和力矩最后经哪个 API 施加：ControlCraft `PhysShipWrapper`、VS `PhysShip`，还是别的？调用频率。
   6. `IAirParamsContext` 全部方法与默认值；`LogicalAir` 全部字段（目标方向、manual、速度从哪来）。
   7. `AIFlightBlockEntity`：`overrideTargetDirection` 写一次是否一直有效（锁存）、多久失效、何时被 ai_air 覆盖；`setSpeed` 与 `setIdealSpeed` 区别；`setManual` 与 `yawManual/pitchManual/rollManual` 的单位；`maxYawOmega/maxPitchOmega` 的单位、默认值、是否写 NBT、有无 getter；机头由什么定义（方块 facing？）。
   8. `AIAirBlockEntity` 与 `experimental_ai.AiAirBlockEntity`：`setShouldAITick(false)` 后跳过哪些逻辑（只停决策，还是武器/索敌也停）；状态机各状态与转移条件；24 个攻击参数各管什么；有没有把"玩家（人）"当目标的来源。
   9. `TaovAirTargeter`、`TaovNavalTargeter`：目标怎么排序；`scheduleSearch` 默认冷却；`TaovAIBase.tickServer` 里各方块的调用顺序。
   10. 武器（`AIWeaponBlockEntity`/`AIWeaponEnum`、experimental 武器、`GunBlockEntity`、`AIBigCannonControllerBlockEntity`）：开火锥角、距离、冷却；`tossVelocity` 单位；`randh/randy` 含义。
   11. `AIManagerBlockEntity`（及 `AiPlaneBase.tickHealth`）：discard 的全部条件与阈值（`noPlayerCounts` 上限、`expireDistance` 默认、NO_MASS 判据、lifetime/TIME_OUT）——对应"控制区外刷出几秒就被删"。
   12. 刷出（`AIPool.spawn`、`TaovAISpawningUtils.spawnVehicleFromUnit`、`ShipGenerator`）：初速度与姿态；回池/再刷出是否重置黑板与飞控参数（omega 被我们限过后是否残留）；池船体停在哪。
5. 推送前 `git status` 只应有这份 md（和本卡第 6 段）；照常 `git push origin feat/arm-seeker` 并并入 `integrate-20261014`。

## 4 验收（不许删改）
- 笔记含 jar 文件名+SHA-256、ControlCraft 实际文件名。
- 12 问全部作答，每问有依据类.方法；找不到的写"未找到"和已搜过的类名，不许猜。
- 第 3 段第 3 步列出的每个目标类都有一节（manifest 中 MISSING 的写明去向）。
- 仓库内无反编译源码：`git show --stat <提交>` 只含 `docs/ai/reports/2026-10-25-taov-decompile-notes.md` 与本卡。
- 公式与单位能让 Opus 不再开游戏就写出 `aiAirControlLinear` + `wm()` 的等价实现（Opus 审查时逐式复核）。

## 5 自检
- [ ] 已推送，提交号：
- [ ] manifest.txt 已抄入笔记
- [ ] 12 问全答
- [ ] `git show --stat` 只含笔记与本卡

## 6 结果（执行者填）
- 10-25 本卡未由 Grok 执行。用户另让 GPT/Codex 把 TAOV 0.7.21（SHA-256 `81911adf…`）与 ControlCraft 2.25.6（运行版）完整反编译并按用户要求存档在私有分支 `research/taov-controlcraft-ai-20261025@36b8bfea`（1,844 + 807 个 Java 文件、20 篇分析）。这与本卡"只交笔记"的限制不同，是用户的决定；该分支不并入 `feat/arm-seeker`/`integrate-*`。
- 第 4 段验收项保持原文未改；本卡按"被替代"关闭，不按验收打勾。12 问的答案见该分支 `docs/ai/reviews/taov-controlcraft-20261025/` 与本仓库[解析报告](../reports/2026-10-25-taov-ai-control.md)第 6–7 节。

## 7 风险与未知
- 0.7.21 可能改了包名或混淆；按类名搜不到时如实写。

## 8 审查结论
- Opus 10-25：用 research 分支源码逐式核对 `AIAirForceInducer.aiAirControlLinear`、`AirController`、`AIFlightBlockEntity`、`PhysShipExtension`，已移植为 `tools/ai/taov_flight_model.py`（测试 12/12，轨迹回放与 JS 对拍通过）。第 4 段最后一条（能据此写出等价实现）由 research 分支满足；其余条目针对"只交笔记"做法，不适用。本卡关闭。
