# TK-016 VS 船 ↔ Create 结构切换与多级结构互动（吊机 / 起落架 / AI 坦克 / AI 船经验汇总）

- 状态：未解决（新系统，先验知识卡；无实机证据的条目标"未核实"）｜11-12 Fable 5.2 审卡后修订（不变量 8a–8f、坑 13–14、行号）｜首次：2026-11-12｜最近复发：—｜耗时：汇总 20+ 张卡
- 关键词：装配体转船 船转装配体 contraption ship 互转 瞬时切换 平滑切换 交接 幽灵 闪烁 父子运动 船上的船 舰载机 停放 升降机 挂接 脱离 航母 编队 船号复用 静态锁 物理线程 EntityDragger 二次拖拽 createNewShipWithBlocks addBlocksToWorld disassemble 刷物品 丢块 CVBG
- 牵涉模块：`vs2/`（VsPhysics、VS2ShipOps、VS2ReflectionHelper）、`crane/rig/`、`wingman/`、`shipyard/FullShipIO`、`blueprint/BlueprintContraptionPrep`、`vehicle/wheel|catapult|arrest`、`ai/ship|ground|tac`、`world/LoadedBlocks`
- 相关：[TK-005](TK-005-nested-contraption.md)、[TK-013](TK-013-crane-flat-rig.md)、[TK-010](TK-010-taov-tank-turret.md)、[TK-015](TK-015-ship-anchored-effects.md)、[TK-006](TK-006-taov-ai-flight-control.md)；策划 [PL-017](../../docs/ai/plans/PL-017-cvbg-transition-carrier-group-20261112.md)

源码前缀 `R/` = `src/main/java/com/yourname/radaraddon/`。行号按 `integrate-20261014@bf416f07`。✓ = 本卡作者或子调研打开源码核对过；无标记 = 只来自卡/经验原文。

## 症状（预期会遇到的，按以往同类事故）
- 切换瞬间丢块、方块掉落成物品、箱子物品翻倍、炮管/结构"凭空消失"（discard 代替 disassemble）。
- 客户端：新船的船坞区块未到/未建网格，旧结构已删 → 一到数帧空窗（闪）；两边位姿不同源 → 跳。
- 站在结构上的人切换后滑一截（VS EntityDragger 没认上新船）或被拖两遍。
- 新船号带不走旧船号上的状态（TAOV 注册表、保险、静态锁、ShipDriver 关停）→ 被回收、误赔、AI 不动。

## 根因 / 已证事实
1. **没有一步互转的原生接口。** VS 只有"世界方块集 → 新船"：`VS2ShipOps.createShipWithBlocks` 反射 `ShipAssemblyKt.createNewShipWithBlocks(BlockPos, DenseBlockPosSet, ServerLevel)` ✓`R/vs2/VS2ShipOps.java:800-822`（异常只打 `getMessage`，无堆栈 ✓:818）；战役基地内任一格 → 返回 null ✓:802。Create 只有 `Contraption.addBlocksToWorld` / `AbstractContraptionEntity.disassemble`。本地无依赖 jar（无 `~/.gradle/caches`、无 `libs/`），外部方法签名只能以仓库已编译/反射的用法为证；`createNewShipAtBlock`/空船 API、VS 是否自动删空船、`relocateBlock` 签名、Create `remove()`/`discard()` 是否会再落块 **未核实**。
2. **"船块 → 结构 → 回船块"在仓库里已有一条先例：忠诚僚机。** `LoyalWingmanLaunch.tryLaunch` 从船坞格捕获胶粘簇进 `LoyalWingmanContraption.fillFromWorld`，世界坐标生成实体，清块用 `UPDATE_SUPPRESS_DROPS|UPDATE_MOVE_BY_PISTON` ✓`R/wingman/LoyalWingmanLaunch.java:44,131-141`；回收 `placeBackOnShip` 用 `addBlocksToWorld(船坞 level, 捕获时变换)` 写回原船坞格 ✓:216-256。它的坑见"坑 1"。
3. **任意方块集 → 自有结构实体**：`CranePartContraption.fillFromWorld` 可直接用船坞坐标，先设 `bounds=AABB(ZERO)` ✓`R/crane/rig/CranePartContraption.java:92-98`；`CraneRigAssembler.assemble` 全部捕获后统一移除 ✓`R/crane/rig/CraneRigAssembler.java:82-178`。自有结构实体用四元数存任意姿态，但 **拆回只允许单轴整 90°** ✓`R/crane/rig/CranePartEntity.java:325-342`。
4. **整船存取先例** `FullShipIO.deployKeepItems`：静默铺块（`chunk.setBlockState`：不发邻居更新，**但服务端仍调 `onPlace`**——RAIL-1 闸门 2 经 Forge 字节码更正）→ 建船 → 按船坞坐标重灌 BE → 延迟再灌 saveloads/compact BE、重接动能；建船失败把已铺块置 AIR（= 丢块路径）`R/shipyard/FullShipIO.java:265-490,313-315`。
5. **物理线程**：VS 2.3 物理线程不能读世界、不能射线；只能主线程采样、物理线程吃快照（出处 [vs-wheels](../lessons/vs-wheels.md)、PL-012 §2；主线程采样实现 ✓`R/vs2/DeckGroundSampler.java:27-45`）。`VsPhysics.mass` 恒 100 t，真实质量用 `inertiaMass` ✓`R/vs2/VsPhysics.java:72-98`。
6. **两船之间的力**：`DeckRegistry.addReaction` 成对累加，甲板船 `VsDeckInducer` 下一步施加；反力最迟晚一步（VS 调各船 `applyForces` 顺序未知）`R/vs2/DeckRegistry.java:37-57`；快照 250 ms 过期即本步不接地 `:17,31`。
7. **船号会被复用**：TAOV 回池后同一船号发给下一个 AI，池船还在世界里；`STATIC_HOLDS` 按船号 ✓`R/vs2/VsPhysics.java:35`，回池 `releaseHoldOnPool` 放锁；`ShipDriver.DOWN/OFF` 按船号、只在停服清 ✓`R/ai/ship/ShipDriver.java:51-52,90,210,349`（回池不清，同类隐患，未核实是否触发）。

## 不变量（违反 = 审查阻断）
**切换事务**
1. 切换在服务端**一个 tick 内原子完成**：先把源的全部方块/BE NBT/胶框/附属状态捕获进内存清单 → 校验 → 提交；校验失败世界不变。任何时刻同一份方块与物品只存在于一处（源或目标），没有"两边都在"的中间 tick。[RIG-1 审查 3-6；FullShipIO]
2. **删不掉旧的就不生成新的**；新的生成失败要能把清单原样写回源（不是置 AIR）。[VS2ShipOps.deleteShipConfirmed:124；反例 FullShipIO:313-315]
3. 永不用 `discard` 代替 `disassemble`/提交；结构实体在提交后丢弃前，先确认它不会再落一次块（Create remove 路径未核实，P1-0 须查）。✓`R/blueprint/BlueprintContraptionPrep.java:910-920`
4. 涉及区块未全部加载 → 整体拒绝，不拆半台；读取一律 `LoadedBlocks` / `ExistingBlockEntities`，不同步加载。[RIG-1 审查 4/6；PERF-4]
5. BE 按 NBT 的 `id` 建，校验与方块匹配（`ContraptionBlockEntitySwap.fit`）；动能 BE 先剥 Network/Source/Speed 再延迟重接（`CreateKineticRedeploy`），拆装包在 `ShipYardCaptureGuard`/`MixinRotationPropagatorCaptureGuard` 里，防传播 destroyBlock 掉落。[contraption-be-mismatch；create-kinetics-guard]
6. 移除源方块用不掉落的标志（参照僚机 `CLEAR_FLAGS`、`placeWithBe`）。写回目标按 Create 两段：雕刻南瓜最先、非脆性、脆性（`BlockMovementChecks.isBrittle`）最后，写完对"同方块但状态被改"的格原样再写一次；`isBrittle` 不覆盖火、TNT（首版拒绝）。[RAIL-1 闸门 2 R1/N1–N4]
7. 战役基地内、工业维拒绝切换（与 `createShipWithBlocks` 同规则）。不新增任何玩家船尺寸上限；转换只按 Create 结构上限"拒绝转换"，不改船。
8. 切换产生新船号：凡按船号存的状态要么迁移、要么**拒绝转换带这些状态的船**；绝不把状态挂在会被复用的船号上。已知清单（不完整，全仓按船号的表上百处）：TAOV 注册表、ai_manager `initialMass`、保险 `insuredLive`、**世界认领 `worldClaims`、未认领计时 `unclaimedSeenSince`（满 24 h 自动进公共回收站）、飞机库回收豁免 `bayProtectUntil`** ✓`R/shipyard/ShipYardSavedData.java:22-39`、IFF、静态锁、ShipDriver、战役身份。认领迁移先例 `PhysAutoRemediation:286-328`。长期做法：集中登记点 + 守卫脚本检查新增的按船号表（PL-017 身份迁移卡）。
8a. 删船经 `deleteShipConfirmed`；`deleteShip` 对任何理由都**照常**调用 `ShipDamageEvents.lost` 与 `InsuranceHooks.onModDeleted` ✓`R/vs2/VS2ShipOps.java:92-107`，损失账本按序号与 `rank` 记录 ✓`R/combat/ShipDamageLedger.java:55-75`——用测试证明所用理由不记击沉/不发击杀；新增枚举值须写明 rank。
8b. 触发切换要做所有权校验（BOUNDARIES 船操作检查所有权）；带认领的船只有认领人/伙伴/OP 能动。
8c. 船上实体：除胶与乘客外，船（船坞坐标）上有任何实体（Create 结构实体、展示框、矿车、掉落物、生物）→ 整体拒绝（P1），删船后它们会留在 2.8e7 船坞坐标被远距守卫清掉 ✓`R/blueprint/BlueprintContraptionPrep.java:910-920`。
8d. **物品/流体真相源**：结构态时以 Create 挂载存储的当前值为准，不以结构方块表里组装时的 NBT 为准；守恒指纹两侧都从各自真相源取。
8e. **写入器**：不用 `addBlocksToWorld` 做无损写入（会按目标格改 WATERLOGGED、传动轴按邻居改型、占用格掉落、无支撑掉落——凭记忆，P1-0 核实），用自有静默写入（参照 `FullShipIO` 的 `chunk.setBlockState` + BE 重灌）从**不可变快照复制**；提交成功后才清空源，失败时源未被改动。指纹规范化规则写死（去 `x/y/z`；动能 `Speed/Network/Source` 等键不计入，见任务卡）。
8f. 跨 tick 持有的锁/状态（静态锁、接力）必须有持久化的恢复或解锁路径，并测停服、崩溃、船被删、区块卸载。
9. 给 TAOV 看的质量只用 `inertiaMass`；方块离开船体同一调用里重设 `initialMass`。[TK-010]

**运动与渲染**
10. 位姿只有一个来源：服务端权威；客户端跟服务端进度走，不按 20 Hz 自跑、不后退、最多 2 倍速追（RIG-S2 `CraneRigFollow`）。切换前后的位姿、线速度、角速度由同一份快照导出。
11. 父子运动同一 tick 内父先子后解一次运动学，不靠骑乘跟座、不把各轴欧拉角相加；子局部→世界只有"父∘子"一个定义，渲染/碰撞/拆装都用它。[TK-005 根因 2；TK-013 不变量]
12. 实体先 tick、方块实体后 tick；主人摆位在实体 tick 之后，并补记上一刻姿态（beforePose）。[`R/crane/rig/CraneBaseBlockEntity.java:637-674`；RIG-S1]
13. 画面锁画面：客户端画挂点/绳/幽灵都锁到 VS **渲染变换**；物理与载荷只用物理步数据。VS 在 `GameRenderer.render` 开头才更新渲染姿态，两边交接须同帧、同源。[arresting-gear；vs-render-frame-timing]
14. 世界渲染用自有 buffer；客户端类不进专用服路径；FakeLevel 先 `isLiveMinecraftLevel()`。[AGENTS.md]

**物理**
15. 施力只走 `VsPhysics`（先 `wake` 再 `applyForce/applyTorque`）；需要每个物理子步重算的力只能写在自有 `ShipForcesInducer.applyForces` 里，经 `setAttachment` 挂、不进存档、每 tick 重挂。✓`R/vs2/VsWheelInducer.java:103-117`
16. 不改钉了哈希的 5 个物理侧类：`vs2/CraneLoadRegistry`、`CraneLoadLink`、`CraneLoadStep`、`VsCraneLoadInducer`、`VsDeckInducer`（✓`tools/ai/test_crane_rig_lift.py:37-47`）。另有 `RadarShipForceInducer`、`VsWheelInducer`、`VsHelmInducer` 跑在物理线程未钉哈希，改动按物理侧同等审查。
17. 两船之间的力必须成对（`DeckRegistry.addReaction`），速度按相对甲板算，快照过期就放手、绝不把船坞坐标当世界坐标。
18. 静态锁只有锁主或回池能放；不在开服/关服对全服船 unset static。[vsphys-static-ownership]

**AI**
19. 每条船/每架机只有一个持杆者（舰船 `ShipHelm`/核心，飞机 `TaovAirFlightBridge`）；上层意图按心跳下发，超 2 s 刹车。[TK-006；GV-1]
20. "开建"与"收货"用同一条"要不要"规则；建好判不要也计失败并退避。✓`R/campaign/CampaignGroundTanks.java:167,520-542`
21. AI 感知只走玩家同款告警采样（`AiRwrSense`）；武器以蓝图挂架事实为准。[BOUNDARIES]

## 无效试法（不得重复）
- 一级骑一级的嵌套转台 / 逐级伺服 + 跟座 → 抽搐、钢索橡皮筋、子级搜不到挂点。[PL-013 §3；TK-005]
- VS 原生关节/约束（部件做子船、每只轮子独立刚体）→ 物理帧变慢、高速重载抖动分离、读档"幽灵绳"。只评估未实施（吊机）/方案 B 否决（车轮）。[PL-012 方案 B；vs-wheels-plan §4]
- 各轴角度相加填 Create 碰撞旋转 → 子轴在父轴后就错。[TK-005]
- 只提高同步频率（每 2 tick）→ 快速回转仍被拉回；客户端自跑 20 Hz → TPS 12 时冲过头再回跳 >0.5 格。[TK-005；RIG-S2 §2]
- 挡住就把目标改成当前值 → 每 tick 一抖。[RIG-4]
- 整台胶喂给每个部件让 Create 裁 → 跨关节胶断。[TK-013]
- 拆回时按世界正下方放吊钩 → 落进吊臂被打掉。[RIG-2]
- 用"距离 < 0.1 格"判静止 → 半径小的挂点永远判静止。[tel-nest-review]
- 互卡时关碰撞/强拆/设 0 → 根因是碰撞预算。[vs-collision-budget]
- 方块平台托 VS 飞机会挡；小 VS 船当平台与飞机互撞。[standable-entity-parts]
- 弹射/阻拦：前轮不随动、按挂点绝对高度判离地、按瞬时力判打滑、积分项、固定计时脱钩、判钩容差 12 cm 等全部失败。[emals-deck；arresting-gear]
- AI：拦全部回池 / 开服 `AIPool.reset` → 名额卡死；用 `VsPhysics.mass` 重设满血质量 → 2 s 判死；回池后恢复旧驾驶快照 → 污染池；照抄 TAOV 浮力常数；QoS 拦推力。[taov-campaign-separation；TK-010；ship-ai-buoyancy；perf-ship-phys]
- 用客户端冻结 AABB 圈船区块；服务端更勤发世界坐标/客户端外推画船上效果。[vs-ship-render-heal；TK-015]
- 把"区块卸载后的驱动座读数"按路径节点记忆 → 下一次重扫在未加载处截断路径，节点不在了，记忆随之失效（按路径节点读的状态会随路径截断一起消失）；改为"线路被未加载截断时静止结构不自行起动"。[RAIL-1 闸门 3 M3]
- 以为 `LevelChunk.setBlockState` 是"静默写入"、按 HashMap 顺序写回 → 红石线/铁轨/火先于支撑写入当场自毁，南瓜补全图样生成傀儡；只补"第二遍恢复状态"不够（换了方块的格救不回）。[RAIL-1 闸门 2 R1/N1/N2]

## 坑
1. **僚机先例自身的风险（源码风险，未实测）**：`placeBackOnShip` 里 `addBlocksToWorld` 被 `catch Throwable ignored` 吞掉后照样 `entity.discard()` → 失败即丢整机 ✓`R/wingman/LoyalWingmanLaunch.java:247-250,262`；`dest.getChunk(origin)` 可能同步加载 ✓:231。新代码不能照抄。
2. **`addBlocksToWorld` 落点已有方块会 destroyBlock 并掉落**（rig2 卡记 offset 363，未 javap 复核）→ 写回船坞前目标格必须全空，否则拒绝。
3. **客户端空窗**：客户端只有带方块的船坞区块；新船的区块包/网格到达时机与实体删除包无序；没找到"客户端船已就绪"信号（未核实）。船上 Create 部件伸出船体所在区块客户端可能未加载 → 不 tick、不渲染、光照 0。[RIG-S1]
4. **Create 结构与 VS 船之间没有碰撞**，实体也不参加 VS 船碰撞。[PL-012 §2-1]
5. **EntityDragger 二次拖拽**：VS 在两端 tick 末尾按船位移再拖实体一遍；自己带人移动要 `VsPhysics.clearShipDrag` ✓`R/vs2/VsPhysics.java:193`；切换后人要被新船认上，否则一 tick 不拖、按船速滑。
6. **静止/冻结的船可能不进物理步**，不发甲板快照 → 停泊航母上飞机失去支撑、吊索拉力为零（依据 CraneLoadLink 注释与吊机实测，未查字节码）；QoS 对有接触/弹射/阻拦的船对 2 s 内不冻。✓`ShipQosManager.java:351-362`
7. **`shouldSkipForceFlush`**：船被隔离或极致模式 CRITICAL 时整步不刷力，车轮一帧无支撑。`MixinPhysShipApplyQueuedForces.java:43`
8. 物理步长不能写死 1/60（= 物理速度 /(20×每刻步数)）；主线程卡 2–11 s 常见，快照过期阈值吊索已放到 3 s。
9. TAOV：删池船会补 1 方块空船并同步加载（TPS→12）；刷一艘 TAOV 船占主线程 0.4–1.5 s；`taov$assemble` 吞异常；TAOV 飞控零速无转向权（甲板起飞未验证）。
10. 舵机：pivot 绕 +Y，`min(1,v/20)` 耦合，转弯半径 = 25/pivot（83–208 m），与航速无关；舰队 `ShipFleet` ≤6 艘，旗舰 = 最小船号（航母需钉旗舰）。
11. 物理预算：战役 `live_limit` 默认 6；航母 + 护航 + 机群必然超，需配额或幽灵化。
12. 规则文本 `.cursor/rules/vs-physics.mdc` 写"线性力以 Δv 冲量为主"，现码主路径是 `RadarShipForceInducer` 保持 100 ms（`facade/ForceBus.java:68-101`），GTF 只是后备——规则文本已过时，以源码为准。
13. `teleportKinematic` 把角速度写死为 0、失败吞异常不打日志 ✓`R/vs2/VS2ShipOps.java:431-436`；要角速度或失败堆栈须新增入口（只新增，不改旧方法）。
14. **崩溃一致性**：实体、区块、VS 船数据分开落盘，"一 tick 原子"只保证正常停服无半态；崩溃可能两边都在（刷）或都不在（丢）。可选：两种形态打同一事务号，读档对账。

## 回归保护
- 现有：`tools/ai/test_crane_rig_lift.py`（5 类哈希钉）、`tools/ai/check_ai_sense_guard.py`。
- 待建（PL-017 P1）：切换事务"守恒清单"测试（方块状态 + 去坐标 BE NBT 多重集前后相等；失败注入每一步世界不变）、位姿连续性测试（切换前后世界点误差 ≤1e-6 格）、船号迁移/拒绝测试、客户端交接探针日志。

## 复发记录
（空）
