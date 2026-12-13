# 摩托化炮击名额与原生炮弹生命周期

- 状态：源码/受控行为台架/API 编译验证；原整合包 CBC 5.8.3edited 实机待验。
- 检索词：摩托化 火炮 小口径 HE 全服一个名额 原生 CBC 卸载 维度 误释放 卡死。
- 任务：[MOTOR-ARTY](../../docs/ai/tasks/2026-12-13-motor-artillery.md)。

## 已证事实

电台的一轮小口径 HE 是 5 发、8 tick 间隔；80m 为以固定目标点为中心的均匀圆盘半径。旧玩家任务最后发射即结束，不能用其任务存在性代表炮弹仍在飞。旧 MiluStrikeCannon 忽略 addFreshEntity(false)，会把失败当成功。本轮共享入口改为返回真实入世实体/失败，原玩家调度仍保留。

## 不变量

1. 摩托化身份来自生成订单 MotorSquad.ORDER，不能由名字、武器或当前人数猜。全服唯一任务放服务器自己的 overworld SavedData，不能按城/班/玩家分别建锁。
2. 取消、失败、调用者消失、任务超时只停未发部分；已发原生弹按真实实体终结。不能用固定寿命、getEntity(UUID)==null 或最后发射代替终结，也不能 discard/pin CBC 弹解除锁。
3. Forge join 回调早于最终入世确认。原生引用未 removed 仍可能是被后续 handler 拒绝的候选，必须核对 isAddedToWorld 或实际索引；发射异常先恢复真实引用再做已加载缺失确认。
4. MC1.20.1 getEntity(UUID) 只查 visibleEntities；areEntitiesLoaded 只表示读取完成。无引用的记录必须同时确认实体区块处于 ticking，才能按连续缺失清理过时记录。HIDDEN/未读区块保留名额。
5. MC1.20.1 changeDimension 先把同 UUID 新实例加到目的世界，再移除源世界旧实例。旧实例迟到 leave/terminal 不得覆盖或删除已经绑定的新实例。
6. 等待任务随非持久士兵在重启时取消；已发弹 UUID、维度、区块及任务标识保存。实体原生标签恢复追踪，不增加主动地形加载。所有可变运行引用都由当前服务器持有，无跨存档 static 缓存。
7. CampaignSource 沿用士兵 stamp() 的 long 来源码，不能借玩家 UUID/任务或借用真实战区单位 ID。

## 证据与限制

专项在 tools/ai/motor_artillery_20261213/，含真实旧源的拒绝入世反例、生产协调器/电台的受控台架、API 编译输入哈希和独立审查。台架的 NBT 往返不代表真实世界文件保存或 CBC 物理实测。发行仍须原机完整 reobfJar --offline 与 sealCores，以及任务卡所列双端游戏场景。

