# 高速 VS 飞机的红外捕获与雷达重新发现

分支 `fix/airborne-near-contact-display-20261209`，本次工作基线 `1b772eb747c6faa2e58024190f23eafdff333d46`。本轮由 Codex 负责候选源码和离线检查。整包封存与部署沿用项目 Windows 构建环境。

## 玩家报告与复现

玩家在第三人称高速飞行时看到目标飞机，红外圈显示“红外视场内无热源”和 `NONE S0`。另一次雷达弹在首次发现目标后丢失，再对准时只见 `SLV`。第一条表示本次挂架观测没有返回有效热源。第二条是挂架没有锁定时的从动提示，单帧不能判断当时机载雷达是否仍有回波。截图没有服务端 trace 或正在运行的 jar 指纹。

## 源码与对照

| 入口 | 修正 | 旧版 | 候选 |
| --- | --- | ---: | ---: |
| 红外挂架观测、游戏内 VS 船位和同船提示 | 同一世界、同一游戏刻读取已加载 VS 船的位置，多个观察者复用。目标离开加载集合后下一次快照清除；重新加载后可以重新捕获。 | 290/507 | 507/507 |
| 普通天线的 TWS / SCR 搜索 | 使用船体本地 +Z 转到世界的三维方向，飞机爬升与俯冲时，搜索区随之转动。用同一 ID 测水平、±32°、移出再对准，并对照独立阵面和地面天线。 | 6/16 | 16/16 |
| 挂架 HUD 的雷达锁定判定 | 画圈与锁定检查使用同一机载控制台的位置和机头方向。只有回波坐标时，用最后一包目标观测的时间计算已有的有限外推；状态包不刷新目标位置。 | 28/106 | 106/106 |
| 普通 VS 目标的空中分类 | 优先读世界包围盒，暂缺时用局部包围盒与当前姿态恢复船底。同一刻多个读取方复用恢复结果。倾斜地面载具、水面船和离地六格边界都做反例。 | 17/23 | 23/23 |

红外控制中，两机同向侧移 400 格/秒，目标始终在正前方 120 格，旧船表分别晚 4 和 6 个游戏刻。旧版两次都回 `NONE S0`，候选依次回 `WARM S100` 和 `CAPT S100`。两机改成沿机头方向以 1000 格/秒追飞并保持间距，得到相同结果。测试还有 0、200、1000 格/秒，含出圈、回圈、卸载、再次加载和异维度目标。对于同刻 8 个观察者，测试记录到一次已加载船表枚举；64 艘超距船没有触发速度读取。实机的帧时与服务器 tick 耗时仍待测量。

HUD 用例包括当前客户端有船体、仅有 2 km 目标回波、远端天线和本机控制台临时不可用。HUD 对仅有回波的目标继续使用有界外推，急转时的位置误差及玩家这两张截图中的实际雷达型号仍待实飞确认。

## 复验

在项目根目录分别运行以下脚本。前三项通过 Minecraft / VS 的边界替身驱动生产 Java 代码，第四项编译生产分类和变换方法。俯仰检查调用雷达内核。结果属于离线回归。

```text
python tools/ai/test_ir_moving_scene.py
python tools/ai/airborne_reliability_regression/pitched_scan_reentry.py
python tools/ai/aam_warmup_hud/run.py
python tools/ai/airborne_hull_height/run.py
python tools/ai/test_ir_seeker_r2.py
python tools/ai/test_aam_air_only.py
```

原有红外挂架检查通过。旧空地套件前后均 89/96。七个失败项为雷达回波的过滤接线、僚机回波入口、反辐射标记、落地解锁、旧版扫描入口、主通道协议计数和 HUD 武器选择上报，均为既有断言。当前环境缺整合包依赖和 Windows Forge 离线缓存，未生成或部署 jar。

## 实机验收

使用相同候选 jar 的客户端和服务端。对同一架已加载目标先在水平飞行中捕获，再让它出圈、重新进圈，保持相同目标 ID；另做俯冲与爬升。红外记录小圈回执，雷达同时记录座舱回波、黄框与挂架锁定。有管理权限的观察员可从已绑定头显或打开的雷达台执行 `/radar_airborne trace <目标船ID>`，在 20 秒窗口中观察服务端何时失测、再次记录回波及将目标写入包。核对安装的构建标识和飞行录像后，再判定玩家报告的现场问题是否消失。

## 12 月 9 日追加修复

本次对照基线为 `b63ec31b2c15fefa5e9b3791d798e7d604c9ac1e`。玩家在上一轮修复后仍报告高速飞行时红外圈内的飞机显示 `NONE S0`。

- 机载 13、16 号红外挂架原先显示 45° 半角，初次搜索只用 12°。现按挂架实际朝向在 45° 半角内捕获，包含 1200 格边界。已经判为空中飞机的 VS 船体，即使未识别到模组发动机也有游戏内基础热值。客户端用该挂架方块的朝向与位置绘制大圈。自机及连接部件、友机、遮挡继续参加各自的判定。
- 机载雷达从近距离搜索、头瞄选择、座舱与头显显示到挂架锁定，都移除了按最小距离排除目标的条件。相邻飞机的包围盒可以重叠，服务端按连接关系排除本机控制面。近距处理由机载查询显式启用，剧情、地面和舰载雷达继续使用各自的配置。
- 有 2 级命令权限的飞行员选中红外挂架，输入 `/radar_airborne ir`，按 X 开启预热。连续 20 秒，每秒在聊天显示样本船号、距离、所处阶段和本次请求的挂架回执。需要指定目标时用 `/radar_airborne ir <VS船ID>`，提前停止用 `/radar_airborne ir off`。当前服务器同时保留一位操作者的探针。
- 服务端 `logs/latest.log` 的 `[ir-probe]` 行还记录挂架、请求序号、已加载船数、逐级筛选计数、挂架与机头的夹角及热值。没有收到该飞行员的预热请求也会单独报出。回执字段取自服务端发送给该飞行员的数据。

### 离线回归

| 场景 | 基线 | 本次 |
| --- | ---: | ---: |
| 高速 VS 双机、35°/45° 入圈、1200/1201 格、友机和连接件 | 575/621 | 621/621 |
| 从玩家预热请求到挂架回执及诊断输出 | 新增 | 44/44 |
| 机载雷达发现、建立航迹、挂架允许锁定，加上剧情及地面雷达对照 | 301/561 | 561/561 |
| 雷达显示、候选框与点选 | 741/814 | 814/814 |
| 头瞄选择近机及与本机包围盒相交的目标 | 8/11 | 11/11 |
| 挂架预热近距与红外圈的实际朝向 | 4/14 | 14/14 |

红外边界用两种机载挂架验证。目标在 1200 格正前方，且无可识别的发动机热时，探针记录 1200m 和第一次观测的 `WARM`，连续观测可捕获同一船号。1201 格回 `NONE S0` 并标明“超出射程”。8 种机载雷达配置在 0.25 格即可对独立目标建立有效锁定。用例还覆盖 1、2、3、4、8、16、25、40 格附近的距离和相反的距离变化顺序。

运行前文的红外移动场景与挂架 HUD 脚本，再执行以下专项回放。原有 106 项雷达姿态检查和 29,952 帧 HUD 回放通过。旧空地套件保留前述 7 项既有失败，旧统一内核套件的 `fit_capture_mapping_3` 在基线及本次均失败。

```text
python tools/ai/test_ir_rack_probe.py
python tools/ai/airborne_reliability_regression/close_range_picture_control.py
python tools/ai/airborne_reliability_regression/close_scope_probe.py
python tools/ai/airborne_reliability_regression/hms_close_pick.py
```

本次未生成或部署 jar。实机验收需用项目构建环境重新打包，客户端和服务端更换同一版并重启。复飞时保留截图所示时刻前后的探针行，可把这架飞机的现场表现与上表的离线结果对照。

## 实机探针显示空中分类拒绝

本轮执行和整合由 Codex 主会话负责，另两个独立审查任务分别核对挂架方向与分类接线，源码基线为 `573bedfdc7b11f73b4972a3688bfbf8a1b189d53`。用户提交了 12 月 9 日的截图与 `latest.log`。相关原始日志已摘录在 [probe.log](../evidence/ir-classification-20261209/probe.log)。

目标 #7 的 40 条服务端探针中，13 条在 99–821 米、轴线夹角 0.37–30.47° 时被空中分类拒绝，27 条的角度为 53.73–164.73°，处于扫描圈外。所有记录的搜索半角均为 45°、挂架与机头夹角均为 0°。以下三行均有有效的预热请求与 `NONE S0` 回执。

| 日志时间 | 距离 | 夹角 | 服务端结果 |
| --- | ---: | ---: | --- |
| 14:35:54.632 | 186 米 | 10.27° | 空中分类未通过 |
| 14:37:17.437 | 773 米 | 0.37° | 空中分类未通过 |
| 14:37:24.434 | 495 米 | 5.58° | 空中分类未通过 |

14:38:27 的 TAOV 回池日志确认 #7 是 `noxes-FOX3`。游戏日志记录的依赖为 TAOV 0.7.21，仓库内该蓝图的 `vehicleType` 为 `taov_core:aircraft`，NBT 含 `ai_flight` 与 `ai_air`。本次核对了已有 TAOV 0.7.21 源码档案，该版本的 `/cai spawn` 从默认黑板创建单位，仅写入名称和命名空间，留下 `taov_core:ship` 类型。旧分类把该非空类型直接当成地面或水面目标。源代码见 [默认黑板](https://github.com/shuixingyun806201590-collab/radaraddon/blob/36b8bfeab652ae9c6427ce4d2d2d989962125d71/docs/ai/reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/data/battles/AIVehicleBlackboard.java#L152) 和 [生成入口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/36b8bfeab652ae9c6427ce4d2d2d989962125d71/docs/ai/reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/commands/AIServerCommands.java#L121)。

现有日志能确定拒绝发生在空中分类，并确认这架飞机的身份。#7 的实际黑板值和最初使用的生成入口需要新版诊断补齐。已发现的默认类型路径在离线回放中能复现同类拒绝。

### 修改与验证

- `TaovAllyIff` 复用现有 `TaovAirFlightBridge.flightFacing`，从该船已登记的 AI 网络读取真实飞行控制器。飞控身份进入原有同世界、同游戏刻缓存，供 `AirTargetCheck` 优先确认飞机。该路径处理已生成的船体，并补上 TAOV 原生的 `taov_core:bomber` 类型。
- 原生 TAOV 反射调用回归在基线为 15/25，本次为 25/25。检查包括默认船舶类型与真实飞控同时存在、同船 ID 换附件、下一刻移除控制器、切换世界和无黑板飞机。同一游戏刻重复读取只枚举一次，接口调用使用 TAOV 0.7.21 已核对的签名。
- 探针回放现在编译实际 `AirTargetCheck`、`AirTargetRule` 和高度判定方法，通过玩家预热请求执行到挂架回执。103 项通过，包含日志中全部 13 组圈内距离与角度。默认船舶类型加飞控时，两次连续观测进入 `CAPT`。无飞控的船舶类型会收到分类拒绝，普通低空船体的诊断输出实际船底和地表高度。
- 新版探针记录同一次分类使用的来源、原始 TAOV 类型、战役类型、船底高度、地表高度和地形是否已加载。聊天显示简短拒绝来源，完整数据仍写在 `[ir-probe]` 行。

原有红外移动场景 621/621、船底高度 23/23 通过，旧空地套件为前述 89/96。新专项可在仓库根目录运行。

```text
python tools/ai/taov_air_identity/run.py
python tools/ai/test_ir_rack_probe.py
python tools/ai/test_ir_moving_scene.py
python tools/ai/airborne_hull_height/run.py
```

本轮完成源码与离线回放，整包 Forge 构建、jar 部署和用户实机复飞仍待项目构建环境执行。现有运行日志的构建字段为 `build=unknown`，后续打包应记录实际提交。新的探针命令仍为 `/radar_airborne ir`，也可用 `/radar_airborne ir 7` 固定本次目标船号，若目标已回池重生应使用它的新船号。


## 固定玩家 VS 载具已锁定但未命中

本轮继续同一授权修复，基线 `b95fe83c5b5660f49924a1ab269a9a5f7dbbf935`。主会话整合并提交，三个独立任务分别核对机载红外交接、箭弹方向日志和静止 VS 命中入口。生产范围为 `IrSeekerSpec`、`IrSceneScan`、`IrSeekerFlight`、`IrSeekerState` 和 `IrSeekerStore`，以及 `IrFlightDiagnostics`、诊断状态类、`IrShotTrace`、`RackVsLaunch` 和 `MissileGuidanceSystem.explodeNow` 的只读日志接线。整包构建负责人仍为项目 Windows 构建环境。

已查技术索引并沿用 [TK-012](../../../工作经验/tech/TK-012-own-ship-guard.md) 的本舰保护约束。红外船体引信继续经过 `fuzeTargetOk`，不靠扩大爆炸范围或取消本机保护解决脱锁；冻结状态没有被当成禁止命中的条件。另沿用 [红外排错经验](../../../工作经验/lessons/ir-ai-vehicle-capture.md)，实际缺少逐发状态时保留现场原因的不确定性。

### 现场证据与已复现问题

用户补充最后一发可能锁定了固定在空中的玩家 VS 飞行载具，发射后没有命中；随后说明可见轨迹是朝目标飞，但从旁边擦过或绕圈。[两次发射原始摘录](../evidence/ir-flight-handoff-20261209/launch.log)对应 14:38:52 的实体 5657 和 14:39:50 的实体 5856，均为 `closemissile_2tanshe`，发射船号 119。后一个船号属于发射平台，不代表目标。旧日志只记录离架及第一刻自由落体，没有那发的目标船号、在飞热源、近炸或损伤结果，不能确认 5856 的具体失效阶段。

源码与负对照确认两个独立的交接缺口。

1. 挂架 13/16 已使用 45° 搜索、1200 米范围、0.10 门限及空中 VS 机体基础热，在飞近距空空弹仍使用旧 `AAM` 的 12°、0.37 门限，而且不保留基础热。一个没有登记引擎热源的静止玩家飞机，可以被挂架捕获，第一次在飞扫描却没有足够热度生成 `TRACK`。此时还没有 `trackPoint`，记忆状态也不能按目标转向。
2. 挂架和热场采用当前游戏刻的 `IrSceneShips`，在飞初始船位仍采用普通 `VsShipCache`。高速目标已经移动时，初始光轴可能指向旧位置。VS 提示现复用当前已加载位置，战役 contact 的原路径保留。

修复为机载纯红外弹选择兼容的 `AIRCRAFT_FLIGHT`，与挂架共用锁定参数来源；显式 `aircraftHullHeat` 随速度倍率产生的规格副本保留。实际目标仍经过距离、空中分类、视场及可见性观测。机载基础热和本机附属结构排除延续到弹上。舰载、单兵、双模的原规格及引信算法保留。

### 方向与命中核对

`Closemissile2tansheEntity` 继承 `AbstractArrow`，实际姿态写入和渲染采用箭弹角度约定。旧 `RackVsLaunch.lookFromRot` 日志却按普通实体的视线公式把 X/Y 取负。修正仅改变诊断读取，原两条日志的方向点积由 -0.7844 / 0.9095 回到约 1。导引使用实际速度构造弹体方向，该日志错误不能解释未命中。

固定 VS 引信回归编译执行真实 `fuzeShip`、`sweptClosest`、`boxDistance`、`ShipAimContact.raycast/sweep/placeAtDirectContact` 和 `ShipHullRange`。已加载船、方块射线边界与引爆记录由夹具提供。30 格/tick 跨过静止船、壳外 4 格近炸、两次导引头采样之间掠过、记忆状态保留目标均通过；离壳 18 格、本机、未加载目标不会产生假命中。这里验证的是生产 Java 路径与几何边界，未验证真实 VS 世界中的伤害结算。

### 新版逐发诊断

携带发射 `shot` 编号的红外弹自动输出服务端 INFO `[ir-flight]`。记录首次状态、状态或目标变化及每 20 tick 的样本，每发过程最多 32 行。记录原发射提示、当前热源、引信目标、观测距离及其年龄、速度、光轴与速度夹角、最近船壳距离。未知与缓存值显式标记，不为日志额外扫描船或地形。

近炸分支再保留一条 `stage=fuze_trigger`，写明 `direct_voxel`、`swept_hull`、`hull_radius`、`closest_pass` 等路径及该路径已有的距离。`MissileGuidanceSystem.explodeNow` 返回后记录 `stage=end` 的原有 `terminalStarted` 标记和实体存活/移除状态。仍存活且没有终止标记时，仅记录受过程额度限制的 `declined_attempt`，允许后续真正终止另记一条。终止标记表示原事件已经开始，不证明目标已受损；没有走该入口的原生爆炸不由这个回调推断。常规 trail 和逻辑弹入口可能在进入导引头前就因自由落体或哑弹返回，因此当前 `waiting` 记录不保证覆盖整个发射等待阶段。缺少 `end` 不能被当成没有发生任何原生碰撞的证据。总上限为 32 条过程加一次触发、一次终止。`radaraddon_ir_diag_*` NBT 键只用于诊断，不参加飞行判定；纯值缓存有上限，卸载和停服清理。

### 复验结果与交付边界

| 检查 | 基线 | 本轮 |
| --- | ---: | ---: |
| 挂架捕获→实际 `PendingPgBind`→完整在飞扫描/逻辑/NBT 存取 | 664/799 | 799/799 |
| 固定 VS 的生产引信与船壳入口 | 原逻辑 8/8 | 8/8 |
| 生产姿态写入与方向日志反解 | 6/17 | 17/17 |
| 逐发诊断、限额、清理和真实 MGS 引爆回调 | 新增 | 77/77 |
| 末段观测世界点、状态恢复、真实 legacy 飞行闭环 | 715/744（隔离坐标修改） | 744/744 |

交接回放包含挂架 13/16、475/1200 米、0/35/44°、速度倍率 1/2.5 的 24 组静止目标。基线的全部 24 组首帧都没有 `TRACK`，候选全部进入实际转向调用。还覆盖目标速度 0/200/500 格/秒、旧缓存偏离 28°、短记忆恢复、卸载/遮挡/落地/超距后的失锁和再次捕获，及 1200.01 米或卸载目标不能凭旧 cue 建立热锁。运动与碰撞边界使用替身，不将该回放当作实机命中证据。

```text
python tools/ai/test_ir_flight_handoff.py
python tools/ai/test_ir_terminal_observation.py
python tools/ai/test_ir_static_vs_fuze.py
python tools/ai/aam_orientation/run.py
python tools/ai/ir_flight_diagnostics/run.py
```

原有红外移动场景 621/621、挂架请求探针 103/103 在本轮生产规格下通过。当前执行环境仍缺 Forge 整合包依赖和项目 Windows 构建环境，未执行完整 `reobfJar --offline` 封存，也未部署或宣称游戏内已经命中。下一次使用同一候选 jar 的客户端和服务端，复测该固定玩家 VS 与高速目标；以同一 `shot` 的观测、触发、终止记录及实际损伤对应确认结果。

本次尝试 `python tools/ai/workspace.py check`。综合检查未通过：局部源码检出缺少大量无关文档、`check_ai_sense_guard.py` 和 DH jar，原交接文档为 13,406 字节，已超过既有 10 KiB 限制。本轮没有改动交接。新增经验 3,886 字节、经验索引 8,189 字节，新增文档链接单独核对；不把局部检查写成全仓通过。


### 用户补充擦过或绕圈后的末段坐标修复

继续检查真实导引输入，确认 `TRACK` 在两次扫描之间用“当前弹体位置 + 旧观测方向 × 旧观测距离”重建世界目标点。旧方向和距离属于上一采样原点，当前原点却已随弹体移动，因此固定目标点也被错误平移。该计算位于普通实体与 managed 指令分流之前，两条路径均会收到错误目标点。

每次实际 TRACK 现单独保存世界观测点 `samplePoint`，后续 tick 只按已观测目标速度外推。原有非诱饵目标的 `trackPoint/trackAt` 继续负责 MEMORY 与引信关联；新的世界点不授予锁定、目标身份或引信资格。诱饵保留其实际观测点，但不会因新字段获得 MEMORY 目标或船体引信。新增 `radaraddon_irs_spx/spy/spz` 为可选存取字段；三键不完整、数值非有限或旧状态没有该字段时，使用前真实重扫，不能把旧相对向量重新挂到当前弹体位置。

[候选输出](../evidence/ir-flight-handoff-20261209/terminal-positive.log)和[隔离负对照](../evidence/ir-flight-handoff-20261209/terminal-negative.log)分别为 744/744、715/744。负对照只还原 `IrSeekerFlight`、`IrSeekerState`、`IrSeekerStore` 的这项坐标修改，保留前面的机载热场接续与诊断修改；两个版本使用相同的测试、初态、UUID 顺序与预算相位。覆盖静止/运动目标的非采样瞄点、真实 flare 热场、MEMORY、旧/部分/NaN NBT 和目标已卸载时的重扫。

闭环编译执行真实 PN、限 G、`MissileDynamics`、`FlightPublisher` 与 legacy 飞行积分，封存加载器用直接调用实际飞行核方法的适配器替代。12 个预设初态为 150/450 米、0/10/30°、4.7/16.5 格/tick，速度倍率 2.5、加速倍率 2。旧版非采样目标点偏差约 9.56–33 米，新版为 0；但两版的这 12 条轨迹都从目标点 0.21 米内经过，没有复现绕圈。这里证明修正了坐标误差，不能据此报告现场擦过已被唯一归因、命中率已提高或真实 VS 损伤已验证。managed 路径只验证分流前的输入，未把 legacy 结果当成刚体积分验证。

独立审查已复跑正负对照并核对旧 NBT/诱饵边界，未发现阻塞；主会话整合后的交接 799/799、末段 744/744、诊断 77/77 通过。此轮保留引信范围、转向/G 和能量参数，后续依靠同一 shot 的实际飞行记录核对用户现场。


## 红外已命中玩家载具，雷达弹仍未命中

用户最新反馈 AI 飞机打击似乎已经恢复，玩家 VS 载具由红外弹命中，雷达弹未中。继续基线 `2542193fd5dff2923e3055e47cb0cd46e4d39f5e`，主会话负责整合/审查/提交；并行责任范围分别为 RF 航迹重捕、玩家 VS 引信、逐发诊断。共享 `MissileGuidanceSystem` 按重捕、引信、诊断顺序合入；保持既有红外接续和本舰保护。

### 新日志的确定事实与边界

[本次原始摘录](../evidence/radar-player-vs-20261209/runtime-excerpt.log)来自 `latest(1).log`。16:00:40 的红外实体 2136（shot 3）连续追踪 `ship:118`，观测距离由 996.69 降至 675.18、305.43 米；16:00:44 的原生终止和破坏记录确认 `ships=[118] shipBroken=60`。118 为玩家载具的身份由用户说明；119 是发射平台。该发未经过既有 IR 诊断的 end 回调，说明不能因缺少 end 就认定未爆炸。另一发 IR 实体 1360 确认对 AI 船6造成破坏，不能把这条证据写成雷达打 AI 已经实机验证。

三枚雷达弹发射类型均为 `farmissile_1tanshe`，实体为984、1720、2015。类型映射默认远距主动雷达弹，最终枚举标签未记录。附近 PN 日志曾记录 932.61→108.14 米，但不含实体/目标船号；两次 `power=18 ships=[]` 地面爆炸也缺少源实体关联。仅凭这些记录不能判定哪枚弹因何未命中。运行包显示 `build=unknown dirty=true`，已出现新版 IR 诊断和朝向行为，但不能证明整个运行包与基线提交逐字一致。

### 源码缺口与修改

1. **玩家 VS 船体近炸。** `RadarGuidanceLink.managed` 路径以接收器观测点制导，刻意跳过 `ShipAimSelector`，没有 `ShipAimAnchor`。原 `ShipAimContact.proximityPoint` 必须有锚点；`PlayerAirFuze` 的 BAL1 分支又只接受战役 AI 飞机，玩家载具因此只剩真实撞击等原生路径。本轮在 MGS 既有 AAM、雷达种类、managed RF、已解除保险、本组船排除、未提交诱饵和观测距离 gate 内，补 `ShipAimContact.hullProximityPoint`。它使用当前世界已加载目标和最多三条、每条不超过原 5 米半径的真实碰撞射线；空包围盒和空船心不算接触。进入半径时沿用 TC-1，把爆点放在此次近接位置，原因记为 `aam_radar_hull_proximity`。不补写制导锚点/目标真值，不改 BAL1 的目标身份规则。
2. **同一目标再次捕获。** 航迹过期清除 capture 后，`runtime.seekerTarget` 仍保留旧船号；旧 `observeSeeker` 只有船号变化才申请 capture。现每次调用幂等的 `requestCapture`：活跃捕获不重置，过期后用新样本重建，仍须足够的新回波才稳定跟踪。
3. **主动导引头失测后停扫。** MGS 在没有可用预测时先于 `AamSeekerLogic` 返回，真实 RF 查询永远到不了；旧20 tick节点还会删掉接管记录。已主动工作的 ARH 现可在原有200 tick丢锁窗口内，按既有3 tick节奏向当前光轴查询；没有有效新回波仍 hold/continue，不进入制导引信。有限窗口到期正常清理。半主动、纯红外、垂发/双模、过靶、哑弹/自由落体、已被诱饵接管的情况不增加此自搜路径。零速度回退与正常导引头一致，只用已存世界发射光轴，无有效光轴不查询。

缺失锚点是本次玩家载具擦过场景的直接可复现缺口；另外两项解决此前“丢失后扫不回来”的状态机问题。原日志不能证明三次雷达发射各自触发了哪一项，修复结论不扩写为现场唯一归因。雷达弹自搜原来已经使用 `minRange=0` 和机载近距目标规则，此轮没有重新增加最小捕获距离，也没有修改转向、G、速度、爆炸威力或红外1200米规格。

### 雷达逐弹诊断与原生爆炸关联

新增 `[radar-flight]` 只对既有机载挂架标记、机载 RF 接收器来源、非 AI 的 SARH/ARH 默认输出 INFO。记录实体ID/完整UUID、最终弹种、发射提示/当前合同目标/观测目标、捕获状态、观测时间年龄、瞄点距离及引信原因。MGS 使用既有 `effective` 返回值，缺失观测明确为未知，不为探针重查场景。`resultHullDistance` 没有实际船壳测量时为 NaN，原 AABB 的 surface 提示不能冒充船壳距离。

每弹过程最多32行，20 tick或状态变化采样；引信尝试、终止、首次成功提交各保留1条，总上限35条。额度只存在 `radaraddon_rf_diag` 子项中，实体重载仍保留；没有静态实体缓存或额外清理监听。`ended` 在既有MGS引爆调用返回后读取原标记，`blast_submit` 在原生破坏服务接受/拒绝后记录；两者均不等于造成伤害。原有破坏结果行新增完整 `blastId` 与弹体 `sourceUuid`，不使用owner作源弹兜底，不改变原日志频率、破坏请求和伤害。缺少某个end回调仍不能证明没有原生爆炸。

### 独立审查修正与保留边界

审查纠正两处候选问题：零速度自搜不能用普通实体的 `getLookAngle` 反解箭弹姿态；船体引信不能用可返回离线数据的 `VsPhysics.shipById`，改为含加载和维度校验的 `loadedShipById`。诊断/新重捕检查在解析弹种前排除垂发类，避免 `AamKind.fromEntity` 对历史错误标签的清理副作用被新调用触发。

新引信保留原观测中心距离 gate，三条朝船心的有限射线不是任意不规则船体的完整扫体。大机翼距观测中心过远时仍可能不在本次近炸检查范围；没有扩大半径来掩盖这项边界。新helper对未加载/异维目标拒绝，不代表原MGS的 `unloaded_target_fallback` 等所有既有起爆分支都被移除。本轮未重写这些行为。

### 最终离线验证与交付

| 范围 | 基线与候选 | 输出 |
| --- | --- | --- |
| 真实MGS空预测入口、RF航迹与重捕 | 同一502项：基线217项失败；候选502/502 | [候选](../evidence/radar-player-vs-20261209/rf-positive.log)、[负对照](../evidence/radar-player-vs-20261209/rf-negative.log) |
| 玩家VS近炸生产分支 | 共同19项：基线16通过/3失败；候选另加11项helper边界，30/30 | [前后输出](../evidence/radar-player-vs-20261209/fuze.log) |
| 逐弹诊断、真实MGS终止/结果入口与原生源标识 | 62/62 | [诊断](../evidence/radar-player-vs-20261209/diagnostics.log) |
| 原红外挂架→在飞交接 | 799/799 | [IR交接](../evidence/radar-player-vs-20261209/ir-handoff.log) |
| 原IR诊断与真实MGS回调 | 77/77；只为新增RF调用补no-op边界 | [IR诊断](../evidence/radar-player-vs-20261209/ir-diagnostics.log) |

基线为2542193原文，负对照并未更改验收期待来接受旧bug。近炸共同失败为固定船4米、精确5米和运动船擦过；候选另验5.01米拒绝、本组船、纯IR排除、真实anchor优先、空洞、FakeLevel、异维/未加载和原gate边界。重捕用例执行实际MGS提取块→生产RadarGuidanceLink方法→真实航迹类，RF查询为确定性边界；200 tick无回波仅67次查询，随后清理，单回波不冒充稳定捕获。诊断编译执行真实 `explodeNow`、`terminalBegan` 和 `logMissileDetonate`，实际起爆由边界替身替代，验证拒绝后重试、两种原标记、仅移除、异常未返回、IR回调顺序，以及9米AABB提示不能冒充船壳测距。

复跑命令：

```text
python tools/ai/radar_seeker_reacquire/run.py
python tools/ai/test_radar_player_vs_fuze.py
python tools/ai/radar_flight_diagnostics/run.py
python tools/ai/test_ir_flight_handoff.py
python tools/ai/ir_flight_diagnostics/run.py
```

独立审查已核对真实玩家VS发射链、近炸和两处原生爆炸接点，复跑前后对照；主会话检查共享文件合入及最终诊断/IR回归。源码候选推送同一fix分支，整包构建仍需项目Windows依赖环境。没有生成、封存或部署新的jar，没有宣称已做客户端/专服实飞、固定玩家目标实际损伤或任意形状船体命中验证。后续验收用同一固定玩家载具，核对实际安装提交、`radar-flight`完整UUID、`aam_radar_hull_proximity`/原生接触及对应 `weapon-destruction` 的真实船号与破坏数。

新增经验与索引均在预算内；本轮只核新增文档链接和变更范围，不重复把已知缺依赖/超预算的局部检出 `workspace.py check` 当全仓通过。


## 再次反馈雷达未中：保持中段控制连续

用户提供 `latest(2).log` 和稳定跟踪截图，继续同一修复授权。基线为已交付的 `827aeb05efbbdceb14e423afe24da80aa520e69a`。主会话整合、验证与提交；独立任务分别负责飞行闭环、生命周期/观测单位审查、退出诊断。生产改动限 `MissileGuidanceSystem` 的调度和拒绝回转日志、`SeekerGLimit` 的清除前日志、`RadarFlightDiagnostics` 的有界事件；飞行积分、射程和引信参数未修改。

已复查 [TK-002](../../../工作经验/tech/TK-002-fleet-guidance-altitude.md)、[导弹气动经验](../../../工作经验/lessons/missile-aero-energy.md) 与 [TK-012](../../../工作经验/tech/TK-012-own-ship-guard.md)。本轮是“观测分频不能中断逐tick舵令”在机载RF路径的再次复发，故同时更新原技术卡和雷达经验，未另造任务卡。

### 现场可确定的阶段

[原始记录摘录](../evidence/radar-control-cadence-20261209/runtime-excerpt.log)保留上传文件SHA256及原行号。19:47:14发射的是实体1803、UUID `647ade47-d5b2-48f0-844b-b8ce7626b1ca`，最终类型明确为 `ARH_FOX3_FAR`；144为发射平台，118为目标。

该弹9条逐发样本的cue/current/observed目标均为118，距离1774.46→1659.44→1623.39→1594.41→1354.90→1066.54→768.82→472.29→197.77米。age25由弹上接收器开始ACQUIRING，age28进入TRACKING。最后age128仍为TRACKING，观测仅旧1 tick，实体alive=true、removed=false。其后没有同UUID的fuze/end/blast_submit，也没有用完日志额度。由此可排除“这些已记录阶段根本没有锁到118”，但不能由缺日志推断实体已消失或已经爆炸。

19:48:14的IR实体2695以 `direct_voxel` 命中118，后续 `sourceUuid=107e00e9-df2e-4d10-b764-dc87b1dcd31f` 的破坏结果为 `shipBroken=325`，不属于雷达实体1803。RF记录的 `positionError=1.72` 是观测误差字段，不是脱靶距离。运行包仍是 `build=unknown dirty=true`，新诊断证明对应路径存在，不能证明完整运行包逐字等于某个提交。

### 可复现的控制缺口与修复

原MGS中段调用 `shouldSteerThisTick`，每3 tick才进入PN/转向；其余刻调用 `FlightPublisher.hold`。hold会按当前速度方向重新生成气动指令，并没有保持上一刻PN要求的转向，重力却每刻继续作用。闭环里目标观测持续有效，旧调度仍从侧面或下方擦过；最近距超过原80米末段门槛时，一直无法进入原本逐tick更新的TERMINAL阶段。

候选先照常执行 `shouldSteerThisTick` 更新年龄和阶段，然后让已由managed RF接管的纯SARH、ARH MED/FAR legacy空空弹每tick继续执行原PN/气动控制。传感器采样保持原3 tick，无新命令缓存。IR、双模、VLS、fleet自有控制和managed刚体弹体不进入新路径；上游缺观测/LOST/本舰/过靶等早退，以及下游冷落、哑弹和每维度64枚末段预算保留。没有加第二次积分、移除重力、提高G或扩大近炸半径。

运行链审查未发现age128寿命截止，也未发现RF/IR世界位置或m/s速度来源的重复转换；实际far1为legacy原生实体，chunk-free hooks已就绪，AAM重新加入有恢复登记。现有证据不支持顺手修改生命周期或回波模型。上述控制缺口能够制造本次症状，但现有记录没有末段全轨迹，仍不把它写成1803现场唯一且已完全证实的因果链。

### 清除目标前补齐退出证据

旧路径在 `AamRecover.allow` 拒绝回转后调用 `markOvershoot`，清掉目标与合同；下刻在 `shipId==0 && overshot` 分支提前退出，位置早于所有常规sample，形成诊断盲区。

现于拒绝段清除前记录一次 `stage=control_exit reason=recover_rejected`，直接复用该判定已有的passId、世界位置/瞄点、弹速、目标速度、LOS和限制角、可用横向加速度；弹速从blocks/tick转换一次，目标速度原本已为m/s。由这些数值计算距离、闭合率和转弯半径，无额外世界或雷达查询。项目旧变量名gateG实际为m/s²，因此日志字段明确为 `availableAccelMps2`。中央 `markOvershoot` 提供 `overshoot_mark` 去重兜底，未知几何保持NaN，不用实体船坞坐标冒充世界值。

32条过程额度改为普通最多31条、首个control_exit保留1条；引信/终止/首次成功提交仍各1条，总上限35。详情与兜底合计仅一条，实体NBT持久额度不重置；AI、IR、客户端和VLS资格仍由原诊断门排除。control_exit表示原控制决策，既不是新观测，也不是爆炸或伤害证据。

### 最终验证

新增回放直接提取两版MGS调度块及当前运动分支，执行生产runtime、PN、G限制、飞行档案、WORLD_DEFAULT倍率、FlightPublisher、step guard、气动核和ColdEject数学。加入10 tick冷落、点火后发动机计数、分段推力和原生实体0.99阻力；同一组初态只隔离旧/新调度，未按候选修改G、推力或验收阈值。

| 同初态场景 | 基线调度最近距 | 候选最近距 |
| --- | ---: | ---: |
| 静止同高度目标 | 109.4612米 | 0.3123米 |
| 静止高200米目标 | 188.3720米 | 0.0681米 |
| 横向移动目标 | 166.1509米 | 0.3794米 |
| 日志附近参考点及六个偏移 | 128.4725–133.9104米 | 0.0066–0.4211米 |

旧调度10组均未进入5米几何邻域并触发过靶；候选10组均进入，且真实runtime到达TERMINAL。回放不执行VS接触或起爆，继续飞过参考点后仍可能触发原过靶保护，这不是实际弹体已命中后的运行结果。附近参考点取后来的IR爆点，并非已知RF精确船心；对应旧回放age128距离204.81米，只能与日志197.77米作量级/趋势核对，不能冒充1803逐刻复演。

独立审查纠正初版夹具的两个问题：`everyTick || shouldSteerThisTick` 的短路会漏掉阶段更新，且最早回放未包括冷发射。最终两版均调用真实阶段更新并加入冷落，前面简化回放约80米对1–2米的数字不再作为验收证据。Minecraft箭实体首拍重力和冷发射的精确先后仍为夹具边界，默认倍率也不能视为从该日志读取的实际存档配置。

| 检查 | 合并后结果 | 证据 |
| --- | --- | --- |
| 实际调度/运动闭环及LOST、空观测、类型、冷落、哑弹、预算边界 | 78项通过；10组旧/新闭环同批比较 | [正对照](../evidence/radar-control-cadence-20261209/replay-positive.log) |
| 独立旧调度按同一小于5米要求验收 | 真实exit 1，首个场景109.46米而失败 | [负对照](../evidence/radar-control-cadence-20261209/replay-negative.log) |
| 实际退出/清除接线与有界诊断 | 109项通过 | [诊断](../evidence/radar-control-cadence-20261209/diagnostics.log) |
| 原RF重新捕获与玩家VS引信 | 502/502、30/30 | [重捕](../evidence/radar-control-cadence-20261209/rf-recapture.log)、[引信](../evidence/radar-control-cadence-20261209/rf-fuze.log) |
| 原红外交接与诊断 | 799/799、77/77 | [交接](../evidence/radar-control-cadence-20261209/ir-handoff.log)、[IR诊断](../evidence/radar-control-cadence-20261209/ir-diagnostics.log) |

诊断台架编译真实 `AamRecover`，提取真实MGS拒绝段和 `SeekerGLimit.markOvershoot/isAi/overshootRad`，确认发出日志时原目标/合同尚未清除，随后按原逻辑清除并hold，详细调用和中央兜底只产生一条；还核对AI纯IR豁免及其他IR/AI原行为。世界、合同常量和hold/爆炸边界采用替身，未把接线验证冒充完整Forge集成。

```text
python tools/ai/test_radar_motion_replay.py --baseline <827aeb05源码目录>
python tools/ai/test_radar_motion_replay.py --baseline <827aeb05源码目录> --baseline-only
python tools/ai/radar_flight_diagnostics/run.py
python tools/ai/radar_seeker_reacquire/run.py
python tools/ai/test_radar_player_vs_fuze.py
python tools/ai/test_ir_flight_handoff.py
python tools/ai/ir_flight_diagnostics/run.py
```

第二条预期失败；第一条是同批前后比较，无baseline参数可只跑候选验收。独立审查复跑修正后的核心闭环并核对19个未改飞行依赖，主会话再跑最终合并候选，无阻断项。

本轮继续交付同一fix分支的源码、回归和证据，未生成、封存或部署jar。整包Forge/Windows依赖与真实VS世界仍不在当前环境，尚不能报告实机命中或损伤成功。下次用实际打包该提交的版本复测同一固定玩家载具，按完整UUID关联 `control_exit`、引信/原生接触、`blast_submit` 和最终 `weapon-destruction`；界面“稳定跟踪”单独不能作为命中验收。仅核本轮文档链接/预算，既有局部检出综合检查阻塞未伪报通过。

## 用户反馈改善后的收尾：探针、雷达捕获与太阳诱偏

用户原话：“应该修好了，把探针去掉吧”，并要求继续缩短雷达导弹锁定时间；挂架阶段不能锁太阳，仅允许目标与太阳方向持续重合几秒后被太阳诱偏。本阶段直接授权上述源码修改。远端基线为 `fix/airborne-near-contact-display-20261209@f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8`；执行与专责整合为本会话 GPT 6 Astra，各独立子会话负责探针清理、雷达捕获、红外太阳策略，交叉审查后统一交付。隔离局部检出保留远端未修改树内容，不触碰其他会话目录或整合分支。

本阶段验收项（保留原任务历史验收）：

1. 删除这轮自动逐弹飞行、挂架捕获与朝向探针及其临时状态/入口，正常火控、转向、引信与毁伤流程继续执行；原有手动通用雷达诊断与永久错误/毁伤结果保留。
2. 从真实服务端捕获和调度流程缩短锁定等待，并测量前后变化；至少保留两次独立有效回波确认，弱回波、假回波、过期观测、丢失后的重新捕获继续遵守原边界，不用HUD提前显示代替锁定。
3. 发射前太阳既不能成为锁定目标，也不能拉偏捕获光轴或抬高捕获信号。飞行中，已经跟踪的真实目标与太阳视线角差不超过2度并持续60个游戏刻后，太阳才参与原有热源竞争；分离、失去有效目标或换目标重新计时。
4. 太阳延迟使用真实游戏刻处理重复调用/采样间隔/暂停/旧状态；不能将无目标搜寻直接变成太阳捕获；正常目标、热焰弹、前后端捕获回执与近炸不因此回归。
5. 用生产Java逻辑做有区分力的正负对照，记录已通过/未运行边界；当前环境仍缺整包真实依赖，不能将专项检查写成已构建、已封存或已部署。

新增附件 `2026-12-09-1.log(1).gz` 解压为7,165行，SHA256 `fcedb68815b770daa3e49b61e1e469b49ce265b2eacad255960a8e24a6839853`，含19:50:57启动记录、`build=unknown dirty=true`；没有逐弹飞行或毁伤结果。本阶段按用户现场反馈继续，不将这个附件写成独立命中验证。

文件范围：`radar/AirborneRadarProfile` 及必要捕获/调度入口；`guidance/ir/IrSeekerLogic`、`IrSeekerState`、`IrSeekerStore`、`IrRackJudge`；各临时探针类及调用点；必要专项测试。具体差异、数值与验证结果随完成记录补充。

### 收尾实现与验收结果

**探针清理。** 删除 `RadarFlightDiagnostics`、`IrFlightDiagnostics`、`IrFlightDiagState`、`IrProbeSample`、`IrRackProbe`，清理相关调用、临时 NBT、缓存、聊天提示与 `/radar_airborne ir` 入口；同时删除逐弹朝向、PN、LOST skip-guide 和 picture sent 的自动调试输出。原正常 HUD、发射回执、PN/气动控制、逐 tick RF 转向、真实目标引信、原生爆炸及永久毁伤结果记录保留。`/radar_airborne trace/status/off` 与手动 `IrShotTrace` 保留。`AirTargetDiagnostic` 还参与实际目标分类缓存，不当成纯日志删除；`terminalBegan()` 也仍被原末段功能使用。

本卡前文的逐弹日志、control_exit 配额及其命令是以前阶段的历史证据；此阶段明确退役这些临时探针，不再将已删除的诊断脚本列为当前验收入口。原功能回归继续保留，挂架回归改名为 `test_ir_rack_handoff.py`，其断言要求无自动 INFO/聊天探针输出。

**雷达捕获。** `captureSamples` 在普通 PD、SAPFIR-23 由 3 改为 2，其余型号保持 2；只有独立且可靠的新回波能够计数。`captureMinTicks` 调整如下，但它只是证据跨度门槛，实际捕获还受原雷达回波节拍约束。

| ID | 型号 | 可靠回波数，旧→新 | 最小证据跨度，旧→新（tick） |
| --- | --- | ---: | ---: |
| 1 | 普通 PD | 3→2 | 30→15 |
| 2 | AESA | 2→2 | 10→5 |
| 3 | SAPFIR-23 | 3→2 | 30→15 |
| 4 | N001 | 2→2 | 20→10 |
| 5 | ZHUK-ME | 2→2 | 15→8 |
| 6 | BARS | 2→2 | 10→5 |
| 7 | N035 | 2→2 | 6→3 |
| 8 | N036 | 2→2 | 4→2 |

选择已有新鲜回波后，`AirborneTrackFile` 提供最多 2 个 dwell 间隔的捕获优先窗口；`AirborneRadarBlockEntity.rasterContext` 在此期间把现有 TWS 查询槽用于跟随该目标。重复申请相同目标不能延长窗口；确认、弱/干扰回波、接收器失测、来源改变、过期、解除选择会撤销优先。查询频率、查询 tick、射程、角度与回波质量门槛未改。代价是短暂占用原搜索槽，少数搜索 bar 可能延后到下一轮，不声称广域搜索完全无影响。

下表为同初态生产路径回放中，已有首次可靠回波后提交捕获申请，到服务端首次允许发射的等待。覆盖 TWS 全部槽位相位和申请延迟；按 20 TPS 换算，不包含首次发现目标、客户端 HUD/同步和网络延迟。

| 型号 | 旧版（tick） | 本次（tick） | 20 TPS 下旧→新（秒） |
| --- | ---: | ---: | ---: |
| 普通 PD | 30–39 | 19–21 | 1.50–1.95→0.95–1.05 |
| AESA | 10–39 | 9–11 | 0.50–1.95→0.45–0.55 |
| SAPFIR-23 | 39–41 | 19–21 | 1.95–2.05→0.95–1.05 |
| N001 | 29–31 | 14–16 | 1.45–1.55→0.70–0.80 |
| ZHUK-ME | 23–25 | 11–13 | 1.15–1.25→0.55–0.65 |
| BARS | 11–37 | 11–13 | 0.55–1.85→0.55–0.65 |
| N035 | 9–31 | 9–11 | 0.45–1.55→0.45–0.55 |
| N036 | 7–25 | 7–9 | 0.35–1.25→0.35–0.45 |

SCR 中 BARS、N035、N036 已达到原连续照射的独立回波节拍下限，本轮没有额外缩短；其余结果详见原始回放。738 组旧/新对照逐一核对了查询次数和完整查询 tick 序列，全部相同。

**太阳规则。** 挂架/发射前的无时钟 `step` 路径排除太阳的搜索、跟踪质心与信号统计。飞行使用新的 `stepFlight(..., gameTime)`：同一真实目标已有有效热观测、目标和太阳 LOS 夹角不超过 2°，连续满 60 个游戏刻后，太阳才可参加原热源竞争，并非到时无条件强制改锁太阳。搜寻只有太阳、尚未变成实际观测的发射提示点，以及一次很大的 dt 均不能获得资格。目标变化、分离、热度不足、失测或太阳消失会重新计时；重复 tick 不积累，超过 3 tick 的采样间隙和时钟回退使旧资格失效。3 tick 容差只兼容正常 2 tick 采样与首次错峰。

合法诱偏后可继续跟随实际观测到的太阳，但不继承真实目标的 MEMORY 点或船体引信；太阳样本失效时清除其缓存转向。资格使用 4 个可选 NBT 字段保存；缺少合法资格的旧 SUN TRACK/MEMORY 会清除太阳锁与缓存，普通目标状态照常恢复。飞行入口在缓存转向前执行资格刷新，时钟回退强制当前采样。正常热焰弹规则保持原行为，无新增世界真值查询或协议变更。

### 合并后验证与独立审查

专项执行真实生产 Java 类或直接提取的生产方法；Minecraft/VS 世界、天空、网络、推进和碰撞等外部边界按各测试说明使用夹具。下表区分最终合并复跑与独立分项验证，不作为完整 Forge/实飞证据。

| 检查 | 结果与执行范围 | 原始证据 |
| --- | --- | --- |
| 太阳纯逻辑、真实时钟、NBT | 合并后 984/984 | [sun-gate](../evidence/aam-lock-sun-20261209/sun-gate.log) |
| 真实 IR Flight→scan→logic→store 与 rack 入口 | 合并后 493/493 | [sun-flight](../evidence/aam-lock-sun-20261209/sun-flight.log) |
| 旧太阳代码按相同要求执行 | 预期 exit 1；22/984，962 项行为失败，不靠缺 API 编译失败 | [太阳负对照](../evidence/aam-lock-sun-20261209/sun-negative.log) |
| 雷达捕获时序与原门槛保护 | 合并后 11,636 条检查、738 组同初态旧/新对照通过 | [capture](../evidence/aam-lock-sun-20261209/radar-capture-positive.log) |
| 旧雷达按相同快速捕获要求执行 | 分项预期 exit 1；AESA/TWS phase 1、delay 1 等待 39 tick，超过 20 tick 要求 | [雷达负对照](../evidence/aam-lock-sun-20261209/radar-capture-negative.log) |
| 原航迹捕获/失锁、俯仰重新进入、近距扫描/发射资格 | 分项 124、16/16、561/561 | [航迹](../evidence/aam-lock-sun-20261209/radar-capture-tracks.log)、[俯仰](../evidence/aam-lock-sun-20261209/radar-capture-pitched.log)、[近距](../evidence/aam-lock-sun-20261209/radar-capture-close.log) |
| 去探针后的真实挂架/HUD/发射交接 | 合并后 199 条，无自动日志/聊天 | [rack-handoff](../evidence/aam-lock-sun-20261209/rack-handoff.log) |
| IR 飞行交接、末段观测/缓存控制 | 合并后 799/799、744/744 | [IR 交接](../evidence/aam-lock-sun-20261209/ir-handoff.log)、[IR 末段](../evidence/aam-lock-sun-20261209/ir-terminal.log) |
| RF 连续控制、玩家 VS 引信 | 合并后 48、30 条通过 | [RF 控制](../evidence/aam-lock-sun-20261209/radar-motion.log)、[RF 引信](../evidence/aam-lock-sun-20261209/radar-fuze.log) |
| 清理接线、真实 explodeNow/markOvershoot | 探针合入后 8 条通过；后续没有改这两处方法 | [cleanup](../evidence/aam-lock-sun-20261209/cleanup.log) |

独立审查先检查太阳策略，再只读审查最终合并：`IrSeekerFlight` 的时钟/资格刷新、回退重扫、`stepFlight` 与探针删除共存；`AirborneRadarBlockEntity` 的捕获优先与正常画面发送共存；生产 Java/资源没有已删探针、临时 NBT 或自动标记的残留引用；手动通用诊断入口保留。没有阻断项。最后新增两项太阳缓存保护由最终合并 493 项入口检查覆盖，未把此前 449 项的独立运行冒充最终复跑。

当前复现入口（负对照基线使用精确 `f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8`）：

```text
python tools/ai/test_ir_sun_gate.py
python tools/ai/test_ir_sun_gate.py --baseline-ref f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8
python tools/ai/test_ir_sun_flight.py
python tools/ai/test_ir_rack_handoff.py
python tools/ai/test_ir_flight_handoff.py
python tools/ai/test_ir_terminal_observation.py
python tools/ai/airborne_reliability_regression/capture_latency_probe.py --baseline-root <f2c5e68源码目录>
python tools/ai/airborne_reliability_regression/capture_latency_probe.py --baseline-root <f2c5e68源码目录> --baseline-only
python tools/ai/aam_probe_cleanup/run.py
python tools/ai/test_radar_motion_replay.py
python tools/ai/test_radar_player_vs_fuze.py
```

第二、八条预期失败。局部检出的负对照使用与远端逐字核对的对应生产文件；最终捕获回放的未改 `AirborneScanCue` 依赖已按远端 blob `d40ce189f6c0d258b599839e054fe19793c64ff4` 补齐，没有将其当成远端改动。运行并行 JVM 时个别日志出现临时 hsperfdata 文件锁警告，编译及断言正常完成。

### 交付与运行边界

本阶段交付同一 fix 分支的源码、专项回归及证据。完整 Forge/VS 依赖与项目 Windows 构建环境不可用，未生成、封存、替换客户端/服务端 JAR，未做本轮实飞。用户“应该修好了”保留为现场反馈，附件不能独立证明新命中。

本地集成需在现有 `integrate-*` 基线上合入本次源码，执行项目 `reobfJar --offline` 与 `sealCores`，按既定流程生成同一 JAR 并用于客户端/服务端。最小实机验收：挂架正对太阳不能锁，目标短暂掠过太阳不诱偏，连续重合约 3 秒后可参加竞争，移开后重新计时；雷达锁定能按型号更快获得发射资格，先前玩家 VS 命中能力继续正常。源码验证与真实运行验收分别记录。
