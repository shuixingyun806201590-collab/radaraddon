# RIG-1 吊机回转座：一次组装、按关节切分、原样拆回

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1：修后可开工；第 8 段 1–12 已补进本卡，不再审一轮）
- 来源：策划卡 [PL-013](../plans/PL-013-crane-flat-rig-20261104.md) 方案 A；草稿 [RIG-1～5](2026-11-04-rig1-5-crane-rig.md) 的 RIG-1 段。用户 11-04："继续做RIG-1-5"
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh（本机 `compileJava`、按第 4 段实机，填第 5 段编译项）
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话
- 基线：`feat/crane-rig@dbcdedcf2`（含审后本卡）｜分支名：`feat/crane-rig`（在 RIG-0 之上续提交）
- 部署：经 `integrate-*` 由 Grok 4.6 部署。RIG-0 实机不过则 RIG-1 一并退回（PL-013 方案 B）
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)；[RIG-0](2026-11-04-rig0-part-entity.md)
- 不许碰：
  - `ordinance_tel` 与 `OrdinanceTelNest*`、CBC 炮座路径、`wingman/*`；
  - 现有吊机方块（变幅铰座、伸缩钢臂、吊臂头、吊钩、传动控制座）在 `ordinance_tel` 上的旧行为。只读它们的方块状态，不改它们的类；
  - 旧 Registry ID / NBT 键 / SavedData。`RadarAddonContraptionTypes` 只许追加。

## 1 目标与玩家可见结果
- 新方块**吊机回转座**（`radaraddon:crane_base`）。在它上面用方块自由搭吊机：塔身、变幅铰座、伸缩钢臂、吊臂头加吊钩，强力胶随便上，一块胶盖整台也行。
- 空手右键回转座：整台吊机装起来，按关节切成几个部件（基座段、变幅段、伸缩滑出段、吊钩段），每个部件是一个 RIG-0 的吊机部件实体。本卡里所有关节都停在零位，吊机装好后**不动**，动是 RIG-2 的事。
- 再右键：原样拆回世界，不丢块、不错位。
- 装不起来时直接告诉玩家原因（没搭东西、方块太多、某个关节前面是空的、部件太多、有部件没加载），不再无声失败。
- 存档退出再进，装好的吊机还在，部件重新认回回转座。地上、VS 船上都行。

## 2 已证事实
- **关节与切面**（`OrdinanceTelNestOps.cutFace`，`:162`）：
  - 伸缩钢臂只认**臂端**（`TIP = true`，同向最前一节），切面 = 它的 `FACING`；后面的各节是宿主的普通方块；
  - 变幅铰座切面 = 它的 `FACING`，前方是吊臂；
  - 带吊钩的吊臂头（`CraneBoomHeadBlock.hoists`）切面 = 下方。
- **伸缩语义**（PL-011，`TelescopicBoomRenderer` 第 1–10 行注释）：臂端前方的东西整体沿 `FACING` 滑出，最多滑出臂节数个格（`boomSections` / `TelescopicBoomMath.chainLength`，`OrdinanceTelNestOps:2093`）。内节由渲染器在外节里画出。
- **反臂**（`turnReversedBooms`，72cb15a78）：0a03f46c 之前从铰座往外放的臂整串朝向反了，臂端顶着本级挂点。纠正规则：只有"臂端正对承载它的关节"才掉头。
- **旧架构组装 bug 的来源**（LIFT 卡第 6 段）：
  - 每一级都等上一级拆走方块后再搜一次世界；
  - 一块胶盖整台时，上一级组装就把胶用掉并丢弃了，下一级搜不到；
  - `assembleTelSub` 返回 null 时不留任何痕迹。
- **Create**：
  - `Contraption.searchMovedStructure`（public）按胶、附着、粘性方块搜索相连方块，fd8190b7 之后胶可以跨关节方块的切面；
  - `removeBlocksFromWorld` 会把搜到的方块和胶实体一起拿走；
  - `addBlock` 按 `anchor` 换算局部坐标；
  - `disassemble` 按每个结构自己的 `makeStructureTransform` 放回。
- **Tick 顺序**（MC 1.20.1）：服务端和客户端都是先 tick 实体，再 tick 方块实体。所以回转座方块实体在自己的 tick 里调 `setPose`，正好满足 RIG-0 "主人在实体 tick 之后摆位"的要求。
- **RIG-0 部件实体**：
  - `CranePartEntity.setPose(anchor, q)`；
  - `CranePartContraption`（自有 ContraptionType，盒子包住所有转角）；
  - 只能在"单轴、整数个 90°"姿态下拆回。

## 3 设计（定死）
### 切分：`crane/rig/CraneRigLayout`（纯 Java，无游戏类，离线可跑）
**输入**：
- 方块集：坐标打包成 long（与 `BlockPos.asLong` 相同），类型为普通 / 铰座 / 臂端 / 臂节 / 吊臂头带钩，加 `FACING`（0–5，`Direction` 顺序）。
- **分类规则**：结构里的回转座、`ordinance_tel` 一律算普通方块（本卡不做第二级回转）。
- 种子 = 回转座前方那格。

**步骤**：
1. **反臂纠正**：臂端的前方一格如果是铰座或回转座（即承载它的关节），整串同向臂节掉头。远端成为新臂端，输出里列出被掉头的格子，组装时据此改写方块状态。
2. **按距离排关节**：从种子按 6 邻接做广度优先，记下图距离。关节按距离从近到远处理，距离相同时按坐标 long 排序。
3. **切出子部件**：对仍在某部件 P 里的关节 J（切面 f）：
   - 子部件 = 从切面那侧的邻格出发，只在 P 的方块里、只在 J 切面前方的半空间（点积 > 0）内广度优先，且不经过 J；
   - 邻格不存在 → `EMPTY_JOINT`；邻格已属于别的部件 → `JOINT_TAKEN`。
4. **转心与关节参数**（与旧架构对齐，保证美术对得上）：
   - 基座段：转心 = 种子格，轴 = 回转座 `FACING` 所在的轴；
   - 变幅段：转心 = **铰座格本身**，即销轴（旧架构 `luffArm`、TK-005 "支点 = 铰座中心"）；部件 anchor = 铰座坐标；变幅轴 = `luffAxis(face)`；
   - 伸缩滑出段：转心 = 臂端前方那格，滑动方向 = 臂端 `FACING`，最大滑出 = 臂节数；
   - 吊钩段：转心 = 吊臂头下方那格。
   - 吊臂头归滑出段，吊钩归吊钩段（与 `cutFace` 一致）。
5. **上限**：部件不超过 8 个（`TOO_MANY_PARTS`）。输出顺序固定，父部件在前。
6. **已知限制**（与旧 `peelInFront` 同规则）：塔身或铰座的固定件如果在铰座切面前方、又贴着吊臂，会被划进变幅段。测试里专门有一例把这个行为记录下来。

### 回转座：`crane/rig/CraneBaseBlock` + `CraneBaseBlockEntity`（顶层类，新 ID `radaraddon:crane_base`）
- **方块**：`FACING`（6 向，默认朝上），不继承 `OrdinanceTelBlock`（否则 `kindOf` 会把它当成 `KIND_TEL`）。外观先复用 `ordinance_tel` 的方块状态和模型。
- **方块实体**：继承 `KineticBlockEntity`，背面一根轴，只把接口留出来。本卡不登记应力（`calculateStressApplied` 返回 0），也不读转速，留给 RIG-3。
- **装**（服务端；空手右键；或调用 `assemble()`）：
  1. **只搜索**：`CraneSearchContraption extends Contraption`。
     - 覆盖 `isAnchoringBlockAt(pos) = pos.equals(回转座坐标)`；
     - `searchMovedStructure(level, 前方格, null)`，强制方向传 null（`forcedDirection` 是活塞语义）；
     - 只用它的方块集（局部坐标 + anchor 还原成世界坐标），从不对它调 `removeBlocksFromWorld` 或 `startMoving`；
     - Create 自己抛的 `AssemblyException`（区块未加载、不可动方块、过大）把 `component` 原样转给玩家。
  2. **分类并切分**：给每个方块分类，跑 `CraneRigLayout`。有错误就提示玩家并结束，世界不动。
  3. **反臂改写**：被掉头的格子在世界里改写方块状态（`FACING` 反向、`TIP` 按结果；flags 2 | 16，不触发邻块重算）。
  4. **各部件自己捕获**：每个部件 `CranePartContraption.fillFromWorld(level, partAnchor, 世界坐标集)`，逐格 `capture` 再 `addBlock`（先例 `LoyalWingmanContraption.fillFromWorld`），然后 `startMoving`，bounds 用包住所有转角的立方体。
  5. **收胶**：对每一对相邻且都被捕获的方块调 `SuperGlueEntity.isGlued(level, pos, dir, set)`（与 `moveBlock` 同一规则），把胶实体收进一张表。每个胶框做 `box.move(−partAnchor)` 后放进**每一个**部件的 `superglue`，移除时由 Create 自己裁成各部件那一段。
  6. **全部捕获完，再逐个移除**：每个部件 `removeBlocksFromWorld(level, BlockPos.ZERO)`，箱子物品进各自部件的 storage；全部移除后，再把收集到的胶实体 `discard()`。
  7. **生成部件实体**：每个部件一个 `CranePartEntity`，anchor = 部件转心（变幅段是铰座），姿态恒等，主人 = 回转座坐标（新键 `CraneRigOwner`，存档和生成包都带）。
  8. **记部件表**：回转座方块实体记下每个部件的 UUID、父部件、关节类型与参数、相对回转座的转心偏移，存在新键 `CraneRigParts`、`CraneRigAssembled` 下；更新包也带这张表。
- **认领**（照 Create 受控结构的做法）：部件在 `tickContraption` 里自己 `level.getBlockEntity(ownerPos)`，是回转座就认领。两端、任何区块加载顺序都成立。回转座只持弱引用。
- **每 tick**（两端，方块实体 tick 在实体之后）：给已认领的部件摆位。本卡里关节全是零，所以姿态恒等、位置就是转心。
  - 方块实体只在 ticking 区块里 tick：部件区块在 ticking 而回转座的不在时，客户端回落到实体数据。RIG-1 是静止的，所以无害；RIG-2 要处理。
- **拆**（空手右键或 `disassemble()`）：
  - 核对每个部件在不在：认领到的，或 `ServerLevel.getEntity(uuid)` 找到的；
  - 部件转心所在区块未加载 → 拒绝并提示 `parts_missing`（文案带转心坐标），世界不动；
  - 区块已加载但实体不存在 → 判为已丢失（例如被 `/kill`），日志记一次，其余照拆；
  - 从最深的部件开始逐个 `disassemble`，最后清表。
- **回转座被破坏**：`remove()`（Create 只在区块不是卸载时才调）在服务端把在场的部件逐个拆回并清表；`onChunkUnloaded` 什么都不做。
- **孤儿部件**：部件 tick 时，主人坐标所在区块已加载，但那里不是回转座 → 以恒等姿态 `disassemble()`（方块放回，不丢）并 `warnOnce`。
- **提示（新语言键）**：只给切分错误和缺件——`message.radaraddon.crane_base.{assembled, disassembled, no_structure, empty_joint, joint_taken, too_many_parts, parts_missing}`；Create 自己的失败沿用它的文案。
- 所有入口先过 `VS2ReflectionHelper.isLiveMinecraftLevel()`；在 VS 船上时一律用船坞坐标。
- **顺手修 RIG-0**：`setPose` 只在姿态有变化时才写实体数据。现在不变也每 10 刻写一次 `ROT_TICK`，白白把实体数据弄脏。

### 明确不做
关节运动、伸缩内节和铰座里臂脚的渲染（RIG-2）；控制（RIG-3）；探测（RIG-4）；吊索（RIG-5）；第二级回转（吊臂上再放回转座）。

## 4 验收（不许删改）
### 离线
`tools/ai/test_crane_rig_layout.py` 经 javac 跑真 `CraneRigLayout`，用拼出来的方块图例：
1. 塔身 + 铰座 + 臂节若干 + 臂端（朝外）+ 吊臂头带钩 + 吊钩，一块胶 → 4 个部件，父子关系、关节类型、转心（变幅段 = 铰座格）、滑出上限都对。
2. 同一台吊机但臂整串反装（臂端顶着铰座）→ 掉头格子列出来，切分结果与例 1 相同。
3. 吊臂除了经过铰座，还有别的方块贴着塔身（会漏进父部件的情形）→ 吊臂仍归子部件（半空间规则）。
4. 铰座前方什么都没有 → `EMPTY_JOINT`；关节前格已属于别的部件 → `JOINT_TAKEN`；没有吊钩 → 3 个部件；超过 8 个部件 → `TOO_MANY_PARTS`。
4b. 已知限制的记录例：铰座切面前方、贴着塔身又贴着吊臂的平台方块，归变幅段。
5. 结果与输入顺序无关：同一图例打乱 10 次，输出完全相同。
6. 变异至少 7 个并逐个列出：
   - 去掉半空间限制；
   - 关节按远到近处理；
   - 去掉距离相同时的坐标排序（确定性）；
   - 反臂不掉头；
   - 滑出上限数错；
   - 父子挂错；
   - 变幅转心取前格。

源码检查（辅助）：
- 搜索结构覆盖了 `isAnchoringBlockAt`，强制方向为 null，从不 `removeBlocksFromWorld` / `startMoving`；
- 每个部件的 `superglue` 来自同一张胶表；所有部件的 `removeBlocksFromWorld` 都在全部捕获之后，胶实体最后才 discard；
- `remove()` 拆回、孤儿部件拆回、丢失部件放行这三条规则都在；
- 部件在自己的 tick 里认领主人；
- 方块实体 tick 里摆位；
- 装失败时世界不动（先切分、后拿走方块）；
- 部件不全时拒绝拆；
- 存档与生成包里都带主人；
- 新 ID 与新键只是追加；
- 客户端表会被清理；
- 每个入口都过 `isLiveMinecraftLevel`。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**：
  1. 用户截图里那台吊机（塔身、铰座、5 节伸缩臂、吊臂头加吊钩），用一块胶搭在回转座上：装上后 4 个部件各在原位，外观和装之前一样；
  2. 拆回原样，来回 5 次不丢块、不错位，胶也还在；
  3. 反装的旧臂也能装上；
  4. 存档退出再进，再拆，原样；
  5. 以上全部在履带车（VS 船）上再做一遍。
  6. 吊机上放一个装有物品的箱子，装拆 3 次物品不丢；
  7. 一块胶盖整台，拆回后胶框仍盖住全部方块；
  8. 装好后破坏回转座 → 整台原样回到世界；
  9. 走远让部件所在区块卸载，回来再右键拆：要么拆回，要么提示 `parts_missing` 且世界不变，不出现半台；
  10. 在船上重复第 6、8 项。
- **软项**：各种错误提示是否看得懂；装 / 拆的耗时。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7）
- [ ] 相关测试全跑（含 `test_crane_rig`、旧吊机与转台各套件）
- [ ] 回归项：新类用变异清单代替
- [ ] 无吞异常；客户端部件表清理
- [ ] 协议 / 存档键 / 注册 ID：新方块与方块实体 `radaraddon:crane_base`、新键 `CraneRigParts`、`CraneRigAssembled`、部件实体新键 `CraneRigOwner`，无新包
- [ ] 流程：本卡审过之前不推代码（审查第 9 条，b91932280 已违反一次）
- [ ] 不违反 TK-005 / RIG-0 不变量

## 6 结果
- 代码（Opus，`feat/crane-rig`）：
  - `crane/rig/CraneRigLayout`（按审查改：变幅转心 = 铰座格，新增 `JOINT_TAKEN`）；
  - `CraneSearchContraption`、`CraneRigAssembler`、`CraneRigPart`、`CraneBaseBlock`、`CraneBaseBlockEntity`；
  - `CranePartContraption.fillFromWorld` / `addGlue`；`CranePartEntity` 加主人、认领、孤儿拆回，姿态不变时不写实体数据；
  - 注册方块 / 物品 / 方块实体 `crane_base`，创造标签页；资源：方块状态、物品模型、掉落表、配方；10 条语言键。
- 离线：
  - `test_crane_rig_layout` 22 项全过，10 个变异全抓到。变异是：去掉半空间限制、关节远到近、去掉同距离时的坐标排序、反臂不掉头、滑出上限数反、子部件全挂基座、变幅轴取沿臂方向、y 无符号解包、变幅转心取前格、占用报成空；
  - `test_crane_rig_assembly` 32 项全过（组装顺序、生命周期、注册与资源）；
  - `test_crane_rig` 34 项全过；`test_log1_server_log` 通过；吊机和转台各旧套件全过。
- 编译：未跑（容器无游戏库，仅 javac 语法检查），待 Grok 4.7；运行：待验（第 4 段游戏内各项）。

- 实机反馈 11-04（用户截图："右键没反应啊"）：代码链路核对无断点（注册、方块实体、Create 基类不占右键）；根因待日志确认。先做了不改行为的提示修正：
  - 组装 / 拆回结果改发聊天栏（原来只在快捷栏上方闪一下）；
  - 手里拿着非方块、非扳手的东西右键时提示"空手右键"；
  - 前面没东西时写明正面朝哪；只装到 1 个部件时提示"整台要用强力胶粘起来"；
  - 说明文字改正（正面朝向规则、装好后用传动杆 / 传动控制座驱动）。
  - 排查：日志里搜 `[crane-rig] assemble`。
  - 用户补充（11-04）：紫色是创造马达、带箭头的是传动控制座（变幅通道），整台已粘胶、空手右键。回转座借用 `ordinance_tel` 的 TAOV antenna 模型，看不出正面，很可能吊机没搭在正面上；回转座改用自己的模型（Create 机械轴承外观，圆盘那面就是正面）。

## 7 风险与未知
- Create 的 `searchMovedStructure` 遇到别的 Create 方块会做特殊处理（轴承、活塞、底盘等会连带别的结构）。吊机上如果放了这些方块，先当普通方块处理，实机观察。
- Tick 顺序（实体先于方块实体，两端）是凭 1.20.1 源码核对的，容器里无法验证；实机以"渲染不 20 Hz 抖"为证。

## 8 审查结论
审卡：Claude Fable 5.1 / 最高，2026-11-04。证据：`scratchpad/createref/create.jar` javap（`Contraption`、`BearingContraption`、`SmartBlockEntity`、`MechanicalBearingBlockEntity`、`ControlledContraptionEntity`、`MountedStorage*`、`SuperGlueEntity`）；`CraneRigLayout`@b91932280 与 `tools/ai/test_crane_rig_layout.py`（本环境实跑：16 passed / 0 failed，7 个变异全抓到）；`OrdinanceTelNestOps`、`LoyalWingmanContraption`、TK-005、ROSTER/REVIEW。

**结论：修后可开工。** 切分算法方向正确、离线测试可信；但 §3 的 Create 接法有三处实机必挂（1、2、3），生命周期没定义（4、6），变幅转心与旧美术对不上（7）。下列 1–12 补进卡后直接开工，不必再审一轮；已推送的 `CraneRigLayout` 按 7、9 返修。

### 问题（问题 → 依据 → 改法）
1. **搜索会跳过种子格并穿过回转座吃掉地面 / 船体** → `Contraption.isAnchoringBlockAt(pos)` = `pos.equals(anchor)`（javap Contraption 1829–1835），而 `searchMovedStructure` 开头把 `anchor` 设成传入的种子格（214 行，offset 27–29）；`moveBlock` 对出队格（offset 54–64）和每个邻格（736–745）都先查它 → 种子本身被跳过、回转座不被当作边界。`BearingContraption` 覆盖为 `anchor.relative(facing.getOpposite())`（Bearing 80–89）→ `CraneSearchContraption` 必须覆盖 `isAnchoringBlockAt(pos) = pos.equals(回转座坐标)`。
2. **"强制方向 = FACING" 是活塞语义，不是边界** → `moveBlock` 760–773：邻格不可动且 `dir == forcedDirection` 时抛 `unmovableBlock`；932–944：`dir == forcedDirection` 的邻格不需要胶、不需要粘连就入队。`BearingContraption.assemble` 传 `null`（Bearing 38）→ 传 `null`。§2 的"受保护"写错：`searchMovedStructure` 是 `public`。搜索结构不调 `startMoving` / `expandBoundsAroundAxis`，只有部件调。
3. **胶与物品栏的流程不成立（物品会丢）** → `glueToRemove` 是 private 字段；胶实体只在 `removeBlocksFromWorld` 里被转成 `superglue`（`lambda$removeBlocksFromWorld$15`：`box.move(−anchor)` 后 `discard()`），再裁到本结构的方块（2464 行 offset 143–300，≤1.01 格的丢弃 604–627）。同一调用开头先 `storage.removeStorageFromWorld()`（2466–2468）：把箱子 / 仓库物品搬进**这个结构**的 storage 并清空世界 BE（`MountedStorage.removeStorageFromWorld` 157–270）。按卡 §3 第 4→5 步（部件先建、再对搜索结构 `removeBlocksFromWorld`）：物品进了被丢弃的搜索结构，部件 storage 为空，拆回时 `addStorageToWorld` 写空 → 吊机上的箱子全空；胶框也拿不到。另 `captureMultiblock`（1735–1756）就地改写 nbt 的 `Controller` 为**本结构** anchor 的局部坐标，复用搜索结构的 `StructureBlockInfo` 会二次换算（流体罐 / 仓库拆回错位）。**改法**：搜索结构只提供方块集合（`getBlocks().keySet()` + anchor 还原世界坐标），永不 `removeBlocksFromWorld` / `startMoving`；每个部件自己 `capture(level, worldPos)` → `addBlock`（`LoyalWingmanContraption.fillFromWorld:66` 先例）；胶 = 对每对相邻且都被捕获的方块调 `SuperGlueEntity.isGlued(level, pos, dir, set)`（与 `moveBlock` 785–797 同一规则，set 收集实体），每个胶框 `box.move(−partAnchor)` 放进**每个**部件的 `superglue`；然后每个部件 `removeBlocksFromWorld(level, BlockPos.ZERO)`，由 Create 裁框、搬物品、清方块；全部部件移除后再 `discard()` 收集到的胶实体。顺序必须"先捕获全部部件，再逐个移除"：移除用 `markAndNotifyBlock` flags 67（2750–2762）会触发邻块 `updateShape` 改 TIP / HOOK。§7 风险 2 随之消失（跨部件的框被裁成两段，各归其主）。
4. **回转座被破坏 / 部件失主没有定义** → `SmartBlockEntity.setRemoved` 只在 `!chunkUnloaded` 时调 `remove()`（SmartBlockEntity 195–205，区块卸载不触发）；`MechanicalBearingBlockEntity.remove()` 服务端 `disassemble()`（80–89）；`ControlledContraptionEntity.tickContraption`：控制器坐标已加载却没有控制器 → `discard()`（328–337）。**改法**：`CraneBaseBlockEntity.remove()` 服务端把在场部件逐个 `disassemble` 并清表，`onChunkUnloaded` 不动；部件 tick 时主人坐标 `level.isLoaded` 却不是回转座 → 恒等姿态下 `disassemble()`（不 discard，不丢方块）+ `warnOnce`。
5. **认领方式** → 照 Create：部件在 `tickContraption` 里自己 `level.getBlockEntity(ownerPos)`，是回转座就 `bind(this)`。两端、任何区块加载顺序都成立；`ClientLevel` 没有 UUID 索引，不必靠 `EntityJoinLevelEvent` 顺序。回转座只持弱引用表，`ServerLevel.getEntity(uuid)` 仅在拆时核对在场。若仍保留 `CraneRigClientParts` 静态表：按 level 建、`LevelEvent.Unload` 与登出时清空（REVIEW §4 静态状态）。
6. **部件死亡 = 永久锁死** → 卡只写"有部件不在就拒绝拆"，`/kill`、区块永不回来、实体损坏后回转座永远拆不掉也装不了。**改法**：`parts_missing` 文案带缺失部件的转心坐标；部件所在区块已加载（`level.isLoaded(pivot)`）且 `getEntity(uuid) == null` → 判为已丢失，允许拆回其余部件并清表，日志记一次。
7. **变幅转心与旧美术对不上** → 旧架构销轴在**铰座中心**：`luffArm` 注释（OrdinanceTelNestOps:1650–1658）、TK-005 "支点 = 铰座中心…座位再绕销轴公转"，臂脚画在铰座格里（`TelescopicBoomRenderer.foot`）。卡 §3 第 4 步、`CraneRigLayout:139`（`pivot = start`）与测试断言 `luff.pivot == P(2,5,0)` 都定成"铰座前方那格"：RIG-2 照它转就是绕错点一格，臂脚脱离铰座。**改法**：LUFF 转心 = 关节格（铰座）本身，部件 anchor = 铰座坐标（部件方块都在前方，不与铰座重叠，`makeStructureTransform` 偏移仍是 anchor）；测试改断言 `P(1,5,0)`。SLIDE（臂端前格 = 旧 `hub.worldPos.relative(face)`）、HOIST（钩格）、ROOT（种子、FACING 轴 = 轴承）与旧架构一致，不改。吊臂头留在滑出段、吊钩归吊钩段，与 `cutFace` 一致。"明确不做"补一句：铰座内臂脚与伸缩内节的渲染（RIG-2）。
8. **Tick 顺序** → 1.20.1 `ServerLevel.tick` 先 `entityTickList.forEach(tickNonPassenger)` 再 `tickBlockEntities()`；客户端 `Minecraft.tick` 先 `level.tickEntities()` 再 `level.tick()`→`tickBlockEntities()`。容器无 MC 库，凭源码记忆核对，实机以"渲染不 20 Hz 抖"为证。补两条：方块实体只在 ticking 区块 tick，部件所在区块 ticking 而回转座不 ticking 时拿不到 `setPose`，客户端回落实体数据（RIG-1 静止无害，RIG-2 要处理）；RIG-0 `setPose` 每 10 刻写 `ROT_TICK`，姿态不变也脏一次实体数据（`CranePartEntity:96–101`），本卡顺手改成只在 ROT 变化时写（低）。
9. **流程与已推代码** → b91932280（`CraneRigLayout` + 测试，03:28）在卡仍是"草稿（待审）"时已推送；ROSTER 链路是审卡后再执行，下次不许。代码本身：算法（半空间 + 关节内部 BFS + 最近关节先切 + 距离相同按 long 排序）正确，反臂规则"臂端前格是铰座或回转座就掉头"能抓到 0a03f46c 之前的反装（`turnReversed` 193–197，与 `turnReversedBooms` 只认本级挂点相比更宽，可接受）。补改：① 第 7 条转心；② 内层 `crane_base` / `ordinance_tel` 节点归 `PLAIN`，写进 §3 的分类规则（"不做第二级回转"没有落到算法）；③ 关节前格已属别的部件时现报 `EMPTY_JOINT`，改成单独错误或文案区分；④ 已知限制写进卡：塔身 / 铰座固定件若在铰座切面前方且与臂相邻，会被划进变幅段（与旧 `peelInFront` 779–807 同规则），加一例测试记录该行为。
10. **"应力 4 SU/RPM" 无出处** → 全仓没有任何 `BlockStressValues` / 应力登记，`crane_drive` 也没有；不登记时 `KineticBlockEntity` 的应力为 0。要么写明登记方式（0.5.1 的 API 是 `BlockStressValues.registerProvider(modId, IStressValueProvider)`，javap 已核），要么本卡删掉数字只留轴接口。`crane_base` 不得继承 `OrdinanceTelBlock`（`kindOf` 会把它当 `KIND_TEL`）。
11. **提示文案** → Create 自己的失败（区块未加载 / 不可动方块 / 过大）直接用 `AssemblyException.component`（public 字段）转给玩家，不另造 `too_many_blocks`；新键只给 layout 错误与 `parts_missing`。
12. **卡头** → 基线 `3ac347d5e` 早于卡本身（3541ef25d）和已推代码（b91932280），改为含审后卡的提交；状态改"已审"。执行 / 审查档位、准入、部署路径、不许碰均合 ROSTER。

### 开工前必须补进 §3 / §4
- §3：`isAnchoringBlockAt` 覆盖 + `forcedDirection = null`（1、2）；"搜索只取方块集 → 部件各自 capture/addBlock → 胶框全量喂每个部件 → 部件各自 removeBlocksFromWorld → discard 胶实体"的顺序（3）；`remove()` / 孤儿部件 / 丢失部件规则（4、6）；部件自认领主人（5）；LUFF 转心 = 铰座格（7）；内层回转座 / TEL 归 PLAIN（9）；应力登记或删数字（10）；Create 异常文案复用（11）。
- §4 离线：断言 `luff.pivot` = 铰座格；变异加"去掉距离相同时的排序"（确定性）与"LUFF 转心取前格"；加例：铰座前方与塔身相邻的平台块归属（记录行为）、关节前格已属别的部件；源码检查加：搜索结构不调 `removeBlocksFromWorld` / `startMoving`、`isAnchoringBlockAt` 已覆盖、每个部件的 `superglue` 来自同一张胶表、部件 `removeBlocksFromWorld` 都在全部捕获之后。
- §4 实机硬项加：① 吊机上放一个装有物品的箱子，装拆 3 次物品不丢；② 一块胶盖整台，拆回后胶框仍盖住全部方块；③ 装好后破坏回转座 → 整台原样回世界；④ 走远让部件区块卸载再回来右键拆 → 要么拆回、要么提示 `parts_missing` 且世界不变，不出现半台；⑤ 船上重复 ①③。
- 卡头：基线、状态（12）。
