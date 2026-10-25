# 03b — 现有训练、联合任务和可落地的反思升级

基线同 [03](03-radaraddon-integration.md)。本轮没有启动训练，没有凭源码推断现存冠军进步。

## 1. 当前训练究竟学什么

ACM 是受边界约束的参数进化：`AcmGenome` 有 25 个实数，包括反应/瞄准误差、进攻/风险风格、WVR/BFM 门槛、诱饵和防御参数。它不生成新的 Java 战术、不自动发明武器，也不扩大感知范围。离线机动仿真仅评 MANEUVER_SUBSET；不能把离线晋级称为全武器实战晋级。[基因范围](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/AcmGenome.java#L6)

`AcmEvolution` 保留前 1/4 精英并重新评分，其余从前半选父本、交叉、有限区间高斯扰动；每字段突变概率 0.30、sigma 为字段跨度 0.10，初代 spread 0.15。这是“寻找已有动作参数的较好组合”，不是模型看到失败便理解因果。[进化算法](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/train/AcmEvolution.java#L8)

评分包含击杀、损失、命中、生存、交战/撤退、弹药浪费、机炮和协作；执行卡有探索分。正式晋级另走 `AcmPromotion`，默认 12 回合为同种子换边、1v1/2v2/3v3，每阶段不得明显退步；总均值达到进步门槛且至少赢 4 个配对。晋级分主动扣除“尝试战术”奖励。ABORT 不当有效战绩；完成验证后才原子保存并安装批准参数。默认 12 回合仍不足以保证所有地图/弹种泛化。[评分权重](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/train/AcmFitness.java#L42)、[换边与晋级门](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/train/AcmPromotion.java#L32)、[发布已验证档案](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/train/AcmTrainer.java#L269)

因此“冠军还是 g0”只能说明它仍是本轮判据下的冠军：候选可能无提升、有效回合不足、晋级没完成、场景优势未过门，也可能存在评分/执行 bug。必须先查每方发射与伤害链，再看统计；不能直接加探索分来强迫换冠军。

## 2. 学习回执层与 ACM 训练不是同一个系统

`DsLearnPilot` 按世界 session 给船发可撤销 lease，有限载具预算、同拍唯一决策、lead/range/对准/有弹门；`nose` 打开 receipt，只有真实接纳的弹体才计实际发射。卸载、返航、停服与旧 lease 分离。`DsLearnHits` 按 shot 身份回传实际质量/方块/实体伤害及敌我，不修改伤害本身。[门控和收据](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/learn/DsLearnPilot.java#L46)、[结果入口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsLearnHits.java#L21)

`DsLearnReward` 对重复、非有限或≤0伤害不奖励；未知距离不能假为0；发弹扣弹药成本、命中/击杀另计，返航补弹不当击杀。`DsGameTrainAdapter` 明示本类没有启动真实训练会话；它提供日志桥和仅清理本世界已跟踪弹体的 reset。保留这层作评估证据，不应因类名 Learn 就宣称大脑在游戏里持续训练。[结果奖励边界](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/learn/DsLearnReward.java#L18)、[训练桥实际职责](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/learn/DsGameTrainAdapter.java#L3)

V2 武器的 `DsDecisionAudit` 在执行前复制观察和选择原因，执行后补回执、消耗、shot IDs；当前 termination 标为 EXECUTION_RECEIPT_ONLY，scenario 默认 UNKNOWN。优点是不会让结果倒改“当时知道什么”；缺口是它还不自动证明任务成功、失败原因或被否决方案更优。[执行前后证据](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsDecisionAudit.java#L27)

## 3. 已有联合任务及其边界

`DsJointTasks` 已按真实库存把单位识别为 SEAD/STRIKE/SCOUT/SUPPORT，并有护航、压制、协同打击、撤退与目标占用。来弹优先防御/诱饵；SEAD 需已定位辐射源，护航受编队 tether；失链超100拍退却。连接规则是同阵营近距200格且LOS，或双方实际装有同IFF电台；电台链当前模型是同维度+IFF，不包含距离/地形/带宽。[通信链](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsJointTasks.java#L80)、[角色动作](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsJointTasks.java#L227)

这些不是“战役已经完整学习联合战术”的证据：ACM 在 FighterAirPilot 联合入口明确退出；手工 V2 又有自己的优先级。应将未来联合指令变为 ACM 的上层目标/约束，允许 ACM 执行规避和拦截，而不是让两者轮流抢飞控。角色选取/库存分析可以继续复用 DsJointTasks，任务执行结果应回到同一任务账。

## 4. 反思建议：结构化归因，不写拟人自述

新增 `Decision→Execution→Effect→Mission` 四层关联账，所有记录带世界、单位generation、场景/种子、策略版本、武器档案、输入观察来源/时间戳、动作、拒绝原因、shot UUID和物理模式。结果分 UNKNOWN、失败、部分成功、确认成功；未观测结果不能补全为“没命中”。

每次失败先判层级：无有效观测/过期共享情报 → 决策选择不适合 → 有意图但挂载/射界/库存拒绝 → 飞控跟不上 → 实际发射后制导/碰撞失效 → 命中但任务效果不足。上游bug样本冻结并标 NOT_TRAINABLE，不能逼策略学会绕过错误执行器。

离线回放同一可见观察对比最多数个合法备选，只生成反事实候选；真实优势必须经相同种子换边复测。保留解释为可验证的事实，例如“8次进攻窗口中6次因未进入枪口角窗被拒，先调整进入航线后复测”，不写“AI意识到自己犯错”。

多武器训练按能力逐层解锁：稳定机炮/FOX2/FOX3 → ARM/AGM/炸弹/鱼雷各自动作合同 → 护航与压制任务 → 混合空海编队。目标函数优先任务成功与友伤约束，另统计存活、暴露、耗弹、时间和补给；避免“只活着”“乱发弹”“不停打牌”取得高分。策略不得通过读真实敌机目标/弹药NBT来变聪明。

晋级要求除总分外逐武器、机型、任务和对手分桶；固定保留集与轮换种子、双边交换、旧冠军联盟、不同出生方位/高度/遮挡/雷达损坏、低TPS与失链。记录置信区间、异常率和最差任务表现，不能凭一次漂亮击杀升级。先离线筛选，再受预算约束的真实VS小场试验，最后单机与专服多人压力场。

可将上游实验 air 的 intent、perception、navigation 模块作为可替换执行/决策插件，但须适配共同观察与能力接口、保证单一控制权并重做公平性回归。它的默认感知和我们的ACM不同，直接替换会改变训练环境。
