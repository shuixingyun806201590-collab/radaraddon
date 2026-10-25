# TAOV：从航行命令到 VS 的力与力矩

范围：TAOV 0.7.21 / ControlCraft 2.25.6；哈希见[主卡](../../tasks/2026-10-25-taov-controlcraft-ai-study.md)。依赖执行链会被 radaraddon 的 Mixin/桥接改变，须同时读[接入分析](03-radaraddon-integration.md)。本轮未启动游戏。

## 1. 水面舰船：决策块和舵机块分工

```mermaid
flowchart LR
  A[AINaval 行为树/黑板] --> B[currentThrust / currentRudder]
  B --> C[tickHelm 遍历本船 AIHelm]
  C --> D[LogicalHelm + HelmControlContext]
  D --> E[ExpirableForceInducer]
  E --> F[AIHelmForceInducer]
  F --> G[VS 世界力/力矩]
```

- [AINavalBlockEntity:87–109][naval] 在 `tickAI` 中先运行行为树，再 `tickHelm`，最后更新 awareness。舵机接收 `setThrust(currentThrust)`、`setPivot(currentRudder)`；决策块再读取舵机的实际输出、朝向和加速参数。不是把导航点直接传给 VS，也不是由 ControlCraft 的通用 PID 自己选择敌人。
- [AIHelmBlockEntity:45,56–75][helm] 设置 `lazyTickRate=6`，在 `lazyTickServer` 刷新物理上下文及 AI 网络成员；`getLogical` 保留船体局部前向、命令、平滑状态和属性。`setThrust/setPivot` 没有统一 `[-1,1]` 限幅，不是油门百分比。
- [TaovBlockEntityBase:162–164][base] 查到已加载 ServerShip 后，以 WorldBlockPos 为键调用 `inducer.replace(pos, supplier)`。这里提交的是供给器，而非保证不可变的物理快照。

## 2. 舵机实际方程与坐标

[AIHelmForceInducer:29–72][helm-force] 在 VS 回调里关闭这条船的 fluid drag，再计算：

- `vel_fwd = worldToShip(v_world) · front_ship`；前向驱动力是 `front_ship × fwdThrustDrive × (平滑目标速度 − vel_fwd) × mass`。
- 转向目标先经 `computeCoupled(vel_fwd, pivot, fwdCoupleRatio)` 与航速耦合；偏航力矩为 `rotPivotDrive × (耦合目标 − omega_ship.y) × I00`。
- 横向/非前向速度阻尼、全轴角阻尼及扶正力矩分别计算，再转换到世界坐标相加。
- 最终只调用 `applyInvariantForce` / `applyInvariantTorque`，没有在此设置船体位置、四元数或瞬移。

[HelmControlContext:10–14][helm-context] 用 `state += clamp(rate × (target−state), maxAcceleration) × 0.01667` 平滑速度和转向。施力使用更新前的平滑值，随后更新上下文，存在一物理回调的状态延续。固定 `0.01667` 是实现中的积分步长，不能把服务器 20 tick/s 与物理回调频率混为一谈。

[HelmControlProperty][helm-props] 默认前向增益 40、角阻尼 −10、扶正增益 150、前向阻尼 −6、速度平滑率 0.22、最大前向加速度 12、转向平滑率 5、最大角加速度 2.8；NBT/面板可以改值。这些是该实现的控制参数，不是推荐给所有船型的通用最优值。

浮力不是舵机上述前向驱动提供的。[FloaterAttachment:69–81][float] 由浮子计数改变时更新 VS 的 buoyant factor。规划船型时要分别校准质量、浮力、稳定性和航行控制，不要靠提高速度增益掩盖下沉问题。

## 3. 飞机：方向/速度命令，经姿态控制转换成物理力

旧 `blocks/ai_air/AIAirBlockEntity` 与新 `experimental_ai/AiAirBlockEntity` 最终都可通过 AIBlockNetwork 驱动 `AIFlightBlockEntity`。新路径的规划与避障见[下一篇](04a-air-navigation.md)。

[AIFlightBlockEntity:34–92,139–198][flight] 保存 AirController、坠毁状态与参数，lazy tick 注册 AIAirForceInducer。`setSpeed(s)` 只做 `min(idealSpeed,s)`；`idealSpeed` 初始 0，需要蓝图/配置赋值，负数和非有限输入不能指望这个 setter 全部拒绝。`setManual(true)` 是角速度手动控制，不是让飞机脱离物理系统。

[AirController:96–118][controller]：

1. 自动模式把世界目标方向正规化，再用实际船体旋转的共轭转到机体系。
2. 偏航输出依赖局部 x，俯仰依赖局部 −y；滚转在机翼回平和向转弯方向倾斜之间按夹角混合。
3. manual 模式跳过自动方向计算，采用已写入的 roll/yaw/pitch 角速度。内部向量顺序是 **RYP**，后面映射到物理角速度轴 **(pitch,yaw,roll)**，不可按字段顺序照搬 XYZ。

[AIAirForceInducer:59–99][air-force] 使用本机 **+Z** 为前向：

- `driveZ = clamp(targetSpeed−v_ship.z, maxDeltaVelocity) × mass × gainVelocity`。
- 另加转弯诱导减速、机身横向速度阻尼、`omega_ship × velocity_ship` 转弯项（z 分量清零）与随前向速度比例变化的抗重力项。
- 目标角速度经姿态旋转到世界，力矩为 `(omega_target_world−omega_world) × 30 × I00`。
- 世界总力/质量或力矩/I00 大于 1000 时，记录警告且本次不施加这组力；这不是常规的 G 限制器。

这是带辅助力的受控飞行近似，并非完整气动模型。换武器、增重或改变机体轴向后须重新校准。

## 4. “更灵活”应改哪里

[AIAirForceInducer:118–123,162–181][air-force] 的可达角速度随前向航速变化：低于 `0.75 × idealSpeed` 时按速度比例平方衰减，上限基于 `hypot(maxPitchOmega,maxYawOmega)`；转弯还会影响减速。单独加大行为树转弯请求，不保证机体真能跟上。默认 maxPitch=1.2、maxYaw=1、maxTwist=8 在后续比例换算后也并非三个完全独立的硬上限。

可复用做法：上层提交“想去哪里/想对准哪里”，中层计算受机体能力限制的方向和速度，下层维持稳定。增强机动先测航速—转弯率—掉速曲线，再开放战术参数；不要把提高增益直接等同 AI 变聪明。

## 5. 生命周期、线程与待测边界

- [ExpirableForceInducer:25–69][expiry] 用 ConcurrentHashMap 管理每个方块的供给器；每 30 次 `applyForces` 老化一次，`applyForcesAndLookupPhysShips` 遍历所有有效 context。多块 AIFlight/AIHelm 可能重复施力，容器线程安全不代表内部 AirController/BE 参数就是不可变线程安全数据。
- 普通方向、manual 和速度留存在控制器中，缺一拍命令不是自动刹车；更不能把停止上层决策误当已经释放旧控制权。退出、卸载、角色切换必须同时定义末端状态。
- `MathUtils.nonNan(Vector3dc)` 只判 NaN，不拒绝 Infinity；这是输入契约需要加有限值校验的理由，不能写成已有完整防护。
- 坠毁走 [AIAirForceInducer:42–56][air-force] 的另一组拖曳/角运动；与正常自动控制有明确分支。

后续验收至少覆盖：不同质量/前向轴、低速启动、垂直爬升、急转掉速、正负/非有限命令、单船双控制器、卸载/重载、专服与单机、物理频率变化。对本项目新增施力仍须遵守 `VsPhysics` 统一入口；这篇分析依赖内部实现，不是建议业务层绕过封装。

[naval]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_naval/AINavalBlockEntity.java#L87
[helm]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_helm/AIHelmBlockEntity.java#L45
[base]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/TaovBlockEntityBase.java#L162
[helm-force]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/vs/attachments/AIHelmForceInducer.java#L29
[helm-context]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_helm/HelmControlContext.java#L10
[helm-props]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_helm/HelmControlProperty.java#L3
[float]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/vs/attachments/FloaterAttachment.java#L69
[flight]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_flight/AIFlightBlockEntity.java#L34
[controller]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/ai/context/air/AirController.java#L96
[air-force]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/vs/attachments/AIAirForceInducer.java#L59
[expiry]: ../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/attachments/ExpirableForceInducer.java#L25
