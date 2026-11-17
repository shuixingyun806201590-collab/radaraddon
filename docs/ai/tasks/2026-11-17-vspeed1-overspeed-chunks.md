# VSPEED-1 VS 船 / 实体超速（≥100 m/s）区块负担 → 服务器 TPS 与物理 TPS 同降

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（机制已查源码；基线采集中）
- 来源：紧急 bug（用户原话：“vs物理引擎最大阻碍 vs实体超速（100m/s以上）导致的区块加载负担 最终导致的服务器tps降低和物理tps同步降低”）；整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 派发；用户 11-17 追加：“测试的时候需要看 fable 写的模拟游戏环境测试”（= TK-017）、“同时也能使用 spark 报告的 对自己的要求和目标高点 要进行压力测试”
- 执行：Claude Opus 5.5 / xhigh，会话 session_01AcTM7RVBxW5FLRcGUUaFkN；允许替代：无
- 准入：能推送 GitHub；能在容器里按 TK-017 跑真 Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j + spark
- 审查：Claude Opus 5.5 / 最高，由执行会话用 create_session 开的独立审查子会话（不用 Fable，额度已尽）；审卡、审代码各一次
- 基线：`integrate-20261014@b76003c7`｜分支名：`perf/vs-overspeed`（只推这个分支，不推 integrate、不开 PR、不动 main）
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署
- 相关技术卡：TK-017（容器真游戏，本卡的测试方法）、TK-015（远射只测已加载、异步租约不同步加载）、TK-016 不变量 16（钉哈希的 5 个物理侧类）；经验：perf4-sync-chunk-loads、ai-terrain-tickets、walker-sprint、airc-real-vs-run、server-perf-patches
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

## 3 设计（参数待原型实测后定死，见 6.3）

### 3.0 方案取舍（依据第 2 段与 6.2 / 6.3 数据）
| 方案 | 结论 | 理由 |
|---|---|---|
| A 航迹走廊票（逐块、不经原版 4 块节流、按 MSPT 余量限每 tick 新票数） | **采用** | 船撞墙是因为前方区块没进物理；原版玩家票同时只放 4 块，区域票不受限。AI 机已有同类 `AiTerrainChunks`（长度 ≤256 m），玩家船没有。 |
| E 就绪软限速（物理线程按“到第一个未就绪区块边界的距离”限速，玩家看到提示） | **采用** | 撞“未加载 = 实心”墙是硬清速；tp 对照证明载体真按 250 m/s 走时原版服务器 TPS 掉到 0.4–0.7。限速把两种坏结果都变成平滑可预期的上限。 |
| B 收紧本模组高速物体的票 | 本卡不做 | 容器场景里本模组的票不在场；交用户实机 `/radar_chunks` 普查后另卡。 |
| C 未就绪区块当空气 / 沿用上一帧 | **否决** | “未加载 = 实心”在 Krunch 原生库里，改成空气等于让船穿地掉出世界；本模组自己的查询已不等块（PERF-4）。 |
| D 同步改异步 | 不另做 | 带船模式下主线程无同步等块（spark：`managedBlock` 全在 `waitUntilNextTick`）；tp 模式的 `Entity.setPosRaw → getChunk` 同步等块由 E 消除（船到不了未就绪区块，玩家也到不了）。 |

### 3.1 新增类（全部顶层类，包 `com.yourname.radaraddon.vs2`）
- `OverspeedMath`（纯函数，无 MC 类型，离线可测）：
  - `long[] lane(x, z, vx, vz, halfWidth, leadSeconds, minAhead, maxAhead, max)`：船所在区块起，沿水平速度方向、横向覆盖船半宽 + 1 区块余量、长 `clamp(v·lead, minAhead, maxAhead)` 的区块，近的在前。
  - `double horizon(...)`：沿速度方向每 4 m 采样船宽范围内的区块，第一个未就绪处的沿向坐标减一个采样步（保守）。
  - `double allowed(room, decel)` = `sqrt(2·decel·max(0, room))`；`int budget(base, msptAvg)` = `base · clamp((45 − mspt)/20, 0, 1)`。
- `OverspeedGuard`（服务端，`@Mod.EventBusSubscriber`；`ServerTickEvent` END；`LevelEvent.Unload` / `ServerStoppedEvent` 清理）：
  - 每 tick 对每个有 VS 船的 `ServerLevel`：`VsPhysics.allShips` → 水平速度 ≥ `onSpeed` 的船；静止 / 慢船清限速、不挂票。
  - 走廊票：类型 `radaraddon_vs_lane`（寿命 40 tick，重挂续期），每块一张**半径 1** 票（中心等级 32 = 在 tick，且每块都进票表，VS 才转成物理地形；半径 0 只到 FULL，VS 不收，见 6.3 原型 p1）；每 5 tick 刷新；全局新票数 / tick ≤ `budget`；跳过船坞区块（`VS2ReflectionHelper.chunkRegionTouchesShipyard`，VS #1563）。
  - 就绪：区块 `getChunkNow != null` 且有本类走廊票，且两者同时成立已满 `bakeTicks`（覆盖 VS 下一次 `postTick` 转换 + 烘焙线程）。
  - 发布：`VsPhysics.speedLimit(ship, ux, uz, sEnd, frontOffset)`，`sEnd` 是世界坐标里沿 `u` 的标量，物理线程用当步位置自己算剩余距离，服务器卡住时仍有效。
  - 提示：限速生效时，船世界包围盒内的玩家每秒一条动作栏“前方地形加载中 · 限速 N m/s”（语言键，中英）。
  - 状态：`/radar_overspeed`（权限 2）列出各快船的速度、允许速度、就绪距离、走廊票数、本秒新票、MSPT。
- `VsOverspeedInducer`（物理线程，`ShipForcesInducer`，`setAttachment`，不存档）：`v·u > allowed + 0.5` 时施加 `−m·min((v·u − allowed)/dt, aMax)·u`；`physShip.isStatic()` 跳过；速度 / 质量用 `VsWheelInducer.kinematics / massOf`（只调用，不改那个类）；异常记一次日志后本步跳过（不吞成静默）。
- `OverspeedConfig`（`config/radaraddon-overspeed.toml`，COMMON）：`enabled`、`onSpeed`、`laneSeconds`、`laneMaxAhead`、`laneMaxPerShip`、`ticketsPerTick`、`msptSoft`、`decel`、`margin`、`bakeTicks`、`notice`。

### 3.2 线程与数据流
服务端线程（tick 末）算走廊、挂票、判就绪、写 `sEnd` → `VsOverspeedInducer` 的 volatile 字段 → VS 物理线程每步读、限速。不加 Mixin，不改 VS 行为本身（只是本模组对船施力，走 `VsPhysics`）。

### 3.3 存档 / 网络 / 注册
不改存档、NBT、SavedData、注册 ID、网络协议（提示用原版动作栏消息）。新增 1 个票类型、1 个配置文件、1 条命令、语言键。

### 3.4 明确不做
不改原版 / C2ME 的玩家视距加载；不改 VS / Krunch；不改钉哈希的 5 个物理类；不提高船尺寸上限；不加预生成命令（写进经验，推荐服务器用预生成）。

## 4 验收（基线后填数，填后不许删改）
待基线。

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

## 7 风险与未知
- 容器 4 核、软件渲染客户端与服务端同进程；绝对数字只在本容器内比较，改动前后同场景对照。
- TAOV AI 假玩家、Create / CBC 方块实体在容器场景中不在场，占比待用户实机 spark 补证。

## 8 审查结论
