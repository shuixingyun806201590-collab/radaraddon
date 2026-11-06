# RIG-3 扁平吊机：机械动力驱动（转速驱动关节、按 Create 规则耗应力）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1：修后可开工；第 8 段 1–11 已补进本卡，不再审一轮）
- 来源：策划卡 [PL-013](../plans/PL-013-crane-flat-rig-20261104.md) 方案 A；草稿 [RIG-1～5](2026-11-04-rig1-5-crane-rig.md) 的 RIG-3 段。用户 11-04："rig3不需要做那些座椅和按键之类的 只用机械动力的应力和转速逻辑"
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh。草稿写的是 Sonnet 5.5 执行、Opus 审；本卡要改旧传动控制座的类（`ordinance_tel` 路径不许回归），还要接 RIG-2 的同步，按 ROSTER 第 21 行由写卡人定档为 B 档，与 RIG-1/2 同
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话
- 基线：`feat/crane-rig@5fb694c47`（含审后本卡）｜分支名：`feat/crane-rig`（续提交）
- 部署：经 `integrate-*` 由 Grok 4.6 部署。RIG-0 实机不过则 RIG-1/2/3 一并退回（PL-013 方案 B）
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)；[RIG-2](2026-11-04-rig2-joints.md)；[KD-1](2026-11-03-kinetic-drive.md)
- 不许碰：
  - `ordinance_tel` 与 `OrdinanceTelNest*`、CBC 炮座路径、`wingman/*`；
  - 传动控制座（`crane_drive`）在 `ordinance_tel` 上的行为：找到的是 `ordinance_tel` 时，走的代码一行不改；
  - 旧 Registry ID / NBT 键 / SavedData；不加新通道、不加新包、不加新方块。

## 1 目标与玩家可见结果
- **回转**：回转座背面的轴有转速，吊机就转，和同一根轴上的 Create 机械轴承转向、转速都一样（每 RPM 6°/s），最快 180°/s（30 RPM 封顶）。反转反向，停转停住。回转不限位，就一直转。
- **变幅、伸缩、起升**（以及回转）：用现有的**传动控制座**（`crane_drive`，同 ID）。
  - 贴着回转座放，或经别的传动控制座串过去（最多 16 块，与旧规则同），扳手切通道：变幅 / 伸缩 / 吊钩升降 / 转台（对回转座就是回转）。
  - 控制座的轴：
    - 正转 = 上仰 / 伸出 / 收绳；转台通道与回转座背面轴同向；
    - 反转 = 反方向；
    - 停转 = 停住；
    - 走到限位自己停。
  - 速度按 Create 的规矩：变幅同轴承，每 RPM 6°/s，最快 180°/s；伸缩、起升同活塞 / 绳索滑轮，每 RPM 20/512 格/s，最快 8 格/s。
- **应力**：回转座背面的轴和每块传动控制座，各按 Create 机械轴承的默认值 4 SU/RPM 计，只在转起来时算。网络过载时 Create 把转速当 0，吊机停住；过载解除后接着动。
- 用户 11-04 明确不做：座椅按键、护目镜状态行、GUI、CC。传动控制座原有的护目镜几行保留，只是"已连接"也认回转座。
- 也不做：时序齿轮箱的"转过角度"（KD-1 给 `ordinance_tel` 做过 `sequencedAngleLimit`，回转座只按转速走，审查 7）。
- 起升按吊重加应力：现在没有吊重（吊 VS 载具是 RIG-5），暂按默认值，RIG-5 接上。

## 2 已证事实
- **Create 速率**（`KineticDriveMath`，KD-1 已核）：
  - 轴承每 tick 转 RPM × 0.3°，即每 RPM 6°/s；活塞、绳索滑轮每 tick 走 RPM / 512 格；
  - `degPerSecond(rpm, max)`、`blocksPerSecond(rpm, max)`、`direction(rpm)` 都是纯函数；
  - 应力默认 `STRESS_IMPACT = 4` SU/RPM（机械轴承默认）。
- **轴承转向**（javap `MechanicalBearingBlockEntity.getAngularSpeed`，offset 0–61）：角速度 = `convertToAngular(getSpeed())`，不看朝向正负。`ControlledContraptionEntity.applyRotation`（offset 0–16）用 `VecHelper.rotate(v, angle, rotationAxis)` 绕**正轴**右手转。所以同一根轴上，正 RPM 让轴承绕 +轴转。
  - 回转座的回转角是绕朝向法向（RIG-2）。朝向是负方向（下、北、西）时要取反，才与轴承同向。
  - 轴承客户端乘 `ServerSpeedProvider`、加 `clientAngleDiff/3`，那是 TK-005 禁止的做法，我们不学。
- **过载与应力**（javap）：
  - `KineticBlockEntity.getSpeed()` 过载时返回 0（offset 0–8）；
  - `KineticNetwork.getActualStressOf` = 登记的冲击 × `getStressMultiplierForSpeed(理论转速)`，即冲击 × |RPM|（offset 0–24）。
- **现有传动控制座**（`CraneDriveBlockEntity`）：
  - 每 tick 服务端：每 20 tick 重找一次目标（`findTurret`：BFS，相邻或经别的控制座串接，最多 16 块，只认 `OrdinanceTelBlockEntity`，`:127–148`）；
  - 转速不为 0 或刚变成 0 时，每 tick 调 `driveChannel`（`:81–98`）；
  - 应力 4 SU/RPM，起升通道按吊重加（`:51–59`、`:101–120`）；
  - 通道是方块状态 `CHANNEL`：luff / boom / hoist / turret，扳手切换（`CraneDriveChannel`）。
- **RIG-2 伺服与同步**：
  - `setJointTarget` / `setJointSpeed` 每调一次就 `commanded()` → `sendData()`。同一 tick 多次只出一包（Fable RIG-2 审查"核对通过"）；
  - 不能像旧 `driveChannel` 那样每 tick 下令，否则每 tick 一包；
  - 伺服速度范围：转动 1–180°/s；直线现为 0.25–8 格/s。0.25 是旧伸缩臂的下限，低于 6.4 RPM 时会比活塞快。
- **关节约定**（RIG-2）：变幅值上仰为正，伸缩值伸出为正，起升值是绳长（收绳 = 变小），回转不限位时值和目标一起环绕。

## 3 设计（定死）
### 纯规则：`crane/rig/CraneRigDrive`（纯 Java，离线可跑）
- 四个"源"，对应关节类型：回转（ROOT）、变幅（LUFF）、伸缩（SLIDE）、起升（HOIST）。传动控制座通道映射：turret → ROOT，luff → LUFF，boom → SLIDE，hoist → HOIST。
- `pick(a, b)`：同一 tick 同一源有几个转速时取 |RPM| 最大的；|RPM| 相同取正的。确定、与 tick 顺序无关。
- `apply(servo, kind, rpm, axisSign)`：对伺服里所有该类型的关节下令，返回是否改了东西：
  - rpm = 0：目标 = 当前值（停住）；
  - rpm ≠ 0：
    - 速度：转动 `degPerSecond(rpm, 180)`，直线 `blocksPerSecond(rpm, 8)`；
    - 目标：
      - LUFF、SLIDE：正 → 上限，负 → 下限；
      - HOIST：正（收绳）→ 下限，负 → 上限；
      - ROOT：方向 = sign(rpm) × axisSign（回转座朝向为正方向时 +1，否则 −1）。限位时取对应限位；不限位时，目标已在这个方向上、速度相同、且剩余 ≥ 360° 就不改，否则目标 = 值 ± 3600（续转并在 `apply` 里，审查 2）。
  - **幂等**：同一个转速连续调用，只在第一次（以及不限位回转剩余不足 360° 时）返回改动，四种关节都一样。
- 伺服直线速度下限改为 1 RPM 的活塞速率 20/512 格/s（`CraneRigServo.LINEAR_SPEED_MIN`），使低转速也按比例走。转动下限 1°/s 不变（已低于 1 RPM 的 6°/s）。

### 回转座：`CraneBaseBlockEntity`（改）
- `calculateStressApplied` = `KineticDriveMath.STRESS_IMPACT`（4 SU/RPM，背面轴转起来才算）。
- **传动控制座上报**：`reportDrive(kind, rpm)`（服务端），记进**4 槽数组**（每个源一槽），同一槽多次上报用 `pick` 合并（审查 3）。回转座不 tick 时槽也不会增长。
- **服务端每 tick，在伺服步进之前**：
  1. 本 tick 每个源的转速：ROOT = `pick(自己的 getSpeed(), 槽)`，其余 = 槽，没上报算 0；
  2. 转速与上次已执行的不同时调 `apply`；相同而且不为 0 时也调（只有不限位回转剩余不足 360° 时它才会改东西）。转速一直为 0 时什么都不做，所以从有到无只停一次，之后调试命令仍可用；
  3. `apply` 返回改动才走 `commanded()`（RIG-2，同一 tick 只出一包）。驱动路径**只经 `commanded()`**，不直接 `sendData()`（审查 5）；
  4. 4 个槽清零。
- 上报先于还是晚于回转座 tick 都只差一 tick：每个回转座 tick 正好看到每块控制座的一次上报。
- 组装、拆回时把"已执行的转速"清零，所以轴一直在转的话，装好后下一 tick 就动。不存档（重进后第一 tick 重新下令）。
- 客户端不读转速：目标、速度都由服务端经 RIG-2 的包下发，客户端伺服照旧（TK-005：不乘 Create 速度系数）。

### 传动控制座：`CraneDriveBlockEntity`（改，最小）
- 找目标：同一个 BFS，邻格是 `OrdinanceTelBlockEntity` **或** `CraneBaseBlockEntity` 都算，先找到哪个用哪个。
  - 找到 `ordinance_tel`：原代码路径一行不改；
  - 找到回转座且已装好：每 tick 服务端 `reportDrive(kind(channel), getSpeed())`；先过 `level.isLoaded(linked)`（审查 8）。
- **不向回转座送轴**（审查 1）：`CraneDriveBlock.hasShaftTowards` 同样排除邻格是回转座的那一面（一行，与排除 `ordinance_tel` 同理）。否则控制座贴在回转座背后、轴向对上时，转速会直接进回转座的背面轴，切到哪个通道吊机都回转。
- 应力：不改（4 SU/RPM，起升通道按吊重）。回转座的吊重现在为 0，RIG-5 接上。
- 护目镜"已连接 / 未连接"那行也认回转座。别的护目镜行只给 `ordinance_tel`，不加新行。
- 语言（只改文字，不改键）：通道 turret 的显示名改为"转台/回转"；`crane_drive.linked` / `unlinked` 改成"已连上（转台或回转座）/ 没连上"（审查 9）。

### 明确不做
座椅按键、护目镜状态行、GUI、CC（用户 11-04）；时序齿轮箱的转过角度；障碍探测与堵转（RIG-4）；吊重应力与吊 VS 载具（RIG-5）；回转限位的设置界面。

## 4 验收（不许删改）
### 离线
`tools/ai/test_crane_rig_drive.py` 经 javac 跑真 `CraneRigDrive`、`CraneRigServo`、`KineticDriveMath`（及其依赖）：
1. **方向与限位**：
   - 变幅 +16 RPM → 目标 80、速度 96°/s；−16 → −10；
   - 伸缩 +64 → 目标 N、2.5 格/s；
   - 起升 +32 → 目标 0（收绳）、1.25 格/s；−32 → 上限；
   - 0 RPM → 目标 = 当前值。
2. **回转方向**：
   - 朝上 +10 RPM → 值增加、60°/s；朝下、朝北、朝西 +10 RPM → 值减少；
   - 限位的回转 → 对应限位。
3. **封顶与下限**：
   - 转动 256 RPM → 180°/s；直线 256 RPM → 8 格/s；
   - 直线 1 RPM → 20/512 格/s（不被抬到 0.25）。
4. **只在变化时下令**：同一转速连续 100 tick，`apply` 只在第一次返回改动，四种关节都成立（不限位回转在剩余 ≥ 360° 期间也不改，审查 2）。
5. **续转**：不限位回转 180°/s 连续驱动 100 s（每 tick `renew` 加伺服步进），共转 18000°，中途不停；续的次数 ≤ 6。
6. **`pick`**：(+8, −16) → −16；(+16, −16) → +16；与参数顺序无关。
7. **变异至少 6 个并逐个列出**：
   - 起升方向反了；
   - 回转不看朝向正负；
   - 每次都返回改动（不按变化下令）；
   - 不续转；
   - 不封顶；
   - 变幅朝错误的限位；
   - `pick` 取第一个；
   - 不限位回转每次都重设目标（不幂等）。

源码检查（辅助，`test_crane_rig_assembly.py` 增补）：
- 回转座 `calculateStressApplied` 返回 `STRESS_IMPACT`；
- 服务端 tick 里驱动在伺服步进之前；
- 只在 `apply` 返回改动时 `commanded()`；驱动路径不直接调 `sendData()`（审查 5）；
- 待处理表是 4 槽数组，每 tick 清零（审查 3）；
- `CraneDriveBlock.hasShaftTowards` 排除回转座（审查 1）；
- 回转座分支先过 `isLoaded`（审查 8）；
- 组装、拆回时清零已执行转速；
- 传动控制座找到 `ordinance_tel` 时调用的仍是原来的 `driveTurret` / `driveChannel`（原文保留）；
- 回转座分支只调 `reportDrive`；
- 客户端不读转速；
- 无新包、新 ID、新方块；
- 公共类不引客户端类；
- 每个入口过 `isLiveMinecraftLevel`。

回归：`test_crane_lift`、`test_crane_hook`、`test_telescopic_boom`、`test_boom_luff`、`test_kinetic_drive` 与 `test_crane_rig*` 全过。

本卡会翻转的已推断言（条目保留，只改内容，审查 4、5）：
- `test_crane_rig_kinematics.py` 的"速度夹取"（`setSpeed(2, 0.01) == 0.25`）和"存档读回"（`ld.speed(2) == 0.25`）改成新下限 20/512；
- `test_crane_rig_assembly.py` 的"RIG-3 之前不计应力"（`return 0.0F;`）改成断言返回 `KineticDriveMath.STRESS_IMPACT`；
- RIG-2 卡 §3 速度表的直线下限加注"RIG-3 起 20/512"。`TelescopicBoomMath.MIN_SLEW` 不改（旧伸缩臂不许碰）。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**：
  1. 回转座背面接 4 RPM：吊机 24°/s 连续转。
     - 对照（审查 10）：回转座朝北，轴沿 Z 接在它南侧；同一根轴的另一端放一个机械轴承朝南（背面朝北接轴），两者都绕 +Z 转，转向一致；
     - 反转反向，停转停住；
     - 再用朝下的回转座做一次：轴在它上方，对照用朝下的机械轴承接同一根竖轴的另一端。
  2. 一块传动控制座贴着回转座，扳手依次切到变幅 / 伸缩 / 吊钩升降 / 转台，各接 8 RPM：
     - 变幅以 48°/s 上仰到 80° 停；反转下俯到 −10° 停；
     - 伸缩以 0.3 格/s 伸到底停；
     - 吊钩正转收绳、反转放绳到 16 停；
     - 停转都停住。
  3. 两块控制座串接（第二块不直接贴回转座）也能用。
  3b. 控制座放在回转座正后方、轴向对上，切到变幅接 8 RPM：只变幅、不回转（审查 1）。
  4. 应力：护目镜看网络，回转座和每块控制座各按 4 SU/RPM 计；把网络压到过载，吊机全停；解除后接着动。
  5. 旧 `ordinance_tel` 吊机加传动控制座：行为与改前完全一样（回归）。
  6. 在履带车（VS 船）上，Create 动力在车上：重做 1、2。
  7. 两个客户端看同一台吊机，转动中改转速：不抽搐、不跳。
  8. 轴一直转着存档退出再进：接着转。
- **软项**：默认速率手感（每 RPM 6°/s 对吊机是否太快）；控制座的护目镜几行是否还清楚。

## 5 自检
- [x] 已推送，提交号：基线 480d9a76e 之后的 RIG-3 代码提交（`feat/crane-rig`）
- [ ] 编译通过（Grok 4.7）
- [x] 相关测试全跑
- [x] 回归项：新纯类用变异清单代替
- [x] 无吞异常
- [x] 协议 / 存档键 / 注册 ID：无新包、无新键、无新 ID；只改语言文字（turret 通道名、linked / unlinked 两条）
- [x] 流程：本卡审过之前不推代码（审后卡 5fb694c47 推送后才写代码）
- [x] 不违反 TK-005（客户端不读转速、不乘速度系数）与 KD-1 旧行为

## 6 结果
- 代码（Opus，`feat/crane-rig`）：
  - 新纯类 `CraneRigDrive`：`pick`、`rate`、`apply`（幂等，不限位回转剩余不足 360° 时续到 ±3600）；
  - `CraneRigServo`：直线速度下限 `LINEAR_SPEED_MIN` = 20/512（`TelescopicBoomMath.MIN_SLEW` 未动）；
  - `CraneBaseBlockEntity`：应力 4 SU/RPM；`reportDrive` 4 槽；服务端伺服步进前 `drive()`，只在 `apply` 改了东西时 `commanded()`；组装、拆回清零已执行转速；
  - `CraneDriveBlockEntity`：`isTarget` 认 `ordinance_tel` 或回转座；回转座分支先过 `isLoaded`，只 `reportDrive`；`ordinance_tel` 分支原文未动；`rigKind` 通道映射；
  - `CraneDriveBlock.hasShaftTowards`：不向回转座送轴；
  - 语言：turret 通道名"转台/回转"，linked / unlinked 两条改文字。
- 离线：
  - `test_crane_rig_drive` 24 项全过（真类 + 9 个变异全抓到：起升方向反、回转不看朝向、每次都算改动、不续转、不封顶、变幅朝错限位、`pick` 取第一个、不限位回转每次重设、直线下限回到 0.25；另有接线源码检查）；
  - 测试里本卡翻转的断言按第 4 段改了：`test_crane_rig_kinematics` 两处速度下限、`test_crane_rig_assembly` 的应力；`test_kinetic_drive` 三条源码检查改成新写法（控制座不向转台和回转座送轴、找目标认两种方块实体、轴向判断改成提前返回），条目保留；
  - `test_kinetic_drive` 69、`test_crane_rig*`、`test_crane_cable` / `hook` / `lift`、`test_telescopic_boom`、`test_boom_luff`、`test_log1_server_log` 全过。
- 编译：未跑（容器无游戏库，只做了解析级检查），待 Grok 4.7；运行：待验（第 4 段游戏内各项）。

## 7 风险与未知
- **每 RPM 6°/s 对吊机偏快**：照 Create 轴承规矩，30 RPM 就封顶 180°/s。实机若嫌快，改成齿轮比常量（例如回转 1/4），只改 `CraneRigDrive`，作为软项反馈。**已发生**（用户 11-05：「一点点转速就超级快」）：RIG-8 按用户选定改为轴承的 1/8、最快 30°/s，`test_crane_rig_drive` 第 1、2、3、5 项的数值随之更新（条目不变），见 TK-013 不变量 5。
- **多块控制座同一通道、转速不同**：取 |RPM| 最大的，不叠加。只记在本卡，不加提示。
- **回转座背面轴与转台通道的控制座同时转**：同样取 |RPM| 最大的。
- **停转后调试命令能用，转着时会被下一次转速变化覆盖**：与旧 KD-1 "停转后 GUI 可用"一致。
- **tick 先后翻转**（审查 3）：区块重载后方块实体重新入列，控制座与回转座的 tick 先后可能翻转，某一 tick 看到 0 次上报（停一 tick、多两包）或 2 次（`pick` 吸收）。偶发，可接受。
- **卸载重载后按旧目标继续走**（审查 6）：已执行转速不存档；回转座卸载期间控制座被拆或断电，重载后该源一直是 0，不会再下"停"，关节按存档里的目标走完（不限位回转最多 3600°）。要分清"目标是不是驱动下的"得加存档键，本卡不加。
- **调试命令速度 0**（审查 4）：会被夹到 20/512 格/s，关节慢慢走、动中每 40 tick 一包，直到到达。
- **墙装回转座**（审查 10，RIG-2 审查 6）：转 180° 后变幅"上仰为正"变成下俯，控制座"正转 = 上仰"按组装姿态。
- **同 |RPM| 异号取正**（审查 11）：回转座背面轴与转台通道控制座同速反向时，按正方向走。

## 8 审查结论
审卡：Claude Fable 5.1 / 最高，2026-11-04。证据：`scratchpad/createref/create.jar` javap（`KineticBlockEntity.initialize/tick/calculateStressApplied/getSpeed/addToGoggleTooltip/write/convertToAngular/convertToLinear`、`KineticNetwork.add/addSilently/updateStressFor/calculateStress/getActualStressOf/getStressMultiplierForSpeed`、`MechanicalBearingBlockEntity.onSpeedChanged/getAngularSpeed/tick`、`ControlledContraptionEntity.applyRotation`、`RotationPropagator.getRotationSpeedModifier/isConnected`、`DirectionalKineticBlock`、`BearingBlock.hasShaftTowards`、`IBE.getTicker`、`BlockStressValues`）；本仓 `CraneBaseBlockEntity`/`CraneBaseBlock`/`CraneRigServo`/`CraneRigKinematics`/`CraneRigCommands`@33366dd29，`CraneDriveBlockEntity`/`CraneDriveBlock`/`CraneDriveChannel`/`CraneDriveStatus`、`KineticDriveMath`、`OrdinanceTelBlockEntity.kineticDrive/driveTurret/kineticStep/calculateStressApplied`、`OrdinanceTelNestOps.driveChannel`（:1991–2025）、语言文件；本环境实跑 `test_crane_rig_kinematics` 16/0、`test_crane_rig_assembly` 45/0、`test_kinetic_drive` 69/0。MC 原版类无 jar，涉及处注"凭记忆"。

**结论：修后可开工。** 边沿下令 + 待处理表 + `pick` 的架构成立，Create 事实（转向、过载、应力计入方式）核对无误；但传动控制座放在回转座正后方会把转速直接喂进回转座的轴（1），`apply` 对不限位回转不幂等、与 §4-4 自相矛盾（2），待处理表结构与速度下限改动对 RIG-2 已推测试的影响没写进卡（3、4、5）。1–5 补进 §3/§4 后直接开工，不必再审一轮。

### 核对通过（简记）
- **应力计入**：`KineticNetwork.add` offset 44–45、`addSilently` offset 79–80 都直接调 `be.calculateStressApplied()` 存进 `members`；`getActualStressOf` = members 值 × `|getTheoreticalSpeed()|`（offset 0–24，`getStressMultiplierForSpeed` = `Math.abs`）。`KineticBlockEntity.calculateStressApplied` 默认才查 `BlockStressValues.getImpact`，覆盖后**不需要**登记（RIG-1 审查第 10 条"不登记为 0"只对默认实现成立；KD-1 的 `OrdinanceTelBlockEntity:172–175`、`CraneDriveBlockEntity:52–59` 走的就是覆盖）。护目镜：`KBE.addToGoggleTooltip` 用 `calculateStressApplied()` × `|getTheoreticalSpeed()|` 显示，硬项 4 可见。`isSource`/`hasNetwork` 无额外条件；`lastStressApplied` 写进 NBT `AddedStress` 用于卸载核算，老档从 0 改 4 只在首次加载时有一次总量偏差，`updateNetwork` 后自愈（与 KD-1 §7 同类）。
- **过载**：`KBE.getSpeed` offset 0–8：`overStressed` 为真返回 0；回转座与控制座都用 `getSpeed()`，过载即上报 0 → 停，解除后下一 tick 续。
- **转向**：`MBBE.getAngularSpeed` offset 0–32 = `convertToAngular(getSpeed())`（×3/10），不看朝向；`MBBE.tick` offset 262–274 `angle += 角速度`；`ControlledContraptionEntity.applyRotation` offset 0–16 = `VecHelper.rotate(v, getAngle(pt), rotationAxis)`，右手绕 +轴（RIG-2 审查已与 `CraneRigMath` 交叉核对）。`CraneRigKinematics.solve` ROOT 的 q = `axisAngle(DIR[facing], val)`（:82–83），朝向为负方向时 `axisSign = −1` 才同向——卡 §2/§3 正确。`convertToLinear` = /512 ✓。
- **背面单轴接网**：`CraneBaseBlock.hasShaftTowards`（:46–48）与 `BearingBlock.hasShaftTowards` 同为 `face == FACING.getOpposite()`；`RotationPropagator.getRotationSpeedModifier` 轴–轴分支要求两端 `hasShaftTowards` 都为真（offset 184、206），`getAxisModifier` 对非 `DirectionalShaftHalvesBlockEntity` 返回 1 → 同一根轴上的轴承与回转座同号同速。`CraneBaseBlock` 走 `IBE` 默认 `SmartBlockEntityTicker`（两端 tick），`CraneDriveBlock.getTicker`（:111–116）只服务端 → "客户端不读转速"天然成立。
- **边沿下令**：控制座每 tick 一次上报、回转座 tick 末清表，上报先后只差一 tick；控制座被拆 / 区块不 tick / 过载 → 无上报 = 0 → 与上次不同 → `apply(0)` 停一次，不会卡旧命令（回转座仍在内存，"已执行转速"不丢）。只在变化时 `commanded()` 与 RIG-2 "同一 tick 一包"兼容；调试命令在停转后可用、转着时被下次变化覆盖，与 KD-1 一致。`pick` 取 |RPM| 最大、同则取正，确定且与顺序无关。
- **续转与同步**：`setTarget` 对环绕根夹到 `[值−3600, 值+3600]`（`CraneRigServo:146–149`），`rewrap` 把值、上一刻、目标一起平移（:98–106），客户端 `resync` 目标取服务端、值换到服务端那一圈（:193–211）→ 目标 = 值 ± 3600 在两端一致；180°/s 走 18000° 续 5 次（3240、6480、9720、12960、16200）≤ 6，§4-5 成立。
- **验收数值**：16 RPM → 96°/s、64 RPM → 2.5 格/s、32 RPM → 1.25 格/s、256 RPM → 封顶 180 / 8、1 RPM → 20/512，全部与 `KineticDriveMath` 一致；7 个变异都能被 §4-1～6 抓到。
- **旧路径**：`findTurret` 加一种 BE、`linked` 判定加一种类型、tel 分支原文不动，`refreshStress(null)` 对回转座给 `driveStress(0)` = 4（:111）；`CraneDriveStatus` 只在 `instanceof OrdinanceTelBlockEntity` 时调（:161）→ 回归面可控。`feat/kinetic-drive` 已是 `feat/crane-rig` 祖先；整合线 `origin/integrate/all-prs-20261025` 尚无 `CraneDriveBlockEntity`（整文件新增），合并无文字冲突。
- **卡头**：执行 Opus 5.5 / 高（B 档，由草稿 Sonnet 升档的理由成立：改旧类 + 接 RIG-2 同步）、审 Fable 5.1、编译实机 Grok 4.7、部署 Grok 4.6 合 ROSTER；不许碰范围合理；无新包 / ID / 键。

### 问题（问题 → 依据 → 改法）
1. **（高）传动控制座放在回转座正后方（轴向对上）会把转速直接喂进回转座的轴，任何通道都让吊机回转** → `CraneDriveBlock.hasShaftTowards`（:67–70）只排除 `OrdinanceTelBlock` 邻格，`CraneBaseBlock` 背面有轴（:46–48），`RotationPropagator` 轴–轴两端都为真就相连（offset 184/206，模数 1）→ 控制座切到变幅、贴在回转座背后：回转座 `getSpeed()` ≠ 0，ROOT 被 `pick` 选中与变幅一起动，正是 11-03 转台的同一个坑（`CraneDriveBlock:62–65` 注释）；"贴着回转座放"最自然的位置就是背后，硬项 2 必挂 → **改法**：`hasShaftTowards` 同样排除 `CraneBaseBlock` 邻格（一行，tel 分支不变）；§4 源码检查加"控制座不向回转座送轴"；硬项 2 加"控制座放在回转座正后方、轴向对上，切变幅：只变幅不回转"。
2. **（中）§3 `apply` 对不限位 ROOT 不幂等，与 §4-4 矛盾** → ROOT "不限位时目标 = 值 ± 3600"每 tick 值变、目标就变，`apply` 每次都返回"改了"，§4-4 "同一转速连续 100 tick 只第一次返回改动"对 ROOT 必挂；§3 第 2/3 步也因此要分"变了 apply、没变 renew"两条路 → **改法**：`apply` 对 ROOT 定义为"方向、速度与现目标一致且剩余 ≥ 360° 时不改目标，否则目标 = 值 ± 3600"（即 `renew` 是 `apply` 的一部分）；§3 第 2、3 步合成"每 tick 对每个源调 `apply`，返回真才 `commanded()`"，§4-4 对四种关节都成立，§4-5 的续转次数不变。
3. **（中）待处理表的结构没定** → 回转座在 border 区块不 tick、控制座在 ticking 区块每 tick 上报（两者可分处两个区块），表若是 list 会无限增长 → **改法**：§3 写死"4 槽数组（每源一个），上报经 `pick` 合并，`apply` 后清零"；§4 源码检查加这条。另：区块重载后 BE ticker 重新入列，tick 先后可能翻转，一个 tick 可能看到 0 次（停一 tick + 2 包）或 2 次上报（无害，`pick` 吸收）——低，记 §7；想消掉就给上报带 `gameTime` 戳、2 tick 内有效。
4. **（中）直线速度下限 0.25 → 20/512 波及 RIG-2 已推测试与卡** → `test_crane_rig_kinematics.py:279` 断言 `setSpeed(2, 0.01) == 0.25`、`:322` 断言 `ld.speed(2) == 0.25`，改常量后两条必挂；RIG-2 §3 表写"0.25–8"；`CraneRigServo.clampSpeed`（:266–272）用的是 `TelescopicBoomMath.MIN_SLEW`，`threshold`（:214）的 `LINEAR_RESNAP` 0.25 是阈值不是速度，不动；`load`（:224–235）老档值 ≥ 0.25 不受影响 → **改法**：§4 写明这两条断言改成新下限（RIG-2 验收条目"速度夹取"保留，只改数），RIG-2 卡 §3 表加注"RIG-3 起 20/512"；`TelescopicBoomMath.MIN_SLEW` 本身不改（旧 `ordinance_tel` 伸缩臂不许碰）。调试命令 `joint … 0` 会夹到 0.039 格/s、`moving()` 为真、每 40 tick 一包直到到达，记 §7。
5. **（中）RIG-2 源码检查会被本卡翻转，卡没写** → `test_crane_rig_assembly.py:85` 断言 `return 0.0F;`（"no stress number until RIG-3"），`:121` 断言 `BE.count("sendData();") == 4` → **改法**：§4 "增补"写明 :85 改成断言 `calculateStressApplied` 返回 `KineticDriveMath.STRESS_IMPACT`（条目保留）；驱动路径只许经 `commanded()`，不得直接 `sendData()`（§3 第 4 步已是，写进源码检查）。
6. **（低）回转座卸载重载后"已执行转速"清零而伺服目标在存档里** → 重载时若该源 rpm = 0（控制座在回转座卸载期间被拆或断电，需要两者分处已卸载 / 已加载区块，极少），不会 `apply(0)`，关节按存档目标继续走（不限位回转最多 3600°）。要想停就得判"目标是不是驱动下的"，与 RIG-2 硬项 6（调试命令续走）冲突；本卡不加存档键 → 记 §7 为已知限制。
7. **（低）时序齿轮箱"转过角度"对回转座不生效** → KD-1 给 `ordinance_tel` 做了 `sequencedAngleLimit`（`OrdinanceTelBlockEntity:375–384`），回转座只按转速 → §1 "明确不做"加一句。
8. **（低）`CraneDriveBlockEntity.tick` :72/:76 `level.getBlockEntity(linked)` 无 `isLoaded` 守卫** → 原版 `getBlockEntity` 经 `getChunkAt` 会同步加载区块（凭记忆）；tel 分支不许碰，回转座分支加 `level.isLoaded(linked)`。
9. **（低）语言**："已连上转台 / 没连上转台"对回转座也显示；卡只允许改 turret 通道名。建议把 `crane_drive.linked/unlinked` 两条一并改成"已连上（转台 / 回转座）"，不加键；不改也不阻断。
10. **（低）硬项 1 对照轴承的摆法与墙装 upSign** → 同一根轴：回转座朝北、轴沿 Z 在其南侧，轴承放轴的另一端朝南（背面朝北接轴），二者同绕 +Z；朝下的回转座轴在上方，对照用朝下的轴承接同一根竖轴另一端。写进硬项 1。RIG-2 审查 6：墙装回转座转 180° 后 LUFF "上仰为正"变下俯，控制座"正转 = 上仰"在墙装时按组装姿态，记 §7。
11. **（低）卡头** → 基线 33366dd29 不含本卡；照 RIG-1/2 改为含审后本卡的提交。`pick` 同 |RPM| 异号取正（回转座背面轴与转台通道反向、同速时）记 §7。

### 开工前必须补进 §3 / §4
- §3：`CraneDriveBlock.hasShaftTowards` 排除回转座（1）；`apply` 对 ROOT 幂等、`renew` 并入（2）；待处理表 = 4 槽数组（3）；驱动路径只经 `commanded()`（5）；回转座分支 `isLoaded` 守卫（8）。
- §4 离线：§4-4 对四种关节成立（2）；源码检查加"控制座不向回转座送轴"、"待处理表 4 槽"、"驱动不直接 sendData"；写明 `test_crane_rig_kinematics.py:279/322` 与 `test_crane_rig_assembly.py:85` 的断言改法（4、5）；RIG-2 卡 §3 速度表加注（4）。
- §4 实机：硬项 1 加对照轴承摆法与朝下回转座的对照（10）；硬项 2 加"控制座放回转座正后方切变幅：只变幅不回转"（1）。
- §1/§7：时序齿轮箱不做（7）；卸载重载 + 控制座被拆的已知限制（6）；tick 顺序翻转一 tick 的停顿（3）；调试命令速度 0 的心跳（4）；墙装 upSign（10）；同 |RPM| 异号取正（11）。卡头：基线（11）。
