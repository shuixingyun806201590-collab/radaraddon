# 履带平衡肘（VVSS 式）与台阶辅助斜坡锯齿

- 状态：锯齿已修、重型每臂限位块、下垂 3 px、轻型硬限位；F1 只剩重 roadG（结构性，+0.7%）；游戏待验
- 适用范围：`WheelGround.line`、`TrackBogie`、`WheelVehicleSolver`、`TrackPose.bogieDroop`；2026-10-30
- 检索词：履带 平衡肘 VVSS 下垂 载荷差 顶上限 锯齿 台阶辅助 斜坡 采样格 dilate 坡脚 折点 耗时
- 来源：[TR-6](../../docs/ai/tasks/2026-10-29-tracks-tr6.md) F R1–R4；`test_track_sim.py`（groundramp_、groundShift、bogie*）

## 事实与根因
- 锯齿：采样格跟着挂点走、斜坡按格点铺 → 轮下斜坡不动走 0.25 m 再跳 ≤ 15 cm。去掉后履带要补加宽一格（0.125 m 时轻型半格楼梯撞车头）。
- 平衡肘限位块按支点：重型一臂上坡支点只压一半，那臂顶挡泥板（硬顶 230 次）。平分载荷让支撑后移、后端轮多离地。
- mateOff / 离地：组内一轮爬坡、车身在这组抬起，另一轮要比全伸再够 2.5–3 px。镜像几何下垂（轻 1.44 / 重 0.5 px）不够，
  F R4 两型 3 px：轻 mateOff 0.18 → 0、重 lift 178 → 130。只平衡肘组内 compression ∈ (−droop, travel] 算着地。
- 轻过坎：前轮越限后 6k 限位把一半压到后轮，车头抬得慢、诱导轮硬接触 +12 kN；D 0.5 + 16k 前轮自己扛 3.79 → 3.60 g。
- 重 roadG：冲台阶时组内另一轮被压上台阶面多一个支点（修离地的同一机理），冲 +6%、起步 −2%；允许项全扫最好 2.106。
- 耗时：F R2 折点按邻近每采样点 × 9 铺，每格交替地形一车（2 × 6 格 × 3 线）3.4 ms / tick；每侧按高度去重、被同侧更高棱盖住的
  不铺、两坡交点只在中间没更高棱时铺 → 0.36 ms，方块列缓存 0.30 ms。

## 修复与反例
- 有效：落差二分准确位置，斜坡从那里起算，棱 / 坡脚（抛物线 0.75 m）/ 两坡相交放折点；条带多留斜坡 + 半段圆滑 + 加宽 + 一格。
  重型 `armStops`：每臂限位块平均平分、上限按深的臂、两臂都伸才封回弹 → 硬顶 0。
- 无效：不 dilate（链条斜边削穿）；圆滑 0.25 / 0.5（中号胎 5.11 g）；轻型每臂限位块（3.05 → 3.93 g）；阻尼 / 弹簧不平分（载荷差 0.4–2 > 门 0.1）；重型限位 12–32k。
- 坑：C 的断带门对时机敏感（开火挪 1–8 tick 挂 8–12 条）。履带采样格对齐世界（条带可复用，0.04–0.1 ms）同样让 TR-5 门按相位换几项挂
  （毫米级地面差），没合；折点剪枝也让几条已挂的 C 门数值在第三位变（名单不变）。

## 验证 / 定位
`test_track_sim.py`（groundramp_ + memoDiff + groundShift）、6 个车轮仿真、`test_track_assets.py`、`animcheck.py`；
`WheelGround.edgePositions/assisted/knotted`、`WheelColumnMemo`、`TrackBogie.springs/armStops/droopOf`。
