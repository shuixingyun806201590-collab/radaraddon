# 02 脑子怎么转

## 1 飞机：每拍发生什么（`ai/FighterAirPilot`）
1. 脑方块 tick：`DsConsoleOps.push` 把策略推给驾驶员 → `DsAirPilotClaim.tryOnce` → `pilot.tick`（`block/entity/BvrAirBrainBlockEntity.java:144-176`）。幽灵路线从 TAOV `TaovAIBase.tickServer` 的 Mixin 进来（`mixin/taov/MixinTaovAiBaseBvr.java`）。
2. `refreshGraph`（`:884-1073`）：取程序 `DsHooks.programOf(myId)`，没有就纯 ENGAGE；按程序节点判角色（AGM/BVR/FOX2/直升机/轰炸，见第 3 章 §1.4）；读 CFG 旋钮（速度、偏航率、武器种类、锁定锥）；`prog.tick(view)` 得到意图；每 40 拍 `DsTaovTuneApply.apply` 把 CFG 表写进 TAOV 网络。
3. 选目标：`pick`（`:3156-3185`）遍历所有船，1500 格内偏小目标；C9 预约 `claim` 的返回值**被忽略**，飞机照样采用目标（`:540`）；只在重选时看预约。
4. 空战七阶段（接敌/锁定/高低悠悠/偏置/评估/切向/脱离）与轰炸航线在同一个类里；V2 脑只在 `tickComposed`（`:2921-2934`）多走一遍模块/旧图，提案交同一个执行器 `applyComposed`（`:3014-3080`）。
5. 执行器真相：持有 `LOCOMOTION` 的提案 → `steerComposed`（纯追踪，`:3082-3097`）；`GRAPH_TURN/CLIMB/DIVE/DEFEND/RTB` 一律"接受"但不改航迹（`:3069-3071`）；武器按种类调射击门；`PGM/TORPEDO/ARM` → unsupported（`:3079`）。
6. 战术层：`TacticalWing.assess` 给 CONTINUE/DISENGAGE/REGROUP/RETARGET（伤损 ≥0.55 或弹尽脱离；无友且伤损 ≥0.25 重整，`ai/TacticalUtility.java:50-56`）；脱离=释放预约 + 切向，**没有真正飞向友机的重整**（`:468-470, 524-528`）。
7. 预算：`TacticalBudget` 一个世界每拍超 0.5 ms 就降到每 4 拍评估（`ai/TacticalBudget.java:5, 30`）。

## 2 船：每 10 拍发生什么（`deadlystrike/DsShipBrain`）
- 轮转最多 32 艘（`:29, 37-40, 55`）；TAOV AI 船或有策略覆盖的船才处理。
- 续雷达租约、唤醒闲置雷达（`:65-66`）。
- 跳过：V2 绑定、有空战脑/幽灵驾驶员、`xgetl`、没有武器槽（`:67-77`）；冷却中（`:78-81`）。
- 目标 `pickBvrShip(min,max)`（`:84`）→ `program.tick`（默认"有目标就打"）→ `stillLegalBvr` → `noseOn`（策略开时 dot>0.15）→ `lockHeld`（目标连续 `lockTicks` 拍）（`:88-104`、`DsFireGate.java:48-62`）。
- 开火：最多 `salvo` 个允许的槽；对空只用 AAM/SAM/军火核心（`:105-121`）；冷却 `max(4, cooldownTicks)`。
- 射击门内所有生成的弹都盖上 `ai_controlled/ai_target_ship/target_ship`（`DsLaunchContext`）。

**策略预设**（`DsEngagePolicy.java:27-57`，其余字段默认：`minRange 80`、`allowRack/Ordinance/Aam/Sam/Agm/noseOn` 全真）：
| 难度 | 锁定拍 | 冷却拍 | 齐射 | 最大射程 |
|---|---|---|---|---|
| 1 | 80 | 80 | 1 | 700 |
| 2 | 40 | 40 | 1 | 1600 |
| 3 | 20 | 20 | 2 | 2400 |
| 4 | 10 | 12 | 3 | 4000 |
| 5 | 4 | 8 | 4 | 8000 |
没有 `pol` 的脑方块读出 `diff=0` 被夹成 **1**（`:79-80`）——随 jar 的 10 份蓝图都是这样。

## 3 V2 脑资产与积木（现状）
- 资产文本 `schema=2`（格式见第 3 章 §3）；内置模块行为写死在 `v2/DsBrainRuntime.java:196-297`（轰炸 40/80、机炮 50/60 追 80 拍冷却 8、干扰 70 只在来袭时）。
- 积木 `B1`：`v2/blocks/`，48 块、三值逻辑、预算 256/2048 步；**无游戏调用**。接入卡 [ds-blocks](../../tasks/archive/2026-10-14-ds-blocks-grok.md) P2/P3 未做；PL-006 J0 做它。
- 脑资产怎么进游戏：脑方块 NBT `dsBrainV2`，由 `DsBrainV2Attach.ensure` 解码 → 编译 → 绑定（`deadlystrike/DsBrainV2Attach.java:20-42`）；有 `dsBrainV2` 时 V1 编辑被忽略（`BvrAirBrainBlockEntity.java:95-96, 127`）。编辑走 `DsAssetCommandPacket`（OPEN/NEW/ADD/APPLY/PREVIEW…，`:80-198`），**没有口子接受积木文本**。

## 4 多机：今天共享什么
| 机制 | 共享内容 | 位置 |
|---|---|---|
| 目标预约 | 每队每目标追击数上限（小 2 / 大 4，跨度 ≥48 算大），200 拍到期 | `ai/TargetReservations.java:13-37` |
| 同队接触表 | 每队每拍一份敌船表（只竞技场路径用） | `ai/TeamContactTable.java`、`AiMissileTargeting.java:240-259` |
| 拦截机焦点 | 所有拦截机共用"接近率最快的玩家船" | `strike/StrikeInterceptOps.java:58-121` |
| 轰炸编队 | 四机固定菱形，同航向同高度，无站位修正 | `strike/BomberRaidOps.java:65-152` |
| 队伍 | 竞技场一侧 / IFF 码 / 自己 | `ai/TacticalWing.java:26-42` |
没有：队友位置、队友目标、被咬判据、开火窗口、角色。

## 5 读日志（设计迭代靠它）
| 来源 | 内容 | 开关 |
|---|---|---|
| `[ai-rwr] {kind}/sector= localized=` | AI 的 RWR 采样 | `/radar_diag airwr on`（权限 2） |
| `[radar-evade] ship=…` | AI 船关机/复开，每 40 拍最多一行 | 常开 |
| `[AamSeeker] LOST skip-guide` | 半主动弹失去照射 | 常开 |
| `[bench] …` | 基准轮次、生成、中止原因 | 常开 |
| `[ArenaAI] …` | 竞技场生成/传送失败 | 常开 |
| `[radaraddon] bundled AI schematics added= skipExisting=` | 蓝图注入 | 开服 |
| `[weapon-destruction] … inc= snap=` | 命中与破坏（FX-01/02） | 常开 |
**飞行脑不打日志**；`DsBrainRuntime.trace` 只在内存（V2 预演 PREVIEW 能看）。要看决策，用基准 CSV 的 `shotsAgmGate/shotsLittleBombGate/firstHitTick` 和自己加的临时 trace（交付前删）。没有 `/radar_diag ai`。
