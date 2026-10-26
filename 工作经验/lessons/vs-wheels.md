# VS 车轮：别的模组为什么弹跳/穿地/起飞，我们的悬挂怎么做

- 状态：原型 + 离线仿真已过；VW-1 删掉座椅驾驶、改 Create 驱动 + 红石刹车/转向（[起落架](landing-gear.md)）；游戏待验
- 适用范围：`vehicle/wheel/`、`vs2/VsWheelInducer`、`VsPhysics.wheelController`；VS 2.3.0-beta.10（core 1.1.0+cf6990a85d）；2026-10-26
- 检索词：车轮 履带 起落架 悬挂 弹跳 穿地 起飞 Trackwork `ShipForcesInducer` `PoseVel` `setAttachment` 地形条带 台阶辅助
- 来源：[VW-0 方案卡](../../docs/ai/tasks/2026-10-26-vs-wheels-plan.md)；`tools/ai/test_vs_wheel_sim.py`

## 事实与根因
- 固定刚度不看车重：对照组 60 t 穿地 1.18 m 后弹出 26 m/s、551 g；2 t 落地 5.7 g。Trackwork 1.2.3 刚度/阻尼为全局字段，`MAXIMUM_G=490.5`（50 g）几乎不封顶（javap）。
- 主线程 20 Hz 单点接地喂 60 Hz 物理：台阶处支撑一帧跳变 → 弹跳/擦底。VS 2.3 **没有**物理线程射线 API（`PhysLevel` 是 2.4），新版 Trackwork 因此不兼容我们的整合包。
- VS 2.3 static 船上的力在 `PhysShipImpl.apply*` 入口直接丢弃；`setAttachment` 不进存档但会加入 forceInducers；`PoseVel.getVel/getOmega` 需反射（`PhysShipImpl.getPoseVel`）。

## 修复与无效尝试
- 有效：按每轮静载自动标定 k/c；回弹 1.5 倍静载封顶、全车 10 g；摩擦一子步不越零（含重力）+ 驻车锚点；主线程采"地形条带"（前瞻 0.15 s），物理线程用圆轮包络逐子步求接地；≤1 格台阶铺 31° 虚拟坡。
- 无效/放弃：行程 0.6（车底离地 0.39 m，4 m 轴距过 26.6° 坡顶托底）→ 0.8；全车 5 g 封顶（3 m 跌落必然顶到车底）→ 10 g；键盘满舵瞬时转向（转入侧向尖峰）→ 方向盘 0.4 s 打满。

## 下次如何验证
`python tools/ai/test_vs_wheel_sim.py --verbose`；游戏内按方案卡附录 G 七步（双端同 jar、专用服），日志搜 `[RadarWheel]`。

## 定位入口
`WheelVehicleSolver.step`、`WheelGround.contact/stepAssist`、`WheelTuning`、`VsWheelInducer.applyForces`、`StandardWheelBlockEntity.serverTick`。
