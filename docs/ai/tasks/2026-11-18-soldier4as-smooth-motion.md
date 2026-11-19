# SOLDIER-4A-S 士兵动作顺滑（姿态过渡、转身、卧倒下蹲、后坐、防抖）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：代码审查通过（r2），待合线。离线测试通过；台架编真源码通过；台架实跑已验；完整 jar 未编译（合线前由整合会话 `reobfJar`）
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
  - 下蹲开 / 关 36 次：`pose.scale(1, 0.8, 1)` 一帧生效，头顶下降约 0.36 格（`:110-111`）；
  - 卧倒开 / 关 8 次：一帧内转 90° 并平移（`:104-109`）。
- **转身**：身体朝向每帧跳变 p99 13.4°、最大 40°，折合 p99 30°/tick；超过 20° 的帧大多在走路时。
  - 走路时转向来自原版 `MoveControl`（每 tick 最多 90°）；
  - 交火时是 `face()` 的 20°/tick（`SoldierBrainGoal.java:628-638`）。服务端写的 `yBodyRot` 不同步到客户端；客户端的身体朝向由客户端自己的 `BodyRotationControl` 按同步来的 `yRot` 算（r1 审卡更正）。
- **姿态抖动**：服务端姿态切换 130 次，其中 21 次只保持了不到 5 tick。最多的是 aim→crouch→walk（5 次），来自 COVER 状态的 `moving ? WALK : CROUCH`（`SoldierBrain.java:99`），导航一停一走就来回切。
- **开火**：没有后坐动作。`SoldierFire.shoot` 返回的是命中类型（`SoldierShot.MISS=0 / BODY / BLOCK / HULL`，`SoldierShot.java:12`），不是发数；脱靶也是开了枪。AIM 片段 24–48 tick 段每个节点都不动（脚本核对，偏差 0）；开火只在服务端发粒子（`SoldierFx`），客户端不知道是谁、哪一 tick 开的枪。
- **AIM 片段里的"跳帧"**：统计里那 51 次"同模型片段跳帧"（24→36、36→48.9），都发生在 24–48 这段静止区间，画面上看不出来，不算问题。
- **原地踏步**（脚在动、人没动）：67 帧 / 20455 帧，约 0.3%，不是主因。
- **位置**：移动时客户端插值正常（每帧位移平稳），没有逐 tick `setPos`。走走停停来自状态切换，不是插值失效。
- **客户端状态的键**：`Entity.equals/hashCode` 用实体 id（r1 审卡用 javap 核对）。兵离开视距再回来时，客户端新建的实体 id 不变，按实体作键的 `WeakHashMap` 会取到旧状态（`CrewPoseBlend` 也是这个写法）。本卡把状态直接放在 `SiegeSoldier` 的字段上。
- **模型解析中**：模型还没解析完时，`rawSoldier` 返回 false，渲染器改画 hold（`SiegeSoldierRenderer.java:115-117`）；`SamModels.rawSoldier` 第一次画某个模型时才建 LOD 表（`SamModels.java:40`）；`drawSoldier` 遇到缩放小于 0.001 时直接 return，跳过整棵子树（`SamNode.java:88`）。
- **姿态同步**：`DATA_POSE` 是 byte 实体数据（`SiegeSoldier.java:29`）。客户端在 `onSyncedDataUpdated` 里记下前后姿态和切换 tick（`:200-208`）。`SoldierPose.frame` 只对"举枪进出"（raise / lower）做了片段内的过渡（`SoldierPose.java:64-75`）。

## 3 设计（定死）
### 3.1 纯规则（`campaign/soldier/`，纯 Java，可离线测）
新顶层类 `SoldierBlend`：
- `BLEND = 4`（tick）：过渡时长。
- `float weight(float sinceChange)`：smoothstep，0..1。≤0 返回 0，≥ BLEND 返回 1。
- `float angle(float from, float to, float w)`：按最短角度插值，先 wrap 到 ±180。
- `float approachYaw(float current, float target, float dt, float maxPerTick, float tau)`：
  - 差值先 wrap；一阶跟随 `diff * (1 - exp(-dt / tau))`，再按 `maxPerTick * dt` 截断；
  - `dt <= 0` 时不动；
  - 常量 `YAW_MAX = 30`（°/tick，大于 `face()` 的 20°/tick）、`YAW_TAU = 0.5`（tick；匀速 20°/tick 时稳态滞后 20/(1−e^−2) ≈ 23.1°）。
- `float amount(float current, boolean on, float dt, float downTicks, float upTicks)`：卧倒或下蹲的程度 0..1，线性逼近目标，下和起各用自己的速度。
  - 卧倒：倒下 12 tick（`PRONE_DROP`），起身 8 tick；下蹲：下和起都是 4 tick。
- `float kick(float sinceShot, float startValue)`：后坐量 0..1。
  - 开枪后 1 tick 内从 `startValue` 线性升到 1，之后 3 tick 内按 `(1 − u)²` 降到 0（u = (sinceShot − 1) / 3）；
  - `sinceShot < 0` 或 ≥ 4 返回 0。
  - 连射时，新一枪的 `startValue` 取开枪那一刻的当前值，不会回零再升。
- `float clampDt(float age, float lastAge)`：返回 `age - lastAge`。三种情况返回 -1，表示"按首帧处理：直接取目标值、不过渡"：
  - `lastAge` 是 NaN：没画过，`SiegeSoldier` 里 `lastAge` 初始化为 `Float.NaN`；
  - 差值 < 0；
  - 差值 > 4（卡顿）。

`SoldierPose` 加防抖：
- `static int settle(int current, int wanted, int heldTicks)`：
  - 只延迟"停下"：`current` 是 WALK 或 RUSH、`wanted` 是 HOLD 或 CROUCH、`heldTicks < DWELL`（`DWELL = 6`）时，返回 `current`；
  - 其余一律返回 `wanted`。起步（HOLD/CROUCH → WALK/RUSH）不延迟，不会出现摆着站姿平移（滑步）；进出 AIM、RELOAD、PRONE、SIGNAL、THROW、DOWNED 也都立即生效。

### 3.2 服务端（`SoldierBrainGoal`、`SiegeSoldier`、`SoldierFire`、`SoldierBody`）
- **姿态写入**：goal 自己记 `poseNow`（最近一次写入的姿态）和 `poseHeld`。
  - 每 tick：`want =`（原有 signal 规则不变）；`next = SoldierPose.settle(poseNow, want, poseHeld)`；`next == poseNow` 时 `poseHeld++`，否则 `poseNow = next`、`poseHeld = 0`；然后 `body.setSoldierPose(next)`。
  - 睡眠早退分支（`:117-121`）逻辑不改，只加一句同步：`poseNow = HOLD; poseHeld = 0`。
- **后坐同步**：
  - `SiegeSoldier` 加实体数据 `DATA_FIRE`（byte，定义在 `DATA_SHOUT` 之后），开一枪加 1，溢出回绕。它走原版实体数据（和 4A 的 `DATA_SHOUT` 同一种做法），不是自定义网络包，不涉及 NBT 和注册 ID。
  - `SoldierBody` 接口加 `default void fired() {}`，`SiegeSoldier` 覆写，在里面加 1。
  - 调用点：
    - `SoldierFire.shoot`：在 `:63` 的发射器 / 非活世界守卫之后，`:103` 的 Musket 早退之前，调 `soldier.fired()`。脱靶也算。
    - `launch`：`addFreshEntity` 成功之后（`:171` 附近）。
    - `rocket`：`addFreshEntity` 成功之后（`:200` 附近）。
  - `SiegeSoldier.clientShotAt` 初始化为 -1000（和 `lastHurt` 同样的写法），刚进视距的兵前 4 tick 不会无故后坐。
  - 客户端在 `onSyncedDataUpdated` 里：`tickCount == 0` 时收到的值（实体随生成包带来的初始数据）只记下、不算开枪；之后值每变一次，记 `clientShotAt = tickCount` 和 `clientKickFrom = 当前后坐量`。默认值 0 不会随初始数据发过来，所以进视距后真开的第一枪不会被吞掉。

### 3.3 客户端（`client/SiegeSoldierRenderer`；状态放在 `SiegeSoldier` 的字段上）
`SiegeSoldier` 加客户端字段（普通 float 和数组，不引用任何客户端类）：
- `float[] blendLast, blendFrom`：上一帧实际画出的各节点变换，以及过渡起点快照。每个节点 9 个数：px py pz rx ry rz sx sy sz。
- `String blendModel`：上一帧成功画出的模型 id。
- `int blendChanged`：上次看到的 `clientChanged`。
- `float blendAt`：过渡开始时的 age。
- `float drawYaw, drawFlat, drawCrouch`；`float lastAge = Float.NaN`；`float lastDt`（本帧 `clampDt` 的结果，给台架判断首帧）。
- 加公开只读 getter，给台架读真实画出的值。

渲染流程（每帧一次）：
1. `age = tickCount + partial`，`dt = SoldierBlend.clampDt(age, lastAge)`，然后 `lastAge = age`。
2. 目标模型 = `SoldierKind.model(kind, f[0])`。本帧实际要画的模型 `id = SamModels.ready(目标) ? 目标 : hold 的 id`（`ready` 是现成的公开方法，`SamModels.java:60`；没载入时它会顺带启动后台解析）。以下任一情况都开始一次过渡：`from ← last` 的拷贝，`blendAt = age`：
   - `id` 和 `blendModel` 不同（目标载入的那一帧，id 从 hold 变成目标，正好过渡一次）；
   - `clientChanged != blendChanged`（姿态变了，哪怕模型没变，比如 AIM 片段从放枪跳回举枪）。
   `dt == -1`（首帧或卡顿）时不开始过渡，直接画目标。
3. 绘制：`SamModels.rawSoldierBlend(id, f[1], from, weight(age - blendAt), last, level, edges, pose, buffers, light, overlay)`。
   - 返回 true（模型已载入）：`blendModel = id`。
   - 返回 false（极少见：`ready` 刚报已载入、本帧又取不到）：本帧改画 hold，也用 `rawSoldierBlend`，`blendModel` 记成 hold 的 id。解析期间和加载失败时，第 2 步已经选了 hold，`id` 每帧不变，所以不会反复开始过渡，hold 循环照常播放，不冻结。
   - 无论成败，`blendChanged = clientChanged`。
4. **身体朝向**：渲染用 `drawYaw = approachYaw(drawYaw, rotLerp(partial, yBodyRotO, yBodyRot), dt, YAW_MAX, YAW_TAU)`，代替原来的 `body`。`dt == -1` 时直接取目标。只改画面：字幕、碰撞箱、实体朝向数据都不动。
5. **卧倒 / 下蹲**（只在 fallback 路径，4F 交付真模型后不走这里）：
   - `drawFlat = amount(drawFlat, flat(want), dt, 12, 8)`，`drawCrouch = amount(drawCrouch, want == CROUCH, dt, 4, 4)`；`dt == -1` 时直接取 0 或 1。
   - 顺序：先平移 (0, 0.4, 0.95)×flat，再绕 X 转 −90°×flat，再缩放 Y 为 `1 − 0.2 × crouch × (1 − flat)`。卧倒时不叠加下蹲缩短。
6. **后坐**：`k = kick(age - clientShotAt, clientKickFrom)`。卧倒程度 > 0 或 `deathTime > 0` 时 k = 0。整个模型绕脚底后仰 `4° × k`、后移 `0.04 × k`，放在朝向旋转之后、卧倒变换之前。

`SamNode` / `SamModels`（只加不改）：
- LOD 和节点编号：`SamModels.rawSoldierBlend` 和 `rawSoldier` 一样走 `SOLDIER_LOD.add(id)` 建 LOD 表。节点编号用单独的标记：`SamNode` 新字段 `soldierIndex` 初始为 -1；`rawSoldierBlend` 发现模型第一个节点的 `soldierIndex < 0` 时，按前序给整棵树编号。这样即使别的路径先调过 `rawSoldier`，编号也照样会设。编号是预先算好的，被跳过的子树不影响后面节点的编号。
- `SamNode.drawSoldierBlend(PoseStack, VertexConsumer, light, overlay, float t, int level, float[] s, float[] from, float w, float[] last)`：
  - 按 `soldierIndex` 读写 `from` 和 `last`；
  - 目标变换取样同 `drawSoldier`；有 `from` 且 w < 1 时逐分量插值，旋转用最短角度；
  - 缩放是否小于 0.001 按插值后的值判断；判为跳过时，仍把这个节点的变换写进 `last`，子树不画；
  - "不动的节点跳过矩阵运算"的优化只在不插值时保留。
- `SamModels.rawSoldierBlend(...)`：模型未载入返回 false（同 `rawSoldier`）；`last` 为 null 或长度不对时，按节点数新建，本帧不插值。

### 3.4 台架与录像
- `SoldierTestClient` 改成读 `SiegeSoldier` 上渲染器真实写下的值，不再自己复算：
  - 每帧记录每个兵的 `blendLast`（取它和上一帧相比的最大节点转角变化、最大位移变化）、`drawYaw`、`drawFlat`、`drawCrouch`、后坐量 k、`clientShotAt`。
- 改动前的数字仍由 `frames.py` 按关键帧复算（第 2 段已给出）；改动后的数字由新记录直接算。
- `frames.py` 新增：
  - 所有指标按"帧间 tick 数"归一（每 tick 的变化）；
  - 排除首帧、帧间 > 1 tick 的帧，以及 `clampDt` 返回 -1 的帧；
  - 输出朝向的稳态跟随误差（`drawYaw` 和实体身体朝向之差）。
- 录屏改 30 fps（`run.sh.txt` 里 `-framerate 30`），前后两轮都用 30 fps 重录，条件一致。
- 前后对比录像：
  - 同一驱动场景，基线 jar 和新 jar 各跑一轮；
  - 按场景日志对齐，`hstack` 左右并排：左"修复前"、右"修复后"，带中文字幕；
  - 内容是 S1 交火 20 s 加 S2 卧倒起身 10 s；
  - ≤ 5 MB，放 `tools/ai/soldier/realgame/video/4as-before-after.mp4`。

### 3.5 不做
- 不改模型和贴图，不做新姿态的美术（4F）。
- 不改寻路速度和转向律：`MoveControl` 的 90°/tick 保留，只平滑画面。
- 不加网络包，不改 `DATA_POSE` 的语义。
- 不做逐节点的上身后坐（模型没有单独的上身节点）。

## 4 验收（不许删改）
1. **过渡权重**：`SoldierBlend.weight` 在 0、1、2、3、4、5 tick 的值，分别是 0、0.15625、0.5、0.84375、1、1（smoothstep 精确值）；负数返回 0。
2. **角度插值**：从 170° 到 −170°，w = 0.5 时得 ±180°，不能得 0°；从 10° 到 30°，w = 0.25 时得 15°。
3. **朝向跟随**：
   - 目标差 90°、dt = 1 时，单步变化 ≤ 30°；
   - 目标差 5°、dt = 1 时，单步变化 = 5 × (1 − e^−2) ± 0.01；
   - 跨 ±180 走最短路；dt ≤ 0 时不动；
   - 目标每 tick 匀速转 20°，跑 40 tick 后，跟随误差稳定在 ≤ 25°。
4. **卧倒 / 下蹲程度**：卧倒从 0 起，6 tick 后 0.5、12 tick 后 1；起身 4 tick 后 0.5；下蹲 2 tick 后 0.5。
5. **后坐**：
   - `kick(t, 0)` 在 t = 0、0.5、1、2.5、4、5 时，分别是 0、0.5、1、在 (0,1) 之间、0、0；
   - 连射：每 2 tick 开一枪、每枪的 `startValue` 取当时的值，连打 6 枪，第 2 枪到第 6 枪之间 k 始终 ≥ 0.4，不回零；
   - 第一次同步不算开枪（离线测"首个值只记录"的纯方法，或写进游戏内检查项）；
   - `kick(0 − (−1000), 0)` 和 `kick(3 − (−1000), 0)` 都是 0：用初始值 −1000 时，新实体前几 tick 没有后坐。
6. **`clampDt`**：(10, 9.5) 得 0.5；(0.3, NaN)（新对象首帧）得 −1；(5, 9) 得 −1；(20, 10)（卡顿）得 −1。
7. **防抖**：
   - walk→hold 在 `heldTicks` 为 5 时保持 walk，为 6 时切；
   - rush→crouch 同样；
   - hold→walk、crouch→walk、aim→walk 在 `heldTicks` 为 0 时就切；
   - crouch→prone、hold→aim 立即切。
   - 胶水：姿态写入经过 `settle`（变异体"直接写 want"要被杀）。
8. **实测**（台架，新 jar，同一驱动场景，30 fps；按每 tick 归一，排除首帧、帧间 > 1 tick 的帧和重建帧），每项写出修复前 → 修复后：
   - 节点转角变化：所有帧、所有兵，每 tick 最大值 ≤ 32°/tick。阈值按关键帧数据定：同一 aim 片段放枪中途又举枪，单分量最大差 70°，乘 smoothstep 最大斜率 0.375/tick 是 26.3°/tick，再加片段本身的运动。修复前按关键帧复算：模型硬切那一帧中位 13°、最大 61°，按当帧 tick 数折算后另列。
   - 下蹲头顶高度变化 ≤ 0.1 格/tick（修复前一帧 0.36 格）；卧倒头顶高度变化 ≤ 0.35 格/tick，卧倒转角 ≤ 12°/tick（修复前一帧 90°）。
   - 渲染朝向变化 ≤ 31°/tick；稳态跟随误差另列。
   - "停下"方向（WALK/RUSH → HOLD/CROUCH）的姿态保持不到 DWELL 的次数为 0；移动类姿态保持不到 5 tick 的总次数另列（修复前 21）；移动中画 hold 的帧数不比修复前多。
   - 后坐：每次 `clientShotAt` 变化后 4 tick 内，记录里的 k > 0。排除 `drawFlat > 0` 和死亡中的帧，这时 k 按设计为 0。
9. **舰队绘制不受影响**：`SamNode.draw`、`SamNode.drawSoldier`、`SamModels.raw`、`SamModels.rawSoldier` 的源码与基线逐字相同（`git diff` 只有新增的方法和字段）。
10. **回归**：
    - 4A、4D1、FIX1 各段离线测试全过，旧变异体全杀。唯一允许改的旧断言：`tools/ai/soldier-tests/SoldierChecks.java:997` 要求渲染器源码里有 `if (!SamModels.rawSoldier(`。等价改成 `rawSoldierBlend`，语义不变：先画当前片段，解析中画 hold；
    - 新变异体全杀，至少包括：`weight` 改成线性、`angle` 不 wrap、`approachYaw` 去掉截断、`settle` 去掉 DWELL、`settle` 连起步也延迟、`kick` 不衰减、`kick` 不从 `startValue` 起、`clampDt` 不处理负数；
    - 新增测试在基线代码上失败（贴输出）。
11. **前后对比录像**一段，≤ 5 MB，左右并排，中文字幕；另附前后两轮的 `frames.py` 输出。
- 游戏内检查项（交整合卡清单）：
  - 完整 jar 进被围城，看兵从走到举枪、举枪换弹、卧倒起身是否平滑，有没有肢体抽搐或倒放；
  - 远处兵（LOD 远档）是否正常、帧率不降；
  - 走出视距再回来的兵姿态正常；
  - 刚进视距的兵不会无故后坐；
  - 开火（含脱靶）有后坐，RPG / 肩扛防空发射时也有；
  - SAM 发射架和导弹图标照常。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号见第 6 段（`feat/soldier-3`）
- [x] 编译：台架 `build.sh.txt` 用 javac（`--release 17`）编真源码通过（`campaign/soldier/**` 含 client、`fleet/client/SamNode`、`SamModels` 等），输出 `built …/soldier-4a.jar`。完整模组未编译（容器没有 Gradle），合线前由整合会话跑 `reobfJar --offline`
- [x] 测试：`python3 tools/ai/test_soldier_rules.py` 结果 15791 通过、0 失败；56 个变异体全部被杀（新增 46–55 共 10 个）；"pre-S8 合同在旧代码上失败"照常
- [x] 回归测试在旧代码上失败：在基线 `9af8ef76c` 的工作树上跑新测试，输出 `error: file not found: …/campaign/soldier/SoldierBlend.java`、`SoldierChecks FAILED on the working tree`
- [x] 无吞异常；客户端过渡状态是实体自己的字段，随实体回收
- [x] 协议 / 存档键 / 注册 ID：未改。新增的是原版实体数据 `DATA_FIRE`，不是网络包
- [x] 与整合线冲突：审查者用 `merge-tree` 对 `integrate-20261014` 试合并，无冲突
- [x] 没有违反相关技术卡的不变量

## 6 结果（执行者填）
**提交**：
- `b769a5781` 实现；
- `88ab572fc` 台架只统计真画过的兵；
- `ab5b4f9e5`、`92dc4287a` LOWER_FAST；
- `ba19c0d2d` 对比录像和指标；
- 本段及审查后的小改动在其后的提交。

**做了**：完全按第 3 段实现：
- `SoldierBlend` 和 `SoldierPose.settle`；
- `DATA_FIRE` 和 `fired()`（3 处调用）；
- 姿态写入经过 settle，睡眠分支同步时钟；
- 渲染器做节点过渡、朝向限速、卧倒/下蹲渐变、后坐；
- `SamNode.drawSoldierBlend`、`SamModels.soldierNodes/rawSoldierBlend`，只加不改。

**偏离卡的一处（代码审查认可）**：`SoldierPose.LOWER_FAST` 从 8 改成 16。
- 原因：实测换弹前的快速收枪是 3 倍速，机枪收枪的肢体转角每 tick 约 57°，超过验收 8 的 32°/tick，而且这不是硬切，是动画本身播得太快。
- 改成 1.5 倍速后，机枪峰值约 25.8°/tick，其他兵种 ≤ 11.6。
- 换弹片段改为 64/48 倍速播放，峰值约 13°/tick。服务端换弹仍是 64 tick；离线断言（收枪中段 >48、64 tick 结束、单调不回跳）都通过。
- 代价：换弹手部动作压缩到 48 tick。

**实测**（台架，同一驱动场景，30 fps 录屏，约 4 名兵，各 125.9 s；修复前 = 整合线 9af8ef76c，修复后 = 本分支 92dc4287a；全文见 `tools/ai/soldier/realgame/video/4as-metrics.txt`）：

| 项 | 修复前 | 修复后 | 验收 |
|---|---|---|---|
| 模型切换时节点转角 | 一帧内硬切：中位 13°、最大 59°（帧间中位 0.44 tick，折合每 tick 约 30°/134°） | 画出来的节点转角每 tick 最大 22.9°，p99 11.3° | ≤ 32 ✓ |
| 下蹲头顶高度 | 一帧 0.36 格 | 0.090 格/tick | ≤ 0.1 ✓ |
| 卧倒 | 一帧转 90° | 头顶 0.303 格/tick，转角 11.5°/tick | ≤ 0.35 / ≤ 12 ✓ |
| 身体朝向 | 每帧 p99 14.8°、最大 43°（实体朝向直接画） | 渲染朝向每 tick 最大 30.0°；稳态跟随误差 p99 19.2°、最大 131°（急转后约 0.3 s 才转到位） | ≤ 31 ✓ |
| "停下"不足 DWELL | 3 | 0 | 0 ✓ |
| 移动类姿态保持不到 5 tick 的总次数 | 25 | 24 | 另列 |
| 移动中画 hold 的帧 | 299 | 228 | 不增加 ✓（这些多是被击退时服务端是 HOLD/PRONE，和 settle 无关） |
| 后坐 | 没有 | 180 次开枪，4 tick 内都有后坐，0 次漏 | ✓ |
| 游戏帧率（llvmpipe） | 中位 44 fps | 中位 44 fps | 不降 |

- 修复前那一轮用的是当时的台架记录（客户端按关键帧复算）；修复后读渲染器真实写下的值，排除首帧、帧间 > 1 tick 的帧和屏幕外没画的兵。
- 录屏从 20 fps 改成 30 fps，前后两轮条件一致。

**对比录像**：`tools/ai/soldier/realgame/video/4as-before-after.mp4`（1.71 MB，左修复前、右修复后，中文字幕）：S1 交火 20 s，加 S2 炮击卧倒起身 10 s。

**运行已验**（台架，真 Forge 客户端，替身见台架 README）：过渡、朝向、卧倒/下蹲、后坐、防抖。

**运行待验**（完整 jar，游戏内）：
- 远档 LOD 的观感；
- 走出视距再回来；
- SAM 发射架和导弹图标不受影响；
- 急转身时画面落后约 0.3 s 是否可以接受。

## 7 风险与未知
- 4 tick 过渡会让"举枪"在画面上晚约 0.1 s 到位。服务端开火时机不变，所以可能出现"枪还没举平就看到枪口火"。如果明显，就把进 AIM 的过渡缩到 2 tick。
- 渲染朝向会比实体朝向慢一点：匀速转 20°/tick 时稳态滞后约 23°，急转时受 30°/tick 截断。只影响画面，命中判定不受影响。`YAW_TAU = 0.5` 几乎不再平滑，朝向主要靠 30°/tick 截断来限速（审卡 r2 指出，接受）。
- 每兵每帧多一份 14×9 的数组拷贝和插值，48 格内 24 个兵约 3 万次浮点运算/帧，可以忽略。LOD 表照建，远档照样走插值。
- `DATA_FIRE` 每开一枪同步一次（每兵约每秒 2–10 次），走原版实体数据追踪，带宽很小。
- "开始过渡"的两个触发条件、`fired()` 的三个调用点没有离线变异体，只能靠台架实测和游戏内检查项兜底。
- **留给 4F（代码审查 L4）**：4F 交付下蹲真模型后，CROUCH 片段会随 `still` 在第 0 帧和走路相位之间跳，而姿态和模型都没变，不会触发过渡。另外，有真卧倒模型的兵种不受"卧倒时不后坐"的屏蔽。4F 要加一个触发条件（比如上一帧的 `still`），后坐改按 `flat(want)` 屏蔽。已写进 4F 卡。
- `SamNode` 里另写了一份 `wrapDeg`（舰队包不能依赖士兵包），已加源码断言，要求它和 `SoldierBlend.wrap` 公式一致。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- **审卡 r1（Opus 5.5 子会话，最高强度）：驳回**。14 条已在 r2 改入：
  - 验收改按每 tick 归一；
  - 停下才防抖；
  - `fired()` 调用点改对；
  - 状态从按实体作键的表改成实体字段，`clampDt` 处理实体重建；
  - 同一模型内姿态变化也开始过渡；
  - 解析中的备用绘制也走过渡；
  - LOD 照建；
  - 节点预先编号；
  - 后坐从当前值起、首次同步不算开枪；
  - `YAW_MAX` 30 / τ 0.5，并更正朝向来源；
  - 睡眠分支同步 `poseNow`；
  - 台架改读真实值；
  - 写明卧倒和下蹲的变换顺序。
- **审卡 r2：驳回（小改）**。5 条新问题和小项已在 r3 改入：
  - `lastAge` 初始化为 NaN，用来识别首帧；
  - 解析中的备用绘制记 hold 的 id，`blendChanged` 无论成败都同步，不再冻结；
  - 节点转角阈值按数据定为 32°/tick；
  - 节点编号改用独立标记；
  - 授权等价修改 `SoldierChecks:997`；
  - 首次同步改用 `tickCount == 0` 判断；
  - 后坐验收排除卧倒和死亡的帧；
  - 加 `lastDt` 给台架；
  - 自检残留已删；
  - τ 的说明写进第 7 段。
- **审卡 r3：有条件通过**。两处已改：
  - A：先用 `SamModels.ready` 决定本帧画目标还是 hold，再和 `blendModel` 比，解析中不冻结；
  - B：`clientShotAt` 初始化为 −1000，并加离线断言。
  审查者模拟了"放枪中途又举枪"的过渡，最大 26.2°/tick，在 32 的阈值内。
- **代码审查 r1（Opus 5.5 子会话，高强度）：修后合**，没有阻断或高问题；LOWER_FAST 8→16 认可。已处理：
  - 补第 5、6 段；
  - L2：`SamNode.wrapDeg` 加源码断言，并和 `SoldierBlend.wrap` 逐值比对；
  - L3：重新分配数组的那一帧把 `lastDt` 置 −1；
  - L6：`frames.py` 的标签按修复前后区分。
  - L4 交给 4F；L5（每帧拼 hold id、数节点）量很小，不改；L7 写进运行待验；L8 public 字段可以接受。
- **代码审查 r2（同一子会话）：通过，可以合**。四项都核实了；审查者在干净导出上重跑 15791 通过、0 失败。完整 jar 合线前由整合会话跑 `reobfJar --offline`，部署归 Grok 4.6。
