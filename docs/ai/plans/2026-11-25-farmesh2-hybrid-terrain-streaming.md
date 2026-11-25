# FAR-MESH 2.0：混合真实地形流式引擎、DH 协同及帧时间稳定性

- 日期：2026-11-25（SGT）
- 状态：架构评审 / 待验证计划；**不是已经实现或完成验收的功能**
- 用户实机反馈：高速飞行时 FAR-MESH 与 Distant Horizons（DH）无法相辅相成，出现巨大裂隙、孤立区块/地下剖面、近远海色断层；地形预测与实际地形相差甚远；平均 FPS 尚可但约每秒一次明显卡顿，最低帧严重受损。
- 实机截图可见两组 HUD：63 / 最低 5 / 平均 64，34 / 最低 3 / 平均 41；截图未定义“最低”的采样窗口，**不是经过标准计算的 1% low 或 0.1% low**。用户未明确截图对应 jar SHA、光影开关、硬件瓶颈及各分支合并状态，须复测，不应将截图全部归因于最新某个提交。
- 基线：`feat/farmesh-after-freeze@f7aaf6330a5553e136f02f1823d112d3d02c98fc`；另审 `feat/farmesh-client-stutter-water@882f0ce05a856491df7bfed4c56aa72086df690e`、`feat/farmesh-srv-throughput@d6dda0c13dbcdb4af2758d489572dd21be1827ea`、冻结 `feat/farmesh-freeze-1124@777191339b3f399cfcd8954606ff090506e8710b`。分支 HEAD 是提交文档前查询结果，具体源码审查覆盖各自前序提交，不能假定三分支所有修正已集成。
- 评审方式：静态源码、任务记录和用户实机反馈。未独立编译/运行/性能测量；DH API、GPU 新方案均需 spike。
- 总评：技术潜力 9/10；目前实用成熟度约 4/10（主观评级）。不能用静态画面证明成熟。**不废弃 FAR-MESH，而是将其从独立预测渲染器升级为真实地形优先的 DH 补全层。**

## 0. 产品约束与优先级

用户的目标不是让 DH 退出，而是与 DH 共存，保证高速飞行的连续远景、真实地形及稳定 low FPS。此前无感 LOD 设计明确不放宽像素阈值、不随意降参数。以下约束必须保留：
- 不通过关闭 DH、加浓雾遮裂缝、减少既有视距或整体降低清晰度来宣称修复。
- 不以“默认关闭”回避功能质量；实验开关仅作安全回退/A-B，不能作为最终兼容答案。
- 不把额外线程数量、平均 FPS、静态截图或软件渲染台架成绩直接当作性能完成证明。
- 没有可靠高精度数据时，优先保留可用粗层覆盖，透明标记预测来源；不冒充已生成真实地形。避免把预测地形用于碰撞、导航判定、射线命中等游戏逻辑。
- 在 FM2-0 卡顿取证和 FM2-1 数据/覆盖正确性门禁前，暂停新增可选天空、云层、反光美化；保留用户认可的既有日落效果，避免无关回归。
- 目标为 Minecraft 1.20.1 当前 Forge / DH 2.4.5 / Embeddium / Oculus / BSL 组合，锁定实际测试版本；不硬编码依赖 VS 的地形数据逻辑，便于以后迁移物理引擎。

## 1. 根本原因：三个不同问题不能靠同一层补丁解决

### 1.1 数据精度不足（可确认的源码事实）

`DhGroundMaker` 目前默认使用 `random.router().initialDensityWithoutJaggedness()`，经列缓存后对 y 二分找到粗略顶高；默认不使用完整 final density。它的目标是快速估计噪声地形，不是原版生成后真实表面。
- `meshFinalDensity` 和服务吞吐分支的 `meshFinalDensityCoast` 是已有实验，不要另造相同开关。后者只在粗略高度距离海平面 24 格内细算，仍会遗漏粗猜本身错误的岸线。
- `scan()` 以粗略高度为中心限制搜索范围，采用固定 CELL_Y=8 的 y 向采样与插值；未完整复现 NoiseChunk 的所有 x/y/z 网格插值、aquifer、生成设置和材质过程。不能把 finalDensity 单点符号直接等同于原版最终地表。
- `DhGroundTile` 现为 8×8 单元 + 一圈边界采样，较近档单元本身已很宽；`DhGroundMeshMath.corner()` 对单元中心做角点平均/可选曲线近似；`bumped()` 添加程序化几何起伏。真实坡度、山脊、小岛和窄河即使在高度采样准确时，也可能在重建阶段消失。不能靠加随机起伏补回真实地形。
- `DhGroundTruth` 目前读取已加载区块的最高方块/树叶/水/雪等颜色；`DhGroundTile.withTruth()` 仍使用原 heights。**真实颜色并未替换预测几何。**
- `DhGroundColours` 用高度、海平面及群系推断水域/材质；`DhGroundMeshBuild` 给低于海平面的地面铺独立水面。这不能正确代表所有真实陆地、水体、湖泊、河流及海岸。
- 冻结卡中报告样本精度与最终网格精度是两回事：final density 样本 P95 曾为 3；近档最终 mesh 与区块差约 5 格，粗档约 12 格。角点平滑还会放大误差。新扫描、曲线改法待实机验收。

### 1.2 覆盖与合成不足

`DhGroundCover` 已有父子瓦片保留（替代瓦片 live 前保留旧层），这是正确机制，应保留。但它主要管理本模组内部瓦片，不能知道每一块真实区块和 DH 网格是否**真正绘制到屏幕**。
- `DhGroundMeshDh` 读取 DH 深度纹理与反射获得的投影 near/far，第二次绘制 FAR-MESH 去遮地下墙。最新分支还在修正原版加载方形边缘的切面。
- 这些是后期遮挡修补，不是地形来源和几何边界统一。两个来源高度、岸线、采样密度不一致时，仍可能有空洞、地下剖面、重叠/Z-fighting。
- DH 数据可用、DH 区域已构网、DH GPU 已驻留、DH 此帧实际绘制，是四种不同状态。单看距离、区块已加载或深度纹理的有无不足以确定覆盖权。
- 光影 SP-B 在光影主要合成后使用场景与 DH 深度进行补绘；此路径不是完整 G-buffer / 阴影 / 大气集成，云和海水的覆盖仍存在局限。
- 不能把真正的复杂几何（悬崖、洞穴、建筑、浮岛、桥梁）用单层高度场完整表达。近景由 vanilla/DH 保留其几何，FAR-MESH 以表面近似兜底，不能强行用高度场覆盖真实立体几何。

### 1.3 帧时间不稳定

最新 stutter 分支已加入 `DhGroundFrameClock`、后台颜色构建、部分 VBO 复用等；这些是进步，不能在重构中丢掉。
- 已审查的前序实现 `DhGroundMesh.tick0` 周期性 rings/ask；最新分支已经进一步优化 ring 等价算法（提交 882f0ce...），应先取最新实测而非假设旧实现仍在。
- `DIRTY[tier]` 和相邻档 DIRTY、fill、READY、STAGING/LIVE 切换依然是潜在大范围重建/上传路径；部分网格 hash 相同可复用，但仍可能形成任务、分配、缓存及切换峰值。
- upload 的 1.5 ms 预算是检查时钟的软预算。前序代码至少执行一次颜色处理及上传，然后检查时间；GL 上传调用不能由 Java 计时器中断。若驱动等待旧资源，仍可能产生尖峰。
- 整档 swap、资源释放、纹理槽更新、同步 GL 查询/读取、DH 第二遍绘制、后台与 DH/VS 争抢 CPU、GC、驱动同步均是候选原因。**用户所见约每秒卡顿的真正原因尚未量化，不允许凭周期猜测直接下结论。**
- 服务端 `DhGroundQueue` 已将 FIFO 改为运动方向优先，4096 上限、10 s 撤回、取任务时耗预算。同步锁内线性遍历选最佳是扩展风险，不代表已测得瓶颈。

## 2. FM2-0 [P0]：先做逐帧因果取证与合并基线

- 固定同一 jar、世界 seed、相同 DH/原版距离、相同航线、同一 JVM 和硬件。记录三条开发分支的合并 SHA；freeze 和当前集成各做一组，保留现有实验开关状态。
- 对比 A: DH only；B: FAR-MESH+DH（目标）；C: FAR-MESH only（诊断用，不是发布方案）；D: BSL+DH vs BSL+DH+mesh（独立矩阵）。分别测冷缓存、热缓存、飞行、静止转向、急降、世界切换。
- 使用当前 `/radar_farmesh resetstats`、`status`、`holes` 及 `DhGroundFrameClock`；首先验证命令在最终合并版确实可用。
- 将帧时间原始序列与事件时间线关联：tick/rings/asks、数据到达、cover 结果、CPU build、纹理上传、VBO 上传、GPU fence 未就绪、tier swap、资源释放、DH render、afterPack composite、GC、CPU 调度及服务端生成。单次最慢帧各事件用统一 monotonic clock。
- 用 JFR/async-profiler（CPU、wall、allocation、GC）结合 GPU timer query（异步读取，不为测量强行 glFinish）与外部帧时间记录。记录 backlog/bytes、每帧覆盖空洞、实际可见的 LOD；不在热路径频繁打印大量文本。
- 统计 median、P95、P99、P99.9 帧时间、1% low 与 0.1% low（文档统一口径，如最慢相应比例帧时间均值的倒数）、>33/50/100 ms 尖峰次数及最长连续卡顿。最低单秒 FPS 单独记录，不替代 low。
- 输出最慢 20 帧的归因，以及“mesh off/on 是否确实增加尖峰”的证据。若 GC/原版/DH 本身也卡，给出对照而非全部怪给 mesh。
- **门禁**：能够稳定复现并解释主要尖峰，且后续优化用同一基线证明改善；不以调高上传预算换掉卡顿。不能把纯软件渲染台架 P99 等同于用户真实 GPU。

## 3. FM2-1 [P0]：Terrain Data Broker + DH 数据复用（第一项技术突破）

统一以世界/维度/生成版本/空间 tile 与 revision 为键，保存四级来源：
- L0 真实已生成区块：真实表面、材质、流体、玩家地形修改；包括已加载区块的快照与已保存的权威数据。读取 unloaded 区块必须通过安全的既有存储/API，不能在渲染线程或物理线程强制加载/生成。
- L1 DH 已有地形数据：复用 DH 已记录的垂直列/材质与可用精度。来源可能是 DH 近似生成或过时数据，不能将其等同于 L0；保留版本、来源、实际覆盖、置信度、更新时刻。
- L2 精确基础世界生成器：仅用于尚未有权威数据的区域，明确不包含玩家修改、完整装饰和结构。
- L3 现有粗略预测：临时覆盖未知远区。不得覆盖更可靠、适合当前误差预算的已有数据。

### 3.1 DH API spike（先证明能读、能覆盖，不假设接口存在）

- 在锁定 DH 2.4.5 jar 的 API/Javadoc 和源码中核对 `IDhApiTerrainDataRepo` 或等价地形数据查询接口是否可用、线程约束、查询粒度、坐标体系、数据来源与可用性标志；外部公开 API 文档可能不对应本版本，当前未验证实际接口签名。
- 实现最小只读适配器，选择已生成的山地/海岸/建筑区，提取 DH 列顶面、垂直实体段、水体和材质，和真实区块对照。测 16/64/256 列查询延迟、缓存、批量查询能力；不能阻塞渲染线程。
- 不直接对 DH 活跃数据库文件进行任意同步 SQLite 查询或写入；先用官方公开接口。若公开接口不足，评估带版本检测的可选适配器，在 DH 更新/构网事件上获取必要元数据；失败则明确降级，不擅自关闭 DH。
- 测 DH 是否提供实际绘制覆盖/网格 ready/revision；若只有地形数据，没有渲染驻留状态，分离数据 adapter 和渲染 coverage adapter，不用单纯的“已存数据”代替 ready。
- 若 DH 可提供完整且可靠的渲染/数据注入接口，可额外探索“由 DH 消费共享预测数据”而非双重渲染；这只是 spike，不假设 DH 已有可用接口，不向 DH 存储伪造权威数据。

### 3.2 真实地形反馈升级

- 扩展当前 color-only `DhGroundTruth` 为高度+材质+独立水面/水深+有效性掩码+revision 的 surface snapshot；已生成区域必须优先真实数据。
- 不能粗暴覆盖某格高度而留下相邻角点、岸线或父级数据不更新。邻接边界和祖先层按脏区域更新。
- 将玩家建造、地形修改、区块完成生成/卸载作为可合并的失效事件；不对每次方块变化同步重建所有远景。
- 只在 server main thread 读取必要世界快照，后台处理不可变数据；沿用不强制加载区块的原则，严格限制主线程采样时间及数量。
- 定义 surface schema：世界水平对齐采样点、地表高度、有效性、材质类别/颜色、流体类型与水面高度、误差范围、数据来源和 revision；必要时保留 min/max 与多层/结构提示。协议变更须单独版本管理，不能静默破坏当前 dh_ground v6 握手。

## 4. FM2-2 [P0]：Noise-Only Terrain Baker（第二项技术突破）

目标：对未知区域得到准确的**基础噪声地形**，而不是把完整 Minecraft chunk generation 搬进 FAR-MESH。
- 首先用当前版本 `NoiseBasedChunkGenerator.getBaseHeight/getBaseColumn`（实现时核对映射及签名）作为基础生成参考；真实生成完成的区块另作 L0 参考，不能混为一谈。
- 建立 benchmark：rough / finalDensity 现版 / coast / base API / 新 baker，在固定 seed、不同生成器设置、海岸、河谷、山脊、雪峰、平原等区域同一列取样。
- 验证复用 `NoiseChunk`/原版生成器网格求值的可行性，严格处理由 NoiseSettings 决定的 cell 大小、x/y/z 插值、密度节点和 aquifer/流体。不能硬编码 CELL_Y=8 或只求单列 y 方向插值当作等价实现。
- 批量相邻列：共享噪声格点、2D climate/column 中间量、同区域多档采样，减少每点重复执行函数树。对 mod/datapack 的非原版函数保留合法 fallback，不能仅凭有限样本证明任意节点都与 y 无关；须有准确性校验、限制缓存生命周期。
- 第一版优先生成真正准确的 base surface 与水面；surface rules/biome 色彩为单独阶段。树木和结构不冒充真实，若有已生成数据由 L0/L1 覆盖。
- 用预算受控的离线预烘焙或冷区后台生成；同 tile 任务去重，资源紧张时延后细节，不新增同步 chunk load；高精度开销过大则优先关键区域与真实/DH 缓存，不将所有 64 km 区域完整噪声计算。
- 地形采样与重建误差分开报告：A 原始采样 vs 同列 base API，B base API vs 生成完成区块，C 最终重建网格 vs 选定权威表面。不能用其中之一代替全部。
- 初始精度目标：近档基础采样 P95 ≤1 格；L0 同一已记录采样点保持原始高度零误差（不代表低分辨率三角形每处都精确）；按海岸误判率、山脊高度、最大误差和每片 CPU p95/p99 评估。无法达标则保留比较结果、定位限制，不得任意改低阈值。

## 5. FM2-3 [P0]：Terrain Pyramid + CoverageManager（第三项技术突破）

### 5.1 统一多分辨率数据

- 固定世界坐标对齐的层级采样网格；粗层与细层共享边界样本、来源/revision；粗级由可用精细数据按有明确定义的误差规则聚合，未知区先由 baker/rough 生成粗层并允许细层后到。
- 研究 residual pyramid：`H_fine = Upsample(H_coarse) + residual`。残差来自更准确的数据，而非随机生成地貌；粗层更新后重新计算/版本化相应残差，防止父子失配。可先用无损短整型/量化误差界内残差比较传输和显存，再决定是否正式采用。
- 每个 cell 保留 min/max/几何误差、地表类别和水域边界置信度；复杂山脊、狭岛、河流和海岸按误差优先细化，平原/海面保持低成本。均值仅是一种聚合，不能削掉所有关键峰；极值也不能直接当整格高度，避免制造尖峰。
- 高度和色彩分辨率解耦；按屏幕投影误差控制细节。遵守已有无感 LOD 卡的像素要求，先报告可行预算，不自行放宽。
- 保留世界精度与相机相对坐标，避免远距离 float 抖动；统一 curvature 变换在适用范围内的几何/深度比较，不能只弯 FAR-MESH 让与 DH 交界断开。

### 5.2 覆盖所有权与交接

建立 `TerrainCoverageManager`（类名建议）扩展现有 DhGroundCover 的 live 规则至 vanilla / DH / mesh：
- 每区域独立记录数据来源与 GPU residency：requested -> available -> built -> uploaded -> live -> retiring。真实数据可用不等于真实区块/DH 已经显示。
- 替代区域只有当细节实际 ready 且完整覆盖时才能撤掉旧层；在新区域冷启动时优先准备最粗常驻层，动态飞行可延长覆盖缓冲环。禁止为了精细而让海平面雾盘替代真实存在的陆地。
- 对真实几何优先：FAR-MESH 只补缺失区域和 DH 之外的延伸。在实际共享地形边界处采用统一高度/岸线、边缘顶点约束和有限宽度 geomorph；对不能共享拓扑的 vanilla/DH 用经过验证的过渡合成而非盲目压平真实立体地形。
- 明确剖面处理：原版未加载区块边界与 DH section 的侧墙，不能仅通过大范围深度覆盖掩盖；需要识别实际有效外表面与切面，保留近处正常悬崖。若无法修改对方 mesh，保留现有 depth cover 作为兼容兜底并验证不盖真实近景。
- 解决 z-fighting、海面高度差、颜色接缝、法线与材质层级；分别测试静态边界、替换动画和高速运动。不能只用 holes=0 的内部计数宣布与 DH 无缝。
- 逐块读回/对照来源颜色 debug overlay 和 coverage revision（仅调试），让测试者能判断眼前是 vanilla、DH、L0/L1 mesh 还是预测层。
- 设计/测试重点：世界负坐标、z=0 跨片、高低海平面、升降改变 LOD、回头飞、传送、新维度、内陆水体、近岸、悬崖、用户已修改地形，光影与无光影分别验收。

## 6. FM2-4 [P0]：GPU Geometry Clipmaps / 增量瓦片（第四项技术突破）

不强制一次性重写：先修实测尖峰，后做结构 spike。目标是**固定网格拓扑、增量数据更新、非阻塞提交**。
- 第一轮保留现有 tile 和 VBO 路径，将 dirtiness/缓存按 region/part 而不是整档管理；用不可变快照与代际 token 取消过时构建，限制 worker 并发、READY/backlog、纹理更新、释放操作和内存。已存在的 VBO/part 复用必须保留。
- 新路径采用 nested regular grids / Geometry Clipmaps 或有同等增量能力的 CDLOD 实现，GPU 高度纹理/缓冲取样；相机跨格移动只更新进入范围的条带/页，世界坐标稳定，避免稳态全档顶点重建。切换时按旧覆盖 live 规则，不允许空窗。
- 地形细节残差、材质与水域可以使用 page cache / texture atlas；先完善已有纹理槽，只有数据/显存规模证明有必要再引入虚拟纹理，不因新名词增加无谓复杂度。
- GPU 资源：预分配稳定缓冲池、多缓冲/PBO、按实际 OpenGL capability 探测可用 persistent mapping / sync fence。轮询 fence 不等待，未就绪则延后更新并保持当前有效覆盖；正确保留旧资源至 GPU 真正不再使用，避免复用仍在飞行的 buffer。不能承诺消除驱动所有阻塞。
- 每次上传的字节/页数和工作量上限 + 动态预算；避免“至少传一个无论预算”导致单次巨大上传。分片、限队列、背压、旧 coarse 优先；避免在热路径 glFinish、同步读回 GPU，核对水面光照采样等是否涉及读回。
- 实现批次/region culling、可见范围优化，测 DH 第二遍绘制成本及带宽。不能仅凭减少 draw call 宣称 low 改善。
- Forge/Oculus/Embeddium 的 GL 状态和 FBO 兼容是前提，禁止绑定 FBO 0 破坏既有主 RT，按已有 ShaderPipelineCompat 约束恢复状态。平台能力不足时保留兼容的 bounded legacy 路径。
- 对比现有 mesh、增量 part VBO、GPU clipmaps 三方案：CPU build/upload p99、GPU elapsed、VRAM、每帧上传字节、覆盖错误、画面误差和 1%/0.1% low。以实测决定采用哪条，而非无条件锁定 GPU 大重写。
- 稳态运动目标：无整档 VBO 重建/上传；资源重建仅在确有拓扑/设置/世界变化时发生并仍受预算限制。

## 7. FM2-5 [P1]：高速数据调度与多人共享

- 在 `DhGroundQueue` 现有 best-first 基础上，以预计进入可见范围时间、当前覆盖是否缺失、屏幕误差、数据源/计算成本和客户端 backlog 排序。避免所有细档请求挤掉兜底覆盖；先确保 coarse ready。
- 预取根据实际相机/载具速度和方向，预测 1–3 秒起步并按实测生成/网络/上传延迟自适应；急转时重新排序，取消不再需要的任务，优先处理可共用区域。
- 评估队列同步线性扫描成本；需要时改分桶/有界优先队列及周期重排，不能使用优先级变化后不重排的静态堆导致错误顺序。
- 多玩家按 world/generator fingerprint/tile/version/source 合并 in-flight 任务，分别管理各用户网络和时限；全球总预算与每人公平配额，避免多人飞行抢占主线程、DH、VS。
- 磁盘缓存区分预测和真实、带 seed/维度/生成器及数据版本、revision、失效和空间容量；不得将预测永久写成真实。验证冻结版已存在的磁盘 stamp/重启命中机制及异常恢复。
- 网络压缩用高度残差、材质调色板、按需更新和 revision，限制大包及客户端积压；不发送世界 seed 到不该获知的客户端。带宽预算和 OP/服务端防滥用约束必须保留。

## 8. FM2-6 [P2]：大气/海洋/光影（核心门禁通过后）

- 保留用户满意的日落作为回归参考，统一太阳/天气/高度/距离驱动的空气透射和散射模型（轻量解析或 LUT），避免白天/夜晚/雨天各自堆亮度特判；不能用浓雾掩盖缺失地形。
- 近/中/远海洋分级：统一流体高度、材质语义、光照和反射；近段匹配 vanilla/DH/BSL，远段用低频法线与大气透射，避免青/蓝/灰三段硬边。
- SP-B 作为兼容路径保留；单独 spike BSL/DH 版本专用渲染接入（共享投影/深度、适当 G-buffer 或合成阶段）；不得把接近色调说成真正共享光照/阴影。不能承诺所有光影包可无修改兼容。
- 夜间地平线白带、雨天亮带、日落暖色、云遮挡、曲率截断以及昼夜曝光连续性都做实机回归。截图只能证明对应版本和场景。

## 9. 实机验收门槛（候选，先冻结基线；不是已实现的数据）

| 指标 | 目标 |
|---|---|
| DH only vs DH+FAR-MESH 平均 FPS | 损失 ≤10% |
| 1% low / 0.1% low | 损失 ≤10% / ≤15%，并报告完整帧时间分布 |
| 额外客户端 CPU 帧时间 | P99 ≤2 ms（项目目标）；CPU 与 GPU 分开 |
| 本模块新增 >50ms 卡顿 | 同航线无可归因于 FAR-MESH 的事件；不能要求消除原版所有长帧 |
| 近档 base 高度采样误差 P95 | ≤1 格 |
| L0 权威同位置原始采样 | 高度、流体分类准确；单独报告简化重建误差 |
| 巨大可见裂隙/异常暴露地下墙 | 验收航线 0；区分真实悬崖 |
| LOD/DH 交接 | 无明显跳变、缝隙、闪烁、错误遮挡；参考原 seamless-lod 像素门限并记录实际差分 |
| 稳态飞行 | 100/250/400 m/s，h100/400/700/2000（按海拔/离地高度记录），冷/热缓存与急转/升降 |
| 多人 | 1/4/8 玩家或独立实际客户端，记录服务端 MSPT p95/p99、线程 CPU、内存、带宽及 VS 物理 FPS |
| 稳定性 | 至少 30 min 连续飞行（加长距离/跨区域/重登），无无界缓存增长、GL 错误或资源泄漏 |

- 固定同场景同配置：不要为了通过性能测试更改渲染距离、关闭 DH、改变雾或临时减少分辨率。
- 实际输入为用户 VS 载具飞行而非仅移动盔甲架/相机；同时保留可自动重复的无 VS 台架，明确两者差异。
- 分别在真实 GPU、独立服务器和单人集成服务器测试；台架 JDK/Gradle 构建限制单独报告。测截图中的高度 578/706 附近、夜间和日落，保持参考。
- 可见裂隙的空间/时间定义需要先冻结，例如实际可见地形覆盖区域有非合法天空/雾底空白或错误剖面；以覆盖 source overlay、深度、实际逐帧视频相互验证，不能用全图暗像素计数代替。
- 若目标因 DH API/硬件或数据误差存在不可兼容条件，记录失败、可行替代及需要用户选择的真实权衡，不擅自更改用户要求。

## 10. PR 顺序、分支管理、开发者执行清单

并行开发建议从最新 FAR-MESH 分支合并三条已有工作，建立独立的 `feat/farmesh2-core`（仅建议，本次不创建）；每步可回退并保持现有稳定功能。
- [ ] FM2-0：合并基线、真实 GPU 同航线 A/B、慢帧因果时间线；定位每秒尖峰。
- [ ] FM2-1a：DH 只读数据/覆盖接口 spike，输出可用性、精度、吞吐和 API 约束；不能靠禁用 DH。
- [ ] FM2-1b：Terrain Data Broker、真实高度/水域/材质更新、来源/revision 与缓存一致性。
- [ ] FM2-2：base API benchmark + 批量 NoiseChunk 等价 baker，精度与成本门禁。
- [ ] FM2-3a：对齐多级地形、误差与残差金字塔，消除伪造几何细节。
- [ ] FM2-3b：CoverageManager、DH/vanilla 接缝、水面高度和实时驻留交接，真实截图/视频回归。
- [ ] FM2-4a：按实测先修上传/资源/GC/周期任务尖峰，建立受控 incremental part 路径。
- [ ] FM2-4b：固定 GPU 网格/高度数据 spike，与旧路径量化对照后选择，不盲目推翻已经工作的部分。
- [ ] FM2-5：高速度预算、多玩家共享、磁盘/网络与服务端 MSPT。
- [ ] FM2-6：在核心验收后才统一大气、海洋和 BSL；保留冻结版日落对照。
- [ ] RELEASE GATE：全部真实硬件/多人/光影和实际 VS 载具场景达标；发布前明确协议版本、默认开关和回退说明。

建议分阶段提交，不把地形生成、网络协议、渲染管线和大气效果混入一个巨大 PR。当前静态评审的最佳工程选择是：**先验证 DH 数据复用与帧时间归因，再做真实高度替换和精确批量生成；固定 GPU 网格与多级残差并行 spike，最终用实机证据决定采用。**

## 11. 源码与参考

项目路径（各分支均以实际存在版本为准）：
- `src/main/java/com/yourname/radaraddon/dhground/DhGroundMaker.java`
- `DhGroundTruth.java`、`DhGroundTile.java`、`DhGroundMeshMath.java`、`DhGroundColours.java`、`DhGroundColumnCache.java`
- `DhGroundCover.java`、`DhGroundQueue.java`（吞吐分支）、`DhGroundServer.java`、`DhGroundDiskCache.java`
- `dhground/client/DhGroundMesh.java`、`DhGroundMeshBuild.java`、`DhGroundMeshDh.java`、`DhGroundMeshAfterPack.java`、`DhGroundMeshColours.java`、`DhGroundFrameClock.java`（stutter 分支）
- `docs/ai/tasks/2026-11-23-farmesh-sample.md`
- `docs/ai/tasks/2026-11-24-farmesh-freeze.md`
- `docs/ai/tasks/2026-11-24-farmesh-seamless-lod.md`
- `docs/ai/tasks/2026-11-24-farmesh-shaderpack-b.md`
- `tools/ai/farmesh/`、`tools/ai/farmesh_flow/`（相关分支）、bench-pack。

外部技术参考方向（实施时核对版本与授权）：Geometry Clipmaps / GPU-based Geometry Clipmaps（Losasso & Hoppe 2004；Asirvatham & Hoppe 2005），CDLOD（Strugar），DH 官方 API terrain repository 与当前 Minecraft NoiseBasedChunkGenerator/NoiseChunk 映射。这里是成熟算法的参考与待验证 API，不声称已在本项目跑通。

本文件是 ChatGPT 对 FAR-MESH 的评审、根因逻辑、设计建议、优先级和验收计划；**不代表修改了功能代码、完成构建、合并开发分支或已经修复用户问题。**
