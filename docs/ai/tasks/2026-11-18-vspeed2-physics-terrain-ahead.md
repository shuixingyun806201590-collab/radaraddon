# VSPEED-2 VS 高速船不限速：物理地形先于区块、被高速带着的实体不等区块

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：容器已验；独立审查两轮“修后合”，代码项全部认可，4.11 口径经用户裁定接受；合入整合线，用户整合包实测待做
- 来源：紧急 bug，接 VSPEED-1。用户 11-18 原话：“我想的是能不能通过技术升级的手段去解决这个问题 而不是限速”；看过原型数字后：“你接手做吧”；压力要求：“你可能要多拉5～8个超速（200m/s）的vs实体 在不同方向上飞行”
- 执行：Claude Fable 5.2，会话 session_01AcTM7RwTmU4xiUJQxVQZV1；允许替代：无
- 准入：能推送 GitHub；能按 TK-017 在容器里跑真 Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j + spark
- 审查：Claude Opus 5.5 / 最高，由执行会话开的独立审查子会话（用户 11-17：不再新开 Fable 审查）；审代码一次
- 基线：`integrate-20261014@8ccb5761f`｜分支名：`feat/vspeed2-terrain-ahead`
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署
- 相关技术卡：TK-017（容器真游戏）、TK-015、TK-016 不变量 16；VSPEED-1 卡第 2 段（机制与基线，全部沿用，出处 `perf/vs-overspeed`）；经验 perf4-sync-chunk-loads、ai-terrain-tickets
- 不许碰：钉哈希的 5 个物理侧类；Registry ID、NBT、SavedData；VSPEED-1 的分支与卡

## 1 目标与玩家可见结果
船以 100–250 m/s 以上飞行时不再被“未加载 = 实心”的墙拦停，服务器不因船上的人进了没加载的区块而停顿；不限制船速。玩家可见：高速飞行连贯；飞过全新地形时地面显示可能跟不上（没有服务器能按这个速度生成整片视野），物理不受影响。

## 2 已证事实
机制见 VSPEED-1 卡 2.1–2.3（VS 只收在 tick 的区块；没收到的分段在 Krunch 里当实心；测速船在 y=200 高空被空气墙拦到 21–33 m/s）。本卡新增（容器，`tools/ai/vspeed-lod/README.md` 与本卡第 6 段）：
1. VS 接受对“游戏还没加载的区块”的地形更新：`ServerShipWorldCore.addTerrainUpdates(dimensionId, List<TerrainUpdate>)`，`VSCore.newEmptyVoxelShapeUpdate / newDenseTerrainUpdateBuilder / newDeleteTerrainUpdate`（javap：VS 自己的 `MixinServerLevel.postTick` 用的就是这几个，`overwrite=true`）。给了“空”分段后船直接飞过去；真区块开始 tick 时 VS 把它 24 个分段全部重发，覆盖我们的。
2. 船真飞起来后，主线程停在“被带着的实体读未加载区块”上：`Entity.updateFluidOnEyes / collide / BiomeManager.getBiome / StructureManager → Level.getChunk → ServerChunkCache.getChunk → managedBlock`（spark 与栈采样）；Forge 在 `Entity.setPosRaw` 末尾还有一处 `level.getChunk(x>>4, z>>4)`（javap `mc-forge-official.jar`）。`create=false` 的读（碰撞、群系）在区块“已在路上”时同样等。
3. 不只玩家自己的 tick：猫 / 幻翼 / 巡逻刷怪器按玩家位置取点，VS 的 `EntityDragger`、射线，世界里按票等级就开始 tick 的实体读还没加载的邻区块——都在主线程等（`-Dradaraddon.vsahead.trace=true` 的调用者统计）。
4. 服务器落后时会连着补 tick，船按墙钟走，被带着的实体“每 tick 位移”此时接近 0：按 tick 位移判“快”会在这几 tick 关门，又去等区块，越等越落后（实测 5–36 s 的停顿）。必须按墙钟判。
5. 6 条船各带一片 VD=10 的区域票（测速驱动的合成负载，不经原版“同时 4 块”节流）以 200 m/s 飞：每秒新请求约 1600 块，生成能力约 15 块/s；主线程耗在给这些区块排生成依赖（`ChunkMap.schedule… / CompletableFuture.allOf`）和卸载存盘（`ChunkSerializer.write`），持有 13000+ 区块、待生成 4500，3 GB 堆溢出。这是需求侧问题，本卡第三部分。

6. **积压的根因（容器，单玩家单船 250 m/s，40 s，`real7-250` 与 `p3b-250` 的票统计）**：原版给玩家视野挂票是“同时 4 张、区块离开视野就撤”，对步行够用；高速时区块进视野拿到票、1 秒后离开视野票被撤，远在它生成完之前。但区块一旦被要求到“完整”，生成流程自己会给它挂一张 `light` 票（`ChunkMap.schedule…`：`status == LIGHT` 时 `addTicket(TicketType.LIGHT, …)`，等级等同完整），直到它的光照阶段做完才放。所以视野扫过的每个区块最终都会被生成到底，不管玩家走了多久：飞行结束时 `light` 票 2400 张、已加载区块 2.1 万、堆 2.8 GB，之后一次性存盘（`ChunkSerializer.write` 的 1 s 级停顿、一次 100 s 停顿）。这不是“生成慢”，是“永远不放弃已经没人要的活”。
7. VS 只给服务器玩家列表（`PlayerList.getPlayers`，VS `MixinMinecraftServer`）里的玩家附近的船保持加载（`shipLoadDistance` 128 / `shipUnloadDistance` 196）。测速驱动的额外船飞出后被 VS 卸载、速度读成 0：本卡 11-18 早先几轮“另外五条船停住”（`real11`、`ai6-*`、第一次 `p3-pl6`）是这个，不是撞墙；这几轮的多船速度作废，只有服务器负载数字可用。修正后的驱动给每条额外船放一个进了玩家列表的假玩家。
8. 本模组自己的 AI 机（`ai/AiFarKeep`）：跟随票半径 3 + 前导票半径 3 + 每块一张半径 1 的地形票，都不经原版节流；TAOV 给每架 AI 机放一个 `AiBoundFakePlayer`，本模组的机体用 `MixinChunkMapSkipAiPilot` 把它的视野票关掉（PERF-3），“野生”TAOV AI 机仍带一整片原版玩家视野。

不变量 / 无效试法（VSPEED-1 与本卡）：走廊只挂中线一列（船侧在区块边界时照撞）；半径 0 的票（VS 不收）；按 tick 位移判“快”；按船轮流之前先到先得的配额（第一条船的远端排在第二条船脚下那列之前）；刚被拦停的船不再“快”就不管了（它站在“实心”里永远起不来）。

## 3 设计

### 3.1 第一部分：物理地形先于区块（`vs2/`，全部顶层类）
- `VsAheadMath`（无游戏类型，离线可测）：`lane(船体世界包围盒, 水平速度, 秒数, 最短, 最长, 余量, out)` = 船体包围盒（四周加 6 格）沿速度方向扫过的全部区块列，近的在前、不重复；`lowestSection` = 船能到的最低分段（船底 − 24 格 − 下沉速度 × 秒数）。
- `VsAheadProxy`（每世界一个，只读生成器，不碰世界，在自己的线程上跑）：
  1. 噪声生成器：在船能到的最低高度处，问生成器的最终密度（9 个角 × 3 个高度）；都不是地面 → 这列从那个分段往上全是空。约 2 ms / 列。
  2. 否则（船可能够到地面），或不是噪声生成器：对一个不属于任何世界的 `ProtoChunk` 跑生成器自己的 `fillFromNoise`（`VsNoStructures`：不认识任何结构、不向世界要区块），读出每格是 空 / 实 / 水 / 岩浆。是地面的“骨架”：没有地表方块、洞穴雕刻、树、建筑、玩家改动。
- `VsTerrainAhead`（服务端，`LevelTickEvent` END）：每 tick 对每条已加载、非静止、水平速度 ≥ `onSpeed` 的船算走廊；走廊里 VS 还不认识（读 VS 挂在 `ServerLevel` 上的 `knownChunks`；读不到时退回“已加载且在 tick”）且我们没给到船能到的高度的列，交线程池算，算好的在服务器线程用 `addTerrainUpdates` 递给 VS。按船轮流、近的优先、每 tick 上限 `columnsPerTick`。VS 接手的列记为“VS 的”；VS 放掉后船还要就重给。`keepTicks` 内没有船需要、VS 也没接手的列，发删除更新收回。刚快过的船（28 s 内，使停船后 40 s 内全部收回）即使停住也保留它周围 5×5 列。
- 不加载、不生成任何区块，不挂票，不对船施力。

### 3.2 第二部分：被高速带着的实体不等区块（`world/RiderChunkGate` + 5 个织进原版的 Mixin）
- 判“快”：玩家看最近两段、各不少于 0.2 s（墙钟）的净位移：两段都达到 `riderSpeed` 的 0.8 倍且方向一致才算（`world/RiderTrack`，无游戏类型，`tools/ai/test_vspeed2_rider.py`），之后保持 1.5 s；其他实体按上一 tick 位移（之后保持 1.5 s）；骑乘者随载具。
- 门开的条件（只在服务器线程）：正在 tick / 移动一个“快”的实体（`ServerLevel.tickNonPassenger / tickPassenger`、`ServerPlayer.doTick`、`handleMovePlayer / handleMoveVehicle` 首尾成对），或被问的区块在某个“快”玩家 12 区块内、某条快船 14 区块内。
- 门开时 `ServerChunkCache.getChunk(x, z, status, create)`：区块已加载照常；没加载：`create=false` 立刻返回 null，`create=true` 返回一个 `EmptyLevelChunk`（空气，和客户端读没收到的区块一样），都不加载、不等。`Entity.setPosRaw` 里 Forge 那次加载同理跳过。
- 区块照旧由玩家视野的票异步加载，本部分不改任何票。

### 3.3 第三部分：快到做不完的视野，不再新生成（`world/ChunkDemand` + 2 个织进原版的 Mixin）
- 规则一句话：**高速时只加载盘上已有的，不生成新的；慢下来立刻按原版补。**
- “高速”：玩家用同一测法（`RiderTrack`）达到 `noNewChunksSpeed`（默认 100 m/s；测法按 0.8 倍起算，所以玩家实际约 80 m/s 起，`riderSpeed` 同理约 24 m/s 起，配置注释已写明），之后保持 2 s；船按 VS 速度（`VsTerrainAhead.carries`）。
- 玩家视野：`MixinPlayerTicketTrackerNoNewWhileFast` 在原版 `DistanceManager$PlayerTicketTracker.onLevelChange(JIZZ)` 头部问 `ChunkDemand.intercept`。要给票时，若这个世界有高速玩家、没有任何不高速的玩家把这块放在自己视野里（按原版记的视野中心 `getLastSectionPos`，范围取跟踪器自己的 `viewDistance`），且“这块及其周围 4 格内不是全部已存盘完整”，就先不给、记下来；要撤票时，没给过的直接作废。每 2 tick 复查记下来的：理由没了（慢下来了 / 有慢玩家在看 / 查盘结果回来是完整的）就用原版自己的方法（反射调同一个 `onLevelChange`）交还，从此走原版节流、原版撤票。
- “已存盘完整”：原版存储线程的 `ChunkScanAccess.scanChunk` 只读区块 NBT 的 `Status` 字段（含未落盘的待写），每块查一次，“不是”600 tick 后可再查；区域文件不存在的直接算“不是”，不向存储线程发请求（否则每飞过一个区域留下一个空 `.mca`）。每 tick 至多 96 次、同时至多 512 次查询，查不过来的当“不是”。
- 别的模组自己的视野票（用户整合包有 C2ME：模拟距离以外的视野由它的 `c2me_no_tick_vd` 票加载，每块一张、同时若干张、离开视野就撤，留下的积压与原版票一样）：`MixinDistanceManagerDemandScope` 在 `DistanceManager.addTicket / removeTicket(long, Ticket)` 头部问 `ChunkDemand.interceptView`，票类型名含 `no_tick` / `notick`（与 `ChunkTicketCensus.playerDriven` 同一判据）的按同一规则先不挂、记下这张票；理由没了就由近到远、每 2 tick 至多 48 张用同一个 `addTicket` 挂回去。读过 c2meF 0.2.0-alpha.12 的字节码（`PlayerNoTickDistanceMap`）：票没挂上时没有 holder，它自己等区块的 future 立刻完成、并发名额立刻释放；它撤票时本来就没有票。
- 周围 4 格的理由：玩家票等级 31，要求 2 格内完整、3 格有地物、4 格有地形；4 格内都已完整，这张票就什么也不生成。
- 本模组 AI 机（`AiFarKeep.pulse / lead / terrain`）：`VsPhysics.tooFastForChunks(level, shipId)` 为真时，三种票都只挂在 `ChunkDemand.saved(…, 半径 + 2)` 为真的位置；没生成过的地方一张不挂，但 `TICKETS / DIM` 照记（`holdsChunksFor` 仍为真，驾驶员的视野票不会回来）。低于阈值与以前完全一样。
- 第二部分随之改两处：（一）判“快”不再看单 tick 位移。服务器上玩家位置在“自己的移动包”和“带着它的东西”之间来回跳：容器里 20 m/s 的船回程时玩家被判成快（门回答了 2 542 次读），稳定 250 m/s 时又会连着几 tick 位移为 0。改成两段净位移 + 同向后，来回跳相互抵消、一次传送只落在一段里（不算快，落点照原版等区块）、补 tick 不影响（看墙钟）。试过又撤掉的：连续 3 tick 计数（来回跳时清零）、按步长识别“飞行途中的传送”（稳定 250 m/s 时每隔一两秒误判，门一关积压就回来）。（二）玩家停下后门一直开到脚下区块加载完（上限 30 s），不再是固定 1.5 s——否则停在没生成的地方时，玩家自己的下一 tick 就排在所有待生成区块后面等。
- 不做：别的票源（僚机、制导武器、航母、弹药租约、别的模组）各自的收敛；它们仍可能在高速时制造同样的积压，见第 7 段。

### 3.4 配置 / 命令 / 存档
- `config/radaraddon-vsahead.toml`（COMMON）：`terrainAhead=true`、`onSpeed=24`、`aheadSeconds=4`、`aheadMost=1600`、`groundMargin=16`、`columnsPerTick=96`、`threads=2`、`keepTicks=200`、`ridersDoNotWait=true`、`riderSpeed=30`、`noNewChunksWhileFast=true`（需要 `terrainAhead` 与 `ridersDoNotWait` 都开）、`noNewChunksSpeed=100`。
- `/radar_vsahead`（权限 2）：两部分的开关、计数、每列耗时。`-Dradaraddon.vsahead.trace=true`：每 5 s 在日志里列出“门关着时仍在等区块”的调用者。
- 不改存档、NBT、注册 ID、网络协议；`RadarAddonMod` 加一段配置注册；`mixins.radaraddon.json` 加 7 项；`VsPhysics` 加 `tooFastForChunks`；`ai/AiFarKeep` 三处判断（`tools/ai/test_ai_terrain_tickets.py` 加 5 条）。

### 3.5 明确不做
不限速；不挂走廊票；不改 VS / Krunch / C2ME；客户端不画“代理地形”；已生成区块的精确读盘（盘上数据直接转体素）留作后续。

## 4 验收（不许删改；要改先在卡上申请）
容器场景同 VSPEED-1 6.1（seed 12345、VD 10、5×3×3 铁船、推进 30 m/s²、出航 40 s 全新地形 / 回程），测试模组编入本卡真源码（`tools/ai/vspeed2/realvs/build.sh.txt`）。撞停 = 物理步间沿航向速度降 > 20 m/s 且非指令（掉头瞬间 0 → 负值不算）。每格 3 轮。
| # | 场景 | 期望 |
|---|---|---|
| 4.1 | 单船 250，y=200，出航（全新地形） | 撞停 0；有效速度 ≥ 200 m/s；TPS 均 ≥ 19.5、最小 ≥ 15；MSPT 均 ≤ 30、p95 ≤ 45 |
| 4.2 | 同上，回程 | 撞停 ≤ 1；有效速度 ≥ 200；TPS / MSPT 同 4.1 |
| 4.3 | 单船 250，y=181（比出生点山顶高 15 格） | 出航撞停 0；用到稠密分段（计数 > 0）；TPS / MSPT 同 4.1 |
| 4.4 | 单船 100、400 | 出航撞停 0；TPS 均 ≥ 19.5 |
| 4.5 | 低速不变：单船 20 m/s（< onSpeed） | 请求列数 0、门回答次数 0；MSPT 与关掉本卡两项的对照差 ≤ 15% |
| 4.6 | 关掉 `terrainAhead` / 关掉 `ridersDoNotWait` 各一组 | 分别退回基线形态（撞停多 / TPS 掉），证明各自起作用 |
| 4.7 | 停船后 | `keepTicks` + 30 s 内“跟随的列”归 0，收回数 = 给出且未被 VS 接手的列数 |
| 4.8 | 离线 `tools/ai/test_vspeed2_ahead.py` | 全过；含“只挂中线一列”的反例必须不过覆盖断言 |
| 4.9 | 6–8 船 200 m/s 各走各向，**负载源为假玩家**（3.3） | 第三部分完成后定阈值；之前只记录 |
| 4.10 | 约束 | 不新增票类型、不对船施力、不改存档 / 注册 / 协议；钉哈希 5 类未动；无吞异常 |
| 4.11 | 第三部分，单船 250 全新地形（11-18 追加，不改上面各条） | 飞行中已加载区块数不增长（末 − 初 ≤ 500）；`light` 票峰值 ≤ 100；MSPT 均值不高于关掉第三部分的同场景 |
| 4.12 | 第三部分，先 60 m/s 飞出一条已生成的带，再 250 飞过它 | 带内区块被加载（“交还”计数 > 0、已知完整 > 0）；带外不生成；TPS 均 ≥ 19.5 |
| 4.13 | 4.9 的阈值（11-18 追加）：6 船与 8 船，每船一个玩家，200 m/s 各走各向 | 每条船全程 ≥ 190 m/s、撞停 0；TPS 均 ≥ 19.5；MSPT 均 ≤ 30 |
| 4.14 | AI 机票源（照 `AiFarKeep` 的票形），6 船 200 | 新规则下不挂票的次数 > 0、TPS 均 ≥ 19.5；`tools/ai/test_ai_terrain_tickets.py` 全过 |
| 4.15 | 静止玩家一次传送 600 格到未加载处（驱动 `JUMP=600`） | 不算高速：快玩家数 0、门回答次数不增、脚下区块按原版加载 |
| 4.16 | 装上真 C2ME（c2meF 0.2.0-alpha.12，模拟距离 5 / 视距 10），单船 250 与 6 船 200 | `c2me_no_tick_vd` 票被按住的计数 > 0；已加载区块数不随飞行增长；TPS 均 ≥ 19.5；与关掉第三部分的同场景对比 |
报告分三栏：编译通过 / 运行已验（容器）/ 运行待验（用户整合包：C2ME、TAOV、多人、专用服、真机核数、光影）。

## 5 自检
- [x] 已推送：分支 `feat/vspeed2-terrain-ahead`，提交号见卡尾“提交”一行
- [x] 整模组编译：容器无 `libs/`，不能。测试模组编入全部新类与 7 个 Mixin（`tools/ai/vspeed2/realvs/build.sh.txt` 的 `REAL` 列表），编译通过并在真游戏里跑过；`AiFarKeep` 与 `VsPhysics` 的改动不在测试模组里：`AiFarKeep` 对替身编译通过并由 `test_ai_terrain_tickets.py` 运行，`VsPhysics.tooFastForChunks` 一行转调，**只读过未编译**
- [x] 离线测试：`test_vspeed2_ahead.py` 17 过（含“中线一列”反例）；`test_vspeed2_demand.py` 23 过（11 条行为 + 11 个变异全部被发现）；`test_vspeed2_rider.py` 16 过（9 条行为 + 6 个变异）；`test_ai_terrain_tickets.py` 29 过（新增 7 条；`--old` 仍按设计失败）
- [x] 新增静态状态在停服 / 卸载世界时清理：`VsTerrainAhead.WORLDS` 与线程池、`RiderChunkGate` 各表、`ChunkDemand.BY_MANAGER / BY_TRACKER / VIEW_TYPES` 与反射缓存
- [x] 与整合线：`git merge-tree --write-tree origin/integrate-20261014(7fbac5b7d) HEAD` 无文字冲突；共享文件 `RadarAddonMod`（配置注册一段）、`mixins.radaraddon.json`（+7 项）、`vs2/VsPhysics`（+1 方法）、`ai/AiFarKeep`（3 处判断）、`ai/FighterAirPilot`（`columnTop` 无区块分支）、`ai/tac/TacSense`（`ground` 无区块分支；这两个 AI 文件交接里当前没有在做的会话，11-06 以后整合线没人动过，已告知整合会话）、`工作经验/INDEX.md`（+1 条）、`AGENTS_HANDOFF.md`（本会话两行）
- [x] 无吞异常：反射找不到方法 → 记一次日志并关掉对应功能；查盘失败 → 计数 + 记一次日志，当“未存盘”；生成器代理失败 → `VsTerrainAhead.complain`

## 6 结果（容器，4 核，seed 12345，视距 10；终稿代码，干净环境）
读法：每格“出航 / 回程”；速度 = 0 号船沿航向的平均（起步 3 s 不计，含其后的加速段）；“撞停”不含掉头瞬间；TPS 括号内是最小值；MSPT = 均 / p95 / 最大。早先的轮次（中间版本、以及 04:41–05:21 有一个超时对照留下的孤儿进程占着 2 个核的那些）不列，原始日志都在本会话草稿区；驱动与脚本在 `tools/ai/vspeed2/realvs/`（`row.py` 出这些数）。

**单船**
| 场景 | 速度 m/s | 撞停 | TPS | MSPT | 已加载区块峰值 · `light` 票峰值 · 堆峰值 |
|---|---|---|---|---|---|
| 250，全关（早先）`base250` | 28 / 68 | 16 / 3 | 20.0 (19.5) / 20.0 (18.3) | 21 / 29 / 87 · 29 / 37 / 122 | — |
| 250，只关 `terrainAhead` `f-noterrain` | 28 / 63 | 16 / 4 | 20.0 (19.4) / 19.9 (18.9) | 23 / 30 / 118 · 30 / 39 / 118 | 5 188 · 20 |
| 250，只关 `ridersDoNotWait`（第三部分随之关）`f-noriders` | 235 / 144 | 0 / 0（回程有整秒 0 tick，船速一度到 0） | 20.0 (16.4) / 19.1 (**0.0**) | 22 / 37 / 255 · 38 / 42 / 95 | 19 744 · 1 730 · 2.89 GB |
| 250，一、二部分 `f-250-p2` | 235 / 234 | 0 / 0 | 20.0 (15.9) / 20.0 (19.2) | 17.9 / 26 / 172 · 22.8 / 27 / 76 | 20 776 · 2 385 · 2.89 GB |
| **250，三部分**，三轮 `f-250` `f-250b` `f-endwait` | 236 / 235；235 / 236；236 / 234 | 0 / 0 ×3 | 20.0 (19.4) / 20.0 (19.2)；20.0 (19.8) / 20.0 (19.2)；20.0 (19.4) / 20.0 (19.8) | **7.8 / 16 / 62 · 8.4 / 21 / 76**；8.6 / 22 / 64 · 7.9 / 16 / 59；9.8 / 20 / 80 · 8.1 / 12 / 82 | 4 934 · 111 · 2.05 GB；4 996 · 115；4 804 · 93 |
| 250，三部分，y=181（山顶上 15 格），三轮 `f-low` `f-low2` `f-low3` | 235 / 235 ×3 | 0 / 0 ×3 | 20.1 (19.8) / 20.0 (19.7)；20.0 (19.4) / 20.0 (19.2)；20.0 (19.4) / 20.0 (18.8) | 8.7 / 17 / 71 · 8.5 / 15 / 69；9.7 / 21 / 84 · 8.4 / 20 / 69；10.0 / 25 / 70 · 8.9 / 20 / 75 | 5 114 · 138；4 983 · 108；5 021 · 130；稠密分段 141 / 130 / 109 |
| 250，三部分，先 60 m/s 铺 3 km 带再飞过 `p3-over-savedb` | 240 / 234 | 0 / 0 | 20.0 (14.6) / 20.0 (18.9) | 12.0 / 26 / 83 · 10.5 / 23 / 87 | 4 935 · 94；带内加载 2 219 块、飞行中新生成 0，因“已存盘”交还 828 |
| 100，三部分 `f-100` | 100 / 100 | 0 / 0 | 20.0 (18.9) / 20.0 (18.9) | 11.5 / 26 / 109 · 10.7 / 27 / 103 | 4 561 · 74 |
| 400，三部分 `f-400`（40 s 一程，13 s 才加到 400） | 350 / 297 | 0 / 0 | 20.0 (19.5) / 20.0 (19.0) | 9.3 / 21 / 76 · 8.8 / 18 / 86 | 5 200 · 114 |
| 20，三部分 `f-20` | 20 / 20 | 0 / 0 | 20.0 (19.1) / 20.0 (19.4) | 27.4 / 35 / 86 · 21.6 / 32 / 136 | 请求列数 0，门回答 0，按住 0 |
| 20，全关 `f-20-off` | 20 / 20 | 0 / 0 | 20.0 (17.4) / 20.0 (19.3) | 27.3 / 37 / 94 · 24.0 / 37 / 151 | — |

**多船 200 m/s，各走各向，每船一个进了玩家列表的玩家（原版视野票）**
| 场景 | 各船速度 | 撞停 | TPS | MSPT | 已加载区块峰值 · 堆峰值 |
|---|---|---|---|---|---|
| 6 船全关 `p0-pl6` | 0 号 8 / 43，其余大多停住 | 79 / 8 | 20.0 (18.7) / 20.1 (19.3) | 29 / 39 / 76 · 36 / 39 / 83 | 11 338 |
| 6 船一、二部分 `p2-pl6b` | 出航都 200；回程多数停住 | 0 / 5 | **13.4 (0.5) / 0.5 (0.3)** | 25 / 35 / 1 783 · **1 161 / 1 587 / 1 870** | **45 760 · 3.00 GB**，21 次 ≥1 s 停顿，420 s 超时 |
| **6 船三部分** `f-pl6` | 都 200 | 0 / 0 | 20.0 (14.6) / 20.0 (13.0) | 17.3 / 34 / 100 · 15.3 / 25 / 133 | 12 585 · 2.43 GB |
| **8 船三部分** `f-pl8` | 都 200 | 0 / 0 | 20.5 (13.1) / 20.0 (11.7) | 14.2 / 26 / 56 · 16.4 / 24 / 118 | 16 922 · 2.32 GB |
- TPS 最小值都出在起步和掉头那几秒（多条船同时在 100 m/s 以下，那段按原版给票）。
- 较早的同场景轮次（`p3-pl6`、`p3-pl6b`、`p3-pl8`，中间版本）结论相同：都 200、撞停 0、TPS 均 20.0–20.2、MSPT 均 13.9–17.4。

**AI 机票形（照 `AiFarKeep` 的三种票，另 5 条船不带视野）**
| 场景 | 各船速度 | TPS | MSPT 均 | 已加载区块峰值 · `light` 票峰值 |
|---|---|---|---|---|
| 旧规则 + 三部分 `p3-ai6old` | 都 200 | **9.4 (0.3)**，343 s 时崩溃（堆 3.0 GB） | 29 | 27 120 · 3 836 |
| 新规则 + 三部分 `f-ai6` | 都 200，撞停 0 | 20.0 (18.6) / 20.0 (18.9) | 25.2 / 27.2 | 19 080 · 1 358（来自起步与掉头的低速段，不随飞行距离增长） |

**装上真 C2ME（c2meF 0.2.0-alpha.12，模拟距离 5、视距 10）**
| 场景 | 速度 | TPS | MSPT | 备注 |
|---|---|---|---|---|
| 单船 250 一、二部分 `c2me-off` | 237 / **83** | 19.6 (5.9) / **9.3 (2.2)** | 18 / 27 / 184 · **117 / 174 / 3 034** | `light` 票 2 667、堆 2.97 GB、19 次停顿，420 s 超时 |
| 单船 250 三部分 `f-c2me` | 237 / 235 | 20.0 (19.9) / 20.0 (18.9) | **7.7 / 16 / 74 · 7.5 / 13 / 72** | 已加载区块峰值 5 710；按住原版票 1.17 万次、C2ME 票 2.13 万次；交还只发生在两次停船 |
| 6 船 200 三部分 `f-c2me-pl6`（交还限流之前） | 都 200，撞停 0 | 20.1 (16.4) / 20.7 (7.8) | 13.6 / 32 / 115 · 17.7 / 22 / 223 | 飞行中不增长；远端停船 8 s 时 3 s 内交还 1 402 张 C2ME 票，留下 2 141 个要做到底的区块，收尾存盘时一次 29 s 停顿、420 s 超时。已改为同时至多 24 张在途，复测见下 |
| **6 船 200 三部分**，交还限流后 `g-c2me-pl6` | 都 200，撞停 0 | 20.0 (14.9) / 20.0 (10.8) | 12.5 / 27 / 79 · 15.0 / 23 / 159 | 162 s 正常结束；`light` 票峰值 305（限流前 2 141），已加载区块峰值 17 294，堆 2.64 GB；按住 C2ME 票 9.8 万次 |
| 单船 250 三部分，交还限流后 `g-c2me` | 235 / 234 | 20.0 (19.8) / 20.0 (19.6) | 7.1 / 17 / 79 · 6.4 / 13 / 121 | `light` 票峰值 83，已加载区块峰值 5 411 |

**游戏内检查（每轮一次，巡航中）**：对快船旁一个未加载的区块，“按位置”门开；正在 tick 一支箭时门关；正在 tick 一头猪时门开（`GATECHECK`，14 轮一致）。停船后把静止玩家传送 600 格到未加载处：快玩家数 0、门回答 +0、脚下区块按原版加载（`JUMP`，各轮一致）。

**逐条对照第 4 段**
| # | 判定 | 依据 |
|---|---|---|
| 4.1 | 过 | 三轮出航 235–236 m/s，撞停 0，TPS 20.0（最小 19.4–19.8），MSPT 7.8–9.8，p95 16–22 |
| 4.2 | 过 | 三轮回程 234–236，撞停 0，TPS 20.0（最小 19.2–19.8）。注：第三部分之后出航不再生成地形，回程飞的也是没生成的地方；“已生成地形”改由 4.12 覆盖 |
| 4.3 | 过 | 三轮出航撞停 0，稠密分段 141 / 130 / 109，TPS 20.0–20.1 |
| 4.4 | 过 | 100、400 出航撞停 0，TPS 20.0 |
| 4.5 | 过 | 20 m/s：请求列数 0、门回答 0；MSPT 27.4 / 21.6 对 27.3 / 24.0（+0.4% / −10%） |
| 4.6 | 过 | 只关 `terrainAhead`：28 m/s、撞停 16（回到基线）；只关 `ridersDoNotWait`：回程出现整秒 0 tick、已加载区块 1.97 万 |
| 4.7 | 过（修后复测） | `f-endwait`：停稳后 41 s 才归 0（期限 `keepTicks` 10 s + 30 s = 40 s）。把“停下的船继续跟随”的时长从 600 tick 改成 560 后 `i-endwait`：停稳后 38.1 s 归 0。给出 2 450 列，VS 接手 17，其余收回 |
| 4.8 | 过 | `test_vspeed2_ahead.py` 17 过，含“中线一列”反例 |
| 4.9 / 4.13 | 过（各 1 轮终稿 + 早先 2 / 1 轮） | 6 船、8 船：每条全程 200（≥190）、撞停 0、TPS 均 20.0–20.5、MSPT 均 14.2–17.3 |
| 4.10 | 过 | 见第 5 段 |
| 4.11 | **部分（按字面未达）** | 出航段已加载区块 末 − 初 = −231（≤ 500 达标），该段 `light` 票峰值 12、巡航段 0；但全程峰值 93–115（三轮）> 100：出现在回程前段，是远端停船 8 s 时按原版补视野留下的。MSPT 7.8 / 8.4 对关掉第三部分的 17.9 / 22.8，达标 |
| 4.12 | 过 | 带内加载 2 219 块、因“已存盘”交还 828；带外不生成；TPS 20.0 |
| 4.14 | 过 | 新规则 TPS 20.0，旧规则 9.4 并崩溃；`test_ai_terrain_tickets.py` 29 过 |
| 4.15 | 过 | `JUMP` 行各轮一致 |
| 4.16 | 过（6 船复测见上表末行） | 单船：C2ME 票按住 2.13 万次，已加载区块峰值 5 710，TPS 20.0，对照 `c2me-off` 回程 TPS 9.3 |

**运行待验（用户整合包）**：全部。重点看第 7 段前四条。

## 7 风险与未知
- **弹体**：正在 tick 的是原版 `Projectile`（含 CBC 炮弹）或本模组 `radaraddon:chunkload_weapons` 标签里的武器时，门一律关，它们读未加载区块照原版同步加载。容器里没有 CBC，只做了“箭 / 猪”的门状态检查；“炮弹射向未加载区块里的山体，命中与关掉本卡一致”是运行待验。别的模组不继承 `Projectile` 的弹体不在其列。
- **我方 AI 的地面感知**：区块没加载时，`TacSense.ground` 与 `FighterAirPilot.columnTop` 改读“前方地形”为该列算出的地面（`VsPhysics.groundAhead`）。只有快船走廊里、且地面在船够得着的高度内的列才有值；别处仍是海平面。AI 的扇形探测点多数不在走廊里。骨架地形没有树和建筑。未在游戏里验证。
- **高速飞过没探索过的地方，客户端脚下没有区块。** 以前是“来不及”，现在是“不要”。原版客户端在脚下没区块时不 tick 本地玩家（`LocalPlayer.tick` 的 `hasChunkAt`）；VS 拖拽、座椅操纵是否受影响，容器里测不了（驱动每 tick 把玩家传送到船上）。如果实机出现“高速时操纵失灵 / 人物卡住”，先把 `noNewChunksSpeed` 调高或关 `noNewChunksWhileFast`，并告诉执行会话。
- **C2ME 版本**：读的是 Modrinth 上的 c2meF 0.2.0-alpha.12；用户整合包的 C2ME 若是别的移植版，票类型名里只要含 `no_tick` / `notick` 就走同一规则，但“票没挂上时它怎么等”没读过。
- **TAOV**：它给每架 AI 机放的假玩家若飞得够快，视野票同样被按住（期望如此）；TAOV 自己的 AI 若在没加载的区块上读地面高度，门开时读到的是空（比最低高度还低），避地逻辑会怎样没验证。
- “按位置”的门（快玩家 12 区块内、不低于 `riderSpeed` 的快船 14 区块内）对服务器线程上的所有调用者生效（弹体除外）：往那里未加载区块的写入会落空（`setBlock` 落在空区块上），按结构起点的查询（`/locate`）读到空。别的线程经主线程转办的请求在途时，按位置的回答暂停。
- 0.2–0.4 s 内同方向连续两次传送（连扔两颗末影珍珠、两次同向 `/tp`）会被判成快，最长 1.5 s。
- `ChunkDemand.region` 在服务器线程上 `Files.exists`，每个区域每 600 tick 至多一次。
- 30–100 m/s 之间仍是原版行为：视野扫过得比生成快时积压照旧（只是慢得多）。阈值 `noNewChunksSpeed` 可调。
- 别的票源没动：僚机、制导武器、航母、弹药租约、别的模组的区域票，高速时仍会留下“做到底”的区块。
- 停船后 2 s 才开始补视野；门在脚下区块到位前一直开（上限 30 s），这段时间玩家周围读到的是空气。
- `MixinDistanceManagerCensus` 在同一处计数：被按住的 C2ME 票会被普查多算成“新增”。
- 代理地形是骨架：真区块到之前，船可能穿过树冠 / 建筑 / 玩家改过的地形，或撞上已被挖掉的地面；真区块到达时若船体与新实心重叠，物理会把船顶开。
- 门开时世界对“快”的实体是空气：站在船上的生物可能在真区块到之前走出船外掉进未加载区块；快船附近的普通实体读未加载邻区块读到空气。
- VS 改版：依赖 `knownChunks` 字段名与“在 tick 才收”的规则；字段读不到会降级并在日志里说一次。原版改名：三处反射都试 SRG 名与官方名，找不到就关掉对应功能并记日志。
- 临时分段计入 VS 的体素区块数，可能触发本模组 `PhysicsVoxelGovernor` 的“高于基线”告警。
- 容器 4 核、软件渲染、客户端与服务端同进程；数字只在本容器内比较。多船测试里额外的“玩家”是进了玩家列表的 Forge 假玩家，不是真连接。
- 其他模组的生成器若在 `fillFromNoise` 里访问世界，会失败并记日志，那一列 10 s 后重试，船在那里仍会撞墙。

## 8 审查结论
（以下两段为审查会话原文，未改动；其后是执行者的处理。）

- 审查者：Claude Opus 5.5（get_session：configured_model / session_context.model / last_served_model 均为 `claude-opus-5-5`），会话 session_01AcTM7RQJmSKsdEGcvheXqH
- 审查对象：`feat/vspeed2-terrain-ahead`@`fc0faf06`（审查时 origin 上的 HEAD；之后的补测提交不在本次范围）
- **结论：修后合。** 由执行者修，修完复审一次。没有阻断项。合并前必须做完下面“合并前必做”各条。

### 1 交付物
- 分支已推送，origin HEAD = `fc0faf06`，与本地一致。
- 基线：`git merge-base HEAD origin/integrate-20261014` = `8ccb5761f`，与卡头一致；基线以来共 8 个提交、40 个文件，+3382/−8。
- 自检第 1 条写“提交号见卡尾‘提交’一行”，但卡里**没有这一行**（grep“提交”只命中第 90 行这条自检本身）。需要补上，属于文档缺项，不按打回处理。

### 2 逐条验收（证据取自卡第 6 段与我读过的代码）
| # | 判定 | 依据 |
|---|---|---|
| 4.1 | 部分 | `p3-250`：238 m/s，撞停 0，TPS 20.0（最小 19.7），MSPT 8.4 / p95 19.9，单轮数字达标；但“每格 3 轮”只跑了 1 轮 |
| 4.2 | 部分 | 回程 236 m/s，撞停 0；同样只有 1 轮 |
| 4.3 | 部分 | `p3-low`：撞停 0，稠密分段 109；1 轮 |
| 4.4 | 未做 | 100 / 400 m/s 待补测 |
| 4.5 | 未做 | 20 m/s 开 / 关对照待补测 |
| 4.6 | 部分 | 只有“全关 / 开一二部分 / 全开”三档；单独关 `terrainAhead`、单独关 `ridersDoNotWait` 的组没跑 |
| 4.7 | 未做 | 没有专门测；`p3-low` 收尾时“跟随的列”为 124，不是 0，也不知道离停船过了多久 |
| 4.8 | 完成 | 我实跑 `test_vspeed2_ahead.py`：17 过 0 失败；“只挂中线一列”的反例在 `VsAheadMathChecks.java:59-62` |
| 4.9 / 4.13 | 完成（单轮） | `p3-pl6`、`p3-pl6b`、`p3-pl8`：各船 200，撞停 0，TPS 均 ≥ 20.0，MSPT 均 13.9–17.4 |
| 4.10 | 完成 | 不新增票类型（ChunkDemand 交还的仍是原票）；不对船施力；不改存档 / 注册 / 协议；钉哈希 5 类未动（`test_crane_rig_lift.py` 43 过）；`VsTerrainAhead.complain` 打印堆栈，前 5 次记日志。`AiFarKeep` 里的 `catch (Throwable ignored)` 是原有代码 |
| 4.11 | **未达 / 报告不实** | 验收要求 `light` 票峰值 ≤ 100，`p3-250` 实际 138、`p3-low` 172，第 6 段却写“4.11 过”；“末 − 初 ≤ 500”也没有给出数字（只给了峰值 4 955） |
| 4.12 | 完成（单轮） | `p3-over-savedb`：交还 828，带内加载 2 219 块，新生成 0，TPS 均 20.0 |
| 4.14 | 完成 | `p3-ai6`：TPS 均 20.0；`test_ai_terrain_tickets.py` 27 过（见第 3 节） |
| 4.15 | 完成 | 快玩家数 0，门回答次数 +0 |
| 4.16 | 部分 | `c2me-pl6` 达标；单船 `c2me-on` 有每秒 16 块的泄漏，复测 `c2me-on2` 还没跑 |

### 3 反查测试（在审查容器里实际运行）
- `test_vspeed2_ahead.py`：**17 过 / 0 失败**
- `test_vspeed2_demand.py`：**22 过 / 0 失败**。跑的是真 `ChunkDemand` 加替身，不是 grep 源码；10 个变异全部被发现
- `test_ai_terrain_tickets.py`：浅克隆下 **26 过 / 1 失败**，失败项要读 `d80e5dcd`；`git fetch --unshallow` 之后 **27 过 / 0 失败**。另把 `AiFarKeep` 换回基线版本再跑，新增 VSPEED-2 断言中有 **3 条失败**（never saved / edge / TICKETS 保留），证明这些回归测试在旧代码上确实会失败。`--old` 仍按设计失败
- `test_crane_rig_lift.py`：43 过；`workspace.py check`：PASS。注意 `AGENTS_HANDOFF.md` 已到 10236/10240 字节
- 测试缺口：`RiderChunkGate` 与 `VsTerrainAhead` 的 give / ask / sweep 没有离线测试，只靠容器真游戏（单轮）。整模组没有编译，`VsPhysics.tooFastForChunks` 只读过，没编译过（卡上如实写了）
- 我没有跑容器真游戏（TK-017）。上面的运行数字都是执行者的，我只核对了逻辑和口径

### 4 发现的问题
1. **【中】“快”的判定对所有非玩家实体生效，炮弹会在未加载区块里穿地形。**
   - 场景：`RiderChunkGate.fast(Entity)`（`RiderChunkGate.java:214-219`）只看实体自己上一 tick 的位移，≥ 1.5 格/tick 就算快。箭、CBC 炮弹、钩锁弹、导弹几乎都满足。这类实体 tick 时，`MixinServerChunkCacheRiderNoWait` 对未加载区块：`create=true` 返回 `EmptyLevelChunk`，`create=false` 返回 null。
   - 错误结果：远程炮击时，弹道一 tick 的扫掠段穿过一个还没加载完的区块（RPL 或票异步还没到），以前会同步加载并撞上地形，现在读到空气，炮弹穿过山体或漏掉命中。第 3.2 节写了“其他实体”，但第 7 段风险里没有提到投射物。第 2 节第 3 条要解决的非玩家情形（被 VS 拖着的实体、票周围的实体）分别由“载具骑乘”和 HOT / NEAR 区域覆盖，本来不需要按投射物自己的速度开门。
   - 建议：非玩家只在“被带着”时算快（`getVehicle()` 快，或位于快船 HOT 区内），或者显式排除 `Projectile`、`chunkload_weapons` 标签以及 CBC / TAOV 弹体；再补一条容器用例：CBC 炮弹从视距外射向未加载区块里的山体，命中结果与关掉本卡时一致。
2. **【中】我方 AI 机 ≥ 100 m/s 飞过未存盘陆地时，地面感知读不到地形，物理却有代理地形。**
   - 场景：新规则下 `AiFarKeep` 不挂票，区块永远不会加载，`FighterAirPilot.columnTop`（`:3288-3299`）对 `getChunkNow==null` 一律按海平面算；而 `VsTerrainAhead` 已经把真实的山体骨架交给了物理。
   - 错误结果：AI 以为下面是海平面，按低空飞，撞上它看不见的山。以前地形票至少会把近处的块拉起来。第 7 段只提到 TAOV 的 AI，没有提我方 AI。
   - 建议：`columnTop` 在没有区块且 `tooFastForChunks` 为真时，退回生成器高度（`ChunkGenerator.getBaseHeight`，或复用 `VsAheadProxy` 的列结果缓存）；或者至少写进第 7 段并列为运行待验。
3. **【中】报告与验收口径不符。** 4.11 实测 138 / 172 > 100，卡上写“过”；“末 − 初”没有数字。请重测，或给出起步段扣除的依据，并如实改第 6 段的判定。验收文字不能改。
4. **【低】门在快船 14 区块、快玩家 12 区块范围内，对服务器线程上的所有调用者生效，不只对被带着的实体。**
   - 写操作会被静默丢弃（`setBlock` 落到 `EmptyLevelChunk`）。`/locate` 这类按结构起始点的查询会读到空。另外，原版对非主线程的 `getChunk` 会把调用转到主线程执行，这时会拿到 `EmptyLevelChunk` 而不是真区块（比如 LOD 类模组）。
   - 注意 HOT 用的阈值是 `onSpeed`=24 m/s，不是 `riderSpeed`。
   - 建议：至少写进第 7 段。也可以把 HOT / NEAR 只用于 `create=false` 或只读路径，或者把 HOT 的阈值提到 `riderSpeed`。
5. **【低】tick 内有磁盘 IO：** `ChunkDemand.region` 在服务器线程上调用 `Files.exists`。每个区域每 600 tick 最多一次，量很小，记录在案即可。
6. **【低】`ChunkDemand.now` 只在 `runAllUpdates` 正常 RETURN 时清空。** 中途抛异常时 `now` 会残留，之后在 `runAllUpdates` 之外（`updatePlayerTickets`）的回调可能被记到错误的世界。建议在 `begin` 时校验 manager，或者 `intercept` 优先用 `BY_TRACKER`。
7. **【低】文档：** `AGENTS_HANDOFF.md` 里 VSPEED-2 那一行仍写“三未做”，已经过时；卡尾缺“提交”一行；`test_ai_terrain_tickets.py` 需要完整历史（浅克隆下会失败 1 条），建议在测试头注明。

已核对、无问题的部分：
- 静态状态的清理：`VsTerrainAhead` 的 WORLDS 与线程池、`RiderChunkGate` 各表、`ChunkDemand` 的 BY_MANAGER / BY_TRACKER / VIEW_TYPES 都已覆盖，`LevelEvent.Unload` 与 `ServerStopped` 都有处理。
- 客户端 / 服务端：门只在服务器线程生效，单人游戏的客户端线程不受影响。
- 船坞坐标：只用世界 AABB，船坞坐标没有混入 HOT。
- 经济、存档、协议：都不涉及。
- 被按住的票：撤票时直接作废，交还时走原版 `onLevelChange`（`haveTicketFor` 复查），逻辑正确。
- VS 覆盖顺序：`LevelTickEvent` END 晚于 VS 的 `postTick`，真区块的 overwrite 后到，覆盖我们的分段，顺序正确。
- TK-016 不变量 16 满足；VS 物理只读、不施力。

### 5 试合并
- `git merge-tree --write-tree origin/integrate-20261014(7fbac5b7d) fc0faf06` → 树 `3d0ed9c5`，**无文字冲突**（integrate 比基线多 129 个提交）。
- 语义：integrate 动了 `VsPhysics`（GRP-1 的 `tetherController` / `isStaticNow` 改为 public）和 `MixinBigCannonNavalMunition`，与本卡不在同一函数，`AiFarKeep` 在 integrate 上没有变化。`DistanceManager.addTicket` / `removeTicket` 上已有 `MixinDistanceManagerCensus`（第 7 段已注明重复计数）。`ServerChunkCache` 上已有 FarMove / ShipYardGuard / ScanMark 三个 Mixin，钩的都不是 `getChunk`，没有冲突。合并后 mixins.json 共 41 项，配置注册与 `tooFastForChunks` 都在。GRP-1 的钩锁弹同样受问题 1 影响。
- 在合并树上重跑：`test_vspeed2_ahead` 17/17、`test_vspeed2_demand` 22/22、`test_ai_terrain_tickets` 27/27、`test_crane_rig_lift` 43/43，`workspace.py check` PASS。

### 6 合并前必做（执行者）
1. 问题 1：收窄非玩家“快”的判定，或排除投射物，并补容器用例。
2. 问题 3：4.11 如实判定或重测。
3. 补完 4.4、4.5、4.6（两组单独关）、4.7、4.16 复测，以及 4.1–4.3 的 3 轮。
4. 问题 2 修掉，或写入第 7 段并列为运行待验。
5. 补卡尾“提交”一行，更新交接里的“三未做”。

问题 4–6 可以随这次一起修，也可以记入第 7 段。修完后复审一次。

运行待验（用户整合包）：全部，见第 7 段，另加问题 1、问题 2 两项。

### 8.1 增量复核（`fc0faf06..5e9222bbc`，审查者 Claude Opus 5.5）
- 增量内容：只有 1 个提交。`RiderChunkGate` 的玩家测速改用新的顶层类 `world/RiderTrack`，判据是最近两段各 ≥ 0.2 s 的墙钟位移，两段都要 ≥ 0.8 × 阈值，且方向夹角 ≤ 60°；原来的 `SUSTAINED` 计数删掉了。新增 `test_vspeed2_rider.py`，另有 `realvs` 下的工具脚本。“交还原因”计数在 `fc0faf06` 里已经有了，这次没有改 `ChunkDemand`。
- 逻辑核对：
  - 来回跳的位置互相抵消，船速 20 m/s 时不算快。
  - 单次传送只落在其中一段，另一段接近 0，不算快（4.15 的语义保持）。
  - 追帧时 20 ms 以内的样本不记，32 个样本至少覆盖 0.64 s，两段 0.4 s 的回看窗口不会被挤掉。
  - 换维度时 `forget()` 会清空样本。`PLAYERS` 的清理和停服清理跟原来一样。
  - `viewers` / `open` / `fast` 都已改用新字段，没有遗漏的旧数组下标。
- 在审查容器里实跑（`5e9222bbc`）：
  - `test_vspeed2_rider` 16/0（真类，带变异）
  - `test_vspeed2_ahead` 17/0
  - `test_vspeed2_demand` 22/0
  - `test_ai_terrain_tickets` 27/0
- 试合并：`git merge-tree --write-tree origin/integrate-20261014 5e9222bbc` → 树 `4a0ada8a`，无文字冲突。
- 新增问题：
  8. **【低】阈值语义变了。** `faster(speed)` 实际按 0.8 × speed 判，所以 `riderSpeed=30` 时约 24 m/s 就开门，`noNewChunksSpeed=100` 时约 80 m/s 就开始按住视野票。配置注释写的是“至少这么快”，卡 3.3 写的是“连续 3 tick 达到”，两处都与代码不一致。建议去掉 0.8，或者在配置注释和卡 3.3 里如实写明，同时改掉 3.3 里“连续 3 tick”的旧说法。另外，进入“快”的延迟从约 150 ms 变成了约 400 ms 以上，起步段按原版给票的时间会更长，4.11 的 `light` 票峰值可能因此变高，复测时请留意。
  9. **【低】同方向连续两次传送会被判成快。** 例如 0.2–0.4 s 内连扔两颗末影珍珠、两次同向 `/tp`，玩家会被误判为快，最长 1.5 s。影响很小，记入第 7 段即可。
- 第 6 节“合并前必做”五条仍然有效。问题 1（非玩家投射物）和问题 2（AI 地面感知）这次都没有涉及。

### 8.2 执行者处理（11-18，针对上面两段）
| 审查条目 | 处理 | 位置 / 证据 |
|---|---|---|
| 问题 1（中）弹体在未加载区块穿地形 | 已修。非玩家只在“骑乘着快的东西”时算快，不再看自身位移；正在 tick 原版 `Projectile` 或 `radaraddon:chunkload_weapons` 标签里的实体时门一律关（按位置的也关） | `world/RiderChunkGate.java`：`fast` / `munition` / `enter` / `open`；容器 `GATECHECK` 14 轮一致。CBC 炮弹命中对比容器里做不了（没有 CBC），列为运行待验 |
| 问题 2（中）我方 AI 高速时看不到代理地形里的山 | 已修（尽力而为）。给物理的稠密分段顺手记下该列最高的非空气方块，`VsPhysics.groundAhead` 读它；`TacSense.ground` 与 `FighterAirPilot.columnTop` 在区块没加载时用它 | `vs2/VsTerrainAhead.groundKnown`、`VsAheadHeld.top`；`test_ai_terrain_tickets.py` 加 2 条源码约定（29 过）；局限写在第 7 段 |
| 问题 3（中）4.11 判定不实 | 已改：第 6 段按字面判“部分（未达）”，给出各段数字 | 第 6 段对照表 |
| 问题 4（低）按位置的门对所有调用者生效 | 部分修：快船“热区”阈值提到 `riderSpeed`；别的线程的请求在途时按位置不答；其余写进第 7 段 | `VsTerrainAhead.ask`、`RiderChunkGate.offThread`、`MixinServerChunkCacheRiderNoWait` |
| 问题 5（低）tick 内 `Files.exists` | 记入第 7 段 | — |
| 问题 6（低）`ChunkDemand.now` 残留 | 已修：`intercept` 先按跟踪器找世界 | `world/ChunkDemand.java` `intercept` |
| 问题 7（低）文档 | 已改：交接行、卡尾“提交”行；`test_ai_terrain_tickets.py` 需要完整历史（浅克隆少 1 条）记在这里 | — |
| 问题 8（低）0.8 倍阈值 | 保留 0.8（量出来的速度在真值上下摆），配置注释与卡 3.3 写明“约 0.8 倍起” | `vs2/VsAheadConfig.java` 两条注释 |
| 问题 9（低）连续两次同向传送 | 记入第 7 段 | — |
| 必做 3：补 4.4 / 4.5 / 4.6 / 4.7 / 4.16 与 4.1–4.3 三轮 | 都跑了，见第 6 段；4.7 临界未达（41 s 对 40 s）、4.11 按字面未达，如实写 | 第 6 段 |

审查之后另外改的两处（不在审查清单里，请复审时一并看）：
- 玩家测速改为 `world/RiderTrack`（8.1 已复核）。
- 别的模组的视野票交还时同时至多 24 张在途（`ChunkDemand.handBackView`）：带 C2ME 的六船在远端停船 8 s 时一次交还 1 402 张，留下 2 141 个要做到底的区块；限流后峰值 305。`test_vspeed2_demand.py` 加一个变异（23 过）。

整模组仍未编译（容器无 `libs/`）。对源码树做过一次 `javac -sourcepath src/main/java` 归因检查：缺库的类报错 936 处，本卡改动的文件（含 `FighterAirPilot`、`TacSense`、`AiFarKeep`、`VsPhysics`）0 处。

### 8.3 复审（审查者 Claude Opus 5.5，`628d0464f`；以下是执行者按其 06:40 消息做的摘要，原文在审查会话 session_01AcTM7RQJmSKsdEGcvheXqH）
- 结论：**修后合，没有代码阻断**；只剩验收口径与登记，处理完审查者核对一次即可合并。
- 8.2 各条全部认可（弹体、AI 地面“尽力而为”、4.11 如实、按位置的门、`now` 残留、0.8 倍保留并写明、交还限流）。
- 实跑（审查容器，分支头）：`test_vspeed2_rider` 16/0、`test_vspeed2_ahead` 17/0、`test_vspeed2_demand` 23/0、`test_ai_terrain_tickets` 29/0、`test_crane_rig_lift` 43/0、`workspace.py check` PASS；把 `ai/`、`vs2/` 退回 `5e9222bbc` 后新增的两条 AI 断言失败（它们是源码约定，不是行为测试）。没有跑容器真游戏。
- 验收：4.1–4.6、4.8、4.9 / 4.13、4.10、4.12、4.14–4.16 过；4.7 未达（41 s 对 40 s）；4.11 部分（全程 `light` 峰值 111 / 115 / 93）。验收文字与初审时逐字相同。
- 新发现（低）：a. `FighterAirPilot`、`TacSense` 两个共享文件没登记；b. `offThread` 计数是全局的，整合包里若有模组频繁从别的线程读区块，“按位置”的门可能长期关着，建议在 `/radar_vsahead` 里露出计数；c. `groundKnown` 只覆盖走廊列（已在第 7 段）。
- 试合并：对 `integrate-20261014@18766274` 无文字冲突，合并树上 5 个测试通过数相同。
- 合并前必做：① 4.7、4.11 修到达标，或在卡上申请改验收、由用户裁定（审查者意见：两项偏差来自测量粒度和场景设计，不是功能缺陷，可以接受）；② 补登记两个共享文件。

### 8.4 执行者处理（针对 8.3）
- 4.7：已修并复测达标（见第 6 段：38.1 s）。`VsTerrainAhead.LINGER_TICKS` 600 → 560。
- 共享文件：已补进第 5 段，已告知整合会话。
- 8.3 b：`/radar_vsahead` 首行加了“别的线程在途请求数 / 因此没按位置回答的次数”；容器 `i-endwait` 全程 0 / 0。
- **4.11 申请（待用户裁定）**：验收原文“`light` 票峰值 ≤ 100”没有限定时段。实测出航巡航段为 0、出航全段峰值 12；全程峰值 93–115 出现在远端停船 8 s 之后——那是玩家停在没生成的地方、原版按自己的节奏（同时 4 张玩家票，每张要周围 5×5 完整）补视野，本卡不该也没有去压它（压它等于拖慢正常停船后的地形加载）。申请把这一条读作“飞行段（速度 ≥ `noNewChunksSpeed` 期间）`light` 票峰值 ≤ 100”。不改第 4 段文字，裁定结果记在本段。
- **用户裁定（11-18，对话内选择）：“接受，合线”**——4.11 按“只看高速飞行段”读，合进整合线后由用户进游戏实测。

### 8.5 核对与合并
- 审查会话 06:50 的核对（`b0ee011fc`，Claude Opus 5.5）：8.3 摘要与其原文一致；验收文字未被删改；`LINGER_TICKS` 560 与在途计数认可；4.7 判过；共享文件登记认可；4.11 申请理由认可、由用户裁定；对 `integrate@820f48a6` 试合并无冲突，合并树上 5 个测试通过数相同；“审查侧已无合并前必做项”。用户已裁定接受（8.4）。
- 合并：`integrate-20261014@820f48a6e` 上 `--no-ff` 合入，无文字冲突；合并树上 `test_vspeed2_rider` 16、`test_vspeed2_ahead` 17、`test_vspeed2_demand` 23、`test_ai_terrain_tickets` 29、`test_crane_rig_lift` 43 全过，`workspace.py check` PASS，mixins 205 项无重复。未部署（Grok 4.6 从整合线部署）。

提交：分支 `feat/vspeed2-terrain-ahead`，头见 `git log`；代码最后一次改动是 `b0ee011fc`。
