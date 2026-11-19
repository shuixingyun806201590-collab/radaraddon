# JRN-1 战役存档里的方块按名字存

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：编译通过（Forge 47.2.0 类型检查）；离线替身测试已验；实机待验
- 来源：用户 11-17 原话"234做了吧"（第 3 项：JRN-1，存档里的方块改按名字存）
- 执行：Claude（城市会话）；审查：整合会话 / 高
- 基线：`feat/terrain-bench@8fdcdfcc0`
- 技术卡：已查，无相关
- 不许碰：Registry ID；主通道；`CampaignSavedData` 的键；四个文件的路径和文件名

## 1 目标与玩家可见结果
- 加模组、删模组、更新模组以后，道路撤销、城市修复、弹坑痕迹、地形疤痕放回去的仍是原来的方块，不会变成别的方块。
- 老存档照常能读，读完下次存盘自动换成新格式，玩家不用做任何事。

## 2 已证事实
- 下面四处存档原来写的是 `Block.getId(state)`，也就是方块状态在本次运行里的编号：
  - `CampaignRoadJournal`：道路和城镇的记录，`data/radaraddon_campaign_roads/zone-*.bin`；
  - `CampaignScars`：地形疤痕，`data/radaraddon_campaign_scars/node-*.bin`、`queue.bin`；
  - `CampaignCityRepair`：城市修复，`city_repair.bin`；
  - `CampaignRoadCraters`：道路弹坑痕迹，`craters.bin`。
- 这个编号按方块注册的先后排。整合包里加、删、更新一个模组，后面所有方块的编号都会挪位，按老编号放回去就是错的方块。
- 下面这些只在内存里用，不存盘，不用改：
  - `CampaignCityGuns.barrelIds`：每次运行重算；
  - `CampaignStrikeSites`：读的是内存里的记录。

## 3 设计（定死）
- 新类 `CampaignStateNames`（顶层类，纯工具）：
  - 内存里照旧用编号（快，而且一次运行里不变）；
  - 存盘时先写一张名字表（`BlockStateParser.serialize`，如 `minecraft:oak_stairs[facing=north,...]`），每条记录写它在表里的序号；-1（没记录）照旧写 -1。
  - 读盘时按名字解析成本次运行的编号，同一个名字只解析一次（缓存）。
  - 不认识的名字（模组删掉了）读成空气，并记一条警告。
- 四个文件都升到版本 2：
  - 读：版本 1 照旧按编号读，读完整个文件后标记为"要重写"，下次存盘就是版本 2；版本 2 按名字表读。
  - 写：只写版本 2。
- 降级：旧版 jar 读不了版本 2 的文件，会记"文件头不对"并把该文件当成空的。只往前部署，不回退。

## 4 验收
- `tools/ai/test_campaign_state_names.py`：用真的 `CampaignStateNames` 和 `CampaignRoadJournal`：
  - 存盘后把所有编号挪位（前面插入别的模组的两个方块），读回来方块不变；
  - 新格式文件读完不再标记重写；
  - 老格式文件按编号读，下次存盘变成版本 2；
  - 不认识的名字读成空气；
  - -1 保持 -1；
  - 变异体"写编号"和"老文件不升级"都要被抓到。
- 用替身编译真实记录类的测试全过：`test_campaign_city_build/rerun/fixtures/guns/slots`、`test_campaign_rail_data`、`test_campaign_village_scars`。
- 源码接线检查全过：`test_city_repair`、`test_campaign_scars`、`test_campaign_road_runtime`。
- 四个文件和新类对 Forge 47.2.0 类型检查 0 错误。

## 5 自检
- 没改文件路径、文件名、`CampaignSavedData`、网络包。
- 读盘失败的处理不变：解析出错的文件照旧丢弃。"要重写"只在整个文件读完后才标记，读一半出错的老文件不会被空内容覆盖。

## 6 结果
- 离线：
  - `test_campaign_state_names` 5 项全过，变异体 2/2 抓到；
  - 上面列的替身测试全过（它们改用一个同接口的替身名字表）；
  - `test_campaign_fortifications`、`test_weapon_destruction_commit` 在未改的 HEAD 上就失败（缺 gson/brigadier、武器销毁服务），与本卡无关。
- 编译：四个文件和新类对 Forge 47.2.0（官方名）类型检查 0 错误。
- 运行待验：
  - 整合包里的老存档第一次存盘后，四种文件的版本变成 2；
  - 加一个模组后，撤销道路、城市修复放回的方块都对。

## 7 风险与未知
- 版本 2 写出去以后，回退到旧 jar 会读不了这些文件，等于丢掉撤销和修复记录。
- 名字表按文件写，`zone-*.bin` 最多 200 万条记录，名字通常只有几百个，文件反而略小。
