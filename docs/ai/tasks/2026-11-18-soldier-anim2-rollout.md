# SOLDIER-ANIM2 新画法铺开到全部兵种、默认开启，补齐 ANIM 第 5.5 段逐帧指标

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**审卡通过**（r7：r6 核对有条件通过，唯一必改 T1 已按审查者给的写法改入，审查者明确改完即可开工）。可开工
- **r8 改卡（第二稿）待复核**：第 3.9 段设计补充、第 7b 段 C 项。
- **r8 放宽已授权**（整合会话 11-18 两次转达用户答复：7b C1 跑动中转向单列 p95 ≤ 0.3、C2 起步腿转 > 55° 用连续式、C3 链式事件上限取各段之和，均"同意"；IK 钉脚另开卡，与 4F 美术一起做）。第 4 段原文保留，另加"r8 修订"行。
- **默认开启已授权**（整合会话 11-18：用户的"那就做呗"算作上线授权；保留 `-Dradaraddon.soldier.rig=false` 退回旧画法）。PEEK/RETURN 期间不切 SIGNAL 已在 ANIM-P 里改（`feat/soldier-peek@4ea51628c`）。
- 来源：整合会话 11-18 转达。用户看过 ANIM-P 探身样片和 4B3 对战录像后答复"那就做呗"，算作认可样片方向（[ANIM 卡](2026-11-18-soldier-anim-overhaul.md) 第 5 段第 8 条）。整合会话的要求：
  - ANIM 第一阶段全面铺开到所有兵种；
  - 交付时补上逐帧指标（脚滑、上下身相位、切换跳变、渲染耗时）；
  - 审过后，和 ANIM-P（`feat/soldier-peek`）、ANIM（`feat/soldier-anim`）一起报整合会话合线。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；不允许替代
- 准入：能推送 GitHub；能跑 `tools/ai/soldier/realgame/` 台架（Xvfb、llvmpipe、ffmpeg）、`tools/ai/test_soldier_rules.py`、Python 3 加 numpy。
- 审查：Claude Opus 5.5 子会话。审卡用最高强度，代码审查用高强度。
  - **代码审查范围**：`feat/soldier-anim` 相对 `feat/soldier-3` 的**全部改动**，包括 ANIM 第一阶段样片代码（从未过代码审查）、ANIM-P 客户端部分和本卡。默认开启之前都要过审。
- 基线：`feat/soldier-anim@c5c045281`（ANIM-P 代码审查 r3 通过的版本；含腿朝移动方向转 `legOffset`、`turnLegs`，停步时保留腿转；`SoldierRigRenderer` 比 d4491a7df 多一行，第 2 段行号已按 c5c045281 重核）｜ 分支：继续用 `feat/soldier-anim`。ANIM-P 客户端再有新提交时，基线跟着更新，第 2 段行号随之重核。本卡在 `feat/soldier-3` 上的提交只放卡。
- 合并构建：需要 AI 行为的台架场景（battle2）用合并构建，做法如下：
  - `feat/soldier-anim` 合并 `feat/soldier-peek@b78b5db94`（ANIM-P 若有新提交，就写新提交号，重新合并）；
  - 冲突的 4 个文件（`git merge-tree` 11-18：SoldierChecks、test_soldier_rules、SoldierGameTest、video/README）取并集，补回右花括号；
  - 合并树的哈希写进第 6 段，供审查者复现；
  - 合并工作树只用来构建，不提交。
  - 两个分支由整合会话在同一次整合构建里合，中间不出包。
- 部署：本卡不合线、不部署。
- 相关技术卡：[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（容器实跑与录像）；索引里搜"骨骼 / 动画 / SamModels / 欧拉"，只命中 ANIM 卡本身。
- 文件范围：
  - `campaign/soldier/client/SoldierRigRenderer.java`；
  - `campaign/soldier/client/SiegeSoldierRenderer.java`，只改三处：开关判断那一处、构造器的预解析、注释；
  - `campaign/soldier/SoldierRigPlan.java`、`SoldierRig.java`、`SoldierRigState.java`、`SoldierPeekView.java`；
  - `tools/ai/build_soldier_rig.py`；
  - `src/main/resources/assets/radaraddon/sam_models/soldier_<kind>_rigs_*.json`、`textures/sam/soldier_<kind>_rigs_hold.png`：全部由脚本生成；删除步枪兵多余的 10 张 PNG 和 `soldier_rifle_rigs_walk.json`；
  - `tools/ai/test_soldier_rules.py`、`tools/ai/soldier-tests/`；
  - `tools/ai/soldier/realgame/`：场景、逐帧字段、指标脚本、剪辑脚本；`feat/soldier-peek` 上的 `cut_peek.py`、`frames_peek.py` 也一起改，把 `ANIMSAMPLE` 换掉；
  - ANIM 卡第 9 段：在 `feat/soldier-3` 上补写。
- 不许碰：
  - 服务端行为、伤害、AI；
  - Registry ID、NBT、SavedData、网络包、实体数据（不加 `DATA_*`）；
  - 舰队、导弹用到的 SamModels/SamNode 方法（逐字不变）；
  - 现有 `soldier_<kind>_<pose>.json/png`；
  - 4F 的 `_rig_` 文件名。

## 1 目标与玩家可见结果
- 5 个兵种都用新画法，**默认开启**：
  - 腿有膝盖；跑、蹲行、横移各有步态，脚不滑；
  - 上身持枪稳定，能边走边瞄；
  - 后坐作用在胸部和枪上；
  - 探身时有举枪过冲、上身侧倾、站跪交替。
- 服务端会发的全部姿态都由新画法画，信号、投掷、卧倒也包括在内。模型解析完成后，新旧画法之间不再来回切换。
- 交付时附上 ANIM 第 5.5 段的逐帧指标：
  - 每个兵种的脚本场景各一份；
  - AI 对战场景一份；
  - 渲染耗时一份。
  - ANIM 第一阶段欠的这几项一并补齐。

## 2 已证事实（文件:行号，基线 d4491a7df；r1、r2 审卡逐条核对）
- **开关**：`SoldierRigRenderer.java:28,34`。`ON = Boolean.getBoolean("radaraddon.soldier.animSample")`；不是步枪兵就返回 false。
- **覆盖的姿态**：`SoldierRigPlan.covers`（`:25-28`）只有 HOLD、WALK、RUSH、AIM、RELOAD、CROUCH。其余姿态走旧画法；旧画法 14 个节点、新画法 18 个，两者切换时这一帧是硬切。
- **上身片段的来源**：渲染器用 `SoldierPose.frame` 的 f[0] 选上身片段（`SoldierRigRenderer.java:65-66`），AIM 的 tick 钉在 SHOULDERED（`:68`）。`SoldierRigPlan.upper()` 只有测试在调用（`SoldierChecks.java:2260`）。
  - 上一个姿态是 AIM 时，`frame` 对非 AIM 姿态先返回 AIM 放下段（`SoldierPose.java:90-92`）。
  - 从 SIGNAL、THROW 回到 AIM 时，直接是 SHOULDERED（`:88`）。
- **表外姿态由服务端发出的地方**：
  - SIGNAL：AIM 时喊"接敌"，持续 20 tick（`SoldierBrainGoal.java:269,511`）；
  - THROW：`SoldierBrain.java:146`，烟在第 6 tick 出手（`SoldierSmoke.java:21` `RELEASE=6`）；
  - PRONE：`SoldierBrain.java:99`；
  - DRAG、DOWNED：没有地方发。
- **静止姿势取决于上一个姿态**：`SoldierRigPlan.lower` 规定，静止的 AIM/RELOAD 只有上一个姿态是 CROUCH 时才跪（`:37`）。所以 CROUCH → SIGNAL → AIM 时，AIM 的上一个姿态是 SIGNAL，兵会站起来。
- **骨盆朝瞄准方向**：只在 `aims()` 为真时成立，`aims()` 只认 AIM、RELOAD（`:57-59`）。
- **探身推断**：姿态一离开 AIM，推断就结束（`SoldierPeekView.java:29-31`）。这个推断不看兵种（`SoldierRigRenderer.java:74-76`）。探身中静止时的站跪由 `lowerPeek` 决定，它只认 `pose == AIM`（`SoldierRigPlan.java:46-49`）。发射器兵种不进 PEEK（`SoldierBrain.java:202,209` 的 `!launcher`）。
- **骨架**：5 个兵种的旧文件都是同一棵 14 节点树，枢轴相同。不同的只有 weapon、magazine 的枢轴：
  - rifle (-0.2,1.238,-0.25)；
  - lmg (-0.225,1.25,-0.188)；
  - sniper (-0.312,1.231,-0.237)；
  - verba、rpg (-0.263,1.069,-0.125)，magazine 无面。
  - verba、rpg 没有 reload 文件。
  - 同一兵种内，各文件的贴图 md5 相同，各节点网格的 md5 相同，枢轴和静止值也相同。
- **只画一份网格是成立的**：
  - `drawSoldierArray` 用所画模型的枢轴和静止值，再加数组里的轨道值（`SamNode.java:169-177`）；`sampleSoldier` 只输出轨道值（`:155-166`）。
  - 步枪兵 11 个 `_rigs_` 文件逐节点比对，`p`、`r` 都相同；在内存里重建后，5 个兵种的同一兵种各片段静止值也相同。
  - 节点编号 `soldierIndex`：每个模型第一次用到时按前序遍历独立编号（`SamModels.java:50-57`，`SamNode.java:64-68`）。所以树和子节点顺序必须一致。
  - LOD 表只给被画的模型建（`SamModels.java:86`）；`q` 全空的模型跳过图标 LOD（`:113-114`）。
  - 贴图按所画模型的 id 取（`:88`）。
  - `SamNode` 要求每个节点的 name、cell、p、r、ready、launch（p、r、s）、children、q 齐全，其中 q 可以为空（`SamNode.java:20-26`）。
- **解析是异步的**：模型第一次用到时才开始解析（`SamModels.java:74-81,122-126`）。片段没就绪时，渲染器走旧画法（`SoldierRigRenderer.java:97`）。由于 `||` 短路，上身片段要等下身片段就绪后才开始解析。加载失败不会重试（`SamModels.java:124`）。
- **预解析会被清掉**：`EntityRenderersEvent.AddLayers` 在实体渲染器的重载里同步发出（全部实体渲染器构造完之后），`FleetClient.java:40` 在其中调 `FleetModels.reset()`，清空 SamModels 的已解析表和解析中表（`SamModels.java:29`）。所以渲染器构造器发出的解析（`SiegeSoldierRenderer.java:50`）完成得早的会被清掉，要等渲染时再调 `ready()` 才重新解析。旧路径的数组第一次分配时会给后续一帧 `first=true`（`SiegeSoldierRenderer.java:130-136`）。
- **旧画法的预解析**：渲染器构造时把全部旧模型送去解析（`SiegeSoldierRenderer.java:41-52`），共约 21 MB（随即被上一条清掉）。开关开时，旧路径的前置代码每帧仍对当前姿态调 `SamModels.ready(target)`（`:125-128`），旧模型照样会在第一次用到时解析。
- **资源大小**：
  - 步枪兵 11 个 `_rigs_` 文件共约 3.5 MB，每个都带整份网格（约 126 KB）。文件的大头是轨道：hold 的上身轨道约 185 KB，被原样复制进 6 个下身片段（`build_soldier_rig.py:295-303,453`）。
  - 照现在的做法铺到 5 个兵种，合计约 16.7 MB；只清空 `q`，约 10.1 MB；每个片段只留本层轨道，约 4.3 MB（r1 审查实算）。
- **weapon 换父节点在万向锁处出错**：lmg/reload 和 sniper/reload 的中点误差分别是 2.19 和 2.06，阈值是 1e-2。原因是 weapon 在 torso 系里到了 Y=−90°，分解出的欧拉角跳到另一组解，而 `unwrap` 只会加减 360（`build_soldier_rig.py:88-103,173-195`）。其余兵种和片段都能过。
- **旧画法的卧倒**：`flatOn = !own && flat(want)`（`SiegeSoldierRenderer.java:148`）。变换顺序是：偏航 → 死亡侧倒 → 后坐 → 放倒（平移 (0,0.4f,0.95f)，再绕 X 转 −90f°），见 `:161-177`；f 按 12/8 tick 渐入渐出。后坐在 `drawFlat > 0` 时为 0（`:151`）。
- **扭转、侧倾、腿转**：扭转和侧倾加在 spine 上，随后 `turnLegs` 把 pelvis 转 −legOffset、spine 精确反转（`SoldierRigRenderer.java:118-120`；`SoldierRig.turnLegs`）。混合 `SoldierRig.blend` 在 `SoldierRig.java:116-127`。
- **台架帧率**：约每 tick 2.3 帧（`4as-metrics.txt`：game ticks per frame median 0.44）。
- **台架**：
  - `frames.py` 只比较轨道采样（`:49-60`），不算世界坐标。正向运动学在 `build_soldier_rig.worlds`，由 `footslip_peek.py:23-25,39` 引用。
  - 帧日志只记 `SiegeSoldier`（`SoldierTestClient.java.txt:57`），但友方兵用的是同一个渲染器（`SoldierClient.java:23`）。
  - R 段只有新画法才写（`:79`）。
  - `drawnNodes()` 返回的是旧路径实际画出的数组（`SoldierMob.java:141-143`），新画法不更新它。
  - 脚本场景里，换弹是蹲着不动做的（`SoldierGameTest.java.txt:365`）。
- **旧断言**：`SoldierChecks.java:2259` 断言 `lower(PRONE)==NONE && !covers(SIGNAL)`。`test_soldier_rules.py:161` 的变异体锚在 `lower` 的源码文本上。
- **ANIM 第 5.5 段的逐帧指标从未交付**（`tools/ai/soldier/realgame/video/README.md:49`）。

## 3 设计（定死）
### 3.1 资源：每个兵种一份网格，片段只带本层轨道
- `build_soldier_rig.py` 对 5 个兵种循环（`KIND` 改为参数），每个兵种的产物如下：
  - **`soldier_<kind>_rigs_hold.json`**：完整网格，带全部轨道。做法同 ANIM 4.2 节：拆腿、加 pelvis/spine、weapon 换父节点。配一张 `soldier_<kind>_rigs_hold.png`，复制该兵种的 hold 贴图。**画的永远是这一份**。
  - **其他片段 `soldier_<kind>_rigs_<clip>.json`**：节点树（含子节点顺序）、枢轴、静止值和 hold 完全相同；每个节点的 `q` 为空；字段齐全（见第 2 段）。轨道只留本层：
    - 下身片段（stand、run、walklow、strafel、strafer、crouch）只留 root、pelvis、腿、小腿的轨道，其余节点的轨道为空；
    - 上身片段（aim、reload、highready、signal、throw）只留 spine 子树的轨道。
    - 混合本来就只取本层的值（`SoldierRig.java:116-127`），所以画面不变。
  - **哪些兵种生成哪些片段**：
    - reload 只给有 reload 的兵种生成；
    - highready 只给 rifle、lmg、sniper 生成；
    - signal、throw 每个兵种都生成；
    - 不生成 walk（只在内存里做换父节点的验证）；
    - 只有 hold 有 PNG。
- **欧拉角分解**（M4）：
  - 两组等价解 (x,y,z) 和 (x+180, 180−y, z+180)，取离上一个关键帧最近的那组（三个分量的差都按 ±180 折回）。
  - 万向锁（|cos y| < 1e-6）时沿用上一帧的 z，只解 x。
  - 第一个关键帧取 |y| ≤ 90 的那组。
- **`--check`** 对每个兵种逐项验证并打印：
  - weapon 世界变换：关键帧 ≤ 1e-3，中点 ≤ 1e-2，用该兵种自己的旧文件做比对，覆盖全部有旧文件的姿态；
  - highready 刚体检查：≤ 1e-3，枪口抬 35°；
  - signal、throw：右前臂、weapon、magazine 的世界矩阵在全部关键帧上与 aim 在 SHOULDERED 时刻的一致（≤ 1e-3），即枪不脱手；左臂每 tick 的角速度 ≤ 25°；
  - **入场模拟**（N3）：分别从 low ready 的每个 tick（0..47）、aim SHOULDERED、high ready 出发，按渲染器的层过渡（`SoldierRig.blendTicks` 与最短时长表取大）进入 signal 和 throw，按 3.7 的附加角速度，逐节点 ≤ 30°/tick；
  - 同一兵种全部片段：节点树、子节点顺序、枢轴、静止值都与 hold 逐项相同；只有 hold 带面；
  - 每个片段只带本层轨道；
  - 下身过渡事件模拟（r6 S2）：与验收 4 同一口径（T1），覆盖起步、收步、步态切换、其他四类，按最终的 run 片段、blendTicks 与最短时长表计算，全部在验收 4 的上限内；
  - turnLegs 的精确前提（基线 c5c045281 已加，原按步枪兵 POSES 读文件、含将删除的 walk）改为按 `has` 表遍历全部兵种的全部片段（R1）；
  - 片段对过渡模拟（P1、Q1、Q2）：见 3.2 末"过渡时长"，逐对打印附加角速度的峰值，全部 ≤ 30°/tick；举枪（MOUNT）和缩回（OUT_QUAD）两类按 32°/tick 判（例外：曲线由 ANIM-P 定死，lmg 实算 30.2）；
  - 循环片段自身（Q1、S3）：按额定速度播放（run 0.22、walklow 0.15、strafe 0.16 与 0.25 格/tick），相邻 1/32 周期的节点转角 ≤ 15°（这是起约束作用的检查；现在 run 蹬离时 1/32 周期膝角变 23.6°）。生成器的改法（S2）：抬脚从零速起步（抬高按 smoothstep，不按 sin），加大骨盆下沉让腿离开伸直的 IK 奇点；
  - 产物和磁盘上的文件逐字相同；
  - 片段表和 Java 侧的 `SoldierRigPlan.has` 一致：脚本把这张表写进 `tools/ai/soldier-tests/rig_kinds.txt`，由离线测试比对。

### 3.2 片段选择（纯方法，渲染器只调它们）
- **`SoldierRigPlan.has(kind, clip)`**：兵种和片段的对应表。`clipFor(kind, clip) = has ? clip : LOW_READY`，只在新加的 `model(int kind, int clip)` 这一个出口套用；渲染器只调它。原有的 `model(String, int)` 保留不动（旧断言 `SoldierChecks.java:2261,2371` 在用，S1）。逻辑判断（`aims` 等）一律用套表之前的片段。
- **`SoldierRigPlan.upperPick(pose, before, since, age, f0, f1) → {clip, tick}`**：取代渲染器里现在的那几行。
  - SIGNAL → (SIGNAL, clamp(since, 0, SIGNAL_LEN))；
  - THROW → (THROW, clamp(since, 0, THROW_LEN))；
  - 上面两条不经过 AIM 放下段。
  - 其余姿态照现在的逻辑：f0 是 AIM 就取 (AIM, SHOULDERED)；f0 是 RELOAD 就取 (RELOAD, f1)；否则取 (LOW_READY, mod(age, HOLD_LOOP))。HIGH_READY 的规则（ANIM-P）不变。
  - 套 `clipFor` 后片段变成 LOW_READY 的（verba、rpg 的 RELOAD），tick 也换成 mod(age, HOLD_LOOP)，不沿用换弹的 0–64（S5）。
- **`aims(clip)`**：AIM、RELOAD、SIGNAL、THROW 时为真，骨盆朝瞄准方向。
- **站跪记忆 `SoldierRigPlan.stance(carried, pose, before) → 新 carried`**：
  - 插话姿态 I = {SIGNAL, THROW}，持枪姿态 A = {AIM, RELOAD}。
  - 取下面两种情况之一时，有效的"上一个姿态"沿用 carried：
    - pose ∈ I，且 before ∈ I ∪ A；
    - pose ∈ A，且 before ∈ I ∪ A（S4 定：跪着瞄准的兵换弹仍跪着，换完再瞄也跪着。这改了 ANIM 一期"RELOAD 只看上一个姿态是不是 CROUCH"的规则，测试一并改）。
  - 其他情况下，有效的"上一个姿态"取 before。
  - 静止时，有效的"上一个姿态"是 CROUCH 就跪，否则站。
  - carried 挂在 `SoldierRigState` 上，姿态变化时更新。
  - 探身中静止时由 `lowerPeek` 按同侧次数定了站或跪，就把结果写回 carried（站 → HOLD，跪 → CROUCH），所以探身中直接 AIM→RELOAD 时站跪不翻（S3）。
- **探身推断**：渲染器传给 `SoldierPeekView.frame` 和 `lowerPeek` 的都是映射后的同一个姿态（SIGNAL → AIM），所以探身中喊话时下身片段不变（N2）。
- **`covers(pose)`**：对 0..LAST 全部为真。`lower` 和 `upper` 的映射：

  | 服务端姿态 | 下身（移动 / 静止） | 上身 | 另加 |
  |---|---|---|---|
  | SIGNAL、THROW | 步态片段 / 按站跪记忆选跪或站 | signal（20 tick）/ throw（18 tick） | — |
  | PRONE、DOWNED | stand | LOW_READY | 放倒，见 3.4 |
  | DRAG | walklow（相位有符号） | LOW_READY | — |

- **占位关键帧**（脚本生成）：
  - 两个片段都从 aim 在 SHOULDERED 时刻的姿势出发，只动左上臂和左前臂。
  - signal：先停在 aim SHOULDERED，直到进入它的层过渡走完，然后用 5 tick 抬到指向前上方，保持，最后 5 tick 放回，总长 20 tick。进入 signal 的过渡最长 6 tick（`minBlend` 对目标为 signal 的片段对封顶 6），所以举手至少保持 4 tick（S1）；入场模拟在 6 tick 内过不了的，就减小抬手角度。
  - throw：0–4 后引，4–7 前送（第 6 tick 出手，`SoldierSmoke.RELEASE`），7–18 收回。出手时刻不变；后引的幅度和时机以 3.1 的入场模拟为准，可以在这些约束内调整关键帧时刻，结果段写明最终值。
- **层过渡**：任一层片段 id 一变，就从上一帧画出的值开始过渡（ANIM 一期规则）。新旧画法之间不再切换，所以不存在 14/18 节点数变化造成的硬切。
- **过渡时长按姿势差定（P1）**：纯方法 `SoldierRig.blendTicks(from, to, isUpper, upper)`：Δmax = 本层各节点起点与目标的最大旋转差（矩阵夹角），T = clamp(⌈1.5·Δmax/30⌉, 4, 8) tick，权重按 `SoldierBlend.weight` 的形状拉伸到 T。举枪的 MOUNT 曲线和缩回的 OUT_QUAD 曲线不变（ANIM-P 已定）。
  - 以离线模拟为准：3.1 的入场模拟扩到**所有可能相邻的片段对**——下身全部片段之间（含循环片段任意 tick 切出），上身 low ready、aim、reload、highready、signal、throw 之间（含 MOUNT、OUT_QUAD 曲线、reload 起点的快动作），各兵种逐对判。
    - 判的是**过渡附加角速度**（Q1）：每个节点 max(0, ω_实画 − ω_参照)，参照帧 = 同一时刻层过渡权重为 1 时画出的帧（目标片段照常推进；循环片段按 3.1 的额定速度推进）。≤ 30°/tick；MOUNT、OUT_QUAD 两类 ≤ 32°/tick。
    - **最短时长表**（Q2）：纯方法 `SoldierRigPlan.minBlend(kind, upper, fromClip, toClip)`，"兵种 × 层 × 源片段 → 目标片段 → 最短 T"，缺省 0。渲染器取 max(blendTicks, minBlend)，上限 10。表由模拟得出：公式给的 T 不够的片段对才进表。Python 侧同表写进 `tools/ai/soldier-tests/rig_blend.txt`，离线测试比对（同 `rig_kinds.txt`）。

### 3.3 解析与回退（M3）：按兵种全有或全无
- 渲染器构造时（每次资源重载都会重新构造），对每个兵种：
  - 核对 `has` 表里的全部文件都存在，包括 `_rigs_hold.png`。缺任何一个，这个兵种就整个走旧画法，并打一次警告。
  - 文件齐全就全部送去解析，但**放在 `FleetModels.reset()` 之后**（N4）：构造器里用 `Minecraft.getInstance().tell(...)` 排到本次重载任务之后执行。旧画法 hold 的预解析也挪进同一个 tell()（S1）。
  - 就绪检查每帧对该兵种全部片段调 `SamModels.ready(id)`（只是查表），被清掉的会自动重新发出解析。
- `SoldierRigRenderer` 记一张"兵种就绪"表，构造时清空。某兵种的全部片段都已解析完，才置为就绪。
  - 就绪之前，这个兵种整个走旧画法；
  - 就绪之后，这个兵种不再回退。
  - 万一出现采样失败（解析结果为空），整个兵种标记为失效，走旧画法，打一次警告。不在新旧画法之间来回切。
  - 每个兵种就绪时打一行日志（S7），台架用它做统计起点。
- **开关开时**，旧模型只预解析各兵种的 hold，供回退使用；关时照旧全部预解析。`SiegeSoldierRenderer` 构造器里只在 `SamModels.ready(id)` 前加一个判断。旧路径的前置代码每帧仍会对当前姿态调 `ready(target)`（第 2 段），所以省下的只是"预先"解析，不是总量（S3）。
- 帧日志按兵记下"本帧由哪种画法画"（R 段有没有，加上一个路径标记）。

### 3.4 放倒、死亡、后坐（M7）
- 新画法自己维护放倒量，抽成纯方法 `SoldierRig.flatStep(prev, pose, dt, first)`：`SoldierBlend.amount(prev, SoldierPose.flat(pose), dt, FLAT_DOWN, FLAT_UP)`，首帧直接取 0 或 1。它和 `own`、`drawFlat` 无关；渲染器只调它（S6）。
- 纯方法 `SoldierRig.extras(twist, lean, kick, flat, dead) → {twist, lean, kick}`：
  - 扭转、侧倾乘 (1 − flat)；
  - flat > 0 或 dead 时，后坐为 0。
  - 渲染器只调用这个方法。
- 帧数组上的执行顺序（N1）：`extras` → `lean` → `apply`（扭转、后坐）→ `turnLegs`。层过渡的基底 `r.last` 仍在 `extras` 之前拷贝（`SoldierRigRenderer.java:115`），不得挪到 `turnLegs` 之后：turnLegs 重新分解 spine 的欧拉角，扭转加腿转超过 90° 时会换到另一组等价解，从那里混合会绕远路（S4）。
- 新画法不用调用方传入的 `first`，只用自己的 dt < 0 和状态初始化判断首帧（S1）。
- **腿转目标抽成纯方法**（r6 S1）：`SoldierGait.legTarget(cur, steps, loops, flat, kind, f, s)`，渲染器只调它；放倒时回零的测试和变异体打在它上面。
- **放倒时腿转回零**（R1）：基线停步时保留腿转（`SoldierRigRenderer.java:90`），放倒后模型 Y 轴水平，残留的腿转会让双腿绕身体纵轴翻滚。所以放倒量 > 0 时腿转目标取 0，按 30°/tick 回零；起身后保持 0，等下一步再转。测试和变异体见验收 2。
- 整体变换顺序和旧画法一样：骨盆偏航 → 死亡侧倒 → 放倒（平移 (0, 0.4f, 0.95f)，再绕 X 转 −90f°）。后坐在 spine/torso 上，不再整模型后仰。

### 3.5 开关：默认开启
- `ON = !"false".equalsIgnoreCase(System.getProperty("radaraddon.soldier.rig", "true"))`。
  - 只认 "false"；写 "0"、"off" 仍然是开着的。注释和游戏内检查项里写明这一点。
  - 旧属性 `animSample` 不再读。
- 台架：`RIG=0` 时传 `-Dradaraddon.soldier.rig=false`。删掉 `ANIMSAMPLE`，引用它的脚本和 README 一起改，包括 peek 分支上的 `cut_peek.py`、`frames_peek.py`。
- 去掉"只画步枪兵"的限制；兵种取 `SoldierKind.ART[SoldierKind.clamp(kind)]`。
- 旧画法的代码分支逐字保留。

### 3.6 台架
- **帧日志**：
  - 记录全部 `SoldierMob`（敌我两边），标明阵营。
  - R 段加：兵种、路径标记、放倒量、`deathTime`、上下身片段的 tick、两层的过渡权重与时长，以及 `r.frame` 的全部节点值（这一帧实际画出的值，已含扭转、侧倾、后坐）。片段 tick 和权重用来离线重建 3.7 的参照帧（Q1）。
  - 旧画法的帧用 `drawnNodes()`，即旧路径实际画出的数组。
- **场景 `SCENE=anim KIND=<0..4>`**（同一个 jar，RIG=0 和 RIG=1 各跑一遍）。跑步、PEEK 横移、移动中换弹、蹲行这四段各重复到每组 ≥ 200 帧（约 90 tick 以上；台架约每 tick 2.3 帧，N5）。在 ANIM 原来的序列之后加这几段：
  - 换弹加导航前进 ≥ 3 格；
  - 从 AIM 进 SIGNAL 一次；
  - 从 CROUCH 进 SIGNAL、再回 AIM 一次；
  - THROW 一次；
  - PRONE 进出一次。
- **场景 `SCENE=battle2`**：合并构建，新画法一局，全部兵（敌我）。
- **场景 `SCENE=rigperf`**：
  - 56 个兵排成 7×8 方阵，间距 2 格，方阵中心离摄像机 10 格，兵种按列轮换。
  - 移除 AI，由驱动按同一脚本循环：跑 → AIM 横移 → 蹲 → 换弹 → 站 → SIGNAL → THROW → PRONE。移动幅度 ≤ 1 格，同方向同速度。
  - 同一个 jar 跑 RIG=0 和 RIG=1 两遍。
  - 两遍都只记相同的字段（每帧耗时、LOD 档），不写 R 段。
  - 从各兵种的就绪日志都出现、且第一轮姿态循环结束后开始统计（S3、S7）。
- **渲染耗时**：台架补丁 `base-rigcost.patch.txt`，在 `SiegeSoldierRenderer.render` 进出处打 nanoTime，按帧累加。生产代码里不加计时。

### 3.7 指标定义（`rig_metrics.py`，写死）
- **共同规则**：
  - 只取 0 < dt ≤ 1 tick 的帧。
  - 下列帧排除，但分类计数：
    - 台架瞬移：单帧位移 > 1 格；
    - 卡顿后的第一帧：dt > 1 tick 或 dt < 0；
    - 实体首帧；
    - 死亡帧：`deathTime > 0`；
    - 兵种就绪前的帧（只用于 RIG=1 的跑次）。
  - **下身过渡、原地转向单列（P2 选 A：改指标；Q3）**，都从各片段组里移出，不排除、单独计数：
    - 下身过渡：下身层过渡进行中的帧，按事件分类——起步（静止 → 循环片段）、收步（循环 → 静止片段）、步态切换（循环片段之间：前进 ↔ 横移、左右换向）、其他（静止片段之间）。按**每次事件**判：触地帧 = 该帧较低的那只脚、离地 ≤ 0.05（同脚滑的定义）；每只脚只累加它作为触地脚的那些帧（相邻两帧都是）上的世界位移，两只脚取较大（T1）；
    - 原地转向：下身是静止片段、腿的世界偏航（pelvisYaw + legOffset）每 tick 变化 > 3°、且不属于下身过渡的帧。
    - 各片段组只量稳态帧。
  - 每一类排除了多少帧都要报出。
  - 世界坐标：根节点偏航（新画法 pelvisYaw，旧画法 drawYaw）+ 所画模型的静止值 + 帧数组，用 `build_soldier_rig.worlds` 的约定计算。新画法的帧数组直接用 R 段读回的 `r.frame`，它已经含 pelvis 的腿转和 spine 的反转，**不要**再把 legOffset 加到偏航上（N1；`footslip_peek.py` 读的是片段采样，才需要加）。
    - 旧画法额外乘上蹲姿压扁和放倒；
    - 新画法乘上死亡侧倒和放倒。
- **脚滑**：
  - 每帧取较低的脚，离地 ≤ 0.05 格算触地，量它相邻两帧的水平位移，换算成格/tick。
  - 按组统计。新画法按下身片段分组；旧画法按"服务端姿态 × 移动与否"分组。PEEK 横移段和移动中换弹段单独列出。
  - 每组样本数 ≥ 200 帧才判，不足的照实给出、不判。
- **上下身相位**：
  - (a) 触地期滑移：一次触地（同一只脚连续触地的帧段）中，这只脚的世界位移累计值，给出中位数和 p95。这一项不使用相位推进的计算，与之独立。
  - (b) 上下身分离：取 AIM 且骨盆系横向速度 > 0.1 格/tick 的帧。
    - 腿摆幅度：从实际画出的帧数组，在骨盆坐标系里量大腿轴线（髋到膝）的摆角，在一个步幅周期（20 片段 tick）的滑窗里取最大减最小（S6：不把腿转和骨盆偏航算进摆幅）；
    - 枪口方向和目标方向的夹角。
- **切换跳变**：
  - 只量服务端姿态切换后 4 tick 内的帧，以及任一层片段 id 切换后、该次层过渡实际时长内的帧。
  - 量**过渡附加角速度**（Q1）：每个节点的局部旋转矩阵，相邻帧之间的夹角换算成 °/tick 得 ω_实画；同样算参照帧（R 段的片段 tick 重建，层过渡权重为 1，扭转、侧倾、后坐、腿转相同）得 ω_参照；取 max(0, ω_实画 − ω_参照)。原始角速度也照实给出，只记录。
  - 画出的骨盆偏航 °/tick；扭转值。R 段记 `extras` 缩放之后实际画出的扭转、侧倾（S6）。
- **渲染耗时**：每帧士兵渲染总耗时的中位数和 p99。

### 3.9 r8 补充设计（实现中发现，r8 审查接受第 1、4 条，第 2、3 条待复核）
1. **腿的偏航保持在世界里**：`SoldierGait.legTarget` 给世界偏航目标（躺下取骨盆、在循环片段里迈步取运动方向、其余保持原值），按 30°/tick 追；`legOffsetOf` 求它相对骨盆的角，夹在 ±55°（超出就被骨盆拖着走）。骨盆转、运动方向不变时，触地脚不跟着转。
2. **腿转、相位按画出的下身片段定**（`SoldierRigPlan.legKind`）：横移片段按横移，其余（run、walklow）按前进；不用步态类别的滞回值。
3. **下身过渡的源片段续播**（`SoldierRigPlan.liveSource`）：源是循环片段、且它自己不在过渡中（也不是首帧）时，过渡期间源片段按身体的实际移动推进自己的相位（`advance`，按它自己的轴和步幅）；否则源是冻结的上一帧。限幅参照取两片段按本帧权重的混合（`SoldierRig.liveRef`）。
4. **层过渡逐节点限幅**（`SoldierRig.slew`）：过渡进行中，每个节点相对上一帧画出值的旋转（矩阵夹角）不超过"参照本帧自身的旋转 + 30°·dt"（MOUNT / OUT_QUAD 曲线为 32）；超出就沿四元数 slerp 截短，写回最接近原值的 Z-Y-X 角，仍超就二分，最坏保留上一帧。过渡在权重到 1、且画出值与参照之差 ≤ 0.5° 时结束；否则继续追，超过名义时长 10 tick 直接取目标，计数（帧日志 R 段）。blendTicks 和最短时长表保留为名义时长。
5. **循环片段的起始相位**（`SoldierRigPlan.startPhase`）：从静止起步时相位为 0；循环之间沿用相位，加偏移：前进 ↔ 前进 0，前进 ↔ 横移 0.625，左右换向 0.3125（模拟搜出的最小滑移档）。
6. 扭转按 30°/tick 追目标（`approachTwist`）；dt < 0 的帧结束两层过渡。

### 3.8 明确不做
- 4F 美术，真正的卧倒、拖拽、倒地动画，友方外观；
- 瞄准朝向同步；
- 服务端行为（"PEEK 中用 SIGNAL 顶替 AIM"已在 ANIM-P 解决：`SoldierBrain.shownPose`，PEEK、RETURN 中不显示 SIGNAL）；
- 各兵种步态差异化。

## 4 验收（不许删改）
1. **资源**：
   - `--check` 通过，逐兵种打印 3.1 节每一项；lmg、sniper 的 reload 中点误差 ≤ 1e-2。
   - 改后全部 `_rigs_` 的 json 加 png 合计 ≤ 8 MB（贴 `du` 输出）。
   - 离线测试比对 `rig_kinds.txt` 和 `has`，并核对文件一一对应：表里有的必须存在，表里没有的必须不存在。
2. **纯类测试**（`SoldierChecks` 新增 `anim2` 段）：
   - `covers` 全为真；
   - `clipFor`、`has`：verba、rpg 的 RELOAD、HIGH_READY 换成 LOW_READY，其他兵种不变；
   - `upperPick`：AIM → SIGNAL 的第 1 tick 就是 signal，tick 由 `since` 驱动并被夹住；THROW 同理；
   - `aims` 含 SIGNAL、THROW；
   - `stance`：CROUCH→SIGNAL→AIM 静止时跪；CROUCH→AIM→SIGNAL→AIM 静止时跪；HOLD→AIM→SIGNAL 静止时站；CROUCH→AIM→RELOAD 静止时跪；
   - 探身中 AIM→SIGNAL→AIM：下身片段（`lowerPeek` 的结果）不变；
   - `upperPick`：verba、rpg 的 RELOAD 取 LOW_READY 且 tick 为 mod(age, HOLD_LOOP)；
   - `extras`：放倒时扭转、侧倾按 (1 − flat) 缩小，后坐为 0；死亡时后坐为 0；
   - 放倒量的渐变：PRONE 进 12 tick、出 8 tick，与 `own` 无关。
   - 变异体全杀，至少包括：
     - verba 不换 RELOAD；
     - rpg 不换 HIGH_READY；
     - `covers` 漏掉 THROW；
     - signal 的 tick 用 age 推进；
     - SIGNAL 走 AIM 放下段；
     - `aims` 漏掉 SIGNAL；
     - `stance` 不沿用 carried；
     - `lowerPeek` 收到未映射的 SIGNAL；
     - 放倒量不按 `SoldierPose.flat`（`flatStep` 恒为 0）；
     - 放倒时后坐不归零；
     - 扭转不乘 (1 − flat)；
     - `blendTicks` 恒为 4；
     - `lowerPeek` 的站跪不写回 carried；
     - 放倒时腿转目标不取 0（R1）。
   - 放倒量 > 0 时腿转按 30°/tick 回零，起身后保持 0（R1）；
   - `blendTicks`：Δmax 60° → 4，90° → 5，105° → 6，极大 → 8；探身第奇数次（站）→ RELOAD 静止仍站。
   - **被取代的旧断言**：`SoldierChecks.java:2259` 的 `lower(PRONE)==NONE && !covers(SIGNAL)` 由本卡取代，改为 `covers(SIGNAL) && lower(PRONE, …)==STAND`；ANIM 一期"RELOAD 只在上一个姿态是 CROUCH 时跪"的断言（若有）按 S4 的新规则改写。`test_soldier_rules.py:161` 等锚在被改源码上的旧变异体，按新源码更新锚文本，语义不变。其余旧断言一律不动。
3. **新测试在基线上失败**：贴输出。
4. **逐帧指标（脚本场景，5 个兵种，新旧都给）**：
   - 脚滑：新做法每个下身片段组的 p95 ≤ 0.03 格/tick；PEEK 横移段和移动中换弹段的 p95 不高于现版本的对应段。
   - (a) 触地期滑移：新做法中位数 ≤ 0.02 格，p95 ≤ 0.05 格。
   - (b) 腿摆幅度 ≥ 15°；枪口与目标的夹角 ≤ 10°，用驱动给定的目标，只在脚本场景里判。
   - 切换跳变：每个节点的过渡附加角速度 ≤ 32°/tick，骨盆 ≤ 30°/tick，扭转 ≤ 60°，超限帧数为 0。
   - 原地转向的帧：脚滑 p95 ≤ 0.10 格/tick（站姿 0.125、蹲姿约 0.17 格的脚离转轴，30°/tick 的几何上限），帧数照实给出。
   - 下身过渡（Q3、R2、T1）：每次事件的累计滑移。触地帧按 3.7 的定义：该帧较低的那只脚，离地 ≤ 0.05；每只脚只累加它作为触地脚的那些帧（相邻两帧都是），两只脚取较大。上限按模拟（含腿转变化，按 r5 的过渡时长）加约 10% 定：
     | 类别 | 模拟（格） | 上限（格） |
     |---|---|---|
     | 起步（含起步时腿转转回 ≤ 55°） | 0.25–0.51 | 0.6 |
     | 收步 | 0.16–0.42 | 0.5 |
     | 步态切换（前进 ↔ 横移、左右换向） | 0.37–0.81 | 0.9 |
     | 其他（静止片段之间，如站 ↔ 蹲：脚位差 0.08–0.12） | ≤ 0.12 | 0.2 |
     给出每次的值、中位数和最大值。实现若超出这些上限，改过渡做法（例如 IK 钉脚），不放宽上限。
     - **r8 修订（用户 11-18 授权）**：起步事件过渡期间腿的世界偏航累计转动 > 55° 的，上限为 min(0.9, 0.6 + 0.35·rad(腿转 − 55°)) 格；≤ 55° 的仍为 0.6。两类分开给出次数和数值。
     - **r8 修订（用户 11-18 授权）**：前一过渡未结束就开始的新过渡并入同一事件（类型按最初的源 → 最终的目标）；这样的链式事件，上限取其中每段过渡按自身类型的上限之和（起步段用上一行的连续式）。
     - **r8 修订**：过渡按时限结束（超时）的次数为 0。
   - 各片段组的脚滑 p95 ≤ 0.03 只量稳态帧（见 3.7）。
     - **r8 修订（用户 11-18 授权）**：循环片段稳态帧中，腿的世界偏航每 tick 变化 > 10° 的（跑动中转向）从各片段组移出单列，按兵种给出，脚滑 p95 ≤ 0.3 格/tick；其余稳态帧仍 ≤ 0.03。
   - 新加的 SIGNAL、THROW、PRONE 段各至少有一次切换计入跳变统计。
   - 跑步、PEEK 横移、移动中换弹、蹲行四组每组 ≥ 200 帧；这几组不得以样本不足为由不判。PEEK 横移按 strafel + strafer 合并计（S5）。
   - RIG=1 的跑次里，兵种在场景开始后 10 s 内就绪，且新画法的帧数 > 0；否则不过。
   - 每个兵种一张表。
5. **逐帧指标（battle2，新做法一局，敌我全部兵）**：
   - 同样四项，按兵种和下身片段分组给出。
   - 脚滑 p95 ≤ 0.03；跳变 ≤ 32°/tick。
   - 夹角只记录（用服务端日志里这个兵的目标）。
   - **跳变**超限的帧只能属于 3.7 节列出的排除类别；其余原因的跳变超限，有一帧就不过。脚滑按组 p95 判，被推挤等帧照实计入；下身过渡（起步、收步、步态切换、其他）与原地转向按第 4 条的单列口径判。
   - 兵种就绪之后，新旧画法之间的切换次数为 0。
6. **渲染耗时**（`rigperf`，同一个 jar 跑 RIG=0 和 RIG=1）：
   - 实测核对全部兵都在 LOD 第 0 档；
   - 新做法的中位数和 p99 都 ≤ 现版本 × 1.3；
   - 绝对值只记录。
7. **回归**：
   - 现有离线测试全过，旧变异体全杀（第 2 条写明的取代和锚文本更新除外）；
   - 舰队方法、4A-S 的 soldier 方法和基线逐字相同（脚本比对）；
   - `RIG=0` 时，源码层面走旧代码分支（脚本比对渲染器里开关判断之外的部分，构造器的预解析判断单独列出）；
   - ANIM-P 的 `animPeek` 段仍然全过。
8. **样片**：
   - 5 个兵种，各取脚本场景 4–6 s，新旧左右并排，中文字幕标兵种和动作；
   - 加 battle2 新画法 20 s；
   - 一个文件，≤ 8 MB。
   - ANIM 卡第 9 段补上步枪兵的结果，引用本卡的数值。
9. **游戏内检查项**（交整合卡清单）：
   - 刷兵后，5 个兵种都是新骨架；
   - 喊"接敌"时左手举起，扔烟时左手投掷，卧倒时贴地；
   - 进入世界后第一次看到每个兵种时，没有新旧画法的闪烁；按 F3+T 重载资源后也不闪（台架在 F3+T 之后打出各兵种的就绪日志作证，S2）；
   - `-Dradaraddon.soldier.rig=false`（只认 false）时恢复旧画法。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号；合并树哈希
- [ ] 编译：台架编译（容器无 Gradle），整包由整合会话编
- [ ] 离线测试、变异体通过数
- [ ] 新测试在基线上失败（贴输出）
- [ ] 舰队方法逐字未变（贴比对输出）
- [ ] 协议、存档键、注册 ID、实体数据：未改
- [ ] 顶层类；无吞异常；客户端状态挂在实体上；静态的"兵种就绪"表在资源重载时清空
- [ ] 与整合线冲突文件（`git merge-tree`）
- [ ] 万向锁修复已写进 `工作经验/lessons/`

## 6 结果（执行者填）

## 7 风险与未知
- **占位动作**：默认开启后，玩家看到的是占位关键帧，观感上限要靠 4F 美术。
- **4F 交付后的切换路径**（已请整合会话据此改 4F 卡二期）：
  - 4F 文件经 `build_soldier_rig.py` 转换：节点树和枢轴必须与 hold 一致；
  - 片段的静止值改基为"片段静止值 + 关键帧 − hold 静止值"（绘制时是"静止值 + 关键帧"，`SamNode.java:174`）；
  - 额外的网格（例如抓握的手）并进 hold，在其他片段里用缩放 0 隐藏；
  - 友方贴图要给新画法另开贴图入口，因为现在贴图按模型 id 取（`SamModels.java:88`）。
- **扭转引起的穿模**：维尔巴、火箭筒扛的发射筒，在扭转 ±60° 时可能穿模。样片里要看；如果穿模，就降低这两个兵种的扭转上限，记进结果。
- **跑动中转向滑脚**（r8）：AI 沿路径急转时触地脚绕身体转、并侧滑，p95 约 0.2 格/tick；消除要以触地脚为轴转身（IK），与下身过渡的 IK 钉脚同卡另做。
- **下身过渡滑脚**：选了改指标（P2 方案 A），下身过渡里触地脚会被拖（模拟：起步 0.25–0.51、收步 0.16–0.42、步态切换 0.37–0.81 格），画面上是"起步、停步、急转时脚蹭一下"。步态切换最明显，但只在行进中突然改向时出现（探身的出去和缩回都从静止开始，属于起步）。要彻底消除得用 IK 钉脚（方案 B），另开卡，可与 4F 美术一起做。
- **跳变余量小**：举枪过渡按矩阵夹角实算，lmg 30.2°/tick，verba、rpg 约 28°/tick，离 32 很近。
- **run 蹬离时膝盖甩**（S3）：现片段蹬离时小腿约 125°/tick，已在 3.1 要求生成器加大骨盆下沉并加循环片段角速度检查；改后跑姿会略低。
- **站跪记忆只在渲染时更新**（S2，接受）：屏幕外发生的姿态变化会漏掉，兵进入视野的那一刻站跪可能错一次，随后的姿态变化即纠正。
- **`rig=false` 的局限**：合入 ANIM-P 后，`rig=false` 下步枪兵会"枪没举起就开枪"（预举枪靠新画法表现）。这个开关只当调试或应急用。
- **合并依赖**：合并构建依赖 ANIM-P 的提交。那边改了，就要重做合并。
- **耗时口径**：llvmpipe 下的耗时只作新旧相对比较。
- **预解析量**：开关开时，旧模型只预先解析 hold；但旧路径的前置代码每帧对当前姿态调 `ready(target)`，旧模型仍会在第一次用到时解析，总量和现在差不多（约 21 MB）。新模型约 4.3 MB。要省这部分，得改旧路径的前置代码，本卡不做。

## 7b 实现中发现、申请改卡（r8，第二稿：按 r8 审查 M1–M7 改，待复核；放宽项待用户授权）
第一稿（battle2 两处超限、三项申请）经审查"有条件"，必改 M1–M7、建议 S1–S5，下面逐项落实。数字出自 `feat/soldier-anim` 的工作树脚本输出（`rig_metrics.py`、`rig_sim.py`），最终跑次的数字填进第 6 段。

**A. 设计改动（不放宽验收，写进 3.9，请审查者核对）**
1. 层过渡逐节点限幅（第一稿第 2 项，审查接受设计；M3 对齐）：见 3.9 第 4 条。代码与卡一致：`SLEW_TICKS = 10`，MOUNT / OUT_QUAD 按 32；四元数 slerp、写回 Z-Y-X、二分兜底、最坏保留上一帧；超时次数记进帧日志（R 段 `timeouts`），验收加"超时 0 次"。测试补了链式过渡（目标在跑）、三轴大角、近万向锁 89°。
2. 腿的偏航保持在世界里（第一稿第 3 项，审查接受；按 M2 末条写回 3.9 第 1 条）。
3. **新发现：腿转按画出的片段定**（3.9 第 2 条）。逐帧拆 battle2 的跑动滑脚：姿态 WALK / RUSH 画 run，但步态类别的滞回（横移进入 > 55°、退出 < 35°）还停在"横移"，腿按横移转（相对运动方向偏约 90°），相位也按横移推进。稳态 run 组触地脚每 tick 滑 0.26 格。改为按画出的下身片段定（横移片段按横移，其余按前进）。battle2 稳态 run 组最大值 0.35 → 0.06。
4. **新做法：循环片段作源的下身过渡，源片段继续播放**（3.9 第 3 条，代替 S2 之外的改法；M4 表里 run→walklow 越过 0.9 的根因）。原做法源是冻结的上一帧，身体还在走，触地脚随身体被拖，滑移约等于过渡期间身体的位移。改后源片段按身体的实际移动继续推进相位，两片段的触地脚各自不动。
   - 限幅的参照改为"两片段都按本帧权重混合"（`SoldierRig.liveRef`）：两片段自身的转动不算附加，只算权重变化带来的部分；模拟与 `rig_metrics.py` 同口径重建（R 段加 `fromClip fromTick lowerW`）。
   - 链式过渡（前一过渡未完又起新过渡）的源仍是冻结帧（两个片段在下面，无法续播）。
   - 模拟（rifle，全部片段对，最短时长表 16 条不变）：

     | 类别 | 冻结源（r7） | 续播源（r8） | 上限 |
     |---|---|---|---|
     | 起步 | 0.410 | 0.410 | 0.6 |
     | 收步 | 0.417 | 0.417 | 0.5 |
     | 步态切换 | 0.601 | 0.479 | 0.9 |
     | 其他 | 0.081 | 0.081 | 0.2 |

     切换的相位偏移按续播重搜（每类 16 档）：前进 ↔ 前进 0（0.18），前进 ↔ 横移 0.625（0.48），左右换向 0.3125（0.38）。
5. 扭转按 30°/tick 追目标（S3）；首帧或隔帧（dt < 0）直接结束过渡（S4）。
6. 模拟同步（M4）：限幅、续播源、链式过渡（静止 → 循环 B 过 0.5/1/1.5 tick → 循环 C）都进了 `rig_sim.py`；速度用实测：run 0.19（battle2 稳态中位）与 0.23（p99），横移 0.16 与 0.32（p95），walklow 0.15；身体速度按原版惯性（每 tick 保留 0.546）收敛，步态切换另加"AI 切换后仍按源速度走 2.5 tick"（battle2 实测）。结果：最大附加 29.9（链式 30.0），超时 0。

**B. 指标口径修正（M2、M3、M5、M6）**
1. 跑动中转向的门槛 3°/tick → 10°/tick；≤ 10 的帧留在原组。按兵种分组。
2. 跳变窗口包含过渡结束后的那一帧；该帧的滑移也计入所属事件。
3. 链式过渡并成一个事件，类型按"最初的源 → 最终的目标"判（M5）。
4. 统计数字以脚本输出为准（M6 指出的 162/51 是旧口径；新数字在第 6 段）。

**C. 申请放宽验收（M1：须用户明确授权，记在卡头；第 4 段原文不删，另加下面的"r8 修订"行）**
1. 跑动中转向单列：
   - 拟加行："r8 修订：循环片段稳态帧中，腿的世界偏航每 tick 变化 > 10° 的（跑动中转向）从各片段组移出单列，按兵种给出，脚滑 p95 ≤ 0.3 格/tick。"
   - 来源（M2 更正）：滑移 ≈ r·ω + v·|sinθ|，r 为触地脚到转轴的距离（实测 ≤ 0.35 格），ω 为腿偏航变化率（≤ 30°/tick，约 0.18 格），θ 为运动方向与腿朝向之差（腿以 30°/tick 追运动方向，急转时落后，侧滑 p95 约 0.20）。合计约 0.38，与实测最大 0.35–0.40 吻合；p95 实测 0.20–0.25，取 0.3。
   - 要消除得以触地脚为轴转身（IK 钉脚或骨盆平移），另开卡（带上本项数字：跑动转向帧 p95 0.20–0.25、最大 0.35–0.40）；报整合会话列入后续。
2. 起步按腿转连续给上限（M6 第二种写法）：
   - 拟加行："r8 修订：起步事件过渡期间腿的世界偏航累计转动 > 55° 的，上限为 min(0.9, 0.6 + 0.35·rad(腿转 − 55°)) 格；≤ 55° 的仍为 0.6。两类分开给出次数和数值。"
   - 0.35 与第 1 项的半径一致（腿多转的弧度 × 触地脚半径）。
3. 链式事件的上限：
   - 拟加行："r8 修订：前一过渡未结束就开始的新过渡并入同一事件（类型按最初的源 → 最终的目标）；这样的链式事件，上限取其中每段过渡按自身类型的上限之和（起步段用上面的连续式）。"
   - 原因：链式事件是 AI 在 1–3 tick 内连改姿态（如 crouch → strafe → run、walklow → stand → walklow），每段各有一次过渡；并成一个事件后若仍按单段上限判，等于把 2–5 次过渡压在一次的额度里。battle2 中单段事件已全部在原上限内（见 A4）。
4. 新增验收："r8 修订：过渡按时限结束（超时）次数为 0。"（M3 要求，非放宽。）

**D. 未采纳 / 留作后续**
- S1（跑动时腿追运动方向更快）：跑动转向的侧滑项会小一些，但腿转 > 30°/tick 时触地脚绕轴的公转项变大，两项此消彼长，留给 IK 卡一起做。
- S5（计划层把 1 tick 内的 crouch → strafe → run 并成一次起步）：限幅与续播源之后，链式事件已在 C3 口径内，不改计划层。

## 8 审查结论（审查者填）
- **审卡 r1（Opus 5.5 子会话，最高强度，11-18）：有条件通过**，必改 M1–M10：
  - M1 事实更正（frames.py 不算世界坐标、发射器不进 PEEK、资源估算、行号、冲突文件为 4 个）；
  - M2 SIGNAL/THROW 的上身时钟、`aims`、站跪记忆、探身推断、投掷出手时机；
  - M3 解析时的回退，改为按兵种全有或全无；
  - M4 万向锁的欧拉角分解；
  - M5 片段只带本层轨道，资源总量口径；
  - M6 被取代的旧断言和变异体锚；
  - M7 放倒量的来源、变换顺序、扭转乘 (1 − f)、测试落在纯方法上；
  - M8 指标定义（旧画法的正向运动学、分组 p95、独立的相位指标、实际画出的帧、排除类别、矩阵夹角、死亡帧）；
  - M9 台架段落、友方兵、耗时公平；
  - M10 4F 切换路径。
  - 建议 S1–S9 全部采纳。
  - 疑问已转整合会话：默认开启是否授权、4F 二期、PEEK 中的 SIGNAL；代码审查范围写进卡头。
  - r2 已全部改入。
- **核对 r2（同一子会话）：有条件通过**。必改 N1–N5：
  - N1 基线过期（d4491a7df 的腿转），执行顺序、指标用读回的帧数组；
  - N2 `upperPick` 加 age；SIGNAL 映射也传给 `lowerPeek`；
  - N3 进入 signal/throw 的跳变超限：signal 前 4 tick 停在 SHOULDERED，`--check` 加入场模拟；
  - N4 预解析被 `FleetModels.reset()` 清掉：排到重载之后，就绪检查每帧调 `ready`，验收加 F3+T；
  - N5 样本量（重复段到 ≥ 200 帧）、兵种不就绪判不过、"一帧不过"只管跳变、原地转向单列。
  - 建议 S1–S9 全部采纳（S2 记入风险；S4 定为 A→A 沿用站跪）。r3 已改入。
- **核对 r3（同一子会话）：有条件通过**。必改 P1 层过渡 4 tick 与 32°/tick 冲突（stand↔crouch 39°/tick 等），改为按姿势差定时长、全片段对模拟；P2 收步与原地转向的脚滑口径，选方案 A（单列两类、几何上限）。建议 S1–S6 全部采纳。r4 已改入。
- **核对 r4（同一子会话）：有条件通过**。必改：
  - Q1 跳变量原始角速度，循环片段自身就超限 → 改量过渡附加角速度（参照帧），R 段补片段 tick；
  - Q2 lmg 举枪曲线 30.2 → MOUNT/OUT_QUAD 按 32 判；最短时长表（纯方法，Python 同表）；
  - Q3 收步上限偏低、起步未单列 → 下身过渡按事件累计（起步 0.45、收步 0.5、步态切换 0.45），各组只量稳态。
  - 建议 S1–S4 采纳（基线 c5c045281；过期文字；run 膝盖与循环片段角速度检查；风险数值）。r5 已改入。

- **核对 r5（同一子会话）：有条件通过**。必改 R1（基线换后的行号、放倒时腿转回零、turnLegs 前提检查按 has 表遍历）；R2（步态切换上限无模拟支撑、起步含腿转、"其他"无上限、累计算法、验收 5 措辞）→ 上限按模拟加约 10% 写死（起步 0.6、收步 0.5、步态切换 0.9、其他 0.2），两脚分别累计取大。建议 S1（signal 进入过渡封顶 6 tick，举手至少保持 4 tick）、S2（真正的约束是 1/32 周期 ≤ 15°；抬脚从零速起步）采纳。r6 已改入。
- **核对 r6（同一子会话）：有条件通过，改完即可开工，不必再送审**。必改 T1：下身过渡"触地帧"按 3.7 的定义写死（较低那只脚、离地 ≤ 0.05；每只脚只累加它作为触地脚的帧，取较大），按此口径重算四类都在上限内。建议 S1（腿转目标抽纯方法）、S2（`--check` 加下身过渡事件模拟）采纳。r7 已改入，审卡通过。
- **审 r8 申请第一稿（新 Opus 5.5 子会话，最高强度）：有条件**。第 1 项（跑动转向单列）有条件接受、第 2 项（层过渡限幅）设计接受、第 4 项（起步分两类）有条件接受、第 3 项（实现修正）接受。必改 M1 放宽须用户授权并加"r8 修订"行；M2 成因更正、门槛 10°/tick、按兵种；M3 代码与卡对齐（时限 10、slerp 兜底、超时计数、窗口含结束后一帧、链式与万向锁测试）；M4 模拟同步限幅与链式、实测速度口径、步态切换越过 0.9；M5 链式并事件；M6 起步上限依据（连续式）、半径统一、数字以脚本为准；M7 用最终 jar 重跑。建议 S1–S5。第二稿已改入（3.9、7b），待复核。
