# AI 联合作战脚本手册（给 Grok 设计敌人机 / 舰）

2026-10-16，Claude Fable 5.1 策划。事实按整合线 `integrate-20261014@e3956777` 读代码核过；路径相对 `src/main/java/com/yourname/radaraddon/`。配套：[示例脚本](examples/)、[PL-006 策划卡](../../plans/PL-006-joint-ops-20261016.md)、上游 [PL-004](../../plans/PL-004-ai-strike-20261015.md)。

> 给 Grok 的三句话：
> 1. **先查第 2 段的"真相表"再动手**。能改的只有蓝图挂架、脑资产文本（内置模块 + 旧图）、船策略预设和基准场景；积木语言 `.blk` 还没接进游戏，水面船挂 V2 脑等于没脑。
> 2. **每型敌人都按第 3 段的固定流程交付**：挂架事实 → 脚本文本 → 基准场景 → 改前改后 CSV → MSPT。没有数字不算做完。
> 3. **协同（双机互保、齐射同步、分扇面、野鼬 + 打击机、布雷）现在表达不了**，第 5 段每个套路写了"今天能做到的近似"和"要补哪个原语"；原语的卡在 PL-006。不许用上帝视角硬凑（[边界约定](../../BOUNDARIES.md)「AI 感知公平」）。

## 1 名词
- **脑资产**：`schema=2` 的文本（`deadlystrike/v2/DsAssetCodec.java:16-58`），存在脑方块 NBT `dsBrainV2`；由模块实例（`mod=`）、武器绑定（`wep=`）、参数（`par=`）、仲裁顺序（`order=`）组成。
- **内置模块**：`radaraddon:bombing_run / gun_attack / tail_gun / fox2 / bvr / agm / countermeasure / heli_gun / legacy_graph / user_graph`（`v2/DsModuleDefinition.java:42-55`）。前 8 个是 Java 写死的行为（`v2/DsBrainRuntime.java:196-297`），后 2 个装一张**旧图**。
- **旧图（V1 节点图）**：`id,KIND,next,alt,arg[,arg0,arg1];...`（`v2/DsLegacyGraph.java:16-56`），这是今天**唯一能由设计者自己写逻辑**的形式。
- **积木程序（B1）**：`data/radaraddon/ai_v2/blocks/*.blk`，48 块（`v2/blocks/DsBlockCatalog.java`），有编译器、虚拟机和 162 项测试，**没有任何游戏代码调用**（接入卡 [ds-blocks](../../tasks/archive/2026-10-14-ds-blocks-grok.md) P2/P3 未做）。
- **射击门**：`deadlystrike/DsFireGate.java`，所有 AI 开火的唯一出口；飞机的动作执行器是 `ai/FighterAirPilot.applyComposed :3014-3080`。
- **预约**：C9 战术层 `ai/TargetReservations`：同队对一个目标最多 2（小）/ 4（大，跨度 ≥48）架追，200 拍到期（`ai/TacticalConfig.java:16-19`）。这是今天唯一的"队友意识"。

## 2 真相表（2026-10-16）
| 问题 | 现状 | 证据 |
|---|---|---|
| 敌机的脑子在哪 | `FighterAirPilot` 七阶段空战 + 轰炸航线（Java）；V2 脑资产只在 `tickComposed` 走一遍内置模块/旧图，再交给同一个执行器 | `ai/FighterAirPilot.java:2921-2934, 3014-3080` |
| 谁在跑 V2 脑 | 只有飞机（`BvrAirBrainBlockEntity`、`FighterAirBrainBlockEntity`、无脑 TAOV 机的 `BvrAirGhost`） | `ai/BvrAirGhost.java:34-55` |
| 水面船挂 V2 脑 | **船脑直接 return，什么都不做** | `deadlystrike/DsShipBrain.java:67`、`ai/AiMissileShip.java:140` |
| 水面船今天怎么打 | TAOV AI 船或工坊编程船走 V1 策略 `DsPolicyStore.program(id)`，默认"打最近的"；每次开火把策略允许的、已装填的挂架**全部**按 `policy.salvo`（1–8）打出去，不分武器种类、没有包线 | `deadlystrike/DsShipBrain.java:96-123`、`DsEngagePolicy.java:24-56`、`LaserPodRackScan.fire :869-1045` |
| 导弹舰专用脑 | 只对原理图 `xgetl` 生效：3 发虚拟弹齐射、30 秒冷却、烟幕扇 | `deadlystrike/DsMissileShipAirframe.java:29-43`、`ai/AiMissileShip.java:49-60, 317-411` |
| 积木 `.blk` | 编译器/虚拟机/测试齐全，游戏不跑 | `tools/ai/test_ds_blocks.py`；接入卡状态 planned |
| 多机协同 | 只有目标预约、同队接触表（竞技场）、拦截机共享焦点、Il-28 四机固定菱形；**没有长机/僚机、没有齐射同步、没有互保** | `ai/TargetReservations.java:13-37`、`ai/TeamContactTable.java`、`strike/StrikeInterceptOps.java:58-121`、`strike/BomberRaidOps.java:65-152` |
| AI 感知 | 目标：最近合法船；火控锁、来袭导弹；RWR 已按玩家同款采样进快照（`rwr*` 五个字段），**但没有任何脚本节点读它** | `ai/FighterAirPilot.java:2941-2983`、`v2/blocks/DsBlockSense.java:8-18` |
| 基准 | `/radar_bench run <场景> [轮] [种子]`，场景在 jar 内 `radaraddon/bench/*.properties`，三个场景的单位都是 `unset` | `bench/BenchCommands.java:18-55`、`bench/BenchScenario.java:46-57` |
| 敌人蓝图随 jar | `data/radaraddon/ai_schematics/index.txt` 列出的 TAOV `.nbt`；工具 `python tools/ai/jar_ai_blueprint.py add|list|remove|check`；蓝图里脑方块的 NBT 会一起带走 | `deadlystrike/DsBundledAiSchematics.java:47-108`、整合线上的 `docs/ai/JAR-AI-BLUEPRINTS.md`（本分支尚未合入） |

## 3 设计一型敌人的固定流程（每次都这样交付）
1. **定角色与套路**：从第 5 段挑一个套路，写一句"玩家会看到什么"。
2. **挂架事实**：蓝图上真挂武器（`LaserPodRackScan.java:187-232` 的 kind 表）。AI 只认挂架：飞机 `DsWeaponSlot.agm()` = kind 7/8/9/18/19，近距弹 13/16，远距弹 14/17/20，小航弹 44；船上什么挂架都会被泛用射击门打出去。**虚拟弹**（没挂架也能发的 FOX2/FOX3/AGM/小航弹，`FighterAirPilot.java:1251-1301`、`DsFireGate.java:235-262, 326-344`）是旧兜底，新设计不许依赖它——写进第 6 段清单。
3. **脚本文本**：
   - 飞机：脑资产 + 内置模块组合，逻辑细节用 `legacy_graph` 旧图（第 4 段 B）。
   - 船：`DsEngagePolicy` 预设（难度 1–3：`salvo`、`allowAgm` 等）；要更细的逻辑今天做不到（PL-006 J2）。
   - 同时把将来的积木版 `.blk` 也写出来放进 `examples/`，接入后零成本切换。
4. **基准场景**：复制 `radaraddon/bench/s1_2v2_fighter.properties`，填 `blue.units` / `red.units`（`/radar_bench units` 列可用单位）或 `red.ships=<原理图键>*1`；**场景文件在 jar 里，改了要重新构建**。
5. **跑数**：改前改后各 ≥10 轮，贴主 CSV 的 `blueKills/redKills/blueLosses/msptP95` 与 `-w3.csv`（`shotsAgmGate/shotsLittleBombGate/targetRadiatingSamples/targetSilentWindows`）。
6. **入库**：蓝图 `.nbt` 进 `ai_schematics/index.txt`（`jar_ai_blueprint.py add`），脚本文本进 `examples/`，数字进任务卡第 6 段。

## 4 脚本原语（照抄，别发明）
### A 内置模块怎么搭（脑资产文本）
```
schema=2
id=enemy_fox2_pair
rev=1
name=双机格斗
kind=brain
hull=<蓝图哈希，由工坊填>
airframe=FIXED_WING
speed=<m/s>
pitch=<度>
controller=<工坊填>
main=m1
mod=m1|radaraddon:fox2@1|1|TASK|60|
mod=m2|radaraddon:gun_attack@1|1|TASK|50|
mod=m3|radaraddon:countermeasure@1|1|TASK|70|
mod=m4|radaraddon:legacy_graph@1|1|TASK|55|
par=m4|frame|WING
par=m4|graph|<旧图文本>
order=m3,m1,m4,m2
```
- `order=` 决定同优先级时谁先拿资源（`v2/DsBrainSpec.java:43-57`）；`LOCOMOTION` 每拍只有一个持有者，武器各占自己的资源串（`v2/DsBrainRuntime.java:350-365`）。
- 主任务实例（`main=`）兼管飞行，速度按 0.8×包线（`:299-314`）。
- 旧图参数 `frame=ROTOR|WING`；旧图 `FIRE_FAR` 在有 AGM 挂架或旋翼机上解释成 AGM，否则远距弹（`v2/DsLegacyGraph.java:256-276`）。

### B 旧图节点（今天真正会被执行的）
- 条件：`IF_TARGET IF_AMMO/IF_ROUNDS IF_INBOUND IF_GUN IF_NOSE IF_NEAR/IF_CLOSE/IF_RANGE_LT(arg 默认 80) IF_RANGE_GT IF_ALT_LT IF_ALT_GT IF_AGM_LOCK IF_FC_LOCK`（`DsLegacyGraph.java:123-140`）。其余 IF_* 一律按假。
- 动作：`FIRE_GUN FIRE_CLOSE(arg≥2=投弹, 0<arg<2=近距弹) FIRE_FAR TAIL_GUN CHAFF HOLD RTB DEFEND ENGAGE FACE SEPARATE TURN_LEFT/RIGHT/BEAM/CRANK CLIMB/CLIMB_BY DIVE/DIVE_BY SPEED_UP/DOWN WAIT COOLDOWN`（`:256-276`）。
- 持续节点占 `holdTicks`：`WAIT` arg 秒×20（0 → 60 拍），`COOLDOWN` 0 → 240，转弯 `max(8, 度/6)`，`CLIMB/DIVE` 16，`CHAFF` 12，`FACE` 10（`:241-254`）。
- 写法：`id,KIND,next,alt,arg;...`，`IF` 永远走 `alt`，`SET_VAR` 写 `vars[arg0]=arg`，每拍最多 256 步、回到走过的节点就停（`:183-186`）。
- **真相**：`GRAPH_TURN/CLIMB/DIVE/DEFEND/RTB` 到执行器只是"接受"，飞法和 `fly_to` 一样——提案里没有参数字段（`v2/DsActionProposal.java:7-15`；`FighterAirPilot.java:3069-3071`）。所以旧图里的转弯度数、爬升秒数现在只影响**占用时间**，不影响航迹。

### C 积木（B1，接入后用；现在只能离线测）
- 事件帽：`on_tick(30) on_air_target(60) on_ground_target(40) on_threat(90)`；控制：`if if_else repeat_until wait stop`；判断：`has_air_target has_ground_target missile_inbound gun_ready nose_on_target fc_lock agm_lock bomb_commit release_point range_lt/gt alt_lt/gt var_gt/lt and or not`；记忆：`set_var change_var`；机动：`fly_to_target turn climb dive speed face separate defend engage rtb loiter`；武器：`nose_gun heli_gun tail_gun aam_close aam_far agm bomb flare`（`v2/blocks/DsBlockCatalog.java`）。
- 三值逻辑：不知道就不成立，`not(不知道)` 还是不知道（`v2/blocks/DsBlockCond.java:23-56`）。`gun_ready` 今天永远"不知道"（快照 `noseAmmo=MIN_VALUE`）。
- 预算：每串每拍 256 步、每脑 2048 步，起始串轮转，循环体每拍最多一轮（`v2/blocks/DsBlockVm.java:18-19, 32, 113`）。
- 离线测：`python tools/ai/test_ds_blocks.py` 的 `Sense` 桩逐拍喂 `f`（标志）/`v`（数值），断言 `DsBlockEmit` 的 kind/target/priority（`:167-179`）。

### D 态势输入（快照 `v2/DsSituationSnapshot.java:5-30`）
`air/ground`（最近合法目标，每 20 拍重选，空中 800 格内）、`range`、`altitude`、`inbound`、`noseAligned`（dot≥0.96）、`fcLock`、`agmLock`、`bombCommit/bombRelease`、`rwrLevel/rwrKind(1 搜索 2 火控)/rwrSector/rwrLocalized/rwrEmitterShip`。**没有**：队友位置、队友目标、谁在咬我、弹药数（除小航弹齐射）、燃料。

## 5 协同套路库
每个套路四行：玩家看到什么 → 需要的信息 → 今天能做到的近似 → 要补的原语（PL-006 编号）。脚本骨架在 `examples/`。

### 5.1 双机格斗 · 僚机反咬（`examples/pair_mutual_support.blk`）
- 看到：两架机炮机一起进场；长机被咬尾时僚机脱离自己的目标回头打咬尾者；长机脱离后再换位。
- 需要：长机/僚机身份；"谁在咬我"（后半球 400 格内敌机且对准我）；队友的位置与威胁。
- 今天：用预约把两机绑到同一目标（上限 2 正好），`on_threat` 只对来袭导弹成立，**机炮咬尾不触发**；`IF_INBOUND` 也只看导弹。所以只能做成"两机各打各的 + 被导弹锁就抛干扰"。
- 要补：**J1 僚机互保原语**——队友表（同队、同 IFF、同维度）、`被咬`判据（后半球 + 对准 + 距离）与快照字段 `wingmanEngaged/attackerId`、动作 `cover_wingman`（锁定咬尾者为空中目标）。

### 5.2 多机齐射饱和（`examples/salvo_saturation.blk`）
- 看到：3–4 架挂反舰/AGM 的机在同一个 2 秒窗口里一起发射，对方 CIWS/防空顾此失彼。
- 需要：同队"开火窗口"信号；各机到达发射包线的时刻对齐；预约上限放开到 4。
- 今天：大目标预约上限 4 已允许四机同追；但各机各自到包线就打，没有对时；拦截机的"共享焦点"只是同一个目标。
- 要补：**J3 齐射窗口**——队内令牌 `salvoWindow(target)`：第一架进包线后起 40 拍倒计时，窗口开前到包线的机只保持对准（`FACE`），窗口开时同拍放行；块 `in_salvo_window` + `wait_salvo`。
- 船版：导弹舰的 3 发齐射已有（`AiMissileShip`），但只对 `xgetl`；泛用船脑的 `salvo` 是"一船几发"不是"几船一起"。J3 同样给船脑用。

### 5.3 鱼雷机分扇面（`examples/torpedo_fan.blk`）
- 看到：2–3 架鱼雷机从不同方位低空进入，各自到 40 格高、对准提前点放雷后拉开，鱼雷扇面夹击。
- 需要：W2 的包线（已合：高度 ≤60、速度 ≤1.8、俯仰 ≤15°、前方 40 格有水，`torpedo/TorpedoDropEnvelope.java:14-35`）；AI 触发鱼雷管；按机编号分方位。
- 今天：**AI 没有任何触发鱼雷管的路径**（只有红石/ticker）；`TORPEDO_RELEASE` 执行器返回 unsupported。航母包的 `racked_torpedo` 是玩家下令、固定 320 格错开轨道（`carrier/CarrierSession.java:3030-3058`），可借鉴不可复用。
- 要补：**J4 鱼雷投放执行器**（W1 契约 → `TorpedoOps.airDrop`，包线由 `DsActionPrereq.envelopeOk` 喂）+ **J5 扇面分配**（队内序号 → 方位偏置，和 J3 共用队表）。这是 PL-004 W8 的前置。

### 5.4 野鼬 + 打击机（`examples/sead_weasel.blk`、`examples/sead_striker.blk`）
- 看到：雷达一开机野鼬就发反辐射弹；船关机躲（W5 已合）时打击机趁窗口投制导弹；船复开野鼬再打。
- 需要：RWR（W4 已进快照）、反辐射发射执行器、"压制中"窗口共享、PGM 投放执行器。
- 今天：快照有 `rwrKind/rwrLocalized`，**没有节点能读**；`ARM_FIRE/PGM_RELEASE` unsupported；`AiRwrSense.armCue` 没有调用方。船上泛用射击门能把装填的 ARM 挂架打出去（`LaserPodRackScan.java:997-1000`），但没有"源在辐射"判断。
- 要补：**J6 RWR 节点**（`rwr_search/rwr_fcr/rwr_localized/rwr_sector_is`）、**J7 ARM/PGM 执行器**（W1 契约落地：ARM 走 `armCue`，PGM 按 GPS/激光/电视三种前提）、J3 的窗口令牌改名"压制窗口"由 W7 用。角色分工（谁野鼬谁打击）归 PL-004 W6 任务包。

### 5.5 布雷（`examples/minelayer_air.blk`、`examples/minelayer_ship.txt`）
- 看到：布雷机沿航道低空一条线撒雷；布雷舰在港口外画弧布雷；敌舰撞雷。
- 需要：空投水雷挂架 kind 36–38（`GhostMineServer.dropFromRack`，`LaserPodRackScan.java:1039-1041`）、舰用水雷导轨（kind 1，GPT 海军包）；"布雷线"= 起点/终点/间距。
- 今天：飞机没有布雷动作；船脑会把水雷导轨当普通挂架在"打最近目标"时一股脑放掉（没有线、没有间距）。
- 要补：**J8 布雷动作** `MINE_DROP(lineId, spacing)`：飞机沿线每隔 N 格放一枚；船沿航线放。水雷不需要目标，所以要给"无目标也能动"的事件（`on_tick` 已有）。

### 5.6 精确制导打击（在 5.4 打击机里）
- 看到：挂 JDAM/滑翔弹的机在远处投放，炸弹自己找坐标/激光。
- 今天：AI 只会小航弹（kind 44）和 AGM；JDAM(3/4)、滑翔(30)、激光(0)、电视(33) 挂架**AI 一律不投**。
- 要补：J7 的 PGM 执行器；坐标来源用 `DsLaunchContext` 的目标船位（`deadlystrike/DsLaunchContext.java:29-47`），激光来源用僚机/吊舱（W7）。

## 6 交付质量清单（任务卡第 5 段照抄）
- [ ] 蓝图挂架表（kind、数量）；没有依赖虚拟弹的说明
- [ ] 脑资产全文 + 旧图全文 + 对应的 `.blk`（放 `examples/`）
- [ ] 基准场景文件；改前改后各 ≥10 轮的 CSV 路径；`msptP95` 不高于改前 +2 ms
- [ ] 四句"玩家看到什么"各一条日志/截图证据
- [ ] 没有读 `RadiatingEmitterIndex`/`RadarRegistry`/`ActiveMissileIndex` 之类全知表（`tools/ai/check_ai_sense_guard.py` 通过）
- [ ] 新脚本节点/块：有 `test_ds_blocks.py` 用例，演示去掉它用例失败

## 7 无效试法（别再试）
- 在旧图里写转弯度数指望航迹变化——执行器不读参数（第 4 段 B 真相）。
- 给水面船挂 V2 脑——船脑 return。
- 让 AI 直接读辐射源索引做 SEAD——红线，审查阻断。
- 用 `salvo=8` 当"饱和攻击"——那是一船一次打 8 个挂架，不是多船同时。
- 场景文件改了不重新构建——基准读的是 jar 内资源。
- 用"jar 里有没有这个类"判断运行版本——见 TK-001 无效试法。
