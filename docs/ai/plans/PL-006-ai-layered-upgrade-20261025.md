# PL-006 AI 战斗分层升级：在能用的旧 AI 上怎么一层层加新东西

> 给策划（Claude Fable 5.1 / 最高）：先读完第 2 段全部输入并查技术卡索引，再动笔。至少给两个方案、各写代价；用玩家的话写，不写类名和代码。你不写任务卡、不派单、不改代码、不定制导数值（那是 GPT 6 Astra 的事）。

- 类型：疑难决策 / 版本路线
- 策划：Claude Fable 5.1 / 最高｜拍板：用户｜复核：Claude Opus 5.5 / 高（只查可行性与成本，不改方向）
- 状态：暂停，等用户定（10-25 解析已完成：TAOV 0.7.21/ControlCraft 2.25.6 反编译在 `research/taov-controlcraft-ai-20261025@36b8bfea`，Opus 结论见[报告](../reports/2026-10-25-taov-ai-control.md)第 6–9 节；[TAOV-DN](../tasks/2026-10-25-taov-decompile-notes.md) 被替代关闭。用户 10-25 定"全部做完"：S0 持杆者 + 九项修复见 [AI-S0](../tasks/2026-10-25-ai-s0-pilot-authority.md)；新移动攻击逻辑第一版 = [TAC-1](../tasks/2026-10-25-tac1-tactical-fighter-ai.md)（写死规则 + 机动台，战斗机、虚空武器、默认关），运行待验）

## 1 问题（开卡人填）
旧 AI（10-18 前的虚空挂架）"基本上能用"，用户要分层升级、不影响已有 AI 载具、不再猜。要回答：在 TAOV 的 AI 之上，我们的飞行/战斗 AI 应怎样分层（观测、身份、弹药、持杆、战术、王牌），每层怎么验证、默认怎么开关，先做哪层；并"解析透控制学和 TAOV 是怎么制作 AI 和飞机 AI 的"，让后续每张卡都站在已证事实上。

## 2 输入（开卡人列；策划必须全部读完）
- 用户原话（10-25）："分层升级 不影响之前的ai载具 但是我告诉你之前的ai是基本上能用的 你升级别像刚才一样乱猜什么挂架导致无法使用"；"要不然你就重构整个ai战斗逻辑和设计 或者再次基础上分开升级"；"或者 再次基础上你解析透控制学和taov是怎么制作ai和飞机ai的"；"不行就交给fable…如果选择fable你得把控制学和taov放在github里面"；"那个4个挂架是装饰 其发射导弹并不看挂架 是ai的虚空挂架"；"本来就是让FV80打noxes2"。
- 用户拍板：基线 = 10-18 之前（虚空挂架）；王牌对手 = 指令短时间仇恨（已做 `/radar_ai feud`）。
- TAOV 与控制学解析（含 ControlCraft、飞控回路、持杆顺序、单位、疑点、反编译清单）：[报告](../reports/2026-10-25-taov-ai-control.md)
- 技术卡索引命中：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（本轮新建，含不变量与无效试法）
- 已做：[AI-LR1](../tasks/2026-10-25-ai-legacy-restore.md)（非战役 AI 恢复虚空武器、仇恨指令；直升机/导弹船/轰炸兜底待做）；[王牌卡](../tasks/2026-10-25-campaign-ace.md)；工具 `tools/ai/ace_viewer.html`（3D 机动回放，读 `logs/radaraddon/ace_*.ndjson`）。
- Codex 实体武器线：[ACM-R2](../tasks/2026-10-18-acm-r2-weapon-outcomes.md)（战役/联合/V2/ACM 仍用实体）。
- 反编译源码与 GPT 20 篇分析（含 S0–S4 路线）：`research/taov-controlcraft-ai-20261025@36b8bfea`；离线飞控模型 `tools/ai/taov_flight_model.py` + 3D 机动台。

## 3 现状判断（策划填）

## 4 方案（策划填，2–3 个）

## 5 推荐（策划填）

## 6 拆卡草稿（策划填）

## 7 拍板（用户填）
