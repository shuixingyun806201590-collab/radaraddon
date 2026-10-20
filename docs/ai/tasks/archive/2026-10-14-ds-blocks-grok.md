# 积木编程：接入、界面与旧图迁移（Grok 实施）

- 状态：planned｜owner：Grok｜reviewer：非本卡作者（GPT 或 Claude 另一会话）
- 设计：[07-blocks](../../designs/ds-ai-workbench-v2/07-blocks.md)。基线：分支 `ds-blocks-core`（基于 `fix/ds-review-20261014`）。
- 已完成（P1，Claude）：`deadlystrike/v2/blocks/` 语言目录 48 块、`B1` 文本编解码、编译器（中文诊断定位到积木）、虚拟机（回执、被拒回滚、持续动作只计批准 tick、预算与轮转、同拍幂等、状态存档）、快照适配器、3 个内置能力文件；`python tools/ai/test_ds_blocks.py` PASS 162。未接入游戏。
- 与 [C5](2026-10-14-cr-c5-workbench-scope.md) 的关系：本卡替代 C5“内置能力模块（数据驱动，去掉写死执行器）”那一项；C5 其余项（快照真实来源、威胁参数、全服预算、provider 状态）与 [D1/06 支付](../../designs/ds-ai-workbench-v2/06-payment.md)不变。
- 禁区：不改导弹气动/制导/瞄准与开火解算；积木只请求已有 `DsActionKind`。不改 V1 `DsNodeKind` 顺序、旧 NBT 键。数据类型一律顶层类。

## P2 运行时切换（先做）
1. `DsBrainSpec`/资产里每个能力实例保存积木文本（`B1`）；APPLY 时 `DsBlockCompiler.compile` 一次，`DsBlockPlan` 挂在该脑的编译结果上；删除 `DsModuleCompiler` 的静态 `cache/cacheHash`。
2. `DsBrainRuntime.tick`：对每个实例跑 `DsBlockVm.tick`，把 `DsBlockEmit` 转成 `DsActionProposal`（priority、resources、target 原样），交给现有 `DsActionArbiter`；按执行回执调用 `DsBlockVm.settle`（批准/拒绝都要回报）。删除 `propose()` 中按模块 id 写死的分支。
3. 内置模块从 `data/radaraddon/ai_v2/blocks/*.blk` 加载（资源读取在服务器启动/重载时，不在 tick）；`DsModuleDefinition.catalog()` 改为读这些文件，节点数取真实积木数。补齐 01 §7 列的其余能力（尾炮、近/远距弹、AGM、直升机机枪、BVR）为 `.blk`。
4. 旧存档：已应用的 V2 脑（只有 moduleId）迁移为对应内置 `.blk` 文本；迁移前后决策对照测试。

## P3 单位控制器与存档
1. 新建顶层 `DsUnitController`：快照 → 虚拟机 → 仲裁 → 适配器 → 回执。`FighterAirPilot.tickComposed` 与 `DsShipBrain` 只实现适配器接口；水面船应用 V2 脑后能动（修昨日审查第 4 条）。
2. `DsBlockVmState.save()` 按 shipId+hostGeneration 存 `SavedData`；武器冷却/弹药按 shipId+挂架另存，不随脑 hash 清零。
3. 快照每个字段写明真实来源（C5 第 4 条）；`DsSnapshotSense` 只映射。

## P4 编辑器界面（`DsAiWorkbenchScreen`）
按 07 §7 八条实现：分类调色板、形状吸附、内嵌字段与单位、诊断红框（用编译器的 blockId+message）、撤销重做、复制换 id、试飞预演（预设情景逐拍显示请求与批准）、能力卡视图（开关 + 暴露字段滑块 + 状态）。改内置能力自动另存为用户模块（新 id，修订 1，蓝图固定修订）。网络包只传 `B1` 文本，服务端重新编译，不信任客户端的编译结果；文本长度用 `DsBlockCodec.MAX_TEXT`。

## P5 旧图迁移
1. 新建 `DsLegacyBlocks`：V1 图（`DsLegacyGraph.parse` 的节点）编译成 `DsBlockPlan`（跳转式指令；回跳标 backEdge）。对照现有 `DsLegacyGraph.step` 行为写等价测试（WAIT/持续机动/SET_VAR/条件分支/GOTO 环）。
2. 能结构化的图生成积木文本显示；不能的只读显示、照常运行。
3. 通过后删除 V2 内 `DsLegacyGraph.step` 运行路径；V1 `DsGraphProgram` 保留到旧控制台下线。

## 代码验收（每阶段）
- `python tools/ai/test_ds_blocks.py` 与全部 `tools/ai/test_ds_*.py` 通过；新增各阶段测试（P2 提案转换与回执、P3 水面船适配、P4 网络包边界、P5 等价对照）。
- 本机 `compileJava --offline`；涉及游戏代码交付时按环境说明 `reobfJar`。
- 游戏冒烟（C5 要求）：轰炸机 + 机炮卡，服务端 trace 计数 提案/获准/回执/FIRED 与预期一致；水面船 V2 脑能动。
- 未运行写“未验”，不宣称性能达标。
