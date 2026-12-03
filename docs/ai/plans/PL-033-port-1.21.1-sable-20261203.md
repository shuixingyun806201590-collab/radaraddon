# PL-033 迁移到 MC 1.21.1（NeoForge）＋ 物理引擎换成 Sable（机械动力：航空学）

- 类型：版本路线 / 疑难决策（超大型）
- 起草：Claude Opus 5.5（集成会话，12-03 按用户要求做调研和全线排查）｜复核：Claude Fable 5.1 / 最高（审方向与拆卡）｜拍板：用户
- 状态：已拍板（12-03），2027-02 前后启动；之前只做 1.20.1 上的迁移准备
- 用户原话（12-03）："我们 mod 准备要更新到 mc 的 1.21.1 版本，并且更换物理引擎为机械动力航空学 sable……代码可以不是你写，但是得全线排查 mod 各个功能的迁移，这是个超级巨大的更新计划"
- 技术卡索引已查。相关的有：TK-021（VS 绳）、TK-022（炮塔座圈）、TK-023（DH）、TK-006 和 TK-014（TAOV AI）、TK-026（AI 总览）。迁移本身没有既有技术卡。

## 1 问题
整个模组（930k 行）从 Forge 1.20.1 + Valkyrien Skies 2 迁到 NeoForge 1.21.1 + Sable。每个功能会变成什么样？哪些能平移、哪些要重写、哪些可能做不了？按什么顺序做，风险最小？

## 2 外部生态核实（12-03 联网查；"未核"的项开工前必须再查）

| 依赖 | 1.21.1 状况 | 对我们的影响 |
|---|---|---|
| **Sable**（ryanhcode/sable） | 只出 1.21.1，有 NeoForge 和 Fabric 版。<br>许可 **PolyForm Shield 1.0.0**（可以当依赖用，不能拿它的代码去做与它竞争的产品）。<br>物理用 Rapier，Rust 原生库。<br>Maven：`dev.ryanhcode.sable:sable-common-1.21.1`（maven.ryanhcode.dev）。<br>另有兼容辅助库 Sable Companion（MIT）。 | 新的物理底座。 |
| **Create: Aeronautics**（Simulated Project） | 只有 NeoForge 1.21.1。<br>依赖 Sable 2.x 和 Create 6（第三方指南写 6.0.10+、NeoForge 21.1.247+，**未核**）。<br>12-03 搜到的最新版是 1.3.3（**未核**）。<br>许可是 "Simulated Project License"（**未读**）。<br>作者页注明 Iris 光影下有视觉问题。 | 是否把它当硬依赖要拍板（见第 5 段 D3）。 |
| Create | 6.0.x，Flywheel 换成 1.0 | 用到 Create 的约 281 个文件要按 Create 6 API 重核；Flywheel 渲染（19 个文件）要重写。 |
| Create Big Cannons | 有 NeoForge 1.21.1 的 5.11.x，原作者出的。<br>据 Modrinth 版本说明，**5.11.3 起支持 Sable / Aeronautics**（12-03 搜索结果，**未细读**）。<br>需要 Ritchie's Projectile Library 2.1.2+。 | 用到 CBC 的约 265 个文件要重核。<br>我们现在用的是 **5.8.3edited**（整合包里改过的版本，和官方的差异一直没核清），换成官方版后差异会暴露。 |
| **TAOV Core** | **只有 1.20.1 Forge**，依赖 VS2 2.3。<br>许可 ARR（保留所有权利），**没有 1.21.1 或 Sable 版**。 | **最大阻塞**。AI 船和 AI 飞机的运行时、刷船池、飞控方块、AI 火炮控制器都靠它。548 个文件提到它，其中 42 个是 Mixin。 |
| ControlCraft（verr1） | **未核**。它基于 VS，大概率没有 Sable 版。 | 68 个文件，其中 18 个 Mixin。用在舵面和控制面等地方。 |
| CBC More Shells | **未核** | 36 个文件（双联炮、装弹机兼容）。 |
| Distant Horizons | 有 NeoForge 1.21.1 版 | 远景网格、云、地形 LOD 依赖 DH 的 API 和内部类，有 4 个 Mixin。**要按新版 DH 重核**。 |
| GeckoLib、CC:Tweaked、Simple Voice Chat、JEI、Embeddium、Iris | 都有 1.21.1 版 | 机械移植；Iris 的问题见上一行 Aeronautics。 |
| Trackwork、Map Syncer、Xaero、Engineer's Decor、Polymorph、Canary、PFM 等 | **未核** | 都是兼容用的 Mixin 或软依赖，逐个查，没有就删。 |
| VS2 | 官方没有 1.21.1 版；有非官方 NeoForge 移植 | 也没有找到 VS2→Sable 的兼容桥。旧存档里的 VS 船**不能原地升级**（见第 3.5 段）。 |

## 3 现状盘点（本仓库 `integrate-20261014@1397a4d95`，脚本统计，数字是数量级参考）

### 3.1 规模
| 项 | 数量 |
|---|---|
| Java 文件 / 代码行 | 7016 个 / 约 93 万行 |
| Mixin | 243 个 |
| 网络 | 33 个通道，约 387 种包 |
| SavedData | 43 个 |
| 资源文件 | 贴图 5844、模型 5331、blockstate 844、战利品表 783、配方 141、GLSL 36 |
| 注册调用 | 方块约 233、物品约 235、实体约 147、方块实体约 123 |
| 碰 VS（直接或经封装）的文件 | **1345 个（约 19%）** |
| 碰 TAOV 的文件 | 548 个 |

### 3.2 MC 1.20.1 → 1.21.1、Forge → NeoForge 的机械改动

这一类是全量但规律的改动，大部分可以写脚本批量改。

| 改动 | 涉及文件 | 说明 |
|---|---|---|
| `net.minecraftforge.*` → `net.neoforged.*`，事件改名、拆分 | 1811；其中 TickEvent 251 个 | `TickEvent` 拆成 Pre/Post 两个事件类；EventBus 写法也变了 |
| 网络从 SimpleChannel 改成 `CustomPacketPayload` + `StreamCodec` | 398 | 33 个通道的注册方式全换。协议版本和"主通道数量核对"这条约束要在新体系下重定 |
| 物品 NBT → 数据组件（Data Components） | 76 | 旧档里物品的自定义 NBT 会被原版搬进 `custom_data`，要写迁移，把它们转成我们自己的组件 |
| 方块实体存取签名加 `HolderLookup.Provider` | 133 | — |
| `new ResourceLocation(..)` 改成 `fromNamespaceAndPath` / `parse` | 521 | — |
| Capability 改成新的能力系统（取消 LazyOptional） | 108 | — |
| 配置 ForgeConfigSpec → ModConfigSpec | 13 | — |
| DistExecutor 删除 | 45 | — |
| 数据包目录改单数，配方 JSON 格式变 | 资源文件 | `loot_tables→loot_table`、`recipes→recipe`、`tags/blocks→tags/block` 等；结果字段 `item→id` |
| 渲染 API | VertexConsumer 103；GL/RenderSystem 271（client 包） | 顶点 API 重命名；BufferBuilder、MeshData、Tesselator 都变了 |
| 构建 | — | Java 17→21；ForgeGradle 换成 NeoForge 的 ModDevGradle 或 NeoGradle；`mods.toml` → `neoforge.mods.toml` |
| 运行时映射 | SRG 名字符串 183 处（95 个文件）；反射 282 个文件 | NeoForge 1.21.1 运行时用 Mojang 名，**不再 reobf**。现有的 `reobfJar --offline` + sealCores 打包流程要重做 |

### 3.3 物理：VS2 → Sable 的概念对照
现在的好消息是业务代码基本只走两个门面：`vs2/VS2ReflectionHelper`（84 个公开方法、约 3000 处调用，最多的是 `isLiveMinecraftLevel`、`getShipId`、`getShipManagingPos`、`getShipById`、`getShipPos`、`getShipAABB`、`shipyardPosToWorld`）和 `vs2/VsPhysics`（74 个公开方法）。换引擎主要换这两层的实现，但有四类东西会漏出门面，必须逐个处理：

| VS2 概念 | Sable 对应（12-03 读仓库得来；带"?"的未核） | 风险 |
|---|---|---|
| 船 Ship，`long` 船号 | 子世界 SubLevel（`dev.ryanhcode.sable.sublevel.SubLevel` / `ServerSubLevel` / `ClientSubLevel`），id 类型? | **船号写在存档、包和 NBT 里**：47 个网络包文件、10 个 SavedData、约 240 个带 ship 的 NBT 键。要先在 1.20.1 上把船号抽成不透明类型（见第 6 段 P1-2） |
| 船坞坐标（约 2.8e7） | "plot" 网格，同一个世界里的远坐标区（companion 有 `isInPlotGrid`） | 模型相同，"远坐标守卫"类逻辑大多能保留；但 531 个文件写死了船坞坐标假设，要改成调接口 |
| `getShipManagingPos` | `SableCompanion.getContaining(level,pos)` → `SubLevelAccess`；`SubLevelContainer` | 门面内替换 |
| 位姿 / 速度 | `logicalPose()` → `Pose3dc`（transformPosition、transformNormal 及其逆变换）；`Sable.HELPER.getVelocity` | 门面内替换 |
| 受力：`ShipForcesInducer`、`GameTickForceApplier`、VS 物理线程 60 Hz | `api.physics.force`、`PhysicsPipeline`；在哪个线程算、多少 Hz?（未核） | **15 个诱导器全部重写**：车轮、甲板、进水、舵、绳、吊机、炮塔负载、巡航、脚步等。`.cursor/rules/vs-physics.mdc` 的五条禁止项都是 VS 特有的，要换成 Sable 的规则 |
| Krunch 物理内核调优 | 无对应 | `mixin/vs` 25 个 Mixin（krunch / core / mod），加上 `PhysicsThreadBooster`、`VoxelGovernor`、`SoftTuner`、物理遥测、PhysTPS 等约 40 个文件：**作废或重做** |
| 组装 / 拆船（VS ShipAssembler、我们的 FullShipIO） | `SubLevelAssemblyHelper`、`api.schematic` | 船坞、蓝图、回收、刷船都走这里 |
| 射线（`WorldShipRayClip`） | ? | 雷达视线、弹道命中、地形采样都要用 |
| 实体在船上（座位、拖拽、Mixin） | `EntitySubLevelUtil.getTrackingSubLevel`；标签 `sable:retain_in_sub_level` 等 | 伞兵、车组、NPC 在船上走（TK-019）、玩家座椅位置（AIR-1）都要重验 |
| 船的区块票 | `SubLevelTicketLoadingSystem` | 我们自己的高速飞行区块逻辑（CHUNK-R1、FlightChunkRadius）要改成和它配合 |

### 3.4 逐功能排查

列说明：
- 文件数 / VS / TAOV / CBC / Create 是本仓库统计数；
- 类别：**甲**＝只做机械移植，**乙**＝换物理实现、业务逻辑保留，**丙**＝外部依赖没了要重做或砍掉，**丁**＝渲染管线要重验，**戊**＝存档或协议要迁移。

| 功能组 | 主要包（文件数） | VS / TAOV / CBC / Create | 类别 | 迁移要点 |
|---|---|---|---|---|
| 物理底座 | `vs2/`（127）、`mixin/vs`（25）、`rotor/` | 65 / 7 / 0 / 0 | 乙＋丙 | 写 Sable 后端；Krunch 调优作废；物理遥测重做 |
| 船坞 / 蓝图 / 回收 | `shipyard/`（39）、`blueprint/`（17） | 48 / 18 / 3 / 2 | 乙＋戊 | 组装换成 Sable；**我们自己的蓝图格式是旧档迁移的唯一通道**（见 3.5） |
| 车辆：轮、履带、起落架、甲板双体、弹射器、阻拦索 | `vehicle/`（191） | 32 / 0 / 1 / 20 | 乙 | 诱导器重写；Trackwork 依赖未核；Aeronautics 可能自带轮子（未核） |
| 飞机飞控 / 气动 / 旋翼 / 尾迹 | `flight/` `airc/` `quad/` `heliircm/` 等（约 120） | 约 20 / 0 / 0 / 少量 | 乙＋决策 | 和 Aeronautics 的螺旋桨、升力功能重叠，要定谁负责飞（D3） |
| **AI 敌人**：空战 ACM、战术、对地攻击、直升机、舰船、地面车辆、战役、航母、僚机、舰队 | `ai/`（432）、`deadlystrike/`（256）、`campaign/`（380）、`wingman/` `carrier/` `fleet/` `island/` `strike/` | 约 170 / **约 120** / 20 / 12 | **丙** | TAOV 提供的东西全没了：刷船池、AIManager、ShipGenerator、假玩家、ai_air / ai_flight 方块、飞控诱导器、AI 炮控。纯逻辑部分能保留（ACM、TacPlanner、GV 寻路、SH4、战役状态机）。见 D2 |
| 车组 / 炮塔座圈 / 装弹机 / 弹匣 / 坦克炮 / RCWS | `crew/`（234）、`turret/` `magazine/` `cannon/`（130）、`tankgun/` `rcws/` | 约 120 / 约 30 / 约 75 / 约 50 | 甲＋乙 | 主要是 CBC 5.11 和 Create 6 的 API。座圈本来就不做物理子船（TK-022），对 Sable 依赖小；More Shells 未核 |
| 弹药 / 弹道 / 制导 / 引信 | `bread/`（851）、`munition(s)/`（216）、`ordnance/` `guidance/`（109） | 约 140 / 约 30 / 约 70 / 约 30 | 甲＋乙 | 相对船的命中、射线、船上发射时继承的速度要走新接口；CBC 弹体 API 重核 |
| 雷达 / 传感 / 火控 / 电子战 / 光电 / 主动防护 / 反导 | `radar/` `sensor/` `firecontrol/` `ew/` `navalfc/` `eo/` `ecs2/` `observer/` `aps/` 等（约 400） | 约 110 / 少量 / 少量 / 0 | 甲＋乙 | 以逻辑为主，船位和包围盒走门面 |
| 客户端 HUD / 界面 / 世界图 | `client/`（1024）、`menu/` `display/` | 约 180 / 13 / 19 / 33 | 甲＋丁 | 271 个文件碰 GL 或顶点；只能在客户端用的类的规则照旧 |
| 远景网格 / 体积云 / DH 集成 / 光学水面 | `dhground/`（108）、`dh/`、`client/.../cloud`、着色器 36 个 | 3 / 0 / 0 / 0 | **丁** | 新版 DH 的 API 和内部类、Iris 和 Aeronautics 的兼容问题、深度合成层级（最近几轮修过的那些）全部要重验，风险高 |
| 网络 | `network/`（311）及各模块自己的通道 | 46 / 5 / 1 / 1 | 甲＋戊 | 改成 payload 体系；船号字段的类型跟着变 |
| 世界生成 / 城镇 / 战役结构 / 区块性能 | `worldgen/` `world/`、`mixin/perf` 和区块相关 Mixin（约 20 个）、结构 NBT | 17 / 0 / 0 / 0 | 甲＋丁 | 区块系统的 Mixin（ChunkMap、DistanceManager 等）要按 1.21.1 重定位，C2ME 兼容要重测；结构 NBT 经 DataFixer 升级 |
| 经济 / 公司 / 任务 / 报纸 | `economy/` `company/` `activity/` `newspaper/` | 少量 / 约 14 / 0 / 0 | 甲 | TAOV 引用要清掉 |
| 伞兵 / NPC / 肢体 / 在船体上行走 / 索降 | `para/` `parachute/` `limb/`（118）、`hullwalk/` `rappel/` | 约 60 / 0 / 1 / 10 | 乙 | 在子世界上行走靠 Sable 的实体机制，TK-019 的不变量要重验 |
| 电脑接口 | `console/`、`cc` Mixin | 15 / 0 / 0 / 0 | 甲 | CC:Tweaked 有 1.21.1 版 |
| 外部兼容 Mixin | `compat/` 和 `mixin/{taov,cbc,create,controlcraft,dh,embeddium,…}`（约 120） | — | 丙 | taov（39）和 controlcraft（11）作废；cbc（36）和 create（19）按新版逐个重定位或删掉 |

### 3.5 存档
- **旧世界里的 VS 船没法原地变成 Sable 子世界**，没有官方迁移。
  - 现实的路线：在旧版本里用我们自己的蓝图格式把船导出，到新版本里用 Sable 组装接口导入。
  - 车组、弹匣、战役单位等挂在船号上的 SavedData，要做"旧船号 → 新子世界"的映射表。
- 方块和物品的注册 ID 保持 `radaraddon:*` 不变，世界里的普通方块可以随原版 DataFixer 升级。物品上的自定义 NBT 按 3.2 写组件迁移。
- 要给玩家说清楚：**升级后旧档里的船要先在旧版本导出**；不导出就会丢。

## 4 方案

### A 一次性全量移植
在新分支上把 93 万行一口气迁完再发布。
- 优点：不用维护过渡层。
- 代价：数月都没有可玩的版本；问题全部堆到最后一起暴露；1.20.1 线也只能冻结。
- 风险：非常高，不推荐。

### B 分阶段，先在 1.20.1 上抽出接口层（**推荐**）
1. 在**现有 1.20.1** 上先把三个"外部底座"抽成我们自己的接口：
   - 物理（船引用、位姿、包围盒、速度、按位置查船、受力、组装、射线）；
   - AI 载具运行时（刷船、驾驶权、飞控输出、武器开火）；
   - 船号（换成不透明的键，存档和协议里不再直接写 `long`）。

   VS 和 TAOV 作为当前的实现。这一步每做一块就能在现有版本里测试、照常发版，玩家无感。
2. 再开 1.21.1 分支做机械移植。物理后端先接一个"无物理"的桩，让不依赖船的功能先跑起来。
3. 接上 Sable 后端，按功能组逐个恢复。
4. 最后做存档迁移和整合包。

- 代价：总工作量和 A 差不多，第 1 步多出一层接口；但风险分摊开，每一步都能验证。
- 风险：中。

### C 先只升 MC 版本，物理用非官方 VS2 NeoForge 移植
- 不推荐：
  - 非官方移植不稳定；
  - TAOV 和 ControlCraft 照样没有；
  - 将来还得再换一次 Sable，等于做两遍。

## 5 推荐与需要拍板的决策
推荐方案 B。下面四条要用户拍板：
- **D1 1.20.1 线怎么办**：建议进入只修 bug 的维护期，新功能停在 1.20.1，避免两边一起改分叉。
- **D2 TAOV 怎么办**（最大的决策）：
  - ① 联系 TAOV 作者，问有没有 1.21.1 / Sable 版的计划，ARR 许可我们不能自己移植它；
  - ② 我们在 Sable 上自研"AI 载具运行时"，替换 TAOV 的刷船池、AI 方块和飞控。现有的 ACM、TAC、GV、SH4 纯逻辑可以接上去，工作量大，但从此不受制于人；
  - ③ 首个 1.21.1 版本先不带 AI 敌人。

  建议 ① 和 ② 同时进行：先问作者，同时按 ② 设计接口（P1-3 那一步两条路都用得上）。
- **D3 Aeronautics 当硬依赖还是只用 Sable**：
  - 只用 Sable：依赖少，飞控、车轮、浮力都由我们自己负责；
  - 加上 Aeronautics：能用它的螺旋桨、气囊、气动，但会和我们的飞控重叠，还有 Iris 的问题，许可也要先读。

  建议首版只硬依赖 Sable，Aeronautics 做软兼容。
- **D4 ControlCraft 和 More Shells 没有新版时**：控制面改成我们自己的实现，或者先砍掉；More Shells 兼容先降级成"没装就跳过"。

## 6 拆卡草稿（按依赖顺序；P 代表阶段；档位见 ROSTER）

| 序 | 卡 | 目标 | 执行 / 审查 |
|---|---|---|---|
| P0-1 | 依赖矩阵 | 列出用户 1.21.1 整合包的完整模组清单，逐个核版本、许可和 Sable 兼容性，补全第 2 段所有"未核" | D 机械＋B 主力 / B |
| P0-2 | Sable 实验 | 一个最小 NeoForge 1.21.1 模组，在 Sable 上做到：建船、查船、拿位姿和速度、加力（并核实线程和频率）、射线、组装和拆船、实体乘坐、区块票。把第 3.3 段的"?"全部填上，写成技术卡 | A 疑难 / B 最高 |
| P0-3 | TAOV 和 ControlCraft 去向 | 用户联系作者；同时盘点 TAOV 给了我们哪些能力，写成接口需求（为 D2 服务） | 用户＋B / A |
| P1-1 | 物理接口层（1.20.1） | 业务层不再直接用 `VS2ReflectionHelper`、`VsPhysics`、船坞坐标，统一走接口；VS 作为实现。分包推进，每包测试不退 | B / A（碰 VS 物理） |
| P1-2 | 船号不透明化（1.20.1） | 网络包、SavedData、NBT 里的船号改成可换实现的键，旧档兼容读取 | C 高 / A（碰存档和协议） |
| P1-3 | AI 载具运行时接口（1.20.1） | 把 TAOV 隔离在一层接口后面（刷船、驾驶权、飞控、开火） | B / A |
| P2-1 | 构建与骨架（1.21.1） | ModDevGradle、Java 21、`neoforge.mods.toml`；重做打包和封核（sealCores）流程，去掉 reobf | Grok 4.7 本机 / B |
| P2-2 | 批量机械改写 | 用脚本做命名空间、事件、ResourceLocation、配置、DistExecutor、数据包目录这几类改动；每类一个提交，便于审查 | C / B |
| P2-3 | 网络改成 payload | 33 个通道改到新体系；按通道分批，协议表同步更新 | C 高 / A |
| P2-4 | 物品数据组件和存档迁移 | NBT 改成组件，写旧档迁移 | C 高 / A |
| P2-5 | Create 6 / CBC 5.11 适配 | 把 Create 和 CBC 相关代码与 Mixin 逐个重定位；Flywheel 1.0 | Grok 4.7 / B |
| P3-x | Sable 后端：按功能组一张卡 | 依次：物理底座 → 船坞和蓝图 → 车辆诱导器 → 飞控 → 弹道和传感用到的船查询 → 伞兵、NPC、在船上行走 | B 或 Grok / A |
| P4-x | AI 运行时 | 按 D2 的结果拆卡 | A / A |
| P5-x | 渲染 | HUD 和界面 → DH 远景网格和云 → 光影兼容；对照 1.20.1 截图验收 | Grok 4.7 / B |
| P6-1 | 旧档迁移工具 | 旧版导出船、战役和车组数据，新版导入 | B / A |
| P7-1 | 整合包与性能基线 | 新整合包上抓 spark，对比 1.20.1 基线；区块和高速飞行逻辑重调 | Grok 4.6 / B |

每个阶段的门槛：
- 上一阶段的卡全部合线；
- 1.20.1 的回归测试不退；
- 1.21.1 分支能编译、能进世界；
- 恢复的功能逐项打勾，写进本卡第 8 段的进度表。

## 7 拍板（用户 12-03）
- **D1**：1.20.1 线继续开发约 2 个月（到 2027-02 前后），之后启动本计划。不是永久维护。
- **D2**：等 TAOV 作者发布 1.21.1 版再迁，这也是要等 2 个月的原因。所以**不自研 AI 载具运行时**，P4 改成"按 TAOV 新版 API 适配"。
  - 未知：TAOV 新版基于 Sable 还是别的物理；它的 API 和 1.20.1 版差多少。拿到后第一时间做一次 P0-2 式的实验。
- **D3**（用户交给集成会话定）：**只硬依赖 Sable；Aeronautics 做软兼容**（装了就认它的船和部件，不装也能玩）。
  - 理由：飞控、车轮、浮力我们已有；Aeronautics 有 Iris 问题，许可也还没读；少一个硬依赖，升级风险更小。
  - 如果 TAOV 新版本身硬依赖 Aeronautics，就跟着它改。
- **D4**：ControlCraft 和 More Shells 到时都会有新版，按适配处理，不重做。
- **方案**：B（分阶段）。

### 7.1 拍板后的时间线调整
- **现在到 2027-02，1.20.1 开发期**，做两件事：
  - 新代码遵守"迁移友好"：
    - 查船、受力只走 `VsPhysics` / `VS2ReflectionHelper`，不写新的船坞坐标假设，也不新开 VS 反射；
    - 新的 TAOV 调用集中到 `compat/taov/` 下；
    - 新存档和新包里的船号字段集中用一个工具类读写。
    - 审查时作为建议项，不阻断。
  - P1-1、P1-2 可以在这段时间做，前提是不影响开发节奏、能分包逐个合线。P1-3 收窄为"TAOV 调用收拢到 compat 层"，不再设计替代运行时。
- **2027-02 启动**：
  - 先做 P0-1 依赖矩阵，这时 TAOV、ControlCraft、More Shells 的新版应已发布，或已知发布时间；
  - 再做 P0-2 Sable 实验（含 TAOV 新版）；
  - 然后按第 6 段 P2→P7 推进。
  - P4 改为"TAOV 1.21.1 适配"，档位不变。

## 8 回顾 / 进度表
（开工后逐功能组记录：已编译 / 运行已验 / 运行待验）
