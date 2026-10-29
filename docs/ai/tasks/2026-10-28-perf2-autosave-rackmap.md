# PERF-2 自动存档卡顿 + 挂架查表：spark kZXl54ZppQ 跟进

- 状态：待审（编译通过；替身测试通过；游戏待验）
- 来源：用户 2026-10-28 发 spark `https://spark.lucko.me/kZXl54ZppQ`："看看这次的报告"；看完分析后："都修了 推分支"。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`integrate-20261014@ec1042d8`｜分支：`perf/spark-kz`（只推分支，不合线、不部署）。
- 部署：协议、存档格式、注册 ID 不变；只改服务端行为；`mixins.radaraddon.json` 新增 1 项（common）。
- 前序：[PERF-1](2026-10-27-perf1-chunk-index.md)、[CZ-3](2026-10-28-cz3-ai-chunk-census.md)。经验：[服务端补丁](../../../工作经验/lessons/server-perf-patches.md)。

## 1 报告事实（54 分钟，2–5 人，Forge 47.3.32）
- TPS 全程约 20，mspt 中位约 10、平均 22；0 次 Full GC（上次 w3z 66 次），堆 6.6/14 GB。swap 仍用 22 GB，`ConcGCThreads=1` 未改。
- 已部署：PERF-1（`ChunkHolderIndex`）、BLAST-6（`DestructionBreaker`）、CZ-3 普查都在采样里。
- **每 5 分钟一次 1.0–1.55 s 卡顿 = 自动存档**（`MinecraftServer.saveEverything`，11 次共 12.2 s，与 mspt_max 尖峰窗口一一对应）。其中 `DimensionDataStorage.save` 9.1 s：`Deflater` 4.9 s、`CompoundTag` 写出 1.8 s，即 SavedData 压缩写盘。构建 tag 最慢的是本模组 `ShipYardSavedData`（200 ms）、VS `ShipSavedData`（160 ms）；哪个文件最大 spark 看不出（需 `world/data` 文件大小）。
- 主线程忙碌时间里本模组可直接省的：`RackLoadMap.nextBlock` 每次重新解析约 40 个 `RegistryObject`（每次分配）≈1.2%（机械臂/装弹逐块尝试）。

## 2 改动
- **`world/AsyncSavedData` + `mixin/perf/MixinSavedDataAsync`**：只接管 `com.yourname.radaraddon.` 下的 SavedData（33 个类）。服务端线程照 vanilla 构建 `{"data": save(), DataVersion}` 并 `copy()` 脱钩；压缩与写盘交给单个后台线程，先写 `xxx.dat.rtmp` 再原子替换。盘上内容与 vanilla 相同。
  - 服务器停止中（`!isRunning()`）或不在服务端线程：先等队列写完，再走 vanilla 同步保存，退出时不留未写数据；`ServerStoppedEvent` 再等一次。
  - 写失败：记日志，并在服务端线程把数据重新标脏，下次自动存档重试（vanilla 只记日志）。
  - 开关 `-Dradaraddon.asyncSavedData=false`。其他模组的 SavedData 不动。
- **`RackLoadMap.nextBlock`**：按（物品，方块）记忆答案（含"无"），原查表原样改名 `nextBlockUncached`。注册表冻结后答案不变。

## 3 看过但不改（理由）
- `ChunkHolderIndex.chunksFor` 0.8%：主要是遍历索引集合，这本身就是 PERF-1 的省法；`StackWalker` 判调用方 0.14%，换成 mixin 标志收益小、风险大于收益。
- 机载雷达 `OwnAirframe` 已按 40 tick 缓存；`SeenTerrainAtlas.freeze` 已按代数缓存，频繁重建是因为地形格每 tick 更新/过期。再减频会改变探测结果，不做。
- 控制区 `CampaignTerrain.genHeight` 0.76%：CZ-3 已定不改。

## 4 验收（不许删改）
- 4.1 `python tools/ai/test_perf2_saveddata.py` 全过（`--old` 失败）：真实 `AsyncSavedData` 在替身上：接管、立即清脏、晚写入且字节同 vanilla、无残留临时文件、快照脱钩（数据按引用交出的 NBT 被改也不影响）、停服/非服务端线程先等队列再交 vanilla、写失败重新标脏；`RackLoadMap` 记忆与原表 2 万次随机查询一致（含空），每对只解析一次。变体（去掉 copy、去掉停服等待）都被抓到。
- 4.2 游戏内（部署后，运行待验）：
  1. 再录 spark：自动存档那一刻的尖峰明显下降；`DimensionDataStorage.save` 下本模组 SavedData 不再有 `Deflater`。
  2. `world/data/` 下本模组 `.dat` 正常更新，无 `.rtmp` 残留；正常 `/stop` 后重进，船坞、战役、经济等数据都在。
  3. 日志无 `Could not save data … (async)`。
  4. 机械臂/装弹机给挂架装弹照常。

## 5 结果
- Forge classpath javac：`AsyncSavedData`、`MixinSavedDataAsync`、`RackLoadMap` 0 错误 0 警告（`-Xlint:all`）。
- `test_perf2_saveddata.py` 9/0（harness 15/0）；`--old` 1/8。

## 6 未做 / 风险
- 不知道最大的 SavedData 是否是本模组的。若是其他模组（VS、IE、BeyondDimensions…），本卡只能去掉我们那部分；请用户发 `world/data` 文件大小。
- 服务器设置建议同 CZ-3：清 swap、`ConcGCThreads` 2–3。

## 7 第二批（spark XdITLvbybL、5hSba3Tk3z，10-28；结果不变）
- **事实：** 7–8 人、7–8 万区块时，TPS 掉到 11–14，服务器 CPU 98% 忙。完整 GC 在约 4 分钟内从 10 次涨到 50 次（每次约 1.7 秒），堆已满。本模组可省的有两项：
  - `SeenTerrainAtlas.rebuildFreeze` 最高占忙碌时间的 5.2%。`pack(cx, cz)` 作为 Long 的哈希约等于 `cx ^ cz`，哈希桶退化成树链；重建时按排序后的键逐个回查，几乎全耗在 `TreeNode.find` 上。
  - `ChunkHolderIndex.chunksFor` 占 5.8%，其中遍历 `LongOpenHashSet`（要扫整张表）4.2%。
- **改动：**
  - `rebuildFreeze` 在同一遍里取键和高度，用 `SeenTerrainSort`（两数组同步快排）排序，不再回查。键、高度与原来逐位相同。
  - `ChunkHolderIndex` 的 full/ticking 改为 `DenseLongSet`（连续数组 + 位置表，删除时用末元素补位），按下标遍历。成员相同、顺序不同；调用方本来就不依赖顺序，原来的哈希顺序也是任意的。
- **验证：**
  - `tools/ai/test_perf2_iteration.py` 6/0：DenseLongSet 与 HashSet 在 20 万次随机操作下答案一致；排序正确；当前与基线的 `rebuildFreeze` 方法体在 30 个随机地图上输出逐位相同（含冲突键，最多 49152 格）。
  - `test_chunk_index.py` 41/0（夹具源码表已加入 DenseLongSet）。
  - Forge javac 编译：改动的 4 个类 0 错误 0 警告。
  - `test_radar_jam_consistency.py` 在基线上原本就编译失败（替身过期），与本次改动无关。
- **不改代码的主因（服主）：** 堆满后反复完整 GC 才是 TPS 11–14 的主因，需要加内存，或者先清掉占着 24 GB 的 swap；`ConcGCThreads` 改 2–3；视距 / c2me 不 tick 视距降低；再跑一次 `/spark heapsummary`。
