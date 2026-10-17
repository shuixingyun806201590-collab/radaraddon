# ACM-R2 首阶段验证与封存证据

对应 [R2任务卡](../tasks/2026-10-18-acm-r2-weapon-outcomes.md)。这不是完整R2验收，也不是独立审查。

### 自动化与证据
- test_acm_r2_fire_gate.py：64条生产 gate/context/adapter 断言；空挂载、扣弹边界、生成拒绝/重试、生成后异常、冷却、政策拒绝、准备阶段、光电失锁、ARM/GPS绑定及排雷动画仅ACCEPTED。原样移植 e970a3b9 的 tryLittleBomb/spawnLittleBomb，空挂载不得生成弹的反例失败；不是完整旧类或实际MC。
- test_acm_r2_loadout.py：13条真实 scanner 断言；完整 e970a3b9 scanner 在同船号跨世界反例失败；新码通过。palette 数据由边界替身注入，不能视为游戏读块已验。
- test_acm_r2_decision_audit.py：22条真实 adapter→gate→episode→JSON→复盘断言，含生成故障不进入奖惩、UNKNOWN、多因、幸运违规、去重、跨局/迟到拒绝、容量、保存/重载、旧格式、转义及actor/裁判隔离；撤销奖惩隔离后反例失败。违规/断链的直接注入合同测试不代表任务级观察器已经接通。
- 既有 ACM 接线通过；strike 14条行为断言及旧守卫/破坏检查通过（守卫仅补充）；学习B2 44条、review 41条通过。B2-link首次因缺少既有AiNoseGun三项边界依赖而编译失败，补测试替身后39条与Python桥通过，未改该机炮源码。
- compileJava 已通过一次；最终源码完整封存另记，游戏与独立审查未运行。
- 已 fetch 核实远端 integrate-20261014 仍为32c638e3；deploy九文件逐一hash-object与e970a3b9快照一致。本会话没有改动/回滚/提交它们。


## 源码与封存

- 实现源码：`feat/acm-r2-joint-20261018@ce02f96346ee`，已推。
- 可复现封存源码：`build/acm-r2-current-20261018@4ec2a3d2e304`，已推；合并保留磁盘现装 `86d8114bac1c` 的冲击波改动，未改其源码/贴图。仅经验索引尾部冲突，保留R1/原生生命周期/冲击波三条入口并压缩本会话关键词以守预算。
- `34fa74a1` 与 `86d8114b` 均为构建提交祖先；前者在先前磁盘CEBE包的源码中不是祖先。运行进程当时实际加载版本未确认，不根据磁盘jar冒称运行版本。
- 两次 `reobfJar --offline` + `sealCores` 均通过。特性包DD00F83B…仅封存，最终联合候选以本段为准。
- 最终包 `60702547` 字节，SHA256 `08E6B1E21AF9AD5365847CD87060EBF584AA066D0A2C9AC5B92EFC00EC1F02B3`；内置build `4ec2a3d2e304`、dirty=false、aes-gcm、指纹c1cd4be4。r/p/f三个dat存在，三个Work.class均不在包内；保留现装冲击波纹理。
- 封存：`D:/5-acm-joint/build/releases/acm-r2-current-4ec2a3d2.jar`。
- 先检测到游戏运行，未覆盖；之后自然退出，经复制前两次复查无游戏/服务器进程，按授权部署海猴 `mods/early-warning-1.0.0.jar`，复制后hash一致。没有结束任何游戏进程。
- 原CEBE包完整备份：`early-warning-1.0.0.jar.bak-20261018-acm-r2-CEBE33A0`。旧F419/0EDC等备份不动。
- 已通过原workspace.deploy_log的全部身份/封存/双身份校验，packs参数仅限本机现有海猴，记录在 [部署记录](../deploy-log.md)。TAOV2 Sea Power、2.3c未同步；专用服位置未确认，未同步。
- 不改协议、注册ID、原训练记录或正式冠军策略。existing九个源码blob在deploy目录和最终构建树均与原快照一致。
- 编译/封存/部署已完成；客户端、专用服、逐种武器实际发射/效果、长训内存与性能仍运行待验。首阶段生产边界回归不能证明整个R2或联合AI升级完成。
