#!/usr/bin/env python3
# SOLDIER-4D1 code review probes (reviewer, 11-18): planted differences equiv_4d1.py must catch. Usage (only in a throwaway clone at the 4D1 head bcb6d0b52: git clone --shared, git checkout bcb6d0b52): python tools/ai/soldier/equiv_4d1_probes2.py <clone root>
"""r2 probes: new mutations aimed at the r2 equivalence script (marker whitelist, contracts). Same mechanics as mut_equiv.py."""
import pathlib, subprocess, sys
REPO = pathlib.Path(sys.argv[1])
PKG = REPO / "src/main/java/com/yourname/radaraddon/campaign/soldier"
CALL = "        if (aim != null) body.group().sighted(body, aim, person, ship, l, l.getGameTime());\n"
M = [
 ("H1", "SoldierBrainGoal.java", CALL + "        body.group().visited(body);\n", "        body.group().visited(body);\n" + CALL, "sighted moved after visited (order swap)"),
 ("H2", "SoldierBrainGoal.java", "            look(l, squadOf(), now);\n", "            look(l, squadOf(), now);\n" + CALL.replace("        ", "            ", 1), "sighted called a 2nd time from tick() after look()"),
 ("H3", "SoldierBrainGoal.java", CALL, CALL + CALL, "sighted called twice in a row"),
 ("H4", "SoldierBrainGoal.java", CALL + "        body.group().visited(body);\n", "        body.group().visited(body);\n", "sighted removed from look() (CALLS_NEW should catch)"),
 ("H5", "SoldierBrainGoal.java", CALL, "", "sighted removed, re-added in tick() before look()"),
 ("H6", "SiegeSoldier.java", "public PathfinderMob mob() {\n        return this;", "public PathfinderMob mob() {\n        return null;", "mob() returns null"),
 ("H7", "SoldierFire.java", "if (soldier.stamp() != 0) arrow.getPersistentData()", "if (soldier.stamp() == 0) arrow.getPersistentData()", "launch stamp guard inverted (contract has 2 copies)"),
]
only = set(sys.argv[2:])
# guards (4D1 review r3): edits files in place - never on a tree with uncommitted work; and the untouched tree must be EQUIVALENT
# first, else every probe would report "caught" for nothing
if subprocess.run(["git", "status", "--porcelain"], cwd=REPO, capture_output=True, text=True).stdout.strip():
    sys.exit("refusing: the tree has uncommitted changes (run in a throwaway clone at bcb6d0b52)")
if subprocess.run([sys.executable, "tools/ai/soldier/equiv_4d1.py"], cwd=REPO, capture_output=True, text=True).returncode != 0:
    sys.exit("refusing: equiv_4d1.py is not EQUIVALENT on the untouched tree (only valid at the 4D1 head bcb6d0b52)")
for mid, f, old, new, note in M:
    if only and mid not in only: continue
    p = PKG / f
    t = p.read_text(encoding="utf-8")
    if t.count(old) != 1:
        print(f"{mid}: anchor count {t.count(old)} - skipped ({note})"); continue
    t2 = t.replace(old, new, 1)
    if mid == "H5":   # re-add before look() in tick()
        a = "            look(l, squadOf(), now);\n"
        t2 = t2.replace(a, CALL.replace("        ", "            ", 1) + a, 1)
    p.write_text(t2, encoding="utf-8")
    try:
        r = subprocess.run([sys.executable, "tools/ai/soldier/equiv_4d1.py"], cwd=REPO, capture_output=True, text=True)
        verdict = "caught" if r.returncode != 0 else "MISSED"
        bad = [l for l in r.stdout.splitlines() if "FAILED" in l or l.startswith("  ")][:3]
        print(f"{mid}: {verdict:6s} - {note}")
        for d in bad: print("      " + d[:160])
    finally:
        p.write_text(t, encoding="utf-8")
