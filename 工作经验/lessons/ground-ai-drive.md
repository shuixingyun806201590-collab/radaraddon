# 地面 AI 驾驶：履带求解器的三个坑（差速饱和 / 一丁点刹车 / 调速器）+ 真蓝图下坡漂

- 状态：离线闭环台 + Forge 类路径 javac 已过；游戏待验
- 适用：`ai/ground/GroundDriver`、`vehicle/wheel/GroundDriveOverride`、`WheelVehicleSolver.trackDrive`、`TrackGearbox`；2026-10-29
- 检索词：地面AI 坦克 驾驶员 差速 转不过弯 溜车 刹车 原地转向 模型辨识 横坡 卡住 脱困 下坡漂 真蓝图 曲率意图
- 来源：[GV-1](../../docs/ai/tasks/2026-10-29-gv1-ground-drive.md)、[GV-INT](../../docs/ai/tasks/2026-10-29-gv-int.md)；`tools/ai/test_ground_ai.py`、`tools/ai/ground/GroundBench.java`、`T72Hull.java`

## 事实与根因
- 每条履带出力 = μ·载荷·clamp((目标 − 实际)/1 m/s)：两侧目标都比实际快（慢）1 m/s 以上就饱和，差速消失。
- 履带刹车 > 0 就不驱动（`driveActive`）：0.003 的刹车让两侧都不出力、按 1 m/s 一直滑；刹着车没有差速转向。
- 变速箱超过本档调速器（e > 1.05）一点力都没有；差速部分不受封顶，原地转向 Δ 要限到 1 档车速。
- 偏航角速度 ≈ 2Δ/8.1 m；横向加速度 ≈ 6 m/s² 甩尾掉速。地形条带沿车头竖直剖面，横坡不侧滑：侧坡极限只看侧翻。
- 真蓝图（GV-INT，5 m 宽、质心 1.0 m、51 t）：侧翻 66°、规划侧坡 49° 高于直上坡 26.6°，侧坡规则对它不起约束；原地转向 0.52 rad/s。
- 发动机制动按方块加速度（2 m/s²）封顶，顶不住 15° 下坡；下坡刹车 0.27 一踩，差速全丢，20 m 漂 0.55 m，到点半径 0.5 进不去。
- 台架文件表漏一个类（TR-5 `TrackPegTrial`）整台编不过；静态门读 `origin/integrate-20261014`，没 fetch 会误报。

## 修复与无效尝试
- 有效：两侧均值夹在实际 ±0.6；刹车 < 0.15 当 0、刹车时偏航积分清零；停车 v = √(2·0.2·满刹·距离)，剩余 ≤ 刹车距离 + 0.1 s 刹死。
- 有效（GV-INT）：下坡起刹点放到发动机制动带外（RAMP + 0.3），航向误差 > 1° 时刹车与差速隔拍交替；曲率意图偏航率 = 曲率 × max(|实际速度|, 1)，倒车不反号。
- 车体表由蓝图生成（`ground_blueprint.py gen` → `T72Hull.java`，`test_ground_blueprint.py` 查一致），换蓝图只重跑 `--write`。
- 无效：近处速度上限 1.2 + 0.3·距离；离卡住点 8 m 清零；错过半径 1 m。测试坑：替换锚点重复出空串；变异 `false && a || b` 等于没变；墙面刚度 ×10。

## 下次如何验证
`python tools/ai/test_ground_ai.py --verbose`（场景 / 基线 / 微基准 / 静态 / 13 变异）；改求解器或蓝图后 `--write` 重生成 `GroundModel.T72`；真车闭环 `test_ground_chain.py`；游戏内 `/radar_ai ground goto|stop|status`。

## 定位入口
`GroundDriver.step/brakeFor/startEscape`、`GroundDriveOverride.command`、`GroundPilots.coreTick`、`GroundBench.identify*/runScen`。

## 卡车导入（2026-12-12，移动原型）
地面驾驶本来支持 CT-1 轮胎，勿把坦克差速直接写给汽车。求解器用轮胎 forwardShip 判定前40%轴距为转向轮；用户卡车驾驶室在 +X，原轮胎却 facing=west，会选后双轴。导入同时翻 facing 与 side，保持挂点不变而恢复前轴转向。原VMod无AI核心，空格补核心并保存 DriveModel=truck，重进仍选6m轴距模型；构建支路需显式 unarmed，不能把没有炮当组装失败。蓝图/NBT/几何回归与原驾驶289门通过，实机未验；详见 [测试卡](../../docs/ai/tasks/2026-12-12-truck-movement.md)。


同日纠正：只有地面核心与 VS 船不等于 TAOV 敌人。卡车也必须注册 TAOV 蓝图/单位、补 ai_manager、复用 GroundTaovSpawn 池船流程、以真实惯性质量设置满血质量；无炮只跳过武器组装。缺 truck 模板直接失败，不隐式退回旧造船。回池需删除 pilot（含 modelPinned），仅 driver.reset 会保留旧车型。参考 TK-026 与 GV-16 已有同类 IFV 教训。
