# PL004-W2 鱼雷空投：投放包线、入水、自导启动、船体命中世界坐标（预备件）

> 给执行者：复用现有鱼雷实体和鱼雷管，不新增挂架 kind、不新增实体。包线数字由 GPT 6 Astra 验收，第 3 段给的是**结构**和默认值的来源，不是最终数值。
> 零返工一次通过 +10；TK-001 不变量违反算阻断；**现有舰船鱼雷行为被改变算阻断**。

- 状态：**已合整合线** `integrate-20261014@b46abb8`（2026-10-16；用户"你直接做完、不测试了"，由 Opus 执行并审查，`pl004-w2-torpedo-airdrop@52dc23c`）；包线/入水门限为占位，待 Astra 定数；compileJava 与游戏验收 3（实机部分）、4 运行未验
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W2
- 执行：Grok 4.7 / xhigh（本机，要进游戏投一次）；允许替代：无（用户 2026-10-16：无 Sonnet）
- 准入：本机 `compileJava --offline`；能在单人世界放一艘带鱼雷管的水面船和一架带鱼雷管的飞机
- 审查：卡由 Fable 写、Opus 改；审卡复审 Claude Fable 5.1；代码审查 Claude Opus 5.5 / 高；专责验收：GPT 6 Astra（投放包线与入水规则的数值）
- 基线：`integrate-20261014` 开工时的头（写进第 6 段；本卡事实按 `2702135` 核过，`torpedo/`、`BreadMissileVsSafety`、`destruction/` 与 `b1008b4` 相同）｜分支名：`pl004-w2-torpedo-airdrop`
- 部署：不部署（合整合线后随下一次 EW-02 式部署）
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（交给爆炸的任何位置先经 `BlastWorldPoint.worldOrNull` 换世界坐标，换不了就放弃）
- 不许碰：鱼雷实体类（面包移植，含 `onHitBlock`）、鱼雷管方块的存档键与弹仓逻辑、`TorpedoFlight.steer` 的水下转向参数、声学索引本身、鱼雷威力常量、通用的 `BreadMissileVsSafety.isArmed`（20 个文件共用）

## 1 目标与玩家可见结果
飞机（玩家或 AI）机体上装鱼雷管，在空中触发投放：鱼雷脱离后按抛体下落，入水时按入水速度和角度判定"正常入水 / 跳弹 / 损毁"，正常入水后水平直航一段再开自导，命中船体在世界坐标上判定并引爆。投放过高、过快、角度过陡、前方无水会失败，聊天栏和日志各一行原因。**水面舰和岸上的鱼雷管一切照旧。**

## 2 已证事实（`2702135`）
- 投放入口 `torpedo/TorpedoOps.spawnFromTube`（`:240-260`）：`RackVsLaunch.resolve` 取船上管口的世界位姿（管前 2.1 格、低 0.45 格，`:241`，船坞坐标安全）→ `sinkToWater(spawn.pos())`（`:243`）→ `shoot(dir, 0.9F)`（`:250`）→ `finishSpawn`。`finishSpawn`（`:262-280`）：标制导、拷 GPS、`RackVsLaunch.stampShipVelocityBeforeSpawn`（**已经把载机的点速度和沿管口的推力加给鱼雷**，并前移 0.55 格，`BreadMissileVsSafety.java:465-490`）、制导弹 `SonarHoming.stamp` 与 `rejectOwnShipTarget`、发布声学索引。全程不 `setOwner`，也不写 `radaraddon_host_ship`。
- **`sinkToWater`（`:330-339`）从管口向下每步 0.7 格、最多 18 步找水，即最深 12.6 格**；找不到返回最低点。所以现在甲板比水面高 3–12.6 格的舰船鱼雷管都能正常落水发射。航母鱼雷机的投放高度约在目标上方 10 格（`CarrierConfig.java:304`），光看高度分不出"高甲板的水面舰"和"低飞的飞机"。
- 触发口有两个：红石 `onRedstone`（`:184-199`）；以及**制导管方块的 ticker**，有信号就每拍调 `fireGuidedTube`（`HighexplosiveguidedtorpedoblockBlock.java:174-180`）。无制导管一次性，发射后方块被删（`TorpedoOps.java:150`）。手持投放要求人在水里（`:159-162`）。
- 飞行 `TorpedoFlight.tick`（`:34-64`）：年龄用 NBT `"time"` 计（`:39-40`）；不在水里 → 开重力、不转向；在水里 → 关重力、`steer`（`:66-104`）：直航弹只保持水平航向（`:87`）；制导弹每 5 拍 `SonarHoming.maintainAim`（`:71-74`），但 `stamp` 已写好 `target_X/Y/Z`，`steer` 还会经 `readAim` 往目标转；没目标时 `want=heading`，带俯仰。进 HIT_PAD 引爆要求已解保险（`:80`）。姿态写法 `setXRot(-xRot)`（`:100-103`），与原版箭/渲染器的俯仰符号相反。每 2 拍且已解保险时 `clipShips`（`:55`）；寿命 `LIFE_TICKS=1200`（常量在 `TorpedoOps.java:66`，在 `TorpedoFlight.java:58` 和 `time` 比）。声学索引每拍 `publish`（`:54`），不分是否在水里。
- 命中：`clipShips`（`:125-150`）用 `VsShipCache.queryAround`（半径 36，从船心算，`:131`）+ `VS2ReflectionHelper.getShipAABB`（世界 AABB）做 `fat.clip`，命中点世界坐标（`:144`）；跳过本船（`:133`）与 IFF 友军（`:134`）。
- 引爆 `TorpedoOps.detonate`（`:201-238`）有 5 个调用方：`clipShips`、寿命到期、HIT_PAD 三条传世界坐标；**实体 `onHitBlock` 传 `blockHitResult.getBlockPos()`**（`HighexplosiveguidedtorpedotansheEntity.java:100`，直航弹实体同一行，经 `TorpedoexplodeProcedure:9`），打在船上时那是**船坞坐标**。`WeaponDestruction.beginTerminal` 只在内部换算做判断（`WeaponDestruction.java:78-91`），`detonate` 后面的特效、`nearestShipId`、伤害、水花、`sphereBlast` 里的 `AiCombatMass.onBurst` 都用原坐标——这是现存的 TK-001 违例。
- 保险门：`detonate` 里是 `!isArmed && tickCount < 25`（`:211`），**过了 25 拍没解保险也放行**；`isArmed`（`BreadMissileVsSafety.java:803-825`）按 `tickCount` 计，`ARMING_TICKS=25`（`:52`），可被 NBT `radaraddon_arm_ticks` 覆盖（`:53`）。
- 鱼雷命中会走 `sphereBlast → … → WeaponDestructionService → ShipDamageEvents.blocks`，但鱼雷没有 owner 和 `host_ship`，攻击方为空——EW-06 保险把它判"来源不明"（本卡不改，已记积压）。
- 船判据：没有通用的"这艘船是飞机"标记；`TaovAiBridge.looksLikeAircraft`、`TaovAllyIff.isAircraft` 都只对 AI 船。
- 测试样板 `tools/ai/test_eo_station.py`：给 MC/mod 类写源码桩、编译真实类。`TorpedoFlight` 约需 20 个桩（mod 7 个：`BreadMissileVsSafety`、`IffRegistry`、`SonarHoming`、`VS2ReflectionHelper`、`VsShipCache`、`TorpedoOps`、`TorpedoAcousticIndex`；MC 约 12 个；`test_eo_weapons.py`、`munition_farflight_stubs.py` 里有可补的现成桩）。没有任何鱼雷测试。

## 3 设计（定死）
**A. 判"空中"与分流（新顶层纯函数类 `torpedo/TorpedoAirborne`）**
- 判据只看**载机船体**，不看管口高度：管口所在的 VS 船（`VS2ReflectionHelper.getShipManagingPos`）存在，且它的世界 AABB 底面比正下方水面（从 AABB 底面向下最多找 64 格）**高 ≥ 2 格** → 空中；船体接触或浸入水面 → 不是空中。**不在船上的管（岸基、地面）一律不是空中**。正下方 64 格内找不到水 → 空中但"前方无水"，交给包线拒发。
- 纯函数部分 `isAirborne(hullBottomY, waterY 或 NaN)` 可单测；世界查询留在 `TorpedoOps`。
- **分流点在 `spawnFromTube` 内部**（`onRedstone` 和制导管 ticker 都经 `fireGuidedTube/fireDumbTube` 走到这里），所以两个触发口一起生效；不是空中时，现有代码一行不变地走 `sinkToWater`。扣弹与 `FIRE_INTERVAL` 沿用现有路径；包线拒发时**不扣弹**、写 `NBT_LAST_FIRE` 防止 ticker 每拍重试，聊天提示发给 32 格内的玩家（同一管 2 秒一次）。

**B. 空投生成（`TorpedoOps` 新增私有 `airDrop(...)`，由 A 分流进入）**：取 `RackVsLaunch.resolve` 的管口位姿；**不**调 `sinkToWater`；初速只给"沿管口方向的小分离速度"（默认 0.15 格/拍），**载机速度不手加**——交给 `finishSpawn` 里已有的 `stampShipVelocityBeforeSpawn`（给 `finishSpawn` 加一个参数，空投时走它 `barrelBoost=false` 的那个重载，不再叠管口推力）。额外写 NBT：`radar_torp_air=true`、`radar_torp_dropY`、`radar_torp_dropV`。包线用的速度就是这个最终初速。

**C. 投放包线（新顶层类 `torpedo/TorpedoDropEnvelope` + 顶层枚举 `DropVerdict`，纯函数）**：输入 高度 AGL、速率、俯仰角、前方水面距离；输出 `OK / TOO_HIGH / TOO_FAST / TOO_STEEP / NO_WATER_AHEAD`。默认门限（占位，GPT 6 Astra 验收时改定）：高度 ≤ 60、速率 ≤ 1.8 格/拍、俯仰 |θ| ≤ 15°、前方 40 格内有水。门限常量集中在一处。AI 侧（W8）在提案前也调它（W1 的 `envelopeOk`）。

**D. 干段与入水（`TorpedoFlight`，只在 `radar_torp_air` 时生效）**：
- 干段：保持重力；**不写姿态**（交给原版箭按速度对姿态；不复用 `steer` 的 `setXRot(-xRot)`）；**不调 `TorpedoAcousticIndex.publish`**（空中不上声纳）；`clipShips` 干段不调用（它本来就要求已解保险，干段永不解保险，见 E）。每个干段拍把速度写进 NBT `radar_torp_dryV`。
- 入水判定（**干→湿边沿**：上一拍 `radar_torp_wasWet=false`、本拍 `wet==true`；每拍把 `wet` 写回 `radar_torp_wasWet`）：用**上一拍的干段速度**（`radar_torp_dryV`，避免读到已乘水阻的速度）判入水速度与角度：超"损毁速度"→ `BROKEN`（discard，日志一行）；超"跳弹角"→ `SKIP`（反弹一次，竖直速度取反减半，**继续干段逻辑直到下一次干→湿边沿**，期间即使 `wet==true` 也保持重力、不转向；`radar_torp_skips` 计数，第 `MAX_SKIPS`（默认 3）次之后再跳弹按 `BROKEN`）；否则写 `radar_torp_wetTick = time`，转水下。阈值与 C 段同一处常量。（Fable 复审改字 10-16：原文"第一次 wet 的那一拍"在 SKIP 后无法再触发第二次判定）
- 直航段：入水后 `ARM_RUN_TICKS`（默认 40）内**按直航弹分支走**：航向拉平到水平、**跳过 `readAim` 与 `maintainAim`、跳过 HIT_PAD**；之后才按原逻辑自导。
- 寿命：`LIFE_TICKS` 从入水拍起算；干段单独上限 200 拍（超了 discard，日志一行）。

**E. 保险与引爆（鱼雷专用门，不动 `isArmed`）**
- 空投雷的"已解保险"= `radar_torp_wetTick` 存在且 `time - wetTick ≥ ARMING_TICKS`。这个门加在三处：`detonate` 开头、`clipShips` 之前、HIT_PAD 之前。
- **干段撞到方块（走实体 `onHitBlock → TorpedoexplodeProcedure → detonate`）按哑弹处理**：`radar_torp_air` 且没有 `wetTick` → 不起爆、discard、日志 `[torpedo-air] … -> dud on deck`。
- **`detonate` 开头统一换世界坐标**（对所有鱼雷生效，修现存 TK-001 违例）：`center = BlastWorldPoint.worldOrNull(level, new Vec3(x,y,z))`；为 null → discard、日志一行、不起爆；之后的特效、伤害、`nearestShipId`、`sphereBlast` 全用换算后的点。

**F. 日志**：投放拒发、入水损毁、跳弹、哑弹、换算失败各一行 `[torpedo-air] … -> <原因>`，照 TK-001 的 trace 风格；同一管 / 同一枚 2 秒内只记一次。

**明确不做**：AI 投放决策（W8）；新挂架 kind；玩家 HUD 的投放提示（只用聊天栏一行）；鱼雷性能平衡；鱼雷的 owner / host_ship（积压另立卡）。

## 4 验收（不许删改）
1. `tools/ai/test_torpedo_envelope.py`（新，编译真实 `TorpedoDropEnvelope`、`DropVerdict`、`TorpedoAirborne`）：包线五种结论各至少一例，边界值各一例（恰在门限上 OK，超一点为对应拒）；`isAirborne`：船底高于水面 2 格 → 真，1.9 格 → 假，无水 → 真（交包线），不在船上 → 假。**演示**：门限改错一处 → 对应用例失败。
2. `tools/ai/test_torpedo_airdrop.py`（新，照 `test_eo_station.py` 的桩方式编译真实 `TorpedoFlight` 与 `TorpedoOps` 的空投/引爆部分，世界/实体用桩）：
   - 干段不调 `clipShips`、不 `publish`、不写姿态；
   - 第一次 wet 时写 `wetTick`，入水判定用的是上一拍的干段速度；
   - 正常入水后 `ARM_RUN_TICKS` 内航向保持水平、不调 `readAim/maintainAim`，之后调；
   - 损毁速度入水 → discard；跳弹角入水 → 竖直速度取反减半、仍在干段；
   - `LIFE_TICKS` 从入水起算；干段 200 拍上限；
   - 干段 `detonate`（模拟 `onHitBlock`）→ 哑弹、不起爆；
   - `detonate` 收到船坞坐标 → 起爆点是换算后的世界坐标；换算返回 null → 不起爆；
   - 空投雷入水后未满 `ARMING_TICKS` 时 `detonate` 不起爆（即使 `tickCount > 25`）。
   - **演示**：去掉"干段不 clipShips/不 publish"→ 对应用例失败；把保险改回按 `tickCount` → 最后一条失败；去掉 `detonate` 的坐标换算 → 换算那条失败。
3. **舰船鱼雷不回归**：桩测试——船体底面接触水面、管口比水面高 3、8、12 格三种情况，`spawnFromTube` 都走 `sinkToWater` 分支（断言 `airDrop` 未被调用）；游戏内水面舰的制导管、无制导管各发一次，与改前一致（落水、直航/自导、命中）。
4. 游戏内（Grok 本机，贴日志与截图）：
   - 飞机上的鱼雷管在约 40 格高、合规速度红石触发 → 鱼雷落水、直航、自导、命中静止 AI 船并掉方块；`latest.log` 有 `[weapon-destruction] … -> ok`，爆心 |x|,|z| < 1e6。
   - 120 格高触发 → 不投放、不扣弹，聊天栏与日志有 `TOO_HIGH`。
   - 俯冲 40° 触发 → 入水 `BROKEN` 或 `SKIP`（按门限），日志一行。
   - 空投雷直接砸到敌舰甲板 → 日志 `dud on deck`，不爆。
5. `compileJava --offline` 输出；`python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1、2、3 通过数与演示失败输出；验收 4 日志/截图路径
- [ ] TK-001 不变量逐条对照（`detonate` 五个调用方的坐标来源，换算后各处用的是哪个点）
- [ ] `git diff --stat`：只含 `torpedo/TorpedoOps.java`、`torpedo/TorpedoFlight.java`、新纯函数类（`TorpedoAirborne`、`TorpedoDropEnvelope`、`DropVerdict`）、新测试；没有改鱼雷实体类和 `isArmed`
- [ ] 无吞异常；失败路径都有日志一行
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）
- 2026-10-16 Opus（用户授权代做，未进游戏、未部署）：基线 `6f2fb0c`（整合线到 `d1114c6` 未改 `torpedo/`），分支 `pl004-w2-torpedo-airdrop@52dc23c`，合入 `b46abb8`。改 `TorpedoOps`（+203/−4）、`TorpedoFlight`（+115/−3）；新纯函数顶层类 `TorpedoDropEnvelope`、`DropVerdict`、`TorpedoAirborne`、`TorpedoWaterEntry`；测试 `test_torpedo_envelope.py`、`test_torpedo_airdrop.py`。鱼雷实体类、`isArmed`、声学索引、威力常量、管存档键未碰；协议未改。
- 验收 1：54 条过，七个门限演示各在对应用例失败。验收 2：372 条过，七个演示（干段 publish/clipShips、入水用已乘水阻速度、去直航段、保险按 tickCount、去 `detonate` 换算、舰船管强制空投）均失败。验收 3 桩部分：船体接水、管口高水面 3/8/12 格均走 `sinkToWater`；岸基管、船底只高 1.9 格、骑在另一艘船上的管也走原路径。
- TK-001：`detonate` 在 `TorpedoOps.java:242` 先 `BlastWorldPoint.worldOrNull`，换不了丢弃并记日志；`:248-263` 全用换算后的点。五个调用方：`clipShips`（`TorpedoFlight:255-257`）、寿命到期（`:64`/`:143`）、HIT_PAD（`:86`）、实体 `onHitBlock`（船坞坐标，由 `:242` 换）、`onHitEntity`/落地（`:94/:109`）。
- 分流 `TorpedoOps.java:271`（`spawnFromTube` 内，红石与制导 ticker 两口共用）；`airborneCarrier :332`、`airDrop :406`、拒发 `refuseDrop :443`；空投只叠一次载机速度（`:310` `barrelBoost=false`，原路径 `:313` 不变）；哑弹 `:224`；鱼雷保险门 `:229`、`TorpedoFlight:85/:139`。
- 卡外取舍：载机骑在另一艘船上（炮塔子船、甲板上的飞机）走原路径；向下找水碰实心方块即停；测投放高度向下最多 320 格（否则 120 格高判成无水而非 `TOO_HIGH`）；前方水面沿水平航向最远 40 格；入水角按与竖直向下夹角，>70° 跳弹；损毁速度 2.5 格/拍；干段速度存 `radar_torp_dryVx/Vy/Vz`。
- 风险：默认俯仰门限 15° 时验收 4.3 的 40° 俯冲会先判 `TOO_STEEP`，到不了 `BROKEN`/`SKIP`，待 Astra 定数；悬停载机朝下的管判 `TOO_STEEP`；落点可达 80 格外，比前方 40 格查水远；空投 NBT 不同步客户端，跳弹几拍画面可能抖；owner/host_ship 留积压。
- 其他测试基线→合后一致（破坏、舰船伤害、舰队/弹药各套件、`workspace.py check` PASS）。

## 7 风险与未知
- 带鱼雷管的现有船模板仓库里没有，"水面舰管口离水多高"只能实测；验收 3 的三种高度就是为此设的。
- 原版 `AbstractArrow` 在空中会按速度对姿态（本机没有 MC 源码，未逐行核）；若实测干段姿态异常，只在干段做最小修正，不改实体类。
- 桩里没有原版箭的水中阻力（0.6），入水速度相关的问题以游戏内验收 4 为准。
- `detonate` 换世界坐标会改变**所有**鱼雷撞船时的特效/伤害位置（从错误的船坞坐标改成正确位置），这是修 bug；若发现别处依赖旧坐标，停下写第 6 段。
- 包线与入水阈值是占位，GPT 6 Astra 未验收前不能写"已标定"。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。阻断："管下 3 格无水就空投"会把甲板高 3–12.6 格的舰船鱼雷管误判（`sinkToWater` 向下找 12.6 格），改按船体是否接触水面判。高：甲板命中 `onHitBlock` 传船坞坐标（TK-001），`detonate` 开头换世界坐标；制导管 ticker 第二触发口；载机速度叠两遍；入水直航段仍经 `readAim` 转向；`detonate` 的保险门 25 拍后放行。中：入水速度读数、干段姿态符号、空中上声纳、鱼雷命中攻击方为空（EW-06 跨卡）。

**改卡 2026-10-15（v2，Opus 5.5，用户指示）**：按审卡全部落实——"空中"改按载机船体底面与水面判（新 `TorpedoAirborne`），岸基管不算；分流点放进 `spawnFromTube`，两个触发口一起生效，拒发不扣弹；初速只给分离速度，载机速度交给已有的 `stampShipVelocityBeforeSpawn`；干段不写姿态、不上声纳，入水用上一拍干段速度；直航段跳过 `readAim`；鱼雷专用保险门；干段撞甲板按哑弹；`detonate` 开头对所有鱼雷换世界坐标（修现存 TK-001 违例）；新增验收 3 证明舰船鱼雷不回归。owner/host_ship 留积压。请 Fable 复审第 2–4 段。

**复审 2026-10-16 Fable 5.1：通过，可开工（改字 1 处已直接改入 D 段）。** 第 2 段按 `2702135` 核过：`spawnFromTube :240-260` → `sinkToWater :330-339`（0.7×18=12.6）→ `shoot 0.9F` → `finishSpawn :262-280` 调 `RackVsLaunch.stampShipVelocityBeforeSpawn`，且该方法确有 `barrelBoost` 四参重载（`RackVsLaunch.java:80`），B 段"走 `barrelBoost=false` 的重载"可落地；`TorpedoFlight.tick :34-64` 干段只 `setNoGravity(false)`、不写姿态——D 段"干段不写姿态"就是现状，改动只在入水后；`detonate :201-215` 保险门 `!isArmed && tickCount<ARMING_TICKS` 属实；实体 `onHitBlock :98-101` 传 `getBlockPos()` 属实；`BlastWorldPoint.worldOrNull :18-31` 对不在船上的点**原样返回**，所以 E 段对所有鱼雷换坐标不会改变三条世界坐标调用方的行为，只修船坞坐标那条。改字：D 段入水判定原写"第一次 `wet==true` 的那一拍"，SKIP 反弹后鱼雷仍在水格里、再无"第一次"，会卡成永远干段或每拍重判；改为干→湿边沿（`radar_torp_wasWet`），并加 `MAX_SKIPS=3` 防无限跳弹。验收 2"跳弹角入水 → 竖直速度取反减半、仍在干段"与改后语义一致，不动验收。非阻塞：验收 2 编译"`TorpedoOps` 的空投/引爆部分"桩很重（第 2 段已估 ~20 个），允许把 `airDrop`/入水/保险判定抽成 `TorpedoFlight`/`TorpedoOps` 的包内静态纯函数来测，但不许另写替身类。

**代码审查 2026-10-16 Opus 5.5：通过，已合 `b46abb8`。** 逐行核 `airborneCarrier`：判据只看载机船体底面与正下方水面（≥2 格、64 格内无水算空中交包线），岸基管与船体接水的舰船一行不变走 `sinkToWater`，与第 3 段 A 一致；船停在陆地/干船坞时会被判空中并拒发（卡定"64 格内无水→空中，交包线拒发"），接受。`detonate` 世界坐标换算覆盖全部鱼雷，修了现存 TK-001 违例。合并后整合线扫"已删方法仍被调用"为零。数值待 Astra。
