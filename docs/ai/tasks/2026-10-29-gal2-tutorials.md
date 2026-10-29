# GAL-2 呼叫电台教程续作：10-12 之后的九章 + 思索动画

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 10-29 "呼叫电台里类似 galgame 的教学……继续制作关于我们 mod 的教程，美术资源不变按照原有的继续做"
- 执行：Claude 子会话（GAL-2 执行者）；允许替代：无
- 准入：能推 GitHub；JDK 17+、python3
- 审查：主会话 Claude；专责验收：无
- 基线：`integrate-20261014@ea42f9b0`｜分支：`feat/gal-tutorials-2`（只推本分支；不合线、不开 PR、不动 main、不部署）
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无 gal/思索相关卡
- 不许碰：Registry ID / NBT / SavedData（`GalSavedData` 未动）、网络包（未动）、美术资源文件（未新增/未修改）

## 1 目标与玩家可见结果
右键「公司电台」（`company_hall`）→ 米露 → 「教程」→ 右侧目录多出 05–13 九章（14「以后的课」锁着）。每章：米露短句讲解 + 小测验 + 结尾「下一章 / 教程目录 / 回大厅对话 / 挂断」；右侧思索窗播放和真机同样的 GUI（假鼠标点按钮、右上角键帽显示玩家当前键位），点击进全屏，ESC 回到对话。

### 章节清单与优先级（玩家最常用、最易搞错在前）
| 目录 | 剧本 id | 思索 id | 内容（易错点） | 真机界面画家 |
|---|---|---|---|---|
| 05 | `tutorial_tracks` | `lesson:tracks` | 履带：无按键全靠 Create 转速差；自动档 6/4 档；功率重量比；液气悬挂只有红石+潜行点顶面；扳手外形/平衡肘；断带下车按住扳手修 | `LessonTrackHudPainter`（`TrackDriveFx.overlay`+`TrackRepairClient.overlay`） |
| 06 | `tutorial_gear` | `lesson:gear` | 起落架红石四面；**收放/刹车键只在机载雷达头显开着时生效**；承重不收 | `LessonHudScopePainter`（`HudRadarScope` 按钮行）+`LessonAirRadarPainter` |
| 07 | `tutorial_air_radar` | `lesson:air_radar` | 飞机须组装成 VS 船才找得到碟；ANT 96 格/远程 10 km；TWS/SCR/STT/HMS；锁定后 SLEW AUTO、丢 4.5 s 断锁；HMD 与按键；光电头瞄 | `LessonAirRadarPainter`（`AirborneRadarScreen` 640×380）+ ANT 页复用 `LessonAntennaPainter` |
| 08 | `tutorial_eo_pod` | `lesson:eo_tgp` | 进出吊舱（12/96 格、T、接管）、F/G/N/L/M/P、5 km | `LessonEoPainter`（`EoTgpLayout`+`EoTgpText`，提示行取 `EoKeys` 当前键） |
| 09 | `tutorial_carrier` | `lesson:carrier` | 弹射轨道 8–128 格、绑定 512 m/30 s、挂钩 1.5/1/2 m/s、\\ 键、末速 40–80、5 g/20 MN；阻拦索 8–64 格、尾钩 - 键、TRAP/BOLT、透镜 7×3 | `LessonEmalsPainter`（`EmalsControllerScreen` 320×206）+ HUD 弹射/尾钩钮 |
| 10 | `tutorial_ecs` | `lesson:ecs2` | ECS-2：电源、天线页一键绑定、武器页 3 区块同船、四模式、方案卡、\\ 全部确认、准则页「近防打敌舰」 | `LessonEcsPainter`（真机 `EcsLayout` 640×400 + `EcsUi`，准则取 `new EcsDoctrine()` 默认值） |
| 11 | `tutorial_ship_ai` | `lesson:ship_ai` | 主人/OP、400 m 巡逻、命令/规则/半径 100–5000、跟随槽位、真 CBC 炮、IFF 与「打无IFF」、认领 | `LessonShipCorePainter`（`ShipCoreScreen` 300×214，`ShipOrder/ShipRoe/ShipMode.label`） |
| 12 | `tutorial_tel` | `lesson:tel` | 朝上/贴墙、短按组装、二级只连朝向面不粘强力胶、≤5 级、设定界面、炮手位任意 Create 座椅、O 键、4 tick 一发 | `LessonTelPainter`（`OrdinanceTelScreen` 248×168） |
| 13 | `tutorial_misc` | `lesson:naval_misc` | 巨炮 3×3 截面/兼容模式、弹种；战斗机登机梯操作；`/vote shiptp 船名` | 无 GUI（只有场景） |
| 14 | `tutorial_console` | `lesson:radar_console` | PL-008 雷达操作台入门（主会话 10-29 追加）：说明书→搜索员席一键摆放→坐下→PWR/TX→看琥珀 PPI；RANGE 6 档、TWS 扇区手轮；不接线=关；修复/设为完好/只接线/布局记录 | `LessonConsoleManualPainter`（`ConsoleManualScreen` 268×224 琥珀）+ `LessonConsoleSeatPainter`（坐席视角示意：部件位置/铭牌照 `search_operator.json`，琥珀 PPI 照 `PpiPalette.AMBER`） |

| 15 | `tutorial_sonar` | `lesson:sonar_torpedo` | 被动 750 m / 12° 水听器、主动 1500 m + 400 m 海底、M 切换、点击锁定 / 16 次丢锁；制导鱼雷管 9 发、**红石常开每 1.5 s 一条直到打空**、锁来源 本船→96 格→途中 256 格；直航管上升沿一次 | `LessonSonarPainter`（`SonarScreen` 360×280 自适应布局、同色） |
| 16 | `tutorial_array` | `lesson:fixed_array` | 面板/直边/切角/核心拼阵面、吸边与潜行、错开一格；阵面设置字段与限值、复制/粘贴、启用/展开；只由机载雷达控制台驱动（同船 48 格自动，别处 ANT 绑），±60° | `LessonArrayPainter`（`ArrayScreen` 310×234）+ `LessonAirRadarPainter` ANT 页 |
| 17 | `tutorial_heavy` | `lesson:heavy_bombs` | 空挂架手持装弹、任意红石投放、头显 BOMB/PEN 与 , / N / X、GBU-57 GPS/激光且入土停修；机炮吊舱弹药箱 100 发、炮镜绑定后放地上右键、按住左键、需 CBC | `LessonHudScopePainter`（无新界面） |

15–17 为用户 10-29"继续做其他的"追加（原第 14 行"以后的课"）；目录末行改为"等新内容"，锁着。PL-008 雷达操作台、地面 AI 坦克不在整合线上，未写。

## 2 已证事实（文件:行号）
- 入口：`CompanyHallScreen.java:152,1032` 播 `welcome`；`welcome` 选「教程」→ `@tutorial_hub`；目录 `GalTutorialToc` 只被 `GalPlayScreen` 用（`tocRail()` 对 `tutorial*` 剧本显示右栏，行高 56、滚轮滑）。内置剧本必须在 `GalOps.BUILTIN_IDS`，从 `/data/radaraddon/gal/<id>.json` 读。
- 剧本限制：`GalScript.MAX_NODES=48`、`MAX_CHOICES=8`，text≤800、media≤40；`GalOps.ID=^[a-z][a-z0-9_]{0,23}$`、`MAX_JSON=16000`；立绘键 `GalPortraits.IDS`。
- 思索：`LessonLibrary.get` → `LessonGear.get`；`LessonPlayer.applyCmd` 驱动画家状态；`LessonConsolePainter.paint` 按 `p.gui` 选画家；`target()/focus()` 只认老四课的命令名。
- 履带（`vehicle/wheel/`）：无 KeyMapping；`TrackBlock.java:14` 内侧面红石刹车、顶面液气；`TrackHydroClicks` 潜行空手点顶面 ±25%；`TrackGearbox.FORWARD=6, REVERSE=4, SHIFT_SECONDS=0.25, HOLD_SECONDS=2`；`TrackBlockEntity.java:89-92` 修 8 s/拼接 16 s/接回 6 m/≤0.3 m/s/保留 600 tick；`TrackRepairClient` 下车+扳手+按住右键。TR-3 的悬挂界面与小键盘键已被 TR-6 删除（卡上旧描述过时）。
- 起落架：`WheelBlockEntityBase.java:330-334` 前收/后刹/左右转向；键 `KeyBindings.HUD_GEAR=' HUD_BRAKE=` HUD_PARK_BRAKE== HUD_CATAPULT=\ HUD_TAILHOOK=-`，只在机载雷达 HUD 激活时处理（`HeadTrackRenderer` 391-404）；`HudRadarScope.java:586-640` 按钮行；`radaraddon.gear.hud_wow` 承重不收；`WheelKind.java:16` 前轮 60°、不刹。
- 弹射/阻拦：`CatapultTuning.MIN_TRACK=8 MAX_TRACK=128 BRAKE_ZONE=3 HOOK_RANGE=1.5 HOOK_LATERAL=1 HOOK_SPEED=2`；`EmalsControllerBlockEntity.MAX_BIND_DISTANCE=512`；`EmalsTrackBlock.use` 空手右键轨道只做绑定（**护目镜文案「末速（空手右键调）」是错的，本卡改成「控制台 V−/V+ 或 HUD 的 V 钮调」，中英都改**）；`ArrestTuning.MIN_SPAN=8 MAX_SPAN=64 CATCH_MIN_SPEED=10 PART_RESET_SECONDS=20`。
- 机载雷达：`AirborneRadarScreen.init` 底栏顺序 PWR/模式/2/4/8/ANT/CH/BIND/AUTO/HMD/REJ/EO/制导/ARM/格式；`AntennaIndex.java:214` 同舰 96、`REMOTE_RANGE=10000`，ship id 0（未组装）不自动挑碟；`AirborneScanCue.LOST_LOCK_TICKS=90`；`EoHeadAimRules` 3–400 格。
- 光电：`EoKeys` F/G/L/N/V/[/]/P/X/M/I/.（键名硬编码中文）；`OpticalTuning.ACQUIRE_RANGE=5000`（旧 `LessonGear.eoPod` 文案写 2048，过时，未改老课）；`LaserTargetingPodBlockEntity.java:74-75` 12/96 格。
- ECS-2：`MissileWarningScreen` 页签/模式/底栏/天线页字样；`EcsArmory.SCAN_CHUNK_R=3`；`EcsDoctrine` 默认标准预设、`ciwsAlwaysAuto=true`；`Ecs2Keys.CONFIRM_ALL=\`。en_us 原来缺 `block.radaraddon.missile_warning`（本卡补上）。
- 舰船 AI 核心：SH-3 已合入整合线（`3276c0d3` 是基线祖先）；`ShipCoreBlockEntity.RADIUS_DEFAULT=400 MIN=100 MAX=5000`；`ShipCoreScreen` 布局；跟随槽位 260/220 m 见 SH-3 卡第 4 段 5b。
- 转台：`OrdinanceTelScreen` 字样；`OrdinanceTelNestOps.MAX_LEVELS=5`；`OrdinanceTelGunner.FIRE_GAP=4`；`KeyBindings.TEL_GUNNER=O`。
- 声纳/鱼雷：`SonarBlockEntity` ACTIVE_RANGE 1500 / PASSIVE_RANGE 750 / HYDROPHONE_HALF_ANGLE 12 / TERRAIN_RANGE 400 / AMBIENT_HEAR_RANGE 128 / LOCK_MISS_MAX 16；`SonarScreen` M 键硬编码；`TorpedoOps.FIRE_INTERVAL=30`、导弹管 ticker 每 tick 判红石>0（**不是一脉冲一发**）；`SonarHoming.SEARCH_RANGE=96`、途中 256；`T` 标记只在墙屏 PPI（`SonarPpiPainter`），声纳界面没有。固定相控阵：`ArrayScreen`、`ArrayPose` 限值、`AntennaIndex` 机载 48 格自动挑、`AesaArrayBlockEntity.FOV_HALF=60`、爱国者展开 40 tick。重磅炸弹：`HeavyBombLoading`、`HeavyBombRackBlock` 红石投放、`LaserPodRackScan` BOMB/PEN、威力 32·∛(装药/306)。机炮吊舱：`RcwsStationBlockEntity.CANNON_BOX=100`、炮镜绑定流程；`HUD_GUN`(U) 现已不进吊舱（死键，未改）；`ammobox_1` 原缺英文名（本卡补 "Autocannon Ammo Box"）。
- 雷达操作台（整合线 `f793fb8e` 合入后）：TK-007 §4.4/§5/§17、`docs/ai/tasks/2026-10-29-pl008-d6-template.md` 第 6 段游戏验收；`ConsoleManualScreen` 字样全走 `console.manual.*`/`console.template.search_operator*`；模板 40 部件/32 线/2 椅；`RadarSetState.RANGE_STEPS={75,500,1500,3500,5000,9000}`、`WARM_UP_TOTAL=60`（3 s）；席位贴近键 `ConsoleSeatClient.ZOOM=Z`；未绑天线自动挑：同船 96、陆上 `AntennaIndex.MAX_BIND_BLOCKS=48`；不接线的 IN 端口=关；路网 RD-1 为战役自动生成，不开章节。
- 巨炮：`message.radaraddon.naval_hull.blocked/thin`；登机梯 `item.radaraddon.boarding_ladder.tip1-3`；`VoteOps.SHIPTP_COOLDOWN_MS=2 min`，传到头顶 20 格、重名取最近、船坞区拒绝。

## 3 设计（定死）
- 剧本：9 个新 JSON（格式、字段、语气同老四课；`n_ok` 与带思索的第一节点 `flag set tutorial_<x>_done`），`GalOps.BUILTIN_IDS` 追加；`GalTutorialToc` 改成数组（14 行，最后一行无剧本即锁）；hub/welcome 文案「四章」→「十三章」。
- 思索：新顶层类 `LessonStage`（搭台/放方块/拍子）、`LessonGal2Ground`（tracks/gear/carrier/tel/naval_misc）、`LessonGal2Fleet`（air_radar/eo_tgp/ecs2/ship_ai），`LessonLibrary.get` 在 `LessonGear` 之前查这两个。
- 画家状态：`LessonPlayer.vals`（cue 的 cmd 用 `;` 分多条，`k=v` 写入，其余照旧 `applyCmd`），`rewind()` 清空；`LessonCue.withCursor/withView`。8 个画家 + `LessonUiKit`（照抄 DdiSoftKey / StyledButton / PrimaryButton / 原版 Button / EcsButton / HUD 钮外观；文字走 `I18n`；右上键帽读玩家当前 KeyMapping），`LessonConsolePainter` 按 `gal2Kind` 分发并预热。
- 美术：只用现有立绘/表情/背景/UI；场景方块用原版和本模组已有方块，缺模组时退回铁块（同老课）。
- 明确不做：改网络/NBT/注册、改老四课内容、PL-008 与地面 AI 坦克、声纳等第 14 行。

## 4 验收（不许删改；要改先在卡上申请）
1. `python tools/ai/test_gal_tutorials.py` 全过：剧本 JSON 合法、id/文件/BUILTIN/ID 正则一致、next/choices 指向存在、所有节点从首节点可达、立绘键存在、cmd 只有 flag、长度限制；`lesson:` 全部注册；welcome→hub、目录每行剧本/思索存在、九章都能回目录并给出下一章；场景 gui 有画家、cmd 合法、`at()` 落点存在、键帽键存在、拍子递增、画家用到的语言键中英都有；教的默认键位与数值和源码常量一致；20 个变异全部被杀。
2. 老测试不回归：`workspace.py check` 退出 0。
3. 编译：改动/新增的 Java 用 Forge 1.20.1-47.2.0 官方映射类路径 javac，对比基线新增 0 错（见第 6 段）。
4. 游戏内（交整合卡，运行待验），对 05–13 每章：
   - a 右键公司电台 → 米露 →「教程」→ 右侧目录滚到该章，悬停时右窗换成该章思索预览；点进去，对话从首节点开始，标签显示「本章」。
   - b 右窗思索自动播放：方块按拍子出现、镜头转动；带界面的拍子右侧出现与真机一致的界面（字样、按钮位置），假鼠标点到对应按钮，右上角键帽显示**自己当前绑定**的键。
   - c 点思索窗进全屏 `LessonScreen`：空格暂停、R 重播、拖动旋转/滚轮缩放可用；ESC 回到 GAL 对话，节点不丢。
   - d 小测验：选错回到对应讲解节点；选对显示「对。……」并到结尾；结尾「下一章」进入下一章，「教程目录」回 hub，「回大厅对话」回 welcome。
   - e 退出重进后已完成章节的旗标还在（`flag set tutorial_<x>_done`）。
   - f 英文客户端：界面字样走 en_us（ECS 方块名不再是原始键）。
   - g 第 14 章：创造模式按思索做一遍——说明书右键核心→「摆放模板」得到 14 块/40 部件/32 线；坐椅子 3 s 后 PPI 有回波；旋 RANGE、扳 TWS、转 SECTOR/WIDTH 与教程一致；炸掉一块竖板后「修复」补回。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见第 6 段
- [x] 编译通过：见第 6 段（Forge 类路径 javac，本卡 18 个文件 0 错）
- [x] 相关测试全跑：见第 6 段
- [x] 回归测试在旧代码上失败：基线没有九个剧本与 `LessonGal2*`，`test_gal_tutorials.py` 在基线上第 1/3 条即失败（见第 6 段）
- [x] 无吞异常；无新增静态状态（画家只读 `LessonPlayer`）
- [x] 协议 / 存档键 / 注册 ID：未改；语言文件只加 1 键、改 1 处错误提示
- [x] 与整合线冲突文件：基于 `ea42f9b0`，`GalOps/GalTutorialToc/LessonLibrary/LessonPlayer/LessonCue/LessonConsolePainter` 是本卡独占改动
- [x] 没有违反顶层类约束（全部新类顶层、无内部 record）；画家不引用真机 Screen 类

## 6 结果（执行者填）
- 提交：`ef65c55c`（九章剧本 + 8 画家 + 场景 + 测试 + 语言）、`6eca112b`（卡/交接/测试基线容错），本条结果见最新提交。
- 测试：`test_gal_tutorials.py` 树上 0 失败、变异 20/20 杀死；`workspace.py check` exit 0。
- 编译：本机无 `libs/`（Create/VS/CBC/TAOV 等），用临时 ForgeGradle 工程取 Forge 1.20.1-47.2.0 官方映射 + mixin/joml 类路径，`javac --release 17 -proc:none -sourcepath src/main/java -implicit:none` 编改动 6 个 + 新增 12 个文件：本卡文件 **0 错**；全树传递错误 1539 条全部在缺外部 jar 的类里，基线 `ea42f9b0` 编同一组改动文件也是 1539 条，**新增 0 错**。注入两处错误（EcsUi.lamp 少参、withCursor 少参）javac 均报出，证明本卡文件确被归因检查。未跑 `reobfJar`（无 libs，且本卡不部署）。
- 网页示意（履带、机载雷达）照源码重画后发现并修了 3 处版面问题：机载 HUD 雷达框挡住屏幕中心的光电头瞄框、下排 11 个钮溢出框（`LessonHudScopePainter` 改 520×230、框右移）；履带动作栏字压到左下 HUD（`LessonTrackHudPainter` 宽 440）；目录 14 行时打开 05 之后的章节看不到本章（`GalPlayScreen.scrollTocToCurrent` 打开即滚到本章）。改后 Forge 类路径 javac 本卡文件 0 错、测试仍全过。
- 替身：思索场景与画家只做了结构检查（静态解析 + 源码常量比对），没有在无头环境里真正渲染。
- 运行待验：第 4 段 4a–f 全部。

- 10-29 主会话追加：合入 `integrate-20261014@f793fb8e`（PL-008 第一期 + RD-1，交接冲突保留整合线行、本卡行缩短到预算内），新增第 14 章「雷达操作台」（剧本 + 场景 + 2 画家），第 13 章结尾改为「下一章：雷达操作台」；测试 22/22 变异杀死，Forge 类路径 javac 本卡文件 0 错。

- 10-29 用户「继续做其他的」：新增 15 声纳·鱼雷、16 固定相控阵、17 重磅炸弹·机炮吊舱（剧本 + 场景类 `LessonGal2Extra` + 画家 `LessonSonarPainter`/`LessonArrayPainter`），14 章结尾接 15；hub/welcome 改十七章；测试 24/24 变异杀死；Forge 类路径 javac 本卡文件 0 错。游戏内同 4a–f 走一遍 15–17。

### 需美术（用现有资源顶替）
- 起落架三种、大轮起落架：方块模型 0 个元素（全靠 BER），思索里用铁栏杆+黑混凝土示意；需要可在思索里静态显示的模型或预览贴图。
- 战斗机登机梯：是实体不是方块，思索里用云杉楼梯示意。
- 机炮吊舱方块渲染为不可见，第 17 章思索没画吊舱本体（只有字幕）；挂架用现有 `rack`/`fab9000_rack` 方块。
- 雷达操作台坐席视角：思索里是 2D 示意（部件位置照模板），不是面板 BER；若要逼真需一张坐席视角参考图。
- 吊舱画面：思索里是灰度色块示意船影，不是世界渲染；如要逼真需一张吊舱画面底图（TV / 白热 / 黑热各一）。
- 舰船 AI 核心：方块是 orientable 立方体，可用；无问题。

## 7 风险与未知
- 画家与真机界面是"照抄布局"，真机以后改版需同步（测试只锁按钮 id 与语言键，不锁像素）。
- 默认键冲突（非本卡引入，只记录）：B（headtrack_lock 与 weapon_cam）、X（hud_fire 与便携防空锁定）、\\（hud_catapult 与 ECS 全部确认）；EO 与 ECS 键名是硬编码中文，英文客户端也显示中文。
- `/vote shiptp` 不校验船主（源码现状），教程只照实写用法。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
