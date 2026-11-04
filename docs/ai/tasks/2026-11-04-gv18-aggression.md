# GV-18 AI 对 AI 不再对峙蹲坑：主动出击（AI 对 AI 台架训练）

> 给执行者：这张卡就是你的提示词。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：进行中（台架与第一处根因已推；训练中）；游戏内待验
- 来源：用户 11-04："怎么说呢 他们对峙时间太久了 两边就纯蹲坑 这个是个问题 ai要学会主动出击 不然玩家容易感觉无趣"
- 执行：Claude（GV-15 会话，11-04）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac）
- 审查：主会话 Claude / 高
- 基线：`feat/gv8-turret-assemble@cf41ebfa`｜分支：只推 `feat/gv8-turret-assemble`
- 部署：本卡不部署
- 相关技术卡：已查，无战术层专卡；经验 [groundtac](../../../工作经验/lessons/groundtac.md)、[ground-urban](../../../工作经验/lessons/ground-urban.md)、[ground-move-fire](../../../工作经验/lessons/ground-move-fire.md)；前序 [GV-17](2026-11-04-gv17-move-fire.md)
- 不许碰：炮控（`gun/GroundGunnery`）、驾驶层、步战车规则（`GroundTacRules.ifv()`）

## 1 目标与玩家可见结果
红蓝 T-72 对打（`/radar_gv3` 测试坦克）不再长时间两边都站着不动、谁也不开炮：看得见就打、挨打换位不跑出战斗、贴脸也开炮、对方躲起来就压上去找。参数由 AI 对 AI 台架训练选出，不能因此更容易输给现行打法。

## 2 已证事实
- 台架 GV-13 对战的"敌人"是站着不动的脚本靶车，台架上从未出现过两边都是 AI 的对峙；GV-17 的训练也测不到。
- 根因 1（已修）：红蓝测试坦克共用一张导航图（`GroundTacTest.map`）。每辆车给已知敌车铺 70 m 威胁代价圈（GV-11），红方的圈正好罩在蓝方脚下、蓝方的罩在红方脚下 → 本地采样"往哪走都比站着贵" → 两边原地等。用户 11-04 日志：20:52–21:00 两车相距 80–100 m，每 15 s 都是"看不见 | 15 s 内移动 0–3 m"、`route FOUND`、驾驶 IDLE 刹 1.0；蓝车死后红车"无目标巡逻"仍 45 s 不动（圈 20 s 才过期）。台架 mir_open：两边都站着 94 %、最长不开炮 18.5 s；修后 30 %、10.4 s。
- 根因 2：受伤 25 % 后低于 `reengageHp` 0.3 → "重伤，隐蔽待机"永远不出来（城镇对战空档 30–60 s、不分胜负）。
- 根因 3：只听到 / 报告的目标要等 `cueLost` 60 s 才搜；两车各自开到能看见对方 45 s 前引擎声位置的地方，看到空地就等（mir_urban）。
- 根因 4：`fireMin` 15 m：城镇贴脸 11–15 m 两车并排 28 s 谁也不开炮；挨打换位找不到近处的点时落到"接敌点"搜索，开出 120–230 m。
- 无效：所有情况都不撤（`breakHp` 0.2）——打不过的炮（2–3 s 一发，tac_reverse / tac_break_dry）必死，脚本对战输 3–4 场；按"看见的对方射速"区分势均力敌（`breakHpEven`）——困难敌炮只在看见我们时才开，射速暴露太晚，仍输 3 场。
- 游戏里测试坦克有情报：每个候选目标（含 700 m 内敌方坦克）第一次出现报告一次、误差 15 m（`GroundTacTest.report`）；台架 AI 对 AI 照此设置。

## 3 做法
- 导航：代价圈带队伍（`GroundNavMap.penalize(..., team)`、`viewTeam`；`GroundNavPilot.team` 规划前设置；卡住铺的墙对所有车有效）。`GroundTacNav.avoid` 按本车队伍铺；测试坦克 `pilot.team = team`。
- 台架 `GroundTacBench`：`Scen.teams`（AI 对 AI）：每辆车同时是对方队伍的目标（代理靶跟随车体，4 发击毁），双方都走真炮控；队伍各自的规则（`--rules=` / `--rulesB=`）、编队网、友车；场景 `mir_open/ridge/urban_s1..3`（`--train` 加 s4–9 与左右互换的 x1–9，共 54 场）；指标 `endT contactT quietMax stillFrac shotsA/B hitsA/B staleShots`；回放记开火闸变化。
- 规则（可训练）：`scootApproachMax`、`emptyLook`（视线对着认定位置却没看见 → 立即搜）、`breakHpEven / reengageHpEven / outgunTicks`（默认关）。默认开：`shotKillTicks`（站着的目标在我们一发后 3 s 内消失、最后一次是本车定位 = 打掉，不回头搜残骸）。
- 测试：门 `staleShots ≤ 0`（不往一秒多没定位的目标开炮）；变异体锚点对到新代码（丢失搜索、脱离、接敌点、消失 = 打掉、往烟里打）。

## 4 验收（审查者逐条核对，不许删改）
- [ ] AI 对 AI 训练表（第 5 段，54 场）：选定参数对现行默认胜负不差；双方都用选定参数时，平均交战时长与最长不开炮空档都比基线短
- [ ] GV-17 的 54 场对战（`tac_train.py --seeds 9`）胜负不差、挨打不多于现行默认
- [ ] `test_ground_tac` 全过（含 AI 对 AI 新门与变异体），其余地面套件全过
- [ ] 实机：红蓝 T-72 对打不再长时间两边都不动、都不开炮；一方躲起来时另一方压上去

## 5 结果
- 导航代价圈按队伍（第 3 段第 1 条）后 mir_open：两边都站着 94 % → 30 %，最长空档 18.5 → 10.4 s；mir_ridge 93 % → 40–52 %。
- 训练：进行中。
