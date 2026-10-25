# HA-1 攻击直升机 AI 重置（机炮 rseji、AGM rsAGM、防空 rseji-aa、火箭 rseji-rk；运动学飞行；虚空弹）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；纯规则核心 javac 单独编译过，接线待 Grok 全量编译；运行待验）
- 来源：用户 10-25 "除了运输直升机的其他直升机都重置了吧 原来的直升机是没有固定机炮的他不用做机动就能瞄准目标 而且原来的直升机机动非常僵硬"；拍板：固定机炮靠机头对准、机炮型"远处悬停压制 + 俯冲通场"、AGM 型"远距悬停发射 + 掩护机动"、加干扰弹、机动台演示、按蓝图名自动启用；"直升机是700m~900m会发射AGM"；新型号"机炮的复制品 但是携带了4发近距离空空导弹 可以射击空中的VS实体"、"携带了火箭巢 可以射击地面的玩家和地面或者海面的VS实体 但是玩家仇恨优先"。
- 执行：Claude Opus 5.5 / 高（写卡人兼执行）；允许替代：无
- 准入：AI-S0、TAC-1、GA-1 已推
- 审查：Claude Fable 5.1 / 最高；专责验收：无
- 基线：`feat/arm-seeker@be30e788` ｜分支名：`feat/arm-seeker` → `integrate-20261014`
- 部署：合并整合线后由 Grok 4.6 构建部署；双端同 jar 全退再进
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（持杆者、ai_flight 是固定翼飞控、悬停包线）；[GA-1](2026-10-25-ga1-ground-attack-ai.md)（虚空 AGM / 火箭弹 / 打击面）
- 不许碰：`FighterAirPilot` 直升机分支、`AiHeliGunLegacy` / `AiHeliAgmLegacy`（逐字旧版）、`CampaignHeliSteer` 与战役直升机、ch53 运输直升机、Registry ID / NBT / SavedData

## 1 目标与玩家可见结果
- rseji / rsAGM（rseji-AGM）/ rseji-aa / rseji-rk 一出现就由攻击直升机 AI 驾驶；`/radar_ai heli on|off|off all|near|blueprint add/remove|show`（OP，重启恢复默认）。ch53 / ch53-2 不接管；战役直升机不接管。
- 飞行：平滑（偏航 ≤ 45°/s、角加速度 ≤ 90°/s²、倾斜 ≤ 30°），悬停时机头可下压对地，侧滑、起伏，不再"停住—原地转—再走"。
- 机炮型 rseji：接敌（60 m 高、55 m/s）→ 目标 500 m 处悬停压制 10 s（机炮固定朝机头，提前量进机头 2.5° 才开火，≤ 600 m；边打边侧移 ±8 m/s、5 s 换向）→ 俯冲通场（60 m/s，500→150 m 开火）→ 150 m 侧转 90° 爬升放干扰弹 → 600 m 外从进入方位 ±90° 较近的一侧绕回（不从目标头顶穿过）再悬停。目标 ≥ 30 m 大（"血量高"近似）直接通场；悬停中目标逼近 350 m 内也直接通场。
- AGM 型 rsAGM：贴地 40 m 接敌 → 目标 800 m 处跃升（视线被挡就爬，最多 +60 m）→ **700–900 m** 机头 10° 内双发 AGM（相隔 1 s，第二发锁 1 km 内另一艘或同一艘；旧直升机同款虚空 AGM）→ 下降侧滑 150 m（左右交替）→ 8 s 后再跃升；共 16 发，打完按机炮型飞。
- 防空型 rseji-aa（新，rseji 机体）：1.2 km 内有敌方空中 VS 船（离地 > 25 m）时转对空：悬停侧移，机头偏航+俯仰（最高 +30°）对准；85–800 m、18° 内发近距空空导弹（王牌 FOX2 同款），两发间隔 ≥ 4 s；500 m 内机炮也打；4 发，打空 60 s 后补满。无空中目标时同机炮型。
- 火箭型 rseji-rk（新，rseji 机体）：有地面/水中玩家（含创造）时**先打玩家**，没有才打地面/海面 VS 船；虚空吊舱火箭弹悬停 ≤ 600 m、通场 450→150 m，机头 4° 内 3 tick 一发，落点 50×20 m 打击面（GA-4 同规则与发射速度修正）；机炮同机炮型。
- 来弹 4 s 内：横切下降到 25 m、每 0.5 s 干扰弹。旋翼或 ai_flight 被打掉 → 交还物理（按当时速度坠落），重启前不再接管。关服先全部交还（存档不留 static）。

## 2 已证事实
- 【源码可证，探查 10-25】旧直升机：`FighterAirPilot.heliOrbit` 偏离 > 26° 即零速 manual 偏航、450±18 m 环内零速悬停、高度固定档位；`AiHeliGunLegacy` 只查前半球（无固定机炮约束）；`TaovAirFlightBridge.writeHoverYaw` 俯仰/横滚恒 0（悬停机头压不下去）；TAOV `ai_flight` 为固定翼飞控，零速转向靠 `MixinAIAirHoverYaw` 放开包线。
- 【源码可证】王牌机动已用 `VsPhysics.setStatic` + 每 tick `VS2ShipOps.teleportKinematic` + `KinematicShipVelocity` 摆位（AcePilot）；`FighterAirPilot` 首行 `TacRoster.flies` 让位后不再 `AiHeliRotor.keep` / `AiFarKeep.touch`。
- 【蓝图】`default-rseji.nbt` / `default-rseji-AGM.nbt` 机体相同（114 方块，机头 +Z），后者 ai_schematic 名为 rsAGM；有 `heli_rotor_4_blade`。

## 3 做法（定死）
1. 纯核心 `ai/tac/`：`HeliBody`（运动学直升机：速度一阶逼近、加速度限幅、偏航角速度/角加速度限幅并可刹停、俯仰随加速度或瞄准俯仰、横滚随侧向加速度）、`HeliPlanner` / `HeliPicture` / `HeliMemory` / `HeliCommand` / `HeliMode`（复用 `TacV`、`TacPlanner.gunLead`、`GaPlanner.rocketLead/rocketLaunch/areaOffset`；无 MC 类型、无随机）。
2. 游戏侧：`HeliPilot`（静止 + 摆位、TAOV 以 PROGRAM 静音持租约、旋翼/FarKeep 维护、选敌、齐射、补弹、日志、交还）、`HeliSense`（空中目标、目标尺寸）、`HeliDriver`（每 2 s 按名单接管/交还，资格 `TacDriver.eligible`，连续两次扫描都合格才接管——战役直升机用 rseji-AGM 蓝图，先等它登记成战役单位；击毁名单；关服交还）、`HeliRoster`（默认蓝图与型号）、`HeliCommands`；`GaSense.clear`（视线，从 `blocked` 抽出）。
3. 旧脑停手：`TacRoster.flies` 认 `HeliRoster.flies`；TAC / GA / HA 三者 refusal 互斥。
4. 资源：`default-rseji-aa.nbt`、`default-rseji-rk.nbt`（rseji 机体，键与 ai_schematic 名改），index + 生成池 weight 0。
5. 机动台：块 `heli_planner`（Java 逐行镜像）、`heli_sim`（闭环，粘合同 HeliPilot）；页面"攻击直升机"6 种开局与直升机模型。

## 4 验收（不许删改）
- `tools/ai/test_heli_planner.py` 全过：Java 与机动台 726 局面命令/记忆一致、300 个机体 40 tick 一致；11 种模式全出现；26 个定向局面按第 1 段（AGM 窗口 700–900 m/视线/机头/间隔，固定机炮 2.5°，AAM 窗口/弹量，只有火箭型打玩家，来弹，贴地，地形减速）；闭环 6 局 × 2（含来弹）200 s：离地 > 20 m、无 NaN、偏航 ≤ 45°/s、角加速度 ≤ 90°/s²、倾斜 ≤ 30°、机炮型悬停后通场并换角度、大船直接通场、AGM 16 发全在 700–900 m 且山后跃升、防空型 AAM 命中空中目标、火箭型先打玩家且落点 ≥ 80% 在打击面、来弹全部规避；接线检查（静止摆位与交还、击毁坠落、关服交还、旧脑让位、战役与 ch53 不接管、虚空武器、旧直升机代码未动、两份新蓝图进 jar）。
- 变异演示：机动台 `AGM_MIN` 700→650 → 对拍 FAIL；`HeliBody.YAW_RATE` 45→60 → 机体对拍与限幅 FAIL。
- 回归：`test_ga_planner`、`test_tac_planner`、`test_ai_legacy_restore`、`test_taov_pilot_authority`、`test_jar_ai_blueprint`、`test_campaign_ace`、`test_campaign_capture`、`test_munition_same_launcher` 全过；`jar_ai_blueprint check` 0 错误。
- 编译（Grok）：`reobfJar --offline` 通过。
- 运行（Grok）：①`/cai spawn default rseji ~ ~60 ~-1500`，2 s 内日志 "Attack-helicopter AI takes ship"，`/radar_ai heli show` 有模式/姿态；②前方地面敌方 VS 车：转弯平滑、悬停时机头下压连续扫射、10 s 后俯冲通场、侧转放干扰弹、换角度回来；③rsAGM 对 800 m 外 VS 船：跃升后双发 AGM（日志距离 700–900）、下降侧滑、8 s 后再来；④rseji-aa 对空中敌机发空空导弹；⑤rseji-rk 有玩家时先打玩家，火箭弹落在玩家周围；⑥打掉旋翼后坠落、不再被接管；⑦存档退出再进，直升机不悬停冻结；⑧ch53 与战役直升机行为不变。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] `test_heli_planner` 68/68，两处变异 FAIL
- [x] 回归同第 4 段
- [ ] 全量编译（Grok）
- [ ] 运行验收（Grok）

## 6 结果（执行者填）
- Opus 10-25：按第 3 段实现。纯核心 javac 单独编译通过；接线（`HeliPilot/Driver/Sense/Commands`）本机无 MC 依赖未编译，API 逐个对照现有调用（`GaPilot`、`AcePilot`）。`test_heli_planner` 68/68；回归全过。机动台：机炮型 200 s 内 3 轮（悬停 10 s → 通场 → 侧转 → 新角度），机头线穿过机炮提前量 52/52 s；AGM 型 8 次跃升 16 发 795–900 m（山后场景爬到约 80 m 再发）；防空型 798 m 一发命中；火箭型先打玩家，184 个地面落点 169 个在打击面。运行待验。

## 7 风险与未知
- 整段飞行保持 static：VS 静态船与碰撞/被撞的长期表现未实测（王牌只用几秒）。若出现穿模或伤害异常，可用 `/radar_ai heli off all` 立即交还旧 AI。
- 被击毁判定只看旋翼方块实体与 ai_flight；只掉尾桨等部分损伤不触发坠落。
- 姿态四元数按"机头 = 船坞 +Z"（rseji 系列 ai_flight 朝南）；其他朝向的蓝图加进名单会侧着飞。
