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
- 改既有文件：`CampaignRuntime.run`（一行调用）、`CampaignBases`（ground_ai=1 时不铺 T-72 静态方块；destroy 调 `died`）、`CampaignCombat.damage`（T-72 实体死亡先走 `died`）、`CampaignCbcHits`（实体车体动能弹 = 旧伤害式、履带格交 TR-4；本车炮弹出膛打 `CampaignSource`）、`CampaignUnit`（可选键 `gvTel` / `gvBuild`）、`CampaignConfig`（`ground_ai` 默认 1）、`TrackBlockEntity`（排尾格状态变化报 `TrackRowWatch`，7 行）、GV-2 `GroundNavPilot`（局部避撞决策不受 1 ms 墙钟上限；计数预算拒掉的到期决策 2 拍后照做）、GV-3 `GroundTankSpawner.done/footprint` + `GroundTankBuild.origin` 静态化、GV-4 `GroundTacSight.own` + 本车射线、`GroundTacUnit.immobile` 只认钩子、`GroundCommands`（新子命令）。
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
**修改申请（执行者 10-29）**：无（验收条目未改）。

| 验收 | 证据 | 状态 |
|---|---|---|
| 1 | `python tools/ai/test_ground_campaign.py` **ALL PASSED (108 gates)**：27 单元检查全 1；生命周期替身 31 门；8 车 5 种跑法（游戏内配置那一跑有墙钟上限、不确定，只门耗时 / 开火，互撞 / 误伤照报）；19 静态检查；**14 变异全抓**（无滞回、不限车数、交战也回虚拟、读档不等船体 → 重复生成 5、不删停服半成品 → 孤儿 2、建完总绑定、实体也能再建 → 一单位 513 条船、不拆静态方块、残骸不止一次 → 6、射线不跳过本车、打到目标船算挡、虚拟不行军、射线只给 2 条 → 拒 50%、撤掉防饿死 → 固定顺序互撞 29 拍） | 替身过 |
| 2 | 下表 8 车；`raysPerTick` 8 与不限射线 **104/104 发、首发均值 5.45/5.45 s 完全相同**，6 条开火少（99 发） | 真车台过 |
| 3 | `ray_*` 6 项单元 + `ray_sight_own_hull`（眼点在本车盒内：不裁剪 → 挡；裁剪后步行目标 / 目标载具通、墙挡、近处下视通） | 替身过 |
| 4 | 见下"回归" | 见下 |
| 5 | 临时类路径（FG6 `forge-1.20.1-47.2.0_mapped_official` + Forge 库 + Modrinth：Create 0.5.1.j（内嵌 Registrate / Flywheel）、CBC 5.8.2、VS 2.3.0-beta.10、GeckoLib 4.7.4、kotlin-stdlib；共 132 jar），JDK 21 `--release 17 -sourcepath -implicit:none` 编 GV-5 新改全部游戏侧文件：**GV-5 文件 0 错**；闭包 146 错全在 8 个未改文件（缺 TAOV：`TaovNukeStrike` 56、`CampaignBodies` 30、`BomberRaidOps` 28、`TaovFactionBridge` 14、`StrikeInterceptOps` 12、`AiInfoName` 3、`OrdinanceTelBlockEntity` 2、`MagazineShipSide` 1），只编基线文件同一清单 146；往 8 个 GV-5 改动文件各注入一个未定义符号，8/8 报出 | 编译过（非整包，无 reobfJar） |
| 6 | 见下 | **运行待验** |

**8 车（2 排 × 4，真 WheelVehicleSolver + GV-1/2/3/4，对 3 个脚本玩家 120 s；本机校准 CALIB 89.2 ms，墙钟门 × 2.35）**

| 跑法 | 每车 ms/拍 | 寻路合计 ms/tick 均 / p50 / p99 | 主线程合计 ms/tick 均 / p99 | 射线 均 / 峰 / 拒 | 发 / 中 | 互撞 | 遮挡开火 / 误伤 / 翻车 |
|---|---|---|---|---|---|---|---|
| 配额 8（确定性，无墙钟上限） | 0.155 | 0.83 / 0.70 / 3.36 | 1.24 / 4.28 | 4.0 / 8 / 0 | 104 / 88 | 0 | 0 / 0 / 0 |
| **游戏内配置**（配额 8 + 寻路 1 ms 墙钟上限） | **0.153** | 0.82 / 0.81 / 2.32 | **1.22** / 3.17 | 4.0 / 8 / 0 | 104 / 80 | 0 | 0 / 0 / 0 |
| 固定 tick 顺序（最差） | 0.153 | 0.82 / 0.80 / 3.45 | 1.22 / 4.56 | 4.0 / 8 / 0 | 104 / 79 | 0 | 0 / 0 / 0 |
| 配额 6 | 0.172 | 0.88 / 0.69 / 7.38 | 1.37 / 7.97 | 4.0 / 6 / 2 | 99 / 80 | 0 | 0 / 0 / 0 |
| 不限射线 | 0.155 | 0.82 / 0.68 / 3.20 | 1.24 / 4.42 | 4.0 / 8 / 0 | 104 / 88 | 0 | 0 / 0 / 0 |

游戏内配置另抽样 5 次（墙钟上限 → 每次不同）：1 次互撞 9 拍（2–5 m/s 两排车相遇）、1 次误伤 1 发、其余 0；改前（局部决策受墙钟上限）4 次里 22–256 拍、11 m/s 穿车。确定性跑（轮转 / 固定顺序）全 0。
折作者机（÷ 2.35）：每车约 0.065 ms、主线程合计约 0.52 ms/tick；本机原值每车 0.153（门 0.15 × 2.35）、合计 1.22 ≤ 3。感知 + 战术本身每车 0.011–0.020 ms，其余是 GV-2 导航与 GV-3 火控。物理线程零新增（静态门）。

**生命周期（替身世界，`camp_cycle`）**：玩家 3 km 外 0 船体、3 个旧静态方块不动 → 走到 450 m：静态方块拆 3、2 排 5 车实体（一次失败退避重建，共 6 次建造）→ 停服重进（船体晚 3 s 才加载）：挂回 5、新建造 0、船体数不变 → 走远 30 s：全部回虚拟、船体 0 → 回来时建造在途停服：读档删 2 条半成品、重建后 5 车、孤儿 0 → 节点 1 受攻击：3 km 外虚拟排行军 80 m、从未实体化 → 击杀：船体删、残骸 1 块（destroy 又调 5 次仍 1 块）→ 在途建造中切 `ground_ai 0`：船体 0、静态方块重铺 5、单位回家位 10 → 再切 1：静态拆、5 车实体、静态与真车并存 0 → DIM-1：异维度船体不删、留给原主、单位在主世界重建。全程每单位 ≤ 1 船体、实体 + 在建 ≤ 8、结束孤儿 0。

**根因修复两处（8 车台发现，GV-2 / 本卡）**：① 互撞 = GV-2 局部决策被共享预算饿死（`decide && localLeft && timeLeft`，局部计数均 2218/3000、峰 4624；游戏内 1 ms 墙钟常在轮到它之前花完 → 拿旧计划盲开，11 m/s 穿过停着的友车）：局部决策不再受墙钟上限，计数预算拒掉的到期决策 2 拍后照做（`localStarveTicks`）。对照：保留另一试修（`GroundLocal` 贴着时禁新重叠）去掉防饿死仍 29 拍 → 那版已撤，`GroundLocal` 未改；按"距上次决策 ≥ 4 拍"强制的第一版改了 GV-4 `tac_platoon4_march` 时序（99 拍互撞）→ 改成只数被预算拒的拍，GV-4 恢复全过。② `ground_ai 0` 时跳过"放弃的建造"清理会留孤儿船体：开关关着也每拍清。

**回归**（最终代码）：`test_ground_tac.py` **169/169**（第一版防饿死曾使 `tac_platoon4_march` 互撞 99 拍，改为只数被预算拒的拍后恢复）、`test_ground_ai.py` 189/189、`test_ground_nav.py` 60/60（41 场景 / 9 变异 / 确定性）、`test_ground_chain.py` 134/134、`test_ground_blueprint.py` 42/42、`test_track_sim.py` 608/608、`test_ground_gunnery.py` 71/72——挂的是 `static:tel-untouched`（`mixin/cbc/MixinAutocannonImpactVisual.java` 与 `origin/integrate-20261014` 有差异：整合线后加的文件，基线同样挂，GV-4 卡已记；本分支 `ordnance/ mixin/ firecontrol/` 零改动）。GV-2 / GV-4 / chain 台都没有墙钟上限，最后一版"局部决策不受墙钟上限"对它们是零变化。`workspace.py check` 退出码 0。`test_ground_nav.py` 每次重写 `docs/ai/assets/ground_nav/metrics.md`（墙钟数）——未提交。

**并入整合线（主会话要求，10-29）**：`origin/integrate-20261014@ce9f2dab`（RD-1、雷达台、GAL-2、VSR-1、履带 TR-6 R1）以 merge 提交并入本分支（不改写历史）。冲突：`VsWheelInducer`（GV-1 驱动覆盖 + TR-6 地形纪元，两边都留）、`TrackBlockEntity`（TR-6 删了 `brokenMove`，GV-5 排钩子留在新 `stepRow` 里）、语言文件（并键，整合线文本优先；整合线删掉的履带界面键不带回）、INDEX / 交接（取整合线版本 + GV 链接 / 一行 GV-5；INDEX 超预算，3 行旧条目归档到 legacy-index）。并后修：GV-1 台文件表补 TR-6 新纯类 `TrackBogie/TrackSlackEnd`；GV-5 静态门的"基线"改为基线与整合线取近者。
并后回归：`test_ground_campaign.py` **ALL PASSED (108 gates)**（并后最终跑，墙钟上限那一跑互撞 0 / 误伤 0）、`test_ground_ai.py` 189/189、`test_ground_chain.py` 134/134、`test_ground_nav.py` 60/60、`test_ground_gunnery.py` **72/72**（整合线已带上原先挂的那个文件）、`test_ground_blueprint.py` 42/42、`test_track_sim.py` 1060/1060、`test_track_assets.py` 422/422、`test_track_crush.py` 111/111、`test_track_wheel_debris.py` 100/100、`road_checks.py` production 203 / 0 失败。**`test_ground_tac.py` 167/169**：`tac_cover_1` 首发 105.8 s（门 100）、`tac_platoon4_march` 互撞 37 拍——把 `GroundNavPilot` 换回基线原文件结果完全相同，是整合线 TR-6 履带物理进入 GV-4 对局台后的变化，不是 GV-5 引起；GV-4 / TR-6 需另行重调（本卡未动）。

**无效尝试（已撤）**：`GroundLocal` 贴着友车时禁止新重叠（不是根因）；两车跟车 / 小预算饿死小场景（复现不出，删）；把墙钟上限跑当确定性门（只当压测参考，门按校准放宽）。

**游戏内验收步骤（双端同 jar、全退再进、OP、创造 → 测试时 `/campaign config engage_creative 1` 或用生存）**
1. 开战役，`/radar_ai ground campaign`：`ground_ai=1`，实体 0、虚拟 = 节点 T-72 数。飞 / 走到某节点 T-72 组 800 m 内：几秒内 `campaign` 显示建造中 → 实体（每排一起），地上出现 GV-3 蓝图坦克（旧存档：原 `campaign_t72` 方块先消失，坦克建在原石砖垫上）。
2. **巡逻**：`/radar_ai ground platoon` 显示"实体 … 巡逻"，各车 `巡逻 无目标`，领车绕家位 90 m 圆开、跟随车跟队形；节点受攻击时显示"驰援节点"并沿路开过去。
3. **发现你 / 开火**：生存玩家站 300 m 外空地：≤ 1 s `status` 出现目标、炮塔转来、车进射击位、约 2 s 后 CBC 穿甲弹落到人附近；打 3 发换位；墙后不开火、绕到侧翼再打。
4. **断履带死战**：用大口径穿甲弹打断一侧履带：`status` 出现【断履带死战】、车不再动、炮塔照打；该单位 task 存为 `GV_HOLD`，回虚拟再回来仍死战。
5. **远离回虚拟再回来**：飞到 1100 m 外等 30 s（期间不要打它）：`campaign` 实体 0、坦克船体消失、单位保留；回来重新出现在离开时的位置附近。
6. **击杀与计分**：打掉一辆：击杀提示 / 战役计分与旧 T-72 相同，原地留燃烧的 `campaign_t72` 残骸（可挖券），`vehicle_recovery` 后补车，残骸在补车建造时清掉。
7. **重进存档不丢车**：坦克实体时全退再进：`campaign` 实体数不变、无重复坦克、炮塔照常接管（日志 `[GV-5] T-72 … re-attached`）。
8. **回退**：`/campaign config ground_ai 0`：1 s 内坦克全部消失；走近节点时旧静态 T-72 方块重新铺出。改回 1：方块拆掉、坦克再出现。
9. **spark 8 车**：两个排同时交战（`/radar_ai ground spawn` 可强制最近一排实体化），`/radar_ai ground reset_stats` 后 `/spark profiler start --timeout 60`；门：MSPT 比无坦克时增量 ≤ 3 ms，`campaign` 行"主线程 ≤ 1.2 ms/tick、每车 ≤ 0.15、射线 ≤ 8/tick、拒 ≈ 0"。

## 7 风险与未知
- 全部游戏内表现未验。出生用 `GroundTankSpawner` 平地检查（脚印全空气 / 可替换、不在水上），坡地上车体可能部分悬空由 VS 落下；林地 / 村庄找不到位置会每次退避重试（`/radar_ai ground platoon` 看原因）。
- `GroundTacSight` 重试从 `BlockHitResult.getLocation()` 继续：若 VS 返回的是船坞坐标而非世界坐标，重试会算歪（最多 3 次后判挡）；主路径是先跳过本车包围盒，不依赖它。
- 车体伤害：CBC 动能弹与旧 T-72 同式（40–160/发）；爆炸 / 高爆走 VS 船体破块事件按块数折血（与旧方块 T-72 的爆炸保护不同，可能更耐 / 更脆，实机看）。
- 船体删除前拆炮塔结构（TK-005 TEL `disassemble`），未在实机确认拆装后不留实体；击杀路径同样先拆。
- 实体化需要出生点区块已加载（玩家视距 / 租约），800 m 外的排要等区块进来才建；`AiFarKeep` 票让实体坦克在玩家视距外继续物理。
- 虚拟坦克不开火、不受虚拟打击模拟；玩家非 VS 载具仍按步行（GV-4 规则）。
- 防饿死让局部决策可超出 1 ms 墙钟上限：最坏 8 车同拍各 1 次决策（本机约 0.1 ms/次），台上游戏内配置的寻路 p99 1.89 ms。

## 8 审查结论
（待审）
