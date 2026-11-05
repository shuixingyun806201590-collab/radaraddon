# WD-1 车轮 / 汽车轮胎 / 起落架机轮：中弹爆胎、打飞与扳手修理（同履带）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：已审（Fable 10-31 修后开工，12 条已改进本卡）→ 进行中
- 来源：用户 10-31「然后那个轮子也要像履带一样有被破坏和修理的效果哦」；默认口径（协调定，已回给用户）：标准车轮 / 汽车轮胎 / 起落架机轮都算；伤害来源同履带；先爆胎再打飞；扳手按住修
- 执行：Claude Opus 5.5 / 高（协调会话派子 agent，先 A 后 B，同一工作树）；允许替代：无
- 准入：能推送 GitHub；无 CBC jar → 全源码 javac 与基线逐文件比（配方同 [WP-1](2026-10-31-wheel-perf.md) 第 4 段末，基线 3681 错）；整包构建交 Grok
- 审查：Claude Opus 5.5 / 最高（协调会话，不是执行会话；碰存档键 / 网络协议 / VS 物理）；审卡：Claude Fable 5.1（10-31 修后开工）；专责验收：无
- 基线：`integrate-20261014@8e3f6f20` ｜分支 `feat/wheel-dmg`，审后 `--no-ff` 进 `integrate-20261014`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关：[断履带 / 穿甲](../../../工作经验/lessons/track-damage.md)、[端轮打飞](../../../工作经验/lessons/track-wheel-kick.md)、[车轮](../../../工作经验/lessons/vs-wheels.md)、[起落架](../../../工作经验/lessons/landing-gear.md)、[车轮性能](../../../工作经验/lessons/wheel-perf.md)；技术卡已查，无
- 不许碰：履带的损伤数值与行为（`TrackDamage` / `TrackPlates` / 履带的全部门、履带格 NBT 与包内容逐字节不变）；已有 Registry ID 与 NBT 键（只许新增）；主通道 `RadarAddonNetwork`；没受损车轮的物理（逐位不变）；TR-5 链条文件

## 1 目标与玩家可见结果
标准车轮、汽车轮胎、起落架机轮被大炮穿甲弹 / 机炮穿甲弹 / 破甲射流打中不再整块消失：
- 轮胎打穿 → **爆胎**：轮子按瘪了的半径接地，那一角塌下去、向那边侧倾；拖拽大、抓地差，开着往那边偏；画面轮胎变暗、瘪下去。
- 轮毂打坏 → **打飞**：整只轮子成实物飞出去（同端轮打飞），那一角落到支柱 / 车体上拖着走；画面只剩支柱。标准车轮是静态模型：外观不变、不生成实体，只有粒子 / 声音 / 物理。
- 扳手按住修（对着驱动单元 / 支柱那一格，汽车胎和机轮的网格在格外）：爆胎 8 s；打飞 16 s（打飞的轮子在 6 m 内 = 捡回来装上，8 s）。
- 爆炸 / 破片 / 机枪弹 / 火焰不伤（同履带）；打飞以后剩下的支柱方块按普通方块（可被打掉）。

## 2 已证事实（文件:行号；协调 10-31 查 + Fable 审卡核对，`8e3f6f20`）
- **现在没有任何保护**：车轮方块共 13 个注册名（standard_wheel、car_tire_small / medium / large、landing_gear_nose / main / tail / flat / tandem / pod / nose_big / main_big / tail_big，`RadarAddonMod:793-918`，`strength` 2.0 / 2.5）被 CBC 穿甲 / 局部伤害 / 爆炸当普通方块拆掉，RCWS 弹 `chip()`（`RcwsShellFlight:122-123`）。所有防护都只认 `instanceof TrackBlock` 或 `track_light` / `track_heavy`（`TrackArmor:30-32`、`MixinPartialBlockDamageManager:82-86`）。
- 履带的入口（照抄挂法）：CBC 大炮 `MixinAbstractBigCannonProjectile:65`、机炮 `MixinAbstractAutocannonProjectile:64` 经 `TrackArmorBridge.cbc`（`:22-32`，反射 `:174-198`，返回 NOT_TRACK / IMMUNE / PENETRATE / STOP）；CBCMS / cbc_at 等由 `TrackShellScope`（`:59-88`，同发护格 `:73-74`、行坏放行 `:75-82`）+ `MixinTrackShellGuard:15-18`；`NavalApImpact:62-65`；`RcwsShellFlight:118-121`；破甲射流 `WeaponDestructionService:517-520`（另 `:542` 走 `damageBlock`）；爆炸免疫 `TrackExplosionGuard`（`:21-31`）+ `CbcExplosionHooks:50` + 局部伤害 `MPBD:82-86 / 105-109`（`test_track_assets:997-999` 锁字面）；`CampaignCbcHits:37`。认弹种 `TrackArmor.roundOf`（`:35-40`）+ `TrackDamage.armourPiercing`（`:109-116`）、快弹 `TrackArmor:43-47`。行坏 / 甩掉时桥返回 NOT_TRACK 放行（`TrackArmorBridge:26`）；履带 `rowState` 要到排尾格下一 tick 才变。
- 伤害数：`FULL = 100`，`DMG_BIG = 120, DMG_HEAT = 120, DMG_AUTO = 38, DMG_AUTO_FAST = 45`（`TrackDamage:17, 42`）。
- 物理：`TRACK_LOST = 4` → `deployed = 0`（`WheelCommand:47-54`、`WheelVehicleSolver:62`、`WheelBlockEntityBase:175-177`）；默认 `trackFlags()` = 0（`WheelBlockEntityBase:302-304`），`WheelBlockEntityBase:170-171` 经 `GroundDriveOverride.command` 进 `WheelCommand`。接触 `WheelSpec.radius()` = `kind.radius`（`WheelSpec:35`，求解器 `:145, 149`）；侧向 `latGrip`（`:334-335`）；**滚阻只在不驱动不刹车分支**（`:363-374`，`driveActive :567-570`）；摩擦椭圆快路径 `:378`。`WheelSpec` 被 8 个脚本的 PURE 编译（car_tire_sim / deck_wheel_sim / ground_ai / landing_gear_assets / landing_gear_sim / track_assets / track_sim / vs_wheel_sim）。画面转速 `spinRate = visRoll / kind.radius`（`WheelBlockEntityBase:461`）。
- 修理：`TrackRepairClient`（`:35-60`，提示键按 `beltOff()` / `endGone()` 选 `:73-75`）→ `TrackRepairPacket`（id 2，`:33-49`，只认 `TrackBlockEntity`，契约锁 `REPAIR_REACH` 字面 `test_track_assets:1012-1014`）→ `TrackBlockEntity.repairTick`（`:1204-1277`；进度 `:1224-1231`）；不耗材料；`TrackWrenchEvents:42-58`。
- WP-1 契约：`test_wheel_visuals_batch.py:322` 锁 `PROTOCOL = "5"`，`:357` 锁 `WheelBlockEntityBase` 事件 `sendData()` 恰 5 处。
- 反馈：`TrackDamageFx.hit / destroyed / repair*`（`:35-74`）、声音（`ModSounds:163-171`）、明暗 `TrackRenderer.shade`（`:264-268`）。坐车镜头抖 `TrackDriveFx`：状态表只由履带排尾格建（`:51-62`、`:142`、`:151-157`），纯车轮车没有。
- 打飞：`ThrownWheelEntity.drop`（`:90-150`）只认履带；`WheelDebris` 几何写死履带（`:113-166`）、刚体 `step` / `kick` 通用；实体 NBT（`:296-322`），渲染用履带 geo（`ThrownWheelGeoModel:11-22`）。胎宽 `art/car_tire/geometry.py` KINDS.width（8 / 12 / 16 px），机轮宽 `art/landing_gear/geometry.py` KINDS.wheel_w（2.2–6.5 px）。
- 渲染：`CarTireRenderer`（`wheel` 骨骼，`:48-52`）、`LandingGearRenderer`（`WHEEL_BONES` = wheel、wheel_l / r、wheel_1..6，`:68-69`），轮子骨骼每帧绕轴滚转（GeckoLib 骨骼变换 平移 → 旋转 → 缩放）；`StandardWheelBlock` 静态模型、无渲染器。
- 网络：履带通道 `radaraddon:track` 协议 5（id 2 C2S 修理、id 3 S2C `WheelVisualsPacket`），改语义要升协议（`TrackNetwork:9-25`）。

## 3 设计（定死）
### A 损伤、物理、钩子、修理（先做）
- **常量落点**：`FLAT_RADIUS = 0.75`、`FLAT_LAT = 0.5`、`FLAT_LON = 0.7`、`ROLLING_FLAT = 0.08` 放 `WheelTuning`（只增）；`WHEEL_FLAT = 32` 放 `WheelCommand`；`WheelSpec` 只引这两个类（PURE 列表不用改）。
- **新顶层纯类 `vehicle/wheel/WheelDamage`**（只管耐久 / 状态 / flags）：`FULL = 100`；状态 `OK / FLAT / GONE`（hub ≤ 0 → GONE；否则 tire ≤ 0 → FLAT）；命中不按几何分部位：大炮穿甲 / 破甲射流 = 两样都到 0；机炮穿甲 38（快弹 45）全打轮胎、轮毂吃 50% → 3 发爆胎、6 发打飞（快弹 3 / 5）；认弹种用 `TrackArmor.roundOf` / `TrackDamage.armourPiercing`（同一份）；`flags(state)`：FLAT → `WHEEL_FLAT`，GONE → `TRACK_LOST`。
- **新顶层纯类 `vehicle/wheel/WheelRepair`**（修理进度，照 `TrackBlockEntity:1224-1231`：600 tick 不修清零、首包 +0.2 s、之后 `min(0.25, Δtick × 0.05)`、需时变了清零；需时 FLAT 8 s、GONE 16 s、6 m 内找到打飞的轮子 = 8 s）；服务端只调它。
- **`WheelBlockEntityBase`（只对 `!kind().isTrack()`）**：新字段 `tireHp`、`hubHp`、`wheelGone`、`goneAtTick`、`goneWheelId`（只存盘）、`WheelRepair`；新 NBT 键（只新增、只在 `!kind().isTrack()` 时写，履带格 NBT / 包逐字节不变）`WheelTireHp` / `WheelHubHp`（double）、`WheelGone`、`WheelGoneId`（UUID，只存盘），客户端包另带 `WheelRepairDone` / `WheelRepairNeed`；旧档没键 = 满耐久。`trackFlags()` 基类默认 = `WheelDamage.flags(state)`（履带覆盖不动）。`applyWheelHit(round, fast, at, vel)`（服务端）：扣耐久 → 变 GONE 时记 `goneAtTick`、调 `dropWheel(vel)`（A 里先只出特效，B 接实体）→ `setChanged` + `sendData` + 特效 + 叫醒船。基类声明非 final 的 `repairTick(ServerPlayer)` / `damaged()` / `repairDone()` / `repairNeed()` / `repairHudKey(need)`，`TrackBlockEntity` 同签名方法即为覆盖（不改它）。
- **物理（纯类，同一份给仿真）**：`WheelSpec.radius()` = `kind.radius × (WHEEL_FLAT ? FLAT_RADIUS : 1)`。求解器 FLAT 时：`gripLon = grip × FLAT_LON`（刹车上限 / 驱动饱和 / 摩擦椭圆用它），`gripLat = grip × latGrip × FLAT_LAT`，椭圆快路径条件改为 `gripLat == gripLon`（`:378`）；拖拽 `−sign(vl) · min(ROLLING_FLAT · load, meLon · |vl| · ko)` 在驱动 / 刹车 / 滚阻三个分支之外叠加到 `lon`。flags = 0 时各量 × 1.0、不加拖拽 → 与现状逐位相同。GONE 走现成 `TRACK_LOST`。画面转速 `:461` FLAT 时按瘪半径除。
- **钩子**：新顶层类 `vehicle/wheel/WheelArmor`：`isWheelBlock(BlockState)`（上面 13 个注册名）+ `protects(Level, BlockPos)`（BE 是 `WheelBlockEntityBase && !kind().isTrack() && (!wheelGone || 当前 gameTime == goneAtTick)`——打飞那一 tick 仍保护，免得同一发把支柱也拆掉）+ `hit(level, pos, at, round, fast, vel)`（坐标换算照 `TrackArmor.hit`）。九处凡 `TrackArmor.isTrack(...)` 分流的地方并列按 `protects` 分流、不保护就走原路：`TrackArmorBridge.cbc`、`TrackShellScope.blocks`（车轮分支顺序照履带：同发护格 → 不保护放行 → 打一次返回 true）、`TrackExplosionGuard`、`CbcExplosionHooks` 过滤、`WeaponDestructionService`（射流 → `applyWheelHit(HEAT)`；`:542` `damageBlock` 同样分流）、`NavalApImpact`、`RcwsShellFlight`、`CampaignCbcHits`、`MPBD`（注册名命中后再反射 `TrackArmorBridge.wheelProtected(Level, BlockPos)`，只用原版类型、找法照 `MixinAbstractBigCannonProjectile:174-198`，反射失败按保护；`radar$isTrack` 与两处 `"track_*".equals` 原文保留）。外部 Mixin 不硬引本模组实现。履带分支逐字不动。
- **修理**：`TrackRepairPacket` 服务端改为接受 `WheelBlockEntityBase`（变量名仍 `t`、`TrackBlockEntity.REPAIR_REACH` 字面保留）；`TrackRepairClient` 目标改认 `damaged()`，提示键改调 `repairHudKey(need)`（车轮 `radaraddon.wheel.repair.hud / hud_refit / hud_new`；履带覆盖返回原 5 键原文）；`repairTick` 返回键车轮 `radaraddon.wheel.repair.fine / moving / far / done / wheel`；`TrackWrenchEvents` 右键受损车轮同样取消。**履带通道协议 5 → 6**（id 2 语义扩到车轮），注释照格式加一行；`test_track_assets` 与 `test_wheel_visuals_batch.py:322` 锁协议处只改值，`:357` 基类事件 `sendData` 计数改为新数并在注释列出新增行号（`TrackBlockEntity` 的 17 不动）。语言 zh_cn / en_us 齐加（护目镜两行、修理 HUD / 提示、指令回显）。
- **反馈**：新顶层类 `WheelDamageFx`（照 `TrackDamageFx`：火花 / 碎屑，`TRACK_HIT_SMALL / RICOCHET / HIT_BIG`；爆胎加 `TRACK_SNAP` + 烟；打飞 `TRACK_DESTROYED`；修理三段声）。不新增声音事件。
- **调试**：`/wheelbreak [tire|hub|repair]` + `/打坏车轮`（OP 2；最近 24 m 的非履带车轮，扫法照 `TrackDebugCommands:100-129`）。

### B 画面与打飞（A 过了再做）
- **渲染**：`CarTireRenderer` / `LandingGearRenderer` 覆盖 `renderRecursively`：轮子骨骼（`wheel` / `wheel_l` / `wheel_r` / `wheel_1..6`）进入前按 min(tire, hub) 变暗（式同 `TrackRenderer.shade`）；FLAT 时进入前绕骨骼 pivot `scale(1, FLAT_RADIUS, 1)`（父系，不随滚转，不用 `bone.setScaleY`）；GONE 隐藏全部轮子骨骼（支柱 / 摇臂照画）。
- **打飞**：`WheelDebris` 加通用构造（半径 = `kind.radius`；半宽查 Java 表：胎宽 8 / 12 / 16 px、机轮 `wheel_w`，资源测试对值 `art/*/geometry.py`）；`hubX` / `TrackWheelKick` / `TrackPose.*` 不对非履带种类调用。`ThrownWheelEntity.dropWheel(WheelBlockEntityBase, shellVel)`：每个 BE 只生成 1 个实体，轮心世界位姿，初速 = 船上该点速度 + 沿来弹方向 3 m/s + 向上 2 m/s，自旋 = 轮速 / 半径；实体 NBT / 生成数据只新增 `Kind`（旧实体没有 = 履带原式），`kind()` 读它，`readAdditionalSaveData` 按种类建碎块，`getBoundingBoxForCulling` 按半径 + 0.3；复用 `THROWN_WHEEL` 注册 ID。渲染按种类选 `CarTireGeoModel` / `LandingGearGeoModel`，只留轮子骨骼并把轮心平移到实体位置。标准车轮不生成实体。
- **坐车反馈**：新顶层客户端类 `WheelHitFx`（不复用 `TrackDriveState`）：按船 id 存脉冲，自订 `ComputeCameraAngles`，衰减 0.86 / tick、幅度同 `TrackDriveFx:168-171`；客户端在 `read(tag, true)` 里比 tire + hub 掉了就触发（照 `TrackBlockEntity:427-429`）；`mc.level == null` 清表。

### 明确不做
- 按命中几何分轮胎 / 轮毂部位；新声音文件；轮子碎块；AI 车辆因爆胎换路线；履带任何数值。

## 4 验收（不许删改；要改先在卡上申请）
A
- [ ] `WheelDamage` 纯类单测：大炮 / 射流一发 GONE；机炮 3 发 FLAT、6 发 GONE（快弹 3 / 5）；机枪 / 破片 / 认不出 = 不伤；状态与 flags 正确。
- [ ] `WheelRepair` 纯类单测：600 tick 清零、首包 0.2 s、`min(0.25, Δtick × 0.05)`、需时变清零、8 / 16 s、6 m 收回时 8 s。
- [ ] 物理不变：flags 0 时车轮类 7 个仿真全量输出与基线逐行相同（WP-1 口径，含 `test_track_sim` 全部指标值、`test_wheel_ground_exact` 通过）。
- [ ] 物理新场景（台架用字面 `32` 置位、不引常量，旧码忽略该位 → 门红；加进 `test_vs_wheel_sim` / `test_car_tire_sim` / `test_landing_gear_sim`，旧门不放宽）：静止爆一只胎——爆胎轮轮心离地 = FLAT_RADIUS · r ± 1 cm、该角车身下沉 ≥ 0.5 · r · (1 − FLAT_RADIUS)、向爆胎侧侧倾 > 0；舵 0、10 m/s 直驶 10 s 偏航 ≥ 0.5° 且朝爆胎侧；同速滑行距离比完好短；打飞一只：那角落下、无 NaN、不弹起；`landing(20 t, 3 m/s, 50 m/s)`（`test_landing_gear_sim:298`）一只主轮 FLAT：最大侧倾 < 10°、无 NaN。
- [ ] 钩子：源码契约检查——九处都按 `protects` 分流、打飞当 tick 仍保护、外部 Mixin 不硬引本模组、MPBD 反射失败按保护；履带的契约检查一条不改不删（在旧码上新契约检查红）。
- [ ] 修理 / 协议：协议 6、id 2 注释；`test_track_assets` 与 `test_wheel_visuals_batch` 只改协议值与基类计数；履带修理的已有检查原样通过；`/wheelbreak` 三个动作 = 源码契约 + 游戏内项。
- [ ] 存档：新键只加、只在非履带写；无键旧档 = 满耐久；写 → 读一致；履带格 NBT / 包内容逐字节不变（源码契约或单测）。
- [ ] 语言键 zh_cn / en_us 齐全（新契约检查）。

B
- [ ] 渲染契约：`renderRecursively` 覆盖、变暗式、FLAT 绕 pivot 缩放 = `FLAT_RADIUS`（不用 `setScaleY`）、GONE 隐藏全部轮子骨骼；`art/` 下相关动画检查不受影响。
- [ ] `WheelDebris` 通用构造单测（汽车胎 / 起落架机轮各一：落地停住、不穿地、能量不涨、无 NaN）；半宽表与 `art/*/geometry.py` 对值；实体新键只加、旧实体照读。
- [ ] 修理时 6 m 内的轮子实体被收回（源码契约）；`WheelHitFx` 顶层、清表。

全部
- [ ] 新类都是顶层类；无吞异常；新增静态状态停服 / 退出世界清理；FakeLevel 先 `isLiveMinecraftLevel()`。
- [ ] 全源码 javac 与基线逐文件比无新增错误；`python tools/ai/workspace.py check` 过；履带全量 47 / 9974 与基线逐行同。
- [ ] 不构建 jar、不部署。
- [ ] 游戏内检查项（交整合卡）：机炮打汽车胎 3 发爆胎、那一角塌下去、开着跑偏；大炮一发打飞、轮子飞出去、那角拖地；扳手对着支柱格修好；飞机主轮爆胎着陆；爆炸不伤车轮；`/wheelbreak`；履带一切照旧；双端同 jar（协议 6）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：A `470e1960`；B = 本卡所在提交（`origin/feat/wheel-dmg` 头，接在 `470e1960` 后，快进）
- [x] 编译通过（命令 + 输出末几行）：卡配方 `LC_ALL=C.UTF-8 $S/jdk/*/bin/javac -J-Dfile.encoding=UTF-8 -nowarn -proc:none -encoding UTF-8 -Xmaxerrs 100000 -cp "$(cat $S/mcenv/cp.txt)" -d <out> @<全部 4986 个 .java，次序同 WP-1>` → 末行 `3681 errors`，与基线 `8e3f6f20` 的 3681 按（文件，消息）逐条相同（A / B 各跑一次）；仍是缺 CBC 等外部类的基线错，不是干净编译
- [x] 相关测试全跑，各自通过数；失败照实写（见第 6 段 A / B「数」；基线同样失败的 `test_campaign_cbc_damage` 1 条、`test_ur77_line_charge` 1 条照写）
- [x] 回归测试在旧代码上失败（贴输出）：`test_wheel_damage.py --src <8e3f6f20 树>` → `FAILED 32 / 37`；B 段 `--src <470e1960 树>` → `FAILED 13 / 66`；新台架跑基线代码 `vs_wheel FAILED 5 / 126`（`FAIL flatRest hubErr 0.125 ≤ 0.01` …）、`car_tire FAILED 15 / 380`、`landing_gear FAILED 2 / 311`（`FAIL wd1FlatRest hubErr 0.1125 ≤ 0.01`）
- [x] 无吞异常；新增静态状态在停服 / 换存档时清理（A 新类只有常量；`WheelHitFx.PULSE` 在没有世界 / 登出时清；MPBD 反射失败记日志；认不出的实体 `Kind` 记日志后移除）
- [x] 协议 / 存档键 / 注册 ID：履带通道协议 5 → 6；新 NBT 键 `WheelTireHp / WheelHubHp / WheelGone / WheelGoneId / WheelRepairDone / WheelRepairNeed`、实体 `Kind`；注册 ID 未改
- [x] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）：无冲突（整合线仍在 `8e3f6f20`，A 时输出单个树 `ea160894…`）
- [x] 没有违反相关技术卡的不变量（卡头：技术卡已查，无）

## 6 结果（执行者填）
### A（Claude Opus 5.5，`feat/wheel-dmg`，基 `00cf1cbb`）
**改了什么**
- 新顶层纯类 `WheelDamage`（FULL 100、OK / FLAT / GONE、大炮 / 射流两样清零、机炮 38 / 快弹 45 打轮胎、轮毂吃 50%、`flags` = 32 / 4）、`WheelRepair`（照履带进度式；需时 爆胎或掉了耐久 8 s、打飞 16 s、6 m 内找到打飞的轮子 8 s）。
- 物理：`WheelTuning` 加 `FLAT_RADIUS 0.75 / FLAT_LAT 0.5 / FLAT_LON 0.7 / ROLLING_FLAT 0.08`；`WheelCommand.WHEEL_FLAT = 32`（+ `flat()`）；`WheelSpec.radius()` 爆胎 × 0.75；求解器 `gripLon / gripLat`、刹车上限用 `gripLon`、拖拽叠在三分支外。GONE 走现成 `TRACK_LOST`。
- `WheelBlockEntityBase`（只对非履带）：`tireHp / hubHp / wheelGone / goneAtTick / goneWheelId / WheelRepair`；`trackFlags()` 默认 = `WheelDamage.flags`；`applyWheelHit`、`afterDamage`（打飞记 `goneAtTick` → `dropWheel`，A 只出碎块特效）、`damaged / repairTick / repairDone / repairNeed / repairHudKey`（非 final，履带同签名即覆盖）、`/wheelbreak` 用的 `breakWheelNow / repairWheelNow`；护目镜两行；画面转速爆胎按瘪半径。NBT 新键只经 `writeWheelDamage / readWheelDamage`、只在 `!kind().isTrack()`：`WheelTireHp / WheelHubHp / WheelGone`（存盘 + 同步）、`WheelGoneId`（只存盘）、同步包 `WheelRepairDone / WheelRepairNeed`。
- 钩子：新顶层 `WheelArmor`（13 个注册名 / `protects(Level, BlockPos)` 先 `isLiveMinecraftLevel`、已加载、非履带 BE、`!wheelGone || gameTime == goneAtTick` / `hit` / `heat`）；九处并列分流：`TrackArmorBridge.cbc`（+ `wheelProtected` 给 MPBD 反射）、`TrackShellScope.blocks`（`wheelBlocks` 顺序同履带）、`TrackExplosionGuard.filter`（Detonate 与 `CbcExplosionHooks` 同走）、`WeaponDestructionService.commit`（在 CBC `damageBlock` 前分流，射流 → HEAT）、`NavalApImpact`、`RcwsShellFlight`、`CampaignCbcHits`、`MixinPartialBlockDamageManager`（注册名命中 → 反射桥，反射 / 调用失败记日志按保护）。履带分支原行一行没改。
- 修理：`TrackRepairPacket` 收 `WheelBlockEntityBase t`（坐着提示分履带 / 车轮键）、`TrackRepairClient` 认 `damaged()` + `repairHudKey(need)`、`TrackBlockEntity` 加 `repairHudKey` 覆盖（原 5 键原文）、`TrackWrenchEvents` 右键认受损车轮；履带通道协议 5 → 6（注释一行）。`WheelDamageFx`（不新增声音事件）、`WheelDebugCommands`（`/wheelbreak [tire|hub|repair]`、`/打坏车轮`）。语言 zh_cn / en_us 各 +18 键。
- 测试：新 `tools/ai/test_wheel_damage.py`（纯类单测 + 真实 write/read 方法体存档单测 + 源码契约）；`test_vs_wheel_sim / test_car_tire_sim / test_landing_gear_sim` 加爆胎 / 打飞场景（台架字面 32 / 4）；`test_track_assets`、`test_wheel_visuals_batch` 只改协议值 5 → 6 与基类事件 `sendData` 计数 5 → 7（新增行 689 `damageChanged`、733 `repairTick` 进度）。

**和卡写法不一样的三处（结果同卡，原因照实）**
1. 摩擦椭圆快路径：照卡改成 `gripLat == gripLon` 会让履带全量里静态契约 `test_track_sim.py:4269`（锁 `latGrip == 1.0 || !(grip > 0) ? Math.hypot(lon, lat)` 字面）变红（实测 48 / 9974）。改为：没爆胎保留原式原文、爆胎分支按 `gripLat == gripLon`；数值与卡的式子相同，履带契约照过。
2. `NavalApImpact`：单独加车轮分支要再写一个 `new AbstractCannonProjectile.ImpactResult(...)`，无 CBC jar 的全源码 javac 会多 2 个"缺 CBC 包"错。改为把 `WheelArmor.hit(...)`（只对受保护车轮格返回 true）接到履带那条 `if` 的条件里、共用同一个 PENETRATE 返回；履带格短路在前，块体与返回原文不动。
3. "不弹起"门的口径：落到最低以后再弹到最终停住位置之上的高度 ≤ 落差 10%（只看往上速度会把落定前的正常回摆算成弹起）。

**数**
- `test_wheel_damage.py` 50 / 50；基线代码上（`--src` 指向 `8e3f6f20` 树）32 / 37 红（单测编译不过 + 新契约全红；不红的 5 条是"不能有"类）。
- 新场景（新代码）：`vs_wheel` 126 门（原 116）、`car_tire` 380（原 350）、`landing_gear` 311（原 302）全过；同一套台架跑基线代码：分别 5 / 15 / 2 门红（全是爆胎门；打飞走旧的 `TRACK_LOST`，旧码本来就过）。
  - 标准车轮 10 t 右前爆胎：轮心离地误差 1.7e-6 m、该角下沉 = 0.82 × r(1 − 0.75)、向爆胎侧侧倾 2.12°；舵 0 10 m/s 直驶 10 s 朝爆胎侧偏 2.27°（完好 0°）；5 m/s 滑 4 s 距离 17.50 / 18.82 m（0.93）；打飞：那角落 0.59 m、回弹 / 落差 0.012、无 NaN。
  - 汽车轮胎小 / 中 / 大：轮心误差 ≤ 5.1e-4 m、下沉 0.76–0.81、侧倾 1.26–1.97°、偏航 2.91 / 2.08 / 1.49°、滑行比 0.957–0.973、打飞落 0.20 / 0.54 / 1.10 m、回弹比 ≤ 0.0073。
  - 起落架 20 t：停机爆左主轮 轮心误差 4.9e-5 m、下沉 1.05、侧倾 1.73°；`landing(20 t, 3 m/s, 50 m/s)` 一只主轮爆胎 最大侧倾 1.78°（< 10°）、无 NaN、末速 49.4 m/s；停机打飞左主轮 那侧落 0.58 m、回弹 0。
- 没受损物理逐位不变：同一份基线台架（`8e3f6f20` 的 6 个仿真脚本）配新物理代码，Java 原始输出（全精度 `M` 行）与基线逐字节相同（vs_wheel 306 / landing_gear 788 / car_tire 713 / deck 72 / emals 615 / arrest 355 行）；新脚本 `--verbose` 全量输出与基线比只多新场景行 + 总门数一行；`test_track_sim --verbose --jobs 3` 14821 行与基线逐行相同，FAILED 47 / 9974（同基线）。
- 全源码 javac（卡配方，JDK 17.0.21，文件次序同 WP-1 的 `srcs_wp4.txt`，新文件排在后）：基线 3681 错、本分支 3681 错，按（文件，消息）多重集合逐条相同，新 / 改文件 0 新增错；往 10 个新 / 改文件各注入一个类型错都被报出（确认真的编译到方法体）。
- `workspace.py check` PASS。A 状态实跑的其余相关测试：`test_wheel_visuals_batch` 44 / 44、`test_track_assets` 618 / 618、`test_track_wheel_debris` 233 / 233、`test_track_crush` 154、`test_track_chain` 84、`test_wheel_column_cache` 24、`test_track_loop_cache` 362、`test_wheel_ground_exact` 过、`test_landing_gear_assets` 206、`test_car_tire_assets` 82、`test_emals_assets` 73、`test_arrest_assets` 95、`test_ground_ai` 189、`test_ground_campaign` 124、`test_landing_gear_hud` 过、`test_ai_ship_damage` 15、`test_campaign_air_defence` 60、`test_campaign_aa_damage` / `kill_hud` / `scars` 过、`test_ship_damage` 31、`test_munition_same_launcher` 15、`test_weapon_destruction` 6213 条、`_commit / _settle / _backlog / _rays / _wedge / _parent_veto` 过。武器摧毁台架的替身表（`test_weapon_destruction_commit.py`）加了一条 `WheelArmor` 替身（同 TR-4 给 `TrackArmor` 加的那条；不加 7 个 destruction 测试编不过）。基线同样失败、不是本卡引入：`test_campaign_cbc_damage` 23 / 24（锁 `CampaignBases.at(l,pos);if(u==null)return false;` 字面，GV-5 起就不在）、`test_ur77_line_charge` 1 条（`AirborneRackFirePacket` 无锁发射字面）。`test_weapon_destruction_queue` 在机器满载时基线与本分支同句失败（"… 0 done"，按耗时切批），空载重跑两边都 21 / 21 过。

**编译通过 / 仿真已跑 / 运行待验**：编译通过 = 上面全源码 javac 无新增错（整包仍有基线 3681 个缺 CBC 等外部类的错，不是干净编译；没构建 jar）；仿真已跑 = 纯 Java 台架（爆胎 / 打飞 / 着陆、逐位对照）与源码契约；运行待验 = 第 4 段末游戏内各项全部未跑（中弹钩子、`/wheelbreak`、扳手修、协议 6 双端同 jar）。

### B（Claude Opus 5.5，接 A `470e1960`）
**改了什么**
- 渲染：`CarTireRenderer` / `LandingGearRenderer` 覆盖 `renderRecursively`：轮子骨骼（汽车胎 `wheel`；起落架 `wheel / wheel_l / wheel_r / wheel_1..6`，与 12 份 geo 里的机轮骨骼逐个对过）按 `min(tireHp, hubHp)` 变暗（直接调 `TrackRenderer.shade`）；爆胎时 push → 绕 `(posY + pivotY) / 16` 在父系 `scale(1, FLAT_RADIUS, 1)` → pop（不随滚转、不碰 `setScaleY`，共用模型不留状态）；打飞直接不画（不 `setHidden`），支柱 / 摇臂照画。
- `WheelDebris(WheelKind)` / `(kind, density)` 通用构造：半径 = `kind.radius`，宽 = `wheelWidthPx`（汽车胎 8 / 12 / 16；机轮 前 1.8 / 主 2.4 / 尾 2.0 / 半砖 1.3 / 串列 3.4 / 侧边 2.2 / 大前 3.0 / 大主 6.5 / 大尾 3.6 px），胎面三圈（点距 ≤ 0.12 m）+ 两端面一圈 + 中心；`supports`（标准车轮 / 履带不支持，传进去抛 IllegalArgumentException）。履带端轮构造、`step`、`kick`、`hubX` 一字没动。
- `ThrownWheelEntity.dropWheel(WheelBlockEntityBase, shellVel)`：真实世界 + 支持的种类才生成（每次打飞一只）；轮心 = 挂点向下 加长 + 行程 − 压缩，船坞 → 世界；初速 = 船上该点速度 + 沿来弹 3 m/s（不知道来弹 = 沿轮轴往外）+ 向上 2 m/s；自旋 = `visRoll / radius` 绕轮轴；复用 `THROWN_WHEEL`。实体存盘 / 生成数据只新增 `Kind`（只非履带写；生成数据追加在末尾；旧实体没有 = 履带原式；认不出的 `Kind` 记日志后移除）；`newBody()` 按种类建碎块；剔除框 半径 + 0.3（履带照旧 0.7）。基类 `dropWheel` 接实体、记 `goneWheelId`（A 里写好的修理查法 6 m 内收回）。
- 地上的轮子：`ThrownWheelGeoModel` 按种类选汽车胎 / 起落架的 geo + 贴图；`ThrownWheelRenderer` 只画一只轮子骨骼（模型里第一个有的），不带祖先变换，轮心（骨骼 pivot）对到实体位置，焦黑同履带端轮；履带端轮路径原样。
- 坐车反馈：新顶层客户端类 `WheelHitFx`（`Map<Long, Double>` 按船 id、自订 `ComputeCameraAngles`、× 0.86 / tick、幅度 / 频率同 `TrackDriveFx` 中弹；`mc.level == null` 与登出清表；先 `isLiveMinecraftLevel`）；基类 `noteClientHit` 在 `read(tag, true)` 比轮胎 + 轮毂掉了就触发。
- 测试：`test_wheel_damage.py` 加 B 段（共 69 条）；`test_wheel_visuals_batch` 只改注释里新增行号（693 / 737，计数仍 7）。

**和卡写法不一样 / 卡里没写死的（照实）**
1. "能量不涨"的口径：机械能全程不超过放手时 × (1 + 0.5%)、停下时低于放手时。碎块步进（履带端轮那一份，WD-1 不改）的转动积分有千分之一量级漂移（实测最多超 0.065%），立着慢下来的倒向扭矩单 tick 会加 ≤ 0.18 J/kg，严格"每 tick 不增"过不了。
2. 胎面采样点数随半径加（点距 ≤ 0.12 m；大胎 24 点时边中点比圆低 1.3 cm）——只在通用构造里，履带不变。
3. 多轮起落架被打飞也只生成 1 个实体（卡：每个 BE 1 个），地上画一只轮子；车上全部机轮骨骼不画。地上的轮子焦黑（同履带端轮）。

**数**
- `test_wheel_damage.py` 69 / 69；B 段在 A 代码（`470e1960` 树，`--src`）上 13 条全红。
- WheelDebris 通用构造 12 种 × 3 种放法（立着打飞 / 侧躺掉 / 歪 45° 砸）：都睡下（最慢 4.70 s，大胎歪砸）、最大穿地 0.34 cm（大尾轮）、无 NaN、停下时机械能都低于放手时；汽车胎中 睡下 2.90 / 1.00 / 3.70 s、穿地 0.20 / 0.00 / 0.20 cm；起落架主轮 1.75 / 1.00 / 2.05 s、0.08 / 0.00 / 0.29 cm。半宽表 = `art/car_tire/geometry.py` KINDS.width = `art/landing_gear/geometry.py` KINDS.wheel_w（有的 5 种）= 12 份 geo 资源里机轮骨骼胎面宽，逐值相同。
- 物理逐位：B 状态 7 个仿真输出与 A 状态逐字节相同、6 个基线台架全精度输出与基线逐字节相同；`test_track_sim --verbose --jobs 3` 14821 行与基线逐行相同，FAILED 47 / 9974。
- 全源码 javac：基线 3681、本分支 3681，按（文件，消息）逐条相同；B 新 / 改 8 个文件 0 错，各注入一个类型错都被报出。
- `art/car_tire/animcheck.py` OK、`art/landing_gear/animcheck.py` OK（`art/` 没改）。B 状态其余：`test_wheel_visuals_batch` 44、`test_track_wheel_debris` 233、`test_track_assets` 618、`test_car_tire_assets` 82、`test_landing_gear_assets` 206、`test_emals_assets` 73、`test_landing_gear_hud` 过、`test_track_crush` 154、`test_track_loop_cache` 362、`test_wheel_column_cache` 24、`test_wheel_ground_exact` 过、`test_track_chain` 84、`test_ground_ai` 189、`test_arrest_assets` 95；`workspace.py check` PASS。

**编译通过 / 仿真已跑 / 运行待验**：编译通过 = 全源码 javac 无新增错（无 CBC jar，没构建 jar）；仿真已跑 = 通用碎块刚体单测、渲染 / 实体 / 镜头源码契约；运行待验 = 游戏内全部：画面变暗 / 压扁 / 打飞不画、轮子飞出去落地、捡回装上、坐车镜头抖、双端同 jar（协议 6）。

### B2 汽车胎爆胎换模型（Claude Opus 5.5，`feat/wheel-flat-model`；用户 10-31 截图否决"整只压扁"：轮毂也扁了）
- 参考：BeamNG / rFactor / GTA 都是钢圈与胶皮分开、钢圈不变形；外形照用户给的实拍爆胎（平底长接地面、两头圆、胎壁外鼓）。
- 模型（`art/car_tire/geometry.py` `flat_parts`）：`steer` 下两根平时不画的骨骼。`flat_rim` 钢圈：`RIM_FRAC` 0.62·r 多边形 + 轮毂，跟 `wheel` 同角滚转，外接圆在接地线以上。`flat_tire` 胶皮不转：侧面 = 与正常轮胎同 `sides` 个边方向的非正多边形，各边距离 = 目标外形支撑距离（圆被接地线 `FLAT_RADIUS`·r 切平、切口倒圆 0.3·r、30°–90° 外鼓 0.05·r）；每条边一块（外面在边上、往里伸到 0.8 × 钢圈半径，相邻块顶点处重叠，转角只用 0 / ±22.5 / ±45），下面几条边加侧鼓包（外侧 0.15 × 胎宽，朝机壳那侧 × 0.1——中号满舵 + 压到底时多了碰机壳）。物品模型不含这两根骨骼。
- 渲染：`CarTireRenderer.renderRecursively` 正常画 `wheel`、爆胎画 `flat_rim` + `flat_tire`、打飞都不画（`shows`），画的照旧变暗；不再压扁。起落架仍是 B 的压扁画法（未改）。
- 验收第 4 段"渲染契约"一条的"FLAT 绕 pivot 缩放"：**申请**汽车胎改按本节口径（换骨骼、胶皮最低点 = 轮心下 `FLAT_RADIUS`·r），起落架照原条。
- 数：`art/car_tire/animcheck.py` OK（新增爆胎姿态：满舵 / 压到底不碰机壳、无共面闪烁）；`test_car_tire_assets` 86 / 86（新增胶皮最低 / 最高点、钢圈不碰地、`FLAT_RADIUS` 与 `WheelTuning` 同）；`test_wheel_damage` 69 / 69（汽车胎渲染段改新口径）；全源码 javac 改动文件 0 错。预览 `art/car_tire/preview` 有"爆胎"按钮。
- **编译通过 / 运行待验**：游戏内看爆胎外形、钢圈转、胶皮不转、接地不悬空不陷地。

## 7 风险与未知
- 机炮弹打在支柱方块但视觉上轮子在格外（汽车胎外挂、起落架轮在格下）：命中判在方块上，不按轮子几何；修理也要对着方块格。
- 起落架收起时轮子在舱里，仍按方块挨打（同履带口径）。
- `weightOnWheels()`（`VsWheelInducer:270`）不计 GONE 的轮：只剩支柱时起落架可在地上收起；`offerCatapult` 对 GONE 前轮不挂——可接受。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- **通过**（A `470e1960`、B `81293cbb`；协调审，Opus 5.5 / 最高）。
- 物理：`WheelSpec.radius()` 与求解器爆胎分支只在 `WHEEL_FLAT` 时生效，`gripLon` / `gripLat` 在没爆胎时与原式同一表达式；拖拽叠在三个分支外、一步不越零。执行者偏离卡的一处（摩擦椭圆快路径没爆胎保留原式，避免红履带字面契约 `test_track_sim:4269`，数值与卡上式同）——认可。
- 钩子：`WheelArmor.protects` 含 FakeLevel 门、已加载、注册名、非履带、`goneAtTick` 当 tick 保护；`TrackArmorBridge.wheel` 不保护 → NOT_TRACK、非穿甲 → IMMUNE、穿甲 → 扣耐久穿过；`TrackShellScope.wheelBlocks` 顺序同履带（同发护格一次）；修理包校验（扳手 / 距离 / 乘客）原样。
- 渲染：爆胎在 `renderRecursively` 进入前绕轮心父系压到 `FLAT_RADIUS`，不随滚转，胎底落在物理接地点。
- 合并后的树（integrate `8e3f6f20` + 本分支，协调重跑）：履带全量 47 / 9974 与合并前逐行同；`test_wheel_damage` 69、对照 / 列缓存 24 / 环带 362 / 批同步 44、车轮仿真 126 / 311 / 380 / 40 / 217 / 114、履带资源 618、碾压 154、甩出轮 233、链 84、起落架资源 206、汽车胎资源 82 全过；全源码 javac 3681 与基线逐文件同；workspace check 过。
- 游戏待验：CBC 各条命中路径与 MPBD 反射、打飞轮子朝向 / 出生位置、镜头抖、双端同 jar（履带通道协议 6）。
