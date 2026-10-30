# LOG-1 0.1.4C 专用服日志四类报错

- 状态：待审
- 来源：紧急 bug（用户 10-30 交 5 份专用服日志，`build=08663662deec` = `origin/release/0.1.4C-20261028`；1 份 0.1.4 `705981b7`）。日志含玩家信息，不入库；证据由主会话摘录。
- 执行：Claude（本会话）；审查：主会话 Claude
- 准入：能推 GitHub；本机无 MC/Forge 依赖，不能 compileJava / 进游戏
- 基线：`integrate-20261014@4a0eebe6` ｜ 分支：`fix/log1-server-log-errors`（只推分支，不合整合线、不开 PR、不部署）
- 相关技术卡：已查 [运行边界](../../../工作经验/lessons/runtime-boundaries.md)、[区块](../../../工作经验/lessons/chunk-holder-scans.md)、[飞行弹坐标](../../../工作经验/lessons/projectile-shipyard.md)
- 不许碰：Registry ID、NBT、SavedData、协议（均未改）

## 1 目标
服务器日志里 VS `Collision box is too big`、`RuntimeDistCleaner/DISTXFORM`、`[industry] cannot strip` 消失或大幅减少；查明哪些不是本模组。

## 2 证据与根因（每个问题）

### 问题 1：VS `Collision box is too big! ... returning empty list`
**A 混合盒（~1650 次）**。例 `[-2.6761204625E7, 78.364, -4501.80] -> [1049.548, 105.175, 1.2290052625E7]`：这是一个船坞点 (-2.676e7, 105.175, 1.229e7) 和一个世界点 (1049.5, 78.36, -4501.8) 的包围盒。船坞点固定、非整数 y → 像**坐在 VS 载具座椅上的玩家**（座椅在船坞，玩家实体坐标就在船坞，见 `CampaignIntel.playerPos` 注释，问题 4 的 WARN 也来自这里）；世界点随浪微动 → 拿这名玩家当目标的那艘 AI 船/炮。
- 本模组把这种玩家原样交给 TAOV：`campaign/CampaignBodies.java:153-161` `nativeTargets(players=true)` 返回战役单位的 `hostile` 玩家（"只在他坐在焦点载具上时"），不管他坐标在不在船坞。TAOV 舰炮/索敌（`MixinTaovNavalTargeter`/`MixinTaovAirTargeter` HEAD 用这份名单替换 `getTargetablePlayers`）随后用玩家坐标和自身世界坐标做实体查询 → VS 拒绝。**推断**（没有堆栈，TAOV 源码不在本机）；与"每 ~100 tick、同一对象"吻合（TAOV 选靶/校验节拍）。release 分支同一行（`git show origin/release/0.1.4C-20261028`）。
- 本模组自己的守卫也有洞：`VS2ReflectionHelper.aabbMixesShipyardAndWorld`（旧 `:1977-1985`）只比较两个**角**是不是船坞；上面这个盒最小角取了船坞 X、最大角取了船坞 Z，两个角都"在船坞"，判成不混合。`getShipAABB` 因此会放行这种 VS 世界盒，`ShipAttackLog.scan`(每 10 tick)、`CampaignBodies.virtualize` 等直接拿它 `getEntities`。
- 本模组其余 `getEntities` 逐个查过：大盒走 `getEntitiesSafe/forEachVsSafeTile`（800 分片）；世界盒都是 `inflate(≤300)` 量级；船上用 `forPlayersNearShip` 遍历玩家（不查实体）。未发现第二处"一角船坞一角世界"的构造。
**B 纯世界大盒（~45 次）**，y 固定 0..300、边长 2800–3400：全仓库 `rg "AABB"` 无 y=0..300 的构造，本模组所有半径≥1400 的查询都已分片。时间上跟 TAOV 刷怪 (`Tried generate around`) 相关；TAOV 刷怪按玩家曼哈顿 1600 内数 AI（`MixinTaovAiSpawnBoost` 注释）。**判定为 TAOV 刷怪/索敌自身的查询**（推断，需堆栈确认），不改外部代码。

### 问题 2：`RuntimeDistCleaner/DISTXFORM ... invalid dist DEDICATED_SERVER`（Minecraft/PoseStack/RenderType）
- 这条 ERROR 是"有人想加载客户端类"，被调用方吞掉（没崩、没见本模组 `preload failed`）。本模组能吞且符合"成串、每次 ~3 ms、一次加载失败一条"的来源：Mixin 给目标类重算栈帧时用 ClassInfo 查类型，查不到不缓存、逐次重试。我们的**通用** mixin 目标里有 TAOV 方块实体类（`MixinAIBigCannonTargeting`、`MixinTaovNavalTargeter` 等），这些类在第一次刷出带该方块的 AI 船时才加载 → 正好接在 `Successful generation` 之后；启动那 ~25 条是通用设置阶段首次加载的 Create/CBC 目标类。**这是推断**：没有堆栈，也没有 TAOV/CBC 字节码可查。
- 本模组 138 个通用 mixin 源码里没有任何客户端类型（测试覆盖）；未能定位到一处本模组代码在服务端必然加载这三类。
- 清理了服务端会加载的类里对客户端类型的直接引用（防回归，不宣称是这批日志的根因）：
  - `bread/procedures/AntiairmissilelauncherreloadProcedure`、`Mixed_bomb_rack_reloadProcedure`：MCreator 的客户端游戏模式分支 `Minecraft.getInstance().getConnection()...` → `Player.isCreative()`（客户端玩家同语义）。另 5 个 procedure 删未用 `import Minecraft`。
  - `network/DroneStationSyncPacket.applyClient` 整段移入 `client/ClientPacketHooks.droneStationSync`。
  - `aam/RackVisualShift.applyClient` 移到新顶层类 `client/RackVisualShiftClient.apply`。
  - `munitions/big_cannon/NavalShellTrail`（只在客户端经 Gate 反射）从服务端预加载表删掉（`RadarAddonMod.preloadTickPathClasses`）。

### 问题 3：`[industry] cannot strip out-of-bounds tickets: UnableToFindFieldException`
`industry/IndustryOps.java` 旧 `:401` `findField(ServerChunkCache.class, "distanceManager")`：这个字段在 `ChunkMap` 上，不在 `ServerChunkCache`（[旧笔记](../../../工作经验/机载FCR-世界图-性能与GUI.md) §3 早已写明），任何名字都找不到 → 首次调用就永久关闭，工业维越界票从未清过。release 分支同样。

### 问题 4：本模组其余 WARN（只确认）
| WARN | 结论 |
|------|------|
| `Campaign: shipyard position of <玩家> not converted by the simulation inverse` | `CampaignIntel.java:24-31`：坐座椅的玩家在船坞，逆变换失败后用正变换/船心兜底，只警告一次。无害；它正是问题 1-A 的同一状态。 |
| `[AirborneRadar] sync found no block at` | `RequestSyncPacket.java:146-159`：客户端旧 GUI 请求已不存在的方块；每坐标每分钟限一条（10-21 已修刷屏）。无害。 |
| `Campaign unit … lost ship N while LIVE` | `CampaignBodies.java:341-350`：VS 确认船已不在（TAOV/他模组删船）→ 回虚拟层；被打后消失按击毁计。设计内行为。若同一单位反复出现再查 TAOV 池化（已有 TEARDOWN 保护）。 |
| `[TAOV] inFluid field not found` | `TaovHelmPenaltyFix.java:68-78`：当前 TAOV 版本没有该字段，走数值兜底，只记一次。无害。 |
| TAOV `How can schematic or anchorPos be null here?`、VS `Too many physics frames` | 外部，只记录。 |

## 3 修法
1. `vs2/VsEntityQueryBox`（新，纯 Java）：`mixesShipyardAndWorld` = 角不一致 **或任一水平轴跨度 ≥ 100000**（真实盒不可能）；`tooBig` 在此基础上加单边 >900。`VS2ReflectionHelper.aabbMixesShipyardAndWorld / aabbTooBigForVsGetEntities` 改为委托它 → `getShipAABB`、碰撞 mixin、`forEachVsSafeTile` 一起受益。
2. `CampaignBodies.nativeTargets`：焦点玩家只在 `CampaignIntel.inWorld(p.position())` 时交给 TAOV（直升机猎物本来就只是步行的人，不改）；坐在载具里的玩家仍经"船表"被打（同函数下一行）。
3. `IndustryOps.stripForeignTickets`：`level.getChunkSource().chunkMap.getDistanceManager()`（同 `ActivityLiveRestore`）；票表 `f_140773_`/`tickets`（同 ActivityLiveRestore），找不到时按泛型签名 `Long2ObjectMap<SortedArraySet<Ticket>>` 取第一个；`removeTicket` 用 `m_140818_`/`removeTicket`（同 `MixinDistanceManagerCensus`）。仍失败：一条 WARN 后关闭（影响仅是越界区块被别人的票留着）。**行为变化**：工业维越界、非玩家、非本模组票从此真的会被移除（原设计意图，之前从未生效）。
4. 问题 2 的清理见上。

无效/不采用：只降日志级别；在 mixin 里吞 VS 异常；按 `-Dmixin` 关闭帧计算；改 TAOV 字节码。

## 4 验收（不许删改）
- `python tools/ai/test_log1_server_log.py` 通过：真 `VsEntityQueryBox` javac 编译，日志 A/B 盒、x/z 单侧混合、近 x=0 的合法船坞盒、900 边界、800 分片全部过 VS；4 个源码变异（`==`、去 y 跨度、边界 1e8、只比角）必须失败；nativeTargets/IndustryOps/服务端客户端引用/预加载表四项契约及其变异。
- 回归：同一测试在基线 `4a0eebe6` 上失败。
- 游戏内（专用服，双端同 jar）：① 战役中坐在 VS 船座椅上被 AI 船盯住 ≥5 分钟，日志无 `Collision box is too big` 的混合盒（B 类若仍有，抓一条带堆栈的发主会话）；② 无 `[industry] cannot strip`；进工业维看越界区块不再常驻；③ 启动和 TAOV 刷船后 `DISTXFORM` 条数对比本次日志（预期 A/工业两类消失，DISTXFORM 未必变化，见第 7 段）。

## 5 自检
- [x] 已推送：见第 6 段
- [ ] 编译通过：**未做**（本机没有 MC/Forge/VS jar，临时类路径 javac 不可行）；仅 `VsEntityQueryBox` 真编译
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败
- [x] 无吞异常新增；静态字段只缓存反射
- [x] 协议 / 存档键 / 注册 ID 未改

## 6 结果
- 提交：分支 `fix/log1-server-log-errors` 上的 LOG-1 提交（基线 `4a0eebe6`）。
- 替身通过：`test_log1_server_log.py` PASS（javac 真编译 `VsEntityQueryBox`，4 个变异全部被抓；契约变异 6 个全部被抓）。
- 旧代码上失败：基线树放入新 `VsEntityQueryBox` 后跑同一测试 → 8 项 FAIL（委托、nativeTargets、IndustryOps、9 个服务端类引用客户端类型、预加载 NavalShellTrail、两处 isCreative）。
- 相关回归：引用改动文件的 95 个测试，68 过；27 个在基线 `4a0eebe6` 上同样失败（退出码/通过数一致，多为本机缺依赖或历史 git 提交）。唯一新增失败 `test_campaign_intruders`（直升机猎物那行被我加了多余的世界坐标判断，`person()` 已排除坐 VS 载具的人）已撤回，现 18/18。
- `python tools/ai/workspace.py check` 退出码 0。
- 编译：未验（本机无 MC/Forge/VS 依赖）。游戏：运行待验，未部署。

## 7 风险与未知
- 问题 1-B 与问题 2 的归因是推断。要坐实：服务端 `log4j2` 把 `org.spongepowered`（mixin）调到 DEBUG，看 DISTXFORM 前一行在给哪个类织入；VS 那条 ERROR 本身带 `java.lang.Exception` 堆栈，贴前 15 行 `at` 即可定调用者。
- 若问题 1-A 仍出现且堆栈不在 TAOV 目标链路：查 `ShipAttackLog`/`virtualize` 一类用 `worldBounds` 的调用（现在已被新守卫挡住）。
- 工业维票清理生效后，若有人在工业维放 VS 船（本就会被 `dropShips` 删）或强加载越界区块，会被清掉。

## 8 审查结论
（主会话填）
