# TURRET-P1 炮塔座圈最小切片：激活 / 转方位 / 构件交互 / CBC 炮弹按格受击 / 收起

- 状态：**审查 11-18：P1（8.9）、P1b（8.10）、P2 返修（8.12）、P4（8.13，含补查项复核 `432183c9`）全部通过，整条分支可合线；合线前整合会话补登 `CranePartEntity` / `BlueprintContraptionPrep` 两个共享文件并解决 lang 末尾冲突**；初审（第 8 段）2 阻断 / 1 高 / 4 中已修；原报：`feat/turret-loader` 已推；离线 28 项 + 4 变异过；容器真客户端全过，见第 6 段；整模组未 gradle 编译，用户整合包运行待验
- 来源：策划卡 [PL-023](../plans/PL-023-turret-loader-20261118.md) P1；用户 11-18 "直接把这个做了"（先策划后任务卡的顺序因此压缩：本卡由执行会话自己写，**事后**交审卡 + 审代码）
- 执行：本会话（turret-loader 会话）；允许替代：无
- 准入：推送 GitHub；能跑容器真客户端（`tools/ai/turret/realgame/`）
- 审查：独立审查会话，A 或 B 档最高强度（碰新方块存档键、CBC 钩子）；合线：整合会话（本会话不合线）
- 基线：`integrate-20261014@6d0b11a6`｜分支名：`feat/turret-loader`（含 `plan/turret-loader` 的策划卡）
- 部署：本卡不部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（本卡新建）；TK-005、TK-010、TK-013（CBC / 吊机）、TK-016、TK-018、TK-017
- P1b 另动 `rcws/RcwsStationBlockEntity`（1 处）、`rcws/RcwsMountPose`（3 处）、`rcws/MgRcwsBlock`（形状）、`client/RcwsStationRenderer`（1 处），新增 `rcws/RcwsTurretFrame`——**需与 rcws owner 协调**，见 6b
- 审查 B1 的修法动两处 blueprint 共享文件：`blueprint/BlueprintControlCraft.looksLikeHullContraption`、`blueprint/BlueprintContraptionPrep.disassembleBeforeCapture`——整合会话 11-18 批准并登记（`FullShipIO` 不动）。审查 8.10 L15：后者无调用者，已删（9.2），该函数恢复原样
- P4 预审返修（9.3）另动三处共享文件，各只加一个窄口子、原有行为不变：`destruction/DestructionBreaker.breakBlock`（遇座圈先通知，整合会话 11-18 批准）、`blueprint/BlueprintContraptionPrep.disassembleControlCraftFlaps`（开头调一次 `TurretWrecks.settleForCapture`，整合会话 11-18 定的方向 ①）、`crane/rig/CranePartEntity.handlePlayerInteraction`（新覆写：无主部件 + 扳手 → `TurretWrecks.wrenchOnWreck`，其余走 Create 原逻辑；方向 ② 的入口，**crane owner 待整合会话登记**）
- 共享文件（各一行）：`RadarAddonMod`（注册 `TurretRegistry`）、`mixins.radaraddon.json`（一条混入）、`pickaxe.json`（一个 id）、`lang/zh_cn.json` `lang/en_us.json`（文件末尾追加 11 键）
- 不许碰：`crane/*`、`limb/*`、`crew/*`、`ai/ground/*`、`GroundTurretArmor` 与它的混入、VS 物理、主通道、既有 Registry ID / NBT

## 1 目标与玩家可见结果
车体（VS 船）或地面上放**炮塔座圈**，上面搭炮塔并用强力胶粘成一体。扳手或空手右键座圈 → 炮塔激活，整体绕座圈转（P1 用 `/radar_turret yaw <度> [度/秒]` 转；炮和瞄准在 P2 / P3）。激活时：拉杆、木门、木活板门、栅栏门、箱子、座椅照常右键可用；CBC 炮弹打中哪一格，按 CBC 自己的装甲数值判穿——穿了那格消失、弹带剩余穿深继续飞，没穿就停在那格；机炮弹累积伤害，够了才碎。再右键一次 → 炮塔回正、落回成真方块（被打掉的格是空的，拉杆 / 活板门保持点过的状态，胶还在）。

## 2 已证事实
见 [TK-022](../../../工作经验/tech/TK-022-turret-ring.md)"已证事实"1–6 与 [PL-023](../plans/PL-023-turret-loader-20261118.md) §3（现有炮塔口、受击代理、VS 船受击链路的文件:行号）。不变量、无效试法按 PL-023 §5 抄入的清单执行。

## 3 设计
### 3.0 方案与默认取舍（用户未单独拍板，可随时改）
选 [PL-023](../plans/PL-023-turret-loader-20261118.md) 方案 A（自有炮塔构件 + "构件像船"层）：与用户"和 TAOV 炮塔思路差不多""不能是 VS 结构"一致，每一步有本仓先例；方案 B（VS 子船 + 约束）、C（沿用 TAOV 结构炮塔）的比较见 PL-023 §4。PL-023 §7 的 13 道澄清题全部按卡上建议执行；本卡用到的是第 1、5、6、7、8、12、13 题（方案 A；扳手 / 空手右键激活；回正后落回真方块；被打掉的方块直接消失；悬空碎块 P1 不处理；一个座圈一层不嵌套；地面也能用）。

| 类（均顶层，`com.yourname.radaraddon.turret`） | 职责 |
|---|---|
| `TurretRegistry` | 新 id：方块 / 物品 / 方块实体 `turret_ring`（只追加） |
| `TurretRingBlock` | 右键（扳手 / 空手；潜行放行）请求切换；拆除时交方块实体放回 |
| `TurretRingBlockEntity` | 唯一 tick 源；`CranePartOwner`；方位伺服（`CraneRigServo` 一行）+ 客户端跟随（`CraneRigFollow`）；每刻给部件实体摆姿态；`command(who, yaw, slew)` / `halt(who)` / `requestToggle`；`breakBlock` / `addPartial`（机炮累积伤害，每 20 刻回落 3）；存档键 `TurretActive / TurretPart / TurretYaw / TurretGlue / TurretStow / TurretLost / TurretDmg` |
| `TurretAssembler` / `TurretAssembly` | 激活（Create 搜索只认方块集 → 捕获 → 记胶框 → 移除 → 生成部件）与收起（剔空气项 → 回正姿态 → `disassemble` → 放回胶） |
| `TurretHits` | CBC `onClip` 的落点：线段进部件局部格、逐格求交、按 CBC 算式与装甲表逐块结算 |
| `TurretRay` / `TurretPen` / `TurretLease` | 纯 Java：逐格步进；CBC 大炮 / 机炮穿甲算式；写者租约（手 > 车组 > AI，40 刻超时） |
| `TurretCommands` | `/radar_turret status | toggle | yaw | stop`（OP，看着座圈） |
| `mixin/cbc/MixinAbstractCannonProjectileTurretBlocks` | `AbstractCannonProjectile.onClip` 头部，反射进 `TurretHits.tryClip(Entity, Object, Vec3, Vec3)` |

- 线程：全在服务端主线程（CBC 在实体 tick 里 clip）；客户端只有座圈方块实体 tick 摆部件。
- 网络：无新通道、无新包。座圈自己的方块实体更新包（命令时、转动中每 10 刻、停下一次）+ Create 现成的构件方块变更包。主通道不动。
- 存档：新键只追加；旧档无座圈。部件实体由 Create 自己存（结构类型沿用 `crane_part`）。
- 坐标：部件实体在座圈所在坐标系（世界或船坞）；受击时世界线段经 `VsPhysics.pointToLocal` 进船坞，法线与效果点经 `directionToWorld / pointToWorld` 回世界（TK-001）。
- **与策划卡的两处偏差**：① 收起用 Create 的 `disassemble`（内部是 `addBlocksToWorld`，同吊机 / 机械肢），不是 PL-023 抄入的"自有静默写入"——P1 的目标格在激活期间本来就是空的，容器对照 0 差异；有人往空位里放了方块时按 Create 轴承的规则处理（落点方块掉落）。② 跳弹：P1 里弹打在炮塔上跳弹 = 弹被挡下（CBC 会让它改向继续飞）。
- 明确不做（PL-023 P2–P6）：炮、俯仰、`GroundTurretPort` / `CrewGunBackend` 实现；过穿爆炸、榴弹、我们自己的武器；悬空碎块；座圈被毁的后果；非 Create 自带的交互；炮塔等效配重；红石激活；嵌套 / 炮塔上的炮塔（遇到即拒绝）。

## 4 验收（判据在 PL-023 §6 先写；容器场景细则见 `tools/ai/turret/realgame/README.md`）
1. 离线：`tools/ai/turret/test_turret_pure.sh --mutate` 全过，4 个变异被抓。
2. 容器真客户端 S（船上，船抬高 + 偏航 30° + 俯仰 8°）：
   - 激活：部件方块数 = 搭建数；船坞炮塔格全空；座圈 / 甲板 / 对照块不动；胶实体由座圈保管。
   - 转 37°：服务端到位；Create 变换与"MC 偏航"约定一致；客户端部件姿态 = 服务端；手动占用时 AI 写入被拒。
   - 交互：真使用键点拉杆、木活板门，服务端与客户端构件里的状态都翻转。
   - 受击：木板快弹 / 铁块快弹 / 木板慢弹三组，炮塔与甲板（CBC 原生）"碎 / 不碎"一致；相邻块在；被挡的弹被移除；客户端一致。
   - 穿孔：沿对穿孔射击不掉炮塔块，孔后的世界方块被打掉。
   - 机炮：打碎同材质方块所需发数，炮塔 = 甲板。
   - 收起：每格 = 搭建状态减去被打掉的，拉杆 / 活板门保持；胶回来；无残留部件；再激活 / 转 −90° / 再收起仍一致。
3. 容器 G（地面座圈）：激活、转 45°、打掉顶块、收起。
4. 容器 X：空座圈、炮塔里有座圈 → 拒绝，世界不变。
5. `GL_INVALID` 0；日志无 `[turret] … failed`。
6. 游戏内检查项（交整合卡；用户整合包）：真 CBC 炮（含 5.8.3edited）打激活的炮塔；车在行驶 / 转向中受击；存档退出重进后炮塔角度与已掉的格；多人第二客户端；TAOV 池船上的座圈（质量线，TK-010）；光影下炮塔明暗。

## 5 自检
- [x] 已推送：P1 `464acaf4`；P1b `a3c24ba4`；P2 `306eb634`；返修见第 9 段
- [ ] 整模组编译：**未做**（容器无 `libs/`）；测试模组（真源码 + 替身）对官方名 Forge / Create / CBC / VS 编译通过
- [x] 相关测试：离线 28 / 28 + 变异 4 / 4；容器见第 6 段
- [x] 回归对照：受击判据以 CBC 原生链路（甲板块）为对照；机炮回落缺失时对照失败（第 2 轮 4 发 vs 5 发），补上后一致
- [x] 无吞异常（混入与 `TurretHits` 失败各记一次日志）；`TurretHits.ACTIVE` 弱引用、停服清
- [x] 协议未改；存档键只追加；注册 id 只追加 `turret_ring`
- [ ] 与整合线冲突文件：交整合会话核（`lang` 两文件末尾追加，易与并行分支冲突）
- [x] 未违反 TK-005 / TK-013 / TK-016 / TK-018 抄入的不变量（偏差两处已在第 3 段写明）

## 6 结果
- **做了**：第 3 段全部类、资源（方块状态 / 模型用 Create 现成贴图 / 掉落表 / 中英文 11 键）、注册一行、混入一条。
- **离线（运行已验，容器 JDK）**：`tools/ai/turret/test_turret_pure.sh --mutate` → `turret pure: 28 pass, 0 fail`、`mutants caught: 4 of 4`。
- **容器真客户端（运行已验·容器）**：Forge 47.2.0 + Create 0.5.1.j + CBC 5.8.2 + VS 2.3.0-beta.10，测试模组 = 本分支真源码 + 替身。共 4 轮：
  - 第 1 轮：激活只装起 1 块——测试把胶放在建船之前，VS 建船不带走实体（TK-022 事实 5，测试的错，不是产品的）；
  - 第 2 轮：38 / 38，但机炮对照炮塔 4 发、甲板 5 发（当时容差 ±1）→ 查出 CBC 累积伤害每 20 刻回落 3，座圈补上、判据收紧为相等；
  - 第 3、4 轮（第 4 轮是内嵌类改顶层后的最终代码）：`TURRET_TEST done: 38 pass, 0 fail`，`GL_INVALID` 0，`[turret] … failed` 0。
  - 关键数值（第 4 轮日志 [evidence/turret-p1/turret-test-run4-log.txt](evidence/turret-p1/turret-test-run4-log.txt)）：CBC 实心弹质量 3、木板韧性 3、铁块韧性 9；4 格/刻的快弹木板与铁块在甲板和炮塔上都被打穿，0.4 格/刻的慢弹两边都打不动；机炮两边同发数。
  - 截图（同目录）：`turret-2-yaw37.png`（倾斜的船上炮塔转 37°）、`turret-4-trapdoor.png`（真按键打开活板门）、`turret-6-after-fire.png`（逐格弹孔，甲板对照块被打掉，慢弹停在对照块旁）、`turret-7-stowed.png`（收起后落回、弹孔保留）。
- **没做 / 运行未验**：整模组 gradle 编译（无 `libs/`）；第 4 段第 6 条全部游戏内检查项；区块未加载 / 超 Create 上限两种拒绝（走的是 Create 自己的异常路径，未单独造场景）；存档重进。

### 6b P1b 留位功能方块（用户 11-18："这个重机枪或者我们 mod 的武器站要能被正常使用，或者远程进入操作使用"；重机枪是以后我们自己做的内容）
- **设计**：标签 `radaraddon:turret_live` 里的方块（先只有机枪武器站 `weaponcontrolsystem_2`）激活时**不搬进构件**，仍是原位的真方块——方块实体、界面、遥控、AI、网络包、存档都不变。`turret/TurretFrames` 回答"这一格是不是某座激活炮塔的留位方块、炮塔转了多少"，并把点 / 方向从搭建时的坐标换到炮塔现在带到的位置。构件里放同状态的占位格（`TurretContraption.addStandIn`）承担碰撞、点击、受击：右键占位格 = 对真方块 `use`（`TurretLiveInteraction`，经 Create 自己的交互注册表，无混入）；占位格被打掉 = 真方块被毁；真方块没了占位格跟着撤。座圈新增存档 / 同步键 `TurretLiveCells`（相对座圈的坐标）。
- **武器站接线**（`rcws/*`，他人模块，各处只加一两行，未在容器编译）：服务端 `RcwsStationBlockEntity.stationFrame` 包一层新类 `RcwsTurretFrame`；客户端 / 通用 `RcwsMountPose.worldPoint / worldLook / localDir` 先过 `TurretFrames`；`RcwsStationRenderer` 画之前按炮塔转角绕枢轴转；`MgRcwsBlock` 留位时形状为空并声明 `dynamicShape()`（方块状态会缓存形状，不声明则不生效——容器第 5 轮查出）。不在激活炮塔上时这些调用都是原值返回。
- **容器真客户端（运行已验·容器，第 6 轮，[日志](evidence/turret-p1/turret-test-run6-live-log.txt)）**：`TURRET_TEST done: 47 pass, 0 fail`，GL 错误 0。用替身留位方块（带方块实体、形状写法与 `MgRcwsBlock` 相同、`use` 计数）新增 9 项：激活后两块留位方块仍在船坞且有占位格；`TurretFrames.point` 与 Create 对占位格的变换一致（差 0）；方向来回一致；原位无碰撞、别的方块不受影响；客户端知道转角；真使用键点占位格 = 真方块收到 1 次点击；占位格被 CBC 打掉 → 真方块消失；另一块不受影响；收起后还是**同一个方块实体对象**、碰撞恢复。
- **运行待验（用户整合包）**：真机枪武器站装在炮塔上——模型是否画在转过去的位置、炮镜遥控进入、瞄准与弹着（两层旋转）、AI / ECS 使用、装弹箱（右键占位格）、被 CBC 打掉；`rcws` 这几处改动的整模组编译。
- **限制**：座圈上至少要有一块普通方块（留位方块不能直接当枢轴）；重机炮武器站（带独立炮管方块）与机炮吊舱还没进标签；其他模组的功能方块不在此列。

### 6c P2 炮耳轴（用户 11-18："做一个类似于 cbc 的火炮底座的方块，包含适配 cbc 及其附属 mod 的火炮结构，让他能俯仰"）
- **做了**：新方块 `turret_trunnion`（炮耳轴，只追加 id；方块 / 物品 / 方块实体）。炮身的一块放在耳轴正上方、炮身沿耳轴朝向排成一条线，那一块就是俯仰轴。
  - **装炮用 CBC 自己的代码**：取耳轴上方那块的 `CannonContraptionProviderBlock.getCannonContraption()` → `assemble` → `PitchOrientedContraptionEntity.create(…, 本方块实体)`，和 CBC 炮座的流程一样。所以 CBC 及其附属模组里凡是能装上 CBC 炮座的炮，都能装上耳轴；装填、开火、炸膛、存档仍是 CBC 的。耳轴方块实体实现 CBC 的 `ControlPitchContraption.Block`，CBC 的炮实体按位置认它当控制器（不需要混入）。
  - **俯仰**：自己的伺服（`CraneRigServo` 一行，服务端权威、客户端跟随），大炮 −10…+60、机关炮 −10…+85，默认 12°/s；每刻两端把炮实体摆到"耳轴上方那格 + 朝向 + 仰角"。
  - **在炮塔里**：耳轴是留位功能方块（6b）。炮塔激活时装炮、收起前先放平再拆炮；炮的位置经 `TurretFrames` 跟着炮塔走，偏航直接加上炮塔转角（两次都绕竖直轴，相加即可，没有嵌套旋转）。耳轴用方块模型，所以加了 `carried` 状态：激活期间原位不画，看到的是构件里的占位格。
  - **单独使用**：不在炮塔里时，扳手 / 空手右键耳轴装炮 / 拆炮，就是一座固定的俯仰炮架。
  - **搜索**：新 `TurretSearchContraption` 跳过所有炮件（`CannonContraptionProviderBlock`），炮件不进炮塔构件，也避开了用户包里"Create 不许搬散装炮件"的限制（TK-010）。
  - 命令：`/radar_turret pitch <度> [度/秒]`、`/radar_turret fire`（看着座圈，作用于炮塔上所有耳轴）。
- **容器真客户端（运行已验·容器，第 10 轮，[日志](evidence/turret-p1/turret-test-run10-gun-log.txt)）**：`TURRET_TEST done: 61 pass, 0 fail`，GL 错误 0。新增 14 项，用**真 CBC 铸铁炮**（炮尾 + 药室 + 两节炮管，程序连接并装了火药包和实心弹）：
  - T 地面单独耳轴：CBC 装上；仰 30° 后炮膛方向 (0, 0.5, 0.866)；超限命令被夹到 60；`fireShot` 发出 1 发，出膛速度 (0, 1.00, 1.73) = 正好 30°；拆回 4 块。
  - P 炮塔上（倾斜的 VS 船）：激活时装炮、耳轴标 `carried`；炮塔转 37° 后炮膛方向与轴位置都对；仰 20° 后炮膛 = 偏航 37° + 仰 20°（差 0.0001）；客户端炮实体姿态 = 服务端；开火 1 发，出膛方向与炮膛世界方向差 0.7°；收起时炮放平、拆回原位 4 块、无残留炮实体；再激活炮再次装上。
  - 截图：`turret-0-ground-gun.png`、`turret-2b-gun-elevated.png`。
- **容器里踩到的**：CBC 铸铁炮尾的 `facing` 要朝**炮口反方向**（朝炮口不组装；与 TK-013"方向件朝炮口"对炮尾端不符，已在 TK-022 记）；量出膛方向要在 `fireShot` 的同一刻读（0.3 秒后重力已把 30° 拉到 20°）。
- **没做 / 运行待验**：`GroundTurretPort`、`CrewGunBackend` 实现（下一步，等 CREW-P3 合入的签名）；红石开火 / 组装；仰角限位按车体遮挡；机关炮、速射闩、附属模组的炮在耳轴上（走同一条 CBC 组装路径，未逐个验）；用户包 5.8.3edited；炮身（CBC 炮实体）被炮弹打——仍打不到，和 CBC 原装炮座一样；耳轴占位格被打掉后炮按搭建朝向落回（炮塔转着时位置不对）；后坐。

## 7 风险与未知
- 用户包是 CBC 5.8.3edited：`TurretHits` 反射的三个成员名（`getBallisticProperties`、`lastPenetratedBlock`、`penetrationTime`）、`CBCConfigs.SERVER.munitions.*` 四个配置、`ClientboundPlayBlockHitEffectPacket` 构造器须在本机 jar 上核对；对不上时炮塔块打不动并记一次 WARN，不崩。
- 装甲表按世界坐标取（`BlockArmorPropertiesProvider.toughness(level, state, pos, …)`）：仿形 / Copycat 这类要读方块实体的装甲，在炮塔上取不到 → 按方块默认值（P4）。
- 激活后炮塔方块不计入 VS 船质量（T72 例 41%）：悬挂变化、TAOV 池船 2 s 判死（TK-010）——P3 接 AI 坦克前必须处理。
- 构件与 VS 船无碰撞：别的船撞不到炮塔。
- 连续中弹时每掉一格触发一次 Create 碰撞重建与客户端重建网格，开销未测（P4 合批）。
- 部件实体所在区块在客户端未加载时的表现沿用吊机 RIG-S1 的做法，未单独验证。
- 带方块实体的格（箱子等）被打掉：P1 只把方块置空，挂载存储 / 方块实体数据未清（P4）。

## 8 审查结论
审查：Opus 5.5 审查会话（session_01AcTM7NFEEig29PkySvNL57，整合会话指定），11-18。代码按 `feat/turret-loader@464acaf4` 审；其后 f5e05a1f（§3.0）、918d716a（录像）、00773e61（PL-023 记武器站新要求）只动文档 / 证据，一并看过。CBC 对照用 Modrinth `createbigcannons-5.8.2-mc.1.20.1-forge.jar`（sha256 `66455fe5…190c9e`，与执行者同一 jar）CFR 反编译，下称"CBC:行号"（CFR 输出行号）；Create 用 `create-1.20.1-0.5.1.j.jar`。

**结论：不可合（驳回返修）。** 2 项阻断，修法都是局部的；连同 1 项高、4 项中由执行会话在本分支一轮修完，本会话复审一次。返修基线 = 本审查提交所在的 `feat/turret-loader` 头；B1 要改两个 blueprint 共享文件各一处，先由整合会话登记 owner。

### 8.1 交付物（REVIEW §1）
- 已推送 ✓；`git merge-base` = `6d0b11a6` 与卡头一致 ✓。
- 卡第 5 段没写提交号（写"见第 6 段"，第 6 段也没有）→ 补 `464acaf4` 与返修提交号。
- §6 引用的 `evidence/turret-p1/turret-test-run4-log.txt` **不在仓库**：被 `.gitignore:55 **/*.log` 吃掉（`git check-ignore` 命中）。仓内只有 4 张截图 + 61 s 录像（录像里没有判定文字）；`python tools/ai/workspace.py check` 也因这条断链报 FAIL（审查前已如此）。→ 改名 `.txt` 入库、改链接。本环境无 libs，没有复跑容器，38/38 只能以截图 / 录像作旁证。

### 8.2 逐条验收（§4）
| 项 | 结果 | 证据 / 说明 |
|---|---|---|
| 1 离线 | 完成 | 本环境复跑 `test_turret_pure.sh --mutate`：28 pass / 0 fail，变异 4/4。强度不足见 8.3 |
| 2 容器 S | 完成（日志缺） | `TurretGameTest.java.txt` 判据先写、可量化的有：yaw 误差 < 0.1°、客户端 < 0.05°、Create 变换 < 1e-3、机炮发数相等、收起多重集逐格相等。受击对照只在**正入射、远离阈值**（4 格/刻必穿、0.4×韧性/质量必停，:501-511、:524-527）做"碎 / 不碎"，斜入射、近阈值、穿后剩余质量都没对照 |
| 3 容器 G / 4 容器 X | 完成 | 同上 |
| 5 GL_INVALID / failed 日志 | 无法复核 | 日志未入库 |
| 6 游戏内项 | 未做 | 按卡属正常，交整合卡 |

### 8.3 反查测试（REVIEW §3）
在本环境对纯测试加了 9 个变异（脚本存 `evidence/turret-p1/review-mutants.sh.txt`），**8 个存活**（R9 是等价变异，不计）：
- R1 `TurretLease.claim` 的 `who < holder` → `<=`：同一写者无法续租，AI / 车组从第二条命令起全被拒 —— 存活。
- R2 大炮弹穿后剩余质量除以总速度而非法向速度（斜入射质量算错）—— 存活。
- R3 跳弹概率丢掉 `bounceBonus`；R4 机炮伤害下限 `max(0.25, …)` 丢失；R5 `shatter` 不看是否表面命中；R6 机炮忽略入射角；R7 机炮误乘大炮跳弹加成 —— 全部存活。
- R8 部分伤害阈值提前一档 —— 抓到。

原因：纯测试全是正入射、硬度 = 穿深的数，CBC 算式里斜入射、硬度项、机炮下限、续租都没锁住；TK-022 不变量"改 `TurretPen` 先跑 --mutate"因此守不住。另 `partialDestroys(100, 0) == false` 断言与 CBC 相反（CBC `PartialBlockDamageManager.damageBlock` 用 1/韧性，韧性 0 时任何正伤害即碎；默认韧性 = 爆炸抗性，史莱姆 / 蜂蜜块 / TNT 为 0），属于"断言执行者自以为的行为"（低）。

### 8.4 问题清单
**阻断**

**B1 激活中的炮塔经 `FullShipIO.captureKeepItems` 存取后丢失（入库、取回、飞机库、物理排障自动重放）。**
- 场景：坦克（VS 船）上炮塔处于激活状态（正常使用状态）→ 入库 / 取回（`ShipYardOps.java:674,1312,1378`）、飞机库（`AircraftBayBlockEntity.java:200`），或物理 TPS 偏低时 `PhysAutoRemediation.java:261` **自动**"捕获→删船→+5 格放出"。
- 链路：`FullShipIO.captureKeepItemsUnguarded` 只先拆襟翼 / 轴承与 CBC 炮座（`FullShipIO.java:92-93`），随后 `captureAssembledAbsolute`（:96-97）把船上所有 `AbstractContraptionEntity` 存成实体快照（`BlueprintShipEntities.isShipStructureEntity` 沿父类链认出 `CranePartEntity`，:1011-1014）并删 UUID（:729-731、:743-745），放出时新建实体（新 UUID，:1060、:1068）。`CraneRigOwner` 是自定义键，不随船平移，仍指旧船坞坐标。座圈 NBT 的 `TurretPart` 是旧 UUID → `part()` / `rebind()` 找不到（`TurretRingBlockEntity.java:124-134、342-362`）；放出的部件 `claimOwner` 去旧坐标找主人（`CranePartEntity.java:220-245`），旧船已删、区块不加载 → 永远没人摆、没人收的冻结实体。玩家再点座圈 → "部件不在" → 只放回胶（`TurretAssembler.java:105-109`），炮塔方块没了。
- 同一函数对 CBC 炮座的注释正是这个坑："已组装实体快照会放出无碰撞虚影"，所以先拆回方块再扫。
- 修法（最小，FullShipIO 不动）：① `TurretRingBlockEntity` 加公开 `isAssembled()`（= active）、`disassemble()`（立即收起：恒等姿态、剔空气项、放回、放回胶、清表；与 `remove()` 强制路径同一实现）、`assemble()`（下一刻激活）；② `BlueprintControlCraft.looksLikeHullContraption`（:171-188）加一行认 `TurretRingBlockEntity`，入库前就会被 `disassembleFlapBlockEntities`（`BlueprintContraptionPrep.java:529-541`）收起、放出后被 `tryReassembleControlCraftFlaps`（:273-305）重新激活；③ 蓝图路径 `BlueprintContraptionPrep.disassembleBeforeCapture` 第 1 步（:89、:92）会先直接拆实体（整 90° 时 `CranePartEntity.disassemble` 不剔空气项、不放胶，非整 90° 时被拒），要在第 1 步之前先调座圈 `disassemble()`（一行）。②③ 是 blueprint 共享文件。④ 容器补一项：yaw 37° 激活态入库再取回 → 方块多重集一致、胶数一致、旧船坞无残留 `crane_part`、取回后炮塔重新激活。
- 同病：吊机 / 机械肢已合代码有同一缺口（本卡不修，建议另开卡）；炮塔把它变成主路径（坦克是最常入库的船）。若用户选"拒绝入库并提示先收起"（PL-023 §9 Q14），② 换成在 ShipYardOps 入口拒绝。

**B2 `TurretHits` 对所有 `AbstractCannonProjectile` 一律套 CBC 大炮 / 机炮算式，挡下时直接让弹消失，弹自己的命中逻辑一概不走。**
- CBC 事实：引信起爆只在 `onImpact`（`FuzedBigCannonProjectile` CBC:74-81、`FlakAutocannonProjectile.onImpact`、`MortarStoneProjectile` CBC:74-85），`onImpact` 只由 `calculateBlockPenetration` 调（大炮 CBC:254，机炮 CBC:230）；`onClip` 返回 true → `clipAndDamage` 置 `shouldRemove`（`AbstractCannonProjectile` CBC:288-290）→ `removeNextTick`（CBC:357-358）→ 下一刻开头 `discard`（CBC:135-137）。子类 `onClip` 都先调 `super.onClip`（Fuzed CBC:61-63、Flak 同），我们的 HEAD 注入先于近炸判断。
- 后果：① CBC 榴弹、穿甲榴弹、榴霰弹、烟幕弹、流体弹、迫击炮石、高射机炮弹打到激活炮塔 → **不炸、直接消失**，与用户目标"被 CBC 炮弹按方块摧毁"相反；② 覆写了 `calculateBlockPenetration` 的本模组弹被当普通大炮弹：`NavalLandingPodProjectile`（:669，载人登陆舱，`MAX_SEATS` 乘员）撞炮塔 → 下一刻 discard，舱里的玩家 / NPC 在半空被放出；`NavalNukeShellProjectile`（:53）哑火；`GrappleHookProjectile`（:176）钩子丢失；`NavalApShell/Shot`（NG-N3 能量模型）在炮塔和船体上判法不同；`FuzedBigCannonProjectile` 的本模组子类（Cluster / CannonMissile / RAP / EMP / Illumination / Guided / Gas…）同样哑火。
- 仓内先例：`MixinAbstractBigCannonProjectile.java:113-115`"取消穿透会跳过 Fuzed.onImpact；对爆破弹补一次 detonate"。
- 修法：`tryClip` 开头按运行时类判一次（`ClassValue` 缓存）：只有 `calculateBlockPenetration` 的声明类是 CBC 的 `AbstractBigCannonProjectile` / `AbstractAutocannonProjectile` 才按格结算，其余 `return false`（保持 P1 前行为：穿过炮塔，打后面的车体，按各自逻辑）直到 P4；按格结算的弹在挡下 / 碎弹 / 跳弹时照 CBC 顺序反射调弹自己的 `onImpact(BlockHitResult(命中点, 面, 格, false), ImpactResult(outcome, shatter), ctx)`，返回值并入 shatter（引信自己定是否起爆）。容器补：CBC 榴弹（着发引信）打炮塔 / 打甲板各一发，起爆次数都 = 1、起爆点距命中面 ≤ 0.5 格。

**高**

**H1 被打掉的格里的挂载存储在收起时蒸发（打车体时会掉出来）。** `breakBlock` 只把方块置空（`TurretRingBlockEntity.java:291-307`），挂载存储、座椅、actor 仍挂在构件上；收起时空气项被剔除（`TurretAssembler.java:111`），Create `addBlocksToWorld` 只给放回的格写回挂载存储 → 箱子 / 保险库里的东西没了。CBC 打车体是 `setBlock(AIR)`，原版箱子 `onRemove` 掉出内容。炮塔里放弹药箱是常见搭法（P5 也要弹药架）。修：`breakBlock` 时取该格 `MountedStorage` 的物品在世界命中点掉出、删掉该格的 storage / actor / interactor，座椅上的乘客弹下来。（与 PL-023 §9 Q7 联动：若用户定"蒸发"，改成写明。）

**中**
- **M1 `part()` / `rebind()` 只按 UUID 找部件，不核对 `p.owner()` == 本座圈**（`TurretRingBlockEntity.java:129、351`）。复制出来的座圈（`/clone`、创造模式带 NBT 取方块、蓝图复制部署 `consumeWorld=false`）会把原炮塔抢过来逐刻摆到自己的座圈上，两座圈来回争；从复制座圈收起会把原炮塔放到复制处。修：两处加 owner 判定。
- **M2 崩服一致性（TK-016 坑 14）。** 1.20 实体与区块分文件落盘：区块旧于实体（方块还在世界、座圈未激活、部件也在）→ 部件走吊机孤儿路径 `disassemble` → Create `addBlocksToWorld` 对同一实心格 `destroyBlock(target, true)`（Create `Contraption` 反编译已核）→ 世界那份掉成物品、再放部件那份 = **刷**（含箱子内容物）；实体旧于区块 → 座圈激活但部件不在 → 收起即**丢**。只在崩服 / 强杀时出现，吊机同病。建议：`bindPart` 对"本座圈未激活但 owner 指向本座圈"的部件先比世界格——全相同则只丢弃部件不放块，全空才放回，混杂则拒绝并 WARN；座圈激活但部件超过 N 秒找不到时 WARN 一次（不自动复原，防双份）。
- **M3 租约与 CREW-P3 不一致、续租无测试。** `TurretLease` 顺序是 手 > 车组 > AI；CREW-P3 卡 8.6 Q9 建议（★待用户确认）同车 AI 核心优先、车组让位。P3 前须统一；R1 变异存活说明"同一写者续租"没被测。现在就补 R1–R7 对应断言（斜入射 30° / 60° 的穿后质量、硬度 > 穿深的跳弹概率、机炮 0.25 下限、表面 / 内部 shatter、机炮入射角、同一写者连续 claim）。
- **M4 证据与对照强度。** 日志入库（8.1）；容器受击对照加三组：近阈值（动量 = 韧性 × 1.02 / × 0.98）、斜入射 45°、穿第一块后弹的剩余质量（炮塔 vs 甲板差 ≤ 1e-4）。

**低**
- L1 装甲表按 `BlockPos.containing(命中点)` 取（`TurretHits.java:204-206`）：面上的点可能落到相邻格；读方块实体的装甲提供者（仿形类）会读到无关格、极端情况下同步加载区块。建议先 `level.isLoaded(at)`，并在 TK-022 写明仿形类按默认值。
- L2 法线没归一化（`TurretHits.java:169-176`）：真 `VsPhysics.directionToWorld` 含船缩放（容器替身用纯旋转，测不出），缩放 ≠ 1 的船入射角会错。
- L3 射线从线段起点走、上限 256 格（`TurretHits.java:65、154`）：先把线段裁到部件包围盒再走更稳（CBC 原版弹速达不到，B2 修后本模组高速舰炮弹也不进来）。
- L4 每发弹每段对每个激活座圈先做两次反射坐标变换再判包围盒：建议座圈每刻缓存世界系包围球，先按距离剔除。
- L5 被挡下的弹仍按整步移动一刻再消失（CBC:357-358 + tick 位移），客户端看到弹穿过炮塔一刻；同一子段里炮塔前方的实体不再被命中（`onClip` 先于实体收集，CBC:288-300）。
- L6 车体专用规则未镜像：过穿爆炸与非穿透崩落爆炸（大炮 CBC:230-248，会伤炮塔里的乘员）、`state.onProjectileHit`（TNT / 靶子 / 钟）、SFX-HIT-1 命中音（客户端静音 CBC 命中声后炮塔命中只剩原版方块声）、弹药库扣 HP（`MixinAbstractBigCannonProjectile`）。写进 TK-022"P1 没做"。
- L7 座圈被拆 / 被 VS 建船或 Create 搬走时 `remove()` 立即按搭建朝向放回原处（无丢无刷，但与 PL-023 Q9 建议"卡死不转"相反，见 PL-023 §9 Q9）；激活时若把已组装的 CBC 炮座胶进炮塔，炮实体失去控制器会自己拆回原地（CBC POCE `tickContraption`），用户包里 CBC 炮件又是 `unmovableBlock` 会直接拒绝激活 → 提示文案可点名"炮件不能进炮塔（P2 用耳轴）"。
- L8 实体加载晚于区块的几刻内点收起 → "部件不在"分支先清表，部件随后加载走吊机孤儿路径放回（不剔空气项），WARN 文案"nothing to put back"误导。
- L9 `pickaxe.json` 插在 `limb_base` 与 `limb_joint` 之间，不是末尾追加（易与机械肢分支冲突）；`turret_ring` 没有合成表，生存拿不到（待用户定）；收起与激活同为空手右键，战斗中误点代价大（PL-023 §9 Q5）；转动没有挡块探测（吊机有 stall 探测），炮塔会扫过车体 / 别的构件，P2 加炮管前要补。

### 8.5 必查项核对
- CBC 混入：只 `@Inject(onClip, HEAD, cancellable)`，无 `@Shadow` ✓；`require` 用默认 1——同一注入点已被已部署的 `MixinAbstractCannonProjectileTurretArmor` / `…TorpedoNet` 硬要求，5.8.3edited 若没有该签名整包早已起不来，可接受 ✓；不硬引本模组实现类（反射 `TurretHits`）✓；`@Unique` 名 `radar$turret*` 与同目标 8 个混入无重名 ✓（`…Munition` / `…TorpedoNet` 共用 `radar$resolved` 是旧问题，见 [经验](../../../工作经验/lessons/mixin-unique-static-clash.md)）。
- 5.8.3edited：`TurretHits` 的非反射 CBC 调用（`griefState`、`addPlayedEffect`、命中特效包构造器、装甲表三方法、`CBCConfigs.SERVER.munitions.*`）在已部署的 `NavalApImpact` 里都有，整合构建会在编译期拦住；反射的 `getBallisticProperties`、`getForces` 被本模组子类直接覆写 / 调用（编译期保证）；只有字段 `lastPenetratedBlock`、`penetrationTime` 没有编译期保证，对不上时炮塔块变成"打不着"并 WARN 一次。**部署前（交 Grok）**：`javap -p` 5.8.3edited `AbstractCannonProjectile` 确认两字段；`javap -c` 对比 5.8.2 / 5.8.3edited 两个 `calculateBlockPenetration` 指令序列。另：CBC 5.9.0 已把 `CBCConfigs.SERVER` 改成 `server()`，升 CBC 时 `TurretHits` 与 `NavalApImpact` 一起编不过。
- 吊机未退化：`crane/*` 零改动；部件认领走 `CranePartOwner` 分支（`CranePartEntity.java:233`），吊机自己的 `CraneBaseBlockEntity` 判定在前不变；吊机堵转探测把炮塔部件当障碍（`CraneRigProbe.java:135-136`）✓；炮塔部件的日志仍以 `[crane-rig]` 前缀出现（低）。
- 存档：新 Registry ID 只有 `turret_ring`（方块 / 物品 / 方块实体），新 NBT 键只在新方块实体上 ✓；部件结构类型沿用 `crane_part` ✓。拆装守恒容器已验；区块卸载 / 读档在源码层面成立（Create 0.5.1.j `SmartBlockEntity.setRemoved` 卸区块时不调 `remove()`，已核），容器未验；崩服见 M2；存取见 B1。
- 受击：只读已加载区块（Create 搜索遇未加载抛 `unloadedChunk`；L1 例外）✓；没有另写爆炸 ✓；但按格结算是 CBC 算式的第二份实现（CBC 自己的函数写世界方块，不得不抄），漂移风险靠 M3 / M4 和部署前 javap 兜。
- 线程 / VS：全在服务端主线程；VS 只经 `VsPhysics.shipAt / pointToLocal / pointToWorld / directionToWorld` ✓；FakeLevel 先 `isLiveMinecraftLevel` ✓；全部顶层类、无匿名 / 内部类 ✓；无新通道 / 新包 ✓；`ACTIVE` 弱引用、停服清 ✓。
- 共享文件：`RadarAddonMod` +1 行、`mixins.radaraddon.json` +1 行、两个语言文件末尾追加 11 键（JSON 有效、无重复键，代码用到的键都在）、`pickaxe.json` +1 id（L9）✓。
- 试合并：`git merge-tree --write-tree origin/integrate-20261014@7fbac5b7`（比基线多 3 个提交，LIMB R3h）对 464acaf4 与当前分支头都无冲突。语言文件末尾追加，若 CREW-P3 等分支先合，会在最后一行逗号处有一处文字冲突，合线时取并集。

### 8.6 第 6 条游戏内检查项的补充（能量化的写判据）
- 只能进用户包验：CBC 5.8.3edited 下炮塔 = 车体（同上 M4 三组，判据同）；行驶 / 转向中受击；存档退出重进后角度、已掉格、机炮累计伤害；第二客户端；专用服；TAOV 池船上的座圈（P3 前必须处理质量线，TK-010）；光影；大战场 spark（每打掉 1 格的服务端耗时，Create 碰撞重建 + 客户端重建网格）。
- 容器能补的：B1 的存取往返、B2 的 HE 起爆、H1 的箱子内容掉落、M4 三组、区块卸载再加载（玩家飞远再回来）后角度与已掉格不变。

### 8.7 复审要点
返修后本会话复审：B1（含 ②③ 两行与容器存取往返）、B2（类判定 + `onImpact` + 容器 HE）、H1、M1–M4 逐条看实际差异与证据；其余低项可进 TK-022 待办，不挡合线。

### 8.8 审查期间新到的 P1b（`a3c24ba4`，未审）
- 本审查提交先推到 `review/turret-p1`（`feat/turret-loader` 已前进到 `a3c24ba4`，推送被拒）；随后无冲突变基到 `a3c24ba4` 之上，推进了 `feat/turret-loader`。`review/turret-p1` 只留作备份，不必再合。
- `a3c24ba4`（留位功能方块，改 `rcws/*` 四个文件 + 新类）**不在本次审查范围**，要另行指定审查，并先与 rcws owner 登记。只核了与本结论相关的两点：`TurretHits` 只加了停服清表一行，B2 照旧成立；存取链路未动，B1 照旧成立，而且留位方块的"原位无碰撞"状态随座圈 NBT 进快照，放出后会更乱。
- 它的证据日志 `evidence/turret-p1/turret-test-run6-live-log.txt` 同样被 `.gitignore` 吃掉、不在仓库（同 8.1）。
- PL-023 第 8 段把"留位功能方块"写成"待用户定"，P1b 已先实现——属第 9.3 段 Q16，需用户确认后再合线。

### 8.9 复审（审查会话，11-18，`ec8d3e65`，范围 = 第 8 段 B1 / B2 / H1 / M1–M4 与已改低项）
**结论：P1 及返修可合；但分支现在还带着未审的 P1b（`a3c24ba4`）与 P2（`306eb634`），三者改的是同几个文件，拆不开——整条分支要等这两块审完才能合线，由整合会话安排审查。**
- B1 已修：座圈 / 耳轴的 `isAssembled / disassemble / assemble` 挂进 `looksLikeHullContraption`。入库走现有的 Create 轴承流程：`disassembleFlapBlockEntities` 在 `captureAssembledAbsolute` 之前收起；放出时由 `yardControllers` 换成新船坐标后 `tryReassembleControlCraftFlaps` 重新激活。蓝图路径在第 1 步前先收。容器验了 API（45° 立即落回、不掉物品、再激活），真 FullShipIO 往返仍是运行待验（容器编不了 blueprint）。
- B2 已修：`kindOf` 按 `calculateBlockPenetration` 的声明类判，沿父类链找，本模组覆写的弹得 `KIND_NONE`。结算后照 CBC 顺序反射调弹自己的 `onImpact`：大炮弹并入碎弹，机炮弹忽略返回值，与 CBC 一致。`onImpact` 在已部署的 `NavalApShellProjectile` 里被直接调用，5.8.3edited 有这个方法（编译期保证）。容器：着发榴弹打世界块、炮塔块各起爆 1 次，弹种分类三项过。
- H1 已修：`TurretStorageDrops.spill` 先把每格槽位置空再掉出，并移除存储、重建合并库存，不会刷；容器 5/5 掉出。流体罐没处理（低，进 TK-022）。
- M1 已修（`part / rebind / bindPart` 都核对 owner）；M2 按世界格对账，只比方块种类，可接受（读码，崩服未造场景）；M3 纯测试 39 过、变异 13/13，本环境复跑一致；M4 四组对照炮塔与世界块的剩余质量完全相同（2.2424 / 0.2452 / 0 / 2.0111），日志 `turret-test-run13-review-fixes-log.txt` 72/72 已入库。
- 复跑说明：`evidence/turret-p1/review-mutants.sh.txt` 的 R8 在新代码上显示"存活"，是目标原文被返修改写、替换没生效，不是真存活；执行会话的套件已含 R8 并抓到。
- 新发现，低：入库时若部件实体还没随区块加载上来（实体比区块晚加载），`disassemble()` 会按"部件不在"清表，炮塔方块会丢。入库的船一般正在加载，概率低；建议此时只 WARN、不清表。P2 审查时一并看：座圈和耳轴在入库钩子里的先后顺序（激活且转过角度时先收炮还是先收炮塔）。
- 仍运行待验：真入库 / 取回 / 物理排障往返、崩服、复制座圈、CBC 5.8.3edited 两个字段的 javap（第 8.5 段）。

### 8.10 P1b 留位方块 + P2 炮耳轴审查（审查会话，11-18，`feat/turret-loader@bee922a6`；代码与 `ec8d3e65` 相同）
**结论：P1b 可合；P2 不可合（驳回返修：1 阻断 / 1 高 / 1 中，都是局部改）。P1、P1b、P2 改的是同几个文件，整条分支等 P2 返修、本会话复审后再合线。**
依据：CBC 5.8.2 jar 的 CFR 反编译（行号同 8 段约定）；耳轴用到的 CBC 接口在 5.8.2 与 5.9.0 的 `javap` 签名完全相同（`ControlPitchContraption(.Block)`、`PitchOrientedContraptionEntity.create(…, Block)`、`initialOrientation`、`fireShot`），5.8.3edited 在两者之间，接口风险低。代码自 `ec8d3e65` 未改，纯测试按 8.9 记（39 过、变异 13/13），未重跑。

**P1b（`rcws/*` 四处 + `RcwsTurretFrame`）**
- 不在激活炮塔上时原值返回，逐位成立：`TurretFrames.point / direction / directionToBuilt` 查不到座圈时返回**传入的同一对象**；`RcwsMountPose` 的 128 / 136 / 149 / 158 行只是在原表达式外包一层；`RcwsStationBlockEntity:651` 的 `RcwsTurretFrame.wrap` 不在炮塔上时返回原 carrier；`RcwsStationRenderer:44` 的 `renderTurn` 为 null 时不改姿态。站的其他使用方（`GroundRcwsGun`、`EcsRcwsShooter`、`DsMountedGuns`、`RcwsStationScreen`、`AiGunStrafe`）都经这几个入口取点和方向，瞄准、开火、渲染没有旁路，不退化。
- 唯一的非逐位改动：`MgRcwsBlock:42` 的 `dynamicShape()` 对所有状态关掉形状缓存（数值相同，每次现算，光照 / 遮挡判定稍慢）——低，可接受。
- 低：留位方块原格仍在 VS 的体素里（VS 按方块状态取碰撞），船对船、船对地形的物理仍把那一格当实心；`TurretFrames` 只按 `BlockPos` 作键，别的维度同坐标查一次会把表项挤掉，留位方块 1 刻内形状不空、姿态不转（下一刻座圈重登）；孤儿 / 实体晚加载时占位格的处理沿用吊机路径，未单独验。
- 中（P4 前已知）：爆炸 / 毁伤服务按世界格打方块，会打到留位方块的**原格**（炮塔转开后那里已经空了），反过来炸到占位格却伤不到真方块。
- 运行待验：整模组编译（rcws 这几处容器里编不了）、真武器站上炮塔的两层旋转、远程进入、AI / ECS 使用。rcws 无活跃 owner，由整合会话登记。Q16 已由整合会话认可。

**P2 炮耳轴**
- **B3 阻断（刷弹）**：`TurretTrunnionBlockEntity.disassembleGun:268` 直接 `g.disassemble()`，**拆前没把构件里活的方块实体数据写回方块表**。Create 拆构件按 `blocks` 里的 NBT 放方块（Create `Contraption.addBlocksToWorld`:1017）；CBC 只在构件存档 / 发出生成包时同步（`AbstractMountedCannonContraption.writeNBT`:103–111）。所以 CBC 自己的炮座拆炮前专门存一次（`CannonMountBlockEntity.disassemble`:383 `mountedContraption.m_20223_(new CompoundTag())`），耳轴漏了这一步。CBC 机关炮开火只改活的炮闩方块实体（`MountedAutocannonContraption.fireShot`:362–366 → `extractNextInput`），只有打出弹匣最后一发才同步（`AbstractAutocannonBreechBlockEntity`:256–270）。
  - 场景：机关炮装弹匣 32 发（装弹时 CBC 会同步）→ 在耳轴上打掉 20 发 → 扳手拆炮 / 炮塔收起 / 入库收起 → 炮闩拿回 32 发，可无限重复。中间若碰上自动存档或有新玩家进入追踪范围才不刷。大炮每消耗一块都会同步（`MountedBigCannonContraption`:598–608），所以容器 T / P 用大炮没暴露。
  - 修法：在 `g.disassemble()` 前加 `g.saveWithoutId(new CompoundTag());`，照 CBC 炮座的写法。附属模组把状态放在活方块实体里的炮也一并覆盖。
  - 验收：容器里装 CBC 机关炮（炮闩 + 炮管 + 弹匣），打 k 发后分别用扳手拆、炮塔收起、`disassemble()` 三条路径拆回，断言弹匣剩 n − k。
- **H2 高（机关炮射击失控）**：耳轴从不调 `onRedstoneUpdate`。CBC 机关炮构件每刻都会自己调 `fireShot`，条件只是 `canBeFiredOnController`（对耳轴为真：不是握把式，也没有载具，:570–573）和 `breech.canFire()`（射速 > 0 且冷却到了，:154–156）。新炮闩默认射速 7（:66），存档里也带着这个值。
  - 结果：装好弹的机关炮一装上耳轴就自己连发到打空（约 50 发/分），没有办法停（船上会误伤）。若炮闩存的射速是 0，则反过来永远不开火，`/radar_turret fire` 直接调 `fireShot` 也被 `canFire()` 挡掉。
  - 修法：装炮后立即 `cannon.onRedstoneUpdate(sl, e, true, 0, this)`，默认停火；开火走同一接口设射速，停时置 0。机关炮的 `fire()` 语义（单发还是按住连发）写进卡里。
  - 验收：同上，机关炮装上 10 秒内弹数不变；`fire` 后弹数减少。
  - 本条是读码结论，运行待验。卡 6c 已写"机关炮…未逐个验"。
- **M5 中（入库 / 出库时耳轴和座圈抢着管炮）**：
  - 原因：
    - 炮塔上的耳轴 `isAssembled()` 也为真，入库钩子按方块实体遍历顺序处理。若耳轴排在座圈前，两者都被记成"拆过"。
    - 出库时两者都被调 `assemble()`。耳轴的 `assemble()`:106 只是排一个**切换**（:382–388），不是"没装才装"。
  - 后果：同一刻若座圈先激活并装好炮，耳轴接着切换，就把炮拆回原格。炮塔在转，炮却留在原地。要等延迟那轮 `hullAsmFinal` 再装回，结果取决于 tick 顺序。拆的方向两种顺序都安全，因为都是按搭建状态放回。
  - 修法：
    - `isAssembled()` 在 `TurretFrames.ringAt(level, worldPosition) != null` 时返回 false，炮塔上的炮全由座圈管。
    - `assemble()` 改用单独的"没装才装"标志，不复用切换。
    - 座圈的 `assemble()`（`TurretRingBlockEntity:200`）同理。
- 低：
  - L10：`TurretTrunnionBlock.use:87` 主手拿非扳手物品时返回 PASS，原版接着试副手，副手空就会切换装 / 拆炮。建议只认主手，或按 Q5 只认扳手。
  - L11：拆炮时炮实体还没加载（`gun()` 为空且 48 格内没找到），照样置 `running=false`；之后实体加载上来又 `attach` 回去。入库时这门炮会漏收，与 8.9 的低项同类，修法也一样：只 WARN、不改状态。
  - L12：CBC 握把式机关炮（`isHandle`）由乘员转动，耳轴每刻 `pose()` 又覆盖回去，两边打架。应照 `canBeTurnedByController(this)` 为假时不摆姿态，或者拒装这类炮。
  - L13：炮的枢轴离耳轴原格两个区块以上时（大半径炮塔），在加载边缘 CBC 的 `getController()` 会因区块未加载返回空，炮就在**当前转角 / 仰角**被 CBC 自己拆进世界（`PitchOrientedContraptionEntity.tickContraption`:144–147）。VS 船一般整船加载，概率低。
  - L14：`TurretSearchContraption:49` 跳过**所有**炮件，包括没装在耳轴上的、或因轴向 / 没找到炮而装失败的。这些炮件留在原格，炮塔转走后悬空，只发聊天提示。建议激活时有未被任何耳轴接走的炮件就拒绝，或明确警告。
  - L15：蓝图第 0.5 步（`BlueprintContraptionPrep:88–91`）所在的 `disassembleBeforeCapture` **在本分支和 integrate 上都没有调用者**，是死代码。实际生效的只有 `looksLikeHullContraption` 加的两个类名，由 `FullShipIO:92` 和 `BlueprintControlCraft:508` 走 `disassembleControlCraftFlaps`。这一处改动正确，`clearAssembleNextTick` 的反射字段名也不撞。第 9 段"蓝图路径在第 1 步前先收"实际不生效；建议删掉这 4 行，或在卡头注明"无调用者"。
  - L16：试合并到 `integrate-20261014@46177db4`，`lang/en_us.json`、`lang/zh_cn.json` 末尾追加键冲突（士兵键 vs 炮塔键），两边都保留即可。
- 必查项：
  - 新存档键 `TrunnionRunning / TrunnionPitch`（`TrunnionTime` 只进客户端包）属于新方块实体，没有旧档问题；炮实体自己存 `ControllerRelative`，读档后按自身位置还原控制器格，转过角度也对。
  - 耳轴没有静态状态；`TurretFrames` 停服时由 `TurretHits` 清。
  - 没有新网络包，用方块实体更新包同步。
  - 坐标：姿态用留位方块自己的坐标（船坞）。
  - 异常都带堆栈。
  - tick 里不扫全表：`gunsLevel()` 只在收起时调。
  - 命令需要权限 2。
- 运行待验：机关炮 / 速射炮闩 / 附属模组的炮上耳轴、5.8.3edited 实机、耳轴被打掉时炮落回原格的观感（6c 已列），以及 B3 / H2 的修后容器验证。
- 审查期间新到：
  - `e6e2b5b0`：8.9 低项按建议改为"部件未加载就只 WARN、不收起"。若是会删原船的入库，这座炮塔仍会漏存，要靠入库流程预加载实体或中止入库；这属于 P4 / 入库议题，不阻塞。
  - `2d6cabf8`（P4a / P4b 殉爆、炮塔被掀飞、扳手放回）：新范围，**本审查未覆盖**，需另行指定审查。它没有改耳轴、蓝图、rcws 文件，上面的结论不受影响。（整合会话随后指定由本会话审，预审见 8.11。）

### 8.11 P4a / P4b 预审（审查会话，11-18，`2d6cabf8`；整合会话指定，与 P2 返修一起出终审结论）
本环境在 `47c9235b` 上跑 `test_turret_pure.sh --mutate`：44 过，变异 16 / 16（含"无弹药也炸""不封顶""进度不过期"）；在含方案乙的 `6b360728` 上复跑：49 过，变异 20 / 20，与执行会话报的一致。容器第 16 轮 87 / 87 的日志已入库；破坏服务在容器里是替身，船上崩飞没跑。
**预审结论：无阻断；3 中（M7 / M8 / M9，其中 M9 要用户或整合会话定）+ 若干低。** 等 P2 返修推上来后一起终审。
- 方案乙 `4f485bf3`（预审写完时到达，已读）：
  - 大炮弹击穿弹药箱必殉爆；机炮按 20% + 5% × 份数、最高 80% 的概率殉爆，没炸就照常掉出。
  - `TurretHits` 传入 `!auto` 和 `level.getRandom()`；两参数的 `breakBlock` 默认按"大炮弹、必炸"处理，现在只有 `TurretHits` 一个调用方，传的都是明确值。
  - 实现与描述一致，成立；容器第 17 轮日志已入库。

按整合会话的六点逐条：
1. **只调一次 `withEntityDamage`：成立。** 唯一调用在 `TurretBlast.at`，只从 `cookoff()`（`TurretRingBlockEntity:500`）调；两个入口（:383 座圈移除、:729 下一刻殉爆）调完都立即 `clearTable()`，同一座炮塔不会炸第二次。没有自写爆炸（服务里现成的多脉冲 `WeaponDestructionService.cookoff` 也没用）。
2. **当量封顶 24：成立。** `TurretCookoff.power` 取 `min(CAP, …)`；纯测试与"不封顶"变异都抓到；容器 C3 用 128 份弹药，实测 24。
3. **只有两种触发：大体成立，两头各有缺口。**
   - ② 弹药箱被击穿：只经 `breakBlock` ← `TurretHits`（CBC 弹）进入，成立。
   - **M7 中（非战斗也能触发）**：
     - 实现：`TurretRingBlock.onProjectileHit` 对**任何**弹射物都记一次命中，`remove()` 认"命中后 2 刻内的任何移除"。
     - 场景：雪球 / 箭 / 鸡蛋打一下座圈，2 刻内被创造模式秒挖、被 Create 钻头 / 锯拆、被 Create 或 VS 搬走（建船），都会殉爆。违反"被挖掉、拆卸一律不能触发"。
     - 修法：只认 CBC 弹（`AbstractCannonProjectile`）和本模组弹药；移除必须与命中在**同一刻**（CBC 在命中当刻破坏方块）。
   - **M8 中（战斗打掉座圈却不殉爆）**：
     - 本模组破坏服务（导弹、炸弹、HE，也包括别的炮塔殉爆）破坏方块走 `DestructionBreaker.breakBlock` → `setBlock`，不调 `onBlockExploded`，座圈不会被记命中。所以被我们自己的武器打掉的座圈只会落回、不殉爆。
     - CBC 机炮弹同样不记（卡第 10 段已写）。
     - 这与用户规则"座圈被炮弹或爆炸打掉就殉爆"不符。
     - 修法：在 `DestructionBreaker.breakBlock` 加一个窄口子，破坏前遇到座圈就先通知它（共享文件，先登记 owner）；CBC 机炮由 `TurretHits` 在弹经过世界里的座圈方块时记一次。
4. **残骸存档：基本成立。**
   - 成立的部分：
     - 标记存在部件实体自己的 ForgeData `TurretWreck`（新键，只追加）。
     - 飞行中存档，读回后由 `EntityJoinLevelEvent` 继续飞；静态 `FLYING` 停服清空。
     - 无主部件不会被吊机孤儿逻辑拆掉：`claimOwner` 在 `owner == null` 时直接返回。
     - 卸区块不丢、不复制。
   - **M9 中（残骸实际丢失，要定）**：残骸按船号认车。
     - 船入库再取出、或被蓝图复制后船号变了，残骸再也接不回。
     - 船上的卡死残骸没有控制器，入库时不会被拆，会被当成构件实体快照存走，放出后带着旧船号，永远是一块回不去的实体。
     - 残骸落点离座圈超过 `REACH` 16 格（船开走、掉进深水）也接不到。
     - 现在没有回收途径，这些情况下炮塔的方块等于丢了。
     - 建议（用户或整合会话定）：入库前把残骸按搭建朝向放回成方块，或拒绝入库并提示；加扳手拆残骸成物品的兜底；认车改用不随入库变化的身份。
   - 低：
     - 崩服时方块与实体分开存档：若座圈没了而实体是旧的（无标记），孤儿路径会把炮塔放回成方块，爆炸已发生而弹药回来了（崩服时序下少量刷弹药）；反过来，座圈一直激活却找不到部件。
     - 飞行碰到未加载区块或满 400 刻就停在半空；落地只检测锚点那一格，车体会插进地形。
5. **接回只认本车同一格：成立。** `TurretWrecks.find` 同时比座圈格（`Ring`）和船号（`Ship`）；地面比世界格。卡死残骸的接管走同一个 `find`。跨入库的限制见 M9。
6. **没弹药只卡死：成立。** `power == 0` → `jam`，不调破坏服务；② 要求被击穿那格的弹药 > 0。容器 C2 已验。
   - 低：卡死时炮先拆回原格，新座圈接管时 `live = []`，接管后的炮塔没有炮也没有留位方块，要收起再激活才恢复。

其他低项：
- 被击穿的弹药箱里的**非弹药物品**不掉出；空气格的挂载存储在接回时会被 Create 丢弃，这些物品就丢了（Q7 要求掉出）。
- `cookoffNextTick` 那条路在 `cookoff()` 提前返回（部件未加载）时也 `clearTable()`，炮塔变孤儿，被 M2 路径放回。
- 爆心就在刚拆回成方块的炮旁边，炮大概率被炸掉（卡里已写"取决于破坏服务"），建议向用户说明。
- 整合会话 11-18 已定：M7 照上面收窄；M8 批准在 `DestructionBreaker.breakBlock` 加一个窄回调（登记为共享文件，原有行为逐位不变）；M9 改为入库 / 进机库 / 自动排障前先把船上的残骸落回成方块，另加扳手长按把残骸拆成物品作兜底，接回仍只认本车。等执行会话修完再终审。

### 8.12 P2 返修复审（审查会话，11-18，`20e86c18`，范围 = 8.10 的 B3 / H2 / M5 与低项；分支头 `24f37352`）
**结论：P2 返修通过。** 8.10 的阻断、高、中各一项都修了，低项除 L13（已记入 TK-022）、L16（合线时处理）外都做了。整条分支只剩 P4 的 M7 / M8 / M9（8.11）等修完终审。
- **B3**：`disassembleGun` 在 `g.disassemble()` 前调 `g.saveWithoutId(new CompoundTag())`，和 CBC 炮座一样。在它之前先把炮闩射速设回搭建时的值，所以这个值也会随存档写回方块表。
  - 执行会话说明：去掉这一行时，弹数那条测试照样过，因为停火时 CBC 的 `writeAndSyncSingleBlockData` 已经把炮闩写回方块表；但"射速还原"那条会失败。所以这一行有测试守着。
  - 仍需要这一行的场景：扳机还按着（10 刻内）就拆炮，这时还没有停火同步。
- **H2**：
  - 装炮当刻用 `onRedstoneUpdate(…, 0)` 把射速置 0；装炮顺序为先检查握把，再 `removeBlocksFromWorld`，再置 0，最后 `addFreshEntity`，炮在第一刻之前已停火。
  - 机关炮 `fire()` = 按住扳机 10 刻，射速取搭建时的值，为 0 时用 7。方块实体每刻核对一次，只在射速变化时才调 CBC 接口；`ceaseFire()` 立即松开。
  - 大炮 `onRedstoneUpdate(true, 15)` 一次一发，已对照 CBC 的 `MountedBigCannonContraption:319–323`：只要 `togglePower` 为真且火力 > 0，就 `fireShot`。
  - 读档后扳机状态不存，第一刻就把射速归 0；顺序上最多多打一发，可接受。
- **M5**：
  - 炮塔上的耳轴 `isAssembled()` 为 false，入库时只由座圈收炮。
  - 耳轴和座圈的 `assemble()` 都改成单独的"到那一刻没装才装"标志：耳轴还要求没有激活的座圈带着它，座圈要求未激活。两种 tick 先后顺序下都不会再把炮拆掉。
- **低项**：
  - L10：`use` 非主手直接 PASS。
  - L11：炮实体所在区块的实体未加载就只 WARN、不改状态；已加载却找不到才复位。
  - L12：握把式机关炮拒装，检查放在 `removeBlocksFromWorld` 之前，方块不受影响。
  - L14：激活后原地还留着的炮件，WARN 并发聊天提示（没有拒绝激活，可接受）。
  - L15：死代码已删，`BlueprintContraptionPrep` 与基线 `6d0b11a6` 完全相同；蓝图只剩 `looksLikeHullContraption` 加两个类名。
- **证据**：
  - 本环境在 `24f37352` 上跑 `test_turret_pure.sh --mutate`：49 过，变异 20 / 20。
  - 第 20 轮容器日志 `turret-test-run20-p2-fixes-log.txt` 106 过、0 失败，读过 A 段 12 条：
    - 三门 CBC 机关炮装好后射速 0，10 秒不开火；
    - 按住 3 秒各打 3 发，松开后停火；
    - 扳手、炮塔收起、`disassemble()` 三条路径拆回，弹匣都是 29 / 29，射速还原为 7；
    - 握把炮闩拒装；M5 两项。
  - 试合并 `integrate-20261014@46177db4`：仍只有两个 lang 文件末尾冲突（L16）。
- **新存档键**：`TrunnionRate`，属于新方块实体，只追加。
- **运行待验**：附属模组的炮、速射炮闩、L10 / L11 / L14 的实机效果、整模组编译。

### 8.13 P4a / P4b 终审（审查会话，11-18，`6d0376a2` 修 8.11 的 M7 / M8 / M9；分支头含审查提交）
**结论：P4 通过，整条分支（P1、P1b、P2、P4）审查完毕，可以合线。** 合线前两件事：
- 整合会话补登两个共享文件：`crane/rig/CranePartEntity`（本卡卡头写着"不许碰 crane/*"）、`blueprint/BlueprintContraptionPrep`。
- 合线时解决 lang 两个文件的末尾冲突（L16）。

- **M7（非战斗触发）已修**：
  - `onProjectileHit` 只对 CBC 的 `AbstractCannonProjectile` 记命中；
  - `TurretCookoff.byFire` 要求移除与命中在**同一刻**；
  - 容器 C7（雪球加同刻破坏，不炸）、C8（命中 1 秒后挖掉，不炸）。
- **M8（我们的武器不触发）已修**：
  - `DestructionBreaker.breakBlock` 只多一句：要破坏的是座圈时先 `markHit()`，其余方块逐位不变。
  - CBC 机炮弹由 `TurretHits.markRing` 检查本刻线段是否穿过座圈格（船上先换到船坞坐标）。
  - 容器 C9（真 CBC 机炮打掉座圈，殉爆）、C10（破坏服务打掉，殉爆）。
  - 更正：容器编的是真 `DestructionBreaker.java`（`realgame/build.sh.txt:55`），C10 走的就是那一句；替身只是外层的 `WeaponDestruction` 服务，所以爆炸范围和伤害没有验。
- **M9（残骸会丢）已修**：
  - 入库前落回：`TurretWrecks.settleForCapture` 挂在 `disassembleControlCraftFlaps` 开头，把本船的卡死残骸按搭建朝向放回成方块。
    - 已查到三条路径都经 `FullShipIO.captureKeepItems` 走到这里：入库 / 机库 `ShipYardOps:674 / 1312 / 1378`、自动排障 `PhysAutoRemediation:261`；蓝图 `BlueprintControlCraft:508` 也经过这里。
    - 被掀飞的残骸在世界里，不随船走，用扳手拆。
  - 兜底拆成物品：`CranePartEntity.handlePlayerInteraction` 加了一个分支，只在 `owner == null` 且是残骸时生效，扳手按住 40 次。
    - 先把储存物全部掉出，再按每块的掉落表掉物品，然后实体消失、标记清除，没有复制路径。
    - 有主的部件和非残骸照旧走 Create 的处理。
  - 接回仍然只认本车。
  - 容器 M9 两条（入库前卡死残骸放回 1 座；40 次扳手拆出 2 块木板，拿别的物品无效）。
- **预审低项也一并修了**：
  - 被击穿弹药箱里的非弹药物品，炸后在命中点掉出；
  - `cookoff()` 没炸成时不再 `clearTable()`，炮塔仍归这个座圈。
- **终审后补查到，中，建议合线前修**：扳手拆残骸在真客户端上点不动。
  - 原因：
    - 部件实体的主人（`CraneRigOwner`）只在实体首次发给客户端时同步（`CranePartEntity.writeAdditional`），之后不再同步。
    - 炮塔卡死或被掀飞时，服务端 `setOwner(null)`，但已在追踪的客户端还认为它有主人。
    - 客户端调新覆写时走 `owner == null` 之外的分支，交给 Create 原逻辑：残骸上的普通方块没有交互、没有储存，返回 false。
    - 而 Create 只在客户端返回 true 时才发 `ContraptionInteractionPacket`（`ContraptionHandlerClient:131–132`）。
  - 结果：服务端收不到这次点击。要等玩家重进世界、或离开后再回来（实体重新发给客户端）才能拆；点到残骸里的箱子例外。
  - 第 21 轮 M9 那条是直接调服务端入口，测不出这个；执行会话自己也把"真客户端点扳手"列在未验里。
  - 修法二选一：
    - 客户端主手拿扳手就返回 true（让服务端决定；服务端非残骸照旧走 Create 的处理）；
    - 或者把"是残骸 / 无主"放进同步的实体数据。
  - 修完要在真客户端用使用键点一次验证。
  - **复核：`432183c9` 已修，通过。**
    - 客户端改为问 `TurretWrecks.clientMayBeWreck`：没有主人、主人格不是部件所有者、或那里的座圈没激活 / 管的不是这个部件时，主手拿扳手就发包，由服务端按残骸标记决定。
    - 吊机底座或激活座圈正管着的部件仍走 Create 原逻辑；接管了卡死残骸的新座圈也算"在管"。
    - 第 22 轮日志 116 过、0 失败：C11 客户端的主人仍是原座圈格、服务端为空，真按住使用键 7.9 秒，实体消失、掉出 2 块木板。
    - 本环境纯测试 50 过。
    - 仍未验：掀飞后落地的残骸用真按键点（C11 是原地卡死的）；吊机部件上的扳手点击（读码，逻辑不变）。
  - **再复核 `5288816c`（替换上面的客户端猜测）：通过。**
    - `CranePartEntity` 加了同步的布尔实体数据 `WRECK`：`TurretWrecks.mark` 设真，`clear` 设假；读档时由 `EntityJoinLevelEvent` 按残骸记录重新设上（标记本身不存盘）。
    - 两端都只在标记为真时接管扳手，吊机部件的标记永远是假，完全不受影响；服务端仍以残骸记录为准，记录没了就交给 Create。
    - 第 23 轮日志 118 过、0 失败（C11 客户端看到标记、真按键拆成物品）；纯测试 50 过。
    - `CranePartEntity` 又多了一个同步字段，仍属整合会话要补登的那个共享文件。
 `test_turret_pure.sh --mutate`：50 过，变异 22 / 22；第 21 轮容器日志 `turret-test-run21-p4-prereview-log.txt` 114 过、0 失败，M7 / M8 / M9 各条已读。
- **仍是低项，记 TK-022 即可**：
  - 飞行碰到未加载区块或满 400 刻会停在半空；落地只检测锚点一格。
  - 崩服时序下可能少量刷弹药。
  - 卡死接管后要收起再激活，炮和留位方块才恢复。
  - 拆残骸时，非储存类方块实体里的数据随方块丢失（拆成废料，可以接受）。
- **整条分支运行待验**：
  - 整模组 gradle 编译（rcws / blueprint / destruction / crane 的改动在容器里都编不了）；
  - 用户整合包实机；
  - 船上掀飞；
  - 真破坏服务的效果；
  - 5.8.3edited 上 `TurretHits` 反射的字段（8.5）。

## 9 返修（执行会话，11-18；针对第 8 段，代码基线 = 审查提交之上的 `306eb634`）
证据：[第 13 轮容器日志](evidence/turret-p1/turret-test-run13-review-fixes-log.txt) `TURRET_TEST done: 72 pass, 0 fail`、GL 错误 0；离线 `test_turret_pure.sh --mutate` 39 过、变异 13 / 13（含审查的 R1–R8）。日志此前被 `.gitignore` 的 `*.log` 吃掉，全部改名 `.txt` 入库（第 4、6、10、13 轮）。整模组仍未 gradle 编译。

| 项 | 做法 | 证据 |
|---|---|---|
| **B1** 存取丢炮塔 | 座圈加 `isAssembled()` / `disassemble()`（立即按搭建朝向收起：先拆炮、剔空气项与占位格、放回、放胶、清表）/ `assemble()`（下一刻激活）；耳轴同名三件。`BlueprintControlCraft.looksLikeHullContraption` 认两个类名（入库前收起、放出后重新激活，与 Create 轴承同路）；`BlueprintContraptionPrep.disassembleBeforeCapture` 第 1 步之前先调座圈 / 耳轴 `disassemble()`。按 PL-023 §9 Q14 建议"自动收起再存"做，用户可改 | 容器 G：45° 时 `disassemble()` → 各格按搭建朝向落回（被打掉的为空）、无残留部件、胶 1、无掉落物；`assemble()` → 再激活。**blueprint 两处在容器里编不了**（依赖大半个模组）：存取往返本身是运行待验（本机） |
| **B2** 弹种 | `TurretHits.kindOf`：只有 `calculateBlockPenetration` 声明在 CBC `AbstractBigCannonProjectile` / `AbstractAutocannonProjectile` 的弹才按格结算，其余 `return false`（穿过炮塔、按各自逻辑打后面，P4 前如此）；结算后照 CBC 顺序反射调弹自己的 `onImpact(BlockHitResult, ImpactResult, ctx)`，大炮弹把返回值并入 shatter | 容器 G：带着发引信的 CBC 榴弹打世界方块与炮塔方块各起爆 1 次，起爆点离格心 0.50；`kindOf`：HE = 大炮类、高射机炮弹 = 机炮类、自己覆写结算的类 = 不处理 |
| **H1** 箱子内容 | `TurretStorageDrops.spill`：置空前把该格 Create 挂载存储的物品在命中点掉出并移除存储、移除交互行为、座椅乘客下座（Create 的受保护成员，反射一次；取不到时记日志、保持原样）。按 Q7 建议"与车体一致掉出" | 容器 G：炮塔里的箱子（5 铁锭）被打掉 → 地上 5 / 5 |
| **M1** 归属 | `part()` / `rebind()` / `bindPart` 都要求 `part.owner()` == 本座圈 | 读码；容器全程通过（未单独造"复制座圈"场景） |
| **M2** 崩服对账 | `bindPart`：座圈未激活而部件指向本座圈时比世界格——全同 → 丢弃重复实体、方块留下；全空 → 交回吊机孤儿路径放回；混杂 → 留着不摆、WARN 一次。激活但 10 秒找不到部件 → WARN 一次，不自动复原 | 读码；崩服场景容器未造（运行待验） |
| **M3** 测试强度 | 纯测试补斜入射 30° / 60° 的穿后质量、硬度项对跳弹概率、机炮 0.25 下限、表面 / 内部碎弹、机炮入射角、机炮无硬度加成、同一写者续租；`partialDestroys` 韧性 0 改成与 CBC 一致（任何正伤害即碎）。租约顺序：CREW 会话 11-18 转述用户已定"玩家坐炮手座就接管 AI 的炮" → 手 > 车组 > AI 不变 | 离线 39 过；审查的 R1–R8 全部被抓 |
| **M4** 对照强度 | 容器 G 四组"炮塔块 vs 世界块（CBC 原生路径）"，比"碎 / 不碎"**和弹的剩余质量**：正入射快弹 2.2424 / 2.2424；1.10 × 阈值 0.2452 / 0.2452（都穿）；0.90 × 阈值 0 / 0（都停）；斜 40° 2.0111 / 2.0111。阈值用 ±10%（弹飞 1.3 格有约 1% 阻力，±2% 会被吃掉）；对照块用世界方块而不是船甲板（同一条 CBC 路径，差别只在 VS 的射线） | 第 13 轮日志 `G pair …` 四行 |
| 低项 | L1 装甲表取位置前查已加载；L2 法线归一化；L9 `pickaxe.json` 的两个 id 挪到末尾。L3–L8、合成表、收起只认扳手、转动挡块探测：未做，记入 TK-022 待办 / PL-023 待用户定 | — |

返修中容器自己查出的一处测试错误：打掉中间一块后再激活，隔着缺口的那块不再和炮塔相连（留在世界里），第一次把榴弹打在了它上面——改成打仍属于炮塔的块，并加了"目标确属炮塔"的断言。

**仍未覆盖 / 待复审**：P1b（留位功能方块，改了 `rcws/*`）与 P2（炮耳轴）都在审查之后才到，尚未审；真 `FullShipIO` 存取往返、崩服、复制座圈、5.8.3edited 的 `javap` 核对。

### 9.1 整合会话 11-18 转达的用户拍板（PL-023 §9.3）与本卡的对应
- Q7 容器被打掉物品掉出 = H1 已做。Q14 激活中遇入库 / 飞机库 / 自动排障先收起再存 = B1 已做。Q4、Q5、Q12、Q16 按卡上建议（Q5"收起只认扳手"尚未改，下一轮做）。
- Q11 铁门 / 铁活板门不能空手开，照原版只吃红石：现状即如此，不做例外。
- Q9 座圈被毁 → 殉爆：方案见 PL-023 §10，待用户确认细节后另开卡；在那之前仍是"座圈没了立即按搭建朝向落回"。
- 车组 / AI 写者顺序：玩家坐炮手座接管**玩家自己放了 AI 核心的车**，离座 AI 收回；战役单位不能接管。`TurretLease` 的 手 > 车组 > AI 顺序不变，"战役单位不让车组接管"由车组层在调用前判（座圈不认识战役身份）。证据日志改名 `*-log.txt`（都是逐条判定的摘录，不是 `latest.log` 原文）。

### 9.2 P2 返修（执行会话，11-18；针对 8.10）
| 项 | 改法 | 验证 |
|---|---|---|
| **B3** 刷弹 | `disassembleGun` 在 `g.disassemble()` 前 `g.saveWithoutId(new CompoundTag())`（照 CBC 炮座） | 容器 A 场景：三门 CBC 机关炮（炮闩 + 炮管，弹匣 32 发）各打掉 3 发，经"扳手切换 / 炮塔收起 / `disassemble()`"拆回，炮闩方块里都是 29 发 |
| **H2** 机关炮自己连发 | 开火改走 CBC 的 `onRedstoneUpdate`。机关炮：装炮当刻把炮闩射速置 0（默认停火）；`fire()` = 按住扳机 10 刻（射速 = 炮闩搭建时的值，CBC 默认 7），每刻调用就连发，不调用自动停；每刻核对一次（读档后也成立）；新增 `ceaseFire()`。大炮：`fire()` 一次一发。拆回时炮闩射速还原成搭建时的值（新存档键 `TrunnionRate`，属新方块实体） | 容器：装上 10 秒弹数不变、无弹飞出；按住 3 秒三门各少 3 发、看到弹；松开后射速回 0、再过 2 秒弹数不变；拆回后炮闩射速 = 7 |
| **M5** 耳轴与座圈抢炮 | 炮塔上的耳轴 `isAssembled()` 返回 false；耳轴与座圈的 `assemble()` 都改成单独的"到那一刻没装才装"标志，不再是切换 | 容器：单独耳轴 true、炮塔里的耳轴 false、座圈 true；对已装好的三者调 `assemble()`，10 秒后都还在 |
| L10 | 耳轴只认主手 | 读码 |
| L11 | 拆炮时炮实体所在区块的实体还没加载 → 只 WARN、不改状态；已加载却找不到 → 视为炮已不在，耳轴复位 | 读码 |
| L12 | 握把式机关炮拒装（`canBeTurnedByController` 为假），提示新键 `turret_trunnion.handle` | 容器：握把炮闩拒装、方块原样 |
| L14 | 搜索记下跳过的炮件格；激活后仍留在原地的炮件数 > 0 → 日志 WARN + 聊天提示（新键 `turret_ring.loose_cannon`），不拒绝激活 | 读码 |
| L15 | 删掉 `BlueprintContraptionPrep.disassembleBeforeCapture` 里无调用者的第 0.5 步（该文件现与基线完全相同）；入库前收起只靠 `looksLikeHullContraption` 的两个类名（审查确认生效） | `git diff` 基线为空 |
| L13 / L16 | 未改：L13 记入 TK-022 待办；L16（lang 末尾与 integrate 冲突，两边都保留）合线时由整合处理 | — |
- 容器真客户端第 20 轮（运行已验·容器，[日志](evidence/turret-p1/turret-test-run20-p2-fixes-log.txt)）：`TURRET_TEST done: 106 pass, 0 fail`。
- 反查：去掉 B3 那一行重跑（第 19 轮）→ 1 项失败（拆回后炮闩射速不是 7）。**弹数那条在去掉后仍过**：H2 的停火调用本身会走 CBC 的 `writeAndSyncSingleBlockData` 把炮闩写回方块表，所以机关炮的刷弹同时被 H2 的改法盖住；B3 那一行仍保留（射速还原、以及把状态放在活方块实体里的附属模组火炮靠它）。
- 没验：附属模组的炮；速射炮闩；读档后扳机状态；L10 / L11 / L14 的运行效果；整模组编译。

### 9.3 P4 预审返修（执行会话，11-18；针对 8.11，方向由整合会话 11-18 定）
| 项 | 改法 | 验证 |
|---|---|---|
| **M7** 触发太宽 | 座圈的 `onProjectileHit` 只认 CBC 炮弹（`AbstractCannonProjectile`）；"被火力打掉"只认**同一刻**的移除（`TurretCookoff.byFire`） | 离线 + 2 变异；容器 C7：雪球打座圈并同刻破坏 → 不爆、炮塔落回方块；C8：记过命中、1 秒后才被挖 → 不爆、落回 |
| **M8** 我们的武器 / CBC 机炮打掉座圈不殉爆 | `DestructionBreaker.breakBlock` 破坏前遇座圈先 `markHit()`（只加这一句）；CBC 机炮弹的本刻线段碰到座圈那一格时由 `TurretHits.markRing` 记一次 | 容器 C10：调**真** `DestructionBreaker.breakBlock` 打掉座圈 → 爆 1 次；C9：真 CBC 机炮弹把座圈打掉 → 爆 1 次 |
| **M9** 残骸会丢 | ① 入库前：`disassembleControlCraftFlaps` 开头把这条船船坞里的卡死残骸按搭建朝向落回成方块（`TurretWrecks.settleForCapture`）。船坞、飞机库、自动修复都经 `FullShipIO` 走到这里（读码）。② 兜底：扳手对着残骸按住右键，40 次（约 8 秒）拆成物品——每个方块按自己的掉落表、箱里的东西一并掉出，实体消失；飞行中不能拆。③ 接回规则不变，只认本车同格 | 容器：船上炮塔座圈被打掉（无弹药）→ 卡死残骸 → `settleForCapture` 返回 1、实体消失、枢轴格是木板；C5 的崩飞残骸 40 次扳手点击拆掉，2 块木板成物品，手里不是扳手时无效 |
| 低：击穿弹药箱里的其他物品 | 殉爆后把那格存储剩下的东西掉在命中点（弹药已随爆炸消耗） | 容器 C3：箱里另放 5 个铁锭 → 掉出 5 个、弹药 0 |
| 低：`cookoffNextTick` 提前返回也清表 | 没炸成就不清表，炮塔仍归座圈 | 读码 |
| 低（未改） | 卡死接管后 `live=[]`（收起再激活恢复）；飞行遇未加载区块 / 满 400 刻停在半空、落地只查一格；崩服时序少量刷弹药 | 记 TK-022 待办 |
- 新 lang 键：`turret_ring.scrapping` / `scrapped`。残骸标记多两个键 `Scrap` / `ScrapAt`（实体持久数据，只追加）。
- 离线：`test_turret_pure.sh --mutate` → 50 过，变异 22 / 22。容器真客户端第 21 轮（运行已验·容器，[日志](evidence/turret-p1/turret-test-run21-p4-prereview-log.txt)）：`TURRET_TEST done: 114 pass, 0 fail`。
- **没验**：玩家在真客户端对着残骸实体点扳手这条路（Create 的构件点击包 → `handlePlayerInteraction`；容器里是直接调服务端入口，客户端按"部件无主 + 主手扳手"发包只读过代码）；真入库流程里 ① 的效果（容器里直接调 `settleForCapture`）；真破坏服务整段爆炸打掉座圈（容器只调了它的拆块函数）；崩飞后落在自己船甲板上的残骸不会随船入库，只能扳手拆。

### 9.4 终审补查项返修（执行会话，11-18；针对 8.13 的中项"真客户端扳手点残骸发不到服务端"）
- 原因（审查查出，容器日志证实）：部件的主人只随实体首次下发同步；炮塔卡死 / 崩飞后服务端清了主人，已在追踪的客户端还留着旧值，9.3 的覆写在客户端走到 Create 原逻辑 → 返回 false → 不发点击包。
- 改法（审查给的第一种的收窄版）：客户端不再看自己那份主人字段，改问"眼下有没有主人真的在管这个部件"（`TurretWrecks.clientMayBeWreck`）：没主人、主人格没有部件主人方块实体、或那里是一个没在用这个部件的座圈 → 主手扳手就发包，由服务端按残骸标记决定；吊机底座或激活座圈正管着的部件 → 仍走 Create 原逻辑（吊机上的扳手点击不变）。
- 验证（运行已验·容器，第 22 轮，[日志](evidence/turret-p1/turret-test-run22-wreck-wrench-log.txt)）：`TURRET_TEST done: 116 pass, 0 fail`。C11：座圈被打掉、无弹药 → 原地卡死残骸；日志记下客户端那份主人仍是原座圈格、服务端为空；**真按住使用键 + 扳手** 7.9 秒，残骸实体消失、2 块木板成物品。9.3"没验"里的第一条由此补上。
- 仍没验：崩飞后翻滚落地的残骸用真按键点（C11 是原地卡死的）；吊机部件上扳手点击不变只读过代码。

### 9.5 残骸标志改为同步实体数据（整合会话 11-18 要求，取代 9.4 的客户端判断法）
- `CranePartEntity` 加一个同步布尔 `WRECK`（`wreck()` / `setWreck()`）；`TurretWrecks.mark` 置位、`clear` 复位，实体进世界时按持久标记补置（同步数据不存档，标记存档）。覆写条件改成 `wreck()`，两端一致；9.4 的 `clientMayBeWreck` 删掉。无主但不是残骸的吊机部件不再吞扳手点击（吊机 owner 提的低项）。
- 验证（运行已验·容器，第 23 轮，[日志](evidence/turret-p1/turret-test-run23-wreck-flag-log.txt)）：`TURRET_TEST done: 118 pass, 0 fail`。C11：客户端实体上标志为真（同时客户端那份主人仍是旧值）；激活炮塔的部件在客户端上标志为假；真按住使用键 + 扳手 7.9 秒拆成物品。
- 没验：存档重进后标志补置（读码）；崩飞后翻滚落地的残骸用真按键点。

## 10 P4a / P4b 殉爆、崩飞与接回（用户 11-18："崩飞 但是玩家可以像履带一样接回去"；"1 封顶 2 也要能殉爆 3 不能"；方案 PL-023 §10 / §10.1）
- **触发**：① 座圈方块被炮弹打掉或被爆炸炸掉（方块的 `onProjectileHit` / `onBlockExploded` 记一刻，紧接着被移除才算；玩家拆、Create 搬、VS 建船没有这个记号 → 仍是落回方块）；② 炮塔里装有弹药的箱子（Create 挂载存储）被打穿。
- **弹药**（`TurretAmmo`）：炮塔里所有挂载存储中的 CBC 大炮弹丸 / 发射药（各 1）、机炮弹（各 0.1）、物品标签 `radaraddon:turret_ammo`（各 1，留给我们自己的弹药）。膛内那一发暂不计。
- **威力**（`TurretCookoff.power`）：第一份 3，之后每份 +0.5，封顶 24（= CBC 榴弹 8 的 3 倍）；没有弹药 = 0。爆炸只调现有破坏服务一次（`TurretBlast` → `WeaponDestruction.withEntityDamage`，爆心 = 枢轴的世界坐标），弹药随之清空。
- **没有弹药且座圈被毁**：不炸；炮塔原地卡死成残骸（`TurretWrecks.JAM`）。在原位补一个座圈、右键一次，新座圈按原转角接管它。
- **崩飞**（`TurretWrecks.BLOWN`）：炮先拆回方块、留位方块留在车上（占位格撤掉）；部件实体去掉主人、从船坞姿态换到世界姿态，向上抛出并翻滚，服务端每刻推进并逐刻发给客户端；落到实心方块上就停在那里，不散不消失，随实体存档（飞行中存档，读回后继续落）。
- **接回**：只认"同一条船、同一格"的座圈（船上按船号 + 船坞格，地面按世界格；别处的座圈拿不到）。手持扳手对着座圈按住右键，每次点击进一步（原版按住每 4 刻一次），共 40 次约 8 秒，动作栏显示百分比，停手 30 秒内保留进度；满了之后残骸回到座圈上按搭建朝向落回成方块（胶也回来），再照常激活。
- **新增 / 改动**：`TurretCookoff`、`TurretAmmo`、`TurretWrecks`、`TurretBlast`；`TurretRingBlock`（两个受击回调、扳手点击先试接回）、`TurretRingBlockEntity`（`markHit` / `cookoff` / `repairClick` / `adoptJammed`）、`TurretStorageDrops.storages`；物品标签 `radaraddon:turret_ammo`（空）；lang 4 键。残骸标记存在部件实体自己的持久数据 `TurretWreck` 里（新键）。无新通道 / 新包（飞行用原版传送包）。
- **离线**：`test_turret_pure.sh --mutate` → 44 过，变异 16 / 16（威力、封顶、无弹药、接回进度）。
- **容器真客户端（运行已验·容器，第 16 轮，[日志](evidence/turret-p1/turret-test-run16-cookoff-log.txt)）**：`TURRET_TEST done: 87 pass, 0 fail`，GL 错误 0。三座地面炮塔：
  - C1（12 份弹药）：实心弹打掉座圈 → 破坏服务收到 1 次爆炸、威力 8.5、位置在枢轴；炮塔成残骸升空，7 秒后落在离座圈 5.5 格处停住；弹药清空；别处的座圈点不到它；原位补座圈后**真按住使用键 + 扳手 8.0 秒**接回成方块；再激活成功。
  - C2（无弹药）：座圈被打掉 → 无爆炸，炮塔原地不动成卡死残骸；补座圈右键 → 接管，仍是 30°，能转能收。
  - C3（128 份弹药）：打穿炮塔里的弹药箱 → 爆炸威力 24（封顶），炮塔崩飞，座圈还在；40 次点击接回。
  - 截图 `turret-9-blown-off.png`、`turret-9b-wreck-landed.png`。破坏服务在容器里是记录调用的替身（真服务依赖大半个模组），所以**车体被炸成什么样没有验**。
- **运行待验 / 没做**：船上崩飞（船坞 → 世界的姿态换算只读过代码，容器三座都在地面）；真破坏服务的效果与乘员伤害；机炮打掉座圈（CBC 机炮不调 `onProjectileHit`，现在算普通移除 → 落回）；我们自己的导弹 / 炸弹经破坏服务打掉座圈是否带记号；膛内弹；残骸回收成材料；炮在殉爆中只是拆回方块（是否被炸掉取决于破坏服务）；存档重进后的残骸。

### 10.1 用户 11-18 确认：弹药箱被打穿按方案"乙"、封顶 24
- 整合会话 11-18 转达用户确认两点：① 方案"乙"；② 封顶 24（CBC 榴弹威力 8 的 3 倍）可以。P4 按"事后审卡加审代码"处理，与 P1b、P2 一起由原审查会话审。
- **乙（已实现）**：装有弹药的箱子（Create 挂载存储）被打掉时——
  - CBC 大炮弹打穿：必定殉爆；
  - CBC 机炮把箱子打碎：概率 = 20% + 该箱每份弹药 5%，封顶 80%（1 份 25%，4 份 40%，12 份及以上 80%；机炮弹每发算 0.1 份）；
  - 没爆：箱里的弹药和其他东西一样掉在命中点，炮塔照常工作；箱里没有弹药：永远不爆。
  - "份"按**被打掉的那个箱子**里的弹药算（概率），威力仍按**整座炮塔**的弹药算（`TurretCookoff.power`）。
- 代码：`TurretCookoff.storeChance / storeCooksOff`（纯 Java）；`TurretRingBlockEntity.breakBlock(local, dropAt, bigRound, roll)`；`TurretHits` 结算处传入"是不是大炮弹"和一次随机数。旧的 1 / 2 参数 `breakBlock` 保持"必定"（命令 / 测试入口）。
- 离线：`test_turret_pure.sh --mutate` → 49 过，变异 20 / 20（新增 4 个：机炮必爆、大炮弹也按概率、无 80% 封顶、恰好等于概率也爆）。
- 容器真客户端（第 17 轮，[日志](evidence/turret-p1/turret-test-run17-store-chance-log.txt)）：`TURRET_TEST done: 94 pass, 0 fail`。新增三座地面炮塔，弹药箱各 128 份（机炮概率 80%）：C4 按机炮打碎、随机数恰为 0.80 → 无爆炸，炮塔仍激活，箱格变空，128 件弹药掉成物品；C5 随机数 0.7999 → 爆炸 1 次威力 24，炮塔崩飞，无掉落；C6 **真 CBC 机炮弹**连打把箱子打碎（走 `TurretHits` 的真随机数）→ 结果必为"殉爆"或"掉出"之一，本轮是殉爆。C3（大炮弹打穿）仍必定殉爆。**没验**：真机炮弹这条路的概率分布（只验了两种结果互斥且必居其一）；C4 / C5 是直接调 `breakBlock` 指定随机数，不是真弹。
- 被否的方案：甲（必定殉爆，原实现）、丙（一律 30% + 每份 5%，封顶 90%）。
- 复审（§8.9）新低项已改：入库时部件实体还没加载 → `disassemble()` 只 WARN、不清表。
- CREW 会话 11-18 同步的接管规则（玩家亲手 > 车组炮手 > 我们的 AI；战役单位与 TAOV 自己的 AI 不可接管；`take` 每刻续租、接管那一刻只登记不写）与 `TurretLease` 一致，P3 接后端时按它的 `owner()` 取值实现。

