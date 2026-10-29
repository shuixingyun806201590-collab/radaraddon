# 控制区路网（RD-1）：粗细两级 A* + 包络剖面 + 分段限速施工

- 状态：离线 203 项检查通过、8 变异全捕获；游戏侧未编译（无 Forge 依赖）、运行待验
- 适用范围：`campaign/road/*`（纯 Java）、`campaign/CampaignRoad*`；MC 1.20.1 Forge；2026-10-29
- 检索词：`路网` `道路` `桥` `RoadPlanner` `RoadRouter` `RoadProfile` `RoadSection` `road_blocks_tick` `/campaign roads`
- 来源：[RD-1 卡](../../docs/ai/tasks/2026-10-29-rd1-campaign-roads.md)；参考 Galin 2010《Procedural Generation of Roads》、RoadWeaver（MIT，只借思路）

## 事实与根因
1. 节点间距 2.2–8 km，8 格单级 A* 在 6 km 场景要 35 万次噪声探针（每针一条噪声柱）。改成 32 格粗格找走廊、8 格细格只在走廊（±2 粗格）内搜，探针降到 4.7 万，规划 0.5 s（合成地形）。
2. 马步（2,1）移动若只看两端高度会"跳过"15 格宽的峡谷：代价要按途经格逐段算坡度，并给"直跨"（高架）一个备选代价；剖面按 4 格加密采样，否则窄沟不出现在剖面里。
3. 剖面取"纯挖包络 U 与纯填包络 D 的均值"在窄沟会半陷半架、挖方爆炸（8548 格）：先对目标高程做宽 48 格的灰度闭运算（窄沟按崖顶架桥）和受限开运算（≤2×cutLimit 的窄脊削平），再做包络。
4. 整数化会破坏 1:4 坡度：桥面抬高要在整数夹紧之前做；夹紧只许抬引道、不许压桥面（先倒序后正序各一遍 max）。
5. 复用已有路要连桥一起复用（走已有路格代价=长度，不再计桥/土方），否则第二条过河路会另建一座桥；闭环边若 >60% 骑在已有路上说明已被服务，直接丢弃。
6. 引道（apron）要按到端点的直线距离判定，不是沿路距离：路在节点旁扭动时沿路 20 格只到直线 10 格，会在节点垫板里施工。
7. 其他节点的引道盘要当禁区：复用让闭环边擦着别的节点过，施工会打到它的部件。

## 修复与无效尝试
- 单级 8 格 A*：可行但探针 7 倍（放弃）。(U+D)/2 不做闭运算：峡谷半陷（放弃）。按坡度 cost 的格子跳过检查：峡谷被"跳过"后施工时才发现 26 格高差（放弃）。
- 直线判定 heading kinks 门槛 2%：无平滑时丘陵 3–6% 必然触发，可作变异证据。

## 下次如何验证
`python tools/ai/road_checks.py`（PASS、`mutations caught: 8/8`）；预览 `docs/ai/previews/rd1-roads/*.png`。游戏：`/campaign roads plan 0` → `status` 看 `plan=…ms`；走近节点 `/campaign roads preview`；`undo 0` 后方块复原。

## 定位入口
`RoadPlanner.routeSlice`（两级 A*/改道/渡口）、`RoadRouter.moveCost`（代价）、`RoadProfile.design`（剖面）、`RoadCenterline.build`（样条/台阶）、`RoadSection.ops`（断面→方块操作）、`CampaignRoadBuilder.tick`（限速施工）、`CampaignRoadQuery`（GV 接口）。
