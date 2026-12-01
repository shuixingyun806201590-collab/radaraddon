# 车组选弹与有人自动组装炮塔
- Owner / 构建负责人：Codex 本会话；工作树 D:/CodexBuilds/radar-import-1201；分支 feat/crew-ammo-auto-turret-20261201。
- 基线：d79234e3a2b4fa21daf39e7c015a65f304e60925
- 用户要求：炮手/车长数字键选弹及HUD；炮弹开始推进后锁定直至实弹发射；任意职能座位有乘员自动组装胶结构，无人收起，覆盖手动/红石激活习惯。
- 范围：crew选弹/同步/客户端按键HUD、装弹机状态机、turret占座组装；不推进暂停的坦克炮美术/新弹种。
- 约定：选弹是同一门炮共享状态，由服务端授权和串行处理；不在锁定时排队更换；乘员包括玩家及存活NPC。空座先归正炮塔/炮管再回落，复用现有守恒流程，不直接销毁装配体。
- 检查：锁定时间边界、拒绝请求、物品守恒、占座变化与装配失败退避、相关既有回归、完整构建封存；后台游戏台架由云优化会话独占，不部署；完成主动合整合线。

- CBC实际发射解锁复用 cannon/naval/NavalCbcBridge.onProjectileShot；不新增外部Mixin硬引用。开放装弹机的ready→empty仅驱动旧退壳动画，不作为解锁证据。

## 已实现
- 默认 1 穿甲 / 2 高爆（沿用用户热栏键绑定），炮手/车长在第一、第三人称均有图标、库存、选择框和锁定提示；没有可用 CBC 快速炮闩选弹能力时不显示。保持现有一车一门车组受控炮规则。
- 推弹锁从成功插入且开始动画那拍设置，BE 保存，实际开火解锁；旧 R 和数字键共用服务端门，最多每车每 tick 一次；无库存拒绝，无客户端乐观改弹种。
- 占座用真实活乘员，全部职位都算；空座 20 tick 缓冲，安全归正拆回，入座取消收起。初次读档空座有 40 tick 缓冲；失败重试隔 40 tick。无车组座位的旧设施保留原手动方式。

## 验证
- `test_crew_rules.py`：531 项通过，开放装弹机守恒/分层/协议及 7 个签名检查通过。
- `test_crew_ammo_occupancy.py`：624 项实际生产周期/锁/占座规则检查通过，另含关键接入约束。
- `CrewAmmoPacketsTest.java`：真实编码/解码 1028 组往返（含锁位 128、能力、指示点开关、非法选项保真由服务端拒绝）通过。
- 两轮 compileJava 通过；完整 `reobfJar --offline` / `sealCores` 通过；最终源代码 750c157d1，dirty=false，r/p/f 三封存且 Work.class 已移除。测试环境 Windows 需 Python `-X utf8`、JAVA_TOOL_OPTIONS `-Dfile.encoding=UTF-8`，否则原脚本捕获 javac 输出时 GBK 解码失败；新纯测试首次补齐 Geom/AmmoRules 依赖后通过。
- 实机待验：双人共享选弹、推弹前退回动画、推弹后拒绝及发射解锁、全离座归正/再次入座、NPC/断线/重登。台架归云优化会话，本轮仅 GitHub，不部署。

- 复查：重复点当前弹种只确认显式选择，不打断在途托架；显式保存的 AlAmmoLocked=false 优先于旧 RAM 阶段推断，避免刚发射时保存又被旧阶段重锁。
- `workspace.py check` 未通过项均为基线既有：INDEX 超预算、cloud-farmesh-review-2 一条失效链接、四个其他模块经验页超 5 KiB；本轮不改其他会话文档，当前新增链接可解析。

## 交付
- 最终候选：`C:\Users\3k9s\.codex\build-cache\radar-import-1201\candidates\crew-ammo-auto-turret-750c157d1.jar`；SHA-256 `4711e9e5f5f56e6e93b25accbacfeb3d9c73d583e4accbcdb7909c55f2d3ce92`。
- [验证清单](../evidence/crew-ammo-20261201/validation.json)；产物未复制到任何游戏/专服目录。源码与记录主动合入 `origin/integrate-20261014`（同次推送保留功能分支）。
