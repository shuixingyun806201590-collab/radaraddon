# TAOV：旧飞机决策

证据基线同[生命周期](01-taov-enemy-lifecycle.md)，仅静态查证。“旧”按实现路径区分；jar 内三份 dragonfly 实际使用 `ai_air + ai_flight + ai_weapon`，见[蓝图证据](01a-taov-blueprints.md)。

## 1. 执行与目标

`blocks.ai_air.AIAirBlockEntity.tickAI` 顺序为行为树 → awareness.tick → tickFlight；后者把 manual、角速度、世界目标方向、速度写给同船所有 AIFlightBlockEntity。因此本拍决策可能消费上一拍感知。TaovAIBase 的 shouldAITick 门控会阻断整个高层 tickAI，但不自动停止 AIFlight 独立更新。依据：[AIAirBlockEntity:243](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/AIAirBlockEntity.java#L243)，[AIAirBlockEntity:226](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/AIAirBlockEntity.java#L226)。低层见[运动链](04-taov-motion.md)。

行为树先分攻击/巡航，攻击再分对地/对空。对地 Chase 包括追击、离开、爬升规避、重入；Toss 为 FlatLeave → FlatArsenal → FlatEnter → FlatAdjust。对空走 AttackAirAction；非攻击状态绕目标或锚点巡航。实际入口：[AIAirBlockEntity:168](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/AIAirBlockEntity.java#L168)。

TaovAirTargeter 默认范围 1000 格。船候选限非本船、非 AIPool AI、在玩家拖带船 ID 集合内；玩家候选排除 FakePlayer、旁观者，并限制范围和高度。搜索通常间隔 2 分钟，找不到则航点巡航、120 tick 再搜；分类每 15 秒，有效性每 2 分钟重查。可随机选玩家或船，调试 spinalyzer 目标优先覆盖。没有真实雷达、遮挡、探测概率或阵营判定。依据：[TaovAirTargeter:56](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirTargeter.java#L56)，[TaovAirTargeter:111](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirTargeter.java#L111)。

SharedAIData.AIR 优先选择恰被一架锁定的船，再随机选择；每拍登记锁定。这是目标聚合，不是编队任务/互保。依据：[TaovAirTargeter:142](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirTargeter.java#L142)。

**实际缺口：** filterTarget 计算 capable 后恒返回 true，不会排除无可用武器目标。船分类把 isBig 设为 slow，并使用自身 XZ 判海面。这里确认代码行为，尚未在游戏复现后果。依据：[TaovAirTargeter:152](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirTargeter.java#L152)，[TaovAirTargeter:163](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirTargeter.java#L163)。

## 2. 武器动作

FlatArsenalAction 扫同船武器；鱼雷/弹跳弹要求海面、地面、慢目标，炸弹要求慢目标。当前组无效/不适用或 60000 毫秒墙钟期限到才加权重选。FlatAdjust 分火箭/炸弹轨迹、鱼雷/弹跳弹截获预测，进入误差容差才 multiToss→fire。依据：[FlatArsenalAction:59](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/ai/air/cycle/FlatArsenalAction.java#L59)，[FlatAdjustAction:337](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/ai/air/cycle/FlatAdjustAction.java#L337)。

AttackAirAction 优先 AUTOCANNON，再 CANNON、DUAL_CANNON；无武器或参数则失败。弹道提前量求解后机头对准，平面预测偏差 <35、竖向 <10 才触发 fire。规避方向/时间含随机锁存，未见通过战斗奖励更新策略。依据：[AttackAirAction:56](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/ai/air/AttackAirAction.java#L56)。实际弹体后端见[武器链](01e-taov-weapons.md)。

## 3. ONNX 究竟做什么

`collisionAvoidanceControl` 调用 computeCollisionAvoidanceOnnx，但 `ONNX_DISABLED=true` 直接回退 V0；该文件仅见初始 true 和错误时设 true，没有启用写入。`AVOID_PROJECTILES=false` 也不等于默认具备弹体规避。依据：[TaovAirAwareness:45](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirAwareness.java#L45)，[TaovAirAwareness:234](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirAwareness.java#L234)。

若另行启用，TaovAirOnnxAvoidance 从服务器 ResourceManager 取 `taov_core:ml/best_model.onnx`，懒初始化 OrtSession，只推理、无训练/权重保存。输入 [1,27]：机头方向 3、归一化速度方向 3、期望方向 3、16 条 120 格归一化障碍射线、常数 0.5、离地间距归一化 1。注意没有实际速度大小、敌机/武器/奖励。首输出至少 2 个动作，夹到 [-1,1] 后作为偏航/俯仰修正，名义 55°/35°再乘危险增益 1..2.35，最终用动作幅度加权避障方向。用途是局部避障，不是武器选择或战术学习。维度/推理失败回退 V0；模型缺失不等于整个 AI 不运行。依据：[TaovAirOnnxAvoidance:58](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirOnnxAvoidance.java#L58)，[TaovAirOnnxAvoidance:124](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirOnnxAvoidance.java#L124)，[TaovAirOnnxAvoidance:208](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirOnnxAvoidance.java#L208)，[TaovAirOnnxAvoidance:444](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air/TaovAirOnnxAvoidance.java#L444)。

## 4. 更早的 ai_jet / ai_cruiser

注册表还保留 unstable AiAttacker、Cruiser，树含优先拉升、路径攻击/投弹、追击/规避、盘旋、Suicide/Fire，经 IAirCannon 发射。使用独立 AirBaseTargetSelector：约 600 格水平范围，60 tick 扫描、10 tick 分类、5 tick 选择，按接近速度/朝向/距离评分。依据：[AiAttackerBlockEntity:80](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/blocks/attacker/AiAttackerBlockEntity.java#L80)，[CruiserBlockEntity:55](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/blocks/cruiser/CruiserBlockEntity.java#L55)，[AirBaseTargetSelector:20](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/targeting/AirBaseTargetSelector.java#L20)。

12 份内嵌蓝图没有这两类，故不能认定自然生成会走它。其 tickServer 在 super 后再显式 tickAI，而基类已有调用，存在同拍双跑风险；需对应实例计数验证，不应推断 dragonfly 双跑。

可复用投放周期、武器族约束、弹道预判和执行接口；接入学习前应替换全知选敌、恒真过滤与墙钟，并补真实发射、命中、击毁回执。参数配置、随机机动、ONNX 推理均不能直接标为“在线训练”。
