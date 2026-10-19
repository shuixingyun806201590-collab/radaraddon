# IR-R1 红外导引头重置：只看热点，不锁身份

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 2026-10-19 拍板（"按你的升级思路做，先做红外；玩家、生物、空中/实体、干扰弹都有温度；旧路删掉，但要保存到 GitHub"）
- 执行：Claude Opus 5.5 / 高（用户直接指派）；允许替代：无
- 准入：能推送 GitHub；离线无 MC 类路径，只能 javac 语法 + 替身测试，编译/实测交 Grok
- 审查：Claude Fable 5.1 / 最高（新系统架构 + 主通道无改动但改制导链）；专责验收：GPT 6 Astra（导引头/制导律）
- 基线：`integrate-20261014@daf6e75f` ｜ 分支名：`feat/ir-seeker-reset-20261019`
- 旧逻辑存档：GitHub 分支 `archive/pre-ir-eo-reset-20261019`（= daf6e75f，删除前的完整红外/光电旧路径）
- 部署：合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无；经验 `munition-adapter-audit.md`（托管实体早退须迁移导引头/引信/寿命）
- 不许碰：光电 `eo/`（下一张卡）、雷达弹/双模 AA_IR_RADAR 的雷达半段、Registry ID、存档键语义

## 1 目标与玩家可见结果
纯红外弹（`AamKind.IR_FOX2`：近距空空 closemissile、舰载红外防空 antiairmissile、单兵 portableantiair）改成战争雷霆式导引头：
弹上导引头只知道视场里哪里热，追热点的视线角；会被干扰弹/太阳拐走，出偏转角、跟不上、被挡、热度不够会丢；飞行中不再读目标船号的真实坐标。
进游戏看：尾追更容易锁、迎头难锁；抛干扰弹能骗走；目标急转可甩掉；穿山丢锁；玩家（鞘翅/步行）、生物、着火实体都能被锁。

## 2 已证事实
- 现状锁的是船号：HUD/红石/AI 捕获后 `PendingPgBind.onSpawned → MGS.register(e, shipId)` 写 `target_ship`；`MGS` IR 分支每 tick 取 `VsShipCache` 真实中心、目标速度置零纯追踪（MissileGuidanceSystem.java:742-750）。
- 几乎不丢锁：SeekerBrain 开启时跳过锥判（AamSeekerLogic.java:131）；IR 出锥计数清零（:140）；无射程/热度复查；遮挡只给 okInertial 仍追真目标（:179）。AI 红外忽略 LOST（MGS:777-785）。
- 干扰弹：FOX2 固定比大小 1.15 倍（AamSeekerLogic:204-221，IrHeatIndex.flareBeatsShip），配置 0.42 不用；诱饵死后回追原目标；太阳只骗 1 tick（:195-199）。
- 热度：只有 VS 船；推力反射含 `maxThrust`（IrHeatIndex readThrust）怠速当满推；无角度/玩家/生物。
- 战役：`CampaignCombat` 收编任何 target_ship 指向战役单位的弹，按雷达式逻辑弹飞（CampaignCombat.java:45）。
- 舰艇火控红外：`FcrWeaponActionPacket:121-130` 用 HUD 会话 evaluate，火控无会话 → 永远 WARMUP。
- AI 近距 20% 判定在捕获预热完成前就消耗（FighterAirPilot.java:1341-1347）。

## 3 设计（定死）
新包 `guidance/ir/`（全部顶层类）：
- `IrSeekerSpec`：每弹种导引头参数（搜索半角、跟踪门半角、最大偏转角、跟踪速率°/tick、作用距离、全向/尾追、抗干扰系数、引信半径）。
- `IrSignature`：热度模型（单位 JET=IrHeatIndex.JET_UNIT）。船：推力热（修 maxThrust）×角度系数（尾后 1，迎头全向弹 0.25 / 尾追弹 0.06）+ 气动加热；玩家/生物：体温小热源，着火大幅增加，鞘翅/飞行略增；干扰弹：2.5 JET 随燃烧时间衰减；战役虚拟飞机/轰炸机按喷口热×角度；太阳：视场内 4° 极强热源；低空下视背景降对比度。视在热 = 热×系数/距离²。
- `IrHeatSource`：候选热源（键、位置、速度、视在热、类型、是否诱饵、船号/实体/战役单位）。
- `IrSceneScan`：从弹位置沿导引头轴收集锥内候选（VS 船、≤160 格生物/玩家、干扰弹、战役虚拟单位、太阳），排除发射平台，按视在热取前几名做遮挡检测（`SensorScanOps.irClear`）。
- `IrSeekerLogic`（纯逻辑，可替身测）：锁定后取跟踪门内热源按视在热（诱饵 ×(1-抗干扰)）加权求质心方向，轴按跟踪速率限幅转向；超偏转角/跟踪门空/热度不够 → 记忆 10 tick 后丢锁回搜索；搜索时在搜索半角内取最热且过门限者锁定。输出瞄准方向与质心距离/速度。
- `IrSeekerState`：弹体 NBT（轴、锁定、丢锁计数、上次质心）——重进存档仍延续。
- `IrSeekerFlight`：控制器。`owns(e)`=IR_FOX2 且非光电；`cue(e, ship)` 仅把发射捕获转成初始导引头指向（不写 target_ship）；`tick(level, e)` 每 2 tick 扫描+导引头，每 tick 比例导引转向（ProportionalNav + SeekerGLimit + FlightPublisher）；引信：跟踪的非诱饵热源（船包围盒/生物包围盒）进入引信半径或掠过即炸，战役虚拟单位用 `CampaignCollision.trace` 结算；AI 与玩家同一规则。
接线：
- `CloseMissile1trailProcedure`、`AntiairmissiletrailProcedure`：IR_FOX2 走 `IrSeekerFlight.tick`，删除旧的身份截获与生物锁定分支（含"导弹来袭"提示与发光，红外是被动的）。
- `MGS.register` / `tryAcquireNearestShip` / `refreshLogicalSeeker`：owned 不进雷达航迹，改调 cue / 返回 false / 交 IrSeekerFlight。
- `ServerEvents.updateMissileTarget`、`CampaignCombat` 收编：owned 跳过。
- 删 FOX2 专用旧代码：AamSeekerLogic 的 isIrOnly 比大小分支与单兵遮挡计数、MGS 的 AI 红外忽略 LOST、IrHeatIndex.flareBeatsShip/FLARE_WIN、近距弹生物锁定分支。
- 顺修：舰艇火控红外改走光轴自主评估（未捕获=无锁发射，导引头飞行中自己找）；AI 近距判定只在真正发射或判定失败时消耗。
存档/网络：只新增弹体 NBT `radaraddon_irs_*`；无协议改动。旧档已在飞的红外弹：首个 tick 初始化导引头（按速度方向搜索）。
明确不做：HUD 嗡嗡声/锁定音与导引头圆圈（IR-R2）；HUD 发射前捕获目前仍只对船（玩家/生物需红石/单兵/舰载无锁发射或飞行中自寻）；双模 AA_IR_RADAR 不动；光电（EO-R1）。

## 4 验收
- 纯逻辑替身测试 `tools/ai/test_ir_seeker_reset.py` 调真实 `IrSeekerLogic`/`IrSignature`：
  1. 尾后看喷口 > 迎头（全向弹迎头 0.25，尾追弹迎头 0.06）。
  2. 锁定后目标转出偏转角 → 记忆期满丢锁；跟踪速率不够 → 目标出门丢锁。
  3. 跟踪门内出现更强干扰弹 → 质心被拉走、最终跟干扰弹；抗干扰系数高的弹不被骗。
  4. 太阳进视场 4° 内 → 被太阳拐走。
  5. 热度不足（冷目标）→ 不锁；玩家/生物/着火实体有热度。
  6. 旧代码对照：同场景旧逻辑永不丢锁（演示在旧代码上失败的断言：偏转角丢锁）。
- 接线守卫：trail/MGS/ServerEvents/CampaignCombat 对 owned 的分流存在；旧 FOX2 比大小分支已删。
- 游戏内检查项：尾追/迎头锁定距离差异；抛干扰弹被骗；急转甩脱；穿山丢锁；鞘翅玩家与着火生物可被单兵防空锁；舰艇火控红外能发射；AI 近距能开火。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译：离线不可（交 Grok compileJava）；javac 语法扫描
- [ ] 测试结果
- [ ] 旧代码对照失败输出
- [ ] 新增静态状态：无（状态在弹体 NBT）
- [ ] 协议/存档键/注册 ID：未改协议；新增弹体 NBT
- [ ] 与整合线冲突

## 6 结果（执行者填）
- 做了：第 3 段全部（新包 `guidance/ir/` 8 个顶层类；两条 trail、MGS.register/tryAcquire/refreshLogicalSeeker、ServerEvents、CampaignCombat、PendingPgBind 分流；删 FOX2 比大小/单兵遮挡计数/AI 忽略丢锁/maxThrust；顺修火控红外与 AI 近距判定）。另：MGS 分流保留发射惯性（queueLaunchInertia）；引信"掠过"记忆随主热源切换重置。
- 编译：未编译（离线无 MC 类路径）；javac 语法扫描除类路径类错误外无错。
- 测试：`tools/ai/test_ir_seeker_reset.py` 15 项行为（真实 IrSeekerLogic/IrSignature）+ 11 项接线守卫全过；在基线上失败（导引头类不存在）。`test_aam_fire_gate`、`test_campaign_threat_hud`、`test_debug_probe_gate` 通过；`probe_ir_rules.py` 在基线上同样失败（既有问题，未处理）。
- 运行未验：全部游戏项（第 4 段）。

## 7 风险与未知
- 视在热门限、跟踪速率等数值是首版估计，需实测调参（专责验收）。
- 生物扫描半径 160 格；更远的玩家/生物不可见。
- HUD 捕获仍按船，导致飞机 HUD 不能对玩家/生物先锁后射。
- 红外弹现在都吃面包前 10 tick 推力加速（旧版有 target_ship 的弹因"雷达制导"跳过加速）；起飞段速度可能比以前快，实测看。
- 已知未修：五处 NBT 键写成"锁定模弍"（应为"锁定模式"），修正会改变面包锁定模式行为，留光电卡评估。

## 8 审查结论
