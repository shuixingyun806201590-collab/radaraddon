# PL004-W4 AI 雷达告警感知：走玩家同款采样，受干扰与关机影响

> 给执行者：这是红线卡。AI 对辐射源的全部认知只能来自本卡的一个入口；任何绕过它直接读辐射源索引的代码，审查按阻断处理（[边界约定](../BOUNDARIES.md)「AI 感知公平」）。
> 零返工一次通过 +10；违反红线 −10。

- 状态：修后开工（2026-10-15 Opus 审卡，见第 8 段；改后交 Fable 复审，代码审查仍按卡头 Fable 最高）
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W4
- 执行：Grok 4.7 / xhigh（本机）；允许替代：Claude Sonnet 5.5 / 高
- 准入：本机 `compileJava --offline`；能跑 `tools/ai/test_tactical.py`
- 审查：Claude Fable 5.1 / 最高（公平性与红线）；代码细节 Claude Opus 5.5
- 基线：`integrate-20261014` 合入 W1 之后的提交（写卡时填：`______`）｜分支名：`pl004-w4-ai-rwr`
- 部署：不部署
- 相关技术卡：已查，无
- 不许碰：`ew/EwRwrSampler` 的采样规则（距离上限、抖动、扇区）；`RadiatingEmitterIndex` 的内容；玩家 RWR 的显示与网络包；任何射击门

## 1 目标与玩家可见结果
AI 机/船知道"有雷达在照我、大概在哪个方向、是搜索还是火控、有没有导弹来"，但知道的和玩家 RWR 一样多：有距离上限、方位有抖动、被干扰时看不清、对方关机就消失。玩家关雷达或开干扰，AI 也会"瞎"。W7 的野鼬只能用这份认知选目标。

## 2 已证事实（`b1008b4`）
- 玩家告警采样 `ew/EwRwrSampler.sample(sl, ownShipId, ownPos, out)`（`:31-126`）：遍历辐射源索引但**套了传感器模型**——跳过干扰机、跳过本船、敌我过滤（`IncomingMunitionFilter.isHostileRadarSource`）、距离上限（搜索雷达 `CombatRangeConfig.ESM_SEARCH_RADAR`、火控 `ESM_FCR=6000`、导弹 `ESM_MISSILE=3000`）、方位抖动 `fuzz(...)`、八扇区、照射脉冲（`SensorIlluminateIndex`）判"被锁"、来袭导弹（`RwrScan.nearestInbound`）标 `MSL`。输出 `EwRwrOut`：`threatDir, threatLevel, locked, rwrKind, packed, radarPos, radarShipId, radarWorld`。
- **采样器不吃干扰**：`ew/EwJamEval.at(sl, radarWorld, radarVel)` 另有干扰评估（含烧穿 `EwBurnThrough`），采样里没调用。这是"公平"的缺口之一，本卡补在 AI 侧。
- `EwRwrSampler.nearestInCue(...)`（`:128`）给反辐射弹找锥内最近源，也直接读索引。
- 调用方：`EwPodBlockEntity`、`ESMBlockEntity`、`AirborneRadarBlockEntity`（玩家侧）。**`ai/`、`deadlystrike/` 没有任何对 `EwRwrSampler` 或 `RadiatingEmitterIndex` 的调用**（grep 为 0）。
- AI 态势快照 `deadlystrike/v2/DsSituationSnapshot`：`gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety, noseAligned, nosePresent, noseAmmo, aimX/Y/Z, inbound, range, altitude, agmLock, fcLock`，全 `final`；由 `FighterAirPilot.senseComposed`（`:2917`）每 20 tick 构造。
- AI 预算：`ai/TacticalBudget.allow(world, tick)` / `note(...)`。

## 3 设计（定死）
**A. 唯一入口（新顶层类 `ai/AiRwrSense`）**：`static AiRwrPicture sense(ServerLevel sl, long ownShipId, Vec3 ownPos, Vec3 ownVel, long now)`。内部：
1. 每船每 10 tick 最多采样一次（缓存上一次结果，带时间戳）；先过 `TacticalBudget.allow`，不允许就返回缓存。
2. 调 `EwRwrSampler.sample`（**不改采样器**）。
3. 干扰退化：对采样出的 `radarWorld` 调 `EwJamEval.at(sl, ownPos, ownVel)`（评估"我这边被干扰"）；被干扰且未烧穿 → `radarPos/radarShipId/radarWorld` 置空、`threatDir` 保留扇区但 `localized=false`；烧穿 → 保留。
4. 输出 `AiRwrPicture`（顶层 record，全部只读）：`tick, threatLevel(0/1/2), kind(NONE/SEARCH/FCR/MSL), sector8, locked, inboundMissile, localized, emitterShipId(0 若未定位), emitterWorld(null 若未定位), ageTicks`。

**B. 态势快照接入**：`DsSituationSnapshot` 加 5 个字段 `rwrLevel, rwrKind, rwrSector, rwrLocalized, rwrEmitterShip`；**新增一个构造重载**，旧构造保留并把五个字段填默认值，所有现有调用不改。`FighterAirPilot.senseComposed` 在构造快照时调 `AiRwrSense.sense` 填这五个字段（每 20 tick 一次，与现有节奏一致）。

**C. 红线护栏（测试 + 规则）**：
- `ai/`、`deadlystrike/`、`wingman/`、`carrier/`、`arena/ai/` 下，除 `ai/AiRwrSense.java` 外，**不得出现** `RadiatingEmitterIndex.`、`EwRwrSampler.`、`SensorIlluminateIndex.`（作为目标选择输入）。用 `tools/ai/test_ai_sense_guard.py` 做 grep 守卫（允许的例外列表只有 `AiRwrSense`；现有 `AiEsmInterceptorOps` 不读索引，不在例外里）。
- `AiRwrSense` 不暴露任何"全部辐射源列表"；只给出采样器给玩家的那一份。
- 把这条写进 [边界约定](../BOUNDARIES.md) 的「AI 感知公平」段（已有，补一句"入口是 `ai/AiRwrSense`"）。

**D. 反辐射选源（给 W7 预留，本卡只做接口）**：`AiRwrSense.armCue(sl, ownShipId, ownPos, noseDir, halfConeDeg)` 内部调 `EwRwrSampler.nearestInCue`，再过 A-3 的干扰退化；返回 `emitterShipId/emitterWorld` 或空。本卡不接任何发射。

**明确不做**：不改玩家 RWR；不改采样器常量；不让 AI 看到干扰机本身的位置（采样器跳过 JAMMER，保持）；不接 W7 的决策。

## 4 验收（不许删改）
1. `tools/ai/test_ai_rwr_sense.py`（新，编译真实 `AiRwrSense`、`AiRwrPicture`、`EwRwrOut`、`EwJamEval` 的结果类型，采样器与世界用桩）：
   - 采样器桩给"火控 + 扇区 3 + 已定位" → 图里 `kind=FCR, sector8=3, localized=true, emitterShipId≠0`。
   - 同输入 + 干扰桩"被干扰未烧穿" → `localized=false, emitterShipId=0, emitterWorld=null, sector8` 保留。
   - 同输入 + "烧穿" → 与第一条相同。
   - 采样器桩给空 → `threatLevel=0, kind=NONE`。
   - 10 tick 内第二次调用不触发采样（桩计数 = 1）；预算桩拒绝时返回上次缓存且 `ageTicks` 增长。
   - `armCue`：锥内有源且未干扰 → 返回源；被干扰 → 空。
   - **演示**：去掉干扰退化 → 第二条失败；去掉节流 → 第五条失败。
2. `tools/ai/test_ai_sense_guard.py`（新）：对上述目录 grep，命中非例外文件即失败；在当前树上通过；**演示**：往 `ai/` 临时副本里加一行 `RadiatingEmitterIndex.all(` → 失败。
3. `DsSituationSnapshot` 旧构造的所有现有调用点未改（`git diff` 证明），`tools/ai/test_ds_v2_model.py` 等既有 DS 测试通过数不低于基线。
4. 游戏内（Grok 本机）：一架 AI 机与一艘开火控雷达的船相距 3000 格：日志（加一行 `[ai-rwr]` 调试输出，默认关，`/radar_diag airwr on` 打开）显示 `FCR/sector/localized=true`；船关雷达后 10 秒内变 `NONE`；船开干扰机后 `localized=false`。
5. `compileJava --offline`；`python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1、2 通过数与演示失败输出；验收 4 日志
- [ ] `AiRwrSense` 为顶层类，`AiRwrPicture` 为顶层 record，无内部类型
- [ ] 红线段已补入 BOUNDARIES
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）

## 7 风险与未知
- `EwJamEval.at` 的语义是"雷达处被干扰"还是"接收处被干扰"，执行者开工先读清并在第 6 段写明；若语义不合，用 `EwJamSpot` 查本船位置的干扰强度代替，不改 `EwJamEval`。
- 采样器每次遍历全部辐射源，10 个 AI 船每 10 tick 一次 = 每秒 20 次遍历；若 G6 基准显示 `tactical_ns_p95` 上升明显，把节流改为 20 tick 并记录。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。阻断：grep 守卫在现树上就失败（`DsAirSense.java:31,37-38` 读 `SensorIlluminateIndex`/`RadarRegistry`，`AiLockWarnServer.java:43`），二选一改 `DsAirSense` 或列例外，守卫只查读取 API 并定位为规则守卫。高：`armCue` 给精确源、`emitterWorld` 给精确坐标，AI 比玩家知道得多——照搬吊舱驻留与抖动、改"方位+距离档"。中：`EwJamEval.at` 用 `ownPos` 会自干扰且不分敌我；`rwrKind` 映射；`:2974` 构造调用豁免；验收 4 布置。
