# MOTOR-ARTY 独立审查

审查会话：`/root/independent_review`。审查者未修改生产源码。审查对象为真实远端 `feat/motor-artillery-20261213@3dc824b11cb7b3ecbb1ced6a590be42ee885885d`，基线为 `integrate-sead-dead-20261210@1965b4b4192b3254ad567de08502cccd930126e3`。

验证证据已先行推送至 `4dceb58ebcb2053cc64ca46a79b1abf1c902dcf8`。审查者直接比较该提交与源码候选：ahead 1 / behind 0，32 份证据或文档文件、0 份生产源变化。因此本结论对应已交付证据及相同的已测试生产源码，不以工作区临时文件冒充远端交付。

## 结论

**通过源码合并审查。当前范围没有剩余阻断或高严重度问题。** 实现和已执行的定向验证支持任务的权限、单名额、参数、发射回执和已发弹生命周期约定。完整 ForgeGradle 打包、edited CBC 原生运行、实际存档文件 I/O 与游戏验收仍未完成；本结论不构成发行 jar 或部署批准。合并后的完整树回执由主会话补充。

审查不只依赖执行者总结：逐项读取 9 份生产文件差异、`SoldierBrainGoal` → `SoldierTargets` → `SiegeGroup.sighted` 真实入口，核对 MC 实体索引/加载/维度传送字节码，并独立执行以下两条命令及其中的旧源反例。

```sh
python tools/ai/motor_artillery_20261213/test_behavior.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2 --baseline d57d444
python tools/ai/motor_artillery_20261213/tests/test_spawn.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2
```

结果：主行为台架 **14 个场景、8,186 个断言、0 失败**；真实 `SiegeInfantry.spawn` 精确方法专项 **227 个断言、0 失败**。8,186 个断言包含 2,000 次散布抽样的重复性质检查，并非相同数量的独立实机场景。完整边界声明见 [测试说明](../tests/README.md)。

## 交付与证据一致性

- 审查者直接调用 GitHub 只读比较：候选相对真实基线 `ahead 3 / behind 0`，merge-base 为 `1965b4b4192b3254ad567de08502cccd930126e3`。比较仅包含 9 份生产源、任务卡和 handoff，共 11 个文件；无删除其他任务文件。见 [远端检查](remote-source-check.json)。
- 关键协调器远端 blob `0a73ae979b050de67af335ab8ec0956e65fb52c1` 与本地 `git hash-object` 一致。审查者另外核验行为台架 12 源、API 编译 17 源的 SHA256 都与当前文件相同，二者交集也一致。
- `MotorArtillery.java` SHA256 为 `1f9894afdda6310d26207165c64a751d95143d17dfd7aca11d2618501aed8b01`。精确 `spawn` 方法 1,596 字节，SHA256 为 `9cf5ef57b12fb1e1a6676f851f5cebacc5f97eaa93972861c4fc6a9762ff9a29`，与 API 方法证据一致。
- 本机 `d57d444` 是稀疏基线快照，未当成可推送历史。旧源反例的两份文件未经改写，其 Git blob 分别为 Ops `dfaa41442bb9462c0ae94e47c41800da7b828bb7`、Cannon `28bb72c04a7701dbf4639daf629ea2e18ae9a170`，与真实远端基线对应。
- 同一 `CannonRejectedCheck`：当前实现通过，旧源在“rejected addFreshEntity must report failure”断言处 exit 1。不是通过删断言或改旧源码制造差异。见 [旧源输出](../tests/evidence/rejected-baseline.log) 和 [当前输出](../tests/evidence/rejected-current.log)。

## 固定验收逐项判定

| 任务卡 §4 项 | 判定 | 独立审查证据与边界 |
|---|---|---|
| 1. 仅正式/测试摩托化可呼叫 | 完成源码/台架验证 | `SpawnChecks` 执行逐字提取的真实 `SiegeInfantry.spawn`；相同 13 人、相同武器编制、相同摩托化外观名字的普通订单均拒绝；真实 `MotorSquad.ORDER` 授权。`permission` 验证死兵、未登记、失效名册和伪装等拒绝。完整生成环境不是原生服务器。 |
| 2. 多班/多城/同 tick/跨维度唯一占位 | 完成源码/台架验证 | `permission`、`volley`、`dimensionAndWorldUnload`、`teleportRealOrder`；占位归当前服务器 overworld SavedData，等待和真实在飞记录共同阻止新呼叫，无跨服务器静态实体引用。 |
| 3. 小口径 HE、一轮 5 发、80m、600/8 tick | 完成源码/台架验证 | `volley` 和 `radioAndScatter` 执行实际目录及共享发射源；检查种类/弹种/弹数/节奏，2,000 次实际散布算法采样检查圆盘界限、固定高度及有限速度。 |
| 4. 插入失败/缺种类/未加载/部分发射 | 完成源码/台架验证 | `failures`、`exceptions`、`cancellation`、`CannonRejectedCheck`；拒绝不消耗弹数，有限重试停止待发，已发不随取消释放。 |
| 5. 终结、卸载、维度、重载、持久账本 | 部分：代码和台架通过，原机待验 | `unloadReload`、`savedLedger`、`recoveredAbsent`、`hiddenAndCancelledJoin`、`teleportRealOrder`；检查同 UUID 重绑、跨服务器隔离、未知 schema 保守处理。NBT 为明确的内存容器；未执行真实区块文件读写和 edited CBC 物理。 |
| 6. 玩家电台及旧角色回归 | 部分：控制逻辑通过，原机待验 | `radioAndScatter` 执行真实玩家 call/fireAt/tick/cancel 控制逻辑，双轮/付费/退款与 AI 名额隔离；经济库存、网络发送等是显式边界。真实索敌和编制入口源码已追踪，无协议或注册 ID 改动。 |
| 7. 真实源专项、旧源反例、API 和构建结果 | 完成约定的可用环境验证及受阻记录 | 审查者重跑上列台架；核验真实 MC1.20.1/Forge47.2 API 定向编译 exit 0 和源码哈希。完整构建确实尝试，wrapper 无 Gradle8.1.1 缓存且下载 `Network is unreachable`。未运行 sealCores、未产生新 jar。 |
| 8. 原机综合验收 | 未做，明确保留 | 多城正式战斗、实际友军 AI 目标、edited CBC 最后一弹真实落地、实际卸载/重进档、客户端音效、玩家电台同时使用，按主报告步骤在原机验收。 |

## 审查中发现并关闭的问题

### 高：维度传送时旧实体 leave 覆盖新实体记录

场景：原生默认 `changeDimension` 先在目标维度接纳同 UUID 新实例，再移除源维度旧实例。旧版监听在旧实例 leave 时无条件将账本位置写回源维度、清除新引用。结果：源维度连续查询不到旧 UUID 后可提前释放全服名额，目标维度炮弹仍存活。

修复由主会话完成：`MotorArtillery.left` 在 `shouldDestroy` 判断之前，识别账本已经持有的不同、未移除、已入世实例；忽略旧实例迟到事件。审查者亲读默认 MC 字节码 `addDuringTeleport` 141 / `removeAfterChangingDimensions` 159 的先后，独立重跑 `teleportRealOrder`，覆盖新 join → 旧 leave，以及旧实例迟到 destroy。当前通过。

### 高：LOADED 且 UUID 查询为空不等于炮弹不存在

场景：实体区块的数据已经 LOADED，但区块为 HIDDEN，`ServerLevel.getEntity(UUID)` 使用的可见索引尚未包含该实体。结果：只用 LOADED 和空 UUID 查询清账会允许真实炮弹仍在区块中时释放名额。

修复由主会话完成：清理缺失记录前，额外要求该实体区块处于 `isPositionEntityTicking`，且连续两次缺失；未完成读取和正在卸载都保留占位。审查者核对真实 `LevelEntityGetterAdapter` 与 `PersistentEntitySectionManager`，独立执行 `hiddenAndCancelledJoin`。当前通过。

### 高：入世前异常或后续 join 取消可能留下永久候选引用

场景：预先写入账本后，发射钩子/插入抛异常，或后续 Forge listener 取消候选入世；对象仍未被 remove。结果：仅凭 `!isRemoved()` 会把未入世候选永久视为活弹。

修复由主会话完成：异常路径重新查询真实世界 UUID；reconcile 对引用要求 `isAddedToWorld()`，否则走保守缺失确认。已真正入世的异常仍保留占位，不能一律回滚。审查者重跑 `exceptions` 与 `hiddenAndCancelledJoin`，包括入世前/后两类异常和后续取消。当前通过。

以上原生证据摘录见 [生命周期 API 证据](native-lifecycle-evidence.md)。`CampaignSource` 同时已修正为现有项目使用的 `caller.stamp()` long 来源码，当前台架断言覆盖其写入值。

## 范围与剩余验证

没有引入玩家扣费入口、玩家任务 UUID 共用、网络字段变动、注册 ID 变动、原生弹强制 discard/pin 或新地形强制加载。新增账本独立 schema 1；未发请求不在重启后恢复，已发记录继续持有名额，暂时卸载不会被解释为爆炸完成。server 启动 hook 预读小账本；tick 处理范围为当前任务和正常最多 5 发炮弹。

[行为结果](../tests/evidence/behavior-result.json)、[生成结果](../tests/evidence/spawn-result.json)、[API 结果](../api-evidence/api-result.json) 明列实际编译源、显式边界和哈希。API overlay 只提供真实 Forge 签名，不能运行作完整 patched jar。完整 `SiegeInfantry` 全类、edited CBC 实现、真实存档 I/O、性能和客户端/服务端实机行为均不在已证明范围内。

合并之前需保留真实基线与本次 9 个生产 blob；合并之后核对整合树和任务证据不被其他分支覆盖。实际 jar 仍依原机 `reobfJar` / `sealCores` 与游戏验收产出。

## 主会话补充：合并结果
2026-12-13 13:02:37 UTC+8，PR #49 已合入整合线，merge `b82a573fbbe87db30988a856d3dee5a316a11a24`。GitHub 预合并树、最终合并树与审查候选树全部等于 `f81fb95337dee45e1557c917fc2cdda81755500b`；9 个生产 blob 回读一致。针对该相同生产源的合并门禁复跑仍为 14 场景/8186 断言及 spawn 227 断言通过，旧源反例仍失败。无合并引入的源码差异。见 [合并回执](merge-receipt.json)。本补充不改变上述完整构建和原机验收边界。
