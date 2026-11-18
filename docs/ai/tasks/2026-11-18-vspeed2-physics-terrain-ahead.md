# VSPEED-2 VS 高速船不限速：物理地形先于区块、被高速带着的实体不等区块

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：三部分都已写完并在容器验证，待独立审查与用户整合包实测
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
- `VsTerrainAhead`（服务端，`LevelTickEvent` END）：每 tick 对每条已加载、非静止、水平速度 ≥ `onSpeed` 的船算走廊；走廊里 VS 还不认识（读 VS 挂在 `ServerLevel` 上的 `knownChunks`；读不到时退回“已加载且在 tick”）且我们没给到船能到的高度的列，交线程池算，算好的在服务器线程用 `addTerrainUpdates` 递给 VS。按船轮流、近的优先、每 tick 上限 `columnsPerTick`。VS 接手的列记为“VS 的”；VS 放掉后船还要就重给。`keepTicks` 内没有船需要、VS 也没接手的列，发删除更新收回。刚快过的船（30 s 内）即使停住也保留它周围 5×5 列。
- 不加载、不生成任何区块，不挂票，不对船施力。

### 3.2 第二部分：被高速带着的实体不等区块（`world/RiderChunkGate` + 5 个织进原版的 Mixin）
- 判“快”：玩家按两次 tick 之间的位移 ÷ **墙钟**时间（≥ `riderSpeed`，之后保持 1.5 s）；其他实体按上一 tick 位移（之后保持 1.5 s）；骑乘者随载具。
- 门开的条件（只在服务器线程）：正在 tick / 移动一个“快”的实体（`ServerLevel.tickNonPassenger / tickPassenger`、`ServerPlayer.doTick`、`handleMovePlayer / handleMoveVehicle` 首尾成对），或被问的区块在某个“快”玩家 12 区块内、某条快船 14 区块内。
- 门开时 `ServerChunkCache.getChunk(x, z, status, create)`：区块已加载照常；没加载：`create=false` 立刻返回 null，`create=true` 返回一个 `EmptyLevelChunk`（空气，和客户端读没收到的区块一样），都不加载、不等。`Entity.setPosRaw` 里 Forge 那次加载同理跳过。
- 区块照旧由玩家视野的票异步加载，本部分不改任何票。

### 3.3 第三部分：快到做不完的视野，不再新生成（`world/ChunkDemand` + 2 个织进原版的 Mixin）
- 规则一句话：**高速时只加载盘上已有的，不生成新的；慢下来立刻按原版补。**
- “高速”：玩家按墙钟连续 3 tick 达到 `noNewChunksSpeed`（默认 100 m/s），之后保持 2 s；船按 VS 速度（`VsTerrainAhead.carries`）。
- 玩家视野：`MixinPlayerTicketTrackerNoNewWhileFast` 在原版 `DistanceManager$PlayerTicketTracker.onLevelChange(JIZZ)` 头部问 `ChunkDemand.intercept`。要给票时，若这个世界有高速玩家、没有任何不高速的玩家把这块放在自己视野里（按原版记的视野中心 `getLastSectionPos`，范围取跟踪器自己的 `viewDistance`），且“这块及其周围 4 格内不是全部已存盘完整”，就先不给、记下来；要撤票时，没给过的直接作废。每 2 tick 复查记下来的：理由没了（慢下来了 / 有慢玩家在看 / 查盘结果回来是完整的）就用原版自己的方法（反射调同一个 `onLevelChange`）交还，从此走原版节流、原版撤票。
- “已存盘完整”：原版存储线程的 `ChunkScanAccess.scanChunk` 只读区块 NBT 的 `Status` 字段（含未落盘的待写），每块查一次，“不是”600 tick 后可再查；区域文件不存在的直接算“不是”，不向存储线程发请求（否则每飞过一个区域留下一个空 `.mca`）。每 tick 至多 96 次、同时至多 512 次查询，查不过来的当“不是”。
- 别的模组自己的视野票（用户整合包有 C2ME：模拟距离以外的视野由它的 `c2me_no_tick_vd` 票加载，每块一张、同时若干张、离开视野就撤，留下的积压与原版票一样）：`MixinDistanceManagerDemandScope` 在 `DistanceManager.addTicket / removeTicket(long, Ticket)` 头部问 `ChunkDemand.interceptView`，票类型名含 `no_tick` / `notick`（与 `ChunkTicketCensus.playerDriven` 同一判据）的按同一规则先不挂、记下这张票；理由没了就由近到远、每 2 tick 至多 48 张用同一个 `addTicket` 挂回去。读过 c2meF 0.2.0-alpha.12 的字节码（`PlayerNoTickDistanceMap`）：票没挂上时没有 holder，它自己等区块的 future 立刻完成、并发名额立刻释放；它撤票时本来就没有票。
- 周围 4 格的理由：玩家票等级 31，要求 2 格内完整、3 格有地物、4 格有地形；4 格内都已完整，这张票就什么也不生成。
- 本模组 AI 机（`AiFarKeep.pulse / lead / terrain`）：`VsPhysics.tooFastForChunks(level, shipId)` 为真时，三种票都只挂在 `ChunkDemand.saved(…, 半径 + 2)` 为真的位置；没生成过的地方一张不挂，但 `TICKETS / DIM` 照记（`holdsChunksFor` 仍为真，驾驶员的视野票不会回来）。低于阈值与以前完全一样。
- 第二部分随之改两处：判“快”要连续 3 tick（一次长位移是传送 / 末影珍珠 / 指令，不是速度；飞行途中的传送不另判——试过按步长区分，服务器上玩家位置在“自己的移动包”和“带着它的东西”之间来回跳，稳定 250 m/s 时每隔一两秒误判一次，门一关积压又回来，已撤）；玩家停下后门一直开到脚下区块加载完（上限 30 s），不再是固定 1.5 s——否则停在没生成的地方时，玩家自己的下一 tick 就排在所有待生成区块后面等。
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
- [ ] 已推送，提交号：
- [ ] 整模组编译：容器无 `libs/`，不能；测试模组编入全部新类与 5 个 Mixin，编译通过并在真游戏里跑过
- [ ] 回归测试在旧代码上失败：新类，旧代码没有；测试内带“中线一列”反例
- [ ] 新增静态状态在停服 / 换存档时清理（`VsTerrainAhead.WORLDS`、线程池、`RiderChunkGate` 各表）
- [ ] 与整合线冲突文件

## 6 结果（容器，4 核，每格 1 轮；3 轮待补）
| 场景 | 有效速度 出航 / 回程 m/s | 撞停 | TPS 均 / 最小 | MSPT 均 / p95 / 最大 |
|---|---|---|---|---|
| 单船 250 无改动 `base250` | 28.1 / 67.8 | 16 / 3 | 20.0 / 19.5 · 20.0 / 18.3 | 21 / 29 / 87 · 29 / 37 / 122 |
| 单船 250 y=200 真源码 `real7-250` | **222.9 / 224.3** | **0 / 0** | 20.0 / 18.6 · 20.0 / 19.2 | 15.7 / 22.0 / 110 · 21.2 / 24.5 / 73 |
| 单船 250 y=181 真源码 `real6-low`（出航） | 224.9 | 0 | 20.0 / 17.2 | 17.8 / 24.5 / 166 |
| 6 船 200 y=260 无改动 `base6h` | 各船 0–50，多数停住 | 多 | 20 | 20–60 |
| 6 船 200 y=260 真源码 `real11-6x200h` | 六条都到 116–200 | 起步数次 | 掉到 2.5 | 堆溢出，中止 |
- 每列耗时约 1.9 ms（高空路径）；`real6-low` 用到 39 个稠密分段。`real6-low` 回程有 1 次撞停（当时还没有“撞停时列状态”的记录，原因未查）。
- 六船一行：区块读不再等（追踪无记录），船都飞得起来；服务器被测速驱动自己的 5 片 VD=10 区域票压垮（2.5）。不代表真实票源，第三部分先换负载源再测。
- 未做：4.4–4.7 的对照组、3 轮、第三部分、已生成区块读盘。
- 运行待验（用户整合包）：全部。

## 7 风险与未知
- 代理地形是骨架：真区块到之前，船可能穿过树冠 / 建筑 / 玩家改过的地形，或撞上已被挖掉的地面；真区块到达时若船体与新实心重叠，物理会把船顶开。
- 门开时世界对“快”的实体是空气：站在船上的生物可能在真区块到之前走出船外掉进未加载区块；快船附近的普通实体读未加载邻区块读到空气。
- VS 改版：依赖 `knownChunks` 字段名与“在 tick 才收”的规则；字段读不到会降级并在日志里说一次。
- 临时分段计入 VS 的体素区块数，可能触发本模组 `PhysicsVoxelGovernor` 的“高于基线”告警。
- 容器 4 核、软件渲染、客户端与服务端同进程；数字只在本容器内比较。
- 其他模组的生成器若在 `fillFromNoise` 里访问世界，会失败并记日志，那一列 10 s 后重试，船在那里仍会撞墙。

## 8 审查结论
