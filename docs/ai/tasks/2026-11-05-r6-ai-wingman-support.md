# R6 召唤友方 AI 队友机（jh17 等）：盘旋待命、自动打报点附近敌方 AI、呼叫后进场一轮

> 给执行者：第 3 段是设计；第 4 段验收不许删改。动 `ai/tac`（GA owner 文件）前必须先过 R6-0 审卡。E1–E8 未拍板前按"推荐"占位，**不许开工 R6-3（付费/入口）**。

- 状态：R6-0/1/2/3 已实现待审（编译/实机待验）；E1–E8 用户 11-05 全按推荐拍板；GA owner 同意由集成会话代表用户给出（条件见第 5 段）
- 来源：用户 11-05 追加需求；[PL-014 第 10 段](../plans/PL-014-tactical-radio-reset-20261105.md)
- 执行：RADIO-R1 会话（Claude Opus 5.5 / 高）；审查：GA owner（`ai/tac` 边界）+ 主会话
- 准入：能推 GitHub；实机由 Grok 4.6 / 用户
- 基线：`integrate-20261014@0ed15eb6`（RADIO-R1 第 1–5 批已合）｜分支：`feat/radio-r6-wingman`
- 部署：本卡不部署
- 相关技术卡：[TK-006 TAOV AI/飞控](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（不变量见第 2 段）
- 不许碰：`GaPlanner`（GF-1/JH-1：只允许加输入）、`GaBallistics`/开火门、TAOV 自身选敌、`TaovPilotAuthority` 新 owner、池船体、`setShouldAITick`、主通道协议

## 1 目标与玩家可见结果
玩家在电台/地图下单"队友机"→ 召唤点上空出现一架玩家方 jh17（真 VS 船 + TAOV AI 蓝图）→ 绕召唤点盘旋；本网新鲜敌对标记附近有敌方 AI 时自己去打；玩家在地图选标记"呼叫打击"→ 下一轮进场打该点（附近有非友方 VS 船则锁船）→ 打完回盘旋并回报；到时/打完预算/召唤者下线即返航消失，按规则退券。

## 2 已证事实（@776db986，研究记录见 PL-014 10.1/10.2）
- 生成样板：`ai/ground/body/GroundTaovSpawn.spawn`（`CampaignBodies.find(key)` → `TaovAiBridge.ensurePoolSlot` → 黑板 → `TaovAISpawningUtils.spawnVehicleFromUnit`，`:44-70`）；战役另有 `spawnChunksReady/clearSpawn/bind`（`CampaignBodies.java:507-584,606-624`）。
- 驾驶：`GaDriver.adopt(l,sid,loadout)`（`:181-195`，ADOPTED 防名单扫描）/`disown`/`drop(:250)`；`GaPilot.memory.anchor`→规划器无目标巡逻绕 anchor 700 m（`GaPlanner.java:207-219`）；`GaPilot.strikeAt`/`fixed`（`:312-334`）只经 `nukeAt` 暴露且永不清；`memory.passes` 每轮 +1（`:298-303`）。
- 选目标：`GaSense.scan`（`:39-66`）非战役机走 `AiMissileTargeting.stillLegalBvr/Player`——不能表达"只打报点附近敌方 AI、永不打玩家"。
- 编队：非战役 zone 一律 `"free"`（`GaDriver.java:105-107`）；僚机直接用长机目标只刷位置（`GaPilot.java:323-330`）。
- 敌我：黑板 `team=TaovFactionBridge.teamKey(玩家)`、`isFriendly=true` + `IffRegistry.setTransient(sid, 网IFF)`；黑板需周期重写（`CampaignBodies.java:500-505`）。
- TK-006 不变量：蓝图只读实时 AI_INFO；同队互打只经 AiFeud；不改 TAOV 选敌；不驾驶池船；转速上限只按 `TaovFlightEnvelope`。无效试法：给池船跳过旧脑、按蓝图名写死对手、每个开火闸门各加仇恨判断。
- 开服 `AIPool.reset` 收回所有 AI（不能拦）；TAOV 全服 12 架上限计入；船号会复用（不能当身份）。

## 3 设计
### R6-0 审卡（GA owner）
确认下列 `ai/tac` 改动面可接受：①`GaDriver.support(l,sid,loadout,anchor,owner)` 与 `adopt` 同规则、加入 ADOPTED，编队 zone=`support:<iff>`（不和任何非支援机编队）；②`GaPilot` 包内新增 `supportOrbit(Vec3)`、`supportStrike(GaTarget)`（设 `fixed`，记 `passes` 基数）与轮末钩子（`passes` 增加即清 `fixed/target`，回巡逻）；③`GaSense.scan` 支援分支：只收战役单位或敌方 TAOV AI 船，且距本网新鲜敌对标记 ≤600 m（呼叫时只认所选标记）；永不收玩家、isFriend、同队、玩家方 AI；僚机目标复核同一判定。
### R6-1 生成+阵营+盘旋+退场（命令先行，不收费）
- 新顶层 `radionet/AirSupportSortie`（召唤者 UUID、网 IFF、船号+生成 tick（代次）、蓝图、anchor、到期 tick、已用呼叫/自主轮数、状态 SPAWNING→LOITER→INBOUND→LOITER…→RTB→GONE）；`radionet/AirSupportOps`（内存表 + 每 20 tick 维护：重写黑板/IFF、到期/召唤者下线/受损/弹药预算用完→`GaDriver.disown`+`TaovAiBridge.purge`）。
- 生成：照 `GroundTaovSpawn.spawn`，黑板 team/isFriendly 如上，`maxTime=-1`，`isInBattle=false`；生成点 = 召唤点上空 300 m（该处区块已加载、`clearSpawn` 空，否则拒绝）；`bind` 式写姿态/初速；然后 `GaDriver.support`。
- 命令 `/radar_ai support summon <蓝图> | strike <标记码> | dismiss | status`（OP，验证用）。
### R6-2 目标过滤+编队隔离+呼叫一轮（R6-0 通过后）
- 按 R6-0 ①–③ 实现；呼叫 = 选标记→`supportStrike`；一轮后回巡逻并给召唤者/呼叫站发"完成一轮"。
### R6-3 电台入口与付费（E1–E8 拍板后）
- `radaraddon:radionet` 升 v3：C2S 召唤/呼叫打击/解散；S2C 队友机状态（并作为本网站点"JH17-1"进 R2 增量）。
- 付费：照 `MiluStrikeOps` + `DsSpawnQuote` 幂等日志（RESERVED/TAKEN/SETTLED/REFUND），退券规则按 E6。
### 明确不做
改 `GaPlanner`/开火门；真实挂架弹药（除非 E3 选②）；打步行玩家；支援机参与 ACM 联合任务。

## 4 验收（不许删改）
1. 离线：`tools/ai/test_r6_wingman.py` 编译真实 `AirSupportOps/AirSupportSortie` 与 `GaSense` 支援分支（世界/TAOV 为替身）：①只返回敌方 AI 船、距标记 ≤600 m；②玩家/同队/isFriend/玩家方 AI 永不入选；③呼叫后 `passes`+1 即清 `fixed`；④到期/下线/受损→退场且只退一次券；⑤船号复用（代次不同）不误认；⑥编队 zone 隔离。每条配旧代码或变异体失败演示。
2. 回归：`test_radio_r1`、`test_acm_r3_joint_tasks`、对地 AI 相关现有测试与基线一致。
3. 实机（待验）：召唤后 10 s 内出现并绕召唤点盘旋；标记附近刷敌方 jh17/地面 AI → 队友机自主攻击；标记附近站一个敌方玩家、停一艘友方船 → 都不打；呼叫打击 → 进场一轮后回盘旋；8 分钟后消失；召唤者下线 → 消失并按规则退券；重启 → 无残留、按规则退券。

## 5 自检
- [x] R6-0 审卡结论：集成会话代表用户同意改 `ai/tac`，条件 = GA/TAC 全套离线回归与基线 worktree 对比零新增失败、非队友机行为不变（测试钉住）。
- [x] E1–E8 拍板记录：用户 11-05 全部按推荐（见 PL-014 10.4）。
- [ ] 每批推送提交号（见第 6 段）

## 6 结果（执行者填）
### 实际改动面（R6-0 审定范围内）
- `ai/tac/GaPilot`：只加字段 `GaSupport support`（非队友机为 null）与一处分流 `seen = support != null ? GaSupport.scan(...) : GaSense.scan(...)`。
- `ai/tac/GaDriver`：`SUPPORT` 集合；名单扫描跳过它、编队簿不收它（`|| p.support != null` / `|| SUPPORT.contains(sid)`）；tick 循环在 `p.tick` 前后各调一次 `support.before/after`（null 时不进）；船不在/回池/停服时同步移除；新入口 `reserveSupport`/`support`/`supportOf`/`supportStrike`/`endSupport`。
- 新 `ai/tac/GaSupport`：盘旋中心钉住 `memory.anchor`；候选表（只收敌方 AI 船/战役单位、本网敌对标记 600 m 内、过 `AiMissileTargeting.stillLegalBvr`、永不收玩家、默认排除玩家载具与所有队友机，PvP 开关放开前两者）；呼叫打击 = 打击点 80 m 内能打的船就锁船、否则打点，`passes` 增加即清 `fixed/target` 回盘旋，90 s 未完成作废；预算呼叫 3 轮/自主 3 轮/AGM 全程 4 发；生成后沿机头给 55 m/s 初速。
- **不改**：`GaPlanner`、`GaSense`、`GaBallistics`、开火门、`TaovPilotAuthority`（沿用 PROGRAM 持杆）、TAOV 选敌。`test_r6_wingman` 的源码钉住检查：基线 `0ed15eb6` 的 GaPilot/GaDriver 每一行原样保留或只追加队友机条件；GaSense/GaPlanner 零差异。
- 电台侧新类：`radionet/AirSupportOps`（召唤/呼叫/解散/维护/结算）、`AirSupportSortie`、`AirSupportLedger`+`AirSupportLedgerEntry`（主世界新 SavedData 键 `radaraddon_air_support`，v1）、`AirSupportSpawn`（TAOV 生成，黑板队伍=召唤者 `TaovFactionBridge.teamKey`、`isFriendly=true`，缺蓝图不生成、失败删孤儿船、周期重写黑板）、`AirSupportCatalog`（E1 六机型、20 券）、`AirSupportEvents`（每秒维护、登录发还待退、下线退款、开服清账、OP 命令 `/radar_support summon <0-5> <iff> | strike <iff> <x> <y> <z> | dismiss | status`）。
- `RadioServerConfig` 加 `airSupport.pvp`（默认 false，E5）。
- 协议：`radaraddon:radionet` **2→3**（`RadioNetOpPacket` 加 x/y/z 与 op 3 召唤 / 4 队友机打击 / 5 解散）。主通道不变（375/251）。
- UI：地图空地右键 → "召唤队友机…" → 六机型 / 解散我的队友机；地图标记右键 → "队友机打击"。
### 规则落地（E1–E8）
E1 六机型无 nuke；E2 20 券、8 分钟、每人 1 架、每网 2 架；E3 虚空弹 + 呼叫 3 / 自主 3 / AGM 4；E4 本网新鲜敌对标记 600 m 内、无标记只盘旋；E5 默认只打 AI、PvP 开关、步行玩家永不进候选表；E6 下线按剩余时间比例退、重启时未打完一轮的全额转待退（下次登录发还）、主动解散不退、坠毁/到期/用完不退、生成或接管失败全额退；E7 召唤者 + 同网任意电台站点（10 格内）可呼叫，优先呼叫者自己的那架；E8 召唤点地面上 300 m，周围 5×5 区块须已加载、生成体积须空。
### 验证
- `tools/ai/test_r6_wingman.py`：48 项通过 + 源码钉住；6 个变异体（候选不看标记、放行玩家载具、轮末不清固定目标、无 AGM 预算、下线全额退、重启连用过的也退）均失败。
- `test_radio_r1.py` 74 项（新增召唤包往返；协议断言 3）。
- 回归（GA/TAC/直升机/地面/ACM/IFF/电台等 45 项 + 新测，基线 worktree `0ed15eb6` 对比，同一 Linux JDK 替身脚本）：**零新增失败**。通过 35 项（含 ga_planner 202、ga_flight 28、ga_aim 29、heli_planner 68、campaign_nuke_mission 81、ground_ai 288 门、acm_r3 37、radio_r1 74）。两边都失败且失败点逐条相同的 9 项为基线既有问题：缺 gradle 类路径文件（air_strike_accuracy/heli_aim/ga_multipass_external/fab_umpk/strafe_fx）、缺 matplotlib（ship_nav）、旧规划器对比（ga_multipass 1 条）、`touch(ours=false)`（taov_campaign_separation 1 条）、ext 协议契约（ship_ai_player 2 条）。`ground_nav` 基线一次挂钟 p99 3.75 ms > 3.5 ms 的负载抖动，本分支通过。
- 过程中抓到一条：`campaign_nuke_mission` 的源码契约要求 `GaDriver` 原样保留 `ADOPTED.contains(sid)) continue;`——队友机判断已改为另起一行，原行不动，该测试 81/81。
- 编译（gradle）/实机：**待验**。javac 语法 + 源码树解析：无语法错误，自有 API 无缺成员。

### 修订（用户 11-05"按你的想法改吧"，采纳我在交付时提的两点）
1. **下线退款**：由"按剩余时间比例"改为"**剩余时间比例与剩余轮次比例取小**"（`AirSupportSortie.logoutRefund`；轮次 = 呼叫 3 + 自主 3）。先把呼叫打完再下线，退不到大半券。生成中下线仍全额退。
2. **玩家方防空按"玩家自己的飞机"判队友机**：新零依赖登记表 `radionet/AirSupportHulls`（召唤时登记，结算/开停服清）。
   - 玩家（非 AI 船）的近防炮 `aps/CiwsVsTargeting.snapshot`：队友机在"玩家方 AI 一律不打"那条豁免**之前**改走玩家载具规则 `unknownSnapshot`（打未知船开关、同码不打、同队/盟友不打、贴自己船体不打）。AI 船的近防炮仍走原 TAOV 路径。
   - 玩家舰船核心敌我 `ai/ship/ShipIff`：队友机不按 TAOV AI 算（`taovAi=false`），由 IFF 码决定：同网码=友军，异码=敌对，未设码按"交战未设码"开关。
   - ECS 防空（本就只打 AI 不打玩家飞机）、战役防空炮（本就不把玩家方 AI 当自己人）不改。
   - 效果：敌方玩家的近防炮/舰船 AI 现在能打我方队友机；同网的照旧不打。
- 测试：`test_r6_wingman` 56 项（新增：先打 3 轮早下线只退 10 券、退款规则取小、同网/敌网近防炮规则、舰船核心同网友/敌网敌）；变异体 7 个（新增"只按时间退"）均失败；源码契约：近防炮分流在豁免之前且限非 AI 船、ShipIff 排除队友机、ECS/战役防空未动。`test_ship_ai_player` 编译清单补 `radionet/AirSupportHulls.java`。近防炮/舰船 AI/ECS/IFF/ACM 等 17 项与整合头 `f43dfb70` 基线对比零新增失败（失败项失败点逐条相同）。编译/实机待验。
- 游戏内补验：⑥敌方玩家（不同 IFF、开"打未知船"）的近防炮会打我方队友机；同网玩家近防炮不打；⑦先呼叫打击 3 次再下线 → 只退约 10 券。

### R6-4/5 四机型 · 弹药无限 · 油尽离场 · 闭环模拟与探针（用户 11-05）
用户："4种飞机 jh17 常规、noxes FOX2 制空、noxes JDAM 炸弹、直升机 AGM+机枪，要做模拟测试和探针确保跑通"；"弹药无限，只有油量限制，到时间自动远离然后消失"。本段取代上文 E1 六机型与 E3 轮次/AGM 预算、修订 1 的"取小"。
- 机型（`AirSupportCatalog`，菜单与命令同序）：0 `jh17` 对地（火箭/机炮/AGM，GaDriver）、1 `noxes-FOX2` 制空（雷达弹+红外弹+机炮，TacDriver）、2 `noxes-jdam` 轰炸（JDAM 抛投，GaDriver）、3 `rseji-AGM` 直升机（AGM+机枪，HeliDriver `KIND_AGM`）。
- 弹药：每 tick 补满（对地 AGM、制空远/近弹、直升机 AGM）；呼叫与自主不再限轮次。开火节奏仍由各规划器自己的间隔管（AGM_GAP、FAR_GAP、CLOSE_GAP、每轮一组），模拟台钉住不会连发。
- 油量 8 分钟：到点 `GaSupport.rtb` → 巡逻中心换成离场点（召唤点沿当前方位外推 4000 m，`SupportOrbit`），不交战、不接呼叫；离召唤点水平 ≥2500 m 或返航满 60 s 即删船。下线退款只按剩余油量比例；返航中下线不退。
- 呼叫：对地机下一轮进场（80 m 内锁船，否则打点），**打出过弹的一轮**结束才完成——闭环模拟抓到：目标在正下方时规划器俯冲 0.5 s 就"飞越脱离"，旧规则把这轮算完成、一发没打；现在留住固定目标再进一轮，120 s 兜底作废。制空/直升机飞到呼叫点盘旋交战：开火后 30 s、或到点 60 s 无目标即完成。
- 制空选敌：只收飞着的敌方 AI 飞机（离地 >20 m），在盘旋中心（呼叫中=呼叫点）或敌对标记 3000 m 内；直升机与对地机同用地面候选表。
- `ai/tac` 新增改动面：`TacPilot`/`HeliPilot` 各加 `support` 字段与一处选敌/扫描分流；`TacDriver`/`HeliDriver` 加 `SUPPORT` 集合、tick 前后钩子（null 不进）与 `reserveSupport/support/supportOf/supportStrike/endSupport`；新 `SupportDrivers`（电台侧唯一入口）、`SupportOrbit`（纯规则）。`TacPlanner/HeliPlanner/HeliBody/TacSense/HeliSense/GaSense/GaPlanner` 零差异（钉住）。
- 探针（OP）：`/radar_support probe` 每架一行：里程碑 生成/接管/到达盘旋/发现目标/开火/完成呼叫/返航/消失（各带秒数）、当前模式、目标、离盘旋中心、累计开火、剩余油量；日志 `[R6]`。"到达盘旋"判据：对地/制空离召唤点 ≤1100 m，直升机 ≤500 m。
- 自检（OP，免费）：`/radar_support selftest <0-3> <iff>`：前方 60 m 召唤（油量 3 分钟），再前 100 m 刷敌方靶机（制空 `noxes`，其余 `T72`）并标本网敌对标记，到位后自动呼叫一次；结束时聊天 `自检 PASS` 或 `自检 FAIL（缺：…）` + 里程碑，靶机一起删。
- 协议/存档：本批无变化（`radaraddon:radionet` 仍 3；`radaraddon_air_support` v1 不变）。
- 验证：`test_r6_wingman` 98 项 + 两段源码钉住（GaPilot/GaDriver 对 `0ed15eb6`，Tac/Heli 驾驶员对 `349e354d`）+ 12 变异体；新 `test_r6_sim` 闭环模拟台：真实三套规划器 + HeliBody + GaSupport + AirSupportOps，喷气机用限转率/限过载质点替身，四机型各飞一整架次（无标记只盘旋→标记旁敌 AI 自主攻击、旁边友军与玩家载具诱饵不打→敌毁回盘旋→呼叫远处第二敌→完成→回盘旋不再开火→8 分钟返航飞远→删船结账）再飞一遍自检，189 项 PASS、6 个变异体（返航无离场点、到点不返航、制空不补弹、对地呼叫后不清目标、没打的一轮算完成、放行玩家载具）均失败。
- 回归（46 项，含 GA/TAC/直升机/地面/ACM/IFF/电台/舰船 AI，基线 worktree 整合头 `349e354d`，同一 Linux JDK 替身脚本）：**零新增失败**。两边通过 36 项（含 ga_planner 202、tac_planner 60、heli_planner 68、campaign_nuke_mission 81、taov_pilot_authority 15、campaign_ace 42、ground_ai 288 门、radio_r1、r6_wingman）；两边都失败且失败点相同的 10 项为既有问题（缺 gradle 类路径 5 项、ship_nav matplotlib、ga_multipass 1 条、taov_campaign_separation 1 条、ship_ai_player 2 条、ground_nav 挂钟 p99）。`ground_tac` 本分支一次挂钟门 0.1553>0.15 ms（两套并跑负载），单独重跑 856 门全过。
- javac（改动的 12 个游戏文件 + 源码树解析）：只缺 MC/Forge/TAOV/JOML 类型与继承的 `setDirty`，自有符号无错。gradle 编译/实机：**待验**。
- 模拟结果（秒，自召唤起）：jh17 到位 2、标记后首发 27.6、呼叫→完成 37.6、→回盘旋 10.8、返航→消失 35.0（2537 m）；FOX2 25.1/84.1/53.0/26.9；JDAM 39.7/34.1/5.7/35.0；直升机 10.5/45.9/8.3/60.0（1744 m，按 60 s 消失）。四机型自检均 PASS。
- 游戏内待验：①每型 `selftest <型> <iff>`，约 3–4 分钟后聊天出 PASS，中途 `probe` 看里程碑；②电台地图召唤四型各一次，标记敌方 AI → 自主攻击，标记旁友军/玩家不打；③呼叫打击后回盘旋；④8 分钟后飞远消失；⑤直升机贴地不入地；⑥FOX2 能打到 TAOV `noxes`。

### R6-6 留空提示（用户 11-05，集成会话转达）
- 节点：剩余油量 50%、2 分钟、1 分钟、30 秒各一次，油尽返航再一次"燃油耗尽，返航离场"（取代原来飞机侧的"油量见底"回报，不重复）。新纯规则类 `radionet/AirSupportFuel`：节点按剩余 tick ≤ 阈值判，已提示的记在 `AirSupportSortie.fuelNoted` 位掩码；一秒内跨几个节点只出一行；开场就已越过的节点（油量不足 2 分钟）记为已提示不刷。3 分钟自检的顺序是 2 分钟（67%）→ 50%（01:30）→ 1 分钟 → 30 秒。
- 内容：`[队友机] JH17-1 剩余油量 04:00（50%），到时返航`（机型-编号、mm:ss、百分比；百分比按显示秒数算，不随维护落在第几 tick 跳）；剩余不足 60 秒与油尽用 §c，其余 §e。
- 发给谁：召唤者（离线跳过）+ 本网态势订阅者（`RadioNetFeed.listeners`：5 分钟内用过本网电台/对讲机的玩家，不续期、不发包），召唤者不重复。每个收件人每秒只收一条聊天，多架同时到节点合并为一行（` | ` 分隔）。召唤者另听一声电台来报音（新 `AirSupportChime`，与 `RadioNetOps.ring` 同音效，只给本人），红色那两条再上动作栏。
- 不存盘：架次本就只在内存（重启时 TAOV 收回 AI、召唤者下线即消失），掩码随架次生灭，重载/重进不会重复（测试钉住）。
- 协议/存档/Registry：无变化（`radaraddon:radionet` 仍 3，NBT 键未动）。电台/地图界面的剩余时间条未做：客户端没有队友机列表，要加就得新增同步字段并升 radionet 版本，留待用户决定。`/radar_support probe` 已显示剩余油量。
- 验证：`test_r6_wingman` 115 项 + 16 变异体（新增：每秒重复提示、不合并、无开场掩码、不发同网）；`test_r6_sim` 201 项（四型整架次 5 条提示按序各一次、同网玩家收到同样 5 条；自检 3 分钟顺序）+ 6 变异体；`test_radio_r1` 全过。javac：自有符号无错。编译/实机待验：游戏内召唤后等 4 分钟看 50% 提示，自检 3 分钟内应依次看到 5 条；同网另一玩家开过电台也应收到。

### R6-7 对讲机轮盘入口（用户 11-05 截图："不是你放哪了"）
- 漏项：之前只接了战术电台地图右键（"召唤队友机…""队友机打击"），没接对讲机长按右键的径向轮盘"呼叫支援 → 场外支援（绿宝石券）→ 场外支援种类"——玩家实际用的是这条链。
- 现在：场外支援种类第 6 项"队友机 20券/8分钟" → 四机型（召唤点 = 冻结准星方向 2048 格射线落点，跳过脚下的船；看天则在玩家头顶）、"队友机打击…"（列本网标记：敌对 → 未知 → 中立 → 友军，同类近的在前，每页 6 个可翻页；没有标记提示先"标记准星"）、"解散我的队友机"、返回。召唤/打击/解散后轮盘关闭，结果在动作栏。新纯规则类 `radionet/AirSupportWheel`；轮盘改 `client/RadioWheelOverlay`。
- 服务端与协议：沿用 radionet 既有 op 3 召唤 / 4 打击（标记代号）/ 5 解散 → `AirSupportOps.summon/strike/dismiss`，与地图菜单同一路径；协议仍 3，未加包字段。
- 验证：`test_r6_wingman` 124 项 + 18 变异体 + 源码契约（队友机在场外支援种类里、四机型/打击/解散发 op 3/4/5、返回链、轮盘关闭、协议仍 3）；`test_r6_sim`、`test_radio_r1` 全过。javac：轮盘与新类只缺 MC/Forge 类型。编译/实机待验：对讲机长按右键 → 呼叫支援 → 场外支援 → 队友机 → 选机型，准星处上空出现；标记准星后 → 队友机打击… → 选标记。

### R6-8 绿名：按 TAOV 自己的"玩家方 AI"写黑板（用户 11-05 截图：召唤出来是红色名字 ship.default.jh17）
- 根因（TAOV 0.7.21 反编译源码，研究分支 `research/taov-controlcraft-ai-20261025` 的 `docs/ai/reference/decompiled/taov-0.7.21`）：头顶名牌颜色只看黑板 `allies` 是否含观看玩家的 TAOV 键 `TaovTeamUtils.getPlayerDataKey`（有记分板队用队名，否则 UUID），含则绿名绿血条，否则红名（`IslandWorker.tickBlackboardSync` → `ShipBlackboardSyncPacket` → `ShipBlackboardGuiObject`）。我们原来只写了 `team` 与 `isFriendly`，`allies` 为空，所以红名。名字显示原始键是因为 jh17 / noxes-jdam 没有 `ship.default.*` 语言条目。
- 改法：照 TAOV `TaovAISpawningUtils.createAllyVehicle` 写：`team` = `allies` 含召唤者键（= `TaovFactionBridge.teamKey`）、`hired=true`、`isFriendly=true`；索敌类型仍 NORMAL（飞行/选敌是我们的驾驶员）。新纯类 `radionet/AirSupportIdentity`（`ok`/`withAlly`）；`AirSupportSpawn.keepInfo` 改为原地补字段（不再整块替换，免得把 TAOV 记的 `hpRemain` 清回满血），黑板没了才新建。自检靶机（`friendly=false`）不进 allies、不 hired，仍红名。
- `hired=true` 在 TAOV 里的连带（逐处读过）：`AIPool.resetEnemy` 不删它；`getAIShipsAround*` 不把它算成玩家附近的敌机；被毁走 `TaovBattleUtils.updateDestruction` 的雇佣分支（只整理队伍船坞的已部署表，没有匹配就不动），不再记成"击毁敌机"（战斗统计、阵营好感、战斗进度）；它造成的伤害记为召唤者队伍的贡献（`ProjectileTracker`）；敌方 TAOV 舰船/舰炮 AI 与我们的敌方 AI（`AiMissileTargeting` NORMAL 只打雇佣 AI）会把它当目标——与玩家雇佣的 AI 一样会被敌人打。TAOV 指挥电台只列船坞 `deployedShipId` 里的船，不会列出队友机。
- 语言：en/zh 补 `ship.default.jh17`（JH-17 攻击机）、`ship.default.noxes-jdam`（诺克斯JDAM轰炸机）、`ship.default.T72`（T-72 坦克，自检靶机）；FOX2、rseji-AGM 原已有。同名蓝图的敌方战役单位也一并显示中文名。
- 同记分板队的玩家键相同 → 也看到绿名；同电台网但不同队的玩家看到红名（与 TAOV 雇佣 AI 一致）。
- 验证：`test_r6_wingman` 129 项 + 20 变异体（新增"不查 allies"）+ 契约（黑板四项、原地补、自检靶机仍敌、四型 + T72 有中英名）；`test_r6_sim`、`test_radio_r1` 全过；读语言文件的 6 个旧测试中 `test_r6_naming`（RCWS 命名旧值）与 `test_fleet_catalog`（缺 deadlystrike 包）在改前 HEAD 同样失败、输出一致，其余 4 个通过。javac 只缺 MC/TAOV 类型。编译/实机待验：召唤后名字应为绿色"JH-17 攻击机"、血条绿色；自检靶机红名。

### 后续
- 对讲机轮盘整体重置（轻点快标、长按松开执行、鼠标直驱、我的标记可改）另开卡：[RW-1](2026-11-05-rw1-walkie-rose.md)，分支 `feat/radio-walkie-rose`（基于本卡分支）。
- 地图 12 点钟盘选进入方向（RW-3，同卡同分支）：`radaraddon:radionet` 协议 **3 → 4**（op 4 的 mission = 进入钟点）；`GaSupport` 增加"就位"阶段。

## 7 风险与未知
- TAOV 可能改写黑板 team/isFriendly → 周期重写（战役已有先例）；生成耗时 ≥250 ms 时可能卡一帧（`CampaignSpawnPace` 预算）。
- 虚空弹与 BOUNDARIES"武器以挂架为准"冲突 → E3 拍板。
- 召唤点区块未加载时无法生成 → E8 备选"从玩家身后 2 km 进场"。
- 新生成的船若被战术/直升机驾驶员的准入拒绝（池化船、无 `ai_flight`、战役/突袭单位），10 s 未接管即删船全额退券，聊天与 `[R6]` 日志给原因；自检会报"缺：接管"。
- 模拟台的喷气机是质点替身，不代表 TAOV 飞控的真实转弯/失速；直升机返航按巡逻速度 25 m/s，通常满 60 s 才删（离召唤点约 1.7 km）。

## 8 审查结论（审查者填）
