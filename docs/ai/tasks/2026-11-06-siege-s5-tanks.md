# SIEGE-S5 守城坦克（最小版）：攻城期间生成、≤5 辆、守区块、接导演反冲击

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审——纯规则层离线已验；游戏胶水编译待验（本机 `compileJava`）、游戏内未验
- 来源：策划卡 [PL-016](../plans/PL-016-city-siege-20261106.md) 4.6 / 拆块 S5（用户 11-06 拍板）；SIEGE 会话 11-06 派单（守城坦克只在攻城期间生成；打玩家和玩家的 VS 载具；同时 ≤5；不占空军名额；接口 `{zone, count, targetSector}` 队列，30 s 未消费由 S3 丢弃）；用户 11-06 "做就行 最终是要为这个服务的"
- 执行：Claude Opus 5.5 / 高（GV 会话）；允许替代：本机 C 档（Grok 4.7）接编译修错
- 准入：推送 GitHub；**胶水层须本机 `compileJava`**（云容器无 MC 依赖，只能 javac 验纯规则层）
- 审查：SIEGE 会话（session_01AcTM7Q6ZtjE8ux86JwEXEM）/ 高；不是执行会话
- 基线：`origin/integrate-20261014@aea416fa` + `feat/siege-s3@0e020cc5`（快进）｜分支：`feat/siege-s5`
- 部署：本卡不部署
- 相关技术卡：TK-010（地面坦克：池船号复用清状态、不进窄街）、TK-014（顶层类、只加可选键、不调 live_limit 掩盖）、TK-004（玩家位置 `CampaignIntel.playerPos`）
- 不许碰：`live_limit`/`OVER_LIMIT`/`fighter_cap`/`bomber_cap` 数值；Registry ID；`CampaignUnit`/`CampaignSite` 已有键；`CampaignCitySiege`（S3 胶水，本卡只定接口）；导演规则（`SiegeDirector`）

## 1 目标与玩家可见结果
攻城开始时城里出现守备坦克（普通城 1+N、首都 2+N，≤5），各守一个敌占区块；导演下反冲击时坦克从敌占区块开向玩家刚占的区块，在区块里打玩家和玩家的车；全城同时最多 5 辆；攻城结束（攻下 / 状态清除）后守城坦克收走。`ground_ai=0`（默认）时照样有守城坦克，节点坦克仍是静态块。

## 2 已证事实（文件:行号，基线）
- 节点坦克：`CampaignGroundTanks.plan()` 按 `u.node` 分排（`:225-236`），每秒用节点战况覆盖排的目标（`:282-286`），没有"开往任意点"的接口；`ground_ai` 默认 0（`CampaignConfig:66`），关时 `tick` 把全部坦克回静态（`:172-176`）。
- T-72 的 `CampaignKind` 速度为 0（`CampaignKind:16`）→ 不是机动单位，不进 `CampaignShell.physics`（`live_limit` 计数，`:89-92`）：**不占空军名额本来就成立**。
- `CampaignFront.siegeUnit(u)` = `group ≤ -1000`（`:68`），`sideVehicle` = 非机动 + siegeUnit（`:542`）：S3 给空中单位的 `-(2000+zone)` 落在里面，于是守城坦克：不算节点存活（`CampaignRuntime:275`）、不补建（`:394`）、不受节点无敌（`CampaignCombat:307`）、不进节点缺块摆放（`CampaignBases:32`）；**但** `CampaignBases:40` 会在玩家接近时把 sideVehicle 摆成静态块 → 要排除。
- `CampaignVehicles.abandon`（节点被毁带走其载具）、`CampaignNuke:40`（核爆节点全部固定部件）按 `u.node` 不看距离 → 要排除。
- `CampaignUnit.load` 要求 `node ∈ [0,16)`（基线 `:85`）→ 守城坦克必须挂一个真节点；`route` 读档被夹到 0..2（基线 `:81`），不能借用。
- 感知：`GroundTacSense.gather` 已收步行玩家与玩家 VS 船（`:1-60`）；`tac_vehicle_1` 门（`test_ground_tac`：车里的玩家 8 m/s，首发 ≤ 20 s、命中 ≥ 30 %）。
- 区块：`SiegeSectors.zones` 的种子是吸附过的街格、在自己的区块里（S0）；`SiegeCity.cap[i].holder` 是归属；`SiegeDirector.TANK_CAP = 5`、`garrison(n, capital)`。

## 3 设计（定死）
- **纯规则（`campaign/siege/`，离线 `python tools/ai/test_siege_tanks.py`）**：
  - `SiegeTankOrder {zone, count, target, queuedAt}`：target = 反冲击区块，-1 = 开场守备。
  - `SiegeTankBoard`（S3 ↔ S5，单实例 `CampaignSiegeTanks.BOARD`，主线程，卸载清空）：`order`、`expire(now)`（30 s 未取的单丢弃并交回记日志）、`pending/take`、`town(zone, sectors, holder[], cx, cz, r, now)`（S3 每秒）、`end(zone)`、`stale(zone, now)`（结束 / 60 s 没更新 / 重启后 60 s 宽限）、`live/liveTanks/liveTotal`。
  - `SiegeTankTown`：区块、归属、种子坐标、到城心距离。
  - `SiegeTankPlan`：`CAP = TANK_CAP`；`group(zone) = -(2000+zone)`、`siegeGroup`、`zoneOf`；`groupKey(node, group, sector)`（节点坦克 = 节点号，守城坦克 = 负数、按城 × 区块唯一）；`admit`；`assign`（反冲击全去目标；守备分到敌占区块：广场优先、坦克最少、离城心最近）；`spawnSector`（敌占、种子 60 m 内无玩家，目标本身 / 相邻优先，再最近；都不行取离玩家最远的种子）；`consume(board, already, players, spawner)`（最老的单先，≤5 总数，没贴出城 / 满额就等，取了的单出队）。
  - `SiegeTankSpawner` 接口（游戏 / 离线各一个实现）。
- **游戏胶水（`campaign` 包）**：
  - `CampaignSiegeTanks`（顶层，事件订阅）：`CampaignGroundTanks.tick` 每秒先调 `tick`：过期城的守城坦克 `retire`（删车体、不留残骸、`retired=true`；车上有玩家就等）→ `BOARD.live` → `consume`；`siege(u)` = T72 且 `siegeGroup(u.group)`；`goal(u)` = 所守区块种子；`owner` = 离城心最近的未失守节点（都失守取最近的）。
  - `CampaignSiegeSpawner`（顶层）：`CampaignRuntime.newUnit(d, owner, T72, 种子)`，`group = -(2000+zone)`、`siegeSector`、`home` = 出生点；虚拟出生，玩家近了照 GV-5 建车。
  - `CampaignUnit`：可选键 `siegeSector`（-1 不写，旧档读 -1）。
  - `CampaignGroundTanks`：`owns` 对守城坦克恒真；`ground_ai=0` 时只跑守城坦克（节点坦克照旧回静态，守城排保留）；分排键 `groupKey`；负键的排目标 = `CampaignSiegeTanks.goal`（不走节点覆盖）；排 / 战术单位的区 = 城的 zone；`retire`。
  - 排除：`CampaignBases:40` 不摆静态块、`CampaignVehicles.abandon` 不随节点毁、`CampaignNuke:40` 不随节点核爆。
- **给 S3 的接口（S3 胶水照此调用，替代原定的 `CampaignCitySiege.tankOrders`）**：
  - 每秒对每个有攻城状态的城（含暂停中的）：`CampaignSiegeTanks.BOARD.town(zone, sectors, holder, cx, cz, radius, d.clock)`，`holder[i] = city.cap[i].holder`，同一 `SiegeSectors` 对象复用。
  - 导演 `TANKS` 单：`BOARD.order(new SiegeTankOrder(zone, order.count, order.target, d.clock))`；开场守备：`count = SiegeDirector.garrison(N, capital)`、`target = -1`。
  - 每秒 `for (SiegeTankOrder o : BOARD.expire(d.clock)) LOGGER.info("[Siege] tank order dropped: {}", o)`。
  - 导演输入 `liveTanks = BOARD.liveTanks(zone)`；攻下 / 清状态：`BOARD.end(zone)`。
  - 区块计数（`SiegeTally` 的敌方）照原设计数存活 `CampaignKind.T72` 单位：守城坦克自然在内。
- 明确不做：守区块时停在圈边、车头朝来路（现在停在区块种子 = 街格上，再由战术层交战）；"只走主街 / 大道 / 环路"的专门约束（用现有寻路；城内驾驶的改进在 GV-20，合线后自动生效，代码不依赖它）；步兵（S8）；HUD（S2）。

## 4 验收（不许删改）
1. 离线：`python tools/ai/test_siege_tanks.py` → `ALL PASS` 且 `mutants caught 4/4`（去掉上限 / 守城坦克按节点分排 / 出生点不避玩家 / 守备挤一块，各自被抓）。
2. 队列消费：没贴出的城的单等待、30 s 后由 `expire` 丢弃并交回；贴出后按单生成、出队；生成失败也出队不计数。
3. ≤5：随机下单、随机损失 3600 步，全城同时存活守城坦克 ≤ 5，且能到 5；满额时单等待后被丢弃。
4. 目标覆盖不影响非攻城：节点坦克（任何非 `-(2000..2015)` 的 group，含据点 `-(1000+id)`）分排键 = 节点号；守城坦克键为负、按城 × 区块唯一；`test_ground_campaign` 全过。
5. 打玩家 VS 载具：守城坦克用同一 `GroundTacUnit` + `GroundTacSense`（玩家 VS 船 → VEHICLE 目标），`test_ground_tac` 的 `tac_vehicle_1` 门过。
6. 其他战役检查不退：本卡改到的文件相关的离线测试与基线同结果（基线本身失败的照实列出）。
7. 游戏内检查项（交整合卡）：`city_siege=1`、`ground_ai=0` 进城开打 → 城里出现 1+N 辆 T-72、各在敌占区块；占下一个区块后导演反冲击，坦克开过来打人和车；同时不超过 5 辆；攻下后坦克消失；节点 T-72 仍是静态块；`live_limit` 下空中照常派机。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`2ec8fb3d4`（`feat/siege-s5`）
- [ ] 编译通过：纯规则层 javac 过；**胶水层本机 compileJava 待验**（`javac -sourcepath src/main/java` 只剩 MC / Forge 包缺失）
- [x] 相关测试全跑，各自通过数；失败照实写（第 6 段）
- [x] 回归测试在旧代码上失败（变异体 4/4）
- [x] 无吞异常；新增静态状态（`BOARD`、`SPAWNER`）在 `LevelEvent.Unload` / 停服清理（`SPAWNER.d` 用完置空）
- [x] 协议 / 存档键 / 注册 ID：`CampaignUnit` 加可选键 `siegeSector`（-1 不写，旧档读 -1）；协议、注册、已有键未改
- [ ] 与整合线冲突文件：未查（基于 integrate 头 aea416fa，S3 胶水落地时 `CampaignGroundTanks` / `CampaignRuntime` 附近可能相邻改动）
- [x] 没有违反相关技术卡的不变量（顶层类、只加可选键、玩家位置 `CampaignIntel.playerPos`、未动 `live_limit`）

## 6 结果（执行者填）
- 做了：纯规则 `SiegeTankOrder / SiegeTankTown / SiegeTankBoard / SiegeTankPlan / SiegeTankSpawner`；游戏胶水 `CampaignSiegeTanks / CampaignSiegeSpawner`；`CampaignGroundTanks`（守城坦克恒为地面 AI、`ground_ai=0` 只跑守城坦克、按城 × 区块分排、负键排目标 = 区块种子、`retire`、关 ground_ai 时守城排保留）；`CampaignUnit.siegeSector` 可选键；`CampaignBases:40` / `CampaignVehicles.abandon` / `CampaignNuke:40` 排除守城坦克。
- 离线已验（11-06）：`test_siege_tanks.py` 1295 项 ALL PASS（10 个离线城含首都：区块种子都在自己区块里 54/54；出生点都在敌占区 30/30、贴着目标 28/28、60 m 内有玩家 0；全城上限随机 3600 步最多 5、满额丢单 360 次）+ 变异体 4/4；`test_siege_rules.py` ALL PASS；`test_ground_campaign` 126/126（GV-5 的 `CampaignUnit` 可选键守门按 S5 新键放宽并点名）；`test_campaign_nuke` 30/30（守城判断放在锚点前）；`test_ground_tac --only tac_vehicle_1` 48/48（首发 1.8 s、命中 0.8）；`test_campaign_vehicles` 77、`capture` 113、`ace` 42、`ciws` 13、`nuke_mission` 81、`ga_planner` 202、`node_relocate` 5/5 变异体、`dimension` / `hull_claims` / `scars` / `villages` / `battery_layout` / `fortifications` / `ensure_backoff` / `cz3_incoming_herald` 过。
- 与基线同样失败（不是本卡造成，基线 aea416fa 上重跑结果相同）：`test_campaign_air_defence`（IndexError）、`cbc_damage` 1 项、`component_repair` 1 项、`road_runtime`（桩缺 `getDestroySpeed`，GV 分支 `05baf8358` 已修）、`shell` 1 项、`threat_hud` 1 项、`village_scars`（异常）、`fixed_array_core`（javac）、`ship_ai_player` 2 项。
- 没做：胶水层编译与游戏内验证；S3 侧调用（等 S3 胶水按第 3 段接口接入）；圈边 HOLD 朝向、只走主街的专门约束（第 3 段"明确不做"）。未部署。

- **11-06 返修（用户：攻城时看不到守城坦克）**：根因是两边没接上——S3 落地时把坦克单写进自己的 `CampaignCitySiege.tankOrders`（`CampaignSiegeTankOrder`，按城位 slot），从不调用 `SiegeTankBoard`；S5 只读看板 → 单子 30 s 后被 S3 丢掉，坦克一辆也不会出。另外看板只开 16 个编号，城位到 24（S3 `MAX_SLOTS` 64）。修：`CampaignSiegeTanks.bridge` 每秒把攻城中的城位（区块 `CampaignCitySiege.sectorsOf`、归属 `holder`、城心 / 半径）贴到看板，把 `tankOrders` 搬上看板，过期由看板丢；看板编号 64；撤守城坦克只在 `!besieged` 且过期时。日志：`[Siege] town N tanks: order xC -> spawned k / why`（等待原因每单一次：区块未切好 / 没在攻城 / 满 5 / 无节点；30 s 丢单同样带原因）。生成路径不变：先虚拟（不需要区块），玩家 800 m 内时按 GV-5 在出生点附近找能放下车体的平地建车（区块已加载、足迹为空气 / 植物、不在水里、离别的坦克 ≥ 12 m，一次最多 2 辆在建），`ground_ai=0` 不挡守城坦克。离线：`test_siege_tanks.py` 4428 项过（编号 64）；胶水层本机 `compileJava` 待验。

- **11-06 返修 2（用户实机：守城坦克刷在屋顶 / 院子里卡在房墙间，一辆竖起来炮口朝天，有的遁地）**：建车选点用的是给野外节点写的 `CampaignGroundTanks.spot`——高度图顶在居民区常是屋顶、屋顶下是房间也照收；只查 GV-3 蓝图方块的位置，TAOV 实际刷出的车体更大、可能转向；不查车底平不平、有没有实地 → 悬空翻倒、叠进台阶被物理压下去。修：守城坦克改用 `siegeSpot`（纯判定 `SiegeSpotCheck`）：种子周围 48 m 内（4 m 一圈、每圈 8 向）；车体最大半宽的正方形 + 1 格（转向无关）里每列顶块与中心同层或低一格、其下 3 格是实地（屋顶下是房间 → 拒）；中心地面在区块街面 ±4 内；车体方框（地面上起 蓝图高 + 1）只能是空气 / 植物 / 旧残骸、无水；都不满足就等重试（不往墙里建）。每辆建车记一行：`[Siege] S5 T-72 N hull at x,z ground y Y (street S, d m from its spot, k cells checked): open street`；找不到时记各原因计数。离线：`test_siege_tanks.py` 4438 项 + 变异体 5/5（新增"屋顶算地面"）；胶水层本机 compileJava 待验，游戏内待验。

- **11-06 返修 3（集成实机：重进世界后守城坦克刷在玩家出生点旁的海滩，5 辆沿岸一排、一辆在水上，离被围城很远）**：没有日志，按代码查到三处能把守城坦克带出城的路：①虚拟行军用 `p.zone = 城位 slot` 当战役路网区号（`CampaignRoads.ZONES` 只有 4，城位 i 属区 i % 4），会套到别区路网沿路排成纵队；②重载后看板清空、区块要重新切，这段时间守城排没目标却照样行军 / 实体化；③实体车体位置每 4 tick 抄回 `u.pos`（TAOV 池复用的 ship id 会把位置带走），节点换址也按位移平移了它。修：守城排路网区号改 `CampaignCitySiege.zoneOf(slot)`；城未贴到看板（`held`）时不行军、不实体化、不建车；每秒 `anchor`：守城坦克不在城内（不在任何区块且离城心超过半径 + 16 m，实体车体 + 96 m，`SiegeSpotCheck.inTown`）→ 删车体（有玩家在车上则等）、回自己区块种子、虚拟，家点在城外也改回种子；`siegeSpot` 只收城内区块的格（`SiegeSpotCheck.place`：离战役节点中心 ≥ 48 m、离世界出生点 ≥ 48 m、离玩家 ≥ 12 m），先围自己区块种子找、再围所站位置（在城内时），街面高度取该格所在区块的 level；节点换址不再平移守城坦克。日志：`[Siege] S5 town N defender T-72 C was out of town at x,z (d m from the centre, ...): back on sector s seed`。离线：`test_siege_tanks.py` + 变异体（新增"城外格放行""不回锚"）；胶水层本机 compileJava 待验，游戏内待验。

## 7 风险与未知
- 胶水层没在本环境编译（缺 MC 依赖）；`javac -sourcepath` 只剩 MC / Forge 符号缺失，项目内符号都能解析。
- 守城坦克挂在最近的未失守节点上（存档要求）：别的按 `u.node` 遍历、但不看 `group` 的节点逻辑（如节点被打时 `CampaignBases:61` 让节点单位都敌视该玩家）会把它们算进去；已查的会造成错误的三处已排除。
- 区块种子是街格但可能就在玩家脚边：60 m 内有玩家的种子不作出生点；全城都有玩家时取最远的，可能离玩家较近。
- 守城排和节点排共用 `maxLive`（8 辆实体坦克）：城附近若有节点排实体化，守城坦克可能排队。
- 城内驾驶：基线导航（GV-18），GV-20 的城镇 / 隧道 / 步战车改进合线后才有。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
