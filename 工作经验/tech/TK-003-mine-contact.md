# TK-003 已武装水雷接触漏判

- 状态：未解决（已修代码可证的漏判，用户所述全局失效仍待实测）｜首次：2026-10-16｜耗时：1轮
- 关键词：水雷、已武装、投放中擦船、不爆炸、NavalMineEntity、NavalMineContact
- 牵涉模块：fleet、VS船体碰撞、destruction起爆入口
- 任务：[接触检测续修](../../docs/ai/tasks/2026-10-16-mine-contact.md)

## 症状
用户报告投放动画未结束时船擦到水雷，此后所有水雷不爆；空手右键显示已武装。
运行包为b8e19b49，未含628c7270的新轨道时钟。海猴latest.log 7338–7486行有此前power=8的成功起爆；本次检索没有NavalMine异常或blast start cancelled记录，不能证明共享状态锁死。

## 已证缺陷与未证根因
- 628c7270的NavalMineEntity.detect：每4tick、实体move之后才检查；26条定向短射线之间存在几何空隙，不能代表整个触发球与薄/局部船壳的接触。
- detect已经持有船对象，却再走clipShip→getLoadedShipById。VS2ReflectionHelper中getLoadedShips/getById使用单个全局Method缓存，invoke失败返回null；若接收对象类型不兼容，会被当成未命中。此为代码风险，未从运行现场证实其触发。
- NavalMineState.spent和wetTicks是每个实体的实例字段；未武装时的普通接触不设置spent。起爆拒绝后该实体会消失，无法解释持续存在且仍可查询已武装的全部水雷。

## 不变量
- 先正常武装再接触检测；不得因提前碰撞永久禁止后续检测。
- AABB只粗筛；必须用已加载船体碰撞形状确认触发，空船壳包围盒不算命中。
- 直接使用粗筛得到的船对象，经VsPhysics同一帧变换；不要丢掉对象后重新查询ID。
- 数据未知只在当次返回未知，后续重试；不强载区块、不设置全局禁用标记。
- 不修改破坏授权/防自伤规则，不叠加伤害；诊断不得静默吞异常。

## 无效试法
尚无运行验证；不能仅增大爆炸威力、关闭武装条件或将整艘船AABB当命中来掩盖漏判。

## 回归保护
本轮依用户先前“不用测试”要求，不跑测试套件/游戏。待验：未武装时擦碰后仍能武装起爆；薄船壳擦边、局部重叠、船内空气不误触；不同水雷互不影响；区块数据恢复后重新检测。
空手右键新增[naval-mine] inspect服务端日志：armed/spent/wetTicks/lastCheckAge/ships/unknown/pos，用于区分未运行检测、无候选、缺数据、实际未接触。
