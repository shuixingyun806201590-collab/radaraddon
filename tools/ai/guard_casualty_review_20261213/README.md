# N90M / Z90M 死亡链独立审查与原生结算补丁

审查基线为 `9cb522697f991731edfbb631b792a9d679ee3e13`，审查对象为本轮新增的 Guard casualty 实现。本目录不代表完整 Forge 构建、Mixin 实际织入或游戏内验收。

## 审查发现及处理

1. `CampaignBodies.discarding` 原为包内方法，Guard 包不能调用。根代理新增公开只读 `isRetiring`，同时包含 `DISCARDING` 与行政删除的 `TEARDOWN`，没有改变旧包内方法的语义。
2. Forge `STOP_AT_CURRENT_NO_DAMAGE` 并不等同事件 canceled。根代理的接触入口现在排除这两种无伤害结果，并遵守现有保护区域规则。`SKIP_ENTITY` 对方块接触的现有 RPG 语义仍为正常返回该方块；本审查不把它误当方块无伤害结果。
3. TAOV 在同一物理 `ServerShip` 上回池、重建，且 `TaovAiBridge.pooled` 有 1 秒缓存。仅比较旧 ship/core、允许旧核心位置为空，会让旧 PENDING 在重新生成其他车型后回收新车。根代理已把 `GroundGuardCasualties.forget` 接入真实 `GroundShipReset.pooled`，并用旧 Reset 来源验证反例。
4. 原生 `scheduleCrash` 和外层 `discardOnCondition` 都能安排不带新实例校验的 `this::discard`。根代理取消已死亡 Guard 的 evaluation/crash；本代理补上 `discardOnCondition -> scheduleCrash` 调用后的取消门。它覆盖 buff 阈值先触发原生 NO_MASS、HUD 尚未到零的路径，不能只靠 evaluation HEAD。

没有确认的缺陷不算发现：`AiCombatMass.sinkNow` 只写损伤 ledger，事件在 flush 时发送，不会在这条调用栈中先删除 hull 再拆塔。真实 TAOV `AIPool.discard` 的两次 restore 都处于已有 `ShipYardCaptureGuard` 范围，能阻止行政回收被误判成中弹。

## 本代理新增的生产代码

- `MixinAIManagerGuardCasualty`：仅增加 `discardOnCondition` 内 `scheduleCrash()V` 的 INVOKE / AFTER 取消门。只有该 manager 已 latch 死亡时取消；其他原生 AI 保留原来的行为。
- `GroundGuardNativeDeath.settle(AIManagerBlockEntity)`：死亡 latch 之后、拆塔和记录世界爆心之后调用。用原生公开 API 保留乘员脱离、`NO_MASS` 战斗通知、战利品条件和保护效果，不调用 crash、自爆或裸延时回池。

原生结算先保存 `GuardNativeDeathSettled`，因此通知回调重入、重复调用和存档重载不会重复奖励。保持 TAOV 原来的战利品布尔优先级：`board == null || board.dropLoots && shouldGenerateLoot && lootNums > 0`；没有把缺少 blackboard 的默认行为改成另一个规则。原保护效果仍为配置持续时间、等级 0、非 ambient、不显示粒子。每个外部结算阶段分别记录异常，通知失败不会跳过已允许的战利品与保护效果。

## 行为证据

执行：

```bash
python tools/ai/guard_casualty_review_20261213/check.py
python tools/ai/guard_casualty_review_20261213/check.py --without-after-gate
```

- 正常版：编译成功，**12 场景、32 断言通过**。
- 显式 mutation control：只删除新增 AFTER gate，不修改生产工作区。编译成功；2 个行为反例失败，分别是 buff 阈值分支仍排外层 discard/clear，以及外部原生 crash 后未取消外层。此项不是把人工删门称为远端历史源码。
- 原生队列模型使用 TAOV 0.7.21 的实际分支阈值和队列位置，调用生产 mixin 内的真实私有回调；`CallbackInfo` 来自实际 Mixin 依赖。测试**没有做 ASM 织入**，对 native host 方法队列计数是明确的模块边界。
- 原生结算使用完整生产 helper；NBT、MobEffect 和 MobEffectInstance 为实际 Minecraft 类，世界、TAOV manager/network、Forge ModList 和奖励对象为显式 facade。公共方法签名另由团队的真实归档 API 编译检查验证。
- 场景包含 HP0、原生 buff 提前判死、重复 fatal、非 Guard 原生分支、一次性通知/奖励/乘员、通知重入、dropLoots=false、原生空 blackboard 优先级、manager 配置、卸载/线程/假世界门、保存后的结算 latch、通知阶段异常。

完整输出与编译结果在 `evidence/current.json` 和 `evidence/without-after-gate.json`；同时记录生产 SHA256 与运行期间文件未变检查。

## 原生依据

归档是用户仓库已有的 TAOV 0.7.21 实际反编译材料，固定研究提交 `36b8bfeab652ae9c6427ce4d2d2d989962125d71`，不是根据方法名猜测 API：

- `AIManagerBlockEntity`：blob `20d3d4918261eeaa6844c5393b4884e60feb4ba7`。`initialMass` 为 protected double，`hpLeft` 为 public double；`massDeadline`、`getPlayersAround`、`generateLoots`、`clearPlayerOn` 及本 helper 的配置 getter 都真实存在。第 200 行原生阈值除以 `0.95 + 0.05 * buffLevel`，第 221 / 222 行排外层回收与清物品，第 289 段 `scheduleCrash` 另排一次回收。
- `AIPool`：blob `59e9e93c0269e6c393f4aa0da7f803dc36d5f86a`。`discard` 在同一 ship 上调用 restore 两次，再移回池；spawn 从 available 移除同 id 并 repair，不保证新物理 ship 对象。
- `TaovBattleUtils`：blob `7affa0c74ff2abec011451b5f17964c029cacfbd`。原生 destruction 更新雇佣/舰队/战斗状态，因此恢复通知不能等同仅写 campaign 的损伤 ledger。
- 真实 Minecraft 1.20.1 `LevelChunk.setBlockState` 的 javap：section 的写入在 bytecode offset 73，旧 block 的 `onRemove` 在 328；HEAD 在两者之前。CBC `CannonMountBlockEntity.remove` 会先 `disassemble`，因此 hook 必须在原生 remove 前接管构件，不能改成在 block 已拆除后找残件。

结构边界与真实游戏差异仍需游戏验收：本目录没有证明真实客户端渲染、网络时序、Mixin transformation 成功或真实 TAOV 掉落实体生成。
