# SOLDIER-ANIM-P 探身节奏（出掩体 → 瞄准 → 开枪 → 缩回）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**待审卡**（r1）
- 来源：用户 11-18 看 ANIM 结构样片（`feat/soldier-anim@8c1b314fb`）后的反馈，整合会话转达，原话："感觉还是比较蠢 重点在出掩体瞄准开枪这一段 慢吞吞"。整合会话结论：骨架、IK、上下身分层没被否定，问题集中在"出掩体 → 瞄准 → 开枪 → 缩回"这一段。要求：先量现状；按真实步兵节奏定目标（出掩体到首发约 0.3–0.6 s、两三发短点射后立即缩回、缩回比出去快、左右/高低交替）；动作手感（上身先动、举枪过冲回稳、后坐、缩回枪口上抬、非线性加速度）；行为层去掉串行等待；新样片要左右对比、慢放、逐帧指标。
- 不在本卡：4B3 的掩体纪律（射击位、占位等，已实现待审）；ANIM 第二阶段其余兵种；手雷卡。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`；能起 `tools/ai/soldier/realgame/` 台架并录像。
- 审查：Claude Opus 5.5 子会话，审卡最高强度，代码审查高强度。
- 基线与分支：
  - 行为部分（服务端）：`feat/soldier-3`，在 4B3 代码审查通过之后的 HEAD 上做（4B3 也改 `SoldierBrain`、`SoldierBrainGoal`，先后串行，不并行改）；
  - 画面部分（客户端）：`feat/soldier-anim`（`8c1b314fb` 之后），样片开关 `-Dradaraddon.soldier.animSample` 之下；
  - 样片要同时用到两部分：台架把两个分支的改动合在一个临时 worktree 里编 jar（不推送这个合并），见 3.5。
- 部署：本卡不部署；样片先给整合会话，用户认可后才全量。
- 相关技术卡：[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（容器实跑、台架）。技术卡索引搜"探身 / peek / 举枪 / raise"：已查，无。
- 文件范围：`campaign/soldier/*`（`SoldierBrain`、`SoldierDuel`、`SoldierGun`、`SoldierBrainGoal`、`SoldierPose`）、`campaign/soldier/client/*` 与 `SoldierRig*`（anim 分支）、`tools/ai/soldier-tests/`、`tools/ai/test_soldier_rules.py`、`tools/ai/soldier/realgame/`、`tools/ai/build_soldier_rig.py`（只在需要新片段键帧时）。
- 不许碰：Registry ID、NBT、SavedData、主通道、mixin；命中精度（`SoldierShot` 散布）、伤害表、射程；机枪手的持续压制（LMG 不走"点射即回"，见 3.2）。

## 1 目标与玩家可见结果
- 兵从墙角探身是一个爆发动作：上身先侧倾、枪同时举起，0.3–0.6 s 内打出第一发，打 2–3 发短点射，马上缩回；缩回比出去更快；墙后停一下（不是马上又出），下次换另一侧出。
- 举枪有过冲再回稳；开火有肩部后坐；缩回时枪口上抬收向胸前。整体是"快进、快出、停顿稍长"的节奏，不是匀速插值。
- 机枪手不变（压制要持续火力）；精确射手打 1 发即回。

## 2 已证事实（`feat/soldier-3@acaa34067` 与 `feat/soldier-anim@8c1b314fb`）
### 2.1 样片脚本（用户看到的那一段，`anim-wt` 的 `SoldierGameTest.java.txt:295-305`）
- 驱动脚本写死的时间线（tick，20 tick = 1 s）：k=70 设 AIM；74–125 横移（51 tick，2.55 s，`strafe` 速度 1.0）；130/138/146 三发（间隔 8 tick）；155–195 缩回（40 tick，2 s）。
- 即：开始探身到首发 60 tick（3.0 s）；暴露约 125 tick（6.25 s）；缩回 40 tick。和生产环境 AI 无关，是脚本本身慢。
### 2.2 生产环境 AI（服务端，代码推算，3.6 的探身追踪日志实测后填 6 段）
- **举枪**：`SoldierGun.tick` 只在 ENGAGE/ANGLE/PEEK 累加 `raised`，其他状态清零（`SoldierGun.java:24`）；`shouldered()` 要 `raised ≥ SoldierKind.RAISE = 24`（`SoldierKind.java:46`）。从 RETURN、HOLD、COVER 进 PEEK 时要 24 tick（1.2 s）才能开第一枪。只有 ANGLE 直接转 PEEK 时已经抵肩。
- **PEEK 里不开枪**：开火只在 ENGAGE 和 ANGLE 的压制里（`SoldierBrain.java:110-133`）。PEEK 中看到目标后，`choose()` 的 `s.target` 分支返回 ENGAGE（`:169-181`），之后一直 ENGAGE，直到丢失目标 `AIM_HOLD` 后才回 ANGLE。也就是**看见了就一直站在外面打，不缩回**。
- **看见要等下一次"看"**：目标只在 `look()` 时更新（`SoldierBrainGoal`，节奏 `SoldierPathBudget.look`：离玩家近 5、中 10、远 20 tick，`SoldierPathBudget.java:95-97`）。探身到位后平均还要等半个节奏（远处平均 10 tick）。
- **反应时间**：新目标首发前 `react = REACT_PREAIM 4`（已抵肩）或 `REACT 8`（`SoldierDuel.java:20`、`SoldierBrain.java:76`）。
- **反横移**：`mayFire` 要求停稳 `STOP_TICKS = 2`（`SoldierDuel.java:22`）；ENGAGE 是 `GO_NONE`，导航停下后还要减速。
- **移动**：PEEK/RETURN 走导航 `moveTo`（`SoldierBrainGoal.move`），先要拿到每 tick 的寻路配额 `SoldierPathBudget.take`，拿不到就这一 tick 不动；速度 RUN 1.25。SHOULDER 横移 1.3 格（`SHOULDER_OFF`），WIDE 4 格加前出 1.5 格。
- **转身**：`face()` 每 tick 最多 20°（`SoldierBrainGoal.face`）。
- **姿态**：`SoldierPose.settle` 的 `DWELL = 6`；旧渲染的举枪动画 `RAISE_END = 24` tick（`SoldierPose.java:21,89`）。
- **探身之间**：`PEEK_REST = 80` tick；SHOULDER 之后下一次必是 WIDE（`SoldierDuel.choose`），不是换边。
- 推算：SHOULDER 探身（从 RETURN/HOLD 出）到首发约 24–30 tick（1.2–1.5 s），由举枪 24 tick 决定；从 ANGLE 出约 1（配额）+ 6–8（横移）+ 0–20（等"看"）+ 4（反应）+ 2（停稳）≈ 13–35 tick。打完不缩回。
### 2.3 参考（只用于定目标量级）
- 美军个人运动技术的跃进：一次不超过 3–5 s，"I'm up, he sees me, I'm down"（[陆军任务标准](https://www.armystudyguide.com/content/SMCT_CTT_Tasks/Skill_Level_1/0713260502-sl1-move-under.shtml)）。
- 卡宾枪 ready-up drill：从低姿持枪听到信号后举枪、7 码命中一发，标准 1.0 s，熟练 0.7–0.8 s（含约 0.25–0.5 s 的信号反应）；一位教官给的举枪本身约 0.25 s（[rifleconfigurator](https://www.rifleconfigurator.com/drills/ready-up-drill)、[loadoutroom](https://loadoutroom.com/are-you-faster-from-your-holster-or-the-low-ready/)）。探身是自己发起的，没有信号反应，所以举枪与侧移并行时首发可以到 0.4–0.6 s。
- 室内"切派"资料强调枪口不要越过墙角太多（防夺枪），这是近距离室内的做法；本模组的交火是 10–40 格，按用户要求"枪口先于身体出现在墙角外"。
- 用户另给的电影参考（《Солнцепёк》制作方的俄乌战争片，用户称《地狱尖兵》）没有可量的帧，数值不从它取。

## 3 设计（定死）
### 3.1 时间目标（tick，20 tick = 1 s）
| 段 | 目标 | 说明 |
|---|---|---|
| 举枪（低姿 → 抵肩） | `MOUNT = 5` | 与侧移并行，不再是 24 |
| 侧移到位（SHOULDER，探身格 1 格） | ≤ 6 | 直接移动，不寻路 |
| 探身开始 → 首发 | ≤ 12（中位数 ≤ 10） | 已知方位的预瞄 |
| 点射 | 步枪 2–3 发（间隔 2）；精确射手 1 发 | |
| 末发 → 开始缩回 | ≤ 2 | |
| 缩回到原格 | ≤ 5，且 < 侧移用时 | 缩回更快 |
| 墙后停顿 | 20–40（随机） | "慢一点的停顿" |
| 一次探身总暴露 | ≤ 24 | 从离开掩体格到回到掩体格 |
### 3.2 行为（服务端，`feat/soldier-3`）
1. **低姿持枪**：`SoldierGun` 加 `lowReady` 状态。兵在掩体里且有已知方位（ANGLE、RETURN、PEEK 之间的停顿、4B3 的守望 HOLD）时 `raised` 不清零，而是保持在 `RAISE − MOUNT`；进入 PEEK/ENGAGE 后再累加 `MOUNT` tick 就抵肩。换弹仍清零。纯类，`tick(aiming, lowReady)`。
2. **PEEK 内开火（点射即回）**：步枪手、精确射手在 PEEK 中看到目标就在 PEEK 里开火，不转 ENGAGE。条件与 ENGAGE 相同（反应时间、`shotRay`、友军在线、`gun.ready()`），反横移改为"到位或已停稳"：`s.atPeek || mayFire(stoppedTicks)`。打满 `PEEK_BURST`（步枪 2–3 随机，精确射手 1）或目标消失 `PEEK_LOST = 4` tick 后转 RETURN。机枪手、发射器不变（照旧 ENGAGE）。
   - 在 PEEK 中被打（`hurt`）照样优先找掩体（现有规则顺序不变）。
   - 不在掩体里的普通交火（ENGAGE）不变。
3. **探身时每 tick 看一次**：PEEK 期间 `look()` 每 tick 运行（仍走射线配额 `SoldierPathBudget.ray`，拿不到就下一 tick）。只对正在 PEEK 的兵，开销有限；cost 日志计入。
4. **反应时间**：PEEK 中对已知方位的新目标用 `REACT_PREAIM = 4`（已有常数，0.2 s），因为举枪与侧移并行，到位时通常已抵肩。
5. **直接移动**：PEEK 和 RETURN 不用导航寻路，用 `MoveControl.setWantedPosition` 直走（距离 ≤ 4.5 格、同一层、目标格 `standable`，否则退回导航）。速度：PEEK 1.5、RETURN 1.7（比出去快）。进入 PEEK 先 `getNavigation().stop()`。不占寻路配额。
6. **转身**：PEEK 与 RETURN 中 `face()` 每 tick 最多 45°；ANGLE 中已朝向已知方位。
7. **换边与停顿**：记住上次探身的边（`peekSide`）。下次优先另一边（4B3 射击位有两侧探身格时取另一侧；`peekPoint` 的 `side` 取反）；只有一边可出时，下一次在停顿后同一边出，但停顿取上限一侧（30–40）。`PEEK_REST` 改为随机 20–40（原 80）。SHOULDER 之后必 WIDE 的规则保留给 WIDE 可用的情形（看得到的地方），不改 `SoldierDuel.choose`。
8. **高低交替**：服务端射线高度不变（4B3 风险已列：CROUCH 只是姿态）。所以"蹲姿探身"只做画面：同一边连续第二次探身时，客户端用跪姿瞄准（ANIM 的 crouch + aim 映射）。不改碰撞箱和射线。
9. **守望探身**（4B3）用同一套直接移动和速度。
### 3.3 画面（客户端，`feat/soldier-anim`，样片开关下）
1. **上身先动**：PEEK 开始的前 3 tick，spine 向探身方向侧倾到 12°（Rz），腿的横移片段晚 1 tick 开始；到位后侧倾回到 4°。
2. **举枪曲线**：上身层从 low_ready 到 aim 的混合用 easeOutBack（过冲 8%，`MOUNT` 内到峰值，再 2 tick 回稳），不用线性。
3. **后坐**：每发 kick 作用在 spine、torso，另加右臂（持枪臂）后移；头跟随 torso（贴腮），不单独回弹。kick 衰减 3 tick。
4. **缩回**：RETURN 开始 3 tick 内枪口上抬 35°（aim 俯仰叠加），同时上身侧倾回正；比出去快。
5. **曲线**：新纯方法 `SoldierRig.ease(kind, t)`（OUT_BACK、IN_QUAD、OUT_QUAD），混合权重都过它。
6. **跪姿探身**：3.2 第 8 条的情形用 crouch + aim。
### 3.4 不改的
- 4A-S 旧渲染路径（开关关时）的 `RAISE_END` 不改；`SoldierKind.RAISE` 对 ENGAGE 从零举枪的情形不变（低姿持枪只在 3.2-1 的状态下生效）。
### 3.5 台架与样片
- **探身追踪日志**（调试开关下）：`[Soldier] peek <id> start side <s> type <t>`、`peek <id> seen +<tick>`、`peek <id> shot +<tick>`、`peek <id> back +<tick>`、`peek <id> home +<tick> exposed <tick>`（暴露 = 离开掩体格到回到掩体格的 tick）。
- **新场景 `peek`**：一名步枪手在墙端掩体格（4B3 battle2 的 z=−9 墙端），目标是一名站在空地、不动不还击的对方士兵（去掉其 goal），22 格外。先让步枪手看见目标一次再让目标退到墙后视线外 5 s（产生已知方位），然后目标回到原位。持续 60 s，期间步枪手会多次探身。
- **对比**：同一场景跑"修改前"（两分支当前 HEAD 合并）和"修改后"，各录 60 s。剪成左右并排 1 段（≥ 3 次探身），加一段 0.25 倍慢放（单次探身）。字幕标出 start / 首发 / back / home 的 tick。
- **逐帧指标**：从追踪日志算每次探身的首发用时、点射发数、缩回用时、暴露用时，给中位数和最大值；修改前后两组。
- 临时合并 worktree：`git worktree add <dir> feat/soldier-3`，再 `git merge --no-commit feat/soldier-anim`（冲突按"行为取 soldier-3、画面取 anim"解），只用来编台架 jar，不提交不推送。

## 4 验收（不许删改）
1. **离线大脑**（`SoldierChecks` 新段 `peek`）：
   - 从 RETURN/HOLD-守望进入 PEEK、目标在第 k tick 出现时，首发 tick ≤ max(MOUNT, k + REACT_PREAIM)；对照：修改前的 24。
   - PEEK 中打满 `PEEK_BURST` 后转 RETURN；目标消失 `PEEK_LOST` 后转 RETURN；机枪手看到目标仍转 ENGAGE。
   - `lowReady` 下 `raised` 保持在 `RAISE − MOUNT`；换弹清零。
   - `PEEK_REST` 在 20–40；换边：两侧可出时连续两次同侧的比例为 0。
   - 变异体："PEEK 不开火（转 ENGAGE）"、"低姿持枪清零"、"缩回不触发"、"不换边" 要被杀。
2. **纯方法**：`SoldierRig.ease` 端点（0→0、1→1）、OUT_BACK 有过冲且峰值 1.06–1.10、单调性；变异体被杀。
3. **真机（`peek` 场景，修改后，≥ 8 次探身）**：首发中位数 ≤ 10 tick、最大 ≤ 14；缩回中位数 ≤ 5 且小于侧移中位数；暴露中位数 ≤ 24；点射 2–3 发（步枪）。修改前的同组数值照实列出。
4. **回归**：现有离线测试全过、变异体全杀；4B3 battle2 批量（修改后）各指标不劣于 4B3 结果 × 1.1（冷却损失、开阔地兵秒、cost）——"掩护下交火占比"应上升，照实列出。
5. **样片**：左右对比 1 段 + 慢放 1 段，≤ 8 MB，中文字幕；逐帧指标表随样片给整合会话。
6. **画面检查**（截帧，人工 + 数值）：举枪过冲帧存在（枪口俯仰或手位置的峰值超过终值 5–12%）；缩回前 3 tick 枪口上抬 ≥ 25°；探身前 3 tick 有 spine 侧倾。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号（两个分支各列）：
- [ ] 编译：soldier 包单独编译 0 错误，台架编译通过
- [ ] 测试和变异体：通过数
- [ ] 新测试在修改前失败（贴输出）
- [ ] 无吞异常；无新 NBT、协议、注册 ID
- [ ] 顶层类；只读已加载区块
- [ ] 与整合线冲突文件

## 6 结果（执行者填）

## 7 风险与未知
- **难度上升**：敌兵探身后更快开第一枪（玩家也会更快挨打）。精度、伤害不变，但暴露时间也短了，玩家更难还击。需要用户在游戏内确认手感；必要时只对"打玩家"保留较长反应时间（另开卡，不在本卡）。
- **直接移动穿模/卡墙**：`setWantedPosition` 不绕障碍；限定 ≤ 4.5 格、同层、目标格可站，失败退回导航。WIDE（4 格加前出）可能被小障碍挡住，台架里观察。
- **每 tick 看**：PEEK 兵多时射线配额吃紧，拿不到配额会推迟，cost 日志监控。
- **样片合并 worktree**：两分支都改 `SoldierBrainGoal`（anim 分支只改渲染挂钩，预计无冲突），冲突时记录。
- **蹲姿探身只是画面**：射线仍从站姿眼高出发（与 4B3 风险同一条）。

## 8 审查结论（审查者填）
