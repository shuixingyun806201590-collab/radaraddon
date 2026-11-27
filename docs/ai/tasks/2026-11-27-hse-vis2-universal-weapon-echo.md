# HSE-VIS-2 通用武器回显：所有现有与将来的武器，高速下都看得见、炸得响

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（设计定死；§7 的 S0 为后续，不在本卡范围）
- 来源：用户 11-27：“可能都要有”“方案必须涵盖所有及其未来可能有的武器”。[HSE-VIS-1](2026-11-27-hse-vis-detached-munition.md) 只覆盖逻辑弹药目录内 6 种；本卡是**不分弹种的通用层**，两卡并存：目录内弹药由 VIS-1 的精确显示负责，其余一切由本卡兜底。
- 执行：GPT（用户指定）；允许替代：无
- 准入：能推送 GitHub；能本机跑纯 Java 测试。整模组编译与整机台架由审查方代跑。
- 审查：Claude（AIRC 会话，B 档最高强度；涉网络协议）；专责验收：无（不改制导/气动/导引头）
- 基线：`integrate-20261014@b9e701f43`，且**依赖 VIS-1 的 §3-C（`MunitionEventPacket`、`client/MunitionEventFx`）与 §3-D（`SkippedSectionEntityDraw`）先合入**；分支名：`feat/hse-vis2-weapon-echo`（自 VIS-1 分支拉出）
- 部署：本卡不部署
- 相关技术卡：TK-001、TK-015、TK-017；已查
- 不许碰：任何弹种的飞行/制导/毁伤代码与数值、`WeaponFlightChunkSupport` 的票规则与半径、`world/ChunkDemand` 与 VSPEED 各 mixin、`AmmoChunkLeases` 上限、Registry ID、SavedData、主通道编号、CBC/TAOV 外部弹的实体（不 pin/discard、不改其 tick）

## 1 目标与玩家可见结果
任何武器实体（本模组现有约 57 个旧路径弹种、以后新增的、以及外部模组的爆炸）：
- 服务端存在但没有下发到你客户端时（高速载机最常见），你仍能看到它的模型在飞。
- 任何爆炸，只要在可视范围内，都有画面和声音，不管那里的区块你有没有。
- 新增武器**不需要再写一行显示代码**：进标签即覆盖；漏进标签会在启动和测试时报出来。
- 旧路径弹种的飞行、制导、击杀一行不改。

## 2 已证事实（基线文件:行）
1. 旧路径弹种清单：`bread/entity` 下继承 `AbstractArrow` 的类 62 个，其中 5 个接入逻辑运行时（`MunitionRuntime.entityTick`），其余 57 个（AGM1–4、Farmissile1/2、Closemissile2、巡航、核巡航、防空、反坦克、鱼雷、JDAM、各类火箭/迫击炮/子母弹/破片…）走旧实体路径；另有 `ordnance`、`fleet`（`FleetCruisemissileEntity`）、`SpikeTvguidedEntity` 等。
2. 旧路径弹出生即自带区块票：`WeaponFlightChunkSupport.java` `onJoin`（票 `radaraddon_wpnfly`，导弹半径 4、航弹半径 2，异步加载；标签 `radaraddon:chunkload_weapons` = `#missile` + `#bomb` + 列举项）。所以**服务端它们会飞会炸**（已探索地带几 tick 内票到位；未探索地带要等生成）。
3. 看不见的原因在下发：原版 `ChunkMap.TrackedEntity.updatePlayer` 要求实体所在区块已发给该玩家；VSPEED-2/3 下高速玩家收不到脚下区块 → 实体不下发。即使下发，还会撞“渲染分区未编译”那道门（VIS-1 §2-8）。
4. 远尾烟已有通用通道：`munition/MissileTrailPublish.java`（每 2 tick，5000 格，基于 `ActiveMissileIndex`）→ `MunitionTrailPacket` → `client/MissileFarTrail`。但它要求 `level.hasChunkAt(实体位置)`，且只认 `missile(e)`。
5. 爆炸：旧过程调用原版 `level.explode`（`bread/procedures` 13 处）及自有特效，均按原版近距离分发。
6. 可复用件：`MunitionSyncPolicy.interval`（受众与频率）、`MunitionDisplayTrack`（快照插值）、`MunitionDisplay.onRender` 的 proxy + 自有 buffer 画法（`client/MunitionDisplay.java:249`）。
- 不变量：顶层类；FakeLevel 先 `isLiveMinecraftLevel()`；世界渲染用自有 buffer；外部 Mixin 不硬引本模组实现；CBC/TAOV 弹不 pin/discard。

## 3 设计（定死）
### A 覆盖范围 = 一个标签 + 一道防漏闸
- 新标签 `radaraddon:far_visible_weapons`（entity_types）：`#radaraddon:chunkload_weapons` + 其余本模组抛射物类型（把 §2-1 的 57 个补全）+ 可选的外部类型条目（`required:false`）。
- 新标签 `radaraddon:far_visible_exempt`：明确不回显的（如 `BreadHmgBulletEntity` 机枪弹、`CountermeasureEntity`）。
- 防漏闸：服务端启动时遍历注册表，凡命名空间为 `radaraddon` 且 `Projectile` 子类的实体类型，既不在前者也不在后者 → 日志 WARN 一行列出；并提供纯 Java/数据测试 `test_far_visible_tag.py`：解析两份标签与实体注册清单，漏项即失败。**以后加武器，只需把它放进其中一个标签。**
- 逻辑运行时已接管的实体（`getPersistentData().getBoolean("radaraddonLogicalMunition")`）本层跳过，由 VIS-1 负责。

### B 服务端 `weaponecho/WeaponEchoServer`（顶层，Forge 总线）
- `EntityJoinLevelEvent`/`EntityLeaveLevelEvent` 维护每维度的 `UUID → 弱引用` 表（上限 2048，超限计数、最旧先出）。不扫描世界。
- 每 server tick END，对每个玩家：遍历表内仍存活的实体，取 `interval = MunitionSyncPolicy.interval(distSq, isOwner)`（owner = `Projectile.getOwner()`）；`interval==0` 跳过。**仅当该实体对此玩家“未被原版下发”时回显**：判据 `!chunkMap.getPlayers(entityChunkPos, false).contains(player)`（只读、不触发加载）；带 10 tick 滞回防抖。每玩家每 tick 最多回显 64 个（近者优先），超出计数。
- 行内容（`WeaponEchoRow`，顶层 record）：`uuid, entityTypeId(注册表 raw id), x,y,z, vx,vy,vz, yRot,xRot, flags(bit0=powered)`；位置用 `MunitionKinematics.worldPos(e)`（船坞坐标须先转世界，TK-001）。移除行：`uuid`。
- 包 `weaponecho/WeaponEchoPacket`（弹药通道 id 4；**通道版本在 VIS-1 的 9 基础上升为 10**，写进协议文档）：`dimension, serverTick, rows(≤64), removed(≤64)`，校验有限值。
- 不加票、不读方块、不改实体。

### C 客户端 `client/WeaponEchoDisplay`（顶层）
- 每个 uuid 一条 `MunitionDisplayTrack`（复用插值与 60 tick 过期）。
- 渲染（AFTER_ENTITIES，自有 `BufferSource`）：若客户端世界里**已有同 UUID 的真实实体** → 不画（交给原版或 `SkippedSectionEntityDraw`）；否则用 `EntityType.byId(rawId).create(clientLevel)` 得到的 proxy（**永不加入世界**，按 uuid 缓存、过期释放），按快照设位姿，调 `EntityRenderDispatcher.getRenderer(proxy).render(...)`；区块缺失用全亮。视锥裁剪按 2 格包围盒。渲染器抛异常 → 该类型列入本会话黑名单并 WARN 一次，不再尝试。
- 上限：同屏 proxy 128 个，超出按距离丢远的。

### D 尾烟：放宽现有发布条件
- `MissileTrailPublish`：去掉 `level.hasChunkAt` 的硬条件（实体存活即可取 `exhaustPoint`）；`missile(e)` 的判定改为“在 `#radaraddon:missile` 或 `far_visible_weapons` 且 `MissileBurnout.exhaustVisible(e)` 可判”的并集。频率、5000 格、每包上限不变。

### E 爆炸：通用远爆回显 `weaponecho/FarExplosionEcho`（顶层，Forge 总线）
- 监听 `ExplosionEvent.Detonate`（服务端、真实 ServerLevel）：对距爆点 ≤2048 格的玩家发送 VIS-1 的 `MunitionEventPacket`（`eventType=DETONATE`，`radius` 取爆炸半径，`id` 用爆源实体 UUID 或零 UUID，`kind=-1` 表示通用样式）。限流：每维度每 tick 16 个，超出按半径大者优先并计数。
- 客户端沿用 VIS-1 的防重规则（相机距爆点 ≤64 格且区块已加载则不播）。`kind=-1` 时按 `radius` 分三档通用样式（小/中/大），声音按距离衰减与延迟。
- 逻辑运行时自己发过事件包的记录（VIS-1 §3-C）在本监听里按“同 tick 同位置 1 格内”去重。
- 这一条同时覆盖外部模组的爆炸（CBC 炮弹等），不触碰其实体。

### 明确不做
- 不迁移弹种进逻辑运行时；不改任何弹的飞行与毁伤；不给玩家或显示加区块；不改 `WeaponFlightChunkSupport`；不处理“未探索地带发射后等区块生成的起飞延迟”（见 §7）。

## 4 验收（不许删改）
1. **回归（旧代码必须失败）**：台架，载机 ≥200 m/s、脚下区块未下发，发射一枚旧路径弹（取 `Farmissile1` 与 `Agm1` 各一）→ 客户端 2 tick 内有其回显轨迹并绘制 ≥1 帧。基线上无任何绘制。
2. 全覆盖：遍历 `far_visible_weapons` 的每个实体类型，在台架生成于“对玩家未下发”的区块 → 每种都产生回显行且客户端 proxy 渲染不抛异常；失败的类型逐个列出（允许 0 个；非 0 须修或经卡上申请移入 exempt 并写明理由）。
3. 防漏闸：`test_far_visible_tag.py` 通过；人为从标签删掉一个类型 → 测试失败且启动日志有 WARN（贴输出）。
4. 不重复画：实体已被原版下发时回显 0 行（含滞回边界：下发后 ≤10 tick 内回显停止）；同一 UUID 永不同时出现原版实体与 proxy（台架逐帧计数）。
5. 包：编解码往返、非有限值/跨维度拒收、行数上限、版本握手 10。
6. 爆炸：原版 `level.explode`（旧过程）、逻辑运行时爆炸、CBC 炮弹爆炸各一次，观察者分别在 32 / 96 / 500 / 1500 格：32 格不出通用特效（原版已播），其余各恰 1 次画面 + 1 次声音；同一爆炸不出两次。
7. 尾烟：实体所在区块对服务端未加载/刚卸载时，5000 格内观察者仍收到尾烟样本；非导弹弹种不出尾烟。
8. 不新增加载：全程服务端已加载区块数、`radaraddon_wpnfly` 票数与基线同场景一致；回显路径对 `getChunk`/`getBlockState` 的调用数为 0（用 `ChunkDemand`/读计数或 mock 证明）。
9. 性能：200 个在飞实体、4 名玩家，服务端回显 ≤0.5 ms/tick 且稳态 0 分配（复用缓冲）；客户端 128 个 proxy ≤1.0 ms/帧；无武器时两端开销为 0（提前返回）。
10. 击杀流程不变：同一发旧路径弹在静止载机上打船、打已加载地面，命中时刻与毁伤和基线逐 tick 一致（本卡不应改变任何一项）。
11. 整模组 `compileJava` 0 错误（审查方代跑）；`workspace.py check` 通过。
- 游戏内检查项（交用户）：1000 m/s 发射 AGM / 远程空空 / 巡航 / 航弹各一，模型与尾烟可见；命中有爆炸和声音；低速时与之前无差别、无重影。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 纯 Java/数据测试命令 + 通过数
- [ ] 回归测试在基线上失败（贴输出）
- [ ] 协议文档：弹药通道 10；新标签两份已登记
- [ ] 未碰“不许碰”清单；未声称编译/实机

## 7 已知边界与后续（非本卡）
- **未探索地带发射的起飞延迟**：旧路径弹要等自己的区块票把出生区块加载（未探索=现场生成）才开始飞；这段时间回显会显示它停在出生点。本卡只负责“看得见”，不改这一点。验收时请顺带**量出这个延迟**（已探索 / 未探索各 10 发的中位与最长 tick 数）写进交付说明。
- **已由 [HSE-FLY-1](2026-11-27-hse-fly1-chunkfree-weapon-flight.md) 接手并定为必做、先做**（用户 11-27）；下面这条预研设想作废，以 FLY-1 为准。另：§2-3 所述“原版要求区块已发给玩家”在 1.20.1 不成立（见 FLY-1 §2-8），真正原因是区块未加载时实体未被 track；本卡回显层在 FLY-1 之后只负责“超出原版跟踪距离”的那一段，设计不变。
- ~~若未探索地带延迟中位 >10 tick，启动 S0 预研卡~~（A 档，另开）：“武器无区块飞行”——对标签内实体在其区块非 ENTITY_TICKING 时由本模组驱动其 tick，未加载处的方块读取按空气（沿用 `RiderChunkGate` 的读法，需把现在对 Projectile 的排除改为受控放行），触地用 `AmmoBaseHeightService` 高度只出爆炸特效。此路改变原版实体生命周期，必须先在容器真游戏里证明：不同步加载、不丢实体、跨分区移动正常、重进存档不残留，再定设计。
- 长期：把常用弹种分批迁入逻辑运行时（精确、可存档、最省），涉及制导的批次须 GPT 6 Astra 专责验收。
