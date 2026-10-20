# 工作区上下文与修复经验整理

- 状态：done；owner：GPT / workflow-20261012；完成日期：2026-10-12。
- 范围：规则、工作流、交接、经验、辅助工具；没有修改游戏 Java/资源/配置，没有打包部署。
- 基线：旧规则 7 份保存在 `../archive/2026-10-12-workflow/`，manifest 有原始字节 SHA256；无 Git 差异基线，不假称创建提交。

## 实际修改
- 精简根 AGENTS、HANDOFF、DEV_ENV 与两条 Cursor 规则；README 接入共用入口，旧 Deadly Strike 文档标记为历史参考。
- 游戏工作区新增 AGENTS 和 Cursor 路由；新增 GROK.md 作为手动接手说明，不声称所有 Grok 客户端自动读取。
- `docs/ai/`：流程、模块路由、边界约定、模板、归档说明和待验任务。
- `工作经验/INDEX.md` 与 5 条主题经验，保留 4 份旧笔记。待验证问题不冒充修复经验。
- `tools/ai/workspace.py`：只读 context/log/check；日志支持 gzip、错误分组、原因链、项目栈、按关键词找低频失败。

## 检查结果
- `python -m unittest discover -s tools/ai -p test_workspace.py -v`：5 项通过（不同根因、重复堆栈、gzip 中文、崩溃报告、完整包名计数）。
- `python tools/ai/workspace.py check`：入口预算与文档链接通过。
- 7 份历史备份哈希核对一致；build 与 3 个既定目标 jar 均为原 B3736B40…，没有部署动作。
- 对真实 latest.log：216,393 行压为默认 42 行摘要、约 2.9 KB。只选前 8 组，低频错误需按关键词或原文补查。
- 调整前规则要求 AGENTS+HANDOFF+DEV_ENV，共 863,065 字节；调整后最小 AGENTS+HANDOFF 约 5.6 KB。额外任务/经验按需读，字节减少不等于总 token 同比例下降。

## 验证中发现的统计错误
先前网络包正则漏了完整包名，256 应更正为 257；源码与同哈希产物 javap 均确认。已更新经验和待验任务、前次报告；未修游戏代码。
这属于需要交给后续修复任务的真实超限风险，不能因为文档整理完成就标成已修。

## 交付
不需游戏重启/重新入库。当前已开启的 AI 会话应重新读取根 AGENTS 与短交接；新会话通过所在客户端的规则机制或用户显式指定入口读取。
后续重要修复使用 `工作经验/lessons/` + INDEX；过程与失败尝试放各自任务卡，交接不再增长为历史流水。
