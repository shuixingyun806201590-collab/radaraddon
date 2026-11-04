# RIG-1 吊机回转座：一次组装、按关节切分、原样拆回

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡）
- 来源：策划卡 [PL-013](../plans/PL-013-crane-flat-rig-20261104.md) 方案 A；草稿 [RIG-1～5](2026-11-04-rig1-5-crane-rig.md) 的 RIG-1 段。用户 11-04："继续做RIG-1-5"
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh（本机 `compileJava`、按第 4 段实机，填第 5 段编译项）
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话
- 基线：`feat/crane-rig@3ac347d5e`（含 RIG-0）｜分支名：`feat/crane-rig`（在 RIG-0 之上续提交）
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
  - `Contraption.searchMovedStructure`（受保护）按胶、附着、粘性方块搜索相连方块，fd8190b7 之后胶可以跨关节方块的切面；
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
- 方块集：坐标打包成 long，类型为普通 / 回转座 / 铰座 / 臂端 / 臂节 / 吊臂头带钩，加 `FACING`（0–5）；
- 种子 = 回转座前方那格。

**步骤**：
1. **反臂纠正**：臂端的前方一格如果是铰座或回转座（即它承载的关节），整串同向臂节掉头。远端成为新臂端，输出里标出被掉头的格子，供组装时改写方块状态。
2. **按距离排关节**：从种子按 6 邻接做广度优先，记录每个方块的图距离。关节（铰座、臂端、吊臂头带钩）按距离从近到远处理。
3. **切出子部件**：对每个仍在某部件 P 里的关节 J（切面 f）：
   - 子部件 C = 从 J 的切面那一侧邻格出发，在 P 的方块里做广度优先，只走 J 切面前方的半空间（点积 (p − J) · f > 0），不经过 J；
   - 把 C 从 P 移出，记下父部件、关节类型、关节格、切面。
   - C 为空就记错误 `EMPTY_JOINT(J)`。
4. **部件转心与关节参数**：
   - 基座段：转心 = 种子格，回转轴 = 回转座 `FACING` 所在的轴；
   - 变幅段：转心 = 铰座前方那格，变幅轴 = 铰座的横轴（与旧架构 `luffAxis(face)` 相同）；
   - 伸缩滑出段：转心 = 臂端前方那格，滑动方向 = 臂端 `FACING`，最大滑出 = 臂节数（臂端往后数同向节）；
   - 吊钩段：转心 = 吊臂头下方那格，起升方向 = 世界下方，吊钩始终铅垂。
5. **上限**：部件不超过 8 个，超出报 `TOO_MANY_PARTS`。输出的部件顺序固定（父在前），同一输入必得同一结果。

### 回转座：`crane/rig/CraneBaseBlock` + `CraneBaseBlockEntity`（顶层类，新 ID `radaraddon:crane_base`）
- 方块：`FACING`（6 向，默认朝上）。外观先复用 `ordinance_tel` 的方块状态和模型，单独的美术以后再做。
- 方块实体：继承 `KineticBlockEntity`，背面一根轴（同 Create 轴承，应力 4 SU/RPM）。本卡只是把轴接口留出来，不读转速，留给 RIG-3。
- **装**（服务端；空手右键；或调用方块实体的 `assemble()`）：
  1. 用 `CraneSearchContraption extends Contraption`（只用来搜，不生成实体）从前方那格做 `searchMovedStructure`，强制方向 = `FACING`，拿到全部方块、方块实体和胶框。
  2. 把每个方块分类成节点，跑 `CraneRigLayout`；有错误就给玩家提示并结束，世界不动。
  3. 反臂格按结果改写状态（`FACING` 反向、`TIP` 重算）。
  4. 每个部件建一个 `CranePartContraption`（新方法 `fillFrom(搜到的方块与方块实体子集, 转心世界坐标)`）。胶框按"框心落在哪个部件的方块里"分给那个部件，拆回时 Create 会按这份数据把胶放回去。
  5. 搜索结构执行 `removeBlocksFromWorld`，一次拿走全部方块和胶。
  6. 每个部件生成一个 `CranePartEntity`：anchor = 转心世界坐标，姿态 = 恒等，部件记下主人 = 回转座坐标（存档和生成包都带）。
  7. 回转座方块实体记下部件表：每个部件的 UUID、父部件、关节类型与参数、相对回转座的转心偏移。
- **每 tick**（两端，方块实体 tick 在实体之后）：按部件表摆位。本卡里关节全是零，姿态就是恒等，位置就是记下的转心。RIG-2 在这里接正向运动学。
- **拆**（空手右键或 `disassemble()`）：
  - 本卡里所有部件都处于恒等姿态，从最深的部件开始逐个调 `disassemble`；
  - 有部件不在（没加载或已死亡）就拒绝拆，并提示 `PARTS_MISSING`，不拆半台。
- **存档**：回转座方块实体用新键 `CraneRigParts`（部件表列表）和 `CraneRigAssembled`。部件实体由世界自己存。
  - 读档后服务端每 tick 用 `ServerLevel.getEntity(uuid)` 重新认领还没认上的部件；
  - 客户端由 `client/CraneRigClientParts` 在 `EntityJoinLevelEvent` 时按 UUID 建表、卸载时清空；
  - 回转座的更新包带部件表。
- **提示**（新语言键）：`message.radaraddon.crane_base.{assembled, disassembled, no_structure, too_many_blocks, empty_joint, too_many_parts, parts_missing, not_live}`。
- 所有入口先过 `VS2ReflectionHelper.isLiveMinecraftLevel()`。在 VS 船上时，一切都用船坞坐标。

### 明确不做
关节运动和伸缩内节渲染（RIG-2）；控制（RIG-3）；探测（RIG-4）；吊索（RIG-5）；第二级回转（吊臂上再放回转座）。

## 4 验收（不许删改）
### 离线
`tools/ai/test_crane_rig_layout.py` 经 javac 跑真 `CraneRigLayout`，用拼出来的方块图例：
1. 塔身 + 铰座 + 臂节若干 + 臂端（朝外）+ 吊臂头带钩 + 吊钩，一块胶 → 4 个部件，父子关系、关节类型、转心、滑出上限都对。
2. 同一台吊机但臂整串反装（臂端顶着铰座）→ 掉头格子列出来，切分结果与例 1 相同。
3. 吊臂除了经过铰座，还有别的方块贴着塔身（会漏进父部件的情形）→ 吊臂仍归子部件（半空间规则）。
4. 铰座前方什么都没有 → `EMPTY_JOINT`；没有吊钩 → 3 个部件；超过 8 个部件 → `TOO_MANY_PARTS`。
5. 结果与输入顺序无关：同一图例打乱 10 次，输出完全相同。
6. 变异至少 5 个并逐个列出：去掉半空间限制、关节按远到近处理、反臂不掉头、滑出上限数错、父子顺序打乱。

源码检查（辅助）：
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
- **软项**：各种错误提示是否看得懂；装 / 拆的耗时。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7）
- [ ] 相关测试全跑（含 `test_crane_rig`、旧吊机与转台各套件）
- [ ] 回归项：新类用变异清单代替
- [ ] 无吞异常；客户端部件表清理
- [ ] 协议 / 存档键 / 注册 ID：新方块与方块实体 `radaraddon:crane_base`、新键 `CraneRigParts`、`CraneRigAssembled`、部件实体新键 `CraneRigOwner`，无新包
- [ ] 不违反 TK-005 / RIG-0 不变量

## 6 结果

## 7 风险与未知
- Create 的 `searchMovedStructure` 遇到别的 Create 方块会做特殊处理（轴承、活塞、底盘等会连带别的结构）。吊机上如果放了这些方块，先当普通方块处理，实机观察。
- 胶框跨两个部件时按框心归属，拆回时可能有一小段胶没放回去。实机核对，必要时改成按部件拆分胶框。

## 8 审查结论
