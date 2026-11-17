# 城镇建筑在容器真游戏里验收（TK-017 的城市用法）

- 状态：容器里 Forge 47.2.0（原版 1.20.1）跑过 5 轮；用户整合包未验。最后核验 11-17
- 适用范围：`campaign/city` 的模板与后屋；`tools/ai/city/realgame/`；Minecraft 1.20.1
- 检索词：`实机` `容器` `真游戏` `刷怪` `暗格` `阁楼` `canSurvive` `寻路` `PathFinder` `walkedDistance` `普查`
- 来源：用户 11-17 原话"fable写了一个技术卡 可以让你们自己在游戏环境里面测试"；[CITY-42](../../docs/ai/tasks/2026-11-16-city42-grand.md)、[CITY-41](../../docs/ai/tasks/2026-11-16-city41-yards.md)、草稿 [CITY-43](../../docs/ai/tasks/2026-11-17-city43-old-templates-light.md)

## 事实
- 城市规划是纯 Java，测试模组只要 Forge（不要 VS / Create）：规划器真源码 + 主类替身 + 驱动。驱动放在 `campaign.city` 包里，才能调包内的 `CityHouses.build`、`CityYards.build`。搭建一轮约 15 分钟，之后每轮约 5 分钟。
- 离线检查看不出、真游戏一跑就出来的问题（都已修）：
  - **封闭阁楼会刷怪**：住宅楼低坡屋顶下、磨坊双坡屋顶下的阁楼全黑，僵尸站得下，分别有 290 和 336 格。修法：沿屋脊每 8 格放一盏立灯，之后 0 格。
  - **灯挂在上半砖下面挂不住**：原版的支撑判定用的是格子底面，上半砖底面在半格高处，不算。圆亭中心那盏改为挂在整块下面。
- 判据怎么写才对：
  - 刷怪：楼内（头顶看不到天）、脚下方块可刷、`isSpawnPositionOk`，**还要碰撞箱放得下**（`noCollision(EntityType.ZOMBIE.getAABB(...))`），并且方块光照为 0。没有碰撞箱这一条，半砖下的格子都会误报。
  - 稳当：`state.canSurvive(level, pos)`。建城写入不触发邻居更新，写完方块看着都在；这一条查的是有人在旁边动方块时会不会掉。
- 原版 `PathFinder` 要求路径累计长度（`walkedDistance`）小于最大距离：设 160 时，中央百货屋顶远端约 40% 的格子"到不了"，改成 400 后全部能到。原版生物不会顺着梯子规划路线，后院仓库二楼只能玩家爬上去。
- 普查（`-Dcity.all=true`）：195 个老模板里，83 个楼内有暗格（共 1748 格），89 个有放不稳的方块（挂墙旗帜背后是空气 151 面、公园土径 58 格、工厂吊灯 12 盏）。这些是老问题，写在草稿卡 CITY-43 里，等用户定。

## 无效尝试
- 把普查的楼也放进截图队列：每张等 14 秒，195 栋要 45 分钟，超时之前跑不完。普查的楼不截图。
- 默认平坦世界（地面 y=-61）：地下室会挖穿基岩。要用加厚的平坦世界（40 层石头）。
- 上一轮的客户端还在截图时就开下一轮：两轮会抢同一个存档目录。开下一轮前先确认没有在跑的 java。

## 下次如何验证
`tools/ai/city/realgame/README.md`：去掉 `.txt` 后缀、设 `SCRATCH`，跑 `build.sh`，再跑 `run-city.sh 900`，看 `game/city-real.log`。

## 定位入口
`tools/ai/city/realgame/CityRealTest.java.txt`（`build/survive/spawns/paths/roof/stations`）、`CityGrand.pavlov/mill`（阁楼的灯）、`CityGrand.univermag`（圆亭的灯）。
