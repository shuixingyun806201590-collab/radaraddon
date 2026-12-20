# 技术卡索引

重大、疑难、反复出现的问题。**写任务卡或策划卡前先用关键词搜本页**，命中再打开那张卡，把"不变量"和"无效试法"抄进任务卡第 2 段；没命中写"已查，无"。模板：[tech-card](../../docs/ai/templates/tech-card.md)。

建卡条件（任一）：修了两轮以上或超过一天；根因跨两个以上模块，或涉及坐标系、线程、类加载、存档、协议；刷物品/钱/船；崩服或坏档。

| 编号 | 关键词 | 模块 | 状态 | 一句话 |
|---|---|---|---|---|
| [TK-001](TK-001-vs-shipyard-blast.md) | 打船不掉块 船坞坐标 2.8e7 爆心 外壳不破 copycat 炸弹 导弹 | destruction、bread 导弹、VsPhysics | 已缓解，实测待验 | 爆心用了船坞坐标；薄 copycat 外壳按碰撞盒算剂量；三轮 |

- [TK-002](TK-002-fleet-guidance-altitude.md)：鱼叉/玛瑙/冥河/长钉雷达锁定后不转弯、不抬升；负闭合PN、分频hold、地形；11-02 未加载区块爬升入海(FSL-1)；实机待验。

- [TK-003](TK-003-mine-contact.md)：水雷不爆、投放擦船、深水无锚、滚轮定深；接触检测与锚泊武装门槛已修，全局失效根因待验。

- [TK-004](TK-004-campaign-seated-player-position.md)：坐座椅时战役把玩家放到 3000 万格外（船坞坐标），PAC 不锁、节点不布置、AI 不来；`playerPos` 换算链+世界范围校验，实测待验。

- [TK-005](TK-005-nested-contraption.md)：多级转台/嵌套 Create 结构（转台、以后的塔吊）；子转台客户端不转、异轴碰撞错位、拆装错位、读档丢参数、俯仰反号；伸缩臂平移级(PL-011)；源码+代数测试已过，实机待验。

- [TK-006](TK-006-taov-ai-flight-control.md)：TAOV AI/飞控（池船体、AI_INFO 蓝图名、同队不打、接管与单位、虚空挂架 vs 实体、飞控律 wm/推力/抗重力、已纠正旧结论）；已按反编译核实，S0 持杆者已推。

- [TK-007](TK-007-radar-console.md)：DIY 雷达操作台架构（面板 4×4 格、核心唯一 tick、部件清单、接线模型：5 种信号/端口/扇入扇出/无环/全量求值、`radaraddon:console` 通道 7 包、新 NBT 键、核心端口表、席位、CRT 琥珀调色板）；PL-008 D1–D6 的唯一事实来源；A3 线走背面 + 3D 部件见 §3.10/§18。

- [TK-008](TK-008-game-scale-speeds.md)：游戏尺度速度口径（用户 10-30）：喷气战斗机约 100 m/s、螺旋桨飞机约 60 m/s、音速 100 m/s、音爆只在 100 m/s 响一声；只记数据，AI 速度未按此改。

- [TK-023](TK-023-distant-horizons.md)：与 Distant Horizons 对接（DH 2.4.5）：高速飞行前方没有地面、服务器装 DH 卡、预生成；不依赖 DH 编译、设值只走 `setApiValue`、高速地面走“让 DH 画方块”而不是它的数据通道、读它的数据库不能挡路且要有看门狗、底下不实心的世界（末地）不画；七种无效试法；容器已验，用户整合包待验；另含 FAR-MESH 网格远景的 7 条不变量（片撤换、独立贴图块、水面与判水同源、取色高度=网格面、列缓存前提、档间过渡、镜头不可信）与 6 条无效试法；12-10 V2 驻留权威/视距边界、LIVE-only 唤醒及容量拒绝复发。 后续用户转原生扩展，见[清退/有限真实建筑提交](../lessons/dh-native-lifecycle.md)。

- [TK-024](TK-024-zone-terrain-blend.md)：区内换地形（zone_blend）：visitNoise 必转发、标记下加门控、整条路由密度混合在山地过渡带出浮壳（宜只混样条）；TERR-0 容器已验。
- [TK-025](TK-025-continent-guide-rivers.md)：区内大陆引导图 + 自做河：水位按真地形取样、final_density 切河道、补洞/去薄盖层、内陆缓坡；高度图在 feature 后是旧的。

## 美术参考

- [TK-ART-001：MC 像素材质与配色](TK-ART-001-minecraft-pixel-materials.md)：Create Palettes、四阶外壳、像素色阶、UV、登机梯不贴合 MC；用户参考已记录，模型视觉仍待确认。

## 待迁移（先读现有经验；下次碰到时升级成技术卡）
- 类加载崩溃 `ClassNotFoundException` / 同名 jar 运行中被覆盖 → [运行边界](../lessons/runtime-boundaries.md)、[复测卡](../../docs/ai/tasks/2026-10-14-stability-classload.md)
- 网络包编号超 256 → [网络容量](../lessons/network-capacity.md)
- CBC/TAOV 炮弹鱼雷在船坞坐标里消失 → [飞行弹坐标](../lessons/projectile-shipyard.md)
- 吊舱视线与服务端不一致、锁不上、丢锁 → [吊舱稳像/跟踪](../lessons/eo-gimbal-stab-track.md)

- [TK-009](TK-009-destruction-wedge.md)：破坏队列卡死到重启（不破坏、船不掉块）；等待无上限 + F1 让行链 + 租约续不完；停滞超时/看门狗/`/radar_destruction`，替身通过，实机待验。

- [TK-010](TK-010-taov-tank-turret.md)：TAOV 坦克（结构炮塔 = CBC 炮座 + 左手 companion、谁也不自动装、`taov$assemble` 吞异常；池船 `repairAt`；ai_manager 出生记满血质量、0.75 线 6 s 回收；服务器卡顿履带过期弹跳）；源码 + 离线台架，实机待验。

- [TK-011](TK-011-event-vehicles.md)：活动载具 VMod 服务器蓝图接法（makeFrom/placeAt 纯服务端反射、.vschem 存服务器）+ 超距 300 回收；待编译/实机验。
- [TK-011b](TK-011-create-tracks.md)：用代码铺 Create / 气鸣铁道轨道（XO/ZO/PD/ND、`turn=true` 两端 + Bezier 双向连接、坡道规则、材质、车站 `TargetTrack`/`TargetDirection`、车挡在轨上一格）；读源码，游戏待验。

- [TK-012](TK-012-city-terraform.md)：城镇改地形（首都机场的坡、造地、挡水；坡面取两包络平均；机场地进 `taken`、填过的水当陆地；沼泽先填浅水；CITY-24 首都广场、地标、半径 260；CITY-26 规划前整坡 1/3、先去窄坑、坎面砌石、岸砌石加栏杆）；离线台架与原版地形模拟全过，实机待验。

- [TK-013](TK-013-cbc-cannons.md)：CBC 大炮怎么用（炮座组装位置与 `Connections`、`setYaw/setPitch`、仰角限位 大炮 60°/机关炮 90°、速射闩装填、机关炮弹匣与射速表、高射弹要装引信、近炸引信大仰角失效）；首都防空的两条路；反编译 5.8.2 通读。

- [TK-ACM](TK-ACM-native-lifetime.md)：体素原生页租约/超时/重复关闭，源码回归通过，游戏待验。

- [TK-012](TK-012-own-ship-guard.md)：本舰保护（出膛撞本舰 vs AABB+8 误取消）：本组船透明、引信不认本舰、爆炸取消仅 ≤2 格/60 tick（领先 4 落后 3 扫掠）、出膛按分离；TC-2 离线过，编译/实机待验。

- [TK-013](TK-013-crane-flat-rig.md)：扁平吊机（吊机回转座 + 部件实体）：单 tick 源、伺服内堵转（不改目标）、拆回整台刚体转、起吊只换数据来源；RIG-0～5 已推，编译/实机待验。

- [TK-014](TK-014-campaign-air-ai.md)：战役/控制区空中 AI（战斗机 TAC/AGGR、对地机 GA/JH/GF、直升机 HA、王牌、R6 队友机）总图、不变量、无效试法、参数、测试地图与 11-05 基线；编译/实机待验。

- [TK-015](TK-015-ship-anchored-effects.md)：船上效果跟船——shipId + 船坞坐标、客户端每帧按渲染变换解析（光束跟不上高速飞机）；远射只测已加载船与地形、异步租约不同步加载；光矛首用，其余效果待迁移。

- [TK-016](TK-016-vs-contraption-transition.md)：VS 船 ↔ Create 结构切换、船上的结构/船上的船、挂接脱离、AI 航母（吊机/起落架/AI 坦克/AI 船经验汇总：原子事务、守恒清单、船号身份、父先子后、交接幽灵、钉哈希 5 类）；先验卡，P1-0 待取证。

- [TK-017](TK-017-real-game-test-in-container.md)：容器里跑真游戏做回归（Forge 47.2.0 + VS 2.3 + Create，xvfb 软件渲染，测试模组 = 真源码 + 替身，脚本化场景出日志和截图），以及玩家实机怎么查（`/radar_airc`、`here`、对照开关）；脚本在 `tools/ai/airc/realvs/`。

- [TK-018](TK-018-crew-control.md)：车组驾驶/炮手/车长、单写者；原 [PL-020](../../docs/ai/plans/PL-020-crew-control-20261117.md) 留历史。多武器/HMG/RCWS、配置/分组、真实开盖回执、雷达/STT/ARM；四联装逐槽、原尺寸逐弹、构件库存、GPS/飞行模式、固定架原生回执、逐挂架GPS/待发冻结/无BE副本、重型弹实际工厂、旧雷达弹精确交接、光电确切来源/会话/原生恢复实体，crew17/eo9/quad1。证据见平台卡，未部署/实机待验；完整目标 active。
  - [统一HUD状态与布局](../lessons/2026-12-02-crew-hud.md)，crew22，真实待发/主件弹药/世界心跳、中英文最小尺度；实机待验。
  - [在途视角与跟飞世界归属](../lessons/2026-12-02-crew-flight.md)，crew21，空架回收不抢弹头镜头、普通键让出、双世界票隔离；实机待验。
  - [武器组逐件状态与独立导引头](../lessons/2026-12-02-crew-members.md)，crew20，实际绑定/公平观测/原生逐件发射；实机待验。
  - [车组反辐射：静默记忆与准确交接](../lessons/2026-12-02-crew-arm.md)，crew19，已测点/原生pending/双Join门；实机待验。
  - [车组红外：每发导引头与准确交接](../lessons/2026-12-02-crew-ir.md)，crew18，实际捕获/复合架换弹/I 键；实机待验。
- [TK-019](TK-019-npc-walk-on-vs-hull.md)：NPC 在 VS 机身上走（伞兵 PA-0 小样）：飞行中自己的船上路线 + 船本地转向 16 格全过；原版寻路在地面机身上不可用；船上门按船坞坐标开、梯子可爬；出舱清拖拽 + 继承机速由 PC-7 做；真走客户端每帧跳 ∝ 速度、隐形载体平滑；NaN 力会崩 VS 物理线程；地面停放船体会挡住原版寻路的直线（P1 录屏 11-17）。PA-1 卡可开工（`feat/para-p1-board`）。PA-3 容器 11-18：出舱放点离机身两刻机程（贴门放会被尾门接回）、K4 挂绳未 ARM 者要拉伞（不变量 8）。
- [TK-020](TK-020-town-nav-refs.md)：城镇寻路参考场景（地面 AI 训练用）：12 个城 `ground_worlds.py --refs` 导出、坦克尺 `CityTankChecks`（站得下 4.25 / 原地转 4.8 / 连到广场）、v50 与 v51 对照、难点（街口、桥、两层码头、首都环街）。

- [TK-021](TK-021-vs-ship-tether.md)：VS 船与船（或船与地）之间的绳——自有物理线程 inducer 每子步算单向弹簧阻尼、两端各发带逆惯量快照、超拉放绳防回弹、收绳渐减、多绳分摊、静止端当固定点；钩锁炮 GRP-1 首用；A 期代码、离线测试、容器真 VS 对拉已完成（`feat/grapple-cannon`，审查 r2 通过），B 期炮与钩弹在审。

- [TK-022](TK-022-turret-ring.md)：炮塔座圈（PL-023：不用 CBC 炮座、不做 VS 子船；座圈上的胶粘结构 = 吊机式部件实体；Create 自带拉杆 / 门 / 活板门交互；CBC `onClip` 钩子逐格按 CBC 算式判穿并掉块；机炮累积伤害要照 CBC 每 20 刻回落；VS 建船不带走胶实体）；P1b 留位功能方块（武器站留在原位当真方块，`TurretFrames` 换算）；P2 炮耳轴（自有矮炮座，CBC 自己的组装，附属模组炮兼容）；容器真客户端 61 项过，整模组编译与实机待验。

- [TK-026](TK-026-ai-enemies-guide.md)：AI 敌人总览（12-02 重整）：ACM/战术/地面/舰船/互殴现行命令、ACM 训练流程（`/radar_bench` 已删）、各系统详细卡地图。


- [TK-INF](TK-INF-rig.md) 步兵卧姿枪口、局部偏航、索降阶段和渲染时间。
