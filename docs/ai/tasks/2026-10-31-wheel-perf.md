# WP-1 车轮 / 履带 / 起落架性能：整船地形列缓存、环带按 tick 求解、每船批量视觉同步

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：已审（Fable 审卡"修后开工"，10 条已改进本卡）→ 进行中
- 来源：用户 10-31「话说我们的履带和起落架和车轮对于瓦尔基里的性能还能再优化吗」→ 回复列 4 项（实测数字见第 2 段）→ 用户「做123」（第 4 项 GeckoLib 逐块画履带板，等游戏内 spark 再定）
- 执行：P1 / P2 = Claude Sonnet 5.5 / 中；P3 = Claude Sonnet 5.5 / 高（网络）。协调会话派子 agent，各一个工作树；允许替代：无
- 准入：能推送 GitHub；无 CBC jar → 全源码 javac 与基线逐文件比（配方见第 4 段末）；整包构建交 Grok
- 审查：Claude Opus 5.5 / 最高（协调会话，不是执行会话；P3 碰网络协议）；审卡：Claude Fable 5.1（10-31，修后开工）；专责验收：无
- 基线：`feat/wheel-perf`（= `integrate-20261014@bd547ad0` + 本卡）｜分支 `feat/wheel-perf-p1` / `-p2` / `-p3`，审后 `--no-ff` 进 `integrate-20261014`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关：[车轮](../../../工作经验/lessons/vs-wheels.md)、[履带](../../../工作经验/lessons/tracks.md)、[平衡肘 / 列缓存](../../../工作经验/lessons/track-bogie.md)、[服务端性能](../../../工作经验/lessons/server-perf-patches.md)（不许靠降同步频率 / 删字段省流量）、[网络容量](../../../工作经验/lessons/network-capacity.md)；技术卡已查，无
- 不许碰：求解器与手感数值（`WheelVehicleSolver` / `WheelGround` 算式 / `WheelTuning`）；`TrackLoop` 几何（Python / JS 同式）；Registry ID、NBT 键、SavedData；主通道 `RadarAddonNetwork`；TR-5 链条（`TrackUnwind*` / `TrackChainPbd`）；`WheelColumnMemo`（仿真 PURE 与 `memoDiff` 门还在用，保留不删）

## 1 目标与玩家可见结果
画面、手感、声音与改前一致；行驶中的履带车服务端 tick 少扫方块，视野里的履带车客户端每帧少算环带，每辆车的同步包数降一个数量级。

## 2 已证事实（文件:行号；协调 10-31 离线基准，纯类，JDK 17；Fable 审卡核对）
- 每个车轮 / 履带格 BE 每 tick 各采一条地形条带（`WheelBlockEntityBase.java:180-197`，静止 10 tick 一次，`:41`）。`groundProbe` 只在 `serverWheelTick`（`:192`，`:112` isLiveLevel 门）调，物理线程只读 `WheelSpec` 快照（`VsWheelInducer.java:47-48, 298-307`）。标准车轮 `groundProbe` 直接 `new WheelLevelProbe(level)`、没有列缓存（`:319-321`）；履带格每次新建一份 `WheelColumnMemo`（`TrackBlockEntity.java:305`）。
- `WheelLevelProbe.top`（`WheelLevelProbe.java:23-36`）同 tick 内只由 (⌊x⌋, ⌊z⌋, ⌊yTop⌋, max(minBuild, ⌊yBottom⌋)) + hasChunk 决定（碰撞箱空上下文）→ 整船共用缓存与现状逐位相同。`TrackChainProbe` 按真实坐标与 `ramp(lat)` 变（`TrackChainProbe.java:47-59`），必须留在缓存外；`DeckGroundSampler.java:43` 在甲板船坞坐标自建探针，不共享。
- 基准：履带每格每次采样探针调用 157–208 次、条带算式本身 25–32 µs；车身水平时一排 10 格各带自己的列缓存共扫 112 列，整排共用 19 列（6 格：60 vs 15）。标准机轮 20 m/s 每次采样 10.4 µs。
- 客户端 `TrackRenderer.layoutLoop` 每帧每排调 `TrackLoop.of`（`TrackRenderer.java:173`）+ `links`（`:195`）：8 格重型 117 + 19 µs，12 格 ≈ 200 µs；静止也每帧重算。`renderCompression(partial)` = prevComp → dispComp 线性插值（`WheelBlockEntityBase.java:439`）。`dist` 依赖 `loop.length`（`TrackPlates.java:80-82`）。断带路径 `TrackUnwindView.java:114` 每帧经 `unwindLoop` 调 `TrackLoop.of`（`TrackBlockEntity.java:771`），本卡不动。
- 同步：`syncVisuals`（`WheelBlockEntityBase.java:367-396`）压缩 / 转向 / 滚速（m/s，`spinRate = visRoll / radius`，`:424`）/ 收放 / 加长变了就 `sendData()`（Create 整份客户端 NBT），最短 2 tick、心跳 40 tick；履带排尾格变速箱 engine / load / gear 每 ≥ 5 tick（`TrackBlockEntity.java:462-480`），液气 hydroNow 变 > 0.03（`:1275`）。排尾格每次 `sendData` 都带 `TrackBeltPhase` + `TrackPlateDmg`（`:355-358`），客户端据此 `phaseSync` → `follow(…, PHASE_SNAP = 4)`（`:410, :594-603, :145`）；断带时带整份 `TrackUnwindData`（`:345-352`）。
- 旧路径接收者：Create `sendData` → `ChunkHolder.broadcastChanges` → `ChunkMap.getPlayers`，VS TAIL mixin 补船区块观察者（`docs/ai/tasks/2026-10-28-rs1.md:18`、`server-perf-patches.md`）；`PacketDistributor.TRACKING_CHUNK` 走同一 `getPlayers`。
- 物理线程 `WheelVehicleSolver.step`：坦克 12–20 格 47–74 µs / 次、飞机 3 轮 16 µs —— 本卡不动。
- 履带通道 `radaraddon:track` 协议 4，只有 id 2（C2S 修理，`TrackNetwork.java`）；`tools/ai/test_track_assets.py:924` 断言 `PROTOCOL = "4"`、`registerMessage(` 计 1、`PLAY_TO_SERVER` 计 1。

## 3 设计（定死）
### P1 整船地形列缓存（服务端主线程）
- 新顶层类 `vehicle/wheel/WheelColumnCache`（纯 Java，实现 `WheelHeightProbe`，持有底层探针）：开放寻址表，容量 ≥ 2048，键 = (⌊x⌋, ⌊z⌋, ⌊yTop⌋, ⌊yBottom⌋)，值 = 底层 `top` 结果（含 NaN）。装载达 3/4 整表清空再插；清空用代次戳（`int[] stamp` + 当前代次），不 `Arrays.fill`。
- 每船一份，挂在 `VsWheelInducer`（只在服务端主线程读写，物理线程不碰）：`columnCache(Level, gameTime, terrainEpoch)` 在 level / gameTime / terrainEpoch 任一变了时换代清空；level 变时底层 `WheelLevelProbe` 随之重建。
- `WheelBlockEntityBase.groundProbe` 用已绑定的 `boundInducer()`（`:126` 已绑）返回整船缓存；`TrackBlockEntity.groundProbe` 里的 `new WheelColumnMemo(super.groundProbe(...))` 换成同一份整船缓存，链条层（`TrackChainProbe.wrap`）照旧包在缓存外面。`DeckGroundSampler` 不动。
- 明确不做：整排一条条带再切片（会改条带两端的台阶辅助，结果不再逐位相同）；删 `WheelColumnMemo`。

### P2 客户端环带按 tick 求解、每帧插值
- 新顶层类 `vehicle/wheel/TrackLoopCache`（纯 Java：只依赖 `TrackLoop` / `TrackPose` / `WheelKind`，入参基本类型数组；加进 `test_track_sim.py` 的 PURE），带 `solves()` 计数。实例是 `TrackBlockEntity` 的客户端 transient 字段（排尾格，随 BE 卸载消失，不加静态表）；`TrackRenderer` 只负责采集输入、调缓存。
- 内容：A = 上一 tick 的环带（各格 us 用 partial 0），B = 这一 tick 的（partial 1），各带算它用的全部输入（kind、n、us[]、dy / dz、liftF / liftR、lost[]、goneF / goneR）。
- 规则：新 tick → 只算新 B，旧 B 变 A；partial-0 输入 ≠ 旧 B 输入（首帧 / BE 重建）→ A 也重算；A、B 的 kind / n / dy / dz / lost / goneF / goneR 任一不同 → 丢 A、只用 B、不插值；A、B 输入全同 → 只用 B。
- 每帧：A、B 各按自己的 `dist`（同一个 `renderPhase`，`TrackPlates.distance(loop, …)`）`links` 一次，按 partialTick 线性插值 linkY / linkZ，linkRot 按最短弧；`loop.rest`（lostRestPx）也 A / B 插值；`TrackChainClient`：`chain.step` 每帧仍只一次，`apply` 在 A、B 上各做一次再插值（`apply` 不写状态，`TrackChain.java:148` vs `:113-118`）。A == B 只摆一次。`sag` / `breakAt` 照旧作用在插值后的数组上；断带走 `TrackUnwindView` 的路径不变。
- 精度门超差时：先改按弧长参数插值，或 |Δus| 超阈值时回退为本帧精确重算；不许放宽 0.1 px / 0.5°；仍超差在卡上申请升档。
- 明确不做：降精度 / 远处降级、改 GeckoLib 画法（第 4 项另卡）。

### P3 每船批量视觉同步（S2C）
- 新包 `network/WheelVisualsPacket`（S2C，`FriendlyByteBuf` 薄壳），履带通道 id 3，`TrackNetwork` 协议 4 → 5，注释照现有格式记一行。量化 / 编码放纯 Java 辅助类 `network/WheelVisualsCodec`（操作 `java.nio.ByteBuffer`，可离线往返单测）。
- 服务端：`syncVisuals` 的判定、阈值、`SYNC_MIN_TICKS`、`SYNC_HEARTBEAT_TICKS` 一律不变，只把 `sendData()` 换成往本 tick 批里加一条。进批调用点（初稿，执行者核实后写进结果段）：`WheelBlockEntityBase:395`、`TrackBlockEntity:478`（变速箱）、`:1277`（液气）。保持 `sendData` 的事件类：`WheelBlockEntityBase:120 / 232 / 265 / 493 / 508`，`TrackBlockEntity:235 / 573-575 / 668 / 678 / 696 / 847 / 932 / 997 / 1128 / 1134 / 1180 / 1195 / 1215 / 1239 / 1247 / 1316`（`:120 / :265` 是不在船上的收放 / 加长，本卡明确不进批）。
- 批：顶层事件类在 `TickEvent.ServerTickEvent` END 按 (维度, 区块) 分组，每组一个包，`PacketDistributor.TRACKING_CHUNK`；区块用 `getChunkNow`，取不到就丢这一条（心跳会补）。停服清空静态批。
- 编码（每条）：pos (long) + flags（contact / wantDown / shifting / 各可选段在不在）+ comp (short, 0.1 mm) + steer (short, 1e-4 rad) + roll (short, 0.01 m/s，饱和)；可选段按 flags：收放 GearPos / GearDoor（byte / 255）、加长 StrutExtNow（short, 1 mm）、液气 hydroNow（short, 1 mm）、变速箱 engine / load（byte / 255）+ gear（byte，可负）、**排尾格板相位 phase（float，= `plates.phase()`，仅 `isLeader() && plates != null`）**。`TrackPlateDmg` 仍走事件。量化误差 < 对应同步阈值的 1/10。解码上限每包 ≤ 256 条，越界丢包并记一次日志。
- 客户端：主线程 `enqueueWork`，按 pos 取已加载的 `WheelBlockEntityBase`（不加载区块，不在就丢），调与 `read(tag, true)` 同一个抽出来的赋值方法（NBT 路径与包路径共用）。语义照现状写死：首包（`clientSynced == false`）硬设 ext / gear，之后 ext 差 > 0.5 才硬设、gear `correctToward(g, d, 0.3)`（`WheelBlockEntityBase:589-603`）；板相位走与 `read` 同一条 `phaseSync`。`write(tag, true)` 照旧带全部字段（进视距 / 区块重载的首包仍是整份 NBT）。
- 兼容：协议 5 → 双端同 jar（`AGENTS_DEV_ENV.md`）。`workspace.py` 的 `protocol_tokens`（`:185-192`）加履带通道一行。

## 4 验收（不许删改；要改先在卡上申请）
P1
- [ ] `WheelColumnCache` 单测：随机地形 + 随机采样序列（含 NaN、不同 y 范围、装载到 3/4 清空、换代），经缓存与直调底层逐值相同。
- [ ] 回归计数：离线按游戏同式复现一 tick 的全部采样——车身水平、平地 + 1 格台阶、2 排 × 10 格履带车，及 3 轮飞机、4 轮车——底层列扫描次数前 / 后；履带 ≥ 4 倍下降（旧接法不过此门）。
- [ ] 车轮类 7 个仿真（vs_wheel / landing_gear / car_tire / deck_wheel / emals / arrest / track 全量）与基线逐条同值（含 `memoDiff`）。
- [ ] 缓存只在服务端主线程读写（代码可查）。

P2
- [ ] 精度：仿真录下的压缩序列（平衡肘过台阶、kerb、ramp 各一条，轻重两种，60 / 144 FPS）逐帧对比"每帧精确 `TrackLoop.of`"与新式：每块板位置差 ≤ 0.1 px、转角差 ≤ 0.5°；输入不变时差 0。
- [ ] 回归计数（完好履带，断带路径除外）：输入不变时每帧 `TrackLoop.of` 0 次（旧式每帧 1 次，不过此门）；行驶稳态每 tick ≤ 1 次，首帧 / 拓扑变化 ≤ 2 次。
- [ ] 离线计时（纯类）：8 / 12 格轻重，旧式（每帧 of + links）vs 新式（命中帧 links × 2 + 插值；新 tick 帧加 of × 1），60 / 144 FPS 与静止。
- [ ] `test_track_assets` 全过、不放宽已有检查；`art/track/animcheck.py` 不受影响。

P3
- [ ] 协议 5、id 3 S2C、注释；`test_track_assets.py:924` 改为 `"5"`、`registerMessage(` 计 2、`PLAY_TO_SERVER` / `PLAY_TO_CLIENT` 各 1（只改值不删）；`workspace.py` protocol_tokens 加履带通道。
- [ ] `WheelVisualsCodec` 往返单测（量化误差 < 阈值 1/10，越界饱和，> 256 条拒绝）。
- [ ] 回归（包数）：同一段录制（履带车 10 s 颠簸行驶 + 飞机着陆），旧路径口径 = 每次 `sendData` 一个 `ClientboundBlockEntityDataPacket` + 每 tick 每 section 一个 `SectionBlocksUpdate`（`sendBlockUpdated → blockChanged`，tick 末合并），新路径 = 每 tick 每区块一个批包；履带车旧包数 > 新 5 倍；飞机旧 ≥ 新 1.5 倍且新 ≤ 旧。字节：旧路径用 Python 按 NBT 二进制格式与真实键名计（Create 父类字段按 0 计下界），与新包字节对照列表。
- [ ] 高频同步全部走批（`syncVisuals` + 变速箱 + 液气 + 排尾格相位），事件同步不变：调用点清单（文件:行号）写进结果段。
- [ ] 客户端赋值与 NBT 路径共用一个方法（含 `clientSynced` / ext / gear / `phaseSync` 语义）；首包仍是整份 NBT。

全部
- [ ] 新类都是顶层类；无吞异常；新增静态状态停服清理。
- [ ] 全源码 javac 与基线逐文件比无新增错误。配方：`$S/jdk/*/bin/javac -J-Dfile.encoding=UTF-8 -nowarn -proc:none -encoding UTF-8 -Xmaxerrs 100000 -cp "$(cat $S/mcenv/cp.txt)"`（`S=/tmp/claude-0/-home-user-radaraddon/cd10e8e8-7709-5003-8ccb-aa0d235e46fb/scratchpad`，`LC_ALL=C.UTF-8`，`@` 全部 `src/main/java/**/*.java`），基线 `integrate-20261014@bd547ad0` = 3681 错；拿不到类路径就写"未做"，不得报编译通过。
- [ ] `python tools/ai/workspace.py check` 过；不构建 jar、不部署。
- [ ] 游戏内检查项（交整合卡）：坦克 / 飞机 / 汽车的减震、转向、轮转、液气、换挡声、履带板走动与改前一致；多人下另一玩家看到的一致；进视距 / 重进区块不跳；视野里几辆坦克时帧时间（F3 / spark）对比。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`feat/wheel-perf-p3` HEAD（P3；提交号见执行者回报）
- [x] 编译通过（P3：全源码 javac 3681 错 = 基线，命令 / 结果见 P3 结果段）
- [x] 相关测试全跑，各自通过数；失败照实写（P3：见 P3 结果段；按船分组后 5 倍门所有摆放都过）
- [x] 回归测试在旧代码上失败（P3：旧代码 FAILED 15 / 19，见 P3 结果段）
- [x] 无吞异常；新增静态状态在停服 / 换存档时清理（P3）
- [x] 协议 / 存档键 / 注册 ID：P3 履带通道协议 4 → 5、加 id 3；其余未改
- [x] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）：P3 无冲突
- [x] 没有违反相关技术卡的不变量（P3：技术卡索引无车轮 / 同步命中项；遵守 network-capacity 的新功能走独立通道、检查解码上限、升协议）

## 6 结果（执行者填，各分项一段）

### P3 结果
执行：Claude Sonnet 5.5 / 高；分支 `feat/wheel-perf-p3`（基线 309149d7）。不构建 jar、不部署。

**改了什么**
- 新类（全顶层）：`network/WheelVisualEntry`（纯数据）、`network/WheelVisualsCodec`（纯 Java，`ByteBuffer`，量化 / 编解码 / 上限 256）、`network/WheelVisualsPacket`（S2C 薄壳）、`vehicle/wheel/WheelVisualBatch`（服务端批：`ServerTickEvent` END flush；**按船分组**（见下"裁定"）：船上的格按（维度，船 id）一组，接收者 = 该船各条目所在区块的 `chunkMap.getPlayers(chunkPos, false)` 并集，每人一包 `PacketDistributor.PLAYER`；不在船上的格按（维度，区块）一组 `TRACKING_CHUNK`；`getChunkNow` 取不到的区块丢这条、超 256 切包、停服清空）、`client/WheelVisualsClient`（主线程按已加载客户端区块 / 已有方块实体查，`ChunkStatus.FULL, false` + `EntityCreationType.CHECK`，不加载区块、不创建 BE）。
- 协议：`TrackNetwork` 4 → 5，加 id 3 = `WheelVisualsPacket`（`PLAY_TO_CLIENT`），类注释记了"协议 5"一行；主通道不动。
- 服务端：`syncVisuals` 的判定 / 阈值 / `SYNC_MIN_TICKS = 2` / `SYNC_HEARTBEAT_TICKS = 40`、变速箱（≥5 tick，0.06 / 0.15）、液气（0.03）一字未改，只把 `sendData()` 换成 `queueVisualSync()`（登记进本 tick 的批；登记不上才退回 `sendData`）。批里存方块实体本身，flush 时才取值（与原来 `sendData` 在广播时才序列化同口径；同格一 tick 登记几次只发一条）。排尾格的板相位随它的任一进批条目走（`fillTrackVisuals`：`isLeader() && plates != null`）。
- 客户端：从 `read(tag, true)` 抽出 `applyClientVisuals`（`clientSynced` 首包硬设 ext / gear、之后 ext 差 > 0.5 才硬设、gear `correctToward(g, d, 0.3)`、`clientSynced = true`、wantDown / visComp / visSteer / visRoll / visContact）；NBT 路径和批包路径（`applyVisualEntry`）同调它。履带格的三段（液气 `setHydroNow`、变速箱 `applyClientGearbox`、相位 `acceptPhase` → `phaseSync`）同样 NBT 与批包共用。`write(tag, true)` 照旧带全部字段，首包 / 区块重载仍是整份 NBT。
- 工具：`test_track_assets.py:924` 协议锁改 `"5"`、`registerMessage(` 计 2、`PLAY_TO_SERVER` 1、`PLAY_TO_CLIENT` 1（只改值 + 补 id 3 一项，没删检查）；`workspace.py` `protocol_tokens` 加 `track`（`context` 现在打 `track=5`）；新 `tools/ai/test_wheel_visuals_batch.py`（43 项）。
- 编码（每条）：long pos + flags 字节 + comp short（0.1 mm）+ steer short（1e-4 rad）+ roll short（0.01 m/s，饱和）；按 flags 的可选段：gear / door 各 1 字节（/255）、ext short（1 mm）、hydro short（1 mm）、变速箱 engine / load 各 1 字节（/255）+ 档位 byte、板相位 float。普通履带格 17 B、排尾格 24 B、起落架轮 19 B；包头 u16 条数。

**审查裁定（协调会话，已采纳）**
1. 批改成**按船分组**（卡的"按区块"是卡作者的设计错误，5 倍门按原样、所有摆放都要过）：船上的格用 `boundShipId()`（flush 时取）；接收者 = 该船各条目所在（`getChunkNow` 非空）区块的追踪者并集，每人一包，跨条目可能是超集，客户端对没有的方块实体直接丢；不在船上的格仍按区块 + `TRACKING_CHUNK`。原因（代码注释里也写了）：旧 `sendData` 发给每个区块各自的追踪者，VS 给船的各船坞区块补的就是这艘船的观察者。
2. 批准的补充：排尾格展开断带链条（`unwind != null`）时 `queueVisualSync` 退回整份 `sendData`（客户端靠 `TrackUnwindData` 跟铺板）；`WheelVisualBatch.add` 登记不上退回 `sendData`；条目 flush 时才取值、同格同 tick 合并；超 256 条切包。

**调用点清单（文件:行，改后行号；括号内是卡初稿里的旧行号）**
- 进批（3 处）：`WheelBlockEntityBase:396`（`syncVisuals`，旧 395）、`TrackBlockEntity:530`（`syncGearbox`，旧 478）、`TrackBlockEntity:1329`（`stepHydro`，旧 1277）；排尾格板相位随排尾格的条目走（`TrackBlockEntity.fillTrackVisuals`）。
- 仍 `sendData`（事件类，没动）：`WheelBlockEntityBase` 121 / 233 / 266 / 527 / 542（旧 120 / 232 / 265 / 493 / 508；121、266 是不在船上的加长 / 收放，明确不进批）；`TrackBlockEntity` 236 / 625 / 627 / 720 / 730 / 748 / 899 / 984 / 1049 / 1180 / 1186 / 1232 / 1247 / 1267 / 1291 / 1299 / 1368（旧 235 / 573 / 575 / 668 / 678 / 696 / 847 / 932 / 997 / 1128 / 1134 / 1180 / 1195 / 1215 / 1239 / 1247 / 1316，共 17 行，卡写的 16 个位置里 573-575 是两行）。
- 退路（不是事件）：`WheelBlockEntityBase:404`（`queueVisualSync` 登记不上）、`TrackBlockEntity:455`（展开断带，见上）。
- `test_wheel_visuals_batch.py` 把这两份清单（5 + 17）当契约检查：多一处少一处都会红。

**包数 / 字节（`test_wheel_visuals_batch.py`，同一份判定喂两条路径）**
方法：履带车 = `TrackSimProbe` 在颠簸路上（每 8 m 一道 2 m 宽的 0.25 / 0.125 m 横坎，6 m/s，4-6 s 两侧转速差 ±8% 的小转弯）开 10 s（200 个 20 Hz tick；先 1 s 预热同步状态）；飞机 = `GearSimProbe` 20 t、下沉 3.0 m/s、40 m/s 接地、1 s 后满刹到停（198 tick）。逐 tick 按源码同式（阈值字面量由测试核对没变）复现每格的 `syncVisuals` / `syncGearbox` 判定；同一批判定分别数旧路径（每 tick 每个不同的发同步的格 1 个 `ClientboundBlockEntityDataPacket` + 每 tick 每有变动的 section 1 个方块更新包；同格同 tick 的多次 `sendData` 在 `blockChanged` 的 ShortSet 里合并，所以比"每次调用一个"保守；按卡的"每次调用"口径算见"卡口径最差"列）和新路径（每 tick 每船 1 个批包，一个观察者；包数与观察者人数无关，旧新两条路径对每个观察者各发一份）。车体在区块网格里摆放不同旧路径的 section 包数不同，256 种摆放（x、z 各 0..15）全算。

| 场景 | tick | 视觉同步 / 变速箱同步 | 旧 BE 包 | 旧 section 包（均值） | 旧合计 | 新批包 | 旧 / 新：256 摆放均值 / **最差** | 卡口径最差 | 旧字节 | 新字节 | 字节比 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 履带 2×5 格（轻，8 t） | 200 | 827 / 60 | 864 | 255.5 | 1119.5 | 190 | 5.89 / **5.55** | 5.67 | 464 779 | 20 378 | 22.8 |
| 履带 2×6 格（重，30 t） | 200 | 947 / 68 | 981 | 280.3 | 1261.3 | 189 | 6.67 / **6.19** | 6.37 | 526 397 | 22 368 | 23.5 |
| 履带 2×10 格（重，60 t） | 200 | 1439 / 78 | 1491 | 343.0 | 1834.0 | 198 | 9.26 / **8.53** | 8.66 | 794 177 | 31 270 | 25.4 |
| 飞机 3 轮 | 198 | 223 / 0 | 223 | 132.1 | 355.1 | 85 | 4.18 / **3.62** | 3.62 | 59 071 | 6 107 | 9.7 |

（"旧 / 新"= (旧 BE + 旧 section) / 新批包，逐摆放比值取均值 / 最差。上一版"按区块分组"的同口径数字：履带 4.75 / 4.99 / 6.05（最差 2.49 / 2.60 / 3.13）、飞机 2.90（最差 2.00），测试里仍列为参考。）
- 字节：旧 = 包号 + 帧长 + 坐标 + BE 类型 + 源码 `write()` 里的真实键名按 NBT 二进制格式（履带普通格 507 B / 28 键、排尾格 552 B / 30 键、起落架 242 B / 15 键；Create 父类字段按 0 计 = 下界）+ section / 方块更新包（单变动 13 B，多变动 8 + 条数 + 4 B/条）；新 = 帧长 + 包号 + 通道名 + 编号字节 + u16 + 条目。字节比 8-23 倍（最差摆放：履带 16-19 倍、飞机 6.5 倍）。
- **履带车 > 5 倍**：256 种摆放**全部**过（最差 5.55 / 6.19 / 8.53，均值 5.89 / 6.67 / 9.26）；2×5 轻车最差只有 5.55，余量不大（每 tick 约 4.5 个格发同步）。"同步包数降一个数量级"仍没达到（最好 9 倍）。
- **飞机 ≥ 1.5 倍且新 ≤ 旧**：256 种摆放全部过（最差 3.62 倍；新 ≤ 旧每种摆放都成立）。
- 字节比 9.6-25 倍（最差摆放：履带 22.8-25.4、飞机 9.6）。

**测试数（本地：Python 3.13 / 仿真用系统 JDK 21 编译运行；全源码 javac 用卡配方里的 JDK 17）**
- `test_wheel_visuals_batch.py`：44 / 44 通过（源码契约 19；`WheelVisualsCodec` 往返 15：2000 包 × ≤256 条随机，量化最大误差 comp 5e-5 / steer 5e-5 / roll 0.005 / gear 0.00196 / ext 5e-4 / hydro 5e-4 / engine 0.00196 / load 0.00196，均 < 各阈值 1/10；饱和 comp ±3.2767、roll ±327.67 等；NaN / Inf 编 0；257 / 1000 / 65535 条解码拒绝、截断 / 空包拒绝、256 条接受、编码 257 条抛异常；包数 / 字节 10）。
- `test_track_assets.py`：618 / 618。`test_track_sim.py --jobs 3`：FAILED 47 / 9974，47 条 FAIL 行与基线逐条相同（排序后 diff 为空）。六个车轮仿真：`vs_wheel_sim` 116、`landing_gear_sim` 302、`car_tire_sim` 350、`deck_wheel_sim` 40、`emals_sim` 217、`arrest_sim` 114 项全过。`workspace.py check` PASS。（以上全部在按船分组改完后重跑。）
- 新测试在旧代码（`origin/feat/wheel-perf` 的 network / vehicle/wheel / client 目录，`--src`）上 FAILED 16 / 20（协议、批、共用赋值、顶层类等；编解码类不存在所以往返与包数回归没法跑）。
- 全源码 javac（卡的配方，`LC_ALL=C.UTF-8`，4978 个文件，类路径含 Forge 47.2.0 mapped jar，`PacketDistributor` / `NetworkEvent` / `TickEvent` / `ChunkStatus` 都解析）：3681 错 = 基线 3681，按（文件，消息）多重集合与基线 `jc_integ-base.log` 完全相同；新增 / 改动文件 0 错（首轮 3682：`WheelVisualsClient` 里多余的 `instanceof LevelChunk` 模式，已修）。`git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突。

**编译通过 / 仿真已跑 / 运行待验**
- 编译通过：全源码 javac 与基线逐文件无新增错（没有 CBC jar，整包构建交 Grok）。
- 仿真已跑：编解码往返、包数 / 字节回归（用仿真物理结果 + 源码同式判定数包，不是真实网络）、上面各车轮仿真。
- 运行待验（交整合卡）：真实多人下另一玩家看到的减震 / 转向 / 轮转 / 液气 / 换挡声 / 履带板走动与改前一致；进视距 / 重进区块不跳；按船分组下 `chunkMap.getPlayers` 并集对 VS 船观察者的覆盖（旧 `sendData` 走同一条 `ChunkMap.getPlayers`，但没实机验；一个船的各区块观察者不同时是超集，客户端丢没有的 BE）；几辆坦克视野内的帧时间 / 带宽。

**语义风险（请审查者看）**
- 量化：visComp 等旧路径是 float（≈1e-7），现在 comp 0.1 mm、steer 1e-4 rad、roll 0.01 m/s、gear / door / engine / load 1/255、ext / hydro 1 mm；全部 < 阈值 1/10，客户端平滑（`dispComp` 追 `visComp` 等）不受影响。液气到位那一包 hydroNow 与目标最多差 0.5 mm（之后任何整份 NBT 会拿回精确值）。
- 时序：旧 `sendData` 在下一 tick 开头的区块广播时发出，批包在本 tick 的 `ServerTickEvent` END 发出，早 0-1 tick；按船分组后同 tick 内各玩家收到的是同一份条目；同 tick 内先后到达的整份 NBT 与批包都含终态，顺序不影响结果。
- 批包先于首包 NBT 到的格会被当首包（`clientSynced == false` → 硬设 ext / gear）；批包没带的段（弹射器状态、`TrackPlateDmg` 等）只由事件类 NBT 更新，批包不碰。客户端区块 / BE 还没有的条目直接丢（心跳 ≤ 40 tick 补）。
- 旧路径每次高频 NBT 顺带刷新的 Create 父类字段、`TrackRepairDone/Need`、`TrackUnwindData` 等不再随批更新；它们的变化点都有自己的事件类 `sendData`（已查：修理进度 `repairTick`、受损、断带状态变化），展开断带期间走上面的退路。
- 批里存方块实体引用，tick 末清空，flush 时跳过已 `isRemoved()` / 换了世界的；停服（`ServerStoppedEvent`）清空。`WheelVisualsPacket.warned` 是"丢包只记一次日志"的进程内标志，不是世界状态，不随停服重置。

## 7 风险与未知
- P1：同一 tick 内被别处改掉的方块，后面的格最多晚 1 tick 看到（碾墙走 `terrainEpoch` 立刻失效；物理线程本来就晚 1 tick 拿条带）。车身俯仰时各格 ⌊yTop⌋ 不同，共用倍数低于水平时。
- P3：旧客户端连新服务端会被 Forge 按协议拒绝（双端同 jar）；包丢在未加载区块由心跳补，最长 40 tick。`repairLast` 客户端无使用，批化不影响修理 HUD。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
（待审）
