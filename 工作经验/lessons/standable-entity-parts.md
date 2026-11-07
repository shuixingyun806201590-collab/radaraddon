# 玩家能站上去的实体：Forge 多部件碰撞 + 飞行踢出

- 状态：已实现（BL-1 登机梯），真实 Forge 编译过；游戏内待验
- 适用范围：要让玩家踩、又不能挡 VS 船的东西（登机梯、可移动平台）；2026-10-26
- 检索词：`实体碰撞箱` `站在实体上` `PartEntity` `isMultipartEntity` `canBeCollidedWith` `Flying is not enabled` `aboveGroundTickCount`

## 事实（Forge 1.20.1-47.2.0 javap）
- 方块会挡 VS 船；VS 船之间会互撞。实体不参加 VS 船的物理碰撞，适合"贴着飞机放、不挡滑行"的道具。
- `canBeCollidedWith()` 为真的实体，其包围盒对其他实体是实心的（船/潜影贝），可走 0.6 格台阶。一个实体只有一个轴对齐盒，要台阶形就用多部件。
- `Level.getEntities(Entity, AABB, Predicate)` 会**遍历全维度** `getPartEntities()`，按部件自己的盒相交：部件离父实体多远都能被碰到（不依赖分区）。部件在双端跟踪开始时由 `isMultipartEntity()/getParts()` 登记；交互包用 `getEntityOrPart(id)`，所以部件 id 必须双端一致：父实体在构造时 `setId(ENTITY_COUNTER.getAndAdd(n+1)+1)`，`setId` 里给部件 `id+1+i`（同末影龙）。
- 转向任意角度：部件用小格（≤0.5），取旋转后的外接盒，形状不失真。
- 升降时站在上面的人：按格的位移 `move(MoverType.SHULKER, d)`，双端都做（同潜影贝盖子）。
- **飞行踢出**：`noBlocksAround` 只看方块，站在离地实体上 4 s 会被未开 allow-flight 的专用服踢。站立时清零 `ServerGamePacketListenerImpl.aboveGroundTickCount`（SRG `f_9737_`，`ObfuscationReflectionHelper`）。

- **交互分区**（BL-2）：按住使用键每 4 tick 重发一次实体交互 → 切换类操作要按玩家去抖（8 tick）。多部件实体推着走时，玩家视线先碰到离自己最近的部件，"松手"不能只认某一种部件：推行者点任意部件都松手。

- **双端碰撞格必须完全一致**（BL-3，用户 10-27："稍微蹭到两侧就会让视角抽搐 或者玩家位置回弹"）：
  - 服务端会用自己的格子重算玩家这一步（`isPlayerCollidingWithAnythingNew`，容差 1e-5），出现新的重叠就把玩家拉回去。
  - 实体朝向在网络上按字节（1/256 圈）传，位置按 1/4096 格传。服务端用任意 float 朝向时，两端格子能差 0.03 格，所以蹭边或踏上下一级就会回弹。
  - 修法：服务端把朝向和位置都贴到网络网格上（`BoardingLadderGeometry.netYaw/netPos`，y 向上取），放置时就贴好；客户端插值最后一步直接落到目标值。

- **部件多时不进 Forge 全局部件表**（BL-4）：见 [登机梯部件索引](ladder-part-index.md)。

## 无效/不选
- 方块平台：挡 VS 飞机；VS 小船：与飞机互撞、改高度要重组。

## 验证
`python tools/ai/test_boarding_ladder.py`；任务卡 [BL-1](../../docs/ai/tasks/2026-10-26-boarding-ladder.md) 第 4 段游戏项。
