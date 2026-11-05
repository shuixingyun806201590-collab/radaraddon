# R6 召唤友方 AI 队友机（jh17 等）：盘旋待命、自动打报点附近敌方 AI、呼叫后进场一轮

> 给执行者：第 3 段是设计；第 4 段验收不许删改。动 `ai/tac`（GA owner 文件）前必须先过 R6-0 审卡。E1–E8 未拍板前按"推荐"占位，**不许开工 R6-3（付费/入口）**。

- 状态：草稿（等用户拍板 E1–E8 + GA owner 审卡 R6-0）
- 来源：用户 11-05 追加需求；[PL-014 第 10 段](../plans/PL-014-tactical-radio-reset-20261105.md)
- 执行：RADIO-R1 会话（Claude Opus 5.5 / 高）；审查：GA owner（`ai/tac` 边界）+ 主会话
- 准入：能推 GitHub；实机由 Grok 4.6 / 用户
- 基线：`feat/radio-reset@7ae3ea0e`（RADIO-R1 第 1–5 批之上）｜分支：`feat/radio-r6-wingman`（开工时从当时整合线头切）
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
- [ ] R6-0 审卡结论
- [ ] E1–E8 拍板记录
- [ ] 每批推送提交号

## 6 结果（执行者填）

## 7 风险与未知
- TAOV 可能改写黑板 team/isFriendly → 周期重写（战役已有先例）；生成耗时 ≥250 ms 时可能卡一帧（`CampaignSpawnPace` 预算）。
- 虚空弹与 BOUNDARIES"武器以挂架为准"冲突 → E3 拍板。
- 召唤点区块未加载时无法生成 → E8 备选"从玩家身后 2 km 进场"。

## 8 审查结论（审查者填）
