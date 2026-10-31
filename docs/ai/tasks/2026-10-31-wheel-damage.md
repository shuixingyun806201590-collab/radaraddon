# WD-1 车轮 / 汽车轮胎 / 起落架机轮：中弹爆胎、打飞与扳手修理（同履带）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：草稿（待审卡）
- 来源：用户 10-31「然后那个轮子也要像履带一样有被破坏和修理的效果哦」；默认口径（协调定，已回给用户）：标准车轮 / 汽车轮胎 / 起落架机轮都算；伤害来源同履带；先爆胎再打飞；扳手按住修
- 执行：Claude Opus 5.5 / 高（协调会话派子 agent，先 A 后 B，同一工作树）；允许替代：无
- 准入：能推送 GitHub；无 CBC jar → 全源码 javac 与基线逐文件比（配方同 [WP-1](2026-10-31-wheel-perf.md) 第 4 段末，基线 3681 错）；整包构建交 Grok
- 审查：Claude Opus 5.5 / 最高（协调会话，不是执行会话；碰存档键 / 网络协议 / VS 物理）；审卡：Claude Fable 5.1；专责验收：无
- 基线：`integrate-20261014@8e3f6f20` ｜分支 `feat/wheel-dmg`，审后 `--no-ff` 进 `integrate-20261014`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关：[断履带 / 穿甲](../../../工作经验/lessons/track-damage.md)、[端轮打飞](../../../工作经验/lessons/track-wheel-kick.md)、[车轮](../../../工作经验/lessons/vs-wheels.md)、[起落架](../../../工作经验/lessons/landing-gear.md)、[车轮性能](../../../工作经验/lessons/wheel-perf.md)；技术卡已查，无
- 不许碰：履带的损伤数值与行为（`TrackDamage` / `TrackPlates` / 履带的全部门）；已有 Registry ID 与 NBT 键（只许新增）；主通道 `RadarAddonNetwork`；没受损车轮的物理（逐位不变）；TR-5 链条文件

## 1 目标与玩家可见结果
标准车轮、汽车轮胎、起落架机轮被大炮穿甲弹 / 机炮穿甲弹 / 破甲射流打中不再整块消失：
- 轮胎打穿 → **爆胎**：那一角塌下去（轮子按瘪了的半径接地）、滚阻大、侧向抓地差，开着往那边偏；画面轮胎变暗、瘪下去。
- 轮毂打坏 → **打飞**：整只轮子成实物飞出去（同端轮打飞），那一角落到支柱 / 车体上拖着走；画面只剩支柱。
- 扳手按住修：爆胎 8 s；打飞的 16 s（打飞的轮子在 6 m 内 = 捡回来装上，8 s）。修好恢复原样。
- 爆炸 / 破片 / 机枪弹 / 火焰不伤（同履带）；打飞以后剩下的支柱方块按普通方块（可被打掉）。

## 2 已证事实（文件:行号；协调 10-31 查，`8e3f6f20`）
- **现在没有任何保护**：车轮方块（`StandardWheelBlock` / `CarTireBlock` / `LandingGearBlock` / `FlatLandingGearBlock`，`strength(2.0F)`，`RadarAddonMod:793-797, 809-861, 901-917`）被 CBC 穿甲 / 局部伤害 / 爆炸当普通方块拆掉，RCWS 弹 `chip()`（`RcwsShellFlight:122-123`）。所有防护都只认 `instanceof TrackBlock` 或 `track_light` / `track_heavy`（`TrackArmor:30-32`、`MixinPartialBlockDamageManager:82-86`）。
- 履带的入口（照抄挂法）：CBC 大炮 `MixinAbstractBigCannonProjectile:65`、机炮 `MixinAbstractAutocannonProjectile:64` 经 `TrackArmorBridge.cbc`（`:22-32`，反射，返回 NOT_TRACK / IMMUNE / PENETRATE / STOP）；CBCMS / cbc_at 等由 `TrackShellScope`（`:59-88`）+ `MixinTrackShellGuard:15-18`（拦 `Level.setBlock`）兜；`NavalApImpact:62-65`；`RcwsShellFlight:118-121`；破甲射流 `WeaponDestructionService:517-520`；爆炸免疫 `TrackExplosionGuard`（`:21-31`）+ `CbcExplosionHooks:50` + 局部伤害 `MPBD:82-86 / 105-109`；`CampaignCbcHits:37`。认弹种 `TrackArmor.roundOf`（`:35-40`）+ `TrackDamage.armourPiercing`（`:109-116`）、快弹 `TrackArmor:43-47`。行状态已坏 / 甩掉时桥返回 NOT_TRACK 放行（`TrackArmorBridge:26`）。
- 履带伤害数：`FULL = 100`，`DMG_BIG = 120, DMG_HEAT = 120, DMG_AUTO = 38, DMG_AUTO_FAST = 45`（`TrackDamage:17, 42`）。
- 物理标志：`WheelCommand.TRACK_LOST = 4` → `deployed = 0`（不承重、不采样，`WheelCommand:47-54`、`WheelVehicleSolver:62`、`WheelBlockEntityBase:175-177`）；默认 `trackFlags()` = 0（`WheelBlockEntityBase:302-304`），经 `GroundDriveOverride.command` 进 `WheelCommand`（`:170-171`）。接触用 `WheelSpec.radius()` = `kind.radius`（`WheelSpec:35`，求解器 `:145, 149`）；侧向抓地 `latGrip`（`:334-335`）；滚阻 `:371-373`（`WheelTuning:34-38`）。
- 修理（照抄）：`TrackRepairClient`（按住使用键 + 手持 `create:wrench`，每 4 tick 一包，`:35-60`）→ `TrackRepairPacket`（履带通道 id 2，服务端校验已加载 / 乘客 / 扳手 / 距离，`:33-49`，现只认 `TrackBlockEntity`）→ `TrackBlockEntity.repairTick`（`:1204-1277`：`moving`、600 tick 过期、每包 +0.2 s 起步再按 tick 计、`REPAIR_SECONDS = 8`、`SPLICE_SECONDS = 16`、6 m 内找回实体）；不耗材料。`TrackWrenchEvents:42-58`（右键受损的取消、扳手挖不动）。
- 反馈：`TrackDamageFx.hit / destroyed / repair*`（`:35-74`），声音 `TRACK_HIT_SMALL / RICOCHET / HIT_BIG / SNAP / DESTROYED / REPAIR_*`（`ModSounds:163-171`）；坐车镜头抖 `TrackDriveFx.hit`（`:83-89, 168-173`）；明暗 `TrackRenderer.shade`（`:264-268`）。
- 打飞：`ThrownWheelEntity.drop`（`:90-150`）只认履带；`WheelDebris` 几何写死履带（`:113-166`），刚体 `step` / `kick` 本身通用；实体 NBT `Heavy/Idler/Ship/Row/Cell/Body`（`:296-322`），渲染用履带 geo（`ThrownWheelGeoModel:11-22`）。
- 渲染：`CarTireRenderer`（骨骼 `carrier / spring_u / spring_l / steer / wheel`，`:48-52`）；`LandingGearRenderer`（`WHEEL_BONES` = wheel、wheel_l / r、wheel_1..6，`:68-69`）；`StandardWheelBlock` 静态模型、无方块实体渲染器。
- 网络：履带通道 `radaraddon:track` 协议 5（id 2 C2S 修理、id 3 S2C `WheelVisualsPacket`），改语义要升协议（`TrackNetwork:9-25`）。
- 半径（m）：标准 0.5；起落架 0.25–0.70；汽车胎 0.70 / 1.00 / 1.50（`WheelKind:14-55`）。

## 3 设计（定死）
### A 损伤、物理、钩子、修理（先做）
- **新顶层纯类 `vehicle/wheel/WheelDamage`**：`FULL = 100`；状态 `OK / FLAT / GONE`（`state(tireHp, hubHp)`：hub ≤ 0 → GONE；否则 tire ≤ 0 → FLAT）。命中（不按几何分部位）：大炮穿甲 / 破甲射流 = 两样都打到 0（一发打飞）；机炮穿甲 38（快弹 45）全打轮胎、轮毂吃 50% → 3 发爆胎、6 发打飞（快弹 3 / 5）。认弹种直接用 `TrackArmor.roundOf` / `TrackDamage.armourPiercing`（同一份，不复制）。常量：`FLAT_RADIUS = 0.75`（瘪胎接地半径比）、`FLAT_LAT = 0.5`（侧向抓地比）、`FLAT_LON = 0.7`（纵向）、`ROLLING_FLAT = 0.08`、`REPAIR_FLAT_S = 8`、`REPAIR_GONE_S = 16`、`REFIT_RANGE = 6`。`flags(state)`：FLAT → 新位 `WheelCommand.WHEEL_FLAT = 32`；GONE → `TRACK_LOST`（4，语义同"这只轮子没了、不承重"）。
- **`WheelBlockEntityBase`（只对 `!kind().isTrack()`）**：新字段 `tireHp`、`hubHp`（满 = FULL）、`wheelGone`、`goneWheelId`（只存盘）、修理进度（同履带的四个）；新 NBT 键（只新增）`WheelTireHp` / `WheelHubHp`（double）、`WheelGone`、`WheelGoneId`（UUID，只存盘），客户端包另带 `WheelRepairDone` / `WheelRepairNeed`；旧档没键 = 满耐久。`trackFlags()` 基类默认改为 `WheelDamage.flags(state)`（`TrackBlockEntity` 的覆盖不动）。`applyWheelHit(round, fast, at, vel)`（服务端）：扣耐久 → 变 GONE 时调 `dropWheel(vel)`（A 里先只出特效，B 接实体）→ `setChanged` + `sendData` + 特效 + 叫醒船。
- **物理（纯类，同一份给仿真）**：`WheelSpec.radius()` = `kind.radius × (FLAT ? FLAT_RADIUS : 1)`（`cmd` 的 `WHEEL_FLAT`）；求解器 FLAT 时 μ 纵向 × FLAT_LON、`latGrip` × FLAT_LAT、滚阻 ROLLING_FLAT；GONE 走现成 `TRACK_LOST`（不承重）。**flags = 0 时与现状逐位相同**。主线程采样 `groundReach()` 不改（半径变小时多采不影响）。
- **钩子**：新顶层类 `vehicle/wheel/WheelArmor`（`isWheel(state)` = 上面四种方块且方块实体活着、未 GONE；`hit(level, pos, at, round, fast, vel)` 照 `TrackArmor.hit` 的坐标换算）。凡 `TrackArmor.isTrack(...)` 分流的地方一律并列加车轮：`TrackArmorBridge.cbc`（车轮 GONE → NOT_TRACK 放行）、`TrackShellScope.blocks`、`TrackExplosionGuard`、`CbcExplosionHooks` 过滤、`MPBD` 注册名单（加四种车轮方块的全部注册名）、`WeaponDestructionService` 射流（→ `applyWheelHit(HEAT)`）、`NavalApImpact`、`RcwsShellFlight`、`CampaignCbcHits`。外部 Mixin 仍只按类名反射，不硬引本模组实现。履带分支逐字不动。
- **修理**：`TrackRepairPacket` 服务端改为接受 `WheelBlockEntityBase`（`TrackBlockEntity` 的 `repairTick` 不动；基类新 `repairTick` 只给非履带：`moving` / 600 tick 过期 / 每包进度同履带；需时 FLAT 8 s、GONE 16 s，6 m 内找到打飞的轮子实体 = 8 s 并收回）；`TrackRepairClient` 目标改认 `WheelBlockEntityBase.damaged()`；`TrackWrenchEvents` 右键受损车轮同样取消。**履带通道协议 5 → 6**（id 2 语义扩到车轮），注释照格式加一行；`test_track_assets` 锁协议处只改值。
- **反馈**：新顶层类 `WheelDamageFx`（照 `TrackDamageFx`：火花 / 碎屑粒子，`TRACK_HIT_SMALL / RICOCHET / HIT_BIG`；爆胎加 `TRACK_SNAP` + 一股烟；打飞 `TRACK_DESTROYED`；修理三段声）。不新增声音事件。护目镜提示加两行（轮胎 / 轮毂耐久与状态）。
- **调试**：`/wheelbreak [tire|hub|repair]` + `/打坏车轮`（OP 2；最近 24 m 的非履带车轮，扫法照 `TrackDebugCommands:100-129`）。

### B 画面与打飞（A 过了再做）
- **渲染**：`CarTireRenderer` / `LandingGearRenderer` 轮子骨骼按 min(tire, hub) 变暗（式同 `TrackRenderer.shade`）；FLAT 时轮子骨骼 Y 向缩到 `FLAT_RADIUS`（以轮心为轴，与物理接地半径一致）；GONE 隐藏轮子骨骼（支柱 / 摇臂照画）。`StandardWheelBlock` 静态模型不改（卡上写明只有粒子 / 声音 / 物理）。
- **打飞**：`WheelDebris` 加通用构造（半径、半宽、质量由 `WheelKind` 给）；`ThrownWheelEntity` 加 `dropWheel(WheelBlockEntityBase, shellVel)`：轮心世界位姿生成，初速 = 船上该点速度 + 沿来弹方向 3 m/s + 向上 2 m/s，自旋 = 轮速 / 半径；实体 NBT / 生成数据只新增 `Kind`（`WheelKind` 名；旧实体没有 = 履带原式）；复用 `THROWN_WHEEL` 注册 ID。渲染：汽车胎用 `car_tire_*` geo 的 `wheel` 骨骼，起落架用对应 geo 的轮子骨骼，标准车轮不生成实体（只出特效）。
- **坐车反馈**：坐在这艘船上的人中弹镜头抖（照 `TrackDriveFx.hit`，同一份脉冲、同一衰减）。

### 明确不做
- 按命中几何分轮胎 / 轮毂部位；履带以外的新声音文件；轮子碎块；AI 车辆因爆胎换路线；履带任何数值。

## 4 验收（不许删改；要改先在卡上申请）
A
- [ ] `WheelDamage` 纯类单测：大炮 / 射流一发 GONE；机炮 3 发 FLAT、6 发 GONE（快弹 3 / 5）；机枪 / 破片 / 认不出 = 不伤；状态与 flags 正确。回归：旧代码没有这个类（测试在旧码上编译失败即算）。
- [ ] 物理不变：flags 0 时车轮类 7 个仿真全量输出与基线逐行相同（WP-1 口径，含 `test_track_sim` 全部指标值、`test_wheel_ground_exact` 通过）。
- [ ] 物理新场景（加进 `test_vs_wheel_sim` / `test_car_tire_sim` / `test_landing_gear_sim`，门不放宽旧的）：静止爆一只胎，那一角下沉 = r·(1 − FLAT_RADIUS) ± 1 cm；爆一只前胎直线 10 s 偏向爆胎侧（报偏航角，> 0）；同速滑行距离比完好短；打飞一只：那角落下、无 NaN、不弹起；飞机 50 m/s 着陆滑跑一只主轮爆胎不翻（报最大侧倾）。
- [ ] 钩子：源码契约检查——上面九处都认车轮、GONE 放行、外部 Mixin 不硬引本模组；履带的契约检查一条不改不删。
- [ ] 修理：协议 6、id 2 注释；修理纯逻辑单测（moving、600 tick 过期、8 / 16 s、6 m 收回）；履带修理的已有检查原样通过。
- [ ] 存档：新键只加；无键旧档 = 满耐久；写 → 读一致（单测或源码契约）。
- [ ] `/wheelbreak` 三个动作。

B
- [ ] 渲染契约：变暗式、FLAT 缩放 = `FLAT_RADIUS`、GONE 隐藏轮子骨骼；`art/` 下相关动画检查不受影响。
- [ ] `WheelDebris` 通用构造单测（汽车胎 / 起落架机轮各一：落地停住、不穿地、能量不涨、无 NaN）；实体新键只加、旧实体照读。
- [ ] 修理时 6 m 内的轮子实体被收回（单测或源码契约）。

全部
- [ ] 新类都是顶层类；无吞异常；新增静态状态停服清理；FakeLevel 先 `isLiveMinecraftLevel()`。
- [ ] 全源码 javac 与基线逐文件比无新增错误；`python tools/ai/workspace.py check` 过；履带全量 47 / 9974 与基线逐行同。
- [ ] 不构建 jar、不部署。
- [ ] 游戏内检查项（交整合卡）：机炮打汽车胎 3 发爆胎、那一角塌下去、开着跑偏；大炮一发打飞、轮子飞出去、那角拖地；扳手修好；飞机主轮爆胎着陆；爆炸不伤车轮；履带一切照旧；双端同 jar（协议 6）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服 / 换存档时清理
- [ ] 协议 / 存档键 / 注册 ID：履带通道协议 5 → 6；新 NBT 键 `WheelTireHp / WheelHubHp / WheelGone / WheelGoneId / WheelRepairDone / WheelRepairNeed`、实体 `Kind`；注册 ID 未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）

## 7 风险与未知
- 机炮弹打在支柱方块但视觉上轮子在格外（汽车胎外挂、起落架轮在格下）：命中判在方块上，不按轮子几何。
- 起落架收起时轮子在舱里，仍按方块挨打（同履带口径）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
（待审）
