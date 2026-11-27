# HSE-VIS-1 implementation candidate

基线 b9e701f43，独立分支 feat/hse-vis-detached-munition；未合入 FLY-1 未审分支、未部署。原任务卡验收条款不改。

- A：LOWEST 生成队列、256 上限，END 在 runtime.tick 前接管仍存活/已加入世界的未 ticking 区块实体。沿旧 adopt 和 representation change。
- B：新增 COMMON radaraddon-munition.toml / logicalMunitionsDefault=true；SavedData radaraddon_munition_runtime_v1 新增 operatorOff，旧 enabled 语义保留；命令持久覆盖。
- C：弹药独立通道 8→9，ID 3 MunitionEventPacket，旧 ID 0–2 不改，主通道不动。有限值、范围、维度校验。瞬时 visualEventSent 只用于表现，不改毁伤。提前事件仅限已确认 DETONATE 的非船体地形接触；自定义接触处理器可能 CONTINUE/PENETRATE，不提前假报爆炸。该边界请审查方确认。WATER/DUD 编码保留，本轮没有新增其发送点；爆炸特效/距离延迟声音用独立客户端队列，8 声音上限。
- D：玩家/同载具玩家与目录内实体的未编译分区补画，首人称本地玩家不画，沿既有 ParachuteSkippedDraw 判据与独立缓冲。
- E：无记录且无旧 known 时提前返回；有旧记录时仍走删除包。

待验：Forge 47.2.0/47.3.32 API 编译、六类发射点顺序、全套已有回归、SavedData 旧档、事件去重（重启之间不保证）、近远音画和光影表现、与 FLY-1 合线后的接管顺序、零分配与帧时。此候选未在真实游戏或完整 checkout 编译。审查方应跑卡中全部验收；不要以源文件检查替代真实回归。