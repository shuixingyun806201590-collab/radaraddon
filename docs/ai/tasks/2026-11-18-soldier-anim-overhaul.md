# SOLDIER-ANIM 士兵动作大改（参考分析 + 方案定稿 + 最小样片）

> 给执行者：这张卡就是你的提示词。第 4 段方案已定，照着做；第 5 段验收不许删改。本卡只做第一阶段：参考表、方案定稿、最小样片。用户认可样片后，另写第二阶段的卡。

- 状态：**审卡通过**（r5；r1 有条件 → r2–r4 核对 → r5 通过）。用户 11-18 已定方案 a。可按基线开 `feat/soldier-anim` 开工
- 来源：用户 11-18 看完 4D2a 录像后的原话（整合会话转达）："感觉很蠢 动作很僵硬 还需要你参考地狱尖兵这个电影来大改士兵的动作"。
  - 参考片写作"《Солнцепёк》制作方的俄乌战争片（用户称《地狱尖兵》）"。用户截图的片头字幕是"ОТ СОЗДАТЕЛЕЙ ФИЛЬМА «СОЛНЦЕПЕК»"；公开检索找不到能把具体片名对上的资料，所以不写片名。
- 优先级：排在手榴弹/烟雾弹和 4B1 后续项之前（整合会话 11-18）。行为上的"蠢"另见 [SOLDIER-BEH](2026-11-18-soldier-beh-dumb-review.md)。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；不允许替代
- 准入：
  - 能推送 GitHub；
  - 能跑 `tools/ai/soldier/realgame/` 台架（Xvfb、llvmpipe、ffmpeg）和 `tools/ai/test_soldier_rules.py`；
  - 能跑 Python 3 加 PIL，跑新写的 `tools/ai/build_soldier_rig.py`。美术源头不是手改 `.bbmodel`：art 分支的 `art/soldier_20261106/build.py` 是用代码生成模型、再写出 bbmodel 和 SamModels，而且依赖 scipy，容器里没有。所以本卡照 `tools/ai/build_soldier_rpg.py` 的先例，从现有 `soldier_rifle_*.json` 派生新骨架。
- 审查：Claude Opus 5.5 子会话，审卡最高强度、代码审查高强度。
  - 审卡 r1 提的疑问：按 roster，"新系统架构"属于 Fable 档。是否升档由整合会话决定；本卡沿用 4A-S 的先例。
- 基线：`feat/soldier-3@cd073b4e9`（含已过代码审查 r2 的 4B1；本卡以后有改动，随审卡结论更新）｜ 分支名：`feat/soldier-anim`，从该提交新开。4B1 合线后，本分支变基到整合线。
- 部署：**不合线、不部署。** 样片代码默认关闭，只有 `-Dradaraddon.soldier.animSample=true` 时才走新画法；用户认可之前，现有士兵的画法逐字不变。
- 相关技术卡：
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)：容器实跑与录像；
  - [TK-ART-001](../../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)：像素材质；
  - 索引里搜"骨骼 / GeckoLib / 动画"：只有旋翼、车钟的 GeckoLib 用法，没有士兵相关的。
- 文件范围：
  - `campaign/soldier/client/*`；
  - `campaign/soldier/SoldierMob.java`：只加客户端绘制状态字段；
  - `campaign/soldier/` 下新增纯 Java 类：`SoldierRig`（按骨骼分组掩码合并两层的每节点 9 个数，再加扭转和后坐）、`SoldierGait`（有符号的步态相位、按骨盆系速度选片段）、`SoldierIk`（两骨 IK）。采样（读轨道，依赖 gson）由 SamModels 的新方法输出数组，纯类不碰 gson；
  - `SoldierPose`、`SoldierBlend`：只加东西，不改现有方法；
  - `fleet/client/SamModels.java`、`SamNode.java`：只加士兵专用的新方法，舰队用到的方法逐字不变；
  - 美术：新写 `tools/ai/build_soldier_rig.py`。它读现有 `soldier_rifle_{hold,walk,aim,reload}.json`，拆腿、加 pelvis 和 spine、把 weapon 改挂到 torso 下，写出 `src/main/resources/assets/radaraddon/sam_models/soldier_rifle_rigs_*.json`（只做步枪兵一种，另起新文件名，不覆盖现有文件；新片段的占位关键帧也由它生成；带 `--check` 模式）。文件名用 `_rigs_`，不用 4F 一期的 `_rig_`：样片期间两边各管各的文件，GPT 交付 `soldier_<kind>_rig_*` 不会覆盖样片，`--check` 也不受影响。用户认可样片后，第二阶段再统一到 4F 的 `_rig_` 文件。`art/soldier_20261106/` 不动（它只在 art 分支上）；
  - `tools/ai/test_soldier_rules.py`、`tools/ai/soldier-tests/`；
  - `tools/ai/soldier/realgame/`：样片场景、逐帧日志字段、`frames.py` 正向运动学。
- 不许碰：
  - 服务端的行为、伤害、AI 状态机（归 SOLDIER-BEH）；
  - Registry ID、NBT、SavedData、网络包、实体数据（不加 DATA_*）；
  - 舰队、导弹在 SamModels 里的用法；
  - 现有 `soldier_*_*.json` 资源。
- **4F（GPT 美术卡）暂停**：4F 卡写着"不加新骨骼、骨骼名和层级必须和现有一致"（`2026-11-17-soldier4f-art-poses.md:13,61`），和本卡冲突。等用户回答第 7 段第 2 题后再决定 4F 怎么改。

## 1 目标
- 现代步兵的动作要"像人"：
  - 跑起来有步态，膝盖会弯；
  - 持枪时上身稳、腿在动；
  - 能边走边瞄（PEEK 横移时）；
  - 掩体后蹲姿、侧身探出射击；
  - 换弹、后坐有身体反应，而不是整个模型一起摆。
- 第一阶段做一个最小样片：台架里一个步枪兵按脚本走完下面这串动作，同一机位、同样的输入录两份（现版本、新做法），左右并排，附逐帧指标。
  1. 持枪跑动约 10 格；
  2. 冲到掩体后停下、蹲下；
  3. 侧身探出，横移 1–2 格并瞄准射击 2–3 发；
  4. 缩回；
  5. 蹲着换弹。

## 2 参考分析（来源：公开资料。看不到的写"推断"）
| 动作 | 要点 | 出处 / 性质 |
|---|---|---|
| 跃进（rush） | 每次暴露不超过约 5 s：起身、冲刺、扑倒或进掩体；跑动时躯干前倾，枪抱在胸前或低位，枪口朝前下 | 美军个人移动技术（rush / high crawl / low crawl）。ATP 3-21.8（2024 年 1 月版）目录里有"Movement Techniques"一节（3-26 页），正文未核到段落号；"不超过 5 s"出自旧版野战手册（FM 21-75 第 3 章），新版是否保留未核实 |
| 高姿 / 低姿匍匐 | 低姿匍匐全身贴地，最慢；高姿匍匐肘膝着地，躯干离地 | 同上；"掩体低于约 30 cm 用低姿"是旧版教材的说法，未核到新版段落 |
| 低位持枪移动（low ready） | 枪托抵肩或夹在腋下，枪口低于视线；走动时上身和枪基本不晃，腿在动 | 通用射击训练做法（公开资料，不专属哪支军队） |
| 走动中瞄准 | 屈膝、小碎步；骨盆以上稳定，头和枪一起转 | 推断：需要"上身瞄准 + 下身走步"分层 |
| 掩体后射击 | 跪姿或蹲姿，从掩体侧面探出，露出的身体尽量少；打完缩回 | 推断 |
| 换弹 | 枪口不离开威胁方向，枪略压低；左手换弹匣；蹲姿或跪姿 | 推断 |
| 投掷、回头看队友、手势 | 侧身、后引、前送，投完马上蹲下；头和上身转向队友，腿不动 | 推断（第二阶段做） |
| 中弹、被压制、拖拽伤员 | 按受力方向踉跄，先软膝再倒地；缩头贴向掩体；抓肩带后撤 | 推断（第二阶段 / 4C 做） |
| 参考片本身 | **执行方看不到影片画面**，整合会话已请用户提供 5–8 类镜头。收到素材后，在本表加一列"对应镜头" | 待用户素材 |

## 3 现状诊断（已证）
- **骨架**：5 个兵种、18 个文件都是 14 个节点。层级是：
  ```
  root
    right_leg / left_leg          （一节，没有膝盖）
    torso
      body
      head → nose, hat
      right_arm → right_forearm   （已经有肘）
      left_arm  → left_forearm
    weapon → magazine             （挂在 root 下，和 torso 平级：枪不随躯干转）
  ```
  - 枢轴（`soldier_rifle_hold.json`）：腿 y=0.75；torso y=0.875；头 y=1.5；上臂 (±0.312, 1.375)；前臂 (±0.375, 1.125)；枪 (-0.2, 1.238, -0.25)。腿是一个 0–0.75 高的方块。
- **片段**：每个兵种有 hold、walk、aim、reload（RPG 和维尔巴没有 reload）。CROUCH、RUSH、PRONE、THROW、SIGNAL、DRAG、DOWNED 都没有美术，用降级画法代替：`SoldierPose.fallback`、`SoldierPose.java:16,56-57`；渲染器的 `drawFlat`、`drawCrouch` 见 `SiegeSoldierRenderer.java:113,148-171`。
- **"停下才举枪"首先是服务端规则**：
  - ENGAGE 和 ANGLE 都不移动（`go=GO_NONE`）；
  - 开火要先停步（`SoldierBrain.java:127-129` 的 `mayFire(stoppedTicks)`）；
  - 走路类状态不调用 `face()`（`SoldierBrainGoal` 的 `face`）。
  - 服务端写出"AIM 且在移动"的只有 PEEK（`SoldierBrain.java:118`，以 RUN 速度横移）。所以客户端做了分层，也只有 PEEK 能演出边走边瞄；更多场合属于服务端行为，归 BEH 和第二阶段。
- **脚滑来源**：
  - PEEK 移动时播的是 aim 片段，腿不动；
  - 受伤找掩体时一边走一边换弹（`SoldierBrain.java:98`），播 reload 片段，腿不动；
  - 4A-S 量到"移动中画 hold"有 228 帧。
  - walk 片段的相位来自原版 `walkAnimation`，对速度做了 0.4 的平滑并取 min(4×位移, 1)，不严格等于移动距离。
  - 脚滑的量值目前没有测过（第 5 段要补测量）。
- **转向、死亡、后坐**：都是整个模型的刚体变换（`SiegeSoldierRenderer.java:146-147,155-163`）。
- **渲染路径**：士兵从原版传进来的 `MultiBufferSource` 里取 `entityCutoutNoCull` 来画（`SamModels.java:68`，`SiegeSoldierRenderer.java:175`）。按项目的"世界渲染用自有 buffer"约束，这是合规的：约束的本意是不在 RenderLevelStage 里用全局 `Tesselator`（`README.md:45`，`工作经验/lessons/runtime-boundaries.md:13`）。下面三个方案都不违反这条约束，它不是比较项。
- **LOD**：按面的边长分三档裁剪（`SoldierLod.java:12`，`SamNode.java:113-122`）。
- **性能**：唯一的实测是 spark 测得士兵约占渲染线程 5%（`SoldierLod.java:4` 的注释）。4A-S 只比较了 FPS（44 对 44），没有量过 CPU 耗时。

## 4 方案定稿
### 4.1 比较（已核实）
| | a 扩展 SamModels（**样片选它**） | b GeckoLib 骨骼动画 | c 混合 |
|---|---|---|---|
| 依赖 | 无新依赖 | 已有：`mods.toml:105-110` 强依赖 geckolib `[4.2,)`，两端都要；`build.gradle:354` 编译用 4.7（`libs/` 不在仓库里；运行时是整合包自带的版本，是否为 4.7 待在本机核对）。4.7 jar 里的 LICENSE 是 MIT（审卡者下载核实） | 同 b |
| 枪的网格 | 支持（SamNode 读任意四边形）。步枪 401 个面里 53 个不轴对齐，枪占 233 个面 | **GeckoLib 4.7 不画 Blockbench 的 mesh 元素**（`BakedModelFactory`、`GeometryTree` 只生成方块），枪要用方块重做，或者另外挂 SamModels | 枪挂 SamModels |
| 加骨骼 | 改数据：`.bbmodel` 加骨骼后重新导出（GPT 本来就是用 bbmodel 加导出脚本出 SamModels）；SamNode 能读任意节点树 | Blockbench 原生 | 同 b |
| 分层（上身、下身） | 自己写：按骨骼分组，分别从两段片段采样 | 多个控制器作用在同一骨骼时是**后执行的覆盖前面的**，不叠加；只能把骨骼分给不同控制器，或者用代码改骨骼 | 同 b |
| IK、扭转、后坐 | 纯 Java 算，可以离线测试 | 用代码改骨骼，必须每帧设置、用完复位（`ThrownWheelRenderer.java:88-90,113-115` 的做法），因为所有实例共用同一份模型 | 同 b |
| LOD | 有，沿用现有的 | 没有，要自己做 | 自己做 |
| 4A-S 资产 | 混合数组、后坐曲线、台架指标都保留 | 大部分重写 | 大部分重写 |
| 实体接入、类结构 | 不变 | 要么 `SoldierMob` 实现 `GeoEntity`（双端公共类），要么用纯客户端的 `GeoReplacedEntityRenderer`；GeoModel 必须是顶层类（参照 `TrackGeoModel`，不能学旋翼那样写成嵌套类） | 同 b |
| 网络 | 不变 | 必须禁止 `triggerAnim` 和 GeckoLib 的同步数据（它们走 GeckoLib 自己的网络通道） | 同 b |
| 台架 | 不变 | 台架只用 Forge 类路径（`build.sh.txt:42-45`），要补官方名版的 GeckoLib jar 和 `mods.toml.txt` 声明 | 同 b |

**定稿**：样片用 a。理由：枪的网格、LOD、4A-S 的混合和指标都能保留；新逻辑是纯 Java，可以离线测试；台架不加依赖。
- 如果用户坚持要 GeckoLib，就改用 c，并写死这些缓解办法：枪用 SamModels 挂在手部骨骼上；LOD 自己做；控制器按骨骼集合分开；用 `GeoReplacedEntityRenderer`；禁止 `triggerAnim`；台架补 jar。这时另写一张卡（用户 11-18 已选 a，不走这条路）。

### 4.2 新骨骼（步枪兵，样片专用文件 `soldier_rifle_rigs_*`；保留旧名字，减少 4F 返工）
```
root
  pelvis                 枢轴 (0, 0.75, 0)            新增：骨盆朝向 = 腿的朝向
    right_leg（大腿）     枢轴 (-0.125, 0.75, 0)        原腿的上半段 0.375–0.75
      right_shin          枢轴 (-0.125, 0.375, 0)       新增：原腿的下半段 0–0.375（膝盖）
    left_leg / left_shin  对称
    spine                枢轴 (0, 0.75, 0)            新增：上身相对骨盆的扭转和前倾
      torso（胸）         枢轴 (0, 0.875, 0)            保持现有的 body、head、arm、forearm
        weapon → magazine                             从 root 挪到 torso 下：枪随上身转
```
- 腿的方块按膝盖高度拆成两段，由 `build_soldier_rig.py` 完成。
- **weapon 换父节点要做坐标换算**：SamNode 的枢轴是模型空间的绝对坐标，子节点继承父节点的矩阵；torso 静止时自带 40° 偏航（`r=[0,40,0]`），片段里也有关键帧。所以脚本要把 weapon 的静止旋转和每一帧的关键帧都换算到 torso 的局部坐标系：先算世界矩阵，再左乘 torso 世界矩阵的逆，按 SamNode 的 Z→Y→X 顺序分解成欧拉角。这样在旧片段的每个采样时刻，weapon 的世界变换和旧文件一致，误差 ≤ 1e-3（验收 2）。

### 4.3 动作片段（样片只做这几段，都放进 `soldier_rifle_rigs_*`）
| 片段 | 用途 | 驱动方式 |
|---|---|---|
| `stand` | 下身：站立（HOLD、静止瞄准、静止换弹、WALK 停后 6 tick） | 静止 |
| `run` | 下身：跑步循环，膝盖弯曲 | 相位由 `SoldierGait.step` 按位移推进，不用 `walkAnimation` |
| `walk_low` | 下身：低姿碎步前进（移动中换弹、蹲行） | 有符号相位：骨盆前向的位移分量，倒走时相位往回走 |
| `strafe_l` / `strafe_r` | 下身：左右横移碎步（PEEK 横移） | 相位增量取侧向分量的绝对值（左右分成两段片段） |
| `crouch` | 下身：蹲 | 静止 |
| `aim` | 上身：举枪瞄准 | 枪口方向 = `yHeadRot` 加俯仰 |
| `low_ready` | 上身：低位持枪（跑动时） | 静止加呼吸 |
| `reload` | 上身：换弹 | 时间驱动，复用现有 reload 的时长 |

### 4.4 求值（新纯类，可离线测试）
- `SoldierRig.evaluate(lower, lowerT, upper, upperT, pelvisYaw, aimYaw, aimPitch, kick, out float[nodes*9])`：
  - 下身组（pelvis、腿、小腿）从 lower 片段采样；
  - 上身组（spine 及以下）从 upper 片段采样；
  - **骨盆的目标朝向**（R1）：上身层是 aim 或 reload 时，取瞄准方向（yHeadRot）；其他时候取实体身体朝向。骨盆以 `approachYaw`（30°/tick）逼近目标朝向。spine 补上 `aimYaw − pelvisYaw` 的扭转，上限 ±60°（`TWIST_MAX`），只用来吸收骨盆还没转到位的差值；
  - **下身片段不要求骨盆朝向速度方向**：每帧把位移换算到骨盆坐标系（前向 f、侧向 s）。前进类和横移类按 θ = atan2(|s|, |f|)（取值 0–90°，前进和后退都算前进类）选择，**带滞回**：当前是前进类时，θ > 55° 才切到横移类；当前是横移类时，θ < 35° 才切回前进类。前进类相位增量取 f（有符号，倒走为负）；横移类按 s 的符号选 `strafe_r` / `strafe_l`，相位增量取 |s|。两类片段共用一个相位，各片段的左脚触地都在相位 0、右脚触地都在相位 0.5，切换时脚步不乱。PEEK 时骨盆朝瞄准方向，位移在骨盆系里几乎全是侧向，所以选横移片段，腿横着迈步，不会侧滑（R1）；
  - 后坐作用在 spine 和 torso，用 4A-S 的 `kick` 曲线，不再整个模型后仰。
- `SoldierIk.twoBone(hip, knee, ankleTarget)`：两骨 IK。样片里只用于蹲姿时让脚保持着地，跑步循环不用 IK。
- `SoldierGait.step(phase, dx, dz, pelvisYaw)` 返回 {新相位, 片段 id}：把位移换算到骨盆系，按上面的规则选片段；相位按**有符号**分量除以步幅累加（不是累计距离），静止时冻结，倒走时减小。
- 姿态到上下身片段的映射，客户端从现有实体数据推断，不加新数据：
  | 服务端姿态 | 移动中 | 静止 |
  |---|---|---|
  | WALK / RUSH | run + low_ready | — |
  | AIM | walk_low + aim | 看上一个姿态：前一个是 CROUCH 就 crouch + aim，否则站姿 + aim |
  | RELOAD | walk_low + reload | 前一个是 CROUCH 就 crouch + reload |
  | CROUCH | walk_low（蹲行）+ low_ready | crouch + low_ready |
  - "上一个姿态"取自现有的 `clientBefore`，属于客户端推断；第二阶段可能要加实体数据，见第 8 段风险。
  - WALK、RUSH 静止时：`settle` 会让 WALK 在停下后最多再保持 6 tick（`SoldierPose.java:34,41-45`）。这期间下身用站立片段（hold 的腿），上身用 low_ready。
  - **HOLD 也走新画法**：下身用 stand，上身用 low_ready（R3）。只有 SIGNAL、PRONE、THROW、DRAG、DOWNED 在开关打开时走旧画法。这些姿态和新画法之间切换时，节点数从 18 变 14，混合数组重新分配，这一帧硬切，没有过渡（`SiegeSoldierRenderer.java:130-136`）。样片序列里不出现这几个姿态，第二阶段再补。
- **层过渡**：上身或下身的片段 id 一变（不论服务端姿态变没变），就从这一层上一帧画出的节点值开始，按 `SoldierBlend.weight` 过渡 4 tick。两层各自记录自己的起点。
- 绘制：`SamModels` 新增 `drawSoldierRig(id, float[] nodes, ...)`，按数组画（同 4A-S 的 `drawSoldierBlend` 的做法）。分层过渡沿用 `SoldierBlend.weight`，逐节点、上下身分开过渡。

### 4.5 4A-S 代码保留清单
- 保留：
  - `SoldierPose.settle`（服务端，和渲染无关）；
  - `approachYaw`（改为只管骨盆，上身另有扭转上限）；
  - `clampDt` 和首帧处理；
  - `weight`（分层过渡）；
  - DATA_FIRE 和 `kick` 曲线（作用点改为 spine 和 torso）。
- 有真动画的姿态，不再走 `drawCrouch` 压扁和 `drawFlat` 放倒（已经由 `own` 控制）。
- 死亡时整个模型侧倒 90°：留到第二阶段。

### 4.6 样片怎么驱动
- 台架新场景 `SCENE=anim`：驱动脚本让一个步枪兵按固定路线和固定姿态序列走完第 1 段那串动作，新旧两版输入完全相同：
  - 关掉这个兵的 `SoldierBrainGoal`：台架用反射把它从 goalSelector 移除；
  - 驱动直接设导航目标和 `setSoldierPose`；
  - 朝向（R2）：同一 tick 里，`face()` 写进去的 yRot 会被后面运行的 MoveControl 覆盖。所以驱动在**实体自己的 tick 之后**再设 yHeadRot 和 xRot（服务端 tick 的 END 阶段），PEEK 段用 MoveControl 的 `strafe` 让身体保持对着目标：进入 PEEK 段先调 `getNavigation().stop()`（导航有路径时每 tick 都会把 strafe 覆盖掉），横移距离用 strafe 速度和持续 tick 数控制，PEEK 段结束后再恢复导航。这和生产环境的 PEEK（导航横移加 `face()`）不同，结果段要写明。
- 两份录像用同一个场景跑两遍，差别只在 `-Dradaraddon.soldier.animSample` 开或关。
- 上身瞄准方向用 `yHeadRot` 和 `xRot`。
  - 脚本场景里，这只能证明驱动脚本本身是对的。
  - 生产环境靠的是 AI 的 `face()` 加原版 LookControl，所以要在 AI 场景里另量一次：用 4D2a 的 `SCENE=battle` 中 PEEK 的帧，记下 `yHeadRot` 和目标方向的夹角，照实写出数值。
  - 同时核实原版对头和身体相对转角的限制（`getMaxHeadYRot`，SoldierMob 没有覆写），量出纯横移时头和目标的夹角。
  - AI 场景里夹角大于 10° 的话，**第二阶段可能要把瞄准朝向同步给客户端**：客户端不知道兵在打谁，同步的实体数据只有 KIND、POSE、SHOUT、FIRE（`SoldierMob.java:24-29`）。加数据属于实体数据改动，要审。本卡只记录数值，不判失败。

## 5 验收（第一阶段，不许删改）
1. **参考表**：第 2 段每一条有出处（写到章节或页），或写明"推断"。收到用户素材后，补"对应镜头"一列。
2. **骨架与资源**：`soldier_rifle_rigs_*.json` 由 `tools/ai/build_soldier_rig.py` 从现有文件派生，`--check` 能复现。骨骼名、层级、枢轴与 4.2 一致。离线测试读入这些文件，校验节点树、枢轴和腿段高度；还要按正向运动学算 weapon 的世界变换，和旧文件比：在旧片段的关键帧时刻误差 ≤ 1e-3，在相邻关键帧的中点误差 ≤ 1e-2（查插值偏差）。误差用 4×4 世界矩阵元素的最大差（位置以格计）。分解出来的欧拉角要解卷绕：相邻关键帧之间差值小于 180°，因为 SamTrack 是对欧拉角做线性插值的。脚本还要写出 `soldier_rifle_rigs_*.png`：复制现有步枪贴图，现有 4 张的 md5 相同。
3. **纯类测试**（`SoldierChecks` 新增 `anim` 段）：
   - `SoldierRig`：两组骨骼各自只从自己的片段采样；扭转在 ±60° 截住；超出部分转给骨盆；`kick` 只作用在 spine 和 torso。
   - `SoldierIk`：目标点可达时脚落在目标点，误差 ≤ 0.01 格；不可达时腿伸直、指向目标；膝盖朝前。
   - `SoldierGait`：相位按骨盆系有符号分量推进，静止时冻结，倒走时减小；横移时选 `strafe_l` / `strafe_r`，相位取侧向分量。
   - 变异体全杀，至少包括：分组串了、扭转不截、IK 膝盖朝后、相位按时间推进。
4. **样片**：`SCENE=anim` 新旧两份，左右并排，10–20 s，≤ 5 MB，中文字幕，标出每个动作。
5. **逐帧指标**（台架逐帧记下每个节点的 9 个数，以及 drawYaw、kick、目标位置；`frames.py` 按 SamNode 的变换顺序：平移 → Z → Y → X → 缩放，做正向运动学，算出脚底和枪口的世界坐标）。新旧两组数值都要给出：
   - **脚滑**：每帧取较低的那只脚，离地面不超过 0.05 格算"触地"；量它的水平位移，单位格/tick，要给中位数和 p95，必须包含 PEEK 横移和移动中换弹这两段。新做法 p95 ≤ 0.03 格/tick，且不高于现版本。
   - **上下身分离**：PEEK 横移、横移速度 > 0.1 格/tick 且姿态为 AIM 的帧里，腿的摆角幅度 ≥ 15°，且枪口方向和目标方向的夹角 ≤ 10°。现版本预计不满足（腿不动），照实给出数值。
   - **切换跳变**：只量切换后 BLEND（4 tick）内的帧。"切换"包括服务端姿态的切换和任一层片段 id 的切换。每个节点每 tick 的角度变化 ≤ 32°（沿用 4A-S 验收第 8 条）。
   - **转身**：骨盆 ≤ 30°/tick；上身相对骨盆的扭转 ≤ 60°。
   - **性能**：在渲染调用前后打 nanoTime。站位写死：56 个兵排成 7×8 方阵，间距 2 格，方阵中心离摄像机 10 格，摄像机朝向方阵；实测核对全部在 LOD 第 0 档（`SoldierLod.NEAR=20`）。移除这些兵的 AI，由驱动按同一套脚本让全部兵在映射内的姿态之间循环：跑、PEEK 横移、蹲、换弹、站立各占一段。这样开关打开时量的确实是新画法。分别在开关开、关两种情况下，给出每帧士兵渲染总耗时的中位数和 p99。判定：新做法的中位数和 p99 都 ≤ 现版本 × 1.3。绝对值只记录，不判（llvmpipe 下没有依据）。FPS 只作参考。
6. **回归**：
   - 现有离线测试全过，旧变异体全杀；
   - 舰队用的 `draw`、`raw`，`SamNode.draw`，4A-S 的 `rawSoldier`、`rawSoldierBlend`、`drawSoldier`、`drawSoldierBlend`，都与基线逐字相同（脚本比对）；
   - 样片开关关闭时，源码层面走原代码分支（脚本比对渲染器里开关判断之外的部分），运行时的 4A-S 指标仍在 4A-S 卡的阈值内（AI 场景每次跑的结果都不同，不要求和基线逐项相同）。
7. **观察项**（BEH 卡 D8）：在样片的近景里看"原地转圈"和"停步开火的时机"，写进结果，不设阈值。
8. **用户认可**：样片交给用户。用户说"可以"之后才写第二阶段的卡（全兵种、全姿态、4F）；不认可就按意见改样片。

## 6 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：容器没有 Gradle 时，写明用台架编译过；整包编译由整合会话做
- [ ] 离线测试和变异体：通过数
- [ ] 新测试在基线上失败（贴输出）
- [ ] 舰队方法逐字未变（贴比对输出）
- [ ] 开关关闭时，现有兵的指标与基线相同
- [ ] 协议、存档键、注册 ID、实体数据：未改
- [ ] 顶层类；无吞异常；客户端新增状态挂在实体上，随实体释放

## 7 给用户的题（经整合会话转达）
1. 最想要的参考镜头，5–8 类，截图或几秒片段都行：
   1. 持枪跑动的侧面全身；
   2. 冲到掩体后蹲下或靠墙的那一下；
   3. 掩体后侧身探出射击再缩回；
   4. 跪姿或卧姿射击；
   5. 全身换弹；
   6. 中弹的反应或倒地、拖拽伤员；
   7. 投掷手雷或烟雾弹；
   8. 小组交替跃进的远景。
2. 大改要给士兵骨架加骨骼（膝盖、骨盆、脊柱，枪改挂到躯干下）。代价是 4F（GPT）已经出的姿态资源要在 `.bbmodel` 里补骨骼、重新导出，4F 卡的"不加新骨骼"规定要改。是否接受？
3. 是否坚持用 GeckoLib？卡里推荐继续扩展现有格式（枪是网格，GeckoLib 4.7 画不出来）。

**用户 11-18 最终答复**（整合会话转达，以此为准）："同意你的推荐，**不用 GeckoLib**，扩展现有的 SamModels 格式，加膝盖、骨盆、脊柱，枪挂在躯干下；上下身分层、IK、后坐用纯 Java 计算。4F 已出的姿态要补骨骼后重新导出。"本卡按方案 a 执行；4F 卡已按 4.2 的新骨骼改写（见 4F 卡第 3 段）。

第一次答复（已被覆盖）："动作大改换成 GeckoLib 骨骼：接受，4F 美术按新骨骼重做；先出最小样片给用户看。"
- 执行方注：用户答的是 r1 时期的题。用户最终选 a，本卡照方案 a 执行。如果以后改选 GeckoLib，就另写卡，或者本卡出新版重新审；本卡的验收是按方案 a 写的，不能在本卡里直接改走 c（R5）。

## 8 风险
- 客户端推断"蹲着换弹"和"探身方向"，靠的是上一个姿态；服务端状态更复杂时可能推断错。第二阶段可能要加实体数据（会改网络字段，要审）。
- 瞄准朝向：客户端只有 yHeadRot，而原版限制头和身体的相对转角，生产环境纯横移时可能对不准目标。第二阶段可能要同步瞄准朝向（实体数据，要审）。
- 边走边瞄，服务端目前只在 PEEK 时出现，其他情况属于行为改动，归 BEH 和第二阶段。
- llvmpipe 下的耗时不代表玩家机器，只作新旧相对比较。
- 样片的观感最终靠美术。执行方先做占位关键帧；4F 接手前，用户看到的是"动作结构对不对"，不是成品。

## 9 结果（执行者填）

## 10 审查结论（审查者填）
- **审卡 r1（Opus 5.5 子会话，最高强度，11-18）：有条件通过**，必须改 M1–M10：
  - M1：第 3 段的事实；
  - M2：第 4 段的事实与 GeckoLib 限制；
  - M3：方案、骨骼、4A-S 保留清单；
  - M4：样片怎么驱动；
  - M5：指标定义；
  - M6：回归；
  - M7：文件范围；
  - M8：卡头与自检；
  - M9：验收段号和基线；
  - M10：4F 暂停、用户题、D8 观察项。
  
  r2 已全部改入。疑问已记在卡头（升档）、4.1（整合包运行时的 GeckoLib 版本）、第 2 段（条令段落号）。
- **核对 r2（同一子会话）：仍需改**。
  - 必改 N1–N4：
    - N1 美术源头：bbmodel 是产物，不是源头，改为新写派生脚本；
    - N2 weapon 换父节点要做坐标换算；
    - N3 PEEK 横移会侧滑，改为骨盆系分量选片段，加 strafe 片段和有符号相位；
    - N4 样片驱动要关掉 goal、照 face() 设朝向，瞄准误差要在 AI 场景另量。
  - 建议 N5–N8：
    - N5 层过渡的触发条件，以及表外姿态怎么画；
    - N6 回归和性能阈值改成可控的；
    - N7 基线改成 9f8403af1；
    - N8 纯类不碰 gson，回归比对补上 draw 系方法。另外，4F 卡的状态行由整合会话去改。
  - r3 已全部改入。
- **核对 r3（同一子会话）：仍需改**。
  - 必改 R1–R5：
    - R1 骨盆目标朝向；前进、横移切换的滞回；触地相位对齐；
    - R2 瞄准来源：客户端不知道兵在打谁；驱动在实体 tick 之后设朝向，PEEK 段用 strafe；`getMaxHeadYRot` 要核实；
    - R3 HOLD 纳入新画法；性能场景移除 AI、用脚本让兵循环各姿态；
    - R4 weapon 欧拉角解卷绕；中点误差另定阈值；贴图要复制；
    - R5 第 7 段和 4.1 节的矛盾，用户已选 a。
  - 顺手改 R6–R8：
    - R6 strafe 相位写法统一；
    - R7 基线；
    - R8 方阵距离改为 10 格，并实测核对 LOD 档。
  - r4 已改入。
- **核对 r4（同一子会话）：仍需改，S1–S4 四处小改**：
  - S1：θ 折叠到 0–90°，倒走不会再被选成横移片段；
  - S2：PEEK 段用 strafe 时先停掉导航；
  - S3：基线写死；
  - S4：样片文件改名为 `_rigs_`，和 4F 的 `_rig_` 分开。
  - 低项也改了：误差单位、骨盆朝向的条件。
  - r5 已改入。
- **核对 r5（同一子会话）：通过**。给执行的三条提示：
  1. `SoldierGait.step` 要把当前片段类别（前进类或横移类）一起传进去，或者返回带状态的结果，滞回才做得出来；
  2. `anim` 段补两项测试："折叠后倒走仍是前进类"和"55°/35° 滞回"，并配两个变异体：不折叠、去掉滞回；
  3. 原版 `getMaxHeadYRot` 的限制要实测；是否升到 Fable 档，交整合会话决定；条令出处补齐段落号。
