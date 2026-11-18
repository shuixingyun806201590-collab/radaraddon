# BREAD-FULL 面包军火库 2.7.0 全量并入 radaraddon（总卡：盘点 + 方案 + 分批）

> 给执行者：这张卡是总卡，定盘点结论、兼容方案、移植规则和分批；每一批另开批次卡（先审卡再写代码）。第 4 段验收不许删改。

- 状态：草稿 r3（审卡 r1 意见 + 用户 11-18 对追问的答复，待复审）
- 来源：用户 11-18（整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 转述 + 本会话直接答复）：把面包军火库（mianbao's ModernWarfare 2.7.0，modId `mianbaos_modernwarfare`）所有东西并进本模组，在创造页按 CTAB-1 分类给出。
- 授权：用户 11-18 确认作者 45185 同意合并与分发，并向用户提供过源码；原 jar 在孤儿分支 `origin/vendor/mianbao-2.7.0`（只读，永不合并）。作者授权给用户（11-18 用户确认）；授权凭据由用户保存，仓库不存原文（审卡 r1 M4）。
- 第三方内容排除（M4）：jar 里不属于作者原创的部分不移植，除非另有许可——jarjar 的 `mixinextras-forge-0.5.0`（MIT 依赖库，不从面包 jar 带入，需要时本模组另行声明）；`takeaseat` 包（座椅，疑似参考同名模组）、`MianbaosModernwarfareModPlayerAnimationAPI`（MCreator 插件生成）、`gravity/Hxg*` 与 `Hxg*Mixin`（前缀非作者）三组逐个记来源，不在作者授权范围内的不移植。用户 11-18 定：`takeaseat`、`PlayerAnimationAPI` 都不搬，座椅、单兵武器动画用到时按本模组写法重写，不等作者回复；Hxg 重力系统不移植（§3.3c）。
- 执行：Claude Opus 5.5 / 高（session_01AcTM7SJaWMzLVzCG6nTwts）；允许替代：无
- 准入：能推送 GitHub；能跑离线脚本和 TK-017 容器真客户端；全模组编译由整合会话做。
- 审查：Claude Opus 5.5 / 高（审查子会话，审卡、审代码分开）
- 基线：`integrate-20261014@4eba64a88`（含 CTAB-1）｜分支名：`feat/bread-full`（总卡）；批次分支 `feat/bread-full-b<N>`
- 部署：本卡不部署；每批合整合线后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无面包移植专卡；CBC 炮弹不 pin/discard 见 TK-013，容器真游戏见 TK-017，弹药/挂架既有移植见 `bread/BREAD_PORT_README.txt`。
- 不许碰：已有 Registry ID、NBT、SavedData；`origin/vendor/mianbao-2.7.0` 分支（不合并、不改）；CTAB-1 的分类判定顺序（只许加规则/小类）。

## 1 目标与玩家可见结果
面包军火库 jar 里注册的方块、物品、实体、方块实体、声音、粒子、菜单、药水效果全部以 `radaraddon:<同名>` 存在；创造页（CTAB-1 档案夹）里按功能分类、小类能找到它们；装过原版面包军火库的旧存档读入后，物品、方块、实体、方块实体、声音、粒子、菜单、药水效果都映射到 radaraddon 同名项，不丢东西。

## 2 已证事实
### 2.1 盘点（`python -I tools/ai/bread_inventory.py <解压目录>`，结果在 `docs/ai/evidence/bread-full/inventory.csv` 与 `inventory-summary.md`）
jar 以注册类字节码为准（javap 取字符串常量），每个方块另有同名方块物品：

| 类型 | jar | 已移植（bread/init 同名） | 主模组已注册同名（同一注册表） | 别名 | 该注册表未注册、名字以别的身份出现 | 未移植 |
|---|---|---|---|---|---|---|
| 方块 | 596 | 87 | 89 | 1 | 6 | 413 |
| 物品 | 727 | 144 | 89 | 1 | 6 | 487 |
| 实体 | 133 | 57 | 0 | 0 | 1 | 75 |
| 方块实体 | 151 | 36 | 1 | 0 | 17 | 97 |
| 声音 | 64 | 43 | 1 | 0 | 0 | 20 |
| 粒子 | 99 | 84 | 0 | 0 | 0 | 15 |
| 菜单 | 17 | 3 | 0 | 0 | 0 | 14 |
| 药水效果 | 11 | 11 | 0 | 0 | 0 | 0 |

（审卡 r1 H1：脚本改为按注册表类型判断——先按文件内 `DeferredRegister` 变量定类型，再按全局变量名；`bread/init/*` 按文件定类型；只有一种注册表的文件里不带变量的 `register("x")` 辅助调用也归该类型。第 6 列的 ID 在该类型下并未注册，按“未移植”处理，例如方块实体 `antitankmine` 只是同名方块存在。原先误判的 12 个方块实体、实体 `ciws` 已纠正。字面量扫描排除 `ctab/CreativeSubTabRules.java`（L1）。`inventory.csv` 加 `batch` 列（M3）：B1 方块/物品各 296；B2 方块 123、物品 174、实体 76、方块实体 114；B3 菜单 14、按键 7；B4 声音 21、粒子 15、物品 23、标签 46。）

其他：按键 7、村民交易 16 组（涉及 16 种物品）、标签 46（含 `create`、`createbigcannons`、`c`、`forge`、`da` 命名空间）、战利品表 596、配方 0、MCreator 过程类 695。

- “97 个字面引用”核清（r2 按注册表重算）：主模组按同一注册表注册的方块/物品 89 个（多为装饰块，**不得再注册**）；方块/物品里未注册、只作为字符串出现的 6 个（`bomb`、`electroopticalpod`、`medium_bomb`、`mortar`、`nuke`、`radar`），移植前用 `/radar_ctab dump` 的真注册表再核。
- M1：`radaraddon:radio` 已是装饰块（`BreadDecoBlocks`），`MianbaoMissingMappings.resolve` 先找同 path，所以旧档 `radio → company_hall` 的别名**已失效**，旧档 `radio` 落到装饰块。ID 不动；用户 11-18 认可旧档 `radio` 落到装饰电台。B1 里把这条别名删掉或注明“只在无同名时生效”。
- L2：声音 `missile_explode` 本模组已有同名（`init/ModSounds.java:17`）但内容不同，保留本模组版本，不导入面包音频。
- `MianbaoMissingMappings`（`bread/MianbaoMissingMappings.java:24`）只重映射方块、物品、实体、方块实体、声音、粒子；同 path 优先，另有 `radio→company_hall`、`seatblock_2→seatblock`、烟幕发射器几条别名。**菜单、药水效果没覆盖。**
- 已有移植范围：弹药与航空挂架（`bread/BREAD_PORT_README.txt`）；移植脚本 `D:\5\_ia_tmp\port_bread_racks.py` 不在仓库。
- 按键占用（审卡 r1 H6，`client/KeyBindings.java`）：本模组 X 被 `HUD_FIRE`（:159）和 `MANPADS_AIM`（:166）占用，Y 被 `HUD_RADAR_RANGE`（:52），V 被 `HUD_EW`（:174），R 被 `TEL_HOIST_UP`（:286）。面包 7 个键里 4 个默认 X，另有 V、Y、R 各一。

### 2.3 jar 里注册表以外的内容（审卡 r1 H2、H3、H4）
- Mixin 15 个（`mianbaos_modernwarfare.mixins.json`）：服务端 `HxgEntityMixin`（Entity，16 处注入）、`HxgLivingEntityMixin`（LivingEntity，10 处）；客户端 `PlayerAnimationMixin`（PlayerModel）、`PlayerAnimationRendererMixin`（PlayerRenderer）、`ItemInHandLayerMixin`、`ItemInHandRendererMixin`、`LivingEntityRendererMixin`、`EntityRenderDispatcherMixin`、`LevelRendererMixin`、`CameraAccessor`、`HxgCameraMixin`（Camera）、`HxgGameRendererMixin`（GameRenderer）、`HxgEntityRenderMixin`（EntityRenderDispatcher）、`HxgLocalPlayerMixin`（LocalPlayer）、`HxgOverlayMixin`（ScreenEffectRenderer）。本模组同目标的 Mixin：`MixinCameraAircDry`、`MixinCameraLandingPodBody`、`MixinCameraWingmanEo`、`MixinEntityRenderDispatcherSeekerHide`、`MixinEntityRendererAircLight`、`MixinGameRendererThermal`、`MixinLocalPlayerContraptionLadder`、`MixinLocalPlayerLandingPodSneak`。
- AT 3 条：`ArmorItem.ARMOR_MODIFIER_UUID_PER_TYPE`、`PlayerRenderer.setupRotations`、`PlayerModel.slim`（均改 public）。jarjar：`mixinextras-forge-0.5.0`。
- 网络：面包通道 `PACKET_HANDLER`（本仓库已是 `radaraddon:bread_mw`，协议 "1"，`bread/MianbaosModernwarfareMod.java:63`）；jar 里消息类 26 个 + `HxgGravityNet` 自建的第二通道。
- `gravity/HxgGravity*`：实体自定义重力方向（贴墙走），没有面包物品引用它，只由 Mixin 与主类初始化接入。
- 9 个生物群系修改器：9 种无人机（wasp/hornet/raven/snitch/smasher/bomb/bunker/fireball 无人机、rocketer）在主世界自然刷出，权重 3。2 个命令：`mianbao` 根命令下的无人机生成、爆炸测试。
- 标签 46 个（B1 审卡 r1 H1 更正，原先“全为空”不对）：16 个为空（`minecraft:worldgen/biome/is_overworld`、`minecraft:damage_type/is_projectile`、`c:`/`forge:`/`da:` 物品标签、`minecraft` 的若干方块/物品标签、面包 `items/tag` 等），不移植；30 个有内容：方块标签 `minecraft:mineable/pickaxe` 170、`needs_iron_tool` 49、`plants` 113、`wool` 2、`logs`/`leaves`/`mineable/axe` 各 1、`createbigcannons:spark_effect_on_impact` 90、面包 `era` 58、`fencearmor` 40；实体标签 12 个（`projectile` 94、`no_effect_by_aps` 39 等）；物品标签 8 个（弹药类）。随所属方块/实体/物品分批移植，面包命名空间的改为 `radaraddon:`。
- 存档键（H3）：玩家能力在 jar 里是 `mianbaos_modernwarfare:player_variables`，本仓库现为 `radaraddon:player_variables`（`bread/network/MianbaosModernwarfareModVariables.java:97`）；地图/世界变量 SavedData 文件名 `mianbaos_modernwarfare_mapvars`、`mianbaos_modernwarfare_worldvars`，本仓库尚未移植。
- 注册表存档（H4，javap 核 Forge 47.2.0 `GameData`）：`BLOCK_ENTITY_TYPES`、`PARTICLE_TYPES`、`MENU_TYPES` 都是 `disableSaving()`，旧档不会为它们触发 `MissingMappingsEvent`。`ForgeRegistry.addAlias(ResourceLocation, ResourceLocation)` 是 public。

### 2.2 兼容路由（用户 11-18 定：没有模组依赖面包军火库）
- 只做移植，不声明 `mianbaos_modernwarfare` modId、不做注册别名、不做 Java 类替身。
- 保留并补全旧存档用的 MissingMappings：加药水效果（`MOB_EFFECTS`，会存档）；菜单、方块实体、粒子不存档，MissingMappings 对它们是空操作（H4）。
- 方块实体旧档数据（H4）：区块 NBT 里方块实体的 `id` 是 `mianbaos_modernwarfare:<path>`，按名字查找，查不到会丢数据。做法：注册完成后（`FMLCommonSetupEvent.enqueueWork`）把 `ForgeRegistries.BLOCK_ENTITY_TYPES` 强转 `ForgeRegistry`，对每个已移植的面包方块实体调 `addAlias(mianbaos_modernwarfare:<p>, radaraddon:<p>)`；B1 先给已移植的 37 个加，之后每批补。若容器实测别名对 `BlockEntity.loadStatic` 不生效，退路是一个只改 `id` 命名空间的 Mixin（`BlockEntity.loadStatic` HEAD，require=0）。
- 玩家能力（H3）：保持新键 `radaraddon:player_variables`，另挂一个只读旧键 `mianbaos_modernwarfare:player_variables` 的提供者：反序列化时把旧数据并入新能力，序列化返回空（不再写旧键）。SavedData 移植时沿用文件名 `mianbaos_modernwarfare_mapvars` / `_worldvars`。
- 将来如果真有模组依赖面包：按 ID 引用的配方/标签可在数据包里加别名或用 Forge 注册表别名（`IForgeRegistry` 的 alias / `MissingMappingsEvent` 只管存档，配方要靠数据包）；`ModList.isLoaded("mianbaos_modernwarfare")` 只能靠再声明一个 modId（代价是不能和原 jar 同装）；直接引用 `net.mcreator.myfirstmod.*` 类的不支持。届时另开卡。

## 3 设计
### 3.1 移植规则（每批都适用）
1. 来源：用户 11-18 定——**直接反编译 jar**（作者给的源码是旧版本）。反编译器用 Vineflower（固定版本，批次卡写明版本与 jar SHA256），反编译输出只放在仓库外的临时目录，入库的是整理后的移植代码。包名改到 `com.yourname.radaraddon.bread.*`，沿用现有 `bread/init/*` 注册类。
2. ID：`radaraddon:<面包原 path>`，一律同名；主模组已注册同名的不再注册（复用）。不改任何已有 ID、NBT 键、SavedData。
3. 类型：EventBus / Screen / tick / render / 网络字段用到的数据类型都用顶层类；MCreator 生成的内部类、匿名类按需拆出。
4. 性能：禁止每 tick 全图扫描；扫描只读已加载区块与已有方块实体；`FakeLevel` 先 `isLiveMinecraftLevel()`；世界渲染用自有 buffer。批次卡里列出该批过程类中的扫描/循环点并给出改法（`getEntitiesOfClass` 大范围、`for x,y,z` 方块循环、`ServerLevel.getAllEntities` 等）。
5. CBC / TAOV 自有炮弹、鱼雷不 pin / discard 改坐标；VS 物理走 `VsPhysics`。
6. 资源：声音、语言、模型、贴图、战利品表、标签用脚本从 jar 抽取并改命名空间（`tools/ai/bread_assets.py`，记录 jar SHA256 与每个文件来源路径到 `docs/ai/evidence/bread-full/assets-manifest.csv`），可重建；声音写进 `sounds.json` 由脚本合并，不手改。
7. 网络：面包自带的网络包并入现有通道前，先核主通道数量（AGENTS 约束），在批次卡写明通道和编号变化。
8. 创造页：每个新物品必须被 CTAB-1 分类/小类表分到功能类（`test_ctab1.py` 全覆盖，OTHER 白名单为空），需要时只加规则/小类，不改判定顺序。
9. 交易、按键、菜单按 §3.3 用户审过的清单执行。

### 3.2 分批（每批：批次卡 → 审卡 → 代码 → 审代码 → 合线）
| 批 | 内容 | 规模（未移植） | 风险 |
|---|---|---|---|
| B1 | 装甲板（陶瓷/复合/NERA/栅栏/玻璃/间隙/均质等 × 15 色）、沙袋、灯具、标志等纯方块；方块物品、模型、战利品表、语言；MissingMappings 加菜单和效果 | 约 400 方块 | 低（无逻辑） |
| B2 | 主动防护（APS）、烟幕发射器剩余、反坦克/防空/地面发射器方块与方块实体，以及它们的弹体实体 | 约 75 实体、约 60 方块实体 | 高（逻辑 + 性能审计） |
| B3 | 14 个菜单与界面、7 个按键（按 §3.3 清单）、指挥/炮手镜与激光测距等界面相关方块 | 14 菜单 | 中 |
| B4 | 剩余声音 20、粒子 15、标签、交易（按清单）、手雷/单兵物品剩余 | 零散 | 中（经济） |

### 3.3 需要用户过目的“保留 / 合并 / 删除”清单（建议值，用户定）
**菜单（17）**——用户 11-18 已逐条答复（整合会话转达）：删 `radargui`、`radioworkgui`；`targetpointergui` 并入现有目标指示器；其余 14 个保留。B3 不再另问。
| 菜单 | 现状 | 建议 |
|---|---|---|
| rackcontrolterminalgui_1new、earthpenetratorbombgui、portableantiairmissilelaunchermode | 已移植 | 保留 |
| chennelchangergui、cordinategui、cordinategui_2、terminalreceivergui | 未移植 | 保留（挂架终端体系要用） |
| antitankmissilelaunchermode、portableantitankrocketgui | 未移植 | 保留（B2 反坦克发射器） |
| mortarchange、firesurpportsmokegrenadeguirework | 未移植 | 保留（迫击炮/烟幕呼叫） |
| targetpointergui | 未移植 | 合并：面包目标指示器方块的交互改走本模组目标指示器的配置界面（本模组那边是网络包配置，没有 MenuType），面包这个菜单类型不再注册 |
| radioworkgui | 未移植 | 删除：`radaraddon:radio` 已是装饰电台（审卡 r1 M1），旧档 `radio` 同 path 落到装饰电台（用户 11-18 认可），装饰块没有界面；呼叫支援功能由本模组电台承担 |
| radargui | 未移植 | 删除：面包雷达方块改为装饰/保留外形，雷达功能用本模组雷达；旧档 `radar` 方块保持同名、去掉界面 |
| autocannongui、heavymachinegungui、autoreloadsystemgui | 未移植 | 先保留（B3）；之后评估并入 TURRET 装填（PL-023）的可能 |

**按键（7）**——用户 11-18 定（经整合会话再确认，覆盖之前“全部不绑定”的写法）：**合并 + 去冲突**。4 个默认 X 的键合并为一个“手持装备动作”键；弹药类型配置保留；切换放大倍率（V）、RPG 装填（R）默认不绑定或并入本模组已有装填键（B3 卡核实）。**审卡 r1 H6 与用户 11-18 答复**：本模组 X（`HUD_FIRE`、`MANPADS_AIM`）、Y（`HUD_RADAR_RANGE`）、V（`HUD_EW`）、R（`TEL_HOIST_UP`）都已占用。用户：“HUD 是要在机载雷达开启后才使用，地面装备用不了机载雷达”——**保留默认 X（手持装备动作）和 Y（弹药类型）**，按场合分开：合并后的“手持装备动作”键、弹药类型键只在手持面包装备时生效；`HUD_FIRE`、`HUD_RADAR_RANGE` 只在机载雷达开启时生效；`MANPADS_AIM` 按手持便携防空导弹判定。实现用各键自己的 `KeyConflictContext`（判定函数：手持物 / 机载雷达状态），使 Forge 不报冲突、按键只派给当前场合那一个。V、R 照旧默认不绑定或并入已有装填键。B3 验收：容器真客户端三种场景（机载 HUD 开、手持便携防空导弹、手持面包装备）各按 X、Y，只触发对应那一个。下表为原始数据：
| 键 | 默认 | 建议 |
|---|---|---|
| 激光指示器工作、目标指示器工作、坐标设置器远程设置、弹簧刀无人机空爆 | 都是 X | 合并为一个“手持装备动作”键（X），按手持物品分派 |
| 切换放大倍率 | V（与本模组冲突） | 保留，默认改为不绑定或换键 |
| 弹药类型配置 | Y | 保留 |
| RPG 装填 | R（与本模组冲突） | 合并到本模组已有装填键（若语义相同），否则默认不绑定 |

**村民交易（16 组，涉及手雷、烟雾弹、夜视仪、火焰喷射器、炮塔物品、CIWS、坐标设置器、电钻等）**：用户 11-18 定——**删除**，不移植 `MianbaosModernwarfareModTrades`。原因：本模组贸易桥要求“避免无限增发”（[边界约定](../BOUNDARIES.md)），村民无限换武器会绕开它；若用户要保留，改为只换装饰/低价值物品，并按经济规则另审（审查升 A/B 最高档）。

### 3.3b 删除项的旧存档兜底（用户 11-18 要求：不能崩档）
- 菜单 `radargui`、`radioworkgui`、`targetpointergui` 不注册：菜单注册表不存档（H4），旧档里没有它们的记录，世界数据也不引用菜单类型，删掉不会崩档，MissingMappings 无需处理。
- 药水效果全部同 path 重映射（11 个都已移植）。
- 交易不进存档：村民已生成的交易单里只有物品，物品都保留，无需处理。
- 验收 3 的旧存档读入日志不得有 missing registry 报错。

### 3.3c jar 里注册表以外的内容怎么处理（审卡 r1 H2、H5）
| 内容 | 建议 | 批 |
|---|---|---|
| `Hxg*` 重力系统（2 个服务端 + 5 个客户端 Mixin、`HxgGravityNet` 第二通道） | **不移植**：没有物品用它；服务端 `Entity`/`LivingEntity` 26 处注入与 VS 物理、本模组相机 Mixin 冲突风险高；来源待确认（M4） | — |
| 玩家动画（`PlayerAnimationMixin`、`PlayerAnimationRendererMixin`、`PlayPlayerAnimation` 消息、AT `setupRotations`/`slim`、`PlayerAnimationAPI`） | **不搬**（用户 11-18）；单兵武器需要动画时按本模组写法重写，与 CREW 乘员/伞兵姿势核冲突 | B3 |
| `ItemInHandLayer` / `ItemInHandRenderer` / `LivingEntityRenderer` / `EntityRenderDispatcher` / `LevelRenderer` Mixin | 逐个读反编译代码，按物品需要改写或删除；与 `MixinEntityRenderDispatcherSeekerHide`、`MixinEntityRendererAircLight` 核对同目标方法 | B2/B3 |
| `CameraAccessor` | 删除（只给 Hxg 用） | — |
| AT `ArmorItem.ARMOR_MODIFIER_UUID_PER_TYPE` | 需要时加进本模组 AT（护甲物品） | B4 |
| mixinextras | 不从面包 jar 带；改写后的 Mixin 用到再单独声明依赖 | — |
| 消息类 26 个 | 一律走面包的 `PACKET_HANDLER`（`radaraddon:bread_mw`），**不进主通道**（H5）；每批写明新增消息编号；`bread_mw` 协议版本每批加 1 | B2–B4 |
| 9 个生物群系修改器（无人机自然刷出） | **不移植**（用户 11-18）；刷怪蛋保留 | — |
| `mianbao` 命令（刷无人机、制造爆炸） | **不移植**（用户 11-18） | — |
| 空标签（16 个） | 不移植；有内容的 30 个随所属批次移植（B1 审卡 r1 H1） | B1–B4 |

### 3.4 明确不做
声明 `mianbaos_modernwarfare` modId、注册别名、Java 类替身；“面包来源”分类页；改 CTAB-1 判定顺序；合并 vendor 分支。

## 4 验收（总卡；批次卡另有细项）
1. 盘点可重跑：`python -I tools/ai/bread_inventory.py <解压目录>` 输出与 `inventory-summary.md` 一致；全部批次合线后再跑，方块/物品/实体/方块实体/声音/粒子/菜单/效果的“未移植”都为 0，或只剩 §3.3 用户批准删除的项（逐条列出）。
2. 无重复注册：真注册表转储（`/radar_ctab dump`）里每个 `radaraddon:<面包 path>` 只出现一次；22 个“只出现字面量”的 ID 在移植前逐个核过（批次卡列结论）。
3. 旧存档：用装了原版面包 2.7.0 的世界（放每类代表方块/实体/物品、有药水效果的玩家、带数据的面包方块实体、玩家变量非默认值）换成新 jar 读入 → 日志无 missing registry；物品、方块、实体都在；**方块实体内数据保留**（H4，读回后核对 NBT 字段）；玩家变量保留（H3）；回归：去掉方块实体别名后同一存档的方块实体数据丢失、去掉效果 remap 后报缺失。
4. 创造页：`test_ctab1.py` 用真注册表跑，全覆盖、OTHER 白名单为空。
5. 性能：每批列出的扫描点有改法；容器真客户端 spark（TK-017 方法）对比该批方块/实体放置前后，服务端线程无新增全图扫描热点。
6. 资源可重建：`tools/ai/bread_assets.py` 从 jar 重新生成的文件与仓库一致（脚本自检打印差异数 0）。

## 5 自检（每批交付时逐条勾）
- [ ] 已推送，提交号
- [ ] 编译：整合会话 `compileJava --offline`；容器只编改动类
- [ ] 盘点 / CTAB 测试 / 资源自检输出
- [ ] Registry ID / NBT / SavedData 未改；新增 ID 都是面包同名
- [ ] 网络通道数量与编号变化写明
- [ ] merge-tree 对整合线

## 6 结果（执行者填）

## 7 风险与未知
- 源码：已定为反编译（用户 11-18）。反编译代码可能有变量名丢失、MCreator 过程拆分不清，批次卡要列出人工整理过的类。
- 22 个“只出现字面量”的 ID（如 `radar`、`bomb`）可能与本模组将来功能撞名；移植时保持面包原名（旧档兼容），不另起名。
- 面包 695 个过程类里可能有全图扫描、每 tick 遍历实体；B2 需要逐个审，工作量大，可能再拆。
- 标签里有 `da:dd`、`c:tag` 这类意义不明的条目，B4 逐个确认是否保留。
- 交易删除、菜单清单、按键处理都已由用户确认（11-18）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

### 审卡 r1（审卡会话；对象 `feat/bread-full@7519ea73c`，2026-11-18）
**结论：修后可开工**。无阻断，6 高（含补充里升级的 H6）、4 中、2 低。总卡改 r2 后我复审一次；B1 批次卡等总卡 r2 通过再开。
核对：分支基线 `4eba64a88` = 整合线含 CTAB-1 ✓；jar SHA256 `1642fbd6…0deb4` 与 vendor 分支 `SHA256.txt` 一致 ✓。

**盘点数字（独立复核）**
- 我对 init 类用 javap 数 `RegistryObject` 字段，并和脚本取的 ID 字符串比对：
  - 方块 596/596、实体 133/133、方块实体 151/151、声音 64/64、粒子 99/99、菜单 17/17、效果 11/11，全部一致 ✓。
  - 物品：字段 727 = 131 个物品字符串 + 596 个方块物品 ✓（MCreator 给每个方块都注册了方块物品）。
- jar 侧总数可信。**分类有错**，见 H1。

**高**
- H1 "主模组已注册"按名字跨类型匹配，误判方块实体和实体。`repo_sets()` 把仓库里任意 `register("x")` 都算进 `all_reg`，不分注册表。
  - 方块实体 `main 13` 里，只有 `targetpointerblock` 真有同名 BE 注册。其余 12 个只是同名**方块**已在 `bread/init` 注册，BE 本身没注册：`antitankmine`、`gasmine`、`atgm_missilemixedlauncher(_2)`、`farrocketslaunchertail`、`littilebombblock`、`medicalkitsbenti(_1,_2)`、`mixedglidebomb_1..3`。
  - 实体 `ciws` 同理，主模组没有叫 `ciws` 的实体。
  - 方块/物品 `radio` 判成 main，是因为 `bread/init/...Sounds` 注册了**声音** `radio`。实际是 `BreadDecoBlocks` 的装饰块 `radio`（`:255`），见 M1。
  - 后果：按卡执行，"不得再注册"会让这 13 项永远不移植，验收 1 也会把它们算作已处理。
  - 修法：按注册表类型判定。解析 `DeferredRegister<类型>` 变量名加 `变量.register("x")`，或者直接用游戏内各注册表的转储（把 `/radar_ctab dump` 扩成按注册表输出）。重跑盘点，表 2.1 更新。
- H2 盘点漏了几大块非注册内容，§3 没有方案，§3.2 分批也没有归属：
  - 15 个 Mixin（`mianbaos_modernwarfare.mixins.json`）：通用 2 个，`HxgEntityMixin`、`HxgLivingEntityMixin` 作用于所有实体；客户端 13 个，包括相机、`GameRenderer`、`LevelRenderer`、`ItemInHandRenderer`、`LocalPlayer`、界面叠加层、玩家动画。原配置 `defaultRequire: 1`。会和本模组已有的相机/渲染 Mixin 冲突，必须逐个列出"保留/改写/删除"，并核对冲突。
  - `META-INF/accesstransformer.cfg` 3 条：`ArmorItem` 修饰符 UUID、`PlayerRenderer.setupRotations`、`PlayerModel.slim`。要并进本模组 AT，这会改共享的构建配置。
  - jar-in-jar 带 `mixinextras-forge-0.5.0`：需确认本模组是否需要、版本，以及是否与整合包已有的冲突。
  - `gravity/HxgGravityNet`：**第二个网络通道**，加上 `network/` 下 34 个消息类，都要写进 §3.1-7。
  - 9 个 Forge biome modifier：主世界**自然刷出** 9 种无人机或敌对实体。这是玩法变化，进 §3.3 交用户定。
  - 2 个命令：`DronespawncommandCommand`、`ExplosionblastcommandCommand`。权限等级和是否保留，进 §3.3。
  - `data/minecraft/tags/worldgen/biome/is_overworld.json` 覆盖原版标签（虽然 `replace:false`）；还有 `damage_type` 标签。
- H3 玩家能力和 SavedData 的旧存档兼容没写，碰的正是"NBT、SavedData 只增不改"这条不变量。
  - jar 里 `PlayerVariables` 能力的键是 `mianbaos_modernwarfare:player_variables`。仓库已移植的版本是 `radaraddon:player_variables`（`bread/network/MianbaosModernwarfareModVariables.java:97`），旧档玩家变量现在就读不回来。
  - `MapVariables` SavedData 的文件名是 `mianbaos_modernwarfare_mapvars`，里面有 `drone_spawn`、`explosion_block_change` 开关，仓库还没移植。
  - 修法：§3.1 写死——SavedData 沿用原文件名，旧档才能直接读到；能力键在加载时同时认旧键（读旧写新），或者干脆保持旧键。决定后进验收 3。
- H4 菜单和方块实体在旧存档里不靠 MissingMappings。
  - Forge 对 `MENU_TYPES`、`BLOCK_ENTITY_TYPES`、`PARTICLE_TYPES` 设了 `disableSaving`（1.16 起如此，1.20.1 的 `GameData` 请执行者核实）。这几类的映射根本不写进存档，`MissingMappingsEvent` 永远不会为它们触发。
  - 所以：给菜单加 remap 没有意义（菜单也不进存档）；验收 3 里"打开过的菜单"和"去掉菜单 remap 后报缺失"做不出来。
  - 更要紧的是方块实体：区块 NBT 里 BE 的 `id` 是字符串 `mianbaos_modernwarfare:x`，读档时查不到会被跳过，**BE 内的数据会丢**（方块被 remap 后只会新建一个空 BE）。
  - 修法：核实上述 Forge 行为。若属实，方块实体旧档兼容另写方案：区块加载时改写 BE 的 `id` 命名空间（例如 `ChunkDataEvent.Load`，或对 `BlockEntity.loadStatic` 加 Mixin，挂在 bread 包，require=0）。验收 3 加一条：挂架装弹数、库存等 BE 数据在旧档里保留。药水效果是存档注册表，加 remap 正确，保留。
- H5 网络通道写得含糊。§3.1-7 写的是"并入现有通道前先核主通道数量"，但仓库已有面包独立通道 `bread/MianbaosModernwarfareMod.java:63` `PACKET_HANDLER`。
  - 修法：写死"面包的包一律进 `PACKET_HANDLER`（或 HxgGravity 自己的通道），不进主通道 `RadarAddonNetwork`"；每批写明新增消息的编号和协议版本号变化。

**中**
- M1 `radio` 的说法与现状不符：`radaraddon:radio` 已作为装饰块注册，`MianbaoMissingMappings.resolve` 同 path 优先，所以旧档 `radio` 现在映射到装饰块，`radio→company_hall` 这条别名已经失效。§2.1 和 §3.3 删除 `radioworkgui` 的理由要改，并请用户确认旧档 `radio` 该落到哪里。
- M2 按键冲突清单不全。本模组已占的默认键：
  - X：`KeyBindings.java:159`、`:166`，其中一个是 `portableantiairmissilelauncherlockbutton`；
  - Y：`:52`；
  - V：`:174`、`CrewGunKeys.AIM_MODE`；
  - R：`:286`、`CrewGunKeys.AMMO`。
  - 面包的 4 个 X 键、Y 键都和本模组冲突，不只 V 和 R。§3.3 的按键表补上冲突对象。
- M3 分批边界还不可验证。B1 说"约 400 纯方块"，但未移植的方块里有多少带 BE 没有列。
  - 修法：盘点脚本给 csv 加 `batch` 列，规则写死（带 BE 或带过程类的进 B2/B3，其余进 B1）。每批验收就能写成"该批 csv 行全部变为 ported"。批次依赖：B1 先做 MissingMappings 修正和 H4 的 BE 改写，B2 依赖它。
- M4 许可边界没写全：
  - 授权凭据的存放位置（截图或聊天记录放哪里）没写；
  - 原 `mods.toml` 写的是 `license="Not specified"`；
  - 只能使用作者本人的内容：jar 里第三方的东西（mixinextras、可能来自其他模组的模型/贴图/声音）不在授权范围内，要按文件逐个确认来源，记进 `assets-manifest.csv` 的"来源/授权"列；
  - 反编译代码只用作移植参考，同时以作者源码为准；本模组发布物里不放原 jar，也不放反编译出的整份文件。
- M5 交易：建议删除，同意，理由成立。补两点给用户：
  - 16 组交易里若有村民**收购**本模组物品换绿宝石的，同样会绕过"避免无限增发"；
  - 9 个 biome modifier 刷出的敌对无人机若会掉落物品，也要按掉落量走经济审查。

**低**
- L1 "只出现字面量" 22 个里，很多是 CTAB-1 规则表 `CreativeSubTabRules` 里的字符串（`tnt`、`mortar`、`c4_item`、`magicalstick` 等），不代表有注册冲突。脚本扫描时排除 `ctab/` 和 lang，才能减少误报。
- L2 `missile_explode`：本模组 `init/ModSounds.java` 自己注册了同名声音，内容不同。旧档没有影响（声音不进存档），但 §2.1 应注明"同名不同内容，保留本模组版本"。

**补充（看了审查期间推送的 `a1a2b08b9`、`5e8cc9650`、`552c7b069`，即用户 11-18 的决定）**
- M2 升为**高**（H6）：按键决定的前提不成立。§3.3 写"X、Y 本模组未占用"，实际都被占用：
  - X：`KeyBindings.HUD_FIRE`（`client/KeyBindings.java:159`）、`MANPADS_AIM`（`:166`）；
  - Y：`HUD_RADAR_RANGE`（`:52`）。
  - 请整合会话带着这条事实再问用户一次。可选方案：
    1. 合并键也默认不绑定；
    2. 换一个空闲键；
    3. 保留 X，但给合并键和 HUD 键设不同的 Forge `IKeyConflictContext`（手持物品时 / 驾驶载具时），并实测不会两个同时触发。
- §3.3b 菜单 `mapping.ignore()`：如果 H4 属实（菜单注册表不存盘），旧档里根本没有这 3 个菜单的快照，这条验收做不出来，`ignore()` 也只是无害的空操作。§3.3b 请按核实结果改写，重点放到 H4 的方块实体数据上。
- 改为"直接反编译 jar"后，M4 的边界更要写清：反编译输出不入库（卡里已写 ✓），授权凭据存放位置、第三方资源排除这两点仍缺。
- 交易删除、菜单清单：已由用户定，没有新的冲突。

**复审只看**：H1–H6、M1、M3、M4 改卡后的文字，以及重跑后的盘点表。

### 复审 r2（审卡会话；对象 `feat/bread-full@036597721`，2026-11-18）
**结论：可开工**（总卡层面）。r1 的 H1–H6、M1、M3、M4、L1、L2 都已改到位。下面 1 中、3 低不用再复审总卡，执行者在 **B1 批次卡**里落实，我审 B1 卡时核对。
- 盘点：我在审查环境用同一 jar（SHA256 一致）重跑 `bread_inventory.py`，输出与仓库里的 `inventory-summary.md`、`inventory.csv` 逐字节一致 ✓。
  - 按注册表分类后：方块实体 main 1（`targetpointerblock`，主模组确有注册）；12 个误判 BE 和实体 `ciws` 归入"未注册"，按未移植处理；`radio` 方块/物品确实是装饰块 ✓。
  - `batch` 列：B1 方块/物品各 296，B2 方块 123 + BE 114 + 实体 76，B3 菜单 14 + 按键 7，B4 声音 20、粒子 15 ✓。
- H4 已核实 Forge 47.2.0 里 BE、粒子、菜单都是 `disableSaving` ✓；效果 remap 保留 ✓；方块实体旧档数据有方案和退路，并进了验收 3 ✓。
- H3：SavedData 沿用原文件名，玩家能力兼容读旧键 ✓。H5 走 `bread_mw` 并写清协议版本规则 ✓。H2 的 §3.3c 处理表完整 ✓。M4 许可边界写清 ✓。

**中（B1 批次卡落实）**
- M6 `addAlias` 的时机。卡写的是在 `FMLCommonSetupEvent.enqueueWork` 里调 `ForgeRegistry.addAlias`。
  - 那时注册表已冻结，`addAlias` 很可能直接抛 "too late"。即使不抛，进存档时 `GameData.revertToFrozen` 会回到冻结快照，冻结后加的别名第二次进世界就没了。
  - 修法：在 `RegisterEvent`（键为 `BLOCK_ENTITY_TYPES`，低优先级、本模组 BE 注册完之后）里加别名。
  - 容器验收：同一客户端**连续进两次**旧档（中间回标题界面），两次 BE 数据都在。
  - 若别名路线仍不行，就用卡里写的 `loadStatic` Mixin 退路。

**低**
- L3（审查期间 r3 `866928b53` 已同步 ✓；csv 的 `key` 行是否随之更新，在 B1 卡里核对）卡没同步用户在 r1 之后的答复（整合会话 11-18 已转执行会话）：
  - X/Y 保留，按场景生效（手持面包装备 / 机载雷达开 / 手持便携导弹），容器实测三个场景；
  - 生物群系修改器**不移植**；
  - 2 个命令**都不移植**（§3.3c 现在写的是"保留"）；
  - 旧档 `radio` 落到装饰电台。
  - §3.3、§3.3c、按键段和 csv 都要更新：`key` 行改为按场景合并，删掉"全部默认不绑定"的临时写法。
- L4 csv 里 3 个被删菜单（`radargui`、`radioworkgui`、`targetpointergui`）仍记在 B3，应标 `dropped`；46 个标签标的是 B4，但 §3.3c 说空标签不移植。两边对齐，否则验收 1 "未移植为 0 或只剩批准删除项"算不清。
- L5 玩家能力的旧键合并顺序要写死：只有新键没有数据（默认值）时才用旧键数据，避免两个都有时，旧数据覆盖已用当前移植版玩过的新数据。
