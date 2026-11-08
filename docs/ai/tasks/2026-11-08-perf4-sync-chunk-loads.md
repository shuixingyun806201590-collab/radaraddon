# PERF-4 本模组的同步区块加载改为只读已加载区块，并在普查中给出 unknown/forced 票的来源

> 给执行者：这张卡就是你的提示词。第 3 段设计已定，第 4 段验收不许删改。

- 状态：已审，待做
- 来源：用户 11-08 “需要修复”。正式服在 0 名玩家时仍有 8.4 万个已加载区块（spark FbogwVWBFr）；3 名真人时 `/radar_chunks` 普查结果见第 2 段。
- 执行：Claude 云端子会话；审查：整合会话（session_01SwoeVDMmcxhb1tnsJRg9fP）
- 准入：能推送 GitHub；编译交 Grok（本容器可以用 `/root/.gradle/caches` 里的 MC/Forge jar 做 javac 类型检查，如果有）
- 基线：integrate-20261014@8337de97 ｜ 分支名：perf/sync-chunk-loads
- 部署：本卡不部署
- 相关：[区块票普查经验](../../../工作经验/lessons/chunk-ticket-census.md)、[CZ-3](2026-10-28-cz3-ai-chunk-census.md)、[PERF-3](2026-10-28-perf3-ai-pilot-tickets.md)；AGENTS 约束“扫描只读已有 BE/已加载块”
- 不许碰：注册 ID、存档键、网络协议；AiFarKeep 的票策略（本卡只记录，不改）

## 1 目标
1. 本模组不再通过同步 `getChunk` / `getBlockState` / `getHeight` 等调用去加载或生成区块。目标区块没加载时，按各功能的语义退化处理：跳过、沿用上次结果，或交给已有的异步租约。
2. `/radar_chunks` 能回答两个问题：`unknown` 票是谁加的（按调用方类名排名）；`forced` 票有哪些、在哪。这样剩下的问题能直接指到具体模组。

## 2 已证事实
- **`/radar_chunks`**（主世界，3 名真人加 1 个 AiBoundFakePlayer）：
  - 77 秒内：holder 等级变化 10129/s，新 holder 425/s，区块加载 171/s，卸载 132/s。
  - 新票每分钟：`unknown +52514/-0`（reach 27780k）、`radaraddon_ai_air_terrain +4512`、`forced +532/-368`、`light +10277/-10277`。
  - holders 70601（level≤33 的 5369）、票 3283。
  - 只由该组保持的 holder：unknown 11015（该组覆盖 41894）、forced 9777（覆盖 27569，FULL 1883/2095）、start 1007、logical_ammo 740、ai_air_terrain 637、c2me_no_tick_vd(real) 503。
- `unknown` 是原版 `TicketType.UNKNOWN`：目标区块不是 FULL 时，同步 `ServerChunkCache.getChunk(..., FULL, true)` 会挂这种票，1 tick 后过期。所以每分钟 5 万张，就是每秒约 875 次对未就绪区块的同步读取。这既造成等级抖动和加载/卸载来回，也会生成新区块。
- **spark k4o903l3G9 中 `ServerChunkCache.getChunkBlocking` 的调用方**（占服务器线程时间）：
  - 本模组：
    - `bombsight/NordenSightBlockEntity.groundY` 0.43%（:245 `sl.getHeight(MOTION_BLOCKING, bx, bz)`，取弹着点地面高度，可能在很远处）；
    - `vehicle/catapult/EmalsTrackGeom.fromStart` 0.21%（:54-69 沿轨道逐格 `getBlockState`）；
    - `observer/ObserverServer.anchor` 0.10%；
    - `vehicle/wheel/WheelLevelProbe.top` 0.07%（:29）；
    - `block/entity/TrackingRadarBlockEntity.scanNearbyLockedTracking` 0.06%；
    - `vehicle/wheel/WheelBlockEntityBase.signal`（spark FbogwVWBFr）。
  - 其他模组：VS `WorldEntityHandler.positionSetFromVehicle` 1.54%（Forge `setPosRaw` 自动加载区块）、VMod 原理图放置、VS 射线、vs_addition 拖拽、ControlCraft、TAOV 等。
- `forced` 是原版 `TicketType.FORCED`，来自 `ServerLevel.setChunkForced(true)`（`/forceload` 或模组），保存在 `ForcedChunksSavedData` 里，重启后仍然有效。本模组只在 `activity/ActivityLiveRestore.unforceAll` 里设 false。

## 3 设计（定死）
- **A 本模组同步加载清零**：
  - 逐个改第 2 段列出的本模组调用点。改之前，先 grep 本模组其他所有在 tick、扫描或 BE 路径上可能落到未加载区块的读取（`getBlockState`、`getHeight`、`getChunk(x, z)`、`getChunkAt`、`getBlockEntity`、`clip`），一并列在第 6 段。
  - 判定用现有工具：`LoadedChunkScan`、`ExistingBlockEntities`、`getChunkNow`、`WorldShipRayClip.clipWorld` 等，不新增第二套。
  - 退化规则：
    - Norden 地面高度：区块没加载时沿用上次值，或用 GPS / 地形图的高度（看现有接口）；
    - EMALS / 轮子探测：未加载即视为轨道或地面结束；
    - 观察者锚点：跳过本 tick；
    - 跟踪雷达：只扫已加载区块。
  - 船坞坐标：船坞内的块也要先判断已加载，与现有 `VsPhysics` / 船坞规则一致。
- **B 普查补来源**（`world/ChunkTicketCensus`，只读，可由同一个开关关掉）：
  - `unknown`：在 `MixinDistanceManagerCensus` 加 UNKNOWN 票时，按预算抽样调用栈（例如每秒最多 20 次，`StackWalker`，跳过 MC/Forge/普查自身帧），记第一个非原版类名，按计数排名。`/radar_chunks` 和 5 分钟日志输出前 10 名。
  - `forced`：在 `/radar_chunks` 输出当前各维度的 forced 区块总数、按 32×32 区域聚合的前 10 个区域，以及每个区域内 1 个样例坐标。另外对 `setChunkForced(true)` 加一个只读注入，记录之后谁调用（类名计数）。
  - 计算放在后台线程，或者限定在很小的预算内。普查关闭时，这些抽样一律不跑。
- **明确不做**：不改其他模组；不删除 forced 票；不改 AiFarKeep。

## 4 验收（不许删改）
1. **回归**：替身世界里，目标区块“未加载”时，每个改过的本模组调用点都**不会**调用会加载区块的接口（替身在被调用时记录或抛异常），并按第 3 段规则退化。旧代码上这条测试失败。
2. **正例**：区块已加载时，各功能结果与旧代码一致（Norden 高度、EMALS 轨道长度、轮子顶面、雷达扫描结果）。
3. **普查**：替身里分别从两个类加 UNKNOWN 票，`/radar_chunks` 的文本按类名计数排名正确。抽样预算生效（每秒超过预算的那部分不抽）。forced 聚合的输出格式正确。
4. 现有 `test_chunk_census.py`、`test_ai_terrain_tickets.py`，以及改动涉及的模块测试全部通过。
5. **游戏内**（交整合卡）：
   - `/radar_chunks` 中 unknown 来源排名里不再出现 `com.yourname.radaraddon`；
   - 列出前几名外部来源和 forced 区域，供下一步决定；
   - Norden、EMALS、轮式载具、观察者、跟踪雷达在已加载区域行为不变。

## 5 自检
- [ ] 已推送，提交号
- [ ] javac 类型检查（若可做）/ 待 Grok 编译
- [ ] 测试通过数；回归测试旧代码失败输出
- [ ] 无吞异常；协议 / 存档 / 注册 ID 未改

## 6 结果（执行者填）

## 7 风险与未知
