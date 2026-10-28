# BLAST-5 爆炸射线提速：结果逐位不变，参考社区做法

- 状态：待审（编译通过；替身测试通过；游戏待验）
- 来源：用户 2026-10-28："直接预制挖形状吧 如果你的方案能做到同一时间50发爆炸计算不超过2秒我就能接受"；看到预制坑实测后："那就只能用之前的基础上优化了？好吧 但是你可以去社区或者其他技术站或者技术讨论里面学习一下别人是怎么做的优化"。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`integrate-20261014@c13b0673`｜分支：`fix/boom-observer-cam`（续），合入 `integrate-20261014`。
- 部署：本卡不部署；由 Grok 4.6 从整合线部署。协议、存档键、注册 ID、SavedData 格式都不变，新增字段全是瞬态，只改服务端。
- 前序：[BLAST-3 调度](2026-10-27-blast3-exact-destruction-scheduler.md)（含 CZ-2 链接）。经验：[射线开销](../../../工作经验/lessons/blast-rays.md)、[爆炸晚到](../../../工作经验/lessons/destruction-queue-latency.md)。

## 1 目标
- 同一套射线模型，每格剂量、提交表、破坏的方块、CBC 累计伤害都和改前逐位相同。
- 计算尽量快，让 50 发同时落地的爆炸尽早出坑，并且不加 tick 预算。

## 2 社区做法（10-28 调研）
| 做法 | 来源 | 用在本卡 |
|---|---|---|
| 每次爆炸一张方块缓存，前挡直接映射数组；区块直接映射缓存；射线停在同一格不重查。作者自测每发 2.27→0.45 ms | [Paper "Actually optimise explosions"（Spottedleaf/Moonrise）](https://ayakael.net/mirrors/papermc/raw/commit/9abaff8a6688ed5eded51fdf96d74f8f59e31997/patches/server/Actually-optimise-explosions.patch) | 区段记忆采用；逐格缓存试过反而慢，弃用（见第 4 段） |
| 直接映射方块缓存；爆炸跳过空气（曾把视觉大小弄错，后修） | [Lithium 更新日志](https://modrinth.com/mod/lithium/changelog) | 跳过整段空气，按区段 `hasOnlyAir` 判断，不改计数 |
| 射线分到 ForkJoin 工作线程，主线程只落结果；作者自称开销降 60–70% | [Explosion Parallelization](https://www.modpackindex.com/mod/124092/explosion-parallelization) | 未做（第 7 段） |
| 大爆炸分摊到多个 tick | Perfomant Boom | 已有（预算切片） |
| BFS 每格只访问一次，取代射线 | [TNT Optimiser](https://moddex.gg/mod/tntoptimiser) | 与预制坑同类，坑形会变，不采用 |
| 同位置多发 TNT 合并为一次计算 | [MC-260762（OptimizedTnT）](https://mojira.dev/MC-260762) | 炮弹落点各不相同，用不上 |
| 整段写方块，整块区块写完后再重算光照、发包 | [FAWE 讨论](https://forums.spongepowered.org/t/ballot-box-with-check-fastasyncworldedit/12126) | 会改中间过程，需用户同意（第 7 段） |
| 减射线、换形状、简化实体暴露 | [WeaponMechanics](https://cjcrafter.gitbook.io/weaponmechanics/articles/optimizing-explosions) | 牺牲效果，不采用 |

## 3 已证事实（替身世界，JFR）
- 射线不管能量，一律走完整个半径：射进地里的射线几格内能量就没了，后面的格子仍逐个读世界、建格子对象、等区块。
- 地面爆炸约 3/4 的格子访问在空中（he18：上半球每条射线走约 28 格空气）。
- 每一步只走 1 格，调度器每步的额外开销（取时、F1 查询、映射表）和这 1 格的开销相当。
- 主要时间花在哈希表上：查格子、按区段键查空气位图、扩容。

## 4 改动（`DestructionJob`、`WeaponDestructionService`）
- `blastRays`：一条射线同时走所有域（每域一个 DDA，按进入距离取格；距离相同时先取序号小的域，等同原来对命中的稳定排序），能量边走边算。下一格之前的空气已经把能量耗尽，就停下。剂量记在 `rayCells/rayDose`，整条射线走完再加到格子上，所以存档或重载时不会留下半条射线的剂量。
- 每步最多 `RAY_CELLS=256` 格；绝对区和核心区每步最多 `PHASE_CELLS=64` 格，格子和顺序都不变。背面效应阶段结束后这一步就收尾，所以中间存档仍是完整快照。
- 空气位图加区段记忆（`airBits`）。
- `knownAir` + `WeaponDestructionService.emptySection`：区块已加载且该 16³ 区段只有空气（`LevelChunkSection.hasOnlyAir`），射线就不读它的格子，并把整段记为空气（等于此刻逐格读了一遍）。射线仍逐格走，格数上限、C4 截断和能量判断都照旧。
- 建提交表时每格的距离和平局键只算一次（`commitTable`），稳定排序，顺序不变。
- 无效试法：
  - [BLAST-4 预制坑](../../../工作经验/lessons/blast-rays.md)（分支 `wip/blast4-crater`，`e0f0a971`）：he18 地面少碎约 30%，he30 每发 40 ms。
  - Paper 式逐格缓存：射线提前停下后，重复经过同一格的情况变少，加缓存后反而慢（最好值 316–335 ms，不加 213–311 ms）。

## 5 验证
- **Forge 编译：** classpath 下 `DestructionJob` 0 错误；`WeaponDestructionService` 改动行 0 错误，另有 8 个是缺 CBC 包，原本就有。
- **逐位一致：** `tools/ai/test_weapon_destruction_rays.py` 新旧两版各跑一遍（旧版为 `c13b0673` 的 Service+Job），14 个场景逐格比较剂量的二进制位、提交表、剩余方块和 CBC 累计。场景包括：
  - 地表、地下埋炸、空爆；
  - 池塘、铁墙、玻璃、韧性为 0 的方块、基岩；
  - 定向射流；
  - 与地面重合的船、旋转 30° 的船；
  - 区块未加载；
  - 射线中途存档、射线 0 内存档；
  - 6 发重叠齐射走 `tick`。

  4 个变体都被抓到：能量剩 4 就停、只走第一个域、平局取后一个域、把有方块的区段当空气。
- **回归通过：** `test_weapon_destruction`（6213）、`_commit`（42）、`_queue`、`_backlog`、`_parent_veto`、`test_munition_terrain`、`test_campaign_hull_claims`、`proto_destruction_methods`。
- **夹具改动：** `test_weapon_destruction_commit.py` 的方块表按区段计数，新增 `LevelChunk`/`LevelChunkSection`，`execute` 加了 `timeout`、`mutants`，旧版同样取 `DestructionHoldIndex`；`test_weapon_destruction.py` 补 `emptySection` 桩，绝对区中途存档改为"推进到第一格"。
- **计时（替身，不是游戏计时）：** 50 发 he18，直接逐步驱动，取 6 次最好值、3 轮：射线 676–778 → 172–197 ms，全流程 861–977 → 295–334 ms。

  50 发同一 tick 落地，走 `submit`+`tick`，地形按坐标生成，下表是全部出坑所需 tick：

| 场景 | 改前 健康 15 ms / 已卡 2 ms | 现在 健康 / 已卡 |
|---|---|---|
| he18 间距 4（坑相互重叠） | 41 / 219 | 22 / 129 |
| he18 间距 48 | 68 / 329 | 49 / 152 |
| he30 间距 6 | 77 / 392 | 48 / 230 |
| he30 间距 64 | 131 / 615 | 99 / 316 |

## 6 游戏验收（Grok 部署后，运行待验）
1. 同一位置连续炸，坑形、船体破口、墙后掩护与部署前一致（结果应逐位相同）。
2. 一轮 50 发 18 威力炮弹打一片区域：服务器健康时约 1–2 秒内全部出坑，日志 `ticks=` 应在几十以内。
3. 打船（含停在地面上的船）：船体和地面都照旧破坏，没有漏块。
4. spark 看 `WeaponDestructionService.tick`：射线相关的 `sample` 比部署前明显少。

## 7 未做 / 风险
- 分散的大齐射现在受"每 tick 最多提交 2048 个方块"（`MAX_COMMITS`）限制：50 发 he18 约 9 万次提交，至少要 45 tick。破坏方块在游戏里的真实开销（邻居更新、光照、掉落、CBC）替身测不出，需要先在游戏里用 spark 实测，再决定是否调这个上限。
- 服务器已卡（每 tick 2 ms）时，50 发仍要 120–320 tick。要那时也在 2 秒内出坑，下一步是把射线放到工作线程（参考 Explosion Parallelization）。
- 建提交表是一步切不开的工作，最长约 6 ms。
- "整段记为空气"与原来"逐格首次读到才记"只在一种情况下不同：爆炸射线阶段内，有人往同一区段放了方块（第 4 段已说明）。
- 批量写方块：用户 10-28 选了（"做3吧"），见 [BLAST-6](2026-10-28-blast6-batched-breaks.md)。
