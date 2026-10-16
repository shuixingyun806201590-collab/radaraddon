# 稳定性：类加载崩溃复测

- 类型：**代码** / 运行复测｜优先：中｜状态：planned｜owner：待指定｜构建负责人：待指定｜reviewer：非作者
- 基线：从 [stability-followup](2026-10-12-stability-followup.md) 拆出。本轮不修游戏。

## 问题
10/05–10/11 保留 11 份 crash-report；9 份类加载失败，7 个类：FlammableCriticalMine、YardAuditEntry、AiWreckLoot、TorpedoNetOps、RadarDiagWorker、DsFigurineCrew、FlameLauncherOps。RadarDiagWorker 3 次；类都曾存在于当时 jar。缺类、初始化失败、加载器、运行中替换仍须区分。`MixinCannonMountRackAssembly` 直接调用 FlameLauncherOps，是优先排查点，不是已证明唯一根因。

## 本轮只做（接手后）
冷启动原场景复测，收集最早异常。不把旧报告算成当前未修数量。运行中盖 jar 造成的 CNF 见交接，勿当缺类修。

## 验收
新 crash/日志时间与构建 SHA；根因未证实时不写已修复。

复测已移交 [EW-12](../2026-10-15-ew12-classload-retest.md)。
