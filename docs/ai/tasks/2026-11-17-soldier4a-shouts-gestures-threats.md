# SOLDIER-4A 步兵喊话、手势、无人机与炮击反应（PL-022 第一张）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：代码审查通过（r3）；未编译；离线测试过；游戏内运行待验。合线前须构建一次（`reobfJar --offline`）；难度项用户 11-17 已拍板（见第 7 段）
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md)：第 3 段 #1 #3 #5 #9 #11（只剩喊话）#14 #15，以及通用约定
- 执行：soldier 会话（session_01AcTM7NHRCTVq31fGTHdZyN），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/test_soldier_rules.py`；按 TK-017 能在容器里起真游戏。做不到的部分交整合会话或用户转派，不自己派。
- 审查：审卡和代码审查都用 Claude Opus 5.5 子会话（审卡最高强度、代码高强度），不是执行会话。
- 基线：`origin/integrate-20261014@b76003c7` ｜ 分支名：`feat/soldier-3`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：
  - [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)：容器实跑、spark
  - [TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)：船坞坐标
  - [TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)：爆心可能是船坞坐标
- 文件范围：
  - `campaign/soldier/*`
  - 共享（只加不改）：
    - `strike/CbcExplosionHooks.java`：兜底分支里加 1 行调用；
    - `assets/radaraddon/lang/zh_cn.json`、`en_us.json`：只加键；
    - 新目录 `tools/ai/soldier/realgame/`。

  已在交接登记。
- 不许碰：
  - Registry ID、NBT、SavedData、主通道；
  - `campaign/siege/*`、`crew/*`、`hullwalk/*`、`para*/*`；
  - 所有 mixin（AGENTS：外部 Mixin 不直接引用本模组实现）；
  - 伤害、射程、精度数值。难度变化只有第 7 段列的那几处，等用户确认。

## 1 目标与玩家可见结果
敌兵看起来像受过训练的步兵：
- **喊话**：发现敌人、跃进、换弹、包抄、队友阵亡时，头顶冒出短字幕（"前面有人！""掩护我！""换弹！""左边包过去！""倒了一个！"），同时配一个原版短音效。
- **姿态**：跃进的人压低身子冲刺，发现敌人的人举手示意。
- **空中威胁**：头顶有低空飞行的 VS 船体时，士兵喊"无人机！"，各自分散躲到屋檐或树冠下，但看见地面敌人仍会还击。
- **炮击**：附近有爆炸时，全班卧倒片刻再散开找掩体。

## 2 已证事实（基线 b76003c7；r1 审卡核实）
- **姿态**：
  - `SoldierPose.java:11` 只有 0–3；`clamp`（`:21-23`）把别的值压回 HOLD。
  - `SiegeSoldier.java:28-29` 有两个同步 byte：`DATA_KIND`、`DATA_POSE`。`SiegeSoldier` 是 final 类，同步数据按类编号，追加一项不影响别的实体。`:72-73` 定义默认值；`:96` 只在姿态变化时 set；`:123` 客户端记下切换时刻。
  - 渲染器 `client/SiegeSoldierRenderer.java:72-74`：模型没解析完就画 hold；模型原点在脚底（`:21`）；碰撞箱 0.6×1.95（`SoldierContent.java:30`）。
  - `SamModels.java:60-63`：每缺一个模型就记一条警告。
- **大脑**：
  - `SoldierBrain.java:16` 是状态表；`NAMES`（`:18`）只有 12 项。
  - 状态选择顺序：YIELD（`:126`）之后紧接 RELOAD（`:127`），COVER 只在看得到目标时进（`:131-137`）。
  - 一进入非瞄准状态，举枪进度就清零（`:76`、`SoldierGun.java:25`）。
  - 压制射击跳过反应时间（`:95`）；子弹在 `step` 里就扣掉（`:96-99`）。
- **`SoldierBrainGoal`**：
  - 下次看目标的时间在看之前就推进了（`:112-114`）；开火射线每发一条（`:171-186`，`SoldierFire.java:69`）。
  - 掩体点只在有威胁点、而且受伤或在换弹时才找（`:313-318`）；找不到掩体点时原地不动（`:480-482`）。
  - 补枪窗口是 60 tick、24 格（`:200`）。
- **小队**：
  - 交替跃进 `SoldierSquad.mayMove`；奇数序号去侧翼站位点（`tacticSpot`）；阵亡上报走 `SiegeInfantry.down`（`:305`）。
  - CZ-G 反攻班的班级数据每秒会被删掉（`SiegeInfantry.java:330`）。
  - `SiegeInfantry.enabledNow()` 只在 city_siege 开着时为真（`:108-110`）。
- **城镇记忆**：包括"听到的"声音，最长保留 1200 tick（`SoldierSearch.java:17-24,33-37`）。
- **空中威胁的来源（r1 M1 查清）**：
  - bread 包里没有无人机实体。`drone_*` 声音只注册了、全仓没有地方播放；`drone_engine` 连 SoundEvent 都没注册。
  - `helirotor` 只在客户端循环播放（`client/HeliRotorLoopSound.java`）。
  - 结论：**目前没有服务端的无人机声源**，声音判定本卡不接。
  - `CampaignCiws.pickAir` 只遍历 VS 船（`:66-75`），有带过滤条件的重载（`:66`）；离地超过 6 格才算空中（`:70`）。
- **爆炸（r1 M2 查清）**：
  - CBC 5.8.3 本身会发 `ExplosionEvent.Detonate`；`strike/CbcExplosionHooks.java:29-36,40-48` 只在没收到 Detonate 时走兜底分支。
  - CBC 高爆弹的 `ShellExplosion` 不发 Detonate，只能从兜底分支拿到（`MixinAbstractBigCannonProjectile.java:30`）。
  - 本模组一枚弹会发多次 Detonate（`WeaponDestruction.java:44,49`）；破坏服务按每个船域各发一次，爆心是船坞坐标（`WeaponDestructionService.java:484-490`）。
  - `destruction/BlastWorldPoint.worldOrNull`（`:18`）负责把爆心换成世界坐标。
  - 爆炸半径在 1.20.1 里是私有字段。
- **命令**：`/campaign siege soldiers [n]` 的 n 最多 6（`SoldierCommands.java:26`）；一个镇最多 24 个兵（`SiegeInfantry.java:595-597`）。
- **LOD**：LOD 0 是 20 格以内（`SoldierLod.java:11`）。
- **离线检查**：15287 项全过；变异体 9、16 的锚点失效（9 号对应的源码已改成 `SoldierRoster.java:84` 的写法，16 号对应的伤害表现在有 5 项，`SoldierKind.java:24`），其余 19 个都被杀。
- **spark**：见 TK-017 §"容器里自己采 spark"。

## 3 设计（定死）
### 3.1 喊话
- **`SoldierShout`（纯）**：
  - 台词 0 = 无台词，也是默认值。1–10 依次为 CONTACT、MOVING（掩护我）、COVERING（掩护你）、RELOAD、SUPPRESS、FLANK、IN_POSITION、MAN_DOWN、DRONE、ARTY。11–14 预留给 4B/4C：GRENADE、SMOKE、CLEAR、FALL_BACK。
  - `encode(line, tick)` = `(line << 24) | (tick & 0xFFFFFF)`。
  - `showing(code, clientTick)`：差值按 2^24 取模，容许客户端时钟落后最多 10 tick，显示 40 tick。
  - 限频 `allow(squadLast, now, line)`：
    - 每班 60 tick 内只说一句；
    - 应答句（COVERING、IN_POSITION）不受限频；
    - MAN_DOWN、DRONE、ARTY 不受限频，但每班每种 200 tick 内只喊一次。
  - 规则都写在这个纯类里。
- **`SiegeSoldier`**：
  - 在现有两项之后追加 `DATA_SHOUT`（int，默认 0），加 `shout(line, now)`。
  - 不存档，是实体同步数据，两端必须是同一个 jar。
- **字幕**：
  - 渲染器在身体变换之外另开一组变换，在头顶 2.3 格处、面向相机，用普通模式画（`Font.DisplayMode.NORMAL`，会被墙挡住，**不透墙**）。
  - 只按距离截断：32 格内才画，跟 LOD 无关。
- **音效**：每句台词配一个原版短音效，不用人声：
  - CONTACT、SUPPRESS、FLANK：`ARMOR_EQUIP_GENERIC`；
  - MAN_DOWN：不配音效（避免和玩家自己受伤的声音混淆）；
  - DRONE、ARTY：`NOTE_BLOCK_HAT`；
  - 其余不配。

  音量 0.6，分类 `SoundSource.HOSTILE`，在服务端用 `playSound` 发（原版音效包，不是我们的通道）。
- **语言文件**：zh_cn / en_us 加 `radaraddon.soldier.shout.<line>`。

### 3.2 姿态
- **`SoldierPose`**：
  - 新增 SIGNAL=4、CROUCH=5、RUSH=6、PRONE=7、THROW=8、DRAG=9、DOWNED=10；`clamp` 收 0–10。
  - `fallback(pose)`：SIGNAL、THROW → AIM；CROUCH、RUSH、DRAG → WALK；PRONE、DOWNED → HOLD。
  - 片长与 4F 卡一致：SIGNAL 20 tick 播一次；CROUCH 一步 16 tick、RUSH 10 tick、DRAG 20 tick，按步幅循环；PRONE 趴下 12 tick 后保持；THROW 18 tick 播一次；DOWNED 保持。
  - `frame` 加参数 `still`：CROUCH 静止时停在第 0 帧。
- **渲染器**：
  - 只预加载已经存在的新姿态模型（先查资源是否存在），缺的不报 MISSING、不去加载，直接走降级画法。
  - 降级画法：PRONE、DOWNED 以碰撞箱的水平中心为中点放倒 90°，再整体下移到身体最低点贴地（不飘、身体落在碰撞箱水平范围附近）；CROUCH 压低到 0.8。
  - **碰撞箱不变**，所以难度不变。4F 的卧倒美术也按这个原则做。
- **姿态怎么用**：
  - SIGNAL 只改画面，不延后开火；打完手势回到瞄准时直接用举枪后的帧，不重播举枪。
  - RUSH：跃进时用。
  - CROUCH：COVER 状态静止、PEEK 退回时用。ANGLE（守角）保持举枪，不换成蹲姿：那是 SOLDIER-3 给玩家的提示。
  - PRONE：炮击时用。

### 3.3 威胁反应（`SoldierThreats` 纯规则 + `SoldierThreatEvents` MC 胶水）
- **事件入口**：回调一进来依次判断：是 `ServerLevel`、`isLiveMinecraftLevel`、是主世界、`SiegeInfantry` 里有活着的士兵。不满足就立即返回。
- **只写班级状态**：回调直接写班的状态，不用威胁表。用 `SiegeInfantry` 的班级表找出受影响的班，写进 `SoldierSquad.duckUntil`、`duckKind`、`duckAt`（爆心）。士兵在自己的大脑 tick 里读班的状态，所以和实体 tick 的先后无关。
  - CZ-G 反攻班的班级数据每秒会被删掉，这些班不响应威胁，第 7 段记录。
- **炮击**：
  - 来源：Forge `ExplosionEvent.Detonate`，以及 `CbcExplosionHooks.afterExplodeCalculated` 的兜底分支（只在这里加 1 行调用，mixin 不动）。
  - 爆心先过 `BlastWorldPoint.worldOrNull`，换不成世界坐标就丢掉（TK-001）。
  - 受影响的班 = 班里任一活人离爆心三维距离 ≤24 格；不读爆炸半径，`blast(level, pos)` 不带 power 参数。
  - 战役自己的来源不算：带 `CampaignSource` 标记的弹，以及本镇士兵自己的 RPG 火箭。弹体上能识别出这个标记时就跳过。
  - 重复调用结果不变：`until = max(until, now + 140)`（卧倒最多 80 + 跑掩体最多 60），从首次触发起最多 400 tick。卧倒和跑掩体各用自己的计时，`until` 只表示"威胁还在"。同一班 200 tick 内只喊一次 ARTY。
  - 空中威胁和炮击同时存在时，炮击优先（先卧倒），`until` 取两者的较大值。
- **空中威胁**：
  - 班长（班里序号最小的活人）在每秒一次的班级刷新里，用 `pickAir` 的过滤重载找候选。range 传 64，因为超过 range 的候选在执行过滤条件前就被丢掉（`CampaignCiws.java:91`）。过滤条件：水平距离 ≤48 格；离地 ≥6 且 <40 格，离地高度在过滤条件里用船体包围盒底部和已加载区块的地表高度自己算，因为 `:70` 对 TAOV 飞机不查高度；6 格这个阈值来自 `CampaignIntel.java:52,64`；不是战役自己的船。
  - 有候选就进入 DUCK：`until = max(until, now + 140)`，从首次触发起最多 400 tick，之后这个班冷却 400 tick，不再因空中威胁进入 DUCK。
- **`SoldierBrain`**：
  - 新状态 DUCK = 12，`NAMES` 补上。
  - 插入位置：YIELD 之后、RELOAD 之前，而且只在**没有可见目标**时生效。可见目标按 `aim != null` 算，不算 RPG 兵要轰的旧位置 `shellAt`。有可见目标时直接回到原有的状态选择（换弹的先 RELOAD，否则 ENGAGE 还击），所以照常还击。
  - 被非爆炸的直接命中时立即退出 DUCK。
  - 防空兵遇到空中威胁时不进 DUCK。
- **DUCK 里做什么**：
  - 空中威胁：在 64 格泛洪内（从 `FLOOD_PER_TICK` 扣，约半径 5 格）找最近的有顶格子（`SoldierGround.open` 为假，高度图已把树叶算进去），离已认领这类格子的队友 ≥5 格。到达后蹲下不动。找不到就原地蹲下。
  - 炮击：原地 PRONE 40–80 tick（纯类给随机数），然后以爆心为威胁点找一次掩体。
    - 掩体配额从 `COVER_PER_TICK` 扣；当 tick 用完就下一 tick 再找，不当成"找不到"。
    - 找到的点存进单独的 `duckCover` 字段，因为看目标逻辑在不需要掩体时会把 `cover` 清空（`SoldierBrainGoal.java:318`）。
    - 找到就去，跑掩体最多 60 tick；找不到就留在原地蹲着。
  - 威胁过期后回到正常的状态选择。

### 3.4 小队动作
- **交替跃进 #1**：
  - `mayMove` 批准某人跃进时，偶数序号喊 MOVING；奇数序号去侧翼时喊 FLANK、到达时喊 IN_POSITION，不喊 MOVING。
  - 同班离跃进者最近、正在掩护的人回一句 COVERING（应答句，不受限频）。
  - 跃进期间用 RUSH 姿态。
- **步枪压制 #3（难度变化，用户 11-17 同意）**：
  - 条件：有队友在跃进；自己在掩护、枪已举起、目标不可见；自己的 `lastSeen` 不超过 100 tick 且是亲眼看到的。补枪时队友传来的击杀者位置（`SoldierBrainGoal.java:202`）不算亲眼看到，要给 `lastSeen` 记来源。
  - 打法：每 30 tick 朝 `lastSeen` 打一个 3 发点射；节奏放进纯类 `SoldierBrain`；判定用 `SoldierShot`，伤害不变。
  - 第一次压制时喊 SUPPRESS。
- **状态喊话 #5**：
  - 班里 200 tick 内第一次看到目标时喊 CONTACT，同时打手势（SIGNAL）；
  - 进入 RELOAD 且 8 格内有队友时喊 RELOAD；
  - 队友阵亡时，离阵亡者最近、24 格内的同班人喊 MAN_DOWN（每班 200 tick 一次）。
- **包抄 #9**：只加喊话。PL-022 #9 写的"就位后正面组才火力全开"**本卡有意不做**：它会改变难度，也和补枪窗口冲突。
- **#11 伤亡**：只喊 MAN_DOWN（见 #5），**不降射速**。用户 11-17 否决了"震惊"，不留成可配置项。

### 3.5 射线配额（r1 M6）
- `SoldierPathBudget.ray(now, n)`：一次取 n 条，不够就整次失败，不会只取一半。
- **开火**：在 `brain.step` 之前按本 tick 要开的发数取配额，结果写进 `SoldierSense.mayShoot`。没取到就不开火，子弹、冷却、点射计数都不动，下一 tick 再试。
- **看目标**：一次看目标所需的射线条数在开头一次取够。取不到就整次推迟，下次看目标的时间不推进。
- 开火先取，看目标后取。
- `RAYS_PER_TICK` 初值 48：基线估算 1 个玩家约每 tick 7 条，4 个玩家约 26 条。最终值看 spark 基线里每 tick 实际用量的 P95 再加 50% 余量，写进第 6 段。
- 射线调用点全部列进第 6 段，包括 `SoldierFire.seek` 有没有打视线射线。
- 加常量 `NPC_CANDIDATES = 4`，给 4D1 用。

### 3.6 离线检查与容器脚本
- 修好变异体 9、16 的锚点。
- 新建 `tools/ai/soldier/realgame/`：替身和驱动都用 `.txt` 后缀（TK-017），加 README，README 写明哪些类是真代码、哪些是替身。场景脚本至少有：刷满一个镇的兵（24 个，`soldiers 6` 连刷 4 次）、TNT 爆炸、spark 采样。4B–4D 复用这个目录。
- 4F 的占位模型生成脚本（`tools/ai/build_soldier_poses.py`）不在本卡，放到 4B 开工前；本卡靠降级画法。

### 3.7 线程、清理与不做
- 全部在服务端主线程。
- 新增的静态状态在 `SiegeInfantry.unload` 和停服时清空。不放进 `clearAll`：那是关 city_siege 时调用的。
- 威胁规则只用基本类型和顶层类。
- 不做：
  - 人声；
  - 无人机声音判定（目前没有服务端声源）；
  - 手雷、烟、清房、友方；
  - 改伤害、射程、精度；
  - #9 的火力门控。

## 4 验收（不许删改）
- **回归**：测试写成 `SoldierPose.clamp(7) == 7`，旧代码返回 0，失败；交付时贴旧代码上的失败输出。
- **喊话**（`SoldierChecks` 新段 soldier4a，调用真实的纯类）：
  - 60 tick 内同班第二句普通台词被压下；
  - 应答句不被压；
  - MAN_DOWN、DRONE、ARTY 不受 60 tick 限频，但同种 200 tick 内只喊一次；
  - `showing` 在回绕处、客户端落后 5 tick 时都判断正确；台词 0 不显示；
  - #1：偶数序号喊 MOVING 并得到 COVERING 应答；奇数序号喊 FLANK、到达时喊 IN_POSITION。
  - #5：CONTACT、RELOAD（8 格内有队友才喊）、MAN_DOWN（24 格内）各有一条正例和一条反例。
- **姿态**：每个新姿态的 `frame` 都按上面的片长输出；`fallback` 映射正确；PRONE 停在最后一帧；CROUCH 静止时停在第 0 帧。
- **威胁规则**：
  - 炮击：24 格内触发，25 格不触发；头顶 30 格的空爆不触发（三维距离）；`CampaignSource` 标记的不触发；重复调用 `until` 不变（只取最大值）；从首次触发起最多 400 tick；200 tick 内只喊一次。
  - 空中威胁：48 格内且离地 6–39 格触发；49 格、离地 5 格、离地 40 格不触发；战役自己的船不触发；400 tick 上限后冷却 400 tick。
  - 防空兵不进 DUCK。
- **大脑**：
  - 状态顺序 YIELD > DUCK > RELOAD；
  - 在 DUCK 中出现可见目标（`aim`）时回到原有选择（换弹的进 RELOAD，否则 ENGAGE）；只有 `shellAt` 时仍在 DUCK；炮击卧倒 80 tick 后仍在 DUCK 并去 `duckCover`；
  - 非爆炸直接命中时退出 DUCK；
  - 炮击 PRONE 结束后以爆心为威胁点找掩体。
- **压制 #3**：满足全部条件才打；`lastSeen` 超过 100 tick、枪没举起、补枪传来的位置都不打；每 30 tick 一个 3 发点射。
- **#11 无震惊**：队友阵亡后同班的射击间隔不变（防回归）。
- **认领间距**：两名队友的躲避点间距 ≥5 格（替身网格）。
- **射线配额**：只在枪已就绪、并且看得见目标或正在压制时才预取，第 6 段记下取了没用上的比例；配额用完时当 tick 不开火，**子弹数和冷却不变**；看目标整次推迟，下次看目标的时间不推进；下一 tick 恢复。
- **旧检查**：`test_soldier_rules.py` 全过，变异体全部被杀，包括修好的 9、16。贴通过数。
- **SIEGE 回归**：`test_siege_*` 全过。
- **spark 基线**（TK-017 容器）：
  - 场景：同一张世界、同一个玩家站位、24 个兵、跑 60 s，改动前后各跑 3 次。士兵的随机数用随机 UUID 做种子，没法固定，所以取中位数。
  - 口径：只统计服务端线程里 `campaign.soldier` 包下的帧占比，取 3 次的中位数；替身代码的耗时不算。
  - 要求：改动后 ≤ 改动前 ×1.10，并记下每 tick 射线用量的 P95。
- **TK-017 实跑**：
  - 开发开关 `-Dradaraddon.soldier.debug=true` 打开后，服务端日志有 `[Soldier] shout <line>`；刷兵后 10 s 内至少 2 条。
  - 玩家先躲到所有兵的视线之外，再在离最近的兵 12–20 格处 `/summon` 一个 TNT：日志里全班进入 DUCK/PRONE，而且只登记一次。
  - 用 CBC 高爆弹打一次：日志里只登记一次，并记下走的是 Detonate 还是兜底分支（仓库两处注释互相矛盾，以实测为准）。容器里装得上 CBC 就在容器测；装不上就交整合会话在本机测，并在第 6 段写明。
  - 截图能看到字幕，换个角度隔墙看不到。
- **游戏内检查项**（交整合卡清单）：
  - 敌班接触后能看到喊话字幕和冲刺姿态；
  - 低空 VS 飞行器靠近时，士兵躲到屋檐或树下，但仍会还击地面上的玩家；
  - 炮击时卧倒，卧倒的兵打得中；
  - 24 兵同屏时帧率与改前相近。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：容器 TK-017 测试模组编译 ｜ 未编译（写明）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在 `unload` 和停服时清理
- [ ] 协议 / 存档键 / 注册 ID：未改（只加实体同步数据 `DATA_SHOUT`）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反 TK-001 / TK-004 / TK-017 的不变量；没有改 mixin

## 6 结果（执行者填）
**r1 实现（soldier 会话，11-17，`feat/soldier-3`）**。分三类写：编译、离线测试、游戏内运行。
- **做了**：
  - 3.1 喊话：`SoldierShout`、`DATA_SHOUT`、字幕（普通模式、32 格）、原版音效（`HOSTILE`）、中英文翻译键。
  - 3.2 姿态：7 个新姿态、`fallback`、`flat`、`still`；渲染器只认已有资源，其余画降级姿态（卧倒贴地，蹲姿压到 0.8）。
  - 3.3 威胁：`SoldierThreats` / `SoldierDuck`（顶层类）、`SoldierThreatEvents`（Detonate + CBC 兜底 1 行，爆心先过 `BlastWorldPoint`，三维距离，跳过战役自己的弹）、空中威胁（`pickAir` range 64 + 自算离地高度过滤）、`SoldierRoof`（找有顶格子，从泛洪配额扣）、DUCK 状态。
  - 3.4 小队动作：#1 MOVING/COVERING 应答、FLANK/IN_POSITION、#3 步枪压制、#5 CONTACT（同时打手势）/RELOAD/MAN_DOWN；#11 只喊话。
  - 3.5 射线配额：看目标整次取，开火前预取；`NPC_CANDIDATES = 4`。
  - 3.6：变异体 9、16 的锚点修好，新增 7 个 soldier4a 变异体；新建 `tools/ai/soldier/realgame/`（README + `scenario-4a.txt`）。
  - 开发开关 `-Dradaraddon.soldier.debug=true`：打 shout、blast、每秒射线峰值三类日志。
- **射线调用点**：
  - 看目标：每个候选一条 `clear` 射线，加上 `CampaignGepardGun.friendlyInLine` 一条。已计入 `lookRays`：玩家数 + 2；发射器类 2。
  - 开火：`SoldierFire.shoot` 每发一条 `WorldShipRayClip`，已在开火前预取。
  - 未计入：RPG 轰击旧位置时的那一条 `clear`（每 100 tick 至多 1 条），`SoldierFire.seek` 不打射线。
  - 取了没用上的比例：待实跑（开火前预取的条件是枪已就绪，且有目标或最后位置）。
- **编译**：未编译。容器里没有 Gradle，也没有完整模组的类路径。士兵包依赖战役、围城、VS 射线等几十个类，TK-017 的"真源码 + 替身"做法要写的替身量接近整个模组，所以容器实跑没做，场景和判据写进了 `tools/ai/soldier/realgame/`。
- **离线测试**：
  - `python tools/ai/test_soldier_rules.py`：15571 项通过、0 失败；28 个变异体全部被杀（含修好的 9、16 和新增的 21–27）；S8 前的基线合同照常失败。
  - 回归：旧 `SoldierPose`（b76003c7）上 `clamp(7) = 0 FAIL`，新代码 `= 7 PASS`。
  - SIEGE：`test_siege_air_entry` / `air_trace` / `glue` / `hud_cache` / `rules` / `tanks`（4503 项）全过。`test_siege_tank_rebuild` 编译失败（`CampaignGroundTanks` 找不到 `CampaignContestGround`），在基线 b76003c7 上一样失败，是已有问题、与本卡无关，已报整合会话。
- **游戏内运行**：待验。需要能构建完整 jar 的机器按 `tools/ai/soldier/realgame/README.md` 跑：喊话、TNT、CBC 走哪个分支、低空飞机、spark 改动前后各 3 次。`RAYS_PER_TICK` 先保持 48，按实跑的 P95 再定。

**r2（按代码审查修，11-17）**：
- 高 1：`SoldierSense.seen = (aim != null)`，DUCK 改按 `!seen` 判断。RPG 兵只有要轰的旧位置 `shellAt` 时仍会躲。
- 高 2：`overwatch` 改成"对面组确实有人在 ADVANCE"（`SoldierSquad.bounding` / `overwatch`，ADVANCE 中每 tick 刷新）。压制时如果正在守角就留在 ANGLE 开火，不再顶掉守角状态。
- 中 3：`overwatch` / `seenFresh` 挪到 `duel()` 之后再算，补枪传来的位置当 tick 不算亲眼看到。
- 中 4：`SoldierBrain.wantsShot`：只有枪手、枪已就绪、并且看得见目标或正在压制时才预取开火射线；在 tick 开头、看目标之前取。
- 中 5：卧倒降级画法抬高到 0.4（头部前沿约 0.375），身体贴地。枪会插进地面，由 4F 的卧倒美术解决。
- 中 6：判断抽成纯函数并补测试：
  - `SoldierShout.forState` / `answer` / `inPosition` / `nearestWithin`；
  - `SoldierThreats.follows` / `phase` / `ownSource`；
  - 删掉恒为 false 的 `campaignOwn` 参数（`pickAir` 本来就跳过战役自己的船）。
  
  仍只在胶水层的：看目标推迟时 `nextLook` 不推进（代码是 `if (now >= nextLook && ray(...))`）、#11 走 `down()` 路径。#11 没有射速字段可以改，以常量测试代替。
- 低 7：直接命中要求有来源实体，摔伤、着火、仙人掌不算。
- 低 8：看目标的射线数只数射程内的玩家，上限 `RAYS_PER_TICK`。
- 低 9：CBC 兜底分支的调用包了 try/catch，异常记 warn。
- 低 10：爆炸日志带来源标签 `via detonate|cbc-fallback`。
- 低 11：炮击接管空中 DUCK 时照常记空中冷却。
- 低 12：压制前检查射线上有没有自己人（`soldierInLine`，纯计算，不打射线）。
- 低 13：
  - COVER 移动改回 WALK；
  - 降级画法里"AIM 接 AIM"不重新举枪；
  - 渲染器改用 `boolean[兵种][姿态]` 查表；
  - IN_POSITION 跑不跑得到要实跑确认，记入游戏内检查项。
- 测试：`test_soldier_rules.py` 15591 项通过、0 失败；32 个变异体全部被杀（新增 28–31；6、23 号的锚点因 ANGLE 开火路径改成唯一写法）。

**r3（按代码复审修，11-17）**：
- **R2-1（高）**：开火射线改成在扣扳机那一刻才取。`SoldierSense.shotRay` 是 `BooleanSupplier`，放在 ENGAGE 和 ANGLE 两处开火条件的最后一项；取不到就不开火、不扣弹，没开的枪不取射线，"取了没用上"的比例是 0。删掉了在 tick 开头预取的 `mayShoot` / `wantsShot`。
  - 新测试：配额一直为 0 时，步枪、机枪、狙击、守角压制、普通压制 400 tick 内都打 0 发；配额充足时每发恰好取 1 条射线。
  - 新变异体：去掉 ENGAGE 或 ANGLE 里的 `shotRay` 判断，都会被杀。
- **L-a**：压制前查自己人挡线只对步枪生效，机枪原有的压制规则不变（不在用户拍板的难度清单里，不改）。
- **L-b**：README 改成看日志里的 `via detonate|cbc-fallback`。
- **L-c**：随 R2-1 一起解决。
- 测试：`test_soldier_rules.py` 15595 项通过、0 失败；32 个变异体全部被杀（删掉 `wantsShot` 那个变异体，新增 ANGLE 处 `shotRay` 的变异体）。

## 7 风险与未知
- **难度变化（用户 11-17 已拍板）**：#3 同意，#11 震惊否决（已删），DUCK 同意。
  1. #3 步枪压制：盲射已知位置，跳过反应时间。限制条件是亲眼看到、100 tick 以内、枪已举起、只在队友跃进时打。用户同意。
  2. #11 震惊：用户否决，已删除。
  3. DUCK：看得见地面目标时照常还击；空中威胁有上限和冷却，不会被一条悬停的小船压住不还手。炮击会让没看到玩家的兵卧倒 2–4 s。
- 一个镇最多 24 个兵，同时最多约 4–6 个班。每班 60 tick 一句，加上不受限频的 MAN_DOWN、DRONE、ARTY，屏上同时最多约 6–8 条字幕。太吵就把间隔调大。
- CZ-G 反攻班的班级数据每秒会被删掉，这些班不响应威胁；`enabledNow` 为假（city_siege 关）时整套不生效。
- 爆炸弹体上的 `CampaignSource` 标记，在 Detonate 事件里不一定拿得到（爆炸源可能为空）。拿不到时，本镇自己 RPG 火箭的爆炸也会让班卧倒，冷却兜底。
- **实机录像（11-18，[video](../../../tools/ai/soldier/realgame/video/README.md)）**：四项都录到了。空中威胁时，一个班通常只有 1 人能蹲到有顶的格子：顶棚搜索只有 64 格，蹲点间距又是 5 格；那一人还停在离棚檐 0.3 格的地方，因为到点判据是 1.2 格。其余人原地蹲。**用户定为保持现状，不改参数。**

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- **代码审查 r3 复审**（同一子会话）：**通过**，没有阻断，也没有高、中、低问题。
  - 审查者用胶水层的调用顺序加真实配额复跑：配额为 0 时步枪、机枪、狙击 400 tick 内都打 0 发；有配额时取射线次数等于开火数。
  - 合线前还剩：构建一次；按 `tools/ai/soldier/realgame/README.md` 跑游戏内验收。
- **代码审查 r2 复审**（同一子会话）：修后合。r1 的 1–13 条已落实；新发现 R2-1（高，开火射线配额拦不住开火，r1 就有，当时漏审）以及 L-a / L-b / L-c，r3 已改，见第 6 段 r3。
- **代码审查 r1**（Opus 5.5 / 高 子会话，11-17）：修后合。2 条高、4 条中、7 条低，r2 已逐条改，见第 6 段 r2。审查者自己确认：
  - `test_soldier_rules`：15571 项、28 个变异体全过；
  - SIEGE 测试除 `tank_rebuild` 外全过，`tank_rebuild` 在基线上也编译失败；
  - 与整合线只有 `AGENTS_HANDOFF.md` 冲突。
- r1（Opus 5.5 / 最高 子会话，11-17）：退回。M1–M12 已在 r2 改：
  - 无人机声音判定删掉，只认 VS 空中船；
  - CBC 只走兜底分支，爆心换世界坐标，用三维距离；
  - 威胁直接写班级状态；
  - DUCK 期间照常还击，加上限和冷却；
  - 压制只打自己的 `lastSeen`；
  - 射线配额整次取，没取到不开火也不扣弹；
  - 字幕只画 32 格内、不透墙、台词 0 表示无；
  - 应答句不受限频；
  - DUCK 的状态插入位置写明、`NAMES` 补上；
  - 验收用合法命令，写明 spark 口径和 TNT 距离；
  - 补上容器脚本目录、原版音效，记下 #9 的有意偏离，登记共享文件；
  - 卧倒画法绕碰撞箱中心放倒。

  建议 1–10 已采纳。
- r2 复审（同一子会话，11-17）：有条件通过，改完 N1–N6 即可开工，不再审卡。已改：
  - N1：炮击时长改为 140，卧倒和跑掩体各自计时；
  - N2：去掉"枪已举起"，有可见目标（`aim`）时回到原有选择；
  - N3：卧倒画法贴地；
  - N4：CBC 验收不预设走哪个分支，写明在哪测；
  - N5：TNT 场景先躲出视线；
  - N6：MAN_DOWN 不配音效。

  建议 1–11 已采纳。建议 11 在 PL-022 里改。
