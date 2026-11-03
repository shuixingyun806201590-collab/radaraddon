# KD-1 转台改机械动力驱动：一级接传动杆、地面传动控制座驱动结构上各级

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已推，待审
- 来源：用户 11-03 原话："radaraddon:ordinance_tel 的操作 GUI 逻辑巨麻烦 没有机械动力一众附属 mod 方便简单 别的只需要通入转速和应力就能控制旋转和转速我们却是点 GUI 这种低级想法"。当场选定：①一级"接动力就按转速转，兼容老的"；②二级以上"地面加一个传动控制座"。
- 执行：Claude Opus 5.5 / 高（会话 session_01AcTM7PBK7ujiyuffYrC6zX）；允许替代：无
- 准入：推送 GitHub；容器无游戏库，编译由 Grok 4.6 打包时补
- 审查：Claude Fable 5.1 / 最高（应力 / 动力网络、转台伺服客户端同步、新方块与方块实体、菜单数据槽）；不是执行会话
- 基线：`integrate-20261014@ff1ccecd` + `feat/crane-hook@0a03f46c`｜分支名：`feat/kinetic-drive`（只推分支：不合整合线、不开 PR、不部署、不跑 reobfJar）
- 部署：本卡不部署｜合并后由 Grok 4.6 部署（双端同 jar 全退再进：菜单数据槽 7→9、新方块）
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)（父∘子、伺服权威、构造点 4、客户端伺服不得乘速度系数）
- 不许碰：旧 Registry ID / 旧 NBT 键 / SavedData；没接传动杆的转台行为（AI 炮塔、老存档）；协议（不新增包）

## 1 目标与玩家可见结果
- 一级转台背面（机械轴承的输入面）接上传动杆：像 Create 机械轴承一样转，转速大小决定快慢（1 RPM = 6°/s），正反转决定方向，断动力就停，消耗应力（4 SU/RPM）。时序齿轮箱"转过角度"也能用。有限位时停在限位上。
- 接着传动杆时，炮手座、CC、TAOV 控制器、AI 仍可瞄准，但不超过传动杆给的速度；没动力就瞄不动。没人瞄准 2 秒后回到跟着传动杆自由转。
- GUI：接着传动杆时不显示目标角 / 转速输入框，改显示当前 RPM 和最快角速度，限位仍可改。
- 新方块**传动控制座**（`crane_drive`）：贴着一级转台放，或贴着已连上的传动控制座放，轴向两头都能接传动杆。扳手切换驱动对象：变幅 / 伸缩 / 吊钩升降 / 二级转台；一个方块管一种，可以并排放几个。规则：转速 = 快慢（转动部件同轴承速率，伸缩 / 吊钩按 Create 活塞速率 RPM/512 格/刻）；正转 = 上扬 / 伸出 / 起升 / 正向；停转 = 停住，之后座椅按键和 GUI 照常可用。护目镜显示驱动对象、是否连上、应力。
- 没接传动杆的老转台完全不变。

## 2 已证事实
- `OrdinanceTelBlockEntity extends MechanicalBearingBlockEntity`，方块是 `MechanicalBearingBlock`：背面本来就接入动力网络，但 `getAngularSpeed` 只返回伺服步，转速被忽略；没登记应力值（冲击 0）。
- Create 0.5.1 源码（`mc1.20.1/0.5.1`）：`convertToAngular(rpm) = rpm*3/10` 度/刻；`convertToLinear = rpm/512` 格/刻；轴承客户端 `speed *= ServerSpeedProvider.get(); speed += clientAngleDiff/3`；`onSpeedChanged` 会安排组装 / 拆开（本模组覆盖掉了）；时序齿轮箱 `TURN_ANGLE` 走 `sequencedAngleLimit`。
- Create 的动力网络在移动的结构里不运行，结构上的铰座 / 臂 / 吊钩 / 二级转台无法直接接传动杆。一个动力方块只有一个转速，所以"一个方块多个面各接一根杆"做不到，改为每种部件一个方块。
- TK-005 不变量：客户端伺服不得乘服务器速度系数（根因 6：到目标附近过冲来回抖）。

## 3 设计（定死）
- 纯类 `ordnance/KineticDriveMath`：轴承 / 活塞速率、限速、自由转一步（限位）、瞄准一步（不超过转速、没动力不动）、方向。
- `OrdinanceTelBlockEntity`：`kineticDrive()` = 背面方块是 `IRotate` 且朝本块有轴（只看方块状态，两端一致）。`getAngularSpeed`：接传动杆走 `kineticStep`，否则原伺服不变。`setTargetAngle` 记 `aimUntil = 当前 + 40 tick`（所有瞄准入口都经它），客户端包同步 `TelAimUntil`。瞄准模式用 `aimStep`（客户端仍只在 >30° 时整段纠正，不乘速度系数）；自由转用 `freeStep` + Create 轴承的客户端修正，服务端每 40 tick 发一次数据防漂移。`calculateStressApplied` = 4。`onSpeedChanged` 不调父类（不自动拆装），只处理时序齿轮箱。
- 菜单：`OrdinanceTelData` 增 `KINETIC`、`RPM` 两槽（7→9）；`OrdinanceTelScreen` 按 `menu.kinetic()` 布局，开着时接上 / 拆下传动杆会重排。
- 新方块（顶层，`crane` 包）：`CraneDriveChannel`（枚举，方块状态），`CraneDriveBlock`（`RotatedPillarKineticBlock`，AXIS + CHANNEL，扳手换通道），`CraneDriveBlockEntity`（`KineticBlockEntity`，应力 4，仅服务端 tick：每 20 tick 重新找转台——贴着的 TEL，或经相贴的传动控制座最多 16 块；转速非 0 每 tick、归 0 时一次调 `OrdinanceTelNestOps.driveChannel`）。
- `OrdinanceTelNestOps.driveChannel(root, channel, rpm)`：按通道选级（变幅 = luff，伸缩 = boom，吊钩 = hoist，二级转台 = 其余转动级，不含货物）；0 = 目标设为当前；否则设速度（不超过各级上限）和目标限位（变幅按 `luffUpSign` 判上扬方向；吊钩正转收绳）。只改目标 / 速度，伺服、阻挡探测、同步都走原路。
- 渲染：Create `KineticBlockEntityRenderer` + Flywheel `ShaftInstance`（轴穿过方块，两端板开孔可见）。美术：钢壳 + 四种黄铜图标，生成脚本 `gen_telescopic_boom_art.py`。
- 明确不做：二级以上的 GUI 改造；红石 / 遥控器专用接收方块；把结构里的方块变成真正的动力方块。

## 4 验收（不许删改）
- `test_kinetic_drive`：javac 跑真实 `KineticDriveMath`（轴承 / 活塞速率与 Create 源码一致、限速、限位、没动力不动、方向），6 个变异全部被捕获；旧代码上失败（类不存在）。
- 源码约定：背面判定、两种模式、瞄准同步、应力、时序齿轮箱、不自动拆装；GUI 两槽与布局；传动控制座方块 / 方块实体 / 通道选级 / 方向规则 / 注册 / 渲染 / 资源。
- 不破坏：`test_tel_nest`（客户端伺服不过冲：瞄准与伺服路径仍不乘速度系数）、`test_tel_levels`、`test_tel_gunner`、`test_tel_nest_review`、`test_telescopic_boom`、`test_boom_luff`、`test_crane_hook`、`test_crane_cable` 全过；构造点 = 4。
- 游戏内检查项：
  1. 转台背面接传动杆 + 动力源：转台随转速转、反转换向、断开停；应力表显示消耗。
  2. 限位 -90..90：自由转停在限位上；时序齿轮箱"转 90°"转 90° 停。
  3. 接着传动杆坐炮手座瞄准：跟随视线但不超过 RPM 对应速度；断动力瞄不动；离座 2 秒后回到跟着传动杆转。
  4. GUI：接着时显示 RPM、无目标框；拆掉传动杆后恢复目标框。
  5. 传动控制座贴转台、扳手切到变幅：正转上扬、反转下俯、停转停；切伸缩 / 吊钩 / 二级转台同理；第二个控制座贴着第一个也能连上。护目镜显示连上 / 没连上。
  6. 没接传动杆的老转台、AI 炮塔行为不变；读老存档无异常。

## 5 自检
- [x] 已推送，提交号：见分支头
- [ ] 编译通过：未跑（容器无游戏库；javac 解析检查通过）
- [x] 相关测试全跑：见第 6 段
- [x] 回归测试在旧代码上失败：`test_kinetic_drive` 在旧代码上找不到 `KineticDriveMath` 直接失败；6 变异全捕获
- [x] 无吞异常：传动控制座失败走 `warnOnce("kinetic drive")`
- [x] 协议 / 存档键 / 注册 ID：新 ID `crane_drive`（方块 / 物品 / 方块实体）；转台客户端包新键 `TelAimUntil`（只在同步包）；菜单数据槽 7→9；无新网络包、协议不变
- [ ] 与整合线冲突文件：合并时核对（`OrdinanceTelBlockEntity`、`OrdinanceTelNestOps`、`OrdinanceTelData/Menu/Screen`、`ClientSetup`、`RadarAddonMod`、语言文件）
- [x] 未违反 TK-005 不变量（父∘子、伺服权威、构造点 4、瞄准 / 伺服路径不乘速度系数）

## 6 结果
- 做了：第 3 段全部。编译未跑；离线测试通过（见提交说明）；游戏待验。

## 7 风险与未知
- 已有存档里背面恰好贴着传动杆的转台会切到传动杆模式，并开始消耗应力（可能过载原网络）。
- 自由转时客户端靠 Create 轴承的方式推算 + 每 2 秒同步一次，服务器很卡时可能看到小幅跳动。
- 传动控制座和转台背面在同一网络时，转台和该通道会一起被同一转速驱动（这就是 Create 的规则，提示里写了）。
- 二级转台通道把所有二级以上的转动级（方位和俯仰）一起驱动，没有再细分。
