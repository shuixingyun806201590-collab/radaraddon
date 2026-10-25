# AI-LR1 非战役 AI 恢复 10-18 前的虚空武器；王牌改为仇恨指令（分层升级第 1 层）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（1a、2+3、1b/1c 均已推；运行待验）
- 来源：紧急 bug（用户 10-25："分层升级 不影响之前的ai载具…之前的ai是基本上能用的…别乱猜什么挂架"；基线拍板"10-18 之前（虚空挂架）"；王牌拍板"改成指令短时间让他们有仇恨"）
- 执行：Claude Opus 5.5 / 高（写卡人兼执行）；允许替代：无
- 准入：能推送 GitHub、能用 `git show` 取旧版本原文
- 审查：Claude Fable 5.1 / 最高（审卡+审码）；Codex 复核其物理武器代码不被改动；专责验收：无
- 基线：`feat/arm-seeker@c1bb5e1c` ｜分支名：`feat/arm-seeker` → `integrate-20261014`
- 部署：合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无（分层架构与 TAOV 解析另交 Fable 策划卡）
- 不许碰：实体武器路径（`DsFireGate.tryAirRackExact`、`dumpChaff`/`dumpRackDecoys`、`DsMountedGuns`、`refreshPhysicalStock` 的文本）、ACM 包、战役单位行为、Registry ID / NBT 键 / SavedData、TAOV 自身选敌

## 1 目标与玩家可见结果
- noxes 全系、`/cai spawn` 刷的 AI、玩家装大脑的 AI 船：像 10-18 前一样自己生成导弹（FOX2 6 发，BVR 远 6 + 近 2，其余 15 发）、机头/机尾自动炮（无限）、干扰弹（无发射器时自生成诱饵云）；挂架是装饰，不再因"挂架空"被 RTB 刷掉。
- 战役单位、ACM、联合任务、V2 大脑：仍用实体挂架/弹箱（10-18 后的行为不变）。
- FV-80 与 noxes2 默认互不攻击；`/radar_ai feud …` 后指定时间内互打，到期自动停（步骤 2+3）。

## 2 已证事实
- Codex `ce02f963`（10-18 06:03）删 `DsFireGate` 全部虚拟兜底；`8eb16ce7`（10-18 07:32）把战斗机 launch/弹数/干扰弹、`AiNoseGun`/`AiTailGun`、直升机、导弹船改成只认实体，并每 tick `refreshPhysicalStock` 用挂架扫描覆盖弹数。
- 用户日志：10-25 07:29 noxes 发弹 9 枚；08:35（含我 94de5195 起对共享 AI 的改动）0 枚且几秒后被 RTB 刷新删除 → 步骤 0 先全部撤回。
- `TaovAllyIff.isSameTeamOrAlly` 让同队 AI 互为友军；FV-80 与 noxes 同属海盗队，不加仇恨覆盖不会互打。
- 战役单位从 10-19 起按实体武器建造（`CampaignBodies.member`），武装直升机用户已确认能打。
- 无效试法（10-24/25，已撤回）：池船体跳过、`everArmed`、`AiVirtualAam`、`AiGunStock` 补弹、`stationless` 回退、`DsNoxesSpar` 写死 FV-80 对手、实时标签读取、襟翼剥离。

## 3 设计（定死）
- 步骤 0：共享 AI 文件回到 `68c68391`（10-23），只保留纯日志（`DsRtbWhy`、TAOV 回收日志）与 FV-80 门控（`BvrAirGhost` 按 `AiInfoName` 识别）。删 `AiGunStock`/`AiGunWhy`/`AiVirtualAam`。
- 步骤 1a：`ai/AiWeaponMode.legacyVirtual(level, id)` = 非战役单位。`FighterAirPilot.tick`：raid 与图（graph）路径按它设虚空；`tickJoint`/`tickComposed`/`tickAcm` 前设实体。虚空时用 `8eb16ce7^` 原文：`launchLegacy`（launch 尾段）、`spendRound`、`dumpChaffLegacy`+`spawnFallbackChaff`、图弹数预设、`fireAgm` 的 `roundsLeft--`；`AiNoseGun.spawnAlong`/`AiTailGun.spawnRound` 与旧注册表弹药判断。实体路径文本不动。
- 步骤 1b/1c（待做）：旧 `AiHeliAgm`/`AiHeliGun`、`AiMissileShip.fireOne`/`throwSmoke`、`ce02f963^` 的 `DsFireGate` 兜底（`spawnLittleBomb`、`spawnAgm`、`spawnJdam2`、`dropTorpedo`、`AiMk62Drop`、`spawnArm`）放 `*Legacy` 顶层类，仅 `legacyVirtual` 时作实体失败后的兜底。
- 步骤 2：`ai/AiFeud`（船对→到期 tick）+ `ai/AiFeudCommands`（`/radar_ai feud <A> <B> [秒]`、`feud near <蓝图A> <蓝图B> [半径] [秒]`、`list`、`clear`，权限 2）。接入 `原判断 || AiFeud.active(a,b)`：`DsNoxesSpar.rivals`、`AiMissileTargeting.isLegalBvr/stillLegalBvr`、`DsMountedGuns.fire`/`DsTaovGuns.fire` 同队射线拦截、`AiTailGun` 友军判断、`FighterAirPilot` 来袭过滤。
  - 实施修订（Opus 10-25，未改验收）：同队判断全部经 `TaovAllyIff.isSameTeamOrAlly`，故只在它里面加一行（仇恨对不算友军；自己仍是自己的友军），覆盖选敌、机炮/机尾炮射线、来袭过滤、APS；另加 `DsNoxesSpar.rivals`（目标优先）与 `AiMissileTargeting.isLegalBvr`（跳过 TAOV faction）。逐个闸门改法已试后撤回：桩测试会因新依赖编译失败。
- 步骤 3：`AcePilot` 对手 = 仇恨对方，否则附近玩家；删 `rival()` 自动找 "-2"。
- 明确不做：不改 TAOV 自身选敌；不改协议/存档键；不加新的"猜挂架"逻辑。

## 4 验收（不许删改）
- `tools/ai/test_ai_legacy_restore.py`：旧方法与 `8eb16ce7^` 逐字一致、实体路径文本不变、调用顺序（虚空/实体）正确、战役单位永不虚空；改动旧原文一个字符即失败（交付时演示）。
- `tools/ai/test_campaign_ace.py`：步骤 0 的撤回项不再存在（`everArmed`/`virtualMag`/池守卫/`AiGunStock`/FV-80 写死对手）。
- 回归：`test_campaign_capture`、`test_campaign_threat_hud`、`test_acm_integration`、`test_acm_a1a2`、`test_acm_a3a4`、`test_acm_train`、`test_acm_r2_decoys`、`test_acm_r2_mounted_guns`、`test_acm_r3_joint_tasks`、`test_ds_learning_b2_link` 通过。
- 步骤 2+3：`tools/ai/test_ai_feud.py`：无仇恨时各接入点判断不变；有仇恨时双方可互攻；到期解除。
- 游戏内（Grok 4.6 部署后）：单独 `/cai spawn` noxes2、noxes-FOX2-2 不被刷掉，发导弹、机炮、干扰弹；战役据点照常；`/radar_ai feud near FV-80 noxes2 1500 60` 后 60 秒互打、到期停止。交 `latest.log` + `ace_*.ndjson`。

## 5 自检
- [x] 1a 已推送（提交号见第 6 段）
- [x] 编译：`javac -proc:none -sourcepath src/main/java` 对改动文件只剩缺 MC/Forge 依赖的错误，项目内符号全部解析
- [x] 回归测试在旧代码上失败：改 `launchLegacy` 一个数字 → `test_ai_legacy_restore` FAIL
- [x] 协议 / 存档键 / 注册 ID：未改（旧 NBT 键原样恢复）

## 6 结果
- 1a（Opus 10-25）：编译通过（同上口径）；测试见第 4 段，Linux 下均通过（R2/联合/学习测试用 Linux JDK 垫片跑）；`test_acm_r2_fire_gate`/`shot_receipts`/`taov_guns`、`test_ds_v2_weapon_review`、`test_ds_learning_ghost`/`weapon`、`test_eo_ai_spawn` 在未改的 `c1bb5e1c` 上同样编译失败（桩过期，非本卡引入）。运行待验。

- 2+3（Opus 10-25）：`test_ai_feud` 编译并运行真实 `AiFeud`/`AiFeudPair`（18 条运行断言 + 6 条接线检查）；去掉维度判断的变异 → FAIL。回归同上全部通过，另加 `test_iff_registry`、`test_tactical`、`test_ai_rwr_sense`、`test_campaign_air_defence`。运行待验。

- 1b/1c（Opus 10-25）：`AiHeliAgmLegacy`/`AiHeliGunLegacy`（`8eb16ce7^` 整类原文，只改类名）由 FighterAirPilot 按虚空/实体选；`AiMissileShip.fireOneLegacy`/`throwSmokeLegacy`（原文，仅接每世界记忆与 `hintPos(level,…)`）；`deadlystrike/DsFireGateLegacy`（`ce02f963^` 的 spawnAgm/noseLaunch/spawnLittleBomb/spawnJdam2/spawnArm 与空投鱼雷、MK62 原文），图路径轰炸/攻击在实体挂架失败后才调用；`DsFireGate` 未改。`test_ai_legacy_restore` 37 条通过，改 noseLaunch 一个数 → FAIL。回归同上通过。运行待验。

## 7 风险与未知
- ACM 在 10-18 前机炮也是虚空；本卡按已批方案让 ACM 保持实体（用户未开 `/radar_acm`，默认关）。
- TAOV 自己的选敌是否也按队伍过滤未从源码核实；仇恨期间 FV-80 由 `AcePilot.dogfight` 追击，不依赖 TAOV 选敌。

## 8 审查结论
（Fable 填）
