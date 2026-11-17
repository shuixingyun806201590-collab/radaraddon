# SOLDIER-4A 步兵喊话、手势、无人机与炮击反应（PL-022 第一张）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待审卡）
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md)：第 3 段 #1 #3 #5 #9 #11 #14 #15，以及通用约定（姿态、喊话、预算、规模）
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`（javac 离线）；按 TK-017 能在容器里起真游戏。起不来时找 Grok 4.7 在本机采基线并实跑，卡上写明。
- 审查：审卡用 Claude Opus 5.5 / 最高 子会话（Fable 额度用完，待整合会话确认）；代码审查用 Claude Opus 5.5 / 高 子会话。审查者不是执行会话。
- 基线：`origin/integrate-20261014@b76003c7` ｜ 分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（容器实跑、spark）、[TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)（船坞坐标）
- 不许碰：
  - Registry ID、NBT、SavedData、主通道。
  - `campaign/siege/*`：属于 SIEGE 会话。只调用已有接口；需要新接口时先提给 SIEGE 会话。
  - `crew/*`、`hullwalk/*`、`para*/*`。
  - 伤害数值：用户 11-09 定过"保持现在的难度"。本卡只有 #11 的"震惊"短暂降低射速。

## 1 目标与玩家可见结果
敌兵看起来像受过训练的步兵：
- **喊话**：发现敌人、跃进、换弹、包抄、队友阵亡时，头顶冒出短字幕（"前面有人！""掩护我！""换弹！""左边包过去！""倒了一个！"）。
- **手势**：跃进的人压低身子冲刺，喊话的人举手示意。
- **无人机**：头顶有无人机或听到无人机声时，喊"无人机！"，各自分散躲到屋檐、树冠下，蹲下或趴下不动。
- **炮击**：附近有爆炸时全班卧倒，过一会儿再散开找掩体。

## 2 已证事实（文件:行号，基线 b76003c7）
- **姿态**：
  - `SoldierPose.java:11` 只有 HOLD/WALK/AIM/RELOAD = 0–3；`clamp`（`:22-24`）把其他值压回 HOLD。
  - `SiegeSoldier.java:28-29` 用 `DATA_KIND`、`DATA_POSE` 两个 byte 同步（原版实体数据，不是网络包）；`:96` 只在变化时 `set`；`:123` 客户端收到姿态变化时记下切换时刻。
  - 渲染器 `client/SiegeSoldierRenderer.java:72-74`：模型没解析完就画 hold。
- **大脑**：`SoldierBrain.java:16` 有状态 MOVE…RETURN；`choose`（`:74`）每 tick 重选；`SoldierBrainGoal`（552 行）负责感知、看目标、开火、寻路。
- **小队**：`SoldierSquad.mayMove` 做交替跃进（PL-022 审卡已核实）；包抄是奇数序号去侧面掩体点（`SoldierBrainGoal.tacticSpot`）；阵亡上报走 `SiegeInfantry.down`（`SiegeSoldier.die` `:135`）。
- **听觉**：`SoldierHearing.java:22-50`：
  - 只收玩家实体发出的声音，或玩家 3 格内的定点声音；音量 ≥0.8；每秒最多 1 次；
  - 结果只写进城镇的搜索图。
- **无人机声音**：模组有声音 `radaraddon:drone_fly`、`drone_engine`、`drone_serching`、`drone_alerm`（`sounds.json`；`bread/init/MianbaosModernwarfareModSounds.java:52`）。另有 `helirotor`（`init/ModSounds.java:84`）。
- **爆炸**：
  - 原版 `Level.explode` 会发 Forge `ExplosionEvent`；
  - CBC 自定义爆炸已有钩子 `mixin/cbc/MixinCreateBigCannonsHandleCustomExplosion.java`；
  - `campaign/CampaignCityFlak.java`、`CampaignGroundTanks.java` 已在用 `ExplosionEvent`。
- **预算**：`SoldierPathBudget.java:10-12` 有寻路 4、泛洪 2000、掩体 3 三种配额，没有射线配额；`look()`（`:56`）按距离调看目标的频率。
- **离线测试**：`tools/ai/test_soldier_rules.py:15-36` 的变异体 9（`SoldierRoster`）、16（`SoldierKind.DAMAGE` 只写了 4 项，现在有 5 项）锚点已失效（CZ-G 卡:68）。
- **spark**：TK-017 §"容器里自己采 spark"（`spark-1.10.53-forge.jar`、`-Dairc.spark=true`、`tools/ai/spark_report.py`）。

## 3 设计（定死）
### 3.1 新增和修改（全部顶层类，包 `campaign.soldier`，客户端在 `campaign.soldier.client`）
- **`SoldierShout`（纯）**：
  - 台词编号：CONTACT、MOVING（掩护我）、COVERING（掩护你）、RELOAD、SUPPRESS、FLANK、IN_POSITION、MAN_DOWN、DRONE、ARTY；预留 GRENADE、SMOKE、CLEAR、FALL_BACK 给 4B/4C。
  - `encode(line, tick)` = `(line << 24) | (tick & 0xFFFFFF)`；`decode`。
  - `SoldierSquad` 记 `lastShout`，每班 60 tick 内只喊一句；MAN_DOWN、DRONE、ARTY 优先，不受间隔限制。
  - 每句字幕显示 40 tick。
- **`SiegeSoldier`**：
  - 新增 `DATA_SHOUT`（int，定义在现有两项之后）和 `shout(line, now)`。
  - 不存档：士兵本来 `shouldBeSaved=false`。
  - 这是实体同步数据，不是网络协议，两端同一个 jar 即可。
- **`SoldierPose`**：
  - 新增 SIGNAL=4、CROUCH=5、RUSH=6、PRONE=7、THROW=8、DRAG=9、DOWNED=10；`clamp` 收到 0–10。
  - `fallback(pose)`：SIGNAL、THROW → AIM；CROUCH、RUSH、DRAG → WALK；PRONE、DOWNED → HOLD。
  - `frame` 的播放方式：
    - SIGNAL 播一次，20 tick；
    - CROUCH、RUSH、DRAG 按步幅循环（步长分别为 WALK 的 1.25、0.75、1.5 倍）；
    - PRONE 先趴下 12 tick 再保持；THROW 播一次，18 tick；DOWNED 保持。
  - 本卡只用到 SIGNAL、CROUCH、RUSH、PRONE；THROW、DRAG、DOWNED 留给 4B、4C。
- **`SoldierKind.model`**：新姿态的模型名是 `soldier_<kind>_<pose>`，与 4F 的命名一致。
- **渲染器 `SiegeSoldierRenderer`**：
  - 新姿态的模型没有或还没解析完时，画 `fallback` 姿态。降级到 HOLD 的 PRONE 和 DOWNED 整体绕 X 轴放倒 90°，并压到地面高度；降级到 WALK 的 CROUCH 整体压低到 0.8。
  - 字幕：32 格内、40 tick 内，在头顶 2.3 格处画翻译后的台词，画法同原版名牌（`Font.drawInBatch`，带背景）。超出 `SoldierLod` 的 LOD 0 级别不画。
- **语言文件**：zh_cn / en_us 加 `radaraddon.soldier.shout.<line>`，只加键。
- **`SoldierThreats`（纯规则）+ `SoldierThreatEvents`（MC 胶水，`@EventBusSubscriber`）**：
  - **无人机**：满足以下任一条件即触发。
    - 班长在每秒一次的班级刷新里查：48 格水平距离内有空中接触，且离地高度 < 40 格。离地高度用已加载区块的地表高度。复用 `CampaignCiws.pickAir` 的数据，只由班长查，结果全班共享。
    - `PlayLevelSoundEvent` 里的声音在 `THREAT_DRONE` 列表中（`radaraddon:drone_fly`、`drone_engine`、`drone_serching`、`helirotor`），发生在 48 格内。声音位置不在世界范围内（船坞坐标）时，先用 VS 换成世界坐标（同 TK-004 的做法），换不了就丢弃。
    
    触发后全班喊 DRONE 一次，进入新状态 DUCK。
  - **炮击**：Forge `ExplosionEvent.Detonate`（只收已加载区块）和 CBC 自定义爆炸钩子，都调用 `SoldierThreatEvents.blast(level, pos, power)`。离爆点 24 格内的班喊 ARTY，进入 DUCK：先卧倒（PRONE）40–80 tick，再找掩体。同一班 200 tick 内不重复触发。
- **`SoldierBrain`**：新增状态 DUCK = 12。
  - 优先级：高于 ENGAGE，低于 YIELD（给坦克让路）。防空兵（verba）遇到无人机威胁时不进 DUCK，照常交战。
  - 无人机威胁：在 64 格泛洪内（从 `FLOOD_PER_TICK` 扣）找最近的**有顶格**（`SoldierGround.open` 为假），或头顶是树叶的格子。离已认领这类格子的队友 ≥5 格。走到后 CROUCH 不动 100–200 tick；期间不开火，除非被直接打中。
  - 炮击：原地 PRONE 40–80 tick，然后转 COVER。
  - 威胁持续：每次再触发就续时，最多 400 tick，之后回原状态。
- **交替跃进 #1**：`mayMove` 批准某人跃进时，这个人喊 MOVING，并在跃进期间用 RUSH 姿态；同班离他最近的、正在掩护的人喊 COVERING。
- **步枪压制 #3**：有队友在跃进，而自己在掩护且看不到目标时，步枪兵每 30 tick 朝城镇最后已知位置打一个 3 发点射。走现有机枪压制的路径；判定用 `SoldierShot`，伤害不变。第一次压制喊 SUPPRESS。
- **状态喊话 #5**：
  - 班里 200 tick 内第一次看到目标，喊 CONTACT（同时 SIGNAL 姿态）；
  - 进入 RELOAD 且 8 格内有队友，喊 RELOAD；
  - 队友阵亡（`SiegeInfantry.down`），24 格内的同班人喊 MAN_DOWN。
- **包抄 #9**：奇数序号出发去侧面掩体点时喊 FLANK，到达时喊 IN_POSITION。不改火力。
- **震惊 #11**：MAN_DOWN 后，同班 24 格内的人 60 tick 内射击间隔 ×2。
- **CROUCH 用在哪**：COVER 和 ANGLE 状态静止时；PEEK 退回时。
- **射线配额**：
  - `SoldierPathBudget` 加 `ray(now)`，`RAYS_PER_TICK` 初值 48，以 spark 基线为准，卡上写最终值；
  - `SoldierBrainGoal` 的看目标、开火判定都先取配额，取不到就推到下一 tick；
  - 加常量 `NPC_CANDIDATES = 4`，4D1 用。
- **离线测试**：修好变异体 9、16 的锚点。

### 3.2 线程与时机
- 全部在服务端主线程。
- 事件回调只登记威胁（每维度一个小表，tick 末清掉过期项），不直接改士兵；士兵在自己的大脑 tick 里读。
- 停服、卸载世界时清空静态表（并入 `SiegeInfantry.clearAll` / `unload`）。

### 3.3 不做
- 人声（没有授权音源）、手雷和烟幕（4B）、清房（4C）、友方（4D）。
- 无人机本身的伤害和击落。
- 改伤害、射程、精度。

## 4 验收（不许删改）
- **回归**：新姿态 `clamp(PRONE) == PRONE`，旧代码返回 HOLD，测试失败；交付时贴旧代码上的失败输出。
- **喊话规则**（`SoldierChecks` 新段 soldier4a，调用真实的 `SoldierShout`）：
  - 60 tick 内同班第二句普通台词被压下；
  - MAN_DOWN、DRONE、ARTY 不被压；
  - `encode` / `decode` 往返一致，tick 回绕（24 位）后仍能判断显示期。
- **姿态**：每个新姿态的 `frame` 都有输出且时长对；`fallback` 映射正确；PRONE 趴下后停在最后一帧。
- **威胁规则**（`SoldierThreats`）：
  - 无人机：48 格内低空接触触发，49 格或离地 41 格不触发；
  - 炮击：24 格内触发，25 格不触发；200 tick 内重复爆炸不再触发，但续时；
  - 防空兵不进 DUCK；
  - 续时最长 400 tick。
- **大脑**：DUCK 的优先级（YIELD > DUCK > ENGAGE）；DUCK 期间不开火，被打中时除外。
- **认领间距**：两名队友的躲避点间距 ≥5 格（替身网格）。
- **配额**：`RAYS_PER_TICK` 用完后当 tick 不再出射线；下一 tick 恢复。
- **旧检查**：`test_soldier_rules.py` 全部通过；变异体全部被杀，包括修好的 9 和 16。贴通过数。
- **SIEGE 回归**：`test_siege_*` 全过（碰了 `SiegeInfantry.down` 的调用方）。
- **spark 基线**（TK-017 容器）：同一场景（`/campaign siege soldiers 33` 加 1 个玩家，60 s）分别采改动前、改动后的服务端线程占比，写进第 6 段；改动后增量 ≤ 改动前的 10%。
- **TK-017 实跑**：
  - 截图或日志：刷兵后 10 s 内至少 2 条喊话（服务端日志 `[Soldier] shout`，开发开关下才打）；
  - `/summon` 一个 TNT 在班旁爆炸后全班进入 PRONE；
  - 截图里能看到字幕。
- **游戏内检查项**（交整合卡清单）：
  - 敌班接触后能看到喊话字幕和冲刺姿态；
  - 无人机飞近时士兵躲到屋檐或树下；
  - 炮击时卧倒；
  - 33 兵同屏时帧率与改前相近。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：容器 TK-017 测试模组编译 ｜ 未编译（写明）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服、换存档时清理
- [ ] 协议 / 存档键 / 注册 ID：未改（只加实体同步数据 `DATA_SHOUT`）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反 TK-004 / TK-017 的不变量

## 6 结果（执行者填）

## 7 风险与未知
- 字幕在 33 兵同屏时会不会太吵：每班 60 tick 一句，最多约 11 个班，屏上同时最多约 5 条。太吵就把间隔调大。
- 模组无人机实体（bread 包）是不是 `CampaignCiws.pickAir` 能看到的"空中接触"，开工时先查。看不到的话，只靠声音判定，并在卡上写明。
- 炮击触发会不会被 RPG 兵自己的火箭触发：会。这是真实表现（友军炮火同样要卧倒），只要冷却到位就行。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
