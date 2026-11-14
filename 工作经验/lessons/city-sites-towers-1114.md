# 城里的工地与高层（CITY-37/38）

- 状态：离线已验证（规划器 v43/v44），实机待验；最后核验 11-14
- 适用范围：`campaign/city/CitySites`、`CityTowers`、`CityPlanner.site/landmark/towerPick`；Minecraft 1.20.1
- 检索词：`工地` `脚手架` `基坑` `打桩` `高层` `塔楼` `剪刀梯` `模板生成` `悬空检查`
- 来源：[CITY-37](../../docs/ai/tasks/2026-11-14-city37-sites.md)、[CITY-38](../../docs/ai/tasks/2026-11-14-city38-towers.md)

## 事实
- `CityHouses.build` 不用随机数：把某块地的房子换成工地，后面房子的抽签不变（别的城、别的地块一模一样）。高层用地标计数，计数为 0 的城一次随机数也不多抽。
- 邻居的东西会伸进地块：斜向风车的白羊毛风叶落在首都工地的地块里。按"地块内所有方块"判悬空会误报；工地自己记写过的位置（`Site.blocks`），只判自己的。
- 椽子、楼梯是斜着一级一级的，6 邻接判"连到地面"会全算悬空；用 26 邻接。
- 窄地块：沿弯街的城（mc-river）几乎全是斜向地块，正南北地块走不到工地分支；海岸城的地块多是 4–6 宽的连排屋，最小宽度定 7 就一块也选不上，降到 5（运河屋的宽度）。
- 高层模板在 `CityTemplates.load` 末尾生成、追加调色板；原有模板检查（门、绕门、楼梯）自动覆盖到它们。
- 剪刀梯：两列各 6 行，第 k 层一跑在 k 偶的列向里、k 奇的列向外，上层楼板只在本跑的上方开洞；顶层一跑进屋顶梯间。一次通过门/楼梯审查。

## 无效尝试
- 前后墙窗洞按"离墙角距离 >0"判断，用的是到四边的最小距离，前后墙恒为 0，砌墙阶段的工地正面没有窗洞（渲染才看出来）；改用沿墙方向到墙角的距离。
- 工地按"每 14 块取 1"：12 个场景里 5 个城一块没有；改为每 5 块取 1，前 2 块没中则第 3 块必取。

## 下次如何验证
1. `python tools/ai/test_city_sites.py`（12 场景 + 变异 51–53）；
2. `CITY_ONLY=capital,mc-coast,mc-hills,mc-river-hills` 跑 `CityChecks` 看 `towers` 行，`--mutation 54` 必失败；
3. 渲染看外观：`docs/ai/previews/city37/`、`city38/`。

## 定位入口
`CitySites.build/Site`、`CityPlanner.site/towerPick/towerRoom/towerReach`、`CityTowers.build/inset/crown`、`tools/ai/city-tests/CitySiteChecks.java`、`CityTowerChecks.java`。
