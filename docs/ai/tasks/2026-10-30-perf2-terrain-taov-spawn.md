# PERF2-T/S 战役地形高度缓存 + TAOV 刷船节奏

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 10-30 0.1.5 单机 spark（主会话已解析，原始数据不入库）；"做吧 两个优化都开"
- 执行：Claude（本执行会话）；允许替代：无
- 准入：推送 GitHub；离线 javac 台
- 审查：主会话 Claude；不是执行会话
- 基线：`integrate-20261014@bf59988b` ｜ 分支：`feat/perf2-terrain-spawn`
- 构建负责人：Grok 4.6（合整合线后 `reobfJar --offline` 含 sealCores）｜ 源码提交：见第 6 段
- 部署：本卡不部署、不合线、不开 PR
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无地形/刷船条目；经验：[server-perf-patches](../../../工作经验/lessons/server-perf-patches.md)、[ai-terrain-tickets](../../../工作经验/lessons/ai-terrain-tickets.md)、[chunk-holder-scans](../../../工作经验/lessons/chunk-holder-scans.md)、[campaign-shell](../../../工作经验/lessons/campaign-shell.md)
- 不许碰：TAOV 内部类与其对象（不 pin/discard、不 Mixin TAOV）、Registry ID、NBT、SavedData、协议；舰船 AI / 飞机的决策逻辑

## 1 目标与玩家可见结果
- T：舰船寻路查生成器高度（spark `CampaignTerrain.genHeight` 3.70%，其中 `seaFloor` 2.39%）的主线程开销降下来，舰船/飞机行为不变。
- S：战役刷大船时（日志 1400 ms 战役 tick，`schedule 1384 ms`，随后 `Running 2055ms or 41 ticks behind`）不再叠加尖峰；增援总数、位置、顺序、虚拟化规则不变，只改时间分布。

## 2 已证事实（文件:行号为基线）
### T 地形
- 调用链：`ShipNavMap.service` 按块（16×16 格，8 m 一格）依次问 `ShipDepthChart.floorY → ShipDepth.floorY`；`ShipDepth` 自带按 8 格的 `HashMap<Long,Double>`，每 tick 全服最多 24 次生成器探针（`PROBES_PER_TICK=24`），超了答 NaN；满 100 000 条整表 `clear()`（`ShipDepth.java` 旧 17–51 行）。
- 未命中走 `CampaignTerrain.seaFloor(probe=true) → genHeight`（旧 85–94 行）：4 格键 `HashMap<Long,Integer>`，满 200 000 整表 `clear()`，未命中 `probes++`——这是飞机 `PROBES_PER_TICK=2` 的同一个计数，舰船探针一直在占飞机的额度。
- 分辨率：舰船只问格心 `8c+4`，4 格键 `(8c+4)>>2 = 2c+1`，与舰船格一一对应、一半 4 格键不用；且 `ShipDepth` 已先记住同一格，**`GEN_CACHE` 对舰船路径命中率≈0**，只是多存一份、把飞机/路网的键挤出去。
- 两个缓存都不分维度（全局静态），任何维度卸载都清空全部。
- `NoiseBasedChunkGenerator.getBaseHeight` 非主线程：RD-1 先例 `AmmoVanillaHeightColumn` 在工作线程上**自建**生成器和 `RandomState`（同设置、同种子），只对 `AmmoVanillaHeightCapture.tryCapture` 认可的原版噪声维度启用；本卡沿用同一门控和做法，不在工作线程碰活世界或其生成器。

### S 刷船
- `CampaignRuntime.run` 每 20 tick 调一次 `CampaignBodies.schedule`；非编队成功生成一艘即 `return`，`spawn_gap` 1 s，所以**同一 tick 本来就只有一艘非编队生成**。
- `CampaignBudget.take()` 是**准入**：本 tick 第一件重活总放行，之后过 6 ms 才拒。1384 ms 那次正是本 tick 第一件重活，被放行；它之后没有别的重活再问预算，所以日志 `deferred 0` 是对的——延后机制不是没生效，而是它拦不住已经开始的那一次。TAOV 生成算作重活（schedule 里 `take()` 在 materialize 前）。
- 会叠加的地方：① 编队僚机不问 `take()`，同 tick 可连刷（tries≤3）；② 大船后 20 tick 下一轮 schedule 正落在追帧期，再刷一艘就叠成 2 s 落后；③ 同 tick 节点布设（`CampaignBases` 重活）在前，大船仍可再放行（6 ms 内）。
- `repairFullChunk` 在 TAOV `AISchematic.repairAt` 内，一次调用建完整船；我们只能调用 `TaovAISpawningUtils.spawnVehicleFromUnit` 整体，**从调度层无法拆分**（不改 TAOV 内部类的约束下）。池预热 `CampaignPoolWarm` 已把 `joinPool` 的开销挪走，剩下的就是建船本身。

## 3 设计（已实现）
### T
- `campaign/CampaignHeightMemo`（纯 Java）：long→int 开放寻址，两代各 `LIMIT=100 000`；年轻代满了翻代（丢最老一代），老代命中拷回年轻代。替代整表 clear。`CampaignTerrain.genHeight` 改为**每世界一个**（`IdentityHashMap<ServerLevel,…>`），卸载只清该世界。值原样存取。
- `ai/ship/ShipDepthBook`（纯 Java，每世界一个）+ `ShipDepthRegion`（16×16 格 float 数组，=一个海图块）+ `ShipDepthTally`（全服每 tick 24）+ `ShipDepthGen` 接口：
  - 已知格直接答；未知格占一次每 tick 额度，超额答 NaN——与旧逻辑相同；
  - 超额的格同时投给工作线程；工作线程答案到了以后，**仍要占一次额度才变成已知**，所以每格变成已知的 tick 与旧实现完全相同（逐值、逐 tick 一致），只是那次探针在主线程上变成读内存；
  - 前 `SELF_CHECK=64` 个工作线程答案与主线程活生成器逐个比对，有一个不等就永久关掉该世界的工作线程并 WARN；
  - 区域 LRU：超过 `REGIONS_MAX=2048`（52 万格）一次淘汰最久未用的 64 个区域。
- `ShipDepthWorker`（1 个守护线程 `radaraddon-base-height-ship`）+ `ShipDepthCapture`/`ShipDepthJob`/`ShipDepthLevelGen`：门控同 RD-1；队列 4096，满了不投；结果由主线程每 tick 首次查询时取回；世界卸载/停服作废。开关 `-Dradaraddon.shipDepthWorker=false`。
- 舰船探针不再经过 `GEN_CACHE`，但仍调用 `CampaignTerrain.chargeProbe` 占飞机共享计数（工作线程答案被取用也算），飞机行为保持原样。

### S
- `campaign/CampaignSpawnPace`（纯 Java），在 `schedule` 的 `take()` 之前问 `admit`：
  - 按蓝图学 TAOV 生成耗时（未见过的舰船先按 1000 ms），≥250 ms 为大船；
  - 大船只在本 tick 还没有任何重活（`CampaignBudget.fresh()`）且本 tick 没刷过别的时开始；连续 200 tick 不 fresh 也放行（防饿死）；
  - 大船之后本 tick 什么都不再刷（含编队僚机）；轻僚机同 tick 合计 ≤300 ms；
  - 大船耗时 T 后：其它重活 hold `ceil(T/50ms)` tick（`CampaignBudget.spike`，take/idle 拒绝），下一次生成冷却 hold+20 tick。
- `materialize` 只给 `spawnVehicleFromUnit` 计时（含抛异常）；大船记 INFO：`Campaign spawn of … took N ms in TAOV: other heavy campaign work waits … ticks, the next spawn … ticks`。
- 不改候选顺序：被拦的候选 `break`，下一轮仍排第一；被拦的僚机 `continue`。

### 明确不做
- 不改 `PROBES_PER_TICK`、海图分辨率、刷新/重试周期；不把工作线程答案"白给"（那会让海图更快变已知，改变舰船行为）。
- 不调用/Mixin TAOV 的 `repairAt`/`repairFullChunk`，不预建同蓝图池船（会改池组成和物理负载，且未证实 TAOV 会复用）。

## 4 验收（不许删改）
1. 缓存一致：任何已知答案等于格心生成器值 → `test_perf2_terrain_spawn.py` terrain/identity。
2. 无淘汰时新旧（带/不带工作线程）海图答案序列逐位一致 → identity 哈希相等。
3. 每 tick 额度：新实现每 tick 主线程舰船探针 ≤24，超额 NaN 并投递 → terrain + unit budget。
4. 命中率/淘汰：LRU 保住热区；memo 翻代不丢最近键 → unit lru/memo。
5. 工作线程坏值被自检拦下、不进海图 → corrupt + unit selfcheck。
6. 飞机探针/延后数与旧实现相同 → terrain airProbes/airDeferred。
7. 刷船：同一波增援总数、顺序不变；每 tick 最多一次大船；落后峰值下降；整波完成时间不晚于旧版 10 s → pace。
8. 变异：去掉额度、工作线程答案绕过额度、去自检、淘汰全清、memo 整表清、去冷却、大船后可再刷、大船跟在别的生成后、僚机不封顶、去 fresh 规则 → 各自对应检查失败。
9. 回归：test_ship_ai*、test_ship_nav、campaign 系列、test_ground_campaign、workspace check。
10. 游戏内（交整合测试名单）：刷 AI 舰时无 >500 ms 尖峰（见第 7 段：单艘 9.1 Mt 级仍会超）；spark 前后对比 `genHeight`/`seaFloor`。

## 5 自检
- [x] 已推送 `feat/perf2-terrain-spawn`，基于 `integrate-20261014@bf59988b`（提交 88814727 + 8a167c69 + 本卡结果提交）
- [ ] 编译：本会话无 Minecraft/Forge 依赖，未跑 Gradle；纯类与离线台 `javac --release 17` 通过。**待 Grok `reobfJar --offline`**
- [x] 相关测试全跑（第 6 段）
- [x] 回归/变异：10 个关键门变异全部被抓；另用最小桩类 javac 过了 ShipDepth/Worker/Capture/LevelGen/CampaignBudget 的签名检查（桩按 RD-1 先例的调用写，非真依赖）
- [x] 无吞异常（工作线程异常转 NaN=失败，主线程照旧探针）；新静态状态：`ShipDepth.clear()`（停服）、`ShipDepth.forget`（世界卸载）、`CampaignTerrain.clearCache(l)`
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 未碰 TAOV 内部类，无 pin/discard

## 6 结果
### 量化（离线台 `tools/ai/perf2/Perf2Harness.java`，4 艘巡逻舰 12×10 km 群岛 + 6 架虚拟机）
| 场景 | 主线程舰船生成器探针 旧 → 新 | 平均/ tick | 其它 |
|---|---|---|---|
| 8 000 tick（6.7 min） | 32 760 → 7 840 | 4.09 → 0.98（p95 24 → 0） | 答案序列哈希一致；工作线程 24 920 |
| 24 000 tick（20 min） | 76 896 → 10 080 | 3.20 → 0.42 | 哈希一致；旧 GEN_CACHE 77 660 条、来自舰船的命中 0 |
| 72 000 tick（60 min） | 168 752 → 20 336 | 2.34 → 0.28 | 旧 ShipDepth 整表清空 2 次（每次后重问 10 万格、占额度）；新 1 384/2 048 区域、无淘汰 |

- 每 tick 未命中上限两边都是 24（额度没变）；主线程只剩"首次碰到、额度内、工作线程还没答"的探针。
- 命中率（60 min）：ShipDepth 旧 89.9%、新 90.1%；旧 genHeight 对舰船≈0（60 min 的 88 418 次命中全是清空后的重问）。
- 按 spark 估算：`seaFloor` 2.39% ≈ 1.2 ms/tick，主线程探针减 ~85% → 约 0.2 ms/tick（单次探针成本按常数假设，**待实测**）。`airHeight` 1.22% 本卡只去掉整表清空与舰船键挤占，额度与频率未动，预计降幅小。
- 内存：旧最坏 ~8 MB（ShipDepth）+ ~14 MB（GEN_CACHE）装箱对象；新 ShipDepthBook 最坏 ~4 MB 数组、memo 每世界 3.4–6.8 MB 数组，无装箱。
- 刷船（同一波：3 艘大船 1400/1400/900 ms、2 战斗机、4×il28 编队、ch53、4×tu22 编队、又一艘大船）：

| | 落后峰值 | >500 ms tick | 每 tick 最多大船 | 生成数/顺序 | 最后一艘 |
|---|---|---|---|---|---|
| 旧 | 2 142 ms | 5 | 3（tu22 编队 3×360 ms） | 15 / 1…15 | tick 920 |
| 新 | 1 362 ms | 4 | 1 | 15 / 1…15 | tick 920 |

- 单次尖峰 1 412 ms 不变：全部在 TAOV `spawnVehicleFromUnit` 内，我们自己的份额（bind/countHull 等）约 16 ms。

### 测试
- `test_perf2_terrain_spawn.py`：42 通过 0 失败（含 10 个变异）。
- 回归（变基到 `bf59988b` 后）：test_ship_ai 155/0、test_ship_ai_player 77/0、test_ship_nav（`--no-plot`，本机无 matplotlib）27/0、test_ground_campaign 108 门全过、test_campaign_capture 113/0、campaign 其余 aa_damage/ace/air_defence/arrival/ciws/dimension/hull_claims/intruders/kill_hud/nuke/nuke_mission/scars/threat_hud/vehicles 全过、test_perf2_saveddata 9/0、test_perf3_pilot_tickets 13/0、test_ai_terrain_tickets 22/0、test_chunk_index 18/0、`workspace.py check` PASS（退出码 0）。
- 基线已有失败（干净 `bf59988b` 上同样失败，非本卡引入）：test_campaign_cbc_damage、component_repair、cookoff、pool_guard、shell 各 1 项。test_perf2_iteration 需 fastutil jar，本机缺，未跑。

### 运行未验
- 未编译（无 MC 依赖），未进游戏。

## 7 风险与未知
- 工作线程与活生成器一致性靠门控 + 64 次自检；非原版生成器（Terralith 等改 density function 的）门控不过时，退回旧的主线程探针（只有缓存改进）。
- 多维度：旧缓存不分维度（跨维串值），新实现按世界分开——单维度逐值一致，多维度是修正。
- 极少数情况旧实现会因舰船格键恰好与别的用途 4 格键相同而命中 `GEN_CACHE`、不占飞机计数；新实现总是计数。偏差有界（只影响该 tick 飞机是否延后一次探针），不影响搁浅/吃水判断——海图拿到的值完全相同。
- 刷船：`repairFullChunk` 能否拆分未证实，需要看 spark 里它的子节点：若主要是 `ServerChunkCache.getChunk`/`ChunkStatus`（船坞区块同步生成），可以在生成前给池船所在船坞区块挂票预热（下一张卡，需知道 TAOV 选哪条池船与蓝图尺寸）；若主要是 `setBlockState`/光照/BE 构造，则只能 TAOV 侧改。本卡把它之后的叠加去掉，单次尖峰不可降。
- 冷却会让紧挨着的第二艘大船晚 ~2.4 s 出现（20 tick 粒度下实际 ≤3 s）；增援总数与顺序不变。

## 8 审查结论
（主会话填）
