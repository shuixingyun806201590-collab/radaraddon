# TK-005 多级转台（嵌套 Create 结构）：同步、碰撞、拆装

- 状态：已修（源码 + 旋转代数测试），编译待 Grok，实机待验｜首次：2026-10-21｜最近复发：2026-11-03（独立审查，见复发记录）｜耗时：约 1 轮（全量审计 + 修复）+ 1 轮复审
- 关键词：吊钩 crane_hook 起升 铅垂 伸缩臂 telescopic_boom 平移级 转台 二级转台 多级结构 嵌套 骑乘 子结构 ordinance_tel 方位俯仰 客户端不转 冻住 碰撞错位 穿模 卡人 拆了方块错位 存档后子转台参数丢 俯仰反号 ContraptionRotationState asMatrix Matrix3d 塔吊 吊臂
- 牵涉模块：ordnance（`OrdinanceTelNestOps`、`OrdinanceTelNestControl`、`OrdinanceTelBlockEntity`）、mixin/create（`MixinControlledContraptionTelNest`、`…TelNestRender`、`MixinContraptionTelPassenger`）、mixin/cbc（`MixinPocTelNestController`）
- 相关：雷达天线同类伺服问题（`RadarAntennaBlockEntity`，`tools/ai/test_antenna_rotation.py`）；后续塔吊（吊臂回转 + 小车）直接套本卡架构。

## 架构（以后再做多级结构照这个装）

```
一级 ordinance_tel（真 BE，唯一 tick 源）
 └─ ControlledContraptionEntity（一级结构，Create 原生）
     ├─ 骑乘：ControlledContraptionEntity（二级转台，无 BE；控制器 OrdinanceTelNestControl）
     └─ 骑乘：PitchOrientedContraptionEntity（CBC 炮座；控制器 OrdinanceTelCbcControl）
```

| 职责 | 实现 |
|---|---|
| 子结构控制器 | `getController` mixin → `telController` → `controlFor`（两端各一份，WeakHashMap，键为实体） |
| 位置 | 座位 = 子结构接在父结构上的局部方块（`SEAT` / 实体 NBT `TelNestSeat`）；`nestSeat` = `parent.toGlobalVector(座位中心)`，每 tick `followSeat` |
| 局部→世界 | `applyRotation` mixin：`parent.applyRotation(rotate(local, 子角, 子轴))`，即 父∘子 |
| 世界→局部 | `reverseRotation` mixin：先 `parent.reverseRotation` 再反转子角 |
| 碰撞 | `getRotationState` mixin → `nestRotationState`：矩阵 = M(子)·M(父)（含父的 yawOffset），写进 `ContraptionRotationState.matrix` 缓存 |
| 渲染 | `applyLocalTransforms` mixin：座位补帧平移 → 父角 → 子角 |
| 伺服 | 服务端权威：`tickServo`（夹限、按 slew 步进）；客户端跑同一伺服，目标来自一级 BE 包里的 `TelNestServos`（按座位），只在新包且偏差 > 12° 时纠正 |
| 同步频率 | 一级 BE `syncNest`：命令签名（目标/速度/限位、CBC 姿态）变了才发（≥2 tick 间隔），子结构仍在转时每 20 tick 补一次 |
| 存档 | 子实体 NBT：`TelNestSeat` + `TelNestServo`（TelTarget/TelSlew/TelMin/TelMax/TelNestDriven）；读档先进 `RESTORED`，建控制器时取用 |
| 拆装 | 一级拆时 `disassembleRiders`：子结构位置按父 StructureTransform；同轴角度相加；异轴把父的 90° 转向烤进子方块，并把子轴改成 Rp·轴（带符号） |

## 多级（10-21 第三轮：最多 5 级）

- 结构是一棵树：一级 = 主转台 BE 的结构；二到五级是骑乘在上一级上的嵌套结构（`MAX_LEVELS = 5`）。`tree(top)` 广度优先、父先子后，只走 `ridingTel` 的乘客，到第 5 级停止。`levelOf` / `rootOf` 沿骑乘链往上走。
- **组装**：某一级从世界组装完后（`assembleTelSub` 的 live 路径），`peelHost` 先列出这一级里的转台 / CBC 炮座，把它们前方的方块留在世界里，然后才 `removeBlocksFromWorld`；`spawnTel` 里的 `spawnInside` 再把这些装成下一级骑乘它。第 5 级里的转台方块只当普通方块。右键结构里任意一级上的转台方块，`assembleNestAt` 都会把它装成下一级（不超过 5 级）。
- **挂点记录**：每一级都通过反射写入 `Contraption.stabilizedSubContraptions`，机械动力会把它存档，读档时用来重新骑乘；同时子实体自己的 `TelNestSeat` NBT 也随生成包同步到客户端。
- **tick / 同步 / 开火 / 装填 / 炮手座**：全部遍历整棵树；客户端同步改成按实体 UUID 做键（不同级的座位坐标会重复）。
- **瞄准**：每个轴只驱动"该轴最浅的那一级"的所有伺服，例如一级方位、二级俯仰。更深的同轴级保留各自的 GUI / CC 目标，适合塔吊这类每级单独控制的结构。
- **GUI 地址**：挂点在一级组装坐标系里的位置（`宿主锚点 + 局部 - 一级锚点`），在整棵树里唯一；二级的地址和以前一样，旧界面不受影响。
- **渲染**：从最外层到自身，依次叠上每一级的转角。
- **拆装（flatten）**：先在原姿态下算出每一级吸附到 90° 后的世界旋转（上面各级与自身依次相乘）和锚点（座位在宿主吸附旋转下的落点）。然后从最深一级开始：把整段旋转用至多 3 个单轴四分之一转烤进方块，角度设 0，放到锚点后拆掉。这样不会有哪一级用到已经烤过的宿主数据；`FLATTENING` 防止内层的拆装钩子重复处理。CBC 炮座和以前一样只摆位置和方位角，不拆。
- 不变量补充：多级之间的关系只能通过 `tree` / `rootOf` / `levelOf` 遍历，不得再写"父 → 直接乘客"的两级循环；拆装只能走 `place` → `park`，不得按单个父结构的变换去摆子结构。

## 交互层（10-21 第二轮：让结构用起来像瓦尔基里船）

| 能力 | 实现 | 说明 |
|---|---|---|
| 炮手座 | `OrdinanceTelGunner` + `TelGunnerClient` + 扩展通道 `TelGunnerActionPacket`（协议 5） | 坐在一级结构或二级子结构的任意机械动力座椅上：视线瞄准（方位→一级、俯仰→二级），按住左键开火（两级武器都打），O 释放/接管。服务端只认发送者当前骑乘的结构，包里没有坐标；开火限速 4 tick。瞄准换算与 TAOV 控制器相同（`yawDeg/pitchDeg`，船上转船体坐标），所以外部控制器、炮手座、CC 结果一致 |
| 梯子 / 藤蔓 / 脚手架 | `ContraptionClimb` + `MixinLivingEntityContraptionClimb`（`onClimbable`/`m_6147_`）+ 客户端 `MixinLocalPlayerContraptionLadder`（`move`/`m_6478_`） | 所有机械动力结构通用。机械动力的碰撞不设 `horizontalCollision`，所以在客户端推着前进时补上，走向梯子即可上爬；空格同样能爬 |
| 二级结构包围盒 | `sphereBounds`（每 tick 对子结构，两端） | 子结构只按自身轴扩包围盒，父结构一转，方块就出盒，导致点击射线、实体碰撞、渲染剔除全部漏掉。改成绕旋转中心的球；包围盒随结构存档，读档后不再重复放大 |
| 手持弹药装填挂架 | `ContraptionRackAccess.clickInsert` + `MixinContraptionRackInteract` | 我们的挂架在结构里没有交互，机械动力不处理的右键由这里接手。只认挂架类方块；客户端返回 true，机械动力才会发交互包 |
| 转台装填 | `taov$reloadCannon` | 弹匣 / 控制器装填会继续装进骑乘的二级结构（开火本来就经 `fireRiders` 打到二级） |
| 站在子结构上被带着走 | 机械动力原生 `getContactPointMotion` | 它走 `toLocalVector/toGlobalVector(partialTicks)`，嵌套 mixin 已经包含父结构转动，不需要额外代码（实机待验） |
| AI 炮塔（GV-3） | `ai/ground/gun/GroundTurretMount` | 与炮手座同入口 `taov$setYaw/Pitch`（船体系）；炮膛方向从 CBC 炮实体 `toGlobalVector(…, 0)` 读回。**CBC 子结构俯仰没有限速**（`drivePitch` 直接写），外部控制要自己限速。本卡代码未改 |
| 座椅视角 | 机械动力原生 | 轴承结构不转坐着的玩家的视角（`alignPassenger` 只给列车用），所以视线瞄准不会形成反馈 |

做不到（结构限制）：结构上的红石运行、任意方块实体 tick、其他模组方块的界面。这些只能逐个方块写适配。

## 根因（本轮修掉的）

1. 只同步一个俯仰值（`TelNestTarget/Angle`），客户端 tick 只伺服 `!yawAxis()` 的子结构 → 方位子转台在客户端永远不动（服务端在转，碰撞/交互错位）。
2. `nestRotationState` 把各轴角度相加；Create 的 `asMatrix()` 固定按 Rx(-x)·Ry(-y)·Rz(-z) 组合，而嵌套正确的是 M(子)·M(父)。当子轴在 x→y→z 顺序里排在父轴之后时就错，例如方位底座上轴为 Z 的俯仰（朝南北装的俯仰轴承）、X 轴底座上的 Y/Z 子结构。玩家站上去会被推开或穿模。最常见的 X 轴俯仰恰好是对的，所以以前看着“大多数时候正常”。
3. `parkControlled` 异轴拆装：父转向烤进了子方块，但子仍绕原世界轴转 → 两个角都非零时方块落错位。
4. 子控制器读档时用 `nbt=null` 重建，慢速、限位、目标全丢；`holdFrozen` 只是掩盖。
5. 一级 BE 写 `ord_tel_yaw/pitch` 存的是 Create 角（`yaw()/pitch()`），读回来却当世界角放进 `lastCmdYaw/Pitch` → 客户端与读档后 CBC 俯仰反号。
6. 一级转台客户端伺服乘 `ServerSpeedProvider` 并加 `clientAngleDiff/3`，转到目标附近会过冲来回抖（与雷达天线同病）。
7. 服务端每 tick 把子结构 slew 改回一级的 slew → GUI 单独设的子转台速度无效。
8. 生成/拆装/开火失败一律 `catch (Throwable ignored)`。

## 不变量（以后改代码不能破坏）

- 子结构的局部→世界只有一个定义：父∘子（`nestApplyRotation`）。渲染、碰撞（M(子)·M(父)）、`reverseRotation`、拆装都必须与它一致；改任何一处要跑 `test_tel_nest.py` 的代数校验。
- 服务端是唯一伺服权威；客户端只能跑同一伺服函数朝同步目标走，不得乘服务器速度系数、不得每 tick 拉向旧包角度（只在新包到达时比较）。
- 同步键是“座位”（子结构在父结构里的局部方块），不是实体 ID、不是轴向；新增子结构类型时同样按座位进 `writeServos`。
- 子控制器只能经 `controlFor` 创建（保证读档参数生效）；不要在别处 `new OrdinanceTelNestControl(..., null)` 后 `TEL.put`。
- `ord_tel_yaw/pitch` NBT 的含义是 Create 角，读入世界帧要过 `fromCreateYaw/Pitch`，且要在读 `TelRestYaw/TelPitchSign` 之后。
- 最多 5 级：只有一级是真 BE，由它的 tick 遍历整棵树驱动所有级。
- 拆装只按 90° 取整（Create StructureTransform 规则），异轴必须同时改子轴和角度符号。
- 失败要 `warnOnce` 留日志，不得空 catch。
- 炮手包只能由服务端从发送者的骑乘关系解析出转台，不得在包里带坐标让服务端信任；释放的玩家不能瞄准也不能开火。
- 新的结构类交互（新方块、新武器）优先挂在"机械动力没处理时"的回退点（`MixinContraptionRackInteract` 这类 RETURN 注入），不要覆盖机械动力已有的行为。
- 炮手座和已连接的 TAOV 控制器同时驱动一个转台时，后写的赢；坐上去的人可以按 O 让出。
- （11-03）一级结构的包围盒必须绕轴对称（`expandBoundsAroundAxis`）：Create 的碰撞 / 点击 / 实体搜索按实体盒算，改动 `bounds` 后必须重新扩。
- （11-03）一级 TEL 方块实体永远不认领嵌套子级（`attach` 查 `isNestedChild`）；带 `TelNestSeat` 的实体即使还不知道载具也要从 `telController` 拿到自己的控制器，不能让 Create 回退到方块实体。
- （11-03）挂点的 `worldPos`/`assemblyPos` 是组装帧坐标：任何世界搜索 / `removeBlocksFromWorld` 之前先过 `atAssemblyPose`；结构转过就不组装新一级。
- （11-03）`TEL/CBC/SEAT` 的值不得强引用键（控制器持 `WeakReference`）；拆装时每个节点（含 CBC 炮座）都清表。
- （11-03）`bakeFacing` 转方块的同时必须转 `stabilizedSubContraptions`；停放前 `stashServo` 把子级限位/慢速写回宿主方块表。

## 伸缩臂平移级（11-03，PL-011 / [BOOM-1](../../docs/ai/tasks/2026-11-03-telescopic-boom.md)）
- 扁平吊机（吊机回转座，PL-013）见 [TK-013](TK-013-crane-flat-rig.md)：本卡的吊机段（伸缩、变幅、吊钩、驱动、阻挡探测）只对旧 `ordinance_tel` 吊机成立；扁平吊机堵转不改目标。

- 树里第四种挂点 `KIND_BOOM`：同向一排 `telescopic_boom`（≤16 节）只有 TIP 节是挂点，切面 = 伸出方向。下一级是 null 轴 `ControlledContraptionEntity`，`angle` = 伸出格数 0..N；`nestSeat` 在宿主帧沿伸出方向偏移，旋转链不变（null 轴取父级旋转）。
- 不变量：
  - 臂级永远不是瞄准轴：`aimNodes`、`bakeRestPose`、`childYawAxis` 都要先排除（`boomLevel`）；竖直臂否则会被当成方位级。
  - 臂级控制器仍只经 4 个构造点；客户端在宿主未到前建的控制器由 tick 里 `makeBoom` 补绑，且不覆盖已同步的限位/速度。
  - 客户端重同步按格（0.25），不能沿用 12°。
  - 阻挡只在服务端、伸出时、伺服步之前探测；只读世界；挡住就把目标改成当前值（两端经 TEL 包一致停）。前沿块按自身方块轴在面内 3×3 内缩采样（`FACE_SAMPLES`，间距 0.45 < 格内切半径 0.5）：结构转过后角部进入的格子也探到；组装姿态下与中心采样等价（11-03 审查 B1）。
  - 拆装把臂级按偏移 0 停放（挂载物贴回臂端），`stashServo` 同样写回臂端方块表。
  - 扩展通道协议 11 起有臂键 action 3/4/5。
- 变幅铰座（`KIND_LUFF`）：转动级，轴 = 横过臂的水平轴（`luffAxis`），支点 = 铰座中心（`luffArm` = 朝向，整格）：级绕自己的座位转，座位再绕销轴公转（`nestSeat` 与 `place` 都要算这一步，否则拆装落点错格）。铰座格里的臂脚节必须画在变幅级自己的坐标系里（子级局部 −朝向 那格），和臂同一刚体才不穿模；铰座的固定件只能放在臂宽以外；`aimNodes`、`bakeRestPose` 必须排除（`luffLevel`），否则炮手视线会带着吊臂俯仰。上扬方向用 `luffUpSign`（世界轴 × 臂向量的 y 分量）判定。扩展通道 12 起有变幅键 action 6/7/8。回归：`tools/ai/test_boom_luff.py`。
- 吊钩起升级（BOOM-3，`KIND_HOIST`）：只有 `hook=true`（正下方是 `crane_hook`）的吊臂头才是挂点，切面朝下。吊钩级实体有轴（臂头朝向转 90° = 变幅轴），**实体角 = 铅垂角**：每 tick 两端在伺服之后、`followSeat` 之前按宿主姿态写（`hoistPlumb`：宿主帧里的世界上方投到轴的垂面，再用 `VecHelper.rotate` 校验方向），所以父∘子定义、渲染、碰撞、拆装都不用改；**控制器角 = 钢索长**（格，`linear()`，伺服不写实体角，存档键 `TelHoistLen`，渲染用 `lengthAt(pt)` 插值）。座位 = 臂头中心 + 导向滑轮（头帧下 6.5px）+ (9.5px + 绳长)·宿主帧里的世界下方；绳长 0、变幅 0 时正好是臂头下一格（组装位姿守卫成立）。拆装按绳长 0 停回臂头下（`place` 不用改）。下放只在服务端探测世界下方（与臂共用 `blockedAlong`）。`aimNodes`、`childYawAxis`（吊钩级是朝下的 BearingContraption）、`bakeRestPose` 都排除。级数上限 7。扩展通道 13 起有吊钩键 action 9/10/11 与抓放 12。抓货（C2，`OrdinanceTelCargoOps`）：货物级骑在吊钩级上、Y 轴角钉住（`TelCargo`，控制器只经 `OrdinanceTelNestControl.cargo` 工厂建），不瞄准；抓前逐块 BreakEvent、放前逐格 PlaceEvent，拒绝时一个方块都不动；放下走 `dropLevel`（`FLATTENING` 守卫）。回归：`tools/ai/test_crane_hook.py`。
- 机械动力驱动（KD-1，[卡](../../docs/ai/tasks/2026-11-03-kinetic-drive.md)）：一级转台背面（轴承输入面）有朝它的轴就进"传动杆模式"：无人瞄准时按 Create 轴承速率自由转（客户端用 Create 的速度系数 + 漂移修正，服务端每 40 tick 同步；只限自由转，因为没有目标可过冲），有瞄准命令（`setTargetAngle` 记 `aimUntil`，同步到客户端）时朝目标走但不超过转速给的速度——这条路径和老伺服一样**不得**乘速度系数。不接轴的转台完全走老伺服。结构里不能接传动杆，二级以上由地面"传动控制座"（`crane_drive`，一块一个通道）调 `driveChannel` 改目标 / 速度，伺服、探测、同步都不变。
- 吊 VS 载具（LIFT，[卡](../../docs/ai/tasks/2026-11-03-crane-lift.md)）：吊索存在吊钩级控制器（`TelHookLegs`，吊点 = 目标船船坞坐标），结构树不变；拉力只在被吊船的 `VsCraneLoadInducer`（物理线程跑纯类 `CraneLoadStep`），船上吊机的反力经 `DeckRegistry` 交给它的 `VsDeckInducer`；主线程 `CraneLiftOps` 每刻发布吊钩点、250 ms 不发就松。下放探测跳过本钩吊着的船（只看它下面的地面），全部吊索松弛即停放。
- 结构挂点建不出级是静默的（`assembleTelSub` 返回 null），症状是"子级 GUI 未组装、控制座找不到"。两个已知来源：① 伸缩臂整串朝向反了、臂端顶着本级挂点（0a03f46c 前的放置）——组装时 `turnReversedBooms` 在捕获方块里掉头；② 一块胶盖多级时上一级组装已丢弃胶，下一级世界搜索只得一格——比 `hub.peeled` 少就用 `ingest`，并对它 `peelHost`。挂点建不出级时日志 `[tel-nest] no level built` 记一次。
- 拉索滑轮：纯外观。配对只看根装配帧坐标（`address`），只连祖先级（`CraneCableMath.link`）；两端各用自己结构的 `toGlobalVector`。回归：`tools/ai/test_crane_cable.py`。
- 放置方向（11-03 实机：臂端铜耳贴着铰座，强力胶报"选择的方块必须是相连的"）：臂节/吊臂头不能按视线朝向——点铰座/转台朝向面时人正看着它，臂必然反向，臂端顶着铰座，两个切面相对（`isNotSupportive`），既粘不上也组不成下一级。规则：点在臂端面上续接；点在挂点切面或侧面上朝外；点在顶/底面上平放沿视线（`TelescopicBoomBlock.placedFacing`）。同日第二次实机（框选臂端 + 吊臂头仍报不相连）：吊机挂点（臂端、铰座、带钩吊臂头）改为允许跨切面上胶（`gluesAcross`，`isNotSupportive` 对它们 PASS）——Create 组装时按胶盒连块，本来就不看这个面，它只拦了框选；分级靠 `peelAll`：结构级挂点先、离锚点近的先剥，已被别的挂点剥走的挂点（更深一级）跳过并从本级列表删掉。转台和炮座仍按轴承规则不许跨面上胶。
- 回归：`tools/ai/test_telescopic_boom.py`（javac 跑纯类 + 变异、5 级树平移∘旋转代数、探测语义、源码约定）。

## 无效试法

- 只把同步频率加到每 2 tick 发整个 BE 包：俯仰能跟上，但方位子结构仍不同步，而且客户端每 tick 拿旧包角度比较，快速回转时会被拉回（旧代码就是这样）。
- 把各轴角度相加塞进 `ContraptionRotationState`：同轴嵌套正确，异轴有一半组合错（见根因 2）。

## 回归保护

- `tools/ai/test_tel_levels.py`：多级遍历的约定；24 种轴向旋转都能分解成不超过 3 个四分之一转；2 到 5 级链路拆装后每个方块都落在吸附后实时姿态显示的位置。
- `tools/ai/test_tel_gunner.py`：交互层约定，以及球形包围盒在任意父∘子旋转下都能包住子结构的数值校验。
- `tools/ai/test_tel_nest.py`：源码约定 + 旋转代数。全轴组合 360 例：M(子)·M(父) 都是 父∘子 的逆；旧的欧拉相加在“子轴排在父轴之后”的组合里全错；yawOffset 折算；异轴拆装 90° 情况全对。
- `tools/ai/test_tel_nest_review.py`（11-03）：紧盒 vs 绕轴盒在 90/180/270° 下的覆盖；静止判据；24 种旋转下 `BlockFace` 转置仍是单位面；其余为源码约定。旧代码上 15 项失败。
- 日志：`[tel-nest] <位置> failed`（每类只打一次）。

## 复发记录

- 2026-11-03 独立审查（[报告](../../docs/ai/reviews/2026-11-03-tel-nest-review.md)，[经验](../lessons/tel-nest-review.md)）：13 条发现，7 条已修（一级紧包围盒、子级被一级 BE 认领、转过后再组装吞世界、WeakHashMap 值引键泄漏、烤入旋转漏转 `stabilizedSubContraptions`、子级限位拆装后丢、火控只扫到三级），6 条低严重度留卡。实机待验。
- 2026-11-03 伸缩臂审查（[报告](../../docs/ai/reviews/2026-11-03-telescopic-boom-review.md)，BOOM-1）：8 条发现，3 条已修（阻挡探测前沿面 3×3 采样、晚绑定丢红石开关、未组装臂端 GUI 单位），5 条低留卡。不变量未破坏；实机待验。
