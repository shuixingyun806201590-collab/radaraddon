# RIG-0 打样：任意转角的吊机部件结构实体（地上 / VS 船上）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable 5.1：修后可开工；第 8 段 1–8 已按审查补进本卡，不再审一轮）
- 来源：策划卡 [PL-013](../plans/PL-013-crane-flat-rig-20261104.md) 方案 A（用户 11-04 拍板）
- 执行：代码 + 离线测试：Claude Opus 5.5 / 高；**编译 / 实机：Grok 4.7 / xhigh**（本机 `compileJava`、按第 4 段实机，填第 5 段编译项）；允许替代：代码可由 Grok 4.7 一并做
- 准入：代码执行者能推送 GitHub；编译 / 实机执行者能本机 `compileJava` 并进游戏。做不到不许接
- 审查：Claude Fable 5.1 / 最高（新实体类型、碰撞矩阵、VS 船坞）；不是执行会话
- 基线：`feat/crane-lift-vs@dee938ff1`（含审后本卡）｜分支名：`feat/crane-rig`
- 部署：打样代码经 `integrate-*` 由 Grok 4.6 部署（双端同 jar）。实机不过 → 退方案 B，由 Opus 从整合线 revert 本卡提交
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)
- 不许碰：`ordinance_tel` 与 `OrdinanceTelNest*`、CBC 炮座路径、`wingman/*`；`RadarAddonContraptionTypes` 只许追加；旧 Registry ID / NBT 键 / SavedData；VS 只走 `VsPhysics` / `VS2ReflectionHelper`

## 1 目标与玩家可见结果
做出一种 Create 结构实体：位置和转角（任意轴、任意角）由"主人"每 tick 设定，服务端、客户端用同一套算式。用一个调试命令把一块方块框成这种实体，绕一根斜轴转。

地上和 VS 船上各验一次：
- 渲染流畅；
- 人能站在倾斜的表面上被带着走；
- 右键结构上的拉杆有效，座椅能坐；
- 存档退出再进不丢。

这是扁平吊机所有部件的底座，打样不过就退回 PL-013 方案 B。

## 2 已证事实（Create 0.5.1 字节码，`scratchpad/createref/create.jar`）
- `AbstractContraptionEntity` 的抽象方法：`tickContraption`、`applyRotation`、`reverseRotation`、`makeStructureTransform`、`getStalledAngle`、`handleStallInformation`、`getRotationState`、`applyLocalTransforms`。`toGlobalVector(v, pt)` = anchor + c + applyRotation(v − c, pt)，其中 c = (0.5, 0.5, 0.5)，anchor = 实体 position。
- **碰撞矩阵**：
  - `ContraptionRotationState.asMatrix()` = I·Rx(−x)·Ry(−y)·Rz(−z)·(secondY)；`Matrix3d.multiply` 是 this = this × other；asX/Y/ZRotation 是标准右手矩阵（asYRotation：m00 = m22 = cos，m02 = sin，m20 = −sin）。
  - 用途是**世界→局部**：`ContraptionCollider.worldToLocalPos` = matrix·rotateY(world − anchor, yawOffset) + anchor；局部→世界用 `transpose()`。
  - 对照：`ControlledContraptionEntity` 的 `applyRotation` 是 R(+angle)，`getRotationState` 填 +angle，所以碰撞矩阵 = R(−angle) = Rᵀ。
  - `Matrix3d` 的元素是包私有的，只能靠三个欧拉角表达。
- **会改碰撞路径**：`hasVerticalRotation()`（x ≠ 0 或 z ≠ 0）为真时，`collideEntities` 不再给站着的实体 `setOnGround(true)`，并另加推挤；`ContraptionPlayerPassengerRotation` 按 `yRotation` 的差值转座上玩家的视角。
- **插值**：
  - `getContactPointMotion` 用 `applyRotation(pt=0)` 当上一 tick 姿态、`pt=1` 当当前姿态；渲染用 `lerp(pt, xOld, x)`。
  - `ControlledContraptionEntity.tickContraption` 开头做 `prevAngle = angle`，新角由方块实体在实体之后写入。
- **位置**：`ControlledContraptionEntity` 把 `lerpTo`、`teleportTo` 覆盖为空（不靠原版位置包）；覆盖 `setPos`，在客户端对乘客 `positionRider`。
- **拆回**：`StructureTransform(BlockPos, float, float, float)` 只能一个轴非零。`Contraption.fromNBT` 按类型 ID 建对象，不注册 `ContraptionType` 读档就回不来。
- 先例：
  - `wingman/LoyalWingmanEntity`（继承 `OrientedContraptionEntity`，yaw / pitch / bank，关了碰撞）、`client/LoyalWingmanRenderer`、`RadarAddonMod.LOYAL_WINGMAN`（`setCustomClientFactory`、追踪距离 256）；
  - `bread/cannon/RadarAddonContraptionTypes.LOYAL_WINGMAN` + `wingman/LoyalWingmanContraption`（`capture` 后 `addBlock`）。
- TK-005 不变量：
  - 碰撞矩阵、渲染变换、`applyRotation`、`reverseRotation` 必须出自同一个姿态源；
  - 客户端伺服不用 Create 的速度系数；
  - 结构实体盒要包住所有可能的转角（点击、碰撞、实体搜索都按实体盒）。
- TK-005 无效试法（扁平架构不再用）：骑乘加 `followSeat` 跟座、逐级各自伺服。

## 3 设计（定死）
### 数学：`crane/rig/CraneRigMath`（纯 double，不依赖 JOML 和游戏类，离线可跑）
- 四元数 (w, x, y, z)：乘、共轭 / 逆、绕轴角、slerp（结果归一）、转 3×3 矩阵。
- **约定**：
  - R = 局部→世界的旋转，绕转心 c。`applyRotation(v) = R·v`，`reverseRotation(v) = Rᵀ·v`。
  - 碰撞矩阵 = Rᵀ。
  - 分解：求 (x, y, z)，使 Rz(z)·Ry(y)·Rx(x) = R，等价于 Rx(−x)·Ry(−y)·Rz(−z) = Rᵀ。
  - `secondYRotation` = 0，不覆盖 `getYawOffset`（基类返回 0）。
- **分支**：两组解 (x, y, z) 与 (x+180, 180−y, z+180) 中，取 |x| + |z|（角度折到 (−180, 180]）较小的一组。
  - 纯 Y 轴转角必须分解成 (0, θ, 0)，否则 `hasVerticalRotation` 会变真，玩家离地、视角跳。
  - 万向锁（|cos y| < 1e-9）时令 x = 0，z 由 R 求出。
- **吸附**：`snapQuarter(R)` 给出最近的直角旋转（24 种之一）；`singleAxisQuarter(R)` 判断是不是"单轴、整数个 90°"，返回轴和角，否则返回 null。

### 部件：`crane/rig/CranePartEntity extends AbstractContraptionEntity`（顶层类）
- 新实体 ID `radaraddon:crane_part`，按 `LOYAL_WINGMAN` 注册：`setCustomClientFactory`、`clientTrackingRange` ≥ 128，`setShouldReceiveVelocityUpdates(false)`。
- **姿态**：当前四元数 `rot` 与上一 tick 的 `prevRot`（double）。
  - `prevRot` 只在 `tickContraption` 开头快照。
  - 主人的 `setPose(anchor, rot)` 两端都在实体 tick 之后调（`LevelTickEvent` END），否则 prev == cur，渲染会 20 Hz 抖。
  - `applyRotation(v, pt)` / `reverseRotation(v, pt)` / `applyLocalTransforms(ps, pt)` 用 slerp(prevRot, rot, pt)。`getRotationState()` 用当前 `rot` 不插值（与 Create 一致），分解按上面的约定。
  - `applyLocalTransforms` 写法：`nudge(id).centre()`，乘插值四元数，再 `unCentre()`。
- **anchor 定义**：`setPose` 的 anchor = 实体 position = 转心的世界坐标 − (0.5, 0.5, 0.5)。
- **位置**：
  - `lerpTo`、`teleportTo` 覆盖为空，不靠原版位置包；
  - `setPos` 覆盖成和 `ControlledContraptionEntity` 一样：客户端对乘客 `positionRider`，盒子用包住所有转角的 bounds；
  - `getStalledAngle` 返回 0；`handleStallInformation(x, y, z, a)` 只 `setPos`，不改姿态。
- **拆回**：`makeStructureTransform`：`singleAxisQuarter(rot)` 非空就用 `StructureTransform(pos, axis, angle)`；否则拒绝拆装并 `warnOnce`，不烤入（RIG-1 再处理，可复用 TK-005 flatten）。打样的 `stop` 先转回恒等姿态。
- **实体数据**：
  - 实体数据里的四元数（float）只在生成时、或客户端没有主人时用；
  - 服务端每 10 刻或姿态变化时才写；
  - 客户端以主人算出的为准，收到的新值与本地偏差超过 2° 才重定相位（TK-005 伺服不变量）。
- **存档与生成包**：`writeAdditional(tag, spawnPacket)`（`writeSpawnData` 调的就是它）写新键 `CraneRot`（四个 double）与 `CraneSpike`（轴、度每秒、起始游戏刻、转心）。
- `tickContraption` 只跑 actor，不自己动。

### 结构：`crane/rig/CranePartContraption extends Contraption`（顶层类）
- 在 `RadarAddonContraptionTypes` 末尾追加 `CRANE_PART = register("radaraddon:crane_part", …)`。
- 组装：框内每格 `capture` 后 `addBlock`；anchor = 转心方块；最后 `removeBlocksFromWorld`。
- `bounds`：以转心为中心的立方体，半边 = 所有方块角点到转心的最大距离。
- `canBeStabilized` 返回 false。

### 打样主人：`crane/rig/CraneRigSpike`（顶层类）
- 命令 `/radar_crane_rig spike <x1 y1 z1> <x2 y2 z2> <轴x> <轴y> <轴z> <度每秒>` 与 `/radar_crane_rig stop`：
  - **坐标** = 方块所在 level 的方块坐标。船上用船坞坐标（F3 的 Targeted Block），不支持 `~`。
  - 转心 = 框的中心方块。
  - 角度 = (游戏刻 − 起始刻) × 度每秒 / 20，绕给定轴。
- 服务端 `LevelTickEvent` END 遍历本 level 的打样部件，调 `setPose`。
- 客户端在 `EntityJoinLevelEvent` 时把部件登记进本类的表，在 `ClientTickEvent` END（世界 tick 之后）按同一公式 `setPose`。
- 表在 `LevelEvent.Unload` 和停服时清理。
- 所有入口先过 `VS2ReflectionHelper.isLiveMinecraftLevel()`。
- `stop`：转回恒等姿态后调 `disassemble()`，方块回原位。
- **探针**：每 5 秒一行 `[crane-rig] spike`，内容：
  - 部件数；
  - 服务端本 tick 打样总耗时（微秒）；
  - 矩阵偏差：用单位方向向量比较 Create 式 (x, y, z) 组成的矩阵和 Rᵀ，取最大偏差，不用船坞位置差。

### 渲染
`client/CranePartRenderer extends ContraptionEntityRenderer<CranePartEntity>`（顶层类），在 `ClientSetup` 注册。

### 明确不做
关节、组装切分、吊机控制（RIG-1～5）；非单轴直角姿态下的拆装（RIG-1）。

## 4 验收（不许删改）
### 离线：`tools/ai/test_crane_rig.py` 经 javac 跑真 `CraneRigMath`
- 四元数与矩阵互转，误差小于 1e-9；正变换后再反变换等于恒等；slerp 两端点正确、结果归一。
- **单轴锚**：X、Y、Z 三轴，θ 在 −360..360 每 7.5°，分解得 (θ, 0, 0) / (0, θ, 0) / (0, 0, θ)，角度按折叠后比较，另两角为 0。
- **Create 交叉核对**：用 create.jar（路径由参数或环境变量 `CREATE_JAR` 传入）加 SRG 名桩类（`net.minecraft.util.Mth` 的 `m_14031_` / `m_14089_`，`net.minecraft.world.phys.Vec3` 的 `f_82479_` / `f_82480_` / `f_82481_`），把分解出的 (x, y, z) 喂给 Create 真的 `Matrix3d` 的 asX/Y/ZRotation 和 multiply，结果逐元素等于 Rᵀ，误差小于 1e-6。覆盖单轴锚 + 1000 组随机姿态。缺 jar 时这一项打印 SKIP，**不记通过**。
- **分支与连续**：
  - 绕斜轴连续转一圈采样 360 点，相邻样本三个角都连续（相差小于 10°），万向锁 ±5° 内除外，那里只要重组误差小于 1e-9；
  - 任意纯 Y 轴转角，x = z = 0。
- **吸附**：`snapQuarter` 的结果是 24 种直角旋转之一，且离输入最近；`singleAxisQuarter` 能认出单轴直角、拒掉双轴组合。
- **变异**（本卡全是新类，没有"旧代码失败"可演示，用变异代替）至少抓到以下 5 个：
  1. 碰撞矩阵用 R 而不是 Rᵀ；
  2. 去掉分支选择；
  3. 四元数转矩阵某项符号反；
  4. slerp 不归一；
  5. 吸附选错。
- 源码检查（辅助，不算测试）：
  - 四个姿态出口都从同一个四元数推导；
  - `prevRot` 只在 `tickContraption` 开头写；
  - `lerpTo` / `teleportTo` 为空；
  - 实体、结构、渲染器、打样主人都是顶层类；
  - 新 ID、新键、`ContraptionType` 只追加。

### 游戏内（编译 / 实机执行者，部署后）
- **硬项**，地上 4 项 + VS 船上 4 项，任一不过就退方案 B：
  1. 3×3×2 方块绕 (1, 1, 0) 轴每秒 20° 转，渲染不抖；
  2. 人站在上面被带着走，不穿模、不掉下去；
  3. 右键结构上的拉杆有效；
  4. 座椅能坐，人跟着结构走。

  船上 4 项在履带车或船上重复上面四项，船开动时人仍跟着部件。
- **软项**（只记录）：
  - 同时 10 个部件时，服务端每 tick 打样耗时（探针行）和 F3 帧率；
  - 座椅视角是否跳、在部件上能不能跳；
  - 第二个客户端晚加入时看到的姿态是否正确；
  - 退出重进后相位是否连续；
  - `stop` 后方块是否原样放回。
- 日志：没有新的报错；`[crane-rig] spike` 行的矩阵偏差小于 1e-5。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过（Grok 4.7 本机 `compileJava` 输出末几行）
- [ ] 相关测试全跑
- [ ] 回归项：本卡全是新类，没有旧代码可回归；用第 4 段的变异清单代替（逐个列出并贴输出）
- [ ] 无吞异常；打样表在卸载世界 / 停服时清理
- [ ] 协议 / 存档键 / 注册 ID：新实体 ID `radaraddon:crane_part`，新 ContraptionType `radaraddon:crane_part`，新键 `CraneRot`、`CraneSpike`，无新包
- [ ] 不违反 TK-005 不变量

## 6 结果
- 代码（Opus，分支 `feat/crane-rig`）：
  - `crane/rig/CraneRigMath`、`CranePartEntity`、`CranePartContraption`、`CraneRigSpike`；
  - `client/CraneRigSpikeClient`、`client/CranePartRenderer`；
  - 注册：实体 `radaraddon:crane_part`、ContraptionType `radaraddon:crane_part`（追加）、渲染器、两条语言键。
- 离线：`test_crane_rig: 34 passed, 0 failed`，含：
  - Create 交叉核对：用 create.jar + SRG 桩类跑 Create 真的 `ContraptionRotationState.asMatrix()`，单轴锚 + 1000 组随机姿态，最大误差 2.4e-7；
  - 7 个变异全部抓到：R 与 Rᵀ 弄反、去掉纯偏航 / |x|+|z| 选支、忽略历史、四元数转矩阵符号、slerp 不归一、吸附选最远、万向锁把转角放进 x。
- 与卡的偏差（说明）：
  1. 选支规则加强为：纯偏航解优先 > 离上一 tick 的解最近 > |x|+|z| 小。测试发现只按 |x|+|z| 选，绕斜轴转动时会在两支之间跳（k=250 时 z 从 −122.6° 跳到 56.1°）。矩阵不受影响，但 Create 按 `yRotation` 的差值转座上玩家视角，一跳视角就甩。实体记住上一 tick 的角度。
  2. 客户端主人放在 `client/CraneRigSpikeClient`（只在客户端加载），不放在 `CraneRigSpike`，按项目规则客户端类与通用类分开。
- 编译：未跑（容器无游戏库，仅 javac 语法检查），待 Grok 4.7；实机：待验。


## 7 风险与未知
容器里判定不了，只能实机，对应第 4 段硬项：
- VS 对 Create 结构的兼容 mixin 是否覆盖自定义子类。`collideEntities` 按实体的世界盒搜索实体，船坞里的部件和世界里的玩家只能靠 VS 换算才相交。
- 船上右键射线：`ContraptionHandlerClient.rayTraceContraption` 能否命中船坞里的部件。
- 船开动时站在部件上的人是否跟着走。
- 10 个部件时的性能。

其余：实体数据四元数是 float 精度，客户端以主人计算为准，实体数据只作兜底。
- **申请（第 4 段日志项的阈值）**：
  - 探针行写两个偏差。`dev` 是本模组的矩阵运算，应约 1e-12，第 4 段"小于 1e-5"按它判。
  - `devCreate` 走 Create 真的 `Matrix3d`，里面用 `Mth.sin` / `cos`（65536 格查表，误差约 1e-4），Create 自带的结构实体一样带这个误差，预期约 2e-4。请审查同意 `devCreate` 只记录、不按 1e-5 判。

## 8 审查结论
审卡：Claude Fable 5.1 / 最高，2026-11-04。证据：`scratchpad/createref/create.jar` javap、`LoyalWingmanEntity`、TK-005、ROSTER/REVIEW。

**结论：修后可开工。** 方向正确（一个四元数喂四个出口，与 TK-005 不变量一致），但第 3 段缺的东西会让"退出重进不丢"和"座椅能坐"两项必挂，分解约定有一半概率写反而测试查不出来。下列 1–5 补齐后不必再审一轮，直接开工。

### 问题
1. **碰撞矩阵的方向没写死，测试对写反是盲的** → `ContraptionRotationState.asMatrix` 字节码：`matrix = I; if x!=0 matrix.multiply(asXRotation(rad(-x))); 同 y、z`，`Matrix3d.multiply` 是 `this = this × other`（m00' = m00·o.m00 + m01·o.m10 + m02·o.m20），asX/Y/ZRotation 是标准右手矩阵（asYRotation：m00=m22=cos，m02=sin，m20=−sin）。矩阵用途是**世界→局部**：`ContraptionCollider.worldToLocalPos(Vec3,Vec3,Matrix3d,float)` = `matrix.transform(rotateY(world−anchor, yawOffset)) + anchor`，`collideEntities` 里 `obb.setRotation(matrix)`，局部→世界用 `transpose()`（原地转置，offset 1151/1244 成对）。对照 `ControlledContraptionEntity`：`applyRotation = VecHelper.rotate(v, +angle, axis)`（标准 R_axis(angle)，rotate 的 Y 分支是 x'=x·cos+z·sin、z'=z·cos−x·sin），`getRotationState` 填 +angle → 矩阵 = R(−angle) = applyRotation 的逆。卡第 2/3 段只写乘法顺序不写方向；"1000 组分解重组等于原矩阵"用的是同一套实现，R 与 Rᵀ 搞反时照样全过 → §3 写死：`applyRotation` = R（局部→世界），碰撞矩阵 = Rᵀ，分解求 (x,y,z) 使 `Rz(z)·Ry(y)·Rx(x) = R`（等价 `Rx(−x)Ry(−y)Rz(−z) = Rᵀ`）。§4 加独立锚：Y 轴 θ 角 → 分解 (0, θ, 0)，且 CraneRigMath 的碰撞矩阵逐元素等于 Create `new Matrix3d().asYRotation(rad(−θ))`（交叉核对那条就用这个，三个轴各做一遍）。
2. **欧拉分解分支选错会改变碰撞路径** → 纯 Y 轴 120° 的 asin 分解给 (180, 60, 180)，矩阵相同但 `hasVerticalRotation()`（x≠0‖z≠0）变 true；`collideEntities` offset 2257：只有无竖直旋转才对站着的实体 `setOnGround(true)`，offset 1916 有竖直旋转时另加推挤；`ContraptionPlayerPassengerRotation` 用 `yRotation` 差值转座上玩家视角。结果：回转过 90° 玩家突然"离地"、视角跳 → 分解在两支解里取 |x|+|z| 最小者；§4 加：任意单轴任意角（−360..360）分解回该轴、另两角为 0；绕斜轴连续转一圈采样 360 点，相邻样本三个角都连续（万向锁 ±5° 内除外，那里只要重组误差 <1e-9）。
3. **插值与 tick 顺序** → `getContactPointMotion = toGlobalVector(toLocalVector(p, 0, prev), 1, prev) + (pos − prevPos)`：`applyRotation(pt=0)` 必须是上一 tick 姿态、pt=1 是当前；渲染 `ContraptionMatrices.translateToEntity` 用 `lerp(pt, xOld, x)`。`ControlledContraptionEntity.tickContraption` 开头 `prevAngle = angle`，新角由方块实体在实体之后 tick 写入，所以 prev≠cur → §3 写死：prevRot 只在 `tickContraption` 开头快照；主人 `setPose` 两端都在实体 tick 之后（`LevelTickEvent` END 或 BE tick），否则 prev==cur，渲染 20 Hz 抖；`getRotationState` 用当前四元数不插值（与 Create 一致），卡里"全部从同一个插值四元数"改成"同一个四元数，渲染/applyRotation 按 pt 插值，碰撞取当前"。
4. **客户端位置/姿态有两个来源** → `ControlledContraptionEntity` 把 `lerpTo(m_6453_)`、`teleportTo(m_6021_)` 覆盖为空才做到"不靠原版位置包"，卡没写；同时卡既要"四元数走实体数据"又要"两端按游戏刻各算"：客户端 `getGameTime` 与服务端可差 1–2 刻（SetTime 每 20 刻），实体数据每刻脏 = 每部件每刻一个包 → 覆盖 lerpTo/teleportTo 为空；写死优先级：客户端以主人算的为准，实体数据四元数只在生成/无主人时用，收到新值偏差 >2° 才重定相位（TK-005 伺服不变量做法），服务端每 10 刻或变化才写实体数据。还要写明客户端"主人"是谁：打样参数（轴、速度、起始刻、锚）随 `writeAdditional(spawnPacket=true)` 下发（`writeSpawnData` 就是调它），客户端 `EntityJoinLevelEvent` 登记到 `CraneRigSpike` 表、`LevelTickEvent` END 调 setPose；表在 `LevelEvent.Unload`/停服清理（REVIEW §4 静态状态）。
5. **卡漏掉的 Create 回调** →
   - `setPos(m_6034_)`：`ControlledContraptionEntity` 覆盖后在客户端对乘客 `positionRider`，不做则座上玩家客户端不跟（座椅验收必挂）。
   - `getStalledAngle`/`handleStallInformation(x,y,z,angle)`：float 装不下四元数；写死返回 0、只 setPos 不改姿态。
   - `makeStructureTransform`：`StructureTransform(BlockPos,float,float,float)` 构造器三个 if 顺序写 `rotationAxis/angle`，**只能一轴非零**（字节码）。24 种直角旋转不能用一个它表达 → 打样 `stop` 已先归零，这里写死"非单轴四分之一转时拒绝拆装并 `warnOnce`，不烤入"，RIG-1 再处理（可复用 TK-005 flatten）。
   - **Contraption 子类与 ContraptionType**：`Contraption.fromNBT` 按 type id 建对象，不注册读档回不来（"退出重进不丢"必挂）→ §3 加 `CranePartContraption`（顶层类，`RadarAddonContraptionTypes.register("crane_part")`，先例 `LOYAL_WINGMAN`），组装 = 框内每格 `capture/addBlock` 后 `removeBlocksFromWorld`；`bounds` 必须是包住所有旋转的立方体（半边 = 方块角点到转心最大距离，TK-005 11-03 不变量：Create 点击/碰撞/实体搜索按实体盒，`setPos` 用 `contraption.bounds` 设盒）。
   - 实体注册照 `LOYAL_WINGMAN`（`setCustomClientFactory`、`clientTrackingRange ≥ 128`），但 `setShouldReceiveVelocityUpdates(false)`。
   - `secondYRotation` 置 0，不覆盖 `getYawOffset`（基类返回 0）；注明 `worldToLocalPos` 会先按 yawOffset 绕 Y 再乘矩阵，本实体不走这条。
   - `setPose(anchor, rot)` 的 anchor 定义写清：= 实体 position = 转心世界坐标 − (0.5,0.5,0.5)（`toGlobalVector` = anchor + c + R(local − c)，c=(0.5,0.5,0.5)）。
6. **坐标 / VS** → 命令 `<from> <to>` 若用 `BlockPosArgument`，`~` 相对玩家世界坐标，在船上就错帧 → 写死"坐标即方块所在 level 的方块坐标（船坞），不支持 `~`"，或把玩家视线命中块经 `VS2ReflectionHelper` 转船坞坐标。所有入口先 `isLiveMinecraftLevel()`（AGENTS 必须项，卡未写）。探针"矩阵偏差"用方向向量算，不用船坞 ~2.8e7 的位置差；实体数据四元数是 float，1e-6 阈值勉强，改 1e-5 或两端用 double 算。**容器里无法判定、只能实机**：VS 的 Create 兼容 mixin 是否覆盖子类（`collideEntities` 用实体世界盒搜实体，船坞里的部件与世界里的玩家不相交，全靠 VS 转换）、船上右键射线（`ContraptionHandlerClient.rayTraceContraption`）、船开动时站人、10 部件性能——第 7 段逐条列出并与 §4 对应。
7. **验收可信度** → "回归测试在旧代码上失败"对全新类无意义：改为"≥4 个变异被抓到，逐个列出变异内容"，自检如实写"无旧代码，回归项不适用"。交叉核对 Create：create.jar 是 SRG 名生产 jar，`Matrix3d` 依赖 `Mth.m_14031_/m_14089_`、`Vec3` 字段 `f_82479_/f_82480_/f_82481_`，桩类必须用这些名字；jar 路径由参数/环境变量传入，缺 jar 时该项记"跳过"不记通过。`CraneRigMath` 不得依赖 JOML（容器无），自带 double 四元数，`Quaternionf` 只在实体边界转换。实机清单定硬项：地上四项 + 船上四项（渲染、站人被带走不穿模、右键、座椅）任一不过 → 方案 B；性能、座椅视角、跳跃为软项只记录。补：第二客户端晚加入看到正确姿态；重进后相位连续；10 部件服务端每 tick 耗时数值。
8. **卡头** → 基线 `408454cd6` 不含本卡（卡在 `28abc2810` 加入），改为含审后卡的提交。PL-013 §6 写 RIG-0 执行 = Grok 4.7（本机游戏），卡改成 Opus 云端写且自检预填"编译未跑"，等于免掉 REVIEW §1 / 模板要求的编译证据 → 卡头加一行"编译/实机：Grok 4.7 / xhigh（本机 `compileJava`、按 §4 实机）"作为准入一部分并由其填编译项，或按 PL-013 把执行者改回 Grok 4.7。部署："合并整合线后部署"与"不过就退回 B"矛盾：写明打样经 `integrate-*` 由 Grok 4.6 部署，不过时由 Opus 从整合线 revert。不许碰补 `wingman/*`；`RadarAddonContraptionTypes` 只许追加。

### 开工前必须补进 §3 / §4
- §3：矩阵方向与分解约定（1）、分支选择（2）、prevRot 快照与主人 tick 相位（3）、lerpTo/teleportTo/setPos/stall/makeStructureTransform 覆盖规则（4、5）、`CranePartContraption` + ContraptionType + bounds（5）、客户端主人与静态表清理、实体数据优先级（4）、坐标与 `isLiveMinecraftLevel` 规则（6）、anchor 定义（5）。
- §4 离线：单轴任意角分解锚 + 与 Create `asYRotation(rad(−θ))` 逐元素对照（1）、分支最小化与连续性（2）、万向锁 ±5° 样本（2）、SRG 桩与缺 jar 记跳过（7）、变异清单替代"旧代码失败"（7）。
- §4 实机：硬项/软项划分、第二客户端晚加入、重进相位连续、tick 耗时数值（7）；第 7 段列出只能实机判定的 VS 项（6）。
- 卡头：基线、编译/实机执行者、打样部署路径、不许碰补项（8）。
