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
- 一轮攻击（第 3 轮按用户实测改）：500 m 高度进场 → 1.5 km 内俯冲（不陡于 35°）→ **600 m 内**机头 30° 内有 VS 船就双发 AGM（相隔 1 秒；第一发锁本轮俯冲目标若它是 VS 船，否则最近的；第二发锁 900 m 内机头前方的另一艘，没有就同一艘；每轮一次）→ **400 m 内**火箭弹连射 + 机炮**连续**扫射 → **200 m** 拉起飞越、爬升、全速，前 3 秒每 0.7 秒放干扰弹；**前方有地形/建筑遮挡**（到目标的视线被挡，或目标后 300 m 内高出 40 m）时 **300 m** 拉起并向较低一侧转 75° 侧飞 → 越过/离开 800 m 后在 800 m 半径、450 m 高度盘旋，从与上一轮俯冲方向相差 90° 的方位再进（每轮新角度）。
- 目标：敌对的地面/海面 VS 船（离地 < 25 m）与地面/水中的玩家（含创造模式；观察者、假人、友军不算；坐载具的交给其载具）；选最近，攻击中途不换。来弹 6 秒内横切 + 4 秒内放干扰弹；贴地/将撞地拉起。
- 武器全虚空：AGM 8 发（直升机同款激光制导弹实体，30 s 无目标补满）、火箭弹无限（火箭巢同款弹；极速叠加本机速度、同机火箭弹互不引爆）、机炮无限且连续（虚空机炮，无 3 s 点射/5 s 冷却）、干扰弹为虚空诱饵云；从不用挂架/火箭巢/发射器。
- 控制学舵面：jh17 刷出后由 `AiContraptions` 按 `ai_contraptions/default-jh17.nbt`（从用户 `JF-17_Block2.vschem` 提取的 6 个 flap_contraption）装回。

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

- （第 3 轮补充，用户 10-25 改需求，上面各条保留）运行：⑦ AGM 在俯冲中 600 m 内才发（不再 1.5–4 km）；⑧ 火箭弹/机炮 400 m 内才开火，机炮连续不断；⑨ 200 m 拉起，前方有山/楼时约 300 m 拉起并侧转离开；⑩ 火箭弹连射不再互相引爆；⑪ jh17 有控制学舵面在动。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 新测试 83/83，变异演示 FAIL
- [x] 回归同第 4 段
- [ ] 运行验收（Grok）

## 6 结果（执行者填）
- Opus 10-25：按第 3 段实现。编译通过（口径同上）；`test_ga_planner` 62/62；回归全过；机动台截图无报错、手机宽度无横向滚动。运行待验。
- Opus 10-25 第 2 轮：用户"你强行给他数值为55m/s就行"→ 巡航固定 55 m/s（`GaPilot.CRUISE`，不再读船自身 idealSpeed；速度带 30–80 m/s）。55 m/s 闭环暴露一处错：盘旋转入俯冲时机头还偏 100° 以上，被"目标已在身后"判成错过、白耗一轮；改为只在目标 500 m 内才算错过（`MISS_RANGE`），定向局面旧规则 FAIL、新规则 PASS。`test_ga_planner` 64/64，回归全过。运行待验。
- Opus 10-25 第 3 轮（用户实测："还是旧的那套攻击流程就行 只不过开火是离400m的时候再打火箭弹和机炮 600m的时候就打AGM"、"200m拉起"、遮挡"提前100m拉开侧飞"、"没有兼容控制学的部分结构"、"火箭弹总是会被其他火箭弹近炸打爆"、"做成连续的扫射"）：
  - 开火/拉起按上面第 1 段；俯冲中离地保护改用 1.5 s 预判（`GaPicture.aglNear`；原 4 s 预判在 18–35° 俯冲里 330–480 m 就拉起，开不了火）；遮挡判断 `GaSense.blocked/breakSide`（只读已加载高度图，含建筑）；新一轮进入角按上一轮俯冲方位 ±90°（侧飞后原规则只差 22°）。
  - 火箭弹【根因，我们代码】不是近炸引信：前一发命中/撞地的爆炸一 tick 后经 `WeaponDestructionService.secondary → MunitionAirburst.onBlast` 打 4.8 m 内的空中弹药（2.2 m 内直接引爆），爆炸源已消失、同机不排除，沿弹流往回连锁；且电机上限 4.6 b/t 含本机速度，3 tick 一发只隔约 6 m。改：GA 火箭弹打 `radaraddon_ga_rocket` 标记，同一发射船的空爆与碰撞都跳过（`MunitionAirburst.sameSalvo`、`RocketstanshewuEntity.canHitEntity`）；极速叠本机速度（间距约 14 m）。其他弹药不变（玩家火箭巢同样问题，未改）。
  - 机炮【根因】`AiNoseGun` 每次最多 3 s 点射、再 5 s 冷却；加实例开关 `continuous`，只在 GaPilot 打开；GA 机炮锥 4°→8°。
  - 舵面：`tools/ai/vmod_contraptions.py` 从 `JF-17_Block2.vschem` 提取 6 个 flap_contraption（332 方块对上 325，全部落在 compact_flap 上）。
  - `test_ga_planner` 83/83（对拍 747 局面；变异 `PULL_RANGE` 250 → FAIL）；回归全过；`test_legacy_blast_shield`、`test_munition_client_fx/farflight_runtime/g4_runtime` 在基线同样失败（与本轮无关）。运行待验。
- Opus 10-25 第 4 轮（用户："玩家火箭巢的互炸也一起修了吧 而且不止这一个弹 几乎所有的弹都这样 都修了"）：GA 专用标记改为全体弹药同一条规则 `MunitionAirburst.sameLauncher`——同一发射船（`ShipDamageEvents.launchShipOf`：host/launch_ship），否则同一主人，的弹药互不引爆。覆盖：爆炸空爆（`WeaponDestructionService.secondary` 传船号+主人；Forge/CBC 爆炸从爆炸体读）、炮弹线段扫描、任意 Projectile 碰撞（新 `MixinProjectileSameLauncher`，canHitEntity）、我们的箭类互撞钩子、CBC 炮弹（反射）。别家的弹照旧能打爆。`test_munition_same_launcher` 15/15，`test_ga_planner` 82/82，弹药/破坏回归全过。运行待验：火箭巢连射、导弹齐射、炸弹串投不再互相引爆；敌方弹仍可被拦截。
- Opus 10-25 第 5 轮（用户："给jh17做个变体吧 s25O重型火箭弹的版本 一次攻击可以发射4发"；拍板：复制 jh17 另起名 jh17-s25、保留 AGM 和机炮只把小火箭换成 S-25O、俯冲中 400 m 时连发 4 发）：`default-jh17-s25.nbt`（jh17 机体，键与 ai_schematic 内名改为 jh17-s25，weight 0）+ 同样 6 个舵面；`GaRoster.HEAVY_BLUEPRINTS`；每轮进入俯冲装 4 发、`HEAVY_GAP` 5 tick 一发，200–400 m、提前量含 S-25O 下坠（本机速度 + 65 m/s、9.8 m/s²），600 m 内机头跟 S-25O 提前量；发射走舰队 `FleetLaunch.create/spawn(FleetRound.S25O)`（同挂架弹：发射船、惯性、引信）。机动台两局 S-25O：每轮 4 发、399→约 360 m 打完、静止目标 16/16、6 m/s 车 9/16、仍约 200 m 拉起。`test_ga_planner` 94/94。运行待验。

## 7 风险与未知
- 巡航按用户要求固定 55 m/s（拉开时 80 m/s）；jh17 的转速上限未实测，机动台用蓝图通用转速，一轮约 50 s。
- 创造模式玩家原版无敌：会被瞄准和攻击，但不掉血。
- 火箭弹/AGM 在机动台里是示意（直线火箭、比例导引 AGM），命中率不代表游戏。
- 盘旋半径 800 m 内不会再发 AGM（下限 1.5 km）；更远处还有 VS 船时脱离/盘旋中可再齐射。
- Opus 10-25 第 6 轮（用户："jh17的命中率很低 需要改一下 不考虑命中率的话把打击点改成打击面(长方形）"、"但打击面长度不超过50m"）：`GaPlanner.areaOffset`——俯冲 400 m 内火箭弹/机炮/S-25O 的瞄准点在目标周围 50×20 m 矩形上移动（长边沿进入航向；400→200 m 从近边走到远边，横向每 1.2 s 扫一个来回；S-25O 4 发按发序从近边到远边）。另查到落点偏远根因：吊舱火箭弹发射时叠加本机速度（ballistic 惯性），直接瞄点而航迹比视线平时落远约 10–15 m；新 `rocketLaunch` 按 68 m/s 自身初速反解发射方向。机动台：火箭弹 75–76 发全落在矩形（含 7 m 余量）内，纵向 -21..31 m、横向 ±12 m；S-25O 16/16 在矩形内、纵向约 35 m 散布。`test_ga_planner` 100/100。编译待 Grok，运行待验。
- Opus 10-25 第 7 轮 GA-5（用户："给noxes或者jh17加个精确制导炸弹攻击型号 大概就是离目标还有600m时 拉起机头 大仰角 到一个高度 丢下JDAM炸弹 这个炸弹会短暂跟踪目标 且丢完炸弹的飞机不会飞跃目标 而是U形转弯然后俯冲下高回正常高度拉开距离"；拍板：两个都做、只带 JDAM、每轮 2 枚、VS 船和地面玩家都打）：`jh17-jdam`（jh17 机体 + 同 6 片舵面）与 `noxes-jdam`（noxes 机体）进 jar（weight 0），默认由对地攻击 AI 驾驶（`GaRoster.JDAM_BLUEPRINTS`）。飞法：250 m 平飞进入 → 水平 600 m 机头抬到 45°（`LOFT`）→ 比拉起点高 200 m（或爬升率 < 8 m/s、或 8 s）投弹 → `UTURN` 向一侧（每轮交替）掉头并俯冲回 250 m → 反向拉开到 1500 m（放干扰弹）→ 1500 m 盘旋换 90° 新角度再来；拉起中遇来弹/贴地改为掉头，不飞越。炸弹：AI 用的虚空 Jdam2（JDAM2 威力、GPS 坐标模式），从机腹带本机速度抛出，每次 2 枚相隔 10 tick（第二枚打离第一目标 400 m 内另一目标，否则同一个）；投后 3 s 内 GPS 点跟着目标走（按飞行时间加提前量），之后冻结；无 AGM/火箭弹/机炮。机动台 4 局：每轮约 600 m 拉起、高 201 m 投、45°，投后离目标最近 331–371 m，11 s 回到 250 m；命中 静止车 6/6、玩家 6/6、6 m/s 车 4/4、两艘船 4/4。`test_ga_planner` 124/124（变异 `LOFT_RANGE` 650 → FAIL）；回归全过。编译待 Grok，运行待验。
- Opus 10-25 第 8 轮（用户："只需要投下一颗就够了"）：JDAM 每次抛投只投 1 枚（本轮目标），去掉第二枚；其余不变。机动台命中 静止车 3/3、玩家 3/3、移动车 2/2、两艘船 2/2。`test_ga_planner` 124/124。编译待 Grok，运行待验。
- Opus 10-25 第 9 轮 GA-6（用户："再做一个JH17和noxes的bomb型 也就是低空通场飞跃目标 投下两侧机翼下方的高阻炸弹 一共6颗"、"低通通场时直接再加速 播放音爆效果 直至拉开了距离后结束"；拍板：每轮一口气 6 颗、约 80 m、VS 船和地面玩家都打）：`jh17-bomb`（jh17 机体 + 同 6 片舵面）与 `noxes-bomb` 进 jar（weight 0），默认驾驶（`GaRoster.BOMB_BLUEPRINTS`，`GaRoster.loadout`）。飞法：250 m 进场 → 转入后降到 80 m、对准目标提前量、整段通场以巡航 +45 m/s 加速（`GaCommand.boost`）→ 每 tick 用 `BombBallistics.impact`（高阻）预测"此刻投弹"的落点，沿航线到达提前量前 25 m 起每 10 m 投一颗（离地 < 140 m、|vy| < 4 m/s 才投），6 颗左右翼交替（翼下 ±3 m，虚空 `HighresistancebombtansheEntity`，带本机速度）→ 投完或飞过目标即飞越，继续加速并放干扰弹 → 拉开 1500 m 结束加速、盘旋换角度再来。加速开始时按每名玩家距离播放 near/mid/far 音爆（360/900/2000 m，3 tick 后第二声），加速期间每 2 tick 发音爆蒸汽粒子。无 AGM/火箭弹/机炮。
  - **GA-5 修正**：上一轮机动台的 JDAM 按"原版箭矢 + 速度强拉 2.6 b/t"模拟，游戏里 Jdam2 实际走 `BombAero`（纯弹道，尾翼限幅转向，不加能量），第 7、8 轮的命中数作废。现按真实模型：JDAM 进场改 100 m 低空，拉起后用低阻弹道解算投弹（够得着即投；保底高 300 m / 爬升率 < 8 m/s / 8 s）；GPS 提前量改为"水平距离 ÷ 炸弹自身水平速度（≥ 20 m/s）"。
  - 修正 bug：首轮从进场直接转入通场时弹量尚未装填，计划器当成投完而空过一轮（GaPilot 与机动台都改为起始满载）。
  - 机动台（3 局炸弹 + 4 局 JDAM，200 s）：炸弹 每轮 6 颗 ×3 轮，投弹离地 82–85 m，落点沿航线约 −20…+37 m、横向 ±5 m，8 m 内命中 静止车 12/18、玩家 9/18、两艘移动船 11/18；加速到 100 m/s、拉开后回 55，每轮一次音爆，自弹爆点离本机 ≥ 144 m。JDAM 投弹时比拉起点高 105–198 m，投后离目标 ≥ 390 m；命中 静止车 3/3、玩家 3/3、移动车 0/2（差 10/52 m）、两艘移动船 0/2（差 35/24 m）——移动目标低速时尾翼修不过来，如实报告。
  - `test_ga_planner` 159/159（变异：机动台 `STICK_STEP` 10→12、`BOOST_ADD` 45→40 → 对拍 FAIL）；`test_heli_planner` 68/68（javac 补 BombBallistics/BombDrag）；回归全过；`jar_ai_blueprint check` 0 错误。编译待 Grok，运行待验（加速到 100 m/s 能否真飞到、音爆/蒸汽观感需实测）。
- Opus 10-25 第 10 轮 GA-7（用户："做JH17的核炸弹抛投 这个你可以上网查怎么抛投战术武器 同样也是复制ai蓝图"、"JH17核弹只有一发"；拍板：过肩抛投、投完撤离后消失、AI 核弹只算爆炸不记到玩家头上、"这个是给控制区的争夺的支线任务做的 当然你可以先做成打击VS船 但是要留打击节点中心"）：`jh17-nuke`（jh17 机体 + 同 6 片舵面）进 jar（weight 0），默认驾驶（`GaRoster.NUKE`）。
  - 飞法（公开资料的 LABS 过肩抛投）：250 m 进场 → 降到 100 m、巡航 +45 m/s 直奔目标（瞄准"炸弹落地时目标所在处"，移动目标横向也有提前量）→ 到目标上空（或目标已在侧后 200 m 内）进入 `TOSS`，在进入航向的竖直面内连续拉筋斗 → 过垂直后每 tick 用低阻弹道预测，炸弹会回落到目标提前量即投（保底 135° 或拉起 8 s）→ 越顶改平、加速从来路撤离、放干扰弹，不再回头。拉筋斗中来弹不中断（只放干扰弹），之前来弹/贴地则掉头保留核弹。
  - 核弹：虚空 `NuclearbombtansheEntity`，一发不补；打 `AiNukeTag` 标记：爆炸伤害/火焰/闪光照常，不全服广播，`TaovNukeStrike` 不再把最近的玩家当投弹者，不做 TAOV 战斗/岛屿结算、不击沉 AI 船（飞行票 `NukeDetonationTrack` 也记下标记，实体丢失后引爆同样处理）。只打 VS 船，不打玩家。
  - 撤离后消失：核爆后离爆心 ≥ 3 km（或投弹后 90 s）交还 TAOV 并删除船（`AiCombatMass.discardAi` + `VS2ShipOps.deleteShipById`），记入 SPENT 不再接管。
  - 节点打击接口：`GaDriver.nukeAt(level, ship, center)` 让核弹机改打固定点（`GaTarget.point`，传 `CampaignNode.pos`），这枚核弹带 NODE 标记，爆炸时走 `CampaignNuke.strike`（owner 为空）；测试命令 `/radar_ai strike nuke <ship> x y z`。
  - 机动台 3 局 × 有无来弹：目标上空 25–30 m 拉起（移动船按提前量 151 m），投弹航迹角 92°、离地 173 m，炸弹飞 21.6 s，落点离目标 18–22 m（爆心伤害 ±100、着火 ±200），核爆时本机离爆心约 2.07 km，投弹后约 30 s 飞到 3 km 外移除。
  - `test_ga_planner` 190/190（变异：机动台 `NUKE_LEAD` 60°→45° → 对拍 FAIL；`NUKE_RELEASE_MIN` 90°→80° → 常量检查 FAIL）；`test_campaign_nuke` 22/22（探针改指玩家路径的 `CampaignNuke.strike`，AI 分支在它之前）；其余回归全过。编译待 Grok，运行待验：游戏里 TAOV 能否以约 70 m 半径拉完筋斗（机动台模型如此），不行则 TOSS 段改运动学摆位（同王牌）。

## 8 审查结论
（Fable 填）
