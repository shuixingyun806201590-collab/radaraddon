# 模块路由（按本次任务选读）

源码前缀：`src/main/java/com/yourname/radaraddon/`。先搜索类名定位，不读整个目录。

- 模型/美术/贴图：新设备风格与像素材质先读 [TK-ART-001](../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)，区分参考图观察、项目建议与实际视觉验收。
- 雷达/火控/电子战：`radar/ sensor/ firecontrol/ ew/ navalfc/`；`SensorCore`、`RadarKernelWork`、`NavalFcSlewBridgeInner`。修改内核读 [边界约定](BOUNDARIES.md)。
- 弹药/弹道/制导：`guidance/ munition/ munitions/ ordnance/ bread/ cannon/`；先读经验索引的 projectile 条目；`bread` 是仍在使用的生产代码，不按“旧代码”删除。逻辑弹 EVENT 票一张、租约按 owner 索引；旧 AGM 飞行票半径随速度 `clamp(ceil(|v|/16)+1,1,4)`（航弹≤2），跨块先加新票再延迟摘旧票。`/radar_munition status` 含租约与 AGM 票计数。基础高度仅在有逻辑弹时开（2 守护线程），空闲/停服关闭。`MunitionPredictions`/`FlightPredictionService` 冻结未接线。以后新增任何弹种（往 `MunitionTypes.CATALOG` 加定义）之前，必须先跑 EW-10 场景 1–2，把新弹种的数字贴进那张卡。
- 航母/僚机/AI：`carrier/ wingman/ ai/ deadlystrike/`；`CarrierSession`、`FighterAirPilot`、`DsHooks`。致命打击设计参考 [旧设计说明](../../AGENTS_DEADLY_STRIKE.md)，其中历史“当前”状态需核对源码。
- TAOV 飞机持杆/飞控：`compat/taov/TaovAirFlightBridge` + `TaovPilotAuthority`（唯一持杆者）、`TaovFlightEnvelope`（真实转速上限）；新战术空战 AI `ai/tac/`（`TacPlanner` 纯规则，机动台 `tools/ai/tac_viewer.html` 同一份）；对地攻击 AI 同包 `Ga*`（`GaPlanner`，jh17 默认，`/radar_ai strike`；自动编队 `GaFlight`/`GaFlightBook`，[GF-1](tasks/2026-10-27-gf1-ground-attack-formation.md)；弹道解算 `GaBallistics`，[JH-1](tasks/2026-10-28-jh1-ga-aim.md)）；攻击直升机 AI 同包 `Heli*`（运动学飞行 `HeliBody`，rseji/rsAGM/rseji-aa/rseji-rk 默认，`/radar_ai heli`，[HA-1](tasks/2026-10-25-ha1-attack-helicopter-ai.md)）；战役舰船 AI `ai/ship/`（`ShipPlanner` 纯规则，`TaovHelmBridge` 接 TAOV 舵机或 `ship_ai_core` 一体块经 `VsHelmInducer`，`/radar_ai ship`，[SH-1](tasks/2026-10-27-sh1-ship-ai.md)/[SH-2](tasks/2026-10-27-sh2-ship-ai-core.md)；玩家放核心即接管、主人敌我 `ShipIff`、真实 CBC 炮 `ShipGuns`、核心界面 `menu/ShipCore*`，[SH-3](tasks/2026-10-29-sh3-player-ship-ai.md)）；先读 [TK-006](../../工作经验/tech/TK-006-taov-ai-flight-control.md)。
- TAOV AI 敌人蓝图随 jar 发布：`DsBundledAiSchematics` + `resources/data/radaraddon/ai_schematics/index.txt`；加/删/查用工具，读 [jar 内置 AI 蓝图](JAR-AI-BLUEPRINTS.md)。
- 船坞/蓝图/回收：`shipyard/ blueprint/ recycle/`；`ShipYardOps`、`FullShipIO`、`VS2ShipOps`。读边界约定中的存档/交易要求。
- 界面/世界图：`client/`；`ShipYardScreen`、`AirborneFcrScreen`、`WorldMapEngine`。读 GUI 状态恢复经验，客户端类不得进入专用服路径。
- 物理/船坐标/查询：`vs2/ rotor/`；`VsPhysics`、`VS2ReflectionHelper`、`WorldShipRayClip`；必须读 [VS 物理规则](../../.cursor/rules/vs-physics.mdc)。
- 车轮/轮胎/履带/起落架/甲板双体/弹射器/阻拦索：`vehicle/wheel/ vehicle/catapult/ vehicle/arrest/`、`vs2/VsWheelInducer` `VsDeckInducer` `DeckRegistry` `CatapultLinks` `ArrestRegistry`；美术 `art/landing_gear/ art/car_tire/ art/track/ art/emals/ art/arrest/`；先读[车轮](../../工作经验/lessons/vs-wheels.md)/[履带](../../工作经验/lessons/tracks.md)/[甲板弹射](../../工作经验/lessons/emals-deck.md)/[阻拦索](../../工作经验/lessons/arresting-gear.md)经验。地面 AI 车（单方块核心 `ground_ai_core`、驱动覆盖 `GroundDriveOverride`、驾驶员 / 模型表 `ai/ground/`，`/radar_ai ground`）读 [GV-1](tasks/2026-10-29-gv1-ground-drive.md) 与[地面AI驾驶](../../工作经验/lessons/ground-ai-drive.md)。
- 网络：`network/`，以及模块独立 channel；改包必须读 [网络经验](../../工作经验/lessons/network-capacity.md)，查实际通道协议与注册顺序。
- 外部兼容/Mixin：`compat/ mixin/`；先读 [运行边界经验](../../工作经验/lessons/runtime-boundaries.md)，再查对应外部 jar 版本。
- 经济/贸易/任务：先 `rg -n "route_board|CompanyHall|TradeBridge" src/main/java`；旧设计按需读 [经济设计](../cold-war-economy-design.md)。
- 配方/任务/包配置：游戏目录 `kubejs/ config/ defaultconfigs/`，不是 Java 源码。不要扫描 saves、assets 或全部压缩包找配置。

跨模块重要不变量见 [BOUNDARIES.md](BOUNDARIES.md)。构建/运行差异见 [AGENTS_DEV_ENV.md](../../AGENTS_DEV_ENV.md)。

## 原创模型与像素贴图

- 建模先读 [共用建模卡](reference/munition-modeling.md)，包括贴图阴影、结构支撑、动态细节及航弹当量标识。
- [2026-11-04 样板与资源包](assets/weapon_style_20261104/README.md)：密集阵返修与通用航弹；游戏接入待验。
