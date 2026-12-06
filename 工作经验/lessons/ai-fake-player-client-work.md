# TAOV 假驾驶员的无效客户端工作

适用：Minecraft 1.20.1、TAOV 0.7.21、AiBoundFakePlayer。任务卡：[2026-12-06](../../docs/ai/tasks/2026-12-06-ai-fake-player-client-work.md)。

实际字节码确认假驾驶员每拍调用 ServerChunkCache.move，不执行完整真人玩家 tick。TAOV 在 updateChunkTracking 内层取消发包，不能消除 ChunkMap.move 外层按视距枚举区块及分配临时对象。相同 move 还遍历所有实体，尝试把它们发给假客户端。

裁剪发送循环必须位于 section、DistanceManager 和 PlayerMap 更新之后，不能提前取消整个 move，否则会破坏加载/位置登记及 VS/C2ME 后置逻辑。实体候选保留假驾驶员自己的 tracker，让真人仍可观察它；TrackedEntity.updatePlayer 接收者门同时清理旧 seenBy 配对，防止裁剪后残留监听关系。只匹配 TAOV 精确类型且为 Forge FakePlayer，控制学相机和其他假玩家保持原逻辑。

正式包无实际 refmap，注解中的 Mojmap 方法名不会因为 reobfJar 成功而自动可用。此次隔离启动直接检出 move 目标缺失；核对正式 SRG 的 m_140184_、f_140126_，以及内部类 m_140497_、f_140475_、f_140471_ 后显式指定。require=1 保留，失败候选不部署。整合包访问变换器还会开放原版内部字段；Shadow aliases 对非私有目标非法，因此实际字段直接使用正式 SRG 名，不能仅凭原始 jar 的 private 判断别名安全。

专项已通过：helper 21 项、观察关系 2005 项及三个故障反例。它们证明裁剪和清理逻辑，不证明 FPS 提升；真正收益需要足够内存下的同场景帧率/线程采样。累计命中命令 /radar_ai fake_work 也不等于 FPS 结果。当前最终原生验收结果以任务卡为准。
