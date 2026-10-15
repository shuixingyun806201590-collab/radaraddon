# R3 武器站弹道服务（CS2 式：服务器算命中，客户端只画曳光）+ 对空提前量

> 给执行者：第 3 段架构已定。纯函数先写先测，再接服务器和客户端。验收第 1 条的"按提前量开火必中"是本卡的灵魂，不过不交。
> 零返工一次通过 +10；吞异常、用 FIFO 丢弹凑上限、客户端判伤害，按驳回 −5。

- 状态：**复核通过，可合**（2026-10-15 Fable，`25295df`）；合并时 `RcwsNetwork` 冲突按第 8 段解；第 6 段执行者补，游戏实测等 EW-04。**执行者偏离已登记**：实际执行 Grok 4.7（非卡头 Opus），用户 2026-10-15「可以接受」；积分记给实际执行者
- 来源：[PL-002](../plans/PL-002-rcws-20261015.md) R3（用户 2026-10-15 改方向：弹丸提速、CS2 式非实体弹道）+ 用户报"光电锁定提前量打飞机没起作用"
- 执行：Claude Opus 5.5 / 最高（写代码与纯函数测试）；编译与游戏验证：Grok 4.6 / xhigh（本机贴输出）
- 准入：执行者能推送 GitHub；编译者能在 D:/5 `compileJava --offline` 并进游戏
- 审查：Claude Fable 5.1 / 最高（网络 + VS 坐标 + 性能，A 档）；不是执行会话，写卡人可审
- 基线：`integrate-20261014@b1008b4`｜分支名：`r3-rcws-rounds`
- 部署：本卡不部署；终审通过后合整合线，随下一次 EW-02 式部署
- 相关技术卡：TK-001（世界/船坞坐标：进破坏前先换世界坐标；本卡的命中点同理）
- 不许碰：伤害数值（AP 40、软块阈值、近炸 3/1 格、机枪伤害）、CBC 裂纹规则、存档键、注册 ID、R2 范围（瞄准同步、锁定捕获）、导弹

## 1 目标与玩家可见结果
- 机炮弹快到能打飞机：默认 **400 m/s**（现 84 m/s），机枪 **600 m/s**（现为瞬间命中射线）。数值是常量，用户可再调。**射程不变**：机炮 200 格、机枪 80 格（与现状一致；要改射程须用户单独拍板，本卡不改）。
- 子弹不是实体：服务器每 tick 算到哪、打没打中、伤害多少；客户端只收"开了一枪"和"打中了哪"，自己画曳光和弹着火花。
- 锁定目标后，黄色提前量圆圈落在**真的会命中**的位置；算不出就在目标旁写 `无解`（目标太快/超射程），不再把圆画在目标身上骗人。
- 三站同屏齐射、几百发在天上，炮弹不会凭空消失；切存档/维度不会带上一档的弹。

## 2 已证事实（作者读代码，2026-10-15）
- 机枪：`RcwsGuns.hitscan` 瞬间射线 80 格（已是 CS2 式但无飞行时间）；曳光是服务器发的粒子（`RcwsFireFx.machineGun`）。
- 机炮：`RcwsShellFlight` 全服一张静态 `FLYING` 表，`SPEED=4.2` 格/tick、`LIFE=48`，`size()>48` 时删最早一发（**丢弹**）；不随维度/存档清理。每 2 tick 由服务器发一次尾烟粒子（`cannonTrail`）。
- 近炸 `nearest()` 每发每 tick 调 `VsShipCache.queryAround(level, at, 1.0E6, …)`——查询半径一百万格。
- 船命中：每 tick 用船**当前**姿态测 `pos→pos+vel` 线段，没扣目标船这一 tick 的位移。目标横向快速移动时会穿过去。
- 提前量：`RcwsStationScreen.drawLead`（:559）只在 `heavy` 时画；目标速度用客户端 `VS2ReflectionHelper.getPointWorldVelocity`（客户端是否有效未证）；`RcwsLead.intercept` 无解返回 null 后，**圆画在 `target` 上**（:592 `pip = lead != null ? lead : target`）。
- 弹速 84 m/s 时，任何快于它的飞机都无解 → 这是"打飞机提前量没用"的主因（代码推断，实测确认）。
- 通道 `RcwsNetwork.PROTOCOL="1"`；服务器 tick 入口 `ServerEvents.java:250`。

## 3 设计（定死）
**A. 纯函数 `rcws.RcwsBallistics`（无 MC 依赖，可单测；顶层类）**
- `record Spec(double speedMps, double gravity, double rangeBlocks)`；常量 `CANNON = (400, 0, 200)`、`MG = (600, 0, 80)`。寿命由射程反推：`lifeTicks = ceil(range / (speed/20))`（机炮 20 格/tick → 10 tick；机枪 30 格/tick → 3 tick），飞过的累计距离达到 `range` 时把最后一段截到 `range` 并按 `EXPIRE` 结束——射程严格等于现状。重力字段保留，默认 0（与现在一致）。
- `static Vec3d step(pos, vel, spec)` / 每 tick 位移 = `vel/20`。
- `static Intercept lead(Vec3d muzzle, Vec3d target, Vec3d targetVelMps, Vec3d shooterVelMps, Spec)`：用**同一套 step 模型**解相遇时间（重力为 0 时二次方程闭式；非 0 时 6 次以内迭代），返回 `aimPoint`、`timeSec`，或 `NONE(reason: TOO_FAST | OUT_OF_RANGE | BEHIND)`。射程 = `speed * lifeTicks / 20`。
- 发射速度 = `dir * speed`（**不继承**本船速度，与现在一致；`shooterVelMps` 只为将来留口，本卡传 0）。
- `static double sweptHit(Vec3d p0, Vec3d p1, Vec3d targetVelPerTick, Aabb localBox, Transform world→local)`：在目标船系里测线段 `T⁻¹(p0 + u) → T⁻¹(p1)`（u = 目标该点本 tick 位移），即扣掉目标运动的扫掠测试。返回 0..1 或 -1。

**B. 服务器 `rcws.RcwsRoundService`（顶层类）**
- 替代 `RcwsShellFlight.FLYING`：`Map<ResourceKey<Level>, List<Round>>`，`LevelEvent.Unload` 与 `ServerStoppingEvent` 清空该维/全部。
- 每维上限 512 发；**满了拒绝开火**（站提示"弹道饱和"，`nextGun` 推迟 10 tick），绝不删已飞的弹。
- **每拍成本上限**：服务每拍最多推进 256 发，超出的顺延到下一拍（不丢、不加速补帧），顺延时每 100 拍最多记一行日志。
- **实体宽相每站每拍一次**：同一站在飞的弹，取本拍所有线段包围盒的并集（外扩 1 格）做**一次** `getEntitiesOfClass(LivingEntity)`，各弹只对这份列表做线段相交；不许每发各查一次。
- **未加载区块**：每步推进前对 `p0`、`p1` 所在区块做 `level.hasChunkAt` 检查（只读，**绝不触发加载**）；任一未加载即按 `EXPIRE` 结束。
- 每 tick：`p1 = step(p0)`；先测方块/船（`WorldShipRayClip` 对非自船，命中点进 `sweptHit` 复核快速船），再 `strikeLiving`；命中走**现有** `impact`/伤害/裂纹代码（搬过来，不改数值）。近炸 `nearest` 查询半径改成 `ARM + 本 tick 位移`。
- 机枪改走同一服务（`Spec MG`），伤害与软块规则沿用 `RcwsGuns`；`RcwsGuns.hitscan` 只留给旧调用方或删除（调用方全改）。
- 所有世界点、命中点一律世界坐标；`|x|,|z| > 8e6` 直接结束该弹（沿用）。

**C. 网络（`RcwsNetwork` 升 `PROTOCOL="2"`）**
- `RcwsShotPacket`（S2C，顶层类）：`roundId:int, weapon:byte, origin:Vec3, dir:Vec3(float), serverTick:long`。发给 256 格内玩家。每发一包；机枪连射可合并为 `count + intervalTicks`。
- `RcwsImpactPacket`（S2C）：`roundId, at:Vec3, kind:byte(BLOCK|SHIP|BODY|PROX|EXPIRE)`。
- 服务器**不再**为弹道发尾烟/曳光粒子；炮口焰与命中火花保留现有 `RcwsFireFx`（只在发射和命中各一次）。

**D. 客户端 `client.rcws.RcwsTracerRenderer`（顶层类，自有 buffer 画，不借原版粒子）**
- 收到 Shot：本地按 `Spec` 外推（按客户端本地 `gameTime` 与包内 `serverTick` 之差近似补延迟，差可能有几拍，曳光只是视觉，不追求精确），画亮线段曳光（机炮每发，机枪每 3 发一发曳光）；收到 Impact 或寿命到即停在该点。客户端**不判命中、不算伤害**。
- 每帧最多画 512 条；超出跳过最旧的**渲染**（不影响服务器）。

**E. 提前量（与 B 同一模型）**
- 服务器在站 BE 同步里加 `lockVel`（目标锁定点世界速度，m/s）：由服务器对锁定点**连续两 tick 世界坐标差分**求得，低通 0.5。客户端不再读 VS 客户端速度。
- `drawLead` 改调 `RcwsBallistics.lead(...)`；`NONE` 时圆不画，在目标框旁画 `无解`（`TOO_FAST`）或 `超射程`；有解时圆旁写飞行时间 `0.8s`。
- 机枪站：锁定能力属 R2；本卡只保证 `drawLead` 不再写死 `heavy`，按"站当前有锁定"画，并用 `Spec MG`。

**明确不做**：延迟补偿回滚（CS2 的 lag compensation）、弹道下坠调参、炮弹继承载具速度、伤害统一、弹药运行时并入（BACKLOG）。

## 4 验收（不许删改）
`tools/ai/test_rcws_ballistics.py`（新）编译真实 `RcwsBallistics`，**交付时演示：把 `lead` 改回"无解返回目标点"后第 2 条失败**：
1. 移动目标（横穿 120 m/s、距离 150 m、高度差 40 m，射程内）：按 `lead.aimPoint` 方向开火，用 `step` 逐 tick 推进，与目标最近距离 < 0.5 格。另跑一例 `gravity = 2.0`（小值，测迭代分支）同样 < 0.5 格。
2. 目标在 50 m 处以 450 m/s 背离（快于机炮）→ `NONE(TOO_FAST)`；静止目标在 250 m（机炮射程 200 外）→ `NONE(OUT_OF_RANGE)`；机炮弹飞满 200 格后服务给出 `EXPIRE`，累计距离 = 200 ± 0.01。
3. `sweptHit`：目标 8 格/tick 横穿、弹 20 格/tick 正交，"当前姿态"测法漏判而扫掠测法命中（两种都跑，断言前者 -1、后者 ≥0）。
4. 服务单元（可用桩 level key）：A 维 512 发满 → 第 513 发被拒、已有 512 发都在；卸载 A 维后 B 维的弹不受影响；一拍有 400 发时只推进 256 发、其余下一拍推进且一发不少；一站 50 发在飞时本拍实体查询只调用 1 次（桩计数）；`p1` 落在未加载区块 → `EXPIRE` 且桩记录「没有请求加载」。
5. `RcwsNetwork` 协议字符串为 `"2"`；Shot/Impact 包编解码往返。
- 编译：Grok 4.6 本机 `compileJava --offline` 输出贴第 5 段。
- 游戏内（交实测）：①锁一架飞过的 VS 飞机，套圆开火能命中；②目标过快时显示 `无解`；③三站齐射 30 秒，没有弹凭空消失（服务器日志无"饱和"以外的丢弃），MSPT p95 不高于未开火基线 + 1 ms；④曳光在客户端顺滑，服务器不再刷尾烟粒子包。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译输出（Grok 4.6 贴）
- [ ] 验收 1–5 通过数；第 2 条反例失败输出
- [ ] 伤害数值 diff 为空（AP、软块、近炸、机枪伤害）
- [ ] 协议已升 "2"；存档键 / 注册 ID 未改
- [ ] 无吞异常；无 FIFO 删弹
- [ ] 与整合线冲突文件

## 6 结果（执行者填）

## 7 风险与未知
- VS 客户端船速是否有效未知——本卡改由服务器差分，绕开它；若服务器差分抖动大，低通系数在审查时可调，不许改成读客户端。
- 射程保持 200/80 格，一般不出加载区；出了按第 3 段 B 的未加载规则 `EXPIRE`。
- 与 R2（世界系瞄准）同改 `RcwsStationScreen`/站 BE 同步。R2 还没有卡：**若本卡先于 R2 合入，`lockVel` 字段由本卡加在站 BE 同步里；R2 合并时复用这个字段，由 R2 让步**。不在本卡里做 R2 的其他事（瞄准同步、锁定捕获）。

## 8 审查结论（终审填）

**审卡 2026-10-15 Fable 5.1：修后开工**（[记录](../reviews/2026-10-15-cards-r0-r3-n0-n1-k1-k3-fable.md)）。架构正确。高：`lifeTicks` 把射程从 200/80 格悄悄改成 1200 格，第 3 段按射程反推寿命写死，射程改动须用户决定；中：每拍成本无上限（512 发×射线+实体扫），加每站宽相与每拍处理上限、MSPT 数字；中：未加载区块即 EXPIRE 写成规则；中：R2 未写卡，`lockVel` 的归属写明。改完我看第 3 段。

**返修复审 2026-10-15 Fable 5.1：通过，可开工**。射程/每拍上限/宽相/未加载/R2 归属全部落实。一词修订：A 段 `lead` 的"射程 = speed·lifeTicks/20"改为 `spec.rangeBlocks`（机枪 3 拍×30=90，服务却在 80 截断）。代码终审 Fable。

**代码终审 2026-10-15 Fable 5.1：修后合**（[审查记录](../reviews/2026-10-15-r3-code-review-fable.md)）。本地复跑 937 项通过、演示有效、协议 2、每拍 256、宽相一站一次、未加载只读、射程截断都对。两处必须改：① 包围盒扫掠被当成命中本身并覆盖精确命中点——船体外的空气也会"命中"并给船记伤，真命中时反而不碎方块；改成只做门，命中以位移后再跑一次精确射线为准，验收 3 补"包围盒内船体外不命中"。② 曳光用了全局 `Tesselator`，违反"世界渲染自有 buffer"的入口约束。中：客户端曳光表不随退出世界清空。第 6 段未填，补齐后复审。合并前置：UI-002 去向、`RcwsNetwork` 与 EW-01 的冲突保留 `"2"` + getter。执行者为 Grok 非卡头 Opus，由用户定。

**执行者偏离 2026-10-15：用户接受**。实际执行 Grok 4.7 / xhigh 代替卡头 Opus 5.5；代码可审、测试真实，用户答「可以接受」。偏离已记卡头与[积分表](../scoreboard.md)；结算分记给 Grok 4.7。此为个案接受，不改「卡头写死执行者」规则：下次换人要先在卡上登记再开工。

**复核 2026-10-15 Fable 5.1：通过，可合**（`r3-rcws-rounds@25295df`，[记录](../reviews/2026-10-15-r3-code-review-fable.md)）。三处逐行核：① `RcwsRoundService.sweptOne`（`:244-265`）扫掠只做门，过门后用船的每拍位移 `u` 把线段起点移到 `p0+u`、再 `WorldShipRayClip.clipShip` 对当前姿态做体素精确判定，未命中返回 null，弹继续飞；"精确命中被扫掠覆盖"的分支已删（`:184-187`）。② 曳光改用既有 `ImmediateMeshGuard`（自有 `BufferBuilder`，重入保护，异常丢弃），不再碰全局 `Tesselator`。③ `LevelEvent.Unload`（客户端）与 `ClientPlayerNetworkEvent.LoggingOut` 清 `LIVE`。本地复跑 938 项通过、演示有效。新增纯函数检查只证明"小盒不命中"，**"包围盒内船体外不命中"只能在游戏里证**：第 6 段/实测加一项"贴着船头外侧 1 格打一串，日志无 impact、船无记伤"。**合并说明**：`RcwsNetwork.java` 与整合线 EW-01 冲突，解法为 `private static final String PROTOCOL = "2"; public static String protocol() { return PROTOCOL; }`，保留 R3 新增的两条 `registerMessage`（EW-01 的 `RadarAddonMod.java:284` 调 `protocol()`，测试 `test_rcws_ballistics.py:271` 查 `PROTOCOL = "2"` 字面量，两边都满足）。合并后把 `test_rcws_ballistics.py` 在整合线上再跑一次贴数。
