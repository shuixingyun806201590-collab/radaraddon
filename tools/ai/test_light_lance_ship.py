#!/usr/bin/env python3
"""Lance beam on a fast VS ship (user 11-06: beam lags behind a fast aircraft and vanishes at high speed).

Real LanceShipBeam through javac with a rigid ship transform moving 10 blocks/tick and yawing 3 deg/tick:
  1 every rendered frame (tick + partial) the drawn muzzle == ship transform(frame) applied to the shipyard muzzle,
    the drawn direction == the transformed bore; lag 0 at every frame
  2 the old path (world muzzle sent every 2 ticks, 1 tick latency, no lerp above 8 blocks) lags >= 10 blocks:
    the harness reproduces the bug
  3 free ray: end = muzzle + transformed dir x freeLen; world hit: end stays the server world point
  4 transform failure -> null (client falls back to the world packet)
Source / protocol checks: v2 channel, ship fields written and read in the same order only under FLAG_SHIP, sanity
checks on them, server fills yard muzzle/dir before converting, client draws from the ship transform every frame and
anchors sounds/smoke/impact on it, world path kept for lances not on a ship. Mutations must fail.
Run: python tools/ai/test_light_lance_ship.py
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_munition_terrain import java_tools  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
L = "cannon/lance/"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.cannon.lance;
public class ShipHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    /** Rigid ship: shipyard origin Y = (2.0e7, 64, 2.0e7) maps to world position x = 10 blocks/tick, yaw 3 deg/tick. */
    static double[] T(double tau, double x, double y, double z) {
        double yaw = Math.toRadians(3.0 * tau);
        double lx = x - 2.0e7, ly = y - 64, lz = z - 2.0e7;
        double rx = lx * Math.cos(yaw) - lz * Math.sin(yaw), rz = lx * Math.sin(yaw) + lz * Math.cos(yaw);
        return new double[]{100 + 10.0 * tau + rx, 80 + ly, 50 + rz};
    }
    static double dist(double[] a, double[] b) { double s = 0; for (int i = 0; i < 3; i++) s += (a[i] - b[i]) * (a[i] - b[i]); return Math.sqrt(s); }
    public static void main(String[] a) {
        double[] ym = {2.0e7 + 0.5, 66.5, 2.0e7 - 3.05};      // muzzle in the shipyard
        double[] yd = {0, 0, -1};                              // bore in the shipyard
        double worst = 0, worstDir = 0, oldWorst = 0;
        for (int tick = 0; tick < 200; tick++) {
            for (int q = 0; q < 4; q++) {
                double tau = tick + q / 4.0;
                final double ft = tau;
                double[] e = LanceShipBeam.endpoints((x, y, z) -> T(ft, x, y, z), ym, yd, false, null, 384);
                double[] want = T(tau, ym[0], ym[1], ym[2]);
                double[] tip = T(tau, ym[0] + yd[0], ym[1] + yd[1], ym[2] + yd[2]);
                worst = Math.max(worst, dist(new double[]{e[0], e[1], e[2]}, want));
                double[] wd = {tip[0] - want[0], tip[1] - want[1], tip[2] - want[2]};
                worstDir = Math.max(worstDir, dist(new double[]{e[6], e[7], e[8]}, wd));
                // old path: server world muzzle every 2 ticks, arrives 1 tick later, shown until the next one
                int sent = ((int) Math.floor(tau - 1)) / 2 * 2;
                if (sent >= 0) oldWorst = Math.max(oldWorst, dist(T(sent, ym[0], ym[1], ym[2]), want));
            }
        }
        ok(worst < 1e-6, "drawn muzzle == ship transform of the shipyard muzzle every frame, max error " + worst);
        ok(worstDir < 1e-9, "drawn direction == transformed bore, max error " + worstDir);
        ok(oldWorst >= 10.0, "old world-point path lags >= 10 blocks at 10 blocks/tick (bug reproduced): " + oldWorst);
        // free ray vs world hit
        double[] free = LanceShipBeam.endpoints((x, y, z) -> T(5, x, y, z), ym, yd, false, new double[]{1, 2, 3}, 120);
        double[] m5 = T(5, ym[0], ym[1], ym[2]);
        ok(Math.abs(dist(new double[]{free[3], free[4], free[5]}, m5) - 120) < 1e-6
                && Math.abs((free[3] - m5[0]) / 120 - free[6]) < 1e-9 && Math.abs((free[5] - m5[2]) / 120 - free[8]) < 1e-9,
                "free ray end = muzzle + transformed dir x freeLen");
        double[] hit = LanceShipBeam.endpoints((x, y, z) -> T(5, x, y, z), ym, yd, true, new double[]{1, 2, 3}, 120);
        ok(hit[3] == 1 && hit[4] == 2 && hit[5] == 3, "world hit point stays a world point");
        ok(LanceShipBeam.endpoints((x, y, z) -> null, ym, yd, false, null, 10) == null, "no ship transform -> null (fallback)");
        ok(LanceShipBeam.endpoints((x, y, z) -> T(0, x, y, z), ym, yd, false, null, Double.NaN)[3] == T(0, ym[0], ym[1], ym[2])[0], "NaN length -> 0");
        System.out.println(fails == 0 ? "HARNESS OK" : "HARNESS FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
"""


def run(src):
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="lance-ship-") as d:
        w = Path(d)
        p = w / "src/com/yourname/radaraddon/cannon/lance"
        p.mkdir(parents=True)
        (p / "LanceShipBeam.java").write_text(src, encoding="utf-8")
        (p / "ShipHarness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([javac, "-nowarn", "-d", str(w / "out"), str(p / "LanceShipBeam.java"), str(p / "ShipHarness.java")],
                           capture_output=True, text=True)
        if c.returncode:
            return False, c.stderr[-1500:]
        r = subprocess.run([java, "-cp", str(w / "out"), "com.yourname.radaraddon.cannon.lance.ShipHarness"], capture_output=True, text=True, timeout=60)
        return r.returncode == 0, r.stdout


def code(rel):
    return re.sub(r"/\*.*?\*/|//[^\n]*", "", (J / rel).read_text(encoding="utf-8"), flags=re.S)


def main():
    src = (J / L / "LanceShipBeam.java").read_text(encoding="utf-8")
    ok, out = run(src)
    print(out.strip().splitlines()[-1] if out.strip() else out)
    check(ok, "harness\n" + out)
    MUT = [
        ("double[] b = t.point(yardMuzzle[0] + yardDir[0], yardMuzzle[1] + yardDir[1], yardMuzzle[2] + yardDir[2]);",
         "double[] b = new double[]{a[0] + yardDir[0], a[1] + yardDir[1], a[2] + yardDir[2]};", "direction not rotated"),
        ("double len = Double.isFinite(freeLen) ? Math.max(0.0, freeLen) : 0.0;", "double len = 0.0;", "free length ignored"),
        ("if (hitWorld && worldEnd != null) {", "if (false) {", "hit point ignored"),
        ("double[] a = t.point(yardMuzzle[0], yardMuzzle[1], yardMuzzle[2]);", "double[] a = t.point(yardMuzzle[0] - 20, yardMuzzle[1], yardMuzzle[2]);", "muzzle offset (lag)"),
    ]
    for old, new, why in MUT:
        if src.count(old) != 1:
            check(False, f"mutation anchor ({why})")
            continue
        good, _ = run(src.replace(old, new))
        check(not good, f"mutation survived: {why}")

    nw = code(L + "LanceNetwork.java")
    check('VERSION = "2"' in nw, "light_lance channel bumped to v2")
    pk = code(L + "LanceBeamPacket.java")
    enc = re.search(r"if \(\(m\.flags & FLAG_SHIP\) != 0\) \{(.*?)\}", pk, re.S)
    dec = re.search(r"if \(\(flags & FLAG_SHIP\) != 0\) \{(.*?)\}", pk, re.S)
    check(enc is not None and dec is not None, "ship fields only under FLAG_SHIP (encode and decode)")
    if enc and dec:
        we = re.findall(r"write(VarLong|Double|Float)\(", enc.group(1))
        rd = re.findall(r"read(VarLong|Double|Float)\(", dec.group(1))
        check(we == rd == ["VarLong", "Double", "Double", "Double", "Float", "Float", "Float", "Float"], f"same field order {we} / {rd}")
    check("Float.isFinite(freeLen)" in pk and "Float.isFinite(ydx)" in pk and "Double.isFinite(ymx)" in pk, "ship fields sanity-checked")
    srv = code(L + "LanceServer.java")
    check(re.search(r"p\.yardMuzzle = a;.*a = VsPhysics\.pointToWorld\(ship, a, false\)", srv, re.S) is not None,
          "server keeps the shipyard muzzle before converting to world")
    check("pkt.ship(pose.shipId, pose.yardMuzzle.x" in srv and "freeLen" in srv, "server sends ship id + yard muzzle/dir + free length")
    cli = code(L + "client/LanceClientBeams.java")
    check("LanceShipBeam.endpoints(" in cli and "VsPhysics.pointToWorld(ship, new Vec3(x, y, z), true)" in cli,
          "client uses the ship render transform")
    check(re.search(r"double\[\] sp = shipEndpoints\(mc\.level, l\);\s*Vec3 a = \(sp != null", cli) is not None
          and "Vec3 b = (sp != null" in cli, "beam start/end from the ship every frame, world lerp only as fallback")
    check(re.search(r"followShip\(level, l\);", cli) is not None, "sound/smoke/impact anchors follow the ship every tick")
    check("chargeGlow(buf, pose, l, a)" in cli, "charge glow at the per-frame muzzle")
    check("l.from.distanceToSqr(from) > 64.0" in cli, "world path kept for lances not on a ship")
    print(f"PASS {PASS} FAIL {FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
