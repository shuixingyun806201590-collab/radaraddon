# C5 AI 工坊 V2：收缩到最小纵向切片并修复已知缺陷

- 类型：**代码**（[D1](2026-10-14-cr-d1-workbench-economy.md) 已定：做支付，按 [06-payment](../../designs/ds-ai-workbench-v2/06-payment.md)）｜优先：高｜owner：待指定｜reviewer：**非规格作者**（GPT 写的规格，验收换人）
- 基线：设计 `docs/ai/designs/ds-ai-workbench-v2/`；实现分支 `ds-ai-workbench-v2`(78bab59) + `fix/ds-review-20261014`(1c413a9)；相关 [原卡](2026-10-13-ds-ai-workbench-grok.md)

## 问题（对照分支代码）
1. **规格过大，实现写死交差**：5 文档约 80KB、G0–G6、59 项。`DsModuleCompiler.compile` 不编译图，只查写死执行器名并用全局 static 单槽缓存；`DsModuleInstaller.planInstall` 写死 `"radaraddon:gun_attack"` 与 `NOSE_GUN` 绑定（违反原卡“不给轰炸机写特例”）；`DsModuleDefinition.catalog()` 10 个模块都是 revision 1、nodeCount 1。
2. **崩溃一致性**：账本/支付写在世界目录外的独立 txt/properties（`DsDeploymentLedger`、`DsPaymentJournal`），船与 host NBT 随世界自动保存。崩溃回滚后两边错位。
3. **退款可刷**：`DsPaymentJournal.decide` 中 TAKEN 且 `ABSENT` 即 REFUND；ABSENT 只查玩家**当前维度**账本文件。生成后、SETTLED 前崩溃，换维度登录 → 退款且船仍在。
4. **生产快照写死**：`FighterAirPilot.senseComposed` 构造 `DsSituationSnapshot(..., hardSafety=false, ..., nosePresent=true, ...)`，“缺枪 BLOCKED/硬安全打断投弹”只在假快照成立。
5. **威胁/自卫未定义**：实现取 800 格内最近敌方空中船，每 20 tick 每台 AI 全量 `getAllShips`（O(N²)），有敌机就弃任务追最多 80；投弹段机头朝下，“对准才射”几乎不成立。
6. **预算**：单脑每 tick 2048 指令、32 实例、256 节点（V1 约 100 步），无全服上限，快照构建不计入。
7. **provider 状态随脑 hash 丢失**：机炮冷却/弹药存在 `DsBrainRuntime.saveState`，`restoreState` 在 contentHash 变化时直接 return，重排/热更即清零。
8. **限流缺失**：`DsAssetLimits.MAX_SESSIONS=4` 全服共享；每次保存都编译+hash+fsync，主线程整文件重读重写。

## 本轮只做（最小切片）
- 内置能力模块（数据驱动，去掉写死执行器）+ 仲裁器 + host NBT 存储 + 一键安装 + 游戏内冒烟。
- 修 4、5、6、7：快照每个字段写明真实 provider 来源并有反例测试；威胁条件写成模块参数（距离/接近率/被锁定/持续时间），候选复用雷达/传感器缓存；全服每 tick 预算 + 轮转，决策降频 2–4 tick；provider 状态以 shipId+mount 独立存储。
- **阶段 P（支付，D1 已定）**：按 06-payment 实现 `DsQuoteService/DsPaymentService/DsPaymentSavedData/DsSpawnPlacer/DsPaymentAdmin`；删除 `DsPaymentJournal`、`DsSpawnReceipt`、自动退款与 `ds-ai-v2/payments`、`ds-deploy-v2` 旁路文件；含伴随船与 RTB 差价；按 06 §9 迁移旧数据。验收 06 §11 的 P01–P07（代码）与 G-P1–G-P5（游戏实测）。
- 顺序：先完成最小切片（能力模块+仲裁+host NBT+冒烟），再做阶段 P；仓库/包传输/TAOV 登记仍移出本卡。
- 拆分提交：学习脑 `deadlystrike/learn/` 不得与工坊同 commit。main 上任务卡和交接同步真实状态。

## 验收
- 矩阵只保留与切片相关约 15 项；桩测之外，必须有一次游戏内冒烟：服务端 trace 计数（提案/获准/回执/FIRED）与预期一致。
- 本机编译通过。

- 补充（2026-10-14 Claude）：“内置能力模块去写死”改由积木编程承接：[07-blocks](../../designs/ds-ai-workbench-v2/07-blocks.md)、[Grok 卡](2026-10-14-ds-blocks-grok.md)，核心在分支 `ds-blocks-core`。
