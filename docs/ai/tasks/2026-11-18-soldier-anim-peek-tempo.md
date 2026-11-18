# SOLDIER-ANIM-P 探身节奏（出掩体 → 瞄准 → 开枪 → 缩回）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**代码审查通过**（r3，11-18）。审卡 r4 通过；代码审查 r1、r2 不通过，修改后 r3 通过。合线：与 ANIM 新画法同一次整合构建（见 SOLDIER-ANIM2：默认开启与 anim 分支全量代码审查在那张卡里）
- 来源：用户 11-18 看 ANIM 结构样片（`feat/soldier-anim@8c1b314fb`）后的反馈，整合会话转达，原话："感觉还是比较蠢 重点在出掩体瞄准开枪这一段 慢吞吞"。整合会话结论：骨架、IK、上下身分层没被否定，问题集中在"出掩体 → 瞄准 → 开枪 → 缩回"这一段。要求：先量现状；按真实步兵节奏定目标（出掩体到首发约 0.3–0.6 s、两三发短点射后立即缩回、缩回比出去快、左右/高低交替）；动作手感（上身先动、举枪过冲回稳、后坐、缩回枪口上抬、非线性加速度）；行为层去掉串行等待；新样片要左右对比、慢放、逐帧指标。
- 不在本卡：4B3 的掩体纪律（射击位、占位等）；ANIM 第二阶段其余兵种；手雷卡。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`；能起 `tools/ai/soldier/realgame/` 台架并录像。
- 审查：Claude Opus 5.5 子会话，审卡最高强度，代码审查高强度。
- 基线与分支（M1、M13）：
  - **基线**：`feat/soldier-3@80e941d28`（4B3 代码审查 r2 修复后，加 N1 的"按格判到位/回原位"修复）。4B3 若再有修改，开工前把基线改成 4B3 最终提交并重核第 2 段，否则不开工。
  - **行为部分**：新分支 `feat/soldier-peek`，从基线拉出。**不合进 `feat/soldier-3`**，直到用户认可样片；认可后与 ANIM 新画法一起全量（旧画法下服务端 5 tick 开火、旧举枪动画要 24 tick，会"枪没举起就开枪"，所以不能单独上线）。
  - **画面部分**：`feat/soldier-anim`。开工前先把它变基到基线提交上（三处台架/测试文件冲突在变基时取两边并集），然后在样片开关 `-Dradaraddon.soldier.animSample` 之下改。
  - **样片 jar**：临时 worktree 从 `feat/soldier-peek` 出发，`git merge --no-commit feat/soldier-anim`，只用来编台架 jar，不提交不推送。`SoldierChecks.java`、`SoldierGameTest.java.txt`、`test_soldier_rules.py` 若冲突取两边并集。
- 部署：本卡不部署；样片先给整合会话，用户认可后才全量（见上）。
- 相关技术卡：[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（容器实跑、台架）。技术卡索引搜"探身 / peek / 举枪 / raise / MoveControl"：已查，无。
- 文件范围：`campaign/soldier/*`（`SoldierBrain`、`SoldierDuel`、`SoldierGun`、`SoldierBrainGoal`、`SoldierFirePos`、`SoldierSquad`、`SoldierMob`、新 `SoldierMoveControl`）、`campaign/soldier/client/*` 与 `SoldierRig*`（anim 分支）、`tools/ai/build_soldier_rig.py`（新增 `high_ready` 上身片段）、`tools/ai/soldier-tests/`、`tools/ai/test_soldier_rules.py`、`tools/ai/soldier/realgame/`。
- 不许碰：Registry ID、NBT、SavedData、主通道、mixin、**实体同步数据 `DATA_*` 的定义与含义**；命中精度（`SoldierShot` 散布及其 `walking` 判据的含义，见 3.2-5）、伤害表、射程；机枪手的持续压制（LMG 不走"点射即回"）。

## 1 目标与玩家可见结果
- 兵从墙角探身是一个爆发动作：上身先侧倾、枪同时举起，0.3–0.6 s 内打出第一发，打 2–3 发短点射，马上缩回；缩回比出去更快；墙后蹲着停一下，下次换另一侧出（只有一侧时站姿、跪姿交替）。
- 举枪有过冲再回稳；开火时枪和双臂一起后坐；缩回时枪口上抬收向胸前。整体是"快进、快出、停顿稍长"的节奏。
- 只改步枪兵（敌我两边）；精确射手、机枪手、发射器的探身照旧。友方步枪兵用同一个大脑，同样变化（需用户知悉，见第 7 段）。

## 2 已证事实（基线 `80e941d28`；anim 分支 `8c1b314fb`。行号按基线）
### 2.1 样片（用户看到的那一段）
- 驱动脚本（`anim-wt` 的 `SoldierGameTest.java.txt:295-305`）的时间窗：k=70 设 AIM；74–125 发 strafe；130/138/146 三发；155–195 发反向 strafe。
- 实际动作（`anim-sample-new.log.txt`）：横移 k≈78→108（约 0.16 格/tick：`MoveControl.strafe` 的速度系数写死 0.25）；k108–155 站在外面不动；缩回约 30 tick；按视线算的暴露约 60 tick。
- 即开始探身到首发约 60 tick（3.0 s）。慢的主因是脚本本身，与生产 AI 无关。
### 2.2 生产环境 AI（服务端）
- **举枪**：`SoldierGun.tick` 只在 ENGAGE/ANGLE/PEEK 累加 `raised`，否则清零（`SoldierGun:25`）；抵肩要 `RAISE = 24`。
- **进入 PEEK 的来路**：`choose()` 里 ANGLE 的判定排在 PEEK 之前；RETURN 之后先进 ANGLE（最长 `ANGLE_MAX` 60 tick），ANGLE 里枪已抵肩。RETURN 不会直接接 PEEK（RETURN 最长 60，`PEEK_REST` 80）。从 **HOLD（守望）、COVER（4B3 暴露交火后到射击位）、HUNT** 进 PEEK 时 `raised` 从 0 起，首发至少 24 tick。
- **PEEK 里不开火**：开火只在 ENGAGE 和 ANGLE 的压制里。PEEK 中看到目标，`choose()` 的 `s.target` 分支返回 ENGAGE。目标在两次"看"之间由 `follow()` 保持（aim 一直有），`s.target` 持续为真。
- **打完不缩回**：丢目标 `AIM_HOLD` 20 后，兵回不了 ANGLE（ANGLE 要求在掩体里，探身格按定义没有掩护），落到 HUNT/MOVE/HOLD，人还站在外面。4B3 的"暴露交火"规则会把它带回射击位一次，之后要等 `COVER_REST` 200。WIDE 永远不转 RETURN（`SoldierBrain:195-196`）。
- **看的节奏**：目标只在 `look()` 时更新，节奏 `SoldierPathBudget.look`：离玩家 < 48 格 5 tick、< 96 格 10、更远 20。
- **反应时间**：发现新目标那一 tick 按 `gun.shouldered()` 取 `REACT_PREAIM 4` 或 `REACT 8`。
- **反横移**：`mayFire` 要求停稳 `STOP_TICKS 2`。
- **移动**：PEEK/RETURN 走导航 `moveTo`，先要每 tick 的寻路配额；速度 RUN 1.25。SHOULDER 横移 1.3 格（每次随机选边）；在 4B3 射击位上改用探身格（1 格，恒取离目标近的一侧，只对 SHOULDER）；WIDE 4 格加前出 1.5 格。
- **转身**：`face()` 每 tick 最多 20°；RETURN 不在 `face()` 的列表里。原版 `MoveControl` 在 goal 之后执行，MOVE_TO 会把 yRot 转向移动方向（每 tick 最多 90°）；`Mob.getMaxHeadYRot` 75，头被限在身体 ±75°。
- **到位判定**：`80e941d28` 起 `atPeek` / `atOrigin` 按"脚下格等于探身点/起点所在格"判（此前是 ≤ 0.8 / ≤ 1.0 格：射击位探身格离原格正好 1 格，缩回第一 tick 就算回来，兵留在外面；4B3 批量里 peek 采样 190 次、return 0 次）。导航到点即进入目标格（离格心 ≤ 0.45）。
- **探身类型**：任何一次看见目标都把上一次探身类型清成无（`lastPeek = NONE`），所以见敌后下一次按架点判断取类型；目标静止时约 70% 为 WIDE。
- **探身之间**：`PEEK_REST` 80，从离开 PEEK 算；SHOULDER 之后下一次必 WIDE（`SoldierDuel.choose`）。
- **4B3 已有**：守望探身（HOLD 中 `watchPeek` → SHOULDER，到探身格看过一次才回）；`watchCycle`（守望期间保持蹲姿）；射击位探身格只给 SHOULDER。
- **同步**：实体 `updateInterval(3)`，位置每 3 tick 同步一次（有 `hasImpulse` 时立即）；实体数据（`DATA_POSE`、`DATA_FIRE`）一变当 tick 就送出。
- **新画法举枪**：`SoldierRigRenderer` 的上身 aim 片段仍按 `SoldierPose.frame` 的 0–24 举枪段采样（`SoldierRigRenderer:63-65`），新画法举枪也要 24 tick。
- **混合**：`SoldierRig.blend` 在权重 ≥ 1 时直接取当前帧，渲染器在权重 ≥ 1 时丢掉快照；rig 没有俯仰通道（只用偏航）；枪挂在 torso 下，与双臂平级。
### 2.3 参考（只用于定目标量级）
- 美军个人运动技术的跃进：一次不超过 3–5 s，"I'm up, he sees me, I'm down"（[陆军任务标准](https://www.armystudyguide.com/content/SMCT_CTT_Tasks/Skill_Level_1/0713260502-sl1-move-under.shtml)）。
- 卡宾枪 ready-up drill：从低姿持枪听信号举枪、7 码命中一发，标准 1.0 s，熟练 0.7–0.8 s（含约 0.25–0.5 s 信号反应）；举枪本身约 0.25 s（[rifleconfigurator](https://www.rifleconfigurator.com/drills/ready-up-drill)、[loadoutroom](https://loadoutroom.com/are-you-faster-from-your-holster-or-the-low-ready/)）。探身是自己发起的，没有信号反应，举枪与侧移并行时首发可到 0.4–0.6 s。
- 室内"切派"资料强调枪口不要越过墙角太多（防夺枪），那是近距离室内做法；本模组交火 10–40 格，按用户要求"枪口先于身体出现在墙角外"。
- 用户另给的电影参考（《Солнцепёк》制作方的俄乌战争片，用户称《地狱尖兵》）没有可量的帧，数值不从它取。

## 3 设计（定死）
### 3.1 时间目标（tick，20 tick = 1 s）
| 段 | SHOULDER | WIDE |
|---|---|---|
| 举枪（进入 PEEK 起） | `MOUNT = 5` | 5 |
| 侧移到位（含第 1 tick 只写姿态） | 1 格约 5 tick（1.3 格约 7） | 4.27 格约 19 |
| 探身开始 → 首发 | ≤ 12 | ≤ 24 |
| 点射 | 2–3 发（间隔 2） | 同左 |
| 末发 → 开始缩回 | ≤ 2 | ≤ 2 |
| 缩回到原格 | 1 格约 3 tick，至少比侧移少 1 tick | 约 13 |
| 墙后停顿（回到原格起算） | 20–40；只有一侧时 30–40 | 30–40 |
| 一次探身总暴露 | ≤ 24 | ≤ 44 |
| 硬上限 `PEEK_MAX`（PEEK 状态最长） | 24 | 48 |
### 3.2 行为（服务端，`feat/soldier-peek`）
0. **兵种范围（N8）**：3.2 全部只对**步枪兵**生效（敌我两边；友方步枪兵同一大脑）。精确射手、机枪手、发射器的探身全部照旧（等它们的新画法再另开卡）。下文"步枪手"即此范围。
1. **举枪（M8）**：不加低姿持枪状态。进入 PEEK 时令 `raised = max(raised, RAISE − MOUNT)`；其余照旧（`tick(aiming)` 不改签名；换弹仍清零）。所以只有探身变快；守望中直接发现目标转 ENGAGE、ENGAGE 从零举枪都不变。
2. **一轮探身的状态（M2、M3、N1–N6、N9、N10）**：PEEK → RETURN → 原地等待（`WAIT`，新状态）→ PEEK……
   - **回到原位**（N1）：平移到点（≤ 0.05 格）且脚下格等于起始格；退回导航时按大脑的 `atOrigin`（同格）。
   - **等待 `WAIT`**：蹲姿（CROUCH）、`GO_NONE`，`face()` 朝已知方位。时长在回到原位那一刻抽取：两侧可出 20–40，只有一侧 30–40，上一次是 WIDE 时 30–40。等待中若仍在受伤记忆期（`HURT_MEMORY` 40），等待延到记忆结束，但等待总长 ≤ 60 tick；`WAIT` 中又挨新的一枪 → 退出循环，交给原规则（P1）。`WAIT` 加进 `SoldierBrain.NAMES`，台架 `st` 字段与 `beh_stats.py` 认它。到点、仍有已知方位（`lastSeen ≠ null`）、`lost < PEEK_WINDOW` 时直接进 PEEK。这条判定在 ANGLE 之前；ANGLE 只保留"ENGAGE 丢目标后"这一个入口。
   - **回到原位那一 tick 强制做一次"看"**（N3）；在这次"看"之前忽略 `follow()` 留下的旧目标。之后 `WAIT` 中只要看见目标（不论本轮挨没挨过打），就退出循环，按原规则 ENGAGE/COVER，并在退出时令 `raised = max(raised, RAISE − MOUNT)`（不退回 24 tick 举枪）。
   - **等待中照常算下一次探身**（N4）：`duel()` 在 `WAIT` 中照常计算类型、选边（3.2-6）、探身点和探身格占位；进入 PEEK 时锁定，PEEK/RETURN 中不再改。
   - **`choose()` 的顺序**（`s.target` 分支开头，N5）：
     - ⓪ 正在 PEEK 或 RETURN 且**本次 PEEK 开始之后**被直接命中 → RETURN（PEEK 中转 RETURN，RETURN 中留在 RETURN）；排在原有 hurt→COVER 之前；**不含 `WAIT`**（P1：`WAIT` 中看见目标一律退出循环）；
     - ① 正在 PEEK、未打满 `PEEK_BURST`、`peekT < PEEK_MAX` → PEEK（在 PEEK 里开火，见 3）；
     - ② 正在 PEEK 且打满或到上限 → RETURN；
     - ③ 正在 RETURN 且未回到原位 → RETURN；回到原位 → WAIT；
     - 其余照旧（hurt→COVER、4B3 规则、ENGAGE）。
   - **无目标**：`PEEK_LOST`（N6）= 本次探身见过目标、之后连续 4 tick 没看到 → RETURN；本次没见过目标时不因它提前回，按看完规则（SHOULDER：现有 `atPeek && peekT ≥ SHOULDER_LOOK`；WIDE：到位后 `SHOULDER_LOOK` tick）回，`PEEK_MAX` 兜底。
   - **PEEK 中弹匣打空**：先 RETURN，回到原位再换弹（换弹判定对 PEEK/RETURN 让位）。**换弹完成后回到 `WAIT`**（重新抽等待时长）继续循环；`WAIT` 中弹匣不足一半就原地补弹（N10）。
   - **友军挡在射线上**：直接 RETURN，不干等（轻量"看"包含友军在线判断，见 4）。
   - **守望探身**（4B3，N9）：照 4B3 回 HOLD（`watchCycle`），不进 `WAIT`；"已知方位"只指 `lastSeen ≠ null`，守望方向不算。
   - `PEEK_REST` 80 仍用于守望探身和 ANGLE → PEEK；不用于 `WAIT` 循环。
3. **PEEK 内开火（M4、M5）**：
   - 条件：反应时间到、`shotRay`、无友军在线、`gun.ready()`、"到位"（距探身点 ≤ 0.3 格且水平速度 < 0.1 格/tick）。
   - 首发时令 `gun.burstLeft = PEEK_BURST`（2–3 随机）；离开 PEEK 时 `burstLeft = 0`、`cooldown = min(cooldown, INTERVAL)`，下一次探身首发不被上一次的点射停顿挡住。
   - 反应时间：本 tick 判定后的状态为 PEEK 且目标是新发现的 → 一律 `REACT_PREAIM`（4），不看是否抵肩。
4. **探身时的"看"（M7）**：PEEK 期间每 tick 做一次"看"的轻量版：只做目标选取、视线检查和友军在线判断（同样的射线配额，拿不到就下一 tick），不跑 `pickCover`、`nextTactic`、`blocked`。`seenPrev` 只在两次相隔 ≥ 10 tick 时更新（保持 SOLDIER-3 的"对方在架点"判断）。cost 日志加 `peekLookDenied <次数>`。
5. **平移（M6）**：
   - 新顶层类 `SoldierMoveControl extends MoveControl`，在 `SoldierMob` 构造里换上。新操作 `slideTo(x, z, speedPerTick)`（N11）：每 tick 用 `setDeltaMovement` 直接给本 tick 的水平位移（剩余 < 速度时取剩余；前进/侧移输入置 0；竖直分量保留），**不改 yRot**；到点（≤ 0.05 格）那一 tick 把水平速度清零（不留原版摩擦的滑行）。平移开始时 `getNavigation().stop()`。其他操作走原版。步长计算抽成纯方法。
   - PEEK 速度 0.25 格/tick（1 格 4 tick）、RETURN 0.34 格/tick（1 格 3 tick）；WIDE 同速。
   - 前提：直线经过的每一格同层且可站，距离 ≤ 4.5 格；否则退回导航（原逻辑）。
   - 进入 PEEK 的第 1 tick 只写姿态（AIM，客户端开始举枪和侧倾），第 2 tick 起平移（腿与身体同步，不产生 1 tick 脚滑）。
   - PEEK/RETURN 中 `face()` 每 tick 最多 45°，RETURN 加入 `face()` 的列表；只在平移中每 tick 置 `hasImpulse`（原版包，位置不再 3 tick 跳一次）；`WAIT` 中不置。
   - 射击散布的 `walking` 改为：导航中，或平移中，或水平速度 > 0.05 格/tick（保持"移动中射击更散"的含义）。
6. **换边（M11）**：
   - `SoldierFirePos.sides(...)` 新方法返回两侧可用的探身格（0–2 个）；`side()` 原有语义和 4B3 测试不动。
   - 纯方法 `SoldierDuel.pickSide(lastSide, leftOk, rightOk)`：两侧都可 → 取与上次相反；只有一侧 → 取那一侧。非射击位的 1.3 格探身也用它（不再每次随机）。
   - 探身格加短占位：班内新 `SoldierClaims leanClaims`，进入 PEEK 占、回到原位放、兵死亡时放（`SiegeInfantry.down` / `FriendGroup.down`），同一格一次一人；占不到就取另一侧，两侧都被占就等下一轮。
   - PEEK/RETURN 期间不释放原位的占位（4B3 `claims.refresh` 跳过）。
   - SHOULDER 之后必 WIDE 的规则不改（`SoldierDuel.choose`）；WIDE 也用 `pickSide`，但只取直线每格同层可站的一侧；两侧都走不通就改为 SHOULDER（N7）。WIDE 打完同样回、同样等待。
7. **WIDE 后的等待**：30–40（见 3.1 表与第 2 条）。
8. **高低交替（画面）**：服务端射线高度不变。同一侧第偶数次探身时客户端用跪姿瞄准，见 3.3-6。
9. **守望探身**（4B3）：用同一套平移、速度和"到位"判定；举枪规则同 3.2-1。
### 3.3 画面（客户端，`feat/soldier-anim`，样片开关下）
1. **客户端怎么知道（M9，不加新包、不改 DATA_*）**：
   | 要知道的 | 从哪推 |
   |---|---|
   | PEEK 开始 | AIM 姿态下出现横向位移（姿态变化后 4 tick 内，或从 ANGLE 进时 AIM 中途出现；后者不重播举枪）（3.2-2 使每次 PEEK 都从 `WAIT` 的蹲姿出发；守望蹲姿、COVER 蹲姿、退出 `WAIT` 转交火也会 CROUCH → AIM，但没有横向位移，不算探身、不侧倾、不计次数）。同侧次数由客户端自己计，4.6 的跪姿检查用客户端逐帧日志里的计数 |
   | RETURN 开始 | 姿态从 AIM 变 CROUCH |
   | 开枪 | `DATA_FIRE` 变化（已有） |
   | 探身方向 | 骨盆系横向位移的符号（已有） |
   | 同一侧第几次 | 客户端每个实体自己记（侧向符号与次数，渲染线程字段） |
   - 从 ANGLE（AIM）进 PEEK 的情形在 3.2-2 之后不再出现在探身循环里（只剩 ENGAGE 丢目标后的 ANGLE → 第一次 PEEK）；这一次没有姿态变化，侧倾按位移符号在开始移动后补上，记为已知限制。
2. **举枪**：新路径的 AIM 上身片段取 SHOULDERED 帧（新方法，不改 `SoldierPose.frame`）；举枪靠 low_ready → aim 的混合完成，曲线 `MOUNT_CURVE`：0–5 tick 由 0 升到 1.08（OUT_QUAD 形），5–7 tick 回到 1.00（IN_OUT_QUAD 形）。`SoldierRig.blend` 允许权重 > 1（外插），渲染器按曲线时间（7 tick）结束才丢快照。
3. **上身先动**：侧倾方向要等横向位移出现才知道，所以侧倾与位移同时开始（服务端第 1 tick 只写姿态，客户端先开始举枪）：出现位移后的 3 tick 内 spine 向探身方向侧倾到 12°（Rz），到位后回到 4°；RETURN 开始 3 tick 内回正。
4. **后坐**：每发在 torso 上加向后平移 0.06 格加 Rx 6°（torso 带着枪和双臂一起动），spine 4°；头跟随 torso。3 tick 衰减。
5. **缩回枪口上抬**：`build_soldier_rig.py` 新增上身片段 `high_ready`（由 aim 片段把双臂与 weapon 绕同一根轴上抬 35°：torso 坐标系的 X 轴、过肩高，手不脱枪）。RETURN 开始 3 tick 内用 OUT_QUAD 从 aim 混到 high_ready，回到原位后 4 tick 混到 low_ready。
6. **跪姿交替**：`SoldierRigPlan.lower` 原规则"静止瞄准且上一个姿态是蹲 → 跪姿"改为：探身中（3.3-1 推断）同一侧第偶数次 → 跪姿，否则站姿；探身以外照旧。
7. **曲线范围**：只有举枪用 `MOUNT_CURVE`、缩回用 OUT_QUAD；ANIM 原有的 4 tick 层过渡不动。纯方法 `SoldierRig.ease(kind, t)`。
### 3.4 不改的
- 4A-S 旧渲染路径（开关关时）不改；因此本卡行为不单独上线（见卡头）。
- `SoldierKind.RAISE`、ENGAGE 从零举枪、守望转 ENGAGE 的首发不变。
### 3.5 台架与样片（M12）
- **探身追踪日志**（调试开关下，每次探身一组）：`[Soldier] peek <id> start side <±1> type <S|W> n <同侧第几次>`、`peek <id> out +<t>`（离开掩体格）、`peek <id> at +<t>`（到位）、`peek <id> seen +<t>`、`peek <id> shot +<t>`（每发）、`peek <id> back +<t>`（开始 RETURN）、`peek <id> home +<t>`（回到掩体格）、`peek <id> wait <tick>`（下一次 PEEK 前的等待）。"掩体格" = 探身开始时所在的格；"离开/回到" = 兵脚下格变化。
- **新场景 `peek`**（坐标为方块格，y 为地面）：
  - 墙：setup 的 z=−9 墙（x −6..6，3 高），battle2 一样拆掉 x=−5、5 两列，所以 x=−6 是单柱：掩体格 (−6,−10)，两侧探身格 (−7,−10)、(−5,−10)。另用 battle2 的墙端：掩体格 (−4,−10)、单侧探身格 (−5,−10)。
  - 步枪手：敌方，`SiegeInfantry.testSquad` 生成 1 人，命令点按下面"命令点"一条；驱动每 tick 令其班 `lastContact = now`（不巡逻、守望有效）。
  - 目标：友方步枪手 1 名，去掉 goal（不动、不还击），`setInvulnerable(true)`，站在 (−5.5, 9.5)（掩体格正北 19 格，两侧探身格到它的视线通）。
  - 首次目击（N2，用真实的看见，不用反射写字段）：开场把步枪手放在探身格 (−7,−10) 约 1 s（看见目标、ENGAGE），再传送回 (−6,−10)；之后 ENGAGE → ANGLE → 第一次 PEEK（从 ANGLE 进，见 3.3-1 的已知限制），再进 `WAIT` 循环。单侧段（60 s 起）在 `WAIT` 中换位（不重钉 goal）。
  - 目标每 5 s 在 (−5.5, 9.5) 与 (−3.5, 9.5) 之间挪动（2 格，超过 `STILL` 1.5），使部分架点判断为假（N7）。预计 100 s 内 SHOULDER 约 20 次、WIDE 约 8–9 次（柱位约一半为 WIDE，且只走西侧；墙端两侧 WIDE 直线都穿墙格，全改 SHOULDER）。
  - 命令点：照 4B3 R8，生成前先把玩家传送到掩体格，用生成时的命令点（两个掩体格相距 2 格，都在 `AT_GOAL` 4 格内，换位时不重钉 goal）。
  - 第一次探身的来路不定（ANGLE 或 4B3 的 COVER），指标统计排除每段的第一次探身。
  - 镜头：玩家（隐藏）在 (−18, y+3, −10)，距步枪手 12 格（"看"的节奏 5，PEEK 时每 tick）。
  - 时间线：0–60 s 双侧柱位；60–100 s 单侧墙端。
- **对玩家的对照**：同场景 100–130 s 先移走友方目标，再让玩家（生存、抗性 255 防死，不隐藏）站到目标点，统计 `PH` 行每分钟受伤事件数（单位是"受伤事件"：原版受伤冷却会把一次点射里的多发并成一次）。
- **修改前**：基线 + 只补追踪日志的补丁（像 4B3 的 `base-cost.patch.txt` 一样提交进仓库）。修改前打完不回：`back/home` 缺失时按删失记录（暴露记为 ≥ 当次观察到的时长）。
- **样片**：修改前后各录 130 s。剪成左右并排 1 段（≥ 3 次探身，含换边）、0.25 倍慢放 1 段（单次探身）、跪姿交替 1 段。字幕标 start / out / 首发 / back / home 的 tick。≤ 8 MB。
- **逐帧指标**：从追踪日志算每次探身的首发、到位、点射发数、缩回、暴露、等待，按 SHOULDER/WIDE 分列，给中位数和最大值；修改前后两组。

## 4 验收（不许删改）
1. **离线大脑**（`SoldierChecks` 新段 `peek`）：
   - 三个明确序列，目标在 PEEK 第 k tick 出现时首发 tick ≤ max(MOUNT, k + REACT_PREAIM) + 1：HOLD-守望 → PEEK；RETURN 等待 → PEEK；COVER 到位 → PEEK。对照：修改前 HOLD 与 COVER 两个序列首发 ≥ 24。
   - 打满 `PEEK_BURST` → RETURN；`PEEK_LOST` → RETURN；`PEEK_MAX` → RETURN；PEEK 中被打 → RETURN（不进 COVER）；弹匣空 → RETURN 后才 RELOAD；友军在线 → RETURN。
   - RETURN 回到原位后不进 ANGLE；回到原位到下次 PEEK 的间隔在 [20,40]，只有一侧时在 [30,40]。
   - 冷却打满（上一次点射刚结束）后 20 tick 再探身，首发仍满足第一条的上限。
   - `pickSide`：两侧都可时连续两次同侧的次数为 0。
   - `WAIT` 中看见目标 → 退出循环（ENGAGE/COVER），且 `raised ≥ RAISE − MOUNT`；回到原位那一 tick 有一次强制"看"。
   - 本次没见过目标时不因 `PEEK_LOST` 提前回；见过后连续 4 tick 没看到才回。
   - 本次 PEEK 之前的旧受伤不让 PEEK 立即缩回；本次 PEEK 中被打 → RETURN，不进 COVER。
   - 换弹完成后回到 `WAIT`；守望探身照 4B3 回 HOLD。
   - 等待中重算（P3）：下一次探身点的选择抽成纯方法（输入：上次的边与类型、两侧可用、架点判断；输出：类型、边、点）单测，连续两次 SHOULDER 换边；`SoldierBrainGoal` 在 `WAIT` 中调用它、"回到原位那一 tick 强制看"两条用合同测试；台架追踪日志里柱位 `start side` 交替作旁证。
   - `WAIT` 中本轮挨过打、又看见目标 → 必须退出循环；`WAIT` 中挨了新的一枪（看不见射手）→ 退出循环；`WAIT` 总长 ≤ 60。
   - 精确射手、机枪手在 PEEK 中看到目标仍转 ENGAGE，且进入 PEEK 不预举枪。
   - 变异体（要被杀）："PEEK 不开火（转 ENGAGE）"、"进入 PEEK 不预举枪"、"RETURN 后仍进 ANGLE"、"按 shouldered 选 react"、"首发不重设 burstLeft"、"离开 PEEK 不清 cooldown"、"不换边"、"打满不缩回"、"等待中看见目标仍在等"、"WAIT 中挨过打后看见目标仍在等"、"WAIT 中挨新的一枪仍在等"、"PEEK_LOST 不要求本次见过"、"旧受伤让 PEEK 缩回"、"等待中不重算探身点"（合同测试杀）。
2. **纯方法**：`SoldierRig.ease`：端点 0→0、1→1；OUT_QUAD、IN_OUT_QUAD 单调；`MOUNT_CURVE` 峰前增、峰后减，峰值 1.06–1.10 在 t=5±0.5 tick；`SoldierMoveControl` 的平移步长（剩余距离减速、到点清零、不改朝向）抽成纯方法后单测；真机里另量到点后的滑行距离（≤ 0.05 格）。变异体："OUT_QUAD 写成线性"、"平移不减速"要被杀。
3. **真机（`peek` 场景，修改后，SHOULDER ≥ 12 次、WIDE ≥ 3 次）**：
   - SHOULDER：首发中位数 ≤ 10、最大 ≤ 12；缩回中位数 ≤ 侧移中位数 − 1；暴露中位数 ≤ 20、最大 ≤ 24；等待中位数在 [20,40]；点射 2–3 发（步枪）。
   - WIDE：首发最大 ≤ 24；暴露最大 ≤ 44。
   - 柱位：只统计 `pickSide` 两侧都可选的相邻两次（实为 SHOULDER 之间），连续同侧比例 = 0；WIDE 单列（只走西侧）。墙端（单侧）站跪交替。
   - 修改前同组数值照实列出（含删失）。
   - 对玩家对照：每分钟被击中次数修改前后照实列出（不设阈值，交用户判断）。
4. **回归**：
   - 现有离线测试全过、变异体全杀；新测试在修改前失败（贴输出）。
   - 在基线提交与修改后，同一 battle2 台架各跑 10 轮有效轮：4B3 的指标（同射手冷却损失、敌方开阔地兵秒、掩护下交火占比、cost）照实对比，冷却损失和 cost 不劣于基线 × 1.1；全灭时间（含删失）、ADVANCE 次数、battle2 负载下的探身指标照实列出。
   - 在 `peek` 场景复测 ANIM 卡 5.5 的脚滑（p95 ≤ 0.03 格/tick）和跳变指标。
5. **样片**：左右对比、慢放、跪姿交替各 1 段，≤ 8 MB，中文字幕；逐帧指标表随样片给整合会话。
6. **画面检查**（截帧加数值，口径写死；时间以客户端收到姿态变化的 tick 为 0）：
   - 举枪过冲 =（枪口高度或手位置的峰值 − 终值）/（终值 − 起始值），在 5–12%；
   - 收到 AIM → CROUCH 后第 1–3 tick 内，枪口上抬 ≥ 25°（以 AIM 最后一帧的枪口方向为零点）；
   - 出现横向位移后第 1–3 tick 内 spine 侧倾 ≥ 8°；
   - 后坐帧里枪与双臂的平移差 ≤ 0.01 格（一起动）；
   - 跪姿交替：同侧第偶数次的探身帧里是跪姿。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：
  - `feat/soldier-peek` 最新 `b78b5db94`；
  - `feat/soldier-anim` 最新 `c5c045281`。
  - 代码审查 r1 后新增：
    - peek `85ab324ee`（样片与证据）、`9ef4ba2c5`（变异体全量）、`4ea51628c`（PEEK/RETURN 不切 SIGNAL）；
    - anim `d4491a7df`（腿转修脚滑）、`08ad9ceaf`。
- [x] 编译：soldier 包单独编译 0 错误（离线测试即编译全部源码）。台架用合并构建编译通过：`feat/soldier-peek` + `feat/soldier-anim`，三个文件取并集；工作树不提交。
- [x] 测试和变异体：
  - peek 分支：`soldier checks: 16180 passed, 0 failed`；变异体全量 151 个全杀（`9ef4ba2c5`），之后新增的 3 个（shownPose 1 个、撤退 RETURN 超时 2 个）单独跑过，都已杀；
  - anim 分支：`16205 passed`；变异体全量 151 个全杀。
  - 全量里发现的过期锚（SoldierFirePos 3 个、PeekView 1 个）和存活的变异体（"首发不重设 burstLeft"、"WAIT 中挨过打后看见目标仍在等"）都已修好：测试补了"残留连发"一条，"探身中被打"那条改为真的走到 WAIT。
- [x] 新测试在修改前失败：把 peek 分支的测试拷到 `604155763`（4B3 最终版）运行，编译失败。
  - **4.1 的行为对照**（代码审查 r2 N2）：用旧大脑跑新测试的两个序列（驱动 `tools/ai/soldier/realgame/PeekBefore.java.txt`，peek 分支）。首发时刻如下，之后都转 ENGAGE：

    | 序列 | 目标在第 2 tick 出现 | 目标在第 6 tick 出现 |
    |---|---|---|
    | HOLD-守望 → PEEK | 23 | 23 |
    | COVER → PEEK | 22 | 22 |

    卡里预估的是 ≥ 24。实测 22–23：HOLD 序列进入 PEEK 那一 tick 已算第 1 个举枪 tick；COVER 序列是测试装置先用一步 ENGAGE 看见目标，留下了 1 个举枪 tick。修改后同样的序列，首发分别 ≤ 7 和 ≤ 11（`max(MOUNT, k + REACT_PREAIM) + 1`）。
  - 不拷新纯类时：`error: file not found: …/SoldierSlide.java`；
  - 拷入 SoldierSlide、SoldierMoveControl 后：60 处 `cannot find symbol`，例如 `SoldierBrain.WAIT`、`SoldierDuel.MOUNT`、`peekReady`。
- [x] 无吞异常；没有新的 NBT、协议、注册 ID、DATA_*。
- [x] 顶层类；只读已加载区块（平移逐格判 `passable`，沿用 SoldierGround）。
- [ ] 与整合线冲突文件：两个分支要在同一次整合构建里合，冲突 4 个文件（SoldierChecks、test_soldier_rules、SoldierGameTest、video/README），取并集并补回右花括号。

## 6 结果（执行者填）
- **编译通过；离线测试通过；台架已验（llvmpipe）；游戏内待验（交整合卡清单）。**

**真机，`peek` 场景（4.3）**
- 修改后：录像 `animp-peek-sample.mp4`，日志和指标在 `tools/ai/soldier/realgame/video/animp-peek-*`（peek 分支）。每段第一次探身不计入。

  | 段 | 类型 | 次数 | 首发（tick） | 侧移（start→at） | 缩回（back→home） | 暴露（out→home） | 等待（中位数） | 点射发数 |
  |---|---|---|---|---|---|---|---|---|
  | 柱位 | SHOULDER | 15 | 中位 8，最大 8 | 中位 3，最大 4 | 2 | 中位 10，最大 12 | 35 | 2–3 |
  | 柱位 | WIDE | 4 | 中位 19，最大 19 | 17 | 13 | 最大 33 | 29.5 | 2–3 |
  | 墙端 | SHOULDER | 11 | 中位 8，最大 8 | 4 | 2 | 最大 11 | 39 | 2–3 |
  | 玩家段 | SHOULDER | 9 | 7 | 4 | 2 | 10 | 33 | 3 |

  - 等待的最大值 90–104 tick，每一次中间都夹着一次换弹（64 tick）：换弹从 WAIT 进，完了回到 WAIT。逐条对过换弹日志的时刻。
  - 换边：柱位相邻两次 SHOULDER 同侧 0/12。墙端只有一侧，同侧 10/10；客户端按奇偶站跪交替（见下）。
  - **修改前**（旧大脑，同一场景）：只有 2 次探身，首发 +10 和 +29 tick；探身后转 ENGAGE，站在外面一直打，从不缩回（删失）。
  - **对玩家对照**（受伤事件/分钟）：修改前 22.0。修改后三次录像分别是 8.0、16.0、12.0，因为玩家站位和抗性下的命中随机，波动大。不设阈值，交用户判断。
- **画面检查（4.6，修改后录像逐帧读回）**：

  | 项目 | 实测 | 要求 |
  |---|---|---|
  | 举枪过冲（枪口高度） | 8.2% | 5–12% |
  | 举枪过冲（右手沿路径） | 6.6% | 5–12% |
  | 混合权重峰值 | 中位 1.078 | — |
  | 缩回第 3 tick 枪口上抬 | 中位 35°，最小 34.3° | ≥ 25° |
  | 出现横移后 3 tick 内侧倾 | 中位 11.8°，最小 9.8° | ≥ 8° |
  | 后坐时枪与双臂的平移差 | 5.6e-17 格 | ≤ 0.01 |
  | 站跪交替 | 同侧偶数次跪、奇数次站，全部符合 | — |

  - 混合权重的最小值是 0：从 ANGLE 进的那一次，枪已经举着，没有过渡。
- **脚滑（4.4，ANIM 5.5 的定义，peek 场景）**：
  - 修复前 p95 0.079 格/tick（> 0.03）。原因：探身横移方向和瞄准方向不垂直，前向分量中位数 0.064 格/tick，横移片段只吸收侧向分量。
  - 修复（anim `d4491a7df`）：腿层朝移动方向转，最多 ±55°（pelvis 节点），spine 精确反转回来，上身朝向不变；步态相位在腿的坐标系里推进。
  - 修复后：n 471 帧，中位 0，**p95 0.0022 格/tick**。
  - 到点后的滑行距离 ≤ 0.045 格（`slide stop dist`）。

**回归（4.4，battle2，各 10 局有效）**
- 修改前用 4B3 最终 jar，修改后用合并构建；`beh_batch.py` 的输出在 `video/animp-battle2-batch.txt`。

  | 指标 | 修改前 | 修改后 |
  |---|---|---|
  | 同射手冷却损失 | 0.7% | 0.4% |
  | 他射手冷却损失 | 10.1% | 5.2% |
  | 敌方开阔地兵秒 | 24.7 | 20.9 |
  | 掩体旁交火占比 | 55.4% | 64.0% |
  | goal ns 均值 | 94.6k | 89.8k |
  | goal ns 最大 | 65.8M | 58.1M |
  | cover cells/s | 343 | 321 |
  | 全灭 | 10/10 未分胜负 | 9/10 未分胜负，1 局 73 s |
  | ADVANCE 次数/局 | 中位 1 | 中位 0 |
  | 探身次数/局 | 5 | 11.5 |
  | 等待次数/局 | — | 13 |

  - 冷却损失和 goal ns 都不劣于基线 × 1.1。
  - 探身、等待次数按每秒一次的采样计，短探身会少计。
  - `peekLookDenied` 在所有 cost 行里都是 0。
  - ADVANCE 变少，印证了第 7 段"小队机动可能变少"。4B3 的"长期对峙"没有因此改善，留给手雷卡和 4B2。

**与卡的偏离（代码审查 r2 S3，登记）**
- 3.2-5 写的 `walking` 判据是"水平速度 > 0.05"。实现改为 `sense.moving || brain.tempo && slideActive()`：平移每 tick 至少 0.25 格，到点（≤ 0.05 格）就停，所以真正在平移的帧都满足速度 > 0.05。去掉的只是到点后仍在漂移的那几帧，这正是 M1 的病根（每发都被算成"移动中"，散布加倍）。

**修改前后已知差异**
- 等待中换弹：同上，等待最大值里含 64 tick 换弹。
- 第一次接敌的探身里，服务端原来会用 SIGNAL 顶替 AIM 20 tick，画面上是"举左手打点射"。整合会话 11-18 同意修改（让画面和行为对上，不改难度）：PEEK、RETURN 期间不切 SIGNAL 姿态，喊话照常。实现为纯方法 `SoldierBrain.shownPose`，配了测试和变异体（`4ea51628c`）。

## 7 风险与未知
- **难度上升（用户 11-18 已确认接受，整合会话转达："探身提速敌我都改"；精度、伤害不变）**：
  - 敌兵探身首发约快一倍（SHOULDER 从 1.2–1.5 s 到 ≤ 0.6 s）；
  - 探身频率高 2–3 倍（间隔 80 tick 加 ANGLE 60 → 等待 20–40）；
  - 精度、伤害不变，暴露时间短了，玩家更难还击；
  - 守望中直接发现目标转 ENGAGE 的首发不变（不做低姿持枪）。
  - 对玩家对照数据仍见 4.3（用户要求样片附上）；必要时另开卡加"对玩家单独放慢"的旋钮。
- **友方兵同样变化**：友方步枪兵与敌兵共用大脑，探身节奏一起变（用户 11-18 确认"敌我都改"）。
- **小队机动可能变少**：步枪手在掩体里循环 PEEK/RETURN，不进 ENGAGE，`engageT` 不涨，而跃进、侧翼、换位都从 ENGAGE 触发；4B3 已列的"长期对峙"会加重。回归 4.4 照实列出 ADVANCE 次数和全灭时间；如明显变差，另开卡让探身循环也累计交火时间。
- **平移不绕障**：限定直线每格同层可站、≤ 4.5 格，否则退回导航。
- **每 tick 看**：PEEK 兵多时射线配额吃紧，被拒次数进 cost 日志。
- **从 ANGLE 进的第一次 PEEK 客户端无姿态变化**（3.3-1），只按位移侧倾。
- **兵种分步**：本卡只改步枪兵；精确射手、机枪手的探身照旧，直到它们有新画法（同一场交火里节奏不一）。
- **WAIT 中被看不见的射手打中**：退出循环后按原规则处理；无目标段没有受伤规则，打玩家时兵会转 HUNT 朝 lastSeen 走出掩体。与旧代码一致，不算退化。
- **蹲姿/跪姿只是画面**：射线仍从站姿眼高出发（与 4B3 同一条）。
- **合并成本**：两个分支都改测试与台架文件，变基与样片合并时取并集。

## 8 审查结论（审查者填）
- **审卡 r1（Opus 5.5 子会话，最高强度，11-18）：有条件通过**。必改 M1–M13：
  - M1 写死基线 `1f167d3d5`，重核第 2 段（样片实际动作、来路、不缩回的细节、漏掉的事实、引用）；
  - M2 停顿状态：RETURN 等待、不进 ANGLE、等待时长与测试；
  - M3 `choose` 判定顺序、PEEK_LOST、WIDE 也回、空弹匣、友军在线、PEEK_MAX；
  - M4 点射与枪的连发状态；
  - M5 PEEK 中一律 REACT_PREAIM；
  - M6 平移机制：自有 MoveControl、不改朝向、减速、`walking` 含义、到位门限；
  - M7 探身时的轻量"看"；
  - M8 低姿持枪改为进入 PEEK 预举枪，难度影响写全；
  - M9 客户端推断表；
  - M10 rig 可行性：SHOULDERED 帧、权重 > 1、曲线自洽、枪与双臂同动、high_ready 片段、曲线范围；
  - M11 两侧探身格、pickSide 纯方法、WIDE 目标分列；
  - M12 场景写死、日志事件、删失、验收口径；
  - M13 部署：行为另开分支，与 ANIM 新画法一起上线。
  - 建议也已采纳：PEEK 中被打直接回、探身格短占位、PEEK/RETURN 期间不释放原位、`hasImpulse`、第 2 tick 起平移、对玩家对照、先变基 anim 分支、机动变少写入风险、友方同样变化写入风险。
  - r2 已改入。
- **核对 r2（同一子会话）：仍需改 N1–N11**：
  - N1 "回到原位"按格判（4B3 代码同一问题，已在 `80e941d28` 修，基线随之更新）；
  - N2 场景用真实首次目击；
  - N3 回原位强制"看"，等待中见敌退出循环；
  - N4 等待中照常算下一次探身；
  - N5 被打只认本次 PEEK 之后的新命中，排在 hurt→COVER 前，等待延到受伤记忆结束；
  - N6 PEEK_LOST 要求本次见过；
  - N7 WIDE 时间按速度重算，场景目标挪动，WIDE 只走直线通的一侧；
  - N8 只改步枪兵；
  - N9 守望探身回 HOLD；
  - N10 换弹后回等待；
  - N11 平移用 `setDeltaMovement`、到点清零、停导航、`hasImpulse` 只在平移中。
  - 低优先级各项（文字一致、轻量"看"含友军在线、react 取判定后状态、CROUCH → AIM 误判、侧倾时机、4.6 时间口径、high_ready 旋转轴、占位死亡释放、对玩家对照口径、2.2 补事实）一并改入。r3 已改入。
- **核对 r3（同一子会话）：有条件通过**。P1 ⓪ 去掉 WAIT、WAIT 中见敌一律退出、等待总长上限；P2 换边比例只计两侧可选的相邻 SHOULDER；P3 下一次探身点抽纯方法、goal 层用合同测试。低项：WAIT 登记 NAMES 与 face、横移判定放宽到 4 tick、ANGLE 进的第一次统一算探身、场景 WIDE 比例写准、命令点按 R8、排除首次探身。r4 已改入。
- **核对 r4（同一子会话）：通过**。顺手三项已改：补"WAIT 中挨新的一枪 → 退出"的测试与变异体；删去过时的"钉 goal"写法；第 7 段记入看不见射手时的处理。
- **代码审查 r1（Opus 5.5 子会话，高强度，11-18）：不通过**。必改 M1–M7，`7e91eb378`（peek）已改：
  - M1 平移在到位点上反复重启，每发都按"移动中"算，散布加倍；
  - M2 撤退时不结束循环；
  - M3 原位占位过期；
  - M4 两侧探身格都被占；
  - M5 测试和变异体；
  - M6 只限步枪兵；
  - M7 证据。
  - 建议 S1–S6、S8 已采纳。
  - 之后又补了几项：
    - 客户端：缩回时蹲姿横移播 strafe；
    - 脚滑：腿朝移动方向转（anim `bef4d4f9c`、`d4491a7df`）；
    - 全量变异体修补（peek `9ef4ba2c5`、anim `08ad9ceaf`）；
    - PEEK/RETURN 不切 SIGNAL（peek `4ea51628c`，整合会话同意）。
  - 待同一审查者复审。
- **代码审查 r2（同一子会话）：不通过，剩 2 项小必改**。M1、M3–M7 已修好；turnLegs 的数学、legOffset、shownPose 都正确。
  - N1：撤退时的 RETURN 没有超时（原位被占时永远不撤）。已在 peek `b78b5db94` 修复：加 `returnT < COVER_RUN`，补"到原位后撤退""一直没到原位、超时退出"两条测试和 2 个变异体。
  - N2：补 4.1 的行为对照，见第 5 段。
  - 建议：
    - S1 把 turnLegs 的精确前提写进 `--check`，加万向锁测试，改注释（anim `c5c045281`）；
    - S2 停步时保留腿转，下次起步再变（同上）；
    - S3 登记 `walking` 的偏离，见第 6 段；
    - S4 连续空探身后又回到循环、ADVANCE 变少，已在第 6 段和给整合会话的报告里写明；
    - S5 合并时勾选。
  - 待核对 N1、N2。
- **代码审查 r3（同一子会话）：通过**。N1 修好，两个变异体各被一条测试杀掉；N2 证据成立（COVER 序列差 1 tick 是测试装置留下的 ENGAGE tick，已改措辞）；S1–S3 已做。第 5 段"与整合线冲突文件"在合线时按并集处理后勾选。
