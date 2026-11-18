#!/usr/bin/env python3
"""PA-2 offline tests (card 4-1, 4-2, 4-9): the real ParaJumpRules / ParaDoors (+ hullwalk) compiled with javac.

  python tools/ai/para/test_para_jump.py             # tests
  python tools/ai/para/test_para_jump.py --mutate    # + mutations (each must make a test fail)
  python tools/ai/para/test_para_jump.py --old-red   # regression: "stand up only inside the zone" (R12) -> must fail
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
J = os.path.join(ROOT, "src/main/java/com/yourname/radaraddon")
SRC = ["hullwalk/ShipCells.java", "hullwalk/ShipRoute.java", "hullwalk/ShipRouteStep.java", "hullwalk/ShipEntries.java",
       "hullwalk/ShipEntry.java", "hullwalk/HullDetour.java", "hullwalk/ShipRouteOptions.java", "hullwalk/HullDoors.java",
       "hullwalk/HullDoorKind.java", "hullwalk/HullLocks.java", "para/ParaRules.java", "para/ParaJumpRules.java",
       "para/ParaDoors.java", "para/ParaDoorPick.java"]

HARNESS = r'''
import com.yourname.radaraddon.hullwalk.*;
import com.yourname.radaraddon.para.*;
import java.util.*;

public class JumpTest {
    static int pass, fail;
    static void ok(boolean c, String name) { if (c) pass++; else fail++; System.out.println((c ? "PASS " : "FAIL ") + name); }

    /** A fuselage along x (nose at x=0, tail at x=L-1), floor y=0, cabin y=1..3, roof y=4, z 0..W-1 walls. */
    static ShipCells hull(int L, int W) {
        ShipCells c = new ShipCells();
        for (int x = 0; x < L; x++) for (int z = 0; z < W; z++) {
            c.put(x, 0, z, ShipCells.SOLID);
            c.put(x, 4, z, ShipCells.SOLID);
            for (int y = 1; y <= 3; y++) if (x == 0 || x == L - 1 || z == 0 || z == W - 1) c.put(x, y, z, ShipCells.SOLID);
        }
        return c;
    }
    static void open(ShipCells c, int x, int z) { c.put(x, 1, z, ShipCells.AIR); c.put(x, 2, z, ShipCells.AIR); }
    static List<int[]> cable(int x0, int x1, int z) { List<int[]> l = new ArrayList<>(); for (int x = x0; x <= x1; x++) l.add(new int[]{x, 3, z}); return l; }

    public static void main(String[] a) {
        // ---------------- redLead / eta / chord / fits
        double lead = ParaJumpRules.redLead(6, 4.0);
        ok(Math.abs(lead - (1.0 + 5 * 0.5 + 4.0 + 1.5 + 2.0)) < 1e-9, "redLead(6, 4 s) = 1 + 5 x 0.5 + 4 + 1.5 + 2 = 11.0 (" + lead + ")");
        ok(ParaJumpRules.redLead(8, 4) > ParaJumpRules.redLead(2, 4) && ParaJumpRules.redLead(6, 8) > ParaJumpRules.redLead(6, 2), "redLead grows with the stick and the walk");
        ok(ParaJumpRules.eta(0, 0, 0, 0, 10, 0, 48) == 0, "eta inside the zone = 0");
        double e1 = ParaJumpRules.eta(-148, 0, 20, 0, 0, 0, 48);
        ok(Math.abs(e1 - 5.0) < 1e-9, "eta head-on 100 m out at 20 m/s = 5 s (" + e1 + ")");
        ok(ParaJumpRules.eta(-148, 48, 20, 0, 0, 0, 48) == Double.POSITIVE_INFINITY, "eta tangent (grazes the circle) = never");
        ok(Double.isFinite(ParaJumpRules.eta(-148, 47, 20, 0, 0, 0, 48)), "eta just inside the tangent = finite");
        ok(ParaJumpRules.eta(-148, 0, -20, 0, 0, 0, 48) == Double.POSITIVE_INFINITY, "eta flying away = never");
        ok(ParaJumpRules.eta(-148, 0, 0.2, 0, 0, 0, 48) == Double.POSITIVE_INFINITY, "eta standing (0.2 m/s) = never");
        ok(ParaJumpRules.eta(-148, 0, Double.NaN, 0, 0, 0, 48) == Double.POSITIVE_INFINITY, "eta NaN = never");
        // PA-3 container 11-18: one cell out with the plane's speed was caught back through the tail door on a slow ship tick
        ok(Math.abs(ParaJumpRules.exitClear(1.5) - 3.0) < 1e-9, "exit clear at 30 m/s (1.5 a tick) = 2 ticks of travel = 3 blocks");
        ok(Math.abs(ParaJumpRules.exitClear(0.5) - 1.0) < 1e-9, "exit clear at 10 m/s = 1 block");
        ok(ParaJumpRules.exitClear(2.0) == 4.0 && ParaJumpRules.exitClear(3.0) == 4.0, "exit clear at 40 m/s and over = 4 (the cap)");
        // PA-3 container 11-18 (K4): the static line went with the plane before his pack armed -> pulled after 3 ticks loose
        ok(ParaJumpRules.pullLoose(false, false, false, false, false, 3) && !ParaJumpRules.pullLoose(false, false, false, false, false, 2), "loose 3 t in the air: pulled (2 t: not yet)");
        ok(!ParaJumpRules.pullLoose(true, false, false, false, false, 9) && !ParaJumpRules.pullLoose(false, true, false, false, false, 9) && !ParaJumpRules.pullLoose(false, false, true, false, false, 9),
                "not pulled under a canopy / on the ground / in water");
        ok(!ParaJumpRules.pullLoose(false, false, false, true, false, 9) && !ParaJumpRules.pullLoose(false, false, false, false, true, 9), "not pulled while on the line or armed (PC-7 opens him)");
        ok(ParaJumpRules.exitClear(0) == 0 && ParaJumpRules.exitClear(-1) == 0 && ParaJumpRules.exitClear(Double.NaN) == 0, "exit clear standing / bad = 0 (the outside cell)");
        // code review 8.4 M1: side doors keep the push inside the clearance sweep (outside cell + 1 column)
        ok(ParaJumpRules.sideDoor(0, 1, 1, 0) && ParaJumpRules.sideDoor(0, -1, -1, 0) && ParaJumpRules.sideDoor(1, 0, 0, 1), "side door: way out square to aft");
        ok(!ParaJumpRules.sideDoor(1, 0, 1, 0) && !ParaJumpRules.sideDoor(0, 1, 0, 0), "tail door (way out = aft) / no flight: not a side door");
        ok(Math.abs(ParaJumpRules.exitPush(1.5, true) - 1.0) < 1e-9 && Math.abs(ParaJumpRules.exitPush(2.0, true) - 1.0) < 1e-9, "side door at 30 / 40 m/s: pushed 1 (not 3 / 4)");
        ok(Math.abs(ParaJumpRules.exitPush(1.5, false) - 3.0) < 1e-9 && Math.abs(ParaJumpRules.exitPush(0.25, true) - 0.5) < 1e-9, "tail door keeps exitClear; a slow side door under the cap is unchanged");
        double ch = ParaJumpRules.chordSec(-148, 0, 40, 0, 0, 0, 48);
        ok(Math.abs(ch - 2.4) < 1e-9, "chord through the centre at 40 m/s, r 48 = 2.4 s (" + ch + ")");
        ok(ParaJumpRules.fits(6, ch) == 3, "40 m/s, r 48: 3 of 6 jump inside the zone");
        ok(ParaJumpRules.fits(6, ParaJumpRules.chordSec(-148, 0, 10, 0, 0, 0, 48)) == 6, "10 m/s: all 6 inside");
        ok(ParaJumpRules.fits(6, 0) == 0, "a miss: none inside");
        // R12 regression: red comes before the zone - at 40 m/s, 5 s out, a 6-man stick (lead 11 s) is already up
        double eta40 = ParaJumpRules.eta(-248, 0, 40, 0, 0, 0, 48);
        ok(ParaJumpRules.redNow(eta40, lead), "R12: red 5 s before the zone when the stick needs 11 s");
        ok(!ParaJumpRules.redNow(ParaJumpRules.eta(-1048, 0, 40, 0, 0, 0, 48), lead), "not red 25 s out");
        ok(!ParaJumpRules.redNow(Double.POSITIVE_INFINITY, lead), "not red when the track misses the zone");
        // ---------------- MIN_ALT from the exit numbers (vanilla fall, armed on tick 9, safeHeight 12 + 10 v)
        double y = 0, vy = 0;
        for (int t = 1; t <= 9; t++) { y += vy; vy = (vy - 0.08) * 0.98; }
        double sink = -y, v = -vy, need = sink + 12 + 10 * v;
        System.out.printf("MINALT armed on tick 9: sunk %.2f, falling %.3f -> opens in time from %.1f; +15 = %.1f; MIN_ALT %.0f%n", sink, v, need, need + 15, ParaJumpRules.MIN_ALT);
        ok(Math.abs(sink - 2.69) < 0.01 && Math.abs(v - 0.652) < 0.002, "exit numbers: 2.69 sunk, 0.652 b/t on tick 9");
        ok(ParaJumpRules.MIN_ALT >= need + 15 && ParaJumpRules.MIN_ALT <= need + 25, "MIN_ALT covers 21.2 + 15 (and is not absurd)");
        ok(ParaJumpRules.highEnough(40) && !ParaJumpRules.highEnough(39.9) && !ParaJumpRules.highEnough(Double.NaN), "highEnough at MIN_ALT; unknown ground = no");
        ok(ParaJumpRules.JUMP_GAP == 20, "one jumper a second");
        // ---------------- in flight (B1)
        ok(ParaJumpRules.inFlight(2.0, 1.0), "flying: 2 m/s");
        ok(ParaJumpRules.inFlight(0.0, 10.0), "flying: standing still 10 blocks up (hovering)");
        ok(!ParaJumpRules.inFlight(0.3, 1.5), "on the ground: still, sill 1.5 up");
        ok(ParaJumpRules.inFlight(0.0, Double.NaN) && ParaJumpRules.inFlight(Double.NaN, 1.0), "unknown height / speed counts as flying");

        // ---------------- ParaDoors on snapshots (nose x=0, tail x=13, flying -x: aft = +x)
        int[] aft = ParaDoors.aft(-1, 0);
        ok(aft[0] == 1 && aft[1] == 0, "aft of a -x flight is +x");
        int N = ParaRules.ROUTE_NODES;
        ShipCells c1 = hull(14, 7); open(c1, 13, 3);                                  // tail door
        ParaDoorPick p1 = ParaDoors.pick(c1, cable(9, 12, 3), aft[0], aft[1], N);
        ok(p1.ok() && p1.door.x == 13 && p1.door.dx == 1, "tail door under the cable: chosen, doorway cell x=13 (" + p1 + ")");
        ok(ParaDoors.pick(c1, new ArrayList<>(), aft[0], aft[1], N).code == ParaDoors.NO_CABLE, "no cable: NO_CABLE");
        ShipCells c1b = hull(14, 7); open(c1b, 13, 3);
        for (int x = 14; x <= 15; x++) { c1b.put(x, 0, 2, ShipCells.SOLID); c1b.put(x, 0, 4, ShipCells.SOLID); }   // tailplane beside the ramp
        ok(ParaDoors.pick(c1b, cable(9, 12, 3), aft[0], aft[1], N).code == ParaDoors.NO_CLEARANCE, "tail door with a tailplane one across from the way out: NO_CLEARANCE");
        ok(ParaDoors.pick(c1, cable(2, 4, 3), aft[0], aft[1], N).code == ParaDoors.TOO_FAR, "cable at the nose, door at the tail: TOO_FAR");
        ShipCells c2 = hull(14, 7); open(c2, 9, 6);                                   // side door at z=6, x=9
        for (int x = 11; x <= 13; x++) for (int z = 7; z <= 10; z++) c2.put(x, 1, z, ShipCells.SOLID);   // a tailplane 2-4 aft of it
        ParaDoorPick p2 = ParaDoors.pick(c2, cable(7, 10, 5), aft[0], aft[1], N);
        ok(p2.code == ParaDoors.NO_CLEARANCE, "side door with a tailplane behind it: NO_CLEARANCE (" + p2 + ")");
        ShipCells c2b = hull(14, 7); open(c2b, 9, 6);
        ParaDoorPick p2b = ParaDoors.pick(c2b, cable(7, 10, 5), aft[0], aft[1], N);
        ok(p2b.ok() && p2b.door.dz == 1, "the same side door without the tailplane: chosen");
        ShipCells c2c = hull(14, 7); open(c2c, 9, 6); for (int x = 12; x <= 13; x++) c2c.put(x, 1, 9, ShipCells.SOLID);   // a fin 3 out
        ok(ParaDoors.pick(c2c, cable(7, 10, 5), aft[0], aft[1], N).ok(), "an aft fin 3 cells out from the wall is past the sweep (outside cell + 1)");
        {   // M1: through that door at 40 m/s he is put no further out than the swept column (wall z=6, outside z=7, swept z<=8, fin z=9)
            ParaDoorPick pc = ParaDoors.pick(c2c, cable(7, 10, 5), aft[0], aft[1], N);
            boolean side = ParaJumpRules.sideDoor(pc.door.dx, pc.door.dz, aft[0], aft[1]);
            double outZ = pc.door.z + pc.door.dz + ParaJumpRules.exitPush(2.0, side);
            ok(side && outZ <= 8.0 + 1e-9 && outZ < 9, "side door + fin 3 out at 40 m/s: put at z=" + outZ + ", inside the sweep, short of the fin");
        }
        ShipCells c2d = hull(14, 7); open(c2d, 9, 6); for (int x = 12; x <= 13; x++) c2d.put(x, 1, 8, ShipCells.SOLID);   // 2 out
        ok(ParaDoors.pick(c2d, cable(7, 10, 5), aft[0], aft[1], N).code == ParaDoors.NO_CLEARANCE, "an aft fin 2 cells out from the wall is in the sweep");
        ShipCells c3 = hull(14, 7); open(c3, 13, 3); open(c3, 9, 6);
        ok(ParaDoors.pick(c3, cable(10, 12, 3), aft[0], aft[1], N).door.x == 13, "two good doors: the one nearer the cable (tail)");
        ok(ParaDoors.pick(c3, cable(8, 9, 5), aft[0], aft[1], N).door.dz == 1, "two good doors: the one nearer the cable (side)");
        ShipCells c4 = hull(14, 7); open(c4, 13, 3);
        for (int z = 1; z <= 5; z++) for (int yy = 1; yy <= 3; yy++) c4.put(11, yy, z, ShipCells.SOLID);   // a bulkhead
        ok(ParaDoors.pick(c4, cable(8, 10, 3), aft[0], aft[1], N).code == ParaDoors.NO_ROUTE, "bulkhead between the cable and the door: NO_ROUTE");
        ShipCells c5 = hull(14, 7); open(c5, 0, 3);                                   // a nose door on a -x flight
        ok(ParaDoors.pick(c5, cable(1, 3, 3), aft[0], aft[1], N).code == ParaDoors.NO_CLEARANCE, "nose door: the hull itself is aft of it (NO_CLEARANCE)");
        ShipCells c6 = hull(14, 7); for (int x = 2; x <= 4; x++) for (int z = 1; z <= 5; z++) c6.put(x, 4, z, ShipCells.AIR);  // open top
        ok(ParaDoors.pick(c6, cable(2, 4, 3), aft[0], aft[1], N).code != ParaDoors.OK, "an open top is no jump door");
        ShipCells c7 = hull(14, 7); for (int x = 5; x <= 7; x++) c7.put(x, 0, 3, ShipCells.AIR);    // a bomb bay (hole in the floor)
        ok(ParaDoors.pick(c7, cable(5, 7, 3), aft[0], aft[1], N).code != ParaDoors.OK, "a floor hole is no jump door");
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
'''

OLD_RED = [(r"return eta <= lead;", "return eta <= 0;")]
MUT = [
    ("m1 side door not capped", "ParaJumpRules.java", "return sideDoor ? Math.min(k, SIDE_EXIT_MAX) : k;", "return k;"),
    ("m1 never a side door", "ParaJumpRules.java", "return (doorDx != 0 || doorDz != 0) && (aftX != 0 || aftZ != 0) && doorDx * aftX + doorDz * aftZ == 0;", "return false;"),
    ("loose at once", "ParaJumpRules.java", "LOOSE_TICKS = 3;", "LOOSE_TICKS = 0;"),
    ("loose while armed", "ParaJumpRules.java", "&& !hooked && !armed && looseTicks", "&& !hooked && looseTicks"),
    ("loose under a canopy", "ParaJumpRules.java", "return !underCanopy && !onGround", "return !onGround"),
    ("exit clear none", "ParaJumpRules.java", "return Math.min(EXIT_CLEAR_MAX, EXIT_CLEAR_TICKS * speedPerTick);", "return 0;"),
    ("exit clear uncapped", "ParaJumpRules.java", "return Math.min(EXIT_CLEAR_MAX, EXIT_CLEAR_TICKS * speedPerTick);", "return EXIT_CLEAR_TICKS * speedPerTick;"),
    ("exit clear one tick", "ParaJumpRules.java", "EXIT_CLEAR_TICKS = 2.0", "EXIT_CLEAR_TICKS = 1.0"),
    ("redLead ignores the stick", "ParaJumpRules.java", "(k - 1) * STAND_GAP_SEC", "0 * STAND_GAP_SEC"),
    ("redLead 0.4 s a man", "ParaJumpRules.java", "STAND_GAP_SEC = 0.5", "STAND_GAP_SEC = 0.4"),
    ("eta counts a tangent", "ParaJumpRules.java", "if (disc <= 0) return Double.POSITIVE_INFINITY;", "if (disc < 0) return Double.POSITIVE_INFINITY;"),
    ("eta ignores flying away", "ParaJumpRules.java", "return t > 0 ? t : Double.POSITIVE_INFINITY;", "return Math.abs(t);"),
    ("eta ignores standing", "ParaJumpRules.java", "if (Math.sqrt(a) < STILL_MS) return Double.POSITIVE_INFINITY;\n        double b", "double b"),
    ("MIN_ALT 20", "ParaJumpRules.java", "MIN_ALT = 40", "MIN_ALT = 20"),
    ("fits off by one", "ParaJumpRules.java", "int k = 1 + (int)", "int k = (int)"),
    ("in flight ignores height", "ParaJumpRules.java", "return !(sillAboveGround <= GROUNDED_SILL);", "return false;"),
    ("no clearance check", "ParaDoors.java", "            if (!clearBehind(c, e, aftX, aftZ)) {", "            if (false) {"),
    ("sweep only the outside cell row", "ParaDoors.java", "else lat = new int[]{-1, 0, 1};", "else lat = new int[]{0};"),
    ("sweep not under the sill", "ParaDoors.java", "SWEEP_DOWN = 6;", "SWEEP_DOWN = -1;"),
    ("line 45 blocks", "ParaDoors.java", "LINE = 4.5;", "LINE = 45;"),
    ("any door reached", "ParaDoors.java", "            if (hook == null) {", "            if (hook == null && false) {"),
    ("farthest door", "ParaDoors.java", "if (best == null || d < best.cableDist)", "if (best == null || d > best.cableDist)"),
]


def run(srcs):
    d = tempfile.mkdtemp(prefix="jumptest")
    try:
        files = []
        for rel, text in srcs.items():
            p = os.path.join(d, "src/com/yourname/radaraddon", rel)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            open(p, "w", encoding="utf-8").write(text)
            files.append(p)
        h = os.path.join(d, "src/JumpTest.java")
        open(h, "w").write(HARNESS)
        out = os.path.join(d, "out")
        stub = os.path.join(d, "src/org/jetbrains/annotations/Nullable.java")
        os.makedirs(os.path.dirname(stub), exist_ok=True)
        open(stub, "w").write("package org.jetbrains.annotations;\n@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS)\npublic @interface Nullable {}\n")
        c = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", out, *files, h, stub], capture_output=True, text=True)
        if c.returncode != 0:
            return None, c.stdout + c.stderr
        r = subprocess.run(["java", "-cp", out, "JumpTest"], capture_output=True, text=True, timeout=300)
        return r.stdout, r.stderr
    finally:
        shutil.rmtree(d, ignore_errors=True)


def failed(out):
    m = re.search(r"RESULT pass=(\d+) fail=(\d+)", out or "")
    return m is None or int(m.group(2)) > 0


def main():
    base = {rel: open(os.path.join(J, rel), encoding="utf-8").read() for rel in SRC}
    if "--old-red" in sys.argv:
        t = dict(base)
        for a, b in OLD_RED:
            t["para/ParaJumpRules.java"], n = re.subn(a, b, t["para/ParaJumpRules.java"])
            assert n == 1
        o, e = run(t)
        print(o or e)
        print("REGRESSION old red (only inside the zone):", "fails as expected" if failed(o) else "PASSES (bad)")
        return
    o, e = run(base)
    if o is None:
        print(e)
        sys.exit(2)
    print(o, end="")
    if "--mutate" in sys.argv:
        killed = 0
        for name, f, a, b in MUT:
            t = dict(base)
            key = "para/" + f
            if a not in t[key]:
                print("MUTATION anchor missing:", name)
                continue
            t[key] = t[key].replace(a, b, 1)
            mo, me = run(t)
            k = failed(mo)
            killed += k
            print(("KILLED  " if k else "SURVIVED ") + name)
        print("MUTATIONS killed=%d/%d" % (killed, len(MUT)))
    if failed(o):
        sys.exit(1)


if __name__ == "__main__":
    main()
