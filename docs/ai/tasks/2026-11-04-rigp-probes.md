# RIG-P 扁平吊机：RIG-1～5 的探针

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1：修后可开工；第 8 段 1–8 已补进本卡，不再审一轮）
- 来源：用户 11-04："做吧 rig4和5都做了 然后插入rig12345的探针"；11-03："反正代码肯定有问题 你打了探针没有？我发你log有用吗"
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话
- 基线：RIG-5 代码之后的 `feat/crane-rig`，开工时在第 5 段写死提交号（审查 5）｜分支名：`feat/crane-rig`
- 部署：经 `integrate-*` 由 Grok 4.6 部署
- 相关：[RIG-1](2026-11-04-rig1-assembly.md)～[RIG-5](2026-11-04-rig5-lift.md)；旧 LIFT 探针（`CraneLiftOps.probe`、`OrdinanceTelNestOps.probeStop`，`[crane-probe]`）
- 不许碰：旧 `[crane-probe]` 行的格式（只读参考）；`CraneDriveBlockEntity` / `CraneRopeOps` / `CraneLiftOps` 的 `ordinance_tel` 分支不加探针（审查 5）；不加新包、新存档键、新 ID。

## 1 目标
用户实机出问题时，把 `latest.log`（服务端）和客户端日志发过来，就能从 `[crane-rig]` 行看出：
- 组装切成了什么；
- 关节在被谁指挥、走到哪；
- 客户端有没有被拉回；
- 传动控制座和应力是什么状态；
- 为什么停住；
- 吊索和载具受力怎样。

不用再猜。探针只读，不改任何行为；平时不刷屏。

## 2 已证事实
- 旧探针（LIFT、伸缩臂）：`[crane-probe]` 前缀，按实体每 40 tick 一行，或事件触发每 2 秒最多一行（`probeStop`）。用户发过日志、按它定位过问题（LIFT 卡第 6 段）。
- RIG-0 已有 `[crane-rig] spike …` 每 100 tick 一行（`CraneRigSpike`），`warnOnce`。
- 回转座服务端每 tick 的顺序（RIG-2～5）：`drive()` → 探测 → 伺服步进 → 运动学 → 摆位 → 起吊。同步只经 `commanded()` 与动中 40 tick、停下、组装、拆回（RIG-2 第 3 段）。

## 3 设计（定死）
### 总则：`crane/rig/CraneRigProbeLog`（顶层类；RIG-4 建，RIG-5 加 `rope` / `lift`，本卡补齐，审查 5）
- **纯类只返回事实**（审查 1）：`CraneRigServo`、`CraneRigKinematics`、`CraneRigDrive`、`CraneRigProbeMath` 由离线 javac 直编，不许带日志。`resync` 返回被重取关节的位掩码；探测返回 `Result`。日志只在回转座、部件实体、渲染器、命令、组装器里打。
- **本类只持**开关、`WARNED` 与格式器。限频与计数状态都是回转座、实体、渲染器上的**字段**（`jointsLogTick`、`resyncLogTick` + `resyncSkipped`、`stallLogTick[]`、`claimLogged` 等，审查 2）。
- **先判开关和限频，再拼字符串**（审查 7）。探针调用不带 `sendData` / `commanded` / `setChanged`。
- 一行一条，前缀 `[crane-rig]`，接着是话题词（`assemble`、`disassemble`、`claim`、`joints`、`resync`、`drive`、`stall`、`rope`、`lift`、`render`），再接回转座坐标（船上是船坞坐标，另带船 id）。
- 数字统一 `Locale.ROOT`，角度 1 位小数，长度 3 位小数，坐标 2 位小数。
- **限频**：
  - 事件类（组装、拆回、命令、堵转、挂索）每次都记，它们本身就稀；
  - 周期类（动中、吊重）每个回转座每 40 tick 最多一行；
  - 客户端纠正每个回转座每 2 秒最多一行，多出来的计数放进下一行。
- **开关**：`/radar_crane_rig probe on|off`（权限 2），默认开，只管本类，旧 `[crane-probe]` 不受影响。服务端静态值、不存档，重启回默认开。多人时客户端探针恒开（客户端执行不到服务端命令），单机（同一 JVM）跟着开关（审查 3）。
- **清理**（审查 3）：开关与 `WARNED` 在 `CraneRigSpike.onServerStopped` 复位；渲染器的"只记一次"集合（按实体 id）放渲染器静态，在客户端登出、`LevelEvent.Unload` 时清。
- 探针的任何异常只记一次（`warnOnce`），不影响吊机。

### 各卡的探针点
1. **组装**（RIG-1，`CraneRigAssembler`；现有 info 级的"掉头臂节"行搬进本类的 `assemble` 话题、受开关；warn 级的保留，审查 6）：
   - 成功：方块数、胶数、掉头臂节数；每个部件的序号、类型、父、转心（相对回转座）、方块数、`Up`、最大滑出；
   - 失败：原因与位置（`layoutError`），或 Create 自己的 `AssemblyException` 文本。
2. **拆回**（RIG-1/2）：吸附后的回转角；在场 / 缺件 / 丢件各列哪几行；每个部件的拆回 anchor；被拒（`parts_missing`）也记。
3. **认领与孤儿**（RIG-1）：每个部件在本会话里第一次被认领时一行（服务端和客户端各一行，注明哪端）；孤儿拆回改为探针行（原 `warnOnce` 保留）。
4. **关节**（RIG-2）：
   - `commanded(source)`（审查 4）：一行列**全部**关节（≤ 8 行的值、目标、速度、限位、堵转），不做前后对比；来源由调用方传：`command` / `drive` / `stall` / `clear` / `lift` / `assemble` / `disassemble`；
   - 动中每 40 tick 一行全部关节；停下时一行。
5. **客户端纠正**（RIG-2，客户端日志）：按 `resync` 返回的位掩码，记拉回了哪些关节、客户端值、服务端值、阈值（`threshold(i)`）；每个回转座 2 秒最多一行，多出来的次数放进计数字段、写进下一行；心跳停步开始和结束。
6. **驱动**（RIG-3）：
   - 回转座：每个源的转速变化（旧 → 新，来自背面轴还是控制座，`axisSign`）；
   - 传动控制座：连接对象变化（无 / 转台 / 回转座坐标）、通道、应力冲击值变化。
7. **堵转**（RIG-4）：关节、停在哪、本想去哪、原因（方块 ID 与坐标 / 结构 / 船 id / 落地）、本次探测用时（微秒）、样本数、射线数；解堵时一行（堵了多少 tick）。同一关节每 2 秒最多一行。
8. **吊索与起吊**（RIG-5）：
   - 拉出、收回、挂上（载具 id、索长）、松开、脱手；
   - 有吊索的吊钩每 40 tick 一行：内容同旧 LIFT 探针（钩点世界坐标、吊机船、载具、质量、冻结、每根索的索长 / 弦长 / 伸长 / 挂点、物理线程最近一次的数据 `probeOf`）；
   - 收紧开始和停止；落地。
9. **渲染**（RIG-2/5，客户端）：渲染器找不到回转座或部件表、什么都没画时，每个部件只记一次。

### 明确不做
游戏内显示（护目镜、HUD）；把探针写进文件以外的地方；改旧 `[crane-probe]`。

## 4 验收（不许删改）
### 离线
`tools/ai/test_crane_rig_probes.py`（源码检查）：
1. 第 3 段 1–9 每个探针点都在对应的类里，带 `[crane-rig]` 前缀和话题词。
2. 周期类都有 40 tick 限频，客户端纠正 2 秒限频，堵转每关节 2 秒限频。
3. 探针都在开关之后。
4. 探针不改状态（审查 2）：探针方法体只调用 `LOG`、`String` / `StringBuilder` / 格式化和参数的 getter，不出现正则 `\bset[A-Z]\w*\(`、`\.put\(`、`sendData`、`commanded`、`setChanged`、`entityData.set`；检查本身用一个插了 `setTarget` 的变异副本验证它会报错。限频字段的写入在探针方法之外。
5. 探针异常只记一次，不外抛。
6. `test_crane_rig*`、`test_kinetic_drive`、`test_crane_lift`、`test_log1_server_log` 全过（新日志不触发 LOG-1 的服务端日志规则；若触发，按该测试的允许表登记并写明理由）。

### 游戏内（编译 / 实机执行者）
- **硬项**：
  1. 装、动、堵、吊、拆各做一次：`latest.log` 里每一步都有对应的 `[crane-rig]` 行，内容能对上实际发生的事。
  2. 吊机静止时（装好但不动、没吊东西）一分钟内没有周期行。
  3. `/radar_crane_rig probe off` 后不再出 info 级 `[crane-rig]` 行（warn 级与 RIG-0 的 spike 行除外，审查 6），`on` 恢复。
- **软项**：日志量（吊着车动一分钟大约多少行）。

## 5 自检
- [x] 基线（开工时写死）：`feat/crane-rig@6995ae5b4`（RIG-5 代码）
- [x] 已推送，提交号：基线之后的 RIG-P 代码提交（`feat/crane-rig`）
- [ ] 编译通过（Grok 4.7）
- [x] 相关测试全跑
- [x] 无吞异常（探针自己的异常 `warnOnce`）
- [x] 协议 / 存档键 / 注册 ID：无
- [x] 流程：本卡审过之前不推代码（审后卡 e6742d932 推送后才写代码）

## 6 结果
- 代码（Opus，`feat/crane-rig`）：
  - `CraneRigProbeLog`（RIG-4 建）补齐话题：`assemble`、`disassemble`、`claim`、`joints`、`resync`、`drive`、`stall`、`clear`、`rope`、`lift`、`render`；只持开关、`WARNED` 与格式器；
  - 回转座：`commanded(source)` 一行列全部关节（来源 command / drive / probe / rope / lift），动中 40 tick 与停下各一行，起吊收紧那类同步按 40 tick 限频；驱动源转速变化一行；客户端按 `resync` 的位掩码记纠正（2 秒一行、其余计数）、心跳停步开始 / 结束；
  - 组装器：成功一行（方块、胶、掉头臂节、各部件），失败一行（原因或 Create 的文本）；原来"掉头臂节"的 info 行并进这一行；拆回一行（吸附角、在场 / 缺件 / 丢件、各部件落点、被拒也记）；
  - 部件：本会话首次被认领一行（分端，字段记），孤儿一行（原 `warnOnce` 保留）；
  - 传动控制座：只在连接对象涉及回转座时记连接变化，回转座吊钩通道应力变化一行；`ordinance_tel` 分支不加；
  - 起吊：收紧开始 / 停止；`lift` 行在 RIG-5 已有；
  - 渲染器：找不到回转座或部件表时每个部件只记一次，客户端登出、世界卸载时清；
  - `CraneRigServo.resync` 返回位掩码（纯类不带日志）；
  - 命令 `/radar_crane_rig probe on|off`。
- 离线：
  - `test_crane_rig_probes` 42 项全过（各探针点、限频、开关在前、探针方法只读只写日志（用插了 `setTarget` 的变异副本验证检查有效）、纯类无日志、info 行只在探针类、旧分支无探针）；
  - 本卡翻转的已推断言按新写法改：`commanded()` → `commanded(source)`（四处检查）、组装失败走 `failed(...)`、拆回拒绝用 `refused`、心跳写法；条目保留；
  - `test_crane_rig*`、`test_kinetic_drive`、`test_crane_lift` / `hook` / `cable`、`test_telescopic_boom`、`test_boom_luff`、`test_log1_server_log` 全过；解析级检查抓到并修了一处重复局部变量（`read()` 里的 `before`）。
- 编译：未跑（容器无游戏库，只做了解析级检查），待 Grok 4.7；运行：待验（第 4 段游戏内各项）。

## 7 风险与未知
- **日志量**：吊着车动时每个吊钩每 2 秒一行，加上关节一行，长时间作业日志会变长。限频不够时，按用户反馈调成 100 tick。
- **客户端日志**：纠正与渲染两类只在客户端日志里，用户要两份都发。

## 8 审查结论
审卡：Claude Fable 5.1 / 最高，2026-11-04。证据：本仓 @290d1b925 `CraneRigSpike.register/onLevelTick/onServerStopped/warnOnce`（:120–137、:197–231、:272–282，已有 `[crane-rig] spike` 每 100 tick 与 `WARNED`）、`CraneBaseBlockEntity.bind/drive/commanded/tick/read`（:93–105、:163–177、:219–223、:265–305、:356–386）、`CraneRigAssembler`（已有不受开关的 `[crane-rig]` info / warn 行 :88、:166）、`CraneRigPart.load`（:74 `warnOnce`）、`CraneRigCommands`；旧探针 `CraneLiftOps.probe`（:185–225，`(gt + id) % 40`）、`OrdinanceTelNestOps.probeStop`（:2187–2195，每级 40 tick）；`tools/ai/test_log1_server_log.py`（规则 = 服务端类不引 `Minecraft` / `PoseStack` / `RenderType`、预载表不含客户端类；不看日志内容）、`test_crane_rig_assembly.py:80/121`（tick 顺序与 `sendData();` 计数 = 4 的断言）；离线套件实跑同 RIG-4 第 8 段。代码未写。

**结论：修后可开工。** 探针点覆盖用户 11-03/11-04 的排查需要，限频口径与旧 `[crane-probe]` 一致，开关与 LOG-1 规则不冲突；但纯类（离线 javac 直接编）不能带日志（1），"探针不改状态"的源码检查按现在的写法不可行（2），静态限频表的清理与开关语义没定（3），探针点 4 的"变动的关节"要前后快照（4），卡的顺序与 RIG-4/5 已写的探针行会打架（5）。1–6 补进 §3/§4 后直接开工，不必再审一轮。

### 核对通过（简记）
- **探针点**：1–9 分别对应组装切分、谁在指挥、客户端拉回、驱动 / 应力、为何停、吊索受力，正是用户 11-03"打了探针没有"要的；事件类每次、周期类 40 tick、纠正 2 s、堵转每关节 2 s，与 `CraneLiftOps.probe` / `probeStop` 同口径。静止时无周期行：驱动幂等不出 `commanded()`（RIG-3 已核），`moving()` 为假不发包，吊钩无吊索不出 `lift` 行 → 硬项 2 可成立。
- **LOG-1**：规则只查类引用。`CraneRigProbeLog` 只收字符串 / 数字，不引客户端类；纠正与渲染两类探针从 `client/` 下的类调用 → 不触发；不需要进预载表。
- **前缀**：`[crane-rig]` 与 RIG-0 spike 行、命令回显共用，日志里以话题词区分，可接受；旧 `[crane-probe]` 不碰。
- **卡头**：执行 Opus 5.5 / 审 Fable 5.1 / 编译实机 Grok 4.7 / 部署 Grok 4.6 合 ROSTER；无新包 / 键 / ID。

### 问题（问题 → 依据 → 改法）
1. **（高）纯类不能带日志** → 离线 harness 用 javac 直接编 `CraneRigServo` / `Kinematics` / `Drive` / RIG-4 的 `ProbeMath`（无 slf4j、无 MC 类）；探针点 5（`resync` 拉回了哪个关节、阈值）若写进 `CraneRigServo.resync`，或点 7 写进纯探测数学，离线全部编不过。→ §3 写死"纯类只返回事实"：`CraneRigServo.resync` 返回被重取关节的位掩码（或填 `int[]`），阈值用现有 `threshold(i)`；RIG-4 的 `CraneRigProbe.blockedWhy` 返回 `Result`（RIG-4 审查 3）；日志只在 BE / 实体 / 渲染器 / 命令里打。
2. **（中）"探针不改状态"的源码检查定义不可行** → "没有 `set`、`put`"子串会命中 `offset`、`reset`、`StringBuilder`；而限频必然写 `lastTick = gt`。→ 限频 / 计数状态放在 BE、实体、渲染器的**字段**（`jointsLogTick`、`resyncLogTick` + `resyncSkipped`、`claimLogged`），`CraneRigProbeLog` 只持开关、`WARNED` 和格式器；检查改为"探针方法体只调用 `LOG`、`String` / `StringBuilder` / 格式化和参数的 getter；不出现 `\bset[A-Z]\w*\(`、`\.put(`、`sendData`、`commanded`、`setChanged`、`entityData.set`"，并对一个加了 `setTarget` 的变异副本必须报错。
3. **（中）静态状态与开关语义** → REVIEW §4：按坐标 / UUID 键的静态表要在 `ServerStoppedEvent` / `LevelEvent.Unload` 清；客户端的 once 集合在断开 / 换世界清。放进字段就不存在这问题；仍是静态的（开关、`WARNED`）挂到 `CraneRigSpike.onServerStopped`（`WARNED` 那里已清）。开关：服务端静态、不存档、重启回默认开——写明；多人时客户端探针**恒开**（客户端执行不到服务端命令），只有单机（同 JVM）跟着开关——§3"客户端执行同名子命令无效"改成这句。
4. **（中）探针点 4"变动的关节"要前后快照** → `drive()` 对 4 个源各 `apply` 后只 `commanded()` 一次（BE:166–176），没有"哪几个变了"的信息。→ `commanded(String source)` 一行列**全部**关节（≤ 8 行：值 / 目标 / 速度 / 限位 / stall），不做 diff；来源由调用方传（`command` / `drive` / `stall` / `clear` / `lift` / `assemble` / `disassemble`）。驱动一行（点 6）仍记旧 → 新转速，用 `driveApplied[k]` 即可。
5. **（中）顺序与归属** → 卡头"RIG-5 之后最后做"，但 RIG-4 §3"打一行探针（RIG-P 格式）"、RIG-5 §3"探针一行"都在它之前写，RIG-P 再回头改两卡的行会撞 RIG-5 §4-3 的"原文保留"检查。→ `CraneRigProbeLog`（开关、`warnOnce`、`stall` / `clear`、限频器）随 RIG-4 建；RIG-5 加 `rope` / `lift`；RIG-P 补其余并统一格式。RIG-P"不许碰"加：`CraneDriveBlockEntity` / `CraneRopeOps` / `CraneLiftOps` 的 `ordinance_tel` 分支不加探针。开工时在 §5 写死基线提交号。
6. **（低）硬项 3 与现有不受开关的行矛盾** → `CraneRigAssembler:88`（掉头臂节 info）、`:166`（部件丢失 warn）、`CraneRigSpike.warnOnce`、`CraneRigPart.load` 都带 `[crane-rig]`。→ info 级的搬进探针类（`assemble` 话题，受开关），warn 保留，硬项 3 写"warn 与 spike 行除外"。
7. **（低）已推断言** → `test_crane_rig_assembly.py:80` 断言 `s.step()` → `solve` → `setPose` 顺序、`:121` 断言 `sendData();` 恰 4 处：探针调用可插在中间但不许带 `sendData`；执行者跑 `test_crane_rig*`（§4-6 已列）。每条探针先判开关与限频再 `String.format`，别先拼再丢。
8. **（低）客户端两处** → "多出来的计数放进下一行"需要计数字段（放 BE 字段）；渲染 once 用实体 id 集合放渲染器静态，在 `ClientPlayerNetworkEvent.LoggingOut` / `LevelEvent.Unload`（客户端）清。

### 开工前必须补进 §3 / §4
- §3：纯类只返回事实，`resync` 返回位掩码（1）；限频字段化、`CraneRigProbeLog` 只持开关 / `WARNED` / 格式器（2）；静态清理与开关语义（3）；`commanded(source)` 全表一行（4）；归属顺序与"不许碰"增补（5）；info 行入探针类（6）。
- §4：源码检查按（2）的定义重写并带变异副本；硬项 3 措辞（6）。卡头：开工时写死基线（5）。
