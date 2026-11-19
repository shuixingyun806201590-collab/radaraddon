# SOLDIER-4F 步兵新姿态美术（手势、蹲、冲刺、卧倒、投掷、拖拽、倒地）+ 友方外观

> 给执行者：这张卡就是你的提示词。第 3 段的格式和命名已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：r3 草稿（11-18：二期按 [SOLDIER-ANIM2](2026-11-18-soldier-anim2-rollout.md) 的新画法改写，见 3.0b；整合会话确认二期未开工）。r2：**按 SOLDIER-ANIM 新骨骼改写**（用户 11-18 拍板：不用 GeckoLib，扩展 SamModels，加膝盖、骨盆、脊柱，枪挂到躯干下；4F 已出的姿态要补骨骼后重新导出）。分两期：一期可以马上开工，二期等用户认可 ANIM 样片之后再开工。r1 的"不加新骨骼"作废
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md)（用户 11-17 拍板：方案 B，4F 给 GPT 美术会话）
- 执行：GPT 美术会话（交付过 art/soldier-20261106 那一位）；允许替代：soldier 会话生成占位（见第 3 段末）
- 准入：执行者必须能把文件推到 GitHub 的 `art/soldier-4f` 分支；做不到就把文件交给用户，由用户转交 soldier 会话入库
- 审查：Claude Opus 5.5 / 高（soldier 会话审格式、离线渲染预览，进游戏由用户看）
- 基线：art/soldier-20261106 @f4eb1f54 的 GPT 原画和格式；当前模型在 `integrate-20261014`：`src/main/resources/assets/radaraddon/sam_models/soldier_*`
- 部署：本卡不部署；soldier 会话接入代码后随 SOLDIER-4A 合线
- 相关技术卡：[TK-ART-001](../../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)（像素材质、四阶配色）
- 不许碰：现有 `soldier_<kind>_<pose>.json/png` 不改，也不删。新骨骼的文件一律另起名 `soldier_<kind>_rig_<pose>`，等代码切换完成后再由 soldier 会话下线旧文件。骨骼名和层级以 [SOLDIER-ANIM](2026-11-18-soldier-anim-overhaul.md) 第 4.2 节为准，不得自行增删

## 1 目标与玩家可见结果
SOLDIER-4A/4B/4C 让敌我步兵会打手势、蹲着走、冲刺跃进、卧倒、丢手雷/烟、拖伤员、倒地。每个动作都要有自己的模型动画，进游戏一眼能认出来。
友方步兵（SOLDIER-4D2）要和敌兵一眼分清，否则玩家会打自己的兵。

## 2 已证事实
- 每个文件是一个"兵种 × 姿态"的 SamModels JSON：`soldier_<kind>_<pose>.json`，配一张同名 256×256 贴图 `textures/sam/soldier_<kind>_<pose>.png`。
- 骨骼树（以 `soldier_rifle_aim.json` 为例）：
  ```
  root
    right_leg
    left_leg
    torso
      body
      head
        nose
        hat
      right_arm
        right_forearm
      left_arm
        left_forearm
    weapon
      magazine
  ```
  - 每个节点有 `p`（位置）、`r`（旋转）、`ready`/`launch` 两条关键帧轨道和 `q` 面片（每片 32 个 float：x, y, z, u, v, nx, ny, nz × 4）。
  - 模型面朝 -Z，原点在脚底，单位是方块。
- 兵种：rifle、lmg、sniper、verba、rpg（rpg 是 soldier 会话用 `tools/ai/build_soldier_rpg.py` 在 verba 身体上生成的）。
- 播放方式（`SoldierPose.frame`）：
  - hold 和 walk 循环播放；
  - aim 有抬起、保持、放下三段；
  - reload 只播一次。
- 贴图里原画用了 0–97 行，128–191 行已被 RPG 发射器占用；新姿态如果只动骨骼、不加网格，可以直接沿用原贴图。

## 2b 新骨骼（SOLDIER-ANIM 4.2，定死）
```
root
  pelvis                 枢轴 (0, 0.75, 0)
    right_leg（大腿）     枢轴 (-0.125, 0.75, 0)   网格：原腿的上半段，y 0.375–0.75
      right_shin          枢轴 (-0.125, 0.375, 0)  网格：原腿的下半段，y 0–0.375（膝盖在 0.375）
    left_leg / left_shin  对称（x = +0.125）
    spine                枢轴 (0, 0.75, 0)
      torso（胸）         枢轴 (0, 0.875, 0)        下面的 body、head（nose、hat）、right_arm → right_forearm、left_arm → left_forearm 不变
        weapon → magazine                          从 root 改挂到 torso 下
```
- 兵种之间枢轴不同时，以各兵种现有 hold 文件的腿高为准，按同一规则拆（膝盖取腿高的一半）。
- **weapon 换父节点要做坐标换算**：SamNode 子节点继承父节点的矩阵，torso 静止时自带偏航（步枪是 `r=[0,40,0]`），片段里也有关键帧。所以 weapon 的静止旋转和每一帧关键帧都要换算到 torso 的局部坐标系：先算世界矩阵，再左乘 torso 世界矩阵的逆，按 Z→Y→X 分解。换算后，weapon 的世界变换要和旧文件一致：关键帧时刻误差 ≤ 1e-3，相邻关键帧的中点 ≤ 1e-2（误差用 4×4 世界矩阵元素的最大差，位置以格计）。分解出来的欧拉角要解卷绕（相邻关键帧差值 < 180°），因为 SamTrack 对欧拉角做线性插值。
- **源头在生成器**：GPT 的美术是 art 分支 `art/soldier_20261106/build.py` 用代码生成的，那里同时写出 `.bbmodel` 和 SamModels。所以加骨骼要改生成器，不要手改 `.bbmodel`；手改的 `.bbmodel` 不会流回 SamModels。
- soldier 会话的 `tools/ai/build_soldier_rig.py`（ANIM 卡第一阶段）会从现有文件派生出步枪兵的样片文件，文件名用 `soldier_rifle_rigs_*`，和本卡的 `_rig_` 分开，两边不撞车。用户认可样片后，第二阶段统一用本卡交付的 `_rig_` 文件。

## 3 设计（定死）
### 3.0b 新画法的接入方式（11-18，ANIM2 定，二期以此为准）
ANIM2 起，新画法每个兵种**只画一份网格**（`soldier_<kind>_rigs_hold`），其余片段只带骨骼轨道（节点的 `q` 为空），绘制时用"hold 的静止值 + 片段的关键帧"（`SamNode.java` 的 `drawSoldierArray`）。所以 GPT 交付的文件不直接上线，而是经 soldier 会话的 `tools/ai/build_soldier_rig.py` 转换：
- **节点树、子节点顺序、枢轴**必须与 2b 节和同兵种 hold 一致，否则转换脚本拒收。
- **静止值改基**：每个片段的关键帧改为"片段静止值 + 关键帧 − hold 静止值"，片段自己的静止值可以和 hold 不同，转换后画出来一样。
- **额外网格**（例如抓握的手、背着的筒）：并进 hold 的网格，在不用它的片段里由转换脚本给该节点写缩放 0 的关键帧隐藏。新网格仍画在贴图 192–255 行。
- **每层只取本层**：下身片段只用 pelvis 及以下，上身片段只用 spine 及以下；GPT 在一个文件里两层都可以动，转换时只保留该层。
- **友方贴图**：新画法按模型 id 取贴图，友方要另开贴图入口（soldier 会话做），GPT 只需交 `friendly_<kind>_rig.png` 一张（按 hold 的 UV），不必每个姿态一张。
- 下文 3.0 二期、表格和第 4 段二期中"每个姿态一个 JSON + PNG""友方 11 个姿态各一套"的写法，按本节理解：JSON 照交（转换脚本处理），PNG 只要 hold 一张、友方一张。

### 3.0 分期
- **一期（现在开工）**：5 个兵种的现有 4 个姿态（hold、walk、aim、reload；RPG 和维尔巴没有 reload）按 2b 的新骨骼重新导出，存为 `soldier_<kind>_rig_<pose>.json/png`。
  - 动作本身不变，只拆腿、加 pelvis 和 spine、weapon 换父节点。
  - 既然有了膝盖，walk 要补膝盖弯曲：大腿和小腿的关键帧按正常步态给，脚掌着地那一段小腿近乎竖直。
- **二期（等用户认可 ANIM 样片后开工）**：上下身分层用的片段，加上下表的 7 个新姿态，都按新骨骼制作。
  - ANIM 会把每个片段只取它那一层的骨骼来用。下身层是 pelvis 及以下的腿；上身层是 spine 及以下。
  - 二期具体的片段清单和每段属于哪一层，以 ANIM 第二阶段卡为准（先按 ANIM 4.3 节：run、walk_low、strafe_l/r、crouch、aim、low_ready、reload）。
  - 下表的 7 个姿态在二期按新骨骼做；其中蹲、跪要用到膝盖。

新姿态名和播放方式（二期）：

| 姿态 | 文件名 | 播放 | 时长 | 说明 |
|---|---|---|---|---|
| signal | `soldier_<kind>_signal` | 一次 | 1.0 s | 左手举起指向前方或握拳，右手持枪不放下 |
| crouch | `_crouch` | 循环（步幅驱动，同 walk） | 一步 0.8 s | 蹲姿前进；静止时停在第 0 帧，就是蹲伏 |
| rush | `_rush` | 循环（步幅驱动） | 一步 0.5 s | 低头快跑，枪斜持在胸前 |
| prone | `_prone` | 先趴下，再保持 | 趴下 0.6 s + 保持 | 趴地，枪朝前；用于卧倒，也用于躲无人机时静止 |
| throw | `_throw` | 一次 | 0.9 s | 左手抛投（手雷或烟），右手持枪 |
| drag | `_drag` | 循环（步幅驱动） | 一步 1.0 s | 倒退着走、弯腰、左手向后下方抓（拖伤员），右手持枪 |
| downed | `_downed` | 保持 | — | 伤员躺地、单手捂伤，用于被拖拽时 |

- 每个兵种都要有这 7 个姿态（5 × 7 = 35 个模型）。武器节点按兵种各自的样子摆；verba 和 rpg 的肩扛筒在 rush、drag、prone 时斜背或贴身。
- 骨骼名和层级按 2b 节；轨道格式和现有文件相同。
- 贴图：只动姿势的姿态，复制同兵种 hold 的贴图即可；需要新网格的（比如抓握的手）画在 192–255 行。
- **占位（GPT 交付前）**：由 soldier 会话写 `tools/ai/build_soldier_poses.py`，把各兵种 hold 模型的骨骼旋转成上表的姿势，生成同名文件顶上，并带 `--check`。GPT 交付后直接覆盖这些文件，代码不用改。
- **友方外观**：
  - 友方首期只有步枪和机枪两个兵种，各出一套贴图：`textures/sam/friendly_<kind>_<pose>.png`，模型 JSON 复制成 `friendly_<kind>_<pose>.json`。
  - 要和敌兵明显不同：左右上臂缠亮色袖带（宽 ≥2 px，四阶配色），头盔加盔罩或换成另一种迷彩。
  - 覆盖全部 11 个姿态：hold、walk、aim、reload 加上表中 7 个。
  - 占位：脚本把敌兵贴图的上臂区域涂一圈亮色袖带。
- 4D2 加入其他兵种时，再补对应的友方贴图。
- 明确不做：音效、粒子、新兵种、改现有姿态。

## 4 验收（不许删改）
- **一期**：5 个兵种 × 现有姿态（18 个）的 `soldier_<kind>_rig_<pose>` 文件齐全。soldier 会话的离线检查加两项：
  - 节点树、名称、枢轴与 2b 节一致；
  - 按正向运动学，weapon 的世界变换和旧文件一致：关键帧时刻 ≤ 1e-3，相邻关键帧中点 ≤ 1e-2。
  缺一个、错一个就失败。
- **二期**：35 个敌兵新姿态的 JSON 和 PNG，加上 2 兵种 × 11 姿态 = 22 套友方文件，都存在，命名对（`_rig_` 名），骨骼与 2b 一致。离线检查同上。
- 每个文件都能被 `tools/ai/preview_sam_model.py` 离线渲染，出一张 7 姿态 × 5 兵种的总览图，放在 `docs/ai/previews/soldier_4f/`。
- 友方和敌兵并排的对比图：袖带在 16 格外（总览图缩到约 32 px 高）仍可分辨。
- 姿态可辨认（用户看总览图确认）：卧倒贴地、蹲姿比站姿矮约 1/3、拖拽是倒退弯腰。
- 原点在脚底、面朝 -Z（和现有文件对齐，总览图里看脚是否落在同一条地线上）。
- 游戏内检查项（交整合卡清单）：`/campaign siege soldiers` 刷兵后，触发卧倒、丢烟、拖拽时，模型不穿地、不飘、武器不脱手。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 敌兵 35 + 35、友方 22 + 22 个文件齐全
- [ ] 总览图已生成
- [ ] 没有改动现有姿态文件（`git diff --stat` 只有新增）

## 6 结果（执行者填）

## 7 风险与未知
- 拖拽需要两个实体配合（拖人者的手贴到伤员身上），位置对齐由代码处理；动画只需保证左手大致在身后下方 0.6–0.8 格。

- **来自 SOLDIER-4A-S（代码审查 L4）**：交付下蹲、卧倒的真模型后，soldier 会话要改两处：
  - 渲染器的过渡触发条件要加上 CROUCH 片段 `still` 切换（姿态和模型都不变时片段会跳）；
  - 后坐改按 `SoldierPose.flat(want)` 屏蔽，不再只看 fallback 的卧倒量。

## 8 审查结论（审查者填）
- **r3（soldier 会话，11-18）**：二期按 ANIM2 的新画法改写（3.0b：只画 hold 网格、转换脚本接入、静止值改基、额外网格并进 hold、友方贴图一张）。请整合会话转 GPT 时用这一版。
- **r2（soldier 会话，11-18）**：按 SOLDIER-ANIM 和用户 11-18 拍板改写。
  - 新骨骼（2b 节）；
  - 分期（3.0 节）；
  - 文件另起名 `_rig_`；
  - 验收按期写。
  - 要整合会话转给 GPT，并把一期的开工时间告诉 soldier 会话，免得 `build_soldier_rig.py` 的占位和 GPT 的交付撞车。
