# RIG-3 扁平吊机：机械动力驱动（转速驱动关节、按 Create 规则耗应力）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（Fable 5.1）。**审过之前不推代码**（RIG-1 审查第 9 条）
- 来源：策划卡 [PL-013](../plans/PL-013-crane-flat-rig-20261104.md) 方案 A；草稿 [RIG-1～5](2026-11-04-rig1-5-crane-rig.md) 的 RIG-3 段。用户 11-04："rig3不需要做那些座椅和按键之类的 只用机械动力的应力和转速逻辑"
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；编译 / 实机：Grok 4.7 / xhigh。草稿写的是 Sonnet 5.5 执行、Opus 审；本卡要改旧传动控制座的类（`ordinance_tel` 路径不许回归），还要接 RIG-2 的同步，按 ROSTER 第 21 行由写卡人定档为 B 档，与 RIG-1/2 同
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机编译并进游戏
- 审查：Claude Fable 5.1 / 最高；不是执行会话
- 基线：`feat/crane-rig@33366dd29`（RIG-2 代码）｜分支名：`feat/crane-rig`（续提交）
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
      - ROOT：方向 = sign(rpm) × axisSign（回转座朝向为正方向时 +1，否则 −1）；不限位时目标 = 值 ± 3600，限位时取对应限位。
- `renew(servo, rpm, axisSign)`：不限位的回转在转、离目标不到 360° 时，把目标续到值 ± 3600。返回是否续了。
- 伺服直线速度下限改为 1 RPM 的活塞速率 20/512 格/s（`CraneRigServo.LINEAR_SPEED_MIN`），使低转速也按比例走。转动下限 1°/s 不变（已低于 1 RPM 的 6°/s）。

### 回转座：`CraneBaseBlockEntity`（改）
- `calculateStressApplied` = `KineticDriveMath.STRESS_IMPACT`（4 SU/RPM，背面轴转起来才算）。
- **传动控制座上报**：`reportDrive(kind, rpm)`（服务端），把转速记进本 tick 的待处理表。
- **服务端每 tick，在伺服步进之前**：
  1. 本 tick 每个源的转速：ROOT = `pick(自己的 getSpeed(), 上报)`，其余 = 上报，没上报算 0；
  2. 与上次已执行的转速不同，才调 `apply`。所以转速不变时不下令、不发包；从有到无只停一次，之后调试命令仍可用；
  3. 相同且是不限位的回转在转时，调 `renew`；
  4. 有改动就走 `commanded()`（RIG-2，同一 tick 只出一包）；
  5. 清空待处理表。
- 上报先于还是晚于回转座 tick 都只差一 tick：每个回转座 tick 正好看到每块控制座的一次上报。
- 组装、拆回时把"已执行的转速"清零，所以轴一直在转的话，装好后下一 tick 就动。不存档（重进后第一 tick 重新下令）。
- 客户端不读转速：目标、速度都由服务端经 RIG-2 的包下发，客户端伺服照旧（TK-005：不乘 Create 速度系数）。

### 传动控制座：`CraneDriveBlockEntity`（改，最小）
- 找目标：同一个 BFS，邻格是 `OrdinanceTelBlockEntity` **或** `CraneBaseBlockEntity` 都算，先找到哪个用哪个。
  - 找到 `ordinance_tel`：原代码路径一行不改；
  - 找到回转座且已装好：每 tick 服务端 `reportDrive(kind(channel), getSpeed())`。
- 应力：不改（4 SU/RPM，起升通道按吊重）。回转座的吊重现在为 0，RIG-5 接上。
- 护目镜"已连接 / 未连接"那行也认回转座。别的护目镜行只给 `ordinance_tel`，不加新行。
- 语言：通道 turret 的显示名改为"转台/回转"（只改文字，不改 ID）。

### 明确不做
座椅按键、护目镜状态行、GUI、CC（用户 11-04）；障碍探测与堵转（RIG-4）；吊重应力与吊 VS 载具（RIG-5）；回转限位的设置界面。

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
4. **只在变化时下令**：同一转速连续 100 tick，`apply` 只在第一次返回改动。
5. **续转**：不限位回转 180°/s 连续驱动 100 s（每 tick `renew` 加伺服步进），共转 18000°，中途不停；续的次数 ≤ 6。
6. **`pick`**：(+8, −16) → −16；(+16, −16) → +16；与参数顺序无关。
7. **变异至少 6 个并逐个列出**：
   - 起升方向反了；
   - 回转不看朝向正负；
   - 每次都返回改动（不按变化下令）；
   - 不续转；
   - 不封顶；
   - 变幅朝错误的限位；
   - `pick` 取第一个。

源码检查（辅助，`test_crane_rig_assembly.py` 增补）：
- 回转座 `calculateStressApplied` 返回 `STRESS_IMPACT`；
- 服务端 tick 里驱动在伺服步进之前；
- 只在转速变化或续转时 `commanded()`；
- 待处理表每 tick 清空；
- 组装、拆回时清零已执行转速；
- 传动控制座找到 `ordinance_tel` 时调用的仍是原来的 `driveTurret` / `driveChannel`（原文保留）；
- 回转座分支只调 `reportDrive`；
- 客户端不读转速；
- 无新包、新 ID、新方块；
- 公共类不引客户端类；
- 每个入口过 `isLiveMinecraftLevel`。

回归：`test_crane_lift`、`test_crane_hook`、`test_telescopic_boom`、`test_boom_luff`、旧 KD-1 测试（如有）与 `test_crane_rig*` 全过。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**：
  1. 回转座背面接 4 RPM：吊机 24°/s 连续转。
     - 同一根轴旁放一个机械轴承对照，转向一致；
     - 反转反向，停转停住；
     - 再用朝下的回转座做一次。
  2. 一块传动控制座贴着回转座，扳手依次切到变幅 / 伸缩 / 吊钩升降 / 转台，各接 8 RPM：
     - 变幅以 48°/s 上仰到 80° 停；反转下俯到 −10° 停；
     - 伸缩以 0.3 格/s 伸到底停；
     - 吊钩正转收绳、反转放绳到 16 停；
     - 停转都停住。
  3. 两块控制座串接（第二块不直接贴回转座）也能用。
  4. 应力：护目镜看网络，回转座和每块控制座各按 4 SU/RPM 计；把网络压到过载，吊机全停；解除后接着动。
  5. 旧 `ordinance_tel` 吊机加传动控制座：行为与改前完全一样（回归）。
  6. 在履带车（VS 船）上，Create 动力在车上：重做 1、2。
  7. 两个客户端看同一台吊机，转动中改转速：不抽搐、不跳。
  8. 轴一直转着存档退出再进：接着转。
- **软项**：默认速率手感（每 RPM 6°/s 对吊机是否太快）；控制座的护目镜几行是否还清楚。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7）
- [ ] 相关测试全跑
- [ ] 回归项：新纯类用变异清单代替
- [ ] 无吞异常
- [ ] 协议 / 存档键 / 注册 ID：无新包、无新键、无新 ID；只改一条语言文字
- [ ] 流程：本卡审过之前不推代码
- [ ] 不违反 TK-005（客户端不读转速、不乘速度系数）与 KD-1 旧行为

## 6 结果
（执行者填）

## 7 风险与未知
- **每 RPM 6°/s 对吊机偏快**：照 Create 轴承规矩，30 RPM 就封顶 180°/s。实机若嫌快，改成齿轮比常量（例如回转 1/4），只改 `CraneRigDrive`，作为软项反馈。
- **多块控制座同一通道、转速不同**：取 |RPM| 最大的，不叠加。只记在本卡，不加提示。
- **回转座背面轴与转台通道的控制座同时转**：同样取 |RPM| 最大的。
- **停转后调试命令能用，转着时会被下一次转速变化覆盖**：与旧 KD-1 "停转后 GUI 可用"一致。

## 8 审查结论
（Fable 5.1 填）
