# Control Craft：输入、线程、反馈和生命周期

回到 [控制链主文](02-controlcraft-control-chain.md)。`P/` = `docs/ai/reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/`；行号对应本次反编译。

## 输入不是自主决策

**红石**：`P/foundation/redstone/DirectReceiver.java:48–60` 按面选槽，`signal/15.0` 转比例，再按 `DirectSlotControl.java:21–24` 做 `min+(max-min)*ratio`，经组内 policy 组合后写 `NumericField`。因此信号 15 并不普遍等于满速：真正物理量由每槽 min/max 与 policy 决定。Jet 的角度和推力默认建议范围甚至共用 0–10000；使用时必须显式设定物理单位和合法范围。[实现](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/redstone/DirectReceiver.java#L48)

**CC:Tweaked 外设**：`P/content/cctweaked/peripheral/JetPeripheral.java:25–37` 提供 `setOutputThrust/setHorizontalTilt/setVerticalTilt`，直写同步字段。外设 type 字符串是 `attacker`，这是旧命名，不能据此认定存在攻击 AI。`DynamicMotorPeripheral` 控目标/模式/力矩，`PropellerControllerPeripheral` 控转速，`CompactFlapPeripheral` 控偏角/倾斜，`SpinalyzerPeripheral` 提供物理状态并可入队直接施力。外设能力 ≠ 内置战术脚本。[Jet 外设](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/cctweaked/peripheral/JetPeripheral.java#L14)

**Cimulink**：`P/foundation/cimulink/game/port/BlockLinkPort.java:177–235` 将 changed output 按端口连接传给下游；组合逻辑继续传播，Temporal 在边沿运行。闭环必须包含时序节点，检测组合环会报告并拆除该端口连接。`Plant.java:31–34` 仅对 changed input 执行 setter，之后采输出；这不是“每拍一定写一次所有执行器”。[传播](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/cimulink/game/port/BlockLinkPort.java#L177)

**Control Craft 自带计算机**：`P/content/links/computer/ComputerBlockEntity.java:166–170` 从服务器 BE tick 调 `ComputerServerEventHandler.onServerTick`，再调 `ComputerServerLua.onServerTick:98–101`。它与 CC:Tweaked 不是同一个解释器入口。`ComputerServerLua:60–70` 安装 `Phys/World/Block/Bus/Plants/Network` 等库；本版本 `onServerTick` 默认预算 10000 指令、10ms、131072 分配字节。单个脚本允许 10ms 不代表几十个 AI 总耗时可接受。[Lua 环境](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/links/computer/ComputerServerLua.java#L33)

**座椅/传感器**：`P/foundation/cimulink/game/peripheral/ControlChairPlant.java:12–30` 输出玩家轴/按钮、视线、occupied。`AllInOneSensor.java:41–62` 输出位置、速度、角速度、四元数，local 模式只旋转速度/角速度，位置仍是世界位置，姿态仍是船到世界旋转。

## 总线发现与寻址

`OnShipBlockEntity.lazyTickServer → tickBus` 将 IPlant 注册到当前船 `CimulinkBus`，包括名字、typeKey、输入/输出和 metadata。自带 Lua `Plants.list/find` 返回约束相连船簇中的设备，字段 `yard/pos` 是 **船坞 BlockPos**，不是世界坐标；`shipId` 被转成 Lua double，若将来超过精确整数范围需另作字符串身份。[发现](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/links/computer/lua/libs/ServerPlantLib.java#L23)

`P/content/links/computer/ComputerBusHandler.java:17–23 → P/utils/ConstraintClusterBusResolver.java:17–67`：

- `Bus.propagate(name,port,value)` 对同约束簇的所有同名设备广播。
- `Bus.retrieve` 从有对应输出的同名设备 `findFirst()`，无设备/无端口返回 0。
- 因而 0 不能表示“已确认速度/弹药为零”；必须先发现/校验存在。同名多设备读取不能作为确定性训练输入。
- 唯一设备名绑定 `(dimension, shipId, yardPos)`，分组名允许广播；船分裂/拆卸后重新发现。

## 两个时钟与三类执行

`P/events/ControlCraftEvents.java:63–78`：游戏 tick START 先推进主执行器、空间连接、区块、外设、Cimulink preMain、主线程 plant 调度器和总线寿命等；END 调 postMain。

`P/mixin/MixinAt.java:13–28` 注入 VS 内部 `At.a(Vector3dc,double)` 的 HEAD/TAIL，分别触发 physics start/end。这是依赖 VS 内部类名/签名的版本耦合，不是通用 Forge tick。physics start 推进物理时钟，锁 CC 委托线程并触发 Cimulink；end 释放 CC 委托线程。

- `BlockLinkPort.RUN_AT_PHYSICS_THREAD=false`：游戏 START 组合传播，END 时序传播。
- `true`：上述游戏传播跳过；物理 HEAD 顺次组合、时序传播。`BlockPropertyConfig.java:42–48` 的默认值是 true，实际存档配置可能覆盖。
- 自带 Lua 计算机仍由游戏 BE tick 调用，不能因为 Cimulink 总线在物理线程就把它描述成每物理拍运行。
- CC:Tweaked 另有 **默认 false、注释明确实验性** 的 `Enable Physics Thread Synced ComputerCraft`。启用后 `MixinCommonHooks:21–36` 取消原游戏 tick 调度，`ComputerCraftDelegation` 另起线程在 VS 物理锁释放后执行。它不是给所有 mod 任意跨线程写世界的许可证。[模式切换](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/cimulink/game/port/BlockLinkPort.java#L322)

`MainThreadPlant.schedule:23–29` 不在主线程则按设备 key 入队；`CannonMountPlant.scheduleTick:51–56` 将 CBC 动作送回主执行器。连接/拆块/生成炮弹等世界变更须遵循此边界。

## 物理态与命令的不同一致性

`Observer.applyForces:34–39` 每物理回调创建 `ShipPhysics`，`ShipPhysics.of:49–67` 拷贝向量、四元数、矩阵，然后以 `SynchronizedField` 交出整条引用。`OnShipBlockEntity.readSelf:171–178` 对非 static loaded ship 优先读 Observer，其他情况回落当前船态。

`SensorBlockEntity.getSensorVelocity:44–54` 算的是传感器点速度 `vCOM + omegaWorld × rWorld`；不是单纯船心速度。位置输出 `:57–60` 用当前船的变换，而速度读 Observer，因此上下游严格时间一致性仍须自己的帧编号/时间戳。`ShipPhysics` 没有采样时间字段。[反馈](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/links/sensor/SensorBlockEntity.java#L40)

Jet 的 h/v/thrust 是三个分别上锁的字段；`getLogicalJet` 在物理线程逐个读它们，不保证同一命令帧原子切换。`LogicalJet` 是临时计算结果，不是发送队列中冻结好的三元组。上层若需要确定性回放，应以不可变命令帧一次发布，含 source/epoch/有效期，再由唯一执行端消费。

## 失活、撤销与停服

`ExpirableForceInducer.java:25–69` 用 ConcurrentHashMap 保存 Supplier。每游戏拍的 replace 刷新生命 10；`applyForces` 每 30 个物理回调才扣 1，扣至 0 移除。停止刷新到失效约为 271–300 个物理回调（相位有关）；若按 60Hz 约 4.5–5 秒，**不是立刻清零，也不是 10 个游戏 tick**。即便对象仍存在，也会继续调用其 Supplier；物理暂停会拖延按回调计数的过期。

`PropellerController.remove:142–145` 显式将目标转速置零；Jet 本类没有同类 remove 覆盖，不能借用螺旋桨的清零保证。`CimulinkBus` 设备寿命另按每 5 游戏拍递减（`CimulinkBus:49–51,125–132,214–219`），两种租期不相同。[生命周期](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/attachments/ExpirableForceInducer.java#L25)

`QueueForceInducer:30–42` 每物理回调全消费队列；入队一次不持续施力。多项会叠加，不能以重复调用替代步长换算。

服务器停止清端口/缓存、座椅 worker/输入、时钟（`ControlCraftEvents:122–129`、`BlockLinkPort:742–745`）。全部线程/附件跨存档清理未实测；须验证停服、换世界、删船、卸载后不再输出。
