# PL004-W4 AI 雷达告警感知：走玩家同款采样，受干扰与关机影响

> 给执行者：这是红线卡。AI 对辐射源的全部认知只能来自本卡的一个入口；任何绕过它直接读辐射源索引 / 照射表的 AI 代码，审查按阻断处理（[边界约定](../BOUNDARIES.md)「AI 感知公平」：方位、种类、粗距离）。
> 零返工一次通过 +10；违反红线 −10。

- 状态：**Opus 代码细节两处必改已由 Opus 直接修**（`pl004-w4-ai-rwr@1b51008`，用户 10-16 指示"发现的 bug 直接修"）；待 Fable 公平/红线审查后合；待本机 `compileJava`；未部署；验收 4 运行待验
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W4
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无（用户 2026-10-16：无 Sonnet）
- 准入：本机 `compileJava --offline`；能跑 `tools/ai/test_tactical.py`（用 `JAVA_HOME` + 无后缀 javac 的副本也可）
- 审查：卡由 Fable 写、Opus 改；审卡复审 Claude Fable 5.1；代码审查 Claude Fable 5.1 / 最高（公平性与红线），代码细节 Claude Opus 5.5
- 基线：W1 合入后的 `integrate-20261014` 头（开工时写进第 6 段；本卡事实按 `2702135` 核过）｜分支名：`pl004-w4-ai-rwr`
- 部署：不部署
- 相关技术卡：已查，无
- 不许碰：`ew/EwRwrSampler` 的采样规则（距离上限、抖动、扇区、`DF_*_TICKS`）；`RadiatingEmitterIndex` 的内容；玩家 RWR 的显示与网络包；`EwJamEval` / `JammingRegistry` 的方法（K3 同样不碰）；任何射击门

## 1 目标与玩家可见结果
AI 机/船知道"有雷达在照我、大概在哪个方向、是搜索还是火控、有没有导弹来"，知道的和玩家 RWR 一样多：有距离上限、方位有抖动、被干扰时看不清、对方关机就消失。要给反辐射弹选源，AI 也得像玩家吊舱一样测向驻留、抖动随驻留收缩。玩家关雷达或开干扰，AI 也会"瞎"。W7 的野鼬只能用这份认知选目标。

## 2 已证事实（`2702135`）
- 玩家告警采样 `ew/EwRwrSampler.sample(sl, ownShipId, ownPos, out)`（`:31-126`）套了传感器模型：跳过干扰机（`:41`）、跳过本船（`:42`）、敌我过滤 `IncomingMunitionFilter.isHostileRadarSource`（`:44/66/85`）、距离上限（搜索 8000、火控 6000、导弹 3000，`CombatRangeConfig:25-29`）、方位抖动 `fuzz`（`:200-205`）、八扇区（`:54`）、照射脉冲 `SensorIlluminateIndex.highest`（`:102`）判"被锁"、来袭导弹写进 `packed` 的扇区码（`:117-121`）。它还读两张服务端表：`RadarRegistry.getIlluminators`（`:65`）、`ScanExposureRegistry.getExposure`（`:83`）。输出 `EwRwrOut`（`:13-20`）：`threatDir, threatLevel, locked, rwrKind, packed, radarPos, radarShipId, radarWorld`。**`rwrKind` 取值 0–4**：1 搜索、2 跟踪、3 半主动、4 主动（`SensorIlluminateIndex:52-60`）；`EwRwrOut.MSL=3` 只是扇区码，不是 `rwrKind`。
- `EwRwrSampler.nearestInCue(...)`（`:128`）给吊舱找锥内最近源：不抖动、火控也按 8000 算（`:142`），锥角固定 32°（`:25`）。玩家吊舱用它时还要**测向驻留**：同一源连续在锥内累计 `DF_FCR_TICKS=28` / `DF_SEARCH_TICKS=100`（`EwRwrSampler:26-27`）拍才定位，期间猜测点按 `fuzz = 火控 8 / 搜索 22`、乘 `(1.15 − 驻留比例)` 抖动（`ew/EwPodIndex.java:270-290`）。玩家 ESM 只有在"被锁定"时才能把精确源交给反辐射弹（`ESMBlockEntity.markRadarSource :176-182`）。
- 调用方：`sample` 只有 `ESMBlockEntity:151`、`AirborneRadarBlockEntity:676`；`nearestInCue` 只有 `EwPodIndex:261`。`ai/`、`deadlystrike/`、`wingman/`、`carrier/`、`arena/ai/` 下没有 `EwRwrSampler`、`RadiatingEmitterIndex` 的调用；**但 `deadlystrike/DsAirSense.fcLocked`（`:27-45`）直接读 `SensorIlluminateIndex.highest`（`:31`）和 `RadarRegistry.isShipIlluminated/getIlluminators`（`:37-38`）**，结果给 AI 快照的 `fcLock`；`ai/AiLockWarnServer.java:43` 只**写** `SensorIlluminateIndex.publish`。
- 干扰：`EwJamEval.at(sl, radarWorld, radarVel)`（`:23-35`）判断"这个点是否在吊舱压制束里"，评估对象是**被压制的雷达**；`hdn` 是"干扰机朝这点接近率大于 8"，不是烧穿。束的写入方只有吊舱（`EwPodIndex:222-225`），起点是干扰机船位；`EwJamSpot` 有 `jammerShipId` 与 `covers(...)`；`JammingRegistry.allVictimSpots(sl)`（`:118`）列出全部束/罩。地面干扰站（罩）不进 `VICTIMS`。K3 不改 `EwJamEval`/`JammingRegistry`。
- AI 态势快照 `deadlystrike/v2/DsSituationSnapshot`（`:5-25`）全 `final`，有 13 参和 18 参两个构造；**快照每 tick 构造**（`FighterAirPilot.tick :307 → tickComposed → senseComposed :2936`），每 20 tick 的只是选目标（`:2941`）；现有调用在 `:2974`（18 参）。
- AI 预算 `ai/TacticalBudget.allow(String world, long tick)` / `note(String world, long tick, long elapsedNanos)`（`:12/18`）。

## 3 设计（定死）
**A. 唯一入口（新顶层类 `ai/AiRwrSense`）**：`static AiRwrPicture sense(ServerLevel sl, long ownShipId, Vec3 ownPos, Vec3 ownVel, long now)`：
1. 每船每 10 tick 最多采样一次，缓存上次结果（键 = 维度 + 船号）；先过 `TacticalBudget.allow`，不允许就返回缓存（`ageTicks` 增长）；采样后 `TacticalBudget.note` 记耗时。缓存挂 `ServerEvents` 的维度卸载 / 停服清理，船消失随 `VsShipCache` 释放。
2. 调 `EwRwrSampler.sample`（**不改采样器**）。
3. 干扰退化：遍历 `JammingRegistry.allVictimSpots(sl)`，取 `covers(ownPos)` 为真、且 `jammerShipId` **不是本船、也不是 IFF 友军** 的束；有 → 未定位（见 4），不看 `hdn`。AI 自己开吊舱不会把自己压瞎。
4. 输出 `AiRwrPicture`（顶层 record，只读，**没有任何集合 / 映射字段**）：`tick, threatLevel(0/1/2), kind(NONE/SEARCH/FCR), sector8(-1 表示无方向), locked, inboundMissile, localized, emitterShipId, bearingDeg(带采样器抖动), rangeBand(NEAR<2000 / MID<5000 / FAR / UNKNOWN), ageTicks`。
   - `kind`：`rwrKind==1` → SEARCH；`rwrKind≥2` → FCR；0 → NONE。`inboundMissile` 由 `packed` 的扇区码等于 `EwRwrOut.MSL` 判断。
   - `localized=true` 只在**未被干扰、且 `locked`**（对齐玩家 ESM 交接门槛）时成立；此时 `emitterShipId` 给出，`rangeBand` 按真实距离分档。其余情况 `emitterShipId=0`、`rangeBand=UNKNOWN`，只保留抖动方位与扇区。**不输出精确世界坐标。**
5. `fcLockedNow(sl, shipId)`：把 `DsAirSense.fcLocked` 的现有逻辑**原样搬进** `AiRwrSense`（照射脉冲 + `RadarRegistry` 两段，行为不变，不节流）；`DsAirSense.fcLocked` 改为一行转调。这样 AI 读照射表也只经过这一个入口。

**B. 态势快照接入**：`DsSituationSnapshot` 加 5 个字段 `rwrLevel, rwrKind, rwrSector, rwrLocalized, rwrEmitterShip`；新增一个构造重载，旧的 13 参和 18 参构造保留并给五个字段填默认值。`FighterAirPilot` 的 `:2974` 改用新构造、填 `AiRwrSense.sense` 的结果（快照仍每 tick 构造，采样靠 A-1 的 10 tick 缓存）。其他现有调用不改。

**C. 红线护栏（规则守卫，不算行为测试）**：
- `tools/ai/check_ai_sense_guard.py`（新），挂进 `python tools/ai/workspace.py check`。在 `ai/`、`deadlystrike/`、`wingman/`、`carrier/`、`arena/ai/` 下查**读取** API：`RadiatingEmitterIndex.(all|worldPos|shipHasRadiating|findAlternateOnShip)`、`EwRwrSampler.(sample|nearestInCue)`、`SensorIlluminateIndex.highest`、`RadarRegistry.(getIlluminators|isShipIlluminated|getTrackingRadars)`、`ScanExposureRegistry.getExposure`，以及对这些类的 `import static`。例外清单按文件列、每个写理由；**唯一例外是 `ai/AiRwrSense.java`**。只写的 `SensorIlluminateIndex.publish`（`AiLockWarnServer`）不在查找范围内。
- `AiRwrSense` 不暴露任何"全部辐射源列表"。
- [边界约定](../BOUNDARIES.md)「AI 感知公平」段补一句"入口是 `ai/AiRwrSense`，守卫是 `check_ai_sense_guard.py`"。

**D. 反辐射选源（给 W7 预留，只做接口）**：`AiRwrSense.armCue(sl, ownShipId, ownPos, cueDeg)`：调 `EwRwrSampler.nearestInCue`，再过 A-3 的干扰退化；**按玩家吊舱的测向驻留**——把 `EwPodIndex.java:270-290` 的驻留计数与抖动公式抽成新顶层纯函数类 `ew/EwDfModel`（数值不变：`DF_FCR_TICKS`/`DF_SEARCH_TICKS`、fuzz 8/22、`1.15 − 驻留比例`），`EwPodIndex` 改为调用它（行为不变），`armCue` 用同一个模型、按 AI 船号各自记驻留。驻留未满 → 返回抖动后的猜测方位、`localized=false`；满了 → 返回 `emitterShipId` 与猜测点。被干扰 → 空。本卡不接任何发射。返回类型定名顶层 record `ai/AiArmCue(localized, bearingDeg, emitterShipId, guess)`：`guess` 是 `Vec3`，只在驻留满时非 null（这是给反辐射弹的交接点，与玩家吊舱 `designate` 同精度；`AiRwrPicture` 的"无 `Vec3`"约束不适用于它）。`EwDfModel` 要搬走的是 `:270-290` 的整段驻留状态机：换源时驻留减半、丢失每拍 −2、`fuzz` 8/22 × `(1.15−比例)`、竖直 `4·(1−比例)`、按 `shipId*17 ^ time/8` 取抖动。（Fable 复审改字 10-16）

**明确不做**：不改玩家 RWR；不改采样器常量；不让 AI 看到干扰机本身的位置（采样器跳过 JAMMER，保持）；不接 W7 的决策；干扰判断按旧规则（束），K6 统一。

## 4 验收（不许删改）
1. `tools/ai/test_ai_rwr_sense.py`（新，编译真实 `AiRwrSense`、`AiRwrPicture`、`EwRwrOut`、`EwJamSpot`、`EwDfModel`，采样器、照射表与世界用桩）：
   - 采样器桩给"跟踪雷达（`rwrKind=2`）+ 扇区 3 + locked" → `kind=FCR, sector8=3, localized=true, emitterShipId≠0, rangeBand≠UNKNOWN`；`AiRwrPicture` 没有 `Vec3` 字段、没有集合 / 映射字段（反射断言）。
   - 同输入但 `locked=false` → `localized=false, emitterShipId=0, rangeBand=UNKNOWN`，`sector8` 与 `bearingDeg` 保留。
   - 同输入 + 敌方束罩住本船 → `localized=false`；束的 `jammerShipId` 是本船 → 不受影响；是 IFF 友军 → 不受影响。
   - `rwrKind=3`（半主动）→ `FCR`，不是 MSL；`packed` 某扇区为 `MSL` → `inboundMissile=true`；采样器给空 → `threatLevel=0, kind=NONE, sector8=-1`。
   - 10 tick 内第二次调用不触发采样（桩计数 = 1）；预算桩拒绝时返回缓存且 `ageTicks` 增长；采样后 `note` 被调用一次。
   - `fcLockedNow` 与搬家前 `DsAirSense.fcLocked` 对同一组桩输入（脉冲 rank 1/2、友军源、`RadarRegistry` 有/无敌对照射）结果逐条相同。
   - `armCue`：驻留未满 → 未定位且有抖动；满 `DF_FCR_TICKS` → 定位；被敌方束罩住 → 空；`EwDfModel` 对同一输入与 `EwPodIndex` 旧公式结果相同。
   - **演示**：去掉干扰退化 → 第三条失败；去掉节流 → 第五条失败；让 `armCue` 直接返回 `nearestInCue` 的结果 → 驻留那条失败。
2. `tools/ai/check_ai_sense_guard.py`：在本分支上通过；**演示**：往 `ai/` 的临时副本里加一行 `RadiatingEmitterIndex.all(` 或 `SensorIlluminateIndex.highest(` → 失败；在基线树上跑会报 `DsAirSense`（证明守卫查得到）。
3. 快照：`DsSituationSnapshot` 旧两个构造保留；除 `FighterAirPilot:2974` 外的现有调用点未改（`git diff` 证明）；`test_ds_v2_model.py` 等既有 DS 测试通过数不低于基线。
4. 游戏内（Grok 本机）：日志开关 `/radar_diag airwr on`（默认关，加一行 `[ai-rwr]` 调试输出）。
   - 一架 AI 机与一艘开着跟踪雷达的船相距 3000 格：日志显示 `FCR/sector`；船锁定这架 AI 机时 `localized=true`。
   - 船关雷达后 10 秒内变 `NONE`。
   - 用一个吊舱开 EA、指定这架 AI 机、距离 480 格以内：`localized=false`。
5. `compileJava --offline`；`python tools/ai/workspace.py check` 无新增失败（含新守卫）。

## 5 自检
- [x] 已推送，提交号：`origin/pl004-w4-ai-rwr@774b93d2735381b035475e3ebd3dc2c23cef01d7`
- [x] 验收 1 `PASS 43`；验收 2 守卫 OK，植入读取与基线 `DsAirSense` 均失败；验收 4 游戏未运行
- [x] `AiRwrSense`、`EwDfModel` 为顶层类，`AiRwrPicture` 为顶层 record，无内部类型
- [x] `DsAirSense.fcLocked` 只剩转调；`EwPodIndex` 改用 `EwDfModel` 后行为不变
- [x] 红线段已补入 BOUNDARIES（本分支）
- [x] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD` 退出 0（树 `fdb4aae9a0c67e14b0b0e97190e7ffcfdd2050fc`）

## 6 结果（执行者填）

**状态**：已推 `origin/pl004-w4-ai-rwr@774b93d2`。**编译通过**。验收 4 **运行待验**。不部署、不合整合线。

**基线**：开工时整合线头 `70621cc`（W1 合入那一笔）。worktree `D:/5-w4`。推送时整合线已到 `16cd0415`，`merge-tree` 仍退出 0。

**入口**：`AiRwrSense.sense` 每船 10 tick 才采样，先过 `TacticalBudget`；预算拒绝就回缓存，`ageTicks` 按采样时刻增长。敌方束罩住本船才退化（本船自己的吊舱、IFF 友军不算，不看 `hdn`）。`localized` 只在没被干扰且采样器 `locked` 时为真，这时才给 `emitterShipId` 和距离档（2000 内 NEAR、5000 内 MID、否则 FAR）。`AiRwrPicture` 没有 `Vec3`，也没有集合字段。`fcLockedNow` 是 `DsAirSense.fcLocked` 的原样搬家（照射脉冲 + `RadarRegistry`，不节流）；`DsAirSense.fcLocked` 只剩一行转调。`EwDfModel` 抽出吊舱 `:270-290` 的驻留（换源减半、丢失每拍 −2、fuzz 8/22、竖直 `4·(1−比例)`、`shipId*17 ^ time/8`），`EwPodIndex` 改调它。`armCue` 按 AI 船号各自记驻留，返回顶层 `AiArmCue`；驻留未满 `guess` 为 null。采样器只把已经算出的方位写入 `EwRwrOut.bearingDeg`，距离上限、抖动公式、扇区、`DF_*_TICKS` 没改。缓存挂在 `ServerEvents` 的维度卸载和停服；船从 `VsShipCache` 消失时 `releaseShip`。

**守卫多出来的一处**：`carrier/CarrierStrikeTarget` 原先直接读 `RadarRegistry.getTrackingRadars`，守卫不能过。读表挪进 `AiRwrSense.nearestOwnTrackingLock`，只把选中的那一台锁交回去；附近方块实体那一段扫描没改。

**验收 1** `python tools/ai/test_ai_rwr_sense.py`：`PASS 43`。演示：去掉干扰退化 → `enemy beam blinds`；去掉 10 tick 节流 → `second call does not sample`；`armCue` 直接返回 `nearestInCue` → `dwell not full`。

**验收 2** `python tools/ai/check_ai_sense_guard.py`：`OK ai sense guard`。`ai/` 临时副本加 `RadiatingEmitterIndex.all(` 与 `SensorIlluminateIndex.highest(` → 失败。基线形状的 `DsAirSense` → 失败。`python tools/ai/workspace.py check`：`check=PASS`。

**验收 3** 快照 13 参、18 参构造还在，五个新字段默认 `0 / 0 / -1 / false / 0`。`git diff` 里除 `FighterAirPilot` 和快照类本身，没有别的文件改 `DsSituationSnapshot` 调用。`python tools/ai/test_ds_v2_model.py`：`PASS 44 ds v2`。

**验收 4** `/radar_diag airwr on|off` 已接上，默认关。打开后每次真正采样打一行 `[ai-rwr] FCR/sector=<n> localized=<bool>`。游戏没跑，**运行待验**。

**验收 5** `compileJava --offline`：`BUILD SUCCESSFUL in 43s`，77 个警告，无错误。没跑 `reobfJar`。

交 Fable 复审。EW-07 那两个低项没放进这个提交。

## 7 风险与未知
- 采样器每次遍历全部辐射源，10 个 AI 船每 10 tick 一次 = 每秒 20 次遍历；若 EW-11 基准显示 MSPT 上升明显，把节流改为 20 tick 并记录。
- K3 之后雷达显示以内核结论为准；W4 的干扰退化仍按"束"判断，与 K3 的"罩/致盲"不完全一致，K6 统一。
- `rangeBand` 的三档阈值是占位，W7 实测时由 GPT 6 Astra 一并看。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。阻断：grep 守卫在现树上就失败（`DsAirSense.java:31,37-38` 读 `SensorIlluminateIndex`/`RadarRegistry`，`AiLockWarnServer.java:43`），二选一改 `DsAirSense` 或列例外，守卫只查读取 API 并定位为规则守卫。高：`armCue` 给精确源、`emitterWorld` 给精确坐标，AI 比玩家知道得多——照搬吊舱驻留与抖动、改"方位+距离档"。中：`EwJamEval.at` 用 `ownPos` 会自干扰且不分敌我；`rwrKind` 映射；`:2974` 构造调用豁免；验收 4 布置。

**改卡 2026-10-15（v2，Opus 5.5，用户指示）**：按审卡全部落实——`DsAirSense.fcLocked` 的逻辑原样搬进 `AiRwrSense`（守卫只剩一个例外），守卫改名为规则守卫、只查读取 API、挂进 check；`AiRwrPicture` 去掉精确坐标，改"抖动方位 + 距离档"，精确源只在被锁时给；`armCue` 用从 `EwPodIndex` 抽出的 `EwDfModel` 走同款测向驻留；干扰退化改为"敌方束罩住本船"，不看 `hdn`；`rwrKind` 映射、快照每 tick 构造与 `:2974` 豁免、缓存清理与预算记账、验收 4 的吊舱布置都写死。请 Fable 复审第 2–4 段。

**复审 2026-10-16 Fable 5.1：通过，可开工（改字 1 处已直接改入 D 段）。** 红线角度：v2 后 AI 的全部辐射源认知只经 `AiRwrSense`（`sense`/`armCue`/`fcLockedNow`），`DsAirSense.fcLocked :27-45` 搬家后 `deadlystrike/` 不再直接读 `SensorIlluminateIndex`/`RadarRegistry`，守卫例外只剩一个文件，符合边界约定；`AiRwrPicture` 只给抖动方位 + 距离档、精确源只在被锁时给，与玩家 ESM `markRadarSource :176-182` 的门槛对齐；`armCue` 照搬 `EwPodIndex :270-290` 的驻留与抖动——这四点就是"玩家知道多少 AI 知道多少"，通过。第 2 段按 `2702135` 核过：`EwRwrSampler` `CUE_HALF_DEG=32`/`DF_SEARCH_TICKS=100`/`DF_FCR_TICKS=28`（`:25-27`）、`nearestInCue(sl, ownShipId, ownPos, cueDeg, preferFcr)`、`EwJamSpot.jammerShipId` + `covers(worldPos, now)`、`JammingRegistry.allVictimSpots :118`、`DsSituationSnapshot` 恰两个构造、`FighterAirPilot :2974` 的 18 参调用末尾是 `DsAirSense.fcLocked`、`TacticalBudget.allow/note :12/18`，全部属实。改字：D 段 `armCue` 原文没定返回类型，补顶层 record `AiArmCue` 并写明 `EwDfModel` 必须搬整段状态机（含换源减半、丢失 −2、竖直抖动），否则验收 1"与旧公式结果相同"无法成立。非阻塞：A-3 的"IFF 友军"用 `IffRegistry.isFriend(sl, own, jammerShipId)`（`DsAirSense:33` 同款）；A-1 缓存键用 `ResourceKey<Level>` + 船号，卸载走 `ServerEvents.onWorldUnload :125` 旁。

**代码细节审查 2026-10-16 Claude Opus 5.5（卡头分工：公平与红线归 Fable，代码细节归 Opus；对象 `pl004-w4-ai-rwr@774b93d`）：修后合，2 处必改。**
- 审查环境实跑：`test_ai_rwr_sense.py` 改成 Linux 可用的 javac 路径后 `PASS 43` + `PASS harness`，五个演示（敌方束退化、10 拍节流、驻留未满、植入读取、`DsAirSense` 基线）都按预期失败；`check_ai_sense_guard.py` OK；`workspace.py check` PASS；对 `integrate-20261014@c75a74f` `merge-tree` 无冲突。`EwDfModel` 与 `EwPodIndex` 旧公式逐行一致（换源减半、丢失 −2、fuzz 8/22×(1.15−比例)、竖直 4·(1−比例)、抖动 `shipId×17 ^ t/8`）；`DsAirSense.fcLocked` 原样搬进 `fcLockedNow`；航母出击读跟踪表收进 `nearestOwnTrackingLock`，只交出选中的一台；`VsShipCache` 船离开时 `releaseShip`；方位口径与 `EwRwrSampler` 相同（`atan2(dz,dx)`）。
- **必改①（中高，AI 比玩家多知道）：`finishArm` 定位一次后 `dwell.hasDesignate = true` 再也不清。** 玩家吊舱里 `hasDesignate` 是操作员**本拍**有没有手动指定（`EwPodIndex :65` 每拍先清零）；这里被当成"曾经定位过"。结果 `EwDfModel.step` 在 `hit=false` 时走"有指定且远"分支，`locked=true`、`emitterShipId=dfShip` 永远成立：敌方雷达关机或离开锥内之后，AI 的 `armCue` 仍然给出"已定位 + 最后猜测点"，而玩家同样情况下驻留每拍 −2、立即失去定位。改：AI 没有操作员指定，`finishArm` 一律传 `hasDesignate=false`（删掉 `dwell.hasDesignate` 字段或不再置真），让丢失走玩家同款衰减；补用例"定位满后源消失 1 拍 → `localized=false`、`guess` 不再给出，再出现时按换源/同源规则恢复"。是否允许 AI 保留"最后已知方位"（只给方位、不给定位），交 Fable 按红线定。
- **必改②（中）测试不能在别的机器上跑**：`test_ai_rwr_sense.py:8,427` 写死 `C:\Program Files\BellSoft\…` 与 `javac.exe`。照 W1/EW-10 的做法按 `--jdk`、`JAVA_HOME`、`which javac` 查找，无 `.exe` 后缀。
- 低：`armCue` 在被敌方束罩住时直接返回 null，没推进驻留（解除干扰后驻留原样恢复）；建议罩住时也按"无命中"衰减，与玩家吊舱被压制时一致——随必改①一起按 Fable 意见定。

**审查者直接修 2026-10-16 Claude Opus 5.5（用户指示，`774b93d..1b51008`）**：① `finishArm` 调 `EwDfModel.step` 一律传 `hasDesignate=false, far=false`，删掉 `AiRwrDwell.hasDesignate`；源消失的那一拍按玩家吊舱规则每拍 −2 并立即 `localized=false`、`guess=null`，且本拍没听到源时方位给 `NaN`（只在正在听到时给驻留中的粗方位）。被敌方束罩住时驻留按"没听到"衰减后返回 null。② `test_ai_rwr_sense.py` 改用 `--jdk` → `JAVA_HOME` → `PATH` 找 `javac/java`（有无 `.exe` 都行）。测试新增"定位满后源消失 1 拍 → 失去定位、无猜测点、无方位"，`PASS 44`；新增演示（把两参改回 `true, true`）按预期失败，原有四个演示照旧失败；`check_ai_sense_guard.py` OK。**是否允许 AI 保留"最后已知方位"由 Fable 按红线定**——若允许，只需在 `!present` 分支返回 `bearingOf(ownPos, dwell.guess)`，定位仍不保留。本环境未跑 Gradle，`compileJava` 交本机。

