# GV-5 地面 AI 坦克 L8 战役接入与性能：节点 T-72 换成真会开的坦克，远了回虚拟，读档不丢车，8 车不卡

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审（离线：单元 / 生命周期替身 / 8 车真车台 / 静态 / 变异 全过；Forge 类路径 javac 0 错；游戏内运行待验）
- 来源：[PL-007](../plans/PL-007-ground-ai-tank-20261029.md) 第 3 段 L8、第 6 段 GV-4 登记"留给 GV-5"；主会话 10-29 任务（用户拍板：蓝图程序生成、真实 CBC 穿甲弹、真实转动炮塔、只接战役敌人；"我非常完美主义""要保证物理不卡"）
- 执行：Claude Opus 5.5（本会话）；允许替代：无
- 准入：能推送 GitHub；本机无 `libs/` → 纯规则 + 台架 `javac --release 17`；游戏侧用临时 ForgeGradle 类路径 javac（第 6 段如实报告）
- 审查：主会话 Claude；专责验收：无
- 基线：`feat/gv-int@76a82f88`｜分支名：`feat/gv5-campaign`（只推这个分支；不合线、不动 main、不开 PR、不部署）
- 部署：本卡不部署
- 相关技术卡 / 经验：技术卡索引无命中；读 [战术](../../../工作经验/lessons/groundtac.md)、[寻路](../../../工作经验/lessons/ground-nav.md)、[驾驶](../../../工作经验/lessons/ground-ai-drive.md)、[炮塔](../../../工作经验/lessons/ground-turret.md)、[维度](../../../工作经验/lessons/campaign-dimension.md)；本卡经验 [战役接入](../../../工作经验/lessons/ground-campaign.md)
- 不许碰：Registry ID、NBT 键语义、SavedData 格式（只加可选键）、主通道、物理线程（WheelVehicleSolver / 驱动覆盖写入方）、TR-5 履带物理

## 1 目标与玩家可见结果
开战役后，节点 200–800 m 外那组 T-72 不再是原地转炮塔的方块：玩家走近（≤ 800 m）时它们以 GV-3 蓝图真车出现（2–4 车一排），巡逻 / 节点受攻击时沿路网驰援、发现你、找射击位开真 CBC 穿甲弹、打断履带就原地死战；玩家走远（> 1100 m 满 30 s，且不在交战、30 s 内没挨打）它们回到虚拟单位、船体删除；再回来重新出现；重进存档不丢车、不重复生成；`ground_ai 0` 一键回退旧静态方块。8 车同时交战主线程增量 ≤ 3 ms。

## 2 已证事实（文件:行号）
- 旧 T-72 = `CampaignVehicleBlock(T72)` 方块（`CampaignBases.state`、`CampaignVehicles.add` 每节点 5 车 / 600 格区），伤害走 `CampaignCbcHits.kinetic`（大炮 40–160/发，`CampaignCbcHits.java:38`），死亡 `CampaignBases.destroy` 把根方块改 `WRECK`（挖残骸给券）；`CampaignKind.T72` 速度 0 = 非 mobile，所有 mobile 路径（`CampaignBodies.schedule/update`、`CampaignShell`）都跳过它。
- `CampaignRuntime.run` 只在主世界、战役开启、有非旁观玩家时跑（`CampaignRuntime.java:28–33`）；`CampaignBodies.holdAll` 对所有 `live()` 单位的船设静态（暂停时坦克也冻住）。
- `CampaignEvents.lost`：DISCARDED / DELETED_BY_SHIPYARD 会把单位标 retired → 删自己的船体必须先把单位的 `shipId` 清掉并走 `CampaignBodies.TEARDOWN`。
- GV-3 `GroundTankBuild` 第 0 步之后才有船号；失败的建造会把船体留下；`GroundGunRegistry` 在服务端 tick 末尾自己接管建好的炮塔。
- GV-2 `GroundLocal`：友车在 1 m 余量内算"贴着"，此后只要求中心距不缩（`contactHit` 的 `apart` 分支）——跟车 8 m 时转弯 / 慢爬能把车头推进停着的友车盒（第 6 段 8 车台）。
- GV-4 `GroundTacSight.rayClear` 直接 `level.clip`：VS 下含船体方块，眼点（地面 + 3 m）在本车包围盒内（车顶 2.69 m + 履带抬高）。

## 3 设计（已实现）
**纯规则 `ai/ground/camp/`（零 MC 引用、顶层类、无 lambda）**
| 类 | 职责 |
|---|---|
| `GroundCampRules` | 实体 ≤ 800 m / 虚拟 > 1100 m 满 600 tick、交战与挨打 600 tick 内不回虚拟、实体 + 在建 ≤ 8、同时建造 ≤ 2、排 ≤ 4、虚拟行军 8 m/s（路网）/ 4 m/s（越野）、出生 4 圈 × 8 向 6 m 步、读档等船体 200 tick、导航 1 ms/tick、射线 8 / 粗判 64 |
| `GroundCampPlatoons` | 一个节点的 T-72（按合同号排序）均分成排（5→3+2、7→4+3…）与排内名次 |
| `GroundCampPlan` | 每秒一次的排级实体 / 虚拟决策（距离、滞回、上限、让位、交战、挨打、建造中、失败退避） |
| `GroundCampLedger` | 生命周期：读档挂接 / 等待 / 回虚拟（含 DIM-1 异维度不删）、停服半成品、建完是否绑定、能否建造、静态方块拆除、残骸一次、退避 |
| `GroundVirtualMarch` | 虚拟排沿 `GroundRoadGraph.waypoints` 的折线粗走，跟随车按 15 m 纵队 |
| `GroundRayTrim` | 本车射线：`passT` 跳过本车盒、`verdict`（命中本车 → 往前重试；命中目标载具自己的船且终点在其盒内 → 通） |
**游戏侧**：`campaign/CampaignGroundTanks`（总管，`CampaignRuntime.run` 每 tick 调）+ `CampaignGroundTank` / `CampaignGroundPlatoon`（运行态，不存盘）+ `CampaignGroundOrder`（排序器）；`vehicle/wheel/TrackRowWatch`（TR-4 → GV-5 断履带钩子）。
- 每 tick：两份预算 `beginTick` → 每秒 `plan`（分排、旧静态迁移、停服半成品、读档挂接、决策、虚拟行军、路网刷新）→ `stepBuilds`（放弃的建造结束后删船体；在途建造绑定 / 失败退避；启动新建造）→ 实体排**轮转起点**逐排：`GroundTacSense.gather` 一排一次 → `GroundPlatoon.update` → 本排车**轮转起点**逐车：更新位置 / 盒、`TrackRowWatch` → `immobile`（并存 task `GV_HOLD`）、友车 contacts、`GroundTacSight.own` → `GroundTacUnit.tick` → 每 10 拍 `AiFarKeep.touch`。
- 改既有文件：`CampaignRuntime.run`（一行调用）、`CampaignBases`（ground_ai=1 时不铺 T-72 静态方块；destroy 调 `died`）、`CampaignCombat.damage`（T-72 实体死亡先走 `died`）、`CampaignCbcHits`（实体车体动能弹 = 旧伤害式、履带格交 TR-4；本车炮弹出膛打 `CampaignSource`）、`CampaignUnit`（可选键 `gvTel` / `gvBuild`）、`CampaignConfig`（`ground_ai` 默认 1）、`TrackBlockEntity`（排尾格状态变化报 `TrackRowWatch`，7 行）、GV-2 `GroundLocal`（贴着时禁止新的盒重叠）、GV-3 `GroundTankSpawner.done/footprint` + `GroundTankBuild.origin` 静态化、GV-4 `GroundTacSight.own` + 本车射线、`GroundTacUnit.immobile` 只认钩子、`GroundCommands`（新子命令）。
- 存档 / 网络 / 注册：只加 `CampaignUnit` 两个可选键（为 0 不写）与配置键 `ground_ai`；无新包、无注册改动。
- 明确不做：虚拟交战（虚拟坦克不开火）、回放（GV-6）、玩家自用 AI 车。

## 4 验收（不许删改；要改先在卡上申请）
1. `python tools/ai/test_ground_campaign.py` 全过：单元（分排 / 决策 / 行军 / 射线 / 出生环 / 账本）、生命周期替身（生成、虚拟化往返、重载挂接、建造中停服、迁移、开关回退、DIM-1、击杀残骸）、8 车预算、静态检查、变异全抓。
2. 8 车：每车 ≤ 0.15 ms/拍、寻路合计 ≤ 1 ms/tick、`raysPerTick` 8 并证明够用（与不限射线比）；遮挡开火 0、误伤 0、互撞 0、翻车 0。
3. GV-4 风险：本车射线排除（测试）。
4. 回归：`test_ground_tac.py`、GV-1 `test_ground_ai.py`、GV-2 `test_ground_nav.py`、GV-3 `test_ground_gunnery.py` / `test_ground_blueprint.py`、`test_ground_chain.py`、`test_track_sim.py` 全过（基线已挂的门注明）；`workspace.py check` 退出码 0。
5. 编译：临时类路径对比基线新增 0 错。
6. 游戏内（第 6 段末步骤）：运行待验。

## 5 自检
- [x] 已推送，提交号：见第 6 段末
- [x] 编译：见第 6 段
- [x] 测试：第 6 段表
- [x] 回归测试在旧代码上失败：14 个变异（第 6 段）
- [x] 无吞异常；新增静态状态（`CampaignGroundTanks`、`TrackRowWatch`）在停服 / 世界卸载清空
- [x] 协议 / 注册 ID：未改；存档：只加可选键 `gvTel` / `gvBuild`、配置 `ground_ai`
- [x] 与整合线冲突：未试合（本卡不合线）
- [x] 未违反技术卡不变量（TK-005 炮塔只经 GV-3 公开接口；物理线程零新增）

## 6 结果
（见下，交付时填写）

## 7 风险与未知
（见下）

## 8 审查结论
（待审）
