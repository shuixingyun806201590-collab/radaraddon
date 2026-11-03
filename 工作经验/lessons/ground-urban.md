# 地面 AI 巷战：找不到射界就停在楼后（GV-12）

- 状态：离线对局台（城区 5 场景）已验；游戏内未验
- 适用范围：`GroundPlanner`（接敌、开火许可、途中开打、不可达）、`GroundFirePos.approach`、`GroundTacRules.fireMin/approach*`；2026-11-03
- 检索词：巷战 城区 街道 爬窝 不出击 不开火 接敌 CLOSE 射界 走廊 approach rangeMin fireMin 街口 拐角 屋顶 不可达 窄街
- 来源：[GV-12 卡](../../docs/ai/tasks/2026-11-03-gv12-reuse-graft-smoke-urban.md)、台架 `tac_urban*`

## 事实与根因
- 射击位只在本车 0–85 m 环 × 12 方位上找：60 m 环上相邻候选隔 31 m，10–12 m 宽的街基本扫不到。
- 找不到就"接敌"到离目标 `rangeMin + 20` = 80 m 停下，重搜仍空，`CLOSE` 原地不动：楼后爬窝（改前台架 120 s 0 发）。
- 开火许可要 ≥ `rangeMin` 60 m：街角 30 m 的敌人永远不打。60 m 是空旷地选位偏好，不是炮的限制（俯角够不着由火控自己拒绝）。
- T-72 宽 5 m，GV-2 净空 3.75 m：10 m 街只剩 2.5 m 可行带，局部采样爬行 1 m/s、街口冲过头掉不了头。

## 修复与无效尝试
- 有效：本车周围无射界 → 从**目标**放 64 条射线找街道走廊（地面不高过目标 1.5 m），走廊上按行程选点开过去；途中一看见就在街口开打。
- 有效：`fireMin` 15 m 作开火许可；导航到不了的点记 1200 刻。
- GV-12 无效、GV-13 有效："接敌点 N 刻没近 5 m 才重搜"（替直线时间）：GV-12 时 400 刻在 10 m 窄街让射击位轮换；GV-13 篱笆城区里直线时间中途重搜、在 12 m 街里掉头 40 s，改 300 刻后 50 s 开火（变异：一发不打）。
- 无效：接敌兜底终点不落可停格（导航去直线最近点，进反方向横街）。
- 未解：≤ 10 m 窄街驾驶（GV-2）；街边篱笆 / 矮墙可碾见 [ground-crush-nav](ground-crush-nav.md)（GV-13）。

## 下次如何验证
`python tools/ai/test_ground_tac.py --only=tac_urban,tac_urban_j3,tac_urban_duel,tac_urban_foot,tac_urban_corner,tac_urban_narrow --replay=DIR`（事件 `approach … m`、`contact: fighting from here`）；游戏内 `[GV-12] test tank … 接敌：开往有射界的位置`。

## 定位入口
`GroundPlanner.plan`（needPos 分支、approach、途中开打、stale）；`GroundFirePos.approach/unreachable`；台架 `GroundTacBench.town/urban`。
