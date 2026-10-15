# EW-01 构建身份行 + 正式化 Early Warning 1.0.0

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 完整设计原文在 `origin/docs-agent-workflow` 同名卡。本文件保留验收原文并填写第 5/6 段。

- 状态：执行中（Grok 4.6 / xhigh，工作树 `D:/5-ew01-identity`）
- 来源：PL-001 #1 + #13
- 执行：Grok 4.6 / xhigh
- 审查：Claude Opus 5.5 / 高（另一会话）
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew01-identity`
- 部署：本卡不部署（合并后由 EW-02 部署）
- 不许碰：modid `radaraddon`、注册名、语言**键**、存档键、网络包、`seal` 密钥逻辑

## 1 目标
每个 jar 都能说出自己是哪个提交；对外名字变成 Early Warning 1.0.0，许可证不再允许随意复制。

## 4 验收（不许删改）
1. `tools/ai/test_build_identity.py`（新）编译真实 `BuildIdentity`：完整 properties → 期望行逐字相等（含 `bread=1`）；缺文件 → `build=unknown dirty=true`；`commit=unknown` 的 properties → 行里 `dirty=true`；协议顺序保持。**交付时演示：把 `line()` 改回不含 commit，测试失败。**
2. `tools/ai/test_workspace.py` 增用例（用临时 zip 冒充 jar）：无 `--commit` 拒；dirty 拒；提交不符拒；一致则写入一行且协议列含 `eo=4`；新旧两个 jar 同在报错。
3. `compileJava --offline`、`reobfJar --offline`（含 sealCores）成功，产物为 `build/libs/early-warning-1.0.0.jar`，包内有 `radaraddon/build.properties` 且 `dirty=false`（干净工作树构建）；manifest 有 `Implementation-Commit`。再提交一次（可以是空白文档改动的本地提交，不推送）后重新 `reobfJar`，包内 commit 跟着变成新提交（贴两次 `unzip -p` 输出）。
4. `python tools/ai/workspace.py check` 无新增失败。
5. 游戏内（交 EW-02 实测清单）：日志身份行与部署日志提交号一致；模组列表 Early Warning 1.0.0；旧存档照常进；按住 F3+C 10 秒触发调试崩溃，崩溃报告含 `Early Warning build` 段；`agent.jsonl` 有同一身份行；遥测文件头 `mod=1.0.0`、`commit` 与身份行一致、`proto=356`；创造栏和按键分类显示"预警线 · …" / "Early Warning: …"。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] compileJava / reobfJar 输出末几行
- [ ] 验收 1、2 通过数；验收 1 的反例失败输出
- [ ] 无吞异常；`BuildIdentity` 读失败走 unknown 而不是抛出
- [ ] 协议 / 存档键 / 注册 ID：未改（只加 getter）
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 冲突列表
- [ ] 未违反 TK-001 不变量
- [ ] LICENSE 第三方段、`credits`、README 署名 jhf13 三处都有

## 6 结果（执行者填）

待第一次干净 `reobfJar` 后填写。
