# SOLDIER-4B1 烟幕、撤退、扇形找掩体跃进（PL-022 第二张）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**代码审查 r2 通过，待合线**（审卡 r4 通过；实现、真客户端录像、代码审查 r1 有条件通过 → 修后复审通过）
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md) 第 3 段 #2 #4 #10。PL-022 的 4B 拆成两张：
  - **4B1（本卡）**：烟幕、撤退、扇形找掩体跃进。
  - **4B2**：贴墙 #6、林带/战壕路线 #13、沿战壕跃进 #17、战壕格判定。这几项共用"沿某类格子串路点"，放一张写。
  - 整合会话 11-18 转达：按 PL-022 顺序做 4B（烟幕、贴墙、撤退），流程照旧，要出一段真客户端录像。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`；能用 `tools/ai/soldier/realgame/` 台架在容器里起真客户端录像。
- 审查：审卡与代码审查都用 Claude Opus 5.5 子会话（审卡最高强度，代码高强度），不是执行会话。
- 基线：`feat/soldier-3@3bdef7b1f`（= 整合线 9af8ef76c + 4A-S + 4D2a，后两者待合线）｜ 分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)：容器实跑、录像台架
  - [TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)：玩家坐标一律走 `SoldierPlayers.at`（FIX1 已接）
  - 技术卡索引里搜"烟 / smoke / obscurant / 撤退 / 战壕"：已查，无
- 文件范围：
  - `campaign/soldier/*`（含 `SiegeInfantry` 的选目标循环）。
  - 只读调用，不改：
    - `eo/OpticalObscurants.transmission`、`eo/OpticalChannel`；
    - `bread/entity/SmokelauncherammogoEntity`、`bread/init/MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO`。
  - `tools/ai/test_soldier_rules.py`；`tools/ai/soldier/realgame/`（台架加烟场真源码、录像）。
- 不许碰：
  - Registry ID、NBT、SavedData、主通道、所有 mixin；
  - `eo/*`、`bread/*`、`ai/ground/*`、`campaign/siege/*`、`crew/*`、`hullwalk/*`；
  - 伤害、射程、精度数值。难度变化只有第 7 段列的那几项。

## 1 目标与玩家可见结果
- **烟幕**：敌方班里有人要跃过 ≥ 8 格开阔地、并且正看着玩家时，班长喊"放烟！"，朝跃进路线和玩家之间扔一颗模组现有的烟雾弹。
  - 烟飞行约 1–1.5 s，落地后约 2.25 s 长满，持续 16 s。所以它**掩护的是随后十几秒里的跃进**（两组每 100 tick 轮换一次），不是扔烟那一瞬间的这一跳（审卡 r1 #4：时序上做不到）。
- **烟挡视线**：烟里或烟后的目标看不见（玩家、玩家的车和飞机、友方兵都一样）。玩家自己放的烟、坦克的烟、兵扔的烟都算。看不见以后只能朝最后见到的位置压制。
- **撤退**：一个敌方班在交火中**阵亡过半**（存活 × 2 < 编制，4 人班剩 1 人时撤）：
  - 喊"撤！"；
  - 离敌人最近的那个人朝敌方扔一颗烟；
  - 全班（机枪手和发射器兵也撤）反向交替跃进，退到身后约 24 格；
  - 到点后守 30 s，再回到正常选点。
- **扇形找掩体跃进**：前进跃进的落点改成"前进方向 ±45° 扇形里、8 格到 min(12, 离敌距离 − 4) 格处最好的掩体"，找不到再用老办法（前方 6 格的掩体）。撤退时同一套扇形朝后找，不受离敌距离限制。
- 本卡只改敌兵（攻城兵）的放烟和撤退；烟挡视线对敌我双方的兵都生效（友方兵的放烟、撤退留给 4D2b）。

## 2 已证事实（基线 3bdef7b1f）
**烟场**（只读调用）：
- `OpticalObscurants.transmission(ServerLevel, Vec3 a, Vec3 b, OpticalChannel)`（`eo/OpticalObscurants.java:37`）返回 `exp(-Σ光学厚度)`；端点不是有限数时返回 0（`eo/OpticalSmokeField.java:28-43`）。
  - 有 64 格的 XZ 网格索引，每 16 m 取一次样，只对附近的烟团做球体测试；每次调用新建一个 `HashSet`。
  - 只在服务端主线程用（`LEVELS` 是普通的 `IdentityHashMap`，`:14`）。
- `OpticalChannel` 只有 `TV, THERMAL, LASER` 三种（`eo/OpticalChannel.java:4`）。TV 通道的系数是每格 0.45（`eo/OpticalSmokeVolume.java:19`），所以视线要在烟里穿过约 5.1 格，透光率才会低于 0.1。
- 烟团：半径 8，中心在烟团实体上方 2 格，持续 320 tick（16 s）。半径从 25% 起按 `.25 + (t − born)/60` 增长，**约 45 tick 长满**；最后 40 tick 变淡（`OpticalSmokeVolume.java:9-21`）。
- 已有的读者：坦克 `ai/ground/GroundOpticalSight.java:38` 用 TV 通道，`transmission < 0.1`（`BLOCK`，`:16`）就算看不见；EO 站在 `eo/OpticalVisibilityService.java:106`。**士兵包目前不读烟场**。

**烟雾弹**（只读调用）：
- **没有手投烟雾弹**。现有的是 `SmokelauncherammogoEntity extends AbstractArrow`（`bread/entity/SmokelauncherammogoEntity.java`），注册名 `MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO`（`bread/init/MianbaosModernwarfareModEntities.java:198-200`），有构造 `(EntityType, LivingEntity shooter, Level)`（`:45`）。
- 什么时候炸：撞到实体（`:86`）、撞到实心方块（`:99`）、或者引信到点（`:114-123`）。引信默认 25 tick；持久数据里设了 `ai_smoke_life` 就取 `clamp(ai_smoke_life, 4, 120)`。
- 炸开后，`SmokegrenadeexplodeProcedure` 放一个烟团实体，并登记进烟场。
- AI 发射的现成写法：`ai/ground/GroundSmokeWorld.java:50-62`（伤害 0、击退 0、`pickup = DISALLOWED`、`shoot`、`ai_smoke_life`、`addFreshEntity`）。它的弹道解算（`:74-96`，原版箭步进）是包私有的。

**看与射线**：
- 每个兵"看"的周期按离最近玩家的距离是 5 / 10 / 20 tick（`SoldierPathBudget.look`）；射线配额每 tick 48 条（`RAYS_PER_TICK`）。
- 4D2a 以后有两条看的路径：敌兵 `lookEnemy`、友方兵 `lookFriendly`（`SoldierBrainGoal`）。两条都在 `clear(l, eye, 点, 船号)` 之后才算看见。

**撤退**：
- 战役里**没有撤退命令**（`CampaignSiegeInfantryOrder` 只有"刷班去扇区"；`SiegeDirector` 的命令种类 `:13` 里也没有）。
- `SoldierShout.FALL_BACK = 14`、`SMOKE = 12` 已在 4A 预留，翻译键都有。`urgent` 目前只含 MAN_DOWN / DRONE / ARTY（`SoldierShout.urgent`）。
- 状态选择（`SoldierBrain.choose`）：没有目标时依次是 PEEK/RETURN → ANGLE → 压制 → `HUNT`（有 `searchPoint` 就去）→ `MOVE`（有 goal 且没到）→ `PATROL`。
  - `hunt` 取最后见到的位置，或城镇的搜索格（`SoldierBrainGoal` 的 `hunt = …`）；
  - 不在接触时，巡逻点覆盖会把 `atGoal` 置真（`wp != null` 那段），兵改走巡逻点。
- 跃进状态 `ADVANCE`（`SoldierBrain.choose`）排除机枪手和发射器兵；`lookEnemy` 也不给机枪手算 `tactic`。
- 班级刷新 `SiegeInfantry.objectives`：
  - 先跑 `patrolAndSearch`；
  - 再受 `REPICK` 门槛限制：`now − q.lastPick < SoldierObjective.REPICK` 时直接 `continue`；
  - 选同一扇区、而且已有 goal 时也 `continue`。
  - 班的 goal 和每个兵的 goal 在这里写；`SiegeInfantry.spawn` 刷兵时也写一次（`:545-547`）。
  - 交换点：`SiegeInfantry.down`（`:326-344`）在击杀者不明或不在世界坐标里（如 VS 船上的炮）时，把 `tradeX/Z` 写成死者自己的位置；`duel()`（`SoldierBrainGoal:236`）会把这个交换点当作 `lastSeen`，此时 `seenOwn = false`。

**跃进**：
- `tacticSpot` 每次"看"都会调。单号成员去目标侧翼 10 格；双号成员当 `d ≥ AHEAD + 4`（离敌 ≥ 10 格）时，在前方 6 格调 `SoldierCover.find`（半径 6、≤ 170 格），用掩体配额 `SoldierPathBudget.cover`。
- `SoldierCover.covered`：离威胁不到 2 格时恒为假。
- 兵的移速属性 0.30（`SoldierMob:71`），跑动倍率 1.25；按原版移动公式推算终速约 0.22 格/tick，8–12 格约 36–54 tick（推算，未实测）；一次 ADVANCE 最多 60 tick。

**喊话**：`calls()` 在状态切换时喊。进入 ADVANCE 的那一 tick，双号成员先喊 MOVING（普通句），之后 60 tick 内的普通句都会被拒（`SoldierShout.allow`）；`say()` 喊话的是本兵自己。

**姿态**：`SoldierPose.THROW = 8`、`THROW_LEN = 18`；4F 交付前降级画 AIM。

## 3 设计（定死）
### 3.1 新顶层纯规则类（`campaign/soldier/`，纯 Java，离线测）
**`SoldierSmoke`**：
- 常量：
  - `BLOCK = 0.1`；
  - `OPEN_RUN = 8`；
  - `THROW_MAX = 20`（格）；
  - `SQUAD_GAP = 1200`（每班两颗烟至少隔 60 s）；
  - `SCREEN = 5`；
  - `WATCH = 64`（敌人离烟点不超过这么远才算"在看这片"；烟点在跃进者和敌人之间、步枪射程 72，所以它基本只挡"远处瞄着的敌人"，留作上限）；
  - `PITCH = 35`（°）；
  - `SPEED_MAX = 1.2`（格/tick）；
  - `RELEASE = 6`（进入 THROW 后第几 tick 出手）；
  - `THROW_TIMEOUT = 40`。
- `boolean blocks(double transmission)`：返回 `transmission < BLOCK`。
- `boolean sees(boolean clear, DoubleSupplier transmission)`：`clear` 为假时直接返回假，**不调** `transmission`；为真时返回 `!blocks(transmission.getAsDouble())`。
- `int openRun(SoldierGround g, int x0, int y0, int z0, int x1, int z1)`：
  - 从起点格到终点格按 Bresenham 走格子，不含起点、含终点；
  - 每格在 y0−1 到 y0+1 里找第一个能站的高度，找不到就算"不开阔"；
  - 返回 `open()` 为真的格数。
- `double[] screenPoint(double px, double pz, double tx, double tz, double ex, double ez)`：跃进线段 P→T 的中点，朝敌人 E 方向挪 `SCREEN` 格；中点离 E 不到 `SCREEN` 时取 E 和中点的中点。
- `boolean want(int openRun, double enemyToScreen, double throwerToScreen, long sinceLast)`：开阔格 ≥ `OPEN_RUN`、敌人离烟点 ≤ `WATCH`、投掷者离烟点 ≤ `THROW_MAX`、距上一颗 ≥ `SQUAD_GAP`，四个条件都满足才为真。
  - 审卡 r1 #8：PL-022 写的"已知对方在看这片"替换成"跃进者自己正看着的敌人（它的 `aim`）离烟点 ≤ 64 格"；不再用班级的 `contactX/Z`。
- `double[] lob(double dx, double dy)`：从出手点到落点，水平距离 dx、高差 dy。
  - 俯仰 35°，按原版箭的步进（位置 += v；v ×= 0.99；v.y −= 0.05）；
  - **落点 = 下落段第一次穿过高度 dy 的点**：这一 tick 前 y > dy、后 y ≤ dy 且在下降，两端线性插值出水平距离和小数 tick（审卡 r1 #10、复审 C）；最高点没超过 dy 就是够不着；
  - 找速度：从 0.05 起每 0.01 试一次，取第一个落点 ≥ dx 的速度，再在它和上一档之间二分 30 次；
  - 返回 {速度, 飞行 tick}；需要的速度超过 `SPEED_MAX`，或最后落点和 dx 差 > 0.3 格（高差为正时近处有一段够不着，如 5 格 +2，最近只能落在约 5.4 格），返回 null。

**`SoldierRetreat`**：
- 常量：`DIST = 24`、`HALF = 12`、`HOLD = 600`（到点后守 30 s）、`MAX_RUN = 600`、`CONTACT_WINDOW = 200`、`ARRIVE = 6`。
- `boolean trigger(int alive, int size, long sinceContact, boolean done)`：`size >= 3`、`alive * 2 < size`（阵亡过半）、`sinceContact <= CONTACT_WINDOW`、`!done`，都满足才为真。
- `double[][] candidates(double cx, double cz, double tx, double tz)`：
  - 沿"敌人 → 班中心"方向退 `DIST` 格，依次试 0°、+30°、−30°、+60°、−60°；
  - 再在 `HALF` 格处试同样五个方向；
  - 共 10 个点，按顺序排好；敌人和班中心重合时以 +x 为方向。
- `int choose(double[][] cands, IntPredicate ok)`：返回第一个 `ok` 为真的下标，没有返回 −1。
- `boolean over(long since, double centroidToPoint)`：`centroidToPoint <= ARRIVE`，或 `since >= MAX_RUN`。

**`SoldierCover` 新增**（旧的 `find` 和 `covered` 不动）：
- `int[] fan(SoldierGround g, int x, int y, int z, double dirX, double dirZ, double rMin, double rMax, double tx, double tz, int[] used)`：
  - 搜索 (x, z) 四周 `rMax` 方框里**中心落在扇环内**的列：方向 (dirX, dirZ) 两侧各 45°，距离 [rMin, rMax]；
  - 每列先查同层，再查上下各一层；能站，并且 `covered(.., tx, tz)` 为真才算；
  - 遍历方框里的列，只对中心在扇环内的列做查询并计数；最多查 `FAN_CELLS = 80` 列（8–12 格、±45° 的扇环约 63 列，rMax 更大时才会碰到上限），`used[0]` 返回实际查询的列数；
  - 打分：离理想点（方向上 (rMin + rMax)/2 处）的距离，取最小。查完全部列再取最好的，不逐环提前退出；
  - `rMax < rMin` 时返回 null，`used[0] = 0`。
- `int[] ahead(SoldierGround g, int x, int y, int z, double dirX, double dirZ, double rMin, double rMax, double tx, double tz, int aheadX, int aheadZ, int[] used)`：先 `fan`；为 null 时再调老的 `find(g, aheadX, y, aheadZ, tx, tz, false, 0, 0)`。

**`SoldierSquad` 新增**（不存档）：
- 字段：`boolean tradeKnown`（交换点是真击杀者位置，由 `SiegeInfantry.down` 的 `known` 写入；复审 B）；`boolean forcePick`（守点结束后强制本轮重写全班 goal）；`int size`；`long smokeAt = MIN/2`；`int throwBy = -1`；`long throwFrom`；`double throwX, throwY, throwZ`；`boolean throwPending`；`boolean retreatDone`；`long retreatSince = MIN/2`、`holdUntil = MIN/2`；`double retreatX, retreatZ`。
- `boolean retreating(long now)`：`retreatSince` 起 `MAX_RUN` 内，且还没到点（到点由班级刷新置 `holdUntil`）。
- `boolean holding(long now)`：`now < holdUntil`。
- `boolean skipPick(long now)`：`retreating(now) || holding(now)`。
- `int leader(int[] members, int[] kinds, boolean[] alive)`：存活的非机枪手里编号最小的；全是机枪手时取存活编号最小的；没人活着返回 −1（审卡 r1 #7）。
- `int throwStep(long now, int member)`：投掷状态机（复审 E），返回 `HOLD_THROW = 0`（不是我 / 还没到时）、`RELEASE_NOW = 1`、`CANCEL = 2`：
  - `!throwPending || throwBy != member` → 0；
  - **先判超时**：`now - throwFrom > THROW_TIMEOUT` → 清 `throwPending`，返回 2（睡醒的投掷者不会扔过期的烟）；
  - 再判出手：`now >= throwFrom + RELEASE` → 清 `throwPending`，返回 1（**不写 `smokeAt`**）；
  - 否则 0。
  - `void released(long now)`：`smokeAt = now`。胶水在烟雾弹实体 `addFreshEntity` 成功后才调；`lob` 为 null 或生成失败时不调，这颗烟不占冷却（复审 r3 #2）。
- `mayMove`：新增 4 参数重载 `mayMove(member, kind, now, retreating)`；旧 3 参数版本保留并转调 `retreating = false`（`SoldierChecks.java:646-651` 在用；复审 G）。

**`SoldierShout`**：
- `urgent` 加上 `FALL_BACK`（紧急句，200 tick 一次）。
- `forState` 加 5 参数重载 `forState(before, after, member, mateWithin8, smoke)`：`smoke` 为真且进入 ADVANCE 时返回 `NONE`（这一跳不喊 MOVING，由投掷者喊 SMOKE）；旧 4 参数版本转调 `smoke = false`（复审 G：纯方法测试，不用 grep 源码）。`SMOKE` 仍是普通句。

### 3.2 胶水（服务端主线程）
**看**（`SoldierBrainGoal.lookEnemy` / `lookFriendly` / `addSoldiers`）：
- 所有可见性判断改成 `SoldierSmoke.sees(clear(...), () -> OpticalObscurants.transmission(l, eye, 点, OpticalChannel.TV))`：玩家、地面载具、空中载具、NPC 都一样。
- 射线配额不变；烟场查询不计入射线配额。

**烟幕**（只给敌兵，`SoldierBrainGoal`）：
- **触发**：双号成员这一 tick 从别的状态进入 `ADVANCE`，且 `tactic != null`、`aim != null`。
- **判断**：
  - 开阔格 = `openRun(world, 脚下, tactic)`。泛洪配额按格数扣（`SoldierPathBudget.flood`），扣不到就不放；
  - 投掷者 = `squad.leader(...)`（存活的非机枪手中编号最小的，可以是跃进者本人以外的任何人）。从 `body.group().mates(body)` 里按同班取；
  - 烟点 = `screenPoint(脚下, tactic, aim)`；
  - `want(开阔格, |aim − 烟点|, |投掷者 − 烟点|, now − squad.smokeAt)`。
- **定下来以后**：
  - 写班级数据：`throwBy = 投掷者编号`、`throwX/Y/Z = 烟点（落点高度取那里的地面）`、`throwFrom = now`、`throwPending = true`。
  - **这一次跃进不喊 MOVING，改由投掷者喊 SMOKE**：`calls()` 用 `forState(..., smoke = true)`；`squad.shout(SMOKE, now)` 成功后调投掷者的 `shout`（审卡 r1 #5）。
  - `smokeAt` 在真正出手时才记。
- **投掷者那边**（它自己的 goal，每 tick）：发现 `throwPending && throwBy == 自己` 时：
  - 姿态 THROW；**不开火**：`SoldierSense` 新增 `throwing`，在 `brain.step` **之前**置真，`step` 里视同不许开枪，不调 `gun.fire()`、不取射线（复审 D：守住 `SoldierSense:46-50`"没开的枪不扣任何东西"）；导航停住；朝向烟点；
  - 每 tick 调 `squad.throwStep(now, member)`：返回 1 时出手一次（`lob` 为 null 或生成失败就放弃，不调 `released`），成功后 `squad.released(now)`；返回 2 时打一行 debug；
    - 出手点 = 眼高 + 水平朝烟点前移 0.6 格；
    - `lob(水平距离, 落点地面 − 出手点高度)`；
    - 实体 `new SmokelauncherammogoEntity(SMOKELAUNCHERAMMOGO.get(), 投掷者, level)`：伤害 0、击退 0、`pickup = DISALLOWED`；
    - `ai_smoke_life = min(120, 飞行 tick + 4)`；`addFreshEntity`；
    - 整段包在 try/catch 里，失败打 warn，不静默吞掉；
  - 超时和出手的先后由 `throwStep` 定死（先超时后出手）。
  - 投掷者在睡眠早退（`SoldierBrainGoal:121-127`）之前调 `throwStep`，不会因为睡眠错过出手时刻（审卡 r1 #7）。

**撤退**（只给敌兵）：
- **判定**：在 `SiegeInfantry.objectives` 里，**放在 `patrolAndSearch` 和 `REPICK` 门槛之前**，每秒一次（审卡 r1 #3）。
  - 存活人数取本城同班还活着的；`size` 在 `SiegeInfantry.spawn` 成功后加 1；
  - `trigger(...)` 为真时：
    - 威胁点（复审 B）：`tradeKnown` 为真时用交换点 `tradeX/Z`（真击杀者位置）；否则取存活成员里 `threatAt()` 最大的那个 `threat()`。`threat()` / `long threatAt()` 是新增的 `SoldierBody` 默认方法（默认 null / `MIN/2`），敌兵覆盖为 goal 里 `seenOwn` 为真时的 `lastSeen`（自己亲眼看到的，不含 `duel()` 换进来的交换点）。两者都没有：不撤，置 `retreatDone = true`，打一行 debug；
    - 候选点用 `SoldierRetreat.choose(candidates, ok)`，`ok` = 区块已加载、地面能站、在城内（`sec.at >= 0`）。
  - 找到：
    - 写 `retreatX/Z`、`retreatSince = now`、`retreatDone = true`；
    - 班的 goal 和每个成员的 goal 改成撤退点加队形偏移；
    - 由离威胁最近的成员扔一颗烟，扔向"班中心朝威胁 6 格"处（不看 `want`，但同样受 `THROW_MAX` 和 `lob` 限制），走同样的投掷流程；
    - 由 `leader` 喊 `FALL_BACK`。
  - 找不到：只置 `retreatDone = true`，打一行 debug。
- **撤退中**（`squad.retreating(now)`）：
  - `objectives` 对这个班跳过 `patrolAndSearch` 和选点（`skipPick`）。到点或超时后 `holdUntil = now + HOLD`，守点期间同样跳过。
  - `holdUntil` 过后：`lastPick = MIN/2`、`forcePick = true`。`objectives` 里"同扇区且已有 goal 就跳过"（`SiegeInfantry:434`）在 `forcePick` 时不跳过；写完全班 goal 后清 `forcePick`。
  - 进入撤退时清空班的巡逻路线 `q.route`；守点结束由 `patrolAndSearch` 照常重建。
  - `SoldierSense` 新增两个标志（复审 A、r3 #1）：
    - `fallback` = `squad.skipPick(now)`（撤退途中和 30 s 守点都为真）：没有目标时**跳过 HUNT / ANGLE / PEEK / PATROL**，直接走 MOVE（goal 是撤退点）；goal 侧不做巡逻点覆盖；
    - `retreating` = `squad.retreating(now)`（只在撤退途中）：有目标时照常 ENGAGE，轮到本组时允许 ADVANCE，**包括机枪手和发射器兵**（审卡 r1 #2），`tactic` 朝远离威胁找。
    - 守点期间（`fallback` 真、`retreating` 假）有目标时按平常规则：机枪手和发射器兵不 ADVANCE，`tactic` 照常朝敌找。
  - goal 侧：`fallback` 时 `hunt = null`，不做巡逻点覆盖（`SoldierBrainGoal:165-170`）；守点期间 goal 就是撤退点，到了以后原地 MOVE 结束即站住；`retreating` 时 `tactic` 对所有兵种都算：`SoldierCover.ahead(方向 = 远离威胁, rMin 8, rMax 12, …)`，找不到就取朝撤退点方向 8 格内能站的格。
  - `SoldierSquad.mayMove` 加参数 `retreating`：为真时机枪手按 0 号组正常轮换。

**扇形前进**（双号成员，不在撤退时）：
- `tacticSpot` 里，离敌 `d ≥ AHEAD + 4`（10 格）时，调 `SoldierCover.ahead(方向 = 朝敌, rMin 8, rMax = min(12, d − 4), …, aheadX/Z = 原来前方 6 格那一点)`；`rMax < rMin` 时 `fan` 直接返回 null，回退到老 `find`。
- 两次查询共用这一次 `cover(now)` 配额。
- **算好的 `tactic` 在 ADVANCE 期间不再重算**（审卡 r1 #9），只在不是 ADVANCE 时随"看"刷新。

### 3.3 台架与录像
- 台架加编真源码 `eo/OpticalObscurants`、`OpticalSmokeField`、`OpticalSmokeVolume`、`OpticalChannel`，以及 `bread/entity/SmokelauncherammogoEntity`、`SmokelauncherammoentityEntity` 和它们的程序类；注册表替身只注册这两种实体。
  - 编不过就写清卡在哪个类，改用替身烟（替身仍调真 `OpticalObscurants.smoke`）。
- 驱动加三段：
  1. 班跨开阔地前放烟，然后在烟的掩护下交替跃进；
  2. 玩家（或友方兵）在烟后，敌兵丢失目标，朝最后位置压制；
  3. 敌方班减员过半 → "撤！"、扔烟、反向交替跃进到身后的掩体，守 30 s 后回去。
- 台架在烟团登记时打一行 `[Soldier] smoke registered at x y z`（只在台架的替身或日志里，不改 `eo/*`）。
- 录像放 `tools/ai/soldier/realgame/video/4b1-*.mp4`，每段 10–30 s，≤ 5 MB，中文字幕。

### 3.4 不做 / 改动声明
- 指挥部下撤退令：战役没有这种命令，要改 `campaign/siege`，不在本卡范围。
- PL-022 #10 的"最后一人丢烟"改成"离威胁最近的人在撤退开始时扔一颗烟"：最后一人是谁要等撤完才知道，那时烟已经没用了。
- PL-022 #2 落点后的 CROUCH 表演不做：落点后转入 ENGAGE 举枪（AIM），和现在一样。
- 友方兵的放烟和撤退留给 4D2b。
- 手雷、清房、倒地、拖拽归 4C；贴墙、林带、战壕归 4B2。
- 不加物品或新实体；THROW 姿态的美术归 4F，本卡用降级画法。
- 不改热成像对烟的透过率：所有兵都用 TV 通道。

## 4 验收（不许删改）
1. **挡烟**：
   - `blocks`：0.09 判挡住，0.1 判不挡；
   - `sees`：`clear` 为假时不调透光率（计数器为 0），为真时调一次；
   - 变异体："不判 `clear` 就调透光率"、"去掉烟判断"、"阈值改成 `<=`"都要被杀；
   - 录像第 2 段：日志里这名兵的目标从有变无，`P` 行状态转压制或搜寻。
2. **开阔格**：
   - 10 格开阔直线（起点不算、终点算）得 10；
   - 中间 3 格有屋顶时得 7；
   - 起点和终点同一格得 0；
   - 对角线 (0,0)→(5,5) 按 Bresenham 走，得 5。
3. **放烟条件**：`want` 四个条件逐个置反都返回假，全满足返回真；距上一颗 1199 tick 返回假，1200 返回真。
4. **弹道**：
   - 期望值由卡外独立脚本按同一物理算出（速度 / 飞行 tick），实现结果速度误差 ≤ 0.01、tick 误差 ≤ 1：
     - 5 格：−2 → 0.419 / 15.7；0 → 0.515 / 12.5；**+2 → null**（最近落点约 5.4 格）；
     - 10 格：−2 → 0.669 / 20.1；0 → 0.750 / 17.7；+2 → 0.875 / 15.0；
     - 15 格：−2 → 0.865 / 23.7；0 → 0.936 / 21.7；+2 → 1.030 / 19.5；
     - 20 格：−2 → 1.032 / 26.9；0 → 1.096 / 25.1；+2 → 1.174 / 23.2；
     - 25 格：0 → null（需 1.240 > 1.2）；+2 → null（需 1.309）；
   - 变异体："落点不要求下降段"（会把 5 格 +2 算成有解）要被杀。
5. **扇形找掩体**：
   - 掩体在扇形内 10 格处：返回它；
   - 只有扇形外（60°）有掩体：返回 null；
   - 8–12 格时 `used[0]` 等于扇环内列数（测试里手数）；rMax = 20 时 `used[0] == FAN_CELLS`；
   - `rMax < rMin` 时返回 null、`used[0] = 0`；
   - `ahead`：`fan` 为 null 时返回老 `find` 的结果；
   - 变异体："去掉角度限制"、"`ahead` 去掉回退"。
6. **撤退触发**：
   - 4 人班剩 1 人、200 tick 内有接触：真；剩 2 人：假；
   - 2 人班：假；已撤过：假；接触在 201 tick 前：假。
7. **撤退点**：
   - `candidates` 第 0 个在正后方 24 格；
   - `choose`：正后方不合格时取 +30°；10 个都不合格返回 −1；
   - 敌人和班中心重合时，方向取 +x。
8. **撤退中的行为**（大脑 + 班级，离线模拟）：
   - `fallback` 为真、没有目标时，大脑走 MOVE，不进 HUNT / ANGLE / PEEK / PATROL（各给一个"不撤退时会进"的对照）；
   - 有目标、轮到本组时，机枪手和火箭筒兵能进 ADVANCE（不撤退时不能）；
   - `mayMove(机枪手, retreating=true)` 轮到 0 组时为真；
   - `skipPick` 在撤退和守点期间为真，`holdUntil` 之后为假；
   - `leader`：机枪手 0 号活着、步枪 1、3 号活着时选 1；只剩机枪手时选它；全死返回 −1。
   - **守点期间**（`holding` 为真、`retreating` 为假），`sense.fallback`（= `skipPick`）为真；有过期 `lastSeen`、班有巡逻路线时，大脑仍走 MOVE，不进 HUNT / PATROL（复审 A）；有目标时机枪手不进 ADVANCE，`tactic` 不朝后找（r3 #1）；
   - `forcePick`：守点结束后为真，扇区不变且已有 goal 时本轮仍重写 goal（班级刷新的离线模拟）；
   - `throwStep`：不是投掷者 → 0；`throwFrom + 5` → 0；`+6` → 1 且 `smokeAt` **不变**；之后 `released(now)` 才写入 `smokeAt`；`+41` 才第一次调 → 2 且 `smokeAt` 不变（先超时后出手）；出手后再调 → 0。
   - 威胁点：`tradeKnown` 为假时不用交换点；`threat()` 不返回 `seenOwn` 为假的位置；两者都没有时不撤、`retreatDone` 为真。
9. **喊话**：
   - `FALL_BACK` 是紧急句：不受普通句 60 tick 间隔限制，200 tick 内不重复；
   - `forState(before, ADVANCE, 双号, false, smoke = true)` 返回 NONE，`smoke = false` 时返回 MOVING；旧 4 参数版本结果不变。
10. **回归**：
    - 原有各段离线测试全过，旧变异体全杀；
    - 新变异体全杀，至少包括：阈值 `<=`、`want` 去掉间隔、撤退不跳过选点、`fan` 去掉角度、撤退时机枪手不动、`trigger` 改成 `<=`、`throwStep` 先出手后超时、`sense.fallback` 只取撤退途中、守点期间机枪手能 ADVANCE、`throwStep` 出手即写 `smokeAt`、`lob` 不要求下降段；
    - 新测试在基线代码上失败（贴输出）。
11. **录像**（真客户端）三段，每段 10–30 s、≤ 5 MB，中文字幕。日志里要有：
    - `shout smoke`；
    - 烟雾弹实体生成；
    - 台架打的 `smoke registered` 行；
    - `shout fall_back`；
    - 撤退点坐标。
    做不到的写清卡在哪个类、哪个依赖。
- 游戏内检查项（交整合卡清单）：
  - 完整 jar 进被围城：开阔街口兵跃进时丢烟；
  - 玩家自己丢烟后兵看不见他；
  - 坦克放烟后 RPG 兵打不到坦克；
  - 打掉一个班的大半后，剩下的人喊"撤！"退到后面，30 s 后回来；
  - spark：同场景 ≤ 4A 基线 × 1.10。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：实现 c405793b6 → 纯化 / 测试 47dbe1f67 → 出手点 26616767f → 录像见本段末提交（`feat/soldier-3`）
- [x] 编译：容器无 Gradle、无 Create/CBC 依赖，**未做整包编译**。做了两种检查：
  - 用 `compile.sh` 带 `-sourcepath src/main/java` 编 `campaign/soldier/*.java`：soldier 包 0 个错误，其余 3852 个错误都是缺 Create/CBC 依赖、出在别的包；
  - 真机台架（`build.sh.txt`）把 soldier 包、真 `eo/Optical*` 和替身一起编过并跑通。
  合线前由整合会话做整包 `reobfJar`。
- [x] 测试：`python3 tools/ai/test_soldier_rules.py` 16014 条通过 0 失败；变异体全部杀死（新增 4B1 21 个，旧的 2 个因 `!s.throwing` 改了锚点、已同步）；pre-S8 回归照旧失败。
  - 没列的变异体：`land()` 里"没升到 dy 就提前返回 null"这一行，删掉后 400 tick 循环照样返回 null，属于等价变异。
- [x] 新测试在基线 3bdef7b1f 上失败：`soldier4b1` 段编译不过，122 个错误，例如 `symbol: variable throwPending / location: variable t of type SoldierSquad`，rc 2。
- [x] 无吞异常：`SoldierSmokeThrow.toss` 的 catch 打 warn；新增状态都在 `SoldierSquad` 上，随 `SiegeInfantry.SQUADS` 清；`SiegeSoldier.seen` 随实体走。
- [x] 协议 / 存档键 / 注册 ID：未改。`ai_smoke_life` 沿用烟雾弹现有的持久数据键。
- [x] 与整合线冲突：`git merge-tree origin/integrate-20261014(7fbac5b7d) HEAD` 只有两个 lang 文件冲突，都来自尚未合线的 4D2a。4B1 本身不改 `src/main/resources`（`git diff --stat 3bdef7b1f HEAD -- src/main/resources` 为空）。
- [x] 不变量：都是顶层类；只读已加载区块（`SoldierWorld`、`getChunkNow`）；没有新网络包；服务端主线程；兵只在真实世界。

## 6 结果（执行者填）
**实现**：
- 新增 `SoldierSmoke`、`SoldierRetreat`（纯规则）和 `SoldierSmokeThrow`（投烟胶水）。
- `SoldierSquad`：投烟时钟 `throwStep` / `released`；撤退时钟 `startRetreat` / `fallStep` / `samePick`；`leader`；4 参数 `mayMove`。
- `SoldierCover.fan` / `ahead`，`SoldierShout`（`FALL_BACK` 紧急句、5 参数 `forState`），`SoldierSense`（`fallback`、`retreating`、`throwing`），`SoldierBrain`（守点和撤退的分支、投烟时不开火）。
- `SoldierBrainGoal`：看的时候过烟场；`nextTactic` / `retreatSpot` / `planSmoke` / `leader` / `throwStep`。
- `SiegeInfantry.fallBack`，`size` 计数，`tradeKnown`，`SoldierBody.ownSighting` / `threat` / `threatAt`。

**和卡的偏差**（都是小改动，留给代码审查判断）：
1. 出手点改成眼高 + 0.6、水平前移 0.6（卡里写的是眼高）。真机证据：第一轮里，跃进兵从投掷者面前斜穿过去，烟弹在投掷者前方 1.5 格撞上他，烟在跃进路线上炸开，没挡到敌人（`smoke registered at 0 -59 7`，计划落点是 -2.6, -0.5）。改后三次投烟都落在计划点（`hit block -3, -61, -1`）。
2. `leader` 的参数是 `boolean[] mg`，卡里写的是 `int[] kinds`，判断口径相同。
3. 撤退点除了"能站"，还要求和班中心高差 ≤ 4，免得选到屋顶上。
4. RPG 打"最后见到的位置"的那条射线（`shell`）不过烟场：朝最后位置打本来就是"看不见时压制"。

**真客户端录像**（`tools/ai/soldier/realgame/video/4b1-*.mp4`，台架 `SCENE=smoke`，剪辑 `cut_smoke.py`）：
- ① `4b1-1-smoke-bound.mp4`，25 s，2.0 MB：跃进兵要跨 9 格开阔地。日志顺序是 `smoke planned by 388 for 389`、`smoke thrown`（速度 0.62、19.5 tick）、`smoke registered at -3 -60 -1`。烟落在跃进路线和玩家之间，跃进兵在烟后冲到矮墙。
- ② `4b1-2-player-smoke.mp4`，18 s，1.7 MB：玩家自己的烟在中间炸开。之后 1 s 内全员丢失目标（P 行没有 `aim`），转去搜寻最后见到的位置（`hunt`）。
- ③ `4b1-3-fall-back.mp4`，24 s，1.3 MB：6 人班被打掉 4 人。紧接着是 `shout fall_back`、`falls back to 0 23 (alive 2/6, threat -8 -14, smoke by 1)`，烟落在班和玩家之间。全班退约 22 格，机枪手也撤。6 s 后 `holds`，30 s 后 `leaves`，回原扇区。中间守点的一段剪掉了。
- 日志：`4b1-smoke-test.log.txt`（驱动日志，P 行每 2 s 一条），`4b1-smoke-events.log.txt`（烟和撤退事件，玩家名已去掉）。

**替身**：
- 烟雾弹实体是台架替身：构造、引信、撞方块和实体起爆都和真的一样，但用原版粒子画烟。烟场是真的 `OpticalObscurants`。
- 真烟雾弹依赖物品、粒子、音效、VS 安全、火焰几个类，编不进台架。
- 所以"真烟雾弹在游戏里的样子"和"撞 VS 船的处理"还待游戏内验证。

**运行待验**（交整合卡）：第 4 段游戏内检查项全部，以及 spark 性能。
**已知**：③ 里幸存的两人到点后就站着守，看不出"反向交替"，这是 4 人 / 6 人班阵亡过半后人太少的结果，第 7 段已写。

## 7 风险与未知
- **难度变化（用户 11-18 已全部同意，经整合会话转达）**：
  1. 烟挡视线：玩家丢烟后，兵看不见烟后的人。对玩家变容易，和坦克一致。
     - 审卡 r1 #11 补充：也挡对载具和飞机的视线，玩家坦克放的烟会让 RPG 兵打不到它。用户同意的"烟挡视线"按此理解，交付时再向用户说明一次。
     - **用户 11-18 确认（整合会话转达）**：两样都要，一是挡兵打载具和飞机，二是敌方放的烟也挡友方兵。烟的规则对谁都一样，和坦克 AI 一致。实现就是这样，不用改。
  2. 兵会放烟：烟掩护随后十几秒里的跃进，玩家更难打中。对玩家变难。
  3. 撤退：阵亡过半（存活 × 2 < 编制）的班会退走，守 30 s。对玩家变容易，城里的抵抗会断续。
  4. 扇形跃进：落点更远（8–12 格），推进更快。对玩家略变难。
- **性能**：
  - 烟场查询每次新建 `HashSet`，只在视线射线已经通过时才调；
  - 最多和射线配额一样，每 tick 48 次；
  - `tacticSpot` 在 ADVANCE 期间不重算；扇形搜索 ≤ 80 列，每列 ≤ 3 层 × 约 6 次方块读，单次最多约 1440 次（复审 F 的估算口径）；和老 `find` 共用一份掩体配额（每 tick 的调用次数）；
  - 需要 spark 复核。
- 烟雾弹撞到实体就炸：出手点在眼前 0.6 格，可以减少弹道上有自己人时提前炸开，但不能杜绝。
- CZ-G 反攻班的班级数据每秒被删（4A 已知），这些班不会撤退、不放烟。
- 撤退点要求在城内；城边上的班可能 10 个点都不合格，那就不撤。
- 台架替身没有模拟真烟雾弹的两点（代码审查 r1）：在 VS 船体范围内无物理穿过（烟落在载具附近时可能穿过船体）；在海平面 + 0.35 以下立即起爆。都留到游戏内验证。
- `lob` 不查弹道上的方块：投掷者和烟点之间有墙时，烟雾弹会撞墙在附近炸开（复审疑问）。出手点只偏 0.6 格，不做弹道射线检查（每次投掷几十次方块读，不值）。
- 4 人班阵亡过半后只剩 1 人，"反向交替跃进"实际是单人跃进；录像第 3 段由台架驱动刷 6 人班（剩 2 人时撤）；做不到就如实写字幕"仅剩一人"。
- 用户同意的"烟挡视线"是否包括"挡 RPG/防空打载具、飞机"和"敌兵的烟挡住玩家自己的兵"：复审认为超出原话，**开工前请整合会话向用户确认**，不等交付。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
**审卡 r1（Opus 5.5 子会话，最高强度，11-18）：驳回**。12 条和事实更正已在 r2 改入（见第 1–4、7 段），待复审。原意见如下：不用改代码，轮到 4B1 时按下列各条改卡：
1. **阻断**：撤退中的兵不会"按 MOVE 走向撤退点"。
   - HUNT 排在 MOVE 前，兵会朝最后见到敌人的位置走；接触断 60 tick 后，巡逻逻辑把 `atGoal` 置真，兵会回原扇区。
   - 改法：`SoldierSense` 加 `retreating`，撤退和守点期间跳过 HUNT/ANGLE/PEEK/PATROL；巡逻点覆盖和 `patrolAndSearch` 也跳过。
2. **高**：撤退时给 `mayMove` 加参数是死代码。ADVANCE 本来就排除机枪手和发射器兵，这几类兵会被丢在原地。
   - 改法：撤退时允许它们进 ADVANCE，并给它们算退点。
3. **高**：守点结束后回不到正常选点。原因是选点循环在"同一扇区且已有 goal"时直接跳过，而且受 REPICK=200 门槛限制。
   - 改法：撤退判定放在 REPICK 门槛之前；`holdUntil` 过后重置 `lastPick`，强制重写全班 goal。
4. **高**："先放烟再跃进"时序不成立。跃进 20–25 tick 就跑完；烟要飞约 28 tick，落地后还要 45 tick 才长满。
   - 改法：在 ENGAGE 阶段先扔，跃进者等烟落地约 20 tick 后再跃进；或者改 §1 文案。
5. **高**：
   - 同一 tick 先喊了 MOVING（普通句），60 tick 内 SMOKE 会被拒；
   - `say()` 是跃进者在喊，不是投掷者。
   - 改法：这次跃进用 SMOKE 替代 MOVING，喊话改走 `SiegeInfantry.call`。
6. **中**：落在胶水里的验收（视线、回退、`retreatDone`、跳过选点）不能离线测。
   - 改法：定死纯方法 `SoldierSmoke.sees(clear, DoubleSupplier)`、`SoldierCover.ahead`、`SoldierRetreat.choose`、`SoldierSquad.skipPick`，胶水只留一行调用。
7. **中**：投掷者问题。
   - 0 号永远是机枪手，班长死后没定义谁接替；
   - 投掷期间开火、移动、朝向照常，会覆盖 THROW 姿态；
   - 出手条件用 `==` 判，遇到睡眠早退会错过。
   - 改法：班长定为存活编号最小的非机枪手；THROW 期间不开火、停导航；出手条件改成 `>=`，超时清空。
8. **中**：`contactX/Z` 可能不是跃进者正在打的人；PL-022 的"对方在看这片"被换成"接触新鲜"，卡里没声明。
   - 改法：用跃进者自己的 `aim`，在 §3.4 写明这个替换。
9. **中**：扇形找掩体有几处没写清：
   - 外径要取 min(12, d−4)；
   - `FAN_CELLS` 计的是什么要定义；
   - 打分方式和"逐环提前退出"矛盾；
   - 计数器要有出参；
   - `tacticSpot` 每次 look 都会调，开销约翻倍。
10. **中**：`lob` 按 tick 离散，落点会跳约 0.8 格。
    - 改法：最后一 tick 用线性插值；统一出手点偏移。
11. **中**：难度清单漏了"烟也挡 RPG 和肩扛防空的视线"；"阵亡过半"和 `alive*2<=size`（恰好一半就撤）不一致。
12. **低**：
    - `openRun` 的口径没写死；
    - 旧的 `sawEnemy` 重载已没人调用；
    - §4.11 措辞不清；
    - "最后一人丢烟"被改成"最近的人丢烟"、跃进落点后的 CROUCH 表演，这两处没在 §3.4 写明。

事实更正：
- 烟团长满约 45 tick，不是 3 s；
- 看的周期是 5/10/20 tick，不是 1–3 tick；
- TV 通道视线要在烟里穿过约 5.1 格，透光率才低于 0.1。

**复审 r2（Opus 5.5 子会话，11-18）：有条件通过**。必须改卡 A（守点期间大脑行为未定义）、B（撤退方向会用到死者自己的位置）、C（`lob` 落点判定未定义，验收 4 的 5 格 +2 做不到）；实现时改 D（禁火须在 step 之前）、E（投掷状态机纯化、先超时后出手）、F（扇形开销口径）、G（`mayMove`/`forState` 保留旧重载、不用 grep 合同）；事实两处（移速、goal 也在 spawn 写）。r3 已全部改入第 2、3、4、7 段；疑问"用户同意范围"转整合会话确认。

**r3 差异核对（同一审卡子会话）**：A–G、事实、lob 期望值（独立复算 9 格一致）到位；仍需 2 条：守点期间遇敌会继续后撤（拆成 `fallback` / `retreating` 两个标志）；`throwStep` 出手即写 `smokeAt` 与放弃冲突（改为 `released(now)` 在实体生成成功后写）。另 `threat()` 比新旧需 `threatAt()`。r4 已改入；审卡者明确这两条改完核对差异即可。

**r4 差异核对（审卡子会话，11-18）：通过**。两条和 `threatAt` 到位，无新问题。流程备注（审卡者提出，接受）：r4 提交时卡头已预写"审卡通过"，且纯规则类在审卡通过前已提交；以后审卡结论只在审卡者给出后写入，代码在审卡通过后再提交。

**代码审查 r1（Opus 5.5 子会话，11-18）：有条件通过**。r1 意见与处理：
- **必须改的三条**，已改：
  1. 中 1：投掷者在出手前死掉，`throwPending` 会卡死，这个班以后不再放烟。现在加了 `SoldierSquad.pending(now)`，超过 40 tick 视为作废；planSmoke 和 fallBack 改用它；补了测试和变异体。
  2. 中 2：`SoldierSmokeThrow` 原先 catch Throwable 只打 toString。改成 catch RuntimeException，把异常作为日志最后一个参数，打出堆栈。
  3. 中 3："守点期间 tactic 不朝后找"没有测试。现在 nextTactic 的选择抽成纯方法 `SoldierRetreat.tacticMode`，补了测试和变异体。同条其余几项只靠读代码确认、没有测试：巡逻点覆盖跳过（`!fallback`）、`threat()` 只取亲眼看到的位置、没有威胁点就不撤。
- **建议改的三条**，也改了：
  1. 低 4：头顶第 2 格是实心方块时，出手点改回眼高。
  2. 低 5：撤退超时那一刻有 1 个 tick 的空档。现在 `skipPick` 在已开始撤退、还没写守点时间时也为真，补了测试。
  3. 低 6：只用 200 tick 内、且确认是击杀者的交换点（`SoldierRetreat.tradeFresh`），补了测试和变异体。
- **疑问**：班长可能就是跃进者本人。现在定为投掷者不包括跃进者本人（`leader(false)`），找不到别人就不放烟。
- **替身和真实体的差别**，记入第 7 段：真烟雾弹在船体范围内无物理穿过；真烟雾弹在海平面 + 0.35 以下立即起爆，超平坦台架的地面在 y≈−60，用真实体会出手就炸。都留到游戏内验证。

**代码审查 r2（复审差异 847666f4b..7d3d3e931）：通过**。

r1 的 6 条和那条疑问都已修好，没有引入新问题。
- 测试：离线测试 16020 条通过；新增的 5 个变异体和改了锚点的 1 个全部被杀。执行方另跑了一遍完整变异体，也全部被杀。
- 遗留 3 条，都是低，审查者不要求改：
  1. `tacticMode` 收的布尔值来自一行胶水调用 `squad.retreating(now)`，如果误写成 `skipPick`，离线测试抓不到；
  2. 删掉 `tradeFresh` 里的 `sinceTrade >= 0` 不会被测出来。实际上不会出现负值，这是一个无害的防御条件；
  3. `leader(boolean self)` 现在只有 `false` 一种调用，参数是多余的。

**状态：代码审查通过，待合线。** 本卡不部署；第 4 段的游戏内检查项交给整合会话。
