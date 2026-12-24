# 战役远程伤害路径审计

本表由同目录的 `python weapon_audit.py --write` 按工作树 Java 注册表及弹药实体标签生成。默认仅在控制台打印。未读取第三方模组包、用户资产或存档，未启动客户端和服务端。

## 判读

表中列出本树可解析的弹药、子弹药、破片、烟气及特效实体。发射架、座椅、诱饵、运载舱和载具不计入。PBK 与公斤级炸弹按实际注册分列。外部 CBC、CBCMS 和 TAOV 只审计本树接入点，无法由本树枚举外部模组全部弹种。

飞行列按注册类精确匹配 MunitionTypes，或者按实体标签、名称与 CBC 继承链推断候选路径。无区块标签来自 chunk_free_weapons，需开关、Mixin 与运行期准入均满足。区块票飞行仍依赖区块到位。战役接管只对实际满足 CampaignCombat.adopt 条件的导弹生效。

末端列取源码中可达的一个类级调用候选，数字为末端所在行。继承、重载和条件分支均可能导致实际调用不同。待核对包含无爆炸的特效、动能弹和动态派发。任何行都不能视为实机测试通过。

## 公共结算链

- 破坏请求成功后送达战役爆炸 `WeaponDestruction.java` · 108
- 战役爆炸转入远程伤害 `CampaignCollision.java` · 33
- Forge Detonate 及 CBC 兼容事件 `CampaignProtection.java` · 54
- CBC 未发送 Detonate 时的补调 `CbcExplosionHooks.java` · 60
- AI 回调，受非空来源和首发标识约束 `AiCombatMass.java` · 207
- 战役启用、未暂停、主线程、主世界及远程系统开关 `RegionOrders.java` · 86
- 按爆炸标识核销 `RemoteSquads.java` · 419
- 远程战壕 `RemoteSquads.java` · 420
- 按班员位置扣血 `RemoteSquads.java` · 433
- 集束子弹药异步请求缺失区块 `ClusterSubOps.java` · 185
- PBK 与 CBC 回退子弹药按段等待低空地形 `ClusterFlight.java` · 49
- 独立扫掠弹保留跨区块 tick，绕开通用二次命中 `ChunkFreeWeapons.java` · 187
- PBK 母弹与子弹药飞行确认 `PbkBombEntity.java` · 83
- CBC 回退子弹药逐段复核真实体素 `ClusterSubProjectile.java` · 57
- 各子弹药独立提交 `ClusterSubOps.java` · 345
- 战役导弹直接命中虚拟部件的邻近伤害 `CampaignCombat.java` · 373
- 逻辑弹在战场直接命中虚拟部件，按注册弹头提交 `MunitionRuntime.java` · 288
- 无区块飞行命中通过投射物回调转发 `ChunkFreeWeapons.java` · 278
- 便携 RPG 独立破片范围伤害 `BreadRpgTerminal.java` · 68
- 核爆单独结算 `CampaignNuke.java` · 35

TAOV 本树弹药的 TaovHeBlast 可以走破坏请求。独立第三方弹药只有实际触发 Forge 爆炸事件或已有适配器时才能据此判定有路径。纯动能命中、程序直接扣血、烟气和 EMP 不能套用爆炸结论。

## 测试清单

1. 在无人旁观且未投信号弹的已生成地形上放置虚拟步兵与战壕记录。分别验证中心、边缘、范围外、敌军、友军和已登机班组。记录坐标、半径、事件 UUID、前后成员 HP 和伤亡。
2. 对每一类候选飞行路径分别测试地面、船体、跨区块、直接命中虚拟部件和转入实体时的单次结算。包括已卸载地形和未生成地形。近似地表只可引导复核。
3. 对 CBC 同时测试发出和未发出 Forge Detonate 的版本，检查不重伤。对 TAOV 外部弹药验证是否真实发送事件。禁止把视觉爆炸当成服务器命中。
4. 同一母弹各子弹药分别命中同一点，检查每个有效子弹只扣一次。模拟缺区块、票池拥堵、地形恢复、穿越水面和平台。核对取消、哑弹、拦截和服务端重启。
5. 使用未开启战役、暂停、远程系统关闭等状态作对照。保留各武器的特殊效果，不用普通爆炸替代非爆炸弹药。

## 本树注册清单（130 条）

MunitionTypes 注册项为 `bombtanshe`、`medium_bombtanshe`、`rocketstanshewu`、`closemissile_1tanshe`、`glidebombtanshe`、`ordinance_missile`。

| 实体 ID | 注册源 | 飞行候选 | 末端候选 | 源码线索 |
|---|---|---|---|---|
| agm154a | PbkContent | 无区块标签 / 票标签 | 破坏 | PbkBombEntity → PbkBlast:30 |
| agm_1tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Agm1tansheEntity → AgmexplodeProcedure → AgmVsBlastHelper:45 |
| agm_2tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Agm2tansheEntity → Agm2explodeProcedure → AgmVsBlastHelper:45 |
| agm_3tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | Agm3tansheEntity → AgmexplodeProcedure → AgmVsBlastHelper:45 |
| agm_4tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | Agm4tansheEntity → Agm2explodeProcedure → AgmVsBlastHelper:45 |
| aim260a_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| aim54c_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| air_medium_antiship_missile | FleetRegistry | 无区块标签 / 票标签 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| airminecanister | MianbaosModernwarfareModEntities | 其他/待核对 | 待核对 | MineCanisterEntity |
| airminetanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 待核对 | MineDispenserTansheEntity |
| antiairmissiletanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | AntiairmissiletansheEntity → PortableantiairmissileexplodeProcedure → CloseMissileexplodeProcedure → TaovHeBlast:129 |
| antitankmissile_5tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Antitankmissile5tansheEntity → Antitankmissile1explodeProcedure → TaovHeBlast:129 |
| antitankmissile_6tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Antitankmissile6tansheEntity → Antitankmissile1explodeProcedure → TaovHeBlast:129 |
| arm_missile_tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | ArmmissiletansheEntity → ArmMissileexplodeProcedure → FarMissileexplodeProcedure → TaovHeBlast:129 |
| bombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 逻辑目录 | 破坏 | BombtansheEntity → BombexplodeProcedure:53 |
| bread_hmg_bullet | MianbaosModernwarfareModEntities | 其他/待核对 | 待核对 | BreadHmgBulletEntity |
| cannon_missile | RadarAddonMod | 无区块标签 / CBC/RPL | 破坏 | CannonMissileProjectile:376 |
| closemissile_1tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 逻辑目录 | 破坏 | Closemissile1tansheEntity → CloseMissileexplodeProcedure → TaovHeBlast:129 |
| closemissile_2tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | Closemissile2tansheEntity → CloseMissileexplodeProcedure → TaovHeBlast:129 |
| cluster1000_bomb | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgClusterBombtansheEntity → ClusterbombtansheEntity → ClusterSubOps:310 |
| cluster250_bomb | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgClusterBombtansheEntity → ClusterbombtansheEntity → ClusterSubOps:310 |
| cluster500_bomb | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgClusterBombtansheEntity → ClusterbombtansheEntity → ClusterSubOps:310 |
| cluster_munition | RadarAddonMod | 无区块标签 / CBC/RPL | 分裂 | ClusterMunitionProjectile → CbcMsApSpawn（外部动能） / ClusterSubProjectile（回退） |
| cluster_sub | RadarAddonMod | 无区块标签 / 票标签 | 破坏 | ClusterSubProjectile:77 |
| clusterbombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | ClusterbombtansheEntity → ClusterSubOps:310 |
| cruisemissiletanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | CruisemissiletansheEntity → BombexplodeProcedure:53 |
| earthpenetratorbombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | EarthpenetratorbombtansheEntity → EarthPenetratorOps → AgmVsBlastHelper:45 |
| emp_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 事件 | EMPProjectile:198 |
| farmissile_1tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Farmissile1tansheEntity → FarMissileexplodeProcedure → TaovHeBlast:129 |
| farmissile_2tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | Farmissile2tansheEntity → FarMissileexplodeProcedure → TaovHeBlast:129 |
| farrocketclustertanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | FarrocketclustertansheEntity → FarRocketexplodeProcedure:40 |
| farrocketexplosiontanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | FarrocketexplosiontansheEntity → FarRocketexplodeProcedure:40 |
| farrocketfiretanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | FarrocketfiretansheEntity → FarRocketFireExplode → FarRocketexplodeProcedure:40 |
| farrocketlaserguidedtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | FarrocketlaserguidedtansheEntity → FarRocketexplodeProcedure:40 |
| farrocketwpsubtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 事件 | FarrocketwpsubtansheEntity → WhitePhosphorusSubExplode:43 |
| farrocketwptanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 事件 | FarrocketwptansheEntity → FarRocketWpExplode:43 |
| fire1000_bomb | KgBombRegistry | 无区块标签 / 票标签 | AI回调 | KgFireBombtansheEntity → FireBombtansheEntity → FireBombexplodeProcedure:57 |
| fire250_bomb | KgBombRegistry | 无区块标签 / 票标签 | AI回调 | KgFireBombtansheEntity → FireBombtansheEntity → FireBombexplodeProcedure:57 |
| fire500_bomb | KgBombRegistry | 无区块标签 / 票标签 | AI回调 | KgFireBombtansheEntity → FireBombtansheEntity → FireBombexplodeProcedure:57 |
| fire_bombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | AI回调 | FireBombtansheEntity → FireBombexplodeProcedure:57 |
| fireballtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 待核对 | FireballtansheEntity |
| firebombfiretanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 待核对 | FirebombfiretansheEntity |
| gas_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 事件 | GasShellProjectile:138 |
| gasbombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 待核对 | GasbombtansheEntity |
| glidebombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 逻辑目录 | 破坏 | GlidebombtansheEntity → GlideBombexplodeProcedure:37 |
| groundmissile_2tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Groundmissile2tansheEntity → GroundMissileexplodeProcedure → AgmVsBlastHelper:45 |
| groundmissile_3tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Groundmissile3tansheEntity → GroundMissileexplodeProcedure → AgmVsBlastHelper:45 |
| groundmissiletanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | GroundmissiletansheEntity → GroundMissileexplodeProcedure → AgmVsBlastHelper:45 |
| groundnuclearcruisemissiletanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 远程 | GroundnuclearcruisemissiletansheEntity → TaovNukeStrike → CampaignNuke:35 |
| guided_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 破坏 | GuidedShellProjectile:341 |
| heavy_bomb | HeavyBombRegistry | 无区块标签 / 票标签 | 破坏 | HeavyBombEntity → HeavyBombOps:72 |
| heavy_nuclear_cruise | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 远程 | HeavyNuclearCruiseEntity → NuclearcruisemissiletansheEntity → TaovNukeStrike → CampaignNuke:35 |
| heavy_rocket | RadarAddonMod | 无区块标签 / CBC/RPL | 破坏 | HeavyRocketProjectile:112 |
| highexplosiveguidedtorpedotanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | HighexplosiveguidedtorpedotansheEntity → TorpedoexplodeProcedure → TorpedoOps → AgmVsBlastHelper:45 |
| highexplosivetorpedotanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | HighexplosivetorpedotansheEntity → TorpedoexplodeProcedure → TorpedoOps → AgmVsBlastHelper:45 |
| highresistancebombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | HighresistancebombtansheEntity → MediumBombexplodeProcedure:52 |
| illumination_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 待核对 | IlluminationShellProjectile |
| jdam_1tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Jdam1tansheEntity → MediumBombexplodeProcedure:52 |
| jdam_2_tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Jdam2TansheEntity → MediumBombexplodeProcedure:52 |
| kg110_bomb | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgBombtansheEntity → BombtansheEntity → BombexplodeProcedure:53 |
| kg110_bomb_compact | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgBombtansheEntity → BombtansheEntity → BombexplodeProcedure:53 |
| kg240_bomb | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgBombtansheEntity → BombtansheEntity → BombexplodeProcedure:53 |
| kg540_bomb | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgBombtansheEntity → BombtansheEntity → BombexplodeProcedure:53 |
| kg870_bomb | KgBombRegistry | 无区块标签 / 票标签 | 破坏 | KgBombtansheEntity → BombtansheEntity → BombexplodeProcedure:53 |
| kh101_cruisemissile | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Kh101CruisemissileEntity → CruisemissiletansheEntity → BombexplodeProcedure:53 |
| kh31p_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| kh32_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| kh35u_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| kh38mt_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| kh58_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| ld10_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| light_ir_a | MianbaosModernwarfareModEntities | 无区块标签 / 逻辑目录 | 破坏 | Closemissile1tansheEntity → CloseMissileexplodeProcedure → TaovHeBlast:129 |
| light_ir_b | MianbaosModernwarfareModEntities | 无区块标签 | 破坏 | Closemissile2tansheEntity → CloseMissileexplodeProcedure → TaovHeBlast:129 |
| light_ir_c | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Closemissile2tansheEntity → CloseMissileexplodeProcedure → TaovHeBlast:129 |
| littlebomb | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | LittlebombEntity → LittleBombexplodeProcedure:62 |
| littlebomb_2 | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Littlebomb2Entity → LittleBombexplodeProcedure:62 |
| medium_bombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 逻辑目录 | 破坏 | MediumBombtansheEntity → MediumBombexplodeProcedure:52 |
| medium_radar_a | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Missile2tansheEntity → Missile2explodeProcedure → TaovHeBlast:129 |
| missile_2tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | Missile2tansheEntity → Missile2explodeProcedure → TaovHeBlast:129 |
| missiletanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | MissiletansheEntity → MissileexplodeProcedure → TaovHeBlast:129 |
| mk62_mine_entity | FleetRegistry | 无区块标签 | 破坏 | NavalMineEntity → NavalWarhead:64 |
| mortarairbursttanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | MortarairbursttansheEntity → MortarairbursttrailProcedure:75 |
| mortarfiretanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | MortarfiretansheEntity → MortarfireammoexplodeProcedure:44 |
| mortargasammoexplodeentity | MianbaosModernwarfareModEntities | 其他/待核对 | 待核对 | MortargasammoexplodeentityEntity |
| mortargastanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | AI回调 | MortargastansheEntity → MortargasammoexplodeProcedure:54 |
| mortarlaserguidedtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | MortarlaserguidedtansheEntity → MortarammoexplodeProcedure:43 |
| mortarsmoketanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 待核对 | MortarsmoketansheEntity |
| mortartanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 破坏 | MortartansheEntity → MortarammoexplodeProcedure:43 |
| naval_ap_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 破坏 | NavalApShellProjectile → NavalFuzedShellProjectile → NavalWarhead:64 |
| naval_ap_shot | RadarAddonMod | 无区块标签 / CBC/RPL | 破坏 | NavalApShotProjectile → NavalApImpact → NavalWarhead:64 |
| naval_he_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 破坏 | NavalHeShellProjectile → NavalFuzedShellProjectile → NavalWarhead:64 |
| naval_nuke_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 远程 | NavalNukeShellProjectile → TaovNukeStrike → CampaignNuke:35 |
| nuclearbombtanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 远程 | NuclearbombtansheEntity → TaovNukeStrike → CampaignNuke:35 |
| nuclearcruisemissiletanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 远程 | NuclearcruisemissiletansheEntity → TaovNukeStrike → CampaignNuke:35 |
| nukeshrapnel | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | AI回调 | NukeshrapnelEntity → Nuke_shrapnel_explodeProcedure:22 |
| ordinance_missile | RadarAddonMod | 无区块标签 / 逻辑目录 | 破坏 | OrdinanceMissileEntity → OrdinanceWarhead → ClusterSubOps:310 |
| p15_cruisemissile | FleetRegistry | 无区块标签 / 票标签 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| p800_cruisemissile | FleetRegistry | 无区块标签 / 票标签 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| patriot_pac2_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| patriot_pac3_mse_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| pbk500 | PbkContent | 无区块标签 / 票标签 | 破坏 | PbkBombEntity → PbkBlast:30 |
| portableantimissilemissiletanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 事件 | PortableantimissilemissiletansheEntity → PortableantimissilemissiletansheexplodeProcedure:51 |
| portableantitankrockettanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 远程 | PortableantitankrockettansheEntity → BreadRpgRocketOps → PortableRpgHeatExplode → BreadRpgTerminal:68 |
| portableantitankrockettanshe_2 | MianbaosModernwarfareModEntities | 无区块标签 / 票名称 | 远程 | Portableantitankrockettanshe2Entity → BreadRpgRocketOps → PortableRpgHeExplode → BreadRpgTerminal:68 |
| quad_modular_missile | QuadRegistry | 无区块标签 / 票名称 | 破坏 | QuadMissileEntity → OrdinanceMissileEntity → OrdinanceWarhead → ClusterSubOps:310 |
| r37m_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| rap_shell | RadarAddonMod | 无区块标签 / CBC/RPL | 破坏 | RAPProjectile:230 |
| rgm84_cruisemissile | FleetRegistry | 无区块标签 / 票标签 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| rim162_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| rim7_portableantimissilemissile | AmRegistry | 无区块标签 / 票标签 | 事件 | SeaSparrowPortableantimissileEntity → PortableantimissilemissiletansheEntity → PortableantimissilemissiletansheexplodeProcedure:51 |
| rocket_shrapnel | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 待核对 | RocketShrapnelEntity |
| rocketstanshewu | MianbaosModernwarfareModEntities | 无区块标签 / 逻辑目录 | 破坏 | RocketstanshewuEntity → Rocket_explodeProcedure:62 |
| s25o_rocket | FleetRegistry | 无区块标签 / 票名称 | 破坏 | S25RocketEntity:84 |
| s400_40n6_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| s400_48n6_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| s400_9m96e2_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| shellrackexplodetanshe | MianbaosModernwarfareModEntities | 无区块标签 | 待核对 | ShellrackexplodetansheEntity |
| shrapnel | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 待核对 | ShrapnelEntity |
| shrapnel_2 | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 待核对 | Shrapnel2Entity |
| sm6_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| smokelauncherammoentity | MianbaosModernwarfareModEntities | 其他/待核对 | 待核对 | SmokelauncherammoentityEntity |
| smokelauncherammogo | MianbaosModernwarfareModEntities | 无区块标签 | 待核对 | SmokelauncherammogoEntity |
| soldier_grenade | SoldierContent | 其他/待核对 | 事件 | SoldierGrenadeEntity → SoldierGrenadeBlast:12 |
| spbe_k | PbkContent | 无区块标签 / 票标签 | 破坏 | PbkBombEntity → PbkBlast:30 |
| spike_tvguided | FleetRegistry | 无区块标签 / 票标签 | 破坏 | SpikeTvguidedEntity → AgmexplodeProcedure → AgmVsBlastHelper:45 |
| tank_apfsds_round | RadarAddonMod | 无区块标签 | 待核对 | TankApfsdsProjectile |
| tv_guided_tanshe | MianbaosModernwarfareModEntities | 无区块标签 / 票标签 | 破坏 | TvguidedtansheEntity → AgmexplodeProcedure → AgmVsBlastHelper:45 |
| vikhr_missile | FleetRegistry | 无区块标签 / 票名称 | 破坏 | FleetCruisemissileEntity → BombexplodeProcedure:53 |
| warium_frag | RadarAddonMod | 其他/待核对 | 待核对 | WariumFragEntity |
| ww2_contact_mine_entity | FleetRegistry | 无区块标签 | 破坏 | NavalMineEntity → NavalWarhead:64 |

来源于注册实体以外的逻辑子弹药

- ClusterSubOps 的拆分队列由 ClusterSubDetonation 记录，每次接触单独提交 WeaponDestruction。临时队列在维度卸载、服务端停止时清除，连续无法确认地形时有超时清理。
- CBC 子母弹另行派发。ClusterMunitionProjectile 优先调用 CbcMsApSpawn 生成外部动能弹，回退 ClusterSubProjectile。回退弹使用 ClusterFlight 和 PbkTrace，按真实碰撞或满 60 个飞行 tick 引爆。外部动能弹仍需独立核对。
- PBK 与 SPBE-K 走 PbkBombEntity。ChunkFreeWeapons 让自定义 tick 独占碰撞。低空未确认时暂停物理与引信并申请短票。需实机核对高空近似地表上方的玩家建筑、失效票、船体、涉水与每个子弹的单次 PbkBlast。连续 3600 tick 无进展时安全清除。
- GhostMunitionSim 旧入口返回 false。它不能作为当前弹道已覆盖的证据。

各类候选统计为 AI回调 6、事件 7、分裂 1、待核对 17、破坏 92、远程 7。
