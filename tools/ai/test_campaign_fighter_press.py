"""AGGR-1 (user 11-05): campaign noxes fighters press the player instead of holding a missile standoff.

Compiles the production CampaignFighterPress with two probes (tools/ai/campaign_fighter_press/):
  PressUnit - table checks on the real class (who flies it, fire gates, evade caps);
  PressSim  - top-down bench, four player paths x two loads, BEFORE (port of the old graph BVR path: makeBvrMix +
              applyBvrEnvelope + tickBvr + fireBvrFar / fireFox2) against AFTER (the production class).
Then pins FighterAirPilot: the old envelope / fire / save code is byte-identical to the base revision, and the new branch
runs only for a campaign FIGHTER noxes unit that is not the ace. Last, mutants of the production class must each fail.

Run: python tools/ai/test_campaign_fighter_press.py [--verbose]
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PROD = SRC / "ai/CampaignFighterPress.java"
PROBES = ROOT / "tools/ai/campaign_fighter_press"
BASE = "b7c1eed4"  # integrate-20261014 head AGGR-1 started from
VERBOSE = "--verbose" in sys.argv
PASS = FAIL = 0


def check(ok, what, quiet=False):
    global PASS, FAIL
    if ok:
        PASS += 1
        if VERBOSE and not quiet:
            print("OK  ", what)
    else:
        FAIL += 1
        if not quiet:
            print("FAIL", what)
    return ok


def build_and_run(prod_text):
    """Compile prod + probes; return (unit lines, sim runs)."""
    tmp = Path(tempfile.mkdtemp(prefix="aggr1_"))
    try:
        src = tmp / "src"
        src.mkdir()
        (src / "CampaignFighterPress.java").write_text(prod_text, encoding="utf-8")
        for f in ("PressSim.java", "PressUnit.java"):
            shutil.copy(PROBES / f, src / f)
        out = tmp / "out"
        r = subprocess.run(["javac", "-nowarn", "-d", str(out)] + [str(p) for p in src.glob("*.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return None, None, r.stderr
        unit = subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.ai.PressUnit"],
                              capture_output=True, text=True).stdout.splitlines()
        sim = subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.ai.PressSim"],
                             capture_output=True, text=True).stdout.splitlines()
        runs = [json.loads(l) for l in sim if l.startswith("{")]
        return unit, runs, ""
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


TICKS = 3000
OPEN_MAX = 300.0
TOL = 6.0  # one tick of separation at 58 blocks/s, both aircraft


def acceptance(runs, side, quiet=False):
    """The 11-05 acceptance on one variant ('after' must pass all; 'before' is expected to fail some). Returns fail count."""
    global PASS, FAIL
    p0, f0 = PASS, FAIL
    rs = [r for r in runs if r["variant"] == side]
    for r in rs:
        tag = f"{side} {r['scen']} {r['load']}"
        check(r["thirds"][0] > r["thirds"][2], f"{tag}: range falls over the fight (thirds {r['thirds']})", quiet)
        check(all(s[1] >= 85.0 for s in r["shots"]), f"{tag}: no missile under the 85 m safety minimum", quiet)
        check(r["evadeCount"] <= 3, f"{tag}: at most 3 evades (got {r['evadeCount']})", quiet)
        check(all(e[2] <= OPEN_MAX + TOL for e in r["evades"]),
              f"{tag}: every evade opens at most 300 (got {[e[2] for e in r['evades']]})", quiet)
    mean = sum(r["mean"] for r in rs) / len(rs)
    radar = [s[1] for r in rs for s in r["shots"] if s[0] == "RADAR"]
    top = sum(1 for x in radar if x >= 1600.0) / max(1, len(radar))
    check(top <= 0.70, f"{side}: radar launches not concentrated at long range (share >=1600 m: {top:.2f})", quiet)
    check(any(x < 800.0 for x in radar), f"{side}: radar missiles also go out inside 800 m", quiet)
    ended = [e for r in rs for e in r["evades"] if e[1] <= TICKS - 300]
    back = sum(1 for e in ended if e[4] < e[3]) / max(1, len(ended))
    check(back >= 0.75, f"{side}: closes again within 15 s after an evade ({back:.2f} of {len(ended)})", quiet)
    check(max([e[2] for e in ended] or [0]) >= 150.0,
          f"{side}: an evade can open the range (largest {max([e[2] for e in ended] or [0]):.0f})", quiet)
    return FAIL - f0, mean, top, radar


def main():
    if shutil.which("javac") is None:
        print("SKIP: no javac")
        return 0
    prod = PROD.read_text(encoding="utf-8")
    unit, runs, err = build_and_run(prod)
    if unit is None:
        print("compile failed\n" + err)
        return 1
    for line in unit:
        if line.startswith("OK ") or line.startswith("FAIL "):
            check(line.startswith("OK "), "unit: " + line.split(" ", 1)[1])
    check(len(runs) == 16, f"bench ran 16 runs (got {len(runs)})")

    global PASS, FAIL
    fa, mean_a, top_a, radar_a = acceptance(runs, "after")
    p0, f0 = PASS, FAIL
    fb, mean_b, top_b, radar_b = acceptance(runs, "before", quiet=True)
    PASS, FAIL = p0, f0  # the BEFORE model is expected to fail: counted once below
    check(fb > 0, f"the BEFORE model fails the 11-05 acceptance ({fb} checks) - the regression the bench catches")
    check(mean_a <= 0.85 * mean_b, f"mean range: after {mean_a:.0f} <= 0.85 x before {mean_b:.0f}")
    print(f"bench: mean range before {mean_b:.0f} after {mean_a:.0f}; radar launches >=1600 m: before {top_b:.2f} "
          f"after {top_a:.2f}; radar launch ranges before {sorted(int(x) for x in radar_b)} after {sorted(int(x) for x in radar_a)}")
    for r in runs:
        if VERBOSE or r["variant"] == "after":
            print(f"  {r['variant']:6} {r['scen']:6} {r['load']}: thirds {r['thirds']} mean {r['mean']} "
                  f"shots {[(s[0], int(s[1])) for s in r['shots']]} evades {r['evadeCount']} open {[e[2] for e in r['evades']]} "
                  f"hitsTaken {r['hitsTaken']}")
    pins()
    mutants(prod)
    print(f"PASS {PASS} FAIL {FAIL}")
    return 1 if FAIL else 0


def body(text, head):
    i = text.find(head)
    if i < 0:
        return ""
    j = text.find("\n\t}\n", i)
    return text[i:j if j > 0 else len(text)]


def pins():
    pilot = (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8")
    try:
        base = subprocess.run(["git", "show", f"{BASE}:src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java"],
                              cwd=ROOT, capture_output=True, text=True, check=True).stdout
    except (subprocess.CalledProcessError, FileNotFoundError):
        print("SKIP pins: no git base", BASE)
        return
    # Scope, robust to other merges on the integration line: the press is used only by FighterAirPilot (and itself);
    # FighterAirPilot's old envelope / fire / save code is pinned byte for byte below.
    users = sorted(str(f.relative_to(SRC)).replace("\\", "/") for f in SRC.rglob("*.java")
                   if "CampaignFighterPress" in f.read_text(encoding="utf-8", errors="replace"))
    check(PROD.exists() and users == ["ai/CampaignFighterPress.java", "ai/FighterAirPilot.java"],
          f"only FighterAirPilot uses CampaignFighterPress ({users})")
    for head in ("private void applyBvrEnvelope(double range, long myId)", "private void applyFox2Envelope(double range, long myId)",
                 "private void applyShipPass(double range)", "private void applyGraphFire(", "private boolean fireBvrFar(",
                 "private boolean fireFox2(",
                 # launch() left out: GPT special-bombs-ir (11-05) made FOX-2 wait for a real thermal capture in launchLegacy;
                 # the press still goes through launch() (contract below), its body is no longer this card's to pin.
                 "private void tickFox2(", "private void steerDefendLine(", "private void gunToward(", "public void save(CompoundTag tag)",
                 "public void load(CompoundTag tag)", "private boolean tickAcm(", "private boolean acmEligible("):
        b0, b1 = body(base, head), body(pilot, head)
        check(b0 != "" and b0 == b1, f"pilot: {head.split('(')[0].split()[-1]} unchanged from {BASE}")
    guard = "\t\tif (pressAct >= 0) {\n\t\t\ttickPress(sl, worldPosition, myId);\n\t\t\treturn;\n\t\t}\n"
    tb0, tb1 = body(base, "private void tickBvr("), body(pilot, "private void tickBvr(")
    check(tb1.replace(guard, "", 1) == tb0 and tb1.count("pressAct") == 1,
          "pilot: tickBvr = the press guard + the old body, byte for byte")
    mg = "\t\tif (pressAct == CampaignFighterPress.ACT_EVADE) {\n\t\t\tsteerPressEvade(sl, ship, worldPosition);\n\t\t\treturn;\n\t\t}\n"
    am0, am1 = body(base, "private void applyGraphMotion("), body(pilot, "private void applyGraphMotion(")
    check(am1.replace(mg, "", 1) == am0, "pilot: applyGraphMotion = the old body + only the press evade branch")
    sets = [m.start() for m in re.finditer(r"\bpressAct = ", pilot)]
    rg, ap = body(pilot, "private void refreshGraph("), body(pilot, "private void applyPress(")
    check(len(sets) == 4 and "private int pressAct = -1;" in pilot and rg.count("pressAct = -1;") == 1 and ap.count("pressAct = ") == 2,
          "pilot: pressAct reset every refreshGraph, set only in applyPress")
    check(rg.find("pressAct = -1;") < rg.find("DsProgram prog"), "pilot: the reset runs before any early return of refreshGraph")
    check(rg.count("applyPress(") == 1 and rg.find("applyPress(") > rg.find("applyBvrEnvelope(range, myId);"),
          "pilot: applyPress runs after the old envelopes, on the non-helicopter path")
    check(len(re.findall(r"\bpressOn = ", pilot)) == 1 and "pressOn = pressWanted(sl, myId);" in ap,
          "pilot: pressOn only from pressWanted")
    check("if (!pressOn || DsContactKind.ship(tgtKind) || targetShipId == 0L" in ap,
          "pilot: off for every other hull and for ship targets")
    pw = body(pilot, "private boolean pressWanted(")
    check("CampaignRuntime.unit(sl, myId)" in pw and "CampaignKind.FIGHTER" in pw and "u.ace" in pw
          and "CampaignFighterPress.eligible(" in pw and "CampaignFighterPress.ON" in pw,
          "pilot: wanted only for a live campaign FIGHTER unit, ace excluded, switch honoured")
    tp = body(pilot, "private void tickPress(")
    check("launch(sl, worldPosition, ir, ir)" in tp and "benchHoldFire(myId)" in tp and "press.fired(" in tp,
          "pilot: press shots go through the same launch() gates (nose, path, rack, bench hold)")
    for other in ("campaign/AcePilot.java", "ai/tac/TacPlanner.java", "ai/tac/GaPlanner.java", "ai/tac/HeliPlanner.java",
                  "ai/BvrAirPilot.java", "deadlystrike/DsGraphProgram.java"):
        check("CampaignFighterPress" not in (SRC / other).read_text(encoding="utf-8"), f"{other} does not use the press")


MUTANTS = [
    ("safety minimum dropped", "|| range < SAFE_MIN) return WPN_NONE;", ") return WPN_NONE;"),
    ("old 800 m radar band back", "|| range < SAFE_MIN) return WPN_NONE;", "|| range < SAFE_MIN || radarLeft > 0 && range < 800.0) return WPN_NONE;"),
    ("no evade count cap", "if (inbound && evades < MAX_EVADES && now >= cooldownUntil) {", "if (inbound && now >= cooldownUntil) {"),
    ("no evade cooldown", "if (inbound && evades < MAX_EVADES && now >= cooldownUntil) {", "if (inbound && evades < MAX_EVADES) {"),
    ("no 300 open cap", "if (lastOpen >= EVADE_OPEN_MAX || evadeTicks", "if (evadeTicks"),
    ("no evade time cap", "|| evadeTicks >= EVADE_MAX_TICKS", ""),
    ("ace allowed", "|| ace ||", "||"),
    ("non-campaign hulls allowed", "|| !campaignUnit ||", "||"),
    ("fire everything at once", "if (roundFlying || now < nextShot) return WPN_NONE;", "if (roundFlying) return WPN_NONE;"),
    ("standoff kept (face only beyond 800)", "return range <= GUN_HORIZ ? ACT_GUN : ACT_FACE;",
     "return range <= GUN_HORIZ ? ACT_GUN : range < 800.0 ? ACT_BREAK : ACT_FACE;"),
]


def mutants(prod):
    global PASS, FAIL
    for name, old, new in MUTANTS:
        if prod.count(old) != 1:
            check(False, f"mutant '{name}': anchor not found once")
            continue
        p0, f0 = PASS, FAIL
        unit, runs, err = build_and_run(prod.replace(old, new, 1))
        if unit is None:
            PASS, FAIL = p0, f0
            check(False, f"mutant '{name}' does not compile: {err[:200]}")
            continue
        bad = sum(1 for l in unit if l.startswith("FAIL "))
        if runs:
            bad += acceptance(runs, "after", quiet=True)[0]
        PASS, FAIL = p0, f0
        check(bad > 0, f"mutant '{name}' is caught ({bad} failing checks)")


if __name__ == "__main__":
    sys.exit(main())
