# 城镇里地面车全部"no path"、隔街看不见：悬空锁链被当成地面（GV-16c）

- 状态：根因由日志 + 城镇生成源码证实；修复离线已验 / 编译通过，运行待验｜2026-11-03
- 检索词：no path 导航 5 不动 看不见 城镇 city 电车 tram 接触网 锁链 chain 高度图 heightmap MOTION_BLOCKING 悬空 过街 overhang
- 来源：[GV-16 卡第 6 段](../../docs/ai/tasks/2026-11-03-gv16-ifv-taov-hp.md)

## 事实
- 城镇电车（integrate `CityPlanner.tramAlong`）：轨道上方 7 格顺街一条锁链，每 12 格离地 8 格横跨整条街一条锁链。锁链挡运动 → 在 `MOTION_BLOCKING(_NO_LEAVES)` 高度图里；寻路地形和视线都拿高度图顶当地面 → 街道成了 7–8 m 高的墙。
- 症状：测试车刚造好就是导航模式 5（FAILED）、事件 `no path`，2 m 内不动；隔 38 m"开火闸 看不见"。日志里没有 `[GV-16] routed …` 行，因为失败不算"在跟路线"。
- 修法：`nav/GroundColumnFloor`（纯规则，有单元检查）+ `GroundColumnRead`（游戏侧读列）：顶上 ≤2 层细东西（锁链 / 铁栏杆 / 灯笼 / 半砖）、下面 ≥3 格无碰撞净空、再往下有地面 → 取下面的地面。地形、视线、战役刷车点共用。

## 无效 / 别做
- 别改成"穿过任何悬空物找下面的地面"：整块桥面下面是水，桥就没了；房顶下面会变成"地面"，视线会穿房子。
- 别只看"no path"：现在事件会写 `no room at start (widest …)` 或 `nothing nearer the goal reachable`，先分清哪种。

## 下次如何验证
`python tools/ai/test_ground_nav.py` 的 `column floor` 行；实机在城镇主街刷 T-72，日志不再有 `no room at start`，`开火闸` 不再是"看不见"。
