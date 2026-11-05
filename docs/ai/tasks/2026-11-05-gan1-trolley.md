# GAN-1 龙门吊第一步：小车座（主梁上前后走的小车关节）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡，审完才写代码）
- 来源：[PL-014](../plans/PL-014-gantry-crane-20261105.md) 方案 A 第一步。用户 11-05："同时你再按照这个吊机的设计思路设计龙门吊"；拍板：A 分两步、专用重轨方块、拆开瞬间回原位、大车 2 格/秒、小车 4 格/秒。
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
- 节点种类 `TROLLEY = 6`（`Node` 加 `side` 字段与三参构造，旧两参构造 `side = 0`）；部件种类 `TROLLEY = 4`。`classify` 认小车座：`Node(TROLLEY, facing, side)`。
- 关节循环里小车（与其它关节同排序）：主梁格 `g = offset(t, side)`；`owner = partOf(t)`；`g` 不在节点里或 `partOf(g) != owner` → `EMPTY_JOINT`，`errorAt = t`。子部件 = `frontComponent(nodes, partOf, owner, g, opposite(side), t)`——**从小车座自己出发**、以主梁格为"关节"，所以**小车座跟着小车走**，主梁格留在父部件。部件 `Part(idx, owner, TROLLEY, joint = t, cut = facing, pivot = t, axis = axisOf(facing), maxSlide = ahead)`，另加 `back`。
- **限位**（循环之后、按最终 `partOf` 算）：接触格 = 小车部件里 `offset(c, side)` 属于父部件的格；`ahead` = 所有接触格中，从 `offset(c, side)` 沿 `facing` 连续仍属父部件的格数的最小值；`back` 同理沿反方向；各自上限 `MAX_TROLLEY = 64`。两头都是 0 也合法（走不动）。
- `Part` 加 `back` 字段（其它种类为 0）。

### 部件行 / 运动学 / 伺服
- `CraneRigPart` 加 `back`，NBT 新键 `Back`（只追加；缺省 0）。`Kind` 新值 4。
- 运动学：`case SLIDE, TROLLEY ->` 同一个式子（沿 `DIR[cut]` 平移 `val`，`q = p.q`）。
- 伺服：新构造 `CraneRigServo(kinds, reach, back)`，旧两参构造 = `back` 全 0；TROLLEY 的默认 / 硬限位 `[−back, reach]`；`clampSpeed` 对 TROLLEY 上限 `TROLLEY_MAX = 4.0`；默认速度同直线默认。`freshServo` 传 `back`。

### 驱动
- `CraneRigDrive.source(kind)`：TROLLEY → SLIDE，其它 = kind。`apply(s, source, rpm, axisSign)` 命令所有 `source(s.kind(i)) == source` 的关节（旧种类结果不变）。`rate(TROLLEY, rpm) = min(TROLLEY_MAX, blocksPerSecond(rpm, MAX_SLEW))`。正转 → `max`（往正面）、反转 → `min`。回转座、传动控制座、面分配都不改。

### 探测
- `growDir(TROLLEY) = BOTH`（新常量 2）：没堵转时 `dirs[i] = signum(peek − value)`（不动就 0，不探）；堵转复查按伺服里记的 `stallDir(i)` 的方向走一步。其它种类不变。
- 探针日志 / 命令的种类名加 `"trolley"`。

### 不改
- 画法（小车只是方块，Create 结构渲染）、起吊、爬绳（钢索顶取父部件里的吊臂头，父部件现在可以是小车）、光照、拆回（值取 0）、同步包（部件表本来就整表同步）。

### 存档 / 网络
- 新 Registry ID `crane_trolley`（方块 + 物品）；新 NBT 键 `Back`；`Kind = 4`。不加通道 / 包 / Mixin。旧存档无小车，原样读。

### 明确不做
- 见第 1 段；小车不单独占一个驱动面（与伸缩共用左面，PL-014 GAN-2 行走座再分配）。

## 4 验收（不许删改）
离线（新 `tools/ai/test_crane_trolley.py`，javac 跑真的 `CraneRigLayout` / `CraneRigKinematics` / `CraneRigServo` / `CraneRigDrive` 及其纯依赖；旧吊机测试全过）：
1. 布局：9 格长、沿 x 的主梁，第 3 格上骑一个小车座（正面朝东）→ 一个 TROLLEY 部件，父 = 主梁部件，部件含小车座和它上面的方块，`ahead = 5`、`back = 3`；同样位置挂在主梁下（`SIDE = UP`）结果对称；小车沿轴 3 格长、接触 3 格 → 限位按最短的那格缩；小车座侧面贴主梁、正下方不是主梁 → `EMPTY_JOINT` 且 `errorAt` 是小车座。
2. 布局：挂在主梁下的小车座下面接吊臂头 + 吊钩 → 吊臂头在小车部件里、吊钩部件的父 = 小车部件；一根主梁上两个小车座 → 两个 TROLLEY 部件，各自限位不包含对方。
3. 运动学：小车值 2.5 → 小车部件和它挂的吊钩沿正面平移 2.5；父部件回转 90° 后同一值沿转后的方向平移；值 0 = 组装位置（拆回）。
4. 伺服：限位 `[−back, ahead]`，目标超出被夹住；速度上限 4；旧两参构造对旧种类与改动前逐项相同。
5. 驱动：同一 SLIDE 源的转速同时命令伸缩和小车；+64 RPM → 小车 2.5 格/秒往正面，+256 RPM → 小车 4、伸缩 8；−RPM → 往 `−back`；同一转速第二次不再改任何东西。
6. 探测：小车往负方向走时被探（方向 −1），往正方向 +1，不动不探；堵转复查按堵转方向；其它种类的 `dirs` 与改动前相同。
7. 部件行：带 `Back` 的存读来回一致；没有 `Back` 的旧行读成 0。
8. 变异（至少各被一条抓到）：小车座留在父部件（不跟着走）、限位只按小车座一格算、只探正方向、小车速度上限回 8、`source` 不把小车归到 SLIDE。
9. 源码：`crane_trolley` 是新增 ID，已有 ID 一个没改；`classify` 认小车座；模型 / 方块状态 / 物品模型 / 掉落表 / 标签 / 中英文名齐全；没有新通道 / 包 / Mixin；`sendData();` 仍 4 处。
游戏内（交整合卡）：
- G1 固定龙门：回转座 + 两腿 + 15 格主梁 + 下挂小车座 + 吊臂头 + 吊钩，左面接轴：小车两头走到主梁尽头停，反转回来；回转不接轴就不转。
- G2 骑在主梁上的小车同样好用；两台小车同时走。
- G3 小车路上放一块方块 → 停，拿走 → 接着走，正反方向各一次，不抖。
- G4 小车塔吊：回转 + 小车同时动，吊钩吊着 VS 船跟着走；人爬钢索时跟着小车走。
- G5 拆装来回 5 次：小车回到组装位置放回，不丢块、不错位。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7）
- [ ] 相关测试全跑，各自通过数
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；无新增静态状态
- [ ] 协议 / 存档键 / 注册 ID：新增 `crane_trolley`、`Back`，其余未改
- [ ] 与整合线冲突文件
- [ ] 没有违反 TK-013 的不变量

## 6 结果
（执行者填）

## 7 风险与未知
- **布局边界**：小车侧碰到主梁那侧以外的方块（比如主梁的栏杆和小车贴着）会被算进小车，同"塔身挨着吊臂会被算进吊臂"（`CraneRigLayout` 头注释）；提示里写清"小车四周留一格空"。
- **吊臂头离主梁更近**：吊臂头若另外贴着主梁或门腿，按图距离它可能先被切，吊钩就挂在主梁上不随小车走；第 2 条验收只覆盖正常搭法，实机 G1 看。
- **部件不互相碰撞**：小车穿过主梁上别的部件（另一台小车）不会停；两台小车同轴一起开，玩家自己别让它们相撞。
- **临时模型**：正式美术前样子简陋。
- **左面共用**：同一台吊机既有伸缩臂又有小车时一起动（PL-014 已接受；GAN-2 行走座的面另分）。

## 8 审查结论
（Fable 5.1 填）
