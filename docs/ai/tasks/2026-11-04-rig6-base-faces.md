# RIG-6 扁平吊机：回转座四面传动轴 + 正面红石组装 + 新外观

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：代码审查通过（Fable 5.1，第 8 段末）；编译 / 实机待 Grok 4.7
- 来源：用户 11-04："加上红石组装吧 正好就修改一下那个回转座的模型 下面 左面 后面 右面 四个面四个传动轴模型能控制整个吊机所有功能 正面是红石激活构建面"。追问后用户选定：
  - 应力："底面真实，三面读转速"——底面是回转座真正的 Create 动力输入（耗应力），后、左、右三面只读贴着的轴的转速（不耗应力）；
  - 分工："下回转 后变幅 左伸缩 右起升"；吊机搭在**顶面**。
- 参照：[Create 附属对照](../research/2026-11-04-crane-create-addon-study.md)（CBC 炮座红石组装、Create 轴承交互）
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话
- 基线：`feat/crane-rig@5c8fc4c61` 之后含审后本卡的提交（代码基线 95c56bbb5）｜分支名：`feat/crane-rig`（续提交）
- 部署：经 `integrate-*` 由 Grok 4.6 部署
- 相关技术卡：[TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)；[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)；[RIG-3](2026-11-04-rig3-kinetic.md)
- 不许碰：
  - `ordinance_tel` 与 `OrdinanceTelNest*`、`CraneLiftOps`、VS 物理线程一侧（RIG-5 钉了哈希的 5 个类）；
  - 传动控制座（`crane_drive`）的代码：一行不改，照旧能驱动回转座；
  - RIG-2 的同步（只走 `commanded()` / 周期包，`sendData();` 仍为 4 处）、RIG-4 探测、RIG-5 起吊；
  - Registry ID（`crane_base` 方块 / 物品 / 方块实体不改名）、NBT 键（不加不改）、SavedData；不加新通道、新包、新方块。

## 1 目标与玩家可见结果
- **外观**（俯视，正面朝北时）：
  - 顶面：机械轴承那块绿色粘板（`create:block/bearing_top`），吊机搭在它上面；
  - 正面：红石灯面（`minecraft:block/redstone_lamp`），有红石信号时亮（`redstone_lamp_on`）；
  - 底、后、左、右四面：齿轮箱那种带轴孔的面（`create:block/gearbox`），四个角是安山机壳立柱；
  - 四面各有一截 Create 半轴，跟着转：底面那截按回转座自己的转速，后 / 左 / 右三截按贴着的那根轴的转速（看着它转就知道接上了）。
- **放置**：正面朝着放的人（像熔炉）。"左、右"指**站在红石面前、看着它**时的左右。
- **红石组装**（照 CBC 炮座）：正面收到红石信号（拉杆、按钮、红石线指进正面）→ 下一 tick 组装；信号断开 → 拆回。
  - 只看正面；别的面的红石不算；
  - 空手右键仍可组装 / 拆回；
  - 红石组装失败（没有吊机、没粘胶等）：没人可告诉，原因留在方块上，戴护目镜看（与右键失败同一处）；
  - 贴着开着的拉杆放下回转座：灯亮、不组装（放下时记的是当时的信号）；拉回再拉下才组装；
  - 红石火把贴在正面不给回转座供电（原版规则：火把不给所贴的方块供电），用拉杆、按钮、红石线或火把下面的方块。
- **四根轴**，每根都按 RIG-3 的速率、限位、封顶：
  - 底面 = 回转：底面贴传动杆，就是回转座本身的 Create 动力输入，按 4 SU/RPM 计应力（与 RIG-3 背面轴相同，只是换到底面）。转向与**同一根竖轴上朝上的机械轴承**一致；
  - 后面 = 变幅，左面 = 伸缩，右面 = 起升：只读贴在这一面、轴对着回转座的那块方块的转速，**不连进它的网络、不耗应力**（用户选定）；
  - 方向规则四面一样：**顶着这一面、输出轴对着回转座的创造马达，设正值 → 回转同朝上的轴承 / 变幅上仰 / 伸缩伸出 / 起升收绳**，设负值反向；换成一般的轴：从外面正对这一面看，轴顺时针转 = 正；
  - 过载（那根轴的网络过载）= 转速 0，那个关节停住。
- 传动控制座（`crane_drive`）照旧能用：贴着回转座、扳手切通道。同一个关节既有面上的轴又有控制座时，取 |RPM| 大的（RIG-3 的 `pick`）。控制座不向回转座送轴，所以它贴在侧面时那截半轴不转（关节照样动）。
- **扳手**（Create 规则）：点顶面或底面，正面顺时针转 90°，左、右、后跟着换；点侧面没反应。组装着也能转：三面分工随之换，底面和回转不变。
- 也不做：护目镜里逐面显示转速（用户 RIG-3 时说不做护目镜状态行）、三面耗应力、顶面接轴、旋转吊机朝向的设置。

## 2 已证事实
- **一个方块实体一个网络**（Fable RIG-3 审时 javap 过 `RotationPropagator.isConnected / getRotationSpeedModifier`）：两块方块相连要两边都 `hasShaftTowards`；回转座只有一个 `KineticBlockEntity`，四面都当真轴会把四根轴并成一个网络（不同转速 Create 直接崩掉方块）。所以只能一面真轴、三面只读——用户已选。CBC 炮座的第二路输入用的是另一个方块实体（`CannonMountInterfaceBlockEntity`），我们不加新方块实体。
- **读邻轴的现成写法**：`OrdinanceTelBlockEntity.kineticDrive()`（:144–153）：邻格方块是 `IRotate` 且 `hasShaftTowards(level, at, st, 朝我们这一面)` 才算接上。
- **Create 转速正负**（javap，`scratchpad/createref/create.jar`）：
  - `KineticBlockEntity.convertToDirection(speed, d)` = d 朝正方向时 speed，否则 −speed；
  - `CreativeMotorBlockEntity.getGeneratedSpeed()` = `convertToDirection(设定值, FACING)`，FACING 是输出轴朝向；
  - 所以输出轴朝回转座的马达（FACING = 这一面的反方向），轴上的转速 = `convertToDirection(v, face.getOpposite())`。按本卡规则读回来正好是 v。
  - `CreativeMotorBlock.getStateForPlacement`：没有"偏好朝向"（邻格没有朝它的轴）或潜行时，走 `DirectionalKineticBlock` 的放法——输出轴朝着放的人。回转座侧面对 Create 不是轴，所以马达贴侧面直接放会背对回转座，要潜行放或扳手转（写进说明文字）。
- **分轴方块各面另乘系数**（Fable 审查 1，javap `RotationPropagator.getAxisModifier`，private，offset 404–498）：方块实体是 `DirectionalShaftHalvesBlockEntity` 且 `hasSource() || isSource()` 时，`GearboxBlockEntity` 按"出轴面与源同轴：同面 1 / 对面 −1；异轴：轴向正负相同 −1，否则 1"，`SplitShaftBlockEntity`（反转齿轮箱、离合器、可编程齿轮箱）调 `getRotationSpeedModifier(出轴面)`（离合器通电 0、反转齿轮箱通电 −1），其余 1。只读 `getSpeed()` 会把离合器断开当满速。`GearboxRenderer.renderSafe` 画法：`(时刻 × 转速 × 0.3) mod 360`，乘系数，再加位置偏移。
- **转角渲染**（javap）：`KineticBlockEntityRenderer.getAngleForTe(be, pos, axis)` = (渲染时刻 × be.getSpeed() × 0.3 + 位置偏移) mod 360，转弧度；`kineticRotationTransform(buf, be, axis, angle, light)` 绕**正**轴转。拿邻格方块实体和它自己的坐标算，就与邻格那根轴画出来的角度一样。
- **Flywheel 下看不见轴的坑**（`ClientSetup.java:212–214、352–356` KD-1 注释）：`KineticBlockEntityRenderer.renderSafe` 在可用实例化时直接返回，要另注册 Flywheel 实例。本卡的渲染器直接继承 `SafeBlockEntityRenderer`（javap：`renderSafe` 抽象，`render` final 先查 `isInvalid`），不调父类的 `renderSafe`，不注册实例，所以不受这条影响（本模组大量普通方块实体渲染器在 Flywheel 下都在画，例如 `OrdinanceTelRenderer`）。
- **同方块换状态不打断动力**（javap `KineticBlock.onPlace`）：旧新状态同方块、转轴相同（`areStatesKineticallyEquivalent`）时只置 `preventSpeedUpdate = 2`。所以红石改 `POWERED` 不会让网络重算。
- **CBC 红石组装**（`createbigcannons@46a5d2a`）：
  - `CannonMountBlock.neighborChanged`（:89–95）：服务端 `scheduleTick(pos, this, 0)`（本 tick 已排就不再排）；
  - `tick`（:97–106）读 `level.getSignal(pos.relative(dir), dir) > 0`，与方块状态 `ASSEMBLY_POWERED` 比，交给方块实体；
  - `CannonMountBlockEntity.onRedstoneUpdate`（:201–216）：变了才处理，先写方块状态（flag 3），上升沿组装、失败存 `lastException` 并 `sendData()`，下降沿拆回。
- **回转座现状**（`feat/crane-rig@95c56bbb5`）：
  - `CraneBaseBlock extends DirectionalKineticBlock`：FACING 六向，吊机搭在正面，`hasShaftTowards` 只有背面（:46–53）；
  - `CraneBaseBlockEntity.facing()`（:106–109）给运动学、组装、拆回、探测用；`drive()`（:190–208）回转 = `pick(getSpeed(), 槽)`、`axisSign` 按朝向正负；
  - `requestToggle` → `toggleNextTick`，在方块实体 tick 开头 `toggle(player)`（:487–491）；`toggle` 只发一包；
  - 方块模型 `parent create:block/bearing/item`；方块状态 6 个朝向变体。
- **旧存档**：方块状态属性名都叫 `facing`。旧的 `facing=north/south/east/west` 在新属性里有效，成为正面；`facing=up/down` 新属性读不了，原版按默认值（北）处理（`NbtUtils.readBlockState`，凭记忆）。回转座目前只在测试版里出现过。

## 3 设计（定死）
### 纯规则：`crane/rig/CraneBaseFaceMath`（纯 Java，离线可跑，方向用 MC 的 3D 编号：下 0、上 1、北 2、南 3、西 4、东 5）
- `left(front)` = 正面顺时针转 90°（俯视），`right(front)` = 逆时针，`back(front)` = 反向。正面朝北：左东、右西、后南。
- `face(source, front)`：ROOT → 下；LUFF → 后；SLIDE → 左；HOIST → 右（source 用 `CraneRigLayout` 的常量）。
- `source(face, front)`：上式的反函数；正面、顶面 → −1。
- `rpm(face, axisSpeed)` = `convertToDirection(axisSpeed, face 的反方向)`，即 face 朝正方向时取负，否则原值：
  - 输出轴朝回转座、设定值 v 的马达 → 读回 v（四面都成立）；
  - 底面：`rpm(下, s) = s`，就是回转座自己的 `getSpeed()`，所以回转与 RIG-3 一样（朝上的回转座 `axisSign = +1`）。
- `gearboxModifier(toward, source)`：Create 齿轮箱规则的纯函数版（审查 1）：同轴同面 1、同轴对面 −1；异轴时两面轴向正负相同 −1，否则 1。

### 方块：`CraneBaseBlock`（改）
- 改为 `extends HorizontalKineticBlock implements IBE<CraneBaseBlockEntity>`；状态 = `HORIZONTAL_FACING`（正面）+ `POWERED`（`BlockStateProperties.POWERED`），默认 北 / 不亮。
- `getStateForPlacement`：正面 = 放置者水平朝向的反方向（朝着放的人）；`POWERED` = 当时正面有没有信号（放下时不组装）。不用 Create 的"偏好朝向"。
- `getRotationAxis` = Y；`hasShaftTowards` 只有**下**。
- 红石（照 CBC）：
  - `neighborChanged`：服务端、本 tick 未排时 `scheduleTick(pos, this, 0)`；
  - `tick(state, ServerLevel, pos, rand)`：`powered = level.getSignal(pos.relative(front), front) > 0`；与 `POWERED` 不同时先 `setBlock(pos, state.setValue(POWERED, powered), 3)`，再 `withBlockEntityDo(... be.requestAssembly(powered))`；相同什么都不做；
  - `onPlace`：先 `super`（Create 的动力处理），再服务端同样排一次 tick（审查 3：扳手转向后正面换了，重新比一次信号；自己改 `POWERED` 引起的那一次比较时无变化，什么都不做）；
  - 时序（审查 2）：信号在第 N tick 变化 → 第 N+1 tick 先跑方块 tick（写 `POWERED`、`requestAssembly`），同一 tick 稍后方块实体 tick 就 `toggle`。`requestAssembly` 每 tick 最多来一次；
  - `canConnectRedstone(state, level, pos, side)`：`side == 正面的反方向` 才连（红石线从正面前方指进来时 `side` 是"线 → 回转座"的方向，凭记忆，实机项 3 核）。
- `use()`、说明文字键不变（文字改，见下）。

### 方块实体：`CraneBaseBlockEntity`（改）
- `facing()` 固定返回 `Direction.UP`（吊机总在顶面；运动学、组装、拆回、探测都不改调用）；新增 `front()` 读 `HORIZONTAL_FACING`。
- `requestAssembly(boolean want)`（服务端）：记下想要的状态（`Boolean`，不存档），不同步、不 `sendData`。
- `tick` 开头：先处理玩家的 `toggleNextTick`（原样），再处理红石：取出想要的状态，**与 `assembled` 不同才** `toggle(null)`（没有玩家，失败只进 `lastException` 和探针行）。一行 `[crane-rig] assemble` 探针（"redstone on/off"），过开关。
- `drive()`：每个源的转速 = `pick(面上的轴, 槽)`：
  - ROOT：面上的轴 = 自己的 `getSpeed()`（底面真轴）；
  - LUFF / SLIDE / HOIST：面上的轴 = `CraneBaseFaces.rpm(level, worldPosition, 对应面)`；
  - 其余逻辑（只在变化或续转时 `apply`、只经 `commanded()`、槽清零、`axisSign` 由 `facing()` 得 +1）不变。
- 应力：不变（4 SU/RPM，只算底面这根真轴）。

### 公共类：`crane/rig/CraneBaseFaces`（新，顶层，服务端和渲染共用）
- `Direction face(int source, Direction front)`：经 `CraneBaseFaceMath`。
- `@Nullable KineticBlockEntity shaftAt(Level, BlockPos base, Direction face)`：邻格先 `level.isLoaded`；方块是 `IRotate` 且 `hasShaftTowards(level, at, st, face.getOpposite())`、方块实体是 `KineticBlockEntity` 才返回。
- `float axisSpeed(k, face)` = `k.getSpeed() × axisModifier(k, face.getOpposite())`；`axisModifier` 照抄 Create `getAxisModifier` 的三支（守卫、齿轮箱用 `CraneBaseFaceMath.gearboxModifier`、`SplitShaftBlockEntity.getRotationSpeedModifier`、其余 1）（审查 1）。
- `float rpm(Level, BlockPos base, Direction face)`：有轴 → `CraneBaseFaceMath.rpm(face, axisSpeed(k, face))`，否则 0。

### 渲染：`client/CraneBaseRenderer`（新，顶层，`extends SafeBlockEntityRenderer<CraneBaseBlockEntity>`）
- 四面各画一截 `AllPartialModels.SHAFT_HALF`（`CachedBufferer.partialFacing(..., state, face)`），实心层：
  - 下：`getAngleForTe(be, be.getBlockPos(), Y)`；
  - 后 / 左 / 右：`shaftAt` 找到 → `(时刻 × axisSpeed × 0.3 + getRotationOffsetForPosition(邻格, 邻格坐标, face 轴)) mod 360`（与 `GearboxRenderer` 的"先乘系数再加偏移"模 360 相等，审查 1）；没有 → 角度 0（不转）；
  - `kineticRotationTransform(buf, be, face 轴, angle, light).renderInto(ms, solid)`。
- `ClientSetup` 里注册（紧挨 `CRANE_DRIVE_BE`）；不注册 Flywheel 实例。

### 资源
- 方块状态 `crane_base.json`：8 个变体（4 朝向 × 亮 / 不亮），北 y0、东 y90、南 y180、西 y270；不亮用 `radaraddon:block/crane_base`，亮用 `radaraddon:block/crane_base_powered`。
- 模型 `models/block/crane_base.json`（`parent block/block`，正面 = 北）：
  - 顶板 [0,12,0]–[16,16,16]：顶 `bearing_top`，底 `andesite_casing`（审查 8），四边 `mechanical_bearing_side` 上 4 行；
  - 机芯 [0.95,0.95,0.95]–[15.05,12,15.05]：下、南、东、西用 `gearbox`（轴孔对正方块中心 y=8），北用 `#front`；
  - 四根角柱 2×2，从 0 到 12，用 `andesite_casing`；
  - `particle` = `andesite_casing`。
- `crane_base_powered.json`：`parent radaraddon:block/crane_base`，只把 `front` 换成 `redstone_lamp_on`。
- 物品模型不变（`parent radaraddon:block/crane_base`）。
- 语言（只改文字，不加键；改说明文字、`assembled`、`no_structure`、`empty_hand` 四条）：写清顶面搭吊机、正面红石、四面分工、"左右按站在红石面前看"、马达要潜行放或扳手转到输出轴对着回转座、侧面三根不耗应力。

### 明确不做
护目镜逐面状态行；侧面耗应力；新方块实体 / 新方块；顶面接轴；改 `crane_drive`；把已装好的旧"侧装"吊机迁移（见第 7 段）。

## 4 验收（不许删改）
### 离线
`tools/ai/test_crane_base_faces.py` 经 javac 跑真 `CraneBaseFaceMath`（及 `CraneRigLayout` 常量）：
1. **左右后**：正面北 → 左东、右西、后南；东 → 左南、右北、后西；南 → 左西、右东、后北；西 → 左北、右南、后东。
2. **分工**：四个正面下，ROOT → 下、LUFF → 后、SLIDE → 左、HOIST → 右；`source(face(k)) == k`；正面、顶面 → −1；四个源用到的四面互不相同。
3. **方向**：除顶面外每一面、v ∈ {+16, −16, +256, −1}：输出轴朝回转座的马达（轴速 = `convertToDirection(v, 面的反方向)`）读回 v；同一轴上的左右两面读同一根轴速，正负相反。
4. **底面**：`rpm(下, s) == s`（s = ±10），回转与 RIG-3 一样。
4b. **齿轮箱系数**（审查 1）：源北出南 −1、源北出东 +1、源北出西 −1，及同面 +1。
5. **变异至少 5 个并逐个列出**：左右对调；读数不看面朝向；底面取反；后 = 正面；顶面当成轴（`source(上)` 不为 −1）；齿轮箱系数恒 1。

源码检查（辅助，同一个测试文件）：
- 方块：`HorizontalKineticBlock`、`POWERED`、转轴 Y、只有下面有轴；放置朝着人、`POWERED` 取初值；`neighborChanged` 只排 tick；`tick` 用 `level.getSignal(pos.relative(front), front)`、变了才写状态并 `requestAssembly`；`canConnectRedstone` 只认正面。
- 方块实体：`facing()` 固定 UP；`requestAssembly` 只记；tick 里在玩家切换之后、与 `assembled` 不同才 `toggle(null)`；`drive()` 三面经 `CraneBaseFaces.rpm` 与槽 `pick`、回转仍是 `pick(getSpeed(), 槽)`；`sendData();` 仍 4 处；无新 NBT 键。
- `CraneBaseFaces.shaftAt` 先 `isLoaded`、再 `IRotate.hasShaftTowards(..., face.getOpposite())`；`rpm` 经 `axisSpeed`（面系数），含 `SplitShaftBlockEntity` 的 `getRotationSpeedModifier`。
- `createBlockStateDefinition` 调 `super` 并加 `POWERED`；`tick` 里 `setBlock` 在 `requestAssembly` 之前、经 `withBlockEntityDo`；`requestAssembly` 体内无 `sendData`；`onPlace` 先 `super` 再排 tick。
- 渲染器继承 `SafeBlockEntityRenderer`、不是 `KineticBlockEntityRenderer`、已注册；三面经 `CraneBaseFaces.shaftAt` 和 `axisSpeed`（与服务端同一路径）；`CRANE_BASE_BE` 没有 Flywheel 实例。
- 资源：8 个变体及其 y 转角；两个模型；用到的贴图名在 create.jar / 原版里有（列名单，审查者核）；中英说明文字含"红石""顶""左""右"等。
- 公共类不引客户端类；每个入口过 `isLiveMinecraftLevel`（沿用）。

回归：`test_crane_rig*`、`test_kinetic_drive`、`test_crane_lift`、`test_crane_hook`、`test_crane_cable`、`test_telescopic_boom`、`test_boom_luff`、`test_log1_server_log` 全过。

本卡会翻转的已推断言（条目保留，只改内容）：
- `test_crane_rig_assembly.py`：方块类 `DirectionalKineticBlock` → `HorizontalKineticBlock`；模型父级 `create:block/bearing/item` → 自有模型；方块状态 6 变体 → 8 变体；:122 同一条里的 `all(v["model"] == "radaraddon:block/crane_base")` → 不亮用 `crane_base`、亮用 `crane_base_powered`（审查 4）；
- `test_crane_rig_drive.py`：回转来源那条（`pick(getSpeed(), driveSlot[k])` 的写法）改成新写法，意思不变（回转 = 自己的轴与转台通道）；:188 的 `Direction.AxisDirection.POSITIVE ? 1 : -1` 原文保留（`axisSign` 仍由 `facing()` 得，审查 4）；
- 其它跑出来的，逐条写进第 6 段。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**：
  1. 放回转座：红石灯面朝着你，顶面是绿色粘板，另外四面是带轴孔的齿轮箱面；各面能看到一截轴。
  2. 顶面上搭吊机、粘胶；正面贴拉杆：拉下 → 组装、灯亮；拉回 → 拆回、灯灭。上面什么都没有时拉下：不组装，护目镜看到原因。贴着已经拉下的拉杆放回转座：灯亮、不组装；拉回再拉下才组装（审查 7）。
  3. 正面前方一条红石线指进正面：能组装；同样的线指进左面 / 后面：不组装。石按钮：组装、约 1 s 后拆回；观察者脉冲：装上、2 tick 后拆回（审查 2）。
  4. 底面接 4 RPM：吊机 24°/s 回转；同一根竖轴另一端放一个朝上的机械轴承，两者同向；网络应力里回转座 4 SU/RPM。
  5. 后 / 左 / 右各潜行放一个创造马达（输出轴对着回转座），设 +16：变幅上仰、伸缩伸出、吊钩收绳；改 −16 反向；改 0 停。三面那截轴跟着马达转。三个马达所在网络的应力不含回转座。
  6. 同一面改用传动杆接，经反转齿轮箱反向：关节反向。两种摆法都做：反转齿轮箱**直接贴面**、反转齿轮箱与回转座之间**隔一根传动杆**。再做：离合器直接贴面，断开 → 关节停；齿轮箱直接贴面 → 方向与隔一根传动杆时相同（审查 1）。
  7. Flywheel 开 / 关（`/flywheel backend`）两种都能看到四截轴在转。
  8. 传动控制座贴着回转座切到变幅，与后面的马达同时转：取 |RPM| 大的。
  9. 扳手点回转座顶面（搭吊机前）或底面：每次顺时针 90°，左右后跟着换；点侧面无反应（Create 规则，审查 3）。转向后若新正面有信号，灯随之亮、组装。
  9b. 旧测试版存档里未组装的回转座（原 `facing=up`）加载后：正面朝北、灯灭、不崩，日志只有属性读取警告（审查 6）。
  10. 在履带车（VS 船）上重做 2、4、5。
  11. 两个客户端看同一台：组装、拆回、转动都一致。
- **软项**：外观是否一眼看出正面和四根轴；说明文字是否够清楚。

## 5 自检
- [x] 已推送，提交号：代码 861969051（`feat/crane-rig`，审后卡 f25b4d759 之后）；代码审查 33cb81f69（Fable 5.1：通过）
- [ ] 编译通过（Grok 4.7）
- [x] 相关测试全跑
- [x] 回归项：新纯类用变异清单代替（8 个变异全抓到）
- [x] 无吞异常
- [x] 协议 / 存档键 / 注册 ID：无新包、无新键、无新 ID；方块状态属性改了（FACING 六向 → 水平朝向 + POWERED）
- [x] 流程：本卡审过之前不推代码（审前草稿只在本地，没提交）
- [x] 不违反 TK-013 / TK-005（TK-013 加第 8 条"面与红石"和两条无效试法）

## 6 结果
- 代码（Opus，`feat/crane-rig`）：
  - 新纯类 `CraneBaseFaceMath`：左右后、面 ↔ 源、读数规则 `rpm`、齿轮箱系数 `gearboxModifier`；
  - 新公共类 `CraneBaseFaces`：`face`、`shaftAt`（先 `isLoaded`）、`axisSpeed`（照抄 Create `getAxisModifier` 三支）、`rpm`；
  - `CraneBaseBlock`：改继承 `HorizontalKineticBlock`，加 `POWERED`；放置朝人、`POWERED` 取初值；只有下面有轴、转轴 Y；`neighborChanged` / `onPlace` 只排 tick，`tick` 比信号、先写状态再 `requestAssembly`；`canConnectRedstone` 只认正面；
  - `CraneBaseBlockEntity`：`facing()` 固定 UP、新 `front()`；`requestAssembly` 只记；tick 里玩家切换之后处理红石，不同才 `toggle(null)`（探针行 `assemble`）；`drive()` 三面经 `faceRpm` 与槽 `pick`，回转仍是自己的轴；
  - 新渲染器 `CraneBaseRenderer`（`SafeBlockEntityRenderer`，四截 `SHAFT_HALF`，三面角度按面系数），在 `ClientSetup` 注册，不注册 Flywheel 实例；
  - 资源：方块状态 8 变体；新模型 `crane_base`（顶板粘板、机芯齿轮箱轴孔、角柱、正面红石灯）与 `crane_base_powered`；中英 4 条文字；
  - 探针 `drive` 行的 "own shaft" 改成 "its face shaft"。
- 离线：`test_crane_base_faces` 36 项全过（真类 + 8 个变异：左右对调、读数不看面、全部取反、后 = 正面、顶面当轴、顺时针反了、齿轮箱侧面不反、齿轮箱系数恒 1；其余为源码检查）。按第 4 段翻转：`test_crane_rig_assembly` 方块父类、方块状态 8 变体与亮灯模型、自有模型；`test_crane_rig_drive` 回转来源写法（:188 原文保留）。`test_crane_rig*`、`test_kinetic_drive` 69、`test_crane_lift` 90、`test_crane_hook` 93、`test_crane_cable` 65、`test_telescopic_boom` 204、`test_boom_luff` 54、`test_log1_server_log` 全过。
- 编译：未跑（容器无游戏库；改动文件 javac 语法级扫描无错），待 Grok 4.7；运行：待验（第 4 段游戏内各项）。

## 7 风险与未知
- **旧存档里的回转座**：`facing=up/down` 读成正面朝北；已经装好的旧吊机如果当时搭在侧面（墙装），拆回会按"顶面"放回，位置不对。回转座只在测试版出现过，交付时提醒：更新前把装好的吊机先拆回。旧回转座背面接过轴的，更新后拆下重放一次，让 Create 按新的底面轴重算网络。
- **侧面三根不耗应力**：一个小马达就能驱动变幅 / 起升，与 RIG-3 控制座（4 SU/RPM）不一样。用户选定，只记在本卡。
- **马达放侧面会背对回转座**：Create 的放法看不到侧面的轴。说明文字写"潜行放或扳手转"，实机项 5 核。
- **`canConnectRedstone` 的方向凭记忆**：反了的话红石线不会自动指进正面（拉杆、按钮、实心方块传过来的信号不受影响），实机项 3 核，反了改一行。
- **短脉冲**（审查 2）：方块 tick 与方块实体 tick 在同一服务端 tick 里，每次信号变化都会处理：石按钮 → 组装、约 1 s 后拆回；观察者 → 装上、2 tick 后拆回。想要"按一下装上"用拉杆，或在按钮后接 T 触发器。
- **组装中扳手转向**（审查 3）：三面分工随新正面换，底面和回转不变；运动学不受影响（吊机总在顶面）。
- **控制座贴侧面那截轴不转**（审查 5）：控制座不向回转座送轴，`shaftAt` 找不到它；关节照样动。
- **红石火把**（审查 8）：贴在正面不给回转座供电，是原版规则，不是 bug。
- **右键与红石混用**：右键拆了、信号还开着，不会自动再装（没有新的上升沿）；信号关了再开才装。
- **底面的轴也是回转座自己的轴**：Create 的"一个方块实体一个转速"，底面那根轴的转速就是回转座的转速；这与 RIG-3 背面轴相同，只是换了面。

## 8 审查结论
审卡：Claude Fable 5.1 / 最高，2026-11-04。证据：`scratchpad/createref/create.jar` javap（`HorizontalKineticBlock` 全部方法、`KineticBlock.onPlace/onRemove/updateIndirectNeighbourShapes/setPlacedBy/areStatesKineticallyEquivalent`、`IBE.onRemove/getTicker`、`KineticBlockEntity.getSpeed/convertToDirection/switchToBlockState/read(Network→overStressed)`、`CreativeMotorBlock.getStateForPlacement/hasShaftTowards`、`CreativeMotorBlockEntity.getGeneratedSpeed`、`DirectionalKineticBlock.getStateForPlacement`、`IWrenchable.getRotatedBlockState/onWrenched`、`RotationPropagator.getAxisModifier` 及其调用点、`GearboxBlockEntity/SplitShaftBlockEntity/DirectionalShaftHalvesBlockEntity` 继承、`Gearshift/Clutch/SequencedGearshiftBlockEntity.getRotationSpeedModifier`、`GearboxRenderer`、`SplitShaftRenderer`、`KineticBlockEntityRenderer.renderSafe/getAngleForTe/kineticRotationTransform/getRotationOffsetForPosition`、`SafeBlockEntityRenderer`、`CachedBufferer.partialFacing`；jar 内 `shaft_half.json`、`bearing/item.json`、贴图 `bearing_top/gearbox/mechanical_bearing_side/andesite_casing.png` 存在）；CBC `createbigcannons@46a5d2a` `CannonMountBlock.neighborChanged/tick/hasNeighborSignal/onPlace`、`CannonMountBlockEntity.onRedstoneUpdate`；本仓 `feat/crane-rig@5c8fc4c61` 的 `CraneBaseBlock`、`CraneBaseBlockEntity`、`CraneRigDrive`、`CraneRigAssembler`、`CraneDriveBlock/BlockEntity`、`OrdinanceTelBlockEntity.kineticDrive`、`ClientSetup:205–216/345–360`、`NavalScrewBreechRenderer`、`crane_base.json` 方块状态/模型、中英语言、`CraneRigLayout` 常量、`CraneSearchContraption`；工作区未提交的 `crane/rig/CraneBaseFaceMath.java`；本环境实跑 `test_crane_rig_assembly` 52/0、`test_crane_rig_drive` 24/0、`test_crane_rig_layout` 22/0、`test_crane_rig_kinematics` 16/0；`workspace.py check` PASS。MC 原版 / Forge / Flywheel 无 jar，涉及处注"凭记忆"。

**结论：修后可开工。** 方向规则、底面真轴与 RIG-3 一致、`HorizontalKineticBlock`+`POWERED` 对 Create 网络无害、CBC 红石流程、渲染路径都核对成立；但"只读邻格 `getSpeed()`"对 Create 分轴方块（离合器 / 反转齿轮箱 / 齿轮箱 / 可编程齿轮箱）贴面时读的是输入轴而不是朝回转座那一面的输出（1），§7 对短脉冲的描述与实际时序相反（2），扳手只在顶 / 底面有效（3），§4 翻转清单漏两条（4）。1–4 补进 §3/§4 后直接开工，不必再审一轮。

### 核对通过（简记）
- **方向规则**：`CreativeMotorBlockEntity.getGeneratedSpeed` = `convertToDirection(设定值, FACING)`（offset 15–39）；`convertToDirection(s, d)` = d 正向取 s 否则 −s（offset 0–16）。输出轴朝回转座的马达 FACING = face 的反方向，轴速 = conv(v, opp(face))，卡的 `rpm(face, s) = conv(s, opp(face))` 读回 v，四面成立。底面 `rpm(下, s) = s` = 自己的 `getSpeed()`，`axisSign` 由 `facing()` = UP 得 +1，与 RIG-3 "朝上轴承同向"一致。左右：`getClockWise` 北→东（凭记忆），站在北面前看着它左手是东 ✓。工作区未提交的 `CraneBaseFaceMath.java` 与 §3 一致。
- **一面真轴**：`CreativeMotorBlock.hasShaftTowards` = `face == FACING`；回转座侧面无轴，马达不入回转座网络，三面不耗应力成立。`CraneDriveBlock.hasShaftTowards`（:68–75）邻格是回转座返回 false → `shaftAt` 不会把控制座当轴重复读，只经 `reportDrive` + `pick`。
- **`HorizontalKineticBlock`**：只加 `HORIZONTAL_FACING`（属性名 `facing`，与旧 `FACING` 同名），自带 `getStateForPlacement`、`rotate/mirror`。`POWERED` 翻转：`KineticBlock.onPlace`（offset 28–71）同方块、都有 BE、转轴相同 → `preventSpeedUpdate = 2`；`updateIndirectNeighbourShapes`（offset 35–43）见 >0 直接返回；`IBE.onRemove`（offset 8–26）新旧同方块且都有 BE 直接返回，BE 保留。CBC 炮座 `ASSEMBLY_POWERED` flag 3 走的同一条路。
- **扳手**：`IWrenchable.onWrenched` → `KineticBlockEntity.switchToBlockState`（offset 59–112）：动力等价不 detach，网络不断。
- **红石**：`neighborChanged` 服务端 `scheduleTick(pos, this, 0)`，`willTickThisTick` 守卫（CBC :89–95 原样）。`tick` 读 `getSignal(pos.relative(front), front)`：与原版 `hasNeighborSignal`、CBC `hasNeighborSignal(ASSEMBLY_POWERED)`（:113–116）同写法（凭记忆部分：拉杆 / 中继器 / 比较器 / 观察者 / 红石线 / 实心方块的供电规则）。`canConnectRedstone` 的 `side` = 线 → 邻块方向（凭记忆），线在正面前方时 = `front.getOpposite()`，与卡同；反了也只影响拐角线形状，直线仍供电。
- **时序**：`ServerLevel.tick` 先 `blockTicks` 再 `tickBlockEntities`（凭记忆）→ 方块 tick 与方块实体 `toggle` 同在 N+1。
- **渲染**：`SafeBlockEntityRenderer.render` final，只查 `isInvalid` 后调 `renderSafe`，不含 `Backend.canUseInstancing` 早返（offset 0–22）；Flywheel 只跳过注册了实例的 BE 类型（凭记忆）→ 两种后端都走 BER。`partialFacing(SHAFT_HALF, state, face)` 正好是中心到该面的一截（`shaft_half.json` [6,6,8]–[10,10,16]）；`getAngleForTe` 与 `kineticRotationTransform` 核对成立。客户端 `getSpeed()` 的过载清零来自同步的 `Network` 标签，两端一致。
- **`facing()` 固定 UP**：调用全在 `CraneBaseBlockEntity` 内（:191、:287、:454–455、:513、:565）；`CraneSearchContraption.search` 只用 `base.relative(facing)` 起搜；UP 是现有默认放置路径，离线测试已覆盖。
- **不变量**：新类均顶层；`toggle` 有 `isLiveMinecraftLevel`；红石路径只经 `toggle(null)` 里已有的 `sendData()`，`sendData();` 仍 4 处；无新包 / ID / NBT 键（`powered` 是方块状态属性，§5 已登记）；TK-013、TK-005 不受影响（渲染器读邻格转速只做外观，不进伺服）。
- **资源**：四张 Create 贴图 jar 内存在；`redstone_lamp/_on` 原版有（凭记忆）。模型无可见共面，无 z-fighting。
- **卡头**：执行 / 审查 / 编译实机 / 部署分工合 ROSTER。

### 问题（场景 → 会错成什么 → 修法）
1. **（高，必须改）分轴方块贴在后 / 左 / 右面时读错转速** → Create 对分轴方块每一面另乘 `RotationPropagator.getAxisModifier`（Gearbox 规则；`SplitShaftBlockEntity.getRotationSpeedModifier`：离合器通电 0、反转齿轮箱通电 −1、可编程齿轮箱空闲 0）。离合器贴右面断开 → 卡读满速，吊钩继续收绳；反转齿轮箱直接贴面 → 硬项 6 不反；齿轮箱贴面 → 多数面读反；渲染同样画错 → 修法：`rpm` 乘面系数（照抄三支），齿轮箱规则进 `CraneBaseFaceMath.gearboxModifier` 离线测（源北出南 −1、出东 +1、出西 −1），变异加"系数恒 1"；渲染三面同乘；源码检查加面系数与 `SplitShaftBlockEntity`；硬项 6 分"直接贴面 / 隔传动杆"两做并加离合器。**已补进 §2、§3、§4。**
2. **（中，必须改）§7 短脉冲与硬项 3 预期写反** → 方块 tick 与方块实体 tick 同一服务端 tick，每次变化都处理：观察者 N+1 组装、N+3 拆回；石按钮组装、约 1 s 后拆回 → 修法：§7、硬项 3、§3 时序措辞改正。**已补。**
3. **（中，必须改）扳手只在顶 / 底面转** → `IWrenchable.getRotatedBlockState` 非 Y 面只认 `AXIS` 和六向 `FACING` → 修法：硬项 9 写顶 / 底面、说明文字加一句；`onPlace` 在 `super` 后服务端排 tick 重判 `POWERED`；§7 记组装中转向。**已补。**
4. **（中，必须改）§4 翻转清单漏两条** → `test_crane_rig_assembly.py:122` 的 `all(v["model"] == ...)`；`test_crane_rig_drive.py:188` 的 `axisSign` 原文 → 修法：写明 :122 改法、:188 保留；源码检查补 `createBlockStateDefinition`/`setBlock` 先于 `requestAssembly`/`requestAssembly` 无 `sendData`/渲染经 `shaftAt`。**已补。**
5. （低，建议）控制座贴侧面时那截轴不转 → 说明文字或 §7 记一句。**已补 §1、§7。**
6. （低，建议）旧档加载缺实机项 → **已补硬项 9b。**
7. （低，建议）放置即亮灯不组装写进硬项 2。**已补。**
8. （低，建议）模型细节：顶板底面贴图（建议 `andesite_casing`）；灯面可发光（不改也行）；红石火把不给所贴方块供电记 §7。**已补顶板底面与火把；灯面不发光。**
9. （低）卡头基线改为含审后本卡的提交；工作区已有的 `CraneBaseFaceMath.java` 在其上续写、加 `gearboxModifier`，不要重写。**已补。**

### 代码审查
代码审查：Claude Fable 5.1 / 最高，2026-11-04。证据：审查范围 `git diff f25b4d759 861969051`（18 文件，+983/−63）；Create 0.5.1 jar（modrinth 6R069CcK）javap：`HorizontalKineticBlock`（`HORIZONTAL_FACING` 为 `Property<Direction>`，构造器不注册默认态，`m_7926_` 先 add 再 super）、`KineticBlock.onPlace/onRemove/areStatesKineticallyEquivalent`（同方块同转轴 → `preventSpeedUpdate=2`）、`IBE.onRemove`（同方块且都有 BE 直接返回）/`withBlockEntityDo(BlockGetter,BlockPos,Consumer)`、`RotationPropagator.getAxisModifier`（守卫 → Gearbox 同轴同面 1 / 对面 −1、异轴同向 −1 否则 1 → `SplitShaftBlockEntity.getRotationSpeedModifier` → 1）、`Gearshift/Clutch/SequencedGearshiftBlockEntity.getRotationSpeedModifier`（通电 −1 / 0 / 虚拟 1）、`DirectionalShaftHalvesBlockEntity.getSourceFacing` public、`GearboxBlockEntity extends DirectionalShaftHalvesBlockEntity`、`KineticBlockEntity.getSpeed/hasSource/isSource/convertToDirection` public、`KineticBlockEntityRenderer.getAngleForTe/getRotationOffsetForPosition/kineticRotationTransform`（static public，`(时刻×speed×3/10+偏移) % 360 /180×π`）、`GearboxRenderer.renderSafe`（`Backend.canUseInstancing` 早返；对六向都用 `partialFacing`）、`SafeBlockEntityRenderer`（无参构造，`m_6922_` final，`renderSafe` 抽象）、`CachedBufferer.partialFacing(PartialModel,BlockState,Direction)`、`SuperByteBuffer.renderInto(PoseStack,VertexConsumer)`、`AnimationTickHolder.getRenderTime(LevelAccessor)`、`AllPartialModels.SHAFT_HALF`、`IWrenchable.getRotatedBlockState`（Y 面且有 `HORIZONTAL_FACING` → `Direction.getClockWise(Axis)`）；jar 内 `bearing_top/mechanical_bearing_side/gearbox/andesite_casing.png`、`shaft_half.json` 存在。CBC `createbigcannons@46a5d2a` `CannonMountBlock.neighborChanged/tick/hasNeighborSignal`、`CannonMountBlockEntity.onRedstoneUpdate`（raw.githubusercontent 取得）。本仓：`CraneBaseBlock`、`CraneBaseBlockEntity`（`toggle` :478、`tick` :514、`drive` :203）、`CraneBaseFaces/FaceMath`、`CraneBaseRenderer`、`ClientSetup`、`CraneDriveBlock.hasShaftTowards`（:68–75 对回转座 false）、`CraneRigDrive.pick`、`CraneRigProbeLog.line` public。本环境实跑 16 组测试全过：`test_crane_base_faces` 36、`test_crane_rig` 33、`layout` 22、`assembly` 52、`kinematics` 16、`drive` 24、`probe` 19、`lift` 43、`probes` 42、`test_kinetic_drive` 69、`test_crane_lift` 90、`test_crane_hook` 93、`test_crane_cable` 65、`test_telescopic_boom` 204、`test_boom_luff` 54、`test_log1_server_log` PASS；`workspace.py check` PASS。翻转后的 `test_crane_rig_assembly` / `test_crane_rig_drive` 在旧树 f25b4d759 上实跑：分别 2 条 / 1 条失败（正是翻转的三条），其余不变。`git merge-tree --write-tree origin/integrate-20261014 861969051` 无冲突（merge-base = 861969051：整合线已含本提交）。MC 原版 / Forge / Flywheel 无 jar，涉及处注"凭记忆"。

**结论：通过（编译 / 实机待 Grok 4.7）。** 执行者提交号 861969051（§5 只写了"f25b4d759 之后"，此处补齐）。方向规则、面系数、红石时序、渲染路径、不变量全部核对成立；未发现会编译失败或运行时 NPE / 类加载的点；只有建议项，不阻断。

**逐条验收（§4）**
- 离线 1 左右后：完成。`FaceHarness` 用独立写出的四组期望（`lrb` 表）对 `left/right/back`，四个正面各三条。
- 离线 2 分工：完成。四个正面下 ROOT→下、LUFF→后、SLIDE→左、HOIST→右；`source(face(k))==k`；正面、顶面 → −1；四面互不相同（`HashSet` 大小 4）；另测非水平正面 → −1。
- 离线 3 方向：完成。面 ∈ {下、北、南、西、东} × v ∈ {+16, −16, +256, −1}，轴速 = 独立写的 `conv(v, opp(face))`，读回 v；四个正面左右两面同轴读数相反。
- 离线 4 底面：完成。`rpm(下, ±10) == ±10`。
- 离线 4b 齿轮箱系数：完成。源北出南 −1、出东 +1、出西 −1、同面 +1，另有源下 / 源东共 6 条；与 javap `getAxisModifier` 三支逐条一致。
- 离线 5 变异 ≥5 并列出：完成，8 个（左右对调、读数不看面、全部取反（含底面取反）、后 = 正面、顶面当轴（`source(上)` 变为 ROOT）、顺时针反了、齿轮箱侧面不反、齿轮箱系数恒 1）；测试要求"抓到且不是编译错"，无等价变异（每个都改变被测函数在断言点的值）。
- 源码检查（方块 / 方块实体 / `CraneBaseFaces` / 状态定义顺序 / 渲染器 / 资源 / 公共类不引客户端类）：完成，`test_crane_base_faces.py` :237–313 逐条有断言；`sendData();` 4 处（:429/:497/:583/:592）；无新 NBT 键；贴图名单 6 个全在 create.jar / 原版。
- 回归：完成（上列 16 组）。
- 翻转清单：完成。`assembly` 父类 / 模型父级 `block/block` / 8 变体与 `_powered`（:122 改法如卡）；`drive` 回转来源改写法、:188 `POSITIVE ? 1 : -1` 原文保留（rest.diff :358）。
- 游戏内硬项 1–11：待验（Grok 4.7）。

**核对通过（补充审卡未覆盖处）**
- 编译面：`createBlockStateDefinition` protected 覆写并 super；`getStateForPlacement(BlockPlaceContext)`、`neighborChanged(BlockState,Level,BlockPos,Block,BlockPos,boolean)`、`onPlace(BlockState,Level,BlockPos,BlockState,boolean)`、`tick(BlockState,ServerLevel,BlockPos,RandomSource)`、`canConnectRedstone(BlockState,BlockGetter,BlockPos,@Nullable Direction)` 与 1.20.1 / Forge 签名一致（凭记忆）；`Level.getBlockTicks().willTickThisTick(pos, this)`、`scheduleTick(pos, this, 0)`、`getSignal(BlockPos, Direction)`、`isLoaded(BlockPos)`（本仓 Mixin 已在用）、`context.getHorizontalDirection()` 均存在（凭记忆）；`registerDefaultState` 在 Block 构造器调完 `createBlockStateDefinition` 之后，`POWERED` 已在状态表里；`instanceof` 模式匹配（Java 17）；`faceRpm` 用的 `level` 字段 protected 可见；`CraneRigProbeLog.line` public。
- 类加载：`CraneBaseRenderer` 仅由 `ClientSetup`（客户端事件）以构造器引用注册；`CraneBaseFaces/FaceMath/CraneBaseBlock/BlockEntity` 不 import `net.minecraft.client`（测试有断言）。
- 面系数方向参数：Create 在 `getRotationSpeedModifier(from,to)` 里对 from 调 `getAxisModifier(from, from→to 方向)`；本实现 `axisModifier(k, face.getOpposite())`（邻块朝回转座的面）与之同；回转座自己不是 `DirectionalShaftHalves`，to 侧系数 1。齿轮箱 `getSourceFacing()==null` 时取 1（Create 原文会 NPE，这里更稳）。
- 渲染角度：三面 `(时刻×speed×系数×0.3+偏移) % 360` 与 `GearboxRenderer` 的"`(时刻×speed×0.3) % 360` ×系数 + 偏移"对 ±1 系数差 360 的整数倍，画出来相同（Java `%` 保留被除数符号）；系数 0（离合器断开）两边都停。底面用 `getAngleForTe(be, pos, Y)` 与 Create 轴渲染同式。`partialFacing` 对上下面与 `GearboxRenderer` 同用法。
- 红石时序：lever 在 N 的玩家包处理阶段改变 → `scheduleTick(…, 0)` 触发时刻 N → N+1 的 `blockTicks.tick` 执行 → `setBlock(flag 3)` → `IBE.onRemove` 同方块早返（BE 保留，部件表不丢）、`KineticBlock.onPlace` 同转轴只置 `preventSpeedUpdate=2`（网络不重算）→ 本类 `onPlace` 再排一次 tick → N+2 比较相同、无动作（不自激，`LevelChunkTicks.schedule` 本身按 (pos, block) 去重）；BE tick 在同一 N+1 的 `tickBlockEntities` 里 `toggle(null)`（顺序凭记忆，与审卡一致）。`toggle(null)`：player 判空、失败只进 `lastException` + `sendData()`（已有的 4 处之一）；探针 `assemble` 行过 `on()` 开关。
- 右键与红石混用：同 tick 玩家切换先处理，再按 `want != assembled` 决定，不会双切。
- 扳手：Y 面点击 `HORIZONTAL_FACING.getClockWise(Y)`（javap），`switchToBlockState → setBlock` → `onPlace` 重判信号，与卡 §3 一致；组装中转向只换三面分工，`facing()` 固定 UP 不影响运动学。
- 控制座：`CraneDriveBlock.hasShaftTowards` 对回转座返回 false，`shaftAt` 不会把它当轴重复计入；`pick(shaft, slot)` 对称，`shaft=0` 时退化为旧行为。
- 不许碰清单：diff 的 18 个文件均不在 `ordinance_tel`、`OrdinanceTelNest*`、`CraneLiftOps`、VS 物理线程 5 类、`crane_drive` 代码之列；RIG-5 钉哈希测试（`test_crane_rig_lift` 43）过；Registry ID / NBT 键 / 通道 / 包无改动；方块状态属性改动已在 §5 登记。
- 资源：8 变体 y 转角与模型正面 = 北对应（east y90 顺时针）；`Core` 轴孔中心对 y=8（uv v 4→15.05 对 y 12→0.95）；无共面（角柱内侧面在机芯体内，不与 0.95 面重合；顶板底面只露 0..0.95 边）；`_powered` 只换 `front`；物品模型父级不变。中英 4 条文字只改内容，键不变。

**问题（场景 → 会错成什么 → 修法）**
1. （低，建议，不阻断）正面前方已有一条**转角 / 十字形**红石线且带电时放下回转座 → 放置瞬间线还没指向本块，`getStateForPlacement` 读到 0、`POWERED=false`；放下后线 `updateShape` 经 `canConnectRedstone` 转向本块并 `neighborChanged`，下一 tick 变 true → `requestAssembly(true)` → 顶上没东西时留一条 `lastException`（有吊机时直接组装）→ 与硬项 2 "贴着已开信号放下不组装"的直觉不完全一致，但只发生在红石线这一形状（拉杆、按钮、实心方块、笔直指过来的线都在放置时就读到信号）→ 修法：实机项 3 顺手试一下；若要严格"放下不组装"，在 `onPlace` 里 `!oldState.is(this)` 时只写 `POWERED` 不 `requestAssembly`（约 5 行），由实机结果决定，不必现在改。
2. （低，建议）§5 "已推送，提交号" 未写实际哈希（861969051）→ 下次按 REVIEW §1 写死哈希。
3. （低，记录）`origin/integrate-20261014` 在审查前已含 861969051（merge-base = 本提交），merge-tree 自然无冲突；本卡"审后再合整合线"的顺序没守住，部署前请 Grok 4.6 以本结论为准。
4. （低，建议）`CraneBaseFaces.shaftAt` 对邻格任何 `IRotate` 且 `hasShaftTowards` 为真的方块都读（轴承背面、锯、鼓风机等有轴的机器贴侧面也算一根轴）→ 这是卡 §3 的定义，不是错；若实机觉得"机器贴着也驱动吊机"奇怪，再议。

### 实机修复审查（2899f2a31、551bc7f7f）
审查：Claude Fable 5.1 / 最高，2026-11-04。证据：审查范围 `git diff 7bb3819b6 551bc7f7f`（11 文件，+148/−26；两提交已在 `origin/feat/crane-rig`）；Create 0.5.1 jar（modrinth 6R069CcK）javap：`Contraption.<init>`（只 new 了 blocks/seats/actors/superglue/glueToRemove/presentBlockEntities/storage 等容器，**没有** `putfield bounds`）、`searchMovedStructure`（offset 29–50：设 `anchor` 后 `bounds == null` 才 `new AABB(BlockPos.ZERO)`，再 `initialPassengers.clear()`、`moveBlock`）、`addBlock`（offset 56–71：`bounds = bounds.minmax(new AABB(local))`，bounds 为 null 即 NPE，与崩溃栈 :644 一致）、`removeBlocksFromWorld`（offset 8–18：`glueToRemove` 每个胶实体的框减 anchor 进 `superglue` 并 `discard`；offset 89–300：对每个非脆弱方块、每个胶框按方块中心 `+0.5` 的 `contains` 做 `BoundingBox.encapsulate`；offset 507–628：`superglue.clear()` 后只把 `AABB(min, max+1).getSize() > 1.01` 的框放回 —— "缩到自己方块、丢掉 ≤1.01"成立）、`addBlocksToWorld`（offset 889–997：每个 `superglue` 框经 `StructureTransform.apply` 两角后 `new SuperGlueEntity(level, AABB)` + `addFreshEntity`）、`SuperGlueEntity(Level, AABB)`（`setBoundingBox` + `resetPositionToBB`）、`SuperGlueEntity.isGlued`（先查传入集合，再 `getEntitiesOfClass(span(pos, pos+d).inflate)`，只收**同时包含两格**的实体）、`SuperGlueEntity.tick`（`getXsize()==0` 才自删）。本仓：`CranePartContraption`、`CraneRigAssembler`、`CraneBaseBlockEntity`（`toggle` :482、`remove` :618、`write` :694、`read` :735）、`CraneRigKinematics.restBox/restPose/solve`、`CraneSearchContraption`、`CranePartEntity.disassemble`、`CraneRigLayout:99`（seed = 正面前一格）、`CraneRigProbeLog.line/error`。本环境实跑 15 组全过：`test_crane_rig` 36（含 `CREATE_JAR=/tmp/ref/create.jar` 的 Create 交叉核对 fails=0）、`layout` 22、`assembly` 55、`kinematics` 18、`drive` 24、`probe` 19、`lift` 43、`probes` 42、`base_faces` 36、`test_kinetic_drive` 69、`test_crane_lift` 90、`test_crane_hook` 93、`test_crane_cable` 65、`test_boom_luff` 54、`test_log1_server_log` PASS；`workspace.py check` PASS。新测试在旧树 `7bb3819b6`（worktree）实跑：`test_crane_rig` 2 条失败（fillBox / fillFromWorld 的 bounds）、`test_crane_rig_assembly` 7 条失败（胶进回转座 / 拆回放胶 / `CraneRigGlue` / 部件不带胶 4 条新项 + 异常兜底 1 条 + 顺序与 `remove()` 两条改写的旧断言）、`test_crane_rig_kinematics` 旧代码无 `restBox` 编译失败（harness + 全部变异项失败）—— 与执行者报告一致（bounds 3 条 = rig 2 + assembly 兜底 1）。`git merge-tree --write-tree origin/integrate-20261014 551bc7f7f` 无冲突（merge-base = 551bc7f7f，整合线又已先含本两提交）。MC 原版 / Forge / VS 无 jar，涉及处注"凭记忆 / 待验"。

**结论：通过（编译 / 实机待验）。** 两个根因都在字节码上坐实；修法与 Create 自己的做法一致（bounds 初始化照抄 `searchMovedStructure`，胶框放回照抄 `addBlocksToWorld` 的"两角变换 + `SuperGlueEntity(level, AABB)`"，只是变换换成本仓 `restBox`）；没有必改项，下列全是建议。实机测试者注意第 2 条。

**核对通过（简记）**
- **崩服根因**：构造器不设 `bounds`，只有 Create 自己的搜索设；`CranePartContraption.fillBox/fillFromWorld` 第一次 `addBlock` 前补 `bounds = new AABB(BlockPos.ZERO)`，与 Create 同值；循环后仍被 `rotationBounds` 覆盖，运动 / 碰撞不变。RIG-0 起就存在，`CraneRigSpike.fillBox` 同修。对照 `searchMovedStructure` 设的其余字段：`anchor` ✓、`storage/actors/interactors/capturedMultiblocks/hasUniversalCreativeCrate` 由 `addBlock` 自己设 ✓、`glueToRemove` 本仓不用（胶自己管）✓、`pendingSubContraptions` 本仓不嵌套 ✓；只有 `seats` / `initialPassengers`（Create `moveBlock` 遇座位走 `moveSeat`）没有对应，见建议 4。
- **胶断根因**：旧 `addGlue` 把整台框减 anchor 放进每个部件的 `superglue`；`removeBlocksFromWorld` 对每个部件只按它自己的方块 encapsulate、平均边长 ≤1.01 的（单格部件、吊钩）整个丢掉 → 拆回后铰座 ↔ 吊臂那一面没有任何胶实体同时包含两格 → `isGlued` 为假 → 搜索停在铰座 → `CraneRigLayout` 报 `EMPTY_JOINT`（"关节 … 前面是空的"），与实机现象一致。
- **修法完整性**：部件 `superglue` 保持为空（`removeBlocksFromWorld` 只从 `glueToRemove` 和已有 `superglue` 来，两者都空）→ 拆回时 Create 不再放任何胶，不会与回转座放的重复；`isGlued` 收集的是 `HashSet<SuperGlueEntity>`，每个实体一框一次，组装 / 拆回循环框数不增长。`restBox`：绕回转座方块中心（角系 0.5）、轴 `DIR[facing]`、角 `snapSlew(slew)`，与 `restPose` 根部件 `axisAngle(n, snapSlew)` 绕 seed 中心同一轴线（seed 在轴上，`CraneRigLayout:99`）、同一 `CraneRigMath.axisAngle/rotate`；其余关节拆回归 0、吊钩刚体（`solve(rest=true)`），方块回到"原格绕轴转 k 个 90°"，胶框亦然 —— `KinHarness` 对 6 个正面 × 4 象限（随机 ±44° 偏差）× 每个方块格逐格核对 `restBox([c, c+1]) == [rest cell, +1]`，`glueCells > 100` 全对；两条变异（绕角不绕中心 / 不随回转转）在新代码上都被抓到（18 过），且都改变断言点的值，非等价。
- **状态场景**：拆回被拒（区块未加载，`force=false`）在放胶之前返回，`glue` 留在回转座、`assembled` 不变 ✓；部件丢失（实体没了）跳过部件但胶照放 → 空格上盖胶，Create 自己画的胶也常盖空气，无害 ✓；强制拆回（`remove()`）传同一 `glue` 后清空 ✓；组装成功 `glue` 换成新框、拆回成功换成 `List.of()`，都在 `setChanged()` 之前 ✓；存档只在 `!clientPacket` 分支写读，客户端从不持有 ✓；相对回转座存，船坞 2.8e7 量级坐标无精度问题 ✓。旧存档（部件自带裁剪过的胶、无 `CraneRigGlue`）：`contains(NBT_GLUE)` 为假 → 空表；部件的 `superglue` 仍由 Create 放回（= 修前行为），不崩、不重复，只是关节处仍缺胶（建议 2）。
- **try/catch**：只包 `assemble/disassemble` 两个调用，`catch (RuntimeException)`（不是 Throwable），`CraneRigProbeLog.error` 不受探针开关控制、slf4j 末参 Throwable 打全栈，`lastException` 进护目镜、`internal_error` 进聊天；bounds 根因已在源头修，TK-013 不变量 2 已写明"根因照样要修"→ 不构成 AGENTS.md 的"吞异常代替根因修复"。半途抛出时：拆回循环中途抛 → 已放回的部件下次按"丢失"跳过，其余照放，胶照放；组装在 `removeBlocksFromWorld` 之后抛 → 方块已离世界、实体未生成（建议 3）。修前崩服时 `MinecraftServer.runServer` 的 finally 一样 `stopServer → saveAllChunks`（凭记忆），半途状态同样落盘，兜底不比原来更糟。
- **编译面**：record 非规范构造器 `this(parts, message, List.of())` 合法（Java 17）；`CraneBaseBlockEntity` 与 `CraneRigAssembler` 同包，`msg` 包内可见；`AABB.move(double,double,double)`、`new AABB(BlockPos)`、`new AABB(6×double)`、`minX…maxZ` 公有字段、`CompoundTag.contains(String,int)/getList/putDouble/getDouble`、`ListTag.getCompound`、`Tag.TAG_LIST` 均存在（凭记忆，本文件已有同写法）；`SuperGlueEntity(Level, AABB)` 公有（javap）；`disassemble` 8 参的两个调用点都已改，无其他调用者；`CraneRigProbeLog.line(String, BlockPos, String)` 与 `error` 签名匹配；语言键中英都加。
- **不变量**：无新类（顶层约束不涉及）；`toggle/remove` 都先 `isLiveMinecraftLevel` ✓；`sendData();` 仍 4 处（:433/:512/:598/:607）✓；不加包 / 通道 / Registry ID ✓；新存档键只追加 ✓；搜索结构仍不 `removeBlocksFromWorld/startMoving` ✓；全部部件先捕获再移除、胶实体最后丢弃 ✓；TK-013 不变量 2 与无效试法已同步改写 ✓。

**问题（场景 → 会错成什么 → 修法）**
1. （低，建议）`remove()`（方块被破坏）里的 `disassemble` 没有同样的 try/catch → 若拆回在这条路上抛 RuntimeException，异常从 `setRemoved` 一路上去，仍是崩服（不过这条路不经 `addBlock`，当前已知根因不在这里）→ 与 `toggle` 同样包一层、记 ERROR，三行。
2. （低，实机注意，不改代码）用户现在的存档：已被旧代码拆回过的吊机，世界里的胶已是按部件裁剪过的；仍处组装态的吊机，部件里带的也是裁剪过的胶而回转座没有 `CraneRigGlue` → 换新 jar 后第一次拆回关节处仍缺胶、再组装仍报"前面是空的" → 实机验证前把铰座 ↔ 吊臂、臂 ↔ 吊钩的面各补一次强力胶，之后的循环才是本修复的验证；验收应写"组装 → 回转 ≠0 拆回 → 不补胶再组装成功"。
3. （低，建议）`assemble` 在 `removeBlocksFromWorld` 之后、`addFreshEntity` 之前抛出 → 方块已出世界、部件实体未生成、胶实体可能已 `discard`，兜底只记日志 → 若要更稳，可在 catch 不到的位置之前把已移除的部件 `addBlocksToWorld` 放回；当前没有已知会在这里抛的点，留作加固项。
4. （低，建议，不在本 diff 范围）手动填部件不走 `moveBlock`，Create 的 `moveSeat`（`seats` + `initialPassengers`）没有对应 → 吊机上若装 Create 座位，组装时座位不进 `seats`、坐着的玩家不被带走（旧嵌套架构的座位是 Create 自己搜的）→ 若 PL-013 要驾驶室，开卡在 `fillFromWorld` 里对 `AllBlocks.SEATS` 补 `seats.add(local)` 与乘客捕获；RIG-0/1 起即如此。
5. （低，文档）TK-013 不变量 9 的存档键清单没把 `CraneRigGlue` 加进去（不变量 2 已写）→ 执行者下次改 TK-013 时补一个词。
6. （低，记录）只包含回转座 + seed 两格的胶框（用户把吊机粘到回转座上）不满足"两格都在吊机集合"，组装时不收、不丢，留在世界里；回转 ≠0 拆回后它仍盖原 seed 格。与修前相同，无害。
7. （低，待验）吊机在 VS 船上：胶实体框与方块都按 `level` 的同一坐标系（船坞）读写，与 Create 轴承在船上一致；VS 对 `SuperGlueEntity` 是否做坐标转换本环境无 jar 核不了，实机项里加"船上组装 / 拆回 / 再组装"一条。
8. （低，记录）`origin/integrate-20261014` 在审查前又已含本两提交（merge-base = 551bc7f7f），"审后再合"顺序再次没守住；部署前以本结论为准。
