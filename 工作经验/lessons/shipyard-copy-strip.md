# 船坞付费复制刷物品：按形状剥 ItemStack

来源：[BL-3/MS-1](../../docs/ai/tasks/2026-10-27-bl3-ms1-ladder-shipyard.md)，2026-10-27，玩家反馈。替身测试已过，游戏待验。

- **哪些路径是"复制"**（每次都新造一份）：保险理赔（`freezeEmpty`）、设计局下单、蓝图导入（`BlueprintImportScan.sanitize`）。这三条都经 `BlueprintInventoryStrip`。入库、出库、市场成交是"搬运"（世界里的船或库条目被删），保留物品是对的，不要剥。
- **根因**：剥离器只按键名剥。Create 机械臂把手里的物品存在 `HeldItem`，不在名单里，于是每份付费副本的机械臂都拿着入库时的物品，可以无限刷。同类漏网的还有：置物台和机械手的 `HeldItem`/`OutputBuffer`/`IncomingItems`、机械手 `Overflow`、溜槽 `Item`、讲台 `Book`、唱片机 `RecordItem`、Copycat 消耗掉的方块 `Item`。
- **修法**：
  - 任何形如 ItemStack 的复合标签（`id` 字符串 + `Count` 数字）都剥掉，不论在哪个键、哪一层、是否在列表里。
  - 上面这些"包装"键在值是复合或列表时整键删除。置物台的 `HeldItem` 外面还套了一层传送带堆叠，只剥里面的 `Item` 会留下空壳。
  - 只保留不消耗物品的幽灵配置：Create 过滤槽 `Filter`（槽里放的是真过滤器物品时也剥）和无线红石频率。
- **~~代价：Copycat 外观不变~~（错，11-06 玩家反馈副本里伪装方块全变空壳）**：Create `CopycatBlockEntity.read` 在服务端拿 `Item` 校验 `Material`，`getAcceptedBlockState(空物品)` 为 null，外观就被重置成空壳。改为：`Item` 与旁边 `Material`（或 Copycats+ 部件里的 `material`）是同一方块时保留，改成 1 个、去掉物品 NBT；其他物品照剥。伪装材质按船体结构对待，设计局/导入对每个伪装方块单独计材质费（`BlueprintImportScan.addBlock`）。无效试法：只留 `Material`。
- **无效试法**：继续往键名单里加名字。外部模组的新方块会一直漏，按形状剥才能兜底。
- 风险：其他模组的 BE 里若有形如 ItemStack、但其实是配置的字段，在副本里会被清掉，只影响副本的那项设置，不会刷物品。

回归：`test_ew07_magazine.py`（机械臂、溜槽、嵌套、列表、置物台包装、同名布尔不删、幽灵过滤器与频率、真过滤器物品；旧剥离器在机械臂一条失败；伪装方块保留/改 1 个/材质不符照剥/多部件，两处变异必失败）。
