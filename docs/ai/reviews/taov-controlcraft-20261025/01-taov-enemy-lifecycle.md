# TAOV：敌人生命周期与证据导航

对象：用户提供的 TAOV 0.7.21 jar（SHA-256 81911ADF…）；不是对所有同版本发行物的断言。本组结论是反编译代码和 jar 内 NBT/JSON 核对，未启动游戏。带“建议”的段落不是已有功能。

## 读图顺序

- [01a：真实蓝图、刷新池、航母生成器](01a-taov-blueprints.md)：先确认哪些代码实际有内置载具。
- [01b：水面导航、选敌、舰炮/鱼雷](01b-taov-naval-decision.md)。
- [01c：两代旧飞机决策与武器](01c-taov-legacy-air.md)。
- [01d：新飞机感知、行为树和运行时](01d-taov-experimental-air.md)。
- [01e：新武器模型与实验舰炮命令](01e-taov-weapons.md)。
- [01f：可复用边界、风险及验证场景](01f-taov-findings.md)。
- [01g：世界状态、岛屿生产、舰队任务与新岛屿原型](01g-taov-world-layer.md)。

这里追到 AIFlight/AIHelm 的控制输入；其后姿态控制、世界坐标/船坐标、VS 施力见[运动链](04-taov-motion.md)。不要把三代飞机系统混成同一条调用链。缺少生产调用的判断附[全源符号引用索引](evidence/taov-callsite-audit.json)，限定本用户 jar 的 Java 树。

## 入口与时钟

[TaovMod 注册 AI 方块](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/TaovMod.java#L76)、[BE 注册](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/index/blocks/TaovAIBlockEntities.java#L26)证明旧 naval_navigator / ai_air、experimental_ai_air 和旧 vscontrolcraft:ai_cruiser / ai_jet 都是注册实体，而不是只剩未使用类。注册只证明可加载，是否随自然刷新出现还取决于蓝图和资源池。

[服务器 tick](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/events/TaovServerEvent.java#L78)：ShipGenerator 自己只处理 START；END 才推进 TimeCache、游戏事件、海路 clearance、AIPool、船威胁扫描、IslandWorker、IslandLevelRuntime。[AIServer.init](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/AIServer.java#L15)加载蓝图、air/naval 参数，再加载池 SavedData；ServerStarted 调池重置。

[TaovAIBase 初始化](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/TaovAIBase.java#L28)构建行为树并 onSpawn；tickServer 只有 shouldAITick 为真才调用 tickAI。onSpawn 缓存质量、设 spawned 和 shouldAITick；onDiscard 只清 spawned 并回调子类。不要推断 discard 自动清除所有武器、缓存和高层状态。

## 世界刷新 → 选蓝图 → 部署

[ShipGenerator](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/workers/ShipGenerator.java#L82)默认 generationGap=1200，计数比较有额外一拍；主世界玩家抽样数量 floor(players/2)+1，1200 格内玩家去重，和平难度不刷，活动池数量达到12停止这一入口。上述数字来自 [Config 默认值](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/Config.java#L19)，实际服务器配置可能覆盖，生成器还把若干配置复制为 static final。

每个抽中的玩家：避开结构 → 优先附近未停泊舰队 → 战役 → 安全区/保护/阵营判断 → 普通世界事件池。附近舰队一次最多从库存部署3艘，成功后从 reserved 移到 deployed 并记录船 ID；不会仅凭列表存在自动生成实体。岛屿机场有 bombers 库存消费，玩家等级至少3才能进入飞机刷新分支。自然飞机生成还取决于候选池中是否实际有 aircraft/bomber。

[强度范围](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/util/TaovAISpawningUtils.java#L185)按玩家等级、世界紧张度和 EASY/NORMAL/HARD 的0.85/1/1.15系数算上下限；[权重抽样](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/util/TaovAISpawningUtils.java#L157)将 weight 至少按1处理。这是内容/难度选型，不是从战果学习出的策略。

[统一生成入口](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/util/TaovAISpawningUtils.java#L108)以 namespace/name 建 SchematicKey，调用 AIPool.spawn；池耗尽或船删除时先用 taov:blank 建空船槽，再重试。成功后给 AIBlockNetwork 附 AIVehicleBlackboard（阵营、雇佣、战役、舰队等）。派系关系具体影响选敌的方式由后续各脑实现，不能只看 blackboard 存在就认定所有脑都遵守。

## 池、部署与回收

[池时钟](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/management/AIPool.java#L67)：100 tick 校验船是否还存在、60 tick 把库存船静态并归位、10 tick 更新附件/假玩家、100 tick 缓存活动数。availableAI 是库存，getFreeAI 是 persistent 减库存，名称易误读。

[spawn](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/management/AIPool.java#L345)检查真实船、AI附件和库存资格 → 从 available 移出 → setStatic(false) → onPreRepair → 蓝图 repairAt → onPostRepair → VS teleport 设置位置/旋转/线速度/角速度 → onSpawn。回收 [discard](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/management/AIPool.java#L310)则静态化、onDiscard、加入 available、恢复储存蓝图（代码连续调用 restoreAI 两次）、onPostRestore、移回 yard、remass。不是删除真实船然后重新分配同一 ID。

[AIBlockNetwork](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/valkyrienskies/attachments/AIBlockNetwork.java#L38)是同船对象/监听器注册表和内存黑板。活跃对象寿命设3，网络每次 tick 递减，低于0移除；相同船上的脑按接口收集飞控、舵机、武器。它不是跨舰战术协作总线。attachedData 和注册表均 JsonIgnore；onDiscard 清 attachedData。

[持久化](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/management/AIPool.java#L461)保存船 ID→center/storageSchematic 和 yard 坐标；反序列化清 availableAI。[启动恢复](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/management/AIPool.java#L138)在20 tick后 reset 所有记录船回池，不等价于恢复上次战斗的战术执行进度。

## 损毁判定与战果出口

[AIManager 每40 tick评估](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_manager/AIManagerBlockEntity.java#L269)按原始质量比例算 hpRemain；无玩家、lifetime/maxTime、质量阈值决定回收。质量失败调用 startCrash、战果通知、可选掉落，120 tick后 discard；超时/超距另用 AIDestroyType。lifeCounter/maxTime 是每轮评估计数，不可直接当游戏 tick。

[战果出口](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_manager/AIManagerBlockEntity.java#L239)进入 TaovBattleUtils.updateDestruction；需要训练时应接这里的明确原因，并区分摧毁、回收、离场。当前这条链未显示“每次部署独立 generation token＋每发弹 outcome”契约；不能把同一个复用船 ID 的后续活动误归到前一场。
