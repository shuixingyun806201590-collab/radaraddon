# SOLDIER-4B3 掩体纪律（连发合计伤害、射击位、占位、残血不冲、追兵限距）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**审卡通过**（r4；r1 有条件 → r2/r3 核对 → r4 通过）。可开工
- 来源：[SOLDIER-BEH](2026-11-18-soldier-beh-dumb-review.md)（审卡通过 r5）第 4 段 B2、B3、B4①、B5、B7，以及 B6 的台架部分。用户 11-18 拍板（整合会话转达）：
  - 掩体纪律敌我都用；
  - B2 兵打兵选 b：同一连发合计一次结算，打玩家照旧；
  - B3、B4 同意。
- 不在本卡：
  - B1（友方守点乱走、队形偏移加了两次）归 4D2b；
  - B4②（墙角对耗时绕过去或丢手雷）归手雷卡，手雷卡和本卡共用"对耗"判定；
  - 姿态动画归 ANIM。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`；能起 `tools/ai/soldier/realgame/` 台架并批量跑多轮。
- 审查：Claude Opus 5.5 子会话，审卡最高强度，代码审查高强度。
- 基线：`feat/soldier-3@b97d35c28` ｜ 分支名：`feat/soldier-3`。4B1 已在整合会话本地合线，合线推送后本分支跟进。
- 部署：本卡不部署；合线后由 Grok 4.6 部署。
- 相关技术卡：[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（容器实跑、台架）。技术卡索引里搜"掩体 / cover / 射击位 / 无敌帧"：已查，无。
- 文件范围：
  - `campaign/soldier/*`；
  - 新增 NBT 键 `FsHoldYaw`，在 `FriendlySoldier`，见 3.6，需要审卡同意；
  - `tools/ai/test_soldier_rules.py`、`tools/ai/soldier-tests/`、`tools/ai/soldier/beh_stats.py`、`tools/ai/soldier/realgame/`。
- 不许碰：
  - Registry ID、SavedData、主通道、mixin；
  - 打玩家的伤害：`SoldierDamage` 除 `M_NPC` 分支以外、`PLAYER_DAMAGE`；射程、精度数值；
  - 敌兵找玩家的追击，即追最后见到玩家的位置和全城搜索点。用户 11-09 要求过"也不怎么移动"，这一路不变。

## 1 目标与玩家可见结果
- **连发合计**：兵打兵时，同一连发里命中同一目标的各发累加起来，连发结束后结算一次（伤害是各发之和，击退一次）。不会再出现"打了 5 发只算 1 发"。
- **射击位**：兵会在墙端、缺口旁找"射击位"：本格对敌方有掩护，旁边一格侧身就能看到敌方。
  - 侧翼和前进只去射击位，不去空地。
  - 墙后守着、没有目标时，每隔几秒侧身探一下。
- **残血不冲**：血量低于一半时，不向前跃进、不去侧翼。撤退、躲爆炸、受伤找掩体不受限。
- **拉开间距**：掩体格和射击位按班占位，两人间距至少 2 格；报仇时按成员错开追击点。
- **追兵限距**：追"最后见到的士兵"时，只追到最近的射击位，不穿过开阔地。追玩家不变。
- **墙后蹲着等**：在掩体格里、没有目标、不在移动时，姿态用蹲（CROUCH）。只是姿态，碰撞箱不变。

## 2 已证事实（基线 b97d35c28；`src/`、`tools/` 与 9186c2e8d 相同。实现时按当时的 HEAD 重新对行号）
- **兵打兵命中有两条路径**：
  - 普通弹：`SoldierFire.shoot` 在 `!musket` 时走 NPC 分支（`SoldierFire.java:102,110`），调 `hurt(mobAttack(s), NPC_DAMAGE[kind])`，再记 `npcHit` 日志（`:58-60`，写的是名义伤害）。
  - Musket Mod 的子弹：`SoldierDamage.attack` 的 `M_NPC` 分支（`SoldierDamage.java:67`）逐发 `hurt`。4D2a 卡要求装与不装 Musket 时伤害一致。
- **原版受伤冷却**：1.20.1 `LivingEntity.hurt`：`invulnerableTime > 10` 时只结算超过上次的差额；否则设成 20。
- **连发参数**：`SoldierKind.java:28-32`、`SoldierGun.java:42-50`。
  - 步枪：间隔 2 tick，一次 3–5 发，连发之间停 20–40 tick；
  - 机枪：间隔 2 tick，一次 8–15 发，停 16–30 tick；
  - 精确射手：间隔 32 tick。
  - 两次连发之间的停顿最短 16 tick，大于 10。
- **射击要射线配额**：没拿到配额，这一刻就不开火（`SoldierBrainGoal.java:125` 的 `shotRay`）。
- **掩体判定** `SoldierCover.covered`（`SoldierCover.java:16-22`）：
  - 威胁在 2 格以内恒为假；
  - 轴向威胁时，看朝威胁那一侧的胸高邻格；
  - 斜向威胁时，三个邻格（x 向、z 向、对角）任意一格实心就算有掩护。
- **前进点**：受 cover 配额限制，离目标不到 10 格时为 null（`SoldierBrainGoal.java:438-441`）。
- **侧翼点**：只检查能站，不用配额（`:431-436`）。
- **PEEK**：要有最后见到的位置，`lost < PEEK_WINDOW(240)`；除报仇外还要求兵在掩体里（`SoldierDuel.java:47`）。只有 SHOULDER 会转 RETURN（`SoldierBrain.java:187-189`），ANGLE 在 `:191` 先返回。`peekSpot` 每刻在 `duel()` 里重算或清空（`SoldierBrainGoal.java:260-272`），`lastPeek` 影响下一次选 WIDE（`SoldierBrain.java:201`）。
- **HOLD 转 PATROL**：停 60–120 tick 就转（`SoldierBrain.java:38,201`）。
- **报仇的条件**：60 tick 以内、24 格以内、`seenAt < tradeAt`（`SoldierBrainGoal.java:248-250`）。报仇点写进 `lastSeen`；它同时用于压制瞄准（`:220`）、PEEK、ANGLE 和朝向。
- **追击**：`hunt` 每刻重算（`:175`）。到点容差 3 格（`:177`）。`lastSeen` 只在离开 HUNT 时清（`:204`）。
- **`npc` 字段每次"看"都会先清空**（`:340-341`、`:389-390`）。
- **`die` 不在 `SoldierMob` 里**，在 `SiegeSoldier.java:95` 和 `FriendlySoldier.java:165`。`registerGoals` 在 Mob 构造器里调用，这时 `SoldierMob` 的字段初始化器还没跑。
- **友方相关**：
  - `ownSighting` 只在 `:351` 调；`FriendGroup.sighted/searchSpot` 是空实现；`FriendGroup.down` 只记敌方士兵（`FriendGroup.java:268-276`）；
  - 友方存档键 `FsOwner/FsKind/FsHold`（`FriendlySoldier.java:121-143`）；
  - attack 到点转 hold（`FriendGroup.java:174`）；下 attack 命令在 `FriendGroup.attack`（`:251-262`）。
- **射线配额**：`SoldierPathBudget.ray` 超额就拒绝（`SoldierPathBudget.java:18,73-79`），所以"射线峰值 ≤ 48"恒成立，不能拿来验收。
- **look 间隔**：离玩家远时 10 或 20 tick（`SoldierPathBudget.java:93-95`）。
- **台架**：
  - `setup()` 对所有场景都会加 z=−9 的墙（`SoldierGameTest.java.txt:297`）；
  - P 行只有 x、z、pose、血量（`:162-163`）；
  - 修复前的 jar 用 `git worktree add <dir> <基线提交>`，再对那个目录跑 `build.sh.txt`（4A-S 用过这种做法）。

## 3 设计（定死）
### 3.1 连发合计（B2b）
- **新增纯类 `SoldierBurst`**：记一笔待结算，内容是目标实体 id、累计伤害、命中次数、首次命中 tick、最后一次命中 tick。
  - `add(targetId, dmg, now)`：没有待结算，或目标相同，就累加；目标不同，返回"先结算旧的"，再开一笔新的。
  - `due(now, burstOver)`：有待结算，并且满足以下任一条：
    - `burstOver`：本次连发结束，即 `SoldierGun.burstLeft == 0`、开始换弹，或离开 ENGAGE/ANGLE/PEEK；
    - `now − last ≥ GAP = 11`；
    - `now − first ≥ HOLD_MAX = 40`：最长保留。
  - 丢弃：`now − last > STALE = 100`（射手的 goal 长时间不 tick），不结算直接丢掉（R8）。
  - `GAP = 11` 的理由：同一射手对同一目标相邻两笔至少隔 11 tick，不会落进第一笔的 10 tick 冷却；两次连发之间的停顿 ≥ 16，不会把两次连发并成一笔。
  - `take()`：取出 {id, 总伤害, 次数}，然后清空。
- **调用**：
  - `SoldierFire.shoot` 加参数 `SoldierBurst burst`，可为 null。NPC 分支不再直接 `hurt`，改为 `burst.add`；换目标时先结算旧的那一笔。
  - Musket 路径：`SoldierDamage.attack` 只放开 `M_NPC` 分支。射手是活着的 `SoldierMob` 时，把伤害加进它的 burst，并标成"弹丸笔"；否则照旧直接 `hurt`。其他分支不动。
  - **弹丸笔不看 `burstOver`**，只按 GAP 和 HOLD_MAX 到期（R1）。原因：最后一发打出时 `burstLeft` 就已归零（`SoldierGun.java:44-46`），而 Musket 子弹还在飞，看 `burstOver` 会让后半段的每一发单独结算、落进冷却。
- **burst 挂在哪**：`SoldierMob.burst()` 懒建，第一次用到时才建。goal 不在构造时登记，避开字段初始化的顺序问题。
- **结算**：在 goal 每刻的睡眠早退之前，以及 `shoot` 之前，判断 `due`。到点就在本层按 id 找实体：
  - 活着：`hurt(mobAttack(shooter), 总伤害)`，记一行日志 `npc hit … dmg <总> hits <次数> dealt <实际扣血>`；
  - 已死或不在：丢弃。
  - 结算后如果射手自己已死（互杀嵌套），本刻直接 return，不再射击。
- **射手死亡**：`SiegeSoldier.die`、`FriendlySoldier.die` 里先结算射手的 burst，再走原逻辑。
- **打玩家、打载具**这两条路径都不变。

### 3.2 射击位（B3②、B4①）
- **新增纯类 `SoldierFirePos`**。
  - `int[] side(g, x,y,z, tx,tz)` 先取"挡住本格的那面墙"：
    - `covered` 的 x 向邻格实心，就是墙在 x 向，探身格取 z±1；
    - z 向邻格实心，就是墙在 z 向，探身格取 x±1；
    - 只有对角邻格实心，这一格不算射击位。
  - 探身格要求：能站，本身对目标没有掩护，并且从探身格胸高（y+1.5）往目标走 ≤ 6 格每一步都是空格。用新纯方法 `SoldierFirePos.clearLine(g, …, 6)` 判断：每 0.5 格取一个格子，全部空才算通，**未加载算挡**。不用 `SoldierShot.march` 的返回值：它在一路通畅、遇到未加载、首格实心时都返回 null（R3）。
  - 两侧都可以时，取离目标近的那一侧。
  - `is(...)`：本格 `covered`，并且 `side` 不为 null。
  - `fan(g, …, SoldierClaims claims, int member, long now, int[] used)`：扇环搜索（±45°、最多 `FAN_CELLS`），只收射击位，用 `claims.free` 跳过被占的格。
- **前进点**：`tacticSpot` 的双号成员改用 `SoldierFirePos.fan(朝目标, 8, min(12, d−4))`，找不到就不跃进。配额沿用 cover。
- **侧翼点**：单号成员朝原侧翼点方向，半径 6–12，找对目标的射击位；**补上 cover 配额**；找不到就不去侧翼。
- **撤退**（4B1 的 `retreatSpot`）：不变。
- **暴露交火时去射击位**（B7 的 AI 部分）：ENGAGE 状态、看得见目标、自己不在掩体里，并且 `engageT ≥ 20`、`coverRest == 0`。
  - look 时用 `SoldierFirePos.near(g, x,y,z, tx,tz, 8, claims, …, used)` **全向**找射击位（cover 配额），不用朝敌扇形（R4）。照 `SoldierCover.find` 的做法按圈由近到远，找到就停，最多 `NEAR_CELLS = 170` 列，`used[0]` 报查过的列数，计入 `coverCells`（N2）。找到就 `sense.firePosNear = true`，并作为 `cover` 的候选。
  - 优先级：挨打、换弹找掩体（现有 `needCover`）时，`cover` 取原有的 `SoldierCover.find` 结果；只有不需要那种掩体、并且暴露交火时，才取射击位。
  - `SoldierBrain` 的目标分支加一条：满足以上条件就进 COVER（复用"换掩体"那条路），在现有的 hurt→COVER 规则之后、ADVANCE 之前。
  - 这属于"敌兵少站空地"，用户 11-18 已同意。
- **守望（墙后、没有目标）**：
  - 条件：`sense.watch` 为真，即兵在掩体格里、有方向来源（3.6）、班在 30 s 内有过接触（`now − lastContact ≤ 600`）。
  - `watch` 为真并且最近一次接触来自**士兵**（`SoldierSquad.lastContactSoldier`，在 `sawEnemy` 时按目标是不是 `SoldierMob` 记下）时，HOLD 不转 PATROL。接触来自玩家时照常巡逻（R5）：用户同意的是"守点时没有目标也能探身"，没有同意"和玩家交火后停巡逻"。不在交火期间照常巡逻。
  - 每 60–100 tick（随机）在 `duel()` 里给出 `peekSpot = side(...)`、`peekOrigin = 当前格`，并亮一刻 `sense.watchPeek`。
  - `SoldierBrain`：`s.watchPeek && peekRest == 0 && !launcher && state == HOLD` 时进 PEEK，`peekType` 固定为 SHOULDER，不写 `lastPeek`。检查位置放在 MOVE 之后、PATROL 之前，不抢 HUNT 和 ANGLE。
  - 守望探身到位后，至少停留到下一次"看"之后（`max(SHOULDER_LOOK, look 间隔 + 1)`），再 RETURN。
- **普通 PEEK**（有最后见到的位置）：兵在射击位上时，`peekSpot` 用 `side()`，不用 1.3 格横移；其余照旧。
- **蹲**（B7 姿态）：`watch` 为真并且 HOLD、不移动时，pose 用 CROUCH。CROUCH 和 HOLD 之间切换加 10 tick 滞回（在 goal 里计时）。碰撞箱不变。

### 3.3 占位（B5）
- **新增纯类 `SoldierClaims`**，每班一个，挂在 `SoldierSquad`，不存档：
  - `free(x, z, member, now)`：只读判断。别的成员的有效占位离这里 < `SPACING = 2` 格时为假。搜索时只用它。
  - `take(x, z, member, now)`：选定之后才占；每个成员只占一个，新占位替换旧的。
  - `refresh(member, x, z, now)`：goal 每秒调用一次。成员到过占位格（离它 ≤ 1 格）之后，人在位就续期；到过之后又离开超过 3 格就释放。在路上不释放。
  - 过期：`now − 最后续期 > 200`。
  - `release(member)`：在 `SiegeInfantry.down` 和 `FriendGroup.down` 里调用。
- **传入 claims 的调用点**：look 的掩体搜索、`tacticSpot`、暴露交火时去射击位、`retreatSpot`、士兵追击点（3.5）。爆炸躲避的 `find` 不传，照旧。
- **报仇错开**：只偏追击点 `hunt`，不改 `lastSeen`，压制瞄准、PEEK、ANGLE、朝向都不受影响；并且只在 `tradeSoldier` 为真（击杀者是士兵）时才偏，追玩家不变。
  - 偏移量 =（成员在本班存活成员里的序号 − (存活数 − 1)/2）× 2 格，方向垂直于"自己到击杀点"。

### 3.4 残血不冲（B3①）
- `SoldierSense.weak`：血量 < 最大血量 × 0.5。
- `bounder = s.retreating || (!launcher && kind != LMG && !s.weak)`。DUCK、COVER、撤退跃进都不受影响。

### 3.5 追兵限距（B3③）
- goal 加字段 **`seenSoldier`**：
  - 选中目标时，按目标是不是 `SoldierMob` 记下（`lookEnemy`、`lookFriendly` 都要记）；
  - `duel()` 写报仇点时，取 `SoldierSquad.tradeSoldier`。
- `SoldierSquad.tradeSoldier`：`SiegeInfantry.down` 记"击杀者是 `SoldierMob`"，击杀者不明时为 false；`FriendGroup.down` 记 true。
- **士兵追击点**：只在 `seenSoldier` 为真时，于**丢失目标的那一刻**算一次（`aim` 从有变无的那一刻）；拿不到 cover 配额就下一刻重试，结果缓存到下次丢失目标（R2）。
  - 用 `SoldierFirePos.fan(朝 lastSeen, 2, 8)` 找射击位，带 claims。
  - 找到：`hunt` 设成它，到点容差 1 格。
  - 找不到：只令 `hunt = null`，**`lastSeen` 保留**，PEEK 和机枪的压制照旧（`SoldierBrainGoal.java:220`、`SoldierBrain.java:180,206-208`）。ANGLE 也照旧：ANGLE 原本要求 `s.searchPoint`（`SoldierBrain.java:190`），`hunt = null` 会让它进不去，所以新加 `SoldierSense.lastKnown`（= `seenSoldier && lastSeen != null`）。**只在士兵追击这一路**，ANGLE 的条件改为 `searchPoint || lastKnown`；追玩家那一路 `lastKnown` 恒为假，逐字不变（N1）。等 `lost ≥ PEEK_WINDOW`，或者离开 ENGAGE/ANGLE/PEEK/RETURN 之后，再一起清掉 `lastSeen` 和 `seenSoldier`，`hunt` 退回原逻辑（全城搜索点），不会卡住。
- `seenSoldier` 为假（追玩家）：`hunt` 的计算和基线逐字相同。

### 3.6 友方的方向来源与存档
- `ownSighting/threat/threatAt` 的实现从 `SiegeSoldier` 挪到 `SoldierMob`；`lookFriendly` 选中目标时也调。
- **`FriendlySoldier.holdYaw`**，新 NBT 键 **`FsHoldYaw`**（审卡 r1 同意新增），只在 `hold != null` 时写：
  - 下 hold 命令时，取主人当时的朝向；
  - 下 attack 命令时（`FriendGroup.attack`），取"主人到 attack 点"的方向；attack 到点转 hold 时沿用；
  - 旧档没有这个键时，取身体朝向（`Entity.load` 已经先把 `yBodyRot` 设成存档里的 yRot）。
- **守望的方向**：
  - 有 30 s 以内的 `threat()` 时，朝它；
  - 友方没有时：守点朝 `holdYaw` 方向 20 格；跟随时朝主人的朝向；
  - 敌兵没有 threat 时不守望。

### 3.7 诊断日志（BEH 要求；手雷卡共用）
- 调试开关下，按兵每 2 s 最多一行：
  - **"被墙挡"**：复用 look 已经算出的 `sees` 结果，**不另打射线**（R7）。候选里最近的敌人在 30 格内、但 `sees` 为假时，记 `[Soldier] blocked <id> -> <目标id> <距离>`；
  - **"对耗"**：失去目标不到 10 s、最后见到的位置在 8 格内、连续 ≥ 5 s 没有视线，记 `[Soldier] standoff <id>`。判定写成纯方法 `SoldierDuel.standoff(lostTicks, distToLastSeen, noSightTicks)`，手雷卡直接用。
- **射击日志**：每次开火（不论是否命中）记 `[Soldier] shot <id> kind <k>`（4D2b 防被动验收用）。
- **性能日志**：每秒记 `[Soldier] cost goalNs <均值/最大> coverCells <总数>`。

### 3.8 台架
- **新场景 `battle2`**，旧的 `battle` 保留：
  - 两道掩体墙（z=±15）改为每 3 格一个缺口，x ≡ 0 mod 3；
  - 只在 battle2 里，把 `setup()` 的 z=−9 墙在 x=−5 和 x=5 处各拆掉一列，造出两个墙端射击位；
  - 敌方班生成前先把玩家传送到 (0.5, 18.5)，班的命令点就在北墙后 3 格；不在生成后改 goal，免得被每秒的目标分配改回去（R8）。
- **P 行加字段**，由驱动独立计算，不用 `SoldierFirePos`：
  - `los`：用 `level.clip` 从兵的眼到最近敌人的胸口，是否通视；
  - `cov`：兵到最近敌人的方向上，1.5 格内有没有胸高实心方块；
  - `st`：大脑状态。用反射读：`Mob.goalSelector` 按 SRG 名 `f_21345_`，再读 `SoldierBrainGoal.brain`（我们自己的类，FART 不改名）。修复前后两个 jar 都能用，4B1 的 smoke 场景已经用过这种做法（R6）。
- **批量跑**：`run_batch.sh N SCENE JAR`，每轮新拷世界，不录像。
  - 修复前的 jar 按第 2 段的 worktree 做法从基线提交编，但**驱动、`beh_stats.py` 和 `[Soldier] cost` 那一行日志用新的**：把新驱动拷进基线 worktree 的台架目录，并只把 cost 日志补进基线 worktree，不改其他行为（R6）。修复后用新 jar。各在 battle2 上跑 10 轮有效轮。
  - 无接触的轮（双方都没进入 aim）作废，另跑补足，作废数列出。
  - 120 s 内没分出全灭的轮，全灭时间按删失记录。
- **`beh_stats.py` 新增指标**：
  1. **敌方开阔地兵·秒**：不在任何墙 2 格以内、在本方墙线敌侧、并且不在 PATROL/MOVE 状态的兵秒；
  2. **同射手冷却损失**：同一射手对同一目标、1 s 内的命中里，名义伤害没变成实际扣血的比例。修复后用 `dealt` 字段，修复前用血量差。跨射手的冷却损失照实列出，不设阈值；
  3. **伤害交换比**：用实际扣血计；
  4. **掩护下交火占比**：`aim` 并且 `los` 的兵秒里，`cov` 为真的比例；
  5. 间距（两种口径）、首次接触到全灭的时间、`cost` 日志的均值和最大值。

## 4 验收（不许删改）
1. **连发合计**（离线）：
   - 5 次 `add`，间隔 2 tick：`last + 10` 不到期，`last + 11` 到期；`burstOver` 立即到期，但弹丸笔不看 `burstOver`；`first + 40` 到期；`last + 101` 时丢弃不结算；`take` 的总伤害等于 5 × dmg、次数为 5；
   - 换目标时，`add` 返回"先结算旧的"；
   - 变异体："不累加"、"GAP 用 4"、"换目标不结算"、"不看 burstOver"要被杀。
2. **Musket 路径**：`SoldierDamage` 的 `M_NPC` 在射手是 `SoldierMob` 时走 burst（合同测试，或者把选择抽成纯方法）；其他分支和基线逐字相同。
3. **射击位**（离线，用格子世界）：
   - 墙端旁的格子：`is` 为真，`side` 返回墙外一格；
   - 墙中段：假；空地：假；
   - 斜向 30° 和 45° 的威胁，墙在 x 向时探身格取 z±1；
   - 反例：墙后第二排的格子，从探身格到目标的射线会撞墙，判假；
   - 只有对角邻格实心：假；
   - `fan` 只返回射击位，跳过被占的格；`near` 全向、按圈由近到远选最近的，超过 `NEAR_CELLS` 就停（`used[0] ≤ 170`）；
   - `clearLine`：首格实心判挡，未加载判挡；
   - 变异体："不要求探身格没有掩护"、"不查射线"、"探身轴取错"、"首格实心却判通"要被杀。
4. **占位**：
   - 同一格，第二个成员 `free` 为假；相距 2 格都可以；
   - 在路上（还没到过）离开超过 3 格不释放；到过之后再离开超过 3 格就释放；在位时续期，不过期；
   - 变异体："不比间距"、"在路上就释放"要被杀。
5. **残血**（离线大脑）：`weak` 时步枪手不前进跃进；撤退时照样跃进；对照：不 `weak` 时会进。
6. **守望探身**（离线大脑）：
   - `watchPeek` 时，HOLD、没有目标也进 PEEK（SHOULDER），然后 RETURN；
   - `watch` 并且最近接触来自士兵时，HOLD 不转 PATROL；对照：接触来自玩家、或不 `watch` 时会转；
   - 有搜索点（HUNT 条件成立）时，`watchPeek` 不抢 HUNT；
   - 变异体："watchPeek 放在 HUNT 之前"要被杀。
7. **暴露交火去射击位**（离线大脑）：ENGAGE、不在掩体里、`firePosNear`、`engageT ≥ 20` 时进 COVER；对照：在掩体里时不进。
8. **追兵限距**：
   - `seenSoldier` 为真：只在丢失目标那一刻算射击位；找不到时 `hunt` 为 null、`lastSeen` 保留，压制、PEEK 照旧，ANGLE 靠 `lastKnown` 照旧（大脑测试：`hunt` 为 null 且 `lastKnown` 时能进 ANGLE），等 `lost ≥ PEEK_WINDOW` 后才清掉，退回原逻辑；
   - `seenSoldier` 为假：`hunt` 和基线逐字相同（把 hunt 的选择抽成纯方法再单测）；
   - 报仇偏移只在 `tradeSoldier` 为真时生效，并且不改 `lastSeen`。
9. **存档**：`FsHoldYaw` 能写能读，旧档默认取身体朝向；attack 命令记录方向。台架里做一次存读档验证。
10. **真客户端批量**（battle2，修复前后各 10 有效轮）：
    - 同射手冷却损失：修复后 < 10%（修复前约 60%）；
    - 敌方开阔地兵·秒：修复后比修复前少 ≥ 30%；
    - 掩护下交火占比：修复后高于修复前，给出两组数值；
    - 间距：每秒最近一对的中位数 ≥ 2 格；
    - 交换比、全灭时间（含删失）、作废轮数：照实列出，不设阈值；
    - 性能：`cost` 日志的 goal 耗时均值 ≤ 修复前 × 1.3，掩体搜索格数照实列出。
11. **录像**：battle2 一轮，1–2 min，中文字幕标出射击位探身、连发合计结算（日志行）、残血不冲、追兵到射击位停下。≤ 5 MB。
12. **回归**：
    - 现有离线测试全过、变异体全杀；新测试在基线上失败（贴输出）；
    - 4B1 的撤退和放烟在 `SCENE=smoke` 下照旧：重跑一轮，日志里要有 `falls back`、`smoke registered`。
- **游戏内检查项**（交整合卡清单）：
  - 攻城中敌兵不再站在空地上对射；
  - 友方兵和敌兵交火能分出胜负、不长期对峙；
  - spark：同场景 ≤ 4B1 基线 × 1.10。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`feat/soldier-3` 上 2a14186a7（代码 + 离线测试）、acaa34067（台架）、2627a503b（代码审查 r1 M1–M6、S1–S10）、1f167d3d5（r2 N1、S11、S12）、80e941d28（到位/回原位按格判）、8f078ae8d（批量 r1：同一目标两次结算隔 GAP）、937bbc813（批量 r2：按目标记结算时刻）、ecca54a8f（审查 r3 V1：探身/缩回路径精度 0）、722d227fa（终审 M7：WIDE 超时不再重选 PEEK）；录像与结果见本段之后的提交。
- [x] 编译：soldier 包随台架单独编译 0 错误（`build.sh.txt`）；整包编译由整合会话做
- [x] 测试和变异体：`soldier checks: 16123 passed, 0 failed`；变异体 131 个全杀（最终提交 `722d227fa` 上全集）；pre-S8 基线合同照旧失败（24 条）
- [x] 新测试在基线上失败：把当前测试拷进基线 `7ce7bfbe2` 运行，编译即失败（`error: file not found: …/SoldierBurst.java`：新纯类不存在）
- [x] 无吞异常；`SoldierBurst` 随射手实体（死亡时结算 `flush`，过期 STALE 丢弃），`SoldierClaims` 随小队（死亡 `release`，200 tick 过期）
- [x] 协议、注册 ID：未改；NBT 只加 `FsHoldYaw`（只在 `FsHold` 存在时写；台架存读档往返 true，旧档取身体朝向 true）
- [x] 与整合线冲突文件：只在 `campaign/soldier/*`、`tools/ai/soldier*`、`tools/ai/test_soldier_rules.py`；整合线若改过同目录文件需人工合
- [x] 顶层类（新增 `SoldierBurst`、`SoldierFirePos`、`SoldierClaims`、`SoldierClaimView`、`SoldierChase`、`SoldierChaseTrack`、`SoldierCost` 均顶层，无匿名/内部类）；射线与掩体搜索只读已加载区块（`clearLine` 未加载算挡）

## 6 结果（执行者填）
- **实现与卡的差别**（代码审查 r1 认可）：
  - `SoldierFire.shoot` 不加参数，射手用 `instanceof SoldierMob` 取懒建的 burst；
  - 占位用过滤后的地面视图（`SoldierClaimView`）传给 `SoldierCover`，不改 `SoldierCover`；
  - 丢失士兵的追击记账抽成纯类 `SoldierChaseTrack`，按"最后见到后 `PEEK_WINDOW`"清除（报仇按击杀时刻）；
  - 报仇错开加在扇形的理想点上；`find` 的格数按上限 170 记（基线补丁同口径，`tools/ai/soldier/realgame/base-cost.patch.txt`）。
- **审查与实测中加的修复**：
  - 到位/回原位改按方块格判：探身格离原格正好 1 格，原来的"≤ 1.0 格"让兵一到探身格就算回来、留在外面（批量 r0 里 peek 采样 190 次、return 0 次）；
  - 同一目标两次结算至少隔 GAP 11 tick，按目标分别记（机枪连发中途按 GAP 结一笔、连发结束又结一笔；一次连发轮流打中 3 个目标时同一目标两笔相隔 6 tick）。
- **实测补充（超出 3.1 原文，代码审查 r3 认可）**：同一目标两次结算至少隔 GAP，按目标分别记（`SoldierBurst.dealt`）。证据：批量 r1 同射手冷却损失 27%（机枪连发中途按 GAP 结一笔、连发结束 2 tick 后又结一笔），r2 10.3%（一次连发轮流打中 435 → 436 → 434 → 435，435 两笔相隔 6 tick），r3 0.5%。
- **代码审查 r3 V1（运行已验）**：探身和缩回改用精度 0 的路径（目标格本身）。原版 `moveTo` 的路径精度为 1，1 格外的探身格被当成"已到"，兵不动：批量 r3 里 31% 的探身位移不到 0.3 格，多数探身拖到 `PEEK_RUN` 超时。修复后的数值见下表"V1 后"一列。
- **4.10 批量**（battle2，修复前 12 轮；修复后按最终代码 `ecca54a8f` 跑 10 轮，"V1 前"一列是 `937bbc813` 的 10 轮；均无作废轮；`video/4b3-batch.txt` 为最终一组）：
  | 指标 | 修复前 | 修复后（V1 前） | 修复后（最终） | 判定（按最终） |
  |---|---|---|---|---|
  | 同射手冷却损失（各轮平均） | 87.1% | 0.5% | 0.9% | < 10%，过 |
  | 跨射手冷却损失 | 45.7% | 0.0% | 24.4% | 照列（原版行为，卡 7 段） |
  | 敌方开阔地兵·秒（每轮均值） | 59.8 | 27.3 | 24.2 | −60%（≥ 30%），过 |
  | 掩护下交火占比（卡的口径 `cov`） | 0.3% | 0.5% | 0.2% | **未过**（两边都接近 0，见下注） |
  | 交火时 1.5 格内有掩体（补充口径） | 54.9% | 61.6% | 58.8% | 照列（高于修复前） |
  | 间距：每秒最近一对中位数 | 2.9 | 3.8 | 3.3 | ≥ 2 格，过 |
  | 间距：每人到最近队友中位数 | 4.1 | 4.4 | 3.9 | 照列 |
  | goal 耗时均值（ns） | 87 161 | 89 593 | 106 813 | ×1.23（≤ 1.3），过 |
  | goal 耗时最大（ns） | 51.6 M | 52.7 M | 56.7 M | 照列 |
  | 掩体搜索格数 / s | 480 | 292 | 370 | 照列 |
  | 实际扣血（敌方打出 / 友方打出，每轮均值） | 72.9 / 71.7 | 50.4 / 51.4 | 52.2 / 60.7 | 照列 |
  | 全灭时间（首次瞄准起，s） | 59, 98, 94, 49, 56, 54, 68, 105, 95；删失 3 | 65, 74；删失 8 | 89, 40, 52；删失 7 | 照列 |
  - 终审 M7（离线已验，未重跑批量，审查者同意）：WIDE 探身超过 `PEEK_RUN` 后通用 PEEK 规则会重选 PEEK（状态不变、`entered()` 不调用），兵在 4 格外的空地上最长停到丢失目标满 240 tick；这就是下一条里 6–12 s 的探身。修法：通用 PEEK 规则加 `state != PEEK`，离线测试与变异体。此 bug 自 SOLDIER-3 就有。
  - V1 验证：修复后每秒采样里探身状态多数只出现 1 次（V1 前多数 2 次，即 `PEEK_RUN` 超时），缩回 7 次全部在 1 s 内结束；位移不到 0.3 格的探身由 31% 降到 12%。仍有 9/42 次探身状态连续 6–12 s，即上一条 M7（已修）。
  - 注：卡定的 `cov`（朝最近敌人 1.5 格内胸高方块）在 battle2 里两边都接近 0——墙 2 格高，视线通就意味着那个方向胸前没有方块，这个口径在本场景量不出差别；补充口径（交火时周围 1.5 格内有墙）修复后高于修复前。此项按卡原文判"未过"，请审查者/用户裁定口径。
  - **对峙变长**：修复后 10 轮里 7 轮 120 s 未分出全灭（修复前 3/12）。这是第 7 段已列的风险（开阔地找不到射击位时不跃进、不侧翼）；破局留给手雷卡（"对耗"判定已在本卡给出）和 4B2。整合卡"分出胜负"那一项预计不过，请用户知悉。
- **4.11 录像**：`tools/ai/soldier/realgame/video/4b3-battle2.mp4`（110 s，3.4 MB，中文字幕 14 条：墙端探身/缩回、连发合计结算的日志数值、残血不跃进、追兵停在射击位、伤亡）。
- **4.12 回归**：离线全过、变异体全杀；`SCENE=smoke` 一轮日志有 `falls back` 1 行、`smoke registered` 3 行（`video/4b3-smoke-regression.txt`）。
- **游戏内检查项**（交整合卡）：攻城中敌兵不再站在空地上对射；友方兵和敌兵交火能否分出胜负（台架里多数不能，见上）；spark：同场景 ≤ 4B1 基线 × 1.10。
- 编译通过、台架运行已验；整包编译与游戏内运行待整合会话验。

## 7 风险与未知
- **连发结算的遗留**：换目标时 `addHit` 立即结算旧的一笔、射手死亡时 `flush` 立即结算，这两处不受"同目标隔 GAP"约束；11 tick 内 A → B → A 来回切换时，A 的第二笔仍可能落进冷却（实测损失 0.5%）。
- **难度变化**（用户 11-18 已同意掩体纪律、B2 选 b）：
  - 兵打兵每次连发的伤害是现在的 3–5 倍，交火变快；
  - 敌兵少站空地，暴露时会去射击位，玩家更难打到；
  - 友方也更会用掩体。
- **连发结算有延迟**：最多约 0.5 s（GAP 11 tick），封顶 2 s（HOLD_MAX 40 tick）。目标在这期间进了掩体，伤害照样结算（命中时已经判定过）。
- **两名射手同时打同一目标**：后结算的那一笔仍受原版冷却影响，只结算差额。这是原版行为，不另处理；台架里单独列出这一项。
- **射击位不等于有视线**：射击位用射线近似判断"能看见"，真视线仍由"看"的射线决定。
- **守望会周期性暴露**：墙后的兵周期性露出 1–2 s，敌我都一样，这是有意为之。
- **可能长期对峙**：开阔地上找不到射击位时，侧翼和前进都会取消。破局靠手雷卡（"对耗"判定已在本卡给出）和 4B2 的路线。整合卡"分出胜负"那一项有风险。
- **姿态与射线高度不一致**：按 ANIM 卡，CROUCH 之后的瞄准画成跪姿，但射线仍从站姿眼高出发。只是视觉错位。

## 8 审查结论（审查者填）
- **审卡 r1（Opus 5.5 子会话，最高强度，11-18）：有条件通过**。必改 M1–M11：
  - M1 Musket 路径；
  - M2 GAP 改为 11，加连发结束条件和最长保留；
  - M3 burst 懒建，结算后射手已死就停，最长保留；
  - M4 射击位探身轴取挡墙方向，加射线检查；
  - M5 守望接进状态机（SHOULDER、MOVE 之后 PATROL 之前、不写 lastPeek、watch 时不转 PATROL、看过一次再回）；
  - M6 追兵：lastSeen 变化才算一次，找不到就清 lastSeen，容差 1 格；
  - M7 占位：free/take 分开，到过才释放，写明调用点，侧翼补配额；
  - M8 报仇错开：只偏 hunt，只在 tradeSoldier 时偏，序号公式；
  - M9 FsHoldYaw：attack 命令时记录，跟随时的方向，只在 hold 时写；
  - M10 B7 的 AI 部分：暴露交火时去射击位；
  - M11 验收口径：只判敌方开阔地、同射手冷却损失、驱动独立计算 los/cov、cost 日志、作废轮、删失、实际扣血、worktree 做法、battle2 坐标。
  - 疑问也已采纳：CROUCH 滞回、跪姿视觉错位记入风险、守望看过一次再回、"对耗"判定、"被墙挡"诊断。
  - r2 已改入。
- **核对 r2（同一子会话）：仍需改 R1–R8**：
  - R1 弹丸笔不看 burstOver；
  - R2 追兵在丢失目标那一刻算，找不到时 lastSeen 保留到 PEEK_WINDOW；
  - R3 自写 clearLine，未加载算挡；
  - R4 暴露交火用全向 near，写明和 needCover 的优先级；
  - R5 只有接触来自士兵才停巡逻；
  - R6 基线 worktree 用新驱动、补 cost 日志，st 用反射读；
  - R7 被墙挡日志复用 sees，不另打射线；
  - R8 不许碰写明 M_NPC 例外、删 SoldierRigPlan 名字、STALE 100 丢弃、battle2 先传送玩家再生成。
  - r3 已改入。
- **核对 r3（同一子会话）：仍需改两条**。N1：找不到射击位时 ANGLE 进不去，加 `lastKnown`，只在士兵追击那一路生效；N2：`near` 按圈搜索，找到即停，上限 170 列。r4 已改入。
- **核对 r4（同一子会话）：通过**。提示一条，留给代码审查：`lastKnown` 写成 `seenSoldier && lastSeen != null`（卡里已改），验收 8 的测试加对照："`seenSoldier` 为假时 `lastKnown` 为假"。
- **代码审查 r1（Opus 5.5 子会话，高强度）：有条件通过**，必改 M1–M6（报仇因 `brain.lost` 失效、占位被候选点覆盖、守望探身未看即回、守望推迟巡逻、卡列变异体缺失、goal 层无测试），建议 S1–S10；已改（2627a503b）。
- **复审 r2：有条件通过**，N1（`tradeTaken` 挡住玩家击杀的报仇重写）与 S11、S12 已改（1f167d3d5）；N2 全集变异体已跑。
- **复审 r3：有条件通过**，连发"同目标隔 GAP"通过（登记为实测补充）；V1（探身/缩回路径精度 1 走不进相邻格）已改并批量验证（ecca54a8f）。
- **终审：修后合**，M7（WIDE 超时重选 PEEK，自 SOLDIER-3）已改（722d227fa），离线全集 16123 通过、变异体 131 全杀。
  - 裁定：主口径 `cov` 判"未过（口径失效）"，不阻断合线——2 格高墙后 `los` 与 `cov` 几乎不能同时为真，两边都约 0；以开阔地兵·秒 −60%（强证据）与补充口径 54.9% → 58.8%（弱佐证）说明意图。验收文字不改，结论照记，请整合卡告知用户。
