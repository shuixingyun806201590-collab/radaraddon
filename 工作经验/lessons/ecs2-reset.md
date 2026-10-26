# ECS“失效”：近防炮被压哑、战役弹永远拒射、拦截弹 400 格丢锁

- 状态：静态复核 + 替身回归已证；游戏实机待验
- 适用范围：ECS 控制台 / 近防炮 / 面包垂发反导弹 / 舰队防空弹 / RCWS；integrate-20261014；最后核验 2026-10-26
- 检索词：ECS失效 近防哑 不开火 invalidThreat 战役导弹不拦 OFF压炮 ecsBeat 400格 丢锁 准则 半自动 ECS-2
- 来源：[ECS-2 任务卡](../../docs/ai/tasks/2026-10-26-ecs2.md)；`tools/ai/test_ecs2_e0.py --old`（ddd81f49 上两项按要求失败）

## 事实与根因
1. **未绑天线 / 雷达失效 / 仅观察 = 整船近防炮哑火**（已证）。`MissileWarningBlockEntity.stopObserving` 调 `CiwsGunControl.dispatch(OFF)`，OFF 对每座炮 `notifyEcs(OFF,null)`：`ecsBeat=40` 而目标为空，`CiwsBlockEntity.resolveThreat` 在 `ecsBeat>0` 时不做本地搜索。ECS-1 起老台必须重绑天线，没重绑的台每 10–40 拍续一次“占炮”。AUTO 下未分到目标的炮同样被占住，雷达扇区外来弹没人打。
2. **战役岸防/逻辑弹看得见、打不了**（已证）。ECS 扫描用 `ActiveMissileIndex.resolve`（含 CampaignCombat 逻辑弹、MunitionRuntime 虚拟弹），但 `tryEngage`/`fireAtThreat`/老化用 `level.getEntity(uuid)` → null → `FAIL invalidThreat`，老化把它当消失。
3. **垂发拦截弹只能在 400 格内发射**（已证，未改）：`ApsInterceptorGuidance.resolveLocked` 超过 `MAX_SEEK_M=400` 删锁，之后不再跟踪。×2.5 弹速下 400 格窗口只有十几拍；扫描 10 拍一次时常常只剩一两次机会。
4. 威胁识别按名字：炸弹、火箭、迫弹、S-25 不进 ECS 航迹；舰队防空弹只能制导 VS 船（飞机），不能打导弹实体；RCWS 弹不与导弹实体碰撞。

## 修复与无效尝试
- 近防炮：OFF / 无雷达 / 未分配 → `releaseEcs()` 交回本地；只有准则“禁射”才 `hold()`。不要把“ECS 关”实现成占炮。
- 威胁解析一律 `ActiveMissileIndex.resolve`；拦截弹仍用 `level.getEntity(int)`。
- 有威胁时 5 拍一扫（授权 20 拍 ≥ 2 周期）；中层防区上限钉在 400（导引头），外层交舰队防空打飞机，内层近防炮。
- 新威胁分类器先查登记弹种表（FleetRound、注册路径），再名字兜底；拦截弹/碎片为友方。
- 无效：把 VLS 自动门槛放到 1 km——拦截弹第一拍就丢锁自毁；给舰队防空弹指派导弹目标——它只认 `target_ship`。要打导弹需改制导（专责 GPT 6 Astra），本卡不做。
- 结果：命中只认回执（引信击中真目标 / 近防炮击毁），目标消失记“丢失待核”，不记击毁。

## 下次如何验证
1. 老存档未绑天线的 ECS 旁放近防炮，来袭导弹进 180 格：近防炮应本地开火（旧版不打）。
2. 战役岸防导弹打本舰，ECS 全自动、绑定天线、垂发有弹：400 格内应发射（旧版日志 `FAIL invalidThreat`）。
3. 半自动：威胁梯出现卡片 → 确认 / 否决 / 改派各一次；超时 5 秒自动执行；舱内按 `\` 全部确认。
4. `python tools/ai/test_ecs2_e0.py --old` 应 EXPECTED-FAIL；`test_ecs2_core.py` 全过。

## 定位入口
`ecs2/Ecs2Station`、`ecs2/EcsPlanner`、`aps/CiwsGunControl`、`aps/ApsEngagementCoordinator#threatEntity`、`aps/ApsInterceptorGuidance#resolveLocked`（400 格丢锁）。前置：[ECS 观测授权](ecs-observation-authority.md)。
