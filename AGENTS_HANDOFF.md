# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-16；维护本页前先重读，只修改自己的条目。
旧会话长指令可能仍在上下文：请重新读根 AGENTS。

## 当前任务与范围
- 策划 / Claude Fable（**只写策划卡、审查任务卡**，用户 10-15 定）：PL-001/002/003/005 已拍板（见 `docs/ai/plans/`）；[PL-004](docs/ai/plans/PL-004-ai-strike-20261015.md) W1–W5 **Fable 复审通过可开工**（10-16，改字已直接改入各卡第 3 段；W3 等 EW-11、W4 等 W1、W5 等 W4）。分支 `docs-agent-workflow`，未合 main。R3/K1/K2 裁决见各卡第 8 段。**FX-01**：A 已合 `03d7cca`（外露面必破用户选 A 保持），B `7ebb40c` 通过待编译，见[记录](docs/ai/reviews/2026-10-15-fx01-review.md)。**审卡结论**：EW-06 已合；EW-09/12/07/14/08/10/11、VS-01、TEST-01/02 可开工（02 等 01）；**FX-02 复看通过待编译**（`a9b8cec`；合入条件：Grok 编译 + 贴 `m_6532_` 映射行 + 实测 trace `snap=face/vel`）；**FX-03 审卡修后开工**（改字 5 处；船上方块命中开始伤露天人员一事待用户拍板，见卡第 8 段）；R6 已合；OP-01 代码审查修后合（船域实体判定改用船当前变换）。记录：[EW08/10/11](docs/ai/reviews/2026-10-15-cards-ew08-ew10-ew11-fable.md)、[EW09/07/14/R6/12](docs/ai/reviews/2026-10-15-cards-ew09-ew07-ew14-r6-ew12-fable.md)。
- OP-01 / Grok 4.6：[卡](docs/ai/tasks/2026-10-16-op01-backface-effect.md) `114d4bb` compile 47s 过；测试包 `ca26eac`（`cd17eec`+`114d4bb`）仅 EW-TEST-FX01，`munition=7`；PASS 3235+协议7、drops PASS 6。游戏引爆未运行（`/summon` submitted=0）。未部署三包、未推送 integrate。合整合线交 Opus。
- K3 / Grok 4.7：[卡](docs/ai/tasks/2026-10-15-k3-jamming-consistency.md) 复审通过，已合 integrate `b581de5`，未部署，游戏 a–g 待验。
- FX-03 / Grok 4.7：[卡](docs/ai/tasks/2026-10-16-fx03-legacy-blast-occlusion.md) `fx03-legacy-occlusion@6bb04ea` 必改 1 已推，待 Opus 复看；未合未部署；游戏内运行待验。
- `integrate-20261014` / Claude：[整合包卡](docs/ai/tasks/2026-10-14-integrate-jar.md)。main+cr-rework-half+ds-blocks-core+红外返修+C8/C9，协议356；**不含** G4。待 Grok 构建。
- 吊舱：[G1–G6](docs/ai/tasks/2026-10-14-eo-tgp-feel-grok.md) 已合 main，运行待验。
- 本会话 / Grok C：EW-02 第 7 步日志+崩溃已填第 6 段（`build=d79d78ddb019`）。下一步 R0 四格对照，用三包现 jar、不改代码。不覆盖三包。
- 本会话 / Grok 4.6：R6 已推 `origin/r6-rcws-naming` `28dc557`，已合 integrate `25854d8`，**未部署三包**。隔离 `r6-rcws-test` 用基线 jar 建档再换 R6 jar 读入，无 `laser_targeting_pod` 缺块；6a/b/d/e/f 与 VS 组装仍运行待验。EW-12 复核仍无新类加载崩溃（仅 EW-02 F3+C）。
- `cr-rework-half`：C1/C2/C3/C10(3/4/6)/C7 审查通过，已进整合分支 `integrate-20261014`；[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md) 部分通过。运行待验。
- G4 / 他会话：[进行中](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。勿抢。
- C8 / C9 / 破坏 EO / 工坊 V2 / 导弹红外返修：勿抢。
- 弹药 G0–G4 已交付无占用：[归档](docs/ai/archive/2026-10-14-handoff-completed.md)。
- 动共享文件前核对变化；不以旧职责表当实时锁。
- 红外返修 `grok/missile-authority-ir` / Claude：[发射链卡](docs/ai/tasks/2026-10-14-ir-launch-chain-claude.md)。HUD 原因显示 + TAOV 冷目标热度修复；运行待验。

- 写卡 / Claude Opus（2026-10-15）：PL-001 已拆成 EW-01…EW-14 + R6（见 PL-001 第 7 段），除 EW-01/02/06 外**待另一会话审卡**。用户同意的决定已写进各卡第 7 段。**请对应作者改卡**：[PL004-W3](docs/ai/tasks/2026-10-15-pl004-w3-bench-scenarios.md) 去掉自做的 `/radar_bench` 第 0 步，改为在 [EW-11](docs/ai/tasks/2026-10-15-ew11-ai-benchmark.md) 的命令上加场景；[UI-002](docs/ai/tasks/2026-10-15-ui002-rcws-screen.md) 补"标题栏画 `this.title`"（R6 依赖）。另：本机有会话在 D:/5 重做 `cr-c10-rest` 第 1 项（无信号直接 return）——这是被驳回的错误做法，按 [EW-09](docs/ai/tasks/2026-10-15-ew09-c10-rework.md) 做。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 2026-10-16：FX-01/OP-01 Grok：`9532c5e`/`114d4bb` compile 过；测试包 `ca26eac` 仅 EW-TEST-FX01；PASS 3235+6；游戏引爆未运行。未部署三包。
- 2026-10-15：R6 `28dc557` 已合 integrate、未部署三包；隔离旧档已读入。EW-12 无新类加载崩溃。
- 2026-10-15：Grok C 填 EW-02 第 6 段第 7 步（身份行+F3+C）。船坞截图仍缺。R0 四格待用户进游戏。

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
