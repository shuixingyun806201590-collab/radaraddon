# 城镇建筑：在容器里跑真游戏验收（TK-017 的城市用法）

离线检查（`CityChecks`、`CityInteriorChecks`）验的是模板和规划本身。这里把**规划器的真源码**放进真的 Forge 1.20.1-47.2.0 客户端，按游戏写城的方式把建筑写进世界，再看游戏怎么对待它们。搭建方法见 TK-017（`integrate-20261014` 上的 `工作经验/tech/TK-017-real-game-test-in-container.md` 与 `tools/ai/airc/realvs/README.md`）；城市只要 Forge，不要 VS / Create。

## 文件（去掉 `.txt` 后缀再用）

| 文件 | 放到 | 作用 |
|---|---|---|
| `CityRealTest.java.txt` | `com/yourname/radaraddon/campaign/city/` | 驱动（`-Dcity.real=true`），放在规划器的包里，才能用包内的 `CityHouses.build`、`CityYards.build` |
| `RadarAddonMod.java.txt` | `com/yourname/radaraddon/` | 模组主类替身：只有名字和日志 |
| `mods.toml.txt` | `META-INF/mods.toml` | 测试模组清单（不依赖别的模组） |
| `build.sh.txt` | 任意 | 编译仓库的 `campaign/city`、`campaign/rail` 加替身和驱动（官方名）→ 打包（带 `radaraddon/city/rotterdam.bin`）→ ForgeAutoRenamingTool 改 SRG 名 |
| `run-city.sh.txt` | 任意 | 重拷存档，用 xvfb 软件渲染跑一轮，结果写进 `game/city-real.log` 与 `game/screenshots/city-*.png` |
| `server.properties.txt` | 服务端目录 | 生成加厚的平坦世界：基岩、40 层石头、3 层土、草，地面在 y=-20，地下室挖得下去 |

## 一轮做什么（约 5 分钟；加 `-Dcity.all=true` 时普查全部模板，约 7 分钟）

1. 平坦世界上一字排开：中央百货左右手（右手朝南摆）、流线型百货、住宅楼 3 单元 / 2 单元（2 单元朝东摆）、磨坊、一座 9 层高楼作对照；CITY-44 的哥特式百货、剧院、专家楼 3 / 2 单元（2 单元朝东摆）、粮仓、大教堂；后院三种。用规划器自己的 `CityHouses.build` / `CityYards.build` 生成，门前铺六排街面。
2. 按游戏写城的方式写进世界：
   - `BlockStateParser` 解析方块状态；
   - 写入标志 `UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE | UPDATE_SUPPRESS_DROPS`；
   - 写完对玻璃板、墙、栅栏、楼梯补一遍连接形状（同 `CampaignCityWork.reshape`）。
3. 判据（事先定好）：
   - **方块保持**：写入 8 秒后和约 3 分钟后，每块都和写入时一样；
   - **方块稳当**：`canSurvive` 为真，也就是周围一更新也不会掉；
   - **不刷怪**：楼内（头顶看不到天）每个格子，凡是僵尸能站下的（脚下方块可刷怪、碰撞箱放得下），方块光照都不为 0；
   - **走得通**：一个能开门的村民，用原版 `PathFinder`（最大距离 400；160 会被路径累计长度卡住）从门前街面走到每层最远的三格、地下室和屋顶。中央百货另外对屋顶每一格都走一遍，画出到达图；
   - **截图**：每栋外景，中央百货大厅、地下室、圆亭，住宅楼一户。
   - **方块名认得**：`wrote …; unknown states [...]` 要为空（1.20.1 里没有的方块名，比如 `polished_andesite_wall`，写不进去，离线检查查不出来）。
4. `-Dcity.all=true`：其余模板（约 195 个）铺在后面的网格上，只查保持、稳当、刷怪，按模板列出有问题的。

## 读结果
- `after 8 s …` / `at the end …`：`changed {}`、`would not survive an update {}` 为空才算过。
- `spawn …: N standable cells inside, 0 dark …`：后一个数为 0 才算过。
- `path …: k of n reached`：除后院仓库二楼（只有梯子，原版生物不爬梯子，玩家能爬），都应是 n of n。
- `survey: …`：普查汇总。

## 能证明什么、不能证明什么
- 能：方块状态在 1.20.1 原版里合法、不会掉；夜里楼里刷不刷怪；村民能不能走到各层。这些写"运行已验（容器）"。
- 不能：用户整合包里的其它模组、真实地形上的地基与整坡、建城分片写入、修复系统。这些仍写"运行待验"。
