# TK-006 TAOV AI 与飞控：谁造 AI、谁握杆、哪些是猜的

- 状态：未解决（知识卡；TAOV 内部待反编译核实）｜首次：2026-10-25｜最近复发：2026-10-25｜耗时：约 3 轮（10-24/25 noxes、FV-80 王牌）
- 关键词：TAOV AI、ai_air、ai_flight、ai_manager、AIPool、池船体、AI_INFO、AIBlockNetwork、蓝图名、tickTakeover、overrideTargetDirection、setMaxYawOmega、wm()、AIAirForceInducer、ControlCraft、控制学、抽搐、撞地、同队不打、虚空挂架、RTB 刷掉
- 牵涉模块：`compat/taov`、`mixin/taov`、`ai/FighterAirPilot`、`ai/acm`、`campaign/AcePilot`、`campaign/CampaignBodies`
- 相关任务卡 / 经验：[AI-LR1](../../docs/ai/tasks/2026-10-25-ai-legacy-restore.md)、[王牌卡](../../docs/ai/tasks/2026-10-25-campaign-ace.md)、[PL-006](../../docs/ai/plans/PL-006-ai-layered-upgrade-20261025.md)；全文解析：[报告](../../docs/ai/reports/2026-10-25-taov-ai-control.md)

## 症状
- 10-24/25：noxes 在控制区外刷出后抽搐、几秒被删；不开机炮/不发弹；FV-80 开局撞地、对 noxes2 无攻击性；池船复用 id 后蓝图身份错。

## 根因（已证部分）
- 10-18 Codex `8eb16ce7`/`ce02f963` 把非战役 AI 改为只认实体挂架；noxes 的挂架是装饰 → 无弹 → RTB 删除。已按用户基线恢复虚空武器（AI-LR1）。
- TAOV 把每艘 AI 船做成 `AIBlockNetwork` + 黑板，身份在 `AI_INFO`（team/allies/hired/isFriendly/name），船体在 `AIPool` 按 ship id 复用；按 id 持久的名字会过期（`ai/AiInfoName.java`）。
- 同队 AI 互为友军（`compat/taov/TaovAllyIff.java` `isSameTeamOrAlly`）；FV-80 与 noxes 同属海盗。
- 飞控在 VS 物理线程 `AIAirForceInducer.aiAirControlLinear`（`mixin/taov/MixinAIAirHoverYaw.java`），是力/力矩闭环；`wm()` 按前向速度给角速度上限（零速偏航上限 0）。
- 我们接管 = mute ai_air（`setShouldAITick(false)`）+ 每拍写 ai_flight `overrideTargetDirection`/速度（`compat/taov/TaovAirFlightBridge.java`）；`release` 不清 override、不改 manual。
- 单位：TAOV 速度格/秒（=m/s）；ACM 契约格/拍，`tickAcm` 处 ×20；omega 真实单位未知，"CFG÷5" 只是约定比例。
- "控制学"在本项目也指 ControlCraft 模组（`com.verr1.controlcraft`，TAOV 同作者的底座，build.gradle 注释）。

## 不变量（以后改代码不能破坏）
- 识别某艘 TAOV 船"现在是什么蓝图"只读实时 `AI_INFO`（`AiInfoName.of`），不读按 id 存的名字。
- 非战役 AI 的武器走 `AiWeaponMode.legacyVirtual`：虚空（自记弹数、自生成）；战役/联合/V2/ACM 走实体；两条路径的方法文本互不改写（`test_ai_legacy_restore`）。
- 让两艘同队 AI 互打只经 `AiFeud`（`TaovAllyIff` 一处 + `DsNoxesSpar.rivals` + `isLegalBvr`），不写死蓝图名对手。
- 不改 TAOV 自身选敌（`nativeTargets`/targeter 内部），除非反编译证实其行为。
- 新飞行层不改旧 `FighterManeuver`/旧图路径的默认行为；新行为默认关、按名单开。

## 无效试法
- 池船体跳过 FighterAirPilot、`everArmed`、`AiVirtualAam`、`AiGunStock` 补弹、`stationless` 回退、RTB 拒绝池船体 → noxes 0 发且仍被删（08:35 日志），已撤回。
- `DsNoxesSpar` 写死 FV-80 对手 + 实时标签读取 → 改了共享判断，影响全体 noxes，已撤回。
- 逐个闸门加仇恨判断 → 桩测试因新依赖编译失败；改为 `TaovAllyIff` 单点。

## 待验证的疑点（只登记，未改）
- `FighterManeuver` LEAD/LAG 把 m/s 速度 ×20/×28，疑似单位错位（=提前 20 s/滞后 28 s）。
- `HeliAirHover.anyLive` 全局：任一 AI 直升机活着，所有固定翼低速偏航上限放开；按船的 `allows()` 未用。
- 非战役时 `MixinTaovAirTargeter` 让 `getTargetablePlayers` 返回空表，与"TAOV 原生 AI 会打玩家"冲突。
- `PhysShipWrapper` Mixin 把超 mass×5000 的力清零；若 TAOV 飞控经此施力，可能"满推→清零"跳变（抽搐）。
- 新建 `CFG_PITCH_RATE` 节点默认 0 → 俯仰 omega 0.05，几乎拉不起来。
- 反编译清单见[报告](../../docs/ai/reports/2026-10-25-taov-ai-control.md)第 4 节（`AIAirForceInducer`、`AIFlightBlockEntity` 优先，对运行用 0.7.21 jar）。

## 回归保护
- `tools/ai/test_ai_legacy_restore.py`、`tools/ai/test_ai_feud.py`、`tools/ai/test_campaign_ace.py`。

## 复发记录
- 2026-10-25｜noxes 不发弹被删、FV-80 不打 noxes2｜AI-LR1。
