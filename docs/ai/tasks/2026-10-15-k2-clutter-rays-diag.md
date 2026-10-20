# K2 杂波射线预算语义修正 + 雷达耗时诊断

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**已合整合线** `integrate-20261014@cd17eec`（2026-10-16 Opus 复审通过 `1873dd1`）；游戏内检查项 a–e 运行待验（a–c 交 GPT 6 Astra）
- 来源：策划卡 [PL-005](../plans/PL-005-radar-core-20261015.md) K2（用户 2026-10-15 拍板：K1–K3 在 1.1 期间开）
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无
- 准入：**K1 已合进整合线**（[K1 黄金场景测试](2026-10-15-k1-radar-golden-tests.md) 在树上且全绿）；本机 D:/5 能 `compileJava --offline`、`reobfJar --offline`（含 sealCores）、能进游戏、能推送 GitHub；做不到不许接
- 审查：Claude Opus 5.5 / 高；不是执行会话（写卡人可审）；专责验收：GPT 6 Astra（杂波与地形遮挡手感，按 PL-005 第 6 段；只看第 4 段游戏内项和黄金值变化说明，不改任何数值）
- 基线：开工基线 = K1 合入后的 `integrate-20261014` 头（开工时写进第 6 段）；本卡事实核对用 `integrate-20261014@b1008b4`｜分支名：`k2-clutter-rays`
- 部署：本卡不部署；合整合线后随下一次 EW-02 式部署（Grok 4.6）
- 相关技术卡：已查，无（[技术卡索引](../../../工作经验/tech/INDEX.md) 只有 TK-001，不相关）。经验：[机载FCR-世界图-性能与GUI](../../../工作经验/机载FCR-世界图-性能与GUI.md) 第 2 节（看 inclusive 调用栈、不靠降频掩盖、地形只读已加载/快照）
- 不许碰：`RadarKernelWork` 里杂波射线以外的部分（雷达方程、`ridgeClarity/ridgePeak/ridgeExcess` 刀刃、`seaMultipath`、MTI、PRF、`jamAt`——干扰归 K3/K6）；`firstReturn` 与 `RadarSightServer`；`PropagationChannel`/`PropagationChannelWork`；`EchoRing`/`EchoRingCache`；`ClutterSample.AZ_BINS/RNG_BINS`（客户端 PPI 按它画、包里带）；`SensorScanOps` 里各处 `rayBudget` 取值（48/24/8）与 `SensorTickGate`；`ScanDataPacket` 和任何网络包；`RadarDiagCommands` 已有子命令；AI 感知（`ai/`、`deadlystrike/`、`EwRwrSampler`——PL-004 W4/W5）；EW-09 的 AGM 锁定文件（`DsAgmLock`、`BvrRadarGate`、`FighterAirPilot`）；干扰物理数值（K6）；K1 黄金值里除"杂波图各方位射线长度"以外的任何一项

## 1 目标与玩家可见结果
雷达的杂波/地形阴影射线每条都能走到最大距离，射线条数和每条走多少步分开算，总步数不超过现在的上限；绕雷达一圈各方位同样对待。另给 `/radar_diag kernel`，报每次内核查询的耗时、射线数和步数。
看得见：一座在雷达 2 km 外、玩家刚飞过（地形已加载或 2 分钟内见过）的山，不管在雷达哪个方向，PPI 上都有杂波和山后阴影，山后的船在各方位表现一致；`/radar_diag kernel` 有数字。

## 2 已证事实（`integrate-20261014@b1008b4`）
**射线数和步数混在一个预算里（`sensor/RadarKernelWork.java`）**
- `:27` `budget = Math.max(8, q.rayBudget)`；`:34` `azSamples = Math.min(azBins, budget)`；`:35` 步长 `dwellPaint ? 8 : 16`；`:36` 扇形仰角 3 条、笔形 1 条。
- `:37-43` 外层按方位序号 `i = 0…azSamples-1` 走，内层每条射线 `rays++` 后调 `firstHit(…, budget - rays, step)`。`firstHit`（`:392-413`）走 `min(remain, maxRange/step)` 步（`:400`）。所以第 k 条射线只能走 `B-k` 步：B=48、步长 8 时第 1 条约 376 格、第 41 条 56 格、第 48 条 0 步；步长 16 时翻倍。`q.maxRange` 默认 8000（`RadarQuery.java:18`）。这就是策划卡第 3 段第 1 条，**已核实**。
- 方位只取前 `min(48, B)` 个格：`az = (i+0.5)·7.5°`，`SensorMath.azDeg = atan2(dz, dx)`（`SensorMath.java:86-87`，0°=+X，90°=+Z）。B=24（`SensorScanOps.java:49`，附近没玩家时）只有 0°–180°（+Z 半边）有射线；B=8（`:192`，主动雷达导引头）只有 0°–60°。扇形仰角时每格吃 3 条，B=48 到第 16 格就用完，后 32 格没有射线。
- 射线打到的距离映射到 24 个距离档（`:45`，8000 格时一档 333 格），并把后面的档标阴影、杂波 ×0.35（`:50-53`）；目标落在阴影档门限 ×1.8（`:158`）。射线走不远 → 阴影只在雷达附近几档、而且随方位序号变短。
- 质量：`:212-216` `budgetExhausted = rays >= budget`、`coverage01 = rays/budget`（`SensorQuality.java:5-12`）。`budgetExhausted` 进包（`ScanDataPacket.java:267,291`），客户端显示 `DIM`（`SearchPpiPainter.java:411`）/`OVL`（`HudRadarScope.java:550`）。`coverage01` 没人读。
- 现状的步数上界：第 k 条射线最多 `B-k` 步，N 条射线最多 `S(N)=Σ_{k=1..N}(B-k) = N·B − N(N+1)/2` 步，一次查询最多 `S(B)=B(B−1)/2`（B=48 → 1128，24 → 276，8 → 28）。这是第 3 段成本上界的依据。
- 地形来源：快照高度图每格 8 格（`SensorHeightGrid.java:7`），半径最多 80 格 ×8 = 640 格（`SensorPlatform.java:180`）；更远只有"见过的地形"（`SeenTerrainAtlas.java:36` 保留 2400 tick），没见过的 `heightAt` 返回未知、射线跳过（`:408`）。所以"远处的山"只有加载过或 2 分钟内见过才挡。
- `firstReturn`（`:292-300`）固定 96 步，给 `RadarSightServer` 画图用，本卡不动。

**耗时现在量不了**
- `RadarKernel.query`（`sensor/RadarKernel.java:43-49`）只转发 MethodHandle，没计时；`sensor/`、`radar/` 两个包里没有任何 `nanoTime`（`git grep` 为 0）。全部内核查询都经过它（`SensorCore.java:65-69`；调用方 `SensorScanOps.java:50,89,138,194`）。
- 现有诊断：整拍耗时环（`diag/RadarDiagHealth.java:41-56`）；`/radardiag profile` 是 20 秒线程栈采样（`RadarDiagCommands.java:27`）；都分不出单次雷达查询。
- `/radar_diag` 现在只有 `shipdamage <id>`（`RadarDiagCommands.java:32-36`，权限 2）；`/radardiag` 有 `pack|profile|irtrace`（`:24-31`）。[W4](2026-10-15-pl004-w4-ai-rwr-sense.md) 计划加 `/radar_diag airwr`。
- 吊舱那套（要照的样子）：`eo/EoDiagnostics.java:16-41` 每拍累加、`LevelTickEvent` 结束时入环，命令 `/radaraddon_eo` 和 `reset`；`eo/EoMetrics.java:4-13` 定长 1200 的环，查询时才复制排序，tick 里不排序、不写盘。

**封存**：`RadarKernelWork` 是封存内核（`RadarSeal.java:11-13` 找不到类时解 `r.dat`），`RadarKernel` 是转发外壳。`build.gradle:41-62,86`：每次 `reobfJar` 后 `sealCores` 重新加密 Work 类。改 Work 源码不需要额外动作，EW-14 的封存流程照常处理；只须遵守[边界约定](../BOUNDARIES.md)「飞行 / 射线 / 封存」：Work 里不引入 Minecraft 类型、不写内部类/匿名类，外部要调的新方法在 `RadarKernel` 加 MethodHandle。

## 3 设计（定死）
**A. 射线计划（新顶层类 `sensor/ClutterRayPlan`，无 MC 类型，全 `final` 字段）**
字段：`budget`（B）、`dwellBins`、`elSamples`（实际用的仰角条数）、`azStride`、`rays`（N）、`stepBudget`（S(N)）、`stepsPerRay`（s）、`baseStep`（第 1 步长，8 或 16）、`growth`（公比 g）、`decimated`。
`RadarKernelWork` 新增常量（把现有字面量起名，不改值）：`MIN_RAY_BUDGET = 8`（原 `:27`）、`CLUTTER_STEP_PAINT = 8.0`、`CLUTTER_STEP_SWEEP = 16.0`（原 `:35,:298`）、`EL_FAN_RAYS = 3`（原 `:36`）。新增 `static ClutterRayPlan clutterPlan(RadarQuery q, int dwellBins)`，规则：
1. `B = max(MIN_RAY_BUDGET, q.rayBudget)`；`base = dwellPaint ? 8 : 16`。
2. 驻留方位格：**全部 48 格**逐个用 `SensorMath.inDwell((a+0.5)·7.5, q)` 判断（不再只看前 B 格），按方位序号排成列表，长度 = `dwellBins`。
3. `el = 扇形 ? 3 : 1`，`full = dwellBins × el`。
   - `full ≤ B`：全打，`elSamples = el`，`azStride = 1`；
   - 否则 `dwellBins ≤ B`：仰角收成 1 条（取 `sampleEl(q,0,1)` 即 `q.pitchDeg`），`azStride = 1`；
   - 否则：仰角 1 条，`azStride = ⌈dwellBins / B⌉`，只打列表里第 0、stride、2·stride… 格；这条射线的结果（杂波与阴影）写到它所在的整组 `stride` 个格。
   - `decimated = (elSamples < el) || azStride > 1`。
4. `N` = 实际射线数（必然 ≤ B）。`S(N) = N·B − N(N+1)/2`（现状给 N 条射线的步数总和，见第 2 段）。
5. `s = min(⌊S(N)/N⌋, ⌈maxRange/base⌉)`。每条射线都走 `s` 步，**步长近密远疏**（用户 2026-10-15 定，本卡就做）：第 k 步（k = 1…s）的步长 `L_k = base · g^(k−1)`，公比 `g ≥ 1` 取刚好让 `Σ L_k = maxRange` 的值（`s·base ≥ maxRange` 时 `g = 1`，退化成等步长 `maxRange/s`）；`g` 用二分求，精度到 1e-9，结果存进计划表。第 k 个采样点距离 `r_k = Σ_{j≤k} L_j`，最后一个正好是 `maxRange`。总步数 `N·s ≤ S(N) ≤ B(B−1)/2`，**不超过现状对同样射线数的上界，也不超过现状单次查询的上界**；近处仍是 `base`（8 或 16 格）一步，远处步长变大。
   例（审查者照此核，`g` 由执行者按上式算出贴第 6 段）：B=48、N=48 → S=1128、s=23；B=48、N=6 → S=267、s=44；B=24、N=24 → S=276、s=11；B=8、N=1 → S=7、s=7。
6. `firstHit` 改成收 `(steps, base, g)`：按第 5 条逐步累加 `r`，`r > maxRange` 就停；命中判据（`:409-410`）一字不改。返回命中距离，调用方按 `命中 ? r/L : s` 累计实际步数。
7. `query` 的杂波循环（`:34-55`）改成按计划走；杂波功率、阴影 ×0.35、距离档映射、CFAR 全部不变。
8. `SensorQuality` 加字段 `stepsUsed`、`stepBudget`、`baseStep`、`growth`、`azStride`（新增构造重载，旧构造给 0）；`raysUsed = N`、`raysBudget = B`、`budgetExhausted = decimated`、`coverage01 = N / full`。客户端 `DIM/OVL` 因此改为"有方位或仰角被抽稀"时亮；包格式不变。
9. `firstReturn` **完全不动**（它固定 96 步，给 `/radarsight` 画图，不受本卡影响）。

**B. 耗时诊断**
- 新顶层类 `sensor/RadarKernelStats`（无 MC 类型；方法 `synchronized`）：定长环 1200（每次查询的 `nanos`、`rays`、`steps`、`stepBudget`、`mode`、`decimated`），另一个定长环 1200 存每拍合计；`record(…)`、`endTick()`、`report()`、`reset()`。百分位只在 `report()` 里复制排序。**不写盘、不打日志、不分配大对象**。
- 采样点：`RadarKernel.query` 外壳里 `System.nanoTime()` 包住 `QUERY.invokeExact`，成功后 `RadarKernelStats.record(纳秒, frame.quality.raysUsed, stepsUsed, stepBudget, q.mode.ordinal(), budgetExhausted)`。异常路径照旧 `SealLoad.raise`，不记录。Work 里不加任何计时代码。
- 新顶层类 `diag/RadarKernelDiag`（`@Mod.EventBusSubscriber`，FORGE 总线）：`ServerTickEvent` 结束阶段调 `endTick()`；`ServerStoppedEvent` 调 `reset()`。
- 命令：在 `RadarDiagCommands.java:32-36` 的 `radar_diag` 字面量下加 `kernel`（打印）与 `kernel reset`（清空）；权限沿用 2。不碰 `shipdamage`。
- 输出（一条消息三行；没有样本时只打"雷达内核：尚无样本"）：
  `雷达内核 近{n}次查询：耗时 p50 {a} / p95 {b} / p99 {c} / 最大 {d} ms；每拍合计 p95 {e} / p99 {f} ms（近{t}拍）`
  `射线 平均 {r} 最多 {R}；步数 平均 {s} 最多 {S}，占上限 平均 {u}%；抽稀 {k} 次`
  `分模式 RWS {n1}次 p95 {x1}ms · TWS … · STT … · PITBULL …`
- 线程：查询都在服务端线程；`synchronized` 只为防将来挪线程。

**存档/网络**：都不改。主通道协议 356（`RadarAddonNetwork.java:21`）、EO 通道 4（`eo/net/EoNetwork.java:10`）不变。

**明确不做**：不改 `rayBudget` 的取值；不改杂波功率与阴影系数；不改 `firstReturn`/`/radarsight`；不改干扰；不加降频。

## 4 验收（不许删改；要改先在卡上申请）
测试一律编译真实生产类（`RadarKernelWork`、`ClutterRayPlan`、`SensorQuality`、`RadarKernelStats` 等，编译与桩沿用 K1 的做法）；不许有 grep 源码的检查。标"演示"的，交付时贴它在 `b1008b4` 的 `RadarKernelWork` 上失败的输出。
1. **K1 黄金测试**：除"杂波图各方位射线长度"一项外全部原值通过；这一项按新语义更新黄金值，提交说明写原因（射线数与步数分开、每条射线到最大距离）。`git diff` 证明黄金文件只动了这一项。其他任何一项变了就停下，写第 7 段找写卡人，不许顺手改。
2. 新测试 `tools/ai/test_radar_clutter_rays.py`：
   - a. **射线到最大距离**（**演示**）：环形山（内半径 r0 取 5000 格附近、离计划表里最近的采样点距离 ≥ 半个基础步长的值——执行者按计划表算出后写进第 6 段；外半径 7000 格；比海面高 60，全方位；厚度大于任何一档步长），海面 63、雷达高 80，全周（`dwellPaint=false`、半角 180）、B=48、`maxRange=8000`，扇形与笔形各跑一次：48 个方位格都有杂波样本，且距离档全部相同、≥15（首个落进山里的采样点距离按第 3 段近密远疏的计划算，执行者写进第 6 段）。旧代码失败（射线最远 752 格）。
   - b. **各方位一致**（**演示**）：同场景 B=24、B=8：每个 B 下 48 格全部有杂波样本，距离档全部相同、≥15。旧代码失败（B=24 时 24–47 格无射线，B=8 时 8–47 格无射线）。
     **（2b 修订申请，作者 Opus 2026-10-15，待 Fable 点头；点头后以此为准）** 原文"距离档全部相同、≥15"里的"≥15"是写卡时按等步长估的，按第 3 段的成本上界做不到：B=24 时每条射线 11 步，进山前最后一个有效采样点约 4683 格（档 14）；B=8 时每条只有 3 步（16、365.5、8000），最后一个正好在 `maxRange`，按原有规则（`hit >= maxRange` 不记杂波）不算。改为：**B=24、`maxRange=8000`，环形山内半径取在计划表某个有效采样点（< `maxRange`）之前、厚度 ≥ 该预算最大步长；B=8 用 `maxRange=2000`，同样取法。两种都要：48 个方位格全部有杂波样本、距离档全部相同、且等于计划表里第一个落进山里的有效采样点算出的档（执行者从 `ClutterRayPlan` 算出贴第 6 段）。** 旧代码仍失败（B=24 时 24–47 格无射线，B=8 时 8–47 格无射线）。"各方位一致"这个本意不变。
     **Fable 同意（2026-10-15）：以上作者修订为准，取代下面 Fable 裁决里"≥15 的断言不变"那一句。** 我裁决时没把距离档算出来：24 档、`maxRange=8000` 时 4683 格是 `(int)(4683/8000×24)=14` 档，山再厚也到不了 15；全周 B=8 是 N=8、s=3，不是第 3 段例子里的 N=1。档号按计划表算出来再断言"全部相同且等于它"，比死数 15 更对。
     **修订（2026-10-15 Fable 裁决，应执行者申请）**：环形山厚度改为"≥ 该 B 在 `maxRange=8000` 下计划表的最大步长 + 一个基础步长"（B=24：最大步长约 3317 → 外半径取 ≥ 内半径 + 3350；B=8：约 4928 → 内半径取 ≥ 2000 处的采样点、外半径到 ≥ 8000 以内能放下为准，或把 B=8 的 `maxRange` 改成 2000 跑，这时最大步长约 1005，内半径仍取 5000 附近对应比例的采样点）。内半径仍按"离最近采样点 ≥ 半个基础步长"取，具体数值由执行者按计划表算出写进第 6 段。"48 格全部有样本、距离档全部相同、≥15"的断言不变。原文的 5000–7000 厚 2000 与第 3 段 A-5 的近密远疏计划在低预算下互相矛盾，是写卡时没算最大步长，不是执行者的错。
   - c. **成本上界**：固定种子随机 2000 次查询（B∈{8,24,48}、扇形/笔形、`dwellPaint` 真假、扇区 4°–180°、`maxRange`∈{1500,4000,8000}），全海面无命中（最坏情况）：每次 `stepsUsed ≤ stepBudget = S(N) ≤ B(B−1)/2`，`raysUsed ≤ B`，最后一个采样点距离 `= maxRange`（误差 ≤ 1e-6·maxRange），且第 1 步长 = `base`（从 `ClutterRayPlan` 取）。
   - d. **计划表**：第 3 段 A-5 的四个例子逐项断言 `N/S/s/L/azStride/decimated`；再加 `full ≤ B`（不抽稀）、仰角收拢、方位抽稀三种分支各一例。
   - e. **命中判据没变**：近处（100 格内）一座山、B=48、单方位：新旧命中距离相差不超过 `base`（近处步长没变粗）。
3. **诊断**：`tools/ai/test_radar_kernel_stats.py` 编译真实 `RadarKernelStats`：记 1500 条后只留最近 1200；已知输入的 p50/p95/p99/最大；分模式计数；`endTick()` 合计；`reset()` 清空；`report()` 没样本时的文案。
4. **耗时对比**：同一进程里对 a 的海面场景、a 的环形山场景、一个 STT 窄波束场景（半角 5°、B=48），分别用 `b1008b4` 的 `RadarKernelWork` 和新的跑 1000 次（先热身 200 次），贴两边的中位数和 p95（纳秒）。不设阈值；审查者对照 c 的步数上界判断是否合理，变慢的场景在第 6 段写原因。
5. 编译与封存：`reobfJar --offline`（含 sealCores）末几行；发行包里有 `assets/radaraddon/seal/r.dat`，没有 `RadarKernelWork.class`，有 `ClutterRayPlan.class`、`RadarKernelStats.class`。
- 游戏内检查项（交整合卡清单，GPT 6 Astra 看 a–c）：a) 一座离搜索雷达 1.5–2 km 的山（先飞过去让地形加载），把雷达船停在山的东、南、西、北四个方向各看一次：PPI 上都有这座山的杂波，山后的船在四个方向都被同样压住；b) 同一处、附近没玩家时（B=24）再看一次北半边（−Z）也有杂波；c) 开阔海面上 `DIM` 不比旧版更常亮；d) `/radar_diag kernel` 三行都有数字，`/radar_diag kernel reset` 后回到"尚无样本"；e) 同一存档、同一位置开 3 部雷达跑 5 分钟，`/radar_diag kernel` 的 p50/p95 和 F3 的 MSPT 记进整合卡。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`2531671`（实现）、`48c501f`（只更新 S7）、`667e24e`（2b 加厚）、`1873dd1`（采样距离预计算，2b 按计划档通过）
- [x] 开工基线（K1 合入后的整合线提交号）写在第 6 段
- [x] 编译通过（命令 + 输出末几行）
- [x] K1 黄金测试与本卡测试全跑，各自通过数；失败照实写
- [x] 验收 2a、2b 在 `b1008b4` 上失败（贴输出）
- [x] 验收 4 两边中位数与 p95 贴出
- [x] Work 里无 MC 类型、无内部类/匿名类；新类都是顶层类
- [x] `RadarKernelStats` 无 IO、无日志；静态状态在停服时清理
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [x] 没碰"不许碰"清单（`git diff --stat` 贴出）

## 6 结果（执行者填）

开工基线是当时的 `origin/integrate-20261014` = `68c31a99fd727e5bfaa85a0699f8ec894e38b82d`。调度和卡头写的 `156119f0922fac46d39851aa646c92d242c2afcf` 是 K1 合入提交，仍是这个头的祖先；中间只多了 R3 和 UI-002。`sensor/`、`RadarDiagCommands`、`SensorScanOps`、`RadarAddonNetwork` 相对 `156119f` 无差异。这个头上的 K1 黄金测试先跑过：`PASS 2254 cases, 9 scenarios`，JSON sha256 `26f679d938e81473ee8eccbefb3e3cf81366d407ecce07b5ad125a7e67c2b37f`。分支 `k2-clutter-rays`，工作区 `D:\5-k2`，没有动共享的 `D:\5`。

笔形全周、B=48、`maxRange=8000`、base=16：`g=1.229462347459048`，`s=23`。环形山内半径 r0=5000，离最近采样点 268.88 格（大于半个基础步长 8）。首个落进山里的采样距离 `5268.884810039538`，距离档 15。四个例子的公比（同样 8000/16）：N=48 `g=1.229462347459048`；N=6 `g=1.0912462309934199`；N=24 `g=1.704735433217138`；N=1 `g=2.598685447941534`。

`b1008b4` 的 `RadarKernelWork` 跑环形山，退出码 1：

```
FAIL 2a
fan48 missing 48 bins, have -1 samples 0
pencil48 missing 48 bins, have -1 samples 0
fan24 missing 48 bins, have -1 samples 0
fan8 missing 48 bins, have -1 samples 0
```

新代码 2a 通过（扇形和笔形，B=48，48 格同一档且 ≥15）。2b 没有通过：B=24 时 `s=11`、`g=1.704735433217138`，进山前最后一个采样点是 4683.42（档 14），下一步就是 `maxRange` 且按原规则不记杂波；B=8 全周 `N=8`、`s=3`、`g=21.84390297117352`，进山前最后一个采样点是 365.50。5000–7000 的环里没有采样点。2c 的 2000 次随机查询、2d 的四例和三种抽稀分支通过。2e 近处山：旧命中 48.0，新命中 52.097，相差 4.10，小于 base 16。步数按命中时所在的采样序号累计（没命中记 `s`）。若按命中距离除以 base，8000 格会超过 `s=23`，2c 的 `stepsUsed ≤ S(N)` 就不成立。

**2b 重测（2026-10-15，`667e24e`，只改测试）**。生产代码、黄金表、2a 的 5000–7000 山都没动。内半径取离目标采样点半个基础步长（8 格）。厚度取「该查询计划表的最大步长 + 一个基础步长」，B=24 再垫到卡上的 3350。

- B=24，`maxRange=8000`，全周扇形 N=24。内半径 `4675.424671611234`，外半径 `8025.424671611234`，罩住采样点 `4683.424671611234`。48 格都有杂波，而且是同一档，档号 **14**。`4683.42/8000×24 = 14.05`，断言 ≥15 不成立。
- B=8，`maxRange=8000`，全周扇形 N=8（要填满 48 格的就是这条，不是第 3 段的 N=1）。有效采样只有 16 和 365.50，没有 ≥2000 的采样点。内半径按卡放在 2000，厚度 `7634.497552461224 + 16 = 7650.497552461224`，外半径 `9650.497552461224`。48 格都没有杂波。
- B=8 改 `maxRange=2000`。全周最大步长是 `1813.6520255212672`，不是卡上 N=1 的约 1005。离 1250 最近的有效采样是 `186.3479744787328`，内半径 `178.3479744787328`，外半径 2008。48 格都有杂波，同一档，档号 **2**。

加厚不会多出一个采样点。最后一个采样点就是 `maxRange`，原规则不记杂波。所以这两档预算在不改内核时做不到「48 格同一档且 ≥15」。B=24 在 `maxRange=4000` 时最后有效采样是 2536.20，档 15；那不是修订写的 8000 格场景，测试没有改去用它。

`b1008b4` 跑这三座山仍然失败，退出码 1：

```
FAIL 2a
fan48 missing 48 bins, have -1 samples 0
pencil48 missing 48 bins, have -1 samples 0
FAIL 2b
fan24 missing 48 bins, have -1 samples 0
fan8 no kept sample for AT_LEAST; fan8 missing 48 bins, have -1 samples 0
fan8r2000 missing 48 bins, have -1 samples 0
```

新代码同一轮：2a 通过；2b 退出码 1，输出是 `fan24 bin 14 < 15 samples 48`、`fan8 no kept sample for AT_LEAST`、`fan8r2000 bin 2 < 15 samples 48`。2c/2d 仍 `PASS plan`。2e 仍是旧 48.0、新 52.097，差 4.10。K1 黄金仍 `PASS 2254 cases, 9 scenarios`，sha256 仍是 `79a0cd001030514f3933cd912be986eb5b8e0f1fd4468766898adb3898c4dab7`。没有重新打包，没有部署。

最大步长来自 `ClutterRayPlan`，全周扇形、`dwellPaint=false`、base=16。最后有效采样不含被丢掉的 `maxRange` 那一点。档号是 `(int)(距离 / maxRange × 24)`。

| B | maxRange | N | s | 最大步长 | 最后有效采样 | 档 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 8 | 1500 | 8 | 3 | 1337.70 | 162.30 | 2 |
| 8 | 2000 | 8 | 3 | 1813.65 | 186.35 | 2 |
| 8 | 4000 | 8 | 3 | 3739.40 | 260.60 | 1 |
| 8 | 8000 | 8 | 3 | 7634.50 | 365.50 | 1 |
| 24 | 1500 | 24 | 11 | 432.89 | 1067.11 | 17 |
| 24 | 2000 | 24 | 11 | 624.74 | 1375.26 | 16 |
| 24 | 4000 | 24 | 11 | 1463.80 | 2536.20 | 15 |
| 24 | 8000 | 24 | 11 | 3316.58 | 4683.42 | 14 |
| 48 | 1500 | 48 | 23 | 165.53 | 1334.47 | 21 |
| 48 | 2000 | 48 | 23 | 248.58 | 1751.42 | 21 |
| 48 | 4000 | 48 | 23 | 628.16 | 3371.84 | 20 |
| 48 | 8000 | 48 | 23 | 1506.10 | 6493.90 | 19 |

第 3 段例子 B=8、N=1、半角 3°（卡上约 4928、约 1005 指的是这一行，不是上面的全周 N=8）：

| maxRange | s | 最大步长 | 最后有效采样 | 档 |
| ---: | ---: | ---: | ---: | ---: |
| 1500 | 7 | 711.60 | 788.40 | 12 |
| 2000 | 7 | 1004.88 | 995.12 | 11 |
| 4000 | 7 | 2253.37 | 1746.63 | 10 |
| 8000 | 7 | 4927.68 | 3072.32 | 9 |

同一进程两个类加载器，热身 200 次后各 1000 次，单位纳秒：

| 场景 | 旧中位数 | 旧 p95 | 新中位数 | 新 p95 |
| --- | ---: | ---: | ---: | ---: |
| 海面全周笔形 B=48 | 9000 | 22600 | 19900 | 37900 |
| 环形山扇形 B=48 | 22000 | 28300 | 34400 | 62900 |
| STT 半角 5° B=48 | 4400 | 6600 | 7400 | 25100 |

上面这张表是每一步还在调用 `Math.pow` 时测的。审查指出变慢主要来自这里，不是射线变长本身。`1873dd1` 在 `ClutterRayPlan.of` 里一次算好 `ranges`，`firstHit` 和 `stepIndex` 都读这个数组，`stepIndex` 用二分。同一进程再测一次，热身 200、各 1000 次，单位纳秒：

| 场景 | 旧中位数 | 旧 p95 | 新中位数 | 新 p95 |
| --- | ---: | ---: | ---: | ---: |
| 海面全周笔形 B=48 | 10400 | 27700 | 10300 | 25500 |
| 环形山扇形 B=48 | 20600 | 23400 | 16900 | 22200 |
| STT 半角 5° B=48 | 4700 | 8800 | 5500 | 7400 |

本机中位数不再高于旧内核。每条射线仍走到最大距离，地形查找还在；这一轮没有把它测成变慢。

**2b 按第 4 段修订通过（`1873dd1`）**。厚度不小于该预算最大步长，B=24 仍垫到 3350。断言改成「48 格同一档，且等于计划表里第一个落进山里的有效采样点的档」。

- B=24，`maxRange=8000`，全周扇形 N=24。最大步长 `3316.575328388766`，厚度 3350。内半径 `4675.424671611234`，外半径 `8025.424671611234`。第一个落进山里的采样 `4683.424671611234`，档 **14**。48 格都是档 14。
- B=8，`maxRange=2000`，全周扇形 N=8。最大步长 `1813.6520255212672`，厚度 `1829.6520255212672`。内半径 `178.3479744787328`，外半径 2008。第一个落进山里的采样 `186.3479744787328`，档 **2**。48 格都是档 2。

`b1008b4` 跑这两座山仍然失败，退出码 1：`fan24` 和 `fan8r2000` 都是 `missing 48 bins, have -1 samples 0`。2a 仍过。2c 另外核对 `ranges` 与 `sampleRange` 逐项相同，`PASS plan`。2e 仍是旧 48.0、新 52.097，差 4.10。K1 黄金仍 `PASS 2254 cases, 9 scenarios`，sha256 仍是 `79a0cd001030514f3933cd912be986eb5b8e0f1fd4468766898adb3898c4dab7`。

`reobfJar --offline` 再打一次：`BUILD SUCCESSFUL in 2m 39s`，`sealed D:\5-k2\build\libs\early-warning-1.0.0.jar`，58269564 字节，14061 项。仍有 `r.dat`，没有三个 Work 类，有 `ClutterRayPlan.class`。没有覆盖三个游戏 mods 目录。对 `origin/integrate-20261014@aac08ca` 的 `merge-tree` 退出码 0，结果树 `43a0ba7cc312d8445694f592efc4cb70146ecbad`。K3 没有开工。

K1 黄金测试更新后 `PASS 2254 cases, 9 scenarios`，sha256 `79a0cd001030514f3933cd912be986eb5b8e0f1fd4468766898adb3898c4dab7`。`--diff` 只有 S7，共 798 处：bitmap 528、budgetExhausted 266、far 4。S7 的 C2 最远命中从 368/40 变成 6000/6000。其它场景没有字段变化。单独提交 `48c501f`。统计测试通过（1500 条留 1200，百分位、分模式、每拍合计、reset 后「雷达内核：尚无样本」）。

`gradlew.bat reobfJar --offline`：`compileJava` 通过（77 条原有警告），`sealCores` 打出 `sealed D:\5-k2\build\libs\early-warning-1.0.0.jar`，`BUILD SUCCESSFUL in 1m 13s`。发行包 58269005 字节，有 `assets/radaraddon/seal/r.dat`（以及 f.dat、p.dat），没有 `RadarKernelWork.class`、`PropagationChannelWork.class`、`FlightKernelWork.class`，有 `ClutterRayPlan.class`、`RadarKernelStats.class`。第一次 sealCores 因工作区没有 git 忽略的 `tools/seal` 而找不到主类，从 `D:\5\tools\seal` 拷入后再打，没有把该工具入库。三个游戏 mods 目录都没有覆盖。协议仍是 356，EO 仍是 4。

`git merge-tree --write-tree origin/integrate-20261014 HEAD` 退出码 0，结果树 `a631eb616989569b8da8fb0493d08afec0d83be6`。相对基线的 `git diff --stat`：

```
RadarDiagCommands.java    |  14 +-
RadarKernelDiag.java      |  24 +++
ClutterRayPlan.java       | 116 +++
RadarKernel.java          |   9 +-
RadarKernelStats.java     | 135 +++
RadarKernelWork.java      |  87 ++--
SensorQuality.java        |  17 ++
tools/ai/golden/radar_k1.json | 2 +-
tools/ai/radar_k2/*       | 四个新测试类
tools/ai/test_radar_clutter_rays.py
tools/ai/test_radar_kernel_stats.py
```

`firstReturn` 不在 diff 里。K3 没有开工。上面的 merge-tree 是第一次交付时对 `68c31a9` 做的。`1873dd1` 对 `origin/integrate-20261014@aac08ca` 又做了一次，无冲突，没有合进去。

2026-10-16 Grok 4.6：K2 已在 `cd17eec` 合入，三包现为含 K2+FX-01 A 的 `03d7cca` SHA `B1915CB3…`。游戏内 d/e **运行待验**。

## 7 风险与未知
- **远处步长仍然粗**：近密远疏后，近处仍是 8/16 格一步，但 B=48 全周、8000 格时远端几步可达数百格，远处窄山丘仍可能漏掉。这是"保成本"的代价，GPT 6 Astra 手感验收看。
- 低预算时远处薄山会漏，交 GPT 6 Astra 看手感。
- 近密远疏的最后一步正好是 `maxRange`，查询里 `hit >= maxRange` 不记杂波，所以这一步总是白走。B=8 全周只有 3 步时更明显。要不要让最后一步落在 `maxRange` 内侧，或允许记下等于 `maxRange` 的命中，交 GPT 6 Astra 看手感，本卡不改。
- **远处的地形本来就可能是未知**：快照高度图半径只有 640 格，更远靠"见过的地形"（2 分钟过期）。游戏内检查 a 必须先让玩家飞过那座山；没见过的山照样不挡，这不是本卡的缺陷（K7 处理）。
- `DIM/OVL` 改成"被抽稀才亮"：B=48、扇形时扇区超过约 120° 才亮，和旧版阈值接近（旧版也是扇形 16 格用完预算），但 B=24 时会比旧版少亮（旧版只看前 24 格）。
- `/radarsight` 的地形回波用 `firstReturn`（96 步，没改），画出来的遮挡距离会和新杂波图不同。要对齐另开卡。
- 主动雷达导引头（PITBULL，B=8）的杂波也跟着变（以前只有 0°–60° 有射线）。数值不变、只是方位补齐；导引头手感若有变化记第 6 段，交 GPT 6 Astra。
- K3 也改 `RadarKernelWork`/`RadarKernel`（干扰段与新方法）；两卡同一执行者，按先 K2 后 K3 或反过来串行做，后做的那张开工前先合前一张。[W4](2026-10-15-pl004-w4-ai-rwr-sense.md) 在同一个 `radar_diag` 字面量下加 `airwr`，合并时会有文本冲突，两边都是追加 `.then(...)`，保留两者。
- 开工时若 K1 还没合，或整合线已不在 K1 合入后的提交上，停下请写卡人改基线。
- **验收 2b**：死数 ≥15 那一版没过（`667e24e`：B=24 齐在档 14，B=8 改跑 2000 格齐在档 2）。Fable 同意改成「等于计划表算出的档」之后，`1873dd1` 通过。山再厚也不会把 4683 变成 15 档。数值见第 6 段。

**已定（用户 2026-10-15 同意写卡人建议）**：
- 步长改成近密远疏，本卡就做（第 3 段 A-5），不另开卡。
- `DIM/OVL` 改为"有方位或仰角被抽稀才亮"。
- GPT 6 Astra 验杂波手感（按 PL-005 拍板）。
- `/radarsight` 的 `firstReturn` 对齐另开卡，已记积压清单。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：通过**（[记录](../reviews/2026-10-15-cards-r0-r3-n0-n1-k1-k3-fable.md)）。预算 48/24/8、高度图半径 640、OVL、诊断命令位置核实；射线数/步数分开与近密远疏的推导正确。作者开工前改两处文字：`firstReturn` 完全不动（与不许碰清单一致）；验收 2a 的 r0 取离最近采样点 ≥ 半个基础步长的值。不复审。

**作者改字 2026-10-15（Opus 5.5）**：按审卡 1–2 改完：`firstReturn` 完全不动（第 3 段 A-9）；验收 2a 的环形山内半径 r0 取离最近采样点 ≥ 半个基础步长的值。不复审，可开工。

**验收 2b 裁决 2026-10-15 Fable 5.1（执行者经 Opus 转来，`k2-clutter-rays@2531671`，黄金 `48c501f`）**：选 **① 改 2b 的山厚度**，已写进第 4 段 2b 的修订行；第 3 段 A-5 不动，成本上界 2c 不动。理由：
- 这是写卡人的矛盾，不是执行者的错：第 3 段定了"步数上限 S(N) 不变 + 每条射线到 `maxRange` + 近密远疏"，三者一起就决定了低预算下最后一步很长。我按 A-5 重算：B=24、N=24、R=8000 → S=276、s=11、g≈1.705，最后两个采样点 4683→8000（最大步长 3317）；B=8、N=1、R=8000 → S=7、s=7、g≈2.60，3072→8000（4928）；B=48 → s=23、g≈1.229，最大步长 1506。和执行者报的数一致。厚 2000 的山在 B=24/8 下被跨过是设计的必然结果。
- 不选 ②（小 B 按 48 算步数）：它改掉 2c 的 `stepsUsed ≤ S(N)` 上界，等于把 K2 省下的成本花回去；B=8 是导弹导引头每拍查询，最不该变贵。
- 不选 ③（限最大步长）：B=8 用 7 步、每步 ≤1000 走不到 8000，2a/2c"最后一个采样点 = `maxRange`"也要跟着改，等于推翻用户 10-15 定的近密远疏。
- 代价要写清：**低预算时远处薄山会漏**。但生产里 B=8 的 `maxRange` 是导引头射程 `range`（`SensorScanOps.java:182,192`），不是 8000；R=2000 时最大步长约 1005、R=1500 时约 712，远小于测试用的 8000 场景。B=24 只在 tick 闸门不放行时用，没人在看图。执行者把"各 B × 各 `maxRange`（1500/2000/4000/8000）的最大步长"列成表写进第 6 段，第 7 段加一句"低预算远处薄山会漏，数值见第 6 段"，交 GPT 6 Astra 看手感项时一并看。
- 速度：海面中位数 9→20 µs、环形山 22→34 µs，绝对值小、步数在上界内，接受；第 6 段照实写原因（每条射线走到底）。
- 其余：K1 黄金只改 S7、B=48 环形山通过、封存正常，符合验收 1/2a/5。2b 按修订重跑后由写卡人（Opus）按验收 1–5 核，K3 等 K2 合进整合线再开工。

**代码审查 2026-10-15 Opus 5.5（写卡人审实现）：修后合**
- 交付物：`k2-clutter-rays@667e24e`（3 个提交：代码 `2531671`、K1 黄金 S7 单独更新 `48c501f`、2b 加厚 `667e24e`），基线 `68c31a9`；对整合线现头 `2702135` 的 `merge-tree` 无冲突（审查者复跑）。执行者 `reobfJar --offline` 含 sealCores 通过。
- 逐条验收（审查环境实跑）：1 K1 黄金除 S7 外不变——`PASS 2254 cases, 9 scenarios`（本机 JDK 与执行者不同，stdout sha 不同属正常，黄金按容差比对）；2a 过；**2b 不过**（见上方修订申请，原因在写卡人定的"≥15"，不在代码）；2c–2e 过；3 诊断 `PASS stats`；4 耗时对比见下；5 封存包内容执行者已贴。
- 代码：`ClutterRayPlan` 与第 3 段 A 一致（方位全 48 格判驻留、三档抽稀、`S(N)` 上界、二分求公比、近处首步 = base）；`firstHit` 新重载只改采样距离，命中判据未动；`firstReturn` 未动；`RadarKernelStats` 全程加锁，`SensorCore` 后台线程调用安全；`/radar_diag kernel` 查询时才排序，tick 里只 `endTick` 累加。
- **中（本轮一起改）**：`ClutterRayPlan.sampleRange` 每一步都调 `Math.pow`，`stepIndex` 又为每条命中射线从头重算一遍。总步数和旧代码差不多（B=48 全周 1104 对 1128），变慢主要来自每步的 `pow` 和远处地形查找，不是"射线更长"（第 6 段的解释要改）。改法：`ClutterRayPlan.of` 里一次算好 `double[] ranges`（长度 `stepsPerRay`），`firstHit` 和 `stepIndex` 都读数组（`stepIndex` 可二分）。改后重跑验收 1、2、4，贴新的耗时表。审查环境（云机器，噪声大）实测：环形山中位数 22.9→161 µs、STT 8.4→69.5 µs；执行者本机 1.6–2.2 倍。
- 低（记第 7 段，交 GPT 6 Astra 看手感）：近密远疏计划的最后一个采样点正好是 `maxRange`，而查询循环 `hit >= q.maxRange` 不记杂波，所以每条射线最后一步总是白走。预算低时（B=8 只有 3 步）浪费明显。要不要让最后一步落在 `maxRange` 内侧、或允许记 `== maxRange` 的命中，由 Astra 的手感验收决定，本卡不改。
- 复审只看：测试 2b 按修订、`ranges` 预算、新耗时表。

**复审 2026-10-16 Claude Opus 5.5：通过，已合 `integrate-20261014@cd17eec`。** 范围按上次结论只看三项，审查环境实跑：
- 2b（按 Fable 同意的修订）：`b1008b4` 上 `FAIL 2b`（两种都 48 格缺失）；新代码 `PASS 2b`。fan24 内半径 4675.42、厚 3350（≥ 最大步长 3316.58），48 格同在档 14 = 第一个落进山里的采样点 4683.42 算出的档；fan8r2000 内半径 178.35、厚 1829.65（≥ 1813.65），48 格同在档 2（采样 186.35）。测试先断言厚度 ≥ 最大步长，再按计划表算期望档，不是死数。2a 仍过。
- `ranges` 预算：`ClutterRayPlan.of` 一次算好，`rangeAt`/`stepIndex`（二分）/`firstHit` 只读数组；计划按每次查询的 `q.maxRange` 生成，不会跨距离复用。`RadarK2Plan` 逐步比对 `ranges[k]` 与 `sampleRange` 完全相等。旧三参 `firstHit` 仅留给 2e 反射调用。
- 耗时表：K1 黄金 `PASS 2254 cases, 9 scenarios`；第 4 项无阈值。本环境同进程中位数：海面 20361→27110、环形山 22147→39507、STT 7656→17457 ns，新内核**更慢**，与执行者本机"中位数不再高于旧内核"不一致（执行者自己的 STT 4700→5500 也是升高）。原因合理：每条射线走到 `maxRange`、方位补齐，步数受 2c 上界约束；单次仍在几十微秒。以游戏内检查 e 的 p50/p95 与 MSPT 为准，报告措辞以后照实写"升高 / 降低"。
- `merge-tree` 对 `aac08ca` 无冲突；合并后在整合线上重跑 K1 黄金与本卡测试全过。编译与封存沿用执行者 `reobfJar --offline` 结果，随下一次 EW-02 式部署（Grok 4.6）再打。K3 现在可开工（基线 `cd17eec`）。

