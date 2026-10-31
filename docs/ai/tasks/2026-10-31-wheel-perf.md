# WP-1 车轮 / 履带 / 起落架性能：整船地形列缓存、环带按 tick 求解、每船批量视觉同步

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：进行中
- 来源：用户 10-31「话说我们的履带和起落架和车轮对于瓦尔基里的性能还能再优化吗」→ 回复列 4 项（实测数字见第 2 段）→ 用户「做123」（第 4 项 GeckoLib 逐块画履带板，等游戏内 spark 再定）
- 执行：P1 / P2 = Claude Sonnet 5.5 / 中；P3 = Claude Sonnet 5.5 / 高（网络）。协调会话派子 agent，各一个工作树；允许替代：无
- 准入：能推送 GitHub；无 CBC jar → 全源码 javac 与基线逐文件比；整包构建交 Grok
- 审查：Claude Opus 5.5 / 最高（协调会话，不是执行会话；P3 碰网络协议）；审卡：Claude Fable 5.1；专责验收：无
- 基线：`feat/wheel-perf`（= `integrate-20261014@bd547ad0` + 本卡）｜分支 `feat/wheel-perf-p1` / `-p2` / `-p3`，审后 `--no-ff` 进 `integrate-20261014`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关：[车轮](../../../工作经验/lessons/vs-wheels.md)、[履带](../../../工作经验/lessons/tracks.md)、[平衡肘 / 列缓存](../../../工作经验/lessons/track-bogie.md)、[服务端性能](../../../工作经验/lessons/server-perf-patches.md)（不许靠降同步频率 / 删字段省流量）、[网络容量](../../../工作经验/lessons/network-capacity.md)；技术卡已查，无
- 不许碰：求解器与手感数值（`WheelVehicleSolver` / `WheelGround` 算式 / `WheelTuning`）；`TrackLoop` 几何（Python / JS 同式）；Registry ID、NBT 键、SavedData；主通道 `RadarAddonNetwork`；TR-5 链条（`TrackUnwind*` / `TrackChainPbd`）

## 1 目标与玩家可见结果
画面、手感、声音与改前一致；行驶中的履带车服务端 tick 少扫方块，视野里的履带车客户端帧时间下降，每辆车的同步流量降一个数量级。

## 2 已证事实（文件:行号；协调 10-31 离线基准，纯类，JDK 17）
- 每个车轮 / 履带格 BE 每 tick 各采一条地形条带（`WheelBlockEntityBase.java:180-197`，静止 10 tick 一次）。标准车轮 `groundProbe` 直接 `new WheelLevelProbe(level)`、没有列缓存（`:319-321`）；履带格每次新建一份 `WheelColumnMemo`（`TrackBlockEntity.groundProbe`）。
- `WheelLevelProbe.top`（`WheelLevelProbe.java:23-36`）只看方块列 floor(x) / floor(z) 与 floor(yTop) / floor(yBottom)：同一 tick 内同一键结果相同 → 整船共用一份缓存与现状逐位相同。
- 基准：履带每格每次采样探针调用 157–208 次、条带算式本身 25–32 µs；一排 10 格各带自己的列缓存共扫 112 列，整排共用只要 19 列（6 格：60 vs 15）。标准机轮 20 m/s 每次采样 10.4 µs。
- 客户端 `TrackRenderer.layoutLoop` 每帧每排调 `TrackLoop.of`（`TrackRenderer.java:173`）+ `links`（`:195`）：8 格重型 117 + 19 µs，12 格 ≈ 200 µs；静止也每帧重算。`renderCompression(partial)` = prevComp → dispComp 线性插值（`WheelBlockEntityBase.java:439`）。
- 同步：`syncVisuals`（`WheelBlockEntityBase.java:366-396`）压缩 / 转向 / 滚速 / 收放 / 加长变了就 `sendData()`（Create 整份客户端 NBT），最短 2 tick、心跳 40 tick；履带排尾格变速箱 engine / load / gear 每 ≥ 5 tick（`TrackBlockEntity.java:465-479`），液气 hydroNow 变 > 0.03（`:1275`）。排尾格客户端 NBT 带 `TrackPlateDmg`，断带时带整份 `TrackUnwindData`（`:338-352`）。
- 物理线程 `WheelVehicleSolver.step`：坦克 12–20 格 47–74 µs / 次、飞机 3 轮 16 µs —— 本卡不动。
- 履带通道 `radaraddon:track` 协议 4，只有 id 2（C2S 修理，`TrackNetwork.java`）。

## 3 设计（定死）
### P1 整船地形列缓存（服务端主线程）
- 新顶层类 `vehicle/wheel/WheelColumnCache`（纯 Java，实现 `WheelHeightProbe`，包一个底层探针）：开放寻址表，容量 ≥ 2048，满了整表清空（不淘汰错值）；键 = (floor x, floor z, floor yTop, floor yBottom)，值 = 底层 `top` 结果（含 NaN）。
- 每船一份，挂在 `VsWheelInducer`（只在服务端主线程读写，物理线程不碰）：`columnCache(Level, gameTime, terrainEpoch)` 在 level / gameTime / terrainEpoch 任一变了时清空后返回。
- `WheelBlockEntityBase.groundProbe` 改为返回 `ind.columnCache(...)`（底层 = `WheelLevelProbe(level)`）；`TrackBlockEntity.groundProbe` 里的 `new WheelColumnMemo(super.groundProbe(...))` 换成同一份整船缓存，链条层（`TrackChainProbe.wrap`）照旧包在缓存外面、不进缓存。`DeckGroundSampler` 不动。
- 明确不做：整排一条条带再切片（会改条带两端的台阶辅助，结果不再逐位相同）。

### P2 客户端环带按 tick 求解、每帧插值
- 新顶层类 `client/TrackLoopCache`（每个排尾格一份，客户端）：A = 上一 tick 的环带（各格 us 用 partial 0），B = 这一 tick 的（partial 1），连同算它用的全部输入（kind、us[]、dy / dz、liftF / liftR、lost[]、goneF / goneR）。
- 每帧：tick 值输入变了才重算——新 tick 只算新 B，旧 B 变 A；A、B 输入相同 → 只留 B。`links` 在 A、B 上用同一 dist 各摆一次，按 partialTick 线性插值 linkY / linkZ，linkRot 按最短弧；A == B 只摆一次。
- 其余照旧：`loop.rest`（lostRestPx）、`TrackChainClient.apply`（传 B 与本帧插值的 us）、`sag` / `breakAt`、断带走 `TrackUnwindView` 的路径不变。
- 明确不做：降精度 / 远处降级、改 GeckoLib 画法（第 4 项另卡）。

### P3 每船批量视觉同步（S2C）
- 新包 `network/WheelVisualsPacket`（S2C），履带通道 id 3，`TrackNetwork` 协议 4 → 5，注释照现有格式记一行。
- 服务端：`syncVisuals` 的判定、阈值、`SYNC_MIN_TICKS`、`SYNC_HEARTBEAT_TICKS` 一律不变，只把 `sendData()` 换成往本 tick 批里加一条；履带排尾格变速箱（gear / shifting / engine / load）与液气 hydroNow 的周期同步同样改进批（触发条件不变）。事件类同步（损伤、修理、断带状态、端轮调整、外形、平衡肘、液气比例、弹射器状态等）仍走 `sendData`。
- 批：顶层事件类在 `TickEvent.ServerTickEvent` END 按 (维度, 区块) 分组，每组一个包，`PacketDistributor.TRACKING_CHUNK`（与 Create 方块更新同一批接收者）；区块用 `getChunkNow`，取不到就丢这一条（心跳会补）。停服清空静态批。
- 编码：每条 pos (long) + flags (byte) + comp (short, 0.1 mm) + steer (short, 1e-4 rad) + roll (short, 0.01 rad/s，饱和) [+ 收放 / 加长 / 变速箱 / 液气段，按 flags]；量化误差 < 对应同步阈值的 1/10。
- 客户端：主线程 `enqueueWork`，按 pos 取已加载的 `WheelBlockEntityBase`（不加载区块，不在就丢），调与 `read(tag, true)` 同一个抽出来的赋值方法（NBT 路径与包路径共用，客户端插值 / `clientSynced` 语义不变）。`write(tag, true)` 照旧带这些字段（进视距 / 区块重载的首包仍是整份 NBT）。
- 兼容：协议 5 → 双端同 jar（`AGENTS_DEV_ENV.md`）。

## 4 验收（不许删改；要改先在卡上申请）
P1
- [ ] `WheelColumnCache` 单测：随机地形 + 随机采样序列（含 NaN、不同 y 范围、容量满清空），经缓存与直调底层逐值相同。
- [ ] 回归计数：离线按游戏同式复现 2 排 × 10 格履带车 / 3 轮飞机 / 4 轮车一 tick 的全部采样，底层列扫描次数前 / 后；履带 ≥ 4 倍下降（旧接法不过此门）。
- [ ] 车轮类 7 个仿真（vs_wheel / landing_gear / car_tire / deck_wheel / emals / arrest / track 全量）与基线逐条同值。
- [ ] 缓存只在服务端主线程读写（代码可查）。

P2
- [ ] 精度：仿真录下的压缩序列（平衡肘过台阶、kerb、ramp 各一条，轻重两种，60 / 144 FPS）逐帧对比"每帧精确 `TrackLoop.of`"与新式：每块板位置差 ≤ 0.1 px、转角差 ≤ 0.5°；输入不变时差 0。
- [ ] 回归计数：输入不变时每帧 `TrackLoop.of` 调用 0 次（旧式每帧 1 次，不过此门）；行驶时每 tick ≤ 1 次。
- [ ] 计时：8 / 12 格轻重，行驶（每 tick 变）60 / 144 FPS 与静止，每帧耗时前 / 后。
- [ ] `test_track_assets` 全过、不放宽已有检查；`art/track/animcheck.py` 不受影响。

P3
- [ ] 协议 5、id 3 S2C、注释；锁协议的检查只改值不删。
- [ ] 编码 / 解码往返单测（量化误差 < 阈值 1/10，越界饱和）。
- [ ] 回归：同一段录制（履带车 10 s 颠簸行驶 + 飞机着陆），按旧路径（逐 BE `sendData`）与新路径算每船每秒包数与字节（字节按真实键名构造的同等 `CompoundTag` 序列化量）；旧路径包数 > 新路径 5 倍。
- [ ] 高频同步全部走批（`syncVisuals` + 变速箱 + 液气），事件同步不变：列清单（调用点 文件:行号）。
- [ ] 客户端赋值与 NBT 路径共用一个方法；首包仍是整份 NBT。

全部
- [ ] 新类都是顶层类；无吞异常；新增静态状态停服清理。
- [ ] 全源码 javac 与基线逐文件比无新增错误；`python tools/ai/workspace.py check` 过。
- [ ] 不构建 jar、不部署。
- [ ] 游戏内检查项（交整合卡）：坦克 / 飞机 / 汽车的减震、转向、轮转、液气、换挡声与改前一致；多人下另一玩家看到的一致；进视距 / 重进区块不跳。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服 / 换存档时清理
- [ ] 协议 / 存档键 / 注册 ID：P3 履带通道协议 4 → 5、加 id 3；其余未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）

## 7 风险与未知
- P1：同一 tick 内被别处改掉的方块，后面的格最多晚 1 tick 看到（碾墙走 `terrainEpoch` 立刻失效；物理线程本来就晚 1 tick 拿条带）。
- P3：旧客户端连新服务端会被 Forge 按协议拒绝（双端同 jar）；包丢在未加载区块由心跳补，最长 40 tick。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
（待审）
