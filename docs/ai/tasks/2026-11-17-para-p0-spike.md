# PA-0 伞兵 NPC 小样：生物能否在 VS 机身上走（静止 / 飞行中）、过门、爬梯、上登机梯、走出舱门

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡）
- 来源：策划卡 [PL-021](../plans/PL-021-paratrooper-npc-20261117.md)（7.0–7.2 已拍板；D-A8：飞行中真的走到舱门）
- 执行：CREW 会话（Claude Opus 5.5 / 高）；允许替代：无
- 准入：推送 GitHub ✅；TK-017 容器真 Forge 47.2.0 + 真 VS 2.3.0-beta.10 + Create 0.5.1.j ✅；整模组编译 ❌（只做容器测试模组）
- 审查：Fable 子会话（审卡 + 审结果）
- 基线：`feat/crew-p1-npc@cd397d23`（P1 返修版，复审中）｜分支名：`feat/para-p0-plan`（卡与 TK-019 同分支）
- 部署：不部署；本卡**不改游戏代码**，只交测试驱动、日志、截图和 TK-019
- 相关技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)（乘员不变量；其“原版寻路在船上走不了”是推断，本卡证实或证伪）、TK-004（船坞 / 世界坐标）、TK-017（容器真游戏）
- 不许碰：`src/main/**`（本卡零生产代码）；VS 物理线程类；`parachute/*`（CR-1 的 PC-7）

## 1 目标与玩家可见结果
回答 PA-1/PA-2 能不能按 PL-021 方案 C（真走 + 少量脚本动作）做：在容器真游戏里用原版生物和 P1 乘员实体，逐项实测，结果写成 TK-019（已证 / 无效试法 / 不变量）。玩家可见：无（测试截图给用户看）。

## 2 已证事实
- VS 2.3.0-beta.10 jar 内 `valkyrienskies-common.mixins.json` 含：`feature.ai.node_evaluator.WalkNodeEvaluatorMixin`（注入 `WalkNodeEvaluator.getBlockPathTypeStatic`，私有方法名 `getBlockPathTypeForShips`：把世界格位置换到与之重叠的船上读船方块的寻路类型）、`SwimNodeEvaluatorMixin`、`PathNavigationRegionAccessor`、`feature.ladders.MixinLivingEntity`（船上梯子可爬）、`util/EntityDraggingInformation` / `EntityShipCollisionUtils`（实体与船碰撞、被船带着走）。**这些都只是类名与注入点，行为未实测。**
- P1 已证（`工作经验/lessons/crew-seat-boarding.md`）：原版寻路能走到船旁地面点；`moveTo(x,y,z)` 精度 1 格会停在 1.5 m 外，要 `createPath(格, 0)`。
- 登机梯 = 世界坐标里的实体 `BoardingLadderEntity`，碰撞是小盒子（`BoardingLadderGeometry`，纯类），玩家能走；原版寻路不认实体碰撞（推断）。
- 原版生物开门 = `InteractDoorGoal` 对**世界坐标**的门方块；船上的门在船坞坐标（推断：原版开不了）。

## 3 设计（定死）
测试模组驱动 `selftest/ParaSpikeTest`（`-Dpara.spike=<场景>`），沿用 P1 容器底座（`tools/ai/crew/realvs/`）；只读 / 只调用真 MC、真 VS、P1 真源码；每秒一行日志（生物世界坐标、是否在船上、`nav.isInProgress`、路径节点数与终点、离目标距离），关键时刻截图。
- **S1 静止船上走**：地面 → 船上一段楼梯/台阶 → 甲板 10 格外的目标点（目标按船坞格换算到世界）。原版 `createPath(目标格, 0)`；记录路径节点是否落在船体上、能否到达、用时。
- **S2 飞行中走**：同一艘船用 VS 力或速度匀速平飞（≥ 10 m/s，离地 ≥ 20 格），生物先站在甲板上，再每 10 t 重算到“机尾门”格的路径；记录是否一直在船上（不滑落、不穿模）、能否走到、走路动画是否有（截图 + `walkAnimation.speed`）。**这是 D-A8 的门槛项。**
- **S3 船上梯子**：船上竖一列原版梯子（2–4 格），生物路径要上去；记录能否爬上（VS ladders mixin）。
- **S4 船上门**：船上原版木门 / 铁门（关）/ 活板门；记录寻路是否把门当可走、原版 `InteractDoorGoal` 能否开船上的门；不能时试测试驱动里的“按船坞坐标开门”（`DoorBlock.setOpen`）并记录效果。
- **S5 登机梯**：放 `BoardingLadderEntity`（平台 2 格）贴着船门；记录原版寻路能否上梯；不能时试脚本：沿 `BoardingLadderGeometry` 踏板点逐格 `moveTo`（带走路动画）。
- **S6 出舱**：飞行中生物走到门口格后再往外一步 → 是否离开船、落进世界、离船速度是否继承机速（伞兵出舱要甩在机后）。
- **S7 出口识别（纯类原型，只放 tools/）**：给一份船坞格快照（可站格 / 实心 / 门 / 空），找“舱内可站格且旁边是机外空气”的出口格；用 S1–S6 那艘船的真实快照跑一遍，打印候选。
- 每个场景都照实记录：能 / 不能 / 部分；不能时写失败表现与日志。**不得为过验收改 VS 或写 Mixin。**

## 4 验收（不许删改）
1. S1–S6 各至少 1 轮容器真游戏日志（逐秒）+ 至少 1 张截图，摘录入库 `tools/ai/crew/realvs/logs/para-*.txt`、`shots/para-*.jpg`。
2. S2 跑 ≥ 2 轮（不同航向）；结论写明“飞行中能 / 不能真走到门口”，不能时给出最小可行的替代（例：驱动里每刻按船速补偿目标点）并实测一次。
3. S7 纯类原型在 S1 那艘船的快照上找到人为放的两个出口（尾门、侧门），且不把舱内窗户（高处、下面没地）当出口；带 ≥ 3 条反例测试。
4. TK-019 写成：已证（每条带日志文件名）、无效试法、不变量、对 PA-1/PA-2 的建议（哪段真走、哪段脚本、哪些要我们自己的类）。TK-018 那条“原版寻路在船上走不了”的推断按结果改写。
5. 驱动代码以 `.java.txt` 入库，能照 README 复跑。
6. 不改 `src/main/**`（`git diff --stat` 证明）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 各场景日志 / 截图路径
- [ ] S2 结论与替代实测
- [ ] S7 测试通过数 + 反例
- [ ] TK-019 / TK-018 / 技术卡索引更新；`workspace.py check` 通过
- [ ] `src/main/**` 未改

## 6 结果（执行者填）

## 7 风险与未知
- VS 的寻路注入可能只处理“与世界格重叠的船格”，船转了角度时格子对不齐；飞行中路径节点每刻都在变 → 原版 `PathNavigation` 可能频繁判卡住（stuck）后放弃。
- 被船带着走（dragging）对非玩家生物是否成立、在高速时是否会滑落，未知。
- 登机梯在世界坐标、飞机在船坞坐标：梯顶到机门这一步跨了两套坐标。

## 8 审查结论（审查者填）
