# PL-023 炮塔装载器（座圈）：不用 CBC 炮座，让构件炮塔用起来、挨打起来接近 VS 结构

- 类型：新点子评估 / 新系统
- 策划：本会话（turret-loader 会话）｜拍板：用户｜复核：整合会话安排（B 档，只查可行性与成本）
- 状态：**已出方案；用户 11-18 追加"直接做出来"→ 按第 5 段推荐与第 7 段建议开工；P1 已实现待审（[任务卡](../tasks/2026-11-18-turret-p1-ring.md)、[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)）**；第 7 段各题先按建议做，用户可随时改
- 基线：`integrate-20261014@6d0b11a6`｜分支：卡在 `plan/turret-loader`，实现在 `feat/turret-loader`
- 技术卡：命中 [TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)、[TK-013 CBC](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-013 吊机](../../../工作经验/tech/TK-013-crane-flat-rig.md)、[TK-016](../../../工作经验/tech/TK-016-vs-contraption-transition.md)、[TK-009](../../../工作经验/tech/TK-009-destruction-wedge.md)、[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)、[TK-018](../../../工作经验/tech/TK-018-crew-control.md)、[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)

## 1 问题
不用 CBC 原装炮座，自己造一个"炮塔装载器"（座圈）：它上方用强力胶粘住的结构就是炮塔。怎样让这个机械动力结构**用起来像 VS 结构**——激活后还能扳拉杆、开活板门，并且**被 CBC 炮弹按方块打掉**？

## 2 输入
- 用户 11-18 原话："关于炮塔的判定和使用可能还得另外做，不能再使用 cbc 的原装火炮底座了，可能和 taov 的炮塔结构思路差不多，大概是我们自己新造一个炮塔装载器，这个装载器类似于炮塔吊篮或者座圈了，装载器上方的强力胶结构会被判定成炮塔。可关键在于怎么让这个机械动力结构的效果接近 vs 结构呢？比如说在激活的炮塔结构上使用活板门或者拉杆这些互动方块，而且让他真的像 vs 结构一样能被 cbc 的炮弹按方块摧毁。"
- 用户 11-18（经 CREW 会话转达）："你直接让 fable 把这个做了就行了。"
- 用户 11-02（GV-11）："炮塔作为机械动力结构没法像瓦尔基里结构一样被 CBC 的火炮命中。"
- 相关卡：CREW-P3 炮手（`feat/crew-p3-gunner` 的 `docs/ai/tasks/2026-11-18-crew-p3-gunner.md`）、[PL-020](PL-020-crew-control-20261117.md)、[PL-012](PL-012-crane-lift-vs-ship-20261103.md) 方案 B（VS 约束，只评估未实施）。
- 外部 jar 静态核对（本会话，Modrinth 官方 jar，`javap`）：Create 1.20.1-0.5.1.j、CBC 5.8.2、VS 2.3.0-beta.10。**用户整合包是 CBC 5.8.3edited，Create / VS 小版本未核 → 凡下文标"jar 核"的，上整合包前要再对一次。**

## 3 现状（R = `src/main/java/com/yourname/radaraddon/`）

### 3.1 我们现在怎么用炮
- 炮塔口 `GroundTurretPort`（R/ai/ground/gun/GroundTurretPort.java:9-68）：船体系方位 / 俯仰命令、膛内状态、装填、开火、俯仰范围、耳轴世界点。
- 实现 `GroundTurretMount`（R/ai/ground/gun/GroundTurretMount.java:37）有两条路，`resolve()`（:104）每刻重找：
  - 我们的 `ordinance_tel` 转台 + 骑在上面的 CBC 炮构件（:136-149），经 `taov$setYaw/Pitch` 下令（:260-281）；
  - TAOV 结构炮塔 = CBC `cannon_mount` + TAOV `cannon_companion`：`layMount()`（:215）按 TAOV 控制律（`GroundMountServo.java:19-34`）给炮座两个接口写转速。**没有停转路径**（CREW-P3 卡 §2 已指出）。
  - 开火 `fire()`（:305）= CBC `fireShot`，以扣弹为凭据。
- 装配 `GroundTaovTurret.bringUp`（R/ai/ground/body/GroundTaovTurret.java:49）：炮座 → companion（:83）→ 重设 TAOV 满血质量（:114，读法 `inertiaMass` :75）。装不上的原因由 `GroundTurretProbe.mountWhy / dryRun`（R/ai/ground/body/GroundTurretProbe.java:106、:126）解释。
- CBC 炮座的硬伤（TK-010 / TK-013）：炮必须在炮座 +2、同轴，否则静默不装；俯仰范围写死在数据包；companion 只在**客户端**转炮塔壳，服务端角度不动；用户包里改过的 CBC 不让 Create 轴承搬散装炮件（`unmovableBlock`）。

### 3.2 构件上的交互、受击现状
- Create 自己就支持构件上的几种交互（jar 核，`AllInteractionBehaviours.registerDefaults`）：**拉杆、门、活板门、栅栏门**（后三个按方块标签，SRG `f_13095_ / f_13102_ / f_13055_`，按名字应是木门 / 木活板门 / 栅栏门，**映射待验**）、座椅、箱子类挂载存储、动力臂控制台。走 `AbstractContraptionEntity.handlePlayerInteraction` → `setBlock` → 方块变更包。铁门 / 铁活板门（原版只吃红石）不在内。
- 我们已补的：梯子 / 藤蔓 / 脚手架（R/contraption/ContraptionClimb.java:21）、挂架手动装弹（R/mixin/create/MixinContraptionRackInteract.java:20，挂在 Create 没处理时的回退点）、炮手座（R/ordnance/OrdinanceTelGunner.java:117-125，只认玩家）、方块变更后客户端重建方块实体（R/mixin/create/MixinContraptionBlockChangeBe.java:18）。
- 做不到的（TK-005）：构件上的红石电路不运行、任意方块实体不 tick、别的模组方块界面打不开。
- 受击：CBC 炮弹每段飞行在 `clipAndDamage` 里用 `Level.clip` 找方块、`getBlockState(命中格)` → `calculateBlockPenetration`，另对实体包围盒求交（jar 核）。**构件方块不是世界方块，射线直接穿过。** 现有代理 `GroundTurretArmor.tryHitClip`（R/ai/ground/gun/GroundTurretArmor.java:55；钩子 R/mixin/cbc/MixinAbstractCannonProjectileTurretArmor.java:28 注 `onClip` 头）：只对 AI 坦克、每块当半径 0.75 的球（:41）、命中扣 TAOV 血条、炮失效 200 刻 / 座圈卡 160 刻（:44），**不掉方块**，炮弹一律被挡下。
- Create 构件与 VS 船之间没有碰撞（TK-016 坑 4）。

### 3.3 VS 船上的方块被 CBC 打的链路
- VS 把 `Level.clip` 换成含船的射线（jar 核：`mixin/feature/clip_replace/MixinLevel`，另有 `mod_compat/create_big_cannons/MixinCBCUtils`）→ CBC 拿到船坞格 → 按该格方块状态算穿深 → 在船坞格破块。所以**船上方块天然按格被打**，不需要我们做事。
- 我们挂在这条链上的只是结算层：弹药库只扣 HP（R/mixin/cbc/MixinAbstractBigCannonProjectile.java:43、:125）、本模组弹的破坏结算（R/mixin/cbc/MixinOwnCannonDestruction.java:24-32，重定向 `calculateBlockPenetration` 里的 `Level.setBlock`）、机炮部分伤害（R/mixin/cbc/MixinPartialBlockDamageManager.java:25）、弱火调甲（R/mixin/cbc/MixinCbcArmorWeakFire.java:30）、榴弹爆炸（R/mixin/cbc/MixinCreateBigCannonsHandleCustomExplosion.java:55）。
- 推论：`calculateBlockPenetration` 自己会写世界方块（上面那条重定向就是证据）→ 构件方块**不能**直接把虚拟坐标喂给它，要自己按 CBC 装甲表算（P1 核对入口）。

### 3.4 现成可借的架构
- 吊机"扁平"部件实体（TK-013 吊机；R/crane/rig/CranePartContraption.java、CranePartEntity.java）：一个方块实体当唯一 tick 源，自有构件实体用四元数存姿态，自己捕获方块、自己写回，胶框由座存档。**这是本卡方案 A 的骨架。**
- 我们的控制器接管 CBC 炮构件已有先例：R/ordnance/OrdinanceTelCbcControl.java:17（实现 CBC `ControlPitchContraption`）、R/mixin/cbc/MixinPocTelNestController.java:22。
- VS 2.3.0-beta.10 有约束接口（jar 核：`ServerShipWorldCore.createNewConstraint / updateConstraint / removeConstraint`、`disableCollisionBetweenBodies`；`VSAttachmentConstraint`、`VSHingeOrientationConstraint`、`VSHingeTargetAngleConstraint`）；包里的 ControlCraft 伺服就是"附属船 + 约束"（R/blueprint/BlueprintControlCraft.java 类注释）。

## 4 方案

### A 自有炮塔构件 + 通用"构件像船"层（推荐）
- **玩家体验**：车体上放"炮塔座圈"，上面用强力胶粘出炮塔，扳手右键（以后加红石）激活，整座炮塔绕座圈转。激活后：拉杆 / 木门 / 木活板门 / 栅栏门 / 箱子 / 座椅 / 梯子照常用；CBC 炮弹打中哪块，哪块按 CBC 自己的装甲数值被打穿或挡住，打穿的那块消失，弹带着剩余穿深继续飞。取消激活 → 炮塔回正、落回成真方块，这时修理、改装、红石、任何界面都和普通 VS 船一样。
- **做不到的**（要对玩家说清）：激活状态下炮塔上的红石电路不工作、别的模组方块界面打不开；别的船撞不到炮塔（构件与船无碰撞）；只保证 CBC 炮弹和我们自己的武器按格打，别的模组武器不保证。
- **可行性**：高。骨架照吊机部件实体；交互大半 Create 自带，其余挂回退点；受击沿用现成的 `onClip` 钩子，把"球"换成炮塔局部坐标里的逐格步进。
- **外部模组点**：Create（继承构件实体、用它的方块变更包）；CBC（现有 `onClip` 钩子 + 读装甲表；炮仍是 CBC 炮件与 CBC 炮弹，不 pin / discard）；VS 只经 `VsPhysics`；**不写 TAOV Mixin**。
- **性能**：每发弹每刻先过激活炮塔的包围盒，再在局部格里步进十几格；掉块触发 Create 重建碰撞与客户端重建网格（榴弹要合批）。
- **存档 / 网络**：新方块、新实体类型、新 NBT 键只追加；同步用座圈方块实体自己的更新包 + Create 现成的方块变更包；主通道不加包。
- **风险**：激活后炮塔方块不算车体质量（T72 例 41%，TK-010）→ 悬挂变化、TAOV 池船要重设满血质量；打断后悬空碎块的处理；Create 重建网格在连续中弹时的开销（待验）。

### B 炮塔做成独立 VS 子船，用约束挂在车体上
- **玩家体验**：炮塔就是一条船，所有方块、红石、界面、被打全是原生的，还能和别的船相撞。
- **可行性**：接口有（见 3.4），但本项目两次评估都没敢用（PL-012 方案 B、车轮方案 B；TK-016 无效试法第 2 条："物理帧变慢、高速重载抖动分离、读档幽灵绳"——**只评估未实施**，不是实测结论）。
- **外部模组点**：VS 约束（beta 接口，约束是否随档保存待验）、船对碰撞开关。
- **性能**：每辆坦克变两条船；战役 `live_limit` 默认 6（TK-016 坑 11）。
- **存档 / 网络**：按船号存的状态上百处（TK-016 #8）：认领、保险、IFF、TAOV 池、地面火控登记、整船入库 / 蓝图都要认"这两条船是一辆车"。
- **风险**：履带车颠簸时关节抖 / 分离；瞄准精度靠约束求解，火控要重做；TAOV 池船复用船号；出膛误伤本车要"同组船"概念（TK-012 本舰保护）。成本：大（十张卡以上，A 档）。

### C 沿用 TAOV 结构炮塔，只把受击代理升级成按格
- **玩家体验**：不加新方块，现有坦克炮塔开始掉方块。
- **可行性**：受击层能做；但炮座限制全在（3.1 硬伤），companion 服务端不转 → 服务端算的受击形状与玩家看到的不一致，且不能改 TAOV。
- **取舍**：与用户"不能再用 CBC 原装炮座"相反；它需要的"按格受击层"正是 A 的一部分，A 做完后可以反过来给旧炮塔用。

### D（B 的变体，直接否决）子船不走约束、每刻传送跟随
主线程 20 Hz 传送、车体在物理线程 60 Hz 走：车一动炮塔就落后一截（TK-015 同类）。

## 5 推荐
**A。** 理由：与用户设想（"和 TAOV 的炮塔结构思路差不多"）一致；每一步都有本仓先例（吊机部件实体、CBC 控制器接管、`onClip` 钩子、交互回退点）；风险可分阶段暴露。B 是唯一"所有方块都真能用"的路，但身份 / 物理 / 火控三处都要重做，放作以后的对照小样（第 7 段 Q2）。C 被 A 包含。

### 接口要求（写死）
1. **`GroundTurretPort`**：新炮塔要有一个实现，方法全集按 R/ai/ground/gun/GroundTurretPort.java:9-68；方位由座圈自己的伺服限速、俯仰我们限速；`pitchRange()` 取座圈 / 耳轴自己的限位，不读 CBC 炮座数据包；AI 坦克（GV 系列）经它即可用。
2. **`CrewGunBackend`**（CREW-P3 卡 §3.1，代码未合，签名以 CREW 合入版为准）：`present / owner(FREE·AI·HAND) / sightLocal / aim(世界点) / fire / he / readout / release`。新炮塔以后注册成一个后端；**`release` 必须显式停转**；弹药取车上实物；按船号的表在回池 / 删船 / 停服清。
3. 单写者：一座炮塔同一刻只有一个写者（车组炮手、AI、玩家亲手），玩家亲手优先（TK-018 #6）；座圈提供"谁在写 + 游戏刻超时"的租约。
4. 状态存在座圈方块实体 NBT，不挂船号（TK-018 #1、TK-016 #8）。

### 抄入的不变量（实现与审查都按这个）
- 姿态只有一个来源：服务端权威；客户端跟包走，不自己按 20 Hz 跑、不乘 Create 速度系数（TK-005、TK-013 吊机 #3）。碰撞、渲染、受击、拆回用同一个姿态。
- 组装：只取方块集，全部捕获后再移除，出错时世界不动；胶不进部件，胶框由座存档，拆回后放回；自己填构件前先设 `bounds`（TK-013 吊机 #2）。拆回只在整 90°（本卡取：回正到组装朝向）。
- 切换一刻内原子完成，同一方块只在一处；不用 `discard` 代替拆回；区块没全加载就整体拒绝；移除源方块用不掉落标志（TK-016 #1–#6）。
- 交互新增只挂在"Create 没处理时"的回退点，不覆盖 Create 已有行为（TK-005）。
- 交给破坏 / 距离判断的坐标先换成世界坐标（TK-001、TK-018 #10）；构件局部 → 船坞 → `VsPhysics.pointToWorld`。
- 新增任何等待都要有上限和日志（TK-009）；失败 `warnOnce`，不空 catch。
- CBC / TAOV 自己的炮弹不 pin / discard；开火只走 CBC 原入口（TK-018 #13）。织进 CBC / Create 的 Mixin 不硬引本模组类，走反射桥（AGENTS.md）。
- 给 TAOV 看的质量只用 `inertiaMass`，方块离开船体的同一调用里重设（TK-010）。
- 事件 / tick / 渲染 / 网络类型全顶层类；世界渲染自有 buffer；FakeLevel 先 `isLiveMinecraftLevel()`；扫描只读已加载块。
- 不改已有 Registry ID / NBT / SavedData；不加玩家船尺寸上限（炮塔大小只受 Create 构件上限，超了拒绝激活并提示）；主通道不加包。

### 抄入的无效试法（不得重复）
- 一级骑一级的嵌套 + 跟座；各轴角度相加填 Create 碰撞旋转；只提高同步频率；客户端自跑 20 Hz（TK-005、TK-016）。
- 堵转时把目标改成当前值（吊机 RIG-4）。
- 整台胶喂给每个部件让 Create 裁（吊机）。
- 用 ordinance_tel / Create 轴承搬散装 CBC 炮件（用户包 `unmovableBlock`，TK-010）。
- 读回炮管学符号；用 `VsPhysics.mass` 量质量（VS 2.3 恒 100000）（TK-010）。
- 用 `addBlocksToWorld` 做无损写回（会改含水、落点有块会掉落，TK-016 #8e / 坑 2）。
- 用 `onRemove` + `isMoving` 区分 VS 搬运与被拆（TK-018）。
- 只用假船 / 不装 VS 的替身验证（TK-017）。

## 6 分阶段

| 阶段 | 内容 | 执行 / 审查 | 依赖 |
|---|---|---|---|
| **P1 最小切片** | 座圈方块 + 自有炮塔构件（只转方位、无炮）；激活 / 取消激活（守恒）；Create 自带交互在它上面可用；CBC 实心弹按格命中、打穿掉块、挡住不掉 | 本会话 / 独立审查会话（碰新实体存档、CBC 钩子 → A 或 B 档最高） | — |
| P2 炮 | 耳轴方块 + CBC 炮件成炮构件（俯仰、装填、开火）；`GroundTurretPort` 实现；显式停转 | B 档 / A 档 | P1 |
| P3 接入 | `CrewGunBackend` 后端、租约；AI 坦克改用新座圈；TAOV 池船重设质量 | B 档 / A 档 | P2、CREW-P3 合入 |
| P4 受击补全 | 榴弹 / 爆炸、机炮累积伤害、我们自己的导弹炸弹、悬空碎块、座圈 / 耳轴被毁的后果 | B 档 / A 档 | P1 |
| P5 交互补全 | 乘员座在炮塔里、铁活板门、弹药架、按钮；炮塔等效配重 | C 档 / B 档 | P1 |
| P6 迁移 | 旧 `GroundTurretArmor` 对新炮塔退役；T72 新蓝图（追加，不动旧的） | C 档 / B 档 | P3、P4 |

### P1 在 TK-017 容器真客户端里怎么验（判据先写）
环境：Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j + CBC 5.8.2（Modrinth），测试模组 = `turret/` 真源码 + 替身；容器里没有 TAOV。
1. **装**：VS 船上放座圈 + 胶粘 5×3×5 炮塔（含一根拉杆、一扇木活板门、一格空隙）→ 激活。判据：船坞里炮塔格全空、构件方块数 = 捕获数、座圈仍在。
2. **转**：命令方位 37°。判据：服务端角度按限速到位（误差 ≤ 0.1°）；客户端实体角度同值；截图里炮塔相对车体转了。
3. **交互**：测试客户端用真右键点拉杆、活板门。判据：构件里那格状态翻转（服务端 + 客户端）；点普通方块不变。
4. **按格受击**：地面上真 CBC 炮（CBC 自己的炮座当射手）打转到 37° 的炮塔。判据：弹道上的那一格没了、相邻格都在；对着空隙打，弹穿过且后面的车体方块按 CBC 原样受击；换不可穿的厚甲块 → 方块在、弹没了；**对照**：同材质方块放在车体上，被打结果（穿 / 不穿）与炮塔上一致。
5. **拆**：取消激活。判据：回正后写回船坞，方块状态与 NBT 的多重集 = 捕获时减去被打掉的；拉杆 / 活板门保持被扳后的状态；胶还在；再激活成功。
6. **失败注入**：超 Create 上限、炮塔格所在区块未加载 → 拒绝且世界不变，日志说明原因。
报告写明"运行已验（容器）"的范围；用户整合包（CBC 5.8.3edited、TAOV、光影）仍是运行待验。

## 7 需求澄清（每题给建议；用户 11-18 已说直接做，先按建议执行，回"同意建议"或改哪题即可）
1. **方向**：建议 A（自有炮塔构件）。
2. **要不要另花一张小卡实测方案 B（VS 子船 + 约束）抖不抖**：建议以后再说，不挡主线；你要是用 ControlCraft 伺服搭过炮塔，告诉我体验就够了。
3. **炮本身**：建议仍用 CBC 炮件、CBC 炮弹、CBC 装填与炸膛规则，只是不用 CBC 炮座。
4. **俯仰轴怎么定**：建议 P2 加一个"耳轴"小方块，炮从它沿朝向排成一条线（像 CBC 炮座但不占 3 格高）。
5. **激活方式**：建议扳手右键座圈；P2 起加红石（照 CBC 炮座习惯）。
6. **取消激活**：建议炮塔先回正到组装朝向，再落回成真方块；修理 / 改装 / 红石都在这时做。
7. **被打掉的方块**：建议直接消失加碎屑和声音，不掉物品（与 CBC 打船一致，待验）。
8. **悬空碎块**：建议 P1 不处理（留在原处），P4 做"与座圈不连通的整块脱落"。
9. **座圈 / 耳轴被毁**：建议座圈毁 → 炮塔卡死不转、不散架；耳轴毁 → 炮不能动不能打；补上方块即恢复。
10. **炮塔重量**：激活后炮塔不再压在车体上（车会变轻）。建议 P1 先接受，P5 在座圈处补等重的力。
11. **铁门 / 铁活板门**：原版只吃红石，激活的炮塔上没有红石。建议在激活炮塔上允许空手开关。
12. **一车多炮塔 / 炮塔上再装小塔**：建议第一版一个座圈一层、可并列多个，不嵌套。
13. **不在船上（地面岸防）**：建议同一套也能用。

## 8 回顾
- 11-18 P1（容器）：方案 A 的三处关键假设都成立——吊机部件实体直接当炮塔可用；Create 自带的拉杆 / 木活板门交互在它上面用真按键可点；`onClip` 钩子 + 照抄 CBC 算式，炮塔块与车体块受击结果一致。新发现写进 TK-022：机炮累积伤害会回落（不照做则炮塔偏脆）、VS 建船不带走胶实体。
- 用户 11-18 补充："差不多要和 vs 结构一样的互动性，但是又不能是 vs 结构。" → 与方案 A 一致；P5 的"通用点击兜底"（把一次右键交给方块自己的逻辑、状态变化写回构件）提为 P1 之后的优先项。
- 用户 11-18 新要求："玩家想在这个结构上放置重机枪，这个重机枪或者我们 mod 的武器站要能被正常使用，或者远程进入操作使用。"→ 现状：`rcws/RcwsStationBlockEntity` 的开火、瞄准、遥控界面、AI、网络包全按方块位置找方块实体（`RcwsMountPose.worldPoint / worldLook / ownShip`、`RcwsStationOpener`、`network/RcwsActionPacket`），搬进构件后方块实体不在世界里，全部失效。拟议做法"留位功能方块"（待用户定、待与 rcws owner 协调）：这类方块激活时**不搬走**，仍是真方块（功能、界面、遥控、AI、存档都不变）；座圈提供"这格属于哪座激活的炮塔、当前转了多少"的换算，武器站的炮口 / 瞄准 / 模型绘制经它跟着炮塔转；原位那格去掉碰撞，炮塔部件里放一个占位格承担碰撞和受击，占位格被打掉 = 真方块被毁。第三方重机枪要先知道是哪个模组、是方块还是实体。
- 用户整合包实测后再补。
