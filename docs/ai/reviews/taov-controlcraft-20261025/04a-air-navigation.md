# 新 Air 系统：意图、规划、避障与飞控的接缝

这篇解释 TAOV 0.7.21 中已注册的实验路径；默认蓝图是否启用它，由[生命周期/蓝图证据](01-taov-enemy-lifecycle.md)判定。不能因它存在就认为现有所有敌机已使用。基础施力见[04](04-taov-motion.md)。

## 每个 AI tick 的实际顺序

[experimental_ai/AiAirBlockEntity:129–145][air]：

```mermaid
flowchart TD
  A[传感器采样/避障感知] --> B[目标与决策 runtime beginTick]
  B --> C[行为树选择并写入 Intent]
  C --> D[清空本拍 AirCommandBuffer]
  D --> E[AirNavigationRuntime 解算意图]
  E --> F[AirTurnLimiter]
  F --> G[最终避障修正方向和速度]
  G --> H[派发武器释放请求]
  H --> I[BasicAirActuator 写入控制接口]
  I --> J[tickFlight 写入本船 AIFlight]
  J --> K[VS 物理线程施力]
```

意图不是“按下一个键”：`AirIntentSolution` 含下一状态、行进方向、瞄准方向、速度、转率比例、反馈、执行配置与释放请求。[AirNavigationRuntime:104–163][nav] 只在有 active intent 时写命令；速度解算非正则使用 `fallbackSpeed`（默认28）。因此停止飞行不能简单靠该层提交0速度；要为停机/坠毁/返场设计明确定义。

[BasicAirActuator:7–31][act] 只应用非 null 字段，[AirCommandBuffer:14–20][buffer] 清空的是本拍缓冲，不会复位下游已存的速度、方向或 manual。`AiAirBlockEntity.tickFlight:365–375` 仍把自身留存值写入所有 AIFlight，并以最后遍历到的 flight 更新 controlParams；多飞控块需仲裁/一致性检查。

## 转向限制和最后一层避障

[AirTurnLimiter:13–84][limit] 有一个容易读错的点：`enabled=false` 只绕过两处俯冲角/低高度钳制；有控制参数时，`dynamicPivotRate0 → computeView` 仍执行。代码默认 `maxDivePitchRad=45°`、`surfaceProtectClearance=14`、保护俯仰0°，它们只有对应 enabled 分支开启才生效；不能把默认字段存在当成保护已运行。

[AirFinalAvoidanceProcessor:226–298][avoid] 在导航解算后修正方向/速度，具备威胁分级、侧向保持、历史修正平滑、低高度/俯冲姿态适配。参数可由配置覆盖；不是把路径规划替换成一次随机转向。

**值得复用**：保留“战术意图 → 有限能力导航 → 最终防碰撞”的顺序，同时把最终修正原因写入诊断。武器请求是在修正后派发，但请求列表来自修正前的解算；接入新武器时应在实际发射入口复核最终姿态、目标新鲜度和发射包线，不能假定后处理后仍满足瞄准条件。这是接入风险/建议，不是本轮已复现误射。

## 异步规划：有哪些保护、还不能声称什么

[AirAsyncPlannerService:21–117,171–201][async] 使用固定翼 Hybrid A*，按 ServerLevel 维护服务、按 AirServiceSlot 维护会话。请求带维度、requestKey、递增 requestId、提交拍、冷却；同 key 可复用现有结果或等待未完成请求，queuedJobs 按 slot 合并。

工作完成后检查 `!closed`、slot 仍指向同一个 session、pendingRequestId 相等，才接受结果；clear 会移除 slot 并清 pending ID，close 清会话和队列。它已经处理许多“旧异步结果回写新对象”的情形，值得作为架构参考。

但应明确：

- `lastAcceptedTick` 保存的是 **job.submittedGameTick**，不是完成那一拍；诊断不要叫它实际完成时间。
- `runJob` 的接受门不另查最新 desiredKey；requestKey 已变但受冷却未生成新请求时，是否会短暂展示旧计划，要由调用者的失效策略和场景测试验证。
- [共享线程池:250–272][async] 为1–2条 daemon线程，每世界 `workerScheduled` 同时只调度一个排队循环，不是每个飞机一个线程；slot与空间窗口还需要容量预算，线程有限不等于内存无限安全。
- [AirTerrainWindowBuilder:19–78][terrain] 经 `IWorld.ofCached(level,ShaoLib.WORKER)` 取地形，按起终点跨度分配二维/分层数组。此处不能仅凭 cached 名字承诺“永不生成区块/所有未知格都保守”；还需检验 ShaoLib 与 IWorld缓存行为。大跨度请求须测窗口上限和取消耗时。

## 对更聪明游戏 AI 的具体启示

1. 每种战术输出一个带期限/阶段的意图，而非多模块同时直接改飞控。进攻、脱离、返场、避障是可观察状态，不靠名称判断能力。
2. 保留行进方向和瞄准方向两个量，允许固定炮、可转炮塔、炸弹、鱼雷要求不同的航迹与释放条件。
3. 导航失败给稳定原因码（未知地形、转弯能力不足、目标失效、算力预算超限），上层据此改计划；不要循环硬推同一不可达航向。
4. 异步结果与 shipId、维度、对象代次、目标版本关联；旧结果可用作有时限建议，不能覆盖新一轮敌机任务。
5. 上层训练优先学习意图选择与有限参数；内层安全限幅、控制权和发射合法性保持确定性。不会因奖励高就允许越权读取玩家真值或无限射击。

验证场景：平直航路、山体绕行、转弯半径不足、目标瞬移/删除、空目标、世界卸载、规划排队过载、最终避障后禁止不满足包线的释放、双飞控块、低速/零速。仍需游戏实测；本轮只完成源码追踪与关键入口字节码交叉核对。

[air]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/AiAirBlockEntity.java#L129
[nav]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/navigation/runtime/AirNavigationRuntime.java#L104
[act]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/act/BasicAirActuator.java#L7
[buffer]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/act/AirCommandBuffer.java#L14
[limit]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/navigation/runtime/AirTurnLimiter.java#L47
[avoid]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/act/AirFinalAvoidanceProcessor.java#L226
[async]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/navigation/service/planner/AirAsyncPlannerService.java#L52
[terrain]: ../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/navigation/planner/terrain/AirTerrainWindowBuilder.java#L19
