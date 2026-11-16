# CITY-40 首都街墙：整街区、斜大道上的斜房开门

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：离线已验，实机待验
- 来源：用户 11-15 原话"我觉得你还是要继续精进 你看怎么做就怎么做"（接 CITY-39，用户 11-14 嫌首都太空）
- 执行：Claude（城市会话）；审查：整合会话 / 高
- 基线：`feat/terrain-bench@9ba0a721d`（接 CITY-39）｜分支 `feat/terrain-bench`；不部署、不合线
- 相关：[CITY-39](2026-11-15-city39-gap-streets.md)、[CITY-24b 放射环路](2026-11-05-city24-capital-square.md)、[CITY-34 首都外圈网格](2026-11-12-city34-town-edge.md)、[CITY-15 门](2026-11-03-city15-interiors-trees.md)。技术卡已查，没有相关不变量。
- 不许碰：Registry ID；主通道；存档键；`CityHeights.span`；路网 `PLAN_VERSION`；CITY-15 门的规则（门两侧是墙、门后是屋内、门前通街）

## 1 目标与玩家可见结果
- 首都的街两边都是房子，不再是"一侧房子、一侧别人家后院"：外圈网格的街区够两排房子背靠背。
- 广场伸出的四条斜大道两旁站满斜房，不再只是环路房子的山墙和空地。
- 普通城不变（只有斜街上的斜房也能开门，河城多几栋）。已开工的城不变。

## 2 已证事实
- v45 合成首都沿街建成率 51%，是 12 个场景里最低的（其余 52%–75%）。按格统计，没建的一半里：
  - 26% 是缺口：后面 6 格内没有房子；
  - 23% 是房子往后退了 1–6 格。
- 外圈网格：支街间距参数是 40 格（两排房背靠背加一条街）。但首都外圈同时从主街、每条放射大道、外环往外长梳子，几套叠在同一块地上，实际间距 17–30 格。一个街区只有一排房子，房子朝一条街，后院贴着下一条街。
- 斜大道：四条正好 45°。斜房的正面是一格一格的锯齿，没有一格站在直墙中间。CITY-15 的开门规则要求门两侧都是墙，所以斜大道上的斜房开门全部失败（东南那条 4405 次）。四条大道的沿街建成率只有 17%/55%/39%/52%。
- 街道重排后，第一次碰到这种后门：门外地面在整坡后比门槛高一格（整坡的草皮在规划之后才写，原来的封后门规则只看门外有没有墙）。

## 3 设计（定死）
- 规划版本 v46；`compatible` 收 46–38；旧版本按原样重算。
- 整街区（`CityPlanner.crowded`，只对首都）：梳子上的支街、横街（`comb` 两个分支、`rings`、`crossStreet`）铺之前检查。
  - 每 3 个采样点向两侧看 `w+2` 到 `BLOCK_DEPTH - w` 格（`BLOCK_DEPTH`=34，中心距；`w` 是半路宽加人行道）。
  - 超过一半的采样点旁边已经有街，这条就不铺。
  - 普通城只有一套梳子，没有叠加；在海岸小城里，被删的反而是通向海边的那条（沿岸街、第二个港池、灯塔都没了），所以不用。
- 门口补格（`angledLot`，所有城）：按原规则找不到门时，再找这样一格前墙：
  - 门外是街或门前铺装，门后是屋内；
  - 一侧是墙、另一侧缺墙。
  - 把缺墙的那一格并进房子，条件是：这格是空地、高差在地块允许范围内、它朝街那一格不在房子里。
  - 门的位置仍然尽量靠正中。
- 后门（`CityInteriors.backDoors(..., high)`，v46）：门外整坡后的地面高到门槛的，后门也封掉。
- 日志：`landmarks:` 行末尾新增 `door bays N`。
- 变异：57 不检查街区厚度；58 不在门口补格。

## 4 验收（不许删改）
- `python tools/ai/test_city_blocks.py`（`CityBlockChecks`，CityChecks 12 场景）全过：
  - 首都沿街建成率 ≥60%；
  - 首都四条斜大道各自的沿街建成率 ≥45%。
- 变异 57、58 各自被抓到。
- `CityChecks` 生产检查（`--mutation 0`，含跨场景项）全过；CITY-15 门、绕门、楼梯检查对补格的斜房同样全过。
- 普通城房子数不少于 v45。
- 不回归：`test_city_gaps`、`test_city_towers`、`test_city_sites`、`test_city_nature`、`test_city_roof_stairs`、`test_city_blast`、`test_city_tram_wires`、`test_city_repair`、`city_felling_check`、`city_mod_blocks`、`city_terraform_checks`、`test_campaign_city_*`（带 fastutil 类路径）、`test_campaign_rail_data`、`test_city_flak_aim`、`test_campaign_road_runtime`、`rail_checks`、`test_siege_rules`、`test_siege_tanks`。
- 游戏内（交整合卡清单）：
  - 新首都外圈网格的街两边都有房；
  - 斜大道两边是斜房，门在补出的那一格直墙中间，进得去、出得来；
  - 后门不朝着土坎开。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 编译：纯规划 javac 过（本卡不改游戏端代码）
- [x] 相关测试全跑，结果见第 6 段
- [x] 无吞异常
- [x] 协议、存档键、注册 ID 未改；规划版本 45→46，旧版本按原样重算

## 6 结果
- 提交：见 `feat/terrain-bench` 上 CITY-40 提交（本卡同提交）；未部署。
- 合成首都（v45→v46）：
  - 房子 846→1002；街道 156→85 条；路面 100852→80724 格（−20%）；
  - 沿街建成率 51%→67%；
  - 四条斜大道 17%/55%/39%/52% → 91%/78%/95%/78%；
  - 门口补格 148 处。
- `mc-capital-bay`（CITY-39 的复现首都）：440→493 栋。
- 普通城（v45→v46）：
  - mc-river 147→149、mc-river-hills 283→291（斜街上的斜房也能开门了）；
  - 其余 9 个场景房子数和沿街建成率一模一样。
- `test_city_blocks` 全过，变异 57（首都沿街建成率回到 53%）、58（东南斜大道回到 17%）都抓到。
- `CityChecks` 生产检查（`--mutation 0`，含跨场景项）1151 项 0 失败。
- 回归全过：
  - `test_city_gaps`、`test_city_towers`、`test_city_sites`、`test_city_nature`、`test_city_roof_stairs`、`test_city_blast`、`test_city_tram_wires`、`test_city_repair`、`city_felling_check`；
  - `city_mod_blocks`、`city_terraform_checks`（0 失败）；
  - `test_campaign_city_build` 4/4、`test_campaign_city_fixtures` 8/8、`test_campaign_city_rerun`、`test_campaign_rail_data` 7/7、`test_city_flak_aim`、`test_campaign_road_runtime`；
  - `rail_checks` 7/7、`test_siege_rules`、`test_siege_tanks` 7/7。
- 中途发现：街道重排后出现一扇后门对着整坡后高一格的土坎，已用 `backDoors(..., high)` 封掉（只对 v46 生效），首都门检查全过。
- 预览：[合成首都 v45/v46](../previews/city40/capital-v45-v46.jpg)、[外圈网格和斜大道近景](../previews/city40/capital-closeups.jpg)、[海湾首都 v45/v46](../previews/city40/bay-capital-v45-v46.jpg)。
- 编译通过、离线已验；运行待验（第 4 段游戏内项；没有构建游戏 jar）。

## 7 风险与未知
- 补出的那一格让门口外凸一格，像个小门斗。斜房的立面本来就是锯齿，渲染看不突兀；实机待看。
- 首都外圈少了约 70 条街，街区更深，背后的花园更大；如果实机觉得街区中间太空，下一步可以在大院子里放后屋或作坊。
- 只在首都去掉过密的支街；普通城如果以后也出现几套梳子叠加（例如很大的城），要再看。
