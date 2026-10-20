# K3 干扰一致（显示读内核）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。
> **本卡只让内核、显示、锁定读同一份"束内/烧穿"结论，不改任何干扰数值。** 主瓣/旁瓣、烧穿进内核是 K6（1.2）的事。

- 状态：**复审通过，已合 `integrate-20261014@b581de5`**（2026-10-16 Opus）；未部署；游戏内 a–g 运行待验
- 来源：策划卡 [PL-005](../plans/PL-005-radar-core-20261015.md) K3（用户 2026-10-15 拍板：K1–K3 在 1.1 期间开；先选"显示读内核"）
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无
- 准入：**K1 已合进整合线**（[K1 黄金场景测试](2026-10-15-k1-radar-golden-tests.md) 在树上且全绿）；本机 D:/5 能 `compileJava --offline`、`reobfJar --offline`（含 sealCores）、能进游戏（要两名玩家或一名玩家 + 一艘带吊舱的船）、能推送 GitHub；做不到不许接
- 审查：Claude Opus 5.5 / 高；不是执行会话（写卡人可审）；专责验收：无
- 基线：开工基线 = K1 合入后的 `integrate-20261014` 头（开工时写进第 6 段）；本卡事实核对用 `integrate-20261014@b1008b4`｜分支名：`k3-jam-consistent`
- 部署：本卡不部署；合整合线后随下一次 EW-02 式部署（Grok 4.6）
- 相关技术卡：已查，无（[技术卡索引](../../../工作经验/tech/INDEX.md) 只有 TK-001，不相关）。经验：[运行边界](../../../工作经验/lessons/runtime-boundaries.md)（新数据类型一律顶层类）
- 不许碰：干扰数值与现有方法——`JammingRegistry`、`EwJamSpot`、`EwJamEval`、`GroundEwIndex`、`AiGroundEwIndex`（含 `tryJamLock` 的触发逻辑）全部不改；`EwBurnThrough` 只许新增第 3 段 E 的一个组合方法，常量与已有方法不动；`jamAt` 的强度公式与 2.4 / 3.2 / 2.8×effect / 480 / 80 / 12° / 8.0 / 0.28 / 280 这些数；干扰机一侧 `EwPodIndex`、`ESMBlockEntity`；AI 感知与 AI 用法（`ai/`、`deadlystrike/`、`wingman/`、`EwRwrSampler`——PL-004 W4/W5）；导弹导引头（`guidance/`、`SensorScanOps.pitbullSees` 的干扰行为）；`RadarKernelWork` 的杂波射线段（K2）；EW-09 的 AGM 锁定文件（`DsAgmLock`、`BvrRadarGate`、`FighterAirPilot`）；三个雷达方块实体的开关机/辐射登记段（`setPowered`、`RadiatingEmitterIndex.upsert` 附近，W5 会动）和 IFF 写入点（N0 会动）；任何网络包与存档键

## 1 目标与玩家可见结果
同一部雷达在同一拍里，"屏上显示被干扰""内核让目标变弱""能不能锁/会不会掉锁""烧穿灯亮不亮"出自同一个判断，不再各说各话。
看得见：被吊舱压制束照着时，屏上出现 JAM，同时锁不上、已有的锁掉；不在束里就既不显示 JAM，目标也不会无故变淡；高接近率烧穿（HDN）时屏上目标照常显示、锁保持、BT 灯亮；近距高接近率的目标锁定时 BT 灯会亮（现在永远不亮）。

## 2 已证事实（`integrate-20261014@b1008b4`）
**干扰源有四种，写入方只有三种在用**
- 压制束 `VICTIMS`（`EwJamSpot`）：唯一写入方 `ew/EwPodIndex.java:225` `startVictimBeam(…, BEAM_LEN=480, BEAM_HALF_DEG=12, 2.8f×effect, ttl 30)`（常量 `:27-28`）；束心 `(x,y,z)` 是瞄准点（指定的威胁雷达或测向估计，`:223`），起点是干扰机船位（`:222`）。`startVictimJam`（`JammingRegistry.java:46`，球形）**没有调用方**，所以现存的全是束。覆盖判定 `EwJamSpot.covers`（`:44-66`）：离起点 ≤480 且在 12° 锥内（或离起点 <4 格）。
- 自卫干扰 `JAMMERS`（`JammingEntry`）：`JammingRegistry.startJamming`（`:21`）**没有调用方**（`ESMBlockEntity.startJamming()` `:263` 是另一个方法，走吊舱）。表永远空，所以 `isJamming(…)`（`:31-44`）实际等于它第一行的 `isVictimJammed(radarPos)`，`radarRange` 参数没用。
- 地面干扰罩 `GroundEwIndex`：`isAirJammed`（`:50-67`）= `AiGroundEwIndex.isJammed`（`:53`）或"离站 80–480 格（`:22-23`）、不是本船、IFF 不同"。类注释 `:18-19` 写明"不要塞进 VICTIMS，会误伤舰载搜索"。
- AI 地面致盲 `AiGroundEwIndex`：玩家锁 AI 船时触发 20 秒致盲（`:25`、`tryJamLock` `:72`）。

**内核一份（噪声云）**：`radar/SensorPlatform.java:101-115` `collectJams` 把束变成**以瞄准点为球心、半径 480 的球**（起点、锥角都丢了），罩变成功率 3.2、半径 480 的球（**没有 80 格烧穿、不分本船/IFF、不分机载/舰载**），AI 致盲不进内核。`sensor/RadarKernelWork.java:419-429` `jamAt` 累加 `power×(1−d/range)/(1+到目标水平距离×0.002)`，`:160` `snr /= 1+jamAt`。没有 HDN、没有烧穿；主动雷达导引头查询（`SensorScanOps.java:150-204`）也吃这一份。

**显示一份、锁定又一份**
- 搜索雷达：`SearchRadarBlockEntity.java:358` 只看 `isVictimJammed` → 清掉非友军、发 `jammed=true`、不跑内核（`:359-368`）；`:622` `syncStatus`、`:789` `syncToPlayer` 各自重算。客户端 `SearchPpiPainter.java:269` 按 `jammed` 藏非友军、`:402` 显示 JAM。不看 HDN、不看罩、不看 AI 致盲。
- 机载雷达显示：内核路径 `SensorScanOps.java:234-238` 每目标 `jammed = isAirJammed || isJamming`；`AirborneRadarBlockEntity.java:534-545` 只要在束内就把**所有**目标标 jammed（`:542` `|| beamEnd.inBeam`），**HDN 时也标**；客户端藏掉 jammed 的非友军（`HudRadarScope.java:386`、`AirborneHmdHud.java:462`、`AirborneScopeMarks.java:35`），显示 JAM（`AirborneFcrScreen.java:604`、`AirborneRadarScreen.java:704`）。内核失败时的旧扫描 `:486-517` 又是一套。
- 跟踪雷达显示：`jamHint`（`TrackingRadarBlockEntity.java:604`）→ `TrackingDataPacket` → `TrackingRadarScreen.java:799,855` 的 "J"。
- **BT（烧穿）灯恒灭**：`TrackingRadarBlockEntity.java:765,782,924,941` 和 `AirborneRadarBlockEntity.java:1678,1690,1877,1889` 都用 `epGst(dist, 0, false) < 0.28f`。`EwBurnThrough.epGst`（`:32-43`）在接近率 0 时最小 0.55，永远不 <0.28。`isBurnThroughActive`（`AirborneRadarBlockEntity.java:339-350`）同样写法，且没有调用方。
- 跟踪雷达锁定：`lock()`（`:976-993`）先 `tryJamLock`（`:980`），**STT 不查干扰**（注释 `:987`），TWS 查 `isJamming`（=束）。保持（`:596-609`，每拍）：`EwJamEval.at(radarPos, ZERO)` 束内非 HDN → `missCount += 3`；烧穿 = `hdn || epGst(真实距离, 真实接近率, man39) < 0.28`，只用来把跟踪角放宽到 30°（`:620`）。稳定期 100 拍（`:74`）里 `:614-618` 提前 return，掉锁判断（`:645`）跑不到。幽灵机分支 `:698-702` 用接近率 0（永远不烧穿），STT 免干扰。`:348-356` AI 致盲 → 掉锁。
- 机载雷达锁定：`lock()`（`:1039-1053`）→ `applyLock`（`:1074`）只调 `tryJamLock`，**不查干扰**；被标 jammed 的目标还在 `searchResults` 里，照样锁上。`lockHms`（`:1056`）也走 `applyLock`。保持（`:855-883`，每 5 拍，`:420`）：束内非 HDN → miss+1，满 12 掉；否则非 HDN 时 `isJamming || isAirJammed` → miss +(烧穿?1:2)，满 12 掉。`:403-407` AI 致盲 → 全部掉锁。
- HDN：`EwJamEval.at`（`:23-35`）= 罩住雷达的最强束，干扰机（`VsShipCache` 的当前位置与速度）对雷达的接近率 > `FAST_CLOSING=8.0`（`EwBurnThrough.java:13`）；所有调用方的雷达速度都传 `ZERO`。
- `/radarsight` 视图：`RadarSightServer.java:496,546,596` 雷达火花用 `isVictimJammed`/`isAirJammed`（`:547` 用 `EwPodIndex.shipIdAt` 而不是本船 id），`:503,555,603` 各自再算 HDN。

**玩家看到的不一致**（第 4 段测试按这些场景写）：
- A. 吊舱指定一部离干扰机 1000 格的雷达（超出束长 480）：屏上不显示 JAM、能锁；内核却在瞄准点 480 格球内压噪，目标变淡或消失，没有任何提示。
- B. 瞄准点附近 300 格、但不在 12° 锥里的另一部雷达：同 A。
- C. 机载雷达在己方（同 IFF）地面站罩里，或离站不到 80 格：显示无干扰，内核照样按 3.2 压噪。
- D. 舰载搜索雷达在敌方地面站罩里：显示永远不 JAM，内核压噪（与 `GroundEwIndex.java:18-19` 的意图相反）。
- E. 近距高接近率的锁定目标：锁定逻辑按真实接近率判烧穿，BT 灯永远不亮。
- F. 机载雷达在束内：屏上目标标 JAM 被藏，玩家点锁照样锁上，约 3 秒（12 次 × 5 拍）后才掉。
- G. 跟踪雷达 STT 在束内：照样锁上，屏上 "J" 加锁定动画 5 秒，稳定期一过才掉。
- H. 机载雷达在束内但 HDN：锁保持，屏上所有敌方目标却被标 JAM 藏掉——锁着却看不见。

**谁算、怎么到客户端**：全部在服务端算，客户端只收现有包里的布尔：`ScanDataPacket` 的 `jammed`、`TrackingDataPacket` 的 `jamHint/burnThrough`（`:41,:173`）、`AirborneRadarDataPacket` 的 `burnThrough`（`:27`）和每个 `AirborneRadarTarget.jammed`（`:14`）。主通道协议 356（`RadarAddonNetwork.java:21`），EO 通道 4（`eo/net/EoNetwork.java:10`）。

**本卡不统一的读者**（照旧读老规则，K6/W4 以后再说）：`ai/AiMissileTargeting.java:174,231,309,342,369`、`ai/AiGunStrafe.java:40`、`wingman/WingmanSensorTick.java:77-103`、`guidance/aam/AamSeekerLogic.java:79,100,281`、`guidance/aam/SeekerTrackError.java:47`、`ew/EwPodIndex.java:228`、`RadarSightServer.java:390-407`（画干扰机自己的束）。

**封存**：`RadarKernelWork` 是封存内核（`RadarSeal.java:11-13`），`RadarKernel` 是 MethodHandle 外壳（`:17-39`）。`build.gradle:41-62,86` 每次 `reobfJar` 后 `sealCores` 重新加密。改 Work 源码不需要额外动作，EW-14 的封存流程照常处理；遵守[边界约定](../BOUNDARIES.md)：Work 不引入 MC 类型、不写内部类/匿名类，外部调用的新方法在 `RadarKernel` 加 MethodHandle。

## 3 设计（定死）
**A. 内核输入（`sensor/` 包，无 MC 类型）**
- `SensorJamSource` 加字段与一个全参构造，旧 6 参构造保留（= `KIND_NOISE`）：`kind`（`KIND_NOISE=0` 自卫噪声 / `KIND_VICTIM=1` 压制区 / `KIND_DOME=2` 地面罩）；`ox,oy,oz,halfDeg,length`（压制区，照 `EwJamSpot` 原值）；`jammerKnown, jx,jy,jz, jvx,jvy,jvz`（压制区干扰机当前位置与速度，照 `EwJamEval.java:28-31` 取法）；`hdnClosing`（压制区，由外面传 `EwBurnThrough.FAST_CLOSING`，内核不抄常数）；`iff`、`burnRadius`（地面罩，传 `GroundEwSpot.iffCode`、`GroundEwIndex.BURN_THROUGH_M`）。原有 `shipId,x,y,z,power,range` 的取值一律不变。
- `SensorPlatform.collectJams` 改为 `public`，按上面填新字段；三类来源的 `power/range/球心` 与现在一字不差。
- `RadarQuery` 加 `jamAirPlatform`（boolean）、`jamOwnIff`（int）、`jamForcedBlind`（boolean），`copy()` 一并复制。本船豁免用现有 `ownId`。

**B. 内核结论（新顶层类 `sensor/RadarJamVerdict`，全 `final`，`NONE` 常量）**
字段只放现有代码算得出的：`inBeam`、`hdn`、`dome`、`forcedBlind`（boolean）、`strength`（float）、`jammerShipId`（long）。**没有旁瓣字段**（现有代码没有旁瓣概念，K6 加）。
`RadarKernelWork` 新增 `public static RadarJamVerdict jamVerdict(SensorJamSource[] jams, RadarQuery q)`，雷达点 R=(q.ox,q.oy,q.oz)：
- `inBeam`：任一 `KIND_VICTIM` 罩住 R，判定与 `EwJamSpot.covers` 逐行相同（锥/球两种、<4 格算罩住）。
- `hdn`：罩住 R 的 `KIND_VICTIM` 中功率最大的那个，`jammerKnown` 且接近率 `−n·(0 − jv)`（n 为 J→R 单位向量，雷达速度取 0，同 `EwBurnThrough.closing` 与现有调用）`> hdnClosing`。`jammerShipId` 取这一个。
- `dome`：`q.jamAirPlatform` 且有 `KIND_DOME` 满足 `burnRadius ≤ d ≤ range`、`shipId ≠ q.ownId`（ownId≠0 时）、`!(iff≠0 && iff==q.jamOwnIff)`，与 `GroundEwIndex.java:57-64` 同序同义。
- `forcedBlind = q.jamForcedBlind`。
- `strength`：计入噪声的源（见 C）的 `power×max(0,1−d/range)` 之和，d 为源中心到 R；只作诊断与 K6 用，不进任何显示。
- `RadarKernel` 加 MethodHandle 与 `public static RadarJamVerdict jamVerdict(SensorJamSource[], RadarQuery)`。
- `RadarFrame` 加 `public final RadarJamVerdict jam`（永不为 null）和 5 参构造；旧 4 参构造与 `empty()` 用 `NONE`。`query` 结尾用 `jamVerdict(snap.jams, q)` 填它。`SensorDisplayField.merge`（`:56`）把 `fresh.jam` 带过去。

**C. 内核噪声加覆盖门（`jamAt`，`:419-429`）**：强度公式一字不改，只决定"哪些源算数"：`KIND_NOISE` 照旧（d≤range）；`KIND_VICTIM` 只有罩住 R 才算；`KIND_DOME` 只有 B 里的 `dome` 条件对这个源成立才算。**例外**：`q.mode == PITBULL` 时全部源照旧计入（导引头不在本卡范围）。

**D. 统一读法（新顶层类 `sensor/RadarJamRules` 与顶层枚举 `sensor/JamLockState {CLEAR, BEAM, DOME, BLIND}`，无 MC 类型）**
```java
static boolean anyJam(RadarJamVerdict v)      // v.inBeam || v.dome || v.forcedBlind      → 跟踪屏 J、/radarsight 火花
static boolean suppressed(RadarJamVerdict v)  // v.forcedBlind || (v.inBeam ? !v.hdn : v.dome)
                                              //   → 搜索包 jammed、机载每目标 jammed、拒绝新锁
static JamLockState lockState(RadarJamVerdict v, boolean targetBurn)
                                              // forcedBlind→BLIND；inBeam&&!hdn→BEAM；inBeam&&hdn→CLEAR；dome→DOME；否则 CLEAR
static boolean burnLamp(RadarJamVerdict v, boolean targetBurn)
                                              // v.hdn || (targetBurn && lockState ∉ {BEAM, BLIND}) → BT 灯、跟踪角 30°/15°
```
`inBeam` 时 HDN 优先于罩（同现在机载 `:872` 的 `!beam.hdn &&`）。BT 灯只在烧穿真起作用时亮。

**E. 外层接线（服务端线程）**
- `EwBurnThrough` 新增 `static boolean lockBurn(Vec3 radarPos, Vec3 targetPos, Vec3 targetVel)` = `epGst(距离, closing(radarPos, targetPos, ZERO, targetVel), man39(targetVel)) < 0.28f`，就是 `TrackingRadarBlockEntity.java:597-600` 与 `AirborneRadarBlockEntity.java:855-858` 现在的表达式。
- `SensorScanOps`：`fillJamFields(RadarQuery q, ServerLevel sl, long own, Vec3 radarPos, boolean air, boolean blind)` 设 `jamAirPlatform=air`、`jamOwnIff = own≠0 ? IffRegistry.get(sl,own) : 0`、`jamForcedBlind = blind && AiGroundEwIndex.isJammed(sl, own, radarPos)`；`queryFrom` 里调它（air=false、blind=false），`fillAirborne` 改 air=true、blind=true，`lockSpan` 用 air=false、blind=true。`jamVerdict(ServerLevel sl, RadarQuery q)`：若内核开着且 `SensorCore.snapshot(q.dimKey).gameTime == sl.getGameTime()` 用快照的 `jams`，否则用 `collectJams(sl)`；然后 `RadarKernel.jamVerdict`。**不调用 `ingest`**（`ingest` 每拍第一个调用者决定地形采样中心，不能多出调用）。
- 三个方块实体各加瞬态字段 `lastJam`（`RadarJamVerdict`，初值 `NONE`，不进 NBT）和 getter；**该方块里所有显示与锁定判断只读 `lastJam`**。
- 搜索雷达：`:357-369` 改成 `lastJam = SensorScanOps.jamVerdict(sl, queryFrom(ctx, sl, RWS))`，`suppressed` 时走原清空分支；否则照常 `fillSearch`，内核跑完把 `lastJam` 换成 `raw.jam`（`fillSearch` 里设）。`:467`、`:622`、`:789` 发给客户端的 `jammed` 一律 = `suppressed(lastJam)`。
- 跟踪雷达：`:348-356` 改成每拍有锁时刷新 `lastJam`（用 `lockSpan` 同款查询参数），`lockState==BLIND` → `unlock()`。`:596-609`：`targetBurn = lockBurn(radarPos, aim, ship.vel())` 存进瞬态 `lastTargetBurn`；`BEAM` → `missCount += 3`（原数）；`jamHint = anyJam`；跟踪角 `burnLamp ? 30 : FOV_HALF`；`jamQ = suppressed ? 0.35 : 1`；`:621` 改判 `BEAM`。幽灵机 `:698-702`：`targetBurn=false`（同现在实际效果），`BEAM` → `missCount += 3`，**STT 不再豁免**。显示 `:765,782,924,941` 的 `burnThrough = burnLamp(lastJam, lastTargetBurn)`（幽灵机、虚拟目标为 false）。`lock()`：`tryJamLock`（`:980`，不动）之后刷新 `lastJam`，`suppressed` 就 return，**STT 与 TWS 同一规则**；删掉 `:987-993` 的 `isJamming` 分支。
- 机载雷达：`:403-407` 改成每拍刷新 `lastJam`（air=true、blind=true），`BLIND` → `unlockAll`。`performScan` 内核路径后 `lastJam = frame.jam`。显示：`toAirborne` 改收 `RadarJamVerdict`，每目标 `jammed = suppressed(lastJam)`；`:534-545` 的束内后处理删掉（已含在 `suppressed` 里）；旧扫描 `:486-517` 的 `jammed` 同样用 `suppressed(lastJam)`。保持 `:855-883`：`targetBurn = lockBurn(…)` 存瞬态 `burnByTarget`（掉锁时移除）；`BEAM` → miss+1、满 12 掉；`DOME` → miss+(targetBurn?1:2)、满 12 掉；数都不改。`lock()`（雷达锁）在 `applyLock` 的 `tryJamLock` 之后加 `suppressed(lastJam)` 就拒；`lockHms`（头瞄，不是雷达）不加。显示 `:1678,1690,1877,1889` 的 `burnThrough = burnLamp(lastJam, 主锁的 burnByTarget)`。
- `RadarSightServer`：`:496,546,596` 火花改读对应方块的 `anyJam(lastJam)`，`:503,555,603` 的 HDN 改读 `lastJam.hdn`。`:390-407` 不动。
- 内核关闭（`-Dradaraddon.sensorCore=false`）时 `jamVerdict` 走 `collectJams`，结论照样来自同一个 Work 方法。
- `isBurnThroughActive`（`:339-350`，无调用方）不动，第 7 段记一笔。

**F. 存档/网络**：不改。客户端已有的布尔字段足够，协议主通道 356、EO 通道 4 都不升。`lastJam`、`lastTargetBurn`、`burnByTarget` 只在内存。

**H. 提交顺序（定死，三个提交，每个单独跑 K1 黄金和本卡测试，审查按提交看）**
1. 内核 + `RadarJamVerdict` / `RadarJamRules` / `JamLockState` + 测试（可以单独合）；
2. 搜索雷达；
3. 跟踪雷达 + 机载雷达。
三个雷达方块实体和 W5（开关机段）、N0（IFF 段）同文件：后合的一方先合进前者再改，冲突只在本卡改动的段落内解决。

**G. 明确不做**：不改任何干扰数值；不加旁瓣；每目标烧穿不搬进内核（K6）；不改 AI、僚机、AAM 导引头、PITBULL 的干扰读法；不改干扰机一侧；不碰 `JammingRegistry` 等现有类的方法；不删 `JAMMERS` 死代码。

## 4 验收（不许删改；要改先在卡上申请）
测试一律编译真实生产类（`RadarKernelWork`、`RadarJamVerdict`、`RadarJamRules`、`JamLockState`、`SensorJamSource`、`RadarQuery`、`RadarFrame`、`SensorDisplayField`，以及做对照用的 `EwJamSpot`、`EwBurnThrough`，MC 类用桩；编译方式沿用 K1）；不许有 grep 源码的检查。标"演示"的，交付时贴它在 `b1008b4` 上失败的输出。
1. 新测试 `tools/ai/test_radar_jam_consistency.py`，场景表至少含第 2 段 A–H 加"无干扰"、"AI 致盲"、"机载在敌方罩内 300 格"、"PITBULL 在 A 的位置"。每个场景断言三处结论一致：
   - 内核：`frame.jam` 与 `jamVerdict(snap.jams, q)` 逐字段相同；**同一拍、同一输入，`fillSearch` 写回的 `lastJam` 与 `jamVerdict` 直接算的结果逐字段相同**（把"以 `raw.jam` 为准"变成被测的行为，覆盖快照同拍与现采两种来源）；经 `SensorDisplayField.merge` 后的 `jam` 仍相同；有干扰与无干扰两次查询的目标 SNR 之比 < 1 **只在** `inBeam || dome` 时出现（PITBULL 场景除外，它照旧压噪）；反过来不要求——被罩住但离源中心超过 `range` 时强度公式本来就给 0，公式不改。
   - 显示：`suppressed`（搜索/机载藏目标）、`anyJam`（J）、`burnLamp`（BT）。
   - 锁定：新锁允许 ⇔ `!suppressed`；`lockState ≠ CLEAR` ⇔ 显示藏目标。
   - 期望值：无干扰 → 全 false、SNR 比 1；A、B → `inBeam=false`、SNR 比 1、可锁；C（同 IFF / <80 格）→ `dome=false`、SNR 比 1；D（舰载在敌罩）→ `dome=false`、SNR 比 1；机载在敌罩 300 格 → `dome=true`、SNR 比 <1、拒锁、`DOME`；E（束外、目标 200 格、接近率 10、未 39）→ BT 亮、`CLEAR`；束内非 HDN（F、G）→ `suppressed`、拒锁、`BEAM`、BT 不亮；H（束内 HDN）→ 不藏、可锁、`CLEAR`、BT 亮；AI 致盲 → `BLIND`、拒锁、SNR 比 1；PITBULL 在 A 位置 → SNR 比 <1。
   - **演示**：用 `b1008b4` 的 `RadarKernelWork` 加旧 `collectJams` 的映射（束 → 瞄准点为心的球）跑 A 与 D：内核 SNR 比 <1，而 `EwJamSpot.covers` 为假 / 舰载不判罩——显示与内核不一致。用 `b1008b4` 的 `EwBurnThrough` 跑 E：显示公式 `epGst(d,0,false)<0.28` 为假，锁定公式 `epGst(d,10,false)<0.28` 为真。贴输出。
2. 对照（证明没改干扰物理）：固定种子 5000 个随机点与束，内核的束覆盖判定与真实 `EwJamSpot.covers` 完全相同；HDN 与真实 `EwBurnThrough.closing(...) > FAST_CLOSING` 相同；罩判定在 d ∈ {60, 79, 80, 81, 300, 479, 480, 481}、IFF 相同/不同/0、本船/他船 的组合上与 `GroundEwIndex.java:57-64` 的规则表相同；`lockBurn` 与原表达式相同。
3. **K1 黄金测试除 S8 外全部原值通过**。S8（干扰现状）的 SNR 比会因覆盖门生效而变（A/B 位置不再压噪），按本卡语义用 `--allow S8` 更新黄金值，**单独一个提交**，提交说明写原因；其余场景有任何变化就停下写第 7 段找写卡人。
4. 编译与封存：`reobfJar --offline`（含 sealCores）末几行；发行包里有 `r.dat`，没有 `RadarKernelWork.class`，有 `RadarJamVerdict.class`、`RadarJamRules.class`、`JamLockState.class`。
- 游戏内检查项（交整合卡清单；A 船装吊舱开压制，B 是被压的一方）：a) A 指定 B 的雷达、B 距 A 300 格且在束内：B 搜索屏 JAM、敌方点消失；B 跟踪雷达 STT 点 A 的船锁不上；B 已有的锁 5 秒内掉；B 机载雷达点锁也锁不上。b) B 距 A 1000 格（束外）再指定：B 屏不显示 JAM，A 的船照常显示、照常能锁，距离与没开干扰时一样。c) A 以高接近率冲向 B（HDN）：B 屏上 A 的船照常显示，锁保持，BT 灯亮。d) 不开干扰，B 跟踪雷达锁一条 200 格内高速冲来、没做 39 机动的船：BT 灯亮。e) B 的飞机飞进敌方地面干扰站罩（离站 100–480 格）：机载屏 JAM、锁不上；同 IFF 的站或离站 80 格内：不 JAM、目标不变淡。f) B 的舰载搜索雷达停在敌方地面站罩里：不 JAM，目标距离与站外一样。g) `/radarsight` 的雷达火花与屏上 JAM 同步。

## 5 自检（交付前逐条勾）
- [x] 已推送 `origin/k3-jam-consistent`：`3f7ae3019a3823353c84e8c70f0e52e632b068ab`、`ae549122d6307a5d632df414eab4cf06040c9bc7`、`682a946355987b344d11e076f2df247fcb6e99b0`、返修 `e67a80e399534500522330a5bcc32e9d1a35fdb9`
- [x] 开工基线写在第 6 段
- [x] 编译通过（命令 + 输出末几行在第 6 段）
- [x] K1 黄金 PASS 2254；本卡测试 PASS。第 2 个提交后没有单独再跑黄金（内核公式没改）。失败：无
- [x] 验收 1 的 `b1008b4` 演示已贴在第 6 段
- [ ] `git grep` 没有完全消失。三个方块实体和 `RadarSightServer` 496–603 里，那些显示/锁定调用已经不在。`tryJamLock` 还在跟踪 `lock`（`:987`）和机载 `applyLock`（`:1073`）；机载 `forceLockId`（`:2004`）原有的那处没动。`toAirborne(RadarFrame, Vec3, RadarJamVerdict)` 里没有那些调用。同名旧重载（`SensorScanOps.java:265,269`）仍有 `GroundEwIndex.isAirJammed` 和 `JammingRegistry.isJamming`，因为 `WingmanSensorTick` 还在调它，第 3 段 G 不许改僚机文件。`fillJamFields`（`:312`）仍调 `AiGroundEwIndex.isJammed`，这是第 3 段 E 规定的致盲入口。`RadarSightServer:407` 的 `EwJamEval.at` 在 `:390-407`，按卡不动。机载 `isBurnThroughActive`（`:347`）仍是 `epGst(d, 0, man39)`，不是 `epGst(…, 0, false)`，按卡不删。所以这一条不能勾成“`toAirborne` 里完全没有”
- [x] `RadarKernelWork` 无 `net.minecraft`、无内部类/匿名类（只有顶层类）；`RadarJamVerdict` / `RadarJamRules` / `JamLockState` 都是顶层类；`RadarKernel` 的 MethodHandle 在第 1 个提交
- [x] 本卡没有新增吞异常。`lastJam`、`lastTargetBurn`、`burnByTarget` 只是瞬态字段，三个方块实体的 `saveAdditional` / `load` 没有写它们
- [x] 协议主通道、EO 通道、存档键、注册 ID 未改（diff 没碰到这些文件）
- [x] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 退出码 0，写出树 `f52ea3bd2a00d0d098656142d2f8167228768515`，无冲突
- [x] 没碰不许碰清单。`git diff --stat cd17eec...HEAD` 见第 6 段

## 6 结果（执行者填）

开工基线：`integrate-20261014` `cd17eecf9e7120c478edef6d6d67bcc294ba9f50`（K2 已合入）。改代码前 K1 黄金已是 PASS 2254，sha256 `79a0cd001030514f3933cd912be986eb5b8e0f1fd4468766898adb3898c4dab7`。

三个提交都在 `k3-jam-consistent`，已推送，未合整合线：

1. `3f7ae3019a3823353c84e8c70f0e52e632b068ab` 内核、结论类、规则、测试
2. `ae549122d6307a5d632df414eab4cf06040c9bc7` 搜索雷达
3. `682a946355987b344d11e076f2df247fcb6e99b0` 跟踪雷达、机载雷达、瞄准镜

没有 S8 提交。现有黄金场景仍走 6 参构造（`KIND_NOISE`），`toT * 0.002` 仍只出现一次。第 3 个提交前再跑黄金，哈希不变。

编译（`D:\5-k3`，`JAVA_TOOL_OPTIONS=-Xmx1024m`，未部署）：

- `compileJava --offline`：`BUILD SUCCESSFUL in 46s`
- `reobfJar --offline`（含 `sealCores`）：`sealed D:\5-k3\build\libs\early-warning-1.0.0.jar`，`BUILD SUCCESSFUL in 1m 25s`

包内有 `assets/radaraddon/seal/r.dat`、`f.dat`、`p.dat`（不在 jar 根上）。没有 `RadarKernelWork.class`、`PropagationChannelWork.class`、`FlightKernelWork.class`。有 `RadarJamVerdict.class`、`RadarJamRules.class`、`JamLockState.class`，`ClutterRayPlan.class` 仍在。没有把 jar 拷进三个整合包。

本卡测试（第 3 个提交的工作树，`tools/ai/test_radar_jam_consistency.py`）通过。输出：

```
snr band y=70.0 r=750.0 clean=8.069047 jammed=4.1168604
none inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=false clean=8.069047 jammed=8.069047 ratio=1
A inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=false clean=8.069047 jammed=8.069047 ratio=1
A covers=false
B inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=false clean=8.069047 jammed=8.069047 ratio=1
B covers=false
C-iff inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=false clean=8.069047 jammed=8.069047 ratio=1
C-near inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=false clean=8.069047 jammed=8.069047 ratio=1
D inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=false clean=8.069047 jammed=8.069047 ratio=1
D ship dome=false while aircraft index=true
air300 inBeam=false hdn=false dome=true blind=false state=DOME suppressed=true anyJam=true burn=false clean=8.069047 jammed=5.8172197 ratio<1
E lockBurn=true displayFormula=false
E inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=true clean=8.069047 jammed=8.069047 ratio=1
F inBeam=true hdn=false dome=false blind=false state=BEAM suppressed=true anyJam=true burn=false clean=8.069047 jammed=4.1168604 ratio<1
G inBeam=true hdn=false dome=false blind=false state=BEAM suppressed=true anyJam=true burn=false clean=8.069047 jammed=4.1168604 ratio<1
H inBeam=true hdn=true dome=false blind=false state=CLEAR suppressed=false anyJam=true burn=true clean=8.069047 jammed=4.1168604 ratio<1
blind inBeam=false hdn=false dome=false blind=true state=BLIND suppressed=true anyJam=true burn=false clean=8.069047 jammed=8.069047 ratio=1
pitbullA inBeam=false hdn=false dome=false blind=false state=CLEAR suppressed=false anyJam=false burn=false clean=8.069047 jammed=4.1168604 ratio<1
pastRange inBeam=true hdn=false dome=false blind=false state=BEAM suppressed=true anyJam=true burn=false clean=8.069047 jammed=8.069047 ratio=1
covers 5000 match
hdn 200 match strongest-power
dome table 48 match GroundEwIndex
lockBurn 300 match epGst expression
merge keeps jam
same-tick snapshot ignores live collect
stale snapshot uses collectJams inBeam=true jammer=7
fillSearch lastJam == jamVerdict inBeam=true suppressed=true
tracking air=false blind=true; toAirborne follows suppressed
PASS k3 jam
OLD A clean=8.069047 jammed=4.1168604 ratio<1
OLD D clean=8.069047 jammed=5.8172197 ratio<1
PASS old jam demo
```

K1 黄金：`PASS 2254 cases, 9 scenarios, compile 1.671 s, run 6.286 s`，sha256 与基线相同。状态：编译通过；黄金和本卡测试已跑；游戏内 a–g **运行待验**。`AGENTS_DEV_ENV.md` 写明 userdev `runServer` 因 VS mixin 的 SRG 名起不来。没有复制实例进游戏，没有编造耗时或截图。本卡没有做内核耗时对比。

`git diff --stat cd17eec...HEAD`：19 个文件，+1568 / −124。动的是三个雷达方块实体、`EwBurnThrough.lockBurn`、`RadarSightServer` 火花和 HDN、`SensorPlatform.collectJams`、`SensorScanOps`、内核结论与规则、本卡测试。没有改 `JammingRegistry`、`EwJamSpot`、`EwJamEval`、`GroundEwIndex`、`AiGroundEwIndex`、干扰机、AI、僚机、导引头、包字段或杂波 `ranges`。

审查返修（2026-10-16，第 8 段中-1、中-2）：`e67a80e399534500522330a5bcc32e9d1a35fdb9`，已推 `k3-jam-consistent`。未合整合线，未部署。

- 中-1：`performScan` 在 `addEoContacts` 之前调用 `SensorScanOps.ensureSuppressedContact`。`suppressed(lastJam)` 且结果里没有 `jammed` 目标时，补 `AirborneRadarTarget(0, radarPos+120000, 距离 120000, jammed)`。HDN 不是 suppressed，不补。已有 jammed 目标时不补第二个。
- 中-2：`unlock()` 把 `lastJam` 清成 `NONE`、`lastTargetBurn` 清成 false。`lock()` 因 suppressed 被拒时先把 `lastJam` 清回 `NONE` 再 return。
- 原有断言没改。新断言：空列表加束内非 HDN 结论后恰有一个 id 0、距离 120000、jammed 的目标；HDN 空列表不加；已有 jammed 目标不加第二个。输出多一行 `suppressed empty scan keeps one jammed contact`，仍是 `PASS k3 jam` 和 `PASS old jam demo`。
- `compileJava --offline`：`BUILD SUCCESSFUL in 1m 2s`。K1 黄金仍 `PASS 2254`，sha256 `79a0cd001030514f3933cd912be986eb5b8e0f1fd4468766898adb3898c4dab7`。游戏内 a–g 仍是运行待验。

## 7 风险与未知
- **玩家能感到的行为变化**（都是"显示读内核"的直接结果，写卡人建议接受，待用户确认）：STT 在束内不再能先锁上（原注释"v3.5 STT 不受干扰"作废）；机载雷达在束内不再能锁住标了 JAM 的目标；HDN 时机载屏不再藏目标；BT 灯开始会亮；舰载雷达在敌方地面站罩里不再被内核压噪；吊舱指定束长外的雷达不再在瞄准点附近压噪；跟踪雷达在束内时跟踪角按 15° 算质量（以前按 30°，反正都在掉锁）。
- **导引头仍走旧噪声**：PITBULL 查询照旧按"瞄准点为心的球"压噪，与雷达屏不一致。按范围留给 K6 或导引头卡（GPT 6 Astra）。AI 选目标、僚机、AAM 导引头、AI 机炮也还读老规则（第 2 段列表）。
- **每目标烧穿仍在外层算**：`lockBurn` 每次锁定更新算一次，显示读锁定存下的值；进内核是 K6。
- **一拍内的时间差**：搜索雷达先用 `collectJams` 判干扰、再由内核用快照里的 `jams` 出 `raw.jam`；若同一拍里干扰机先后变了，两者可能差一拍，以 `raw.jam` 为准写回 `lastJam`。
- **死代码**：`JAMMERS`/`startJamming`、`startVictimJam`、`isBurnThroughActive` 都没有调用方，本卡不删，留给整理卡。
- 同文件的其他卡：K2 也改 `RadarKernelWork`/`RadarKernel`（杂波段），同一执行者串行做，后做的先合前一张；W5 会改三个雷达方块实体的开关机与辐射登记段，N0 会改 IFF 写入点——都与本卡的段落不重叠，合并时按段落解；W4 读 `EwJamEval.at`，本卡不改它。
- `EwJamEval.at` 的雷达速度一直传 0，本卡照抄（HDN 只看干扰机速度）；是否该用雷达平台速度交 K6。
- 开工时若 K1 还没合，或整合线已不在 K1 合入后的提交上，停下请写卡人改基线。
**已定（用户 2026-10-15 同意写卡人建议）**：
- 接受"显示读内核"带来的全部行为变化：跟踪雷达在束内不再能先锁上；机载雷达不再能锁住标了 JAM 的目标；HDN 时机载屏不再藏目标；BT 灯会亮；舰载雷达不再被地面站罩压噪；吊舱束长外的雷达不再在瞄准点附近被压噪。实测清单写明这些是一致性修正，不是回归。
- 范围不扩大：主动雷达导引头、AI 选目标、僚机、AAM 导引头、AI 机炮仍按旧规则，留给 K6 或导引头卡。
- 每目标烧穿留在外层（`EwBurnThrough`），进内核留给 K6。

交付时补记（2026-10-16，不是改设计）：

- `isBurnThroughActive` 留下。它没有调用方，公式仍是 `epGst(d, 0, man39)`。
- `SensorCore.snapshot()` 在没人发布过时给出 `gameTime == 0` 的空快照。世界也停在第 0 拍时，`jamVerdict` 会把这份空快照当成同拍，不再 `collectJams`。按卡上的相等判断原样留下。
- `fillAirborne` 按卡把 `air=true`、`blind=true` 写进查询。僚机扫描也调用 `fillAirborne`，所以僚机的内核查询会带上罩和致盲；僚机画面上的 `jammed` 仍走旧的 `toAirborne` 重载。僚机文件没有改。
- `lockState` 补了卡上的 `targetBurn` 参数。判定树不读它，烧穿灯走 `burnLamp`。
- 搜索雷达未绑定天线或被淹没时把 `lastJam` 清成 `NONE`，避免后面的状态包沿用上一拍。卡点名的是三处 `jammed`，这是为了那三处不读到旧结论。
- 游戏内 a–g 运行待验。清单里的行为变化（STT 不再先锁上、机载不再锁住标了 JAM 的目标、HDN 不再藏点、BT 灯会亮、舰载搜索不被敌方地面罩压噪、束长外不再在瞄准点附近压噪）是一致性修正，进游戏后按这个口径看，不要当成回归。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：修后开工**（[记录](../reviews/2026-10-15-cards-r0-r3-n0-n1-k1-k3-fable.md)）。束常量、无调用方的两条、球化、搜索雷达只看束、STT 免干扰、BT 灯恒灭全部核实；设计是 K3 要的东西。中：改十几处方块实体逻辑单次提交审不动，拆成固定顺序三提交（内核+规则+测试 / 搜索 / 跟踪+机载），执行档是否升一档由用户定；中：同拍快照与现采两种来源，加"同拍同输入 lastJam 与 jamVerdict 一致"的验收；低：K1 的 S8 干扰场景黄金值会变，第 4 段第 3 条改成"除 S8 外原值通过，S8 按本卡更新"。改完我看第 3、4 段。

**作者修 2026-10-15（Opus 5.5）**：按审卡 1–3 改：第 3 段加 H（三个提交、顺序固定、每个单独跑测试）；验收 1 加同拍一致性；验收 3 改为 S8 按本卡语义单独提交更新黄金值。执行档不升（仍 Grok 4.7，靠三提交控制审查粒度；用户要升再改）。卡头审查文字已是"写卡人可审"。请 Fable 看第 3、4 段。

**返修复审 2026-10-15 Fable 5.1：通过，可开工**。三提交顺序、同拍一致性验收、S8 黄金更新口径都已落实；执行档不升由写卡人定，接受。代码审查按提交看。

**代码审查 2026-10-16 Claude Opus 5.5 / 高：修后合。** 对象 `k3-jam-consistent@682a946`（三提交 `3f7ae30`/`ae54912`/`682a946`），基线 `cd17eec` 核对无误（`git merge-base`）。
1. **交付物**：三提交已推送，与第 5 段一致；自检未勾那条（grep 未清零）理由成立：剩下的调用在僚机旧重载、`fillJamFields` 致盲入口、`:390-407`、`isBurnThroughActive`，都是卡上点名不动的。
2. **逐条验收**：1 完成（场景 A–H + 无干扰/AI 致盲/机载敌罩 300/PITBULL 全在，`fillSearch` 写回与直算逐字段相同，快照同拍与现采两种来源都测了；`b1008b4` 演示 OLD A/D 压噪）；2 完成（5000 束、200 HDN、48 罩表、300 `lockBurn` 全匹配）；3 完成（黄金 PASS 2254、哈希不变；S8 没变是因为黄金场景走 6 参构造即 `KIND_NOISE`，覆盖门对它不生效，与卡预期"S8 会变"不同但解释成立，不需要 S8 提交）；4 按 Grok 报告完成（本机无 Forge，未复验 jar）。游戏 a–g 运行待验。
3. **反查测试**：编译的是真实 `sensor/*`、`SensorScanOps`、`SensorPlatform`、`GroundEwIndex`、`EwJamSpot`、`EwBurnThrough`，MC/注册表边缘与方块实体用桩，无 grep 冒充。本机实跑：`test_radar_jam_consistency.py` PASS k3 jam + PASS old jam demo；K1 黄金 PASS 2254；K2 两个测试过。我自做反证：把 `counts()` 的 `KIND_VICTIM` 改回"中心球"→ `FAIL A … jammed=4.1168604`、`FAIL B … jammed=6.039061`。
4. **逐行对照**：`victimCovers` 与 `EwJamSpot.covers` 逐行相同（过期由 `allVictimSpots` 先滤）；HDN 符号 = `EwBurnThrough.closing(J,R,jv,0)`；最强束取 `>` 先到先得，迭代序同 `covering()`；罩条件与 `GroundEwIndex.java:57-64` 同序同义；PITBULL 仍按旧球；`lockBurn` 即原表达式。
5. **问题**（两处中都源自写卡人第 3 段 E 的写法，不算执行者偏离）：
   - **中-1 机载束内空天无 JAM 雪花。** 被删的 `:534-545` 后处理在"束内且没有被藏目标"时会塞一个 `jammed=true` 的假目标（`+120000`），因为客户端雪花只在"任一目标 jammed"时画（`AirbornePpiPainter.java:198-206`、`:408-416`）。现在束内（非 HDN）但扇区里没有目标 → 屏上无雪花、无 JAM，玩家看不出被压制。改：`performScan` 末尾（原位置，`addEoContacts` 之前）`suppressed(lastJam)` 且 `searchResults` 里没有 `jammed` 的目标时，照原样补那个假目标（id 0、`radarPos.add(120000,0,0)`、`jammed=true`、非友军）；HDN 不补（与 H 一致）。
   - **中-2 跟踪雷达未锁定时 `lastJam` 过期。** `lastJam` 只在有锁的 tick 和 `lock()` 里刷新，`unlock()` 清了 `jamHint` 却没清 `lastJam`/`lastTargetBurn`；`lock()` 因干扰被拒时又把"压制"写进 `lastJam` 后直接返回。`/radarsight` 火花读 `anyJam(tr.getLastJam())`（`RadarSightServer.java:595`）→ 未锁定时火花停在最后一次结论（干扰结束后仍亮，或一直不亮），与屏上 J（已清）不同步，违反游戏项 g。改：未锁定时 `lastJam` 恒为 `NONE`——`unlock()` 清 `lastJam=NONE`、`lastTargetBurn=false`；`lock()` 被拒时也清回 `NONE` 再 return。
   - 低（不阻塞，记录）：跟踪雷达有锁时每 tick `refreshJam` 两次（`:350` 与 `:594`），可复用；机载每 tick 重建 `ScanContext`+查询算一次结论，成本小，K6 再收；僚机走 `fillAirborne` 后内核噪声也吃覆盖门（第 6 段已披露，属第 3 段 C 的直接结果，接受）。
6. **试合并**：对 `integrate-20261014@03d7cca`（已含 FX-01 A）`merge-tree` 无冲突；整合线新增全在 `destruction/`，与本卡无交集。在合并后的树上重跑：PASS k3 jam、PASS old jam demo、K1 黄金 PASS 2254。
**结论：修后合**。执行者 Grok 4.7 在 `k3-jam-consistent` 上加一个提交修中-1、中-2（不改测试已有断言；中-1 可在测试里给 `toAirborne`/后处理加一条"束内空天仍有 jammed 目标"的断言，做不到就在游戏项 a 里补一句看雪花），`compileJava --offline` 通过后贴第 6 段；我复审该提交，过了即合整合线。

**复审 2026-10-16 Claude Opus 5.5：通过，已合整合线。** 返修 `e67a80e` 只改中-1、中-2：`SensorScanOps.ensureSuppressedContact` 在 `addEoContacts` 前补假目标，HDN 不补、已有 jammed 不重复；跟踪 `unlock()` 清 `lastJam/lastTargetBurn`，`lock()` 被拒清回 `NONE`。新断言三条直接调生产方法；原断言未动。执行者 `compileJava --offline` 通过、K1 黄金哈希不变。合并 `integrate-20261014@b581de5`（`--no-ff`，基于 `74355ba`），合后树本机重跑：PASS k3 jam、PASS old jam demo、K1 黄金 PASS 2254、K2 clutter/stats PASS、`test_weapon_destruction.py` PASS 3186。下一次部署（Grok 4.6）要含本合并并做游戏项 a–g；行为变化按第 7 段"已定"口径看，不当回归。
