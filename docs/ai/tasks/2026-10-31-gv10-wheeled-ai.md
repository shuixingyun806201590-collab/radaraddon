# GV-10（备用）地面 AI 开轮式车：`car_tire_medium` 等 CT-1 轮胎

> 给执行者：这张卡就是你的提示词。第 3 段是方向草案，开工前由审查者定死；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿·备用（用户 10-31："radaraddon:car_tire_medium 我们 mod 还有这个轮胎，你可以让 AI 学习一下怎么用这个，留着备用就行"）；**未开工，用户点名再做**
- 来源：用户 10-31（GV-9 会话）
- 执行：待定（用户点名后填）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac）
- 审查：主会话 Claude / 高
- 基线：开工时写死（当前参考 `feat/gv8-turret-assemble@edffb9e5`）｜分支名：`feat/gv10-wheeled-ai`
- 部署：本卡不部署
- 相关技术卡：已查，无轮式 AI 专卡；车轮经验 [vs-wheels](../../../工作经验/lessons/vs-wheels.md)、[wheel-jitter](../../../工作经验/lessons/wheel-jitter.md)、[wheel-server-lag](../../../工作经验/lessons/wheel-server-lag.md)；驾驶 [ground-ai-drive](../../../工作经验/lessons/ground-ai-drive.md)
- 不许碰：履带驱动覆盖的现有行为（tracks 逐字段不变）、`WheelTuning` 数值、CT-1 轮胎 ID / 几何 / 手感、Registry / NBT

## 1 目标与玩家可见结果
蓝图里放 `ground_ai_core` + CT-1 轮胎（如 `car_tire_medium`）的车，GV 地面 AI 能像开坦克一样开它：`/radar_ai ground goto` 到点、过弯不原地打转（汽车不能原地转向）、需要时倒车调头；不接 Create 动力也能开（和履带一样由 AI 的"虚拟发动机"给目标地速）。

## 2 已证事实（文件:行号以开工时基线为准）
**轮胎怎么用（CT-1，[卡](2026-10-28-car-tires.md)）**
- 方块 = 车身边缘一格轮边驱动单元，轮胎挂在外侧（外侧一列留空当轮拱）；`facing` = 车头（全车同向），`side` = 左 / 右；只有**内侧面**接 Create 传动杆（`CarTireBlock` 类注释）。
- 红石：后面 = 刹车；**前面 = 往本侧转**；全船汇总（`WheelControlBus`）。空手潜行右键调加速度。
- `WheelKind.TIRE_MEDIUM`：半径 1.0、行程 0.6、满舵 35°（大号 30°）、直驱 `speedPerRpm = 2πr/60`（256 RPM ≈ 26.8 m/s）；`frontSteer()`：前 40% 轴距的轮子转向，求解器按阿克曼分左右转角（`WheelVehicleSolver` 转向几何段）。
- 控制量 `WheelCommand(brake, steer −1..1 右正, deployed, driveSpeed m/s 沿车头, driveAccel, …)`；应力 = 分到的质量 × 加速度 × 半径，过载不驱动。

**GV-1 现在为什么开不了它**
- `GroundDriveOverride.appliesTo(kind)` 只认履带：轮胎 / 标准车轮 / 起落架一律走原 Create + 红石逻辑（`GroundDriveOverride.command` 开头）。
- `GroundDriver` 输出的是左右两侧目标地速（差速转向，原地转向 0.52 rad/s）；`GroundModel.T72` 是按履带辨识的。汽车只有前轮转角，最小转弯半径 ≈ 轴距 / tan(35°)，不能原地转。
- GV-2 局部规划 / GV-4 战术都假定能原地转向（掉头、贴掩体）。

## 3 设计（草案，开工前定死）
- `GroundDriveOverride`：轮胎也吃覆盖。目标地速 v = (left + right) / 2 → 每个驱动轮 `driveSpeed`（沿核心车头取号，同履带）；转向 `steer` = clamp(atan(L·ω_cmd / max(|v|, v_min)) / δ_max, −1, 1)，ω_cmd 来自驾驶员的偏航率需求，倒车时取反；后轮不转向。刹车照旧。履带分支逐字段不变。
- 驾驶员：新增轮式模式（自行车模型），由蓝图 / 船上轮子种类判定；`GroundModel` 按轮式蓝图另辨识一张表（`ground_blueprint.py` 同流程）。
- GV-2：给局部规划加最小转弯半径约束和"倒车—前进"调头；不能原地转时不选原地转向动作。
- 离线台：`test_car_tire_sim.py` 的车体 + 生产 `GroundDriver` 闭环（同 `test_ground_chain.py` 做法）。
- 明确不做：TAOV 轮式蓝图、轮式战役单位、轮式火控（另卡）。

## 4 验收（不许删改；要改先在卡上申请）
1. 履带：`test_ground_ai`、`test_ground_chain`、`test_track_sim` 与基线逐条相同（覆盖对履带逐字段不变）。
2. 轮胎覆盖单元表：左右同速 → 各轮同 `driveSpeed`；偏航需求 → 前轮 `steer` 号与幅值、后轮 0；倒车转向反号；过期 / 驻车 / 玩家接手行为与履带同规则。变异"转向号反""后轮也转""倒车不反号"被抓。
3. 闭环：中号轮胎车（4 轮、轴距按蓝图）离线 goto 直线 / 90° 弯 / 掉头到身后点，全部到达，不出现原地转向，侧向加速度不超阈值；在旧代码上该场景失败（车不动）。
4. 游戏内：`/radar_ai ground goto` 开中号轮胎车到点（交整合卡清单）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）

## 7 猜测 / 待查
- 轮式车质心高、转弯侧翻：要不要在驾驶员里按速度限转角。
- 轴距从挂点算还是从蓝图常量取。
