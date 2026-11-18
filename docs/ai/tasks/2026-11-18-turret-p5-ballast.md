# TURRET-P5 炮塔激活后给船补上炮塔的重量

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿第 2 版（已按第 8 段的必改 1–7、8.2、8.3 改完第 1–5、7 段，对照表见第 9 段）；等审查会话复核卡面后开工
- 来源：策划卡 [PL-023](../plans/PL-023-turret-loader-20261118.md) Q10（"P5 在座圈处补等重的力"，:136、:178）；CREW-P3T 卡 Q-T3；整合会话 11-18 派工
- 执行：turret-loader 执行会话；允许替代：无
- 准入：推送 GitHub；能跑容器真客户端（TK-017），且能在容器里让一条 VS 船**不冻结地浮在水上**（现有炮塔场景的船是 `setStatic(true)` 的，见第 7 段）
- 审查：Opus 审查会话 session_01AcTM7NFEEig29PkySvNL57（整合会话指定；先审卡，再审代码）；不是执行会话
- 基线：`feat/turret-loader@79fb1f10` 之后含 P2b / L1 的整合线（开工时写死提交号）｜分支名：`feat/turret-p5-ballast`
- 部署：本卡不部署；合线后由 Grok 构建部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（炮塔）、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)（TAOV 池船按质量判死、质量读法）、VS 物理规则 `.cursor/rules/vs-physics.mdc`（施力只走 `VsPhysics`）
- 不许碰：Registry ID、网络包、主通道协议；`VsFloodInducer` / `floodLoad` / `airLift` 的行为（AIRC 在用，一条船只有一个水重槽位，不能借）；`vehicle/wheel/*`、`VsWheelInducer`、`VsFootInducer`（只读它们"在不在"）；TAOV 源码与 `ai/ground/body/GroundTaovTurret`；`crew/*`
- 要动的共享文件（**需整合会话登记 vs2 owner**）：`vs2/VsPhysics.java` 只加一个静态方法；新增 `vs2/VsTurretLoadInducer.java`

## 1 目标与玩家可见结果
**浮在水上或飞着的船**（船上没有车轮、履带、腿的控制器）激活炮塔后不再"变轻"：吃水、前后俯仰、左右横倾和炮塔收起时一样；炮塔转到侧面，船会像真的那样微微偏过去。收起、殉爆崩飞、入库、炮单独收回后，对应的那份补重当场消失，不会留下一个凭空压着船的力。

**有车轮、履带或腿的船不补**（含水陆两用车）。原因：自家悬挂按 VS 的质量和重心自动重分静载、重调刚度（第 2 段），炮塔激活后车高和姿态本来就不变；再补一个悬挂看不见的力，反而会让车下沉并向炮塔一侧倾。这类车"随炮塔转向微微偏"不在本卡，要做须另开卡并与 vehicle/wheel owner 协调。

**本卡不解决的**（写清楚，免得误以为做完了）：补的是**重力**，不是**质量**。船的惯性质量和转动惯量仍然少了炮塔那一份——同样的推力下加速更快、被炮后坐和撞击推得更动。TAOV 池船"质量低于出生时 75% 两秒判死"读的是惯性质量（TK-010），**补力救不了它**；AI 坦克用座圈前必须另做"重设满血质量"（PL-023 的 P3，第一个独立子项，见 8.2），不在本卡。

## 2 已证事实（文件:行号；R = `src/main/java/com/yourname/radaraddon`）
- 炮塔激活 = 炮塔方块从船坞里移走、变成构件实体（`R/turret/TurretAssembler.java`）；VS 按船坞里的方块算质量，所以这些方块的质量从船上消失（P1 卡第 7 段；T72 例约 41%，TK-010）。耳轴把 CBC 炮装成炮实体时，炮件方块同样离开船坞；炮收回（`disassembleGun`，`R/turret/TurretTrunnionBlockEntity.java:330`）时方块回到船坞，VS 重新计入。
- 炮收回有四条路径：座圈 `cookoff` 里让各耳轴收炮（`TurretRingBlockEntity.java:507`）、耳轴被打掉（`TurretTrunnionBlockEntity.java:386`）、CBC 自己拆炮（`:462`）、耳轴自己的开关（`:489`）。全都经过 `disassembleGun`。
- 船的真实质量只能用 `VsPhysics.inertiaMassOrNaN(ship)`（`R/vs2/VsPhysics.java:104`，读不到返回 NaN）；`VsPhysics.mass` 在 VS 2.3 恒为 100000（TK-010 无效试法）。重心只用 `VsPhysics.centerOfMassInShip(ship)`（`:231`，船坞坐标，**已加半格**，与 inducer 里 `tf.getPositionInShip()` 同一坐标系）；**不用** `VS2ShipOps.centerOfMassInShip` 的原值（差 0.5 格力臂）。
- 悬挂按质量 / 重心自调：`WheelVehicleSolver.ensureLoads`（`R/vehicle/wheel/WheelVehicleSolver.java:661-692`）把 `mass × G` 按重心分给各轮，重心移 > 5 cm 或质量变 > 2% 就重分；刚度 = 静载 / 设计下沉量（`:203`）；硬接触上限 = 倍数 × 静载（`:264`）。腿：`VsFootInducer.java:163/172`。判断"船上有没有这类控制器"：`VsPhysics.wheelControllerIfPresent(ship)`（`:583`）、`footControllerIfPresent(ship)`（`:608`）。
- 现成的同类做法：`R/vs2/VsFloodInducer.java`——服务端每刻说一次"重量（牛顿）+ 作用点（船坞坐标）"，物理线程每个子步按当步姿态施一个向下的力和对重心的力矩；船冻结时跳过、不唤醒；超过 2 秒没人再说就丢掉；`setAttachment` 挂在船上、不存档。入口 `VsPhysics.floodLoad`（`:554`）。它每条船只有**一个**槽位，AIRC 在用。
- 重力常数：AIRC 用 10（`R/airc/game/AircWorld.java:53`），车轮用 9.81（`WheelTuning.java:13`），都没有标出处。**VS 自己用多少没证实**，开工探查时量（见本段末）。
- 座圈的状态与时机：激活 `toggle`；收起 `putBack`；殉爆 / 卡死 `cookoff`（卡死在 `:524` 调 `TurretWrecks.jam`）；被入库 `disassemble`（部件未加载时"保持激活"直接返回，`:206-213`）；清表 `clearTable`（`:377`）；被打掉时顺序是 `remove()` → `cookoff` → `jam` → `clearTable()`（`:400-404`）；接管卡死残骸 `adoptJammed`（`:573`，按同一座圈格找）。部件缺失从 `missingSince`（`:95`）起计，满 200 刻（10 s）只记一条警告、仍是激活（`:720-735`）。
- 卡死残骸是去掉主人的同一个部件实体，标记在实体持久数据 `TurretWreck` 里（含 `Ring`、`Ship`、`Kind`，`TurretWrecks.java:74`）。`TurretWrecks.onServerTick` 只走 `FLYING` 弱引用表（`:52`、`:279`）；**卡死残骸不在任何表里**。`onEntityJoin`（`:334`）读档后把飞行残骸重新登记，`onServerStopped`（`:346`）清表。
- Create 卸区块时不调方块实体的 `remove()`（`TurretRingBlockEntity.java:391` 注释）。
- 抄来的不变量：VS 物理业务只走 `VsPhysics`（AGENTS、vs-physics 规则）；物理线程回调里不碰世界、不扫方块；事件 / tick 类型用顶层类；新增静态状态停服要清。
- **没证实、开工第一步要探查并写回本段的两件事**：
  1. VS 在方块被移走的**同一次调用**里就更新 `getInertiaData()`，还是要等下一刻。TK-010 的 `bringUp` 是"同一调用里量质量再重设"，说明当时是同步的，但那是 TAOV 炮座的路径，本卡的路径要自己量一次。
  2. VS 的重力加速度：反射读 VS 配置，或让一条船自由落体 10 刻量加速度。量到的值就是本卡的 `GRAVITY`，写明来源；量不到才用 10 并照实写。

## 3 设计（定死）
**坐标约定（全卡通用）**：重心一律来自 `VsPhysics.centerOfMassInShip`；枢轴取**枢轴格中心**（格坐标 + 0.5），同一坐标系。`TurretBallast` 里所有重心先减掉枢轴、以"相对枢轴"的小数参与运算和存档，最后加回枢轴，避免 2.8e7 量级的船坞坐标相减丢精度。

**新增**
- `vs2/VsTurretLoadInducer implements ShipForcesInducer`（顶层类，照 `VsFloodInducer` 写）：
  - 一条船多份载荷：`ConcurrentHashMap<Long, double[]>`，键 = 说话者的 `BlockPos.asLong()`（座圈格或耳轴格），值 = `{重量 N, x, y, z（船坞坐标）, 时间戳}`，整条替换、不原地写。
  - `applyForces`：对每份未过期（2 秒）的载荷施 `(0, −w, 0)` 的力和 `arm × F` 的力矩，`arm` 用当步姿态算；`physShip.isStatic()` 时整个跳过；不唤醒船。过期项用 `remove(key, value)` 删（不用 `remove(key)`，否则会删掉服务端刚换上的新值）。异常只记一次日志。
  - 调试日志开关（默认关）：每个子步打出合力与各键的重量，供第 4 段第 2 条核对。
  - `getOrCreate / peek` 同 `VsFloodInducer`；不存档。另给一个只读的 `has(key)` / `weight(key)` 供测试和日志用。
- `VsPhysics.turretLoad(@Nullable Object ship, long key, double weightNewtons, double x, double y, double z)`：重量 > 0 写入 / 刷新，≤ 0 或非有限值删掉这一份；返回 false = 船没加载。只加这一个方法。
- `turret/TurretBallast`（顶层类，**纯 Java**，可离线测）：
  - `GRAVITY`：开工探查量到的值。
  - `static double[] removed(double m0, double[] c0, double m1, double[] c1, double[] pivot)` → `{Δm, rx, ry, rz}`：移走部分的质量 `Δm = m0 − m1`，和它**相对枢轴**的重心 `(m0·(c0−pivot) − m1·(c1−pivot)) / Δm`；任一输入非有限、或 `Δm ≤ 0.5` kg → null（不补）。
  - `static double[] point(double[] rel, double[] pivot, double yawDeg)`：相对枢轴的重心绕竖轴转 `yawDeg`（与 `TurretRingBlockEntity.rotation` 同一约定）后加回枢轴，得船坞坐标。
  - `static double weight(double massKg, int blocksNow, int blocksAtActivation)`：`GRAVITY × massKg × blocksNow / blocksAtActivation`，夹在 0 到满重之间。
  - `static double[] effectiveCom(double m1, double[] c1, double dm, double[] p)`：`(m1·c1 + Δm·p) / (m1 + Δm)`（内部同样先减 `p` 再算），验收和日志用。
  - `static boolean applies(boolean hasWheels, boolean hasFeet)`：两者都为假才补。
  - `static boolean say(boolean bound, long missingTicks)`：部件已绑定，或缺失不满 200 刻 → 说；否则不说。

**谁补哪一份**
- **座圈只管炮塔部件那一份**：`m0 / c0` 在装配前读，`m1 / c1` 在装配成功后、**让耳轴装炮之前**读。格数 `ballastBlocks` 只数真正离开船坞的格：部件里非空气、且不是留位占位格的格（分子分母同一数法）。
- **炮那份归耳轴**：耳轴 `assembleGun` 前后各量一次，得自己那门炮的 `Δm` 和相对**座圈枢轴**的重心（搭建朝向下）。只在"炮在炮实体里 **且** 耳轴 carried（在激活的炮塔里）"时每刻说，键 = 耳轴格（搭建位）的 `asLong()`，作用点 = `point(rel, ringPivot, ringYaw)`，不乘格数比例。`disassembleGun` 开头当场撤（四条收炮路径都经过它）；耳轴 `remove()` 也撤。**单独耳轴（不在炮塔里）不补**，与 CBC 炮座一致。
- 炮俯仰带来的重心移动不计（炮绕自己的枢轴转，力臂小）。

**修改 `TurretRingBlockEntity`**
- 激活（`toggle` 成功分支）：按上面的时机量出 `ballastMass`、`ballastRel`（相对枢轴）、`ballastBlocks`。不在船上、读不到质量、或 `!TurretBallast.applies(...)` → 三者为 0，记一条 INFO（写明原因：无船 / 读不到 / 有车轮或腿），不补。若探查发现惯性数据不是同步更新：改成各自动作后第 2 刻再读 `m1 / c1`，这两刻里不补（写进第 6 段）。
- 每个服务端 tick，同时满足才说：激活、`ballastMass > 0`、`TurretBallast.say(part() != null, 缺失刻数)`、`applies(...)`（每刻重查控制器在不在——激活后才装上车轮的船从那一刻起停补）。调用 `VsPhysics.turretLoad(ship, pos.asLong(), weight(...), point(ballastRel, pivot, yaw()))`。不满足且座圈仍持有补重 → 当场撤一次（不等过期）。
- 撤：**只放在 `clearTable()` 一处**，且只在座圈自己仍持有补重（`ballastMass > 0`）时撤，撤后三个字段清零。`putBack` 成功、非炮火的拆除都走到 `clearTable`。`remove()` 自己不撤。
- 卡死交接：`cookoff` 调 `TurretWrecks.jam` 时把三个补重值传过去，**座圈先把自己的三个字段清零**，`jam` 在同一次调用里当场说一次（键仍是座圈格，无空档）；随后的 `clearTable` 因座圈已不持有而不撤。`adoptJammed` 把三个值从残骸标记取回座圈、清掉标记里的值、从卡死表移除，并当场说一次；键不变，不叠加。
- 存档：座圈新增键 `TurretBallastMass`（double）、`TurretBallastRel`（3 个 double，相对枢轴）、`TurretBallastBlocks`（int）；耳轴新增 `GunBallastMass`、`GunBallastRel`。只追加。读档后下一刻继续说（挂载不存档）。旧档没有这些键 = 0 = 不补（已激活的旧炮塔要收起再激活一次才开始补，写进第 6 段和部署说明）。

**修改 `TurretWrecks`**
- 残骸标记新键 `BMass`、`BRel`、`BBlocks`（只追加），`jam` 时写入；yaw 用标记里已有的。
- 新增卡死残骸弱引用表 `JAMMED`（照 `FLYING`）：`jam` 和 `onEntityJoin`（读档后靠标记 `Kind == JAM` 重新登记）时加入，`onServerStopped` 清空，死引用在 tick 里剔除。`onServerTick` 里对表中仍活着、`BMass > 0` 的残骸，用标记里的 `Ship` 找船，`applies(...)` 为真就续说同一份载荷（键 = 标记里的 `Ring`）。
- 崩飞 `blowOff`、扳手拆解 `scrap`、入库前落回 `settleForCapture`：**在同一次调用里撤**（`turretLoad(ship, ring, 0, …)`），并把标记里的 `BMass` 清零、从卡死表移除。落回时方块回到船坞，不撤的话 2 秒内重量算两遍。
- 卡死时炮已被 `cookoff` 收回船坞（`:507`），那份由耳轴的 `disassembleGun` 撤掉；残骸续说的只有部件那一份，所以不会算两遍。

**兜底**：2 秒过期只留给卸区块、崩溃、船整条卸载这类没人能调用的情况。
**数据流**：服务端线程每刻说一次；物理线程每子步施力；两边只通过整条替换的数组交换。客户端零改动。
**静态状态**：新增一张 `JAMMED` 表（停服清）。
**网络**：无。**注册 ID**：无。
**明确不做**：补惯性质量 / 转动惯量；TAOV 池船的满血质量重设；有车轮 / 履带 / 腿的船（含水陆两用）；单独耳轴在船上装炮后的补重；按每格真实质量减重；浮力 / 阻力、悬挂的任何改动；让吊车、降落伞看见这份补重。

## 4 验收（不许删改；要改先在卡上申请）
容差定义（第 2、4 条通用）：记"关补重时 B 相对 A 的变化"为 Δ₀（第 3 条量出）。高度容差 = max(0.05 格, 0.2 × |Δ₀高度|)；角度容差 = max(0.5°, 0.2 × |Δ₀角度|)，俯仰、横倾各算各的。每个状态取 40 刻，记平均和标准差；标准差超过容差的 1/3 时把取样拉长到 200 刻，**不放宽容差**。
1. **纯测试**（`tools/ai/turret/test_turret_pure.sh`，真 `TurretBallast` 类）：
   - `removed`：已知两块质量和位置，移走一块 → 算回它的质量和相对枢轴的重心（误差 < 1e-9）；`Δm ≤ 0.5`、NaN、m1 > m0 → null；
   - 同一组数整体平移到 2.8e7 量级的船坞坐标 → `removed` + `point` 的结果误差 < 1e-6；
   - `point`：转 0 / 90 / 180 / −90° 四个角度；枢轴取格中心；
   - `effectiveCom(m1, c1, Δm, point(rel, pivot, 0))` = `c0`（误差 < 1e-9）——"补完之后等效重心回到原处"的代数证明；
   - `weight`：满格 = `GRAVITY × Δm`，半数格 = 一半，0 格 = 0，格数超出不超过满重；
   - `applies`：有车轮 / 有腿 / 都有 → 假，都没有 → 真；`say`：已绑定 → 真，缺失 199 刻 → 真，200 刻 → 假；
   - 变异 ≥ 7 全杀（至少含：重心公式少乘质量、转角符号反、重量不随格数减、`Δm` 阈值去掉、重力常数改掉、不减枢轴、`applies` 恒真、`say` 恒真）。
2. **容器：吃水与姿态**（不冻结的船浮在水池里，无车轮；炮塔偏离船中线搭、带一门炮）：
   - **确定性核对**（不受水面晃动影响）：激活后 yaw 0 那一刻，用真 VS 读数算 `effectiveCom(m1', c1', ΣΔm, 合成作用点)`（座圈和耳轴两份合起来，`m1' / c1'` 是炮也装完之后的读数），与激活前的 `c0` 相距 ≤ 0.01 格；inducer 调试日志里每个子步的合力 = 各键说的重量之和（相对误差 ≤ 1e-6）；
   - 量三样：船上参考点的世界高度（吃水）、俯仰角、横倾角；
   - 状态 A 炮塔收起；B 激活、yaw 0；C 激活、yaw 90；D 再收起；
   - 期望：B 相对 A 高度差和两个角都在容差内；D 相对 A 同样；C 相对 B 的角度变化方向与"重心移向炮塔转去的一侧"一致（日志打出预期方向和实测）；
   - 日志打出 `m0、m1、各份 Δm、重心、每刻说的重量和作用点、各状态的平均与标准差`。
3. **回归（旧代码上失败）**：同一场景关掉补重（改错版本：不调 `turretLoad`）→ B 相对 A 的高度差或角度至少一项超过"高度 0.05 格 / 角度 0.5°"的 3 倍。贴两组数。若达不到 3 倍（炮塔占比太小），加重炮塔到占全船质量 ≥ 25% 再测，并写明。
4. **撤掉**（"当场" = 该调用返回时 `VsTurretLoadInducer` 里该键已不存在，日志为证）：
   - 收起：座圈键和耳轴键都当场消失；
   - 殉爆崩飞（有弹药）：当场消失；
   - 耳轴开关单独收炮（炮塔仍激活）：耳轴键当场消失、座圈键仍在；再装炮 → 耳轴键回来；
   - 座圈被打掉、无弹药（卡死），**炮占全部 Δm ≥ 10% 的场景**：交接前后**每一刻**座圈键都在（逐刻日志，无空档）；耳轴键当场消失；船的高度 / 角度相对 B 在容差内（旧设计"残骸续说整份"会在这里超差——作为改错版本跑一次，贴数）；
   - 新座圈接管后座圈键仍在、只有一份；用扳手把卡死残骸拆掉 → 当场消失；
   - `TurretWrecks.settleForCapture` → 当场消失；
   - `/kill` 部件实体（座圈仍"激活"）：≤ 10 s（200 刻，+2 刻余量）后撤，且不再回来；
   - 停止调用（模拟座圈区块卸载）2 秒后消失。
5. **多炮塔**：一条船两座炮塔都激活 → 各自的键（两个座圈键 + 各自耳轴键）都在、互不覆盖；收起其中一座只少它那几份。
6. **冻结的船**：`setStatic(true)` 的船上激活 → 不唤醒（激活前后 `isStaticNow` 都为真），无异常。
7. **读档**：激活状态存档重进 → 载荷在座圈 / 耳轴首刻恢复，重量和作用点与存档前相同（差 < 1e-6）；卡死残骸存档重进 → 靠 `onEntityJoin` 重新登记后续说。
8. **地面**：有车轮或履带控制器的船上激活炮塔 → 不说任何载荷（日志有 INFO 原因、inducer 无键），悬挂高度变化 ≤ 0.05 格。容器搭不出履带车时：`applies` 的纯测试（第 1 条）+ 在容器里给船挂上车轮控制器后验"不说"，悬挂高度一项转整合卡的游戏内检查并照实写"运行待验"。
9. **不退化**：现有容器全套（基线写开工时的通过数）、`--mutate` 全杀。
- 游戏内检查项（交整合卡清单）：履带车激活炮塔前后悬挂高度与姿态不变；水上的船高速转炮塔时晃动是否自然；专用服上同样生效（`VsPhysics` 的专用服路径）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（容器测试模组的 javac；整模组 gradle 编不了则照实写）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴两组数：第 3 条、第 4 条卡死改错版本）
- [ ] 无吞异常；新增静态状态 `TurretWrecks.JAMMED` 在停服时清理；挂载在船上、不存档
- [ ] 协议 / 注册 ID：未改；存档键：座圈 +3、耳轴 +2、残骸标记 +3（只追加）
- [ ] 第 2 段两项探查（惯性数据是否同步、VS 重力）已量并写回
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`；容器里没有当前整合线时请整合会话代跑并写明）
- [ ] 没有违反相关技术卡的不变量；`vs2/` 的两处改动已由整合会话登记

## 6 结果（执行者填）

## 7 风险与未知
- **容器里要先搭出"会浮的船"**：现有炮塔场景的船是冻结的（`tools/ai/turret/realgame/TurretGameTest.java.txt:261`），容器的 `VsPhysics` 是替身（只有坐标换算）。本卡要在替身里加 `inertiaMassOrNaN / centerOfMassInShip / turretLoad / wheelControllerIfPresent / footControllerIfPresent`（走 VS 自己的 API）并把真 `VsTurretLoadInducer` 编进测试模组，还要在平坦世界里挖一个水池。VS 2.3 的浮力在软件渲染的容器里是否正常、船能否稳定到容差的精度，没试过；稳定不到先拉长取样（第 4 段），仍不行就在卡上申请，不自己改验收。
- 惯性数据是否同步更新、VS 重力是多少（第 2 段末）：开工先量。
- **有车轮 / 履带 / 腿的船不补**：这类车的吃水（水陆两用下水时）会偏轻，属已知限制。判断按"控制器在不在"，船上只要挂过控制器就不补，即使轮子全被打掉。
- 按格数比例减重是近似：炮塔被打掉的是重装甲块时，补的重量偏大。
- `m0 / m1` 差分会把同一刻别人造成的质量变化也算进来（同一刻还有别的构件拆装）。激活和装炮都在各自的 tick 里同步完成，窗口很小，仍记为风险。
- 吊车（`CraneRigLift.java:309` 合计吊重）和降落伞（`DragCanopyEntity.java:300` 按质量算阻力）**看不见这份补重**：吊起或伞降一条激活了炮塔的船时，船比它们以为的重。只记录，不在本卡改。
- 服务端卡顿超过 2 秒后的第一个子步，载荷会因过期被丢掉、断一刻。和 AIRC 同样的取舍。
- 不解决惯性质量（第 1 段）：玩家可能觉得"开火后坐让船晃得比收起时厉害"。若用户要求连惯性一起补，需要换方案（在船坞里留等质量的隐形配重方块，涉及新方块和 VS 质量登记），另开卡。
- TAOV 池船判死不受本卡影响（第 1 段）——接 AI 坦克前必须另做（8.2 的建议：P3 第一个独立子项）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
审卡：Opus 5.5 审查会话（session_01AcTM7NFEEig29PkySvNL57，整合会话指定），11-18，按 `feat/turret-loader@2493aa86`。下文 R = `src/main/java/com/yourname/radaraddon`。

**结论：修后可开工。** 方向是对的：
- 重力是均匀场。在被移走部分的重心处补一个 Δm·g 的力，合力和对任意点的力矩都与原来的方块分布完全相同。所以在水上静止时，吃水、俯仰、横倾都没有偏差。VS 的浮力按船体排水量算（`R/ai/ship/ShipBuoyancyLaw.java:12`："1 = the hull's own displacement"），与质量无关，这个论证在水里成立。
- 用 m0 − m1 反推移走的质量，不逐块去算。这样占位格、留位功能块、炮实体都会自动算对。
- 线程方案可行：照 `VsFloodInducer` 写，一条船一个 inducer，按座圈分键，数组整条替换。

但有一处设计会让坦克（炮塔的主要载体）变差，还有几处撤力和计重的漏洞。改进卡后，由本会话复核卡面放行。

### 8.1 必改
1. **（高）有车轮、履带或腿的船会下沉，并向炮塔一侧倾。**
   - 原因：自家悬挂按 VS 惯性质量和重心自动调刚度。
     - `WheelVehicleSolver.ensureLoads`（`R/vehicle/wheel/WheelVehicleSolver.java:661-692`）把 `mass × G` 按重心分给各轮。重心移动超过 5 cm 或质量变化超过 2% 就重分（:677-679）。
     - 弹簧刚度 = 静载 / 设计下沉量（:203，`WheelTuning.java:169`）。
     - 硬接触上限 = 倍数 × 静载（:264）。
     - 腿也一样：`VsFootInducer.java:163/172`，`LimbFootContact.gains(mass, …)`。
   - 所以**不补力时**，坦克激活炮塔后悬挂会按 m1、c1 重调，车高和姿态本来就不变；第 1 段的目标在地面上已经满足。
   - **补了力**，多出的 Δm·g 悬挂看不见：
     - 整车多下沉"Δm / m1 × 设计下沉量"。T72 例：m0 / m1 = 1.69，即多压 69%。
     - 静载按 c1 分配，补的力却压在炮塔原位，所以车向炮塔那一侧倾。
     - 硬接触上限也按 m1 算，过坎更容易压到底。
   - **建议：**
     - 本卡只在船上没有车轮或腿的控制器时补（`VsPhysics.wheelControllerIfPresent(ship) == null && footControllerIfPresent(ship) == null`），即只管浮在水上和飞的船。
     - 相应改第 1 段的目标、第 3 段的设计、第 7 段的风险；第 4 段按 8.2 加一条地面验收。水陆两用车不补，写明。
     - 若用户要"坦克随炮塔转向微微偏"，另开卡，并与 vehicle/wheel owner 协调：给 `VsWheelInducer` 加"额外载荷"提示，`ensureLoads` 改用 m1·G + ΣW 和等效重心，用 `tools/ai/test_vs_wheel_sim.py` 做回归。
2. **（高）卡死后炮的重量算了两遍；炮单独回到船坞时也一样。**
   - 卡死路径：`cookoff` 先让各耳轴收炮（`R/turret/TurretRingBlockEntity.java:507`）。`disassembleGun` 把炮摆回搭建位，再 `g.disassemble()`（`TurretTrunnionBlockEntity.java:368`），炮的方块回到船坞，VS 重新计入它的质量。按卡的设计，残骸却接着说包含炮在内的整份 m0 − m1。
   - 同类路径：
     - 耳轴被打掉（`TurretTrunnionBlockEntity.java:383-386`）；
     - CBC 自己拆炮（:460-462）；
     - 耳轴自己的收炮 / 装炮开关（:487-492）。
   - **建议：炮那份归耳轴管。**
     - 耳轴 `assembleGun` 前后各量一次，得到自己那门炮的 Δm 和重心。
     - 只要炮在炮实体里、且耳轴在激活的炮塔里（carried），就说这份载荷，键 = 耳轴格，作用点随炮塔转角变。
     - 炮回到船坞的那一刻（不论哪条路径）撤掉。
     - 座圈只管炮塔部件那一份。单独耳轴（不在炮塔里）仍不补，与 CBC 炮座一致。
   - 第 4 段第 4 条"卡死后相对 B 不变"本来就会抓到这个问题，前提是炮够重。见 8.2。
3. **（高）部件已经不在，座圈仍处于"激活"时，会一直压着一份不存在的重量。**
   - `disassemble()` 遇到部件还没加载时，会"保持激活"直接返回（`TurretRingBlockEntity.java:206-213`）。于是船带着"已激活 + 补重键"被入库；放出后船上根本没有炮塔，座圈却一直说载荷。
   - 部件在两次存档之间丢失（崩溃、`/kill`）时，座圈 10 s 后只记一条警告（:720-735），仍是激活状态。
   - 卡里的条件"激活且 `ballastMass > 0`"会把这两种情况永远补下去。
   - **建议：** 只在部件已绑定（`part() != null`）时说载荷；或者在部件缺失、但还没满 10 s（`missingSince` 窗口）时也照说，这样读档时部件晚到几刻不会闪断。缺失满 10 s 就撤。
4. **（中）卡死交接的先后次序。**
   - 座圈被打掉时的顺序：`remove()` → `cookoff(sl, true)` → `TurretWrecks.jam` → `clearTable()`（:400-404）。
   - 卡里写的是 clearTable 和 remove 都撤。如果撤发生在 jam 交接之后，残骸那份就被删掉，要等残骸自己下次说才回来。
   - **建议：**
     - 撤只放在 `clearTable()` 一处，并且只在座圈自己仍持有补重时撤。
     - `jam` 接手时先把座圈的三个补重字段清零，再在同一次调用里说一次载荷。
     - `adoptJammed` 按同一座圈格找残骸（:574 `find(sl, worldPosition, JAM)`），键不变，不会叠加；接管后同样当场说一次。
5. **（中）卡死残骸没有现成的 tick；第 5 段"预计无静态状态"不成立。**
   - `TurretWrecks.onServerTick` 只走 `FLYING` 列表（`TurretWrecks.java:52`、:273-296），卡死残骸不在任何列表里。
   - **建议：**
     - 照 `FLYING` 加一张卡死残骸的弱引用表：`jam` 和 `onEntityJoin`（:333-342，读档后靠标记重新登记）时加入，`onServerStopped`（:345-349）时清空。
     - 用标记里存的船 ID 找船。
     - 第 5 段的静态状态一项按实情改写。
6. **（中）坐标约定要在卡里写死。**
   - c0、c1 必须用 `VsPhysics.centerOfMassInShip`（已加 0.5，和 inducer 里 `tf.getPositionInShip()` 是同一个坐标系，`R/vs2/VsPhysics.java:226-233`），不能用 `VS2ShipOps.centerOfMassInShip` 的原值。用错会差出 0.5 格的力臂：T72 例 Δm ≈ 8 t，约 40 kN·m 的恒定纵倾和横倾偏差。
   - `point` 的枢轴取枢轴格中心（+0.5），也在同一坐标系里。
   - `removed` 先减掉枢轴再算，避免 2.8e7 量级的船坞坐标相减丢精度。纯测试加一组 2.8e7 量级的用例，误差 < 1e-6。
7. **（中）显式撤，不靠 2 秒过期。**
   - 扳手拆残骸（`scrap`）、殉爆崩飞（`blowOff`）、入库前落回（`settleForCapture`）都在同一次调用里撤。落回时残骸的方块回到船坞，若再等 2 秒，这 2 秒里重量算两遍。
   - 2 秒过期只给卸区块、崩溃这类没人能调用的情况兜底。

### 8.2 整合会话要求重点看的几项
**力的大小和作用点**
- 见结论：静止时没有俯仰或横倾偏差。只要满足必改 6，作用点按 `rotation(yaw)` 的约定转，就和炮塔实际转到的位置一致。
- 不计炮俯仰：可以，炮绕自己的枢轴转，力臂很小。
- 按格数比例减重：可以，但分子和分母都只数真正离开船坞的格，即部件里非空气、且不是留位占位格的格；炮在炮实体里，按必改 2 单独算。
- 动态上仍不一样（惯性少了），见下文"惯性缺口"。

**撤力时机**（对照代码逐条核过）
| 路径 | 卡的方案 | 意见 |
|---|---|---|
| 收起 `putBack` 成功 | 撤 | 对；按必改 4 统一放在 `clearTable` |
| 座圈被拆（不是炮火打掉）`remove` | 先放回，再 clearTable | 对 |
| 殉爆崩飞 | 不再说 | 改为当场撤（必改 7） |
| 卡死 `jam` / 接管 | 残骸续说，接管后交还座圈 | 见必改 2、4、5；同一座圈格，不叠加 |
| 扳手拆残骸、`settleForCapture` | 不再说 | 改为当场撤（必改 7） |
| 入库 `ring.disassemble` | 走 putBack | 对；部件未加载时"保持激活"，见必改 3 |
| 卸区块 | 2 秒过期 | 对；Create 卸区块时不调 `remove()`（:391 注释），船整条卸载时物理也停了 |
| 停服 / 换存档 | 挂载不存档 | 对；新增的残骸表要清，见必改 5 |
| 船被删、换 ID 后放出 | 挂载随船消失，新船由座圈重新说 | 对；先满足必改 3 |
| 部件丢失、炮单独回到船坞 | 未提 | 见必改 3、必改 2 |
| 冻结的船 | 跳过，不唤醒 | 对 |

**线程**
- 可行：物理线程只读整条替换的数组；`ConcurrentHashMap` 边改边遍历是安全的；施力只走 `VsPhysics.turretLoad`。
- 物理线程删过期项要用 `remove(key, value)`，不能用 `remove(key)`。否则正好碰上服务端换了一条新的，会把新的删掉，断一刻。

**惯性质量缺口有多严重**
- **对 AI 坦克是必死。**
  - TK-010 记载：T72 的炮塔加炮占 41%（按块数）。激活后惯性质量只剩出生时的 59%，低于判死线 75%（`MixinAIManagerCombatMass` 的 `massDeadline`），约 2 s 判死。TAOV 自己的炮塔实测 7 次全中。
  - 补力不改惯性质量，救不了。
- **对玩家车：** 我查了所有 `inertiaMass` 的调用方（TAOV mixin、AI 地面车、车轮、腿、甲板、舵、吊车、降落伞、轨道过渡），没有按质量判死的逻辑。玩家车只是更"飘"：同样的推力下加速更快，更容易被后坐推动。
- **要不要另开卡：** 不必现在开。PL-023 已把"TAOV 池船重设质量"排进 P3，并写明必须在 AI 坦克用座圈之前解决（PL-023:111、:160）。建议：
  - 在 P3 卡里作为**第一个独立子项**，单独写验收：
    - 照 `GroundTaovTurret.bringUp`，在激活的同一次调用里用 `inertiaMassOrNaN` 量质量，再重设 `initialMass` 和血条跨度（`MixinAIManagerCombatMass.java:181` 的 `noteHpSpan`）；
    - 收起后恢复；
    - 殉爆崩飞算真损失，不恢复。
  - P3 其余部分不得先于它合线。
  - 如果有人要在 P3 之前给 AI 坦克装座圈，就把它单独拆成一张卡。

**验收能不能量化、放宽到多少**
可以量化。建议审卡阶段就把第 4 段改成下面这样（现在改不算删改验收）：
- **第 2 条加一项确定性核对：**
  - 激活后 yaw 0 那一刻，用真 VS 读数算 `effectiveCom(m1, c1, Δm, p)`，与激活前的 `c0` 相距 ≤ 0.01 格；
  - inducer 日志里每个子步的合力 = 说的重量（相对误差 1e-6）。
  - 这一项不受水面晃动影响，能验出坐标系、枢轴和量质量的时机。
- **物理量的容差取"绝对或相对，两者取大"：**
  - 高度差 ≤ max(0.05 格, 0.2 × |B_关补重 − A|)；
  - 两个角各 ≤ max(0.5°, 0.2 × 关补重时的变化)；
  - 每个状态记 40 刻的平均和标准差。标准差超过容差的 1/3 时，先把取样拉长到 200 刻，不放宽容差。
- **第 3 条：** 保留 3 倍。
- **第 4 条加：**
  - 卡死交接前后，每一刻该键都在（无空档）；
  - 炮占 Δm ≥ 10% 的场景，卡死后相对 B ≤ 容差（验必改 2）；
  - `/kill` 部件后 ≤ 10 s 撤（验必改 3）；
  - 扳手拆、`settleForCapture` 当刻撤（验必改 7）。
- **新增地面一条：** 有车轮或履带的船上激活 → 不说载荷（日志），悬挂高度变化 ≤ 0.05 格。容器搭不出履带车，就用纯判断测试，再加整合卡的游戏内检查项。

### 8.3 其他（低，开工时顺手做）
- **重力常数：** AIRC 用 10（`R/airc/game/AircWorld.java:53`），车轮用 9.81（`WheelTuning.java:13`），都没有标出处。第 2 条的吃水对照验不出 2% 的差。开工探查惯性数据是否同步时，顺便量 VS 的重力（反射读 VS 配置，或让一条船自由落体 10 刻），写进第 2 段。
- **第 7 段补一条：** 吊车（`CraneRigLift.java:309` 合计吊重）和降落伞（`DragCanopyEntity.java:300` 按质量算阻力）看不见这份补重；吊起或伞降一条激活了炮塔的船时会比它们以为的重。只记录，不在本卡改。
- **服务端卡顿：** 卡顿超过 2 秒后的第一个子步，载荷会因过期被丢掉，可能断一刻。和 AIRC 同样的取舍，可以接受，写进第 7 段。
- 只改了文档，不涉及构建和部署。

改完第 1、3、4、5、7 段后报本会话，复核卡面后放行；之后的代码审查仍由本会话做。

## 9 改卡对照（执行会话，11-18，第 2 版）
| 审查项 | 改在哪 | 怎么改的 |
|---|---|---|
| 必改 1 有车轮 / 腿不补 | 第 1、2、3、4（第 8 条）、7 段 | `TurretBallast.applies`，每刻重查；水陆两用不补；卡头"不许碰"加 vehicle/wheel |
| 必改 2 炮那份归耳轴 | 第 3 段"谁补哪一份"、第 4 段第 4 条 | 座圈在装炮前量 m1；耳轴自己量、键 = 耳轴格、只在 carried 时说、`disassembleGun` 开头撤 |
| 必改 3 部件缺失 | 第 3 段 `say`、第 4 段第 1、4 条 | 已绑定或缺失 < 200 刻才说，不满足当场撤 |
| 必改 4 交接次序 | 第 3 段"撤 / 卡死交接" | 撤只在 `clearTable` 且仍持有时；`jam` 前座圈先清零，`jam` / `adoptJammed` 当场说 |
| 必改 5 卡死残骸表 | 第 3 段 `TurretWrecks`、第 5 段 | 新增 `JAMMED` 弱引用表，停服清；自检改写 |
| 必改 6 坐标约定 | 第 2、3 段开头、第 4 段第 1 条 | 只用 `VsPhysics.centerOfMassInShip`；枢轴格中心；先减枢轴；2.8e7 用例 |
| 必改 7 显式撤 | 第 3 段、第 4 段第 4 条 | `scrap / blowOff / settleForCapture` 当场撤；过期用 `remove(key, value)` |
| 8.2 验收 | 第 4 段 | 确定性核对、合力日志、容差取大 + 标准差、卡死无空档 / 炮 ≥ 10% / `/kill` / 当场撤、地面一条 |
| 8.2 格数数法 | 第 3 段 | 只数离开船坞的格（非空气、非留位占位） |
| 8.3 重力、吊车 / 伞、卡顿 | 第 2 段末、第 3 段 `GRAVITY`、第 7 段 | 开工量 VS 重力；两条风险已补 |

一处自己加的、请复核：验收第 3 条的"3 倍"基准写死为绝对值（0.05 格 / 0.5°），不用"取大"后的容差——否则容差里含 0.2 × Δ₀，3 倍条件会变成循环定义。
