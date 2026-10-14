# C3 旧 AGM 飞行区块票

- 类型：**代码**（基线数据来自 [G2](2026-10-14-cr-g2-chunk-baseline.md)）｜优先：高｜状态：待返修｜owner：Grok（本会话 g5+c7+c3+c10）｜构建负责人：Grok｜reviewer：GPT 或 Claude
- 基线：main `b69fbb0`｜相关：[terrain-perf](2026-10-13-munition-terrain-perf-grok.md)、[AGM 总卡](2026-10-13-agm-complete-grok.md)

## 问题
- 用户截图里的区块加载，主要候选是旧 AGM 的 `WeaponFlightChunkSupport`：每枚弹 `RADIUS=4`（`:58`，炸弹 `BOMB_RADIUS=2` `:63`）forceTicks 票，跨区块时重新加票（约 `:461`、`:488`）。AGM 还没迁入 `MunitionTypes`。
- terrain-perf 卡要求“先 P0 基线再优化”，但交付的 P1（`ShipRayQuery` 一列区块缓存、`RadarSeaMask` 复用）没有测量，且给每格加了两次 ThreadLocal 查找（`ShipRayQuery.java:34-42`、`WorldShipRayClip.java:358`）。交接写“P1 已交”，易被理解成有效进展。

## 本轮只做
1. **P0 计数（先做）**：在 `WeaponFlightChunkSupport` 和 `AmmoChunkLeases` 加有界计数（当前票数、按用途/按弹种、每 tick 新增/释放、强制加载区块数），`/radar_munition status` 或现有诊断可读，默认开销可忽略。
2. 按 G2 的数据决定：AGM 半径从 4 降到能覆盖下一 tick 位移的最小值（速度/16 向上取整 +1）；跨区块改“新块先加、旧块延迟释放”而不是重建整片。
3. P1：拿到 G2 数据前在卡里标“未证实收益”；若 Spark 显示 ThreadLocal 有可见开销则回退。

## 验收
- 同场景（G2 定义）前后：AGM 相关票数、强加载区块数、MSPT p95 三项给出对比数字。
- AGM 飞行/命中行为不变（远距不在未加载区块里穿地、不丢目标）：交 G2 复测。
- 本机编译通过。

## 本轮交付（待返修，未打包）
- P0：`AmmoChunkLeases.report` + `WeaponFlightChunkSupport.report` 挂到 `/radar_munition status`。
- 半径：`WeaponFlightTicketMath.radius` = `clamp(ceil(|v|/16)+1, 1, 4)`，航弹 2。
- 跨块：先 `addRegionTicket` 新中心，旧票 `delayDropAt = now+1` 再摘。
- P1 ThreadLocal：**未证实收益**，未改 `ShipRayQuery`。
- MSPT 前后对比交 G2，**运行待验**。不迁 AGM 进 `MunitionTypes`。
- 替身：`python tools/ai/test_c3_flight_radius.py`。
