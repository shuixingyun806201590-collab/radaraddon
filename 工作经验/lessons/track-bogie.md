# 履带平衡肘（VVSS 式双轮转向架）：软限位 LCP、按支点算的限位 / 阻尼、多落点比较

- 状态：离线仿真 / 资源检查已过；游戏待验
- 适用范围：`TrackBogie`、`WheelVehicleSolver.bogieSprings`、`TrackPose.bogie`、`TrackBlockEntity`（NBT `TrackBogie`）、`client.TrackRenderer`；2026-10-29
- 检索词：履带 平衡肘 转向架 VVSS 支架 摆臂 横弹簧 软限位 载荷差 离地次数 落点
- 来源：[TR-6](../../docs/ai/tasks/2026-10-29-tracks-tr6.md) F；母经验 [履带](tracks.md)；`test_track_sim.py`（bogie*）、`test_track_assets.py`、`animcheck.py`

## 事实与根因
- 卡上的 LCP 只替换 kx + cv；限位块、回弹封顶（xdot < 0）、防倾杆照每轮算 → 摆角在限位内两轮载荷差 25–200%（一压一伸那轮先封顶、对面那组离地时防倾杆只拉一轮）。
- 阻尼按平均速度取一个 c（压缩 / 回弹）→ 一压一伸时比两只独立轮多出来，台阶顶撞那一下峰值多 0.3%。
- 单次过台阶的峰值 g / 离地次数随落点抖 ±30%（扭杆独立自己 3.2–4.7 g），一次跑比不出平衡肘本身的好坏；组里后轮碰台阶棱 1–5 帧也算一次离地。

## 修复与反例
- 有效：限位块挂在支架上（按支点 P）、回弹封顶 / 上限分档 / 防倾杆按支点、对面那组任一轮着地就连；阻尼 = 两轮阻尼力（各按自己压缩 / 回弹取 c）的平均，两轮各一份。
- 有效：比较用 16 次（停着起步 / 3 m/s × 8 个落点）合计，离地只算着地 ≥ 0.1 s 以后的；求解器按标志 + 挂点配对，负重轮没了 `TRACK_LOST` 清平衡肘位。
- 无效：D 加大（轻型 ≥ 1.5 px）支架把另一轮拉离地更多（轻型一排只有一组，台阶顶上车身在支点上翘）；离地那臂靠伸到底限位（单轮式改 xb = 0）不改善。
- 现取 D 轻 0.75 / 重 1.0 px（`TrackPose.bogieSwing`）；轻型"另一轮离地比例"只比独立好 1%，改求解器后先跑 bogieStep。
- 坑：`WheelVehicleSolver` 引了 `TrackBogie` 后，其余 6 个车轮仿真（vs_wheel / landing_gear / car_tire / deck_wheel，emals / arrest 复用 deck）
  的 PURE 列表没加它 → javac 失败、从 F 合入起没跑；求解器加新依赖要同步加进这 4 个列表并全跑。

## 验证
全部车轮类仿真 + `test_track_sim.py`（bogieRest / bogieStep / bogieBump）、`test_track_assets.py`（姿态三份同式、配对、LCP 单元）、`animcheck.py`（4 / 5 格平衡肘满摆角）。

## 定位
`TrackBogie.springs/mates/role`、`WheelVehicleSolver.bogieSprings`、`TrackBlockEntity.bogieMate/trackFlags`、`TrackAdjust.toggleBogie`、`geometry.bogie_pose`、预览 `bogiePose`。
