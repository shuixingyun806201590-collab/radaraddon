# RIG-6 扁平吊机：回转座四面传动轴 + 正面红石组装 + 新外观

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 5.1 审）
- 来源：用户 11-04："加上红石组装吧 正好就修改一下那个回转座的模型 下面 左面 后面 右面 四个面四个传动轴模型能控制整个吊机所有功能 正面是红石激活构建面"。追问后用户选定：
  - 应力："底面真实，三面读转速"——底面是回转座真正的 Create 动力输入（耗应力），后、左、右三面只读贴着的轴的转速（不耗应力）；
  - 分工："下回转 后变幅 左伸缩 右起升"；吊机搭在**顶面**。
- 参照：[Create 附属对照](../research/2026-11-04-crane-create-addon-study.md)（CBC 炮座红石组装、Create 轴承交互）
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话
- 基线：`feat/crane-rig@95c56bbb5`｜分支名：`feat/crane-rig`（续提交）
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
  - 红石组装失败（没有吊机、没粘胶等）：没人可告诉，原因留在方块上，戴护目镜看（与右键失败同一处）。
- **四根轴**，每根都按 RIG-3 的速率、限位、封顶：
  - 底面 = 回转：底面贴传动杆，就是回转座本身的 Create 动力输入，按 4 SU/RPM 计应力（与 RIG-3 背面轴相同，只是换到底面）。转向与**同一根竖轴上朝上的机械轴承**一致；
  - 后面 = 变幅，左面 = 伸缩，右面 = 起升：只读贴在这一面、轴对着回转座的那块方块的转速，**不连进它的网络、不耗应力**（用户选定）；
  - 方向规则四面一样：**顶着这一面、输出轴对着回转座的创造马达，设正值 → 回转同朝上的轴承 / 变幅上仰 / 伸缩伸出 / 起升收绳**，设负值反向；换成一般的轴：从外面正对这一面看，轴顺时针转 = 正；
  - 过载（那根轴的网络过载）= 转速 0，那个关节停住。
- 传动控制座（`crane_drive`）照旧能用：贴着回转座、扳手切通道。同一个关节既有面上的轴又有控制座时，取 |RPM| 大的（RIG-3 的 `pick`）。
- 也不做：护目镜里逐面显示转速（用户 RIG-3 时说不做护目镜状态行）、三面耗应力、顶面接轴、旋转吊机朝向的设置。

## 2 已证事实
- **一个方块实体一个网络**（Fable RIG-3 审时 javap 过 `RotationPropagator.isConnected / getRotationSpeedModifier`）：两块方块相连要两边都 `hasShaftTowards`；回转座只有一个 `KineticBlockEntity`，四面都当真轴会把四根轴并成一个网络（不同转速 Create 直接崩掉方块）。所以只能一面真轴、三面只读——用户已选。CBC 炮座的第二路输入用的是另一个方块实体（`CannonMountInterfaceBlockEntity`），我们不加新方块实体。
- **读邻轴的现成写法**：`OrdinanceTelBlockEntity.kineticDrive()`（:144–153）：邻格方块是 `IRotate` 且 `hasShaftTowards(level, at, st, 朝我们这一面)` 才算接上。
- **Create 转速正负**（javap，`scratchpad/createref/create.jar`）：
  - `KineticBlockEntity.convertToDirection(speed, d)` = d 朝正方向时 speed，否则 −speed；
  - `CreativeMotorBlockEntity.getGeneratedSpeed()` = `convertToDirection(设定值, FACING)`，FACING 是输出轴朝向；
  - 所以输出轴朝回转座的马达（FACING = 这一面的反方向），轴上的转速 = `convertToDirection(v, face.getOpposite())`。按本卡规则读回来正好是 v。
  - `CreativeMotorBlock.getStateForPlacement`：没有"偏好朝向"（邻格没有朝它的轴）或潜行时，走 `DirectionalKineticBlock` 的放法——输出轴朝着放的人。回转座侧面对 Create 不是轴，所以马达贴侧面直接放会背对回转座，要潜行放或扳手转（写进说明文字）。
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

### 方块：`CraneBaseBlock`（改）
- 改为 `extends HorizontalKineticBlock implements IBE<CraneBaseBlockEntity>`；状态 = `HORIZONTAL_FACING`（正面）+ `POWERED`（`BlockStateProperties.POWERED`），默认 北 / 不亮。
- `getStateForPlacement`：正面 = 放置者水平朝向的反方向（朝着放的人）；`POWERED` = 当时正面有没有信号（放下时不组装）。不用 Create 的"偏好朝向"。
- `getRotationAxis` = Y；`hasShaftTowards` 只有**下**。
- 红石（照 CBC）：
  - `neighborChanged`：服务端、本 tick 未排时 `scheduleTick(pos, this, 0)`；
  - `tick(state, ServerLevel, pos, rand)`：`powered = level.getSignal(pos.relative(front), front) > 0`；与 `POWERED` 不同时先 `setBlock(pos, state.setValue(POWERED, powered), 3)`，再 `withBlockEntityDo(... be.requestAssembly(powered))`；相同什么都不做；
  - `canConnectRedstone(state, level, pos, side)`：`side == 正面的反方向` 才连（红石线从正面前方指进来时 `side` 是"线 → 回转座"的方向，凭记忆，实机项 3 核）。
- `use()`、说明文字键不变（文字改，见下）。

### 方块实体：`CraneBaseBlockEntity`（改）
- `facing()` 固定返回 `Direction.UP`（吊机总在顶面；运动学、组装、拆回、探测都不改调用）；新增 `front()` 读 `HORIZONTAL_FACING`。
- `requestAssembly(boolean want)`（服务端）：记下想要的状态（`Boolean`，不存档）。连续几次只留最后一次（信号最后是什么就是什么）。
- `tick` 开头：先处理玩家的 `toggleNextTick`（原样），再处理红石：取出想要的状态，**与 `assembled` 不同才** `toggle(null)`（没有玩家，失败只进 `lastException` 和探针行）。一行 `[crane-rig] assemble` 探针（"redstone on/off"），过开关。
- `drive()`：每个源的转速 = `pick(面上的轴, 槽)`：
  - ROOT：面上的轴 = 自己的 `getSpeed()`（底面真轴）；
  - LUFF / SLIDE / HOIST：面上的轴 = `CraneBaseFaces.rpm(level, worldPosition, 对应面)`；
  - 其余逻辑（只在变化或续转时 `apply`、只经 `commanded()`、槽清零、`axisSign` 由 `facing()` 得 +1）不变。
- 应力：不变（4 SU/RPM，只算底面这根真轴）。

### 公共类：`crane/rig/CraneBaseFaces`（新，顶层，服务端和渲染共用）
- `Direction face(int source, Direction front)`：经 `CraneBaseFaceMath`。
- `@Nullable KineticBlockEntity shaftAt(Level, BlockPos base, Direction face)`：邻格先 `level.isLoaded`；方块是 `IRotate` 且 `hasShaftTowards(level, at, st, face.getOpposite())`、方块实体是 `KineticBlockEntity` 才返回。
- `float rpm(Level, BlockPos base, Direction face)`：有轴 → `CraneBaseFaceMath.rpm(face, k.getSpeed())`，否则 0。

### 渲染：`client/CraneBaseRenderer`（新，顶层，`extends SafeBlockEntityRenderer<CraneBaseBlockEntity>`）
- 四面各画一截 `AllPartialModels.SHAFT_HALF`（`CachedBufferer.partialFacing(..., state, face)`），实心层：
  - 下：`getAngleForTe(be, be.getBlockPos(), Y)`；
  - 后 / 左 / 右：`shaftAt` 找到 → `getAngleForTe(邻格, 邻格坐标, face 轴)`；没有 → 角度 0（不转）；
  - `kineticRotationTransform(buf, be, face 轴, angle, light).renderInto(ms, solid)`。
- `ClientSetup` 里注册（紧挨 `CRANE_DRIVE_BE`）；不注册 Flywheel 实例。

### 资源
- 方块状态 `crane_base.json`：8 个变体（4 朝向 × 亮 / 不亮），北 y0、东 y90、南 y180、西 y270；不亮用 `radaraddon:block/crane_base`，亮用 `radaraddon:block/crane_base_powered`。
- 模型 `models/block/crane_base.json`（`parent block/block`，正面 = 北）：
  - 顶板 [0,12,0]–[16,16,16]：顶 `bearing_top`，四边 `mechanical_bearing_side` 上 4 行；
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
5. **变异至少 5 个并逐个列出**：左右对调；读数不看面朝向；底面取反；后 = 正面；顶面当成轴（`source(上)` 不为 −1）。

源码检查（辅助，同一个测试文件）：
- 方块：`HorizontalKineticBlock`、`POWERED`、转轴 Y、只有下面有轴；放置朝着人、`POWERED` 取初值；`neighborChanged` 只排 tick；`tick` 用 `level.getSignal(pos.relative(front), front)`、变了才写状态并 `requestAssembly`；`canConnectRedstone` 只认正面。
- 方块实体：`facing()` 固定 UP；`requestAssembly` 只记；tick 里在玩家切换之后、与 `assembled` 不同才 `toggle(null)`；`drive()` 三面经 `CraneBaseFaces.rpm` 与槽 `pick`、回转仍是 `pick(getSpeed(), 槽)`；`sendData();` 仍 4 处；无新 NBT 键。
- `CraneBaseFaces.shaftAt` 先 `isLoaded`、再 `IRotate.hasShaftTowards(..., face.getOpposite())`。
- 渲染器继承 `SafeBlockEntityRenderer`、不是 `KineticBlockEntityRenderer`、已注册；`CRANE_BASE_BE` 没有 Flywheel 实例。
- 资源：8 个变体及其 y 转角；两个模型；用到的贴图名在 create.jar / 原版里有（列名单，审查者核）；中英说明文字含"红石""顶""左""右"等。
- 公共类不引客户端类；每个入口过 `isLiveMinecraftLevel`（沿用）。

回归：`test_crane_rig*`、`test_kinetic_drive`、`test_crane_lift`、`test_crane_hook`、`test_crane_cable`、`test_telescopic_boom`、`test_boom_luff`、`test_log1_server_log` 全过。

本卡会翻转的已推断言（条目保留，只改内容）：
- `test_crane_rig_assembly.py`：方块类 `DirectionalKineticBlock` → `HorizontalKineticBlock`；模型父级 `create:block/bearing/item` → 自有模型；方块状态 6 变体 → 8 变体；
- `test_crane_rig_drive.py`：回转来源那条（`pick(getSpeed(), driveSlot[k])` 的写法）改成新写法，意思不变（回转 = 自己的轴与转台通道）；
- 其它跑出来的，逐条写进第 6 段。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**：
  1. 放回转座：红石灯面朝着你，顶面是绿色粘板，另外四面是带轴孔的齿轮箱面；各面能看到一截轴。
  2. 顶面上搭吊机、粘胶；正面贴拉杆：拉下 → 组装、灯亮；拉回 → 拆回、灯灭。上面什么都没有时拉下：不组装，护目镜看到原因。
  3. 正面前方一条红石线指进正面：能组装；同样的线指进左面 / 后面：不组装。按钮（短脉冲）：组装后马上拆回（信号最后是 0）——记录实际现象。
  4. 底面接 4 RPM：吊机 24°/s 回转；同一根竖轴另一端放一个朝上的机械轴承，两者同向；网络应力里回转座 4 SU/RPM。
  5. 后 / 左 / 右各潜行放一个创造马达（输出轴对着回转座），设 +16：变幅上仰、伸缩伸出、吊钩收绳；改 −16 反向；改 0 停。三面那截轴跟着马达转。三个马达所在网络的应力不含回转座。
  6. 同一面改用传动杆接，经反转齿轮箱反向：关节反向。
  7. Flywheel 开 / 关（`/flywheel backend`）两种都能看到四截轴在转。
  8. 传动控制座贴着回转座切到变幅，与后面的马达同时转：取 |RPM| 大的。
  9. 用扳手转回转座（未组装）：正面换方向，左右后跟着换。
  10. 在履带车（VS 船）上重做 2、4、5。
  11. 两个客户端看同一台：组装、拆回、转动都一致。
- **软项**：外观是否一眼看出正面和四根轴；说明文字是否够清楚。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7）
- [ ] 相关测试全跑
- [ ] 回归项：新纯类用变异清单代替
- [ ] 无吞异常
- [ ] 协议 / 存档键 / 注册 ID：无新包、无新键、无新 ID；方块状态属性改了（FACING 六向 → 水平朝向 + POWERED）
- [ ] 流程：本卡审过之前不推代码
- [ ] 不违反 TK-013 / TK-005

## 6 结果
（执行者填）

## 7 风险与未知
- **旧存档里的回转座**：`facing=up/down` 读成正面朝北；已经装好的旧吊机如果当时搭在侧面（墙装），拆回会按"顶面"放回，位置不对。回转座只在测试版出现过，交付时提醒：更新前把装好的吊机先拆回。
- **侧面三根不耗应力**：一个小马达就能驱动变幅 / 起升，与 RIG-3 控制座（4 SU/RPM）不一样。用户选定，只记在本卡。
- **马达放侧面会背对回转座**：Create 的放法看不到侧面的轴。说明文字写"潜行放或扳手转"，实机项 5 核。
- **`canConnectRedstone` 的方向凭记忆**：反了的话红石线不会自动指进正面（拉杆、按钮、实心方块传过来的信号不受影响），实机项 3 核，反了改一行。
- **短脉冲**：按钮 / 观察者的脉冲在下一个方块实体 tick 前就结束时，最后的想要状态是"拆"，什么都不发生；若在两个 tick 之间，则装上又拆。与 CBC 不完全一样（CBC 当场装）。
- **右键与红石混用**：右键拆了、信号还开着，不会自动再装（没有新的上升沿）；信号关了再开才装。
- **底面的轴也是回转座自己的轴**：Create 的"一个方块实体一个转速"，底面那根轴的转速就是回转座的转速；这与 RIG-3 背面轴相同，只是换了面。

## 8 审查结论
（审查者填）
