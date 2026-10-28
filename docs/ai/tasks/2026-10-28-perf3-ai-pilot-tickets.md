# PERF-3 我方 AI 的 TAOV 假玩家不再挂视距票（CZ-3 方案 A）

- 状态：待审（编译通过；契约测试通过；游戏待验）
- 来源：用户 2026-10-28 看完 spark `5hSba3Tk3z` 的分析（8 名真人、17 个玩家实体、7.5 万区块、堆满后 4 分钟 40 次完整 GC）后说："那你做A吧"。方案原文见 [CZ-3](2026-10-28-cz3-ai-chunk-census.md) 第 7 段。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`perf/spark-kz@ce9e6ffd`（基于 `integrate-20261014@ec1042d8`）｜分支：`perf/spark-kz`（不合线、不部署，等履带一起合）。
- 部署：协议、存档、注册 ID 不变；只改服务端；`mixins.radaraddon.json` 新增 1 项。

## 1 事实
- TAOV 每架 AI 船上有一个 `AiBoundFakePlayer`（反编译 taov-0.7.21：`ownerId` 即船号；每 tick 先 `teleportTo` 到船位，再调 `ServerChunkCache.move`）。它被 `ChunkMap.addEntity → updatePlayerStatus` 当真玩家登记，于是带着一片视距票（含 c2me 不 tick 视距圈）跟着飞机跑。
- spark 里多出来的"玩家"实体：4 人时 1 个，7 人时 6 个，8 人时 9 个。

## 2 改动
- `mixin/perf/MixinChunkMapSkipAiPilot`：在 `ChunkMap.skipPlayer`（SRG `m_140329_`）的 RETURN 注入。原本为 false 时，若 `AiPilotTickets.skip` 判定成立，就改成 true。原版观察者"不生成区块"走的就是这条路；原版 `move()` 每 tick 重新询问，答案变化时把该玩家移出或移回票表（也就不经过 `DistanceManager.addPlayer`，c2me 的视距圈同理不挂）。
- `ai/AiPilotTickets`：只认 TAOV 的 `AiBoundFakePlayer` 类、在线的 ServerLevel，并且 `AiFarKeep.holdsChunksFor(船号)` 成立时才跳过。读 `ownerId` 失败时整个功能关闭，回到原样。开关：`-Dradaraddon.aiPilotTickets=true` 回到原行为。每 5 分钟记一行计数。
- `AiFarKeep`：判定"我们的"船时记录时间（`keepFromManager` 通过战役 / owned 检查之后；`touch` 中 ours 或战役单位）。`holdsChunksFor` 要求：200 tick 内被判为我们的船，并且此刻持有本维度的跟随票。释放、超时或换维度时，假玩家下一 tick 自动恢复挂票。
- TAOV 野生 AI 不变。

## 3 会变的（用户已同意方案 A）
- 我方 AI 周围不再按假玩家刷怪，也不再抬高按玩家计的全局刷怪区块数。
- 我方 AI 周围视距内（原 8 格）的方块和实体不再因假玩家而 tick；机体自身靠 AiFarKeep 跟随票保持：半径 3 内 FULL，中心周围 1 格 entity ticking，再加前导票和地形票。
- `FarCoordEntityGuard.aiPilotOverUnloaded` 原来靠假玩家的票加载 3×3；现在靠跟随票（SLACK=1，所以 3×3 落在半径 2 内）。没加载时照旧跳过该 tick，不同步加载。

## 4 验收（不许删改）
- 4.1 `python tools/ai/test_perf3_pilot_tickets.py` 14/0：mixin 已注册，并且只做 false→true；SRG 名与 1.20.1 映射核对一致；只认 TAOV 假玩家；带 FakeLevel 守卫；开关与反射失败回退；`holdsChunksFor` 三个条件齐全；所有权只在通过判定后记录。
- 4.2 回归：`test_chunk_index` 41/0、`test_ai_terrain_tickets` 22/0。
- 4.3 游戏内（部署后，运行待验）：
  1. 控制区有 AI 飞时，日志出现 `[AiPilotTickets] N pilot checks … skipped`；`/radar_chunks` 里 `player(other)` / `c2me_no_tick…(other)` 的独占 holder 明显下降。
  2. 同样人数下 spark 的已加载区块数、票传播占比、堆占用下降。
  3. 战役 AI 飞机、直升机、对地机照常飞和打；在已加载/未加载区块交界不减速（10-25 不复发）；不出现"船悬停/被 TAOV 收回"。
  4. TAOV 野生 AI 行为不变。
  5. 出问题时加 `-Dradaraddon.aiPilotTickets=true` 重启即可回到原样。

## 5 结果
- Forge classpath javac：`AiPilotTickets`、`MixinChunkMapSkipAiPilot`、`AiFarKeep` 0 错误 0 警告（`-Xlint:all`）。
- 4.1、4.2 通过。

## 6 风险
- 若有我们没想到的东西依赖"AI 周围的视距区块在 tick"（例如船上某些挂载实体在机体所在区块之外），会表现为 AI 周围远处的东西不动。用开关可回退，并请报位置。
- TAOV 版本变了、类名或 `ownerId` 改名时，功能自动不生效（反射失败会关掉并 WARN 一次）。
