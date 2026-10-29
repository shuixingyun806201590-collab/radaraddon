# AI 船浮力：TAOV 没有"推进器"，浮力 = VS 浮力 × ai_manager 的 buoyantFactor；核心改成闭环控吃水

- 状态：离线闭环与桩世界通过（SH-4）；游戏待验
- 适用范围：`vs2/VsHelmInducer`、`ai/ship/ShipBuoyancyLaw`、`ai/ship/ShipPilot.buoyancy`、`compat/taov/TaovBuoyancyProbe`；2026-10-29
- 检索词：浮力 吃水 buoyantFactor setBuoyantFactor ai_manager 浮子 FloaterAttachment 指数型推进器 扶正 横摇 不重复施力 ai_helm 优先
- 来源：[SH-4](../../docs/ai/tasks/2026-10-29-sh4-ai-core-all-in-one.md)；`tools/ai/test_ship_ai_player.py` L1–L11

## 事实与根因
- 用户说的"指数型推进器"在 TAOV 0.7.21 不存在（无 thruster/propeller/exponential）。AI 船推进就是 `ai_helm` 的 `40·(drive−v)·m`；浮力是 `ai_manager` 的 `AIManagerForceInducer` 每步 `physShip.setBuoyantFactor(蓝图常数, 默认 1.0)`；扶正只靠 `ai_helm` 的 `150·I·tilt`。玩家船浮子 `FloaterAttachment` 是另一条路（按浮子数分段公式，只在数量变时写一次）。
- 玩家放核心的船没有 `ai_manager`，系数停在 1 → 排水不够就沉（10-29 用户"ai船没浮力"）。
- 做法：核心的 `VsHelmInducer` 加浮力闭环：主线程每 tick 算吃水（世界包围盒 vs 海平面）写入，物理线程积分 `factor += 1.5·(吃水−目标)·dt`，命令 `factor − 0.6·v_y`，加 `−0.8·m·v_y` 垂荡阻尼；停止时写回 1。无需按船调参，质量变了自动重稳（闭环 40 s 内）。
- 不重复施力规则：船上有 TAOV `ai_helm` → 推进/扶正归 TAOV 舵机（`ShipHelm` 走 `TaovHelmBridge`，静音导航脑），核心 inducer 不驱动；有浮子/`ai_manager`/`ai_helm` → 核心不写系数、不加扶正（`yield`）。

## 无效试法
- 照抄 TAOV 常数系数（每艘船要手调，受损进水后不变）。
- 以为浮子公式是 AI 船浮力（AI 代码从不调用 FloaterAttachment）。

## 回归保护
- `test_ship_ai_player.py` L1–L11 + 变异 M11–M15；`test_ship_ai.py` ShipHelm 契约。
