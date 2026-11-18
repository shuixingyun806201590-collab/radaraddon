"""GV-4 感知 + 战术对局台回归门（PL-007 L5/L6）。

编译 GV-INT 真车闭环的全部纯类（车轮求解器 / GV-1 驾驶员 / GV-2 寻路 / 适配层）+ GV-3 火控纯类（Vec3 替身）+ `ai/ground/tac/*`
+ GV-2 替身场景库 + GV-1 / GV-INT 台架 + tools/ai/ground/GroundTacBench.java，然后：
  1. unit：弹道射程表、粗判视线、射线配额、车体掩蔽几何、路网路点、排内共享、误伤走廊 的单元检查（全部为 1）；
  2. scenarios：单车 / 2 车 / 4 车 vs 静止 / 移动 / 躲掩体 / 在车里 / 低空直升机 / 豁免 的玩家：发现时间、首发时间、命中率、
     被遮挡不开火、车体掩蔽使用率、换位次数、包抄张角、原地死战、搜索最后位置、无误伤友军、每车预算；
  3. mutants：战术层改坏一处（去视线闸 / 去误伤走廊 / 不换位 / 不要掩蔽 / 不限射程 / 不包抄 / 不管直升机高度 / 丢失不搜索），对应门必须失败。
Run: python tools/ai/test_ground_tac.py [--verbose] [--no-mutants] [--only=a,b] [--replay=DIR]
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / "src/main/java/com/yourname/radaraddon"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_ground_ai as gv1  # noqa: E402
import test_ground_chain as chain  # noqa: E402
import test_ground_gunnery as gv3  # noqa: E402

TAC = SRC / "ai/ground/tac"
GUN = SRC / "ai/ground/gun"
FC = SRC / "firecontrol"
BENCH = REPO / "tools/ai/ground/GroundTacBench.java"
REPLAYS = REPO / "docs/ai/assets/ground_nav/replays"

SINGLE = ["tac_still_1", "tac_moving_1", "tac_cover_1", "tac_vehicle_1", "tac_hulldown", "tac_scoot", "tac_lost_search", "tac_immobile", "tac_highground", "tac_heli_low"]
# GV-11 crew: track repair (with / without a gun on it), break contact (with / without smoke)
CREW = ["tac_repair", "tac_smoke_repair", "tac_repair_underfire", "tac_break", "tac_break_dry", "tac_enemy_smoke", "tac_angle", "tac_reverse"]
# GV-11 (user 11-02): MC terrain rises in 1 m block steps
BLOCKY = ["tac_hulldown_blocky", "tac_highground_blocky"]
# GV-12 (user 11-03 "巷战里主动性很低，不肯主动出击，喜欢爬窝"): a town of 12 m streets between 10 m blocks
URBAN = ["tac_urban", "tac_urban_j3", "tac_urban_duel", "tac_urban_foot", "tac_urban_corner", "tac_urban_narrow", "tac_urban_crush"]
# GV-21 shared vision (user 11-12 "步兵和坦克ai共享视野"): a soldier reports a player crossing the tank's street; the same without the reports
SHARED = ["tac_shared_cross", "tac_shared_cross_off"]
# GV-21 (user 11-13 "打墙压制和并列机枪"): a man walks behind a wall - HE into the wall
SUPPRESS = ["tac_suppress"]
# GV-21 P3 (user 11-14 "坦克之间的协同"): a platoon of three against three still gunners (open; the town, the reports repeated every 30 s)
TEAM = ["grp3v3_open_s1", "grp3v3_urban_s1", "grp3v3_urban_s2", "grp3v3_urban_s4"]
# GV-21 P4: the town 3v3 against three gunners is judged on all nine seeds (P3 gated seed 1 alone; the P4 nav fixes turned it from a
# win into a time-out and s2 / s6 from a loss / time-out into wins - one seed flips with unrelated changes). P3 baseline 7-0-2, P4 8-0-1
URBAN9 = [f"grp3v3_urban_s{s}" for s in range(1, 10)]
URBAN9_WINS = 7
# GV-13 duels against a hull that dies after 4 hits (normal: 4 s reload / 4 hits kill us; hard: 3 s / 3 hits), three gunner seeds each
DUEL = [f"tac_duel_{k}_s{s}" for k in ("open", "ridge", "urban") for s in (1, 2, 3)]
HARD = [f"tac_hard_{k}_s{s}" for k in ("open", "ridge", "urban") for s in (1, 2, 3)]
# GV-20: the hard urban duel in 10 m streets (the GV-12 town's effective width before the one-sided cliff rule): where a hit tank's scoot
# finds no nearby spot and falls back to the approach search (GV-18 mutant)
HARD10 = [f"tac_hard_urban10_s{s}" for s in (1, 2, 3)]
# GV-14 (user 11-03 "给他做视觉系统，难度只做最高"): no intel, only what the crew sees and hears
VISION = ["vis_front", "vis_behind", "vis_behind_fire", "vis_bush", "vis_open30", "vis_engine"]
# GV-15 (user 11-03 "步战车 … 重型机炮武器站 … 导弹和机炮"): the IFV with the heavy RCWS
IFV = ["ifv_foot", "ifv_runner", "ifv_vehicle"] + [f"ifv_duel_s{s}" for s in (1, 2, 3)]
# GV-18 AI vs AI (open, ridge, town; seeds 1..3)
MIRROR = [f"mir_{d}_s{s}" for d in ("open", "ridge", "urban") for s in (1, 2, 3)]
MIRROR += ["mir_urban_s5"]   # GV-20: both hulls at 25 % in the town (hurtHideMax)
# GV-7: the same fights from deterministic ±0.3 m start jitters (the bench is chaotic; before GV-7 these seeds collided / parked blind)
MARCH_J = ["tac_platoon4_march_j1", "tac_platoon4_march_j5", "tac_platoon4_march_j10"]
SHOOTING = SINGLE + ["tac_platoon2_flank", "tac_platoon4_march", "tac_platoon2_lane"] + MARCH_J + ["tac_cover_1_j4"] + URBAN + DUEL + HARD + HARD10 + ["vis_front", "vis_behind_fire", "vis_open30", "vis_engine"] + IFV
ALL = SHOOTING + ["tac_exempt", "tac_heli_high", "vis_behind", "vis_bush"] + CREW + BLOCKY + SHARED + SUPPRESS + TEAM
# GV-20 (user 11-05 "野外道路遭遇 / 城镇遭遇 / 首都遭遇"): the GV-13 enemy tank on worlds the real generators built (-Dgw.dir); the IFV on the
# truss bridge (stuck at its west viaduct: the generator's unlaid deck at the east joint) is an open item (card section 5)
W_ENC = [f"wenc_{b}{v}" for b in ("bridge", "tunnel", "truss", "town", "capital") for v in ("", "_ifv")
         if not (b == "truss" and v)]
W_ENC_OPEN = ["wenc_truss_ifv"]
GW_DIR = None
GATES = [
    ("wenc_capital", "navStuck", "<=", 3, "GV-21 P4 首都遭遇不卡死（路灯在右前、楼在后、离路线 56° 低于 60° 原地转向线：每条弧线都擦角，原地等 100 s，旧 15 次卡住）"),
    ("wenc_town", "lostIdleMax", "<=", 1.0, "GV-21 城镇遭遇不在看不见处干等（已装填、3 s 内看见过、站着不动 ≤ 1 s；山城俯角：换到炮够得着的位置）"),
    ("grp3v3_urban_s1", "wreckSearch", "<=", 2.0, "GV-21 P3 击毁共享：僚车不去搜 / 接近已被击毁的目标（旧 4.3 车·秒）"),
    ("grp3v3_urban_s2", "wreckSearch", "<=", 2.0, "GV-21 P3 击毁共享：同上（旧 19.3 车·秒）"),
    ("grp3v3_urban_s4", "wreckSearch", "<=", 2.0, "GV-21 P3 烟里打掉的也算击毁（旧 74.7 车·秒：开炮那辆的航迹被友车坐标盖成共享、烟里击毁不认）"),
    ("grp3v3_open_s1", "grpWin", ">=", 1, "GV-21 P3 三车对三个固定炮手（开阔地）打赢"),
    ("grp3v3_urban_s1", "yieldMax", "<=", 10.0, "GV-21 P4 僚车不给停在街上掩蔽的车长一直让路（让 6 s 后按挡路处理、绕行；旧 27 s）"),
    ("grp3v3_urban_s6", "yieldMax", "<=", 10.0, "GV-21 P4 同上（旧 13.8 s、超时平局）"),
    ("tm3_open_s1", "blindShots", "<=", 0, "GV-21 P3 AI 对 AI：友车报告来的目标不朝烟里打（只打自己看着进烟的）"),
    ("tac_suppress", "suppressShots", ">=", 1, "GV-21 打墙压制：刚躲到墙后的人，向他藏身的墙打高爆弹（只打亲眼看见、刚消失的）"),
    ("tac_still_1", "coaxHits", ">=", 5, "GV-21 并列机枪：300 m 外的人身上至少中 5 发"),
    ("tac_still_1", "coaxFirstT", "<=", 1.5, "GV-21 并列机枪：发现后 1.5 s 内开火（比主炮早）"),
    ("tac_vehicle_1", "coaxRounds", "<=", 0, "GV-21 并列机枪不打车"),
    ("tac_duel_open_s1", "coaxRounds", "<=", 0, "GV-21 并列机枪不打坦克"),
    ("tac_cover_1", "hits", ">=", 3, "GV-21 压迫：搜到墙后的人在射程内看得见就先打（不掉头去 60 m 外的射击位；之前 1 发）"),
    ("tac_shared_cross", "reactFirst", "<=", 1.0, "GV-21 共享视野：步兵报告过的玩家一露面 1 s 内开炮（炮塔已转向报告位置）"),
    ("tac_shared_cross", "hits", ">=", 3, "GV-21 共享视野：横穿路口的 8 s 里至少打中 3 发（无报告时 2 发）"),
    ("tac_shared_cross", "firstEngageT", "<=", 5.0, "GV-21 共享视野：收到报告就进入交战（无报告时巡逻撞上才打）"),
    *[(s, "blockedShots", "<=", 0, "被视线遮挡时不开火（开火瞬间真实地形视线必须通）") for s in ALL],
    *[(s, "friendlyHits", "<=", 0, "无误伤友军（炮弹不穿过友车盒）") for s in ALL],
    *[(s, "outOfReach", "<=", 0, "不向射程外（+14° 弹道表 + 10 m）开火") for s in ALL],
    *[(s, "flip", "<=", 0, "翻车 0") for s in ALL],
    *[(s, "tacMsAvg", "<=", 0.15, "感知 + 战术每车每拍平均 ≤ 0.15 ms") for s in ALL],
    *[(s, "exemptTracked", "<=", 0, "豁免玩家从不进入记忆") for s in ALL],
    *[(s, "blindShots", "<=", 0, "GV-14：只对亲眼看见过的目标开炮（听到 / 报告的位置不开炮）") for s in ALL],
    *[(s, "staleShots", "<=", 0, "GV-18：不往一秒多没有定位的目标开炮（烟里的只在刚进烟时打）") for s in ALL],
    *[(s, "shots", ">=", 1, "至少开火一次") for s in SHOOTING],
    ("tac_still_1", "detectT", "<=", 1.0, "静止步行玩家 300 m：发现 ≤ 1 s"),
    ("tac_still_1", "firstShotT", "<=", 15.0, "首发 ≤ 15 s（含转炮塔 / 进射击位）"),
    ("tac_still_1", "hitRate", ">=", 0.5, "静止目标命中率 ≥ 50%"),
    ("tac_still_1", "minShotRange", ">=", 60.0, "不在 60 m 内开火"),
    ("tac_moving_1", "firstShotT", "<=", 20.0, "5 m/s 横穿步行玩家：首发 ≤ 20 s"),
    ("tac_moving_1", "hitRate", ">=", 0.3, "移动步行目标命中率 ≥ 30%"),
    ("tac_cover_1", "firstShotT", "<=", 100.0, "墙后目标：换到有视线的位置后 100 s 内开火"),
    ("tac_cover_1", "hits", ">=", 1, "墙后目标最终被命中 ≥ 1"),
    ("tac_vehicle_1", "firstShotT", "<=", 20.0, "在车里的玩家 8 m/s：首发 ≤ 20 s"),
    ("tac_vehicle_1", "hitRate", ">=", 0.3, "移动车辆命中率 ≥ 30%"),
    ("tac_hulldown", "hullDownEvent", ">=", 1, "山脊前选到车体掩蔽射击位"),
    ("tac_hulldown", "hullDownFrac", ">=", 0.5, "交战时间 ≥ 50% 处于车体掩蔽位"),
    ("tac_hulldown", "hits", ">=", 1, "掩蔽位能打中"),
    ("tac_scoot", "scoots", ">=", 2, "打 3 发换位：110 s 内换位 ≥ 2 次"),
    ("tac_scoot", "shots", ">=", 6, "换位后继续射击（≥ 6 发）"),
    ("tac_lost_search", "searchT", ">=", 0, "目标消失后进入搜索"),
    ("tac_lost_search", "searchReached", ">=", 1, "开到最后已知位置 25 m 内"),
    ("tac_lost_search", "giveUpT", ">=", 0, "搜索超时后放弃、回巡逻"),
    ("tac_immobile", "holdT", ">=", 0, "断履带 → 原地死战"),
    ("tac_immobile", "holdT", "<=", 14.0, "断履带 2 s 内进入死战"),
    ("tac_immobile", "shotsAfterHold", ">=", 2, "死战中炮塔继续开火 ≥ 2 发"),
    ("tac_immobile", "holdMoved", "<=", 6.0, "死战中车体不再被驱动（位移 ≤ 6 m）"),
    ("tac_highground", "yAtFirstShot", ">=", 70.0, "420 m 外目标：抢到高地（首发时车高 ≥ 地面 + 6 m）再开火"),
    ("tac_highground", "firstShotT", "<=", 90.0, "高地延伸射程：90 s 内开火"),
    ("tac_heli_low", "heliTracked", ">=", 1, "30 m 低空直升机被跟踪"),
    ("tac_heli_high", "heliTracked", "<=", 0, "120 m 直升机不是坦克目标"),
    ("tac_heli_high", "shots", "<=", 0, "对高空目标不开火"),
    ("tac_exempt", "tracked", "<=", 0, "豁免玩家不进入记忆"),
    ("tac_exempt", "shots", "<=", 0, "对豁免玩家不开火"),
    ("tac_exempt", "endMode", "<=", 1, "无目标时巡逻（PATROL=1）"),
    ("tac_platoon2_flank", "flankSpread", ">=", 40.0, "静止目标、排 ≥ 2 车：两车从目标看的方位张角 ≥ 40°"),
    ("tac_platoon2_flank", "shooters", ">=", 2, "两车都开火"),
    *[(s, "vehOverlap", "<=", 0, "车体盒从不重叠（GroundNavMath.boxesOverlap，每拍）") for s in ("tac_platoon2_flank", "tac_platoon2_lane", "tac_platoon4_march")],
    ("tac_platoon2_flank", "vehGapEnd", ">=", 9.0, "两车不互撞"),
    ("tac_platoon4_march", "marchDone", ">=", 0, "行军沿路网路点"),
    ("tac_platoon4_march", "shooters", ">=", 3, "4 车行军遇敌：≥ 3 车开火"),
    ("tac_platoon4_march", "vehGapMin", ">=", 6.0, "4 车全程中心距 ≥ 6 m（5 m 宽车并排不贴）"),
    ("tac_platoon2_lane", "laneRefusals", ">=", 1, "友车在射击走廊内时拒绝开火 ≥ 1 次"),
    *[(s, "vehOverlap", "<=", 0, "GV-7 起点抖动 ±0.3 m：车体盒从不重叠") for s in MARCH_J],
    *[(s, "vehGapMin", ">=", 6.0, "GV-7 起点抖动 ±0.3 m：4 车全程中心距 ≥ 6 m") for s in MARCH_J],
    *[(s, "shooters", ">=", 3, "GV-7 起点抖动 ±0.3 m：≥ 3 车开火") for s in MARCH_J],
    ("tac_cover_1_j4", "firstShotT", "<=", 100.0, "GV-7 起点抖动 ±0.3 m：墙后目标 100 s 内开火"),
    ("tac_cover_1_j4", "hits", ">=", 1, "GV-7 起点抖动 ±0.3 m：墙后目标最终被命中 ≥ 1"),
    # GV-11 乘员：抢修 / 打烟 / 脱离接触 / 避开危险区
    ("tac_immobile", "repairs", "<=", 0, "修不了的车不假装修好（canRepair=false → 原地死战）"),
    ("tac_immobile", "smokes", "<=", 0, "修不了、没挨打的车不自己放烟挡自己的炮"),
    *[(s, "shots", ">=", 1, "1 m 台阶地形：照样开火") for s in BLOCKY],
    ("tac_hulldown_blocky", "hits", ">=", 1, "台阶山脊前能打中"),
    ("tac_highground_blocky", "yAtFirstShot", ">=", 70.0, "15 m 台阶山：抢到高地再开火"),
    ("tac_highground_blocky", "firstShotT", ">=", 0.0, "台阶山：必须开火"),
    ("tac_highground_blocky", "firstShotT", "<=", 30.0, "台阶山 30 s 内开火（±2 格坡度把 21° 台阶读成 27°，卡在台阶上 79 s）"),
    ("tac_repair", "repairT", ">=", 0, "断履带 → 抢修 → 修好"),
    ("tac_repair", "repairDur", ">=", 14.0, "抢修要干满 repairTicks（15 s），不是瞬间修好"),
    ("tac_repair", "repairDur", "<=", 20.0, "没人打扰时 20 s 内修好"),
    ("tac_repair", "mobileEnd", ">=", 1, "修好后车能动（immobile 清掉）"),
    ("tac_repair", "shotsAfterRepair", ">=", 1, "修好后接着打"),
    ("tac_smoke_repair", "smokes", ">=", 1, "被看着修车：先放烟"),
    ("tac_smoke_repair", "firstSmokeT", "<=", 13.0, "断履带 1 s 内放烟"),
    ("tac_smoke_repair", "repairT", ">=", 0, "烟幕下修好履带（无烟时每次挨打都打断抢修）"),
    ("tac_smoke_repair", "repairDur", "<=", 25.0, "挨打后等 5 s 安静 + 15 s 抢修：25 s 内修好"),
    ("tac_smoke_repair", "hitsInRepair", "<=", 1, "烟幕挡住敌炮：抢修中挨打 ≤ 1"),
    ("tac_smoke_repair", "deadT", "<=", -1, "活到最后"),
    ("tac_repair_underfire", "repairT", "<=", -1, "没烟、敌炮每 2.5 s 一发：挨打就停工，修不成"),
    ("tac_repair_underfire", "deadT", "<=", -1, "原地还击活到最后"),
    ("tac_break", "breakT", ">=", 0, "残血挨打 → 脱离接触"),
    ("tac_break", "smokes", ">=", 1, "脱离接触时放烟"),
    ("tac_break", "coverT", ">=", 0, "退到地形掩蔽位（敌眼看不到车顶）"),
    ("tac_break", "hitsAfterCover", "<=", 0, "掩蔽位上不再挨打"),
    ("tac_break", "deadT", "<=", -1, "对射不过的敌炮（每 2 s 15%）：活到最后"),
    ("tac_break", "avoids", ">=", 1, "危险区（挨打点 / 敌车近区 / 撤退方向）交给寻路"),
    ("tac_angle", "angleMean", ">=", 20.0, "对武装车辆静止交战：车体斜置 ≥ 20°（不正对，装甲等效变厚、易跳弹）"),
    ("tac_angle", "angleMean", "<=", 40.0, "斜置 ≤ 40°（不把侧面亮出去）"),
    ("tac_angle", "shots", ">=", 2, "斜置时炮塔照打"),
    ("tac_reverse", "reverseTicks", ">=", 40, "残血脱离、掩蔽在身后 16 m 内：倒车下反斜面"),
    ("tac_reverse", "rearTicks", "<=", 10, "脱离时不把车尾转向敌炮"),
    ("tac_reverse", "coverT", ">=", 0, "倒进炮塔掩蔽位"),
    ("tac_reverse", "deadT", "<=", -1, "活到最后"),
    ("tac_enemy_smoke", "shotsScreened", ">=", 2, "敌人打烟：往烟里继续打（炮弹穿烟），不干等烟散"),
    ("tac_enemy_smoke", "hitsAfterSmoke", ">=", 3, "敌人打烟后仍命中 ≥ 3"),
    ("tac_enemy_smoke", "deadT", "<=", -1, "对射中活到最后"),
    ("tac_break_dry", "smokes", "<=", 0, "没烟可放"),
    ("tac_break_dry", "breakT", ">=", 0, "没烟也脱离接触"),
    ("tac_break_dry", "coverT", ">=", 0, "没烟：退到墙后掩蔽"),
    ("tac_break_dry", "hitsAfterCover", "<=", 0, "墙后不再挨打"),
    ("tac_break_dry", "deadT", "<=", -1, "没烟靠地形也活到最后"),
    # GV-12 measured after the hull settled on its spot (angleMean is mostly arrival headings in this hit-and-scoot duel)
    ("tac_angle", "angleSettled", ">=", 15.0, "站定后车体斜置 ≥ 15°（正对威胁的变异读 0°）"),
    ("tac_angle", "angleSettled", "<=", 40.0, "站定后斜置 ≤ 40°"),
    # GV-12 urban (before: 120 s parked behind the houses 80 m from the target, no shot)
    *[(s, "firstShotT", "<=", 70.0, "巷战：70 s 内开进有射界的街口打出第一发（11-03 前 120 s 一发未打）") for s in ["tac_urban", "tac_urban_j3", "tac_urban_duel"]],
    *[(s, "hits", ">=", 3, "巷战：命中 ≥ 3") for s in ["tac_urban", "tac_urban_j3", "tac_urban_duel", "tac_urban_foot"]],
    *[(s, "minShotRange", ">=", 40.0, "在街口打，不开进敌人那条街贴脸") for s in ["tac_urban", "tac_urban_j3", "tac_urban_duel"]],
    ("tac_urban_duel", "deadT", "<=", -1, "巷战对射活到最后"),
    ("tac_urban_foot", "firstShotT", "<=", 45.0, "侧街里的步兵：45 s 内找到那条街的射界"),
    ("tac_urban_corner", "firstShotT", "<=", 12.0, "拐角 25 m 的目标：12 s 内开火（不先开到 60 m 外；GV-14 前 20 s）"),
    ("tac_urban_corner", "hits", ">=", 2, "拐角近距命中 ≥ 2"),
    ("tac_urban_narrow", "firstShotT", "<=", 140.0, "10 m 窄街（5 m 宽车爬行）：140 s 内打到（窄街驾驶另开卡）"),
    ("tac_urban_narrow", "hits", ">=", 2, "窄街命中 ≥ 2"),
    # GV-13 (user 11-03 "履带在一定速度上能碾压一点方块清除障碍"): fences narrow the streets to 6 m, the town's edges are closed
    ("tac_urban_crush", "firstShotT", "<=", 70.0, "篱笆夹成 6 m 的街：知道履带能碾就开进去，70 s 内开火（当墙：进不了城）"),
    ("tac_urban_crush", "crushes", ">=", 1, "碾掉挡路的篱笆 / 院墙"),
    ("tac_urban_crush", "hits", ">=", 3, "碾进城后命中 ≥ 3"),
    # GV-13 duels (the hard open / ridge ones are reported, not gated: they are decided within a second or two either way)
    *[(s, "outcome", ">=", 1, "对射：先把对方打掉（4 发）") for s in DUEL],
    *[(s, "shotsAfterKill", "<=", 0, "打掉以后不再往残骸 / 烟里打") for s in DUEL + HARD],
    *[(s, "searchT", "<=", -1, "在眼前打掉的目标不去搜残骸") for s in ["tac_duel_open_s1", "tac_duel_open_s2", "tac_duel_open_s3"]],
    *[(s, "outcome", ">=", 1, "巷战对强敌：先打掉") for s in ["tac_hard_urban_s1", "tac_hard_urban_s2", "tac_hard_urban_s3"]],
    # GV-14 (user 11-03 "它老躲，打不着"): a healthy tank stays on its spot while reloading; only once hurt it backs round the corner (GV-13: ≤ 1)
    *[(s, "hitsTaken", "<=", 2, "巷战对强敌：满血不躲、受伤后装填才退到拐角：挨打 ≤ 2 且先打掉对方") for s in ["tac_hard_urban_s1", "tac_hard_urban_s2", "tac_hard_urban_s3"]],
    # GV-12 / GV-14: a scoot after a hit is driven to its spot, not stopped at first sight 25 m deeper into the enemy's street each time
    *[(s, "minShotRange", ">=", 70.0, "挨打换位开到位，不往敌人那条街里越钻越深") for s in ["tac_hard_urban_s1", "tac_hard_urban_s2", "tac_hard_urban_s3", "tac_duel_urban_s1"] + HARD10],
    # GV-20: since the nav map stopped blocking a wall's foot cell the 12 m town's duel scoots to new spots instead (10 scoots, no peek);
    # the hard enemy's seed 3 still shows the reload cover
    ("tac_hard_urban_s3", "peeks", ">=", 1, "受伤后装填时退到拐角后（GV-13 装填掩蔽，GV-14 起只在血量 < 70 % 时）"),
    ("tac_urban_crush", "crushes", "<=", 30, "GV-20 只碾挡路的篱笆（14 格），不往厚墙里撞（不管碾压速度时 50 格）"),
    *[(s, "hurtWeaves", "<=", 0, "GV-17 受伤（< weaveHp 70 %）不再绕圈机动（GV-20 起按事件计）") for s in DUEL + HARD + HARD10],
    # GV-18 (user 11-04 "对峙时间太久了 两边就纯蹲坑 … ai要学会主动出击"): two T-72s, both under the real tactics (tools/ai/tac_train.py --mirror)
    *[(s, "endT", ">=", 0, "GV-18 AI 对 AI：180 s 内分出胜负（不再两边都躲着）") for s in MIRROR],
    *[(s, "stillFrac", "<=", 0.7, "GV-18 交战中两边都站着 ≤ 70 %（红蓝威胁圈压在对方脚下时 94 %）") for s in MIRROR[:6]],
    *[(s, "quietMax", "<=", 25.0, "GV-18 最长不开炮 ≤ 25 s（受伤 25 % 永远隐蔽、看着空地等 60 s 时 33–60 s）") for s in MIRROR],
    # GV-17 (user 11-04 "T72就是感觉不喜欢移动 … 移动攻击能力还需要专门训练强化"): fight on the move, trained on 54 duels (tools/ai/tac_train.py)
    *[(s, "weaves", ">=", 1, "GV-17 车况好、看得见：打一发就绕目标换下一个射击位") for s in ["tac_duel_ridge_s1", "tac_duel_ridge_s2", "tac_duel_ridge_s3"]],
    *[(s, "fightMoveFrac", ">=", 0.6, "GV-17 交战时间里 ≥ 60 % 在动（不开行进间射击 28 %）") for s in ["tac_duel_ridge_s1", "tac_duel_ridge_s2", "tac_duel_ridge_s3"]],
    *[(s, "searchT", "<=", -1, "在眼前打掉的目标不去搜残骸") for s in ["tac_duel_ridge_s1", "tac_duel_ridge_s2", "tac_duel_ridge_s3"]],
    *[(s, "outcome", ">=", 1, "GV-17 困难山脊：开往射击位也限速、路上开炮，先打掉对方（不限速时输）") for s in ["tac_hard_ridge_s1", "tac_hard_ridge_s2"]],
    # GV-14 vision: what the crew sees and hears (the tank faces east; the vis_* hulls other than vis_front cannot drive)
    ("vis_front", "detectT", "<=", 1.0, "正前方 250 m 站着的人：炮长瞄准镜 1 s 内发现"),
    ("vis_front", "firstShotT", "<=", 5.0, "正前方：5 s 内开火"),
    ("vis_behind", "detectT", "<=", -1, "正后方 120 m 不动不出声：看不见（不再全知）"),
    ("vis_behind", "shots", "<=", 0, "看不见就不打"),
    ("vis_behind_fire", "detectT", ">=", 0.0, "背后的人开枪：必须发现"),
    ("vis_behind_fire", "detectT", "<=", 17.0, "背后的人 14.95 s 开第一枪：听到枪声 + 枪口焰，2 s 内发现"),
    ("vis_behind_fire", "firstShotT", ">=", 0.0, "背后的人开枪：必须还击"),
    ("vis_behind_fire", "firstShotT", "<=", 25.0, "炮塔转 180°（24°/s）后开火：25 s 内"),
    ("vis_open30", "detectT", "<=", 8.0, "偏 30°、200 m 站在空地：扫视 8 s 内发现"),
    ("vis_bush", "detectT", ">=", 15.0, "同一位置蹲在草丛里：至少 15 s 才发现（伪装有用）"),
    ("vis_engine", "detectT", ">=", 0.0, "背后开来的车：必须发现"),
    ("vis_engine", "detectT", "<=", 18.0, "背后开来的车：160 m 听到引擎（15 s），转头就看见"),
    ("vis_engine", "firstShotT", ">=", 0.0, "背后开来的车：必须开火"),
    ("vis_engine", "firstShotT", "<=", 26.0, "转炮塔后 26 s 内开火"),
    # GV-15 IFV: heavy RCWS — autocannon at persons (lead solved with the game's GunPodBallistics), missiles at hulls
    ("ifv_foot", "firstShotT", "<=", 5.0, "步战车对 160 m 站着的人：5 s 内机炮开火"),
    ("ifv_foot", "hits", ">=", 3, "机炮命中 ≥ 3"),
    *[(s, "missiles", "<=", 0, "对步兵不发反坦克导弹") for s in ["ifv_foot", "ifv_runner"]],
    *[(s, "missileOrderFoot", "<=", 0, "规划层从不对步兵要导弹") for s in ["ifv_foot", "ifv_runner"]],
    ("ifv_runner", "hitRate", ">=", 0.3, "120 m 横跑 5 m/s 的人：机炮算提前量，命中率 ≥ 30%"),
    ("ifv_vehicle", "missiles", ">=", 1, "对车辆发射导弹"),
    ("ifv_vehicle", "missileHits", ">=", 1, "导弹锁定车体并命中"),
    ("ifv_vehicle", "outcome", ">=", 1, "导弹 + 机炮打掉 200 m 横穿的车"),
    *[(s, "outcome", ">=", 1, "步战车对正常敌坦克（4 s 装填、4 发打死）：先打掉") for s in ["ifv_duel_s1", "ifv_duel_s2", "ifv_duel_s3"]],
    *[(s, "missileHits", ">=", 1, "对坦克用导弹（机炮打坦克 10 发才顶 1 发）") for s in ["ifv_duel_s1", "ifv_duel_s2", "ifv_duel_s3"]],
    # GV-20 真实生成器造的世界上的遭遇（野外道路：过河桥、山脊隧道、钢桁架桥；城镇；首都圆广场），T-72 与轮式步战车：开到交战位置并开火、
    # 不是半路的替代终点、不翻；胜负靠一颗种子说明不了（多种子见卡片第 5 段）
    *[(s, "firstShotT", ">=", 0.0, "GV-20 开到能打的位置并开火") for s in W_ENC],
    *[(s, "partial", "<=", 0, "GV-20 去交战位置的路不是半截（目标可达）") for s in W_ENC + W_ENC_OPEN],
    *[(s, "wallTanks", "<=", 0, "GV-20 不顶墙") for s in W_ENC],
    *[(s, "flip", "<=", 0, "GV-20 不翻") for s in W_ENC + W_ENC_OPEN],
]
# 变异：(名字, 文件, 原文, 改成, 场景, 期望失败的 (场景, 指标))
MUTANTS = [
    # GV-18 AI vs AI
    ("代价圈不分队伍（红方的威胁圈压在蓝方脚下）", "../nav/GroundNavMap.java", "if (penUntil[i] < tick || penTeam[i] != 0 && penTeam[i] != viewTeam) continue;",
     "if (penUntil[i] < tick) continue;", "mir_open_s1,mir_open_s2", [("mir_open_s1", "stillFrac"), ("mir_open_s2", "stillFrac")]),
    # GV-17 fight on the move
    ("不行进间射击", "GroundPlanner.java", "return rules.moveFire && p.hp >= rules.moveFireHp && !p.immobile",
     "return false && rules.moveFire && p.hp >= rules.moveFireHp && !p.immobile", "tac_duel_ridge_s1",
     [("tac_duel_ridge_s1", "weaves"), ("tac_duel_ridge_s1", "fightMoveFrac")]),
    ("开往射击位不限速（路上不开炮）", "GroundPlanner.java", "o.speedCap = (m.weaveTick == m.firePosTick || rules.moveFireToSpot) && m.mode",
     "o.speedCap = (m.weaveTick == m.firePosTick) && m.mode", "tac_hard_ridge_s1,tac_hard_ridge_s2",
     [("tac_hard_ridge_s1", "outcome"), ("tac_hard_ridge_s2", "outcome")]),
    ("受伤也绕圈（不退拐角）", "GroundPlanner.java", "if (p.hp < rules.weaveHp || !moveFireNow(", "if (!moveFireNow(", "tac_hard_open_s3,tac_hard_ridge_s3",
     [("tac_hard_open_s3", "hurtWeaves"), ("tac_hard_ridge_s3", "hurtWeaves")]),
    ("友车旁也绕圈", "GroundPlanner.java",
     "for (int k = 0; k < p.mates; k++) if (Math.hypot(p.mateX[k] - p.x, p.mateZ[k] - p.z) < rules.moveMateClear) return false;", "",
     "tac_platoon4_march_j1", [("unit", "weave_not_beside_mate")]),   # GV-20: no overlap in 12 jitter seeds with or without it now
    ("抢修烟幕散了才补", "GroundPlanner.java", "boolean repairRenew = p.immobile && p.canRepair && screenDying",
     "boolean repairRenew = false && p.immobile && p.canRepair && screenDying", "tac_smoke_repair",
     [("tac_smoke_repair", "repairDur"), ("tac_smoke_repair", "hitsInRepair")]),
    ("去掉视线闸（无视线也开火）", "GroundPlanner.java", "o.fire = visible && inReach && lane && gunLine;",
     "o.fire = inReach && lane;", "tac_cover_1", [("tac_cover_1", "blockedShots")]),
    ("去掉误伤走廊", "GroundPlanner.java", "if (along > 0.0 && along < d && side < rules.fratricideLane) return false;", "", "tac_platoon2_lane",
     [("tac_platoon2_lane", "laneRefusals"), ("tac_platoon2_lane", "friendlyHits")]),
    ("不换位", "GroundPlanner.java", "boolean scoot = m.hasFirePos() && m.shotsAtPos >= rules.scootShots;", "boolean scoot = false;", "tac_scoot",
     [("tac_scoot", "scoots")]),
    ("不要车体掩蔽", "GroundFirePos.java", "double score = (hullDown ? rules.hullDownBonus : 0.0)", "double score = 0.0", "tac_hulldown",
     [("tac_hulldown", "hullDownFrac"), ("tac_hulldown", "hullDownEvent")]),
    ("射程表不随高差变（高地不延伸射程）", "GroundBallistics.java", "double d = Math.max(DH_MIN, Math.min(DH_MAX, dh)) - DH_MIN;", "double d = 0.0 - DH_MIN;",
     "tac_highground", [("tac_highground", "yAtFirstShot"), ("tac_highground", "firstShotT")]),
    ("不包抄", "GroundPlanner.java", "&& net.engagedBy(t.id, member) >= 1 && !flankBanned) {", "&& false) {", "tac_platoon2_flank", [("tac_platoon2_flank", "flankSpread")]),
    ("不管直升机高度", "GroundSense.java", "return !(o.kind == GroundTrack.HELI && o.agl > rules.heliMaxAgl);", "return true;", "tac_heli_high",
     [("tac_heli_high", "heliTracked")]),
    ("丢失目标不搜索", "GroundPlanner.java", "if (age > lostAfter + (coverCycle ? rules.reloadTicks : 0) || empty) {", "if (false) {", "tac_lost_search", [("tac_lost_search", "searchT"), ("tac_lost_search", "searchReached")]),
    # GV-11
    ("不打烟", "GroundPlanner.java", "			o.smoke = true;", "			o.smoke = false;", "tac_smoke_repair",
     [("tac_smoke_repair", "smokes"), ("tac_smoke_repair", "repairT")]),
    ("烟不挡视线", "GroundSmokeField.java", "			if (depth > limit) {", "			if (false) {", "tac_smoke_repair",
     [("tac_smoke_repair", "repairT"), ("tac_smoke_repair", "hitsInRepair"), ("tac_smoke_repair", "repairDur")]),
    ("不修履带", "GroundPlanner.java", "if (quiet) m.repairProgress += (int) dt;", "if (false) m.repairProgress += (int) dt;", "tac_repair",
     [("tac_repair", "repairT"), ("tac_repair", "mobileEnd")]),
    ("挨打也照修（不等安静）", "GroundPlanner.java", "boolean quiet = p.hitTick == Long.MIN_VALUE || now - p.hitTick >= rules.repairQuiet;", "boolean quiet = true;",
     "tac_repair_underfire", [("tac_repair_underfire", "repairT")]),
    ("不脱离接触", "GroundPlanner.java", "boolean breakNow = threat && underFire && p.hp < breakHpNow(m, t, now) && !p.immobile;", "boolean breakNow = false;",
     "tac_break,tac_break_dry", [("tac_break", "breakT"), ("tac_break", "deadT"), ("tac_break_dry", "breakT"), ("tac_break_dry", "deadT")]),
    ("掩蔽位不看地形", "GroundPlanner.java", "				if (terrain.rayClear(thrX, eyeY, thrZ, cx, g + rules.coverHeight, cz)) continue;   // the threat sees the hull top there\n", "",
     "tac_break_dry", [("tac_break_dry", "hitsAfterCover"), ("tac_break_dry", "deadT")]),
    ("坡度只看 ±2 格（台阶读成陡坡）", "../nav/GroundNavRules.java", "public int gradSpan = 3;", "public int gradSpan = 2;", "tac_highground_blocky",
     [("tac_highground_blocky", "firstShotT")]),
    ("不往烟里打（等烟散）", "GroundPlanner.java", "			o.fire = true;\n			m.smokeFire++;", "			o.fire = false;\n			m.smokeFire++;", "tac_enemy_smoke",
     [("tac_enemy_smoke", "shotsScreened"), ("tac_enemy_smoke", "hitsAfterSmoke")]),
    ("不斜置（车头正对威胁）", "GroundPlanner.java", "double want = wrap(b + m.angleSide * rules.angleOffset);", "double want = b;", "tac_angle",
     [("tac_angle", "angleMean"), ("tac_angle", "angleSettled")]),
    ("不倒车（掉头开走）", "GroundPlanner.java", "m.backCommit = canBackTo(p, drv, x, z);", "m.backCommit = false;", "tac_reverse",
     [("tac_reverse", "reverseTicks"), ("tac_reverse", "rearTicks")]),
    # GV-12
    ("不绕到目标侧找射界（只搜本车周围）", "GroundPlanner.java", "} else if (firePos.approach(sight, drv, p.x, p.z, tp[0], tp[1], tp[2], p.mateX, p.mateZ, p.mates, avoidX, avoidZ, avoidR)\n",
     "} else if (false\n", "tac_urban,tac_urban_foot", [("tac_urban", "firstShotT"), ("tac_urban", "hits"), ("tac_urban_foot", "firstShotT")]),
    ("开火许可仍卡 60 m", "GroundPlanner.java", "boolean inReach = r <= reach && r >= rules.fireMin;", "boolean inReach = r <= reach && r >= rules.rangeMin;",
     "tac_urban_corner", [("tac_urban_corner", "firstShotT"), ("tac_urban_corner", "hits")]),
    ("本车位置的“友车”也挡射界（重复 AI）", "GroundPlanner.java", "if (mx * mx + mz * mz < MATE_SELF * MATE_SELF) continue;", "", "tac_still_1",
     [("unit", "lane_own_spot_clear")]),
    ("挨打换位落到接敌搜索也“一看见就停”（换不了位）", "GroundPlanner.java", "				m.firePosApproach = !scoot;", "				m.firePosApproach = true;",
     "tac_hard_urban10_s1,tac_hard_urban10_s3", [("tac_hard_urban10_s1", "minShotRange"), ("tac_hard_urban10_s3", "minShotRange")]),
    # GV-13
    ("寻路把可碾障碍当墙", "../nav/GroundNavRules.java", "if (cls == GroundCell.CRUSH) return !(waterDepth <= crushNeedMax + 1.0e-6);",
     "if (cls == GroundCell.CRUSH) return true;", "tac_urban_crush", [("tac_urban_crush", "firstShotT"), ("tac_urban_crush", "crushes"),
                                                                       ("tac_urban_crush", "shots")]),
    ("寻路不管碾压要的速度（往厚墙里开）", "../nav/GroundNavRules.java", "if (cls == GroundCell.CRUSH) return !(waterDepth <= crushNeedMax + 1.0e-6);",
     "if (cls == GroundCell.CRUSH) return false;", "tac_urban_crush", [("tac_urban_crush", "firstShotT"), ("tac_urban_crush", "shots"),
                                                                       ("tac_urban_crush", "crushes")]),
    ("局部层慢速也往篱笆里挤", "../nav/GroundLocal.java", "if (!already && speed < map.waterDepthAt(px, pz)) return true;", "", "tac_still_1",
     [("unit", "crush_slow_refused")]),
    ("接敌点按直线时间判过期（街里掉头）", "GroundPlanner.java", "stale = !atPos && now - m.approachBestTick > rules.approachStall;",
     "stale = !atPos && now - m.firePosTick > rules.firePosRefresh * 3 + 20.0 * fpDist / rules.engageSpeed;", "tac_urban_narrow,tac_urban_foot",
     [("tac_urban_narrow", "shots"), ("tac_urban_narrow", "hits"), ("tac_urban_foot", "firstShotT")]),
    ("装填时不退到掩蔽", "GroundPlanner.java", "if (armedThreat && !p.immobile && m.mode != GroundMode.SCOOT && left - rules.peekReturn >= rules.peekMin && p.hp < rules.peekHp) {",
     "if (false) {", "tac_hard_urban_s3", [("tac_hard_urban_s3", "peeks")]),
    # (GV-17: open s1 / s2 kill the target on the move and never search either way; open s3 and the ridge duels still show it)
    ("在眼前消失的目标也去搜", "GroundSense.java", "if (t.age(now) > rules.vanishTicks && !t.shared && gone && stoodStill) {",
     "if (false) {", "tac_duel_open_s3,tac_duel_ridge_s1", [("tac_duel_open_s3", "searchT"), ("tac_duel_ridge_s1", "searchT")]),
    ("往烟里打不管多久没见", "GroundPlanner.java", "boolean inSmokeLately = t.losTick != Long.MIN_VALUE && now - t.losTick <= rules.smokeFireAge && t.age(now) <= rules.vanishTicks;",
     # (GV-18: a hull gone right after our round is dropped as destroyed, and the T-72 searches a target unseen for 3 s — only the IFV, which
     # keeps the earlier lostAfter, still shows it: rounds into the smoke long after the last fix)
     "boolean inSmokeLately = true;", "ifv_duel_s1", [("ifv_duel_s1", "staleShots")]),
    # GV-14 vision
    ("全向视野（背后也看得见）", "GroundSense.java", "		if (view <= 0.0) return 0.0;", "		if (view <= 0.0) view = rules.cmdGain;", "vis_behind",
     [("vis_behind", "detectT"), ("vis_behind", "shots")]),
    ("一看就见（发现不花时间）", "GroundSense.java", "if (m.aw[s] >= 1.0) {", "if (m.aw[s] > 0.0) {", "vis_bush", [("vis_bush", "detectT")]),
    ("听不见枪炮声", "GroundSense.java", "boolean heard = fired && d <= rules.hearGun;", "boolean heard = false;", "vis_behind_fire",
     [("vis_behind_fire", "detectT"), ("vis_behind_fire", "firstShotT"), ("vis_behind_fire", "shots")]),
    ("听不见引擎", "GroundSense.java", "			heard |= sp > rules.moveWalk ? d <= rules.hearEngine : d <= rules.hearIdle;\n", "", "vis_engine",
     [("vis_engine", "detectT"), ("vis_engine", "firstShotT"), ("vis_engine", "shots")]),
    ("听到就当看见（对着声音开炮）", "GroundSense.java", "		t.obsTick = now;   // its candidate is in the feed: the predicted-position check (step 3) must not judge the made-up spot\n",
     "		t.obsTick = now;\n		t.seenTick = now;\n", "tac_still_1", [("unit", "heard_not_visible")]),
    # GV-15 IFV
    ("步战车不发导弹", "GroundPlanner.java", "o.missile = rules.missiles && visible && lane && t.kind != GroundTrack.FOOT && r >= rules.missileMin && r <= rules.missileMax;",
     "o.missile = false;", "ifv_vehicle,ifv_duel_s1", [("ifv_vehicle", "missiles"), ("ifv_vehicle", "missileHits"), ("ifv_duel_s1", "missileHits")]),
    ("对步兵也要导弹", "GroundPlanner.java", "lane && t.kind != GroundTrack.FOOT && r >= rules.missileMin", "lane && r >= rules.missileMin", "ifv_foot",
     [("ifv_foot", "missileOrderFoot")]),
    ("机炮不算提前量", "../../../rcws/GunPodBallistics.java", "RcwsBallistics.Vec3d tv = targetVelPerTick == null ? RcwsBallistics.Vec3d.ZERO : targetVelPerTick;",
     "RcwsBallistics.Vec3d tv = RcwsBallistics.Vec3d.ZERO;", "ifv_runner", [("ifv_runner", "hitRate")]),
    # 11-06: "汽车在窄处也把终点交给驾驶员盲开" (carRoomAt) dropped — the v37/38 town no longer backs the IFV into a lamp post (wallTanks 0
    # either way; it now only costs the capital's outcome, which is not gated); to come back on a synthetic scene (GV-20 card)
    # GV-21 (user 11-12 "WOT那种ai")
    ("看见步兵也先掉头去找射击位（不先打）", "GroundPlanner.java", "if (rules.fightWhereSeen && t.kind == GroundTrack.FOOT && r < rules.rangeMin + rules.atPosRadius && needPos", "if (false && needPos", "tac_cover_1",
     [("tac_cover_1", "hits")]),
    ("射击位不管炮俯仰角（山城陡街看得见打不着）", "GroundFirePos.java", "\treturn pitch >= -rules.gunDepression && pitch <= rules.gunElevation;", "\treturn true;", "tac_still_1",
     [("unit", "depress_rise_refused")]),
    ("不分配火力", "GroundPlanner.java", "if (rules.spread && net != null", "if (false && net != null", "tac_still_1", [("unit", "spread_unengaged")]),
    ("击毁不在排内共享", "GroundTacRules.java", "public boolean shareKills = true;", "public boolean shareKills = false;", "grp3v3_urban_s2",
     [("grp3v3_urban_s2", "wreckSearch")]),
    ("友车坐标盖掉自己刚定位的航迹", "GroundPlatoonNet.java", "(t.lastSeen >= seen[i] || now - t.lastSeen <= OWN_FRESH)", "t.lastSeen >= seen[i]", "tac_still_1",
     [("unit", "share_own_fresh")]),
    ("阵亡僚车的交战一直记着", "GroundPlatoonNet.java", "for (int i = Math.max(0, n); i < 4; i++) {", "for (int i = Math.max(0, n); i < 0; i++) {", "tac_still_1",
     [("unit", "net_trim_lost")]),
    ("烟里打掉的不算击毁", "GroundSense.java", "if (blockedNow && rules.reloadTicks > rules.shotKillTicks", "if (false && rules.reloadTicks > rules.shotKillTicks", "grp3v3_urban_s4",
     [("grp3v3_urban_s4", "wreckSearch")]),
    ("友军报告来的目标也朝烟里打", "GroundPlanner.java", "inSmokeLately && ownSighting && t.speed()", "inSmokeLately && t.speed()", "tm3_open_s1",
     [("tm3_open_s1", "blindShots")]),
    ("不打墙压制", "GroundTacRules.java", "public boolean suppress = true, heVsPersons = true;", "public boolean suppress = false, heVsPersons = true;", "tac_suppress",
     [("tac_suppress", "suppressShots")]),
    ("搜索时吞掉压制弹", "GroundPlanner.java", "o.fire = o.suppress;   // GV-21", "o.fire = false;   // GV-21", "tac_suppress", [("tac_suppress", "suppressShots")]),
    ("没有并列机枪", "GroundTacRules.java", "public boolean coax = true;", "public boolean coax = false;", "tac_still_1", [("tac_still_1", "coaxHits"), ("tac_still_1", "coaxFirstT")]),
    ("并列机枪也打车", "GroundPlanner.java", "o.coax = rules.coax && visible && t.kind == GroundTrack.FOOT", "o.coax = rules.coax && visible", "tac_vehicle_1",
     [("tac_vehicle_1", "coaxRounds")]),
    ("并列机枪不等主炮瞄准就打", "GroundCoax.java", "if (!want || !(aimErrDeg <= rules.coaxCone)) {", "if (!want) {", "tac_still_1", [("unit", "coax_needs_lay")]),
    # GV-20 mir_urban_s3 / s5 (AI vs AI in the town: the longest lull)
    ("换位往后退（按 300 m 偏好距离：城镇里一退就互相看不见）", "GroundTacRules.java", "public boolean scootKeepRange = true;",
     "public boolean scootKeepRange = false;", "mir_urban_s3", [("mir_urban_s3", "quietMax")]),
    ("受伤找不到车体掩蔽位就一直躲（城镇没有）", "GroundTacRules.java", "public int hurtHideMax = 140;", "public int hurtHideMax = 0;", "mir_urban_s5",
     [("mir_urban_s5", "quietMax")]),
    ("跟线限速按投影进度读（冲过短路线的弯、停在终点旁 8 m：限速 0 僵住）", "../nav/GroundRouteFollower.java",
     "double s0 = Math.max(0.0, route.length() - Math.max(remaining, toGoal));", "double s0 = progress;", "mir_urban_s3", [("mir_urban_s3", "quietMax")]),
    ("静态等待不原地转向（首都广场路灯与楼之间干等）", "../nav/GroundLocal.java", "public double staticPivotAngle = Math.toRadians(15.0);",
     "public double staticPivotAngle = Math.toRadians(360.0);", "wenc_capital", [("wenc_capital", "navStuck")]),
    ("停着的友车挡路就一直让", "../nav/GroundLocal.java", "public int parkedYieldTicks = 120;", "public int parkedYieldTicks = 1000000;", "grp3v3_urban_s1",
     [("grp3v3_urban_s1", "yieldMax")]),
    ("AI 车也走 RB-1 反转刹车（排行军车体相撞）", "../../../vehicle/wheel/WheelVehicleSolver.java",
     "if ((cmd.track() & WheelCommand.AI_DRIVE) != 0) continue;", "", "tac_platoon4_march_j1", [("tac_platoon4_march_j1", "vehOverlap")]),
    ("危险区不交给寻路", "GroundTactician.java", "nav.avoid(order.avoidX, order.avoidZ, order.avoidR, order.avoidCost, order.avoidTtl);", "", "tac_break",
     [("tac_break", "avoids")]),
]


def sources(overrides=None):
    overrides = overrides or {}
    files = [overrides.get(f"{n}.java", gv1.WHEEL / f"{n}.java") for n in gv1.PURE_WHEEL] + [gv1.GROUND / f"{n}.java" for n in gv1.PURE_GROUND]
    files += [overrides.get(p.name, p) for p in sorted(chain.NAV.glob("*.java"))] + [chain.BRIDGE, gv1.HULL, gv1.CAR_HULL, gv1.BENCH] + sorted(chain.HARNESS.glob("*.java")) + [chain.CHAIN] + chain.SIEGE
    files += [gv1.CREW / f"{n}.java" for n in gv1.PURE_CREW]   # CREW-P2: the shared GroundBench drives a crew run through these
    files += [GUN / f"{n}.java" for n in gv3.PURE] + [FC / f"{n}.java" for n in gv3.FC_FILES]
    files += [overrides.get(p.name, p) for p in sorted(TAC.glob("*.java"))]
    # GV-15: the RCWS autocannon ballistics (pure) the IFV bench lays its rounds with, as the game does
    files += [overrides.get(n, SRC / "rcws" / n) for n in ("GunPodBallistics.java", "RcwsBallistics.java")]
    files.append(BENCH)
    return files


def compile_and_run(javac, java, folder, mode, only=None, overrides=None, extra=()):
    folder = Path(folder)
    stub = folder / "stub/net/minecraft/world/phys"
    stub.mkdir(parents=True, exist_ok=True)
    (stub / "Vec3.java").write_text(gv3.VEC3, encoding="utf-8")
    out_dir = folder / "classes"
    out_dir.mkdir(parents=True, exist_ok=True)
    files = sources(overrides) + [stub / "Vec3.java"]
    subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(out_dir), *map(str, files)], check=True,
                   capture_output=True, text=True)
    cmd = [java] + (["-Dgw.dir=" + str(GW_DIR)] if GW_DIR else []) + ["-cp", str(out_dir), "GroundTacBench", mode] + ([only] if only else []) + list(extra)
    r = subprocess.run(cmd, check=True, capture_output=True, text=True)
    return r.stdout


def run_mutant(javac, java, mut):
    name, fname, old, new, only, expect = mut
    src = TAC / fname
    text = src.read_text(encoding="utf-8")
    if text.count(old) != 1:
        return False, f"mutation anchor not found once ({text.count(old)})"
    unit = [k for sc, k in expect if sc == "unit"]
    with tempfile.TemporaryDirectory(prefix="radar-tac-mut-") as folder:
        mf = Path(folder) / Path(fname).name
        mf.write_text(text.replace(old, new), encoding="utf-8")
        try:
            out = compile_and_run(javac, java, folder, "unit" if unit else "scenarios", None if unit else only, {Path(fname).name: mf})
        except subprocess.CalledProcessError as e:
            return True, "compile/run failed (counts as caught): " + (e.stderr or "")[-200:]
    metrics, conv = chain.parse(out)
    if unit:
        # GV-12: a mutant of a unit-checked rule must turn that unit check to 0
        bad = [k for k in unit if conv.get(k) != 1]
        return bool(bad), ("unit " + ", ".join(bad) + " failed") if bad else "NOT CAUGHT: unit " + ", ".join(unit) + " still 1"
    gates = [g for g in GATES if (g[0], g[1]) in expect]
    _, fails = chain.check(metrics, gates, limit_time=False)
    return bool(fails), "; ".join(fails[:3]) if fails else "NOT CAUGHT: " + ", ".join(f"{s}.{k}={metrics.get(s, {}).get(k)}" for s, k in expect)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--no-mutants", action="store_true")
    ap.add_argument("--only")
    ap.add_argument("--replay", help="write replay JSON of the replay scenarios into this directory")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    global GW_DIR
    GW_DIR = chain.ground_worlds.ensure(javac=javac, java=java)   # GV-20: the generator-built worlds
    extra = []
    if args.replay:
        Path(args.replay).mkdir(parents=True, exist_ok=True)
        extra.append(f"--replay={args.replay}")
    with tempfile.TemporaryDirectory(prefix="radar-tac-") as folder:
        try:
            out = compile_and_run(javac, java, folder, "all", args.only, extra=extra)
        except subprocess.CalledProcessError as e:
            print(e.stdout or "")
            print(e.stderr or "")
            print("FAILED: compile/run")
            sys.exit(1)
    if "DONE" not in out:
        print(out)
        print("FAILED: bench did not finish")
        sys.exit(1)
    metrics, conv = chain.parse(out)
    rows, fails = chain.check(metrics, [g for g in GATES if args.only is None or g[0] in args.only.split(",")], limit_time=False)
    if args.only is None:
        wins = sum(1 for s in URBAN9 if metrics.get(s, {}).get("grpWin", 0) > 0)
        ok = wins >= URBAN9_WINS and all(s in metrics for s in URBAN9)
        rows.append((ok, "grp3v3_urban_s1-9", "wins", f"{wins} >= {URBAN9_WINS}",
                     "GV-21 P3 / P4 三车对三个固定炮手（城区）九个种子胜 ≥ 7（P3 基线 7-0-2；单个种子的胜负随无关改动翻转）"))
        if not ok:
            fails.append(f"grp3v3_urban_s1-9 wins {wins} < {URBAN9_WINS}")
    for k, v in sorted(conv.items()):
        rows.append((v == 1, "unit", k, str(v), "单元检查"))
        if v != 1:
            fails.append(f"unit.{k}")
    if not conv:
        fails.append("no unit checks")
    if not args.no_mutants and args.only is None:
        for mut in MUTANTS:
            caught, why = run_mutant(javac, java, mut)
            rows.append((caught, "mutant", mut[0], "", why))
            if not caught:
                fails.append(f"mutant not caught: {mut[0]}: {why}")
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:20s} {key:16s} {shown:26s} {label}")
    if args.verbose:
        print("--- raw ---")
        for s in sorted(metrics):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(metrics[s].items())))
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        for f in fails:
            print("  " + f)
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} gates)")


if __name__ == "__main__":
    main()
