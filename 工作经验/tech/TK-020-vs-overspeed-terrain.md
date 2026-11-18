# TK-020 VS 船高速（≥40 m/s）撞“未进物理的地形”与区块负担

- 状态：VSPEED-1 停止未合线（用户 11-18 交给 VSPEED-2，“不靠限速”的技术方案）；本卡的根因、不变量、无效试法仍适用｜首次：2026-11-17｜最近复发：—｜耗时：约 1 天（基线 / 原型 / 实现 / 3 轮验收，容器真 VS）
- 关键词：VS 超速 100m/s 250m/s 越快越卡 服务器 TPS 物理 TPS 区块加载 慢动作 撞墙 清速 未加载 实心 getUnloadedLodSolidBlockState 视距票 节流 ChunkTaskPriorityQueue maxTasks 4 C2ME notickvd 走廊票 radaraddon_vs_lane 软限速 OverspeedGuard VsOverspeedInducer /radar_overspeed radaraddon-overspeed.toml
- 牵涉模块：`vs2/Overspeed*`、`vs2/VsOverspeedInducer`、`vs2/VsPhysics`（speedLimit 等）、原版 `DistanceManager`/`ChunkMap`、VS `MixinServerLevel.postTick`、Krunch 原生库、C2ME notickvd
- 相关任务卡 / 经验：[VSPEED-1](../../docs/ai/tasks/2026-11-17-vspeed1-overspeed-chunks.md)（证据、基线、验收全表）、[TK-017](TK-017-real-game-test-in-container.md)（测法）、[ai-terrain-tickets](../lessons/ai-terrain-tickets.md)

## 症状
用户：“vs 实体超速（100 m/s 以上）导致的区块加载负担，最终服务器 TPS 和物理 TPS 同步降低”“速度越快越卡，很多玩家开到 250 m/s”。容器实测：目标 100–400 m/s 的船在新地形上实际只有 21–33 m/s，每 120 s 撞“看不见的墙” 168–773 次（逐物理步速度骤降 > 20 m/s），服务器本身 MSPT 17–27；载体若真按设定速度走（tp 对照），原版自己 TPS 掉到 0.4–0.7（不装 VS 也一样）。

## 根因（反编译 + 容器实测）
1. VS 2.3 `MixinServerLevel.postTick` 只把 `ChunkHolder.getTickingChunkFuture()`（SRG `m_140026_`）已完成、且是 `DistanceManager.tickets`（`f_140761_`）键的区块转成物理地形；物理里没有的区块，Krunch 按实心处理（`libKrunchJni64.so` 有 `getUnloadedLodSolidBlockState`）→ 船头压到区块边界被一步清速。
2. 原版玩家视距票经 `ChunkTaskPriorityQueueSorter(..., 4)`：整个维度同时最多 4 个玩家区块在途，到 FULL 才释放；与核数无关。C2ME notickvd 换成 `maxConcurrentChunkLoads`（默认 = 并行度 + 1）。
3. 载体真高速时主线程：`ChunkMap.processUnloads → ChunkSerializer.write` 34%、Forge `Entity.setPosRaw → getChunk → managedBlock`（进到未加载区块就同步加载）29%、`DistanceManager.runAllUpdates` 21%（spark，tp 250）。
4. 新地形的速度有硬上限：在 tick 要求邻居 FULL，走廊每前进 16 m 至少新生成约 3 列；本机（4 核）约 15 块/s → 约 40 m/s。只能靠核数或预生成提高。

## 不变量（以后改代码不能破坏）
- 让 VS 收某块地形：该块要 ticking（等级 ≤ 32，区域票半径 ≥ 1）**且**在票表里有键；半径 0 票只到 FULL，VS 不收。
- 走廊覆盖船体水平投影（外扩 2 m + 半个采样步）扫过的**每一列**，不能只按中心线。
- 就绪判断与 VS 条件一致（ticking future + 票键），并在**整条走廊**上每 tick 计时 `bakeTicks`。
- 快照参照点与物理线程同一个点：tick 变换的 `positionInWorld`（质心），不是包围盒中心。
- 限速只对有真玩家（PlayerList，含座椅骑乘链 / VS 骑乘）的船；不管 AI 机（`AiFarKeep.holdsChunksFor`）与无人船（否则半径 1 票让无人船一路飞一路生成世界）。
- 新票受“在途上限”（每船 + 全局，全局要扣掉本船自己的在途）约束，由近到远延伸；不能一次挂满长走廊（ai-terrain-tickets）。
- 施力：业务只经 `VsPhysics.speedLimit / clearSpeedLimit`；物理线程施力器对 NaN 不施力。

## 无效试法
- 半径 0 走廊票（p1）：前方 FULL 18 块，进 VS 只 1.6 块，无收益。
- 只挂中心一列（s-w0）：船侧贴区块边界 → 侧列不进 VS，仍撞墙 509 次。
- 只给“第一个未就绪块之前”的区块计时（q-gov）：就绪距离每 10 tick 才推进一块，船被压到 10 m/s。
- 全局在途上限不扣本船在途（fix-250-cap12）：单船在途 16 > 全局 12，上限形同虚设。
- 把在途上限放到 24、bake 6（fix3-cap24-bake6）：回程 177 m/s，但出现 TPS 14.3 的低谷；默认不采用。
- Mixin 调大原版的 4、把未就绪区块当空气：见 VSPEED-1 3.0 否决理由。

## 回归保护
- `tools/ai/test_vspeed_overspeed.py`：走廊覆盖（含 s-w0 反例）、room 保守 / 快照外不就绪 / 参照点、在途公式、源码契约（无 Mixin、钉哈希类不变、默认关、全局上限扣本船）。
- 容器：`tools/ai/vspeed/realvs/`（`build.sh FIX=1` 编真源码；`run.sh` 场景参数见文件头；`summarize.py` 汇总；`tools/ai/vspeed/spark_tree.py` 读 spark 调用树）。
- 实机：`/radar_overspeed`（速度、允许速度、就绪距离、票 / 在途、限速占比、撞墙 / s、最大净减速）。

## 复发记录
无。
