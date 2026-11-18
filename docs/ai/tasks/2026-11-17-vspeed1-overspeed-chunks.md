# VSPEED-1 VS 船 / 实体超速（≥100 m/s）区块负担 → 服务器 TPS 与物理 TPS 同降

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**停止（用户 11-18：“停止，全部交给 VSPEED-2”），不合线。** 代码已写完、过审卡 8.1/8.2 与审代码 8.3/8.4（代码侧无遗留）；容器验收（第 4 段每格 3 轮）跑到一半停止，已有数据见 6.4 与 `tools/ai/vspeed/RESULTS-20261118.md`。交接给 AIRC 会话 session_01AcTM7RwTmU4xiUJQxVQZV1 的 VSPEED-2（`feat/vspeed2-terrain-ahead`）
- 来源：紧急 bug（用户原话：“vs物理引擎最大阻碍 vs实体超速（100m/s以上）导致的区块加载负担 最终导致的服务器tps降低和物理tps同步降低”）；整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 派发；用户 11-17 追加：“测试的时候需要看 fable 写的模拟游戏环境测试”（= TK-017）、“同时也能使用 spark 报告的 对自己的要求和目标高点 要进行压力测试”、“主要是速度越快越卡 很多玩家会把速度开到250m/s”；11-18 用户定（M4）：**默认关闭**（`enabled=false`，服主在配置里手动打开，默认行为与现在相同）；起始速度 `onSpeed`“先等等”（暂用 40，**待用户定**，非定论）
- 执行：Claude Opus 5.5 / xhigh，会话 session_01AcTM7RVBxW5FLRcGUUaFkN；允许替代：无
- 准入：能推送 GitHub；能在容器里按 TK-017 跑真 Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j + spark
- 审查：Claude Opus 5.5 / 最高，由执行会话用 create_session 开的独立审查子会话（不用 Fable，额度已尽）；审卡、审代码各一次
- 基线：`integrate-20261014@b76003c7`｜分支名：`perf/vs-overspeed`（只推这个分支，不推 integrate、不开 PR、不动 main）
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署
- 相关技术卡：TK-017（容器真游戏，本卡的测试方法）、TK-015（远射只测已加载、异步租约不同步加载）、TK-016 不变量 16（钉哈希的 5 个物理侧类）；经验：perf4-sync-chunk-loads、ai-terrain-tickets、walker-sprint、airc-real-vs-run、server-perf-patches
- owner / 文件范围：`vs2/Overspeed*`、`vs2/VsOverspeedInducer`、`tools/ai/vspeed/*`、`tools/ai/test_vspeed_overspeed.py`；共享只追加见 3.3b（交接文件合并 integrate 后已在预算边上，本卡条目移到这里，待整合会话归档后再登记）
- 不许碰：`vs2/CraneLoadRegistry`、`CraneLoadLink`、`CraneLoadStep`、`VsCraneLoadInducer`、`VsDeckInducer`（钉哈希）；Registry ID、NBT、SavedData；玩家船尺寸上限；对 VS 施力只走 `VsPhysics`

## 1 目标与玩家可见结果
船（或带玩家 / AI 假玩家的实体）以 100–250 m/s 以上飞行时，服务端 MSPT 不因区块加载 / 生成而失控，VS 物理步频不随之下跌，高速船不会因地形未进物理而穿地。玩家可见：高速飞行时不再整服卡顿、船不再“慢动作”；若采用软限速，界面有明确提示（见第 3 段）。

## 2 已证事实（文件:行号 / 反编译出处）

### 2.1 谁在请求区块（VS 2.3.0-beta.10 反编译，CFR 0.152）
1. VS 不给世界地形挂票。`org.valkyrienskies.mod.common.world.ChunkManagement.tickChunkLoading` 只对船坞区块 `ServerChunkCache.updateChunkForced(pos, true/false)`（ChunkWatchTask / ChunkUnwatchTask）。
2. VS 的地形入物理：`mixin.server.world.MixinServerLevel.postTick`（`ServerLevel.tick` TAIL，主线程）每 tick 遍历 `ChunkMap.getChunks()` 全部 holder，凡 **`getTickingChunkFuture()`（SRG `m_140026_`）已完成（票等级 ≤ 32，即区块在 tick，不只是 FULL）** 且 `DistanceManager.tickets` 有键者，若首次见到，对 24 个 section 逐个 `toDenseVoxelUpdate`（非空 section 4096 体素）或空更新，`addTerrainUpdates` 交物理。范围是**所有带票区块**，不限船附近。离开票表 100 tick 后发删除更新。本模组已有 `vs2/VsDenseTerrainFast`（server-perf-patches）加速逐体素查表。
3. 因此高速时拉区块的是：骑船玩家的视距票（`ChunkMap.move` → PLAYER 票，视距 VD）；TAOV `AiBoundFakePlayer`（假玩家同样走 `ServerChunkCache.move`，`mixin/vs/MixinServerChunkCacheFarMove` 注释已证实会生成区块）；本模组的 `ai/AiFarKeep`（前导 + 地形票）、`WeaponFlightChunkSupport`/`WeaponFlightTrack`、`MissileChaseChunkSupport`、`munition/terrain/AmmoChunkLeases`、`wingman/*Tickets`、`carrier/*`。占比待基线（第 6 段）。
4. 估算：视距 VD 时，玩家每跨一个区块要新 FULL `2·VD+1` 个区块；VD=10 时 100 m/s ≈ 131 块/s、250 m/s ≈ 328 块/s。

### 2.2 物理线程为什么跟着降（VS core 反编译，混淆类名）
1. `VSCoreConfig$Server$PhysicsThreadSettings`：`synchronizePhysics` 默认 false；`physicsTicksPerGameTick = 3`；`terrainBakingThreads = 核数 − 4`，经 `Aq$a.a` 夹到 `[1, max(1, 核数−2)]`（4–5 核机器只有 1 条烘焙线程）。
2. 物理循环 `shadow/Ap.run`：同步模式下每个游戏 tick 只放行 3 步（`while g >= n await`）→ 物理步频 = 3 × 服务器 TPS；非同步（默认）按自身时钟跑，`Ap.h()` = 近 5 s 步数 / 5（即 VS 报的 phys TPS）。
3. 物理步 `shadow/Aq.a(Vector3dc, double, boolean)`（= tickPhysics）开头排空游戏帧队列 `c`（每帧含地形更新，`b(Aj)` 为每个更新建队列项并向烘焙池提交任务）；烘好的块在 `future.isDone()` 时才 `insertChunkReturnOld`，不阻塞。
4. 待实测判定的两条路径：(a) CPU 争用（世界生成 worker、烘焙线程、主线程、客户端区块网格把核占满）；(b) 每个物理步要处理 / 插入 / 删除的地形更新过多。另一隐患：烘焙积压时高速船前方地形尚未进物理 → 可能穿地。

### 2.3 实测：高速船被“未加载 = 实心”的墙挡住（容器真 VS，`tools/ai/vspeed/realvs`）
1. Krunch 原生库 `libKrunchJni64.so` 含 `getUnloadedLodSolidBlockState()`：物理里**没进来的地形区块按实心方块处理**（防掉出世界），所以不会穿地，而是撞墙。
2. 冒烟 `smoke-ship250`：目标 250 m/s 的 5×3×3 铁船在 x = 300.6、317.6、336.1、350.2、381.3、397.3、430.3…… 处一再被清速（驱动逐物理步记录 `drop 250 → 0`），船头正好压在区块边界 x = 304、320、352、384、400、432 上。服务器此时 MSPT 13–24、TPS 20，**不是服务器卡**，是物理前方没有地形。
3. 基线 `b1-ship250`（40 s 出航 / 40 s 回程）：出航有效速度 **21.0 m/s**、撞墙 168 次；回程 43.5 m/s、195 次；前方已进 VS 的连续区块平均 0.8 / 0.9 个，最小 0；物理步频 59/s 不降；MSPT 22.4 / 19.8（p95 30 / 37）。
4. spark（OUT 段 20 s，`--thread *`）：`Worker-Main` ×3 累计 23.6 s CPU，97% 在 `ChunkStatus` 生成（噪声、含水层）；VS 烘焙线程（`Ax$a$b.call` → Krunch）1.2 s；服务端线程 5.6 s（28%），其中 `LevelChunk.m_62812_`（新块转 FULL 的后处理）在回程段 28%、`ChunkSerializer.write`（卸载存盘）8%、VS `postTick` 约 8%；物理线程大半在空转等时钟。
5. 原版玩家视距票被节流（反编译 Forge 47.2.0 打过补丁的官方名 jar）：`DistanceManager` 构造 `new ChunkTaskPriorityQueueSorter(..., 4)`；`DistanceManager$PlayerTicketTracker.onLevelChange` 经 `ticketThrottlerInput` 才 `addTicket(PLAYER)`；`ChunkTaskPriorityQueue.pop()` 在 `acquired.size() >= maxTasks(4)` 时不放行，区块到 FULL 后才经 `ticketsToRelease` 释放。即**整个维度同时最多 4 个玩家区块在途**，与核数无关；吞吐 = 4 / 单块到 FULL 的延迟。实测飞行中玩家票从 441 张掉到 34–257 张，`new` 只有 11–14 块/s，而生成线程并未吃满。区域票（`addRegionTicket`）不经这个节流。
6. 用户整合包有 C2ME notickvd（经验 chunk-ticket-census）。c2meF 0.2.0+alpha.12 反编译：`PlayerNoTickDistanceMap` 用 `c2me_no_tick_vd` 票、逐块挂（每块都进票表 → VS 全部转成物理地形），并发上限 `noTickViewDistance.maxConcurrentChunkLoads` = `GLOBAL_EXECUTOR_PARALLELISM + 1`（随核数）。多核服务器上生成吞吐更高，主线程每块的 FULL 后处理、读盘、VS 体素转换随之增加 → 这是“服务器 TPS 降”的候选路径，待 C2ME 对照组证实（6.2）。

### 2.4 相关不变量与无效试法（抄自经验 / 技术卡）
- PERF-4：`hasChunk/hasChunkAt/isLoaded` 只看票等级，挡不住同步加载；服务端主线程读块走 `getChunkNow`（`world/LoadedBlocks`）。UNKNOWN 票里混着普通读，只看“未 FULL”那列。
- ai-terrain-tickets：VS 只给票表里有键的区块装物理地形，区域票只把中心一块放进票表；新块转 FULL 时的流体后处理占 22%，**地形票不能再往前多生成区块**；放弃过 3 s / 1.5 km 走廊（多生成大量区块）。
- walker-sprint：服务端姿态与物理线程姿态有时间差，速度 × 时差超过一格就读不到地面；离线复现不了，必须真 VS。
- TK-015：远射只测已加载船与地形、异步租约不同步加载。
- TK-017：容器“运行已验”须写明容器；对照实验一次只改一个量；判据先写后跑；单轮差异大至少 3 轮。
- 已查技术卡索引，无直接覆盖本问题的卡。

## 3 设计（r2：按 8.1 审卡意见改；参数依 6.3 原型，实现后按第 4 段在容器里复测）

### 3.0 方案取舍（依据第 2 段与 6.2 / 6.3 数据）
| 方案 | 结论 | 理由 |
|---|---|---|
| A 航迹走廊票（逐块半径 1、不经原版 4 块节流、**在途上限**） | **采用** | 船撞墙是因为前方区块没进物理；原版玩家票同时只放 4 块，区域票不受限。AI 机已有同类 `AiTerrainChunks`（≤256 m），有人驾驶的玩家船没有。 |
| E 就绪软限速（物理线程沿**当步速度方向**采样“已就绪列”快照，按 `sqrt(2·decel·room)` 限速） | **采用** | 撞“未加载 = 实心”墙是硬清速；tp 对照证明载体真按 250 m/s 走时原版 TPS 掉到 0.4–0.7。限速把两种坏结果都变成平滑上限。 |
| E 单独（不挂走廊票，靠玩家视距票） | 不单用 | 原型 q-gov（计时 bug 前）10.5 m/s；修好后的 E 单独见 6.3 m2（M2）。E 单独不多生成区块，但已生成地形也被原版 4 块节流压住（对照回程 98 m/s），达不到 4.2。 |
| Mixin 把原版节流的 4 调大 | 否决 | 作用于所有玩家和假玩家，生成并发与主线程 FULL 后处理一起放大（tp 对照：载体真高速时原版本身就崩）；用户整合包的 C2ME notickvd 已替换了视距加载（并发 = 核数 + 1），对它无效；不区分船的航迹。 |
| B 收紧本模组高速物体的票 | 本卡不做 | 容器场景里本模组的票不在场；交用户实机 `/radar_chunks` 普查后另卡。 |
| C 未就绪区块当空气 / 沿用上一帧 | **否决** | “未加载 = 实心”在 Krunch 原生库里，改成空气等于让船穿地掉出世界；本模组自己的查询已不等块（PERF-4）。 |
| D 同步改异步 | 不另做 | 带船模式下主线程无同步等块（`managedBlock` 全在 `waitUntilNextTick`）；tp 模式的 `Entity.setPosRaw → getChunk` 同步等块由 E 消除（船到不了未就绪区块，骑船玩家也到不了）。 |

### 3.1 范围（H3）
- 只管**有真玩家的船**：本维度 `PlayerList.getPlayers()` 里（不含 FakePlayer / TAOV 假玩家，它们不在 PlayerList）有玩家的包围盒与船世界包围盒（水平外扩 2 m、竖直外扩 3 m）相交。
- 跳过 AI 机：`AiFarKeep.holdsChunksFor(level, shipId)` 为真的船不挂票、不限速（只读调用，不改 AiFarKeep；两套是否合并另卡）。
- 无人船（玩家下船、被炸飞、被推着走）不介入：不挂票、不限速——否则半径 1 票让船所在区块一直 ticking，船一路飞一路生成世界。
- 静止 / `isStatic` / 不在本维度的船不介入。

### 3.2 新增类（全部顶层类，包 `com.yourname.radaraddon.vs2`）
- `OverspeedMath`（纯函数，无 MC 类型，离线可测）：
  - `long[] lane(minX, minZ, maxX, maxZ, vx, vz, laneSeconds, laneMaxAhead, max)`：船世界包围盒水平投影（外扩 `margin`=2 m）沿水平速度方向每 4 m 平移一次，覆盖到的**每一列**区块（原型 s-w0 反例：船侧贴区块边界、只挂中心列 → 侧列不进 VS，仍撞墙 509 次），长 `clamp(v·laneSeconds, 64, laneMaxAhead)`，近的在前，最多 `max`。
  - `double room(minX, minZ, maxX, maxZ, dx, dz, ready, need)`：同样的平移采样，返回包围盒（外扩 2 m）第一次压到“不在 `ready` 集合里”的列之前能走的距离（减一个采样步，保守）；**快照外一律算未就绪**（L6）。
  - `double allowed(room, decel)` = `sqrt(2·decel·max(0, room))`，`room ≤ 0` 时 0。
  - `int newTickets(perShip, inflight, globalLeft, mspt, msptSoft, msptHard)` = `min(perShip − inflight, globalLeft) · g`，`g = clamp((msptHard − mspt)/(msptHard − msptSoft), 0, 1)`（唯一一个写法，H2）。
- `OverspeedGuard`（服务端，`@Mod.EventBusSubscriber`；`ServerTickEvent` END；`LevelEvent.Unload`、`ServerStoppedEvent` 清理；`RegisterCommandsEvent` 注册命令）：
  - 状态表以（维度键, shipId）为键（M6）。
  - **滞回（H1）**：水平速度 ≥ `onSpeed` 进入“快船”；低于 `offSpeed`（15）持续 `offTicks`（60）才退出；退出时 `VsPhysics.clearSpeedLimit`，不再续票（旧票 40 tick 自然过期）。
  - **走廊票 + 在途上限（H2）**：类型 `radaraddon_vs_lane`（寿命 40 tick，重挂续期），每块一张**半径 1** 票（中心等级 32 = ticking，且每块都进票表，VS 才转成物理地形；半径 0 只到 FULL，VS 不收，见 6.3 p1）。走廊由近到远检查：已就绪的不挂；已挂本类票但还没 ticking 的计为“在途”；新票只在 `newTickets(...)` 允许时挂（每船在途 ≤ `inflightPerShip`=12，全局 ≤ `inflightGlobal`=2×worker 数，`worker = max(1, 核数−1)`），所以**只多生成船马上要到的那几块**，前面的就绪了才往远处延。每 5 tick 给本船走廊里的本类票续期。跳过船坞区块（`VS2ReflectionHelper.chunkRegionTouchesShipyard`，VS #1563）。MSPT 取最近 20 tick 的 `MinecraftServer.tickTimes` 均值，作为第二道闸。
    - 为什么不违反 ai-terrain-tickets（“地形票不能再往前多生成区块”）：那次放弃的是一次性挂满 3 s / 1.5 km 走廊；本设计同时在生成队列里的本类区块每船 ≤ 12、全局 ≤ 2×worker，且只沿船当前航向、由近到远延伸。验收 4.14 量化“玩家视距不被挤占”。
  - **就绪**：`ChunkMap.getVisibleChunkIfPresent(pos)`（反射，SRG `m_140327_`）的 `getTickingChunkFuture()` 已完成 且 `DistanceManager.tickets`（反射，SRG `f_140761_`，与 `ChunkTicketCensus` 同一字段）有该键——与 VS `postTick` 同一条件；同时成立已满 `bakeTicks`（10）。**整条走廊每 tick 都计时**（原型 q-gov 的 bug）。就绪集合按维度记首次就绪 tick，200 tick 未见则剪掉。
  - **发布（H4）**：每 tick 把“本船走廊 + 船周围 5×5 中已就绪的列”做成不可变 `long[]`（排序，二分查找）快照，连同发布时的船世界包围盒与船心（世界坐标），经 `VsPhysics.speedLimit(ship, snapshot)` 交给物理线程。
  - 提示：限速生效时，船上的真玩家每秒一条动作栏“前方地形加载中 · 限速 N m/s”（语言键，中英）。
  - 状态：`/radar_overspeed`（权限 2）列出各快船：速度、允许速度、就绪距离、本类票 / 在途、本秒新票、MSPT、限速步占比、撞墙数（L1：物理线程统计“沿速度方向单步降 > 20 m/s 且非本类施力”）。
- `VsOverspeedInducer`（物理线程，`ShipForcesInducer`，`setAttachment`，不存档——F4 已核）：
  - 每步：`pos = physShip.getTransform().getPositionInWorld()`（**世界坐标**，M5；不是船坞坐标）；把快照里的包围盒按 `pos − 发布时船心` 平移；沿**当步水平速度方向**用 `OverspeedMath.room` 采样，`need = v²/(2·decel) + 32`。
  - `allowed = OverspeedMath.allowed(room − margin, decel)`；`v_h > allowed + 0.5` 时沿 `−v_h` 方向施加 `m·a`：`a = min((v_h − allowed)/dt, decel + max(0, aOther))`，其中 `aOther` 是上一步扣掉本类施力后测得的沿向加速度（推进器），总和 ≤ `aMax`；`room ≤ 0`（已压到未就绪列）时上限直接 `aMax`。玩家感到的净减速度 ≤ `decel`（H4），推进器弱于 `aMax − decel` 时压得住。
  - **不靠 room 判过期（M1）**：传送后船在快照外 → 按“未就绪”刹车，服务端下一 tick 重发新快照（≤ 1 tick）。
  - **保底（8.3 C5）**：快照 10 s 墙钟没被续期（守护不再管这条船，或服务端 10 s 没跑完一个 tick）→ 撤限速并记日志；正常卡顿每完成一个 tick 都会续期。
  - **参照点（8.3 C1）**：快照带服务端 tick 变换的 `positionInWorld`（`VsPhysics.tickPositionInWorld`，即质心），物理线程用同一个点（`getPositionInWorld`）算位移；不用包围盒中心（不对称船体会有恒定偏差）。
  - **乘员（8.3 C2）**：按 `CampaignPlayerShip` 的顺序：脚下的船 → 骑乘链上座椅所在的船（座椅留在船坞）→ `VsPhysics.entityShip`（VS 骑乘）→ 包围盒外扩 `max(2, v·0.1)`；“有人”保持 40 tick（8.2 N1）。
  - `physShip.isStatic()` 跳过；速度 / 质量 / 步长用 `VsWheelInducer.kinematics / massOf / physicsDt`（只调用，不改那个类）；异常记一次日志后本步跳过（不吞成静默）；NaN 防护：任何非有限数本步不施力（TK-019：NaN 力会崩 VS 物理线程）。
- `OverspeedConfig`（`config/radaraddon-overspeed.toml`，COMMON）及默认值：**`enabled=false`（总开关，用户 11-18 选“默认关闭”，选项原文“代码装上但不生效…默认行为和现在一样”，未选“只开走廊票不限速”，故 A、E 都默认关）**、`lane=true`、`limit=true`（两个子开关只在 `enabled=true` 时生效；8.1 补记把 E 叫 `limit`，此处统一。是否单独让 A 默认开，交付报告里请用户确认）、`onSpeed=40`（**待用户定**）、`offSpeed=15`、`offTicks=60`、`laneSeconds=3.0`、`laneMaxAhead=1024`、`lanePerShipMax=320`、`inflightPerShip=12`、`inflightGlobal=0`（0 = 2×worker）、`msptSoft=40`、`msptHard=55`、`decel=50`、`aMax=80`、`margin=4`、`bakeTicks=10`、`notice=true`。
  - 参数依据：原型 A+E（decel 30、走廊 2 s）回程 144 m/s，因为 `sqrt(2·30·500 m) = 173`；250 m/s 需要 `v²/(2·decel)` = 625 m 就绪距离（decel 50），走廊 3 s = 750 m。是否达到 4.2 的 180 m/s 由 6.3 的 m3 原型先验（M3），未达标则在第 4 段追加申请。

### 3.3 线程与数据流
服务端线程（tick 末）：选船 → 走廊 → 挂票（在途上限）→ 判就绪 → 发布不可变快照 → `VsOverspeedInducer` 的 volatile 引用 → VS 物理线程每步读快照、沿当步速度采样、限速。**业务入口只走 `VsPhysics.speedLimit / clearSpeedLimit`；inducer 和 `VsFloodInducer` 一样在物理线程直接对 `PhysShip` 施力**（M5）。`OverspeedGuard` 不 import VS 类、不调 `VSCompat`。不加 Mixin，不改 VS。
- 删船：`VsPhysics.onShipDeleting` 监听（静态初始化里只注册一次，M6）里摘状态。
- 换存档 / 停服：`LevelEvent.Unload` 清该维度表，`ServerStoppedEvent` 清全部（M6）。

### 3.3b 共享文件
- `vs2/VsPhysics.java`：只追加 `speedLimit` / `clearSpeedLimit` 两个静态方法（与 GRP-1 `tetherController`、CREW 删船监听同文件不同函数；交付前对最新 `origin/integrate-20261014` 跑 `merge-tree`，L5）。
- `RadarAddonMod.java`：只追加 1 处 `registerConfig`（与 AIRC 配置同写法）。
- `assets/radaraddon/lang/zh_cn.json`、`en_us.json`：只追加键。
- `ai/AiFarKeep.java`：只读调用 `holdsChunksFor`，不改。
- 其余全是新文件。

### 3.4 存档 / 网络 / 注册
不改存档、NBT、SavedData、注册 ID、网络协议（提示用原版动作栏消息）。新增 1 个票类型、1 个配置文件、1 条命令、语言键。

### 3.5 明确不做
默认全部关闭（`enabled=false`）；不改原版 / C2ME 的玩家视距加载；不改 VS / Krunch；不改钉哈希的 5 个物理类；不提高船尺寸上限；不加预生成命令（写进经验，推荐服务器用预生成）；不管 AI 机与无人船（3.1）。

## 4 验收（不许删改；要改先在卡上申请）
容器场景同 6.1（真 Forge 47.2.0 + VS 2.3.0-beta.10 + Create + spark，seed 12345，VD 10，5×3×3 铁船，测试推进最大 30 m/s²），出航 120 s，回程回到起点；**测试模组编入本卡真源码**（`build.sh FIX=...`），不用驱动里的原型。每格 3 轮，取 3 轮均值，同时列每轮。撞墙 = 物理步间沿航向速度降 > 20 m/s 且非指令。对照 = 同驱动、`overspeed.enabled=false`。

| # | 场景 | 期望（改后） | 对照（改前，`r-ship250-base` 1 轮，3 轮重采后以重采为准） |
|---|---|---|---|
| 4.1 | ship 250，出航（新地形） | 撞墙 ≤ 5 次 / 段；有效速度 ≥ 对照；TPS 均 ≥ 19.5、最小 ≥ 17；MSPT 均 ≤ 30、p95 ≤ 45 | 773 次；33.4 m/s；20.0 / 18.8；16.2 / 21.9 |
| 4.2 | ship 250，回程（已生成） | 撞墙 ≤ 5；有效速度 **≥ 180 m/s**；TPS / MSPT 同 4.1 | 180 次；98.0 m/s；20.0 / 18.9；22.2 / 28.2 |
| 4.3 | ship 250，两段 | 物理步 / s 均 ≥ 57、最小 ≥ 50；最长步间隔 ≤ 150 ms | 59.8 / 56；68–76 ms |
| 4.4 | ship 400，两段 | 撞墙 ≤ 5 / 段；TPS 最小 ≥ 17；回程有效速度 ≥ 对照 | 新跑 3 轮 |
| 4.5 | ship 100，两段 | 撞墙 ≤ 5 / 段；回程有效速度 ≥ 90 m/s | 新跑 3 轮 |
| 4.6 | C2ME（c2meF 0.2.0+alpha.12，`maxConcurrentChunkLoads=10`）ship 250 | 同 4.1–4.3；回程 ≥ 150 m/s | 新跑 3 轮 |
| 4.7 | 压力：3 条船 250 m/s 各走各的方向（`extra=2`，额外两条也是船、也走本卡逻辑） | 每船每段撞墙 ≤ 5；TPS 最小 ≥ 15；MSPT p95 ≤ 60 | 新跑 3 轮 |
| 4.8 | 低速不变：ship 30 m/s | `radaraddon_vs_lane` 票 = 0、限速步 = 0；MSPT 均值与对照差 ≤ 15% | 新跑 3 轮 |
| 4.9 | 停船清理 | 船速降到 0 后 3 s 内 `radaraddon_vs_lane` 票 = 0；`/radar_overspeed` 显示无快船 | — |
| 4.10 | 玩家提示 | 限速时骑船玩家收到动作栏提示（服务端日志计数 + 截图一张） | — |
| 4.11 | 离线 `tools/ai/test_vspeed_overspeed.py` | `OverspeedMath`：走廊覆盖船体横向压到的每列（含贴区块边界的反例 = 原型 s-w0）；半径 1；就绪距离保守（不越过第一个未就绪块）；允许速度随距离单调、`room ≤ 0` 时为 0；MSPT ≥ msptSoft+20 时预算 0；源码契约：不新增 Mixin、不碰钉哈希 5 类、施力只经 `VsPhysics`、票类型有寿命。**在基线提交上运行必须失败**（交付时贴输出）。 | — |
| 4.12 | 约束 | `git diff` 不含 Registry / NBT / SavedData / 网络协议改动；无吞异常、无屏蔽日志 | — |


**追加（r2，按 8.1；前面各行不改）**

| # | 场景 | 期望（改后，`enabled=true`） | 对照 |
|---|---|---|---|
| 4.7b | 4.7 改判（H3）：额外两条船无人驾驶，按 3.1 不介入 | 有玩家的船每段撞墙 ≤ 5；额外两条船本类票 = 0、限速步 = 0；TPS 最小 ≥ 15、MSPT p95 ≤ 60 | 新跑 3 轮 |
| 4.13 | 滞回（H1）：ship 45 m/s 新地形 120 s | 撞墙 ≤ 5；快船进入 / 退出切换 ≤ 2 次；4.8 同时列改前 / 改后撞墙数 | 新跑 3 轮 |
| 4.14 | 视距不被挤占（H2）：ship 250 出航 | 玩家 VD 内 FULL 区块数均值 ≥ 对照的 95%；本类在途峰值 ≤ `inflightPerShip` | 对照 3 轮 |
| 4.15 | 无人船（H3）：250 m/s 120 s，玩家不在船上 | 本类票 = 0、限速步 = 0 | — |
| 4.16 | AI 船（H3）：`holdsChunksFor` 为真的船（驱动替身返回真） | 本类票 = 0、限速步 = 0 | — |
| 4.17 | 绕圈（H4）：已生成地形上 250 m/s 绕半径 400 m 的圆 60 s | 撞墙 ≤ 5；物理线程测得最大净减速度 ≤ `decel` + 5 | — |
| 4.18 | 退出再进（M6）：单人退出存档再进 | `/radar_overspeed` 为空，无本类票、无限速 | — |
| 4.19 | 默认关闭（用户 11-18）：不写配置直接跑 ship 250 | 本类票 = 0、限速步 = 0、不发动作栏提示，数据与对照同形态 | 对照 |
| 4.23 | 只开 A（`enabled=true, lane=true, limit=false`，按 8.1 M4 补记）：ship 250 | 限速步 = 0、不发动作栏提示；撞墙数、回程速度照列（不设阈值） | 对照 |
| 4.24 | 说明：4.1–4.7、4.7b、4.10、4.13–4.18、4.20 都在 `enabled=true, lane=true, limit=true` 下跑 | — | — |
| 4.20 | 强推进器（L4，只记录）：推进 120 m/s² | 不出 NaN、物理线程不崩；记下撞墙数 | — |
| 4.21 | 4.11 补（L3 / L6 / M5）：离线测试带“只挂中心列”的反例实现，必须被覆盖断言抓到；快照外算未就绪；`OverspeedGuard` 不 import VS 类、不调 `VSCompat`；inducer 用 `getPositionInWorld` | — |
| 4.22 | spark（L2）：4.1 / 4.7b 交付时附服务端线程 VS `postTick`、`ChunkMap` 卸载存盘、本模组 `OverspeedGuard` 占比，与对照对比 | — |

报告分三栏：编译通过 / 运行已验（容器） / 运行待验（用户整合包：TAOV、CBC、ControlCraft 推进器、多人、专用服、真机核数）。

## 5 自检
- [ ] 已推送，提交号：

## 6 结果

### 6.1 基准场景（TK-017 容器）
驱动：`tools/ai/vspeed/realvs/`（`VSpeedTest` / `VSpeedShip` / `VSpeedVs` / `VSpeedClient`）。默认地形 seed 12345，服务端 VD = 模拟距离 = 10（客户端渲染距离 2，只为不让软件渲染吃 CPU）。每轮：出生点 12 s 稳定 → OUT：沿 +X 飞新地形 40 s → 悬停 8 s → BACK：沿 −X 飞回同一条已生成地形 40 s → 结束 18 s。每秒一行 `vspeed.log`；OUT、BACK 各一份 spark（`--thread *`）。
模式：`tp` 玩家按墙钟匀速移动（不装 VS 时 = 原版对照）；`ship` 5×3×3 铁块 VS 船由测试自有施力器保持速度，玩家每 tick 跟船。压力：`extra=K` 再加 K 个负载源（船 + 视距区域票），航向均分圆周。

### 6.2 基线（第 1 轮，每格 1 轮；`results/b1-*`，汇总 `summarize.py.txt`，出航 = 新地形 40 s，回程 = 回到起点为止）
| 场景 | 段 | 有效速度 m/s | 撞墙次数 | 前方进 VS 区块（均 / 最小） | TPS（均 / 最小） | MSPT 均 / p95 / 最大 | 新生成块/s | 物理步/s（均 / 最小） | 最长步间隔 ms |
|---|---|---|---|---|---|---|---|---|---|
| ship 100 | 出航 | 29.5 | 213 | 1.0 / 1 | 20.0 / 19.1 | 17.7 / 24.4 / 82 | 16.5 | 59.9 / 56 | 59 |
| ship 250 | 出航 | **21.0** | 168 | 0.8 / 0 | 20.0 / 18.5 | 22.4 / 30.0 / 129 | 11.2 | 59.0 / 55 | 61 |
| ship 250 | 回程 | 43.5 | 195 | 0.9 / 0 | 20.0 / 18.7 | 19.8 / 36.5 / 102 | 13.8 | 59.3 / 52 | 90 |
| ship 400 | 出航 | 32.1 | 247 | 0.6 / 0 | 20.0 / 18.9 | 17.0 / 21.6 / 83 | 17.9 | 59.4 / 56 | 62 |
| ship 400 | 回程（已生成） | 88.1 | 78 | 0.6 / 0 | 19.8 / 17.0 | 26.6 / 31.7 / 167 | 14.3 | 59.2 / 54 | 72 |
| ship 250 大船 15×5×9 | 出航 | 27.4 | 220 | 1.0 / 1 | 20.0 / 19.1 | 19.0 / 24.9 / 73 | 15.8 | 59.2 / 56 | 115 |
| ship 250 大船 | 回程（已生成） | 72.5 | 59 | 1.0 / 1 | 19.9 / 19.3 | 27.2 / 32.2 / 84 | 12.0 | 59.9 / 57 | 52 |
| ship 250 + 2 个视距区域票负载源 | 出航 | 1.0 | 13 | 1.1 / 1 | 20.0 / 18.7 | 26.8 / 37.6 / 174 | 16.1（待 FULL 714） | 58.8 / 54 | 136 |
| tp 100（玩家无船，墙钟匀速） | 出航 | 101.6 | — | — | **0.7 / 0.4** | **579 / 1084 / 1274** | 14.8 | — | — |
| tp 250 | 出航 | 按设定 | — | — | **0.7 / 0.3** | **455 / 699 / 850** | 4.6 | — | — |
| tp 250 不装 VS | 出航 | 按设定 | — | — | **0.4 / 0.2** | **1146 / 3043 / 3043** | 33.4 | — | — |
| tp 400 | 出航 | 按设定 | — | — | 0.5 / 0.3 | 668 / 1304 / 1306 | 16.5 | — | — |

读法：
1. 带船时服务器不卡（MSPT ≤ 27），**船被“未加载 = 实心”墙挡住**：目标 100 / 250 / 400 m/s，新地形上实际只有 21–32 m/s，每 40 s 撞墙 168–247 次；已生成地形上 43–88 m/s，仍撞墙。速度越高撞得越多、越狠（用户说的“越快越卡”）。
2. 载体真按设定速度走（tp），**原版自己就崩**：100–400 m/s 都掉到 TPS < 1，不装 VS 也一样。spark（tp 250）服务端线程：`ChunkMap.processUnloads → ChunkSerializer.write` 34%（卸载存盘在主线程）、`Entity.setPosRaw → ServerChunkCache.getChunk → managedBlock` 29%（Forge 补丁：实体进到未加载区块就同步加载）、`DistanceManager.runAllUpdates` 21%。
3. 物理步频在所有带船场景都是 59 / s 左右（最小 52），容器里**没有复现“物理 TPS 降”**；VS 的 phys TPS 读数 57–58。用户看到的“物理变慢”在容器里对应的是撞墙清速。用户实机是否另有物理线程降速，待用户 `spark --thread *`。
4. 其他负载源（AI 假玩家、大半径区域票）会挤占同一个生成队列：加 2 个视距区域票后船几乎不动（待 FULL 714 块）。

### 6.3 原型（测速驱动内，仅测试用；真模组代码在审卡后写）
- **无效试法 p1（半径 0 走廊票）**：`p1-ship250-lead2`：前方 FULL 区块从 1.8 块升到 18.5 块，但进 VS 的只有 1.6 块，有效速度 18.3 m/s、撞墙 162 次，**没有收益**。原因：VS 只收 `getTickingChunkFuture` 完成的区块（等级 ≤ 32），半径 0 区域票只到 33（FULL、不 tick）。本模组 `AiFarKeep` 的地形票用半径 1 正是这个原因。之后的原型都用半径 1。
- C2ME 默认并发（本机 `maxConcurrentChunkLoads` = 2）：`c1-ship250` 出航 28.1 m/s、撞墙 199 次、MSPT 16.4；`c1-tp250` TPS 0.5、MSPT 839。与原版同一形态。

- **A（半径 1 走廊票，2 s）`q-ship250-lead2`**：出航（新地形）有效速度 21.0 → **30.3 m/s**、撞墙 168 → **51**、前方进 VS 区块 0.8 → **16.7**、MSPT 22.4 → 16.7、TPS 20；回程（已生成，样本仅 4 s）**240.3 m/s**、撞墙 13、MSPT 32.0 / p95 37.2、TPS 20.2。新地形的上限是生成吞吐（本机约 12 块/s，250 m/s 的 3 块宽走廊需约 47 块/s）。
- **E（就绪软限速，bake 10 tick）`q-ship250-gov`**：撞墙 **0**，但出航只有 10.5 m/s。
- **A+E `q-ship250-lead2-gov` / `lead3-gov`**：撞墙 0，出航 10.5 / 10.3 m/s，不对：前方已有 19 块进 VS。原因是驱动原型只给“第一个未就绪块之前”的区块计时，就绪距离每 10 tick 才推进一块（原型 bug，非方案问题），已改为整条走廊每 tick 计时，重跑见下。

- **120 s 长段（每组 1 轮）**：`r-ship250-base` 出航 33.4 m/s、撞墙 773；回程 98.0 m/s、撞墙 180；MSPT 16.2 / 22.2。`r-ship250-lead2`（A，走廊 ±1 列）出航 39.0、撞墙 384；回程 **220.3**、撞墙 12；MSPT 14.8 / 26.8，TPS 20。`r-ship250-lead2-gov`（A+E，计时已修）出航 38.9、回程 144.1，**两段撞墙 0**，MSPT 14.3 / 25.1。回程 144 而不是 220 的原因：decel 30 × 走廊 500 m → 上限 173 m/s（3.1 据此把走廊加到 3 s、decel 50）。
- **无效试法 s-w0（只挂中心一列）**：`s-ship250-w0` / `-w0-gov` 出航 29.3 / 32.0，撞墙 539 / 509：测试船侧面贴在 z = −32 区块边界，碰撞摸到旁边那列（FULL 但不 tick、不进 VS）。走廊必须覆盖船体横向压到的每一列 + 余量。
- 新地形的速度上限是一笔硬账：VS 只收在 tick 的区块，在 tick 要求邻居 FULL，所以走廊每前进 16 m 至少新生成 3 列宽；本机约 15 块/s → 约 15 ÷ 5 × 16 ≈ 48 m/s（±1 列走廊实际生成 5 列），实测 39 m/s。生成更快的服务器上限按比例提高；预生成过的地形不受此限。

### 6.4 正式代码的容器结果（停止前已跑完的部分；单位同 6.2；对照 = 无本卡代码或本卡代码关闭）
| 场景 | 段 | 有效速度 m/s | 撞墙 | TPS 均 / 最小 | MSPT 均 / p95 | 物理步 / s |
|---|---|---|---|---|---|---|
| 对照 ship 250（ctl ×3 + off/fixoff ×2） | 出航 | 28.2–29.6 | 47–51 | 20.0 / 17.8–18.9 | 17.4–17.7 / 22.7–24.0 | 59.4–59.7 |
| 同上 | 回程 | 56.8–63.5 | 11–14 | 20.0 / 18.8–19.0 | 23.5–24.3 / 30.3–30.5 | 59.5–59.6 |
| 开启 ship 250（acc-250-1 fix3、acc-250-2 fix4、fix-smoke） | 出航 | 39.5 / 41.4 / 42.6 | **0 / 0 / 0** | 20.0 / 18.2–18.9 | 14.0–14.6 / 20.2–24.0 | 59.5–59.7 |
| 同上 | 回程 | 157.1 / 168.2 / 163.5 | **0 / 0 / 0** | 19.9–20.0 / 17.5–18.4 | 24.1–24.9 / 30.8–33.9 | 59.0–59.5 |
| 坐 VS 座椅（fix3-seated，C2） | 出航 / 回程 | 39.0 / 156.2 | 0 / 0 | 20.0 / 18.6 | 16.1 / 25.4 | 59.4 / 59.1 |
| 只开限速 E（fix-250-Eonly，M2） | 出航 / 回程 | 23.7 / 51.6 | 0 / 0 | 20.0 / 17.1 | 18.6 / 26.5 | — |
| 在途 24/24、bake 6（fix3-cap24-bake6） | 出航 / 回程 | 39.6 / 177.0 | 0 / 0 | 20.0 / 回程最小 14.3 | 13.6 / 24.9 | 59.6 / 59.2 |
| C2ME 并发 10 对照（ctl-c2me ×2） | 出航 / 回程 | 30.5–31.5 / 67.8–69.6 | 47–48 / 10–11 | 20.0 / 17.9–19.0 | 14.5–15.6 / 21.6–23.0 | 59–60 |

对照第 4 段（未跑完，不作结论）：4.1 撞墙 0 ✓、TPS / MSPT 在阈值内 ✓、有效速度 ≥ 对照 ✓；4.2 回程 157–168 m/s **未达 180**（M3 预期的风险，cap24/bake6 也只到 177 且出现 TPS 14.3）；4.3 物理步 ✓；4.14 玩家 VD 内 FULL 数开启后为对照的约 74%（出航 98–100 对 134）**未达 95%**，等速对照未跑完，不能区分是走廊挤占还是船更快；4.4–4.24 多数未跑。
跑数中发现并已修：全局在途上限没扣本船在途（19f54731）；驾驶员自己刹车时限速器仍按 decel 刹，净减速到 110 m/s²（4fa354c3）。

## 7 风险与未知
- 容器 4 核、软件渲染客户端与服务端同进程；绝对数字只在本容器内比较，改动前后同场景对照。
- TAOV AI 假玩家、Create / CBC 方块实体、ControlCraft 推进器在容器场景中不在场，占比待用户实机 spark 补证。TAOV 假玩家与真玩家共享原版“4 块在途”节流（同一维度），多架 AI 高速机可能挤占真玩家的视野加载——本卡不改，列为用户实机 `/radar_chunks` 普查项。
- 玩家推进器加速度 > `aMax` 时限速压不住，船仍会撞墙（比现在轻）；可调 `aMax`，不做无上限硬夹紧。
- 船转弯时走廊里已生成的区块可能白生成；预算按 MSPT 收紧，最坏情况是多生成一条走廊。
- VS 版本变化：本卡就绪判断照抄 VS 2.3 的“在 tick + 有票键”条件；VS 若改成更严条件会重新撞墙（容器测速驱动可复测）。
- “物理 TPS 降”容器未复现（所有场景物理步 ≈ 59/s）；若用户实机确有，需 `spark --thread *` 另查，本卡不声称解决。
- 限速是玩家可感知的行为变化（新地形上被限到生成速度）；有动作栏说明和配置开关；**默认关闭**（用户 11-18）。
- 范围只含有真玩家的船（3.1）：AI 机由 `AiFarKeep` 管；无人船不管（照旧撞墙）。
- `bakeTicks` 按 tick 计，VS 烘焙按墙钟（本机 1 条烘焙线程）；服务器很快、烘焙积压时可能判早——`/radar_overspeed` 的撞墙列用来在实机发现（L1）。

## 8 审查结论

### 8.1 审卡（Opus 5.5，审 a925046f）
**结论：修后合。** 方向（A 走廊票 + E 就绪软限速，否决 C）成立，关键事实我自己核过都对；但设计里有 4 条高、6 条中，要先改卡，再写代码。没有阻断项。改卡由执行者做，改完由本审查者在审代码前复核卡的改动（不另开一轮审卡）。第 4 段只许**追加**行，不许改已有行（下面 H1/H3/H4、M2/M3/M6 都是追加）。

**亲自核对的事实（`cfr-0.152` 反编译，jar 从卡里给的地址下载）**
- F1 VS 只收 ticking 区块：`MixinServerLevel.postTick`（`@Inject tick TAIL`）遍历 `callGetChunks()`，条件是 `chunkHolder.m_140026_().getNow(...).left().isPresent() && getTickets().containsKey(pos)`。mcp_config 1.20.1-20230612 `joined.tsrg`：`ahp.a() → m_140026_`；Mojang `server.txt`：`ChunkHolder.getTickingChunkFuture() → a`。所以 m_140026_ = getTickingChunkFuture。另外看到：离开票表后 `vs$chunksToUnload` 要满 100 tick 才发删除；`vs$knownChunks` 已有的区块不会重转。**成立。**
- F2 玩家票节流 4：原版 server-1.20.1（`DistanceManager → ahx`）构造里 `new aht(..., 4)`；`ChunkTaskPriorityQueue(ahs).pop()`：`if (acquired.size() >= maxTasks) return null`；`PlayerTicketTracker(ahx$c)` 经 `ticketThrottlerInput(l)` 挂票，区域票不经过它。**成立。**（我核的是原版 jar，没核 Forge 补丁版；Forge 47.2.0 没改这里，和卡里结论一致。）
- F3 Krunch：`libKrunchJni64.so` 里有字符串 `getUnloadedLodSolidBlockState() invalid lod`，函数存在。“未加载 = 实心”是语义推断，原生库只证明函数在；6.2/冒烟里“船头压在区块边界被清速”是佐证。**基本成立**，lesson ai-terrain-tickets 第 1 条“未证实”可以在交付时改成“容器实测佐证”。
- F4 `setAttachment` 不存档：VS core `ShipObjectServer.setAttachment` 只写内存里的 `attachedData`，`saveAttachment` 才写 `ShipData`。3.1 写“不存档”，**成立**。

**问题（场景 → 错误结果 → 建议修法 → 严重度）**

- **H1 onSpeed 门槛正好落在新地形的限速平衡点上，会来回切换。**
  - 场景：新地形里 E 把船压到生成速度。6.3 实测 39 m/s，硬账算出约 48 m/s，都在 `onSpeed=40` 附近。
  - 错误结果：速度掉到 40 以下 → 不挂票、不限速 → 走廊票 40 tick 后过期，前方又退回原版 4 块节流 → 撞墙（6.2 的 ship 100 实际只有 29.5 m/s，撞 213 次）→ 推进器再加速到 40 以上 → 又挂票。限速时有时无，动作栏提示也会闪。
  - 修法：加滞回。比如 ≥ `onSpeed` 才开启；低于 `offSpeed`（建议 15）且持续 3 s 才关闭；或者“最近 N 秒限过速”也算快船。
  - 验收：第 4 段追加一行，“ship 45 m/s 新地形 120 s：撞墙 ≤ 5，限速开关切换次数 ≤ 2”。4.8（30 m/s）同时列出改前、改后的撞墙次数。
  - 严重度：**高**。

- **H2 预算按“每 tick 新票数 + MSPT 均值”收紧，挡不住在途积压。**
  - 场景：新地形 250 m/s，3 s 走廊约 47 段 × 3 列，每船最多 320 张；`ticketsPerTick=96`（≈1900 张/s），而本机生成只有 12–15 块/s。`getAverageTickTime()` 是 100 tick 的均值，滞后 5 s。
  - 错误结果：MSPT 涨起来之前，预算从来不起作用。几百张票都在生成队列里排着，和玩家视距票、TAOV 假玩家抢 worker（6.2 加两个区域票后，待 FULL 714 块，船几乎不动，就是这个形态）。转弯后整条旧走廊白生成，主线程的 FULL 后处理照样要做。这也正是 ai-terrain-tickets 明令的“地形票不能再往前多生成区块”。卡里引了这条，却没说本设计怎么守住它。
  - 修法：改成**在途上限**。在途 = 有本类票但还没 ticking 的走廊块，每船 ≤ 8–16、全局 ≤ 2×worker 数（可配）；近的先挂，前面的就绪了才往远处延。MSPT 只当第二道闸。卡 3.1 要写明这样做为什么不违反 ai-terrain-tickets：只多生成“船马上要到的”那几块。
  - 文字矛盾：3.1 写 `(45 − mspt)/20`，`OverspeedConfig` 写 `(msptSoft+20−mspt)/20`（即 60），4.11 写“≥ msptSoft+20 为 0”。统一成一个。
  - 验收追加：“玩家视距不受挤占：出航期间玩家周围 VD 内 FULL 区块数均值 ≥ 对照的 95%”。
  - 严重度：**高**。

- **H3 适用范围没定：AI 机、无人船都会被挂票、被限速。**
  - 场景一：`VsPhysics.allShips` 包括 TAOV/本模组 AI 机。AiFarKeep 已经给它们挂 `radaraddon_ai_air_terrain`（≤256 m，只给已拉起的块挂键）。
  - 场景二：无人船（玩家下船后它还在滑、被炸飞、被推进器推着走）。
  - 错误结果（AI 机）：AI 战斗机在新地形被限到约 40 m/s，AI 行为整个变了；同一块挂两套票，走廊加长到 1024 m，生成量成倍增加。
  - 错误结果（无人船）：radius-1 票让船所在区块一直 ticking，船不会再因为离开加载区被冻结，一路飞一路生成世界，没有上限。
  - 修法：
    - 本卡只管“船世界包围盒内（或驾驶位上）有真玩家”的船。
    - AI 机跳过：AiFarKeep 暴露只读的 `holdsTerrain(shipId)`，或者不碰 AiFarKeep、直接查它的 `OURS`/`CLAIMED`。是否把两套统一，另开卡。
    - 第 7 段写明 AI 机不在范围内。
  - 验收追加：“无人船 250 m/s 120 s：`radaraddon_vs_lane` 票 = 0”；“AI 机（或 AiFarKeep 持有的船）：本卡票 = 0、限速步 = 0”。
  - 4.7 的 `extra=2` 要定成有玩家的船，或者改成这条规则下的预期。
  - 严重度：**高**。

- **H4 转弯和侧向运动没覆盖。**
  - 场景：`sEnd` 是沿服务器上一次发布的 `u` 算出的标量。船转弯，或者横向速度大时，物理线程算 `v·u` 很小，不会限速，但船正横着开进还没就绪的列。
  - 另一面：新方向的走廊没就绪，`room → 0`，按 `aMax=80` 急刹（8 g），玩家在 250 m/s 时一打舵就被猛刹。
  - 错误结果：转弯时撞墙；或者转弯时被急刹，体验很差。
  - 修法（二选一，卡里写死）：
    - a）服务端发布“已就绪列”的不可变快照（LongSet 加发布 tick）。物理线程每步沿**当步速度方向**采样到第一个未就绪列，转弯、侧移自然都覆盖。
    - b）保留 `sEnd`，同时发布垂直方向的两个边界，物理线程对横向速度也限速。
    - 建议 a。另外把减速度上限明确为 `decel`（不是 `aMax`），只有越过 `sEnd` 时才用 `aMax`。
  - 验收追加：“已生成地形上 250 m/s 绕半径 400 m 的圆 60 s：撞墙 ≤ 5；最大减速度 ≤ decel+5”。
  - 严重度：**高**。

- **M1 `room < −64` 就停止限速，正好在最需要保护的时候失效。**
  - 场景：推进器比 `aMax` 强（7 段已承认这个风险），或者服务端卡了 1 s 以上，船越过 `sEnd` 超过 64 m。
  - 错误结果：限速自己关掉，船全速冲进未就绪区。
  - 修法：传送判断不靠 room，改用发布时一起带上的 `shipTeleportId`（VS `ShipObjectServer.getShipTeleportId`），或者带上发布时的位置和 tick，二者不一致才判为过期。room 为负时仍按 `aMax` 刹车。
  - 严重度：中。

- **M2 少了 E 单独（计时修好后）的对照。**
  - 场景：`q-ship250-gov` 是在计时 bug 修好之前跑的（10.5 m/s）。修好之后只跑了 A+E。
  - 错误结果：无法确认 A 的增益。A 是本卡唯一会多生成区块的部分，成本最高。
  - 修法：用修好的驱动补跑 E 单独 1 轮（120 s），写进 6.3。
  - 严重度：中。

- **M3 4.2 的阈值 180 m/s 没有原型数据撑。**
  - 场景：实测只有 decel 30 / 2 s → 144 m/s；3 s / decel 50 是算出来的（上限约 270），没跑过。
  - 错误结果：写完代码才发现做不到，到时要申请改验收。
  - 修法：写代码前用原型按 3 s / decel 50 跑 1 轮回程，确认 ≥ 180 再锁阈值；做不到就现在在卡上申请改。
  - 严重度：中。

- **M4 E 是玩家能感知的行为变化，需要用户拍板。**
  - 场景：新地形上船会被限到约 40 m/s（本机）。
  - 修法：派发会话向用户确认两件事：默认 `enabled=true` 还是 false；`onSpeed` 和提示的说法。确认结果记在卡头“来源”行。
  - 严重度：中（流程）。
  - **已定（用户 11-18 原话：“默认关”）**：限速（E）默认关闭。对卡的影响：
    - 配置拆成两个开关：`limit=false`（E 默认关）、`lane`（走廊票 A）。A 是否默认开，用户没说；执行者照 A 默认开写，在交付报告里标出来，请用户确认。
    - 第 4 段的 4.1–4.7、4.10 都在显式 `limit=true` 下跑。追加一行：“默认配置（`limit=false`）：限速步 = 0、不发动作栏提示；只有 A 时，撞墙数和回程速度照列（不设阈值）”。
    - 卡头“来源”行补记这条用户决定。

- **M5 施力路径和 4.11 契约的写法对不上。**
  - 场景：`VsOverspeedInducer` 在物理线程里直接调 `physShip.applyInvariantForce`，和 `VsFloodInducer` 同一做法；4.11 却写“施力只经 `VsPhysics`”。
  - 错误结果：契约测试要么写不出来，要么只能 grep 糊过去。
  - 修法：在卡里写明“业务入口只走 `VsPhysics.speedLimit/clearSpeedLimit`；inducer 和 `VsFloodInducer` 一样直接对 `PhysShip` 施力”。契约测试改成：`OverspeedGuard` 不 import VS 类，也不调 `VSCompat`。
  - 位置一律用 `physShip.getTransform().getPositionInWorld()`（世界坐标）。别把船坞坐标（2.8e7 量级）当成 `pos`，测试里加一条断言。
  - 严重度：中。

- **M6 静态状态和换世界。**
  - 风险点：`VsPhysics.onShipDeleting` 的监听表只会追加，`OverspeedGuard` 只能在静态初始化里注册一次。`OverspeedGuard` 的表要以（维度, shipId）为键。单人退出存档再进别的存档时，旧表要清掉。
  - 验收追加：“单人退出存档再进：`/radar_overspeed` 为空，没有残留票和限速”。
  - 严重度：中。

- **L1** `bakeTicks=10` 按 tick 计，实际要等的是 VS 烘焙线程（墙钟时间，本机只有 1 条）。服务器很快、烘焙积压时可能判早了。撞墙计数能发现这个问题；`/radar_overspeed` 里加一列“就绪 → 首次越过的撞墙次数”，方便实机看。
- **L2** 走廊票会增加 holder 数，VS `postTick` 每 tick 都要遍历全部 holder（6.2 里约占 8%）。4.1 / 4.7 交付时附上 postTick 的占比。
- **L3** 4.11 里“在基线上必须失败”，对新类来说只是找不到类，太弱。测试里要带一个“只挂中心列”的反例实现（s-w0），必须被覆盖断言抓到。
- **L4** 推进器强于 `aMax` 的情况，加一行只记录、不设阈值的场景（推进 120 m/s²）：不出 NaN、物理线程不崩，记下撞墙次数。
- **L5** 基线 `b76003c7` 比 `origin/integrate-20261014`（`52fbe4d6`）落后 57 个提交。`VsPhysics` 没变；lang 两个文件各多了 21 行。只追加键，冲突概率低。交付前按 REVIEW 第 5 段对最新的 integrate 跑一次 `merge-tree`；GRP-1（`VsPhysics.tetherController`）、CREW（删船监听）都在这个文件里，只追加不改别人的函数。
- **L6** 原型里“走廊内没有未就绪块 → `sEnd=+∞`”（`VSpeedTest.java.txt:315`）。3.1 已改成“走廊外一律算未就绪”，实现时保持这条，并写进 4.11 的断言。

**方案取舍（3.0）的意见**
- A、E 成立。C 否决正确：Krunch 的语义在原生库里，改成空气会掉出世界。D 不做也成立：带船模式下，spark 显示主线程的等待都在 `waitUntilNextTick`。
- 漏掉的、更小的选项有两个，在 3.0 里各写一句取舍即可：
  - E 单独，靠玩家自己的视距票（见 M2 的对照）；
  - 用 Mixin 把原版节流的 4 调大（作用于所有玩家和假玩家；C2ME 实际上已经做了同样的事，3.4 不改原版的理由要写出来）。
- B 交给普查后另开卡，可以。

**证据够不够定设计**
- 每格 1 轮。用来定**方向**够：效应量很大（撞墙 773 → 0、回程 98 → 220 m/s），并且和反编译出的机制一致。
- 用来定**参数和阈值**不够：3 s / decel 50 没跑过（M3），E 单独没有修好后的数据（M2）。
- 卡里已经写了改后按 3 轮验收，这一点保留。
- 用户说的“服务器 TPS 降 / 物理 TPS 降”，容器在带船模式下都没复现（MSPT ≤ 27、物理 59 步/s）。本卡实际解决的是“撞墙清速”和“载体真的高速移动时原版崩溃”。交付报告必须照这个口径写，不能写成已解决物理 TPS 问题（7 段已经这么写了，保持）。

### 8.2 改卡复核（Opus 5.5，审 r2 0bfafb8e + r2b 63277d24）
**结论：通过，可以写代码。** H1–H4、M1–M6、L1–L6 都已落到 3.x 和第 4 段。第 4 段的原有行（4.1–4.12）没改，只追加了 4.7b、4.13–4.24。下面 N1、N2 两条在写代码时一并处理，审代码时核对，不需要再改卡。

**另核的事实**
- `DistanceManager.tickets` 的 SRG 名：Mojang `server.txt` 里 `tickets -> e`；`joined.tsrg` 里 `ahx.e → f_140761_`，类 `ahx` 下没有 `f_140773_`。所以 3.2 用 `f_140761_` 是对的。
- 执行者顺带报的问题属实：`industry/IndustryOps.java:475`、`activity/ActivityLiveRestore.java:105` 用的 `f_140773_` 在生产环境找不到字段。IndustryOps 还有按泛型兜底；ActivityLiveRestore 可能静默失效。这两处不属于本卡，交整合会话另开卡。
- `ChunkMap.getVisibleChunkIfPresent(long)`：`ahr.b(J) → m_140327_`。成立。
- `AiFarKeep.holdsChunksFor(ServerLevel, long)` 是现有的公开方法（`ai/AiFarKeep.java:231`），只读调用即可。

**M4 和 8.1 补记不一致的地方**
- 我在 8.1 补记里说“A 默认开”，那是我的推断。执行者直接问了用户，用户选的选项原文是“默认行为和现在一样”。以用户原文为准，A、E 都默认关（r2b），这样处理正确。
- A 是否单独默认开，交付时再请用户确认（7 段已写）。

**写代码时注意（审代码时核对）**
- **N1 高速时判断“船上有真玩家”可能闪断（中）。**
  - 场景：250 m/s 时每 tick 走 12.5 m。服务端玩家姿态和船姿态有时间差（walker-sprint 那条经验）。玩家包围盒和船包围盒外扩 2 m 后不一定相交。
  - 错误结果：“有人驾驶”的判断时真时假，走廊和限速跟着被摘、被挂。
  - 修法：
    - 外扩量至少 `max(2, v·0.1 s)`；或者优先用 VS 的乘坐、拖拽信息判断玩家在哪条船上。
    - “有人”这个判断也加滞回：最近 40 tick 内满足过一次就算有人。
  - 4.13 的切换次数 ≤ 2，会把这个问题一起量出来。
- **N2 `aOther` 的短时尖峰（低）。** 爆炸、碰撞冲量会让某一步测得的推进加速度偏大，刹车随之加大；总和被 `aMax` 封顶，问题不大。建议对 `aOther` 做 5 步滑动平均。4.17 测的“净减速 ≤ decel + 5”能发现这个问题。

### 8.3 静态审代码（Opus 5.5，审 fc0290e4 + cff6ff00；验收数据未到，只审代码）
**结论：修后合。** C1、C2 必须修；其余随手改。数据跑完后审第 4 段，那一轮单独出结论。

**本机实测**
- `python3 tools/ai/test_vspeed_overspeed.py`：53 passed、0 failed（含 HARNESS 26）。
- 同一测试放到基线 `b76003c7` 的工作树上跑：10 passed、18 failed，满足 4.11“在基线上必须失败”。
- 约束逐条核对：
  - 没有新增或改动 Mixin；钉哈希的 5 个类没碰；没有 Registry、NBT、SavedData、网络改动。
  - 新类都是顶层类。`OverspeedGuard` 不 import VS 类。inducer 用 `getPositionInWorld`。
  - 异常一律打日志（附堆栈，限前 5 次），没有吞掉。
  - `VsPhysics` 只追加了 3 个方法，`RadarAddonMod` 只追加了 1 处配置注册。
- 对 `origin/integrate-20261014`（`52fbe4d6`）跑 `merge-tree`：`VsPhysics`、`RadarAddonMod` 自动合并干净；`lang/en_us.json`、`lang/zh_cn.json`、`AGENTS_HANDOFF.md` 有文字冲突（见 C6）。

**问题（场景 → 错误结果 → 建议修法 → 严重度）**

- **C1 快照的参照点和物理线程用的参照点不是同一个点。**
  - 位置：`OverspeedGuard.java:275-277` 发布的 `centreX/Z` 是服务端世界包围盒的中心；`VsOverspeedInducer.java:140` 拿物理线程的 `getPositionInWorld()`（船的质心）减它，得到偏移 `ox/oz`。
  - 场景：质心不在包围盒中心的船，比如船尾装了重发动机、或者船身不对称。玩家的船大多是这样。
  - 错误结果：快照里的船体轮廓被整体平移“质心 − 包围盒中心”这么多，恒定偏差。
    - 往后偏：room 算多了，船开进还没进物理的区块，撞墙。
    - 往前偏：限速比该限的更紧。
    - 容器里的测试船是对称的 5×3×3 铁块，两点几乎重合，验收量不出来。
  - 修法：快照里带服务端当时的 `VsPhysics.worldPos(ship)`（同一 transform 的 positionInWorld），偏移改成“当步 pos − 发布时 pos”。离线测试加一条：质心偏 20 m 时，room 和不偏时一样。
  - 严重度：**高**。

- **C2 判断“船上有人”只看玩家包围盒，不认座椅上的人。**
  - 位置：`OverspeedGuard.hasCrew`。
  - 依据：项目里已有 `campaign/CampaignPlayerShip.resolve`，它的注释写明“Seats (Create/TAOV seat entities) stay in the shipyard even when VS shows the rider in world space”，所以它依次查脚下的船 → 座椅所在的船 → `VsMountedShip.of`（VS 骑乘）→ 包围盒。
  - 场景：玩家坐在 Create 或 TAOV 的座椅上开船，这正是主要用法。容器驱动是每 tick 把玩家传送到船上，不坐座椅，测不到这条路。
  - 错误结果：有可能一直判成“无人”，整个功能对真正开船的玩家不起作用。在用户整合包里属于运行待验。
  - 修法：把 `CampaignPlayerShip.of(p) == id` 作为另一种命中方式（它在 campaign 包里，只读调用；或者按它的顺序在 vs2 里写一个只读小函数），包围盒判断保留。驱动如果能让玩家坐上一把 VS 座椅（Create 座椅不在场就算了），再补一轮；做不到的话，交付报告把这条列进“运行待验”。
  - 严重度：**高**。

- **C3 转弯后旧走廊的在途票不计入上限。**
  - 位置：`OverspeedGuard.java:226-231`。`inflight` 只数“当前走廊里、有本类票、还没 ticking”的块。
  - 场景：转弯后，旧走廊上的票还要最多 40 tick 才过期，期间区块还在生成。
  - 错误结果：在途上限被暂时突破，最多约为上限的 2 倍、持续 2 s。
  - 修法：在途改成“`s.held` 里所有还没 ticking 的块”。
  - 严重度：低。

- **C4 撞墙那一步混进了最大净减速度统计。**
  - 位置：`VsOverspeedInducer.java:135`。`maxNetDecel` 在 `prevBrake > 0` 的每一步都更新。
  - 错误结果：限速期间只要撞一次墙，`maxNetDecel` 就会到几百。4.17 判据“≤ decel + 5”量的就不再是刹车本身。
  - 修法：被计成撞墙的那一步不更新 `maxNetDecel`。
  - 严重度：低。

- **C5 快照 10 s 过期就撤销限速，类注释还写着相反的话。**
  - 位置：`VsOverspeedInducer.java:20` 的注释写 “A snapshot is never ignored for being old”，和 `STALE_NS` 的 10 s 过期矛盾。
  - 评价：这个保底本身可以接受。只有服务端整整 10 s 没跑完一个 tick 才会触发，例如存档卡死。
  - 修法：改掉那句注释，并在卡 3.2 补一行说明这个保底。
  - 严重度：低。

- **C6 和整合线有文字冲突。**
  - 位置：`lang/en_us.json`、`lang/zh_cn.json`（都在末尾追加键，和整合线新加的键挨着）、`AGENTS_HANDOFF.md`。
  - 修法：交付前把分支 rebase 到最新的 `origin/integrate-20261014` 并解决冲突（只保留双方追加的内容），在新树上重跑离线测试；或者在交付报告里写明由整合会话解决。
  - 严重度：中（流程）。

**另外两处（执行者自己加的）**
- “不在列表里的船用 `loadedShipById` 找回来再撤限速”：没问题。
- 10 s 过期保底：见 C5。

### 8.4 复核 8.3 的修复（Opus 5.5，审 19f54731 + ac3902a3）
**结论：C1–C5 已修好，代码这一侧没有遗留问题。** 只剩两件事：C6 交付前把整合线合进来；第 4 段的数据，那一轮单独出结论。

- **C1 已修。**
  - 服务端：`OverspeedGuard.java:284` 发布 `VsPhysics.tickPositionInWorld`（tick 变换的 positionInWorld）。
  - 物理线程：`VsOverspeedInducer.java:144` 用当步的 `getPositionInWorld`，经 `OverspeedMath.roomMoved` 计算。两边是同一个点（质心）。
  - 取不到位置时撤销限速，不会发出错误的快照。
- **C2 已修。** `OverspeedGuard.rides`（`:333-339`）按 `CampaignPlayerShip` 的顺序判断：脚下 → 骑乘链 → `VsPhysics.entityShip`，再加上包围盒外扩。乘员判定保留 40 tick 滞回。驱动新加了 SEATED 场景，结果等数据。
- **C3、C4、C5 已修**，逐处看过。
- **19f54731 补得对。** 原来全局在途上限没减去本船自己在途的块，现在改为 `newTickets(perShip, inflight, globalLeft − inflight, …)`。
- 本机：`python3 tools/ai/test_vspeed_overspeed.py` → HARNESS 29/0，合计 63 passed、0 failed。
- 共享文件：`VsPhysics` 又追加了 1 个方法（`tickPositionInWorld`，只是转调已有的 `VS2ReflectionHelper.getTickPositionInWorld`），仍然只追加。
