#!/usr/bin/env python3
# SOLDIER-4D1 code review probes (reviewer, 11-18): planted differences equiv_4d1.py must catch. Usage (only in a throwaway clone at the 4D1 head bcb6d0b52: git clone --shared, git checkout bcb6d0b52): python tools/ai/soldier/equiv_4d1_probes.py <clone root>
"""Apply one mutation at a time to the scratch clone, run equiv_4d1.py, report caught / MISSED, restore."""
import pathlib, subprocess, sys
REPO = pathlib.Path(sys.argv[1])
PKG = REPO / "src/main/java/com/yourname/radaraddon/campaign/soldier"
M = [
 # (id, file, old, new, note)
 ("S1", "SiegeSoldier.java", "public double goalX() {\n        return goalX;", "public double goalX() {\n        return goalZ;", "goalX() returns goalZ"),
 ("S2", "SiegeSoldier.java", "public int squad() {\n        return squad;", "public int squad() {\n        return member;", "squad() returns member"),
 ("S3", "SiegeSoldier.java", "public long stamp() {\n        return SoldierSide.stamp(SoldierSide.ENEMY, town);", "public long stamp() {\n        return SoldierSide.ENEMY;", "stamp() returns 0 (ENEMY) -> no stamps"),
 ("S4", "SiegeSoldier.java", "public int side() {\n        return SoldierSide.ENEMY;", "public int side() {\n        return member;", "side() returns member"),
 ("S5", "SiegeSoldier.java", "            discard();\n        }\n    }", "        }\n            discard();\n    }", "discard() moved out of the if in tick()"),
 ("S6", "SiegeSoldier.java", "                clientChanged = tickCount;\n            }", "            }\n                clientChanged = tickCount;", "clientChanged moved out of inner if"),
 ("S7", "SiegeSoldier.java", "if (hit) lastHurt = tickCount;", "if (hit) {} lastHurt = tickCount;", "lastHurt set even when not hit (extra braces)"),
 ("D1", "SoldierDamage.java", " || FarCoordEntityGuard.isForgeFakePlayer(p)) return;", ") return;", "attack filter: fake-player guard dropped"),
 ("D2", "SoldierDamage.java", "if (isShot(d) || !(d.getEntity()", "if (!(d.getEntity()", "attack filter: isShot guard dropped"),
 ("D3", "SoldierDamage.java", "s.side() != SoldierSide.ENEMY || FarCoordEntityGuard.isForgeFakePlayer(p)) return;", "s.side() != SoldierSide.ENEMY || FarCoordEntityGuard.isForgeFakePlayer(p)) {}", "attack filter: return removed"),
 ("T1", "SoldierThreatEvents.java", 'SoldierSide.NONE, e.getPersistentData().contains("CampaignSource"));', 'SoldierSide.NONE, false);', "own(): stamp ignored"),
 ("T2", "SoldierThreatEvents.java", "return e != null && SoldierSide.own(", "return SoldierSide.own(", "own(): null guard dropped (NPE on exploder == null)"),
 ("G1", "SiegeGroup.java", "public void sighted(SoldierBody b, Vec3 aim, UUID person, long ship, ServerLevel l, long now)", "public void sighted(SoldierBody b, Vec3 aim, UUID person, long now, ServerLevel l, long ship)", "sighted: ship/now params swapped in the impl"),
 ("G2", "SiegeGroup.java", "public boolean friendInLine(SoldierBody b, Vec3 eye, Vec3 aim)", "public boolean friendInLine(SoldierBody b, Vec3 aim, Vec3 eye)", "friendInLine: eye/aim params swapped in the impl"),
 ("G3", "SiegeGroup.java", "return SiegeInfantry.of(of(b).town());", "return SiegeInfantry.of(of(b).squad());", "mates: wrong key (contract test should catch)"),
 ("G4", "SoldierGroup.java", "default boolean mayThink(SoldierBody b) {\n        return true;", "default boolean mayThink(SoldierBody b) {\n        return false;", "mayThink default false -> brain never runs"),
 ("G5", "SiegeGroup.java", "    private static SiegeSoldier of(SoldierBody b) {", "    @Override\n    public boolean mayThink(SoldierBody b) {\n        return ((SiegeSoldier) b).town() > 3;\n    }\n\n    private static SiegeSoldier of(SoldierBody b) {", "SiegeGroup overrides mayThink"),
 ("G6", "SiegeGroup.java", "if (o == s || !o.isAlive()) continue;", "if (o == s || !o.isAlive() || o.squad != s.squad) continue;", "friendInLine squad filter (should be caught)"),
 ("B1", "SoldierBrainGoal.java", "Math.hypot(s.getX() - body.goalX(), s.getZ() - body.goalZ()) <= AT_GOAL", "Math.hypot(s.getX() - body.goalZ(), s.getZ() - body.goalX()) <= AT_GOAL", "BrainGoal goalX/goalZ swapped (should be caught)"),
 ("B2", "SoldierBrainGoal.java", "if (o == body || !o.mob().isAlive() || o.squad() != body.squad()) continue;", "if (!o.mob().isAlive() || o.squad() != body.squad()) continue;", "nearestMate: self not skipped (should be caught)"),
 ("B3", "SoldierBrainGoal.java", "<= 3;", "<= 4;", "atSearch threshold (should be caught)"),
 ("F1", "SoldierFire.java", 'if (soldier.stamp() != 0) r.getPersistentData()', 'if (soldier.stamp() == 0) r.getPersistentData()', "rocket stamp guard inverted (should be caught)"),
 ("I1", "SiegeInfantry.java", "s.member() < who.member()", "s.member() > who.member()", "call(): leader order (should be caught)"),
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
    p.write_text(t.replace(old, new, 1), encoding="utf-8")
    try:
        r = subprocess.run([sys.executable, "tools/ai/soldier/equiv_4d1.py"], cwd=REPO, capture_output=True, text=True)
        last = (r.stdout.strip().splitlines() or ["?"])[-1]
        verdict = "caught" if r.returncode != 0 else "MISSED"
        detail = [l for l in r.stdout.splitlines() if l.startswith("  ")][:2]
        print(f"{mid}: {verdict:6s} ({last}) - {note}" + ("" if not r.stderr.strip() else " [stderr: " + r.stderr.strip().splitlines()[-1] + "]"))
        for d in detail: print("      " + d)
    finally:
        p.write_text(t, encoding="utf-8")
