# VAPOR-1b 机翼凝结云：多条 VS 船拼成的飞机 + 动态结构（contraption）上的翼面

> 给执行者：这张卡就是你的提示词。验收不许删改。

- 状态：执行中
- 来源：用户 11-23（VAPOR-1 交付后）：“有些用户会使用动态结构比如说多个 vs 结构或机械动力结构（控制学的集成襟翼）”；问“两种都要？”答“两种都要”
- 执行：Claude（session_01AcTM7RGaBJXcDfcsLUAhSu，VAPOR-1 同会话）；审查：Fable 只看 `WingExtract` 改动与分组判定
- 基线：`feat/vapor-1@d9c7eaf1`（VAPOR-1 未合，叠在其上）｜分支：`feat/vapor-1`
- 部署：不部署｜不许碰：同 VAPOR-1；另不 import / 反射 ControlCraft（vscontrolcraft）的类
- 相关：[VAPOR-1](2026-11-23-vapor1-wing-detect-preview.md)、`blueprint/BlueprintControlCraft.java`（ControlCraft：`compact_flap` / `wing_controller` 是 Create 式 contraption；`servo` / `joint` / `slider` 生成附属 VS 船 + 约束）

## 1 问题（VAPOR-1 的现状，看代码得出）
- 机翼在**附属 VS 船**上：每条船单独判。机身船无翼面 → 不出；一整片机翼单独成船时被它自己的中线切成左右两块，翼尖一条在真翼尖、一条在翼根。
- 机翼在 **contraption 实体**里：方块不在船坞区块，完全读不到。

## 2 设计
全部客户端、无新网络包、无 Mixin。Create 类只在 `ModList.isLoaded("create")` 时由单独顶层类 `VaporContraptions` 触及。
1. **部件（`VaporPart`）**：一条 VS 船，或一个位于 VS 船上的 contraption 实体。每个部件有自己的格网与提取结果、自己的“部件 → 世界”坐标系（船：船变换；contraption：`toGlobalVector` 再叠船变换），tick 用 tick 变换、画时用渲染变换。
2. **分组（客户端推断，拿不到服务端约束）**：候选船的世界包围盒外扩 1.5 格相交、且速度差 < max(5, 0.2V) → 同一架飞机（并查集）。船上的 contraption 归它所在的船。组内方块最多的船是**主机**；判定（V、ω、离地）用主机。
3. **组坐标轴**：法向 = 自然提取翼面格最多的部件的法向（转到世界）；弦向 = 主机在其余两轴里尺寸更长的一条（主机有翼时用它自己的提取结果，含 VAPOR-1 的运行时交换）；展向 = 剩下的。
4. **部件的强制提取（`WingExtract` 新增选项）**：法向 / 弦向 / 展向强制为组轴在该部件坐标里最接近的轴；法向反向的部件跳过（记日志）。主机按中线切左右（原逻辑）；其余部件整块归一侧：侧 = 部件中心相对主机中心在展向上的符号，翼尖朝外。部件面积下限 6 格（不用整机 12 格下限）。
5. **翼尖**：每侧取所有部件翼尖中离主机中心最远的那个；每组两条翼尖线。
6. **雾片**：每个部件按自己的坐标系画自己的条带（襟翼偏转时雾片跟着板）。
7. 单部件飞机的行为与 VAPOR-1 完全相同（回归）。

## 3 验收（不许删改）
1. `test_vapor_extract.py` 增加：强制轴 + 单侧模式下，单独一片机翼（8×4、厚 1）→ 只有一侧一块面板、8 条带、翼尖在远离主机的一端；反向侧同理；原 17 项不变。
2. 容器真游戏：机身船 + 左右两条机翼船以同一刚体运动协调转弯 n≈4 → 两侧上翼面都有雾片、两条翼尖线都从真翼尖出发（截图）；`here` 显示同组 3 个部件。
3. 容器真游戏（能做到时）：VS 船上的 Create 轴承 contraption 机翼 → 被扫描、有雾片（截图）；做不到写明原因、记运行待验。
4. 单部件飞机回归：VAPOR-1 的 A/B/C/D 场景结论不变。
- 实机检查项：用户的 ControlCraft 舵面飞机（servo 附属船、compact_flap）截图。

## 4 结果（执行者填）
