# PERF-4 本模组的同步区块加载改为只读已加载区块，并在普查中给出 unknown/forced 票的来源

> 给执行者：这张卡就是你的提示词。第 3 段设计已定，第 4 段验收不许删改。

- 状态：已做，待审（编译待 Grok，游戏待验）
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
- [x] 已推送 `perf/sync-chunk-loads`：代码 3997eae6（本行所在的文档提交在其后）
- [x] javac 类型检查：本容器用 ForgeGradle 生成的 `forge-1.20.1-47.2.0_mapped_official` 加 Create 0.5.1.j / VS 2.3.0-beta.10 / CBC jar，把 25 个改动文件和基线同一批文件对比，新错误 0 种（两边都是 526 条依赖缺失的错误，例如 TAOV/geckolib/flywheel）。完整编译交 Grok。
- [x] 测试：`test_perf4_sync_chunk_loads.py` 99/0/0。`PERF4_ROOT=<基线 a6f12a4c 检出>` 跑同一测试：34 过 52 败，6 个调用点 19 项“未加载时加载区块/没按规则退化”全部失败（输出摘要见第 6 段）。
- [x] 无吞异常；协议、存档、注册 ID 未改；新增 1 个 mixin（`perf.MixinServerLevelForcedCensus`，require=0、只观察）

## 6 结果（执行者填）
**A 调用点（改为只读已加载区块）**
| 调用点 | 改法 | 未加载时 |
|---|---|---|
| `NordenSightBlockEntity.groundY` | `NordenGroundMemo`（4096 格直接映射）+ `LoadedBlocks.height` | 沿用该列上次读到的高度，没有则 NaN（原有逻辑：海平面兜底并标“估算”） |
| 同文件 `looseBombs` / 挂架 `isLoaded` | `LoadedBlocks.state` / `loaded` | 视为不存在 |
| `EmalsTrackGeom.fromStart/startOf` | `LoadedBlocks.state` | 轨道到此为止；起点未加载返回 null |
| `ObserverServer.anchor` | 先 `getChunkNow`，为 null 不移动 | 本 tick 跳过，下一 tick 的跟随会再试 |
| `WheelLevelProbe.top` | `LoadedBlocks.chunk` 后直接读区块 | NaN（无地面） |
| `WheelBlockEntityBase.signal` | `LoadedBlocks.signal`（本格和四邻所在区块都要已加载） | 0 |
| `TrackingRadarBlockEntity.scanNearbyLockedTracking` | `LoadedBlocks.chunk` | 只扫已加载区块 |
| 另 11 处同型 BE 扫描（原写法 `hasChunk` 后接 `getChunk(x,z)`）：ServerOpsControl、FireControlTarget、PeriscopeMarkPacket、EconomyOps、MagazineAutoFeed、TaovHarborPriceLookup、CcTurretOps、ScopeTaovBridgeInner、TurretRadarBind、BatteryTelescopeBridgeInner、IslandStructureRestore（含 2 处守卫）、AirborneEsmPlots | `LoadedBlocks.chunk` | 跳过该区块 |

`world/LoadedBlocks`：只在服务端主线程上走 `getChunkNow`、直接读 `LevelChunk`。客户端、假世界、非主线程保持原读法（`getChunkNow` 在非主线程总返回 null；CC 的计算机线程走的就是这条）。船坞块和世界在同一个 ServerLevel 里，规则相同。

**A 未改、待后续**：服务端路径上还剩 174 处 `hasChunk/hasChunkAt/isLoaded` 守卫后接读取，分布在约 115 个文件（compat 16、munitions 10、fleet 10、eo 8、crane 8、deadlystrike 7、bread 7、vehicle 6、ordnance 6、campaign 6、ai 6，其余零散）。同类问题：区块还在加载时守卫照样放行。我试过一次性机械替换，类型检查通过，但 `test_ai_fox2_launch`、`test_airborne_ant`、`test_beam_pd_ecs` 等测试各带一套替身，编译真实源文件时找不到 `LoadedBlocks`；`test_bal2_small_ad` 有“函数体不变”的契约。所以已撤回，建议按模块随测试一起改。另外，带 `getHeight` 的远处读取都已经有 `getChunkNow` 守卫（逐个看过）。不带任何守卫的 `getBlockState` 远读没有全量审计。

**B 普查**（`world/ChunkTicketSources` 纯 Java；`ChunkTicketCensus` 只接线；普查关闭时钩子第一行就返回）
- UNKNOWN：每秒最多抽 20 次栈，用 StackWalker 跳过 MC/Forge/Mixin/JDK/普查帧，取第一个非原版类。分两列排名前 10：全部抽样、未 FULL（真正的同步加载）。只有原版帧时记为 `minecraft:<类>`。
- forced：按整合会话 11-08 的补充，`MixinDistanceManagerCensus` 对所有名为 "forced" 的票按同样预算抽样调用方；同名但不是原版实例的类型标为 `forced#<hash>`，普查分组同样分开。各维度 forced 区块按 32×32 区块区域聚合前 10，每个区域给一个样例坐标。`setChunkForced(true)`（`m_8602_`）由新 mixin 记调用方。
- 输出：`/radar_chunks` 和 5 分钟日志都会多出这几行：`unknown ticket sources…`、`…chunk not FULL…`、`forced ticket adds…`、`forced chunk calls…`，以及各维度的 `forced chunks…`。

**测试**
- `test_perf4_sync_chunk_loads.py` 99/0/0：替身世界区分已 FULL、有票但仍在加载、不存在三种区块，任何会触发同步加载的读都会被计数。11 个未加载场景下新代码 0 次加载，并按上表退化。7 个已加载场景新旧结果一致，例如 Norden 70.0、EMALS 5 段、轮顶 65.0、信号 7、雷达 true、锚点移动。另有非主线程回退、普查排名/预算/forced 区域/同名标签等检查。
- 基线 a6f12a4c 上的旧代码：除 `norden_absent` 外，每个未加载场景都加载 1 次（原表 2→1、EMALS、轮子、信号、雷达、锚点）。
- 现有测试新旧对比（33 个引用改动文件的测试，加上 chunk_census 和 ai_terrain_tickets）：chunk_census 46/0，ai_terrain_tickets 22/0，emals_sim 217，vs_wheel_sim 126，wheel_column_cache 24/24。observer_network 2690 过：给它的替身 `Source` 补了 `getChunkNow`，断言没改。其余失败项在基线上同样失败（如 track_sim 47/10001、ds_v2_gap_review、landing_gear_hud 等）。超时的两项单独重跑都通过：landing_gear_assets 206、track_drop 77/77。

## 7 风险与未知
- 卡第 2 段写的“目标区块不是 FULL 时才挂 UNKNOWN”不准确：javap 显示主线程 `getChunk(load=true)` 只要没命中 4 格缓存就挂一张，不管区块是否已加载。所以“全部”那列里本模组（以及所有模组）仍会因为普通读出现。第 4.5 条“排名不再出现本模组”应该看 “chunk not FULL” 那列；“全部”那列只能说明谁读得多。
- 第 6 段里的 174 处守卫还会在区块加载窗口内同步等待；本卡只修了 spark 点名的 6 处和 BE 扫描。
- Norden 远处弹着点第一次总是“估算”（以前会把区块同步加载出来）；观察者跳到未加载目标时这一 tick 不动，进入观战的提示仍会显示。
- 普查抽样在 `addTicket` 头部调用 `getChunkNow`（判断是否 FULL，每秒不超过 20 次），会写入原版 4 格缓存，属于只读副作用。
- 游戏内待验（4.5）：`/radar_chunks` 的外部来源排名、forced 来源与区域；Norden、EMALS、轮式载具、观察者、跟踪雷达在已加载区域行为不变。
