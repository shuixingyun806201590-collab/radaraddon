# GAN-2 龙门吊第二步：行走座 + 重轨（大车沿轨道走）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1 11-05：修后可开工；第 8 段必须改 1–8、建议 1–5 / 7 已补进第 3 / 4 / 7 段，建议 2 按"控制座正值 = 往前"定，不再审一轮）
- 来源：[PL-015](../plans/PL-015-gantry-crane-20261105.md) 方案 A 第二步，合并拆卡草稿里的 GAN-2（行走座）与 GAN-3（轨道与探测）——两者共用一个"大车"关节，分开交没法单独验。用户 11-05 拍板：专用重轨方块、拆开**瞬间回原位**、大车最快 **2 格/秒**；用户 11-05："一直做就行 直到把龙门吊做完"。
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话（新根关节、新方块实体类型、驱动面）
- 基线：`feat/crane-rig@3d073df48`（GAN-1 代码：直线分支、`source()`、`probeDir`、`Back` 键）｜分支名：`feat/crane-rig`（续提交）
- 部署：经 `integrate-*` 由 Grok 4.6 部署
- 相关技术卡：[TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)；[GAN-1](2026-11-05-gan1-trolley.md)；[RIG-6](2026-11-04-rig6-base-faces.md)（四面传动 + 红石）
- 不许碰：VS 物理线程 5 个钉哈希的类、`CraneLiftOps`、`ordinance_tel` / `OrdinanceTelNest*`、`wingman/*`；回转座（`crane_base`）的方块、面分配、红石和全部行为；已有关节数值；RIG-2 同步（`sendData();` 仍 4 处）；已有 Registry ID 与 NBT 键含义；不加通道 / 包 / Mixin。

## 1 目标与玩家可见结果
1. **龙门吊重轨**（`crane_rail`）：整格方块，顶上一条钢轨。放置时钢轨顺着玩家看的水平方向。人和门腿都踩在它上面。
2. **龙门吊行走座**（`crane_gantry_base`）：放在重轨那条线的一端、**压在重轨这一层上面一格**。正面朝玩家看的方向，也就是轨道延伸的方向；顶面是红石灯。从正面开始搭门架：近腿的脚踩在行走座正前方那格（也在重轨上），往上接主梁、远腿、司机室，再加 GAN-1 的小车座、吊臂头、吊钩，强力胶粘好。
3. **组装 / 拆回**：正面以外任意一面来红石组装（审查 2；代码合审 2 改字），断开就拆回；也可空手右键，规则同回转座。拆回时整台**瞬间回到组装时的位置**放回，站在门架上的人留在原地（用户选定）。
4. **开**（站在行走座后面、面朝轨道看）：
   - 后面是行走座自己的 Create 轴，开大车：正转往前（离开行走座），反转往回，最快 2 格/秒，像机械轴承一样耗应力；
   - 左面读贴着的轴，开小车（以及伸缩臂），最快 4 格/秒；
   - 右面读贴着的轴，开起升。
   - 变幅没有面，用传动控制座的变幅通道。传动控制座的回转通道开大车。
5. **能走多远**：行走座前方、下面一层连续的重轨多长，大车就能走多远，减去近腿脚的长度，最多 128 格。重轨在大车前方被拆，大车停在断头前；接上就能接着走，**不用重新组装**。往回走一直能走到组装位置。
6. **挡住就停**：大车前进或后退时，门架任何部分碰到世界方块就停（同 RIG-4，不抖）。
7. 吊钩起升、拉索吊 VS、爬绳、部件光照照旧；行走座也能放在 VS 船上（船上的龙门吊）。
- 明确不做：另一条腿下的重轨（只认行走座这条线）；弯道 / 道岔；大车自动开回再拆（用户选了瞬间回原位）；行走座区块卸载时的强制加载；正式美术（GAN-A；本卡用现有贴图拼临时模型）；两只钩抬吊（GAN-4）。

## 2 已证事实
- **回转座方块实体是唯一 tick 源，所有东西都从 `facing()` 走**：`CraneBaseBlockEntity.facing()` 恒为 `UP`（:116–118）；组装 `CraneRigAssembler.assemble(sl, pos, facing())`、拆回 `disassemble(sl, pos, facing(), parts, jointValue(0), …)`（:515–516、:653）；运动学 `solve(facing().get3DDataValue(), …)`（:598）；探测 `probeStep` 用 `facing()`（:317）；驱动的 `axisSign` 取 `facing()` 的正负（:208）。
- **搜索与布局**：`assemble` 用 `CraneSearchContraption.search(level, facing)` 从回转座 `facing` 一侧搜（:79–89）；`CraneRigLayout.layout(nodes, base, baseFacing)` 的种子格 = `offset(base, baseFacing, 1)`，根部件 = `Part(0, -1, ROOT, base, baseFacing, seed, axisOf(baseFacing), 0)`（:103–111）。
- **运动学的根**：`solve` 的根分支（:79–87）：`q = kind == ROOT ? axisAngle(DIR[baseFacing], val) : IDENTITY`，锚点 = 枢轴，不平移。HOIST 挂钩 `q = axisOf(baseFacing) == 1 ? q0 : IDENTITY`（:117）。`restPose(baseFacing, rows, slew)` 令 `v[0] = snapSlew(slew)`、其余 0（:138–149）；`restBox` 按 `snapSlew(slew)` 转胶框（:156–171）。
- **伺服 / 驱动**：GAN-1 后直线种类走 `[−back, reach]` / `[0, reach]`，`clampSpeed` 分种类上限；`CraneRigDrive.source(kind)`、`apply(s, source, …)`；`applyOne` 的 ROOT 分支乘 `axisSign`、只对 ROOT 种类（:72–81）；`stall()` 只对 ROOT 不生效（`CraneRigServo` :111–118）。
- **面**：`CraneBaseFaceMath.face(source, front)`：ROOT = 底、LUFF = 后、SLIDE = 左、HOIST = 右（左右"站在红石灯前面朝它"）（:66–83）；`clockwise`、`opposite` 现成（:35–55）；`CraneBaseFaces.rpm(level, pos, face)` 对任意面读贴面轴并按 `convertToDirection(s, opposite(face))` 归一（RIG-6）。`CraneBaseRenderer` 按 `CraneBaseFaces.face(k, front)` 画四个半轴，ROOT 用自己的转速（:34–63）。
- **方块**：`CraneBaseBlock`（`HorizontalKineticBlock + IBE`）的 `hasShaftTowards`、`getRotationAxis`、红石（`neighborChanged → scheduleTick → tick` 比 `POWERED`）、空手右键（:1–178）；BE 类型 `CRANE_BASE_BE` 只绑 `crane_base`（`RadarAddonMod` :786–793）。
- **探测的面采样**：只在运动方向分量 > 0.25 的前沿面上取样，离面 `PROBE = 0.45`，面内偏移 `FACE_SAMPLES`（`CraneRigProbeMath.samples` :36–70、`TelescopicBoomMath` :19–26）；世界方块按碰撞盒外扩 1/16 判（`CraneRigProbe` :89–118），并跳过回转座本格。水平走的门腿只探前面，不探脚下。
- **防一次拆回丢人**：拆回时部件 `snapPose` 到放回姿态（RIG-2 审查 2），机械动力按那一刻的姿态搬站在上面的实体，所以瞬间回原位时站在门架上的人留在原处（用户已接受）。

## 3 设计（定死）
### 新方块
- `crane/rig/CraneRailBlock`（顶层类，无方块实体）：`HORIZONTAL_AXIS`，放置 = 玩家水平朝向的轴；整格碰撞；`railAt(level, pos, axis)`；`PushReaction.BLOCK`（审查建议 3：胶盖到脚下重轨时 Create 直接报不可移动，不会把轨道带走）。注册 `crane_rail`（方块 + 物品、配方、掉落、中英文名、临时模型：光滑石台身 + 铁块钢轨条，轴向转 90°）。
- `crane/rig/CraneGantryBaseBlock`（顶层类，`HorizontalKineticBlock + IBE<CraneBaseBlockEntity>`，复刻 `CraneBaseBlock` 的写法，**不改** `CraneBaseBlock`）：`HORIZONTAL_FACING` = 行进方向 T（放置 = 玩家水平朝向）；`getRotationAxis` = T 的轴，`hasShaftTowards` 只有后面（T 的反面）；红石：**除正面外**五面任一有信号（`getSignal(pos.relative(d), d) > 0`，审查 2：正前方是门架的脚，脚上的拉杆 / 红石源会让组装把它带走、信号消失、拆回、又有信号——死循环）即 `POWERED`，同 CBC 炮座的排 tick 写法，`canConnectRedstone` 除正面外都可；**组装后扳手不转**（审查 4：转的是 T，整台方向当场换）；空手右键同回转座。新 BE 类型 `crane_gantry_base`，**同一个** `CraneBaseBlockEntity` 类。注册方块 + 物品 + BE 类型 + 渲染器（同 `CraneBaseRenderer`）+ 配方、掉落、中英文名与提示；临时模型：回转座的部件拼法，红石灯在顶面、正面画一个箭头面。

### 根关节"大车"
- 部件种类 `TRAVEL = 5`（只追加）。`CraneRigLayout.layout(nodes, base, baseFacing, rootKind)`（旧三参 = ROOT）；根部件 `kind = rootKind`。
- 组装时量**近脚长度** F：根部件里，从种子格起沿 T 连续、与行走座同一层的格数（≥ 1）。存进根部件行的 `back`（GAN-1 的 `Back` 键）；根部件行 `maxSlide = MAX_TRAVEL = 128`。
- 运动学：根分支对 TRAVEL：`q = IDENTITY`，锚点 = 枢轴 + `DIR[baseFacing] · val`。`restPose` 对 TRAVEL 根取 `v[0] = 0`（瞬间回原位）；BE 拆回时对行走座传 `slew = 0`（`restBox` 就不转胶框）。HOIST 的 `q` 规则不变（行走座 `baseFacing` 水平 → IDENTITY）。
- 伺服：TRAVEL 限位 `[0, reach]`（`reach = 128`）；`clampSpeed` 上限 `TRAVEL_MAX = 2.0`；可以堵转。
- 驱动：`source(TRAVEL) = ROOT`（行走座自己的轴、传动控制座回转通道）；`rate(TRAVEL) = min(TRAVEL_MAX, blocksPerSecond)`；`applyOne` 对 TRAVEL：`d = dir · axisSign`，`d > 0 → max`、否则 `min`（贴在后面、输出轴对着行走座的马达设正值 = 往前）。
- 探测：`growDir(TRAVEL) = BOTH`（GAN-1 的 `probeDir`）。**重轨检查在 `probeStep` 里**（审查 1：堵转复查直接调 `probeStep`，放在外面会每 20 tick 放行一步爬出轨道），与 HOIST 的 `loadResting` 同位。往前那一步先查重轨：从行走座下面一格的正前方（`worldPosition.below().relative(T, k)`, k = 1…）数连续的、轴向与 T 相同的重轨 R 格（数到 `MAX_TRAVEL + F` 为止，遇未加载区块即停）；下一值 `> R − F` 就挡住，原因 `"end of the gantry rail"`（纯判断 `CraneRigProbeMath.railAllows(dir, next, rails, foot)`，`dir ≤ 0` 恒放行——审查 6，方向也在纯函数里测）。再走现有的整台世界探测。往回不查重轨。
### 方块实体（同一个类，按方块区分）
- `gantry()` = 方块是 `CraneGantryBaseBlock`。`facing()`：行走座返回 `HORIZONTAL_FACING`（T），回转座照旧 `UP`。组装 / 拆回 / 运动学 / 探测全部经 `facing()`，自动跟着走。
- 组装：`CraneRigAssembler.assemble` 按 `base` 处的方块认行走座，`rootKind = TRAVEL`，F 在关节循环之后按最终 `partOf` 数（审查建议 1）写进根行。拆回（审查 5）：BE 的两处调用文本不动，`CraneRigAssembler.disassemble` 开头对 TRAVEL 根令 `slew = 0`（`restPose` / `restBox` 都吃到 0），`restPose` 保留 `v[0] = snapSlew(slew);` 原行再对 TRAVEL 根覆盖为 0。部件实体找不到时，除放回点外还查它**当前位置**（放回点沿 T 平移当前大车值）所在区块，未加载 → 拒绝拆回、提示靠近（审查 8），回转座行为不变。
- 传动控制座的回转通道对行走座按 `axisSign` 预先换号（`reportDrive`），所以控制座正值 = 往前，与马达规则一致（审查建议 2）。
- 传动控制座不把轴送进行走座（审查 3：`CraneDriveBlock.hasShaftTowards` 追加排除）。
- 面：新 `CraneBaseFaceMath.gantryFace(source, travel)`：ROOT = 后（`opposite(T)`），SLIDE = 左（`opposite(clockwise(T))`，站在后面面朝 T 的左手），HOIST = 右（`clockwise(T)`），LUFF = 无；`CraneBaseFaces.face` 按方块选表；`drive()`、渲染器都经它。
- 组装提示：行走座用自己的消息键（`message.radaraddon.crane_gantry_base.assembled / no_structure / assembled_root_only`），其余错误消息共用。
### 存档 / 网络
- 新 Registry ID：`crane_rail`、`crane_gantry_base`（方块 + 物品）、BE 类型 `crane_gantry_base`；`Kind = 5`；不加 NBT 键（F 用 GAN-1 的 `Back`）；不加通道 / 包 / Mixin。回转座存档不变。
### 明确不做
- 见第 1 段。

## 4 验收（不许删改）
离线（新 `tools/ai/test_crane_gantry.py`，javac 跑真的 `CraneRigLayout` / `CraneRigKinematics` / `CraneRigServo` / `CraneRigDrive` / `CraneRigProbeMath` / `CraneBaseFaceMath`；旧吊机测试全过）：
1. 布局：行走座在原点、T = 东，近腿 x=1 柱、主梁、远腿、主梁下小车座 + 吊臂头 + 吊钩 → 根部件种类 TRAVEL、枢轴 = 种子格；小车、吊钩部件照 GAN-1；近脚 1 格时 F = 1，脚沿 T 两格时 F = 2。旧三参 `layout` 对回转座结果逐项不变。
2. 运动学：TRAVEL 值 7.5 → 所有部件沿东平移 7.5，姿态不转；吊钩跟着；`restPose` 对 TRAVEL 根取 0（不论传入的 slew），胶框不转。
3. 伺服：限位 `[0, 128]`、速度上限 2、可以堵转；回转座的根仍可无限回转、不可堵转。
4. 驱动：`source(TRAVEL) = ROOT`；+64 RPM、`axisSign = +1` → 目标 128、2 格/秒（`rate` 封顶 2）；`axisSign = −1` 时同一 RPM 往 0；同一转速再来一次不改任何东西；回转座的 ROOT 规则不变。
5. 重轨：`railAllows`：R = 10、F = 1 时下一值 9 可、9.01 不可；R = 0 时 0 以上都不可；往回永远不查。
6. 面：`gantryFace`：T = 北时后 = 南、左 = 西、右 = 东、变幅 = 无；四个 T 各一组；回转座的 `face()` 不变。
7. 变异（至少各被一条抓到）：TRAVEL 根不平移、`restPose` 仍按 snapSlew、大车速度上限不封 2、`d` 不乘 `axisSign`、`railAllows` 不减 F、左右对调。
8. 源码：新 ID 三个都是新增、已有 ID 未改；`CraneBaseBlock` 未改；`facing()` 行走座取 `HORIZONTAL_FACING`；拆回对行走座传 0；重轨查的是 `below().relative(T, k)` 且轴向一致；方块状态 / 模型 / 物品模型 / 掉落 / 配方 / 中英文齐全；没有新通道 / 包 / Mixin；`sendData();` 仍 4 处。（审查加：重轨检查在 `probeStep` 内；拆回路径对 TRAVEL 根取 0（`disassemble` + `restPose`）；传动控制座不送轴进行走座；红石不读正面；组装后扳手不转。）
游戏内（交整合卡）：
- G1 20 格重轨 + 行走座 + 15 格跨度门架 + 小车 + 吊钩：大车前后走到头停；拆掉前方一格重轨，大车停在断头前，补上接着走。
- G2 三根轴：后 = 大车、左 = 小车、右 = 起升，方向与提示一致；传动控制座回转通道也开大车。
- G3 门架前方放一块方块 → 停，拿走 → 接着走；往回同样。
- G4 走到 10 格外拆回：整台瞬间回到组装位置放回，不丢块、不错位；再组装正常。
- G5 VS 船上一台：同 G1、G2；吊钩吊 VS 船随大车走。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [ ] 编译通过（Grok 4.7；本会话无 Minecraft / Forge 依赖，未编译）
- [x] 相关测试全跑：`test_crane_gantry` 31/31；其余吊机测试与 `test_tel_gunner` 全过（数目见第 6 段）
- [x] 回归测试在旧代码上失败：`3d073df48` 上跑 `test_crane_gantry.py` → 缺 `CraneGantryBaseBlock.java` 直接失败（功能不存在）
- [x] 无吞异常；无新增静态状态
- [x] 协议 / 存档键 / 注册 ID：新增 `crane_rail`、`crane_gantry_base`（方块、物品、BE 类型），`Kind = 5`，F 用 GAN-1 的 `Back`；无新 NBT 键、通道、包、Mixin
- [ ] 与整合线冲突文件：推送后整合会话合并时 `merge-tree`
- [x] 没有违反 TK-013 的不变量（新增第 13 条"大车"）

## 6 结果
- 提交：卡改 a2c326d63，代码 + 测试 + TK-013 cb24ce970（`feat/crane-rig`）；审查后测试补强 35b3cfe1c。
- 代码（Claude Opus 5.5）：新顶层类 `crane/rig/CraneGantryBaseBlock`（复刻回转座写法；后面自己的轴、左右读轴；红石读正面以外五面；组装后扳手不转）、`crane/rig/CraneRailBlock`（`HORIZONTAL_AXIS`、`railAt`、Create 不可移动）；`CraneRigLayout`（`TRAVEL = 5`、`MAX_TRAVEL = 128`、四参 `layout`、`footLength`）；`CraneRigKinematics`（TRAVEL 根平移，`restPose` 对 TRAVEL 根取 0，原行保留）；`CraneRigServo`（`TRAVEL_MAX = 2`）；`CraneRigDrive`（`source(TRAVEL) = ROOT`、`rate` 封 2、`applyOne` 的 TRAVEL 分支按 `axisSign`）；`CraneRigProbeMath`（`railAllows(dir, next, rails, foot)`）；`CraneBaseFaceMath.gantryFace`、`CraneBaseFaces.gantryFace`；`CraneBaseBlockEntity`（`gantry()`、`facing()`、`driveFace()`、`faceRpm` 选表、`growDir` 加 TRAVEL、`probeStep` 先查重轨、`railRun`、`reportDrive` 对行走座按朝向换号）；`CraneRigAssembler`（按方块认行走座、行走座消息键、拆回对 TRAVEL 根取 0、远端部件区块未加载拒绝拆回）；`CraneDriveBlock`（不送轴进行走座）；`CraneRigCommands`（`"travel"`）；渲染器按 `driveFace` 画半轴，并为行走座 BE 类型再注册一次；注册、创造栏、方块状态、临时模型、物品模型、掉落、配方、中英文名 / 提示 / 消息。`CraneBaseBlock` 一行未改；`sendData();` 仍 4 处；旧测试锚点全部保留（`facing()` 的 `return Direction.UP;`、`growDir` 原式、`clampSpeed` 原行、`restPose` 的 `v[0] = snapSlew(slew);`、BE 两处拆回 / 组装调用、`msg("no_structure", dir(facing))` 等）。
- 审查 1–8 全部落实；建议 1–5、7 落实，建议 2 定为"控制座正值 = 往前"，建议 6 已按做（根分支只换一行，旧锚点未动）。
- 离线：`tools/ai/test_crane_gantry.py` 31 条：第 1–6 条在真类上；第 7 条 9 个变异全被抓到（含审查加的"往回也查重轨"）；第 8 条源码检查（含审查加的 6 条）。
- 编译通过：待 Grok 4.7；运行已验：无；运行待验：G1–G5。

## 7 风险与未知
- **另一条腿悬空也照走**：只查行走座这条线的重轨（PL-015 已接受）；远腿下面没铺重轨，门架也照走。
- **区块**：部件离行走座最远 128 + 门架宽；行走座所在区块卸载时整台停住（同扁平吊机）。
- **大车压到自己的重轨**：重轨在门腿脚下一层，前沿面取样偏移不超过 0.45 + 面内偏移，不会碰到脚下那格（按 RIG-7 的 1/16 外扩核过）；实机 G1 看。
- **长门架的光照**：同 PL-015 风险，长主梁两头可能偏暗。
- **瞬间回原位**：拆回时站在门架上的人留在原地，可能悬空掉下（用户已接受）；组装位置上后来放的方块按 Create 规则被挤掉落。
- **根部件开远了**（审查建议 7）：近腿 + 主梁 + 远腿是一个根部件实体，开远后它所在区块若不再 tick / 卸载，探测跳过、不摆位，重载后跳到当前值位置；128 格在默认视距内可接受。
- **红石源别放进门架**、**胶别盖重轨**（方块提示里写）。

## 8 审查结论
（Fable 5.1，11-05，对照 `feat/crane-rig@3d073df48` 源码逐条核过第 2 段的文件:行号，均属实；GAN-1 第 8 段的同类问题逐条对过）

**结论：修后可开工。** 架构成立：同一 `CraneBaseBlockEntity` 挂两种方块可行（`IBE` 按 `getBlockEntityClass()` 判，类型只用于创建与有效方块表）；TRAVEL 根平移、`source(TRAVEL) = ROOT`、三面另开一张表、BOTH 探测对根成立（`plan` :118-134 根在第 0 行先探，子树 = 整台）；`stall()` 只对 ROOT 不生效（`CraneRigServo.java:131`），TRAVEL 能堵转；马达约定核过：贴后面、轴指向行走座的马达设 +v，`getSpeed() = v·step(T)`，`d = dir·axisSign = sign(v)`，正值 = 往前。回转座路径（facing 恒 UP、`axisSign` 恒 +1、面表不变）逐项不动。下面 8 条会让第 4 段验收或实机 G1 / G2 / G4 直接失败或引入回归，卡作者先改第 3 / 4 段，不另起返修卡。

### 必须改的
1. **重轨检查必须在 `probeStep` 里，复查也要走**（阻断）。`CraneBaseBlockEntity.java:272-286` 的堵转复查直接调 `probeStep`，不经 `plan` 的 blocker（:295-298）。若重轨检查放在 `plan` 之前或 lambda 里：堵在断头的大车每 20 tick 复查一次得"way clear"、放行一步，再被挡、再放行——以 0.1 格/20 tick 爬出轨道。与 RIG-5 审查 2 的 HOIST `loadResting`（:327-335）同位：`probeStep` 里 `parts.get(i).kind == TRAVEL && next > from[i]` 时先查重轨，返回 `Result("end of the gantry rail", …)`。第 3 段"探测"写明；第 4 段第 8 条加"重轨检查在 `probeStep` 内"。
2. **红石"任意一面"会组装 / 拆回无限循环**（高）。门架正前方那格是部件：`level.hasNeighborSignal(pos)` 读到贴在近腿脚上的拉杆 / 红石块 / 红石火把 → 组装把脚拆走 → 信号没了 → 方块 tick 比 `POWERED` 变了（`CraneBaseBlock.java:118-125` 写法）→ 拆回 → 脚放回 → 又有信号 → 再组装。改成只读后 / 左 / 右 / 上 / 下五面 `getSignal(pos.relative(d), d) > 0`（照 `frontPowered` :74-76 写成静态方法）；第 7 段写"红石源别放进门架"。
3. **`CraneDriveBlock.hasShaftTowards` 只排 `CraneBaseBlock` 实例**（`crane/CraneDriveBlock.java:72-74`；高）。行走座是新类：传动控制座沿 T 轴贴在行走座后面，轴直接送进行走座自己的网络——RIG-3 审查 1 的老问题（任何通道都开大车，且与 `reportDrive` 双算）。二选一：`CraneGantryBaseBlock extends CraneBaseBlock`，只覆写放置 / 轴 / 面 / 红石 / BE 类型，不改父类（`instanceof CraneBaseBlock` 自动成立）；或在 :74 追加排行走座。第 4 段第 8 条加这一查。
4. **组装中扳手转向整台瞬移**（高）。`HorizontalKineticBlock` 的扳手 `rotate` 改 `HORIZONTAL_FACING`；回转座上转的只是红石面，行走座上转的是 T，运动学 / 驱动 / 探测方向当场换。`CraneGantryBaseBlock` 覆写 `getRotatedBlockState`（或 `onWrenched`）：方块实体 `assembled()` 时不转。
5. **拆回传 0 的位置撞旧测试锚点**。`tools/ai/test_crane_rig_assembly.py:87` 锚死 `remove()` 里 `CraneRigAssembler.disassemble(sl, worldPosition, facing(), parts, jointValue(0), boundNow(), true, glue);`，:121 锚 toggle 里 `assemble(sl, worldPosition, facing());`，:83 锚 `restPose(facing.get3DDataValue(), CraneRigPart.rows(table), slew)`。按第 3 段"BE 对行走座传 slew = 0"改调用文本，旧测试挂。改法：BE 两处调用（:516、:654）不动，`CraneRigAssembler.disassemble` 开头 `if (!table.isEmpty() && table.get(0).kind == TRAVEL) slew = 0.0;`（:181 的 `restPose` 与 :230 的 `restBox` 都吃到 0，胶框不转）；`restPose` 自己也对 TRAVEL 根取 0，但保留 `v[0] = snapSlew(slew);` 原行再覆盖（`test_crane_rig_kinematics.py:361` 锚它）。第 3 段"方块实体"与第 4 段第 8 条"拆回对行走座传 0"改为"拆回路径对 TRAVEL 根取 0（`disassemble` + `restPose`）"。同理：`facing()` 新写法保留整句 `return Direction.UP;`（`test_crane_base_faces.py:201`）；`growDir` 保留原三元子串（`test_crane_rig_probe.py:260`，GAN-1 审查 4）；`clampSpeed` 保留 `: clamp(s, LINEAR_SPEED_MIN, TelescopicBoomMath.MAX_SLEW);`（`test_crane_rig_drive.py:129`）；TRAVEL 的 `d` 用与 ROOT 不同的写法（如 `int d = axisSign < 0 ? -dir : dir;`），否则 `test_crane_rig_drive.py:117` 的锚点不唯一、第 4 段第 7 条"`d` 不乘 `axisSign`"变异抓不准。
6. **第 4 段第 5 条"往回永远不查"离线测不到**：方向判断若留在 BE，纯函数 `railAllows(next, rails, foot)` 不知道方向（GAN-1 审查 4 同类）。签名改 `railAllows(dir, next, rails, foot)`，`dir <= 0` 恒 true；BE 只传 `probeDir` 的结果。第 3 段同步。
7. **`CraneRigCommands.KIND`（:26）要加 `"travel"`**（GAN-1 审查 8 同类）：否则 `/joints` 按 `KIND.length - 1` 夹（:82）把大车印成 trolley，探针日志 `kind()` 印 `?`（`CraneRigProbeLog.java:183-185`）。
8. **远端部件实体不在时的拆回把门架拆成两截**（中）。`CraneRigAssembler.disassemble` :185-202：实体找不到、而**放回点**（`base.offset(pivotRel)`）的区块已加载 → 记 `lost` 跳过。大车开到百格外、部件所在区块卸载而行走座区块还在时拆回：表清空、胶放回，部件实体留在卸载区块里；区块再加载时 `CranePartEntity.claimOwner` :202-209 认不了主 → 当孤儿在百格外原地放回。改：实体找不到时还查它**当前位姿**所在格（`solve(facing, rows, 当前值)` 的 anchor，BE 已有 `rows` / `servo`）是否加载，未加载 → `missing`（拒绝、提示靠近），不是 `lost`；`force` 照旧。回转座几格内不会触发，行为不变。

### 建议改的
1. F 在关节循环**之后**按最终 `partOf` 数（同 `trolleyLimits` :205-211）：从 `seed` 沿 T 数 `partOf == 0` 且与 base 同 y 的连续格；F ≥ 1 已由 GAN-1 审查 7 的守卫保证（种子格不会进子部件）。写进第 3 段。
2. 传动控制座回转通道的正负：`drive()` :208 的 `axisSign` 第一次真的出现 −1（回转座 facing 恒 UP），T = 北 / 西时控制座正转 = 往回。若要"控制座正值 = 往前"，在 `pick` 之前把 `driveSlot[ROOT]` 乘 `axisSign`（只对行走座）；或在第 1 段 / G2 写明控制座方向随 T 变。用户定。
3. 重轨方块给 `PushReaction.BLOCK`（Create 判不可移动）：胶框盖到脚下重轨时 Create 直接报不可移动，而不是把轨道拆走随门架走、再在断头上数不到轨；第 7 段写"胶别盖重轨"。
4. `CraneRigAssembler.msg` :66-68 写死 `crane_base.` 前缀，`assemble(level, base, facing)` 没有方块信息：三条行走座消息键要么给 `assemble` 加前缀参数，要么 BE 在 Outcome 之后按 `gantry()` 换键；`no_structure` 的 `dir(facing)` 对行走座印 east / west，文案按 T 写。
5. `CraneBaseFaces.face(source, Direction front)` :27-30 与渲染器 :44、BE :230 都没有方块信息：加 `gantry` 参数，两处调用传 `be.gantry()`；旧两参 `CraneBaseFaceMath.face` 保留给 `test_crane_base_faces.py:58-72`。
6. 改 `CraneRigKinematics.solve` 根分支（:82-89）前先 grep `tools/ai` 对该文件的锚点（`test_crane_rig_kinematics.py:338-361`），TRAVEL 平移另起一行，不改现有行。
7. 第 7 段补：根部件实体（近腿 + 主梁 + 远腿一体）锚在近腿，开远后它所在区块若不再 tick / 卸载，`boundPart` 为空 → 探测跳过该行（`CraneRigProbe.java:52-56`）、不摆位；重载后跳到当前值的位置。128 格在默认视距内可接受，写明。

### 未核实的
1. 两种类型共用一个 BE 类：Create `IBE.getTicker` / `withBlockEntityDo` 按 `getBlockEntityClass()` 判，本会话无 Create jar 没 javap 核。注册必须走三参构造（`RadarAddonMod.java:789` 写法；`CraneBaseBlockEntity(pos, state)` :104-106 写死 `CRANE_BASE_BE`，不能用）；渲染器在 `ClientSetup.java:216-217` 再注册一次。
2. 脚下重轨不会挡：按 `PROBE = 0.45`、`FACE_INSET = 0.45`（`TelescopicBoomMath.java:19-29`）与 `frameBlocks` 只查样点所在格（`CraneRigProbe.java:96-121`）推算，沿 T 的前沿面样点 y 不出脚那一层，与第 7 段一致；实机 G1 看。
3. 试合并：远端无 `integrate-*`，交付审查时做 `merge-tree`。
4. 瞬间回原位覆盖到组装位置上新放的方块或站着的人：Create `addBlocksToWorld` 掉落被占格的方块，用户已接受；实机 G4 注意。

代码合审：见 [docs/ai/reviews/2026-11-05-gantry-code-review-fable.md](../reviews/2026-11-05-gantry-code-review-fable.md)，结论 修后合（第 4 段 1–8 全部完成；须修：`test_crane_gantry.py:243-248` 新 ID 检查在整合线上失败 30/31，行走座提示 / 第 1 段"任意一面给红石"改为"正面以外"）。
