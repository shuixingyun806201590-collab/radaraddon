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

## 7 风险与未知
- TAOV 可能改写黑板 team/isFriendly → 周期重写（战役已有先例）；生成耗时 ≥250 ms 时可能卡一帧（`CampaignSpawnPace` 预算）。
- 虚空弹与 BOUNDARIES"武器以挂架为准"冲突 → E3 拍板。
- 召唤点区块未加载时无法生成 → E8 备选"从玩家身后 2 km 进场"。

## 8 审查结论（审查者填）
