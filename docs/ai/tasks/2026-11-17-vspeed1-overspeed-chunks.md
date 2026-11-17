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
2. VS 的地形入物理：`mixin.server.world.MixinServerLevel.postTick`（`ServerLevel.tick` TAIL，主线程）每 tick 遍历 `ChunkMap.getChunks()` 全部 holder，凡 FULL 且 `DistanceManager.tickets` 有键者，若首次见到，对 24 个 section 逐个 `toDenseVoxelUpdate`（非空 section 4096 体素）或空更新，`addTerrainUpdates` 交物理。范围是**所有带票区块**，不限船附近。离开票表 100 tick 后发删除更新。本模组已有 `vs2/VsDenseTerrainFast`（server-perf-patches）加速逐体素查表。
3. 因此高速时拉区块的是：骑船玩家的视距票（`ChunkMap.move` → PLAYER 票，视距 VD）；TAOV `AiBoundFakePlayer`（假玩家同样走 `ServerChunkCache.move`，`mixin/vs/MixinServerChunkCacheFarMove` 注释已证实会生成区块）；本模组的 `ai/AiFarKeep`（前导 + 地形票）、`WeaponFlightChunkSupport`/`WeaponFlightTrack`、`MissileChaseChunkSupport`、`munition/terrain/AmmoChunkLeases`、`wingman/*Tickets`、`carrier/*`。占比待基线（第 6 段）。
4. 估算：视距 VD 时，玩家每跨一个区块要新 FULL `2·VD+1` 个区块；VD=10 时 100 m/s ≈ 131 块/s、250 m/s ≈ 328 块/s。

### 2.2 物理线程为什么跟着降（VS core 反编译，混淆类名）
1. `VSCoreConfig$Server$PhysicsThreadSettings`：`synchronizePhysics` 默认 false；`physicsTicksPerGameTick = 3`；`terrainBakingThreads = 核数 − 4`，经 `Aq$a.a` 夹到 `[1, max(1, 核数−2)]`（4–5 核机器只有 1 条烘焙线程）。
2. 物理循环 `shadow/Ap.run`：同步模式下每个游戏 tick 只放行 3 步（`while g >= n await`）→ 物理步频 = 3 × 服务器 TPS；非同步（默认）按自身时钟跑，`Ap.h()` = 近 5 s 步数 / 5（即 VS 报的 phys TPS）。
3. 物理步 `shadow/Aq.a(Vector3dc, double, boolean)`（= tickPhysics）开头排空游戏帧队列 `c`（每帧含地形更新，`b(Aj)` 为每个更新建队列项并向烘焙池提交任务）；烘好的块在 `future.isDone()` 时才 `insertChunkReturnOld`，不阻塞。
4. 待实测判定的两条路径：(a) CPU 争用（世界生成 worker、烘焙线程、主线程、客户端区块网格把核占满）；(b) 每个物理步要处理 / 插入 / 删除的地形更新过多。另一隐患：烘焙积压时高速船前方地形尚未进物理 → 可能穿地。

### 2.3 相关不变量与无效试法（抄自经验 / 技术卡）
- PERF-4：`hasChunk/hasChunkAt/isLoaded` 只看票等级，挡不住同步加载；服务端主线程读块走 `getChunkNow`（`world/LoadedBlocks`）。UNKNOWN 票里混着普通读，只看“未 FULL”那列。
- ai-terrain-tickets：VS 只给票表里有键的区块装物理地形，区域票只把中心一块放进票表；新块转 FULL 时的流体后处理占 22%，**地形票不能再往前多生成区块**；放弃过 3 s / 1.5 km 走廊（多生成大量区块）。
- walker-sprint：服务端姿态与物理线程姿态有时间差，速度 × 时差超过一格就读不到地面；离线复现不了，必须真 VS。
- TK-015：远射只测已加载船与地形、异步租约不同步加载。
- TK-017：容器“运行已验”须写明容器；对照实验一次只改一个量；判据先写后跑；单轮差异大至少 3 轮。
- 已查技术卡索引，无直接覆盖本问题的卡。

## 3 设计（基线出来后定死；以下为候选与判据）
候选（每项先对照基线测收益再选）：
- A 航迹前方分帧异步预加载 / 预生成（有每 tick 预算，只用异步 `getChunkFuture`，不同步等）
- B 限制高速物体请求的票半径与寿命（只限本模组自己的票）
- C 碰撞 / 地形查询对未就绪区块降级（当空气或沿用上一帧），写明安全边界
- D 同步加载改异步 / 排队
- E 速度与区块就绪联动的软限速（玩家可见提示）
任何改变 VS 行为的 Mixin 先在本段论证（目标方法、注入点、门控、开关、失效回退）。

## 4 验收（基线后填数，填后不许删改）
待基线。

## 5 自检
- [ ] 已推送，提交号：

## 6 结果

### 6.1 基准场景（TK-017 容器）
驱动：`tools/ai/vspeed/realvs/`（`VSpeedTest` / `VSpeedShip` / `VSpeedVs` / `VSpeedClient`）。默认地形 seed 12345，服务端 VD = 模拟距离 = 10（客户端渲染距离 2，只为不让软件渲染吃 CPU）。每轮：出生点 12 s 稳定 → OUT：沿 +X 飞新地形 40 s → 悬停 8 s → BACK：沿 −X 飞回同一条已生成地形 40 s → 结束 18 s。每秒一行 `vspeed.log`；OUT、BACK 各一份 spark（`--thread *`）。
模式：`tp` 玩家按墙钟匀速移动（不装 VS 时 = 原版对照）；`ship` 5×3×3 铁块 VS 船由测试自有施力器保持速度，玩家每 tick 跟船。压力：`extra=K` 再加 K 个负载源（船 + 视距区域票），航向均分圆周。

### 6.2 基线
待采。

## 7 风险与未知
- 容器 4 核、软件渲染客户端与服务端同进程；绝对数字只在本容器内比较，改动前后同场景对照。
- TAOV AI 假玩家、Create / CBC 方块实体在容器场景中不在场，占比待用户实机 spark 补证。

## 8 审查结论
