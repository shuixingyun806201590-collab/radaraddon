# 履带平衡肘（VVSS 式）与台阶辅助斜坡锯齿

- 状态：锯齿已修、重型改每臂限位块（仿真已过除 F1 重 2 项 / 轻 3 项，F R2 申请）；游戏待验
- 适用范围：`WheelGround.line`、`TrackBogie`、`WheelVehicleSolver.bogieSprings`、`TrackPose.bogie`；2026-10-30
- 检索词：履带 平衡肘 转向架 VVSS 软限位 载荷差 顶上限 硬接触 锯齿 台阶辅助 斜坡 采样格 dilate 坡脚
- 来源：[TR-6](../../docs/ai/tasks/2026-10-29-tracks-tr6.md) F / F R1 / F R2；`test_track_sim.py`（groundramp_、groundShift、bogie*）

## 事实与根因
- 锯齿：条带采样格跟着挂点走、斜坡按格点铺（履带 dilate 再挪一格）→ 轮下斜坡不动走 0.25 m 再跳 ≤ 15 cm，像棘轮白送爬升。
  去掉后履带要补加宽：取旧 dilate 平均 0.125 m 时轻型爬半格楼梯车体前下角撞台阶面（8 个起点峰值 g 均值 5.99 → 8.09）。
- 平衡肘限位块 / 回弹封顶按支点：重型一臂上斜坡时支点只压一半，那臂顶挡泥板（新地面仍硬顶 230 次 / 295 kN，扭杆 0）。
- 平分载荷把被斜坡顶起那轮的力分给同组后轮，支撑后移、车尾被抬：重 / 轻后端轮每次多离地 1 次（lift 192 / 120 vs 160 / 112）。
- 轻型 mateOff 结构性：每轮比静载只能再伸 0.105 m；平分 + 共享阻尼让被顶那轮多压约 4 mm、卡在"静载 + 2 px"门槛上，同组前轮
  翻过棱离地。D 0.1–4 px、STOP 2–12、按支点 / 每臂、每臂阻尼都 0.16–0.60 vs 扭杆 0.012。

## 修复与反例
- 有效：落差二分准确位置（台阶 8 次、墙 12 次），斜坡从那里起算，棱 / 坡脚 / 两坡相交放折点；坡脚抛物线 0.75 m（曲率半径
  1.25 m ≥ 中号轮胎）；履带台阶顶往低侧加宽一格 0.25 m；条带多留斜坡 + 半段圆滑 + 加宽 + 一格。重型 `armStops`：每臂限位块
  平均平分、上限分档按深的臂、两臂都伸才封回弹 → 硬顶 0、roadG 2.77 → 2.15（扭杆 2.09）。
- 无效：完全不 dilate（43 条退：链条斜边削穿）；圆滑 0.25 / 0.5（轮胎跨过去等于没圆，中号胎过坎 5.11 g）；不加宽（坑里
  pingPong）；轻型用每臂限位块（峰值 g 3.05 → 3.93）；每臂阻尼（载荷差 200%）；重型 D / STOP / 阻尼 30 组。
- 坑：C 的断带场景门对时机敏感（旧地面开火挪 1–8 tick 挂 8–12 条，不挪 3 条）；条带要含圆滑半段，不然坡脚偶尔没折点；
  缓坡（链条斜边、解析坡）仍按格膨胀，坡顶折角处 groundShift 3 cm（MC 方块只有竖直边）。

## 验证 / 定位
`test_track_sim.py`（groundramp_ 单元 + groundShift）、6 个车轮仿真、`test_track_assets.py`；
`WheelGround.edgePositions/widenEdges/assisted/knotted`、`TrackBogie.springs/armStops`、`WheelVehicleSolver.bogieSprings`。
