# C2 弹药运行时：区块票粒度、租约索引、等待弹过期

- 类型：**代码**（完成后交 [G1](2026-10-14-cr-g1-munition-stress.md)/[G2](2026-10-14-cr-g2-chunk-baseline.md) 实测）｜优先：高｜状态：待验收｜owner：Grok（本会话）｜reviewer：GPT 或 Claude
- 基线：main `b69fbb0`｜相关：[runtime](2026-10-12-munition-runtime.md)、[terrain-followup](2026-10-12-munition-terrain-followup.md)、[final-audit](2026-10-12-munition-final-audit.md)

## 问题（已核实）
1. **EVENT 准备区一区块一票**：`MunitionRuntime.java:302-310` 对 eventRadius 内每个区块各加一张 `EVENT(2,true)` 票（`LeasePurpose`）。半径 96 = 169 张，13×13 实体 tick、约 17×17 区块加载；`AmmoChunkLeases.MAX_ADDS_PER_TICK=8`（`:31`）使远处落弹至少冻结约 21 tick；3 枚即占满 `MAX_ACTIVE=512`，同优先级不抢占、无等待上限。
2. **租约释放 O(弹数×租约数)**：`AmmoChunkLeases.java:103-128` 的 `release/retain` 每次遍历全表；`MunitionRuntime.java:168` 每枚弹每次成功推进都调 `release(...,COLLISION)`。200 弹/2048 租约约每 tick 10–40 万次迭代。
3. **等待中的逻辑弹不死**：寿命只在推进提交后增长（`:141`、`:166`）；数值失败（`:160`）、精确区域等待（`:202`、`:210`）、EVENT 等待（`:311`）、租约被拒（`AmmoChunkLeases.java:47-66`）都 `continue`，永不过期、留在 SavedData、反复申请票。
4. **单一推进靠 kind==3 特判**：`FlightPublisher.java:42,85`、`MissileSteering.java:19` 只认 `CloseMissileCommand.owns`。迁移下一个弹种时旧转向会写受管实体。
5. **基础高度服务状态**：任一逻辑记录即 `setEnabled(true)`（`MunitionRuntime.java:37,120`），全项目无 `setEnabled(false)`，静态变量跨单人存档保持，起 2 个守护线程。交接写“默认关”不符。
6. **G2 预测服务无调用方**：除测试外无 `MunitionPredictions.`/`FlightPredictionService` 使用。

## 本轮只做
1. EVENT：每事件在落点放一张票，距离取 `ceil(r/16)`（或只等区块就绪、不强制实体 tick）；加等待超时与降级（超时按已加载部分结算并计数）。
2. 租约：建立 owner→keys 索引；无 COLLISION 票时 `release` 直接返回。
3. 等待上限：按逻辑 tick 设总等待上限，超时隔离/判哑弹并计数，status 可见。
4. 用统一 `MunitionRuntime.managed(entity)` 守卫替代 `CloseMissileCommand.owns` 特判，观测路由由 definition 决定。
5. 基础高度：无逻辑弹一段时间后关闭；`ServerStoppedEvent` 复位静态开关；交接与 MODULES 写清线程预算。
6. G2 预测：卡与交接标“冻结、未接线”，不再投入。

## 约束
- 不改 Registry/SavedData 已有键；新字段向后兼容。CBC/TAOV 自有弹不 pin/discard。
- 不能用缩小爆炸效果来少加票；结算范围不变，只改加载方式。

## 验收
- 现有 `tools/ai/test_munition_*` 全部通过且不放宽断言；新增：半径 96 事件票数 ≤ 1、租约释放复杂度用例、等待超时用例。
- 本机编译通过；性能与行为交 G1/G2。

## 本轮结果（2026-10-14）
- **代码**：EVENT 落点一张票，距离 `ceil(r/16)`；`AmmoChunkLeases` owner→keys 索引，无 COLLISION 则 `release` 直接返回；非 EVENT 等待 200 tick 隔离，EVENT 40 tick 降级提交；推进守卫改 `managed`（kind3 `owns` 仅 IR）；无逻辑弹后关基础高度，停服复位。预测服务冻结未接线。爆炸半径未改。
- **测试**：`test_munition_*` 全过（含 terrain 172、farflight 15）。新增：半径 96 票 ≤1、索引 `lastRetainWalks==0`、等待超时隔离。
- **编译/部署**：`compileJava` + `reobfJar`/`sealCores` 通过。`radar-standalone-1.5.5.jar` 57,773,221 字节，SHA256 `4402732FE99BB445A089CD7BEEBC0033EE2BE20A91B5614DC65FE81FCBCDF466`。海猴/TAOV2/2.3c 已覆盖。协议仍主 354。
- **运行**：**待验**（G1/G2）。须双端同 jar、全退再进。不宣称整张审查清单完成。
