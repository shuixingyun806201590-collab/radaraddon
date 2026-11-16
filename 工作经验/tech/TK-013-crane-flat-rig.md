# TK-013 扁平吊机（吊机回转座 + 部件实体，PL-013 方案 A）

- 状态：RIG-0～7 代码已推 `feat/crane-rig`，编译 / 实机待验｜首次：2026-11-04｜取代：TK-005 里的吊机段（旧 `ordinance_tel` 嵌套吊机仍可用，不再扩展）
- 关键词：吊机回转座 crane_base 扁平吊机 四面传动轴 红石组装 CranePartEntity CraneRigLayout CraneRigKinematics CraneRigServo CraneRigDrive CraneRigProbe CraneRigLift 堵转 stall 吊索 LIFT
- 牵涉模块：`crane/rig/*`、`client/CraneRigRenderer`、`client/CranePartRenderer`、`crane/CraneDriveBlockEntity`、`crane/CraneRopeOps`、`client/CraneCableRenderer`
- 相关：[PL-013](../../docs/ai/plans/PL-013-crane-flat-rig-20261104.md)；任务卡 [RIG-0](../../docs/ai/tasks/2026-11-04-rig0-part-entity.md)、[RIG-1](../../docs/ai/tasks/2026-11-04-rig1-assembly.md)、[RIG-2](../../docs/ai/tasks/2026-11-04-rig2-joints.md)、[RIG-3](../../docs/ai/tasks/2026-11-04-rig3-kinetic.md)、[RIG-4](../../docs/ai/tasks/2026-11-04-rig4-probe.md)、[RIG-5](../../docs/ai/tasks/2026-11-04-rig5-lift.md)、[RIG-P](../../docs/ai/tasks/2026-11-04-rigp-probes.md)、[RIG-6](../../docs/ai/tasks/2026-11-04-rig6-base-faces.md)、[RIG-7](../../docs/ai/tasks/2026-11-05-rig7-field-fixes.md)；旧架构 [TK-005](TK-005-nested-contraption.md)、[LIFT](../../docs/ai/tasks/2026-11-03-crane-lift.md)

## 为什么换掉旧架构（LIFT 卡第 6 段）
- 嵌套转台每一级都等上一级拆走方块后再搜世界；一块胶盖整台时，上一级把胶用掉了，下一级搜不到；装不出来不留痕迹。
- 子级骑在父级上，姿态链、座位、拆装、同步层层叠加，伸缩"原地鬼畜"、钢索"像橡皮筋"都出在这里。
- 用户要求：不拖 VS 物理帧（不新建船、不用 VS 关节），又要自由搭。

## 架构
- 回转座方块实体是唯一的 tick 源：部件表、关节伺服、运动学、驱动、探测、起吊都在它的 tick 里，服务端顺序为 `drive()` → `probe()` → 伺服步进 → 运动学 → 摆位 → 起吊。
- 每个刚体部件是一个 `CranePartEntity`（Create 结构实体，单一四元数姿态），互不骑乘；部件每 tick 自己认领主人（任何加载顺序都成立）。
- 两端都先 tick 实体、再 tick 方块实体，所以回转座在部件之后摆位，渲染不 20 Hz 抖。

## 不变量（改代码不能破坏）
1. **姿态**（RIG-0）：`anchor` = 转心格中心 − 0.5；`q` = 局部 → 世界、绕转心中心；碰撞、渲染、`applyRotation` 同一来源；只有单轴整 90° 才放拆回。
2. **组装**（RIG-1）：搜索结构只取方块集，永不 `removeBlocksFromWorld` / `startMoving`；全部部件先捕获，再逐个移除；胶不进部件，整台的胶框（相对回转座）由回转座存档 `CraneRigGlue`，拆回时部件放完再按回转快照转好放回（`restBox`）；胶实体最后丢弃；切分出错时世界不动。自己填部件结构时，第一次 `addBlock` 之前先 `bounds = new AABB(BlockPos.ZERO)`（Create 构造器不初始化 `bounds`，它自己的搜索才设；`addBlock` 会扩它）。组装 / 拆回抛异常时回转座记 ERROR 全栈并报失败，不让方块实体 tick 把服务器带崩（根因照样要修）。
3. **伺服与同步**（RIG-2，RIG-S2 改）：服务端唯一权威，不乘 Create 速度系数；关节表走回转座自己的更新包，只在命令、动中每 40 tick、停下、组装、拆回时发（客户端包带服务端 game time `Gt`）；客户端 120 tick 收不到包就停步。**客户端不自己按 20 Hz 走**（慢服下会往前冲再被拉回，用户 11-10 拍板"跟着走"）：`CraneRigFollow` 按各吊机包测服务器速率（偏慢 0.95），每包从包里的值重开一份预测、等 4 tick 后按速率走、离包值不超过 40 tick 行程；显示伺服只沿去向追预测（最快 2 倍）、预测在后就等、从不后退；`resync` 阈值 = max(12° / 0.25 格, 速度 × 0.3 s) + 40 tick 行程（跟随余量）。
4. **拆回**（RIG-2）：整台刚体绕回转座轴转到最近 90°，吊钩也一样（不按铅垂放）；用 `snapPose` 同时写上一刻姿态，Create 搬人用的是它。
5. **驱动**（RIG-3）：`CraneRigDrive.apply` 幂等，同一转速不再下令；转动（回转、变幅）RIG-8 起按轴承的 1/8、最快 30°/s（用户 11-05 选定：原每 RPM 6°/s，手摇 32 RPM 就 180°/s），直线照活塞；转向与同轴机械轴承一致（朝负方向的回转座取反）；传动控制座不向回转座送轴。
6. **堵转**（RIG-4）：堵转做在伺服里（`stallAt` 截断目的地），**不改目标**。与 TK-005 旧规则"挡住就把目标改成当前值"相反：那样会和幂等驱动打架，每 tick 一抖一弹。按局部轴面探前沿、多关节累积探，每 20 tick 从 stallAt 复查。
7. **起吊**（RIG-5）：物理线程一侧（`CraneLoadRegistry` / `CraneLoadStep` / `VsCraneLoadInducer` / `VsDeckInducer`）只认"载具 id + 吊钩 UUID"，不许为扁平吊机改；主线程一侧 `CraneRigLift` 复刻 `CraneLiftOps`，只换数据来源。**改 LIFT 主线程逻辑时两边一起改。** 吊钩放绳的"为什么挡"是一个谓词（先落地判断，再几何），初探与复查都调它。RIG-7 起：吊钩的探测不再忽略自己吊着的船（不然吊钩扎进去）；变幅 / 伸缩只忽略**悬着的**被吊船，落地的仍挡（取代 RIG-5 §3"不忽略被吊载具"那句）。
8. **面与红石**（RIG-6）：吊机总在顶面（`facing()` = UP）；只有底面是 Create 轴（一个方块实体一个网络），后 / 左 / 右只读贴面轴的转速，读法照 Create `getAxisModifier` 乘面系数（齿轮箱、离合器、反转齿轮箱）；服务端与渲染同一读法（`CraneBaseFaces`）。正面红石照 CBC 炮座：`neighborChanged` 只排 tick，方块 tick 比 `POWERED`，变了先写状态再 `requestAssembly`，方块实体同一 tick `toggle(null)`。
9. **画面**（RIG-7）：部件的光照体积跟着部件的当前姿态走（`CranePartLighter`，压在 Create 上限一半内；Create 默认是 1×1×1 会发黑）；吊机自己画的根部、内节、钢索、吊索、滑轮钢索，法线都过 `ms.last().normal()`（`CraneRigDraw`），旧转台 / 散放伸缩臂的画法不动。根部和内节比原尺寸往里缩半像素（`INSET`，RIG-8）：原尺寸的弦杆面正好落在铰座 / 伸缩节模型的面上，同一部件里永远重合，一直闪。光盒尺寸随姿态变，Flywheel 0.6.11 不会跟着重建纹理：`tickLightListener` 的 `lightVolume.move(bounds)` 必须包在 `FlwLightVolumeMove.bind / fit / unbind` 之间（LIMB-1 真机：不包就整段发黑、每帧 GL_INVALID_VALUE，[经验](../lessons/flywheel-light-volume-grow.md)）。
10. 不加通道、不加包；新存档键只追加（`CraneRigParts`、`CraneRigAssembled`、`CraneRigJoints`（含 `Sa` / `Sd`）、`CraneRigLegs`、`CraneRigGlue`、部件行 `Up`、部件行 `Back`（GAN-1 小车的后退限位 / GAN-2 近脚长）、部件 `CraneRigOwner`；客户端包 `Gt`（RIG-S2，不存档）；部件种类只追加：`TROLLEY = 4`、`TRAVEL = 5`）。
11. **爬绳**（RIG-9）：起升钢索和绷紧（弦 ≥ 长 − `CraneLiftOps.SLACK`）的吊索当梯子爬，移动客户端说了算：抓绳 / 松手 / 拉回在本地玩家 tick 首尾，**跟随在回转座摆好部件之后**（`CraneRopeClimb.posed`，与部件渲染同一帧端点）；钢索保持离吊钩的距离、吊索保持比例，人相对吊臂的方位随回转转、视角同转；服务端只在离绳近且没在快速下落时清摔落、清飞行计数。入口只有 `ContraptionClimb` 一行和回转座 tick 两行，不加 Mixin。RP-1 起绳降挂架的绳也走这套（`CraneRopeSeg.RAPPEL_ROW = -1`，挂架 tick 登记 `trackRappel`，保持离顶距离、快速下滑在 `RappelClient`），吊机部分行为不变。**动船 / 联机（RP-1 r2）**：VS `EntityDragger` 在两端 tick 末尾把 20 tick 内站过船的实体再按船的位移和转角拖一遍（之后 ×0.9 衰减）——绳子抓着人时必须 `VsPhysics.clearShipDrag`（客户端任何绳、服务端在绳上），否则位移和视角加倍、人被甩开；服务端比对绳降绳要用挂架记的近 2 s 轨迹（`RappelTrail`，回看 = 往返 + 7 tick），只比"现在的绳"在联机下会丢人（单人没往返看不出来）；卡顿后一批包里落地靠 `LivingFallEvent` 10 tick 宽限。
12. **小车**（GAN-1，PL-015 龙门吊第一步）：小车座是唯一跟着子部件走的关节（主梁格当切面的"关节"）；限位是最大位移（不含起点格），压着父部件的每格都得还在父部件上、任何一格都不许走进父部件格（门腿、立柱——探测看不见本吊机自己的部件）；贴着父枢轴（塔身 / 门腿）放的小车座拒装；两个方向都探，堵住后反向走照探（`CraneRigProbeMath.probeDir`）；与伸缩共用 SLIDE 源，最快 `TROLLEY_MAX = 4` 格/秒只定义一处。
13. **大车**（GAN-2，PL-015 龙门吊第二步）：龙门吊行走座与回转座共用 `CraneBaseBlockEntity` 类（另一个 BE 类型），按方块区分；`facing()` = 行进方向 T，组装 / 运动学 / 探测都经它；根关节 TRAVEL 只平移不转，限位 128，能走多远看行走座下一层前方连续同轴重轨减近脚长 F（存根行 `Back`），**重轨检查在 `probeStep` 里**（堵转复查也走）；拆回对 TRAVEL 根取 0（瞬间回原位，`disassemble` 开头置 0，BE 调用文本不动）；面表 `gantryFace`：后 = 大车（自己的轴）、左 = 小车 / 伸缩、右 = 起升、无变幅面；红石读正面以外五面（正面是门架的脚）；组装后扳手不转；传动控制座不送轴进行走座、回转通道正值 = 往前。
14. **船上**（RIG-S1）：部件实体所在区块这一侧没加载就不 tick（客户端只有 VS 发来的有船块区块）——上一刻姿态由主人摆位前 `beforePose` 补记（RIG-2「上一刻姿态只取实体 tick 快照、`setPose` 不写」的唯一例外，只对没 tick 的部件），认领由回转座 `rebind` 补做（服务端按 UUID、客户端按运动学位置附近）；渲染 / 爬绳 / 碰撞不能指望部件自己 tick，也不能指望原版调它的渲染器（渲染段没建好就不调）：吊机自画的东西由根部件统一画（`CraneRigRenderer.render` / `extras`）。客户端没有的区块光读出 0（发黑）：部件光照体积连 Create 的 grow(2) 只落在已加载区块（`CraneRigLightMath.clampToLoaded`，Flywheel 体积外镜像采样），自画件在无区块处取回转座的光（`CraneRigDraw.fallbackLight`）。不为此加载区块。

## 无效试法
- 旧嵌套架构下逐级修补（LIFT-1～3、FIX-1～3）：问题出在结构本身，修一处冒一处。
- 堵转时改目标（旧 TK-005 做法）：与 RIG-3 幂等驱动冲突。
- 按运动方向四舍五入判前沿：变幅时方向斜，会看错格、探不到方块前角（RIG-4 审查 1）。
- 把整台的胶喂给每个部件、让 Create 裁剪：`removeBlocksFromWorld` 把每个部件的胶缩到它自己的方块、丢掉 ≤1.01 的框，关节两边的胶拆回后就断了，第二次组装停在变幅铰座（11-04 实机）。
- 吊机自己画的格子与方块模型同尺寸（臂根 8 px、内节 7 px）：面与模型重合，z-fighting 闪烁（RIG-8，11-05 实机截图）。
- 实体渲染里把世界系法线原样 `normal(x, y, z)`：位姿栈含相机旋转，明暗随视角变，看起来发黑（RIG-7 审查 5）。
- 部件不覆写 `makeLighter`，或用绕转心能装下任何朝向的立方体当光盒：长吊臂超 Create 光照体积上限后光盒不再移动（同僚机）。
- 侧面直接读邻格 `getSpeed()`：离合器断开仍读满速、反转齿轮箱贴面不反向（RIG-6 审查 1）。
- 四面都当 Create 真轴：并成一个网络，四根轴转速不同 Create 直接崩方块。
- 爬绳跟随放在玩家 tick 开头：客户端先 tick 实体再 tick 方块实体，人用的是上一次摆位的端点，30°/s 时落后绳子 0.6 格（RIG-9 审查 1）。
- 后退松手的阈值用抓绳距离 0.45：每 tick 拉回 0.3、原版梯子每 tick 只退 0.15，永远过不了线（RIG-9 审查 2）。
- 地上抓绳"绳在胸口"用人轴与绳的最近点：绳一斜最近点就落在人轴顶或底，五五开抓不到；要用绳上离胸口最近的点（RIG-9 审查 3）。
- 拆回按世界正下方放吊钩：墙装回转座转过后吊钩会落进臂里被打掉（RIG-2 审查 1）。

## 回归保护
`tools/ai/test_crane_rig.py`、`test_crane_rig_layout.py`、`test_crane_rig_assembly.py`、`test_crane_rig_kinematics.py`、`test_crane_rig_drive.py`、`test_crane_rig_probe.py`、`test_crane_rig_lift.py`、`test_crane_base_faces.py`、`test_crane_rig_fixes.py`、`test_crane_rope_climb.py`、`test_crane_trolley.py`、`test_crane_gantry.py`、`test_crane_tandem.py`、`test_crane_rig_ship.py`、`test_crane_rig_follow.py`（各带变异清单）；旧 `test_crane_lift.py`、`test_kinetic_drive.py` 保证旧路径不变。

## 排查
日志里找 `[crane-rig]`（RIG-P）：`assemble` / `disassemble` / `joints` / `drive` / `stall` / `clear` / `rope` / `lift`；客户端日志看 `resync`、`render`。

## 复发记录
- 2026-11-06 实机（专服，吊机在 VS 船 2359 上）：伸缩臂一伸出，吊臂头连吊钩飘在臂上方、来回抽；钢索爬不了（单人地上正常）。根因：滑动部件枢轴在区块最后一格，伸出即进入船体外、客户端没有的区块，实体不 tick → 上一刻姿态冻结、重连后不认领（客户端 log 重连后只认 row 0、1）。修（RIG-S1）：主人补记上一刻姿态 + `rebind`；回归 `test_crane_rig_ship`。服务端空区块内部件不发给玩家的情形只加了日志，待实机。第二轮：钢索不见（原版不调未建渲染段里实体的渲染器）→ 根部件代画；第三轮：部分发黑（无区块处光 0）→ 光照体积裁到已加载区块、自画件取回转座光；钢索贴图改纯色黑灰（0.09 格宽的面上横向花纹会混成噪点）。
- 2026-11-10 RIG-S2：慢服（TPS 12）下客户端伺服按 20 Hz 自己走、每 40 tick 被同步包拉回 → 改为跟服务器进度（`CraneRigFollow`，[卡](../../docs/ai/tasks/2026-11-10-rig-s2-servo-follow.md)）；回归 `test_crane_rig_follow`。
- 2026-11-04 实机（构建 7868a6f90，RIG-6 正面红石）：`[crane-rig] assemble ... redstone on` 后崩服，`Contraption.addBlock:644` "this.bounds is null"，栈 `CranePartContraption.fillFromWorld:96` ← `CraneRigAssembler.assemble:108`。根因：`fillFromWorld` / `fillBox` 没先初始化 `bounds`（RIG-0/1 起就有，此前组装从没真正走到 `addBlock`）。修：两处先设 `bounds`；`toggle` 兜住异常记 ERROR。回归：`test_crane_rig.py`、`test_crane_rig_assembly.py` 新增 3 条，旧代码上 3 条失败。
- 2026-11-05 实机（含 RIG-7）：吊臂头、伸缩节一带材质闪烁；变幅 / 回转一点转速就极快。修（RIG-8，64174ef57）：臂根 / 内节缩半像素；转动按 1/8、最快 30°/s。回归：`test_crane_rig_fixes`、`test_crane_rig_drive`（新增 2 个变异）。
- 2026-11-04 实机：组装成功一次、拆回后再组装一直报"关节 4, 73, -1108 前面是空的"（变幅铰座），方块都在。根因：胶喂给每个部件，Create 拆回时按部件裁剪，跨关节的胶没了，搜索到铰座就停。修：胶由回转座保存、拆回后整框放回。回归：`test_crane_rig_assembly` 4 条、`test_crane_rig_kinematics`（胶框与方块同格 + 2 个变异），旧代码上失败。
