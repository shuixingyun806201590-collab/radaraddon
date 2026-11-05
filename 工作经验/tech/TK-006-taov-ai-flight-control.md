# TK-006 TAOV AI 与飞控：谁造 AI、谁握杆、哪些是猜的

- 状态：已核实（TAOV 0.7.21 + ControlCraft 2.25.6 反编译 + 轨迹回放）；S0 修复已推、运行待验｜首次：2026-10-25｜最近复发：2026-10-25｜耗时：约 4 轮（10-24/25 noxes、FV-80 王牌、反编译解析）
- 关键词：TAOV AI、ai_air、ai_flight、ai_manager、AIPool、池船体、AI_INFO、AIBlockNetwork、蓝图名、tickTakeover、overrideTargetDirection、setMaxYawOmega、wm()、AIAirForceInducer、ControlCraft、控制学、抽搐、撞地、同队不打、虚空挂架、RTB 刷掉
- 牵涉模块：`compat/taov`、`mixin/taov`、`ai/FighterAirPilot`、`ai/acm`、`campaign/AcePilot`、`campaign/CampaignBodies`
- 相关任务卡 / 经验：[AI-LR1](../../docs/ai/tasks/2026-10-25-ai-legacy-restore.md)、[王牌卡](../../docs/ai/tasks/2026-10-25-campaign-ace.md)、[PL-006](../../docs/ai/plans/PL-006-ai-layered-upgrade-20261025.md)；全文解析：[报告](../../docs/ai/reports/2026-10-25-taov-ai-control.md)

## 症状
- 10-24/25：noxes 在控制区外刷出后抽搐、几秒被删；不开机炮/不发弹；FV-80 开局撞地、对 noxes2 无攻击性；池船复用 id 后蓝图身份错。

## 根因（已证部分）
- 10-18 Codex `8eb16ce7`/`ce02f963` 把非战役 AI 改为只认实体挂架；noxes 的挂架是装饰 → 无弹 → RTB 删除。已按用户基线恢复虚空武器（AI-LR1）。
- TAOV 把每艘 AI 船做成 `AIBlockNetwork` + 黑板，身份在 `AI_INFO`（team/allies/hired/isFriendly/name），船体在 `AIPool` 按 ship id 复用；按 id 持久的名字会过期（`ai/AiInfoName.java`）。
- 同队 AI 互为友军（`compat/taov/TaovAllyIff.java` `isSameTeamOrAlly`）；FV-80 与 noxes 同属海盗。
- 飞控在 VS 物理线程 `AIAirForceInducer.aiAirControlLinear`（60 Hz；我们的 `mixin/taov/MixinAIAirHoverYaw.java` 替换其中 `wm`），是力/力矩闭环；`wm()` 按前向速度给角速度上限（零速时全部为 0）。
- 我们接管 = mute ai_air（`setShouldAITick(false)`）+ 每拍写 ai_flight `overrideTargetDirection`/速度（`compat/taov/TaovAirFlightBridge.java`）；`release` 不清 override、不改 manual。
- 单位：TAOV 速度格/秒（=m/s）；ACM 契约格/拍，`tickAcm` 处 ×20；omega 为 rad/s（反编译证实），"CFG÷5" 只是约定比例。
- "控制学"在本项目也指 ControlCraft 模组（`com.verr1.controlcraft`，TAOV 同作者的底座，build.gradle 注释）。

## 不变量（以后改代码不能破坏）
- 识别某艘 TAOV 船"现在是什么蓝图"只读实时 `AI_INFO`（`AiInfoName.of`），不读按 id 存的名字。
- 非战役 AI 的武器走 `AiWeaponMode.legacyVirtual`：虚空（自记弹数、自生成）；战役/联合/V2/ACM 走实体；两条路径的方法文本互不改写（`test_ai_legacy_restore`）。**唯一例外（用户 11-05 拍板 A，AIR-1）**：`launchLegacy` 尾部接受 GPT AI FOX2 简化的两处改动（红外弹添加前 `AiIrGuidance.arm` + 发射号；红外弹不走雷达学习轨迹分支），其余字节仍钉 `8eb16ce7^`；再改要再拍板。
- 让两艘同队 AI 互打只经 `AiFeud`（`TaovAllyIff` 一处 + `DsNoxesSpar.rivals` + `isLegalBvr`），不写死蓝图名对手。
- 不改 TAOV 自身选敌（`nativeTargets`/targeter 内部）；反编译已在 research 分支，改前先读对应分析篇。
- 新飞行层不改旧 `FighterManeuver`/旧图路径的默认行为；新行为默认关、按名单开。
- 不驾驶 TAOV 池里的船；近距间隔按机身间隙算。
- 驾驶 TAOV 飞机只经 `TaovAirFlightBridge` 带 owner 的接口（新逻辑 = `TaovPilotOwner.PROGRAM`）；不在别处调 `setShouldAITick`；交还不得覆盖后来的持杆者。
- TAOV 转速上限只按 `TaovFlightEnvelope` 算（与 `tools/ai/taov_flight_model.py` 同式，测试对拍）。

## 无效试法
- 池船体跳过 FighterAirPilot、`everArmed`、`AiVirtualAam`、`AiGunStock` 补弹、`stationless` 回退、RTB 拒绝池船体 → noxes 0 发且仍被删（08:35 日志），已撤回。
- `DsNoxesSpar` 写死 FV-80 对手 + 实时标签读取 → 改了共享判断，影响全体 noxes，已撤回。
- 逐个闸门加仇恨判断 → 桩测试因新依赖编译失败；改为 `TaovAllyIff` 单点。

## 10-25 第二轮核实（详见[报告](../../docs/ai/reports/2026-10-25-taov-ai-control.md)第 6–9 节）
- 依据：TAOV 0.7.21 与 ControlCraft 2.25.6（运行版）完整反编译在 `research/taov-controlcraft-ai-20261025@36b8bfea`（GPT/Codex，用户要求存档，不并入其他分支）。
- 控制学：所有推力经 `PhysShipWrapper` → 全部受我们削峰（>质量×5000 m/s² 清零）；控制器 60 Hz；控制上下文停刷约 5 s 失效；空间锚是四元数姿态 PD；舵面升力 ∝ sin2α·v²。
- TAOV 飞控律（`AIAirForceInducer.aiAirControlLinear` + `AirController`）：机体系视线 P 控（偏航 3、俯仰 8、横滚在回平/激进间按 视线角/angleTolerance 插值）；角速度上限 `wm = hypot(俯仰,偏航)·min(1,(v/0.75理想)²)`，偏航/横滚上限再 ×偏航/俯仰、×twist/俯仰；推力 `clamp(速度差,±maxΔv)·m·gainVel`；抗重力 `m·lerp(|v/理想|,2,10)`；力矩 `(ω目标−ω)·30·I`；>1000 m/s² 或 rad/s² 整步不施力。施力走 TAOV 自己的 `PhysShipExtension`，**不经** `PhysShipWrapper`。方向写入后一直保持（无超时）。
- 蓝图参数：noxes/il-28/FV-80 同一套，理想 48 m/s、omega 1.0/1.0（实际上限 √2≈1.41 rad/s）、maxΔv 1.4、gainVel 15。
- 离线模型 `tools/ai/taov_flight_model.py` 逐式移植；07:49 轨迹 2.5 s 后回放误差 速度 <2.5 m/s、爬升率 <5 m/s、俯仰 <6°；3D 机动台的 noxes2 由同一套方程驾驶（JS/Python 对拍 <1e-6）。
- 六疑点终版：a、b、c、f 证实；d 对 TAOV 否定、对 CC 舵面成立；e 更正（见下）；另证实 `tickTakeover` 先静音后写飞控（写失败 = 无人驾驶）。
- 新增不变量：omega 写入值按 rad/s 理解（÷5 只是旧约定比例），实际上限还要乘 wm 比例；俯仰 omega 不可写成近 0 值（会让偏航/横滚上限 ÷它暴涨）；削峰 Mixin 只管控制学，管不到 TAOV 飞控。

## 已纠正的旧结论（不要再引用）
- "起步加速度 ≈28 = 1.4×20"：巧合。真实为 1.4×gainVel(15)=21 m/s² 加俯冲重力分量；前 2 s 仍多约 12 m/s² 未解释（嫌疑 FV-80 喷口电路/舵面，需 noxes2 轨迹区分）。
- "俯仰 omega 0.05 → 拉不起来"：错。俯仰上限仍 ≈ 偏航值，偏航上限 ×20、横滚 ×160。
- "削峰 → 满推→清零跳变（抽搐）"：对 TAOV 飞控不成立；日志 excessive force 是 TAOV 自己整步跳过。
- "omega 1.0 = 上限 1.0 rad/s"：上限是 hypot(俯仰,偏航)=√2。

## 10-25 S0 已实施（[AI-S0](../../docs/ai/tasks/2026-10-25-ai-s0-pilot-authority.md)，运行待验）
- 每艘 TAOV 飞机一个持杆者（`TaovPilotAuthority`）：先写 ai_flight 再静音；交还只限持杆者，复原接管前理想速度/速度/manual/原 AI 是否在跑，方向对准机头；超时类 owner 停驾 5 s 自动交还；旧脑 LEGACY 在 `onRemoved` 交还。
- 直升机包线按船（`HeliAirHover.allowsId`）；俯仰旋钮 0 = 不写；王牌 72 m/s、偏航=俯仰 14；TAOV 整步不施力按船计数（`TaovStepWatch`）；`/radar_ai pilot`、`target_players`。
- `FighterManeuver` LEAD/LAG 单位错位（疑点 a）为 10-18 前旧逻辑，按用户规则不改；新层用秒制。
- 10-25 [TAC-1](../../docs/ai/tasks/2026-10-25-tac1-tactical-fighter-ai.md)：新战术空战 AI 按此底座接入（PROGRAM 持杆、按 `TaovFlightEnvelope` 规划、虚空武器、`/radar_ai tac` 默认关）；旧脑对名单内的船停手。
- 10-25 12:18 实测：TAOV 池里停放的船（`TaovAiBridge.pooled`）不可驾驶——从静止加速会撞上停在旁边的船（TAOV excessive force 10 s）；近距间隔一律按机身间隙（中心距 − 两机 AABB 半径），不用中心距。

## 回归保护
- `tools/ai/test_ai_legacy_restore.py`、`tools/ai/test_ai_feud.py`、`tools/ai/test_campaign_ace.py`、`tools/ai/test_taov_flight_model.py`（蓝图参数 + 飞控律机理 + 轨迹回放 + JS 对拍）、`tools/ai/test_taov_pilot_authority.py`（持杆账本 + 生产桥接在 TAOV 形状桩上运行）。

## 复发记录
- 2026-10-29｜[HA-3/GA-B](../../docs/ai/tasks/2026-10-29-air-strike-accuracy.md)：497 被判旋翼毁后回池、换 AGM 复用，DOWN 残留令新飞控拒接；GaPilot 型号也只在创建时读取。回池完成后清除两类驾驶员/显式名单/旧编队，重新按蓝图创建；池已恢复并停放的船不得再恢复旧驾驶快照。离线过，真实回池钩子待验。
- 2026-10-25｜noxes 不发弹被删、FV-80 不打 noxes2｜AI-LR1。
- 2026-10-25｜接管先静音、交还不复原、直升机包线全局｜AI-S0。
