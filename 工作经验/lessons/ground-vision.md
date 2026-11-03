# 地面 AI：从全知改成靠眼睛和耳朵（GV-14）

- 状态：离线台架已验；游戏内未验
- 适用范围：`GroundSense`（vision / heard / look）、`GroundTrack.visible/ttl`、`GroundPlanner`（cueLost、绕圈搜索、接敌重搜、peekHp）、`GroundTacSense`（conceal）、`GroundNoise`；2026-11-03
- 检索词：视觉 视野 发现 全知 察觉 隐蔽 蹲 草丛 树叶 夜里 听觉 枪声 引擎 报告 情报 扫视 炮塔扫 搜索 绕圈 vanish 消失 残骸 记忆 ttl blindShots
- 来源：[GV-14 卡](../../docs/ai/tasks/2026-11-03-gv14-vision.md)、[PL-009](../../docs/ai/plans/PL-009-ground-ai-fun-20261103.md)

## 事实与根因
- GV-4…13 的候选目标每 0.2 s 都是定位：隔山也知道玩家在哪、往哪走，视线只管能不能开炮。
- 改成视觉后，所有"自己的定位"都在视线里取得：GV-13"最后定位在视线里、之后消失 = 被击毁"对走过山脊的目标也成立 → 只认停着（< 2 m/s）的。
- 听到 / 报告的模糊位置若参与"在眼前消失"判定：视线到偏出去的点是通的 → 活目标被删。听到的定位不设 `fixVisible`。
- 隔烟只能"热像跟踪"：若跟踪条件要求 1 s 内亲眼见过，进烟 1 s 就断、去搜索 → 跟踪条件看"自己传感器的定位"，亲眼见过放宽到一个烟寿命。
- 没见过的目标 30 s 就忘、接敌 8 s 就搜索 → 城区接敌没走完；墙后的炮 30 s 后忘了 → 巡逻回它的射界送死。

## 修复与无效尝试
- 有效：只听到 / 报告的目标接敌 60 s 再搜索；见过且停着的记 4 倍时间；搜索到地方绕 25 m 圈 4 个点（开到才换点）。
- 有效：报告 / 听到的位置不落进房子（误差逐步缩到同一地面高度）；近距离接敌点 20 s 内每 4 s 重搜远射界。
- 无效：搜索绕圈每点固定 6 s（坦克开不到就换，一直在墙这一侧）；绕圈前用 `drivable` 预判（导航图没建的块全判否，直接跳到最后一点）。
- 取舍：装填掩蔽只在血量 < 70 % 做（用户"老躲"），强敌巷战挨打 1 → 2 发、仍先打掉。

## 下次如何验证
`python tools/ai/test_ground_tac.py --only=vis_front,vis_behind,vis_behind_fire,vis_bush,vis_open30,vis_engine`；诊断用台架 `--replay=DIR --replay-all`。游戏内看炮塔是否扫视、背后开枪是否转过来。

## 定位入口
`GroundSense.vision/gain/heardErr/look`；`GroundTrack.visible/ttl/everSeen`；`GroundPlanner.search`；`GroundTacSense.footConceal`；`GroundNoise.record`；台架 `GroundTacBench.vis`、`blindShots`。
