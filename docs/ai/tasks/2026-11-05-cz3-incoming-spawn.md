# CZ-3 控制区来袭提示以真实生成为准（"提示从某方向来，赶过去什么都没有"）

- 状态：待审
- 来源：用户反馈 11-05（父会话转派）
- 执行：Claude Opus 5.5 / 高（本会话，云端）；允许替代：无
- 准入：推送 GitHub；本容器无 Gradle，只能 javac 编译纯类 + 桩台架
- 审查：非本会话的 Claude（Opus 5.5 / Fable 5.1）
- 基线：`integrate-20261014@6bbecd00` ｜ 分支名：`fix/cz3-incoming-spawn`
- 部署：本卡不部署；整合会话合 integrate 后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无据点/来袭相关卡；经验 [战役身份](../../../工作经验/lessons/campaign-identity.md) 不涉及
- 不许碰：Registry ID、NBT/SavedData 键（`CampaignSite`/`CampaignUnit` save/load）、`live_limit`/`fighter_cap`/`bomber_cap`/`OVER_LIMIT` 数值、核弹机支线（NukeMission，自有 HUD）

## 1 目标与玩家可见结果
据点争夺中，聊天/HUD/语音提示的敌机方位必须对应真实存在的载具：派出时只说"正在集结"（无方位）；载具真正生成后，用它的真实位置报方位、距离、ETA；生成不出来的不留假箭头，必要时补"更正"。

## 2 已证事实（基线 6bbecd00，文件:行）
**生成机制**：`CampaignRuntime.newUnit`（`CampaignRuntime.java:260`）只建**虚拟**单位（`representation="VIRTUAL"`）。真实 TAOV 船体由 `CampaignBodies.schedule` 每 tick 挑候选实体化：候选条件 `CampaignBodies.java:270`（玩家在 `materialize`=1800 内、≥ `SPAWN_MIN_AIR`=500、退避到期）；物理预算 `live_limit` 默认 **6**（`CampaignConfig.java:11`），静态壳默认关（`shell`=0，`:54`）；预算满时只有 `mustBeReal`（运输机/编队/核弹机，`CampaignBodies.java:33`）能超额 `OVER_LIMIT`=4（`:295-303`），**栏位机/护航/王牌**只能等（`:311`）；生成失败指数退避到 2 分钟（`:330`）；TAOV 收回船体 `taov_pooled` 退回虚拟（`:98`）。

**各类来袭：播报与生成先后（全部"先播报、后生成"）**

| 来袭 | 派出/播报 | 生成 | 失败/栏位分支 |
|---|---|---|---|
| 运输直升机 | `CampaignFront.java:245-254`：`newUnit` 后立即广播 `bearing(s,at)`（计划入场点，1500 m 随机方位）+ 按直线/速度算的 ETA（`:252-253`） | 之后 `schedule` 实体化；预算满可超额 | 实体化失败退避；`transportTimeout` 12 分钟后换一架（`:212-221`）——期间聊天一直是旧方位 |
| 轰炸机编队 | `:346-351`：3 架虚拟 + 立即广播计划方位 | 同上，编队同 tick 一起刷 | 失败退避；虚拟时在 950 m 环上等（`CampaignRuntime.java:500-505`） |
| 栏位机（战斗机/攻击机/直升机/轰炸机栏位） | `:315-321` 无聊天；但 HUD 快照 `inbound` 收录**所有存活单位含虚拟**（`CampaignSiegeView.java:41-54`），客户端立即画箭头（`CampaignFrontHud.java:92-110`）并按新 id 播"派遣空中单位"语音（`:122-131`） | 预算满时**无法超额**，一直虚拟 | 虚拟机在离玩家 1260 m（`standoff`=0.7×materialize，`CampaignRuntime.java:347,490-493`）的入场轴上盘旋——玩家朝箭头飞，它跟着玩家后退保持 1260 m，永远"赶不到"；它离据点 ≤ `ARRIVE`=1500 即算"到达"（`CampaignFront.java:263`），再 3 分钟无目标才返航（`:265`），期间**占着栏位**，下一架再虚拟，循环 |
| 王牌 | `CampaignAce.java:36-38` 立即广播 `bearing(s,u.pos)`（计划点） | 同栏位机，不能超额 | 同上 |
| 护航（末波 FOX3×2） | `:251` 无聊天，HUD 同栏位机 | 同上 | 同上 |
| 支线 MLRS / 轰炸战区 | `:381-388` 报 `sidePos` 方位 | 地面固定点（CampaignBases 按区块加载布置），位置即真实 | 非来袭，不改 |
| 核弹机 | 只写日志（`:483`），HUD 走自有 `nk` 行 | NukeMission 有虚拟抛投设计 | 不改 |

**结论**
- 已证实：原因 3（先播报、后生成，用计划入场点）对运输机/编队/王牌全部成立；HUD 箭头与语音对所有类型都跟虚拟单位走。
- 已证实：原因 2（栏位）——据点栏位只按"据点名额"派机（不占 fighter_cap/bomber_cap，`capExempt`），但实体化受全局 `live_limit`=6 约束，栏位机/护航/王牌不享有超额；一波（运输机 1 + 编队 3 + 空中栏位 2 + 轰炸栏位 1–2 + 王牌/护航）轻易超过 6，于是"栏位显示在飞、箭头在指、实际没有"。虚拟机在 1260 m 环上被计为"到达"，占栏位约 3 分钟。
- 已证实（机制层面）：原因 1——生成失败（`spawn_volume_not_clear`/`spawn_rejected`/`spawn_chunk_not_ready`）与 TAOV 收回（`taov_pooled`）都会让单位停在虚拟层，原代码不换入场点、不撤提示。
- 推测（无服务器日志，未量化）：实机里三者的占比；预算满（原因 2）应是主因，因为默认 live_limit=6 且节点增援机也占预算。

## 3 设计（已实现）
- 新顶层纯类 `campaign/HeraldRules`（无 Minecraft 类型）：`step(siteWave,alive,leaving,live,settling,announced,stuck,spawnFailed,rerolls,mayAbandon)` → WAIT/ANNOUNCE/REROLL/GIVE_UP/DROP。`stuck` 只在玩家处于其生成范围内且仍非实体时累计。生成失败过的每 30 s 换一次入场方位（最多 2 次；编队不逐架换，以免拆散，卡住的成员直接放弃）；未播报卡 90 s 放弃；播报后退回虚拟卡 60 s 放弃；运输机不由这里放弃（原 `transportTimeout` 换机并有自己的聊天）。
- 新顶层类 `campaign/CampaignHerald`（+ 数据类 `HeraldEntry`，瞬态不存档）：
  - `expect(...)`：派出处调用。运输机/编队（每组一次）/王牌发"正在集结……出现后报告方位"（无方位）；栏位机、护航不发聊天。
  - `tick(...)`：`CampaignFront.tick` 每秒调用。单位 `live()` 后用真实位置报方位/距离/ETA（编队报真实在空架数）；放弃时 `CampaignFront.vanish`，栏位机移出栏位并 30 s 后可重派（不是整段冷却）；王牌、从未出现的编队补"更正"一句。重启后自动"安静收养"正在进行的波次单位。
  - 诊断日志 `CZ-3 herald site #N wave W <类> unit <编号> (<机种> <表示>): staged|announced|rerolled|abandoned|dropped - <细节>`，细节含生成用时、`u.diagnostic`、生成闸门 `spawnWhy`、失败次数；不含玩家名。
- `CampaignFront`：运输机、编队去掉派出时的方位广播，改 `CampaignHerald.expect`；栏位机/末波护航登记；`clearTransient` 清 herald。
- `CampaignAce.site`：去掉方位广播，改 `expect`。
- `CampaignSiegeView`：`inbound` 只收 `u.live()` 的单位（HUD 箭头、来袭语音都只跟真实船体）。字段不增不改，**不升通道版本**（旧客户端/新服务端只是少几行，语义兼容）。
- 客户端 `CampaignFrontHud.incoming`：某类组从快照消失时调 `ContestHud.incomingGone(kind)` 立即撤箭头（原来最多再挂 6 s）。
- `CampaignBodies.schedule` 栏位适配：预算满且等待者是据点单位（栏位机/护航/王牌）时，除原来"离玩家 >1800 的安静单位"外，还可让位一个**非据点、非舰船、未投入战斗（巡逻/返航）、离玩家 >500** 的安静实体飞机。未改任何上限数值。
- 明确不做：不放大 live_limit/OVER_LIMIT；不改核弹机支线；不改 MLRS/战区支线（固定地面点）；不改存档/协议/注册。

## 4 验收（不许删改）
- 运输机派出 → 聊天只有"集结"、无方位 → `test_cz3_incoming_herald` "transport: the dispatch line is staged, no bearing"
- 运输机虚拟排队 20 s → 不报方位 → "still virtual … no bearing"
- 运输机实体化在东侧（计划北侧）→ 报"东方向"、不报"北" → "announced from the real hull (east)"；播报时刻不早于生成 → "announcement never before the spawn"
- 栏位机因 `实体上限 6/6` 卡 90 s → 无任何聊天、单位撤回、栏位释放、30 s 后可重派，日志含闸门原因 → "slot: …"/"diagnostic log: abandoned with the spawn gate"
- 无玩家在生成范围 → 不累计、不放弃 → "no player in spawn range"
- 王牌生成连续失败 → 换 2 次入场方位后放弃并"更正" → "ace: …"
- 编队 → 集结一次、首架实体化报一次（真实架数）；从未出现 → 一句更正 → "formation: …"
- 已播报后被 TAOV 收回且不回来 → 放弃、撤栏位 → "pooled after spawn"
- HUD inbound 只含实体；客户端组消失即撤箭头 → 契约检查
- 变异体 11/11 被捕获；旧代码（6bbecd00）上契约 10/13 失败
- 游戏内检查项（整合卡清单）：见第 6 段"游戏内验收"

## 5 自检
- [x] 已推送：见第 6 段
- [ ] 编译通过：**待验**（容器无 Gradle；改动文件已过 javac 语法解析，Herald/Rules/Entry 对桩编译通过）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败（第 4 段）
- [x] 无吞异常；新增静态状态 `CampaignHerald.clear()` 随 `CampaignFront.clearTransient`（世界卸载）清理
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 无相关技术卡不变量

## 6 结果
- 编译：**待验**（无 Gradle）。改动的 9 个 Java 文件过 javac 语法解析；`CampaignHerald`/`HeraldRules`/`HeraldEntry` 对桩（签名经契约检查与真实源码一致）编译并运行通过。
- 新测试 `tools/ai/test_cz3_incoming_herald.py`：29 个场景 + 13 项契约全过；变异体 11/11 捕获；旧代码 6bbecd00 上契约 10/13 失败（新类缺失，行为部分无法编译）。
- 回归（基线 6bbecd00 → 本分支，16 个）：contest_hud 53、campaign_capture 113、campaign_ace 42、ground_tac 856 门、contest_mlrs 40、contest_strike 21、campaign_arrival 17、nuke_mission 81、contest_front 17、ground_campaign 126 门、kill_hud 73 —— 前后均全过。
  基线就失败、本分支不变（非本卡）：campaign_fighter_press（"只改两文件"的范围检查）、campaign_shell（shell 开关）、campaign_pool_guard（TAOV discard 内结算）、campaign_threat_hud（发射架朝向）、taov_campaign_separation（touch 票）。
- `workspace.py check` PASS（交接文件已 6117/6144，未加行，避免超预算；本卡作为记录）。
- 运行待验（游戏内验收）：
  1. 开据点（或快速测试据点），守在节点：聊天先出"敌方运输直升机正在向据点 #N 集结……出现后报告方位"，**无方位**。
  2. 之后出现"敌方运输直升机出现在据点 #N X方向 Y km，约 T 后抵达"；按该方向飞去，应能看见 ch53。
  3. 第 2 波起编队、末波王牌同理；HUD 来袭箭头/"派遣空中单位"语音只在船体真实出现后出现。
  4. `/campaign config live_limit 2`（或制造满预算）后观察：栏位面板可能短暂显示在飞，但无箭头、无聊天；约 90 s 后服务器日志出现 `CZ-3 herald ... slot ... abandoned - never became real; ... spawn gate 实体上限 ...`，30 s 后该机种重派。
  5. 服务器日志搜 `CZ-3 herald`：每条 announced 带 "real after N s"。

## 7 风险与未知
- 放弃栏位机后 30 s 重派：若预算长期被节点增援实体占满，会每 ~2 分钟产生一个"排队→放弃"循环（不发聊天，只写日志）。日志可据此判断是否需要调整 live_limit（服主配置），不在本卡改。
- 让位逻辑会把附近**巡逻/返航**的非据点实体退回虚拟，玩家可能看到远处一架返航机消失（>500 m）。
- 编队成员若部分长期虚拟，单独放弃该成员（编队少一架），比"看不见的僚机照样投弹"好。
- 重启后收养的单位不再发聊天（只有 HUD）。

## 8 审查结论
（审查者填）
