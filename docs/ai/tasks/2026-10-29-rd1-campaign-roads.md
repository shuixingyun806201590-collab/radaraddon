# RD-1 控制区路网：节点间自动修路架桥（规划离线、施工限速、GV 可识别）

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审（离线通过；游戏侧未编译、运行待验）
- 来源：用户 10-29 原话："还要像那种结构生成的mod一样 要在控制区里面 构建道路和桥 连接各个节点 ……这个有点难而且优化也很难做 可以看技术贴或者开源项目学习"；[PL-007](../plans/PL-007-ground-ai-tank-20261029.md)（GV-2 寻路要"道路偏好"，GV-5 沿路行军）
- 执行：Claude Fable 5.1（本会话）；允许替代：无
- 准入：能推送 GitHub；本机无 Forge/MC 依赖 → 纯 Java 规划核心用 javac 编译并离线测试，游戏侧类只做"形状编译"（见第 5 段），整包构建交 Grok
- 审查：Claude Opus 5.5 / 高（战役存档、区块只读、setBlock 标志、线程）；专责验收：无
- 基线：`integrate-20261014@b75e0cf4`｜分支 `feat/rd1-roads`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关技术卡 / 经验：已查技术卡索引——无路网类技术卡；读了 [区块](../../../工作经验/lessons/chunk-holder-scans.md)（只读已加载、`getChunkNow`）、[地形票](../../../工作经验/lessons/ai-terrain-tickets.md)（`hasChunkAt` 不等于已加载）、战役 lessons；写了 [路网经验](../../../工作经验/lessons/campaign-roads.md)
- 不许碰：`CampaignSavedData` schema-1 格式与旧键；`CampaignNode.blocks` 语义；`CampaignScars` 文件格式；Registry ID；主通道；GV 分支文件（`ai/ground/*`）；不加载区块、不加区块票

## 1 目标与玩家可见结果
每个控制区里，据点 / 雷达站 / 防空 / 工兵补给点 / 已占领据点之间，以及通向玩家一侧的"区入口"，自动长出一张像结构生成模组那样自然弯曲的土路 / 砂砾 / 石砖路网（宽 7：铺装 5 + 路肩 2，边缘破碎），遇河架石砖桥（桥面、护栏、桥墩，≤96 格，再长就绕路，绕不开就两岸断头当渡口），遇沟壑高架，窄脊削平，纵坡 ≤ 1:4（每 4 格最多一级台阶，T-72 能开）。规划在后台线程，施工每 tick 最多 `road_blocks_tick`（默认 160）个方块，只在已加载区块，遇玩家建筑那一段停工。OP：`/campaign roads status|plan|build|preview|undo|png`。

## 2 已证事实（文件:行号）
- 控制区 4 个、中心 (±10000, ±10000)、12 边形半径 6200–7800（`CampaignRuntime.initialize`:78–86）；节点选址离区心 1800–4000、互距 ≥2200（`pickSite`:191–198）→ 边长 2.2–8 km。
- 节点只记自己装的方块、移除绝不按矩形扫（`CampaignNode.blocks`:54）；场地可清理判定 `CampaignBases.clearable`:252（方块实体 / 非 minecraft 命名空间 / 建材一律不动）；真实地面 `CampaignBases.ground`:272。
- 已加载判定必须 `getChunkNow`（`CampaignChunks`:79；地形票 lesson：`hasChunkAt` 会让主线程等生成）。
- 战痕系统 `CampaignScars` 用自有 gz 文件 + prior/placed 两表，只复原自己放的（:151–173）；本卡同一契约另写 `CampaignRoadJournal`，不改它。
- 噪声高度可在工作线程用自建 `NoiseBasedChunkGenerator`+`RandomState` 采样（`AmmoVanillaHeightColumn`:30–46，仅 reviewed vanilla 维度，`AmmoVanillaHeightCapture.tryCapture`）。
- setBlock 标志先例：`IslandStructureRestore.FLAGS = UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE|32`（无邻居更新、无形状级联、不掉落）。
- 参考与许可证（只借算法，未复制代码）：
  - Galin, Peytavie, Maréchal, Guérin, *Procedural Generation of Roads*, CGF 29(2) 2010（学术论文，无代码）：各向异性最短路，代价 = 坡度 / 水深传递函数之和，k 邻域掩膜（[-k,k]² 内 gcd=1 的方向，k=2 → 16 向），桥按高度 / 坡度 / 水深计价，路径转 clothoid。Galin 2011 层级路网：主干 + 环路。
  - RoadWeaver（github.com/shiroha-233/RoadWeaver，MIT）：结构预测 + 图规划（KNN / Delaunay / RNG）+ A*/双向 A*，多线程异步、高度缓存，主线程只应用结果；只垫高不挖低、坡度处用台阶（半砖）、生物群系材质；文档明言"已加载区块上不能生成"（本卡反过来：只在已加载区块施工）。
  - 原版 Java 村庄：道路是 jigsaw `village/*/streets` 拼块，没有寻路；贴地导致能爬陡坡 / 掉峡谷（Wiki/MC-140848）——所以不用它的做法。
  - Voxel-World-and-A*-Road-Generator（GPL-3.0，Unity）：A* + 坡道 / 桥 / 隧道代价滑条；GPL 不兼容，仅读 README 思路。
  - 几何：Douglas–Peucker 简化、向心 Catmull–Rom 样条、灰度形态学闭 / 开运算、Lipschitz 包络——通用算法。

## 3 设计（定死）
**纯 Java 核心 `campaign/road/`（无 MC 依赖，离线可测）**
- `RoadTerrain`（floor/surface/blocked）、`RoadGroundProbe`（施工用真实地面：floor + classify AIR/FLUID/PLANT/NATURAL/KEEP）、`RoadParams`（cell 8、maxGrade 0.25、cutLimit 6、fillLimit 5、shallowFill 1、bridgeMaxSpan 96、halfWidth 2、clearance 4、apron 20、dipWindow 48、代价权重、`mutation` 测试开关）。
- `RoadTopology`：Kruskal MST（已有边先并查集）+ 环路（图距 / 直线 > 1.7，上限 V/2）。
- `RoadRouter`：时间片 A*，16 向掩膜；代价 = 新路 1.6/格（已有路 1.0/格且不再计桥土方）+ 坡度² + 超坡土方（单端 > cutLimit 为悬崖）+ 浅水垫高 / 深水桥 + 直跨备选（高架）+ 蠕动噪声 0.35；途经格逐段算；禁区 = 多边形外 / 排除圈 / 核污染 / 其他顶点引道盘。
- `RoadPlanner`：增量（端点 key 不变的边原样保留；端点消失或移动且已施工的边 → RETIRED 留给 undo）→ 拓扑 → 每对：32 格粗格走廊（±2）→ 8 格细格 → 4 格加密路点 → 过水跨度 > 96 改道 ≤3 次（最后一次全图搜）→ 仍超则 FERRY（GAP 不建）→ 闭环边 >60% 骑已有路则丢弃 → `RoadProfile`。
- `RoadProfile`：目标高程（陆地 floor / 浅水水面 / 深水水面+2）→ 闭运算填窄沟、受限开运算削窄脊 → 纯挖包络 U、纯填包络 D 均值 → 平滑 → 整数夹紧 → 桥面只抬不压 → kind（GROUND/CUT/FILL/CAUSEWAY/BRIDGE/VIADUCT/APRON/GAP）与土方估计。
- `RoadCenterline`：DP 简化（只钉桥端 / 渡口 / 引道）→ 向心 Catmull–Rom → 8 连通格链 → 高度滞回 0.6 + 台阶间隔 ≥ 4 格。
- `RoadSection`：每 16 格一段 → 断面列（铺装 / 边缘破碎 / 路肩 / 填方 / 挡土墙 ≥3 格 / 净空清理 / 挖方 / 桥面 / 护栏 / 桥墩每 8 格 / 排水）；碰到 KEEP 整段不发任何操作（返回 false）。
- `RoadMask`（每区块 256 位）、`RoadGraph`/`RoadEdge`/`RoadVertex`、`RoadSerial`（魔数 + 版本 + 上限校验）、`RoadMetrics`。
**游戏侧 `campaign/`（顶层类）**
- `CampaignRoads`（EventBus：LevelTick END 主世界；每 100 tick 轮一个区比较顶点签名，变了就开一个 `CampaignRoadJob`；完成后入 `CampaignRoadData`、重置 builder；施工预算分区轮转；undo 队列；Save/Unload/Stopped 清理）。顶点 = 区内非 disabled/nuked 的节点（含 DEPOT，不含 STRIKE）+ CAPTURED 据点 + 区入口（多边形上离出生点最近的点向区心退 48）。
- `CampaignRoadJob`：vanilla 噪声 → 守护线程 `radaraddon-campaign-roads`（`CampaignRoadNoise`，自建生成器，断言只在该线程采样）；否则主线程每 tick 1.5 ms 时间片（`CampaignRoadLevelTerrain`：已加载读高度图，其余 `CampaignTerrain.genHeight`）。失败记日志 + 10 分钟后重试，不吞异常。
- `CampaignRoadBuilder`：待建段队列；段的所有区块 `getChunkNow` 非空才算；`RoadSection.ops` → 逐 op：`CampaignProtection.locked` 跳过、`journal.note(prior, placed)`、`setBlock(flags=UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE|UPDATE_SUPPRESS_DROPS)`（护栏只 UPDATE_CLIENTS 让墙相连）；预算用完下 tick 续；区块卸载则该段回队列（op 幂等）；完成置 done 位（存档）、built/bridges 掩膜。
- `CampaignRoadGround`：`clearable` + `locked` + 船坞 chunk + 含水块 = KEEP；`CampaignRoadStyle`：生物群系 → DIRT/GRAVEL/STONE/SAND 配色，哈希做磨损。
- `CampaignRoadData`（SavedData `radaraddon_campaign_roads`：schema、zone<i> 字节、build<i>；读不懂的留 raw 重规划）；`CampaignRoadJournal`（`data/radaraddon_campaign_roads/zone-<i>.bin`，gz）。
- `CampaignRoadQuery`（GV 接口，见 PL-007 第 6 段登记）；`CampaignRoadCommands`（`/campaign roads …`，OP）。
- 配置键：`roads`（0/1，默认 1）、`road_blocks_tick`（1–4000，默认 160）；`/campaign debug` 加路网状态行。
- 存档 / 网络：新 SavedData 文件 + 新 gz 文件；旧 `radaraddon_campaign` 不动；无网络包。
- 明确不做：隧道（评估：穿脊 ≤12 格用削方代替，更深的绕）；道路保护（玩家可挖）；客户端渲染；GV 分支文件改动。

## 4 验收（不许删改；要改先在卡上申请）
1. 离线 `python tools/ai/road_checks.py` → `PASS`，`checks ≥ 190 failed=0`，`mutations caught: 8/8`（变异 = no-grade / no-bridge-limit / no-redundancy / no-blocked / no-smooth / no-reuse / no-incremental / no-apron，各自至少打破一项门）。证明：命令输出末尾。
2. 9 个场景（平原、丘陵、河谷、峡谷、海岸、森林、村庄、玩家基地、环）全部：无不可达边、中心线与路点坡度 ≤ 0.25、桥跨 ≤ 96、施工 op 不碰 KEEP、填方在铺装之前、每个中心线格有铺装、引道 ≥ 15 格无施工、不进禁区圈、序列化往返一致、掩膜覆盖中心线。证明：`RoadChecks.runAll` 的 check 行。
3. 河谷场景 ≥1 座桥且有桥面 / 护栏 / 桥墩 op；峡谷场景有高架或填方；湖场景绕行（桥格 < 100）；岛场景 1 条 FERRY 边、不建桥；村庄场景有被挡段且 < 1/4；玩家基地场景无被挡段且绕行（detour > 1.03）；环场景边数 ≥ 顶点数（有环路）。
4. 增量：移动 1 个顶点 + 新增 1 个 → 未变的边 id / 路点原样保留 ≥2 条、通向移动顶点且已有施工进度的边变 RETIRED、新边 ≥1；同一顶点集再规划 `pairsTotal()==0`。
5. 复用：70 格宽河上已有一座桥时，后加的两顶点不再建第二座（高架列 ≤ 600；变异 no-reuse → 760）。
6. 全尺寸场景（6144²，6 顶点 2–4 km）：连通、坡度达标、噪声探针 ≤ 40 万（实测见第 6 段）。
7. 回归门在旧行为上失败：第 1 条的 8 个变异逐个打开即是（`--mutation N`）。
8. 游戏内（交整合卡清单，OP）：
   a. `/campaign config roads 1`（默认即 1）→ 100 tick 内日志 `Campaign roads: planning zone N`，随后 `zone N planned: … plan=…ms`；`/campaign roads status` 每区一行有 `e=… comp=1`。
   b. 飞到某条边附近（已加载），`/campaign roads preview` 出现火焰（待建）粒子；停留 ≤1 分钟后变绿色（已建），地面出现 7 宽弯曲道路、河上石砖桥带护栏桥墩，坡上每 4 格一级台阶；`/campaign roads status` 的 `placed` 增长、spark 中 `CampaignRoads.tick` ≤ 0.5 ms/tick。
   c. 在路线上先放一个箱子或建筑：那 16 格一段不施工，日志 `section … stopped: a kept block`，箱子完好。
   d. `/campaign roads undo 0` → 该区道路方块按原样复原（只复原仍是路网方块的格），箱子仍在；`/campaign roads plan 0` 可重来。
   e. 存档重进：路网仍在（`status` 不重新规划），施工进度延续；旧存档首次启用战役不崩、`radaraddon_campaign.dat` 不变。
   f. `/campaign roads png 0` 写出俯视图。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`7adff0ce`（代码 + 文档）、本次补号提交（含 STRIKE 节点入网、undo 键序缓存）
- [x] 编译：纯核心 + 测试 `javac`（`tools/ai/road_checks.py` 内）通过；游戏侧 12 个类 `javac -proc:none` 形状编译：全部错误均为缺 `net.minecraft*/forge/fastutil` 与未入编译集的既有战役类符号，无本卡自身方法 / 变量未解析（统计命令：`grep -E "symbol: +(method|variable)"`，仅 `setDirty()`(SavedData) 与外部类）。**未做 Forge 全量编译**（本机无依赖），交 Grok 构建时核对。
- [x] 相关测试全跑：`road_checks.py` 203 项通过、0 失败；8 变异全捕获（表见第 6 段）
- [x] 回归测试在旧代码上失败：变异表
- [x] 无吞异常：Job 失败记 error 级日志含堆栈；journal IO 失败 warn（与 CampaignScars 同）；新增静态状态在 `ServerStoppedEvent`/`LevelEvent.Unload` 清理
- [x] 协议 / 存档键 / 注册 ID：未改；新增 SavedData 文件 `radaraddon_campaign_roads`、gz 目录 `data/radaraddon_campaign_roads/`、配置可选键 `roads`、`road_blocks_tick`
- [x] 与整合线冲突文件：`git merge-tree` 见第 6 段
- [x] 没有违反技术卡不变量（只读已加载块、不加票、FakeLevel 经 `CampaignProtection.active`→`isLiveLevel`、顶层类、不改旧格式）

## 6 结果（执行者填）
- 做了：第 3 段全部（纯核心 18 类、游戏侧 12 类、3 处既有文件各 1–7 行、离线测试台 3 文件 + `road_checks.py`、14 张预览图 `docs/ai/previews/rd1-roads/`、PL-007 第 6 段接口登记、lesson + 索引、交接一行）。分支 `feat/rd1-roads`，提交 `7adff0ce` + 补号提交（见 git log）。
- 没做：隧道（第 3 段"明确不做"）；施工期局部改道（遇玩家建筑该段停工，第 7 段）；Forge 全量编译（无依赖）。
- 编译通过：纯核心 + 测试（javac）。**替身通过**：离线 203 项、8/8 变异。**运行待验**：第 4 段第 8 条全部（含 `CampaignRoadNoise` 自建生成器在真实世界的采样、光照 / MSPT、生物群系配色）。
- 离线指标（`python tools/ai/road_checks.py`，1024² 场景，cell 8，宽 7，坡 ≤ 0.25，桥 ≤ 96；plan = 规划毫秒（合成地形，含两级 A*）；probes = 噪声探针数；ops = 施工方块操作数；sec = 16 格段数；blk = 因玩家方块停工段）：

| 场景 | 顶点 | 边 | 连通 | 路长 | 路长/直线 | 最大坡 | 台阶 | 桥数/桥格 | 最长桥 | 挖方 | 填方 | plan ms | probes | ops | sec | blk |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 平原 plains | 5 | 5 | 1 | 2665 | 1.02 | 0.250 | 17 | 0/0 | 0 | 186 | 42 | 143 | 7862 | 21742 | 162 | 0 |
| 丘陵 hills | 5 | 4 | 1 | 2612 | 1.08 | 0.250 | 98 | 0/0 | 0 | 3968 | 194 | 93 | 8497 | 33507 | 163 | 0 |
| 河谷 river | 4 | 3 | 1 | 1957 | 1.04 | 0.250 | 40 | 1/20 | 20 | 707 | 97 | 90 | 6728 | 21221 | 121 | 0 |
| 峡谷 canyon | 3 | 2 | 1 | 1271 | 1.02 | 0.250 | 12 | 1/14（高架） | 15 | 551 | 28 | 23 | 4181 | 21179 | 80 | 0 |
| 海岸 coast | 5 | 4 | 1 | 1566 | 1.06 | 0.250 | 30 | 0/0 | 0 | 1015 | 112 | 36 | 4811 | 14545 | 93 | 0 |
| 森林 forest | 3 | 2 | 1 | 1569 | 1.03 | 0.250 | 27 | 0/0 | 0 | 595 | 303 | 35 | 5410 | 19884 | 94 | 0 |
| 村庄 village | 3 | 2 | 1 | 878 | 1.01 | 0.250 | 3 | 0/0 | 0 | 0 | 0 | 11 | 2737 | 6059 | 56 | **8** |
| 玩家基地 player-base | 3 | 2 | 1 | 1214 | 1.07 | 0.250 | 6 | 0/0 | 0 | 100 | 0 | 20 | 3646 | 9106 | 74 | 0 |
| 湖 lake（绕行） | 3 | 2 | 1 | 1068 | 1.02 | 0.250 | 5 | 0/0 | 0 | 94 | 40 | 16 | 3793 | 8671 | 62 | 0 |
| 岛 island（渡口） | 3 | 2 | 2 | 1088 | 1.10 | 0.250 | 15 | 0/0 | 0 | 72 | 132 | 74 | 7528 | 8570 | 65 | 0 |
| 环 ring | 6 | 6 | 1 | 2336 | 1.03 | 0.250 | 11 | 0/0 | 0 | 70 | 139 | 41 | 7236 | 17954 | 141 | 0 |
| 全尺寸 6144²（6 顶点 2–4 km） | 6 | 6 | 1 | 14866 | 1.04 | 0.250 | 315 | 4/25 | 7 | 2601 | 1736 | 614 | 47691 | 187744 | ~880 | 0 |

- 增量：移动 1 顶点 + 新增 1 → kept=3 retired=1 new=3，再规划同集 0 对。复用：70 格河上第二条过河边骑已有桥（高架列 380；无复用 760）。
- 施工预算：平原网 21742 op ÷ 160/tick = 136 tick（约 7 s 的已加载时间）；最大单段 374 op；全区 ~19 万 op ≈ 1200 tick。桥 = 桥面 + 护栏 + 每 8 格桥墩。
- 性能预算（实测，合成地形）：规划 11–143 ms/场景、全尺寸 614 ms、探针 4.8 万（单级 8 格 A* 时 35.6 万）；游戏里每针是一条噪声柱（估 0.1–0.5 ms）→ 全区约 5–25 s 工作线程，主线程只收结果。tick 内开销 = 施工 ≤160 setBlock + 若干 getChunkNow。
- 变异表（每个变异单独跑一遍整套门）：

| 变异 | 结果 | 打破的门 |
|---|---|---|
| no-grade（不限坡） | caught | plains 路点坡 0.354 > 0.25 |
| no-bridge-limit（不限桥长） | caught | island 直接架 172 格桥、不再是渡口 |
| no-redundancy（无环路） | caught | ring 只有 5 条边 |
| no-blocked（无禁区） | caught | player-base 路穿进基地圈 |
| no-smooth（不平滑） | caught | hills 航向折角 4.9% > 2% |
| no-reuse（不复用） | caught | 第二座桥，高架列 760 > 600 |
| no-incremental（全量重规划） | caught | 未变边保留 0 条 / 同集再规划 6 对 |
| no-apron（无引道） | caught | 节点 0 格处施工 |

## 7 风险与未知
- 噪声地形 ≠ 真实地形：树木、村庄、地物在规划时看不见（只在施工时处理），已加载区块的玩家改动也只在施工时发现 → 该段停工，不改道（局部改道留后续）。
- `Block.getId` 状态 id 跨模组更新可能变化（与 CampaignScars 同风险）；undo 只比较方块类型。
- 噪声探针真实开销未测（每针一条噪声柱，估 0.1–0.5 ms）：全区 ~5–8 万针 ≈ 5–40 s 工作线程；主线程回退路径按 1.5 ms/tick 时间片会很慢（分钟级），只在非 vanilla 生成器出现。
- 光照：每个 setBlock 触发光照引擎异步任务，靠 `road_blocks_tick` 限速；实机看 spark 的 light 线程。
- 水：清理 / 填方不发邻居更新，相邻流水不会立刻流入新挖的沟（与 CampaignBases 相同行为）。
- 节点未 `placed`（玩家没到过）也会修路；节点部件之后落位时自己清场，路的引道 20 格避开垫板（PAC 垫板半径 6–8 + 发射架 extent 7 → 最远 ~15）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
