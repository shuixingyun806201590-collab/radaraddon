# LIFT 吊钩吊 VS 载具：拉索挂钩、钢索物理、伪碰撞、应力

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：L1/L2/L3 已推，待审 + 游戏内验（见第 6 段）
- 来源：策划卡 [PL-012](../plans/PL-012-crane-lift-vs-ship-20261103.md)（用户 11-03 拍板原话见第 7 段）
- 执行：Claude Opus 5.5 / 高（会话 session_01AcTM7PBK7ujiyuffYrC6zX）；允许替代：无
- 准入：推送 GitHub；容器无游戏库，编译由 Grok 4.6 打包时补
- 审查：Claude Fable 5.1 / 最高（VS 物理双体、物理线程、存档新键、跨船渲染）；不是执行会话
- 基线：`feat/kinetic-drive@fd8190b7`（含 BOOM-3 / KD-1）｜分支名：`feat/crane-lift-vs`（只推分支）
- 部署：本卡不部署｜合并后由 Grok 4.6 部署（双端同 jar）
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)；VS 规则 `.cursor/rules/vs-physics.mdc`；经验 [甲板弹射](../../../工作经验/lessons/emals-deck.md)、[阻拦索](../../../工作经验/lessons/arresting-gear.md)
- 不许碰：旧 Registry ID / 旧 NBT 键 / SavedData；VS 查船 / 施力只走 `VsPhysics`；协议（不加包）

## 1 目标与玩家可见结果
- 右键结构上的吊钩：拉出一根吊索（带微物理，垂着跟手）；右键任意 VS 载具上的方块：挂上（最多 4 根 = 四点吊索）；再右键吊钩收回手上的索；潜行右键吊钩或座椅 M：松开全部吊索（没有吊索时仍是 C2 抓 / 放方块）。
- 起升 / 回转 / 变幅 / 伸缩：载具被吊起跟着走、会摆；船上吊机受反作用力（被压低、侧倾）。没有重量上限；用传动控制座升降时应力随载荷少量增加。
- 被吊载具撞进吊臂 / 吊钩（Create 结构）时被推开，不穿过去卡在一起；钢索拉力相对载重封顶，不把两条船硬拽进彼此。
- 吊钩下放碰到 VS 载具 / 地面会停（船上吊机也是）。

## 2 已证事实
- 见 PL-012 第 2、3 段：结构与船无碰撞；吊钩 20 Hz 更新；两船力必须成对；船上吊机的探测在船坞里取样看不见地面；`VsPhysics.mass` 恒 100 t，用 `inertiaMass`；物理线程不能射线；`DeckRegistry` / `VsDeckInducer` 已提供"船快照 + 反作用力"通道；`ArrestSheaveRenderer.lockedVertex` 已有跨船渲染变换。
- 客户端右键方块事件取消后，1.20.1 仍会把交互包发给服务端（`startPrediction` 无条件建包），所以客户端取消只是不做本地预测。

## 3 设计（定死）
### L1 挂钩交互（不施力）
- 顶层类（`crane` 包）：`CraneRopeLeg`（吊点 = 目标船船坞坐标 + 索长，NBT）、`CraneRopeOps`（服务端：拉索 / 挂上 / 收回 / 松开、校验、同步）、`client/CraneRopeClient` + `client/CraneRopeSim`（微物理绳：节点 + 重力 + 长度约束，纯视觉）。
- 存放：吊索在吊钩级控制器上（`OrdinanceTelNestControl.ropes()`），随子实体存档新键 `TelHookLegs`；手里拉着的索只在内存（掉线 / 走远 32 格 / 换维度就收回）。同步：一级转台客户端包新键 `TelHookRopes`（每个吊钩：吊索列表 + 拉索玩家），变化时 `sendData`。
- 校验：目标必须是 VS 船且不是吊机所在的船；挂时吊钩到吊点 ≤ 24 格；每钩 ≤ 4 根。
- 下放探测：吊钩级及其下各级底面采样点换到世界（船上吊机经 `VsPhysics.pointToWorld`），沿世界下方用 `WorldShipRayClip.clip`（跳过吊机所在船）查地面与船，碰到即停。
- 渲染：在一级转台渲染器里画；吊点：船坞坐标 → B 渲染变换 → 世界 →（船上吊机）A 渲染变换的逆；拉着的索到玩家手。
### L2 钢索物理 + 伪碰撞
- 被吊船挂 `ShipForcesInducer`（`VsCraneLoadInducer`）：每根索只拉不推，T = k·伸长 + c·伸长速度，k、c 按折合质量（地面吊机 = mB）与 ω = 2π·1.2 Hz、ζ = 0.8；力加在吊点（产生力矩）；横向弱阻尼 ζ ≈ 0.1；T ≤ 4 倍载重（稳定封顶，不是起重上限）。
- 吊钩点：主线程每刻发布（地面：世界点 + 速度；船上：A 船坞点 + 速度 + A id），物理线程外推；船上吊机反力 −T 经 `DeckRegistry.addReaction` 交给 A 的 `VsDeckInducer`。
- 唤醒 / 防冻：挂上时 `VsPhysics.wake` + `ShipQosManager.unfreezeShip`；挂着期间不冻。
- 伪碰撞：主线程每刻把吊机各级方块（限被吊船世界包围盒附近）中心换到世界，查被吊船体素；重叠就沿"方块中心 → 被吊船质心"方向发布推开力（随重叠数增大、带阻尼），由 L2 inducer 施加。
### L3 应力
- 传动控制座吊钩通道的应力 = 基础 4 SU/RPM + 载重项（每 10 t 加 0.25 SU/RPM，动态更新），无上限。
- 明确不做：吊索与世界方块 / 别的船的碰撞（绳子穿模只是画面）；绑扎固定；VS 原生约束。

## 4 验收（不许删改）
- L1：`test_crane_lift`：吊索数据存读、校验（不是船 / 本船 / 太远 / 超 4 根）、同步键、交互入口（右键 / 潜行 / M）、下放世界探测接线、渲染跨船变换、微物理绳纯类（javac：长度约束收敛、两端钉住、松弛下垂、绷直成直线）；变异捕获。
- L2：离线双体 / 三体仿真（地面吊机 100 t；2000 t 吊机船吊 300 t；质量比 1:10–10:1；着地变松；急停）：不发散、动量守恒（反力）、静载伸长约 0.17 m、摆动衰减；伪碰撞把穿入的载具推出；拉力封顶。
- L3：应力随载重增加且增量小（100 t 时增加 ≤ 2.5 SU/RPM）。
- 不破坏：转台 / 吊机 / 动力全部测试；构造点 = 4。
- 游戏内检查项：拉索、挂上、收回、松开；地面吊机吊小飞机；船上吊机吊小艇（吊机船侧倾）；吊起后回转 / 变幅；把载具放回地面 / 甲板钢索变松；被吊载具撞吊臂被推开不卡住；存档重进吊索还在；吊机拆装前自动松开。

## 5 自检
- [x] 已推送，提交号：L1 `fe05ca1f`、L2 `0f7e02fc`、L3 见分支 `feat/crane-lift-vs` 头
- [ ] 编译通过：未跑（容器无游戏库，仅 javac 语法检查）
- [x] 相关测试全跑：crane_lift 76、crane_hook 93、crane_cable 65、boom_luff 54、telescopic 195、kinetic 61、tel_* 104、rack_launch_seat、deck/arrest/emals 全过
- [x] 回归测试在旧代码上失败（新类 / 接线缺失即失败；纯类变异全捕获）
- [x] 无吞异常（`warnLift` / `warnDrive` / inducer 前 5 次记日志）；新静态表清理（玩家下线 / 换维度、服务器停）
- [x] 协议 / 存档键 / 注册 ID：新键 `TelHookLegs`（子实体）、`TelHookRopes`（客户端包）；无新 ID、无新包
- [x] 未违反 TK-005 不变量与 VS 规则（结构树不变；查船 / 施力 / 唤醒只走 `VsPhysics` 与 inducer）

## 6 结果
- L1 `fe05ca1f`：拉索 / 挂上 / 收回 / 松开、存档 `TelHookLegs`、同步 `TelHookRopes`、下放世界探测、跨船渲染、微物理绳。
- L2：`CraneRopeMath`（纯数学）+ `vs2/CraneLoadStep`（纯一步，离线仿真直接跑它）+ `VsCraneLoadInducer`（被吊船，瞬态 attachment）+ `CraneLoadRegistry`（250 ms 过期）+ `crane/CraneLiftOps`（主线程每刻发布 / 撤回、伪碰撞采样 ≤768 块、`loadResting` 着地停放）。离线仿真：1 t–10 000 t 静载伸长 g/ω²、摆动衰减、起吊 6 m、急停封顶、着地零拉力、伪碰撞推出、吊机船质量比 0.2/1/10（下沉 ≈ mB·g/kb、侧倾方向对、收敛）；8 个变异全捕获。
- 偏差（说明）：手动冻结 / 非法隔离的船不解冻（项目规则 `mayClearStatic`：施力路径不清手动冻结）；QoS 自动冻结由每刻 `VsPhysics.wake` 立即解开。
- L3：`KineticDriveMath.driveStress`（4 + 0.25 SU/RPM 每 10 t，无上限；100 t = 6.5）；传动控制座每秒刷新，吊钩通道按 `CraneLiftOps.liftedMass`（真实惯性质量、每船一次、着地不算），变化 >5% 才 `updateStressFor`；客户端护目镜读同步的 `lastStressApplied`。提示文字已注明。
- 编译：未跑（容器无游戏库，仅 javac 语法检查）；运行：待验（第 4 段游戏内检查项）。

## 7 风险与未知
- 物理线程与主线程的吊钩点外推误差（吊钩急停）会造成短促拉力尖峰：c 项与封顶限制。
- 伪碰撞只用吊机方块中心采样，细长部件（钢索本身）不参与。
