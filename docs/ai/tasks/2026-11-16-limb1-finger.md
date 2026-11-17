# LIMB-1 机械肢原型：手指（3 关节 4 段，上下弯 + 小幅左右）

- 状态：**待审**（`feat/mech-limb` 已推；离线测试过；**容器真客户端已验**（Forge 47.2.0 + Create 0.5.1.j + VS 2.3.0-beta.10，181 项，第 6 段），期间查出并修了吊机部件共用的发黑 bug；整模组未 gradle 编译，用户整合包运行待验）
- 来源：用户 11-16 原话：“你先大概做一条 大概是手指结构就行 也就是3个关节 4段（每段一个方块）要能上下弯曲 也能支持小幅度左右动”；“我暂时还没想好怎么操控 或者说之后的计划是有个总控制方块能编程行走幅度或者直接识别然后进行自动适配之类的”
- 执行：Claude Opus 5.5（履带会话）；允许替代：无
- 准入：推送 GitHub
- 审查：独立审查会话；合线：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP（本会话不合线，用户 11-16“不用你合线”）
- 基线：`origin/integrate-20261014@4c28a9ed7` ｜ 分支名：`feat/mech-limb`
- 部署：本卡不部署
- 相关技术卡：[TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)（扁平吊机部件实体；不变量 1 姿态、2 组装、3 伺服与同步、4 拆回、9 光照、10 不加通道照用）
- 共享文件（各一处）：`RadarAddonMod`（构造器一行 `LimbRegistry.register(bus)`）、`crane/rig/CranePartEntity.claimOwner`（吊机认领之后加 3 行：`CranePartOwner` 认领）、`crane/rig/CranePartLighter.tickLightListener`（移动包进 `FlwLightVolumeMove`，第 6 段）、`en_us` / `zh_cn`（只追加）、`tags/blocks/mineable/pickaxe.json`（追加两项）
- 不许碰：吊机行为与存档、VS 物理、网络通道、既有 Registry ID / NBT

## 1 目标与玩家可见结果

- 放 **机械肢底座**（`limb_base`，朝玩家视线），前面一排：方块、**关节**（`limb_joint`，铰销沿肢体左右）、方块、关节、方块、关节、方块 → 4 段各一格、3 个关节。空手右键底座：组装（关节和其后的方块变成部件实体）；再右键：转回 0° 放回世界。
- 每个关节：上下 ±90°、左右 ±20°；默认 45°/s。
- 操控（原型，用户未定方案）：
  - 红石：顶面 = 每个关节抬 `强度/15 × 60°`，背面 / 底面 = 往下弯；右侧 = 往右 `强度/15 × 20°`，左侧 = 往左；全部关节同一目标（握拳 / 张开）。
  - 指令（OP）：看着底座 `/radar_limb joints | joint <j> <俯仰> [偏航] | all <俯仰> [偏航] | speed <度/秒>`。
- 底座被拆：部件强制放回世界。
- 关节第一格前的方块（段 0）不动，接在底座上。

## 2 已证事实

- 扁平吊机已有“Create 结构实体被拥有者每 tick 摆姿态”的整套机制：`CranePartEntity.setPose(anchor, q)`、`snapPose` + `disassemble()`、`CranePartContraption.fillFromWorld`、`CraneRigServo`（有限位行、不环绕）、`CraneRigFollow`（客户端跟服务端进度）。部件只认吊机底座当拥有者（`claimOwner`），本卡加了 `CranePartOwner` 接口让别的方块实体也能认领，吊机路径不变（先查吊机）。
- Create `SmartBlockEntity.remove()` 只在方块被破坏时调（区块卸载不调），吊机底座同一写法（`CraneBaseBlockEntity.remove`）。

## 3 设计

- 包 `com.yourname.radaraddon.limb`，全是顶层类：
  - `LimbChain`（纯）：前方各格 → 关节位置、各动段格子；报错：无关节 / 关节横放 / 超 6 关节 / 超 16 格。
  - `LimbKinematics`（纯）：正运动学。Q<sub>j</sub> = Q<sub>j−1</sub> · R(上, −偏航) · R(右, 俯仰)；关节 j 转心 = 上一关节转心 + Q<sub>j−1</sub>·前·间距；输出行 `{anchor xyz, q wxyz}`（anchor = 转心 − 0.5，TK-013 不变量 1）。
  - `LimbJoints`（纯）：每关节两行伺服（俯仰、偏航）、限位、红石映射。
  - `LimbAssembler`：识别（未加载、空气、底座、不可破坏、Create 不能移动的方块 = 链尾）；**全部部件先 `fillFromWorld`，再逐个移除**，再生成部件实体（TK-013 不变量 2）；拆回从末端开始，`snapPose(静止姿态)` 后 `disassemble()`；缺部件时拒绝拆回（底座被破坏时强制）。
  - `LimbBaseBlock` / `LimbBaseBlockEntity` / `LimbJointBlock` / `LimbAssembly` / `LimbCommands` / `LimbRegistry`。
- 底座方块实体每 tick（两端，`isLiveMinecraftLevel` 才走）：服务端 `servo.step()`，客户端 `follow.tick` → `LimbKinematics.solve` → 重新认领（RIG-S1 写法，10 tick 一次）→ 每个部件 `beforePose` + `setPose`。
- 同步：方块实体自带更新包（不加通道、不加包），命令 / 红石变化时、动中每 20 tick、停下时各发一次；客户端包带服务端 game time `LimbGt`。
- 存档（新方块实体，新键）：`LimbAssembled`、`LimbParts`（`Id`、`K`）、`LimbJoints`（`V`、`T`、`S`）、`LimbRedstone`（只存档）。部件沿用吊机部件实体及其键（`CraneRigOwner` 指向本底座）。
- 新 Registry ID：方块 / 物品 `limb_base`、`limb_joint`，方块实体 `limb_base`。
- 明确不做：碰撞推人以外的物理（部件不是 VS 船，不进 VS 物理帧）；部件上的功能方块（Create 结构里的方块不工作，见第 7 段）；总控方块 / 步态编程；配方；物品栏分页。

## 4 验收

- `python tools/ai/test_limb.py` 61/61：
  - 识别：手指 `[底座 B J B J B J B]` → 关节 2/4/6、段 0 = 1 格；关节贴底座、长段、链尾空格、无关节 / 横放关节 / 超 6 关节 / 超 16 格各报错。
  - 正运动学（4 个朝向）：静止 = 原位；抬起、握拳、偏航方向、限位、段长不变、子段转心被父段带着走。
  - 伺服：限位、默认速度、90° 在 45°/s 下 40 tick 到位、红石映射。
  - 变异 6 个（偏航号反、关节在世界系转而非父段系、下一转心不随父段转、间距从底座量、俯仰绕前轴、不夹限位）全部被抓。
  - 接线：部件认领顺序（先吊机）、tick 顺序、同步条件、先捕获再移除、拆回从末端开始、底座被拆强制放回、指令权限。
  - 顶层类、资源 JSON、关节模型 = 碰撞形状、镐子标签、中英文键对齐。
- （追加，真机后）`test_limb` 现为 63 项：多出部件光照移动的两条接线检查（bind → move → fit、finally unbind；只在尺寸变化时按 RG8 重建纹理）。
- 吊机回归：`test_crane_rig` 35、`test_crane_rig_assembly` 56、`test_crane_rig_ship` 41、`test_crane_rig_probes` 42、`test_crane_rig_follow` 20 全过。
- 游戏内检查项（交整合）：
  1. 四个朝向各搭一根手指，组装、`/radar_limb all 60` 握拳、`all -60` 反弯、`all 0 20` 右偏，画面与碰撞一致，拆回原样。
  2. 红石顶面 15 → 每关节 +60°；去掉信号 → 回 0。
  3. 退出重进 / 区块卸载再加载：姿态保留，客户端不跳。
  4. 在 VS 船上搭一根：组装、弯曲、拆回正常。
  5. 部件里放箱子等功能方块：方块随动，**不工作**（预期，见第 7 段）。

## 5 自检

- [x] 已推送：`feat/mech-limb`（提交号见交接 / 通知）
- [x] 全源 javac（强制流程）：3851 个错误 = integrate 基线，逐文件相同；limb 新文件 0 错。**gradle 未跑**
- [x] `test_limb` 63/63；吊机五套 + `test_crane_rig_fixes` 41 全过；真机 181/181、GL 错误 0
- [x] `test_log1_server_log` 2 项失败（`RailCarriageEntity`）、`test_ground_campaign` 1 项（新注册行，合线后消失）：前者在干净 integrate 上同样失败，与本卡无关
- [x] 无吞异常：组装 / 拆回抛异常记 ERROR 全栈并提示失败（TK-013 不变量 2 写法）
- [x] 协议未改；存档键、注册 ID 只新增（见第 3 段）

## 6 结果

- 编译：全源 javac 与基线同错误数（容器无完整 Forge 构建）。测试：见第 4 段。
- **容器真客户端已验**（AIRC 的办法，`tools/ai/limb/realgame/`）：真 limb + 吊机部件源码 + 替身编成测试模组，装进真 Forge 47.2.0 + Create 0.5.1.j + VS 2.3.0-beta.10 客户端（xvfb 软件渲染）。四个朝向各一根手指 + 一条真 VS 船上一根：组装、抬 / 下弯 60、左右偏 20、顶面 / 背面红石、各关节不同角度、弯着放回、弯着拆底座、船上组装弯曲放回。每步用 Create 自己的变换逐块比独立正运动学（容差 0.02 格，实测 0.0000）、客户端逐个比服务端（0 差）、放回逐格比对：**181 项全过**。游戏内检查项 1、2、4 对应部分已在容器里验过；3（重进存档）、5（功能方块）未跑。
- **真机查出的 bug（已修）**：东、北两根手指一弯就整根发黑，`latest.log` 每帧 `GL_INVALID_VALUE in glTexSubImage3D(xoffset 0 + width 16 > 8)`。根因：Flywheel 0.6.11 的光照体积换大盒子后不重建 3D 纹理；吊机部件光盒（RIG-7 / RIG-S1）尺寸随姿态变。修法：新 `client/FlwLightVolumeMove`，`CranePartLighter` 的移动前后绑定纹理、尺寸变了按 Flywheel 同格式重建（原 `lightVolume.move(bounds)` 行保留）。修后同场景 GL 错误 0、全部正常着色。**吊机部件同样受益**（吊臂回转后发黑多半是这个）。[经验](../../../工作经验/lessons/flywheel-light-volume-grow.md)
- 同写法未改：`transition/rail/RailCarriageLighter`（CVBG 的文件），已告知整合会话。

## 7 风险与未知

- **部件上的功能方块不工作**：部件是 Create 结构实体，结构里的方块只在有 `MovementBehaviour` 时动作（Create 自带的钻头、收割机等可以）。要让任意模组方块在腿上照常工作，只能把那一段做成 VS 船（每段一条船 + 关节约束，物理帧负担随段数增长）；折中：只有放了功能方块的段做成船。由用户定方向。
- 部件的碰撞是 Create 结构碰撞（推人、站人），不进 VS 物理：拿它当腿去撑起一条 VS 船需要另外的受力路径（走 `VsPhysics`），本卡不做。
- 只在 Create 0.5.1.j 的结构实体行为上推断，转心在格中心、俯仰 ±90° 时相邻段可能互相穿插（不做自碰撞检测）。
- **LIMB-2 后续改动（11-16）**：1x1 关节属性 AXIS→FACING（未合线），放置改为“点哪个侧面就从那一面朝外长”；模型改为 D 形筒（与 2x2 / 3x3 / 5x5 同一几何，生成器 `tools/ai/limb/hinge_models.py`）；排布 / 运动学推广到 n×n 铰链，本卡第 4 段各项照旧通过（`test_limb` 87 项含全部 LIMB-1 项）。
