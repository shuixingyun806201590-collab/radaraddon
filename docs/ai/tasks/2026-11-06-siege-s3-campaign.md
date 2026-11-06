# SIEGE-S3 攻城接入战役（城市区块占点跑起来）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（胶水层已写、**未编译**，等本机打包编译回报；见第 6 段）
- 来源：策划卡 [PL-016](../plans/PL-016-city-siege-20261106.md)（用户 11-06 拍板）；整合会话 11-06 分派
- 执行：本会话 session_01AcTM7Q6ZtjE8ux86JwEXEM（B 档）；允许替代：本机 C 档（Grok 4.7）接胶水层
- 准入：推送 GitHub；**胶水层须本机 `compileJava`**（云容器无 `libs/` 与 Gradle 缓存，只能 javac 验纯规则层）
- 审查：A 档（存档 + 经济 + 协议）；不是执行会话
- 基线：`origin/integrate-20261014@aea416fa` ｜ 分支：`feat/siege-s3` ｜ **合并顺序：须在 feat/city7（CITY-31 城位 + `CampaignCityBuild.planOf`，随 S4a）合入整合线之后再合**，否则编译不过
- 部署：本卡不部署；合整合线后由 Grok 4.6 部署
- 相关技术卡：TK-014（战役空中 AI）、TK-004（玩家位置）、TK-012（城市）、TK-010（地面坦克）
- 不许碰：`live_limit`/`OVER_LIMIT`/`fighter_cap`/`bomber_cap` 数值；`CampaignSite` 已有键；机种下标 0–13（只追加）；`CampaignGroundTanks` 目标逻辑（GV 会话的 S5）；Registry ID

## 1 目标与玩家可见结果
`city_siege=1` 时：前置满足的城（最近节点已占；首都要其余 3 城已归玩家）有玩家进入 → 播报"攻城开始"；城被切成拼接的多边形区块，站进区块按规则拉点；拿下区块/攻下城发券；导演按压力派机炮直升机、防空直升机、对地机、轰炸编队（首都）；攻下后永久归玩家、不再攻城。`city_siege=0`（默认）时一切照旧。

## 2 已证事实（文件:行号）
- 钩子：`CampaignRuntime.java:70` `CampaignFront.tick(l,d)`；奖励发放 `CampaignRuntime.java:75` `CampaignRewards.deliver`。
- 互斥：`CampaignFront.java:64` `current(d)` 返回进行中的据点；攻城与之互斥（PL-016 4.1）。
- 节点：占领后不从 `d.nodes` 删，`disabled=true`；"已占且节点没了"写法 `CampaignRoads.java:219`。`CampaignNode.pos` 是 `Vec3`，`zone` 0..3。
- 城市：`CampaignCityData`（`get(ServerLevel)` public，字段与 `BUILT=4` 包私有）；`CampaignCities.CAPITAL_ZONE=0` 包私有。**BUILT 的城重启后内存里没有 `CityPlan`**（`CampaignCityBuild.java:91` 只给 SITED/BUILDING 建 work）；重规划写法 `CampaignCityBuild.java:212-218`（异步、`pool()`），且 `cd.planner[zone]!=CityPlanner.VERSION` 时结果会偏。
- 奖励：CompoundTag `{player, money, rp=0, paid=false}` 放 `d.rewards`，id = `UUID.nameUUIDFromBytes(...)`（`CampaignFront.java:400-401`）。
- 刷机：`CampaignRuntime.newUnit(d,node,kind,pos)`（`:260` 包私有）+ `CampaignSiege.blueprint(type,contact)`；机种：机炮直升机 2、防空直升机 11、对地机 8、轰炸机 4；目标设置照 `CampaignFront.aim`（`:326-329`）但不需要 site。
- 地面坦克：没有"开往任意点"的 API，`CampaignGroundTanks.plan()` 每次按节点覆盖目标（`:284-285`）；`ground_ai` 默认 0。
- 配置：`CampaignConfig` DEFAULTS `:9-68`、`validValue` `:91-102`（0 值要进 `:97` 正则才能设）。
- 快照：`CampaignIntel.send`（`:105`），新键整份发；通道版本 `CampaignNetwork.java:7` `"10"`。
- TK-014 不变量：顶层类、`CampaignSite` 只加可选键、机种下标只追加、玩家位置用 `CampaignIntel.playerPos`、不靠调预算数值掩盖。

## 3 设计（定死）
**纯规则层（已推，`campaign/siege/`，离线检查 `python tools/ai/test_siege_rules.py`）**：`SiegeSeeds`/`SiegeSectors`（S0）、`SiegeCapture`/`SiegeIncome`/`SiegeDirector`（S1）、`SiegeGate`（前置）、`SiegeTally`（区块计数，竖向按脚下地面 ±20，飞机只在离地 ≤8 才算）、`SiegeCity`（一城的攻城状态 + `int[]` 存档）。

**胶水层（待写，放 `com.yourname.radaraddon.campaign` 包内以用包私有 API）**：`CampaignCitySiege`（顶层，服务端）
- 调用：`CampaignRuntime` 在 `CampaignFront.tick` 之后加一行 `CampaignCitySiege.tick(l,d)`；1 Hz 主逻辑，导演每 5 s。
- 开关：`CampaignConfig` 加 `city_siege`（默认 0，只许 0/1，进 `:97` 正则与 `:102` 校验）。关时 `tick` 直接返回。
- 区块：每座主城第一次需要时用 `CampaignCityBuild.planOf(slot)`（city7：建成或重启后重规划的计划在内存里；为 null 就下一秒再试）取 `SiegeSeeds.of(plan)`，在规划线程池上切区块，**把种子写进存档**，之后只用存档种子 + 城半径圆盘切，不再依赖规划器版本。
- 存档：**自己的存档文件** `radaraddon_campaign_sieges`（`CampaignSiegeData`，不改城市存档）：每城位 `s<城位>` 下 `seeds`（SiegeSeeds.pack）、`siege`（SiegeCity.pack，无攻城时不写）、`taken`；每区 `main<区>`（主城城位）。城位被拆除/重新选址时清掉。
- 主城（用户 11-06 每区一座）：`SiegeGate.pickMain`（有首都选首都，否则半径最大、同半径城位小），选定存 `main<区>` 不再变；首都后建成时接手（原主城未在攻、未被攻下）。只有主城会开打。
- 前置：`SiegeGate.check(city_siege, 是首都, 各区主城已攻下[], 区, 最近节点已占, CampaignFront.current(d)!=null || 另一城在攻)`；最近节点按 `CampaignNode.pos` 与城心水平距离；"已占"按 `CampaignRoads.java:219` 写法。不满足时，玩家进城半径给一次 `SiegeGate.words` 提示（每人每 5 分钟最多一次）。
- 开打：满足且有非豁免玩家进入城半径 +50 → 建 `SiegeCity`（`seed = cd.seed[zone]`）→ 播报。
- 计数：玩家用 `CampaignIntel.playerPos(p)`、跳过 `CampaignIntel.exempt`；地面高度 `l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z)`（玩家所在区块必已加载）；`aboardAircraft` = `CampaignIntel.airborne(l,p)`。敌方 = 存活 `CampaignKind.T72` 单位（`u.pos`）+ 以后的步兵实体；未加载区块的高度按单位自身 y 处理（只读已加载区块）。
- 推进：`SiegeCity.step(players, enemies, inTown(r+200), near(r+300), 1)`；事件：EV_TAKE → 给最近 60 s 在该区块的玩家按在场秒数分券（奖励 id `siege:zone:sector:takeCount:player`）+ 播报；EV_HOLD → 城里玩家平分；EV_WIN → 按整场在城秒数分 + 播报 + `taken[zone]=true` + 存档 + 清攻城状态；EV_LOST → 播报。
- 导演：每 5 s 用 `SiegeCity.fill(in)` + 运行时补 `players/newDeaths/newDamage/enemiesNear/liveTanks/playersFlying/infantry=false` 调 `director.step`；订单：
  - GUN_HELI → 机种 2；AA_HELI → 11；JET → 8；BOMBERS（只首都）→ 4。都用最近的完好节点作 `newUnit` 的归属节点（没有就不派），入场点城心 1500 m 外随机方位，`task="REINFORCE"`，`lastKnown` = 城心（直升机 +70、固定翼 +180），`group = -(900000+zone)`（新号段，远离据点 `-(1000+id)`）。因 `CampaignFront.siegeUnit` 是 `group<=-1000`，这些飞机按据点单位对待：免 `fighter_cap`/`bomber_cap`、可挤掉一个未交战的非据点实体、不因失联返航，与据点增援一致；**仍受 `live_limit`**。
  - TANKS → 不在本卡刷车：写入 `CampaignCitySiege.tankOrders`（`{zone, count, targetSector}` 队列，顶层数据类），由 S5（GV 会话）消费；队列 30 s 未被消费就丢弃并记日志。
- 快照：`CampaignIntel.send` 加 `siege` 键（攻城中的城：zone、名字、各区块 `{kind, letter, holder, v×1000, status}`、玩家所在区块号、已占/总数、持续收益已发/上限、敌方动向），通道版本 `"10"`→`"11"`，双端同 jar。区块多边形（Xaero 用）只在玩家进城时发一次。
- 明确不做：游戏内 HUD 与 Xaero 叠加层（S2）；守城坦克生成与开往区块（S5）；步兵（S8）；防空开火（S4b）。

## 4 验收（不许删改）
- 纯规则：`python tools/ai/test_siege_rules.py` → `ALL PASS`（含 S0/S1/S3 规则、存档往返、导演 4800 局模拟）。
- 编译：本机 `gradlew compileJava` 无错（贴末几行）。
- `city_siege=0`：开服进城，无任何攻城播报/快照 `siege` 键；`/campaign config city_siege 0` 能设（回归：旧代码上 0 值设不进去的同类问题已在 `:97` 修）。
- 前置：最近节点未占时进城 → 提示"先拿下离这座城最近的节点"；首都在其余城未全拿下时 → 提示"先拿下其他所有城市"。
- 拉点：一人站进居民区约 60 s 拿下，日志 `[Siege] zone Z sector S taken`，奖励 800 进 `d.rewards`；敌坦克 ≥5 在区块内时拉不动。
- 重启：攻城中重启，区块与进度不变（`siegeSeeds`、`siege` 读回）；已攻下的城重启后不再开打。
- 导演：有玩家在城时日志每次派单 `[Siege] director <单>`，最长空档 ≤150 s（无交火时）；派机仍受 `live_limit` 管。
- 游戏内检查项（交整合卡）：攻城播报、拉点进度、券到账、首都前置、攻下后城不再触发。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] `test_siege_rules.py` 全过
- [ ] 无吞异常；新增静态状态（`tankOrders`、提示冷却、区块缓存）在 `LevelEvent.Unload` 清理
- [ ] 协议：战役通道 10→11；存档：`CampaignCityData` 新可选键 `siegeSeeds`/`siege`/`taken`；注册 ID：未改
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突
- [ ] 不违反 TK-014 不变量

## 6 结果
- 11-06：纯规则层 `SiegeGate`/`SiegeTally`/`SiegeCity`（+ `SiegeSeeds.disc/pack/unpack`）已推，离线全过。
- 11-06：胶水层已写（整合会话定：云会话写薄层、推送标“未编译”，Grok 本机打包时编译、报错回来修）：
  - 新增 `CampaignCitySiege`（顶层，campaign 包）、`CampaignSiegeTankOrder`（S5 用的坦克单）。
  - 11-06 按 CITY-31（24 城位）与“每区一座主城”改写：存档移到自己的 `CampaignSiegeData`；**不再改 `CampaignCityData`/`CampaignCityBuild`**（城市会话的文件）；`CampaignConfig` 只加两行（`city_siege` 默认 0、0/1 开关；`cities`/`ground_ai` 设不了 0 的旧 bug 已由 city7 的 `SWITCHES` 修掉，本卡不再改）；`CampaignRuntime`（1 Hz tick、unload clear）、`CampaignIntel`（快照 `siege`）、`CampaignNetwork`（战役通道 10→11）。新增 `CampaignSiegeData`。
  - 测试：`test_siege_rules.py` ALL PASS；新增 `test_siege_glue.py`（源码契约）ALL PASS；改了 4 个测试里的通道版本钉（10→11：capture、kill_hud、threat_hud、nuke_mission）和 `test_campaign_shell` 的过时正则检查（整合线上本来就挂，因 `roads` 早已追加在 `shell` 后）。`test_campaign_threat_hud` 的 “launchers face the open side” 在整合线基线上就挂，与本卡无关。
  - **编译：未编译**（云容器无 `libs/`）。javac 只做了语法检查：`CampaignCitySiege` 无语法错，其余 100 条都是缺依赖的符号错。
  - 运行未验：全部游戏内项。

- 11-06（城市会话读码确认）：已建成的城重启后 `planOf` 永远为 null；S4a 的 `CampaignCityBuild.replan(cd, slot)` 只给“当前规划器版本建的城”重规划，而 S4a 把规划器升到 v38，**现有的城全是 v38 以前建的**。因此区块种子取法改为：存档种子 → `planOf` → `replan` → 等 15 s 仍无计划就**简单切法**（城心广场 + 东南西北四个居民区，`SiegeSeeds.fallback`，没有车站/港口/机场区块），用了哪种都存档。离线检查：简单切法 5 块铺满城盘、各自连通。**本分支因此依赖 S4a 的 `replan`，合并顺序 city7 + S4a → siege-s2。**

- 11-06（整合会话转用户：要快速测攻城）：OP 指令 `/campaign siege …`（`CampaignSiegeCommands`，挂 `CampaignCommands`，不加存档键）：
  - `test`：玩家所在区的主城（没有就最近一座未攻下的主城）**跳过前置**直接开打——走正常的 `begin()`（区块没切好就挂 `FORCED`，切好自动开打）；`city_siege` 为 0 时设成 1 并提示；有据点争夺或另一场攻城时**报错**不硬开；回城心坐标和 `/tp` 指令（不自动传送，免摔死）。
  - `status`：城名、各区块持有方 / 进度 / 双方人数、导演最近 8 条派单、待接坦克/步兵单数。
  - `take <区块序号|all>`：`SiegeCity.force` 判给玩家，走与真实拿下同一套 `events()`（奖励给执行者、横幅、全拿下即攻下）。
  - `end`：`finish(..., false)`，和攻下时同一套清理（攻城飞机返航、士兵 `end`、待接单、防空 `CampaignCityFlak.forget`），城仍是敌占、可再攻。
  - 测试：`test_siege_rules` 加 `force()` 一条；`test_siege_glue` 加 8 条指令契约；全过。**未编译**。

- 11-06 用户实测反馈后：攻城开始派守军、没占区块时地面单派往玩家所在区块（ef96ecd5）；攻城飞机每秒重新对准城里的玩家、3 分钟无人回家，没人坐载具时不派固定翼（0a404340）。平衡：**用户拍板“保持现在的难度”**，验收门改为实测值（见 PL-016 4.5），`tools/ai/siege-tests/SiegeSim.java` 按运行时规则补了“没占区块→往玩家处”。

## 7 风险与未知
- 已核：按 group 找据点的地方（`formationSite`、`CampaignHerald`、`CampaignSiegeView`、`CampaignRaids`）都是等值比较据点自己的号，新号段不会命中；`siegeUnit` 会命中（见第 3 段，按据点增援对待）。
- ~~攻城进行中时 `CampaignFront.contest` 仍可能开新据点~~ → 11-06 已做成双向互斥（整合会话要求）：`CampaignFront.free(l,d)` = 没有争夺中的据点 **且** `CampaignCitySiege.anyActive` 为假；据点开启的两处（新开、排队顺延）都改用它；攻城一侧仍是 `SiegeGate` 的 BUSY。`city_siege` 关时攻城不挡据点。
- 守城坦克（S5）没到之前，区块里的敌方只有附近节点的 T72，攻城会偏容易；导演仍会派空中。
- `aboardAircraft` 用 `CampaignIntel.airborne` 是否把直升机悬停算进去未核。

## 攻城固定翼落在城里（11-06 用户实测，基于 integrate b4cd193a）
- 现象：首都攻城时一架伊尔-28 在城里街道上、卡在砖房之间生成；日志有 `director bombers x1 (10)`、`director attack-jet x1 (6)`。
- 来源：
  - `fly()` 下单时飞机在 1.5 km 外、200 格高，这本身没问题；
  - 但虚拟单位进入交战后，`CampaignRuntime.move` 的目标高度是"玩家位置 + 45"，虚拟飞机一路降到城里屋顶高度（地形门槛只有地表 + 24）；
  - 实体名额一空，`CampaignBodies.materialize` 就在当前虚拟位置生成实体。
  - 推断：TAOV 的 AI 随后低空撞进街道，这一步未在游戏里验证。
- 修法：纯规则在 `siege/SiegeAirEntry`，只对攻城的喷气机和轰炸机生效，直升机和普通战役单位不变。
  - 下单位置：离城中心 1.5–3 km 随机、城地面 + 220。
  - 虚拟期间：目标高度不低于"城地面 + 220"，也不低于脚下已加载地面 + 200（`CampaignCitySiege.cruiseFloor`，接在 move 里）。
  - 生成实体前（`beforeSpawn`，materialize 第一步）：离城中心不到 1.5 km 就沿原方位推到 1.5–3 km，同时抬到上述高度，并把速度朝向城。
  - 日志：每架首次生成时记一行 `[Siege] town N BOMBER … hull at x y z: … m from the centre, AGL a`；被挪过的另记一行"moved out and up"。
- 验证：
  - `tools/ai/test_siege_air_entry.py`：纯规则测试；另抽取真实的 CampaignCitySiege 方法原文，带桩编译运行（街道里的轰炸机被挪出、抬高并写日志，直升机和非攻城单位不动）；三处挂钩的源码契约；变异 11/11 被杀；
  - `test_siege_glue`、`test_siege_rules`、`test_city_flak_aim` 全过。
- 状态：**未编译游戏 jar、未进游戏**。
