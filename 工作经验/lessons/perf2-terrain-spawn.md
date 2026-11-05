# 战役生成器高度缓存与 TAOV 刷船尖峰

- 状态：离线台通过（42 项含 10 个变异），未编译、实机待验
- 适用：Forge 1.20.1、TAOV、campaign + ai/ship；2026-10-30，卡 [PERF2](../../docs/ai/tasks/2026-10-30-perf2-terrain-taov-spawn.md)
- 检索词：`genHeight` `seaFloor` `ShipDepth` `GEN_CACHE` `clear()` `repairFullChunk` `Campaign tick 1400 ms` `deferred 0`
- 来源：用户 10-30 spark（318 s，genHeight 3.7%）与 latest.log

## 事实与根因
1. 舰船海图只问 8 m 格心，`ShipDepth` 已按格记住；它下面的 `genHeight` 4 格 memo 对舰船命中≈0，只多存一份、把飞机/路网键挤出。两层都是"满了整表 clear"，不分维度。
2. 真正的主线程成本是生成器探针本身（每 tick 全服 ≤24）；舰船探针还占飞机的每 tick 2 次额度（同一计数）。
3. 刷船 1.4 s：`CampaignBudget.take` 是准入，本 tick 第一件重活总放行；那一次就是 TAOV 建整船，日志 `deferred 0` 是对的。叠加来自：编队僚机不问预算、大船后 20 tick 下一轮落在追帧期。

## 修复与无效尝试
- `ShipDepthBook`：16×16 格区域数组 + LRU；超额格投给工作线程（RD-1 同款门控、自建生成器），答案到了**仍占额度**才变已知 → 海图逐 tick 与旧版一致，只是探针变读内存；前 64 个答案对活生成器自检。`CampaignHeightMemo`：两代开放寻址、每世界一个。
- 舰船探针仍调用 `chargeProbe`：不这样飞机会多拿额度，行为就变了。
- `CampaignSpawnPace`：大船只做 fresh tick 第一件重活、之后本 tick 不再刷、其它重活 hold `T/50ms` tick、下次生成冷却 +20 tick；顺序不变。
- 不要：把工作线程答案不占额度直接给海图（更快但改舰船行为）；降低 24 次额度；在调度层拆 `repairFullChunk`（做不到）；预建同蓝图池船（未证实会复用，改物理负载）。

## 下次如何验证
1. `python tools/ai/test_perf2_terrain_spawn.py` 全过（`--no-mutations` 可快跑）。
2. 实机 spark 同场景：`genHeight`/`seaFloor` 降、`ShipDepthWorker` 线程出现；无 `[ShipDepth] worker probe … worker off`。
3. 刷大船：日志 `Campaign spawn of … took N ms in TAOV`；之后不再紧接第二个 >500 ms 战役 tick；看 `repairFullChunk` 子节点决定能否预热船坞区块。

## PERF-3（10-30 第二份 spark，TPS 12、单 tick 3.5 s）
`CampaignVehicles.ensure` 占服务端线程 32%：节点 200–800 格内无干地 → `add()` 一个车都放不下 → 每秒重来，每次 ~900 条噪声柱（随机点不命中缓存）。修：失败后按节点退避 60 s 起倍增到 20 min，重试时 `spot` 最多 64 次探针；首次尝试不变。`test_campaign_ensure_backoff.py`。

## 定位入口
`ai/ship/ShipDepth*.java`、`campaign/CampaignTerrain.java` genHeight、`campaign/CampaignHeightMemo.java`、`campaign/CampaignSpawnPace.java`、`CampaignBodies.schedule/materialize`、`CampaignBudget.spike`。
