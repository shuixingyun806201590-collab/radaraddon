# SOLDIER-4D1 士兵"身体 + 阵营 + 所属组"抽象（只重构，行为不变）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**代码审查 r3 通过**（11-18），已报整合会话合线 `cecafa556`；未编译，游戏内运行待验
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md) 第 6 段 4D1；审卡 M5 / M13（"阵营参数化"实际要重写三条链路，先单独抽一层）
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`、`test_siege_*` 和本卡的等价检查脚本
- 审查：审卡用 Claude Opus 5.5 / 最高 子会话；代码审查用 Claude Opus 5.5 / 最高 子会话（PL-022：碰友伤链路）。审查者不是执行会话。
- 基线：`origin/integrate-20261014@52fbe4d6f`（含 4A）｜分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：已查[索引](../../../工作经验/tech/INDEX.md)。本卡不碰坐标、船体、协议、存档。TK-004 有一处基线偏差（第 7 段），本卡按"行为不变"不修。
- 文件范围：
  - `campaign/soldier/*`
  - `tools/ai/soldier-tests/SoldierChecks.java`（新段 soldier4d1）
  - `tools/ai/test_soldier_rules.py`（PURE 加 `SoldierSide`，MUTANTS 加条目）
  - 新增 `tools/ai/soldier/equiv_4d1.py`
- 不许碰：
  - Registry ID、NBT、SavedData、网络；
  - `campaign/siege/*`（SIEGE 会话）、`ai/ground/*`（GV-21 会话）、`crew/*`；
  - 任何数值和行为；
  - 包外调用者用到的 public 签名（见 2.4）。

## 1 目标与玩家可见结果
玩家看不出任何变化。这张卡为 4D2 的友方步兵铺路：大脑、开火、伤害、威胁反应不再写死"战役敌兵"，改成通过三样东西去问：
- **身体**：`SoldierBody`；
- **阵营**：`SoldierSide`，一组纯函数；
- **所属组**：`SoldierGroup`，提供小队、记忆、让路信息，并接收报告。

名字有讲究：不叫 owner，因为 4E 的 `CrewOwned.owner()` 已经占用这个名字，指的是"主人"。

## 2 已证事实（基线 52fbe4d6f；审卡 r1 已逐条核实）
### 2.1 `SiegeSoldier`
- 是 final 类（`SiegeSoldier.java:27`）。
- `registerGoals` 在 Mob 构造器里调用（`:82-85`），这时 `town` 和 `kind` 还没写入，要到刷兵时才写（`SiegeInfantry.java:507-510`）。所以 goal 在构造时只能缓存 `mob()` 和 `group()`。
- 包私有方法有 4 个：`setSoldierPose`（`:99`）、`shout`（`:105`）、`hitDirectlySince`（`:121`）、`recentlyHurt`（`:142`）。实现接口方法必须是 public。
- `friendly`（`:177-182`）就是基线公式 `fromSoldier || stamped`。

### 2.2 `SoldierBrainGoal`（684 行，约 39 处直接用到 `SiegeSoldier`）
- **身体和小队**：
  - 字段 `s`（`:47`）、构造（`:82`）。
  - 遍历同镇队友：`SiegeInfantry.of(s.town())`，在 `:265`、`:490`、`:567`。
  - 班号过滤：`o.squad != s.squad`（`:491`）。
- **城镇调用**：
  - `SiegeInfantry.aside` / `squad` / `searchSpot` / `visited` / `searchOf`（`:258`，只读）/ `relocate`；
  - 报点块 `:326-334`：
    - 城镇记忆：`person != null` 就写，不管查没查到玩家（`:326`）；
    - 报人：查到玩家才报 PERSON（`:329-331`）；
    - 报船：只在 `person == null && ship > 0` 时报 HULL；
    - 两种报点都要求 `town >= 0`；
    - 报完之后照旧调 `visited`。
- **留在 BrainGoal 的敌方视角调用**，本卡不动，4D2 再按阵营分：
  - `CampaignCiws.pickGround` / `pickAir`（`:287`、`:290`、`:301`）；
  - `CampaignIntel.exempt` / `playerShip`（`:294`、`:298`），选目标时的过滤；
  - `CampaignGepardGun.friendlyInLine`（`:324`）。
- **最近玩家** `nearestPlayer`（`:577-584`）用原始的 `p.getX()` / `p.getZ()`，决定睡眠（`:114`）、看目标周期（`:123`）和重新寻路（`:645`）。
- 随机数用实体 UUID 做种（`:107`），所以新旧 jar 实跑对比只能算统计旁证。

### 2.3 开火、伤害、威胁
- **`SoldierFire`**：`muzzle` / `shoot` / `seek` / `launch` / `rocket` 都收 `SiegeSoldier`（`:49-180`）。盖戳值是 `SOURCE - max(0, town)`（`:167`、`:196`）。
- **`SoldierMusket.fire`**（`:65`）同样盖戳（`:76`）；`:68` 已有一个局部变量叫 `b`。
- **`SoldierDamage.source(l, SiegeSoldier)`**（`:33`）；`attack`（`:49`）按 `instanceof SiegeSoldier` 改写 Musket 命中。
- **`SoldierThreatEvents`**：
  - `own()`（`:55`）用的是基线公式 `fromSoldier || stamped`（`SoldierThreats.java:45-47`）；
  - `air()`（`:59-62`）收 `Collection<SiegeSoldier>`；`:65` 只挑玩家飞机。
- **盖戳的判断**：读的是 `getPersistentData().contains("CampaignSource")`（`SiegeSoldier.java:181`、`SoldierThreatEvents.java:55`）。所以值写 0 也算"有戳"。
- **不是士兵、但也盖戳的来源**：
  - 战役炮弹 `CampaignShell.java:192`；
  - Gepard 弹 `CampaignGepardGun.java:52`；
  - 战役车辆的箭 `CampaignVehicles.java:194`。

### 2.4 包外调用者（这些 public 签名本卡冻结不改）
- **GV-21**：`ai/ground/GroundCoaxFire.java:52-54` 只排除 `SiegeSoldier`。因为它是 final 类，友方兵是另一个类，现在就会被打到，不需要 GV-21 改。风险在于 GV-21 改成"只要实现 `SoldierBody` 就排除"，那样友方兵反而被豁免了。
- **CZ-G**：`campaign/CampaignContestGround.java:10/135/229/244-250` 调 `SiegeInfantry.clear` / `aliveInSquad` / `spawnContest` / `WHY`。
- `campaign/CampaignGroundTanks.java:1076` 调 `SiegeInfantry.reported`。
- `strike/CbcExplosionHooks.java:53` 调 `SoldierThreatEvents.blast(Level, Explosion)`。
- 包内不动的类：`SoldierSource`、`SoldierCommands`、`SoldierHearing`、渲染器、`SoldierContent`。

### 2.5 离线测试覆盖不到胶水层（审卡 M1）
- `test_soldier_rules.py` 只编译 PURE 列表里的纯类（`:10-13`、`:57-59`）。
- 下面这些不编译、不执行，只被 `contract()` 的 grep 读一读（`SoldierChecks.java:952-1009`）：`SiegeSoldier`、`SoldierBrainGoal`、`SoldierFire`、`SoldierMusket`、`SoldierDamage`、`SoldierThreatEvents`、`SiegeInfantry`。
- SIM_GATES 只跑 `SoldierSiegeSim`，而它不碰本卡改的任何文件。
- 所以 15595 项、32 个变异体、SIM_GATES 只能证明"没有连带改坏别处"，证明不了行为不变。

## 3 设计（定死）
### 3.1 新增（全部是顶层类，包 `campaign.soldier`）
- **`SoldierSide`（纯，全部规则都在这里）**：
  - `ENEMY = 0`、`FRIENDLY = 1`、`NONE = -1`（来源不是士兵，包括玩家）。
  - `hostile(a, b)`：两边都是士兵阵营且不同时为真；任何一方是 NONE 时为假。"敌兵打玩家、友方兵永远不打玩家"在 4D2 单独写成规则，不把玩家当成 FRIENDLY。
  - `immune(targetSide, sourceSide, stamped)`，对所有输入都有定义：
    - 目标是 ENEMY：`sourceSide == ENEMY || stamped`，逐格等于基线公式。
    - 目标是 FRIENDLY：`sourceSide == FRIENDLY`，戳不起作用，所以战役炮火照样伤友方兵（钉住 4D2）。
    - 目标是 NONE：false。
  - `own(listenerSide, sourceSide, stamped)`：听到爆炸时，"这是不是自己人的"。听者是 ENEMY 时逐格等于基线 `fromSoldier || stamped`；听者是 FRIENDLY 时为 `sourceSide == FRIENDLY`。
  - `stamp(side, town)`：ENEMY 返回 `SoldierFire.SOURCE - max(0, town)`（恒为负数），其余返回 0。调用方只在 `stamp != 0` 时才写戳。
- **`SoldierBody`（接口）**：
  - `PathfinderMob mob()`
  - `int kind()`、`int side()`、`int squad()`、`int member()`
  - `boolean hasGoal()`、`double goalX()`、`double goalZ()`
  - `boolean recentlyHurt()`、`boolean hitDirectlySince(int ticks)`
  - `void shout(int line, long now)`、`void setSoldierPose(int pose)`
  - `long stamp()`
  - `SoldierGroup group()`
- **`SoldierGroup`（接口）**，原来对 `SiegeInfantry` 的静态调用全部改走它：
  - `SoldierSquad squad(SoldierBody b)`
  - `Collection<? extends SoldierBody> mates(SoldierBody b)`：同一个组。敌方就是同镇，直接返回视图，不复制，里面包含自己；调用方自己按 `squad()` 过滤。
  - `double[] aside(SoldierBody b)`
  - `Vec3 searchSpot(SoldierBody b, long now)`、`void visited(SoldierBody b)`
  - `SoldierSearch searchOf(SoldierBody b)`：**只读**，等于 `SiegeInfantry.searchOf`，不新建记忆。
  - `void sighted(SoldierBody b, Vec3 aim, UUID personOrNull, long shipOrZero, long now)`：调用条件写死为 `aim != null`。敌方实现原样照抄 2.2 那三条规则（查玩家放在实现里面），4D2 的友方实现是空方法。
  - `boolean relocate(ServerLevel l, SoldierBody b)`
  - `boolean friendInLine(SoldierBody b, Vec3 eye, Vec3 aim)`：敌方实现就是现有的 `soldierInLine`，原样搬过去，`mates` 加班内过滤。**（r1 更正，见第 6 段第 3 条：基线不分班，以基线为准）**
  - `double referenceDistance(SoldierBody b, ServerLevel l)`：敌方实现就是现有的 `nearestPlayer`，原样搬过去，偏差也原样保留，见第 7 段。
  - `default boolean mayThink(SoldierBody b) { return true; }`：给 4E 用，坐着时大脑让出。
- **`SiegeGroup implements SoldierGroup`**：无状态单例 `INSTANCE`，内部用 `(SiegeSoldier) b` 强转，不往 `SoldierBody` 里加 `town()`。每个方法都只是一行转调：
  - `squad` → `SiegeInfantry.squad`
  - `mates` → `SiegeInfantry.of(town)`
  - `aside` → `SiegeInfantry.aside`
  - `searchSpot` → `SiegeInfantry.searchSpot`
  - `visited` → `SiegeInfantry.visited`
  - `searchOf` → `SiegeInfantry.searchOf`
  - `relocate` → `SiegeInfantry.relocate`

  例外是 `sighted`、`friendInLine`、`referenceDistance` 三个，它们是从 BrainGoal 原样搬来的代码块。

### 3.2 修改
- **`SiegeSoldier`**：
  - `implements SoldierBody`。
  - 2.1 列的 4 个方法改成 public。
  - 新增 getter：`squad()` / `member()` / `goalX()` / `goalZ()` / `hasGoal()`。
  - `side()` 返回 ENEMY；`group()` 返回 `SiegeGroup.INSTANCE`；`stamp()` 返回 `SoldierSide.stamp(ENEMY, town)`。
  - `friendly(source)` 只做适配：来源实体或直接实体是 `SoldierBody` 时取它的阵营，否则阵营是 NONE；有戳看 `contains("CampaignSource")`；最后返回 `SoldierSide.immune(ENEMY, 阵营, 有戳)`。
- **`SoldierBrainGoal`**：
  - 字段改成 `SoldierBody body` 和 `PathfinderMob m`，`m` 在构造时缓存。
  - `kind`、`member`、`stamp` 每次现读，不缓存。
  - 所有 `SiegeInfantry.*` 和 `SiegeSightings.*` 调用都改走 `body.group()`。
  - `soldierInLine` 换成 `group().friendInLine`，`nearestPlayer` 换成 `group().referenceDistance`。
  - `canUse` 增加 `body.group().mayThink(body)`。
  - **代码里**（注释不算）不得再出现 `SiegeSoldier`、`SiegeInfantry`、`SiegeSightings`。
- **`SoldierFire`、`SoldierMusket`**：
  - 参数改成 `SoldierBody`，参数名用 `body`，避开 Musket 里已有的局部变量 `b`。
  - 只在 `body.stamp() != 0` 时写戳，值是 `stamp()`。
- **`SoldierDamage`**：
  - `source(l, SoldierBody)`。
  - `attack` 改认 `getEntity() instanceof SoldierBody sb && sb.side() == ENEMY`。友方 Musket 弹打到玩家时怎么处理，4D2 再定（取消伤害）。
- **`SoldierThreatEvents`**：
  - `own()` 改成适配 `SoldierSide.own(ENEMY, 来源阵营, 有戳)`。
  - `air()` 的参数改成 `Collection<? extends SoldierBody>`。
  - `blast(Level, Explosion)` 签名不变。
- **`SiegeInfantry`**：
  - 只改包内方法的签名，例如 `call` 改收 `SoldierBody`。
  - 2.4 列出的 public 方法签名不变，逻辑不动。

### 3.3 不做
- 新实体、NPC 之间互相当目标、友方行为、寻路优先级、听觉：都是 4D2 的事。
- 修 TK-004 的偏差（第 7 段）。
- 改任何常量或数值。
- 改 `GroundCoaxFire`。

### 3.4 4D2 接缝清单（本卡不做，给 4D2 写卡用）
| 4D2 需要 | 现状 | 4D2 做法 |
|---|---|---|
| 选 NPC 目标 | `look()` 写死"玩家 + 玩家载具" | 组提供 NPC 候选（最近 `NPC_CANDIDATES = 4` 个），或按阵营建静态索引（卸载世界时清掉） |
| 被打、不伤玩家 | `SoldierFire:75-91` 只遍历玩家碰撞箱，用玩家伤害表 | 遍历 NPC 碰撞箱，NPC 用单独的伤害表；友方 Musket 弹打到玩家时取消这次伤害 |
| 威胁反应 | `own` 按 ENEMY 判；`air` 只挑玩家飞机 | 听者阵营由身体给出；友方兵的空中威胁另定 |
| 寻路配额 | `take` 没有优先级 | 离主人超过 12 格的跟随优先 |
| 听觉 | 玩家 3 格内的枪声算成玩家发出的 | 决定友方兵开的枪算不算 |
| 主人位置当目标点 | `hasGoal` / `goalX` / `goalZ` 只读快照 | 组定时写快照：坐标用 `CampaignIntel.playerPos` 取并过 `inWorld`；主人坐船时 `hasGoal = false` |
| 4E 坐车时让出大脑 | `canUse` 已带 `group().mayThink`，但 BrainGoal 没有覆写 `stop()`：`mayThink` 变成 false 时 goal 会停，上一条路径和姿态却留着 | 4E / 4D2 覆写 `stop()`，停导航、姿态回到 HOLD |

## 4 验收（不许删改）
### 4.1 主证据：行为不变（审卡 M1）
1. **反向替换等价检查** `tools/ai/soldier/equiv_4d1.py`：
   - 读一张写死的替换表，例如：
     - `body.goalX()` → `s.goalX`
     - `m.getNavigation()` → `s.getNavigation()`
     - `body.group().mates(body)` → `SiegeInfantry.of(s.town())`
     - `body.group().squad(body)` → `SiegeInfantry.squad(s)`
     - ……
   - 把新文件反向替换，去掉 import、注释和空白后，和 `git show 52fbe4d6f:<文件>` 按同样规则规整后的结果比对。
   - 只允许白名单里的块不同。白名单写在脚本里，每块都有理由：
     - 字段和构造；
     - 报点块，搬到了 `SiegeGroup.sighted`；
     - `soldierInLine` / `nearestPlayer`，搬到了 `SiegeGroup`；
     - `canUse` 多出来的 `mayThink`；
     - `friendly` / `own` 的适配；
     - 盖戳的写法。
   - 覆盖的文件：`SoldierBrainGoal`、`SoldierFire`、`SoldierMusket`、`SoldierDamage`、`SoldierThreatEvents`、`SiegeSoldier`、`SiegeInfantry`。
   - 搬到 `SiegeGroup` 的三块，也要用同样的规整方法和旧代码块比对。
   - 脚本输出"比对通过 / 第几行不同"，审查者能重跑。
2. **纯函数真值表**（`SoldierChecks` 新段 soldier4d1）：
   - `immune`、`own` 在三种阵营 × 三种阵营 × 有戳/无戳全部 18 格上：目标或听者是 ENEMY 时，逐格等于基线 `fromSoldier || stamped`（其中 fromSoldier = 来源是 ENEMY）。
   - 钉住 4D2：
     - `immune(FRIENDLY, NONE, true) == false`：战役炮火能伤友方兵；
     - `immune(FRIENDLY, NONE, false) == false`：玩家打友方兵照常受伤；
     - `immune(FRIENDLY, FRIENDLY, false) == true`。
   - `hostile`：遇到 NONE 时为 false，同阵营为 false，不同阵营为 true。
   - `stamp`：`stamp(ENEMY, t) == SOURCE - max(0, t)` 且小于 0；`stamp(FRIENDLY, t) == 0`。
3. **转调合同**（源码检查）：
   - `SiegeGroup` 的 7 个转调方法各自只有一行，转调到上面写的那个 `SiegeInfantry` 方法；
   - `searchOf` 转调的不是 `search(`。

### 4.2 旁证：没有连带改坏
- `test_soldier_rules.py` 通过数 ≥ 15595，0 失败。
- 32 个原有变异体全部被杀。锚点因签名变化失效的，改成等价的新写法，不许删。
- `SoldierChecks.java:1008` 的旧合同检查（看是否调了 `soldierInLine`）等价迁移成"`friendInLine` 存在，且 `SiegeGroup` 里有 `soldierInLine` 的逻辑"，不许删。
- SIM_GATES 输出与基线逐行相同。
- SIEGE：`test_siege_air_entry` / `air_trace` / `glue` / `hud_cache` / `rules` 全过；`tanks` 加 `--no-mutants`。跑完执行 `git checkout -- docs/ai/previews/pl016/`，并删掉新生成的 `sectors-bay.png`、`sectors-estuary.png`。`tank_rebuild` 是已知老问题，除外。

### 4.3 回归与变异
- **回归**：对"目标 FRIENDLY、来源 ENEMY、无戳"，旧公式判免伤，新的 `immune` 判不免。测试里同时写出旧公式，断言两者不同。不靠"旧代码编不过"来算失败。
- **新变异体**（都打在 `SoldierSide` 上）：
  - `immune` 去掉 FRIENDLY 分支，改成恒等于旧公式；
  - `own` 去掉 `stamped`；
  - `stamp` 对 FRIENDLY 返回非 0；
  - `searchOf` 改成转调 `search`（合同检查杀）。
- **合同**：
  - `SoldierBrainGoal`、`SoldierThreatEvents` 的代码部分（去掉注释后）不含 `SiegeSightings`；
  - `SoldierBrainGoal` 不含 `SiegeSoldier`、`SiegeInfantry`；
  - `SiegeSoldier` 实现 `SoldierBody`，2.1 的 4 个方法是 public；
  - `SoldierFire` / `SoldierMusket` / `SoldierDamage` 收 `SoldierBody`；
  - 2.4 列出的 public 签名都还在。

### 4.4 编译与游戏内
- **编译**：容器里编不了，卡上写"未编译"，交整合会话构建。第 7 段列了编译风险清单。
- **游戏内检查项**（交整合卡清单）：
  - 4A 的实跑场景再跑一次，表现和 4A 相同；
  - 装和不装 Musket Mod 各跑一次；
  - CZ-G 反攻兵跑一轮；
  - 坦克同轴机枪仍然不打战役兵；
  - 敌兵之间互不伤害，RPG 和 Verba 弹不误伤自家；
  - "坐车进城，RPG 兵开不开火"：新旧 jar 对照，两边应该一样。

## 5 自检（交付前逐条勾）
- [x] 已推送。代码头：r1 `4acb79484`；r2 `948d0fe80`、`d9af3ca5c`；r3 `bcb6d0b52`。r2 和 r3 只动 tools、两段死代码和卡。
- [x] 编译：未编译，容器里没有 Gradle。审查者逐处核对了 1.20.1 的 API，交整合会话构建。
- [x] `equiv_4d1.py` 输出 `EQUIVALENT`。用审查者的 23 个故意改动复核，r2 全部抓到（r1 漏 13 个）。真值表、转调合同测试都通过。
- [x] 旁证：`test_soldier_rules` r3 跑了 15699 项，0 失败（r2 时是 15698）；SIM_GATES 两次输出逐行 diff 为空；SIEGE 测试全过，预览图已还原。
- [x] 回归：`4d1: regression - old formula immune, new rule not (FRIENDLY hit by ENEMY)` 通过。
- [x] 无吞异常；没有新增静态状态（`SiegeGroup` 无状态）。
- [x] 协议、存档键、注册 ID 都没改；2.4 列出的 public 签名都没改，有合同检查守着。
- [x] 与整合线：`git merge-tree --write-tree origin/integrate-20261014(cd0ff8526) bcb6d0b52` 无冲突，tree `42174ea5…`。审查者对 r2 头试合并也无冲突，并在合并后的树上跑测试全过。
- [x] **接口通知**（PL-022：签名一定下就通知）：11-18 已发 GV-21（session_01AcTM7NdPzJfnZQHKZMHdDT）和 SIEGE（session_01AcTM7Q6ZtjE8ux86JwEXEM），内容如下：
  - GV-21：`SoldierBody` / `SoldierSide` 的签名；同轴机枪继续按 `SiegeSoldier` 排除，或者改成"实现 `SoldierBody` 且 `side()==ENEMY`"，**不能只判是否实现 `SoldierBody`**；
  - SIEGE：报点路径改走 `SiegeGroup.sighted`，规则不变。

## 6 结果（执行者填）
**r1 实现（soldier 会话，11-17）**：
- **新增**：
  - `SoldierSide`：纯类，常量 `SOURCE` 也搬到这里，`SoldierFire.SOURCE` 改为指向它，值不变；
  - `SoldierBody`；
  - `SoldierGroup`：带 `mayThink` 默认方法；
  - `SiegeGroup`。
- **修改**：`SiegeSoldier`（实现接口，4 个方法改 public，`friendly` 改为适配层）、`SoldierBrainGoal`、`SoldierFire`、`SoldierMusket`、`SoldierDamage`、`SoldierThreatEvents`、`SiegeInfantry.call`。
- **和第 3 段字面不一样的三处**（都不改变行为，审查时请核对）：
  1. BrainGoal 里装 mob 的字段名沿用 `s`，没有改成 `m`。这样改动行数最少，反向替换表也最短。
  2. `SoldierGroup.sighted` 多了一个参数 `ServerLevel l`：在实现里查玩家需要它，调用方传入 `l.getGameTime()` 作为 now。
  3. `friendInLine` 原样搬过去，**不加班内过滤**。基线 `soldierInLine` 检查的是同镇所有兵，第 3 段"`mates` 加班内过滤"这句写错了，以基线为准。
  4. `SoldierFire` / `SoldierMusket` / `SoldierDamage` 的形参叫 `soldier`，不叫卡上写的 `body`：`SoldierFire.java:74` 已经有一个局部变量 `ServerPlayer body`，叫 `body` 会编译不过。
- **主证据**：
  - `python3 tools/ai/soldier/equiv_4d1.py` 输出 `EQUIVALENT`，覆盖 7 个文件和 3 段搬走的代码块。
  - 自证：故意在 BrainGoal 改一个阈值（`<= 3` 改成 `<= 4`），或在 `SiegeGroup.friendInLine` 改一个常数（`0.5` 改成 `0.4`），脚本都报 `NOT EQUIVALENT` 并指出是哪条语句；随后已还原。
- **真值表与转调合同**：`SoldierChecks` 的 soldier4d1 段：
  - `immune` / `own` 在全部 18 格上，目标或听者为 ENEMY 时逐格等于基线；
  - 4D2 的三条钉住；
  - 回归：旧公式判免伤，新规则判不免；
  - `hostile`、`stamp`；
  - 7 个转调各一行，`searchOf` 不新建记忆；
  - BrainGoal 的代码部分不含 `SiegeSoldier` / `SiegeInfantry` / `SiegeSightings`；
  - 4 个方法是 public；
  - 包外的 public 签名冻结。
- **旁证**：
  - `test_soldier_rules.py --no-mutants`：15676 项通过、0 失败。4 条旧合同检查（`soldierInLine`、`relocate`、`sighted` / `visited` / `searchSpot`、Musket 的 `source`）已等价迁移到 `SiegeGroup` 和新的参数名，没有删。
  - SIM_GATES：基线和新代码各 6 行，`diff` 为空。
  - 完整测试：`test_soldier_rules.py` 全部 37 个变异体被杀。新增的 36 号（`friendly()` 改成只看戳）第一次跑时存活：`SiegeSoldier` 离线不编译，只能靠合同检查抓，审卡 M7 预料到了这一点。已加合同检查，要求 `friendly()` 只把来源阵营和戳交给 `SoldierSide.immune`；单跑 36 号，确认被杀。
  - SIEGE：`air_entry` / `air_trace` / `glue` / `hud_cache` / `rules` 全过，`tanks --no-mutants` 4503 项 0 失败。跑完已还原 `docs/ai/previews/pl016/`。
- **编译**：未编译（容器里没有 Gradle）。

## 7 风险与未知
- **编译风险清单**（容器里编不了，审查时逐项看）：
  - `isAlive` / `position` / `distanceTo` / `getNavigation` 等都改走 `m` 或 `.mob()`；
  - `mates` / `air` / `call` 的通配符泛型；
  - Musket 里的局部变量 `b`；
  - 4 个方法改成 public；
  - 接口里的 `default` 方法。
- **TK-004 基线偏差（不是本卡引入，按"行为不变"不修）**：
  - `nearestPlayer`（`SoldierBrainGoal.java:581`）用的是原始坐标，坐在座椅上的玩家在船坞坐标。推断：附近只有坐 VS 载具的玩家时，所有兵都会进入睡眠，RPG 兵和防空兵根本不会去看目标。
  - 刷兵时判断附近玩家也是同样写法（`SiegeInfantry.java:223/228/562`）。
  - 这是推断，运行待验，见游戏内检查最后一项。
  - 建议单开一张 bug 卡，因为修了会改变敌兵行为，需要用户点头。
- `SoldierGroup` 的方法每兵每 tick 都通过接口调用一次。只有一个实现时 JIT 会内联掉，开销远小于 HashMap 查找和射线。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- **代码审查 r3 复审**（同一子会话）：**通过**。R2-1 到 R2-3 已核实；`equiv_4d1.py` 输出 EQUIVALENT，探针 30/30 全部抓到，15699 项通过，变异体 40/40 被杀。三条低优先级建议已在 FIX1 的提交里改：
  - 探针脚本加了保护：工作树有未提交改动时拒绝运行；先在未改动的树上跑一遍，必须是 EQUIVALENT 才继续；用法写明只在 `bcb6d0b52` 的临时克隆里跑。
  - 等价脚本的说明写明只适用于 4D1 头（FIX1 起是有意改变行为）。
  - 卡第 5 段的测试计数更正为 15699。
- **代码审查 r2 复审**（同一子会话）：修后合。生产代码可以合；r2 在 src 里只删了两段死代码。r3（`bcb6d0b52`）已改：
  - R2-1（中，r2 引入的回归）：`__SIGHTED__;` 的白名单删掉了。脚本改为断言新旧两边各有一个标记、新代码里 `group().sighted(` 只出现一次，并由 diff 钉住位置。审查者的 H1–H7 探针（挪位置、多调、删掉后在别处补上等）和原来 23 个探针全部抓到。两个探针脚本收进仓库：`tools/ai/soldier/equiv_4d1_probes.py`、`equiv_4d1_probes2.py`。
  - R2-2（低）：第 5 段补上 r2、r3 的提交号和 r3 头的 merge-tree tree；合同补上 `mob()`，现在钉住的是 9 个 getter 加 `stamped` 那一行，与第 8 段 r2 的措辞一致。
  - R2-3（低）：`SoldierFire` 里两处 `stamp() != 0` 判断都钉住（按出现次数等于 2 检查）。
  - r3 测试：`test_soldier_rules` 15699 项、0 失败；`equiv_4d1.py` 输出 EQUIVALENT。审查者在 r2 头跑过 40 个变异体，全部被杀；r3 没有新增变异体。
- **代码审查 r1**（Opus 5.5 / 最高 子会话，11-18）：修后合。生产代码已核实与基线等价，编译方面没发现问题。r2 已改：
  - 问题 1（中）：`equiv_4d1.py` 白名单过宽，审查者的 23 个故意改动漏抓 13 个。r2 改为：
    - getter 按"方法名 + 方法体"整段钉住；
    - `attack` / `own` 整句锚定；
    - 搬走的三块连同签名、调用处的实参顺序一起比；
    - 7 个转调方法和 `of()` 整段钉住；
    - 检查 `mayThink` 默认为 true，且城镇一侧没有覆写。

    用审查者的脚本复跑，23 个全部抓到。
  - 问题 2（中）：第 5 段自检已逐条勾选并附证据；GV-21 和 SIEGE 的通知已发。
  - 问题 3（低）：合同检查钉住 `SiegeSoldier` 的 9 个 getter 和 `stamped` 那一行、`own()`、`attack` 的过滤条件、`mayThink`；新增变异体：`stamp()` 返回 0、`own` 不看戳、`friendInLine` 提前返回。
  - 问题 4（低）：`friendInLine` 的合同改为检查去掉注释后的代码，钉住 4 条整句。只匹配半句时，变异体 39（`continue` 改成 `return false`）第一次跑存活。
  - r2 测试：`test_soldier_rules.py` 15698 项通过；40 个变异体里 39 个在完整测试中被杀，39 号修合同后单跑确认被杀（36–39 都重跑过）。`equiv_4d1.py` 输出 EQUIVALENT。
  - 问题 5（低）：第 3 段恢复原句，加注"r1 更正"；第 6 段补上第 4 处偏差（形参叫 `soldier`）。
  - 问题 6（低）：
    - 删掉死代码 `SoldierThreats.ownSource` 和 `SoldierFire.SOURCE`，4A 的那条测试改用 `SoldierSide.own`；
    - `hostile` 的真值表补满 9 格；
    - 白名单里永远匹配不到的 `__SIGHTED__` 改成能匹配的写法；
    - 3.4 接缝表补上"4E 坐车时让出大脑：要覆写 `stop()`"。
- **审卡 r1**（Opus 5.5 / 最高 子会话，11-17）：有条件通过。必须改 M1–M10，r2 已全部改：
  - M1：原定主证据证明不了行为不变，改为反向替换等价检查、真值表、转调合同三项；
  - M2：`owner()` 和 `CrewOwned.owner()` 撞名，改名为 `group()`；
  - M3：接口加 `squad()`；
  - M4：4 个方法改 public；
  - M5：写明 `searchOf` 只读；
  - M6：`sighted` 的三条规则写死；
  - M7：`immune` / `own` 加 NONE 阵营，做成对所有输入都有定义的纯函数；
  - M8：包外调用者的 public 签名冻结；
  - M9：同轴机枪的通知写正，接口通知放进自检；
  - M10：文件范围补上 tools。

  S1–S11 已采纳，其中 S1 落成 3.4 接缝清单，S2 落成第 7 段，S11 落成 4.2。按审卡人的意见，可以直接开工，不再整轮审卡。
