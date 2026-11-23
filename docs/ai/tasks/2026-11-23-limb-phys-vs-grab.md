# LIMB-PHYS：触手抓船改为 VS 原生双刚体约束（路径 A 小样）

- 状态：卡已写，小样进行中（整合会话 11-23：卡与小样各报一次，Fable 审物理高风险部分后再往下）
- 来源：用户 11-23「修 要做」；[评审](../reviews/2026-11-23-limb-ik2-review-and-vs-grab-next-steps.md) §4
- 执行：Claude（session_01AcTM7SGcCL7iRyVM2SJnE9）｜审查：Fable（物理线程、力与守恒、生命周期）
- 基线：`integrate-20261014`@32a5f746 ｜分支：`feat/limb-phys`（小样）
- 部署：本卡不部署
- 不许碰：limb_drive 协议 7、NBT、Registry；腿/步行机的 `VsFootInducer` 脚掌力；旧 HANG 路径（保留为默认，可回退）
- VS 物理只走 `VsPhysics`；只读已加载区块

## 1 目标与玩家可见结果
触手抓住另一条船后，被抓船紧跟爪子走（抓取点不再落后、不再“橡皮筋”），抓的一方受到等大反作用（轻船被拽、重船拽动抓取者）。实验开关，默认关；关时与现在完全一样。

## 2 已证事实
- 现状（评审 §4，已核对 `limb/LimbTentacle#publishShipHold`、`vs2/VsFootInducer#stepAnchors`、`limb/LimbTentacleAnchor#force`）：主线程把爪子世界点当作锚点发布（HANG，单向拉、0.2 格松弛），目标船物理线程按弹簧阻尼追它；阻尼只用目标船抓取点速度，抓取者不受显式反作用。
- VS 2.3.0-beta.10（`valkyrienskies-120-2.3.0-beta.10.jar` javap）：`ServerShipWorldCore.createNewConstraint(VSConstraint): Integer`、`updateConstraint(int, VSConstraint): boolean`、`removeConstraint(int): boolean`；`VSAttachmentConstraint(long shipId0, long shipId1, double compliance, Vector3dc localPos0, Vector3dc localPos1, double maxForce, double fixedDistance)`，另有 `VSPosDampingConstraint`、`VSRotDampingConstraint`、`VSFixedOrientationConstraint`、`VSRopeConstraint` 等。本仓库目前未用任何 VS 约束。
- 待实验（不当事实）：`updateConstraint` 每 tick 改 `localPos0` 是否被物理线程平滑接受（还是重建、跳变）；约束对静止地面（非船）一端的 id；`maxForce` 的单位与断裂行为；大质量比下的稳定性。

## 3 设计（小样，路径 A）
- `vs2/VsPhysics`：新增 `grabJoin(level, shipA, shipB, localA, localB, compliance, maxForce, slack)`→id、`grabMove(level, id, localA, localB)`、`grabDrop(level, id)`；内部 `createNewConstraint(new VSAttachmentConstraint(...))`/`updateConstraint`/`removeConstraint`，服务端线程调用；失败返回 -1 / false 并记一次日志。`VsPhysics` 外不出现 VS 约束类型。
- `limb/LimbTentacleJoin`（顶层类，服务端）：一条触手对一条被抓船的约束：建立（TASK_SHIPHOLD 起）、每 tick 更新爪端锚点（抓取者船体 shipyard 坐标里的爪子握点）、释放 / 任务换 / 任一船消失 / 区块卸载 / 世界关闭时删除；id 不存盘（重进世界后由抓取逻辑重建或松开）。
- 接线：`LimbTentacle.publishShipHold` 在开关 `-Dradaraddon.limbPhys=join`（小样阶段只用 JVM 参数；定型后再进 `radaraddon-limb.toml`）时改走 `LimbTentacleJoin`，不发 HANG；`maxForce` 取现 HANG 的上限换算、`slack` 用现 0.2 格；多触手抓同一船各自一个约束。
- 线程：只在服务端主线程建/改/删约束；物理线程由 VS 自己解。主线程不读物理线程状态。

## 4 验收（小样阶段）
1. 容器真 VS（测试台场景 V 变体）：抓轻船举起、抓重船、拖动中急停 / 反向；每 tick 记爪端世界点与被抓点世界点距离（P50/P95/max）、两船速度；旧 HANG 与 join 同场景对照。
2. 释放后约束数归零（日志计数）；松开、拆触手、删船各一次。
3. 无 NaN / 船体飞走 / 穿模；物理线程无异常日志。
4. 记 TPS 与集成服 tick；P 场景帧数不回退。
不做：多人、低 TPS、8 触手压力（PHYS-3）。

## 5 结果
（小样完成后填写）

## 6 风险（交 Fable 审）
- 每 tick `updateConstraint` 改锚点：物理线程可能在两次更新之间把锚点当静止 → 仍有 1 tick 级滞后；若 API 不支持平滑移动锚点，转路径 B（评审 §4）。
- 硬约束 + 大质量比：抓重船时抓取者被猛拽、可能翻覆；需 `compliance`/`maxForce` 限幅和断裂（超力自动松开）。
- 约束与旧 HANG 同时生效会双重受力：开关互斥，切换时先删后建。
- 生命周期泄漏：任何未删的约束会永久连两船；须在所有退出路径删除并计数。
