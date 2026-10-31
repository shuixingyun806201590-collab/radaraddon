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
（待审）
