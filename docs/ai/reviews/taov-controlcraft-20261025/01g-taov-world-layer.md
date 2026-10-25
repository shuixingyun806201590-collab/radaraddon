# TAOV：世界经济、舰队任务和新岛屿原型的边界

本篇补全“敌人从哪里来”，避免把生成器只看作随机刷船。仍是用户 jar 的静态阅读；没有读存档或运行配置。

## 1. 世界状态是持久输入

WorldEventRefresher 在主世界日时钟 `%24000==1145` 增加days，按配置天数刷新世界事件、团队统计和周期属性。世界事件、紧张度影响生成器的池和强度，不是根据单架飞机战斗奖励直接训练。依据：[WorldEventRefresher:55](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/workers/WorldEventRefresher.java#L55)。

旧岛屿/阵营/舰队分别使用 SavedData。TaovIslandStatsStorage 序列化 map，key 为 taov_core_island_stats_storage；TaovFleetStorage 为 taov_core_fleet_storage。舰队启动恢复会把 deployedShips转回reservedShips，清部署ID，删除无库存舰队；与 AIPool启动回收相配套，不会恢复上次每艘船的战术阶段。依据：[TaovIslandStatsStorage:78](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/data/islands/TaovIslandStatsStorage.java#L78)，[TaovFleetStorage:51](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/data/islands/fleets/TaovFleetStorage.java#L51)。

## 2. 经济到库存、舰队到实体

IslandWorker 从服务端END入口运行：主世界每6000tick更新岛屿和战役，每1200tick更新舰队，黑板同步每100tick；无玩家时跳过相应模拟。岛屿生产、财富、发展、敌我关系影响工厂、船坞、机场与舰队派遣。机场库存包括 fighters/attackers/bombers，机场等级/生产力及机械零件产生补充量，轰炸机产量为其余一半。库存不是已经存在的物理飞机。依据：[IslandWorker:73](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/workers/IslandWorker.java#L73)，[IslandWorker:363](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/workers/IslandWorker.java#L363)。

舰队派遣按任务权重及阵营/总上限选择贸易、科研运输、打捞、征服、攻击安全点、资源任务等，失败增加 dynamicFleetRate，成功清零。tickFleets 按抽象pos、vel、路点推进任务，已部署实体时另作速度修正；无路点/无单位触发任务完成或失败回调。抽象战略移动不等于把真实VS船瞬移；玩家附近由 ShipGenerator 把reserved库存逐艘转成AIPool实体，随后的机动交导航器。依据：[IslandWorker:627](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/workers/IslandWorker.java#L627)，[ShipGenerator:64](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/workers/ShipGenerator.java#L64)。

AIManager 的损毁原因进入 TaovBattleUtils.updateDestruction，世界层更新战役进度；母舰生成器继承阵营/归属，但单机目标器是否遵守仍取决于各自实现。任务资产、舰队库存、物理部署、战斗脑应分别记账，不应把“库存消失”一律当击杀。

## 3. experimental_island 不等于上述系统升级完成

IslandLevelRuntime 已接END tick：每拍施工/投影服务，每200tick做一次岛屿模拟。它持有 MapBackedIslandRepository、建筑占位/索引/脏标记；IslandCoreBlockEntity初始化/lazy tick调用 ensureTestIsland，以核心位置创建测试岛、排测试施工任务。依据：[IslandLevelRuntime:96](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_island/runtime/IslandLevelRuntime.java#L96)，[IslandLevelRuntime:175](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_island/runtime/IslandLevelRuntime.java#L175)，[IslandCoreBlockEntity:53](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/experimental_island/core/IslandCoreBlockEntity.java#L53)。

当前入口使用内存仓库，level release移除runtime；本条调用链未接旧TaovIslandStatsStorage或AIPool，也未查到把该测试岛产物转换为敌机任务的生产调用。故只能确认建筑模拟原型运行入口，不能把文件夹存在写成新岛屿联合作战已经接通。若承接应先定义持久化、迁移、物理部署及回收契约，禁止默认把旧岛屿改成新原型。

## 4. 船威胁评价也不是雷达

ShipThreatService 按船附件缓存设施分类，脏时排扫描。目标偏置为 log1p(攻击评分)×攻击权重 + log1p(资源评分)×资源权重 + log1p(弱点评分)×弱点权重；放置、破坏、爆炸更新条目。它是物理船组成的价值特征，不是传感器探测到的敌方能力。新机候选器直接调用此服务，用作目标排序。依据：[ShipThreatService:31](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/foundation/threat_eval/ShipThreatService.java#L31)。

建议世界导演只决定可用兵力与任务预算；舰队/编队层分角色；单机层用有限观测执行。对不可见敌船直接读武器价值应明确属于难度规则或禁用，不应伪装成AI通过训练“推断”出来。
