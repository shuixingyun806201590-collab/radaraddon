# PL004-W3 对战基准扩展：舰船目标 + SEAD/DEAD 与鱼雷两个场景（预备件，建在 EW-11 之上）

> 给执行者：这是"量尺"，不是 AI 改动。命令、布阵、计分、CSV 都是 [EW-11](2026-10-15-ew11-ai-benchmark.md) 的；本卡只在它上面加"舰船目标"和几列 SEAD/鱼雷专用指标，再跑出两个新场景的**现状基线**（现在的 AI 还不会 SEAD，基线就是它现在的样子）。
> 零返工一次通过 +10；只挑好看的场景报数 −8。

- 状态：**代码已合整合线** `integrate-20261014@5dacb7b`（2026-10-16；用户"你直接做完、不测试了"，由 Opus 执行并审查，`pl004-w3-bench@89c0fb3`）；单位名/原理图键与两场景 20 轮基线运行未跑（需进游戏 `/radar_bench units`、`ships` 后填）
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W3；用户 2026-10-15 定：基准命令（G6 第 0 步）归 EW-11，W3 只在其上扩展（见 EW-11 第 7 段"已定"）
- 执行：Grok 4.7 / xhigh（本机，要开竞技场维度跑局）；允许替代：无
- 准入：EW-11 已合入且它的 B2（`probe`）在本机跑通过；本机能 `reobfJar --offline` 并进单人世界；有竞技场维度；能列出至少一个带本模组搜索+跟踪雷达的 TAOV 舰船原理图键
- 审查：卡由 Fable 写、Opus 改；审卡复审 Claude Fable 5.1；代码审查 Claude Opus 5.5 / 高
- 基线：EW-11 合入后的 `integrate-20261014` 头（开工时写进第 6 段；本卡事实按 `2702135` 核过）｜分支名：`pl004-w3-bench`
- 部署：不部署；基准结果只在本机跑，CSV 与汇总入库到 `docs/ai/evidence/pl004-w3/`
- 相关技术卡：已查，无
- 不许碰：任何 AI 决策代码、武器、雷达；竞技场的玩家对战规则；EW-11 已锁死的主 CSV 表头与它的计分口径；C9 的类（`TacticalBudget`、预约表等，EW-11 规定 `bench/` 不引用）

## 1 目标与玩家可见结果
管理员用 EW-11 的 `/radar_bench run` 就能跑两个新场景：4 架攻击机对 1 艘开着雷达的静止船（`w3_sead_4v1`），2 架带鱼雷管的飞机对 1 艘慢速直航的驱逐舰（`w3_torpedo_2v1`）。每轮除了 EW-11 的主 CSV 一行，还在旁边多一份"SEAD/鱼雷指标"CSV 一行。本卡交付时附两个新场景各 20 轮的现状基线。

## 2 已证事实（`2702135`；EW-11 部分以它的卡为准，EW-11 合入后执行者再核一遍行号）
- EW-11（卡第 3 段）：场景是 jar 内 `radaraddon/bench/<id>.properties`，`BenchScenario.parse(Properties)`；生成只经 `BenchTaovSpawner`（唯一 import `com.verr1.taov` 的类），按 `AIVehicleUnit` 单位名在与 `StrikeInterceptOps.refreshPools` 相同的类别里找，**只取 AIRCRAFT**（`StrikeInterceptOps.java:474`）；SETTLE 结束时要求全部 `BvrAirGhost.isPiloted`，否则 `ABORT_NOT_PILOTED`；清场 `TaovAiBridge.release` + IFF 清零；主 CSV 29 列表头**逐字锁死**（EW-11 验收 A1），汇总 `-summary.txt`；"同一目标被几架同时追"不量。
- 舰船生成的现成路径：`arena/TaovAiBridge.spawn(ServerLevel, String fullKey, Vec3, String[] errOut)`（`:168`）从 AI 池取船位、按原理图键生成；`listLoadedKeys()`（`:129`）列可用键；`forceTeleportTo(level, id, Vec3, Quaterniond)`（`:270`）、`setShipStatic(long, boolean)`（`:312`）、`release`（`:431`）。竞技场自己的清场是先 `release` 再删（`ArenaOps.java:1186-1189`），只 `deleteShip` 会泄漏 AI 池船位。
- 辐射源索引 `guidance/RadiatingEmitterIndex.all(level)`（`:58`）：条目 `RadiatingEmitterEntry(pos, shipId, kind, rfBlock)`（`:8`）**没有 `radiating` 字段**——不辐射的条目直接移出索引（`:35-37`）；`kind` 里有 `JAMMER`（`GroundEwBlockEntity.java:115`）。数据来源是本模组雷达方块（`SearchRadarBlockEntity.java:269`、`TrackingRadarBlockEntity.java:329`）——**舰船原理图上没有本模组雷达，就不会有辐射源**。
- 射击门：`deadlystrike/DsFireGate.java` 的 `tryLittleBomb`（`:166`，打小航弹挂架或刷出 littlebomb，**无制导**）、`tryAgm`（`:189`）/`tryAgmMounted`（`:193`）→ 私有 `tryAgm(..., allowVirtual)`（`:197` 起，两处成功分支：挂架 `fireSlot` 成功、`spawnAgm` 成功），发的是 **AGM（kind 7/8/9/18/19）**，不是反辐射弹。现有 AI **没有任何发射 kind 15 反辐射弹的路径**；`AiHeliAgm.java:178` 等还有绕开 `DsFireGate` 的发射。
- `TacticalBudget` 没有读取方法（`ai/TacticalBudget.java:12-31`），本卡不量战术层耗时。

## 3 设计（定死）
**A. 舰船目标（扩 EW-11 的 `bench/` 包，只加不改既有行为）**
- 场景键新增（每队可选）：`<side>.ships=<原理图键>*<数量>`（`;` 分隔多种）。有 `ships` 的队可以没有 `units`；两者都有也行。`BenchScenario.parse` 解析，键名错、数量 ≤0 抛 `IllegalArgumentException`（消息写键名）。
- `BenchTaovSpawner` 新增舰船路径：`TaovAiBridge.spawn(level, key, pos, err)` 生成 → `forceTeleportTo` 摆航向 → `IffRegistry.set` → `static` 时 `setShipStatic(id,true)`；记录 id 进本轮名单，清场照 EW-11 走 `release` + IFF 清零（**不直接 `deleteShip`**）。失败或 100 tick 内没加载 → `ABORT_SPAWN`。
- 新键 `<side>.requirePiloted=true|false`（默认 `true`，与 EW-11 现行为一致）：舰船队设 `false`，SETTLE 时不要求 `isPiloted`。
- 新键 `<side>.requireRadiating=true|false`（默认 `false`）：为真时，SETTLE 结束前这队船上至少有一个非 `JAMMER` 的辐射源，否则本轮 `ABORT_NO_RADAR`（说明选的原理图没装本模组雷达）。`endReason` 枚举加 `ABORT_NO_RADAR`（主 CSV 的 `endReason` 列取值扩充，表头不变）。
- 新子命令 `/radar_bench ships`（权限 2）：列出 `TaovAiBridge.listLoadedKeys()`，供用户挑舰船键。

**B. SEAD/鱼雷指标（单独一份 CSV，不动 EW-11 主表头）**
- 文件：与主 CSV 同目录、同名加后缀 `-w3.csv`；每轮一行，与主 CSV 用 `scenario, round, seed` 对齐。列（顺序固定）：
  ```
  scenario,round,seed,shotsAgmGate,shotsLittleBombGate,targetRadiatingSamples,targetSilentWindows,targetLostTick,firstHitTick
  ```
- `shotsAgmGate` / `shotsLittleBombGate`：在 `DsFireGate` 私有 `tryAgm(...)` 的两个成功分支、`tryLittleBomb` 的两个成功出口各加**一行**计数调用（`bench/BenchShotCounter.inc(...)`，非基准期间什么都不做）。**只加计数，其余行不变**；这是 EW-11 定为只读的 `deadlystrike/`，本卡在此申请只加这四行。列名照实反映它数的是什么——不是反辐射弹、不是 PGM。反辐射、PGM、鱼雷的发射数等 W2/W6 的新射击门落地后再加列（本卡不加）。
- `targetRadiatingSamples`：FIGHT 期间**每 20 拍**采样一次，`RadiatingEmitterIndex.all(level)` 里 `shipId` 属于目标队、`kind≠JAMMER` 的条目数 > 0 记 1；本列是采样计数（乘 20 约等于辐射拍数）。`targetSilentWindows`：相邻两次采样从"有"变"无"的次数。
- `targetLostTick` / `firstHitTick`：从 EW-11 `BenchTally` 已收的损失与伤害事件里取（目标队第一次损失、第一次受伤的 FIGHT 内拍数），没有记 `-1`。
- 汇总：在 EW-11 的 `-summary.txt` 末尾追加这几列的 n、均值、标准差（用 EW-11 的 `BenchStats`）。

**C. 两个场景文件（入库，单位名与原理图键开工时由用户从 `units` / `ships` 选定后写进文件和第 6 段）**
- `w3_sead_4v1.properties`：蓝队 4 架带 AGM 的攻击机单位（`units=`），红队 1 艘带本模组搜索+跟踪雷达的船（`ships=`、`static=true`、`requirePiloted=false`、`requireRadiating=true`），距离约 6 km，`durationTicks=6000`。
- `w3_torpedo_2v1.properties`：蓝队 2 架带鱼雷管的飞机单位，红队 1 艘驱逐舰（`ships=`、`static=false`、`requirePiloted=false`）。W2 合入前飞机不会空投鱼雷，基线就是"0 发"。
- EW-11 的场景 1 不在本卡跑（归 EW-11）。

**明确不做**：不改 AI；不做图形界面；不量战术层耗时、不量"同一目标几架同时追"；不加反辐射 / PGM / 鱼雷发射计数（等 W2/W6）；不保证物理可复现（每场景 ≥ 20 轮）。

## 4 验收（不许删改）
1. `tools/ai/test_bench.py` 增用例（编译真实 `BenchScenario` 等 EW-11 的纯类和本卡新纯类 `BenchW3Csv`、`BenchRadiatingWindow`）：
   - 带 `ships` / `requirePiloted` / `requireRadiating` 的场景能解析；`ships` 数量 0、键名不合法分别抛异常且消息含键名；不写新键时解析结果与 EW-11 原场景完全一致（EW-11 原有用例全部照旧通过）。
   - `BenchRadiatingWindow`：给定采样序列 `1,1,0,0,1,0` → 采样计数 3、静默窗口 2；JAMMER 条目不计。
   - `-w3.csv` 表头与第 3 段 B 逐字相等，每行列数等于表头列数。
   - **演示**：把 JAMMER 也计入 → 对应用例失败；把静默窗口改成数"无"的拍数 → 对应用例失败。
2. `git diff` 证明：EW-11 主 CSV 表头未变；`DsFireGate` 只多四行计数调用；`ai/`、`arena/`（除读 `TaovAiBridge` 外）、`strike/` 无改动；`bench/` 不引用 C9 类。
3. 游戏内：`/radar_bench ships` 列出键；`/radar_bench run w3_sead_4v1 3 7` 跑完 3 轮：主 CSV 3 行、`-w3.csv` 3 行、汇总追加了新列；`status` 显示轮次；`stop` 中止并清场；跑完竞技场维度无残留本轮生成的船（截图或命令输出）。选了没有本模组雷达的原理图时，该轮为 `ABORT_NO_RADAR`。
4. 两个新场景各 20 轮：主 CSV、`-w3.csv`、汇总路径贴第 6 段，并复制到 `docs/ai/evidence/pl004-w3/`；写明 jar SHA256 与提交号。`w3_sead_4v1` 的 `targetSilentWindows` 现状应为 0 或接近 0（现在的 AI 不会压制、雷达也还不会躲），这是基线不是失败。
5. `compileJava --offline`；`python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1 输出与两段演示失败；验收 3 截图/日志路径；验收 4 两张汇总
- [ ] 清场只动本轮生成的船（按记录的 id），走 `release`
- [ ] 采样每 20 拍一次，不每拍扫全表
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）
- 单位名 / 原理图键：未填（两个场景文件里四个值为 `unset`，不填 `run` 直接拒绝）。
- 现状基线（两个场景 summary）：未跑。
- 2026-10-16 Opus（用户授权代做，未进游戏）：基线 `6f2fb0c`，分支 `pl004-w3-bench`：`fad627c` 修整合线编译断点（N0 删了 `IffRegistry.set`，EW-11 `BenchTaovSpawner:62/66`、`BenchRunner:305` 仍调用；改 `setTransient`，只写内存，合 EW-11 原意）；`89c0fb3` W3 本体。合入 `5dacb7b`。
- 新纯类 `BenchShipSpec`、`BenchW3Csv`、`BenchRadiatingWindow`、`BenchShotCounter`、`BenchShotKind`；扩 `BenchSideSpec`/`BenchCraftPose`（保留旧构造）、`BenchScenario`（`ships`/`requirePiloted`/`requireRadiating`）、`BenchSpawnPlan`（无 `ships` 时随机序列与 EW-11 相同）、`BenchEndReason.ABORT_NO_RADAR`、`BenchTally`、`BenchWriter`、`BenchRunner`/`BenchTaovSpawner`/`BenchCommands`（`ships` 子命令、`run <scenario> [rounds] [seedBase]`——EW-11 未实现，本卡补）。`DsFireGate` 四处计数 `:181/:186/:220/:229`（小航弹最后出口改为 `BenchShotCounter.pass(..., spawnLittleBomb(...))`，返回值透传）。
- 验收 1：`test_bench.py` 全过（EW-11 原 21 条不改；主表头 29 列与 `-w3.csv` 9 列逐字相等）；两演示（JAMMER 计入、静默窗口数"无"）均失败。验收 2：`ai/`、`arena/`、`strike/`、`combat/` diff 空；`BenchCsv` 未动；只有 `BenchTaovSpawner` 引 `com.verr1`；`bench/` 不引 C9。
- 键名按 EW-11 落地：`stayStatic`（卡写 `static`）、`fightTicks`（卡写 `durationTicks`）、汇总 `_SUMMARY.txt`；W3 指标以 `w3.*` 追加在汇总末尾。
- 风险：6 km 布阵下操作者站中点时雷达船距玩家约 3 km，若船上雷达方块不 tick，每轮会 `ABORT_NO_RADAR`（EW-11 B2 probe 会先暴露）。
- 还要做（游戏内）：`/radar_bench units`、`ships` → 填 `w3_sead_4v1`（`blue.units=<带 AGM 攻击机>*4`、`red.ships=<带本模组搜索+跟踪雷达的舰船键>*1`）、`w3_torpedo_2v1`（`blue.units=<带鱼雷管飞机>*2`、`red.ships=<驱逐舰键>*1`）→ 重建部署 → 验收 3（`run w3_sead_4v1 3 7`）→ 验收 4 各 20 轮入 `docs/ai/evidence/pl004-w3/`。

## 7 风险与未知
- 三包里 TAOV 原理图键不一定一致，也不一定有装本模组雷达的舰船原理图；没有就由用户在本机建一个并存成原理图，键名写第 6 段。
- 竞技场维度的区块加载与 AI 船物理唤醒会让前几拍 MSPT 异常；EW-11 已规定 SETTLE 期间的拍不计。
- 鱼雷场景在 W2 合入前只能跑出"0 发鱼雷"的基线；反辐射 / PGM / 鱼雷发射数要等 W2/W6 的新射击门再加列。
- `DsFireGate` 的计数钩子是对 EW-11"`deadlystrike/` 只读"的唯一例外，审查时逐行核。
- `w3_torpedo_2v1` 的红队驱逐舰 `static=false` 后由 TAOV AI 自己开，"慢速直航"不能保证；基线按它实际走法记，不为此改 AI。（Fable 复审 10-16）

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：驳回，按"依赖 EW-11"重写**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。用户已定基准命令归 EW-11，第 1–3 段大部分要删改。阻断：EW-11 生成器只出 TAOV 飞机（`StrikeInterceptOps.java:474`），W3 要在 `BenchTaovSpawner` 上加舰船目标生成路径，并让"全部 piloted"按场景配置——W3 要改代码。高：删 `max_concurrent_pursuers`、`tactical_ns_p95`；`shots_*` 钩子会把 AGM 记成反辐射、小炸弹记成 PGM，改名并改钩子位置。中：辐射口径（索引无 `radiating` 字段、要滤 JAMMER）、清场用 `release`、新列如何接 EW-11 锁死的表头。

**重写 2026-10-15（v2，Opus 5.5，用户指示）**：按"依赖 EW-11"整张重写——命令、布阵、计分、主 CSV 全用 EW-11；本卡只加舰船目标（`ships=`、`requirePiloted`、`requireRadiating`、`/radar_bench ships`、`ABORT_NO_RADAR`）和一份单独的 `-w3.csv`（不动主表头）；删掉追击数、战术层耗时；发射计数改名为 `shotsAgmGate/shotsLittleBombGate` 并只在 `DsFireGate` 成功分支加四行；辐射按"非 JAMMER 条目、每 20 拍采样"计；清场走 `release`。请 Fable 复审全卡。

**复审 2026-10-16 Fable 5.1：通过，可开工（EW-11 合入后再开；第 7 段补 1 句）。** 第 2 段按 `2702135` 逐条核过：`TaovAiBridge.spawn :168`/`listLoadedKeys :129`/`release :431`、`ArenaOps :1184-1190` 先 `release` 再删、`RadiatingEmitterIndex.all :58` 且不辐射条目直接移出、`GroundEwBlockEntity:115` JAMMER、`DsFireGate.tryLittleBomb :166`/`tryAgm :189/193/197`、`StrikeInterceptOps:474` 只取 AIRCRAFT、`TacticalBudget` 只有 `allow/note`，全部属实。重写后与 EW-11 的边界干净：主表头不动、只扩 `endReason` 取值、新列进单独 `-w3.csv`、`bench/` 读 `RadiatingEmitterIndex` 不在 W4 守卫范围（守卫只查 `ai/`、`deadlystrike/` 等）；`DsFireGate` 四行计数是唯一例外且列名如实。补字：第 7 段加"红队驱逐舰由 TAOV AI 自己开，慢速直航不保证"，免得执行者为凑场景去动 AI。给执行者：EW-11 合入后第 2 段行号必须重核，`BenchTally`/`BenchStats` 以 EW-11 实际落地的类名为准。

**代码审查 2026-10-16 Opus 5.5：代码部分通过，已合 `5dacb7b`。** `DsFireGate` 逐行核：只多四处计数，`pass` 原样透传 `spawnLittleBomb` 返回值，非基准期间 `inc` 直接返回；主表头未变。`IffRegistry.set` 编译断点是 N0×EW-11 的语义冲突（文本无冲突），已修；全整合线扫"已删方法仍被调用"只此一处。验收 3、4 运行未跑。
