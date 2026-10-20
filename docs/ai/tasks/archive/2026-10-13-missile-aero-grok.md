# Grok：导弹能量与 AGM 过靶回追修复

> 总交接：[AGM完整任务](2026-10-13-agm-complete-grok.md)。细则已拆：[历史段](../../archive/2026-10-13-missile-aero-grok-history.md)。

- 状态：changes requested；owner：Grok / missile-aero-20261013；构建负责人：待指定；reviewer：GPT（本聊天）。Grok 不填写通过。
- 基线：开工 `dc8adca67eeff4467c8eaf22b3519a072f8062a9`。
- 用户目标：AGM/对地对海弹首次扑空高速空中目标后，几乎不能极限回转命中；空空/地空只在剩余能量与几何允许时少量成功。
- 范围：旧气动、弹种差异、过靶与回归。不迁移全弹种，不改伤害/引信/配方/外部弹。

## 本轮要点

按历史段 A→D 实施：先修 integrateAero 单位/子步/增能，再阻力与弹种，再 AGM 过靶状态；禁止只加阻力或随机降命中率。交付源码、测试、证据索引并标 review，交 GPT 独立验收。

必读：`FlightKernelWork.integrateAero`、`FlightPublisher`、`MissileFlightProfiles`、`MissileGuidanceSystem` AAM 分支、[气动审查](2026-10-12-missile-aero-review.md)。

## 当前状态

- 原实现 `fbddbbb`、返修 `7dcc2be`，经 `228f83e` 继续修。S1/S2 静态审查曾通过。
- [返修卡](2026-10-13-missile-aero-gpt-review.md)；[原交付](../../evidence/2026-10-13-aero-review/grok-delivery-607773a.txt)。
- 未执行新探针、构建或游戏。AGM 总卡 A11 仍未迁移。
