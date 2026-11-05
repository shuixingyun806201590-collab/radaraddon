# CITY-2 城址与路网接入

- 状态：待审
- 来源：[PL-009](../plans/PL-009-campaign-cities-20261102.md) 第 6 段第 2 张（第 7 段已拍板：方案 B，cities 默认关）
- 执行：Claude Opus 5.5 / 高（本会话）；审查：Claude Opus 5.5 / 高（整合会话）；碰存档（新文件），审查按最高强度
- 准入：推送 GitHub；离线 javac + 测试
- 基线：`feat/city1-planner@672b564c`（integrate@33b321c6 + CITY-1）｜分支：`feat/city2-sites`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无
- 不许碰：已有存档文件的键（只新增独立文件）、Registry ID、协议

## 1 目标
`/campaign config cities 1` 后每个控制区选一处城址并永久记下；城是路网的一个顶点：进城路修到城边为止，其他路绕开城。游戏里还不建城（CITY-3）。

## 2 事实
- 路网顶点只有节点、补给点、占领点、入口（`CampaignRoads.vertices`）；顶点的"不施工圈"会扩到 96 格内的固定占地（`RoadNodeAccess.apron` + `RoadArea.nodeObstacles`），其他路的寻路绕开这些占地（`RoadPlanner.avoid`）。
- `CampaignTerrain.genHeight` 用世界生成器算高度（带缓存和探针预算），不加载区块。

## 3 设计（已做）
- 纯核心 `campaign/city/CitySiting`：区多边形内按 192 格网格取候选（离边界 ≥ 城半径 + 64，避开节点 600 格圈、排除区、废墟），按种子打乱、最多 96 个；评分：中心和 25 个采样点里湿的不超过 3 个，地面标准差越小越好，城外 60 格有海加分（港口城）。
- 游戏侧：
  - `CampaignCityData`（新 SavedData 文件 `radaraddon_campaign_cities`，每区 x/z/半径/种子/状态）。
  - `CampaignCities`（服务端，每 10 tick 给一个候选打分，用生成器高度，不加载区块；全部打完把最好的存下，以后不再动）。
  - `CampaignRoads.vertices` 加城顶点（新顶点类型 `RoadVertex.CITY`，id 9000+区）；`area()` 把城圆盘加进固定占地。路网的变化走 RD-4：只是多了一个顶点，已开工的路不动。
  - `CampaignConfig`：`cities` 默认 0、只能 0/1。
- 不做：建城（CITY-3）。

## 4 验收
- `city_checks`：选址 4 门（在区内且退边、避开节点圈、干地、偏好平坦海岸、确定性）+ 变异"无视避让圈"。
- `road_checks`：新门"进城路只修到城边、其他路绕城"；已有的变异"固定小不施工圈"会把它打破。
- 回归：road_checks 全套、road_runtime、ground_campaign、villages。

## 5 自检 / 6 结果
- [x] 离线 javac（强制语义检查）：改动文件只剩 Forge 缺包
- [x] `city_checks` 生产 44/0、变异 5/5；`test_ground_campaign` 126、`test_campaign_road_runtime` 21+3/3、`test_campaign_villages` 过
- [x] `road_checks` 生产 570 项 0 失败、变异 35/35（含新门 cityVertex）
- 存档：只新增 `radaraddon_campaign_cities`；旧存档、协议、注册 ID 未改
- 运行待验：开 `cities 1` 后日志 `Campaign cities: zone N city sited at x,z`，`/campaign roads status` 里每区多一个顶点，路修到城边停下。
