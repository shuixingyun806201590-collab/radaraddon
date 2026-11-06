#!/usr/bin/env python3
"""GAN-4 (PL-015 gantry crane): two hooks lifting one VS craft (tandem lift) - offline on the real physics-thread step
(CraneLoadStep / CraneRopeMath / DeckRegistry, unchanged: TK-013 invariant 7). The step sums every hook's rope pull on a
craft (CraneLoadRegistry: one link per craft + hook) and caps the total by the craft's weight; this checks that two hooks
on one craft hang it level and still, lift it together without blowing up, that one hook lifting alone tilts it within
bounds, and that the pull never passes the cap. Main-thread contracts (one link per hook, hoist stress counts a craft once
per crane, no refusal of a second hook) as source checks.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
LOAD_SRC = {n: (J / p).read_text(encoding="utf-8") for n, p in (
    ("CraneRopeMath", "crane/CraneRopeMath.java"), ("WheelVec", "vehicle/wheel/WheelVec.java"),
    ("WheelFrame", "vehicle/wheel/WheelFrame.java"), ("WheelBodyState", "vehicle/wheel/WheelBodyState.java"),
    ("DeckRegistry", "vs2/DeckRegistry.java"), ("DeckSnapshot", "vs2/DeckSnapshot.java"),
    ("CraneLoadLink", "vs2/CraneLoadLink.java"), ("CraneLoadContact", "vs2/CraneLoadContact.java"),
    ("CraneLoadRegistry", "vs2/CraneLoadRegistry.java"), ("CraneLoadStep", "vs2/CraneLoadStep.java"))}
LOAD_PKG = {"CraneRopeMath": "crane", "WheelVec": "vehicle/wheel", "WheelFrame": "vehicle/wheel", "WheelBodyState": "vehicle/wheel",
            "DeckRegistry": "vs2", "DeckSnapshot": "vs2", "CraneLoadLink": "vs2", "CraneLoadContact": "vs2",
            "CraneLoadRegistry": "vs2", "CraneLoadStep": "vs2"}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
import com.yourname.radaraddon.crane.CraneRopeMath;
import com.yourname.radaraddon.vehicle.wheel.*;
import com.yourname.radaraddon.vs2.*;
import java.util.*;
public class TandemHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static final double DT = 1 / 60.0, G = 9.81, M = 1e5;
    static long clock = 1_000_000_000L;
    /** A rigid body (as the LIFT-2 harness): a 12 m long craft, I of a rod about its middle. */
    static final class Body {
        WheelVec com, comShip, v = WheelVec.ZERO, w = WheelVec.ZERO; double[] q = {0, 0, 0, 1}; double m, I;
        Body(WheelVec com, WheelVec comShip, double m) { this.com = com; this.comShip = comShip; this.m = m; this.I = m * 12 * 12 / 12.0; }
        WheelBodyState st() { return new WheelBodyState(com, comShip, WheelFrame.fromQuaternion(q[0], q[1], q[2], q[3]), v, w, m); }
        void step(WheelVec f, WheelVec t) {
            v = v.add(f.mul(DT / m)); w = w.add(t.mul(DT / I)); com = com.add(v.mul(DT));
            double ox = w.x, oy = w.y, oz = w.z, qx = q[0], qy = q[1], qz = q[2], qw = q[3];
            q[0] += 0.5 * DT * (ox * qw + oy * qz - oz * qy); q[1] += 0.5 * DT * (-ox * qz + oy * qw + oz * qx);
            q[2] += 0.5 * DT * (ox * qy - oy * qx + oz * qw); q[3] += 0.5 * DT * (-ox * qx - oy * qy - oz * qz);
            double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]); for (int i = 0; i < 4; i++) q[i] /= n;
        }
        /** Tilt (deg) of the craft's long axis from level. */
        double tilt() { WheelVec x = st().toWorld(comShip.add(new WheelVec(1, 0, 0))).sub(com); return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, x.y / x.length())))); }
    }
    static final WheelVec SHIP = new WheelVec(1000, 64, 1000);
    static final WheelVec A1 = SHIP.add(new WheelVec(-4, 1.5, 0)), A2 = SHIP.add(new WheelVec(4, 1.5, 0));
    /** Both hooks (ground crane: ship 0), each one 3 m rope to its end of the craft; hook i null = that hook lets go. */
    static double[] ropes(Body b, WheelVec h1, WheelVec v1, WheelVec h2, WheelVec v2, long pub) {
        Map<UUID, CraneLoadLink> links = new HashMap<>();
        if (h1 != null) links.put(new UUID(1, 1), new CraneLoadLink(0, h1, v1, new WheelVec[] {A1}, new double[] {3}, pub));
        if (h2 != null) links.put(new UUID(2, 2), new CraneLoadLink(0, h2, v2, new WheelVec[] {A2}, new double[] {3}, pub));
        return CraneLoadStep.step(b.st(), links, null, clock);
    }
    static WheelVec f(double[] r) { return r == null ? WheelVec.ZERO : new WheelVec(r[0], r[1], r[2]); }
    static WheelVec t(double[] r) { return r == null ? WheelVec.ZERO : new WheelVec(r[3], r[4], r[5]); }
    static Body fresh() { return new Body(new WheelVec(0, 10 - 3 - 1.5 - 0.1, 0), SHIP, M); }
    public static void main(String[] a) {
        WheelVec h1 = new WheelVec(-4, 10, 0), h2 = new WheelVec(4, 10, 0);
        // 1. two hooks hold one craft: level, still, weight shared
        Body b = fresh();
        double lastFy = 0;
        for (int k = 0; k < 1500; k++) {
            clock += (long) (DT * 1e9);
            double[] r = ropes(b, h1, WheelVec.ZERO, h2, WheelVec.ZERO, clock);
            lastFy = f(r).y;
            b.step(f(r).add(new WheelVec(0, -G * b.m, 0)), t(r));
        }
        ok(b.com.finite() && b.v.length() < 0.01 && b.w.length() < 0.01, "1. two hooks: settles (" + b.v.length() + " m/s, " + b.w.length() + " rad/s)");
        ok(Math.abs(b.tilt()) < 0.5 && Math.abs(b.com.x) < 0.05, "1. hangs level, centred (" + b.tilt() + " deg)");
        ok(Math.abs(lastFy - G * M) < 0.01 * G * M, "1. the two pulls together carry the weight (" + lastFy + ")");
        // 2. both hooks up 2 m/s for 3 s (published every game tick, extrapolated between): lifted together, level, settles
        Body l = fresh();
        for (int k = 0; k < 600; k++) { clock += (long) (DT * 1e9); double[] r = ropes(l, h1, WheelVec.ZERO, h2, WheelVec.ZERO, clock); l.step(f(r).add(new WheelVec(0, -G * l.m, 0)), t(r)); }
        double y0 = l.com.y, maxF = 0, maxTilt = 0; WheelVec p1 = h1, p2 = h2, hv = WheelVec.ZERO; long pub = clock;
        for (int k = 0; k < 900; k++) {
            clock += (long) (DT * 1e9);
            if (k % 3 == 0) { hv = k < 180 ? new WheelVec(0, 2, 0) : WheelVec.ZERO; p1 = p1.add(hv.mul(3 * DT)); p2 = p2.add(hv.mul(3 * DT)); pub = clock; }
            double[] r = ropes(l, p1, hv, p2, hv, pub);
            maxF = Math.max(maxF, f(r).length());
            maxTilt = Math.max(maxTilt, Math.abs(l.tilt()));
            l.step(f(r).add(new WheelVec(0, -G * l.m, 0)), t(r));
        }
        ok(l.com.y - y0 > 5.5 && l.v.length() < 0.02, "2. lifted ~6 m together and settles (" + (l.com.y - y0) + ")");
        ok(maxTilt < 2.0, "2. stays level while lifted (" + maxTilt + " deg)");
        ok(maxF <= CraneRopeMath.CAP_G * M * G * 1.0001, "2. pull never above the cap (" + maxF + ")");
        // 3. one hook up 3 m (2 m/s for 1.5 s), the other still: tilts toward the low end, settles
        Body o = fresh();
        for (int k = 0; k < 600; k++) { clock += (long) (DT * 1e9); double[] r = ropes(o, h1, WheelVec.ZERO, h2, WheelVec.ZERO, clock); o.step(f(r).add(new WheelVec(0, -G * o.m, 0)), t(r)); }
        WheelVec q1 = h1; hv = WheelVec.ZERO;
        for (int k = 0; k < 1500; k++) {
            clock += (long) (DT * 1e9);
            if (k % 3 == 0) { hv = k < 90 ? new WheelVec(0, 2, 0) : WheelVec.ZERO; q1 = q1.add(hv.mul(3 * DT)); pub = clock; }
            double[] r = ropes(o, q1, hv, h2, WheelVec.ZERO, pub);
            o.step(f(r).add(new WheelVec(0, -G * o.m, 0)), t(r));
        }
        double want = -Math.toDegrees(Math.asin(3.0 / 8.0));
        ok(o.com.finite() && o.v.length() < 0.02 && Math.abs(o.tilt() - want) < 1.5, "3. one end up 3 m: tilts about " + want + " deg (" + o.tilt() + ")");
        // 4. one hook lets go: the other alone holds the craft (hangs from one end, settles, finite)
        Body g = fresh();
        for (int k = 0; k < 600; k++) { clock += (long) (DT * 1e9); double[] r = ropes(g, h1, WheelVec.ZERO, h2, WheelVec.ZERO, clock); g.step(f(r).add(new WheelVec(0, -G * g.m, 0)), t(r)); }
        double early = 0, late = 0, low = 1e9;
        for (int k = 0; k < 6000; k++) {
            clock += (long) (DT * 1e9);
            double[] r = ropes(g, h1, WheelVec.ZERO, null, null, clock);
            g.step(f(r).add(new WheelVec(0, -G * g.m, 0)), t(r));
            if (k < 1200) early = Math.max(early, g.v.length()); else if (k > 4800) late = Math.max(late, g.v.length());
            low = Math.min(low, g.com.y);
        }
        // hung from one end: the centre under the hook, attach point 4.27 m from the centre, 3 m rope
        ok(g.com.finite() && low > 10 - 3 - 4.27 - 1.0 && late < 0.5 * early, "4. one hook lets go: the other still holds it, the swing dies down ("
           + low + " lowest, " + early + " -> " + late + " m/s)");
        // 5. (review 3) each hook four slings, to the four top corners at its end: two hooks, eight ropes - still settles level
        Body e = fresh();
        WheelVec[] c1 = {SHIP.add(new WheelVec(-4, 1.5, -1)), SHIP.add(new WheelVec(-4, 1.5, 1)), SHIP.add(new WheelVec(-3, 1.5, -1)), SHIP.add(new WheelVec(-3, 1.5, 1))};
        WheelVec[] c2 = {SHIP.add(new WheelVec(4, 1.5, -1)), SHIP.add(new WheelVec(4, 1.5, 1)), SHIP.add(new WheelVec(3, 1.5, -1)), SHIP.add(new WheelVec(3, 1.5, 1))};
        double[] len4 = new double[4];
        for (int i = 0; i < 4; i++) len4[i] = new WheelVec(-3.5, 10, 0).sub(new WheelVec(c1[i].x - SHIP.x, 10 - 3 - 0.1, c1[i].z - SHIP.z)).length();
        for (int k = 0; k < 1800; k++) {
            clock += (long) (DT * 1e9);
            Map<UUID, CraneLoadLink> links = new HashMap<>();
            links.put(new UUID(1, 1), new CraneLoadLink(0, new WheelVec(-3.5, 10, 0), WheelVec.ZERO, c1, len4, clock));
            links.put(new UUID(2, 2), new CraneLoadLink(0, new WheelVec(3.5, 10, 0), WheelVec.ZERO, c2, len4, clock));
            double[] r = CraneLoadStep.step(e.st(), links, null, clock);
            e.step(f(r).add(new WheelVec(0, -G * e.m, 0)), t(r));
        }
        ok(e.com.finite() && e.v.length() < 0.01 && e.w.length() < 0.01 && Math.abs(e.tilt()) < 0.5, "5. two hooks x 4 slings: settles level (" + e.v.length() + ", " + e.tilt() + ")");
        // 6. (review 3) both hooks jerked up at 8 m/s for 0.5 s then stopped: the cap really bites and holds
        Body j = fresh();
        for (int k = 0; k < 600; k++) { clock += (long) (DT * 1e9); double[] r = ropes(j, h1, WheelVec.ZERO, h2, WheelVec.ZERO, clock); j.step(f(r).add(new WheelVec(0, -G * j.m, 0)), t(r)); }
        WheelVec r1 = h1, r2 = h2; double minScale = 1, maxPull = 0; double[] diag = new double[CraneLoadStep.DIAG_LEN];
        for (int k = 0; k < 1200; k++) {
            clock += (long) (DT * 1e9);
            if (k % 3 == 0) { hv = k < 30 ? new WheelVec(0, 8, 0) : WheelVec.ZERO; r1 = r1.add(hv.mul(3 * DT)); r2 = r2.add(hv.mul(3 * DT)); pub = clock; }
            Map<UUID, CraneLoadLink> links = new HashMap<>();
            links.put(new UUID(1, 1), new CraneLoadLink(0, r1, hv, new WheelVec[] {A1}, new double[] {3}, pub));
            links.put(new UUID(2, 2), new CraneLoadLink(0, r2, hv, new WheelVec[] {A2}, new double[] {3}, pub));
            double[] r = CraneLoadStep.step(j.st(), links, null, clock, diag);
            minScale = Math.min(minScale, diag[CraneLoadStep.D_SCALE]);
            maxPull = Math.max(maxPull, f(r).length());
            j.step(f(r).add(new WheelVec(0, -G * j.m, 0)), t(r));
        }
        ok(minScale < 1.0 && maxPull <= CraneRopeMath.CAP_G * M * G * 1.0001, "6. jerked up: the cap bites (scale " + minScale + "), pull never above it");
        ok(j.com.finite() && j.v.length() < 0.05 && Math.abs(j.tilt()) < 1.0, "6. and it settles level after (" + j.v.length() + ", " + j.tilt() + ")");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""


def run(sources):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for name, src in sources.items():
            d = t / "com/yourname/radaraddon" / LOAD_PKG[name]
            d.mkdir(parents=True, exist_ok=True)
            (d / f"{name}.java").write_text(src, encoding="utf-8")
            files.append(str(d / f"{name}.java"))
        (t / "TandemHarness.java").write_text(HARNESS, encoding="utf-8")
        files.append(str(t / "TandemHarness.java"))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-600:]
        return subprocess.run([java, "-cp", str(t / "out"), "TandemHarness"], capture_output=True, text=True, timeout=240).stdout


res = run(LOAD_SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile"):
        print(line)
check("HARNESS fails=0" in res, "items 1-4: tandem lift on the real CraneLoadStep")

# a mutation: only one hook's pull counted per craft -> the craft must sag / tilt (item 1 or 2 fails)
step = LOAD_SRC["CraneLoadStep"]
site = "\t\tfor (CraneLoadLink link : links.values()) {"
if step.count(site) == 1:
    m = dict(LOAD_SRC)
    m["CraneLoadStep"] = step.replace(site, "\t\tfor (CraneLoadLink link : links.values().stream().limit(1).toList()) {")
    out = run(m)
    check(out is not None and "HARNESS fails=" in out and "HARNESS fails=0" not in out, "mutant caught (compiled and failed): one hook's pull only")
else:
    check(False, "mutant site present: the per-link loop")


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


lift = rd("crane/rig/CraneRigLift.java")
ops = rd("crane/CraneRopeOps.java")
reg = rd("vs2/CraneLoadRegistry.java")
check("Map<Long, Map<UUID, CraneLoadLink>> LINKS" in reg and "public static void publish(long craftId, UUID hook, CraneLoadLink link)" in reg,
      "one link per craft and hook (two hooks on one craft are two links)")
check("CraneLoadRegistry.publish(" in lift and "byCraft.computeIfAbsent(leg.shipId" in lift, "each hook publishes its own links, per craft")
lm = lift.split("public static double liftedMass(", 1)[1].split("\n\t}\n", 1)[0]
check("Set<Long> seen = new HashSet<>();" in lm and "seen.add(leg.shipId)" in lm, "hoist stress: a craft held by two hooks of one crane counted once")
ar = ops.split("private static void attachRig(", 1)[1].split("\n\t}\n", 1)[0]
check("own_ship" in ar and "held by" not in ar and "heldShips" not in ar, "a second hook may rope a craft another hook holds (only the crane's own ship is refused)")
print(f"test_crane_tandem: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
