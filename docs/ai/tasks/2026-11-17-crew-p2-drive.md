# CREW-P2 车组驾驶：坐任一乘员座，WASD 经驾驶员开车

> 给执行者：这张卡就是你的提示词。第 4 段验收由审查者核对，开工后不许删改。

- 状态：已实现待代码审查（编译通过于测试台；容器真客户端输入链运行已验；真履带 / 轮胎实开运行待验）
- 来源：[PL-020](../plans/PL-020-crew-control-20261117.md) 阶段 P2；用户 11-17：“（P1c）方向是对的……然后就直接做下一步操控吧”。PL-020 7.1 中本阶段涉及、用户未单独拍板的题（Q4b RB-1、Q5 多人、Q6 Shift、Q9 下车后）按 PL-020 建议执行，见 3.0；用户可随时改。
- 执行：CREW 会话（Claude Opus 5.5 / 高）
- 审查：Opus 5.5 审查子会话（用户 11-17 指示；实际模型写进 §8）
- 基线：`feat/crew-p1c-drill@88a24f27e`（含 P1b 返修）｜分支：`feat/crew-p2-drive`
- 部署：不部署；合线后 Grok 构建
- 技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)（不变量 0、1、3、4b、5、7、8、9、14、15、16 本卡涉及）；经验 [地面 AI 驾驶](../../../工作经验/lessons/ground-ai-drive.md)、[履带](../../../工作经验/lessons/tracks.md)（RB-1）、[城市机动](../../../工作经验/lessons/ground-city-mobility.md)
- 不许碰：已有 Registry ID / NBT / SavedData；主通道 `RadarAddonNetwork`；`GroundDriver` / `GroundPilots` 行为；`WheelVehicleSolver`；TAOV

## 1 玩家可见结果
1. 玩家坐在本模组任一乘员座（驾驶 / 炮手 / 车长）上，车上驾驶座有活着的驾驶员（我们的乘员、TAOV 乘员或玩家本人）→ W / S 前进 / 倒车，A / D 转向（履带车原地转向、汽车轮胎车前轮转向），空格刹车；松开按键车自己慢下来。
2. 驾驶座空着或驾驶员死了 → 按 WASD 时提示“没有驾驶员”，车驻车（刹住），不会继续跑。
3. 玩家离座、掉线、死亡，或驾驶员中途死亡 → 车驻车（与地面 AI 核心被拆同一种“驻车”：刹死，直到车上有 Create 转速 / 红石接手）。
4. 车上装着地面 AI 核心（`ground_ai_core`）→ 车组不开这辆车，按 WASD 时提示“这辆车由 AI 核心驾驶”。
5. 多名玩家同车：只有一人的按键算数，优先级：坐驾驶座的玩家 > 车长座 > 炮手座 > 其他（同级取先坐上的）。
6. 档位 / 油门手感：按下 W 后油门约 0.8 s 推满，松开约 0.4 s 回零；转向约 0.3 s 到位（不再是数字键一下一跳）。

## 2 已证事实（源码 `feat/crew-p1c-drill@88a24f27e`）
- 程序驾驶唯一口 `vehicle/wheel/GroundDriveOverride`：`drive(left, right, brake, forward, comShip, tick)`（履带两侧目标地速 m/s）、`driveCar(left, right, steer, …)`（CT-1 轮胎）、`park(forward, tick)`；每拍写，`FRESH_TICKS = 2`；新鲜覆盖一律带 `WheelCommand.AI_DRIVE`（:119、:141），`WheelVehicleSolver:316` 见到就跳过 RB-1 反转刹车。写入口 `VsPhysics.groundDrive(ship, o)` / `VsWheelInducer.setGroundDrive`；状态 `VsWheelInducer.lastState()`（`comShip`）、`tiresOnly()`。
- 地面 AI 核心写同一个口：`GroundPilots.coreTick`（`ground_ai_core` 方块实体 tick），`GroundPilots.pilot(shipId)` 有该船驾驶员；车速 / 转向上限来自 `GroundModel.T72`（履带）/ `IFV_W`（轮胎）。
- 玩家输入：原版客户端坐在载具上每刻发 `ServerboundPlayerInputPacket(xxa, zza, jumping, shift)`，服务端 `ServerPlayer.setPlayerInput` 写进 `LivingEntity.xxa / zza`（public）与 `jumping`（protected，SRG `f_20899_`，官方→SRG 表 `mcdev/official2srg.tsrg` 核对）。**不需要新包。**
- 乘员座：`CrewSeatBlock.role()`、`FACING`（船坞方块 = 船体系朝向）；`CrewSeats.seatEntityAt`；`CrewBoarding.vehicleSeats(level, seat)` 列同车座位。
- GV 台架 `tools/ai/test_ground_ai.py` 编真实 `GroundDriveOverride` / `WheelVehicleSolver`，基线 288 门全过（本容器实跑）。

## 3 设计
### 3.0 按 PL-020 建议定下的题（用户未单独拍板）
- Q4b / TK-018 不变量 8：玩家经驾驶员开车**吃 RB-1**（与玩家自己的车一致，用户 11-14“AI 车不走 RB-1，玩家照旧”）：`GroundDriveOverride` 加一个 `ai` 标志（默认 true = 原行为），车组写 `false` → 不带 `AI_DRIVE`。加变异测试。
- Q5：一车一个输入者，优先级见 1.5。
- Q6：Shift 本阶段仍是原版下车（炮手视角留给 P3）。
- Q9：玩家下车 → 驻车，不交给 AI。AI 核心与车组互斥：有核心的船车组不写（核心优先，GV-12 一车一司机）。

### 3.1 分层（TK-018 4b）
- 职能层（`crew/*`，不 import 履带 / `ai.ground` 类；纯类可离线测）：
  - `CrewDriveIntent`（record：throttle −1..1、steerRight −1..1、brake 0..1）；
  - `CrewDriveRules`（纯）：`ramp`（油门 / 转向缓变）、`pick`（多人取一个输入者）、`decide`（DRIVE / PARK / IDLE / BLOCKED_AI / NO_DRIVER）、`tracks(...)`、`car(...)`（意图 + 车型上限 → 两侧目标地速、转向）；
  - `CrewDrive`（胶水）：服务端刻 END 遍历坐在 `CrewSeatEntity` 上的玩家 → 船 → 同车驾驶座 → 判定 → 交给后端；会话表按 `shipId`，离座 / 掉线 / 驾驶员死 / 删船 / 回池时驻车一次并清条目（TK-018 不变量 1、3、7）；
  - `CrewDriveBackend`（接口）：`boolean drive(ServerLevel, Object ship, Direction forwardLocal, CrewDriveIntent, long tick)`、`void park(...)`、`boolean aiCore(Object ship)`。
- 后端（`crew/backend/*`，本包唯一 import `vehicle.wheel` / `ai.ground`）：`TrackDriveBackend` 读 `VsWheelInducer` 与 `GroundModel`（履带 T72、轮胎 IFV_W 的速度 / 转向上限），调 `CrewDriveRules.tracks / car` 写 `GroundDriveOverride.drive / driveCar(..., ai=false)`；自注册（MOD 总线 `FMLCommonSetupEvent`），测试台不编这个包、换记录用后端。
- 车头：驾驶座 `FACING`（船体系）。
- 源码契约（加进 `test_crew_rules.py`）：`crew/` 顶层与 `crew/client/` 不 import `vehicle.wheel` / `ai.ground`；只有 `crew/backend/` 可以。

### 3.2 网络 / 存档
不加包、不加通道、不升协议；不加 NBT / SavedData；新语言键只加（`crew.radaraddon.drive_no_driver`、`drive_ai_core`）。

## 4 验收（开工后不许删改）
1. 纯测试（`tools/ai/test_crew_rules.py`）：`ramp` 时间常数；`pick` 优先级与同级先到；`decide` 全分支（有驾驶员 / 无 / AI 核心 / 离座驻车一次）；`tracks` 前进、倒车、原地转向、行进转向、限速；`car` 电子差速方向与转向限幅；变异 ≥ 6，全杀；原有各项全过。
2. GV 台架 `tools/ai/test_ground_ai.py` 全过（改 `GroundDriveOverride` 后），并新增断言：`ai=false` 的新鲜覆盖不带 `AI_DRIVE`、默认构造仍带；对应变异被杀。
3. 容器真客户端（TK-017 台，记录用后端）：玩家坐车长座、驾驶员乘员坐驾驶座，测试客户端模组按真按键（W、W+D、S、空格、松开）→ 服务端日志逐刻有对应意图与两侧目标地速（方向正确、缓变）；驾驶员被杀 → 驻车 1 次 + 提示；玩家离座 → 驻车 1 次；无驾驶员时按 W → 提示、不驱动。
4. 源码契约通过；不改已有 ID / NBT / 主通道；`git diff` 中 `GroundDriver` / `GroundPilots` / `WheelVehicleSolver` 零改动。
- 游戏内检查（运行待验，整模组构建后）：真履带车 / 轮胎车实开（速度、原地转向、RB-1 倒车先刹）、与 AI 核心同车互斥、多人同车。

## 5 自检
- [x] 已推送，提交号见 `git log feat/crew-p2-drive`
- [x] 纯测试 / 变异 / GV 台架通过数（§6.1）
- [x] 容器日志、录像路径（§6.2）
- [x] 共享文件登记（`vehicle/wheel/GroundDriveOverride` 只加 `ai` 标志与 `manual()`，默认 = 原行为；交接已登记）

## 6 结果（执行者填）
### 6.1 离线（编译通过 + 台架）
- `tools/ai/test_crew_rules.py`：**185/185**、变异 **73/73**（P2 新增 21 条断言、13 条变异：油门 / 转向缓变、A/D 方向、空格刹车、优先级、同级先到、AI 核心 / 无驾驶员、履带前进 / 倒车 / 原地转 / 行进转向 / 限速 / 低速归零、汽车电子差速 / 倒车 / 不能原地转）；层契约：`crew/` 与 `crew/client/` 不引用 `vehicle.wheel` / `ai.ground`（新增检查，通过）。
- GV 台架 `tools/ai/test_ground_ai.py`：**ALL PASSED (291 gates)**（原 288 + 车组覆盖不带 AI_DRIVE 断言 + 2 条变异）。
- `tools/ai/para/test_para_route.py`：135/135（未受影响）。
- 游戏代码在测试台编译通过（`crew/backend` 不进测试台，见 3.1）；`TrackDriveBackend` 只在整模组里编，**待 Grok 构建**。
### 6.2 容器真客户端（TK-017 台，运行已验；日志 `tools/ai/crew/logs/p2-drive*.log`，驱动 `tools/ai/crew/realvs/p2/`）
- 仿真坦克（驾驶座朝东）上：驾驶员乘员坐驾驶座，玩家坐车长座；测试客户端模组按真键位（`KeyMapping.setDown`）W → W+D → 松开 → S → 空格。
- 输入链：服务端 `zza=1.0`（W）、`xxa=-1.0`（D）、`zza=-1.0`（S）、`jump=true`（空格），即原版乘客输入包到达，无新包。
- 意图：W 后 16 刻油门 0 → 1（0.06 / 刻）；W+D：转向 1、左 14.93 / 右 13.44 m/s（右转左侧快）；S：0.4 s 回零再到 −1、两侧 −2.37 m/s；空格：刹车 1、油门回零。
- 驻车：玩家离座 → `parked (no player in a crew seat)` 1 次；重新坐上开车途中杀死驾驶员 → `parked (no driver)` 1 次、之后 0 次驱动、按键时每 2 s 提示 `keys pressed but no driver`（共驱动 280 刻、驻车 2 次）。
- 跑中查出并修：首次提示判定 `now - Long.MIN_VALUE` 溢出，永远不提示（已改 `MIN_VALUE / 4`）。
- 录像（测试台无车轮物理，车不动；画面只证座位与流程）：执行者 scratch `p2-drive.mp4`。
### 6.2b 接上本模组所有履带 / 轮胎（用户 11-17，代码在 `feat/crew-ui1-wheel`）
- 后端按车上实际有的车轮选：只有履带（轻 / 重 / 巨型，巨型走 `GiantRoadBlockEntity`=`TRACK_GIANT`）→ 履带覆盖；只有路轮（CT-1 三种轮胎、标准车轮）→ 汽车覆盖（前轮转向 + 电子差速，IFV_W 上限）；混装 → 汽车覆盖（履带按两侧速度、路轮同键转向，T72 上限）；只有起落架 → 不开。映射抽成纯类 `crew/backend/CrewWheelMapping`（后端与 GV 台架同一份）。
- 共享改动（只加）：`GroundDriveOverride.crewRoadWheel`——车组（manual）汽车覆盖也开标准车轮，AI 覆盖对它仍无效（`diffGear` 不变）；`VsWheelInducer.any(谓词)`。
- GV 台架真求解器跑车组按键（新增 `crew_tank` / `crew_car` 两组 16 门 + `crewStdWheel`）查出并修两条真问题：① 满油门按 W+D 坦克**不转**（0.02°/4 s：两侧目标都高于实际车速，两侧都满力）→ 转向时平均目标最多领先实际车速 1.5 m/s；② 松开 W 坦克**不减速**（4 s 后仍 11.3 m/s）→ 无油门且仍在走时轻刹 0.3。修后：坦克 W 6 s 9.4 m/s、W+D 4 s 右转 48.7°、松开 4 s 降到 1.6 m/s、空格停住、原地 D 3 s 转 80° 位移 5 cm、S 倒车 2.37 m/s；轮式车 16 m/s、右转 226°、不能原地转、倒车 4 m/s。**ALL PASSED (310 gates)**；乘员纯测试 206/206、变异 84/84。
### 6.3 运行待验
- 真履带 / 轮胎车实开（整模组构建后）：速度、原地转向、RB-1 倒车先刹、`T72` / `IFV_W` 上限是否适合玩家自造车；与 AI 核心同车互斥；多人同车优先级。

## 7 风险
- 输入靠原版乘客输入包：网络卡顿时服务端保留最后一次按键（与原版船 / 马相同）；玩家离座 / 掉线即驻车。
- `GroundModel` 是 T-72 / IFV 辨识表，玩家自造车的速度上限可能不合适；先用它，P2 后按实测加车组核心或配置。
- 测试台没有车轮物理（整模组依赖太多），真实开车效果只能整模组构建后实测。

## 8 审查结论（审查者填，写明实际模型）
