# 履带：模块式一格一轮，滑移转向要按抓地力驱动

- 状态：离线仿真 / 资源检查已过；游戏待验
- 适用范围：`vehicle/wheel/Track*`、`WheelVehicleSolver.trackDrive`；Create 0.5.1.j、GeckoLib 4.7；2026-10-28
- 检索词：履带 坦克 原地转向 差速 滑移转向 转不动 履带板 端轮 `propagateRotationTo`
- 来源：[TR-1](../../docs/ai/tasks/2026-10-28-tracks.md)；`test_track_sim.py`、`test_track_assets.py`、`art/track/animcheck.py`

## 事实与根因
- 求解器原驱动力 = 车重 × 玩家加速度 × 速度差（封顶），两侧反向时偏航力矩只有 m·a·W/2；侧向阻力 ≈ latGrip·μ·m·g·L/4。默认 2 m/s² 时原地转向 5 s 只转 0.29 rad（运动学值的 4%），差速转弯 6 s 只转 0.5 rad。
- Create 动能沿排传：`RotationPropagator` 先问 `propagateRotationTo`（非 0 就用），邻居来自 `addPropagationLocations`；方块实体覆盖这两个（同链条传动），比 1。
- 每格独立减震：相邻格压缩不同，履带板跨格就插进隔壁负重轮（animcheck 相邻格扫出 1.1–2.1 px）。

## 修复与无效尝试
- 有效：履带格按 μ × 载荷 × 速度差（夹 ±μN）跟目标地速，所有履带格纵向合力再按玩家加速度封顶（超出按载荷扣，差速不受影响）→ 原地转向达运动学 87%，直线起步与车轮相同；其他种类走原式（6 个旧仿真输出逐字节不变）。
- 有效：侧向抓地 0.6 + 摩擦椭圆（latGrip = 1 时原式）；履带板中心按格长回绕到本格内（每块最多跨界 1.5 px），整排相位取排尾那一格。
- 有效：重型端轮半径 12 px > 半格，中心外移 4 px 才不压相邻格负重轮；Create 半截轴沿轴向缩放进安装板（缩放与绕轴旋转可交换）。
- R1 外形（仿艾布拉姆斯）：每格按路径摆履带板池；端格上段与隔壁中间格上段相位接不上（路径长随减震变）→ 离格界 4 px 内不画、藏在侧裙后；一圈主动轮取整数齿让节圆 = 驱动半径。
- R2 像素风：转 45° 的多边形块上画像素同心圈会错位成星形纹 → 圆件改纯色叠层（胶轮 + 凸轮盘 + 八角毂）。
- 放弃（推算，未跑）：只降侧向抓地——偏航力矩仍是 m·a·W/2，侧坡先滑；负重轮 8 边形内切圆 = 负重轮半径——转角压进履带板 0.4 px（验收只许履带板滑进端轮）→ 用外接圆。

## 下次如何验证
`python tools/ai/test_track_sim.py --verbose`（210 门）、`test_track_assets.py`（78 项）、`art/track/animcheck.py`；改求解器后跑全部 6 个车轮类仿真并与基线逐字节比。游戏内按 TR-1 卡第 6 段（双端同 jar）。

## 定位入口
`WheelVehicleSolver.trackDrive`、`TrackBlockEntity.addPropagationLocations/propagateRotationTo/renderDistance`、`TrackPose`、`TrackRenderer`、`art/track/geometry.py`。
