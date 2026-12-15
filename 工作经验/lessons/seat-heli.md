# 直升机转桨和超载提示

2026-12-15，玩家 seatblock 飞控，be2516fdb。[任务卡](../../docs/ai/tasks/2026-12-15-seat-heli.md)。数值测试通过，原机实飞待验。

## 转桨与推力
旧版尾桨只读自身 Create 轴，dd2911fac 曾用主桨联动。现版 HeliRotorBlockEntity 在座椅接管时按内置驱动转动，零应力；无轴离座且无指令时停转。若 HUD 转速正常而叶片静止，核对 RotorSpinSync 与客户端角度积分。AI 视觉转速不能重复施力。

## 质量与诊断
VsPhysics.mass 对缺少 getMass 的接口可能返回 100000 kg，旧 HUD 会用占位质量计算黄线。VsRotorInducer 施力时用惯性质量。RotorRig.weigh 优先读取最近的同机物理采样，回退 VsPhysics.inertiaMassOrNaN，未知不报超载。完好主桨总升力仍不足起飞才报超载，仅受损导致的不足单独提示，尾桨不计入。满总距下降本身不能证明超载。

## 复测
1. 无轴入座核对主尾转速与零总距，离座核对控制交还。
2. 跨过主桨升力边界后加桨，观察机重、可托举及报警同步更新。
3. 单独损伤主桨，检查损伤提示与超载提示。RotorLawCheck 验证数值，不代替渲染与 VS 实飞。

## 鼠标视角随按键转动
65ec3f5b0095。CraftClient 原先把 WSQE 写入共享的 aim，updateView 跟着变化。只发送鼠标世界方向和按键位，由 RotorSteering 更新机身姿态目标。RotorSteeringCheck 覆盖两轴干预、跨 ±180° 回归、手动和悬停。实机需分别验证第一、第三人称下的机头标与固定中心圈。

## 弹射时 Ticking entity / Connection.channel() is null
ec76287c98c7。海猴 2026-12-16 02:02:30 的 293ms 采样已经在生成崩溃报告。查崩溃栈的首个业务调用 FlightEffect.sendExcept，再对照 All players 与 Player Count。驾驶员已排除，剩余 AiBoundFakePlayer 没有 Netty 通道。Forge 的 isRemotePresent 本身会读 channel().attr，调用前用 CraftNetwork.canReceive 排除模拟玩家、缺失连接和已断开的通道，保留正常本地连接和可选协议检查。逐个跳过，避免中断后面的旁观者。
- 回归运行 `python tools/ai/f15_control/check_flight_audience.py`。实机在有 AI 的单人世界弹射，联机再加旁观者，检查驾驶员没有重复效果、旁观者能看到且正常开伞。
