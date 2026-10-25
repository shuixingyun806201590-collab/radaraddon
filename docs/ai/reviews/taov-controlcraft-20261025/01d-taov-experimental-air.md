# TAOV：experimental_ai 新飞机链

仅针对用户 jar。experimental_ai_air 已注册，但12份内嵌蓝图没有使用，不能把下列能力归给现有 dragonfly；见[实际装配](01a-taov-blueprints.md)。新 AiAir 与旧 AIAir 类名仅大小写不同，集成须区分完整类名。运行待验。

## 1. 单拍执行流水线

构造器绑定 AIBlockNetworkAirArsenal、BasicWorldTargetCandidateProvider。constructAI 从注册表解析 treeType，合并树/模块配置、持久配置、临时覆盖再构树。tickAI 顺序：刷新配置 → sensor.sample → avoidancePerceptor.sample → trace → targeting.beginTick → decision.beginTick → navigation.beginTick → 基类行为树 update → commandBuffer.clear → navigation.apply → finalAvoidanceProcessor → 分派武器请求 → actuator.apply → tickFlight → trace.flush。依据：[AiAirBlockEntity:129](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/AiAirBlockEntity.java#L129)。

决策、导航意图、武器请求、执行分层；tickFlight 把方向、速度、手动角速度写给同船 AIFlight。shouldAITick 门控关闭整条高层流水线，不只是某个飞行动作；AIFlight 底层仍独立更新。低层见[运动链](04-taov-motion.md)、[导航链](04a-air-navigation.md)。

AIServerAirConfigs 提供 ai_config/air 参数文件；修订触发重绑/重建。可调配置不是学习参数自动更新；本链未见优化器、回放训练、策略选优或奖励持久化。依据：[AIServerAirConfigs:8](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/config/AIServerAirConfigs.java#L8)。

## 2. 候选、分类、评分、保持

BasicWorldTargetCandidateProvider 默认搜索500格，保留最近32个世界候选，调试候选另加。玩家排除 FakePlayer/旁观者/本船乘员；船排除本船及 AIPool AI。直接读真实位置速度，不走雷达、视线、阵营权限。调试 spinalyzer 目标偏置4096。默认分类：玩家AGL≤20、船≤40为地面；地形≤海平面+2为海面；速度≤理想速度×0.5为慢；船最大包围盒边≥32为大。船额外偏置1，取 ShipThreatService 攻击设施权重1.25、资源0.35、弱点0。依据：[BasicWorldTargetCandidateProvider:124](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/targeting/provider/BasicWorldTargetCandidateProvider.java#L124)，[BasicWorldTargetCandidateProvider:209](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/targeting/provider/BasicWorldTargetCandidateProvider.java#L209)。

AirTargetingRuntime 分别维护攻击目标和威胁，默认20 tick刷新、1000格丢失、目标最低分-1000、威胁最低分0；dogfight 可添加评分修饰器。失效、主动请求和周期触发重选。**currentSelection=null 时每拍收集候选**，空场多机性能需独立测，不能按每20拍估计。依据：[AirTargetingRuntime:216](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/targeting/runtime/AirTargetingRuntime.java#L216)。

## 3. 行为树与阶段切换

注册表15项，默认 basic_bomb_cycle：平飞/俯冲炸弹、平飞/俯冲火箭、鱼雷/弹跳弹及自适应版本、火箭追击、弹道追击、dogfight_cycle、3个 dogfight 单阶段 loiter 测试树。注册测试树不等于自然生成已用或完整战术已验。依据：[AirBehaviorTreeRegistry:42](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/decision/tree/AirBehaviorTreeRegistry.java#L42)。

攻击周期公共骨架先脱险/中断，再检查目标；有目标进入攻击/离场切换，无目标8字盘旋。意图反馈推动树，不是每拍随机换动作。依据：[AttackCycleTreeFactorySupport:19](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/decision/tree/factories/AttackCycleTreeFactorySupport.java#L19)。

DogfightCycle：维护评分修饰器 → 防御优先 → 有目标则攻击或重占位 → 无目标8字盘旋。ThenUntilElse 分别设进入/退出条件，避免单拍角度变化就重置。依据：[DogfightCycleTreeFactory:30](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/decision/tree/factories/DogfightCycleTreeFactory.java#L30)。

DogfightTacticalMonitor 保存滑动窗口，目标改变/时间回退清窗口，同拍样本替换，属于短期记忆。默认窗口18拍，进入/保持阈值不同。防御实际检查后方、近距、低视线角速率比例；虽计算 hardDefenseThreat，shouldEnterDefense 不直接返回该字段，不能称已接入硬告警。依据：[DogfightTacticalMonitor:8](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/decision/nodes/dogfight/DogfightTacticalMonitor.java#L8)，[DogfightTacticalObservation:97](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/decision/nodes/dogfight/DogfightTacticalObservation.java#L97)。

## 4. 空战攻击与开火承诺

DogfightAttackIntent 只支持 AUTOCANNON/CANNON/DUAL_CANNON。无目标或适配武器明确失败；有目标时读历史、预测轨迹、求稳定锚点、估计对准时间和剩余时间、计算当前弹道最近点，再过安全修正、readiness 与开火窗口。射击锁存和连发窗口存入状态；退出时清自身地形、避碰、弹体威胁等服务槽。依据：[DogfightAttackIntent:105](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/navigation/intent/dogfight/DogfightAttackIntent.java#L105)。

这实现了预测与短期记忆，不等于已有雷达感知、制导武器管理或战斗后反思。尤其 dispatchRequests 调 releaseBomb/releaseWeapon 不消费返回布尔值；release_requested 不代表真实发射成功，更不代表命中。依据：[AiAirBlockEntity:389](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/AiAirBlockEntity.java#L389)；末端见[武器链](01e-taov-weapons.md)。

## 5. 承接边界

可复用意图生命周期、短期轨迹、进入/保持迟滞、候选/评分分离、服务槽清理、debugTrace。应把候选提供器替换成授权传感器航迹；所有意图最终经过统一安全、敌我、弹药、同拍发射门；新增发射回执→弹体结果→任务事件。行为树作可靠技能执行器，学习优化被约束的技能选择/参数，不能绕开执行门。
