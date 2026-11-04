# 模块路由（按本次任务选读）

源码前缀：`src/main/java/com/yourname/radaraddon/`。先搜索类名定位，不读整个目录。

- 雷达/火控/电子战：`radar/ sensor/ firecontrol/ ew/ navalfc/`；`SensorCore`、`RadarKernelWork`、`NavalFcSlewBridgeInner`。修改内核读 [边界约定](BOUNDARIES.md)。
- 弹药/弹道/制导：`guidance/ munition/ munitions/ ordnance/ bread/ cannon/`；先读经验索引的 projectile 条目；`bread` 是仍在使用的生产代码，不按“旧代码”删除。
- 航母/僚机/AI：`carrier/ wingman/ ai/ deadlystrike/`；`CarrierSession`、`FighterAirPilot`、`DsHooks`。致命打击设计参考 [旧设计说明](../../AGENTS_DEADLY_STRIKE.md)，其中历史“当前”状态需核对源码。
- 船坞/蓝图/回收：`shipyard/ blueprint/ recycle/`；`ShipYardOps`、`FullShipIO`、`VS2ShipOps`。读边界约定中的存档/交易要求。
- 界面/世界图：`client/`；`ShipYardScreen`、`AirborneFcrScreen`、`WorldMapEngine`。读 GUI 状态恢复经验，客户端类不得进入专用服路径。
- 物理/船坐标/查询：`vs2/ rotor/`；`VsPhysics`、`VS2ReflectionHelper`、`WorldShipRayClip`；必须读 [VS 物理规则](../../.cursor/rules/vs-physics.mdc)。
- 网络：`network/`，以及模块独立 channel；改包必须读 [网络经验](../../工作经验/lessons/network-capacity.md)，查实际通道协议与注册顺序。
- 外部兼容/Mixin：`compat/ mixin/`；先读 [运行边界经验](../../工作经验/lessons/runtime-boundaries.md)，再查对应外部 jar 版本。
- 经济/贸易/任务：先 `rg -n "route_board|CompanyHall|TradeBridge" src/main/java`；旧设计按需读 [经济设计](../cold-war-economy-design.md)。
- 配方/任务/包配置：游戏目录 `kubejs/ config/ defaultconfigs/`，不是 Java 源码。不要扫描 saves、assets 或全部压缩包找配置。

跨模块重要不变量见 [BOUNDARIES.md](BOUNDARIES.md)。构建/运行差异见 [AGENTS_DEV_ENV.md](../../AGENTS_DEV_ENV.md)。

## 原创模型与像素贴图

- 建模先读 [共用建模卡](reference/munition-modeling.md)，包括贴图阴影、结构支撑、动态细节及航弹当量标识。
- [2026-11-04 样板与资源包](assets/weapon_style_20261104/README.md)：密集阵返修与通用航弹；游戏接入待验。
