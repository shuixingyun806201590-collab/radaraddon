# FM2-1b 客户端：真实高度应用与自适应加密三角化

- 状态：待审
- 来源：AIRC 派单（11-25，原排给卡顿与水色会话，负载已满转本会话）
- 执行：Claude Opus 5.5 / 高（本会话 session_01AcTM7NcPTthpqXCgiyGoEq）
- 审查：AIRC（session_01AcTM7RwTmU4xiUJQxVQZV1）
- 基线：`feat/farmesh-unified-composite@7b931e4b`，已合候选 `b6a0f6dad` 与服务端 `feat/farmesh-srv-throughput@32f28de68`（边规则+岸线判据）｜分支 `feat/farmesh-client-adaptive`
- 部署：本卡不部署，不开 PR
- 相关会话：服务端出片 session_01AcTM7RK1HCgM1513LXwKSx（片格式 v8、DhGroundSplit/DhGroundFine）；卡顿与水色 session_01AcTM7PC9UbiSKdzuscoaGb（到达预算、L1 接入）
- 不许碰：服务端类（DhGroundServer/Maker/Truth*/Fine/Split/Tile/TilesPacket/Network）、Registry ID、NBT、SavedData、vs2 下哈希锁定类

## 1 目标与玩家可见结果
玩家见过的地方用真实高度（L0），服务端下发后网格样本就地替换；自适应加密的片按分裂模板三角化。硬约束：先粗后细的替换不能被肉眼察觉——几何 1 s 连续形变、颜色分步渐变、相邻片接缝逐位一致。两个开关默认关。

## 2 已证事实
- 真实列到客户端的通路已就绪（服务端 §3d/§3e）：`DhGroundClientHooks.truth` → `DhGroundTruthClient.PENDING`（上限 65536）→ `{world, DhGroundTruthApply.Column}`；`DhGroundTruthApply.apply` 写时复制、逐点 `from()` 优先级 L0>L1>L2。
- 片格式 v8（服务端 604ed8435）：`DhGroundTile.fine`（`DhGroundFine`，null 表示没有），`split` (N+2)² 含外圈、`edgeX/edgeZ/sub` 固定尺寸、缺位 `NONE`；索引纯函数 `edgeXAt/edgeZAt/subAt/hasEdgeX/hasEdgeZ` 两端共用；共享边中点只占一个下标。
- 既有 geomorph 通路：`DhGroundMeshBuild.put` 写 `uv2.x`=高度差（1/4 格量化）、`uv2.y`=上屏时刻，`far_mesh.vsh` 按 `meshFadeSeconds` 连续形变（`FarFade`）。
- 到达预算已统一（候选 bde68a7f7/754b023ca）：`upload()` 一个预算，含低帧率 2%/20 ms 规则与按时间配额 `quota()`，颜色放入批量 `DhGroundMeshColours.flush()`。
- 网格绘制全程 `RenderSystem.disableCull()`（DhGroundMesh.java:807、1042），所以现有 `TWO` 与 `FAN` 的绕向本就不同；模板沿用自己的绕向无影响。

## 3 设计（已实现）
### 3.1 真实高度应用（`meshTruthHeights`，默认 false）
- 新顶层类（client 包）：`DhGroundMeshTruth`（调度）、`DhGroundMeshTruthLay`（纯逻辑：按档落片）、`DhGroundMeshMorph`、`DhGroundMeshWait`、`DhGroundMeshLaid`、`DhGroundMeshBlend`。
- 线程与节拍：客户端 tick 取列（`TAKE_NS` 0.2 ms）→ 自有单线程 `radaraddon-far-mesh-truth` 调 `DhGroundTruthApply.apply`（按档限定 `had`）→ 客户端线程整档原子换入 `HAVE`（`replaceHad`），该档标脏；颜色在颜色线程重算，渲染线程只做分步放入（`colourStep()`，并入 `upload()` 同一预算）。`DhGroundFrameClock` 新增 `TRUTH`、`TRUTH_TEX`（ALL 13）。
- 同档同进同退：某档里含该列的片只要有一个在首次淡入（`FIRST_LIVE` + `meshFadeSeconds` + 3 tenths），该列对该档继续等待；该档已有形变时不接新批；换入前重验 `had == from` 且不在淡入。保证共享格角逐位一致。
- 形变：`DhGroundMeshMorph{was, now, 已加载区盒, since, step}`。`uv2.x` = 旧画法高度 − 新画法高度（含格心、裙边），`uv2.y` = `FADE_NEW` 直到上屏后记为上屏时刻；光照/AO/法线 8 步（`STEPS`）逐步重建；水面取新旧并集；格心在一侧为扇形时两侧都用扇形，另一侧格心落在对角线上（几何恒等）。
- 已加载区不得高于真实方块（AIRC）：批次换入时取一次 `DhGroundMesh.loadedBox()`，盒内"下降"立刻到位、只有"上升"形变；同批同盒，共享顶点仍一致。
- L1 入口：`public static boolean DhGroundMeshTruth.offer(int world, Column)`，任意线程，队列上限 32768，满了返回 false。
### 3.2 自适应加密（`meshAdaptive`，默认 false）
- 新顶层类 `DhGroundMeshSplit`：`cell(t,i,j,tiles)` 打包 split|mask|subFans；`flag()` 外圈取邻片自身旗标（邻片在则用它，否则用本片外圈；邻片缺失时该边本就有裙边）；`subFan()` 按 v7 规则在半格尺度判（水面规则同 `fan()`）；`kind()/diagonal()` 是"某个位置画在哪"的唯一规则，构建与离线测试同读；`at()` 在邻片旗标要求但本片没采到该边中点时，读邻片同一世界列的样本（共享下标规则保证同列），不再整格退回。
- `DhGroundMeshBuild.adaptiveCell`：按 `DhGroundSplit.triangles` 发顶点；高度取该位置样本并按带权混合（边中点用两端的权与目标、子格心用本格的）；光照/AO/法线/纹理坐标按格角双线性；形变时子格扇形取新旧并集；分裂格在角点之上但中间下凹到海面下时也画水面。
- 不做：过渡带缺口（见 §7）、t≥1 的自适应、水面与裙边细分、降级级别判定（服务端做）。

## 4 验收
每条：场景 → 期望 → 证明（模块台架，`tools/ai/farmesh/modbench`，MC 替身桩，无 GPU）
1. 真实列落片与 Apply 一致 → 逐片相同 → `TruthTest` A：t0/t1/t3 各 1500 列，差异 0。
2. 部分片在淡入时该列整档等待 → 忙片不被改、样本位置无双值 → `TruthTest` B：忙片触及 0，1500 个位置双值 0。
3. 形变首帧=旧画法、末帧=新画法（三角内部取点） → 起点 ≤0.125 格（dh 量化）、终点 0 → `TruthTest` C：21700–25530 点，起点 0.0000、终点 0.00000。
4. 形变全程相邻片接缝一致（含过渡带、含已加载区盒边） → 双值 0 → `TruthTest` D：5 个时刻 × 有/无带，3185 个边界位置，双值 0。
5. 光照分步 → 0 步=旧、8 步=新、每步 ≤1/8 → `TruthTest` E：三项均 0。
6. 水面不露底 → 新旧任一有水处都有水面 → `TruthTest` F：缺失 0。
7. 形变计时 → 上屏前 `FADE_NEW`、上屏后为该时刻 → `TruthTest` G：错误 0。
8. 颜色渐变 → 每通道每步 ≤8/255、首帧=旧、末帧=新 → `TruthTest` H：2000 组，越界 0。
9. 逐点优先级 → L1 不被 L2 覆盖、被 L0 覆盖、L0 不被 L1 覆盖 → `TruthTest` I。
10. 已加载区内网格不高于终点 → 盒内形变中高于终点的顶点 0 → `TruthTest` J：盒内 5114 顶点，0 处。
11. 自适应顶点都落在样本位置且取该位置应画的值 → 偏离 0 → `SplitTest` A：7452/9070 顶点，0/0。
12. 共享边无 T 形顶点、无缝（邻片齐全、缺一片、降级不一致三种） → 双值 0、单侧绘制 0、掩码不一致 0 → `SplitTest` B/D/E。
13. 格覆盖完整 → 三角面积合计=格面积 → `SplitTest` C：异常 0。
14. （以下 11–16 的旗标来源为服务端现行规则：`DhGroundFine.make(..., edges=true)` 即 `DhGroundSplit.splitByEdges` 加岸线判据，阈值 `ADAPTIVE_EDGE_OFF`=1.0；`-Dsplit.full=true` 用全规则复跑同样全过）随机 1e5 条共享格边两侧逐位一致 → 中点有无/取值/掩码位全同 → `SplitTest` H：92328 条（1e5 抽样落在网格内的），三项均 0。
15. 未分裂格保持 v7 表面 → 扇形中心=对角中点或自身格心 → `SplitTest` I：1536 个中心，偏离 0。
16. 分裂格形变起点/终点 → 同第 3 条 → `SplitTest` F：1684–2068 点，0.0000/0.00000。
17. 回归：无形变、无细样本时顶点字节与基线逐位相同 → `BuildDump` 对 7b931e4b 的输出 diff 为空（5 档 × 平/滑 × 有/无带，16.7 MB）。
18. 变异测试 → 18/18 被抓到 → `python3 tools/ai/farmesh/modbench/fm21b_mut.py`。
19. 仓库既有套件无回归 → 失败集与上游相同 → `tools/ai/test_dh_ground.py`：本分支 658e421a6 为 143 过 5 失败，与服务端头 32f28de68 原样跑的失败集逐条相同；其中 3 条在 unified 基线 7b931e4b 上也失败，2 条为服务端新加 FINE 变异（已告知服务端会话）。
20. 整机台架（待排，见 §6）：渲染线程本模块单帧 p99 ≤2 ms、最大 ≤4 ms；任何帧率下每秒处理量 ≥ 到片速率。

## 5 自检
- [x] 已推送：`a920193f2`（真实高度）、`28dd6b82c`（已加载区与 offer）、`737510907`（合服务端 v8）、`e19963fc1`（自适应三角化）；每项可单独回退
- [x] 模块级编译通过：`tools/ai/farmesh/modbench/build.sh.txt`（javac exit 0）；`DhGroundMeshTruth` 另对真实签名替身类型检查通过
- [ ] 完整模组 `reobfJar`：容器无 libs/，未做；`DhGroundMesh` 本体未经编译（仅人工核对 diff）
- [x] 测试全跑：`TruthTest` A–J 全过、`SplitTest` A–I 全过、`FanTest` 9/9、`AoTest` 6/6、`fm21b_mut.py` 18/18
- [x] 回归测试在旧代码上失败：`fm21b_mut.py` 每个变异都贴出失败项
- [x] 开关默认 false（`meshTruthHeights`、`meshAdaptive`）；协议未改（v8 来自服务端）

## 6 整机台架请求（11-25 用户经 AIRC 指示：挪到发版后，已从台架 B/D 撤回；候选锁定 d28c87917 并冻结，本卡工作留在本分支，两键默认关）
- jar 提交号：`45d337603`（分支 `feat/farmesh-client-adaptive`，含服务端 32f28de68），双端同一 jar（dh_ground 通道 8）；优先级低于候选锁定版（AIRC 11-25：台架 B 接在候选回退/动态之后，台架 D 接在光影第一组之后）
- 配置键全集：`meshTruthHeights=true`、`meshAdaptive=true`（服务端同开）、其余保持候选默认（`meshPutQuota=true`、`meshBatchUpload=true`、`meshCells=48`、`meshFadeSeconds=1`、`meshArtAo`/`meshWaterOptics` 按候选卡）；对照组两个新键都 false
- 机位：台架 B（光影 + 低帧率，验到达不卡死）、台架 D（GPU 上传与帧时）；容器专用服出片
- 指标：`/radar_farmesh status` 的 `true columns:` 段与 `adaptive cells drawn by a template`、`DhGroundFrameClock` 的 `true columns taken and laid in`、`true columns' colour steps`、每档顶点数、到片速率、`come -> on screen` p95
- 事先写死的判据：
  1. 本模块渲染线程单帧 p99 ≤2 ms、最大 ≤4 ms（两键开启，60 fps 与 20 fps 以下各一轮）；
  2. 任何帧率下每秒放入量 ≥ 到片速率（`backlog` 不单调增长，`dropped` 不增）；
  3. 开关关闭时帧时与对照组无差（p99 差 ≤0.2 ms）；
  4. 真实列替换与自适应片切换：静态差值图与运动序列 >8/255 的跳变事件为 0（沿用无感切换卡口径）；
  5. 不许用降距离/降画质/关功能达标。
- 台架限制（11-25 两台架回复）：B、D 均为 llvmpipe（0.4–1 fps），判据 1 的 60 fps 与 p99 ≤2 ms / 最大 ≤4 ms 绝对值在两台都"不可测"，需 GPU 机位或用户实机，不计通过也不计失败；B 测整包编译、1 fps 下到齐与 backlog（判据 2）、开/关相对帧时；D 加 `-Dradaraddon.fadeFrameClock=true` 让几何形变摊到 60 帧逐帧连拍（颜色分步按墙钟，低帧率下步数会合并，单列不否决）。速度用 tp 模拟，如实标注。

## 7 风险与未知
- **过渡带缺口（首版已知，AIRC 已接受）**：修正落在 t+1 档且该处在 t 档过渡带内时，t 档带内顶点首版不形变（L0 只在已加载区内，带在 250 m 外，影响小）。L1 接线前必须补。
- 自适应代价只有容器单线程数字（4 核、无 GPU、时间抖动大）；上传与帧时需台架 D。边规则下 t0 每片：3% 分裂 858 顶点（×1.09）、23% 分裂 1280（×1.65，构建 67→89 µs）、74% 分裂 1953（×2.52）。服务端真地形 31% 那一点未在客户端实测，按此插值约 1400 顶点。
- `DhGroundMesh` 未经真实编译，`loadedBox()` 用 `mc.options.getEffectiveRenderDistance()`，与服务端实际已加载半径可能不同（偏小则盒外按正常形变，不影响接缝）。
- 降级级别不同的相邻片，邻片到达后需重建一次（服务端滞回 10 s）；客户端已按"只信每片自身旗标"处理，实机未验。
- 多玩家、专用服、光影下均未验。
