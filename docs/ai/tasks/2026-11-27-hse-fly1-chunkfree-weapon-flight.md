# HSE-FLY-1 武器无区块飞行：高速载机发射即飞，不等地形加载/生成

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（原版行为已由台架 B 对照 Forge 1.20.1-47.2.0 反编译源码逐条核对，见 §2；设计定死）
- 来源：用户 11-27：“这个问题必须要解决……如果不解决武器在高速下发射的问题，前半部分的努力浪费了一半。”取代 [HSE-VIS-2](2026-11-27-hse-vis2-universal-weapon-echo.md) §7 的“S0 预研”。
- 执行：GPT（用户指定）；允许替代：无。**本卡动原版实体生命周期，属 A 档风险：照卡实现，任何偏离先在卡上申请。**
- 准入：能推送 GitHub；能本机跑纯 Java 测试。整模组编译与容器真游戏回归（TK-017）由审查方代跑。
- 审查：Claude（AIRC 会话，最高强度）；专责验收：无（不改制导律/气动/导引头数值；若实现中发现必须改，停下申请并加 GPT 6 Astra 专责）
- 基线：`integrate-20261014@b9e701f43` ｜ 分支名：`feat/hse-fly1-chunkfree-weapons`
- 顺序：本卡**最先做**（它决定导弹能不能飞）；[HSE-VIS-1](2026-11-27-hse-vis-detached-munition.md)、HSE-VIS-2 随后。三卡文件不重叠处可并行，`world/RiderChunkGate` 只由本卡改。
- 部署：本卡不部署
- 相关技术卡：TK-001（爆心不得用船坞坐标）、TK-002（未加载区块制导）、TK-015（不同步加载）、TK-017；已查
- 不许碰：制导律/弹道/毁伤数值与各 `*trailProcedure`/`*explodeProcedure` 内部、`world/ChunkDemand` 与 VSPEED-2/3 的玩家视野规则、`AmmoChunkLeases` 上限、Registry ID、SavedData、网络通道、CBC/TAOV/RPL 外部弹（**不纳入、不 pin/discard**）、玩家与载具自身的 `RiderChunkGate` 语义（0.1.6.8 崩溃修复那条：非本体读取一律原版）

## 1 目标与玩家可见结果
载机 1000 m/s 飞越**未探索**地带发射任意本模组武器：
- 武器在**发射后下一 tick**开始按原有制导/弹道飞行，不停在出生点。
- 全程服务端线程不为它同步等待任何区块（没有新的长 tick）。
- 打 VS 船、打已加载区域：命中与毁伤和低速一致。
- 飞入未加载地带并触地：在地表高度处起爆（爆炸画面与声音由 VIS-1/VIS-2 送达），不穿山、不无限飞。那里的方块不要求毁伤（用户 11-27：“打未加载没事，因为没人在那里”）。
- 新武器进标签即获得同样能力。

## 2 已证事实
### 原版（台架 B 读 `forge-1.20.1-47.2.0_mapped_official` 反编译，原文见本会话记录；**运行时是 47.3.32，验收 0 号项须在其上复核**）
1. `PersistentEntitySectionManager.addEntity` 先发 `EntityJoinLevelEvent`，再 `getEffectiveStatus(entity, section.getStatus())`；`getEffectiveStatus` = `entity.isAlwaysTicking() ? TICKING : status`。→ `isAlwaysTicking()` 为真的实体，区块完全没加载也会 `startTracking` + `startTicking`（进 `entityTickList`）。
2. `updateChunkStatus` 启停 ticking/tracking 时四处都 `.filter(e -> !e.isAlwaysTicking())`；跨分区 `onMove` 也用 `getEffectiveStatus`。→ 这类实体不随区块状态被停。
3. `Entity.isAlwaysTicking()` 默认 false，仅 `Player` 覆写为 true。
4. `ServerLevel.tick` 的 `entityTickList.forEach`：`guardEntityTick` 前还有一道 `distanceManager.inEntityTickingRange(entity.chunkPosition().toLong())`。
5. `inEntityTickingRange` 只看 `tickingTicketsTracker` 的票级（≤31），与区块是否加载/生成完成无关；但 `addRegionTicket` 的票级要到下一次 `runAllUpdates`（下一 tick 开头）才生效。
6. `ServerChunkCache.hasChunk` = holder 存在且票级 ≤33，**不检查是否已生成**。
7. 区块卸载存盘看 `shouldBeSaved` 不看 `isAlwaysTicking`；`chunksToUnload` 只在区块转 HIDDEN 时加入；`autoSave/saveAll` 会对 HIDDEN 键走 `processChunkUnload`（FRESH 时先 `requestChunkLoad` 返回 false）。→ 存档时身处“从未加载区块”的武器可能被请求加载其实体区块，下一轮可能被存盘卸载。
8. 本版本 `ChunkMap.TrackedEntity.updatePlayer` **没有** `isChunkTracked` 判断：只看水平距离 ≤ `min(实体跟踪距离, viewDistance*16)` 与 `broadcastToPlayer`。→ 只要实体被 track，就会下发给近处玩家（订正 HSE-VIS-2 §2-3 的说法：真正原因是区块未加载时实体根本没被 track）。
### 本模组（基线文件）
9. 旧路径武器出生即挂票：`WeaponFlightChunkSupport.onJoin`（`radaraddon_wpnfly`，导弹半径 4/航弹 2，含前瞻）。票使区块异步加载/生成；在此之前实体停在出生点（事实 1：非 alwaysTicking → HIDDEN）。
10. `world/RiderChunkGate`：`munition(e)`（`Projectile` 或标签 `chunkload_weapons`）在被 tick 时 `strict++`，闸**关闭**——它的读取照原版同步加载并等待（:299 注释：“to have that chunk loaded and hit what is in it”）。`mixin/MixinServerChunkCacheRiderNoWait`：闸开时，`getChunkNow!=null` 用真区块；`hasChunk` 为真（有票）→ “在路上”，仍交原版等待（CC 崩溃修复）；否则 `create` 给 `EmptyLevelChunk`、`!create` 给 null。
11. 不依赖区块的地形高度：`munition/terrain/AmmoBaseHeightService`（`offer/prefetch` 排队、2 个 worker 用已审的原版列高度算法计算、`lookup(level, chunkX, chunkZ)` 取 `AmmoHeightSample`；“Never EXACT，存的是近似上界”；`MAX_PENDING=128`、`MAX_CACHE=1024`）。
- 不变量：顶层类；FakeLevel 先 `isLiveMinecraftLevel()`；VS 只走 `VsPhysics`；不同步加载；爆心用世界坐标。
- 已知无效/禁用试法：`RitchiesProjectileLib.queueForceLoad`（同步加载，10-24 单 tick 1.1–1.4 s）；把 CBC Dual 当 chunkload 武器（09-03 区块 2.7 万→6.5 万）。

## 3 设计（定死）
### A 资格：一个标签 + 运行时开关
- 新标签 `radaraddon:chunk_free_weapons`（entity_types）= `#radaraddon:chunkload_weapons` 中**本模组命名空间**的全部条目（逐项列出，不用外部条目）。与 VIS-2 的防漏闸共用同一套检查：本模组 `Projectile` 类型必须在 `chunk_free_weapons` 或 `far_visible_exempt` 之一，漏项测试失败、启动 WARN。
- 配置 `radaraddon-vsahead`：`weaponsFlyWithoutChunks = true`（默认开；false 时本卡全部逻辑旁路，行为与基线逐 tick 一致）。
- 逻辑弹药运行时的表示实体（`radaraddonLogicalMunition`）不走本卡（它本就不靠 tick 推进）。

### B 让它不等区块就 tick（Mixin，服务端与客户端同一份）
- `mixin/MixinEntityChunkFree`（目标 `Entity`）：`@Unique boolean radaraddon$chunkFree`；`@Inject isAlwaysTicking HEAD`：`if (radaraddon$chunkFree) cir.setReturnValue(true)`。只读一个字段，不查标签。
- 置位：新顶层类 `world/ChunkFreeWeapons`（Forge 总线）在 `EntityJoinLevelEvent`（HIGHEST；事实 1 保证它早于可见性计算）对“类型在标签内、开关开、`isLiveMinecraftLevel`（服务端）或 `level.isClientSide`、非逻辑弹药”的实体置 `chunkFree=true`，并登记到每维度的活跃表（`UUID→弱引用`，上限 1024，超限不置位并计数）。`EntityLeaveLevelEvent` 注销。通过 duck 接口 `ChunkFreeAccess`（顶层接口，mixin 实现）读写字段。
- `mixin/MixinServerLevelChunkFreeTick`（目标 `ServerLevel`）：`@Redirect` `tick` 内对 `DistanceManager.inEntityTickingRange(J)Z` 的那一次调用：实体 `chunkFree` 时返回 true，否则原值（事实 4、5：避免首 tick 与前瞻票缺口处停住）。`require=0` 并在启动自检里确认织入成功，否则 WARN 且关闭本功能（不半开）。

### C 读取不等待：武器自己的 tick 内，没准备好的区块一律当空
- `RiderChunkGate`：新增第四种栈类型 `CHUNKFREE`（与 `FAST/OWN/MUNITION` 并列）。`enter(e, hook)`：`chunkFree` 的实体记为 `CHUNKFREE`（不再算 `MUNITION`、不 `strict++`），`freeDepth++`；`leave()` 对称。其余实体判定不变。
- 新查询 `RiderChunkGate.chunkFree()`：`freeDepth>0 && strict==0 && 在服务端线程 && OFF_THREAD==0`。
- `MixinServerChunkCacheRiderNoWait`：在现有 `getChunkNow!=null → return` 之后、`open(...)` 判断之前插入：`if (RiderChunkGate.chunkFree()) { create ? EmptyLevelChunk : null; 计数; return; }`——**即使 `hasChunk` 为真（有票、在路上）也不等**（事实 6 正是同步等待的入口）。仅限武器本体 tick 栈内；玩家/载具/其他读者的现有分支一字不改。
- 作用域外的调用（别的 mod 在武器 tick 里远程读方块实体等）也会得到空区块：这是有意的；把“武器 tick 内被空区块应答的次数”记入 `/radar_vsahead` 报告。

### D 触地：用不依赖区块的高度
- `world/ChunkFreeWeapons` 在 `LevelTickEvent` END 遍历活跃表（服务端）：对每个存活、`chunkFree`、当前位置区块 `getChunkNow==null` 的武器：
  1. `AmmoBaseHeightService.prefetch(level, pos, velocity)`（已有限流）。
  2. `lookup` 当前列：有样本且 `weaponY <= sample.ceiling()`（近似上界）→ 判定触地。无样本 → 本 tick 不判（继续飞；寿命与 `y < minBuildHeight-256` 的原有清理照旧）。
  3. 触地处理：把实体位置钳到 `(x, ceiling, z)`；若是 `Projectile`，经 `@Invoker` 调 `onHit(new BlockHitResult(pos, Direction.UP, blockPos, false))`——走它**自己的**起爆过程（毁伤在空区块上无效果，`ExplosionEvent` 仍触发 → VIS-2 的远爆回显出画面和声音）；调用包在 `RiderChunkGate.enter/leave` 的 CHUNKFREE 作用域内。非 `Projectile` 的标签实体：`discard()` 并直接发 VIS-1 的 `MunitionEventPacket`（若该类尚未合入，则本项留桩并在交付说明写明）。
  4. 触地后实体仍存活超过 2 tick（个别弹的 `onHit` 不自毁）→ `discard()`，计数。
- 位置区块已加载（`getChunkNow!=null`）时本段完全不介入：真实方块碰撞照原版。

### E 票与存档
- `WeaponFlightChunkSupport` 的票规则**不改**（已探索地带靠它把真区块拉回来，武器进入后自动改用真方块）。新增配置 `weaponsTicketUnexplored = true`（默认保持现状）：置 false 时，对 `chunkFree` 武器在“出生区块未存盘完整”（复用 `ChunkDemand.saved(level,cx,cz,0)` 只读查询）的情况下不挂票，从而完全不触发地形生成。默认值不变，留给用户实机后决定。
- 存档（事实 7）：`chunkFree` 武器在所处区块 `getChunkNow==null` 期间，`shouldBeSaved()` 返回 false（`MixinEntityChunkFree` 再加一处 `@Inject shouldBeSaved HEAD`，条件 = `chunkFree && 服务端 && 当前区块未加载`）。即：飞在无区块处的弹不落盘、不被“存盘卸载”；进入已加载区块后恢复原版存盘。重启时这类在飞弹丢失，视为可接受并写入发布说明。

### F 客户端
- 同一 `MixinEntityChunkFree` 在客户端生效（`TransientEntitySectionManager` 同用 `getEffectiveStatus`——**实现前先读源码确认，写进交付说明**），使已下发的武器在客户端无区块处也 tick（尾烟等客户端效果）。渲染门由 VIS-1 的 `SkippedSectionEntityDraw` 处理；超出原版跟踪距离由 VIS-2 回显。
- 客户端不引入任何区块请求。

### 明确不做
- 不纳入 CBC/TAOV/RPL 与其他模组的抛射物；不改任何弹的制导/弹道/毁伤；不让武器在未加载地带造成方块毁伤；不改玩家视野与 VSPEED 规则；不新增网络包。

## 4 验收（不许删改）
0. 在运行时版本 Forge 47.3.32 的源码上复核 §2 事实 1–8（审查方代做，贴原文）；任何一条不同 → 停，回卡。
1. **回归（旧代码必须失败）**：容器真游戏，玩家乘 VS 载具 ≥200 m/s 飞越未生成地带，发射 `Farmissile1`、`Agm1`、`Closemissile2`、`Cruisemissile`、一种航弹各一 → 发射后 **≤2 tick** 实体 `tickCount` 开始增长、位置离开出生点 ≥1 格。基线上同场景 `tickCount` 在区块生成完成前不增长（贴两边日志）。
2. 不等待：上述场景全程，服务端主线程在武器 tick 栈内**同步等待区块 0 次**（`RiderChunkGate` 的 wait/onItsWay 计数在 CHUNKFREE 作用域内为 0；`ServerChunkCache.getChunkBlocking`/`managedBlock` 采样为 0）；最大 MSPT 不高于“同航线不发射”的对照 +5 ms。
3. 全覆盖：遍历 `chunk_free_weapons` 每个类型，在未加载区块生成并给初速 → 每种都在 ≤2 tick 内开始 tick，且 200 tick 内不抛异常、不产生同步加载；失败类型逐个列出（允许 0 个；非 0 须修，或经卡上申请移出标签并写明理由）。
4. 防漏闸：标签测试通过；删掉一个类型 → 测试失败 + 启动 WARN。
5. 触地：未生成地带，给定已知地表高度（用同种子离线算出的列高度），武器向下飞 → 起爆位置的 y 与该列近似上界相差 ≤ 上界自身误差；`ExplosionEvent` 触发 1 次；实体在起爆后 ≤2 tick 消失；不穿到地表以下 >8 格。无高度样本的列：不起爆、不抛异常，寿命到期正常清理。
6. 已加载地带不变：静止载机、区块全加载，对船与对地各打一发，命中 tick、毁伤方块集合与基线逐项一致；CHUNKFREE 应答计数为 0。
7. 过渡：武器从未加载地带飞入已加载地带 → 进入后首 tick 起用真区块（应答计数停止增长），能命中其中的方块与实体；反向（飞出）不等待、不冻结。
8. 存档：武器飞在无区块处时执行 `/save-all` 与停服重启 → 无异常、无残留票（`radaraddon_wpnfly` 票数回到 0）、无“幽灵实体”；武器在已加载区块内时存档行为与基线一致。
9. 开关：`weaponsFlyWithoutChunks=false` → 验收 6 的逐 tick 一致性在全部场景成立（含高速场景退回基线的“停在出生点”行为）。Mixin 任一处未织入 → 启动 WARN 且功能整体关闭。
10. 邻居不受影响：武器 tick 期间，同 tick 内玩家/载具/CC:Tweaked 监视器（0.1.6.8 崩溃场景）读取“有票在路上”的区块仍得到原版应答（等待真区块），不拿到空区块。
11. 上限与泄漏：一次齐射 300 枚 → 活跃表不超过 1024、超限计数正确；全部终结后活跃表、票、高度服务队列归零；10 分钟反复发射堆不持续增长。
12. 性能：100 枚在飞，`ChunkFreeWeapons` tick 段 ≤0.5 ms/tick、稳态 0 分配；`isAlwaysTicking` 注入对无武器世界的开销不可测（微基准 ≤1 ns/调用差异）。
13. 整模组 `compileJava` 0 错误（审查方代跑）；`workspace.py check` 通过；`tools/ai` 既有弹药/VSPEED 测试全过。
- 游戏内检查项（交用户）：1000 m/s 未探索海面上空发射各类导弹/航弹 → 立刻离架飞出；打船能击毁；打远处未探索地面有爆炸；全程无卡顿尖峰；低速时一切如旧。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 纯 Java 测试命令 + 通过数；回归在基线失败（贴输出）
- [ ] 客户端 `TransientEntitySectionManager` 源码确认结果（原文）
- [ ] 逐个核对标签内类型的 `onHit`/自毁行为，列出“触地后不自毁”的类型
- [ ] 未碰“不许碰”清单；未声称编译/实机

## 7 推断与风险（非事实）
- 个别旧弹的 tick 里可能有“读不到方块就自毁/转向”的逻辑，空区块应答会改变其在未加载地带的表现；验收 3 的 200 tick 观察用于暴露，发现后逐类处理（申请）。
- 制导类武器在未加载地带读目标：目标若是 VS 船（不依赖区块）不受影响；若目标是未加载区块里的实体，本就不存在。TK-002 的“未加载区块爬升入海”需在验收 1 的巡航弹上复看。
- `AmmoBaseHeightService` 的 `MAX_PENDING=128` 在大齐射时可能使部分武器暂时无样本而晚起爆；只统计，不放宽上限（要放宽须另申请）。
- 47.3.32 与 47.2.0 的差异未知，见验收 0。
