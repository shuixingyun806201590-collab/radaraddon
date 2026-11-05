# GAN-1 龙门吊第一步：小车座（主梁上前后走的小车关节）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1 11-05：修后可开工；第 8 段必须改 1–8、建议 1–5 已补进第 3 / 4 / 7 段，不再审一轮）
- 来源：[PL-015](../plans/PL-015-gantry-crane-20261105.md) 方案 A 第一步。用户 11-05："同时你再按照这个吊机的设计思路设计龙门吊"；拍板：A 分两步、专用重轨方块、拆开瞬间回原位、大车 2 格/秒、小车 4 格/秒。
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话（新关节种类、改布局 / 运动学 / 伺服 / 驱动 / 探测）
- 基线：`feat/crane-rig@f023c49a7`｜分支名：`feat/crane-rig`（续提交）
- 部署：经 `integrate-*` 由 Grok 4.6 部署
- 相关技术卡：[TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)（第 1–11 条全部适用）；[RIG-1](2026-11-04-rig1-assembly.md)、[RIG-2](2026-11-04-rig2-joints.md)、[RIG-3](2026-11-04-rig3-kinetic.md)、[RIG-4](2026-11-04-rig4-probe.md)
- 不许碰：VS 物理线程 5 个钉哈希的类、`CraneLiftOps`、`ordinance_tel` / `OrdinanceTelNest*`、`wingman/*`；已有关节（回转 / 变幅 / 伸缩 / 起升）的行为和数值；RIG-2 同步（`sendData();` 仍 4 处）；已有 Registry ID、已有 NBT 键的含义；不加通道 / 包 / Mixin。

## 1 目标与玩家可见结果
1. **新方块"龙门吊小车座"**（`crane_trolley`）：贴在主梁上面或下面放。贴哪面看放的时候点的是主梁的顶面还是底面；正面朝玩家放置时看的水平方向，扳手转 90°。正面 = 正转时小车走的方向。
2. **组装后小车会走**：小车座连同贴在它另一侧（离开主梁那侧）的方块——吊臂头、吊钩、司机室、配重——成一个部件，沿正面方向在主梁上前后走。走到主梁尽头就停：小车每一格压着主梁的地方都还得压在主梁上。
3. **怎么开**：回转座**左面**的轴（与伸缩臂共用）或传动控制座"吊臂"通道。正转往小车座正面走，反转往回走；速度按转速，规则同伸缩臂，**最快 4 格/秒**（伸缩仍最快 8）。
4. **挡住就停**：小车走的路上碰到世界方块就停，两个方向都探；挡的东西拿走就接着走（同 RIG-4，不抖）。
5. **吊钩照旧**：小车座下挂吊臂头 + 吊钩，起升、拉索吊 VS 载具、爬钢索 / 吊索都照旧，跟着小车走。
6. **拆回**：小车回到组装时的位置再放回（同"其余关节归零"）。
7. **能搭的东西**：固定龙门——回转座当一条腿的底座、回转不接轴，门架 + 主梁 + 小车座 + 吊臂头 + 吊钩；小车塔吊——回转座 + 塔身 + 水平吊臂 + 小车座；一根主梁上两个小车座就是两台小车，各走各的、同一根轴一起开。
- 明确不做：行走座、重轨（GAN-2 / GAN-3）；两只钩吊同一条船（GAN-4）；正式美术（GAN-A，本卡用现有贴图拼临时模型）；小车轮子转动的画法；小车单独一个驱动面。

## 2 已证事实
- **布局**（`crane/rig/CraneRigLayout.java`）：节点种类 `PLAIN / HINGE / TIP / SECTION / HEAD_HOOK`（:34），部件种类 `ROOT / LUFF / SLIDE / HOIST`（:36），`MAX_PARTS = 8`（:37）。关节按离种子格的图距离由近到远切（:120–124）；每个关节：`cut = cutFace(jn)`，`start = offset(j, cut, 1)` 必须在同一部件里，否则 `JOINT_TAKEN / EMPTY_JOINT`（:125–133）；子部件 = `frontComponent`（:134、:164–188）：从 `start` 出发、只走本部件、严格在关节格切面之前、不穿过关节格。**关节方块本身留在父部件**（`partOf(j)` 不改）。部件在循环后按 `partOf` 收方块（:149–155）。
- **分类**：`CraneRigAssembler.classify`（:252–265）按方块类型给节点种类；其余一律 `PLAIN`。组装只取 Create 搜到的方块（胶 / 附着规则），布局只看面相邻。
- **部件行**：`CraneRigPart`（:18–79）字段 `kind / jointRel / cut / pivotRel / axis / maxSlide / up`，NBT 键 `Parent / Kind / Joint / Cut / Pivot / Axis / Slide / Up`；`Up` 缺省时按种类补。
- **运动学**：`CraneRigKinematics.solve` SLIDE（:101–106）：`q = p.q`，`at = p.anchor + R(p.q)·(pivot − parentPivot + DIR[cut]·val)`。拆回用 `rest` 姿态，值全取 0（RIG-2 "其余关节归零"）。
- **伺服**：`CraneRigServo(kinds, reach)`（:45–64）；`defaultLimits` / `hardLimits` 的 `default` 分支是 `[0, reach]`（:324–340）；`clampSpeed` 直线上限 `TelescopicBoomMath.MAX_SLEW = 8`（:342–348）；`angular` 只认 ROOT / LUFF（:75–77）。`freshServo` 只传 `maxSlide`（BE :465–472）。
- **驱动**：`CraneRigDrive.SOURCES = 4`，`apply(s, kind, …)` 只命令 `s.kind(i) == kind` 的关节（:49–58）；直线关节正转 → `max`、反转 → `min`（:83）；速率 `rate(kind, rpm)`（:43–46）。回转座 `drive()`（BE :207–226）每个源 k 取 `faceRpm(k)` 或自己的轴；面分配 `CraneBaseFaceMath.face`：SLIDE = 左面（:66–83）；传动控制座 `BOOM → SLIDE`（`CraneDriveBlockEntity.rigKind` :165–172）。
- **探测**：`growDir(kind)`（BE :235–237）：SLIDE / HOIST = +1、LUFF = −1、其它 0（不探）；`probe()`（:246–305）只探 `dirs[i]` 方向的增长，堵转复查也按 `growDir` 的方向；`CraneRigProbeMath.plan`（:98–）对任意 `dirs[i] = ±1` 通用；伺服里的堵转有方向（`stallDir` :139）。
- **画法**：`CraneRigRenderer` 只给 `kind == SLIDE` 的子部件画内节（:93、:274），其它种类没有额外画法；部件本身的方块由 Create 结构渲染。
- **名字**：`CraneRigCommands.KIND = {"root", "luff", "slide", "hoist"}`（:26），探针日志用种类序号。
- **注册**：`RadarAddonMod` :781–790 注册 `crane_base` 方块 + 物品（同一写法照抄）；扳手转向照现有方块的 `IWrenchable`。

## 3 设计（定死）
### 方块
- `crane/rig/CraneTrolleyBlock`（顶层类，无方块实体，`IWrenchable`）：`HORIZONTAL_FACING`（正转方向）+ `SIDE = BlockStateProperties.VERTICAL_DIRECTION`（主梁在哪边：`DOWN` = 小车骑在主梁上，`UP` = 小车挂在主梁下）。放置：点的是方块底面 → `SIDE = UP`，否则 `DOWN`；`HORIZONTAL_FACING` = 玩家水平朝向。扳手：`HORIZONTAL_FACING` 顺时针转 90°。
- 注册 `crane_trolley`（新 ID，只追加）方块 + 物品、创造栏、掉落表、镐挖标签、中英文名与提示。临时模型用现有贴图拼（小车架 + 两根轮轴），8 个状态。GAN-A 出正式美术后只换模型 / 贴图。

### 布局
- 节点种类 `TROLLEY_BLOCK = 6`（审查 5：与部件种类不同名；`Node` 加 `side` 字段与三参构造，旧两参构造 `side = 0`）；部件种类 `TROLLEY = 4`。`classify` 认小车座：`Node(TROLLEY_BLOCK, facing, side)`；`layout` 的关节收集认 `TROLLEY_BLOCK`，并走自己的分支（不经 `cutFace` / 种类映射）。
- 关节循环里小车（与其它关节同排序）：主梁格 `g = offset(t, side)`；`owner = partOf(t)`；`g` 不在节点里 → `EMPTY_JOINT`，`partOf(g) != owner` → `JOINT_TAKEN`（审查建议 1），`errorAt = t`。子部件 = `frontComponent(nodes, partOf, owner, g, opposite(side), t)`——**从小车座自己出发**、以主梁格为"关节"，所以**小车座跟着小车走**，主梁格留在父部件（小车座是唯一留在子部件里的关节）。**守卫**（审查 7）：子部件若含父部件的枢轴格（根部件即种子格），报 `JOINT_TAKEN`、`errorAt = t`——小车座贴着塔身 / 门腿放时整座塔会被拉进小车。部件 `Part(idx, owner, TROLLEY, joint = t, cut = facing, pivot = t, axis = axisOf(facing), maxSlide = ahead)`，另加 `back`。
- **限位**（循环之后、按最终 `partOf` 算；格数都**不含起点格**，即最大位移）：
  - 接触格 = 小车部件里 `offset(c, side)` 属于父部件的格；`ahead` = 所有接触格中，从 `offset(c, side)` 沿 `facing` 连续仍属父部件的格数的最小值；`back` 同理沿反方向；
  - **不穿进父部件**（审查 1）：小车部件每个格 `c`、每个 `k ≥ 1`，若 `offset(c, facing, k)` 属于父部件（任何父部件格，如门腿、立柱），`ahead ≤ k − 1`；`back` 同理；
  - 取以上最小，上限 `MAX_TROLLEY = 64`；两头都是 0 也合法（走不动）。没有接触格时 0 / 0。
- `Part` 加 `back` 字段（其它种类为 0）。

### 部件行 / 运动学 / 伺服
- `CraneRigPart` 加 `back`，NBT 新键 `Back`（只追加；缺省 0）。`Kind` 新值 4。
- 运动学：`case SLIDE, TROLLEY ->` 同一个式子（沿 `DIR[cut]` 平移 `val`，`q = p.q`）。
- 伺服：新构造 `CraneRigServo(kinds, reach, back)`，旧两参构造 = `back` 全 0；TROLLEY 的 `reach` / `back` **不套** `max(1, …)`（审查 2：`ahead = 0` 就是 0）；默认 / 硬限位 `[−back, reach]`；`clampSpeed` 对 TROLLEY 上限 `TROLLEY_MAX = 4.0`（4 格/秒只定义这一处，`CraneRigDrive.rate` 引用它）；默认速度同直线默认。`freshServo` 传 `back`。

### 驱动
- `CraneRigDrive.source(kind)`：TROLLEY → SLIDE，其它 = kind。`apply(s, source, rpm, axisSign)` 命令所有 `source(s.kind(i)) == source` 的关节（旧种类结果不变）。`rate(TROLLEY, rpm) = min(TROLLEY_MAX, blocksPerSecond(rpm, MAX_SLEW))`。正转 → `max`（往正面）、反转 → `min`。回转座、传动控制座、面分配都不改。

### 探测
- 方向决定落成纯函数 `CraneRigProbeMath.probeDir(grow, stalled, stallDir, value, peek)`，BE 只调它（审查 4）。`growDir(TROLLEY) = CraneRigProbeMath.BOTH`（2），旧种类的 `growDir` 原式子保留。BOTH：没堵转 → `signum(peek − value)`（不动 0，不探）；堵转且正往反方向走 → 这个反方向（审查 3：照常进 `plan`，挡住就覆盖堵转）；堵转且不动或同向 → `stallDir`（复查照旧）。BE 循环：`dir != 0` 且（没堵转或 `dir != stallDir`）→ `dirs[i] = dir`；否则走复查。旧种类 `dir == grow == stallDir`，路径不变。
- 探针日志 / 命令的种类名加 `"trolley"`；`CraneRigCommands` 的 `Math.min(3, …)` 改按 `KIND.length - 1`（审查 8）；探针日志部件行加 `back`（审查建议 3）。

### 不改
- 画法（小车只是方块，Create 结构渲染）、起吊、爬绳（钢索顶取父部件里的吊臂头，父部件现在可以是小车）、光照、拆回（值取 0）、同步包（部件表本来就整表同步）。

### 存档 / 网络
- 新 Registry ID `crane_trolley`（方块 + 物品）；新 NBT 键 `Back`；`Kind = 4`。不加通道 / 包 / Mixin。旧存档无小车，原样读。

### 明确不做
- 见第 1 段；小车不单独占一个驱动面（与伸缩共用左面，PL-015 GAN-2 行走座再分配）。

## 4 验收（不许删改）
离线（新 `tools/ai/test_crane_trolley.py`，javac 跑真的 `CraneRigLayout` / `CraneRigKinematics` / `CraneRigServo` / `CraneRigDrive` 及其纯依赖；旧吊机测试全过）：
1. 布局：9 格长、沿 x 的主梁，第 3 格上骑一个小车座（正面朝东）→ 一个 TROLLEY 部件，父 = 主梁部件，部件含小车座和它上面的方块，`ahead = 5`、`back = 3`；同样位置挂在主梁下（`SIDE = UP`）结果对称；小车沿轴 3 格长、接触 3 格 → 限位按最短的那格缩；小车座侧面贴主梁、正下方不是主梁 → `EMPTY_JOINT` 且 `errorAt` 是小车座。
   （审查 6 定坐标：梁 x = 0..8、y = 5，座在 x = 3；3 格长例为 ahead = 4、back = 2。审查 1 / 7 加例：梁两端下面各一格腿、小车挂梁下 → ahead / back 各比按梁算少 1；挂梁下的小车座贴着门腿 / 塔身 → `JOINT_TAKEN`、`errorAt` = 小车座。）
2. 布局：挂在主梁下的小车座下面接吊臂头 + 吊钩 → 吊臂头在小车部件里、吊钩部件的父 = 小车部件；一根主梁上两个小车座 → 两个 TROLLEY 部件，各自限位不包含对方。
3. 运动学：小车值 2.5 → 小车部件和它挂的吊钩沿正面平移 2.5；父部件回转 90° 后同一值沿转后的方向平移；值 0 = 组装位置（拆回）。
4. 伺服：限位 `[−back, ahead]`，目标超出被夹住；速度上限 4；旧两参构造对旧种类与改动前逐项相同。（审查 2 加例：ahead = 0 → max = 0。）
5. 驱动：同一 SLIDE 源的转速同时命令伸缩和小车；+64 RPM → 小车 2.5 格/秒往正面，+256 RPM → 小车 4、伸缩 8；−RPM → 往 `−back`；同一转速第二次不再改任何东西。
6. 探测：小车往负方向走时被探（方向 −1），往正方向 +1，不动不探；堵转复查按堵转方向；其它种类的 `dirs` 与改动前相同。（审查 3 / 4 加例：对纯函数 `probeDir` 跑；+1 堵着时往 −1 走也被探，方向 −1。）
7. 部件行：带 `Back` 的存读来回一致；没有 `Back` 的旧行读成 0。
8. 变异（至少各被一条抓到）：小车座留在父部件（不跟着走）、限位只按小车座一格算、只探正方向、小车速度上限回 8、`source` 不把小车归到 SLIDE。（审查加：不扣父部件格、堵转时反向不探、不查父枢轴。）
9. 源码：`crane_trolley` 是新增 ID，已有 ID 一个没改；`classify` 认小车座；模型 / 方块状态 / 物品模型 / 掉落表 / 标签 / 中英文名齐全；没有新通道 / 包 / Mixin；`sendData();` 仍 4 处。
游戏内（交整合卡）：
- G1 固定龙门：回转座 + 两腿 + 15 格主梁 + 下挂小车座 + 吊臂头 + 吊钩，左面接轴：小车两头走到主梁尽头停，反转回来；回转不接轴就不转。
- G2 骑在主梁上的小车同样好用；两台小车同时走。
- G3 小车路上放一块方块 → 停，拿走 → 接着走，正反方向各一次，不抖。
- G4 小车塔吊：回转 + 小车同时动，吊钩吊着 VS 船跟着走；人爬钢索时跟着小车走。
- G5 拆装来回 5 次：小车回到组装位置放回，不丢块、不错位。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [ ] 编译通过（Grok 4.7；本会话无 Minecraft / Forge 依赖，未编译）
- [x] 相关测试全跑：`test_crane_trolley` 25/25；`test_crane_base_faces` 36、`test_crane_cable` 65、`test_crane_hook` 93、`test_crane_lift` 90、`test_crane_rig` 36、`test_crane_rig_assembly` 56、`test_crane_rig_drive` 26、`test_crane_rig_fixes` 41、`test_crane_rig_kinematics` 18、`test_crane_rig_layout` 22、`test_crane_rig_lift` 43、`test_crane_rig_probe` 19、`test_crane_rig_probes` 42、`test_crane_rope_climb` 31、`test_tel_gunner` 25，全过
- [x] 回归测试在旧代码上失败：`58cd1459d` 上跑 `test_crane_trolley.py` → `FileNotFoundError: …/crane/rig/CraneTrolleyBlock.java`（功能不存在）
- [x] 无吞异常；无新增静态状态
- [x] 协议 / 存档键 / 注册 ID：新增 `crane_trolley`（方块 + 物品）、部件行键 `Back`、`Kind = 4`，其余未改；无通道 / 包 / Mixin
- [ ] 与整合线冲突文件：推送后由整合会话合并时 `merge-tree`（本会话已对 `integrate-20261014` 做过 RIG-9 的试合并，无冲突）
- [x] 没有违反 TK-013 的不变量（TK-013 新增第 12 条"小车"）

## 6 结果
- 提交：卡改 da28bb76c，代码 + 测试 + TK-013 3d073df48（`feat/crane-rig`）。
- 代码（Claude Opus 5.5）：`crane/rig/CraneTrolleyBlock`（新，无方块实体）；`CraneRigLayout`（`TROLLEY_BLOCK = 6`、`TROLLEY = 4`、`Node.side`、`Part.back / side`、小车分支、父枢轴守卫、`trolleyLimits` + `free` + `run`）；`CraneRigPart`（`back`、键 `Back`、十参构造）；`CraneRigAssembler`（`classify`、`back` 进部件行）；`CraneRigKinematics`（`case SLIDE, TROLLEY`）；`CraneRigServo`（三参构造、`TROLLEY_MAX = 4`、限位 `[−back, reach]`、小车 reach 不抬到 1）；`CraneRigDrive`（`source()`、`apply` 按源、`rate` 引用 `TROLLEY_MAX`）；`CraneRigProbeMath`（`BOTH`、`probeDir`）；`CraneBaseBlockEntity`（`freshServo` 传 back、`growDir` 加小车、探测方向经 `probeDir`、堵转时反向照探）；`CraneRigCommands`（`"trolley"`、`KIND.length - 1`）；`CraneRigProbeLog`（部件行 `back`）；注册、创造栏、方块状态 8 态、临时模型、物品模型、掉落、配方、中英文名与提示。`sendData();` 仍 4 处。旧测试的变异锚点全部保持唯一（`rate` / `clampSpeed` 按原式子留着、小车另加一层），旧测试一条未改。
- 审查 1–8、建议 1–5 全部落实（第 3 / 4 / 7 段已改）；建议 6 无需改动。
- 离线：`tools/ai/test_crane_trolley.py` 25 条：第 1–6 条在真类上（含审查加例：两端有腿少 1、贴门腿 `JOINT_TAKEN`、两个小车座相贴 `JOINT_TAKEN`、小车骑小车合法、ahead = 0、堵转反向探 −1）；第 8 条 12 个变异全被抓到（含审查加的 5 个）；第 7 / 9 条源码检查（`Back` 存读走 MC 的 `CompoundTag`，离线只能查源码）。注：测试用的门架在 x = 0 有一条腿，挂梁下的例子按审查 1 得 back = 2（不是对称的 3）。
- 编译通过：待 Grok 4.7；运行已验：无；运行待验：G1–G5。

## 7 风险与未知
- **布局边界**：小车侧碰到主梁那侧以外的方块（比如主梁的栏杆和小车贴着）会被算进小车，同"塔身挨着吊臂会被算进吊臂"（`CraneRigLayout` 头注释）；提示里写清"小车四周留一格空"。吞进父部件枢轴（塔身 / 门腿）的情况由守卫报错（审查 7）。
- **吊臂头贴着主梁**（审查建议 5）：后切的吊臂头 `start` 是梁格、不属于小车部件 → `JOINT_TAKEN`，组装直接失败（不会挂错位置）。
- **骑在梁上的小车**（审查建议 4）：吊臂头直接放在小车座正上方时，它朝下的切面会把小车座切进吊钩部件；方块提示写"吊臂头放在小车旁边、伸出梁外"。
- **部件不互相碰撞**：小车穿过主梁上别的部件（另一台小车）不会停；两台小车同轴一起开，玩家自己别让它们相撞。
- **临时模型**：正式美术前样子简陋。
- **左面共用**：同一台吊机既有伸缩臂又有小车时一起动（PL-015 已接受；GAN-2 行走座的面另分）。

## 8 审查结论
（Fable 5.1，11-05，对照 `feat/crane-rig@58cd1459d` 源码逐条核过第 2 段的文件:行号，均属实）

**结论：修后可开工。** 架构成立（小车座随小车走、主梁格留父部件、与伸缩共用 SLIDE 源、限位进部件行、运动学复用 SLIDE 式子、旧种类路径不动）；但下面 8 条会让第 4 段验收或实机 G1 直接失败或编译不过，卡作者先改第 3 / 4 段，不另起返修卡。

### 必须改的
1. **限位只数主梁格，小车会穿进自己的门腿 / 立柱**（阻断）。`crane/rig/CraneRigProbe.java:135-136` 的 `structures` 明确排除本吊机自己的部件（`!(cp.owner() == 本座)`），`frameBlocks` :92-124 只看世界方块；门腿已在根部件里、不在世界里，所以 G1"两腿 + 主梁 + 下挂小车"走到梁端会进腿里，探测不停。第 3 段"限位"加一条：对小车部件每个格 `c` 与每个 `k ≥ 1`，若 `offset(c, facing, k)` 属于父部件（任何父部件格，不只主梁），则 `ahead ≤ k − 1`；`back` 同理；与接触格规则取最小。第 4 段第 1 条加例：梁两端下面各一格腿、小车挂在梁下 → `ahead` / `back` 比按梁算的少 1；第 8 条变异加"不扣父部件格"。G1"走到主梁尽头停"按此理解为停在腿前。
2. **`CraneRigServo` 把 reach 抬到 ≥ 1**：`crane/rig/CraneRigServo.java:59` `Math.max(1, reach[i])`。小车 `ahead = 0`（第 3 段说合法）会变成限位 `[−back, 1]`，小车开出梁端一格。新三参构造对 TROLLEY 不许套这个 max（ahead / back 允许 0）；第 4 段第 4 条加"ahead = 0 → max = 0"。
3. **堵转后反向走这一步不探**（高）。`crane/rig/CraneBaseBlockEntity.java:262-267`：只有 `!s.stalled(i)` 才给 `dirs[i]`；已堵的关节进复查分支，`dirs[i]` 留 0，`CraneRigProbeMath.plan` :102 跳过。旧种类只朝一个方向探，反向不用探，没事；小车 +1 堵住后反转往 −1 走（`dest` :106 只截 stallDir 方向，反向放行），会一格不探直接走进后面的方块。改法：堵转时若 `signum(peek − value)` 与 `stallDir(i)` 相反，仍令 `dirs[i] = signum(peek − value)` 进 `plan`（复查照旧只在 stallDir 方向，一个堵转槽够用：反向堵住就覆盖）。第 4 段第 6 条加"+1 堵着时往 −1 走也被探（方向 −1）"，第 8 条变异加"堵转时反向不探"。
4. **第 4 段第 6 条离线测不到**：方向逻辑在 `CraneBaseBlockEntity.java:235-267`（游戏类，javac 跑不了；旧 `tools/ai/test_crane_rig_probe.py:260-262` 只 grep 文本，不算测试）。方向决定要落成纯函数（如 `CraneRigProbeMath.probeDir(kind, stalled, stallDir, value, peek)`，BE 只调它），验收 6 和"只探正方向"变异对纯函数跑。旧测试 :261 断言 `growDir` 的原文子串 `kind == CraneRigLayout.SLIDE || kind == CraneRigLayout.HOIST ? 1 : kind == CraneRigLayout.LUFF ? -1 : 0`，新写法把 TROLLEY 分支放前面、保留这段子串，不改旧断言。
5. **常量名撞车，编译不过**：第 3 段节点种类 `TROLLEY = 6` 与部件种类 `TROLLEY = 4` 同在 `CraneRigLayout`（现有两组常量在 :34 / :36）。节点种类另取名（如 `TROLLEY_SEAT = 6`），部件种类 `TROLLEY = 4`，`CraneRigPart` 的 `Kind` 存 4；第 2 段 / 第 3 段同步改名。`layout` :116 的关节收集和 :140 的种类映射都要加 TROLLEY_SEAT 分支（卡没写明）。
6. **验收 1 的坐标说死**："9 格长、第 3 格、ahead = 5、back = 3"只在梁格 x = 0..8、小车座在 x = 3、计数不含 `offset(c, side)` 本格时成立；"第 3 格"按 1 起数就是 6 / 2。第 3 段写明"连续格数不含起点格（= 最大位移）"，验收 1 用坐标写（梁 x = 0..8，座在 x = 3，正面东）。接触 3 格的例子按此为 ahead = 4（x=4 起）、back = 2（x=2 起）。
7. **小车座贴着塔身 / 门腿放会把整座塔吞进小车**（高）。`CraneRigLayout.java:164-188` `frontComponent` 的半空间是"严格在主梁格之下（或之上）"且只排除主梁格本身；挂在梁下的小车座若与塔身 / 门腿相邻，塔身全部（含根部件的 `pivot = seed`，:111）被拉进小车部件，根部件丢掉自己的转心格。比铰座那条已知限制严重：竖直半空间装得下整座塔，且"小车座贴塔放"是常见搭法。第 3 段加守卫：子部件若含父部件的 `pivot`，报错、`errorAt = t`（复用 `JOINT_TAKEN` 或追加新错误码 + lang）；第 4 段第 1 条加这一例，第 7 段"四周留一格空"保留。
8. `crane/rig/CraneRigCommands.java:82` `Math.min(3, s.kind(i))` 改成按 `KIND.length - 1`，否则 `/joints` 把小车印成 hoist（第 3 段"探测"只提了加名字，漏了这处夹断）。

### 建议改的
1. `partOf(g) != owner` 报 `JOINT_TAKEN` 而非 `EMPTY_JOINT`：`CraneRigLayout.java:129-130` 对其它关节就这样分，lang 已有 `joint_taken`（`CraneRigAssembler.java:271`）。
2. 4 格/秒只定义一处（`CraneRigServo.TROLLEY_MAX`），`CraneRigDrive.rate` :43-46 与 `clampSpeed` :342-348 都引用它；否则第 8 条"上限回 8"变异要同时改两处才抓得到。
3. `CraneRigProbeLog.java:80` 部件行加 `back`；`CraneRigLayout.java:21-25` 头注释补"小车座是唯一留在子部件里的关节"。
4. 骑在梁上的小车：吊臂头若直接放在小车座正上方，`HEAD_HOOK` cut 朝下、`start` 就是小车座（:128-134），座会被切进吊钩部件。第 7 段或方块提示写"吊臂头放在小车旁边、伸出梁外"。
5. 第 7 段第 2 条写准：吊臂头同时贴着主梁时，后切的头 `start` = 梁格、`partOf != owner` → `JOINT_TAKEN`（:129），组装直接失败而不是吊钩挂错位置。
6. 存档 / 同步无额外问题：`Back` 只追加，`CraneRigPart.save` :58-70 同一份写进存档和包，客户端 `freshServo` :464-471 从同步表重建限位，两端一致；`sendData();` 仍 4 处（:453/:532/:622/:631）。拆回 `restPose` :137-148 值取 0 即组装位，成立。

### 未核实的
1. 实机：临时模型在 Create 结构渲染下的样子；两台小车同轴一起开的手感；小车吊着 VS 船横移时 `hangingShips` 忽略规则（BE :333 走 else 分支，逻辑上同伸缩）。
2. 试合并：本会话仓库远端只有 `feat/crane-rig`，没有 `integrate-*` 可比，交付审查时再做 `merge-tree`。
3. `BlockStateProperties.VERTICAL_DIRECTION` 在 1.20.1 存在（滴水石用；仓库 `client/lesson/LessonLaunch.java:342` 已引用），但与 `HORIZONTAL_FACING` 组合 8 态的方块状态 json 要执行者自己核。

代码合审：见 [docs/ai/reviews/2026-11-05-gantry-code-review-fable.md](../reviews/2026-11-05-gantry-code-review-fable.md)，结论 修后合（本卡第 4 段 1–9 全部完成，无本卡代码问题；待修两处在 GAN-2 测试与文案）。
