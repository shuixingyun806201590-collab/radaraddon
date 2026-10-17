# TAOV clearItems 延迟清场 NPE 炸服

- 状态：代码已修，游戏运行待验
- 适用范围：TAOV 0.7.2/0.7.21 + ControlCraft 2.24.13/2.25.6；ACM 训练/AI 自毁后约 6 秒
- 检索词：`lambda$clearItems$5` `toMinecraft` `Mama, I just killed a ship` `DeferralExecutable` `Parameter specified as non-null`
- 来源：海猴 2026-10-18 01:16:32 server tick crash

## 事实与根因
`AIManagerBlockEntity.discardOnCondition` 在 `NO_MASS` 时 `executeLater(discard, 120)` 再 `executeLater(clearItems(aabb), 125)`。`aabb()` 为 null 仍会排期。125 tick 后 `ValkyrienSkies.toMinecraft(null)` 撞 Kotlin 非空参数，异常从 `ControlCraftEvents.onServerTick` 冒出，EventBus 炸服。

## 修复与无效尝试
- `MixinAIManagerClearItems`：`clearItems` 返回的 Runnable 遇 null AABB 或转换失败则跳过。
- `MixinControlCraftExecutorSafeTick`：隔离 `Executor.tick` 单条 `Executable.run`，避免一条延迟任务带崩整 tick。
- 不能把 null AABB 变成原点盒子再 `inflate(100)`，会误删出生点物品。
- 未改 TAOV/CC 源码；`LootEntity` 存盘 NPE、客户端 `removeShip` IAE、`forceTeleport` 构造失败不是本崩。

## 下次如何验证
1. ACM 训练或 AI 质量过低自毁，等 7 秒以上。
2. 日志可有 `clearItems skipped` / `deferred task failed`，server tick 不得 FATAL。
3. 下一局船能正常刷出。未跑游戏前标运行待验。

## 定位入口
`mixin/taov/MixinAIManagerClearItems.java`；`mixin/controlcraft/MixinControlCraftExecutorSafeTick.java`
