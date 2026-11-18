# SOLDIER-4D2a 地面友方班与双方小队交战（PL-022 4D2 的地面部分，提前做）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待审卡）
- 来源：用户 11-18（经整合会话转达）："需要双方小队互打"。整合会话定的范围：用 4D1 已有的 `SoldierSide` / `SoldierGroup`，把友方步兵（4D2）提前到 4B 之前做，至少做到：
  - 友方班和敌方班互相识别、互相射击、互相压制、各自找掩体、有伤亡、会喊话；
  - 寻路和性能预算照 PL-022；
  - 玩家打到友方兵照常受伤（用户已定）；
  - 做完录一段 1–2 分钟的两个班交火录像，带中文字幕。
  - "上下车"仍归 4E。
  - 策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md) 第 6 段的"4D 定死要求"照抄进第 3 段；本卡不做的项在 3.8 逐条写明，留给 4D2b。
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py` 和 `test_siege_*`；能用 `tools/ai/soldier/realgame/` 台架在容器里起真客户端录像。
- 审查：审卡和代码审查都用 Claude Opus 5.5 子会话，**最高强度**（新 Registry ID、新 NBT 键、友伤链路，按 PL-022 表）。不是执行会话。
- 基线：`feat/soldier-3@c4914ce9a`（= `integrate-20261014@9af8ef76c` + 4A-S，4A-S 待合线）｜ 分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：
  - [TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)：主人坐在船上时位置是船坞坐标，绝不能朝它寻路；
  - [TK-018](../../../工作经验/tech/TK-018-crew-control.md) #4：主人下线、区块卸载时兵原地存盘，不瞬移、不复制；
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)：容器实跑；
  - [TK-019](../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)：本卡不做船体绕行，见 3.8。
- 文件范围：
  - `campaign/soldier/*`（含 `client/`）；
  - 资源只加：`lang/zh_cn.json`、`en_us.json` 加命令回执键；
  - `tools/ai/test_soldier_rules.py`、`tools/ai/soldier-tests/`、`tools/ai/soldier/realgame/`。
- 新增（只加不改）：
  - Registry ID `radaraddon:friendly_soldier`；
  - 友方兵 NBT 键 `FsOwner`、`FsKind`、`FsHold`（PL-022 已定）。
- 不许碰：
  - 现有 Registry ID、`siege_soldier` 的存档行为（不存档）、SavedData、主通道和任何网络包、所有 mixin；
  - `campaign/siege/*`、`ai/ground/*`、`crew/*`、`hullwalk/*`；
  - 敌兵对玩家的伤害、射程、精度数值。

## 1 目标与玩家可见结果
- 管理员（2 级权限）用 `/campaign squad spawn [n]` 在面前刷一个自己的友方班（步枪 + 机枪）。友方兵头顶有蓝色"友"字标记，美术到位前靠它区分。
- 友方班跟着主人走；`/campaign squad hold` 在原地守，`/campaign squad attack` 朝准星指的点推进，`/campaign squad dismiss` 遣散。
- 敌方班（攻城兵）和友方班互相看见就打：喊话、手势、交替跃进、压制、换掩体、对枪探头，都用同一套大脑；有人被打死，有人喊"倒了一个"。
- 友方兵的弹不伤玩家，也不碎玩家载具；玩家打友方兵照常受伤。

## 2 已证事实（基线 c4914ce9a）
- **4D1 已有的抽象**：
  - `SoldierBody`（实体身份：kind / side / squad / member / goal / 喊话 / 姿态 / 开火 / stamp / group，`SoldierBody.java`）；
  - `SoldierGroup`（班级数据、队友、让坦克、搜索、情报、射线挡人、睡眠距离，`SoldierGroup.java`）；
  - `SoldierSide`（ENEMY / FRIENDLY / NONE；`immune`、`own`、`hostile`、`stamp`，`SoldierSide.java`）：
    - FRIENDLY 只免己方的伤害，`stamp(FRIENDLY) = 0`（友方的弹不带 `CampaignSource` 标记）；
    - `immune(ENEMY, FRIENDLY, false) = false`（友方打敌兵有效）。
- **大脑只认 `SoldierBody`**：`SoldierBrainGoal` 构造参数就是 `SoldierBody`（`:84-88`）。敌兵专有的胶水都在 `SiegeGroup` 和 `SiegeInfantry` 里。
- **选目标**（`SoldierBrainGoal.look`，`:279-338`）：
  - 只有三类候选：玩家（`SoldierPlayers.of`，`:296-303`）、玩家地面载具（`CampaignCiws.pickGround`，`:304-305`）、空中载具（对空兵）。
  - **没有 NPC 候选**。`SoldierContact` 只有 `PERSON / GROUND / AIR`（`SoldierContact.java`）。
  - 选中后，`follow` 只会跟踪玩家 UUID 或船号（`:417-434`）。
- **命中**（`SoldierFire.shoot`，`:60-110`）：射线只和玩家碰撞箱求交（`:75-80`）。命中玩家用玩家伤害表 `PLAYER_DAMAGE`（`SoldierKind.java:22`）；命中船体按概率碎块 `RcwsGuns.chipSoft`（`:91-93`）。
- **伤害规则**：`SiegeSoldier.hurt` → `friendly(source)` → `SoldierSide.immune(ENEMY, 来源阵营, 标记)`（`SiegeSoldier.java` 的 `friendly`）。
  - `SoldierDamage.attack` 把敌兵打玩家的 Musket 子弹换成玩家伤害表。注释写明"玩家自己的兵归 4D2"（`SoldierDamage.java`）。
- **实体**：
  - `SiegeSoldier`（final）承载同步数据（kind / pose / shout / fire）、客户端姿态钟和 4A-S 的绘制状态，渲染器 `SiegeSoldierRenderer extends EntityRenderer<SiegeSoldier>`。
  - `SoldierContent` 只注册 `radaraddon:siege_soldier`：MISC 类、0.6×1.95、不存档（`SoldierContent.java`，`SiegeSoldier` 里 `shouldBeSaved` 返回 false，见 4A 合同 `contract: never saved to the chunk`）。
- **敌方班级刷新、喊话"倒了一个"、交火交换**：都在 `SiegeInfantry`（`down`，`:320-346`），只认 `SiegeSoldier`。
- **模组外部对 `SiegeSoldier` 的特判**：只有 `ai/ground/GroundCoaxFire.java:53`（攻城坦克同轴机枪不打自家兵）。友方兵不是 `SiegeSoldier`，所以敌方坦克的同轴机枪会打友方兵，这是想要的结果。
- **命令**：现有的 `/campaign siege soldiers` 在 `SoldierCommands` 里，要 2 级权限。模组里还没有 `/campaign squad`。
- **数量常量**：`SoldierSquads.MIN = 4`、`MAX = 6`；`SoldierPathBudget.NPC_CANDIDATES = 4`（PL-022 已定"每次看最多取最近 4 个 NPC 候选"，代码里已有常量，但还没人用）。

## 3 设计（定死）
### 3.1 实体（`campaign/soldier/`）
- **新抽象基类 `SoldierMob extends PathfinderMob implements SoldierBody`**（顶层类）。
  - 从 `SiegeSoldier` 原样搬入：四个同步数据 `DATA_KIND / DATA_POSE / DATA_SHOUT / DATA_FIRE` 及其读写、`shout`、`fired`、`onSyncedDataUpdated` 里的姿态钟和后坐、`hurt` 的受伤记录（`lastHurt`、`lastDirectHit`）、`recentlyHurt`、`hitDirectlySince`、4A-S 的客户端字段和只读 getter。
  - `hurt` 的免伤判断改调抽象方法 `immuneTo(DamageSource)`。
  - `SiegeSoldier extends SoldierMob`，仍是 final，敌兵逻辑全部不变：`town / squad / member / goal`、`die → SiegeInfantry.down`、不存档、`side() = ENEMY`、`group() = SiegeGroup`、`immuneTo` = 原来的 `friendly(source)`。
  - 外部对 `SiegeSoldier` 的 `instanceof` 判断（`GroundCoaxFire`、`SiegeInfantry`）不受影响。
- **新实体 `FriendlySoldier extends SoldierMob`**（final，注册名 `radaraddon:friendly_soldier`）：
  - `SoldierContent` 里注册：MISC、0.6×1.95、追踪 10 区块，和敌兵一样；属性同 `SiegeSoldier.attributes()`。
  - `side() = FRIENDLY`；`stamp() = 0`；`group() = FriendGroup.INSTANCE`。
  - 字段 `UUID owner`、`int squad, member`、`double goalX, goalZ`、`boolean hasGoal`、`BlockPos hold`（null 表示跟随）、`Vec3 attack`（null 表示没有进攻点；**不存档**）。
  - `immuneTo(source)` = `SoldierSide.immune(FRIENDLY, 来源阵营, 标记)`：只免己方友兵的伤害。玩家（包括主人）、敌兵、战役的弹都照常伤害。
  - **存档**：`addAdditionalSaveData` 只写三个键：`FsOwner`（UUID）、`FsKind`（byte）、`FsHold`（long，`BlockPos.asLong`，跟随时不写）。读档时按这三个键恢复，班号和成员号在加入世界时由 `FriendGroup` 重新分配。
  - **只开放步枪和机枪**：`FsKind` 读到其他值一律按步枪处理。
  - 不掉落：`xpReward = 0`；`dropCustomDeathLoot` 空实现；没有战利品表。
  - 加入世界：`FriendGroup.join`（先判 `VS2ReflectionHelper.isLiveMinecraftLevel`，不是活世界就不登记）。离开：`FriendGroup.leave`。
  - `die`：调 `FriendGroup.down(this, killer, now)`，处理交换和"倒了一个"，同敌兵。
- **渲染**：`SiegeSoldierRenderer` 改成 `extends EntityRenderer<SoldierMob>`，逻辑一行不改。两种实体都注册这个渲染器（`SoldierClient`）。
  - 友方兵另在头顶画一个蓝色"友"字标记（翻译键 `radaraddon.soldier.friendly_tag`），32 格内可见，NORMAL 模式（墙后不可见）。有喊话时画在喊话字幕上方。
  - 4F 交付友方外观后去掉这个标记。

### 3.2 友方的组（`FriendGroup implements SoldierGroup`，单例，服务端主线程）
- **登记表**：`Map<ServerLevel, Map<UUID owner, List<FriendlySoldier>>>`，只记已加载、活着的。
  - `join`、`leave` 维护它；`LevelEvent.Unload` 清掉这个世界的表，`ServerStoppedEvent` 清空全部（PL-022 #10）。
- **班**：每个主人一份 `List<SoldierSquad>`，每班 4 人，按加入顺序分配班号（主人内部从 0 起）和成员号。0 号成员优先给机枪手：分配时如果班里有机枪手，就把它换到 0 号位。
  - 班号在友方内部用 `FRIEND_SQUAD_BASE = 1_000_000 + 主人序号 × 16 + 班序号`，和敌方班号（城镇内递增的小整数）不冲突。
  - 班级数据存在 `FriendGroup` 自己的表里，不进 `SiegeInfantry.SQUADS`。
- **每秒刷新**（`ServerTickEvent`，`now % 20 == 0`）：
  - 跟随：
    - 主人在线、同维度，且用 `SoldierPlayers.at(l, 主人)` 拿到的世界坐标通过 `SoldierWhere.inWorld`；
    - 主人没坐载具（`!isPassenger()`，`CampaignIntel.playerShip(主人) == 0`）；
    - 满足时，班的 goal = 主人位置 + 队形偏移（`SoldierSquads.offset`），向主人身后 4 格平移。
    - 否则（主人坐在载具上、下线、换维度、坐标换算失败）原地待命：goal 设为每个兵自己当前的位置，`hasGoal = true`。**不朝主人坐标寻路**（TK-004）。
  - 守点：`hold` 不为空时，goal = hold 点 + 队形偏移。
  - 进攻：`attack` 不为空时，goal = 进攻点 + 队形偏移。全班到点（`SoldierPatrol.arrived`）后，转为在该点守（`hold = 进攻点`）。
- **`SoldierGroup` 各方法**：
  - `squad(b)`：上面的班；
  - `mates(b)`：同一个主人的已加载友方兵；
  - `aside(b)`：null（不给坦克让路；友方不读 `SiegeInfantry` 的坦克表）；
  - `searchSpot`：null；`visited`：空；`searchOf`：null（没有城镇记忆）；
  - `relocate`：false（卡住了不重放，靠原有的绕行）；
  - `sighted`：**空**（PL-022 #4：不写城镇记忆，不报 GV-21 共享视野）；
  - `friendInLine(b, eye, aim)`：线段上 1 m 内有同主人的友方兵、**任何玩家**（包括主人）就返回真（PL-022 #2）；
  - `referenceDistance`：同 `SiegeGroup`，最近玩家的世界坐标距离（FIX1 写法）。
- **`down(s, killer, now)`**：
  - 交换点：击杀者是 `SoldierMob` 时取它的位置；玩家或其他击杀者取它的位置，但要过 `inWorld`，不在世界范围内就取死者自己的位置；
  - 24 格内最近的同班队友喊 `MAN_DOWN`，同敌兵。

### 3.3 NPC 目标（`SoldierContact`、`SoldierTargets`、`SoldierBrainGoal.look / follow`）
- `SoldierContact` 加类型 `SOLDIER = 3`，id 取实体 UUID 的位（同玩家）。
- `SoldierTargets.allowed`：`SOLDIER` 只给枪手（步枪、机枪、狙击），对空兵和火箭筒兵不选；评分同 `PERSON`。`pick` 里"人近得多就换目标"的规则也把 `SOLDIER` 算作人。
- 新纯类 `SoldierBodies`（顶层；不碰 MC 的部分可离线测）：
  - `static List<SoldierMob> hostiles(ServerLevel l, SoldierBody me, double range, int max)`：
    - 敌兵找友方兵：遍历 `FriendGroup` 本世界登记表；
    - 友方兵找敌兵：遍历 `SiegeInfantry` 各城镇的兵表；
    - 只取活着、`SoldierSide.hostile` 为真、水平距离 ≤ range 的；
    - 按距离取最近的 max 个（`SoldierPathBudget.NPC_CANDIDATES = 4`）。
  - 纯函数 `static int[] nearest(double[] dist, double range, int max)`：返回下标，离线测。
- **`look`**：
  - 敌兵：原有三类候选不变，再加最近 4 个友方兵；
  - 友方兵：**只看敌兵**。不看玩家、不看玩家载具、不看飞机；`CampaignCiws.pickGround` / `pickAir` 都不调。
  - NPC 候选的视线用同一个 `clear(l, eye, chest, 0L)`；胸口取 `位置 + 碰撞箱高 × 0.62`，同玩家。
  - `lookRays` 的配额要包含 NPC 候选数：`min(玩家数 + NPC 候选数 + 2, RAYS_PER_TICK)`。
- **`follow`**：新增 `UUID npc`。选中 `SOLDIER` 类型时记下它，每 tick 用 `l.getEntity(npc)` 更新瞄准点；拿不到、死了、换了世界就清空。
- 被选中的是 NPC 时：`sighted` 照常调。`SiegeGroup.sighted` 只在 `person != null` 或 `ship > 0` 时才写，NPC 两者都不满足，所以敌兵看见友方兵不会写进城镇记忆，也不会报 GV-21 共享视野（4D1 原样，不改）。

### 3.4 命中与伤害（`SoldierFire.shoot`、`SoldierKind`、`SoldierDamage`）
- **射线求交的人体候选**：
  - 敌兵开枪：玩家（原有）+ 最近的友方兵；
  - 友方开枪：**只有敌兵**，玩家不在候选里，子弹穿过玩家。
  - 候选用 `SoldierBodies.hostiles(l, 开枪者, 射程, 8)`。每发最多比较 8 个 NPC 碰撞箱（inflate 0.1），用已有的 `SoldierShot.enter`。
- **NPC 伤害表**：新数组 `SoldierKind.NPC_DAMAGE = {4.5f, 3.4f, 8.0f, 0f, 0f}`，数值和玩家表相同（4–5 发打死一个 20 血的兵），但单独成表，PL-022 #2 要求。
  - 伤害来源用 `l.damageSources().mobAttack(开枪者)`，NPC 的护甲（2）照算。
- **友方的弹打到船体**：按方块处理，**不碎块**（`RcwsGuns.chipSoft` 只给敌兵用）。
- **Musket Mod 装了时**：
  - 子弹由 Musket 实体承载，命中 NPC 用该模组自己的伤害；
  - `SoldierDamage.attack` 加一条规则：来源是 FRIENDLY 的 `SoldierBody`、目标是玩家时取消这次伤害（友方不伤玩家，PL-022 #3）；
  - 敌兵 Musket 子弹打玩家的原规则不变。
- 开火声、曳光、飞过声照旧。

### 3.5 命令（`SoldierCommands`，2 级权限）
- `/campaign squad spawn [n]`（n 默认 4，1–8）：
  - 在玩家面前 6–10 格的地面上刷 n 个友方兵：每 4 人一班，每班第 1 个是机枪手，其余是步枪手；
  - 上限：每个玩家最多 8 个（已加载的友方兵按 `FsOwner` 计），全服最多 32 个；超出的部分不刷，回执里写明；
  - 玩家坐在船上（坐标在船坞）时拒绝，回执"下车后再试"。
- `/campaign squad hold`：主人所有已加载的友方兵 `hold` = 各自当前位置，`attack = null`。
- `/campaign squad follow`：`hold = null`，`attack = null`。
- `/campaign squad attack`：
  - 从主人的眼睛沿视线射 96 格（`level.clip`，只碰方块）；
  - 命中点不在世界范围内（船坞坐标）就拒绝，不做换算；
  - 通过后 `attack` = 命中点，`hold = null`。
- `/campaign squad dismiss`：主人所有已加载的友方兵 `discard()`。
- 回执全用翻译键（zh_cn / en_us）。

### 3.6 喊话、威胁和其他
- 喊话、手势、交替跃进、压制、换掩体、对枪都走同一个大脑，不另写。友方的班级数据就是 `SoldierSquad`，限频规则相同。
- 对空、爆炸的 DUCK（`SoldierThreatEvents`）本卡只给敌兵，见 3.8。
- 攻城扇区的占领统计只看玩家，友方兵不算（PL-022 #9），不需要改代码。

### 3.7 台架与录像
- 驱动加一个场景 `-Dsoldier.scene=battle`：
  - 超平坦地图，两排掩体（沙袋 / 石墙）相距约 30 格；
  - 敌方 4 人班（0 号城）在北，友方 4 人班（主人是测试玩家）在南；
  - 玩家隐身当摄像机（替身 `exempt`），镜头在侧面高处，然后跟拍；
  - 打到一方全灭，或满 120 s 为止。
- 日志：
  - 每秒一行 `P`，每个兵带上阵营；
  - 每发命中 NPC 记一行（谁打谁、伤害、剩余血量）；
  - 死亡、喊话照 4A。
- 录像 1–2 min，≤ 5 MB，带中文字幕（场景说明 + 关键事件提示），放 `tools/ai/soldier/realgame/video/4d2a-squad-battle.mp4`。

### 3.8 本卡不做（留给 4D2b，PL-022 的 4D 定死要求逐条对照）
- #6 停放船体绕行（`HullDetour`）：留 4D2b。本卡友方兵卡住时，和敌兵一样用 `SoldierStuck` 绕行。
- #11 友方倒地、拖回、救起：倒地机制在 4C，之后再做。
- 上下车、命令轮（4E，归 CREW 会话）。
- 友方的 DUCK（爆炸、飞机）和听觉：留 4D2b。
- 友方外观美术（4F）。
- 已照做的项：#1（友方只开步枪和机枪）、#2 #3（3.4）、#4（3.2 `sighted` 为空）、#5（3.2 跟随）、#7（3.5）、#8（3.1 存档）、#9（3.6）、#10（3.1 和 3.2）。

## 4 验收（不许删改）
1. **阵营和伤害规则**（离线，纯函数）：
   - `SoldierSide.immune`：FRIENDLY 目标被 ENEMY / NONE（玩家）/ 带标记的弹打到时都不免；被 FRIENDLY 打到时免。
   - ENEMY 目标被 FRIENDLY 打到时不免。
   - `stamp(FRIENDLY) == 0`。
   - 变异体"友方免玩家伤害"要被杀。
2. **选目标**：
   - `SoldierTargets.allowed`：步枪、机枪、狙击可选 `SOLDIER`；对空兵和火箭筒兵不可选。
   - `pick`：同距离时人和 `SOLDIER` 同分。
   - 当前目标是车、出现一个距离不到它一半的 `SOLDIER` 时会换过去。
   - 新变异体"`SOLDIER` 不算人"要被杀。
3. **候选取最近**：`SoldierBodies.nearest` 给 10 个距离、射程 50、max 4，返回最近的 4 个下标，按距离排序；超出射程的不返回。
4. **友方的组**（离线可测的部分写成纯方法）：
   - 班的分配：8 个兵分 2 班，每班 4 人；有机枪手时它在 0 号位；
   - 跟随 goal：主人在世界内且没坐载具时，goal 在主人身后 4 格附近（误差 ≤ 0.5）；
   - 主人坐载具、坐标换算失败、下线时，goal = 兵自己当前的位置；
   - `FRIEND_SQUAD_BASE` 班号不和小于 1_000_000 的敌方班号重叠。
5. **命令限额**（纯函数 `FriendGroup.room(本人已有, 全服已有, 想要)`）：(0, 0, 4) → 4；(6, 0, 4) → 2；(0, 30, 4) → 2；(8, 0, 1) → 0；n 超过 8 夹到 8。
6. **合同**（源码断言，离线）：
   - `FriendlySoldier` 存档只出现 `FsOwner`、`FsKind`、`FsHold` 三个键；
   - `SiegeSoldier` 仍不存档；
   - 友方 `look` 不调 `pickGround` / `pickAir`，也不遍历玩家；
   - 友方开枪不调 `chipSoft`；
   - `FriendGroup.sighted` 为空；
   - 加入世界前判 `isLiveMinecraftLevel`；
   - 卸载世界和停服时清表；
   - `SoldierDamage` 有"友方不伤玩家"的取消分支。
7. **4D1 等价不坏**：
   - `SiegeSoldier` 搬到 `SoldierMob` 之后，敌兵的行为不变。离线测试全部原有段（brain … soldier4as）全过，旧变异体全杀；
   - `tools/ai/soldier/equiv_4d1.py` 若因搬家失效，改成对新位置做等价比对，或在结果里写明哪些行搬了位置、为什么等价；
   - 跑 `test_siege_*`（失败的要和基线对比，只许有基线已有的失败）。
8. **回归**：新增测试在基线代码上失败（缺类或断言失败，贴输出）。
9. **台架实跑与录像**（真客户端）：
   - 两个班互相开火；
   - 日志里两边都有命中 NPC 的行，都有阵亡，都有喊话（至少 contact、moving/covering、man_down）；
   - 友方兵的弹没有打中玩家（日志里没有友方命中玩家的行，测试玩家血量不变）；
   - 录像 1–2 min，≤ 5 MB，中文字幕。
   - 做不到的写清卡在哪个类、哪个依赖。
- 游戏内检查项（交整合卡清单）：
  - 完整 jar 刷友方班：跟随、守点、进攻点、遣散都正常；
  - 存档重进后友方兵还在、主人和兵种正确；
  - 主人坐上 VS 载具时友方兵原地待命；
  - 友方兵打到玩家无伤，玩家打友方兵照常扣血；
  - 敌方坦克同轴机枪会打友方兵；
  - spark：同场景（敌 24 + 友 8）≤ 4A 基线 × 1.10。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）：台架编真源码；完整 jar 合线前由整合会话 `reobfJar --offline`
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态表在卸载世界和停服时清理
- [ ] 协议 / 存档键 / 注册 ID：新增 `radaraddon:friendly_soldier`、NBT `FsOwner/FsKind/FsHold`（PL-022 已定），其余未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）

## 7 风险与未知
- **难度**：
  - 友方班会替玩家吸引火力、打掉敌兵，攻城变容易；
  - 敌兵多了一类目标，打玩家的火力会分散。
  - 数量上限是每人 8、全服 32。这是 PL-022 已定的范围，用户 11-18 要求先看效果。
- **性能**：
  - 每次看多 ≤ 4 条 NPC 视线射线，计入同一份 48 条/tick 的配额；
  - 每发子弹多比较 ≤ 8 个碰撞箱；
  - 每秒刷新一遍友方班（≤ 32 兵）。
  - 需要 spark 复核。
- 敌方坦克的同轴机枪（`GroundCoaxFire`）会打友方兵，这是它原有的"非 `SiegeSoldier` 的活物都打"规则。GV-21 会话的文件不改，只在这里记一笔。
- 友方兵不躲爆炸和飞机（3.8），表现上比敌兵"傻"一截，4D2b 补。
- `SiegeSoldier` 改成继承 `SoldierMob`，实体数据的 id 编号顺序不变（四个都还在同一条继承链上、同样的定义顺序）。不存档，所以没有旧档兼容问题。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
