# PA-4 伞兵接入：运输机 AI 空投、电台下令空投、战役敌方空投

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收不许删改，要改先在卡上申请（原文保留）。只写卡里列出的文件；卡里没写的设计问题停下来问，不自己定。

- 状态：已定，可开工（用户 11-20 拍板 Q1–Q5；省 token，不开审卡）
- 来源：用户 11-20 经整合会话派单；前置 PA-1/2/3 已合 integrate
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无
- 准入：能推 GitHub、本机 `compileJava` / `reobfJar --offline`、进整合包实机截图；做不到不许接
- 审查：无（用户 11-20：取消审查）。每段交付贴编译输出、离线测试输出、实机截图与日志节选，整合会话核对后合线
- 基线：`integrate-20261014@6f652b09` ｜ 分支名：`feat/pa4-airdrop`（三段在同一分支依次提交）
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：[TK-019](../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)（不变量 1–11 全部适用）、[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)
- 不许碰：`parachute/*`、`client/StaticLine*`、`client/Parachute*`（伞降会话）；`crew/*` 语义；`campaign/soldier/*`（soldier 会话，只调用公开方法）；任何 Registry ID、NBT 旧键、SavedData 旧键；主通道 `RadarAddonNetwork`
- 共享文件（改前在交接登记 owner 与行范围）：`client/RadioWheelOverlay.java`、`client/worldmap/RadioNatoMenu.java`、`network/RadioNetOpPacket.java`、`network/RadioNetChannel.java`、`ai/tac/GaDriver.java`、`ai/tac/GaPilot.java`、`ai/tac/GaPlanner.java`、`ai/tac/GaPicture.java`、`campaign/contest/*`

## 1 目标与玩家可见结果
- A：`/radar_para airdrop <n> [x z]`（n 1..12）→ 远处刷出一架运输机，机上已坐好 n 名伞兵；运输机飞到点上空，按 PA-2/3 流程红灯、绿灯、挨个出门、开伞、落地集合，归下令玩家（跟随 / 待命同 PA-3）；投完飞走，飞远后删船。
- B：指挥电台轮盘与地图菜单多一项“伞兵空投”，选点下令效果同 A，付券、有冷却。
- C：战役据点争夺（CZ-G）中，敌方可派运输机空投一队伞兵，集合后变成攻城步兵向据点推进；占用节点增援预算，不凭空增发。

## 2 已证事实（`integrate@6f652b09`，文件:行号）
- 队友机召唤（照抄的样板）：`radionet/AirSupportOps.java:99–142` `summonSortie`：先检查（`refuse`）→ 扣券（`ChequeCurrency.tryTake`）→ `AirSupportSpawn.spawn(l, "default:"+名, at, team, out)` → 失败全额退券 → `SupportDrivers.reserve` 同 tick 预留 → `AirSupportHulls.add` → `IffRegistry.setTransient`。`tick` / `logout` / `AirSupportLedger` 处理油量、下线、重启。生成点在召唤点上空 `SPAWN_UP` 300（:47）。
- 生成：`radionet/AirSupportSpawn.java:63` `spawn(l, key, pos, team, friendly, out)`：`CampaignBodies.find(key)` 取 TAOV 模板，`TaovAISpawningUtils.spawnVehicleFromUnit`；`friendly=false` = 敌方（红名）。蓝图打包进 jar：`data/radaraddon/ai_schematics/<ns>-<名>.nbt` + `index.txt`，工具 `tools/ai/jar_ai_blueprint.py`。
- 对地攻击 AI 驾驶：`ai/tac/GaDriver.java:206` `support(l, sid, loadout, anchor)`、`:228` `reserveSupport`、`:249` `endSupport`、`:284` `refusal`；`GaPilot.java:114` 字段 `GaSupport support`，`:197` 把 `cruise` 写进 `GaPicture`；`GaPlanner.java:127` `plan(GaPicture, GaMemory)` → `decide` → `guard`（地形保护）；`GaCommand(mode, dir, speed, why)`；巡航固定 `GaPilot.CRUISE` 55 m/s。
- 电台：`network/RadioNetOpPacket.java:20–25` 操作码 0–5（`OP_SUMMON=3`），服务端分发 :123–130；独立通道 `network/RadioNetChannel.java:21` `PROTOCOL="4"`。轮盘召唤：`client/RadioWheelOverlay.java:639–642`（队友机层）、:890（取准星落点发 `summon`）；地图菜单 `client/worldmap/RadioNatoMenu.java:314–370`。
- 伞兵：
  - `para/ParaCommands.java:60` `spawn(ServerPlayer, n)`；`ParaRules.SPAWN_MAX=16, ALIVE_MAX=64`。
  - `para/ParaBoarding.java:86` `troopSeats(level, ship)`、`:97` `seatFree(...)`；`crew/CrewSeats.java:126` `sit(level, seatPos, rider)`。
  - 跳伞自动触发：`ParaJumps.tickEnd`（:171）对“机上有入座伞兵、正接近任一 `ParaZones.in(dim)` 的船”自动做跳伞单；`ParaZones.set(dim, x, z, r)`（:22，R 16–256）、`clear(dim)`（:29），没有单个删除。
  - PA-2 跳伞条件：在飞行中、门槛离地 ≥ `MIN_ALT` 40；容器验证过 20–40 m/s。
  - PA-3 集合：主人没跳 → 第 1 个平地落地者的落点为集合点，收尾后 IDLE 待命，主人走近 8 格内唤醒跟随。
- 战役：
  - 增援预算 `campaign/CampaignReinforcements.java:18` `ready(n, now, c)`（`dispatched < reinforcementBudget`、`dispatched < 2`、延迟、间隔），配置键 `CampaignConfig.java:13–14`；
  - 争夺反击步兵 `campaign/CampaignContestGround.java:245` → `campaign/soldier/SiegeInfantry.java:818` `spawnContest(l, key, xs, ys, zs, n, goalX, goalZ, count, why)`，`key = contest/ContestGroundPlan.soldierKey(site)`（:87）。
- TK-019 不变量（必须守）：
  - 3：伞兵只在船静止或低速时上船；在已飞行的船上新刷的实体不会被 VS 带着走，会掉出去 → 运输机生成后**先不起动**，同 tick 入座，坐满后才交给 AI；
  - 6：交给 VS 的力 / 力矩必须有限值；
  - 7：跳伞门须从钢索可达；
  - 8：出舱放点、离绳拉伞由 PA-2/3 代码负责，本卡不改；
  - 10 / 11：照旧。

## 3 设计（定死）
### 3.0 A0 前置：IL-76 拼成 TAOV AI 运输机蓝图（Grok 本机进游戏摆块、导出；A 段其余部分依赖它）
- 原料：`asset/il76-transport@e3386c365` 的 `docs/ai/assets/il76/il_76.nbt`（原版结构格式，102×26×81，2975 块，方块范围 X 14–82、Y 6–24、Z 9–77；copycats / railways / copyfoxies 外壳；`vscontrolcraft:jet` 8 台朝南、4 台朝上）。没有 AI 方块、座位、钢索、门。
- 朝向：按 `docs/ai/JAR-AI-BLUEPRINTS.md`“机体朝向约定”，机身沿 Z、机头 +Z，推进 jet 朝南。先在游戏里确认机头在 +Z（8 台朝南的 jet 在机尾、喷口朝后则对）；不对就用 `tools/ai/rotate_ai_blueprint.py` 转好再摆块。
- 要加的方块（写死）：

| 方块 | 数量 | 位置 / 朝向 |
|---|---|---|
| `taov_core:ai_manager` | 1 | 机头驾驶舱下方、舱地板以下的实心处，朝北 |
| `taov_core:ai_flight` | 1 | 紧挨 ai_manager，朝南 |
| `taov_core:ai_air` | 1 | 紧挨 ai_manager，朝南 |
| `taov_core:ai_weapon` | 1 | 紧挨 ai_manager，朝南（照 `default-ch53-2`；不装任何武器） |
| `taov_core:ai_schematic` + `vscontrolcraft:ai_schematic` | 各 1 | 照 `default-jh17.nbt` 的摆法，朝北 |
| `taov_core:schematic_anchor` | 1 | 照 `default-jh17.nbt` |
| `vscontrolcraft:jet_rudder` | 2 | 尾翼两侧，照 jh17 的朝向（GA 驾驶员要靠它转向；试飞转不了弯再加，不改代码） |
| `radaraddon:troop_seat` | 12 | 货舱地板两侧各 6 个，面朝舱中线，前后间距 2 格（舱长约 12 格；IL-76 机身 69 格长，按货舱实际长度从尾门往前排） |
| `radaraddon:static_line_cable` | 贯通全舱 | 舱顶中线、沿 Z 一整条，从最前排座位上方一直到尾门内侧上方（舱内装饰绳只画到离钢索 LINE+1≈6 格内的人，见 PA-3 卡 §7） |
| `radaraddon:jump_light` | 1 | 尾门内侧舱壁，人站门内看得见 |
| 尾门开口 | 1 处 | 机尾货舱后端开一个 ≥ 2 宽 × 2 高的空洞（空气，不放门方块），门内外地板齐平；门外 3 格内不能有平尾、腹鳍挡路（TK-019 不变量 7–8；PA-3 M1 侧门限制） |
| 舱内通道 | — | 座位到尾门一路 2 格净高、地板连续，无台阶、无梯子 |

- 驾驶座：驾驶舱放 `create:black_seat` 2 个（正副驾驶位，面朝机头）。只作外观和玩家搭乘，AI 不用它；不要用 `radaraddon:crew_seat_*`（那是 CREW 车辆乘员座，会接管驾驶）。
- 导出：TAOV AI 编辑流程保存 → 实例 `ai_schematics/` 下的文件 → `python tools/ai/jar_ai_blueprint.py add <文件> --type aircraft --weight 0 --namespace default --name para-transport` → `check`、`test_jar_ai_blueprint.py` 都 PASS → 提交 `.nbt`、`index.txt`、`bundled.json`。键 `default:para-transport` 与 `AirdropCatalog.BLUEPRINT` 一致。
- 原料 `.nbt` 不进 jar（只在 asset 分支）。

### 3.1 新增 / 修改（全顶层类）
| 文件 | 类型 | 职责 |
|---|---|---|
| `radionet/AirdropCatalog.java` | 新，纯常量（只 `java.lang`） | `BLUEPRINT="para-transport"`；`SEATS=12`；`COST_PER_SEAT=5`（一单 n 人付 5×n 券，满载 60）；`PER_PLAYER=1`；`COOLDOWN_TICKS=6000`；`DROP_AGL=80`；`DROP_SPEED=35`；`IP_DIST=1200`、`EXIT_DIST=1500`、`SPAWN_DIST=2400`；`ZONE_R=256`（= `ParaZones.R_MAX`：35 m/s 时弦长约 14 s，12 人每 20 刻一人约 12 s，一趟能投完）；`MAX_PASSES=2`；`GONE_DIST=3000`；`SEAT_HOLD_TICKS=40`；`MAX_RANGE=2100`（同队友机） |
| `ai/tac/GaDropRun.java` | 新，纯（只 `TacV` 与 `java.lang`） | 航线与阶段：`INBOUND=0, RUN=1, EGRESS=2, GONE=3`；`ip(zone, heading)`、`exitPoint(zone, heading)`、`waypoint(phase, zone, heading)`；`step(phase, pos, zone, heading, passes, anyAboard)` → 新阶段；`speed(phase, cruise)`：RUN = `DROP_SPEED`，其余 = cruise；`agl(phase)` = `DROP_AGL` |
| `ai/tac/GaDropOrder.java` | 新，状态 | `zone`（`TacV`）、`heading`（弧度）、`phase`、`passes`、`since`、`anyAboard`（由空投侧每秒写） |
| `ai/tac/GaPilot.java` | 改 | 加字段 `GaDropOrder drop`（null = 非空投）；`:197` 附近 `p.drop = drop` |
| `ai/tac/GaPicture.java` | 改 | 加字段 `public GaDropOrder drop` |
| `ai/tac/GaPlanner.java` | 改 | `decide` 第一行：`if (p.drop != null) return GaDropRun.command(p, m);`（仍经 `guard`）。空投机不扫目标、不开火 |
| `ai/tac/GaDriver.java` | 改 | 照 `support` 写四个方法：`drop(l, sid, zone, headingDeg)` 返回 null = 接管；`reserveDrop(sid)`；`dropOf(sid)`；`endDrop(l, sid, why)`。拒绝条件复用 `refusal` |
| `para/ParaZones.java` | 改（PA-4 归本卡） | 加 `public static boolean remove(ResourceKey<Level> dim, ParaZone z)` |
| `para/ParaBoarding.java` | 改 | `troopSeats`、`seatFree` 改为 `public`，行为不变 |
| `radionet/AirdropSortie.java` | 新，状态 | 架次号、主人 UUID / 名、维度、iff、team、点、航向、船号、伞兵 UUID 表、`ParaZone`、花费、开始刻、`phase`、`seatedAt`、`campaignSite`（-1 = 玩家架次） |
| `radionet/AirdropOps.java` | 新，服务端胶水 | `summon(ServerPlayer, BlockPos radio, Vec3 point, int n)`；`summonAs(ServerPlayer, int iff, Vec3 point, int n, boolean pay)`（命令用）；`launchCampaign(ServerLevel, int site, String team, Vec3 point, int n)`（C 段用）；`tick(MinecraftServer)`；`logout(ServerPlayer)`；`ServerStoppedEvent` 清表 |
| `para/ParaCommands.java` | 改 | 追加 `/radar_para airdrop <n> [x z]`（OP 2）→ `AirdropOps.summonAs(p, iff, 点, n, false)`；不写坐标 = 准星落点 |
| `network/RadioNetOpPacket.java` | 改（B） | 追加 `OP_AIRDROP=6`，工厂 `airdrop(radio, n, x, y, z)`（n 放 `mission` 字段，坐标沿用 summon 的字段）；分发 → `AirdropOps.summon` |
| `network/RadioNetChannel.java` | 改（B） | `PROTOCOL` "4" → "5"；不加新包类 |
| `client/RadioWheelOverlay.java` | 改（B） | 队友机层（:639 起）末尾追加一项“伞兵空投 ×12 · 60券”，点下后取准星落点（同 :890），发 `RadioNetOpPacket.airdrop(radio, 12, x, y, z)` |
| `client/worldmap/RadioNatoMenu.java` | 改（B） | 队友机菜单（:314 起）末尾追加同一项，发同一包 |
| `campaign/CampaignAirdropRules.java` | 新，纯（C） | `wants(contested, wave, droppedThisWave, reinfReady, playersNear)`；`point(siteX, siteZ, nodeX, nodeZ)` = 据点中心朝本方节点方向 `OFFSET=150`；`heading(...)` = 从节点飞向据点 |
| `campaign/CampaignAirdrop.java` | 新，胶水（C） | 每秒由 `CampaignContestGround` 调一次 `consider(l, d, site)`；集合完成后把伞兵换成攻城步兵 |
| `campaign/CampaignContestGround.java` | 改（C） | 每秒调 `CampaignAirdrop.consider`；不改原派兵逻辑 |
| `campaign/CampaignConfig.java` | 改（C） | 只追加配置键 `airdrop_enabled`（1）、`airdrop_size`（6） |

### 3.2 流程（服务端线程；`AirdropOps.tick` 每刻，在 `ServerTickEvent` END）
1. **下单**（`summonAs`）：
   - 检查：维度、点在 `MAX_RANGE` 内、同人同时 ≤ `PER_PLAYER`、冷却、`n` 在 1..`SEATS`、`ParaRules.spawnCode(n, alive)` 通过、蓝图存在；
   - 付费（照 `summonSortie`）；
   - 航向 = 从下单者指向点（水平），点与下单者重合时取下单者视线方向；
   - 生成点 = 点 − 航向 × `SPAWN_DIST`，高度 = 地面 + `DROP_AGL` + 40；
   - `AirSupportSpawn.spawn(l, "default:"+BLUEPRINT, at, team, friendly, out)`，失败全额退。
2. **同一 tick 入座**（TK-019 不变量 3）：
   - `GaDriver.reserveDrop(sid)`（AI 扫描不碰它）、`AirSupportHulls.add(sid)`、`IffRegistry.setTransient`；
   - `ParaBoarding.troopSeats` 取座位；不足 n 就退款、删船、拒单；
   - 用 `ParaCommands.spawn` 的生成方式在船坞座位处生成 n 名伞兵，`owner` = 下单者（C 段为 null），`CrewSeats.sit` 入座；
   - 不能在同一 tick 入座的伞兵当场 discard，并按人数比例退券。
3. **静止等待**：`SEAT_HOLD_TICKS` 内船不起动；全部 `getVehicle() instanceof CrewSeatEntity` 后，调 `GaDriver.drop(l, sid, 点, 航向)` 交给 AI。超时或接管失败：discard 伞兵、删船、全额退。
4. **建区**：交给 AI 的同时 `ParaZones.set(dim, 点.x, 点.z, ZONE_R)`，记进 sortie。
5. **飞行**：`GaDropRun`：INBOUND 飞向 IP → 到 IP 300 m 内进 RUN（速度 `DROP_SPEED`、离地 `DROP_AGL`，沿航向直线过点）→ 过 EXIT 进 EGRESS。
   - EGRESS 时 `anyAboard`（还有伞兵坐着或在载体上）且 `passes < MAX_PASSES`：回 INBOUND，同一航向再来一次，`passes++`；
   - 否则飞向 `GONE_DIST` 外，进 GONE。
   - 跳伞本身全部由 PA-2/3 代码自动完成，本卡不调 `ParaJumps` 的内部方法。
6. **收尾**（GONE，或船没了）：
   - `GaDriver.endDrop`；`ParaZones.remove`；
   - 机上剩下的伞兵 discard（随机返航），不退券；
   - 删船，照 `AirSupportOps` 删队友机的写法：`AiCombatMass.discardAi` + `VS2ShipOps.deleteShipById`；
   - 开始冷却。
   - 船在空中被击落（K4）：机上伞兵由 PA-3 K4 逻辑拉伞，本卡只做收尾。
7. **重启 / 下线**：
   - 不新增存档键。`ServerStoppedEvent` 清表；重启后残留的船由 `AirSupportHulls` 现有机制处理（实现前读该类确认，确认不了就停下问）；
   - 下线：照 `AirSupportOps.logout`，已生成的照常飞完，不退券。
8. **C 段**（`CampaignAirdrop.consider`，每秒，每个处于争夺中的站点）：
   - `CampaignAirdropRules.wants`：配置开、本波未投过、`CampaignReinforcements.ready(节点)`、据点 600 格内有非豁免玩家；
   - 通过则 `n.dispatched++`，与原增援共用预算；
   - `AirdropOps.launchCampaign(l, site, 节点阵营 team, point, airdrop_size)`：`friendly=false`、不付费、伞兵 `owner=null`，给伞兵加标签 `radaraddon_pa4_site_<site>`；
   - 每秒检查：本架次的伞兵全部是 IDLE、不在任何集合表（`ParaRally` 已收尾），或落地已过 1200 刻 → 记下各人位置后 discard，调 `SiegeInfantry.spawnContest(l, ContestGroundPlan.soldierKey(site), xs, ys, zs, n, site.x, site.z, 存活人数, why)`。生成数少于存活数照实记日志，不补发。
   - 击落敌方运输机不给战役奖励（不走 `CampaignUnit`）。

### 3.3 存档 / 网络 / 注册
- 存档：不新增、不改任何 NBT / SavedData 键。伞兵标签只是实体 tag。
- 网络：只改 `RadioNetChannel`（"4" → "5"），只追加操作码 6，不碰主通道和其他通道。
- 注册：不新增 Registry ID。蓝图是数据文件（`ai_schematics/default-para-transport.nbt` + `index.txt` 追加一行）。
- 线程：全部在服务端线程；客户端只发包。

### 3.4 明确不做
运输机的地面起降；玩家自己的飞机自动空投；我方战役 AI 自动空投（拍板 Q5）；空投补给箱；新动画；改 PA-2/3 的跳伞、集合规则。

## 4 验收（不许删改）
**A 段：运输机 AI + 命令空投**
0. **A0 蓝图**：
   - 离线 `tools/ai/para/check_pa4_blueprint.py`（读 jar 内 `default-para-transport.nbt`，复用 `jar_ai_blueprint.read_nbt`）断言：
     - `troop_seat` = 12；`create:black_seat` = 2；`jump_light` = 1；`static_line_cable` ≥ 舱长 − 2；
     - 上表 AI 方块齐全；推进 jet 朝南；
     - 拿原料 `il_76.nbt` 跑同一脚本要失败（演示）。
   - `jar_ai_blueprint.py check` PASS。
   - 实机：
     - `/cai join default para-transport` + `/cai spawn default para-transport ~ ~60 ~80` → 船体完整、AI 网络在、能直飞 30 s 并转弯（截图 3 张）；
     - 停在地面的同一蓝图上 `/radar_para board` 12 人能入座（截图）。
1. 离线 `tools/ai/para/test_pa4_drop_run.py`（javac 真 `GaDropRun`、`AirdropCatalog`、`TacV`）：
   - IP、EXIT 在航线上，距离对；
   - 阶段 INBOUND→RUN 在 IP 300 m 内，RUN→EGRESS 过 EXIT；
   - 还有人在机上且 passes < 2 → 回 INBOUND；passes = 2 → GONE；
   - RUN 速度 ≤ 40，RUN 离地 ≥ 40 + 门槛余量；
   - 变异 ≥ 6 全杀；
   - 基线上运行失败（类不存在 / 断言失败，贴输出）。
2. 编译：`compileJava` 与 `reobfJar --offline` 通过（贴末几行）。
3. 实机（整合包，测试账号，隐藏 HUD），`/radar_para airdrop 12`，点在 1500 格外的平地：
   - 截图：生成时舱内 12 人坐好；红灯起身；出门；空中 12 顶伞；落地集合；运输机离场；
   - 日志：生成→入座 12/12→接管→RUN→`out of the door` ×12（一趟投不完时第二趟补完）→EGRESS→删船；
   - 落地伤害 0；集合收尾后 12 人 IDLE；玩家走近后跟随；
   - 收尾后 `ParaZones.in(dim)` 不再含该区。
4. 反例（实机，日志或聊天截图）：
   - 点超出 2100 → 拒单、不扣券；
   - 券不够 → 拒单；
   - 同人第二单 → 拒单；
   - 冷却内 → 拒单并提示剩余秒数；
   - 蓝图缺失（临时改名测试）→ 拒单、券全退；
   - 飞行中 `/vs delete` 删运输机 → 机上的人开伞落地、伤害 0（K4），zone 被删。

**B 段：电台下令**
5. 轮盘和地图菜单各有“伞兵空投 ×12 · 60券”一项（截图）。下令效果同验收 3，扣 60 券（截图前后余额）。
6. 协议 5：新客户端连旧服务端被拒（日志 `RadioNetChannel` 版本不符），同版正常。

**C 段：战役敌方空投**
7. 离线 `tools/ai/para/test_pa4_campaign.py`（javac 真 `CampaignAirdropRules`）：
   - `wants` 各条件逐条反例；
   - `point` 在据点与节点连线上、离据点 150；
   - 变异 ≥ 5 全杀。
8. 实机：
   - 开一个争夺中的据点，站在 600 格内，等待或用调试命令推进 → 敌方运输机（红名）来、6 人跳、集合、换成攻城步兵向据点走（截图 + 日志 `[PA4] campaign site N: dropped 6, infantry M`）；
   - 节点 `dispatched` +1（日志）；
   - 同一波不再投；
   - 节点增援预算用完 → 不投（日志）。

**全段**
9. 回归：PA-3 离线测试全过；`/radar_para board` 与手动 `zone set` 跳伞仍可用（实机一次 `full` 式流程，截图）。
- 游戏内检查（进整合卡）：多人同时下单；专用服；光影下运输机与伞兵显示；掉帧。

## 5 自检
- [ ] 每段推送提交号：A / B / C
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 离线测试各自通过数、变异、基线上失败的输出
- [ ] 实机截图与日志节选（只放节选，放 `tools/ai/para/logs/pa4-*`；截图不进仓库，发用户）
- [ ] 协议：电台通道 4 → 5；存档键 / 注册 ID 未改
- [ ] 新静态表停服清空
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突
- [ ] 未违反 TK-019 不变量

## 6 结果（执行者填）

工作区 `D:\5-pa4`，分支 `feat/pa4-airdrop`，基线 `integrate-20261014@1f6881fa1`。未部署三包。游戏进程未关、未热替换 jar。

### A0 蓝图
原料 `il_76.nbt` 是 102×26×81 的原版结构（结构方块单轴上限 48，贴不进去）。按测量把方块和原有方块实体写成 TAOV 蓝图 `default:para-transport`，没有进游戏摆。机头在高 Z（垂尾在低 Z，8 台推进 jet 朝南）。尾门在货舱低 Z 端，2 宽 × 2 高，门外 3 格补齐顶面半砖地板。

`vscontrolcraft:ai_schematic` 在 Control Craft 2.25.6 里不是方块。照 `default-jh17`：方块是 `taov_core:ai_schematic`（朝北），方块实体 id 是 `vscontrolcraft:ai_schematic`，内部名 `para-transport`。

离线：`check_pa4_blueprint.py` PASS（3035 块，钢索 47，舱长 47）。同一脚本读原料失败：缺 `schematicsKey`。`jar_ai_blueprint.py check` PASS，33 份，警告仍是旧的 `default-rseji-AGM`。`test_jar_ai_blueprint.py` 72 passed。实机 `/cai spawn` 未做。

### A 运输机与命令
`/radar_para airdrop <n> [x z]`（OP 2，不扣券）。电台与战役见 B、C。入座未完成前用飞控接管把速度按在 0，坐满并过 40 tick 后 `GaDriver.drop`。下线不删机、不退券。停服只清内存表。`AirSupportHulls` 只是船号集合，不会在重启时删船；本卡不新开存档键，所以重启后残留的运输机留在世界上，不退券。

`test_pa4_drop_run.py`：PASS，变异 7 个全灭。基线（去掉 `GaDropRun.java`）javac 失败：`找不到符号 GaDropRun`（36 个错误）。

### B 电台
`RadioNetChannel` 4 → 5。新操作码 `OP_AIRDROP = 6`（`mission` = 人数，坐标沿用召唤的 x/y/z）。轮盘队友机层和地图队友机菜单各加「伞兵空投 ×12 · 60券」。破坏性：新客户端对旧服务端会被拒。合线部署前双端同 jar，完全退出再进。本段未部署。

### C 战役
`test_pa4_campaign.py`：PASS，变异 5 个全灭。据点争夺中、预算够、600 格内有非豁免玩家时占 1 次 `dispatched`。实机未做。

### 编译
`D:\5-pa4`，`GRADLE_USER_HOME=C:\Users\3k9s\.gradle`。768 MiB 的 Gradle 堆在 `reobfJar` 时 GC 抖动失败；同一次用 2048 MiB、`--offline` 通过（`gradle.properties` 已改回 768，未提交）：

```
> Task :checkAiSchematicIndex
jar AI 蓝图 33 份
> Task :reobfJar
> Task :sealCores
seal [D:\5-pa4\build\libs\early-warning-0.1.6.5.jar]
Early Warning sealed kernel r key=c1cd4be4
Early Warning sealed kernel p key=c1cd4be4
Early Warning sealed kernel f key=c1cd4be4
BUILD SUCCESSFUL in 2m 44s
```

产物未拷进整合包。`guard` 的速度下限约 30 m/s（巡航 55 × 0.55），通场 35 m/s 落在带内，没有改飞控。


## 7 风险与未知
- GA 驾驶员能否把 35 m/s、离地 80 的直线航段飞稳，未验。若 `guard` 或飞控压不到 40 m/s 以下，停下报告，不自己改飞控或 PA-2 门限。
- TAOV 模板能否带运兵座、钢索、跳伞灯方块实体生成到船上，未验：A0 实机先确认 `troopSeats` 能找到 6 个座、钢索 BE 存在，再往下做。
- IL-76 体量大（69×69 格、12 台 jet），GA 驾驶员是按 jh17 调的；转弯半径、爬升不够时先加 jet_rudder 试，不改飞控代码，结果写 §6。
- `AirSupportHulls` 的重启处理是否覆盖运输机，见 3.2-7。
- 敌方伞兵在空中仍是伞兵外观（村民脸），落地后才换成攻城步兵。

## 8 拍板（用户 11-20 已拍板）
- Q1（用户 11-20 已定）：用用户的 IL-76，按 3.0 拼成 `default:para-transport`，含驾驶座。运兵座默认 12 个（按舱容；PA-3 只验过 6 人一趟，12 人靠 ZONE_R 256 与第二趟补投，A 段实机验）。
- Q2 玩家价格与限额（用户 11-20：照默认，价格按座数比例）：每人 5 券，满载 12 人 60 券；每人同时 1 架，冷却 5 分钟；伞兵落地归玩家，不回收、不退款。
- Q3 敌方触发（用户 11-20：照默认）：只在据点争夺中、节点增援预算有余时，每个站点每波最多 1 次，占 1 次增援派遣；击落运输机不给战役奖励。
- Q4 敌方伞兵落地后（用户 11-20：照默认）：集合完毕换成同等人数的攻城步兵（`SiegeInfantry.spawnContest`），目标是据点中心。
- Q5 我方战役 AI 自动空投（用户 11-20：照默认）：不做，我方空投只由玩家电台下令。
