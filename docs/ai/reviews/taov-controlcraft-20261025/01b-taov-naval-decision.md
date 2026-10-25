# TAOV：水面选敌、走位和舰炮/鱼雷

均为用户 jar 静态证据，运行待验。真实内置水面图见 [蓝图证据](01a-taov-blueprints.md)。

## 导航脑与舵机分层

[AINaval 行为树](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_naval/AINavalBlockEntity.java#L137)并行三路：NavalCruiseAction 产生驱动方向；Pivot/Cooldown/Monitor 处理转向及监测；aim Selector 按 STOP → MOVE_TO_POINT/ARTILLERY_SUPPORT → FOLLOW → 保持目标周围走位 → PATROL_POINT 漫游 → 重选走位的优先级。

[控制汇合点](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_naval/AINavalBlockEntity.java#L87)通过同船 AIBlockNetwork 找所有 AIHelmBlockEntity，写 setThrust/setPivot，再从舵机读实际推力/角速/加速度及前向。tickAI 的顺序是树→tickHelm→awareness。上层决策读上一轮 awareness，不能错误画成异步感知完成后立刻同拍所有数据都新鲜。

默认 shootRange400、巡航速度12、最大角速度0.3、最小目标间距50、候选绕行半径100–350、安全碰撞距离100，都是 [类默认参数](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_naval/AINavalBlockEntity.java#L46)，蓝图可覆盖。Naval/Helm只解决水面移动；自身没有一个统一“分配所有武器攻击同一敌人”的 fire 方法。

## 选敌与编队命令

[选敌](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_naval/TaovNavalTargeter.java#L69)常规每600 tick重新挑选；无目标40 tick重试。玩家排FakePlayer/旁观者并检距离/高度；船排库存、自己、超范围与高度不适合者。NORMAL 排所有AI船；HIRED 用阵营/玩家队伍过滤；同岛属舰先剔除；手动/巡逻/移动/停止/炮援/跟随时返回不覆盖命令目标。余下随机50%尝试玩家，否则随机船，既非威胁最优也非雷达探测。

commandPatrol/MoveTo/ArtilleryMoveTo/Follow/Stop 已有可调用入口；[Follow](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_naval/AINavalBlockEntity.java#L208)包含 leader 与 slot。它能形成局部随行命令，但不能据此认定已经有跨飞机、导弹舰、雷达的联合任务分配。

[走位重选](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/ai/naval/target_select/NavalReselectAimAction.java#L34)围绕目标从100格起每50格一圈，每圈12个方位候选；拒绝离自己过近、路径过于靠近目标、前方碰撞者，选与预测方向夹角小的一点。[走位更新](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/ai/naval/target_select/NavalUpdateAimAction.java#L33)接近当前点、将穿过目标安全距离或前方碰撞就失败，允许Selector换点。这是局部几何规划，不是全域海图A*。

[障碍观测](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_naval/TaovNavalAwareness.java#L80)每2秒八方向检查狭窄水域；另在控制查询中融合前方12条射线、邻船及投射物TTC，最近15个障碍参与避碰。不能将默认 AI_NO_COLLISION=true 下的实机效果当作真实舰体避让能力；两者需分开验。

## 舰炮自己的选敌→弹道→炮架

[AIBigCannon.tickAI](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/cannon_control/big_cannon/AIBigCannonControllerBlockEntity.java#L556)每拍驱动 searchWorker/aimWorker/fireWorker 并验证目标，与NavalTargeter各有selected。它可能朝甲目标开炮、船体围乙目标走位。搜索包含各 targetingType 和队伍过滤，炮射界是独立约束。

[瞄准](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/cannon_control/big_cannon/AIBigCannonControllerBlockEntity.java#L398)有目标每2 tick解算；TORPEDO 用 torp()，其余 flatSecant，根据目标位置/速度及阻力/重力求角度，限俯仰和安全偏航。[发射门](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/cannon_control/big_cannon/AIBigCannonControllerBlockEntity.java#L444)要求有目标、安全偏航、yaw误差<5°、pitch<3°且友军不在火线上；再装填并triggerFire，装填时间/散布受buff和连续射击次数影响。不是真实命中回执驱动学习。

[炮架转动](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/cannon_control/CannonControllerBlockEntity.java#L218)把角误差转成pitch/yaw接口速度，补偿母船世界Y角速度；[triggerFire](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/cannon_control/CannonControllerBlockEntity.java#L89)对已缓存ICannonAccess发15→0的红石信号。

[CBC末端](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/mixin/MixinCannonMountBlockEntity.java#L172)实际调用 AbstractMountedCannonContraption.onRedstoneUpdate；taov$reloadCannon 分派 CBC大炮、机关炮、CBCMS鱼雷管、双联炮、挂架。鱼雷是本链火控模式＋CBCMS实体，并非隐形直接命中。炮弹/鱼雷出膛后的内部动力与损伤归CBC/CBCMS依赖，TAOV层的控制出口已经追到依赖调用边界。

旧炮控 scheduleReload 复制2槽样本作为装填输入；旧机载武器也有自动重装。构建公平训练时必须明确是无限训练弹药还是物流供给，不能仅凭GUI显示“剩余”就认定消耗了真实库存。

## 新舰炮不是新舰队脑

experimental_naval 注册了 ExperimentalBigCannonControllerBlockEntity、NavalBatteryOrder/Feedback 和两级弹道解算；但全树搜索 AIBlockNetworkNavalArsenal 的构造/调用只在其自身工厂，未找到Naval脑负责统一分配订单。新炮控默认idle，只消费已分配/调试订单。详见[武器研究](01e-taov-weapons.md)，不能把接口层当成已经完成的协同火控。
