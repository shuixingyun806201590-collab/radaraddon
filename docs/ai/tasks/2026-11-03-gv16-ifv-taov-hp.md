# GV-16 步战车走 TAOV 池船、伪装方块空框、T-72 挨一发就躲着不动

> 给执行者：这张卡就是你的提示词。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：离线已验、编译通过（我改的文件）、游戏内待验
- 来源：用户 11-03 实机（截图 + `latest.log` / `debug.log`）："装甲车上来就有很多问题啊 他根本没TAOV的方块所以走不了TAOV的ai 其次他一直不动"；"虽然说能算正常打但是很蛆 卡在一个地方不动"
- 执行：Claude（GV-15 会话，11-03）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac）
- 审查：主会话 Claude / 高
- 基线：`feat/gv8-turret-assemble@596e15a5`｜分支：只推 `feat/gv8-turret-assemble`
- 部署：本卡不部署（用户常驻要求）
- 相关技术卡：[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)（池船 T72、质量线）；经验 [copycat-shapes](../../../工作经验/lessons/copycat-shapes.md)、[ground-reuse](../../../工作经验/lessons/ground-reuse.md)
- 不许碰：Registry ID、存档 NBT 键、`VSCompat.getShipMass` / `VsPhysics.mass`（全模组共用，100 t 默认值另立卡）、TAOV 生成池其他行

## 1 目标与玩家可见结果
1. 两种步战车（履带 `ifv`、轮式 `ifv_wheeled`）和 T-72 一样是 TAOV 池船：带 `ai_schematic` + `ai_manager`，TAOV 管血条 / 残骸 / 回收，由 TAOV API 在空中刷出落地。
2. 轮式车伪装方块显示材质（不是空 X 框）。
3. T-72 挨一发 AP 炮塔命中掉 TAOV 血条 30%（不是直接 0% 进"重伤，隐蔽待机"永远不动）。
4. 下次实机再"不动 / 不开火"，日志一行就能看出原因。

## 2 已证事实
- 空框：Create `CopycatBlockEntity.read` 在服务端按 `Item` 校验 `Material`，没写 `Item` 就重置成底座（GV-15 第一版只写 Material）。
- 日志 11-03 17:40:10：`ai-combat-mass ship=7 fraction=0.300 removed=30000.0`——14 t 的 T-72 一发扣 30 t。`AiCombatMass.applyFraction` 在没报 TAOV 血条总量（`HP_SPAN`）时按传入质量算，`onPercent` 传的是 `VsPhysics.mass` = VS 2.3 下的 100 t 默认值（同 `GroundTaovTurret.inertiaMass` 注释）。乘员血量 = (等效质量/满血 − 0.75)/0.25 → 0%；`GroundPlanner` 低于 `reengageHp` 0.3 就"重伤，隐蔽待机"到底。同一时期 TAOV 没按这笔账击沉 7 号（`MixinAIManagerCombatMass` 那条链这次没生效，原因未查清）。
- 轮式车 53 号走旧的放方块路径（没 TAOV 方块，"血 100%（质量未知）"），巡逻和 goto 都 3 分钟没动；日志没有驾驶层信息，根因未证。
- TAOV `AIPool.spawn` 把船质心 teleport 到给的点；`AIManagerBlockEntity.onSpawnInternal` 取当时 VS 质量当满血；生成池权重 0 在 `selectVehicleFromPool` 里按 1 算（T-72 一样有，TAOV 舰队任务按强度可能抽到）。

## 3 做法（已定）
- `tools/ai/copycat_shapes.py`：方块实体带同材质 `Item`。`ifv_blueprint.py`：两车在车体层加 `ai_schematic`（存 `default:IFV` / `default:IFVW`）+ `ai_manager`（设定抄 T-72）；`gen` 导出 `ai_schematics/default-IFV(W).nbt`、登记 `index.txt` 与生成池（权重 0）；`check` 加 `taov:*` 行。
- `GroundTaovSpawn.keyFor`：t72 / ifv / ifv_wheeled → TAOV 键；`GroundTankSpawner` 按键走 TAOV。`GroundTankBuild.taovTick`：刷点高度 = 蓝图 `gv.comAll` 质心高 + 0.6 m（T-72 仍 1.5）；rcws 蓝图第 2 步找重型武器站（`GroundRcwsGun.find`）后完成，满血质量重设一次。
- 血量：建成时清本船号旧账（TAOV 复用船号）并按满血质量报血条总量；`GroundTacCrew` 每拍补报（没报过时）。不改 `VsPhysics.mass`。
- 诊断：`GroundPlanner` 记开火闸原因（`GroundMemory.fireGate`）；`GroundTacTest` "held … without a shot" 行加开火闸、15 s 移动距离、导航事件；新增 `[GV-16] routed … without moving` 行（导航在跟路线但 15 s 没出 2 m：战术原因、导航目标 / 事件、驾驶员状态与模型）。

## 4 验收（审查者逐条核对，不许删改）
- [x] `ifv_blueprint.py check`、`jar_ai_blueprint.py check` 全过（含 `taov:IFV:*`、`taov:IFVW:*`、`ifvw:copycat-nbt`）
- [x] 改动的 Java 文件 javac 无新错误；地面各离线套件全过
- [ ] 实机：`/radar_gv3 spawn ifv`、`spawn ifv wheeled` 日志出现 `TAOV hull (default:IFV…)`，车身伪装方块有材质，落地能开
- [ ] 实机：T-72 挨一发 AP 炮塔命中后状态行"血"约 70%，不进"重伤，隐蔽待机"
- [ ] 实机：若仍不动，交回含 `[GV-16] routed` / `开火闸` 的日志

## 5 结果
- 离线（`feat/gv8-turret-assemble@70f17db6` 起三笔）：`test_ground_blueprint` 114 项 + 变异 28/28；`test_ground_ai` 288；`test_ground_tac` 774；`test_ground_campaign` 126；`test_ground_chain` 238；`test_ground_nav` 60/60（第一次 p50 耗时门 1.024 ms 超 1 ms，寻路未改，重跑过）；`test_ground_gunnery` 95/96，唯一失败 `static:tel-untouched` 是整合分支后加的 Norden 文件、10b 轮已有、与本卡无关。javac：改动文件无新错误。运行待验，未部署。
- 未解决：`MixinAIManagerCombatMass` 为何没给地面池船报血条（TAOV 侧没按扣账击沉）；`VsPhysics.mass` 100 t 默认值影响全模组（另立卡）；轮式车"不动"根因待新日志；T-72"进射击位 6 m"等 25 s 不到位待新日志。

## 6 GV-16c 城镇里所有车都不动（用户 11-03 第二轮日志）
- 证据：`851aabb2-latest.log` 20:24–20:28，测试车都刷在战役测试城镇（801, −872，`城镇建成：187418 格`）里。T-72 两辆相距 38 m，每 15 s 一行"导航 5（失败）… 开火闸 看不见 | 15 s 内移动 0–4 m，导航事件 no path"；轮式车巡逻、goto 都没动。
- 根因：城镇电车（integrate `CityPlanner.tramAlong`）在两条轨道上方 7 格各挂一条顺街锁链，每 12 格还有一条离地 8 格、横跨整条街的锁链。锁链挡运动，算进 `MOTION_BLOCKING(_NO_LEAVES)` 高度图。寻路地形 `GroundTerrainLevel` 和视线 `GroundTacSight.ground` 都拿高度图顶当地面，街道就成了一道道 7–8 m 的墙：起点 6 格内没有够宽的格子 → NO_PATH，视线也被"墙"挡住。
- 修法：纯规则 `nav/GroundColumnFloor.depth`：顶上是 ≤2 层细东西（锁链 / 铁栏杆 / 灯笼 / 半砖，栅栏、墙、门、整块不算）、下面 ≥3 格无碰撞净空、再下面有地面时，取下面的地面；整块桥面、矮顶、半砖路面不变。游戏侧 `GroundColumnRead` 读列（普通列只多读 0 次，半砖路面 2 次），地形、视线、战役刷车点共用。
- 诊断：`GroundNavSearch.startBlocked/startClear8`；导航事件写明 `no path: no room at start (widest x m, needs y m within 6 m)` 或 `nothing nearer the goal reachable`；`GroundTacTest` 每种新原因打一行 `[GV-16] … no path … at (x, y, z)`。
- 测试：`test_ground_nav` 加 11 个 `column floor` 单元（接触线、横线、两层、水上、半砖路、矮顶、整块桥面、灯笼杆、三层太厚、扫不到地面、净空刚好）。
- 未验：实机城镇里能不能开起来（街上还有路灯杆、电车站等真障碍，9 格车行道对 5 格宽 T-72 的净空要求 3.75 m 够不够，要看新日志里的 `widest`）。
- 其他环境（用户："还需要进一步考虑其他环境"）：对照 integrate 的城镇 / 道路生成器逐类查。道路装饰全在车道外；雨棚只在人行道、吊车缆绳在港区；城镇街道上方只有电车线。另修一处通用问题：车自己的地面高度（眼高 / 炮高 / 乘员打烟高度）原来直接取视线高度图（含树叶），车停在树冠下、桥下、隧道里会站到树顶 / 桥面 / 山顶上；改为 `GroundLos.ownGround`：读数高于车身中心就用车身 y − 1（`GroundPlanner` / `GroundTactician` / `GroundTacCrew`）。
- 道路隧道（用户："隧道那个也一起做了吧"）：`campaign/road/RoadDeck`（按区块存中心线采样的路面高度，纯类）；`CampaignRoadBuilder.mark` 标路格时登记、`reset` 清（这两处与 integrate 逐字相同，隧道在 integrate 上也是普通 GROUND 段，`line.y` = 路面上方第一格）；`CampaignRoadQuery.deckY`；`GroundTerrainLevel.classify` 对 ROAD 格：顶比路面高出车身且路面上方 3 格无碰撞 → 用路面（`GroundColumnFloor.roadSurface`），BRIDGE 格不动。单元：`road-*` 6 例、`deck-*` 5 例（`ColumnFloorCheck`，`test_ground_nav` 编进 RoadDeck）；`road_checks.py` 435 项 / 变异 21/21 过。视线仍按高度图：隧道里沿洞看过去会被山挡（粗检），车自身高度已由 `ownGround` 处理。
- 仍不做：堡垒废墟城门过梁（整块，仍是障碍）；地面上的静止 VS 船 / 残骸不在地形图里（只有测试车之间互相避让）。
- GV-16c 离线结果（`7adbde81`）：`test_ground_nav` 83/83（含 22 个 column / road / deck 单元）、`test_ground_tac` 774、`test_ground_campaign` 126、`test_ground_chain` 238、`road_checks` 435 / 变异 21/21；javac 改动文件无新错误。运行待验，未部署。
- 堡垒废墟（integrate `CityFort`）：城门门洞 3 格宽，车 5 / 7 格宽，过梁不是瓶颈（已提建议任务：加宽门洞）。三个缺口也进不去：墙外壕沟底比地面低 2 格、缺口墙顶比壕沟底高 2 格，V 形缺口底宽 3–5 格、两侧约 42°。要进得做"破口坡道"（≥ 9 宽、每格高差 ≤ 1、填平壕沟），代码只在 integrate 上；用户 11-03 选"先不做"。

## 7 GV-16d T-72 负重轮下移 6 px（用户 11-03："你能直接修改坦克的蓝图吗 也就是把坦克的履带的负重轮向下移6px"）
- 做法：负重轮相对履带格的高度就是液气悬挂升程（`TrackPose.roadArmPosY = −hydro×16`）。履带格每 tick 按"顶面红石 × 行程比例 `TrackHydroGain`"重算目标（`TrackHydro.target`），正比例没信号回 0，所以出厂常态升高用反向比例：重型最大 8 px，`TrackHydroGain = −0.75` → 没红石时升 6 px。`tools/ai/t72_hydro.py set --px 6` 改随包 `ai_schematics/default-T72.nbt` 的 14 块 `track_heavy`：Gain −0.75、Target = Now = 0.375（刷出来就在位）；其余数据逐项比对未变。顶面接红石反而会落下。
- 车体随之抬高 0.375 m：`GroundTankBuild.TAOV_LIFT` 1.5 → 1.9。
- 检查：`test_ground_blueprint` 加 `taov:t72-hydro-6px`；`jar_ai_blueprint check` 过。
- 没跟着改：战术规则里 T-72 炮高 `gunHeight` 2.0 m（实际高了约 0.4 m，AI 判炮线时偏保守）、`GroundModel.T72` 车高 2.69 m（台架按 0 升程辨识）、地形净空 3 格（车高约 3.07 m，3 格高的悬空物下会差 7 cm）；履带步战车、本地回退蓝图 `ground_blueprints/t72.nbt` 未改。

