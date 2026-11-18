# SOLDIER-4B3 掩体纪律（连发合计伤害、射击位、占位、残血不冲、追兵限距）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Opus 审卡）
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
  - 打玩家的伤害（`SoldierDamage`、`PLAYER_DAMAGE`），射程、精度数值；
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

## 2 已证事实（基线 b97d35c28）
- **兵打兵命中**：`SoldierFire.shoot` 的 NPC 分支直接调 `body.hurt(mobAttack(s), NPC_DAMAGE[kind])`，然后 `npcHit` 记日志。
- **原版受伤冷却**：1.20.1 `LivingEntity.hurt` 在 `invulnerableTime > 10` 时，只结算超过上一次伤害的差额。
- **连发参数**：
  - 步枪：间隔 2 tick，一次连发 3–5 发，停 20–40 tick；
  - 机枪：间隔 2 tick，一次 8–15 发，停 16–30 tick；
  - 精确射手：间隔 32 tick，一次 1 发。
  - 出处：`SoldierKind.INTERVAL/BURST/PAUSE`；`SoldierGun.fire` 管连发计数 `burstLeft`。
- **实测**：两轮 4D2a 里兵打兵命中 60–62% 是白打，其中 58/59 和 51/55 是"前 1 秒内同一射手对同一目标已有一发计数"（BEH 第 1 段）。
- **掩体判定**：`SoldierCover.covered(g,x,y,z,tx,tz)` 要求朝向威胁一侧的胸高格（y+1）是实心，所以掩体格正面看不见敌人。`find` 半径 6、最多 170 格，`fan` 在 4B1 加了扇形；两者都没有占位。
- **占位先例**：`SoldierSquad.takeDuckSpot` 按一次躲避的序号清空，间距 `SoldierThreats.SPREAD`。
- **侧翼和前进点**：`SoldierBrainGoal.tacticSpot`。
  - 单号成员去侧翼点，位置是"目标往射手方向退 4 格、再往侧面 10 格"，只检查能站；
  - 双号成员走 `SoldierCover.ahead`，要求有掩护。
  - 撤退时走 `retreatSpot`（4B1）。
- **PEEK**：`SoldierDuel.choose` 要有最后见到的位置，并且 `lost < PEEK_WINDOW(240)`（`SoldierBrain.choose`）。肩部探身偏 1.3 格，大幅横移偏 4 格。
- **追击**：`hunt = lastSeen`，或全城搜索点（`SoldierBrainGoal.tick`），HUNT 最多 300 tick。
  - 报仇：`duel()` 把小队的击杀者位置（`tradeX/Z`）写进 `lastSeen`，`seenOwn=false`。
  - 小队记击杀者位置的地方：`SiegeInfantry.down`，不知道击杀者时记阵亡者自己的位置；`FriendGroup.down` 只记敌方士兵。
- **`npc` 字段每次"看"都会先清空**，追击时一定是 null，不能用来判断追的是不是士兵（BEH r4）。
- **友方的方向来源**：`ownSighting` 只在 `lookEnemy` 里调，`threat()` 和 `threatAt()` 只有 `SiegeSoldier` 覆写；`FriendGroup.sighted/searchSpot` 是空实现。
- **友方存档键**：`FriendlySoldier` 只存 `FsOwner`、`FsKind`、`FsHold`。attack 到点后，`FriendGroup` 会把它转成 hold（`hold = attack 点`）。
- **姿态**：持枪站立是 `SoldierPose.HOLD`；CROUCH 已有降级画法（`drawCrouch`，4A-S）。

## 3 设计（定死）
### 3.1 连发合计（B2b）
- 新增纯类 **`SoldierBurst`**，每个兵的 goal 持有一个，记录一次待结算：目标实体 id、累计伤害、命中次数、最后一次命中的 tick。
  - `add(targetId, dmg, now)`：
    - 没有待结算，或目标相同：累加；
    - 目标不同：返回"先结算旧的"，再开新的一笔。
  - `due(now)`：有待结算，并且 `now − last ≥ GAP`。`GAP = 4`，比最短连发间隔 2 tick 多两个 tick。
  - `take()`：取出 {id, 总伤害, 次数}，然后清空。
- `SoldierFire.shoot` 的 NPC 分支：给 goal 加一个累加入口，不直接 `hurt`，改为 `burst.add`。
  - `SoldierFire.shoot` 的签名加一个 `SoldierBurst` 参数，可为 null；为 null 时照旧，供台架和旧调用用。
  - 换目标时，先结算旧的那一笔。
- **结算**：goal 每 tick（在睡眠早退之前）判断 `due`。到点就按 id 在本层找实体：
  - 实体活着：`hurt(mobAttack(shooter), 总伤害)`，并记一行 `npcHit` 日志（伤害写总数，附命中次数）；
  - 实体死了或不在：丢弃。
- **兵本身死亡**：`SoldierMob.die` 时，把它这个 goal 未结算的那一笔立即结算（`SoldierMob` 持有 goal 的 `SoldierBurst` 引用，goal 构造时登记），免得死前打出的连发丢失。
- 打玩家这一路、打载具这一路都不变。

### 3.2 射击位（B3②、B4①）
- 新增纯类 **`SoldierFirePos`**：
  - `boolean is(g, x,y,z, tx,tz)`：本格对 (tx,tz) 有掩护（`covered`），并且左侧或右侧相邻格（垂直于威胁方向的 ±1 格）能站、对 (tx,tz) 没有掩护。这一格叫"探身格"。
  - `int[] side(g, x,y,z, tx,tz)`：返回探身格 {x,y,z}，左右都可以时取离目标近的那一侧。
  - `int[] fan(g, x,y,z, dirX,dirZ, rMin,rMax, tx,tz, SoldierClaims claims, int member, long now, int[] used)`：和 `SoldierCover.fan` 一样的扇环搜索（±45°、最多 `FAN_CELLS`），只收射击位，并跳过被别人占用的格。
- **前进点（双号成员）**：`tacticSpot` 改用 `SoldierFirePos.fan(朝目标, 8, min(12, d−4))`，找不到就不跃进（tactic 为 null），不再退回老的 `find`。
- **侧翼点（单号成员）**：方向朝原侧翼点，半径 6–12，在扇形里找对目标的射击位；找不到就不去侧翼。
- **撤退**（4B1 的 `retreatSpot`）：不变，还用 `SoldierCover.ahead`。撤退只要求有掩护，不要求能看见敌人。
- **守着探身（无目标）**：兵在掩体格、没有目标、HOLD 或 ANGLE 状态、有方向来源（3.6）时，每 100–160 tick（随机）做一次"守望探身"：
  - goal 设 `sense.watchPeek = true`，并给出 `peekSpot = side(...)`、`peekOrigin = 当前格`；
  - `SoldierBrain` 在 `s.watchPeek && peekRest == 0` 时进 PEEK，不要求 `lost < PEEK_WINDOW`；
  - 到点看 `SHOULDER_LOOK` tick 后回原格（RETURN），复用现有的 PEEK 和 RETURN。
  - 看见目标就照常 ENGAGE。

### 3.3 占位（B5）
- 新增纯类 **`SoldierClaims`**，每班一个，挂在 `SoldierSquad`，不存档：
  - `boolean take(x, z, member, now)`：如果有别的成员的占位离这里 < `SPACING = 2` 格，并且还没过期，返回 false；否则记下或更新本成员的占位（每个成员只占一个），返回 true。
  - `release(member)`。
  - 过期：`now − claimedAt > 200`，或者本成员离占位格超过 3 格（goal 每秒调一次 `refresh` 检查）。
  - 成员阵亡时释放：`SiegeInfantry.down`、`FriendGroup.down` 里调用。
- `SoldierCover.find/fan/ahead` 和 `SoldierFirePos.fan` 都改成可以传入 claims；传入 null 时不检查占位，老调用照旧。
- **报仇错开**：`duel()` 写报仇点时，按成员加横向偏移 `(member % 3 − 1) × 2` 格（垂直于"自己到击杀点"的方向）。

### 3.4 残血不冲（B3①）
- `SoldierSense.weak`：血量 < 最大血量 × 0.5。
- `SoldierBrain.choose` 里，向前跃进（非撤退的 ADVANCE）要求 `!s.weak`：`bounder = s.retreating || (!launcher && kind != LMG && !s.weak)`。DUCK、COVER、撤退跃进都不受影响。

### 3.5 追兵限距（B3③）
- goal 加字段 **`seenSoldier`**：
  - 选中目标时，按目标是不是 `SoldierMob` 记下（`lookEnemy` 和 `lookFriendly` 都要记）；
  - `duel()` 写报仇点时，取 `SoldierSquad.tradeSoldier`。
- `SoldierSquad` 新增 **`tradeSoldier`**：
  - `SiegeInfantry.down` 写入"击杀者是 `SoldierMob`"，击杀者不明时记 false；
  - `FriendGroup.down` 写 true（友方那一路只记敌方士兵）。
- `hunt` 的计算：`seenSoldier` 为真时，`hunt` = `SoldierFirePos.fan(朝 lastSeen, 2, 8)` 找到的射击位；找不到就不追（hunt 为 null，原地守）。`seenSoldier` 为假时（追玩家、全城搜索点），完全照旧。

### 3.6 友方的方向来源与存档
- 把 `ownSighting/threat/threatAt` 的实现从 `SiegeSoldier` 挪到 `SoldierMob`（两边共用），`lookFriendly` 选中目标时也调 `ownSighting`。
- **守点朝向**：`FriendlySoldier.holdYaw`（float），新 NBT 键 **`FsHoldYaw`**。
  - 下 hold 命令时取主人当时的朝向；
  - attack 到点自动转成 hold 时，取"兵到 attack 点"的方向；
  - 旧存档没有这个键时，取兵当前的身体朝向。
- 守望探身的方向：有 `threat()`（30 s 以内）时朝它；友方没有时朝 `holdYaw` 方向 20 格处；敌兵没有 threat 时不做守望探身。

### 3.7 墙后蹲着等（B7）
- `SoldierBrain`：HOLD 状态并且 `s.inCover && !s.moving` 时，pose 用 CROUCH，不改状态和碰撞箱。
- `inCover` 现在只在有威胁点时计算；没有威胁点、但有方向来源（3.6）时，也按方向来源 20 格处的点计算。

### 3.8 台架（B6 和验收基线）
- **battle 场景改版**（新场景名 `battle2`，旧的 `battle` 保留）：
  - 两道墙改为每 3 格一个缺口；
  - z=−9 那道墙两端各留 1 格缺口，制造墙端射击位；
  - 敌方班的 goal 改为北墙后 3 格，不在小屋下。
- **批量跑**：`run_batch.sh N SCENE`，每轮新拷世界、关录像、只出日志。
- **`beh_stats.py` 新增客观指标**：
  1. 每方"开阔地兵·秒"：不在任何墙 2 格以内、并且在本方墙线敌方一侧的兵秒数；
  2. 伤害交换比：敌方受到的总伤害 / 友方受到的总伤害，取自 `npcHit`；
  3. 首次接触到一方全灭的时间；
  4. 兵打兵命中的白打比例；
  5. 射击位使用率：瞄准时站在射击位或探身格上的兵秒占比；
  6. 间距：两种口径。
- 修复前用基线 jar（台架 `basewt` 做法），修复后用新 jar，各在 `battle2` 上跑 10 轮。

## 4 验收（不许删改）
1. **连发合计**（离线）：
   - 同一目标 5 次 `add`，间隔 2 tick：在 `last + 3` 不到期，`last + 4` 到期；`take` 的总伤害等于 5 × dmg，次数为 5。
   - 中途换目标：`add` 返回"先结算旧的"，旧的那一笔数值正确。
   - 变异体："不累加"、"到期判断用 >"、"换目标不结算"要被杀。
2. **射击位**（离线，用格子世界）：
   - 2 格高的墙，墙端旁的格子：`is` 为真，`side` 返回墙外一格；
   - 墙中段的格子：`is` 为假（两侧都有掩护）；
   - 空地：`is` 为假；
   - `fan` 只返回射击位，并跳过被占的格。
   - 变异体："不要求探身格没有掩护"、"不要求本格有掩护"要被杀。
3. **占位**：
   - 两个成员占同一格：第二个返回 false；相距 2 格：都成功；
   - 过期或 `release` 之后可以再占；成员换格时旧的占位自动更新。
   - 变异体："不比间距"要被杀。
4. **残血**（离线大脑）：
   - `weak` 时，步枪手在轮到本组时不进 ADVANCE；
   - 撤退时（`retreating`）照样跃进；
   - 对照：不 `weak` 时会进。
5. **守望探身**（离线大脑）：`watchPeek` 时，没有目标、HOLD 状态也能进 PEEK 并 RETURN；对照：`watchPeek` 为假、没有最后见到的位置时不进。
6. **追兵限距**：`seenSoldier` 为真时，`hunt` 只取射击位，找不到就为 null；`seenSoldier` 为假时，`hunt` 和基线逐字相同（合同测试，或者把 hunt 的选择抽成纯方法后做单测）。
7. **存档**：`FsHoldYaw` 能写能读；旧存档没有这个键时取身体朝向（离线做不了的部分，由台架的存读档验证）。
8. **真客户端批量**（`battle2`，修复前后各 10 轮）：
   - 兵打兵白打比例：修复后 < 10%（修复前约 60%）；
   - 每方开阔地兵·秒：修复后比修复前少 ≥ 30%；
   - 射击位使用率：修复后 ≥ 50%；
   - 间距：每秒最近一对的中位数 ≥ 2 格；
   - 交换比、全灭时间：照实列出，不设阈值。用户关心的是"不蠢"，胜负比例不定死；
   - 性能：单 tick 射线峰值 ≤ 48；掩体搜索每 tick 不超过现有配额（日志里的 `rays peak/tick` 和 cover 计数）。
9. **录像**：`battle2` 一轮 1–2 min，中文字幕标出：射击位探身、连发合计结算（日志行）、残血不冲、追兵到射击位停下。≤ 5 MB。
10. **回归**：现有离线测试全过、变异体全杀；新测试在基线上失败（贴输出）。4B1 的撤退和放烟在 `SCENE=smoke` 下照旧（重跑一轮，日志里要有 `falls back`、`smoke registered`）。
- 游戏内检查项（交整合卡清单）：
  - 攻城中敌兵不再站在空地上对射；
  - 友方兵和敌兵交火能在 10 s 内分出胜负；
  - spark：同场景 ≤ 4B1 基线 × 1.10。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：soldier 包单独编译 0 错误，台架编译通过；整包编译由整合会话做
- [ ] 测试和变异体：通过数
- [ ] 新测试在基线上失败（贴输出）
- [ ] 无吞异常；新增状态（`SoldierBurst`、`SoldierClaims`）随实体或小队释放
- [ ] 协议、注册 ID：未改；NBT 只加 `FsHoldYaw`（审卡同意后）
- [ ] 与整合线冲突文件
- [ ] 顶层类；只读已加载区块

## 6 结果（执行者填）

## 7 风险与未知
- **难度变化**（用户 11-18 已同意掩体纪律、B2 选 b）：
  - 兵打兵每次连发的伤害是现在的 3–5 倍，交火变快；
  - 兵少站空地，玩家更难打到敌兵；
  - 友方也更会用掩体。
- 连发结算有最多 4 tick 的延迟：目标在这期间换了位置、进了掩体，伤害照样结算（命中时已经判定过了）。
- 两名射手的连发同时到达同一目标：后结算的那一笔仍受原版受伤冷却影响，只结算超出的差额。这是原版行为，不另做处理。
- 射击位的"能看见"是几何近似：探身格对目标没有掩护，不等于真有视线。真视线仍由"看"的射线决定。
- 守望探身会让墙后的兵周期性露出 1–2 s，敌我都一样，这是有意为之。

## 8 审查结论（审查者填）
