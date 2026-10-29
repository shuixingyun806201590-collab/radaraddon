# 地面 AI 驾驶：履带求解器的三个坑（差速饱和 / 一丁点刹车 / 调速器）

- 状态：离线闭环台 + 全源码 javac 已过；游戏待验
- 适用：`ai/ground/GroundDriver`、`vehicle/wheel/GroundDriveOverride`、`WheelVehicleSolver.trackDrive`、`TrackGearbox`；2026-10-29
- 检索词：地面AI 坦克 驾驶员 差速 转不过弯 溜车 刹车 原地转向 模型辨识 横坡 卡住 脱困
- 来源：[GV-1](../../docs/ai/tasks/2026-10-29-gv1-ground-drive.md)；`tools/ai/test_ground_ai.py`、`tools/ai/ground/GroundBench.java`

## 事实与根因
- 每条履带出力 = μ·载荷·clamp((目标 − 实际)/1 m/s)：两侧目标都比实际快（慢）1 m/s 以上就都饱和，差速消失，车走直线（10 m/s 打 ±1.5 差速，速度掉到 2.5 后转向角速度归零）。
- 履带刹车 > 0 就不驱动（`driveActive`）：0.003 的刹车让两侧都不出力，车按 1 m/s 一直滑；刹车时也没有差速转向。
- 变速箱超过本档调速器（e > 1.05）一点力都没有，连发动机制动也没有：倒车中要前进、急减速只能靠刹车。
- 差速部分不受变速箱封顶：原地转向的 Δ 要驾驶员自己限到 1 档最高车速（≈ 1.49 m/s，0.6 rad/s）。
- 行进转向：小差速时 偏航角速度 ≈ 2Δ/8.1 m；横向加速度到约 6 m/s²（≈ 侧向抓地 0.6 g）就甩尾掉速。
- 地形条带是沿车头的竖直剖面，横坡上法线竖直、不侧滑：侧坡极限只看侧翻。1.5 格台阶顶着磨 3 s 也能上去，不能算"能上"。

## 修复与无效尝试
- 有效：两侧均值夹在实际 ±0.6 m/s；刹车 < 0.15 当 0、刹车时偏航积分清零；停车按 v = √(2·0.2·满刹减速·距离) 连续减速，剩余距离 ≤ 刹车距离 + 0.1 s 时刹死。
- 有效：卡住三判据（指令/实际速度、原地转不动、10 s 没靠近 1 m）；脱困 = 反向退 → 偏 ±35° → 走 5 m；离目标比卡住时近 4 m 才清零次数。
- 无效：近处速度上限 1.2 + 0.3·距离（速度突降 → 刹车 → 丢转向 → 过冲 2 m）；"离卡住点 8 m 清零"（回头再顶同一面墙，无限循环）；错过半径 1 m（擦着 0.68 m 就算到）。
- 测试坑：Python 替换的锚点重复（javadoc 里也有）会替换出空串毁掉文件，替换前断言出现一次；变异 `false && a || b` 优先级不对，等于没变；基线比对不能用被测函数判断适用范围；台架墙面刚度太低，1 格树桩会被车体挤穿（改 10 倍）。

## 下次如何验证
`python tools/ai/test_ground_ai.py --verbose`（场景 / 基线 / 微基准 / 静态 / 12 个变异）；改求解器后跑 `--write` 重生成 `GroundModel.T72`；游戏内 `/radar_ai ground goto|stop|status`。

## 定位入口
`GroundDriver.step/ramp/brakeFor/startEscape`、`GroundDriveOverride.command`、`GroundPilots.coreTick`、`GroundBench.identify*/runScen/follow`。
