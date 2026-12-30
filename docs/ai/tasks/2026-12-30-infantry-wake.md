# 步兵刷新、卸载恢复与行军

guard-50 · D:/CodexBuilds/flow1228 · fix-infantry-wake-1230 · 基线 811828674bb6。仅本地，未部署。

- SiegeInfantry 以休眠距离减 8 格为刷兵上限，现为 152 格。普通班和模板班统一分格。无目标班下一次调度重选扇区，防止重复恢复增加编制。
- RemoteSquads 每拍最多尝试自动唤醒一班。拥挤的城区新班按班号选取半径 17 格的锚点，旧班优先恢复各轴 ±24 格以内的相对偏移。落点不足保留整班。CampaignCitySiege 提供只读街高。[边界与排查](../../../工作经验/lessons/2026-12-30-infantry-wake.md)
- SoldierBrainGoal 直行依次尝试 16、8、4 格，再试左右 35°、70°。15 刻后位移不足 0.65 格或路径失败时，下一次获准后换候选点。
- build/infantry30 下为离线证据。SpawnChecks 592、WakeCheck 486、MarchCheck 963。提取生产方法，模拟区块、实体及导航，使用现有连通和预算实现。6 班分拍落到 36 个不同格子，40 次分批恢复无重复。
- 仓库 SoldierChecks 的 motor、squads、queue 共 111 项通过。追加 budget、soldier2 后基线和本轮均为 371 过、2 失败。旧预算预期每刻 4 次，当前为 8 次。另有交火换掩体断言失败，保留既有逻辑和测试。
- 未进游戏。联机待复核城市边缘往返、多班靠近、街道绕障和长时间的分批卸载。
