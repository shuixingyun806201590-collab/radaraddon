# GV-1 地面 AI 驱动层：核心方块、驱动覆盖、GroundModel 辨识、GroundDriver、闭环台、调试指令

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（编译过；离线闭环 / 基线 / 变异全过；游戏内运行待验）
- 来源：策划卡 [PL-007](../plans/PL-007-ground-ai-tank-20261029.md) 第 3 段 L0/L1、第 6 段 GV-1（用户 10-29 拍板："地面物理 ai 敌人……和那个 ai 舰一样的 ai 单方块控制系统……我非常完美主义"）
- 执行：Claude Opus 5.5 / 高（本会话）；允许替代：无
- 准入：能推送 GitHub；本机无 `libs/` → 编译证据用全源码 javac（ForgeGradle 拉的 Forge 1.20.1 官方映射 + Modrinth 公开的 Create 0.5.1.j / VS 2.3.0-beta.10 / GeckoLib 4.7 / CBC 5.8.2，其余库缺），错误与基线逐文件比
- 审查：Claude Fable 5.1 / 最高（新方块 + 车轮命令构造改道 + 驾驶员）；专责验收：无
- 基线：`integrate-20261014@b75e0cf4`｜分支 `feat/gv1-drive`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关技术卡 / 经验：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无地面车 / 驾驶员技术卡；读 [车轮](../../../工作经验/lessons/vs-wheels.md)、[履带](../../../工作经验/lessons/tracks.md)、[抖溜](../../../工作经验/lessons/wheel-jitter.md)、[断履带](../../../工作经验/lessons/track-damage.md)；SH-2 [舰船核心](2026-10-27-sh2-ship-ai-core.md) 的报到 / 注销法照抄
- 不许碰：物理求解器（`WheelVehicleSolver` / `WheelGround` / `TrackGearbox` 一行没改）；玩家驾驶的车的手感；已有 Registry ID / NBT / SavedData；主通道（本卡无网络包）；寻路（GV-2）、炮塔蓝图（GV-3）

## 1 目标与玩家可见结果
蓝图里放一个 `ground_ai_core`（箭头朝车头）的履带车由 AI 驾驶：开到点停准、原地掉头、倒车、陡坡直上直下、侧倾保护、卡住会倒车偏开再试，三次不行上报；打掉核心 = AI 放手、车刹停。
OP `/radar_ai ground goto <x y z> [速度]` / `stop` / `status` 让最近的这种车开到点 / 停下 / 报状态。玩家自己开的车（没有核心）完全不受影响。

## 2 已证事实（读码 + 闭环台实测）
- 驱动唯一来源：`WheelBlockEntityBase.serverWheelTick` 每 tick 构造 `WheelCommand(controls.brake(), steerCmd, sequencer.gear(), WheelTuning.driveSpeed(kind, rpm), accel, extensionNow(), caster, trackFlags())`（基线 `:157`），物理线程 `VsWheelInducer.applyForces` 只读快照。→ 接入点就在这一处构造，物理线程零改动。
- 履带出力（`WheelVehicleSolver.trackDrive`）= μ·载荷·clamp((目标 − 实际)/`DRIVE_BAND` 1 m/s)：两侧目标都比实际快（慢）1 m/s 以上就都饱和，**差速消失**（台架：10 m/s 打 ±1.5 差速 → 速度掉到 2.5 m/s 后偏航角速度 0）。
- `driveActive` = 有目标速度且**刹车 = 0**：任何 > 0 的刹车（台架 0.003）都让履带不驱动，两侧不出力、车按原速滑（台架 1.00 m/s 滑 2 s）。
- `TrackGearbox.tractive`：e > 1.05（超过本档调速器）力为 0，合力上限 0 → 连发动机制动都没有；原地转向挂 1 档，但差速部分不受封顶（台架 Δ = 3 m/s 能转 1.6 rad/s，那不是发动机给得出的）。
- 地形条带是沿车头的竖直剖面：横坡上接地法线竖直、不侧滑（40° 横坡驻车 8 s 溜 0.2 mm），侧坡极限只由侧翻决定。
- 舰船核心（SH-2）：方块实体只报到 / 注销、不 tick；地面核心要 tick 跑驾驶员 → 用顶层 `BlockEntityTicker` 单例（tick 路径无 lambda）。

## 3 设计（已实现）
### L0 驱动覆盖（`vehicle/wheel/GroundDriveOverride`，纯 Java 不可变 record）
- 字段：左 / 右目标地速 m/s、刹车、核心车头（船体系）、写入时质心（船坞坐标）、写入 gameTime、`parking`。存在 `VsWheelInducer.groundDrive`（transient volatile，主线程写主线程读，物理线程不读），经 `VsPhysics.groundDrive(ship, o)` 写。
- `command(o, gameTime, kind, anchorShip, forwardShip, brake, steer, deployed, rpm, accel, extension, caster, track)`：没有 / 过期（> 2 tick 或时间倒退）/ 非履带（标准车轮 / 汽车轮胎 / 起落架）→ **原式逐字段**（用户 10-29：AI 只操纵本模组的履带）；新鲜：履带按挂点在质心哪侧取左 / 右速度（反装取反），刹车用 AI 的；横装（与车头夹角余弦 < 0.7）只刹不驱动。损伤标志照常进 `WheelCommand`（断 / 甩掉 / 主动轮坏不驱动不刹）。自动档仍由 `TrackGearbox` 定。
- `parking`（核心被拆）：刹死不驱动，直到这艘船收到 Create 转速或红石（玩家接手 → 原逻辑）。不进存档：读档后不再驻车（见第 7 段）。
- `WheelBlockEntityBase` 只改那一处构造：`GroundDriveOverride.command(ind.groundDrive(), gameTime, kind, anchorShip, forward, controls.brake(), steerCmd, sequencer.gear(), rpm, accel, extensionNow(), caster, trackFlags())`。
### 核心方块（`ai/ground/core/*`，新 id `radaraddon:ground_ai_core`）
- `GroundCoreBlock`（水平 FACING = 车头）+ `GroundCoreBlockEntity`（报到 `GroundCores`；服务端经 `GroundCoreTicker` 单例每 tick 调 `GroundPilots.coreTick`；`setRemoved` 非卸载 → `coreBroken` 驻车，卸载 → 只忘掉驾驶员）+ `GroundCoreRegistry`（自有 DeferredRegister，舰队标签页）。无 NBT。资源：方块状态（4 朝向）、orientable 模型、3 张 16×16 贴图（舰船核心明暗染橄榄绿 + 侧面履带齿）、物品模型、掉落表、中英文名与提示。
### L1 驾驶（`ai/ground/*`，纯 Java：`GroundState / GroundDriveIntent / GroundDriveOutput / GroundModel / GroundDriver`；游戏胶水：`GroundPilots / GroundPilot / GroundCommands`）
- `GroundPilots.coreTick`（主线程 20 Hz，一船多核心只跑一次）：读 `VsWheelInducer.lastState()`（物理线程上一步的刚体状态，只读）→ `GroundState.of` → `GroundDriver.step(state, intent, 意图年龄, 0.05)` → 写覆盖；意图 = 上层 `post(shipId, intent, gameTime)`（心跳），没有 / > 2 s → 驾驶员刹车。
- `GroundDriver`：停车点按 √(2·0.2·满刹减速·距离) 连续减速、剩余距离 ≤ 刹车距离 + 0.1 s 时刹死驻车，近处（4 m）点在身后 → 倒一点修正；航向误差 > 45° 原地转向（Δ ≤ 1 档最高车速，按剩余角度封顶防甩过）；行进中偏航角速度 = 1.6 × 航向误差，夹在 0.85 × 模型该速度最大值，偏航角速度积分补滑移，两侧差 = 角速度 × 等效轮距 / 2；**两侧均值夹在实际速度 ±0.6**（防差速饱和）；**刹车 < 0.15 当 0、刹车时积分清零**；要减的速度 > 1 m/s 起刹车；俯仰 > 10° 只直上直下（偏航 ≤ 0.12 rad/s）、下坡限速 4 m/s 超了就刹；侧倾 > 0.75 × 侧坡极限 → 车头转向坡的上下方向、限速 2 m/s。
- 卡住三判据：指令 ≥ 0.8 m/s 而实际 < 1/4 持续 2.5 s；原地转不动（< 1/4）3 s；停车点 10 s 没靠近 1 m（原地转向不计）。脱困：反向退 3 m / 2.5 s → 原地偏 ±35°（1、3 次往目标侧，2 次反侧）→ 沿偏开方向走 5 m → 恢复；离目标比卡住时近 4 m 才清零次数；第 4 次 → STUCK（刹死、带卡住位置），换停车点 / 意图或 `GroundPilots.reset` 后再开。
- OP 指令 `/radar_ai ground goto|stop|status`（权限 2，最近 256 m 内的核心车；调试意图自己当心跳源，上层一 `post` 就接管）；无任何刷物品类指令。
### `GroundModel`（PL-007 第 6 段接口，GV-1 拥有）
- 接口：`maxSpeed(gear)`、`maxSpeed()`、`accel()`、`brakeDecel()`、`pivotRate(speed)`、`turnRadius(speed)`、`maxClimbSlopeDeg()`、`maxStepBlocks()`、`maxSideSlopeDeg()`、`fordDepth()`、`length/width/height()`、`stopDistance(v)`、字段 `effTrack / tipSlopeDeg / tipLatG / accel10`。
- 辨识：`python tools/ai/test_ground_ai.py --identify`（打印）/ `--write`（改写 `GroundModel.T72` 的 GENERATED 段）；测试门检查表与重新辨识一致（相对 3%）。代表性坦克 = 重型履带两侧各 7 格、车宽 4 格（轮距 3 m）、按方块累加质量 / 质心 / 惯量（履带层 1 t/格、甲板层 0.35 t/格、炮塔 6 格 × 0.7 t = 42 t）、20 hp/t（`WheelAccel` 默认 2）。GV-3 换真蓝图后改 `GroundBench.Tank` 的方块表重跑 `--write`。
### 闭环台（`tools/ai/ground/GroundBench.java` + `tools/ai/test_ground_ai.py`）
- 真实 `WheelVehicleSolver` + `WheelGround`（`TrackPose` 接地外形、宽度采样、端轮越障）+ `GroundDriveOverride.command`（与方块实体同一函数）；6 自由度刚体（同 test_track_sim），车体碰撞点沿 ±x / ±z / 上最近方向推出（墙面 10 倍刚度）；体素 + 坡面合成地形、水阻近似；物理 60 Hz、AI 20 Hz、车轮用上一拍 AI 的覆盖（最坏一拍延迟）。GV-2 替身 = 沿折线纯追踪（前视 6 m），离终点 12 m 内给停车点意图。
- 明确不做：寻路（GV-2）、炮塔 / 蓝图（GV-3）、感知战术（GV-4）、战役接入（GV-5）；车轮 / 轮胎载具（AI 只操纵履带，用户 10-29 定）；水的浮力 / 进水。

## 4 验收（不许删改；要改先在卡上申请）
1. `python tools/ai/test_ground_ai.py` 全过：≥ 12 个场景到点误差 ≤ 0.5 m、过冲 ≤ 0.5 m、用时 ≤ 限值、翻车 0、卡住率 0；2 格墙上报 STUCK 且刹停；心跳丢失 3.5 s 内停住；窄门 / 拐角车体不碰墙。
2. 无覆盖 / 覆盖过期 / 起落架类 / 驻车遇玩家输入：`WheelCommand` 与原式逐字段相同（20 万组随机）；履带损伤标志照常；变异检查：改坏驾驶员或覆盖的关键一处，对应门必须失败（含"车轮不读覆盖"= 改前代码 → 到点门失败）。
3. `GroundModel.T72` 与重新辨识一致；辨识门（极速、原地转向、刹车、1 格台阶不熄火、2 格上不去、26.6° 楼梯坡）。
4. 主线程一车一拍 ≤ 0.15 ms（微基准）；物理线程不读覆盖（静态）。
5. 全部车轮类仿真与资源检查不回归；全源码 javac 与基线逐文件相同，改动 / 新文件 0 错。
6. 游戏内（交整合卡）：见第 6 段"游戏验收步骤"。

## 5 自检
- [x] 已推送，提交号：见第 6 段末
- [x] 编译：全源码 javac（JDK 17）基线 1107 错 = 本分支 1107 错，逐文件清单 `diff` 为空；改动 / 新文件 0 错；在两个新文件里故意塞错（找不到方法 / 类型不符）能被报出 → 这些文件确实按真实 Forge / MC / VS / Create 类型做了检查
- [x] 测试：见第 6 段表
- [x] 回归测试在旧代码上失败：变异"车轮不读覆盖（= 改前的 WheelBlockEntityBase）"→ flat / behind 到点门失败
- [x] 无吞异常；新增静态状态（`GroundPilots.PILOTS`、`GroundCores.SPOTS`）在 `ServerStoppedEvent` 清空，600 tick 没跑的驾驶员丢掉
- [x] 注册 ID：只加 `ground_ai_core`（方块 / 物品 / 方块实体），自有 DeferredRegister；无新 NBT 键、无协议改动
- [x] 顶层类 / tick 路径无 lambda / 无 enum switch；FakeLevel 先 `VsPhysics.isLiveLevel`；VS 只经 `VsPhysics`
- [x] 与整合线冲突：本分支基于整合线最新提交，无冲突

## 6 结果
**修改申请（执行者 10-29）**：`test_emals_assets.py` R4 一条按字面匹配 `WheelCommand` 构造串（TR-4 也改过同一条），构造挪进 `GroundDriveOverride.command` 后同步改成匹配新调用串（`caster` 原样传入，语义不变；无覆盖时逐字段同原式由本卡基线门保证）。

**GroundModel.T72（代表性坦克：重型履带两侧各 7 格、车宽 4 格、42 t、20 hp/t；`--write` 生成）**

| 量 | 值 | 怎么测的（`GroundBench.identify*`） |
|---|---|---|
| 各档最高车速 m/s | 1.49 / 2.37 / 3.75 / 5.95 / 9.42 / 14.93（平地实测极速 15.68，调速器到 1.05） | 平地给 20 m/s 目标跑 60 s；档速 = `TrackGearbox.gearTop` |
| 加速度 | 0→5 m/s 平均 2.07 m/s²；0→10 m/s 1.49 m/s²（6.7 s） | 同上 |
| 满刹减速度 | 7.79 m/s²（10 m/s 起 6.4 m，抱死滑行） | 保速到 10 m/s 后满刹 |
| 原地转向 | 0.597 rad/s（34°/s；Δ = 1 档最高车速 1.49 m/s，不离地、中心不漂） | 两侧 ±Δ 4 s 后稳态 |
| 行进最大偏航角速度 rad/s @ 0/2/4/6/8/10/12/14 m/s | 0.597 / 0.988 / 0.903 / 0.816 / 0.612 / 0.490 / 0.266 / 0.185 | 保速 + 差速 14 档，取"保住 ≥ 90% 速度、侧倾 ≤ 8°、不离地"的最大值，再夹 0.8 × 甩尾横向加速度（6.12 m/s²）/ v |
| 最小转弯半径 m（同上速度） | 0 / 2.0 / 4.4 / 7.4 / 13.1 / 20.4 / 45.0 / 75.8 | v / 上一行 |
| 等效轮距 | 8.09 m（几何 3 m；小差速线性区 偏航角速度 = 2Δ / 8.09） | 差速 ≤ 10% 的中位数 |
| 直上坡 | 规划值 26.6°（= 26.6° 楼梯坡能上、45° 楼梯坡上不去）；光滑坡 38°（坡上最低速 ≥ 0.5 m/s；42° 最低 0.06、44° 先溜后上） | 静止起步 6 m/s；楼梯每 run 格升 1 |
| 台阶 | 1.0 格（不熄火）；1.25 格顶 1.6 s、1.5 格顶 2.9 s 磨上去（不算）；1.75 / 2 格上不去 | 静止起步 3 m/s，顶住 < 0.3 m/s 的最长时间 ≤ 1 s |
| 侧坡极限 | 规划 38°（= min(实测驻车不溜且沿坡横移 ≤ 1 m/10 m 的 40°, 0.75 × 静态侧翻角)）；45° 横移 1.03 m/10 m | 横坡上刹车驻车 8 s + 沿坡 4 m/s 走 15 s |
| 侧翻边界 | 静态侧翻角 50.7°（atan((轮距/2 + 履带半宽)/质心高 1.43 m)）；侧翻横向加速度 1.22 g；行进中甩尾极限 6.1 m/s² 先于侧翻 | 几何 + 转向辨识 |
| 涉水深度 | 1.0 m（规则值：台架只验 1 m 深水能过，浮力 / 进水不建模） | `ford` 场景 |
| 外形 / 质量 | 7.0 × 4.0 × 3.5 m（炮塔顶离地）、42 000 kg | 方块表 |

**测试（本分支最终提交）**

| 验收 | 证据 | 状态 |
|---|---|---|
| 1 | `test_ground_ai.py` 189 门全过：23 个场景（平地 / 身后 / 倒车 / 斜向 / 14 m/s 急停 / 25° 上坡 / 25° 下坡 / 1 格台阶 / 2 格墙 / 15° 横坡 / 沟 / 坑 / 树桩 / 拐角 / 窄门 / 涉水 / 颠簸 / 坡上掉头 / 起步转向 / 蛇形 / 巷道掉头 / 心跳丢失）；该到点的 21 个：误差 0.00–0.18 m（门 0.5）、过冲 ≤ 0.07 m、翻车 0、卡住率 0；树桩 1 次脱困后到点；2 格墙脱困 3 次后 STUCK 并刹停；心跳停更 3.07 s 停住（2 s 超时 + 刹停）；窄门 / 拐角 / 巷道掉头车体 0 碰墙；25° 下坡 2 s 后 ≤ 4.9 m/s | 仿真过 |
| 2 | 基线 20 万组：无覆盖 / 过期 / 非履带（车轮 / 轮胎 / 起落架）/ 驻车遇玩家输入 与原式逐字段相同（diff 0 / 0 / 0 / 0）；损伤标志照常 100%；左右侧 100%；13 个变异全部被抓（含"车轮不读覆盖"= 改前代码 → flat / behind 到不了） | 仿真过 |
| 3 | 表与重新辨识一致；辨识门全过 | 仿真过 |
| 4 | 微基准 378 ns / 车 / 拍（驾驶员 + GroundState + 写覆盖 + 14 格覆盖构造；原来 14 次构造 188 ns）= 0.0004 ms，预算 0.15 ms 的 0.25%；游戏里另有 1 次查船 + 取车轮控制器（每个车轮方块本来每 tick 都做），`/radar_ai ground status` 显示实测平均。物理线程不读覆盖（静态门：`applyForces` 里无 `groundDrive`） | 仿真 + 静态过 |
| 5 | 车轮类仿真与资源检查见下行；全源码 javac：基线 1107 错 = 本分支 1107 错，逐文件 `diff` 为空（全是 TAOV / ControlCraft / CC / 语音 / Polymorph 等本机没有的库），改动 / 新文件 0 错 | 编译过 |
| 6 | 见下"游戏验收步骤" | **运行待验** |

其他回归：`test_emals_assets` 73、`test_track_assets` 187、`test_car_tire_assets` 82、`test_arrest_assets` 95、`test_landing_gear_hud`、`test_ship_ai` 152、`test_landing_gear_assets` 206 全过；车轮类仿真：履带 440、VS 车轮 116、起落架 302、轮胎 350、甲板两体 40、弹射 217、拦阻 114 全过（求解器未改）。`test_naval_gun_reset` N4 在基线上同样失败（它引用的 `5aea2d02` 不在本克隆里），与本卡无关。

**无效尝试（已撤）**：近处速度上限 1.2 + 0.3·距离（速度突降 → 刹车 → 丢转向 → 蛇形终点过冲 2 m）；停车规划用 0.35 × 满刹减速（要靠刹车）；"错过半径" 1 m（擦着 0.68 m 就算到）；离卡住点 8 m 就清零脱困次数（回头再顶同一面墙，无限循环）；刹车没有下限（0.003 的刹车让车 1 m/s 一直滑）；只按"点在车身后就掉头"不限 Δ（台架上原地 1.6 rad/s，发动机给不出）。

**游戏验收步骤（双端同 jar，全退再进；OP）**
1. 创造模式舰队标签页拿"地面 AI 核心"，放置时箭头朝车头；蓝图式坦克（两侧履带同朝向，核心与履带同向）组装成 VS 船。
2. 站在车旁 `/radar_ai ground status`：显示"船… NO_HEARTBEAT … 主线程 x ms/拍"（没意图 = 刹住不动）；平均耗时应 ≤ 0.15 ms。
3. `/radar_ai ground goto <前方 40 格的坐标>`：车加速（HUD 档位升档）、到点前减速、停在点上（status 显示 ARRIVED、距停车点 < 0.5 m）。
4. `goto <车身后 20 格>`：原地掉头后开过去；`goto <身后 15 格> -3`：倒车开过去。
5. 开向 1 格台阶、25° 坡（上 / 下）、横坡：能上能下、不打横、不翻；下坡车速 ≤ 约 5 m/s。
6. 开向 2 格墙：顶住 → 倒车 → 偏开 → 再试，3 次后 status 显示 STUCK + 卡住坐标，车刹停。
7. 行驶中拆掉核心：日志 `[GroundAI] core removed on ship … parked`，车刹停；给它接上 Create 转速（或红石刹车）后回到原有手感。
8. 同时开一辆没有核心的玩家坦克：手感与改前完全一样。
9. 用穿甲弹打断一侧履带后 `goto`：断的那侧不驱动（TR-4 原样），车会偏 / 原地打转，几次脱困后 STUCK（GV-4 处理受损战术）。

提交：见最终回复（`feat/gv1-drive`）。

## 7 风险与未知
- 全部游戏内表现未验（未部署）：`VsWheelInducer.lastState()` 在游戏里由物理线程每步写，主线程读的是上一步；VS 冻结（static）的船不施力 → 驾驶员在有速度指令时 `VsPhysics.wake`。
- 驻车（核心被拆）不进存档：读档后车回到原逻辑（没有 Create / 红石 = 自由滚动，平地会停、坡上会溜）。GV-5 战役接入时决定残骸是否转静态。
- 模型表是代表性坦克（台架方块质量），不是 GV-3 的真蓝图：换蓝图后重辨识。求解器横坡不侧滑、`MU = 1` → 光滑坡能爬 38°，规划取楼梯坡 26.6°（MC 地形是台阶）。
- 涉水深度是规则值（台架只验 1 m 深水能过，浮力 / 进水不建模）。
- 履带求解器的差速不受发动机功率封顶：驾驶员自己把原地转向限在 1 档；GV-2 / GV-4 若直接写覆盖（不经驾驶员）要守同样的限。

## 8 审查结论
（待审）
