# BL-3 登机梯蹭边回弹 · MS-1 船坞付费复制刷物品

- 状态：待审（编译通过；替身测试通过；游戏待验）
- 来源：
  - BL-3：用户 2026-10-27："radaraddon:boarding_ladder 玩家上下的时候稍微蹭到两侧就会让视角抽搐 或者玩家位置回弹"。
  - MS-1：同日玩家反馈："myship 能保存动力臂持有物品的数据，然后花钱放出来动力臂包含保存的物品"（可刷物品）。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`integrate-20261014@2411c56e`｜分支：`fix/boom-observer-cam`（续），合入 `integrate-20261014`。
- 部署：本卡不部署；由 Grok 4.6 从整合线部署。协议、存档键、注册 ID 不变。
- 经验：[可站立实体](../../../工作经验/lessons/standable-entity-parts.md)（BL-3 段）、[船坞复制剥物品](../../../工作经验/lessons/shipyard-copy-strip.md)。

## 1 目标
- 登机梯上下、蹭到台阶或护栏边时不再回弹，视角不再抽。
- 付费复制出的船（保险理赔、设计局下单、蓝图导入）不再带出任何物品，包括 Create 机械臂手里的东西。

## 2 已证事实
- **BL-3**：
  - 登机梯由很多小碰撞格组成，两端各自按 `BoardingLadderGeometry.worldBox(位置, 朝向)` 生成。
  - 服务端收到玩家移动后，用自己的格子检查新位置（vanilla `ServerGamePacketListenerImpl.isPlayerCollidingWithAnythingNew`，盒子缩 1e-5），出现新的重叠就把玩家传送回去：回弹，视角跳动。
  - 实体朝向在添加包和移动包里是一个字节 `floor(yaw*256/360)`，客户端得到 `b*360/256`；位置差量按 1/4096 格编码（`VecDeltaCodec`）。
  - 服务端用玩家朝向放置（任意 float），推动时也逐 tick 转任意角度。测试里 4000 个随机姿态，两端格子最大相差 **0.0298 格**，是容差的 3000 倍。
  - 客户端插值最后一步 `a+(b-a)` 也不一定恰好等于 `b`。
- **MS-1**：
  - 入库和出库（`captureKeepItems`/`deployKeepItems`）是搬运：原船删除、库条目删除，保留物品是对的。
  - 保险理赔（`BlueprintInventoryStrip.freezeEmpty`）、设计局（`DesignBureauOps` → `BlueprintImportScan.sanitize`）、蓝图导入（`sanitize`）每次都新造一份，靠 `BlueprintInventoryStrip` 剥物品。
  - 它只按键名剥（`items`/`inv`/`tanks`…），Create 机械臂的 `HeldItem` 不在名单里，所以每份付费副本的机械臂都拿着入库时的物品。
  - 同样漏网：置物台、机械手、排液器的 `HeldItem`，置物台 `OutputBuffer`/`IncomingItems`，机械手 `Overflow`，溜槽 `Item`，讲台 `Book`，唱片机 `RecordItem`，Copycat 消耗的方块 `Item`，本模组弹库的 `Hoisted`。

## 3 设计（已实现）
- **BL-3**：
  - `BoardingLadderGeometry.netYaw`：朝向贴到 1/256 圈，范围 [-180, 180)，正好一个字节。
  - `netPos`：位置贴到 1/4096 格；y 向上取，不会陷进地面。
  - 服务端每次 `serverMove` 之后调用 `snapToNet()`；`BoardingLadderItem` 放置时就用贴好的位置和朝向，所以添加包从一开始就对齐。
  - 客户端 `clientMove` 最后一步直接设为目标位置和朝向。
- **MS-1** `BlueprintInventoryStrip`：
  - 新增 `isItemStack`（`id` 字符串 + `Count` 数字）：这种复合标签不论在哪个键、哪一层、是否在列表里，一律剥掉。
  - `isItemWrapperKey`：`HeldItem`/`OutputBuffer`/`IncomingItems`/`Overflow`/`Book`/`RecordItem`/`Hoisted` 在值是复合或列表时整键删除；同名的布尔值不动。
  - `isGhostConfig`：保留 Create 过滤槽 `Filter` 和无线红石 `FrequencyFirst/Last`；但过滤槽里放的是真过滤器物品（`create:*filter`）时照样剥。
  - 原有键名规则和 `isItemHandler` 不变。
- **明确不做**：
  - 不动入库、出库、市场成交（都是搬运）；
  - 不加 mixin 放宽服务端移动检查；
  - 不改登机梯升降时的携带逻辑（见第 7 段）。

## 4 验收
- 4.1 `test_boarding_ladder.py` ALL PASS：
  - 4000 个随机姿态经过 vanilla 线编码后，两端格子**完全相等**；不贴网格时最多差 0.0298 格（旧行为）。
  - 朝向贴 1/256 圈，y 向上取。
  - 结构检查：服务端每次移动后贴网格、放置即贴网格、客户端最后一步精确落位。
- 4.2 `test_ew07_magazine.py` PASS 46：
  - 机械臂 `HeldItem` 被剥，`Phase`/`InteractionPoints` 保留；
  - 顶层、嵌套、列表中的堆叠都被剥，非堆叠项保留；
  - 置物台包装、书、唱片整键删除，同名布尔值保留；
  - 幽灵过滤器和频率保留，真过滤器物品被剥。
- 4.3 旧代码反例：旧剥离器在"机械臂 HeldItem"一条失败；旧几何在 `rawWorst` 断言下最多差 0.0298 格。
- 游戏内检查：
  1. 登机梯随意朝向放置，推着转几圈再停下，上下台阶贴边走、蹭护栏，不回弹、视角不跳；专用服里同样检查。
  2. 船上机械臂手里拿着物品时入库，投保后理赔，副本的机械臂手里为空。设计局下单同样为空。
  3. 正常入库再出库，物品照常保留。
  4. 副本里 Copycat 外观不变。

## 5 自检
- [x] 推送并合入整合线（见第 6 段）
- [x] 编译：Forge 类路径 javac，改动的 4 个文件 0 错误
- [x] 测试：上述两个通过；`test_ds_v2_exchange`/`test_ds_v2_gap_review` 失败，但在 10-26 基线失败清单内
- [x] 旧代码反例失败
- [x] 协议、存档键、注册 ID 未改

## 6 结果
编译通过、替身测试通过；**游戏未验**。提交见分支历史（`fix/boom-observer-cam`，已合入 `integrate-20261014`）。

## 7 风险与未知
- 登机梯升降过程中，客户端的高度晚服务端一拍到达，服务端也会直接移动站在上面的玩家（`carry`）。升降时仍可能偶尔回弹，本卡未改，需实机确认。
- 其他模组若把配置存成 ItemStack 形状（Filter 以外），付费副本里会丢这项设置；不会刷物品。
- 副本里的 Copycat 拆下时不再退还材料方块（原本就是复制出来的）。
