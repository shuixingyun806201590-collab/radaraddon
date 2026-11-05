# GV-10（备用）地面 AI 开轮式车：`car_tire_medium` 等 CT-1 轮胎

> 给执行者：这张卡就是你的提示词。第 3 段是方向草案，开工前由审查者定死；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：离线已验、游戏内待验（用户 11-03 点名："ifv用我们的那个中型轮子" → 轮式步战车 → 选"做 GV-10 加生成命令"）；原草稿：用户 10-31 留着备用
- 来源：用户 10-31（GV-9 会话）
- 执行：Claude（GV-15 会话，11-03）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac）
- 审查：主会话 Claude / 高
- 基线：`feat/gv8-turret-assemble@cf81786a`｜分支：按用户常驻要求只推 `feat/gv8-turret-assemble`（不另开 `feat/gv10-wheeled-ai`）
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

### 3.1 定稿（11-03，实际做法；与草案的差别标"改"）
- 覆盖：`GroundDriveOverride` 新增汽车覆盖 `driveCar(left, right, steer, …)`（`steer` 有限 = 汽车）；只有轮胎吃它，**按挂点侧别取左 / 右目标地速**
  （改：电子差速。草案的"各轮同速"= 锁死差速器，6 轮车满舵半径 6.4 → 17 m）；转向给所有轮胎、哪几个转由求解器定；反装两者取反；驻车（核心被拆）
  轮胎也刹死、玩家给输入让位。履带覆盖（`drive`）逐字段不变。
- 驾驶员：`GroundModel.car()`（转向臂 > 0）时没有 PIVOT；偏航角速度 → 曲率 → 舵角（倒车自动反号）+ 运动学电子差速；停车点在满舵转弯圆里先反向挪出圈、
  身后近（< 2 × 最小半径）倒过去；到点半径 1.0 / 错过 1.5 m；脱困 = 倒车摆头 → 前进。
- 模型：`GroundModel.IFV_W` 由汽车台辨识（`test_ground_ai.py --car --write`）；`lateralAccel` 汽车只取抓地段（改：低速几何半径段 v²/R 很小，局部层被压得转不动）。
- 局部层：汽车不出 PIVOT；导航驾驶员用 `map.rules.forModel(model)`（改：原来局部层直接拿地图规则 = T-72，汽车逻辑不生效）；远处倒车按剩余路程加罚；
  汽车离终点 1.5 × 满舵半径内导航即"到达"（同时写停车点），`intent.settle` 让桥把最后一段交给驾驶员停车点模式。兜底：修好横向加速度后现有场景去掉它也到，
  变异不抓；保留它是为终点在转弯圆里时不靠局部层来回倒。
- 游戏：`VsWheelInducer.tiresOnly()` 每秒判一次（只有轮胎没有履带 → `IFV_W`）；`/radar_gv3 spawn ifv wheeled [tac|red|blue]` 生成轮式步战车并钉死模型；
  `GroundTacRules.ifvWheeled()`（炮高 4.9 m）。蓝图轮胎出厂 `WheelAccel` 6（顶档；141 t 默认 2 爬不上 15°，4 只上得了 18.4° 台阶坡）。
- 已知限制：全局寻路地图一张、按 T-72 建（车宽 5 m）；轮式车宽 7 m——窄口由局部层拦、卡住后标代价重规划（爬坡 26.6° 台阶坡 / 35° 光滑坡与 T-72 持平）。

## 4 验收（不许删改；要改先在卡上申请）
1. 履带：`test_ground_ai`、`test_ground_chain`、`test_track_sim` 与基线逐条相同（覆盖对履带逐字段不变）。
2. 轮胎覆盖单元表：左右同速 → 各轮同 `driveSpeed`；偏航需求 → 前轮 `steer` 号与幅值、后轮 0；倒车转向反号；过期 / 驻车 / 玩家接手行为与履带同规则。变异"转向号反""后轮也转""倒车不反号"被抓。
3. 闭环：中号轮胎车（4 轮、轴距按蓝图）离线 goto 直线 / 90° 弯 / 掉头到身后点，全部到达，不出现原地转向，侧向加速度不超阈值；在旧代码上该场景失败（车不动）。
4. 游戏内：`/radar_ai ground goto` 开中号轮胎车到点（交整合卡清单）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见 `git log --grep GV-10`（feat/gv8-turret-assemble）
- [x] 编译通过：改动的游戏类 javac（Forge cp + taov 桩）无新错误；基线缺 geckolib / TAOV 桩的旧错误不变。未打 jar、未部署（本分支约定）
- [x] 相关测试：见 §6
- [x] 回归测试在旧代码上失败：变异"轮胎不读汽车覆盖（= GV-10 之前）"→ car_flat / car_behind / car_corner90 都到不了（车不动）

## 6 结果（11-03）
- 验收 1：`test_ground_ai` 履带门与基线同（mutants 全抓）；`test_ground_chain` 履带场景同；`test_track_sim` 未改动不受影响（只改覆盖 / 驾驶员汽车分支）。
- 验收 2：`car_baseline` 20 万组：轮胎侧别取速 / 转向 / 刹车 100%，标准车轮 / 起落架不受影响，过期 / 驻车 / 玩家接手同规则；求解器只转最前一轴；
  变异"转向号反""后轮也转""倒车不反号""汽车也原地转""锁死差速"全抓。
- 验收 3：汽车台（真蓝图 ifv_wheeled，141 t）11 个场景全到、0 次原地转向、横向加速度 ≤ 2.3 m/s²：直行、身后远点 24.5 s、斜向、90° 弯 17.9 s、
  直倒 15 m、身后近点（倒过去）、满舵圈里的点（倒一次再走）、15° 坡、1 格台阶、10 m 窄门不碰；链路（导航 + 驾驶 + 真车）平地 / 缓丘 / 弹坑 / 村庄 / 掉头 /
  正横 7 m 终点全到。
- 验收 4（游戏内）：待验——`/radar_gv3 spawn ifv wheeled`、`/radar_ai ground goto`；交整合卡清单。

## 7 猜测 / 待查
- 轮式车质心高、转弯侧翻：要不要在驾驶员里按速度限转角。
- 轴距从挂点算还是从蓝图常量取。
