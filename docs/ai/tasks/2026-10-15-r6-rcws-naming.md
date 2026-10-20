# R6 武器站命名统一 + 旧遥控站隐藏

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +5（小卡）；改了语言键、注册 ID 或表外文字，按返工 −5。

- 状态：**已合整合线** `integrate-20261014@25854d8`（2026-10-15 Opus 代码审查通过）；隔离进档已做，6a/b/d/e/f 与 VS 组装仍运行待验
- 来源：[PL-002](../plans/PL-002-rcws-20261015.md) R6（用户 2026-10-15 拍板：旧遥控站隐藏；随 PL-001 #13 正式化）
- 执行：Grok 4.6 / xhigh（本机，构建部署档的"小实现卡"）；允许替代：Grok 4.7 / xhigh
  - 为什么不是 D 档 Haiku：隐藏创造栏要改游戏代码（`RadarAddonCreativeTabs.hidden`），容器标题也要改 `RcwsStationOpener`。按 ROSTER，D 档不碰游戏代码。另外验收要求本机 `compileJava` 和进游戏，云端会话做不到（`libs/` 不入库）。改动只有两处，用不着 Grok 4.7。
- 准入：EW-01 已合进 `integrate-20261014`（两卡都改 `zh_cn.json`/`en_us.json`）；本机 `D:/5` 能 `compileJava --offline`、能进游戏（`runClient` 或整合 jar）、能推送 GitHub
- 审查：Claude Opus 5.5 / 高（不是执行会话，写卡人可审）；专责验收：无
- 基线：事实核对于 `integrate-20261014@b1008b4`；**开工基线 = EW-01 合入后的 `origin/integrate-20261014` 头**（开工时写进第 6 段）｜分支名：`r6-rcws-naming`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 随下一次部署
- 相关技术卡：已查，无
- 不许碰：注册 ID、语言**键**（只改值）、方块实体类型、存档键、网络包；`RcwsStationScreen.java`（UI-002 在改）；`RcwsStationMenu.java`、`ModernCannonScope*`（R0 范围）；R2/R3 范围；`LaserTargetingPodBlock` / `LaserTargetingPodBlockEntity` / `EoRackDevice` 的行为

## 1 目标与玩家可见结果
三个武器站的方块、物品、容器用同一套名字；旧的「激光瞄准吊舱」不再出现在创造栏，名字带"（已弃用）"，提示文字告诉玩家改用什么。已放置的照常工作，旧存档照常读。
怎么看出来：创造栏搜"激光瞄准"搜不到；`/give` 拿得到，物品名和提示都写着已弃用；进武器站界面时，容器标题就是这个站的方块名。

## 2 已证事实（`origin/integrate-20261014@b1008b4`）
**注册（`RadarAddonMod.java`）**
| 站 | 方块 / 物品 / BE 注册 | 注册名 |
|---|---|---|
| 机炮吊舱 | `:1146` `CANNON_TURRET`、`:1149` `CANNON_TURRET_ITEM`、`:1152` `CANNON_TURRET_BE` | `cannonturret` |
| 机枪站 | `:1158` `MG_RCWS`、`:1161` `MG_RCWS_ITEM` | `weaponcontrolsystem_2` |
| 重机炮站 | `:1164` `HEAVY_RCWS`、`:1167` `HEAVY_RCWS_ITEM` | `heavycannonweaponstation` |
| 重机炮炮管 | `:1170` `HEAVY_RCWS_BARREL`、`:1173` `HEAVY_RCWS_BARREL_ITEM` | `heavycannonweaponstationbarrel` |
| 两站共用 BE | `:1176-1177` `RCWS_BE` | `rcws_station` |
| 过时遥控站 | `:1412` `LASER_TARGETING_POD_BLOCK`、`:1418` `LASER_TARGETING_POD_ITEM`、`:1567` `LASER_TARGETING_POD_ENTITY` | `laser_targeting_pod` |

`CannonTurretBlockEntity extends RcwsStationBlockEntity`（`rcws/CannonTurretBlockEntity.java:11`），三站都走 `RcwsStationOpener.openFromBlock`。

**语言值（现值）**
| 键 | zh_cn 行 / 值 | en_us 行 / 值 |
|---|---|---|
| `block.`/`item.radaraddon.weaponcontrolsystem_2` | 76 / 843：机枪遥控武器站 | 73 / 802：MG Remote Weapon Station |
| `block.`/`item.radaraddon.heavycannonweaponstation` | 77 / 844：重型机炮遥控武器站 | 74 / 803：Heavy Cannon Remote Station |
| `block.`/`item.radaraddon.heavycannonweaponstationbarrel` | 78 / 845：重型机炮炮管 | 75 / 804：Heavy Cannon Barrel |
| `block.`/`item.radaraddon.cannonturret` | 75 / 842：轻型机炮吊舱 | 72 / 801：Light Cannon Pod |
| `container.radaraddon.rcws` | 666：遥控武器站 | 639：Remote Weapon Station |
| `block.`/`item.radaraddon.laser_targeting_pod` | 50 / 829：激光瞄准吊舱 | 50 / 791：Laser Targeting Pod |
| `block.radaraddon.laser_targeting_pod.tooltip` | 51：过时遥控站，仍可用 | 51：Legacy gimbal station (still works) |

上表每个键在两个文件里都只出现一次（用 `object_pairs_hook` 核过）。zh_cn 全文另有 2 个重复键，与本卡无关。只有这两个语言文件。

**界面与容器标题**
- 界面标题是写死的字面量：`client/screen/RcwsStationScreen.java:389` `pod ? "机炮吊舱" : (heavy ? "重型机炮遥控" : "机枪遥控")`，和方块名对不上。这一行在 `renderBg` 里，归 [UI-002](2026-10-15-ui002-rcws-screen.md)（只许改 `renderBg`/布局；它的规格写的是标题栏左边显示"站全名 + 型号码 + 本船名"）。
- 容器标题：`rcws/RcwsStationOpener.java:77-80` `getDisplayName()` 固定返回 `container.radaraddon.rcws`；构造器 `:26`；`openFromBlock` `:63-74` 里有 `level` 和 `stationPos`，`:71` `new RcwsStationOpener(station, scope)`。

**创造栏（`RadarAddonCreativeTabs.java`）**
- `:58` `fillSensors` 列了 `LASER_TARGETING_POD_ITEM`；`:74-75` `fillShip` 列了三站和炮管。
- `:253-264` `appendLeftovers` 会把所有 `radaraddon:*` 物品补到末尾，所以光从列表里删掉不够。
- `:266-295` `hidden(path)` 是隐藏名单；`:315-318` `add()` 遇到隐藏的物品只记进 `seen`、不放进创造栏。**往 `hidden()` 加一行，两条路径都会生效。**
- 创造栏注册在 `RadarAddonMod.java:1638-1639`。

**旧遥控站仍在用（隐藏后不能坏）**
- 提示文字：`block/LaserTargetingPodBlock.java:111-115` `appendHoverText` 用 `block.radaraddon.laser_targeting_pod.tooltip`（灰色）。`ElectroOpticalPod2Block extends LaserTargetingPodBlock`（`:29`），但它在 `:83` 重写了 `appendHoverText`，不会继承这条弃用提示。
- `eo/EoRackDevice.java:23,33`：挂架导引头用 `LASER_TARGETING_POD_BLOCK` 的默认状态当内存里的显示状态；`wingman/LoyalWingmanEntity.java:837`、`LoyalWingmanGlueScan.java:290` 认这个方块；`AirborneFcrBlockEntity:347,634`、`AirborneRadarBlockEntity:1787` 认它的 BE。所以方块、物品、BE 都必须留在注册表里。
- 配方：`data/` 下这 5 个方块只有战利品表（`loot_tables/blocks/*.json`），没有配方。隐藏之后只能靠 `/give` 拿到，或者拆已经放置的方块拿回。
- 方块名会显示在别处：`blueprint/BlueprintShipAnalysis.java:246`、`BlueprintIO.java:342`、挂架终端 `bread/procedures/Rackcontrolterminalblockname*Procedure.java:24`。已放置的旧遥控站在这些地方会显示"（已弃用）"，这是预期。
- 写死的文字不在本卡范围：`cannon/ModernCannonScopeInteract.java:45` 与 `item/ModernCannonScopeItem.java:51` 的"已绑定遥控武器站"（R0 范围，泛称）；`client/lesson/LessonGear.java:140` 已经写着"不是过时的激光瞄准吊舱"，与本卡一致。

## 3 设计（定死）
**A. 新旧名对照（只改值，键与注册 ID 不动）**
命名规则：站 =「<武器>遥控武器站」/「<Weapon> Remote Weapon Station」；吊舱保留「吊舱 / Pod」；界面标题和容器标题都等于方块名。
| 键 | zh_cn 新值 | en_us 新值 |
|---|---|---|
| `block.`/`item.radaraddon.weaponcontrolsystem_2` | 机枪遥控武器站（不变） | MG Remote Weapon Station（不变） |
| `block.`/`item.radaraddon.heavycannonweaponstation` | 重型机炮遥控武器站（不变） | **Heavy Cannon Remote Weapon Station** |
| `block.`/`item.radaraddon.heavycannonweaponstationbarrel` | 重型机炮炮管（不变） | Heavy Cannon Barrel（不变） |
| `block.`/`item.radaraddon.cannonturret` | 轻型机炮吊舱（不变） | Light Cannon Pod（不变） |
| `container.radaraddon.rcws` | 遥控武器站（不变，只作后备） | Remote Weapon Station（不变） |
| `block.`/`item.radaraddon.laser_targeting_pod` | **激光瞄准吊舱（已弃用）** | **Laser Targeting Pod (Deprecated)** |
| `block.radaraddon.laser_targeting_pod.tooltip` | **已弃用：新装请用光电吊舱II型；已放置的照常可用** | **Deprecated: use Electro-Optical Pod II for new builds; placed pods keep working** |
| 界面标题（UI-002 画） | 机枪遥控 → 机枪遥控武器站；重型机炮遥控 → 重型机炮遥控武器站；机炮吊舱 → 轻型机炮吊舱 | — |
括号用全角"（）"（zh）和半角"()"（en）。

**B. 隐藏旧遥控站**（`RadarAddonCreativeTabs.java`）
- 只在 `hidden(path)` 里加一行 `|| "laser_targeting_pod".equals(path)`。
- `:58` 列表里的 `LASER_TARGETING_POD_ITEM` **不删**：`add()` 在 `:315-318` 已经会跳过隐藏物品，隐藏名单只保留 `hidden()` 这一处。
- 不改注册、不改 BE、不改方块行为、不加配方。

**C. 容器标题取方块名**（`RcwsStationOpener.java`）
- 加字段 `private final Component title;`。新增三参构造 `RcwsStationOpener(BlockPos station, BlockPos scope, Component title)`；原来的两参构造保留，委托给三参构造，title 传 `null`。
- `openFromBlock` 在 `:71` 改为传 `level.getBlockState(station).getBlock().getName()`（服务端线程，同步调用，不额外访问区块）。
- `getDisplayName()`：`title != null` 时返回 `title`，否则返回 `Component.translatable("container.radaraddon.rcws")`。
- 网络包、菜单类型、`RcwsStationMenu` 都不动。客户端屏幕的 `this.title` 会变成方块名；屏幕上画不画它由 UI-002 决定。

**D. 测试**：新增 `tools/ai/test_r6_naming.py`（只用 Python 标准库），读工作树里的两个正式语言文件：
1. 表 A 每个键的值逐字相等；
2. 两个文件的键集合与开工基线完全一致（基线文件用 `git show <基线>:<路径>` 取），一个不多一个不少；
3. 表 A 里的键都没有重复（`object_pairs_hook`）；
4. 两个文件都能被 `json.loads` 读入。

**明确不做**：`RcwsStationScreen.java:389` 的标题字面量（归 UI-002，见第 7 段）；JEI 隐藏；删除或迁移旧遥控站；改"已绑定遥控武器站"等 Java 写死文字；三站 tooltip 改写。

## 4 验收（不许删改）
1. `python tools/ai/test_r6_naming.py` 通过（贴输出）。**交付时演示：把 `zh_cn.json` 临时换回基线版本再跑，测试失败**（贴失败输出，然后恢复）。
2. `git diff --stat <开工基线>..HEAD` 只有：`zh_cn.json`、`en_us.json`、`RadarAddonCreativeTabs.java`、`RcwsStationOpener.java`、`tools/ai/test_r6_naming.py`、本卡。
3. 键名不变：`git diff -U0 <开工基线>..HEAD -- '*.json' | grep '^[-+] ' | sed 's/^[-+]//; s/:.*//' | sort | uniq -u` 输出为空（先去掉 `+`/`-` 再去重：只改值时同一个键的增删两行相互抵消，输出为空；键增删时会列出来）（贴输出）。
4. 注册 ID 不变：`git diff <开工基线>..HEAD -- src/main/java/com/yourname/radaraddon/RadarAddonMod.java` 为空。
5. `compileJava --offline` 通过（贴末几行）。
6. 游戏内（本机 `runClient` 或整合 jar；交整合卡实测清单）：
   - a. 创造栏翻遍本模组页、搜"激光瞄准"和"Laser Targeting"：看不到旧遥控站；三个站和重机炮炮管仍在原位置（截图）。
   - b. `/give @s radaraddon:laser_targeting_pod` 能拿到；物品名是"激光瞄准吊舱（已弃用）"，悬停提示是表 A 的新文字（截图）。放下后右键照常进光电画面。
   - c. 旧存档：先用开工基线的 jar 建档，在地面放一个旧遥控站，在 VS 船上放旧遥控站 + 三个武器站各一个，存档退出；换 R6 的 jar 读同一存档：方块都在、都能用（旧遥控站能进光电，三站能开界面）；日志里没有 `Missing`/`Unknown block entity`/`radaraddon:laser_targeting_pod` 相关的报错（贴日志 grep 结果）。
   - d. 三站各开一次界面：容器标题（`this.title`，可用调试输出或 UI-002 合入后直接看）分别是"机枪遥控武器站""重型机炮遥控武器站""轻型机炮吊舱"。
   - e. 挂架导引头（EO 挂架）进镜照常（这条路径用旧遥控站的方块状态）。
   - f. 英文语言下，重机炮站叫 "Heavy Cannon Remote Weapon Station"，旧遥控站叫 "Laser Targeting Pod (Deprecated)"。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`28dc557c9d6ef85c5306b4ee99e10daf842a0159`（`origin/r6-rcws-naming`）
- [x] 开工基线提交号（含 EW-01 合并提交）：`68c31a99fd727e5bfaa85a0699f8ec894e38b82d`（`origin/integrate-20261014` 开工时头；含 EW-01 `d79d78d`）
- [x] 编译通过（命令 + 输出末几行）
- [x] `test_r6_naming.py` 通过数；在基线语言文件上失败的输出
- [x] 无吞异常；没有新增静态状态（仅加 `Logger`；`JUST_BOUND` 原已存在）
- [x] 协议 / 存档键 / 注册 ID：未改（`RadarAddonMod.java` diff 空）
- [x] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）；特别注意与 N1（同改语言文件）的冲突
- [x] 没碰 `RcwsStationScreen.java`、`RcwsStationMenu.java`

## 6 结果（执行者填）

**分支 / 提交**：`r6-rcws-naming` `28dc557c9d6ef85c5306b4ee99e10daf842a0159`  
推送：https://github.com/shuixingyun806201590-collab/radaraddon/tree/r6-rcws-naming  
**开工基线**：`68c31a99fd727e5bfaa85a0699f8ec894e38b82d`（`Merge R3 … and UI-002 into integrate`；祖先含 EW-01 `d79d78d`）  
**未部署**；未覆盖海猴 / TAOV2 Sea Power / 2.3c。审查者已合 `integrate-20261014@25854d8`（本执行者未再 merge）。

**改动文件**（`git diff --stat 68c31a9..HEAD`，卡在 `docs-agent-workflow` 另推，不在本分支）：
```
RadarAddonCreativeTabs.java         |   1 +
rcws/RcwsStationOpener.java         |  17 ++-
lang/en_us.json                     |  10 +-
lang/zh_cn.json                     |   6 +-
tools/ai/test_r6_naming.py          | 115 +++++++++++++++++++++
5 files changed, 140 insertions(+), 9 deletions(-)
```
语言只改值：旧遥控站加「（已弃用）」/ `(Deprecated)` 和新 tooltip；英文重机炮站改为 `Heavy Cannon Remote Weapon Station`。`hidden()` 加 `"laser_targeting_pod"`。`RcwsStationOpener` 三参构造 + `getBlock().getName()` 作容器标题；`this.title` 由 UI-002 决定画不画（整合线 `RcwsStationScreen` 仍写死旧字面量，本卡未改）。

**验收 1 测试**：`python tools/ai/test_r6_naming.py` → `PASS 52 R6 naming assertions`（zh=1560 en=1496 键集合与基线一致）。  
基线 `zh_cn.json` 换回再跑：`FAIL zh block.radaraddon.laser_targeting_pod: '激光瞄准吊舱' != '激光瞄准吊舱（已弃用）'`（exit 1），然后已恢复。

**验收 3 键名**：`git diff -U0 68c31a9..HEAD -- '*.json' | grep '^[-+] ' | sed 's/^[-+]//; s/:.*//' | sort | uniq -u` 输出为空。

**验收 4**：`git diff 68c31a9..HEAD -- RadarAddonMod.java` 为空。

**验收 5**：`GRADLE_USER_HOME=C:\Users\3k9s\.gradle` `JAVA_TOOL_OPTIONS=-Xmx1024m` `gradlew.bat compileJava --offline`  
`BUILD SUCCESSFUL in 49s`（首次）；复跑 `BUILD SUCCESSFUL in 9s` / `compileJava UP-TO-DATE`。

**验收 6 游戏内（隔离 `r6-rcws-test`，未部署三包）**：Forge `runServer --offline` 仍缺 `srgutils-0.4.11` 缓存。改用海猴同版本隔离 gameDir（硬链 mods，只换本模组 jar）本机进游戏。证据：`docs/ai/evidence/2026-10-15-r6/`。
- 开工基线 jar `build=68c31a99fd72` 建档「新的世界」（R6Tester）。datapack `r6_place` 在玩家旁 `setblock` 地面 `radaraddon:laser_targeting_pod` + 橡木平台上旧吊舱/三站/`vs_eureka:oak_ship_helm`；`[R6Tester] R6 setup placed`（基线 `latest.log` 21:47:30）。热键栏有该物品（`placed.png`）。
- 退出后只把隔离 `mods/early-warning-1.0.0.jar` 换成 R6 `commit=28dc557c9d6e` dirty=false（SHA256 `3AD2A3963A7B16076D2998900C4ED9AAB421EBCA912F30BB1BD1A73B6D59776E`，58278980 字节）。同一存档再进：身份行 `Early Warning 1.0.0 build=28dc557c9d6e dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=2 …`；坐标仍是 `-241.55, 74.80, 92.92`；热键栏物品仍在（`r6-ingame.png`）。**日志无任何 `laser_targeting_pod` 行，无该方块的 Unknown block entity**。
- VS 船：helm 已 setblock，本机 GLFW 收不到进游戏后的 SendInput，未能右键组装。6c「在 VS 船上」未完成。
- 6a 创造栏搜索隐藏、6b 悬停新名/tooltip、6d `[R6] rcws container title=`、6e 挂架进镜、6f 英文名：**运行待验**（进游戏后键鼠注入无效，无法开关创造栏/开容器/切语言）。基线创造栏：`after-e3.png`（预警机 7/9）。

**merge-tree**（开工时 vs 当时整合线）：树 `0a9b7cbda2dba5146be68fd7aff38f4c27741a29`，无文字冲突。现头已含本提交。

**用户**：本卡 jar **不要**拷进三包、无需为 R6 重启海猴。6a/b/d/e/f 与 VS 组装需人手在隔离档或下次整合部署后点一次。

2026-10-16 Grok 4.6：三包已覆盖含 R6 的 `03d7cca` SHA `B1915CB3…`。6a/b/d/e/f **运行待验**。

## 7 风险与未知
- **界面标题统一要 UI-002 配合**：`RcwsStationScreen.java:389` 在 UI-002 的范围里，本卡不改。要让玩家在界面上看到统一后的名字，UI-002 标题栏的"站全名"应该画 `this.title`（本卡 C 节之后它就是方块名），不要再写死字面量。这一点需要在 UI-002 卡上补一句（用户或写卡人定）；在那之前，界面上仍显示旧的写死标题。
- JEI 一类的配方查看器可能照样列出旧遥控站（本模组没有 JEI 插件；JEI 默认列出全部注册物品，未核实），本卡不处理。
- 玩家背包和箱子里已有的旧遥控站会直接显示新名字，这是预期。
- 吊舱名沿用"轻型机炮吊舱"，用户口头叫它"机炮吊舱"。如果要改成"机炮吊舱"，只改表 A 一格（用户定）。
- N1 也在 EW-01 之后改这两个语言文件。两卡改的行不相邻，文字冲突的可能小，合并顺序不限。
- 验收 6c 必须用开工基线（不是 R6 分支）的 jar 建档，否则不算旧档验证。
**已定（用户 2026-10-15 同意写卡人建议）**：
- 吊舱名保留"轻型机炮吊舱"，不改成"机炮吊舱"。
- JEI 里是否隐藏旧遥控站不在本卡范围。
- 界面标题显示统一名字，需要 [UI-002](2026-10-15-ui002-rcws-screen.md) 补一句"标题栏画 `this.title`"；本卡不改 UI-002 的文件，由 UI-002 的写卡人补。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：修后开工，不复审**（[记录](../reviews/2026-10-15-cards-ew09-ew07-ew14-r6-ew12-fable.md)）。注册行号、语言值、创造栏 `hidden/add` 路径、`RcwsStationOpener` 三处，全部核实；设计 B/C 最小正确。一处必改：验收 3 的命令永远不为空——`grep '^[-+] ' | sed 's/:.*//'` 之后，同一个键的 `-` 行和 `+` 行带着不同符号，`uniq -u` 消不掉（样本实测输出 `+ "a.b"` 与 `- "a.b"` 两行）。改成 `sed 's/^[-+]//; s/:.*//' | sort | uniq -u`，值改键不改时为空、键增删时列出。另记：UI-002 `286340d` 的 `RcwsStationScreen.java:649` 仍写死三个旧标题，没画 `this.title`，第 7 段说的"UI-002 补一句"尚未落实，验收 6d 暂时只能靠调试输出看。

**作者改字 2026-10-15（Opus 5.5）**：验收 3 的命令改为先去 `+`/`-` 再 `sort | uniq -u`。另记：UI-002 已合进整合线，但 `RcwsStationScreen.java:649` 仍写死三个旧标题、没画 `this.title`（Fable 记录）；R6 合入后界面标题仍是旧字面量，验收 6d 只看 `this.title` 的调试输出。界面画 `this.title` 由 UI-002 后续改，已记积压清单。

**代码审查 2026-10-15 Opus 5.5（写卡人审实现）：通过，合整合线**
- 交付物：`r6-rcws-naming@28dc557` 已推送，基线 `68c31a9`；`merge-tree` 无冲突（审查者复跑）。
- 逐条验收：1 完成（审查环境实跑 `test_r6_naming.py` → `PASS 52`，键集合与基线一致 zh=1560 en=1496；执行者已演示基线 `zh_cn.json` 失败）；2 完成（两个 JSON 均可解析）；3 完成（审查者复跑新命令，输出为空）；4 完成（`RadarAddonMod` 未改）；5 完成（执行者 `compileJava --offline` 通过）；6a–6f **运行待验**（本机离线缓存缺 `srgutils-0.4.11`，`runServer/runClient` 起不来，不是本卡代码问题）。
- 代码：`hidden()` 加 `laser_targeting_pod`（注册 ID 不动，`/give` 仍可得）；`RcwsStationOpener` 三参构造，`openFromBlock` 用 `getBlock().getName()`（可翻译组件）作容器标题，旧两参构造保留。
- 低（不挡合并）：`RcwsStationOpener` 每次开界面打一行 `LOG.info("[R6] rcws container title=…")`，是为验收 6d 加的调试输出；以后改成 `debug` 或去掉卡名前缀。界面标题仍写死（UI-002，已记积压）。
