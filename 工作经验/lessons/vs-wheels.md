# VS 车轮：别的模组为什么弹跳/穿地/起飞，我们的悬挂怎么做

- 状态：离线仿真已过；VW-1 改 Create 驱动 + 红石（[起落架](landing-gear.md)）；CT-1 汽车轮胎；游戏待验
- 适用范围：`vehicle/wheel/`、`vs2/VsWheelInducer`、`VsPhysics.wheelController`；VS 2.3.0-beta.10（core 1.1.0+cf6990a85d）；2026-10-26
- 检索词：车轮 轮胎 传动杆 悬挂 弹跳 穿地 Trackwork `PoseVel` `setAttachment` 地形条带 台阶辅助
- 来源：[VW-0](../../docs/ai/tasks/2026-10-26-vs-wheels-plan.md)、[CT-1](../../docs/ai/tasks/2026-10-28-car-tires.md)；`test_vs_wheel_sim.py`、`test_car_tire_sim.py`

## 事实与根因
- 固定刚度不看车重：对照组 60 t 穿地 1.18 m 后弹出 26 m/s、551 g；2 t 落地 5.7 g。Trackwork 1.2.3 刚度/阻尼为全局字段，`MAXIMUM_G=490.5`（50 g）几乎不封顶（javap）。
- 主线程 20 Hz 单点接地喂 60 Hz 物理：台阶处支撑一帧跳变 → 弹跳/擦底。VS 2.3 **没有**物理线程射线 API（`PhysLevel` 是 2.4），新版 Trackwork 因此不兼容我们的整合包。
- VS 2.3 static 船上的力在 `PhysShipImpl.apply*` 入口直接丢弃；`setAttachment` 不进存档但会加入 forceInducers；`PoseVel.getVel/getOmega` 需反射（`PhysShipImpl.getPoseVel`）。
- CT-1：Create 0.5.1 画面绕转轴正向右手转 → 正转速时轮子滚向 (轴正向 × 上)；直驱 2πr/60 时画面轮速 = 轴速。轮心在传动杆高度 → 车身离地 r − 0.5（小胎 0.2 m，半砖坎、1 m 跌落必擦底）。模型"不像 MC"指细节太多、不是多边形：8 / 16 边形 + 侧面圆图（同起落架机轮）才对，像素圆反被否。

## 修复与无效尝试
- 有效：按每轮静载自动标定 k/c；回弹 1.5 倍静载封顶、全车 10 g；摩擦一子步不越零（含重力）+ 驻车锚点；主线程采"地形条带"（前瞻 0.15 s），物理线程用圆轮包络逐子步求接地；≤1 格台阶铺 31° 虚拟坡。
- 无效/放弃：行程 0.6（车底离地 0.39 m，4 m 轴距过 26.6° 坡顶托底）→ 0.8；全车 5 g 封顶（3 m 跌落必然顶到车底）→ 10 g；键盘满舵瞬时转向（转入侧向尖峰）→ 方向盘 0.4 s 打满。
- GT-1 R4（所有车轮）：条带头尾一段没地面（陡坎外）时 `heightAt` 原按最近有地面的点延伸 → 判"埋进地"、接地点留在世界原点、按到原点的力臂出力矩（车被抛飞）
  → 只在条带外延伸 + 接地处没算出就当没接地（巨型履带另封硬接触推出 1 m/s）。见[巨型履带](track-giant.md)。
- CT-1：主销在轮心，满舵胎侧内扫到 x_c − (w/2)/cosθ − |z|tanθ；手算漏符号，animcheck 扫出扫进机壳 2–3.5 px → 加内隙 + 机壳前后两角开轮拱缺口。GeckoLib 4.7 `render` 形参是 BlockEntity（不能按泛型覆盖），Create 半截轴画在 `renderFinal`。

## 下次如何验证
`python tools/ai/test_vs_wheel_sim.py --verbose`、`test_car_tire_sim.py`、`test_car_tire_assets.py`；游戏内按方案卡附录 G / CT-1 第 6 段（双端同 jar），日志搜 `[RadarWheel]`。

## 定位入口
`WheelVehicleSolver.step`、`WheelGround.contact/assisted`（斜坡锯齿见[肘](track-bogie.md)）、`WheelTuning`、`VsWheelInducer.applyForces`、`WheelBlockEntityBase.serverWheelTick`、`CarTireMount`、`CarTirePose`、`CarTireRenderer`。
性能：[WP-1](wheel-perf.md)。
