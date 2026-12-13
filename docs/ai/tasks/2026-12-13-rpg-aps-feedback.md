# RPG-APS-FEEDBACK：RPG 命中反馈与 APS 弹药外观 / VMOD 恢复
- 执行：GPT（用户直接交办），workspace c4c02b9f52ff；登记时间：2026-12-13 15:06:35（UTC+8）。
- 独立审查：本任务 independent_review 会话；实现者不自填审查通过。
- 构建负责人：本会话尝试容器构建与专项验证；原机发行由现有构建流程完成。
- 基线：integrate-sead-dead-20261210 @ ab8e07bf7db3ecbc24d4021ddbc3eb640ffa4494。
- 源码分支：fix/rpg-aps-feedback-20261213；源码提交：施工中，完成后补充。

## 1. 用户问题与本阶段交付
portable_rpg_item_2 命中无 APS / 爆反车辆看不到爆炸；命中爆反只掉装甲；APS 拦截反馈少。
APS 实际有弹但模型显示空仓；VMOD 保存 / 放置后又显示无弹。
本阶段修实际代码与必要回归，交付 GitHub 源码并报告构建 / 实机边界。

## 2. 已查经验与不变量
已查技术卡索引，命中 TK-001 船坞爆心、TK-010 胶附设备唯一库存及生命周期。
- RPG 沿现有真实碰撞 / 世界爆点入口，声音与粒子只用已确认的世界坐标；不重复换算。
- 保留 B2A §3.2a/r4：RPG / APS 效果不调用 level.explode、WeaponDestruction 写入口、ExplosionEvent 或额外载具 HP 通路。
- ERA 保留单次消耗与拦停；APS 保留敌我、概率、弹药 / FE、冷却、CIWS 收尾。
- APS 库存仍以 Items 为权威；不能根据外观造弹，不能绕过 VMOD 容器保存设置。
- Create / TAOV 装配体库存只有一个持有者；AI 租约失效须恢复真实玩家开关及弹药外观。

## 3. 施工范围
- effects 子任务：bread/rpg/BreadRpgTerminal、bread/hardkill/BreadApsEngage、必要纯视觉发送 helper。
- aps_state 子任务：BreadApsBlockEntity / BreadApsLauncherBlock / BreadApsContraptionDevice 的库存到外观刷新。
- 主会话：入口 / 依赖 / 资源核对、文档、集成、必要构建；独立子会话只审查。
- 本轮不调整 RPG 杀伤、APS 拦截能力或虚空装填规则。

## 4. 固定验收项
1. 普通命中、VS 车体命中、ERA 吸收、APS 拦截分别有可见 / 可听反馈；通常 RPG 射距不能被默认 32 格粒子分发截掉。
2. ERA 与 APS 反馈仅视觉 / 声音，不追加真实爆炸或载具 HP 伤害；每枚弹只收尾一次。
3. 地面、VS、Create / TAOV 上 APS 的 0 / 1 / 2 / 3 / 4 发外观与现有容量映射一致；开关 / 无电不妨碍库存恢复后的显示修正。
4. NBT 在 onLoad 之前或之后加载均恢复弹药显示；模拟 VMOD 保存再放置，Items / FE / 冷却保留，旧 NBT 仍可读。
5. 客户端更新包及渲染状态不被旧方块状态回写覆盖；保留 AI 虚拟外观、租约撤销与拆装唯一库存。
6. 新回归需在实际旧源上能失败；真实 MC / Forge API 局部编译与整包 reobfJar --offline 分开记录，不能用替身通过冒充游戏已验。
7. 推送前检查上游是否推进、保留其他会话改动，独立审查真实最终差异。

## 5. 当前证据
- 已验证当前远端源 blob，独立工作目录不改其他会话。
- BreadRpgTerminal 的 ERA 分支在 effects 之前返回；RPG / APS sendParticles 默认距离仅 32 格（将以 MC 1.20.1 字节码核实）。
- BreadApsBlockEntity.load 不要求刷新 rounds，关机 launcher 无 ticker；延迟载入 NBT 可能保持空外观。
- 真 RadarFeBuffer.setStored 不触发 dirty；既有 APS 测试 facade 曾触发 dirty，会掩盖本次顺序问题。
- VMOD 上游 SchematicActionsQueue 先 addAndRegisterBlockEntity 再 load；当前整合包版本另待核对，不把上游实现等同已验用户安装包。

## 6. 验证与发布
施工中；未完成整包构建、未生成发行 jar、未部署、未运行用户整合包。
