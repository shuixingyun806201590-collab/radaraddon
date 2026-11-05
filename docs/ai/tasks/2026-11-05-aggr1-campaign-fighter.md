# AGGR-1 战区 noxes 战斗机：持续逼近、不按距离档发射、有限三九规避

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户反馈 11-05（父会话转派，AI 行为调优会话 AGGR-1）
- 执行：Claude Opus 5.5 / 高（本会话，云端）；允许替代：无
- 准入：推送 GitHub；本容器无 Gradle，只能 javac 编译纯类 + 离线台架
- 审查：Claude Opus 5.5 / 高 或 Claude Fable 5.1，非本会话；专责验收：无（不碰制导律/导引头）
- 基线：`integrate-20261014@b7c1eed4` ｜ 分支名：`feat/aggr-fighter`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（TAOV 唯一持杆者、飞控律，本卡不改持杆/飞控）；经验 [机炮](../../../工作经验/lessons/ai-close-guns.md)（BVR/FOX2 包线文本被 `test_ai_close_guns` 钉住，不许改）
- 不许碰：`applyBvrEnvelope`/`applyFox2Envelope`/`fireBvrFar`/`fireFox2`/`launch` 函数体、DsGraphProgram 默认图、TacPlanner/AcePilot/ACM/Ga/Heli、NBT（`save`/`load`）、协议、注册 ID

## 1 目标与玩家可见结果
战区里的 noxes 战斗机：一直向玩家压近转入近距缠斗；任何距离满足基本条件就发导弹；来袭导弹时偶尔三九侧飞，最多拉开约 300 格，之后再追回来；规避次数和时长有上限。

## 2 已证事实（基线 b7c1eed4，文件:行）
- 谁在飞：战区 FIGHTER 栏位 0/1 = `default:noxes-FOX2/FOX3`（`CampaignSiege.java:18,22`），`newAi` 不含 0/1（`:39`），所以不走 CampaignAiPilots/GaDriver。`CampaignBodies.update` 对有挂架的 noxes 由 `BvrAirGhost.isPiloted` 判（`CampaignBodies.java:492`），`BvrAirGhost.java:61` 调 `FighterAirPilot.tick`。`holdsPilot` 在 ENGAGE+盯玩家载具+航迹新鲜时返回 false（`CampaignBodies.java:197`），FighterAirPilot 才往下飞（`FighterAirPilot.java:330-331`：TacRoster 默认关；holdsPilot 为 true 时战役 CampaignSteer 飞）。绑定时 `airProgram(...,bvr=kind==FIGHTER)` → BVR_DEFAULT（`CampaignBodies.java:577`，`DsGraphProgram.java:149`），FOX2 与 FOX3 都是 BVR 图。AcePilot 只飞 `u.ace`（FV-80）；ACM 需 `/radar_acm`。
- 保持距离来源（`FighterAirPilot.java`，基线行号）：`applyBvrEnvelope` 没到过 1600 先 SEPARATE（`:2933`）；雷达两发后 `bvrPass` SEPARATE 到 2200（`:2923,2931`）；红外两发后 SEPARATE 到 450（`:2936`）。发射距离档：`fireBvrFar` 800–2200（`:1371`），`fireFox2` 85–800 且 <450 再 20% 掷骰（`:1403,1422`），`tickBvr` 同档（`:1481`）。
- 规避：BVR 图 IF_INBOUND→CHAFF→TURN_BEAM→GOTO 循环（`DsGraphProgram.java:511-517`），CHAFF 走 `steerDefendLine` 告警期间一直 90° 侧飞（`FighterAirPilot.java:1967`），无次数/时长上限。
- 共用：FighterAirPilot + BVR 图也飞 DS、/cai、野生 noxes（`refreshGraph` 的 `frameBvr`）；必须隔离。
- 远处静态壳 `CampaignShell` 的 FOX3 锁定/发射（`CampaignShell.java:167`）是壳带内的虚拟逻辑，不在本卡范围。

## 3 设计（定死）
- 新顶层纯类 `ai/CampaignFighterPress`（无 Minecraft 类型，每个 FighterAirPilot 一个实例，不存档）：
  - `eligible(on, campaignUnit, fighter, ace, blueprint, graphBvr)`：开关开、战役单位、FIGHTER、非 ace、BVR 图、蓝图 `noxes*`（排除 `-bomb`/`-jdam`）。
  - `step(...)` → FACE / GUN（≤250）/ BREAK（<25 防撞）/ EVADE。EVADE：告警且本目标规避 <3 次且冷却结束；航向 = 导弹视线 ±90°（取离当前航向近的一侧，整次不换边）；结束条件：对玩家已拉开 ≥300、或 200 tick、或告警消失 20 tick 且已飞 ≥40 tick；结束后冷却 200 tick。换目标清零。
  - `weapon(...)`：规避/防撞中不发；<85 不发（原红外最小射程，防自伤）；自己的弹前 4 秒仍在飞或未到下一发时间不发；红外：≤800 且机头 ≥0.95；雷达：≤2200（有雷达图时再 ≤rMax）且机头 ≥cos18°。`fired(now, range)` 设下一发 = range/200×20 tick，夹在 30–200。
- `FighterAirPilot`：`refreshGraph` 开头 `pressAct=-1`；非直升机路径在 `applyBvrEnvelope` 后调 `applyPress`（每 20 tick 用 `CampaignRuntime.unit` 刷新 `pressOn`；空中目标且图意图不是 RTB/HOLD 时覆盖 `graphKind`：FACE/FIRE_GUN/SEPARATE/TURN）。`tickBvr` 开头 `pressAct>=0` 时转 `tickPress`（告警时放干扰弹；导弹走原 `launch()`：机头、航路、挂架、bench 保持）。`applyGraphMotion` 加 EVADE 分支 `steerPressEvade`（每拍 ≤6°，BEAM 速度）。
- 开关：`-Dradaraddon.campaignFighterStandoff=true` 回到旧行为。
- 存档/网络：无新键、无协议变化。
- 明确不做：不改旧包线与默认图；不改 AcePilot/Tac/ACM/Ga/Heli/舰船；不改 CampaignShell 壳带；不改导弹本身。

## 4 验收（不许删改）
- 台架 `python tools/ai/test_campaign_fighter_press.py`（生产类 + 4 种玩家航线 × FOX3/FOX2，BEFORE=旧路径移植）：
  - AFTER 每局后三分之一平均距离 < 前三分之一；全体平均距离 ≤ BEFORE×0.85。
  - 雷达弹 ≥1600 的占比 ≤0.70，且有 <800 的雷达弹；所有导弹 ≥85。
  - 每局规避 ≤3 次；每次拉开 ≤300（+6 一拍容差）；至少一次拉开 ≥150；≥75% 的规避结束后 15 秒内距离再缩短。
  - BEFORE 模型同一套验收必须失败（演示回归）。
- 单元表（真实类）：资格表、发射门、规避上限/冷却/时长/告警消失。
- 隔离：`src/main` 只改 FighterAirPilot + 新类；旧包线/发射/存档/ACM 函数与基线逐字相同；`tickBvr`/`applyGraphMotion` = 旧体 + 一个守卫；`pressAct` 只在 applyPress 置位。
- 变异体 10 个全部被抓到。
- 相关 AI 回归（36 个脚本）对基线零新增失败。
- 游戏内检查项：战区里 noxes 盯上玩家飞机后距离一路缩短、近距（<800）也发雷达弹/红外弹；玩家发弹后 noxes 侧飞一会儿（拉开不超过约 300）再追回；连续发弹时第 4 发起不再侧飞；野生/DS/ACM/ace 行为不变。

## 5 自检
- [x] 已推送：见第 6 段
- [ ] 编译通过：本容器无 Gradle；只 javac 了 `CampaignFighterPress`；FighterAirPilot 改动编译待验
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败：BEFORE 模型 9 项验收失败
- [x] 无吞异常；无新静态状态（只有开关）
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 与整合线冲突：分支基于 b7c1eed4 当前头
- [x] 未违反 TK-006（持杆仍走 `TaovAirFlightBridge.tickTakeover`）

## 6 结果（执行者填）
- 做了：第 3 段全部。编译通过：仅纯类 javac；**整包编译待验**。运行：离线台架已过；**游戏内待验**。
- 台架（平均距离 / 雷达弹距离）：BEFORE 平均 1185，雷达弹 16 发全在 2089–2199；AFTER 平均 908，雷达弹 119–2199（≥1600 占 0.62，3 发 <200）。AFTER 每局距离逐段下降（如 cross 1619→704→311、headon 1055→71→74、orbit 1476→500→72）；规避每局 3 次，拉开 0–253；BEFORE 规避 1–5 次且告警期间一直侧飞。代价：AFTER 被命中略多（台架 8 局被命中合计 20 vs 7），是放弃无限规避的预期结果。
- 测试：`test_campaign_fighter_press.py` PASS 119 / FAIL 0（含 10 变异体）。36 个相关 AI 回归（close_guns/friendly_fire/campaign_ace/tac_planner/acm_*/ga/heli/rwr/feud/shell 等）基线与改后返回码、FAIL 行逐一相同：22 过、14 基线即失败（本容器环境：Windows `javac.exe` 路径、浅克隆缺 `8eb16ce7^` 等、`campaign_shell` 1 项旧失败），零新增。`workspace.py check` PASS。
- 未验：整包编译、实机；`-D` 开关实机未试。

## 7 风险与未知
- 台架是平面点质量模型，不是 TAOV 飞控；FACE 用 `gunToward`，真机转弯半径/掉速可能让近距追尾比台架慢。
- 一次一发 + 飞行时间节奏是"不按距离档"的折中：若用户要更密，可调 `FLIGHT_SPEED`/`SHOT_HOLD_MAX`。
- 被命中率会升高（无限侧飞没了）；若太难打不中，可调 `MAX_EVADES`/`EVADE_COOLDOWN`。

## 8 审查结论（审查者填）
