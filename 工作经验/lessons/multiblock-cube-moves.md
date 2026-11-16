# 多格方块被 VS 建船吃掉 / 被 Create 拒搬

- 状态：已验证（容器真 Forge 47.2.0 + Create 0.5.1.j + VS 2.3.0-beta.10）
- 适用范围：一个物品放出多格、拆一格要整体消失的方块（LIMB-2 大铰链；同类：任何 n×n×n 结构块）。最后核验 2026-11-16
- 检索词：多方块、连带拆除、onRemove、isMoving、VS 建船丢方块、createNewShipWithBlocks、PushReaction.BLOCK、isMovementAllowed
- 来源：[LIMB-2](../../docs/ai/tasks/2026-11-16-limb2-hinges.md) 第 2、6 段

## 事实与根因
- **VS 建船**按格搬：先在船坞放，再把原格清掉，清的时候**不带** `UPDATE_MOVE_BY_PISTON`（64），方块收到 `onRemove(..., isMoving=false)`。在 `onRemove` 里做“拆一格整块消失”，搬第一格就把同块其余还没搬的格删掉（2x2 每块丢 7/8）。Create 结构搬运的清格 / 放回 flags 是 122 / 67，都含 64，`isMoving=true`。
- **Create** `BlockMovementChecks.isMovementAllowed`：推动反应为 `BLOCK` 的方块不许搬。想用 `PushReaction.BLOCK` 防活塞拆散多格方块，结果 Create 结构（机械肢 / 吊机部件）也搬不动它。

## 修复与无效尝试
- 连带拆除只放在 `playerWillDestroy`（玩家拆）和 `onBlockExploded`（爆炸）；不覆写 `onRemove`。其它移除（VS 建船、Create、命令、活塞）都不连带，残缺的立方体由使用它的地方（肢体组装）报错。
- 掉落：只有 0 号格的战利品表掉物品；生存玩家拆别的格时替他 `destroyBlock(0 号格, true, player)`，创造不掉；爆炸同理，最多 1 个。
- 无效：`onRemove` 里判 `isMoving`（VS 不置这个标志）；`PushReaction.BLOCK`（Create 拒搬）。

## 下次如何验证
- `tools/ai/limb/realgame/` 跑一轮：F 场景（船上 2x2 肢体组装 / 弯曲 / 放回）、E 场景（物品放置、生存 / 创造拆、爆炸）全过。

## 定位入口
`limb/LimbHingeBlock`（`playerWillDestroy`、`onBlockExploded`、`removeRest`）。
