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
- [x] 精度：仿真录下的压缩序列（平衡肘过台阶、kerb、ramp 各一条，轻重两种，60 / 144 FPS）逐帧对比"每帧精确 `TrackLoop.of`"与新式：每块板位置差 ≤ 0.1 px、转角差 ≤ 0.5°；输入不变时差 0。
- [x] 回归计数（完好履带，断带路径除外）：输入不变时每帧 `TrackLoop.of` 0 次（旧式每帧 1 次，不过此门）；行驶稳态每 tick ≤ 1 次，首帧 / 拓扑变化 ≤ 2 次。
- [x] 离线计时（纯类）：8 / 12 格轻重，旧式（每帧 of + links）vs 新式（命中帧 links × 2 + 插值；新 tick 帧加 of × 1），60 / 144 FPS 与静止。
- [x] `test_track_assets` 全过、不放宽已有检查；`art/track/animcheck.py` 不受影响。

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
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服 / 换存档时清理
- [ ] 协议 / 存档键 / 注册 ID：P3 履带通道协议 4 → 5、加 id 3；其余未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填，各分项一段）

### P2 结果（Claude Sonnet 5.5 / 中，分支 `feat/wheel-perf-p2`，基线 309149d7）
**改了什么**：新顶层纯类 `vehicle/wheel/TrackLoopCache`（只依赖 TrackLoop / TrackPose / WheelKind，入参基本类型数组，`solves()` 计数，无静态表、无嵌套类，进 `test_track_sim.py` PURE）；`TrackBlockEntity` 加客户端 `transient` 字段 `loopCache` + `loopCache()` + `tickLift(now)`（直接取 tick 末的 `dispComp / prevComp`，不在 partial 1 处插值：上一 tick 的 B 与这一 tick 的 A 输入才逐位相同，缓存认得出"新 tick"）；`TrackRenderer.layoutLoop` 完好履带走缓存：B 与 A 各按自己的 `dist`（同一个 `renderPhase`）`links`，B、A 各做一次 `TrackChainClient`（`apply` 带 `chain.step`，新增 `reapply` 不推进状态，`step` 每帧仍只一次），再按 partialTick 线性插值 y / z、转角最短弧；`loop.rest` 在求解时一并算好 A / B 插值；块数 `linkCount` 也缓存（原来每帧再求一次静载环带）。断带（`breakCell >= 0`）与 TrackUnwindView 路径不变（每帧精确 `TrackLoop.of`）。`TrackLoop` 几何、`TrackPlates` 一行未动。重算规则按卡：输入逐位比较（不看 tick 号，输入只在 tick 之间变，等价"新 tick"）——partial 0 输入 = 旧 B 输入 → 旧 B 变 A、只求新 B；输入全同 → A、B 共用同一个环带对象、只摆一次；首帧 / 不等 → A 也求；kind / n / dy / dz / lost / goneF / goneR 任一 A≠B → 不插值只用 B。
**精度门超差，按卡规则加了回退**：纯线性插值在仿真序列上最大差 1.36 px / 16.1°（减震一 tick 变化 > 0.2 px 时环带的峰点切换）；卡规则第二条：一 tick 内某格减震变化 `|Δus| > JUMP_PX = 0.05 px` → 本帧回精确 `TrackLoop.of`（`cache.exact()`，不动 A / B；0.1 px 阈值在更大语料上转角 0.681° 超 0.5°，故取 0.05，留 8 倍余量）。没有放宽 0.1 px / 0.5°。**代价要看清**：这是回退，不是消除——仿真原始压缩序列里 39.7% 的帧（11411 / 28728）、过游戏客户端显示滤波后 37.0% 的帧走精确重算，那些帧耗时 = 旧式（颠簸路面实测 1.0x，不更慢也不更快）；收益在平稳行驶 / 静止（见计时）。若审查者要颠簸路面也省，需要另一种算法（环带峰点切换处的局部重算 / 弧长参数化，我没试出更省的不改架构的办法），请定是否升档。
**精度（`tools/ai/test_track_loop_cache.py`，生产纯类 + 仿真台架 `TrackSimProbe` 录压缩：平衡肘过 1 格台阶 `bogieStep`、路肩 `kerb`、30° 坡 `ramp`，另加 3 m/s 台阶 `step`、楼梯坡 `stairs`；轻 / 重履带；游戏 20 tick/s 取样，60 / 144 FPS 渲染；原始序列 + 过 `clientTick` 显示滤波两版；逐帧对比"每帧精确 `TrackLoop.of + links`"）**：48 条序列 × 帧率，最大位置差 0.0086 px（重 ramp 60 FPS），最大转角差 0.0635°（轻 kerb 60 FPS）；逐条：bogieStep 重 0.0083 px / 0.061°、轻 0.0043 / 0.046°；kerb 重 0.0085 / 0.063°、轻 0.0039 / 0.064°；ramp 重 0.0086 / 0.061°、轻 0.0035 / 0.050°；step 重 0.0020 / 0.014°、轻 0.0031 / 0.041°；stairs 重 0.0062 / 0.044°、轻 0.0035 / 0.050°（全表 `--verbose`）。输入不变（静置 200 tick，60 / 144 FPS，轻 / 重）差恰为 0.0 px / 0.0°。
**回归计数**（缓存自己的计数，旧式 = 每帧 1 次）：输入不变 1426 帧共求解 1 次（首帧，A == B 共用），旧式 1426 次；行驶稳态（走缓存的 tick）每 tick ≤ 1 次；回退帧每帧恰 1 次精确；回退 tick 之后接回缓存那 tick ≤ 2 次；首帧（A ≠ B）2 次；同 tick 再来 0；打坏负重轮 / 端轮掉了 / 端轮偏移变了各 2 次（偏移变了另有块数静载环带 1 次）。**口径说明**：卡上"旧式每帧 1 次"只数了 `TrackLoop.of`；旧式实际每帧还有 `TrackLoop.linkCount` 内部再 `of` 一次静载环带（共 2 次），新式把块数缓存（`countSolves()`，只在首帧 / kind·格数·端轮偏移变了时 1 次），所以首帧 / 拓扑变化的"≤ 2"不含这一次静载环带，含的话首帧最多 3 次。
**离线计时**（纯类，JDK 17，每帧平均 µs，旧 = 每帧 of + links，新 = 缓存 update + links × 1~2 + 插值 + 新 tick 的 of × 1；平地稳态 = 每 tick 减震变 < 0.05 px；颠簸 = 每 tick 都超阈值）：8 格轻 60 / 144 FPS 旧 40.9 / 40.3 → 新 32.5 / 26.2，静止 27.0 → 9.2；8 格重 38.2 / 37.9 → 34.3 / 28.5，静止 28.9 → 10.5；12 格轻 73.1 / 72.9 → 53.6 / 42.1，静止 46.7 → 14.2；12 格重 66.8 / 67.0 → 53.9 / 44.3，静止 48.7 → 15.6；颠簸路面（全回退）8 格 95–102 → 95–103、12 格 177–186 → 177–187（1.0x）。稳态加速比 1.1–1.7x、静止 2.7–3.3x，达不到卡头"12 格 ≈ 200 µs"那个量级的省法（那是颠簸时的环带形状，颠簸时我们回退了）。
**测试数**：`test_track_loop_cache.py` 359 gates 全过（精度 / 回归计数 / 拓扑 / 静态接线）；旧式每帧 1 次在 `static_*` 的"过不了 0 次门"断言里显式对照；`test_track_assets` 618/618；`art/track/animcheck.py` OK；`test_track_sim.py --jobs 3` FAILED 47 / 9974，FAIL 行与基线逐行一致（diff 空，同基线 47，与 PURE 加 TrackLoopCache 无关）；`test_track_wheel_debris.py` 233/233；`workspace.py check` PASS。接线字符串检查随新接线改了两处（`test_track_sim.py` 渲染器 apply 行改传 `usLoop`；`test_track_wheel_debris.py` 的 `dist` 行改用 `phase` 变量），断言项数不变。
**编译通过 / 仿真已跑 / 运行待验**：编译通过 = 全源码 javac（`LC_ALL=C.UTF-8`，卡上配方，JDK 17.0.21）基线 `bd547ad0` 3681 错、本分支 3681 错，逐文件比无差异，改动的 4 个源文件（TrackLoopCache / TrackRenderer / TrackChainClient / TrackBlockEntity）0 错（往 TrackRenderer 注入一个错能被报出，确认这些文件确实被解析到方法体）；仿真已跑 = 上面纯 Java 台架（含用 `TrackSimProbe` 录的序列，减震没有液气）；运行待验 = 游戏内：履带板走动 / 过坎过台阶不跳、静止与行驶切换、断带 / 打坏轮 / 端轮掉后画面、进视距首帧、帧时间（F3 / spark）；游戏里实际回退占比未测。
**审查修正（229f2cb6 → 修后提交）**：229f2cb6 里 `layoutLoop` 只分配了 `usA / usB` 没填（我的字符串替换缩进写错静默没生效，离线台架直接喂缓存所以没发现），游戏里缓存环带会按全 0 减震画。已在逐格循环里补 `usA[i] = c == null ? 0.0 : c.tickLift(false); usB[i] = ... tickLift(true)`，`us[i]`（partial）原样未动。回归守卫：`test_track_loop_cache.py` 新增源码契约检查（usA / usB 须在填 `us` 的同一个逐格循环里由 `tickLift(false / true)` 填），在 229f2cb6 的渲染器上失败（`FAIL wiring: usA / usB ...`，FAILED 1 / 362），补后通过；新增台架用例 `ticklift_*`：按 `tickLift` 口径（prev / disp 压缩 + 液气经 `TrackPose.lift`，bogieStep 序列轻 / 重各 220+ 个插值 tick，每 tick 取 4 个 partial）喂缓存，位置差 ≤ 0.0103 px、转角差 ≤ 0.137°，上一 tick 也走缓存的 tick 每 tick 求解 1 次。
**修后重跑**：test_track_loop_cache 362/362（精度最大 0.0086 px / 0.0635°，ticklift 0.0103 px / 0.137°）；test_track_assets 618/618；test_track_sim --jobs 3 FAILED 47 / 9974，FAIL 行与基线一致；wheel_debris 233/233；javac 全源码 3681 = 基线 3681 逐文件无差异；workspace check PASS。
**P2 自检**：
- [ ] 已推送，提交号：见分支 `feat/wheel-perf-p2` HEAD（含本卡的提交即交付提交）
- [x] 编译通过（见上，全源码逐文件比；整包构建交 Grok）
- [x] 相关测试全跑，通过数见上；失败照实写：test_track_sim 47 条 FAIL 为基线既有
- [x] 回归测试在旧代码上失败：旧式每帧 1 次，`test_track_loop_cache.py` `static_*` 显式断言"旧式 N 次过不了 0 次门"，并且逐序列打出旧式求解数 = 帧数（如 bogieStep 重 144 FPS 2146 次 vs 新 131 次 + 533 回退帧）
- [x] 无吞异常；新增静态状态：无（缓存是 BE 的 transient 字段）
- [x] 协议 / 存档键 / 注册 ID：P2 未改
- [ ] 与整合线冲突文件：未做（`merge-tree` 留给审查者）
- [x] 没有违反相关技术卡的不变量：技术卡已查，无

## 7 风险与未知
- P1：同一 tick 内被别处改掉的方块，后面的格最多晚 1 tick 看到（碾墙走 `terrainEpoch` 立刻失效；物理线程本来就晚 1 tick 拿条带）。车身俯仰时各格 ⌊yTop⌋ 不同，共用倍数低于水平时。
- P3：旧客户端连新服务端会被 Forge 按协议拒绝（双端同 jar）；包丢在未加载区块由心跳补，最长 40 tick。`repairLast` 客户端无使用，批化不影响修理 HUD。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
（待审）
