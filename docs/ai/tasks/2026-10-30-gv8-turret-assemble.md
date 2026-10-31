# GV-8 AI 坦克炮塔装不上（刷出来不到一秒就被删）：找根因、日志写清原因、装不上就熔断

> 给执行者：这张卡就是你的提示词。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审 / 运行待验（第 6 段）｜代码提交：`feat/gv8-turret-assemble`（提交号见第 6 段末）
- 来源：紧急 bug（用户 10-30 实机，0.1.5 单机整合包）："坦克有问题 我确实能看到他在刷 但是他不到一秒的时间内就被刷掉了"。主会话从 latest.log 摘出：`[GV-3] tank t72 build failed: turret did not assemble (TEL OrdinanceTelBlockEntity)` → `[ship-remove] … CampaignGroundTanks.deleteHull` → 18 s 后重来（ship 530/531 → 532/533）
- 执行：Claude（本会话）；允许替代：无
- 准入：能推送 GitHub；本机无 `libs/` → 游戏侧编译用临时 ForgeGradle 类路径（第 6 段），整包 `reobfJar` 交 Grok
- 审查：主会话 Claude；专责验收：无
- 基线：`integrate-20261014@a71bf0d5`｜分支 `feat/gv8-turret-assemble`
- 部署：本卡不部署、不合线、不开 PR
- 相关技术卡 / 经验：已查技术卡索引——[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)（多级转台，`ordnance/*` 一行未改，`static:tel-untouched` 仍过）；经验 [地面 AI 入口](../../../工作经验/lessons/ground-ai.md)、[ground-turret](../../../工作经验/lessons/ground-turret.md)（钢炮程序放置要带 Connections）、[ground-campaign](../../../工作经验/lessons/ground-campaign.md)
- 不许碰：`ordnance/*`、`mixin/create|cbc/*`、`firecontrol/*`（玩家转台手感）；Registry ID、NBT 键、SavedData、主通道

## 1 目标与玩家可见结果
战役 T-72 建出来就有能转的炮塔和能打的 CBC 炮。若某环境下仍装不上：日志一行写清是哪条返回路径和证据；连续失败不再每十几秒删船重建，而是暂停地面 AI、节点退回旧静态 T-72，`/radar_ai ground campaign` 显示暂停原因与剩余时间。

## 2 已证事实（反编译：Create 0.5.1.j、CBC 5.8.2、VS 2.3.0-beta.10，Modrinth 生产 jar + Vineflower 1.10.1）
**a 已证缺陷（R1）：VS 建船逐格搬方块，CBC 把炮身链断开**
- VS `ShipAssemblyKt.createNewShipWithBlocks` → 对每格 `RelocationUtilKt.relocateBlock`：`be = entity.saveWithFullMetadata()`、`level.removeBlockEntity(from)`、`fromChunk.setBlockState(from, AIR, false)`（服务端会调旧方块 `onRemove`）、`toChunk.setBlockState(to, state)`、新 BE `load(be)`。VS 没有压掉 `onRemove` 的 mixin（`MixinLevelChunk` 只注 `setBlockState` 的船体统计）。
- CBC `BigCannonBaseBlock.onRemove`（`m_6810_`）→ `BigCannonBlock.onRemoveCannon`：沿炮轴两侧、同材质、仍在世界里的邻块 `setConnectedFace(朝这一格, false)` + `setWelded(false)`。炮闩 / 药室 / 炮管都继承 `BigCannonBaseBlock`。
- 所以每对相邻炮身块，先搬的那块把后搬那块朝它的面清掉；后搬那块带着断掉的 NBT 进船坞。替身（`ground_blueprint.vs_relocate`，按 VS 下标顺序）：7/7 对断。
- 后果：CBC `MountedBigCannonContraption.collectCannonBlocks` 只走 `isConnectedToCannon` 的邻块，从耳轴只剩 1 格、两头都 OPEN → `invalidCannon`，TK-005 `prepareCbc` 吞掉（`catch AssemblyException ignored`）；Create 一级泛洪的炮轴附着是 CBC `attachedCheckCannons`（要求两块 Connections 互指），不在胶盒里的 5 节炮管留在车体上。转台本身装得上，但没有 CBC 炮：GV-3 `GroundTurretMount.resolve` 找不到 `PitchOrientedContraptionEntity` → 不开火。这是修好"装不上"之后紧接着会碰到的故障。
- GV-3 当年的验证（`test_ground_blueprint` 的 `turret-capture-exact`）用的是世界里刚放好的蓝图，没模拟 VS 搬运，所以没发现。

**b 用户日志那一句：四条静默返回逐条排查（结论：在原版三件套下都走不到，未能定论）**
`GroundTankBuild.assemble` 每拍取 `ExistingBlockEntities.get(yard, telYard)`（`getChunkNow`，只认 FULL 区块），取到的是 `OrdinanceTelBlockEntity`，40 次 `assemble()` 后仍 `!taov$isAssembled()`。成功的 `assemble()` 同一调用里就 `running = true`、结构实体活着，所以 40 次全部是首拍即静默返回：
1. `!isLiveMinecraftLevel(level)`：BE 的 level 是主世界 `ServerLevel`（船坞与主世界同一 `ServerLevel`）→ 恒真。排除。
2. 不是 `BearingBlock`：`OrdinanceTelBlock extends MechanicalBearingBlock extends BearingBlock`；VS 搬运用 `newBlockEntity(pos, state)` 新建 BE，状态正确。排除。
3. `contraption.assemble` 返回 false：Create `BearingContraption.assemble` = `searchMovedStructure(锚点 = TEL+facing)` 再 `!blocks.isEmpty()`。锚点是药室（蓝图 TEL 朝上、正上方药室，`tel-up-under-turret` 校验），不脆、`isMovementNecessary`（有碰撞箱）→ 至少吃 1 格。返回 false 只剩 `moveBlock` 首拍返回 false，本仓库唯一来源是 `MixinContraptionCampaign`（`CampaignProtection.locked`）：`CampaignBases.at` 按世界坐标查节点方块（船坞坐标查不到）、`palletAt` 同理、`CampaignBodies.member(船号)` 要求单位 `shipId == 船号`——建造中只写 `gvBuild`，`shipId` 在 BIND 才写（`CampaignGroundTanks.java` stepOwnBuilds）；VS 船号持久化单调（core `ChunkAllocator.nextShipId`，Jackson 存档），不会撞到旧单位的陈旧 `shipId`。静态上排除。
4. `AssemblyException`：`unloadedChunk` 要求 `Level.isLoaded`（`hasChunk`，票级 ≤ 33）为假，但 Create 在入队 / 出队前都 `getBlockState`，主线程 `getChunk(load=true)` 会加 UNKNOWN 票并就地刷新，同拍 `isLoaded` 必真；VSR 日志 1 s 时 `getChunkNow` 拿到 2 个区块，也说明区块在。`unmovableBlock`：起点药室走 CBC `overridePushReactionCheck` → `!isImmovable` = SUCCESS（5.8.2 无覆盖）。`structureTooLarge`：胶盒有界。静态上排除。
- **剩余嫌疑**（拿不到 jar，无法读）：整合包里的 CBC 是 `createbigcannons-5.8.3edited.jar`（包作者改版，Modrinth 没有 5.8.3），以及 clockwork / eureka（edited）/ copycats / create_connected / interiors / trackwork / vsafe / c2me 等可能 mixin 到 `Contraption`、`BlockMovementChecks` 或区块票的模组。来源：`docs/ai/evidence/2026-10-15-ew12/crash-…-client.txt` 的模组列表。
- 因此本卡对这一句的处理是：把四条路径和证据写进日志（第 3 段），下一次实机日志直接给出是哪条；不靠加次数掩盖。

**c 旧行为的代价**：每次失败 `deleteHull` 后按排退避（`retryDelay`：10、20、40 … 120 s，且一排 4 车同时失败一次就把 `fails` 加 4），失败是确定性的 → 30 min 64 次建船 / 删船（替身 `camp_turret` 去掉熔断的变异实测）。

## 3 设计（已实现）
- **R1 修复** `GroundTankBuild.place()`：`createShipWithBlocks` 后立即 `restampData()`——按蓝图 `bp.data` 在船坞位置把 BE 数据再并一次、`load`、`setChanged`、`sendBlockUpdated`；此后不再有方块离开世界，数据不会再被清。`cannonLinksBroken(yard)` 逐块核对 Connections 与蓝图一致，不一致 WARN。
- **失败说明** `GroundTurretProbe.explain(build, yard)`（顶层、只读）：telYard 与船里实际找到的 TEL BE（扫船坞包围盒）、炮链断几块 / 重写了几块、TEL 方块 id / facing / live / bearing / running / 结构实体、锚点方块与 `isLoaded`、战役护栏 `CampaignProtection.locked(锚点)`、胶实体数与锚点是否在胶里、TEL 记下的最后一个 `AssemblyException`（`getLastAssemblyException`，键 + 参数 + 位置）、同一 TEL 的 Create 干跑（`new OrdinanceTelContraption(facing).assemble`，只搜索不拆方块）。纯类 `GroundTurretWhy.classify` 按先后给出代码：`tel-missing / not-live-level / not-bearing / assembled-then-lost / create-exception / anchor-empty / campaign-guard / create-empty / nest-prep`。
- `GroundTankBuild.assemble`：第 1 次失败就打 `[GV-8] … attempt 1 failed: <代码> (<中文>) | <证据>`；40 次后 `turret did not assemble after 40 attempts: <代码> … | <证据>`，`turretFailed/turretWhy` 交给 GV-5。TEL 装上但 `GroundTurretProbe.gunMounted`（与 `GroundTurretMount.resolve` 同条件）为假 → `gun-missing`，按失败处理，不再假成功。
- **降级（熔断）**：`GroundCampLedger.turretTrips/turretPause` + `GroundCampRules.turretTripFails=3 / turretPauseBase=12000 / turretPauseMax=72000`。`CampaignGroundTanks`：炮塔失败计数，连续 3 次 → `pauseUntil = clock + 10 min`（每再熔断一次加倍，到 60 min 封顶），`enabled(d)` 在暂停期为假 = 与 `ground_ai 0` 同一条已测路径（`revertAll`、在途建造清理、`CampaignBases` 铺回静态 T-72、到期 `migrate` 拆掉静态再建）；建成一辆清零计数与加倍。状态行 / `spawn` 写"炮塔装配连续失败，地面 AI 暂停 N s（静态 T-72）：<代码>"。只在运行时，不存档：重启后再试一次。
- 没选"保留无炮塔车体"：GV-4 战术、GV-3 火控都以有炮为前提；一个不会打的活靶既不防守节点又占 8 车预算，不如旧静态 T-72（其开火由战役直接结算）。
- 存档 / 网络 / 注册 / `ordnance/*`：都没改。`ASSEMBLE_TRIES` 仍 40。

## 4 验收（不许删改；要改先在卡上申请）
1. 找真实根因并附证据（反编译 / 替身复现）；未定论的部分写明排除依据与剩余嫌疑，不写成定论。
2. 失败日志写出：哪条返回路径、AssemblyException 文本、TEL 方块状态和朝向、telYard 与实际 BE 位置。
3. 降级：重试后仍装不上时不再每 18 s 删船重建；方案写进卡。
4. `test_ground_gunnery` / `test_ground_blueprint` / `test_ground_campaign` 加能抓住根因的检查，变异能抓到；新检查在旧代码上失败。
5. 全量地面测试（tac / ai / nav / chain / gunnery / blueprint / campaign）、`test_track_sim`、`workspace.py check` 退出码。
6. 游戏侧文件 Forge 类路径编译（非整包）。
7. 游戏内（第 6 段末步骤）：运行待验。

## 5 自检
- [x] 已推送，提交号：见第 6 段末
- [x] 编译：见第 6 段（临时类路径，非整包、无 reobfJar）
- [x] 相关测试全跑：第 6 段表
- [x] 回归测试在旧代码上失败：第 6 段
- [x] 无吞异常；新增静态状态（熔断）在 `clear()`（停服 / 卸世界）清理
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 没有违反 TK-005 不变量（`ordnance/*` 未改）

## 6 结果
**修改申请**：无（验收条目未改）。

| 验收 | 证据 | 状态 |
|---|---|---|
| 1 | R1（VS 搬运 × CBC `onRemoveCannon` 断链）反编译证实 + 替身复现：`test_ground_blueprint` `vs-relocate-repro` 断 7/7 对、CBC 组炮 invalidCannon（1 格）、Create 吃 13/18 格（5 节炮管留车体）；修后 `vs-relocate-restamped` 断 0、组炮 8 格、吃 18/18。"did not assemble" 的具体路径：第 2 段 b 逐条排除，剩余嫌疑写明，未写成定论 | R1 已证已修；日志那句待下次实机 `[GV-8]` 行定论 |
| 2 | `GroundTurretProbe.explain` + `GroundTurretWhy`：第 1 次失败与最终结果都写路径代码、Create 异常（键 / 参数 / 位置）、TEL 方块 / 朝向 / running / 结构实体、telYard 与船里实际 TEL、锚点 / 护栏 / 胶 / 炮链、Create 干跑；`java:turret-why` 9 例；`gv8:why-in-result` 静态门 | 离线过 |
| 3 | 熔断：连续 3 次炮塔失败 → 暂停 10 / 20 / 40 / 60 min，走 `ground_ai 0` 路径。`camp_turret`：30 min 建造 6 次（去掉熔断 64 次）、熔断 2 次、暂停期船体 0、静态 T-72 铺回 10 次、故障消失后 5 车实体、静态与真车并存 0 | 替身过 |
| 4 | blueprint 新增 4 项、源码变异 4 条；campaign 新增 9 门 + 1 单元 + 2 静态、变异 2 条（不熔断 → 64 次被抓、不加倍被抓）；gunnery `static:gv8-gun-assembles-after-ship` + 变异 1 条。旧代码（`origin/integrate-20261014` 的 GroundTankBuild）上：`java:restamp-after-ship`、`vs-relocate-restamped`、`gv8-gun-assembles-after-ship` 均 FAIL（断 7 对、炮 1 格） | 过 |
| 5 | 见下表 | 见下 |
| 6 | 临时类路径：FG6 `forge-1.20.1-47.2.0_mapped_official`（100 jar，Gradle 8.8 + JDK 17 工具链）+ Modrinth Create 0.5.1.j / CBC 5.8.2 / VS 2.3.0-beta.10 及其内嵌 jar + kotlin-stdlib 1.9.0；JDK 21 `javac --release 17 -sourcepath -implicit:none` 编 7 个改动 / 新增文件：本分支与基线（同清单去掉 2 个新文件）**各 249 错、按"文件 + 消息"逐条相同**，全在 21 个未改文件（缺 TAOV / GeckoLib / CC 等）；GV-8 文件 0 错；往 `GroundTurretProbe / GroundTankBuild / CampaignGroundTanks / GroundTurretWhy` 各注入一个未定义符号，4/4 报出 | 编译过（非整包，无 reobfJar） |
| 7 | 下方步骤 | **运行待验** |

**回归（最终代码）**

| 测试 | 结果 |
|---|---|
| `test_ground_blueprint.py` | ALL PASSED 46，变异 13/13 |
| `test_ground_gunnery.py` | ALL PASSED 73，变异 11/11 |
| `test_ground_campaign.py` | ALL PASSED 122（基线 108），变异 16/16 |
| `test_ground_ai.py` | 189/189 |
| `test_ground_chain.py` | 134/134 |
| `test_ground_tac.py` | 208/208 |
| `test_ground_nav.py` | 60/60（单独跑；与 5 个台并行时墙钟 p99 门 1 项超，导航代码未改，基线单独跑同为 60/60） |
| `test_track_sim.py` | 8490/8530，挂 40 门 = 交接里登记的 TR-5/6 遗留"余 40 门"，本卡未碰履带 |
| `workspace.py check` | 退出 0 |

`test_ground_nav.py` 每次重写 `docs/ai/assets/ground_nav/metrics.md`——未提交。

**游戏内验收步骤（双端同 jar、全退再进）**
1. 开战役，走到节点 T-72 组 800 m 内：日志 `[GV-3] tank t72 build done: ship N turret assembled`、`[GV-5] T-72 … is real`；炮塔转、CBC 炮开火（炮管随炮塔转，不留在车体上）。
2. 若出现 `[GV-8] … attempt 1 failed:` 或 `turret did not assemble after 40 attempts:`：整行贴回本卡第 7 段，代码字段即返回路径（`create-exception` 时附 Create 键）。
3. 连续 3 次失败：`[GV-8] 3 T-72 turrets in a row did not assemble … ground AI paused 600 s`；`/radar_ai ground campaign` 末尾显示"炮塔装配连续失败，地面 AI 暂停 N s"；节点出现静态 T-72，不再刷屏删船。
4. 对照：`/radar_gv3 spawn` 单独刷一辆，看同样的 `[GV-3]` / `[GV-8]` 行。

提交：`822cb576`（代码 + 测试 + 文档）、`489560a3`（替身溢出修正）、本行所在提交（结果）。

## 7 风险与未知
- **"did not assemble" 的具体路径未定论**（第 2 段 b）。R1 是已证缺陷，但按原版三件套推演它导致的是"转台装上、炮没组成"，不是"装不上"；用户包里的改版 CBC / 其它附属模组可能让炮身断链变成整个一级组装失败（例如改版里炮身块移动检查依赖连接），也可能是别的原因。下一次实机日志的 `[GV-8]` 行会给出代码和证据，再定。
- 熔断按全服计数：若只有某一处地形 / 某一节点触发失败，也会让其它节点一起退回静态 T-72 10 min（失败需连续 3 次且中间无一辆建成，概率低）。
- 干跑 Create 搜索在失败时跑 2 次（第 1 次与最后一次），只读，开销可忽略；若改版模组的 mixin 在搜索里有副作用（目前未见），日志会显示。
- `restampData` 用 `sendBlockUpdated` 通知客户端；炮身 Connections 只影响服务端组炮，客户端显示无关。

## 8 审查结论
