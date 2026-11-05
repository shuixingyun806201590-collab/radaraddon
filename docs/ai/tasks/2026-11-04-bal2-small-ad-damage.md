# BAL-2 防空/空空小弹头打船伤害按弹头量级分档

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 11-04："单兵防空那个伤害有问题，打船的伤害也很大，需要调整。另外还有类似的东西的话也该了。"
- 执行：Claude（BAL-2 会话，云端；只能离线测试，不能 compileJava、不能进游戏）
- 准入：推送 GitHub ✔；compileJava ✘（无 Gradle/Forge 缓存）；进游戏 ✘
- 审查：整合会话（不是执行会话）
- 基线：`integrate-20261014@0fdaf262` ｜ 分支名：`fix/bal2-small-ad-damage`
- 部署：本卡不部署，不跑 reobfJar；合整合线后由 Grok 4.6 部署
- 相关技术卡：TK-001（爆心船坞坐标）——本卡判定目标时先 `shipAt(原坐标)`，再 `BlastWorldPoint.worldOrNull` 转世界坐标找最近船，两种入口都覆盖
- 不许碰：反舰弹 / 炸弹 / 炮弹 / 反辐射弹数值；Registry ID、NBT 键、协议；`NavalWarhead` 对飞机的 `AIR_KILL`；CBC/TAOV 自有弹 pin/discard

## 1 目标与玩家可见结果
防空/空空小弹头打船（TAOV 非飞机类型；非 TAOV 的 VS 船贴地/贴水时，地面载具也按船处理）只扣很小的血条、只炸一个小坑。打飞机（TAOV AI 飞机/直升机、离地的 VS 机体）的血条、拆块、近炸半径、实体伤害与改前完全一致（用户 11-04 经集成会话："按你的判断来，打飞机效果别变"）。

## 2 已证事实（基线 0fdaf262）
- 单兵防空 `ManpadsLauncherOps:352` 与舰载防空架 `AntiairLauncherMountFire:48` 都发 `AntiairmissiletansheEntity`；起爆 `PortableantiairmissileexplodeProcedure` → `CloseMissileexplodeProcedure`。近距格斗弹 `Closemissile1/2tanshe` 走同一过程。
- `CloseMissileexplodeProcedure`：`TaovHeBlast.strike(...,16.0F,true)`。16 = 大于 AGM-2(14)、接近垂发(22)。
  - `strike` → `AiCombatMass.onBurst(16)` → `fractionForPower(16)=0.34`：**每发扣 TAOV 船 34% 血条，3 发沉船，和重航弹(18)一样**。`resolveAiShip` 在 40 格内找 AI 船，近炸也算。
  - 同一个 power 进 `WeaponDestruction.highExplosive` → `WarheadDestructionProfile.he`：拆块半径 `1.6×16=25.6` 格；也进 `CampaignCollision.blast`（`power×12` 战役伤害）。
- 远距空空 `Farmissile1/2tanshe` → `FarMissileexplodeProcedure`：power 18（0.34、半径 28.8）。反辐射 `Armmissiletanshe` 也经此过程（不改）。
- 舰空/空空命名弹 `NavalWarhead.explode`：打飞机走 `AIR_KILL=0.95`（不改）；没找到飞机时对 AI 船 `onBurst(round.power)`：ESSM/AIM-260 6→0.20，SM-6 9→0.20，R-37M/40N6 10→0.22，PAC-3/9M96 5→0.08。
- 垂发防空 `Groundmissile3`（`AamKind.isVlsSamName`）：`VLS_SAM_POWER=8` → `onBurst` 0.20，另有 `splashNearbyShips`。
- 反导拦截 `Portableantimissilemissiletanshe`：`onBurst(1.85)` → 0.08。
- 实体伤害（不在本卡）：CloseMissile 90×遮挡、FarMissile 100×遮挡，半径 18/20。

## 3 设计（定死）
- 新顶层纯类 `munitions.AirDefenseTier`（enum，无 MC 依赖）：
  - 档：`NONE`、`MANPADS(船体当量 3, 血条 0.02)`、`SRAAM(5, 0.04)`、`MRAAM(7, 0.07)`、`HEAVY_SAM(沿用原当量, 0.12)`。
  - `ofClassName`：antiairmissile / portableantimissile→MANPADS，closemissile→SRAAM，类名以 farmissile 开头→MRAAM（Armmissile 不命中），groundmissile3→HEAVY_SAM。
  - `ofFleetId`：essm/aim260a/9m96e2/pac3_mse→MRAAM；sm6/aim54c/r37m/40n6/48n6/pac2→HEAVY_SAM；其余（反舰、反辐射）NONE。
  - `hullLike(taovAircraft, airborne)`：复用现有判断，不另造。读到 TAOV 黑板类型时按 `TaovAllyIff.isAircraftType`；否则按近防炮的 `CiwsVsTargeting.airborne`（中心高出地形 ≥6 格 = 飞机），离地即当飞机。
  - `blockPower(air,hull)=hull?min(air,hullPower):air`；`fraction(base,hull)=hull?min(base,hullFraction):base`。
- 新顶层 `munitions.AirDefenseHit`：`tierOf(entity)`（FleetRound 优先，其次类名）；`hullLike(level,ship,id)`（`TaovAllyIff.aiType`+`isAircraftType`，否则 `CiwsVsTargeting.airborne`）；`blockPower(world,src,x,y,z,air)`：爆心 `shipAt` 的船和世界坐标 12 格内所有船，**只要有一架是飞机就用原值**，全是船才降档；没船→原值。只读，不改坐标、不 discard。
- `CiwsVsTargeting.airborne(level, centre)`：把 `unknownSnapshot` 里原有的离地判断提成公开方法，表达式与 `AIR_CLEARANCE=6` 原样不变。
- 接线（共用处，一处分档）：
  - `AiCombatMass.onBurst` → `burstFraction`：防空弹打船取档上限，其余不变。覆盖 CloseMissile/FarMissile/Groundmissile3/NavalWarhead 船体分支/splashNearbyShips/反导拦截。
  - `CloseMissileexplodeProcedure` / `FarMissileexplodeProcedure` 主 `strike` 的 power 改为 `AirDefenseHit.blockPower(...,16/18)`，拆块与战役当量随之分档。
  - `TaovAllyIff.aiType`：新公开读法，没有黑板返回 null。
- 存档/网络：无新 NBT 键，协议、注册 ID 不变。
- 明确不做：实体伤害（90/100）、`beginTerminal` 的 power、`BvrBioBurst` 分支、`CampaignCollision.untracked` 的 `fractionForPower`、反舰/炸弹/炮弹/反辐射。

### 数值表（`python tools/ai/test_bal2_small_ad.py --table`）
| 弹种 | 档 | 原当量 | 对机血条（不变） | 对船血条 旧→新 | 对船拆块当量 旧→新 | 拆块半径 旧→新 |
|---|---|---|---|---|---|---|
| 单兵/舰载防空 Antiairmissile | MANPADS | 16 | 0.34 | 0.34→0.02 | 16→3 | 25.6→4.8 |
| 反导拦截 Portableantimissile | MANPADS | 1.85 | 0.08 | 0.08→0.02 | 无拆块 | — |
| 近距格斗 Closemissile1/2 | SRAAM | 16 | 0.34 | 0.34→0.04 | 16→5 | 25.6→8.0 |
| 远距空空 Farmissile1/2 | MRAAM | 18 | 0.34 | 0.34→0.07 | 18→7 | 28.8→11.2 |
| ESSM / AIM-260A | MRAAM | 6 | 0.20（机 0.95 不变） | 0.20→0.07 | 6 不变 | 9.6 |
| 9M96E2 / PAC-3 MSE | MRAAM | 5 | 0.08（机 0.95） | 0.08→0.07 | 5 不变 | 8.0 |
| SM-6 / 48N6 | HEAVY_SAM | 9 | 0.20（机 0.95） | 0.20→0.12 | 9 不变 | 14.4 |
| AIM-54C / PAC-2 | HEAVY_SAM | 8 | 0.20（机 0.95） | 0.20→0.12 | 8 不变 | 12.8 |
| R-37M / 40N6 | HEAVY_SAM | 10 | 0.22（机 0.95） | 0.22→0.12 | 10 不变 | 16.0 |
| 垂发防空 Groundmissile3 | HEAVY_SAM | 8 | 0.20 | 0.20→0.12 | 8 不变 | 12.8 |
| 对照 反辐射 Armmissile / Kh-58 | NONE | 18/15 | 0.34 | 不变 | 不变 | 28.8/24.0 |
| 对照 AGM-2 / 激光导弹 | NONE | 14/6 | 0.22/0.20 | 不变 | 不变 | 22.4/9.6 |
| 对照 重航弹 / Harpoon / Oniks / 垂发 | NONE | 18/20/24/22 | 0.34/0.40 | 不变 | 不变 | 28.8–38.4 |

理由：按弹头量级 单兵 1–3 kg < 近距空空 ~10 kg < 中距/轻型舰空 20–40 kg < 重型舰空 60–180 kg ≪ 反舰 145–500 kg。对船：单兵 50 发、近距 25 发、中距 15 发、重型舰空 9 发才打掉一条船的血条（方块被炸掉另外掉血），都低于 AGM（0.22）。

## 4 验收（不许删改）
- `python tools/ai/test_bal2_small_ad.py`：当前树 0 失败；`--rev 0fdaf262` 必须失败；`--mutants` 16/16 全抓到。
- 正例：所有弹种对飞机的血条比例与原值相同；单兵/近距弹对 AI 飞机仍 0.34（3 发）。
- 反例：单兵防空打船 0.34→0.02、拆块当量 16→3；对照组（反辐射、AGM、炸弹、反舰）完全不变。
- 对飞机钉死：每个弹种 TAOV 飞机与离地 VS 机体两种判定下的血条比例、拆块当量都与改前相同；CloseMissile/FarMissile 的实体伤害 90/100、半径 36/2 与 40/2、beginTerminal 4/8 原样不变；近炸/引信代码未动。
- 回归：ai_aircraft_hp、ciws_tracers、ciws_vs_damage、terminal_cancel_audit、own_ship_guard、ai_missile_fuze、named_aam_damage、iff_intercept、cannon_missile_contact、campaign_aa_damage、bal1_player_missile 与基线结果一致。
- 游戏内（运行待验）：
  - 单兵防空打 TAOV AI 驱逐舰：血条每发约 2%，坑约 5 格；日志 `[terminal] ad-tier MANPADS hull ship=… power 16.0->3.0`、`ai-combat-mass … fraction=0.020`。
  - 同一发射器打 TAOV AI 战斗机/直升机：仍约 3 发击落（`fraction=0.340`），无 `ad-tier` 行。
  - 近距/远距空空弹打舰船同理（0.04 / 0.07）；ESSM/SM-6 打舰 0.07/0.12，打飞机仍一发 `AIR_KILL`。
  - 反辐射弹、AGM、炸弹打船伤害与旧包一致。

## 5 自检
- [x] 已推送（见第 6 段）
- [ ] 编译通过——**编译未跑**（无 Gradle/Forge 缓存）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败
- [x] 没有吞异常；新类无静态可变状态
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 不变量：顶层类；只读已加载船；不 pin/discard；不改反舰/炸弹/炮弹

## 6 结果（执行者填）
- 改动：`munitions/AirDefenseTier.java`（新）、`munitions/AirDefenseHit.java`（新）、`munitions/AiCombatMass.java`（onBurst→burstFraction）、`bread/procedures/CloseMissileexplodeProcedure.java`、`bread/procedures/FarMissileexplodeProcedure.java`、`compat/taov/TaovAllyIff.java`（aiType）、`aps/CiwsVsTargeting.java`（airborne 提为公开方法，行为不变）、测试 `tools/ai/test_bal2_small_ad.py`。
- 离线（11-04 第二版，复用现有判断）：新测试 125/125；`--rev 0fdaf262` 0/1 失败（无 AirDefenseTier）；变异 16/16。CIWS 重构后 ciws_vs_damage、ciws_tracers(29)、iff_intercept(56) 仍 PASS；acm_a1a2(4 失败)、campaign_air_defence、acm_r3_joint_tasks(Windows 路径) 改前改后一致失败，原有。
- 回归（当前树 vs 0fdaf262 干净 worktree）：ai_aircraft_hp、ciws_vs_damage、terminal_cancel_audit、own_ship_guard、ai_missile_fuze(11)、named_aam_damage、iff_intercept(56)、cannon_missile_contact、bal1_player_missile(51) 两边都 PASS；campaign_aa_damage 两边都失败，输出只差路径（替身编译 `Entity.getType` 等 5 个错误，基线原有）。
- 经验：`工作经验/lessons/player-missile-vs-ai.md` BAL-2 段（aadmg.md 已近 3 KiB，改挂这里），索引 BAL1 行合并。
- 编译未跑；游戏未验。

## 7 风险与未知
- 判定都偏向"当飞机"（保证打飞机不变）：读不到 TAOV 类型、中心又高出地形 ≥6 格的高大舰船，按飞机吃原伤害（只是没压下来，不会变强）。
- 降落在地面上的玩家飞机（非 TAOV、中心离地 <6 格）按地面载具/船处理，拆块变小；在航母甲板上的飞机，热图不含 VS 船，通常仍算离地。
- 飞机贴着舰船飞时（12 格内有飞机），这一发对舰船也按原当量拆块；血条仍由 AiCombatMass 按实际 AI 船分档。
- 实体伤害未改：单兵防空对人员仍 90×遮挡，用户如觉得对步兵过高再开卡。
- `CampaignCollision.untracked`（TAOV 不认的战役船壳）仍按 `fractionForPower(当量)`；单兵打这种船壳为 0.08（当量已降到 3）。

## 8 审查结论（审查者填）
