# RD-2 控制区路网实机"看不到路"：规划卡住的根因、可观测性与修复

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审（离线通过；游戏侧对 vanilla 1.20.1 javac 过；Forge 全量编译与运行待验）
- 来源：用户 10-30 实机（0.1.5 单机整合包）"之前做的那个链接节点的路呢"；主会话从 latest.log 提取的证据（见第 2 段）
- 执行：Claude（本执行会话）；允许替代：无
- 准入：能推送 GitHub；本机无 Forge 依赖 → 纯核心 javac + 离线测试；游戏侧类对下载的 vanilla 1.20.1 服务端 jar（Mojang 名，与 `mappings channel: 'official'` 一致）javac 并注入错误验证编到；整包 `reobfJar --offline` 交 Grok
- 审查：主会话 Claude / 高（线程、计时、存档、主线程开销）；专责验收：无
- 基线：`integrate-20261014@a71bf0d5`｜分支 `feat/rd2-roads-ingame`
- 部署：本卡不部署、不合线、不开 PR；合入整合线后由 Grok 4.6 构建部署
- 相关技术卡 / 经验：已查技术卡索引，无路网技术卡；读了 [路网](../../../工作经验/lessons/campaign-roads.md)、[区块](../../../工作经验/lessons/chunk-holder-scans.md)、[地形票](../../../工作经验/lessons/ai-terrain-tickets.md)
- 不许碰：`CampaignRoadData` / `RoadSerial` 格式、`CampaignSavedData`、Registry ID、主通道、`ai/ground/*`；不加载区块、不加票

## 1 目标与玩家可见结果
真实尺寸控制区的路网规划在有依据的预算内完成、不拖慢主线程；`/campaign roads status` 能看出规划在不在走、走到哪、还要多久、是否卡住；`/campaign roads nearest` 告诉玩家最近的已规划 / 已建路段在哪个方向多远，区分"规划没完"和"路不在这附近"。

## 2 已证事实（文件:行号 / 实测）
**实机日志（主会话提取）**：17:19:54 世界加载；17:20:10.001 `Campaign roads: planning zone 0 (4 vertices, worker thread, vertex set changed)`；到 17:23:02 无 `planned` / `planning failed`，其它区没开始。同时段 `Campaign tick 1400 ms`、`Can't keep up! 2055ms`。
- "worker thread" ⇒ `AmmoVanillaHeightCapture.tryCapture` 成功、走的是 vanilla 噪声后台线程（`CampaignRoads.start`），**排除"不支持→慢路径"**。
- 只有一行"planning"、没有"planned" ⇒ 一个区都没规划完 ⇒ **不是"路不在玩家附近"**（那需要先有 planned）。施工限速 160 格/拍只在规划完成之后才相关。
- 一次一个区（`CampaignRoads.tick` 中 `job != null` 时不排新区）是结果而不是原因：其它区排在一个要跑几分钟到一小时的任务后面。

**一针的真实成本（新测）**：`python tools/ai/road_column_bench.py` 下载 1.20.1 服务端 jar + Mojang 映射，用 ForgeAutoRenamingTool 映射后单线程测（本机 4 核容器，无负载）：
| 调用 | ms/柱（3 轮） |
|---|---|
| `getBaseHeight(WORLD_SURFACE_WG)` | 2.17–2.45 |
| `getBaseHeight(OCEAN_FLOOR_WG)` | 1.98–2.39 |
| `getBaseColumn` + 扫两个高度 | 2.30–2.51 |
RD-1 一针 = floor + surface 两次 getBaseHeight ≈ 4.5 ms（`RoadHeights.at` 旧码 + `CampaignRoadNoise.floor/surface`），RD-1 卡估 0.1–0.5 ms（第 6、7 段）——**低估 9–45 倍**。`ColumnEq`：一次 getBaseColumn 扫出的两个高度与两次 getBaseHeight 在 1500 个区内柱上 **0 差异**。

**真实全区尺度的柱数（新测）**：`RoadZoneScene`（离线、程序化地形）按 `CampaignRuntime.initialize`:84 / `pickSite`:200 / `CampaignRoads.vertices` 复刻几何：12 边形半径 6200–7800、中心 (±10000, ±10000)、节点距中心 1800–4000 且互距 ≥2200、区入口在离出生点最近的边上内缩 48、出生点排除圈 3000；地形有海湾、河、山脊。RD-1 代码对 12 个区（3 种子 × 4 区）的柱数（每次 getBaseHeight 计 1）：
| 区 | zone0-s1 | zone1-s1 | zone2-s1 | zone3-s1 | zone0-s2 | zone1-s2 | zone2-s2 | zone3-s2 | zone0-s3 | zone1-s3 | zone2-s3 | zone3-s3 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| RD-1 柱数 | 175 508 | 1 491 072 | 241 922 | 1 457 226 | 1 595 474 | 1 727 600 | 1 937 958 | 1 598 816 | 182 558 | 235 662 | 315 508 | 210 880 |
| ×2.25 ms | 6.6 min | 56 min | 9.1 min | 55 min | 60 min | 65 min | 73 min | 60 min | 6.8 min | 8.8 min | 12 min | 7.9 min |
RD-1 日志里还有 `unroutable … after 600001`（5 个区）。⇒ 实机 3 分钟无结果与此一致：**最好的区也要 6–7 分钟，有海湾的区要约 1 小时**；服务器满载时更慢。

**放大器（代码，RD-1 版本）**：
1. `RoadRouter` 粗格（32 格）用 `p.cell`（8）算段长、启发和引道盘坐标 → 坡度看成 4 倍：假悬崖、粗格落空、引道盘位置错。变异 `coarse-as-fine`。
2. 走廊落空 → 细格**全区**无走廊搜索；过水跨度 >96 的最后一次改道也去掉走廊（`RoadPlanner.routeSlice` 旧 `tries < rerouteTries` 条件），8 格网格、60 万扩展上限。变异 `full-grid`。
3. 启发 = 直线 ×1.0（可采纳），而新路每格 ≥1.6 + 噪声 + 坡 → A* 泛洪整个椭圆。变异 `admissible-h`。
4. 一针两柱（floor、surface 各一次 getBaseHeight）。变异 `split-column`。
5. 长水面：找到跨度 >96 的桥 → 把跨过的格禁掉 → 再搜，水体旁边的格又被选中，直到全陆地被泛洪或落空。
- 无吞异常：`CampaignRoadJob.run` catch Throwable 记 error 并置 failed（RD-1 已有），日志里也没有 error ⇒ 线程一直在算，不是死锁 / 吞异常。worker 是否被 `MIN_PRIORITY`（Windows 为 THREAD_PRIORITY_LOWEST）在满载时饿死**未证实**——现在 status 显示 worker CPU 占比，可实机判断。
- 试过、不是根因：禁区格在判定前先采样（改正后全区只省 2 柱）。

## 3 设计（定死）
**纯核心 `campaign/road/`**
- `RoadTerrain.column(x,z)` 默认 {floor, surface}；`RoadHeights` 改为一个作业共享的柱缓存（键 = 精确 x,z；粗格、细格、剖面加密点共用），`blocked` 先判（纯数学），`probes()` = 实际取柱数，`probeNanos()` 计时。
- `RoadRouter`：格长取 `heights.cell()`；`weight(w)`、`limit(n)`、`probeLimit(n)`（按本次搜索新取柱数封顶）、`spanLimit(blocks)`（节点记连续深水长度 `RoadNode.wet`，超过即剪枝）、`ferry(true)`（水面按 1/格计价）、`progress()`。
- `RoadPlanner.routeSlice`：粗格 A*（权重 3、带 spanLimit、探针预算 max(3000, 64×直线粗格数)）→ 走廊 ±2 内细格 A*（权重 2、带 spanLimit）→ 落空一次 ±6 → 再落空或粗格无解：记该对陆块"分离"，按渡口路线（水面便宜、不限跨度）重搜，所有 >96 水面段标 GAP；环路边（MST 之外）找不到短渡就丢、权重 1.6（找最优以便"骑已有路就丢"）。之后同对陆块的边直接走渡口路线 / 环路直接丢。任何细格搜索都不再是全区。每边 4 万柱上限 → unroutable（日志写原因）。渡口 GAP 不进复用掩膜（`RoadGraph.cellMask` 也跳过 GAP）。
- `RoadCenterline`：中心线样本上再做只抬不压的 1:4 包络（样条比折线短时坡可到 0.5，全区场景实测）。
- 变异：`MUT_SPLIT_COLUMN`(9)、`MUT_COARSE_AS_FINE`(10)、`MUT_FULL_GRID`(11，含旧的无走廊 / 无 spanLimit / 旧上限)、`MUT_ADMISSIBLE_H`(12)。
**游戏侧**
- `CampaignRoadNoise.column`：一次 `getBaseColumn`，自顶向下按 `Heightmap.Types.*_WG.isOpaque()` 取两个高度 +1（= getBaseHeight 规则）。
- `CampaignRoadJob`：`progress()`（后台/主线程、边 n/m、阶段 coarse/fine/fine-wide/fine-rerouteN/ferry-*/profile、总进度%、探针数与 ms/针、A* 数、已用 s、worker CPU%（ThreadMXBean）、预计剩余 s、卡住标记）；`watch()`：每分钟一行 INFO 进度；60 s 无探针/扩展 WARN 一次（带 worker 线程状态和栈）；超过 300 s WARN 一次；20 分钟 `timeout()` → failed 分支（日志 + 10 分钟后重试）；worker 不响应中断时再过 30 s 放弃它（ERROR 日志），队列继续。中断后也标 failed（RD-1 中断后会当成功）。
- `CampaignRoads`：tick 每 20 拍调 `watch()`；worker 线程 `NORM_PRIORITY`（原 MIN）；`finishJob` 记 `took … ticks, … s, … probes (… ms/probe)`；`status` 每区加队列状态（规划中 / 待规划 / 节点变了待重规划 / 排队等区 N / 失败后 N s 再试 / 节点不足）。
- `CampaignRoadCommands`：新 `/campaign roads nearest`（OP、玩家）：所有区可用边的中心线（不含引道、渡口缺口）中最近的已规划点和最近的已建点 → 区、边、端点、状态、方位（北 = −Z，8 方位 + 度数）、距离、坐标、kind、已建/待建、区块是否已加载；没有任何规划则明说"不是路不在附近，是规划没出结果"并附 status 首行。
- 工具：`tools/ai/road_column_bench.py` + `road-tests/bench/ColumnBench.java`、`ColumnEq.java`（要联网，不进 road_checks）。
- 存档 / 网络 / 配置：无改动。
- 明确不做：并行多区规划（CPU 争用，一次一区按预算 ≈ 4 区 10–15 分钟）；粗格用 `preliminarySurfaceLevel` 近似高度（可再省 ~40%，精度未测，留后续）；施工逻辑。

## 4 验收（不许删改；要改先在卡上申请）
1. `python tools/ai/road_checks.py` → `PASS`、`production: checks=… failed=0`、`mutations caught: 12/12`；RD-1 的 8 个变异仍各自打破至少一项门。证明：输出末尾。
2. 全区表（`== full-size zones (RD-2) ==`，12 区）：每区规划完成、取柱 ≤ 100 000、均值 ≤ 65 000；无 unroutable；按"路或渡口"全连通；坡 ≤ 0.25；桥跨 ≤ 96；探针计数 = 实际取柱数；规划器自身 CPU ≤ 100 µs/柱（线程 CPU 时间）。
3. 新变异各自在全区门上失败：`split-column`（柱数）、`coarse-as-fine`（桥跨 / unroutable）、`full-grid`（16 万柱未完成）、`admissible-h`（unroutable / 均值）。
4. RD-1 场景门（203 项）全过，复用场景仍只有一座桥（`reuse: … bridges=1/…`）。
5. `test_ground_nav`（含 `road_preference`）与 `test_ground_campaign` 全过；`workspace.py check` 退出码 0。
6. 一针成本有实测出处：`road_column_bench.py` 输出 ms/柱与 `mismatches 0`。
7. 游戏内（交整合测试名单 D1，OP）：
   a. 进档后 ≤100 tick 日志 `planning zone N`；之后每分钟一行 `Campaign roads: zone N planning … 边 a/b 阶段 … 探针 …（x ms/针）… CPU …% 预计还要 … s`；单区 ≤ 5 分钟出现 `zone N planned: … took … s, … probes (… ms/probe)`，否则有 `over its 300 s budget` WARN；无 `made no progress` WARN。
   b. `/campaign roads status` 首行显示上述进度；其它区显示 `[待规划（排队：等区 N 规划完）]`。
   c. `/campaign roads nearest`：规划完成前提示"还没有任何已规划路段……"；完成后给方位、距离、坐标、已建/待建、区块是否加载；飞到给出的坐标，`preview` 出现火焰粒子，≤1 分钟变绿并出现道路。
   d. spark：`CampaignRoads.tick` ≤ 0.5 ms/tick；`radaraddon-campaign-roads` 线程只占一个核。

## 5 自检（交付前逐条勾）
- [x] 已推送 `origin/feat/rd2-roads-ingame`：代码 + 文档 `3c924b04`，本行补号提交见 git log
- [x] 编译：纯核心 + 测试 javac（road_checks 内）通过；游戏侧 4 个改动类对 vanilla 1.20.1（Mojang 名）+ 其库 javac：除 Forge 包缺失外 0 错误，4 处注入错误（`getBlockX`、`getChunkNowX`、`getThreadCpuTimeX`、`watchX`）全被报出 ⇒ 方法体确实编到。**未做 Forge 全量编译**，交 Grok `reobfJar --offline`。
- [x] 相关测试全跑，见第 6 段
- [x] 回归测试在旧行为上失败：4 个 RD-2 变异
- [x] 无吞异常：超时 / 中断走 failed 分支并记日志；卡住 WARN 带栈；新静态状态沿用 RD-1 的 clear()
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 与整合线冲突文件：`git merge-tree --write-tree origin/integrate-20261014 HEAD`（整合线已到 `ac518636`）无冲突
- [x] 不违反不变量：worker 只碰自建生成器，不读 live level、不加载区块；`nearest` 只 `getChunkNow`

## 6 结果（执行者填）
- 做了：第 3 段全部。改动：`road/` RoadTerrain、RoadHeights、RoadRouter、RoadNode、RoadPlanner、RoadParams、RoadGraph、RoadCenterline；游戏侧 CampaignRoadNoise、CampaignRoadJob、CampaignRoads、CampaignRoadCommands；测试 `road-tests/RoadZoneScene.java`、`RoadZoneChecks.java`、`RoadChecks.java`、`bench/*`、`road_column_bench.py`；14 张 `previews/rd1-roads/*.png` 随新规划重画；lesson、测试名单 D1。提交见 git log（分支 `feat/rd2-roads-ingame`）。
- 没做：Forge 全量编译 / `reobfJar`（无依赖，交 Grok）；部署（按要求不部署）；并行多区、粗格近似高度（第 3 段"明确不做"）。
- **编译通过**：纯核心 + 测试（javac）；游戏侧 4 类对 vanilla 1.20.1 javac（见第 5 段）。**离线通过**：见下。**运行待验**：第 4 段第 7 条全部。
- `python tools/ai/road_checks.py` → `production: checks=300 failed=0`、`mutations caught: 12/12`、`PASS`。全区表（RD-2 代码，柱 = 噪声柱；model = 柱 × 2.5 ms；ovh = 规划器自身 CPU/柱）：

| 区 | 顶点 | 对 | 边 | 渡口 | 不可达 | 路长 | 绕行 | 坡 | 最长桥 | 柱 | model s | RD-1 柱 | 倍数 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| zone0-s1 | 5 | 4 | 4 | 0 | 0 | 13575 | 1.06 | 0.25 | 78 | 37 987 | 95 | 175 508 | 4.6× |
| zone1-s1 | 5 | 5 | 4 | 1 | 0 | 17222 | 1.09 | 0.25 | 90 | 80 183 | 200 | 1 491 072 | 19× |
| zone2-s1 | 5 | 4 | 4 | 0 | 0 | 16791 | 1.04 | 0.25 | 79 | 45 436 | 114 | 241 922 | 5.3× |
| zone3-s1 | 5 | 4 | 4 | 1 | 0 | 16361 | 1.16 | 0.25 | 56 | 64 091 | 160 | 1 457 226 | 23× |
| zone0-s2 | 6 | 5 | 5 | 1 | 0 | 19207 | 1.07 | 0.25 | 72 | 61 707 | 154 | 1 595 474 | 26× |
| zone1-s2 | 6 | 6 | 5 | 1 | 0 | 18320 | 1.05 | 0.25 | 46 | 57 371 | 143 | 1 727 600 | 30× |
| zone2-s2 | 6 | 8 | 6 | 2 | 0 | 24293 | 1.07 | 0.25 | 85 | 93 863 | 235 | 1 937 958 | 21× |
| zone3-s2 | 6 | 5 | 5 | 1 | 0 | 18845 | 1.06 | 0.25 | 63 | 56 272 | 141 | 1 598 816 | 28× |
| zone0-s3 | 4 | 3 | 3 | 0 | 0 | 13673 | 1.23 | 0.25 | 88 | 35 011 | 88 | 182 558 | 5.2× |
| zone1-s3 | 4 | 3 | 3 | 0 | 0 | 16461 | 1.15 | 0.25 | 80 | 48 994 | 122 | 235 662 | 4.8× |
| zone2-s3 | 4 | 3 | 3 | 1 | 0 | 14368 | 1.07 | 0.25 | 81 | 53 205 | 133 | 315 508 | 5.9× |
| zone3-s3 | 4 | 3 | 3 | 0 | 0 | 12980 | 1.06 | 0.25 | 63 | 31 991 | 80 | 210 880 | 6.6× |

  均值 55 509 柱、最坏 93 863 柱 → **新预算：每区 ≈ 1.5–4 分钟 worker 时间（@2.5 ms/柱），4 区串行 ≈ 10–15 分钟**（RD-1 的 5–25 s 以错误的一针成本为前提，作废）。规划器自身 CPU 6–12 µs/柱（< 0.5% 的一针）。RD-1 场景：203 项全过；复用场景 `bridges=1/71b elevatedColumns=380`（与 RD-1 相同，只一座桥）；6144² 全尺寸 24 496 柱。
- 变异表（每个只开一个，跑对应门）：

| 变异 | 结果 | 打破的门（第一条） |
|---|---|---|
| no-grade … no-apron（RD-1 八个） | 全 caught | 同 RD-1（plains 坡 0.354 / island 无渡口 / ring 5 边 / player-base 进圈 / plains 折角 2.2% / 复用 760 / 增量 0 / 节点 0 格施工） |
| split-column | caught | zone1-s1 105 124 柱 > 100 000；均值 94 494 |
| coarse-as-fine | caught | zone2-s1 桥跨 106、zone1-s2 unroutable |
| full-grid | caught | zone1-s1 等 16 万柱仍未完成 |
| admissible-h | caught | zone1-s1 unroutable；均值 76 964 > 65 000 |

- 一针实测：`python tools/ai/road_column_bench.py` 两次运行 2.0–2.45 ms/柱（getBaseHeight）、2.30–2.51 ms（getBaseColumn）、`columns 1500 mismatches 0`。
- 其它测试：`test_ground_nav` pass=60 fail=0（含 `road_preference`、`forest_road`；它重写的 `docs/ai/assets/ground_nav/metrics.md` 只是计时数，已还原不提交）；`test_ground_campaign` `ALL PASSED (108 gates)`；`workspace.py check` 退出码 0。
- 附带修的 RD-1 隐患（全区场景才暴露）：渡口只把最长水面标 GAP（其余 >96 水面仍当桥，桥跨 795）；渡口 GAP 进复用掩膜被后续路线骑；中心线样条切角坡到 0.5。

## 7 风险与未知
- 2.5 ms/柱是本容器单线程无负载的数；玩家机器可能更快，满载 + C2ME 时可能更慢。实机看 `status` 的 ms/针 与 CPU%。
- `NORM_PRIORITY` 的 worker 在核少的机器上与区块生成争 CPU；只一个线程，最多占一核。如果实机 CPU% 很低（被饿死）或主线程变卡，再调。
- 海多的区很多边成渡口（GAP 不建）；节点被大片海隔开时这是有意的。
- 预算 20 分钟硬超时：超时后 10 分钟重试，若真实机器慢到每区 >20 分钟会循环——日志会每次 WARN/ERROR，可据此再调。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
