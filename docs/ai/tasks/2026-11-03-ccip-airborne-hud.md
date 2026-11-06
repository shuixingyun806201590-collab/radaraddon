# CCIP-1 机载雷达飞行员 HUD：战争雷霆式 CCIP（真实弹道）

> 给执行者：这张卡就是提示词。第 3 段架构已定；第 4 段验收由审查者逐条核对，不许删改。

- 状态：待审（已推；编译未跑、游戏未验）
- 来源：用户 11-03"还需要你做个CCIP 但是在我们mod里面有个机载雷达里面 需要你先研究机载雷达的hud 然后做一个和战争雷霆差不多的CCIP"
- 执行：Claude Opus 5.5 / 高（本会话 `session_01AcTM7PMXnR1Xj1fqyzkUuH`）；允许替代：无
- 准入：推送 GitHub；compileJava / 进游戏由整合线构建负责人做（本容器无 libs）
- 审查：整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP`；专责验收：GPT 6 Astra（弹道部分，按 ROSTER 第 4 条，可选）
- 基线：`integrate-20261014@019b67c0`｜分支名：`feat/norden-bombsight`（本会话固定分支）
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无命中；弹道沿用 [NB-1](2026-11-02-norden-bombsight.md)（`NordenBallistics`，离线对逐 tick 实体 ≤0.0001 格）
- 不许碰：主通道 `RadarAddonNetwork`（不加包不升号）、`AirborneRadarBlockEntity` 的馈源包、`LaserPodRackScan`（共享，只调用）、WSO 的 CCRP（`BombReleaseSolver` / `AirborneFcrHud`）、Registry ID / NBT / SavedData

## 1 目标与玩家可见结果
飞行员坐进机载雷达，开火键下一发是自由落体炸弹时，面罩上自动出现战争雷霆式 CCIP（用户 11-03 补充："飞行员切到自由下落的武器就自动开启CCIP"）。自由落体炸弹包括普通、中型、高阻、燃烧、毒气、小炸弹、核航弹、FAB 和集束。CCIP 包含：
- 速度矢量（FPM）：飞机实际飞行方向。
- 落弹线（BFL）：从 FPM 连到落点准星。
- CCIP 准星：圆圈加中心点，压在"现在按开火、弹会落到的地面点"上。准星稳定在世界里，转头也对得上；出了视野就停在屏幕边缘，用箭头指向它。
- 读数：落下时间与斜距；落点在未加载区块时标 EST。

准星压住目标就按开火，弹落在准星上。

## 2 已证事实（integrate-20261014@019b67c0）
- **飞行员面罩**：`client/hmd/AirborneHmdHud.render`（绿色 PHOS，F-35 式）。有十字、HMS 门、IAS/AGL/航向带、俯仰梯、目标框、STORES 栏、RWR，**没有速度矢量，也没有 CCIP**。世界点投影用 `HudWorldProjector.project`（返回 `[x,y,on]`，on=0 表示被夹到边缘）。
- **武器官面罩**：`client/hmd/AirborneFcrHud.drawEmployment` 画 CCRP，落点是 `predictedImpact`（`:245-272`）的真空抛物线：`sqrt(2h/20)`、只用质心速度、无阻力、无挂架推离、无出膛 noclip。本卡不改它，只在第 7 段记下。
- **开火**：`HudRadarScope.fireSelected`（`:1259`）按顺序选挂架：
  1. 任务投弹挂架 `AirborneMissionClient.nextDropRack()`；
  2. 选中的挂架 `HudStoresBar.selectedIndex()`；
  3. 第一个有弹的挂架。

  然后发 `AirborneRackFirePacket` → 服务端 `enqueueWork` → `LaserPodRackScan.fire`。投放发生在两个 tick 之间的任务队列里，也就是实体循环之前，对应 `NordenBallistics.PHASE_BEFORE_ENTITIES`：END 的 noclip 重力从 age 1 起，共 7 次。
- 机载雷达里，制导弹（JDAM/钻地/滑翔）没有锁定或 GPS 就拒绝发射（`AirborneRackFirePacket:178`），有锁就带导引，所以不显示 CCIP。
- 自由落体种类见 `NordenRackGeometry.freeFall`：`isBombKind` 去掉 JDAM、复合制导、滑翔和空雷。
  - 核航弹 22：实体本身无导引（`NuclearbombtansheEntity.tick`），但发射门要锁定或 GPS。
  - 集束 24：`ClusterbombtansheEntity.tick` 在移动后调 `ClusterSubOps.tickAirburst`，第 30 个实体 tick 在空中开舱。子弹在开舱点 ±6 格、同高度一带引爆（`ClusterSubOps.scatter`），所以集束的效果点是开舱点，不是地面。
- 投放初速、出生点、地形落点全部沿用 NB-1（`BombDropSafe.releasePlatformVelocity`、`NordenRackGeometry.spawn`、`NordenBallistics.onGround`，heightmap 只读已加载区块）。

## 3 设计（定死）
- 解算放在**服务端**，因为初速要用投放时读的同一个 VS 点速度。纯类 `firecontrol/norden/NordenCcip.releaseNow(...)` = `onGround(..., PHASE_BEFORE_ENTITIES)`。
- **服务端**：
  - `bombsight/NordenCcipService`（FORGE 总线顶层类）：订阅表 `UUID → NordenCcipWatch`（顶层数据类）。
  - 每个 ServerTick END 读挂架出生点和点速度，记下这一 tick 的值。每 2 tick 解一次并发包，下一 tick 的外推只用来算 ±量化。这时 VS 快照就是两 tick 之间任务队列投放时读到的快照。
  - 订阅 40 tick 没刷新就失效；登出、换维度、停服时清理。
  - 校验：玩家离雷达 ≤64 格；雷达 BE 是 AirborneRadar 或 AirborneFcr 且已开机；挂架与雷达同船；`classify` 有弹、`isDumbBombKind`、`drag != null`。BE 只读已有的（`ExistingBlockEntities.get`）。
- **网络**：`radaraddon:bombsight` 协议从 2 升到 3。
  - 4 C2S `NordenCcipWatchPacket(radar, rack, on)`：客户端每 500 ms 发一次。
  - 5 S2C `NordenCcipPacket(radar, rack, flags HAS/EST/UNSUPPORTED, impact xyz, fallTicks, step, 平台速度)`。
  - 主通道不动。
- **客户端**：
  - `client/hmd/CcipHud`（顶层）：两包之间按实测落点移动率外推（最多 0.5 s）。
  - 画面元素：
    - FPM：相机位置 + 船速方向 ×2000 投影。
    - BFL：FPM 到准星的实线。
    - 准星：r=9 的圆加中心点；EST 时画虚线圆。
    - 出视野：边缘箭头加 "CCIP"。
    - 读数：准星下方写 `4.6s 1.3km`。
  - 由 `AirborneHmdHud.render` 在 REJ_NORM/REJ_1 时调用。选弹逻辑抽成 `HudRadarScope.firePylonIndex`，`fireSelected` 与 CCIP 共用。
- 集束（用户补充后加入）：`NordenBallistics.onGround(..., burstAge)` 走完 30 次移动仍在空中，就返回开舱点。包里加标志 BURST，HUD 写 "BURST"，并画 6 格散布圈。
- 明确不做：
  - 火箭、机炮 CCIP（弹道不同，后续可做）；
  - 空雷；
  - 网络延迟补偿（单人约 0；多人偏差为 ping × 落点移动速度）；
  - WSO 的 CCRP 改真弹道；
  - HUD 布局编辑器里的新零件。

## 4 验收（不许删改；要改先在卡上申请）
1. 离线：`python tools/ai/test_norden_bombsight.py` 当前树 PASS。新增 H 项"CCIP 包投放（实体循环前，用上一 tick 末的 VS 快照）"：7 种地形 × 5 个场景，预测落点与逐 tick 实体落点 ≤ 0.25 格（方块地形 ≤ 1.0）。
2. 回归：`--legacy` 时 H 项用武器官 CCRP 的旧真空公式（`AirborneFcrHud.predictedImpact`），必须 FAIL。新变异"CCIP 相位当成 BE tick"必须 KILLED；变异总数全部 KILLED。
3. 编译：`compileJava` 通过（整合线构建）。
4. 游戏内：平飞 40–80 格/s、离地 80–200 格，选普通炸弹，准星压住地面目标按开火，炸点距准星 ≤ 3 格（录像/截图，或 diag 日志）。
5. 游戏内：转头时准星钉在地面不漂；速度矢量与实际飞行方向一致；准星出视野时边缘箭头指对方向。
6. 游戏内：选中导弹、火箭、制导弹或集束弹时不显示 CCIP；REJ2 时不显示。
7. 游戏内：双端同 jar 进服，bombsight 协议 3 无通道不匹配；主通道协议不变。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过 —— 本容器无 libs，只能 javac 解析
- [ ] 相关测试全跑
- [ ] 回归在旧代码上失败
- [ ] 无吞异常；新增静态状态停服/登出清理
- [ ] 协议：bombsight 2→3；主通道未改；无新 ID/NBT/SavedData
- [ ] 与整合线冲突文件
- [ ] 无相关技术卡不变量

## 6 结果（执行者填）
**编译通过：否（未跑，本容器无 libs；改动文件 javac 解析 0 错误）｜测试通过：是｜游戏已验：否**

- 离线测试 `python tools/ai/test_norden_bombsight.py`：
  - 当前树 PASS 1260/1260。
  - 新增 H 项"CCIP 包投放"：7 种地形 ×5（含拉起中、转弯带横滚），max 0.0001 格；集束开舱点 3D 10 个，max 0.0000 格。
  - `--legacy` FAIL：H 项用 WSO CCRP 真空公式，平地 median 23.3 / max 125 格，丘陵 median 31.1 格。
  - 变异 19/19 KILLED，新增 2 条："CCIP 相位当 BE tick"、"集束早一 tick 开舱"。
- 新增文件：
  - 纯类：`firecontrol/norden/NordenCcip`
  - 服务端：`bombsight/{NordenCcipService,NordenCcipWatch}`
  - 网络：`bombsight/net/{NordenCcipWatchPacket,NordenCcipPacket}`
  - 客户端：`client/hmd/CcipHud`
- 修改文件：
  - `NordenBallistics`：`onGround` 加 burstAge 重载，原签名行为不变。
  - `NordenRackGeometry`：`freeFall`、`ccipDrag`、`ccipBurstAge`。
  - `NordenNetwork`：协议 3，包 4/5。
  - `HudRadarScope`：抽出 `firePylonIndex` 供 `fireSelected` 共用，行为不变；新增 `ccipRack`；`pylonFeed` 改为包内可见。
  - `AirborneHmdHud`：REJ<2 时调用 `CcipHud.draw`。
  - `ClusterSubOps`：`AIRBURST_TICKS` 改为 public，值不变。
  - `RadarAddonMod`：注释。
  - 离线测试：`NordenChecks`（H 项）、`test_norden_bombsight.py`（文件表与变异）。
- 协议：bombsight 2→3；主通道未改；无新 ID、NBT 或 SavedData。
- 静态状态：
  - 服务端订阅表：登出、换维度、停服时清，40 tick 无刷新失效。
  - 客户端：换挂架、换雷达或离开自由落体武器时清，并发 on=false。
- 演示页（交互，浏览器里能飞能投）：https://claude.ai/artifact/T1sbR7e8fRDxaDR2RBHDNM。弹道是 `NordenCcip` 的 JS 移植。
- 运行未验：第 4 段 3–7 条。

## 7 风险与未知
- 武器官 CCRP 落点（`AirborneFcrHud.predictedImpact`）仍是真空抛物线，与本卡的真实弹道不一致；要统一时另开卡。
- 投放时刻：本卡按"开火包在两个 tick 之间处理、读上一 tick 末的 VS 快照"推断（Minecraft 的任务队列在 tickServer 之间执行）。若 VS 在任务队列之前就更新了快照，偏差为 1 tick 的落点移动量（HUD 的 ± 已含此量级），实测用 diag 日志核对。
- 多人服 ping 会让实际投放晚于按键：偏差 ≈ 单程延迟 × 落点移动速度。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

## 追加（11-05，NB-1 R13）
- KG 挂架和弹舱（普通 110–870、燃烧 250–1000、集束 250–1000）：CCIP 已经能用。种类、出生点和开舱规则都由 GPT 接进了 `LaserPodRackScan` / `KgDrop.nextSpawn`；集束散布圈按挂架型号读取（`ClusterSubOps.halfSpreadForRack`，GPT 改的）。
- 本轮补：六发弹舱换位的 20 tick 内（`KgDrop.cycling`），包里带 `CYCLING=16`，准星旁显示琥珀色 WAIT，因为这时按开火会被拒绝。bombsight 协议升到 4，见 [NB-1 R13](2026-11-02-norden-bombsight.md)。
- R14（11-05）：集束子弹改为落地才炸后，准星从空中开舱点改到子弹落地散布中心，标签 CBU；协议 5。详见 [NB-1 R14](2026-11-02-norden-bombsight.md)。
