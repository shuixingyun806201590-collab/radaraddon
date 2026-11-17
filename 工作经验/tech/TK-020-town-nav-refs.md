# TK-020 城镇寻路参考场景（给地面 AI 训练、调试用）

- 状态：已提供（规划 v51）｜首次：11-17｜耗时：CITY-46 一轮
- 关键词：AI 坦克寻路 城里卡住 街道宽度 街口 路灯 电车杆 参考地形 训练场景 `ground_worlds.py --refs` `CityTankChecks` `TANK_MAP` `w_town` `car_w_town`
- 牵涉模块：`campaign/city`（规划）、`tools/ai/city-tests`（场景与检查）、`tools/ai/ground_world`（导出）、`tools/ai/ground_nav`（读入）
- 相关任务卡 / 经验：[CITY-46](../../docs/ai/tasks/2026-11-17-city46-wide-streets.md)、[街道加宽经验](../lessons/city-streets-1117.md)、[GV 地面 AI](../lessons/ground-ai.md)

## 用途
用户 11-17："为了辅助ai敌人或者队友的寻路训练 需要你提供参考地形和场景"。这里列出 12 个城镇场景，都是 mod 自己的规划器在真实或合成地形上铺出来的城，按游戏的地形规则分类后导出。地面 AI 训练、回归、调参都用同一批场景。

## 怎么拿到
- 全部 12 个：`python tools/ai/ground_worlds.py --refs`（约 5 分钟）。输出目录打印在最后一行，默认是 `$TMP/radar-gw-<源码哈希>/`；也可以 `--out DIR` 指定。
- 单个：`python tools/ai/ground_worlds.py city:estuary`。
- 文件：`<名字>.gw`（gzip，"GWD1"、x0、z0、宽、高，然后每列：高度 float、类别 byte、水深 byte（1/4 米）、碾压速度 float、碾压障碍高 float）和 `<名字>.meta`（文本：世界范围、街道数等）。读法见 `tools/ai/ground_nav/WorldGrid`；台子通过 `-Dgw.dir` 读这个目录。
- 源码哈希变了（改了规划或分类）就重新导出，旧目录不会被覆盖。
- 坦克视角的图：`TANK_MAP=<前缀> CITY_ONLY=<场景> java ... CityChecks <dir> --no-preview` 每个场景出一张 PNG（1 格 1 像素）和一个 txt（每个挡路格的位置和方块）。`TANK_WHY=1` 再打印站不下的采样点旁边是什么挡着。对照图：[city46/tank-maps.png](../../docs/ai/previews/city46/tank-maps.png)。

## 场景表（v51）
（全量结果见任务卡第 6 段；"站得下 / 能转向 / 连到广场"是 `CityTankChecks` 的三个比例）

<!-- TABLE -->

## 指标定义（`tools/ai/city-tests/CityTankChecks.java`）
- 坦克：T-72，5 宽 7 长。中心离障碍格边 ≥ 3.75 + 0.5 = 4.25 才算站得下（GV-2 的净距加半格）；≥ 4.3 + 0.5 = 4.8 才能原地转。
- 可走的格只有街道格（车行道和人行道），而且街面上 1、2 格高处没有挡路的东西（半砖、地毯、铁轨、压力板、花草、火把不算挡）。
- 采样：每条街中线每 2 格一个点；两头各 5 格不算（尽头、出城口）；坦克够得着的范围跨出城界的点也不算（街在那里本来就到头了）。
- 连到广场：从离城中心最近的"站得下"的格开始，四向泛洪只走"站得下"的格。

## 难点（训练时值得盯的地方）
- 街口：v50 的路灯、电车杆、跨街吊线立在街口，正好掐断路口；v51 起街口 1–2 格内不立。
- 桥：河城的桥面比街窄的地方（mc-river、riverside、mc-river-hills）。
- 码头：大港（bay、estuary）的上下两层码头之间是墙和台阶，坦克只能走上层和港口街。
- 首都：环形街、斜向大道、广场环；街多，图大。
- 山城（mc-hills、hill、valley）：街面有坡和台阶接缝。
- 边缘：街在城界处到头，出城后接野外道路。

## 不变量
- 规划 v51 起：支街墙到墙 15（车行道 11），主街 19（车行道 15），街距 44；v50 及以前的城逐块不变（`forVersion`）。
- 街口 1–2 格内不放路灯、电车杆、跨街吊线（`CityPlanner.inMouth`）。
- 每个场景（v51）：站得下 ≥ 97%、连到广场 ≥ 97%、原地转向 ≥ 90%（`CityTankChecks.gates`）；变异 66（`MUT_NARROW_STREETS`，按旧宽度铺）必须被抓到。

## 无效试法
见 [街道加宽经验](../lessons/city-streets-1117.md)。

## 回归保护
- `CityChecks`（12 场景）里的 `CITY-46 tank:` 行和门槛；变异 66。
- `tools/ai/test_ground_chain.py` 的 `w_town`、`w_capital`、`w_ring` 和 `car_` 三个变体（城里开车到终点）。

## 复发记录
（暂无）
