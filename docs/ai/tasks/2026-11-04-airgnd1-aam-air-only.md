# AIR-GND-1 机载雷达空中模式与空空弹只打空中目标

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：紧急 bug。用户 11-04："控制区（战役据点）里的地面单位，比如 PAC 发射车、豹式坦克之类，会被机载雷达搜索到，导致被空空导弹打击摧毁。"
- 执行：Claude（会话 AIR-GND-1，云端；只能离线测试，不能 compileJava、不能进游戏）
- 准入：推送 GitHub ✔；compileJava ✘（容器无 Gradle/Forge 缓存）；进游戏 ✘
- 审查：整合会话（@parent，不是执行会话）
- 基线：`integrate-20261014@05d4ef01` ｜ 分支名：`fix/aam-air-only`
- 部署：本卡不部署，不跑 reobfJar；合整合线后由 Grok 4.6 部署
- 相关技术卡：已查 tech/INDEX，无机载雷达/空空目标分类专卡；经验见 [BAL1/2](../../../工作经验/lessons/player-missile-vs-ai.md)、[机载本机](../../../工作经验/lessons/airborne-own-airframe.md)
- 不许碰：对地武器（AGM/航弹/CCIP/CCRP/吊舱 EO 锁/WSO GPS）、舰空/陆基/单兵防空的目标选择、伤害数值、协议、Registry ID、NBT 键名

## 1 目标与玩家可见结果
机载雷达 TWS/SCR/STT/HMS（全是空中模式）只列出、只锁空中目标；机载空空弹（近距 Closemissile、中距 Missile2、远距 Farmissile、命名 AIM-54C/AIM-260A/R-37M）不拿地面/水面目标，红外导引头不截获地面/水面热源。据点里的 PAC/雷达/TOR/猎豹/T-72/火箭炮、GV 坦克、水面船不再出现在空空画面里，也不会被空空弹打掉。AI 飞机、直升机照常。

## 2 已证事实（基线 05d4ef01）
- 战役虚拟单位：`SensorScanOps.overlays` → `CampaignIntel.bodies` 把**全部**活着的虚拟单位（含 PAC2/PAC3/RADAR/TOR/GEPARD/T72/SMERCH/CIWS/SHIP）作为 SensorBody 推给机载雷达内核（`fillAirborneDwell`）。机载雷达下视 `lookDown` 时地面单位正常出点。
- VS 船（GV 坦克、实体化战役部件、水面船）：内核快照里所有 VS 船都参与；`toAirborne` 只滤本机件/低 PD，没有"是否在空中"的判断。旧（无内核）路径 `performScan` 同样全收。
- 锁定：`applyLock` 只拦本机/友军/干扰，不看目标是否在空中；HMS、TWS、STT、WSO 交接都进这里。
- 空空弹：`MissileGuidanceSystem.register` / `onEntityJoin` 的 AAM 分支接受任何 `target_ship`（`AirborneRackFirePacket` 取 `getPrimaryLockedShipId()`，无雷达锁时是 EO 锁号——对地吊舱锁的地面目标也会给空空弹）。
- 红外：`IrSceneScan.scan` 收所有 VS 船、所有生物（含步行玩家）、战役虚拟 mobile 单位（含 SHIP），机载挂架 `IrRackSeeker` 与在飞弹共用。
- 近炸：雷达空空弹的近炸只量**自己的目标**（`ShipAimContact.proximityPoint` / `PlayerAirFuze.hullPass`），红外弹只对跟踪的热源 `fuze`。所以目标不是地面时，地面单位不会触发近炸；问题全在"拿到地面目标"。接触（`CampaignCollision.trace`、体素接触）是真撞上，保留。
- 现有"空中"判断：`PlayerAirFeel.aircraft`（战役种类）、`TaovAllyIff.isAircraftType`（TAOV 黑板，直升机算飞机）、`CampaignCiws.airborne`（船底离地/海面 > `CampaignIntel.AIR_CLEARANCE`=6，T-72 不打飞机用它；未加载地面按海面）。BAL-2 `AirDefenseHit.hullLike` 的优先级同为"TAOV 类型 > 高度"。
- 根因：机载雷达和空空弹链路里**没有任何**"目标是否在空中"的判定。

## 3 设计（已实现）
- 新顶层纯类 `radar/AirTargetRule`：`air(campaignAircraft, vsHull, taovAircraft, airborneByHeight)`：战役种类 > 非 VS 船体（幽灵/僚机/诱饵/虚拟/未加载）按空中 > TAOV 类型 > 船底高度；`clear(bottom,floor)` 与 `CampaignIntel.airborne` 同式（`>` 6）；`livingAir`（站地/水中否，鞘翅是，否则按离地）；`airOnlyRound`（命名空空或机载空空类名，且非 manpads）。
- 新顶层 `radar/AirTargetCheck`：读世界（先 `isLiveMinecraftLevel`，FakeLevel→按空中=旧行为）；`CampaignCiws.airborne` 改 public 复用。`airOnly(RadarFrame)` 只删 span，照射脉冲/杂波/干扰原样。
- 接线：
  - `SensorScanOps.fillAirborneDwell`：`CampaignIntel.observe` 之后、显示场 merge 之前滤空中（战役地图情报照旧能看到地面单位）；僚机 `fillAirborne` 传 false 不变。
  - `AirborneRadarBlockEntity`：旧扫描、IFF 友军叠加、WSO 地面指示不进黄框；`applyLock` 拒非空中目标（提示"对地请用吊舱/GPS"）；`updateTracking` 已锁目标落地/本是地面则掉锁。反辐射"标记辐射源"（`markRadarSource`）先绑辐射源再锁，已绑辐射源的目标豁免（ARM 打地面/舰上雷达不变）。`lockEo`（吊舱）不动。
  - `MissileGuidanceSystem.register` / join：机载空空弹拿到非空中目标 → 只删 `target_ship/ai_target_ship`，按无锁发射飞（红外弹 cue 置 0，导引头自己找空中热源）；限流日志 `aam-air-only drop surface`。
  - `IrSceneScan.scan(..., airOnly)`：船/生物/战役单位按规则过滤，热焰与太阳不动；在飞弹按 `AirTargetCheck.airOnly(missile)`；机载挂架 `IrLaunchCueService` 传 true；单兵 `ManpadsLauncherOps` 走旧 8 参重载不变。
- 存档/网络：无新 NBT 键、协议、注册 ID。
- 明确不做：不改对地武器、舰空/陆基/单兵防空、伤害、近炸半径；不加新阈值；bread 原生"生物 UUID 锁"（`LivingAamGuidance`）不动。

## 4 验收（不许删改）
- 回归 `python tools/ai/test_aam_air_only.py`：当前树 70/70；`--rev 05d4ef01` 必须失败；`--mutants` 17/17 全被抓。
- 反例：战役虚拟 PAC-2/PAC-3/雷达/TOR/猎豹/T-72/火箭炮/近防炮/舰艇、实体化 PAC、GV 坦克、TAOV 坦克/船、水面船、步行/游泳玩家 → 不是空中。
- 正例：战役战斗机/轰炸机/直升机、TAOV AI 战斗机/直升机（含贴地 1–2 格）、玩家飞机离地 7 格、幽灵/僚机/诱饵 → 空中；热焰/太阳仍进红外场景；单兵/舰载/陆基防空、僚机画面、吊舱 EO 锁、ARM 标记不变。
- 既有回归不退化：airborne_iff、ai_aircraft_hp、ir_seeker_reset、ir_seeker_r2、named_aam_damage、iff_intercept、bal2_small_ad、bal1_player_missile、airborne_self_exclusion、campaign_ciws/intruders/vehicles、ground_campaign 及引用改动文件的其余测试（第 6 段）。
- 游戏内检查：
  1. 开战役，飞到据点上空下视 TWS：PAC/雷达/坦克不出点，敌机出点；F 锁不到地面单位。
  2. 吊舱 EO 锁地面 PAC 后挂空空弹按开火：弹按无锁飞出，日志 `aam-air-only drop surface`，PAC 不掉血；同一锁打 AGM 照常。
  3. 近距红外弹对着坦克/船：无截获提示；对着敌直升机（含低飞）能截获、命中。
  4. 锁住的敌机降落停稳后掉锁。
  5. ESM 标记地面雷达后反辐射弹照常发射命中。

- R2（11-04 用户裁决后追加）：`test_aam_air_only.py` 96/96、`--mutants` 24/24；选反舰/AGM/炸弹/反辐射/未选时座舱雷达能锁水面船与 PAC，选空空弹（13/14/16/17/20、命名空空弹）锁不了船/PAC、能锁敌机；切换武器序列 5→13→18→无→17 已锁水面船分别 保留/掉/保留/保留/掉；协议 375 后 rcws_world_aim / rotor_sync / emals_assets 的协议号断言同步更新。
- R2 游戏内：HUD 选反舰弹锁住船 → 切到空空弹，1 秒内绿锁掉、船从画面消失 → 切回反舰弹，船重新出点可锁；选 AGM 锁 PAC 正常。

## 5 自检
- [x] 已推送 `origin/fix/aam-air-only`
- [ ] 编译通过——**未跑**（无 Gradle/Forge 缓存），需整合线 compileJava
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败（`--rev` 0/1：AirTargetRule 不存在）
- [x] 无吞异常；无新增静态状态
- [x] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突：基于最新 05d4ef01，暂无
- [x] 不违反不变量（顶层类、FakeLevel 先判、只读已加载、不 pin/discard）

## 6 结果
- 改动：`radar/AirTargetRule`、`radar/AirTargetCheck`（新）；`radar/SensorScanOps`、`block/entity/AirborneRadarBlockEntity`、`MissileGuidanceSystem`、`guidance/ir/IrSceneScan`、`guidance/ir/IrRackSeeker`、`guidance/aam/IrLaunchCueService`、`campaign/CampaignCiws`（airborne 改 public）；测试 `tools/ai/test_aam_air_only.py`。
- 离线：本测试 70/70，变异 17/17，`--rev 05d4ef01` 失败。
- 与基线 worktree 逐个对比引用改动文件的 41 个测试 + ground_campaign/ai_aircraft_hp/named_aam_damage/bal2_small_ad：新增失败 0（`airborne_radar_scan` 曾因签名前缀匹配失败，已调整重载顺序后 26/26）。基线就失败且 FAIL 行一致：acm_a1a2、acm_integration、acm_r2_fire_gate、acm_r2_shot_receipts、airborne_relock、ew09_c10、far_lock_fixes、radar_jam_consistency、campaign_air_defence、campaign_aa_damage、campaign_shell、campaign_threat_hud、taov_campaign_separation；fleet_catalog、fleet_guidance、munition_final_runtime 基线同样 javac 失败于未改动文件（仅路径不同）。
- 通过：airborne_iff、ai_aircraft_hp、ir_seeker_reset、ir_seeker_r2、named_aam_damage、iff_intercept、bal2_small_ad 125/125、bal1_player_missile、airborne_self_exclusion、campaign_ciws/intruders/vehicles/ace、ground_campaign 126 门等。
- 编译待验，运行待验。

## 7 风险与边界
- **机载雷达不再给对舰/对地雷达导引弹提供目标**：空中模式不列水面/地面，`AirborneRackFirePacket` 的雷达导引对舰弹若只靠座舱雷达锁会锁不到；仍可用吊舱 EO 锁、WSO GPS 锁舰。若需要雷达对海，应另开 SEA/GM 模式（策划），不在本卡。
- 贴地低飞：TAOV/战役直升机按类型永远算空中（含停在地上）；玩家自建、无 TAOV 类型的直升机离地 ≤6 格算地面（与 T-72/CIWS 同规则）。停机坪上的 TAOV 飞机仍可被锁（类型优先，与 BAL-2 一致）。
- 未加载/读不到船体的 VS 号、幽灵、僚机、诱饵按空中（旧行为）。
- 地面友军不再画绿点（空中画面只画空中友军）。
- bread 原生生物锁（"target" UUID）不受本卡约束。

## 8 R2：空中闸只在空空链路生效（用户 11-04 裁决，经整合会话转达）
- 座舱雷达仍要能给对地/对海武器锁水面船与地面目标。座舱雷达没有对地/对海**模式**，所以**以驾驶员 HUD 当前选中挂架为准**：选中空空弹（`AirbornePylonSnap.aamFamily()`：13/14/16/17/20，命名 AIM-54/AIM-260/R-37M 经 FleetRackKinds 映射到 17）→ 画面滤地面/水面、拒锁、已锁目标落地/本是地面则掉锁、WSO 地面指示不进黄框；选其他武器或没选 → 与改前完全一样（含战役地面单位照旧显示）。
- 纯规则 `AirTargetRule.weaponClass / clampWeapon / airGate / radarAccepts(weapon, armEmitter, targetAir)`；BE `radarAccepts(sl,id)` 只有选中空空弹时才去读目标是否在空中。已绑定的反辐射辐射源永远例外。`markRadarSource` 没选空空弹时走改前 `lock()`。
- 选中挂架只在客户端（`HudStoresBar`），新增顶层 `client/hmd/HudWeaponClassSync`：`HudRadarScope.render` 每帧调用，变化即发、每 2 s 重发 `SetAirborneMode` 码 13 `"WPN"`（scrScanAngle = 0 未选 / 1 空空 / 2 其他），服务端 `setSelectedWeapon` 只存内存（transient，重进后 2 s 内恢复）。
- **协议**：主通道 374 → 375，不加新包（仍 251 个 registerMessage），沿用 SetAirborneMode 加码先例（码 9–12）。须双端同 jar 全退再进。
- 弹侧兜底不变：MGS register/join 删目标键、`IrSceneScan` airOnly、机载红外挂架只截获空中热源。所以"选反舰弹锁 PAC → 再切空空弹发射"的空空弹仍拿不到地面目标。
- 边界：同一部雷达多人看 HUD 时最后发的人说了算；HUD 雷达镜不渲染（未开 HUD）时保持上次类别；未选挂架按改前行为。第 7 段第一条代价（雷达不能锁水面船）因 R2 已解除。
