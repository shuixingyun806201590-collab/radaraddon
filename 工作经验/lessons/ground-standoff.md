# 地面 AI：红蓝 T-72 对峙蹲坑（GV-18）

- 状态：离线 AI 对 AI 台架已验（54 场 × 两种对局 + test_ground_tac）；游戏内未验
- 适用范围：`nav/GroundNavMap`（代价圈队伍）、`GroundNavPilot.team`、`GroundTacTest`（测试坦克队伍）、`GroundPlanner`（reengage / emptyLook / scoot 上限 / 丢失搜索）、`GroundSense`（打一发后消失 = 打掉、对方射速）、`GroundTacBench` AI 对 AI；2026-11-04
- 检索词：对峙 蹲坑 不动 红蓝 威胁圈 代价圈 viewTeam 共用导航图 重伤隐蔽 reengageHp 搜残骸 shotKill emptyLook AI对AI mirror
- 来源：[GV-18 卡](../../docs/ai/tasks/2026-11-04-gv18-aggression.md)、用户 11-04 日志（20:52–21:00 两车 80–100 m 互不动）

## 事实与根因
- 红蓝测试坦克共用一张导航图；每车给已知敌车铺 70 m 威胁代价圈（GV-11）→ 对方的圈正好罩在自己脚下 → 本地采样"往哪走都比站着贵"→ 驾驶 IDLE 刹 1.0、`route FOUND` 却不动；敌车死后圈还在 20 s。
- 台架"敌人"一直是脚本靶车，从未有两边都是 AI 的对局；GV-17 的训练测不到对峙。
- 4 发击毁时血量只会是 75 / 50 / 25 %：`reengageHp` 0.3 = 25 % 后永远"重伤，隐蔽待机"；`breakHp` 0.3 与 0.45 完全一样。
- 只听到的目标等 `cueLost` 60 s：两车各自看着对方 45 s 前引擎声的位置干等。
- 撤退中打掉目标、隔自己的烟跟踪、1 s 后视线断 → "在眼前消失"不成立 → 撤完回来搜残骸（基线不搜只因为永远躲着）。

## 修复与无效尝试
- 有效：代价圈带队伍（`penalize(..., team)`、`viewTeam`），卡住的墙对所有车。训练选定 `reengageHp` 0.2、`emptyLook` 100、`lostAfter` 60、`fireMin` 8、`scootApproachMax` 80、`breakHold` 100；`shotKillTicks` 60（站着的目标在我们一发后 3 s 内消失且最后是本车定位 = 打掉）。步战车 `ifv()` 保持旧值。
- 无效：所有情况都不撤（`breakHp` 0.2）——2–3 s 一发、打不死的炮必死，脚本对战输 3–4 场。按对方射速区分势均力敌（`breakHpEven`）——敌炮只在看见我们时才开，射速暴露太晚，仍输 3 场。只听到的目标少等（`cueLost` 400）——更容易输。
- 坑：`pkill -f <模式>` 会杀掉自己的 shell；`kill -STOP` 后台训练会被结束。

## 下次如何验证
`python tools/ai/tac_train.py --sweep m5`（AI 对 AI，54 场 × 对默认 / 双方同参数）；`python tools/ai/test_ground_tac.py`（`mir_*` 门：分出胜负、两边都站着 ≤ 70 %、最长不开炮 ≤ 25 s）。游戏内：`/radar_gv3` 红蓝各一辆，看 `[GV-12] held 15 s without a shot` 与 `[GV-16] routed … without moving` 不再连刷。

## 定位入口
`GroundNavMap.penaltyAt/penalize`、`GroundNavPilot.tick`、`GroundTacNav.avoid`、`GroundPlanner.plan`（reengage / empty / lost）、`GroundSense.tick`（gone / afterOurShot / fireGap）、`GroundTacBench.mirror/proxyAt`、`tac_train.main_mirror`。
