# TURRET-P5 炮塔激活后给船补上炮塔的重量

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿；审卡结论：修后可开工（第 8 段，必改 7 条，改完由审查会话复核卡面）
- 来源：策划卡 [PL-023](../plans/PL-023-turret-loader-20261118.md) Q10（"P5 在座圈处补等重的力"，:136、:178）；CREW-P3T 卡 Q-T3；整合会话 11-18 派工
- 执行：turret-loader 执行会话；允许替代：无
- 准入：推送 GitHub；能跑容器真客户端（TK-017），且能在容器里让一条 VS 船**不冻结地浮在水上**（现有炮塔场景的船是 `setStatic(true)` 的，见第 7 段）
- 审查：整合会话指定的 Opus 会话（先审卡，再审代码）；不是执行会话
- 基线：`feat/turret-loader@79fb1f10` 之后含 P2b / L1 的整合线（开工时写死提交号）｜分支名：`feat/turret-p5-ballast`
- 部署：本卡不部署；合线后由 Grok 构建部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（炮塔）、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)（TAOV 池船按质量判死、质量读法）、VS 物理规则 `.cursor/rules/vs-physics.mdc`（施力只走 `VsPhysics`）
- 不许碰：Registry ID、网络包、主通道协议；`VsFloodInducer` / `floodLoad` / `airLift` 的行为（AIRC 在用，一条船只有一个水重槽位，不能借）；TAOV 源码与 `ai/ground/body/GroundTaovTurret`；`crew/*`
- 要动的共享文件（**需整合会话登记 vs2 owner**）：`vs2/VsPhysics.java` 只加一个静态方法；新增 `vs2/VsTurretLoadInducer.java`

## 1 目标与玩家可见结果
车体（VS 船）上的炮塔激活后，车不再"变轻"：吃水、前后俯仰、左右横倾和炮塔收起时一样；炮塔转到侧面，车会像真的那样微微偏过去。收起、殉爆崩飞、入库后，这份补上的重量随即消失，不会留下一个凭空压着船的力。

**本卡不解决的**（写清楚，免得误以为做完了）：补的是**重力**，不是**质量**。船的惯性质量和转动惯量仍然少了炮塔那一份——同样的推力下加速更快、被炮后坐和撞击推得更动。TAOV 池船"质量低于出生时 75% 两秒判死"读的是惯性质量（TK-010），**补力救不了它**；AI 坦克用座圈前仍要另做"重设满血质量"（TK-010 的 `rebaseline` 路子），不在本卡。

## 2 已证事实（文件:行号；R = `src/main/java/com/yourname/radaraddon`）
- 炮塔激活 = 炮塔方块从船坞里移走、变成构件实体（`R/turret/TurretAssembler.java`）；VS 按船坞里的方块算质量，所以这些方块的质量从船上消失（P1 卡第 7 段；T72 例约 41%，TK-010）。耳轴把 CBC 炮装成炮实体时，炮件方块同样离开船坞。
- 船的真实质量只能用 `VsPhysics.inertiaMassOrNaN(ship)`（`R/vs2/VsPhysics.java:104`，读不到返回 NaN）；`VsPhysics.mass` 在 VS 2.3 恒为 100000（TK-010 无效试法）。重心：`VsPhysics.centerOfMassInShip(ship)`（`:231`，船坞坐标，已加半格）。
- 现成的同类做法：`R/vs2/VsFloodInducer.java`——服务端每刻说一次"重量（牛顿）+ 作用点（船坞坐标）"，物理线程每个子步按当步姿态施一个向下的力和对重心的力矩；船冻结时跳过、不唤醒；超过 2 秒没人再说就丢掉；`setAttachment` 挂在船上、不存档。入口 `VsPhysics.floodLoad`（`:554`）。它每条船只有**一个**槽位，AIRC 在用。
- 重力常数：AIRC 用 `GRAVITY = 10.0`（`R/airc/game/AircWorld.java:53`）。本卡用同一个数，是否与 VS 自己的重力一致由第 4 段第 2 条的吃水对照来验（不一致就会差出来）。
- 座圈已有的状态与时机：激活在 `TurretRingBlockEntity.toggle`（装配成功后依次让耳轴装炮）；收起 `putBack`；殉爆 / 卡死 `cookoff`；被入库 `disassemble`；清表 `clearTable`。卡死残骸是去掉主人的同一个部件实体，标记在实体持久数据 `TurretWreck` 里，飞行由 `TurretWrecks` 的服务端 tick 推进（TK-022）。
- 抄来的不变量：VS 物理业务只走 `VsPhysics`（AGENTS、vs-physics 规则）；物理线程回调里不碰世界、不扫方块；事件 / tick 类型用顶层类；新增静态状态停服要清。
- **没证实、开工第一步要探查的**：VS 在方块被移走的**同一次调用**里就更新 `getInertiaData()`，还是要等下一刻。TK-010 的 `bringUp` 是"同一调用里量质量再重设"，说明当时是同步的，但那是 TAOV 炮座的路径，本卡的路径要自己量一次。

## 3 设计（定死）
**新增**
- `vs2/VsTurretLoadInducer implements ShipForcesInducer`（顶层类，照 `VsFloodInducer` 写）：
  - 一条船可以有多份载荷：`ConcurrentHashMap<Long, double[]>`，键 = 座圈的 `BlockPos.asLong()`，值 = `{重量 N, x, y, z（船坞坐标）, 时间戳}`，整条替换、不原地写。
  - `applyForces`：对每份未过期（2 秒）的载荷施 `(0, −w, 0)` 的力和 `arm × F` 的力矩，`arm` 用当步姿态算；`physShip.isStatic()` 时整个跳过；不唤醒船。异常只记一次日志。
  - `getOrCreate / peek` 同 `VsFloodInducer`；不存档。
- `VsPhysics.turretLoad(@Nullable Object ship, long key, double weightNewtons, double x, double y, double z)`：重量 > 0 写入 / 刷新，≤ 0 或非有限值删掉这一份；返回 false = 船没加载。只加这一个方法。
- `turret/TurretBallast`（顶层类，**纯 Java**，可离线测）：
  - `static double[] removed(double m0, double[] c0, double m1, double[] c1)` → `{Δm, cx, cy, cz}`：移走部分的质量 `Δm = m0 − m1` 和它的重心 `(m0·c0 − m1·c1) / Δm`；任一输入非有限、或 `Δm ≤ 0.5` kg → null（不补）。
  - `static double[] point(double[] comBuilt, double[] pivot, double yawDeg)`：搭建时的重心绕枢轴竖轴转 `yawDeg`（与 `TurretRingBlockEntity.rotation` 同一约定）后的船坞坐标。
  - `static double weight(double massKg, int blocksNow, int blocksAtActivation)`：`10.0 × massKg × blocksNow / blocksAtActivation`，夹在 0 到满重之间。
  - `static double[] effectiveCom(double m1, double[] c1, double dm, double[] p)`：`(m1·c1 + Δm·p) / (m1 + Δm)`，验收和日志用。

**修改 `TurretRingBlockEntity`**
- 激活（`toggle` 成功分支）：装配前读 `m0 / c0`；装配成功且各耳轴装完炮之后读 `m1 / c1`；`TurretBallast.removed` 得到 `ballastMass`、`ballastCom`（搭建朝向下的船坞坐标）和 `ballastBlocks`（激活时部件的非空气格数）。不在船上、或读不到质量 → 三者清零，WARN 一次，不补。若探查发现惯性数据不是同步更新：改成激活后第 2 刻再读 `m1 / c1`，这两刻里不补（写进第 6 段）。
- 每个服务端 tick、激活且 `ballastMass > 0`：`VsPhysics.turretLoad(ship, pos.asLong(), TurretBallast.weight(...), TurretBallast.point(ballastCom, pivot, yaw()))`。部件里被打掉的格减少时重量按比例减（单格质量读不到，按格数比例是近似，写明）。
- 撤掉：`putBack` 成功、`clearTable`、`remove()` 里各调一次 `turretLoad(ship, key, 0, …)`；漏调时靠 2 秒过期兜底。
- 存档：座圈方块实体新增键 `TurretBallastMass`（double）、`TurretBallastCom`（3 个 double）、`TurretBallastBlocks`（int），只追加；读档后下一刻继续说载荷（挂载不存档，由座圈重新说）。旧档没有这些键 = 0 = 不补（已激活的旧炮塔要收起再激活一次才开始补，写进第 6 段和部署说明）。
- 炮俯仰带来的重心移动不计（炮绕自己的枢轴转，力臂小）。

**修改 `TurretWrecks`**
- 卡死（`jam`）：把 `ballastMass / Com / Blocks` 和当时的 `yaw` 抄进残骸标记（新键 `BMass`、`BCom`、`BBlocks`）；服务端 tick 里对仍在船上的卡死残骸继续说同一份载荷（键仍用原座圈格）。新座圈接管（`adoptJammed`）时把这三个值交还座圈。
- 崩飞（`blowOff`）、扳手拆解（`scrap`）、入库前落回（`settleForCapture`）：不再说 → 载荷消失。崩飞的炮塔离开了船，不该再压着它。

**数据流**：服务端线程每刻说一次；物理线程每子步施力；两边只通过整条替换的数组交换。客户端零改动。
**网络**：无。**注册 ID**：无。
**明确不做**：补惯性质量 / 转动惯量；TAOV 池船的满血质量重设；单独耳轴（不在炮塔里）在船上装炮后的补重；按每格真实质量减重；浮力 / 阻力的任何改动。

## 4 验收（不许删改；要改先在卡上申请）
1. **纯测试**（`tools/ai/turret/test_turret_pure.sh`，真 `TurretBallast` 类）：
   - `removed`：已知两块质量和位置，移走一块 → 算回它的质量和重心（误差 < 1e-9）；`Δm ≤ 0.5`、NaN、m1 > m0 → null；
   - `point`：转 0 / 90 / 180 / −90° 四个角度；
   - `effectiveCom(m1, c1, Δm, point(com, pivot, 0))` = `c0`（激活前的重心，误差 < 1e-9）——"补完之后等效重心回到原处"的代数证明；
   - `weight`：满格 = `10 × Δm`，半数格 = 一半，0 格 = 0，格数超出不超过满重；
   - 变异 ≥ 5 全杀（至少含：重心公式少乘质量、转角符号反、重量不随格数减、`Δm` 阈值去掉、重力常数改掉）。
2. **容器：吃水与姿态**（不冻结的船浮在水池里，炮塔偏离船中线搭、带一门炮；每个状态等船稳定后取 40 刻平均）：
   - 量三样：船上参考点的世界高度（吃水）、俯仰角、横倾角；
   - 状态 A 炮塔收起；B 激活、yaw 0；C 激活、yaw 90；D 再收起；
   - 期望：B 相对 A 高度差 ≤ 0.05 格、两个角各 ≤ 0.5°；D 相对 A 同样；C 相对 B 的角度变化方向与"重心移向炮塔转去的一侧"一致（日志打出预期方向和实测）；
   - 日志打出 `m0、m1、Δm、重心、每刻说的重量和作用点`。
3. **回归（旧代码上失败）**：同一场景关掉补重（改错版本：不调 `turretLoad`）→ B 相对 A 的高度差或角度至少一项超过第 2 条容差的 3 倍。贴两组数。若船的浮力模型使差值达不到 3 倍（炮塔占比太小），加重炮塔到占全船质量 ≥ 25% 再测，并写明。
4. **撤掉**：
   - 收起后下一刻，`VsTurretLoadInducer` 里该键不存在（日志）；
   - 殉爆崩飞（有弹药）后同上；
   - 座圈被打掉、无弹药（卡死）：载荷仍在，船的高度 / 角度相对 B 不变（≤ 容差）；新座圈接管后仍在；用扳手把卡死残骸拆掉后消失；
   - `TurretWrecks.settleForCapture` 之后消失；
   - 停止调用（模拟座圈区块卸载）2 秒后消失。
5. **多炮塔**：一条船两座炮塔都激活 → 两份载荷各自存在、互不覆盖；收起其中一座只少一份。
6. **冻结的船**：`setStatic(true)` 的船上激活 → 不唤醒（激活前后 `isStaticNow` 都为真），无异常。
7. **读档**：激活状态存档重进 → 载荷在座圈首刻恢复，重量和作用点与存档前相同（差 < 1e-6）。
8. **不退化**：现有容器全套（基线写开工时的通过数）、`--mutate` 全杀。
- 游戏内检查项（交整合卡清单）：履带车（地面，不是水）激活炮塔前后悬挂高度；高速转炮塔时车身晃动是否自然；专用服上同样生效（`VsPhysics` 的专用服路径）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（容器测试模组的 javac；整模组 gradle 编不了则照实写）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴两组数）
- [ ] 无吞异常；新增静态状态在停服 / 换存档时清理（预计无静态状态：挂载在船上、不存档）
- [ ] 协议 / 注册 ID：未改；存档键：座圈 +3、残骸标记 +3（只追加）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`；容器里没有当前整合线时请整合会话代跑并写明）
- [ ] 没有违反相关技术卡的不变量；`vs2/` 的两处改动已由整合会话登记

## 6 结果（执行者填）

## 7 风险与未知
- **容器里要先搭出"会浮的船"**：现有炮塔场景的船是冻结的（`tools/ai/turret/realgame/TurretGameTest.java.txt:261`），容器的 `VsPhysics` 是替身（只有坐标换算）。本卡要在替身里加 `inertiaMassOrNaN / centerOfMassInShip / turretLoad`（走 VS 自己的 API）并把真 `VsTurretLoadInducer` 编进测试模组，还要在平坦世界里挖一个水池。VS 2.3 的浮力在软件渲染的容器里是否正常、船能否稳定到 0.05 格的精度，没试过；稳定不到就把容差放宽并在卡上申请，不自己改验收。
- 惯性数据是否同步更新（第 2 段末）：决定激活那一刻能否量到 `m1`。
- 重力常数 10 是否就是 VS 用的值：第 2 条会验出来；不是的话改常数并写明来源。
- 按格数比例减重是近似：炮塔被打掉的是重装甲块时，补的重量偏大。
- 力矩用"对重心的力臂"算，重心取的是物理线程当步的 `positionInShip`——炮塔激活后船自己的重心已经移了，这正是要补的；但若别的东西同时大改船体（比如同一刻还有别的构件拆装），`m0 / m1` 的差会把别人的质量变化也算进来。激活在座圈自己的 tick 里同步完成，窗口很小，仍记为风险。
- 不解决惯性质量（第 1 段）：玩家可能觉得"开火后坐让车晃得比收起时厉害"。若用户要求连惯性一起补，需要换方案（在船坞里留等质量的隐形配重方块，涉及新方块和 VS 质量登记），另开卡。
- TAOV 池船判死不受本卡影响（第 1 段）——接 AI 坦克前必须另做。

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
