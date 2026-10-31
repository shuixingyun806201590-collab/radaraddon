#!/usr/bin/env python3
"""Naval gun fixes 10-31 (user): AP/APHE layer breach 3x3, shells keep flying through unloaded chunks, firing sound fallback.

Source/wiring checks with mutants (Minecraft, CBC and VS are not available offline). Live game NOT_RUN.
"""
import json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def breach_rows(src):
    body = src.split("public static boolean punchLayer(Level level,BlockPos center,Direction face,double doseScale)")[1]
    return [
        ("HOLE_RADIUS=1;" in src, "breach: radius 1 (3x3)"),
        ("for(int a=-HOLE_RADIUS;a<=HOLE_RADIUS;a++)for(int b=-HOLE_RADIUS;b<=HOLE_RADIUS;b++)" in body, "breach: walks the 3x3 square"),
        ("case X->center.offset(0,a,b);" in body and "case Y->center.offset(a,0,b);" in body and "case Z->center.offset(a,b,0);" in body,
         "breach: square lies in the plane of the hit face"),
        ("boolean cleared=server.getBlockState(center).isAir();" in body and body.index("boolean cleared") < body.index("for(int a="),
         "breach: only the hit cell decides whether the shell carries on"),
        ("breakSolid(server,p,doseScale)" in body, "breach: ring cells get the same spare-energy dose"),
    ]


def fallback_rows(fb, fx):
    return [
        ("event.loadedFromDisk()" in fb and "shell.tickCount > MAX_AGE" in fb, "fallback: only fresh shots, never reloaded shells"),
        ("PENDING.add(" in fb and "TickEvent.Phase.END" in fb, "fallback: decided at tick end (shoot/addFreshEntity order does not matter)"),
        ("NavalGunFx.firedNear(level, world, SAME_SHOT)" in fb, "fallback: skipped when the hook already sent FIRE near the shell"),
        ("noteFire(level, at);" in fx and "if (kind == NavalGunFxKinds.FIRE) {" in fx, "FX: every FIRE packet is noted for the dedupe"),
        ("RECENT_FIRES" in fx and "now - recentTick > 1" in fx, "FX: all fires of the tick are kept (salvo), cleared after a tick"),
        ("[NavalFx]" in fb and "logged = true" in fb, "fallback: logs once that the fireShot hook did not run"),
    ]


breach = (J / "munitions/big_cannon/NavalShellBreach.java").read_text(encoding="utf-8")
fb = (J / "cannon/naval/NavalFireFxFallback.java").read_text(encoding="utf-8")
fx = (J / "cannon/naval/NavalGunFx.java").read_text(encoding="utf-8")
for ok, what in breach_rows(breach) + fallback_rows(fb, fx):
    check(ok, what)
app = (J / "munitions/big_cannon/NavalApImpact.java").read_text(encoding="utf-8")
check("NavalShellBreach.punchLayer(level, pos, hit.getDirection(), scale)" in app, "AP shell (APHE) and AP shot breach through the 3x3 punch")
check(re.search(r"^record NavalFireFxPending\(", (J / "cannon/naval/NavalFireFxPending.java").read_text(encoding="utf-8"), re.M) is not None,
      "pending shot is a top-level record")
tag = json.loads((ROOT / "src/main/resources/data/radaraddon/tags/entity_types/chunkload_weapons.json").read_text(encoding="utf-8"))
ids = {v if isinstance(v, str) else v["id"] for v in tag["values"]}
for i in ("naval_ap_shell", "naval_he_shell", "naval_nuke_shell", "naval_ap_shot"):
    check("radaraddon:" + i in ids, f"far flight: {i} gets WeaponFlightChunkSupport tickets")

mutants = {
    "1x1 hole": (breach_rows, breach, "HOLE_RADIUS=1;", "HOLE_RADIUS=0;"),
    "ring decides": (breach_rows, breach, "boolean cleared=server.getBlockState(center).isAir();", "boolean cleared=true;"),
    "no dedupe": (lambda s: fallback_rows(s, fx), fb, "NavalGunFx.firedNear(level, world, SAME_SHOT)", "false"),
    "reloaded shells": (lambda s: fallback_rows(s, fx), fb, "event.loadedFromDisk() || ", ""),
}
for name, (rows, src, a, b) in mutants.items():
    m = src.replace(a, b, 1)
    check(m != src and not all(ok for ok, _ in rows(m)), f"mutant caught: {name}")

print(f"test_naval_gun_1031: {'PASS' if not fails else 'FAIL'} ({fails} failed); live game NOT_RUN")
sys.exit(1 if fails else 0)
