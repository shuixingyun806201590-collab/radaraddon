# PL004 W1–W5 审卡记录（2026-10-15，Claude Opus 5.5）

- 卡由 Fable 写，按用户规则由 Opus 审卡。依据 [REVIEW](../REVIEW.md) 第 2、4 步：核第 2 段事实，找第 3 段设计与第 4 段验收的真问题。
- 对照：卡头基线 `b1008b4` 与整合线现头 `2702135`（已含 EW-09）。三个子审查并行核事实；下文标"亲核"的是主审亲自读代码确认的阻断/高。
- 严重度：阻断 / 高 / 中 / 低；格式：场景 → 错误结果 → 修法。

## 结论
| 卡 | 结论 | 一句话 |
|---|---|---|
| [W1 动作契约](../tasks/2026-10-15-pl004-w1-action-contract.md) | **修后开工** | 追加枚举会让 `DsBrainRuntime` 编译失败；验收 3 没写死 instanceId；`ammo<0` 是不限弹 |
| [W2 鱼雷空投](../tasks/2026-10-15-pl004-w2-torpedo-airdrop.md) | **修后开工**（改动大） | "管下 3 格无水"会把舰船鱼雷管误判成空投；甲板命中走船坞坐标；载机速度叠两遍 |
| [W3 对战基准](../tasks/2026-10-15-pl004-w3-bench-scenarios.md) | **驳回，按"依赖 EW-11"重写** | 命令归 EW-11（用户已定）；EW-11 生成器只出飞机，W3 要加舰船目标生成；三列指标测不到或测错 |
| [W4 AI 告警感知](../tasks/2026-10-15-pl004-w4-ai-rwr-sense.md) | **修后开工** | grep 守卫在现树上就失败；`armCue`/`emitterWorld` 给 AI 的信息比玩家多 |
| [W5 雷达方会躲](../tasks/2026-10-15-pl004-w5-radar-evade.md) | **修后开工** | 关机状态存档、躲避状态只在内存 → 停服后永久关机；C 段应改用已合入的 EW-09 租约 |

## W1
事实：枚举 19 项、`parse`、`DsActionProposal`、仲裁排序与"同 instance 只放第一条"（`DsActionArbiter.java:16-27`）属实。`DsBlockEmit.resources` 属实但**不是生产资源来源**——只给没接进运行时的积木虚拟机用；运行时资源串写死在 `DsBrainRuntime.java:215-346`。`DsWeaponBinding/Stock` 是顶层 final class（不是 record）。射击门行号应写定义处 `DsFireGate.java:166/189/193`。
1. **阻断（亲核）**：`DsBrainRuntime.java:336-346` 是没有 `default` 的穷举 switch 表达式；追加三项后编译失败，而卡的自检只许改 4 个文件。→ 把 `DsBrainRuntime` 加进允许清单，switch 补三条 case（资源同 B 段）；第 2 段写明两处资源来源，W6 接入时都要改。
2. **高**：`instanceId` 是大脑方案里的模块实例（`DsModuleInstance.java:9`），每实例每拍至多一条提案。验收 3 不同实例时"对抗与鱼雷"资源不相交、两条都放；同实例时被"同 instance"规则先拒，测不到 D 段比较器。→ 验收 3 每条写死 instanceId（3.1–3.3 不同实例，3.4 同实例）；演示 5a/5b 让新动作 `orderIndex` 更小，否则去掉比较器也不失败；D 段关于 COUNTERMEASURE 的部分写明只在同实例时起作用，或删掉。
3. **高（亲核）**：`ammo<0` 表示不限弹（`DsWeaponStock.canFire:22`），C-1 写 `ammo<=0 → NO_AMMO` 会误判。→ 改 `ammo==0`，加 `ammo=-1 → OK` 用例。
4. 中：`guidanceHint` 不能做内部枚举，新顶层类是 4 个不是 3 个，自检与验收编译清单要改。
5. 中：样板 `test_ds_v2_model.py`、`test_tactical.py` 写死 Windows `javac.exe`，云端执行者跑不起来。→ 新测试用 `test_ds_blocks.py` 的 `tool()` 写法；验收 6 允许用 JAVA_HOME + 无后缀 javac 跑基线计数。
6. 中：E 段"PGM 提供器 = `role==GUIDED` 的槽"含核弹（22）和钻地弹（6），写明是否排除 22。
7. 低：`DsModuleCompiler.java:45` 按名字白名单，新动作模块能编译通过但运行时不出提案，写进第 7 段。

## W2
事实大体属实；行号要改：`TorpedoFlight.tick :34-64`、`clipShips :125-150`、`LIFE_TICKS` 在 `TorpedoOps:66`；漏了制导管 ticker 这个触发口（`HighexplosiveguidedtorpedoblockBlock.java:174-180`）。
1. **阻断（亲核）**：`sinkToWater`（`TorpedoOps.java:330-339`）向下找水最多 18×0.7=12.6 格；现在甲板比水面高 3–12.6 格的舰船鱼雷管都能落水发射。按"管下 3 格无水就空投"，这些管全部改走空投（可能被包线拒发或入水损毁）→ 现有舰船鱼雷行为回归。航母鱼雷机投放高度约 10 格（`CarrierConfig.java:304`），光看高度分不出。→ 判据改为"载机船体不接触水面"（船世界 AABB 底面高于正下方水面 ≥2 格），再以飞机标记兜底；阈值不得小于 12.6 格。
2. **高（亲核）**：撞到方块时 `onHitBlock` 把 `blockHitResult.getBlockPos()` 原样交给爆炸（`HighexplosiveguidedtorpedotansheEntity.java:100`）；在船上这是船坞坐标。只有破坏方块那步在 `WeaponDestruction.submit` 换算，`detonate` 后面的特效、伤害、`AiCombatMass`、`nearestShipId` 都用原坐标。干段关掉 `clipShips` 后，空投雷落到甲板正好走这条路，验收 4 看的日志是换算后的坐标，测不出。→ D 段允许在 `detonate` 开头用 `BlastWorldPoint.worldOrNull` 换算 `center`，取不到就 discard；写明干段撞船算哑弹还是起爆（TK-001）。
3. 高：只改 `onRedstone` 时制导管 ticker 仍走 `fireGuidedTube → sinkToWater`；改 `fireGuidedTube` 又和验收 3"diff 证明未改"冲突。→ 分流点放在 `spawnFromTube/fireGuidedTube` 内部，验收 3 改为"水面分支行为不变（测试证明）"。
4. 高：`finishSpawn → stampShipVelocityBeforeSpawn` 已加载机点速度和管口推力（`BreadMissileVsSafety.java:465-490`），A 段再手加载机速度会叠两遍。→ `airDrop` 只给分离速度，去掉 `carrierVel` 参数，包线用同一速度源。
5. 高：入水后"直航 40 拍只禁 `maintainAim`"不够——`stamp` 已写 `target_X/Y/Z`，`steer` 仍经 `readAim` 往目标转；无锁时带入水俯角下潜。→ 直航段走直航弹分支、水平拉平、跳过 `readAim` 和 HIT_PAD；验收断言航向水平。
6. 高（亲核）：`detonate` 的保险门 `!isArmed && tickCount<25`（`TorpedoOps.java:211`）过 25 拍就放行，绕过"干段不解保险"。→ 鱼雷专用门（`radar_torp_wetTick` + NBT `time`）加在 `detonate`、`clipShips` 前、HIT_PAD 前；不改 `isArmed`。
7. 中：入水那拍读到的速度可能已乘水阻 0.6 → 每个干段拍把速度写 NBT，入水用上一拍值。
8. 中：干段复用 `steer` 的 `setXRot(-xRot)` 会让俯冲显示成抬头 → 干段不写姿态，交给原版；第 7 段风险 1 方向写反了。
9. 中：声学索引每拍 `publish`，空中鱼雷会上声纳 → 干段不 `publish`。
10. 中（跨卡）：鱼雷没有 owner 也没写 `radaraddon_host_ship`，命中产生的 BLOCKS 事件攻击方为空，EW-06 判"来源不明"不赔 → 另立小卡写 host_ship / setOwner，W2 不做，记积压。
11. 低：岸基鱼雷管会被判空中再以 `NO_WATER_AHEAD` 拒发（第 1 条判据可顺带解决）；拒发时扣不扣弹、提示发给谁、ticker 是否每拍重试，写清。

## W3
用户已定：基准命令（G6 第 0 步）归 [EW-11](../tasks/2026-10-15-ew11-ai-benchmark.md)，W3 只在其上加场景。按此对照，W3 第 1、2、3 段大部分要删改。
1. **阻断**：EW-11 的生成器只从 TAOV 的 AIRCRAFT 单位里挑（`StrikeInterceptOps.java:474`），生成不了"开着搜索+跟踪雷达的静止船"和"驱逐舰"，也不保证船上有本模组雷达（`RadiatingEmitterIndex` 的数据源）。→ W3 在 EW-11 的 `BenchTaovSpawner` 上加舰船目标路径（如场景键 `red.schematic=` 走 `TaovAiBridge.spawn` + `release`），并把"全部 piloted"改成可按场景配置。所以 W3 要改代码，不是只加场景文件（EW-11 卡相应两句已更正）。
2. 高：`max_concurrent_pursuers` 与 EW-11 已定"不量"冲突，且要读 C9 或给 `FighterAirPilot` 加 getter → 删。
3. 高：`tactical_ns_p95` 读不到（`TacticalBudget.java:12-31` 无读取方法），也违反 EW-11"不引用 C9 类" → 删。
4. 高：`shots_*` 钩子会算错：`tryAgm` 发的是 AGM（不是反辐射弹），`tryLittleBomb` 发的是无制导小炸弹（不是 PGM）；现有 AI 没有任何 kind 15 反辐射发射路径；v2 走私有 `tryAgmMounted`，`AiHeliAgm` 等绕开 `DsFireGate`。→ 改名 `shots_agm_gate`、`shots_littlebomb_gate`，钩子放私有 `tryAgm(...,allowVirtual)` 的成功分支；`shots_arm/pgm/torpedo` 等 W2/W6 的新射击门落地再计。改 `DsFireGate`（EW-11 定为只读）要在卡上申请。
5. 中：`RadiatingEmitterEntry` 没有 `radiating` 字段（不辐射的直接移出索引），且索引里有 `JAMMER` → 口径改为"`shipId`=目标船、kind≠JAMMER 的条目数>0"，每 20 拍采样，不每拍扫全表。
6. 中：`deleteShip` 清场会泄漏 AI 池船位 → 用 EW-11 的 `release` 流程。
7. CSV：新列怎么接到 EW-11 锁死的表头上（改 EW-11 验收，或另出一份 CSV），重写时定死。

## W4
事实：采样器的过滤属实，但漏写了两张服务端全知表（`RadarRegistry.getIlluminators`、`ScanExposureRegistry.getExposure`）；`rwrKind` 取值 0–4（3 半主动、4 主动），`EwRwrOut.MSL` 只是扇区码；`sample` 的调用方只有 `ESMBlockEntity:151`、`AirborneRadarBlockEntity:676`；快照每 tick 构造（每 20 tick 的是选目标），`senseComposed` 现头 `:2936`。
1. **阻断（亲核）**：验收 2 的 grep 守卫在现树上就失败——`deadlystrike/DsAirSense.java:31` 读 `SensorIlluminateIndex.highest`，`:37-38` 读 `RadarRegistry.isShipIlluminated/getIlluminators`；`ai/AiLockWarnServer.java:43` 写 `publish`。→ 二选一：`DsAirSense.fcLocked` 本卡改成读 `AiRwrSense.locked`，或列入例外写理由；守卫只匹配**读取** API（含 `RadarRegistry`、`ScanExposureRegistry`），改名 `check_ai_sense_guard.py` 挂进 `workspace.py check`，定位为规则守卫、不算行为测试。
2. 高：`armCue` 直接返回 `nearestInCue` 的精确源（不抖动、锥角固定 32°），而玩家吊舱要测向驻留 28/100 tick、抖动随驻留收缩（`EwPodIndex:270-290`）→ AI 知道得比玩家多。→ 照搬驻留与抖动（抽公共方法，数值不改），去掉做不到的 `halfConeDeg`。
3. 高：`emitterWorld` 是精确坐标，超出边界约定"方位、种类、粗距离" → 改为"抖动方位 + 距离档"，精确源只在 `locked` 时给。
4. 中：`EwJamEval.at` 评估的是"被压制的雷达处"；A-3 用 `ownPos` 判，会让 AI 自己开吊舱把自己压瞎（起点 4 格内一律算罩住）、也不分敌我。→ 判据定为"有罩住本船的束、干扰船不是本船也不是友军"，不看 `hdn`；补自干扰与友军干扰用例。K3 不改 `EwJamEval`，第 7 段记"按旧规则，K6 统一"。
5. 中：`kind` 映射会把半主动（3）误读成 MSL → `rwrKind≥2` 记 FCR，`inboundMissile` 用扇区码判；`threatDir=-1` 时 `sector8` 怎么填写明。
6. 中：B 段要改 `:2974` 的 18 参构造调用，与验收 3"现有调用点未改"冲突 → 验收 3 豁免这一处；节奏写"快照每 tick、采样缓存 10 tick"。
7. 中：验收 4"船开干扰机"——地面干扰站不进 `VICTIMS`，要用吊舱 EA 指定 AI 机、480 格内，写明布置。
8. 低：静态缓存按维度+船号做键，挂 `ServerEvents` 卸载清理；采样后 `TacticalBudget.note`。

## W5
事实：搜索/跟踪 `setPowered` 有 60 tick 预热、100 tick 冷却；**机载雷达没有**（立即生效）；`isUserPowerOff` 只在双参 `setPowered(x,true)` 写入并存档——W5 必须用单参。关机在同一调用里 `RadiatingEmitterIndex.remove`（经 `SensorHalt:21`），不是冷却结束才标，第 7 段的担心不存在。现头已合 EW-09：租约只对开着的雷达起作用，`wakeAiShip` 只叫醒闲置关机登记的雷达，**不会把 W5 主动关掉的雷达重新打开**（代码已确认）。`ExistingBlockEntities` 没有按船枚举的 API，现成做法是 `getShipyardAABB` + `resolveShipyardLevel` + `forEachBox`（`DsLoadoutScan:68-77`）。
1. **高（亲核）**：SILENT 期间停服、区块卸载或出库换 id → `powered=false` 已存档（`SearchRadarBlockEntity.saveAdditional` 写 `powered`），W5 的躲避状态只在内存，没有任何路径把它开回来 → 永久关机，正是卡自己写的驳回条件。→ 写卡人选：① 方块实体新增 NBT 键 `evade_until`，到点自行复开（新增存档键，按边界约定报批）；② AI 船首次被看到且无状态时，复开它关着、又不在冷却中的雷达。
2. 中：复开"全部雷达"会把本来就关着的也打开 → 关机时记下当时开着/预热中的位置，只复开这些；机载 `isUserPowerOff` 跳过。
3. 中（亲核）：D 段"复用 `AiLockWarnServer` 通道"——`send` 第一行就是 `if (true) return;`，而且那是锁定光柱包不是文字 → 改 actionbar；写明玩家侧扫描放在哪跑、每枚弹去重表与清理。
4. 中：AI 判据里 `DsPolicyStore.hasOverride` 是玩家用 DS 编程的船，与"玩家船永不自动关机"冲突 → 直接用 `SensorAiLease.active(id, now)`（EW-09 已合，正好等于"当前由 AI 驱动"），或写卡人二选一。
5. 中：`nearestInbound` 只返回最近一枚，更近的普通弹会挡住反辐射弹 → `AiArmThreat` 自己遍历，挑最近的反辐射弹。
6. 中：AI 船上的地面干扰站也是辐射源，反辐射弹会换源去打它 → 写明一起关还是接受。
7. 第 2 段第 3 条、第 3 段 C 的"保活"按 EW-09 已合入改写：删 C 段，写"依赖 `SensorAiLease`"；卡头前置改为"W4 合入"（C10 第 5 项已满足）。
8. 低：`MAX_EVADES` 是否把 SILENT 延长算一次写清；`isArm` 读持久 NBT，丢锁后不清 → 用 `isArm && !hasLostLock`；状态按船号存，挂 `VsShipCache` 船消失处清理。

## 改卡安排（建议）
任务卡按分工归 Opus 写、Fable 审卡。W1–W5 由 Fable 写成，审卡在此；**建议由 Opus（写卡档）按本记录改卡，再交 Fable 复审**，由用户定。W3 重写时先定新指标列怎么接 EW-11 的 CSV。
