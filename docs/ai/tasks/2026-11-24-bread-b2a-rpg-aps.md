# BREAD-B2A 面包手持 RPG + 主动防护（APS）接入本模组体系

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 第 0 段四题用户 11-24 已全部拍板，照表做。分两段交付：**A＝手持 RPG**，**B＝APS**；先 A 后 B（B 的验收要用 A 的火箭弹），各推一个分支。
> 用户 token 紧：不开审卡，测试只跑第 4 段列的，不扩。

- 状态：**待合**（终审通过 11-24；合 `feat/bread-b2a-aps` 即含 A、B 两段；实机项部署后验）
- 来源：用户 11-24："面包军火库还有玩家手持 rpg、aps 没做，都做了"。已定：①先 RPG + APS，实机验完再补 B2 其余 / B3 / B4；②接入我们的体系（弹体走已有火箭实体写法与破坏管线，能打坏 VS 船，能被雷达 / IFF / 反导识别），外观数值参考面包（同 [HMG-2](2026-11-23-bread-hmg-2-rework.md)）；③APS 只拦火箭弹 / 反坦克导弹，不拦防空 / 空空导弹、CBC 炮弹、手雷；④RPG 单发、要火箭弹物品装填、有后喷危险区。总卡 [BREAD-FULL](2026-11-18-bread-full-port.md)。
- 执行：新 Opus 会话（云端）；允许替代：无
- 准入：能推送 GitHub；能跑离线测试和 TK-017 容器真客户端。进不了整合包，实机项留给部署后本机验
- 审查：策划会话（Fable，写卡人），**只审**：3.3 拦截判定、3.4 性能、3.2 的 VS 破坏接入；其余由整合会话对验收清单
- 基线：`integrate-20261014@a16023bf9`｜分支名：`feat/bread-b2a-rpg`（A）、`feat/bread-b2a-aps`（B，从 A 分出）
- 部署：本卡不部署；合线后由 Grok 构建部署并做第 4 段"本机实机"
- 相关技术卡：TK-013（弹体不 pin）、TK-017（容器真游戏）；已查索引，无 APS / 单兵武器专卡
- 不许碰：主通道协议与包编号；`BreadMissileVsSafety`、`RwrScan`、`MissileGuidanceSystem`、`IncomingMunitionFilter`、`ApsInterceptorGuidance`、`EcsThreatClassifier`、`destruction/*`、`aps/*`（本模组已有的"舰载反导"，与面包车载 APS 不是一回事）只调用不修改；`MunitionTypes.CATALOG` 不加条目（所以不触发 EW-10 前置）；已有 Registry ID / NBT / SavedData 只追加；`origin/vendor/mianbao-2.7.0` 不合并，反编译输出放仓库外
- **用户 11-24 硬约束（原话）**："切记rpg对ai船和ai坦克不要有任何额外伤害 差不多就是打船顶多摧毁三四个铁方块 不会有任何血量债"。不变量：RPG 命中 VS 船（含 AI 船、AI 坦克 / TAOV 载具）**只走方块破坏**，单发最多约 3–4 个铁块当量；不调用、不新增任何载具血量 / HP / 伤害累计（"血量债"）接口，不给 AI 船 / 坦克任何额外伤害
- 要动的共享文件（开工前向整合会话登记）：`bread/init/MianbaosModernwarfareMod{Blocks,Items,Entities,BlockEntities,EntityRenderers,Models,Sounds}.java`、`bread/MianbaoMissingMappings.java` 与方块实体别名表、`assets/radaraddon/sounds.json`、两个语言文件、`ctab/CreativeSubTabRules.java`、`docs/ai/evidence/bread-full/inventory.csv`

## 0 拍板题（用户 11-24 已定）
| # | 问题 | 结论 |
|---|---|---|
| Q1 | 机载对地导弹 `agm_1..4tanshe` 算不算"反坦克导弹"、APS 拦不拦 | **用户定：拦。** 它们就是打车的导弹，速度和反坦克导弹一档。巡航导弹、反辐射、防空 / 空空、鱼雷、航弹一律不拦。 |
| Q2 | RPG 怎么操作 | **用户定：照面包原版，R 装填 + 左键开火。** 副手拿弹、主手空筒按 R 装填；装好后左键发射。装填后**不要求**清空副手（原版那条限制不搬）。R 键可在按键设置里改。左键开火时不挖方块、不打人（见 3.1）。 |
| Q3 | 后喷危险区多大（面包原版没有后喷，只有后坐） | **用户定（按默认）：** 身后 6 格、半角 30° 的锥：2 格内 8 点伤害，线性降到 6 格处 2 点，点燃 3 秒，向后推；身后 2.5 格内有墙，射手自己吃 4 点。不伤方块。 |
| Q4 | 这一卡要不要顺带做 `portable_rpg_block`（架在地上的 RPG 方块）和 `portableantitankrocketlauncher`（带瞄准镜和选弹界面的反坦克火箭筒） | **用户定：不做。** 前者留 B2 其余，后者要菜单 + 按键留 B3。本卡只做手持 RPG 三个物品。 |

## 1 目标与玩家可见结果
- 主手空 RPG、副手拿火箭弹按 R 装填，左键打出去；破甲弹打 VS 船能钻进去，高爆弹炸一片；站在射手正后方的人被烧伤推开。
- 车 / 船上放 APS 基座 + 发射器、装弹、给一下红石（或潜行空手右键）开机：朝它飞来的 RPG、反坦克导弹、面包火箭弹在几格外被打爆；CBC 炮弹、防空导弹、手雷、自己人打出去的弹不理。弹打光自动关机。
- 单兵部署型 APS：放地上，15 格内全向，拦 4 发后自毁。

## 2 已证事实
### 2.1 面包原版（jar SHA256 `1642fbd6…0deb4`，Vineflower 1.10.1 反编译，包 `net.mcreator.myfirstmod`）
**RPG**
- 物品 3 个，状态靠换物品表示：`portable_rpg_item`（空）、`portable_rpg_item_2`（装破甲）、`portable_rpg_item_3`（装高爆），都 `stacksTo(1)`。弹：`portableantitankrocket`（破甲，"穿深三格、5 秒自毁"）、`portableantitankrocket_2`（高爆），`stacksTo(6)`。
- 装填 `PortableRPGItemReloadProcedure`（R 键消息 `PortableRPGItemReloadKeyMessage`）：主手空筒且不在冷却、副手是两种弹之一 → 主手换成对应已装物品，副手减 1，两种弹各冷却 40 刻，音 `block.candle.place`。
- 开火 `PortableRPGItemFire1Procedure`（`LeftClickEmpty` 客户端发消息 + `LeftClickBlock`）：生成点＝眼位 −0.25 + 视线 ×2；`shoot(视线, 6.0, 散布 0..0.25)`；基础伤害 20、静音、不可捡；射手后坐 `视线 × −0.2`；5 个 `POOF`；音 `rocket_pod_fire` + `rocket_pod_fire_far`；主手换回空筒，空筒冷却 40 刻。**没有后喷伤害。**
- 弹体 `PortableantitankrockettansheEntity` / `…tanshe2Entity`：`AbstractArrow`，无重力，命中方块 / 实体调爆炸过程，入地即删，飞行中调 `PortablaantitankrockettrailProcedure`。
- 破甲 `PortableantitankrocketexplodeProcedure`：沿速度方向最多再拆 2 格硬度 > 0 的方块（不拆 `no_block` 标签、液体）；命中点是 `era` 或 `fencearmor` 标签方块则不穿，`era` 被拆掉；`explode(2.0F, BLOCK)`；3.5 格内实体 20 点爆炸伤害；音 `new_rocket_explode` + `explode_far_sound`；粒子 `explosionsmall`、`shrapneltrailparticle_2`（用命令刷，量大）。
- 高爆 `Portableantitankrocketexplode2Procedure`：`explode(3.0F, BLOCK)`，5.5 格内 35 点，其余同上，无穿深。

**APS（车载）**
- 方块 8 个：基座 `aps_basic_{green,sand}`，发射器 `aps_type_{1,2,3}_{green,sand}`；属性 `strength(1, 10)`、不遮挡。发射器状态 `facing`（水平）+ `powered`。方块实体 7 个（`aps_basic_sand` 没有）：1 格物品栏，单格上限 一型 2 / 二型 4 / 三型 2 / 基座 64。弹药物品 `ap_sammo`。
- 发射器必须放在**同色基座正上方**才工作，否则开机即关。
- 开关 `Apsturnon1Procedure`：`neighborChanged` 且有红石信号时翻转 `powered`（有弹才能开），音 `aps_on` / `aps_off`。装弹 `APSreloadProcedure`：手持 `ap_sammo` 右键，**关机时**才能装，一次装满到上限，提示"已装填 N 发"。
- 工作 `APS1workProcedure`：方块每刻 `scheduleTick(1)`。开机时沿 `facing` 取 r＝0..19，中心在前方 `0.6 + r` 处、半边长 r 的立方体里取**所有实体**并按距离排序（每刻最多 20 次世界查询），中心点不是空气就停。目标条件：是 `Projectile`；不在 `no_effect_by_aps`、`bomb` 标签；不是写死的几个外部 ID（`createbigcannons:machine_gun_bullet`、`tacz:bullet`、几种手雷等）；速度 2 < v < 12 格/刻。每刻按速度掷一次骰：v<4 → 1.0，<6 → 0.8，<8 → 0.6，<10 → 0.4，<12 → 0.2。中了：扣 1 发、音 `aps_fire`、调 `ApsfiresmokeProcedure`。弹打光自动关机。
- 拦截效果 `ApsfiresmokeProcedure`：目标处 `explode(1.0F, NONE)`；音 `smokeexplode` + `explode_far_sound`；`explosionsmall` 粒子球（命令刷）；3 个伤害 0 的 `ShrapnelEntity` 沿目标速度散开；10 个 `shrapneltrailparticle_2`；目标 `discard()`。
- 有效范围实际是正前方约 38×38×38 格的方盒，没有友军判断、没有视线判断（只看轴线上是不是空气）。

**APS（单兵部署）** `portable_aps`：方块实体 9 格物品栏（没用上），每刻 `PortableapsworkProcedure`：取 30 格立方内所有实体，条件同上但只要 v>2、距离 ≤ 15，直接打爆（无概率、无弹药），`life2` 加 1，到 4 自毁；被弹打中 50% 直接碎（`Portable_aps_lifeProcedure`）；`sound` / `partical` 计数存在方块实体 `ForgeData` 里。

**标签**：`no_effect_by_aps` 39 项（破片、机炮弹、激光点、座椅、医疗包、烟幕弹、核弹等）；`rocket` 14 项（两种 RPG 弹、远火 5 种、重型火箭 3 种、`rocket_he_tanshe`、`rocket_turrettanshe`、`rocketertanshe`、`rocket_visual_guided_tanshe`、`headattackminetanshe`）。

### 2.2 本模组现状
- 已移植：声音 `aps_fire` / `aps_on` / `aps_off` / `new_rocket_explode` / `explode_far_sound` / `smokeexplode`；粒子 `explosionsmall`、`shrapneltrailparticle_2`、`spark`；实体 `ShrapnelEntity`；过程类 `Portable_aps_lifeProcedure`、`Portable_aps_particalProcedure`（方块本身没移植）；方块标签 `era`、`fencearmor`；实体标签 `no_effect_by_aps`、`missile`、`bomb`。未移植：声音 `rocket_pod_fire`、`rocket_pod_fire_far`（csv 记在 B4，本卡提前搬）。
- 我们的火箭写法样板 `bread/entity/FarrocketexplosiontansheEntity.java:69-92`：命中先过 `BreadMissileVsSafety.skipLaunchHit`，入地过 `skipLaunchInGround`；爆炸 `bread/procedures/FarRocketexplodeProcedure.java:36-40`：`WeaponDestruction.beginTerminal(e, 爆心, 威力)` 通过后 `WeaponDestruction.highExplosive(world, e, x, y, z, 威力)`。聚能方向性爆破：`WeaponDestruction.directed(level, source, 爆心, 方向, 威力)`（`destruction/WeaponDestruction.java:52`，用例 `pbk/PbkBlast.java:30`、`bread/procedures/AgmVsBlastHelper.java:45`）。
- 按名字认弹药：`BreadMissileVsSafety.isMunition`（`:318`）类名含 `rocket` / `tanshe` / `missile` 即算；`combat/LaunchIffJoin.java:26` 入世界时自动 `LaunchIdentity.stampAtLaunch`。所以弹体类名、注册名保留 `…rockettanshe` 就自动进告警 / IFF / 反导（HMG-2 是反过来要躲开这个，本卡要它）。`ApsInterceptorGuidance.isValidThreat`（`aps/ApsInterceptorGuidance.java:108`）路径含 `antitank` → 舰载近防 / 拦截弹也会打 RPG，符合"能被我们的 APS 识别"。
- 左键开火已有不用网络包的做法：`ManpadsLauncherOps.onSwing`（`:431`）在服务端玩家 tick 里看 `player.swinging` 的上升沿（`PD_SWING` 记上一刻）。
- R 键已被 `KeyBindings.TEL_HOIST_UP`（`client/KeyBindings.java:283`，只在转台座椅上用，`TelGunnerClient:137` 读 `isDown`）占用。
- 手持发射样板 `bread/cannon/ManpadsLauncherOps.java:306-389`：`isLiveMinecraftLevel` → 生成 → `RackVsLaunch.stampShipVelocityBeforeSpawn` → 站在船上写 `launch_ship` 与 `LaserPointerOps.NBT_LAUNCH_IFF` → `addFreshEntity` 失败不扣弹。
- 敌我 / 本舰过滤现成：`IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, ownPos, e, stationIff)`（`combat/IncomingMunitionFilter.java:33`），陆基 `ownShipId=0` 走区域 IFF。
- 击落收尾样板 `block/entity/CiwsBlockEntity.java:702-704`：`ActiveMissileIndex.remove` → `MissileChaseChunkSupport.notifyDestroyed` → `threat.discard()`。
- 船上坐标：`VsPhysics.shipAt(level, pos)`、`shipId`、`pointToWorld`、`directionToWorld`（`vs2/VsPhysics.java:69/90/254/283`）。
- 面包通道 `radaraddon:bread_mw` 协议 "2"、已注册 7 条消息（`bread/MianbaosModernwarfareMod.java:63-77`）。**本卡加 1 条消息（R 装填），协议升 "3"，见 3.5。**
- 旧档：方块 / 物品 / 实体走 `MianbaoMissingMappings` 同名映射；方块实体不触发 MissingMappings，按总卡 H4 用 `ForgeRegistry.addAlias`，新移植的要补进别名表。

## 3 设计（定死）
### 3.0 注册（只追加，全部 `radaraddon:` + 面包原名）
| 类型 | ID |
|---|---|
| 物品 | `portable_rpg_item`、`portable_rpg_item_2`、`portable_rpg_item_3`、`portableantitankrocket`、`portableantitankrocket_2`、`ap_sammo` |
| 实体 | `portableantitankrockettanshe`、`portableantitankrockettanshe_2` |
| 方块 + 方块物品 | `aps_basic_green`、`aps_basic_sand`、`aps_type_{1,2,3}_{green,sand}`、`portable_aps` |
| 方块实体 | `aps_basic_green`、`aps_type_{1,2,3}_{green,sand}`、`portable_aps`（8 个，全部加旧档别名） |
| 声音 | `rocket_pod_fire`、`rocket_pod_fire_far` |
| 实体标签（新） | `radaraddon:aps_hardkill_targets` |

模型 / 贴图 / 方块状态 / 战利品表 / 语言条目从 jar 搬并改命名空间（做法同 B1）。实体类型参数（尺寸、追踪距离、更新间隔）照 jar 里注册处抄。创造页按 CTAB-1 只加规则：RPG 与弹进单兵武器小类，APS 进车辆防护（没有该小类就放面包发射器同类，写进第 6 段）。`inventory.csv` 对应行改 `ported`。

### 3.1 A 段：RPG 物品（包 `bread/rpg/`，全部顶层类）
- `BreadRpgItem`（一个类三个实例，构造参数 `BreadRpgLoad { EMPTY, HEAT, HE }`）。防误触三件事都在物品类里做：`canAttackBlock` 返回 false（左键不挖方块，创造也不挖）；`onLeftClickEntity` 返回 true（左键不打人）；`onEntitySwing` 不拦（要让原版挥手包照常发，服务端靠它开火）。`use()`（右键）不做任何事。
- 开火（左键，**不加包**）：`BreadRpgFire.onPlayerTick`（服务端 `PlayerTickEvent` END，顶层订阅类）照 `ManpadsLauncherOps.onSwing` 的写法取 `player.swinging` 上升沿，用**自己的**上一刻标记键 `radaraddon_rpg_swing`（不共用 `PD_SWING`）；主手是 HEAT / HE 且三个 RPG 物品不在冷却 → `BreadRpgFire.fire(player, load)`；成功后主手换回空筒、三个 RPG 物品冷却 40 刻。主手是空筒时左键只提示"未装填，副手持弹按 R"。
- 装填（R 键）：
  - 客户端 `bread/rpg/BreadRpgKeys`（顶层类，只在客户端加载）：新按键 `key.radaraddon.portable_rpg_reload`，默认 R，分类用面包按键分类。**不用 `consumeClick`**（R 与 `TEL_HOIST_UP` 同键，同键的映射只有一个收得到 click）：在 `ClientTickEvent` END 里用 `InputConstants.isKeyDown(窗口, 该映射当前绑定的键值)` 自己做上升沿；`mc.screen == null` 且主手是空 RPG 才发 `BreadRpgReloadPacket`（无负载）。坐在转台座椅上且主手是空 RPG 时两个功能会同时触发，可接受（玩家可改键），写进语言提示。
  - 服务端 `BreadRpgReload.handle(player)`（`enqueueWork` 里）：`isLiveMinecraftLevel`；主手空筒、三个 RPG 物品不在冷却、副手是两种弹之一，否则提示"副手需持反坦克火箭弹"并返回；副手扣 1（创造不扣）、主手换成对应已装物品、三个 RPG 物品冷却 40 刻、音 `block.candle.place`。全部以服务端物品栏为准，不信客户端。
- `BreadRpgFire.fire`（服务端）：`isLiveMinecraftLevel`；眼位沿视线 2 格内有碰撞（`level.clip` COLLIDER）→ 提示"前方太近"，不发不扣；生成对应弹体：位置＝眼位 −0.25 + 视线 ×2，`setOwner(player)`，`shoot(视线, 6.0F, 0..0.25)`，无重力、静音、不可捡；随后照 `ManpadsLauncherOps:365-375` 写船速、`launch_ship`、IFF；`addFreshEntity` 失败返回 false（调用方不换筒）；后坐 `视线 × −0.2`；5 个 `POOF`；两个发射音；最后 `BreadRpgBackblast.apply`。
- `BreadRpgBackblast`：纯函数 `damageAt(射手眼位, 视线, 目标点)` 返回 0 或伤害值（Q3 的锥与线性衰减）；`apply` 一次 `getEntitiesOfClass(LivingEntity, 锥的包围盒)`，排除射手，逐个要求眼位到目标有视线，伤害类型用玩家爆炸，点燃 3 秒，沿 −视线推 0.6；`level.clip` 向后 2.5 格撞墙 → 射手 4 点；锥内 12 个 `CLOUD` / `FLAME` 粒子。不伤方块。
- 客户端：三个物品用 jar 里的物品模型（空 / 已装两套）；第一 / 第三人称姿势用模型自带 `display`，**不搬**面包的玩家动画 Mixin（总卡已定）。

### 3.2 A 段：弹体与终点（审查重点：VS 破坏接入）
- `bread/entity/PortableantitankrockettansheEntity`、`Portableantitankrockettanshe2Entity`：照 `FarrocketexplosiontansheEntity` 写（类名保留，靠名字进告警 / IFF）。`onHitEntity` / `onHitBlock` 先 `skipLaunchHit`，入地先 `skipLaunchInGround`；存活 100 刻自毁（空爆，走同一终点过程）；**不 pin、不为修坐标 discard**。渲染器 / 模型搬 jar 的 `Portableantitankrockettanshe{,2}Renderer`；尾迹过程按 `FarRocketTtrailProcedure` 的写法改，粒子用 `sendParticles`，不用命令。
- `bread/procedures/PortableRpgHeatExplode`：`WeaponDestruction.beginTerminal(e, 爆心, 2)` 不过就返回；命中方块在 `radaraddon:era` → 只拆这块 ERA（`WeaponDestructionService.damageCell` 或现有 ERA 处理，执行者查到哪个用哪个，写进第 6 段），不穿；在 `fencearmor` → 不穿、只做 `highExplosive(…, 1)`；否则 `WeaponDestruction.directed(level, e, 爆心, 速度单位向量, 2)`。3.5 格内实体 20 点（用 `WeaponDestruction.withEntityDamage` 若它的语义就是"爆破 + 实体伤害"，否则单独一次范围伤害；二选一写进第 6 段）。
- `bread/procedures/PortableRpgHeExplode`：`beginTerminal(e, 爆心, 3)` → `highExplosive(…, 3)`；5.5 格内 35 点。
- 两者的声音同面包；粒子 `explosionsmall` ≤ 24 个、`shrapneltrailparticle_2` ≤ 20 个，`sendParticles`。**不调原版 `level.explode(…BLOCK)`**，方块 / 船体破坏只走 `WeaponDestruction`。
- **破坏上限（用户硬约束）**：单发对铁块（`minecraft:iron_block`）船体最多拆 4 块——破甲沿弹道 2–4 块，高爆表面 ≤ 4 块；软方块（木、玻璃）可以更多。上面写的威力 2 / 3 是起点，执行者在容器里对铁块靶标定，超了就降威力，数字写进第 6 段。`WeaponDestruction.submit` 里有按来源加穿深（`WeaponDestruction.java:95`）和 `StrikeHooks.blast` 计分（`:111`）两处副作用，确认 RPG 弹不会因名字被加穿深、不触发轰炸计分；会触发就换不带该副作用的入口，不改 `destruction/*`。
- **不碰载具生命值**：范围伤害只打 `LivingEntity`；不向战役载具（`CampaignVehicleBlockEntity` 等）、AI 船 / 坦克核心、致命打击 / 舰队结算写任何血量、伤害累计或"欠账"字段。执行者开工先 grep 列出 AI 船 / AI 坦克 / TAOV 载具上所有血量类字段与写入口（写进第 6 段），证明 RPG 路径一个都不经过；发现 `WeaponDestruction` 自身会写，就停下来在第 7 段报告，不自行绕。
- 速度 6 格/刻比远火火箭（`RackMunitionLaunch` 里 2.0）快三倍：执行者在容器里对 VS 船实测 20 发（验收 A4）。有穿船不炸的，**不许**加 pin / 回拉，把初速降到实测不穿的最大值（下限 3.0），数字写进第 6 段。

### 3.2a 裁定 r4（审查者 11-24，覆盖 3.2 里与之冲突的写法）
实现会话查出 `WeaponDestruction` 管线自身会写载具血量：A 拆块数折算战役 HP（`commit→noteBlock→reportBlocks→ShipDamageEvents→CampaignCombat.damage`）；B / C `ExplosionEvent.Detonate` 被 `CampaignProtection` / `CampaignCityFlak` 吃掉后扣 HP、记命中；D 旋翼完整度；E 履带 / 车轮装甲 hp；F `submitChecked→CampaignCollision.blast`。`damageCell` 走同一个 `commit` / `filterEvents`，同样不干净。用户硬约束是"**任何**额外伤害、血量债都不要"，所以：
1. **RPG 的方块破坏不走 `WeaponDestruction` / `WeaponDestructionService`**（`directed`、`highExplosive`、`submit`、`withEntityDamage`、`damageCell` 都不调），也不发任何 `ExplosionEvent`、不调 `level.explode`。`destruction/*` 一行不改。`beginTerminal` 只在确认它是纯闸门（不写血量、不发事件）时保留，否则用 `BreadMissileVsSafety.isOwnShipBlast` 自己判本船。
2. 新顶层类 `bread/rpg/BreadRpgBlockBreak`：每发**最多拆 4 格**，另有抗性预算 24（每格消耗 `max(爆炸抗性, 1)`，铁块 6 → 正好 4 块；黑曜石类一格都拆不动）。
   - 破甲：从命中格沿弹速方向走最多 5 步（命中格在船上时用 `VsPhysics.directionToLocal` 换到船内坐标后在船内格子里走），遇空气跳过，拆到 4 格或预算用完为止。ERA / `fencearmor` 规则同 3.2（ERA 只拆那一格、不穿；`fencearmor` 不穿，只拆命中格）。
   - 高爆：命中格 + 命中面内离弹着点最近的至多 3 个相邻格，同样的 4 格 / 预算上限。
   - 每格的闸：硬度 ≥ 0、不是液体、区块已加载、`WeaponDestructionService.mayAlterSurface(level, pos)` 为真、CBC 破坏配置不是 `NO_DAMAGE`、`isLiveMinecraftLevel`。拆法 `level.destroyBlock(pos, false)`（不掉落）。
   - 纯函数 `BreadRpgBlockBreak.pick(...)`（给定格子抗性返回要拆的格子列表）离线可测。
3. 范围伤害仍只打 `LivingEntity`（自己取包围盒），伤害源用玩家爆炸类型，不经过任何载具接口。
4. 执行者再确认一件事：`level.destroyBlock` / `setBlock` 这条路上有没有监听会写血量（grep `BlockEvent`、`WeaponDestructionService.blockChanged` 的调用方、对 `setBlock` 的 Mixin）。有 → 停下再报；没有 → 把 grep 结果贴第 6 段。A6 的前后 dump 至少包含：战役单位 HP（`CampaignCombat`）、履带 / 车轮装甲 hp、旋翼完整度、`ShipDamageLedger` 待结算量。
5. **APS 拦截效果同理**：3.3 `kill` 里的 `level.explode(null, P, 1.0F, NONE)` 删掉（原版爆炸同样会发 `Detonate`），只留声音、粒子、3 个零伤害破片。
6. **已答（用户原话"不要有任何额外伤害……不会有任何血量债"，整合会话 11-24 确认）**：A 类"按拆掉的方块数折算船体 HP"也**不记**，RPG 对 AI 船 / 坦克完全零血量变化；不许在 `BreadRpgBlockBreak` 里调 `ShipDamageEvents`。
7. **裁定 r5（11-24，整合会话同意）**：有两类方块"一拆就判整单位击毁"——`campaign/CampaignBases` 的战役固定组件根方块、结构化舰队发射器（`FleetPartBlock` / `FleetLauncherBlock`）部件格。`BreadRpgBlockBreak` 把它们判 BLOCKED（破甲停在那里、高爆跳过），只用只读判定，不改 `campaign/*`、`fleet/*`。容器加一条：对这两类格子各打破甲 / 高爆一发 → 方块还在、单位 HP 不变。TAOV 按质量重算血量 / 判沉属拆方块本身的后果，接受。
8. **审查补充（B 段）**：`BreadApsRules.sweptIn` 改为 `inVolume(P) || (|P−O| > 该型范围 && inVolume(P+V))`（背后近距来弹不许因下一步落到正面而被拦）；`pick` 从 `floorMod(gameTime + pos.hashCode(), size)` 起环形看 32 个（防饿死）；终点闸可用自有一次性标记 + `isOwnShipBlast` 代替 `beginTerminal`。
验收随之调整（只收紧）：A4 "高爆拆出坑"改读作"每发拆 1–4 格"；A6 不变；离线加 `BreadRpgBlockBreakTest`：四连铁块 → 4 格；五连铁块 → 4 格；黑曜石 → 0 格；木板八连 → 4 格；ERA 命中 → 只 1 格。

### 3.3 B 段：APS 判定（审查重点）
包 `bread/hardkill/`（不叫 aps，避免和已有 `aps/` 混），全部顶层类。

**`BreadApsRules`（纯函数，离线可测，不碰 Level）**
- `rate(speed)`：面包表——<4 → 1.0，<6 → 0.8，<8 → 0.6，<10 → 0.4，<12 → 0.2，≥12 → 0.1；speed ≤ 0.5 → 0（不打静止 / 入地的）。
- `inVolume(O, F, P, kind)`：车载——`|P−O| ≤ 20` 且 `(P−O)` 与 `F` 夹角 ≤ 75°；单兵——`|P−O| ≤ 15`，无方向。
- `closing(O, P, V)`：`V·(O−P) > 0`，且直线 `P + tV`（0 ≤ t ≤ 10 刻）到 O 的最近距离 ≤ 6 格。擦肩而过的不打。
- `sweptIn(O, F, P, V, kind)`：`P` 或 `P+V` 任一点满足 `inVolume`（弹每刻走 6 格，防止一步跨过边缘）。
- 一发弹可打＝`sweptIn && closing && rate > 0`。

**类型白名单（用户第 3 条，数据驱动，不靠名字猜）** 实体标签 `radaraddon:aps_hardkill_targets`，条目全部 `"required": false`：
`portableantitankrockettanshe`、`portableantitankrockettanshe_2`、`antitankmissile_{1..7}tanshe`、`farrocket{explosion,fire,cluster,wp,laserguided}tanshe`、`rocketstanshewu`、`heavyrocket{explosion,fire,laserguided}tanshe`、`rocket_he_tanshe`、`rocket_turrettanshe`、`rocketertanshe`、`rocket_visual_guided_tanshe`、`headattackminetanshe`、`agm_{1..4}tanshe`（Q1）。
判定 `BreadApsThreats.eligible(type)`＝在白名单 **且不在** `no_effect_by_aps`、`bomb`。防空 / 空空 / 巡航 / 反辐射导弹、CBC 炮弹、机炮弹、手雷都不在白名单 → 不拦。面包原来写死的外部 ID 排除表不搬（白名单已覆盖）。

**每台每刻流程 `BreadApsEngage.tick(level, be)`**（只在服务端、只在 `powered` 时有 ticker）
1. `BreadApsThreats.live(level)` 为空 → 立即返回（见 3.4）。冷却中（上次开火后 10 刻）→ 返回。
2. 取世界系 O、F：`ship = VsPhysics.shipAt(level, pos)`；有船则 `pointToWorld(ship, 方块中心, false)`、`directionToWorld(ship, facing 向量, false)`，`ownShipId = VsPhysics.shipId(ship)`；无船直接用方块坐标，`ownShipId = 0`。先 `isLiveMinecraftLevel`。
3. 遍历威胁表（最多看 32 个）：已死 / 已移除跳过 → `BreadApsRules` 可打 → `IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, O, e, 0)` 为真跳过（本船打出去的、IFF 同码的、拦截弹）→ 记最近的一个候选。
4. 对候选做一次视线：`level.clip` 从 `O + 指向目标单位向量 × 1.0` 到目标，COLLIDER；被挡 → 本刻放弃（不换目标，下刻再看）。每台每刻最多 1 次 `clip`。
5. `random < rate(speed)` → 开火：扣 1 发 `ap_sammo`、音 `aps_fire`、冷却 10 刻、`BreadApsEngage.kill(level, threat)`；弹药扣到 0 → `powered=false`、音 `aps_off`。没中骰不扣弹，下刻再掷（与面包一致）。
- `kill`：目标处音 `smokeexplode` + `explode_far_sound`；`explosionsmall` ≤ 12、`shrapneltrailparticle_2` ≤ 10（`sendParticles`）；3 个伤害 0 的 `ShrapnelEntity` 沿目标速度 ±2 散开（同面包）；`level.explode(null, P, 1.0F, NONE)`（不伤方块，只伤近处生物，同面包）；然后照 CIWS 收尾：`ActiveMissileIndex.remove` → `MissileChaseChunkSupport.notifyDestroyed` → `discard()`。被拦的弹**不触发**自己的终点爆炸。不写 `EcsHitReceipts`（要加枚举，不碰 `ecs2`）。
- 同一发弹被多台看到：先 tick 的那台打掉，后面的看到已移除就跳过，不会双扣。

**方块与方块实体**
- `BreadApsBaseBlock`（两色，一个类）、`BreadApsLauncherBlock`（六个实例，构造参数：颜色、容量 2/4/2）、`BreadApsBlockEntity`（一个类，8 个类型里车载 7 个共用；1 格物品栏，`getMaxStackSize` 按方块给，基座 64）。物品栏 NBT 用原版容器格式（与 jar 的 `RandomizableContainerBlockEntity` 一致，旧档数据原样读）。新增键只追加：`aps_cd`（冷却剩余刻）、`aps_sig`（上次红石电平）。
- 开关：红石**上升沿**翻转（面包是"有信号的任何邻居更新都翻"，会连翻，这里收紧）；另加潜行 + 空手右键翻转（船上不方便接红石）。开机条件：有弹 + 正下方是同色基座；不满足则保持关并提示。
- 装弹：手持 `ap_sammo` 右键，关机时才能装，一次补到上限，提示"已装填 N 发"。
- ticker：`getTicker` 只在服务端且 `powered=true` 返回；**不用** `scheduleTick(1)`。
- `BreadPortableApsBlock` / `BreadPortableApsBlockEntity`：同一套 `BreadApsRules`（单兵型）、同一张威胁表、同样过敌我过滤，无弹药、无概率（rate 视为 1）、无冷却；`ForgeData` 里 `life2` 到 4 自毁（键名不变）；被弹命中 50% 碎、范围显示粒子沿用已移植的两个过程类；放置逻辑照 jar 的 `PortableAPSBlock`。
- 限制（写进语言提示与第 6 段）：装在 Create 活动结构 / 炮塔活动部件里的方块实体不 tick，APS 不工作；VS 船上正常。

### 3.4 B 段：性能（审查重点）
- **不做任何世界实体查询。** `BreadApsThreats`：按维度一张 `ArrayList<Entity>`；`EntityJoinLevelEvent`（服务端、`isLiveMinecraftLevel`、`eligible(type)`）加入，`EntityLeaveLevelEvent` 移除，停服 / 维度卸载清空（`ServerStoppedEvent`、`LevelEvent.Unload`）。事件订阅类是顶层类。
- 没有火箭在飞：每台开机 APS 每刻成本＝一次判空。关机的 APS 没有 ticker，成本 0。
- 有火箭在飞：每台每刻 ≤ 32 次纯算术 + ≤ 1 次过滤调用链 + ≤ 1 次 `clip`。
- 调试计数 `BreadApsThreats.stats()`（表大小、本刻遍历数、本刻 clip 数、累计击落），挂到现有 `/radar_munition status` 或 `ApsCommands` 的输出里（只加一行，不改已有输出格式）。
- 粒子全部 `sendParticles` 且有上限；不用命令刷粒子。

### 3.5 存档 / 网络
- 网络：`bread_mw` 追加 1 条 `BreadRpgReloadPacket`（客户端→服务端，无负载），**注册放在现有 7 条之后**（编号 7，不挪已有编号——注册顺序由各 `addNetworkMessage` 调用先后决定，执行者确认新调用排在最后并在第 6 段贴出 0–7 的编号表）；`PROTOCOL_VERSION` "2" → "3"。**部署要求：服务端和所有客户端必须同时换成新 jar**，版本不一致连不上（写进第 6 段和交付说明）。主通道不动。左键开火不加包。
- 存档：新 ID 只追加；方块实体别名 8 条；`MianbaoMissingMappings` 靠同名自动覆盖方块 / 物品 / 实体 / 声音，执行者用旧档确认；`no_effect_by_aps` 标签不改。

### 3.6 明确不做
`portable_rpg_block`、`portableantitankrocketlauncher` 与其菜单（Q4）；除 RPG 装填键以外的任何新按键、面包其余 6 个按键的合并（B3）；玩家持筒动画 Mixin；APS 拦逻辑弹（没有实体的虚拟弹）；给 `EcsThreatClassifier` 加新条目；面包的强制加载区块；车载 APS 在 Create 活动结构里工作。

## 4 验收（不许删改；要改先在卡上申请）
**离线（JUnit，调真实生产类）**
1. `BreadApsRulesTest`：`rate` 六档边界值；正前 10 格迎头 → 可打；正后 10 格 → 不可打（车载）/ 可打（单兵）；21 格 → 不可打；迎头但最近距离 8 格 → 不可打；`P` 在范围外、`P+V` 在范围内 → 可打；速度 0.3 → 不可打。
2. `BreadApsEligibleTest`（或容器内断言，二选一写明）：两种 RPG 弹、`antitankmissile_5tanshe`、`farrocketexplosiontanshe` → 可拦；`antiairmissiletanshe`、`cruisemissiletanshe`、`shrapnel`、`autocannontanshe`、任一 CBC 炮弹类型、原版箭、雪球 → 不可拦。**这条是回归项**：把白名单换成面包原判定（"是 Projectile 且不在两个标签里"）时，CBC 炮弹 / 防空导弹两条断言失败，贴输出。
3. `BreadRpgBackblastTest`：正后 1 格 8 点；正后 6 格 2 点；正后 7 格 0；侧后 45° 3 格 0；正前 0。

**容器（TK-017 真客户端，命令 / 假玩家驱动）**
- A1 主手空筒 + 副手破甲弹，按 R → 主手变 `portable_rpg_item_2`、副手弹少 1、有冷却；副手高爆弹 → 变 `_3`；副手没弹（背包里有也不算）→ 不变、有提示；开着物品栏界面按 R → 不装填。伪造包（主手不是空筒时直接发 `BreadRpgReloadPacket`）→ 服务端不变。
- A2 已装左键 → 世界里出现对应弹体（恰好 1 发，按住左键 2 秒也只 1 发），主手变空筒；面前 1 格是墙 → 不发、筒不变。持 RPG（空 / 已装）左键对着 3 格外的玻璃方块、对着僵尸：生存和创造下方块都不被挖 / 不掉、僵尸不掉血（近战）。持已装 RPG 右键 → 什么都不发生。
- A3 弹体 `getPersistentData` 有发射方 / IFF 记号（站在有 IFF 码的船上发）；`/radar_munition status` 或 RWR 能看到它。
- A4 对静止 VS 船 30 格外各打 20 发破甲、20 发高爆：全部在船体处起爆（0 发穿过不炸）；破甲沿弹道拆掉 ≥ 2 格船体方块，高爆拆出坑（靶为木 / 玻璃等软方块；铁块靶的上限见 A6）；站在自己船上往外打不炸本船。日志无 `own_hull` 误判、无异常。
- A6（用户硬约束）对 AI 坦克、AI 船（各用一台现成 AI 载具，铁块船体）各打 1 发破甲、1 发高爆：每发前后方块差 ≤ 4 个铁块当量；第 6 段列出的所有血量 / HP / 伤害累计字段前后**逐字段相同**（贴前后 dump）；载具没有因这一发被判击毁 / 结算。回归：把威力调回面包原值（破甲 `explode 2.0` + 穿 2 格、高爆 `explode 3.0`）时"≤ 4 铁块"这条的结果也贴出来对比。
- A5 后喷：射手正后 2 格放僵尸 → 掉血且着火；正后 2 格放墙 → 射手掉 4 点；侧面的僵尸不掉血。
- B1 地面：基座 + 一型（装 2 发、开机）正前 30 格外朝它打 RPG 6 发（间隔 1 秒）：前 2 发在到达前被打爆（方块无损），弹药到 0 自动关机，后 4 发命中。背后打来的不拦。
- B2 类型：同一台 APS 前方飞过 CBC 炮弹、`antiairmissiletanshe`、手雷 / 雪球各 5 发 → 0 次开火、0 发弹药消耗；`antitankmissile_5tanshe`、远火火箭各 3 发 → 被拦。
- B3 敌我：APS 装在船 S 上，站在 S 上往前打 RPG → 不拦；同 IFF 码的另一船打来 → 不拦；无码 / 异码打来 → 拦。
- B4 船载：APS 装在 VS 船上，船转 90°、倾 20° 后，从船的新朝向正前打来的被拦，从原世界朝向（现在是侧后）打来的不拦。
- B5 性能：64 台开机 APS、无火箭，跑 200 刻 → `stats()` 遍历数、clip 数全程为 0；再同时放 40 发白名单弹 → 每刻 clip 数 ≤ 64、遍历数 ≤ 64×32，服务端 tick 无超过 50 ms 的尖峰（贴统计）。
- B6 单兵型：15 格内全向拦 4 发后方块消失；16 格外不拦。
- B7 旧档：装原版面包 2.7.0 的世界里放 `aps_type_2_green`（装 3 发、开机）、`portable_aps`、背包里三种 RPG 物品与两种弹 → 换新 jar 读入，方块、弹药数、`powered`、物品都在，日志无 missing registry；**同一客户端连续进两次**都在（总卡 H4）。
- B8 退出世界再进 / 换存档：`BreadApsThreats` 表为空，无残留实体引用。

**本机实机（部署后，交整合卡清单）**
- R 装填、左键发射、后喷的手感与模型在手里的位置；左键不误挖 / 误打；按键设置里能改 RPG 装填键；第三人称别人看到的持筒样子。
- 打自己造的 VS 坦克：破甲能进车、高爆炸外表；坦克装 APS 后正面来袭被拦、能看到 / 听到拦截。
- APS 开关声、弹药打光自动关；光影（BSL）下拦截粒子可见。
- 创造页里找得到全部新物品；确认 mods 里没有原版面包 jar。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号（A、B 各一）：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 第 4 段离线 3 组测试各自通过数；容器 A1–A5、B1–B8 逐条结果，失败照实写
- [ ] 回归项（验收 2）在面包原判定下失败的输出
- [ ] 无吞异常；`BreadApsThreats` 在停服 / 换存档时清空
- [ ] 协议：`bread_mw` "2"→"3"、新增编号 7 一条、已有 0–6 编号未变（贴表）、主通道未动；交付说明写了"双端同时换 jar"；注册 ID：只追加（列出）；存档键：只追加（`aps_cd`、`aps_sig`）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有 pin / 为修坐标 discard；`不许碰`列表里的文件 diff 为空
- [ ] 反编译器版本、jar SHA256、来源类名写在第 6 段；`inventory.csv` 已更新

## 6 结果（执行者填）
### A 段 RPG（`feat/bread-b2a-rpg`，执行会话 session_01AcTM7Qutj3gfnbPZcJ9prU）
**来源**：jar SHA256 `1642fbd68b5c3f95022087fdf18ef85361ab42250c3ff0d50a626ff838d0deb4`，Vineflower 1.10.1（中文类名要 `LC_ALL=C.UTF-8 -Dsun.jnu.encoding=UTF-8`）+ javap；类 `PortableRPGItem{,2,3}Item`、`PortableRPGItemFire1/ReloadProcedure`、`Portableantitankrocket{,2}Item`、`Portableantitankrockettanshe{,2}Entity/Renderer`（两个渲染器逐字相同）、`Model单兵反坦克火箭弹实体`、`Portablaantitankrockettrail/Portableantitankrocketexplode{,2}Procedure`、`MianbaosModernwarfareModEntities`（追踪 64、间隔 1、0.25×0.25）、`…KeyMappings`（R=82）。
**新增**（全部顶层类）：`bread/rpg/` `BreadRpgLoad`、`BreadRpgRules`（全部数值）、`BreadRpgItem`、`BreadRpgRocketItem`、`BreadRpgFire`、`BreadRpgReload`、`BreadRpgReloadPacket`、`BreadRpgBackblast`（纯函数）+`BreadRpgBackblastFx`（世界侧，拆开是为了离线测试不带 MC 类）、`BreadRpgRocketOps`、`BreadRpgTerminal`、`BreadRpgKeys`/`BreadRpgKeyTick`/`EmptyRpgHeld`（仅客户端）；实体 `Portableantitankrockettanshe{,2}Entity`；终点 `procedures/PortableRpgHe{at,}Explode`；模型 `Model单兵反坦克火箭弹实体`；渲染器 `PortableantitankrockettansheRenderer`（泛型，两种弹共用）。资源：2 个音效 ogg、3 张贴图、3 个 custom 模型、5 个物品模型（`portableantitankrocket{,_2}.json` 原仓库已有旧文件指向 `fan_tan_ke_huo_jian_dan_`，按 jar 改为 `dan_bing_…`）。
**注册 ID（只追加）**：物品 `portable_rpg_item{,_2,_3}`、`portableantitankrocket{,_2}`；实体 `portableantitankrockettanshe{,_2}`；声音 `rocket_pod_fire{,_far}`。旧档：`MianbaoMissingMappings.remap` 按同名路径自动覆盖物品 / 实体 / 声音，无需改。创造页：现有优先规则 `portable` → INFANTRY / weapon，未改规则。`inventory.csv` 9 行改 `ported,bread/rpg,B2A`。
**协议**：`bread_mw` "2"→"3"。卡里写"已注册 7 条"，实数 6 条，新包编号是 **6**（不是 7）：0 `PlayerVariablesSyncMessage`、1 `Rackcontrolterminalgui1newButtonMessage`、2 `EarthpenetratorbombguiButtonMessage`（0–2 同为默认优先级，先后沿用现状）、3 `HeavymachinegunguiButtonMessage`、4 `BreadHmgTriggerPacket`、5 `BreadHmgReloadPacket`、**6 `BreadRpgReloadPacket`**（在 `BreadHmgNetwork.init` 最后一行调用，LOWEST，保证排最后）。主通道未动。**部署：服务端和所有客户端必须同时换成新 jar，协议不一致连不上。**左键开火不加包；挥手对空 / 对方块 / 对实体三种在容器里都触发开火（下），不需要编号 8 的补包。
**按 3.2a 裁定 r4 改写（第二版提交）**：终点不再调 `WeaponDestruction` / `WeaponDestructionService` 任何写入口，不调 `beginTerminal`（它会发 `ExplosionEvent.Start`，不是纯闸门），不发任何爆炸事件、不调 `level.explode`、不调 `ShipDamageEvents`。新顶层类 `bread/rpg/BreadRpgCell`（AIR / SOLID / ERA / CAGE / BLOCKED）+ `BreadRpgBlockBreak`：纯函数 `pick(kind[], resistance[], heat)`，每发最多 4 格、抗性预算 24（每格 `max(爆炸抗性,1)`）；破甲取命中格起沿弹速 5 格（船上先 `VsPhysics.directionToLocal`），遇空气跳过，遇 BLOCKED / 预算不够即停，ERA、`fencearmor` 只拆那一格就停；高爆取命中格 + 命中面内离弹着点最近的 3 格，拆不动的跳过。每格的闸：非空气、非液体、硬度 ≥ 0、`WeaponDestructionService.mayAlterSurface`（只读：CBC 非 `NO_DAMAGE`、区块已加载、`isLiveLevel`、硬度、`MiluStrikeOps.mayBreakAt`（恒真）、`StrikeZoneOps.protectsBlocks`），拆法 `level.destroyBlock(pos, false)`。终点闸改为自有一次性标记 `radaraddon_rpg_terminal` + `BreadMissileVsSafety.isOwnShipBlast`（是本船就静默销毁，不炸）。空中自毁不拆方块。`BreadRpgRules` 删掉了不再使用的威力常量。原第一版走 `directed/highExplosive` 时核过的两条照记：`WarheadPenetration.of` 因类名含 `rocket` 返回 0；`StrikeHooks.blast` 的 `isBombClass` 为 false。
**destroyBlock / setBlock 路上的血量写入（3.2a 第 4 条 grep）**：`setBlock` 上的 Mixin 4 个——`MixinDestructionBlockRevision`→`WeaponDestructionService.blockChanged`（只把排队格标 stale）、`MixinTrackShellGuard`（作用域内可取消）、`MixinLevelTaovBuildShapes`（加 flag 16）、`MixinLevelChunkAircChange`（气室脏标记）——都不写血量；`BlockEvent` 订阅者都是 `BreakEvent` / 放置事件（`destroyBlock` 不触发），`eo/OpticalEnvironmentEvents` 收 `NeighborNotifyEvent` 只清缓存；履带 / 车轮 / 旋翼没有移除钩子。**会写的两处（"方块没了就判死"，已报审查者待定）**：`campaign/CampaignBases.java:43`（战役固定组件根方块没了→`CampaignCombat.damage(u,u.hp)` 整单位击毁）；`fleet/FleetPartBlock.java:39`→`FleetLauncherBlock:53`→`FleetStructure.check:62-71`（结构化舰队发射器部件格被拆→战役单位击毁，无战役则整机掉落）。另：TAOV 自身按 VS 质量判沉、`MixinAIManagerCombatMass` 对已有扣账的船按活体质量重算 `hpLeft`——是"拆方块"本身的后果，RPG 不额外写。
**复审 (a)(b) 加闸（第三版）**：`BreadRpgBlockBreak.killsAUnit` 只读判定——方块是 `FleetPartBlock` / `FleetLauncherBlock`，或 `CampaignBases.at(level,pos)` 给出的非机动单位且 `pos` 正是它的根方块——判 BLOCKED（破甲停在那里、高爆跳过）。`campaign/*`、`fleet/*` 未改。容器加一项：地面木板墙中间放舰队部件格、另一处放登记为战役固定组件根的铁块，各吃破甲、高爆各一发 → 两格都在、单位 hp 100 不变（替身：`CampaignBases.at` 查测试表、`FleetPartBlock` 测试方块），`RPG_TEST done: 28 pass, 0 fail`。(e) TAOV 按质量重算属方块破坏本身的后果，按复审接受（第 7 段）。
**与卡的出入（执行者决定，请审）**：①弹体直接命中实体时不调 `AbstractArrow.onHitEntity`（它会按 速度×20 打任何实体，含非生物载具实体），直接进终点，伤害只有终点那次 `LivingEntity` 范围伤害（破甲 3.5 格 20、高爆 5.5 格 35，伤害源 `explosion(弹, 射手)` 只是伤害类型、不产生爆炸）。②R 键冲突上下文 `EmptyRpgHeld`：只有主手空 RPG 时该映射才算激活，平时不占 R；按下仍按卡用原始键状态取上升沿。③后喷对射手撞墙用 `explosion(null,null)`，伤害随难度缩放（简单 3、普通 4、困难 6，原版规则），容器验收在普通难度。④空中自毁 100 刻同终点（不拆方块）；弹速每刻拉回 6（同面包），无重力，不 pin、不 discard 修坐标。⑤按键分类用 `key.categories.misc`（同 HMG，仓库无面包按键分类）。
**载具血量字段（3.2 grep，相对 `com/yourname/radaraddon/`，A6 前后 dump 至少含这些）**：`campaign/CampaignUnit` `hp/destroyed/damageTick/tickBlocks/tickMass/hullBlocks/damage`（写口 `CampaignCombat.damage:305`）；`munitions/AiCombatMass.BY_SHIP`（写口 `applyFraction`）；`ai/ground/GroundTacCrew.hp`（只读算出）、`ai/ship/ShipPilot.hp`（不写）；`rotor/HeliRotorBlockEntity.integrity`；`vehicle/wheel/TrackBlockEntity` `beltHp/roadHp/endHp`、`WheelBlockEntityBase` `tireHp/hubHp`；`strike/StrikeZoneState.hp`；`campaign/CampaignCityFlak.SITE_HITS`；`combat/ShipDamageLedger` 待结算量。`CampaignVehicleBlockEntity` 自身无 HP。RPG 代码一个都不调。
**编译通过**（容器台 javac，官方名 MC 1.20.1 + Forge 47.2.0 + VS 2.3.0-beta.10，零错误）：`bread/rpg/*` 全部（含 `BreadRpgBlockBreak`）、两个弹体、两个终点、模型、渲染器。**未编**：整模组（init 注册类、`BreadHmgNetwork` 那一行只做了源码核对），等 Grok 本机 `compileJava`/`reobfJar`。
**离线**：验收 3 `sh tools/ai/bread_b2a/test_rpg_backblast.sh` → `RPG_BACKBLAST done: 10 pass, 0 fail`（卡里 5 条 + 正后 2/4 格、锥内 25°、零向量）。3.2a `sh tools/ai/bread_b2a/test_rpg_blockbreak.sh` → `RPG_BLOCKBREAK done: 12 pass, 0 fail`（四连铁 4、五连铁 4、黑曜石 0、八连木板 4、ERA 1，另：fencearmor 1、空隙后续拆、遇不可拆即停、高爆铁面 4 / 黑曜石 0 / 跳过不可拆、抗性 12 两格）。
**运行已验（容器 TK-017）**：`tools/ai/bread_b2a/realgame`（`build.sh.txt`/`run.sh.txt`，台子用 `tools/ai/ground/realgame/setup.sh`）→ 第二版 `RPG_TEST done: 26 pass, 0 fail`。A1：真 X11 R 键（xdotool XTEST）→ `_2`、副手 3→2、三物品冷却；伪造包（已装时发）服务端不变；高爆 → `_3`；只有背包里有弹 → 不装；开物品栏按 R → 不装。A2：已装左键 + 再点 40 次 → 恰好 1 发且是破甲弹，筒变空；面前 1 格墙 → 不发、筒不变；创造 / 生存空筒对 3 格外玻璃点 / 按住 2 秒 → 玻璃在、无掉落；空筒左键尸壳生存 / 创造均不掉血；已装对玻璃（6 格外）/ 对尸壳 → 各发 1 发（挥手三种情况都到服务端）；已装右键 → 无。A5：正后 2 格尸壳 20→12.3 且着火，侧面 3 格不掉血，身后空旷射手不掉血，身后 2 格墙射手 20→16。A4（真 `BreadRpgBlockBreak`）：30 格外三条静止 VS 船，42 发全部在船体前一步内起爆、无一发穿到船后、0 发仍在飞；每发拆块数——破甲打 2 层厚木板墙 20 发全是 2（沿弹道把两层都钻穿），高爆打木板 20 发 2–4，破甲打 5 层深铁块正好 4，高爆打铁块 3。替身：`WeaponDestructionService.mayAlterSurface`（只查区块 + 硬度）、`BreadMissileVsSafety`（不跳过、非本船）、IFF=0、`RackVsLaunch` 空、注册表抄真行。
**运行待验**：A3（IFF / RWR 需要整模组）；"站在自己船上往外打不炸本船"（真 `BreadMissileVsSafety` 编不进测试模组）；**A6 的血量部分**（要 AI 坦克 / AI 船 + 整模组，容器无 TAOV；方块部分已在容器验：铁块每发 ≤ 4）。面包原值回归对比（`explode 2.0/3.0`）不再适用：现在根本不走爆炸，记此说明；整模组编译；本机实机各项。

### B 段 APS（`feat/bread-b2a-aps`，从 A 分出）
**来源**：同一 jar；类 `ApsBasic{Green,Sand}Block`、`ApsType{1,2,3}{Green,Sand}Block`（六个逐字相同）、`ApsType1GreenBlockEntity`、`ApsBasicGreenBlockEntity`、`PortableAPSBlock{,Entity}`、`APSammoItem`、`Portable_APS_place/Portable_aps_lifeProcedure`。方块属性照抄：`METAL`、`strength(1,10)`、不遮挡、非红石导体、视觉形状空；基座碰撞＝16×10 底板 + 12×6 立柱，单兵型 3..13 柱；放置朝向＝面向放置者。
**新增**（包 `bread/hardkill/`，全部顶层类）：`BreadApsKind`、`BreadApsColor`、`BreadApsRules`（纯函数）、`BreadApsEligibility`（纯函数，标签成员关系由调用方给）、`BreadApsThreats`（威胁表 + 统计）、`BreadApsEngage`（每刻流程 + `kill`）、`BreadApsBaseBlock`、`BreadApsLauncherBlock`、`BreadApsBlockEntity`、`BreadPortableApsBlock`、`BreadPortableApsBlockEntity`。资源：9 个方块状态、15 个方块模型、9 个物品模型、15 个 custom 模型、9 张贴图、9 张战利品表（jar 原样改命名空间）；实体标签 `aps_hardkill_targets`（28 条，全部 `required:false`）。仓库里已有的 `custom/apsji_zuo_lu_se_`、`custom/dan_bing_bu_shu_xing_aps`、`custom/apsdan_yao_` 及几张 `aps*` 贴图与 jar 不同（他人此前改过，其中 `apsji_zuo_lu_se_` 的父模型指向未安装的 `create_no_touching`），按"不覆盖他人更新"保留未动，外观以本机实机为准。
**注册 ID（只追加）**：方块 + 方块物品 `aps_basic_{green,sand}`、`aps_type_{1,2,3}_{green,sand}`、`portable_aps`；物品 `ap_sammo`；方块实体 `aps_basic_green`、`aps_type_{1,2,3}_{green,sand}`、`portable_aps`（8 个，已加进 `BreadLegacyBlockEntityIds.PATHS`，由 `BreadLegacyAliases` 建旧档别名）。存档键只追加 `aps_cd`、`aps_sig`；物品栏用原版容器 NBT（`Items`），单兵型沿用 ForgeData `life2` / `partical`。创造页：`portable_aps` 显式进 ARMOR（原会被 `portable` 优先规则放进单兵），其余 `^aps` / `ap_sammo` 规则本来就进 ARMOR / aps 小节。`inventory.csv` 27 行改 `ported,bread/hardkill,B2A`。
**与卡的出入（请审）**：①冷却在"判空"之前递减（容器 B1 发现：冷却只在有弹在飞时才走，导致 1 秒后的第二发遇到仍在冷却的 APS 打不了）；每刻多一次整数比较，不 `setChanged`。②`BreadApsRules.inVolume`：目标点与 APS 中心重合时车载型判"不在锥内"（容器 B1 发现：从背后打来、下一步正好落在 APS 中心的弹被误拦；离线测试已加这条）。③白名单按用户原话"我们的反坦克导弹"多加 `vikhr_missile`（舰队 Vikhr，`required:false`）。④统计没法挂 `ApsCommands`（`aps/*` 在不许碰名单），`/radar_munition` 也没有 status 子命令，所以在 `MunitionEvents` 加一行子命令 `/radar_munition bread_aps` 输出 `BreadApsThreats.stats()`。⑤单兵型被弹打中 50% 碎（沿用 `Portable_aps_lifeProcedure`），但不算自己拦截产生的 `ShrapnelEntity`（否则自己拦截后的破片常把自己打碎，容器 B6 会随机失败）。⑥发射器拆掉会掉出拦截弹（面包原版发射器不掉，基座掉）。⑦弹药数外观不做（只开 / 关两态，见第 7 段）。⑨（3.2a 第 5 条）`kill` 里的 `level.explode` 已删，只剩声音、粒子、3 个零伤害破片和 CIWS 式收尾。⑩复审 H3：`sweptIn` 改为 `inVolume(P) || (|P−O| > 射程 && inVolume(P+V))`（第二项只管一步跨过外缘；背后 3 格、下一步落在正前的弹不再算），离线加两条（正后 3 格 6/刻朝 O → 否；正前 23 格 6/刻朝 O → 是）。⑪复审 M1：`pick` 从 `floorMod(gameTime + pos.hashCode(), 表长)` 起环形看 32 个，表超过 32 时每刻换起点，不会饿死后面的弹。⑫`ShrapnelEntity` 自身：命中实体只 `ShrapnelhitfireProcedure`（点燃被命中实体 10 秒、销毁自己），落地即 `discard`，尾迹 `TtrailProcedure` 只是粒子；不调 `WeaponDestruction` / `level.explode`。拦截破片若擦到附近生物会点燃它（面包原样），不涉及任何载具血量。⑧限制写进发射器提示：装在 Create 活动结构 / 炮塔活动部件里不工作，VS 船上正常。
**编译通过**（同 A 的容器台 javac，零错误）：`bread/hardkill/*`、`Portable_aps_lifeProcedure`。**未编**：整模组（init 注册类、`MunitionEvents` 那一行、`CreativeSubTabRules` 只做了源码核对 / 离线 ctab 检查同基线）。
**离线**：`sh tools/ai/bread_b2a/test_aps_offline.sh` → 验收 1 `APS_RULES done: 25 pass, 0 fail`（六档边界、正前迎头、正后车载否 / 单兵是、21 格、偏 8 格、P 外 P+V 内、0.3、远去、侧后、背后落点在中心）；验收 2（选离线，读真标签 JSON）`APS_ELIGIBLE done: 14 pass, 0 fail`。**回归**：`--bread`（换成面包原判定）→ `FAIL radaraddon:antiairmissiletanshe`、`FAIL radaraddon:cruisemissiletanshe`、`FAIL createbigcannons:he_shell`、`FAIL createbigcannons:ap_autocannon`、`FAIL minecraft:arrow`、`FAIL minecraft:snowball`，`8 pass, 6 fail`。
**运行已验（容器 TK-017）**：`TESTS=-Daps.test=true` 跑同一台子 → 去掉 `level.explode`、RPG 改真拆块后重跑 `APS_TEST done: 15 pass, 0 fail`。B1：红石上升沿把装 2 发的一型打开；绿发射器放沙基座开不了；30 格外朝它上方 2 格 1 秒一发打 6 发 RPG（瞄上方是为了到达的弹不把被测 APS 拆掉）→ `KKTTTT`（前 2 发被打掉、后 4 发飞过），打光自动关机；背后打来的不拦、弹药不动。B2：CBC `he_shell`、`antiairmissiletanshe`、雪球各 5 发从它 3 格旁飞过 → 0 次开火、4 发不少；`antitankmissile_5tanshe`、`farrocketexplosiontanshe` 各 3 发 → 6/6 被拦（中途补弹重开）。B4：APS 装在 VS 船上，船偏航 −90°、俯仰 20° 后（新前向 0.94, 0.34, 0）从新前方打来 → 被拦；从原世界北面（现侧后）打来 → 不拦。B5：64 台开机、无火箭 200 刻 → 遍历 0、clip 0；再放 40 发白名单弹 → 每刻遍历最多 2048（=64×32）、clip 最多 0（远去的弹，不进 clip）；服务端最长一刻空闲 9.8 ms、繁忙 9.6 ms（软件渲染客户端同进程）。B6：17 格外擦过 → 不拦；四个方向各 1 发 → 4/4 被拦，第 4 次后方块消失。B8：停服后威胁表 0；过程中表随弹消失减少。替身：`IncomingMunitionFilter`（只认本船发射）、CIWS 收尾两个钩子（空）、破片（普通箭，真 ID）、三种标签弹用替身实体挂真 ID、`WeaponDestruction` 只记录。
**复审 H3 / M1 后（第三版）**：离线 `APS_RULES done: 27 pass, 0 fail`、`APS_ELIGIBLE 14/0`。容器重跑：B2 原先从 APS 背后（南面）射来、过去能"拦下"正是 H3 漏洞（下一步落在正前），已把 B2 的弹改为从正前射来，`6/6` 被拦、旁过 0 消耗；B1 背后项通过；整套 `APS_TEST done: 15 pass, 0 fail`。另一次重跑 B1 出现 `TKKTTT`（第 1 发漏拦）：6 格/刻时每刻拦截率 0.6、在 20 格内约 4 次掷骰，单发漏拦约 2.6%，两发都拦约 95%，属设计概率，不是回归。
**运行待验**：B3（IFF 同码 / 异码要真 `IncomingMunitionFilter` + `IffRegistry`）；B7（装面包 2.7.0 的旧档换 jar，连续进两次）；拦截时 CIWS 收尾两个真钩子；整模组编译；本机实机各项（开关声、BSL 下粒子、模型外观、坦克上实战）。

## 7 风险与未知
- 6 格/刻的弹对 VS 船的命中判定没实测过（3.2 末条有处理规则）。
- `WeaponDestruction.directed` 威力 2 对船体的实际穿深没核过；A4 要求软方块 ≥ 2 格、A6 要求铁块 ≤ 4 块，两头按容器实测标定威力并记数字，不许改 `destruction/*`。
- 没按名字搜到现成的"血量债"类（`Debt` / `hpDebt` 无命中）；AI 船 / 坦克的血量字段在哪、叫什么由执行者 grep 确认（3.2 已要求），本卡只保证 RPG 路径不写它们。
- `antitankmissile_1..4/7tanshe`、重型火箭等尚未移植，白名单里是预留（`required:false`）；它们移植后速度若 ≥ 12，拦截率只有 0.1，到时按实测再议。
- `agm_*` 若是逻辑弹（无实体阶段）则那段 APS 看不到；只在有实体时可拦。
- `EntityLeaveLevelEvent` 在区块卸载时也会触发，弹重新加载会再走 Join（`loadedFromDisk`），表不会漏；执行者在 B8 顺带确认。
- 面包 APS 模型有"几发弹 / 是否开机"的多套外观（`models/custom/aps*`），jar 的 blockstate 只按 `facing` + `powered` 切；弹药数外观若需要方块状态属性，新增属性会改方块状态表——**不加**，只做开 / 关两态，写进第 6 段。
- 原版挥手包在"左键对着方块且 `canAttackBlock=false`"时是否每次都发、服务端 `swinging` 是否都能置位，执行者在 A2 里对空 / 对方块 / 对实体三种情况各验一次；有一种不触发，就给这种情况补一条 `bread_mw` 开火包（编号 8，同一次协议升级里），写进第 6 段。

- **（已由 3.2a 裁定 r4 处理：RPG 改走 `BreadRpgBlockBreak`）** 执行者 11-24 原报告：`WeaponDestruction` 管线自身会写血量类字段：A 方块损失→战役 HP：`WeaponDestructionService.commit:551`→`reportBlocks:813`→`ShipDamageEvents.blocks`→`ShipDamageLedger.flush`→`CampaignEvents.damage:16-32`→`CampaignCombat.damage`，量＝拆块数×`kind.hp`/max(100,`hullBlocks`)，门：拆到战役船体块（`CampaignRuntime.unit` 不查 enabled）；B `CampaignProtection:29-54` 吃服务发的 `ExplosionEvent.Detonate`（`:492`，每域一次）→静态节点单位 2r 内扣 max(20,15r)，源实体已 discard 时回执随机可重复扣；C 同一 Detonate→`CampaignCityFlak.SITE_HITS`；D `filterEvents:497`→`HeliRotorBlockEntity.damageIntegrity`；E `commit:524-532` `cell.bored`→履带 / 车轮 HP；F `submitChecked`→`CampaignCollision.blast`（战役启用时按距离扣）。A 可以看作"只走方块破坏"的折算，B–F 是额外的。等裁定；裁定前 RPG 用卡定入口。
- （执行者 11-24，3.2a 第 4 条，复审已定并已做）`CampaignBases:43` 根方块与舰队发射器部件格判 BLOCKED。`MixinAIManagerCombatMass` / TAOV 按 VS 质量重算 hp 与判沉：拆方块本身的后果，复审接受。
- （执行者 11-24，B 段，已按 3.2a 第 5 条处理）APS `kill` 原照卡用 `level.explode(null, P, 1.0F, NONE)`，它发的 `ExplosionEvent.Detonate` 会进 `CampaignProtection`；现已删掉，只留声音、粒子、3 个零伤害破片。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
（执行者按 Fable 复审消息照抄，11-24，审 A@ffe57c8ea / B@16e6776f4）
- 裁定 (a)(b)：加闸。战役固定组件根方块、结构化舰队发射器（`FleetPartBlock` / `FleetLauncherBlock`）部件格在 `BreadRpgBlockBreak.classify` 判 BLOCKED（破甲停、高爆跳过）——一发拆一格导致整单位击毁属"额外伤害"。只读判定，不改 `campaign/*`、`fleet/*`；容器加一条两类格子各打破甲 / 高爆 → 方块在、HP 不变。(e) TAOV 按质量重算属方块破坏本身的后果，接受，记第 7 段。
- A 段 3.2 / 3.2a：通过（`pick` / 预算 / ERA / CAGE / line / face 看过；不调 `WeaponDestruction` / `explode` / `ShipDamageEvents` 已 grep；自有终点标记 + `isOwnShipBlast` 替代 `beginTerminal` 可以）。加完上面的闸即可合。
- B 段 3.3 / 3.4：修后合。H3：`sweptIn` 改为 `inVolume(P) || (|P−O| > RANGE && inVolume(P+V))`，测试加"正后 3 格速度 6 朝 O → 不可打""正前 23 格速度 6 朝 O → 可打"；出入②保留。M1：`pick` 从 `floorMod(gameTime + pos.hashCode(), size)` 起环形看 32 个。
- 通过项：冷却判空前递减；`kill` 去掉 `level.explode`；白名单 ∧ ¬no_effect ∧ ¬bomb；Join / Leave / Unload / Stopped 表维护、无世界实体查询；每台每刻 ≤ 1 clip；敌我走 `IncomingMunitionFilter`；`pick` 后才 `kill`。要求确认 `ShrapnelEntity` 命中 / 落地不调 `WeaponDestruction` / `level.explode`。
- 复跑范围：只重跑 B1 背后项 + 新加两条。
- **终审（Fable 11-24）：通过。** A `feat/bread-b2a-rpg@73f0111fc`、B `feat/bread-b2a-aps@7eeb99b52`；只看了 16e6776f4→7eeb99b52 的 3 个文件 diff（`killsAUnit` 闸、`sweptIn` 外缘式、ring 扫描起点），均按裁定；容器 / 离线数字以第 6 段为准，审查者未复跑。状态改待合，交整合会话合线；实机项留部署后验。
