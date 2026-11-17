# TC-1 履带碾树：压到树 → 整棵按受力方向倒下（单实体快照动画）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（编译通过 / 离线已验 / 真客户端台架已验见第 6 段；整包未构建、实机待验）
- 来源：用户 11-17 原话「你之前不是做履带的吗 然后需要做履带碾压树木 树木倒下加动画的过程（这个其实别的mod也有 可以参考 但是效果和优化要远超他们」（经 LIMB-3 会话转派）
- 执行：Claude（本会话）；允许替代：无
- 准入：能推 GitHub、能跑容器真机台架（Forge 47.2.0 客户端，`tools/ai/tree-tests/realgame/`）
- 审查：按 [REVIEW](../REVIEW.md)；审查者由整合会话指定（不是执行会话）
- 基线：`origin/integrate-20261014@b76003c7d`（同时含 TR-6 G 碾压 `feat/tracks-tr6-g` 与 GT-1 `feat/track-bigend@04078d8c4`，`git merge-base --is-ancestor` 已核）｜分支：`feat/track-tree-crush`
- 部署：本卡不部署、不构建正式 jar；合并整合线由用户做
- 相关技术卡：已查 `工作经验/tech/INDEX.md`，无碾压 / 树木命中；经验：[履带](../../../工作经验/lessons/tracks.md)、[巨型履带](../../../工作经验/lessons/track-giant.md)、RD-3 伐树（`campaign-roads-rd3.md` 第七轮：清树叶不通知邻格会留悬空树冠）
- 不许碰：已有 Registry ID / NBT 键语义（只新增）、主通道 / 各通道协议、`limb/` 相关文件、物理线程只入队的边界（TR-6 G2）

## 1 目标与玩家可见结果
坦克（普通履带 / 巨型履带，履带接地和 G R2 车体正面都算）压到树：整棵树（树干 + 自己的树冠 + 藤蔓 / 可可 / 蜂巢）按车速方向（擦边时往另一侧偏）
绕树根外侧底边翻倒——慢慢倾斜、越倒越快、砸地回弹一下，树冠炸开落叶、沿树干扬起地面同色土粒、甩出几块会弹跳翻滚的枝叶 / 木片，
有断裂 / 呼啸 / 砸地声；落地 1.5 s 后碎成掉落物（原木 + 原版树叶战利品，合并成几堆）。细树轻松压倒、略掉一点速度；2×2 粗树要更快或更重的车，
不够就被挡住；3×3 以上只有巨型履带推得动。车道上不留半截树干、不留悬空树冠。

## 2 已证事实（文件:行号）
- 碾压管线（TR-6 G / G R2 / GT-1）：物理线程 `TrackCrushScan.offer/offerHull` 只入队 → 主线程 `TrackCrushService.onServerTick`（END）取队列 →
  纯 Java `TrackCrushPlan.plan`（`TrackCrushWorld` 读方块）→ `destroyBlock(p,false)` → 下一 tick `VsPhysics.applyDeltaV` 补 / 扣速度。
- 旧行为（基线）：树干只是一列 hardness 2 的"墙"。实测（`tools/ai/tree-tests/TreeRegressionProbe.java`，基线代码）：20 t 3 m/s 撞 5 格橡树 →
  树冠让树干那几层"厚 3 层"，**被挡住**（`held=true`）；6 m/s → 只拆 3 格原木，**上面 2 格树干 + 整个树冠悬空**。
- 巨型履带（GT-1 R4，`TrackFoliage.cells` + `TrackHullSampler.tick`）：树干碰到车身盒就整根 `destroyBlock`（瞬间消失），树叶按软方块一片片拆。
- 不变量（抄自 TR-6 G 卡 / AGENTS）：物理线程不读写方块；FakeLevel 先 `isLiveLevel`；只读已加载区块；世界渲染用自有 buffer；EventBus / tick / render /
  网络用到的数据类型用顶层类；不改已有 Registry ID / NBT。

### 别的模组怎么做（调研，11-17；链接见第 7 段）
| 模组 | 识别 | 倒下表现 | 落地后 | 毛病 |
|---|---|---|---|---|
| FallingTree | 斧砍原木，`#logs`/`#leaves` 搜，有扫描上限、最少树叶数 | 默认瞬间砍完；实验模式**每格一个 FallingBlockEntity** 竖直掉 | 掉落 | 大树扫描卡顿（#923）；只认玩家砍，实体 / 方块破坏不触发（#744 #476）；刷原木（#811） |
| Dynamic Trees | 自家枝干网络 | 一棵一个实体 + 快照，多种倒法 | 掉落 | 开光影倒树不可见（#1239）；大树模型越界崩（#1172） |
| Enhanced Falling Trees / PeterWolf | 标签 + 竖直主干 | 单实体绕切口转 | 掉落 / 原木横放 | 无地形碰撞、会插进地里；倒向只能背离玩家 |
| Immersive Vehicles(MTS) | 无整树 | 无 | 撞到的原木逐块掉落 | 原木上方留悬空树 |
| Superb Warfare | 车前扫掠盒里的 `#logs` 逐个拆 | 无 | 掉落 | 树打个洞、悬空 |
| Tree Physics / VSplit | 树变刚体子世界 / VS 船 | 真物理 | 碎船要定期清 | 只 1.21；重、要补丁模组 |

## 3 设计（定死）
### 新增（`vehicle/tree/`，全部顶层类）
- 纯 Java（离线可测，不引 MC / Forge）：`TreePart`（归类常量）、`TreeWorld`（只读查询接口）、`TreeScan`（识别）、`TreeLimits`、`TreeIntList`、
  `TreeShape`（结果）、`TreeFell`（判定 / 倒向 / 支点 / 初角速度）、`TreeVerdict`、`TreeFallSim`（翻倒刚体 + 落地）、`TreeFall`（判定安排的一棵）。
- 游戏：`TreeLevel`（`TreeWorld` 实现：`getChunkNow` 只读已加载）、`TreeFellService`（主线程一次性事件 + 全服每 tick 预算 + 停服清计数）、
  `FallingTreeEntity`（一树一实体 + 快照）、`TreeFallRegistry`（**只新增** `radaraddon:falling_tree`）。
- 客户端（`vehicle/tree/client/`）：`FallingTreeMesh` / `FallingTreeMeshLayer`（建一次的网格缓存）、`FallingTreeRenderer`、`FallingTreeFx`（落叶 / 土粒 / 碎片）、
  `FallingTreeDebris`、`TreeFallClientSetup`。

### 识别（`TreeScan.scan`，判定时一次，不在 tick 里扫）
树干：26 邻接走 `#logs`（横向 ≤ 10、往下 ≤ 24、往上 ≤ 48、≤ 320 格；巨型 16 / 64 / 1200）；有一格没加载 → `UNLOADED`、受保护 / 在船上 / 带方块实体 → `BLOCKED`（整棵不动）。
树叶：从全部树干同时 6 邻接走天然树叶（`persistent=false`），第 d 步的叶子只在 d ≤ 它的原版距离属性时归这棵（相邻树冠各认各的），≤ 2400 片；没加载的那片留着。
挂件（藤蔓、可可果、蜂巢、红树胎生苗）随树走。天然树叶 < 4 → `NOT_NATURAL`：原木墙 / 原木房子照旧走碾墙规则。

### 判定（`TreeFell.decide`）
代价 C = 4 kJ × 粗细^1.5 × (1 + 树干格数 / 8)（粗细 = 树根往上 3 层里一层最多几格树干）；E = ½ m u²（m 夹到档次上限：普通 60 t、巨型 600 t），
u > 0.5 m/s 且 E ≥ C 才倒；粗细 > 4（普通）/ 16（巨型）永不倒。倒完朝树速度 √(u² − 2C/m)，与同 tick 拆的墙一起从车速里扣（`TrackCrushPlan` 原冲量通道）。
20 t：橡树 0.81 m/s、大橡树 1.3、2×2 深色橡木（32 格）4.0、丛林巨树（152 格）8.0；60 t 深色橡木 2.3、丛林巨树 4.6；巨型 728 t 丛林巨树 1.5。

### 接线（线程边界不变）
- `TrackCrushPlan.plan(…, treeBudget)`：世界是 `TreeWorld` 时（游戏 `TrackCrushLevel`），墙段里墙脚是树干的列交 `TrackCrushPlan.tree`：
  不是天然树 → 照墙；推倒 → 整棵进 `gone`、记 `fells`、算碾开（车轮下一 tick 重采条带）；推不倒 / 冷却 / 预算满 → 当这段还被顶着，**不拆半截树干**。
  离线世界不实现 `TreeWorld` 时与基线逐位相同（`test_track_crush` 157 项照过）。
- `TrackCrushService`：`allowance(tick)` 作预算传入；照 `plan.fells` 调 `TreeFellService.start`（拆前记战役疤）。
- 巨型履带 `TrackHullSampler`：`TrackFoliage.cells` 里的树干、天然树叶（`TreeScan.trunkOf` 找它挂的树干）先交 `TreeFellService.fellAt`（巨型档），
  倒不了 / 不是天然树的照 GT-1 原样拆。
- 物理线程（`VsWheelInducer` / `TrackCrushScan`）不改。

### 服务端执行（`TreeFellService.start`，同一 tick）
从上往下拿掉整棵（含水树叶留水）；**外表面**（有邻格不在树里且非空气）`UPDATE_ALL`（邻树树叶重算距离按原版凋落、旁边的藤蔓脱落），
**内部** `UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE`（不做无用的邻居更新）；同 tick 生成 `FallingTreeEntity`（位置 = 支点）；断裂声（树干破坏声压低调）+ 树冠沙沙。
预算：全服每 tick ≤ 8 棵、≤ 12000 格。

### 倒下（`TreeFallSim`，服务端与客户端同一份输入算出逐 tick 相同的角度表）
绕支点（树根朝倒向那侧的底边）翻倒：θ'' = g(s̄ cosθ + h̄ sinθ)/k² − D ω|ω|（质心 / 回转半径按格算，树干 1、树叶 0.12、挂件 0.05；树冠兜风阻尼）；
初角速度 0.3 + 0.1 × 超出门槛的速度（≤ 1），不够翻过质心最高点的按 1.1 倍最小值（车推过去）；θ ≤ 112°。
落地：服务端每 tick 用树干采样格（≤ 640；树叶软、不挡）查 `ground`（有碰撞、非树叶），砸到就二分出落地角，写实体同步数据 `LAND_TICK / LAND_ANGLE`、放砸地声。
落地 30 tick 后结算：沿树干破碎粒子（levelEvent 2001）、原版战利品掉落合并成 ≤ 24 堆（守 `doTileDrops`）、**同一 tick discard**。

### 落地后：变掉落物（不留倒伏树干）——理由
留倒伏原木要把斜着的树对齐到方块格、找空位，会覆盖地面 / 建筑、在路上造出新障碍（车再撞又进碾压循环），还要进战役疤 / 撤销；
掉落物没有这些问题，砸地动画已经给足"倒在地上"的观感。

### 存档 / 网络
- 实体存档（只新增本实体的键）：`Palette`、`Cells`、`Part`、`Origin`、`PivotX/Y/Z`、`DirX/Z`、`Push`、`Age`、`LandTick`、`LandAngle`。区块存档 / 重进世界接着倒。
  拿掉方块与生成实体同一 tick、结算与 discard 同一 tick → 任何存档点上原木要么在世界、要么在快照、要么已是掉落物，只有一份。
- 网络：不加包、不动任何通道协议；快照随实体生成包（`IEntityAdditionalSpawnData`）发一次，中途进视距的拿到当前 `Age`；落地走实体同步数据。

### 客户端
网格建一次（原版方块模型、Forge 移动方块渲染类型——光影包照原版下落方块那一路处理；四面都被快照包住的格不画、贴着不透明整格的面不画；树叶按原位生物群系染色），
每帧只转一个角度 + 按格平移整批提交；光照沿树高取三处。特效全局每 tick ≤ 360 粒子；只用方块自己的碎屑粒子（TR-6 R1 用户不要白色尘云）。

### 明确不做
留倒伏树干；倒下的树砸伤生物 / 砸倒别的树（多米诺）；倒下的树当碰撞体；车体只碰到树冠（普通履带，树叶仍按 G 规则当墙）时推树。

## 4 验收（不许删改；要改先在卡上申请）
- A1 识别：橡树 / 2×2 巨树认出整棵（树干数、粗细）；原木墙、原木墙 + 玩家树叶不是树；相邻树冠各认各的；树在没加载区块不认、树冠一部分没加载照倒且不含那部分；
  受保护不动；超上限普通档不认、巨型档认；藤蔓随树；树叶 → 树干。→ `test_track_tree.py` S1–S10。
- A2 判定：20 t 橡树 0.7 不倒 / 1.0 倒且剩 √(u² − 2C/m)；门槛 0.5 任何车重不倒；20 t 2×2（32 格）3 不倒 / 4.5 倒；60 t 2.6 倒；车重按档次封顶；
  丛林巨树 20 t 7 不倒 / 8.5 倒、巨型 728 t 1.6 倒；3×3 普通永不倒、巨型 3 m/s 倒。→ D1–D7。
- A3 倒向 / 支点：正撞顺车速；擦边往另一侧偏且 ≤ 25°；支点在树根朝倒向那侧底边。→ R1–R4。
- A4 倒下：角度单调；平地 1–4 s 倒地、落地角 86–96°、树梢在倒向那边、躺在地面上；同输入角度表逐 tick 相同；砸墙提前停；树叶挡不住；朝坑倒过 90° 封顶 112°；
  初速 0 照样翻过去；回弹封顶 4°。→ F1–F9。
- A5 接线（回归）：3 m/s 撞细橡树整棵倒、车不被挡住；6 m/s 撞细橡树不拆半截树干。**在基线代码上失败**（`--against`）。→ `TreeRegressionProbe` + P1–P6
  （两棵树 + 薄墙同 tick、推不倒不拆、冷却、预算、受保护）。
- A6 原有碾压 / 巨型履带不退：`test_track_crush.py` 全过、`test_track_giant_terrain.py` 75/75、`test_track_giant.py` 全过。
- A7 边界：纯 Java 类不引 MC；新文件单一顶层类型；判定不写方块；物理线程不碰树；存档键 / 生成数据读写成对；只新增一个注册 ID；停服清静态。→ 静态检查。
- A8 真客户端（Forge 47.2.0 容器台架，`tools/ai/tree-tests/realgame`）：原版树特征种的树，车道 A 20 t 4 m/s 6 棵细树全倒；车道 B 20 t 3 m/s 被深色橡木挡住，
  60 t 6 m/s 三棵粗树全倒；车道上无残留原木、倒树实体全部结算。→ `tree-test.log` SHOW 行 + 截图 / 录像。
- A9 存档：倒到一半存档退出重进，实体接着倒；结算后 世界原木 + 掉落原木 = 原树干格数（不丢不复制）。→ RELOAD 行。
- A10 性能：400 棵林子 4 辆车 10 m/s 同时开过，本做法服务端 tick 平均 / p95 与客户端帧率，对照逐格下落方块实体、瞬间拆成掉落物同场景；本做法 p95 MSPT 与帧率
  不差于两种对照，且 p95 MSPT < 50 ms。→ PERF 行。
- 游戏内检查项（交整合卡清单）：VS 坦克真车开进原版森林（细树 / 粗树 / 林子连片）、擦边倒向、光影包下倒树可见、多人另一玩家中途进视距看到同一角度、专用服。

## 5 自检
- [x] 已推送，提交号：`ead00025f`（`feat/track-tree-crush`；本行所在的卡片补记提交在其后）
- [x] 编译：`vehicle/tree/**` 对真 Forge 47.2.0 官方名类路径 javac 0 错（容器台架 `compile.sh`）；改动的 `TrackCrushPlan/Service/Level`、`TrackHullSampler`、
  `RadarAddonMod` 用全源码 `-sourcepath` javac：共 12481 错（容器缺 CBC / VS / Create 等 jar），**逐文件与基线 `b76003c7d` 完全相同**，改动文件 0 错
- [x] 测试：`test_track_tree.py` 104/104、`test_track_crush.py` 157/157、`test_track_giant.py` 163/163、`test_track_giant_terrain.py` 75/75、
  `workspace.py check` PASS
- [x] 回归在旧代码上失败：`test_track_tree.py --against <基线 worktree>` → 4 项 3 项 FAIL（3 m/s 被挡住 held=true；6 m/s 拆 3 格原木、上面 2 格 + 树冠悬空）
- [x] 无吞异常；新增静态：`TreeFellService` 预算 / 统计（`ServerStoppedEvent` 清）、`FallingTreeEntity.clientTick`（客户端回调，进程级常量）、
  `FallingTreeFx` 粒子预算 / `FallingTreeRenderer` 统计（客户端，只计数）
- [x] 协议 / 存档键 / 注册 ID：协议未改；新增注册 ID `radaraddon:falling_tree`；新增的只有该实体自己的存档键；已有键未动
- [x] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突（基线即该提交）
- [x] 不变量：物理线程不碰树、只读已加载区块、FakeLevel 先 isLiveLevel（沿用 TrackCrushService / TrackHullSampler 入口）、顶层类、自有渲染批

## 6 结果（执行者填）
**编译通过 / 离线已验 / 容器真客户端台架已验（Forge 47.2.0，无 VS）/ VS 坦克实机待验；未构建正式 jar、未部署。**

做了：第 3 段全部。实测中修的（详见 [经验](../../../工作经验/lessons/track-tree-crush.md)）：
1. 真机 PERF 第一轮：3 格间距林子里大橡树树枝搭到邻树，几棵连成一块、粗细按几棵树根之和 → too_thick，车被挡死（12 棵就停）。
   改：连通块里每格树干归最近的扎根树根簇（多源广度优先，扎根格按坐标排序 → 归属与撞哪棵无关），只取被撞那棵（离线 S11）。
2. 离线 F2：按全部格判落地，平地上树冠先碰地、树停在 50° 斜插着 → 只用树干判落地（90.6°）。
3. RELOAD：世界 3.7 s 就重开、树早已结算 → 换巨云杉、重进 0.5 s 后查。

真机台架（`tools/ai/tree-tests/realgame`，最后一轮 `TREE_TEST done: 10 pass, 0 fail`，163 s）：
- SHOW：原版特征种 6 细 3 粗全种上；车道 A 20 t 4 m/s 6 棵全倒；车道 B 20 t 3 m/s 被深色橡木挡住（not_enough_energy），换 60 t 6 m/s 三棵粗树全倒
  （丛林巨树 112 格树干 / 288 格）；结束时车道无残留原木、倒树实体 0、原木掉落 251。
- RELOAD：巨云杉 69 格树干，倒到 age 12 存档退出：快照 69 + 世界 0 = 69；重进后实体在且只有 1 个、age 38 接着倒；结算后 世界 0 + 掉落 69 = 69。
- PERF（400 棵林子、4 车 40 t 10 m/s、15 s；容器 4 vCPU、软件渲染，帧率受 llvmpipe 限制只能看相对值）：

| 做法 | 推倒 | 服务端 tick 平均 / p95 / 最大 ms | 帧率 平均 / 最低 | 备注 |
|---|---|---|---|---|
| 空闲基线 | – | 6.2 / 12.5 / 21.7 | 13.7 / 13 | |
| **本做法**（一树一实体） | 79 | **8.0 / 16.5 / 29.2** | **13.3 / 10** | 同时在倒 ≤ 37 棵；推树主线程合计 112 ms（1.4 ms/棵）；倒树渲染 2.3 ms/帧、335 面/棵 |
| 逐格下落方块实体（FallingTree 实验模式） | 112* | 13.6 / 27.7 / 61.1 | 12.1 / 9 | 同时 636 个实体；*原木落回地面又被撞，计数偏多 |
| 瞬间拆成掉落物（MTS / Superb Warfare） | 79 | 12.8 / 23.9 / 40.2 | 12.8 / 8 | 逐格 destroyBlock + 掉落 |

- 录像：SHOW + RELOAD + PERF 三段（发给用户，见会话）。截图 `$RG/game/screenshots/`。

### 性能复核（用户 11-17「需确认优化怎么样」）
分项计时（`TreeFellService.stats()` 分项、`FallingTreeMesh.buildNanos`、`FallingTreeRenderer.stat*`，台架 PERF 每组重置）。同一场景（400 棵林子、4 车 40 t 10 m/s、15 s、平均每棵 74 格 / 外表面 40 格）：

| 服务端每棵 ms | 识别 | 拿方块 | 生成实体 + 声音 | 落地检测（整个倒下过程合计） | 结算 | 战利品 |
|---|---|---|---|---|---|---|
| 优化前 | 1.00 | 1.00 | 0.68 | 0.20 | **2.48（全在结算那一 tick）** | （含在结算里） |
| 优化后 | 0.79 | 0.81 | 0.42 | 0.26 | 0.86 | 1.27（分摊到落地前 20 tick） |

发现并改的：①结算那一 tick 逐格查战利品表（2.5 ms / 棵，几棵同 tick 结算 → 40–54 ms 尖峰）→ 倒的过程中每 tick 算 1/20、只存内存（读档清空重算，
掉落物仍只在结算那一 tick 生成：RELOAD 69 = 69 复验过）；②每 tick 预算 12000 格太松（≈ 400 ms）→ 4 棵 / 1500 格（≈ 3.5 ms，已判定的那棵照推、至多超一棵）；
③识别时每格都走一遍区块表 → 缓存上一个区块。

| 整体（同场景） | 服务端 tick 平均 / p95 / 最大 ms | 帧率 平均 / 最低 |
|---|---|---|
| 优化前 本做法（同轮空闲 6.7 / 13.8 / 27.9） | 10.1 / 21.1 / 54.3 | 12.4 / 6 |
| 优化后 本做法（同轮空闲 7.1 / 15.5 / 25.0） | 9.5 / 19.2 / **39.1** | 12.8 / 9 |
| 逐格下落方块实体 | 13.3 / 29.4 / 59.0 | 12.3 / 9 |
| 瞬间拆成掉落物 | 11.1 / 19.9 / 33.9 | 14.1 / 9 |

注意：容器 4 vCPU，软件渲染与服务端抢 CPU，同一组空闲 p95 在 10.8–18.4 之间跳；只能看同一轮里的相对值（另一轮见上表：本做法 p95 16.5 / 对照 27.7、23.9）。
服务端总账：倒一棵约 4.4 ms，摊在它约 60 tick 的生命里；每秒推倒 5.3 棵时平均每 tick 多约 1.2 ms。

客户端：建网格一次 0.35 ms / 棵（优化前 0.61，含首次类加载）；每帧每棵 0.24 ms（337 面）——同时在画 37 棵时约 9 ms / 帧，是剩下最大的成本
（软件渲染下 CPU 被光栅化占着，真机应更低，未在真显卡上量）。再往下压的办法（未做，留第 7 段）：网格上传成显存缓冲每帧只改矩阵（光影包兼容要实测）、
远处只画外层 / 降级。

没做 / 运行待验：VS 坦克真车碾树（碾压队列 → TrackCrushPlan.tree → TreeFellService 这段只有离线 P1–P6 + 全源码编译）；巨型履带推树（`TrackHullSampler` 改动只编译 +
GT-1 离线回归）；光影包、多人中途进视距、专用服；真 GPU 下的帧率。

## 7 风险与未知
- 调研来源：FallingTree wiki / issues #923 #744 #476 #811 #183 #953；Dynamic Trees `FallingTreeEntity` 源码、#1239 #841 #1172；Enhanced Falling Trees CurseForge 页；
  PeterWolf Realistic Tree Felling、timberrr、Tree Physics（Modrinth）；MTS `WrapperWorld` / `AEntityVehicleD_Moving`；Superb Warfare `MobileVehicleEntity.collideHardBlock`。只读网页 / 源码，未装模组实测。
- 普通履带车体只碰到树冠（树叶）时仍按 G 规则当墙碾树叶，不推树（第 3 段不做）。
- 落地只按树干判：大树冠贴地那一侧在结算前 1.5 s 内会有一部分叶子没进地面（树叶软，压扁的近似）。
- 车速从推树冲量里扣的是"推倒耗能"，没有模拟树倒下时对车的持续反推。
- 客户端每帧每棵 0.24 ms（软件渲染下测）：几十棵同时倒时是主要成本；可改显存缓冲 + 每帧只改矩阵、远处降级（未做，需光影实测）。
