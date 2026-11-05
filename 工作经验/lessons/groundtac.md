# 地面 AI 坦克感知 / 战术（GV-4）：视线两级判、射击位搜索、排内共享与误伤走廊

- 状态：对局台（真车闭环 + 真火控）已验证；游戏内未验
- 适用范围：`ai/ground/tac/*`（纯规则）、`ai/ground/GroundTac*`（游戏侧）、`tools/ai/ground/GroundTacBench.java`；2026-10-29
- 检索词：GroundTactician GroundPlanner GroundFirePos GroundLos 视线 射线配额 车体掩蔽 hull-down 换位 包抄 原地死战 搜索 误伤 排内共享 射程表 GroundBallistics
- 来源：[GV-4 卡](../../docs/ai/tasks/2026-10-29-gv4-tactics.md)、`tools/ai/test_ground_tac.py`

## 事实与根因
- CBC 阻力是 `a = −0.01·v`（线性，每 tick），不是 `−0.01·|v|·v`：写错后射程表只有 ~250 m，车一路"接敌"到 128 m 才开火（首发 39 s）。
- 射击位候选用 GV-2 `clear8At` 判"能停"：40–85 m 外的块导航没构建过 → 永远 −1 → 候选全废，墙后目标永远打不到。要在导航预算内 `ensureDerivedAt` 再读。
- 粗判视线每 4 m 取样会漏 1 格厚的墙；改 2 m 并明确"射线才是终判"，粗判只做早退。
- 车体掩蔽窗口 = 炮口高 − 遮蔽高：按车顶 1.4 m 只剩 0.1 m 窄到无解；改成遮蔽行走部 / 下车体 1.2 m（穿甲断履带正是打这里，TR-4），炮线再留 0.3 m 余量。
- 包抄不能围着车体搜候选：85 m 位移只换 16° 方位，走路代价总赢；要围着"包抄点"（目标 ± 70°、250 m）搜。
- 丢失目标后记忆按 ttl 过期 → 搜索半路目标被清、退回巡逻；搜索中的那条记忆要活到放弃为止。
- 失败的射击位搜索若每个规划拍重做（5 Hz），一辆车 160 次 / 90 s，预算白花；改 2 s 或移动 20 m 后重试。

## 修复与无效尝试
- 有效：`GroundBallistics` 积分表 `maxRange(dh)`（高地延伸射程）；`GroundLos.clearAbove(margin)`；`GroundFirePos.search(..., 圆心, 走廊代价)`；`GroundPlatoon.detached[]` 让交战的跟随车脱队。
- 有效：开火三闸 = 本车视线 ≤ 0.6 s 内确认 + 射程表内 + 走廊无友车（`laneClear`），共享来的位置只能开过去、不能开火。
- 无效：按预测位置的"车顶 1.4 m"算掩蔽；围车体搜包抄位；记忆 ttl 对搜索目标一刀切。

## 下次如何验证
`python tools/ai/test_ground_tac.py --verbose`（单元 18 项、15 场景、8 变异）；`--replay=DIR` 看回放；游戏内 GV-5 接 `GroundTacUnit.tick` 后 `status()`。

## 定位入口
`GroundPlanner.plan/selectTarget/laneClear`、`GroundFirePos.search/hullCovered`、`GroundSense.tick/los`、`GroundTactician.tick`、`GroundTacUnit.tick`、`GroundTacBench.run`。
