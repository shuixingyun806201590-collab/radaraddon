# FM2-1a：DH 2.4.5 只读地形数据 spike（首报）

- 执行：客户端卡顿与水色会话 · 审查：AIRC · 分支 `feat/farmesh-client-stutter-water`
- 依据：Modrinth 的 DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar（SHA-256 `e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2`，SHA-512 与 Modrinth 记录一致）；请与用户包 bench/pack-jars 那份核对 SHA。只读公开 API；内部实现用 javap/CFR 反编译**读**，不调用。
- 证据级别：本卡结论全部是“读码/字节码”；延迟与对照数字须整机台架跑 `/radar_farmesh dhprobe`。

## 1 接口（公开 API，`DhApi.Delayed.terrainRepo` : `IDhApiTerrainDataRepo`）
| 方法 | 粒度 |
|---|---|
| `getSingleDataPointAtBlockPos(level, x, y, z[, cache])` | 一点 |
| `getColumnDataAtBlockPos(level, x, z[, cache])` → `DhApiTerrainDataPoint[]` | 一列（全精度 1 格） |
| `getAllTerrainDataAtChunkPos(level, cx, cz[, cache])` → `[16][16][]` | 一区块 |
| `getAllTerrainDataAtRegionPos(level, rx, rz[, cache])` → `[512][512][]` | 一区域 |
| `getAllTerrainDataAtDetailLevelAndPos(level, d, x, z, cache)` → `[2^d][2^d][]` | 2^d 格见方，**仍逐列取全精度** |
| `raycast(...)`、`createSoftCache()`、`overwriteChunkDataAsync(...)`（写，不用） | |
`DhApiTerrainDataPoint`：`detailLevel, blockLightLevel, skyLightLevel, bottomYBlockPos, topYBlockPos`（[bottom, top) 一段）、`blockStateWrapper`（isAir/isSolid/isLiquid/getSerialString/getMaterialId）、`biomeWrapper`（getName）。即：**一列 = 若干垂直段，每段一个方块状态 + 一个群系**，不是高度图。

## 2 实现与线程（反编译 `DhApiTerrainDataRepo`、`FullDataSourceProviderV2`）
- 每列：找 level → 以 detail 6 的 64×64 全精度 section 为单位 `getFullDataProvider().getAsync(section).get()`：在 DH 的文件线程池读它自己的数据库，**调用方阻塞到读完**；不触发生成（缺数据返回失败“no data”）；仅遇到损坏数据时它会删掉该条以便重生成。
- 不给 cache 时每列都重读一次 section；区域/细节级查询也是逐列循环 → **必须用 `createSoftCache()`，按 section 成批取**。
- 结论：**不能在渲染线程调**；放本模组自己的工作线程，限速（它占 DH 的文件线程，与 DH 自己的读写争用）。
- 客户端可读：单人档（DhClientServerLevel）与多人客户端（DhClientLevel，本地库）都有 FullDataProvider；level 用 `worldProxy.getAllLoadedLevelWrappers()` 按维度名匹配（与本模组 `WorldMapDh` 同法）。
- 粗精度：公开 API 只读全精度（detail 0）列；DH 远处只存粗档时，这里取不到或要逐列读大量全精度 section——**DH 远处是否保留 detail 6 全精度数据未知，需台架实测**（找到率随距离）。

## 3 来源、新鲜度、状态、失效
- 来源标记：内部 `FullDataSourceV2.columnGenerationSteps`（每列世界生成步骤，可区分 DH 自己近似生成 vs 真实区块）、`createdUnixDateTime / lastModifiedUnixDateTime`——**都不在公开 API**。公开 API 拿不到“这列是不是真实区块来的”。
- “已构网/已绘制”：**没有**。`IDhApiRenderProxy` 只有深度/颜色纹理、清缓存、近裁剪面。数据可用 ≠ 已构网 ≠ 已绘制，公开 API 只能回答第一项。
- 失效：`DhApiChunkModifiedEvent(level, chunkX, chunkZ)` 在 DH 把**真实区块**的更新存盘后触发（`AbstractDhLevel.onDataSourceSaveAsync`），可用作“这块的 DH 数据变了”；DH 自己生成的新数据走内部 `addDataSourceUpdateListener`（非公开），公开 API 收不到。

## 4 本次产出（编译通过，运行待验）
- `DhGroundDhTerrain`：只读适配器（反射，DH 不是编译依赖；~~名字全部对 2.4.5-b jar 用独立程序逐一解析通过~~ **更正 11-25：此说不实**——当时核对的是手抄名单而非源码，源码里 `getDhGroundDhColumnDataAtBlockPos` 是错名（全局改名误伤），台架 C 整机发现；26dbdadaa 修，6b1f8e240 起 `reflect_check.py` 读源码对 jar 逐一解析、进 `workspace.py check`）；`column(level, x, z, cache)` 返回 `DhGroundDhColumn`：found、顶面（最高非空气段顶）、固体顶（最高固体段顶）、顶是否液体、顶方块串、群系名、段数。**未接入网格**。
- `/radar_farmesh dhprobe [间距=8]`（`DhGroundDhProbe`）：以玩家为中心取最近 16/64/256 列，在自己的线程上读 DH，冷/热缓存各一遍计时；对已加载区块的列在客户端线程读真值（WORLD_SURFACE、OCEAN_FLOOR、顶方块、是否流体）并对照：顶面差/海床差的中位/p95/最大、水面一致率、顶方块一致率；结果进聊天与日志。

## 5 台架请求（交远景主线）
山地、海岸、建筑三处各：`/radar_farmesh dhprobe 8`（近处对照）与 `dhprobe 512`（远处找到率与延迟，无对照）；另在同一处等 DH 生成完与刚生成两种状态各一次。记录日志里 `FM2-1a dhprobe` 行。

## 6 不足（公开 API 之外才有的）
来源/生成步骤、时间戳、粗档数据、构网/绘制状态、DH 自生成数据的更新事件。若要这些，只能写带版本检测的可选反射适配器去读内部类（风险：2.4.5 以外版本失效），先不做，等 AIRC 定。

## 7 接入设计草案（AIRC 11-25 要求；不写代码，待 dhprobe 数字与审定）
### 7.1 两条数据流怎么合
- 现状：瓦片在**服务端**出（噪声 + 真值颜色），客户端只画。DH 数据（L1）在**客户端**本地库里（单人档也走客户端 level 的 provider）。
- 建议：**客户端本地修正，不回传服务端**。客户端收到服务端瓦片（L2/L3）后，在自己的“DH 修正线程”上对同一瓦片按其采样点读 DH 列（软缓存、按 64×64 section 成批），得到“修正层”：每采样点 {顶面高、水面高、材质类、来源=DH、DH 的 section 键}；网格建缓冲时按“修正层优先、缺的点用服务端值”合成高度与颜色。理由：DH 库只在本机，回传要新增协议且多人时各家不同；本地修正零协议改动（dh_ground v6 不变）。
- 多人：每个客户端只用**自己的** DH 库修正自己看到的网格；不同玩家看到的远景可以略有差异（各自 DH 进度不同），与 DH 本身的行为一致。服务端出片不变，仍是所有人的共同底。
- 线程与预算：修正线程单独、低优先、每秒列数上限（初定 4096 列/s，待 dhprobe 冷读耗时定），只修“已到达且在视野环内”的瓦片，按距离由近到远；任何时刻都不阻塞渲染线程与出片线程。

### 7.2 缺失与无缝退回
- 一个采样点三态：DH 有（L1）、DH 无（落到服务端 L2/L3）、未查（同 DH 无）。修正层逐点带掩码，网格合成时逐点取用；**一片里可以一部分点 L1、一部分点 L2**。
- 交界无缝：L1 与 L2 的高度在掩码边界上做 1–2 采样宽的过渡（与现在的档间过渡带同法：边界点取两者均值，向内线性），颜色同理；DH 数据后到时整片按现有“淡入”机制（FIRST_LIVE/FarFade）替换，不跳变。
- 失效：订阅 `DhApiChunkModifiedEvent`（见 7.4）→ 该区块所在采样点的修正层作废、重查；DH 自生成数据的更新收不到（内部监听），用“修正层按 section 记查询时刻，N 分钟后若该瓦片仍在视野则重查一次”兜底。

### 7.3 多段垂直结构 → 顶面 + 水面 + 材质（不把悬空结构压坏）
- 从上往下扫一列的段：
  1. 跳过空气；记录第一个**非空气段**为“最高物”。
  2. **悬空判定**：若最高物下方紧接着有 ≥ H_GAP（初定 8 格）的空气，再往下才有固体，则最高物视为“悬空结构”（桥、浮岛、树冠以外的建筑顶棚等）：**不作为地表**，地表取下方那一段；悬空结构交给 DH/原版自己画（我们不覆盖立体几何，FM2 §1.2 原则）。
  3. 树叶：最高物是树叶时，地表 = 树叶下第一个非树叶固体段的顶（与现有 TRUTH_LEAVES 一致：颜色用树冠，几何用地面 + 现有 lift）。
  4. 液体：最高物是液体时，水面高 = 其顶，地表（海床）= 液体下第一个固体段的顶；材质 = 水（并记水深，喂 seenWater 的海床项）。
  5. 雪层等薄层（高度 ≤1 的段）并入其下段，材质取薄层（雪）。
- 材质类映射用 DH 的方块串（getSerialString）映射到我们现有的 GROUND/SAND/SNOW/STONE/WATER + truth 颜色（MapColor 经 BlockState 取，需在客户端线程或用预建的串→颜色表）。
- 采样：一个网格采样点对应 DH 的一列（近档 2 格一点，粗档按格心取一列或 2×2 列取众数/中位），**不对段做平均**，避免把悬崖/海岸抹平。

### 7.4 事件绑定（DH 事件是抽象类）
- 反射不能子类化抽象类（Proxy 只做接口）。选项：a) 加 compileOnly 依赖 DH API（`distanthorizons-api`，与 2.4.5-b 同版本），写一个只在 DH 在场时才加载的监听类（单独类，其余代码仍反射调用它）；b) 运行时字节码生成子类（ASM 在 Forge 环境可用，但复杂）；c) 不订阅事件，只靠定时重查。建议 a；需在 build.gradle 加一行 compileOnly 和 libs/ 里放 API jar（容器编不了全模组，由 Windows 侧构建验证）。由 AIRC 定。

### 7.5 待 dhprobe 数字决定的
- 若“找到率随距离”在 DH 实际绘制范围内（典型 128–512 区块）都高：上面方案覆盖中远距离，L2/L3 只补 DH 之外。
- 若远处找到率低（DH 远处只存粗档）：公开 API 只覆盖近中距离，远处要么读内部粗档（版本锁定反射，风险高），要么维持 L2/L3。
- 冷读 256 列耗时决定修正线程的列/秒上限与是否需要预取。

### 7.6 AIRC 定稿补充（11-25）
- 事件绑定：用 c)（不订阅，定时重查）。核对过：build.gradle 对 DH 没有任何 compileOnly，项目里 DH 全走反射（DhGroundMeshDh、DhGroundDraw、WorldMapDh、ThermalDhDepth、DhSettings），不另开一种。
- **差值即数据**：修正层每片记录 L1−L2/L3 的高度差分布（中位/p95/最大，分“陆地/水/岸线（掩码边界 2 采样内）”三类）与水陆判定不一致率；进 status 与自检文件（DhGroundFrameTimes 旁加一个 DhGroundDhStats 快照）。这是“服务端预测 vs DH”的实机误差统计，也给统一深度合成定 bias（例：预测系统性偏低 4–13 格的问题在这里直接量出）。
- **到达后修正不能跳**：修正后的瓦片重建时，把“修正前所画的高度 − 修正后高度”写进顶点已有的 dh 属性（uv2.x，现用于粗档→本档的 geomorph），并把该片的 arrival 设为当前时刻：着色器按 meshFadeSeconds（1 s）从旧高度连续形变到新高度——与“片晚到淡入”同一机制，几何无跳变。颜色：不能用现有“淡入=粗档 2×2 均值”的路子（那会先糊一下）；改为 CPU 侧把该片纹理块在 1 s 内分 8 步从旧 texel 线性过渡到新 texel（每步一次 12 KB 子图上传，走帧预算），视觉上连续。判据沿用无感切换卡：静态差值图与运动序列 >8/255 跳变事件为 0。
- **2×2 中位 vs 单列（窄岸线）**：例：t0 每采样点 2 格见方 = 2×2 列；一道 1 格宽的沙嘴，四列顶面 {64 沙, 62 水, 62 水, 62 水}。纯高度中位 = 62 → 沙嘴消失；单列取样则随对齐时有时无（档间闪烁）。取舍：**先按类别多数（水/陆）定该点属性，平局取采样点中心那列的类别**，再在该类别内取高度中位——上例 1:3 → 水，沙嘴在该档消失但不闪；2 格宽沙嘴 2:2 平局 → 看中心列，稳定保留或稳定消失。比采样更窄的地物在几何上必然丢失（不同档一致地丢），颜色纹理在更细档仍有该 texel 的多数色（与现有颜色分辨率规则一致：几何可粗，颜色不粗）。不对段做平均：悬崖两侧不会被拉成坡。

### 7.7 FM2-1b L1 适配器（11-25，b17cda02a，未接渲染）
- `client/DhGroundL1`：`runs()` 把 DH 段（顺序不定、顶不含）转成 `DhGroundSurfaceRule.surface()` 的自上而下段，空隙补 AIR；`kind()` id→6 类；`sample()` 水陆多数（平票取中间柱）+ 同类下中位数（不取平均）→ `Column(from=L1)`。
- 证据：编译通过；模块离线 `tools/ai/farmesh/modbench/L1Test.java.txt` 11 项全过（含 §7.6 沙嘴、平票、中位）；运行待验。
- 下一步（等 dhprobe 三处数字 + AIRC 放行）：DhGroundDhTerrain 出段→surface→Column→`DhGroundTruthApply.apply`→换入 HAVE、标脏、dh 属性 geomorph、颜色 8 步淡入、积压进 status。
- 已知边界（服务端 §3e，d4cb2ece3）：1–2 格厚、下有 ≥8 格空气的天然洞顶按悬空处理（L0 对 FULL 不一致 0.4%），L1 同规则同表现，不调参。
- L1 接入接口（客户端网格构建会话 feat/farmesh-client-adaptive@28dd6b82c 定）：`DhGroundMeshTruth.offer(int world, DhGroundTruthApply.Column c)`，world = `level.dimension().location().hashCode()`，from=L1，任意线程可调，队列满（32768）返回 false 自己计数；仅 meshTruthHeights 开时消费，逐点 L0>L1>L2。本卡只负责投列（DhGroundDhTerrain→DhGroundL1→offer），等台架 C dhprobe 数字与 AIRC 放行。

### 7.8 dhprobe 整机数字（台架C，jar 26dbdadaa，整机台架已验）
- 山地 jagged_peaks 8896,-7920（离到访点 ≥7.6 km）：
  - 到达 8 分钟：dhprobe 8 找到 256/256，256 列冷 63/42 ms、热 8.7/5.9 ms；对已加载：顶面差中位 0 / p95 1 / 最大 9，水面一致 97%，顶方块一致 94%。dhprobe 512 找到 16/25/52；256 列冷约 1.5 ms/列。
  - 60 分钟（DH 库仍在长）：dhprobe 512 找到 16/64/252；256 列冷 1.8 s（7 ms/列，DH 后台生成争用，比刚到慢 4 倍），热 0.5 ms。
  - 找到率随距离（DH SQLite）：8 分钟 0–1024 100%、1024–1280 74%、1280–1536 18%、更远约 0–14%；60 分钟 0–4096 每档 100%。任何时刻“仅粗档”为 0%：公开 API 的覆盖等于 DH 已生成的范围。
- 海岸 beach 7088,5648（到达 8 分钟，bench/fullbench-c-results@3d568294e）：dhprobe 8 找到 256/256，冷 49/38 ms、热 0.3/0.4 ms，顶面差 0/0/0，水与顶方块一致 100%；dhprobe 512 找到 13/13/40，256 列冷 578/533 ms；找到率 0–512 100%、512–768 93%、768–1024 21%、1–3 km 0、3–4 km 1–15%；仅粗档 0%。海岸“生成完”、建筑两态按用户指示挪到发版后。status 的深度未知段为空：resetstats 后台架静止、无新片到达，计数为 0（台架B 有新片时报过各档 0.0%），不是缺陷。
- 探针两处统计缺陷（已修，本提交）：① 海床差在无水山地中位 108：DH 的 isSolid 是“碰撞箱非空”（javap 核过：`!getCollisionShape(EmptyBlockGetter, ORIGIN).isEmpty()`），雪层、细雪、草等为非实心，solidTop 取到深处；海床差现只在两边都有水时统计。② dhprobe 512 把客户端持有的空区块当已加载（顶面 = 世界底，差 127）：顶面 ≤ 最低建筑高度的列跳过。
- 对 L1 的含义（待海岸、建筑两处数字齐后定稿）：读取要放在工作线程并限速（生成争用时 7 ms/列）；只在 DH 已生成范围内用（找到即用，找不到不计）；DhGroundL1.kind 只对 ≤1 格的非实心段按空气处理，厚段一律按实心，不受 isSolid 的雪层问题影响。
