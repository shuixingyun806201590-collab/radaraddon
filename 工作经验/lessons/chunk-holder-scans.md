# 区块系统开销：全表扫描、c2me toDrop、CBC 同步加载

- 状态：编译通过、替身测试通过；游戏待验（日志 `[ChunkIndex] on:`）
- 适用：Forge 1.20.1、VS 2.3、c2me；spark w3zWH1LOrx（10-27，41 分钟 4 人）
- 检索词：`getNow` `includeAccessibleChunks` `postTick` `isChunkToRemove` `LongHashSet` `TreeNode` `getChunkBlocking` `PartialBlockDamageManager`

## 事实
1. 每张票外圈有 11 级未加载 holder。tickChunks（经 c2me includeAccessibleChunks）和 VS postTick 每 tick 对全部 holder 调 getNow：7.7%+7.6%。
2. c2me 把 `ChunkMap.toDrop` 换成装箱 `HashSet<Long>`：区块键 hashCode=x^z，桶变树。票传播每读一个邻居问一次，占 4.7%。
3. CBC 5.8 每 20 tick 对每条裂纹 `getChunkAt(pos)`：未加载块同步加载（1.24%，全在 park），一 tick 后又卸，循环。
4. TAOV `AiBoundFakePlayer` 每 tick `ServerChunkCache.move`，按真玩家挂视距票（未改，见任务卡第 7 段）。

## 修法（都有自检、出错永久回退、`-D…=false` 开关）
- `ChunkHolderIndex`：在 `ChunkHolder.updateFutures` 末尾记录已加载/在 tick 的 holder（三个 future 只在这里和构造里赋值）。getChunks 用 StackWalker 认出上面两个调用者，只返回索引里的 holder；前 64 次每次、之后每 256 次核对全表，漏一个就关。
- `ChunkDropFast`：toDrop 只含"holder 等级超过 MAX_LEVEL"的位置；无 holder 或等级在加载范围内直接答 false。前 65536 次及之后每 1024 次交给集合比对。
- `CbcDamageUnloaded`：CBC tick 前取出未加载块的裂纹，按 CBC 速率（每秒 3）愈合，tick 后放回；全部未加载就跳过 CBC 的 tick。
- 另外：`AiWreckSite` 块包围盒；`LoadedChunkScan` 走索引；AiFarKeep 跟随/前导票留 1 格滞回。

## 不要做
- 不要按票等级建索引：等级先变、future 后变，中间有窗口。
- CBC 未加载裂纹不能直接删（等于瞬间修好），也不能只暂停不愈合（删船后永远留着）。
- 索引不能不核对就信：c2me 改过的地方看不到源码。

## 验证
`test_chunk_index.py` 41 项（含两个变异：漏记 holder、toDrop 分歧）；`test_ai_terrain_tickets.py` 22 项。实机：日志有 `[ChunkIndex] on`，无 `[ChunkIndex]`/`[ChunkDropFast]`/`[CbcDamageUnloaded]` WARN；再录 spark 看 getNow、LongHashSet、getChunkBlocking。

## spark OrwYZ1kC28（11-01，最后 10 分钟 TPS 6–13）
- 33% 是控制学摄像头测距射线进未加载区块 → `getChunkBlocking` 同步加载/生成。`MixinCameraClipLoadedChunks` 服务端截到首个未加载区块前（DDA+`getChunkNow`），没命中按原终点 MISS。
- 机械臂模拟塞炮座 3.7%：`MountReload` 20 tick 拒收缓存（只缓存模拟、仅服务端）。`test_perf_spark_1101.py`；编译/实机待验。
