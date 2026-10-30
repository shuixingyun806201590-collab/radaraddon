# GV-2 地面 AI 坦克寻路：全局 HPA* + 局部 DWA + 编队 + 卡住反馈（替身闭环）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审 / 游戏待验（替身 41 场景 + 9 变异 + 确定性全过；`GroundTerrainLevel` 未编译）
- 来源：策划卡 [PL-007](../plans/PL-007-ground-ai-tank-20261029.md) §5 GV-2 行 + §6 接口；用户 10-29：「不需要你建模车轮和履带之类的，我们 mod 有 agent 制作了履带」→ 替身里的 `SimTank` 只是 PL-007 写明的"先用运动学履带模型闭环"的离线替身，不是车辆建模、不进游戏
- 执行：Claude Fable 5.1 / 最高（本会话）；允许替代：无
- 准入：能推送 GitHub；本机无 Minecraft/Forge 依赖 → 寻路包用 `javac --release 17` 独立编译（它不引用 MC 类型），游戏侧 `GroundTerrainLevel` 只做了读码核对
- 审查：Claude Opus 5.5 / 高；不是执行会话；专责验收：无
- 基线：`origin/integrate-20261014@b75e0cf4`｜分支名：`feat/gv2-nav`（只推这个分支，不合、不进 main、不开 PR）
- 部署：本卡不部署（无游戏 jar 改动需要部署；GV-1 接上后一起构建）
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无命中；经验 [履带](../../../工作经验/lessons/tracks.md)、[AI 地形票](../../../工作经验/lessons/ai-terrain-tickets.md)（只读已加载区块、不发票）
- 不许碰：GV-1 的驱动/核心文件（`feat/gv1-drive`）、GV-3 炮塔/蓝图文件、Registry ID / NBT / SavedData、主通道协议（本卡无网络包）

## 1 目标与玩家可见结果
战役敌方履带坦克（约 7×3.5 m）从 A 开到 B：绕开悬崖、过陡坡、超过可爬台阶、深水、岩浆、树、玻璃、栅栏、墙，顺坡上下、不横切陡坡，偏好道路和开阔地，未加载区块按不可通行；路线平滑可执行（可原地转、高速有转弯半径、离障余量、坡顶坡脚减速）；局部层 8 s 轨迹采样避让船体、玩家、实体、友车（位置预约）；2–4 车编队开阔地楔形/横队、窄路桥林列队、车距 12–20 m 不互撞；地形改变增量失效；全部车辆每 tick ≤ 1 ms（计数预算 + 可选 `nanosPerTick`）；GV-1 报"卡住"→ 带过期的惩罚墙 + 重规划。本卡只交付纯规则代码 + 离线替身，玩家可见结果要等 GV-1/GV-4 接入。

## 2 已证事实
- PL-007 §6：`GroundTerrain`、`GroundDriveIntent` 由 GV-2 拥有；车辆能力只从 `GroundModel`（GV-1 拥有，`feat/gv1-drive`）读；本分支放临时版 `ai/ground/GroundModel.java`（31° 爬坡、1 格台阶、20° 横坡、1 格涉水、7×3.5×2.6 m、横向加速度 2.5），头部 TODO 标明合并时以 GV-1 为准；新增字段/签名已登记到 PL-007 §6「GV-2 登记」。
- 仓库无 `libs/`，MC 类型不可编译 → 寻路包设计为零 MC 引用（`tools/ai/test_ground_nav.py` 第 4 项源码约束检查）。
- 项目防回归约束：tick 路径数据类型用顶层类、无 lambda/内部类 → 寻路包全部顶层类，脚本检查。

## 3 设计（定死）
### 3.1 包与类（`src/main/java/com/yourname/radaraddon/ai/ground/nav/`，全部顶层类）
| 类 | 职责 |
|---|---|
| `GroundTerrain` / `GroundCell` | 地形接口 `height/cellClass/waterDepth/version`；类别 UNKNOWN OPEN ROAD SOFT WATER TREE SOLID LAVA |
| `GroundNavRules` | 车辆规则：净空需求 `halfWidth+margin(0.75)+0.5`、坡度规则（顺坡 ≤ tanClimb−0.05、横坡 ≤ tanSide−0.05）、台阶、涉水、类别代价（路 0.7/开阔 1/软 1.3/浅水 1.6）、上坡 2u²、下坡 0.5、横坡 1.5c²、近障 0.6、路缘 1.15 |
| `GroundNavMap` / `GroundNavChunk` | 16×16 块缓存三层惰性构建：原始（高度/类别/水深）→ 派生（±2 窗梯度 tan×64、chamfer 3-4 净空、阻塞=硬类/深水/悬崖/过陡/未知）→ 图（边界入口、连通分量、块内直线代价估计）；版本检查与 `invalidate`、惩罚盘/墙（`penalizeWall`、`penaltyAlong`）、软 LRU 上限（默认 3000 块，最近 2 tick 用过的不淘汰） |
| `GroundNavSearch` / `GroundNavSmoother` / `GroundRoute` | PREP→ABSTRACT→FINE→PULL 分 tick 搜索：抽象 A*（入口图，欧氏×1.25）定走廊（抽象路径块 + 1–2 环），细 A*（8 连通，octile×0.85×1.02，真实边代价含惩罚）限走廊内，PARTIAL 时走廊加宽一次重搜；平滑：倍增+二分绳拉（代价感知）、V 形捷径（坡上按 15–55° 顶角）、按 `turnRadius` 倒角、坡度/坡变/窄处限速、刹车/加速剖面 |
| `GroundRouteFollower` | 路线投影、前瞻点、限速（刹车视界内最小限速）、到达判定、脱线/路线被堵/无进展标志 |
| `GroundLocal` | DWA 局部层：34 条候选（3 追踪、7 偏航×4 速、3 倒车）× 20 步 × 0.4 s；静态检查（中心净空、拐角精确净空 `map.cornerClear` ≥ 0.3 m（3×3 格内到阻塞格面的真实距离，双线性 chamfer 场在凸角高估半格）、超覆盖坡度规则、逃逸放宽"只许变好"）、动态检查（友车预约位姿定向盒 SAT、其它圆 + 随时间增长余量、已接触者只禁靠近）；评分 = 进展 − 侧偏 − 航向误差 − 速度差 + 净空 − 地形/惩罚 − 最大侧偏 − 优先车走廊 − 回不去路线（`wRejoin`）− 倒车/停车/转向/截断；无候选→原地转或 urgent stop；等待 60 tick 后倒车免罚、停车罚 ×10 |
| `GroundReservations` / `GroundContact` | 每车发布所选轨迹样本（24 × dt）与路线前方 12 点走廊；联系人结构（种类、优先级、速度、盒尺寸） |
| `GroundNavPilot` | 单车状态机 IDLE/PLANNING/FOLLOWING/SEEKING/ARRIVED/FAILED：20 tick 后先发 120 m 临时路线；部分路线末端续规划 ≤3 次；堵住 20 tick → 失效+惩罚盘+重规划，连续 3 次失败；卡住（GV-1 `driverStuck` 或 8 s 无进展）→ 航向前 1.5 m 横向惩罚墙（半长 8×3ᵏ、≤96 m，代价 40+1.5·半长，600 tick 过期，两次卡点 <40 m 时沿连线定向）→ 只倒车逃逸直到能原地转（20–80 tick）→ 重规划；1200 tick 内 5 次卡住 FAILED；让路时不计无进展 |
| `GroundPlatoon` | 领车路线上取站位：展开度 λ∈{1,.75,.5,.35,0} 由路线前方 100 m 横向净空探针决定（5 s 一次，起步折叠），楔形（后退 8、横 12）/列队（15 m）、λ 平滑；跟随者 `seek` 站位（自查通行、2×侧偏后方并入、站位不可行时向路线吸附）、落后 25/50 m 时建议领车限速 |
| `GroundNavBudget` | 全服每 tick 计数预算：地形列 1024、构建 12 单位（派生 2、图 1、Dijkstra 行 3）、扩展 2000（抽象一次计 4）、局部样本 3000；可选 `nanosPerTick` 墙钟上限（单位之间检查） |
| `GroundDriveIntent` / `GroundNavState` / `GroundNavStatus` / `GroundNavMath` / `GroundNavHeap` / `GroundNavNodes` / `GroundNavProjection` | 意图（STOP/DRIVE/PIVOT，速度、曲率、航向、停车点）、GV-1 反馈、状态码、几何/堆/节点表 |
| `ai/ground/GroundTerrainLevel.java`（游戏侧，**未编译**） | `ServerLevel` 上只读已加载区块（`getChunkNow`，不发票），`MOTION_BLOCKING_NO_LEAVES` 高度、水深、原木→TREE、2.6 m 车高内悬垂/树叶→SOLID、栅栏/墙/门/玻璃板→SOLID、道路/软地方块表；`of(level)` 先 `VS2ReflectionHelper.isLiveMinecraftLevel`；`onBlockChanged(x,z)` 升版本 |

### 3.2 数据流与 tick
服务端主线程，每 tick：GV-4/5 调 `budget.beginTick()` 一次 → 对每辆车 `pilot.tick(state, contacts, n, budget)` → 返回 `GroundDriveIntent` 给 GV-1 `GroundDriver`。搜索按阶段分 tick 推进（每 tick 最多 2000 扩展 / 12 构建），局部层每车隔 tick 决策（相位按 id 错开；停车时每 tick）。编队：先 `platoon.update(...)`（给跟随者 `seek`、给领车 `suggestedCap`），再各车 `tick`。客户端无代码。

### 3.3 算法选择与被否决的方案
- **分层**：HPA* 风格（块入口图 + 走廊内细搜）而非全图 A*：大图（1024×1024 `large_map`）首规划 147 tick 内出路线、内存 6.6 MB；否决"全图 JPS"（需要整图预构建，与未加载区块=未知冲突）。
- **抽象层代价**：块内直线采样估计 + 连通分量（免 Dijkstra），`exactIntra` 可选；否决"每块 12 次 Dijkstra 建图"（每块 ~1 ms，起步卡顿）。
- **惩罚**：墙而非盘（车在盘内梯度无用）；抽象层沿入口连线采样惩罚（否则块内墙对走廊不可见，见第 7 段无效试法）。
- **平滑**：绳拉 O(n log n)（倍增+二分）、代价感知（不把路拉进软地/惩罚）、V 形捷径解决坡上细搜锯齿；否决"纯几何绳拉"（横切陡坡、穿惩罚墙）。
- **局部层**：DWA 常曲率+追踪两段式而非 MPC/格点规划（预算 ≤1 ms/tick 全车）；拐角用插值净空而非多边形扫掠；联系人位姿按步预计算一次。
- **编队**：领车路线上取站位 + 跟随者 seek（自查通行）而非刚性偏移；λ 由前方净空探针定；否决"跟随者复制领车路线"（桥头同时到达互堵）。

### 3.4 复杂度与预算（替身实测，见 `docs/ai/assets/ground_nav/metrics.md`）
- 块构建：派生 ~30 µs、图 12–18 µs（4.4 入口均值）；惰性，预算 12 单位/tick。
- 搜索：扩展预算 2000/tick；`eight_vehicles`/`large_map` 实测 expandMax 2000–2003（抽象一次 4 单位的越界）；平滑绳拉按每 2 m 1 单位预先检查最坏代价（直线 + 10 次 V 试探）。
- 局部：3000 样本/tick；8 车同图 localAvg ≈ 2200、localMax ≈ 3450（单次决策不可中断，越界 ≤ 一次决策）。
- 墙钟（本机，全车合计/tick）：单车场景 p50 0.07–0.15 ms、p99 0.4–2.2 ms；编队 4 车 p50 0.22–0.28 ms；8 车 p50 0.63 ms、mean ≈ 0.75 ms、p99 2.2 ms（含 GC/JIT 停顿；游戏内用 `nanosPerTick=1 ms` 在单位之间截断，最坏 ≈ 1 ms + 一次决策 ≈ 0.2 ms）。
- 内存：块 ≈ 2.5 KB；320×320 场景 154–513 块 0.4–1.3 MB；`memory_cap`（上限 1000 块）有淘汰且不抖动（641 块驻留）；`large_map` 2564 块 6.7 MB（上限 3000）。

### 3.5 存档/网络
无。不改 Registry ID、NBT、SavedData、通道协议。

### 3.6 明确不做
车辆物理/履带建模（GV-1 的履带 agent 已做）、炮塔/蓝图（GV-3）、目标选择与任务层（GV-4/5）、回放查看器（GV-6，本卡只给 JSON + 格式文档）、游戏内接线。

## 4 验收（不许删改；要改先在卡上申请）
1. `python tools/ai/test_ground_nav.py` 全 PASS：编译（`javac --release 17 -Xlint:all` 无警告）、源码约束（无 MC/Forge/VS 导入、无 lambda/方法引用/匿名内部类、每文件一个顶层类）、41 个场景门全 PASS（到达、碰撞 0、台阶/坡停 0、横坡违规 0、深水 0、未知 0、最小离障 ≥ 0.25 m、路程/参考 ≤ 场景上限、编队中位/折叠/重展、道路占比、坡顶限速、首规划 tick）。
2. 9 个变异各自至少使一个场景 FAIL（margin0 / nocorner / noside / step3 / unknownok / nopredict / fordinf / noinvalidate / nogradecap）—— 回归测试"在旧代码（去掉规则）上失败"的证明。
3. 确定性：同一场景两次运行回放字节一致。
4. 预算：全场景 p50 ≤ 1 ms/tick、p99 ≤ 3.5 ms（本机）；`eight_vehicles`/`large_map` expandMax ≤ 2200、terrainMax ≤ 1024。
5. 回放：`docs/ai/assets/ground_nav/replays/` 有 `hills_gentle`、`platoon_bridge` 样例，格式按 `replay-format.md`。
6. 游戏内检查项（交 GV-1/GV-4 整合卡）：`GroundTerrainLevel` 编译；坦克在真实地形 A→B 不下水不撞墙；8 车 `/spark` 或 tick 计时 ≤ 1 ms。

## 5 自检
- [x] 已推送：`origin/feat/gv2-nav`，代码提交 `8106ff01`（本卡补记提交号的文档提交在其后）
- [x] 编译通过：`javac --release 17 -encoding UTF-8 -proc:none -Xlint:all -d … ai/ground/GroundModel.java ai/ground/nav/*.java tools/ai/ground_nav/*.java` → 无输出、rc=0（脚本第 2 项）
- [x] 相关测试全跑：`python tools/ai/test_ground_nav.py` → 见第 6 段
- [x] 回归测试在旧代码上失败：9 个变异（脚本第 2 节输出见第 6 段）
- [x] 无吞异常；无静态状态（`GroundNavMap`/`GroundReservations` 每世界一份，由 GV-4/5 持有）
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 与整合线冲突文件：无（全部新文件 + PL-007 一段、交接/索引各一行）
- [x] 没有违反技术卡不变量（无命中）

## 6 结果
- 推送：`origin/feat/gv2-nav` @ `8106ff01`（基线 `integrate-20261014@b75e0cf4`，未合并、未开 PR、未部署）。
- 替身通过：`python tools/ai/test_ground_nav.py` → **pass=60 fail=0**（41 场景门、9 变异、确定性、预算、编译、源码约束；指标表 `metrics.md`）。变异输出摘录：margin0 → maze 碰撞 1211 / bridge_meeting 卡住 / platoon_bridge 深水 921 / large_map 碰撞 401；nocorner → dynamic_wall 碰撞 409 / platoon_bridge 深水 78；noside → hillside 横坡违规 103；step3 → ledge 台阶停 1413；unknownok → 进未知区；nopredict → player_crossing 车人距 −0.13；fordinf → river_bridge 不到达；noinvalidate → dynamic_wall 碰撞 1529；nogradecap → ridge_climb 坡顶 12 m/s。
- 编译通过：寻路包 + 临时 `GroundModel` + 替身，`-Xlint:all` 无警告。
- **编译待验**：`ai/ground/GroundTerrainLevel.java`（引用 MC/VS 类型，本机无依赖）；接入时先过 javac。
- **运行待验**：游戏内全部（GV-1 未接）。
- 指标摘录（全表 `docs/ai/assets/ground_nav/metrics.md`）：

| 场景 | 到达 | 路程/参考 | 最小离障 m | 首规划 tick | p50 ms |
|---|---|---|---|---|---|
| flat | ✓ | 0.99 | 9.5 | 15 | 0.15 |
| hills_steep | ✓ | 1.01 | 9.5 | 28 | 0.09 |
| hillside（23° 带，横切禁止） | ✓ | 0.96 | 9.5 | 50 | 0.11 |
| cliff_terrace / ledge / stairs | ✓ | 1.00 / 1.00 / 0.99 | 9.5 | 36 / 36 / 89 | 0.10–0.14 |
| river_bridge / river_ford | ✓ | 0.97 / 0.96 | 0.70 / 1.59 | 59 / 77 | 0.11 / 0.14 |
| forest / forest_road（路占比 ≥0.7） | ✓ | 0.95 / 0.97 | 0.61 / 1.65 | 52 / 14 | 0.09 / 0.12 |
| village / maze / narrow_gate / gate_too_narrow | ✓ | 0.99 / 0.97 / 0.99 / 1.00 | 2.5 / 1.4 / 0.72 / 1.8 | 14 / 72 / 15 / 36 | ≤0.14 |
| road_preference（路占比 ≥0.85） | ✓ | 0.97 | 9.5 | 14 | 0.12 |
| unknown_block / unknown_goal（PARTIAL） | ✓ | 0.97 / — | 2.8 / 1.6 | 72 / 56 | 0.12 / 0.10 |
| dynamic_wall / crater_dynamic（重规划） | ✓ | — | 1.8 / 9.5 | 14 / 15 | 0.10 |
| head_on / crossing / bridge_meeting | ✓ | 1.00 / 0.99 / 1.00 | 车距 5.3 / 8.8 / 5.9 | 14 | 0.18–0.21 |
| player_crossing / ship_crossing | ✓ | 1.00 / 1.00 | 9.5 | 14 / 15 | 0.12 / 0.10 |
| platoon_open（楔形，中位 0.73 m）/ bridge（折叠→重展）/ forest_road / village | ✓ | — | 9.5 / 0.37 / 0.72 / 0.51 | 15 | 0.22–0.28 |
| stuck_trap（隐藏陷阱，3 次卡住后绕开） | ✓ | — | 9.5 | 15 | 0.01 |
| large_map（1024², 1.5 km） | ✓ | 0.98 | 0.64 | 147 | 0.11 |
| memory_cap（1000 块上限有淘汰） | ✓ | 0.97 | 9.5 | 126 | 0.08 |
| eight_vehicles（8 车同图） | ✓ | 0.96 | 5.5 | 53 | 0.63 |

## 7 风险与未知
- 游戏侧 `GroundTerrainLevel` 的方块分类表（道路/软地/树）按常见方块写死，未对照整合包真实方块 id；`isLiveMinecraftLevel` 的 VS 反射工具名按仓库现有符号，未编译。
- `PIVOT` 意图在陡横坡上是否翻车由 GV-1 保护（本层只在原地转前查拐角净空，不查坡度）。
- 抽象层只看走廊 1–2 环，远离走廊的道路不会被偏好（`road_preference` 的环路在走廊内）。
- p99 墙钟含 GC/JIT；游戏内须设 `nanosPerTick`。单次局部决策（≈0.2 ms）不可中断。
- 规划余量 `margin 0.75 m` 在开阔林地/村庄不承重（近障代价已让路线离障），只在 maze / bridge_meeting / platoon_bridge / large_map 这类贴墙转弯处承重（去掉就刮墙、下水）；拐角检查在 dynamic_wall / platoon_bridge / platoon_forest_road 承重。变异场景表按此选。
- 无效试法（勿重复）：惩罚圆盘；惩罚只记在块入口格；让路车"靠边"不限制可回归性（桥头横停）；跟随者直奔站位（桥头 25° 抵岸）；追踪前瞻固定 4 m（侧偏大时陡角并线）；`rules.tanSide` 变异不 `refresh()`；2 格台阶做台阶规则测试（被梯度窗先挡）。

## 8 审查结论（审查者填）
