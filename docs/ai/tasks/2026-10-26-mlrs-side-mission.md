# MLRS-1 支线「摧毁敌方火箭炮」：BM-30 龙卷风接入战役 + 定时齐射 + 过场

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 2026-10-26（原话见第 1 段）
- 执行：Claude（本会话，Opus 5.5 / 高）；允许替代：无
- 准入：能推送 GitHub；本环境没有 MC/Forge 依赖，`reobfJar` 不可用。编译证据只有替身 javac（第 5 段），整包构建交 Grok
- 审查：Claude Fable 5.1 / 最高（新注册方块 + 新可选存档键 + 服务端每 tick 逻辑，按 [ROSTER](../AGENTS-ROSTER.md) A 档）；专责验收：无
- 基线：`integrate-20261014@bc5c6abd`｜分支 `feat/contest-front-v2`（完成后合入 `integrate-20261014`）
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署（`reobfJar --offline` 含 sealCores）
- 相关技术卡：[TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)（瞄准点用 `CampaignIntel.playerPos`）；经验：[战役身份](../../../工作经验/lessons/campaign-identity.md)、[建模](../../../工作经验/lessons/fleet-model-rendering.md)
- 不许碰：既有 Registry ID / 存档键语义（只新增）；通道协议（没改包字段，快照只加可选键）；VS 物理

## 1 目标与玩家可见结果
用户原话：
- "GPT做了龙卷风火箭炮的美术资产 你接进游戏吧 而且烟雾和爆炸之类的美术还是用我们mod里面有的面包军火库的资源"
- "且还要把支线任务摧毁敌方火箭炮也接进去"
- "火箭炮会定时齐射 轰炸正在防守的节点 且如果有玩家的话会更优先炸玩家位置 注意还有散步（散布）"

进游戏看到：据点守住一波后，支线可能是「摧毁敌方火箭炮」——过场动画（预览里用户认可的第三版：暮色剪影齐射 → 跟拍火箭 → 我方无人机热成像锁定三辆）。聊天栏给出方位与距离。离据点 1.2–4 km 的陆地上停着 3 辆 BM-30（GPT 美术：展开的发射箱、驻锄放下，turret 节点会转向瞄准点）。炮兵连轮流齐射，每车一次 12 发连射；节点里有玩家就打其中一名玩家的位置，没有就打节点中心，每发在圆里随机散布；火箭、尾烟、爆炸、火光、发射声都是面包军火库的远程火箭。爆炸不破坏方块。齐射前，节点里的玩家会收到动作栏警告。3 辆全毁即支线完成，超时按支线失败处罚。

## 2 已证事实（文件:行号以本分支为准）
- 美术：`origin/art/smerch-models-20261026:docs/ai/assets/smerch/`，Blockbench（16 px/格，前方 -Z，`rig_support.py` 的 Rz·Ry·Rx，动画键 x 取反、旋转 y 取反）；`smerch_complete.bbmodel` 带 `deploy` / `remove_transport_covers` 动画；`smerch_wreck` 是烧毁车体。
- 运行时车模：`vehicle_models/<id>.json` 节点 `{name,p,t}`（`VehicleNode`），`VehiclePose` 只转名为 `turret` 的节点；LOD 用 `tools/ai/vehicle_lod.py`；纹理 `textures/vehicle/<id>.png` 与 `<id>_wreck.png`。
- 面包远程火箭：`FarRocketOps`，`GRAVITY=-0.03`（`tickBallistic` 每 tick 先加重力再移动），`LIFE_TICKS` 1000，`MiluStrikeOps.NBT_NOGRIEF` 关闭破坏方块。
- 支线车辆：`CampaignFront.sideVehicle`（group ≤ -1000 且不可移动），`CampaignRuntime.repairComponents` 不重建它们；节点失守由 `CampaignVehicles.abandon` 一并毁掉。

## 3 设计（已实现）
- **资产**：新工具 `tools/ai/import_bbmodel_vehicle.py`（bbmodel → 车模 json，`--pose deploy@3,remove_transport_covers@1` 烘焙展开姿态，`--pivot turntable=turret`），生成 `smerch`（5112 三角）与 `smerch_wreck`（5976 三角）及 LOD1/2；纹理直接用美术 atlas。
- **类型与方块**：`CampaignKind.SMERCH`（追加在末尾，按名存档）；`campaign_smerch` 方块（`CampaignVehicleBlock`，并入 `campaign_vehicle` BE），blockstate、中英文名；击杀动画沿用坦克（6），击杀名「敌方龙卷风火箭炮」；残骸回收 ×2.5；地基半宽 7、清场半径 8。
- **BE**：`smerchTick`：`AIM_HOLD` 内转向本轮瞄准点，否则回到车头方向；`fired()` 记开火时刻（热像变亮）；渲染包围盒放大。
- **`CampaignMlrs`**（顶层，服务端）：
  - `spawn`：先在本区、再在据点周围 `SIDE_MIN–SIDE_MAX` 找干燥陆地放炮兵连点，3 辆，`CampaignVehicles.spot` 间距 22；单位 task SIDE、group 为据点组，`ammo=12`，`restartAfter` 错开（首轮 30 s，之后每 40 s 一车，每车 120 s 装填；fast 模式 8 s / 15 s）。
  - `tick`（`CampaignRuntime.run` 每 tick）→ `round`：本轮第一发时，据点 3000 格内或炮车 3000 格内没人就不打（20 tick 后再看）；`aim`：`CampaignFront.holders` 随机一人的 `playerPos`，否则节点中心的地面；动作栏警告。发射点区块不跑实体就申请 `AmmoChunkLeases`，20 tick 后重试。每发 `scatter`：圆内均匀（打节点半径 40，打玩家 28），落点取地面高度。`velocity`：40° 固定射角解弹道，竖直速度补回半个 tick 的重力（离散积分），最高 12.5 格/tick。`muzzle`：车头朝向 + 转台 + 俯仰枢轴 + 12 管位置（美术像素表）。`FarRocketOps.fireCampaign(..., noGrief=true)`，4 tick 一发。
- **`FarRocketOps.fireCampaign`**：面包 SPARK / MORTARFIRESMOKE 管口烟火、后方 8 格 FIRESURPPORTSMOKE_1、FAR_ROCKETS_LAUNCH 声；`create(Kind.HE)` 后按给定速度发射，NOGRIEF，`lockBallistic`，`WeaponFlightChunkSupport.pulse`。
- **支线流程**（`CampaignFront`）：第 1 波守住时抛硬币选「集结点」或「火箭炮」，之后交替；火箭炮放不下就退回集结点。全毁完成，超时处罚（文案分开）；状态行「N 辆火箭炮」。
- **存档**（`CampaignSite`，可选键，旧档缺省为集结点）：`sideKind`；`mlrs` 列表（`u` UUID，没有战区时带 `p` 位置），读档最多 8 条。
- **快照/HUD**：快照加可选键 `sideKind`，火箭炮的炮车行沿用 `side` 列表（x, z, alive, hp）。`CampaignFrontHud`：开局 `ContestHud.mlrs(数量, 时限)`，支线卡标题与「龙卷风 k」行，完成文案。
- **过场**：`MlrsCut`（顶层）+ 共享画师 `CutMesh` 与零件数据 `CutPart`（顶层）照抄预览 `drawMlrs`：三镜头、平涂网格画师（管体按段对取凸包，受光高光，暖色描边，按深度排序）、烟团、火箭尾烟与火舌、热像标框；无 lambda / 匿名类；烟团圆盘拆成凸四边形扇面（`ThreatCanvas` 快速路径，不走耳切）。`ContestHud.mlrs` 排队、存活判断、分派、清除各一行。
- **明确不做**：（第二波空中打击群新版过场已另行移植，见 [contest-hud 卡](2026-10-23-contest-hud.md) 第 46 条）；炮兵连不机动、不还击玩家飞机；不改网络通道。

## 4 验收（不许删改）
1. 过场与预览一致 → `python tools/ai/test_contest_mlrs.py`：node 跑预览得出的金标准——三个镜头的相机 12 个时刻、火箭（机头、飞行时间、管口、轴向）、烟团——与 Java 差 < 1e-6；Smerch 与火箭零件数相同；60 Hz 全程只有有限坐标，平均每帧三角 < 6 万；镜头只在 6.6 s 内画、底边 148。
2. 弹道 → 同测试：按 `tickBallistic` 逐 tick 飞行，1–4.4 km、落差 -40 到 +80 时，落点离散布点 < 3 格；全部在 1000 tick 寿命内落地；够不着时满速 12.5（+半 tick 重力）。
3. 接线（源码契约，同测试）：类型追加、方块注册与 BE、blockstate/语言、每个 LOD 都有 `turret` 节点、纹理、存档可选键与读档上限、每 tick 入口、瞄准优先玩家与均匀散布、面包火箭与 NOGRIEF、HUD 调用与完成文案。
4. 回归：`test_contest_hud` / `test_contest_front` / `test_campaign_vehicles` / `test_campaign_kill_hud` / `test_campaign_nuke_mission` / `test_campaign_threat_hud` 全过（后两者的检查按新支线更新，见第 6 段）。
5. 游戏内（交整合卡）：
   - a 支线开出火箭炮：过场播完，聊天栏有方位与距离，地图/支线卡有 3 辆；车模朝向、展开姿态、纹理正确，远处 LOD 不跳形。
   - b 站在节点里：先有动作栏警告，约 2.4 s 一串 12 发落在身边（散布约 28 格）；没人在节点里时打节点中心（约 40 格）；不破坏方块，玩家与载具掉血。
   - c 发射架转向瞄准点，开火时热像变亮；炸毁后变残骸（烧毁车体），3 辆全毁支线完成、发 setback 过场。
   - d 超时不毁：按支线失败处罚，文案「敌方火箭炮营没有全部摧毁」。
   - e 退出重进 / 重启服务器：支线种类、炮车与位置都在。
   - f 帧率：过场期间无明显掉帧。

## 5 自检
- [x] 已推送：`feat/contest-front-v2`，合入 `integrate-20261014`（提交号见交接）
- [ ] 编译通过：**未用 MC 编译**。替身 javac 编译了 `MlrsCut`/`CutMesh`/`CutPart`（真源码）与 `CampaignMlrs.velocity`；其余服务端改动只做了人工 API 核对（粒子/声音注册名、`create`/`lockBallistic` 签名、导入）。须 Grok `reobfJar --offline`
- [x] 相关测试：`test_contest_mlrs` 全过；第 4 段第 4 条六个回归全过
- [ ] 回归测试在旧代码上失败：新功能，旧代码无 `MlrsCut`/`CampaignMlrs`（测试直接找不到类/方法而失败）
- [x] 无吞异常；`MlrsCut` 只有每帧临时静态（相机），不跨存档
- [x] 协议未改；存档只加可选键（`sideKind`、`mlrs`；快照 `sideKind`）；新注册 ID `campaign_smerch`，旧 ID 未动
- [x] 与整合线冲突文件：见第 6 段
- [x] 不变量：瞄准点用 `playerPos`（TK-004）；支线车不被节点补建

## 6 结果
- 做了：第 3 段全部。
- 测试（替身/源码）：`test_contest_mlrs` 全过（相机/火箭/烟团与预览差 ≤ 3e-11；弹道最大偏差 0.005 格；平均约 2 万三角/帧）；回归六个全过。按新支线更新的旧检查两条：`test_campaign_kill_hud`（坦克动画的 case 里加 SMERCH）、`test_campaign_nuke_mission`（"其他波次走集结点"改为"集结点或火箭炮"）。`CampaignSite` 读档上限改用自身常量 `MLRS_CAP`，不再引用 `CampaignMlrs`（核弹支线测试单独编译 `CampaignSite`）。
- 编译：未用 MC 编译（第 5 段）。
- 运行：全部待验（第 4 段第 5 条）。
- 第二波空中打击群新版过场：已移植（`StrikeCut`，见 contest-hud 卡第 46 条）；网格画师抽成 `CutMesh`/`CutPart`，本卡的 `MlrsPart` 改名 `CutPart`。

## 7 风险与未知
- 飞行区块：已解决，不是风险（用户 10-26 指出）。弹是 `farrocketexplosiontanshe`，在 `chunkload_weapons` 标签里，`WeaponFlightChunkSupport` 出生即挂前瞻票（半径 4），卸块保留票；`fireCampaign` 另外 `pulse` 一次。发射点区块仍先用 `AmmoChunkLeases` 申请（实体要生在跑实体的区块）。测试 `test_contest_mlrs` 锁住这条链。
- 3 辆车 × 12 发 × 每 40 s：服务器实体数短时 +12；未压测。
- `CampaignBases` 用 7×7 地基放 12 m 长的车，地形起伏大时车头/车尾可能悬空或埋地（与 T-72/Tor 同一放置逻辑）。

## 8 审查结论（审查者填）
