# SOLDIER-4D1 士兵"身体 + 阵营 + 所属"抽象（只重构，行为不变）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待审卡）
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md) 第 6 段 4D1；审卡 M5 / M13（"阵营参数化"实际是三条链路的重写，先单独抽一层）
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py` 和 `test_siege_*`
- 审查：审卡用 Claude Opus 5.5 / 最高 子会话；代码审查用 Claude Opus 5.5 / 最高 子会话（PL-022：碰友伤链路）。审查者不是执行会话。
- 基线：`origin/integrate-20261014@52fbe4d6f`（含 4A）｜分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，本卡不碰坐标、船体、协议、存档，无直接命中。TK-004 / TK-018 / TK-019 留给 4D2 / 4E。
- 文件范围：只动 `campaign/soldier/*`。
- 不许碰：
  - Registry ID、NBT、SavedData、网络。
  - `campaign/siege/*`（SIEGE 会话）、`ai/ground/*`（GV-21 会话）、`crew/*`。
  - 任何数值和行为。本卡只重构。

## 1 目标与玩家可见结果
玩家看不出任何变化。为 4D2 的友方步兵铺路：大脑、开火、伤害、威胁反应不再写死"战役敌兵"，改成通过三个接口问：
- 我是哪个**身体**；
- 我属于哪个**阵营**；
- 我的**所属**是谁：给我小队、记忆、让路信息，听我报告看到了什么。

## 2 已证事实（基线 52fbe4d6f）
- `SiegeSoldier` 是 final 类（`SiegeSoldier.java:27`），只有一个 goal `SoldierBrainGoal`（`:84`）。
- **`SoldierBrainGoal` 直接认 `SiegeSoldier` 的地方**：
  - 字段 `s`（`:47`）、构造（`:82`）；
  - 遍历同镇队友：`SiegeInfantry.of(s.town())`（`:265`、`:490`、`:567`）；
  - 用到 `s.town()`、`s.squad`、`s.member`、`s.goalX/goalZ/hasGoal`、`s.kind()`、`s.recentlyHurt()`、`s.hitDirectlySince()`、`s.shout()`、`s.setSoldierPose()`，共约 30 处。
- **`SoldierBrainGoal` 对城镇 / 围城的直接调用**：
  - `SiegeInfantry.aside`、`squad`、`searchSpot`、`visited`、`searchOf`、`sighted`、`relocate`；
  - `SiegeSightings.report`：给 GV-21 共享视野报点；
  - `CampaignIntel.exempt` / `playerShip`：玩家免战和坐船判断，两个阵营都该用，保留。
- **`SoldierFire`**：`muzzle`、`shoot`、`seek`、`launch`、`rocket` 都收 `SiegeSoldier`（`:49-180`）。火箭和 Verba 弹盖 `CampaignSource` 戳，值为 `SOURCE - town`（`:167`、`:196`）。
- **`SoldierMusket.fire`**（`:65`）收 `SiegeSoldier`，弹也盖戳（`:76`）。
- **`SoldierDamage`**：`source(l, SiegeSoldier)`（`:33`）用玩家专用伤害类型 `soldier_shot`；`attack`（`:49`）按 `instanceof SiegeSoldier` 改写 Musket 命中。
- **`SiegeSoldier.friendly`**（`:177` 起）：来源是 `SiegeSoldier`，或弹上有 `CampaignSource` 戳，就免伤。
- **`SoldierThreatEvents.own`**（`:55`）按 `instanceof SiegeSoldier` 判"自己人的爆炸"；`air`（`:59-62`）收 `Collection<SiegeSoldier>`。
- **`SiegeInfantry`**：44 处，属于"敌方所属"本身，本卡不拆，只让它实现所属接口。
- **外部**：`ai/ground/GroundCoaxFire.java:53` 用 `!(e instanceof SiegeSoldier)` 让战役坦克的同轴机枪不打战役步兵。这个文件归 GV-21，本卡不改；4D2 加友方兵时，必须让同轴机枪会打友方兵，这条写进 4D2 的接口通知。
- **离线测试**：基线 15595 项全过，32 个变异体全部被杀；`SoldierSiegeSim` 的 SIM_GATES 输出是可以逐行比对的固定数字（种子固定）。

## 3 设计（定死）
### 3.1 新增（全部顶层类，包 `campaign.soldier`）
- **`SoldierSide`（纯）**：
  - 常量 `ENEMY = 0`（战役一方）、`FRIENDLY = 1`（玩家一方）。
  - `hostile(a, b)`：两方不同就互为敌人。
  - `immune(targetSide, sourceSide, stamped)`：同阵营免伤；盖了 `CampaignSource` 戳的弹只对 ENEMY 免伤。
- **`SoldierBody`（接口）**：大脑、开火、伤害只通过它看身体。
  - `PathfinderMob mob()`
  - `int kind()`、`int side()`、`int member()`
  - `boolean hasGoal()`、`double goalX()`、`double goalZ()`
  - `boolean recentlyHurt()`、`boolean hitDirectlySince(int ticks)`
  - `void shout(int line, long now)`、`void setSoldierPose(int pose)`
  - `SoldierOwner owner()`：返回这个身体的所属。
  - `long stamp()`：弹要盖的 `CampaignSource` 值，0 表示不盖。敌兵返回 `SoldierFire.SOURCE - max(0, town)`，与基线相同。
- **`SoldierOwner`（接口）**：原来对 `SiegeInfantry` 的静态调用，全部改成调它。
  - `SoldierSquad squad(SoldierBody b)`
  - `Collection<? extends SoldierBody> mates(SoldierBody b)`：同所属，敌方就是同镇；调用方自己按班过滤。
  - `double[] aside(SoldierBody b)`：给坦克让路。
  - `Vec3 searchSpot(SoldierBody b, long now)`、`void visited(SoldierBody b)`、`SoldierSearch search(SoldierBody b)`
  - `void sighted(SoldierBody b, Vec3 at, Entity seenPlayerOrNull, long shipOrZero, long now)`：敌方实现写城镇记忆，并报给 GV-21 共享视野；4D2 的友方实现什么都不做（PL-022 4D 定死要求第 4 条）。
  - `boolean relocate(ServerLevel l, SoldierBody b)`
- **`SiegeOwner`**：敌方所属的实现。单例，全部转调 `SiegeInfantry` 现有的静态方法，代码搬过去，行为一字不变。

### 3.2 修改
- **`SiegeSoldier`**：
  - `implements SoldierBody`；`side()` 返回 ENEMY；`owner()` 返回 `SiegeOwner.INSTANCE`；`goalX()` 等是现有字段的 getter。
  - `friendly(source)` 改成：来源实体（或直接实体）是 `SoldierBody` 时用 `SoldierSide.immune(ENEMY, 来源阵营, 有戳)`；否则只看戳。只有敌兵存在时结果和基线相同。
- **`SoldierBrainGoal`**：
  - 构造参数和字段改成 `SoldierBody`。用到 Mob 的地方（导航、看向、位置、跳跃）走 `body.mob()`，或在构造时缓存一个 `PathfinderMob m`。
  - 所有 `SiegeInfantry.*` 调用和 `SiegeSightings.report` 都换成 `body.owner().*`。
  - 遍历队友改用 `owner().mates(body)`。
  - **不得再 import 或引用 `SiegeSoldier` / `SiegeInfantry` / `SiegeSightings`**，验收里有 grep 检查。
- **`SoldierFire`、`SoldierMusket`**：参数改成 `SoldierBody`。按 `stamp()` 盖 `CampaignSource` 戳，值为 0 时不盖；只有敌兵存在时与基线相同。
- **`SoldierDamage`**：
  - `source(l, SoldierBody)`。
  - `attack` 改认 `d.getEntity() instanceof SoldierBody b && b.side() == ENEMY`：玩家专用伤害表现在只给敌兵用，友方兵打玩家的规则在 4D2 定（友方兵不打玩家）。
- **`SoldierThreatEvents`**：
  - `own()` 改成"来源是 `SoldierBody` 且阵营是 ENEMY，或有戳"，即 `SoldierThreats.ownSource` 的输入按阵营算。
  - `air()` 的参数改成 `Collection<? extends SoldierBody>`。
- **`SiegeInfantry`**：只改签名，适配新接口（例如 `call` 收 `SoldierBody`），逻辑不动。
- 渲染器、`SoldierContent`、注册不动。

### 3.3 不做
- 新实体、友方行为、NPC 之间互相当目标（4D2 做）。
- 改 `GroundCoaxFire`：4D2 时通知 GV-21。
- 改任何常量或数值。

## 4 验收（不许删改）
- **行为不变（主证据）**：
  - `test_soldier_rules.py` 通过数 ≥ 基线 15595，0 失败。
  - 32 个原有变异体全部被杀；锚点因签名变化失效的，改成等价的新写法，不许删。
  - `SoldierSiegeSim` 的 SIM_GATES 输出与基线**逐行相同**。交付时贴两次输出的 diff，应为空。
- **SIEGE 回归**：`test_siege_air_entry` / `air_trace` / `glue` / `hud_cache` / `rules` / `tanks` 全过（`tank_rebuild` 是已知的老问题，除外）。
- **新纯类测试**（SoldierChecks 新段 soldier4d1）：
  - `SoldierSide.hostile`：同方 false、异方 true。
  - `immune`：ENEMY 打 ENEMY 免伤；FRIENDLY 打 ENEMY 不免；ENEMY 打 FRIENDLY 不免；带戳的弹打 ENEMY 免、打 FRIENDLY 不免。
- **合同测试（源码检查，作为补充）**：
  - `SoldierBrainGoal.java` 不含 `SiegeSoldier`、`SiegeInfantry`、`SiegeSightings`；
  - `SoldierFire` / `SoldierMusket` / `SoldierDamage` 的公开方法参数是 `SoldierBody`；
  - `SiegeSoldier` 实现 `SoldierBody`。
- **回归测试**（旧代码上必须失败）：`SoldierSide.immune(FRIENDLY, ENEMY, false) == false`。旧代码没有这个类，编不过即算失败；同时用一条合同检查（`SoldierBrainGoal` 不含 `SiegeInfantry`）在旧代码上失败作为第二证据。
- **新增变异体**：把 `immune` 改成"总是免伤"，应被杀；把 `friendly()` 里的阵营判断去掉，应被杀。
- **编译**：容器里编不了。卡上写"未编译"，交整合会话构建。
- **游戏内检查项**（交整合卡清单）：
  - 4A 的实跑场景再跑一次，表现与 4A 相同：喊话、躲避、压制、射击；
  - 敌兵之间仍然互不伤害；RPG 和 Verba 弹不会误伤自家。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：未编译（写明）
- [ ] 相关测试全跑，各自通过数；SIM_GATES 逐行 diff 为空
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；没有新增静态状态（`SiegeOwner` 无状态）
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] `SoldierBrainGoal` 不再引用 `SiegeSoldier` / `SiegeInfantry` / `SiegeSightings`

## 6 结果（执行者填）

## 7 风险与未知
- `SoldierBrainGoal` 有 600 多行，改签名时容易漏掉一两处，比如 `s.getNavigation()` 换成 `m.getNavigation()`。靠 SIM_GATES 逐行对比和合同 grep 兜底；真正的编译要等整合会话。
- `SoldierOwner` 的方法在每个兵、每 tick 都会通过接口调用一次，JIT 会内联掉，开销可以忽略。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
