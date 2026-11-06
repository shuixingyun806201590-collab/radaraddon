# PERF-PHYS 战役舰 xgetl 实体化后 PhysTPS 掉到 1～20

- 状态：待审（代码【未编译】，运行待验）
- 来源：紧急 bug（用户 11-06：default:xgetl 实体化后物理帧 1～20，删船即恢复；主线程不卡）
- 执行：Claude Opus 5.5（本会话，云容器，不能 compileJava / 进游戏）
- 准入：推送 GitHub；离线 python + javac
- 审查：整合会话（session_01SwoeVDMmcxhb1tnsJRg9fP）指定；不是本会话
- 基线：integrate-20261014@dd2885e1 ｜分支：feat/perf-ship-phys
- 部署：本卡不部署；合并整合线后按既定流程 `reobfJar --offline` 部署
- 相关技术卡：已查 tech/INDEX，无物理/池子相关 TK；经验：[VS 碰撞预算](../../../工作经验/lessons/vs-collision-budget.md)、[车轮](../../../工作经验/lessons/vs-wheels.md)
- 不许碰：蓝图 nbt（改蓝图只写方案，用户定）、Registry ID、存档键、协议

## 1 目标与玩家可见结果
xgetl 不再每隔几分钟被 TAOV 以 OUT_OF_RANGE 收回再重刷；池子里不再堆积整艘 7753 块的船体；下次掉帧时报告/日志直接写出船号和蓝图名。

## 2 已证事实（文件:行号，均为基线 dd2885e1）
1. **OUT_OF_RANGE 为何没被挡住【源码可证，运行待验】**：`AiFarKeep.levelOf` 只用 `be.getClass().getMethod("getLevel")`（基线 AiFarKeep.java:377-383）。Forge 1.20.1 运行时 Minecraft 是 SRG 名（`BlockEntity.getLevel` = `m_58904_`），反射字符串不被 reobf 改写；本仓库 `WsoLuaInstall.invokeLevel` 就是先试 `getLevel` 再试 `m_58904_`。于是生产 jar 里 `levelOf` 恒为 null → `keepFromManager` 中 `campaign=false`（AiFarKeep.java:140）→ 只剩 `owned()`：舰船没有我们的 Tac/Ga/Heli 驾驶员调 `touch(ours=true)`，`CLAIMED` 里没有它 → 返回 false → TAOV 保持 expireDistance 550，1800 格外刷出后被 OUT_OF_RANGE 收回（调用链 `TaovAIBase.discard:38 < AIManagerBlockEntity.discardOnCondition:220`）。战役飞机碰巧靠驾驶员的 `touch` 幸免，所以只有舰船稳定复现。同一错误还让 `AcePilot.note`/`AiContraptions.ensure` 在生产 jar 里拿到 null 级别（本卡修复后它们开始真正执行，属恢复设计行为，需实机留意）。
2. **收回—重刷循环【源码可证】**：`blocksPoolDiscard` 对非扫荡调用者返回 false（不拦），单位回虚拟，`spawnRetryAt = clock + min(2400, 100<<min(5,fails))`（CampaignBodies.java:97），之后再刷 → 1 小时 5 个船号；每次 TAOV 刷船 0.4～1.5 s（用户摘要）。
3. **池中残留整船【源码 + 用户证据】**：TAOV 回池保留整艘船体（`TaovAiBridge.purge` 注释：战损船体回池后下一局会原船传送；`TaovAiBridge.pooled` 注释：池船仍带旧蓝图脑块），回池后 VS watched ships 仍有 159。5 个不同船号 → TAOV 没有复用旧 xgetl 船体，每轮多留一艘。
4. **蓝图实测（离线解析 default-xgetl.nbt，只读）**：7753 块，外接 11×25×115；外露面 6674、外露方块 4431，其中 copycat 约 1477（slab 747、stairs 297、layer 152、byte 125…），朝下外露面 1393（copycat 396）。6 个 `trackwork:med_simple_wheel` 全在龙骨最底层 y=-8。`taov_core:adventure_floater` 1234。
5. **HUD 的 voxels 4415** 是 `getLoadedVoxelChunks`（全世界已加载体素区块数，VS2ReflectionHelper.java:429），不是这艘船的方块数，不能用来归因。
6. VS 碰撞预算：本整合包 `lodDetail=65536`（=`maxVoxelShapeCollisionPoints`），大实心船接触时求解成本明显增加（经验 vs-collision-budget）。
7. Trackwork 1.2.3 + VS 2.3：VS 2.3 没有物理线程射线 API，Trackwork 地面射线在主线程 20 Hz（经验 vs-wheels，javap 证据）。"每物理步射线"在本整合包版本**不成立**。

## 3 设计（已实现）
- `ai/SrgInvoke`（新，纯 Java）：按名依次试无参方法（开发名→SRG 名）。
- `AiFarKeep.levelOf`：`instanceof BlockEntity` 直接调用（编译后 reobf 正确映射），否则 `SrgInvoke.first(be,"getLevel","m_58904_")`。`keepFromManager` 记录判决（campaign/owned/not_ours/no_level/error:X）→ `lastKeep(id)`；主世界卸载时清空。
- `AiFarKeep.keepCampaign`：直接对船上 AIManager 设 expire 8000 / lifetime -1 / 清 noPlayerCounts（复用 `bumpManagers`），不依赖 hasPlayersAround 钩子。调用：`CampaignBodies.bind` 变 LIVE 后立即一次；`CampaignRuntime` 每个 live 单位（含静态壳）每 20 tick 一次（`keepFromTaov`）。只对战役成员，SP-1 不变。
- 池残留：`campaign/CampaignPoolPurge`（新，纯规则）。`blocksPoolDiscard` 放行回池后、`lose(…,pooled=true)` 时，若 `hullBlocks ≥ 2000` 入 `PURGE` 队列；`schedule` 在 `reclaimHulls` 之后 `purgePooled`：≥20 tick 后、TAOV 仍列为空闲、无战役单位持有、无玩家在船上 → `TaovAiBridge.purge`（unMarkAI + 移出 persistent/available + 删 VS 船，台架清场既有路径），包 `TEARDOWN`。TAOV 已转给自家 AI（不在空闲表）→ 放弃（SP-1）。1200 tick 未满足即丢弃。停服清空队列（`CampaignAiPilots.stopped`）。
- 回池日志行加 `farKeep <判决>; <N> blocks`，实机一眼能看出钩子是否生效。
- 轻量采样归因：`PhysicsHistoryLog.onPipelineSample(m, server)`；事件（PhysTPS<45 或骤降≥8，冷却 90 s）时 `PhysLowTpsSuspects.collect` 只读扫船（id、战役蓝图名或 slug、VS 质量、船坞 AABB 体积、近 5 s 施力次数、static、是否在 TAOV 池、Y、最近玩家距离），`PhysSuspectRank.pick` 选 ≤5：先列池中重船（≥1000 t），再按质量取 3（动态优先），再按施力取 2。写进事件 suspects（报告/GUI 已有字段，score=质量 t）、hotShip=首位，并打一行 `[vsphys] PhysTPS … suspects #id 蓝图 m…t box… POOL y… d…` 到服务端日志。`ShipForceLedger.totals()` 只读不清零。
- 存档/网络：未改键、未改协议（SuspectBrief 字段与长度不变）。
- 明确不做：不改 nbt；不 pin/discard 炮弹；不改 VS 碰撞 LOD；不删 TAOV 野生 AI。

## 4 验收（不许删改）
- `python3 tools/ai/test_perf_ship_phys.py` → ALL PASS；8 个变异全被抓；在基线代码上运行失败（见第 6 段）。
- 正例：飞机/野生 AI 判定逻辑不变（`owned()` 未动；SP-1 扫荡保留断言）；反例：SRG 名对象能取到 level。
- 游戏内（交整合卡）：① 战役 xgetl 刷出后 10 分钟内无 `TAOV pooled hull`；若仍有，日志行 `farKeep` 应不是 `no_level`；② 若出现回池，约 1 s 后有 `taken out of TAOV's pool and deleted: done`，`/vs` watched ships 不再增长；③ 人为制造低 PhysTPS 时 latest.log 有 `[vsphys] PhysTPS … suspects` 且导出报告事件下列出船号；④ 物理帧对比：修前 1～20，修后记录实测值。

## 5 自检
- [x] 已推送：feat/perf-ship-phys（提交号见整合消息）
- [ ] 编译通过：**未编译**（容器无 MC 类路径）。整合时 `compileJava` 必须过
- [x] 相关测试：见第 6 段
- [x] 回归测试在旧代码上失败：见第 6 段
- [x] 无吞异常新增（keepFromManager 原有 catch 现在记录 error:X）；新增静态状态：PURGE 停服清，KEEP_NOTE 主世界卸载清，lastForces 仅差分
- [x] 协议 / 存档键 / 注册 ID：未改

## 6 结果
- 编译：**未编译**（容器无 MC 类路径）。运行：**未验**。未部署。
- 离线：`test_perf_ship_phys.py` 38 项 PASS，8 个变异全抓；javac 只编了纯类（SrgInvoke/CampaignPoolPurge/PhysSuspectRow/PhysSuspectRank），其余接线为源码断言。
- 旧代码：基线 dd2885e1 + 新纯类运行本测试 → exit 1（`AiFarKeep.levelOf calls BlockEntity.getLevel directly` 等 4 项 FAIL 后在缺失的 keepCampaign 处中止）。
- 相关回归（引用改动文件的 44 个测试）：除下列外均通过。`test_campaign_hull_claims` 因 `lose()` 精确串断言失败一次，已改写法恢复通过。与基线相同的既有失败（非本卡）：`test_campaign_pool_guard`（击杀不重复删船断言）、`test_campaign_air_defence`（IndexError）、`test_campaign_threat_hud`（发射架朝向）；环境原因：`test_ai_legacy_restore`、`test_r6_wingman`（浅克隆缺历史提交）、`test_campaign_fortifications`（缺 gson）。
- `workspace.py check` PASS（交接为腾预算把"扫射FX"原文移入 2026-11-02 归档）。

## 7 物理线程成本排序（有依据的评估；【证】=源码/数据可证，【推】=推断未证）
1. **池中残留 + 收回重刷循环**【证：机制与船号；推：残留船体是否仍参与求解】。每轮多一艘 7753 块、约 9165 t 的 VS 船；若 TAOV 池位不设 static 且埋在已加载地形里，6674 个外露面全部与地形接触，在 65536 碰撞点预算下单对接触就可能把物理帧打到个位数。用户"删船立即恢复"更像删掉的是当时在求解的那艘（活船或某艘残留），尚不能区分。本卡已修根因（levelOf）并清理残留。
2. **活船本体的大面积接触**【推】。11×115 的平底，1393 个朝下外露面；在浅水/靠岸/搁浅时与海床整面接触，且 6 个轮子在龙骨最底层先触地。碰撞点数与接触面积成正比，copycat 非整块形状只会更多（见 4）。
3. **刷船瞬间**【证：0.4～1.5 s 是 TAOV 主线程耗时】。物理线程侧：新船体素形状构建、质量/惯量重算、与地形首次接触穿透修正——每 2～4 分钟一次尖峰；循环修掉后自然消失。
4. **Copycat 非整块碰撞形状**【推】。VS 按方块状态取碰撞形状；1477 个外露 copycat（半砖/楼梯/层/字节）产生多盒形状，接触时碰撞点多于整块；但 copycat 的真实外形在 BE 里，VS 只看状态，实际是整块还是空/底座形状未核实（无 VS/Copycats jar 可 javap）。
5. **Trackwork med_simple_wheel**【证：本版无物理线程射线；推：simple wheel 是否为独立刚体】。射线在主线程 20 Hz；物理线程只施力，6 个轮子成本可忽略。若 simple wheel 实为独立 VS 体+约束（物理履带才是），则为 6 个小刚体+约束，次要。
6. 部署器 24、机械臂 5、轴承 3、CBC 机炮 6、cannon_mount：主线程逻辑，不在物理线程【证：无物理线程钩子】。

## 8 方案表
| 方案 | 状态 | 预期收益 |
|---|---|---|
| levelOf 用 BlockEntity 直接调用 + SRG 回退 | **已做（有效性运行待验）** | 消除 OUT_OF_RANGE 循环：不再每轮新建 7753 块船 |
| 战役单位每秒直接 bump TAOV AIManager（keepCampaign） | **已做** | 钩子再失效也挡住收回 |
| 回池的大战役船体 purge（TaovAiBridge.purge） | **已做** | 池中不再堆积整船 |
| 轻量采样记录嫌疑船 | **已做** | 下次直接定位船号/蓝图 |
| 蓝图：去掉 6 个 trackwork 轮（纯海船用不到） | 方案，用户定 | 小；去掉搁浅时最先触地的点和 6 次/步施力 |
| 蓝图：外壳 copycat 换整块（约 1477 个外露） | 方案，用户定 | 中（推）：接触时碰撞形状从多盒变单盒；同时少 1584 个 BE，存档与刷船更快 |
| 蓝图：底部平底改 V 形 / 减少朝下外露面 | 方案，用户定 | 中（推）：搁浅接触面变小 |
| 降低 VS lodDetail 预算 | **无效/禁止** | 会复现大船互卡（经验 vs-collision-budget） |
| QoS FROZEN 拦推力、周期清速度 | **无效/禁止** | VS 物理规则禁止 |
| 拦下所有 TAOV 回池 | **无效** | 10-19 b0ee944a 拦截导致池船占满活槽（441ff95a） |
| 物理线程 per-island 归因 | 未证实可用 | 需重诊断模式，报告里 islandMs=0 |

## 9 风险与未知
- 未核实 TAOV 池位：是否 setStatic、是否在已加载区块。下次日志里 `suspects` 的 `POOL static y…` 字段即可回答。
- `ArenaAiTargeting:123`、`AiGasBlind:66`、`TurtleLaunchGuard` 也用裸 `getMethod("getLevel")`，同类问题，本卡未改（不同模块，留给 owner）。
- purge 删除的是 TAOV 池槽：池空时 `ensurePoolSlot` 会 join 空白船，代价是一次小船创建。
- `AcePilot.note` / `AiContraptions.ensure` 现在真正拿到 level 并执行，FV-80 王牌/舵面逻辑开始在生产包生效，需实机看一眼。

## 10 第二轮（11-06，整合会话转来全线程 spark 1qpTvjkqvd 与用户新 bug）
### 10.1 修正结论：物理线程在等主线程
- spark：物理线程约 90% 在 park（runBlocking 等服务端 tick），Krunch 体素增删拷贝约 1.5%，ControlCraft/TAOV 施力 <2%。主线程 9 TPS：41% 在新区块升 FULL 的 `postProcessGeneration → FlowingFluid`（新海洋区块），getChunkBlocking 6.4%，DistanceManager 13%；已加载约 2.36 万区块、1 名玩家。**第 7 段的碰撞/轮子/copycat 降为次要**，原排序保留作参考。
- 与第 2 段根因同一处：`AiPilotTickets.skip` 只有在 `AiFarKeep.holdsChunksFor(id)` 为真时才让 TAOV 的 `AiBoundFakePlayer` 不按视距加载区块；它要求 `OURS` 新鲜（CLAIM_TICKS 200）且持有跟随票。基线里 OURS 只由 `keepFromManager`（levelOf 为 null → 从不登记战役舰）和 `touch`（舰船无人调用）写入；`CampaignBodies.update` 只 `pulse`（只写 TICKETS）。所以 xgetl 的假玩家一直按视距加载、沿海面一路生成新区块。【源码可证；spark 吻合】
- keepFromManager 返回 false 不是被吞的异常，是 `levelOf` 内部 catch 后返回 null（见第 2 段）。
- **确认：修复后战役舰（含被 ShipPilot 接管的）`holdsChunksFor` 为真**：`CampaignRuntime` 每 20 tick `keepFromTaov → keepCampaign → noteOurs` 刷新 OURS（与谁驾驶无关），`update` 每 5 tick 无条件 `pulse` 维持 TICKETS（ShipPilot 在 `CampaignAiPilots.tick` 内，不影响 pulse）。静态壳不挂票，仍不满足——壳是静态传送体，按设计不需要区块。离线契约测试把真实 `holdsChunksFor` 方法体移植进 javac 探针，按 20 tick 心跳 / 5 tick pulse 时序逐 tick 验证，2 个变异。【未编译，运行待验：看 /radar_chunks 或 spark 中 AiBoundFakePlayer 的票是否消失】
- `holdsChunksFor` 未改（test_perf3_pilot_tickets 逐字守着它）。`keepFromManager` 的 catch 现在每 60 s 至多一行 WARN（带异常）。
- 测试维护：`test_ai_terrain_tickets` 把真实 AiFarKeep 编进桩，补了桩 `BlockEntity`、`Level.OVERWORLD`、`Log.warn` 与真实 `SrgInvoke`，断言未改；`CampaignRuntime` 的心跳改成单独一行，保住 test_campaign_shell 的逐字断言。
- 主线程 `ShipDepthBook` 海床探测已由整合 9fd7c7d9 限 3 ms/tick，本卡不重复改。

### 10.2 MS-ID：导弹舰死后下一个 AI 被当成导弹船
- 根因【源码可证】：`DsMissileShipAirframe.scan` 依次信 `DsPolicyStore.hostName/hostSlug`（按船号记、可存档）、VS slug、船坞 schematic BE，命中还回写 `rememberSchematic(id,"default","xgetl")`；TAOV 池复用船号造别的蓝图（184 xgetl→swallow_t，214 战斗机→xgetl），slug 与按号记忆都描述的是前任。非战役回池分支不清 DsPolicyStore；`AiMissileShipMem`/学习租约 200 tick 后才清；Airframe HIT/AT 缓存 40 tick。
- 修复：纯规则 `deadlystrike/DsMissileShipIdentity.decide(战役 u.blueprint, 当前 AI_INFO name, 船坞 schematic)`——前两者有其一就只看它，都没有才扫船坞 BE；不再看 slug 与 DsPolicyStore 旧名；命中仍记当前名供其他模块用。`ai/MissileShipReset.pooled`：`DsPolicyStore.forgetHost`、`DsMissileShipAirframe.forget`（HIT/AT）、`AiMissileShip.forget`（移除记忆并 `DsLearnPilot.retire`），由 `MixinAIPoolArenaKeep` 的 discard RETURN 钩子对**每个**真正回池的船号调用（被 HEAD 拦下的不会到这里），失败抛 IllegalStateException（与 GV-12 同例）。
- 未改：`DsPolicyStore.rememberHost` 仍会从 slug 推名（只是不再用于导弹船判定）；DsRtbRefresh/DsNoxesSpar 对 hostName 的其他用途未动。
- 验收（不许删改）：`test_perf_ship_phys.py` 中 msid/hold 各项与 4 个新变异；游戏内：xgetl 被击毁或回池后，下一个造在同船号上的非 xgetl AI 不发垂发导弹。

### 10.3 第二轮结果
- 编译：**未编译**；运行：**未验**；未部署。
- `test_perf_ship_phys.py` 55 项 PASS（含 msid 7 项、真实 holdsChunksFor 探针、共 14 个变异全抓）。
- 回归：perf3_pilot_tickets 13/0、campaign_shell 62/0、hull_claims、ship_ai 155/0、campaign_ace 42/0、ai_friendly_fire 10/0 通过；`test_ai_terrain_tickets` 21/1（唯一失败需历史提交 d80e5dcd，浅克隆缺失）；`test_taov_campaign_separation` 16/1 与基线相同（touch 写法早于本卡）；ds_learning/acm_r2_fire_gate 写死 Windows JDK 路径，未运行。
