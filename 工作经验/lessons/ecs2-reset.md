# ECS“失效”：近防被压哑、战役弹拒射、拦截弹 400 格丢锁

- 状态：静态复核 + 替身回归已证；游戏待验。owner：Opus 10-26 ECS-2
- 适用：ECS/近防炮/面包垂发/舰队防空/RCWS；integrate-20261014；核验 2026-10-26
- 检索词：ECS失效 近防哑 invalidThreat 战役导弹不拦 OFF压炮 ecsBeat 400格丢锁 准则 半自动
- 来源：[ECS-2 卡](../../docs/ai/tasks/2026-10-26-ecs2.md)；`test_ecs2_e0.py --old` 在 ddd81f49 两项失败

## 事实与根因
1. 未绑天线/雷达失效/仅观察：`stopObserving` → `dispatch(OFF)` → 每炮 `notifyEcs(OFF,null)`，`ecsBeat>0` 时近防炮不本地搜索。ECS-1 后未重绑的老台把整船近防炮压哑；AUTO 下未分配的炮也被占。
2. 扫描用 `ActiveMissileIndex.resolve`，交战/老化用 `level.getEntity(uuid)`：战役逻辑弹、虚拟弹 `FAIL invalidThreat`。
3. `ApsInterceptorGuidance.resolveLocked` 超 400 格删锁：×2.5 弹速下发射窗口仅十几拍，10 拍一扫常只剩一两次机会（未改）。
4. 按名字识别：炸弹/火箭/迫弹不进航迹；舰队防空弹只制导 VS 船；RCWS 机枪弹不碰导弹。

## 修复与无效尝试
- 近防：OFF/无雷达/未分配 → `releaseEcs()`；只有准则“禁射” `hold()`。
- 威胁一律 `ActiveMissileIndex.resolve`；拦截弹仍按实体 id。有威胁 5 拍一扫。
- 中层上限 400（导引头），外层舰空打飞机，内层近防。命中只认回执，消失记“丢失待核”。
- 无效：VLS 门槛放到 1 km（第一拍丢锁自毁）；给舰队防空弹指派导弹（只认 `target_ship`）。打导弹需改制导，交专责。

## 下次如何验证
1. 未绑天线老台旁近防炮对 180 格内来弹开火。
2. 绑天线全自动，战役岸防导弹 400 格内被拦，日志“命中”或“丢失待核”。
3. 半自动：卡片确认/否决/改派，超时自动，舱内 `\` 全部确认。
4. `python tools/ai/test_ecs2_e0.py --old` 为 EXPECTED-FAIL，`test_ecs2_core.py` 全过。

## 定位入口
`ecs2/Ecs2Station`、`ecs2/EcsPlanner`、`aps/CiwsGunControl`、`aps/ApsEngagementCoordinator#threatEntity`；前置 [ECS 观测授权](ecs-observation-authority.md)。
