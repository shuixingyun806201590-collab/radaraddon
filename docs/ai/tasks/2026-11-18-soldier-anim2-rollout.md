# SOLDIER-ANIM2 新画法铺开到全部兵种、默认开启，补齐 ANIM 第 5.5 段逐帧指标

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿 r1
- 来源：整合会话 11-18 转达。用户看过 ANIM-P 探身样片和 4B3 对战录像后答复"那就做呗"，算作认可样片方向（即 [ANIM 卡](2026-11-18-soldier-anim-overhaul.md) 第 5 段第 8 条的"用户认可"）。整合会话的要求：
  - ANIM 第一阶段全面铺开到所有兵种；
  - 交付时补上逐帧指标（脚滑、上下身相位、切换跳变、渲染耗时）；
  - 审过后，和 ANIM-P（`feat/soldier-peek`）、ANIM 新画法（`feat/soldier-anim`）一起报整合会话合线。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；不允许替代
- 准入：
  - 能推送 GitHub；
  - 能跑 `tools/ai/soldier/realgame/` 台架（Xvfb、llvmpipe、ffmpeg）、`tools/ai/test_soldier_rules.py`；
  - 能跑 Python 3 加 numpy，跑 `tools/ai/build_soldier_rig.py`。
- 审查：Claude Opus 5.5 子会话。审卡用最高强度，代码审查用高强度。
- 基线：`feat/soldier-anim@bef4d4f9c`（ANIM 样片加 ANIM-P 客户端部分）｜ 分支：继续用 `feat/soldier-anim`
  - 需要 AI 行为的台架场景（battle2、peek），用 `feat/soldier-anim` 与 `feat/soldier-peek` 的合并构建（三个文件取并集、补回右花括号，同 ANIM-P 交付）。合并工作树只用来构建，不提交。
- 部署：本卡不合线、不部署。和 ANIM-P、ANIM 一起报整合会话，由整合会话合线。
- 相关技术卡：
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)：容器实跑与录像；
  - 索引里搜"骨骼 / 动画 / SamModels"：只有 ANIM 卡本身，没有新的不变量。
- 文件范围：
  - `campaign/soldier/client/SoldierRigRenderer.java`、`SiegeSoldierRenderer.java`（只改开关判断那一处和注释）；
  - `campaign/soldier/SoldierRigPlan.java`、`SoldierRig.java`；可加纯类 `SoldierRigKinds`（兵种可用片段表）；
  - `tools/ai/build_soldier_rig.py`；
  - `src/main/resources/assets/radaraddon/sam_models/soldier_<kind>_rigs_*.json` 与 `textures/sam/soldier_<kind>_rigs_hold.png`（全部由脚本生成）；
  - `tools/ai/test_soldier_rules.py`、`tools/ai/soldier-tests/`；
  - `tools/ai/soldier/realgame/`：场景参数、逐帧字段、指标脚本、剪辑脚本。
- 不许碰：
  - 服务端行为、伤害、AI（ANIM-P 已在 `feat/soldier-peek`，本卡不改）；
  - Registry ID、NBT、SavedData、网络包、实体数据（不加 `DATA_*`）；
  - 舰队、导弹用到的 SamModels 方法（逐字不变）；
  - 现有 `soldier_<kind>_<pose>.json/png`（4F 和旧画法还要用）；
  - 4F 的 `_rig_` 文件名（留给 GPT 交付）。

## 1 目标与玩家可见结果
- 5 个兵种（步枪、机枪、精确射手、维尔巴、火箭筒）都用新画法，**默认开启**：
  - 腿有膝盖；跑、蹲行、横移各有步态，脚不滑；
  - 上身持枪稳定，能边走边瞄；
  - 后坐在胸部和枪上；
  - 探身有举枪过冲、侧倾、站跪交替。
- 服务端会发的全部姿态都由新画法画：信号、投掷、卧倒也包括在内。新旧画法之间不再在切换的那一帧硬切。
- 交付时附上 ANIM 第 5.5 段的逐帧指标：每个兵种的脚本场景各一份，AI 对战场景一份，另有渲染耗时。ANIM 第一阶段欠的这几项一并补齐（ANIM 卡第 9 段至今是空的）。

## 2 已证事实（文件:行号，基线 bef4d4f9c）
- **只画步枪兵、默认关闭**：`SoldierRigRenderer.java:28,34`。开关是 `ON = Boolean.getBoolean("radaraddon.soldier.animSample")`，条件是 `s.kind() != SoldierKind.RIFLE` 时返回 false。
- **覆盖的姿态**：`SoldierRigPlan.covers`（`SoldierRigPlan.java:26-29`）只有 HOLD、WALK、RUSH、AIM、RELOAD、CROUCH 六种。其余姿态走旧画法。
  - 旧画法用 14 个节点，新画法用 18 个，所以新旧画法之间切换时，这一帧是硬切（ANIM 卡 4.4 节）。
- **服务端实际会发的表外姿态**（搜 `src/main/java`）：
  - SIGNAL：`SoldierBrainGoal.java:269`，AIM 时喊"接敌"，持续 20 tick；
  - THROW：`SoldierBrain.java:146`，扔烟；
  - PRONE：`SoldierBrain.java:99`，`duckProne`。
  - DRAG、DOWNED 目前没有任何地方发。
- **骨架**：5 个兵种的 hold、walk、aim、reload 文件都是同一棵 14 节点树，枢轴相同（腿 y=0.75、torso y=0.875、上臂 ±0.312/1.375、前臂 ±0.375/1.125）。不同的只有 weapon 和 magazine 的枢轴：
  - rifle (-0.2,1.238,-0.25)；
  - lmg (-0.225,1.25,-0.188)；
  - sniper (-0.312,1.231,-0.237)；
  - verba 和 rpg (-0.263,1.069,-0.125)，其中 magazine 没有面。
  - 维尔巴、火箭筒没有 reload 文件。
  - 每个兵种的 4 张贴图 md5 相同。
  - 以上是 11-18 用脚本读文件核实的。
- **同一兵种各片段文件的枢轴和静止旋转完全相同**：步枪兵 11 个 `_rigs_` 文件逐节点比对过 `p` 和 `r`，没有差异。所以可以画一份网格，叠加任意片段的轨道值：
  - `SamNode.drawSoldierArray` 用的是"所画模型的静止值 + 数组里的轨道值"（`SamNode.java:169-177`）；
  - `sampleSoldier` 只输出轨道值（`SamNode.java:155-166`）。
- **资源大小**：
  - 现有 `soldier_*.json` 共 24 MB；
  - sniper、verba 的 hold 各 1.36 MB；
  - 步枪兵 `_rigs_` 每个片段 0.13–0.46 MB，11 个共约 3.5 MB，每个文件都带整份网格。
  - 照这个做法铺到 5 个兵种，约 13 个片段 × 5，会多出约 40 MB。
  - `SamNode` 要求每个节点有 `q` 数组，但空数组可以（`SamNode.java:22`）。
- **旧画法的卧倒**：`SiegeSoldierRenderer.java:170-176`。卧倒量 `drawFlat` 按 `SoldierBlend.amount` 渐入渐出（12/8 tick），整模型先平移 (0, 0.4, 0.95)，再绕 X 转 -90°。蹲姿压扁 0.2；有真动画的姿态不压扁。
- **探身推断**：`SoldierPeekView` 只看姿态和横移，不看兵种（`SoldierRigRenderer.java:72-74`）。4B3 的探身状态各兵种都有；ANIM-P 的节奏 `tempo` 只对步枪兵生效。
- **ANIM 第 5.5 段的逐帧指标从未交付**：样片 README 写着"卡里的逐帧指标还没做，留给第一阶段交付"（`tools/ai/soldier/realgame/video/README.md:49`）。
  - 已有的工具：`frames.py`（4A-S 正向运动学）、`footslip_peek.py`（探身场景的脚滑，读回骨盆朝向和下身片段 tick）、`overshoot_check.py`。

## 3 设计（定死）
### 3.1 资源：每个兵种一份网格，其余片段只有轨道
- `build_soldier_rig.py` 改为对 5 个兵种循环，`KIND` 改成参数，产物如下：
  - `soldier_<kind>_rigs_hold.json`：完整网格（拆腿、加 pelvis/spine、weapon 换父节点，同 ANIM 4.2 节）。贴图 `soldier_<kind>_rigs_hold.png` 复制该兵种的 hold 贴图。**画的永远是这一份**；
  - 其他片段 `soldier_<kind>_rigs_<clip>.json`：节点树、枢轴、静止值和 hold 完全相同，**每个节点的 `q` 为空**，只有轨道。clip 包括：
    - 下身：stand、run、walklow、strafel、strafer、crouch；
    - 上身：aim；reload（只有该兵种有 reload 时才生成）；highready（只有 rifle、lmg、sniper 生成）；
    - 新占位：signal、throw，见 3.3；
    - 不再生成 `walk`：它没有被用到，只在 `--check` 里验证 weapon 换父节点（这项验证保留，在内存里做，不写文件）；
    - 不生成 PNG。
  - 步枪兵现有的 11 个 `_rigs_` 文件按新规则重新生成：网格只留在 hold 里，删掉其余 10 张 PNG。
- `--check` 逐兵种验证：
  - ANIM 验收 2 的 weapon 世界变换（关键帧 ≤ 1e-3，中点 ≤ 1e-2，用该兵种自己的旧文件）；
  - highready 的刚体检查（≤ 1e-3，枪口抬 35°）；
  - 同一兵种所有片段的节点树、枢轴、静止值都和 hold 逐项相同；
  - 只有 hold 带面；
  - 产物和磁盘上的文件逐字相同。
- 渲染器只画 `model(art, LOW_READY)`（即 `_rigs_hold`）的网格和贴图，片段只用来 `sampleSoldier`。

### 3.2 兵种可用片段（纯类，可离线测试）
- `SoldierRigPlan.clipFor(int kind, int clip)` 把兵种没有的片段换成有的：
  - verba、rpg：RELOAD → LOW_READY（发射筒冷却时端着筒，和旧画法回落到 hold 一致）；HIGH_READY → LOW_READY；
  - 其余兵种原样返回。
- `SoldierRigPlan.has(kind, clip)` 给构建脚本和离线测试共用一张表。离线测试校验这张表和磁盘上的文件一一对应：表里有的文件必须存在，表里没有的文件必须不存在。

### 3.3 全部姿态都走新画法
- `covers(pose)` 对 0..LAST 全部返回 true；`lower`、`upper` 补上这些映射：

  | 服务端姿态 | 下身（移动 / 静止） | 上身 | 另加 |
  |---|---|---|---|
  | SIGNAL | 步态片段 / 上一个姿态是 CROUCH 就 crouch，否则 stand | `signal`（一次，20 tick） | — |
  | THROW | 同上 | `throw`（一次，18 tick） | — |
  | PRONE、DOWNED | stand | LOW_READY | 整个骨架放倒，见下 |
  | DRAG | walklow（相位有符号，倒走时往回走） | LOW_READY | — |

- **放倒**：沿用旧画法的数值和渐变。
  - 在 `SoldierRigRenderer` 里，用旧的 `SoldierBlend.amount(drawFlat, flat, dt, FLAT_DOWN, FLAT_UP)` 得到 `drawFlat`。这个字段由 `SiegeSoldierRenderer` 在调用前算好，本卡不重复算。
  - 骨盆朝向的旋转之后，再做旧画法的平移 (0, 0.4·f, 0.95·f) 和 X 轴 -90·f°。
  - 放倒时后坐为 0。
  - 本卡不做真正的卧倒动画（归 4F 二期）。
- **signal 占位**（脚本生成）：
  - 起点是 aim 在 SHOULDERED 时刻的姿势；
  - 左上臂和左前臂抬到指向前上方：0–5 tick 抬起，5–15 保持，15–20 放回；
  - 右手、枪和其余节点保持 aim 的值。
- **throw 占位**（脚本生成）：
  - 起点是 aim 的 SHOULDERED 时刻；
  - 左臂动作：0–8 tick 后引，8–11 前送，11–18 收回；
  - 右手和枪不动。
- signal 和 throw 的检查：右前臂、weapon、magazine 的世界矩阵在所有关键帧上和 aim 在 SHOULDERED 时刻的一致（≤ 1e-3）。也就是说，枪不脱手。
- **上身时钟**：signal 和 throw 的片段 tick 用 `since`，即从姿态切换起算，夹在片段长度之内。
- **层过渡**：沿用现有规则，片段 id 一变就从上一帧画出的值开始过渡 4 tick。新旧画法之间不再切换，所以不存在 14/18 节点数变化造成的硬切。只有开关关闭，或模型还在解析时，才走旧画法。

### 3.4 开关：默认开启
- `SoldierRigRenderer.ON = !"false".equalsIgnoreCase(System.getProperty("radaraddon.soldier.rig", "true"))`。
  - 旧的 `radaraddon.soldier.animSample` 不再读。
  - 台架 `run.sh.txt`：`RIG=0` 时传 `-Dradaraddon.soldier.rig=false`。`ANIMSAMPLE` 这个环境变量删掉，所有引用它的脚本和 README 一起改。
- 删掉渲染器里 `s.kind() != SoldierKind.RIFLE` 这个限制；改为 `String art = SoldierKind.ART[SoldierKind.clamp(s.kind())]`。
- 旧画法的代码分支逐字保留，开关关闭时走它。

### 3.5 台架与指标
- **逐帧字段**：`soldier-frames.log` 的 R 段（ANIM-P 已有）加兵种和放倒量。指标脚本用 `frames.py` 的正向运动学加 R 段读回的值，算出每只脚底和枪口的世界坐标。规则同 `footslip_peek.py`：画的是骨盆旋转加 `_rigs_hold` 的静止值，再加上帧数组的值。
  - 为此，台架客户端从 `s.rig.frame` 读回每个节点的 9 个数（这一帧实际画的值，已经含扭转、侧倾、后坐）。这样指标就不再靠"片段在某 tick 的采样"间接推算，层过渡期间的帧也能量。
- **场景**：
  - `SCENE=anim KIND=<0..4>`：ANIM 的脚本场景按兵种跑，新旧各一遍（`RIG=0` 是旧画法）。
  - `SCENE=battle2`：合并构建，新画法一遍，量所有在画面内的兵。
  - `SCENE=rigperf`：新场景。56 个兵排成 7×8 方阵，间距 2 格，方阵中心离摄像机 10 格。兵种按列轮换 5 种。移除 AI，由驱动按同一脚本让全部兵循环这些姿态：跑 → AIM 横移 → 蹲 → 换弹 → 站 → SIGNAL → THROW → PRONE，各占一段。新旧画法各跑一遍。
- **渲染耗时**：只在台架里量，生产代码不加计时。
  - 台架补丁 `base-rigcost.patch.txt` 在 `SiegeSoldierRenderer.render` 进出处打 nanoTime，累加到每帧的静态计数里，由 `SoldierTestClient` 写进帧行。
  - 新旧两个 jar 都打同一个补丁（同 4B3 的 `base-cost.patch.txt` 做法）。
- 指标脚本叫 `rig_metrics.py`，定义沿用 ANIM 第 5.5 段，下面写死：
  - **脚滑**：每帧取较低的脚，离地 ≤ 0.05 格算触地，量它相邻两帧的水平位移，换算成格/tick。按下身片段分组，给出中位数和 p95。
    - 排除：台架瞬移的帧（同 `footslip_peek.py`）、开关关闭时没有 R 段的帧。
    - 新做法的帧**不排除**层过渡。
  - **上下身相位**：
    - (a) **步态相位跟随位移**：循环片段（run、walklow、strafel、strafer）的帧里，用相位增量乘步幅换算出的距离，和骨盆系对应分量的位移比较，相对误差的中位数 ≤ 5%；
    - (b) **上下身分离**：AIM 且骨盆系横向速度 > 0.1 格/tick 的帧里，腿的摆角幅度 ≥ 15°（按片段循环内大腿 X/Z 转角的最大值减最小值），且枪口方向和目标方向的夹角 ≤ 10°。脚本场景用驱动给定的目标；battle2 用服务端日志里这个兵的目标。夹角只记录，不判。
  - **切换跳变**：只量服务端姿态切换后 4 tick 内的帧，以及任一层片段 id 切换后 4 tick 内的帧。每个节点每 tick 的角度变化 ≤ 32°；画出的根节点朝向（骨盆）≤ 30°/tick；扭转 ≤ 60°。给出最大值和超限帧数。
  - **渲染耗时**：每帧士兵渲染总耗时的中位数和 p99，新旧分别给出。

### 3.6 明确不做
- 4F 美术、真正的卧倒/拖拽/倒地动画、友方外观（归 4F）；
- 瞄准朝向同步（实体数据，要审；只记录夹角）；
- 服务端行为；
- 各兵种走路、跑步的差异化步态（用同一组下身片段）。

## 4 验收（不许删改）
1. **资源**：
   - `python3 tools/ai/build_soldier_rig.py --check` 通过，逐兵种打印 3.1 节每一项；
   - 产物齐全，和 `SoldierRigPlan.has` 的表一一对应；
   - 只有 `_rigs_hold` 带面、带 PNG；
   - 新增 `_rigs_` 资源总大小 ≤ 8 MB（贴 `du` 输出）。
2. **纯类测试**（`SoldierChecks` 新增 `anim2` 段）：
   - `covers` 覆盖全部姿态；
   - `clipFor`：verba、rpg 的 RELOAD 和 HIGH_READY 换成 LOW_READY，其他兵种不变；
   - SIGNAL、THROW、PRONE、DOWNED、DRAG 的上下身映射符合 3.3 节的表；
   - signal、throw 的 tick 由 `since` 驱动并夹住；
   - 放倒量为正时后坐为 0。
   - 变异体全杀，至少包括：
     - verba 不换 RELOAD；
     - rpg 不换 HIGH_READY；
     - `covers` 漏掉 THROW；
     - PRONE 不放倒；
     - signal 的 tick 按年龄（`age`）推进而不是 `since`；
     - 放倒时后坐不归零。
3. **新测试在基线上失败**：贴输出。
4. **逐帧指标（脚本场景，5 个兵种，新旧都给）**：
   - 脚滑：新做法 p95 ≤ 0.03 格/tick，且不高于现版本。必须包含 PEEK 横移段和移动中换弹段；维尔巴、火箭筒没有 reload 片段，换弹段照实给出（上身是 LOW_READY）。
   - 上下身相位 (a)：中位数 ≤ 5%。
   - 上下身相位 (b)：腿摆 ≥ 15°；夹角按 ANIM 原定义 ≤ 10°。
   - 切换跳变：每节点 ≤ 32°/tick，骨盆 ≤ 30°/tick，扭转 ≤ 60°。
   - 每个兵种出一张表。
5. **逐帧指标（battle2，新做法一局）**：
   - 同样四项，按兵种和下身片段分组给出。脚滑 p95 ≤ 0.03，跳变 ≤ 32°/tick。超限的帧列出前 10 个，写上原因（例如台架瞬移、实体被推挤）。
   - 本局出现的 SIGNAL、THROW、PRONE 切换，各至少一次在跳变统计里。没出现就照实写，并在 `rigperf` 场景里补量。
6. **渲染耗时**（`rigperf`，新旧各一遍）：
   - 实测核对全部兵都在 LOD 第 0 档；
   - 新做法的中位数和 p99 都 ≤ 现版本 × 1.3；
   - 绝对值只记录。
7. **回归**：
   - 现有离线测试全过，旧变异体全杀；
   - 舰队方法、4A-S 的 soldier 方法和基线逐字相同（脚本比对）；
   - `RIG=0` 时，源码层面走旧代码分支（脚本比对渲染器里开关判断之外的部分）；
   - ANIM-P 的 `animPeek` 段测试仍然全过。
8. **样片**：
   - 5 个兵种，各取脚本场景 4–6 s，新旧左右并排，中文字幕标兵种和动作；
   - 加 battle2 新画法 20 s；
   - 一个文件，≤ 8 MB。
   - 同时把 ANIM 卡第 9 段补上步枪兵的结果，引用本卡的数值。
9. **游戏内检查项**（交整合卡清单）：
   - `/campaign siege soldiers` 刷兵后，5 个兵种都是新骨架；
   - 喊"接敌"时左手举起，扔烟时左手投掷，卧倒时贴地；
   - `-Dradaraddon.soldier.rig=false` 时恢复旧画法。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：台架编译（容器无 Gradle），整包由整合会话编
- [ ] 离线测试、变异体通过数
- [ ] 新测试在基线上失败（贴输出）
- [ ] 舰队方法逐字未变（贴比对输出）
- [ ] 协议、存档键、注册 ID、实体数据：未改
- [ ] 顶层类；无吞异常；客户端状态挂在实体上
- [ ] 与整合线冲突文件（`git merge-tree`）

## 6 结果（执行者填）

## 7 风险与未知
- 默认开启以后，玩家看到的是占位关键帧（下身是脚本按 IK 生成的；信号、投掷是旋转手臂得到的），观感上限要靠 4F 美术。4F 交付 `_rig_` 文件后，另开小卡把文件名换过去，并下线 `_rigs_`。
- 维尔巴、火箭筒扛的发射筒，在 aim 时的上身扭转、侧倾下可能穿模。样片里要看；如果穿模，就把这两个兵种的侧倾上限降低，记进结果。
- 合并构建依赖 ANIM-P 的三文件并集；那边改动的话，要重做合并。
- llvmpipe 下的耗时只作新旧相对比较。

## 8 审查结论（审查者填）
