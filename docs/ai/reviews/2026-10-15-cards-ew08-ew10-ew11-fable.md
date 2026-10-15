# 审卡记录：EW-08 / EW-10 / EW-11（Fable 5.1，2026-10-15）

按 [REVIEW](../REVIEW.md) 审卡。事实核对：`integrate-20261014@b1008b4` 本地 worktree；C4 分支 `origin/cr-c4-destruction-perf`（`93fb45e`，头现为 `b420f09`）；整合线现头的 `merge-tree`。

## 结论
| 卡 | 结论 | 要改什么 |
|---|---|---|
| [EW-08 C4 合并](../tasks/2026-10-15-ew08-c4-merge.md) | **通过，可开工**（作者改一句，不复审） | C4 分支在 `93fb45e` 之后又多了 `b420f09`「Test C4 overlapping blasts with a real two-job queue」（只改测试，把 R1 的纯函数用例换成真实双任务队列）。第 3 段合并方法写明：一并 `cherry-pick -n b420f09`，F1 改写 `heldBack` 时吸收它的队列用例，不另留 `waitForEarlierOverlap` 断言 |
| [EW-10 弹药压测](../tasks/2026-10-15-ew10-munition-stress.md) | **通过，可开工** | 无 |
| [EW-11 对战基准](../tasks/2026-10-15-ew11-ai-benchmark.md) | **通过，可开工** | 无（W3 卡由我改成只加场景，已在 W3 卡头登记） |

## 已核事实
**EW-08**
- 整合线 `b1008b4`：`WeaponDestructionService.java:156-157` `SHIP_WAIT_TICKS=100`/`shipWaitOver`；`:307-308` `unload` 里 `reportBlocks`；`:322-325` `blockChanged` 遍历全部服务/任务/域；`:348` `job.step` 无 try；`:351-352` 完成分支 `trace` + `reportBlocks`；`:416` `load` 入口。`DestructionJob.java:111` 整格命中；`DestructionShipIndex.java:21` 无包围盒不进候选；`WarheadDestructionProfile.java:13` 固定 1536。
- C4 `93fb45e`：`DestructionSchedule.raysForRadius/evenClamp/throttleRays/boxesOverlap/shipWaitExpired`（`:15-46`）；`WDS:109` 节流、`:333` 索引、`:354/:381-391` `heldBack`（`waitForEarlierOverlap(false,true,…)` 前两参写死，与卡 R1 所述一致）、`:359` `catch(Exception)`、`:366` 等待挪队尾、`:395` 停服 `INDEX.clear()`、`:406-414` 未知 schema 原样回存 + `pendingContacts` 重登；`DJ:28` `shipWaits`、`:140-164` schema 2 保存。
- merge-base `fb3ab8c`；对整合线现头冲突 4 个文件：`AGENTS_HANDOFF.md`、`DestructionJob.java`、`WeaponDestructionService.java`、`test_weapon_destruction.py`，与卡一致。
- 准入"EW-03 通过"与 PL-001 #8 依赖 #3 一致；R5 不能降级已写进 EW-02 第 7 段。

**EW-10**
- `MunitionEvents.java:37-48` 只有 `status/reset_metrics/prototype_on/prototype_off`；`:24-30` 卸载/停服清理。`338a202` 的 `MunitionEvents.java:58` 引用过 `MunitionSalvoOps`，类从未入库。
- `MunitionSavedData`：`records` 是**运行时活表**（`MunitionRuntime.records()` 返回 `data.records.values()`），`save()` 只过滤 `!terminated`；`unread` 公开；`enabled` 默认 false。所以设计 C 在 `ServerStoppingEvent` 读 `records` 读到的是内存态，与存盘内容只差"未终止"过滤，卡写法成立。`MunitionCodec.VERSION=3`、读档 `generation+1`（`:82-84`）。
- `MunitionRuntime.java:80-85` 接管条件（`enabled()`、`tickCount<=1`、在目录里）；`:31-32` 等待上限；`:38-43`。`MunitionServerTiming` 字段私有、只量 tick 事件区间；`MunitionMetrics` 公开字段；`AmmoChunkLeases.MAX_ACTIVE=512`、`MAX_ADDS_PER_TICK=8`、`pending/active/rejected` 都在。
- 设计 A"`enabled()` 为假只拒绝不打开、失败带堆栈"正是 EW-07 D5/D6 要的两条，已定项写明。

**EW-11**
- `ShipDamageEvent`/`ShipLostEvent` 字段、`ShipDamageKind`、`ShipLostReason` 与卡一致；`WeaponDestructionService.java:393` `blocks`、`VS2ShipOps.java:71` `lost`。`TacticalWing.team`：比赛中用竞技场席位，否则 `IffRegistry`；`ArenaTeamRegistry.isActive()`。`BvrAirGhost.isPiloted :30`、`tickFromAiBase :34`。`StrikeInterceptOps`：`spawnVehicleFromUnit :417`、`refreshPools :459`、`isMissileUnit :483`、`blackboard :494`、`taov() :544-548`。`TaovAiBridge.forceTeleportTo :270`、`setShipStatic :312`、`looksLikeAircraft :328`、`release :431`。`ArenaConfig` 2000/107/`arena_sea`/100 tick。`FighterAirPilot` 无公开目标读取；`TargetReservations.holders :53`。`75ba113` 把 C8/C9 合进整合线。
- `server.tickTimes` 在 1.20.1 官方映射里是 `MinecraftServer` 的公开 `long[100]`（调试界面用它画 tick 图），可用；执行者编译确认即可。

## 其他小记
- EW-08 验收 9 的本机性能对比要先跑 `b1008b4` 包、再跑本分支包：本分支写 schema 2 后那个测试世界不能再回旧包（卡第 7 段已写）。
- EW-10 `ServerStoppingEvent` 在 Forge 47 里于 `MinecraftServer.stopServer` 开头触发，先于 `saveAllChunks`、晚于最后一拍；卡第 7 段要执行者核实，写法正确。
- EW-11 与 N0 冲突点：`IffRegistry.set` 若 N0 加了参数，基准的两处调用跟着改；合并顺序不限。
- W3（Fable 写）第 0 步与 EW-11 重复，用户已定归 EW-11；W3 卡头已记"待按 EW-11 的场景格式改写第 3/4 段"，等 EW-11 合入后我改。
