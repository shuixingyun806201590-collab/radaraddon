# 稳定性：VMod / Copycats 预览 AssertionError

- 类型：**代码**（复测后才能定兼容责任）｜优先：中｜状态：planned｜owner：待指定｜构建负责人：待指定｜reviewer：非作者
- 基线：从 [stability-followup](2026-10-12-stability-followup.md) 拆出。本轮不修游戏。

## 问题
海猴 `logs/latest.log` 2026-10-11 22:38–22:48：约 10,340 次 `Failed to load block entity` 后接 AssertionError，另一次维度 net handler 缺失。涉及 FakeLevel、Copycats、Create。

## 本轮只做（接手后）
固定构建，以含 Copycats 的最小蓝图复测预览/取消/退世界，再确认兼容责任。未宣称性能损失比例或已修。

## 验收
同场景前后日志次数与是否崩；不能沿用 10-11 hash 当当前事实。
