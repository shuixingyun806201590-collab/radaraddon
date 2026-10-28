# 票传播 19% 却分不出是谁的票：区块票普查

- 状态：普查编译/替身通过，游戏待验（CZ-3）
- 适用：Forge 1.20.1、c2me notickvd、VS 2.3、TAOV 0.7.21；2026-10-28
- 检索词：`ChunkTicketTracker` `updateChunkScheduling` `updatePriorityFromLevel` `ChunkCensus` `/radar_chunks` `AiBoundFakePlayer` `Full GC`
- 来源：[CZ-3](../../docs/ai/tasks/2026-10-28-cz3-ai-chunk-census.md)；spark w3zWH1LOrx / fXYy5oywOx / 37Nvso2YpU 原始 protobuf

## 事实与根因
1. w3z 实为 4 人、jar 0.1.4（不含 PERF-1）。控制区战役只占 0.72%，全程虚拟单位，没挂票。
2. 票传播 19.2%，其中 `ChunkTicketTracker` 14.2%、玩家模拟距离票只有 0.39%。
3. 10-21 的 fXY 有 9 人，`updateChunkScheduling` 只占 0.21%；w3z 是它的 17 倍。等级变化次数多了十几倍，不是因为人多。
4. c2me notickvd 的视距票也走 `ChunkTicketTracker`，TAOV 假玩家同样会挂这种票。profile 看不出票属于谁。
5. 外圈 34–44 级的 holder 也要读盘（按 EMPTY..LIGHT 状态），所以移动一张大票既要记账，也有 IO。
6. 同一份报告里，Full GC 66 次，每次约 1.45 s；swap 用了 21 GB，`ConcGCThreads=1`。这是服务器内存问题。
7. 模型按真实等级规则计算，看一架战斗机每秒引起多少次等级变化：
   - 100 m/s 时，假玩家视距票 5180 次，我方票 1443 次。
   - 战役 1 Hz 租约被跟随票遮住，删掉它没有收益。

## 修复与无效尝试
- `ChunkTicketCensus` 只读：
  - 每 5 分钟写一行日志；`/radar_chunks` 出整张表。
  - 按票类型给出：独占的 holder/FULL 数、每分钟新增票、每秒等级变化、区块加载与卸载。
  - 玩家驱动的票按是否在真玩家附近拆成 real 和 other。
  - 计算在后台线程，开关 `-Dradaraddon.chunkCensus=false`。
- 反射热点改为缓存：`getShipyardLevel`/`getShipSlug` 走 ReflectCache；ServerEvents 和 TAOV 炮控只缓存找到的 Method。
- 无效：删租约（模型证明不减等级变化）。
- 未做：替换原版传播器（Paper 做法）——回调顺序会变，又和 c2me 冲突，风险高。

## 下次如何验证
1. 部署 PERF-1 和 CZ-3 后，看日志里 `[ChunkCensus]` 各组的独占 holder 和 `(other)` 组的占比。
2. 有 TAOV AI 时 `other N {AiBoundFakePlayer=N}`：确认假玩家占比，再请用户决定 CZ-3 第 7 段方案 A。
3. 再录一次 spark，对比 `updateChunkScheduling` 与 `getMethod`。
4. 跑 `python tools/ai/test_chunk_census.py`。

## 定位入口
`world/ChunkTicketCensus`、`world/ChunkTicketCoverage`、`world/ChunkCensusSnapshot`、`mixin/perf/MixinDistanceManagerCensus`、`MixinChunkMapCensus`。
- PERF-3：方案 A 已做（我方 AI 的 TAOV 假玩家走 `ChunkMap.skipPlayer`，不挂视距票；开关 `-Dradaraddon.aiPilotTickets=true`）。
