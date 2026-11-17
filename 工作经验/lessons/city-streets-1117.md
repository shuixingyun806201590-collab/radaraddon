# 城里街道加宽给坦克走（CITY-46）：先量坦克，再改宽度，连锁问题逐个找根因

- 状态：离线已验（12 场景、v50 逐块不变）；地面 AI 台见任务卡；容器真游戏、用户实机待验。最后核验 11-17
- 适用范围：`campaign/city/CityPlanner`、`CityParams`（规划 v51）；`tools/ai/city-tests/CityTankChecks`；Minecraft 1.20.1
- 检索词：`街道宽度` `AI坦克寻路` `街口` `路灯` `电车杆` `背靠背` `滨水街` `货运岔线` `电车站` `CityTankChecks` `MUT_NARROW_STREETS`
- 来源：用户 11-17 原话"扩大街道 还是感觉街道不够宽 导致ai坦克之类的寻路困难"；[CITY-46](../../docs/ai/tasks/2026-11-17-city46-wide-streets.md)；参考场景 [TK-020](../tech/TK-020-town-nav-refs.md)

## 事实
- 先做了量尺（`CityTankChecks`）：T-72 中心离障碍 3.75（GV-2 净距）+ 半格才算"站得下"，4.8 才能原地转。v50 的城 11 宽支街上能站的 91–98%，连到广场的只有 35–91%。卡住坦克的不只是宽度：路灯、电车杆、跨街吊线立在街口，正好掐断路口。
- 只加宽不够：街口不立东西（旁边 1–2 格还是街就算街口）这一条同样重要。
- 加宽后连锁问题都在"别的东西按旧宽度算好的位置"上：海防炮台、港池、港口街与码头、货运岔线、电车站、广场环、地块深度。每个都要找到具体是哪段代码按旧宽度算的，不能调门槛。
- 版本门控：所有新规则写成 `p.version >= 51 && !MUT_NARROW_STREETS`。v50 及以前的城（已建好的）必须逐块不变——用规划哈希对比 plain/coast/riverside/bay 的 v50 规划。
- 新几何会让旧规则"自动成立"：v51 首都外圈街区临街正好放一栋百货大楼、两侧都是支街，去掉"要在街角"的规则结果也一样（等价变异）。这时把变异放到规则还起作用的场景查（v50 首都，`CITY_VERSION=50`），别删变异。
- 一个城的改动会让别处"变得可达"：v51 补街铺进了海湾首都的一块地，让旁边半岛从陆路走得到，检查才发现它整片没街（v50 也没有，只是不计）。
- 城里随机数是一条链：主街上任何一块地的放法变了，后面所有房子、海军建筑、高射炮位都会变。动主街逻辑后，所有场景都要重跑，别只看改的那个城。

## 修复与无效尝试
- 有效：背靠背地块各占一半深度（不小于楼芯）；滨水街身后不够一排房子深就不铺；下层码头边缘被街坡顶高的格不算码头；货运线清场不拆码头护墙栏杆；电车站放不下时本采样点往前挪几格、第一个站可以再往外找一段。
- 无效：
  - 电车站放不下就"留空等下一个采样点"：coast 的站哪都放不下，整段主街空着，海军建筑少两种；限 2 次也会让 plain 临街率从 66% 掉到 61%。
  - 港口街后移 1 或 1.5 格"刚好让入海口过"：结果随岔线和高射炮位乱跳，是碰运气，不是根因。
  - 放大货运岔线的搜索预算：岔线位置本身被码头护墙占了，预算再大也找不到。
  - 广场挪位（两次）：coast 海军 CITY-19 掉。
  - 河岸码头 d0、先对岸出发的补街、给院子补水坑：都没用或带来新问题。

## 下次如何验证
1. 编译 `campaign/city` + `campaign/rail` + `tools/ai/city-tests` 到临时目录，`CityChecks <dir> --no-preview`（`CITY_ONLY` 分三组并行，约 20 分钟）。
2. 看每个场景的 `CITY-46 tank:` 行；`TANK_MAP=前缀` 出图，`TANK_WHY=1` 列出挡路的东西。
3. v50 哈希：同一份源码按 `forVersion(50)` 规划，和改动前的哈希比。
4. 地面 AI 台：`python tools/ai/test_ground_chain.py --only w_town,w_capital,w_ring,car_w_town,car_w_capital,car_w_ring --verbose --no-mutants`。

## 定位入口
`CityPlanner.inMouth/dry/lay/backToBack/quayCrowded/shoreCrowded/landmark`（电车站）、`greatPort`（港口街 `streetBack`、码头边缘）、`layFreight`（栏杆）、`CityTankChecks.gates`。
