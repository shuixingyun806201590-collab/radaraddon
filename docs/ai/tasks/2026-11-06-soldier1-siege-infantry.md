# SOLDIER-1 攻城步兵（PL-016 S8）：实体、寻路、开枪、接导演

- 状态：待审（**未编译**：容器无 Gradle/MC 依赖；纯规则类已 javac 编译并离线全过）
- 来源：策划卡 [PL-016](../plans/PL-016-city-siege-20261106.md) D7/S8；用户 11-06 "需要接入游戏和 AI 寻路和开枪"
- 执行：Claude（本会话 SOLDIER-1）；准入：能推 GitHub，不能 compileJava / 进游戏
- 审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 指派；接口对齐 SIEGE 会话 session_01AcTM7Q6ZtjE8ux86JwEXEM（已发消息）
- 基线：feat/siege-s2@d68fe06d（SIEGE 会话 11-06 要求改基线：CITY-31 24 城位 + S8 接口 c8c0cfa5/a030236d；合并顺序 city7(+S4a) → siege-s2 → s8）｜ 分支：feat/siege-s8-soldier（已改基线强推，旧头 02e63981 作废）
- 部署：本卡不部署；Grok 打包时编译，报错回本会话修
- 相关技术卡：已查 tech/INDEX，无步兵/实体卡；遵守 TK-004（玩家位置 CampaignIntel）、TK-014（不调 live_limit）
- 不许碰：已有 Registry ID / NBT / SavedData、`CampaignCitySiege` 与 `CampaignSiegeInfantryOrder`（SIEGE 会话所有，本卡一行未改）、SiegeDirector/SiegeTally/SiegeCapture、主通道

## 1 目标与玩家可见结果
攻城期间城里出现成班敌方士兵（步枪/机枪/精确射手/肩扛防空），沿街走向导演指定区块、在墙后/沙袋后掩护、端枪后点射；玩家步行会被打，VS 载具只掉软方块；玩家飞机会被肩扛防空打红外弹。士兵站在区块里算敌方人数（≥5 挡住拉点）。城被攻下 / 攻城结束 / `city_siege` 关 → 几秒内全部消失。

## 2 已证事实
- SIEGE 会话已在 feat/siege-s2 留好接口：`siege/SiegeInfantrySource`（available / alive / count / contact / end，level 为 Object=ServerLevel）、`CampaignCitySiege.infantry`（volatile 插入点）、`CampaignCitySiege.infantryOrders`（`CampaignSiegeInfantryOrder{town,kind=0 混编,count 4–6,sector,x,z,at}`，30 s 未取丢弃）；导演自管每城 ≤24、每班 4–6、软时限后停地面兵；`city_siege` 关时 siege tick 直接返回、不调 end；`besieged(slot)` 判断是否在攻城。城位从 0 起，区 = 城位 % 4。
- 美术：origin/art/soldier-20261106@f4eb1f54 `game_resources`；SamModels 节点单位为方块、-Z 朝前、脚底原点；`ages={tick}` 采 launch 轨（tick/20 秒）。实测片长：hold 48、walk 24、aim 72（0–24 举、24–48 抵肩、48–72 放）、reload 64 tick；枪在模型内（weapon/magazine 节点），不再画手持物品。
- 单兵防空：`ManpadsLauncherOps.tryFire` 用 `AntiairmissiletansheEntity(type, LivingEntity, level)` + `IrSeekerFlight.cue`；导引头 `IrRackSeeker.observe(..., IrSeekerSpec.MANPADS, ...)`；锁定距离 400，玩家冷却 100 tick。
- 目标规则复用 `CampaignCiws`（不打战役单位 / TAOV AI / 系统船 / 豁免玩家载具）、`CampaignGepardGun.friendlyInLine`（炮线上的战役船）。
- 伤害锚点：玩家遥控站机枪每发 4.0（`RcwsRoundService:201`）；战役近防炮对步行玩家 5/s（`CampaignCiws.PERSON_DPS`）；`RcwsGuns.chipSoft` 只拆硬度 ≤2。

## 3 设计（已实现）
### 3.1 类（全部顶层；`campaign/soldier/`）
| 类 | 侧 | 职责 |
|---|---|---|
| `SoldierKind` | 纯 | 兵种表（下表）、模型 id |
| `SoldierPose` | 纯 | 姿态常量 + 客户端片段时钟 `frame()` |
| `SoldierGun` | 纯 | 举枪→连发/间歇→弹匣→换弹 |
| `SoldierShot` | 纯 | 散布、射线-盒求交、先遇判定（视线遮挡） |
| `SoldierContact`/`SoldierTargets` | 纯 | 兵种目标选择 |
| `SoldierSense`/`SoldierBrain` | 纯 | Goal 状态机：YIELD > RELOAD > COVER/ENGAGE > 压制 > 补弹 > MOVE > HOLD |
| `SoldierGround`/`SoldierCover` | 纯 | 掩体：朝威胁一侧胸高（脚+1）有实心块 = 墙/沙袋 |
| `SoldierYield` | 纯 | 给坦克让路（4.5 格内或前方 20 格、半宽 3.5 车道） |
| `SoldierPathBudget` | 纯 | 每 tick ≤4 次寻路；按最近玩家 <48/<96/其余 重规划 20/40/100 tick、看 5/10/20 tick；>160 格休眠 |
| `SoldierSquads`/`SoldierRoster` | 纯 | 班组成、每城 ≤24、班大小 ≤3+在城人数、队列消费/裁剪/过期 |
| `SiegeSoldier` | MC | `PathfinderMob`，只加 `SoldierBrainGoal`；不存盘 |
| `SoldierBrainGoal` | MC | 感知/寻路/朝向/开火/开木门 |
| `SoldierFire` | MC | 射击与肩扛防空发射 |
| `SoldierWorld` | MC | `SoldierGround` 只读已加载区块 |
| `SiegeInfantry` | MC | 自有注册表（不扫全世界实体）、每秒消费订单生成、清场、坦克车道；自己的 ServerTickEvent / LevelEvent.Unload |
| `SoldierSource` | MC | 实现 `SiegeInfantrySource`，委托 SiegeInfantry；`SoldierContent` 在 FMLCommonSetup 设 `CampaignCitySiege.infantry` |
| `SoldierContent` / `client/SoldierClient` / `client/SiegeSoldierRenderer` | MC | 注册、属性、渲染 |
订单类 `campaign/CampaignSiegeInfantryOrder` 用 SIEGE 会话的（未改）。

### 3.2 数值（写死在 `SoldierKind`）
| 兵种 | 每发伤害 | 射速 | 连发 | 间歇 tick | 弹匣 | 换弹 | 射程 | 散布 σ（站/走） | 打 VS 载具 |
|---|---|---|---|---|---|---|---|---|---|
| 步枪 | 3.0 | 600/min | 3–5 | 20–40 | 30 | 64 t | 72 | 1.6° / 3.2° | 软块 8% |
| 机枪 | 2.5 | 650/min | 8–15 | 16–30 | 100 | 64 t | 96 | 2.4° / 4.8° | 软块 6% |
| 精确射手 | 9.0 | 1 发/32 t | 1 | — | 10 | 64 t | 140 | 0.15° / 0.3° | 软块 20% |
| 肩扛防空 | 弹头自算 | 锁定 30 t 后 1 发 | — | — | 1 | 冷却 600 t | 400 | — | 不打地面 |
- 首发前举枪 24 t（= 美术举枪段）。离线实测：持续火力 步枪 111 发/min、机枪 279、精确射手 32（含换弹）；站立玩家命中率 40 格 步枪 18%、机枪 8%，100 格 精确射手 88%、步枪 3%。
- 锚点：枪兵每发 < 遥控站机枪 4.0；精确射手 3 发才倒裸装玩家；原版受击无敌 10 tick 让多人同时打一个玩家不叠加（取最大单发）。
- 肩扛防空：只打玩家飞机（`CampaignCiws.pickAir`：TAOV 机种或离地 > 门槛）；本模组单兵红外弹，弹上 `CampaignSource = -870000 - zone`（战役不拦截、也解析不到单位）；冷却 30 s 是玩家的 6 倍。
- VS 载具：弹先打到船体 → 只按几率 `RcwsGuns.chipSoft`（硬度 ≤2）；船里的人打不到；世界方块不受损。

### 3.3 数据流
- 攻城每秒（SIEGE 侧）：`infantry.count(l, town, sectors, tally)` → 每个活士兵 `tally.enemy`（地面只读已加载区块高度图，否则用士兵 y），同时缓存该城区块；`infantry.contact(l, town, 60)` → 离非豁免玩家 60 格内的士兵数；导演 `in.infantry = available`（还能放下 4 人）、`in.liveInfantry = alive`；城攻下 / 城被拆或重选址 → `infantry.end(l, town)` → 清场。
- 本侧每秒（`SiegeInfantry` ServerTickEvent，主世界，gameTime%20==3）：`city_siege` 关 → `clearAll()`；否则记坦克车道，`SoldierRoster.take` 从队头取走全部未过期订单（取走=接单），城不在攻城则丢弃并记日志，区块尚未缓存的单最多等 20 s；`SoldierRoster.squad(count, 在城人数, 已活, 有人在飞)` 拆兵种（≤3+人数、≤24 剩余空位；"在飞"= `CampaignIntel.airborne(l,p)`，已是 public，无需包装）。
- 生成点：`SoldierRoster.spawnOrder`（读 SIEGE 加的只读 `CampaignCitySiege.holder(slot, sector)`，c90635eb）：目标本身若敌占（开局守军 fix/siege-garrison ef96ecd5、增援）排第一 → 与目标相邻的敌占区块 → 其它敌占 → 其它相邻 → 目标本身；同一秒最多处理 3 张单（开局一次进 6–7 张，其余顺延，30 s TTL 内）；班员落在出生格周围可站格，否则落在出生格；种子 18 格内随机、该格属该区块、区块已加载、离所有玩家 ≥48（再试 ≥32）且 ≤160、在区块地面高 +6…−8 内可站（跳过屋顶）、不在船上。
- 士兵每 20 tick 自查 `wanted` = city_siege 开且 `CampaignCitySiege.besieged(town)`，否则 `discard()`；`shouldBeSaved()=false`，卸区块即消失；主世界卸载清注册表。
- 客户端：姿态 byte 走原版实体同步数据；`onSyncedDataUpdated` 记切换时刻；渲染器 `SoldierPose.frame` → `SamModels.raw(soldier_<kind>_<pose>, tick)`；首次见到某兵种时 `SamModels.ready()` 后台解析（新增方法，只追加），解析完前不画。

### 3.4 存档/网络/注册
- 注册：新增 `radaraddon:siege_soldier`（EntityType，MISC，0.6×1.95，追踪 10 区块）+ 属性；语言键 `entity.radaraddon.siege_soldier`。无刷怪蛋、无物品。
- 存档：无新键、无 NBT、无 SavedData 改动（士兵不存盘）。
- 网络：**无新包、无通道变动**（实体同步数据 KIND/POSE 是原版协议）。
- 美术：拷贝 15 份 `sam_models/soldier_*` + `textures/sam/soldier_*`，与艺术分支逐字节一致；`soldier_unarmed`、独立枪械/发射筒/导弹与 `models/item` 未接（没有物品）。
- 明确不做：头部单独转向（姿态已烘焙进骨架）、物品版武器、跪卧姿、开局步兵守备（导演只在酝酿期买班）、新音频。

## 4 验收
- 离线：`python tools/ai/test_soldier_rules.py` → `soldier checks: 14842 passed, 0 failed`；19 个变异体全被杀；基线无士兵运行时（只留纯规则文件）契约 17 项失败。
  - 状态机：走到点/驻守；举枪 24 t 后才首发；友军在线不开火；空匣换弹 64 t 不开火、换完再举枪；让坦克优先；露天受伤找掩体、休息期内不再跑；防空兵受伤不跑；机枪失去视线压制 ≤30 t、步枪不盲射；防空兵无锁定不发、锁定 30 t 发 1 枚、冷却内不发；无目标低弹补弹。
  - 射击：射速不超、连发区间、散布 rms≈σ√2、走动加倍、盒求交、墙挡/船挡/身前判定。
  - 目标：防空兵只打飞机，枪兵永不打飞机，人先于车，车限 80% 射程，保护方/无视线/超射程不打，粘滞与换人。
  - 人数与清场：班 4–6、1 机枪、≥5 加精确射手、有人飞加防空；班大小 ≤3+人数；剩 <4 空位时先留机枪/防空；每城 ≤24；`canOrder`；队列队头全取、过期丢弃；连续 20 单不超 24。
  - 导演+步兵模拟（`SoldierSiegeSim`，本会话自定的简化：班 45 s 到、在区块算 E、每兵每秒被杀 1−e^(−0.02·在场·技能)、伤害 0.0012/技能；**照游戏现行规则**：开局每区块一班 4 人守军（≤24，fix/siege-garrison ef96ecd5），未占区块时坦克和步兵都派往玩家所在区块）。
  - **用户 11-06 决定：攻城保持现在的难度，守军规则不改（缩量方案 1f688782 不合）；原验收"弱单人普通城 60 分钟内 ≥90%"作废**，改为按现行规则实测值留余量的门（`SoldierChecks.SIM_GATES`）。实测（各 200 局）：普通城 弱单人 60 分钟内 27/200、120 分钟内 200/200、平均 70.6 分钟；中等两人 37.3 分钟；强四人 16.4 分钟；首都 弱单人 60 分钟内 0/200、120 分钟内 197/200、平均 96.5 分钟；中等两人 60 分钟内 150/200、55.3 分钟；强四人 23.3 分钟；空档 ≤150 s，士兵 ≤24，开局守军恰 24。门：普通城 弱单人 60 分钟内 ≥15、120 分钟内 ≥180、平均 55–85；中等两人 60 分钟内 ≥190、平均 30–45；强四人平均 10–22；首都 弱单人 120 分钟内 ≥180、平均 80–110；中等两人 60 分钟内 ≥120、平均 45–65；强四人平均 15–30。只用来发现规则变化，不代表实战时长。
  - 平衡对照（11-06，同模型，弱单人普通城 60 分钟内）：无守军且不往玩家处派 179；每人一班 168；每区一班 90；只往玩家处派 154；每人一班+往玩家处派 134；现行 27。
  - 源码契约：继承 PathfinderMob、不是 Raider/Illager/Pillager/Monster/Enemy/村民、只有自己一个 Goal、不存盘、关原版消失、soldier 包每文件一个顶层类型、接入 `CampaignCitySiege.infantry`、`SoldierSource implements SiegeInfantrySource`、消费 infantryOrders、tally 计数、city_siege 关清场、besieged 判活、end 清城、卸载重置、复用单兵红外弹与 chipSoft、无新声音 id、用了寻路预算与友军线检查、15 份美术存在。
- 回归：`python tools/ai/test_siege_rules.py --no-preview` 在新基线 ALL PASS。
- **游戏内检查项（交整合）**：
  1. 编译 + `reobfJar --offline`（含 sealCores）；启动无注册/属性报错（缺属性会在生成时崩）。
  2. `city_siege=1` 攻城，等导演派 infantry（日志 `[Siege] town N infantry squad S: k of n spawned [...]`）；士兵在敌占区块街上出现，不在屋顶、不在水里。
  3. 姿态：走路 walk、停下 hold、见人先举枪 1.2 s 再打、换弹动作、放下；朝向正确（脸朝前进方向，不倒着走）；死亡侧倒、受伤变红。
  4. 步行玩家被打掉血（步枪约 1.5 心/发）；墙后打不到；坐 VS 车只掉木/玻璃类软块；开飞机时肩扛防空发弹且导弹追飞机；冷却约 30 s。
  5. 不打战役坦克/直升机，坦克开来士兵让开；士兵互相不伤；不被原版铁傀儡/袭击/村庄拉走。
  6. 士兵站区块里 HUD 显示敌方数、≥5 显示"敌军过多"；城攻下或 `/campaign config city_siege 0` 后几秒内士兵全部消失；重进存档不残留。
  7. MSPT：24 名士兵在场时对比无士兵，记 spark 一行。

## 5 自检
- [x] 已推送 feat/siege-s8-soldier（提交号见整合会话消息）
- [ ] 编译通过 —— **未编译**（容器无 Gradle）；纯类 javac 通过
- [x] 测试：soldier 14842/0、变异 19/19、无运行时基线契约失败 17 项；siege ALL PASS
- [x] 回归测试在旧代码上失败（见第 4 段）
- [x] 无吞异常；静态状态：主世界 `LevelEvent.Unload` 清注册表/区块缓存/车道/寻路预算
- [x] 注册 ID：新增 `radaraddon:siege_soldier`（只追加）；协议/存档键：未改
- [x] 改动共享文件：`CampaignCiws`（新增 `pickAir`）、`SamModels`（新增 `ready`），均只追加；`CampaignCitySiege` 未改

## 6 结果
- 做了：上表全部；美术原样拷贝 15 份。
- 没做：物品版武器渲染（BEWLR）、头部追踪、开局守备步兵、击杀步兵的券奖励（PL-016 未定）。
- 运行未验：全部游戏侧（见第 4 段游戏内检查项）。

## 6b 11-06 "看不到士兵"排查（整合会话转用户反馈）
- 美术：integrate 7152821b 里 15 份 soldier_* 模型/贴图与 art/soldier-20261106 头 f4eb1f54（R4 持枪比例 + 维尔巴）逐字节一致（blob 哈希比对）；不是旧版美术。维尔巴发射筒在 soldier_verba_* 模型里（weapon 节点）。
- 飞行中导弹外观未换成 verba_missile：导弹是与玩家单兵防空共用的 AntiairmissiletansheEntity，用 Forge 通用生成包，客户端分不出是不是士兵打的；要换就得给共用实体加生成数据（协议变动），本卡不做，留待单独卡。
- 加固：生成高度带由 `SoldierRoster.band` 定——区块种子高度离该列地表 >24 格（如 levelAt 缺街格回 0）就改在地表下 12 格内找，再不行接受露天地表；找不到地方时 WARN 日志列出各原因次数（区块外/未加载/离玩家过近/过远/无地面/在船上）；成功时日志带坐标和城内存活数；FMLCommonSetup 打一行"soldier runtime plugged in"。
- 渲染：不再等四个姿态全部解析完才画；本帧片段未就绪时退回 hold，hold 就绪即可见。
- 注册：实体类型在通用注册（两端），渲染器只在客户端 MOD 总线 `EntityRenderersEvent.RegisterRenderers`；均有契约检查。

## 7 风险与未知
- 未编译：MC API 按 1.20.1 Mojang 名手写（`onAddedToWorld/onRemovedFromWorld`、`DoorBlock.isWoodenDoor(BlockState)`、`WalkAnimationState.position(pt)` 等），编译报错回本会话修。
- 美术朝向：按交付说明 -Z 朝前、`180 − bodyYaw`；若实机倒着走，改渲染器一处符号。
- 举枪姿态俯仰烘焙在模型里，打高处飞机时枪不抬头（视觉）；射击方向按真实瞄准点算，不受影响。
- 弱单人普通城 90% 贴线：实战若偏难，先把 `SoldierSquads.size` 的 3+人数 降为单人只派 4 人且不派精确射手，或把单人时的班间隔拉长；需用户定。
- 生成点"跳过屋顶"按区块地面高 +6 估计；梯田城可能偶尔生在屋里（室内地面）。
- 单兵红外弹的导引头可能被曳光/太阳带偏（与玩家同一导弹，不另改）。
- 攻城暂停时士兵保留（离玩家远则休眠/随区块卸载消失）。

## 8 审查结论
（审查者填）
