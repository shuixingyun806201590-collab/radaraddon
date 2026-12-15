# F15 控制学实飞校准

适用：F15C AC0 原脚本与ControlCraft 2.25.6。证据：[任务卡](../../docs/ai/tasks/2026-12-06-f15-control-input.md)。

1. 脚本身份使用原NBT字符串，归一化CRLF后计算；Windows文本副本hash不同曾误拒绝合法飞机。
2. Lua输出对照不能证明实体舵面方向。原up输入实机压头，负pitch才抬头；第三四轮短脉冲证实forward.y增加。只修适配按键，原蓝图不改。
3. 积分油门让100目标冲到约180；误差比例需求和较快收油后实飞稳定99.1–99.2。不要用直接施力或冻结伪装真实发动机控制。
4. 切模式保留油门，结束先中和拥有端口再交还原控制器。当前仅单人短程通过，专服和长期待验。

源码入口：testflight/craft/CraftController、CraftSessions、CraftMix。

## 鼠标教官与第三人称（12-07）
- 座椅乘员yaw/pitch不能当独立世界目标累加。用既有鼠标捕获入口维护世界目标，协议直接发同一目标；飞机转动不得改写它。
- 只改ViewportEvent角度不够：VS mounted-camera后续会覆盖；需CameraOwnership独立相机入口、世界位置和Camera.setRotation一起同步，否则武器/HUD的look/up仍旧。47.3.32的AFTER_LEVEL传入投影构造栈，HUD世界投影要取AFTER_PARTICLES真实model-view，排除光影shadow pass。
- 原Lua符号/数学边界通过不等于稳定。实际F15在过强角速P下反复满舵；降低内环后，再按记录调整外环接近目标速度。姿态→角速→真实舵面，速度调度且手动半力度保持；不写船速度和姿态。
- 旧积分会在换目标后抵消新指令，表现为差几度停住。大幅目标改变重置，静止且旧积分反向抵消新需求时清除；持续慢积分补偿偏置。“只允许近目标积分”在弱舵效回归中反而卡在门槛外，已拒绝。
- R5原机110秒实飞+截图、失败轮次与未验范围见任务卡。普通70°保持末误差0.557°；更大复合转向20秒仍3.946°，不能写成所有目标立即贴合或战雷完整教官复刻。

- 弃机核对 [CrashRide]。首刻镜头无法证明删机，须核对 VS 全船表缺席。原版地形暂缺会中断旧追踪，现命中弃机单独持久化。

## 飞行员在第三人称漂离座椅（12-15，实机待验）
- 高速弹射首帧要核对换座与追踪。Forge 1.20.1 的 startRiding 在已有载具时调用 stopRiding，LivingEntity 服务端会计算下车位置。改为先 removeVehicle 并检查取消。实体跨未就绪区块时，isAlwaysTicking 与服务端更新范围是两个判断。仅验位移曲线无法验证首帧，按 [EscapeRide] 同 id 复核，详见[第三版任务卡](../../docs/ai/tasks/2026-12-15-ejection.md)。
- 旧弹射广播先按 480 格过滤，之后仍走 sendParticles。第二版改走 craft_input 6 独立事件与面包图集绘制。排查远距效果时分别核对事件半径、相机远平面、实体追踪与地形遮挡。
- 海猴 VS 2.3.0-beta.10 中，javap 核对 MixinGameRenderer.preRender、setupCameraWithMountedShip 和 MixinEntityRenderDispatcher.render 均使用 VSGameUtilsKt.getShipMountedToData。旧版独立镜头期间把本地玩家所有这类查询置空，连带移除了人物的插值和滚转姿态。
- 固定翼 Seat2Entity 仅让相机包装方法跳过挂载。保留实体渲染与插值查询，不给玩家叠加第二次船体变换。VS 升级或包装方法改名后先复核调用栈，模拟调用不能代替真实渲染验证。见[弹射任务](../../docs/ai/tasks/2026-12-15-ejection.md)。

## 通用固定翼适配（12-15，离线验证）
- 控制学 2.25.6 的 CompactFlap.getRotateAxis 使用 frontLocal，Jet 的角度字段为弧度，PropellerController 的转速字段为 Double。用 javap 核对字段读路径和实际类型，不能把螺旋桨本体当作控制器。已知 F15 继续走原 Lua 适配，未知脚本的接管与回交待实飞。
- 同 tick 驾驶员换座必须先释放旧控制，再发布新租约，避免旧控制释放时清空新输出。离线证据与待验列表见[固定翼接管](../../docs/ai/tasks/2026-12-15-flight.md)。

## 高速物理步过度纠正（12-07）
- 零舵面仍翻摆时，先记录实际物理回调的角速、合力矩和惯量。CC2.25.6原F15在约335m/s时每16.7ms阻尼过度纠正，力矩/惯量能解释下一步角速翻转；不是继续调鼠标增益能修好。
- 对受控原机舵面做六自由度耦合隐式阻尼。逐舵面独立限幅不足以保证多翼面总阻尼稳定。VS异步60Hz时改physicsTicksPerGameTick无效。
- 稳定积分改变舵效，需校准控制反馈；有效力臂前馈使转向不依赖积分堆积，再限制机动时配平学习。该组合原机已验，不能只移植积分门槛。
- R7/R8/R9的原机数据、失败设置轮和限制见[物理根因及实飞](../../docs/ai/evidence/f15-highspeed-20261207/aero-fix.md)。不以高空飞控通过代替低空帧时优化结论。
