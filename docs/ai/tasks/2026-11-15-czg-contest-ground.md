# CZ-G 据点争夺加地面反攻：坦克与步兵从据点连着的公路上开过来

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已推待审（离线已验，游戏内待验）
- 来源：用户 11-15："然后你把坦克和步兵接到据点争夺里面 大概是从据点连接的公路上刷出来"
- 执行：Claude Opus 5.5 / 高（用户直接指派本会话，GV-5 / S5 / GV-21 同一执行线）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac）
- 审查：Claude Fable 5.1 / 最高（另一会话）；专责验收：无
- 基线：`integrate-20261014@7fcb93499` ｜ 分支：`feat/czg-contest-ground`
- 部署：本卡不部署（合整合线后由 Grok 4.6 部署）
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无专卡；经验 [cz3-herald](../../../工作经验/lessons/cz3-herald.md)、[siege-defenders-town](../../../工作经验/lessons/siege-defenders-town.md)、[ground-campaign](../../../工作经验/lessons/ground-campaign.md)
- 不许碰：空中栏位 / 运输机 / 支线 / 胜负规则（`CampaignFront` 只加调用，不改原逻辑）；Registry ID、NBT、SavedData 键；协议；城镇攻城（S3 / S5 / S8）的原有行为

## 1 目标与玩家可见结果
据点争夺的每一波，除了飞机，还有敌方 T-72 和步兵班沿着连到据点的公路开过来、打进据点。进游戏看：守据点时聊天栏提示"敌方地面部队从某方向公路开来"，过一会儿坦克从那条路上开到据点附近开炮，步兵从路上下来朝据点冲；这一波守住（转入支线）或失守后，它们不再进攻，离开玩家视线后消失。

## 2 已证事实
- 争夺状态机 `campaign/CampaignFront.java`：每秒 `siege()`（`:186`）；`holders()`（`:614`，`capture_radius` 内的玩家）为空则不刷栏位；空中 / 轰炸机栏位 `slots()`（`:263`）从据点四周随机方向刷飞机（`entry()`），没有地面单位。
- 据点派出的单位 group = `-(1000 + 据点号)`（`:69`），`siegeUnit` = group ≤ -1000，免战役名额、免节点维护（`capExempt`、`CampaignRuntime:542`）。`clearSide`（`:477`）清掉本据点组里的非移动单位（支线防空车）；T-72 速度 3，是"移动"单位，不在其列，但为免混用，地面反攻用自己的组段。
- 战役坦克 `campaign/CampaignGroundTanks.java`：战役 T-72 单位先虚拟、沿路网行军（`virtualMarch` `:459`），玩家接近才按蓝图建实体（`GroundCampPlan.decide`）。按 `SiegeTankPlan.groupKey` 分排（`:247`）；负键 = 不属节点的排（S5 守城坦克），其目标由 `CampaignSiegeTanks.platoonGoal` 给（`:307`）。`owns()`（`:171`）只在 `ground_ai` 开或守城坦克时接管。
- S5 守城坦克收尾：攻城结束先停火，玩家 `SiegeTankStay.UNSEEN` 外才删车（`CampaignSiegeTanks.tick`），本卡照用。
- 步兵 `campaign/soldier/SiegeInfantry.java`：S8 士兵按"城镇槽位"登记（`BY_TOWN`），`wanted()`（`:111`）要求所属城镇在攻城，否则士兵自己消失（`SiegeSoldier.tick`）。刷点要求：区块已加载、离所有玩家 ≥ 32（先试 48）、离某个玩家 ≤ 256、能站人（`SoldierWorld.standable`）。按城镇索引的数组都有边界检查（`SiegeSightings.report` `town < TOWNS`）。
- 路网 `CampaignRoadQuery.graph(l, zone)` / `centerline(edge)`：节点被毁后，通向它的已建路段在重规划时变成 `RETIRED`，路面和中心线仍在（`RoadPlanner:103`）。

## 3 设计（定死）
- 纯 Java `campaign/contest/ContestGroundPlan`（顶层，无 Minecraft 类型）：
  - 每波同时在场：坦克 `{1,2,2,3,3}`，步兵班 `{1,1,2,2,3}`；支线失败过（`failures > 0`）坦克 +1。
  - 冷却：坦克阵亡后 180 s − 15 s ×（波 − 1），不低于 60 s；步兵班减员到 < 2 人后 90 s；快速测试节奏 ÷4（不低于 10 s）。
  - 组与排键：坦克 group = `-(3000 + 据点号)`；排键 `-(20000 + 据点号)`（远离节点号与守城坦克键）；士兵"城镇"键 `1000 + 据点号`（远离城镇槽位 0..15）。
  - 公路取点：中心线按"从节点那头算"的路程取样点；坦克在 700 m（路短则取末端，至少 200 m、离玩家 ≥ 250 m）；步兵从 min(路长, 260 m) 往节点方向每 4 m 试一个点。
  - 选路：本据点节点的路段（`BUILT / BUILDING / RETIRED`，点数 ≥ 2）按 `(波 × 7 + 本据点已刷次数) mod 路数` 轮换。
- 游戏侧 `campaign/CampaignContestGround`（顶层，每秒由 `CampaignGroundTanks.tick` 调用）：
  - 当前争夺中的据点处于 `WAVE` 且 `holders` 非空 → 补坦克（战役 T-72 单位，虚拟，归属 = 据点区内离它最近的完好节点，`home` = 刷点，同批 15 m 一辆排成纵队）、补步兵班（`SiegeInfantry.spawnContest`，每班名义 6 人，`SoldierRoster.squad` 按玩家数裁）。每次刷出发聊天："据点 #n：敌方坦克 ×n 从<方位>面公路开来" / "敌方步兵一个班从<方位>面公路摸过来"。
  - 坦克排目标：据点内（`capture_radius`）离排长最近的玩家（换目标阈值同 S5），没有则据点中心。
  - 收尾：据点不在 `WAVE`（支线 / 修复 / 占领 / 关闭 / 已删除）→ 坦克停火，玩家 `UNSEEN` 外删车（`CampaignGroundTanks.retire`）；士兵 `wanted()` 为假即消失。
- 挂钩（只加不改原逻辑）：
  - 排键：执行时改为在 `CampaignGroundTanks.plan` 里先判反攻组再取 `ContestGroundPlan.key`，`SiegeTankPlan` 一行未改（`siege` 包被 `test_siege_*` / `test_soldier_rules` 按目录整体编译，引用 `campaign` 包会拖进 Minecraft 类型）。
  - `CampaignGroundTanks`：`owns` / 关 `ground_ai` 时的 plan 与 `revertAll` 不撤反攻车、排目标分支、行军走路网、停火、排所在区（据点区）。
  - `SiegeInfantry`：`wanted` 反攻分支；`city_siege` 关时只清城镇士兵；新增 `spawnContest`（复用 `spawn`）。
- 存档 / 网络：不改。冷却与刷出计数不存档（重启后从头计，最多早刷一次）。
- 明确不做：反攻单位到据点不算失守；不新增 HUD / 语音（只发聊天）；不做运兵车；不改空中栏位。

## 4 验收（不许删改；要改先在卡上申请）
- [ ] 纯规则单测（`tools/ai/test_contest_ground.py`，调用真实 `ContestGroundPlan`）：各波上限、冷却（含逐波递减与下限、快速节奏）、组 / 排键 / 士兵键互不撞且与节点号、守城坦克键、城镇槽位不撞；公路按路程取点（反向中心线、路短、离玩家太近时让开）；步兵候选点由远到近；每条规则一个变异体被抓到。
- [ ] `SiegeTankPlan.groupKey` 对原有组（节点、守城坦克）结果不变：`test_siege_tanks` 全过。
- [ ] `test_ground_campaign`、`test_ground_tac`、`test_ground_chain`、`test_ground_ai` 与基线一致（基线即失败的照实列出）。
- [ ] 改动的游戏侧文件 javac 无新错。
- [ ] 游戏内检查项：开一个测试据点（`/campaign capture` 快速节奏），第一波 1 辆 T-72 + 1 个步兵班从连到节点的公路方向来，聊天有方位；击毁后冷却到期再来；转入支线后它们停火，走远后消失；没有连着的路时日志说明原因、不刷。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`feat/czg-contest-ground@badfbc245`（实现）
- [x] 编译通过：离线 javac（`--release 17`，Forge 类路径）编改动的 6 个文件，改动文件 0 错；整树另有 242 个旧错误，全在未改文件（`TaovNukeStrike` 等，离线类路径缺件）
- [x] 相关测试全跑，各自通过数；失败照实写（第 6 段）
- [x] 回归测试在旧代码上失败：16 个变异体各自被抓（`test_contest_ground`）
- [x] 无吞异常；新增静态状态（`STATE`、本秒据点玩家）在世界卸载 / 停服清空；据点结束时 `SiegeInfantry.clear(士兵键)`
- [x] 协议 / 存档键 / 注册 ID：未改（反攻坦克是普通战役单位，group 用已有字段）
- [x] 与整合线冲突文件：`CampaignGroundTanks`、`SiegeInfantry`、`AGENTS_HANDOFF.md`（基线 7fcb93499）
- [x] 没有违反相关技术卡的不变量（顶层类、tick 路径无 lambda、只读已加载区块）

## 6 结果（执行者填）
- 实现：纯规则 `campaign/contest/ContestGroundPlan` / `ContestGroundState`；游戏侧 `CampaignContestGround`；挂钩 `CampaignGroundTanks`（排键、目标、路网行军、停火、`kept()`）、`CampaignGroundPlatoon.contest`、`SiegeInfantry`（`wanted` 反攻分支、`spawnContest`、`aliveInSquad`、`clearAll` 跳过反攻键）。
- `test_contest_ground`：29 项全过，16 / 16 变异体被抓。
- `test_siege_tanks`：全过，变异体 21 / 21（`SiegeTankPlan` 未改）。
- `test_ground_campaign` 126 项全过；`test_ground_ai` 288 项全过；`test_siege_rules` 全过。
- `test_ground_tac`：ALL PASSED（1084 门）。
- `test_ground_chain`：6 / 390 失败（`car_w_bridge` ×3、`w_sector_c2 partial`、`w_sector_c6 solidHits 7`、陡坡偏航变异体），与纯基线 7fcb93499 逐行相同；本卡未改其编译的任何文件。
- `test_soldier_rules`：检查全过；退出码 1 只因变异体 9（`SoldierRoster`）、16（`SoldierKind` 伤害表）锚点找不到，整合线原有、与本卡无关。
- 游戏内：未验（未构建 jar、未部署）。

## 7 风险与未知
- 坦克刷在 700 m 外是虚拟单位，沿路网行军；路网不含退役路段时会改走别的路或越野（导航自己处理），到得会晚一些。
- 步兵只能刷在已加载区块；玩家视距很小时步兵刷点会离据点很近。
- 反攻步兵不进城镇攻城的 `SQUADS` / `SECTORS`：没有分区目标、搜索记忆和听声，只朝据点中心走、见人开火。

## 8 审查结论（审查者填）
