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
- 根因 1（已修）：红蓝测试坦克共用一张导航图（`GroundTacTest.map`）。每辆车给已知敌车铺 70 m 威胁代价圈（GV-11），红方的圈正好罩在蓝方脚下、蓝方的罩在红方脚下 → 本地采样"往哪走都比站着贵" → 两边原地等 20 s 以上（台架 mir_open：交战中两边都站着 94 %、最长不开炮 18.5 s；关掉威胁圈 30 %、10.4 s）。
- 根因 2：`fireMin` 15 m：城镇贴脸 11–15 m 两车并排 28 s 谁也不开炮（各自去找 64 m 外的射击位）。
- 根因 3：挨打换位找不到近处的点时落到"接敌点"搜索，开出 120–230 m（城镇空档 32 s）。
- 根因 4：两边同时打到 25 % 血 → 同时"脱离接触"退 70 m、掩蔽里再待 10 s → 17 s 空档；另一边"目标暂失"等 8 s（`lostAfter`）才去搜。
- 游戏里测试坦克有情报：每个候选目标（含 700 m 内敌方坦克）第一次出现报告一次、误差 15 m（`GroundTacTest.report`）；台架 AI 对 AI 照此设置。

## 3 做法
- 导航：代价圈带队伍（`GroundNavMap.penalize(..., team)`、`viewTeam`；`GroundNavPilot.team` 规划前设置；卡住铺的墙对所有车有效）。`GroundTacNav.avoid` 按本车队伍铺；测试坦克 `pilot.team = team`。
- 台架 `GroundTacBench`：`Scen.teams`（AI 对 AI）：每辆车同时是对方队伍的目标（代理靶跟随车体，4 发击毁），双方都走真炮控；队伍各自的规则（`--rules=` / `--rulesB=`）、编队网、友车；场景 `mir_open/ridge/urban_s1..3`（`--train` 加 s4–9 与左右互换的 x1–9，共 54 场）；指标 `endT contactT quietMax stillFrac shotsA/B hitsA/B`。
- 规则：`scootApproachMax`（换位最远开多远，超出改为沿连线压上）；训练 `fireMin`、`breakHp`、`breakHold`、`lostAfter` 等（`tools/ai/tac_train.py --sweep m1…`）。

## 4 验收（审查者逐条核对，不许删改）
- [ ] AI 对 AI 训练表（第 5 段，54 场）：选定参数对现行默认胜负不差；双方都用选定参数时，平均交战时长与最长不开炮空档都比基线短
- [ ] GV-17 的 54 场对战（`tac_train.py --seeds 9`）胜负不差、挨打不多于现行默认
- [ ] `test_ground_tac` 全过（含 AI 对 AI 新门与变异体），其余地面套件全过
- [ ] 实机：红蓝 T-72 对打不再长时间两边都不动、都不开炮；一方躲起来时另一方压上去

## 5 结果
- 导航代价圈按队伍（第 3 段第 1 条）后 mir_open：两边都站着 94 % → 30 %，最长空档 18.5 → 10.4 s；mir_ridge 93 % → 40–52 %。
- 训练：进行中。
