# 多部件实体不进 Forge 全局部件表（登机梯部件索引）

- 状态：离线测试通过，待 Grok 编译，游戏内待验（BL-4，2026-11-07）
- 检索词：`getPartEntities` `dragonParts` `partEntities` `Int2ObjectOpenHashMap$ValueIterator` `getEntities 卡顿` `LadderPartIndex`

## 事实（Forge 1.20.1-47.2.0 userdev 补丁）
- `Level.getEntities` 两个重载（`m_6249_` / `m_260826_`）在分区查询之后，**每次都遍历本维度整张 `getPartEntities()`**（服务端 `ServerLevel.dragonParts`，客户端 `ClientLevel.partEntities`）。代价 = 全维度部件数，与查询位置无关。
- spark k4o903l3G9：14 架梯子 × 61 格 = 854 个部件；掉落物、生物、梯子自身的碰撞查询合计约占主线程 20%。
- 部件由 `ServerLevel$EntityCallbacks` / `ClientLevel$EntityCallbacks` 的 `onTrackingStart/End`（`m_141985_` / `m_141981_`）登记，条件是 `isMultipartEntity()`。交互包通过 `ServerLevel.getEntityOrPart`（`m_143317_`）找部件。客户端没有按 id 找部件的路径。

## 修法
- 在回调里 `@Redirect isMultipartEntity()`：登机梯返回 false，改为登记到 `LadderPartIndex`。存储是 Level 上的字段（mixin 接口），没有静态表；`LevelEvent.Unload` 和停服时清空。
- 在 `getEntities` 末尾，先用梯子整体包围盒（61 格并集）筛，再按 Forge 原条件追加部件；`getEntityOrPart` 返回 null 时回查索引。
- 项目没有 MixinExtras，用 `@Redirect`。SRG 名从 MCPConfig 1.20.1-20230612.114412 和 Mojang 映射查得。

## 注意
- Forge 带 limit 的循环先 add 再判断上限，会超出 1 个；索引在上限处直接停。
- 其他模组直接遍历 `getPartEntities()` 时看不到这些部件。

## 验证
`python tools/ai/test_ladder_part_index.py`（`--repo <旧树>` 可演示旧代码失败）；[BL-4 卡](../../docs/ai/tasks/2026-11-07-bl4-ladder-part-index.md)。
