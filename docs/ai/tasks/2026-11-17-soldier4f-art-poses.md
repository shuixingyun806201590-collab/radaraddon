# SOLDIER-4F 步兵新姿态美术（手势、蹲、冲刺、卧倒、投掷、拖拽、倒地）+ 友方外观

> 给执行者：这张卡就是你的提示词。第 3 段的格式和命名已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（PL-022 审卡 M12 已改）
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md)（用户 11-17 拍板：方案 B，4F 给 GPT 美术会话）
- 执行：GPT 美术会话（交付过 art/soldier-20261106 那一位）；允许替代：soldier 会话生成占位（见第 3 段末）
- 准入：执行者必须能把文件推到 GitHub 的 `art/soldier-4f` 分支；做不到就把文件交给用户，由用户转交 soldier 会话入库
- 审查：Claude Opus 5.5 / 高（soldier 会话审格式、离线渲染预览，进游戏由用户看）
- 基线：art/soldier-20261106 @f4eb1f54 的 GPT 原画和格式；当前模型在 `integrate-20261014`：`src/main/resources/assets/radaraddon/sam_models/soldier_*`
- 部署：本卡不部署；soldier 会话接入代码后随 SOLDIER-4A 合线
- 相关技术卡：[TK-ART-001](../../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)（像素材质、四阶配色）
- 不许碰：现有 5 个兵种 × 已有姿态的文件（hold / walk / aim / reload）不改；不加新的骨骼名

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

## 3 设计（定死）
新姿态名和播放方式：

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
- 骨骼名和层级必须和现有文件一致，不加新骨骼；轨道格式和现有文件相同。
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
- 35 个敌兵新姿态的 JSON 和 PNG，加上 2 兵种 × 11 姿态 = 22 套友方文件，都存在，命名对 → soldier 会话的离线检查 `test_soldier_rules.py` 加一项"每个兵种 × 新姿态的文件都在且骨骼名集合与 hold 一致"，缺一个就失败。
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
