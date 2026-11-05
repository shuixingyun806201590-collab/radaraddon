# 控制区路网（RD-1/RD-2）：两级 A*、包络剖面、限速施工；一针 = 一条噪声柱

- 状态：RD-2 离线 road_checks 全过、12 变异全捕获；游戏侧对 vanilla 1.20.1 javac 过；Forge 全量编译、运行待验
- 检索词：`路网` `桥` `规划卡住` `planning zone` `getBaseColumn` `噪声柱` `RoadPlanner` `/campaign roads`
- 来源：[RD-1](../../docs/ai/tasks/2026-10-29-rd1-campaign-roads.md)、[RD-2](../../docs/ai/tasks/2026-10-30-rd2-roads-ingame.md)

## 事实与根因
1. 2.2–8 km 的边：32 格粗格走廊 + 8 格细格只在走廊里搜；途经格逐段算坡；窄沟闭运算架桥、窄脊开运算削平；桥面在整数夹紧前抬。
2. 桥面净宽 9（护栏在第 11 列），GV 真车才过得去。复用已有路连桥一起复用，闭环边 >60% 骑已有路就丢；引道按到端点直线距；别的节点引道盘当禁区。
   游戏侧只做无依赖形状编译不算编译通过（GV-INT 漏了 lambda 捕获）。
3. RD-2：一针实测 vanilla `getBaseHeight` 2.0–2.45 ms，RD-1 一针调两次（≈4.5 ms），估 0.1–0.5 ms 错一个量级。真实 12 边形全区旧代码 17.5 万–194 万柱 = 6.6–73 分钟，实机 3 分钟无结果。放大器：粗格按 8 格算长度/坡度（坡 ×4）、走廊落空/最后一次改道全区细格搜、可采纳启发 ×1.0 椭圆泛洪、长水面"禁格再搜"泛洪整块陆地。
4. 渡口只把最长一段水面标 GAP；GAP 进了复用掩膜被后续路线骑；样条切角让中心线坡到 0.5。
5. RD-5：保留的渡口边没算进拓扑"已连"，每次重规划都再出一条渡口 → 平行路、桥上互压护栏；渡口对算已连、陆块仍分离（[RD-5](../../docs/ai/tasks/2026-11-02-rd5-roads-churn.md)）。

## 修复
- 一针一柱 `getBaseColumn`（与两次 getBaseHeight 1500 柱零差异）；粗格按自身格长；粗格带水面连续长度剪枝 + 按边长的探针预算，找不到短渡走渡口并记"分离"，环路直接丢；细格只在走廊（±2，落空 ±6 一次）；启发 粗 3 / 细 2 / 环路 1.6。全区均值 5.6 万柱、最坏 9.4 万（@2.5 ms ≈ 140 / 235 s）。
- 观测：`status` 有阶段、进度、探针 ms/针、A*、预计剩余、CPU%、卡住；每分钟进度日志，60 s 无进展 WARN 带栈，300 s 超预算 WARN，20 分钟超时 failed；`nearest` 给最近路段方向距离。

## 无效尝试
单级 8 格 A*；细格权重 2.5–3（折角门挂）；环路也贪心（第二座桥）；粗格预算 24 柱/格（能绕判成渡口）；按扩展数封顶（缓存扩展不花钱）；禁区先判（实测只省 2 柱，非根因）。

## 验证
`python tools/ai/road_checks.py`（PASS、全区表、变异全捕获）；`python tools/ai/road_column_bench.py`（联网，测一针）。游戏：`/campaign roads status`、`nearest`、`preview`、`undo 0`。

## 入口
`RoadPlanner.routeSlice`、`RoadRouter.moveCost/spanLimit`、`RoadHeights`、`CampaignRoadNoise.column`、`CampaignRoadJob.watch`、`RoadSection.ops`。
