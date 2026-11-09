# SOLDIER-2 攻城步兵：无视护甲的伤害、能走出去的出生点、会动的小队 AI

- 状态：待审（**未编译**：容器无 Gradle；纯规则 javac 离线测）
- 来源：SOLDIER-1 后续；用户 11-09 原话："还需要改进步兵的 ai 和武器对玩家的伤害。目前感觉 ai 就是喜欢刷在无路可走的房子里面，而且也不怎么移动。我想让他至少变成战地 2042 的 ai。" 伤害确认："伤害无视护甲，大约 4~5 发打死玩家，机枪 6 发，狙击枪 3 发。"
- 执行：Claude（SOLDIER-1 会话）；准入：能推 GitHub，不能编译 / 进游戏
- 审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 指派
- 基线：integrate-20261014@71445cbf ｜ 分支：feat/soldier-2（不碰 integrate / main，不开 PR）
- 部署：本卡不部署
- 相关：SOLDIER-1 卡 `2026-11-06-soldier1-siege-infantry.md`；PERF-4（只读已加载区块：`world/LoadedBlocks`、`getChunkNow`）
- 不许碰：已有 Registry ID / NBT 键 / 网络协议；siege 包（SIEGE 会话）；fleet 渲染

## 1 目标与玩家可见结果
- 士兵打玩家无视护甲：满血 20 时步枪 5 发、机枪 6 发、精确射手 3 发倒地（钻石甲 + 保护附魔也一样）。
- 士兵不再出生在封死的屋子里：出生点必须能走到露天街面；目标分区没加载时刷到最近的已加载敌占分区。
- 士兵一直在动：小队以分区为目标推进、去守玩家正在占的分区；交火时找掩体、换位、交替掩护前进、机枪压制、包抄；丢失目标去最后位置搜索；卡住会换路，困住会自救或被重新放置；远处打得散、移动中更散、刚发现目标时更散。

## 2 已证事实
- 现伤害走 `body.hurt(mobAttack(soldier), DAMAGE[kind])`（`SoldierFire.shoot`），护甲与附魔照减；DAMAGE = {3.0, 2.5, 9.0}：裸装 7 / 8 / 3 发，钻石甲更多。
- Musket Mod 路径（`SoldierMusket.fire`）：子弹 damage = dmg / mobDamageMultiplier，按 musketmod 自己的伤害类型结算（护甲照减）。
- 出生点（`SiegeInfantry.spawnPoint`）只要求"脚下实、脚头两格空、离玩家距离"，不查连通；屋顶以下的室内地面也合格 → 封闭房间。
- `SoldierBrain`：有目标就站定 ENGAGE；只在受伤时跑一次掩体；丢失目标 2 s 后直接回班点；到点后 HOLD 不动。

## 3 设计
### A 伤害
- `SoldierKind.PLAYER_DAMAGE = {4.5, 3.4, 8.0, 0}`（20 血：⌈20/4.5⌉=5、⌈20/3.4⌉=6、⌈20/8⌉=3）。`DAMAGE`（打非玩家生物 / Musket 打非玩家）不变。
- 新数据包伤害类型 `radaraddon:soldier_shot`（`data/radaraddon/damage_type/soldier_shot.json`），加入原版标签 `minecraft:bypasses_armor`、`minecraft:bypasses_enchantments`（只追加）。护甲、附魔都不减；抗性药水仍减（用户只说护甲）。死亡信息语言键 `death.attack.radaraddon.soldier_shot(.player)`。**新增数据包注册项（只追加，双端同 jar）**，不改已有 ID / NBT / 协议。
- 自有 hitscan：打玩家用 `SoldierDamage.source(l, soldier)` + `PLAYER_DAMAGE`。
- Musket 路径：`SoldierDamage` 订阅 `LivingAttackEvent`：直接伤害实体是 musketmod 子弹、攻击者是士兵、受害者是真实玩家 → 取消原伤害，改用 `soldier_shot` + `PLAYER_DAMAGE` 重打一次。两条路径打玩家的发数一致（同一表、同一伤害类型）。
- 原版 0.5 s 受伤无敌不动（多兵同时开火时只取最大单发）；不改。
### B 出生点
- `SoldierGround.open(x,y,z)`：该列天空可见（已加载列的 MOTION_BLOCKING 高度 ≤ y）。`SoldierWorld.standable` 把木门格视为可过（士兵会开门）。
- `SoldierReach.check`（纯）：从候选点在可站格上洪泛（四向，上 1 下 2），最多 `MAX_NODES=320` 格；碰到距起点 ≥3 格的露天格 → 通；起点露天且连通区 ≥ `MIN_REGION=24` 格 → 通；否则拒（封闭房间、小天井）。
- `spawnPoint` 两轮：先只要露天格，再接受能走到露天的室内格；每次找点最多洪泛 12 次；全局每 tick 洪泛格数 ≤ `SoldierPathBudget.FLOOD_PER_TICK=2000`。拒绝原因计入日志（"no way out"）。
- 目标分区种子所在区块未加载 → `SoldierRoster.spawnOrder(…, loaded, seeds)` 改刷离目标种子最近的已加载敌占分区；都没有 → 照旧排队重试。
### C 行为
- `SoldierObjective.pick`（纯）：每 10 s 给每班选目标分区：有玩家在里面、且不是玩家已占的分区（正在被占）里离班最近的 → 守；否则派单的分区（反冲击 / 守军）。班员目标点 = 种子 + 队形偏移。
- `SoldierSquad`（顶层状态）：火力组 = 班内序号 % 2，机枪手（序号 0）固定在掩护组；班内有人 3 s 内见到敌人即"交火中"，交火中两组每 5 s 交替一组前进一组掩护；不交火时都前进。
- `SoldierBrain` 新状态：ADVANCE（交火中轮到本组前进：去前方掩体 / 包抄点，最多 3 s）、SEARCH（丢目标 1 s 后去最后见到的位置，最多 15 s）、PATROL（到点后每 8–15 s 在分区内换位置）、REPOSITION（交火 5–8 s 后换掩体）；受伤且露天时 COVER 照旧。包抄点 = 目标最后位置两侧 10 格（按序号左右分）。
- `SoldierStuck`（纯）：想动却 5 s 位移 <1 格 → 换路（随机偏移点）；30 s 内 3 次 → 自救：所在位置洪泛到不了露天 = 困住 → 由 `SiegeInfantry.relocate` 重新放到本分区可达出生点。
- 精度（`SoldierShot.sigma(kind, walking, dist, onTarget)`）：σ × 距离系数（步枪/机枪 clamp(d/30, 0.5, 2.2)，精确射手 clamp(d/60, 0.6, 1.5)）× 移动 2 × 刚上目标 1 s 内 1.6。打载具与 Verba 规则不变。
### 性能（33 名士兵）
- 每 tick 全局：寻路 ≤ 4 次（原 `SoldierPathBudget.PER_TICK`）、洪泛 ≤ 2000 格、掩体搜索 ≤ 3 次（每次 ≤170 格×3 查询）、看目标按距离 5/10/20 tick 一次；>160 格休眠。测试证明 33 兵同时请求也不超。
### 明确不做
- 不改原版受伤无敌；不加网络包；不改 siege 包；不做真正的"街道图"寻路（用露天偏好 + 原版寻路）。

## 4 验收（离线：`python tools/ai/test_soldier_rules.py --no-mutants`；必要时 `soldier2` 段）
- 伤害：裸装 / 钻石甲+保护 IV 的玩家（原版护甲公式替身），新表 + 无视护甲：5/6/3 发；旧表 + 普通伤害在钻石甲上 > 8 发（旧码失败演示）。
- 出生点：封闭房间必拒；有门的房间接受；露天街面接受；小天井拒；未加载目标改最近已加载敌占分区。
- 卡住：5 s 不动 → 换路；30 s 三次 → 自救；动起来复位。
- 目标驱动：玩家在敌占分区 → 选它；无 → 派单分区；不选玩家已占且无人的分区以外的乱跳。
- 战术：交火中轮到前进组的兵 ADVANCE、机枪手不前进；丢目标 → SEARCH → 回目标；到点 → PATROL 换位；交火久 → REPOSITION。
- 精度：近距散布小于远距；移动更散；刚上目标更散。
- 预算：33 兵每 tick 寻路 ≤4、洪泛 ≤2000、掩体 ≤3。
- 回归：上述伤害发数、封闭房间拒绝在旧代码上失败（贴输出）。
- 游戏内（待验）：钻石甲被步枪 5 发 / 机枪 6 发 / 狙击 3 发打死；装/不装 Musket Mod 一致；士兵不出生在封闭房间；交火时会动、会换掩体、会包抄；卡住会自己出来。

## 5 自检
- [x] 推送 feat/soldier-2（提交号见整合会话消息）
- [ ] 编译 —— 未编译；纯类 javac 通过，MC 侧只做了语法检查
- [x] `python tools/ai/test_soldier_rules.py --no-mutants`：15194 通过 / 0 失败（用户要求少跑测试：没跑变异体和攻城测试，未改 siege 包）
- [x] 旧代码演示：SOLDIER-2 段对基线 71445cbf 源码跑：5 项契约失败（hitscan 仍是 mobAttack + 旧表、无 Musket 转换、无 soldier_shot 标签、出生无可达检查、无重新放置）；旧伤害路径对钻石甲+保护 IV 需 81 发步枪（现 5 发）
- [x] 注册/协议：新增数据包伤害类型 `radaraddon:soldier_shot` 与两个原版标签追加（只追加）；无 NBT / 网络包 / 已有 ID 改动
- [x] 静态状态：`SQUADS` 随城清场、主世界卸载清；`SoldierPathBudget` 新计数随 tick 滚动、`clear()` 清

## 6 结果
- 伤害：PLAYER_DAMAGE {4.5, 3.4, 8.0}（5/6/3 发），`soldier_shot` 无视护甲与附魔；Musket 子弹打玩家在 `LivingAttackEvent` 转成同一伤害；非玩家不变。
- 出生点：露天优先、室内须能走到露天（`SoldierReach`，封闭房间与小天井拒）；目标分区未加载 → 最近已加载敌占分区；日志新增 "no way out" / "flood budget" 拒因。
- 行为：小队目标每 10 s 重选（玩家正在占的分区优先）；交火中两火力组 5 s 轮换前进（机枪手固定掩护），前进去前方掩体（偶数序号）或包抄点（奇数序号，左右分）；交火 5–8 s 换掩体；丢目标去最后位置搜 ≤15 s；到点后 8–15 s 在分区内换位置；卡住 5 s 绕行，30 s 三次且走不到露天 → 重新放置。
- 精度：距离系数 + 移动 ×2 + 刚上目标 1 s ×1.6。
- 运行待验：全部游戏内项（第 4 段）。

## 6b 巡逻与搜索（SOLDIER-2b，用户 11-09 "专门去上网学习其他游戏的 ai 来对比和吸取经验和设计思维，并且加上巡逻和搜索玩家"）
- 调研笔记：`docs/ai/reference/soldier-ai-research.md`（F.E.A.R.、Halo、TLOU、Killzone、战地 2042、潜行类常见做法，带来源和采用项）。
- 巡逻（`SoldierPatrol` + `SoldierSquad.patrolStep`）：不交火、不搜索的班沿本分区一条环线走：种子周围 4 点（半径 12）+ 朝每个相邻敌占分区 45% 处 1 点，按角度排序不交叉；多数人到点后停 3–6 s 再走下一点，40 s 走不到就跳过；巡逻中算"守着目标"，不跑回种子。目标分区换了就重建环线。
- 搜索（`SoldierSearch`，TLOU 式搜索图）：每城一份"最后已知位置"记忆——士兵看到玩家就从那里重新开始；听到响声（`SoldierHearing`：玩家实体发出、或玩家 3 格内、音量 ≥0.8 的声音；士兵在 24×音量格、最多 96 格内能听到；每秒最多一次）在 5 s 内没有新目击时才采用。8 格网格，每 4 s 向外扩一圈（最多 5 圈），士兵走近（5 格）的格子算已搜，每个兵认领不同的未搜格（近的优先）；60 s 无新信息结束。离记忆点 128 格内、未交火的班进入搜索；自己的最后目击优先，然后领城里的搜索格；搜完一格领下一格。
- 状态梯：巡逻 →（听到 / 队友看到）搜索 → 交火 →（丢失）先查自己最后看到的位置 → 城级搜索 → 60 s 后回巡逻。
- 测试：`soldier2b` 段（搜索图扩散/认领/已搜清除/声音不盖目击/过期；环线点数与顺序；到点停留、跳过走不到的点；搜索格驱动 HUNT）。`test_soldier_rules --no-mutants` 15230 通过 / 0 失败。
- 运行待验：开枪/爆炸后附近士兵来查看；丢失玩家后班员分头搜不同位置；平时沿环线巡逻。

## 7 风险
- 未编译：`DamageSource(Holder, Entity)`、`Registry.getHolder(ResourceKey)`、`LivingAttackEvent`、`ChunkAccess.getHeight`、`DoorBlock.isWoodenDoor(BlockState)` 按 1.20.1 名手写。
- `soldier_shot` 的 scaling=never：难度不改士兵伤害（发数固定）；抗性药水仍减伤。
- 听觉靠 Forge PlayLevelSoundEvent：只有服务端播放的声音能被听到（客户端自播的枪声听不到）；模组武器若只在客户端放声音，士兵不会被枪声吸引。
- Musket 转换按类名前缀 `ewewukek.musketmod` 识别子弹；该 mod 改包名会退回原伤害（日志无提示）。
- 包抄点不验证可达，走不到会被卡住检测改道；"沿街道推进"靠露天出生 + 原版寻路，没有街道图。
- 33 兵每 tick 寻路 ≤4，大量士兵同时要路时会排队（看起来是反应慢一点）。
