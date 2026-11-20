# PBL Physics Benchmark Lab：航空学（Sable）vs Valkyrien Skies 多人服务器物理基准

- 状态：进行中（S0 卡 + S1 核心）
- 来源：用户 11-20 策划，整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 派单
- 执行：Claude Opus 5.5（云）；实机长跑/多人机器人由用户本机 Grok 按每段“运行手册”执行
- 审查：用户 11-18 省 token 约束——本卡不开审查
- 基线：`main@cd213253`｜分支：`feat/pbl`
- 部署：不部署（独立 mod，不进三包）；不开 PR
- 相关技术卡：TK-017（容器跑真游戏，烟测参考）
- 不许碰：radaraddon 的 `settings.gradle`、`build.gradle`、`src/**`。PBL 全部在 `pbl/` 下，各自独立构建

## 1 目标
回答：同等场景下，航空学（Create Aeronautics 1.21.1 NeoForge，物理 = Sable）和 VS（1.20.1 Forge）谁的服务器 TPS 更高、物理更稳、能承载更多舰船。产出 `PhysicsBenchmark/<引擎-后端>/run-NNN.csv`、`metrics.json`、`comparison/report.html`（离线，内联 SVG 图表）。

## 2 核实结果（11-20，jar 用 javap 读，不是猜）
| 策划说法 | 结论 | 证据 |
|---|---|---|
| Sable `PhysicsPipeline` 有 `prePhysicsTicks()/physicsTick(double)/postPhysicsTicks()` | **属实** | sable-neoforge-1.21.1-2.0.6：`dev.ryanhcode.sable.api.physics.PhysicsPipeline` |
| 航空学用 Rapier | **属实（经 Sable）**：唯一后端 `sable_rapier`（jarjar 内，`RapierPhysicsPipeline`），JNI 原生库 | Sable jar `META-INF/jarjar/…sable_rapier…jar` |
| 航空学用 Jolt | **不属实**：Sable 2.0.6 内无 Jolt | 全 jar 无 jolt 字样 |
| VS 2.4 | **属实**：最新 `valkyrienskies-120-2.4.11`（2026-04-10，Modrinth） | — |
| VS 2.5 | **核实不了**：Modrinth 无 2.5；按不存在处理，适配器做版本探测 | Modrinth API 版本列表 |
| VS Krunch / Jolt 后端 | **属实**：`physics_api_krunch.PhysicsBackendType {KRUNCH_CLASSIC, KRUNCH_PHYSX, KRUNCH_JOLT}`，配置 `ConfigPhysicsBackendType`；Windows 原生 `KrunchJni64.dll` | VS 2.4.11 jar |
| 航空学是否另带物理 | 依赖 Create + Sable（Modrinth 依赖表）；1.3.3 (11-20) | — |

Sable 物理步真实路径（`SubLevelPhysicsSystem.tickPipelinePhysics`，服务端主线程同步）：`pipeline.prePhysicsTicks()` →（循环 `config.substepsPerTick` 次）`prePhysicsTickBegin`/`updateMergedMassData`/`ServerSubLevel.prePhysicsTick`/`SableEventPublishPlatform.prePhysicsTick`(→`ForgeSablePrePhysicsTickEvent`)/`applyQueuedForces`/**`pipeline.physicsTick(dt)`** → `postPhysicsTicks` → `updateAllPoses`。配置 `PhysicsConfigData{substepsPerTick, solverIterations, pgsIterations, …}` 公开字段。
VS 物理在独立物理线程：`KrunchNativePhysicsWorldReference.a(Vector3dc,double)`（调 native `preStep`）→ `KrunchNativePhysicsThreadPoolReference.a(List,double)`（native `simulateMultipleWorlds`，返回 future）→ `h()`（native `postStep`）。**VS 2.4.11 的 core impl 名字被混淆**（`core.impl.shadow.Iy` 等，Krunch 类方法名也是 `a/h`），只有 API（`api-1.1.0`）稳定：`VsCoreApi.getPhysTickEvent()`、`PhysLevel.getShipById`、`PhysShip.applyInvariantForce/Torque、getMass、getMomentOfInertia`；造船 `ShipAssembler.assembleToShip(ServerLevel, Set<BlockPos>, 1.0)`，删船 `ShipAssembler.deleteShip`。
→ VS 插桩分两级：**L1**（2.4.11 精确，Mixin 打混淆名，插件按 VS 版本号开关，`require=0`）`preStep` HEAD → `postStep` RETURN = 真实物理步耗时；**L2**（任何 2.x 降级）PhysTickEvent 相邻间隔 = 实际 Hz，L2 不给步耗时，报告标“无物理耗时”。仓库现用 VS 2.3.0-beta.10 是否有 `getPhysTickEvent` 未核实 → 首版只保证 2.4.11。

## 3 设计（定死）
- 目录：`pbl/core`（纯 Java 17，无 MC；自带 Gradle，单测 + 可执行 jar `java -jar pbl-core.jar report <PhysicsBenchmark 目录>`）；`pbl/forge-vs`（MDG legacyforge，Forge 1.20.1-47.x，VS 2.4.11 compileOnly）；`pbl/neoforge-sable`（MDG NeoForge 21.1.x，Sable 2.0.6 compileOnly）。两个 mod 用 `srcDir '../core/src/main/java'` 把核心编进去，不 jarjar。三者都不被 radaraddon 构建引用。
- 核心：`Scenario`（实验 A–F 参数表，双端共用同一组几何/步骤）、`RunRecorder`（逐 tick 行：tick、mspt、physNanos、physSteps、bodies、jitter、事件计数、heap）、`Stats`（均值/P50/P95/P99/标准差/95% t 置信区间）、`RunMeta`（引擎、后端、MC/mod 版本、方块数、碰撞体数、子步、JVM 参数、CPU、核数、内存）、`Scoring`（5 类加权，默认 35/25/20/10/10，`pbl-weights.json` 可改；每项指标两引擎间相对归一 0–100）、`ReportWriter`（读各引擎目录 metrics.json → report.html，SVG 内联、零外链；首屏写明“跨 MC 版本/加载器对比，非同实例”）。
- 适配器接口 `PhysicsAdapter`（核心里定义）：`spawnBox(x,y,z, sx,sy,sz, block)`→bodyId、`remove(id)`、`pose(id)`、`linVel/angVel(id)`、`mass/inertia(id)`、`queueForce/Torque/Impulse(id, …)`（在物理步前施加）、`setGravityComp(id, on)`、`bodyCount()`、`substeps()`、`backendName()`、`physicsTimingLevel()`。
- 插桩：Sable Mixin `SubLevelPhysicsSystem.tickPipelinePhysics` HEAD/RETURN（整段）+ `@WrapOperation` 包 `PhysicsPipeline.physicsTick(D)V`（纯求解）；子步数 = 每 tick 计数。VS 见上 L1/L2；子步积压 = 墙钟应有物理步数 − 实际步数（VS 异步才有意义，Sable 同步恒 0，报告注明）。MSPT 用 `ServerTickEvent` Pre/Post 的 nanoTime，TPS 用 1000/max(50,mspt) 滚动。
- 实验（场景几何双端相同，方块 `minecraft:iron_block`，超平坦世界，y=−60 地面）：
  - A 刚体数：3×3×3 立方体，N∈{1,2,4,8,16,32,64,128}，网格间距 6，高 20 落地，落地后测 600 tick。
  - B 大结构：块数 200/1000/5000/10000（10×10×2、10×10×10、25×20×10、25×20×20）× 模式 静止/移动（重力补偿 + 初速 5 m/s）/旋转（重力补偿 + 角速 1 rad/s）/碰撞（离地 10 落下）；各 400 tick。
  - C 碰撞堆叠：2×2×2 块塔 k∈{4,8,16} 层 + 金字塔；判穿模＝体心低于地面或两体心距 < 0.8×边长；异常弹飞＝无外力时 |v|>20 m/s；静止抖动＝静置 200 tick 后位置逐 tick 差的 RMS 与最大速度。
  - D 运动精度：自由落体（y(t) 对 y0−½gt²，g 取引擎自报）、匀速（重力补偿 + 冲量，速度漂移）、已知力矩（τ 作用 T tick，期望 ω=τT/I，用引擎自报主惯量）、标准冲量（Δv=J/m）；每项 5 次，报均值误差与次间标准差。
  - E 多人舰队：N∈{2,5,10,20} 艘 5×3×10 船，服务器内“驾驶代理”按脚本航线施力（规模可达 20，不靠真人）；真客户端（本机 HeadlessMC 或普通客户端，装同一 PBL，客户端侧只记录）记录每帧船位，与服务器经 PBL 自有包（每 tick 广播 tick 号 + 位姿，开销双端相同）给的真值比 → 同步误差、延迟（ping + 包 tick 差）、客户端抖动（帧间位移二阶差 RMS）。Mineflayer 不可行（双端都要求客户端装物理模组，原版协议握手不过）。
  - F 长时间：MIN 分钟，每 60 s 一轮：生成 16 体→碰撞→拆 8→把区域卸载（强制区块卸载）→重载；每分钟 GC 后堆、MSPT 线性斜率、期望体数 vs 引擎体数（刚体丢失）、异常日志计数；崩溃由运行手册看进程是否存活。
- 指令：`/pbl benchmark start all|rigidbodies N|collision N|fleet N|endurance MIN|structure N|accuracy`、`/pbl benchmark stop`、`/pbl report export`、`/pbl status`。权限 2。
- 公平：第一轮只用原版方块刚体（质量/力/碰撞），不装推进器/机械附属；第二轮另卡。交错顺序 ≥5 次由运行手册执行（两实例无法同进程交错）。
- 明确不做：接入 radaraddon 构建；推进器/机械（第二轮）；改 VS/Sable 配置默认值（只记录）；客户端渲染 FPS 评分。

## 4 验收
- core 单测：Stats（已知样本 P95/P99/CI）、Scoring（权重和=1、对称性：两引擎互换分数互换）、ReportWriter（生成 html 无 `http://`/`https://` 外链、含两引擎名）。
- 两个 mod 在容器内 `build` 通过，jar 产物路径写进运行手册。
- 烟测（容器能起专用服就做）：`/pbl benchmark start rigidbodies 4` 跑完，生成 run-001.csv + metrics.json，物理耗时列非零（L1）或标注 L2。
- 本机（Grok）：A–D 各 5 次交错、E 2/5/10/20、F 30 与 60 分钟，回传 `PhysicsBenchmark/` 整个目录 + `latest.log`。

## 5 分段交付
S1 核心 + 报告（本次）→ S2 VS 适配器 A–D → S3 Sable 适配器 A–D → S4 E（驾驶代理 + 客户端记录 + 包）→ S5 F。每段推送后报整合会话，附运行手册（`pbl/RUNBOOK.md` 分节）。

## 6 拍板题（括号内为默认，不回就按默认）
1. VS 版本：只保证 2.4.11（默认）；要不要兼容你包里的 2.3.0-beta.10（需另外核实 API，可能只有 L2 计时）？
2. VS 后端：默认 Krunch 默认后端跑全套，再加 KRUNCH_JOLT 跑 A/B 两项做附表（默认是）。
3. Sable 2.0.6 + 航空学 1.3.3；第一轮航空学装着但不用其方块（默认）。
4. E 规模：真客户端 ≤5 个（本机内存所限）+ 服务器驾驶代理补到 20（默认）；还是要求 20 个真客户端？
5. 评分：每项指标在两引擎间相对归一（最好=100），权重 35/25/20/10/10（默认）。

## 7 未证 / 风险
- VS L1 混淆名 Mixin 只对 2.4.11 有效；其他版本自动降 L2。
- Sable `ForgeSablePrePhysicsTickEvent` 每子步发一次（字节码显示在子步循环内），施力放这里；若实测每 tick 只一次，改为 Mixin 进子步循环。
- 原生库：VS jar 含 `libKrunchJni64.so`（Linux x64），Sable rapier 含打包二进制 zip；容器烟测理论可行，未跑。
- 容器 CPU/内存与用户本机不同：容器数字只作烟测，不进结论。
