# RD-6 路网与城镇不再被"玩家没去过 / 水太宽"卡住

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审（离线通过；游戏侧 2 处一行改动；Forge 构建与运行待验）
- 来源：用户 11-03 "我感觉总是因为限制太多和跨海跨河的能力太弱导致一直不生成"，附 latest.log（build 1db33021）
- 执行：Claude（RD-2 执行会话）；审查：主会话 Claude / 高
- 基线：`integrate-20261014@74595090`｜分支 `fix/rd6-roads-reach`；不部署、不合线
- 不许碰：存档格式、Registry ID、主通道；已开工路不拆（RD-4）

## 1 目标
战役路网连到所有节点（不只玩家到过的）、宽水面架桥而不是留渡口缺口、城镇不再等进城路的虚拟验证。

## 2 已证事实（11-03 log 00:40–00:48）
- 测试台 `/campaign roads test` 正常：2.7 km 路 8 座桥、54 户城镇，1 分钟内建完——施工本身没问题。
- 区 2 / 区 3 规划：`v=6 e=6/6 comp=4 ferry=3`、`v=5 e=4/4 comp=4 ferry=3`：多数边是渡口（缺口 1.6–3.9 km 不建），路网碎成 4 块。
- 整段日志 0 条 `verified an edge`。`CampaignRoadVerify.settled`：两端节点须 `n.placed`；`placed` 由 `CampaignBases`:383 在玩家走近、节点方块落地后才置真 → 玩家没去过的节点，通向它的路永远不验证、不施工。
- 城镇 `CampaignCityBuild.roadEnd` 要求进城边 `CampaignRoadVerify.allowed`（已验证）→ 同样被上一条卡住（区 0/2/3 "等进城路定下"）。
- 渡口来源：`RoadParams.seaBridgeMaxSpan = 800`（更宽的水面全是缺口），`trussPerZone = 2`（一个区第三座 >300 的长桥起也成渡口）。

## 3 设计（定死）
- `CampaignRoadVerify.settled`：节点存在、未失效、不在转移中即可（选址在建点时就定了）。
- `RoadParams.seaBridgeMaxSpan` 800 → 4000，`trussPerZone` 2 → 8。
- `CampaignCityBuild.roadEnd`：进城边已规划即可，不等验证。
- 明确不做：已建好的旧渡口不自动补桥（重规划或 `undo` 后重来）。

## 4 验收（不许删改）
1. `python tools/ai/road_checks.py` → PASS、production 0 失败、变异全捕获。
2. 全区表 12 区 `ferry` 全为 0（旧参数下多区有渡口）。
3. 游戏内：新开或 `/campaign roads undo` 后重规划的区，`status` 里 `ferry=0` 或很少；不去节点也会出现 `verified an edge` 并开修；城镇在玩家靠近时开始建（不用等路验证）。

## 5 自检 / 6 结果
- 推送 `origin/fix/rd6-roads-reach`；`road_checks.py --no-preview`：production 579/0，变异 38/38（新增 `short-sea`：海桥上限回到 800 时 1200 宽海面场景变渡口被抓）。
- 旧 RD-3 13b 两个海峡场景本身就是"800 上限"语义：改在场景里把副本参数设 800，其余不变。
- 新场景 `wideSea`：1200 宽、无路可绕 → 1 个连通块、0 渡口、海桥 1207。
- 游戏侧改动只编译待 Grok（Forge 构建），运行待验。
- 全区：`ferry=0` 12/12；海桥最长 3483；每区取柱均值 71 499、最坏 137 494（@2.5 ms ≈ 179 / 344 s，比 RD-5 多约 30%：多出来的是长海桥的规划）。

## 7 风险
- 3 km 级海桥每座数万方块，施工时间与光照更新相应增加；`road_blocks_tick` 限速。
- 节点日后搬迁时已开工的路照 RD-4 保留。

## 8 审查结论（审查者填）
