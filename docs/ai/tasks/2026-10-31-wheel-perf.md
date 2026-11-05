# WP-1 车轮 / 履带 / 起落架性能：整船地形列缓存、环带按 tick 求解、每船批量视觉同步、物理线程接触求解

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：已审（Fable 审卡"修后开工"，10 条已改进本卡）→ 进行中
- 来源：用户 10-31「话说我们的履带和起落架和车轮对于瓦尔基里的性能还能再优化吗」→ 回复列 4 项（实测数字见第 2 段）→ 用户「做123」（第 4 项 GeckoLib 逐块画履带板，等游戏内 spark 再定）→ 用户 10-31「影响物理帧数有没有优化呢」→ 协调实测物理线程，加 P4
- 执行：P1 / P2 = Claude Sonnet 5.5 / 中；P3 = Claude Sonnet 5.5 / 高（网络）；P4 = Claude Sonnet 5.5 / 高（VS 物理线程）。协调会话派子 agent，各一个工作树；允许替代：无
- 准入：能推送 GitHub；无 CBC jar → 全源码 javac 与基线逐文件比（配方见第 4 段末）；整包构建交 Grok
- 审查：Claude Opus 5.5 / 最高（协调会话，不是执行会话；P3 碰网络协议）；审卡：Claude Fable 5.1（10-31，修后开工）；专责验收：无
- 基线：`feat/wheel-perf`（= `integrate-20261014@bd547ad0` + 本卡）｜分支 `feat/wheel-perf-p1` / `-p2` / `-p3` / `-p4`，审后 `--no-ff` 进 `integrate-20261014`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关：[车轮](../../../工作经验/lessons/vs-wheels.md)、[履带](../../../工作经验/lessons/tracks.md)、[平衡肘 / 列缓存](../../../工作经验/lessons/track-bogie.md)、[服务端性能](../../../工作经验/lessons/server-perf-patches.md)（不许靠降同步频率 / 删字段省流量）、[网络容量](../../../工作经验/lessons/network-capacity.md)；技术卡已查，无
- 不许碰：求解器与手感数值（`WheelVehicleSolver` / `WheelGround` 算式 / `WheelTuning`；P4 只许做结果逐位相同的提速）；`TrackLoop` 几何（Python / JS 同式）；Registry ID、NBT 键、SavedData；主通道 `RadarAddonNetwork`；TR-5 链条（`TrackUnwind*` / `TrackChainPbd`）；`WheelColumnMemo`（仿真 PURE 与 `memoDiff` 门还在用，保留不删）

## 1 目标与玩家可见结果
画面、手感、声音与改前一致；行驶中的履带车服务端 tick 少扫方块，视野里的履带车客户端每帧少算环带，每辆车的同步包数降一个数量级；VS 物理线程上履带车每步的接触求解变快（结果逐位相同），物理帧数受履带车拖累减轻。

## 2 已证事实（文件:行号；协调 10-31 离线基准，纯类，JDK 17；Fable 审卡核对）
- 每个车轮 / 履带格 BE 每 tick 各采一条地形条带（`WheelBlockEntityBase.java:180-197`，静止 10 tick 一次，`:41`）。`groundProbe` 只在 `serverWheelTick`（`:192`，`:112` isLiveLevel 门）调，物理线程只读 `WheelSpec` 快照（`VsWheelInducer.java:47-48, 298-307`）。标准车轮 `groundProbe` 直接 `new WheelLevelProbe(level)`、没有列缓存（`:319-321`）；履带格每次新建一份 `WheelColumnMemo`（`TrackBlockEntity.java:305`）。
- `WheelLevelProbe.top`（`WheelLevelProbe.java:23-36`）同 tick 内只由 (⌊x⌋, ⌊z⌋, ⌊yTop⌋, max(minBuild, ⌊yBottom⌋)) + hasChunk 决定（碰撞箱空上下文）→ 整船共用缓存与现状逐位相同。`TrackChainProbe` 按真实坐标与 `ramp(lat)` 变（`TrackChainProbe.java:47-59`），必须留在缓存外；`DeckGroundSampler.java:43` 在甲板船坞坐标自建探针，不共享。
- 基准：履带每格每次采样探针调用 157–208 次、条带算式本身 25–32 µs；车身水平时一排 10 格各带自己的列缓存共扫 112 列，整排共用 19 列（6 格：60 vs 15）。标准机轮 20 m/s 每次采样 10.4 µs。
- 客户端 `TrackRenderer.layoutLoop` 每帧每排调 `TrackLoop.of`（`TrackRenderer.java:173`）+ `links`（`:195`）：8 格重型 117 + 19 µs，12 格 ≈ 200 µs；静止也每帧重算。`renderCompression(partial)` = prevComp → dispComp 线性插值（`WheelBlockEntityBase.java:439`）。`dist` 依赖 `loop.length`（`TrackPlates.java:80-82`）。断带路径 `TrackUnwindView.java:114` 每帧经 `unwindLoop` 调 `TrackLoop.of`（`TrackBlockEntity.java:771`），本卡不动。
- 同步：`syncVisuals`（`WheelBlockEntityBase.java:367-396`）压缩 / 转向 / 滚速（m/s，`spinRate = visRoll / radius`，`:424`）/ 收放 / 加长变了就 `sendData()`（Create 整份客户端 NBT），最短 2 tick、心跳 40 tick；履带排尾格变速箱 engine / load / gear 每 ≥ 5 tick（`TrackBlockEntity.java:462-480`），液气 hydroNow 变 > 0.03（`:1275`）。排尾格每次 `sendData` 都带 `TrackBeltPhase` + `TrackPlateDmg`（`:355-358`），客户端据此 `phaseSync` → `follow(…, PHASE_SNAP = 4)`（`:410, :594-603, :145`）；断带时带整份 `TrackUnwindData`（`:345-352`）。
- 旧路径接收者：Create `sendData` → `ChunkHolder.broadcastChanges` → `ChunkMap.getPlayers`，VS TAIL mixin 补船区块观察者（`docs/ai/tasks/2026-10-28-rs1.md:18`、`server-perf-patches.md`）；`PacketDistributor.TRACKING_CHUNK` 走同一 `getPlayers`。
- 物理线程 `WheelVehicleSolver.step`（`VsWheelInducer.applyForces` 每物理步每船一次）：**更正**——原写的 47–74 µs 是没压到地的；2 × 10 格重 / 轻型履带车静止压在平地上 1.80 / 1.59 ms / 步，半压在 1 格台阶上 0.75 ms / 步（60 Hz 物理 = 每辆每秒 45–108 ms 物理线程时间）。JFR：≈ 95% 在 `WheelGround.contactLine` 的二分（`BISECT_STEPS = 18`，`:23`、`:574-577`）→ 每步每格 3 条剖面 × 18 次 `shoeGap`（`:606-670`，外形每 6.25 cm 一个圆，`SHOE_STEP :44`）→ 每圆一次 `closest(s, y, reach)`（`:722-760`，窗口内逐段）+ `heightAt`。每步分配 38 KB（2.3 MB/s / 辆）。协调原型：二分只要符号，碰到第一个压进去的圆就返回（浮点加法单调 → 与取最小后再判逐位同值），落稳散列逐位相同，1.80 → 1.22 ms（重）、1.59 → 1.27 ms（轻）、台阶 0.75 → 0.48 ms。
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

### P4 物理线程接触求解提速（结果逐位相同）
- 范围：`WheelGround` 物理线程热路径（`contactLine` / `contact` / `contactWide` / `shoeGap` / `gap` / `closest` / `heightAt`）。**任何输入下 `WheelContact` 各字段与改前逐位相同**——不改算式、不改二分步数、不改外形圆的取法；物理手感、仿真数值一律不变。
- ① 二分与"是否碰到"只需符号：加 `shoeClear(…, t, travel, jam, tol)`（同 `shoeGap` 的圆序与算式，逐圆判 `!(g + jam >= -tol)` 即返回 false），替换 `:556` 与 `:576` 两处；圆形轮 `gap` 的二分（`:459`）同理。证明写进注释：浮点加法对同一加数单调，`min(g) + jam >= -tol` ⟺ 每圆 `g + jam >= -tol`。
- ② `closest(s, y, from, to)` 精确剪枝：先按原扫描顺序列出窗口内全部线段（含折点段、NaN 断开、两端延长段，端点与原循环逐一相同），再从 s 所在段向两侧展开，某侧线段的水平间隙² > 当前最优距离² 就停；选最优时按（距离², 原扫描序号）取最小（= 原循环"严格小于才换"的先到先得）。`segment` 的算式不动。
- ③ 可选：去掉热路径每次调用的小数组分配（`closest` 的 best / 返回数组等），只许用调用方栈上 / 本次求解自有的缓冲，不许在 `WheelGround`（主线程建、物理线程读、仿真共用）上放可变共享缓冲。做不到逐位相同或线程安全就不做。
- 明确不做：解析求根替代二分、改 `SHOE_STEP` / `BISECT_STEPS`、少算侧剖面——都会改数值，另卡。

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

P4
- [ ] 逐位相同：测试里放一份基线 `WheelGround`（`bd547ad0` 原样，改包名或类名）作对照，随机地形（平地 / 台阶 / 墙 / 坑 / 链条斜边 / 折点）× 随机姿态（含侧倾、俯仰、顶死 jam）× 轻重履带 / 标准轮 / 汽车胎 / 起落架，每次 `contact` 结果各字段逐位相同（≥ 10⁵ 组，含刻意构造的线段等距平局）；回归：把 ① 的判定故意改成"`min` 后再判"以外的错误写法（如 `g < -tol - jam`）时该测试能抓到差异。
- [ ] 车轮类 7 个仿真全量输出与基线逐行相同（不只 FAIL 行；`test_track_sim.py` 用能打出全部指标值的方式比）。
- [ ] 计时（同一台机、同一 JDK，前 / 后）：2 × 10 格重 / 轻履带车静止压平地、半压 1 格台阶、平地 3 m/s 行驶，3 轮飞机着陆滑跑；报 µs / 步与每步分配字节。重型静止平地目标 ≥ 2.5 倍。
- [ ] 线程：没有新的跨线程可变状态（代码可查）。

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

### P1 结果
- 改动：新顶层纯类 `WheelColumnCache`（开放寻址线性探测，容量 2048，装载 3/4 = 1536 条整表清空，代次戳 `int[] stamp`，`nextGeneration()` O(1)，回绕到 0 才真填一次；`scans()` / `hits()` 诊断计数）。`VsWheelInducer.columnCache(level, gameTime, epoch)`（transient 字段，世界变则连同底层 `WheelLevelProbe` 重建，tick / `terrainEpoch` 变则换代）。`WheelBlockEntityBase.groundProbe` 用已绑的 `bound` 返回整船缓存（未绑船退回 `new WheelLevelProbe`）；`TrackBlockEntity.groundProbe` 去掉每次 `new WheelColumnMemo`，`TrackChainProbe.wrap` 仍包在缓存外。`WheelColumnMemo`、`DeckGroundSampler`、求解器与数值未动。新增 `tools/ai/test_wheel_column_cache.py`（24 项）。线程：只在 `serverWheelTick` → `groundProbe` 路径（服务端主线程，`VsPhysics.isLiveLevel` 门内）读写；物理线程只读 `WheelSpec` 快照，不碰缓存。
- 回归计数（每 tick 底层列扫描，40 tick 平均，WheelGround.sample 同参数、3 m/s 前进，旧 = 履带每次采样一份 memo / 其余直调，新 = 整船一份）：重履带 2 排 × 10 格 平地 185.0 → 36.5（5.07×），+1 格台阶 185.0 → 36.5（5.07×）；轻履带 平地 180.0 → 36.0（5.00×），台阶 180.0 → 36.0（5.00×）。3 轮飞机 81.0 → 22.5 / 86.2 → 22.5；4 轮车 128.0 → 29.5 / 148.8 → 29.5（单轮条带内的重复列也被省掉）。履带门 ≥ 4×：新 5.0–5.07× 过；旧接法拿去过同一门（旧 / 旧 = 1.00×）不过（脚本里有此项）。新旧条带高度 / 折点 / 两侧剖面逐位相同（8 组各 3 千–8.7 万个值）。
- 单测：40 万次随机采样（含 12.4 万 NaN、负坐标、不同 y 范围、空范围）缓存与直调逐位相同；清空 260 次、最大装载 1536；同代命中旧值 / 换代见新地形；代次回绕；y 范围不同是不同键。
- 仿真（基线 = 本卡基线未改工作树副本）：vs_wheel 116 / landing_gear 302 / car_tire 350 / deck_wheel 40 / emals 217 / arrest 114 门全过，输出与基线逐字相同；track_sim `--jobs 3` 基线与改后都是 `FAILED 47 / 9974`，FAIL 行 diff 为空（含 memoDiff，未改）；test_track_assets 618/618（基线 618/618；第一次跑 617/618 是 `return new WheelLevelProbe(level);` 字面断言，已改写代码保持该语句，没动测试）、track_crush 154/154、track_wheel_debris 233/233、track_chain 84/84。未把 `WheelColumnCache` 加进 test_track_sim 的 PURE（它不用，免得动 track_sim 输出）；只加进新测试自己的 PURE 清单。
- 全源码 javac（卡内配方，`LC_ALL=C.UTF-8`）：基线 3681 错，改后 3681 错，逐文件错误计数 diff 为空，新增 / 改动的 4 个 java 文件 0 错。`workspace.py check` 过。
- 分级：编译通过（全源码 javac 无新增错，但整体仍有基线的 3681 个缺 CBC 等类路径的错，不是干净编译）；仿真已跑（纯类离线）；运行待验（游戏内未跑：车轮 / 履带 / 起落架手感、碾墙后立即重采、多人）。
- 自检（P1）：
  - [ ] 已推送，提交号：见推送后的提交
  - [x] 编译通过（见上，逐文件比）
  - [x] 相关测试全跑，各自通过数见上；track_sim 47 个失败与基线同
  - [x] 回归测试在旧代码上失败（旧接法过 ≥ 4× 门 = 1.00×，不过）
  - [x] 无吞异常；无新增静态状态（缓存是 inducer 实例 transient 字段，随船卸载）
  - [x] 协议 / 存档键 / 注册 ID：未改
  - [x] 与整合线冲突文件：`git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突
  - [x] 没有违反相关技术卡的不变量（顶层类、FakeLevel 不涉及、扫描仍只读已加载块）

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

### P4 结果
执行：Claude Sonnet 5.5 / 高；分支 `feat/wheel-perf-p4`（基线 `b6964994`）。只改 `WheelGround.java` 一个生产文件，另加冻结基线 `tools/ai/fixtures/wheel_ground_base/WheelGroundBase.java`（`bd547ad0` 原样只改类名，sha256 在测试里锁死）、台架 `tools/ai/wheel_ground_exact/WheelGroundExactProbe.java`、`tools/ai/test_wheel_ground_exact.py`。未碰算式 / `segment` 的数值 / 二分步数 / 外形圆的取法，未碰 P1–P3 文件、交接、lessons。

**改了什么**
- ① `shoeClear(…, jam, tol, nb)`：同 `shoeGap(at == null)` 的圆序与算式，逐圆 `!(g + jam >= -tol)` 即返回 false，换掉 MISS 判（`jam = tol = 0`）与 18 步二分。等价证明（单调、NaN、±∞、±0）写在 Javadoc。圆轮 `gap` 是单值（没有"取最小"），无可提前退出，只受益于 ②。
- ② `closestInto`：原扫描一字不改留作 `scanInto`（剪枝不适用时走它：事件序横坐标不单调 / s、y 非有限 / 窗口越界 / 没有有地面的采样点）。适用时枚举同一串事件（延长点、采样点、折点、NaN 断开），从 s 所在采样格向两侧展开；某侧水平间隙² + 纵向间隙²（y 到整条剖面高度范围 [yLo, yHi]）下界严格大于当前最优（含浮点余量）就停，逐条线段同理跳过（`far`）。右半正序严格小于才换、左半反序 `<=` 才换（`segment` 加 `tieWins` 参数，算式未动），赢家 = 距离²最小者里扫描序最小 = 原先到先得；方向随赢家。
- 同样逐位相同的派生量：构造时算一次 `firstFin / lastFin / ordered / yLo / yHi`（final，`heightAt` 不再每次扫两遍；`withShoe` 与宽度包装用私有拷贝构造沿用，不重算）。
- `shoeClear` 里"必清"捷径：圆心不在地下、且 `cy − yHi − rr + jam` 比 `−tol` 高出浮点余量就不找最近线段（d ≥ cy − yHi）；s / cy 非有限、余量内、地下一律走原算式。这条是台架在 NaN 位姿上抓出过一次真错（改前漏了 s 非有限，已修）。
- ③ 去分配：`closestInto` 的 5 格工作缓冲、轮毂坐标改局部变量；缓冲是 `contactLine` / `contact` 调用内的局部数组，没有任何挂在 `WheelGround` 上的可变共享状态（新增字段全是 final 基本类型）。
- 明确没做：`heightAt` 的"圆心高于最高点即不在地下"捷径（折点外插在病态输入下可超出最高点，无法证逐位相同）；二分"上次失败的圆先判"（目标已达成，不加复杂度）。

**逐位相同**（`python tools/ai/test_wheel_ground_exact.py`，4 JVM，种子固定）：`contact()` 120 025 组（命中 87%、顶死 jam 26 403、带上限外形 73 328；履带轻 / 重 × 前 / 中 / 后 / 单格 × 预设 dy dz，标准轮 / 汽车胎 ×3 / 起落架 ×9 种，平地 / 台阶 / 墙 / 坑（NaN 与深坑）/ 楼梯 / 斜坡 / 链条式山脊 / 方块格 / 侧向台阶，侧倾俯仰、NaN 锚点、NaN travel、坐标 2.8e7）WheelContact 8 个字段全部 `doubleToRawLongBits` 相同；`closest()` 1 285 606 次（整条 / 任意窗口 / reach 窗口；dyadic 坐标造的等距平局，其中先到先得与后到先得结果不同的 62 965 次）、`heightAt` 332 242 次、`shoeClear` 判据 1 225 480 次（含刚好在 ulp 边界上的 jam / tol 构造 735 288 次）、`sample()/withShoe()` 产出的地面 12 714 份（字段与基线逐位相同，派生量与新建一致）——全部 0 差异。真实 `sample()` 地面走回退的只有 39 / 10 163（整条全是坑 = 没有有地面的采样点）。故意写错的版本 16 种全被抓到（`g < -tol - jam`：9 639 处差异，其中 contact 层 44 处；NaN 放行、忘 jam / tol、两种平局写反、停扫 / 跳线段过度剪枝、必清捷径忘 jam / 忘地下 / 忘有限性 / 不留余量、heightAt 算错等）。
**仿真**（基线副本 vs 本分支，`--verbose` 且数值改 `.17g` 全精度，`--dump` 的回放 JSON 逐字节比）：landing_gear / car_tire / deck_wheel / emals / arrest / vs_wheel / track_sim（14 821 行，含 48 条基线原有的 FAIL 行）/ track_assets / track_crush / track_wheel_debris / track_chain 共 11 个全部输出逐行相同，回放 dump 逐字节相同。

**计时**（同机同 JDK 17.0.21，预热 2 遍后取 3 遍均值，只计 `WheelVehicleSolver.step`；竖直积分到落稳后取后 600 步，飞机取 1200 步全程；轨迹散列新旧逐位相同）

| 场景 | 前 µs/步 | 后 µs/步 | 倍数 | 前 B/步 | 后 B/步 |
|---|---|---|---|---|---|
| 2×10 重型静止平地 | 2522 | 463 | 5.4× | 1 032 485 | 83 707 |
| 2×10 轻型静止平地 | 2359 | 498 | 4.7× | 1 038 117 | 83 290 |
| 重型半压 1 格台阶 | 1657 | 362 | 4.6× | 648 381 | 49 611 |
| 轻型半压 1 格台阶 | 1875 | 408 | 4.6× | 653 692 | 59 013 |
| 重型平地 3 m/s | 2548 | 464 | 5.5× | 1 032 485 | 78 598 |
| 轻型平地 3 m/s | 2334 | 491 | 4.8× | 1 043 000 | 83 263 |
| 3 轮飞机着陆滑跑 | 46.7 | 15.6 | 3.0× | 11 042 | 10 174 |

重型静止平地 ≥ 2.5× 目标达成（5.4×）。代价：主线程每格每 tick 的 `sample + withShoe`（三条剖面）11.6 → 13.0 µs（构造里多算派生量，约 +1.4 µs / 格）；`workspace.py check` PASS；全源码 javac 与基线逐文件比：基线 3681 错、本分支 3681 错（248 个文件，逐条错误信息相同，`WheelGround.java` 0 错），新增 0。
**编译 / 仿真 / 运行待验**：编译 = 上述 javac 逐文件比（无 CBC jar，错误来自缺的外部类，与基线同）；仿真 = 离线纯类台架 + 11 个仿真输出逐行同值 + 计时；**运行待验**：游戏内 VS 物理线程上的真实 µs/步（Windows JDK 17 / JIT）与 spark 里履带车对物理帧数的拖累；未构建 jar、未部署。

## 7 风险与未知
- P3 协调定（10-31，看 P3 首版后）：批按船分组（同船各区块追踪者的并集，一船一包，超 256 条拆包），没绑船的照按区块；原卡按区块分组是写卡失误，车跨区块时包数到不了 5 倍。门不改。
- P1：同一 tick 内被别处改掉的方块，后面的格最多晚 1 tick 看到（碾墙走 `terrainEpoch` 立刻失效；物理线程本来就晚 1 tick 拿条带）。车身俯仰时各格 ⌊yTop⌋ 不同，共用倍数低于水平时。
- P3：旧客户端连新服务端会被 Forge 按协议拒绝（双端同 jar）；包丢在未加载区块由心跳补，最长 40 tick。`repairLast` 客户端无使用，批化不影响修理 HUD。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- **P1 通过**（`fb1c74ff`）：`groundProbe` 唯一调用点在 `serverWheelTick`，缓存按船、只在服务端主线程；3/4 装载换代、换 tick / terrainEpoch / 世界清空；`WheelLevelProbe` 只看列 + 整数 y 范围 → 逐位相同（单测 40 万样本）；履带 5.0–5.1 倍少扫。
- **P2 修后合**（`229f2cb6` → `56b700d2`）：首版阻断——`TrackRenderer.layoutLoop` 分配了 `usA` / `usB` 没填，游戏里缓存环带按零减震画；已改为同一逐格循环里由 `tickLift(false / true)` 填，加源码契约检查（在 `229f2cb6` 上 FAILED 1 / 362，修后过）。精度最大 0.0103 px / 0.137°。
- **P3 修后合**（`acc0e442` → `03b1dd8b`）：协调定按船分组（并集收件人）后 5 倍门全部 256 种摆放都过（最差 5.55）；`applyClientVisuals` 与 `read(tag, true)` 共用、首包 / `clientSynced` / ext / gear / 相位语义与原式一致；断带时排尾格回退整份 NBT（客户端跟 `TrackUnwindData`）认可。
- 合并后的树（integrate + P1–P3，协调重跑）：履带全量 47 / 9974 与合并前逐行同；资源 618、碾压 154、甩出轮 233、链 84、列缓存 24、环带缓存 362、批同步 44、车轮 6 个（116 / 302 / 350 / 40 / 217 / 114）全过；全源码 javac 3681 与基线逐文件同；workspace check 过。游戏待验（双端同 jar：履带通道协议 5）。
- **P4 通过**（`4f82e17b`）：只动 `WheelGround`；新字段全是构造时定的 final，查找缓冲由调用方持有，无跨线程可变状态。`shoeClear` 逐圆判符号（浮点加法对同一加数单调），`closestInto` 只剪"必严格更远"的线段、平局按原扫描序先到先得（左半反序 `<=`），不满足前提整段回退原扫描。逐位对照 12 万组 `contact` / 128 万次 `closest`（6.3 万平局）0 差异，16 种故意写错的变体全被抓到；协调另用落稳脚本复核：重 / 轻 / 台阶三场散列与基线逐位同，1.93 → 0.54 ms、2.41 → 0.47 ms、1.22 → 0.46 ms / 步（后台有测试在跑，绝对值偏大）。合并后的树（integrate + P1–P4）：履带全量与合并前逐行同、对照 / 列缓存 / 环带 / 批同步 / 车轮 6 个 / 碾压 / 甩出轮 / 链全过，全源码 javac 3681 逐文件同。游戏待验：VS 物理线程实际每步耗时、多辆坦克时物理帧数。
