# N90M / Z90M 武器接入与有限 APS

- 任务：[NZ90M-COMBAT](../../docs/ai/tasks/2026-12-13-nz90m-combat.md)；源码与专项验证已完成，完整打包/实机未验。
- 检索：N90M Z90M 管理块 炮塔胶 APS四发 sealed campaign 虚拟化 装填8秒 5.5秒。

## 已确认的约束

1. N90M 原始 core 在炮塔胶区。两个 TAOV 管理块入车体时必须同时移 core、恢复原位装甲，并保留8个胶实体；Z90M 原生主武器是 heavy RCWS。武装后的 `localHeading` 仍要读原 WEST core，不能因 kind 不再是 unarmed 就按另一种车朝向。
2. 只有 T72 可以补 reference turret。N90M 使用自己的 CBC 原件；`cannon_mount → cannon_companion → inertiaMass → initialMass` 同一次调用完成。损伤后的已初始化炮塔不得再次重设满血质量。
3. N90M 原件炮耳 x=2、末节炮管 x=-7。已核固定 CBC fireShot 原生 spawn 算式，专用 spawnOffset=9；不照抄旧通用注释。
4. 免电/红石与无限弹药必须分开。封闭发射器只减现有库存；车体核心记录全车总预算，战役单位记录同一逻辑车辆预算。拦截立即同步，扫描结束再次协调，`toVirtual/lost` 释放前快照；修复/重建/存读不能回满。真正新车的新身份可有四发。
5. 炮射后110tick、MG空带160tick、Z90自动炮空箱110tick；成功发射才写冷却，保留自动炮射速。核心实例与船号联合识别；池复用、世界退出、失联、时间倒退必须清运行时或恢复安全冷却。
6. 复用 GroundIfvTargets 的玩家/FriendlySoldier归属和当前敌我复核。每次开火重新判身份及友军弹道；手动让权/停火不关闭 APS。

## 证据边界

[证据索引](../../tools/ai/nz90m_ai_20261213/README.md)含原件反查、完整生产行为、原生 MC NBT、35类真实MC/Forge API以及旧版反例。TAOV/CBC/VS缺失运行库和未改兄弟类边界明确，不应将它们表述成实际世界装配或完整reobf通过。
