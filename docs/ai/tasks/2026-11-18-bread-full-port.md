# BREAD-FULL 面包军火库 2.7.0 全量并入 radaraddon（总卡：盘点 + 方案 + 分批）

> 给执行者：这张卡是总卡，定盘点结论、兼容方案、移植规则和分批；每一批另开批次卡（先审卡再写代码）。第 4 段验收不许删改。

- 状态：草稿（待审卡）
- 来源：用户 11-18（整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 转述 + 本会话直接答复）：把面包军火库（mianbao's ModernWarfare 2.7.0，modId `mianbaos_modernwarfare`）所有东西并进本模组，在创造页按 CTAB-1 分类给出。
- 授权：用户 11-18 确认作者 45185 同意合并与分发，并向用户提供过源码；原 jar 在孤儿分支 `origin/vendor/mianbao-2.7.0`（只读，永不合并）。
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

| 类型 | jar | 已移植（bread/init 同名） | 主模组已注册同名 | 别名 | 只出现字面量 | 未移植 |
|---|---|---|---|---|---|---|
| 方块 | 596 | 87 | 89 | 1 | 12 | 407 |
| 物品 | 727 | 144 | 89 | 1 | 22 | 471 |
| 实体 | 133 | 57 | 1 | 0 | 0 | 75 |
| 方块实体 | 151 | 36 | 13 | 0 | 6 | 96 |
| 声音 | 64 | 43 | 1 | 0 | 0 | 20 |
| 粒子 | 99 | 84 | 0 | 0 | 0 | 15 |
| 菜单 | 17 | 3 | 0 | 0 | 0 | 14 |
| 药水效果 | 11 | 11 | 0 | 0 | 0 | 0 |

其他：按键 7、村民交易 16 组（涉及 16 种物品）、标签 46（含 `create`、`createbigcannons`、`c`、`forge`、`da` 命名空间）、战利品表 596、配方 0、MCreator 过程类 695。

- “97 个字面引用”核清：主模组里用 `register("同名")` 或 `BreadDecoBlocks` 注册的 89 个（多为装饰块，已在主注册，**不得再注册**）；只作为字符串出现、未注册的 22 个物品 ID（如 `radar`、`bomb`、`nuke`、`mortar`、`tnt`、`fueltank`、`jumppad`），移植前逐个确认主模组没有同名注册（用 `/radar_ctab dump` 的真注册表核）。
- `MianbaoMissingMappings`（`bread/MianbaoMissingMappings.java:24`）只重映射方块、物品、实体、方块实体、声音、粒子；同 path 优先，另有 `radio→company_hall`、`seatblock_2→seatblock`、烟幕发射器几条别名。**菜单、药水效果没覆盖。**
- 已有移植范围：弹药与航空挂架（`bread/BREAD_PORT_README.txt`）；移植脚本 `D:\5\_ia_tmp\port_bread_racks.py` 不在仓库。
- 我们模组已占用默认键 V、R 各一个；面包 7 个键里 4 个默认都是 X。

### 2.2 兼容路由（用户 11-18 定：没有模组依赖面包军火库）
- 只做移植，不声明 `mianbaos_modernwarfare` modId、不做注册别名、不做 Java 类替身。
- 保留并补全旧存档用的 MissingMappings：加菜单（`MENU_TYPES`）、药水效果（`MOB_EFFECTS`）两种；新移植的类型自动走同 path 规则。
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
| radioworkgui | 未移植 | 删除：旧存档 `radio` 已别名到 `company_hall`，呼叫支援功能由本模组电台承担 |
| radargui | 未移植 | 删除：面包雷达方块改为装饰/保留外形，雷达功能用本模组雷达；旧档 `radar` 方块保持同名、去掉界面 |
| autocannongui、heavymachinegungui、autoreloadsystemgui | 未移植 | 先保留（B3）；之后评估并入 TURRET 装填（PL-023）的可能 |

**按键（7）**——用户 11-18 定（经整合会话再确认，覆盖之前“全部不绑定”的写法）：**合并 + 去冲突**。4 个默认 X 的键合并为一个“手持装备动作”键，默认仍是 X（本模组未占用 X）；弹药类型配置保留默认 Y（本模组未占用）；与本模组冲突的切换放大倍率（V）、RPG 装填（R）默认不绑定，RPG 装填若与本模组已有装填键语义相同则并入（B3 卡核实）。下表为原始数据：
| 键 | 默认 | 建议 |
|---|---|---|
| 激光指示器工作、目标指示器工作、坐标设置器远程设置、弹簧刀无人机空爆 | 都是 X | 合并为一个“手持装备动作”键（X），按手持物品分派 |
| 切换放大倍率 | V（与本模组冲突） | 保留，默认改为不绑定或换键 |
| 弹药类型配置 | Y | 保留 |
| RPG 装填 | R（与本模组冲突） | 合并到本模组已有装填键（若语义相同），否则默认不绑定 |

**村民交易（16 组，涉及手雷、烟雾弹、夜视仪、火焰喷射器、炮塔物品、CIWS、坐标设置器、电钻等）**：用户 11-18 定——**删除**，不移植 `MianbaosModernwarfareModTrades`。原因：本模组贸易桥要求“避免无限增发”（[边界约定](../BOUNDARIES.md)），村民无限换武器会绕开它；若用户要保留，改为只换装饰/低价值物品，并按经济规则另审（审查升 A/B 最高档）。

### 3.3b 删除项的旧存档兜底（用户 11-18 要求：不能崩档）
- 菜单 `radargui`、`radioworkgui`、`targetpointergui` 不注册：`MianbaoMissingMappings` 对 `MENU_TYPES` 里这 3 个 path 调 `mapping.ignore()`（菜单类型只在 Forge 注册表快照里，世界数据不引用）；其余菜单同 path 重映射。
- 药水效果全部同 path 重映射（11 个都已移植）。
- 交易不进存档：村民已生成的交易单里只有物品，物品都保留，无需处理。
- 验收 3 的旧存档里要包含这 3 个菜单的注册表快照（装原版面包建档即有），读入日志不得有 missing registry 报错。

### 3.4 明确不做
声明 `mianbaos_modernwarfare` modId、注册别名、Java 类替身；“面包来源”分类页；改 CTAB-1 判定顺序；合并 vendor 分支。

## 4 验收（总卡；批次卡另有细项）
1. 盘点可重跑：`python -I tools/ai/bread_inventory.py <解压目录>` 输出与 `inventory-summary.md` 一致；全部批次合线后再跑，方块/物品/实体/方块实体/声音/粒子/菜单/效果的“未移植”都为 0，或只剩 §3.3 用户批准删除的项（逐条列出）。
2. 无重复注册：真注册表转储（`/radar_ctab dump`）里每个 `radaraddon:<面包 path>` 只出现一次；22 个“只出现字面量”的 ID 在移植前逐个核过（批次卡列结论）。
3. 旧存档：用装了原版面包 2.7.0 的世界（放每类代表方块/实体/物品、有药水效果的玩家、打开过的菜单）换成新 jar 读入 → 日志无 missing registry；物品、方块、实体都在；回归测试：去掉菜单/效果的 remap 后同一存档报缺失。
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
