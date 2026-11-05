# 多级转台（ordinance_tel 五级嵌套）独立审查 + 修复（Claude Fable，11-03）

用户问"多级转台还有没有 bug"。范围：`ordnance/OrdinanceTel*`、`menu/OrdinanceTel*`、`client/OrdinanceTelRenderer`、`client/screen/OrdinanceTelScreen`、`mixin/create/MixinControlledContraptionTelNest*`、`mixin/create/MixinContraptionTelPassenger`、`mixin/cbc/MixinPocTelNestController`（约 5000 行）。基线 `integrate-20261014@05f2ca79`，分支 `fix/tel-nest-review`。容器无游戏库：**编译未跑**（javac 仅做语法级检查，6 个改动文件无语法错误），离线测试通过，游戏待验。

撤回检查：54eb37e1 撤回平移级后，源码 / 资源 / 测试里无 `KIND_LINEAR`、塔吊、平移级残留；`OrdinanceTelNestHub` 只剩 KIND 1/2/3，mixin 注册四条齐全。本仓库为浅克隆，历史提交本身不可见，只能核对现状。

## 发现（严重度 / 位置 / 触发路径 / 状态）

| # | 严重度 | 位置（修后行号） | 触发 → 错误 | 状态 |
|---|---|---|---|---|
| R1 | 高 | `OrdinanceTelContraption.rebuildBounds` L114（原来只 `minmax+inflate(1)`） | 一级组装 `assemble()` → `peelAndPrepare` → `rebuildBounds` 用紧包围盒覆盖了 `BearingContraption.assemble` 的 `expandBoundsAroundAxis`。Create 的实体碰撞（`ContraptionCollider` 只找 `getBoundingBox().inflate(2)` 内的实体）、点击射线、`remountSaved` 都按实体盒算，而盒不随转动变 → 长条发射架转 90° 后远端的玩家掉下去 / 点不到挂架 / 不被推开。读档的旧结构也带着紧盒 | 已修：`rebuildBounds` 与 `readNBT` 后重新 `expandBoundsAroundAxis(getFacing().getAxis())` |
| R2 | 高 | `OrdinanceTelNestOps.telController` L2032、`OrdinanceTelBlockEntity.attach` L675 | 子级实体的 `controllerPos` 就是一级 TEL 方块。客户端进图 / 区块重载时子级 spawn 包先于一级或先于 `SetPassengers` 到达：`ridingTel` 因 `getVehicle()==null` 为假 → 我们的 mixin 返回 null → Create 回退到方块实体 → `MechanicalBearingBlockEntity.attach(child)` 把子级当成自己的结构并拖到轴承锚点；之后真正的一级实体被 `attach` 守卫永久拒绝 → 一级在客户端不转、子级被一级伺服驱动 | 已修：`telController` 对带座位标记（`TelNestSeat`）的实体也给自己的控制器；`attach` 拒绝 `isNestedChild` |
| R3 | 高 | `assembleTelSub` L1117、`spawnCbc` L1159（`hubFromParent` L2010 的 `worldPos` 是组装帧坐标） | 结构转过之后再右键未组装的子 TEL 方块 / GUI 设目标触发 `nestAssemble` / 瞄准时 `ensureNestedDriven` 对失败挂点重试：`front`、`assemblyPos` 都是组装时的世界坐标，此时那里可能是甲板、地面或旁边另一座炮 → `live.assemble` 吞世界方块；`ingest` 路径的 `removeBlocksFromWorld` 也按组装帧位置清空（Create 对不匹配方块仍置空气） | 已修：`atAssemblyPose(host, local)`（挂点现世界中心与组装帧中心差 < 1 cm）不满足就不碰世界；**须回零后再组装新一级** |
| R4 | 中 | `OrdinanceTelNestControl` L29、`OrdinanceTelCbcControl`、`disassembleRiders` L2408 | `TEL/CBC` 是 `WeakHashMap<Entity,…>`，但值 `OrdinanceTelNestControl.entity` / `OrdinanceTelCbcControl.poce` 强引用键 → 条目永不回收；每次区块卸载/重载都生成新实体，旧实体（连同整张方块表与 BE）泄漏；`disassembleRiders` 只对 CCE 清表，CBC 炮座条目也留下 | 已修：两控制器改 `WeakReference`；拆装时对每个节点都清 TEL/CBC/SEAT |
| R5 | 中 | `bakeFacing` L2564（新增 L2603 段） | 二级以上宿主带 CBC 炮座且宿主停放角非 0：`bakeFacing` 转了方块，没转 `stabilizedSubContraptions`；宿主 `disassemble()` 时 Create 把 `OrientedContraptionEntity` 乘客摆到 `transform.apply(getConnectedPos())` = 锚点 + 未烤的座位 → 炮座落到离炮座方块一格以上的位置 | 已修：按同一 `StructureTransform` 转 `BlockFace`（pos 与 connectedPos 各转，再求朝向） |
| R6 | 中 | `disassembleRiders`/新 `stashServo` L2427 | 子级 GUI 设的限位 / 慢速只活在控制器里；拆装后宿主放回的子 TEL 方块仍是宿主组装时抓到的旧 NBT → 重装限位/慢速回到旧值 | 已修：停放前把 TelTarget/TelSlew/TelMin/TelMax 写进宿主方块表里的挂点方块（只用既有 BE 键，不加新键）；目标仍按现有 `snapTo(0)` 重置 |
| R7 | 低 | `OrdinanceTelFcr.firstPoce` L99 | 手写"一级→乘客→乘客"两层循环，火控找防空/弹道炮座到第 3 级为止（违反 TK-005 不变量） | 已修：改 `tree(moved)` |
| R8 | 低 | `OrdinanceTelNestOps.servoSignature` L1504 | 有 CBC 炮座时把 `tel.pitch()`（实际角而非指令）混进签名 → 俯仰子级每转一刻都重发 BE 包（每 2 tick 一包）。无子级时这一项是把 CBC 俯仰指令送到客户端的唯一通道，不能直接删 | 未修（性能，不是错误）；改法：无俯仰子级时哈希 `lastCmdPitch`，有子级时跳过 |
| R9 | 低 | `OrdinanceTelGunner` L35-36 | `RELEASED`/`LAST_FIRE` 静态表不随下线/停服清理；客户端重新入座会发 TAKE，所以只是残留不是误动作 | 未修；可按 `AiFeud` 的 `ServerStoppedEvent` 模式清 |
| R10 | 低 | `nestSetTarget` L1781 等 | 对**未组装**挂点的 GUI 设置写进 `hub.nbt`（构造时 `copy()`），拆装后丢失 | 未修；需要时与 R6 同法写进方块表 |
| R11 | 低 | `nestDisassemble` L1872 | 子级 GUI 的"拆解"按钮恒返回 false（界面有按钮无功能） | 未修（设计空缺，需要先定义单级拆解语义） |
| R12 | 低 | `bakeFacing` L2594 | `tx.apply(be)` 只转了 `presentBlockEntities` 实例，Create 放回时用的是 `info.nbt()` 重新 load 再按（已为零的）transform 转 → `ITransformableBlockEntity` 类方块（Create 轴承/带等）内部朝向不随烤入旋转 | 未修；需要 `NBTProcessors`/`be.saveWithFullMetadata()` 回写 nbt，待实机确认是否有影响 |
| R13 | 低 | `OrdinanceTelNestControl.load` L65 | 无 `contains` 检查，`TelMin/TelMax` 缺失时会设成 [0,0] 冻住；现有调用链实际到不了（`readAdditional` 只在实体创建时跑，此时控制器尚不存在） | 未修 |

另核对无问题的点：旋转合成（父∘子，渲染/碰撞/逆变换三处一致，`test_tel_nest` 360 例）；flatten 的整数矩阵与 Create `rotateCentered` 对整数格一致；客户端伺服只在新包且偏差 > 12° 时纠正；炮手包无坐标、只认发送者骑乘关系、4 tick 限速；菜单 `clickMenuButton` 参数全部夹限、`stillValid` 12 格；渲染 mixin 在 `ridingTel` 后才取 `getVehicle()`，无空指针；每 tick 树遍历 ≤ 8 次、节点 ≤ 5 级，开销可忽略。

## 待实机确认
1. R2 的触发顺序（客户端先收到子级 spawn）在实机出现频率；修后进图 / 远离再回来，一级与各级都应继续转。
2. R3 的"回零再组装"是否影响现有玩法：转台转过后右键未组装子 TEL 现在**不做任何事**（无提示）。
3. R12：带 Create 可变方向方块实体的子级拆装后朝向。
4. 停放角度：Create 的 `addBlocksToWorld` 会破坏目标位置已有方块；嵌套层叠拆装时若实时姿态互相穿插，落地会互相顶掉（代数上不穿插就不会发生）。
5. CBC 炮座俯仰非 0 时随宿主拆装（本次未改，TK-005 原本就写"只摆位置和方位角"）。
6. `bindPos`/`isSecondaryTel`（`NavalFcSlewBridgeInner` 每次驱动都调）对墙装俯仰 TEL 会做 24 格 BE 扫描 + `discoverHubs` BFS，多台时的开销。

## 游戏内复测步骤
1. 建一级 Y 轴 TEL + 单侧 15 格长发射臂（不对称）→ 组装 → 转 90° → 站在臂末端应被带着走、能右键臂上挂架（R1）。读旧档同样检查。
2. 一级上放俯仰 TEL（二级）、二级上再放 Y 轴 TEL（三级）、三级上放 CBC 炮座，直到五级 → 组装 → 各级 GUI 设不同目标 → 远离 300 格再回来 / 重进世界：每级继续转、无一级停转（R2）。
3. 二级 GUI 设限位 ±30、慢速 10 → 整体拆装 → 子 TEL 方块 NBT 应带这些值 → 重装后 GUI 显示同值（R6）。
4. 三级宿主停在 90° 附近带 CBC 炮座 → 拆装 → 炮座方块与炮管连在一起落地（R5）。
5. 一级转到 45° 后右键一个未组装子 TEL 方块：不应吞周围方块；回零后右键应正常组装（R3）。
6. 连续 20 次区块卸载/重载后看 `jmap -histo | grep OrdinanceTelNestControl`，数量应等于存活子级数（R4）。

## 验证
- `python tools/ai/test_tel_nest_review.py`（新，24 项；旧代码上 15 项失败）、`test_tel_nest` 28、`test_tel_levels` 27、`test_tel_gunner` 25 全过；`test_gal_tutorials`、`test_ground_blueprint`（引用 OrdinanceTel 的回归）见提交说明。
- `python tools/ai/workspace.py check` 通过。
- 未改 Registry ID / 旧 NBT 键 / SavedData / 协议。
