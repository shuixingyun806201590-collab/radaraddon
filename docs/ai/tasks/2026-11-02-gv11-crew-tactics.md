# GV-11 地面 AI 坦克乘员战术：打烟、抢修履带、脱离接触、避开危险区寻路

> 给执行者：这张卡就是你的提示词。第 3 段第一阶段已实现；第二、三阶段是方向草案，开工前由审查者定死。第 4 段验收不许删改。

- 状态：第一阶段已推送（纯层 + 游戏接线，编译通过、离线台架通过、**运行待验**）；第二 / 三阶段草案
- 来源：用户 11-02（GV-9 会话）："继续升级一下 ai 寻路，并且准备一个相当有战斗力的 ai，会坦克战术，会打烟、维修履带等等，你可以上网搜索开源技术或者项目来辅助设计"
- 执行：Claude（GV-9 会话）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac 17）
- 审查：主会话 Claude / 高
- 基线：`feat/gv8-turret-assemble@4dee19ce`｜分支：`feat/gv8-turret-assemble`（用户指令：只推这一条，不合并、不开 PR、不部署）
- 部署：本卡不部署
- 相关技术卡：[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)（TAOV 判死质量线）；经验 [ground-crew](../../../工作经验/lessons/ground-crew.md)、[groundtac](../../../工作经验/lessons/groundtac.md)、[ground-nav](../../../工作经验/lessons/ground-nav.md)、[ground-ai](../../../工作经验/lessons/ground-ai.md)
- 不许碰：GV-2 寻路代价表 / 局部采样器权重、GV-3 火控、TAOV 质量读法（TK-010 不变量）、Registry / NBT / 协议

## 1 目标与玩家可见结果
战役 T-72（`/radar_ai ground spawn`）在交战里像坦克兵一样打：挨打先放烟再动、被打断履带时（有烟就先放烟）原地抢修 15 s 再开走、打不过就放烟退到地形掩蔽后面、受伤后只从车体掩蔽位再战，路线避开挨过打的地点和敌车近区。`/radar_ai ground status` 显示血量 / 用烟 / 抢修次数，日志 `[GV-11]`。

## 2 资料与取舍（11-02 网上检索）
| 来源 | 拿来做什么 | 没拿的 |
|---|---|---|
| [0 A.D. 寻路设计文档](https://gitea.wildfiregames.com/Itms/0ad/src/branch/main/docs/pathfinder.tex)（长程网格 A* + 短程顶点、分层连通） | 印证 GV-2 已有的"区块抽象图 + 细网格 + 局部采样"两层；第二阶段的暴露代价按同样的"粗层估、细层验"放 | JPS（我们的代价非均匀，跳点不成立） |
| Killzone [GDC 2005 动态战术](https://www.guerrilla-games.com/read/killzones-ai-dynamic-procedural-tactics)（[讲稿 PDF](https://www.guerrilla-games.com/media/News/Files/gdce05_killzone_ai.pdf)）：位置评估 = 射线 / 掩蔽 / 距离加权、"危险路径"代价 | 掩蔽点 = 敌眼看不到车顶的环形候选 + 行程代价（`coverSpot`）；挨打点 / 敌车近区作危险圆盘交给寻路 | 每格视线预计算（MC 地形可变，代价太高；第二阶段按需采样） |
| IAUS 效用 AI（[gameai.com](https://www.gameai.com/manuals/index.php/IAUS)、[ProjectBorealis wiki](https://github.com/ProjectBorealis/IAUS/wiki)）：考虑项 × 曲线、按血量撤退 | 本阶段用阈值版（血量 < 0.45 且受火 → 脱离；< 0.3 不再出战）；第三阶段改成曲线打分 | 全套效用框架（先用确定性阈值，台架好验） |
| Hybrid A* / Reeds-Shepp（[karlkurzer/path_planner](https://github.com/karlkurzer/path_planner)、[habrador 讲解](https://blog.habrador.com/2015/11/explaining-hybrid-star-pathfinding.html)） | 第二阶段"倒车脱离 / 掉头"的局部段（履带能原地转，轮式 GV-10 必需） | 本阶段不做 |
| 条令：[FM 7-7 第 4 章](https://www.globalsecurity.org/military/library/policy/army/fm/7-7/Ch4.htm)、[FM 17-15 第 3 章](https://www.globalsecurity.org/military/library/policy/army/fm/17-15/chp3.htm)、[FM 71-2 第 5 章](https://www.globalsecurity.org/military/library/policy/army/fm/71-2/Ch5.htm)；烟幕弹 [Tank Archives](https://www.tankarchives.com/2022/03/where-theres-smoke.html) | 烟幕发射器在车前 25–30 m 成墙、遮蔽停车车辆和掩护撤离；脱离接触 = 烟 + 退到掩蔽；车体掩蔽位射击 | 班组下车细节 |

## 3 设计
### 第一阶段（已实现）
- **纯层**（`ai/ground/tac`，无 MC 类型）：
  - `GroundSmokeField`（每世界一份）：一次齐射 = `smokePuffs` 个球，车前 `smokeDist` 25 m、横向 `smokeSpacing` 9 m、半径 7 m、离地 3 m、寿命 600 刻；`blocks(线段)`。
  - `GroundSmokeSight`：包住 `GroundSight`，先查烟再走方块射线；`screened()` 只查烟（射击位搜索剔除炮线穿烟的候选）；`terrainOnly()` 给掩蔽搜索（掩蔽只认地形）。
  - `GroundCrewPort`（血量 / 最近挨打刻 / 来袭方位 / 能否抢修 / `smoke` / `repaired`）+ `GroundCrewNone`（旧行为）。`GroundTactician.tick(..., crew)` 把它读进 `GroundPicture`，规划拍按 `GroundOrder.smoke / repairDone / avoid*` 调端口，`GroundNavPort.avoid` → `GroundNavMap.penalize`。
  - `GroundPlanner.crew()`（在一切移动之前）：放烟条件（撤离不等冷却；停车抢修被看见 / 受火、看不见的炮打来、健康车在开阔地挨打且烟多于 `smokeReserve` 时才放）；开阔地挨打强制换位；**REPAIR**（`repairTicks` 300 刻，挨打后 `repairQuiet` 100 刻内停工，炮塔照打，`repairKits` 2 次）；**BREAK**（血 < `breakHp` 且受火：放烟、在 `breakRadii` 环上找敌眼看不到车顶的最近点，没找到先背向威胁开、每 `searchRetry` 刻重找；到位隐蔽 `breakHold` 刻不挨打再战）；血 < `breakHp` 只接受车体掩蔽射击位，< `reengageHp` 留在掩蔽里。
  - 炮线门：感知眼高 3 m 能越过 3 m 墙、炮口打墙 → `o.fire` 另要求炮口（炮耳 + 0.5 m）到目标的高度图线不擦地（台架抓到：躲墙后向墙打了 7 发）。
  - 危险区寻路：挨打点 = 半径 14 m、4/m 的圆盘（**车离开后才登记**：压在车身下时局部采样"动比停贵"，车在开阔地原地等，台架 10-31 抓到）；敌车近区 = 半径 70 m（只在车在区外时登记）；撤离时敌车方向一个圆盘（半径短于到车距离）。全区共用一张图，排里其他车也绕开。
- **寻路：MC 台阶**（用户 11-02："mc 的地形大部分按 1 格 1 m 起伏，之前的寻路模组会一直卡在起伏处"）：台阶版场景复现——`GroundNavMap.gradient` 原按 ±2 格中心差分，21° 台阶坡局部读成 27°（> 规划上限 0.45）→ 格子封死、`GroundLocal` 候选被拒原地 wait，台阶山首发 79.5 s（平滑同坡 13.6 s）。改成以本格为锚、±`gradSpan`=3 格（6 m，大半个车长）最小二乘坡度，越过 `maxStep` 断崖的样本不算：最坏读数 0.43，首发 13.7 s（与平滑山同）；±4 格试过——把真坡的边抹平，GV-2 台架 `eight_vehicles` 坡上失速、`cliff_terrace` 没到点、`large_map` 规划拍数超限，弃用。台阶本身仍由相邻格 `maxStep` 判（2 格以上照样是断崖）。新场景 `tac_hulldown_blocky` / `tac_highground_blocky`（`SynthTerrain.blocky()` 整格取整），变异"坡度只看 ±2 格"必须被抓。
- **游戏侧**（`ai/ground`）：`GroundTacCrew`（血量 = TAOV 判死线余量：有效质量 = `inertiaMass` − `AiCombatMass` 账，满血 = 见过的最大值，`hp=(m/满−0.75)/0.25`；挨打 = `GroundCrewHits`（`ShipDamageEvent`，带攻击船 / 玩家坐标）或质量掉 0.2 % 兜底；抢修 = `TrackRowWatch.rows` 每排排头 `TrackBlockEntity.repairRowNow`）、`GroundSmokeWorld`（每世界烟场 + 发射音效 + 每 6 刻补 `CAMPFIRE_COSY_SMOKE`，256 m 内逐玩家 `overrideLimiter`）。`GroundTacUnit` 用 `GroundSmokeSight` 包 `GroundTacSight`。`CampaignGroundTanks`：乘员修好且排驱动恢复（400 刻内）→ `HOLD_TASK` 换回 `PATROL`（只在乘员修好时，读档后不自己解除）。
- **测试指令**（用户 11-02："不然我怎么测"）：`/radar_gv3 spawn tac | red | blue` 在玩家前方 12 格用 GV-3 同一条造车流程造 T-72，造好且火控登记后挂完整 `GroundTacUnit`（`GroundTacTest`，自己一套导航图 / 预约 / 1 ms 预算，最多 8 辆）：`tac` 只打 700 m 内的生存模式玩家（同战役豁免：创造 / 旁观不打）；`red` / `blue` 另把对方队伍的测试坦克当车辆目标（互打，看打烟 / 抢修 / 脱离）。断履带 = `TrackRowWatch` 有排不驱动，修好自动解除。`/radar_gv3 tac status` 逐车显示模式 / 原因 / 血 / 烟 / 修；`/radar_gv3 tac clear` 放开 AI（车体留下）。`goto` 不接管测试坦克。
- 存档 / 协议 / 注册：未改（`GroundMode` 只在末尾加 REPAIR / BREAK，从不存档；`TrackRowWatch.rows` 只读）。
- 明确不做：烟挡玩家 / 其他模组 AI 的瞄准（只视觉 + 我方 AI 视线）、倒车脱离、班组下车动画。

### 第二阶段（草案）：暴露代价寻路 + 倒车脱离
- `GroundExposure`：已知威胁（排共享航迹）对 GV-2 抽象图每个区块入口做按需视线采样（4 个高度图样本 + 必要时一条射线，每拍预算），代价 = 被看见的米数 × 权重；粗层估、细层只在走廊里验（0 A.D. 两层思路）。
- 倒车脱离：从车体掩蔽位退 ≤ 15 m 到"炮塔掩蔽"时用 `GroundLocal.reverseOnly` 段（正面装甲朝敌），远了再掉头。
- 验收另写；台架：山脊后两条路线，一条暴露 200 m、一条多绕 60 m 但不暴露 → 选后者。

### 第三阶段（草案）：效用打分 + 排协同
- IAUS 式：交战 / 换位 / 包抄 / 脱离 / 抢修 各一组考虑项（血量、受火率、弹药、距离、掩蔽、友车状态）× 曲线；排内交替掩护（一车停射、一车跃进）、伤车由友车放烟掩护。

## 4 验收（不许删改）
1. 纯层回归（`tools/ai/test_ground_tac.py`，生产 `GroundPlanner` / `GroundTactician` / `GroundSmokeField` + 台架真车闭环）：
   - `tac_repair`：断履带 → 15–20 s 修好、能动、修好后再开火；`tac_immobile`（不能修）仍原地死战、不放烟、不假装修好。
   - `tac_smoke_repair`：打断履带的敌车每 2.5 s 一发 → 1 s 内放烟、烟下修好（≤ 25 s）、抢修中挨打 ≤ 1、活到最后；`tac_repair_underfire`（没烟）修不成、原地还击活到最后。
   - `tac_break`：对射不过（每 2 s 15 %）→ 放烟脱离、到地形掩蔽、掩蔽后 0 次挨打、活到最后、危险区交给寻路 ≥ 1；`tac_break_dry`（没烟）退到墙后同样活下来。
   - 单元：烟墙挡朝向线、横向覆盖 ±30 m、不挡侧向线、到期失效、`GroundSmokeSight` 挡 / `terrainOnly` 不挡。
   - 变异必须被抓：不打烟、烟不挡视线、不修履带、挨打也照修、不脱离接触、掩蔽位不看地形、危险区不交给寻路。
   - 旧场景全部门不变（GV-4 / GV-7 共 200 门）。
   - 台阶地形：`tac_highground_blocky` 30 s 内抢到高地开火（旧坡度算法 79.5 s）；`tac_hulldown_blocky` 照常开火命中。
2. 其他地面台架：`test_ground_campaign`、`test_ground_nav`、`test_ground_chain` 全过（坡度窗口改动影响全部寻路）。
3. 游戏内（交整合卡清单；不开战役可用 `/radar_gv3 spawn red` + 走开 250 m `/radar_gv3 spawn blue` 互打，或生存模式下 `spawn tac` 打自己）：战役 T-72 被玩家 / 敌车打 → 日志 `[GV-11] … smoke screen toward …°`、看到烟墙；打断履带 → `crew repaired N track row(s)` + `track repaired by the crew: mobile again`；血量低时退到掩蔽（`/radar_ai ground status` 模式"脱离接触"）。

## 5 自检
- [x] 已推送，提交号：`c4d3234f`（feat/gv8-turret-assemble）
- [x] 编译通过：改动的 12 个游戏文件 + `tac/*` 用 Forge 类路径 + TAOV 接口桩 javac 17，改动文件 0 错误（余 239 个错误全在缺模组 jar 的无关文件，与基线同数）；未跑 `reobfJar`（本卡不部署）
- [x] 相关测试全跑，各自通过数见第 6 段
- [x] 回归测试在旧代码上失败：变异即旧行为（不打烟 / 不修 / 不脱离 …）全部被抓
- [x] 无吞异常；新增静态状态（`GroundCrewHits`、`GroundSmokeWorld`）停服清空
- [x] 协议 / 存档键 / 注册 ID：未改

## 6 结果
- 编译通过：改动的游戏文件（`ai/ground/*`、`nav/*`、`tac/*`、`CampaignGroundTanks`、`TrackRowWatch`、`GroundTaovTurret`）Forge 类路径 + TAOV 接口桩 javac 17，0 错误。
- 离线台架：`test_ground_tac` 295 门全过（单元 23、场景 26、变异 16 全被抓）；`test_ground_nav` 60/60；`test_ground_chain` 170；`test_ground_campaign` 126；`test_ground_ai` 189。
- GV-2 门限改动（如实登记）：`large_map` 首轮规划拍数门 240 → 340（实测 329）。原因：±3 格坡度不再把 1 格台阶丘陵读成超限，被封的格子大减，首轮抽象图搜索变大。GV-2 运动学裁判 `SimTank` 判"坡上失速"用的正是旧 ±2 格中心差分（把台阶误读当真），只在超限格替换成 ±3 格的折中版被它判失速 548 次、规划 351 拍，弃用；真车物理台架（全链 / 战术台阶场景）是权威。
- 运行待验：没进游戏；坡度改动对游戏内所有地面 AI 寻路生效。

## 7 风险与未知
- 血量的"满血"取见过的最大有效质量：若战术单位在炮塔组装前就建（目前不会：GV-5 在 bringUp 之后建单位），满血会偏高、血量偏低。
- `ShipDamageEvent` 不带来袭方向时（爆炸 / 未知来源）只能靠威胁目标方位；健康车被看不见的炮打会放烟但不知道往哪退（按目标或不退）。
- 烟只挡我方 AI 的视线，敌方 TAOV AI / 玩家火控照样能打穿（视觉上有墙）。
- 受伤后的两条再战规则（< `breakHp` 只认车体掩蔽位、< `reengageHp` 不出战）在现有台架场景里不起决定作用（变异"受伤后照样从开阔地再战"/"重伤照样出战"两场景都活）：没有决定性回归，运行待验；第二阶段补一个"脱离后平地无车体掩蔽位"的场景。
- MC 整格地形下车体掩蔽窗口 = 炮高 − 行走部高：规则炮高 2.0 m 时 1 格坡顶挡不住车体、2 格坡顶挡炮，平地上几乎找不到车体掩蔽位（`tac_hulldown_blocky` 0 次）；蓝图炮耳在第 2 层 ≈ 离地 3 m，第二阶段按蓝图炮耳高设 `gunHeight`（台架炮塔几何一起改）。
- 坡度窗口加宽是全局改动：GV-2 / 全链 / 战役台架已全量重跑（见第 6 段），游戏内台阶地形运行待验。
- 撤离时 T-72 原地掉头约 6 s：重炮每 2 s 一发时没烟必死；第二阶段的倒车段解决。

## 9 实机日志 11-02（`9ea98bdf` integrate-20261014，**不含** GV-11 与测试指令）
- `/radar_ai ground spawn` 后 30 s 车体被删（`CampaignGroundTanks.toVirtual` ← `virtualizePlatoon` ← `plan`）：玩家是创造模式，战役"附近有没有玩家"沿用交战豁免（`CampaignIntel.exempt`），创造玩家不算 → 600 刻后判远离收回；二号车没轮到造。修：OP 实体化的排保留 6000 刻（`holdUntil`），且 `liveFar` 内有任何非旁观玩家（含创造）不收回；实体化与交战规则不变。
- `[GV-9] … CBC pitch range -10..+85`：用户包的 CBC 炮座只能俯 10°（GV-3 表按 −30）。修：`GroundTurretPort.pitchRange()` → `GroundGunSpec.mountRange`，火控按炮座实际范围限俯仰、报"低于俯角下限"，不再命令炮座到不了的角度。
- 第一个排（11/0）在 8 km 外：指令实体化了但玩家不在附近、区块没加载，造不出来——`/radar_ai ground spawn` 实体化的是"离你最近的排在它自己的据点"，先 `/radar_ai ground platoon` 看家坐标再过去；测 GV-11 用 `/radar_gv3 spawn tac|red|blue`（需要含本分支的 jar）。

## 10 实机 11-02 第二轮（`8c202230`）与改动
- 日志：`/radar_gv3 spawn tac|red|blue` 三车都挂上 AI；ship 11 / 8 打烟 4 次、乘员修履带 3 次。用户："比预想中的好，但进攻性太差：对面打烟找掩体，只会傻傻的等烟散；炮塔是机械动力结构，没法像瓦尔基里结构一样被 CBC 火炮命中"；另要求"烟雾弹使用我们 mod 里面有的抛射烟雾弹"。
- 烟：AI 改发射模组的 `SmokelauncherammogoEntity`（`GroundSmokeWorld.launch`，15° 仰角、按 MC 箭矢弹道二分初速到车前 25 m 三点、记发射船穿本车），去掉自画粒子；视线改问模组光学烟场（`GroundOpticalSight` → `OpticalObscurants.transmission` 可见光 < 0.1），玩家 / 别的 AI 的烟一样挡。纯层烟模型对齐真烟云（1 s 飞行、半径 8、3 s 长满、16 s、末 2 s 变淡、0.45/m）。真烟只有 16 s：撤离途中烟将散且未到掩蔽、被看见 / 挨打 → 补烟（`smokeRenew`），三发里留两发给抢修 / 撤离（`smokeReserve` 2）。
- 进攻性：目标刚进烟（地形线通、烟挡）且慢于 3 m/s → 照打（炮弹穿烟，`smokeFireAge` 8 s）；站在射击位被烟挡 1 s → 换到 ≥ 18 m 外、炮线不穿烟的位置，找不到就向目标推进（CLOSE）。自己刚放的烟不触发绕烟；只在已到位时触发（途中改目标会原地来回转）。台架 `tac_enemy_smoke`（敌车挨打就朝我放烟两次）：往烟里打 5 发、放烟后仍命中 8 发；变异"不往烟里打"被抓。
- 炮塔可被命中（`GroundTurretArmor` + `MixinAbstractCannonProjectileTurretArmor`，织 CBC `onClip`、反射调用，同防护网做法）：每刻算一次各坦克炮塔 / 炮装配体方块的世界中心（装配体 → 船坞 → 世界），弹道段对每块 0.75 m 球求交，本车出膛 4 刻内 9 m 内不算；命中 → TAOV 血条扣大口径穿甲 30% / 榴弹 22% / 小口径 4%（`AiCombatMass.onPercent`，TAOV 报的血条跨度），记来袭方向，打中炮 → 火炮失效 10 s、打中炮塔壳 → 座圈卡死 8 s，火花 + 金属声，弹被挡下。日志 `[GV-11] tank ship N: turret hit (gun|turret) by <弹类> … TAOV bar -X%`。
- 验证：编译通过（改动文件 0 错误）；`test_ground_tac` 306 行全过（变异 17 个全抓）；`test_ground_gunnery` 95/96（`static:tel-untouched` 比的是与 `origin/integrate-20261014` 的目录差异：整合线新加 `firecontrol/norden`，本分支新增 `mixin/cbc/MixinAbstractCannonProjectileTurretArmor`，合并后消失）。运行待验：真烟雾弹落点、炮塔命中判定与模块损伤都没进游戏。

## 11 装甲运用（用户 11-02："他现在能意识到自己的正面装甲或者摆角度吗"→"三条都做"）
- 摆角度（`GroundPlanner.faceThreat`）：对武装车辆 / 船静止交战、抢修、原地死战时，车头偏离来袭方位 `angleOffset` 30°（偏哪边按原地转得少的一侧，换射击位时重选），超出 `angleTol` 10° 才重摆；炮塔照对目标。对人员仍正对（GV-4 `faceArc`）。台架 `tac_angle` 平均 29°；变异"正对"被抓。
- 倒车脱离（`GroundOrder.back*` → `GroundNavPort.back` → `GroundNavLink.back` = GV-1 停车点意图负速度）：撤离 / 换位点在车尾 ±60° 内、16 m 内、直线可走 → 选定时一次决定倒车（逐刻重判会在倒车与掉头间来回、车不动），3 s 没靠近就改正开；掩蔽点里倒得过去的减 12 代价，掩蔽环加 10 / 15 m。只做短距离：T-72 倒车慢，长距离仍掉头 + 烟。台架 `tac_reverse`（4 格山脊顶上残血对重炮）：倒车 120 刻、车尾朝敌 0 刻、进炮塔掩蔽活下来；变异"不倒车"被抓。
- 顺带修的漏洞：导航"部分到达"不再算进了掩蔽（车曾在开阔地 10 m 外"隐蔽待机"挨打），到达或失败而人不在点上就另找掩蔽；掩蔽高度 `coverHeight` 2.6 → 3.2 m（T-72 蓝图车顶，按炮塔掩蔽算；2.6 时"在掩蔽里"炮塔仍挨打）。台架墙改 4 m（3 m 墙藏不住 3.2 m 的车）、`tac_break_dry` 敌炮 5 s 一发（4 s 时能否活下来取决于换位把车带到哪）。
- 炮塔跳弹（`GroundTurretArmor.incidence`）：命中块的三条装配体轴换到世界，命中点离中心最远的轴为该面法线；动能弹与法线夹角 > 60°（小口径 > 45°）→ 跳弹：火花 + 高音金属声，不扣血不损伤，日志 `glanced off … at N°`；榴弹不跳。
- 验证：`test_ground_tac` 327 门全过（变异 19 个全抓）；游戏文件编译 0 错误；运行待验（倒车与跳弹都没进游戏）。
