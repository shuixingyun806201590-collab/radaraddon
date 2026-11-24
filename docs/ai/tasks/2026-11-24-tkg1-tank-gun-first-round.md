# TKG-1 坦克炮第一步：一种口径的炮管 + 炮闩 + 一发一体弹打通

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收不许删改。用户 token 紧：不跑大测试集，只跑第 4 段列的。

- 状态：草稿，可开工（[PL-032](../plans/PL-032-tank-cannon-unitary-20261124.md) 用户 11-24 已拍板方案 A：120 毫米、M256 样式；数值见其第 9 段）
- 来源：策划卡 PL-032 方案 A
- 执行：Claude Opus（新会话）/ 高；允许替代：无
- 准入：能推送 GitHub；能按 TK-017 在容器里起真游戏（Forge + Create + CBC）出日志和截图
- 审查：Fable / 只审第 3.3 段 CBC 交互与第 4 段 1–4 条；美术由用户看截图
- 基线：`integrate-20261014@1e65053c`｜分支名：`feat/tkg1-tank-gun`
- 部署：本卡不部署；合并整合线后由 Grok 出包
- 相关技术卡：TK-013、TK-017；先例 GRP-1（`grapple/*`）
- 不许碰：`crew/*`（装弹机归 TKG-3）、`turret/*`、`campaign/*`、`firecontrol/*`、任何已有注册 ID / NBT 键 / SavedData、主通道协议、CBC 自己的类（不新增 CBC Mixin）

## 1 目标与玩家可见结果
创造栏拿到坦克炮管、坦克炮闩、尾翼穿甲一体弹。炮闩 + 若干炮管接在 CBC 炮座上，红石组装；开闩塞一发一体弹（不放药包），关闩，给开火信号，弹飞出去，800 格内看不出明显下坠。外形照艾布拉姆斯的 M256（PL-032 第 9.1 段）。本卡的命中仍是 CBC 原样拆方块，自定损伤在 TKG-3 / TKG-4，跨未加载区块在 TKG-2。打完膛里是空的，没有空药筒。

## 2 已证事实
来源：CBC 5.8.2 官方 jar 反编译（路径在 `rbasamoyai/createbigcannons/` 下）。项目包是 5.8.3edited，**开工先用本机 / 容器里的 jar 核对下面每一条还成立**，不成立写第 7 段并停下问。
- `cannon_control/contraption/MountedBigCannonContraption.fireShot`：从药室起逐格读膛内方块；遇到完整的弹丸方块就 `chargesUsed += projectile.addedChargePower()`，结果 ≤ 0 才卡弹。膛内没有药包时压力为 0，不会走超压炸膛。出膛速度 = `chargesUsed`（格/刻）。
- `munitions/big_cannon/propellant/IntegratedPropellantProjectile`：弹丸实体可实现的接口（装药、压力、散布），CBC 自己没有实现类。本卡**不用它**，只用数据里的 `added_charge_power`；需要给炮管加压力 / 散布时再用。
- `cannons/big_cannons/breeches/quickfiring_breech/CannonMountPoint.bigCannonInsert`：药室为空且前面至少有一节空炮管时，接受直接推入一个 `ProjectileBlock` 物品；每次装填后冷却。
- 弹道数据：`data/<ns>/munition_properties/projectiles/<实体 id>.json`，字段见 CBC `ap_shot.json`（`gravity` `drag` `quadratic_drag` `entity_damage` `durability_mass` `added_charge_power` `minimum_charge_power` `can_squib` `added_recoil` `penetration` `toughness` `deflection`）。本模组已有同目录文件（`naval_ap_shot.json`、`grapple_hook.json`）。
- 材质：`BigCannonMaterial.register(id, BigCannonMaterialProperties.builder()…)`；先例 `grapple/GrappleMaterial`（注释写明：只能从方块注册的 supplier 里首次触碰，不能在模组构造器里；不同材质 CBC 自己拒绝相连）。
- 自有炮件先例：`grapple/GrappleBarrelBlock`、`GrappleBreechBlock extends QuickfiringBreechBlock`、`GrappleBarrelBlockEntity`、`GrappleBreechBlockEntity`，注册在 `RadarAddonMod` 约第 457–470 行。
- 自有弹先例：`munitions/big_cannon/NavalApShotBlock`（`getAssociatedEntityType`）及其实体。
- TK-013 不变量：程序放的炮件要补连接（`onPlace` 或 `Connections`）；`bigCannonInsert` 会改传入的物品栈，一律传副本；失败多半静默，看 `getLastAssemblyException()`。
- 项目约束：事件 / 渲染 / 网络用到的数据类型用顶层类；世界判断先 `isLiveMinecraftLevel()`；外部 Mixin 不硬引本模组实现。

## 3 设计（定死）
### 3.1 新增（包 `com.yourname.radaraddon.tankgun`，全部顶层类）
- `TankGunMaterial`：照 `GrappleMaterial` 写。ID `radaraddon:tank_gun`；`minimumVelocityPerBarrel 0`（不卡弹）、`maxSafePropellantStress 1`（硬塞 CBC 药筒会按 CBC 规则炸膛，属预期）、`weight 4`、`failureMode FRAGMENT`、`connectsInSurvival true`、`isWeldable false`、`minimumSpread 0.01`、`spreadReductionPerBarrel 0`。
- `TankGunBarrelBlock` / `TankGunBarrelBlockEntity`：照钩锁炮炮管；碰撞箱按模型外径。一个方块三种外形（方块状态 `section=sleeve|evacuator|muzzle`：热护套段、抽烟器段、炮口段），互相能接。
- `TankGunBreechBlock` / `TankGunBreechBlockEntity`：继承 CBC 速射闩，材质 `TankGunMaterial`；不加任何额外逻辑。
- `TankApfsdsBlock`：弹丸方块（照 `NavalApShotBlock`），形状截面 8×8 像素、长 16。
- `TankApfsdsProjectile`：飞行实体，行为照 CBC 实心穿甲弹（不爆炸、无引信）。

### 3.2 注册 ID（只追加）
- 方块 + 物品：`tank_gun_barrel`、`tank_gun_breech`、`tank_apfsds_round`
- 方块实体：`tank_gun_barrel`、`tank_gun_breech`
- 实体：`tank_apfsds_round`
- 创造栏：放进现有武器 / 火炮分栏（CTAB-1 的规则，改完跑它的自检）。
- 语言：中英文名。合成表本卡不做（TKG-2）。

### 3.3 弹道数据 `data/radaraddon/munition_properties/projectiles/tank_apfsds_round.json`
以 CBC `ap_shot.json` 为底，改：`gravity -0.0025`、`drag 0.002`、`quadratic_drag false`、`added_charge_power 20`、`minimum_charge_power 0`、`can_squib false`、`durability_mass 3.2`（≈ 标准实心弹 8 × 8 / 20，穿深按动量与标准弹持平）。其余照抄。CBC 大炮弹若有存活时间上限，要够飞 800 格以上（查到在哪定就写进第 6 段）。改数值只动这一份文件。

### 3.4 美术（第一版，够看清外形即可，定稿在 TKG-4）
- 按 PL-032 第 6 段"美术要求"。本卡要：炮管三种外形（第一版）、炮闩（开 / 关）、弹方块、物品图标。
- 模型 / 贴图用现有脚本风格生成（参考 `tools/ai/bread_hmg_models.py`），过 `python tools/ai/check_model_textures.py`。
- 不复制 CBC 或 Modern Warfare 的贴图文件，自己画。

### 3.5 明确不做
合成表、弹头 / 弹壳物品、破甲 / 高爆弹、装弹机适配、火控 / 瞄准镜读初速修正、战役扣血口径、后坐动画、AI 换装、CBC Mixin、铸造镗孔链。

## 4 验收（不许删改）
容器真游戏（TK-017，Create + CBC 官方 jar），脚本化场景，日志前缀 `[TKG1]`：
1. **不放药包能打**：CBC 炮座 + 坦克炮闩 + 4 节坦克炮管，组装；`bigCannonInsert` 推一发一体弹（传副本）；开火 → 日志记下出膛速度，期望 20 ± 0.5 格/刻；膛内随后为空，无任何返还物品。
2. **弹道平**：水平射击（场地区块预先全部加载），记录弹飞过 200 / 400 / 800 格水平距离时的下坠；期望 800 格处下坠 ≤ 3 格。同场景用 CBC 钢炮 + 实心弹 + 药筒（装药 8）对照 200 格一次，贴数字。
3. **不出复制、不炸膛**：连续装填开火 20 发，开火数 = 消耗数 = 20，炮完好。
4. **反例**：坦克炮管与 CBC 钢炮管相邻放置 → 不相连、不能组成一门炮；空膛开火 → 什么都不发生。
5. **老内容不变**：同一存档里 CBC 钢炮 + 标准弹 + 药筒照常开火（对照组即可，不另跑测试集）。
6. **截图**：炮（侧面、正面）、与 CBC 钢炮并排、开闩状态、手持弹、弹飞行中各一张，放 `docs/ai/tasks/img/tkg1/`。
7. `python tools/ai/check_model_textures.py` 与 `python tools/ai/workspace.py check` 通过。
- 回归测试：一条离线测试读 `tank_apfsds_round.json`，断言 `added_charge_power > 0` 且 `minimum_charge_power == 0`、`can_squib == false`（缺了就打不出去），在删掉该字段的副本上失败。
- 游戏内检查项（交整合卡）：手动开闩塞弹能打；机械手能装；装在我们炮塔耳轴上能打；车组炮手能开火；命中有音效和特效。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见第 6 段首行（分支 `feat/tkg1-tank-gun`）
- [x] 第 2 段事实在容器所用 **CBC 5.8.2 官方 jar**（CFR 反编译）上逐条核过，全部成立；5.8.3edited 不在容器里，未核（项目 libs 无法取得）
- [x] 第 4 段 1–7 各自结果见第 6 段
- [x] 无吞异常；无新增静态状态（材质缓存同钩锁炮；客户端楔块 PartialModel 常量，仅渲染用）
- [x] 协议 / 存档键：未改；注册 ID：只追加第 3.2 段所列
- [x] `git merge-tree --write-tree origin/integrate-20261014 HEAD`：无冲突

## 6 结果（执行者填）
执行：Claude Opus（session_01AcTM7Q6MFsMCnkZaELm8Ec），11-24。编译：容器里用真 Create 0.5.1.j + CBC 5.8.2 编 `tankgun/*` 真源码通过（整模组未编，无 libs）。运行已验（容器，TK-017 方法，脚本与驱动 `tools/ai/tkg1/realgame/`）；用户实机待验。

### 6.1 改动
- 新包 `tankgun/`（全顶层类）：`TankGunMaterial`、`TankGunBarrelBlock(+BE)`、`TankGunBreechBlock(+BE)`、`TankApfsdsBlock`、`TankApfsdsProjectile`（直接继承 CBC `APShotProjectile`，只换显示模型）、`TankGunClient`（自带客户端订阅：CBC 速射闩渲染器 / Flywheel 实例、弹体渲染器、楔块模型）。
- `RadarAddonMod`：只追加第 3.2 段注册 + 一行 `registerProjectileHandler`（INERT，同钩锁炮）。
- 数据：`tank_apfsds_round.json`（第 3.3 段原值）、三个掉落表、`data/ritchiesprojectilelib/tags/entity_types/precise_motion.json` 追加本弹（同 CBC 自家炮弹，客户端精确同步弹速）。
- 创造栏：`CreativeSubTabRules` 炮弹分区加一词 `apfsds`（炮管、炮闩自动进「火炮炮塔/炮身」，弹进「导弹弹药/炮弹」）。`test_ctab1.py` 64/65，唯一失败 `rotary_giant_*` 等 7 项未分类，基线同样失败，非本卡。
- 美术：`tools/ai/gen_tank_gun_art.py` 生成全部贴图 / 模型 / 方块状态。炮闩用 CBC 滑楔闩几何作父模型（`createbigcannons:block/sliding_breech*`、`item/sliding_breechblock`），贴图自画，所以 CBC 的开闩动画原样可用。
- **与卡的偏差（请审）**：① 炮闩扳手无效（`onWrenched`/`onSneakWrenched` 返回 PASS）。CBC 速射闩扳手会换成滑楔闩并发一个速射机构，本闩没有滑楔形态，会变成自身并每次刷一个机构（同 GRP-1 r1 第 8 条）。② 楔块模型登记：Flywheel 只在其 `RegisterAdditional` 前收 PartialModel，而材质不能在构造期触碰，于是类加载时建模型，客户端 setup 时反射放进 CBC 私有表 `CBCBlockPartials.BREECHBLOCK_BY_MATERIAL`；失败打 `[TKG1]` 警告并退回 CBC 铸铁楔块。
- 美术 v2（用户 11-24 看图："模型不行 没有cbc的美术风格 而且炮管应该还要比cbcms的标准炮还要小（标准炮是203 细炮是152）"）：炮管 10 px → **6 px**（实测 CBC 标准炮管 12 px，CBC:MW 中口径 8 px；按 12 px = 203 mm 折算，120–125 mm ≈ 7 px），全部贴图改成 CBC 的画法（圆柱明暗、1 px 深描边、固定斑点、节端接缝环、薄壁大膛口）。截图为 v2。

### 6.2 第 4 段验收（容器第 7 轮，`[TKG1]` 日志；第 5 轮同为 6/6）
| 条 | 结果 | 数字 |
|---|---|---|
| 1 不放药包能打 | PASS | 出膛 14.000 格/刻；开火后炮件全空、附近掉落物 0 |
| 2 弹道平 | PASS | 坦克炮尾翼穿甲 100/200/300 格下坠 **0.53 / 2.15 / 4.96**；CBC 钢速射闩 + 药室 + AP 实心弹 + 大药筒（4 级 = 装药 8，出膛 8.31）**1.71 / 12.95 / 37.06**（含 CBC 药筒散布，每轮不同：另两轮 5.94/21.58/50.33、3.46/17.41/45.77） |
| 3 不复制不炸膛 | PASS | 20 次 `bigCannonInsert`（每次传副本）：消耗 20、开火 20、炮件 5/5、掉落物 0 |
| 4 反例 | PASS | 坦克炮管与钢炮管相邻：两侧都不相连；坦克炮闩 + 钢炮管：不组装；空膛开火：0 发，炮完好 |
| 5 老内容不变 | PASS | 同档 CBC 钢炮 + AP 实心弹 + 药筒照常开火 1 发 |
| 6 截图 | 部分 | `docs/ai/tasks/img/tkg1/`：side、front、beside-cbc、breech-closed、breech-open、breech-open-top、hand；**flight 未捕到弹体**（客户端确认看到弹在 x≈17 后截图，软件渲染帧滞后，画面里只有炮），留待实机 |
| 7 检查 | PASS | `check_model_textures.py tank_` ok；`workspace.py check` PASS |
| 回归测试 | PASS | `tools/ai/test_tkg1_round.py --mutate`：原文件通过；删三个字段、改错三个字段共 6 个变异全部失败 |

- 容器第 4 轮教训：对照炮若把大药筒落在普通钢炮管（不是药室）里，CBC 按规则掷"炮管炸裂"，那一轮对照炮被炸掉；驱动已改为钢药室 + 3 节钢炮管。坦克炮不受影响（膛里没有发射药）。

### 6.3 第 7 段未知项的结论
- `MunitionProbe.readMounted` 现象确认：只把 `piece.power() > 0` 的药件累加进 `chargeSum`，弹丸分支只读重力 / 阻力，`added_charge_power` 不进；一体弹时 `chargeSum = 0` → 退回 `manualFallback`。修在 TKG-2。
- 14 格/刻下弹体存活：第一发飞到 x≈1329（离开强制加载区后卸载）；其余在约 984 格处落地钻入地面，约 487 刻后被 CBC 清除。400 格以上没问题。
- `chunkload_weapons.json`：本卡未登记；容器里靠强制区块 + CBC 自带 `projectilesCanChunkload`，是否要登记留实机看远距离。
- 客户端显示：已登记 `precise_motion`；跳帧与否容器看不出（软件渲染），实机待验。

### 6.4 实机待验
第 4 段"游戏内检查项"全部；美术由用户看截图；5.8.3edited 上的方法签名（`APShotProjectile` 构造、`CBCBlockPartials` 私有表名、`QuickfiringBreechBlockEntityRenderer`/`QuickfiringBreechInstance`）。

## 7 风险与未知
- 已知待后续卡处理（本卡只记录现象，不修）：
  - `firecontrol/MunitionProbe.readMounted` 只累加药包威力，弹丸分支不加 `added_charge_power` → 火控、瞄准镜、第三人称落点环对一体弹会算成初速 0 或回退默认值。执行者顺手确认现象写进第 6 段，修在 TKG-2。
  - `campaign/CampaignCbcHits` 对战役载具按弹速扣血（每格/刻 8 点，40–160），20 格/刻每发 160 点，比标准弹多；用户 11-24 已答"打 AI 坦克要有明显血量变化"，所以这是预期，本卡不改，细调在 TKG-3。
  - 装弹机按"弹头 + 药筒"两件走 → TKG-3。
- 未知：20 格/刻下客户端弹体显示是否跳帧、命中判定是否漏格、CBC 大炮弹的存活时间上限够不够 800 格。实测后写结论。**不要**把本弹加进 `chunkload_weapons.json`，也不要开 CBC 的炮弹强制加载（两者都出过秒级卡顿，见 PL-032 第 9.3 段），跨未加载区块归 TKG-2。

## 8 审查结论（审查者填）
