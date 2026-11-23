# ZONE-1 单控制区：新开战役只有一个大战区（不规则多边形，约等于旧四区之和），区内 10 个节点

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：第 3 版（11-23）：在第 2 版的形状上加了三条：区的边线在海里；节点离边线至少 384 格；区参数可调，并在世界第一次开服时锁进世界文件（3.6）。三角形实现怎么迁移见 3.7。第 1 版（三角形）的实现结果留在第 6 段作记录
- 来源：[PL-028](../plans/PL-028-campaign-single-zone-20261123.md) 第 7 段。用户 11-23 原话：
  - "1甲 2:3KM 离出生点5KM 4推荐 5按推荐分步来"
  - "3 城镇不算节点 按推荐配比 先写ZONE-1"
  - "反正不一定是必须是3角形 不规则也行  在此区域中是一个超级大陆 这一个控制区会和之前四个控制区的面积加在一起差不多大"（TERR-0 结果后，记在 PL-028 第 7 段）
  - "控制区边界在山地会出现浮空的话 边界就不能存在山地 差不多就是控制区的边界一定是海 去过渡内外"（整合会话 11-23 转达）
  - "反正 主要是为了城镇服务 其次 大多为平原 为了AI坦克单位能正常平原战"（11-23，城市会话收到）
- 执行：Claude Opus 5.5 / 高（ZONE-1 实现会话 session_01AcTM7Q1pPZt42TiAFSQSZb，整合会话 11-23 改派）；审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP（用户省 token，不开审卡，核对交付后合线）；设计疑问问城市会话 session_01AcTM7NdPFY1eKXYn8Ctwzm
- 基线：`integrate-20261014@9d2a71e51`｜分支：`feat/zone1-single-zone`
- 技术卡：已查，无直接相关；[TK-017 容器真游戏](../../../工作经验/tech/TK-017-real-game-test-in-container.md)用于实机验
- 不许碰：
  - Registry ID、主通道；
  - 已有存档键（只追加）；`CampaignNode`、`CampaignRegion` 的存档格式；
  - 各处按 4 个区开的数组长度（`ZONES = 4` 不变）；
  - 世界生成（那是 TERR 系列）；城市规划器（`campaign/city/*`）。
- 不变量：
  - 旧档 4 区不动：没有 `layout` 键的存档按原逻辑运行；
  - SavedData 只追加，不改旧键；
  - 不在主线程大量调生成器取地形高度（[CAMP-PERF](2026-11-23-camp-perf.md)）：节点选址沿用现有路径，不新增主线程取高度。（第 1 版的"挑象限只列 `region` 目录"随三角形作废。）

## 1 目标与玩家可见结果
- 新开的战役只有一个控制区：一块不规则的大区，面积约等于旧四个区之和（590 km²），在世界原点外某个象限的方向上。
  - 它离原点最近的地方是 5 km。
  - 区内将来是一块"超级大陆"，大部分是平原，给城镇和 AI 坦克的平原作战用（TERR 系列负责地形，本卡只定区）。
  - 区的边界是海：多边形的边线落在一条约 512 格宽的海带正中，区内一侧 256 格、区外一侧 256 格。区内外的地形过渡都放在这条海带里（TERR-1 做，本卡只定边线和常量）。
  - 节点离边线至少 384 格，不会落进海带。
- 第 1 版（已作废，原文保留）：直角三角形，两条直角边各 3 km，斜边中点离出生点 5 km。
- 区内共 10 个节点：防空 4、雷达 2、打击 2、岸舰 1（区内没有海岸就换成防空）、工兵补给点 1。首都和镇不算节点（它们的入区是 ZONE-2）。
- 大地图上只显示这一个区。
- 已经在跑的旧战役照旧是 4 个区，一点不变。

## 2 已证事实（`integrate-20261014@9d2a71e51`）
- 开战役：`CampaignRuntime.initialize`（约 86–94 行）建 4 个 `CampaignRegion`。
  - 每个区是 12 个顶点的多边形，中心在出生点外约 ±10 km，半径 6200–7800。
  - 区里带排除圈：出生点 3000、玩家床位 2000、AI 禁入区。
- `CampaignRegion`：
  - 顶点数组固定 12 个，存档键 `x0..x11`、`z0..z11`；
  - `contains` 是普通的点在多边形内判断，再扣掉排除圈和据点洞。
  - 所以三角形可以用 12 个点表示（每条边上加点），**不用改存档格式**。
- 建节点：`CampaignRuntime.createNode`（约 96–106 行）。
  - 节点号 0–11；工兵补给点用 12–15，每区至多一个。
  - `pickZone` 在没满的区里随机挑，每区上限 `MAX_PER_ZONE = 5`。
  - `needed` 保证每区先有一个防空和一个岸舰；其余类型按 `CampaignConfig.nodeType` 的权重随机。
  - 岸舰选不到海岸址时，`hasCoast` / `SITE_MISSES` / `COAST_GIVE_UP` 决定是否退成防空。
- 按区号取数据的代码约 60 处，有的用 `d.regions.size()`（安全），有的按 `0..ZONES-1` 下标直接 `d.regions.get(k)`（单区后会越界）。按文件：
  - `campaign/CampaignRoads` 13、`CampaignRuntime` 8、`CampaignCities` 7、`CampaignFront` 6、`CampaignRoadVerify` 5；
  - `CampaignRoadData`、`CampaignPatrol`、`CampaignCitySiege`、`CampaignCityData` 各 2；
  - `campaign/siege/SiegeTankBoard`、`CampaignSavedData`、`CampaignMlrs`、`CampaignDebug`、`CampaignCommands` 各 1；
  - `ai/ship/ShipDepthBook`、`world/ChunkTicketSources`、`world/ChunkDemand`、`deadlystrike/DsRtbWhy` 也命中了 `ZONES` / `regions`，要看是不是同一个意思。
- 节点按区号工作的玩法（CZ-G 据点争夺、PA-4 敌方空投、增援、巡逻）都以节点为单位，不依赖区的个数。

## 3 设计（定死）

### 3.1 布局键
- `CampaignSavedData` 追加存档键 `layout`（整数）。
  - 读档时没有这个键 → 0，旧的 4 区。
  - 1 = 单区。
- 只有新开战役（`initialize` 时）写 1。旧档读进来永远是 0，按原逻辑运行。

### 3.2 区的形状（纯类 `campaign/CampaignSingleZone`，不引 Minecraft 类，可离线测）——第 2 版
- 区的形状只由世界种子和两个参数决定：`shape(long seed, Params p)`。纯函数不看出生点、不看存档、不看玩家、不读配置；参数由调用方传入（3.6）。这样世界生成在开服前就能算出同一个多边形。
- 第 2 版写的是 `shape(long seed)`、不读配置；第 3 版按整合会话的建议把离原点距离和面积做成可调默认值。
- 常量：
  - 面积 `AREA = 590e6`（旧每区约 147 km²：12 个点、半径 6200–7800 的多边形；四区合计约 590 km²，ZONE-1 实现会话 11-23 从代码核实）；
  - 离原点最近 `NEAR = 5000`；
  - 以上两个是 `Params.DEFAULT`，可调范围：`NEAR` 3500–20000，面积 150–1500 km²；
  - 海带半宽 `SEA_HALF = 256`（边线两侧各 256 格）；节点离边线至少 `NODE_INSET = 384`（256 加 128 余量）。这两个不可调。
- 算法（`Random(seed ^ 常量)` 依次取数，顺序固定）：
  1. 象限 (qx, qz) 四选一；朝向角 φ = 该象限对角线方向 ± 20° 内均匀取。
  2. 12 个顶点的角度 θᵢ = i·30° ± 8° 内均匀取（抖动小于 15°，角度单调，所以多边形不会自交）。
  3. 半径系数 fᵢ 在 0.7–1.3 内均匀取；半径 rᵢ = s·fᵢ，按多边形面积公式求 s，使面积正好是 `AREA`。
  4. 中心 C = d·(cos φ, sin φ)。二分 d，使原点到多边形的最近距离 = `NEAR`（原点在多边形内时距离算 0，不能只量到边的距离，否则 d 很小时二分会停在原点被包住的解上）。
  - 城市会话离线模拟 2000 个种子：中心离原点 14–24 km，最近点 5 km，最远点 28–42 km（中位 34 km）。
  5. 输出：12 个顶点的绝对坐标、中心、面积、象限。
- 以世界原点 (0, 0) 为准，不用出生点：出生点要等世界生成后才定，而地形开服前就要知道区。
  - 原版找出生点：先在原点 2048 格内按气候粗找，再在结果附近 512 格内细找（`Climate.SpawnFinder`，实现会话核对）。所以出生点离原点不超过约 2.6 km。
  - 海带外沿离原点 `NEAR − 256`，默认 4744。找出生点碰不到区，区也盖不住出生点。`NEAR` 最小 3500 就是为了留住这段距离（加上出生点 3000 的排除圈）。
- 新档里没有旧区，所以不存在和旧四区重叠的问题；旧档不进这段逻辑。
- 第 2 版去掉了"按 `.mca` 文件挑象限"：区要在开服前由种子算出，不能再看存档里生成过什么。代价是：在已经走过很远的老世界里新开战役时，区内可能有已生成的区块，那些区块保留原来的地形（TERR 只管新区块）。
- 第 1 版（已作废，原文保留）：
- 常量：直角边 `LEG = 3000`，斜边中点离出生点 `NEAR = 5000`。
- 象限 (qx, qz)，各取 +1 或 −1。设出生点为 S：
  - 直角顶点 V = S + (NEAR/√2 + LEG/2)·(qx, qz)，即约 5036·(qx, qz)，离出生点约 7121；
  - A = V − LEG·(qx, 0)，B = V − LEG·(0, qz)；斜边 AB 的中点离 S 正好 NEAR。
- 12 个顶点依次为：A、A→V 上的 3 个四等分点、V、V→B 上的 3 个、B、B→A 上的 3 个。
- 挑象限：
  1. 数主世界 `region` 目录里的 `r.X.Z.mca` 文件，看每个象限的三角形（各边外扩 256 格）压到了几个；
  2. 在压到最少的象限里，用 `Random(seed ^ 常量)` 随机挑一个；
  3. 日志记一行：4 个象限各自的计数和最终选择。
- 为什么要数 `.mca`：给以后区内换地形（TERR）留一个没生成过的角。只读目录列表，开战役时做一次。
- 排除圈：照旧给区加出生点、床位、AI 禁入区的排除圈，与旧代码同一段逻辑，抽成公共方法两边共用。

### 3.3 单区的建立与 10 个节点
- `initialize` 在 `layout == 1` 时只建 1 个 `CampaignRegion`（id 0，颜色同旧），顶点按 3.2。
- 节点配比（只在 `layout == 1` 时生效，新纯方法，可离线测）：
  - 作战节点 9 个，节点号 0–8：防空 4、雷达 2、打击 2、岸舰 1；工兵补给点 1 个，节点号 12。
  - 类型按固定顺序补齐缺的：防空、雷达、打击、岸舰。不再按权重随机。
  - 岸舰沿用现有的海岸退让：区内确实没海岸时退成防空，而且以后不再要岸舰。
  - 被打掉的节点照旧占着名额（`needed(..., countDisabled = true)` 的语义）。
  - 补给点沿用现有建法，单区只建 1 个。
- `pickZone`、`MAX_PER_ZONE`：单区时上限是 9 个作战节点。
- 第 2 版：节点之间的最小间距恢复成四区用的 2200（第 1 版三角形太小才改成 600）。节点数仍是 10（用户 11-23 定）；区大了很多，要不要加节点另由用户定，本卡不改。
- 选址：在多边形的外接框里均匀取点，只留在区内而且离边线不小于 `NODE_INSET` 的点。取样次数上限不变；上限内取不到点就算这次没选到址，走现有的 `SITE_MISSES`。不新增主线程取高度。
- 岸舰也守 384 格。多远有水算海岸，照旧用 `hasCoast` / `pickSite` 的现有规则。海带地形上线后，如果岸舰老选不到，在 TERR-1 实测后再调，不在本卡。

### 3.4 按区号取数据的代码
- 对第 2 段列出的每一处：
  - 改成按 `d.regions.size()` 循环，或者取不到的区直接跳过；
  - 数组长度和存档格式不动，单区只用第 0 格。
  - 每处在提交说明里写一行：改了 / 不需改、为什么。
- 城镇和路网在单区下必须照常工作，不报错（它们本来就按区的多边形选址，所以会落进三角形里）。数量、首都位置、出区道路的调整是 ZONE-2，这里不做。

### 3.5 调试与显示
- `/campaign debug` 多一行：布局（单区或 4 区）、象限、中心、面积、离原点最近距离、12 个顶点。（第 1 版是三个角点和各象限 `.mca` 计数，作废。）
- 大地图按 `regions` 画多边形，单区时只画这一个区。客户端不需要改，实机确认即可。

### 3.6 区文件与给地形（TERR）的接口（第 3 版）
- 纯类 `CampaignSingleZone` 提供：
  - `shape(seed, params)`：算出区；
  - `signedDistance(x, z)`：到边线的距离，区外为正、区内为负。TERR-1 用它在开服时预算距离表，测试也用它。
- 新的游戏侧类 `campaign/CampaignZoneSpec` 管世界区文件 `<世界目录>/data/radaraddon_zone.json`。文件内容：版本 1、种子、`near`、`areaKm2`、12 个顶点。
  - 时机：`ServerAboutToStartEvent`，在任何区块生成之前。
  - 文件已存在：读它，顶点以文件为准。用种子和参数重算一遍，和文件不同就记一行 WARN，仍然用文件。
  - 文件不存在：种子取 `server.getWorldData().worldGenOptions().seed()`，参数取两个 COMMON 配置项（`singleZoneNear` 默认 5000、`singleZoneAreaKm2` 默认 590，越界的值夹到 3.2 的范围），算出来写进文件。加在 `RadarAddonMod` 里已有的 COMMON 配置中，不另开配置文件；改 `RadarAddonMod` 这一处要在交接里登记。
  - 读到的结果放进一个静态 volatile 的不可变对象，停服时清空。生成线程只读它。
- 每个世界第一次开服都会写这个文件，旧的 4 区档也写，但只有单区战役和地形包会用它。
- 文件写下后再改配置，区不动（不然新生成的地形会和存档里的区对不上）。配置只对还没有区文件的世界起作用。删掉文件就按种子和当前配置重算。
- 战役开局（`layout == 1`）直接用这个对象，不再自己算，结果存进 `CampaignRegion`；存档里的多边形是玩法的依据。
- TERR-1 读同一个对象。TERR-0 小样用的 `data/radaraddon_zone_terrain.json` 由 TERR-1 并进这个文件。
- 算法改了就加版本号，旧版本保留。

### 3.7 第 1 版（三角形）实现怎么迁移
- 第 1 版实现在 `feat/zone1-single-zone@543fa2a5`，没合进 integrate，也没部署，所以玩家存档里不会有三角形单区。直接在这个分支上改。
- 留下：
  - `layout` 键；9 个作战节点加 id 12 的补给点；配比和补缺顺序；`singleNeeded(self)`；单区不 rebalance；
  - `addExclusions`；约 60 处按区号的改动；`maxPerZone`；调试行的框架。
- 换掉：
  - `LEG`、`NEAR`、`PAD`、`REGION_BLOCKS`、`reach`、`corners`、`polygon`、`regionFile`、按 `.mca` 挑象限 → `shape(seed, params)`、`signedDistance`、`CampaignZoneSpec`；
  - `sample` 改成 3.3 的外接框取点，加上离边线的限制；
  - `centroid` 改成多边形的面积重心；
  - `NODE_SPACING` 从 600 改回 2200。
- 测试：三角形的几何测试换成第 4 段的新测试；配比和旧档的测试留着。
- 用三角形版建过战役的测试档：区的顶点存在存档里，照旧按三角形玩，不迁移。这种档不要开地形包，因为区文件和存档里的区会对不上。

## 4 验收
- 离线纯测（新 `tools/ai/test_campaign_single_zone.py` 加对应 Java 测试，只编译纯类）：
  - 第 2 版区形状，1000 个种子各算一次：
    - 面积 = 590 km² ± 1%；
    - 原点到多边形的最近距离 = 5000 ± 5，原点在区外；
    - 多边形不自交，12 个顶点绕中心角度单调；
    - 四个象限都出现，每个至少占 15%；
    - 同一个种子两次结果逐位相同，不同种子不同；
    - `CampaignSingleZone` 不引 `net.minecraft` 任何类（测试检查源码的 import）。
  - 变异要被抓到：不按面积缩放；最近距离按中心而不是多边形算；象限不随种子变；角度抖动放大到 20°（会自交）。
  - 第 3 版：
    - 参数：`NEAR` 取 3500、8000，面积取 150、1500 km² 各跑 200 个种子，面积和最近距离照样达标；配 3000 时被夹到 3500。
    - `signedDistance`：区外为正、区内为负，顶点上为 0；随机 10000 个点和逐条边暴力算的结果差 < 0.01。
    - 选址：1000 个种子的区各取 200 个点，全部在区内，离边线都不小于 384；取样上限内取得到点的比例 ≥ 99%。
    - 变异要被抓到：选址不守 384；离边线的距离只量到顶点、不量到边。
  - 第 1 版（已作废，原文保留）：四个象限各算一次：斜边中点到出生点 = 5000 ± 1，两条直角边 = 3000 ± 1，V 处是直角；三角形不含出生点，含自己的重心；12 个顶点依次在三条边上。同一个种子、同一份 `.mca` 计数，结果每次相同；`.mca` 计数最少的象限只有一个时，必定选中它。
  - 配比：模拟依次建节点，得到防空 4、雷达 2、打击 2、岸舰 1、补给 1；"没海岸"时岸舰变防空，总数仍是 10。
  - 配比的变异要被抓到：配比忽略没海岸时的退让（第 1 版的"象限方向写反、斜边距离用 7121 当 5000"随三角形作废）。
- 旧档：没有 `layout` 键的旧存档（4 区、带节点）读进来是 4 区，行为不变。已有的战役与城建套件全部照旧通过：
  - `test_campaign_city_build`、`city_fixtures`、`city_rerun`、`city_guns`、`city_slots`、`rail_data`、`road_runtime`、`state_names`、`village_scars`；
  - `rail_checks`、`test_siege_tanks`、`test_siege_rules`、`test_city_flak_aim`。
- 区文件（游戏侧，容器里验）：
  - 新世界第一次开服写出 `data/radaraddon_zone.json`，再开服读到同一个区；
  - 改配置后再开服，区不动；删掉文件再开服，按种子和配置重算；
  - 文件里的顶点和离线 `shape(种子, 参数)` 逐位相同。
- `compileJava`、`reobfJar --offline` 通过（含 sealCores）。
- 容器真游戏（TK-017），新世界：
  - 开战役后只有一个区，顶点和 `/campaign debug` 一致，与离线 `shape(种子)` 的结果相同；
  - 节点只落在区内，两两相距不小于 2200，离边线不小于 384；等到建满，共 10 个，类型合配比；
  - 运行 20 分钟以上，日志里没有越界等异常；
  - 大地图只显示这一个区；
  - 截图和日志节选附在结果段。

## 5 自检
- 新逻辑都在 `layout == 1` 之下；旧档走原路径。
- 只追加了存档键；`CampaignRegion` 仍然是 12 个顶点。
- 区文件是新的 JSON 文件，不是 SavedData，也没改任何旧存档键。
- 没碰世界生成、城市规划器、Registry、主通道。
- 第 2 段那约 60 处每处都有交代。

## 6 结果
（第 2 版的结果写在这里；下面是第 1 版——三角形——的实现结果，作记录）
- **第 3 版结果**（分支 `feat/zone1-single-zone`，基线 integrate@992ee416（已含第 1、2 版），按 3.7 改）：
  - 纯类：`shape(seed, Params)`；`Params` 把 `near` 夹到 3500–20000、面积夹到 150–1500，NaN 取默认值；`shape(seed)` 等于用默认参数。新增 `SEA_HALF=256`、`NODE_INSET=384`、`signedDistance`（区外正、区内负，量到边，不只是顶点）。`sample` 在外接框取点，只留离边线 ≥384 的；64 次取不到返回 null，调用方算一次选址失败。`centroid` 改成面积重心。
  - 游戏侧：新 `CampaignZoneSpec` 在 `ServerAboutToStartEvent`（HIGHEST 优先级）读或写 `<世界>/data/radaraddon_zone.json`。文件里有：版本、种子（存成文字，免得长整数丢精度）、near、areaKm2、象限、12 个顶点。文件在：读它，用它自己的参数重算一遍，不同就 WARN，仍然用文件；文件坏了不覆盖，只在本次运行按种子和配置算。文件不在：算出来，先写临时文件再原子改名。结果放在 volatile 的不可变对象里，停服时清空。开局 `initializeSingle` 用这个对象；它不在或种子对不上时按种子和配置算，并记 WARN。`pickSite`、重选址的 `usable()`、`hasCoast` 都守 384。
  - **和卡的出入**：卡写"加在 `RadarAddonMod` 里已有的 COMMON 配置"，但 `RadarAddonMod` 里没有共用的 COMMON 配置，每个模块各注册自己的文件。所以照现有做法新建 `CampaignZoneConfig`（`config/radaraddon-zone.toml`，`singleZoneNear` 默认 5000、`singleZoneAreaKm2` 默认 590，越界夹住），在 `RadarAddonMod` 加一段注册（5 行，已在交接登记）。
  - **编译：未编译**（容器没有 libs）。全树 javac 语法检查无新错误。
  - **离线已验**：`test_campaign_single_zone.py --mutants` 全过，8 个变异都抓到。第 2 版 4 个、第 3 版 2 个（选址不守 384；离边线只量到顶点）、配比 2 个。另外：参数 (3500,590)、(8000,590)、(5000,150)、(5000,1500) 各 200 个种子，面积、最近距离、不自交都达标；配 3000 被夹到 3500。`signedDistance` 顶点上为 0；1 万个随机点和逐条边暴力算的结果差都 < 0.01。选址：1000 个区各取 200 次，全在区内且离边线 ≥384，取到的比例 ≥99%。
  - **区文件（写、读、改配置区不动、删了重算）**：都在游戏侧，容器里没法跑，**运行待验**。`write/parse` 用 Gson，离线没测往返。
  - 旧档套件：没重跑，理由同第 2 版。
- **第 2 版结果**（分支 `feat/zone1-single-zone`，同一基线）：
  - 实现：`CampaignSingleZone.shape(seed)` 按 3.2 定的算法写（`Random(mix(seed^常量))` 顺序取：象限、朝向、12 个角度、12 个半径系数；按面积公式缩放；沿朝向二分中心，原点在区内时距离算 0）。返回不可变的 `Shape`，形状版本号 `SHAPE_VERSION=1` 写进日志和 `zoneQuad`。开局 `initializeSingle` 只调 `shape(l.getSeed())`。去掉了 `.mca` 计数和三角形代码。节点间距回到 2200。选址和查海岸在多边形外包框里拒绝取样（只做算术，取样次数不变：8 / 48）。`/campaign debug` 显示象限、中心、面积、离原点最近距离、12 个顶点。`zoneQuad` 的内容改为 {象限, 中心 x, 中心 z, 形状版本}，第 1 版没合线，没有旧档用过。
  - **编译：未编译**（理由同第 1 版）。全树 javac 语法检查无新错误。
  - **离线已验**：`test_campaign_single_zone.py --mutants` 全过。1000 个种子：面积 590 km²，最近距离 5000±5，原点在区外，不自交，角度单调一圈，四个象限 249/262/242/247，同种子逐位相同、1000 个种子各不相同，源码只 import `java.*`。中心离原点 14.4–25.1 km，最远顶点 42.8 km，与城市会话的模拟一致。6 个变异都抓到：不按面积缩放、最近距离量到中心、象限不随种子、抖动 20°、配比两条。
  - 旧档套件：第 2 版只改了 `CampaignSingleZone` 和 `CampaignRuntime/Debug/Commands/SavedData` 的单区分支，这些套件都不编这几个文件，所以没有重跑。结论仍是第 1 版那份（见下）。
  - 容器真游戏：没做，第 4 段容器各项**运行待验**。
（执行者填：编译通过 / 离线已验 / 运行已验（容器还是用户实机）/ 运行待验，分开写）
- 分支 `feat/zone1-single-zone`（基线 `integrate-20261014@c1617bee`）。
- **编译：未编译**。容器没有 `libs/`，`compileJava`/`reobfJar` 跑不了；只做了全树 javac 语法/成员签名检查（无语法错误，方法体未类型检查）。须整合会话编译（含 sealCores）。
- **离线已验**：`tools/ai/test_campaign_single_zone.py --mutants` 全过，4 个变异都抓到（象限方向反、7121 当 5000、配比忽略无海岸退让 ×2）；含城市会话要求加的"逐个毁掉再重建，配比仍为 防空4/雷达2/打击2/岸舰1（无海岸防空5）+补给1"。
- **旧档套件**：`road_runtime`、`village_scars` 通过。`city_build/city_fixtures/city_rerun/city_guns/city_slots/rail_data/state_names` 在基线 `c1617bee` 上同样编不过（测试夹具没带 `CampaignFileWriter`，`CampaignRoadJournal` 找不到符号），与本卡无关，未修。`rail_checks`（变异 7/7）、`siege_rules`（ALL PASS）、`city_flak_aim`（变异全抓）通过；`siege_tanks` 跑满 25 分钟超时被停，停前主体与已跑到的变异都过，没跑完，记为未完成。"无 layout 键的旧档读成 4 区"只有代码证据（缺键 → layout 0 → `zoneCount()=4`，判断与原来相同），没有运行验证。
- **容器真游戏：没做**。战役包依赖 VS/TAOV/CBC/StrikeZone 等，容器没有 libs，TK-017 的替身法要替整个战役包，代价超出本轮预算。第 4 段容器各项**运行待验**。
- 卡外的决定（城市会话 11-23 已同意）：①单区 9 个作战节点建满后，走同一条 `pickSite`+`createComponents` 建 id 12 的 DEPOT；被毁不重建、仍占名额。②单区不 rebalance，配比由 3.3 的补缺顺序保证；被毁节点重建时取回自己空出的类型（`singleNeeded(self)`），不再随机。③三角形里节点间距 600（四区仍是 2200；4.5 km² 放 10 个点守不住 2.2 km）。
- 不变量：新逻辑都在 `layout==1` 下；存档只追加 `layout`、`zoneQuad`（layout≠0 才写）；`CampaignRegion` 仍是 12 点；没动世界生成、`campaign/city/*`、Registry、主通道；挑象限只列 `region` 目录的文件名，选址取样次数不变，没新增主线程取高度。
- 第 2 段各处交代（改了 / 不需改，为什么）：
  - `CampaignRoads`（13）：tick 入口 `regions.size()!=ZONES` 改 `!=d.zoneCount()`（原样会让单区路网整个不跑）；状态行同改；`vertices()` 加区号越界返回空表（`area`/`start`/`detour`/障碍重规划都在 ≥2 个顶点之后才调，一并护住）；其余 `BUILDERS/JOURNALS/RETRY_AT/OBSTACLES…[ZONES]` 与 `nextZone%ZONES` 只读写本类数组和 `rd.graphs[z]`（空则跳过），不需改；城位 `s += ZONES` 步长：单区城只在 0,4,8… 位，不需改。
  - `CampaignRuntime`（8）：`initialize` 改（单区分支 + 排除圈抽成 `addExclusions` 两边共用）；`pickZone` 上限改 `maxPerZone`；`hasCoast`、`pickSite` 的固定区心 ±10000 改为单区时在三角形内均匀取样（取样次数不变：48 / 8，未新增主线程取高度）；`rebalance` 单区跳过（旧档迁移，会把空闲节点改成岸舰破坏配比）；`region()`、`usable()`、玩家在区判断、`rebalance` 循环都按 `regions.size()`，不需改。
  - `CampaignCities`（7）：三处入口 `!=ZONES` 改 `!=d.zoneCount()`；城镇/首都选址的 `zx/zz/ok/avoid` 改成按 `regions.size()` 开（城市规划器 `CitySiting` 按 `zx.length` 循环，未改规划器）；`usable()` 加区数参数；`/campaign cities capital <区>` 区号越界给提示；`avoid(zone)`、`place()` 只被合法区号调用，不需改。
  - `CampaignFront`（6）：全部先判 `zone<regions.size()`，不需改。
  - `CampaignRoadVerify`（5）：`order()` 的"玩家所在区优先"改按 `regions.size()`；其余按本类数组，`rd.graphs[zone]==null` 跳过，不需改。
  - `CampaignRoadData`（2）、`CampaignCityData`（2）：数组长度/存档格式（`ZONES=4`、`slot%ZONES`、`rejected0..3`）按卡不动，不需改。
  - `CampaignPatrol`（2）、`CampaignMlrs`（1）、`CampaignDebug`（1）、`DsRtbWhy`：已按 `regions.size()` 或先判越界，不需改（`CampaignDebug` 另加布局行）。
  - `CampaignCitySiege`（2+）：循环的是 `sd.main[ZONES]`，没城的区为 -1 跳过；按区多边形找区的那处遍历 `regions`，不需改。
  - `siege/SiegeTankBoard`：`ZONES=64` 是城位数，另一个意思，不需改。
  - `CampaignSavedData`（1）：读档"区数≠4 就停用"改为"≠`zoneCount()`"；`depotDue[4]` 不动；追加 `layout`、`zoneQuad` 两键（仅 layout≠0 时写）。
  - `CampaignCommands`（1）：同上区数判断改；`enable` 后的上手说明按布局给单区中心。
  - `ai/ship/ShipDepthBook`、`world/ChunkTicketSources`、`world/ChunkDemand`：各自的 `regions` 是区块缓存，与战区无关，不需改。
  - 另查：`CampaignRoadQuery`、`CampaignRoadCommands`、`CampaignRoadCraters`、`CampaignRoadPlantFix` 只按路网数组 + 空图判断，不取 `d.regions`，不需改。


## 7 风险与未知
- 区四周是海带（TERR-1 上线后）：区是孤岛：区外的玩家和坦克只能走海路或空中进区，路网不跨海带、不修桥（用户 11-23："不需要 ：控制区就是一座孤岛，只能走海路或空中进入"；路网在 ZONE-2 里截断）。
- 地形包没开时，区内还是原版地形，可能有山。"大多平原"要等 TERR-1。
- 第 2 版的区从 5 km 一直铺到 28–42 km 外：节点和玩家基地之间路远，增援、巡逻、补给的往返时间会明显变长；10 个节点散在 590 km² 里也比较稀。要不要加节点、加前进据点，等实测后由用户定。
- 区很远，选址取样会落在没生成的区块上。仍按现有做法（不在主线程强制生成、不新增取高度），取样落空的次数可能变多，`SITE_MISSES` 是否够要实测。
- 第 1 版（作废）：三角形在 5–7.1 km 外：节点和玩家基地之间路远，增援、巡逻的往返时间会变长，可能要在 ZONE-2 或实测后调。
- 某个角整片是海时，节点选址会难：沿用现有的选址失败换址逻辑，实机看是否要换象限。
- 城镇和路网在单区下的数量和形态留给 ZONE-2；本卡只保证它们不报错、落在区内。
