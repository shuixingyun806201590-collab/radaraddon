# mc-render：用游戏自己的方块模型出图（CITY-7）

输入 `x y z 方块状态` 列表（可 gzip），按 1.20.1 客户端 jar 里的 blockstate、模型元素（含旋转、UV、cullface、tint）和贴图，在 headless Chromium 里用 WebGL 画出 PNG。面的明暗同游戏：顶面 1.0，南北面 0.8，东西面 0.6，底面 0.5。

```
python tools/ai/mc-render/mc_render.py --assets <client.jar> --blocks blocks.txt.gz --out out.png \
    [--view iso,iso2,front,back,top,side] [--size 1600x1000] [--zoom 1.5] [--exterior]
```

- **客户端 jar**：不入库。用版本清单里的 `downloads.client.url` 下载。
- **多个来源**（RAIL-1）：`--assets 客户端.jar,create-0.5.1.j.jar,Steam_Rails-1.6.3.jar`，逗号分隔，靠前的优先。有自己方块状态的模组方块画自己的模型（Forge OBJ 也支持）；`--curves 曲线.json` 按 Create 的算法沿 Bezier 画枕木和钢轨（数据来自 `rail_checks.py --blocks <目录> --no-mutations`，见 TK-011）。贴图格 32 像素。
- **`--exterior`**：只画从外面看得到的方块，窗后补暗色。整城出图要加。
- **模组方块**：按 `CityBlocks.fallback` 的原版替身画。
- **方块实体**：床、旗帜、告示牌、箱子用简单方块近似。
- **连接**：栅栏、玻璃板、墙按邻居补连接。楼梯形状不补。
- **数据来源**：
  - 城镇：`CITY_BLOCKS=<dir> python tools/ai/city_checks.py` 导出 `city1-*-blocks.txt.gz`；
  - 模板街景：`python tools/ai/city_kit.py --dump <dir> [--pick kind:a:b]`。
  - 斜房样板街（CITY-9）：`com.yourname.radaraddon.campaign.city.CityShowcase <out.txt.gz> [剖切高度]`。
    - CITY-15：带楼梯和家具；给出剖切高度（地面以上格数，如 4）就只导出这么高，看得到室内。`docs/ai/previews/city15/` 是这样出的图。
    - 一条 30° 斜街，两侧依次是各种山墙/屋顶、底层和材料，外加风车和水塔；
    - 类路径同 `city_checks.py` 编译出的目录加 `src/main/resources`。
  - 随机世界模拟（CITY-13）：
    - `terrain/CityWorldSim <世界种子> <目录>`：照游戏的规则在原版地形上给 4 个区选址，规划为空就换下一个城址，再导出各区的地形 `zoneN.bin.gz`；
    - `CitySimulate <世界种子> <目录> [预览目录]` 加 `-Dcity.blocks=<目录>`：规划 4 座城，打印城名、类型、天际线和通用检查，并导出方块数据。
    - 编译 `CityWorldSim` 要用映射 jar 和它的依赖库，同 `CityTerrainDump`。
  - 天际线样板（CITY-12）：`com.yourname.radaraddon.campaign.city.CitySkyline <out.txt.gz>`。
    - 一条朝东的直街，北侧依次是 4 种城塔、3 种灯塔、3 种风车、3 种水塔，南侧人行道上是 4 种行道树；
    - 类路径同上。
