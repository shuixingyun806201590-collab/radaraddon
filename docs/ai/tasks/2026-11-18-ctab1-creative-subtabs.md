# CTAB-1 radaraddon 创造物品页内的子分类按钮

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿 r2（用户 11-18 已答 §7 三问，待审卡）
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
- `build.gradle` 无 JEI/EMI 依赖；仓库文档里没有记录用户整合包是否装 JEI/EMI（§7 问题 2）。
- 已有客户端 Mixin 配置 `src/main/resources/mixins.radaraddon.json` 的 `"client"` 段（:173 起）。
- 原版 1.20.1 行为（实现时用 javap 核对官方名，见 §7）：`CreativeModeInventoryScreen.selectTab(CreativeModeTab)` 对普通页执行 `menu.items.clear(); menu.items.addAll(tab.getDisplayItems()); scrollTo(0)`；搜索页走 `refreshSearchResults()`，读的是搜索树，与 `menu.items` 的过滤无关；页内容重建（权限/特性开关变化）时走 `refreshCurrentTabContents(Collection<ItemStack>)`。

## 3 设计（定死）
### 3.1 类（都是顶层类）
| 类 | 包 | 端 | 职责 |
|---|---|---|---|
| `CreativeSubTab`（enum） | `com.yourname.radaraddon.ctab` | 双端可加载，只被客户端用 | 子分类：`ALL, SENSORS, MISSILES, LAUNCHERS, GUNS, VEHICLES, SHIPYARD, ARMOR, INFANTRY, DECOR, OTHER`；每项带语言键 `ctab.radaraddon.<小写名>` 和图标物品 path |
| `CreativeSubTabRules` | 同上 | 纯 Java，不引 MC 类 | `static CreativeSubTab classify(String path)`；唯一的分类表；`static final Set<String> OTHER_ALLOWED`（允许落进"其他"的 path 白名单） |
| `CreativeSubTabState` | `com.yourname.radaraddon.client.ctab` | 客户端 | 静态：当前子分类（默认 ALL）、"我们的页是否选中"；`apply(ItemPickerMenu menu, CreativeModeTab tab)`；`reset()` |
| `CreativeSubTabButton` | 同上 | 客户端 | `extends AbstractButton`：16×16 物品图标 + 选中高亮 + 悬停提示 |
| `CreativeSubTabClientEvents` | 同上 | 客户端 `@EventBusSubscriber(value = Dist.CLIENT)` | `ScreenEvent.Init.Post` 加按钮；`ClientPlayerNetworkEvent.LoggingOut` 调 `reset()` |
| `MixinCreativeModeInventoryScreenSubTab` | `…mixin.client` | 客户端 Mixin | `selectTab` TAIL、`refreshCurrentTabContents` TAIL → 调 `CreativeSubTabState.onTabContents(...)`；只做转发，不放逻辑 |

### 3.2 数据流（全在客户端渲染线程）
1. 原版 `selectTab(tab)` 填好 `menu.items` → Mixin TAIL：记录 `ourTabSelected = (tab == RadarAddonMod.RADAR_ADDON_TAB.get())`；若是我们的页且子分类 ≠ ALL，按 `classify(物品 path)` 过滤 `menu.items`，`menu.scrollTo(0)`。
2. 点按钮：设子分类 → `menu.items.clear(); addAll(tab.getDisplayItems())` → 过滤 → `scrollTo(0)`。顺序沿用 `getDisplayItems()` 的原顺序。
3. 按钮每帧 `visible = ourTabSelected`；不可见时不吃点击。
4. 搜索页、其他页：不过滤、按钮隐藏。子分类选择在本次登录内保留（关开背包仍记得），退出世界 `reset()` 回 ALL。
5. 非 radaraddon 命名空间的物品（主页里若有原版/他模组物品）只在"全部"里出现，不进任何子分类，也不算未归类（测试只管 `radaraddon:*`）。

### 3.3 分类规则（集中在 `CreativeSubTabRules`）
顺序：① 显式表 `Map<String, CreativeSubTab>`（个别名字看不出功能的）→ ② 关键词规则（按下表顺序，先命中先用）→ ③ `OTHER`。

| 子分类 | 中文 | 关键词示例（实现时按真实 path 调） |
|---|---|---|
| SENSORS | 雷达电子 | radar, antenna, feed, sonar, esm, warning, ew_, electrooptical, laser_targeting, designator, console, display, hud, radio, ai_, brain, terminal, iff |
| MISSILES | 导弹弹药 | missile(非 rack/launcher), rocket(非 pod/launcher), torpedo, bomb(非 rack), jdam, kh, agm, fab, shell, ammo, round, warhead, mine |
| LAUNCHERS | 发射挂架 | rack, launcher, vls, rocketpod, smokelauncher, pylon, cell |
| GUNS | 火炮炮塔 | cannon, barrel, breech, rcws, ciws, turret, scope, periscope, autoloader, mortar(炮) |
| VEHICLES | 载具动力 | rotor, steering, telegraph, hover, submersible, track, limb, crane, gantry, seat, cockpit, parachute, rappel, airship, engine |
| SHIPYARD | 船坞工业 | shipyard, recycle, company_hall, industry_gate, magazine, fueler, slide_rail |
| ARMOR | 装甲防护 | armour/armor, nera, aps, sandbag, hatch, glass(装甲), spaced |
| INFANTRY | 步兵装备 | portable, grenade, medical, helmet, night_vision, grapple, soldier, spawn_egg, paraglider |
| DECOR | 建筑装饰 | scorched, light, sign, star, camo, deco, flag, lightbelt |
| OTHER | 其他 | 不命中任何规则 |

关键词冲突（如 `missile_rack` 同时含 missile 和 rack）靠表的顺序加"排除词"解决：LAUNCHERS 规则在 MISSILES 之前判断。`OTHER_ALLOWED` 初始应为空或很小，每条写一句原因。

### 3.4 界面规格
- 位置：GUI 左外侧两列竖排，每列最多 6 个，按钮 18×18、间距 1；右列紧贴 `leftPos - 2`，左列在其左 19 px；首行 `topPos + 4`。11 个按钮占 6 行 = 113 px < 物品栏高 136。
- 退让：`leftPos < 44`（窄窗口 / 大 GUI 缩放）时改成一行横排，放在底部页签行下方（`topPos + imageHeight + 30`）；仍放不下（屏幕高度不够）就只画"全部 + 当前"两个，并在提示里写"窗口太小"。
- 外观：原版页签灰底；选中项亮底 + 1 px 白框；图标为该类代表物品；悬停提示 = 中文名 + "（N 件）"。
- 和 JEI/EMI：按钮在左，避开 JEI/EMI 默认的右侧物品列表。JEI 左侧书签栏会重叠 → 本卡不加 JEI/EMI 编译依赖，只记风险；用户整合包确认装了哪一个后，另开小卡用其插件接口（JEI `IGuiContainerHandler#getGuiExtraAreas` / EMI `EmiExclusionArea`）让出这块。
- 语言：`ctab.radaraddon.*` 写进 `zh_cn.json`、`en_us.json`（新增键，不改旧键）。

### 3.5 明确不做
服务端逻辑改动；新增/改名创造页；改 `RadarAddonCreativeTabs` 里已有物品的相对顺序；EMI 插件；"面包来源"筛选（用户 11-18：不要）；记住跨重启的子分类选择。

### 3.6 三个独立页并入主页（用户 11-18：要）
- 现状：`fleet_missiles`、`heavy_bombs` 的物品都在 `radaraddon` 命名空间，已经被 `appendLeftovers` 收进主页；`bread_deco` 的物品被 `hidden()` 里的 `BreadDecoBlocks.isDeco(path)` 挡在主页外。
- 做法：删掉 `RadarAddonMod.java:2357` `BREAD_DECO_TAB`、`FleetRegistry.java:67` `TAB`（及 `TABS` 的 register）、`HeavyBombRegistry.java:43` `TAB`（及其 `TABS`）三处创造页注册；`hidden()` 去掉 `isDeco`，装饰块按原 `BreadDecoBlocks.TAB` 顺序在 `fillAll` 末尾显式追加（在 `appendLeftovers` 之前），归 DECOR 类。
- 物品 ID、方块 ID、语言键都不改；`itemGroup.radaraddon.bread_deco/fleet_missiles/heavy_bombs` 语言键留着不删。
- "全部"的顺序 = 现有顺序 + 末尾多出装饰块；其他已有物品相对顺序不变。
- 创造页属于原版 `CREATIVE_MODE_TAB` 注册表，不写进存档、不参与 Forge 注册表快照（实现时 TK-017 用旧档验证，见验收 14）。

### 3.7 JEI 让位（用户 11-18：整合包装的是 JEI）
- 新顶层类 `com.yourname.radaraddon.compat.jei.CtabJeiPlugin`（`@JeiPlugin`，`IModPlugin`）：`registerGuiHandlers` 里给 `CreativeModeInventoryScreen` 加 `IGuiContainerHandler#getGuiExtraAreas`，返回当前可见按钮的矩形（由 `CreativeSubTabState` 提供，按钮不可见时返回空表）。JEI 就会把书签/物品列表让开这块。
- 编译：`build.gradle` 加 `compileOnly fg.deobf(files('libs/jei-1.20.1-forge-15.3.0.4.jar'))`，和现有 libs 写法一致。jar 由用户 11-18 提供（整合包同版本，SHA256 `908a41f6…18829d17`），本机放 `D:/5/libs/`；`libs/` 被 `.gitignore` 忽略，不入库。已 javap 核对 API：`IGuiHandlerRegistration#addGuiContainerHandler(Class, IGuiContainerHandler)`、`IGuiContainerHandler#getGuiExtraAreas(T) → List<Rect2i>`。只 compileOnly、不打包；没装 JEI 时插件类不会被加载。
- 本类只引 JEI API 与原版类，不引其他本模组实现以外的东西；不改 JEI 的任何行为。

## 4 验收（不许删改；要改先在卡上申请）
离线（`python tools/ai/test_ctab1.py`，javac 编译真 `CreativeSubTabRules`）：
1. 全覆盖：对 `src/main/resources/assets/radaraddon/models/item/*.json` 的每个 path，`classify` 不返回 `ALL`；返回 `OTHER` 的必须在 `OTHER_ALLOWED` 里，否则 FAIL 并列出 path。→ `PASS ctab_full_coverage`。
2. 新物品兜底：一个造出来的新 path（如 `zz_new_widget`）→ `OTHER`，且第 1 条会因它不在白名单而 FAIL（harness 内演示）。
3. 抽样正确性：≥30 条手写断言，覆盖 10 个子分类各 ≥2 条，含冲突词（`medium_missile_rack`→LAUNCHERS、`nerawhite`→ARMOR、`cannonscope_1`→GUNS 等）。
4. `--mutate`：至少 5 个变异（删一条规则、调换 LAUNCHERS/MISSILES 顺序、白名单放行全部等），全部被杀。
5. 回归 `--old`：把 `classify` 换成"全部返回 OTHER"（= 没有分类）→ 第 1 条 FAIL。
6. 输出各子分类数量表，写进 §6；`OTHER` 占比 ≤ 2%。

容器真客户端（TK-017，替身注册一批真实 path 的物品 + 真 `CreativeSubTab*` 与 Mixin）：
7. 打开创造背包选 radaraddon 页 → 截图：两列按钮可见、"全部"选中，物品与无本模组时同序。
8. 点"装甲防护" → 截图：只剩装甲类；日志打印 `[CTAB1] sub=ARMOR shown=N total=M`，N 等于离线数量表中替身物品的对应数。
9. 切到原版"建筑方块"页 → 按钮不可见（截图）；切回 → 仍是"装甲防护"（记忆有效）。
10. 搜索页输入替身里某装甲物品名 → 能搜到；输入某非装甲物品名 → 也能搜到（子分类不影响搜索）。
11. 手持物品时点子分类按钮 → 物品不被扔出（日志无掉落实体生成）。
12. GUI 缩放 4 / 窗口 854×480 → 退让布局生效且不越屏（截图）。
13. 创造页列表里不再有 bread_deco / fleet_missiles / heavy_bombs 三页（截图）；"建筑装饰"类里有原装饰块，"导弹弹药"类里有舰队导弹与重型航弹（日志打印各类数量）。
14. 用基线 jar 建的旧档（背包与箱子里放三页里的物品各一件）换新 jar 读入 → 物品都在、日志无 missing registry / 创造页相关警告。
15. 装 JEI（与整合包同版本）→ 选 radaraddon 页，JEI 书签栏/物品列表不压按钮（截图）；切到别的页 JEI 恢复原布局。

游戏内检查项（交整合卡，用户整合包）：JEI 是否遮挡按钮；1554 件物品切类卡顿肉眼不可见；服务端不换 jar 也能进。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过：容器全模组编不过（缺 libs），由整合会话 `compileJava --offline`；容器内改动类用 TK-017 javac 编过
- [ ] `test_ctab1.py` 通过数 / 变异 / 回归输出
- [ ] 无吞异常；`CreativeSubTabState` 在退出世界清理
- [ ] 协议 / 存档键 / 物品方块 ID：未改；创造页注册减 3（§3.6）
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突
- [ ] 截图 7–12 入 `docs/ai/evidence/ctab1/`

## 6 结果（执行者填）

## 7 风险与未知
- 官方名核对：`selectTab`、`refreshCurrentTabContents`、`ItemPickerMenu.items/scrollTo`、`leftPos/topPos/imageHeight` 在 1.20.1 官方名下的签名，实现前用 TK-017 的官方名 jar javap 核对；`refreshCurrentTabContents` 若不存在，改为 Mixin 只挂 `selectTab` 并在 `containerTick` 检测 `menu.items` 被重建。
- 主页里约 1500 件，切类时每次 O(n) 过滤一次，只在点击时发生，不每帧。
- 别的模组 Mixin 同一方法（如 JEI 不改 `selectTab`；创造页美化类模组可能改）→ 实机检查项。
- 用户 11-18 答复：① 三个独立页并入主页 → §3.6；② 装的是 JEI → §3.7；③ 分类名单与中文名认可，不加"面包来源"筛选。
- JEI jar：用户 11-18 已给 `jei-1.20.1-forge-15.3.0.4.jar`；整合会话编译前确认 `D:/5/libs/` 里有同名文件。
- 别的模组若按 ID 引用 `radaraddon:bread_deco` 等创造页（极少见）会失效；目前未知有此依赖。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
