# SOLDIER-4A-S 士兵动作顺滑（姿态过渡、转身、卧倒下蹲、后坐、防抖）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待审卡）
- 来源：用户看 4A 录像后的反馈（11-18，经整合会话转达）："soldier的问题是还是动作有点卡一卡的"。整合会话定的顺序：本卡先做，然后双方小队互打，4B1/4B2 排在这两项之后。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`；能用 `tools/ai/soldier/realgame/` 台架在容器里起真客户端、录像、逐帧记录。
- 审查：审卡与代码审查都用 Claude Opus 5.5 子会话（审卡最高强度，代码高强度），不是执行会话。
- 基线：`origin/integrate-20261014@9af8ef76c`（`feat/soldier-3@627af73b9` 只多了文档和台架）｜ 分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)：容器实跑；
  - CREW-P1c 的做法（`crew/client/CrewPoseBlend.java`：4 tick smoothstep 缓动，从"上一帧实际画出来的样子"出发）。
  - 技术卡索引里搜"卡顿 / 过渡 / 插值 / blend"：已查，无。
- 文件范围：
  - `campaign/soldier/*`（含 `client/`）。
  - 共享，只加不改：`fleet/client/SamNode.java`、`fleet/client/SamModels.java`，各加一个士兵专用的过渡绘制方法；舰队现有的 `draw` / `raw` / `rawSoldier` 一行不改。
  - `tools/ai/test_soldier_rules.py`；`tools/ai/soldier/realgame/`。
- 不许碰：
  - Registry ID、NBT、SavedData、主通道、所有 mixin；
  - 士兵模型和贴图（4F 归 GPT 美术）；
  - 寻路、射击规则、伤害、射程、精度。

## 1 目标与玩家可见结果
兵在姿态之间切换时，四肢、枪、身体倾斜、下蹲高度都在约 4 tick 内平滑过渡，不再一帧跳过去：站 ↔ 走、走 ↔ 举枪、举枪 → 换弹、→ 蹲、→ 卧倒 / 起身。转身不再一帧转几十度。开枪时上身有一下后坐。走路和停下不再来回抽动。

## 2 已证事实（基线 9af8ef76c；台架实测 11-18）
**先量的结果**（台架 `SoldierTestClient` 逐帧记录 + `tools/ai/soldier/realgame/frames.py`，4A 四段场景一轮，125.6 s，约 4 名兵在 48 格内）：
- **录像本身**：
  - 游戏在 Xvfb + llvmpipe 下渲染中位 45 fps，帧间隔中位 22 ms、p95 32 ms；
  - 录屏是 x11grab 20 fps，只取到约一半的帧，录像比游戏本身更卡。
  - 场景切换有一次 383 ms 的卡顿，是台架刷班、造方块时的，不算兵的问题。
- **模型硬切**：125 s 里 99 次。分布：hold→walk 30、walk→hold 24、aim→walk 17、walk→aim 13、hold→aim 8、aim→reload 4、reload→aim 3。
  - 每次切换时，节点在**一帧内**的转角跳变：中位 13°、最大 61°（按模型关键帧复算）。
  - 原因：`SiegeSoldierRenderer.render`（`client/SiegeSoldierRenderer.java:86-120`）每帧只画一个模型的一帧，换模型就是换画面，没有过渡。
  - 同一套兵种的 hold / walk / aim / reload 模型节点结构完全相同：14 个节点，名字、面数、枢轴、静止角一致（脚本逐个比对了 5 个兵种）。所以可以逐节点插值。
- **下蹲 / 卧倒硬切**：
  - 下蹲开 / 关 36 次：`pose.scale(1, 0.8, 1)` 一帧生效，头顶下降约 0.36 格（`:107-108`）；
  - 卧倒开 / 关 8 次：一帧内转 90° 并平移（`:101-106`）。
- **转身**：身体朝向每帧跳变 p99 13.4°、最大 40°，折合 p99 30°/tick；超过 20° 的帧大多在走路时。
  - 走路时转向来自原版 `MoveControl`（每 tick 最多 90°）；
  - 交火时是 `face()` 的 20°/tick，而且直接写 `yBodyRot`（`SoldierBrainGoal.java:629-638`）。
- **姿态抖动**：服务端姿态切换 130 次，其中 21 次只保持了不到 5 tick。最多的是 aim→crouch→walk（5 次），来自 COVER 状态的 `moving ? WALK : CROUCH`（`SoldierBrain.java:99`），导航一停一走就来回切。
- **开火**：没有后坐动作。AIM 片段 24–48 tick 段每个节点都不动（脚本核对，偏差 0）；开火只在服务端发粒子（`SoldierFx`），客户端不知道是谁、哪一 tick 开的枪。
- **AIM 片段里的"跳帧"**：统计里那 51 次"同模型片段跳帧"（24→36、36→48.9），都发生在 24–48 这段静止区间，画面上看不出来，不算问题。
- **原地踏步**（脚在动、人没动）：67 帧 / 20455 帧，约 0.3%，不是主因。
- **位置**：移动时客户端插值正常（每帧位移平稳），没有逐 tick `setPos`。走走停停来自状态切换，不是插值失效。
- **姿态同步**：`DATA_POSE` 是 byte 实体数据（`SiegeSoldier.java:29`）。客户端在 `onSyncedDataUpdated` 里记下前后姿态和切换 tick（`:200-208`）。`SoldierPose.frame` 只对"举枪进出"（raise / lower）做了片段内的过渡（`SoldierPose.java:64-75`）。

## 3 设计（定死）
### 3.1 纯规则（`campaign/soldier/`，纯 Java，可离线测）
新顶层类 `SoldierBlend`：
- `BLEND = 4`（tick）：模型过渡时长。
- `float weight(float sinceChange)`：smoothstep，0..1，≤0 返回 0，≥ BLEND 返回 1。
- `float angle(float from, float to, float w)`：按最短角度插值（先 wrap 到 ±180）。
- `float approachYaw(float current, float target, float dt, float maxPerTick, float tau)`：
  - 渲染用的身体朝向：差值先 wrap；
  - 一阶跟随 `diff * (1 - exp(-dt / tau))`，再按 `maxPerTick * dt` 截断；
  - 常量 `YAW_MAX = 15`（°/tick）、`YAW_TAU = 2`（tick）。
- `float amount(float current, boolean on, float dt, float downTicks, float upTicks)`：卧倒 / 下蹲的程度 0..1，按方向用不同速度线性逼近目标。
  - 卧倒：下 `PRONE_DROP = 12` tick，起 8 tick；
  - 下蹲：下 4 tick，起 4 tick。
- `float kick(float sinceShot)`：后坐量 0..1。0–1 tick 升到 1，再到 4 tick 降回 0（ease-out）；超出返回 0。

`SoldierPose` 加防抖：
- `static boolean movement(int pose)`：HOLD、WALK、CROUCH、RUSH 为真，其余为假。
- `static int settle(int current, int wanted, int heldTicks)`：
  - 两个都是移动类姿态，并且 `heldTicks < DWELL`（`DWELL = 6`）时，返回 `current`；
  - 其余情况返回 `wanted`。凡是进出 AIM / RELOAD / PRONE / SIGNAL / THROW / DOWNED 的切换都立即生效，射击和卧倒不会被延迟。

### 3.2 服务端（`SoldierBrainGoal`、`SiegeSoldier`、`SoldierFire`）
- 姿态写入改为：`want = (signal 规则不变)`；`body.setSoldierPose(SoldierPose.settle(当前姿态, want, poseHeld))`。`poseHeld` 是这个兵的字段：姿态变了归零，否则每 tick 加 1。睡眠早退分支（`:117-121`）不动。
- 后坐同步：`SiegeSoldier` 加实体数据 `DATA_FIRE`（byte，开一枪加 1，溢出回绕）。
  - 不是 NBT，也不是网络包，走原版实体数据（和 4A 的 `DATA_SHOUT` 同一种做法）。
  - 在 `SoldierFire.shoot` 真正开了枪（返回的发数 > 0）的地方调 `body.fired()`。`SoldierBody` 接口加 `default void fired() {}`，`SiegeSoldier` 覆写。
  - 火箭、导弹也调。
  - 客户端在 `onSyncedDataUpdated` 记下 `clientShotAt = tickCount`。

### 3.3 客户端（`client/SiegeSoldierRenderer` + 新顶层类 `client/SoldierPoseBlend`）
`SoldierPoseBlend`：
- 每个实体一份，用 `WeakHashMap<SiegeSoldier, SoldierPoseBlend>`，只在渲染线程用。
- 字段：
  - `last`：上一帧实际画出的各节点变换，`float[节点数 * 9]`，依次是 px py pz rx ry rz sx sy sz；
  - `from`：过渡起点的快照；
  - `model`：上一帧画的模型 id；
  - `changeAge`：过渡开始时的 age；
  - `yaw`、`flat`、`crouch`：渲染朝向和两个程度量；
  - `lastAge`：上一帧的 age。

渲染流程（每帧一次）：
1. `age = tickCount + partial`，`dt = age - lastAge`。`dt` 夹到 [0, 4]：第一次见到这个实体时，或出现超过 4 tick 的卡顿时，直接取目标值。
2. 模型 id = `SoldierKind.model(kind, f[0])`。和上一帧的 `model` 不同时，开始一次过渡：`from ← last` 的拷贝，`changeAge = age`。中途又换模型时，从当时实际画出的样子接着过渡，不会回跳。
3. 画：`SamModels.rawSoldierBlend(id, f[1], from, weight(age - changeAge), last, level, edges, pose, buffers, light, overlay)`。
   - 逐节点算目标变换，按权重从 `from` 插值；旋转用 `SoldierBlend.angle`；
   - 画完把实际变换写回 `last`；
   - `from` 为 null 或权重为 1 时，就是普通绘制，同样写 `last`。
   - 节点数和 `last` 长度对不上时（模型换了结构），不做过渡，重新分配 `last`。
4. 身体朝向：渲染用 `yaw = approachYaw(yaw, rotLerp(partial, yBodyRotO, yBodyRot), dt, YAW_MAX, YAW_TAU)` 代替 `body`。只改画面，不改实体的朝向数据和命中判定。
5. 卧倒 / 下蹲：`flat = amount(flat, flat(want), dt, 12, 8)`，`crouch = amount(crouch, want == CROUCH, dt, 4, 4)`。
   - 卧倒的平移和旋转都乘 `flat`：角度 −90°×flat，平移 (0, 0.4, 0.95)×flat；
   - 下蹲的缩放是 `1 − 0.2 × crouch`；
   - 两者都只在 fallback 路径下生效（4F 交付真模型后自然不走这里）。
6. 后坐：`k = kick(age - clientShotAt)`。上身没有单独节点，所以整模型绕脚底转：后仰 `4° × k`，后移 `0.04 × k`。

`SamNode` / `SamModels`（只加不改）：
- `SamNode.drawSoldierBlend(PoseStack, VertexConsumer, light, overlay, float t, int level, float[] s, float[] from, float w, float[] last, int[] idx)`：
  - 按深度优先顺序用 `idx[0]` 编号节点；
  - 变换取样同 `drawSoldier`；
  - 有 `from` 且 w<1 时逐分量插值；"不动的节点跳过矩阵运算"的优化只在没有插值时保留。
- `SamModels.rawSoldierBlend(...)`：模型未载入时返回 false，和 `rawSoldier` 一样。

### 3.4 台架与录像
- `SoldierTestClient` 的逐帧记录加三项：每个兵本帧画出的节点变换、和上一帧比的最大转角变化（°）、最大位移变化。改动后的 jar 用这一项实测；改动前的数字由 `frames.py` 按关键帧复算（2 段已给出）。
- 录屏改 30 fps，`run.sh.txt` 里 `-framerate 30`。前后两轮都用 30 fps 重录，比较时条件一致。
- 前后对比录像：
  - 用同一个驱动场景，基线 jar 和新 jar 各跑一轮；
  - 按场景日志对齐，`hstack` 左右并排，左"修复前"、右"修复后"，带中文字幕；
  - 内容是 S1 交火的 20 s 加 S2 卧倒起身的 10 s；
  - ≤ 5 MB，放 `tools/ai/soldier/realgame/video/4as-before-after.mp4`。

### 3.5 不做
- 不改模型和贴图，不做新姿态的美术（4F）。
- 不改寻路速度和转向律（`MoveControl` 的 90°/tick 保留，只平滑画面）。
- 不加网络包，不改 `DATA_POSE` 的语义。
- 不做逐节点的上身后坐（模型没有单独的上身节点）。

## 4 验收（不许删改）
1. **过渡权重**：`SoldierBlend.weight` 在 0、1、2、3、4、5 tick 的值，分别是 0、0.15625、0.5、0.84375、1、1（smoothstep 精确值）；负数返回 0。
2. **角度插值**：从 170° 到 −170°，w = 0.5 时得 180°（或 −180°），不能得 0°；从 10° 到 30°，w = 0.25 时得 15°。
3. **朝向跟随**：
   - 目标差 90°、dt = 1 时，单步变化 ≤ 15°；
   - 目标差 5°、dt = 1 时，单步变化 = 5 × (1 − e^−0.5) ± 0.01；
   - 跨 ±180 走最短路；
   - dt = 0 时不动。
4. **卧倒 / 下蹲程度**：卧倒从 0 起，6 tick 后为 0.5，12 tick 后为 1；起身 4 tick 后为 0.5；下蹲 2 tick 后为 0.5。
5. **后坐**：`kick` 在 0、1、2.5、4、5 tick 的值，分别是 0、1、(0,1) 之间、0、0。
6. **防抖**：
   - walk→hold 在 `heldTicks` 为 5 时保持 walk，为 6 时切换；
   - aim→walk 在 `heldTicks` 为 0 时就切换；
   - crouch→prone 立即切换；
   - hold→aim 立即切换。
   - 胶水：姿态写入经过 `settle`（变异体"直接写 want"要被杀）。
7. **实测（台架，新 jar，同一驱动场景，30 fps 录屏）**，每项写出修复前 → 修复后：
   - 模型切换时节点每帧最大转角跳变：中位和最大值，修复前（按关键帧复算）13° / 61°，修复后实测**每帧最大值 ≤ 20°**；
   - 下蹲 / 卧倒开关时，头顶高度每帧最大变化 ≤ 0.1 格（修复前 0.36 格），卧倒每帧最大转角 ≤ 20°（修复前 90°）；
   - 身体朝向每帧最大跳变 ≤ 15° × 帧间 tick 数 + 1°；
   - 移动类姿态保持不到 5 tick 的次数：0（修复前 21 次，其中移动类姿态之间的切换另外列出）；
   - 后坐：每次开枪后 4 tick 内日志里能看到 kick > 0。
8. **舰队绘制不受影响**：`SamNode.draw`、`SamModels.raw` / `rawSoldier` 的源码与基线逐字相同（`git diff` 只有新增方法）；SAM 发射架、导弹图标照常（游戏内检查项）。
9. **回归**：
   - 4A、4D1、FIX1 各段离线测试全过，旧变异体全杀；
   - 新变异体（至少：`weight` 改成线性、`angle` 不 wrap、`approachYaw` 去掉截断、`settle` 去掉 DWELL、`kick` 不衰减）全杀；
   - 新增测试在基线代码上失败（贴输出）。
10. **前后对比录像**一段，≤ 5 MB，左右并排，有中文字幕；另附前后两轮的 `frames.py` 输出。
- 游戏内检查项（交整合卡清单）：完整 jar 进被围城，看兵从走到举枪、举枪换弹、卧倒起身是否平滑；有没有肢体抽搐或倒放；远处兵（LOD 远档）是否正常；SAM 发射架照常。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）：容器里用台架的 javac 编真源码，以台架为准；`reobfJar` 合线前由整合会话构建
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；`SoldierPoseBlend` 用弱引用表，实体卸载后不残留
- [ ] 协议 / 存档键 / 注册 ID：未改（新增的是实体数据 `DATA_FIRE`，不是网络包）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）

## 7 风险与未知
- 4 tick 过渡会让"举枪"在画面上晚约 0.1 s 到位。服务端开火时机不变，所以可能出现"枪还没举平就看到枪口火"。如果明显，就把进 AIM 的过渡缩到 2 tick。
- 渲染朝向和实体朝向最多差约 15°/tick × 2 tick。看着像"枪口没对准"，只是画面效果，命中判定不受影响。
- 每兵每帧多一份 14×9 的数组拷贝和插值，48 格内 24 个兵约 3 万次浮点运算/帧，可以忽略。远档 LOD 照样走插值。
- `DATA_FIRE` 每开一枪同步一次（每兵约每秒 2–6 次），走原版实体数据追踪，带宽很小。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
