# RIG-0 打样：任意转角的吊机部件结构实体（地上 / VS 船上）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡）
- 来源：策划卡 [PL-013](../plans/PL-013-crane-flat-rig-20261104.md) 方案 A（用户 11-04 拍板）
- 执行：Claude Opus 5.5 / 高（代码 + 离线测试）；允许替代：Grok 4.7 / xhigh
- 准入：推送 GitHub。容器无游戏库，编译由 Grok 4.6 打包补；实机由用户在部署后按第 4 段做
- 审查：Claude Fable 5.1 / 最高（新实体类型、碰撞矩阵、VS 船坞）；不是执行会话
- 基线：`feat/crane-lift-vs@408454cd6`｜分支名：`feat/crane-rig`
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署（双端同 jar）
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)
- 不许碰：`ordinance_tel` 与 `OrdinanceTelNest*`、CBC 炮座路径、旧 Registry ID / NBT 键 / SavedData；VS 只走 `VsPhysics`

## 1 目标与玩家可见结果
做出一种 Create 结构实体：位置和转角（任意轴、任意角）由主人每 tick 设定，服务端、客户端用同一套算式。用一个调试命令把一块方块框成这种实体，绕一根斜轴转。

验证四件事，地上和 VS 船上各一次：
- 渲染流畅；
- 人能站在倾斜的表面上被带着走；
- 右键结构上的拉杆有效，座椅能坐；
- 存档退出再进不丢。

这是扁平吊机所有部件的底座，打样不过就退回 PL-013 方案 B。

## 2 已证事实
- Create 0.5.1 `AbstractContraptionEntity`（字节码，`scratchpad/createref/create.jar`）必须实现这些抽象方法：`tickContraption`、`applyRotation`、`reverseRotation`、`makeStructureTransform`、`getStalledAngle`、`handleStallInformation`、`getRotationState`、`applyLocalTransforms`。渲染、交互、碰撞都只经这几个方法读姿态。
- 碰撞矩阵 `ContraptionRotationState.asMatrix()` = I·Rx(−x)·Ry(−y)·Rz(−z)（再乘 secondY），角度来自它的公开字段。`Matrix3d` 的元素是包私有的，只能通过 asX/Y/ZRotation 和 multiply 组合。所以任意转角要先分解成 X-Y-Z 欧拉角，再填进这三个字段。
- 先例：
  - `wingman/LoyalWingmanEntity`：继承 `OrientedContraptionEntity`，有 yaw / pitch / bank 三个角，渲染器是 `client/LoyalWingmanRenderer`，在 `ClientSetup` 注册。它关了碰撞。
  - CBC 的 `PitchOrientedContraptionEntity`：自定义结构实体，碰撞正常。
- TK-005 的不变量照抄：
  - 碰撞矩阵、渲染变换、`applyRotation`、`reverseRotation` 必须出自同一个姿态源，否则会碰撞错位、穿模、卡人；
  - 客户端伺服路径不得用 Create 的速度系数。
- TK-005 无效试法（扁平架构不再用）：子结构骑乘父结构加 `followSeat` 跟座、逐级各自伺服。

## 3 设计（定死）
- `crane/rig/CraneRigMath`（纯数学，无游戏类，离线可跑）：
  - 四元数：乘、逆、绕轴角、插值 slerp；
  - 四元数转 3×3 矩阵；
  - 分解成 Create 碰撞用的 (x, y, z)：使 Rx(−x)·Ry(−y)·Rz(−z) 等于本卡约定的碰撞矩阵（约定在测试里写死并与 `applyRotation` 对上）；
  - 吸附到最近的 90° 旋转（拆回用）。
- `crane/rig/CranePartEntity extends AbstractContraptionEntity`（顶层类，新实体 ID `radaraddon:crane_part`，`AbstractContraptionEntity.build` 注册）：
  - 姿态：同步一个单位四元数（实体数据，`QUATERNION` 序列化器），保留上一 tick 的值供插值。转心 = 局部 (0,0,0) 方块中心，与 `ControlledContraptionEntity` 相同。
  - `setPose(Vec3 anchor, Quaternionf rot)`：主人每 tick 调，两端都调。服务端也设位置，客户端不靠原版位置包，靠主人算。
  - `applyRotation` / `reverseRotation` / `getRotationState` / `applyLocalTransforms` 全部从同一个插值四元数推导。碰撞开。
  - `makeStructureTransform` 按吸附后的 90° 旋转。
  - `tickContraption` 只跑 actor，不自己动。
  - 存档：四元数四个浮点数加一个打样标记，用新键 `CraneRot` 与 `CraneSpike`。
- `client/CranePartRenderer extends ContraptionEntityRenderer`，在 `ClientSetup` 注册（顶层类）。
- 打样命令 `/radar_crane_rig spike <from> <to> <轴x> <轴y> <轴z> <度每秒>` 和 `/radar_crane_rig stop`：
  - 把框内方块做成一个部件（玩家对着船时用船坞坐标）；
  - 两端按游戏时间算转角：角 = 游戏刻 × 度每秒 / 20，绕给定轴；
  - `stop` 先转回 0，再把方块放回原位。
- 探针：每 5 秒打一行 `[crane-rig] spike`，内容包括部件数、服务端每 tick 耗时、碰撞矩阵与 `applyRotation` 的最大偏差。
- 明确不做：关节、组装切分、吊机控制（RIG-1～5）。

## 4 验收（不许删改）
离线：
- `tools/ai/test_crane_rig.py` 经 javac 跑真 `CraneRigMath`：
  - 四元数与矩阵互转，误差小于 1e-9；
  - 随机 1000 组姿态分解成 (x, y, z) 后，按 Create 的乘法顺序重组，等于原矩阵；
  - 拿 `scratchpad` 里的 create.jar 加最小 `Vec3` 桩，交叉核对 Create 的 `Matrix3d`；
  - 正变换后再反变换等于恒等；
  - 吸附 90° 的结果是 24 种直角旋转之一；
  - 至少 4 个变异被抓到。
- 源码检查：四个姿态出口都用同一个插值四元数；实体和渲染器是顶层类；新 ID 与新键已登记。

游戏内（用户，部署后）：
- 地上：3×3×2 方块绕 (1,1,0) 轴每秒 20° 转，渲染不抖；人站在上面被带着走、不穿模；右键拉杆有效；座椅能坐；退出重进还在；`stop` 后方块原样放回。
- VS 船上（履带车或船）：同上全部；船移动时部件跟船走。
- 性能：同时 10 个部件，F3 的 TPS 与帧率和没有部件时差别小于 5%。
- 日志：没有新的报错；`[crane-rig] spike` 行里矩阵偏差小于 1e-6。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过：未跑（容器无游戏库）
- [ ] 相关测试全跑
- [ ] 回归测试在旧代码上失败
- [ ] 无吞异常；静态状态停服清理
- [ ] 协议 / 存档键 / 注册 ID：新实体 ID `radaraddon:crane_part`，新键 `CraneRot`、`CraneSpike`，无新包
- [ ] 不违反 TK-005 不变量

## 6 结果

## 7 风险与未知
- VS 对船坞里 Create 结构实体的渲染和碰撞兼容是针对 Create 自带实体类做的。自定义子类是否同样被覆盖，打样前不确定，这正是本卡要证的。
- 欧拉分解在万向锁附近（中间角为 ±90°）要单独处理，测试必须覆盖。

## 8 审查结论
