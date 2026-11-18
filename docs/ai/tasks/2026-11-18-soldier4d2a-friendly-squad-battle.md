# SOLDIER-4D2a 地面友方班与双方小队交战（PL-022 4D2 的地面部分，提前做）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：代码审查通过（r2），待合线。离线测试通过；台架编真源码并实跑；完整 jar 未编译（合线前由整合会话 `reobfJar --offline`）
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
  - 资源只加：`lang/zh_cn.json`、`en_us.json` 加命令回执键和 `radaraddon.soldier.friendly_tag`；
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
- **大脑只认 `SoldierBody`**：`SoldierBrainGoal` 构造参数就是 `SoldierBody`（`:86-90`）。敌兵专有的胶水都在 `SiegeGroup` 和 `SiegeInfantry` 里。
- **选目标**（`SoldierBrainGoal.look`，`:288-347`）：
  - 只有三类候选：玩家（`SoldierPlayers.of`，`:305-312`）、玩家地面载具（`CampaignCiws.pickGround`，`:313-314`）、空中载具（对空兵）。
  - 选中后 `ref instanceof UUID u → person = u`（`:329`）；`keep` 取 `person` 的位或船号（`:296`）。
  - **没有 NPC 候选**。`SoldierContact` 只有 `PERSON / GROUND / AIR`（`SoldierContact.java`）。
  - 选中后，`follow` 只会跟踪玩家 UUID 或船号（`:426-443`）：玩家用 `getPlayer(person)` 找，找不到就丢目标。
- **命中**（`SoldierFire.shoot`，`:60-110`）：射线只和玩家碰撞箱求交（`:75-80`）。命中玩家用玩家伤害表 `PLAYER_DAMAGE`（`SoldierKind.java:22`）；命中船体按概率碎块 `RcwsGuns.chipSoft`（`:96`）。装了 Musket Mod 时，子弹由 Musket 实体承载，伤害是 `SoldierKind.DAMAGE`（3.0 等，`:86`），不是玩家表。
- **伤害规则**：`SiegeSoldier.hurt` → `friendly(source)` → `SoldierSide.immune(ENEMY, 来源阵营, 标记)`（`SiegeSoldier.java` 的 `friendly`）。
  - `SoldierDamage.attack` 把敌兵打玩家的 Musket 子弹换成玩家伤害表。注释写明"玩家自己的兵归 4D2"（`SoldierDamage.java`）。
- **实体**：
  - `SiegeSoldier`（final）承载同步数据（kind / pose / shout / fire）、客户端姿态钟和 4A-S 的绘制状态，渲染器 `SiegeSoldierRenderer extends EntityRenderer<SiegeSoldier>`。
  - `SoldierContent` 只注册 `radaraddon:siege_soldier`：MISC 类、0.6×1.95、不存档（`SoldierContent.java`，`SiegeSoldier` 里 `shouldBeSaved` 返回 false，见 4A 合同 `contract: never saved to the chunk`）。
- **敌方班级刷新、喊话"倒了一个"、交火交换**：都在 `SiegeInfantry`（`down`，`:320-346`），只认 `SiegeSoldier`。敌兵表按城镇分，不分世界（`SiegeInfantry.java:65,97`）。
- **敌兵的防消失**：`SiegeSoldier` 覆盖 `removeWhenFarAway` 返回 false、`checkDespawn` 空实现、`canBeLeashed` 返回 false（`SiegeSoldier.java:320-334`）；原版 `Mob` 默认 128 格外直接删、32 格外随机删。
- **寻路配额**：每 tick 4 次（`SoldierPathBudget.PER_TICK`，`take`，`:29-34`），全部兵共用。
- **4D1 的旧合同钉在 `SiegeSoldier` 源码上**（`SoldierChecks.java`）：
  - `:959` 要求 `extends PathfinderMob`；`:1330` 要求 `extends PathfinderMob implements SoldierBody`；
  - `:1332-1335` 钉住 `mob/side/squad/member/hasGoal/goalX/goalZ/stamp/group` 和 `stamped` 那一句；
  - `:1345-1347` 钉住 `friendly()`；`:1349-1350` 要求 `setSoldierPose/shout/hitDirectlySince/recentlyHurt` 出现在 `SiegeSoldier.java`；
  - `:1340` 钉住 `SoldierDamage` 的 Musket 过滤句；
  - 变异体 `test_soldier_rules.py:37` 以 `SiegeSoldier.java` 的 `extends PathfinderMob` 为锚。
- `tools/ai/soldier/equiv_4d1.py` 只对 4D1 当时的提交有效，审查者在本基线上实跑已是 NOT EQUIVALENT，不能再用作本卡的等价证明。
- **模组外部对 `SiegeSoldier` 的特判**：只有 `ai/ground/GroundCoaxFire.java:53`（攻城坦克同轴机枪不打自家兵）。友方兵不是 `SiegeSoldier`，所以敌方坦克的同轴机枪会打友方兵，这是想要的结果。
- **命令**：现有的 `/campaign siege soldiers` 在 `SoldierCommands` 里，要 2 级权限。模组里还没有 `/campaign squad`。
- **数量常量**：`SoldierSquads.MIN = 4`、`MAX = 6`；`SoldierPathBudget.NPC_CANDIDATES = 4`（PL-022 已定"每次看最多取最近 4 个 NPC 候选"，代码里已有常量，但还没人用）。

## 3 设计（定死）
### 3.1 实体（`campaign/soldier/`）
- **新抽象基类 `SoldierMob extends PathfinderMob implements SoldierBody`**（顶层类）。
  - 从 `SiegeSoldier` 原样搬进来：
    - 同步数据 `DATA_KIND / DATA_POSE / DATA_SHOUT / DATA_FIRE` 的定义（`defineId(SoldierMob.class, …)`，同样的定义顺序，编号不变）、`defineSynchedData`、`kind()`、`setKind`、`pose()`、`setSoldierPose`、`shoutCode`；
    - `shout`：调试日志里的 `town` 改成 `side()` 和 `squad()`，这是唯一的文字改动；
    - `fired`、`onSyncedDataUpdated`（姿态钟和后坐）；
    - 4A-S 的客户端字段和只读 getter、`clientPose / clientBefore / clientChanged`；
    - `lastHurt / lastDirectHit`、`recentlyHurt`、`hitDirectlySince`、`HURT_MEMORY`；
    - `hurt`：免伤判断改调抽象方法 `protected abstract boolean immuneTo(DamageSource)`，其余逐字不变；
    - `attributes()`。
  - **留在 `SiegeSoldier`、不动**：凡是 4D1 合同钉住的都不搬：
    - `mob/side/squad/member/hasGoal/goalX/goalZ/stamp/group`；
    - `friendly(source)` 及其 `stamped` 句。`SiegeSoldier.immuneTo(source)` 只有一行 `return friendly(source);`；
    - `registerGoals`、`shouldBeSaved`、`removeWhenFarAway`、`checkDespawn`、`canBeLeashed`、`onAddedToWorld / onRemovedFromWorld`、`die`；
    - town / squad / member / goal 字段。
  - `SiegeSoldier` 改为 `public final class SiegeSoldier extends SoldierMob`，敌兵行为不变。外部的 `instanceof SiegeSoldier` 判断（`GroundCoaxFire`、`SiegeInfantry`）不受影响。
- **新实体 `FriendlySoldier extends SoldierMob`**（final，注册名 `radaraddon:friendly_soldier`）：
  - `SoldierContent` 里注册：MISC、0.6×1.95、追踪 10 区块；属性用 `SoldierMob.attributes()`。
  - `side() = FRIENDLY`；`stamp() = 0`；`group() = FriendGroup.INSTANCE`。
  - 字段：`UUID owner`、`int squad = -1, member`、`double goalX, goalZ`、`boolean hasGoal`、`BlockPos hold`（null 表示跟随）、`Vec3 attack`（null 表示没有进攻点，不存档）、`boolean idle`（超额时为真，不思考）。
  - `immuneTo(source)` = `SoldierSide.immune(FRIENDLY, 来源阵营, 标记)`：只免友方兵的伤害。玩家（包括主人）、敌兵、战役的弹都照常伤害。
  - **防消失**（审卡 H1）：同敌兵覆盖 `removeWhenFarAway` 返回 false、`checkDespawn` 空实现；`canBeLeashed` 返回 false；`canChangeDimensions` 返回 false（不跟着走进传送门）。
  - **存档**（审卡 H3）：
    - `addAdditionalSaveData` 先调 `super`（血量、属性等原版数据照存），再写三个键：`FsOwner`（UUID）、`FsKind`（byte）、`FsHold`（long，`BlockPos.asLong`，跟随时不写）。
    - `owner == null` 时不写 `FsOwner`。这样的兵在加入世界后的第一个服务端 tick 就 `discard()`（比如 `/summon` 出来的，或缺键的存档）。
    - 读档恢复这三个键；班号和成员号在加入世界时由 `FriendGroup` 重新分配。
  - **只开放步枪和机枪**：纯函数 `SoldierKind.friendly(int)`：输入是机枪返回机枪，其他一律返回步枪。读档和刷兵都过它。
  - 不掉落：`xpReward = 0`；`dropCustomDeathLoot` 空实现；没有战利品表。
  - 加入世界：`onAddedToWorld` 里先判 `VS2ReflectionHelper.isLiveMinecraftLevel`，是活世界才调 `FriendGroup.join`（PL-022 #10）。`onRemovedFromWorld` 调 `FriendGroup.leave`。
  - `die`：调 `FriendGroup.down(this, killer, now)`。
- **渲染**：`SiegeSoldierRenderer` 改成 `extends EntityRenderer<SoldierMob>`，逻辑一行不改。两种实体都在 `SoldierClient` 注册这个渲染器。
  - 友方兵另在头顶画一个蓝色"友"字标记（翻译键 `radaraddon.soldier.friendly_tag`），32 格内可见，NORMAL 模式（墙后不可见）；有喊话时画在字幕上方。
  - 4F 交付友方外观后去掉。

### 3.2 友方的组（`FriendGroup implements SoldierGroup`，单例，服务端主线程）
- **登记表**：`Map<ServerLevel, Map<UUID owner, List<FriendlySoldier>>>`，只记已加载、活着的兵。
  - `join` / `leave` 维护；`LevelEvent.Unload` 清这个世界的表，`ServerStoppedEvent` 清空全部（PL-022 #10）。
  - **超额**（审卡 M6）：`join` 时如果这个主人已加载的兵已经 ≥ 8，或全服已加载 ≥ 32，新加入的这个兵记 `idle = true`，不进班，打一行 info。`FriendGroup.mayThink` 对 `idle` 的兵返回 false，大脑不跑。
  - 卸载区块后再刷新兵、回来时全部加载的情况：人数可能超过上限，超出的兵就是 idle，不打仗也不寻路。
- **班**：每个主人一份 `List<SoldierSquad>`，每班 4 人，按加入顺序分配班号和成员号。
  - 0 号成员优先给机枪手：班里有机枪手就把它换到 0 号位（纯方法 `FriendGroup.assign(int[] kinds)`，返回每个兵的班序号和成员号）。
  - 班号是全局递增计数，从 `1_000_000` 起（`FriendGroup.nextSquadId`），不再用主人序号去拼（审卡 M6）。敌方班号是城镇内递增的小整数，两者不会重叠。班级数据只存在 `FriendGroup` 的表里，不进 `SiegeInfantry.SQUADS`。
- **每秒刷新**（`ServerTickEvent`，`now % 20 == 0`），goal 由纯方法 `FriendGroup.goal(…)` 算：
  - 跟随：
    - 条件：主人在线、同一世界；用 `SoldierPlayers.at(l, 主人)` 拿世界坐标，并且过 `SoldierWhere.inWorld`；主人没坐载具（`!isPassenger()` 且 `CampaignIntel.playerShip(主人) == 0`）。
    - goal = 主人位置往主人身后（朝向的反方向）平移 4 格，再加队形偏移（`SoldierSquads.offset`）。
    - 不满足（主人坐载具、下线、换世界、坐标换算失败）就原地待命：goal 设为兵自己当前的位置。**不朝主人坐标寻路**（TK-004）。
  - 守点：`hold` 不为空时，goal = hold 点 + 队形偏移。
  - 进攻：`attack` 不为空时，goal = 进攻点 + 队形偏移。全班到点（`SoldierPatrol.arrived`）后，`hold = 进攻点`、`attack = null`。
- **`SoldierGroup` 各方法**：
  - `squad(b)`：上面的班；idle 的兵返回 null。
  - `mates(b)`：同一主人的已加载友方兵；**永远不返回 null**，没有就返回空表。
  - `aside`：null。友方不读 `SiegeInfantry` 的坦克表，不给坦克让路。
  - `searchSpot`：null；`visited`：空；`searchOf`：null。没有城镇记忆。
  - `relocate`：false。卡住了不重放，靠原有的 `SoldierStuck` 绕行。
  - `sighted`：**空实现**（PL-022 #4：不写城镇记忆，不报 GV-21 共享视野）。
  - `friendInLine(b, eye, aim)`：同主人的友方兵和**同一世界的所有玩家**（包括主人），任何一个离线段 1 m 以内就返回真（PL-022 #2）。
    - 玩家用 `SoldierPlayers.of(l)` 列出（排除假玩家），位置用 `SoldierPlayers.at(l, p)`（世界坐标，TK-004）；不用 `l.players()`。
    - 判断用纯函数 `SoldierShot.nearLine(eye, aim, 点列, 1.0)`。
  - `referenceDistance`：同 `SiegeGroup`，最近玩家的世界坐标距离（FIX1 写法）。
  - `mayThink(b)`：`!idle`。
- **`down(s, killer, now)`**（审卡 M2）：
  - **只有敌对的 `SoldierMob` 击杀时**，才把击杀者的位置写成班的交换点。玩家（包括主人误杀）、其他来源都不写交换点，免得队友朝主人开火。
  - 24 格内最近的同班队友喊 `MAN_DOWN`，同敌兵。

### 3.3 NPC 目标（`SoldierContact`、`SoldierTargets`、`SoldierBrainGoal`）
- `SoldierContact` 加类型 `SOLDIER = 3`，id 取实体 UUID 的位。
- `SoldierTargets.allowed`：`SOLDIER` 只给枪手（步枪、机枪、狙击），对空兵和火箭筒兵不选；评分同 `PERSON`；`pick` 里"人近得多就换目标"的规则也把 `SOLDIER` 算作人。
- **NPC 目标单独一路**（审卡 H2）：
  - `look` 里 NPC 候选的 ref 存实体本身（`SoldierMob`），不存 UUID。选中后 `ref instanceof SoldierMob m → npc = m.getUUID()`，`person = null`、`ship = 0`。
  - 交给 `sighted` 的 `person` 是 null，`SiegeGroup.sighted` 照旧什么都不写。
  - `keep` 由纯函数 `SoldierTargets.keepId(personBits, npcBits, ship)` 算：有人就取人，否则取 NPC，否则取船号。
  - `follow` 新增一支：`npc != null` 时用 `l.getEntity(npc)` 更新瞄准点。拿不到、死了、换了世界就清空 `npc` 和 `aim`。
- 新类 `SoldierBodies`（顶层）：
  - `static List<SoldierMob> hostiles(ServerLevel l, SoldierBody me, double range, int max)`：
    - 敌兵找友方兵：遍历 `FriendGroup` 本世界的登记表（idle 的也算，打得到）；
    - 友方兵找敌兵：遍历 `SiegeInfantry` 各城镇的兵表，**只取 `o.level() == l` 的**（审卡 M3）；
    - 只取活着、`SoldierSide.hostile` 为真、水平距离 ≤ range 的，按距离取最近 max 个。
  - 纯函数 `static int[] nearest(double[] dist, double range, int max)`：返回下标，离线测。
- **`look`** 拆成两个方法（审卡 M7）：
  - `lookEnemy`：原有 `look` 的正文不变，只有下面几处允许改（审卡 N3）：
    - `keep` 那句（`:296`）改用 `SoldierTargets.keepId(...)`；
    - 清空目标那组（`:317`）加 `npc = null`；
    - `ref instanceof UUID` 之前（`:329`）插入 `if (ref instanceof SoldierMob m) npc = m.getUUID(); else` 分支，否则 NPC 的 ref 会走到 `(Long) ref` 抛类型转换异常；
    - 末尾加最近 4 个友方兵（`SoldierPathBudget.NPC_CANDIDATES`）。
  - `lookFriendly`：**只看敌兵**。不遍历玩家，不调 `CampaignCiws.pickGround` / `pickAir`，不调 `CampaignIntel`。
  - 按 `body.side()` 分派。
  - NPC 视线用同一个 `clear(l, eye, chest, 0L)`；胸口 = 位置 + 碰撞箱高 × 0.62。
- **`lookRays`**：
  - 敌兵：`min(玩家数 + NPC 候选数 + 2, RAYS_PER_TICK)`；
  - 友方：`min(NPC 候选数 + 2, RAYS_PER_TICK)`，不算玩家。

### 3.4 命中与伤害（`SoldierFire.shoot`、`SoldierKind`、`SoldierSide`、`SoldierDamage`）
- **谁能被谁打中**：纯函数 `SoldierSide.hittable(int shooterSide, boolean targetIsPlayer, int targetSide)`。
  - ENEMY 开枪：玩家 → 真；FRIENDLY 兵 → 真；ENEMY 兵 → 假。
  - FRIENDLY 开枪：玩家 → **假**；ENEMY 兵 → 真；FRIENDLY 兵 → 假。
  - 其他实体（宠物、乘员、伞兵）→ 假。
- **射线求交的人体候选**：
  - 玩家只在 `hittable` 为真时加入（友方开枪时子弹穿过玩家）；
  - NPC 候选是 `SoldierBodies.hostiles(l, 开枪者, 射程, 8)`。每发最多比较 8 个 NPC 碰撞箱（inflate 0.1），用已有的 `SoldierShot.enter`。
- **NPC 伤害表**：新数组 `SoldierKind.NPC_DAMAGE = {4.5f, 3.4f, 8.0f, 0f, 0f}`。数值和玩家表相同（4–5 发打死一个 20 血的兵），但单独成表（PL-022 #2）。伤害来源 `l.damageSources().mobAttack(开枪者)`，NPC 的护甲（2）照算。
- **友方打到船体**：按方块处理，**不碎块**（`RcwsGuns.chipSoft` 只给 ENEMY 开枪者用）。
- **Musket Mod 装了时**（审卡 M1、N4）：`SoldierDamage.attack`（`LivingAttackEvent`）按纯函数 `SoldierSide.musket(shooterSide, targetKind, targetSide)` 处理士兵发出的 Musket 子弹，`targetKind` 是 玩家 / 假玩家 / 士兵 / 其他：
  - **假玩家**（Forge / TAOV 的 AI 座位，`FarCoordEntityGuard.isForgeFakePlayer`）：保持原样不处理，照受 Musket 原伤害，同原过滤句；
  - ENEMY 子弹打玩家：原规则不变（取消，改用玩家表重打）；
  - 任一方的子弹打到 `hittable` 为真的 `SoldierMob`：取消，改用 `NPC_DAMAGE` + `mobAttack(开枪者)` 重打，两条路伤害一致；
  - `hittable` 为假的目标（友方子弹打玩家、宠物、乘员，或打到己方兵）：取消，不造成伤害。
  - 敌兵子弹打"其他"（乘员、伞兵、宠物）：也取消。这是敌兵行为的改变，和不装 Musket 时的命中判定对齐（不装时射线本来就只和玩家求交），写进第 7 段。
  - 原 `:1340` 的过滤句因此要改写（见 4.7 授权）。
- 开火声、曳光、飞过声照旧。

### 3.5 命令（`SoldierCommands`，2 级权限）
- `/campaign squad spawn [n]`（n 默认 4，夹到 1–8）：
  - 在玩家面前 6–10 格的地面上刷 n 个友方兵，每 4 人一班，每班第 1 个是机枪手，其余是步枪手；
  - 数量限额用纯函数 `FriendGroup.room(本人已加载, 全服已加载, 想要)`：每人 8、全服 32；超出的不刷，回执里写明；
  - 主人坐着（`isPassenger()` 或 `CampaignIntel.playerShip != 0`）就拒绝，回执"下车后再试"。
- `/campaign squad hold`：主人所有已加载的友方兵 `hold` = 各自当前位置，`attack = null`。
- `/campaign squad follow`：`hold = null`，`attack = null`。
- `/campaign squad attack`（审卡 M4）：
  - 主人坐着时拒绝；不坐时眼睛位置就是世界坐标（TK-004）。
  - 沿视线每 0.5 格走一步，最多 64 格。每一步先查区块已加载（`getChunkNow`），没加载就停、拒绝；方块用 `SoldierWorld.solid` 判断，只读已加载块，不用 `level.clip`。
  - 纯函数 `SoldierShot.march(…)` 返回撞上实心格**之前的最后一个空格**，打在墙的侧面也不会落进墙里。
  - 命中点要过 `SoldierWhere.inWorld`；射线不碰 VS 船（船的方块在船坞坐标）。
  - 通过后 `attack` = 这个空格，`hold = null`。
- `/campaign squad dismiss`：主人所有已加载的友方兵 `discard()`。
- 回执全用翻译键（zh_cn / en_us）。

### 3.6 寻路配额（审卡 M5）
- 原来的 `take(now)` **逐字不动**。新增 `takeFollow(now)`：
  - 每 tick 给跟随单独留 1 个名额（`FOLLOW_PER_TICK = 1`，独立计数，和 `used` 一起在 `roll` 里清零）；
  - 先用这 1 个，用完再走 `take(now)` 的共用名额。
  - 这样友方先拿也挤不掉敌兵的 4 次，跟随每 tick 至少有 1 次。
- 什么时候走 `takeFollow`：友方兵、班处在跟随状态、离主人 > 12 格，**并且大脑这一 tick 正在走向 goal**（`brain.go == GO_GOAL`）。交火时的机动不走它。
  - 条件由 `SoldierBody.followPriority()` 给出：新增 default 方法，返回 false；`FriendlySoldier` 覆写。
  - 大脑侧再与上 `brain.go == GO_GOAL`。

### 3.7 喊话、威胁和其他
- 喊话、手势、交替跃进、压制、换掩体、对枪都走同一个大脑，不另写；友方的班级数据就是 `SoldierSquad`，限频规则相同。
- 对空、爆炸的 DUCK（`SoldierThreatEvents`）和听觉（`SoldierHearing`）只遍历敌兵表，碰到友方兵不会强转、不会空指针（审查已核）。本卡不给友方加，见 3.9。
- 攻城扇区的统计只数 `SiegeSoldier` 和玩家，友方兵不算（PL-022 #9），不需要改代码。

### 3.8 台架与录像
- 驱动加一个场景 `-Dsoldier.scene=battle`：
  - 超平坦地图，两排掩体（沙袋 / 石墙）相距约 30 格；
  - 敌方 4 人班（0 号城）在北，友方 4 人班在南。友方的主人是测试玩家，刷出后立刻 `hold`，不跟着隐身的摄像机玩家跑；
  - 玩家隐身（替身 exempt）当摄像机，先在侧面高处，再跟拍；
  - 打到一方全灭，或满 120 s 为止。
- 日志：
  - 每秒一行 `P`，每个兵带阵营；
  - 每发命中 NPC 一行：开枪者、目标、伤害、剩余血量；
  - 死亡、喊话照 4A。
- 录像 1–2 min，≤ 5 MB，带中文字幕（场景说明 + 关键事件提示），放 `tools/ai/soldier/realgame/video/4d2a-squad-battle.mp4`。

### 3.9 本卡不做（留给 4D2b；PL-022 的 4D 定死要求逐条对照）
- #5 的一部分：准星落在 VS 船上时不做船坞 → 世界换算（射线不碰船）；主人坐着时直接拒绝"进攻此点"。
- #6：停放船体绕行（`HullDetour`）。友方兵卡住时，和敌兵一样用 `SoldierStuck` 绕行。
- #11：友方倒地、拖回、救起。倒地机制在 4C。
- 上下车、命令轮（4E，CREW 会话）。
- 友方的 DUCK（爆炸、飞机）和听觉。
- 友方外观美术（4F）。
- **已照做**：
  - #1（3.1 友方只开步枪和机枪，3.3 火箭筒兵和对空兵不选 NPC）；
  - #2 #3（3.4）；#4（3.2 `sighted` 为空）；
  - #5 的跟随部分（3.2）；
  - #7（3.5 和 3.2 的超额 idle）；#8（3.1 存档、防消失）；#9（3.7）；#10（3.1、3.2）；
  - 预算约定"跟随优先"（3.6）、"最近 4 个 NPC 候选"（3.3）。

## 4 验收（不许删改）
1. **阵营规则**（离线，纯函数）：
   - `SoldierSide.immune`：FRIENDLY 目标被 ENEMY / NONE（玩家）/ 带标记的弹打到都不免，被 FRIENDLY 打到才免；ENEMY 目标被 FRIENDLY 打到不免；`stamp(FRIENDLY) == 0`。
   - `hittable` 九种组合（开枪方 ENEMY / FRIENDLY × 目标 玩家 / ENEMY 兵 / FRIENDLY 兵）按 3.4 写死；其他实体为假。
   - `musket` 的每种结果至少一个用例，包括"假玩家保持原样"和"敌兵子弹打其他实体取消"。
   - 变异体（至少）：友方免玩家伤害；友方能打中玩家；ENEMY 能打中 ENEMY 兵；Musket 友方子弹打玩家不取消。
2. **选目标**：
   - `allowed`：步枪、机枪、狙击可选 `SOLDIER`；对空兵、火箭筒兵不可选。
   - `pick`：同距离时人和 `SOLDIER` 同分；当前目标是车、出现一个距离不到它一半的 `SOLDIER` 时会换过去。
   - `keepId`：有人取人、无人取 NPC、都无取船号。
   - 变异体："`SOLDIER` 不算人"、"`keepId` 忽略 NPC"。
3. **候选取最近**：`SoldierBodies.nearest` 给 10 个距离、射程 50、max 4，返回最近的 4 个下标，按距离排序；超出射程的不返回。
4. **友方的组**（纯方法）：
   - `assign`：8 个兵分 2 班、每班 4 人；有机枪手时它在 0 号位；
   - `goal`：主人在世界内且没坐载具时，goal 在主人身后 4 格附近（误差 ≤ 0.5）；主人坐载具、坐标换算失败、下线时，goal = 兵自己的位置；
   - `nextSquadId` 从 1_000_000 起递增，不重复；
   - `SoldierKind.friendly`：机枪 → 机枪，步枪、狙击、对空、火箭筒、越界值 → 步枪；
   - `SoldierShot.nearLine`：点在线段 1 m 内为真，在起点后方、目标后方、1 m 外为假；
   - `SoldierShot.march`：前方 10 格有实心格时，返回它前面最后一个空格；途中遇到未加载区块返回 null；64 格内没有实心格返回 null。
5. **限额和配额**：
   - `FriendGroup.room`：(0, 0, 4) → 4；(6, 0, 4) → 2；(0, 30, 4) → 2；(8, 0, 1) → 0；n 超过 8 夹到 8。
   - `takeFollow`：同一 tick 里 `takeFollow` 先拿 5 次（1 次专用 + 4 次共用）后，第 6 次失败；
   - 先 `takeFollow` 1 次，再 `take` 4 次都成功，第 5 次 `take` 失败（敌兵的 4 次不被专用名额占）；
   - `take` 第 5 次失败（原规则不变）；
   - 变异体：专用名额不独立计数。
6. **合同**（源码断言，离线；只用于结构，不冒充行为测试）：
   - `FriendlySoldier.addAdditionalSaveData` 先调 `super`，只出现 `FsOwner`、`FsKind`、`FsHold` 三个键；
   - `FriendlySoldier` 覆盖了 `removeWhenFarAway`（返回 false）、`checkDespawn`、`canBeLeashed`、`canChangeDimensions`；
   - 无主人就 `discard()`；
   - `SiegeSoldier` 仍不存档；
   - `lookFriendly` 方法体里没有 `SoldierPlayers`、`pickGround`、`pickAir`、`CampaignIntel`；
   - `chipSoft` 只在开枪方是 ENEMY 时调用；
   - `FriendGroup.sighted` 为空；
   - `onAddedToWorld` 先判 `isLiveMinecraftLevel` 再 `join`；
   - 卸载世界和停服时清表；
   - `down` 只在击杀者是敌对 `SoldierMob` 时写交换点；
   - `hostiles` 有同世界过滤。
   - 变异体（至少）：去掉防消失覆盖；去掉同世界过滤。
7. **4D1 等价不坏**：
   - 新写 `tools/ai/soldier/equiv_4d2a.py`，以 `c4914ce9a` 为基线：
     - 旧 `SiegeSoldier` 的每个方法，在新 `SiegeSoldier` 或 `SoldierMob` 里找到同名方法，规范化空白后逐字相等；
     - 只允许三处不同：
       - `hurt` 里 `friendly(source)` → `immuneTo(source)`；
       - `shout` 调试日志的 `town` → `side()`、`squad()`；
       - 构造函数拆成两段：导航和寻路惩罚那几句搬到 `SoldierMob` 的构造函数，`xpReward = 5` 留在 `SiegeSoldier`；两段拼起来和旧的逐句相同；
     - `SoldierFire.shoot`、`SoldierDamage`、`look` 的敌兵分支（`lookEnemy`）：只允许本卡列出的改动句（3.3 那四处、3.4 的候选和 `musket`）；其余逐句相同。
   - **允许改写的旧断言**（意思不变，逐条列出，其余旧断言一律不许改）：
     - `SoldierChecks.java:959`、`:1330`：`SiegeSoldier` 改为断言 `extends SoldierMob`，并新增断言 `SoldierMob extends PathfinderMob implements SoldierBody`；
     - `:1349-1350`：那四个公开方法改在 `SoldierMob.java` 里查；
     - `:1340`：Musket 过滤句改为断言 `SoldierSide.musket(` 的调用，敌兵打玩家那一支的行为由验收 1 的纯函数测试兜底；
     - `test_soldier_rules.py:37`：变异体锚点从 `SiegeSoldier.java` 移到 `SoldierMob.java` 的 `extends PathfinderMob`；
     - `SoldierPathBudget` 的旧变异体：`take(now)` 逐字不动，它的锚点 `if (used >= PER_TICK) return false;` 原样保留，不需要改；如果实现时这句出现两次，锚点改成带上下文的唯一一段，意思不变。
   - 另外新增：960-961 那组"不是 Raider / Monster"的合同，同样对 `SoldierMob` 和 `FriendlySoldier` 检查。
   - 其余原有段（brain … soldier4as）全过，旧变异体全杀。
   - 跑 `test_siege_*`：失败的要和基线对比，只许有基线已有的失败（`test_siege_tank_rebuild` 编译失败、预览图改写为基线已知）。
8. **回归**：新增测试在基线代码上失败（缺类或断言失败，贴输出）。
9. **台架实跑与录像**（真客户端）：
   - 两个班互相开火；日志里两边都有命中 NPC 的行、都有阵亡、都有喊话（至少 contact、moving/covering、man_down）；
   - 隐身的测试玩家站在友方火线附近时血量不变（友方子弹穿过玩家）；
   - 录像 1–2 min，≤ 5 MB，中文字幕；
   - 做不到的写清卡在哪个类、哪个依赖。
- 游戏内检查项（交整合卡清单）：
  - 完整 jar 刷友方班：跟随、守点、进攻点、遣散都正常；
  - 存档重进后友方兵还在，主人和兵种正确；
  - 走远让区块卸载再回来，兵还在原地，不会瞬移或复制；
  - `/summon radaraddon:friendly_soldier` 出来的兵马上消失，不崩服；
  - 主人坐上 VS 载具时友方兵原地待命；
  - 友方兵打到玩家无伤，玩家打友方兵照常扣血；
  - 装 Musket Mod 时两边的伤害和不装时一致；
  - 敌方坦克同轴机枪的射线上有友方兵时会打中它；
  - spark：同场景按上限（敌 24 + 友 32）≤ 4A 基线 × 1.10。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号见第 6 段
- [x] 编译：台架 `build.sh.txt` 用 javac 编真源码通过，输出 `built …/soldier-4a.jar`；完整 jar 合线前由整合会话 `reobfJar --offline`
- [x] 测试：`test_soldier_rules.py` 15881 通过、0 失败，变异体结果见第 6 段；`equiv_4d2a.py` 结果 EQUIVALENT（64 个成员）；`test_siege_*` 由审查者跑过：air_entry / air_trace / glue / hud_cache / rules 全过，tank_rebuild 编译失败（基线已知），tanks 跑满 600 s 超时、超时前没有 FAIL（这个脚本不编士兵包）
- [x] 回归：新测试在基线上失败（缺 `SoldierMob` / `FriendRules` 等类，编译失败）
- [x] 无吞异常；`FriendGroup` 的登记表和班位表在卸载世界、停服时清理
- [x] 协议 / 存档键 / 注册 ID：新增 `radaraddon:friendly_soldier`、NBT `FsOwner/FsKind/FsHold`（PL-022 已定），其余未改；没有新网络包
- [x] 与整合线冲突：`merge-tree` 只有 `en_us.json` / `zh_cn.json` 末尾追加处的文字冲突，没有同名键，两边都保留即可
- [x] 没有违反相关技术卡的不变量（TK-004：跟随只用世界坐标，主人坐着就原地待命；TK-018 #4：防消失，原地存盘）

## 6 结果（执行者填）
**提交**：
- `b03842479` 实现（一）；
- `d41199819` 离线测试和等价脚本；
- `f6d48c818`、`a8af22ca0`、`bb01ad1e5` 台架；
- `b151985e1` 录像；
- 审查后的修改见其后的提交。

**做了**：第 3 段全部，以及第 4 段 1–9 项。有四处偏差，代码审查已接受：
- (a) 纯规则放在 `FriendRules`（`room / slot / assign / behind / goal / nextSquadId`）和 `SoldierTargets.nearest`，不放在 `FriendGroup` / `SoldierBodies`：后两个类引用了 Minecraft，没法离线编译。`FriendGroup` 和 `SoldierBodies` 调用它们。
- (b) 命令回执 `FriendReply`、方块查询接口 `SoldierCells` 做成顶层类型（项目规则：顶层类）。
- (c) `SoldierDamage.attack` 整段重写成 `SoldierSide.musket` 规则表。敌兵打真玩家、假玩家放行这两支，由 `equiv_4d2a.py` 钉住。
- (d) `lookFriendly` 复制了选中目标之后的那段逻辑。和敌兵相比只少对空兵、Gepard 火线、船号三支，对步枪和机枪没有影响。

**测试**：
- `test_soldier_rules.py`：15881 通过、0 失败；66 个变异体全部被杀（新增 soldier4d2a 段和 10 个变异体），pre-S8 合同照常失败；4.7 授权的旧断言改写（:959、:1330、:1340、:1349-1350 和变异体锚点）意思不变。
- `equiv_4d2a.py`：EQUIVALENT。人为改 `HURT_MEMORY`、去掉一行寻路惩罚、改 Fire 的伤害句，都能报 NOT EQUIVALENT。

**台架实跑**（真客户端，`SCENE=battle`，录了三轮，选第三轮做录像）：

| 轮次 | 结果 | 命中 NPC（敌→友 / 友→敌） | 喊话 |
|---|---|---|---|
| 1 | 约 102 s，敌方全灭，友方剩 1 | 52 / 65 | 两边都有 contact、flank、moving、man_down |
| 2 | 约 61 s，友方全灭，敌方剩 3 | 62 / 27 | 两边都有 contact、flank；man_down 只有友方 |
| 3（录像） | 约 70 s，友方全灭，敌方剩 3 | 52 / 47 | 两边都有 contact、flank、moving、man_down；covering、reload 只有敌方 |

- 第 3 轮阵亡顺序（录屏时间，交火从 27 s 开始）：友 52 s、敌 66 s、友 75 s、友 81 s、友 97 s。
- 友方子弹不伤玩家：第 60–80 s，测试玩家（隐身、生存模式）站在一个友方兵枪口前 2 格。三轮里玩家受伤只记到敌兵（side 0，机枪 3.4）打来的一发，**没有一发来自友方兵**。
- "命中但没扣血"（hurt false）占了近一半：原版受伤后 10 tick 无敌，连射时后面几发落在无敌期里。这对玩家同样成立（`SoldierDamage` 本来就保留原版无敌时间），不是新问题，记在这里。
- 三轮里友方输了两轮：友方在守点（hold），敌兵会按扇区目标推进、包抄。是否要调，等用户看录像再说。

**录像**：`tools/ai/soldier/realgame/video/4d2a-squad-battle.mp4`（76 s，3.1 MB，1280×720，中文字幕：标题，加上发现、包抄、交替跃进、每次阵亡、镜头切换、玩家站在枪口前等事件）。驱动日志在 `4d2a-battle-test.log.txt`，命中和喊话在 `4d2a-battle-events.log.txt`。

**代码审查修改**（r1 修后合）：
- 中 1：敌兵"看"时只给本世界实际存在的友方兵留射线（`SoldierBodies.count`），没有友方兵的攻城和原来一样每次 6 条；
- 中 2：班位表按（世界，主人）分开，`LevelEvent.Unload` 一起清；
- 低：
  - 刷兵回执带上请求数，被限额截掉时用 `spawned_capped` 说明；
  - 两处 javadoc 放回原方法；
  - "不是 Raider / Monster"合同改用原来的正则，并加查 import；
  - `equiv_4d2a.py` 钉住 `SoldierDamage` 敌兵两支；
  - `leave` 清掉空的主人表；
  - 读档时主人变了，先 leave 再 join。

**运行待验**（完整 jar，游戏内）：见第 4 段游戏内检查项，另加两条：
- 超额 idle 的兵在名额空出后不会自动转正，要等区块重载或管理员遣散；
- 装 Musket Mod 时两边的伤害要一致。

## 7 风险与未知
- **难度**：
  - 友方班会替玩家吸引火力、打掉敌兵，攻城变容易；
  - 敌兵多了一类目标，打玩家的火力会分散。
  - 数量上限每人 8、全服 32，是 PL-022 已定的范围；用户 11-18 要求先看效果。
- **性能**：
  - 每次看多 ≤ 4 条 NPC 视线，计入同一份 48 条/tick 的射线配额；
  - 每发子弹多比较 ≤ 8 个碰撞箱；
  - 每秒刷新一遍友方班（≤ 32 兵）；
  - 跟随寻路每 tick 最多多 1 次。
  - 需要 spark 按上限复核。
- 敌方坦克的同轴机枪（`GroundCoaxFire`）沿用"非 `SiegeSoldier` 的活物都打"，射线上的友方兵会被打中，但它不会主动瞄准友方兵。GV-21 会话的文件不改，只在这里记一笔。
- 友方兵不躲爆炸和飞机（3.9），表现上比敌兵"傻"一截，4D2b 补。
- `SiegeSoldier` 改成继承 `SoldierMob` 后，实体数据编号的顺序不变（四个都还在同一条继承链上、同样的定义顺序）。敌兵不存档，没有旧档兼容问题。
- 超额 idle 的兵仍占内存、能被打，只是不动。日志里会记一行，靠管理员遣散。
- **敌兵行为变化（装了 Musket Mod 时）**：敌兵的 Musket 子弹以后打不伤乘员、伞兵、宠物等非士兵 NPC，和不装 Musket 时的命中判定对齐（不装时本来就只打玩家）。假玩家（TAOV 的 AI 座位）不受影响，照旧。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- **审卡 r1（Opus 5.5 子会话，最高强度）：有条件通过**。r2 已改入：
  - H1 防消失；H2 NPC 目标单独一路（`keepId`、`follow` 分支）；H3 无主人就 discard、`super` 存档、`mates` 不返回 null；
  - H4 逐条列出允许改写的旧断言；H5 新写 `equiv_4d2a.py`；
  - M1 Musket 统一 `NPC_DAMAGE`、友方子弹只打敌兵；M2 交换点只认敌对 `SoldierMob`；M3 同世界过滤，`canChangeDimensions` 返回 false；
  - M4 准星射线只读已加载块，`#5` 部分推迟写入 3.9；M5 跟随寻路 +1；M6 超额 idle、班号用全局计数；M7 纯函数加变异体，`look` 拆成两个方法；
  - 低项：语言键、台架先 hold、删掉恒真的验收、同轴机枪的措辞、友方 `lookRays`、`canBeLeashed`、`shout` 日志。
- **审卡 r2：有条件通过**。已改入：
  - N1：跟随单独留 1 个名额，`take` 逐字不动，只在走向 goal 时用；
  - N2：等价脚本允许构造函数拆分；
  - N3：`lookEnemy` 列明四处允许改动句；
  - N4：Musket 规则加假玩家一列，敌兵行为变化写进第 7 段；
  - 低项：`friendInLine` 用 `SoldierPlayers`；非 Raider 合同扩到新类；`march` 取撞墙前的最后一个空格。
- **代码审查 r1（Opus 5.5 子会话，最高强度）：修后合**。没有阻断或高问题；四处偏差都接受。中 1（多占射线）、中 2（班位跨世界）和低项已按第 6 段修改，待复审。
- **代码审查 r2（同一子会话）：通过，可以合线**。r1 的 7 项都已核实；审查者实跑 15881 通过，等价脚本结果 EQUIVALENT。留给 4D2b 的细节：管理员用 `/data merge` 同时改主人和兵种时，`join` 在 `setKind` 之前执行，机枪手选班位按旧兵种判断。
