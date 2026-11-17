# 乘员座：装船后找座、登车停在 1.5 m 外、测试驱动互相干扰

2026-11-17；容器真 Forge 47.2.0 + 真 VS 2.3.0-beta.10 + Create 0.5.1.j 已验。[任务卡](../../docs/ai/tasks/2026-11-17-crew-p1-npc.md) §6 3.6-4/3.6-5；技术卡 [TK-018](../tech/TK-018-crew-control.md)。

## 已证
- **登车总差一人（稳定 2/3）**：`PathNavigation.moveTo(x,y,z)` 精度 1 格，接近点在格边时乘员停在 1.49–1.52 m，刚超 `ARRIVE_HORIZONTAL` 1.5，只能等 20 s 超时直登。改 `createPath(BlockPos.containing(接近点), 0)` + `moveTo(path)` 后 3/3、0 次超时。判据：逐秒打印 `order.state / approach / 本体坐标 / nav.isInProgress`，卡在 WALK 且 `nav=false` 就是这个。
- **装船后座椅实体一时“看不见”**：VS 装船后，跟进船坞的座椅实体有 1–2 s 不在 `level.getAllEntities()` / `getEntitiesOfClass` 里（容器两轮计数 0，乘员仍坐着）。按位置找座椅实体会漏 → 可能再造一个同 id 座椅实体。改为查自己的登记表 `CrewSeatTicker.at(level, pos)`。
- **半空装船**：`onRemove(moving=false)` 与 VS 装船不可区分（见 [多格方块](multiblock-cube-moves.md)），不能判死；改为 10 t 内每刻“探测”（只采纳搬迁），门槛加 `候选船速 × 离格后时间`。容器：船从 y −50.5 落到 −58.5，乘员全程坐着。
- **Create 搬运** 走 `MechanicalBearingBlockEntity.assemble()` 即真路径（`removeBlocksFromWorld`，`moving=true`），可在测试里直接调。
- **钩子是否合入** 可在运行时反射查：VS `ShipObjectServerWorld` 的方法名以 `radar$beforeDelete` 结尾即已合入（Mixin 保留处理器原名作后缀）。

## 测试驱动的坑（不是模组 bug）
- 同一测试模组里多个驱动默认都跑：`CrewVsTest` 没被新开关屏蔽时会把玩家按到它自己的座位上，导致“玩家坐上别人占的座”假阳性。新驱动必须把旧驱动的开关一并排除。
- 乘员的跟随目标会把刚 `teleportTo` 的乘员拉回主人身边；要测“从某处登车”，在**同一刻**传送并下单。
- 偶发：`ClientboundDisconnectPacket … couldn't be processed` 后玩家掉线、跑满超时——本地连接问题，补跑即过，不算模组失败。

## 不要
- 不要靠加大失联次数 / 延长判死延迟硬过装船（卡 3.6 明令）；探测期失联不计数，判死仍只在区间自查连续 2 次。
- 不要用空间查询判断座位是否被占。
