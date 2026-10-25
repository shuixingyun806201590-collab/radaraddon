# GA-1 对地攻击 AI（Su-25/A-10 式通场俯冲；jh17 默认；虚空弹）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；编译口径同 TAC-1；运行待验）
- 来源：用户 10-25"你先做对地功能的飞机吧 类似于SU25和A10的攻击方式 通场俯冲攻击 远处如果有VS海面和地面单位就会发射两颗AGM导弹（两个导弹会先后顺序间隔1秒发射 最多能锁两个VS目标 如果只有一个VS目标那么两颗导弹会命中同一个目标）中距离会瞄准地面或者海面的玩家和VS实体（包括创造模式或者连射火箭弹（我们mod的火箭弹巢）并且机炮扫射攻击 最后飞跃走 拉开800m的距离盘旋 然后找角度发动新一轮攻击 并且有干扰弹"；拍板："包括创造模式"＝两个都要（打创造模式玩家 + 火箭弹无限）、弹药＝虚空弹、启用＝指定蓝图自动启用（用户给 `default-jh17.nbt`）、要机动台演示
- 执行：Claude Opus 5.5 / 高（写卡人兼执行）；允许替代：无
- 准入：AI-S0、TAC-1 已推
- 审查：Claude Fable 5.1 / 最高；专责验收：无
- 基线：`feat/arm-seeker@5b666594` ｜分支名：`feat/arm-seeker` → `integrate-20261014`
- 部署：合并整合线后由 Grok 4.6 构建部署；双端同 jar 全退再进
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（持杆者、池船、虚空挂架）；[TAC-1](2026-10-25-tac1-tactical-fighter-ai.md)
- 不许碰：旧 AI 行为（除 `TacRoster.flies` 多认一种 AI）、`AiHeliAgmLegacy`（逐字旧版）、战役单位、Registry ID / NBT / SavedData

## 1 目标与玩家可见结果
- jh17（`/cai spawn default jh17`，weight 0 不自然刷新）一出现就由对地攻击 AI 驾驶；其他蓝图/船号用 `/radar_ai strike on|near|blueprint add`；`off` / `off all` / `blueprint remove` 交还旧 AI（重启恢复默认 jh17）；`/radar_ai strike show <船号>` 看模式、目标、弹数、最近 24 条决策。
- 一轮攻击：远处 500 m 高度进场 → 1.5–4 km 机头 35° 内有地面/海面 VS 船就双发 AGM（相隔 1 秒；第二发锁范围内机头前方的第二艘，没有就同一艘；每轮一次齐射）→ 1.5 km 内俯冲（不陡于 35°）：300–1200 m 火箭弹连射、120–900 m 机炮扫射 → 300 m 内或离地将低于 80 m 时拉起 → 沿原航向飞越目标、爬升、全速，前 3 秒每 0.7 秒放干扰弹 → 越过目标 800 m 后在 800 m 半径、450 m 高度盘旋，绕到与上一轮相差 90° 的方位再俯冲（每轮新角度）。
- 目标：敌对的地面/海面 VS 船（离地 < 25 m）与地面/水中的玩家（含创造模式；观察者、假人、友军不算；坐载具的交给其载具）；选最近，攻击中途不换。来弹 6 秒内横切 + 4 秒内放干扰弹；贴地/将撞地拉起。
- 武器全虚空：AGM 8 发（直升机同款激光制导弹实体，30 s 无目标补满）、火箭弹无限（火箭巢同款弹）、机炮无限（虚空机炮）、干扰弹为虚空诱饵云；从不用挂架/火箭巢/发射器。

## 2 已证事实
- 【我们代码】直升机虚空 AGM `AiHeliAgmLegacy.spawn`（逐字旧版，`test_ai_legacy_restore` 守着，只能照抄不能改）；火箭巢弹 `RocketpodOps.spawnRocket`（16 伤害、电机上限 4.6、默认 8 tick 引信）；选敌合法性 `AiMissileTargeting.stillLegalBvr` / `stillLegalBvrPlayer`（后者不排除创造模式）。
- 【蓝图】`default-jh17.nbt`：机身沿 Z（-13..14）、机头 +Z，ai_flight/ai_air/ai_weapon 与推进 jet 朝南，jet_rudder 朝北，质量约 53 t；挂架/火箭巢/干扰弹发射器是装饰（虚空武器不读）。
- 【技术卡 TK-006】已查：持杆者唯一（PROGRAM）、池船拒绝、战役单位实体武器。

## 3 做法（定死）
1. 纯规则核心 `ai/tac/`：`GaMode`、`GaPicture`、`GaMemory`、`GaCommand`、`GaPlanner`（复用 `TacV`、`TacPlanner.gunLead`；无 Minecraft 类型、无随机）。
2. 游戏侧：`GaSense`（地面/海面目标）、`GaWeapons`（虚空 AGM、火箭弹）、`GaPilot`（PROGRAM 持杆、齐射间隔、补弹、日志）、`GaDriver`（每 2 秒按名单接管/交还，资格同 TAC：`TacDriver.eligible`）、`GaRoster`（默认 jh17）、`GaCommands`（`/radar_ai strike`）。
3. 旧脑停手：`TacRoster.flies` 同时认对地攻击 AI；一船只给一种新 AI（`TacDriver.refusal` / `GaDriver.refusal` 互斥）。
4. 机动台 `tools/ai/tac_viewer.html`：块 `ga_planner`（Java 逐行镜像）、`ga_sim`（闭环，粘合同 GaPilot）；页面"对地攻击"5 种开局。

## 4 验收（不许删改）
- `tools/ai/test_ga_planner.py` 全过：Java 与机动台在 736 个局面上模式/方向/速度/武器/瞄准点/记忆一致；8 种模式全出现；37 个定向局面按第 1 段；闭环 10 局 200 s 不低于 80 m、无 NaN、两艘船双锁且相隔 1 s、一艘船双发同一目标、玩家无 AGM 有火箭/机炮、每局多轮且拉开约 800 m、每轮换角 ≥ 45°、每次脱离放干扰弹、来弹横切投弹；接线检查。
- 变异演示：机动台 `AGM_MIN` 改 1400 → 对拍 FAIL。
- 回归：`test_tac_planner`、`test_campaign_ace`、`test_taov_pilot_authority`、`test_ai_feud`、`test_taov_flight_model`、`test_ai_legacy_restore`、`test_campaign_capture`、`test_campaign_threat_hud`、`test_jar_ai_blueprint` 全过；`jar_ai_blueprint.py check` PASS。
- 编译：改动文件只剩缺 MC/Forge/TAOV 依赖的错误。
- 运行（Grok）：①`/cai spawn default jh17 ~ ~200 ~-3000` 后 2 秒内日志 "Ground-attack AI takes ship"，`/radar_ai strike show` 有模式；②前方 1.5–4 km 地面/海面敌方 VS 船：两发 AGM 相隔 1 秒（两艘时分别锁定）；③俯冲时火箭弹连射 + 机炮，对地面玩家（含创造模式）同样瞄准；④拉起飞越、放干扰弹、拉开约 800 m 盘旋后从新方向再攻；⑤不撞地；⑥`strike off all` 后 5 秒内旧 AI 接手。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 新测试 64/64，变异演示 FAIL
- [x] 回归同第 4 段
- [ ] 运行验收（Grok）

## 6 结果（执行者填）
- Opus 10-25：按第 3 段实现。编译通过（口径同上）；`test_ga_planner` 62/62；回归全过；机动台截图无报错、手机宽度无横向滚动。运行待验。
- Opus 10-25 第 2 轮：用户"你强行给他数值为55m/s就行"→ 巡航固定 55 m/s（`GaPilot.CRUISE`，不再读船自身 idealSpeed；速度带 30–80 m/s）。55 m/s 闭环暴露一处错：盘旋转入俯冲时机头还偏 100° 以上，被"目标已在身后"判成错过、白耗一轮；改为只在目标 500 m 内才算错过（`MISS_RANGE`），定向局面旧规则 FAIL、新规则 PASS。`test_ga_planner` 64/64，回归全过。运行待验。

## 7 风险与未知
- 巡航按用户要求固定 55 m/s（拉开时 80 m/s）；jh17 的转速上限未实测，机动台用蓝图通用转速，一轮约 50 s。
- 创造模式玩家原版无敌：会被瞄准和攻击，但不掉血。
- 火箭弹/AGM 在机动台里是示意（直线火箭、比例导引 AGM），命中率不代表游戏。
- 盘旋半径 800 m 内不会再发 AGM（下限 1.5 km）；更远处还有 VS 船时脱离/盘旋中可再齐射。

## 8 审查结论
（Fable 填）
