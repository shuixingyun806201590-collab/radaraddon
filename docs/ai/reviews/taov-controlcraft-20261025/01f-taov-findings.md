# TAOV：确认的边界、风险与复用条件

本篇汇总前五篇代码结论，不是本轮修复清单，也不是游戏验收通过。未修改模组代码、存档、配置或部署；尚未测实体运动、命中率、船坞重用及实际资源包覆盖。

## 已有能力应如何表述

- 敌人生态已有等级/紧张度/阵营/岛屿库存/舰队任务，部署后分给独立船脑与飞机脑；不是所有机器共享一个战术大脑。
- 舰船有航点、炮击、巡逻、跟随和局部避碰，炮座独立找目标。飞机已有攻击周期、武器分类、弹道预判；新脑增加意图反馈、短期轨迹与阶段迟滞。
- 同船 AIBlockNetwork 是组件查找与生命周期广播；SharedAIData 是轻量目标锁定统计。它们不能直接提供跨机任务租约、火力去重、支援承诺或协同时间窗。
- 所有“支持某武器”必须分别核对：定义存在→组件可被脑发现→战术分支选择→发射创建成功→实际命中回执。18个枚举不代表18种全链都已实测。

详细依据分别在[生命周期](01-taov-enemy-lifecycle.md)、[蓝图](01a-taov-blueprints.md)、[海军](01b-taov-naval-decision.md)、[旧飞机](01c-taov-legacy-air.md)、[新飞机](01d-taov-experimental-air.md)、[武器](01e-taov-weapons.md)、[世界层](01g-taov-world-layer.md)。

## 静态阅读已确认、后果待实测

1. 旧机 filterTarget 计算武器适配后恒真；可能持续选中打不了的目标。旧目标分类 isBig=slow、海面位置取自身，也应分别立边界反例。
2. 新脑默认只扫描 AirWeaponHandle；旧 ai_weapon 不实现此接口。混装旧武器/新脑须显式适配并验发射，不能靠重命名完成迁移。
3. 旧 fire void 不传创建结果；新 weapon 有布尔结果，但上层 dispatchRequests 丢弃。训练不能按攻击意图加“开火/命中”分。
4. 新脑空目标时每tick扫候选；要按无目标、多目标、远目标三种场景测成本，不只测战斗中的每20tick刷新。
5. 旧 AiAttacker/Cruiser 的 tickServer 在 super 后再 tickAI。直接调用链可能重复更新；这两类不在12份内嵌图内，不能据此归咎现有 dragonfly。源：[AiAttackerBlockEntity:301](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/blocks/attacker/AiAttackerBlockEntity.java#L301)、[CruiserBlockEntity:125](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/blocks/cruiser/CruiserBlockEntity.java#L125)、[AiPlaneBase:208](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/blocks/AiPlaneBase.java#L208)、[TaovAIBase:88](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/TaovAIBase.java#L88)。
6. AIPool.spawn 先从库存移除再 repair，异常路径未见完整原子回滚；discard 连续 restoreAI 两次。池 ID复用和网络黑板清除需要 deploymentId 隔离，不能按 shipId永久归属训练局。
7. 内嵌 pool→schematic 有3个缺失key，但资源管理器与外部目录可补齐；这是jar闭包事实，不能写成运行包必缺图。蓝图摘要已保留实际NBT键。
8. ONNX 默认关闭，即便启用也只是局部避障推理；随机机动、可配置行为树、短期窗口均不等于在线反思/学习。

## 最小复用方式（建议，尚未实现）

保留现有载具池/蓝图、单机技能与控制接口，补生命周期验证；外层添加任务协调器：任务目标、角色、可用武器、期限、退出原因、部署代次。感知层提供有时间戳与来源的航迹；不把世界全知查询暴露给学习策略。武器适配层返回真正创建的弹体ID；伤害端产生命中/失效/拦截/卸载事件。任务完成、摧毁、返航、回收、超时分别评分。

低层飞控仍由确定性控制器约束；学习优化任务/技能选择和受限参数。先做离线、固定种子、双方互换位置/阵营的配对评估；只有真实开火、有效伤害、任务贡献支持的分数才允许晋级。复盘输出应关联“当时观察到什么→为何选这项→实际失败原因→下一轮候选修正”，不能由叙述文字自评分。

## 后续最小验证矩阵

- 资源：启动输出最终资源来源与key；自然刷新/固定生成分别成功、失败、缺图，不能静默生成空壳。
- 生命周期：同一池船反复部署/回收；重启、卸载、损坏、补图失败后库存和黑板无泄漏；不同部署结果不串局。
- 感知：同阵营、本船、远距、遮挡、失效、无可用武器；旧/新脑各测，避免只验一种。
- 武器：每个实际已装配弹种真实生成、冷却/无弹/创建拒绝、同拍重复请求、移动与旋转船；不能只用mock fire次数。
- 决策：攻击→离场→重入、失目标→巡航、防御→恢复；记录进入/退出原因及最大停留时间。
- 性能：无目标及多目标情况下1/8/32载具的候选扫描、路径服务、炮控与物理耗时，超预算须降频而非加线程读世界。
- 协作：目标归属/任务租约到期、重复火力、援军失败、母舰回收，全部验证安全退出。

本轮证据验证仅为反编译文件、调用点、NBT/JSON提取与文档链接；上述游戏矩阵未跑，不能把研究完成写为这些项目运行通过。
