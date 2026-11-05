# 战区战斗机保持距离、进攻性弱（AGGR-1）

- 状态：已改，离线台架 + 源码契约过；编译待验（本容器无 Gradle）、游戏内待验
- 适用范围：`ai/FighterAirPilot`（graph BVR 路径）、新 `ai/CampaignFighterPress`；2026-11-05
- 检索词：`applyBvrEnvelope` `bvrSeenStandoff` `bvrPass` `BVR_FAR_MIN` `FOX2_PREF` `TURN_BEAM` `CampaignFighterPress` `pressAct`
- 来源：用户 11-05 “战区 noxes 总是保持距离发射导弹，进攻性太弱”；任务卡 [AGGR-1](../../docs/ai/tasks/2026-11-05-aggr1-campaign-fighter.md)

## 事实
- 战区 noxes（CampaignSiege 栏位 0/1、巡逻/增援 FIGHTER）不是新 AI（`CampaignSiege.newAi` 不含 0/1），也不是 TacPlanner/ACM（默认关）/AcePilot（只管 `u.ace`）。交战时 `CampaignBodies.holdsPilot` 放手，由 `BvrAirGhost` → `FighterAirPilot` 飞；绑定时 `airProgram(...,bvr=FIGHTER)` 给 BVR 图（FOX2 和 FOX3 都是）。
- 保持距离来自 `applyBvrEnvelope`：没到过 1600 先 SEPARATE；每打两发雷达弹 SEPARATE 到 2200；红外两发 SEPARATE 到 450。发射只在固定距离档（雷达 800–2200、红外 85–800，<450 再 20% 掷骰）。来袭导弹：图里 CHAFF→TURN_BEAM 循环，只要告警在就一直侧飞，次数时长都没上限。

## 修复
- 新顶层纯类 `CampaignFighterPress`：一直 FACE 逼近，≤250 机炮，<25 只防撞；发射不看距离档，只看 ≥85（原红外最小，防自伤）、武器射程（红外 800 / 雷达 2200 或雷达图 rMax）、机头、一次一发（下一发等上一发约飞完：range/200×20 tick，30–200）；来袭时 90° 三九，拉开 ≥300 / 200 tick / 告警消失 20 tick（至少 40）即结束，每目标最多 3 次、间隔 200 tick。
- `FighterAirPilot` 只在 `applyBvrEnvelope` 之后叠一层 `applyPress`，`tickBvr` 加一个守卫，`applyGraphMotion` 加一个规避分支；`pressAct` 每拍先置 -1，只有战役 FIGHTER noxes（非 ace、BVR 图、空中目标）才置位。旧包线/发射/存档函数逐字未动。关闭：`-Dradaraddon.campaignFighterStandoff=true`。

## 无效/不做
- 不改 `applyBvrEnvelope`/图节点：它们也飞 DS、/cai、野生 noxes，`test_ai_close_guns` 钉着它们的文本。
- 只放开距离档、不加发射节奏：所有雷达弹在 2200 附近几秒内打光（台架 100% ≥1600），分布照样集中在远距。

## 验证
`python tools/ai/test_campaign_fighter_press.py`（BEFORE 模型 9 项验收失败；10 个变异体全抓到）。游戏内：战区里被 noxes 盯上后，距离应一路缩短、近距也会发导弹，躲导弹时侧飞后再追回来。
