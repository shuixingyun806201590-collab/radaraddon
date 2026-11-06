# CBU-AT 集束子弹对 AI 坦克破甲加成

> 用户 11-06："然后新增一个机型 jh17的CBU集束炸弹型号 然后这个炸弹对ai坦克（这个是我们mod另外一个部分）有伤害加成"

- 状态：待审
- 来源：用户直接需求（RADIO 续）。机型本身已由 [GA-8](2026-11-05-ga8-jh17-cbu.md) 做完并合入整合线（电台第 5 种"JH-17 集束轰炸"，投 KG 500kg 集束罐），本卡只做伤害加成
- 问答拍板（11-06）：**所有集束弹**都有加成（玩家挂架、AI、250/500/1000 各档、面包集束、弹头集束）；**直接命中每颗约一半血条，两颗毁一辆**
- 执行：Claude（本会话）；审查：按 AGENTS-ROSTER 由集成会话指派
- 准入：推送 GitHub；容器内无 gradle（编译/实机待验）
- 基线：`integrate-20261014@f1715861f`｜分支：`feat/cbu-anti-tank`
- 部署：本卡不部署
- 相关：GA-8 卡"不许碰集束弹本身"指那张卡的范围；本卡按用户新要求只改子弹打 AI 船的扣血比例，不改开罐、散布、子弹飞行、拆块
- 不许碰：Registry、NBT、SavedData、协议；GroundPilots 的 tick 路径（`test_ground_ai` 钉死不许 lambda）
- 同分支后续：[GA-8b](2026-11-06-ga8b-cbu-release-lag.md)（用户 11-06 "投不下去"：服务器卡顿时通场投放窗口被跳过）

## 1 玩家可见结果
- 任何集束弹的子弹炸在本模组地面 AI 车（GV 的 T-72 坦克、履带 / 轮式步战车）**车体上或离车体 4 米内**：每颗扣 52.5% 血条，**两颗毁一辆**。
- 更远的近失（4~40 米）照旧每颗 8%（约 13 颗毁一辆）；打 TAOV 别的 AI 船（飞机、舰船、TAOV 自带载具）完全不变；开罐那一下（空中）不变。
- jh17-cbu 一轮 8 罐 × 16 子弹，GA-8 机动台每轮约 13~16 颗落在目标上：压到 AI 坦克就是必毁。

## 2 已证事实（改前）
- AI 坦克是 TAOV AI 船（`GroundTaovSpawn` 走 TAOV API 生成），血条 = `AiCombatMass` 等效质量账；GV 建车时把血条定为满血质量 × 0.25（`GroundTankBuild.finish`、`GroundTacCrew.MASS_DEADLINE`）。
- 每颗子弹：`ClusterSubOps.detonate` → `AiCombatMass.onBurst(sl, x, y, z, 4, null)`，`resolveAiShip` 认爆心 40 m（`HIT_NEAR_M`）内最近的 TAOV AI 船，扣 `fractionForPower(4)` = 8%；子弹没有来源实体，`sourceKey(null)` 是随机数，每颗独立计（不去重）。
- 所有集束都进同一个子弹队列：面包集束罐 / KG 集束罐（`KgClusterBombtansheEntity extends ClusterbombtansheEntity`）/ 弹头集束（`OrdinanceWarhead`）→ `ClusterSubOps.openCanister / tickAirburst` → 子弹 `detonate`（`ClusterSubPop` 也走这里）。
- TAOV 沉没判据 `belowDeadline` 是**严格小于**；账上最多记到血条 105%（`SPAN_CAP`）就是为了越过沉没线。正 50% 两颗 = 100% 正好在线上，死不死看碎块。
- 认"我们的地面 AI 车"：车里的 GV 核心方块每 tick 调 `GroundPilots.coreTick` 建 / 续驾驶员（闲着也在，600 tick 没跑就丢），`GroundPilots.pilot(船号) != null` 即是。

## 3 设计（已实现）
- `munitions/AiCombatMass`：
  - 新常量 `BOMBLET_DIRECT_M = 4`、`BOMBLET_DIRECT_FRACTION = 0.525`（两颗 = 105% = SPAN_CAP）。
  - 纯规则 `bombletFraction(地面车, 离车体距离, 原比例)`。
  - `onBomblet(world, x, y, z, power)`：与 `onBurst` 同一套认船、扣血、事件、击杀归属；地面 AI 车且离车体包围盒 ≤ 4 m 时按破甲比例扣。
  - `groundAi(LongPredicate)` 注册口：munitions 不依赖地面包（约十个离线测试直接编译 / 抽取本类）。
- `munitions/ClusterSubOps.detonate`：子弹改调 `onBomblet`；开罐仍是 `onBurst`。
- 新 `ai/ground/GroundArmorProbe`（顶层类，`LongPredicate` + FORGE 订阅）：`test` = 有 GV 驾驶员；`ServerStartingEvent` 时注册进 `AiCombatMass`。GroundPilots 不改。
- 明确不做：子弹拆块威力、散布 / 数量、开罐高度；对玩家载具与 TAOV 自带 AI 的伤害；控制区波次。

## 4 验收
- `tools/ai/test_cbu_anti_armor.py`：编译真实 `AiCombatMass`、`AiCombatDebit`、`ShipDamageFraction`、`GroundArmorProbe`（VS / TAOV 管理器 / GroundPilots / Forge 替身）共 13 项：
  - 没注册时照旧 8%；探针 = 有 GV 驾驶员；
  - 子弹在车体上与离车体 3 m 都扣 52.5%；离车体 4.5 m 与 10 m 照旧 8%；50 m 不扣；
  - 非地面 AI 船照旧 8%；
  - 一颗未毁、两颗越过严格沉没线；只靠近失仍要 13 颗；
  - NaN 忽略；注销后回 8%。
  - 另有源码契约：所有集束种类 → 子弹 → `onBomblet`，开罐不变，探针开服注册，GroundPilots 未动，munitions 不引地面包。
  - 6 个变异体全部失败：无加成、任何距离都加、所有 AI 船都加、正 50%、探针没注册、探针不看驾驶员。
- `test_cluster_sub_ops` 加"每颗子弹触地都走 onBomblet、不走 onBurst"（71 项）。
- 回归：引用 `AiCombatMass` / `ClusterSubOps` / 地面 AI / 队友机的脚本与整合线基线比零新增失败（结果见第 6 段）。
- 游戏内检查项：
  - ① `/radar_support summon 4` 叫 jh17-cbu 打一辆 GV T-72（或地图标记呼叫）→ 子弹落到车上就毁，日志 `ai-combat-mass ship=<车> fraction=0.525`；
  - ② 4~40 m 外的子弹日志仍是 `fraction=0.080`；
  - ③ 玩家 KG 挂架投 500kg 集束到 AI 坦克上同样两颗毁；
  - ④ 集束打 TAOV 飞机 / 舰船伤害不变。

## 5 自检
- [x] 已推送（见交付消息的提交号）
- [ ] 编译通过：容器无 gradle；改动的三个文件已在离线台架用 javac 编译通过（替身 API）—— gradle / 实机待验
- [x] 相关测试全跑（见第 6 段）

## 6 结果
- `test_cbu_anti_armor` 13/13 + 6/6 变异体；`test_cluster_sub_ops` 71 项（含旧码反例）。
- 回归 26 个脚本（`test_ai_aircraft_hp`、`test_ai_radar_evade`、`test_ai_ship_damage`、`test_bal2_small_ad`、`test_campaign_*` 6 个、`test_ciws_tracers`、`test_ciws_vs_damage`、`test_cluster_sub_ops`、`test_ecs2_boundary`、`test_ga_cbu`、`test_ga_planner`、`test_ground_blueprint`、`test_kg_bombs`、`test_napalm_fx`、`test_naval_gun_fixes`、`test_ship_damage`、`test_ground_ai`、`test_ground_chain`、`test_r6_wingman`、`test_r6_sim`、`test_radio_r1`）：23 过；3 个不过（`test_campaign_aa_damage` 编译 `WeaponDestructionService` 缺符号、`test_campaign_air_defence` IndexError、`test_campaign_pool_guard` "kill settled inside TAOV's discard"）在未改的整合线基线 worktree 上输出逐行相同（只差路径）——零新增失败。
- 实机待验（第 4 段 ①~④）。

## 7 风险与未知
- "4 m 内" 按 VS 船的世界包围盒算：车斜着时包围盒比车体大，贴着车角的子弹也算直接命中。
- 子弹落点随机：一轮压不中（离车 > 4 m）时仍只是近失 8%。
- 判"地面 AI 车"靠 GV 驾驶员表：车所在区块刚加载、核心还没 tick 的一两拍内不加成。
