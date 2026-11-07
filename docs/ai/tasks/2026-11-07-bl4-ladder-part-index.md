# BL-4 登机梯部件不进 Forge 全局部件表（按范围查询）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审，待做
- 来源：紧急性能 bug。用户 11-07 正式服 spark k4o903l3G9：19–21 人，最后 6 分钟 TPS 掉到 10–13。
- 执行：Claude 云端子会话（派发人：整合会话）；允许替代：无
- 准入：能推送 GitHub。本容器不能编译游戏 jar，编译交 Grok。
- 审查：整合会话（session_01SwoeVDMmcxhb1tnsJRg9fP）
- 基线：integrate-20261014@8c2c4a05 ｜ 分支名：fix/ladder-part-index
- 部署：本卡不部署；合并整合线后由 Grok 4.6 构建部署
- 相关技术卡：已查，无。登机梯历史卡：2026-10-26-boarding-ladder.md、2026-10-27-bl3-ms1-ladder-shipyard.md
- 不许碰：登机梯碰撞小块的几何形状和数量（`BoardingLadderGeometry.cells`）；注册 ID；存档键；BL-3 的网络位姿对齐（`snapToNet`）

## 1 目标与玩家可见结果
现在每多放一架登机梯，全服所有实体都会变慢。修完后：
- 登机梯的成本只落在它附近的查询上，与远处的实体无关；
- 站立、行走、随梯升降、推行、右键、攻击这些行为都和现在完全一样。

## 2 已证事实
- **性能数据**（spark k4o903l3G9，最后 6 分钟，占主线程时间）：
  - `BoardingLadderEntity.tick` 11.4%，`ItemEntity.tick` 6.8%。
  - 两者的大头都是 `Level.getEntities(Entity,AABB,Predicate)` 里的 `Int2ObjectOpenHashMap$ValueIterator`，合计约 20%。
  - 服务器上有 14 架 `radaraddon:boarding_ladder`，每架 61 个部件（`BoardingLadderGeometry.CELLS = 15+4+28+8+6`），共 854 个 `PartEntity`。
- **Forge 1.20.1-47.2.0 的行为**（mapped jar 已 javap 确认）：
  - `Level.getEntities(Entity, AABB, Predicate)` 先做按范围的分区查询，然后对 `getPartEntities()` 返回的**整张表**逐个做 `p != except && p.getBoundingBox().intersects(box) && pred.test(p)`。
  - `Level.getEntities(EntityTypeTest, AABB, Predicate, List, int)` 同样会遍历 `getPartEntities()`。
  - 服务端这张表是 `ServerLevel.dragonParts`（`Int2ObjectMap<PartEntity<?>>`），在 `ServerLevel$EntityCallbacks.onTrackingStart/onTrackingEnd` 里按 `isMultipartEntity()` / `getParts()` 加入和移除；`ServerLevel.getEntityOrPart(int)` 通过它按 id 找部件，交互包靠这个。
  - 客户端是 `ClientLevel.partEntities`，同样由 `ClientLevel$EntityCallbacks.onTrackingStart/onTrackingEnd` 维护，`ClientLevel.getPartEntities()` 返回它。
  - 结论：每一次实体查询的代价 = 全维度部件数。掉落物、生物、梯子自己移动时做的碰撞检测（`Entity.collide → getEntityCollisions → getEntities`）全部受影响。客户端也是同样的逻辑。
- **本模组代码**：
  - `vehicle/ladder/BoardingLadderEntity.java:108,111`：`isMultipartEntity()=true`，`getParts()` 返回 61 个 `BoardingLadderPart`。
  - `BoardingLadderEntity.java:216`（carry）和 `:309` 自己会调用 `getEntities`。
  - `BoardingLadderPart.java:37,40,49,52`：部件负责 `canBeCollidedWith`、`isPickable`、`interact`、`hurt`。

## 3 设计（定死）
- **新顶层类 `vehicle/ladder/LadderPartIndex`**：按 Level 分开（服务端、客户端各一份），用 `WeakHashMap<Level, Store>` 或 Level 上的字段（mixin 加接口）。保存：
  - `Int2ObjectOpenHashMap<BoardingLadderPart> byId`；
  - 本维度在册的 `BoardingLadderEntity` 列表。数量很少，直接线性扫即可。
  - 每架梯子缓存整体包围盒：61 个 `boxes` 的并集，在 `placeParts` 末尾更新一次。
  - 方法：`add(ladder)`、`remove(ladder)`、`collect(level, except, box, predicate, out)`、`collectTyped(...)`、`part(level, id)`。
- **不让登机梯部件进 Forge 全局表**：
  - 新 mixin 作用于 `ServerLevel$EntityCallbacks.onTrackingStart/End` 和 `ClientLevel$EntityCallbacks.onTrackingStart/End`，用 targets 字符串，客户端那个放到 client 段。
  - 写法：对 `Int2ObjectMap.put/remove` 用 `@WrapWithCondition` 或 `@Redirect`，部件是 `BoardingLadderPart` 时跳过，改为由 `LadderPartIndex.add/remove(parent)` 登记。
  - 也可以在 HEAD 判断 `entity instanceof BoardingLadderEntity` 后自己登记，再让 Forge 循环跳过这些部件，二选一。必须做到：**表里一个登机梯部件都没有**。
  - 梯子本身照常进入原版的分区存储。
- **`Level.getEntities` 两个重载**：在 TAIL（或 return 前）调用 `LadderPartIndex.collect`。
  - 先用梯子的整体包围盒和查询框比较，相交了才逐个检查它的部件。
  - 条件与 Forge 原来的循环完全一致：`p != except`、`p.getBoundingBox().intersects(box)`、`predicate.test(p)`；带类型的重载还要过 `EntityTypeTest.tryCast`，并遵守 `limit`，达到上限就停。
  - 部件追加在结果末尾，与 Forge 的顺序一致。
- **`ServerLevel.getEntityOrPart(int)`**：返回 null 时查 `LadderPartIndex.part(level, id)`。
  - 客户端交互走 `getEntities` 拾取后发部件 id，服务端靠这一步找到部件，右键和攻击才能保持。
  - 同时 grep 客户端是否有按 id 找部件的路径，有的话一并接上。
- **清理**：梯子 `onTrackingEnd` 时移除；客户端换世界或断开时清掉，服务端停服或卸载维度时清掉。静态表不能残留旧的 Level。
- **mixin 配置**：加到 `mixins.radaraddon.json`。外部 Mixin 不硬引本模组实现的约束不适用，这些就是本模组自己的 mixin。所需数据类型用顶层类。
- **明确不做**：
  - 不改格子几何和数量；
  - 不改其他模组的 `PartEntity`；
  - 不替换 Forge 的循环本身。表里没有了登机梯部件，Forge 遍历的就只剩其他模组的少量部件。

## 4 验收（不许删改）
1. **回归（性能）**：离线 harness 放 14 架梯子，在远离所有梯子的位置做一次 `getEntities` 查询。
   - 统计被检查的部件数：旧代码 854，新代码 ≤ 14，只比较梯子整体包围盒。
   - 交付时演示旧代码上这条失败。
2. **结果等价**：同一组随机查询框（覆盖梯子内外、跨梯子、贴边），比较新旧结果。
   - 两个重载各自比较，包括 except、predicate、`EntityTypeTest`、limit。
   - 新旧结果作为集合完全相等，部件在列表末尾。
3. **交互**：按部件 id 在服务端能找到部件，右键、攻击都转到父梯子。梯子移除后按 id 找不到。
4. **登记表**：梯子移除、换世界、维度卸载后，`LadderPartIndex` 里没有残留。服务端和客户端的表互相独立。
5. **原有测试**：`test_boarding_ladder.py` 全部通过。该测试里检查“Forge multipart”的那一条按新设计更新，并说明原因，不许直接删。
6. **游戏内检查**（交整合卡）：
   - 站在梯子上、走上平台、随梯升降、推行、右键升降、打掉梯子，都和以前一样；
   - 在船上的梯子同样正常；
   - 放 10 架以上梯子后，远处掉落物和生物的 tick 不再变慢（spark 里 `getEntities` 不再出现大量 `Int2ObjectOpenHashMap` 遍历）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译：本容器做不了，写“待 Grok 编译”
- [ ] 相关测试全跑，各自通过数
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；静态表在停服、换存档、换维度时清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）

## 6 结果（执行者填）

## 7 风险与未知
- 其他模组如果直接调用 `getPartEntities()` 自己遍历，就看不到登机梯部件。登机梯部件只用于碰撞和交互，影响应该很小；执行中如果 grep 到具体使用者，写在这里。
- `@WrapWithCondition` 需要 MixinExtras（项目已在用 mixinextras 的写法时才用；否则用 `@Redirect`）。

## 8 审查结论（审查者填）
