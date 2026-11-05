# 原创航弹/挂架接入（ART-INT-1，11-04）

[吊舱](heli-ircm.md) · [集束触地/燃烧效果](bomb-impact-fx.md)

- 卡：[ART-INT-1](../../docs/ai/tasks/2026-11-04-art-int1.md)；重弹 240/540/870 见[续篇](art-bombs-heavy.md)。状态：离线测试过，编译/实机待验。
- 外观换皮、行为复用：新弹实体继承现有 bread 实体（`KgBombtansheEntity extends BombtansheEntity`），爆炸/阻力/安全引信全走原路径；`TaovHeBlast.bombHe` 按**类名子串**判档，新类名必须保留 `bombtanshe`，且不能含 `cluster/medium/little/jdam/highresistance`。
- `MunitionTypes.CATALOG` 按**精确类**匹配：子类不会进逻辑弹运行时（与燃烧/集束/PBK 一样）；要进须先跑 EW-10。
- 挂架种类只在 `LaserPodRackScan.classify` 一处判；子类挂架要排在父类之前（满挂架 23 先于空挂架 2）。无 BE 的方块自动走 paletted 扫描；有 BE 的走 chunk BE。
- 挂架发射有 5 条路径：`LaserPodRackScan.fire`（FCR/瞄准具/AI）、红石、`RackMunitionLaunch.createArrow`（机械动力装置）、`MountableWeaponRack.nextAfterFire`、`RackLoadMap.nextLoaded`（装填/机械臂）；NB-1 出生点另在 `NordenRackGeometry.spawn`。漏一条就会出现“装置上丢出面包弹”或“装不上”。
- 美术 OBJ（前 -X、上 +Y、Blockbench 底左 UV）进 Forge OBJ 要把 v 翻成 1-v、`flip_v:false`（同 `import_supply_pallet.py`）；动画件用 SamModels：`missile_N` 节点随 mask 隐藏，`launch` 轨按 `ages[cell]/20` 秒采样。
- 多发挂架的出生点与绘制位置要用**同一条变换链**测试（测试直接解析渲染器的 pose 操作），四个朝向都比；只比北向会漏掉左右手性错误。
- 无效试法：让子类方块继承 `BombrackBlock/RackBlock` 会带上 bread 的 BE 类型（构造器写死类型），新方块不在其 validBlocks 内，不采用。
- 集束子弹数集中在 `ClusterSubOps`：默认路径（bread 罐）与显式数量路径（模块化弹头）分开传散布，改默认数时别连带改了 `OrdinanceWarhead`；`test_cluster_sub_ops` 用 javac+桩跑生产代码，本容器可用来做无依赖的编译级验证。
- 新发射箱优先做成 `FleetLauncherKind` 追加项：CBC 炮座组装/发射、FCR、装填、多格碰撞都已现成；要补的只有 `FleetFootprint`、`FleetLaunchGeometry`（弹头位置，相对锚格中心）、`FleetModels.authoredLauncher` 分支、物品图标尺寸。fleet 若干 javac 桩测试在基线即失败，比对时先在干净 worktree 跑基线。
- 反导拦截弹靠**名字**认己方：`ApsInterceptorGuidance.isInterceptor`（类名含 antimissile）、`IncomingMunitionFilter`/`MissileBurnout`/`FcrStrikeTracker`（含 portableantimissile）。新拦截弹子类的类名和实体 ID 都要带这些子串，并进 `missile`/`no_effect_by_aps` 标签，否则会被自家 ECS/近防当来袭弹。追加挂架种类字节或舰队弹种要升主通道/舰队通道协议（Vikhr、S25O 先例），并同步各“当前协议”测试。
