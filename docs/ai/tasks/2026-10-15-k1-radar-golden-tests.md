# K1 雷达内核黄金场景测试（录现状）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**已合整合线** `integrate-20261014@156119f`（2026-10-15 Opus 代码审查通过）
- 来源：策划卡 [PL-005](../plans/PL-005-radar-core-20261015.md) K1（拍板：K1 先录现状，K2 等 K1 完成）
- 执行：Claude Sonnet 5.5 / 高；允许替代：无
- 准入：执行者能推送 GitHub、能用 JDK 17 跑 `tools/ai` 测试（`javac --release 17`）；做不到不许接
- 审查：Claude Opus 5.5 / 高；不是执行会话（写卡人可审）；专责验收：GPT 6 Astra，只核场景选点有没有覆盖物理上的关键点，不定数值
- 基线：`integrate-20261014@b1008b4`｜分支名：`k1-radar-golden`
- 部署：不部署（只加测试，不构建游戏 jar）
- 相关技术卡：已查，无。经验索引里只有「机载FCR-世界图-性能与GUI」，讲的是 tick 和界面，和内核方程无关
- 不许碰：所有生产代码（`src/` 一行都不许改，包括 `sensor/`、`radar/`、`seal/`、`build.gradle`）；`SealLoad` 的密钥（不读、不打印、不写进任何文件）；EW-14 的封存工具。发现 bug 只记在第 6 段，不修

## 1 目标与玩家可见结果
K2（杂波射线）、K3（干扰一致）、K4（统一散射体，1.2）都要改雷达内核。现在 `tools/ai` 里没有一个测试会编译雷达方程或传播模型（PL-005 第 2 段），常数改了没人知道，也说不清哪里变了。K1 先把**当前**内核在一组固定场景下的输出录成黄金表；以后谁改坏了，对应场景马上失败；谁是有意改的，要在卡上批准后才能更新黄金表，提交里写明原因。
录的是"现状"，不是"正确"。录到的怪处只记下来，不修。玩家看不到任何变化。

## 2 已证事实（`integrate-20261014@b1008b4`）
**能不能直接编译、要不要钥匙**
- `RadarKernel`、`PropagationChannel` 是转发外壳：静态初始化时用 `MethodHandles.lookup().findStatic(WORK, …)` 找 Work 类的方法（`RadarKernel.java:17-39,148-154`，`PropagationChannel.java:17-36,145`）。`WORK` 来自 `RadarSeal.WORK` / `PropSeal.WORK`。
- `RadarSeal.load` / `PropSeal.load` 先 `Class.forName("…RadarKernelWork" / "…PropagationChannelWork")`（`RadarSeal.java:20`、`PropSeal.java:20`），找不到才 `SealLoad.open("/assets/radaraddon/seal/r.dat" | "p.dat")` 解密（`:23`）。仓库里没有 `r.dat`/`p.dat`，它们由构建时的 `sealCores` 生成（`build.gradle:41,86`）。所以测试只要把 Work 源码一起编进 classpath，`forName` 就能找到，**用不到钥匙**。写卡时用临时探针在基线上验证过：`RadarSeal.WORK == RadarKernelWork.class`、`PropSeal.WORK == PropagationChannelWork.class`，classpath 上找不到 `r.dat`。
- `seal/SealLoad.java` 只用 JDK（`javax.crypto`），外壳的 `catch` 调 `SealLoad.raise`，所以要一起编译；密钥字段在 `SealLoad.java:10`，测试不碰它。
- **`sensor/` 整个包都不 import Minecraft、Forge、VS**（逐个文件查过 import，也查过有没有写全名的引用）；只有 4 个文件 import `seal.SealLoad`。写卡时用 `javac --release 17` 把 `sensor/*.java` + `seal/SealLoad.java` 一起编译，通过（只有 1 条 `@Deprecated` 警告）。**不需要任何 MC 桩**；"桩世界"就是手工搭的 `SensorHeightGrid` / `SensorSnapshot`。
- `SensorCore` 的静态块会起一个守护线程（`SensorCore.java:17-33`）。测试直接调 `RadarKernel.query(snap, q)`，这也是 `SensorCore.query` 内部的调用（`SensorCore.java:65-68`），所以测试不碰 `SensorCore`。
- 参照写法：`tools/ai/test_munition_kernel.py`（`--jdk` 参数、编译真实 `FlightKernelWork` + `FlightSeal` + `SealLoad`，在临时目录里编译运行）。

**入口（都是 public static，经外壳调用）**
| 用途 | 外壳签名 | Work 实现 |
|---|---|---|
| 整次查询 | `RadarKernel.query(SensorSnapshot, RadarQuery) → RadarFrame` | `RadarKernelWork.java:25-218` |
| 刀刃 | `ridgeExcess / ridgeClarity(snap, q, tx, ty, tz)`、`ridgePeak(...) → float[4]` | `:337,226,306`；菲涅尔 `PropagationChannelWork.fresnel` `:80-93` |
| 海多径 | `multipathNullRange(q, tgtH)`、`seaMultipath(snap, q, R, tx, ty, tz, elDeg)` | `:242-250,256-290` |
| PRF | `unambRange(prfHz)` | `:233-236` |
| 雨/雾/雷电 | `PropagationChannel.rainMul(snap,q,R)`、`fogMul(...)`、`lightningThreshMul(snap,q)` | `PropagationChannelWork.java:19-49` |
| MTI | `PropagationChannel.mtiMul(snap, q, vx,vy,vz, dx,dy,dz, lookDownCell)` | `:143-173` |
| 杂波功率 | `PropagationChannel.clutterPower(snap, q, hitR, elDeg, lookDown)` | `:108-140` |

**方程和各项（`RadarKernelWork.query`）**
- SNR = `K_EQ(4.0e10,:12) × peakPower × gain² × λ² × σ / R⁴`（`:143-144`），再乘仰角增益、海多径、雨、雾、波导、跳跃（`:145-150`）。门限 = `detectSnr × 雷电系数`，杂波格 ×(1+3.2·杂波)、阴影 ×1.8（`:156-158`）；再乘 MTI（`:159`）、除以 (1+干扰)（`:160`）、CFAR（`:161-162`）。
- PRF 折叠：`rUnamb = C_HALF(3.0e6,:14)/PRF`；`rUnamb>80 且 R>rUnamb` 时报距 `R % rUnamb`，不足 12 改成 `max(16, 0.12·rUnamb)`，SNR ×0.48（`:164-177`）。
- Pd = `1 − exp(−clamp(SNR/门限, 0, 8))`；`pass = 友军 或 (SNR≥门限 且 unit01(worldSeed, worldTick, id) < Pd)`；不过门限且 Pd<0.10 的目标整个不出现（`:179-182`）。`unit01` 是纯整数哈希（`SensorMath.java:98-106`），**没有随机数**，种子和拍号固定，结果就固定。
- 输出 `RadarSpan.peakPower = clamp(SNR, 0, 64)`（`:195`），超过 64 会饱和；`snr01 = clamp(SNR/(4·门限), 0.05, 1)`（`:192`）。
- 散射体：船体朝向向量（`bowX/bowZ`）非零时先查静态全局表 `EchoRingCache.sigma`（`:97-100`；表在 `EchoRingCache.java:9`），没有回波圈就走面（`:112-138`），每个面单独算一次刀刃清晰度（`:121`）。16/17 参数的 `SensorBody` 构造器里朝向向量是 0（`SensorBody.java:189-190`），不查回波圈；不传面时用 `SensorAabbFaces.box` 六个面（`SensorBody.java:208`）。
- 干扰：`jamAt` 是私有方法，`n += power × (1 − d雷达/range) / (1 + d目标·0.002)`（`:419-429`），只能通过 `query` 观察。

**杂波射线（PL-005 第 3 段第 1 条，已核）**
- 方位格 48、距离格 24（`ClutterSample.java:4-5`）。`budget = max(8, rayBudget)`（`:27`，默认 48，`RadarQuery.java:84`；生产在 tick 闸门不放行时用 24，`radar/SensorScanOps.java:49`）。
- 方位采样 `min(48, budget)`（`:34`）；步长 `dwellPaint ? 8 : 16`（`:35`）；扇形波束每个方位打 3 条仰角射线，笔形 1 条（`:36`）。每条射线最多走 `min(budget − 已用射线数, maxRange/步长)` 步（`:43` 传 `budget − rays`，`:400` 取 min）。所以射线长度跟着方位序号递减：笔形、步长 8、整圈时，第 0 号方位最多 47×8 = 376 格，第 40 号 7×8 = 56 格；步长 16 时最多 752 格；`maxRange` 默认 8000（`RadarQuery.java:80`）用不满。（首录核对：376/56 是**最后一次采样距离**；黄金表记的是「还能打中悬崖环的最大 r0」，悬崖环按格最近点划、格宽 8，所以实录 368/40 比采样距离短一格，不矛盾；M7 把它改成 376/368 证明缩短规则在起作用。口径以第 3 段「最远命中 r0」为准，不改。）
- 扇形（生产搜索雷达用扇形，`radar/ScanContext.java:83,93,166`）整圈查询时 3 条射线一个方位，16 个方位就把预算用完，后 32 个方位一条射线都没有。写卡时用临时探针跑过（不入库，以黄金表为准）：整圈、笔形、步长 8，悬崖环在 200 格时只有前 22 个方位有杂波，在 400 格时一个都没有；扇形整圈时只有前 13–15 个方位有。
- 打到地形后，后面的距离格都标成阴影，杂波 ×0.35（`:50-53`）；杂波功率 <0.04 的格子不输出（`:208`）。`firstReturn` 另用固定 96 步（`:299`），不受预算影响。

**生产参数（测试照抄成字面量，因为这些类依赖 MC，编不进来）**
- PRF：L 350、S 800、C 2500、X 8000、Ku 10000、STT/PITBULL 12000（`radar/SensorScanOps.java:323-330`）。λ：L 0.30、S 0.10、C 0.05、Ku 0.02、其余 0.03（`radar/SensorRf.java:17-22`）。
- 口径 9 时 `peakPower = max(0.35, 9/81) = 0.35`、`gain = 18`（`radar/RadarAperture.java:102-108`）。扇形上 42°、下 5°（`ScanContext.java:67,69`）；TWS 半角 75°（`SearchRadarBlockEntity.java:73`）。
- 速度单位：外推用 `(worldTick − gameTime)/20` 秒（`:79`），所以 `vx/vy/vz` 是格/秒；MTI 盲速 `v = λ·PRF/2`（`PropagationChannelWork.java:156`）用同一个单位。

**可以拿来做"改坏即失败"演示的常数（各自在文件里只出现一次，已核）**
`K_EQ = 4.0e10`（`RadarKernelWork:12`）、`C_HALF = 3.0e6`（`:14`）、`MP_RANGE_COMP = 25.0`（`:19`）、`budget - rays`（`:43`）、`toT * 0.002`（`:426`）、`FRESNEL_COMP = 18.0`（`PropagationChannel:15`）、`ATTEN_KM_COMP = 200.0`（`:11`）、`dist < 0.05`（`PropagationChannelWork:162`）。

## 3 设计（定死）
**文件（全部新增，不改已有文件）**
- `tools/ai/test_radar_k1_golden.py`：调度脚本。找 JDK（`--jdk` 或 `JAVA_HOME` 或 `which javac`，同 `test_munition_kernel.py:201-210`），把 `src/main/java/com/yourname/radaraddon/sensor/*.java` 和 `seal/SealLoad.java` **复制到临时目录**，与测试主程序一起 `javac --release 17 -encoding UTF-8` 编译，运行，读 stdout 的 JSON，与黄金表比对。
- `tools/ai/radar_k1/RadarK1Golden.java`：测试主程序，`package com.yourname.radaraddon.sensor;`（这样能调包内可见的方法）。只调 public / 包内可见的生产方法，**不用反射调私有方法**，**不在测试里重写公式算期望值**。stdout 只打一个 JSON 对象，日志打 stderr。
- `tools/ai/golden/radar_k1.json`：黄金表。

**脚本参数**
- 不带参数：比对。黄金表不存在时直接失败，提示用 `--record`（不自动写）。
- `--record`：第一次录制用。黄金表已存在时，必须同时给 `--allow S2,S7`（逗号分隔的场景号）；只有差异全在 `--allow` 列出的场景里才写文件，否则拒写并列出越界的条目。
- `--golden <路径>`：换一个黄金表文件（默认 `tools/ai/golden/radar_k1.json`），演示录制规则时用临时副本。
- `--diff`：只列差异（场景 / 条目 / 字段 / 旧值 / 新值），不判成败。
- `--mutate M1…M9`：在**临时目录的副本**上做一处文本替换（替换次数必须正好 1，否则报"突变失效"退出），再编译、比对，期望失败。`--mutate all`：逐个跑全部突变，每个突变都至少让它的目标场景失败才算通过，打印每个突变连带让哪些场景失败。
- 结束打印：`PASS <条目数> cases, <场景数> scenarios, compile <秒> s, run <秒> s` 或失败清单。

**JSON 结构**
```
{"meta": {"card": "K1", "baseline": "b1008b4", "java": "<java.version>", "rel": 1e-6, "abs": 1e-9},
 "S1": [{"case": "L/R=1000", "present": true, "snr": 2.1358..., "snr01": ..., "pd": ..., "pass": false,
         "minRange": ..., "maxRange": ..., "masked": false, "passCount1000": 412}, ...],
 "S2": [...], ...}
```
- 每个场景是有序列表，每条有唯一的 `case` 名。比对时条目顺序、条目名、字段名必须完全一致（多了或少了都算失败）。
- 浮点：`|新 − 旧| ≤ max(abs, rel·|旧|)`，`rel = 1e-6`、`abs = 1e-9`，写死在脚本里，`meta` 里的值只供阅读、不参与比对。整数、布尔、字符串、方位格位图要完全相等。float 先转 double 再输出（`Double.toString((double) f)`）。
- `meta.java` 只供阅读，不比对。
- 选点规则：边界点取边界两侧（±1% 或 ±0.5 格），**不取正好落在边界上的点**，避免不同 JVM 上最后一位不同导致结果翻转。

**公共设置（各场景没说就用这个）**
- 雷达在 `(0, oy, 0)`，`seaLevel = 63`，`worldSeed = 20261015`，`worldTick = 1000`，`ownId = 1`；目标 `id = 7`，`gameTime = worldTick`（不外推），用 16 参数 `SensorBody` 构造器（朝向向量为 0，不走回波圈），不传面（用默认六面），尺寸 40×10×10。目标放在 +X 轴上（方位 0°），查询 `headingDeg = 0`，`halfAzDeg = 40`，模式 RWS。
- 气候用 `EmClimateSlice.EMPTY`（生物群系 UNKNOWN，内核把它算成海；海况 2；k = 1.333）。地形：没说就用空网格（全部未知，不遮挡、没杂波）。
- 波段表照第 2 段：L(0.30, 350)、S(0.10, 800)、C(0.05, 2500)、X(0.03, 8000)、Ku(0.02, 10000)、STT(X, 12000)；`peakPower = 0.35`，`gain = 18`。
- 网格工具：`SensorHeightGrid(0, 0, half, 63, h)`，`h` 存"高度+1"，0 表示未知；`half` 按场景需要的覆盖半径取（`half·8` 要大于最远的点）。

**场景（输入 → 调用 → 录哪些字段）**

| 场景 | 输入 | 调用 | 录下 |
|---|---|---|---|
| **S0 加载自检**（不进黄金表，直接断言） | — | `RadarSeal.WORK`、`PropSeal.WORK`、`getResource("/assets/radaraddon/seal/r.dat"/"p.dat")`、`EchoRingCache.has(7)` | 断言：两个 WORK 就是两个 Work 类；两个 dat 找不到；回波圈表是空的 |
| **S1 距离–SNR–Pd** | 波段 L、S，以及 X 但 PRF 人为改成 1000（不让距离折叠）；`oy = 66`、目标 `y = 66`（天线高出海面不到 3.5，海多径恒为 1，单独看 R⁴）；目标径向速度 +20（远离），不落在盲速上；R 从 100 到 3000，每 50 一个点；**L 波段延到 5500**（2026-10-15 Fable 批准，见第 8 段；L 在 3000 处 pd 仍 0.55，按 1/R⁴ 外推约 5000 才低于 0.10 消失。若 5500 仍在帧里，每次再加 500 直到消失，上限 8000，实际终点写进第 6 段；S、X 网格不变） | `RadarKernel.query` | 有没有这个目标、`peakPower`、`snr01`、`pd`、`pdPass`、`minRange`/`maxRange`、`clutterMasked`；再固定 R，把 `worldTick` 从 1000 跑到 1999，录 `pdPass` 的次数（`passCount1000`） |
| **S2 刀刃** | `oy = 80`，目标点 `(1000, 70, 0)`；在 x∈[480,520) 立一道墙，高 H ∈ {62, 70, 72, 74, 76, 78, 82, 90, 110, 150}；波段 L、S、X。另加：同样 110 高、只有 8 格宽（x∈[496,504)）的薄墙；墙所在的格子全标成未知；X 波段（PRF 1000）在墙高 90 时，把 S1 的目标放在 `(1000, 70, 0)` 跑一次 `query` | `ridgeExcess`、`ridgeClarity`、`ridgePeak`；最后一项用 `query` | `excess`、`clarity`、`peak[0..3]`（null 记成 null）、`clarity ≥ DETECT_MIN`、`clarity ≥ LOCK_MIN`；`query` 那项录 S1 的全部字段 |
| **S3 海多径零点** | `oy = 100`（天线高出海面 37），目标高出海面 17（`y = 80`）；波段 L、S、X；海况 0、2、6；R 取 R1/2、0.75·R1、R1、1.5·R1、2·R1、4·R1（R1 = `multipathNullRange` 的返回值），再加 R = 20；目标放在 `(R_h, 80, 0)`，R 和仰角按几何算出来再传入。边角：目标高出海面 0.5（<1）；天线高出海面 3；目标在船坞坐标（x = 2e6）；仰角 20°；目标高出海面 2（看 `max(4, tgtH)` 和真实值的差）；两端连线中点是陆地（中点那一格高 70） | `multipathNullRange`、`seaMultipath` | `R1`、`el`、`mp` |
| **S4 雨衰（顺带雾和雷电）** | 波段 L、S、C、X、Ku；气候：晴；`rain01` = 0.07、0.09、0.5、1.0；`thunder01` = 0.39、0.41、1.0；`fog01` = 0.5、1.0；R = 500、1000、2000、4000、8000；另用 S1 的 X 目标在 R = 600 处跑一次 `query`，一次晴、一次 `rain01 = 1` | `rainMul`、`fogMul`、`lightningThreshMul`、`query` | 各乘数；`query` 那项录 S1 的全部字段和 `SensorQuality.raining` |
| **S5 MTI 盲速** | L/350、S/800、X/8000、X/12000（STT）；盲速 vb = λ·PRF/2；径向速度取 0、0.5·宽度、宽度×0.99、宽度×1.01（宽度 = 0.55 + 0.40·海况 + 0.15·clamp(minSpeedGate, 0.4, 4)），n·vb 乘 (1 ± 0.03)、(1 ± 0.045)、(1 ± 0.055)，n = 1、2、3，还有 0.5·vb；生物群系 UNKNOWN、OCEAN、COAST、FOREST；`lookDownCell` 取 true / false；另用 S1 的 L 目标在 R = 1200 处把径向速度设成 vb，再设成 20 各跑一次 `query` | `mtiMul`、`query` | 乘数；`query` 那项录 S1 的全部字段 |
| **S6 PRF 折叠** | `unambRange` 取 PRF = 0.5、1、350、800、2500、8000、10000、12000、37000、38000；`query` 用 X/8000（rUnamb = 375），`oy = 66`、目标 `y = 66`，目标用边长 a 的立方体（a 由执行者首录前试定：R = 300 不折叠时 SNR 落在 (8, 64)；a 写进 case 名），径向速度 +20，R = 300、370、380、386、500、745、755、760、1200；每个 R 再用 PRF 40000（不折叠）跑一次做对照 | `unambRange`、`query` | `rUnamb`；每个 R 两次查询的 S1 全部字段 |
| **S7 杂波图各方位射线长度** | 悬崖环：水平距离 ≥ r0 的格子高 200，以内是海（62，已知）；`oy = 80`；r0 从 16 到 1040 每 8 一个，再加 1500、3000、6000、7900；6 种配置：C1 整圈笔形步长 16 预算 48；C2 整圈笔形步长 8（`dwellPaint`）预算 48；C3 整圈扇形（`halfElDeg = 42`、`elBelowDeg = 5`）步长 16 预算 48；C4 方位 ±40°（默认 `halfAzDeg`）、扇形 42/5、步长 16、预算 48；C5 同 C1 但预算 24；C6 旋转波束：`dwellPaint`、半角 6°、`headingDeg = 90`、`prevHeadingDeg = NaN`、扇形 42/5、预算 48。笔形（C1、C2、C5）`pitchDeg = 0`。另录 `clutterPower`：生物群系 UNKNOWN/OCEAN/COAST/FOREST/DESERT/SNOW/MOUNTAIN/SWAMP × lookDown 是/否 × `rain01` 0/1 × 波段 L/X，`hitR = 200`，仰角 −3° 和 0.5° | `query`、`clutterPower` | 每个（配置, r0）：48 位方位位图（`#`/`.` 字符串）、`raysUsed`、`budgetExhausted`；每个配置算出每个方位的最远命中 r0（48 个整数，没打中记 0）——这就是"各方位射线长度"；`clutterPower` 值 |
| **S8 干扰现状**（写卡人补：K3 依赖 K1，要有网） | S1 的 X 目标（PRF 1000）在 R = 600；干扰源 `range = 2000`，功率 1 和 10；位置：雷达处、雷达到目标的中点、目标处、离雷达 1999、离雷达 2001、目标正侧 500 | `query` | S1 的全部字段 |
| **S9 回波圈路径**（用户 2026-10-15 同意补录：1.2 的 K4 会改这条路径） | 手工造一个 `EchoRing`（`complete=true`、`radar=true`，X 波段 36 个方位填已知、互不相同的值）放进 `EchoRingCache`（船 id 固定）；观察方向 8 个：正对船头、正后、两正侧、两个 45°、俯视、仰视；另造一个固定的小 `EchoVolume` | `EchoRingCache.sigma(…)` 8 次（波长取 X 波段）；再用 8.2 GHz（λ = 0.299792/8.2）调 1 次——环里 C 波段（band 2）和 X 波段（band 3）填不同的值，这样 M9 改了 `bandOf` 的边界就会落到另一档；`RadarKernel.sampleEcho(vol, index)` 取 4 个 index；用完 `EchoRingCache.clear` | 每次调用的返回值 |

**场景数据的约束**
- 所有输入都写在 `RadarK1Golden.java` 里，不读外部文件、不读时间、不用 `Random`。同一 JVM 跑两次，输出逐字节相同（验收 10 会检查）。
- 只录 `RadarFrame` / 各方法的返回值，不录中间量。
- `case` 命名：`<波段或配置>/<关键参数>=<值>`，例如 `X/H=90`、`C2/r0=200`。

**黄金值的生成与更新**
- 第一次：执行者在基线上跑 `--record`，然后再跑一次不带参数，必须全部通过；黄金表和测试放在**同一个提交**里，提交说明写"K1 首录，基线 b1008b4"。
- 以后：只有任务卡第 3 段写明"批准更新 S__"，才能 `--record --allow S__`。黄金表的改动**单独一个提交**，提交说明写 `golden: <卡号> 更新 S__，原因：…`；卡第 6 段贴 `--diff` 的摘要（改了几条，挑 3 条写旧值→新值）。审查者核对差异只出现在批准的场景里。
- 不许为了让测试通过而放宽容差、删条目、改选点；要改先在卡上申请。
- **批准更新 S1**（2026-10-15 Fable，应执行者申请）：原因 L 波段网格外扩到 5500（见上表 S1）。做法：改 `RadarK1Golden.java` 的 L 波段 R 网格，`--record --allow S1`，黄金表改动单独一个提交 `golden: K1 更新 S1，原因：L 波段网格外扩到 5500`；第 6 段贴 `--diff` 摘要（应只有 S1 新增条目，无旧条目改值）。断言不改、容差不改，S、X 不动。

**明确不做**
- 不修任何内核问题（第 7 段列的疑点都不修）。
- 不测：大气波导 `ductSnrMul`、跳跃 `skipMul`、回波圈 `sampleEcho`/`EchoRingCache`、CFAR 对目标门限的抬升、IFF、`firstReturn`。
- 不测 `SensorScanOps` 怎么组装查询（依赖 MC）；生产参数只照抄成输入。
- 不接 Gradle，不进构建流程，不构建游戏 jar。

## 4 验收（不许删改；要改先在卡上申请）
每条：场景/输入 → 期望 → 证明
1. S0：在基线上 → 两个 WORK 就是两个 Work 类，`r.dat`/`p.dat` 找不到，回波圈表是空的 → 脚本输出 `S0 ok` 这一行。
2. S1：L、S、X 三条曲线都录到"目标消失"那一点之前和之后的数据；每条曲线至少有一个点 SNR 在 (1, 64) 之间、一个点 `pd` 在 (0.3, 0.9) 之间（脚本对首录结果断言这两条，防止选点全在饱和区或全在消失区）→ 黄金表 S1 + 断言输出。
3. S2：每个波段从"墙低于视线（clarity = 1）"到"深遮挡"都有点；薄墙一项照实录下现状 → 黄金表 S2。
4. S3：每个波段 R1 > 0；R1 点的 `mp` 小于 2·R1 点的 `mp`（脚本断言），边角 6 项都有 → 黄金表 S3。
5. S4：至少有一项录到下限 0.04 → 黄金表 S4 + 断言。
6. S5：每个 PRF 的 n = 1、2、3 盲速点都有，±3% 和 ±5.5% 两侧都有 → 黄金表 S5。
7. S6：至少 3 个 R 发生折叠；折叠与不折叠两次查询的 SNR 都低于 64 → 黄金表 S6 + 断言。
8. S7：6 种配置都有"各方位最远命中 r0"这一行；C2 第 0 号和第 40 号方位的值写进第 6 段（与第 2 段推算的 376/56 对照，不一致也照实写）→ 黄金表 S7。
9. S8：6 个位置 × 2 个功率都录到 → 黄金表 S8。
9a. S9：8 个方向的 `sigma` 和 4 个 `sampleEcho` 都录到 → 黄金表 S9；跑完回波圈表为空（不污染别的场景）。
10. 稳定：不带参数连跑两次，两次都 `PASS`，两次 stdout 的 JSON 逐字节相同 → 贴两次的 PASS 行和 `sha256sum` 输出。
11. 改坏即失败：`--mutate all` → 下表 9 个突变都至少让目标场景失败 → 贴完整输出。

    | 突变 | 位置 | 替换 | 目标场景 |
    |---|---|---|---|
    | M1 | `RadarKernelWork:12` | `4.0e10` → `4.04e10` | S1 |
    | M2 | `PropagationChannel:15` | `18.0` → `18.18` | S2 |
    | M3 | `RadarKernelWork:19` | `25.0` → `25.25` | S3 |
    | M4 | `PropagationChannel:11` | `200.0` → `202.0` | S4 |
    | M5 | `PropagationChannelWork:162` | `dist < 0.05` → `dist < 0.04` | S5 |
    | M6 | `RadarKernelWork:14` | `3.0e6` → `3.03e6` | S6 |
    | M7 | `RadarKernelWork:43` | `budget - rays` → `budget` | S7 |
    | M8 | `RadarKernelWork:426` | `toT * 0.002` → `toT * 0.0025` | S8 |
    | M9 | `EchoRingCache.bandOf`（`EchoRingCache.java:62`） | `ghz < 8.0` → `ghz < 8.5` | S9 |
12. 生产类真跑：测试编译的是 `src/main/java` 下的真实源码（脚本从那里复制，不在测试里另写一份内核）；不用反射调私有方法；没有任何"grep 源码"的断言 → 审查者读脚本核对，并把 `src/main/java/.../sensor/RadarKernelWork.java` 的 `K_EQ` 临时改一位后跑一次，确认失败（审查者自己做，跑完还原）。
13. 不碰生产代码：`git diff --stat origin/integrate-20261014...k1-radar-golden` 只有 `tools/ai/test_radar_k1_golden.py`、`tools/ai/radar_k1/RadarK1Golden.java`、`tools/ai/golden/radar_k1.json` 和本卡 → 贴输出。
14. 更新规则可用：`--record` 在黄金表已存在时不给 `--allow` 会拒写；`--mutate M7 --record --allow S1 --golden <临时副本>` 会拒写（差异在 S7）→ 贴两次输出（只动临时副本，仓库里的黄金表不变）。
15. 规模：贴最终的 `PASS <条目数> cases, 9 scenarios, compile … s, run … s`（S0 不算，S1–S9）。目标是总耗时 30 秒以内，超了照实写，不砍场景。
- 游戏内检查项：无（纯测试）。

## 5 自检（交付前逐条勾）
- [x] 已推送 `k1-radar-golden`。首录 `7c5bd275d69ae9e47b690ea56a03ef0b1648476e`；重录 S1 `dfbc8a52bc2f916f6c74fa9bb4480b0c435c5b69`
- [x] 基线 `git merge-base origin/integrate-20261014 HEAD` = `b1008b4`
- [x] `python tools/ai/test_radar_k1_golden.py --jdk <JDK17>` 两次 PASS（重录 S1 之后）。两次 JSON sha256 相同。PASS 行里的编译/运行秒数各次不同，见第 6 段。
- [x] `--mutate all` 9/9 失败在目标场景（贴输出）
- [x] 验收 2/4/5/7 的断言在脚本里，重录后输出 `assert S1 ok`、`assert S3 ok`、`assert S4 ok`、`assert S6 ok`。断言文本没改
- [x] 生产代码 0 行改动（`git diff --stat` 贴输出）
- [x] 没有读、打印、写入封存钥匙；黄金表和日志里没有钥匙
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）：exit 0，无冲突
- [x] 第 6 段写了录到的怪处（只记不修）

## 6 结果（执行者填）

**重录 S1**（Fable 批准，L 网格外扩到 5500）提交 `dfbc8a52bc2f916f6c74fa9bb4480b0c435c5b69`，说明 `golden: K1 更新 S1，原因：L 波段网格外扩到 5500`。只改了 `RadarK1Golden.java` 里 L 的终点（3000→5500，步长仍是 50）和黄金表。S、X、断言、容差没动。5500 已经录到消失之后，没有再加 500。实际终点 5500。L 从 `L/R=5000` 起不出现；前一点 `L/R=4950` 仍在帧里（snr 0.09206，pd 0.10265，pass false）。

`--diff`（重录前对照首录黄金表）：

```
S1		len	177	227
```

逐条核对：S1 旧 177 条值没有改，没有删；新增 50 条，全是 `L/R=3050` 到 `L/R=5500`。S2–S9 和 meta 逐字节相同。三条新增例子（旧值都是无）：

- `L/R=3050`：present true，snr 0.6387173533439636，pd 0.5283094644546509，pass false
- `L/R=4300`：present true，snr 0.16167180240154266，pd 0.17320798337459564，pass false
- `L/R=5500`：present false

不带参数连跑两次，都退出码 0。Java JSON sha256 都是 `26f679d938e81473ee8eccbefb3e3cf81366d407ecce07b5ad125a7e67c2b37f`。

```
PASS 2254 cases, 9 scenarios, compile 1.268 s, run 5.733 s
PASS 2254 cases, 9 scenarios, compile 1.393 s, run 5.722 s
```

stdout 里还有 `S0 ok`、`assert S1 ok`、`assert S3 ok`、`assert S4 ok`、`assert S6 ok`。

首录提交 `7c5bd27`（完整号 `7c5bd275d69ae9e47b690ea56a03ef0b1648476e`），说明「K1 首录，基线 b1008b4」。已推送 `origin/k1-radar-golden`。本段记在 `docs-agent-workflow`，并抄到该分支上，好让验收 13 的 diff 能看到这张卡。

JDK：BellSoft Liberica 17.0.19（`javac --release 17`）。一次测量 compile 1.275 s，run 5.238 s。条目 2204，场景 S1–S9。没有砍场景。

不带参数连跑两次（当前脚本）：Java stdout 的 JSON sha256 都是 `92c7ae80644f317a2b6fb8eb9f9f2ee23d5e845d68924effccfec4ba42db515b`；脚本 stdout sha256 都是 `ba67a2d127d1e9250399e03dc257f03fc8d29415fb6bf24113f2292fea94638e`，122 字节，逐字节相同。退出码都是 1。stdout：

```
sha256 92c7ae80644f317a2b6fb8eb9f9f2ee23d5e845d68924effccfec4ba42db515b
S0 ok
assert S3 ok
assert S4 ok
assert S6 ok
S1 L did not record both sides of disappearance last=L/R=3000 present=True snr=0.6823749542236328 pd=0.5519247055053711 pass=False
```

验收 2 对 L 不成立，所以没有 PASS 行。卡规定 R 从 100 到 3000、每 50 一格。L 在 R=3000 仍在帧里（snr 0.682，pd 0.552，pdPass 从 R=2850 起为假）。S 从 R=2900 起不出现，X（PRF 1000）从 R=1600 起不出现；这两条的消失两侧，以及三条曲线里 SNR∈(1, 64)、pd∈(0.3, 0.9) 的点，都在表里（L 的中段例子：R=2500，snr=1.41497，pd=0.81075）。按卡没有把网格向外扩，也没有改断言去放过 L。

S6 立方体边长 a=4，写进 case 名，运行时不再重搜。基线上 R=300、PRF 40000 的 peakPower=10.917999267578125，落在 (8, 64)。

S7 C2 第 0 号方位最远命中 r0=368，第 40 号=40。第 2 段推算是 376/56，不一致，照实录。扇形 C3/C4/C6 在 r0=7900 时仍有杂波方位：向下的射线打到环内已知海面（高 62），所以这些方位的「最远 r0」顶在网格末端，不是悬崖被射线打到的距离。笔形 C2 在 r0=200 时只有前 22 个方位有杂波，r0=400 时一个都没有，和写卡时的探针一致。

薄墙 `X/thin`：excess=0，clarity=1。与第 7 段第 1 条一致，未修。

`--mutate all` 退出码 0：

```
M1 fails S1,S4,S5,S6,S8
M2 fails S2
M3 fails S3
M4 fails S4
M5 fails S5
M6 fails S6
M7 fails S7
M8 fails S8
M9 fails S9
mutate 9/9
```

每个突变的替换次数都是 1。M1 连带打到查询场景；M7 把 C2 的 far0/far40 从 368/40 改成 376/368。

`--record` 在黄金表已存在且没给 `--allow` 时拒写，仓库黄金表 sha256 不变。`--mutate M7 --record --allow S1 --golden <临时副本>` 拒写，列出的差异都在 S7；仓库黄金表和临时副本都没改。

`git diff --stat origin/integrate-20261014...7c5bd27`：

```
 tools/ai/golden/radar_k1.json        |   1 +
 tools/ai/radar_k1/RadarK1Golden.java | 647 +++++++++++++++++++++++++++++++++++
 tools/ai/test_radar_k1_golden.py     | 309 +++++++++++++++++
 3 files changed, 957 insertions(+)
```

没有 `src/`。本卡是随后的提交另加上的，尖端 diff 只应再多这一份 markdown。`git merge-tree --write-tree origin/integrate-20261014 7c5bd27` 退出码 0，无冲突。

没有读、打印或写入 `SealLoad` 的钥匙。未构建、未部署游戏 jar。协议、存档键、注册 ID 未改。内核问题只记在这里，没有改生产代码。

## 7 风险与未知
- **随机性**：内核没有随机数，探测掷骰是 `unit01(seed, tick, id)` 整数哈希，固定种子就完全可复现。剩下的风险是 `Math.exp`/`Math.pow` 在不同 JVM 上最后一位可能不同：`pd` 紧贴掷骰值时，`pdPass` 和 `passCount1000` 可能差 1。真的出现时，在第 6 段写明是哪一条、哪个 JDK，申请改卡，**不要自己放宽**。
- **桩世界**：内核只读 `SensorHeightGrid` + `SeenTerrainSlice`，不读活世界，手工搭网格就够；但"未知格当海"是现状，S2 墙格未知那一项就是录这个。网格最远要覆盖到 7900 格（S7），`half ≈ 1000` 时约 8 MB，大半径的点要少用。
- **静态全局表**：`EchoRingCache` 是静态的（`EchoRingCache.java:9`）。测试只用朝向向量为 0 的目标，S0 断言它是空的；回波圈这条路径没有被覆盖，K4 要改它时没有网（见"需要用户决定"）。
- **生产参数是照抄的**：`SensorScanOps`、`RadarAperture`、`SensorRf` 依赖 MC，编不进来。它们改了，K1 发现不了。
- **封存/混淆（PL-005 风险 2、EW-14、B2）**：测试跑在构建前的源码上。如果以后混淆改到源码层或改了 Work 类名，脚本要跟着改。
- **写卡时读代码看到的现状疑点（只记，不修；K2/K4 定要不要改）**：
  1. 刀刃采样每 16 格一步（`RadarKernelWork:343`），薄墙会被跳过：临时探针里 8 格宽、110 高的墙在 500 格处，`ridgeExcess = 0`。
  2. 刀刃在掠射处跳变：`excess ≤ 0` 直接返回 1（`:228`、`PropagationChannelWork:81`），ν 在 (−0.7, 0] 的部分遮挡算全通；excess 约 2 格时，L 一下掉到 0.66，X 掉到 0.21。
  3. `q.gain` 来自 `RadarAperture.gainDb`（单位是 dB，12–42），内核却把它平方当线性倍数用（`:143`）。可能是有意的游戏尺度，要确认。
  4. COAST 在 `mtiMul` 里算海（`PropagationChannelWork:152-153`），在 `clutterPower` 里不算（`:112-115`）。
  5. `multipathNullRange` 用 `max(4, tgtH)`（`:247`），`seaMultipath` 用真实高度（`:261`），目标贴近海面时报出的零点和实际零点对不上。
  6. 扇形整圈查询只有前 16 个方位有射线（第 2 段）。
**已定（用户 2026-10-15 同意写卡人建议）**：
- 保留 S8（干扰现状），补 S9（回波圈路径）和突变 M9。
- 第 7 段列的现状疑点（薄山脊被跳过、刀刃掠射跳变、`gain` dB 当倍数用、COAST 两处口径不一、多径取高度口径不一）本卡**只记录不修**，已记进积压清单，归 1.2 的 K4/K7；`gain` 那条先请 GPT 6 Astra 判断是不是有意设计。
- 容差相对 1e-6、绝对 1e-9 不变；跨 JDK 出末位差异时申请改卡，不许自行放宽。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：通过**（[记录](../reviews/2026-10-15-cards-r0-r3-n0-n1-k1-k3-fable.md)）。封存加载方式、常数行号、零 MC 引用、杂波射线推算全部核实；场景覆盖方程每一项。作者开工前改三处文字：M9 定死（建议 `bandOf` 的 `< 8.0`→`< 8.5`）并把自检 8/8 改 9/9；验收 15 的 8 scenarios 改 9；卡头审查文字与新规则一致。不复审。

**作者改字 2026-10-15（Opus 5.5）**：按审卡 1–3 改完：M9 定死为 `bandOf` 的 `< 8.0 → < 8.5`，S9 加一次 8.2 GHz 调用让它生效；验收 15 改 9 scenarios；自检改 9/9；卡头审查改成写卡人可审。不复审，可开工。

**首录申请裁决 2026-10-15 Fable 5.1（执行者经用户转来，`k1-radar-golden@323424f`）**：执行者的两条事实已核（`RadarKernelWork.java:182` 只在不过门限且 pd<0.10 时丢目标；`:41` 先 `rays++` 再传 `budget - rays`，`:402-403` `r = i*step`）。
1. **L 波段**：是写卡时选点错，不是内核错，也不是执行者错。验收 2 的文字不动（三条曲线都要录到消失两侧），改第 3 段 S1 的输入：L 延到 5500（约 5000 消失，5500 留余量；仍在帧里就每次加 500，上限 8000）。按第 3 段「批准更新 S1」重录，断言和容差一律不放宽。
2. **C2 射线长度**：口径维持第 3 段的「最远命中 r0」，不改成最后采样距离——黄金表只录返回值、不录中间量，r0 是对外可观察的；368/40 与 376/56 差一格的原因已写进第 2 段。验收 8 本来就写「不一致也照实写」，这条已满足。
3. 不存在「维持卡让测试继续失败」这个选项：黄金表进库时必须 PASS，否则以后没人分得清是改坏还是本来就红。
4. 这不是返工：执行者按卡做、照实报、没自行改断言，首录仍按「零返工」口径结算；写卡人选点错不扣分（网格是推算，不是查得到的事实）。重录后仍由写卡人（Opus）按验收 1–15 核，验收 2 看 L 的消失两侧是否都在表里。K2 按原话等 K1 通过后再开工。


**代码审查 2026-10-15 Claude Opus 5.5：通过，已合 `integrate-20261014@156119f`。** 在合并后的树上复跑：无参连跑两次均 `PASS 2254 cases, 9 scenarios`、退出 0；`--mutate all` → `mutate 9/9`（M1 打中 S1/S4/S5/S6/S8，M2–M9 各打中目标场景）。只动 `tools/ai/` 与本卡，`src/` 未改。S1 重录按 Fable 裁决（L 波段网格到 5500）。K2 可以 `156119f` 为基线开工。
