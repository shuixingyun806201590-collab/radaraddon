# SH-2 舰船 AI 一体核心方块 `radaraddon:ship_ai_core`（代替 TAOV 一堆 AI 块）

> 给执行者：这张卡就是你的提示词。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付（编译过；纯规则与契约测过；游戏内运行待验）
- 来源：用户 10-27 "原版的taov是依靠一堆ai块来实现的 你能不能集成成一个方块"；拍板：舰船一体 AI 核心、只给战役 AI 蓝图用
- 执行：Claude Opus 5.5 / 高（本会话）；审查：Claude Fable 5.1 / 最高（随 SH-1 一起审）
- 基线：`feat/contest-front-v2`（SH-1 之上）｜→ `integrate-20261014`；部署：Grok 4.6
- 不许碰：TAOV 自己的块与旧蓝图（xgetl 照旧走 TAOV 舵机）；已有 Registry ID / NBT / SavedData；主通道协议（本卡无网络包）

## 1 目标
战役 AI 舰船蓝图里只放一个 `ship_ai_core`（箭头朝船头）就能被 SH-1 舰船 AI 驾驶：不再需要 `naval_navigator` + `ai_helm`（以及 TAOV 舰炮控制器；武器本来就是虚空弹）。

## 2 做法
- 方块 `ShipCoreBlock`（水平朝向 = 船头）+ `ShipCoreBlockEntity`（只向 `ShipCores` 报到/注销，无数据、不 tick）+ `ShipCoreRegistry`（新 id，舰队标签页）。资源：方块状态、模型（orientable）、三张 16×16 贴图、掉落表、中英文名与提示。
- 物理：`vs2/VsHelmInducer`（`ShipForcesInducer`，物理线程），逐式移植 TAOV `AIHelmForceInducer.aiHelmControl`（推力驱动 40、偏航驱动 40、阻尼 −10、扶正 150、侧向阻尼 −6、耦合 20、平滑 TS=1/60），与 `ShipHelmModel` 同一套，所以 SH-1 的闭环测试对它成立；驱动时关 VS 流体阻力（TAOV 同样做法）；指令超过 2 s 未更新即停（无力、恢复流体阻力）。只经 `VsPhysics.helmController` 取得（VS 物理规则）。
- 选择：`ShipHelm` 先找本船核心（`ShipCores.bow`），有就走核心，否则走 TAOV `ai_helm`（`TaovHelmBridge`）。同一条船别两者都放（核心优先，TAOV 舵机会把船刹住）。打掉核心方块 = 舵机失效，40 tick 后 AI 放手。
- 平滑参数来自 `ShipLoadout`（默认 xgetl：加速度上限 1.5、角加速度上限 1.2），以后按用户蓝图名加行。

## 3 不做
玩家自用的 AI 船（需要 GUI/阵营/巡逻点）；飞机版一体核心。

## 4 验收（不许删改）
1. `python tools/ai/test_ship_ai.py` 全过，含：`VsHelmInducer` 常数与 `ShipHelmModel` 一致；`ShipHelm` 核心优先且经 `VsPhysics`；注册与资源齐全；tick 路径无 lambda。
2. 改动文件 javac + Forge 类路径零错误（其余只缺 VS/TAOV/CBC 库）。
3. 游戏内（交整合卡）：a 创造模式标签页能拿到"舰船 AI 核心"，放置朝向正确；b 只带核心的战役船蓝图真实化后日志 "Ship AI takes campaign ship … (ship_ai_core)"，能按 SH-1 开船、侧舷、开火；c 拆掉核心后 AI 放手；d 船不翻、不原地打转（若 pivot 方向反，日志有 "sign flipped"）。

## 5 自检
- 测试见 SH-1 卡第 5 段（同一测试文件，141 过）。
- 编译：只剩缺 VS 库（`PhysShip`、`ShipForcesInducer` 等，本机无 jar）；VS API 用法照抄已在用的 `VsDeckInducer`/`VsWheelInducer`（`getTransform().getShipToWorldRotation()`、`isStatic`、`applyInvariantForce/Torque`、`getPoseVel` 反射）。

## 6 结果
- 新：`ai/ship/core/{ShipCoreBlock,ShipCoreBlockEntity,ShipCoreRegistry,ShipCores,ShipCoreSpot}`、`ai/ship/ShipHelm`、`vs2/VsHelmInducer`；改：`VsPhysics`（helmController）、`RadarAddonMod`（注册一行）、`ShipLoadout`（平滑参数）。

## 7 风险与未知
- TAOV 的出生 API 对"没有 TAOV AI 块"的蓝图能否照常刷出：未验，若刷不出需在蓝图里保留一个空 `ai_naval`（不接舵机即可，SH-1 会静音它）。
- 转动惯量读 `getInertia().getMomentOfInertiaTensor().m00()`（反射），读不到用 质量×100 估，偏航会偏软/偏硬，实测后再定。
- VS 自带浮力决定吃水；核心不管浮力。

## 8 审查结论
