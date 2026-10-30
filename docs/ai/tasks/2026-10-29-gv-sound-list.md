# GV 地面 AI 坦克音效需求表（只列需求，不改代码）

- 来源：用户 10-29："AI坦克敌人是需要音效的 正好你找对应agent列个表需要什么音效"；"关于履带和引擎的音效我们的履带会自带"。主会话 10-29 转交 GV-4 会话顺手整理。
- 盘点基线：`feat/gv4-tactics@76a82f88`；`assets/radaraddon/sounds.json` 136 个事件；履带声 `client/TrackDriveFx + TrackLoopSound + TrackDriveState`（TR-4/5）；损伤声 `vehicle/wheel/TrackDamageFx`；CBC 炮声 `client/effect/CannonSoundHandler`；旧静态 T-72 `campaign/CampaignVehicleBlockEntity:210`（开火播 `minecraft:entity.generic.explode` 3.0 / 0.6）；TK-005 转台组装 `create:contraption_assemble`。
- 状态：需求表，待用户拍板后由音效 / 客户端卡实现（建议随 GV-5 接入卡一起，事件 id 按下表先占）。

## 0 履带系统自带的声音（GV 不处理）
发动机循环（转速 → 音调、负荷 → 音量）、履带哗啦声（车速）、换档"咔"（`nuke_fall_tick` 0.5 / 0.55 代用）、升档排气烟、原地转向摩擦、中弹金属声 / 崩断声 / 甩履带 / 修理敲击（`TrackDamageFx`：`turret_hurt`、`warium_bounce/crack1-3`、Create 扳手声）——**全部履带系统自带，AI 坦克不另做、不另播**。

已核：这些声不依赖 Create 转速。`TrackBlockEntity.syncGearbox()` 读的是物理侧 `VsWheelInducer.gearboxState()`（`TrackGearbox` 按履带目标地速自动换档，GV-1 驱动覆盖直接给目标地速，GV-3 蓝图本就没有 Create 传动），客户端 `TrackDriveFx` 对 **64 格内任何履带车**（不只玩家坐的）起循环声，判据 `speed > 0.3 || load > 0.02 || engine > IDLE + 0.02`。两点注意：
1. AI 车怠速停着时 engine 恰为 IDLE（0.25），300 tick 后发动机循环停——与玩家车一致，可接受；若要"远处听见坦克在怠速"，履带侧把 AI 覆盖存在时的判据放宽即可（履带卡的事，这里只记）。
2. 听距 64 格是硬编码（`SOUND_RANGE`），8 车同场最多 16 路循环（见第 3 段）。

## 1 需求表（履带系统之外）
| 序号 | 事件 id | 触发点 | 循环/单次 | 听距 | 音量 / 音高随什么变 | 复用或新做 | 新做规格 | 优先级 |
|---|---|---|---|---|---|---|---|---|
| 1 | `radaraddon:gv.cannon_fire` | `GroundGunnery.fire()` 成功（GV-3 真 CBC 弹，炮口点） | 单次 | 近 160 / 远 1500（远用 `_far`） | 距离分近远两档；音高 ±5% 随机 | **复用** CBC 自带开火声（`CannonSoundHandler` 监听 `createbigcannons` 弹实体生成就播，AI 炮同样触发）+ 远处 `radaraddon:new_cannonfire_far` | 若实机听感是"舰炮"，新做 1 条 125 mm 坦克炮近声（1.2 s、单声道 ogg、3 变体，参考 T-72 2A46 实弹：尖锐爆鸣 + 低频压力波）| P0 |
| 2 | `radaraddon:gv.cannon_fire_far` | 同上，听者 > 160 格 | 单次 | 1500 | 音量随距离 1/r，> 800 只剩低频闷响 | 复用 `new_cannonfire_far` | — | P0 |
| 3 | `radaraddon:gv.turret_traverse` | `GroundGunnery.send()` 方位命令与当前差 > 2°（炮塔在转）；`GroundTurretMount`/TEL 伺服转动中 | 循环 | 40 | 音量随转速（24°/s 满、< 3°/s 停）；音高固定 | **新做** | 液压/电机转塔嗡声 2.0 s 无缝循环、单声道、1 变体；参考 T-72 电液转塔 | P1 |
| 4 | `radaraddon:gv.gun_elevate` | 俯仰命令变化 > 1°（CBC 炮座俯仰，GV-3 限速 6°/s） | 循环（短） | 30 | 音量随俯仰速度 | 新做（可与 3 共用同一循环、不同音高 1.3×） | 0.8 s 循环 | P2 |
| 5 | `radaraddon:gv.reload_ram` | `GroundGunnery.reload()` 第一次 `insert(false)`（弹进膛，开火后 1 s） | 单次 | 24 | 固定；车内听者音量 ×1.5 | **新做** | 自动装弹机推弹 "咔-嗒-哐" 1.0 s、2 变体 | P1 |
| 6 | `radaraddon:gv.reload_done` | `loaded()` 由 false 变 true（药筒入膛 + 7.5 s 到） | 单次 | 16 | 固定 | 新做（或复用 Create `AllSoundEvents.DEPOT_PLOP` 代用） | 闩闭合 0.4 s、1 变体 | P2 |
| 7 | `radaraddon:gv.hit_armor` | 本车被穿甲弹击中未穿（TR-4 `TrackDamage` 之外的车体命中；GV-5 伤害钩子） | 单次 | 120 | 音量随弹速 / 口径 | **复用** `radaraddon:turret_damage`（`pao_ta_shou_ji_yin_xiao_.ogg`）；跳弹复用 `warium_bounce` | 若要区分"跳弹 / 击穿"，新做击穿 1 条 0.6 s、2 变体（金属撕裂 + 内部回响） | P1 |
| 8 | `radaraddon:gv.track_broken` | 断履带（`TrackDamageFx`） | 单次 | 80 | — | **履带系统自带** | — | — |
| 9 | `radaraddon:gv.core_destroyed` | `GroundCoreBlockEntity.setRemoved`（核心被打掉 → `GroundPilots.coreBroken` 驻车） | 单次 | 160 | 固定 | 复用 `radaraddon:explode_far_sound` + 近处 `shell_explode` | 可选新做 "引擎熄火 + 金属吱嘎" 2 s | P1 |
| 10 | `radaraddon:gv.ammo_cookoff` | 殉爆（弹药架被击穿；GV-5 残骸化时） | 单次（可拖 3–5 s） | 400 / 远 2000 | 距离分近远 | **复用** `radaraddon:shell_rack_explode`（面包 `ShellrackexplodeProcedure` 同一声）+ 远 `explode_far_sound2-5` 随机 | — | P0 |
| 11 | `radaraddon:gv.wreck_burn` | 残骸燃烧循环（殉爆后 60–120 s） | 循环 | 48 | 音量随时间衰减 | 复用原版 `block.fire.ambient`（或面包燃烧声） | — | P2 |
| 12 | `radaraddon:gv.contact` | `GroundPlanner.selectTarget` 首次选中目标（`event("target …")`）/ 模式进入 ENGAGE | 单次 | 玩家侧 UI 声（非 3D）或 32 格 3D | 固定 | **新做** | 车内无线电短促 "发现目标" 俄语喊话 1.5 s、3 变体，单声道，低保真电台滤波；给玩家的提示是"坦克看见你了" | P1 |
| 13 | `radaraddon:gv.command_fire` | 第一发开火前 0.5 s（`ready()` 刚成立） | 单次 | 32 | 固定 | 新做（可与 12 同组） | 俄语 "开火" 0.8 s、2 变体 | P2 |
| 14 | `radaraddon:gv.scoot` | `GroundMode` 进入 SCOOT / FLANK（起步换位） | 单次 | 32 | 固定 | 新做 | 无线电 "换位 / 包抄" 1.2 s、2 变体 | P2 |
| 15 | `radaraddon:gv.search` | 进入 SEARCH（丢失目标） | 单次 | 32 | 固定 | 新做 | 无线电 "目标丢失、搜索" 1.5 s、1 变体 | P2 |
| 16 | `radaraddon:gv.hold` | 进入 HOLD（断履带死战） | 单次 | 32 | 固定 | 新做 | 无线电 "履带断了、原地死战" 1.5 s、1 变体 | P2 |
| 17 | `radaraddon:gv.engine_idle_far` | 远处听见 AI 坦克怠速 / 行驶（> 64 格） | 循环 | 64–256 | 音量随距离、车速 | 可选：复用 `engine_loop` 低通版 | 若做：`engine_loop` 远场变体 1 条 | P2 |
| 18 | `radaraddon:gv.shell_flyby` | AI 炮弹经过玩家 ≤ 6 格 | 单次 | 6 | 音高随相对速度 | **复用** `radaraddon:bullet_flyby` | — | P1 |
| 19 | `radaraddon:gv.shell_impact` | AI 炮弹落地 / 命中（CBC 自带爆炸声） | 单次 | 按 CBC | — | CBC 自带 | — | — |

说明
- 1/2/10/18/19 已有声音，第一版（P0）零新资源即可上线；P1 新做 4 条（转塔循环、推弹、击穿、发现目标喊话）；P2 可延后。
- 所有新做：单声道 `.ogg`（Vorbis q4–q6，44.1 kHz），事件注册进 `sounds.json` + `ModSounds`（`radaraddon:gv.*` 前缀），`subtitle` 键进 `lang`，面包 ATTRIBUTION 按 `sounds/ATTRIBUTION.txt` 规矩。
- 3D 声的发声点：炮类取炮口（`GroundGunnery` 的 spawn 点），转塔取耳轴，车体类取船心（`VsPhysics.worldPos`），都是世界坐标（TK-001：不许用船坞坐标）。

## 2 触发层与线程
- 服务端触发（`level.playSound(null, …)` 广播）：1/2/5/6/7/9/10/12–16，都在主线程的 `GroundGunnery.tick/fire`、`GroundPlanner` 事件、GV-5 伤害钩子里，物理线程零新增。
- 客户端循环（像 `TrackLoopSound` 那样 `AbstractTickableSoundInstance`）：3/4/11/17，按同步到客户端的转台角度（TK-005 已同步 TEL 角度）与残骸状态驱动，不要为声音加新的网络包；转塔是否在转由客户端自己按角度差判。

## 3 声道预算与距离剔除（8 车同场）
- 每车同时最多 **3 路循环**：履带发动机 + 履带哗啦（自带 2 路）+ 转塔（1 路）；俯仰循环与转塔共用一路（二选一，转塔优先）。8 车 = 24 路循环上限，MC 声道池 ~247（`maxSounds`）够用，但要避免 8 车同时 `playSound` 单次声叠加爆音：开火单次声每车最短间隔 7.5 s（装填），天然错开。
- 距离剔除：循环声 > 64 格不起（沿用 `TrackDriveFx.SOUND_RANGE`）；转塔循环 > 40 格不起；无线电提示类只给 32 格内或被瞄准的玩家（12 建议只对目标玩家播，像 `rwr_warn` 的做法）；> 160 格只播开火远声与殉爆远声，其余全部静音；> 1500 格什么都不播。
- 同一玩家周围按距离排序，最近 4 辆车才起循环声（其余只播单次声），避免 8 车围攻时 24 路循环。
- 单次声合并：同一 tick 内 ≥ 3 辆车开火只播最近 2 辆的近声 + 1 条远声。

## 4 待用户定
- 无线电喊话用俄语还是中文 / 英语；要不要给玩家一侧"被瞄准"提示（像 RWR 告警）——真实性 vs 可玩性。
- 125 mm 炮声要不要独立于舰炮 / CBC 默认声。
