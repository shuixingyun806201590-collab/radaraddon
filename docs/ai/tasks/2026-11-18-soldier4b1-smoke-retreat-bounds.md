# SOLDIER-4B1 烟幕、撤退、扇形找掩体跃进（PL-022 第二张）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（审卡中）；排在 4A-S 动作顺滑、双方小队互打之后再开工（整合会话 11-18 转达用户顺序）
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md) 第 3 段 #2 #4 #10。PL-022 的 4B 拆成两张：
  - **4B1（本卡）**：烟幕、撤退、扇形找掩体跃进。
  - **4B2**：贴墙 #6、林带/战壕路线 #13、沿战壕跃进 #17、战壕格判定。这几项共用"沿某类格子串路点"，放一张写。
  - 整合会话 11-18 转达：按 PL-022 顺序做 4B（烟幕、贴墙、撤退），流程照旧，要出一段真客户端录像。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`；能用 `tools/ai/soldier/realgame/` 台架在容器里起真客户端录像。
- 审查：审卡与代码审查都用 Claude Opus 5.5 子会话（审卡最高强度，代码高强度），不是执行会话。
- 基线：`origin/integrate-20261014@9af8ef76c` ｜ 分支名：`feat/soldier-3`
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
- **烟幕**：班里有人要跃过 ≥8 格开阔地，而且玩家刚在看这片时，班长先喊"放烟！"，朝跃进路线和玩家之间丢一颗模组现有的烟雾弹，再跑。
- **烟挡视线**：烟里或烟后的玩家，敌兵看不见（玩家自己放的烟、坦克的烟、兵丢的烟都算）；只能朝最后见到的位置压制。
- **撤退**：一个班在交火中阵亡过半，喊"撤！"；最靠近玩家的人丢一颗烟，全班反向交替跃进，退到身后约 24 格的掩体，在那里守 30 s，再回到正常选点。
- **扇形找掩体跃进**：前进跃进的落点从"正前方 6 格附近的掩体"改成"前进方向 ±45° 扇形里 8–12 格处最近的掩体"；找不到再用老办法。撤退时同一套扇形朝后找。

## 2 已证事实（基线 9af8ef76c）
**烟场**（只读调用）：
- `OpticalObscurants.transmission(ServerLevel, Vec3 a, Vec3 b, OpticalChannel)`（`eo/OpticalObscurants.java:37`）。
  - 返回 `exp(-Σ光学厚度)`；端点不是有限数就返回 0（`eo/OpticalSmokeField.java:28-43`）。
  - 有 64 格的 XZ 网格索引，每 16 m 取一次样，只做附近烟团的球体测试；每次调用新建一个 `HashSet`。只在服务端主线程用（`LEVELS` 是普通 `IdentityHashMap`，`:14`）。
- `OpticalChannel` 只有 `TV, THERMAL, LASER`（`eo/OpticalChannel.java:4`）；TV 就是可见光。
- 烟团：半径 8，中心在烟团实体上方 2 格，持续 320 tick（16 s）；3 s 内从 25% 长到满，最后 2 s 变淡（`OpticalObscurants.java:16-22`，`OpticalSmokeVolume.java:9-21`）。
- 已有读者：坦克 `ai/ground/GroundOpticalSight.java:38` 用 TV 通道，`transmission < 0.1`（`BLOCK`，`:16`）算挡住；EO 站在 `eo/OpticalVisibilityService.java:106`。**士兵包目前不读烟场**（`campaign/soldier/` 里查不到 optical / smoke）。

**烟雾弹**（只读调用）：
- **没有手投烟雾弹**。现有的是 `SmokelauncherammogoEntity extends AbstractArrow`，注册名 `MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO`（`bread/init/MianbaosModernwarfareModEntities.java:198-200`）。
  - 有构造 `(EntityType, LivingEntity shooter, Level)`（`bread/entity/SmokelauncherammogoEntity.java:45`），任何 `LivingEntity` 都能当发射者。
- 什么时候炸：撞到实体（`:86`）、撞到实心方块（`:99`）、或者 `tick()` 引信到点（`:114-123`）。
  - 引信默认 25 tick；持久数据里设了 `ai_smoke_life` 就取 `clamp(ai_smoke_life, 4, 120)`。
- 炸开以后：`SmokegrenadeexplodeProcedure`（`bread/procedures/SmokegrenadeexplodeProcedure.java:22-51`）放一个烟团实体，调 `OpticalObscurants.smoke` 登记进烟场。
- AI 发射的现成写法：`ai/ground/GroundSmokeWorld.java:50-62`：
  - 伤害 0、击退 0、静音、`pickup = DISALLOWED`；
  - `shoot(dir, 速度, 散布)`；`ai_smoke_life` 设为飞行时间；`addFreshEntity`。
  - 弹道解算 `solve/range`（`:74-96`）按原版箭的步进算：位置 += v，v ×= 0.99，v.y −= 0.05。它是包私有，士兵包不能直接调。

**撤退**：
- 战役里**没有撤退命令**。`CampaignSiegeInfantryOrder` 只有"刷一个班去某扇区"；`SiegeDirector` 的命令种类里也没有撤退（`campaign/siege/SiegeDirector.java:13`）。
- 喊话 `SoldierShout.FALL_BACK = 14`、`SMOKE = 12` 已在 4A 预留（`SoldierShout.java:15`）；翻译键已有（en_us "Fall back!"，zh_cn "撤！" / "放烟！"）。
- `SoldierBrain.RETURN` 是"探头后回原位"，不是撤退（`SoldierBrain.java:179-180`）。

**跃进**：
- `tacticSpot`（`SoldierBrainGoal.java:345-359`）：
  - 单号成员去目标侧翼 10 格；
  - 双号成员在前方 6 格处调 `SoldierCover.find`（半径 6、≤170 格），用掩体配额 `SoldierPathBudget.cover`。
- 跃进状态 `ADVANCE`（`SoldierBrain.java:170-171`）有几道门槛：
  - 机枪手和发射器兵不跃进；
  - 要求 `s.mayMove`、`s.tacticPoint`、ENGAGE 满 40 tick、`advanceRest == 0`；
  - 一次最多跑 60 tick。
- `SoldierSquad.mayMove`（`SoldierSquad.java:104-108`）：脱离接触时人人能动；接触中机枪手不动，两个火力组每 100 tick 轮换。

**班级数据**：
- `SoldierSquad` 不存档（敌兵不存档）。在 `SiegeInfantry.spawn`（`:537`）用 `computeIfAbsent` 建，没有记班的人数。
- 扇区选点循环在 `SiegeInfantry.java:405-440`：`SoldierObjective.pick` 选中后，覆盖 `q.goalX/Z` 和每个兵的 `goalX/Z`。

**姿态**：`SoldierPose.THROW = 8`，持续 `THROW_LEN = 18`；4F 交付前降级画 AIM（`SoldierPose.java:11,16,19`）。

## 3 设计（定死）
### 3.1 新顶层纯规则类（`campaign/soldier/`，纯 Java，可离线测）
- `SoldierSmoke`：
  - `BLOCK = 0.1`：透光率低于它算挡住，和坦克同一个阈值。
  - `OPEN_RUN = 8`、`THROW_MAX = 20`（格）、`SQUAD_GAP = 1200`（每班两颗烟至少隔 60 s）、`SCREEN = 5`。
  - `boolean blocks(double transmission)`：返回 `transmission < BLOCK`。
  - `int openRun(SoldierGround g, int x0, int y0, int z0, int x1, int z1)`：从起点到终点逐格走直线，地面高度按起点 y ±1 找能站的格，统计 `open()` 为真的格子数。
  - `double[] screenPoint(double px, double pz, double tx, double tz, double ex, double ez)`：跃进线段 P→T 的中点，朝敌人 E 方向挪 `SCREEN` 格。
  - `boolean want(int openRun, boolean contactFresh, double enemyToScreen, double throwerToScreen, long sinceLast)`：开阔格 ≥ `OPEN_RUN`，接触新鲜，敌人离烟点 ≤ 64，投掷者离烟点 ≤ `THROW_MAX`，距上一颗 ≥ `SQUAD_GAP`。
  - `double[] lob(double dist, double dy)`：手投弹道，俯仰 35°，原版箭步进，二分速度。返回 {速度, 飞行 tick}；速度上限 1.2 格/tick，超出就返回 null。
- `SoldierRetreat`：
  - `DIST = 24`、`HOLD = 600`（到点后守 30 s）、`MAX_RUN = 600`（最长退 30 s）、`CONTACT_WINDOW = 200`。
  - `boolean trigger(int alive, int size, long sinceContact, boolean done)`：`size >= 3`、`alive * 2 <= size`、`sinceContact <= CONTACT_WINDOW`，而且这个班还没撤过（`!done`）。
  - `double[][] candidates(double cx, double cz, double tx, double tz)`：沿"敌人 → 班中心"方向退 `DIST` 格，依次试 0°、±30°、±60°；再试半程 12 格的同样五个方向。共 10 个点，按顺序取第一个能站、在城内、区块已加载的点。
  - `boolean over(long since, double centroidToPoint)`：到点（≤ 6 格）或超过 `MAX_RUN`。
- `SoldierCover.fan(SoldierGround g, int x, int y, int z, double dirX, double dirZ, double tx, double tz)`：在 `SoldierCover` 里加的新静态方法，旧的 `find` 不动。
  - 搜索范围：以 (x, z) 为原点，方向 (dirX, dirZ) 两侧各 45°，距离 8–12 格的扇环。
  - 按距离由近到远一圈圈搜，每格先查同层，再查上下各一层；最多查 `FAN_CELLS = 200` 格。
  - 只要能站，并且 `covered(.., tx, tz)` 为真。
  - 打分：离理想点（方向上 10 格）的距离，取最小；找不到返回 null。

### 3.2 胶水（`SoldierBrainGoal` / `SoldierSquad` / `SiegeInfantry`，服务端主线程）
**`SoldierSquad` 新字段**（不存档）：
- `int size`：在 `SiegeInfantry.spawn` 里 `addFreshEntity` 成功后加 1。
- `long smokeAt = MIN/2`、`int throwBy = -1`、`long throwUntil`、`Vec3 throwAt`：投掷者、投掷姿态结束 tick、投向。
- `double contactX, contactZ`：在 `sawEnemy` 里同时记下接触点（新增重载 `sawEnemy(now, x, z)`；旧的 `sawEnemy(now)` 保留）。
- `boolean retreatDone`、`long retreatSince = MIN/2`、`long holdUntil = MIN/2`、`double retreatX, retreatZ`。
- `boolean retreating(long now)`：`retreatSince` 起 `MAX_RUN` 内、且还没到点。

**看（`look`）挡烟**：
- 对人、对地面载具、对空的视线，在 `clear(...)` 为真之后，再加一次 `!SoldierSmoke.blocks(OpticalObscurants.transmission(l, eye, 目标点, OpticalChannel.TV))`。
- `clear` 为假时不调烟场，省开销。
- 射线配额不变，烟场不计入射线配额。

**烟幕**：
- 触发点：双号成员进入 `ADVANCE`（状态从别的变成 ADVANCE），而且 `tactic != null`。这一刻在它的 goal 里判一次 `SoldierSmoke.want(...)`：
  - 开阔格数由 `openRun(world, 自己脚下, tactic)` 统计，泛洪配额扣格数（`SoldierPathBudget.flood`），扣不到就这次不放；
  - 敌人点用 `squad.contactX/Z`；
  - 投掷者选班长（0 号，活着）；班长离烟点超过 `THROW_MAX` 时，改选离烟点最近、活着、不是跃进者本人的成员。
- 定了以后写进班级数据：`throwBy`、`throwAt`、`throwUntil = now + THROW_LEN`、`smokeAt = now`。然后通过 `say(squad, SMOKE)` 由投掷者喊话：喊话走投掷者自己的 `body.shout`。
- 投掷者的 goal 下一次 tick 时：发现 `throwBy == 自己 && now < throwUntil`，就把姿态设为 THROW、朝向 `throwAt`。
  - 在 `throwUntil - THROW_LEN + 6` 那一 tick 出手（只出手一次，用 `throwAt != null` 守住，出手后置 null）：
    - 从眼高起抛；`lob(水平距离, 落点地面 − 眼高)`；
    - 实体 `new SmokelauncherammogoEntity(SMOKELAUNCHERAMMOGO.get(), 投掷者, level)`，伤害 0、击退 0、`pickup = DISALLOWED`；
    - `ai_smoke_life = min(120, 飞行 tick + 4)`：落地撞方块就炸，不在半空炸；
    - `addFreshEntity`，整段包在 try/catch 里，失败打 warn，不吞成静默。
- `lob` 返回 null（太远）就不扔，也不记 `smokeAt`。

**撤退**：
- 判定在 `SiegeInfantry` 每秒一次的班级刷新里（和选目标同一个循环、同一个频率），不放在每兵每 tick。
  - 存活人数取 `SiegeInfantry.of(town)` 里同班还活着的。
  - `trigger(...)` 为真时，按 `candidates` 顺序找第一个合格点（地面高度用已有的 `ground(...)`，能站用 `SoldierWorld.standable`，在城内用 `sec.at(x, z) >= 0`，区块已加载）。
  - 找到：`retreatX/Z` 设为该点，`retreatSince = now`，`retreatDone = true`；班和每个兵的 `goalX/Z` 改成该点加队形偏移（`SoldierSquads.offset`）。然后：
    - 离 `contactX/Z` 最近的成员当投掷者，向 "班中心朝敌方 6 格" 扔一颗烟，不看 `want`，但同样受 `THROW_MAX` 和 `lob` 限制，同样记 `smokeAt`；
    - 班长喊 `FALL_BACK`（加进 `urgent`，不受 3 s 一句的限制，同类 200 tick 一次）。
  - 找不到：只置 `retreatDone = true`，打一行 debug，不撤。
- 撤退中（`retreating(now)` 为真）：
  - 选目标循环跳过这个班；到点或超时以后，`holdUntil = 到点时刻 + HOLD`，之前也跳过。
  - `tacticSpot` 改成用 `SoldierCover.fan(..., 方向 = 远离敌人)`，单双号都一样，不包抄。找不到就取朝撤退点方向 8 格内能站的格。
  - `mayMove`：撤退时机枪手按 0 号火力组正常轮换，可以动。在 `SoldierSquad.mayMove` 里加参数 `retreating`。
  - 没有目标时，兵按原有 MOVE 走向撤退点（goal 已改）。有目标时，掩护组照常 ENGAGE，所以是"边退边打"。
- `holdUntil` 过后恢复正常选点。

**扇形前进**：
- 双号成员前进时（不在撤退），`tacticSpot` 先调 `SoldierCover.fan(..., 方向 = 朝目标)`，配额同样用 `SoldierPathBudget.cover`。
- `fan` 返回 null 时，退回原来的"前方 6 格 `find`"。这两次查询共用这一次 `cover(now)` 配额，不再多扣。
- 单号成员（包抄）不变。

### 3.3 台架与录像
- `tools/ai/soldier/realgame/` 加编真源码：
  - `eo/OpticalObscurants`、`OpticalSmokeField`、`OpticalSmokeVolume`、`OpticalChannel`；
  - `bread/entity/SmokelauncherammogoEntity`、`SmokelauncherammoentityEntity`，以及它们的程序类；
  - 注册表替身只注册这两种实体。
  - 编不过就写清卡在哪个类，并改用替身烟（替身仍调真 `OpticalObscurants.smoke`）。
- 驱动加 4B1 三段：
  1. 班跨开阔地前放烟再跃进；
  2. 玩家在烟后，兵丢失目标、对最后位置压制；
  3. 班减员一半 → "撤！"、丢烟、反向交替跃进到身后掩体。
- 录像放 `tools/ai/soldier/realgame/video/4b1-*.mp4`，每段 10–30 s，≤5 MB。

### 3.4 不做
- 指挥部下撤退令（战役没有这种命令，要改 `campaign/siege`，不在本卡范围）。
- 手雷、清房、倒地、拖拽（4C）；贴墙、林带、战壕（4B2）。
- 不给烟雾弹加新物品或新实体；THROW 姿态的美术归 4F，本卡用降级画法。
- 不改热成像对烟的透过率：对空兵也用 TV 通道。

## 4 验收（不许删改）
1. **挡烟**：
   - 透光率 0.09 判挡住、0.1 判不挡（测试 `soldier4b1` 段：`SoldierSmoke.blocks` 边界）；
   - 胶水里 `look` 只在 `clear` 为真时调烟场：变异体"无条件调用"和"去掉烟判断"都被杀；
   - 录像第 2 段：日志里这名兵的目标从有变无，`P` 行状态转压制或搜寻。
2. **开阔格计数**：测试网格上，一条 10 格的开阔直线得 10；中间有 3 格屋顶的得 7；起终点同格得 0 或 1（写死期望）。
3. **放烟条件**：`want` 每个条件单独置反都返回假（6 个反例），全满足返回真；距上一颗 1199 tick 返回假，1200 返回真。
4. **弹道**：`lob` 对 5、10、15、20 格，落点高差 −2、0、+2 时，按原版箭步进复算，落点水平误差 ≤ 0.5 格；25 格且高差 +2 时返回 null（速度上限）。
5. **扇形找掩体**：测试网格放一堵墙。
   - 掩体在扇形内 10 格：返回它；
   - 只在扇形外（方向 60°）有掩体：返回 null；
   - 查格数 ≤ 200（计数器断言）；
   - 胶水回退：`fan` 为 null 时调用老的 `find`（变异体"去掉回退"被杀）。
6. **撤退触发**：
   - 4 人班剩 2 人且 200 tick 内有接触：真；剩 3 人：假；
   - 2 人班：假（`size < 3`）；已撤过：假；接触在 201 tick 前：假。
7. **撤退点**：
   - 正后方能站时取正后方 24 格；
   - 正后方不在城内时取 +30°；
   - 10 个点都不行时返回无，并且 `retreatDone` 置真（不反复找）。
8. **撤退中的行为**（大脑 + 班级的离线模拟）：
   - 机枪手在轮到 0 组时 `mayMove` 为真，不撤退时为假；
   - 撤退中跃进点在远离敌人的半平面；
   - 撤退中选目标循环跳过这个班；`holdUntil` 之后不再跳过。
9. **喊话**：`FALL_BACK` 是紧急句，不受普通 60 tick 间隔限制，200 tick 内不重复；放烟喊 `SMOKE`，按普通句限频。
10. **回归**：
    - 4A、4D1、FIX1 各段离线测试全过，旧变异体全杀；
    - 新变异体（至少：挡烟阈值改成 `<=`、`want` 去掉间隔、撤退不跳过选点、`fan` 去掉角度限制、MG 撤退仍不动）全杀；
    - 新增测试在基线代码上失败（缺类或断言失败，贴输出）。
11. **录像**（真客户端，[台架](../../../tools/ai/soldier/realgame/README.md)）三段，每段 10–30 s、≤5 MB。日志里要有：
    - `shout smoke`；
    - 烟雾弹实体生成；
    - `blast` 之外的烟团登记（台架日志打一行）；
    - `shout fall_back`；
    - 撤退点坐标。
    做不到的写清卡在哪个类、哪个依赖。
- 游戏内检查项（交整合卡清单）：
  - 完整 jar 进被围城：开阔街口兵跃进前丢烟；
  - 玩家自己丢烟后兵看不见他；
  - 打掉半个班后其余人喊"撤！"退到后面；
  - spark：同场景比 4A 基线 ≤ ×1.10。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）：容器无 Gradle 时写"未编译"，合线前由整合会话构建
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服/换存档时清理（`SoldierSquad` 随 `SiegeInfantry.SQUADS` 清）
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）

## 7 风险与未知
- **难度变化（用户 11-18 已全部同意，经整合会话转达）**：
  1. 烟挡视线：玩家丢烟后，敌兵看不见烟后的人。对玩家变容易，和坦克一致。
  2. 兵会放烟：班跃进时玩家更难打中。对玩家变难。
  3. 撤退：减员过半的班会退走、守 30 s。对玩家变容易，城里的抵抗会断续。
  4. 扇形跃进：落点更远（8–12 格），推进更快。对玩家略变难。
- 烟场查询每次新建 `HashSet`，只在视线射线已通过时调。24 兵每 1–3 tick 看一次，最坏约每 tick 24 次，需要 spark 复核。
- 烟雾弹撞到实体就炸：兵丢烟时，弹道上如果有自己人会提前炸。出手点在眼高前方 0.6 格，可以减少这种情况，但不能杜绝。
- CZ-G 反攻班的班级数据每秒被删（4A 已知），这些班不会撤退、不放烟。
- 撤退点要求"在城内"。城边上的班可能 10 个点都不合格，那就不撤。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
**审卡 r1（Opus 5.5 子会话，最高强度，11-18）：驳回，改卡后复审**。不用改代码，轮到 4B1 时按下列各条改卡：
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
