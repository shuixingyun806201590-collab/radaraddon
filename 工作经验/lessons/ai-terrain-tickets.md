# AI 机在加载/未加载区块交界减速；hasChunkAt 让主线程卡等

- 状态：地形票 + 不等块已改，替身测试过；游戏内待验（看 `[AiTerrain] slow` 与 spark）
- 适用范围：VS 2.3、Forge 1.20.1；`ai/AiFarKeep`、`ai/tac/TacSense`；2026-10-25
- 检索词：`AI机减速` `区块交界` `速度归零` `getTickets().containsKey` `hasChunkAt` `getChunkBlocking` `beforeAwaitChunk` `TacSense.ground`
- 来源：用户 10-25（各型 AI 机都有，只那架慢）；spark 8rbAegO884（单人，18 分钟）

## 事实与根因
1. **VS 只给票表里有键的区块装物理地形**：`postTick` 用 `distanceManager.getTickets().containsKey(chunkPos)` 且 ticking future 完成才装；区域票只把**中心一个区块**放进票表。玩家票覆盖视距内每块，故玩家附近正常。
   AiFarKeep 原来只有半径 3 的跟随票 + 前导票 → 视距外 AI 机物理里只有脚下一块地形。Krunch 对无地形区块如何处理**未证实**，靠日志实锤。
2. **`hasChunkAt` ≠ 已加载**：它只看区块票等级 ≤ FULL；票刚挂、还在生成的块也返回 true，之后 `getHeight/getBlockState` 走 `getChunkBlocking`，主线程 park 等生成。spark：`GaPilot → TacSense.own → ground` 占服务端 8%（其中 6.3% 是 park），正好是 AiFarKeep 前导票刚拉起的块。战役侧同类问题已有 `CampaignChunks.loaded`（`getChunkNow`）。
3. 同一份 spark：区块 1.6 万→3.5 万，新块转 FULL 时的流体后处理（`LevelChunk.m_62812_ → FlowingFluid`）占 22%；第 5–9 分钟 TPS 10–12、单 tick 4–7 s。所以地形票不能再往前多生成区块。

## 修复与无效尝试
- `AiTerrainChunks.select`（纯函数）：3×3 + 沿速度 3 列宽走廊，长 `速度×2 s`（32–256 m，=前导票 LEAD_MAX，只给已被前导票拉起的块挂键，不多生成），每架 ≤96，近的在前。
- `AiFarKeep.terrain`：每块一张半径 1 的 `radaraddon_ai_air_terrain` 票（寿命 60 tick，重挂即续期，离开的自己过期）；全局每 tick 新票 ≤256；新块过 `isShipyardClaimChunk`；release/卸维度时摘掉。
- TAC/GA/HA 每 5 tick touch，战役每 5 tick pulse（原 20/10）。
- `TacSense.ground` 改用 `CampaignChunks.loaded`：未加载按海平面，不等块。
- 诊断：1 s 内速度掉一半且原航向前方有不 ticking 的块 → `[AiTerrain] slow ship=… ahead chunk … ticket=…`，每架 10 s 一行。
- 无效/放弃：原计划 3 s / 1.5 km 走廊，会多生成大量区块。

## 下次如何验证
1. AI 机飞出视距再回来，边界不再减速；`latest.log` 无 `[AiTerrain] slow`，有则按 ticket=yes/no 判断。
2. 再录 spark：`TacSense.ground` 下不再有 `getChunkBlocking`；区块数与 mspt 不高于本次。
3. `python tools/ai/test_ai_terrain_tickets.py`（`--old` 应失败）。

## 定位入口
`ai/AiFarKeep.java`（terrain/slow/dropTerrain）、`ai/AiTerrainChunks.java`、`ai/tac/TacSense.java` ground、`campaign/CampaignChunks.java`。
