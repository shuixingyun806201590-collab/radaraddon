# ZONE-1 单控制区：新开战役只有一个三角形战区，区内 10 个节点

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已定，可开工
- 来源：[PL-028](../plans/PL-028-campaign-single-zone-20261123.md) 第 7 段。用户 11-23 原话：
  - "1甲 2:3KM 离出生点5KM 4推荐 5按推荐分步来"
  - "3 城镇不算节点 按推荐配比 先写ZONE-1"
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
  - 不在主线程大量调生成器取地形高度（[CAMP-PERF](2026-11-23-camp-perf.md)）：节点选址沿用现有路径，不新增主线程取高度；挑象限只列 `region` 目录的文件名，不读文件内容。

## 1 目标与玩家可见结果
- 新开的战役只有一个控制区，在出生点外某个方向的远角上，是个直角三角形：
  - 两条直角边各 3 km；
  - 朝向出生点的那条长边，中点离出生点 5 km。
- 区内共 10 个节点：防空 4、雷达 2、打击 2、岸舰 1（区内没有海岸就换成防空）、工兵补给点 1。首都和镇不算节点（它们的入区是 ZONE-2）。
- 大地图上只显示这一个三角形。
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

### 3.2 三角形（新纯类 `campaign/CampaignSingleZone`，不引 Minecraft 类，可离线测）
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

### 3.4 按区号取数据的代码
- 对第 2 段列出的每一处：
  - 改成按 `d.regions.size()` 循环，或者取不到的区直接跳过；
  - 数组长度和存档格式不动，单区只用第 0 格。
  - 每处在提交说明里写一行：改了 / 不需改、为什么。
- 城镇和路网在单区下必须照常工作，不报错（它们本来就按区的多边形选址，所以会落进三角形里）。数量、首都位置、出区道路的调整是 ZONE-2，这里不做。

### 3.5 调试与显示
- `/campaign debug` 多一行：布局（单区或 4 区）、象限、三个角点、各象限的 `.mca` 计数。
- 大地图按 `regions` 画多边形，单区时自然只画一个三角形。客户端不需要改，实机确认即可。

## 4 验收
- 离线纯测（新 `tools/ai/test_campaign_single_zone.py` 加对应 Java 测试，只编译纯类）：
  - 四个象限各算一次：斜边中点到出生点 = 5000 ± 1，两条直角边 = 3000 ± 1，V 处是直角；三角形不含出生点，含自己的重心；12 个顶点依次在三条边上。
  - 同一个种子、同一份 `.mca` 计数，结果每次相同；`.mca` 计数最少的象限只有一个时，必定选中它。
  - 配比：模拟依次建节点，得到防空 4、雷达 2、打击 2、岸舰 1、补给 1；"没海岸"时岸舰变防空，总数仍是 10。
  - 变异要被抓到：象限方向写反；斜边距离用 7121 当 5000；配比忽略没海岸时的退让。
- 旧档：没有 `layout` 键的旧存档（4 区、带节点）读进来是 4 区，行为不变。已有的战役与城建套件全部照旧通过：
  - `test_campaign_city_build`、`city_fixtures`、`city_rerun`、`city_guns`、`city_slots`、`rail_data`、`road_runtime`、`state_names`、`village_scars`；
  - `rail_checks`、`test_siege_tanks`、`test_siege_rules`、`test_city_flak_aim`。
- `compileJava`、`reobfJar --offline` 通过（含 sealCores）。
- 容器真游戏（TK-017），新世界：
  - 开战役后只有一个三角形区，顶点和 `/campaign debug` 一致；
  - 节点只落在三角形内；等到建满，共 10 个，类型合配比；
  - 运行 20 分钟以上，日志里没有越界等异常；
  - 大地图只显示一个三角形；
  - 截图和日志节选附在结果段。

## 5 自检
- 新逻辑都在 `layout == 1` 之下；旧档走原路径。
- 只追加了存档键；`CampaignRegion` 仍然是 12 个顶点。
- 没碰世界生成、城市规划器、Registry、主通道。
- 第 2 段那约 60 处每处都有交代。

## 6 结果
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
- 三角形在 5–7.1 km 外：节点和玩家基地之间路远，增援、巡逻的往返时间会变长，可能要在 ZONE-2 或实测后调。
- 某个角整片是海时，节点选址会难：沿用现有的选址失败换址逻辑，实机看是否要换象限。
- 城镇和路网在单区下的数量和形态留给 ZONE-2；本卡只保证它们不报错、落在区内。
