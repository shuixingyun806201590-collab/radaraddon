# 战役存档里的方块要按名字存，不能存运行时编号（JRN-1）

- 状态：编译通过（Forge 47.2.0 类型检查）；离线替身测试已验；实机待验。最后核验 11-17
- 适用范围：`campaign/CampaignStateNames`、`CampaignRoadJournal`、`CampaignScars`、`CampaignCityRepair`、`CampaignRoadCraters`；Minecraft 1.20.1
- 检索词：`Block.getId` `stateById` `方块编号` `存档格式` `名字表` `palette` `换模组` `撤销放错方块`
- 来源：用户 11-17 原话"234做了吧"；[JRN-1](../../docs/ai/tasks/2026-11-17-jrn1-state-names.md)

## 事实
- `Block.getId(state)` 是本次运行里的编号，按方块注册的先后排。整合包里加、删、更新一个模组，后面所有编号都会挪位。
- 把这个编号写进存档，换了模组再读，撤销或修复放回去的就是别的方块。平时测不出来，一换整合包才出错。
- 做法：内存里照旧用编号；存盘写一张名字表（`BlockStateParser.serialize`），每条记录存表里的序号；读盘时按名字解析（同一个名字只解析一次）。不认识的名字读成空气。
- 老格式文件照旧读，读完整个文件才标记"下次存盘重写"，这样读一半出错的老文件不会被空内容覆盖。
- 旧版 jar 读不了新格式的文件，只能往前部署。

## 无效尝试
- 名字表用 fastutil 的 `Int2IntOpenHashMap`：测试环境里精简版 fastutil 可能没有这个类。改用 `java.util` 的集合，存盘时的开销可以忽略。

## 下次如何验证
`python tools/ai/test_campaign_state_names.py`（需要 `VILLAGE_TEST_CLASSPATH` 指向 fastutil）：存盘后整体挪动编号再读回来，变异体"写编号"和"老文件不升级"都要被抓到。

## 定位入口
`CampaignStateNames.Out/read/at`；四个文件的 `load/save`（或 `ensureLoaded/save`）里 `VERSION = 2` 的地方。
