# 履带平衡肘（VVSS 式双轮转向架）：按支点的限位 / 封顶、过台阶顶上限

- 状态：离线仿真除 F1 roadG / roadMax 外已过（F R1 变更申请待定）；游戏待验
- 适用范围：`TrackBogie`、`WheelVehicleSolver.bogieSprings`、`TrackPose.bogie`、`TrackBlockEntity`（NBT `TrackBogie`）；2026-10-29
- 检索词：履带 平衡肘 转向架 VVSS 软限位 载荷差 顶上限 硬接触 锯齿 台阶辅助
- 来源：[TR-6](../../docs/ai/tasks/2026-10-29-tracks-tr6.md) F / F R1；`test_track_sim.py`（bogie*，`--verbose` 的 midHard / midNear）

## 事实与根因
- LCP 只换 kx + cv、限位块 / 回弹封顶 / 防倾杆照每轮算 → 限位内两轮载荷差 25–200%，所以 F 把三者改按支点。
- 代价（F R1）：重型翘在台阶斜坡上每轮 ≈ 3× 静载、组内高差 2h ≈ 1.8 px；限位块按支点 P 起作用（凸性），P ≈ 3.6 px，领先轮
  P + h ≈ 4.5 px，挡泥板上限 4.58（静载起只剩 2.34 px）；回弹封顶按支点速度，车身绕领先轮点头时整组被封到 1.5× 静载。
  窗内中间格顶上限 199 次、次次 491 kN（HARD_CAP）vs 扭杆 8 次 ≤ 218 kN。H 推测的"D 太小"不成立（D 0–2 px 都 4.3–4.5）。
- 触发：台阶辅助斜坡建在随轮走的 0.25 m 采样格上，轮下斜坡每 0.25 m 跳一次（≤ 15 cm / 步，实测 5–9 cm），余量小于一跳就硬顶。
- 峰值 g = |ΣF| / m：平衡肘线性段 Fa + Fb 与扭杆同，只去掉组内 ±D 的俯仰刚度 / 阻尼；16 次合计也随规则抖 ±20%。

## 修复与反例
- 有效（F）：三者按支点、阻尼取两轮阻尼力平均、16 次合计、离地只算着地 ≥ 0.1 s 后。
- 无效（F R1）：D / STOP 扫；每臂限位块（重 4.61、载荷差 136%）；每臂限位块经平衡肘平分 + 两臂都伸才封（重 2.88、轻 5 项退）；
  只给重型 + D 0.25（重 2.67 / 3.25，仍 > 2.42）；限位 / 阻尼 / 封顶全按每轮（重 2.55、轻 2.83）；支点限位块提前 D（重 5.20）；
  轻型只改回弹规则 roadG 过但 mateOff 0.208–0.210 > 0.190。
- 去锯齿实验（世界对齐采样）后重型平分每臂限位块全过，轻型 mateOff 0.318 vs 0.075：轻型一排一组在支点上翘是平衡肘本身。
- 坑：求解器加新依赖要同步 4 个车轮仿真 PURE 列表并全跑。

## 验证 / 定位
全部车轮类仿真 + `test_track_sim.py`（bogieRest / Step / Bump）、`test_track_assets.py`、`animcheck.py`；
`TrackBogie.springs/mates/role`、`WheelVehicleSolver.bogieSprings`、`WheelGround.line`（采样格）、`geometry.bogie_pose`。
