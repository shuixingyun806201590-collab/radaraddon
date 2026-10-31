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
- 机炮弹打在支柱方块但视觉上轮子在格外（汽车胎外挂、起落架轮在格下）：命中判在方块上，不按轮子几何；修理也要对着方块格。
- 起落架收起时轮子在舱里，仍按方块挨打（同履带口径）。
- `weightOnWheels()`（`VsWheelInducer:270`）不计 GONE 的轮：只剩支柱时起落架可在地上收起；`offerCatapult` 对 GONE 前轮不挂——可接受。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
（待审）
