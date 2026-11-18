# CTAB-1 radaraddon 创造物品页内的子分类按钮

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（代码）。卡 r4 未经复审，用户 11-18 指示“不用等复审，直接开始写代码”；用户看图后要求按钮改成本模组 GUI 风格的文字收纳栏（§3.4 r5）
- 来源：用户 11-18（整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 转述）：物品页太乱，不想分很多页，在我们的页里按功能分子分类；BREAD-FULL 的前提工程。
- 执行：Claude Opus 5.5 / 高（session_01AcTM7SJaWMzLVzCG6nTwts）；允许替代：无
- 准入：能推送 GitHub；能跑 javac 离线测试；能按 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md) 在容器真客户端截图。全模组 `compileJava` 容器缺 `libs/` 编不过 → 由整合会话编译。
- 审查：Claude Opus 5.5 / 高（整合会话另开审查会话，审卡、审代码分开）
- 基线：`integrate-20261014@34369cf6`｜分支名：`feat/ctab1-subtabs`
- 部署：本卡不部署；合整合线后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无创造页/界面相关卡；容器真客户端用 TK-017。
- 不许碰：任何 Registry ID（含创造页 ID `radaraddon:radaraddon_tab` 等）、NBT、SavedData、网络通道；服务端代码；`RadarAddonCreativeTabs` 里各物品的现有排列顺序（"全部"必须和现在一模一样）。例外（用户 11-18 定）：撤掉 `bread_deco` / `fleet_missiles` / `heavy_bombs` 三个**创造页**注册，内容并入主页（§3.6）；它们里面的物品 ID 一个不改。

## 1 目标与玩家可见结果
全模组只剩一个 radaraddon 物品页（另外三页并入）。选中它时，物品栏左侧出现一组子分类图标按钮；点一个只显示该类物品，点"全部"恢复现状。切到别的页、搜索页时按钮消失；创造搜索照常搜到全部物品。服务端、存档不变，只装客户端也不会出问题（服务端 jar 不需要改动就能连）。

## 2 已证事实（文件:行号）
- 主页注册：`RadarAddonMod.java:2354` `RADAR_ADDON_TAB = CREATIVE_MODE_TABS.register("radaraddon_tab", RadarAddonCreativeTabs::all)`。
- 另有三个独立页：`RadarAddonMod.java:2357` `bread_deco`（`BreadDecoBlocks.tab`）、`fleet/FleetRegistry.java:67` `fleet_missiles`、`munitions/heavy/HeavyBombRegistry.java:43` `heavy_bombs`。
- 主页内容：`RadarAddonCreativeTabs.java:38` `fillAll` = sensors → ship → racks → ammo → `appendLeftovers`（`:258`，把所有未列出的 `radaraddon:*` 物品追加到末尾，`hidden()` `:270` 里的除外）。所以主页 ≈ 全部 radaraddon 物品（`assets/radaraddon/models/item` 有 1554 个物品模型）。
- 测试惯例：本仓库没有 JUnit；离线测试是 `tools/ai/test_*.py` 用 javac 编译**生产纯类**加 Java harness（例：`tools/ai/test_vehicle_cam.py`），支持 `--mutate`、`--old-*` 回归开关。
- `build.gradle` 基线无 JEI 依赖；用户 11-18 确认整合包装 JEI 15.3.0.4（§3.7）。
- 7 处 `BuildCreativeModeTabContentsEvent` 监听按页 key 往被撤的两页塞物品（审卡 r1 H1）：`ai/ground/core/GroundCoreRegistry.java:35`、`ai/ship/core/ShipCoreRegistry.java:34`、`beampd/BeamPdCreative.java:14`、`linecharge/LineChargeRegistry.java:29`、`antimissile/AmCreative.java:14` 引 `FleetRegistry.TAB`；`munitions/kg/KgBombCreative.java:14`、`bombsight/NordenSightRegistry.java:39` 引 `HeavyBombRegistry.TAB`。
- 仓库 Mixin 惯例：`mixins.radaraddon.json` `defaultRequire: 1`；客户端注入写双名、`remap = false, require = 0`（例：`MixinScreenShaderGui.java:20` `method = {"mouseClicked", "m_6375_"}`）。
- 已有客户端 Mixin 配置 `src/main/resources/mixins.radaraddon.json` 的 `"client"` 段（:173 起）。
- 原版 1.20.1 行为（实现时用 javap 核对官方名，见 §7）：`CreativeModeInventoryScreen.selectTab(CreativeModeTab)` 对普通页执行 `menu.items.clear(); menu.items.addAll(tab.getDisplayItems()); scrollTo(0)`；搜索页走 `refreshSearchResults()`，读的是搜索树，与 `menu.items` 的过滤无关；页内容重建（权限/特性开关变化）时走 `refreshCurrentTabContents(Collection<ItemStack>)`。

## 3 设计（定死）
### 3.1 类（都是顶层类）
| 类 | 包 | 端 | 职责 |
|---|---|---|---|
| `CreativeSubTab`（enum） | `com.yourname.radaraddon.ctab` | 双端可加载，只被客户端用 | 子分类：`ALL, SENSORS, MISSILES, LAUNCHERS, GUNS, VEHICLES, SHIPYARD, ARMOR, INFANTRY, DECOR, OTHER`；每项带语言键 `ctab.radaraddon.<小写名>`（r5 去掉图标） |
| `CreativeSubTabRules` | 同上 | 纯 Java，不引 MC 类 | `static CreativeSubTab classify(String path)`；唯一的分类表；`static final Set<String> OTHER_ALLOWED`（允许落进"其他"的 path 白名单） |
| `CreativeSubTabState` | `com.yourname.radaraddon.client.ctab` | 客户端 | 静态：当前子分类（默认 ALL）、"我们的页是否选中"、各类件数；`onSelectTab` / `onRefreshContents` / `select` / `reset()` |
| `CreativeSubTabDropdown` | 同上 | 客户端 | r5：`extends AbstractWidget`，一个可收起的文字列表（§3.4）；展开时自身高度变大，点击/让位/防掉落都跟着它的矩形 |
| `CreativeSubTabClientEvents` | 同上 | 客户端 `@EventBusSubscriber(value = Dist.CLIENT)` | `ScreenEvent.Init.Post` 加收纳栏；`MouseButtonPressed/Released.Pre` 吞掉落在收纳栏上的按键（见 §3.2-3）；`LoggingOut` 调 `reset()`；客户端命令 `/radar_ctab dump`（写注册表清单，供验收 1） |
| `MixinCreativeModeInventoryScreenSubTab` | `…mixin.client` | 客户端 Mixin | `selectTab` TAIL、`refreshCurrentTabContents` TAIL → 调 `CreativeSubTabState.onTabContents(...)`；`hasClickedOutside` RETURN → 坐标落在任一**可见**按钮矩形内则改返回 false（H2）。只做转发，不放逻辑；写法见 §3.8 |
| `CtabJeiPlugin` | `com.yourname.radaraddon.compat.jei` | 客户端，仅 JEI 加载 | §3.7；除 JEI 外没有任何类引用它 |

收纳栏矩形只有一份：`CreativeSubTabState.visibleButtonRects()`（每次现算，不可见时返回空表），`hasClickedOutside` 的 Mixin 和 JEI 让位共用。

### 3.2 数据流（全在客户端渲染线程）
1. 原版 `selectTab(tab)` 填好 `menu.items` → Mixin TAIL：记录 `ourTabSelected = (tab == RadarAddonMod.RADAR_ADDON_TAB.get())`；若是我们的页且子分类 ≠ ALL，按 `classify(物品 path)` 过滤 `menu.items`，`menu.scrollTo(0)`。
2. 点按钮：设子分类 → `menu.items.clear(); addAll(tab.getDisplayItems())` → 过滤 → `scrollTo(0)`。顺序沿用 `getDisplayItems()` 的原顺序。
3. 收纳栏 `visible` 在选页时立即同步（不等下一帧）；不可见时不吃点击。手持物品时（H2，容器实测后补强）：按下落在收纳栏上 → 记下这个键；左键交给收纳栏，右/中键直接吞掉；对应的松开一律吞掉并 `setDragging(false)`。只靠 `hasClickedOutside` 不够：实测左键松开、右键都会扔出物品。从格子开始的拖拽在收纳栏上松开不吞，走原版（物品放进起点格）。`hasClickedOutside` 的 Mixin 保留作兜底。
4. 搜索页、其他页：不过滤、按钮隐藏。子分类选择在本次登录内保留（关开背包仍记得），退出世界 `reset()` 回 ALL。
5. 非 radaraddon 命名空间的物品（主页里若有原版/他模组物品）只在"全部"里出现，不进任何子分类，也不算未归类（测试只管 `radaraddon:*`）。

### 3.3 分类规则（集中在 `CreativeSubTabRules`）
判定顺序（写死，先命中先用；这就是代码里的顺序）：
1. 显式表 `Map<String, CreativeSubTab>`（名字看不出功能的个别物品、规则判错的例外）
2. LAUNCHERS → 3. SHIPYARD → 4. ARMOR → 5. GUNS → 6. SENSORS → 7. INFANTRY → 8. VEHICLES → 9. MISSILES → 10. DECOR → 11. `OTHER`

理由：容器类词（rack/launcher/pod）先于弹药词（`medium_missile_rack` → LAUNCHERS）；装甲先于装饰（`neralightgreen` → ARMOR）；火炮先于电子（`cannonscope_1` → GUNS）；弹药词放后面，是因为它最容易被别的类名字里带到。

匹配方式（M5）：
- **长词按子串**匹配（≥5 字母，例：`armour`、`launcher`、`cannon`、`lightbelt`）。
- **短词按整词**匹配：path 按 `_` 和数字边界切成词，整词相等才算。短词清单：`kh, fab, cell, esm, ew, star, light, mine, ai, iff, aps, hud, sign`（复审 L7：删去未用的 `ur, rim, tv`；L5：由标记决定匹配方式，不看长度）。例：`fab_500` 命中 `fab`，`fabric_x` 不命中；`mine_rail` 命中 `mine`，`minecart_x` 不命中。

| 子分类 | 中文 | 关键词示例（实现时按真实 path 调） |
|---|---|---|
| LAUNCHERS | 发射挂架 | rack, launcher, vls, rocketpod, smokelauncher, pylon, cell(整词) |
| SHIPYARD | 船坞工业 | shipyard, recycle, company_hall, industry_gate, magazine, fueler, slide_rail |
| ARMOR | 装甲防护 | armour, armor, nera, aps(整词), sandbag, hatch, spaced |
| GUNS | 火炮炮塔 | cannon, barrel, breech, rcws, ciws, turret, scope, periscope, autoloader |
| SENSORS | 雷达电子 | radar, antenna, sonar, esm(整词), warning, ew(整词), electrooptical, targeting, designator, console, display, hud(整词), radio, ai(整词), brain, terminal, iff(整词) |
| INFANTRY | 步兵装备 | portable, grenade, medical, helmet, nightvision, grapple, soldier, spawn_egg, paraglider |
| VEHICLES | 载具动力 | rotor, steering, telegraph, hover, submersible, track, limb, crane, gantry, seat, cockpit, parachute, rappel, airship, engine |
| MISSILES | 导弹弹药 | missile, rocket, torpedo, bomb, jdam, kh(整词), agm, fab(整词), shell, ammo, round, warhead, mine(整词) |
| DECOR | 建筑装饰 | scorched, lightbelt, light(整词), sign(整词), star(整词), camo, deco, flag |
| OTHER | 其他 | 都不命中 |

`OTHER_ALLOWED` 初始应为空或很小，每条写一句原因。

### 3.4 界面规格（r5，用户 11-18 看图后改：“太丑，沿用本模组 GUI 风格，不要物品图标换成文字，不要这么多按钮改成收纳的栏位”）
- 一个收纳栏，右边缘在 `leftPos - 2`，顶在 `topPos + 4`。收起时只有一行（高 14）：当前分类名 + 件数 + ▾；点开向下展开 11 行（每行 12），选中后自动收起；点别处也收起（那次点击照常生效）。
- 宽度 = 最长“名称 + 件数”；放不下（左侧空间不够）时去掉件数、名称按宽度截断。最小界面 320×240 时 `leftPos = 62`，收纳栏宽 52，展开后底边 `56 + 148 = 204 < 240`，不越屏，所以不做退让布局（M2）。
- 外观：配色抄 `client/screen/RadarGuiTheme`（深绿底渐变 `C_BG→C_BG_LIGHT`、边框 `C_BORDER`、荧光绿 `C_ACCENT` 四角、文字 `C_TEXT`、件数 `C_MUTED`、选中行 `C_ROW_SEL` + 左侧 2 px 荧光条、悬停 `C_ROW_HOVER`、投影）。颜色是复制常量，不引用 `RadarGuiTheme` 类（那个类连着别的模块）。
- r7（用户 11-18：r6 动画“太简陋没创意”，要“黄色文件纸张半插在物品栏，点一下下方叠起的纸张铺开显示文字，鼠标移到哪张就抽出来多露一点，上面画点示意图”）——`CreativeSubTabPapers` 取代 r5/r6 的收纳栏：
  - 收起：当前分类那张纸从物品栏左缘伸出（红字 + 红勾），其余纸张以不同深度、±4° 歪斜压在下面，露出边。
  - 点一下：各张滑出、向下铺开（每张间隔 11），各露出手写标签；翻页声 `BOOK_PAGE_TURN`。
  - 悬停：那张抽出更多、摆正、浮到最上，露出铅笔示意图（雷达天线 / 导弹 / 发射架 / 火炮 / 直升机 / 吊机船体 / 盾 / 头盔 / 房子 / 问号 / 文件堆）和件数。
  - 选中：其余收回，选中的放到最上面；点空白处收起。
  - 纸张在 `ScreenEvent.BackgroundRendered`（物品栏面板之前）画，所以右半截被面板盖住，像真的插在下面；该事件没跑时控件自己补画。位置用按时间的指数平滑，后面的纸略慢一点，形成扇开的层次。点击按最终位置判定，不受动画影响。
  - 贴图：`textures/gui/ctab/paper.png`、`sketches.png`，由 `tools/ai/build_ctab_paper_assets.py` 生成（原创程序化，固定随机种子，可重建）。
  - r6 的扫描线 / 物品格扫描条已删除。
- r8（用户 11-18：r7“小了一点，没有文件那个感觉”）：改成牛皮纸档案夹 150×44，标签页在三个位置错开（像档案柜），标签页上手写分类名，正面表格打印“RA-编号 / 件数”（只打数字，不用语言键）；收起时一摞歪斜档案夹，当前分类在最上。
- r9（用户 11-18：颜色淡一点；不要“绝密”“件数”语言键；文件图“做成子页的子页，未来还要细分”）：
  - 第二层“小类”（section）：`CreativeSubTabRules.section(tab, path)` / `sections(tab)`，每个分类一组有序小类 + 兜底 `misc`（“其他”）；匹配写法与第一层相同。语言键 `ctab.radaraddon.<分类>.<小类>`、`ctab.radaraddon.section.misc`。以后细分只需在分类表里加 `section(...)` 和对应语言键，离线测试会检查覆盖、非空和语言键。
  - 初始小类（拟定，可改）：雷达电子 = 雷达 / 电子战 / 光电 / 火控 / 控制台 / AI 核心；导弹弹药 = 导弹 / 航弹 / 火箭弹 / 鱼雷水雷 / 炮弹 / 部件；发射挂架 = 挂架 / 发射器 / 垂发 / 火箭巢 / 烟幕；火炮炮塔 = 炮身 / 炮塔武器站 / 观瞄；载具动力 = 航空 / 履带机械肢 / 吊机 / 座椅 / 动力驾驶；船坞工业 = 船体 / 设施 / 后勤；装甲防护 = 装甲板 / 爆反 / 主动防护 / 工事 / 舱盖；步兵装备 = 单兵武器 / 医疗 / 随身装备 / 召唤；建筑装饰 = 灯具 / 标志 / 地表工事。
  - 界面：铺开后悬停一个档案夹，它的文件（每个小类一张）像索引卡一样从夹口依次升起，顶端一条写小类名和件数；指着的那张再抬高 3、红字；点文件 = 只看该小类，点档案夹 = 整个分类。收起后，若选了小类，最上面档案夹顶端露出那张文件。屏幕顶部空间不够时文件条自动压窄（最小 6，字缩到 0.75）。
  - 文件纸改为 100×42、更淡的配色，顶端留写名字的空白条，回形针挪到右上；档案夹也调浅。红章删除。
- 和 JEI：纸张在左，JEI 通过 §3.7 让开它当前露出部分的矩形（铺开时更大）。
- 语言：`ctab.radaraddon.*` 写进 `zh_cn.json`、`en_us.json`（新增键，不改旧键）。

### 3.5 明确不做
服务端逻辑改动；新增/改名创造页；改 `RadarAddonCreativeTabs` 里已有物品的相对顺序；EMI 插件；"面包来源"筛选（用户 11-18：不要）；记住跨重启的子分类选择。

### 3.6 三个独立页并入主页（用户 11-18：要）
- 现状：`fleet_missiles`、`heavy_bombs` 的物品都在 `radaraddon` 命名空间，已经被 `appendLeftovers` 收进主页；`bread_deco` 的物品被 `hidden()` 里的 `BreadDecoBlocks.isDeco(path)` 挡在主页外。
- 做法（H1）：先删掉 §2 列的 7 处监听里对 `FleetRegistry.TAB` / `HeavyBombRegistry.TAB` 的 `accept` 分支（这些物品都在 `radaraddon` 命名空间、不在 `hidden()`，已由 `appendLeftovers` 收进主页；**不许**改成指向主页，否则同一物品加两次）；方法里如再无其他内容，连同监听注册一起删。再删掉 `RadarAddonMod.java:2357` `BREAD_DECO_TAB`、`FleetRegistry.java:67` `TAB`（及 `TABS` 的 register）、`HeavyBombRegistry.java:43` `TAB`（及其 `TABS`）三处创造页注册；`hidden()` 去掉 `isDeco`，装饰块按原 `BreadDecoBlocks.TAB` 顺序在 `fillAll` 末尾显式追加（在 `appendLeftovers` 之前），归 DECOR 类。
- 物品 ID、方块 ID、语言键都不改；`itemGroup.radaraddon.bread_deco/fleet_missiles/heavy_bombs` 语言键留着不删。
- "全部"的顺序 = 现有顺序 + 末尾多出装饰块；其他已有物品相对顺序不变。
- 创造页属于原版 `CREATIVE_MODE_TAB` 注册表，不写进存档、不参与 Forge 注册表快照（实现时 TK-017 用旧档验证，见验收 14）。

### 3.7 JEI 让位（用户 11-18：整合包装的是 JEI）
- 新顶层类 `com.yourname.radaraddon.compat.jei.CtabJeiPlugin`（`@JeiPlugin`，`IModPlugin`）：`registerGuiHandlers` 里给 `CreativeModeInventoryScreen` 加 `IGuiContainerHandler#getGuiExtraAreas`，返回当前可见按钮的矩形（由 `CreativeSubTabState` 提供，按钮不可见时返回空表）。JEI 就会把书签/物品列表让开这块。
- 编译：`build.gradle` 加 `compileOnly fg.deobf(files('libs/jei-1.20.1-forge-15.3.0.4.jar'))`，和现有 libs 写法一致。jar 由用户 11-18 提供（整合包同版本，SHA256 `908a41f6…18829d17`），本机放 `D:/5/libs/`；`libs/` 被 `.gitignore` 忽略，不入库。已 javap 核对 API：`IGuiHandlerRegistration#addGuiContainerHandler(Class, IGuiContainerHandler)`、`IGuiContainerHandler#getGuiExtraAreas(T) → List<Rect2i>`。只 compileOnly、不打包；没装 JEI 时插件类不会被加载。
- 本类只引 JEI API、原版类和 `CreativeSubTabState.visibleButtonRects()`；不改 JEI 的任何行为。`getPluginUid` = `radaraddon:ctab`；`getGuiExtraAreas` 每次现算、不缓存。`mods.toml` 不改（不声明 JEI 依赖）。jar 名与 SHA 登记进 `AGENTS_DEV_ENV.md` 的 libs 清单。

### 3.8 Mixin 写法与降级（M1）
- 照仓库惯例：`method = {"官方名", "m_xxxxx_"}`、`remap = false`、`require = 0`；三处 SRG 名实现前用 TK-017 的 jar javap 核对，写进 §6。javap 同时确认 `selectTab` 只有一个 RETURN（TAIL 只注在最后一个 RETURN 前）。
- `selectTab` 注入没生效 → `ourTabSelected` 永远 false → 按钮不出现，功能整体关闭（安全降级）；`CreativeSubTabClientEvents` 在首次打开创造背包时若检测到注入未生效（Mixin 设置的标志位没被置上），打一条 WARN `[CTAB1] selectTab hook missing, sub-tabs disabled`。
- `refreshCurrentTabContents` 没生效 → 页内容重建（权限/特性开关变化）后显示未过滤列表，下次点按钮自愈；记入 §7。
- `hasClickedOutside` 没生效 → 退回原版行为（手持物品点按钮会扔出），打 WARN 一次。

## 4 验收（不许删改；要改先在卡上申请）
离线（`python tools/ai/test_ctab1.py`，javac 编译真 `CreativeSubTabRules`）：
1. 全覆盖（审卡 r1 M4 改）：以 TK-017 真客户端转储的注册表（全部 `radaraddon:*` 物品 path，存 `docs/ai/evidence/ctab1/registry-items.txt`）为准，对每个 path，`classify` 不返回 `ALL`；返回 `OTHER` 的必须在 `OTHER_ALLOWED` 里，否则 FAIL 并列出 path。同时读 `models/item/*.json`，两边求差集并打印（只报告，不判 FAIL）。→ `PASS ctab_full_coverage`。
2. 新物品兜底：一个造出来的新 path（如 `zz_new_widget`）→ `OTHER`，且第 1 条会因它不在白名单而 FAIL（harness 内演示）。
3. 抽样正确性：≥30 条手写断言，覆盖 10 个子分类各 ≥2 条，含冲突词（`medium_missile_rack`→LAUNCHERS、`nerawhite`→ARMOR、`cannonscope_1`→GUNS 等）；短词（`kh, fab, cell, esm, star, light, mine`）各至少 1 条反例（如 `fabric_x`、`minecart_x` 不进对应类）。
4. `--mutate`：至少 5 个变异（删一条规则、调换 LAUNCHERS/MISSILES 顺序、白名单放行全部等），全部被杀。
5. 回归 `--old`：把 `classify` 换成"全部返回 OTHER"（= 没有分类）→ 第 1 条 FAIL。
6. 输出各子分类数量表，写进 §6；`OTHER` 占比 ≤ 2%。

容器真客户端（TK-017，替身注册一批真实 path 的物品 + 真 `CreativeSubTab*` 与 Mixin）：
7. 打开创造背包选 radaraddon 页 → 截图：两列按钮可见、"全部"选中，物品与无本模组时同序。
8. 点"装甲防护" → 截图：只剩装甲类；日志打印 `[CTAB1] sub=ARMOR shown=N total=M`，N 等于离线数量表中替身物品的对应数。
9. 切到原版"建筑方块"页 → 按钮不可见（截图）；切回 → 仍是"装甲防护"（记忆有效）。
10. 搜索页输入替身里某装甲物品名 → 能搜到；输入某非装甲物品名 → 也能搜到（子分类不影响搜索）。
11. 手持物品时点子分类按钮 → 物品不被扔出（日志无掉落实体生成）。三种都测（审卡 r1 H2）：左键、右键（按下与松开都在按钮上）；从物品格开始拖拽分堆、松开在按钮上。
12. （审卡 r1 M2 申请改，待复审批准）最小界面 320×240（如 960×720 缩放 3）和 854×480 最大可用缩放下 → 按钮全部在屏内、不压页签行和物品栏（截图），日志打印按钮矩形与 `width/height/leftPos/topPos`。
13. 创造页列表里不再有 bread_deco / fleet_missiles / heavy_bombs 三页（截图）；"建筑装饰"类里有原装饰块，"导弹弹药"类里有舰队导弹与重型航弹（日志打印各类数量）；§2 那 7 处监听的物品在"全部"里各出现且只出现一次（日志逐个打印出现次数）。
14. 用基线 jar 建的旧档（背包与箱子里放三页里的物品各一件）换新 jar 读入 → 物品都在、日志无 missing registry / 创造页相关警告。
15. 装 JEI（与整合包同版本）→ 选 radaraddon 页，JEI 书签栏/物品列表不压按钮（截图）；切到别的页 JEI 恢复原布局。

游戏内检查项（交整合卡，用户整合包）：JEI 是否遮挡按钮；1554 件物品切类卡顿肉眼不可见；服务端不换 jar 也能进。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见 §6 末
- [ ] 编译通过：容器全模组编不过（缺 libs），由整合会话 `compileJava --offline`（未做）。新类已对真 Forge 47.2.0 + JEI 15.3.0.4 javac 通过；改动的 7 个注册文件与基线比没有新增编译错误
- [x] `test_ctab1.py`（r9 + 审查修复后实跑）：65/65 过；变异 10/10 杀；`--old` 下 `ctab_full_coverage`、`ctab_other_share` 都 FAIL（实跑 51 项失败、14 项过），脚本据此判 OLD FAILS（见 `evidence/ctab1/offline-test.txt`）
- [x] 无吞异常（反射失败打 WARN 后走手动刷新）；`CreativeSubTabState.reset()` 在退出世界时调用
- [x] 协议 / 存档键 / 物品方块 ID：未改；创造页注册减 3（§3.6）
- [x] `git merge-tree --write-tree origin/integrate-20261014 HEAD`：只有 `AGENTS_HANDOFF.md` 一处文字冲突（本卡登记行），`mixins.radaraddon.json` 自动合并
- [x] 截图入 `docs/ai/evidence/ctab1/`（13、14 不能在容器测，见 §6）；SRG 名见 §6

## 6 结果（执行者填）
### 6.1 离线（`python tools/ai/test_ctab1.py --mutate` / `--old`，输出存 `docs/ai/evidence/ctab1/offline-test.txt`）
- 物品清单：还没有真注册表转储，暂用 1530 个物品模型名（脚本输出会注明）。真转储：用户整合包里执行客户端命令 `/radar_ctab dump`，把游戏目录下的 `ctab1-registry-items.txt` 放到 `docs/ai/evidence/ctab1/registry-items.txt`，脚本会自动改用它并打印两边差集。
- RESULT pass=61 fail=0（全覆盖 1、新物品兜底 2、55 条手写断言含短词反例 3、装饰块全进 DECOR（M6）、件数/占比 6）。
- COUNTS：雷达电子 120、导弹弹药 192、发射挂架 370、火炮炮塔 110、载具动力 108、船坞工业 16、装甲防护 380、步兵装备 56、建筑装饰 178、其他 0（OTHER_ALLOWED 为空）。
- 变异 9/9 杀（含复审 M6 要求的“去掉 deco 分支”）；`--old`（不分类，全进其他）→ 49 条失败。

### 6.2 容器真客户端（运行已验·容器；Forge 47.2.0 + JEI 15.3.0.4；替身注册 1530 个真 path；日志 `realgame-log-excerpt.txt`，搭法 `tools/ai/ctab1/realgame/README.md`）
- 7：选中本页，收纳栏可见、默认“全部 1530”；展开截图 `ctab1_07b_expanded.png`；点物品区后自动收起。
- 8：选“装甲防护”→ `shown=380`，全部属于装甲类，各类件数与离线完全一致（`ctab1_08_armor.png`）。
- 9：切原版“建筑方块”页 → 收纳栏不可见、JEI 排除区 0；切回仍是“装甲防护”。
- 10：搜索页搜 `nerawhite`、`搜索雷达` 都能搜到（子分类不影响搜索）。
- 11（三种点击，都走 Forge 鼠标事件）：手持 5 颗钻石，左键点收纳栏、右键点收纳栏 → 手上仍 5 颗、掉落物 0；从快捷栏第 1 格拖到收纳栏松开 → 5 颗进第 1 格、掉落物 0。对照：同样点在收纳栏左边的空白处 → 掉出 1 个（证明测试能测出掉落）。
- 12（r9 档案夹 + 审查 r3 M7 修复后重跑）：960×720 缩放 3（界面 320×240，`leftPos=62`）、854×480 自动缩放（界面 427×240，`leftPos=116`）下铺开并悬停“雷达电子”（小类最多，7 张文件）：整列下移 30，控件范围 `y=2..240` / `1..240`，所有文件顶 ≥ 4（含抬高 3），档案夹底 ≤ 225，`ok=true`；点最上面一张文件 → `SENSORS/radar`。窄屏时文件起点左移（320 宽 docX=18，427 宽 30），保证露出写名字。截图 `ctab1_12_320x240_docs.png`、`ctab1_12_427x240_docs.png`；日志 `realgame-log-excerpt.txt` 的 `item12 ... M7` 行。
- 15：JEI 查询到的排除区 = 1 个，与收纳栏矩形完全一致；切到原版页后为 0。另跑一轮不装 JEI：模组正常，无 JEI 相关报错。
- SRG 名（javap 核对）：`selectTab` = `m_98560_`（只有 1 个 RETURN）、`refreshCurrentTabContents` = `m_257687_`、`hasClickedOutside` = `m_7467_`；`selectTab` 反射调用同样用 `m_98560_`。

- 复审 r2 落实：M6 加 `classify(path, deco)`，装饰判定排在显式表之后、关键词之前；客户端传 `BreadDecoBlocks.isDeco`，离线从 `BreadDecoBlocks.java` 的 `boot()` 抽 167 个 ID。L5 规则词全部带标记（`#` 整词 / `^` 前缀 / `$` 后缀 / 无标记子串），由标记决定、不看长度（类注释已写）。L6 加 `night_vision`。L7 短词 `ur`、`rim` 代码里本来没有，§3.3 清单删掉。

- r6 动画：容器里在动画中途截图：`ctab1_anim_unfold.png`（展开到一半，逐行打出）、`ctab1_anim_rescan.png`（扫描条扫到第 3 行，下方压暗）；动画加上后，验收 7–12、15 重跑全过（日志 `realgame-log-excerpt.txt`）。

- r7 纸张：容器截图 `ctab1_07_all.png`（收起的一摞）、`ctab1_anim_unfold.png`（铺开途中）、`ctab1_papers_hover.png`（指着“装甲防护”：抽出、摆正、盾牌示意图 + 380）、`ctab1_07b_expanded.png`（铺开）；验收 7–12、15 重跑全过（`realgame-log-excerpt.txt`）。320×240 时纸张最多伸出 58（`[4,53]-[62,89]`），不越屏。

- r9 容器：`ctab1_docs_hover.png`（悬停“导弹弹药”，7 张文件升起）、`ctab1_docs_picked.png`（点“航弹”后：shown=44 = 该小类件数，全部是航弹）、`ctab1_papers_hover.png`、`ctab1_07_all.png`；验收 7–12、15 重跑全过。离线 65/65、变异 10/10（新增“航弹规则排序丢失”变异）。小类件数见 `offline-test.txt` 的 SECTIONS 行。

### 6.2b 代码审查 r1/r2 修复
- M1：`--old` 改为替换 `classify(String, boolean)`，并要求 `ctab_full_coverage`、`ctab_other_share` 都 FAIL 才判通过；实跑两项都 FAIL（OTHER 1530/1530）。
- L1：`onInit`、`onClosing` 清 `swallowedButton`。
- L2：Mixin 的 `hasClickedOutside` 回调入口无条件调 `CreativeSubTabState.noteOutsideHook()`；`insideVisibleButton` 不再置位。
- L3：§5 数字改为实跑结果；merge-tree 项已勾。
- L4：扫描层已在 r7 删除，不适用。
- L5：`updateBounds` 上下各加 `ceil((伸出 + 16)·sin(最大歪斜)) + 3`，左侧加 2（阴影）。容器实测：收起时 22 个歪斜后的外角全部在控件范围内；手持金锭点最靠边的角 → 不掉落（`L5 ...` 日志行）。诊断方法 `CreativeSubTabPapers.tiltedCorners()` 只读。

- 审查 r3：M7 展开时 `columnShift()` 整列下移（先保证每份档案夹的文件至少 6 px 一条，有余量时给满 11 px，且最后一份不出屏幕底），文件条高度按 `tgtY - 5` 计算（2 px 边距 + 3 px 抬高）；控件范围上下夹在屏幕内；窄屏文件起点 `docX = clamp(伸出 - 44, 6, 26)`。L3 余项：`--old` 失败数改为实跑 51。

### 6.3 没做 / 待验
- 13、14（三页撤掉后的旧档读入、7 个监听物品只出现一次）：替身里没有真注册表，容器测不了 → 运行待验（整合包）。源码上已删掉 7 处监听，物品仍由 `appendLeftovers` 收进主页。
- 全模组编译：待整合会话 `compileJava --offline`（需 `libs/jei-1.20.1-forge-15.3.0.4.jar`）。
- 实机：收纳栏外观、JEI 书签栏让位、1530 件切类是否卡顿、服务端不换 jar 能否进。

## 7 风险与未知
- 降级行为见 §3.8。
- 替身包里 81 个 `radaraddon:custom/*` 模型报 FileNotFound（文件在 jar 里），格子显示紫黑块；与本卡无关，整合包里是否一样未验。
- 官方名核对：`selectTab`、`refreshCurrentTabContents`、`ItemPickerMenu.items/scrollTo`、`leftPos/topPos/imageHeight` 在 1.20.1 官方名下的签名，实现前用 TK-017 的官方名 jar javap 核对；`refreshCurrentTabContents` 若不存在，改为 Mixin 只挂 `selectTab` 并在 `containerTick` 检测 `menu.items` 被重建。
- 主页里约 1500 件，切类时每次 O(n) 过滤一次，只在点击时发生，不每帧。
- 别的模组 Mixin 同一方法（如 JEI 不改 `selectTab`；创造页美化类模组可能改）→ 实机检查项。
- 用户 11-18 答复：① 三个独立页并入主页 → §3.6；② 装的是 JEI → §3.7；③ 分类名单与中文名认可，不加"面包来源"筛选。
- JEI jar：用户 11-18 已给 `jei-1.20.1-forge-15.3.0.4.jar`；整合会话编译前确认 `D:/5/libs/` 里有同名文件。
- 别的模组若按 ID 引用 `radaraddon:bread_deco` 等创造页（极少见）会失效；目前未知有此依赖。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

### 审卡 r1（Claude Opus 5.5 / 高，审卡会话；对象 `feat/ctab1-subtabs@b338e099`，2026-11-18）
**结论：修后可开工**。无阻断；2 条高、5 条中、4 条低，均为卡面问题，由执行者改卡（r4），审查者复审一次后开工。
核对：基线 `34369cf6` 是 HEAD 祖先 ✓；分支只动本卡与交接 ✓；`merge-tree` 对 `origin/integrate-20261014@6a31b6f6` 无冲突；整合线自基线后在本卡涉及文件中只改了 `mixins.radaraddon.json` 一行（不影响本设计）。§2 行号逐条对过源码属实；`models/item` 实数 1554 ✓。

**高**
- H1 §3.6 漏了 7 个按页 key 往三页塞物品的事件监听：`GroundCoreRegistry.java:35`、`ShipCoreRegistry.java:34`、`BeamPdCreative.java:14`、`LineChargeRegistry.java:29`、`AmCreative.java:14` 引 `FleetRegistry.TAB`；`KgBombCreative.java:14`、`NordenSightRegistry.java:39` 引 `HeavyBombRegistry.TAB`。场景：照卡删 `TAB` → 编译失败；若执行者顺手把它们改指主页 → 与 `appendLeftovers` 重复加同一物品（Forge 事件与 displayItems 去重行为未核实，有崩溃/重复显示风险）。修法：§3.6 写死"删除这 7 处对三页的 `accept` 分支（物品都在 `radaraddon` 命名空间、不在 `hidden()`，已由 `appendLeftovers` 收进主页）"，并加验收子项：这些物品在"全部"里各出现且只出现一次。
- H2 手持物品点按钮会被扔出（验收 11 有，设计没写怎么做到）。原版 `CreativeModeInventoryScreen.hasClickedOutside` 对 GUI 外区域（按钮就在 GUI 左外侧）返回 true，`slotClicked(null,-999,…)` 在非物品栏页会 `player.drop(carried)`；按下时按钮虽先消费点击，但 `mouseReleased` 路径与拖拽分堆（quickCraft）结束仍走 `hasClickedOutside`。修法：§3.1 加一项 Mixin：`hasClickedOutside` RETURN 处若坐标落在任一**可见**子分类按钮矩形内则改为 false（矩形由 `CreativeSubTabState` 提供，与 JEI 让位共用一份）；验收 11 补"左/右键、按下与松开都在按钮上、从物品格拖拽分堆松开在按钮上"三种，日志均无掉落实体。

**中**
- M1 Mixin 降级没写。本仓库 `mixins.radaraddon.json` `defaultRequire: 1`，签名对不上会直接崩客户端；仓库惯例见 `MixinScreenShaderGui.java:20`（`method = {"官方名","m_xxx_"}, remap = false, require = 0`）。修法：卡里写死照此惯例，两处注入都 `require = 0`；SRG 名由 javap 核对写进 §6；`selectTab` 注入未生效时 `ourTabSelected` 永远 false → 按钮不出现 = 功能整体关闭（安全降级），并在 `ScreenEvent.Init.Post` 首次打开创造背包时打一条 WARN；`refreshCurrentTabContents` 未生效时只在页内容重建后显示未过滤列表，下次点按钮自愈，记入 §7。另加：javap 确认 `selectTab` 只有一个 RETURN（TAIL 只注入最后一个 RETURN 前）。
- M2 退让布局按卡上的条件永远不触发，验收 12 也测不出来。MC 的 GUI 缩放会自动压到界面宽 ≥320、高 ≥240，创造背包 `leftPos = (width-195)/2 ≥ 62`；两列只需 `leftPos ≥ 39`，所以 `leftPos < 44` 不可能成立。854×480 时缩放 4 会被压到 2（界面 427×240，`leftPos=116`）。修法：删除横排退让和"只画两个"的分支（死代码），改为断言最小界面下两列不越屏；验收 12 按 §4 规则在卡上申请改成"界面 320×240（如 960×720 缩放 3）和 854×480 最大缩放下，按钮全部在屏内、不压页签行/物品栏，日志打印按钮矩形与 `width/height/leftPos/topPos`"。不申请改就保留原文，但执行者须在 §6 说明为何退让分支从不触发。
- M3 卡内前后矛盾，执行者会照错的一段做：§3.4 末两条仍写"本卡不加 JEI/EMI 编译依赖…另开小卡"，与 §3.7 冲突；§2 "build.gradle 无 JEI…（§7 问题 2）"已过时；§3.1 类表缺 `CtabJeiPlugin` 和 H2 的 Mixin；§3.3 一边说"按表的顺序"（SENSORS→MISSILES→LAUNCHERS…）一边说"LAUNCHERS 在 MISSILES 之前判断"；状态行写 r2，提交是 r3；§5 截图写 7–12，漏了 13–15。修法：统一成一份，§3.3 给出明确的判定顺序列表。
- M4 覆盖率的数据源是 `models/item/*.json`，不等于实际注册的物品：有注册但模型是代码生成的物品会漏掉，残留/模板模型又会把 OTHER 撑大。修法：验收 1 的 harness 同时读一份 TK-017 跑出来的注册表转储（`radaraddon:*` 全部物品 path，进证据目录），两边求差集并打印；以注册表为准判 PASS。
- M5 关键词太宽，会误伤：`kh`、`fab`（会命中 fabric）、`cell`、`esm`、`star`、`light`、`mine`（会命中 minecart）这类短词。修法：短词改成按 `_` 切词后整词匹配，或写进显式表；验收 3 的抽样里要有这些短词的反例各 1 条。

**低**
- L1 `build.gradle`：`compileOnly fg.deobf(files('libs/jei-…'))` 和现有 libs 写法一致，不用加条件判断——jar 缺了 `CtabJeiPlugin` 本身也编不过，容器本来就靠整合会话编。只做 compileOnly，`mods.toml` 不加 JEI 依赖 = 运行时不硬依赖 ✓。建议：把 jar 名和 SHA 登记到 `AGENTS_DEV_ENV.md` 的 libs 清单；卡里写明"除 JEI 外没有任何类引用 `CtabJeiPlugin`"、"`mods.toml` 不改"。
- L2 JEI：`getGuiExtraAreas` 要每次现算可见按钮的矩形，不缓存；`getPluginUid` 用 `radaraddon:ctab`；原版 JEI 插件可能已经给创造背包注册过处理器，验收 15 要截图确认两个处理器都生效（书签栏让位，药水效果区不受影响）。
- L3 三个页撤掉后，"建筑装饰"里不会混进技术方块：`BreadDecoBlocks.track()` 里 `IDS` 和 `TAB` 是同一批物品（`:81-83`），去掉 `isDeco` 只会放出原来装饰页里的东西；`hidden()` 其他条目（如 `laser_targeting_pod`、`jetradar`）照旧隐藏，不受影响。创造页不进存档，旧档物品的风险由验收 14 兜底 ✓。§1 说"服务端不换 jar 也能进"是靠创造页注册表不同步，目前只列在游戏内检查项里，建议在 §6 注明是推断还是实测。
- L4 刷物品/经济：创造背包本来就无限取物，过滤 `menu.items` 后都要 `scrollTo` 才能刷新 45 格容器，否则会显示旧格子（错位，但不会多给物品，也不会删快捷栏，那是物品栏页的销毁格）。卡里已有 `scrollTo(0)` ✓；验收 8 截图时顺带核一下：首屏格子和过滤结果对得上。

**测试设计评价**：验收 1–6 能量化（按 path 判 PASS/FAIL、≥30 条断言、≥5 个变异、`--old` 回归、OTHER ≤2%），加上 M4、M5 后覆盖够用；验收 7–15 有截图加日志计数，加上 H2 的三种点击和 M2 的改写后，界面风险基本覆盖。

**复审只看**：H1、H2、M1–M5 改卡后的文字；低档执行时顺手处理即可。

### 复审 r2（审卡会话；对象 `feat/ctab1-subtabs@8e214bb89`，2026-11-18）
**结论：可开工**。r1 的 H1、H2、M1–M5 都已关闭；**同意**验收 12 的改写（960×720 缩放 3 正好是 320×240；854×480 最大缩放是 2，界面 427×240）。下面 1 条中、3 条低，执行时照写法改，记进 §6，不必再复审卡。
- 核对：H1 的 7 处行号和源码一致；H2 的 `hasClickedOutside` 方案、按钮矩形只存一份，都写进了 §3.1、§3.2 和验收 11；§3.8 的降级写法与 `MixinScreenShaderGui.java:20` 一致；§3.3 判定顺序和表格顺序一致；状态行与 §5 已改。

**中**
- M6（新）装饰块分不进 DECOR，"其他"会超 2%。§3.6 要求装饰块归 DECOR，但 `CreativeSubTabRules` 规定只看 path、不引 MC 类，看不到 `BreadDecoBlocks.isDeco`。装饰块约 164 个，名字多是 `frontlightlvse`、`l_3frontlightshase`、`h_1backlightlvse` 这一类：`light` 按整词匹配不会命中，`lightbelt` 也不会命中。结果这 164 个都掉进 OTHER，约占 1700 的 9.6%，验收 6 必挂；执行者容易为了过线临时乱加关键词。
  - 修法：加 `classify(String path, boolean deco)`，`deco == true` 时直接返回 DECOR，排在显式表之后、关键词规则之前。客户端传 `BreadDecoBlocks.isDeco(path)`；离线 harness 用注册表转储里的装饰标记，或者用 regex 从 `BreadDecoBlocks.java` 抽 ID。
  - 验收 1、6 照此统计，变异测试加一条"去掉 deco 分支"，它应被第 1、6 条杀掉。

**低**
- L5 `light` 正好 5 个字母，按"≥5 字母用子串匹配"的规则会走子串，又同时列在短词清单里。写明"短词清单优先"。
- L6 关键词 `nightvision` 按子串匹配，命中不了 `night_vision` 这样的 path。两种写法都列上，或者先去掉 `_` 再匹配。
- L7 短词清单里的 `ur`、`rim` 在表格里没对应任何子分类。要么写明用途，要么删掉。

已核对：分支在 `de8bcf13` 之上只改了本卡。

### 代码审查 r1（审卡会话；对象 `feat/ctab1-subtabs@ce80dbcdb`，2026-11-18）
**结论：修后合**。无阻断；1 中、3 低，由执行者修，修完我复审一次（只看下面几条）。合进整合线前还要等整合会话全模组 `compileJava --offline` 通过；运行待验项见文末。

**交付与合并**
- 分支已推送；基线 `34369cf6` ✓。
- 试合并 `merge-tree` 对 `origin/integrate-20261014@773ba11ce`：只有 `AGENTS_HANDOFF.md` 文字冲突，整合时解决；`mixins.radaraddon.json` 自动合并。
- 整合线上引用被删 TAB 的地方仍只有本分支删掉的那 7 处加 `BREAD_DECO_TAB`，没有新增引用，合并后不会编译断。

**离线测试（审查环境实跑）**
- 默认：pass=61 fail=0，与 §6.1 一致。
- `--mutate`：9/9 被杀。
- `--old`：pass=14 fail=47（§6 写的是 49）。

**逐条验收**
| 项 | 状态 | 说明 |
|---|---|---|
| 1 | 部分 | 还没有注册表转储，用的是 1530 个模型名；"其他 = 0"目前只证明模型名全覆盖。要在整合包执行 `/radar_ctab dump`，把输出放进 evidence，重跑脚本 → 运行待验 |
| 2、3、4、6 | 完成 | 实跑可复现；手写断言 55 条，含短词反例 |
| 5 | 部分 | 见 M1 |
| 7–12、15 | 完成（容器） | 截图和日志齐；7 的布局按用户 r5 改成收纳栏；12 按 r2 已批准的口径 |
| 13、14 | 运行待验 | 容器只有替身包，测不了，§6.3 已如实标注 ✓ |

**中**
- M1 `--old` 没让第 1 条失败，回归测试不可信一半。`test_ctab1.py` 的 `OLD` 只改了单参数 `classify(String)`，覆盖测试走的是双参数 `classify(path, deco)`；所以 `--old` 下 `ctab_full_coverage` 仍 PASS，数量表也是 OTHER=0，失败全来自手写断言。
  - 修法：OLD 改成替换双参数版本，或两个版本都换。
  - 断言收紧：`--old` 时必须是 `ctab_full_coverage` 和 `ctab_other_share` FAIL 才算 "OLD FAILS as expected"，不能只看 fail>0。

**低**
- L1 拖拽状态可能卡住（罕见）。在收纳栏上按住键时关掉背包（按 E 或 ESC），松开事件到不了这个界面，`swallowedButton` 会一直留着。下次打开创造背包，第一次同键松开会被吞掉：如果那次是物品格的拖拽分堆，原版的 `isQuickCrafting` 收不了尾。
  - 修法：`onInit`、`onClosing` 时清掉 `swallowedButton`；或记下按下时的 screen 实例，松开时比对是同一个才吞。
- L2 `outsideHookMissing()` 会误报 WARN。按下已被收纳栏消费、松开被吞，所以只点收纳栏时 `hasClickedOutside` 根本不会对收纳栏返回 true，`outsideHookSeen` 不会被置位；关掉再开就会打"hook missing"。
  - 修法：在 Mixin 回调入口无条件置位（不只在返回 true 时），或者删掉这条 WARN。
- L3 §5 自检与 §6 对不上：§5 写 71/71、变异 8/8，§6 是 61、9/9；`--old` 写 49 失败，实跑 47；merge-tree 一项没勾（审查已代跑，结果见上）。照实跑结果改。

**整合会话点名的几项**
- Mixin 与事件吞键，不会误吞原版或 JEI 的正常点击：
  - 只在收纳栏可见、且坐标落在它的矩形内时才处理按下；右键、中键取消，左键交给控件。
  - 松开只吞"在收纳栏上按下的那一次"；从物品格开始的拖拽不受影响，容器测试已验。
  - 点别处会收起列表，原动作照常执行。
  - JEI 已有排除区，不和收纳栏重叠。
  - 唯一残留是 L1。
- 3 个 `require = 0` 注入都带双名、`remap = false`，SRG 名与 §6 一致。`selectTab` 反射用 `ObfuscationReflectionHelper` 加 SRG 名，开发与生产都能解析；失败时手动重填，并打 WARN。
- 物品没有从创造栏里消失：被删的 7 个监听，涉及的物品（`ground/ship` AI 核心、`searam`、`beam_pd`、`ur77_*`、`norden_bombsight`、`kg_*`）都在 `radaraddon` 命名空间、不在 `hidden()`，原来就由 `appendLeftovers` 同时列在主页，删监听不少任何物品。
- 物品 ID、NBT 没动：注册行除删掉 TAB、TABS 外未改，`BreadDecoBlocks` 照旧注册同一批 ID。删掉的 3 个类（`AmCreative`、`BeamPdCreative`、`KgBombCreative`）只是监听器，仓库里没有其他引用。
- JEI 只在编译期依赖：`CtabJeiPlugin` 和 `CtabJeiGuiHandler` 只被 JEI 的注解扫描加载，本模组没有其他类引用它们；`mods.toml` 不改；§6.2 已跑过不装 JEI 的一轮，无报错 ✓。
- `/radar_ctab dump`：客户端命令，只在游戏目录写一个 txt 并打印件数，不碰服务端和存档；IO 发生在执行命令时，不在 tick 里。可以保留。
- 81 个 `radaraddon:custom/*` FileNotFound：源码里物品和方块模型引用的 933 个 `custom/*` 父模型全部存在于 `models/custom/`，更像是替身包打包的问题（例如 obj/外部 parent、贴图没带进去），不是模组缺文件。**不单独开卡**：整合包实机看一眼这些物品有没有紫黑格，有再开卡。

**增量 `7301d298f`（r6 动画，审查期间推送，已一并审）**：只有渲染改动，不影响状态、点击判定或 JEI 矩形——判定仍按最终大小立即生效；scissor 配对，没有新贴图。可以合。
- L4（外观，可不修）：`Render.Post` 的扫描层在 z+400，切换分类后 350 ms 内会盖住手持物品和悬停提示。

**运行待验（合并后由整合会话或用户在整合包完成）**
1. 全模组编译；
2. `/radar_ctab dump` 转储入库后重跑验收 1、6；
3. 验收 13、14（旧档读入，7 个监听物品在"全部"里各出现一次）；
4. 实机：收纳栏外观、JEI 书签栏让位、切类卡顿、服务端不换 jar 能否进。

### 代码审查 r2（审卡会话；对象 `feat/ctab1-subtabs@68d515819`，r7 纸张，2026-11-18）
**结论：仍是修后合**。r7 本身没有阻断或高；但代码审查 r1 的 M1、L1–L3 **一条都没修**（`test_ctab1.py` 自 r1 以来未改；`swallowedButton` 仍只在松开时清；`outsideHookSeen` 仍只在返回 true 时置位；§5 数字未改），另外新增 1 条低。修完复审一次。

**r7 逐项**
- 点击、防掉落、JEI 共用一个矩形，没有残留旧路径：
  - `CreativeSubTabDropdown` 已删，仓库里没有引用；`visibleButtonRects()` 取的是 `CreativeSubTabPapers` 自身的 bounds。
  - bounds 由 `updateBounds()` 按**目标位置**算（不跟动画），悬停抽出时同帧扩大；展开时预留了悬停抽出的宽度。
  - 点在矩形内、但没点中任何纸张 → 收起，不会走到原版"点在外面"的路径。✓
- 贴图：`paper.png` 200×52、`sketches.png` 480×36（12 格），和 `blit` 里写的纹理尺寸一致 ✓。由脚本程序化生成、固定种子，可以重建 ✓。
- 在 BackgroundRendered 画纸张：
  - 原版 1.20.1 的创造背包先 `renderBackground`（压暗后发 BackgroundRendered），再画面板，所以纸张夹在压暗层和面板之间，被面板盖住右半截，符合设计。
  - JEI 的书签栏和物品列表已经让开这个矩形，两者在空间上不重叠；同一事件里谁先画也不影响结果。
  - 别的模组不发这个事件时，控件会自己补画（画在最上层），不会消失。
  - 同一帧事件发两次，只是动画多走一步，无害。
  - 未发现冲突；仍需实机看一眼（整合包里的其他界面模组）。

**新增低**
- L5 纸张歪斜后，露出的角会超出点击矩形。命中判定忽略了旋转。收起时那摞纸最多歪约 3.6°，转轴在 `guiLeft+16`，伸出端可能上下偏出约 4–5 px；阴影也多画 2 px。手持物品点在这几像素上会被当成"点在外面"而扔出物品，JEI 也不会让开这几像素。
  - 修法：`updateBounds()` 上下各留 `ceil(maxOut·sin(maxTilt))+2` px 余量；或者收起时把那摞纸的歪斜减小到 ≤1°。

**仍待修（同 r1，原文见上）**
- M1：`--old` 只替换单参数 `classify`。
- L1：`swallowedButton` 没在 `onInit`、`onClosing` 时清。
- L2：`outsideHookSeen` 误报。
- L3：§5 自检数字不对。

### 代码审查 r3（审卡会话；对象 `feat/ctab1-subtabs@ef756d854`，含 r8/r9 档案夹 + 小类 `85881c932`，2026-11-18）
**结论：修后合**，只剩 1 中、1 低，修完我看一眼数字和截图即可，不再全量复审。

**上轮问题**
- M1 ✓：`--old` 改成替换双参数 `classify`，并要求 `full_coverage` 和 `other_share` 都 FAIL。实跑 OLD FAILS as expected（OTHER 1530/1530）。
- L1 ✓：`onInit`、`onClosing` 时清 `swallowedButton`。
- L2 ✓：Mixin 入口无条件调 `noteOutsideHook()`。
- L5 ✓：`updateBounds` 上下各加 `ceil((out+16)·sin(maxTilt))+3`，左侧加 2。
- L3 部分：§5 写 `--old` 47 项失败，实跑是 **51** 项（r9 新增的小类和语言检查也一起失败了）。其余数字（65/65、10/10、merge-tree）对得上。

**离线测试（审查环境实跑）**
- 默认：65/65。
- 变异：10/10 被杀。
- `--old`：fail=51，判 OLD FAILS。
- 小类覆盖与非空、41 个中英语言键齐全 ✓。

**r8/r9 小类**
- `CreativeSubTabRules.section/sections` 仍是纯 Java、用顶层数据结构；只在大类内再分，`classify` 结果不变。
- 过滤条件是"大类相同且（未选小类或小类相同）"；选大类时把小类重置为 null；`reset()` 清掉小类缓存。
- 我抽查了几组分类结果：
  - 发射挂架/烟幕 196 件，全是 `*smokelauncher*` 系列；
  - 装甲/舱盖 49 件，全是 `tankershatch*`；
  - 火炮/瞄具 76 件，全是 scope 系列；
  - 电子/控制台 52 件，全是 console 部件。
  - 分得合理。
- 点击、防掉落、JEI 共用的仍是 `CreativeSubTabPapers` 一个矩形：文件条在档案夹上方，`updateBounds` 展开时已把各档案夹文件条的高度算进 `top`，`docAt` 也只认悬停档案夹上方的那些条 ✓。

**中**
- M7 最小界面（240 高）下，第一个档案夹的第一张文件跑到屏幕外，验收 12 也没按 r9 重跑。
  - 场景：MC 默认窗口 854×480 自动缩放（界面 427×240），或 960×720 缩放 3，`topPos=52`。展开时 `tgtY[0] = 52-18 = 34`，"雷达电子"有 7 个小类；`strip()` 最小 6 px → 文件顶在 `34-7×6 = -8`。
  - 后果："雷达"那张文件整条在屏幕外（-8..-2）点不到，第二张只露出一半；点击矩形的 `top` 也是负数。
  - §6.2 里验收 12 的矩形数字还是 r5 收纳栏的（`[8,56]-[60,70]`），r9 没有在 320×240 重跑。
  - 修法：展开时 `tgtY[i] = max(guiTop-18+i·STEP, 2 + docs(i).size()·6 + swing)`，或者整列下移；最小 strip 保证在屏内。然后按验收 12 口径，在 320×240 和 427×240 重跑：日志打印 bounds 和每张文件的 top，断言都 ≥0、底边 ≤height，并截图。

**低**
- L3 余项：§5 的 `--old` 失败数改成 51。

**运行待验（不变）**
1. 全模组 `compileJava --offline`；
2. `/radar_ctab dump` 转储后重跑验收 1、6；
3. 验收 13、14；
4. 整合包实机：外观、JEI 让位、服务端不换 jar 能否进。

### 代码审查 r4（审卡会话；对象 `feat/ctab1-subtabs@8198249e2`，2026-11-18）
**结论：通过（代码审查层面可以合）**。合进整合线前仍须整合会话完成全模组 `compileJava --offline`；下面的运行待验项由整合会话或用户在整合包里完成。

**M7 ✓**
- 展开时 `columnShift()` 整列下移，量按最坏的档案夹算。按 `values()` 含 ALL 推算：240 高时下移 30。最后一份（"其他"）底边 `34+130+44+30 = 238 ≤ 240`，日志里"雷达电子"档案夹在 y=77 也与推算一致。
- 文件条至少 6 px；控件范围上下都夹在屏幕内；窄屏时文件起点 `docX` 左移，和 `docAt`、画图用的是同一个函数。
- 容器日志：320×240、427×240 两种界面下，`minDocTop=4`、bounds `y=1..240`；点最上面一张文件都得到 SENSORS/radar；有截图。验收 12 已按 r9 档案夹版重跑 ✓。

**L3 ✓**：§5 的 `--old` 改为 51 项失败，和实跑一致。
**离线测试复跑**：65/65。

**运行待验（合并后，整合包）**
1. 全模组编译；
2. `/radar_ctab dump` 转储后重跑验收 1、6；
3. 验收 13、14；
4. 实机看外观、JEI 让位、服务端不换 jar 能否进。

`custom/*` 的紫黑格要是实机里有，再单独开卡。
