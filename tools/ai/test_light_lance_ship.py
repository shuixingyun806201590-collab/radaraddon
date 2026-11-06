#!/usr/bin/env python3
"""TK-015: lance beam on a fast VS ship (rule 1, ship-anchored client effects) and damage reach without sync chunk loads
(rule 2). User 11-06: beam lags behind a fast aircraft and vanishes at high speed; the lance only damages loaded chunks.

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
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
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
        double[] w0 = T(0, ym[0], ym[1], ym[2]), w1 = T(0, ym[0], ym[1], ym[2] - 1);
        ShipAnchorPoint M = new ShipAnchorPoint(7L, ym[0], ym[1], ym[2], w0[0], w0[1], w0[2]);
        ShipAnchorPoint B = new ShipAnchorPoint(7L, ym[0] + yd[0], ym[1] + yd[1], ym[2] + yd[2], w1[0], w1[1], w1[2]);
        double worst = 0, worstDir = 0, oldWorst = 0;
        for (int tick = 0; tick < 200; tick++) {
            for (int q = 0; q < 4; q++) {
                double tau = tick + q / 4.0;
                final double ft = tau;
                double[] e = LanceShipBeam.endpoints((x, y, z) -> T(ft, x, y, z), M, B, false, null, 384);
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
        double[] free = LanceShipBeam.endpoints((x, y, z) -> T(5, x, y, z), M, B, false, new double[]{1, 2, 3}, 120);
        double[] m5 = T(5, ym[0], ym[1], ym[2]);
        ok(Math.abs(dist(new double[]{free[3], free[4], free[5]}, m5) - 120) < 1e-6
                && Math.abs((free[3] - m5[0]) / 120 - free[6]) < 1e-9 && Math.abs((free[5] - m5[2]) / 120 - free[8]) < 1e-9,
                "free ray end = muzzle + transformed dir x freeLen");
        double[] hit = LanceShipBeam.endpoints((x, y, z) -> T(5, x, y, z), M, B, true, new double[]{1, 2, 3}, 120);
        ok(hit[3] == 1 && hit[4] == 2 && hit[5] == 3, "world hit point stays a world point");
        double[] fb = LanceShipBeam.endpoints((x, y, z) -> null, M, B, false, null, 10);
        ok(fb != null && fb[0] == w0[0] && fb[2] == w0[2], "ship unknown on the client -> world fallback point");
        ok(LanceShipBeam.endpoints(null, M, B, false, null, 10)[0] == w0[0], "no transform -> world fallback");
        ok(LanceShipBeam.endpoints((x, y, z) -> T(0, x, y, z), M, B, false, null, Double.NaN)[3] == T(0, ym[0], ym[1], ym[2])[0], "NaN length -> 0");
        ShipAnchorPoint wp = ShipAnchorPoint.world(1, 2, 3);
        ok(!wp.onShip() && wp.resolve((x, y, z) -> new double[]{9, 9, 9})[0] == 1, "world-only anchor ignores ship transforms");
        ok(!new ShipAnchorPoint(7L, 0, 0, 0, Double.NaN, 0, 0).sane() && M.sane(), "anchor sanity");

        // ---- rule 2: reach
        double max = 384;
        ok(LanceReach.decide(max, 96, Double.NaN, 300) == LanceReachKind.SHIP && LanceReach.endDistance(LanceReachKind.SHIP, max, 96, Double.NaN, 300) == 300,
                "target ship 300 blocks out behind unloaded world chunks is hit");
        ok(LanceReach.shipSearchLimit(max, Double.NaN) == max && LanceReach.shipSearchLimit(max, 50) == 50, "ships searched to the first loaded terrain hit, else full range");
        ok(LanceReach.decide(max, 96, 50, 300) == LanceReachKind.TERRAIN, "loaded terrain in front of the ship blocks it");
        ok(LanceReach.decide(max, 96, 50, 40) == LanceReachKind.SHIP, "nearer ship wins");
        ok(LanceReach.decide(max, 96, Double.NaN, Double.NaN) == LanceReachKind.UNKNOWN_STOP
                && LanceReach.endDistance(LanceReachKind.UNKNOWN_STOP, max, 96, Double.NaN, Double.NaN) == 96,
                "unloaded terrain is not clear: beam stops at the first unloaded chunk");
        ok(LanceReach.decide(max, max, Double.NaN, Double.NaN) == LanceReachKind.MISS, "fully loaded and empty: full range");
        // ---- rule 2: leases
        java.util.List<int[]> cols = LanceReach.leaseColumns(8, 8, Math.sqrt(0.5), Math.sqrt(0.5), 384, (cx, cz) -> true, LanceReach.LEASE_CAP);
        ok(cols.size() == LanceReach.LEASE_CAP, "lease cap holds on a long diagonal: " + cols.size());
        java.util.Set<String> uniq = new java.util.HashSet<>(); for (int[] c : cols) uniq.add(c[0] + "," + c[1]);
        ok(uniq.size() == cols.size(), "no duplicate columns");
        ok(cols.get(0)[0] == 0 && cols.get(0)[1] == 0, "nearest first");
        java.util.List<int[]> part = LanceReach.leaseColumns(8, 8, 1, 0, 384, (cx, cz) -> cx >= 6, LanceReach.LEASE_CAP);
        ok(!part.isEmpty() && part.stream().allMatch(c -> c[0] >= 6 && c[1] == 0) && part.size() == 19,
                "only needed (unloaded/own) columns along the beam: " + part.size());
        ok(LanceReach.leaseColumns(8, 8, 1, 0, 384, (cx, cz) -> false, 24).isEmpty(), "all loaded by others: nothing leased");
        ok(LanceReach.LEASE_CAP <= 24 && LanceReach.LEASE_HOLD_TICKS >= 40, "cap 24, held a few seconds after stop");
        System.out.println(fails == 0 ? "HARNESS OK" : "HARNESS FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
"""


MUT_FILE = ("", "")


def run(src, mut=("", "")):
    global MUT_FILE
    MUT_FILE = mut
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="lance-ship-") as d:
        w = Path(d)
        p = w / "src/com/yourname/radaraddon/cannon/lance"
        p.mkdir(parents=True)
        (p / "LanceShipBeam.java").write_text(src, encoding="utf-8")
        for extra in ("LanceReach", "LanceReachKind", "LanceRayMath", "LanceTuning"):
            (p / f"{extra}.java").write_text((J / L / f"{extra}.java").read_text(encoding="utf-8") if extra != MUT_FILE[0] else MUT_FILE[1], encoding="utf-8")
        v = w / "src/com/yourname/radaraddon/vs2"
        v.mkdir(parents=True)
        for extra in ("ShipAnchorPoint", "ShipPointTransform"):
            (v / f"{extra}.java").write_text((J / "vs2" / f"{extra}.java").read_text(encoding="utf-8"), encoding="utf-8")
        (p / "ShipHarness.java").write_text(HARNESS, encoding="utf-8")
        files = [str(x) for x in p.glob("*.java")] + [str(x) for x in v.glob("*.java")]
        c = subprocess.run([javac, "-nowarn", "-d", str(w / "out")] + files, capture_output=True, text=True)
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
        ("double[] b = bore.resolve(t);", "double[] b = new double[]{a[0] + bore.lx - muzzle.lx, a[1] + bore.ly - muzzle.ly, a[2] + bore.lz - muzzle.lz};", "direction not rotated"),
        ("double len = Double.isFinite(freeLen) ? Math.max(0.0, freeLen) : 0.0;", "double len = 0.0;", "free length ignored"),
        ("if (hitWorld && worldEnd != null) {", "if (false) {", "hit point ignored"),
        ("double[] a = muzzle.resolve(t);", "double[] a = muzzle.resolve(null);", "world point used (lag)"),
    ]
    for old, new, why in MUT:
        if src.count(old) != 1:
            check(False, f"mutation anchor ({why})")
            continue
        good, _ = run(src.replace(old, new))
        check(not good, f"mutation survived: {why}")
    reach = (J / L / "LanceReach.java").read_text(encoding="utf-8")
    RM = [
        ("if (!Double.isNaN(shipHit) && (Double.isNaN(terrainHit) || shipHit <= terrainHit)) return LanceReachKind.SHIP;", "", "ships ignored"),
        ("return loadedLen < maxLen - 1.0e-6 ? LanceReachKind.UNKNOWN_STOP : LanceReachKind.MISS;", "return LanceReachKind.MISS;", "unloaded terrain treated as clear"),
        ("return Double.isNaN(terrainHit) ? maxLen : Math.min(maxLen, terrainHit);", "return Double.isNaN(terrainHit) ? 96 : Math.min(maxLen, terrainHit);", "ships only in loaded range"),
    ]
    for old, new, why in RM:
        if reach.count(old) != 1:
            check(False, f"mutation anchor ({why})")
            continue
        good, _ = run(src, ("LanceReach", reach.replace(old, new)))
        check(not good, f"mutation survived: {why}")
    nocap = reach.replace("for (int guard = 0; guard < 4096 && out.size() < cap; guard++) {", "for (int guard = 0; guard < 4096; guard++) {") \
                 .replace("        if (out.size() >= cap) return;\n", "")
    good, _ = run(src, ("LanceReach", nocap))
    check(nocap != reach and not good, "mutation survived: lease cap removed")

    nw = code(L + "LanceNetwork.java")
    check('VERSION = "3"' in nw, "light_lance channel bumped to v3 (ship anchors)")
    pk = code(L + "LanceBeamPacket.java")
    enc = re.search(r"if \(\(m\.flags & FLAG_SHIP\) != 0\) \{(.*?)\}", pk, re.S)
    dec = re.search(r"if \(\(flags & FLAG_SHIP\) != 0\) \{(.*?)\}", pk, re.S)
    check(enc is not None and dec is not None, "ship anchors only under FLAG_SHIP (encode and decode)")
    if enc and dec:
        check(re.findall(r"ShipAnchorCodec\.write|writeFloat", enc.group(1)) == ["ShipAnchorCodec.write", "ShipAnchorCodec.write", "writeFloat"]
              and re.findall(r"ShipAnchorCodec\.read|readFloat", dec.group(1)) == ["ShipAnchorCodec.read", "ShipAnchorCodec.read", "readFloat"],
              "anchor fields written and read in the same order")
    check("muzzle.sane() && bore.sane()" in pk and "Float.isFinite(freeLen)" in pk, "ship fields sanity-checked")
    codec = code("vs2/ShipAnchorCodec.java")
    we = re.findall(r"write(VarLong|Double)\(", codec)
    rd = re.findall(r"read(VarLong|Double)\(", codec)
    check(we == ["VarLong", "Double", "Double", "Double", "Double", "Double", "Double"] and rd == we, f"shared codec order {we} / {rd}")
    anc = code("vs2/ShipAnchor.java")
    check("VsPhysics.pointToWorld(ship, new Vec3(x, y, z), true)" in anc and "loadedShipById" in anc, "client resolve uses the ship render transform")
    check("VsPhysics.pointToWorld(ship, storagePoint, false)" in anc, "server anchor world fallback = simulation transform")
    srv = code(L + "LanceServer.java")
    check(re.search(r"Vec3 yardA = a, yardB = b;.*a = VsPhysics\.pointToWorld\(ship, a, false\).*p\.muzzleAnchor = new com\.yourname\.radaraddon\.vs2\.ShipAnchorPoint\(p\.shipId, yardA\.x", srv, re.S) is not None,
          "server builds the anchors from the shipyard points")
    check("pkt.ship(pose.muzzleAnchor, pose.boreAnchor, freeLen)" in srv, "server sends anchors + free length")
    ray = re.search(r"static WorldShipRayHit ray\(.*?\n    \}", srv, re.S).group(0)
    check("LanceRayMath.loadedLength(" in ray and "WorldShipRayClip.clipWorld(sl, a, a.add(d.scale(loaded)))" in ray, "terrain only inside loaded chunks")
    check("WorldShipRayClip.clipShips(sl, a, a.add(d.scale(shipLimit)), pose.shipId)" in ray and "LanceReach.decide(" in ray, "ships along the whole beam")
    check("getChunk(" not in srv.replace("getChunkNow(", "") and "getChunkAt(" not in srv, "never a sync chunk load")
    lz = re.search(r"static void leases\(.*?\n    \}", srv, re.S).group(0)
    check("AmmoChunkLeases.request(" in lz and "AmmoChunkLeases.retain(" in lz and "AmmoChunkLeases.release(" in lz and "LanceReach.LEASE_CAP" in lz,
          "terrain leases through AmmoChunkLeases, capped, released after the hold")
    check("leaseLogged" in lz and "LOGGER.info(" in lz, "lease count logged once per firing")
    check("leases(sl, poce, r, pose, step, now);" in srv, "leases refreshed from the tick")
    wsr = code("vs2/WorldShipRayClip.java")
    check("public static WorldShipRayHit clipShips(Level level, Vec3 from, Vec3 to, long skipShipId)" in wsr, "ships-only clip exposed")
    tk = ROOT / "工作经验/tech/TK-015-ship-anchored-effects.md"
    check(tk.is_file() and "TK-015" in (ROOT / "工作经验/tech/INDEX.md").read_text(encoding="utf-8"), "TK-015 card + index")
    cli = code(L + "client/LanceClientBeams.java")
    check("LanceShipBeam.endpoints(" in cli and "ShipAnchor.renderTransform(level, l.shipId)" in cli, "client uses the shared ship anchor helper")
    check(re.search(r"double\[\] sp = shipEndpoints\(mc\.level, l\);\s*Vec3 a = \(sp != null", cli) is not None
          and "Vec3 b = (sp != null" in cli, "beam start/end from the ship every frame, world lerp only as fallback")
    check(re.search(r"followShip\(level, l\);", cli) is not None, "sound/smoke/impact anchors follow the ship every tick")
    check("chargeGlow(buf, pose, l, a)" in cli, "charge glow at the per-frame muzzle")
    check("l.from.distanceToSqr(from) > 64.0" in cli, "world path kept for lances not on a ship")
    print(f"PASS {PASS} FAIL {FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
