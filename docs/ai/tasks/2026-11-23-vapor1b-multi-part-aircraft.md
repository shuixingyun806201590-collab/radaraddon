# VAPOR-1b 机翼凝结云：多条 VS 船拼成的飞机 + 动态结构（contraption）上的翼面

> 给执行者：这张卡就是你的提示词。验收不许删改。

- 状态：已实现待合（`feat/vapor-1`；多船容器已验，contraption 运行待验）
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
- **编译通过**：容器官方名 MC/Forge + VS 2.3 + Create 0.5.1.j 类路径（`VaporContraptions` 只用 Create 的 `AbstractContraptionEntity` / `Contraption` / `StructureBlockInfo`，不碰 ControlCraft）；整模组未编。
- **离线**：`test_vapor_extract.py` 20/20（新增 3 项：单片翼强制轴 + 外侧 / 内侧、同一片翼按整机处理会被自中线切开——即 1b 修的现象）；变异仍被杀。
- **运行已验（容器）**，r4/r5（`tools/ai/vapor/realgame/`，驱动的 `VaporVsFlight` 新增跟随者：机翼船在机身船坐标系里固定偏移，同刚体运动）：
  - 验收 2：F = 机身船 + 左翼船 + 右翼船。`here`：`aircraft 4: 3 part(s)`；左翼 `tipward -1 tip 0`、右翼 `tipward 1 tip 8`（翼尖在外端）；n=4 时 `sheet 0.94 tip 1.00 trails 48/48`，两侧翼面有雾片、两条翼尖线从真翼尖出发（[图](img/vapor1b/b2-turn-n4-F-three-ships.jpg)、[调试](img/vapor1b/b3-turn-n4-F-debug.jpg)、[静止](img/vapor1b/b1-debug-static-F-G.jpg)）。
  - r4 发现多部件时机身船上的平尾被当成翼面（单船时它因面积小被丢）；r5 加规则“组内面积不到最大面板 1/3 的面板不画”，机身船变 `no wing`，平尾无雾片。
  - 验收 4：单船 A 在 r4 同场景 n=4 `sheet 0.94 tip 1.00`、左右各 32 格 8 条带，与 VAPOR-1 相同。
- **验收 3（contraption）未做成，运行待验**：G 机在船坞里放 Create 机械轴承 + 超级胶，服务端 `assemble()` 成功（`running true`、翼根变空气），但客户端始终 `client contraptions: 0`、翼根仍是黄混凝土——服务端在船坞里的装配没同步到容器客户端，原因未查（可能是测试台里 VS 对船坞实体 / 方块的同步路径，与本模组代码无关）。[图](img/vapor1b/b4-turn-n4-G-contraption-wing.jpg) 里的黄翼是客户端残留方块，按普通船体翼面处理。代码另外也在船的世界包围盒里找 contraption（防 VS 把它们放在世界坐标）。
- 已知局限：分组靠“包围盒相接 + 速度相近”，两架编队贴身飞会被并成一架；相对机身倒装的部件跳过；部件间按最近轴对齐，大角度斜装舵面不认。
- **实机待验**：用户 ControlCraft 飞机（servo / joint 附属船、compact_flap / wing_controller）截图与 `/radar_vapor here`（应列出各部件）；舵面偏转时雾片是否跟板。

## 审查结论（Fable，11-23，审 `9e474630`）
**修后合：1 条必修，改完不用再审。** 只读了 `WingExtract` 的改动和 `VaporClient` 的分组 / `arrange`；没跑测试、没看截图、没看 `VaporContraptions` 与渲染。
- `WingExtract.extractPart` / `panels` / 单侧 `mainWing`：无问题。单部件路径与 VAPOR-1 逐行等价。
- 并查集分组、组轴、反向部件跳过、1/3 面板过滤：逻辑与卡一致，无问题。
- **必修：跨过机身中线的部件**（整片机翼单独成一条船、居中装在机身上；全动平尾同理）。`arrange` 里 `side` 接近 0，符号随姿态抖动 → `tipward` 在 ±1 间来回翻 → 每翻一次重跑一次 `extractPart`（毫秒级，最坏每 tick 一次），而且整片翼只算一侧、只有一个翼尖。修法：部件中心到主机中心的展向距离小于该部件展向长度的 1/4 时取 `tipward = 0`（按部件自己的中线切左右）；判定带滞回（进入 1/4、退出 1/3），或沿用上一 tick 的值直到越过退出线。补一条离线断言：居中的整片翼得到左右两块面板、两个翼尖。
- 建议（不挡合并）：
  1. 主机选择要粘住。现在按 `lastBlocks` 取最大，未扫完的船用包围盒体积 ×1e-6 顶替，扫描陆续完成时主机会换，飞机对象按主机 id 存，换一次就新建一架、旧的那架带着同一批部件再衰减一段。上一 tick 的主机还在组里就继续用它。
  2. 1/3 过滤会把小襟翼 / 副翼面板一起滤掉，卡 §2 第 6 条“襟翼偏转时雾片跟着板”对小舵面实际不成立。先在已知局限里写明，VAPOR-2 做雾幕时再决定小舵面要不要并进相邻主翼的条带。
- 已知并接受：贴身编队会被并成一架（这时过载取主机的、翼尖线只剩最外两条）；contraption 路径没有运行证据，合并后仍记运行待验。

## 必修处理（执行者，11-23）
- 跨中线部件：`arrange` 里部件中心到主机中心的展向距离 < 部件展向长度 1/4 → `tipward = 0`（按自身中线切左右）；> 1/3 → 单侧；之间沿用上一次（滞回）。判定抽成纯函数 `WingExtract.tipward`，离线新增 2 项：居中整片翼 → `tipward 0`、左右两块、两个翼尖；滞回进 1/4 出 1/3。离线 22/22，变异仍杀。
- 建议 1 已做：主机粘住（上一 tick 已是飞机主机的船继续当主机）。
- 建议 2 记为已知局限：1/3 面板过滤会滤掉小襟翼 / 副翼，所以“襟翼偏转时雾片跟着板”对小舵面不成立；是否并入相邻主翼条带留待后续。
