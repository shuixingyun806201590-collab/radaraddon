# RLV-2 挂架导弹从挂架座出生（真实物理）+ 本舰防自爆加固

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：待审
- 来源：用户 11-01："冷发射感觉割裂——挂架上的雾气消失，然后武器突然在前方下面的位置出现"；用户选"用真实物理，不用反复调画面"；担心"空空武器和发射自己的 VS 本体自爆（VS 物理线程和 MC tick 不同步，以前从挂架位置生成大概率和自己的发射机相撞）"。取代 [RLV-1](2026-11-01-rack-launch-visual.md)（只改客户端动画，未开工）。
- 执行：Claude Opus 5.5 / 高（云会话 session_01AcTM7N3DgYzjJJZGSq8us6）；允许替代：无
- 准入：能推送 GitHub；本容器无 Forge/VS libs，gradle 编译跑不了 → 第 6 段写"编译未跑"，由 Grok 4.6 补编译
- 审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP（Claude Opus 5.5 / 最高；碰 VS 物理）；专责验收：无（初速/制导/射程不变）
- 基线：`integrate-20261014@e8cd7993` ｜ 分支名：`feat/rack-launch-seat`
- 部署：本卡不部署、不跑 reobfJar ｜ 合并整合线后由 Grok 4.6 构建部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无；经验：[vs-weapon-damage 11-01](../../../工作经验/lessons/vs-weapon-damage.md)（发射舰只推断一次，c31d8894）
- 不许碰：初速 `shoot(...)`、点火延迟、制导/近炸半径、射程；Registry ID、旧 NBT 键、SavedData；主通道/副通道协议（本卡零网络改动）；共享文件清单（未碰）

## 1 目标与玩家可见结果
导弹挂架发射的弹从挂架模型上弹体所在的位置（挂架座）出生，沿原射向、原初速离开，冷发射下落、点火都在座位之后连续发生；不再"挂架上的弹消失、前下方 2–3 格凭空出现一枚"。同时出生点在本机挂架里，所以把出膛穿模和本舰防自爆做成按真实船体位置判断，物理线程领先几 tick、载机比弹快、大过载转弯都不撞/不炸自己。

## 2 已证事实（基线 e8cd7993）
- 生成点：`RackVsLaunch.resolve(world,x,y,z,alongFacing,dropY,pitchBias)`；导弹类用 `2.6, -1.0`（`AgmmissilemixedrackgoProcedure` 用 `2.6, 0.5`），即前 2.6 格、下 1 格（混装为方块中心高度）。
- 模型（`assets/radaraddon/models/custom/*`，取 y≤9.5px 的元素 = 挂架下的弹体；空挂架 `rack` 的挂梁在 y 9..16px）：近/中/远距、对地 1–4、反辐射、电视、激光、混装 1–4 的弹体 x/z 中心都在方块中心（前后 -14..30px 或 -16..32px），y 约 -2.8..9.5px，中心约 4px（0.25 格）。混装对地 `ag_mmissilemixed_rack` 两枚并排在 x 1.5–6 / 10–14.5px，方块中心在两弹中缝（偏 0.25 格）。
- 出生后：`shoot(...,2,0)` + `AamDropSafe.markFromRack` 或 `RackVsLaunch.stampShipVelocityBeforeSpawn` → `rememberLaunchContextAt`（按挂架方块记发射舰）、`applyLaunchInertiaNow`（叠舰速 + 管口余量 0.32 + 前推 0.55 格）、`markLaunchNoclip`。
- 出膛穿模（基线）：`wantsLaunchNoclip` = `tickCount < EJECT_NOCLIP_TICKS(8)` 或 `occupyingLaunchShip`（只查 3 个点：弹位、下 0.25、沿速度 0.4）。用当前 game tick 的船体变换，物理线程领先时漏判。
- 撞击：`shouldIgnoreImpact` 对 `hitShip == launch` 永远放过（`isOwnShipHit`）；AAM 冷发射撞本舰只取消不哑弹。
- 爆炸：`MissileGuidanceSystem.onExplosionStart` → `isOwnShipBlast`，只认爆点体素（`occupyingShip` 3 点）。所有武器爆炸（含 `WeaponDestruction`）都发 `ExplosionEvent.Start`。
- **近炸现状（2b 核实）**：MGS `guideMissile` 的近炸/体素触碰都要求 `canDetonate = armed && !ownHull`，`ownHull` = `stillInsideLaunchShip`（发射舰 AABB+8 格）或爆点在本舰体素或 `target_ship`/`ai_target_ship` == 发射舰。近炸目标只取 `target_ship`/`ai_target_ship`（`ShipAimContact.proximity`、`PlayerAirFuze.hullPass`、AI FOX2），所以近炸**已排除发射舰**，且是永久的，不只 5 s；另有 AAM 2 s 近炸保险（`AamDropSafe.PROX_SAFE_TICKS=40`）、`ARMING_TICKS=25`、`HullContactFuze` 跳过发射舰。缺口在"爆炸点离本舰体素 1–2 格（不同步）"这一类，由 3.3 补。
- 冷发射"雾气"：未找到挂架上的专门雾气粒子源（挂架方块无 `animateTick`；`AgmmissilemixedrackgoProcedure` 在出生点放 POOF/SPARK；AAM 尾烟在 `CloseMissile1trailProcedure` 等只在发动机工作时放）。用户说的"雾气"推测是混装 POOF 或载机自身尾烟，**待用户进游戏确认**。

## 3 设计（已实现）
### 3.1 出生点 = 挂架座
- 新顶层类 `bread/procedures/RackSeat`（纯常量）：`ALONG = 0.0`，`DROP_Y = 0.25`；`LEGACY_*` 仅注释对照。
- `RackVsLaunch.resolveSeat(world,x,y,z,pitchBias)` = `resolve(..., RackSeat.ALONG, RackSeat.DROP_Y, pitchBias)`：射向、俯仰、船坞→世界变换与原来完全相同。
- 改用 `resolveSeat` 的 10 个调用点：`CloseMissile1rackgo`、`Missile2rackgo`、`FarMissile1rackgo`、`AgmMissilerackgo`、`ArmMissilerackgo`、`TvGuidedMissilerackgo`、`Missilerackgo`、`Mixedracklasermissilefire`、`Agmmissilemixedrackgo`、`LaserPodRackFire`。初速、点火、制导、射程不动。
- 逐类评估（本卡**不改**）：
  - 火箭巢 `RocketpodOps`（2.6,-1.0）：弹从发射管口出、模型是管巢；改座位要先核巢内管位，另卡。
  - 远程火箭 `FarRocketOps`（ALONG,0.5）：射击计算机弹道按此点解算，移动会改落点，不改。
  - 炸弹 `resolveBombDrop`（0.15,-0.55）：已基本在座位，不改。
  - 鱼雷 `TorpedoOps`、干扰/烟雾/喷火发射器：管口/抛射器出口语义，不改。
  - 组装体挂架 `ContraptionRackAccess.spawnOf`（2.6,-1.0）：弹会生在 CBC 组装体内，组装体碰撞另有规则，单独评估后再定。
  - 导引头光轴原点（`opticalOrigin`、`EoRackDevice`、`RackSeekerTile` 的 2.6）：不是出生点，不改。
### 3.2 出膛穿模结束条件（2a）
- 新顶层纯类 `LaunchClearance`、`ShipRigidMotion`（无 MC 依赖），生产探针 `vs2/ShipVoxelNear`（只读已加载区块方块，`getChunkNow`，不取 BE）。
- `BreadMissileVsSafety.wantsLaunchNoclip`：原条件之后加 `holdForHullClearance`：仅挂架/管口发射（有 `NBT_RACK_BLOCK`）且有发射舰（非僚机）的弹；`tickCount ≥ 8` 后要等"净空"才关穿模，最多到 100 tick。
- 净空 = 在**本 tick 真实船体位姿**（VS 船坞变换）下，以下线段 2 格内没有本舰碰撞体素：
  1. 弹身：沿速度前后各一个弹长（3 格）；
  2. 物理领先 + 追及：用本 tick VS 的质心、线速度、角速度做刚体外推（`ShipRigidMotion.back`，含转动），对每个领先量 l=0..4 tick、前探 k=1..10 tick（最多 16 格相对位移），求"k tick 后会到弹所在处的船体点现在在哪"，连成折线；计入弹自身重力（无动力时 0.05/tick²）。
- 每 tick 只算一次（NBT `radaraddon_clear_t/_v` 缓存）。地面挂架（无发射舰）保持原 8 tick 窗口。
- 炸弹（`BombDropSafe.isDropTagged`）不走 hold：它们也带 `NBT_RACK_BLOCK`，但 NB-1 诺顿瞄准器按固定 8 tick 窗口算弹道（整合修正 a50503b1）。
### 3.3 5 s 内本舰爆炸不算（2b）
- `isOwnShipBlast` 末尾加 `ownShipBlastWindow`：发射后 100 tick 内、发射舰是发射时记的（非 `NBT_CTX_LATE`、非僚机），爆点及其按物理领先回推的船体点（l=1..4）2 格内有本舰体素 → 取消爆炸。所有走 `ExplosionEvent.Start` 的爆炸和直接调 `isOwnShipBlast` 的武器都受益。
### 3.4 地面挂架方块（2c）
- `rememberLaunchContextAt` 首次记 `NBT_RACK_BLOCK = rackPos.asLong()`（新键）。`shouldIgnoreImpact` 先判 `hitsOwnRackBlock`：无发射舰（地面）时，撞到这个方块不算、清 inGround。
### 3.5 观感（可选，已做）
- 新顶层类 `bread/procedures/RackLaunchFx`（原版粒子包，不加模组通道包）：AAM `markFromRack` 时在座位放一小团 CLOUD；点火那一 tick（`tickCount == ignite+1`）在弹尾放 FLAME + LARGE_SMOKE。未加音效。
### 3.6 明确不做
不改初速/点火/制导/射程；不改网络协议；不改 Registry/旧 NBT 键；不改客户端渲染；不动火箭/鱼雷/炸弹/干扰弹/组装体挂架出生点。

## 4 验收（不许删改；要改先在卡上申请）
- A1 出生点 = 座位：`tools/ai/test_rack_launch_seat.py` 读真实 `RackSeat` 常量与 10 个调用点，换算到真实挂架模型 JSON，出生点在弹体包围盒内且距弹体元素 ≤0.5 格；旧代码（2.6,-1.0）在弹体外 21–29px → 基线上失败。
- A2 净空规则（javac 编真实 `LaunchClearance`/`ShipRigidMotion`/`RackSeat`，`tools/ai/rack_launch_seat/RlvSim.java`）：体素刚体载机，场景 2160 个（速度 0–5 格/tick、继承舰速 100/50/0%、升降 -1/0/0.6、前向加速 0/0.03/0.15 格/tick²、俯仰角速度 ±0.04/±0.1 rad/tick、物理领先 0–3 tick）。"出膛接触" = 穿模结束后 10 tick 内弹轨迹距真实船体（领先位姿）≤0.25 格。要求：≤1.2 g 组旧规则 >0、新规则 = 0；"载机比弹快"、"大过载俯仰"两例旧有接触、新无；停放载机 8 tick 准时结束。
- A3 接线（源码检查，不算功能测试）：`wantsLaunchNoclip`→`holdForHullClearance`；`isOwnShipBlast`→`ownShipBlastWindow`；`shouldIgnoreImpact`→`hitsOwnRackBlock`；非导弹类出生点未动。
- A4 变异：座位常量改回、某调用点改回旧点、hold 忽略净空、物理领先=0、半径=0、忽略转动、三处接线删除 → 全部被测试抓到。
- A5 回归：相关现有测试不退化（基线已失败的照列）。
- 游戏内检查项（交整合卡清单）：
  1. VS 战机高速（≥60 m/s）大过载转弯中连发 20 发空空/对地弹：无自爆、无卡在挂架/机翼里、无"打中自己"的爆炸；弹从挂架座位滑出。
  2. 载机加力加速时发射：弹不被载机撞爆、不卡。
  3. 地面挂架（无船）发射近/中/远空空弹、对地弹：正常出架、点火、命中；挂架方块不被自己的弹打。
  4. AI 船/机发射距离、命中率与之前无可见变化（出生点后移 2.6 格、上移 1.25 格）。
  5. 冷发射：挂架座位一团小白烟，点火瞬间尾部火光；确认用户说的"雾气"是哪一个。
  6. 混装对地挂架：弹从两枚弹之间的中缝出（偏 0.25 格），看是否可接受。

## 5 自检
- [x] 已推送，提交号：fbeadaf0（卡内结果；之后仅本卡文档提交）
- [ ] 编译通过 —— **编译未跑**（本容器无 Forge/VS/MC libs；纯类 `LaunchClearance`/`ShipRigidMotion`/`RackSeat` 已 javac 通过）
- [x] 相关测试全跑，各自通过数；失败照实写（第 6 段）
- [x] 回归测试在旧代码上失败（第 6 段）
- [x] 无吞异常；新增状态只在实体 NBT（随实体消失），无静态表
- [x] 协议 / 注册 ID / 旧存档键：未改；新增实体 NBT 键 `radaraddon_rack_block`、`radaraddon_clear_t`、`radaraddon_clear_v`
- [x] 与整合线冲突文件：基线即 `origin/integrate-20261014` 当前头 e8cd7993，无冲突（推送时再核）
- [x] 顶层类：`LaunchClearance`（内含 `Probe` 函数接口，仅本类内部计算用，不进 EventBus/网络/渲染）、`ShipRigidMotion`、`RackSeat`、`RackLaunchFx`、`ShipVoxelNear` 均为顶层；外部 Mixin 未引用

## 6 结果（执行者填）
### 改动文件
- 新：`LaunchClearance.java`、`ShipRigidMotion.java`、`bread/procedures/RackSeat.java`、`bread/procedures/RackLaunchFx.java`、`vs2/ShipVoxelNear.java`、`tools/ai/test_rack_launch_seat.py`、`tools/ai/rack_launch_seat/RlvSim.java`
- 改：`BreadMissileVsSafety.java`（hold / 5 s 爆炸 / 挂架方块 / 记挂架键）、`bread/procedures/RackVsLaunch.java`（`resolveSeat`）、10 个调用点（见 3.1）、`AamDropSafe.java`（两行 FX 调用）、`vs2/VsPhysics.java`（`linearVelocity`/`angularVelocity` 包装）
### 验证
- 编译：**编译未跑**（无 libs）。只 javac 过 3 个纯类 + 测试替身。
- `python tools/ai/test_rack_launch_seat.py`：PASS（0 failed）：座位 18 项、RlvSim 23 项、接线 14 项、变异 10/10。
  - SWEEP：出膛接触 ≤1.2 g 组 旧 38 / 新 0；6 g 组（超出任何喷气机，已知限制）旧 60 / 新 11；任意时刻接触 旧 146 / 新 42（新的 31 个是穿模结束 10 tick 后载机转回来/6 g 追上的"回头追撞"，由原有"撞本舰永远不算"和 3.3 的 5 s 爆炸豁免兜底，不靠穿模）。
  - 载机比弹快：旧 13 次接触（首次 t=11，穿模在 8 结束）/ 新 0（穿模到 31）；大过载俯仰：旧 3 / 新 0（穿模到 20）。
- 旧代码（worktree e8cd7993，`--root`）：FAIL 40 项（座位 18 项、纯类缺失、接线 11 项、变异锚点缺失），exit 1。
- 相关回归：见下方"回归表"。
- 运行：**未验**（游戏内检查项全部待验）。
### 回归表
引用 `BreadMissileVsSafety`/`AamDropSafe`/`RackVsLaunch`/`LaserPodRackFire`/`VsPhysics` 的 70 个 `tools/ai/test_*.py` 全跑：
- 通过 47 个，含 `test_launch_ctx_once`、`test_hull_contact_fuze`、`test_eo_weapons`(86+4)、`test_game_scale_missiles`、`test_pbk500_lifecycle`、`test_vls_gps_heading`、`test_munition_farflight_runtime`、`test_naval_gun_fixes`、`test_campaign_ace`、`test_ga_planner` 等。
- 失败 22 个，**全部在基线 e8cd7993 上同样失败**（同一断言/同一报错，worktree 对照）：用户点名的 4 个（`campaign_shell`、`campaign_threat_hud`、`fleet_catalog`、`torpedo_airdrop`）；环境类（`acm_r2_*` 3 个写死 Windows JDK 路径、`cluster_sub_ops`/`vs_destruction_ship_index` 要 `git show 4722ce01` 本仓库没有）；基线代码类（`arm_pilot_lock`、`eo_ai_spawn`、`fixed_array_core`、`campaign_aa_damage`、`campaign_pool_guard`、`console_seat`、`legacy_blast_shield`、`tel_gunner` 24/1、`ur77_line_charge` 102/2、`weapon_destruction_commit/queue/rays/wedge`）。
- `test_track_drop`：600 s 超时无输出（只源码检查 `VsPhysics.wakeById`，本卡未改该方法），未判定。
- `python tools/ai/workspace.py check`：PASS。交接未加条目：`AGENTS_HANDOFF.md` 已 6137/6144 字节，加一行即超预算，交整合会话决定。

## 7 风险与未知
- 客户端没有发射舰 ID，客户端穿模仍在 8 tick 结束；服务端延长穿模期间，客户端箭体可能在本机船体上短暂"插住"再被服务端位置拉回（纯画面，判定在服务端）。实机看是否明显；明显再另卡同步。
- 净空 hold 期间弹是 noPhysics：不会撞任何东西（含近距离敌机），最长到 100 tick。只在弹 2 格内还有本舰体素时才延长。
- 5 s 窗口内，敌我两船贴在 2 格以内时，打敌船的爆炸也会被取消（按"触发对象是发射舰一律不算"的取舍）。
- 船体缩放（VS scaling ≠1）时半径按船坞格计。
- 6 g 级前向加速 / 半个筋斗后回头追撞不在穿模保护内（见第 6 段）。
- 混装对地挂架出生点在两弹中缝。
- `isOwnShipBlast` 也被 MGS `guideMissile` 每 tick 用于 `ownHull`：发射后 5 s 内，弹在本舰 2 格内（含物理领先回推）时不近炸/不触碰引爆；每 tick 多一次探针（几次 VS 反射 + 线段格子预筛），20 发齐射实机看 MSPT。
- 性能：hold 期间每弹每 tick 一次探针（最多 ~50 段×每段约 5³ 格中心距离预筛，命中实心再精算），一般只持续 0–3 tick；20 发齐射实机看 MSPT。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
