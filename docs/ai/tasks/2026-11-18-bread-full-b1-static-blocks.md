# BREAD-B1 面包纯外形方块 225 个 + 旧档兼容底座

> 给执行者：总卡见 [BREAD-FULL](2026-11-18-bread-full-port.md)（复审 r2 可开工）。本卡是第一批；第 4 段验收不许删改。依据反编译（用户 11-18：不用作者旧源码）。

- 状态：草稿（待审卡）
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
- 总卡复审 r2 给 B1 的要求：M6 方块实体别名放在 `RegisterEvent`（`BLOCK_ENTITY_TYPES`，低优先级）而不是 `FMLCommonSetup`（那时已冻结，进档会 `revertToFrozen` 丢别名）；L3 csv 按键行改为按场景合并；L4 csv 里 3 个被删菜单、46 个空标签标 `dropped`；L5 玩家能力旧键只在新键是默认值时并入。
- 原 jar 不得运行（不可信），所以“装原版面包建的旧档”只能合成（§3.5）。

## 3 设计
### 3.1 方块：数据驱动，一类 + 一张生成表
- 顶层类 `com.yourname.radaraddon.bread.block.BreadStaticBlock extends Block`：构造参数为 `BlockBehaviour.Properties` 与 `BreadStaticShape`；`FACING`（水平）；`getStateForPlacement/rotate/mirror` 与面包相同；`getShape`/`getCollisionShape` 取按朝向预算的 `VoxelShape`（无外形数据时为整方块）；`getVisualShape` 按面包原样（空或同碰撞）。
- 顶层类 `BreadStaticShape`：4 个朝向各一组盒子（`double[6][]`），构造时一次性算成 `VoxelShape`。
- 生成的注册表 `bread/init/BreadStaticBlocks.java`（**生成文件，勿手改**，文件头注明生成器与反编译来源）：每个方块一行 `reg("id", props(...), shape(...))`；方块物品 `new BlockItem(block, new Item.Properties())`（与面包一致，生成器核对面包 Items 类）。
- 生成器 `tools/ai/bread_port/gen_static_blocks.py <反编译目录> <tsrg>`：读 B1 名单，逐个解析反编译类，SRG 名按 tsrg 译成官方名；只接受白名单里的属性方法（`sound`、`strength`、`noOcclusion`、`isRedstoneConductor`、`lightLevel`、`noCollission`、`friction`、`speedFactor`、`jumpFactor`、`instabreak`、`dynamicShape`、`requiresCorrectToolForDrops`、`emissiveRendering`、`hasPostProcess`）和白名单里的覆写方法；遇到别的写法**直接失败并列出**，不悄悄跳过。输出确定（同输入同输出）。
- 注册接到 `RadarAddonMod` 的现有 bread 注册流程（`bread/init` 的 `REGISTRY`），不新开 DeferredRegister 种类。

### 3.2 资源
- `tools/ai/bread_assets.py <jar 解压目录> <id 名单>`：对每个 id 抽 `blockstates`、`models/block`、`models/item`、模型引用到的贴图、`loot_tables/blocks`、语言条目（en_us、zh_cn），把 JSON 里 `mianbaos_modernwarfare:` 改成 `radaraddon:`，写进 `src/main/resources`；同时写 `docs/ai/evidence/bread-full/assets-manifest.csv`（目标文件、来源路径、SHA256）。
- 仓库里已有同名文件（总卡盘点：未移植 ID 已有 422 个物品模型）：内容相同则跳过；不同则**保留仓库版本**，列入 `assets-conflicts.csv` 交审查看；贴图同理。
- 语言：只加 `block.radaraddon.<id>` / `item.radaraddon.<id>`，已有键不覆盖。
- 自检：`bread_assets.py --check` 重新生成到临时目录与仓库对比，差异数 0。

### 3.3 创造页
225 个 id 进 `test_ctab1.py` 的物品清单（模型文件即有）；规则不够时只加关键词/小类，不改判定顺序；OTHER 白名单仍为空。

### 3.4 旧档兼容底座
- 药水效果：`MianbaoMissingMappings` 加 `MOB_EFFECTS` 同 path 重映射（11 个已移植）。
- 方块实体别名（总卡 H4 + 复审 M6）：在 `RegisterEvent`（key = `BLOCK_ENTITY_TYPES`，`EventPriority.LOWEST`，确保本模组方块实体已注册）里把 `ForgeRegistries.BLOCK_ENTITY_TYPES` 强转 `ForgeRegistry`，对已移植的 37 个面包方块实体逐个 `addAlias(mianbaos_modernwarfare:<p>, radaraddon:<p>)`；名单由盘点 csv 生成成一个常量数组（同样标“生成，勿手改”）。若容器实测不生效，退路：`BlockEntity.loadStatic` HEAD 的 Mixin 只改 `id` 命名空间（双名、`remap=false`、`require=0`）。
- 玩家变量（总卡 H3 + 复审 L5）：保持 `radaraddon:player_variables`；另挂只读提供者 `mianbaos_modernwarfare:player_variables`，反序列化时**仅当新能力仍是默认值**才把旧数据并入，序列化返回空标签（不写旧键）。
- `radio` 别名（总卡 M1）：`aliasPath` 里 `radio → company_hall` 删除（同 path 已是装饰电台，用户 11-18 认可），保留注释说明。
- csv（复审 L3、L4）：按键行合并为“手持装备动作（X）/弹药类型（Y）/倍率（V，不绑）/RPG 装填（R，不绑或并入）”；3 个被删菜单、46 个空标签标 `dropped`。

### 3.5 合成旧档（不运行原 jar）
`tools/ai/bread_port/make_legacy_save.py <世界目录>`：用容器测试模组在 `radaraddon` 命名空间下建好的世界（放 225 个方块各一、几个已移植面包方块实体并写入可识别的 NBT、玩家带面包药水效果与非默认玩家变量），把 `level.dat` 的 Forge 注册表快照、区块调色板、方块实体 `id`、玩家能力键、效果里的 `radaraddon:<面包 path>` 改写为 `mianbaos_modernwarfare:<path>`，得到“看起来由原版面包建的旧档”。纯 Python（自写 NBT/Anvil 读写，只处理用到的标签），不依赖第三方包。

### 3.6 明确不做
71 个有交互的方块（B2）；实体、菜单、按键、声音、粒子（B2–B4）；改任何已有 ID。

## 4 验收（不许删改）
离线：
1. 生成器确定性：连跑两次 `gen_static_blocks.py`，输出逐字节相同；把反编译样本里一个属性方法改成未知名（测试夹具），生成器失败并点名。
2. 生成器与源码独立核对：另写一个只用正则读反编译源码的核对脚本，抽 225 个里每个的强度、声音、外形盒，与生成表逐项比对，差异 0。
3. `bread_assets.py --check` 差异 0；`assets-conflicts.csv` 列出所有与仓库现有文件不同的项（可为空）。
4. `test_ctab1.py` 全过（含 225 个新 id），OTHER 0。
容器真客户端（TK-017，替身 + 真 `BreadStaticBlock*` 与生成表、真资源）：
5. 225 个方块全部注册；日志里这些 id 的 “Unable to load model / Missing textures” 为 0。
6. 在平地上按 15×15 网格放出全部 225 个（朝北），截图；再对每个方块放东、西朝向，日志打印碰撞盒，与验收 2 的期望值逐个一致。
7. 合成旧档（§3.5）读入：225 个方块在原位置、朝向不变；面包药水效果仍在玩家身上；方块实体 NBT 字段读回一致；玩家变量非默认值保留；**同一客户端回标题再进一次**（复审 M6），以上仍成立。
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

## 7 风险与未知
- 反编译的 lambda / switch 写法若 Vineflower 版本不同会变，生成器只认本卡固定版本的输出。
- `ForgeRegistry.addAlias` 对按名查找（`BlockEntity.loadStatic` 走 `BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional`）是否生效要实测；不生效用 Mixin 退路。
- 合成旧档与真原版面包存档可能有差异（例如原版写过的额外 NBT 字段）；真旧档在用户整合包里复核。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
