# 控制区路网（RD-1）：粗细两级 A* + 包络剖面 + 分段限速施工；桥面净宽

- 状态：离线 203 项检查通过、8 变异全捕获；游戏侧 Forge 类路径 javac 过（GV-INT）、运行待验
- 适用范围：`campaign/road/*`（纯 Java）、`campaign/CampaignRoad*`；MC 1.20.1 Forge；2026-10-29
- 检索词：`路网` `道路` `桥` `桥宽` `护栏` `RoadPlanner` `RoadRouter` `RoadProfile` `RoadSection` `road_blocks_tick` `/campaign roads`
- 来源：[RD-1 卡](../../docs/ai/tasks/2026-10-29-rd1-campaign-roads.md)、[GV-INT](../../docs/ai/tasks/2026-10-29-gv-int.md)；参考 Galin 2010、RoadWeaver（MIT，只借思路）

## 事实与根因
1. 节点间距 2.2–8 km，8 格单级 A* 要 35 万次噪声探针；32 格粗格走廊 + 8 格细格只在走廊内搜 → 4.7 万针、0.5 s。
2. 马步移动只看两端高度会"跳过"15 格峡谷：途经格逐段算坡度，给直跨（高架）备选代价；剖面 4 格加密。
3. (U+D)/2 包络在窄沟半陷半架、挖方爆炸：先闭运算（窄沟按崖顶架桥）、受限开运算（窄脊削平），再包络。
4. 整数化破坏 1:4：桥面抬高在夹紧之前；夹紧只许抬引道、不许压桥面。
5. 复用已有路要连桥一起复用，闭环边 >60% 骑已有路则丢弃。
6. 引道按到端点直线距判定，不是沿路距。7. 其他节点引道盘当禁区。
8. GV-INT：桥面原按 5 列铺装、护栏放最外铺装列 → 护栏间净宽只有 3，GV-3 真车 5 m 过不去（算错了护栏占列）。
9. `CampaignRoadCommands.png` 的 lambda 捕获循环里改过的 `minX/minZ`，无依赖的"形状编译"查不出来，Forge 类路径 `-sourcepath` 编到才报。

## 修复与无效尝试
- 单级 8 格 A*（探针 7 倍）、不做闭运算、按 cost 跳格——放弃。无平滑时丘陵折角 3–6% 可作变异证据。
- GV-INT：桥面 = 路宽 7 + 每侧 1 列 = 净宽 9（每侧 2 m 余量），护栏在第 11 列（`RoadSection` elevated 分支）；BRIDGE 掩膜半径 `halfWidth + 2.5`（`CampaignRoadBuilder`）；203 项 / 8 变异不变。lambda 改为先取 `final int ox, oz`。
- 游戏侧类只做形状编译不能当编译通过；要 Forge 类路径 `-sourcepath` 编新文件并注入错误验证编到。

## 下次如何验证
`python tools/ai/road_checks.py`（PASS、`mutations caught: 8/8`，river 场景 deck/rail/pier 都有）；预览 `docs/ai/previews/rd1-roads/*.png`。游戏：`/campaign roads plan 0` → `status`；走近节点 `preview`；河上桥护栏间应能并排放 9 格；`undo 0` 复原。

## 定位入口
`RoadPlanner.routeSlice`、`RoadRouter.moveCost`、`RoadProfile.design`、`RoadCenterline.build`、`RoadSection.ops`（桥宽）、`CampaignRoadBuilder.tick`、`CampaignRoadQuery`（GV 接口）。
