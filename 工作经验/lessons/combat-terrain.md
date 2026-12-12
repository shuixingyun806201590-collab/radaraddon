# 交战后 ItemEntity 与收轮地形
1.20.1 Forge 47.3.32，3e4479f7e。旧采样 1797068326245 第 362457 ms 后 2543 ms 内 16 个单次交换帧平均分配 43.44 MB。栈见 ItemEntity 移动查询。不能由此推断物品占全部开销。
- DestructionDrops.roll 拒绝 VS 方块本体，setBlock 的 onRemove 仍可触发箱子掉落，邻接更新也可能创建物品。只改 loot 概率无法覆盖。按爆炸快照判定，在对应移除及邻接回调内用线程局部计数拦截新物品并 finally 复原，勿清扫周围物品。新事件钩子不覆盖其他模组稍后自发的抛物。
- ChunkMap 半径零需要显式排除中心。LocalPlayer.tick 首个 hasChunkAt 会跳过乘客更新，需核对正式方法名及真实乘坐输入。实体移交和地形恢复分开测试。
- 离线测试、例外、采样命令和实机待验见[任务卡](../../docs/ai/tasks/2026-12-12-combat-terrain.md)。单次交换少于 100 帧只看均值和尖峰，另取长窗口测 1% low。
