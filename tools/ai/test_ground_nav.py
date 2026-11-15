"""GV-2 ground navigation regression gate (card docs/ai/tasks/2026-10-29-gv2-ground-nav.md, section 4).

Compiles ai/ground/nav/** + ai/ground/GroundModel with javac --release 17 (no Minecraft types) together with the harness in
tools/ai/ground_nav/, then:
  1. runs every ScenarioLib scenario closed-loop (production GroundNavPilot / GroundPlatoon driving the kinematic SimTank stand-in at
     20 Hz under one shared GroundNavBudget) and requires every GATE line to PASS (arrival, collisions 0, step / slope stalls 0, side
     slope 0, deep water 0, unknown 0, clearance, optimal ratio, formation, fold / respread, road fraction, crest speed, plan ticks);
  2. mutation checks: each named mutation (--mutate=...) must make at least one of its scenarios FAIL;
  3. determinism: two runs of a scenario set give byte-identical replays;
  4. source constraints: ai/ground/nav has no Minecraft / Forge / VS imports, no lambdas / method references / anonymous or nested
     classes;
  5. writes docs/ai/assets/ground_nav/metrics.md (the metrics table) and two sample replays for GV-6.
Usage: python tools/ai/test_ground_nav.py [--keep DIR] [--no-mutate] [--only=a,b]
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
NAV = SRC / "ai/ground/nav"
MODEL = SRC / "ai/ground/GroundModel.java"
HARNESS = ROOT / "tools/ai/ground_nav"
ASSETS = ROOT / "docs/ai/assets/ground_nav"
PASS = FAIL = 0
# 墙钟门的机器校准：GroundNavHarness 开头打印 CALIB（固定地形派生层构建毫秒，3 次取最好）。GV-2 卡的门（p50 ≤ 1 ms、p99 ≤ 3.5 ms）在 GV-2 作者机上定；
# GV-INT 的容器跑 GV-2 原分支同一代码 eight_vehicles p50 1.16 ms（卡上 0.63）、platoon_bridge 0.89（0.49）、large_map 0.20（0.11）→ 本机慢 1.8×；
# 本机空载 CALIB 69 ms（有并行编译时 100），推得作者机 CALIB_REF ≈ 69 / 1.8 = 38。门槛按 max(1, CALIB / CALIB_REF) 放大：作者机上原门不变，慢机器按比例折算。
CALIB_REF = 38.0

# GV-20: the offline port of the game's terrain reader (tools/ai/ground_world/WorldClassify, the generator-built worlds' classifier) and its
# rule-by-rule cases (ClassifyCheck); the port must list the game's rule tags in the game's order; each port mutation must fail its case
WORLD = ROOT / "tools/ai/ground_world"
GAME_LEVEL = SRC / "ai/ground/GroundTerrainLevel.java"
GAME_COLUMN = SRC / "ai/ground/GroundColumnRead.java"
CLASSIFY_FILES = ["WorldBlocks.java", "WorldVoxels.java", "WorldClassify.java", "ClassifyCheck.java"]
CLASSIFY_DEPS = [SRC / "campaign/road/RoadDeck.java", SRC / "campaign/road/RoadMask.java", NAV / "GroundColumnFloor.java", NAV / "GroundCell.java"] + \
    [SRC / "vehicle/wheel" / (n + ".java") for n in ("TrackCrush", "TrackCrushTier", "TrackCrushBlock", "TrackCrushCandidate", "TrackCrushVerdict", "WheelVec",
                                                     "WheelBodyState", "WheelFrame", "WheelTuning", "WheelKind")]
CLASSIFY_MUTANTS = [
    ("隧道 / 桥面只在路面掩膜半径内取路面（2.5，GV-16 原值）", "WorldClassify.java", "deck.y(x, z, hardRadius);", "deck.y(x, z, 2.5);", "tunnel-shoulder"),
    ("桥面不认台阶半砖（只看样本路面高）", "WorldClassify.java", "		if (boreOpen(x, deck, z)) return deck;\n", "", "truss-step-slab"),
    ("只修 ROAD 列（桥面不修：桁架横梁读成墙）", "WorldClassify.java", "		if (d != RoadDeck.NONE && top > d - 1 + hullHeight) {",
     "		if (road == ROAD && d != RoadDeck.NONE && top > d - 1 + hullHeight) {", "truss-deck"),
    ("悬挂的栏杆 / 墙不算细（城镇人行道读成墙）", "WorldBlocks.java", "return k == GroundColumnFloor.SOLID && hangable && !full ? GroundColumnFloor.THIN : k;", "return k;",
     "hanging-fence"),
    ("悬挂层下只看 16 格", "../../../src/main/java/com/yourname/radaraddon/ai/ground/nav/GroundColumnFloor.java", "THIN_MAX = 2, SCAN = 32;", "THIN_MAX = 2, SCAN = 16;",
     "hanging-fence"),
    ("街面上的下半砖台阶当可碾矮墙（新城镇坡街主街被夹成 7 格）", "WorldClassify.java", "			if (step.collides() && step.top <= HALF_STEP) return false;\n", "",
     "street-slab-step"),
]


def rule_tags(text, kind="rule"):
    return re.findall(r"\[" + kind + r" ([a-z-]+)\]", text)


def classify_run(jc, jv, out, override=None):
    """Compiles the reader port (with one file replaced) and runs ClassifyCheck: {case: PASS?}."""
    out.mkdir(parents=True, exist_ok=True)
    files = [WORLD / f for f in CLASSIFY_FILES] + CLASSIFY_DEPS
    if override:
        files = [override[1] if f.resolve() == override[0].resolve() else f for f in files]
    r = subprocess.run([str(jc), "--release", "17", "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(out)] + [str(f) for f in files],
                       capture_output=True, text=True)
    if r.returncode != 0:
        return None, r.stdout + r.stderr
    r = subprocess.run([str(jv), "-cp", str(out), "ClassifyCheck"], capture_output=True, text=True)
    cases = {}
    for l in r.stdout.splitlines():
        if l.startswith("COLUMN classify-"):
            parts = l.split()
            cases[parts[1][len("classify-"):]] = parts[2] == "PASS"
    return cases, r.stdout


def classify_checks(jc, jv, tmp, mutate):
    cases, outp = classify_run(jc, jv, tmp / "classify")
    check(cases is not None and len(cases) >= 20, "GV-20 reader port + rule cases compile and run (%d cases)" % (len(cases) if cases else 0) + ("" if cases else ": " + outp[-1500:]))
    for name, ok in (cases or {}).items():
        check(ok, "GV-20 classify " + name + " (same rule as GroundTerrainLevel.classify)")
    game = rule_tags(GAME_LEVEL.read_text(encoding="utf-8")) + rule_tags(GAME_COLUMN.read_text(encoding="utf-8"))
    port = rule_tags((WORLD / "WorldClassify.java").read_text(encoding="utf-8"))
    check(game == port and len(game) >= 16, "GV-20 rule by rule: the port lists the game reader's rules in its order (game %s, port %s)" % (" ".join(game), " ".join(port)))
    gk = rule_tags(GAME_COLUMN.read_text(encoding="utf-8"), "kind")
    pk = rule_tags((WORLD / "WorldBlocks.java").read_text(encoding="utf-8"), "kind")
    check(gk == pk and len(gk) == 5, "GV-20 column kinds: GroundColumnRead.kind and the port in the same order (%s / %s)" % (" ".join(gk), " ".join(pk)))
    lv = GAME_LEVEL.read_text(encoding="utf-8")
    tunnel = lv[lv.find("[rule tunnel]"):lv.find("[rule empty]")]
    check("CampaignRoadQuery.hardRadius()" in tunnel and "boreFloor(" in tunnel and "road == CampaignRoadQuery.ROAD" not in tunnel,
          "GV-20 game tunnel rule: road surface within the hard width, bridges too, step-tolerant bore floor")
    col = GAME_COLUMN.read_text(encoding="utf-8")
    check("layerKind(chunk.getBlockState(pos.set(x, top, z)))" in col and "pastThin ? kind(st) : layerKind(st)" in col,
          "GV-20 game overhang rule: a hanging fence / wall / gate counts as thin in the top layer")
    if not mutate:
        return
    for name, fname, old, new, case in CLASSIFY_MUTANTS:
        src = (WORLD / fname).resolve()
        text = src.read_text(encoding="utf-8")
        if text.count(old) != 1:
            check(False, "GV-20 mutant %s: anchor found %d times" % (name, text.count(old)))
            continue
        mdir = tmp / ("cmut_" + str(abs(hash(name)) % 100000))
        mdir.mkdir(parents=True, exist_ok=True)
        mf = mdir / src.name
        mf.write_text(text.replace(old, new), encoding="utf-8")
        mc, _ = classify_run(jc, jv, mdir / "classes", (src, mf))
        caught = mc is None or not mc.get(case, True)
        check(caught, "GV-20 mutant %s makes classify %s FAIL" % (name, case))


MUTATIONS = [
    ("margin0", ["maze", "bridge_meeting", "platoon_bridge", "large_map"]),
    ("nocorner", ["dynamic_wall", "platoon_bridge", "platoon_forest_road"]),
    ("noside", ["hillside", "ridge_diag"]),
    ("step3", ["ledge", "cliff_terrace", "stairs"]),
    ("unknownok", ["unknown_block", "unknown_goal"]),
    ("nopredict", ["head_on", "crossing", "player_crossing"]),
    ("fordinf", ["river_bridge", "river_ford"]),
    ("noinvalidate", ["dynamic_wall", "crater_dynamic"]),
    ("nogradecap", ["ridge_climb"]),
]


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def tools():
    home = os.environ.get("JAVA_HOME")
    cands = ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]
    for cand in cands:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


def compile_all(jc, out):
    # GV-16: RoadDeck (campaign/road, pure) and its checks (tools/ai/ground_road: the other benches compile tools/ai/ground_nav without it)
    files = sorted(NAV.glob("*.java")) + [MODEL, SRC / "campaign/road/RoadDeck.java"] + sorted(HARNESS.glob("*.java")) \
        + sorted((ROOT / "tools/ai/ground_road").glob("*.java"))
    r = subprocess.run([str(jc), "--release", "17", "-encoding", "UTF-8", "-proc:none", "-Xlint:all", "-d", str(out)] + [str(f) for f in files],
                       capture_output=True, text=True)
    err = "\n".join(l for l in (r.stdout + r.stderr).splitlines() if "Picked up" not in l)
    return r.returncode == 0 and "warning" not in err, err


def run_harness(jv, out, args):
    r = subprocess.run([str(jv), "-cp", str(out), "GroundNavHarness"] + args, capture_output=True, text=True)
    lines = [l for l in (r.stdout + r.stderr).splitlines() if "Picked up" not in l]
    return r.returncode, lines


def parse(lines):
    results, gates = {}, {}
    for l in lines:
        if l.startswith("CALIB "):
            results["__calib__"] = float(l.split()[1])
        if l.startswith("RESULT "):
            parts = l.split()
            name = parts[1]
            results[name] = dict(p.split("=", 1) for p in parts[2:] if "=" in p)
        elif l.startswith("GATE "):
            parts = l.split(" ", 3)
            gates[parts[1]] = (parts[2] == "PASS", parts[3] if len(parts) > 3 else "")
    return results, gates


def source_checks():
    bad = []
    for f in sorted(NAV.glob("*.java")):
        text = f.read_text(encoding="utf-8")
        if re.search(r"import\s+(net\.minecraft|net\.minecraftforge|org\.valkyrienskies|org\.joml)", text):
            bad.append(f"{f.name}: forbidden import")
        code = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
        code = re.sub(r"//[^\n]*", "", code)
        code = re.sub(r'"(?:\\.|[^"\\])*"', '""', code)
        if "->" in code:
            bad.append(f"{f.name}: lambda")
        if "::" in code:
            bad.append(f"{f.name}: method reference")
        if re.search(r"new\s+[\w.<>]+\s*\([^)]*\)\s*\{", code):
            bad.append(f"{f.name}: anonymous class")
        decls = re.findall(r"^\s*(?:public|private|protected|static|final|abstract|\s)*\s*(class|interface|enum|record)\s+\w+", code, flags=re.M)
        if len(decls) != 1:
            bad.append(f"{f.name}: {len(decls)} type declarations (must be one top-level type)")
    return bad


def metrics_table(results, gates):
    cols = [("arrived", "到达"), ("status", "状态"), ("time", "用时s"), ("travelled", "路程m"), ("ratio", "路程/参考"), ("minClear", "最小离障m"),
            ("collisions", "碰撞"), ("side", "横坡违规"), ("stepStalls", "台阶停"), ("deep", "深水"), ("unknown", "未知"), ("vehGap", "车距m"),
            ("formMedian", "编队中位m"), ("planTicks", "首规划tick"), ("navMs_p50", "nav p50 ms"), ("navMs_p99", "nav p99 ms"), ("chunks", "块"), ("bytes", "字节")]
    out = ["| 场景 | 门 | " + " | ".join(c[1] for c in cols) + " |", "|" + "---|" * (len(cols) + 2)]
    for name, r in results.items():
        g = gates.get(name, (False, "?"))
        out.append("| %s | %s | " % (name, "PASS" if g[0] else "FAIL " + g[1]) + " | ".join(r.get(c[0], "") for c in cols) + " |")
    return "\n".join(out)


def main():
    keep = None
    mutate = True
    only = None
    for a in sys.argv[1:]:
        if a.startswith("--keep"):
            keep = Path(a.split("=", 1)[1]) if "=" in a else Path(tempfile.mkdtemp(prefix="gnav_"))
        if a == "--no-mutate":
            mutate = False
        if a.startswith("--only="):
            only = a[7:]
    jc, jv = tools()
    check(jc is not None, "javac and java available")
    if jc is None:
        sys.exit(1)
    tmp = keep or Path(tempfile.mkdtemp(prefix="gnav_"))
    out = tmp / "classes"
    out.mkdir(parents=True, exist_ok=True)
    ok, err = compile_all(jc, out)
    check(ok, "ai/ground/nav/** + GroundModel + harness compile with javac --release 17 -Xlint:all, no warnings" + ("" if ok else ": " + err[-2000:]))
    if not ok:
        sys.exit(1)
    # GV-16: the surface under a thin overhang (town tram wires) — unit cases of GroundColumnFloor.depth
    r = subprocess.run([str(jv), "-cp", str(out), "ColumnFloorCheck"], capture_output=True, text=True)
    r2 = subprocess.run([str(jv), "-cp", str(out), "RoadDeckCheck"], capture_output=True, text=True)
    cols = [l for l in (r.stdout + r2.stdout).splitlines() if l.startswith("COLUMN ")]
    for l in cols:
        check(" PASS " in l, "column floor " + l[7:])
    check(r.returncode == 0 and r2.returncode == 0 and len(cols) >= 22, "column floor checks ran (%d cases)" % len(cols))
    # GV-20: the generator-built worlds' classifier is the game's reader, rule by rule
    classify_checks(jc, jv, tmp, mutate and only is None)
    bad = source_checks()
    check(not bad, "source constraints (no MC/Forge/VS imports, no lambda / method ref / anonymous or nested classes): " + ("; ".join(bad) if bad else "ok"))
    # 1. scenarios
    replays = tmp / "replays"
    replays.mkdir(exist_ok=True)
    args = ["--replay=" + str(replays), "--frame=5"]
    if only:
        args.append("--only=" + only)
    rc, lines = run_harness(jv, out, args)
    results, gates = parse(lines)
    calib = results.pop("__calib__", None)
    factor = max(1.0, calib / CALIB_REF) if calib else 1.0
    check(rc == 0, "harness exits 0")
    print("INFO machine calibration %s ms (reference %.1f) -> wall-clock gates x %.2f" % ("%.1f" % calib if calib else "n/a", CALIB_REF, factor))
    check(len(results) >= 30 or only is not None, "scenario library has >= 30 scenarios (%d)" % len(results))
    for name in results:
        g = gates.get(name, (False, "no gate"))
        check(g[0], "scenario %s %s" % (name, g[1]))
    # budget / performance gates across all scenarios
    p99 = [float(r["navMs_p99"]) for r in results.values()]
    p50 = [float(r["navMs_p50"]) for r in results.values()]
    worst = max(p99) if p99 else 0
    check(worst <= 3.5 * factor, "nav wall-clock p99 over all scenarios <= 3.5 ms x %.2f on this machine (worst %.3f ms; GC / JIT pauses included, the in-game cap is the count budget + nanosPerTick)" % (factor, worst))
    check((max(p50) <= 1.0 * factor) if p50 else False, "nav wall-clock p50 of every scenario <= 1 ms x %.2f (all vehicles of a tick together, PL-007 invariant 2; worst %.3f)" % (factor, max(p50) if p50 else 0))
    for name in ("eight_vehicles", "large_map"):
        if name in results:
            check(int(results[name]["expandMax"]) <= 2200 and int(results[name]["terrainMax"]) <= 1024, "%s budget counts within caps (expand %s terrain %s)" % (name, results[name]["expandMax"], results[name]["terrainMax"]))
    ASSETS.mkdir(parents=True, exist_ok=True)
    (ASSETS / "metrics.md").write_text("# GV-2 场景指标（`python tools/ai/test_ground_nav.py` 自动生成）\n\n" + metrics_table(results, gates) + "\n", encoding="utf-8")
    for sample in ("hills_gentle", "platoon_bridge"):
        src = replays / (sample + ".json")
        if src.exists():
            (ASSETS / "replays").mkdir(exist_ok=True)
            shutil.copy(src, ASSETS / "replays" / (sample + ".json"))
    # 2. mutations
    if mutate and only is None:
        for name, scen in MUTATIONS:
            rc, ml = run_harness(jv, out, ["--only=" + ",".join(scen), "--mutate=" + name])
            _, mg = parse(ml)
            failed = [s for s in scen if s in mg and not mg[s][0]]
            check(len(failed) > 0, "mutation %s makes %s FAIL (%s)" % (name, "/".join(scen), ", ".join("%s: %s" % (s, mg[s][1]) for s in failed) if failed else "nothing failed"))
    # 3. determinism
    if only is None:
        det = ["hills_gentle", "head_on", "platoon_bridge", "stuck_trap"]
        ra, rb = tmp / "det_a", tmp / "det_b"
        ra.mkdir(exist_ok=True)
        rb.mkdir(exist_ok=True)
        run_harness(jv, out, ["--only=" + ",".join(det), "--replay=" + str(ra)])
        run_harness(jv, out, ["--only=" + ",".join(det), "--replay=" + str(rb)])
        same = all((ra / (d + ".json")).read_bytes() == (rb / (d + ".json")).read_bytes() for d in det)
        check(same, "determinism: two runs of %s give byte-identical replays" % "/".join(det))
    print("test_ground_nav: pass=%d fail=%d" % (PASS, FAIL))
    if keep:
        print("kept:", tmp)
    else:
        shutil.rmtree(tmp, ignore_errors=True)
    sys.exit(0 if FAIL == 0 else 1)


if __name__ == "__main__":
    main()
