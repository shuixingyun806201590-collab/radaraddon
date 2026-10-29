# BAL1 玩家导弹打战役 AI 飞机：命中率适度提高（PvE 手感）

- 状态：待审（基准/替身通过；编译待验；运行待验）
- 来源：玩家反馈 10-29“自己发射的导弹打战役 AI 敌机命中率偏低，打起来不爽”，要求适度提高、保留博弈、只动“玩家弹 → 战役 AI 飞机”
- 执行：Claude Opus 5.5（本会话）；审查：另一会话（不是本会话）
- 准入：能推 GitHub；本容器**没有** Gradle/Forge 依赖，`compileJava`/`reobfJar` 跑不了
- 基线：`origin/integrate-20261014@7867bcf0` ｜ 分支：`fix/bal1-player-missile-feel`
- 部署：本卡不部署、不构建发布 jar
- 相关技术卡：已查，无直接命中（TK-006 讲 TAOV 飞控，不涉及弹药/诱饵）；相关经验：[MF-1](../../../工作经验/lessons/ai-missile-fuze-hull.md)、[IR-1](../../../工作经验/lessons/ir-aam-weak.md)、[穿船](../../../工作经验/lessons/hull-contact-fuze.md)、[气动](../../../工作经验/lessons/missile-aero-energy.md)
- 文件范围（owner 本卡）：新 `campaign/PlayerAirFeel` `campaign/CampaignAirFuze` `campaign/PlayerAirFuze` `guidance/ir/IrFlareDiscount`；改 `campaign/CampaignCombat`（玩家弹分支）、`campaign/CampaignRuntime`（一行）、`campaign/CampaignConfig`（新增 pm_* 键）、`guidance/aam/AamSeekerLogic`（箔条骰一处）、`MissileGuidanceSystem`（锚点近炸后一处）、`guidance/ir/IrSeekerFlight`（一行）、`guidance/ir/IrSceneScan`（一行）、`guidance/ir/IrHeatSource`（新字段，不存档）
- 不许碰：AI 打玩家的弹（MF-1/IR-1 规则）、PvP、对地/对舰、Registry ID、既有 NBT/SavedData 键语义、网络包

## 1 目标与玩家可见结果
玩家打战役 AI 战斗机/轰炸机/直升机：AI 撒诱饵时仍有约一半能躲掉，但不再“诱饵一出必丢”；擦着机身过去的弹会近炸。AI 打玩家、玩家互打、打地面/舰船手感不变。

## 2 已证事实（基线行号）
- 战役飞机离玩家 `materialize`=1800 格内实体化为 VS 船（`CampaignConfig.java:10`，`CampaignBodies` 实体化），由 TacPilot/AcePilot 飞；1800 外是虚拟单位，玩家弹被 `CampaignCombat.adopt` 接管成逻辑弹（红外弹除外，走 `IrSeekerFlight` 的 CAMPAIGN 热源）。
- 虚拟单位近炸：`CampaignCombat.java:147,150` 半径 `max(3, dy×0.55)`=3 格量到**机体中心**（战斗机盒 12×4×15，`CampaignKind.java:4`），相对运动用玩家情报速度。
- TacPilot：TTI<4 s 每 1 s 撒 4 枚 `TYPE_BOTH`（`TacPlanner.java:39`，`TacWeapons.java:106`）；`BOTH` 同时算箔条和热焰（`CountermeasureCloud.java:46`）。
- 雷达弹箔条：`AamSeekerLogic.java:206-211` 每次评估（每 tick）掷一次 `level.random`，4 枚约 38%/tick，贴视线 ≥55%。
- 红外：热焰峰值 2.5 JET（`IrSignature.java:11`）×(1−ccm 0.35)（`IrSeekerLogic.java:31`，`IrSeekerSpec.java:17`）压过 1 JET 的飞机。
- 玩家雷达弹打 VS 船：`MissileGuidanceSystem.java:1285` 只量到发射时选定那一格锚点 5 格内。
- `CampaignUnit.lastThreat` 只由 `CampaignCombat`（玩家弹分支）写，规避只作用于虚拟单位。

## 3 设计
- `PlayerAirFeel`（纯逻辑）：pm_* 参数、`applies(玩家弹, 目标种类)`、诱饵确定性抽签。`PlayerAirFuze`（世界侧）：`playerRound`（非 `ai_controlled`、非 `CampaignSource`、有玩家主人）、`liveAircraft`（实体化战役飞机、不含舰艇）。
- 判定类：①虚拟单位近炸 → `CampaignAirFuze.bodyPass` 扫掠整个 tick 的相对线段（目标真实速度），量到与接触同一机体盒，第一次进入半径处起爆；②实体战役机 → 锚点近炸之后补 `PlayerAirFuze.hullPass`（船坐标系扫掠，离船心最近处 ±2 格用 `ShipHullRange` 量真实船体）。
- 平衡类：③箔条 → 玩家弹打实体战役机时每枚诱饵只掷一次（弹/诱饵 UUID 哈希），概率 ×pm_chaff；其他弹仍 `level.random` 每 tick 掷（随机序列不变）。④热焰 → 战役机放的热焰在玩家红外导引头视在热 ×pm_flare（`IrHeatSource.launchShip`）。⑤虚拟单位诱饵骗走概率 pm_decoy、规避加速度 pm_evade（默认=旧值）。
- 存档/网络：只在 `CampaignConfig` 加 pm_* 键（缺键取默认，旧 jar 读新档忽略），不改既有键、不改包、不升协议。

## 4 验收（不许删改）
- 基准：`python tools/ai/test_bal1_player_missile.py --table` 退出码 0（51 项）；`--old` 在基线上失败；`--mutate all` 7 个变异全杀。
- 回归：`test_ai_missile_fuze`、`test_ir_aam_hit`、`test_hull_contact_fuze`、`test_campaign_*`、`test_acm_a1a2`、`test_ir_seeker_r2/reset` 等与基线一致。
- 游戏内（双端同 jar，开战役）：
  1. `/campaign config` 能看到 pm_feel=1、pm_chaff=0.25、pm_flare=0.3、pm_fuze=5、pm_decoy=1、pm_evade=1。
  2. 800–1400 格对 TacPilot 战斗机打 10 发中距雷达弹：命中约 3–6 发（旧几乎 0），诱饵仍能骗走一部分。
  3. 500–800 格尾追/侧向打 10 发红外弹：命中约 4–6 发（旧约 2）。
  4. 擦过机翼 2–4 格的雷达弹在机体旁起爆、掉耐久（日志 `aam_hull_proximity`）。
  5. `/campaign config pm_feel 0` 后回到旧手感；再 `pm_feel 1` 恢复。
  6. 反例：AI 打玩家载具、两名玩家互打、玩家打战役舰艇/地面单位，手感与旧 jar 一致。

## 5 自检
- [x] 已推送：`fix/bal1-player-missile-feel@abc46f3e`（本行所在文档提交在其后）
- [ ] 编译通过：本容器无 Gradle 依赖，**未编译**；接 MC 的签名逐一对过源码；纯逻辑类随基准用 javac 编过
- [x] 相关测试全跑：见第 6 段
- [x] 回归测试在旧代码上失败：`--old` PASS 1 FAIL 21
- [x] 无吞异常；新增无静态可变状态
- [x] 协议/注册 ID/既有存档键：未改；`CampaignConfig` 新增 6 个 pm_* 键
- [x] 冲突：`git merge-tree` 对 `origin/integrate-20261014` 无冲突

## 6 结果
### 基准方法
`tools/ai/bal1/Bal1Bench.java`：真实 `FlightKernelWork`（世界预设速度 2.5/加速 2）、`IrSeekerLogic/IrSignature/IrSeekerSpec`、`StackedSeduceChance` 和 BAL1 新类；Forge 粘合部分是标注 REPLICA 的复刻（`CampaignCombat.step` 玩家弹、`CampaignRuntime.move` 规避、TacPilot 置尾+撒诱饵、诱饵物理、`AamSeekerLogic` 箔条骰、锚点近炸、体素战斗机）。情形：虚拟单位 迎头/侧向/尾追 × 800/1600/3000 × 不规避/规避/规避+诱饵 × skill 0.5/0.8；实体机 红外 500/800、雷达 800/1400 × 三向 × 有/无诱饵；几何 4000 次随机掠过。每格 24 发。

### 未命中原因分布（旧）
| 情形 | 命中 | 未命中原因 |
|---|---|---|
| 虚拟单位·雷达/接管弹 | 98% | 近炸漏判 1.5%、诱饵 0.3%；规避/能量 0 |
| 虚拟单位·红外 | 100% | — |
| 实体机·红外·TacPilot 热焰 | 19% | 诱饵 81% |
| 实体机·雷达·TacPilot 箔条+置尾 | 0% | 诱饵 100%（每 tick 重掷） |
| 实体机·无诱饵（红外/雷达） | 100% | 置尾本身躲不掉 |
| 雷达弹 5 格内擦过机体（几何） | 55% 起爆 | 锚点只有一格 |
“锁定提前丢失”：雷达情报按 1 Hz 刷新建模，未出现；红外丢跟踪 0。

### 前后对比（默认配置）
| 情形 | 旧 | 新 |
|---|---|---|
| 实体机·红外·有热焰 | 19% | 51% |
| 实体机·雷达·有箔条 | 0% | 42% |
| 实体机·无诱饵 | 100% | 100% |
| 虚拟单位·雷达（全部 / 规避+诱饵） | 98% / 96% | 100% / 99% |
| 虚拟单位·红外 | 100% | 100% |
| 擦过 5 格内起爆 / 远处误爆 | 55% / 0% | 80% / 0% |
| 范围对照：AI 弹、PvP、打舰艇 | = 旧 | = 旧（逐项相等） |

### 可回调配置（`/campaign config <键> <值>`，存档内）
| 键 | 默认 | 旧值 | 含义 |
|---|---|---|---|
| pm_feel | 1 | 0 | 0=全部回旧行为 |
| pm_chaff | 0.25 | 1（且每 tick 重掷） | 战役机箔条骗走玩家雷达弹的概率倍率，每枚只掷一次 |
| pm_flare | 0.3 | 1 | 战役机热焰对玩家红外弹的视在热倍率 |
| pm_fuze | 5 | 中心 3 格 | 近炸半径（量到机体/真实船体） |
| pm_decoy | 1 | 1 | 虚拟单位诱饵骗走概率（只留可调） |
| pm_evade | 1 | 1 | 虚拟单位规避加速度倍率（只留可调） |

### 做了 / 撤回 / 待验
- 撤回：红外弹打虚拟单位的扫掠/MEMORY 近炸——基准里旧“掠过”规则已 100%，无数据支撑。
- 测试：`test_bal1_player_missile` 51/51；`--old` FAIL 21；变异 7/7 被杀。回归 42 个相关测试（引用了被改类的全部 test_*.py + 诱饵/调速相关）：35 个过；`test_far_lock_fixes`、`test_fleet_catalog/guidance/stages`、`test_munition_final_runtime`、`test_missile_tuning`、`test_acm_r2_decoys` 在基线 worktree 上同样失败（FAIL 行逐行一致），非本卡引入；`test_campaign_shell` 一度因契约字面量失败，已改回原表达式后通过（旧断言未放宽）。
- 编译通过：**否（未能编译）**；替身通过：是；运行：待验。需要 `compileJava`/`reobfJar --offline` 的会话构建，双端同换 jar。

## 7 风险与未知
- 箔条骰改成“每枚一次”只对玩家弹打战役机；如果审查认为每 tick 重掷对所有弹都是 bug，应另开卡，不在本卡扩大范围。
- `ChaffDipole.contest` 取无回波圈（=1，AI 最有利）；有回波圈时箔条更弱，实测命中可能高于基准。
- 实体机模型是 TacPilot 规则的复刻，AcePilot 的翻滚热焰（FLARE 类型、不算箔条）没单独建模。
- `IrHeatSource.launchShip` 依赖 `DecoySim.launchShip`；别的 mod 放的诱饵为 0，不打折。

## 8 审查结论
（审查者填）
