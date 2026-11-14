# AR-1 软管加油纯计算核心：管形物理、卷盘、对接窗口、输油记账、灯

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审通过（r4：Fable 增量审查通过；审查第 1 条"发动机耗油时永不加满"已在合并前修掉）
- 来源：策划卡 [PL-018](../plans/PL-018-aerial-refuel-20261112.md)（第 4 段方案 A、第 6 段 AR-1、第 7 段 11-13 拍板）
- 执行：Claude Opus 5.5 / 高；允许替代：无
- 准入：执行者必须能推送 GitHub、本机有 `javac`（离线测试）；不需要 Gradle / 进游戏
- 审查：Claude Fable 5.1 / 最高（架构 A）；不是执行会话
- 基线：`feat/aerial-refuel`@40a1c3de2｜分支名：`feat/aerial-refuel`
- 部署：本卡不部署（纯计算 + 离线测试，无注册、无资源、不进游戏）
- 相关技术卡：TK-015（船锚点）、TK-008（游戏尺度速度）、TK-006（AI 只经持杆接口，本卡不涉及）
- 不许碰：任何已有类；主通道；Registry / NBT / SavedData；VS 物理线程 5 类、`CraneLiftOps`、`ordinance_tel/OrdinanceTelNest*`、`wingman/*`

## 1 目标与玩家可见结果
把 PL-018 的全部判定做成不依赖游戏类的纯计算，后面 AR-2～AR-5 只"喂数据、用结果"。本卡没有玩家可见结果；它保证：
- 软管形状：速度为零时整根垂直下垂，越快越往后拖（用户 11-13 "根据速度 无速度就垂直"）；转弯、变速有滞后和小幅摆动，必定回稳；俯冲、坠落、横滚翻转都不出 NaN、不对折、不瞬移；
- 对接：两机都以 105 m/s 飞（一拍各走 5 格多）也能按"相对运动"准确接住，接住后正常推入输油、退出拉脱，太快弹开、飞歪脱开；
- 输油：任何时刻油只在两个缓冲之一（或明确记账的"待退"里），总量不变，任何流体都可以（一次一种）。

## 2 已证事实
- 坐标约定（全卡统一）：所有向量都在**加油机船坞坐标系**（加油机的本地系，单位 = 格 = 米，秒）。调用方（AR-3）用 `VsPhysics` 把世界量换进来：受油管尖位置与朝向、两机在这些点的速度、世界重力方向。两机同速平移在本系里相互抵消，正是 TK-015 规则 1 要的"跟船画"——客户端拿同一组本地量、按渲染变换画，不会落后。
- 可复用做法：`DragChuteMath`（纯、`double[]` 向量、静态方法、顶层类、`HUD_*` 用 `int` 常量表示状态、javac 离线测试）；`DragCanopyEntity.easeDrawn` 的客户端指数平滑（AR-4 用，本卡不碰）。
- TK-015 不变量：船上画出来的东西按 shipId + 船坞坐标传、客户端每帧解析；无效试法 = 发世界点、客户端外推。本卡所有输出都是加油机本地量，天然满足。
- TK-008：喷气机约 105 m/s、螺旋桨约 60 m/s，本卡的速度常数按这两个点标定。
- PL-018 的危险点（第 3 段）：①同一拍读到的两船位置可能差一个物理帧（约 1.7 格假位移，AR-0 实测）；②卡服时一拍相对位移变大；③任一端消失必须干净断开、油量守恒。本卡用"相对轨迹穿过锥套口平面"和"速度差算接近速度"对付①②，用 `settle` 一次成交 + 待退记账对付③。
- 审卡（Fable，r1 → r2）离线复算：标定表与单调性成立、不可伸长成立、`ω·DT` 稳定、无施力无游戏 import；r1 的阻断问题见第 7 段"r1 审卡改动"。

## 3 设计（定死）
新包 `com.yourname.radaraddon.refuel`，七个顶层类型（六个 `public final class` + 一个 `public interface RefuelTank`），全是静态方法 + 小的可变状态对象，不 import 任何 Minecraft / Forge / VS / JOML 类；向量一律 `double[3]`；**状态 / 结果一律 `int` 常量**（照 `DragChuteMath.HUD_*`，不用嵌套枚举或嵌套类）。常数都是起步值，`public static final`，AR-0 实测后回填。

### 3.1 `HoseShape`：管形（静态平衡 + 解析形状）
- 受力：重力沿 `g`（单位向量，本地系里的"世界向下"）；气动阻力沿 `−v̂`、大小 ∝ v²（`v` = 加油机在出管口处的对空速度，本地系；无风）。
  - 阻力向量 `d = −v·|v|`（指向后方，模 = v²）。
  - **俯冲限幅**：`d` 沿 `−g`（向上）的分量最多 `UP_MAX = 0.8·V45D²`。这样锥套和每格管的合力永远带向下分量，管子不会在某点合力为零而对折（坠落 / 垂直俯冲时管子照样垂在下方，不会翻到上方）。
  - 锥套集中载荷 `A = WD·g + (WD / V45D²)·d`；每格管的分布载荷 `B = WH·g + (WH / V45H²)·d`。
  - 常数：`WD = 1.0`、`WH = 0.06`（20 格管重 1.2 个锥套）、`V45D = 28`（锥套阻力 = 重力的速度，m/s）、`V45H = 40`、`SEGMENTS = 24`、`L_MAX = 20`。
- 形状（不迭代、不累积）：离锥套 `s` 格处管子的走向 = `normalize(A + B·s)`。从出管口 `E` 起逐段积分：第 i 段中点 `s = L − (i + ½)·L/N`，`P[i+1] = P[i] + dir(s)·L/N`。
  - `static double[][] free(double[] exit, double[] v, double[] g, double len)` → N+1 个点（入参是速度 `v`，函数内算 `d` 和限幅）；`len ≤ 1e-6` 时全部等于出管口。
  - 速度为零：`d = 0`，处处 `dir = g` → 垂直下垂，末点 = `E + g·L`（`g` 为单位向量时精确）。
  - 标定（`g = (0,−1,0)`、平飞、L = 20，起步值已算过、审卡复算一致）：锥套比出管口低 0 m/s 20 格（垂直）、10 m/s 19.9、25 m/s 16.7、40 m/s 10.3、60 m/s 5.1（约 15°，KC-130 照片的样子）、105 m/s 1.7 格。
  - 有了限幅，`A + B·s` 的竖直分量 ≤ −0.2·WD，模不会到零；仍留兜底：模 < 1e-9 时用 `g`。
- 已对接：`static double[][] attached(double[] exit, double[] tip, double[] v, double[] g, double len)`：先按 `len` 算 `free`，再把第 i 点加上 `(tip − P[N])·i/N`（线性剪切，两端精确落在出管口和受油管尖，中间保留同样的下垂趋势）。
- `static double[] axis(double[][] pts, double[] g)`：最后一段的单位方向 = 锥套口朝向（从吊舱指向锥套外）；最后一段长度 < 1e-9（`len = 0`）时返回 `g`。
- `static double chord(double[][] pts)` = `|P[N] − P[0]|`。
- **触地平铺** `static double[][] floor(double[][] worldPts, double floorY, double radius, double[] horiz)`（AR-4 / AR-3 换到世界系后调用；`horiz` = 世界水平面里的铺开方向，调用方给阻力方向的水平分量，没有水平分量时给加油机机尾方向的水平分量）：沿原形状找第一次低于 `floorY + radius` 的弧长 `s*`（段内线性插值），弧长 ≤ `s*` 的点不变，之后的点 = 触地点 + `horiz·(弧长 − s*)`、高度 = `floorY + radius`。总弧长不变，没有点重叠。`horiz` 在函数内归一化；模 < 1e-9 时原样返回、不平铺。另给 `static boolean grounded(double[][] worldPts, double floorY, double radius)`：锥套（末点）在地上 → 调用方不许对接。

### 3.2 `HoseSwing`：滞后与摆动（阻尼弹簧，固定步长）
- 状态对象 `HoseSwing`：`double[] v, vVel, g, gVel, gDir`（本地系）。`reset(vTarget, gTarget)`：状态直接等于目标、速度清零、`gDir = normalize(gTarget)`（放管开始、重进世界时）。目标含 NaN / 无穷时丢弃、沿用上一拍的有效目标（代码审查：一拍 NaN 会永久污染状态）。
- `step(vTarget, gTarget)`：每服务器 tick 一次，固定 `DT = 0.05`，对 `v`、`g` 各做一次半隐式欧拉：`vel += (−ω²(x − x*) − 2ζω·vel)·DT; x += vel·DT`。`OMEGA = 2.5`（rad/s，周期约 2.5 s）、`ZETA = 0.55`。`ω·DT = 0.125`，远在稳定区内；**不用真实时间步**（卡服只会让摆动变慢，不会发散）。
  - **平滑的是速度 `v`，不是 `d`**：`d` 跟 v² 走，低速段极敏感、高速段饱和，直接平滑 `d` 会在 60→0 时过零超调、把锥套甩到吊舱前方（审卡算出 7.9 格）；平滑 `v` 时同一突变只让锥套前摆约 1 格，符合"急停时管子惯性前甩一点"的直觉。
  - `g` 平滑后**归一化、限速再用**：`|g| ≥ G_MIN = 0.2` 时目标方向 = `g/|g|`，否则目标 = 上一拍 `gDir`；`gDir` 每拍朝目标最多转 `G_TURN_MAX = 5°`（20 格管末端约 1.75 格/拍）。目标与 `gDir` 正好反向（夹角 > 179.9°）时绕固定的垂直轴转：`gDir × (0,0,1)`，模 < 1e-6 时改用 `gDir × (1,0,0)`。横滚 180° 时管子按限速匀速转过去，不会一拍翻到另一侧、也不会除零（只靠 `G_MIN` 沿用会在 `|g|` 回到 0.2 的那一拍整根翻 40 格——r2 复审算出）。
- 读数：`double[] shapeV()` 返回平滑后的 `v`，`double[] shapeG()` 返回 `gDir`。管形一律用这两个：加油机横滚时 `g` 在本地系里转，平滑后的 `gDir` 慢半拍 → 管子先跟机身歪、再摆回竖直；变速时 `v` 慢半拍 → 管子慢慢抬起 / 落下。

### 3.3 `RefuelReel`：卷盘状态机
- 状态 `int` 常量 `STOWED = 0`、`PAYING_OUT = 1`、`TRAILING = 2`、`CONTACT = 3`、`REELING_IN = 4`；字段 `state`、`units`（0..400 的整数，`len = L_MAX·units/400`）、`cooldown`（tick）。
- 放管每拍 `units += 4`（100 拍放满，**不用浮点累加**）；收管每拍 `units −= 5`（80 拍收完）；到头钳位。
- `toggle()`（HUD 键 / 红石脉冲同一入口）：`STOWED` / `REELING_IN` → `PAYING_OUT`；`PAYING_OUT` / `TRAILING` / `CONTACT` → `REELING_IN`（`CONTACT` 先 `disconnect()`）。
- `tick()`：放满 → `TRAILING`；收完 → `STOWED`；`cooldown > 0` 时递减。
- `CONTACT` 期间 `units = 400`（卷盘保持满长；画面上的松弛由 `attached` 处理）。
- **任何速度都能放管**（第 7 段拍板，删掉 25 m/s 门槛）。
- `connect()`：`TRAILING` → `CONTACT`。`disconnect()`：`CONTACT` → `TRAILING`，`cooldown = COOLDOWN = 40`（2 s 内不许再接、红灯）。`bounce()`：`cooldown = COOLDOWN`（被弹开，状态不变）。
- **加满自动脱开**（r4，用户 11-14 "加满自动脱开吧"）：`noteFlow(boolean pushedIn, int podSimDrain, int probeSimFill)`，接上后每拍调用一次，两个 sim 值**取 `settle` 之前的**（和 `settle` 用的同一组数）。`CONTACT`、推入够（`hold` 返回 `TRANSFER`）、吊舱有油可给（`podSimDrain > 0`）的拍子进一个 `FULL_TICKS = 40` 拍（2 s）的滑动窗口；窗口满 40 拍且受油管平均每拍能收的量 < `FULL_TRICKLE = 10` mB（输油速率的十分之一，每秒 0.2 桶）→ 返回 true，调用方 `disconnect()` 并报原因 `DockWindow.DROP_FULL = 25`。不满足前提的拍子清空窗口：加油机没油永不自动松（仍挂着、琥珀灯）。窗口在 `connect` / `disconnect` / `restore` 清空。用平均而不是"连续 40 拍收 0"：受油机发动机一直耗一点油时，受油管每拍都能收进一点，按"收 0"永远等不到加满（r4 审查第 1 条）。（登记，代码审查第 10 条：`disconnect()` 在非 `CONTACT` 时也置冷却；`restore()` 清零冷却。）

### 3.4 `DockWindow`：接住、保持、脱开
输入全在加油机本地系；`tankerId`、`receiverId` 为船 id（0 = 不在船上，是世界里的方块）。
- 接住 `static int capture(...)`，参数：锥套口上一拍 `m0` 与这一拍 `m1`、这一拍口朝向 `a`、受油管尖上一拍 `p0` 与这一拍 `p1`、受油管朝向 `f`（单位）、相对速度 `vRel`（= 受油管尖处受油机速度 − 锥套处加油机速度，由两船速度算，**不用位置差**）、`tankerId`、`receiverId`、卷盘 `state` 与 `cooldown`、`drogueGrounded`。返回 `CAP_NONE = 0` / `CAP_CONTACT = 1` / `CAP_BOUNCE = 2`。判定顺序：
  1. `state != TRAILING`、`cooldown > 0`、`drogueGrounded`、`tankerId != 0 && receiverId == tankerId`（同一条船；两个都是 0 = 两个世界方块，允许）→ `NONE`。
  2. **相对轨迹穿过锥套口平面**：`r0 = p0 − m0`、`r1 = p1 − m1`，要求 `r0·a > 0 ≥ r1·a`（上一拍在口外、这一拍到了口内，从口这一侧进）；穿点 `r = r0 + t(r1 − r0)`，`t = r0·a / (r0·a − r1·a)`；穿点离轴距离 `|r − a(r·a)| ≤ R_CAPTURE = 1.2`。不满足 → `NONE`。（这样接住那一拍管尖正好在锥套接头上，推入量从 0 起算；只看当前点或只用当前锥套位置会漏掉一拍穿过去的、或锥套自己在摆的情况。）
  3. `f` 与 `−a` 夹角 > `ANGLE_IN = 30°` → `NONE`。
  4. 相对速度 `vr = vRel − (m1 − m0)/DT`（再减去锥套自己的摆动速度——摆动是算出来的，不带同拍噪声；代码审查第 9 条：否则锥套摆到静止的管尖上永远接不上）；接近速度 `closure = vr·(−a)`：`< V_MIN_IN = 0.3` → `NONE`；`> V_MAX_IN = 5.0` 或 `|vr| > V_MAX_HOLD = 5.0`（侧向掠过）→ `BOUNCE`；其余 → `CONTACT`。
- 保持 `static int hold(...)`，每 tick 一次，参数：出管口 `E`、受油管尖 `p`、当前平衡形状（`free(E, v, g, L_MAX)`）的弦长 `trailChord` 与弦向 `c`（单位）、`vRel`、`bothPresent`、`wasTransferring`。返回 `HOLD = 10` / `TRANSFER = 11` / `DROP_GONE = 20` / `DROP_FAST = 21` / `DROP_FAR = 22` / `DROP_NEAR = 23` / `DROP_ANGLE = 24`。判定顺序写死：
  1. `!bothPresent` 或 `p` 含 NaN → `DROP_GONE`；
  2. `|vRel| > V_MAX_HOLD` → `DROP_FAST`；
  3. `|p − E| > trailChord + FAR_MARGIN (0.5)` → `DROP_FAR`（退出拉脱）；
  4. `|p − E| < CHORD_MIN = 12` → `DROP_NEAR`（太近）；
  5. `p − E` 与 `c` 夹角 > `ANGLE_HOLD = 35°` → `DROP_ANGLE`；
  6. 推入量 `push = trailChord − |p − E|`：`wasTransferring ? push ≥ PUSH_OFF (0.5) : push ≥ PUSH_ON (1.0)` → `TRANSFER`，否则 `HOLD`（滞回，不抖）。
  - 任何 `DROP_*` 调用方都执行 `RefuelReel.disconnect()`。
  - 变速时只有 `c`、`trailChord` 跟着平衡形状变（60→40 m/s 弦向转约 16°），35° 有余量。

### 3.5 `RefuelTransfer`、`RefuelTank`、`RefuelLamp`
- `RefuelTank`：顶层 `public interface`，不依赖 Forge：`int simDrain(int max)`、`int drain(int max)`、`int simFill(int amount)`、`int fill(int amount)`。AR-3 用**方块自己的内部油箱**实现（不是对外的流体能力面，后者可能只出不进或带过滤）；"同一种流体"的判断由实现方在 `simFill` / `fill` 里做（受油管缓冲非空且流体不同 → 返回 0）。
- `static int amount(int podSimDrain, int probeSimFill, int rate)` = `max(0, min(rate, podSimDrain, probeSimFill))`。
- `static int[] settle(RefuelTank pod, RefuelTank probe, int rate)`：`n = amount(pod.simDrain(rate), probe.simFill(rate), rate)`；`drained = pod.drain(n)`；`filled = probe.fill(drained)`；`back = drained − filled`；`returned = back > 0 ? pod.fill(back) : 0`；`stranded = back − returned`。返回 `{filled, returned, stranded, overrun}`（代码审查第 8 条：油箱多给 / 多收不再静默钳掉，记账按油箱实际报的量走，越界量放 `overrun`，非零调用方打错误日志）。`stranded > 0` 时调用方把它记在吊舱方块的"待退"字段（下拍先退）并打一行错误日志——**不吞、不丢**。
- 常数：`RATE = 100` mB/tick（每秒 2 桶）、`BUFFER = 4000` mB。任何流体都可以，不做燃油过滤。
- `RefuelLamp.of(int state, int cooldown, boolean transferring)` → `OFF = 0`（留给以后）/ `RED = 1` / `AMBER = 2` / `GREEN = 3`：`STOWED` / `PAYING_OUT` / `REELING_IN` / `cooldown > 0` → 红；`TRAILING` 或 `CONTACT` 未输油 → 琥珀；`CONTACT` 且在输油 → 绿。

### 3.6 明确不做
注册、方块、实体、网络、渲染、HUD、`VsPhysics` 调用（AR-2～AR-5）；对任何船施力；软管与机身碰撞；锥套损坏；AI；离心效应。

## 4 验收（不许删改；要改先在卡上申请）
全部在 `tools/ai/test_aerial_refuel.py`：javac 编译**真实生产类**跑断言，外加变异（改生产源码的副本，必须被抓到）。
- 管形
  - 速度 0 → 所有点 x、z 等于出管口，末点 = 出管口 + (0, −L, 0)（误差 1e-9）。
  - 平飞 60 / 105 / 25 / 10 m/s：锥套低于出管口分别在 4–6.5 / 1.2–2.4 / ≥15 / ≥19 格，且 0→105 m/s 每 5 m/s 一档单调变浅；末段角度随速度单调变平。
  - 任意速度、任意单位 `g`：相邻点距离 = L/N（不可伸长），总长 = L（误差 1e-9）；`len = 0` 全部等于出管口、`axis` 返回 `g`。
  - 加油机横滚 90°（本地系里 `g = (−1,0,0)`），零速：管子沿本地 −x 伸出（仍是世界向下）。
  - 俯冲 / 坠落：速度沿 `g` 从 0 扫到 60 m/s（每 0.5 m/s 一档），再叠加 ±1 m/s 侧向分量各扫一遍：无 NaN；相邻点夹角 < 90°（不对折）；锥套始终低于出管口；相邻两档末点位移 ≤ 1.5 格（连续）。
  - `attached`：首点 = 出管口、末点 = 受油管尖（误差 1e-9）。
  - `floor`：零速、出管口离地 5 格：前 5 格竖直、余下 15 格沿 `horiz` 平铺在 `floorY + radius`，总弧长 = L（误差 1e-6），没有两个点重合；全在地面以上时不变；`grounded` 正确。
- 滞后与摆动
  - 现实加速（≤ 10 m/s²）：0→60 m/s 斜坡，锥套单拍位移 ≤ 0.45 格（复算最大约 0.36 格，在 26 m/s 附近）；最后 200 tick 内离平衡 < 0.05 格。
  - 突变 0→60、60→0、0→105、105→0：无 NaN，有界；60→0 时锥套沿飞行方向最多越过出管口 2 格；平滑后的速度超调 ≤ 25%（量的是 `|shapeV|` 相对目标）。
  - 零速横滚 0→180°、170°、150° 一拍突变：无 NaN；`|shapeG| = 1`；锥套单拍位移 ≤ 2 格；最终回到新的竖直方向（误差 < 1e-3）。
  - 1000 tick 随机目标序列（固定种子，速度 0–105、`g` 任意单位向量）：状态始终有界、无 NaN。
- 加满自动脱开（r4 用户 11-14 追加；F2 / F8 随审查第 1 条改为"窗口平均"）：推入、有油、收不进连续 40 拍——第 40 拍才松开（F1）；发动机每拍耗 0 / 5 / 9 mB 时第 40 拍松开、每 10 拍耗 50 的不均匀耗油也松开、仍在收 100 / 40 / 10 / 11 mB 时永不松、加满后在 2 s 内松开（F2）；发动机每拍耗 3 mB 的整次加油：加满后 2 s 内松开、总量不变（F8）；加油机没油永不松（F3）；没推入够不计（F4）；没接上不计（F5）；松开后 `TRAILING`、红灯、冷却 40、计数清零，原因码独立（F6）；整次加油（受油管缓冲 300 + 油箱 700、每拍抽走 40）：加满后 2 s 内松开，总量不变（F7）；油箱报 `Integer.MAX_VALUE` 时不会溢出误判（F2，r4 复审第 1 条）；变异"不等 2 秒""没油也松""只认完全收 0""没推入也计""松开后窗口不清""旧样本不出窗口"必须被抓到。
- 卷盘：放管恰好 100 tick 到 20 格进 `TRAILING`（`len` 精确等于 20）；收管 80 tick 回 `STOWED`；`CONTACT` 时 `toggle` 先断开再收；零速也能放管（回归：25 m/s 门槛不存在）；`CONTACT` 期间 `len = 20`。
- 对接
  - **全程**：受油机从锥套口后 5 格以 1.3 m/s 接近 → 穿过口平面那一拍 `CONTACT` → 推入 < 1 格时 `HOLD` → ≥ 1 格 `TRANSFER` → 退回 → 拉过 `trailChord + 0.5` 时 `DROP_FAR`；中途不得出现其他 `DROP_*`。分别在两船都以 60、105 m/s 同向飞（世界坐标每拍各走 3–5 格多，换到加油机本地系）下跑。
  - 一拍穿过锥套口（`p0` 在口外 1 格、`p1` 在口内 1 格）→ `CONTACT`；**变异"只看当前点（距离判定）"必须被抓到**。
  - 锥套自己在摆（`m0 ≠ m1`）、管尖不动但相对轨迹穿过口平面 → `CONTACT`；**变异"只用 `m1`"必须被抓到**。
  - 位置带 ±1.7 格同拍噪声、速度不带噪声：接近速度判定不受影响；**变异"用位置差当速度"必须被抓到**。
  - 接近 6 m/s → `BOUNCE` 且 `cooldown = 40`，40 tick 内再次满足条件也不接（**变异"去掉冷却"必须被抓到**）；侧向 20 m/s 掠过 → `BOUNCE`；夹角 31° → `NONE`；从口的背面穿过 → `NONE`（**变异"去掉入口侧判定"必须被抓到**）；同一条船 → `NONE`（**变异"去掉同船检查"必须被抓到**）；两个 id 都是 0 → 可以 `CONTACT`；`PAYING_OUT` 时 → `NONE`；锥套在地上 → `NONE`。
  - 零速垂直挂管、受油管朝上从下方以 1 m/s 接近 → `CONTACT`（口朝下也能接）；朝前的受油管从后方接近 → `NONE`。
  - `hold`：推入 1.0 → `TRANSFER`；`wasTransferring` 时回到 0.7 仍 `TRANSFER`，0.4 → `HOLD`；不在输油时 0.7 → `HOLD`（**变异"去掉滞回"必须被抓到**）；拉到 `trailChord + 0.6` → `DROP_FAR`；11.9 → `DROP_NEAR`；偏 36° → `DROP_ANGLE`；相对速度 5.1 → `DROP_FAST`；一端不在（`p` 为 NaN）→ `DROP_GONE`（优先于其他所有）。
  - 对接中速度 60→40 m/s 斜坡（`c` 转约 16°）：受油管尖在加油机本地系里不动、起点在 60 m/s 平衡弦线上、已推入 1 格——全程不脱开。
- 输油记账
  - `amount`：直接断言等于 `min(rate, sd, sf)`；任一入参为负 → 0（**变异"按 rate 不看能力"必须被抓到**）。
  - `settle` 1000 tick 随机（固定种子，正常油箱）：每拍吊舱 + 受油管 + 待退之和不变、都不为负、都不超容量。
  - "坏受油管"（实际 `fill` 少于 `simFill`）：差额 `returned` 回到吊舱，总量不变。
  - "坏受油管 + 吊舱退不回"（吊舱 `fill` 返回 0）：`stranded = back`，总量 = 两缓冲 + `stranded` 不变。
  - 受油管里是别的流体（测试油箱实现同种规则）→ `filled = 0`；空或同种 → 照常。
- 灯：每个状态组合对照第 3.5 段的表。
- 其他变异（都必须被抓到）：阻力符号取反；去掉俯冲限幅；去掉 `g` 归一化；**去掉 `gDir` 转角限速**；放管改回浮点累加。
- 源码检查（补充，不替代上面的行为测试）：`refuel/` 下七个类型（六类 + 一接口）不 import `net.minecraft`、`net.minecraftforge`、`org.valkyrienskies`、`org.joml`；都是顶层 `public final class`（`RefuelTank` 为顶层 `public interface`）；没有嵌套 `enum` / `class` / `record`。
- 回归演示：交付时贴出上面各变异的失败输出（即旧做法 / 去掉某条规则会失败）。
- 游戏内检查项：无（本卡不进游戏；AR-3～AR-6 再验）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：4c7969cbf（首版）；审查修复见第 6 段
- [x] 编译通过：`javac --release 17 -Xlint:all` 编 `refuel/` 七个类型，无错误无警告（测试脚本另带 harness 一起编）
- [x] `python tools/ai/test_aerial_refuel.py`：72/72，40 个变异全部抓到（首版 48/48、16 个；审查修复后 65/65、33 个；r4 见第 6 段）
- [x] 回归测试在旧做法上失败（变异输出见第 6 段）
- [x] 无吞异常（源码检查：无 `catch (`）；无静态可变状态（源码检查）
- [x] 协议 / 存档键 / 注册 ID：未改（本卡不注册任何东西）
- [x] 与整合线冲突文件：无（只新增 `refuel/` 七个文件和测试脚本）
- [x] `python tools/ai/workspace.py check` 通过

## 6 结果（执行者填）
- **做了**：`com.yourname.radaraddon.refuel` 七个顶层类型——`HoseShape`（管形、俯冲限幅、对接后剪切、锥套口朝向、触地平铺 + 触地点、`grounded`）、`HoseSwing`（速度与重力方向的阻尼弹簧、`gDir` 归一化 + `G_MIN` + 每拍 5° 转角限速、正反向时绕固定轴）、`RefuelReel`（整数 units、100 / 80 拍、冷却、`restore`）、`DockWindow`（相对轨迹穿口平面、侧向弹开、写死顺序的 `hold` + 滞回）、`RefuelTank`（接口）、`RefuelTransfer`（`amount`、`settle` 返回 `{filled, returned, stranded}`）、`RefuelLamp`。另：`tools/ai/test_aerial_refuel.py`。
- **编译通过**：`javac --release 17 -Xlint:all`，无错误无警告。**没有** Gradle `compileJava`（本环境无离线 Gradle；本卡类不引用任何游戏类，风险低）。
- **测试通过**：`python tools/ai/test_aerial_refuel.py` 48/48；标定表实测 0:20.00 / 10:19.89 / 25:16.71 / 40:10.25 / 60:5.14 / 105:1.73 格。
- **变异全部抓到（16 个）**：阻力符号取反（W2 前甩 19.3 格）、去掉俯冲限幅（S5 对折）、`g` 不归一化（W3 非单位）、去掉转角限速（W3 一拍 40 格）、浮点放管（R1 第 100 拍 19.95）、只看当前点（D2）、只用这一拍锥套（D3）、位置差当速度（D2）、去掉冷却（D5）、去掉入口侧（D5 背面穿过）、去掉同船检查（D5）、去掉侧向弹开（D5）、去掉滞回（D7）、`GONE` 不先判（D7）、`amount` 不看能力（T1）、差额不退回（T3）。
- **代码审查修复（Fable 修后合，10 条）**：①`HoseSwing` 丢弃非有限目标（W5）；②D2 补卡原文的 1 / 1 格用例，1.5 / 1.5 留给变异；③灯 20 种组合全表（L1）；④触地点落在段内、`floorY = 2`、`radius = 0.25`、带速度（S7b）；⑤`hold` / `capture` 判定顺序钉死（D5、D7）；⑥固定轴二级兜底（W7）、`G_MIN` 沿用（W6）、`attached` 中段剪切（S6）、`connect` 条件（R6）、D4 噪声改 1.7、D1 断言"穿越那一拍接住""推入不足 1 格时 `HOLD`"；⑦源码检查改严（必须 `public final class`、`public static` 可变字段也查；没有 javac 时退出码 2，不算通过）；⑧`settle` 不再钳掉越界、加 `overrun`（T6）；⑨`vRel` 减去锥套摆动速度（D3 改成真实的 1.2 m/s 摆速，8 m/s 弹开）；⑩卡面登记。审查者额外的 17 个存活变异全部加进清单并被抓到。
- **r4 加满自动脱开（用户 11-14）**：`RefuelReel.noteFlow` + `FULL_TICKS = 40` + `DockWindow.DROP_FULL = 25`；测试 F1–F7 + 5 个变异；全套 70/70，变异 38/38。演示页改成"输油 → 加满停 2 秒 → 自动脱开 → 受油机退开"。r4 审查后改为 2 s 窗口平均（`FULL_TRICKLE = 10`）、写明取样在 `settle` 之前，测试改 F2、加 F8 与 6 个变异：71/71，变异 39/39；复审后钳住单拍样本防溢出：**72/72，变异 40/40**。
- **复测**：`python tools/ai/test_aerial_refuel.py` 65/65，变异 33/33 全部抓到；`javac --release 17 -Xlint:all` 无错误无警告。
- **执行中改的一处**：`floor` 在管子恰好于分段点触地时，触地点和第一个平铺点重合（S7 抓到）；改为两者重合时不另加触地点。
- **游戏已验**：无（本卡不进游戏）。AR-3 起才有游戏内行为。

## 7 风险与未知
- 常数（`V45D`、`V45H`（管形起步值见 3.1 标定表）、`R_CAPTURE`、`ANGLE_*`、`V_*`、`CHORD_MIN`、`FAR_MARGIN`）是起步值：AR-0 测出同拍噪声后回填；管形要用户在演示页 / 实机看过再调。
- **同拍噪声**：AR-0 若证实两船同一拍位置差一个物理帧（约 1.7 格），它大于 `hold` 的 0.5 格余量；修法在 AR-3 的取样端（两船位置取自同一物理时刻），**不靠放宽阈值**。
- **低速接不上**（用户需知情，PL-018 第 7 段已记）：锥套口与水平面夹角要到约 37 m/s 才降到 30° 以内，所以朝前的受油管在加油机低于约 37 m/s 时接不上；悬停时只能用朝上的受油管从下面接。
- 线性剪切的 `attached` 形状在推入很多时弦长短于管长，画面上管子略"短"——卷盘本来就会收紧松弛，视觉可接受；不对就在 AR-4 改成按松弛量加下垂。
- 突变输入（0→60 一拍）锥套单拍仍会动约 3 格（0→105 约 4.6 格），验收只要求有界：**AR-3 在船被传送、重进世界、刚放管时必须调用 `HoseSwing.reset`**，不让 `step` 去吃这种突变。
- **加油机正在加速时接不上**（复审第 1 条，用户需知情）：接近速度里算了锥套自己的摆速；加油机以 10 m/s² 加速时锥套约 0.36 格/拍（约 7 m/s），超过 5 m/s，此时对接一律弹开。物理上说得通：加油机稳住速度、管子摆停了再接。
- **加满判定的取舍**（r4）：受油机自己的管路慢于每秒 0.2 桶时也会被当成加满松开；发动机耗油快于每秒 0.2 桶的受油机永远等不到自动松开（只能自己退）。数值实机后可调。
- **给 AR-3**（r4 审查第 2 条）：受油管里是别的流体时会"接上 → 2 秒后按加满松开 → 冷却后又接上"循环，HUD 还显示"加满"。AR-3 要么在接住前就拒绝（受油管缓冲非空且流体不同 → 不接，HUD 提示"液体不同"），要么给独立提示；推荐前者。
- **给 AR-3**（复审第 2 条）：`settle` 的 `overrun != 0` 一律按故障处理（打错误日志、这一拍的 `stranded` 不进"待退"），油箱返回负数或多收时 `stranded` 可能为负，不能直接加进去。
- 俯冲限幅让高速坠落时管子仍垂在下方（真实情况会飘到上方）——为了不对折、不穿机身，有意如此。
- r1 审卡改动（Fable 12 条）：①接住改为相对轨迹穿口平面（原球形扫掠接住后下一拍即 `DROP_FAR`）；②平滑 `v` 而非 `d`，验收改现实加速；③`g` 归一化 + `G_MIN`；④俯冲限幅；⑤`settle` + `RefuelTank` + 待退记账；⑥`hold` 加 `wasTransferring`、写死顺序、`trailChord` 代替接住时记的弦长；⑦`capture` 加侧向速度、`m0/m1`、`axis` 兜底、id 为 0 的规则；⑧卷盘整数计数；⑨触地平铺保持弧长、锥套落地不许接；⑩状态与结果用 `int` 常量；⑪低速接不上写进风险；⑫补变异。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- 代码审查（Fable 5.1，4c7969cbf）：**修后合**。生产代码对照第 3 段无行为错误、无阻断；跑过测试 48/48、16 个变异；试合并 integrate-20261014、integrate/all-prs-20261025 无冲突。问题 10 条（中 5、低 5）：NaN 污染、D2 数值偏离、灯未全表、`floor` 只测平凡情形、判定顺序未钉、若干兜底未测、源码检查偏松、`settle` 钳位掩盖违约、D3 输入自相矛盾（卡级）、卡面小项。执行者已全部修复（第 6 段）。
- 复审（Fable 5.1，110442668 / b9db4d8be）：**通过，可合**。跑过 65/65、33 个变异；补充 harness 重验 NaN 恢复、`overrun`、灯全表、D2 1/1、1.7 噪声均正确；第 4 段与首版逐字节相同；对 integrate-20261014 试合并无冲突。剩 3 条低（不阻合）：加速时接不上要让用户知情、AR-3 须把 `overrun != 0` 当故障、第 5 段数字过时——已改进第 5、7 段。
- r4 增量审查（Fable 5.1，762f29416，加满自动脱开）：**通过，可合**；70/70、38 个变异，新变异由 F1–F4、F6 抓到。问题：①【中】受油机发动机持续耗油时按"连续 40 拍收 0"永远等不到加满——已在合并前改成 2 s 窗口平均（F2、F8 与新变异覆盖）；②【低】别的流体循环接脱——登记第 7 段给 AR-3；③【低】`noteFlow` 取样时刻——已写死"取 `settle` 之前"；④【低】卡面数字——已更新。
- r4 修复复审（Fable 5.1，b3b945724，窗口平均）：**通过，可合**；71/71、39 个变异；10 万拍随机序列对照暴力求和零差异。剩：①【低】`windowSum` 在油箱报极大值时溢出——已把单拍样本钳到 `FULL_TRICKLE·FULL_TICKS` 并加测试 + 变异；②【低】F7 卡文与断言不一致——已同步；③提示：改的 F2 是 11-14 追加验收，原始验收未动。
- r1 审卡（Fable 5.1）：修后通过；阻断 2 条（接住即脱开、摆动设计与验收矛盾），高 3 条，中 5 条，低 2 条；r2 已逐条改入。
- r2 复审（Fable 5.1）：修后通过，不需第三轮；①`gDir` 转角限速（阻断：`G_MIN` 沿用只推迟翻转）②斜坡阈值 0.45 ③七个类型 ④60→40 用例前提 ⑤`horiz` 兜底 ⑥突变由 AR-3 调 `reset`——r3 已全部改入。
