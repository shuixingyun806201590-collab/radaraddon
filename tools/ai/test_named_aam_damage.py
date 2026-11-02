#!/usr/bin/env python3
"""Named AAM damage (user 11-02: "players say some missiles still do no damage, looks like R37").

Server 0.1.5.4 @ a9742c93. Logs 11-01: `[MissileDetonate] reason=unloaded_target_fallback r37m_missile ...` with no
[weapon-destruction] blast line, no `blast start cancelled`, no [fleet-burst] line. Card:
docs/ai/tasks/2026-11-02-named-aam-damage.md.

What this proves offline (real production classes compiled with javac; Minecraft/VS are not available):
  E1  DestructionTrace.line() returns null for an air burst that touches no ship and doses nothing. So "no blast line"
      is NOT evidence that the blast was refused: a burst at an unloaded hull prints nothing either. NavalWarhead also
      logged nothing on success, so a refusal and a harmless burst were indistinguishable.
  E2  In the MissileGuidanceSystem path isArmed() is the gate of the fuze itself (guideMissile: canDetonate = armed &&
      !ownHull) and is evaluated again in NavalWarhead.explode in the same tick: the unloaded_target_fallback round
      cannot have been refused as unarmed there (source check).
  R1  Contact / proximity at close range: named AAM / air-defence rounds used the generic 25-tick arming time; an
      R-37M at a target ~120 blocks out arrives around tick 21 (FleetRound kinematics) unarmed -> NavalWarhead refuses
      it silently, stopDud breaks it up: no damage. Fixed: MunitionArmingRule.AIR_DEFENSE_TICKS = 8 (AI AAMs: 8/12).
  R2  Every early return of NavalWarhead.explode / WeaponDestruction.beginTerminal now logs a throttled reason line,
      and a real NavalWarhead burst logs NAVAL-DETONATE with target id and whether its hull was loaded.
  G   Own-ship guards unchanged (occupyingLaunchShip in isArmed, isOwnShipBlast in BombexplodeProcedure and MGS,
      12-block ground-launch distance, generic ARMING_TICKS 25 for everything else).

Run: python tools/ai/test_named_aam_damage.py              (current tree)
     python tools/ai/test_named_aam_damage.py --rev 024cb3e4  (old code: must FAIL)
     python tools/ai/test_named_aam_damage.py --mutants       (each mutant must be caught)
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
FILES = {
    "rule": J + "MunitionArmingRule.java",
    "safety": J + "BreadMissileVsSafety.java",
    "naval": J + "fleet/NavalWarhead.java",
    "diag": J + "fleet/FleetBurstDiag.java",
    "wd": J + "destruction/WeaponDestruction.java",
    "throttle": J + "destruction/DiagThrottle.java",
    "trace": J + "destruction/DestructionTrace.java",
    "round": J + "fleet/FleetRound.java",
    "mgs": J + "MissileGuidanceSystem.java",
    "bomb": J + "bread/procedures/BombexplodeProcedure.java",
    "entity": J + "fleet/FleetCruisemissileEntity.java",
}


def load(rev):
    out = {}
    for k, p in FILES.items():
        if rev is None:
            f = ROOT / p
            out[k] = f.read_text(encoding="utf-8") if f.exists() else None
        else:
            r = subprocess.run(["git", "show", f"{rev}:{p}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
            out[k] = r.stdout if r.returncode == 0 else None
    return out


def body(src, sig, end="\n\t}\n"):
    if not src:
        return ""
    i = src.find(sig)
    if i < 0:
        return ""
    j = src.find(end, i)
    return src[i:j if j > 0 else len(src)]


HARNESS = r'''package com.yourname.radaraddon.destruction;
public class NamedAamHarness {
    public static void main(String[] a) {
        String mode = a[0];
        if (mode.equals("arm")) {
            // override, max, podDefault, airDefense
            System.out.println(com.yourname.radaraddon.MunitionArmingRule.ticks(Integer.parseInt(a[1]), 100,
                Integer.parseInt(a[2]), Boolean.parseBoolean(a[3])));
        } else if (mode.equals("trace")) {
            String l = DestructionTrace.line("abcd1234", 9068.3, 162.1, -13237.4, 10, 128, "", "", 0, 0, 0, 0, 0, 0, 3,
                0, 0, 0, 0, 0, 0, "");
            System.out.println(l == null ? "NULL" : l);
            String s = DestructionTrace.line("abcd1234", 9068.3, 162.1, -13237.4, 10, 128, "1091", "", 40, 40, 0, 0, 3, 3, 3,
                0, 0, 0, 0, 0, 0, "");
            System.out.println(s == null ? "NULL" : "LINE");
        } else if (mode.equals("throttle")) {
            System.out.println(DiagThrottle.allow("k", 10_000L) + " " + DiagThrottle.allow("k", 10_100L) + " "
                + DiagThrottle.allow("k", 10_200L) + " " + DiagThrottle.allow("k", 11_100L) + " " + DiagThrottle.allow("j", 11_100L));
        }
    }
}
'''


def java_run(src, args):
    """Compile the real pure classes (MunitionArmingRule, DiagThrottle, DestructionTrace) and run the harness."""
    with tempfile.TemporaryDirectory(prefix="named-aam-") as tmp:
        root = Path(tmp)
        files = {
            "com/yourname/radaraddon/destruction/NamedAamHarness.java": HARNESS,
            "com/yourname/radaraddon/destruction/DestructionTrace.java": src["trace"],
        }
        if src["rule"]:
            files["com/yourname/radaraddon/MunitionArmingRule.java"] = src["rule"]
        else:
            files["com/yourname/radaraddon/destruction/NamedAamHarness.java"] = HARNESS.replace(
                "com.yourname.radaraddon.MunitionArmingRule.ticks(Integer.parseInt(a[1]), 100,\n                Integer.parseInt(a[2]), Boolean.parseBoolean(a[3]))",
                "-999")
        if src["throttle"]:
            files["com/yourname/radaraddon/destruction/DiagThrottle.java"] = src["throttle"]
        else:
            files["com/yourname/radaraddon/destruction/NamedAamHarness.java"] = files[
                "com/yourname/radaraddon/destruction/NamedAamHarness.java"].replace(
                'System.out.println(DiagThrottle.allow("k", 10_000L)', 'System.out.println("missing" //').replace(
                ' + " " + DiagThrottle.allow("j", 11_100L));', ');').replace(
                '+ DiagThrottle.allow("k", 10_200L) + " " + DiagThrottle.allow("k", 11_100L)', '')
        for name, text in files.items():
            p = root / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
        c = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(root / "out"), *map(str, root.rglob("*.java"))],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        if c.returncode:
            return "COMPILE_ERROR " + c.stderr[:400]
        r = subprocess.run(["java", "-cp", str(root / "out"), "com.yourname.radaraddon.destruction.NamedAamHarness", *args],
                           capture_output=True, text=True, encoding="utf-8", timeout=60)
        return r.stdout.strip() if r.returncode == 0 else "RUN_ERROR " + r.stderr[:400]


def arming_ticks_air_defense(src):
    """Arming time a named AAM gets: from the real rule when present, else the old generic constant."""
    safety = src["safety"]
    at = body(safety, "public static int armingTicks(Entity entity)")
    if src["rule"] and "MunitionArmingRule.ticks(" in at:
        uses_air = "fleet != null && fleet.airDefense()" in at
        out = java_run(src, ["arm", "-1", "-1", "true" if uses_air else "false"])
        return int(out) if re.fullmatch(r"-?\d+", out) else 10 ** 6
    m = re.search(r"ARMING_TICKS = (\d+);", safety)
    return int(m.group(1)) if m else 10 ** 6


def r37m_hit_tick(src, distance, v0):
    """Tick at which an R-37M launched at v0 blocks/tick covers `distance` (FleetRound boost thrust, speed cap)."""
    m = re.search(r'R37M\("r37m",\s*([\d.]+),\s*([\d.]+),\s*(\d+)', src["round"])
    vmax, thrust, boost = float(m.group(1)), float(m.group(2)), int(m.group(3))
    x, v, t = 0.0, v0, 0
    while x < distance and t < 2000:
        if t < boost:
            v = min(vmax, v + thrust)
        x += v
        t += 1
    return t


def rows(src):
    out = []
    add = lambda ok, what: out.append((bool(ok), what))
    safety, naval, wd, mgs = src["safety"] or "", src["naval"] or "", src["wd"] or "", src["mgs"] or ""

    # E1: real DestructionTrace
    tr = java_run(src, ["trace"]).splitlines()
    add(tr[:1] == ["NULL"], "E1 DestructionTrace: an air burst that touches no ship and doses nothing prints no line")
    add(tr[1:2] == ["LINE"], "E1 DestructionTrace: a burst that doses a ship still prints its line")

    # E2: MGS fuze gate is isArmed, the same predicate NavalWarhead re-checks
    gm = body(mgs, "private static String guideMissile(", "\n    }\n")
    add("boolean armed = BreadMissileVsSafety.isArmed(missile);" in gm and "boolean canDetonate = armed && !ownHull;" in gm
        and '"unloaded_target_fallback"' in gm and gm.find("canDetonate && missile.level() instanceof ServerLevel sl") <
        gm.find('"unloaded_target_fallback"'),
        "E2 MGS: unloaded_target_fallback only fires when isArmed() was true in the same tick")

    # R1: arming time of named AAMs
    ticks = arming_ticks_air_defense(src)
    for dist, v0 in ((60, 4.0), (120, 4.0), (200, 6.0)):
        hit = r37m_hit_tick(src, dist, v0)
        add(hit >= ticks, f"R1 R-37M at {dist} blocks (launch {v0} b/t) arrives at tick {hit}: armed (arming {ticks} t)")
    add(ticks >= 4, "R1 air-defence arming is not zero (>= 4 ticks)")
    if src["rule"]:
        def arm(*a):
            o = java_run(src, ["arm", *map(str, a)])
            return int(o) if re.fullmatch(r"-?\d+", o) else None
        add(arm(-1, -1, "false") == 25, "R1 generic missiles keep 25 ticks")
        add(arm(12, -1, "true") == 12 and arm(500, -1, "true") == 100 and arm(0, -1, "true") == 0,
            "R1 a stamped fuse (rack / AI) still wins and is clamped to FUSE_MAX")
        add(arm(-1, 8, "false") == 8, "R1 rocket pods keep their default")
    else:
        add(False, "R1 MunitionArmingRule exists")

    # R2: every early return logged
    ex = body(naval, "public static void explode(", "\n\t}\n")
    add('FleetBurstDiag.navalRefused(source, hit, "unarmed");' in ex
        and ex.find('"unarmed"') < ex.find("Vec3 at = BlastWorldPoint"), "R2 NavalWarhead: unarmed refusal logged")
    add('"terminal_refused"' in ex and '"entity_damage_refused"' in ex, "R2 NavalWarhead: terminal / entity-damage refusals logged")
    add("FleetBurstDiag.navalDetonated(source, at, blast, air.id);" in ex, "R2 NavalWarhead: real burst logged with target state")
    bt = body(wd, "public static boolean beginTerminal(Entity source,Vec3 center,double power){", "\n    }\n")
    for reason in ("foreign", "no_world_point", "already_terminal", "not_server_level", "no_world_center", "start_cancelled"):
        add(f'refused(source,"{reason}"' in bt, f"R2 beginTerminal: '{reason}' refusal logged")
    add(bt.count("return false;") == 1, "R2 beginTerminal: no silent `return false` left except the client side")
    th = java_run(src, ["throttle"]) if src["throttle"] else "missing"
    add(th == "0 -1 -1 2 0", f"R2 DiagThrottle: one line per key per second, then reports the swallowed count ({th})")
    dg = src["diag"] or ""
    add("public static void navalRefused(" in dg and "armTicks=%d" in dg and "spawnDist=%.1f" in dg and "launchShip=%d" in dg
        and "DiagThrottle.allow(" in body(dg, "public static void navalRefused(", "\n    }\n"),
        "R2 FleetBurstDiag.navalRefused: throttled, carries arming time / spawn distance / launch ship")
    add("loaded=%s" in dg and "campaign=%s" in dg, "R2 FleetBurstDiag.navalDetonated: target hull loaded / campaign")

    # G: own-ship guards unchanged
    ia = body(safety, "public static boolean isArmed(Entity entity)")
    add("if (occupyingLaunchShip(entity)) return false;" in ia, "G isArmed: round inside launch-ship voxels stays unarmed")
    add("return entity.position().distanceTo(spawn) >= MIN_ARM_DISTANCE;" in ia
        and "public static final double MIN_ARM_DISTANCE = 12.0;" in safety, "G isArmed: ground launch 12-block distance kept")
    add("public static final int ARMING_TICKS = 25;" in safety, "G generic ARMING_TICKS 25 kept (torpedoes, bombs)")
    add("isOwnShipBlast(immediatesourceentity, new Vec3(x, y, z))" in (src["bomb"] or "")
        and "BreadMissileVsSafety.isOwnShipBlast(missile, pos)" in gm, "G isOwnShipBlast guards kept (Bombexplode, MGS)")
    add("BreadMissileVsSafety.skipLaunchHit(this,h)" in (src["entity"] or ""), "G contact: launch-hit skip kept")
    return out


def run(src, quiet=False):
    fails = 0
    for ok, what in rows(src):
        if not quiet:
            print(("PASS " if ok else "FAIL ") + what)
        fails += not ok
    return fails


MUTANTS = [
    ("rule", "AIR_DEFENSE_TICKS = 8;", "AIR_DEFENSE_TICKS = 25;", "air-defence arming back to 25"),
    ("safety", "fleet != null && fleet.airDefense());", "false);", "armingTicks ignores the round type"),
    ("rule", "if (override >= 0) return Math.max(0, Math.min(max, override));", "", "stamped fuse ignored"),
    ("naval", 'FleetBurstDiag.navalRefused(source, hit, "unarmed");', "", "unarmed refusal silent again"),
    ("naval", "FleetBurstDiag.navalDetonated(source, at, blast, air.id);", "", "no success line"),
    ("wd", 'return refused(source,"already_terminal",center);', "return false;", "already_terminal silent again"),
    ("safety", "if (occupyingLaunchShip(entity)) return false;", "", "launch-ship voxel guard dropped"),
    ("safety", "public static final int ARMING_TICKS = 25;", "public static final int ARMING_TICKS = 8;",
     "generic arming lowered for everything"),
    ("throttle", "if (nowMs - s[0] < WINDOW_MS) {", "if (false) {", "throttle disabled"),
]


def main():
    args = sys.argv[1:]
    if args[:1] == ["--rev"]:
        fails = run(load(args[1]))
        print(f"old revision {args[1]}: {fails} failing check(s)")
        sys.exit(0 if fails else 1)  # old code must fail
    src = load(None)
    if args[:1] == ["--mutants"]:
        caught = 0
        for key, old, new, what in MUTANTS:
            if old not in (src[key] or ""):
                print(f"MUTANT SETUP ERROR {what}: pattern missing")
                sys.exit(2)
            m = dict(src)
            m[key] = src[key].replace(old, new, 1)
            f = run(m, quiet=True)
            print(("CAUGHT " if f else "SURVIVED ") + what + f" ({f} failing)")
            caught += bool(f)
        print(f"mutants caught {caught}/{len(MUTANTS)}")
        sys.exit(0 if caught == len(MUTANTS) else 1)
    fails = run(src)
    print(f"{fails} failing")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
