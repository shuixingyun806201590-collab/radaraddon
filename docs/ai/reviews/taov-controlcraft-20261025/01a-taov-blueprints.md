# TAOV：jar 内真实载具、资源池与航母

证据：直接从用户 jar 读12个 ai_schematics NBT 的根 schematicsKey、saved_be_tags、block_data、offset_palette，不依赖文件名猜测。完整记录及每个 NBT 的 SHA 在 [JSON](evidence/taov-blueprint-controllers.json)；[提取器](evidence/extract-taov-blueprints.py)可重跑。只读 jar；没有扫描存档或运行资源包。

## 已携带的脑与执行器

- taov:blank：1方块，只有蓝图锚点；taov:loader：135方块，有 ai_manager，没有战术脑。
- taov_core:dragonfly_heb / dragonfly_her / dragonfly_t：各169个保存方块，均1个旧 ai_air＋1个 ai_flight＋1个旧 ai_weapon＋1个 ai_manager。
- admiral_cainiao、affinity、archer、atlas、fracture、pierce、vulpecula：均 naval_navigator＋ai_helm＋ai_manager；前六个名称中除 pierce 外及 vulpecula 带旧 ai_big_cannon_controller，分别6/3/2/2/2/2个控制器。
- pierce：5353个保存方块，2个 ai_spawner，无上述炮控；这就是可追到的航母补充飞机入口。
- 这12个蓝图都没有 experimental_ai_air、experimental_ai_weapon、experimental_big_cannon_controller，也没有 vscontrolcraft:ai_jet/ai_cruiser。

所以“新体系已注册”“这个 jar 内置蓝图在用新体系”“运行整合包正在使用新体系”是三件不同的事。前者有代码证据，第二项在这12张内置图上不成立，第三项尚未核查外部资源/运行现场。

## 飞机配置不是类默认值

按 [AIWeaponEnum 序号](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air_weapon/AIWeaponEnum.java#L9)解读 NBT weapon_type：heb=5=HE_BOMB，her=1=HE_ROCKET，t=6=TORPEDO。

- heb：速度/理想速度32，离场距离280，平飞接近高度60，最终高度30；武器容量1、重装200 tick、发射间隔0。
- her：速度/理想速度30，离场距离200，平飞接近高度50，最终高度30；武器容量2、重装200 tick、发射间隔0。
- t：速度/理想速度30，离场距离300，平飞接近/最终高度20；武器容量1、重装200 tick、发射间隔0。
- 三者都开船线速度/角速度继承，初速2、散布12、寿命200、dive=false；配置值只是算法输入，不是经过本轮实机测出的性能。

这三图未装机炮。旧空战分支 AttackAirAction 必须找到 AUTOCANNON/CANNON/DUAL_CANNON，单有 ai_air 并不能让炸弹或鱼雷自动变成空战武器。

## 资源闭包实际存在缺口

jar 内 ai_vehicles 仅3个 JSON：[common_ship](../../reference/decompiled/taov-0.7.21/resources/data/taov_core/ai_vehicles/common_ship.json)只列 taov_core:thunder；raids 列 taov:prismarine/auriferous；sea_pickle_harbor 六条都指向 thunder。三种 SchematicKey 均不在上述12个内置 NBT 的实际根 key 中。

[AIVehicleUnitLoader](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_spawner/AIVehicleUnitLoader.java#L28)从 data/<namespace>/ai_vehicles 读类别，key 是 namespace:资源路径，数组内容形成单位列表；[AIServerSchematics](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/data/schematic/AIServerSchematics.java#L55)按 NBT 内 schematicsKey 注册，不做 thunder→其他船名的映射。useSchematicData 默认 true；[补充/覆盖顺序](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/unstable/data/schematic/AIServerSchematics.java#L176)先读资源管理器 ai_schematics，再读 server.m_6237_()/ai_schematics 文件夹，已经由data读过的同文件名跳过，同key后来者也跳过。

**结论仅是此 jar 的内置 pool→blueprint 引用不自足。** 运行资源包、其他 mod 或外部目录可以提供缺项；本轮没有读这些，不断言当前游戏刷新必然失败。技术卡应要求先输出“资源来源、最终 key、缺失引用”，再允许启动训练/战役。

## 航母部署链

pierce 的两座生成器保存 FIXED（枚举0），分别指向 dragonfly_her / dragonfly_t；activate=true，附近玩家600格，spawnRange=50，spawnHeight=150，spawnDuration=2400，每座 maxAICount=1。

[生成器 tick](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_spawner/AISpawnerBlockEntity.java#L62)初始化随机0–199计数，递增到300后才走 VariableTicker；[scheduleSpawn](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_spawner/AISpawnerBlockEntity.java#L95)先清理已回池ID，检查附近玩家/本座名额，再取固定蓝图或按强度筛池，计算点、合并母舰 blackboard、统一 spawn、成功才记ID。spawnHeight 在代码中直接作世界 Y，positioningMode 在这条方法未被消费，不应向用户许诺已有随母舰相对高度起飞模式。

[母舰信息继承](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/util/TaovAISpawningUtils.java#L411)只复制 hasBelonging、belongs、faction、allies、targetingType；未见在此传递护航编队任务、目标分工、同拍交火协调。它是飞机补充点，还不是完整航母联合作战控制中心。

建议复用其“资源型单位→蓝图槽→部署回执”结构，补 deploymentId、母舰关系、任务token及机场/航母库存事务；不能把生成成功通知当成起飞、武器就绪或完成攻击。
