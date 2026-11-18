# BREAD-B1 面包纯外形方块 225 个 + 旧档兼容底座

> 给执行者：总卡见 [BREAD-FULL](2026-11-18-bread-full-port.md)（复审 r2 可开工）。本卡是第一批；第 4 段验收不许删改。依据反编译（用户 11-18：不用作者旧源码）。

- 状态：草稿 r2（按审卡 r1 的 H1、H2、M1、M2、L1 修改，待复审）
- 执行：Claude Opus 5.5 / 高（session_01AcTM7SJaWMzLVzCG6nTwts）；允许替代：无
- 准入：能推送；能跑离线脚本与 TK-017 容器真客户端；全模组编译由整合会话做。
- 审查：Claude Opus 5.5 / 高（审查子会话）
- 基线：`feat/bread-full@5dfe3d9b2`（= 整合线 `4eba64a88` + 总卡）｜分支名：`feat/bread-full-b1`
- 部署：本卡不部署；合整合线后由 Grok 4.6 部署
- 反编译来源：`origin/vendor/mianbao-2.7.0` 的 `mianbao-s-modernwarfare-2.7.0-forge-1.20.1.jar`（SHA256 以该分支 `SHA256.txt` 为准），Vineflower 1.10.1（Maven Central，SHA1 `4f48c5947b21f9ebc743e7c80215ee839d3dc668`），参数 `-dgs=1`，`-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8`。反编译输出只放仓库外临时目录。
- 相关技术卡：TK-017（容器真客户端）。
- 不许碰：已有 Registry ID / NBT / SavedData；CTAB-1 判定顺序；`origin/vendor/*`。

## 1 目标与玩家可见结果
225 个面包纯外形方块（15 色装甲板 11 种、栅栏装甲、NERA 部分、灯具、标志、旗帜、迷彩块、指挥/炮手镜外形、潜望镜外形、机枪架外形等）以 `radaraddon:<面包同名>` 注册，带方块物品、模型、贴图、战利品表、中英文名，在创造页档案夹里按功能分类可找到；装过原版面包的旧存档里这些方块原样出现。同时打好旧档兼容底座：药水效果重映射、已移植方块实体的命名空间别名、玩家变量旧键读取。

## 2 已证事实
- B1 名单来自总卡盘点 `batch=B1` 的 296 个方块，逐个按反编译类的方法分类（javap + Forge 47.2.0 的 SRG→官方名映射）：只有外形/朝向/放置/旋转方法（或另加只拼外形的 `makeShapes`）的 **225 个**留在 B1，名单 `docs/ai/evidence/bread-full/b1-blocks.csv`；有交互的 **71 个**（`use` 37、`onProjectileHit` 17、`neighborChanged` 20、`tick` 5 等，以及 7 个类名对不上的重型爆反）移到 B2，名单 `b1-moved-to-b2.csv`。
- 225 个都直接 `extends Block`，不是 `EntityBlock`，没有方块实体。典型类（`CeramicarmourblackBlock`、`CommandersScopeType1GreenBlock`）：`Properties.of().sound(...).strength(a,b)[.noOcclusion()][.isRedstoneConductor(false)]`，水平 `FACING`，`getStateForPlacement` 取玩家朝向反向，`rotate/mirror` 标准写法；带 `makeShapes` 的按 4 个朝向给 `Block.box(...)`，`getVisualShape` 返回空。
- 已有面包移植代码是一类一个文件手工清理（`bread/block/*`，89 个）。
- 覆写方法（审卡 r1 H2，javap + SRG 译名，225 个类合计）：`createBlockStateDefinition`/`rotate`/`getStateForPlacement`/`mirror` 各 222；`getVisualShape` 106；`getLightBlock` 68；`propagatesSkylightDown` 66；`getShape`+`makeShapes` 38；`canConnectRedstone`（Forge）14。没有 `createBlockStateDefinition` 的 3 个（`junglecamoblock`、`sandcamoblock`、`snowcamoblock`）没有朝向。
- 方块标签（审卡 r1 H1，按 B1 方块计）：`minecraft:mineable/pickaxe` 148、`minecraft:needs_iron_tool` 30（正好是设了 `requiresCorrectToolForDrops` 的 30 个，不移植标签就挖了不掉落）、`createbigcannons:spark_effect_on_impact` 90、面包 `era` 28、`fencearmor` 30。本仓库已有 `data/minecraft/tags/blocks/mineable/pickaxe.json`、`needs_iron_tool.json`。
- 总卡复审 r2 给 B1 的要求：M6 方块实体别名放在 `RegisterEvent`（`BLOCK_ENTITY_TYPES`，低优先级）而不是 `FMLCommonSetup`（那时已冻结，进档会 `revertToFrozen` 丢别名）；L3 csv 按键行改为按场景合并；L4 csv 里 3 个被删菜单、46 个空标签标 `dropped`；L5 玩家能力旧键只在新键是默认值时并入。
- 原 jar 不得运行（不可信），所以“装原版面包建的旧档”只能合成（§3.5）。

## 3 设计
### 3.1 方块：数据驱动，一类 + 一张生成表
- 顶层类 `com.yourname.radaraddon.bread.block.BreadStaticBlock extends Block`：构造参数为 `BlockBehaviour.Properties` 与 `BreadStaticSpec`（外形 + 下表各覆写的常量）；有朝向时 `FACING`（水平），无朝向（3 个迷彩块）不加属性；`getStateForPlacement/rotate/mirror` 与面包相同；`getShape`/`getCollisionShape` 取按朝向预算的 `VoxelShape`（无外形数据时为整方块）。
- 覆写白名单全表（审卡 r1 H2）——生成器只认这些，且返回值必须是常量，否则失败：

| 覆写 | 面包里的写法 | `BreadStaticSpec` 字段 |
|---|---|---|
| `createBlockStateDefinition` / `getStateForPlacement` / `rotate` / `mirror` | 水平 `FACING`，放置取玩家朝向反向 | `facing`（true / false） |
| `getShape`（+`makeShapes`） | 各朝向 `Block.box(...)` 并集 | `boxes[dir]` |
| `getVisualShape` | `Shapes.empty()` 或同 `getShape` | `visualEmpty` |
| `getLightBlock` | 常量整数 | `lightBlock`（-1 = 不覆写） |
| `propagatesSkylightDown` | 常量布尔 | `skylight`（null = 不覆写） |
| `canConnectRedstone` | 常量布尔 | `redstone`（null = 不覆写） |

- 顶层类 `BreadStaticSpec`：上表字段；4 个朝向各一组盒子（`double[6][]`），构造时一次性算成 `VoxelShape`。
- 生成的注册表 `bread/init/BreadStaticBlocks.java`（**生成文件，勿手改**，文件头注明生成器与反编译来源）：每个方块一行 `reg("id", props(...), shape(...))`；方块物品 `new BlockItem(block, new Item.Properties())`（与面包一致，生成器核对面包 Items 类）。
- 生成器 `tools/ai/bread_port/gen_static_blocks.py <反编译目录> <tsrg>`：读 B1 名单，逐个解析反编译类，SRG 名按 tsrg 译成官方名；只接受白名单里的属性方法（`sound`、`strength`、`noOcclusion`、`isRedstoneConductor`、`lightLevel`、`noCollission`、`friction`、`speedFactor`、`jumpFactor`、`instabreak`、`dynamicShape`、`requiresCorrectToolForDrops`、`emissiveRendering`、`hasPostProcess`）和白名单里的覆写方法；遇到别的写法**直接失败并列出**，不悄悄跳过。输出确定（同输入同输出）。
- 注册接到 `RadarAddonMod` 的现有 bread 注册流程（`bread/init` 的 `REGISTRY`），不新开 DeferredRegister 种类。

### 3.2 资源
- `tools/ai/bread_assets.py <jar 解压目录> <id 名单>`：对每个 id 抽 `blockstates`、`models/block`、`models/item`、模型引用到的贴图、`loot_tables/blocks`、语言条目（en_us、zh_cn），把 JSON 里资源位置的 `mianbaos_modernwarfare:` 前缀改成 `radaraddon:`（只换这个前缀，`render_type` 等其他字段原样保留，审卡 r1 L1），写进 `src/main/resources`；同时写 `docs/ai/evidence/bread-full/assets-manifest.csv`（目标文件、来源路径、SHA256）。
- 仓库里已有同名文件（总卡盘点：未移植 ID 已有 422 个物品模型）：内容相同则跳过；不同则**保留仓库版本**，列入 `assets-conflicts.csv` 交审查看；贴图同理。
- 语言：只加 `block.radaraddon.<id>` / `item.radaraddon.<id>`，已有键不覆盖。
- 自检：`bread_assets.py --check` 重新生成到临时目录与仓库对比，差异数 0。
- 标签（审卡 r1 H1）：把面包方块标签里属于 B1 方块的条目并入本模组同名标签——`data/minecraft/tags/blocks/mineable/pickaxe.json`、`needs_iron_tool.json`（已存在：`replace:false`，只追加，不删原有条目）、`data/createbigcannons/tags/blocks/spark_effect_on_impact.json`；面包自己的 `era`、`fencearmor` 改为 `data/radaraddon/tags/blocks/era.json`、`fencearmor.json`（B1 只放 B1 方块，其余批次补）。条目里的 `mianbaos_modernwarfare:` 改成 `radaraddon:`。空标签（16 个）不移植；实体、物品标签归 B2。

### 3.3 创造页
225 个 id 进 `test_ctab1.py` 的物品清单（模型文件即有）；规则不够时只加关键词/小类，不改判定顺序；OTHER 白名单仍为空。

### 3.4 旧档兼容底座
- 药水效果：`MianbaoMissingMappings` 加 `MOB_EFFECTS` 同 path 重映射（11 个已移植）。
- 方块实体别名（总卡 H4 + 复审 M6）：在 `RegisterEvent`（key = `BLOCK_ENTITY_TYPES`，`EventPriority.LOWEST`，确保本模组方块实体已注册）里把 `ForgeRegistries.BLOCK_ENTITY_TYPES` 强转 `ForgeRegistry`，对已移植的 37 个面包方块实体逐个 `addAlias(mianbaos_modernwarfare:<p>, radaraddon:<p>)`；名单由盘点 csv 生成成一个常量数组（同样标“生成，勿手改”）。若容器实测不生效，退路：`BlockEntity.loadStatic` HEAD 的 Mixin 只改 `id` 命名空间（双名、`remap=false`、`require=0`）。
- 玩家变量（总卡 H3 + 复审 L5）：保持 `radaraddon:player_variables`；另挂只读提供者 `mianbaos_modernwarfare:player_variables`，反序列化时**仅当新能力仍是默认值**才把旧数据并入，序列化返回空标签（不写旧键）。
- `radio` 别名（总卡 M1）：`aliasPath` 里 `radio → company_hall` 删除（同 path 已是装饰电台，用户 11-18 认可），保留注释说明。
- csv（复审 L3、L4）：按键行合并为“手持装备动作（X）/弹药类型（Y）/倍率（V，不绑）/RPG 装填（R，不绑或并入）”；3 个被删菜单、46 个空标签标 `dropped`。

### 3.5 合成旧档（不运行原 jar）
`tools/ai/bread_port/make_legacy_save.py <世界目录>`：用容器测试模组在 `radaraddon` 命名空间下建好的世界（放 225 个方块各一、几个已移植面包方块实体并写入可识别的 NBT、玩家带面包药水效果与非默认玩家变量、玩家背包和一个箱子里各放几种面包物品、地上丢一个面包物品），把以下位置的 `radaraddon:<面包 path>` 改写为 `mianbaos_modernwarfare:<path>`（审卡 r1 M2）：`level.dat` 的 Forge 注册表快照（方块、物品、效果）、区块调色板、方块实体 `id`、玩家背包/末影箱/箱子/掉落物实体里的物品 `id`、玩家能力键、药水效果的数字 `Id`（按快照里面包效果的编号重排）与 `forge:id` 字段。得到“看起来由原版面包建的旧档”。纯 Python（自写 NBT/Anvil 读写，只处理用到的标签），不依赖第三方包。

### 3.6 明确不做
71 个有交互的方块（B2）；实体、菜单、按键、声音、粒子（B2–B4）；改任何已有 ID。

## 4 验收（不许删改）
离线：
1. 生成器确定性：连跑两次 `gen_static_blocks.py`，输出逐字节相同；把反编译样本里一个属性方法改成未知名（测试夹具），生成器失败并点名。
2. 生成器与源码独立核对：另写一个只用正则读反编译源码的核对脚本，对 225 个逐个抽**全部属性方法与参数**、§3.1 白名单各覆写的返回值、外形盒、有无朝向，加上 jar 里 `blockstates` 的变体键集合（如 `facing=north`）和面包 Items 类里对应方块物品的写法，与生成表 / 生成的资源逐项比对，差异 0（审卡 r1 M1）。
3. `bread_assets.py --check` 差异 0；`assets-conflicts.csv` 列出所有与仓库现有文件不同的项（可为空）。
4. `test_ctab1.py` 全过（含 225 个新 id），OTHER 0。
容器真客户端（TK-017，替身 + 真 `BreadStaticBlock*` 与生成表、真资源）：
5. 225 个方块全部注册；日志里这些 id 的 “Unable to load model / Missing textures” 为 0。
6. 在平地上按 15×15 网格放出全部 225 个（朝北），截图；再对每个方块放东、西朝向，日志打印碰撞盒、`getLightBlock`、`propagatesSkylightDown`，与验收 2 的期望值逐个一致。
6b. 挖掘（审卡 r1 H1）：对 `needs_iron_tool` 的 30 个，铁镐挖得到方块物品，空手挖不到；`mineable/pickaxe` 的方块用镐挖比空手快（日志打印破坏耗时）。
7. 合成旧档（§3.5）读入：225 个方块在原位置、朝向不变；面包药水效果仍在玩家身上；方块实体 NBT 字段读回一致；玩家变量非默认值保留；玩家背包、箱子、地上掉落物里的面包物品都在、数量不变（审卡 r1 M2）；**同一客户端回标题再进一次**（复审 M6），以上仍成立。
8. 回归：去掉方块实体别名后，同一合成旧档的方块实体数据丢失（证明测试测得出）；去掉效果重映射后，效果丢失或日志报缺失。
游戏内检查项（交整合卡）：用户整合包里旧档读入、外观与原版面包一致。

## 5 自检
- [ ] 已推送，提交号
- [ ] 编译：容器编改动类（真 Forge 47.2.0）；整合会话全模组 `compileJava --offline`
- [ ] 验收 1–4 输出；5–8 日志与截图入 `docs/ai/evidence/bread-full/b1/`
- [ ] 新增 ID 都是面包同名；无已有 ID / NBT / SavedData 改动
- [ ] 网络：本批无新消息
- [ ] merge-tree 对整合线

## 6 结果（执行者填）
- 11-18 用户（经整合会话）：取消审查与大量测试，B1 做完即推送待合；B2+ 暂停。
- 偏差：jar 实有 4 种朝向（水平 213、六向 8 面旗等、附着面 1 `junglecamo`、无 3），`BreadStaticFacing` 照实现，生成器其余写法仍一律失败。
- 离线：`test_b1_offline.py` 13/13（确定性、夹具失败、独立核对 0 差异+6 变异全抓、资源 --check 0）；`test_ctab1.py` 65/65（补 weapon_station/symbol_/weaponboxlong）。冲突 40 个保留仓库旧版（`assets-conflicts.csv`）；`symbol_arasaka*`/`symbol_militech` 疑似第三方商标，已移植但在 manifest 标“待用户确认”。
- 容器真客户端（替身+真 B1 类，编译过 Forge 47.2.0）：验收 5–8 全过，见 `evidence/bread-full/b1/realgame-5-8.log`。全模组编译与实机待整合会话。

## 7 风险与未知
- 反编译的 lambda / switch 写法若 Vineflower 版本不同会变，生成器只认本卡固定版本的输出。
- `ForgeRegistry.addAlias` 对按名查找（`BlockEntity.loadStatic` 走 `BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional`）是否生效要实测；不生效用 Mixin 退路。
- 合成旧档与真原版面包存档可能有差异（例如原版写过的额外 NBT 字段）；真旧档在用户整合包里复核。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

### 审卡 r1（审卡会话；对象 `feat/bread-full-b1@bad13fe8b`，2026-11-18）
**结论：修后可开工**。无阻断，2 高、2 中、1 低。改卡 r2 后我复审一次，只看下列各条。
- 核对：基线 `5dfe3d9b2` 是 HEAD 祖先 ✓；本分支只加了卡和两份 csv ✓。总卡复审 r2 交给本卡的 M6、L3、L4、L5 都已写进 §3.4 ✓（L4 的"标签"部分要撤回，见 H1）。
- **名单独立复核**：我用 javap 逐个查了 225 个类（按类名匹配 id，225/225 匹配上）。全部直接 `extends net.minecraft.world.level.block.Block` ✓，没有一个和 BreadDecoBlocks 的 id 重名 ✓。属性方法只用到 `of / sound / strength / isRedstoneConductor / noOcclusion / requiresCorrectToolForDrops / noCollission`，都在白名单内 ✓。

**高**
- H1 漏了方块标签，而且总卡"标签全为空"的说法不对。jar 里有内容的标签，及其中属于 B1 的方块数：
  - `minecraft:mineable/pickaxe` 170 个（B1 148 个）；
  - `minecraft:needs_iron_tool` 49 个（B1 30 个）。这 30 个正好是设了 `requiresCorrectToolForDrops` 的方块，不移植这两个标签，玩家用铁镐挖它们**什么也不掉**；
  - `createbigcannons:spark_effect_on_impact` 90 个（B1 90 个）；
  - 面包自己的 `era` 58 个（B1 28 个）、`fencearmor` 40 个（B1 30 个）；
  - 另有 `entity_types/projectile` 94 个、`no_effect_by_aps` 39 个、`missile`、`rocket`、`items/bomb` 等，属于 B2 及以后。
  - 修法：
    - §3.2 加标签抽取：只取本批 id；并入本模组已有的 `data/minecraft/tags/blocks/mineable/pickaxe.json`（共享文件，`replace:false`，只追加）；`needs_iron_tool` 和 CBC 标签新建文件或追加；`era`、`fencearmor` 改成 `radaraddon:` 命名空间（B2 的 APS/爆反逻辑要用）。
    - 自检把标签也算进去。
    - 验收加一条：容器里用铁镐挖 `needs_iron_tool` 中的一个方块，会掉方块物品；空手挖不掉。
    - 总卡 §2.3、§3.3c 那句"原版/第三方命名空间标签全为空、不移植"要改，csv 里 46 个标签不能标 `dropped`。我总卡复审 r2 的 L4 关于标签那一半作废。
- H2 `BreadStaticBlock` 没覆盖到这 225 个类实际覆写的方法。javap 统计：
  - `getLightBlock` 68 个、`propagatesSkylightDown` 66 个：影响光照，漏了会让方块下面变黑或透光不对；
  - Forge 的 `canConnectRedstone` 14 个：影响红石线连接；
  - `getVisualShape` 106 个、`getShape` 38 个；
  - 另有 3 个类**没有** `createBlockStateDefinition`，即没有 `FACING`。照现在的写法统一加 `FACING`，这 3 个的方块状态就和旧档对不上（读档时会落到默认状态，问题不大，但属于非同名改动）。
  - 修法：
    - §3.1 写出"覆写方法白名单"全表（含以上 6 种和 `getStateForPlacement / rotate / mirror`），每种的取值方式写清，例如 `getLightBlock` 返回常量几、`propagatesSkylightDown` 返回 true/false；
    - `BreadStaticBlock` 用参数表达，并支持"无朝向"；
    - 生成器遇到返回值不是常量的就失败。

**中**
- M1 验收 2 的独立核对范围太窄，只比强度、声音、外形盒。应扩到：
  - 全部属性方法：`noOcclusion`、`isRedstoneConductor`、`requiresCorrectToolForDrops`、`noCollission`；
  - H2 那些覆写的返回值；
  - 方块状态属性集合，和 jar 里 `blockstates/<id>.json` 的变体键比对；
  - 方块物品存在。
  - 验收 6 打印碰撞盒时，同时打印 `getLightBlock` 和 `propagatesSkylightDown`。
- M2 合成旧档没改写物品：§3.5 只列了区块调色板、BE id、能力键、效果。玩家背包、箱子里的物品，以及掉落物实体的 `id` 也要从 `radaraddon:` 改成 `mianbaos_modernwarfare:`。
  - 验收 7 加"背包和箱子里各放几个 B1 方块物品，读回后还在"。
  - 效果注意 1.20.1 同时存数字 `Id` 和 `forge:id`，数字 id 依赖注册表快照，两处都要改写，否则测不出真实情况。

**低**
- L1 资源改命名空间时，只替换 `mianbaos_modernwarfare:` 前缀。模型 JSON 里的 `"render_type"`（jar 里 844 个 solid、113 个 cutout_mipped、6 个 cutout）和 `minecraft:` 引用要原样保留；`--check` 抽查几个 cutout 模型。

### 复审 r2（审卡会话；对象 `feat/bread-full-b1@762082f88`，2026-11-18）
**结论：可开工**。r1 的 H1、H2、M1、M2、L1 都已改到位：
- H1：B1 用到的方块标签数字和我 javap 统计的一致；并入方式 `replace:false`、只追加；`era`、`fencearmor` 改成 `radaraddon` 命名空间；新增验收 6b（挖掘掉落）。总卡和 csv 的标签已按内容区分：16 个空的标 dropped，30 个有内容的分到对应批次（B1+ 10、B2 20）✓。
- H2：覆写白名单全表和 `BreadStaticSpec` 字段一一对应；三个迷彩块无朝向；返回值不是常量时生成器失败 ✓。出现次数和我的统计一致（222/106/68/66/38/14）。
- M1：验收 2 扩到全部属性、覆写返回值、变体键和方块物品；验收 6 打印光照两项 ✓。
- M2：合成旧档会改写物品（背包、末影箱、箱子、掉落物）和效果的两种 id；验收 7 已加物品项 ✓。
- L1：只替换资源位置的前缀 ✓。

**执行时注意（不阻塞开工）**：验收 6 "东、西朝向"只对 222 个有朝向的方块；3 个迷彩块只放一次，日志注明"无朝向"即可。
