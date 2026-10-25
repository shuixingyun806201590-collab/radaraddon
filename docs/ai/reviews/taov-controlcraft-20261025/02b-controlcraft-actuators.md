# Control Craft：执行器、控制数学与单位

回到 [控制链](02-controlcraft-control-chain.md)。`P/` = `docs/ai/reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/`。公式来自该版本。距离按格，VS 线速度按格/秒、角速度按 rad/s；不是 Entity 的格/tick。物理步长待实测。

## 喷气推进器

入口：`P/content/blocks/jet/JetBlockEntity.java:115–158`；实际作用：`P/content/valkyrienskies/controls/InducerControls.java:139–151`。

局部基底由方块朝向产生；有相邻 `JetRudderBlockEntity` 才启用向量 h/v，无舵机时强制 h=v=0。`dir = normalize(sin(h)*H + sin(v)*cos(h)*V + cos(v)*cos(h)*T)`，h/v 直接进入 sin/cos，**单位弧度**。推力 `clamp(thrust, ±JET_MAX)`，不允许倒推配置下再取非负。默认上限 300000，默认允许倒推（`BlockPropertyConfig:66–73`，非用户实时配置）。

`Fship = dir*T`；`Fworld = shipToWorld.transformDirection(Fship)`；作用点为 `blockCenterShip−COMShip`，调用 `applyInvariantForceToPos(Fworld,rShip)`。这同时产生平移和偏心力矩，并非自动把飞机指向目标。[完整公式](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/controls/InducerControls.java#L139)

transformDirection 含缩放且未重新归一化；缩放船体的世界力与请求 thrust 不等，待测。上层须拒绝非有限 h/v/T；`MathUtils.clamp` 的 min/max 不拒绝 NaN。

## 螺旋桨、旋翼基础能力

`PropellerControllerBlockEntity:110–126` 检查前方已存在 BE 是否为 Propeller，读取推力/反扭矩系数；无桨 `canDrive=false`。`LogicalPropeller: speed,THRUST_RATIO,TORQUE_RATIO` 进入 `InducerControls:154–166`：

- `Tabs=clamp(speed*THRUST_RATIO, ±PROPELLER_MAX_THRUST)`；沿局部前向作用于偏心点。
- `Qabs=clamp(speed*TORQUE_RATIO, ±PROPELLER_MAX_TORQUE)`；沿同轴施加世界力矩。
- 默认系数各 1000；默认最大推力 300000、最大扭矩 3000000。速度是该控制器的原始目标量；物理公式未做 RPM→rad/s 换算。不要擅自标成 SI 转速。

公式线性随输入，无盘面流量、空速、密度、桨距曲线。多旋翼混控、饱和处理、发动机损坏重分配由上层实现。[实物确认](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/blocks/propeller/PropellerControllerBlockEntity.java#L110)

## CompactFlap 气动舵面

`CompactFlapBlockEntity:272–282` 将 `angle+offset` 与 tilt **从度转弧度**，旋转法线，生成 LogicalFlap；`:345–373` 刷新 FlapForceInducer。与 Jet 的弧度接口不同。

物理公式在 `InducerControls:223–253`：

1. 计算世界力臂 `rW`、世界法线 `nW`；局部点气流 `u=vCOM + omegaW×rW`。
2. 平面投影 `p=u−nW(nW·u)`；若 `|p|²` 或 `|u|²<1e-12`，返回 null，不出升阻力。
3. 攻角 `alpha=angle(normalize(p),u)*−sign(nW·u)`。
4. `L=clamp(lift*sin(2*alpha)*|p|²,±1e12)`；`D=clamp(drag*(1−cos(2*alpha))*|u|²,±1e12)`。
5. 阻力方向 `−normalize(u)`；legacy=true 时升力方向为 nW，否则为与 u 正交的法线分量。合力 F；力矩 `rW×F`；分别调 invariant force/torque。

零速舵面无力；公式未见空气密度高度曲线或完整失速状态机。正对气流时投影趋零也直接无力，这只是数学阈值。[气动实现](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/controls/InducerControls.java#L223)

`FlapBearingBlockEntity:93–119,167–191` 是另一条链：组装 `WingContraption` 成 Create `ControlledContraptionEntity` 并设置角度。该类没有调用上述 LogicalFlap，`WingContraption.containOnlyWings:19–20` 直接 true。实际翼块产生多少气动力还依赖外部翼块/VS 兼容层，不能与 CompactFlap 的公式混记为已闭环。[旧翼轴承](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/blocks/flap/FlapBearingBlockEntity.java#L93)

## 动态电机、滑轨

`AbstractDynamicMotor.getLogicalMotor:253–270` 保存子船 ID、两个关节轴、模式、反作用/消重力标记、额外力矩和 DynamicController；`:274–288` 游戏 tick 刷新附件。`DynamicMotorForceInducer.consume:22–30` lookup 子船后调用 `InducerControls.dynamicMotorTickControls:61–83`。

`DynamicController.overrideError:19–23`：e=target−measurement，积分 `I=clamp(I+e*0.01667,±100)`。线性输出 `P*e+D*(e−prev)/0.01667+Ki*I`；角度版用 `radErrFix` 包角。位置模式速度超限且距目标≥0.2rad时禁比例项，离散差值远超测得角速度时禁导数项（`:52–58`）。角度单位 rad，速度模式 rad/s。[PID](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/data/control/DynamicController.java#L19)

控制端将加速度比例限于 ±1000，再乘子船惯量 `Ixx=m00()`，叠加额外力矩、转世界轴施给子船；选配对母船反向力矩和 +mass*10 向上力。代码先 calculate，再 overrideError(metric)，因此新测量到控制至少存在这个离散采样次序；不是无时滞理想 PID。

滑轨 `InducerControls:87–125` 将双方接点变世界，再投影回母船滑轨轴，得到位置或相对速度；线性 PID 比例限 ±1000，叠加重力轴投影补偿、质量和额外 force，作用到接点；可对母船反作用。位置单位格、线速度单位格/秒。不得在不看模式时将一个通用 `target` 直接解释为角度。

## 运动学关节与空间锚不是正常推进力

`InducerControls.kinematicMotorTickControls:196–220` 依据母船姿态、双方关节坐标与 target 算出子船目标姿态和位置。速度模式 `target+=controlTarget/60`，位置模式直接取目标。然后对子船 `setEnableKinematicVelocity(true)→setStatic(true)→setPoseVel(targetPose,zero,zero)`。这是约束式运动学控制，不能当作有限力矩电机或可失速飞控。[运动学端](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/controls/InducerControls.java#L196)

`SpatialAnchorBlockEntity:181–269` 每游戏拍激活、找近邻、检查同维度异船距离，按照连接端面算整船目标位姿。`InducerControls:129–135` 直接施空间 schedule 的合力/力矩：

- 位置：`F=mass*[Pp*ep + Dp*Δep/dt + Ip*(0,Iy,0) + (0,10,0)]`。
- 姿态：`qe=qt*conjugate(qc)`，按 w 符号取短弧，`T=Ixx*[Pq*sign(w)*vec(qe) − 2*Dq*vec(conjugate(qe)*qePrev)/dt]`。
- `SpatialSchedule:31–63` 的 dt=0.01667，积分仅 y 入力；虽然暴露 Iq/MAX_INTEGRAL_Q，calcControlTorque 没有姿态积分项；scale 直接置 1。不能把配置标题“QPID”写成完整三轴 PID 实现。[Schedule](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/data/control/SpatialSchedule.java#L35)

`ShipQPNavigationSchedule` 是游戏拍 0.05s 的临时位姿控制，实际消费者 `FaceAlignmentSchedule` 由 `ServerGenericPacketHandler:96` 的连接工具调用。它帮助对齐连接，不是巡逻/追击/避障系统。它用 QueueForceInducer，和每物理拍持续 Supplier 施力语义不同。

## 接入局限

1. `PhysShipWrapper:24–25` 只支持 `PhysShipImpl`，其他实现回落 null；施力函数 null 时无效果。成功调用 setter 不能证明真实施力。
2. 多处惯量仅取 `m00()`，不等于完整张量；长机身/不对称船体稳定性须测。
3. PID 采用固定 dt，无全局 NaN/无限值拒绝，没有基于执行器饱和的回算抗积分饱和；原生 Jet/Flap/Propeller setter 无控制权租约。
4. `anchorTickControls:33–44` 计算点阻力速度时把世界 omega 与船系 r 叉乘，未像 Flap 那样先把 r 转世界。仅 `airResistAtPos=true` 且旋转/偏心时该坐标混用才显著，应列复现卡；本轮没有修改或宣称游戏已复现。
5. 飞控按路径→有限姿态/角速率→舵角/推力分配执行。损坏、静止、质量变化、失速及低空保护须返回拒绝/降级原因，不能另加无限力矩掩盖能力不足。
