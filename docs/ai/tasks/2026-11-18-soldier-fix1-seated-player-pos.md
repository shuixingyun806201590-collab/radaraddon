# SOLDIER-FIX1 步兵读到坐车玩家的船坞坐标（TK-004 同类）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待审卡）
- 来源：紧急 bug。4D1 审卡（S2）发现；用户 11-18 拍板：单开一张卡，改用 `CampaignIntel.playerPos` 并检查 inWorld；卡里写清敌兵会有哪些行为变化；离线测试构造"只有坐车玩家"的场景；实跑时坐坦克进城，看 RPG 兵和防空兵开不开火。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`、`test_siege_*`
- 审查：审卡、代码审查都用 Claude Opus 5.5 子会话（用户 11-18 指定），不是执行会话
- 基线：`feat/soldier-3` 上 4D1 之后的提交（4D1 审过再开工；开工时写死提交号）｜分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：[TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)（坐座椅时玩家实体在船坞坐标；`playerPos` 换算链；世界范围校验）
- 文件范围：`campaign/soldier/*`、`tools/ai/soldier-tests/SoldierChecks.java`、`tools/ai/test_soldier_rules.py`
- 不许碰：`campaign/CampaignIntel.java`（只调用）、`campaign/siege/*`、`ai/ground/*`、Registry、NBT、网络

## 1 目标与玩家可见结果
玩家坐在 VS 载具（坦克、车、飞机）里进城时，步兵按玩家的**世界位置**判断远近：
- 醒着，会看目标；
- RPG 兵会打你的坦克，防空兵会打你的低空飞机；
- 刷兵时也会把你算作"在城里"。

现在的推断是：只有坐车玩家在附近时，全镇的兵都会睡着不动，刷兵也会判错。这是推断，运行待验，见第 4 段实跑。

## 2 已证事实（基线 4D1 之后）
- **TK-004**：玩家坐在座椅上时，实体坐标在船坞里（约 2.87e7 格外）。`CampaignIntel.playerPos(p)`（`CampaignIntel.java:24-32`）把它换成世界坐标；换不了时原样返回原始坐标，所以调用方还要自己做世界范围校验。
- `CampaignIntel.inWorld` 是包私有的（`:43`）。公开可用的同口径校验是 `CrewRules.inWorld(x, z)`（`crew/CrewRules.java:165`），只调用，不改。
- **士兵包里直接读玩家原始坐标的地方**：
  1. `SiegeGroup.referenceDistance`：4D1 从 `SoldierBrainGoal.nearestPlayer` 原样搬过来（基线 `SoldierBrainGoal.java:581`）。它决定睡眠（大于 160 格就不思考）、看目标周期和重新寻路周期。
  2. `SiegeInfantry.spawnSquad`：
     - `:223`：附近有没有玩家，同时决定 `flying`（空中）和 `vehicles`（地面载具，决定是否补 RPG 兵）；
     - `:228`：城内玩家数，决定一个班的人数。
  3. `SiegeInfantry.objectives`（`:397`）：玩家在哪个扇区，决定小队的进攻目标。
  4. `SiegeInfantry.spawnPoint`（`:562`）：刷兵点离最近的玩家多远。
  5. `SiegeInfantry.testSquad`（`:635`、`:654`、`:659`）：指令刷兵时，用下指令的玩家位置找城镇、刷兵点、目标点。
  6. `SiegeInfantry.spawnContest`（`:685`、`:691`、`:704`）：CZ-G 据点反攻，同 2 和 4 的写法。CZ-G 是 GV-21 的玩法，代码在本包里。
  7. `SoldierHearing.atEntity`（`:30-33`）：把玩家实体发出的声音记在 `p.position()`，坐车时就写进了船坞坐标的城镇搜索记忆；`atPosition`（`:37-39`）用 `p.position()` 和声音位置比距离。
- **不受影响的地方**：
  - `SoldierBrainGoal.look` 的人员目标：坐车的玩家本来就跳过（`playerShip(p) != 0`），只打载具，载具位置走 `VsShipCache` / `pickGround` / `pickAir`，已经是世界坐标。
  - `follow()` 同理。

## 3 设计（定死）
- **`SoldierPlayers`** 新增 `Vec3 at(ServerLevel l, ServerPlayer p)`：
  - 返回 `CampaignIntel.playerPos(p)`；如果结果不过 `CrewRules.inWorld(x, z)`，返回 null，调用方跳过这名玩家，不当作在附近。
  - **按 tick 缓存**：`playerPos` 每次都要查一次 VS 船，24 个兵每 tick 都问一遍就太贵了。缓存用静态 `Map<UUID, Vec3>`，加上缓存所属的 tick；换 tick 时清空，`SiegeInfantry.unload` 时也清空。
  - 选择规则做成纯函数 `SoldierPlayers.pick(double rawX, double rawZ, double[] converted)`，或写在新的纯类 `SoldierWhere` 里：
    - 原始坐标在世界内：用原始坐标；
    - 否则用换算结果，换算结果也要在世界内；
    - 都不在世界内：null。

    离线测试直接测这个函数。
- 上面 2 里列的 1–7 处，都改用 `SoldierPlayers.at`，拿到 null 就跳过这名玩家：
  - 1：`referenceDistance` 用 `at` 算水平距离。
  - 2、4、6：`Math.hypot(at.x - ..., at.z - ...)`。
  - 3：`sec.at(floor(at.x), floor(at.z))`。
  - 5：`testSquad` 用 `at` 找城镇、算刷兵点。看向用 `p.getLookAngle()`，方向不受坐标换算影响；高度用 `at.y`。
  - 7：`atEntity` 把声音位置记在 `at`；`atPosition` 用 `at` 比距离。声音自己的位置如果在船坞里，先用 `BlastWorldPoint.worldOrNull` 换算，换不了就丢掉。
- 远近算法、阈值、配额都不改。
- 不做：玩家坐车时也当人员目标（保持"打载具"）；改 `CampaignIntel`。

## 4 验收（不许删改）
- **"只有坐车玩家"场景**（离线，纯函数 + 规则组合）：
  - 一名玩家的原始坐标是 (2.87e7, 2.87e7)，换算后在城中心旁 20 格。
  - 旧做法（原始坐标）：最近距离 > 160，判为睡眠；城内玩家数 0；所在扇区 −1。
  - 新做法（`pick` 之后）：最近距离 20，不睡，看目标周期取近档（5 tick）；城内玩家数 1；所在扇区等于换算位置所在的扇区。
  - 旧、新两条路径都在测试里写出来，断言二者结论不同，这条兼作回归。
- **反例**：换算失败（换算结果也在船坞里）时这名玩家被跳过，不算在附近，不会把兵吵醒到错误的位置。
- **步行玩家不变**：原始坐标在世界内时，`pick` 返回原始坐标，和旧做法逐项相同。
- **缓存**：同一 tick 内对同一玩家只换算一次；换 tick 后重新换算；`unload` 后清空（合同检查）。
- **合同**：士兵包的代码部分（不含注释）不再有 `p.getX()` / `p.getZ()` / `p.position()` 用来算距离。白名单只有 `testSquad` 的看向计算。
- **旧检查**：`test_soldier_rules.py` 全过；变异体全部被杀，新增变异体"`pick` 直接返回原始坐标"会被杀。
- **SIEGE**：`air_entry` / `air_trace` / `glue` / `hud_cache` / `rules` / `tanks`（`--no-mutants`，跑完还原预览图）全过。
- **编译**：容器里编不了，交整合会话构建。
- **实跑**（交整合会话，用户点名）：
  - 坐坦克进被围城镇，停在城内，不下车。看：
    - 日志 `-Dradaraddon.soldier.debug=true` 里士兵在喊话；
    - RPG 兵朝坦克开火；
    - 刷兵日志里这名玩家算在城内。
  - 开低空飞机过城，看防空兵（Verba）是否开火。
  - 新旧 jar 对照：旧 jar 预期兵不动、不开火（印证推断），新 jar 开火。

## 5 敌兵行为变化（用户要求写清）
修好后，玩家坐在 VS 载具里时，敌兵会：
1. **醒过来**：载具在 160 格内，附近的兵就开始思考；48 格内每 5 tick 看一次目标（原来可能一直睡着）。
2. **RPG 兵打你的地面载具**，防空兵打你的低空飞机，步枪兵和机枪兵对近距离载具点射（原有的"载具份额"规则）。这些规则原本就有，只是以前兵睡着了用不上。
3. **刷兵**：你坐车在城内时算作"城内玩家"，增援班人数按玩家数加；载具在场时补 RPG 兵（`vehicles` 判断本来就对，问题在于你没被算进"附近玩家"）。
4. **小队目标**：你开车进的扇区算"玩家正在占"，小队会转去那里。
5. **刷兵点**：不会刷在离你的载具太近的地方。
6. **听觉**：你在车里开枪，或做出其他响动，记进城镇搜索记忆的是世界位置，不再是一个远在船坞的点（以前那个点没有兵会去搜）。

整体是**难度上升**：以前坐车进城等于隐身。这是修 bug，不改数值。

## 6 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：未编译（写明）
- [ ] 测试通过数；回归（新旧结论不同）贴输出
- [ ] 新增静态缓存在 tick 切换和 `unload` 时清理
- [ ] 协议 / 存档 / 注册：未改
- [ ] 接口通知：GV-21（CZ-G 反攻的刷兵也按世界坐标了）

## 7 结果（执行者填）

## 8 风险与未知
- 修后坐车进城会明显变难（第 5 段），需要用户实跑确认能不能接受。
- `playerPos` 在换算链失败时会打一次 warn（`SHIPYARD_WARNED`），只打一次，不刷屏。

## 9 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
