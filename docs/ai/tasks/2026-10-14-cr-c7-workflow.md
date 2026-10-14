# C7 协作流程与工具整理

- 类型：**代码**（文档与 `tools/ai/` 脚本）｜优先：中｜状态：待返修｜owner：Grok（本会话 g5+c7+c3+c10）｜构建负责人：Grok｜reviewer：非作者
- 基线：main `b69fbb0` / 分支 `ds-ai-workbench-v2`

## 问题
1. **交接页满了**：`AGENTS_HANDOFF.md` 6108/6144 字节，只剩 36 字节；约 10 条“已交付/无占用”旧条目未归档，正文被压成黑话（如“三包1BC157C8…保留Cursor C3/H1/H2”）。
2. **check 长期 FAIL**：`2026-10-13-missile-aero-grok.md` 8221B 超限，每个 AI 都写“不是我的”；另有 4 张卡 8.0–8.1KB。
3. **无主阻塞项**：主通道包号溢出在 [stability-followup](2026-10-12-stability-followup.md) 挂“owner 待分配”两天（PR #1 已修）；VMod/Copycats AssertionError（10,340 次）与类加载崩溃无人负责。
4. **构建无人负责**：Grok 测试卡“只测不改”、Claude 环境无 libs、GPT 副本在另一路径；T1–T7 被无主步骤卡住。
5. **部署记录三种说法**：交接写 2923C574；EO 卡写 DAB03EC7；破坏卡写替换了未登记的 261A1092（见 [G5](2026-10-14-cr-g5-deployed-jar.md)）。
6. **文档过时**：`docs/ai/WORKFLOW.md:44` 仍写“当前没有 Git 基线”；交接写“Claude修破坏5项”实为 6 项；eo-field-fixes 叠了三段“取代上方”。
7. **验收独立性**：工坊 V2 由 GPT 写规格又自己接手修复并验收。

## 本轮只做
1. 归档交接页已完成条目，恢复可读的完整句子；交接页只列活跃任务 + 链接。
2. `tools/ai/` 部署脚本自动追加 `docs/ai/deploy-log.md`（时间、目标路径、jar SHA256、源码提交、协议号）；交接只链接它。
3. `workspace.py check`：FAIL 项必须带 owner 与日期；超限卡拆分（missile-aero-grok 拆出历史段）。
4. 规则补两条：每张卡头必须有“构建负责人 + 源码提交”；规格作者不验收自己规格的实现。
5. 把 stability-followup 的 VMod/Copycats、类加载崩溃拆卡并指定 owner。
6. 修 WORKFLOW 过时描述；基线一律用分支+提交，每个 owner 一个 worktree。

## 验收
- `python tools/ai/workspace.py check` 通过；交接页 ≤ 5KiB 且无已完成条目；deploy-log 至少补录当前三包一行（来自 G5）。

## 本轮交付（待返修，未打包）
- 已交付弹药长条目归档到 [handoff-completed](../archive/2026-10-14-handoff-completed.md)。
- [deploy-log](../deploy-log.md)；`python tools/ai/workspace.py deploy-log` 可追加。
- `check` 超限 FAIL 带卡头 owner 与日期；`missile-aero-grok` 历史段已拆。
- WORKFLOW：去掉「没有 Git 基线」；卡头要构建负责人+提交；规格作者不自验。
- VMod / 类加载拆为独立短卡，owner 待指定。不修游戏。
