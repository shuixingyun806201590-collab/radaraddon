# 红外挂架捕获后，离架首次扫描没有跟踪

关键词：固定玩家 VS、CAPT 后打不中、发射后 MEMORY、无引擎热、初始旧船位、AamOrient 方向反号。适用：12 月 9 日机载红外挂架 13/16 与 `IR_FOX2`。源码基线 `b95fe83`，离线行为已复现，真实整合包命中待验。[任务和原始发射摘录](../../docs/ai/tasks/2026-12-09-vs-target-reacquisition.md)。

## 确认的两处断层

挂架曾单独放宽到 45°、1200 米、0.10 门限，并给已分类为空中飞机的 VS 机体基础热。弹上仍切回旧 AAM 的 12°、0.37 门限，且基础热条件是 `spec == AIRCRAFT_RACK`。没有登记引擎热的静止玩家飞机，挂架可捕获，发射后第一次扫描却不能得到 TRACK。首次就 MEMORY 时尚无 trackPoint，不能据此推定有目标转向。

初始在飞指向还曾读取普通 VsShipCache 的旧船位，挂架与热场却已经采用当前刻 IrSceneShips。高速目标会离开旧光轴附近的跟踪门。检查同一次交接各阶段的时间基准，不能只验证挂架显示 CAPT。

## 修复与不变量

机载纯红外弹采用与挂架兼容的 AIRCRAFT_FLIGHT 规格，用显式 aircraftHullHeat 属性保留机体基础热；trackScaled 等复制操作必须保留该属性。初始 VS 船位复用当刻已加载场景。舰载、单兵、双模保留原规格。提示船号只决定初始指向，实际 TRACK 仍须来自热源观测；超距、未加载、遮挡、落地和本机附属结构不能凭 cue 绕过。

不要把冻结状态当成免命中原因。现有红外体素 sweep 和船壳近炸没有排除静止或玩家目标。本舰保护继续由 fuzeTargetOk 生效。不要用扩大引信、关保护或强制命中代替交接修复。

## 诊断与反例

AbstractArrow 和普通 Entity 的 yaw/pitch 反解符号不同。旧 AamOrient 用普通实体公式读箭弹，产生负点积，但实际速度和导引轴正确。仅修日志反解，不由这一行推断飞反。

排错阶段的逐发日志区分观测、fuze_trigger 和 end；引信请求不等于爆炸已执行，terminalStarted 也不等于目标已受损。用户反馈改善后已移除这轮临时逐发/朝向探针，历史日志仅作历史证据；正常导引、引信与永久毁伤结果保留。

## 复验

- [真实交接回放](../../tools/ai/test_ir_flight_handoff.py)：基线 664/799，修复 799/799。静止 VS 的 24 组全部由首帧无 TRACK 改为 TRACK 并进入 steer；还有高速旧位、丢失/恢复与不同弹种对照。
- [静止 VS 引信](../../tools/ai/test_ir_static_vs_fuze.py)：8/8，真实引信/船壳方法加 Minecraft/VS 边界替身，覆盖高速跨越、近炸、两次采样间掠过、本舰及未加载反例。
- [发射姿态检查](../../tools/ai/aam_orientation/run.py)：保留实际方向写入的回归，临时方向日志已移除。

生产入口：guidance/ir/IrSeekerSpec、IrSceneScan、IrSeekerFlight；airborne/PendingPgBind；bread/procedures/RackVsLaunch。用户旧日志没有最后一发的热场状态，不将上述复现问题直接写成该次现场失效的唯一原因。


## 非采样 tick 的世界瞄点

用户补充“朝目标飞但擦过或绕圈”后，确认 TRACK 曾把旧相对方向与距离加到弹体新位置上，使固定目标点随弹体移动。每次实际 TRACK 单独保存世界 samplePoint，之后只按目标速度外推；它不替代非诱饵 MEMORY 的 trackPoint。旧/部分/非有限 NBT 必须真实重扫后再指导，不能补造坐标。

[末段回归](../../tools/ai/test_ir_terminal_observation.py)为 744/744，隔离旧实现 715/744。非采样目标点误差 9.56–33 米降为 0。但 12 组真实 legacy 积分闭环中，旧新版都从目标点 0.21 米内经过，未复现绕圈；只能确认坐标错误已消除，不能声称现场唯一根因或命中率提升。managed 刚体积分和 VS 实际碰撞/伤害仍待实机。

## 太阳竞争的阶段边界

用户要求挂架不锁太阳，在飞目标与太阳重合几秒才可能诱偏。发射前 step 排除SUN搜索、质心与信号；在飞 stepFlight 传真实gameTime，只对同一非诱饵主目标、有效热观测、两条LOS夹角≤2度连续60tick开放太阳竞争。分离/换目标/失测/断采样重计时，不能按调用次数或大dt补足3秒。正常热焰弹规则保留。

太阳资格与最后采样时间独立存取；成功诱偏后仍需持续太阳观测。旧NBT的无资格太阳锁及失效太阳瞄点/记忆/引信缓存必须清掉，普通目标MEMORY保持。在非采样tick转向之前也检查资格时效。见当前[任务收尾记录](../../docs/ai/tasks/2026-12-09-vs-target-reacquisition.md)及 test_ir_sun_gate.py、test_ir_sun_flight.py。
