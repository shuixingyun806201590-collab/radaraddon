# TKG-1 坦克炮第一步：一种口径的炮管 + 炮闩 + 一发一体弹打通

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收不许删改。用户 token 紧：不跑大测试集，只跑第 4 段列的。

- 状态：**用户 11-24 暂停整个坦克炮（"要不不做了吧"→"整个坦克炮暂停"）**；已推内容原样保留，TKG-2 起不再推进。原状态：草稿，可开工（[PL-032](../plans/PL-032-tank-cannon-unitary-20261124.md) 用户 11-24 已拍板方案 A：120 毫米、M256 样式；数值见其第 9 段）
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
以 CBC `ap_shot.json` 为底，改：`gravity -0.0025`、`drag 0.002`、`quadratic_drag false`、`added_charge_power 32`（用户 11-24 经整合会话："出速肯定是要比其他cbc火炮要快得多的"；写卡人 11-24 改，原 20）、`minimum_charge_power 0`、`can_squib false`、`durability_mass 2.0`（= 标准实心弹 8 × 8 / 32，穿深按动量与标准弹持平）。其余照抄。CBC 大炮弹若有存活时间上限，要够飞 800 格以上（查到在哪定就写进第 6 段）。改数值只动这一份文件。

### 3.4 美术（第一版，够看清外形即可，定稿在 TKG-4）
- 按 PL-032 第 6 段"美术要求"。本卡要：炮管三种外形（第一版）、炮闩（开 / 关）、弹方块、物品图标。
- 模型 / 贴图用现有脚本风格生成（参考 `tools/ai/bread_hmg_models.py`），过 `python tools/ai/check_model_textures.py`。
- 不复制 CBC 或 Modern Warfare 的贴图文件，自己画。

### 3.5 明确不做
合成表、弹头 / 弹壳物品、破甲 / 高爆弹、装弹机适配、火控 / 瞄准镜读初速修正、战役扣血口径、后坐动画、AI 换装、CBC Mixin、铸造镗孔链。

## 4 验收（不许删改）
容器真游戏（TK-017，Create + CBC 官方 jar），脚本化场景，日志前缀 `[TKG1]`：
1. **不放药包能打**：CBC 炮座 + 坦克炮闩 + 4 节坦克炮管，组装；`bigCannonInsert` 推一发一体弹（传副本）；开火 → 日志记下出膛速度，期望 32 ± 0.5 格/刻（写卡人 11-24 改，原 20；20 格/刻那一轮的结果仍作数）；膛内随后为空，无任何返还物品。
2. **弹道平**：水平射击（场地区块预先全部加载），记录弹飞过 200 / 400 / 800 格水平距离时的下坠；期望 800 格处下坠 ≤ 3 格（32 格/刻下应约 1 格）。同场景用 CBC 钢炮 + 实心弹 + 药筒（装药 8）对照 200 格一次，贴数字。
3. **不出复制、不炸膛**：连续装填开火 20 发，开火数 = 消耗数 = 20，炮完好。
4. **反例**：坦克炮管与 CBC 钢炮管相邻放置 → 不相连、不能组成一门炮；空膛开火 → 什么都不发生。
5. **老内容不变**：同一存档里 CBC 钢炮 + 标准弹 + 药筒照常开火（对照组即可，不另跑测试集）。
6. **截图**：炮（侧面、正面）、与 CBC 钢炮并排、开闩状态、手持弹、弹飞行中各一张，放 `docs/ai/tasks/img/tkg1/`。
7. `python tools/ai/check_model_textures.py` 与 `python tools/ai/workspace.py check` 通过。
- 回归测试：一条离线测试读 `tank_apfsds_round.json`，断言 `added_charge_power > 0` 且 `minimum_charge_power == 0`、`can_squib == false`（缺了就打不出去），在删掉该字段的副本上失败。
- 游戏内检查项（交整合卡）：手动开闩塞弹能打；机械手能装；装在我们炮塔耳轴上能打；车组炮手能开火；命中有音效和特效。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见本段末推送记录（分支 `feat/tkg1-tank-gun`）
- [x] 第 2 段事实在容器所用 **CBC 5.8.2 官方 jar**（CFR 反编译）上逐条核过，全部成立；5.8.3edited 容器里没有，未核
- [x] 第 4 段 1–7 各自结果见第 6 段
- [x] 无吞异常；无新增静态状态（材质缓存同钩锁炮；客户端楔块 PartialModel 常量、炮管外形轮廓常量，仅形状 / 渲染用）
- [x] 协议 / 存档键：未改；注册 ID：只追加第 3.2 段所列（另加方块状态属性 `section`，新方块自有，不碰旧存档）
- [x] `git merge-tree --write-tree origin/integrate-20261014 HEAD`：无冲突

## 6 结果（执行者填）
执行：Claude Opus（session_01AcTM7Q6MFsMCnkZaELm8Ec），11-24，按 PL-032 第 9 段的新数值。编译：在容器里用真 Create 0.5.1.j + CBC 5.8.2 编 `tankgun/*` 真源码，通过（整模组没编，没有 libs）。运行：容器已验（TK-017 的方法，脚本和驱动在 `tools/ai/tkg1/realgame/`）；用户实机待验。

### 6.1 改动
- 新包 `tankgun/`（全部顶层类）：
  - `TankGunMaterial`；
  - `TankGunSection`（`sleeve|evacuator|muzzle`）；
  - `TankGunBarrelBlock`（带方块状态 `section`，碰撞箱随外形；没组装时潜行 + 空手切换外形）和它的 BE；
  - `TankGunBreechBlock` 和它的 BE；
  - `TankApfsdsBlock`；
  - `TankApfsdsProjectile`（直接继承 CBC `APShotProjectile`，只换显示模型）；
  - `TankGunClient`（自带客户端订阅：CBC 速射闩的渲染器和 Flywheel 实例、弹体渲染器、楔块模型）。
- `RadarAddonMod`：只追加第 3.2 段的注册，加一行 `registerProjectileHandler`（INERT，同钩锁炮）。
- 数据：
  - `tank_apfsds_round.json`（第 3.3 段 v2 原值）；
  - 三个掉落表；
  - `data/ritchiesprojectilelib/tags/entity_types/precise_motion.json` 追加本弹。CBC 自家炮弹都在这个标签里，作用是客户端精确同步弹速，**不是**强制加载区块。
  - 没碰 `chunkload_weapons.json`，也没改 CBC 的炮弹强制加载配置。
- 创造栏：`CreativeSubTabRules` 的炮弹分区加一个词 `apfsds`。`test_ctab1.py` 64/65；唯一失败是 `rotary_giant_*` 等 7 项未分类，基线上同样失败，不是本卡引起的。
- 美术 v4（用户 11-24 连续四条意见：先是"没有cbc的美术风格""炮管比cbcms标准炮小"，接着"炮栓太大""直接使用cbc和cbcms的材质"，最后"你建模的这个真不行 ……直接从cbc和cbcms的模型基础上搞"）：
  - 自画的贴图和模型全部删掉。改为照搬 CBC: Modern Warfare 0.0.6c 的模型和贴图：
    - 热护套段 ← `mediumcannon/barrel`，8 px；
    - 抽烟器段 ← `recoil_barrel`，10 px；
    - 炮口段 ← `barrel_flanged`；
    - 炮闩 ← `breech` / `breech_rotated` / `breech_item`，14 px；
    - 楔块 ← `falling_breech`。它沿模型 z 方向滑，和 CBC 速射闩渲染器滑楔块的轴一致，开闩截图已证；
    - 弹 ← `cartridge_sabot`（弹壳 + 弹托 + 长杆弹芯）。原模型 2 格长，y 坐标减半，塞进 1 格。
  - 拷贝在 `textures/block/tank_gun/cbcms/` 下，`ATTRIBUTION.md` 写明来源和许可（CBC 与 CBC:MW 的代码是 MIT，资源是 CC BY-NC-SA：署名、非商用、相同方式共享）。
  - `tools/ai/gen_tank_gun_art.py --mw <解压的 jar>` 可以重新生成。
  - CBC 本体的贴图没有拷，它是硬依赖，模型里直接按名引用即可（本版实际没用到）。
  - 炮闩 v5（用户 11-24 第二次："炮栓还是太大了"）：cbcms 的 14 px 炮闩连同楔块按比例缩小——垂直炮管方向缩到 10 px，沿炮管方向缩到 3/4，前端仍贴着炮管。UV 和贴图不变。CBC 开闩时把楔块固定滑出 13 px，所以开闩状态下楔块会离开闩体约 4 px，截图可见。容器第 13 轮验收 6/6。
  - 炮闩 v6（用户 11-24："炮栓需要改 改成现代的炮栓 但是cbc的风格依然还在"）：
    - 模型自建，贴图直接引用 CBC 自己的钢制滑楔闩、炮管贴图（不拷贝）；
    - 闩体（炮尾环）10 px 宽、12 px 深（楔块滑动方向）、12 px 长，前端贴着炮管；
    - 立楔 6 px 厚，两侧各露出 1 px，所以 CBC 把楔块滑出 13 px 后仍贴着闩体；
    - 闩体两侧各一根 2 px 驻退筒，尾面是 CBC 的闩面带膛口；
    - cbcms 的炮闩模型和贴图不再使用，已从拷贝目录删除。
    - 容器第 14 轮验收 6/6。
  - 炮闩 v7（用户 11-24："你拿个现实的去比较呢""方向还是错的"）：照 M256 / Rh-120 做：
    - 闩体：长方形炮尾环，11 px 宽、13 px 高（膛口以上 5 px、以下 8 px），10 px 长；
    - 楔块：立楔，开闩时**向下**落出 7 px；
    - 附件：环顶两根驻退筒，右侧开闩曲柄座。
    - 渲染：CBC 的速射闩渲染器只能把楔块水平滑或向上滑、固定 13 px，所以改用自己的 `TankGunBreechRenderer`（普通 BER，不注册 Flywheel 实例，组装成炮后也走它）。CBC 那根拉杆和转轴不再画；`CBCBlockPartials` 的反射注册已删。
    - 方块状态里两种槽轴都用同一个模型。
    - 贴图仍直接引用 CBC 钢件。
    - 容器第 16 轮 7/7。
  - 炮闩 v8（用户 11-24 给了 M256 实物照片和 GDLS 渲染图："还是丑的要死"）：照参考图重做：
    - 炮尾环：深色方块，约为炮管两倍宽（12 px），膛口在上半部；
    - 后上方：切一个 U 形装填口，两侧各留一个"角"；
    - 楔块：竖槽贯穿炮尾环，开闩时向下落出 8 px，露出药室口；
    - 侧面：一个小凸耳。
    - 删掉了驻退筒和曲柄。
    - 贴图改用 cbcms `steel_medium_breech` 里固定的纯色区域（深色钢、亮色顶面、带框药室口、条纹楔块），不再拉伸 CBC 带圆孔的闩侧贴图。
    - 容器第 17 轮 7/7。
  - 炮闩贴图 v9（用户 11-24："你这贴图丑的没边了"）：
    - v8 的问题：把 64×32 贴图里的一块拉伸到大小不同的面上，像素被抹成条纹。
    - 现在：每个面在 `textures/block/tank_gun/tank_gun_breech.png` 里有自己的格子，一个模型像素对一个纹素。
    - 内容：从 cbcms `steel_medium_breech` 的深色钢面、楔块条纹按 1:1 平铺截取，再按 CBC 的画法加 1 px 深描边、内圈亮斜边、顶面提亮；药室口画成带框膛孔。
    - 炮尾环几个拼块之间的接缝不画描边，只描整块的外轮廓，所以看上去是一整块锻件。
    - 容器第 19 轮 7/7。
  - 炮闩贴图 v10（用户 11-24："方向还是错的"，追问后答"贴图"）：钢面明暗条纹原先在沿炮管方向的面上横跨炮管（竖条），改成顺着炮管走，同 CBC 炮管。容器第 20 轮 7/7。
  - 炮闩贴图 v11（用户 11-24："贴图棱边颜色过深和炮管的纹理完全不一样"）：
    - 钢面改取炮管自己的贴图（cbcms `steel_medium_barrel` 侧条的第 2–5 行），明暗顺炮管走；
    - 描边改用炮管贴图自己的边色（59 灰），去掉加深线和内圈亮边；
    - 药室口的颜色也取自炮管；
    - 容器第 21 轮 7/7。
  - v12（用户 11-24 选了四项：炮管加锥度、炮尾环更像实物、深色哑光、贴图）：
    - 炮管：
      - 新增 `section=root` 根部段，10→8 px 每 4 px 收 0.5 px，碰撞箱按 10 px。这超出卡 3.1 原定的三种外形，属于新方块的状态值，只是追加；
      - 炮口段改为 8→7 px 渐细，再加 8 px 校正镜座圈；
      - 测试炮的排列：根部 → 抽烟器 → 护套 → 炮口。
    - 炮尾环（照 GDLS 渲染图）：
      - U 形装填口挖到膛口高度、深入炮尾环 2/3 长度，楔块正面就是装填口的前壁；
      - 楔块在药室口正后方的竖槽里，向下落；
      - 右侧一个 L 形凸耳，前下方一个驻退凸台。
    - 颜色：深色哑光。炮管纹理压低对比后压暗到约 0.42；棱边稍提亮（磨损感），不再画深色描边。
    - 新增截图 `tkg1-showcase.png`，角度仿 GDLS 渲染图。容器第 22 轮 7/7。
  - 尺寸：cbcms 中口径炮管 8 px，CBC 标准炮管 12 px（203 mm）。按比例 8 px ≈ 135 mm，比 203 小。用户若还嫌粗，可以把模型 x/z 等比缩到 6–7 px。
- 测试工具的漏洞：`check_model_textures.py` 查不出"面上直接写贴图路径、不用 `#键`"——那样游戏里是紫黑块（容器第 8 轮踩到）。生成脚本已改成只输出 `#键`。
- **与卡的偏差（请 Fable 审）**：
  1. 炮闩扳手无效（`onWrenched` / `onSneakWrenched` 返回 PASS）。CBC 的速射闩用扳手会换成滑楔闩，并发一个速射机构；本闩没有滑楔形态，会换成自己，每点一次刷一个机构（同 GRP-1 r1 第 8 条）。
  2. 楔块模型的登记：v7 起改用自己的渲染器，不再用反射放进 CBC 的私有表（原做法：类加载时建模型，客户端 setup 时反射放入 `CBCBlockPartials.BREECHBLOCK_BY_MATERIAL`）。
  3. 炮管外形的切换方式卡里没写：用潜行 + 空手。

### 6.2 第 4 段验收（容器第 9 轮，`[TKG1]` 日志；第 8 轮数值相同）
| 条 | 结果 | 数字 |
|---|---|---|
| 1 不放药包能打 | PASS | 出膛 20.000 格/刻；开火后炮件全空，附近掉落物 0 |
| 2 弹道平 | PASS | 200/400/800 格下坠 **0.13 / 0.51 / 2.12**，800 格时速度 18.4。CBC 钢速射闩 + 钢药室 + AP 实心弹 + 4 级大药筒（装药 8，出膛约 8.1）对照 200 格：**24.59**（带药筒散布，第 8 轮 20.20） |
| 3 不复制不炸膛 | PASS | 20 次 `bigCannonInsert`（每次传副本）：消耗 20、开火 20、炮件 5/5、掉落物 0 |
| 4 反例 | PASS | 坦克炮管与钢炮管相邻，两侧都不相连；坦克炮闩 + 钢炮管不组装；空膛开火 0 发，炮完好 |
| 5 老内容不变 | PASS | CBC 钢炮 + AP 实心弹 + 药筒照常开火 1 发 |
| 6 截图 | 部分 | `docs/ai/tasks/img/tkg1/` 下有 side、front、beside-cbc、breech-closed、breech-open、breech-open-top、hand。**flight 没拍到弹体**：客户端确认弹在 x≈23 后才截图，软件渲染慢一帧，画面里只有炮。留实机补 |
| 7 检查 | PASS | `check_model_textures.py tank_` ok；`workspace.py check` PASS |
| 回归测试 | PASS | `tools/ai/test_tkg1_round.py --mutate`：原文件通过；删掉三个字段、把三个字段改错，共 6 个变异全部失败 |

- 容器第 4 轮的教训：对照炮的大药筒落在普通钢炮管（不是药室）里时，CBC 按规则掷"炮管炸裂"，那一轮对照炮被炸掉。驱动已改为钢药室在前。坦克炮膛里没有发射药，不受影响。

### 6.3 第 7 段未知项的结论
- `MunitionProbe.readMounted`：现象确认。它只把 `piece.power() > 0` 的药件加进 `chargeSum`，弹丸分支只读重力和阻力，`added_charge_power` 不进；一体弹时 `chargeSum = 0`，退回 `manualFallback`。
- 存活时间：CBC 大炮弹在 800 格内没有上限问题。各发在 x≈1006 或 1113 处离开，原因为空——是飞出强制加载区（到 x 975）后卸载，没有发现寿命截断。
- 区块（Fable 审查第 3 条）：
  - 容器里弹能飞远，靠的是驱动 `setChunkForced` 把场地区块预先加载（卡 4.2 允许），这只是测试手段；同时 CBC 自己的 `projectilesCanChunkload` 也开着，没有关。
  - 生产上：不登记 `chunkload_weapons.json`，不依赖 CBC 的这个配置；跨未加载区块归 TKG-2（PL-032 9.3，09-03 / 10-24 出过秒级卡顿）。
  - 给 TKG-2：CBC 5.8.2 的 `CBCCfgMunitions` 默认 `projectilesCanChunkload = true`、`smokeCloudsCanChunkload = true`。开炮时 `fireShot` 末尾调 `RitchiesProjectileLib.queueForceLoad`。
- 20 格/刻时客户端跳不跳帧、命中会不会漏格：容器是软件渲染看不出来，实机待验。跨未加载区块归 TKG-2。

### 6.5 出速提高（用户 11-24 经整合会话转来："出速肯定是要比其他cbc火炮要快得多的"）
数据改成 `added_charge_power 32`，`durability_mass 2.0`（= 8 × 8 / 32，按卡原则动量与标准弹持平），重力、阻力不变。**第 3.3 段和第 4 段第 1 条写的是 20 格/刻，我不能改验收，请写卡人（Fable）把数字更新成 32。** 第 1 轮（第 10 轮，20 格/刻）的验收照旧有效；32 格/刻的结果见下面，驱动是 `tools/ai/tkg1/realgame/TankGunSpeedTest.java.txt`（`-Dtkg1.speed=true`，`mods/` 里另放 VS 2.3.0-beta.10 + KFF 4.11.0），容器第 s4 轮。

CBC 各炮最大安全装药下的出膛速度（格/刻）：
| 炮 | 装法 | 实测 | 按 CBC 数据计算 |
|---|---|---|---|
| 下界合金炮 + 下界合金螺式闩 | 8 个药包装在 8 节药室（耐压 8，已到上限）；CBC 不许大药筒和药包混装 | **15.41** | 16 |
| 钢速射闩 | 4 级大药筒（速射闩耐压 2） | 7.99 | 8 |
| 钢机炮，7 节（最长） | — | 没打出来（弹已放进炮闩缓冲区、射速设 15，仍不发，原因未查） | 3 + 1.5 × 4 = 9 |
| **坦克炮尾翼穿甲** | 一体弹 | **32.00** | 32，约为最快者的 2.08 倍 |

- 下坠：200/400/800 格依次 **0.05 / 0.20 / 0.81** 格。
- 破甲、高爆（TKG-5）建议 24 格/刻、重力 0.002，即最快 CBC 炮的 1.5 倍，800 格下坠约 1.1 格。
- 战役扣血按弹速、每格/刻 8 点、上限 160，32 格/刻仍是 160 点，和 20 格/刻一样。

**高速不穿模测试（32 格/刻，6/6 通过）**：
- 场景：靶放在 x = 150，正好落在弹相邻两刻的位置之间（约 131.5 和 163.5）。
- CBC 弹每刻按"上刻位置 → 本刻位置"整段做射线检测，所以没有跳格的问题。实测：
  - 1 格黑曜石墙：被击穿，那格变空气；
  - 下半砖（y 2..2.5）：被打掉。第一轮用的是上半砖，算"没打中"，是因为弹到那里时已经低了约 0.03 格，从半砖下面过去了——是测试几何错，不是穿模；
  - 玻璃板墙：被打掉；
  - 实体（铁傀儡，不用僵尸，因为僵尸白天自燃会混进受伤统计）：受到 CBC 炮弹伤害 50；
  - VS 船体（1 格厚橡木板墙，30 块）：船上少了 9 块。
- 弹击穿后速度只从 31.74 降到 31.68，会继续往前飞。损伤模型（硬方块不拆、留弹孔）归 TKG-3。

**与 TKG-2 的边界**：
- TKG-1 只保证**已加载区块内**按 CBC 原样逐刻整段射线检测。32 格/刻时每刻跨 2 个区块，800 格只要 25 刻。
- 弹进入未加载区块后，CBC 本身会停下或被卸载（容器里看到的是飞出强制加载区后卸载）。不穿山、等区块、客户端自绘弹影，都归 TKG-2。
- 本卡不登记 `chunkload_weapons.json`，也不依赖 CBC 的 `projectilesCanChunkload`。

### 6.6 第 4 段按 32 格/刻复跑（容器第 12 轮，6/6）
- 1 出膛 32.0，膛空、无掉落物；2 下坠 200/400/800 格 0.05 / 0.20 / 0.81，CBC 对照 200 格 22.44；3 消耗 20 = 出膛 20，炮件 5/5；4 不相连、空膛不发；5 CBC 钢炮照常 8.07。
- 第 11 轮的假失败：日志记了 34 次"入世界"，实际出膛只有 20 次，都在炮口 (3.5, 2.5, 0.5)。另外 14 次是同一批弹在 x ≈ 1700–5800 处重新进入世界：32 格/刻的弹飞出驱动强制加载的范围（到 x 975）后被卸载，CBC 自带的炮弹区块加载（`projectilesCanChunkload`，默认开）把它们所在的区块再拉起来，弹就接着飞，最远到 5800 格。驱动改成按 UUID 只计第一次，第 12 轮 6/6，重新进入 20 次。
- **给 TKG-2**：在 CBC 默认配置下，坦克炮弹会被 CBC 一路拖着加载区块飞到 5000 格以外，这正是 PL-032 9.3 担心的秒级卡顿来源。TKG-2 要么给本弹设一个射程 / 寿命上限，要么接管区块票，不能放任 CBC 的默认行为。

### 6.7 射程止血（整合会话 11-24 要求，TKG-2 之前的最小保险）
- 新增 `tankgun/TankRoundLimits`，`TankApfsdsProjectile.tick` 在服务端检查，满足下面任一条就静默移除这发弹（不爆炸、不留效果）：
  - 下一刻要飞经的路段上，有任何一点落在不是实体刻的区块里。这样 CBC 每刻排队强制加载的永远是已经加载着的区块，不会再加载新区块；
  - 离发射点满 1200 格；
  - 飞满 60 刻。
- 1200 格 / 60 刻目前写死为常量，可配置留给 TKG-2。CBC 没有按弹种关闭区块加载的接口，所以只能这样做。
- 容器第 15 轮 7/7：
  - 原 6 项全过；
  - 新增"止血"一项：同一发弹重新进入世界 0 次（第 11 轮是 14 次），最远飞到 962 格（停在已加载区域边上），RPL 区块管理器的排队数和已加载数全程都是 0。
- 炮闩在这一轮还有两处问题，留待下一版：
  - 开闩时楔块仍是横着伸出。CBC 渲染器只能让速射闩楔块水平滑或向上滑，固定 13 px，不能向下。改 `axis_along_first` 也不行，已撤回。
  - 尾面改成了实心钢面（上一版是大黑洞）。

### 6.8 暂停时的状态（11-24）
- 分支停在 `c49690c4`（美术 v12）。用户最后的意见是"更大了我说实话"：炮闩和根部段偏大。之后准备做的 v13（炮尾环缩到 10 px、去掉凸耳脚和凸台、根部段从 9 px 起收）没有提交，已撤回。
- 恢复时：
  1. 先按 6.5–6.7 的功能数值（32 格/刻、射程止血）复核；
  2. 美术从 v12 起步，先把整体比例缩小；
  3. 再接 TKG-2（跨未加载区块）。
- 容器环境不在仓库里，复现方法见 `tools/ai/tkg1/realgame/`（`build.sh.txt`、两个驱动）和 TK-017。

### 6.4 实机待验
- 第 4 段"游戏内检查项"全部；
- 美术由用户看截图；
- 5.8.3edited 上的签名：`APShotProjectile` 构造、`CBCBlockPartials` 私有表名、`QuickfiringBreechBlockEntityRenderer` / `QuickfiringBreechInstance`。

## 7 风险与未知
- 已知待后续卡处理（本卡只记录现象，不修）：
  - `firecontrol/MunitionProbe.readMounted` 只累加药包威力，弹丸分支不加 `added_charge_power` → 火控、瞄准镜、第三人称落点环对一体弹会算成初速 0 或回退默认值。执行者顺手确认现象写进第 6 段，修在 TKG-5。
  - `campaign/CampaignCbcHits` 对战役载具按弹速扣血（每格/刻 8 点，40–160），20 格/刻每发 160 点，比标准弹多；用户 11-24 已答"打 AI 坦克要有明显血量变化"，所以这是预期，本卡不改，细调在 TKG-3。
  - 装弹机按"弹头 + 药筒"两件走 → TKG-3。
- 未知：20 格/刻下客户端弹体显示是否跳帧、命中判定是否漏格、CBC 大炮弹的存活时间上限够不够 800 格。实测后写结论。**不要**把本弹加进 `chunkload_weapons.json`，也不要开 CBC 的炮弹强制加载（两者都出过秒级卡顿，见 PL-032 第 9.3 段），跨未加载区块归 TKG-2。

## 8 审查结论（审查者填）
Fable（session_01AcTM7QAkfek2GFq23a9QNi）11-24，审 `fe5ae3ed`，只审高风险段：**修后合**。数据改完、复测后不用再送审。
- 通过：
  - ① `TankApfsdsProjectile` 继承 `APShotProjectile` + INERT 处理器：现有 CBC 钩子（战役记功、炮塔判穿、命中效果）按父类生效，没有新增同步字段；
  - ② 扳手 PASS：同意（同 GRP-1 r1-8）。楔块反射进 `CBCBlockPartials` 私有表：同意，只在客户端，失败有日志、退回铸铁楔块，不影响业务路径；
  - ③ 第 4 段 1、3、4 条证据成立；
  - ④ `precise_motion` 标签 `replace=false`、只加本弹：同意。`TankGunMaterial` 只在注册 supplier 里首次触碰：对。
- 必须改：
  - 1 弹道数据按新卡 3.3 → 已改（`b064b156` / `7002e987`）；
  - 2 第 4 段 1、2 条按新卡重跑 → 已跑，第 10 轮 6/6，数字见 §6.2；
  - 3 §6.3 写明区块口径和 CBC 默认值 → 已写。
- 不挡合并，记入后续卡：
  - 炮管三种外形 → 本分支已做（`section`），美术定稿仍归 TKG-7；
  - MunitionProbe 的修复在 TKG-5；
  - 飞行截图留实机；
  - 5.8.3edited 的签名待 Grok 编译时核。

