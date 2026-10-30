# GV-3 地面 AI 坦克：程序生成 T-72 车体蓝图 + 真实转动炮塔 + CBC 真装填火控

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审 / 运行待验（第 6 段）｜代码提交 `feat/gv3-turret@23666cab`（与 `origin/integrate-20261014` 试合并无冲突）
- 来源：[PL-007](../plans/PL-007-ground-ai-tank-20261029.md) 第 3 段 L7/L9、第 6 段 GV-3；用户 10-29 拍板：车体蓝图我们程序生成｜主炮打真实 CBC 穿甲弹｜炮塔是真实转动结构｜只接战役敌人
- 执行：Claude Opus 5.5（本会话）；允许替代：无
- 准入：能推送 GitHub；无 `libs/` → 编译证据用临时 ForgeGradle 类路径（第 6 段写明版本），整包构建交 Grok
- 审查：Claude Fable 5.1 / 最高（新系统 + CBC 装填 + VS 建船 + 嵌套转台）；专责验收：无
- 基线：`integrate-20261014@b75e0cf4`｜分支 `feat/gv3-turret`
- 部署：本卡不部署、不合线、不开 PR
- 相关技术卡 / 经验：已查技术卡索引——[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)（多级转台，不变量全守，代码一行未改）、[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（船坞 ≠ 世界：火控入口加闸）；经验 [飞行弹船坞](../../../工作经验/lessons/projectile-shipyard.md)（CBC 弹不 pin/discard）、[履带](../../../工作经验/lessons/tracks.md)、[吊舱 CBC](../../../工作经验/lessons/gun-pod-cbc.md)、[巨炮](../../../工作经验/lessons/naval-gun-reset.md)（CBC 阻力 ∝ |v| → 求解器 quadratic=true）、DIM-1（`fix/campaign-dim` 的 campaign-dimension：战役单位只在主世界、不用 TAOV 池船）
- 不许碰：`ordnance/*`、`mixin/create|cbc/*`、`firecontrol/*`（玩家转台 / 炮手座 / 火控手感）；Registry ID、NBT 键语义、SavedData；主通道；GV-1 驱动 / 核心方块、GV-2 寻路

## 1 目标与玩家可见结果
战役敌方 T-72 换成一辆真的 VS 坦克：低矮炮塔真的转、炮管真的俯仰，炮膛里真的装进 CBC 穿甲弹和药筒，开火由 CBC 自己发射、飞行、穿甲；行进间颠簸、转向时炮口稳在目标上，瞄准稳了才打，7.5 s 一发。车体是程序生成的 T-72 外形（楔形前装甲、侧裙、车尾油桶、低矮炮塔、125 mm 级长炮管）。本卡交付车体 + 炮塔 + 火控 + 建造流程；会开会找路的 AI（GV-1/2/4）和战役接入（GV-5）不在本卡。

## 2 已证事实（读码 + CBC 5.8.2 / VS 2.3.0-beta.10 jar 反编译与数据包）
**a 嵌套转台装在会动的 VS 船上**
- 一级 `ordinance_tel` 是船坞里的普通 BE，tick 照常；伺服服务端权威、客户端同一伺服（`OrdinanceTelBlockEntity.java:298`）、有变化才发包（`:343`）。TK-005 不变量对船上 / 地上无区别，玩家船上的转台就是这条路。
- VS 实体表（jar `data/create/vs_entities/*.json`）：`create:contraption`、`create:super_glue` → `valkyrienskies:shipyard`，留在船坞随船渲染；所以车体颠簸只改船的变换，转台角度在船体系里不受影响，**不用额外同步**；稳定由服务端 AI 每 tick 重算目标完成。
- 俯仰：CBC 子结构的俯仰由 `drivePitch` 直接写 `poce.pitch`（`OrdinanceTelNestOps.java:1560`），TEL tick 再按 `tel.pitch()` 写一次（`:1419`）——**没有限速**，AI 必须自己限速。
- 组装：一级组装 → `prepareCbc`（`:802`）在炮座上方 2 格（空则 1 格，`assemblyPos :865`）组炮；转台抓结构要强力胶（`OrdinanceTelContraption`"强力胶转台结构"）；钢炮 `connectsInSurvival=false`（CBC `CBCBigCannonMaterials`），程序放置的炮身块必须自带 BE `Connections`，否则组不成炮。
- 碰撞：结构实体不与地形碰撞（炮管能插进墙，只是画面）；VS 不把结构实体算进船的质量（炮塔组装后船变轻、重心变低，第 6 段数值）。
- 读档：转台 / 炮座按 TK-005 存实体 NBT 自己恢复；GV-3 的火控登记不存盘（GV-5 读档后按船号 + 转台船坞坐标重新 `attach`）。

**b AI 怎么下目标、开火、装填**
- 下目标：与炮手座 / TAOV 控制器同一入口 `taov$setYaw/Pitch`（船体系，`OrdinanceTelBlockEntity.java:489/514`；炮手座换算 `OrdinanceTelGunner.java:103`）。
- 开火：直接调炮实体的 `MountedBigCannonContraption.fireShot`（`fireRiders` 里同一调用，`OrdinanceTelNestOps.java:1610`）。
- **真实装填可行**：CBC 公开静态 `CannonMountPoint.bigCannonInsert(stack, simulate, cannon, poce)` 就是机械臂给已组装炮装弹的接口，只认速射闩：先 AP 弹（`createbigcannons:ap_shot`）、再满级大药筒（`BigCartridgeBlockItem.getWithPower(4)`），每次之后 40 tick 装填冷却（`quickfiringBreechLoadingCooldown`，本模组 `MixinCannonMountPointInsert` 按邻炮放大，单炮 ×1）；冷却只在炮实体 tick 里走（`MountedBigCannonContraption.tick`，需要控制器，TK-005 的 `OrdinanceTelCbcControl` 有）。下一发进膛时 CBC 把空药筒退出来交给调用方（虚拟弹仓直接丢弃）。→ **选真装填，不走退路**；`CbcMsTankShot` 仍是旧静态 T-72 的发射方式，本卡不用。
- 弹道（CBC `fireShot` + 数据包）：初速 = 药筒级数 × 2 = 8 格/tick；应力 4 × 0.5 = 2 ≤ 钢速射闩强度 2；散布 4 × 2 = 8，弹所在药室 + 每节空炮管各减 1.4 → 需要 6 个 → 炮 8 格（闩 + 药筒室 + 弹室 + 5 管），最终 0.025；卡膛条件 药量/炮管 < 1（8/5 不卡）；出膛点 = 炮口外一格中心往回 2 格。阻力 `drag × |v|`、g −0.05。
- VS `WorldEntityHandler.moveEntityFromShipyardToWorld`：船坞里生成的弹搬到世界，速度旋转后加上（船速 + ω×r）× 0.05 → 火控的本车速度 = 点速度 / 20。
- 射界：8 格/tick、+14° 平地约 390 m（350 m 飞 3.5 s）；PL-007 L6 的 600 m 打不到（已登记到 PL-007 接口段）。

**c 生成成 VS 船（不用 TAOV 池船）**
- 先例：`PvpAiHullFactory.java:63`、`BlueprintIO.java:266` 都是"世界里放方块 → `VS2ShipOps.createShipWithBlocks`"。
- 胶不能先刷在世界里（建船只搬方块）；建船后在船坞补 `SuperGlueEntity`（`BlueprintShipEntities.java:636` 同法），VS 留它在船坞。
- 方块不转向放（车头南），建船后用 `VsPhysics.teleportPose` 绕自身转到要的朝向 → CBC 炮身 BE 里的方向（Connections）不用改写。
- 只在主世界（DIM-1）。

**另：顺带发现（不在本卡范围，未改）** `ai/ship/ShipWeapons.java:49` 把目标速度（m/s）`× 1/20` 传给 `solveCbc`，而求解器按"格/秒 × 飞行秒数"算提前量（`FireControlSolver.java:99`，`CampaignTankGun` 传的就是格/秒）→ 舰船 AI 的提前量小了 20 倍，建议 SH 线核实。

## 3 设计（定死）
- 纯类（只依赖 `Vec3` + 火控，离线可编）`ai/ground/gun/`：
  - `GroundGunFrame`：船→世界四元数、世界方向 → 船体系方位 / 俯仰（预测下一 tick 车体姿态 `exp(ωΔt)·q`）、TK-001 闸 `plausibleWorld`（离船心 ≤ 96 格、不是船坞坐标）。
  - `GroundGunSpec`：T-72 常量（方位 24°/s、俯仰 6°/s、−6…+14°、7.5 s、39 发、8 格/tick、g −0.05、drag 0.01×|v|）+ 每 5° 方位俯角表（蓝图算出）。
  - `GroundTurretPort`：一座真实炮塔要给火控的东西（船姿态 / 角速度 / 点速度、耳轴世界坐标、炮膛方向、命令、膛状态、装填、开火）。
  - `GroundGunnery`（L7）：目标外推 → 出膛点视线 + 弹道偏量（每 4 tick `solveCbcOrMaxWarm`，每车一个热启动 bank）→ 稳定器 → 方位给 TEL、俯仰自己限速 + 俯角表（转炮塔时取整段扫过方位的下限，先抬炮再转）→ 闸门（装好、有解、不越限位、误差 < 0.7×目标角半径 [0.05°, 0.6°] 连续 2 tick、车体角速度 < 8°/s）→ 开火 → 装填状态机（打完 1 s 后先弹后药筒，7.5 s 后才算装好）。发包：将要开火时每 tick（变化 > 门宽 / 5），否则 ≤ 每 2 tick（变化 > 0.05°）。
- 游戏接入：`GroundTurretMount`（实现端口；炮膛方向与耳轴从 CBC 炮实体 `toGlobalVector(…, 0)` 读回 = CBC 开炮用的姿态；耳轴过 `VsPhysics.pointToWorld`）、`GroundGunLoader`（`bigCannonInsert` + 读膛）、`GroundGunRegistry`（服务端 tick 末尾：步进建造、登记、tick 火控；停服清空）、`GroundGunEntry`、`GroundGunCommands`（OP `/radar_gv3 spawn | target me|at|none | fire | auto | status`）。
- 车体 `ai/ground/body/`：`GroundBlueprint`（读 jar 内 `data/radaraddon/ground_blueprints/t72.nbt` + `gv` 元数据）、`GroundTankBuild`（放方块带 BE → 建船 → 转向 → 补胶 → 组转台，每步一 tick）、`GroundTankSpawner`（队列，最多同时 4 个）。
- 离线：`tools/ai/ground_blueprint.py`（生成 + 校验 + 预览）、`test_ground_blueprint.py`、`test_ground_gunnery.py`。
- 存档 / 网络 / 注册：**都没改**（无新 Registry ID、无新 NBT 键、无新包；船名 `ai_ground_t72_<船号>`）。`ground_ai_core` 是 GV-1 的 id，未注册前蓝图里那格读成空气。
- 明确不做：驱动 / 寻路 / 战术 / 战役接入；读档后的火控自动重登记（交 GV-5）。

## 4 验收（不许删改；要改先在卡上申请）
1. 可行性三问写进第 2 段，结论（真装填 / 退路）与理由明确。
2. 蓝图离线校验全过：两侧履带对称连续朝前、侧别 / 端格 / 侧裙；核心朝前；转台 / 炮座 / 耳轴；炮身连接与 CBC 装药规则；Create 组装只吃炮塔 + 炮；组装前后重心在两履带之间且偏低；尺寸不超内置蓝图上限、不改玩家船规则；炮塔 360° × −6…+14° 炮身不碰车体（俯角表）；出膛点与首 tick 弹道段在车体外；炮口高度；生成可复现；预览 PNG。蓝图变异 ≥ 5 条全被抓。
3. 火控离线闭环：车体静止 / 匀速小颠簸 / 大颠簸 / 蛇行 / 原地转向，目标静止 / 横穿 / 蛇形，统计瞄准误差、首发命中率、首发用时、每 tick 用时、发包率；装填 7.5 s；射界外不开炮并报原因；转炮塔不穿车体。
4. 坐标专项（TK-001 类）：船体偏航 / 俯仰下世界↔船体系、下一 tick 预测、船坞坐标被拒、火控拒绝从船坞坐标瞄准；变异检查。
5. 火控变异 ≥ 5 条全被抓。
6. 玩家转台 / 炮手座手感不变：`ordnance/`、`mixin/create|cbc/`、`firecontrol/` 与基线无差异；TK-005 现有测试照过。
7. 编译证据（不能整包构建就用临时类路径 javac，错误与基线比）；新类顶层、无匿名 / 内部类、无枚举 switch；`workspace.py check` PASS。
8. 游戏内验收步骤写清（交整合卡）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号见第 6 段
- [x] 编译：见第 6 段（临时 ForgeGradle 类路径，非整包）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码 / 变异代码上失败（变异 19/19）
- [x] 无吞异常（失败 `warnOnce` 带堆栈）；静态状态停服清空（`GroundGunRegistry.onServerStopped`）
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 不违反 TK-005 / TK-001 不变量（TK-005 代码零改动；火控入口有 TK-001 闸）

## 6 结果
**修改申请（执行者 10-29）**：PL-007 第 4/6 段原写交战距离 150–600 m；CBC 8 格/tick + T-72 +14° 平地射界约 390 m（第 2 段 b），已在 PL-007 接口段登记"≤ 380 m 或抢高地"，请 GV-4 按此。本卡验收条目未改。

| 验收 | 证据 | 状态 |
|---|---|---|
| 1 | 第 2 段 a/b/c；结论：**真装填**（`CannonMountPoint.bigCannonInsert` 速射闩），退路不用 | 读码 + 反编译 |
| 2 | `test_ground_blueprint.py`：41 项全过（含"生成可复现 = 仓库 .nbt 逐字节""Java 俯角表 = 蓝图"）；变异 9/9 被抓（少一格履带、核心朝后、平前装甲、炮身不连、履带侧别反、一侧加重、短炮管、车体块挡炮、炮座上方被占）。数值：车体 7×5 m、全长 10 m（炮口在转台前 6.5 m）、车高 2.69 m（舱盖顶）、炮口高 2.0 m；54 格；组装后 51.0 t、重心 r −0.02 / f −0.21 / h 1.00 m；组装前 76.2 t、h 1.34 m；俯角表 正前 −6°、侧前 −2°、正侧 −4°、正后 −1.5～−2.25°，+14° 全向不碰（余量 ≥ 2 cm）；出膛点与首 tick 8 m 段落在车体里 0 次；初速 8 格/tick、应力 2/2、散布 0.025、不卡膛 | 离线过 |
| 3 | `test_ground_gunnery.py` 72 门全过（n = 60 次交战 / 场景，下表）；装填间隔 7.5 s、3 发打光报 out of ammo；600 m 报 above elevation limit 不开炮、近处低目标报 below depression limit；三段扫炮塔（前低 → 侧低 → 后低）俯角违例 0 | 仿真过 |
| 4 | 坐标 11 项：随机四元数往返 4e-15、方向约定 = `FireControlSolver.aimDirection`、偏航 90° / 俯仰 10° 车体换算、下一 tick 预测、船坞坐标（−2.79e7）/ 远点 / NaN 被拒、火控遇船坞耳轴不发命令并报 "turret position not in the world" | 仿真过 |
| 5 | 火控变异 10/10 被抓：去掉稳定器预测、世界方向当船体方向、旋转方向反、忽略本车速度、忽略目标速度、阻力模型错、去掉 TK-001 闸、去掉扫过俯角限、不等稳瞄就开火、偏航符号反 | 仿真过 |
| 6 | `ordnance/`、`mixin/create`、`mixin/cbc`、`firecontrol/`、`OrdinanceTelRenderer` 与基线 `git diff` 为空（`test_ground_gunnery.py` static:tel-untouched）；`test_tel_nest` 28/28、`test_tel_levels` 27/27、`test_tel_gunner` 25/25 | 静态 + 测试过 |
| 7 | 临时 ForgeGradle 6 类路径（forge 1.20.1-47.2.0 official、Create 0.5.1.j + Flywheel 0.6.11-13 + Registrate 1.3.3、**CBC 5.8.2**（线上 jar；整合包 5.8.3edited 待 Grok）、VS 2.3.0-beta.10、JOML 1.10.5，JDK 17.0）`javac -sourcepath src/main/java` 编 12 个新文件：**新文件 0 错**；全闭包 911 错全在别的文件（缺 TAOV / CBCMS / ControlCraft / CC 等 jar，未改动的文件）；12 个新文件各注入一个未定义符号，12 个全部报出（确认真的编到）。新类全顶层、无匿名 / 内部类、无枚举 switch（同测试 static 段）；`workspace.py check` PASS。**没有 reobfJar** | 编译过（非整包） |
| 8 | 第 6 段末"游戏内验收" | 待验 |

火控指标（n = 60，目标 = 坦克 5×2.5×7 m，步兵 0.6×1.8 m；装填已就绪、炮塔从车头起转）：

| 场景 | 首发命中 | 首发用时 | 开火误差 | 发包/s | µs/tick |
|---|---|---|---|---|---|
| 静对静 150 / 350 m | 100% / 100% | 2.0 / 2.4 s | 0.07° / 0.01° | 1.6 / 1.7 | 31 / 42 |
| 静对静 200 m 步兵 | 100% | 2.0 s | 0.014° | 1.6 | 22 |
| 横穿 10 m/s 250 m、8 m/s 350 m | 100%、100% | 1.6、2.0 s | 0.12°、0.07° | 20、19 | 32、45 |
| 蛇形目标 300 m | 93% | 1.7 s | 0.06° | 20 | 35 |
| 行进 8 m/s 小颠簸 → 静止 300 m | 95% | 1.7 s | 0.11° | 20 | 26 |
| 行进 → 横穿 250 m | 100% | 1.6 s | 0.17° | 20 | 24 |
| 10 m/s 大颠簸 + 冲击 250 m | 65% | 3.3 s | 0.17° | 20 | 35 |
| 蛇行 250 m / 原地转向 250 m | 97% / 100% | 3.0 / 4.8 s | 0.11° / 0.07° | 20 / 18 | 21 / 28 |
| 俯仰晚一 tick 生效（游戏可能如此）：静 350 / 行进 300 / 横穿 250 / 大颠簸 250 | 100% / 87% / 100% / 67% | — | — | — | — |

稳瞄（固定目标 300 m，炮已装好时的瞄准误差）：静止 p95 0.007°；小颠簸 p50 0.13° / p95 0.41°；大颠簸 p50 1.08°（俯仰驱动 6°/s 饱和，靠闸门等平稳瞬间）；蛇行 p95 0.68°；原地转向 p50 0.07°。

**游戏内验收（运行待验，交整合卡）**——双端同 jar、全退再进；需 `ground_ai_core`（GV-1）合入前核心那格是空的，不影响本卡：
1. 主世界平地，OP `/radar_gv3 spawn`：前方 12 格出现 T-72；日志 `[GV-3] tank t72 build done: ship N turret assembled`。看：两侧 7 格履带带侧裙、楔形前装甲、车尾两个油桶、低矮深色炮塔、8 格长炮管；车落地不弹飞。
2. `/radar_gv3 status`：`reloading` → 约 2–3 s 后（先弹、40 tick 速射闩冷却、再药筒）变 `no target`，膛 2。
3. `/radar_gv3 target me`，绕车走一圈：炮塔 24°/s 跟随，炮管不穿车体（转到车尾先抬炮）；另一玩家看到的炮塔同步（TK-005 同步）。
4. 站在 200–350 m 外 `/radar_gv3 auto true`：7.5 s 一发 CBC 穿甲弹（原版 CBC 弹实体、炮口焰、后坐），落点在人身上；`status` 误差 < 门宽才开火。
5. 600 m 外：不开火，`status` 报 above elevation limit。
6. 用别的载具顶 / 撞这辆车让它晃：炮口稳在人身上（误差回到门内才开火）。
7. 存档退出再进：炮塔仍是组装状态、角度不丢（TK-005）；火控登记不存盘（`status` 没有它，需 GV-5 重新 attach——预期）。
8. 打掉转台方块 / 炮：`status` 报 no turret，不报错刷屏。

## 7 风险与未知
- **CBC 版本**：反编译与编译用线上 5.8.2；整合包 5.8.3edited 若改了 `bigCannonInsert` / `fireShot` / 材质数值，会编不过或装填失败（失败有 `[GV-3] turret insert failed` 一次日志，火控停在 reloading，不会乱打）。
- **转台方块正上方是炮身块**（药筒室压在 `ordinance_tel` 上方）：Create 先把它吃进一级结构，再由 `prepareCbc` 剥给炮；与玩家常见搭法不同，组装实机待验。若失败，退一步是把炮整体前移一格（炮口伸出变 4 m）。
- **TAOV 偏航约定**：命令沿用炮手座的 `taov$setYaw(MC 偏航)`；万一约定不同，炮口方向是从 CBC 炮实体读回的，误差永远到不了门内 → 只会不开火、不会打错（`status` 可见），需改换算。
- **俯仰生效时机**：服务端 CBC 炮座俯仰立即写，但 `toGlobalVector(…, 0)` 可能用上一 tick 的角度；仿真两种都测了（第 6 段），实机看 `status` 误差。
- **发包**：行进中跟踪时 TEL 约 20 包/s（将要开火时每 tick 改目标），静止 < 2 包/s；8 车同时交战约 160 包/s，需 GV-5 压测看带宽。
- **车体质量**：VS 不算结构实体质量，组装后 51 t（TR 仿真重型验到 60 t）；GV-1 用这张蓝图辨识 `GroundModel`。蓝图没有 Create 传动，GV-1 驱动覆盖必须不依赖动力网络（已登记 PL-007）。
- **建船位置**：只检查未转向的落脚格；转到非南朝向时绕质心转，可能压进旁边地形（VS 推开）。GV-5 选开阔平地。
- **炮管不碰地形**：结构实体与地形无碰撞，贴墙时炮管会插进墙（只是画面）；出膛点在墙里时弹从墙里出来——GV-4 选射击位时要有视线。
- **读档**：火控登记不存盘，GV-5 负责重新 attach；GV-3 的 `/radar_gv3` 只是验收工具。

## 8 审查结论
（待审）
