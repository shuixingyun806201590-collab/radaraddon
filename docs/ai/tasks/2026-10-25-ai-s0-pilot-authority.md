# AI-S0 TAOV 飞机唯一持杆者 + 九项修复（新移动攻击逻辑的底座）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；编译口径同 AI-LR1；运行待验）
- 来源：用户 10-25："直接全部做完 而且为等会儿的崭新的制作并编辑ai移动攻击逻辑做铺垫"（= [报告](../reports/2026-10-25-taov-ai-control.md)第 8 节 #1–#9 全做 + GPT S0）
- 执行：Claude Opus 5.5 / 高（写卡人兼执行）；允许替代：无
- 准入：能读 `research/taov-controlcraft-ai-20261025@36b8bfea` 的反编译源码、能推 GitHub
- 审查：Claude Fable 5.1 / 最高；专责验收：无
- 基线：`feat/arm-seeker@bb6b35b3` ｜分支名：`feat/arm-seeker` → `integrate-20261014`
- 部署：合并整合线后由 Grok 4.6 构建部署（`reobfJar --offline` 含 sealCores）；双端同 jar 全退再进
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（已读不变量与无效试法）
- 不许碰：旧战斗机/超视距脑的转向调用文本（`FighterAirPilot` 6 处、`BvrAirPilot`）、实体武器路径、ACM 包内逻辑、Registry ID / NBT 键 / SavedData、TAOV 自身选敌排序

## 1 目标与玩家可见结果
- 旧 AI（noxes 等）活着时飞法不变；大脑方块被拆/区块卸载时，飞机交还 TAOV 自己飞，不再朝最后方向直飞。
- 船上缺 ai_flight 或反射失败时，TAOV 原 AI 继续飞（以前先被静音成"无人驾驶"）。
- 战役/王牌/轰炸突袭放手后，飞机恢复接管前的理想速度、manual、原 AI 是否在跑，方向对准当前机头；停驾 5 秒自动交还。
- 有直升机在飞时，固定翼的转速包线不再被放开。
- 程序里"每拍俯仰 = 关"不再把 TAOV 俯仰写成 0.05（那会让偏航/横滚上限 ×20/×160）。
- 王牌（FV-80）理想速度 90→72 m/s、偏航=俯仰 14（2.8 rad/s），缠斗时只比对手快 10 m/s；机动出口速度 ≤92 m/s。
- `/radar_ai pilot`：谁在开哪架、接管前状态、最近接管失败原因、TAOV 整步不施力次数、按当前速度的真实转速上限；`/radar_ai pilot log [船号]`。
- `/radar_ai target_players on|off`：非战役 TAOV 空中 AI 打玩家，默认关，重启恢复关。
- DS 编辑器：转向/俯仰节点显示"°/拍"，说明 ÷5 = TAOV rad/s 上限与速度比例。

## 2 已证事实
- 【反编译】`TaovAIBase.shouldAITick` 默认 false，TAOV 刷出 AI 时置 true；旧 `release` 一律置 true。`AIAirBlockEntity.tickFlight` 每个 AI 拍把自己锁存的方向/速度/manual 写进 ai_flight；被静音期间其方向停在接管前。
- 【反编译】`AIFlightBlockEntity` 有 `idealSpeed()`/`speed()`/`isManual()`/`maxPitchOmega()` 等 getter；`setSpeed = min(idealSpeed, s)`。
- 【反编译】`aiAirControlLinear` 在 F/m 或 τ/I > 1000 时 `LOGGER.warn` 且整步不施力；`IPhysObject.getId()` = VS 船号。
- 【我们代码】旧 `tickTakeover` 先 `muteAir` 后写；`release` 不复原；`MixinAIAirHoverYaw` 用全局 `anyLive`；`DsTaovTuneApply` 俯仰 ≤0.01 写 0.05；王牌 18/10 → 偏航上限 7.4 rad/s。
- 【未证】王牌机动出口"失重下坠"的确切原因（日志 1e9–1e10 N 疑为摆位期间位姿跳变造成的 ω 假值）；本卡只加计数与限速，不下定论。

## 3 做法（定死）
1. `compat/taov`：`TaovPilotOwner`（LEGACY 不超时；CAMPAIGN/ACE/BOMBER_RAID/PROGRAM 超时）、`TaovFlightSnapshot`、`TaovPilotLease`、`TaovPilotEvent`、`TaovPilotAuthority`（纯 Java 账本）、`TaovPilotTick`（每秒清超时、每 10 秒清已消失船、停服清空）、`TaovFlightEnvelope`（TAOV 上限公式 + 旋钮映射，唯一来源）。
2. `TaovAirFlightBridge`：带 owner 的 `tickTakeover`/`tickHoverYaw`/`release`；旧签名 = LEGACY / 任何人；先写后静音；首次接管拍快照；交还复原 + 机头方向（ai_flight 与 ai_air 锁存方向）；`flightParams`、`noseWorld` 供规划。
3. 调用点：战役三处 CAMPAIGN、王牌 ACE、轰炸突袭 BOMBER_RAID；`FighterAirPilot` 只加 `taovShipId` 与 `onRemoved` 交还 LEGACY。
4. `HeliAirHover.allowsId` + `MixinAIAirHoverYaw` HEAD 记船号（ThreadLocal，无 lambda）；同 Mixin 在两行 warn 处计数到 `ship/TaovStepWatch`。
5. `MixinTaovAirTargeter` 非战役时问 `ai/AiPlayerTargeting.enabled()`；`ai/AiPilotCommands` 注册 `pilot` 与 `target_players`。
6. `DsTaovTuneApply` 改用 `TaovFlightEnvelope`；`DsGraphNode`/`DsConsoleScreen` 标注单位；`AcePilot` 调参、出口限速、出口 2 秒跳步计数写 AceTrace。

## 4 验收（不许删改）
- `tools/ai/test_taov_pilot_authority.py` 全过：生产 `TaovAirFlightBridge` 在 TAOV 形状桩上验证先写后静音、无 ai_flight 不静音、换手保留快照、非持杆者交还被拒、交还复原（含"原 AI 未跑"）、悬停 manual 复原、超时只对超时类 owner、`TaovFlightEnvelope` 与 Python 模型一致。
- 变异演示：把 `muteAir` 挪回写之前 → 该测试 FAIL。
- 回归：`test_taov_flight_model`、`test_ai_legacy_restore`、`test_ai_feud`、`test_campaign_ace`、`test_campaign_capture`、`test_campaign_threat_hud`、`test_acm_a1a2`、`test_acm_integration`、`test_acm_launch_order` 全过；其余 Windows 桩过期测试与基线同样失败。
- 编译：`javac -sourcepath src/main/java` 对改动文件只剩缺 MC/Forge/TAOV 依赖的错误。
- 运行（Grok）：①noxes 原地开打，`/radar_ai pilot` 显示"旧AI脑"；拆大脑后该船变"无人接管"且 TAOV 继续飞；②`/radar_ai feud near FV-80 noxes2` 后 FV-80 显示"王牌"，仇恨到期 5 秒内"无人接管"、飞机不直飞；③战役直升机在场时 noxes 低速转向与无直升机时一致；④`/radar_ai target_players on` 后非战役 noxes 会打徒步玩家，`off` 后不打；⑤`ace_*.ndjson` 中若出现 "TAOV dropped N physics steps after …" 附上传。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 新测试 15/15，变异演示 FAIL
- [x] 回归同第 4 段
- [ ] 运行验收（Grok）

## 6 结果（执行者填）
- Opus 10-25：按第 3 段实现。编译通过（口径同上）；`test_taov_pilot_authority` 15/15；变异演示 11/15；回归第 4 段全过；`test_ds_learning_ghost` 在基线同样编译失败（桩过期）。运行待验。
- 本机发现：`tools/ai/__pycache__` 留有一次变异演示时的 `WM_KNEE=0.70` 字节码（源码时间戳同秒），清掉后正常；源码与已推结果不受影响。

## 6b 新移动攻击逻辑接入合同（给下一张卡）
- 驾驶只经 `TaovAirFlightBridge.tickTakeover(level, ship, TaovPilotOwner.PROGRAM, dx, dy, dz, 速度 m/s)`，每拍写；结束调 `release(level, ship, PROGRAM)`；停写 5 秒自动交还。返回 false = 没接上（看 `/radar_ai pilot <船>` 的失败原因），不要再静音别的东西。
- 规划机动先读 `flightParams` + `TaovFlightEnvelope.caps(俯仰, 偏航, 横滚, 理想, 前向速度)`；转弯半径 `turnRadius`；`skipsStep(ω, v)` 为真时 TAOV 会整步不施力，不要这样排。
- 单位：速度 m/s、角速度 rad/s、时间秒（不要再用 FighterManeuver 的 ×20/×28 提前量，疑点 a）。
- 旧 AI 用 LEGACY；新逻辑接管旧 AI 的船时会记"换手"，旧脑仍每拍写就会来回换手——新逻辑上线时须让旧脑对该船停写（按名单开，默认关）。
- 攻击侧本卡未动：非战役虚空武器（`AiWeaponMode.legacyVirtual`）、战役实体武器两条路径照旧；下一步 S1 统一武器能力描述与发射回执。

## 7 风险与未知
- 区块卸载时 `setRemoved` 也会交还 LEGACY；重新加载后大脑首拍重新接管（会再拍一次快照，值为交还后的原状态）。
- 超时时船未加载：只注销租约，不复原；重新加载后若 TAOV 把 `shouldAITick` 存了 false，需等持杆者再次接管或 TAOV 自己重刷。
- `TaovPilotOwner.LEGACY` 与 ACE 同时驾驶 `/cai spawn` 的王牌时会互相换手（计数可见），本卡不仲裁先后。

## 8 审查结论
（Fable 填）
