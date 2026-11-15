# CITY-39 城里的大片空地：补街，峡谷先填

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：离线已验，实机待验
- 来源：用户 11-14 原话"这个效果不太行"，附游戏内首都地图：首都在海岛北岸，广场以南、以西有放射大道和环路，主街向东再折向南；城里大片绿地没有街、没有房子。
- 执行：Claude（城市会话）；审查：整合会话 / 高
- 基线：`feat/terrain-bench`（接 CITY-38）｜分支 `feat/terrain-bench`；不部署、不合线
- 相关：[CITY-24b 放射环路](2026-11-05-city24-capital-square.md)、[CITY-26 整坡](2026-11-05-city26-hills-rivers.md)、[CITY-34 首都外圈网格](2026-11-12-city34-town-edge.md)；技术卡 [TK-012](../../../工作经验/tech/TK-012-city-terraform.md)（"半径 3 开闭去窄坑"，这次是更宽的峡谷）。
- 不许碰：Registry ID；主通道；存档键；`CityHeights.span`；路网 `PLAN_VERSION`

## 1 目标与玩家可见结果
- 新开的城（首都和普通城）里不再有大片离街很远的空地：被海湾、水塘、铁路隔开的扇区也有街，沿街有房子。
- 城址上有干峡谷（原版的深沟）时，不再以它为底削出一个大坑；峡谷在城里的那段填平，周围地面保持原高，街不再架在高出两边十几格的路堤上。
- 已开工的城不变（按原版本重算）。

## 2 已证事实
- 用户截图那座首都没有 v40 起才有的外圈网格，环路一直铺到城边，所以是 v38/v39 开工的旧首都。整合会话没有世界种子和坐标，无法原样复现。
- 复现用的地形：原版 1.20.1 生成器、种子 12345，首都模拟选址 -9704,-10040，存为 `terrain/mc-capital-bay`。这是一块海湾地形，广场北面是港湾，西面是海湾和水塘，西北有一条干峡谷（宽约 10、底在 y=18，深 46）。
- 原因一：放射环路（`radiant`）只在相邻两条大道都伸得到的方向之间铺弧，遇水就断开。大道被水截短的扇区（西北、北），从第二环起一条弧都没有。
- 原因二：整坡（`CityGrading.grade`）只用半径 3 的开闭运算去掉窄坑。10 格宽的峡谷被当成地面，"只挖"包络以它为底拉出每格 1/3 的锥。结果周围约 100 格内被削低 10–17 格，主街（钉在广场高度）比两边高 6–14 格。沿街放房子失败的主因就是这个：门前小路比街低 3 格以上（`path`），地块要填的超过 7 格（`relief`）。
- v44 在 `mc-capital-bay` 上有 391 栋房子；城心到半径一半这一圈旱地里，房子只占 27%（合成首都占 53%）。

## 3 设计（定死）
- 规划版本 v45；`compatible` 收 45–38；已开工的城按原版本重算（`forVersion`）。v44 及以前不补街，不填峡谷。
- 峡谷先填（`CityGrading.grade` 第 0c 步，`CityPlanner.pits`）：在去窄坑之后、求包络之前，对干地做半径 `PIT_REACH`=12 的闭运算（先取最大再取最小）。比闭运算结果低 `PIT_DEPTH`=5 格及以上的干格连成片（四邻）：
  - 四周都是干地的片，填到闭运算的高度；
  - 挨着水的片，只把低于旁边最低水面的格子填到那个水面（不高于闭运算）。挨着水的低地是通向水边的岸或谷，不是坑；
  - 浅洼保持原样，水不参与。`who()` 用同样的整坡。
- 补街（`CityPlanner.gapStreets`）：街道、港口、车站铺好之后进行，在货运线和机场设施之前（货运线会给已有的每条街做平交道口或跨线桥；补街放在货运线之后，会压到铁轨上）。
  - 空地：城边线以内 `GAP_EDGE`=24 格、不是水、不属于任何人的格子（不在 `taken`、地块、铁路、码头、跑道上）。
  - 判定：对空地从所有街格做 8 邻 BFS，离街超过 `GAP_REACH`=22 步的格子连成片，片大小 ≥`GAP_MIN`=200 才处理。大片优先。
  - 铺法一（直线）：取片内离街最远的一点，找最近的 6 个街采样点（彼此相隔 ≥10），从那里直线铺进去，一直到水、城边或碰上别的街。
    - 与出发街的垂线夹角 ≤35° 时，改走垂线；与东南西北方向差 ≤12° 时，对齐到正方向。
    - 方向是正东西或正南北时，遇河按大道的办法架一座桥（`span`）过去，每条补街最多一座；补街没铺成，就把桥撤掉。
  - 铺法二（绕水）：直线不通时，沿"空地、且离水至少一个街宽"的格子做 BFS，绕过海湾或水塘，路长不超过 `GAP_PATH`=160。
  - 只有当街的中线经过"从最远点出发、只走空地、22 步以内能到"的格子时才铺（`gapNear`）。
  - 同一片空地连续两轮不变就放弃。
  - 路面（含人行道外一格）碰到铁轨或铁路工程用地的补街不铺。
  - 上限：首都 40 条，其余城 12 条。
  - 新街当普通支街放地块，不朝正方向的街放斜房。不抽随机数。
- 日志新增：`gap streets N (patches left: a no street gets into, b no street reaches)`；`CityPlan.gapStreets`（不存档）。
- 变异：55 不补街；56 峡谷不先填。
- 游戏端（只读显示）：`/campaign cities status` 每座城加"半径 N"，施工中和已建成的城加"规划vN"（开工时的规划版本）。旧城为什么没变，玩家一查就知道。

## 4 验收（不许删改）
- `python tools/ai/test_city_gaps.py`（`CityGapChecks`：CityChecks 12 场景、合成峡谷城、`mc-capital-bay` 首都）全过：
  - 每座 v45 城：城边线内 24 格以内，没有离街超过 30 格（只走天然陆地；绕陆路超过 90 格才到的算"水那边"，不计）、且一格未建的空地连成 ≥400 格的片；
  - 峡谷城：峡谷两侧 15–60 格内，整坡后的地面和原地面相差 ≤2；城里那段峡谷填到沟沿（不低于沟沿 5 格以上）；
  - `mc-capital-bay` 首都 ≥420 栋；
  - 原有港口检查不变（`mc-hills` 的大港码头、栈桥、吊车、船都在）。
- 变异 55（不补街）、56（峡谷不先填）各自被抓到。
- `city_checks.py --no-preview` 全过（含 12 场景之外的跨场景检查）。
- 不回归：`test_city_towers`、`test_city_sites`、`test_city_nature`、`test_city_roof_stairs`、`test_city_blast`、`test_city_tram_wires`、`test_city_repair`、`city_felling_check`、`city_mod_blocks`、`city_terraform_checks`、`test_campaign_city_*`（带 fastutil 类路径）、`test_campaign_rail_data`、`test_city_flak_aim`、`test_campaign_road_runtime`、`rail_checks`、`test_siege_rules`、`test_siege_tanks`。
- 游戏内（交整合卡清单）：
  - 新开一局并刷首都（或用 undo 拆掉旧首都后重刷），城里没有被街围住的大片绿地；
  - 海湾、水塘边的扇区有街和房子；
  - 有峡谷的城址，峡谷那段填平，旁边的街和房子贴着原地面。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 编译：纯规划 javac 过；游戏端只改 `CampaignCityBuild.status` 的显示，类型检查除缺 Forge 外 0 错
- [x] 相关测试全跑，结果见第 6 段（完整变异表只跑到第 13 个，见第 6 段）
- [x] 无吞异常
- [x] 协议、存档键、注册 ID 未改；规划版本 44→45，旧版本按原样重算

## 6 结果
- 提交：见 `feat/terrain-bench` 上 CITY-39 提交（本卡同提交）；未部署。
- 房子数，v44→v45（同地形、同种子）：

  | 场景 | v44 | v45 |
  |---|---|---|
  | `mc-capital-bay`（复现首都） | 391 | 440 |
  | mc-coast | 94 | 145 |
  | bay | 57 | 73 |
  | mc-river | 133 | 147 |
  | mc-river-hills | 259 | 283 |
  | mc-hills | 277 | 291 |
  | valley | 116 | 120 |
  | 合成首都 | 822 | 846 |

  plain、hill、coast、riverside、estuary 一栋不差（整坡和补街都没起作用）。
- `mc-capital-bay`：
  - 0.25–0.5 R 这一圈旱地里，房子占比 26.8%→36.1%；0.5–0.75 R 这一圈 17.9%→20.9%；
  - 整坡挖方 22 万块→8 万块；
  - 峡谷填到海面附近，旁边地面保持 69–72（改前被削到 47–58）。
- `test_city_gaps`：全过，变异 55、56 都抓到。
  - 各城离街最远的空地片：首都、mc-river-hills、valley 为 0；bay 206；mc-capital-bay 276；其余 ≤116。
  - 峡谷城整坡与原地面相差 ≤1，峡谷那段 1723 格没有一格低于沟沿 5 格以上。
  - 峡谷城 161 栋；变异 56 只有 100 栋。
- `CityChecks` 生产检查（`--mutation 0`，12 场景加跨场景项）1149 项 0 失败。完整变异表单项限时 5400 秒，跑到第 13 个变异超时，前 13 个都抓到，没有漏网的。
- 回归全过：`rail_checks` 7/7、`test_siege_tanks` 7/7、`test_siege_rules`、`city_mod_blocks`、`city_terraform_checks`（0 失败）、`test_campaign_city_build` 4/4、`test_campaign_city_fixtures` 8/8、`test_campaign_city_rerun`、`test_campaign_rail_data` 7/7、`test_city_flak_aim`、`test_campaign_road_runtime`；城市套件 `test_city_towers`、`test_city_sites`、`test_city_nature`（含新地形 `mc-capital-bay`）、`test_city_roof_stairs`、`test_city_blast`（同上）、`test_city_tram_wires`、`test_city_repair`、`city_felling_check` 全过。
- 类型检查（映射服务端 jar）：`CampaignCityBuild` 只有原有的缺 Forge 1 条（`ServerLifecycleHooks`）。
- 预览：[海湾首都 v44/v45](../previews/city39/bay-capital-v44-v45.jpg)、[mc-coast v44/v45](../previews/city39/mc-coast-v44-v45.jpg)。
- 编译通过、离线已验；运行待验（第 4 段游戏内项；没有构建游戏 jar）。

## 7 风险与未知
- 旧首都不会自己变：已开工的城按开工时的版本重算，这是有意的（否则已建成的房子和新规划对不上）。要换新布局，只能 `/campaign cities undo <编号>` 拆掉旧首都（地面按日志恢复，玩家后来改过的不动），再用 `/campaign cities capital` 重新选址；新首都按部署的 jar 里的规划版本建。
- 填峡谷会增加填方。`mc-capital-bay` 的整坡挖方从 22 万块降到 8 万块，填方从 111 万块升到 126 万块。实机要看填土写入的耗时。
- 宽于 25 格的干谷仍按地面整坡（锥还在，但更平缓）；更宽的谷要另想办法。
- 峡谷穿出城外圈时（外圈按原样不动），城边那一端是一道和峡谷壁一样高的土墙，看上去是峡谷的尽头（合成峡谷城：圈内 71、圈外 30）。在圈内放成斜坡的话，整坡会照着斜坡把旁边的地削出锥，所以没做；墙面没砌石。
- 补街只在正东西、正南北方向跨河架桥，不跨海湾；海湾对岸的滩地留空。
- CITY-34 的"田不压城"检查原来按斜房的外接矩形算，矩形的角本是空地，会误报（mc-river-hills 1 格）。改为用斜房实际占的格子，检查的含义不变。
