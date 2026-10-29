# JH-2 jh17 多轮攻击退化（第 1 轮正常、第 2 轮打高、第 3 轮起不开火）：盘旋→转入几何受控 + AGM 按时间补弹

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：GPT 复核修正，用户授权合线；最终实现/证据见第8段，游戏待验。
- 来源：玩家 10-29："jh17 攻击机攻击玩家：第 1 轮完全正常；第 2 轮武器打高（落点越过目标）；第 3、4 轮什么都不打了"；主会话追加"AGM 改成脱离/盘旋时按时间逐发补回（建议每 20 s 补 1 发，可配置），不做成无限"
- 执行：Claude（子会话，Opus 5.5）；允许替代：无
- 准入：能推送 GitHub；能跑 javac / node
- 审查：Claude Fable 5.1 / 最高（不是执行会话）；专责验收：无
- 基线：`integrate-20261014@996b2d94` ｜分支名：`fix/jh2-multipass`（**不合线、不开 PR、不部署**）
- 部署：本卡不部署；合线后由 Grok 4.6 构建部署，双端同 jar 全退再进；无协议 / 存档 / 注册变化（新命令不存盘）
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无多轮 / 盘旋类；[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)；[GA-1](2026-10-25-ga1-ground-attack-ai.md)、[GF-1](2026-10-27-gf1-ground-attack-formation.md)、[JH-1](2026-10-28-jh1-ga-aim.md)
- 不许碰：俯冲段开火门（ROCKET/GUN/HEAVY_CONE、射程、PULL_*）、JH-1 弹道解、JDAM / 高阻弹 / 核弹 / 编队等待的盘旋、直升机 / 战斗机 / 王牌、Registry / NBT / SavedData / 协议

## 1 目标与玩家可见结果
jh17 / jh17-s25 连续攻击同一目标 6 轮以上，每一轮都在 400→200 m 打火箭（S-25O 4 发）和机炮，落点与第 1 轮同量级（GA-4 50×20 m 打击面内）。AGM 8 发不变，脱离 / 盘旋 / 巡逻时每 20 s 补回 1 发（`/radar_ai strike agm_refill <秒>` 可改，停服恢复 20）。

## 2 已证事实（机动台闭环：TAOV 0.7.21 飞控律 + 规划器逐 tick；落点用 test_ga_aim 照游戏公式的弹道替身）
- 第 1 轮总是从**进场**（APPROACH，500 m AGL、1500 m 外、机头正对）开始俯冲：视线俯角 18°。第 2 轮起从**盘旋**转入：800 m 半径、目标在机头 90° 侧方，转入距离可近到 0.6R = 480 m；盘旋高度只用 `hold(agl, 450)` 的死区（机下地面 390–570 m 一律不修正），与目标高度无关。转入俯角 = atan(高出目标 / 水平距)，可在 25°–50°，而 `DIVE_MAX` 35°、火箭门 4°、机炮门 8°。
- 正反馈：俯冲越陡 → r = 200 m 拉起时越高（73 → 145 m）→ 脱离末端越高 → 死区不管 → 下一轮盘旋更高 → 更陡。
- 修前（基线机动台）数据：平地标称条件 9 轮都开火（第 2 轮起俯角 25.2°）——**离线台平地照计划飞不出问题**；把条件推到边缘（S1：盘旋偏紧 ORBIT_RADIUS 650 + 脱离多爬 EGRESS_CLIMB 0.45，代表游戏里拉开 / 盘旋没按计划飞）就完整复现玩家现象：

| 轮 | 高出目标 m | 水平 m | 俯角 | 火箭 | 炮 tick | JH-1 前机炮纵向（+远） | JH-1 后机炮 |
|---|---|---|---|---|---|---|---|
| 1 | 499 | 1500 | 18.4° | 18 | 66 | −7.8 m | 照解算打，离打击点 0 m |
| 2 | 536 | 714 | 36.9° | 0 | 74 | **+36 m（打高）** | 照解算打 |
| 3 | 561 | 715 | 38.2° | 0 | 58 | +72 m | 解算方向偏机头 > 8°，全部静默 |
| 4–9 | 568 | 716 | 38.5° | 0 | 0 | — | — |

- 游戏里把它推过边缘的具体因素**未定**（候选：目标比盘旋下方地面低、遮挡侧飞 BLOCK_CLIMB 0.35 多爬、真实舵面气动让盘旋偏紧）；离线台在平地 / 洼地 / 盆地 / 高楼 / 降速 / 延迟 / 下沉扰动下都没自己走到边缘，只有改盘旋半径或脱离爬升才到。卡里不把它写成定论；修复针对的是"计划器允许的状态里有打不了的"这一确定缺陷。
- 版本初判撤回：705981b7来自旧deploy-log；GPT核对本机最新日志为920b099e2e37，实际jar已有JH-1解算。第二轮偏高不能以“未安装JH-1”解释，见第8段。
- 已排除（有证据）：GaMemory 跨轮未复位（passHeading/sideBreak 每轮 endPass 重写；agmPass 只管 AGM；lastFlare 只管干扰弹；areaOffset 的时间项只管横向扫）——标称条件 13 轮第 2 轮起各轮进入状态相同（差 < 1 m、< 0.1°）；AiNoseGun 连续射击（continuous 下 burstLeft/coolLeft 不递减）；GaPilot 每轮装填（heavyLeft/bombsLeft 进 DIVE 时重装）；弹药（火箭 / 机炮无限）；速度（每轮进入 55 m/s，与第 1 轮 65 m/s 差别不影响开火）；舵面下沉 / 指令延迟 20 tick / 转速减到 0.25 rad/s（各轮仍开火）。

## 3 设计（已实现）
- `GaPlanner` / 机动台 `ga_planner`（逐行同步）只改俯冲族、非编队等待的 ORBIT 分支：
  - 盘旋高度 `orbitHold`：目标高度 + 当前水平距 × tan `ENTRY_LOS`(25°)，至少机下地面 + `ORBIT_FLOOR`(250 m)，按 `ORBIT_K`(0.004/m) 比例，爬升 ≤ 0.2、下降 ≤ `ORBIT_SINK`(0.15)。
  - 转入门：原条件 + 视线俯角 ≤ `ENTRY_MAX`(30°)（`ENTRY_WAIT` 80 s 兜底）。
  - JDAM / 高阻弹 / 核弹（low）与编队等待（hold）照旧 `jdamHold` / `hold(agl, ORBIT_AGL)`。开火门、射程、拉起、弹道解一律未动（不靠放宽门槛）。
- 新 `GaAgmStock`（纯规则顶层类）：8 发；EGRESS / ORBIT / PATROL / APPROACH 中每 `every()` s（默认 20）补 1 发，俯冲 / 抛投 / 掉头 / 过肩中不补、零头保留、满了停钟；`setEvery` 限 [1, 3600] s。`GaPilot` 每 tick `agm.tick(memory.phase, 1/20)`，删去"30 s 无目标补满"；`/radar_ai strike agm_refill [秒]` 查看 / 设置；`GaDriver.onStop` 复位。
- `GaPilot.passLog`（`strike show` 可见）：每轮转入"高出目标 / 水平 / 俯角 / 目标偏机头 / 速度"，每轮结束"火箭 / S-25O / 炮弹数 + 结束原因"。

## 4 验收（不许删改）
1. `python tools/ai/test_ga_multipass.py` 当前树全过；`--old` 失败。内容：7 个目标场景（静止 / 走动玩家、静止 / 6 m/s VS 车、站在静止 / 移动 VS 船上的玩家、S-25O 型）× 3 条件（标称、S1、S2）闭环 ≥ 6 轮，前 6 轮每轮火箭 ≥ 5（S-25O 4）且机炮 ≥ 20 tick、落点离打击点中位 ≤ max(3 m, 2×第 1 轮)、第 2 轮起进入俯角 ≤ 31°；修前复现（S1）；旧 / 新规划器 2600 局面只在俯冲族盘旋分支不同、JDAM / 高阻弹 / 核弹 / 编队等待完全相同；AGM 补弹规则；新常量 Java = 机动台；≥ 4 个变异各让门 FAIL。
2. 回归：test_ga_planner、test_ga_flight（GF-1）、test_ga_aim（JH-1）、test_heli_planner、test_tac_planner、test_ai_legacy_restore、test_ai_close_guns、test_taov_pilot_authority、test_ai_feud、test_taov_flight_model、test_jar_ai_blueprint、test_munition_same_launcher、test_ai_terrain_tickets、test_campaign_nuke_mission 全过。
3. 编译：改动的游戏侧文件用 Forge 1.20.1 类路径 javac / compileJava 零新错误（与基线比对，照实列出）。
4. 游戏内（交整合卡）：
   - a 平地站着让 jh17 连打 6 轮：每轮都有火箭 + 机炮落在身边长方形里；`/radar_ai strike show <船号>` 每轮有"第 N 轮转入：高出目标 ~370–420 m，水平 ~650–830 m，视线俯角 ≤ 30°"和"第 N 轮结束：火箭 ≥ 5 炮弹 > 0"。
   - b 站在洼地 / 海边（周围地形比你高）、或身后有高楼（会侧飞脱离）各打 4 轮：同上，俯角仍 ≤ 30°。
   - c jh17-s25：每轮 4 发 S-25O。
   - d AGM：打你身边的 VS 车 / 船，8 发打完后 `strike show` 里 AGM 在脱离 / 盘旋时每 20 s 回 1 发；`/radar_ai strike agm_refill 5` 后每 5 s 回 1 发；不会超过 8/8。
   - e 两机编队（GF-1）、JDAM / 高阻弹 / 核弹型、直升机、战斗机行为不变。

## 5 自检
- [x] 已推送：见第 6 段
- [x] 测试：第 4 段 1、2
- [x] 回归测试在旧代码上失败（`--old`：10 过 16 败）
- [x] 无吞异常；新静态状态 `GaAgmStock.every` 停服复位
- [x] 协议 / 存档键 / 注册 ID：未改（补弹间隔只在内存，不进 CampaignConfig / SavedData）

## 6 结果（执行者填）
- Claude 10-29：`fix/jh2-multipass`（基线 996b2d94），按第 3 段实现。
- 测试：`test_ga_multipass` 41/41（`--old` 10 过 16 败）；test_ga_planner 198/198（接线检查 `p.agm` 一处跟着改成 `agm.rounds`）；test_ga_flight 28/0、test_ga_aim 28/0、test_heli_planner 68、test_tac_planner 60、test_ai_legacy_restore 37（需完整历史，`git fetch --unshallow` 后跑）、test_ai_close_guns 24、test_taov_pilot_authority 15、test_ai_feud 7、test_taov_flight_model 12、test_jar_ai_blueprint 67、test_munition_same_launcher 15、test_ai_terrain_tickets 22、test_campaign_nuke_mission 81 全过。test_heli_aim 需 Gradle 类路径文件，未跑。
- 修前 → 修后（S1，静止玩家；"新"= JH-1 解算落点离打击点中位）：第 2–6 轮进入俯角 37–39° → 29–30°；火箭 0 → 19–21 发 / 轮，机炮 0–74 → 73 tick / 轮；落点 0.0 m（与第 1 轮相同）。移动 VS 车 S1：8 轮每轮火箭 17–25、炮 67–81 tick，离打击点 0.5–0.8 m（第 1 轮 0.5 m）。S-25O S1：8 轮每轮 4 发。
- 编译：纯规则类（GaPlanner、GaAgmStock、GaBallistics 及依赖）javac 通过。Forge 类路径：本机装 JDK 17 后 `gradlew compileJava` 能拉 Forge 依赖，但仓库没有 `libs/`（TAOV / VS 等本地 jar），Mixin 注解处理器报 100 条"Mixin has no targets / target could not be found"后 javac 停；基线 996b2d94 同命令同 100 条，逐行 diff 相同，改动文件无报错——**不能算 Forge 编译通过**，第 4 段第 3 条留给合线构建者（D:/5 有 libs）用 `compileJava --offline` / `reobfJar --offline` 核对。
- 运行待验：第 4 段第 4 条全部。

## 7 风险与未知
- 游戏里是什么把盘旋推到边缘未确认（见第 2 段）；作者原版80秒会绕过角度门，GPT已修：等待后拉开距离，角度仍不合格就不转入；保持地形安全优先。
- 盘旋高度现在跟目标走：目标在高处时盘旋也更高（离机下地面仍 ≥ 250 m）。
- 第 2 轮起仍是从 90° 侧方转入（800 m 盘旋是用户要求），转弯慢的机型转入后机头可能还没对正就到 400 m，少几发火箭。

## 8 审查结论（GPT 10-29）

结论：修后可合，游戏待验。用户本轮授权“你改完就合线”；GPT在作者4f419889上修复，保留其提交。第3/6段为作者原实现记录，以本段最终实现为准；第4段原验收保留。

- B1：80秒不再绕过30°角度门；不合格径向拉开，合格再入场。
- B2：下降修正上限0.15→0.35，按目标速度给进场留余量；原开火/拉起/伤害不改。额外外力四目标×六轮都恢复双武器开火。
- B3：补弹移到当前规划后，阶段与实际模式一致且为EGRESS/ORBIT才累计；去除PATROL/APPROACH补弹。命令仍可调1–3600秒，默认20、上限8。
- 版本证据纠正，完整逐轮数据/无效试法：[复核记录](../reviews/2026-10-29-jh2-gpt.md)。没有证明用户全部实机现象已消失。
- 交付检查：最终树 multipass 41/0（8变异均能杀死）、flight 28/0、aim 28/0、planner 198/0、专责9+时序1通过；外力台8场景48轮通过。HeliPlanner 68、TacPlanner 60、close_guns 24、TAOV flight 12/authority 15、legacy_restore 37通过。Forge compileJava --offline 成功（57秒）；Forge classpath javac 基线4类/本树5类均exit0。HA-2旧test_heli_aim的28入口+105数学通过，末尾GaPlanner哈希锁指向bf51ea7c，与本任务有意修改冲突，未篡改该断言，不能报全套通过。workspace check exit0。仅合线，不部署。

- 10-29 GPT交付：返修 `83f3c89c` 已推作者分支；合线 `f105c042` 保留最新TR-5。合并树 compileJava --offline 成功（1分），专责9+1通过、workspace check exit0。未部署。
