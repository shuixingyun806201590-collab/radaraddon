# IFF-1 同码/同队友军弹不被己方告警·ECS·APS·近防炮拦截

- 状态：待审
- 来源：紧急 bug（用户 11-04："队友的武器会被已经 IFF 绑定过的自己人的反导系统拦截"）
- 执行：Claude（修复会话 IFF-1）；允许替代：无
- 准入：推送 GitHub；本容器无 gradle/MC jar，不能 compileJava、不能进游戏
- 审查：非执行会话；按 [REVIEW](../REVIEW.md)
- 基线：`integrate-20261014@33f35458` ｜分支名：`fix/iff-intercept`
- 部署：本卡不部署；合整合线后按 AGENTS 由部署会话构建（须 `reobfJar --offline` 含 sealCores）
- 相关技术卡：[TK-012 本舰保护](../../../工作经验/tech/TK-012-own-ship-guard.md)（本舰保护不变量保留）
- 不许碰：`BreadMissileVsSafety.rememberLaunchContext`（TC-1 审计钉死的玩法守卫）、Registry ID、SavedData、网络协议、CBC/TAOV 弹坐标

## 1 目标与玩家可见结果
同一 IFF 码（或 TAOV 同队/盟友）一方发射的弹药，不被己方告警 / ECS / APS / 近防炮 / ECS 垂发当来袭交战；敌弹照拦；码 0 = 未设置，不当友军。

## 2 已证事实（路径表，改前）
| 系统 | 选目标位置 | 友军判断（改前） | 缺口 |
|---|---|---|---|
| ECS 控制台扫描 | `MissileWarningBlockEntity.performScan` | `IncomingMunitionFilter.ignoreForWarnAndAps` | 陆基 ownShipId=0：IFF 全跳过 |
| APS / ECS-2 垂发 | `ApsEngagementCoordinator.tryEngage/launchVls` | 同上 | 同上 |
| ECS-2 近防/RCWS/舰队射手 | `Ecs2Station` 计划，目标来自控制台扫描 | 继承扫描过滤 | 同上 |
| 近防炮（本地+ECS 分配） | `CiwsBlockEntity.resolveThreat→isUsableThreat` | 过滤器 + `matchesMunitionIff(本炮码)` | 陆基只认弹体戳；未戳弹（CBC/TAOV/地面发射/徒步玩家）无从判断 |
| RWR/AI 机感知/反炮兵 | `RwrScan`、`FighterAirPilot`、`TacSense`、`CounterBatteryOps` 等 | 同一过滤器 | 船上可用；`ShipAiFrom` 不读 |
| 拦截弹中途 | `ApsInterceptorGuidance` | 只追 tagged 目标，不改目标、无面杀 | 无 |
| RCWS / 舰队 SAM | `EcsRcwsShooter`、`fleet/*` | 只打 VS 船（飞机/直升机），不选弹药 | 不涉及 |
| AI 近防炮 | `AiCiwsTargeting.isPlayerMissile` | 过滤器（ownPos 传了弹体位置） | 敌方 AI 侧，未改（见第 7 段） |
| 战役 PAC-3 / 近炸 | `CampaignBases:79`、`CampaignCombat:193` | 只排除 `CampaignSource` | 敌方战役侧，未改 |

根因（代码证据）：
1. `IncomingMunitionFilter.ignoreForWarnAndAps`（基线 :30–45）所有 IFF/盟友判断包在 `if (ownShipId != 0L)` 里，陆基 ECS/APS/近防炮完全不看 IFF。IffRegistry 只按船号存，陆基没有码来源。
2. 发射方身份：本模组弹由 `rememberLaunchContext` 记 launch_ship + 戳；CBC/TAOV 弹只有 `ShipAttackLog` 的 `ShipAiFrom`，过滤器不读；徒步玩家弹无船号。`resolveLaunchShip` 只在 ≤12 tick 用位置认船。

## 3 设计（已实现）
- `combat/MunitionIffRule`（纯）+ `MunitionIffFacts`：本舰（launch/host/from==本舰，own≠0）→ 友；防御方码≠0 且 戳 / 发射船码 / 宿主船码 / 出生船码 / 玩家座驾码 / 无船时发射点区域码 任一相等 → 友；船上再看 TAOV 同队/盟友（发射船或玩家）→ 友；否则照打。码 0 永不匹配。
- 防御方码 `MunitionIffRule.ownCode`：船码 → 本台方块码（近防炮 `iffCode`）→ 陆基区域码。
- `combat/StationIff`：陆基区域码 = 32 格内最近的非零码 IFF 设备（搜索/跟踪/机载雷达、近防炮、战术电台、地面电子战）；先 `isLiveMinecraftLevel`，只读 `getChunkNow` 已加载区块的已有 BE；8 格一格缓存 100 tick，换维清。
- `combat/LaunchIdentity`：统一取发射方事实；出膛戳 `stampAtLaunch` 只写已有键 `radaraddon_launch_iff`：发射船码优先；他模弹（CBC/TAOV）无戳时用宿主船/出生船码。本模组弹不加宿主/区域戳（`LaserIlluminationIndex.handheldMatches` 用戳配对激光，语义不变）。玩家/区域码只在判定时现算，不落戳。
- `combat/LaunchIffJoin`：`EntityJoinLevelEvent` LOWEST，跳过读档，对 `RwrScan.isMunition` / 近防可打炮弹盖戳；跳过拦截弹。
- `IncomingMunitionFilter`：新增 5 参重载（本台码），4 参调用陆基时自动查区域码；拦截弹/诱饵/杂波仍最先排除；TC-2 的 `looksLikeOwnPadLaunch` / `looksLikeUnstampedOwnOutbound` 保留。`CiwsBlockEntity` 传本炮码。
- `ShipAttackLog.onJoin` 读档不再按当前位置补 `ShipAiFrom`（过滤器现在读它）。
- 存档/网络：未改协议、Registry、SavedData；NBT 只多写已有键。

## 4 验收（不许删改）
- `python tools/ai/test_iff_intercept.py`：真实 `MunitionIffRule` javac 编译跑 26 个场景（陆基同码不拦、陆基敌弹照拦、船上同码/TAOV 同队不拦、码 0 不当友军、未戳弹按发射/宿主/出生船回溯、玩家座驾/徒步区域、本舰、优先级）；13 个规则变异体 + 12 个接线变异体全部被杀。
- 回归：own_ship_guard、ciws_vs_damage、terminal_cancel_audit、launch_ctx_once、ecs2_core/boundary/e0/hud、ecs_engage/inventory/radar、iff_registry、airborne_iff、ai_friendly_fire、ship_ai、ship_ai_player、munition_same_launcher、campaign_ciws、ai_rwr_sense 通过。
- 游戏内（运行待验）：见第 6 段。

## 5 自检
- [x] 已推送 `fix/iff-intercept`
- [ ] 编译通过：本容器不能 gradle（无 MC jar）；`javac -sourcepath` 只剩 MC 类缺失，无语法错
- [x] 相关测试全跑（`ecs2_net` 基线即失败：浅克隆缺 OLD_REV；`ship_ai_player` 基线 2 项 ext 协议失败，与本卡无关）
- [x] 回归测试在旧规则上失败（变异体）
- [x] 新增静态缓存换维清理（`StationIff.clearDimension`）
- [x] 协议 / 存档键 / 注册 ID 未改

## 6 结果
已做：上述共用规则、陆基码来源、出膛戳、近防炮传码。编译待验、运行待验。
游戏内验法（双端同 jar 全退再进）：
1. 陆基：地面放搜索雷达设 IFF 1234 + ECS 控制台 AUTO（+近防炮设 1234）；队友飞机机载雷达设 1234 后在上空发射导弹 → 不告警不拦。队友不设码（0）或设 5678 → 照拦。
2. 船上：本舰 1234，队友船 1234 打 CBC 炮弹/导弹掠过 → 不拦；敌船 5678 → 拦。
3. 徒步玩家在 1234 阵地 32 格内肩扛防空弹 → 本阵地不拦。
4. 本舰出膛弹、拦截弹互不拦（TC-2 行为不变）。

## 7 风险与未知
- 区域码按 32 格最近设备：敌方若在我方雷达 32 格内发射会被当友；未设码的阵地仍全拦。
- ~~`CiwsVsTargeting` / `EcsAirContacts` 对飞机平台的陆基 IFF 只在船上判~~：已由续卡 IFF-1b 修（同码飞机陆基也不打），见 [ECS-UI 卡](2026-11-04-ecs-ui-ciws-tracers.md)。
- `AiCiwsTargeting.isPlayerMissile:37` 把弹体位置当 ownPos，`looksLikeOwnPadLaunch` 可能放过近处玩家弹（敌方 AI 侧，未改）。
- 战役 PAC-3 / 近炸不排除玩家拦截弹；`MunitionAirburst` 空爆只豁免同发射器（物理爆炸，不属选目标）。未改。

## 8 审查结论
（待填）
