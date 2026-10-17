# ACM-R2 首阶段验证与封存证据

对应 [R2任务卡](../tasks/2026-10-18-acm-r2-weapon-outcomes.md)。这不是完整R2验收，也不是独立审查。

### 自动化与证据
- test_acm_r2_fire_gate.py：64条生产 gate/context/adapter 断言；空挂载、扣弹边界、生成拒绝/重试、生成后异常、冷却、政策拒绝、准备阶段、光电失锁、ARM/GPS绑定及排雷动画仅ACCEPTED。原样移植 e970a3b9 的 tryLittleBomb/spawnLittleBomb，空挂载不得生成弹的反例失败；不是完整旧类或实际MC。
- test_acm_r2_loadout.py：13条真实 scanner 断言；完整 e970a3b9 scanner 在同船号跨世界反例失败；新码通过。palette 数据由边界替身注入，不能视为游戏读块已验。
- test_acm_r2_decision_audit.py：22条真实 adapter→gate→episode→JSON→复盘断言，含生成故障不进入奖惩、UNKNOWN、多因、幸运违规、去重、跨局/迟到拒绝、容量、保存/重载、旧格式、转义及actor/裁判隔离；撤销奖惩隔离后反例失败。
- 既有 ACM 接线通过；strike 14条行为断言及旧守卫/破坏检查通过（守卫仅补充）；学习B2 44条、review 41条通过。B2-link首次因缺少既有AiNoseGun三项边界依赖而编译失败，补测试替身后39条与Python桥通过，未改该机炮源码。
- compileJava 已通过一次；最终源码完整封存另记，游戏与独立审查未运行。
- 已 fetch 核实远端 integrate-20261014 仍为32c638e3；deploy九文件逐一hash-object与e970a3b9快照一致。本会话没有改动/回滚/提交它们。


## 源码与封存

待最终构建后填写；当前游戏运行，不覆盖jar。
