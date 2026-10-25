# Control Craft 2.25.6：输入到船体运动的完整控制链

审读日期：2026-10-25。对象仅为用户提供的 `Control Craft Forge-1.20.1-2.25.6-all.jar`；版本和反编译出处见 [原件记录](../../reference/decompiled/controlcraft-2.25.6/)。本文是静态技术研究，不是实机验收，不修改游戏代码。

## 结论

Control Craft 提供可编程控制器、传感器、执行器、连接总线和物理接口，**没有发现与 TAOV 敌人系统等价的出生、阵营、选敌、战术规划、武器授权、战果学习入口**。不能把“会跟随一个目标姿态”称为“会作战”。实体注册的唯一自有实体是 `FlapContraptionEntity`，属于机械装置；没有敌机实体注册。[实体注册](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/registry/ControlCraftEntities.java#L20)

可直接学习的是：用可发现的执行器和反馈构成闭环；将目标选择与施力分开；保留真实推进/舵面能力。`standalone/projects/WarThunderFlight` 等是电路生成/实验代码，未发现从游戏初始化或 tick 调用它们的入口。名字像飞控，不代表游戏中已启用这套飞控。详见 [模板与武器核查](02c-controlcraft-templates-weapons.md)。

## 可复核的生产链路

1. `ControlCraft` 构造注册块、BE、Cimulink、兼容层；Forge `ControlCraftEvents.onServerStarting` 建立服务器引用、执行器环境、附件注册。常规 BE 从 `SidedTickedBlockEntity.tick` 分派服务端 tick。[启动](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/events/ControlCraftEvents.java#L44)；[BE tick](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/blocks/SidedTickedBlockEntity.java#L78)
2. 上游命令有四条：红石映射、CC:Tweaked 外设、Cimulink 电路、Control Craft 自带 Lua 计算机。座椅/手柄是玩家输入源，传感器是反馈源；这些输入自身不决定敌我。[输入及线程详解](02a-controlcraft-input-thread.md)
3. Cimulink 将具名端口传到 `Plant.onPositiveEdge` 的字段 setter。例如 `JetPlant` 接收 `thrust/horizontal/vertical`，写 `JetBlockEntity` 的同步字段。CC 外设亦写同一组字段。没有在这些 setter 中看到跨来源优先级仲裁。[JetPlant](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/cimulink/game/peripheral/JetPlant.java#L8)
4. 每个游戏 tick，Jet BE 用 `JetForceInducer.getOrCreate(ship).replace(position, this::getLogicalJet)` 注册/刷新提供器。它保存的是 **Supplier**，物理回调时再读取字段，不能称为游戏 tick 一次冻结的不可变命令快照。[Jet BE](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/blocks/jet/JetBlockEntity.java#L123)
5. VS 回调 `ExpirableForceInducer.applyForcesAndLookupPhysShips` 遍历提供器，`JetForceInducer.consume` 调 `InducerControls.jetTickControls`，再经 `PhysShipWrapper` 调真实 `PhysShipImpl.applyInvariantForceToPos`。目标是当前 loaded ship；普通地面 Jet 没有这条船体施力效果。[附件](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/attachments/ExpirableForceInducer.java#L38)；[施力](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/controls/InducerControls.java#L139)
6. `Observer.applyForces` 拷贝本次物理态到 `ShipPhysics`，BE/传感器/Lua 读取位置、速度、角速度、姿态，形成下一次控制反馈。[Observer](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/attachments/Observer.java#L34)

## 不同载具怎样利用这些组件

- 固定翼：上游给期望航向/姿态/速度，控制器输出左右舵面和尾舵偏角、发动机推力；`CompactFlap` 根据局部气流计算升阻力与力矩。它有速度依赖，不能在零空速时当无代价姿态力矩使用。
- 螺旋桨/旋翼载具：`PropellerController` 只在前方找到 `PropellerBlockEntity` 时出力；转速乘配置系数产生轴向推力与反扭矩。直升机总距/周期变距/尾桨配平并非该类自动完成，需要上层混控，或接项目已有专用旋翼。
- 水面船：差动推进、舵机角度可组合成航向/速度闭环，但当前 Propeller 公式没有水介质判断或船舵水动力模型，不能据类名宣称已模拟真实水中螺旋桨。
- 关节/炮塔：动态电机控制相对角或角速度；运动学电机直接规定子船姿态/位置；后者会设 static/pose，不能和正常船体飞控混为同一物理执行方式。
- 空间锚：按同协议、异船、同维度及距离筛选连接目标，位置 PID 与姿态 PD 直接出合力/力矩；适合定位/对接实验，默认不受发动机/舵面能力限制，不能作为公平战斗 AI 的通用动力来源。

每条公式、坐标、单位、限幅和实际调用位置见 [执行器与数学](02b-controlcraft-actuators.md)。

## radaraddon 的实施边界

以下是建议契约，不是声称已经实现：

1. 战术层输出 `Intent(shipId, generation, targetTrackId, desiredPath, speedLimit, attitudeLimit, expiresAt)`；不直接写 CC 字段。由既有感知/敌我/作战脑决定目标，CC 只执行合法命令。
2. 为每船登记唯一 `ControlOwner`。人控、AI、Cimulink 用户脚本、TAOV 原飞控互斥；切换时撤销旧代次、清积分、停火、清旧执行器输出。每个执行器只允许一个授权写入源，不能依赖“最后一次 setter 恰好获胜”。
3. 先通过 `Plants.list/find` 或 Java 发现 API 建立能力清单：类型、唯一名称、所属 shipId、船坞位置、输入/输出端口、元数据；同名会广播，禁止把重复名字当唯一 ID。约束簇可包含多个子船，先核清归属再派发。
4. 保留两种明确模式：实体执行器模式从 CC/本模组执行器出力；简化动力模式经本项目 `VsPhysics` 单独出力。不可同拍两套同时驱动船体。radaraddon 新业务仍遵守 `VsPhysics` 唯一物理入口，不能照搬第三方裸 VS 调用。
5. 反馈记录目标与实际轨迹误差、转弯率、速度、执行器饱和、健康/弹药、命令代次和失效原因；训练只优化合法能力边界内的策略。脚本能计算新输出不等于完成学习、跨局持久化或胜负归因。

## 验收门槛

必须逐级记录证据，任一缺失写 NOT_RUN：输入→正确 BE →正确船/代次→实际物理输出→实际运动→撤销归零。测试覆盖游戏/物理 tick 两种 Cimulink 模式、单人与专服、同名设备和多子船、90°旋转/大船坞坐标、NaN/无限值、无发动机/低速/舵面损坏、卸载重载、物理暂停后恢复、人控接管、两套飞控竞争。

尤其要测：停止 AI 后残余推力的持续时间、真实物理步长与硬编码 `0.01667` 的偏差、信号重复时是否重复开火、成功生成弹体后才统计发射。所有性能结论必须带船数/执行器数、tick 时间和饱和比例；本轮未做游戏性能或飞行实测。
