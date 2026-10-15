# PL004-W2 鱼雷空投：投放包线、入水、自导启动、船体命中世界坐标（预备件）

> 给执行者：复用现有鱼雷实体和鱼雷管，不新增挂架 kind、不新增实体。包线数字由 GPT 6 Astra 验收，第 3 段给的是**结构**和默认值的来源，不是最终数值。
> 零返工一次通过 +10；TK-001 不变量违反算阻断。

- 状态：修后开工（2026-10-15 Opus 审卡，改动大，见第 8 段；改后交 Fable 复审）
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W2
- 执行：Grok 4.7 / xhigh（本机，要进游戏投一次）；允许替代：Claude Sonnet 5.5（纯函数部分）
- 准入：本机 `compileJava --offline`；能在单人世界放一艘船和一架带鱼雷管的飞机
- 审查：Claude Opus 5.5 / 高；专责验收：GPT 6 Astra（投放包线与入水规则）
- 基线：`integrate-20261014@b1008b4`｜分支名：`pl004-w2-torpedo-airdrop`
- 部署：不部署（合整合线后随下一次 EW-02 式部署）
- 相关技术卡：TK-001（爆心/命中点必须是世界坐标）
- 不许碰：鱼雷实体类（面包移植）、鱼雷管方块的存档键与弹仓逻辑、`TorpedoFlight.steer` 的水下转向参数、声学索引、鱼雷威力常量

## 1 目标与玩家可见结果
飞机（玩家或 AI）机体上装鱼雷管，在空中触发投放：鱼雷脱离后按抛体下落、保持姿态，入水时按入水速度和角度判定"正常入水 / 跳弹 / 损毁"，正常入水后直航一段再开自导，命中船体在世界坐标上判定并引爆。投放过高、过快、角度过陡会失败并在日志里写明原因（玩家在聊天栏看到一行）。

## 2 已证事实（`b1008b4`）
- 投放入口：`torpedo/TorpedoOps.spawnFromTube`（`:240-261`）用 `RackVsLaunch.resolve` 算船上管口的世界位姿（船坞坐标安全），然后 `sinkToWater(spawn.pos())` 把生成点压到水面，`shoot(dir,0.9F)`；`finishSpawn`（`:262-281`）标记制导、拷 GPS、`stampShipVelocityBeforeSpawn`、制导弹 `SonarHoming.stamp`、`rejectOwnShipTarget`、发布声学索引。手持投放要求人在水里（`:159-162`）。
- 飞行：`TorpedoFlight.tick`（`:32-61`）：不在水里 → 开重力、不转向；在水里 → 关重力、`steer`（直航弹只保持水平航向，制导弹每 5 tick `SonarHoming.maintainAim`，HIT_PAD 内引爆）；每 2 tick 且已解保险时 `clipShips`；`LIFE_TICKS=1200` 到寿引爆。
- 命中：`clipShips`（`:118-149`）用 `VsShipCache.queryAround` 的**世界 AABB** 做 `fat.clip`，命中点 `at` 是世界坐标；跳过本船和 IFF 友军。
- 引爆：`TorpedoOps.detonate`（`:201-239`）：未解保险（`BreadMissileVsSafety.ARMING_TICKS`）不炸；`WeaponDestruction.beginTerminal(src, center, power)` + `AgmVsBlastHelper.sphereBlast` + 伤害 + 水花。`center` 来自 `clipShips` 的世界坐标，符合 TK-001。
- 鱼雷管：`isGuidedTube/isDumbTube`（`:84-91`）、`insertIntoTube`（`:92`）、红石触发（`:184-199`）、弹仓槽 `findAmmoSlot`（`:312`）。制导管 `HighexplosiveguidedtorpedoblockBlockEntity` 带弹仓。
- 挂架种类表里没有鱼雷（`LaserPodRackScan.java`）；W1 已约定 AI 的 `TORPEDO` 武器组提供器就是机体上的鱼雷管。
- 没有任何鱼雷相关的 `tools/ai` 测试。

## 3 设计（定死）
**A. 空投入口（`TorpedoOps` 新增 `airDrop(ServerLevel, BlockPos tubePos, boolean guided, Vec3 carrierVel, @Nullable BlockEntity gpsSrc)`）**：复用 `RackVsLaunch.resolve` 取管口世界位姿；**不**调 `sinkToWater`；初速 = 载机速度 + 管口方向 × 小分离速度；`finishSpawn` 照旧；额外写 NBT：`radar_torp_air=true`、`radar_torp_dropY`（投放高度）、`radar_torp_dropV`（投放速率）。红石触发的鱼雷管若管口不在水里且在空中（管下方 3 格内无水面），自动走 `airDrop`（现有在水里/水面的行为不变）。

**B. 投放包线（新顶层类 `torpedo/TorpedoDropEnvelope`，纯函数，可单测）**：输入 高度 AGL、速率、俯仰角、前方水面距离；输出 `DropVerdict`（顶层枚举）`OK / TOO_HIGH / TOO_FAST / TOO_STEEP / NO_WATER_AHEAD`。默认门限：高度 ≤ 60、速率 ≤ 1.8 格/tick、俯仰 |θ| ≤ 15°、前方 ≥ 40 格内有水；**门限常量集中在一处，由 GPT 6 Astra 在验收时改定**。`airDrop` 在生成前调用它，不合格不生成并返回原因串；AI 侧（W8）在提案前也调用它（W1 的 `envelopeOk`）。

**C. 干段与入水（`TorpedoFlight`，只在 `radar_torp_air` 时生效）**：
- 干段：保持重力；姿态随速度向量（现有 `setYRot/setXRot` 逻辑复用）；`clipShips` 在干段**不**生效（避免空中撞自己的船），入水后恢复。
- 入水判定（第一次 `wet==true` 的那一拍）：读入水速度与角度；超过"损毁速度"或角度超过"跳弹角" → 按 `DropVerdict` 同一套常量判 `BROKEN`（直接 `discard`，日志一行）或 `SKIP`（反弹一次，速度减半，继续干段）；正常 → 写 `radar_torp_wetTick`，转水下。
- 自导延迟：制导弹入水后先直航 `ARM_RUN_TICKS`（默认 40）再开始 `maintainAim`；`BreadMissileVsSafety` 的解保险计时**从入水拍起算**（不从生成起算），干段不解保险。
- 寿命：`LIFE_TICKS` 从入水起算；干段单独上限 200 tick（掉太久就 `discard`）。

**D. 命中与引爆**：不改。`clipShips` 的世界 AABB 和 `detonate` 的世界坐标路径保持；执行者在第 5 段贴出 `clipShips→detonate→beginTerminal` 三处坐标来源的核对（TK-001 不变量逐条对照）。

**E. 日志**：投放失败、入水损毁、跳弹各一行 `[torpedo-air] ... -> <原因>`，照 TK-001 的 trace 风格；不刷屏（同一管 2 秒内只记一次）。

**明确不做**：AI 投放决策（W8）；新挂架 kind；玩家 HUD 的投放提示（可只用聊天栏一行）；鱼雷性能平衡。

## 4 验收（不许删改）
1. `tools/ai/test_torpedo_envelope.py`（新，编译真实 `TorpedoDropEnvelope`、`DropVerdict`）：五种结论各至少一例，边界值各一例（恰在门限上为 OK，超一点为对应拒）；**演示**：门限改错一处 → 对应用例失败。
2. `tools/ai/test_torpedo_airdrop.py`（新，照 `test_eo_station.py` 的桩方式编译真实 `TorpedoFlight`，世界/实体用桩）：干段不触发 `clipShips`；第一次 wet 时写 `wetTick`；正常入水后 `ARM_RUN_TICKS` 内不调 `maintainAim`、之后调；损毁速度入水 → `discard`；跳弹角入水 → 速度减半且仍干；`LIFE_TICKS` 从入水起算。**演示**：去掉"干段不 clipShips"→ 对应用例失败；把解保险改回从生成起算 → 对应用例失败。
3. 既有鱼雷管行为回归：水面/水下的 `fireGuidedTube/fireDumbTube` 路径代码未改（`git diff` 证明），并在游戏里各发一次照常。
4. 游戏内（Grok 本机，贴日志与截图）：
   - 飞机上的鱼雷管在 40 格高、合规速度红石触发 → 鱼雷落水、直航、自导、命中静止 AI 船并掉方块；`latest.log` 有 `[weapon-destruction] ... -> ok`。
   - 120 格高触发 → 不投放，聊天栏与日志有 `TOO_HIGH`。
   - 俯冲 40° 触发 → 入水 `BROKEN` 或 `SKIP`（按门限），日志一行。
   - 船坞坐标核对：命中日志里的爆心是世界坐标（|x|,|z| < 1e6）。
5. `compileJava --offline` 输出；`python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1、2 通过数与演示失败输出；验收 4 日志/截图路径
- [ ] TK-001 不变量逐条对照（三处坐标来源）
- [ ] `git diff --stat`：只含 `torpedo/TorpedoOps.java`、`torpedo/TorpedoFlight.java`、新纯函数类、新测试、（若需要）鱼雷管方块的红石触发分支
- [ ] 无吞异常；失败路径都有日志一行
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）

## 7 风险与未知
- 面包鱼雷实体是 `AbstractArrow`，干段姿态可能被原版箭的旋转逻辑覆盖；若实测抖动，只在干段每拍重设姿态，不改实体类。
- `sinkToWater` 的现有调用场景（船上鱼雷管管口略高于水面）必须保持；判"空中"的阈值（管下 3 格无水）要在船上实测一次不误判。
- 包线默认值是占位，GPT 6 Astra 未验收前不能写"已标定"。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。阻断："管下 3 格无水就空投"会把甲板高 3–12.6 格的舰船鱼雷管误判（`sinkToWater` 向下找 12.6 格），改按船体是否接触水面判。高：甲板命中 `onHitBlock` 传船坞坐标（TK-001），`detonate` 开头换世界坐标；制导管 ticker 第二触发口；载机速度叠两遍；入水直航段仍经 `readAim` 转向；`detonate` 的保险门 25 拍后放行。中：入水速度读数、干段姿态符号、空中上声纳、鱼雷命中攻击方为空（EW-06 跨卡）。
