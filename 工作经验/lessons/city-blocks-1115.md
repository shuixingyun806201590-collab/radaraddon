# 首都街墙只建了一半：网格叠加、45° 斜房开不了门（CITY-40）

- 状态：离线已验证（规划器 v46），实机待验；最后核验 11-15
- 适用范围：`campaign/city/CityPlanner.comb/rings/crowded/angledLot`、`CityInteriors.backDoors`；Minecraft 1.20.1
- 检索词：`街墙` `沿街建成率` `frontage` `单排街区` `斜大道` `锯齿墙` `开门失败` `angled-door` `门斗` `后门土坎`
- 来源：[CITY-40](../../docs/ai/tasks/2026-11-15-city40-capital-blocks.md)

## 事实
- "城显得空"先看沿街建成率（`CityChecks.frontage`），再用 `CITY_FRONT=1` 逐格导出：没建的格子分成"缺口"（后面 6 格内没房）和"退后"（房子退了 1–6 格），再按街排出最差的几条。v45 首都 51%：最差的是四条斜大道，其次是外圈网格。
- 支街间距参数 40 是对的（两排房背靠背加街）。但首都外圈有几套梳子：主街、每条放射大道、外环都往外长支街，叠在同一块地上，实际间距只剩 17–30 格。只在首都去掉贴得太近的支街：846→1002 栋，路面少 20%，沿街建成率升到 67%。
- 斜房开门要求门两侧都是墙。正 45° 的立面是纯锯齿，一格也不满足，斜大道上开门失败了几千次。解决办法是在门旁补一格墙，让门站在直墙中间；门的其它规则一条不放松。
- 坐标探针 `LotAt`（失败原因按 32 格分区）对"整片为什么没房"有效；要按街看，就在 `lots()` 里按街记录。
- 封后门的规则跑在规划主体里，整坡填土的草皮最后才写，规则看不到门外那格以后会填高。

## 无效尝试
- 去支街的规则对所有城生效：海岸小城被删的那条恰好通到海边，沿岸街、第二个港池和灯塔都没了（CITY-14、CITY-20 检查失败）；平原城也少 6 栋。普通城只有一套梳子，没有叠加，所以只对首都生效。

## 下次如何验证
1. `python tools/ai/test_city_blocks.py`（12 场景；变异 57/58）。
2. `CITY_FRONT=1 CITY_ONLY=capital` 跑 `CityChecks --mutation 0`，按格、按街统计缺口。
3. 新旧版本出俯视图左右对比，放大到街区看。

## 定位入口
`CityPlanner.crowded/BLOCK_DEPTH`、`angledLot` 里的"door bay"段、`CityInteriors.backDoors(..., high)`、`tools/ai/city-tests/CityBlockChecks.java`。
