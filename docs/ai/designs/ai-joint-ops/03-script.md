# 03 脚本参考（照抄，别发明）

四种文本，按"今天能不能跑"排序：
| 形式 | 今天跑？ | 放哪 | 用来做什么 |
|---|---|---|---|
| V1 工坊程序（节点图 NBT） | **跑**（飞机） | 脑方块 `prog` | 飞机的角色、旋钮、条件 → 开火 |
| 船策略 `pol` | **跑**（船） | 脑方块/控制台 `pol` | 锁定、冷却、齐射、射程、允许的武器 |
| V2 脑资产 + 旧图文本 | 跑（飞机） | 脑方块 `dsBrainV2` | 多实例仲裁 + 旧图逻辑 |
| 积木 B1 `.blk` | 不跑 | `examples/`、以后 `ai_v2/blocks/` | 规格与离线测试，J0 后生效 |

## 1 V1 工坊程序
### 1.1 存储
脑方块 `prog = {n:[node…]}`，最多 96 节点（`deadlystrike/DsGraphProgram.java:19, 1599-1635`），只在 `custom=true` 时写（`BvrAirBrainBlockEntity.java:214-216`）。节点字段：`id`、`k`（种类序号 byte）、`x/y`（编辑器坐标）、`n`（下一个）、`a`（否分支）、`a0/a1`（整参）、`av`（浮点参）、`tn/t0..`（调参表）。
### 1.2 种类序号（只追加不重排，`deadlystrike/DsNodeKind.java`）
0–7 `START IF_TARGET IF_RACK IF_ORD ENGAGE DEFEND HOLD RTB`；8–13 `IF_AMMO IF_INBOUND IF_GUN IF_NEAR IF_CLOSE IF`；14–21 `TURN_LEFT TURN_RIGHT SPEED_DOWN SPEED_UP CLIMB DIVE FACE SEPARATE`；22–25 `FIRE_CLOSE FIRE_FAR FIRE_GUN CHAFF`；26–34 `IF_RANGE_LT IF_RANGE_GT IF_SPEED_LT IF_SPEED_GT IF_ALT_LT IF_ALT_GT IF_NOSE IF_CLOSING IF_ROUNDS`；35–45 `CFG_FLIGHT CFG_AIR CFG_SURVIVE CFG_WEAPON CFG_POLICY CFG_LOADOUT CFG_SPEED CFG_AMMO CFG_WEPKIND CFG_YAW_RATE CFG_PITCH_RATE`；46–50 `IF_RADAR WAIT IF_DETECT COOLDOWN GOTO`；51–57 `CFG_WEPCLASS SET_VAR IF_FC_LOCK TURN_BEAM CLIMB_BY DIVE_BY TURN_CRANK`；58–63 `NOTE CFG_LOCK_CONE CFG_LOCK_SEC CFG_TRACK_CONE IF_AGM_LOCK TAIL_GUN`。
### 1.3 条件的真值（`DsGraphProgram.java:947-984`）
`IF_TARGET` 有建议目标；`IF_RACK` 有挂架槽；`IF_ORD` 有军火核心；`IF_AMMO/IF_INBOUND/IF_FC_LOCK` 读视图标志；`IF_AGM_LOCK` = `DsAgmLock.held`；`IF_GUN` <100 格；`IF_NEAR` <300；`IF_CLOSE` 300–400。`FIRE_*` 的 `a1` 是间隔拍（默认 10）。
### 1.4 角色判定（`:139-281`，决定飞行脑用哪套阶段机）
- **AGM**：有 `IF_AGM_LOCK/CFG_LOCK_CONE/CFG_LOCK_SEC/CFG_TRACK_CONE` 之一，或 `CFG_WEPKIND=8`。
- **BVR**：非 AGM，且同时有 `FIRE_GUN`、`FIRE_CLOSE`、`FIRE_FAR`。
- **FOX2**：非前两者，有 `FIRE_GUN` 与 `FIRE_CLOSE`。
- **直升机 AGM / 机炮**：非前三者，有 `NOTE a0=7` / `NOTE a0=6`。
- **轰炸**：非 FOX2/BVR/直升机，有 CFG 主体节点之一，有 `FIRE_CLOSE` 或 `FIRE_FAR`，**没有** `IF_GUN/IF_NEAR/IF_CLOSE`。
- **尾炮**：任意 `TAIL_GUN`（`av` 射程默认 200，`a0` 点射 60，`a1` 冷却 100）。
没有 `prog` 时按蓝图名字选默认程序（第 2 章真相表）。
### 1.5 CFG 旋钮（`knob()` 取第一个同类节点的 `t0`，否则 `av`，运行时不夹）
| 节点 | 管什么 | 默认 | 编辑器范围 |
|---|---|---|---|
| `CFG_SPEED` | 速度上限，也写进 TAOV | 48 | 12–72 |
| `CFG_YAW_RATE` | 每拍偏航 | 5 | 0.5–30 |
| `CFG_PITCH_RATE` | 轰炸路径俯仰 | 0 | 0–30 |
| `CFG_WEPKIND` | 武器种类 0 CBC HE、1 CBC AP、2 鱼雷、3 火箭、4 近距弹、5 远距弹、6 机炮、7 小航弹、8 AGM | 4 | 0–8 |
| `CFG_WEPCLASS` | 0 导弹 1 机炮 2 炸弹 | 随 WEPKIND | — |
| `CFG_LOCK_CONE/LOCK_SEC/TRACK_CONE` | AGM 锁定锥/秒/跟踪锥 | 45/3/75 | 15–180 / 0.5–30 / 15–180 |
| `CFG_POLICY` | 12 槽 = `diff lock cd salvo min max rack ord aam sam agm nose`（夹：diff 1–5，lock/cd 1–200，salvo 1–8，min 0–8000，max min–16000） | 难度 2 行 | — |
| `CFG_FLIGHT/AIR/SURVIVE/WEAPON/LOADOUT` | 只写 TAOV 网络（增益、角速度、理想速度、生存、武器寿命/初速/散布…），每 40 拍 `DsTaovTuneApply.apply` | — | — |
AGM 程序会把 TAOV 弹药强制 0（`DsTaovTuneApply.java:105-107`）。
### 1.6 一个轰炸程序（由内置默认 `makeBomberDefault :499-545` 手抄，SNBT）
```
prog:{n:[
 {id:0,k:0b,x:8,y:80,n:18,a:-1,a0:0,a1:0,av:0.0f},
 {id:18,k:41b,x:140,y:80,n:21,a:-1,a0:0,a1:0,av:48.0f,tn:1,t0:48.0f},
 {id:21,k:43b,x:860,y:80,n:17,a:-1,a0:7,a1:0,av:7.0f,tn:1,t0:7.0f},
 {id:17,k:39b,x:1380,y:80,n:3,a:-1,a0:1,a1:0,av:0.0f,tn:12,t0:2.0f,t1:40.0f,t2:40.0f,t3:1.0f,t4:80.0f,t5:1600.0f,t6:1.0f,t7:1.0f,t8:1.0f,t9:1.0f,t10:1.0f,t11:1.0f},
 {id:3,k:8b,x:1560,y:72,n:13,a:8,a0:0,a1:0,av:0.0f},
 {id:13,k:22b,x:2420,y:260,n:-1,a:-1,a0:0,a1:10,av:5.0f},
 {id:8,k:7b,x:1560,y:160,n:-1,a:-1,a0:0,a1:0,av:0.0f}]}
```
读法：起点 → 速度 48 → 武器 7（小航弹）→ 策略难度 2 → 有弹？是 → `FIRE_CLOSE`（10 拍一发）；否 → 返航。它没有 `IF_GUN/NEAR/CLOSE`，有 CFG 与 `FIRE_CLOSE`，所以判成轰炸机。
### 1.7 怎么编辑
游戏内右键 DS 控制台或 BVR 脑方块 → 库界面 → 编辑器 → 保存走 `DsPolicySavePacket`（`deadlystrike/DsConsoleOps.java:98-129`）；要求 24 格内、同船或远程授权（`:299-321`）。通道 `radaraddon:ds_policy` 协议 11。**没有斜杠命令**。注意：随 jar 的蓝图 NBT 里没有 `prog`，TAOV 存蓝图时是否保留 `prog/pol` 未证（第 7 章）。

## 2 船策略 `pol`
NBT 键 `diff lock cd salvo min max rack ord aam sam agm nose`（`DsEngagePolicy.java:62-77`）。无覆盖时默认 `fromDifficulty(2)` + "有目标就打"程序（`DsPolicyStore.java:30-36`）。`salvo` 是**一船一次打几个槽**，不是几船一起。非空战脑的控制台只在没有空战脑的船上推送（`DsConsoleOps.java:147-150`）。

## 3 V2 脑资产 + 旧图
```
schema=2
id=enemy_fox2_pair
rev=1
name=双机格斗
kind=brain
hull=<工坊填>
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
par=m4|graph|1,START,2,0,0;2,IF_INBOUND,3,5,0;3,CHAFF,4,0,0;4,TURN_BEAM,9,0,70;5,IF_RANGE_LT,6,7,300;6,FIRE_GUN,9,0,0;7,IF_RANGE_LT,8,9,800;8,FIRE_CLOSE,9,0,1;9,ENGAGE,2,0,0
order=m3,m1,m4,m2
```
- 格式 `v2/DsAssetCodec.java:16-58`；未知键整份无效；最多 32 实例、262144 字符。模块表 `v2/DsModuleDefinition.java:42-55`。
- 旧图文本 `id,KIND,next,alt,arg[,arg0,arg1];…`（`v2/DsLegacyGraph.java:16-56`）。可用条件 `IF_TARGET IF_AMMO/IF_ROUNDS IF_INBOUND IF_GUN IF_NOSE IF_NEAR/IF_CLOSE/IF_RANGE_LT(默认 80) IF_RANGE_GT IF_ALT_LT IF_ALT_GT IF_AGM_LOCK IF_FC_LOCK`，其余 IF 按假（`:123-140`）；动作 `FIRE_GUN FIRE_CLOSE(arg≥2 投弹/0<arg<2 近距弹) FIRE_FAR(有 AGM 或旋翼→AGM) TAIL_GUN CHAFF HOLD RTB DEFEND ENGAGE FACE SEPARATE TURN_* CLIMB* DIVE* SPEED_* WAIT COOLDOWN`（`:256-276`）；`IF` 永远走 `alt`；每拍 256 步，回到走过的节点就停。
- 资源：`LOCOMOTION` 每拍一个持有者；武器各占 `WEAPON:*`（`v2/DsBrainRuntime.java:350-365`）；`order=` 决定同优先级先后。
- **真相**：转弯度数、爬升秒数只影响占用拍数，不改航迹（提案没有参数字段，`v2/DsActionProposal.java:7-15`）。

## 4 积木 B1（J0 后生效；今天离线测）
- 语法：首行 `B1`，每个 `[...]` 一串，块 `(type#id key=value :slot (cond) :slot [stmts])`；字符只许 `a-z A-Z 0-9 _ . - # = : ()[]`（`v2/blocks/DsBlockCodec.java:9-13, 96-119`）。
- 事件帽 `on_tick(30) on_air_target(60) on_ground_target(40) on_threat(90)`；控制 `if if_else repeat_until wait(sec) stop`；判断 `has_air_target has_ground_target missile_inbound gun_ready nose_on_target fc_lock agm_lock bomb_commit release_point range_lt/gt(dist 1–4000) alt_lt/gt(alt) var_gt/lt(var,value) and or not`；记忆 `set_var change_var`；机动 `fly_to_target(target=AIR|GROUND) turn(dir,deg) climb(sec) dive(sec) speed(mode) face(target) separate defend engage rtb loiter`；武器 `nose_gun heli_gun tail_gun aam_close aam_far agm bomb flare`（`v2/blocks/DsBlockCatalog.java`）。
- 三值逻辑：不知道不成立，`not(不知道)` 仍不知道；`gun_ready` 今天永远不知道（快照 `noseAmmo=MIN_VALUE`）。
- 预算：每串每拍 256 步、每脑 2048，起始串轮转，循环体每拍一轮；被拒的动作回滚本拍记忆（`v2/blocks/DsBlockVm.java`）。
- 离线测：`python tools/ai/test_ds_blocks.py` 的 `Sense` 桩逐拍喂标志/数值，断言 `DsBlockEmit`（`:167-179`）。我用同一编译器验证过 `examples/*.blk` 全部解码通过。
- 新块（PL-006 立卡前不存在）：`wingman_engaged cover_wingman in_salvo_window wait_salvo open_window torpedo torpedo_envelope arm pgm fan_bearing_ok rwr_fcr rwr_search rwr_in_cone face_rwr on_mine_line fly_to_line mine_drop mines_empty`。
