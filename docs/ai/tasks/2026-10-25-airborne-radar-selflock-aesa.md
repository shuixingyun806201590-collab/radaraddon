# 机载雷达/AESA 高速自锁 + 性能（看不到、锁不上）

- 状态：runtime-pending（自锁已修；用户选“AESA 增强、约 5 km”，已实施）
- owner：Claude 会话 fervent-euclid-b47d52；reviewer：用户
- 基线：origin/main 8c28eb8b；分支 claude/fervent-euclid-b47d52
- 目标包/运行构建：海猴包现装 early-warning-0.1.2.jar（release 线），与 main 产物 radar-standalone-1.5.5.jar 不同线；用户定“提交到 GitHub 即可”，本轮不部署
- 文件范围：sensor/（RadarKernelWork 封存内核、RadarQuery、AirframeGraph）、radar/（ScanContext、SensorScanOps、SensorPlatform、OwnAirframe）、AirborneRadarBlockEntity、AirborneFcrBlockEntity、HeadTrackLockPacket、client/hmd/AirborneHmdHud。不动通道协议/NBT/Registry。

## 1. 高速自锁（已修，commit d362dfe8）
- 根因：本机排除只认雷达所在 VS 船 id（内核 `b.id == q.ownId`、各扫描循环 `id == myShipId`）。整合包飞机的襟翼/舵面/伺服件是 ControlCraft 附属船（另一个 ship id，ShipYardOps 回收逻辑已有同样认知）。低速时附属船距雷达 <16 m，被 `minRange=16` 顺带挡掉；高速时缓存位姿滞后（VsShipCache 2 tick 刷新、快照按当前 tick 打戳不外推）+ 铰接拉伸，附属船越过 16 m，回波极强 → 进搜索结果 → 客户端自动黄框（单目标时不滤近距）→ 按 F 锁上自己。
- 修复：`OwnAirframe` 每维度 40 tick 从已加载区块已有 BE 建连接图（ControlCraft motor/joint/slider、Clockwork PhysBearing），BFS 得本机全部 id；`RadarQuery.ownIds`+内核 `isOwn`；`ScanContext.isOwn` 用于机载扫描/IFF/光电/叠加层/候选/锁定/跟踪（已有自锁会被跟踪循环清掉）；HeadTrackLockPacket（客户端未发送，服务端补防）、FCR 头瞄选目标排除本机；客户端 HMS 选择跳过与本机包围盒相贴的船。快照体按缓存采样 tick 打戳，内核外推掉缓存滞后。
- 验证：`python tools/ai/test_airborne_self_exclusion.py` 跑真实内核 16 项（复现：旧查询下 40 m 处本机襟翼成目标；修后排除且其他目标不受影响；采样 tick 外推 300 m/s×2 tick=+30 m）。compileJava 通过。运行待验：高速飞行时 PPI/HUD 不再出现本机附属件、F 不再锁到自己。
- 已试无效/不采用：加距离阈值（会掩盖根因，也挡掉近距真实目标）。

## 2. 性能：看不到、锁不上（用户确认方案后已实施）
真实内核探针（同参数 RangeProbe，海拔 1000，迎头 200 m/s，pd≥0.28）：
| 配置 | 战斗机 12×4×12 最大探测 |
|---|---|
| 机载 AESA（aEff=9 固定，峰值 0.35，增益 18） | **750 m**；侧飞（径向≈0）500 m |
| 49 格机械碟 | 1000 m |
| 舰载 81 格 | 1000 m |
| 30 m 大目标 + AESA | 1000 m |
而界面/逻辑上的 SEARCH_RANGE 8000、LOCK_RANGE 7000 只是上限。具体原因：
1. 雷达方程按“50 m 船体 2 km 过门限”标定，战斗机截面小，R⁴ 后只剩几百米。AESA 走 `forAirborneAesa`，不调 stampRf，口径固定 9（等于最小天线）——比机械碟还弱，所以“不像相控阵”。
2. 刷新：`SCAN_INTERVAL=60`（3 s 一帧），显示保持 4 s；TWS 只给 3 个候选（`getMaxCandidates`），`applyLock` 会解掉其他锁 → 永远单锁。
3. X 波段 PRF 8000：不模糊距离 375 m，超出后 SNR×0.48；盲速 λ·PRF/2=120 m/s 的整数倍 ±5% 时 SNR×0.18（海面/look-down）或×0.55——迎头 240/360 m/s 正是常见接近率。海面生物群系下低径向速度一律按下视杂波凹口 ×0.18，即便上视。
4. `SensorPlatform.ingest` 每维度每 tick 只做一次：同 tick 第二个雷达直接复用第一个雷达原点周围、按其 range 截取的船体和地形网格 → 偶发整帧看不到。地形缓存按 32 格桶 20 tick 复用时返回的是“当前快照的地形”，可能是别处雷达的。
5. 锁定保持本身较宽（只看超距/干扰/诱饵，不看回波），“锁不上”主要是目标进不了搜索结果。

已实施（用户 2026-10-25 选“AESA 增强 / 约 5 km / 机械按 60% / 锁定 90%”）：
- `sensor/AirborneRf`：处理增益 AESA 900、机械 PD 200（RadarQuery.procGain，内核线性乘 SNR）；AESA `multiPrf`：不折叠距离、无盲速，零多普勒凹口只在下视杂波格生效。机械 PD 保留原 PRF/盲速模型（N001 式）。
- AESA TWS 俯仰覆盖 +20/−15°（原 +12/−6）。
- 刷新：AESA 10 tick、机械 20 tick（原 60）；AESA 同步 10 tick。
- TWS 黄框：AESA 8、机械 4（原 3）；客户端同上限，SetHudCuesPacket 编码上限 3→8（格式不变，无需改协议号）。
- 锁定：上锁距离 AESA 4500 / 机械 2700，保持 ×1.15；仍单锁（多目标锁未做，见用户选择）。
- `SensorPlatform.ingest`：同 tick 只有原点 64 m 内且半径覆盖时才复用快照；地形按 32 格桶缓存自己的网格。
- 探针结果（真实内核）：战斗机迎头 旧 750 m → AESA 5875 m（多径波瓣致 5125 m 起有空洞）、侧飞 5875、240 m/s 接近率 5875、下视 5375；机械 PD 3250（240 m/s 盲速 2000）。
- 开销缓解：扫描按方块坐标错峰；载机移动中 128 格粗桶内 5 s 复用地形网格（原每次扫描约 2.6 万次高度采样）。未做游戏内性能采样：扫描频率 AESA 6×、机械 3×，每架约 0.1–0.3 ms/tick 为估算。
- 影响面：舰载/地面雷达 procGain=1、multiPrf=false，内核行为不变；僚机 forWingman 未改（后续可同步）。

## 3. 近距（~10 m）串台：机载雷达 HUD / 火控（已修，运行待验）
用户描述“10 m 内串台”，未给复现细节；按代码查到三处会把邻机数据接到自己画面/操作上：
1. `AirborneFcrBlockEntity` 机组快照 `CrewBusSyncPacket` 用 `sendToNearbyPlayers`（TRACKING_CHUNK，视距内所有人），客户端 `CrewBusClient` 只有一份全局状态 → 邻机的武器官黄框、驾驶员锁定、视线、投弹提示覆盖自己的 HUD。改：只发本机组（`sendToHudCrew`：本 FCR 的 HUD/GUI、配对雷达的头瞄与雷达 GUI）；客户端坐着席位时只收同一架飞机的包。
2. `ExistingBlockEntities.shipContaining`：玩家脚下不是船块（世界坐标）时取“外扩 8 格盒内离盒心最近”的船；两机十来米时盒子重叠，常选到邻机，世界坐标换算到邻机船坞——同蓝图两机相对坐标相同，正好命中邻机雷达 → 锁定/模式/画面请求落到邻机。改：先判玩家周围换算进各船船坞是否有实心方块，再按到船体表面距离。
3. `AirborneRadarScreen` 自己画面未到时接“最近 10 分钟任意雷达画面”，HUD `bindSoleRecent` 接“唯一近期画面”。改：只接同一架飞机（同船 id，或世界坐标换算进该船船坞落在雷达方块上）。
- 验证：compileJava 通过；需游戏双机并排（同蓝图）各自上座验证。

## 交付与复核
- 检查：test_airborne_self_exclusion 22/22；compileJava 与 reobfJar 通过；**sealCores 失败**：自检 `AEADBadTagException: Tag mismatch`（ewSealKeyFile 与 SealLoad 内嵌密钥不一致，与上次相同；未探查密钥），无可交付封存包。日志 scratchpad build1.log。
- 运行验收：未运行。
- 部署：未部署（待用户定目标包与方案）。
- 顺带发现（不在本任务）：`MixinCannonControllerTelDrive` 与 `MixinCannonControllerScopeHold` 同一目标类各定义 private static `radar$cl()`，Mixin 合并冲突，需改名其一。
- 经验：`工作经验/lessons/airborne-own-airframe.md`
