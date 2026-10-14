# 导弹打船不破坏方块：爆心用了船坞坐标

- 日期：2026-10-14｜状态：已修代码，运行待验｜分支 `eo-fixes-20261014`
- 现象：导弹爆炸有伤害和特效，但船上（以及同一发的地面）不掉方块。
- 根因（读代码确定）：约 38 个 bread 导弹实体把 `blockHitResult.getBlockPos()` 传给爆炸流程；打在 VS 船上时这是船坞坐标（约 ±2.8e7）。`WeaponDestruction.highExplosive` 没换算，破坏服务在 2.8e7 处找不到船，地形采样把船块当空气；射线碰到未加载船坞区块会一直等租约（船块不申请租约），整个任务不提交。旧路径 `TaovHeBlast` 会按坐标找船，0b276d9 换成服务后丢了这一步。
- 另一个永久卡死：世界包围盒为 null 的船被加进每次查询，`resolveDomains` 等它有边界，一艘这样的船卡住所有爆炸。
- 修复：`WeaponDestruction` 所有入口用 `BlastWorldPoint.worldOrNull` 换算爆心（定向爆炸方向一并转到世界系）；船域/船格最多等 100 tick，过后跳过该船、地形照常破坏；null 边界船不再进入查询。
- 验证：`test_weapon_destruction.py` 3133 项通过（桩里无真实船，换算路径未被测到）。需进游戏：导弹打 AI 船、打地面各一发，`/radar_destruction status` 看 applied 增长。

## 掉落物上万（同日）
- 现象：一发炸弹后地上掉落物上万，帧率 21、最低 0。
- 根因：破坏服务提交时 `destroyBlock(p,true)`，每碎一块都掉物品；原版爆炸按 1/威力 概率掉。
- 修复：`DestructionDrops`：船上方块不掉；地面按 1/威力，单次爆炸最多 48 个；容器内容照常洒出（方块移除时）。`test_destruction_drops.py` 6 项。
