# EVENT 一票、租约按 owner 索引、等待会过期

- 状态：替身已验 / 游戏压测 **运行待验**（G1/G2）
- 适用范围：逻辑弹药 `MunitionRuntime` + `AmmoChunkLeases`；2026-10-14
- 检索词：`EVENT` 169 租约 `MAX_ACTIVE` 等待永不过期 kind==3 owns
- 来源：[C2](../../docs/ai/tasks/archive/2026-10-14-cr-c2-munition-leases.md)

## 事实与根因
半径 96 的爆炸曾对每个区块各加一张 `EVENT(2,true)` 票（最多 169 张）。`release(COLLISION)` 扫全表。等待中的逻辑弹不涨寿命，永不过期。实体推进只认 kind 3 `owns`。

## 修复
落点一张票，`addRegionTicket` 距离 `ceil(r/16)`。提交前仍等 **eventRadius 覆盖到的全部区块** `getChunkNow`（飞行段 `requiredChunks` 一并等），超时才降级计数，爆炸半径数值不变。`byOwner` 索引；无 COLLISION 键则 `release` 直接返回。非 EVENT 等待 200 tick 隔离；EVENT 40 tick 按已加载部分结算。推进守卫改 `MunitionRuntime.managed`。空闲按维度 `discard(level)`；全局 `setEnabled(false)` 仅停服。预测服务冻结未接线。
