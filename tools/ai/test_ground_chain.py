"""GV-INT 闭环回归门：路网 → 寻路（GV-2）→ 换算（GroundNavBridge）→ 驾驶（GV-1）→ 真实履带（WheelVehicleSolver，GV-3 真蓝图质量表）。

编译 vehicle/wheel 纯类 + ai/ground 纯类（含 GroundNavBridge）+ ai/ground/nav + GV-2 替身场景库 + GV-1 闭环台 + tools/ai/ground/GroundChainBench.java，
然后：
  1. convert：航向 / 曲率 / 意图 / 回喂的换算单元检查（全部为 1）；
  2. scenarios：GV-2 场景库里的平地远距、缓坡、山脊（上坡）、过桥、窄门、弹坑、树林、村庄、交叉会车 + 掉头 + 2 车编队，用真车跑：到达、
     不碰硬格、不翻、不下深水、时限内、驾驶员 ARRIVED 且停在 0.5 m 内（领车）；
  3. mutants：换算层改坏一处（曲率反号 / 航向少转 π / 回喂航向错），对应场景必须失败。
Run: python tools/ai/test_ground_chain.py [--verbose] [--no-mutants] [--only=a,b]
"""
import argparse
import os
import re
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / "src/main/java/com/yourname/radaraddon"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_ground_ai as gv1  # noqa: E402  (PURE_WHEEL / PURE_GROUND 文件表、HULL、BENCH)
import ground_worlds  # noqa: E402  (GV-20：真实道路 / 城镇生成器造的世界，按游戏地类规则分类)

NAV = SRC / "ai/ground/nav"
BRIDGE = SRC / "ai/ground/GroundNavBridge.java"
HARNESS = REPO / "tools/ai/ground_nav"
CHAIN = REPO / "tools/ai/ground/GroundChainBench.java"
# PL-016 S5: the defenders' hull cells (w_sector_*); every suite that compiles CHAIN needs these too
SIEGE = [SRC / "campaign/siege" / f"{n}.java" for n in ("SiegeSpotPatch", "SiegeSpotSearch", "SiegeSpotCheck", "SiegeCapture")]

# GV-20：真实生成器造的世界上的行军（WorldScenes）；汽车在城镇主街、钢桁架桥、隧道还到不了（卡片第 5 段，只门不翻、不下水）
W_T72 = ["w_bridge", "w_tunnel", "w_truss", "w_fill", "w_cut", "w_town", "w_capital", "w_ring"]
W_CAR = ["car_w_bridge", "car_w_fill", "car_w_cut", "car_w_capital", "car_w_ring", "car_w_town", "car_w_tunnel"]
W_CAR_OPEN = ["car_w_truss"]
# PL-016 S5（用户 11-12「坦克在城区里动弹不得」）：守城坦克从游戏同款建车格（13×13 平地方格、车头朝南）开到广场。门只设今天到得了的；
# 首都 c1（机场区出不来，PARTIAL）、c3（窄巷擦墙 133 次、超时），山城 h1（台地与街网不连通，PARTIAL）是城镇导航的遗留项（S5 卡第 7 段），只门不翻、
# 不下水；山城 h2 / h3 / h4 / h5 的种子旁导出格上没有严格平整的建车格（起点不生成）
W_SECTOR = ["w_sector_c2", "w_sector_c4", "w_sector_c6", "w_sector_h6"]
W_SECTOR_CLEAN = W_SECTOR
# (11-14: the capital the integrate generator builds now has no room for a hull round sector 3 / 5 - no defender is built there and
# no march is made; the siege checks count such sectors)
W_SECTOR_OPEN = ["w_sector_c1", "w_sector_h1"]
GW_DIR = None
# 真车闭环场景与门（时限 = GV-2 场景时限 × 1.5，GroundChainBench.TIME_FACTOR）
CAR_SCEN = ["car_flat", "car_hills_gentle", "car_craters", "car_village", "car_uturn", "car_side_goal"]
SCEN = ["flat", "hills_gentle", "ridge_climb", "river_bridge", "narrow_gate", "craters", "forest", "village", "crossing", "chain_uturn", "chain_platoon2",
        "cliff_terrace", "ledge", "stairs"]
# GV-9（用户 10-31 "不会从较缓障碍物最少的坡上去目标点"）：直线方向是悬崖 / 台阶、旁边有坡道；寻路开（新 goto）到、直线开（旧 goto）到不了
DIRECT = ["cliff_terrace", "ledge", "stairs"]
GATES = [
    *[(s, "arrived", ">=", 1, "导航到达（GroundNavPilot ARRIVED）") for s in SCEN],
    *[(s, "failed", "<=", 0, "导航未放弃") for s in SCEN],
    *[(s, "hardHits", "<=", 0, "车体四角不进硬格（墙 / 树 / 护栏）") for s in SCEN],
    *[(s, "flip", "<=", 0, "翻车 0") for s in SCEN],
    *[(s, "deepWater", "<=", 0, "不进深水（> 涉水深度 1 m）") for s in SCEN],
    *[(s, "driverArrived", ">=", 1, "驾驶员停车点模式报 ARRIVED（停在 0.5 m 内）") for s in SCEN],
    *[(s, "goalDist", "<=", 0.6, "领车终点误差 ≤ 0.6 m（GV-1 到点半径 0.5 + 一拍）") for s in SCEN],
    *[(s, "endV", "<=", 0.1, "结束时停住") for s in SCEN],
    *[(s, "minClear", ">=", 0.25, "车体角离硬格 ≥ 0.25 m") for s in ("river_bridge", "narrow_gate", "forest", "village", "craters")],
    ("river_bridge", "ratio", "<=", 1.3, "过桥路程 / 参考 ≤ 1.3"),
    ("narrow_gate", "ratio", "<=", 1.3, "窄门路程 / 参考 ≤ 1.3"),
    ("flat", "ratio", "<=", 1.1, "平地路程 / 参考 ≤ 1.1"),
    ("flat", "maxV", ">=", 10.0, "平地跑到 ≥ 10 m/s（真车极速 14.9）"),
    ("crossing", "vehGap", ">=", 0.5, "交叉会车不碰（中心距 ≥ 车对角线 9.4 m 的一半以上）"),
    ("chain_platoon2", "followerSlotErr", "<=", 8.0, "编队结束时跟随车离站位 ≤ 8 m"),
    ("chain_platoon2", "vehGap", ">=", 9.0, "编队两车不碰（中心距 ≥ 9 m）"),
    ("chain_uturn", "arrived", ">=", 1, "起点朝西：导航 PIVOT → 驾驶员原地掉头后到达"),
    *[("direct_" + s, "reached", "<=", 0, "对照：不寻路直线开（旧 goto）到不了——悬崖 / 台阶挡住") for s in DIRECT],
    # ---- GV-10 汽车（轮式步战车：前轴转向、不原地转；地图同游戏按 T-72 建，驾驶 / 局部层按汽车）----
    *[(s, "arrived", ">=", 1, "汽车：导航到达") for s in CAR_SCEN],
    *[(s, "failed", "<=", 0, "汽车：导航未放弃") for s in CAR_SCEN],
    *[(s, "hardHits", "<=", 0, "汽车：车体四角（12 × 7 m）不进硬格") for s in CAR_SCEN],
    *[(s, "flip", "<=", 0, "汽车：翻车 0") for s in CAR_SCEN],
    *[(s, "deepWater", "<=", 0, "汽车：不进深水") for s in CAR_SCEN],
    *[(s, "driverArrived", ">=", 1, "汽车：驾驶员停车点模式报 ARRIVED") for s in CAR_SCEN],
    *[(s, "goalDist", "<=", 1.6, "汽车：终点误差 ≤ 1.6 m（汽车到点半径 1.0 / 错过 1.5 m）") for s in CAR_SCEN],
    *[(s, "endV", "<=", 0.1, "汽车：结束时停住") for s in CAR_SCEN],
    *[(s, "pivots", "<=", 0, "汽车：驾驶员从不原地转向") for s in CAR_SCEN],
    ("car_flat", "maxV", ">=", 10.0, "汽车平地跑到 ≥ 10 m/s"),
    ("car_uturn", "maxV", ">=", 8.0, "汽车掉头：打满舵掉过来往前开（不是一路倒车，倒车限 2.5 m/s）"),
    ("car_uturn", "ratio", "<=", 1.4, "汽车掉头路程 / 参考 ≤ 1.4（掉头圈约 2 × 9.5 m）"),
    ("car_village", "minClear", ">=", 0.25, "汽车过村庄：车体角离硬格 ≥ 0.25 m"),
    # ---- GV-20 真实生成器造的世界（野外道路：过河桥、山脊隧道、钢桁架海桥、路堤、长路堑；城镇主街进城；首都进城到圆广场、绕广场）----
    *[(s, "arrived", ">=", 1, "GV-20 到达") for s in W_T72 + W_CAR],
    *[(s, "partial", "<=", 0, "GV-20 不是走到一半的替代终点（目标可达）") for s in W_T72 + W_CAR],
    *[(s, "failed", "<=", 0, "GV-20 导航未放弃") for s in W_T72 + W_CAR],
    *[(s, "flip", "<=", 0, "GV-20 不翻") for s in W_T72 + W_CAR + W_CAR_OPEN],
    *[(s, "deepWater", "<=", 0, "GV-20 不下深水（不从桥 / 路堤掉下去）") for s in W_T72 + W_CAR + W_CAR_OPEN],
    *[(s, "solidHits", "<=", 0, "GV-20 车体角不进墙 / 护栏 / 树（能碾的长椅、栅栏不算）") for s in W_T72 + W_CAR],
    ("car_w_cut", "time", "<=", 80.0, "GV-20 汽车按自家净距规划：长路堑 63 s（按 T-72 净距的路线要 98 s）"),
    # ---- PL-016 S5 守城坦克：扇区建车格 → 广场 ----
    *[(s, "arrived", ">=", 1, "S5 守城坦克开到广场") for s in W_SECTOR],
    *[(s, "partial", "<=", 0, "S5 广场可达（不是替代终点）") for s in W_SECTOR],
    *[(s, "failed", "<=", 0, "S5 导航未放弃") for s in W_SECTOR],
    *[(s, "flip", "<=", 0, "S5 不翻") for s in W_SECTOR + W_SECTOR_OPEN],
    *[(s, "deepWater", "<=", 0, "S5 不下深水") for s in W_SECTOR + W_SECTOR_OPEN],
    *[(s, "solidHits", "<=", 0, "S5 车体角不进墙") for s in W_SECTOR_CLEAN],
]
# 变异：(名字, 原文, 改成, 跑哪些场景, 期望失败的 (场景, 指标))
MUTANTS = [
    ("曲率不反号", "return -navCurvatureOrRate;", "return navCurvatureOrRate;", "flat,narrow_gate,crossing",
     [("flat", "arrived"), ("flat", "goalDist"), ("narrow_gate", "arrived"), ("narrow_gate", "hardHits"), ("crossing", "arrived"), ("flat", "ratio")]),
    ("航向换算少转 π（PIVOT 目标反向）", "return GroundState.wrap(Math.PI - h);", "return GroundState.wrap(-h);", "chain_uturn,flat",
     [("chain_uturn", "arrived"), ("chain_uturn", "goalDist"), ("flat", "arrived"), ("flat", "goalDist")]),
    ("回喂航向不换算", "out.set(s.x(), s.z(), s.y(), yawToNavHeading(s.yaw()), s.speed(), driveTurnToNav(s.yawRate()));",
     "out.set(s.x(), s.z(), s.y(), s.yaw(), s.speed(), driveTurnToNav(s.yawRate()));", "flat,narrow_gate",
     [("flat", "arrived"), ("flat", "goalDist"), ("narrow_gate", "arrived"), ("narrow_gate", "hardHits")]),
    ("导航到达后不交给驾驶员停车点模式", "return GroundDriveIntent.toPoint(in.stopX, in.stopZ, ARRIVE_SPEED);", "return GroundDriveIntent.STOP;",
     "flat", [("flat", "driverArrived"), ("flat", "goalDist")]),
    # ---- GV-10 汽车 ----
    ("导航到达时不写停车点（汽车一开始就在交接距离内：桥按 (0,0) 判太远、原地刹死）", "					intent.stopX = r.goalX;\n", "",
     "car_side_goal", [("car_side_goal", "driverArrived"), ("car_side_goal", "goalDist")], NAV / "GroundNavPilot.java"),
    ("汽车局部层也出原地转向", "if (!model.car() && !reverseOnly && Math.abs(v0) < 1.0", "if (!reverseOnly && Math.abs(v0) < 1.0",
     "car_uturn,car_w_tunnel", [("car_uturn", "pivots"), ("car_uturn", "arrived"), ("car_uturn", "goalDist"), ("car_w_tunnel", "arrived"), ("car_w_tunnel", "failed")],
     NAV / "GroundLocal.java"),
    ("汽车横向加速度取低速几何半径（转不动）", "if (wheelbase > 0.0 && this.radius[i] < 1.2 * Math.max(rGeom, rFloor)) continue;", "",
     "car_uturn,car_w_bridge,car_w_cut,car_w_town", [("car_uturn", "arrived"), ("car_uturn", "goalDist"), ("car_uturn", "maxV")]
     + [(s, k) for s in ("car_w_bridge", "car_w_cut", "car_w_town") for k in ("arrived", "failed")], gv1.GROUND / "GroundModel.java"),
    ("局部层用地图（T-72）规则当本车（汽车逻辑不生效）", "this.rules = map.rules.forModel(model);", "this.rules = map.rules;",
     "car_uturn,car_village", [("car_uturn", "pivots"), ("car_uturn", "arrived"), ("car_village", "pivots"), ("car_village", "hardHits"),
                              ("car_uturn", "goalDist"), ("car_village", "minClear")], NAV / "GroundNavPilot.java"),
    # ---- GV-20（真实生成器造的世界）----
    ("悬崖两边都堵（墙脚那格也堵：隧道只剩一格宽、城镇街道窄 2 格）", "if (wvalid[ni] && h0 - wh[ni] > maxStep) cliff = true;",
     "if (wvalid[ni] && Math.abs(wh[ni] - h0) > maxStep) cliff = true;", "w_tunnel,w_town",
     [("w_tunnel", "arrived"), ("w_tunnel", "partial"), ("w_tunnel", "failed"), ("w_town", "arrived"), ("w_town", "failed"), ("w_town", "partial"),
      ("w_tunnel", "solidHits"), ("w_town", "solidHits")], NAV / "GroundNavMap.java"),
    ("汽车净距余量照 T-72（0.75 m：9 宽桥面中心只剩一格）", "r.margin = m.car() ? carMargin : margin;", "r.margin = margin;", "car_w_bridge,car_w_capital",
     [(s, k) for s in ("car_w_bridge", "car_w_capital") for k in ("arrived", "failed", "partial", "solidHits")], NAV / "GroundNavRules.java"),
    ("汽车按地图（T-72）净距寻路（路线贴着 T-72 的净距走，汽车局部层一路修正）", "this.search = new GroundNavSearch(map, rules);", "this.search = new GroundNavSearch(map);",
     "car_w_bridge,car_w_tunnel",
     [(sc, k) for sc in ("car_w_bridge", "car_w_tunnel") for k in ("arrived", "failed", "solidHits")], NAV / "GroundNavPilot.java"),   # 11-06 new hills: the cut no longer shows it (70 s ≤ 80)
    ("汽车跟线按自家满净距判路堵（T-72 净距的路线一直重规划）", "routeNeed8 = model.car() ? Math.max(0, clearNeed8 - 4) : clearNeed8;", "routeNeed8 = clearNeed8;",
     "car_w_bridge,car_w_cut,car_w_capital", [(s, k) for s in ("car_w_bridge", "car_w_cut", "car_w_capital") for k in ("arrived", "failed", "partial", "solidHits", "time")],
     NAV / "GroundNavRules.java"),
    # GV-20 步战车城镇 / 隧道（11-05 "把步战车城镇和隧道也修好"）
    ("汽车不倒车调头（城镇主街急弯：路灯柱在内、花坛在外，12 m 车一次转不过）", "public double kTurnDist = 3.0", "public double kTurnDist = 0.0", "car_w_town",
     [("car_w_town", "arrived"), ("car_w_town", "failed")], NAV / "GroundLocal.java"),
    ("汽车只剩原地等时不放宽（静墙不会让开：转弯处一直等）", "boolean staticWait = model.car() && bestIndex >= 0", "boolean staticWait = false && bestIndex >= 0",
     "car_w_town", [("car_w_town", "arrived"), ("car_w_town", "failed")], NAV / "GroundLocal.java"),
    ("汽车路线不往窄处中间挪（9 宽桥 / 洞、街上路灯处贴边 1 m）", "public double centreShift = 1.5;", "public double centreShift = 0.0;", "car_w_bridge,car_w_tunnel",
     [(s, k) for s in ("car_w_bridge", "car_w_tunnel") for k in ("arrived", "failed", "solidHits")], NAV / "GroundNavSmoother.java"),
    ("汽车只按放宽净距拉直（弯内侧贴 29/8，局部层要 33/8 跟不上）", "public boolean twoLevel = true;", "public boolean twoLevel = false;", "car_w_tunnel",
     [("car_w_tunnel", "arrived"), ("car_w_tunnel", "failed"), ("car_w_tunnel", "time")], NAV / "GroundNavSmoother.java"),
    # 11-06: "汽车圆角半径小于转弯半径也收" (carFillets) dropped — its trigger, the old town's ~86° square bend, is gone from the v37/38 town; to come back on a synthetic scene (GV-20 card)
    ("汽车车角按坦克的跳过阈值（车心净距 ≥ 6 m 就不查 7 m 外的角）",
     "skip8 = Math.max(cornerSkipClear8, (int) Math.ceil((rules.halfDiag + 0.5 + cornerMargin) * 8.0));", "skip8 = cornerSkipClear8;", "car_w_tunnel",
     [("car_w_tunnel", "arrived"), ("car_w_tunnel", "failed")], NAV / "GroundLocal.java"),
    ("陡坡上的弯不按驾驶员陡坡偏航上限限速（桁架东引桥 0.25 坡上的 S 弯冲到外侧、净距挡死）", "steepYaw = 0.07;", "steepYaw = 0.0;", "w_truss",
     [("w_truss", "arrived"), ("w_truss", "failed")], NAV / "GroundNavRules.java"),
]


GOTO_JAVA = SRC / "ai/ground/GroundNavGoto.java"
COMMANDS_JAVA = SRC / "ai/ground/GroundCommands.java"


def goto_wiring(cmd_src, goto_src):
    """GV-9 游戏侧接线（MC 类，台架跑不了，按源码查）：/radar_ai ground goto 前进走 GroundNavGoto（GV-2 寻路）；GroundNavGoto 每拍顺序与
    战役 GroundTacNav.drive 相同：feed → 驾驶员脱困时续进度 → pilot.tick → 限速 → 换路清驾驶员 → post。"""
    m = re.search(r"private static int go\(.*?\n\t\}\n", cmd_src, re.S)
    go = m.group(0) if m else ""
    routed = "if (speed > 0) {" in go and "GroundNavGoto.start(src.getLevel(), sid, pos.x, pos.z, speed)" in go \
        and go.find("GroundNavGoto.start(") < go.find("GroundPilots.debugOrder(")
    t = re.search(r"public static void onServerTick\(.*?\n\t\}\n", goto_src, re.S)
    body = t.group(0) if t else ""
    keys = ["GroundNavLink.feed(sid, STATE)", "p.follower.touchProgress(budget.tick)", "p.tick(STATE, NONE, 0, budget)",
            "GroundNavBridge.cap(in,", "GroundNavLink.replanned(sid)", "GroundNavLink.post(sid, in, STATE, p.arrived(), now)"]
    at = [body.find(k) for k in keys]
    order = all(i >= 0 for i in at) and at == sorted(at)
    stop = "GroundNavGoto.stop(sid);" in re.search(r"private static int stop\(.*?\n\t\}\n", cmd_src, re.S).group(0)
    return [(routed, "wiring", "goto-routes", "", "goto 前进 = GroundNavGoto.start（GV-2 寻路）在直线 debugOrder 之前"),
            (order, "wiring", "goto-tick-order", "", "GroundNavGoto 每拍 = 战役 GroundTacNav.drive 同序"),
            (stop, "wiring", "stop-drops-route", "", "/radar_ai ground stop 同时取消寻路")]


GOTO_MUTANTS = [
    ("goto 退回直线", COMMANDS_JAVA, "		if (speed > 0) {\n", "		if (false) {\n", "goto-routes"),
    ("goto 不交给驾驶员", GOTO_JAVA, "			GroundNavLink.post(sid, in, STATE, p.arrived(), now);\n", "", "goto-tick-order"),
    ("stop 不取消寻路", COMMANDS_JAVA, "		GroundNavGoto.stop(sid);\n		GroundPilots.debugOrder(sid, GroundDriveIntent.STOP", "		GroundPilots.debugOrder(sid, GroundDriveIntent.STOP", "stop-drops-route"),
]


def compile_and_run(javac, java, folder, mode, only=None, bridge_src=None, overrides=None):
    files = [gv1.WHEEL / f"{n}.java" for n in gv1.PURE_WHEEL] + [gv1.GROUND / f"{n}.java" for n in gv1.PURE_GROUND]
    files += sorted(NAV.glob("*.java")) + [bridge_src or BRIDGE, gv1.HULL, gv1.CAR_HULL, gv1.BENCH] + sorted(HARNESS.glob("*.java")) + [CHAIN]
    files += SIEGE
    files += [gv1.CREW / f"{n}.java" for n in gv1.PURE_CREW]   # CREW-P2: the shared GroundBench drives a crew run through these
    if overrides:   # GV-10 变异：换掉导航 / 驾驶员里的一个文件
        files = [overrides.get(f, f) for f in files]
    out_dir = Path(folder) / "classes"
    out_dir.mkdir(parents=True, exist_ok=True)
    subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(out_dir), *map(str, files)], check=True,
                   capture_output=True, text=True)
    cmd = [java] + (["-Dgw.dir=" + str(GW_DIR)] if GW_DIR else []) + ["-cp", str(out_dir), "GroundChainBench", mode] + ([only] if only else [])
    r = subprocess.run(cmd, check=True, capture_output=True, text=True)
    return r.stdout


def parse(out):
    metrics, conv = {}, {}
    for line in out.splitlines():
        p = line.split()
        if len(p) == 4 and p[0] == "M":
            metrics.setdefault(p[1], {})[p[2]] = float(p[3])
        elif len(p) == 3 and p[0] == "C":
            conv[p[1]] = int(p[2])
    return metrics, conv


def check(metrics, gates, limit_time=True):
    rows, fails = [], []
    for scen, key, op, thr, label in gates:
        m = metrics.get(scen, {})
        if key not in m:
            rows.append((False, scen, key, "missing", label))
            fails.append(f"missing {scen}.{key}")
            continue
        v = m[key]
        ok = v <= thr if op == "<=" else v >= thr
        shown = f"{v:.4g} {'≤' if op == '<=' else '≥'} {thr}"
        rows.append((ok, scen, key, shown, label))
        if not ok:
            fails.append(f"{scen}.{key}: {shown} ({label})")
    if limit_time:
        for scen, m in metrics.items():
            if scen in W_CAR_OPEN or scen in W_SECTOR_OPEN:
                continue   # GV-20 / PL-016 S5: open items (cards), gated on no flip / no deep water only
            if "time" in m and "timeLimit" in m:
                ok = m["time"] < m["timeLimit"] - 0.1
                rows.append((ok, scen, "time", f"{m['time']:.1f} < {m['timeLimit']:.0f}", "时限内结束"))
                if not ok:
                    fails.append(f"{scen}.time: {m['time']:.1f} (limit {m['timeLimit']:.0f})")
    return rows, fails


def run_mutant(javac, java, mut):
    name, old, new, only, expect = mut[:5]
    src = mut[5] if len(mut) > 5 else BRIDGE
    text = src.read_text(encoding="utf-8")
    if text.count(old) != 1:
        return False, f"mutation anchor not found once ({text.count(old)})"
    with tempfile.TemporaryDirectory(prefix="radar-chain-mut-") as folder:
        mf = Path(folder) / src.name
        mf.write_text(text.replace(old, new), encoding="utf-8")
        try:
            out = compile_and_run(javac, java, folder, "scenarios", only, mf if src == BRIDGE else None, None if src == BRIDGE else {src: mf})
        except subprocess.CalledProcessError:
            return True, "compile/run failed (counts as caught)"
    metrics, _ = parse(out)
    gates = [g for g in GATES if (g[0], g[1]) in expect]
    _, fails = check(metrics, gates, limit_time=False)
    return bool(fails), "; ".join(fails[:3]) if fails else "NOT CAUGHT: " + ", ".join(f"{s}.{k}={metrics.get(s, {}).get(k)}" for s, k in expect)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--no-mutants", action="store_true")
    ap.add_argument("--only")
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
    GW_DIR = ground_worlds.ensure(javac=javac, java=java)   # GV-20: export (or reuse) the generator-built worlds
    with tempfile.TemporaryDirectory(prefix="radar-chain-") as folder:
        out = compile_and_run(javac, java, folder, "all", args.only)
    if "DONE" not in out:
        print(out)
        print("FAILED: bench did not finish")
        sys.exit(1)
    metrics, conv = parse(out)
    rows, fails = check(metrics, [g for g in GATES if args.only is None or g[0] in args.only.split(",")])
    for k, v in sorted(conv.items()):
        rows.append((v == 1, "convert", k, str(v), "换算单元检查"))
        if v != 1:
            fails.append(f"convert.{k}")
    if not conv:
        fails.append("no convert checks")
    cmd_src, goto_src = COMMANDS_JAVA.read_text(encoding="utf-8"), GOTO_JAVA.read_text(encoding="utf-8")
    for ok, scen, key, shown, label in goto_wiring(cmd_src, goto_src):
        rows.append((ok, scen, key, shown, label))
        if not ok:
            fails.append(f"wiring.{key}")
    for name, path, old_t, new_t, gate in GOTO_MUTANTS:
        src = path.read_text(encoding="utf-8")
        if src.count(old_t) != 1:
            rows.append((False, "mutant", name, "", f"anchor not found once ({src.count(old_t)})"))
            fails.append(f"mutant anchor: {name}")
            continue
        mut = src.replace(old_t, new_t)
        res = goto_wiring(mut if path == COMMANDS_JAVA else cmd_src, mut if path == GOTO_JAVA else goto_src)
        caught = any(k == gate and not ok for ok, _, k, _, _ in res)
        rows.append((caught, "mutant", name, "", "caught by " + gate if caught else "NOT CAUGHT"))
        if not caught:
            fails.append(f"mutant not caught: {name}")
    if not args.no_mutants and args.only is None:
        for mut in MUTANTS:
            caught, why = run_mutant(javac, java, mut)
            rows.append((caught, "mutant", mut[0], "", why))
            if not caught:
                fails.append(f"mutant not caught: {mut[0]}: {why}")
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:16s} {key:18s} {shown:26s} {label}")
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
