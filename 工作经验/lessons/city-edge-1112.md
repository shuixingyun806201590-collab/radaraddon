# 城市在地图上是正圆：平整整圆、首都同心环；城外农田带过渡（CITY-34）

- 状态：离线已验证（规划器 v40/v41），实机待验；最后核验 11-13
- 适用范围：`campaign/city` 规划器、`CampaignCityWireFix`；Minecraft 1.20.1
- 检索词：`规整圆形` `城市边缘` `CityGrading.release` `CityFarms` `悬空吊线` `spanHeld` `CampaignCityWireFix`
- 来源：[CITY-34](../../docs/ai/tasks/2026-11-12-city34-town-edge.md)、[CITY-35](../../docs/ai/tasks/2026-11-13-city35-town-edges.md)

## 事实与根因
- 量法：`CityMapView`（每列顶块 + 分环统计）+ `mc-render/map_view.py`（贴图平均色俯视图）。山地城 0.97R 处 91~97% 的地被平整，1.01R 处为 0。
- 根因：CITY-26 的平整覆盖半径内每一列（不管建没建），顶上铺草；游戏按规划列砍树；首都大道等长、外环整圆。
- 首都广场悬空吊线：横吊线只看"是不是街道"，主街穿过环形广场和路口时两端没杆子也挂。

## 修复与无效尝试
- 有效：规划完再"收回"平整——规划列外 6 格保持平整面，往外只在平整面离原地形 ≥2 格时继续保留，其余还原；交界最多 2 格落差。
- 无效：
  - 按建成区坡度锥判断能否还原：台地远处的山头被判"够不着"继续削平；
  - 按挖填深度定过渡带并用 1:1 重新算坡：建成区边上的缓坡列和半径外原地形冲突，出 4~8 格陡坎（CITY-16/26 门槛失败）；
  - 首都外圈挖"海湾"或改成切向枝杈街：房子掉到 499~573（门槛 650）；
  - 环路跟起伏边界一起缩放：用户看图仍觉得是圆（同心环本身就是圆）。
- 有效（首都）：正圆环只留内圈 3 道（离广场 150 格内），外圈从主街/大道/中间街长方格街区，外边界起伏；半径 260→300 补回房子（819 栋）。凸出只到半径 +6，给农田在快照（半径 +30）里留位置。
- 城的半径存档里有，改 `CAPITAL_RADIUS` 只影响新选址的首都。
- 农田放半径外是可以的：路网施工把城市方块当地面清（只有 Create/CBC 设备 KEEP），快照到半径 +30；给主街两端和车站出城线留走廊。

## CITY-35 普通城（v41，11-13）
- 根因二：没有目标的街（`grow`、`contour`）正前方出城界就拐弯，沿城界走成弧；改为出界即止。
- 普通城起伏用 2/3/5 次波（凹 ≤0.25R/30 格、凸 ≤0.10R/12 格），主街两端 ±36 格强制凸出（不然山地河谷城主街爬不出凹处，规划为空）。
- 无效（4 次）：平整跟着凹处走。凹的平整区夹在两侧原地形之间，坡度锥互相矛盾，陡山地必出 19–24 格陡坎；全保留矛盾列则城内山坡不平（房子 275→172）。平整保持整圆。
- 城界外配套（放坡/护墙/护岸/货运路堤）范围取 max(半径, 城界)，检查要按城自己的岸线算。

## 下次如何验证
1. `CITY_ONLY=capital,mc-river,mc-hills` 跑 `CityChecks`，看 `edge:` `outline` `fringe` 三行；
2. `CityMapView <目录> capital` + `map_view.py` 出俯视图，对比 `docs/ai/previews/city34/`；
3. `python tools/ai/test_city_tram_wires.py`；
4. 实机：老首都进服看 `tram span wires hanging on nothing taken down` 日志。

## 定位入口
`CityGrading.release`、`CityPlanner.edge/innerRings/spanHeld/keepOff`、`CityParams.CAPITAL_RADIUS`、`CityFarms`、`CityTramWires`、`campaign/CampaignCityWireFix`、`tools/ai/city-tests/CityEdgeChecks.java`。
