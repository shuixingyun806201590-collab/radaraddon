# C3 旧 AGM 飞行区块票

- 类型：**代码**（基线数据来自 [G2](2026-10-14-cr-g2-chunk-baseline.md)）｜优先：高｜状态：审查通过｜owner：Grok｜reviewer：Claude｜运行待验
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

## 审查结论（2026-10-14 Claude，静态审查，未运行）
**结论：驳回。**
- 提交 `338a202`（分支 `cr-half-g5-c7-c3-c10`，基线 `78bab59`）**编译不过**：`AiMissileDbg` 已删但 `ai/AiMissileShip.java:94-96,109,177,196,232`、`deadlystrike/DsMissileShipAirframe.java:66-72` 仍调用；`MunitionEvents.java:58` 引用分支内不存在的 `MunitionSalvoOps`。“compileJava 过/已部署”来自本机未提交工作区，不能作验收依据。
- 返修前先合 main（与 main 在 `MissileGuidanceSystem`/`DsFireGate`/`MunitionRuntime`/`CloseMissileCommand`/`GlideBombGuidance` 有代码冲突），每张卡单独提交，用提交本身构建再取证。
- 回归：`WeaponFlightTicketMath.MISSILE_MIN = 1`，水平速度为 0 时半径 1；同仓 `WeaponFlightChunkSupport.java:61` 注释明确“禁止改成 1（level 32 只 block-tick，弹会冻在空中）”。僚机/垂发远离玩家会冻住，导弹 40 tick 后被 discard。`test_c3_flight_radius.py` 把 `radius(0,0,false)==1` 写成断言，须改。速度 ≤16 时半径 2 也比原来的 4 少了 entity-tick 圈。
- P0 诊断失真：`WeaponFlightChunkSupport.java:151` 用 `radius <= BOMB_RADIUS` 判航弹，低速导弹被计为航弹。
- 先加新票、延迟摘旧票的实现本身无泄漏，可保留。

## 返修（2026-10-14，未验收）
合入 `origin/main` `5d68e7c` 后在 `cr-rework-half` 单独提交本卡。

- `WeaponFlightTicketMath.MISSILE_MIN=2`；`ceil(|v|/16)+1` clamp `[2,4]`；航弹仍 2。
- `test_c3_flight_radius.py`：`radius(0,0,false)==2`（PASS 7）。
- `/radar_munition status` 用 `WeaponFlightTrack.bombLike` 计航弹，不用 `radius<=2`。
- 产物 **58021078** SHA256 `E50436C6FB9738D0D7140CFE4FFDD9267ED1346B47C0D51BBFD221C4BD315261`；协议 **353**。MSPT 仍交 G2，运行待验。不写已验收。

## 二次审查（2026-10-14 Claude，分支仍停 `dba501c`）
**通过**，可合 main。运行仍待验。本卡提交 `51a6ce4`。
