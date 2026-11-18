# SOLDIER-FIX1 步兵读到坐车玩家的船坞坐标（TK-004 同类）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**代码审查 r2 通过**（11-18）；未编译；游戏内运行待验
- 来源：紧急 bug。4D1 审卡（S2）发现，用户 11-18 拍板：
  - 单开一张卡；
  - 改用 `CampaignIntel.playerPos` 并检查 inWorld；
  - 写清楚敌兵的行为会怎么变；
  - 离线测试构造"只有坐车玩家"的场景；
  - 实跑时坐坦克进城，看 RPG 兵和防空兵开不开火。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`、`test_siege_*`
- 审查：审卡和代码审查都用 Claude Opus 5.5 子会话（用户 11-18 指定），不能是执行会话
- 基线：`feat/soldier-3@bcb6d0b52`（4D1 代码头，审查通过）｜分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：[TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)，不变量见 2.1
- 文件范围：
  - `campaign/soldier/*`
  - `tools/ai/soldier-tests/SoldierChecks.java`
  - `tools/ai/test_soldier_rules.py`：`PURE` 加 `SoldierWhere`；编译源加 `crew/CrewRules.java`，只读
- 不许碰：`campaign/CampaignIntel.java`（只调用）、`campaign/siege/*`（只调用 `SiegeTally.sectorOf`）、`ai/ground/*`、`crew/*`（只编译 `CrewRules`）、Registry、NBT、网络

## 1 目标与玩家可见结果
玩家坐在 VS 载具（坦克、车、飞机）里进城时，步兵按玩家的**世界位置**判断远近：
- 兵醒着，会看目标；
- 增援会刷出来；
- RPG 兵打坦克，防空兵打低空飞机；
- 坐车击杀会招来报复。

现在是推断，运行待验：只有坐车玩家在附近时，城里的兵睡着不动，增援也刷不出来（一直排队等"附近有玩家"）。实跑方法见第 4 段。

## 2 已证事实
### 2.1 TK-004 不变量与无效试法（抄自技术卡）
- **不变量 1**：战役里玩家的世界位置只能来自 `CampaignIntel.playerPos`，不得直接用 `p.position()`、`getEyePosition()`、`blockPosition()` 参与距离或射线计算。
  - **本卡的例外**：原始坐标本身就在世界内时直接用。理由一：此时 `playerPos` 在找不到船的情况下本来也原样返回（`CampaignIntel.java:26`）。理由二：原始坐标优先，可以避开 WP-1"世界点被误判成船"的问题（`BlastWorldPoint.java:22-29`）。
  - 只有原始坐标不在世界内时，才调 `playerPos` 换算。
- **不变量 2**：换算结果必须通过 inWorld（|x|、|z| < 2.7e7）。任何换算结果都不能未经校验就用。
- **不变量 3**：不能为了让距离变小去改阈值。
- **无效试法**：只调 `pointToWorld(..., false)`、不校验结果，换算失败时就会原样返回船坞坐标。这就是 TK-004 的症状。

### 2.2 换算与校验
- `CampaignIntel.playerPos(p)`（`:24-32`）：换算失败时原样返回原始坐标。`CampaignIntel.inWorld` 是包私有的（`:43`），可用的公开同口径函数是 `CrewRules.inWorld(x, z)`（`crew/CrewRules.java:165`，界限 `WORLD_LIMIT = 2.7e7`）。
- `BlastWorldPoint.worldOrNull` 找不到船时原样返回入参（`:20`）；`pointToWorld` 的结果只检查是不是 null 或 NaN（`:31-37`）。所以它的结果也必须再过一次 inWorld。

### 2.3 要改的调用点（读玩家或击杀者的原始坐标，用来算距离或位置）
1. `SiegeGroup.referenceDistance`（4D1 搬过来的，基线 `SoldierBrainGoal.java:581`）：决定兵睡不睡（超过 160 格就睡）、多久看一次目标、多久重新寻路。
2. `SiegeInfantry.spawnSquad`：
   - `:223`：附近有没有玩家；
   - `:228`：城内玩家数。
   - 只有坐车玩家时 `near` 为空，每次尝试都被判成"no player within 256"，这个班刷不出来，被放进等待队列（`:198`，每城最多 8 班）。
3. `SiegeInfantry.objectives`（`:397`）：玩家在哪个扇区，决定小队去哪。
4. `SiegeInfantry.spawnPoint`（`:562`）：刷兵点离最近玩家的距离。
5. `SiegeInfantry.testSquad`：`:635` 找城镇，`:654` 找可站格，`:657` 找不到时退回 `p.blockPosition()`，`:659` 定目标点。坐车下指令时，这些都会落在船坞里的船上。
6. `SiegeInfantry.spawnContest`（`:685`、`:691`、`:704`，CZ-G 据点反攻）：`near` 为空时直接返回 −1（`:693`），反攻步兵从不出现。
7. `SoldierHearing`：
   - `atEntity`（`:30-33`）把声音记在 `p.position()`；
   - `atPosition` 在 `:40` 拿 `p.position()` 和声音位置比距离。
8. `SiegeInfantry.down`（`:310`、`:315`）：记击杀者位置用 `killer.position()`。坐车击杀时，小队的报复点和城镇搜索记忆都写成船坞坐标；`SoldierSearch.sighting` 会重开搜索，连带冲掉原来有效的记忆。
9. `SiegeInfantry.contact`（`:143`）：已经在用 `playerPos`，但结果没过 inWorld，而且每个兵、每个玩家都换算一次。

### 2.4 有意保留原始坐标的地方（理由逐条写；合同白名单按这张表列）
- `SoldierBrainGoal.chest(p)`（`:541-542`）、`lookRays` 里的 `p.distanceToSqr(s)`（`:445`），以及 `SoldierFire` 命中判定里的 `p.getBoundingBox()`（`:78`）、`p.getEyePosition()`（`:128`）：只对**步行**玩家生效。坐车玩家不当人员目标（`:297` 判 `playerShip(p) != 0` 后跳过，`follow` 在 `:431` 同样跳过），所以原始坐标就是世界坐标。
- `SoldierFx.send` 的 `p.distanceToSqr`（`SoldierFx.java:33`）：决定把枪口特效发给谁，和原版 `sendParticles` 的口径一致。见第 8 段风险。
- `SoldierWhere` 和 `SoldierPlayers.at` 本身：必须读原始坐标才能判断要不要换算。

### 2.5 攻城的占领口径
攻城本身判占领用 `SiegeTally.sectorOf(sec, x, y, z, ground, aboardAircraft)`（`SiegeTally.java:22-27`），会排除高度带以外的玩家和飞机上的玩家（`CampaignCitySiege.java:415-417`）。

## 3 设计（定死）
### 3.1 新增纯类 `SoldierWhere`（加进 `PURE`）
- `static final double WORLD_LIMIT = 2.7e7`。测试断言它等于 `CrewRules.WORLD_LIMIT`，`CrewRules.java` 加进测试编译源。
- `inWorld(x, z)`：同口径。
- `pick(double rx, double ry, double rz, Supplier<double[]> convert)`：
  - 原始坐标在世界内：直接返回 `{rx, ry, rz}`，不调 `convert`；
  - 否则调 `convert`（惰性），结果在世界内就返回它，否则返回 null。
- `nearest(double[][] pts, x, z)`：水平最近距离；`pts` 为空时返回 `Double.MAX_VALUE`。
- `count(double[][] pts, x, z, r)`：r 以内的点数。
- **按 tick 的缓存**：新增顶层纯类 `SoldierWhereCache`。
  - `get(long tick, UUID id, Supplier<double[]> compute)`：换 tick 时清空。只用于主世界：调用方只有主世界的围城代码，注释里写明（复审 B4）。同一 tick 内同一个 id 只算一次，**换算失败的结果也缓存**（用 `containsKey` 判断，或存哨兵值）。
  - 提供 `computed()` 计数，给测试用。
  - `clear()`。

### 3.2 MC 侧
- `SoldierPlayers.at(ServerLevel l, ServerPlayer p)`：
  - 返回 `SoldierWhereCache.get(l.getGameTime(), p.getUUID(), () -> SoldierWhere.pick(原始坐标, () -> CampaignIntel.playerPos(p) 转数组))`；
  - 缓存是 `SoldierPlayers` 里的一个静态实例，只在服务端线程用；
  - `SiegeInfantry.unload` 时调 `clear()`；
  - 结果为 null 时，调用方跳过这名玩家。
- `SoldierPlayers.points(ServerLevel l, List<ServerPlayer> ps)`：一次性算出 `double[][]`，null 的不放进去。供 `spawnPoint` / `spawnContest` 的内层循环使用，不要每轮都调 `at()`。

### 3.3 2.3 各调用点怎么改（拿到 null 就跳过）
| 编号 | 位置 | 改法 |
|---|---|---|
| 1 | `referenceDistance` | `SoldierWhere.nearest(points, sx, sz)`，旁观者照旧排除 |
| 2 | `spawnSquad` | `near` 和 `players` 都用 `at()`，`players` 用 `SoldierWhere.count` 算。成功日志 `:247` 加上 `players` / `flying` / `vehicles` 三个数（复审 B2） |
| 3 | `objectives` | 改调 `SiegeTally.sectorOf(sec, at.x, at.y, at.z, ground, aboard)`，和攻城的占领口径一致：高空飞过、坐在飞机上的不算占扇区。`aboard` 直接调 `CampaignIntel.airborne(l, p)`。`ground` 在 `SiegeInfantry` 里**同口径重写**，给现有的 `ground(l, SiegeSoldier)`（`:149-152`）加一个按 xyz 的重载：区块已加载（`getChunkNow`）时取 `MOTION_BLOCKING_NO_LEAVES` 地表高度，未加载时返回 `floor(at.y)`，和 `CampaignCitySiege.ground`（`:922`，私有方法，调不到）一致（复审 N1） |
| 4、6 | `spawnPoint` / `spawnContest` | 开头算好 `points`，内层用 `SoldierWhere.nearest` / `count` |
| 5 | `testSquad` | 用 `at` 找城镇；可站格从 `at` 出发，找不到时退回 `BlockPos.containing(at.x, 地表高度, at.z)`（用 heightmap 落地，不刷在飞机机体里）。取地表高度前先用 `getChunkNow` 判断区块已加载，未加载就不刷，并告诉玩家（复审 N4：只读已加载区块）。原始坐标在船坞时，看向方向用 `VsPhysics.directionToWorld(ship, look, false)` 换算；找不到船就照用原方向，标为运行待验。玩家在船上时，从载具包围盒外 2 格起找可站格，避免刷进车体 |
| 7 | `SoldierHearing` | `take()` 里先做便宜的过滤（音量、主世界、`enabledNow`、20 tick 节流）；`atPosition` 在开头先查一遍这些，再做换算（复审 B5）。`atEntity` 用 `at()`。`atPosition` 先拿声音位置：在世界外时才过 `BlastWorldPoint.worldOrNull`，结果**再过 inWorld**，不过就丢掉；比距离用 `at()` |
| 8 | `down` | killer 是真玩家（排除 `FarCoordEntityGuard.isForgeFakePlayer`，即 TAOV 的 AiBoundFakePlayer）时用 `at()`。其他击杀者（含假玩家，它们坐在 AI 船上，同样在船坞里）的位置要过 `SoldierWhere.inWorld`，代码里不再出现裸的 `killer.position()`。拿到 null 或不在世界内时，不记搜索，报复点退回兵自己的位置（复审 N3） |
| 9 | `contact` | 改走 `at()`，用缓存，并过 inWorld |

### 3.4 不做
- 坐车玩家也当人员目标：不做，保持只打载具。
- 改 `CampaignIntel`、改阈值、改数值：不做。

## 4 验收（不许删改）
### 4.1 "只有坐车玩家"场景（离线，直接喂生产用的纯函数）
- 一名玩家原始坐标 (2.87e7, 64, 2.87e7)，`convert` 返回城中心旁 20 格。用 `SoldierWhere.pick` → `nearest` / `count`，再接 `SoldierPathBudget.asleep` / `look`，以及 `SiegeSectors.of(CityPlan)` 的扇区判断：
  - 最近距离 20，不睡，看目标周期是近档 5 tick；
  - 城内玩家数 1；
  - 扇区判断按 `SiegeTally.sectorOf` 断言，至少三个用例（复审 N2）：
    - 坦克驾驶员在地表附近：返回该扇区；
    - 飞机上的玩家高出地表 30 格：返回 −1；
    - 步行玩家低于楼顶 25 格：返回 −1。
- **反例**：
  - `convert` 也返回船坞坐标，`pick` 返回 null，`nearest` 为 `MAX_VALUE`（睡），城内玩家数 0；
  - `convert` 返回 NaN，结果同上。
- **步行玩家**：原始坐标在世界内时 `pick` 不调 `convert`（计数为 0），返回原始坐标，逐项不变；扇区判断改按 `sectorOf`（见第 5 段第 5 条）。
- **缓存**：同一 tick 内同一个 id 只算一次；换 tick 重算；换算失败也只算一次；`clear` 后重算。

### 4.2 回归（在旧代码上必须失败）
- 合同"2.3 列的调用点都走 `SoldierPlayers.at` / `SoldierWhere`，除 2.4 白名单外不再读原始坐标"。白名单逐项写出（文件:方法）。
  - 这条合同在基线树上实跑一次，证明它失败。做法（复审 B1）：复制当前树，用 `git show <基线>:` 还原 2.3 涉及的文件，跑 `contract` 段，断言失败。输出贴进第 7 段；
  - 在新代码上通过。
- 合同的正则要覆盖这些写法：`p.getX()`、`p.getZ()`、`p.position()`、`p.blockPosition()`、`p.distanceToSqr(`、`p.getEyePosition()`、`killer.position()`。

### 4.3 新增变异体
- `pick` 不检查 inWorld：由 4.1 的反例杀死；
- 缓存不按 tick 失效：由缓存测试杀死；
- `referenceDistance` 改回 `p.getX()`：由合同杀死；
- `down` 改回 `killer.position()`：由合同杀死。

### 4.4 旧检查
- `test_soldier_rules.py` 全过，变异体全部被杀。
- SIEGE：`air_entry` / `air_trace` / `glue` / `hud_cache` / `rules` / `tanks --no-mutants` 全过；跑完还原 `docs/ai/previews/pl016/`。

### 4.5 编译
容器里编不了，交整合会话构建。

### 4.6 实跑（交整合会话；用户点名）
- **前提**：生存模式、没有被豁免（`pickGround` / `pickAir` 会排除被豁免玩家的载具，`CampaignCiws.java:60`）；开 `-Dradaraddon.soldier.debug=true`。
- **RPG 兵**：坐坦克停在被围城镇的地面上，用 `/campaign siege soldiers 4` 刷一个班（坐车时 `testSquad` 会编入 RPG 兵，`:641-643`），然后倒车到 10 格以外（RPG 最小射程 `SoldierRocket.MIN_RANGE`）。看 RPG 兵是否朝坦克开火。
- **增援**：坐在车里等一次增援。刷兵日志 `:247` 加上 `players` / `flying` / `vehicles` 三个数，作为"这名玩家算在城内"的证据。
- **防空兵**：开低空飞机在城上空盘旋，等一次增援，看日志里的 kinds 是否含 3（Verba）、Verba 是否开火。备选（复审 B3）：直升机悬停在离地 6 格以上，执行 `/campaign siege soldiers 4`，这时会编入 Verba，并刷到地面。
- **新旧 jar 对照**：旧 jar 不要用 `testSquad`（会刷进船坞），看 `:198` 的 "waits for a player" 日志；新 jar 看到增援刷出、兵喊话、开火。

## 5 敌兵行为变化（用户要求写清；整体难度上升，以前坐车进城相当于隐身）
1. **增援会刷出来**：以前只有坐车玩家时，增援班被判成"附近没玩家"，一直排队（每城最多 8 班）。修后进城时，每 5 秒最多补 6 班，直到 24 人上限。**这是最明显的变化。**
2. **兵醒过来**：载具在 160 格内，兵开始思考；48 格内每 5 tick 看一次目标。
3. **打载具**：
   - RPG 兵打地面载具，防空兵打低空飞机。条件是刷班当时你在车上或在飞（`SoldierSquads.compose`）。
   - 步枪兵、机枪兵、精确射手在射程 0.8 倍内也打载具（`SoldierTargets.java:44`）。
   - 命中时按 `VEHICLE_CHIP = {0.08, 0.06, 0.20}` 的概率拆掉载具上硬度不超过木板的方块（`SoldierKind.java:40`、`RcwsGuns.java:99`）。这条会**新增载具受损**。
4. **坐车击杀会招来报复**：同队的兵会朝你的载具位置报复、探身；RPG 兵会朝搜索记忆里的点盲射（`SoldierBrainGoal.java:262-271`）。
5. **小队目标**：你开车进的扇区算"玩家正在占"，按攻城口径；高空飞过的飞机不算。**步行玩家也有变化**（复审 N2）：现在要求和地表的高度差在 20 格以内。以前不看高度，现在在高楼低层（地表取楼顶）或地下的玩家，不再让小队把那里当成"玩家正在占"。这和攻城判占领一致。
6. **刷兵点**：不会刷在离你载具太近的地方。
7. **听觉（代码审查 H1，影响步行玩家）**：
   - 修好前，听觉从 SOLDIER-2b 起就**从来没生效过**：节流计时的初值是 `Long.MIN_VALUE`，相减后溢出成负数，每秒放行一次的闸门永远不开。
   - 修好后，玩家（步行或坐车）3 格内音量 ≥0.8 的响声会被城里的兵听到，例如开枪、爆炸、开门。兵会把那个位置记进城镇搜索记忆并派人去查，每秒最多记一次。坐车时记的是世界位置。
   - 这是用户 11-09 要的"搜索玩家"功能第一次真正跑起来，不是新加的规则。
8. **CZ-G 据点反攻**：坐车争夺据点时，反攻步兵（含 RPG）会出现。以前从不出现。GV-21（CZ-G 作者）11-18 已回复同意，并提醒 `:685`、`:691`、`:704` 三处必须一起改：只改 `:685` 的话，`:704` 仍按船坞坐标算距离，路点会全部因为超出 REACH 被拒。坦克那边已经用 `playerPos`，不受影响。
9. **假玩家击杀（代码审查 L3）**：TAOV 的 AI 假玩家打死兵时，不再写进城镇搜索记忆（基线会写）。报复点照常记，前提是位置在世界内。士兵本来就不把假玩家当目标，所以不记更合理。

## 6 自检（交付前逐条勾）
- [x] 已推送。提交号：r1 `992eb4dd7`，r2 `3df5f3276`，r3（复审的低优先级项）在它之后。
- [x] 编译：未编译，容器里没有 Gradle。审查者逐处核对过 1.20.1 的 API。
- [x] 测试与回归：通过数、在基线树上失败的回归输出，见第 7 段。
- [x] 缓存：换 tick 时清空，`unload` 时清空（`SoldierPlayers.WHERE.clear()`）。听觉的节流计时也在 `unload` 时复位。
- [x] 协议、存档、注册：未改。
- [x] 接口通知：已发 GV-21，对方 11-18 回复同意，见第 5 段第 8 条。

## 7 结果（执行者填）
**r1 实现（soldier 会话，11-18）**：
- **新增纯类**：`SoldierWhere`（`pick`、`nearest`、`count`、`inWorld`、`WORLD_LIMIT`）和 `SoldierWhereCache`，都加进了 `PURE`。
- **MC 侧**：`SoldierPlayers.at` / `points`，缓存放在静态字段 `WHERE`，`SiegeInfantry.unload` 时清掉。
- **2.3 的 9 处都已改**：
  1. `referenceDistance`；
  2. `spawnSquad`，成功日志加了 `players` / `flying` / `vehicles`；
  3. `objectives` 改用 `SiegeTally.sectorOf`，`ground` 按同一口径加了重载；
  4. `spawnPoint`；
  5. `testSquad`：
     - 用世界坐标；
     - 视线方向用 `directionToWorld` 换算，运行待验；
     - 从载具包围盒外 2 格起找落脚点；
     - 找不到时落到已加载区块的地面，区块未加载就不刷，并提示玩家；
  6. `spawnContest` 的三处；
  7. 听觉：先做便宜的过滤再换算，船上的声音用 `worldOrNull` 换算后再过一次 inWorld；
  8. `down`：真玩家用 `at()`，其他击杀者要过 inWorld，不知道位置时不记搜索，报复点退回兵自己的位置；
  9. `contact`。
- **白名单**（2.4 加上本卡新增的两处，合同检查里逐项列出）：
  - `down` 里 `var k = killer.position();`，紧接着过 inWorld；
  - `testSquad` 里 `SoldierWhere.inWorld(p.getX(), p.getZ())`，用来判断玩家是否坐在船上；
  - BrainGoal 的 `chest()` 和 `lookRays` 里的 `p.distanceToSqr(s)`，只用于步行玩家。
- **测试**（`test_soldier_rules.py --no-mutants`）：15729 项通过，0 失败。soldierfix1 段覆盖：
  - 只有坐车玩家的场景：醒着、看目标间隔 5 tick、算城内人数 1；
  - 旧做法对照：睡着、城内 0 人；
  - 反例：换算结果仍在船坞、NaN、为 null；
  - 步行玩家不调用换算；
  - 缓存：同一 tick 只算一次、失败结果也缓存、换 tick 重算、clear 后重算；
  - `sectorOf` 三个用例；
  - `WORLD_LIMIT` 等于 `CrewRules.WORLD_LIMIT`；
  - 合同：4 个文件里没有读原始坐标，白名单除外。
- **回归**（4.2）：复制当前树，把 `SiegeInfantry`、`SiegeGroup`、`SoldierHearing`、`SoldierPlayers` 用 `git show bcb6d0b52:` 还原，跑 soldierfix1 段：18 项通过、6 项失败，退出码 1。失败的是 3 个文件的"读原始坐标"检查，以及缓存清理、声音换算、扇区口径三条合同。符合"在旧代码上失败"。
- **编译**：未编译，容器里没有 Gradle。
- **完整变异与 SIEGE 测试**：`test_soldier_rules.py` 带变异体完整跑，44 个变异体全部被杀，其中新增 4 个；S8 之前的旧代码上合同检查照常失败。SIEGE 的 `air_entry` / `air_trace` / `glue` / `hud_cache` / `rules` 全过，`tanks --no-mutants` 4503 项 0 失败，跑完已还原预览图。

**r2（按代码审查修，11-18）**：
- **H1**：`SoldierHearing.lastTick` 初值改为 `Long.MIN_VALUE / 2`，`unload` 时复位（`SoldierHearing.clear()`）。行为变化写在第 5 段第 7 条。
- **M1**：`testSquad` 无条件取玩家所在船（`CampaignPlayerShip.ship(p)`），站在甲板上也一样，用它的包围盒推开刷兵点。只有原始坐标在船坞时才换算朝向。
- **L1**：新增纯函数 `SoldierWhere.exit`，算出看向方向穿出包围盒的距离，再加 2 格；回退点改为那里的地面（区块须已加载）。
- **L2**：`ground` 的注释写明和 `CampaignCitySiege.ground` 的差别（只在世界高度之外不同）。
- **L3**：登记在第 5 段第 9 条。
- **L4**：补"高出地表 12 格"用例：在飞机上算不在扇区，在屋顶上算在扇区。
- **L5**：船上的声音再试一次正向换算，本卡不做，保持卡的设计。
- **M2**（合同漏网）：
  - 正则加上 `getY` 和 `((ServerPlayer) x).` 这种强转写法；
  - 4 个文件里禁止直接调 `CampaignIntel.playerPos(`；
  - 白名单每一项要求恰好出现一次；
  - 钉住几句关键代码：`down` 里的 inWorld 过滤和 `known` 判断、`SoldierPlayers.at` 里的 `playerPos`、两处 `points(l, near)`、听觉计时的初值。
  - 用审查者列的漏网写法加听觉初值，共 9 个植入，在临时副本里逐个跑 soldierfix1 段，**全部抓到**。
- **新变异体**：听觉初值改回 `MIN_VALUE`；`exit` 去掉 x 正方向那一项。
- **测试**：`test_soldier_rules` 15743 项通过、0 失败；带变异体完整跑，46 个变异体全部被杀，S8 之前的旧代码上合同检查照常失败。

## 8 风险与未知
- **N3（复审）：听觉是全局每秒一次。** 主世界里任何一名玩家 3 格内的响声，都会占掉这一秒的名额，哪怕他离被围城镇很远，城里那一秒就听不到城内的声音。这是 2b 的原设计，以前听觉从没生效过，所以没暴露。多人时如果明显，另开卡改成"先确认有城镇在听，再计入名额"。
- **N4（复审）：实跑补一项。** 开 `-Dradaraddon.soldier.debug=true`，在被围城里开一枪，日志应出现 `heard something at`。这条验证听觉第一次真正生效。
- 修后坐车进城会明显变难（第 5 段），需要用户实跑确认能不能接受。
- **待核实**：原版的实体追踪、区块 entity-ticking、`playSound` / `sendParticles` 的广播都按玩家原始坐标判断。坐车时可能看不到枪口烟、听不到枪声，甚至城里的兵根本不 tick。如果是最后一种，本卡修完也看不出变化。要看 VS 有没有对应的 mixin。新 jar 下兵仍然不动时，先看 debug 日志里 `rays peak/tick … soldiers N` 和喊话行。
- `playerPos` 在换算链回退时会打一次 warn，只打一次。
- `testSquad` 的看向方向换算标为运行待验。
- **已知项（11-18 实机录像发现，用户定为保持现状）**：`SoldierPlayers` 的坐标按 tick 缓存（`SoldierWhereCache`）。同一 tick 里先传送再刷班（`testSquad`），会按传送前的位置刷。正常游玩只差一 tick 的移动，影响很小；台架提前一 tick 传送来绕开。

## 9 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- **审卡 r1**（Opus 5.5 / 高 子会话，11-18）：退回。M1–M10 已在 r2 改完：
  - M1、M2：补上漏改的 `down`、`testSquad:657`；
  - M3：`at` 和 `pick` 统一成一套规则，并写明 TK-004 的例外；
  - M4：纯类和缓存放进 `PURE`，`CrewRules` 加进编译源；
  - M5：白名单逐项写出，合同正则补全；
  - M6：回归改成可在基线上失败的合同；
  - M7：声音位置换算后再过 inWorld；
  - M8：第 5 段补上刷兵、CZ-G、拆块、报复、扇区口径；
  - M9：实跑步骤写具体；
  - M10：第 2 段抄 TK-004 的不变量和无效试法。

  S1–S7 已采纳：`contact`、`points` 数组、看向方向、缓存键、风险项、变异体、行号。
- **审卡 r2 复审**（同一子会话）：有条件通过。N1–N4 和 B1–B5 已在卡上改：
  - N1：`ground` 同口径重写；
  - N2：`sectorOf` 对步行玩家的影响写进第 5 段，补三个用例；
  - N3：`down` 里非玩家击杀者也过 inWorld；
  - N4：`testSquad` 只读已加载区块；
  - B1：写明回归的做法；
  - B2：日志加数；
  - B3：防空兵备选测法；
  - B4：缓存只用于主世界；
  - B5：`atPosition` 先过滤再换算。

  B6（`points` 按 tick 缓存）留给实现时看。按审卡人意见可以开工，不再整轮审卡。
- **代码审查 r1**（Opus 5.5 / 高 子会话，11-18）：修后合。
  - 必须修：
    - H1（高，老问题）：听觉节流溢出，听觉从未生效；
    - M1：`testSquad` 推开刷兵点只看"坐着"这一种情况；
    - M2：合同有 8 种写法漏网。
  - 低优先级：L1–L5，另有第 6 段自检没勾。
  - 审查者确认没问题的：9 处调用点全部改对；`pick` 和缓存的语义；`down`、objectives；编译（人工核对）；回归能复现；新增 4 个变异体都被杀；性能和约束。
  - r2 已修，见第 7 段。
- **代码审查 r2 复审**（同一子会话）：**通过**。H1、M1、L1–L4 已落实，L5 不做的理由可以接受；M2 列的 8 种漏网写法现在抓到 7 种，剩下 1 种只在故意绕过时才会出现；没有新引入的缺陷。低优先级 N1–N4 已在 r3 改：
  - N1：钉住 `hull` 守卫、回退点、包围盒的 inWorld 守卫、`clear()` 复位值；补"点在盒外、朝盒子看"的 `exit` 用例；正则加 `getPosition`。lambda 里提前 return 这种故意绕过不在合同能防的范围内，靠代码审查。
  - N2：第 5 段的编号顺序已订正，提交号已补。
  - N3、N4：写进第 8 段。
