# 城外自然景观：按群系、软写入、不砍原生树（CITY-36）

- 状态：离线已验证（规划器 v42），实机待验；最后核验 11-14
- 适用范围：`campaign/city/CityNature`、`CampaignCityWork`/`CampaignCityFelling`、`CampaignCityClimate`；Minecraft 1.20.1
- 检索词：`自然景观` `群系` `climate` `软写入` `takes` `砍树` `VILLAGE_TEST_CLASSPATH` `SKIP`
- 来源：[CITY-36](../../docs/ai/tasks/2026-11-14-city36-nature.md)

## 事实与根因
- 游戏端建造在规划写到的每一列上，从规划最低块往上砍原生树（CITY-15）。自然层若照常写，城边原有树林里落在自然列上的树会被砍掉、树冠半截。
- 群系：`ServerLevel.getBiome` 对没加载的区块直接问生成器，不加载区块；但 1.18+ 是 3D 群系，海平面高度在山下会取到洞穴群系（lush/dripstone_caves），要取城快照地面 +1 的高度。
- `test_campaign_city_*` 等替身测试没设 `VILLAGE_TEST_CLASSPATH`（fastutil jar）时打印 `SKIP` 并返回 0。`test_campaign_city_fixtures` 里写死的 `CityPlanner.VERSION==39` 从 v40 起就是错的，一直没人发现。

## 修复与无效尝试
- 有效：自然层的列记在 `CityPlan.nature`；游戏端对这些列"软写入"——只写进空气、可替换方块、植物，或地面块换地面块；原生原木、树叶、石头不碰；树干/甘蔗/仙人掌某格没写成，这一列往上的干不再写。砍树跳过自然列。
- 有效：土方面层（挖填、放坡）记位置，规划最后换成当地面层（沙漠 sand）。规划中途就改成沙子会让后面"是不是泥土/草"的判断（护墙、台阶、建成判断）变样。
- 注意：原型阶段的门槛"沙漠不该有甘蔗"是错的——原版沙漠水边就长甘蔗。
- 注意：卵石块后放会盖掉甘蔗的岸土；枯灌木挨着仙人掌——放时把占用列记进同一个集合互相避开。

## 下次如何验证
1. `python tools/ai/test_city_nature.py`（21 个场景含沙漠/雪原/丛林/沼泽等真实地形 + 4 个变异）；
2. `python tools/ai/city_felling_check.py` 看 `CITY-36: the oak on a nature column of the plan stands`；
3. 替身测试一律带 `VILLAGE_TEST_CLASSPATH=<fastutil-8.5.9.jar>` 跑，输出里不许有 `SKIP`。

## 定位入口
`CityNature.lay/Plants/turf`、`CityPlanner.nature`、`CityFarms.lay(climate)`、`CampaignCityWork.takes/soft`、`CampaignCityFelling`（构造里跳过 soft）、`CampaignCityClimate.at`、`tools/ai/city-tests/CityNatureChecks.java`。
