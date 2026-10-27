# GF-1 对地机自动编队、远处集结、并排攻击成"轰炸面"

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；纯规则与机动台对拍 + 闭环过；改动的游戏侧文件对真实 Forge 编译无错，整包交 Grok；运行待验）
- 来源：用户 10-27 "继续研究我们mod在控制区操控ai 大概是让对地机学会编队飞行 一起轰炸成轰炸面"；问答拍板："我的意思是自动组队 ai机会主动寻找当前控制区里面附近1500格内为大类的飞机组成攻击编队（如果附近确实没有的话还是单机执行任务 但如果执行完攻击一次后附近找到了符合型号的大类飞机就主动一起编队 在远距离组成编队队形后才来攻击玩家 大类飞机的意思就是 jh17 s25型和jh17 普通火箭弹型号就是同一大类的飞机"；掉队："补位继续"
- 执行：Claude（本会话，Opus 5.5 / 高）；允许替代：无
- 准入：GA-1…GA-7、CZ-1 已推；能推送 GitHub
- 审查：Claude Fable 5.1 / 最高；专责验收：无
- 基线：`integrate-20261014@87db55d5`｜分支 `feat/contest-front-v2`（完成后合入 `integrate-20261014`）
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署；无协议、无存档、无新注册
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（持杆者、PROGRAM）；[GA-1](2026-10-25-ga1-ground-attack-ai.md)；[CZ-1](2026-10-25-cz1-campaign-new-aircraft-nuke-intercept.md)
- 不许碰：旧 AI、战役机种表与存档、Registry ID / NBT / 协议；GaPlanner 只加 hold 一条输入（不改单机行为）

## 1 目标与玩家可见结果
- 同一"大类"的对地机自动组队：火箭弹 jh17 与 S-25O jh17-s25 一类（俯冲），jh17-bomb/noxes-bomb 一类（高阻弹低空通场），jh17-jdam/noxes-jdam 一类（抛投）；核弹机永远单飞。
- 只在同一控制区（战役据点）内、1500 格内组队，最多 4 架；正在攻击（俯冲、拉起、U 转、脱离）的飞机不加入，打完这一轮再组队；附近没有就照旧单机打。
- 组队后：长机在目标 2.5 km 外慢速盘旋等僚机就位（最多 90 s），僚机挂在"长机→目标"轴线上、按自己的航线偏移和纵向间隔排开；就位后一起进场。
- 进场：长机开始攻击时，每架僚机（在自己位置已落后长机足够距离后）开始自己的一轮，目标点横向偏到自己的航线上，按纵向间隔跟进（速度微调）。结果：
  - 高阻弹：每架 6 颗一串，航线相隔 30 m（左右交替），三机约 80 × 90 m 连续的轰炸面（每颗伤害半径约 12 m）。
  - 火箭弹/S-25O：各自 50 × 20 m 打击矩形左右并排（航线相隔 20 m）。
  - JDAM：都在右侧航线、相隔 300 m 依次抛投，全体向右 U 转；僚机 JDAM 的 GPS 点在目标旁自己的航线上。
- 掉队/补位：长机被击落由 2 号接任并重新集结；僚机规避导弹后自动归队；离长机 3 km 以上 30 s 则退出编队。
- `/radar_ai strike show <船号>` 多一行：长机/几号僚机、几架、集结中/带队攻击/跟随攻击/保持队形。

## 2 已证事实
- 【源码】战役对地机由 `CampaignAiPilots.adopt → GaDriver.adopt` 驾驶，`FLOWN` 记据点中心；栏位 AIR 2 + 轰炸 1（失败加栏），jh17/jh17-s25 同在空中栏位，所以俯冲类在争夺战中最常凑成两机。
- 【源码】`GaPlanner` 里 APPROACH→DIVE 同一 tick 落到高阻弹分支时，弹数仍是上一轮的 0（GaPilot 下一 tick 才装填）→ 直接结束这一轮。原来只有第一轮从进场转入（起始满载规避了），集结后从进场转入会每轮都踩到；改为"开始那一 tick 不因 0 颗结束"。
- 【源码】`TacSense.near` 250 m 内最近船，`GaPlanner` SEPARATE 在相对接近时触发：编队成员彼此也算，靠几何不让它触发。
- 【源码】高阻弹 `HIGHRES_POWER` 14 → `bombHurtRadius` = 6 + 14 × 0.42 ≈ 11.9 m。
- 【机动台迭代，均有对应修正，见第 3 段注释】楔形 60 m 槽位 → 进场时僚机与长机并排、互相超越触发避撞；槽位跟长机航向 → 长机转入时僚机甩到前面；直线截获盘旋中的长机 → 永远追不上；2.5 km 外直接转入俯冲 → 俯冲太浅火箭打不出去；JDAM 长机 U 转扫过后方僚机。

## 3 设计（已实现）
- 纯规则（`ai/tac/`，全部顶层类，机动台 `tools/ai/tac_viewer.html` 块 `ga_flight` 逐行镜像）：
  - `GaFlight`：family；lane/trail（俯冲 20/250，高阻 ±30/120，JDAM 右侧 30/300）；`axis`（长机→目标，否则航向）；`slot`（轴线上按 lane 横移、按 trail 后移）；`plan`：LEAD 把 GaWing.hold 交给 GaPlanner（JDAM 编队长机固定右 U 转）；WING 在攻击外先跑一次 GaPlanner（hold、无 AGM，地面/导弹/避撞仍优先），否则 `keep`（800 m 外限 5 s 提前量截获，近处跟槽位、取消对长机与最近船的接近速度）；长机进入 DIVE/LOFT/TOSS 且本机已落后到 trail−60 m → 本机 startDive（当 tick 只转向，下 tick GaPilot 装填）、目标横移到 lane、每个长机 pass 只加入一次；攻击中按纵向误差 0.25 m/s/m（±12）调速；自己 egress 完回到 ORBIT/PATROL/APPROACH 即归队。
  - `GaFlightBook`：每次 update 先清理（不在、换类、换区、离长机 >3 km 满 30 s 退出；长机没了按名次接任；剩一架解散；成员变化重置集结钟与 ready），再按船号给单飞的空闲飞机找 1500 m 内有空位且空闲的同类同区长机，否则与最近的同类同区单机组新队（小船号为长机）。
  - `GaWing`、`GaFlightMember`：数据类。`GaMode.FORM` 追加在末尾。
  - `GaPlanner`：新输入 `GaPicture.hold`（不开始新一轮；进场到 2.5 km 停、盘旋半径 2.5 km、慢 10 m/s）；从 >1.8 km 的盘旋放行时先 APPROACH 再在 1.5 km 俯冲；高阻弹"0 颗结束"不在开始那 tick 生效。
- 游戏侧：`GaPilot`（loadout、`flight` GaWing、僚机用长机目标、`GaFlight.plan`、JDAM lane 偏移经 `JdamTrack.offset`、show 行）；`GaDriver.flights`（每世界一本 book，每 20 tick 更新：family、zone = `CampaignAiPilots.zone` 否则 "free"、free = 非攻击中；每 tick 给 GaWing，长机 hold = 有僚机 ∧ 不在攻击 ∧ 未 ready ∧ 集结 < 90 s，全员入槽则 markReady；长机攻击中重置集结钟）；`CampaignAiPilots.zone`。
- 明确不做：跨机种混编；改战役出机数量（编队来自已有栏位/加栏/非战役刷出的同类机）；机动台 3D 页面的多机显示（闭环在测试与本卡截图里）。

## 4 验收（不许删改）
1. `python tools/ai/test_ga_flight.py` 全过：纯核心单独编译；Java 与机动台在 800 个编队局面与 2400 次 book 更新上一致；javac 规则 32 条（大类、1500 m、同区、攻击中不组、最多 4、长机接任、远离 30 s 退出、换类退出、航线/纵距、槽位轴线、长机 hold、僚机 FORM/导弹优先/只从后方加入/每轮一次/调速）；闭环 7 局 240 s（三机高阻弹集结后一起 ≥2 轮、进场纵距、轰炸面 ≥55 m 横 × ≥40 m 纵且各机在自己航线；同类两机火箭打击面并排；单机先打一轮再组队；长机被击落 2 号接任；僚机规避导弹后归队再攻；不同类不组；JDAM 两机错开抛投、避撞 ≤4 次；全程离地 >30 m、机间 >45 m、无 NaN）；接线与无 lambda。
2. 变异：机动台 `LANE_BOMB` 30→32 → 对拍 FAIL。
3. `python tools/ai/test_ga_planner.py` 全过（hold 新输入随机 + 定向 8 条；单机行为不变）。
4. 回归：test_heli_planner / tac_planner / campaign_nuke_mission / campaign_capture / campaign_ace / ai_legacy_restore / jar_ai_blueprint / taov_pilot_authority / ai_feud / campaign_air_defence / campaign_pool_guard / taov_flight_model / munition_same_launcher 全过。
5. 编译：改动的游戏侧文件（GaPilot、GaDriver、JdamTrack、CampaignAiPilots 与新类）用 javac + 真实 Forge 1.20.1-47.2.0 类路径 + 全源码 sourcepath，改动文件零错误（其余只缺 VS/TAOV/CBC/Create 库）；整包 `reobfJar` 交 Grok。
6. 游戏内（交整合卡）：
   - a `/cai spawn default jh17-bomb` 三架相隔 1 km 内（目标 6 km 外）：`/radar_ai strike show` 显示长机/1、2 号僚机；长机在 2.5 km 外盘旋，僚机就位后一起进场；三串炸弹并排成面。
   - b jh17 + jh17-s25：组成两机，火箭打击面并排。
   - c 单架先打一轮，后刷第二架同类：打完这轮后组队，下一轮一起。
   - d 击落长机：2 号接任；导弹逼开僚机：规避后归队。
   - e 战役争夺：同一据点两架 jh17 类自动组队；不同据点、不同大类不组；核弹机始终单飞。
   - f 编队飞行中僚机无抖动/互相避撞来回切换（日志 SEPARATE 频繁出现即记录）。

## 5 自检
- [x] 已推送：见第 6 段
- [x] 测试：test_ga_flight 28/0（含 javac 规则 32/0）；test_ga_planner 全过；第 4 段回归全过；变异 FAIL
- [x] 编译：见第 4 段第 5 条（Forge 类路径 javac，改动文件零错误）
- [x] 无吞异常、无新存档键/协议/注册；新静态状态 `GaDriver.BOOKS`（停服清空）

## 6 结果
- 做了：第 3 段全部。机动台闭环（截图见会话）：三机高阻弹 29 s 集结完毕，三轮都三机一起；首轮进场纵距 1498/1682/1832 m；36 颗落点纵 54 m × 横 66 m（±30 m 三条航线，伤害半径 12 m 连成面）；火箭两机打击面横向 −10..10 / 10..30 m；单机打两轮后 111 s 组队、143 s 就位一起攻击；长机被击落后两机继续；僚机两次规避导弹后归队；JDAM 两机三轮。运行全部待验（第 4 段第 6 条）。

## 7 风险与未知
- 编队成员间的避撞仍由 SEPARATE 兜底：重新归队时偶有 1–4 次短暂切换（机动台），游戏里 TAOV 响应更慢时可能更多。
- 2.5 km 外慢速盘旋集结最多 90 s：玩家可借此拦截（设计如此），也会拉长每轮时间。
- 僚机按长机的目标打；战役中合法性由各自 `CampaignAiPilots.legalShip/legalPlayer` 在扫描时判定，长机目标对同区僚机同样合法。
- 机动台里 S-25O 机按普通火箭弹模拟；JDAM 无制导，只看抛投编队。

## 8 审查结论（审查者填）
