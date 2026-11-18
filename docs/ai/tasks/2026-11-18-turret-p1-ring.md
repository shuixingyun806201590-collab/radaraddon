# TURRET-P1 炮塔座圈最小切片：激活 / 转方位 / 构件交互 / CBC 炮弹按格受击 / 收起

- 状态：**待审**（`feat/turret-loader` 已推；离线 28 项 + 4 变异过；容器真客户端全过，见第 6 段；整模组未 gradle 编译，用户整合包运行待验）
- 来源：策划卡 [PL-023](../plans/PL-023-turret-loader-20261118.md) P1；用户 11-18 "直接把这个做了"（先策划后任务卡的顺序因此压缩：本卡由执行会话自己写，**事后**交审卡 + 审代码）
- 执行：本会话（turret-loader 会话）；允许替代：无
- 准入：推送 GitHub；能跑容器真客户端（`tools/ai/turret/realgame/`）
- 审查：独立审查会话，A 或 B 档最高强度（碰新方块存档键、CBC 钩子）；合线：整合会话（本会话不合线）
- 基线：`integrate-20261014@6d0b11a6`｜分支名：`feat/turret-loader`（含 `plan/turret-loader` 的策划卡）
- 部署：本卡不部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（本卡新建）；TK-005、TK-010、TK-013（CBC / 吊机）、TK-016、TK-018、TK-017
- P1b 另动 `rcws/RcwsStationBlockEntity`（1 处）、`rcws/RcwsMountPose`（3 处）、`rcws/MgRcwsBlock`（形状）、`client/RcwsStationRenderer`（1 处），新增 `rcws/RcwsTurretFrame`——**需与 rcws owner 协调**，见 6b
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
- [x] 已推送：见第 6 段提交号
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
  - 关键数值（第 4 轮日志 [evidence/turret-p1/turret-test-run4.log](evidence/turret-p1/turret-test-run4.log)）：CBC 实心弹质量 3、木板韧性 3、铁块韧性 9；4 格/刻的快弹木板与铁块在甲板和炮塔上都被打穿，0.4 格/刻的慢弹两边都打不动；机炮两边同发数。
  - 截图（同目录）：`turret-2-yaw37.png`（倾斜的船上炮塔转 37°）、`turret-4-trapdoor.png`（真按键打开活板门）、`turret-6-after-fire.png`（逐格弹孔，甲板对照块被打掉，慢弹停在对照块旁）、`turret-7-stowed.png`（收起后落回、弹孔保留）。
- **没做 / 运行未验**：整模组 gradle 编译（无 `libs/`）；第 4 段第 6 条全部游戏内检查项；区块未加载 / 超 Create 上限两种拒绝（走的是 Create 自己的异常路径，未单独造场景）；存档重进。

### 6b P1b 留位功能方块（用户 11-18："这个重机枪或者我们 mod 的武器站要能被正常使用，或者远程进入操作使用"；重机枪是以后我们自己做的内容）
- **设计**：标签 `radaraddon:turret_live` 里的方块（先只有机枪武器站 `weaponcontrolsystem_2`）激活时**不搬进构件**，仍是原位的真方块——方块实体、界面、遥控、AI、网络包、存档都不变。`turret/TurretFrames` 回答"这一格是不是某座激活炮塔的留位方块、炮塔转了多少"，并把点 / 方向从搭建时的坐标换到炮塔现在带到的位置。构件里放同状态的占位格（`TurretContraption.addStandIn`）承担碰撞、点击、受击：右键占位格 = 对真方块 `use`（`TurretLiveInteraction`，经 Create 自己的交互注册表，无混入）；占位格被打掉 = 真方块被毁；真方块没了占位格跟着撤。座圈新增存档 / 同步键 `TurretLiveCells`（相对座圈的坐标）。
- **武器站接线**（`rcws/*`，他人模块，各处只加一两行，未在容器编译）：服务端 `RcwsStationBlockEntity.stationFrame` 包一层新类 `RcwsTurretFrame`；客户端 / 通用 `RcwsMountPose.worldPoint / worldLook / localDir` 先过 `TurretFrames`；`RcwsStationRenderer` 画之前按炮塔转角绕枢轴转；`MgRcwsBlock` 留位时形状为空并声明 `dynamicShape()`（方块状态会缓存形状，不声明则不生效——容器第 5 轮查出）。不在激活炮塔上时这些调用都是原值返回。
- **容器真客户端（运行已验·容器，第 6 轮，[日志](evidence/turret-p1/turret-test-run6-live.log)）**：`TURRET_TEST done: 47 pass, 0 fail`，GL 错误 0。用替身留位方块（带方块实体、形状写法与 `MgRcwsBlock` 相同、`use` 计数）新增 9 项：激活后两块留位方块仍在船坞且有占位格；`TurretFrames.point` 与 Create 对占位格的变换一致（差 0）；方向来回一致；原位无碰撞、别的方块不受影响；客户端知道转角；真使用键点占位格 = 真方块收到 1 次点击；占位格被 CBC 打掉 → 真方块消失；另一块不受影响；收起后还是**同一个方块实体对象**、碰撞恢复。
- **运行待验（用户整合包）**：真机枪武器站装在炮塔上——模型是否画在转过去的位置、炮镜遥控进入、瞄准与弹着（两层旋转）、AI / ECS 使用、装弹箱（右键占位格）、被 CBC 打掉；`rcws` 这几处改动的整模组编译。
- **限制**：座圈上至少要有一块普通方块（留位方块不能直接当枢轴）；重机炮武器站（带独立炮管方块）与机炮吊舱还没进标签；其他模组的功能方块不在此列。

## 7 风险与未知
- 用户包是 CBC 5.8.3edited：`TurretHits` 反射的三个成员名（`getBallisticProperties`、`lastPenetratedBlock`、`penetrationTime`）、`CBCConfigs.SERVER.munitions.*` 四个配置、`ClientboundPlayBlockHitEffectPacket` 构造器须在本机 jar 上核对；对不上时炮塔块打不动并记一次 WARN，不崩。
- 装甲表按世界坐标取（`BlockArmorPropertiesProvider.toughness(level, state, pos, …)`）：仿形 / Copycat 这类要读方块实体的装甲，在炮塔上取不到 → 按方块默认值（P4）。
- 激活后炮塔方块不计入 VS 船质量（T72 例 41%）：悬挂变化、TAOV 池船 2 s 判死（TK-010）——P3 接 AI 坦克前必须处理。
- 构件与 VS 船无碰撞：别的船撞不到炮塔。
- 连续中弹时每掉一格触发一次 Create 碰撞重建与客户端重建网格，开销未测（P4 合批）。
- 部件实体所在区块在客户端未加载时的表现沿用吊机 RIG-S1 的做法，未单独验证。
- 带方块实体的格（箱子等）被打掉：P1 只把方块置空，挂载存储 / 方块实体数据未清（P4）。

## 8 审查结论
（审查者填）
