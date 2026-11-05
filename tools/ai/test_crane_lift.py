"""Crane hook lifts VS craft (LIFT, PL-012). Stage L1: sling ropes pulled from the hook and hooked onto a VS craft,
kept / synced / drawn with micro-physics, and the hook's lowering probe that also sees VS craft and (for a crane on a
ship) the ground.
- javac harness on the real CraneRopeSim (taut rope pulls straight, slack rope sags to its length, ends pinned, a held
  rope settles, a huge frame time does not blow it up); mutations must fail.
- source contracts for the server rules (pull / put back / let go / hook onto a craft, refusals, drop when the player
  leaves), storage, sync, client click swallow, rendering frames, probe.
Run: python tools/ai/test_crane_lift.py
"""
from pathlib import Path
import json
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
SIM = (J / "crane/CraneRopeSim.java").read_text(encoding="utf-8")
OPS_R = (J / "crane/CraneRopeOps.java").read_text(encoding="utf-8")
LEG = (J / "crane/CraneRopeLeg.java").read_text(encoding="utf-8")
HOLDING = (J / "crane/CraneRopeHolding.java").read_text(encoding="utf-8")
INTER = (J / "crane/CraneHookInteraction.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
TELBE = (J / "ordnance/OrdinanceTelBlockEntity.java").read_text(encoding="utf-8")
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
REN = (J / "client/CraneCableRenderer.java").read_text(encoding="utf-8")
CLI = (J / "client/CraneRopeClient.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, sig):
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0] if sig in src else ""


HARNESS = r"""
import com.yourname.radaraddon.crane.CraneRopeSim;
public class RopeHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static double len(CraneRopeSim s) {
        double L = 0;
        for (int i = 0; i < s.nodes() - 1; i++) {
            double dx = s.x(i + 1) - s.x(i), dy = s.y(i + 1) - s.y(i), dz = s.z(i + 1) - s.z(i);
            L += Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return L;
    }
    static double motion(CraneRopeSim s, double[] prev) {
        double m = 0;
        for (int i = 0; i < s.nodes(); i++) {
            m = Math.max(m, Math.abs(s.y(i) - prev[i]));
            prev[i] = s.y(i);
        }
        return m;
    }
    public static void main(String[] a) {
        // taut: 10 apart, 5 of rope - pulled straight between the ends
        CraneRopeSim t = new CraneRopeSim(12);
        for (int k = 0; k < 300; k++) t.step(0, 0, 0, 10, 0, 0, 0, -1, 0, 5, 1 / 60.0, 8);
        double worst = 0;
        for (int i = 0; i < t.nodes(); i++) worst = Math.max(worst, Math.abs(t.y(i)));
        ok(worst < 0.15, "taut rope pulls straight (worst sag " + worst + ")");
        ok(t.x(0) == 0 && t.y(0) == 0 && t.x(11) == 10 && t.y(11) == 0, "ends pinned exactly");
        // slack: 4 apart, 8 of rope - hangs below the ends, about its own length
        CraneRopeSim s = new CraneRopeSim(12);
        double[] prev = new double[12];
        double mv = 9;
        for (int k = 0; k < 600; k++) {
            s.step(0, 0, 0, 4, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
            if (k >= 590) mv = motion(s, prev); else motion(s, prev);
        }
        ok(s.y(6) < -2.0 && s.y(5) < -2.0, "slack rope sags (middle at " + s.y(6) + ")");
        ok(Math.abs(len(s) - 8) < 0.15, "slack rope keeps its length, no stretch (" + len(s) + ")");
        ok(mv < 0.01, "slack rope settles (still moving " + mv + ")");
        // kicked (one end jerked 3 blocks sideways for 5 frames): drag brings it to rest within 250 frames
        for (int i = 0; i < 12; i++) prev[i] = s.y(i);
        for (int k = 0; k < 5; k++) s.step(0, 0, 0, 4, 3, 0, 0, -1, 0, 8, 1 / 60.0, 8);
        int settled = -1;
        for (int k = 0; k < 600; k++) {
            s.step(0, 0, 0, 4, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
            if (motion(s, prev) < 0.002 && settled < 0) settled = k;
        }
        ok(settled >= 0 && settled < 250, "a kicked rope comes to rest (" + settled + " frames)");
        // a sagging rope pulled taut (the craft swings out / is lifted): straight within 12 frames
        CraneRopeSim u = new CraneRopeSim(12);
        for (int k = 0; k < 600; k++) u.step(0, 0, 0, 4, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
        int taut = -1;
        for (int k = 0; k < 200; k++) {
            u.step(0, 0, 0, 12, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
            double w = 0;
            for (int i = 0; i < 12; i++) w = Math.max(w, Math.abs(u.y(i)));
            if (w < 0.3 && taut < 0) taut = k;
        }
        ok(taut >= 0 && taut <= 12, "pulled taut it straightens at once (" + taut + " frames)");
        // exactly as long as the gap (just hooked on): a straight line, not a droop (user: 软的跟牙膏一样 绷不直)
        CraneRopeSim e = new CraneRopeSim(12);
        for (int k = 0; k < 300; k++) e.step(0, 8, 0, 3, 0, 1, 0, -1, 0, Math.sqrt(9 + 64 + 1), 1 / 60.0, 8);
        double off = 0;
        for (int i = 0; i < 12; i++) {
            double q = i / 11.0;
            off = Math.max(off, Math.abs(e.x(i) - 3 * q) + Math.abs(e.y(i) - 8 * (1 - q)) + Math.abs(e.z(i) - q));
        }
        ok(off < 1e-6, "rope at its length is straight (" + off + ")");
        // a long, nearly taut rope (20 of rope over 19.5) barely sags and never stretches
        CraneRopeSim lr = new CraneRopeSim(12);
        for (int k = 0; k < 600; k++) lr.step(0, 0, 0, 19.5, 0, 0, 0, -1, 0, 20, 1 / 60.0, 8);
        double low = 0;
        for (int i = 0; i < 12; i++) low = Math.min(low, lr.y(i));
        ok(len(lr) <= 20.0 * 1.01 && low > -2.5, "long rope: no stretch (" + len(lr) + "), shallow sag (" + low + ")");
        // even with a single constraint pass the tethers hold a long rope near its true sag (~2.1 for 24 over 23.5)
        CraneRopeSim one = new CraneRopeSim(12);
        for (int k = 0; k < 600; k++) one.step(0, 0, 0, 23.5, 0, 0, 0, -1, 0, 24, 1 / 60.0, 1);
        double low1 = 0;
        for (int i = 0; i < 12; i++) low1 = Math.min(low1, one.y(i));
        ok(low1 > -2.6, "tethers: no toothpaste sag with one pass (" + low1 + ")");
        // gravity along another frame's down (crane on a ship): sags that way
        CraneRopeSim g = new CraneRopeSim(12);
        for (int k = 0; k < 600; k++) g.step(0, 0, 0, 0, 4, 0, 1, 0, 0, 8, 1 / 60.0, 8);
        ok(g.x(6) > 2.0, "sags along the given down");
        // a frame hitch (huge dt) and a jumping end must not blow it up
        CraneRopeSim j = new CraneRopeSim(12);
        boolean fin = true;
        double worstY = 0;
        for (int k = 0; k < 100; k++) {
            j.step(0, 0, 0, 3, 0, 0, 0, -1, 0, 6, k == 50 ? 10.0 : 1 / 60.0, 8);
            for (int i = 0; i < j.nodes(); i++) {
                fin &= Double.isFinite(j.x(i)) && Double.isFinite(j.y(i));
                if (k >= 50) worstY = Math.max(worstY, Math.abs(j.y(i)));
            }
        }
        ok(fin && worstY < 10, "a frame hitch does not throw the rope (worst " + worstY + ")");
        CraneRopeSim hj = new CraneRopeSim(12);
        double jump = 0;
        for (int k = 0; k < 60; k++) {
            double[] was = new double[12];
            for (int i = 0; i < 12; i++) was[i] = hj.y(i);
            hj.step(0, 0, 0, 3, 0, 0, 0, -1, 0, 6, k == 50 ? 10.0 : 1 / 60.0, 8);
            if (k == 50) for (int i = 0; i < 12; i++) jump = Math.max(jump, Math.abs(hj.y(i) - was[i]));
        }
        ok(jump < 0.15, "a frame hitch moves the rope no more than a normal frame (" + jump + ")");
        CraneRopeSim jj = new CraneRopeSim(12);
        for (int k = 0; k < 100; k++) jj.step(0, 0, 0, 3 + (k % 2) * 20, 0, 0, 0, -1, 0, 6, 1 / 60.0, 8);
        boolean fin2 = true;
        for (int i = 0; i < jj.nodes(); i++) fin2 &= Double.isFinite(jj.x(i)) && Math.abs(jj.y(i)) < 100;
        ok(fin2, "a jumping end keeps it finite and bounded");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("gravity upward", "x[k + c] += v + acc * (c == 0 ? gx : c == 1 ? gy : gz);", "x[k + c] += v - acc * (c == 0 ? gx : c == 1 ? gy : gz);"),
    ("no drag", "public static final double GRAVITY = 14.0, DAMP = 0.96;", "public static final double GRAVITY = 14.0, DAMP = 1.0;"),
    ("segment length wrong", "double seg = len / (n - 1);", "double seg = len / (n + 3);"),
    ("one constraint pass", "for (int it = 0; it < Math.max(1, iterations); it++) {", "for (int it = 0; it < 1; it++) {"),
    ("no long-range attachment", "tether(i, ax, ay, az, i * seg);\n\t\t\t\ttether(i, bx, by, bz, (n - 1 - i) * seg);", ""),
    ("taut rope not straight", "if (cx * cx + cy * cy + cz * cz >= len * len) {\n\t\t\t\treturn;", "if (false) {\n\t\t\t\treturn;"),
    ("no frame-time clamp", "double h = Math.max(0.0, Math.min(dt, 0.05));", "double h = Math.max(0.0, dt);"),
]


def run(src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/crane"
        pkg.mkdir(parents=True)
        (pkg / "CraneRopeSim.java").write_text(src, encoding="utf-8")
        # RIG-7: CraneRopeSim.collide / raise use two small interfaces of the same package (compiled alongside)
        deps = [pkg / n for n in ("CraneRopePush.java", "CraneCellTest.java")]
        for d in deps:
            d.write_text((J / "crane" / d.name).read_text(encoding="utf-8"), encoding="utf-8")
        (t / "RopeHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(pkg / "CraneRopeSim.java")] + [str(d) for d in deps]
                           + [str(t / "RopeHarness.java")], capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-300:]
        return subprocess.run([java, "-cp", str(t / "out"), "RopeHarness"], capture_output=True, text=True, timeout=120).stdout


res = run(SIM)
if res is None:
    print("skip: no javac/java")
else:
    for line in res.splitlines():
        if line.startswith("FAIL"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "CraneRopeSim harness passes")
    for name, a, b in MUTATIONS:
        check(a in SIM, "mutation site present: " + name)
        out = run(SIM.replace(a, b))
        check(out is not None and "HARNESS fails=0" not in out, "mutation caught: " + name)

# ---- LIFT-2 offline physics: the real CraneLoadStep / CraneRopeMath / DeckRegistry at 60 Hz ----
LOAD_SRC = {n: (J / p).read_text(encoding="utf-8") for n, p in (
    ("CraneRopeMath", "crane/CraneRopeMath.java"), ("WheelVec", "vehicle/wheel/WheelVec.java"),
    ("WheelFrame", "vehicle/wheel/WheelFrame.java"), ("WheelBodyState", "vehicle/wheel/WheelBodyState.java"),
    ("DeckRegistry", "vs2/DeckRegistry.java"), ("DeckSnapshot", "vs2/DeckSnapshot.java"),
    ("CraneLoadLink", "vs2/CraneLoadLink.java"), ("CraneLoadContact", "vs2/CraneLoadContact.java"),
    ("CraneLoadRegistry", "vs2/CraneLoadRegistry.java"), ("CraneLoadStep", "vs2/CraneLoadStep.java"))}
LOAD_PKG = {"CraneRopeMath": "crane", "WheelVec": "vehicle/wheel", "WheelFrame": "vehicle/wheel", "WheelBodyState": "vehicle/wheel",
            "DeckRegistry": "vs2", "DeckSnapshot": "vs2", "CraneLoadLink": "vs2", "CraneLoadContact": "vs2",
            "CraneLoadRegistry": "vs2", "CraneLoadStep": "vs2"}

LOAD_HARNESS = r"""
import com.yourname.radaraddon.crane.CraneRopeMath;
import com.yourname.radaraddon.vehicle.wheel.*;
import com.yourname.radaraddon.vs2.*;
import java.util.*;
public class LoadHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static final double DT = 1 / 60.0, G = 9.81;
    static long clock = 1_000_000_000L;
    static final class Body {
        WheelVec com, comShip, v = WheelVec.ZERO, w = WheelVec.ZERO; double[] q = {0, 0, 0, 1}; double m, I;
        Body(WheelVec com, WheelVec comShip, double m, double r) { this.com = com; this.comShip = comShip; this.m = m; this.I = 0.4 * m * r * r; }
        WheelBodyState st() { return new WheelBodyState(com, comShip, WheelFrame.fromQuaternion(q[0], q[1], q[2], q[3]), v, w, m); }
        void step(WheelVec f, WheelVec t) {
            v = v.add(f.mul(DT / m)); w = w.add(t.mul(DT / I)); com = com.add(v.mul(DT));
            double ox = w.x, oy = w.y, oz = w.z, qx = q[0], qy = q[1], qz = q[2], qw = q[3];
            q[0] += 0.5 * DT * (ox * qw + oy * qz - oz * qy); q[1] += 0.5 * DT * (-ox * qz + oy * qw + oz * qx);
            q[2] += 0.5 * DT * (ox * qy - oy * qx + oz * qw); q[3] += 0.5 * DT * (-ox * qx - oy * qy - oz * qz);
            double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]); for (int i = 0; i < 4; i++) q[i] /= n;
        }
    }
    static WheelVec gravity(Body b) { return new WheelVec(0, -G * b.m, 0); }
    static double[] rope(Body b, long ship, WheelVec hook, WheelVec hookVel, WheelVec attach, double len, long pub, CraneLoadContact c) {
        Map<UUID, CraneLoadLink> links = new HashMap<>();
        if (len > 0) links.put(new UUID(1, 2), new CraneLoadLink(ship, hook, hookVel, new WheelVec[] {attach}, new double[] {len}, pub));
        return CraneLoadStep.step(b.st(), links, c, clock);
    }
    static WheelVec f(double[] r) { return r == null ? WheelVec.ZERO : new WheelVec(r[0], r[1], r[2]); }
    static WheelVec t(double[] r) { return r == null ? WheelVec.ZERO : new WheelVec(r[3], r[4], r[5]); }
    static WheelVec ground(Body b, double half) {
        double pen = half - b.com.y;
        if (pen <= 0) return WheelVec.ZERO;
        double k = b.m * Math.pow(2 * Math.PI * 3, 2), c = 2 * b.m * 2 * Math.PI * 3;
        return new WheelVec(0, k * pen - c * b.v.y, 0);
    }
    /** ground crane, hook fixed at (0,10,0), load m kg hanging on a 3 m rope from its top (1.5 m above its centre) */
    static Body hang(double m, double x0, int steps) {
        WheelVec ship = new WheelVec(1000, 64, 1000), attach = ship.add(new WheelVec(0, 1.5, 0)), hook = new WheelVec(0, 10, 0);
        Body b = new Body(new WheelVec(x0, 10 - 3 - 1.5 - 0.1, 0), ship, m, 2);
        for (int k = 0; k < steps; k++) {
            clock += (long) (DT * 1e9);
            double[] r = rope(b, 0, hook, WheelVec.ZERO, attach, 3, clock, null);
            b.step(f(r).add(gravity(b)), t(r));
        }
        return b;
    }
    public static void main(String[] a) {
        // unit facts
        ok(Math.abs(CraneRopeMath.reducedMass(1e4, 1e5) - 1e9 / 1.1e5) < 1e-6 && CraneRopeMath.reducedMass(0, 5e4) == 5e4,
           "reduced mass; a crane on the ground is infinitely heavy");
        ok(CraneRopeMath.tension(-0.2, 5, 1e5) == 0 && CraneRopeMath.tension(0.1, -50, 1e5) == 0, "a rope never pushes");
        ok(Math.abs(CraneRopeMath.extrapolation(0.5) - 0.1) < 1e-12 && CraneRopeMath.extrapolation(-1) == 0, "extrapolation bounded");
        // 1. hanging: static stretch g / w^2, settles, any mass
        for (double m : new double[] {1e3, 1e5, 1e7}) {
            Body b = hang(m, 0, 1200);
            double stretch = new WheelVec(0, 10, 0).sub(b.st().toWorld(b.comShip.add(new WheelVec(0, 1.5, 0)))).length() - 3;
            double want = G / (CraneRopeMath.OMEGA * CraneRopeMath.OMEGA);
            ok(Math.abs(stretch - want) < 0.03, "m=" + m + ": hangs with stretch g/w^2 (" + stretch + " vs " + want + ")");
            ok(b.v.length() < 0.01 && b.com.finite(), "m=" + m + ": settles (" + b.v.length() + " m/s)");
        }
        // 2. swing dies down
        Body s = hang(1e5, 1.5, 60);
        double early = 0; for (int k = 0; k < 240; k++) { clock += (long) (DT * 1e9);
            double[] r = rope(s, 0, new WheelVec(0, 10, 0), WheelVec.ZERO, s.comShip.add(new WheelVec(0, 1.5, 0)), 3, clock, null);
            s.step(f(r).add(gravity(s)), t(r)); early = Math.max(early, Math.abs(s.com.x)); }
        double late = 0; for (int k = 0; k < 1200; k++) { clock += (long) (DT * 1e9);
            double[] r = rope(s, 0, new WheelVec(0, 10, 0), WheelVec.ZERO, s.comShip.add(new WheelVec(0, 1.5, 0)), 3, clock, null);
            s.step(f(r).add(gravity(s)), t(r)); if (k > 900) late = Math.max(late, Math.abs(s.com.x)); }
        ok(late < 0.3 * early, "swing dies down (" + early + " -> " + late + ")");
        // 3. lifting: hook up 2 m/s for 3 s, published every game tick (3 physics steps), extrapolated between
        Body l = hang(1e5, 0, 600);
        WheelVec hook = new WheelVec(0, 10, 0); long pub = clock; WheelVec hv = WheelVec.ZERO; double maxF = 0;
        for (int k = 0; k < 900; k++) {
            clock += (long) (DT * 1e9);
            if (k % 3 == 0) { hv = k < 180 ? new WheelVec(0, 2, 0) : WheelVec.ZERO; hook = hook.add(hv.mul(3 * DT)); pub = clock; }
            double[] r = rope(l, 0, hook, hv, l.comShip.add(new WheelVec(0, 1.5, 0)), 3, pub, null);
            maxF = Math.max(maxF, f(r).length());
            l.step(f(r).add(gravity(l)), t(r));
        }
        ok(l.com.y > 10 - 3 - 1.5 + 5.5 && l.v.length() < 0.02, "lifted ~6 m and settles (" + l.com.y + ")");
        ok(maxF <= CraneRopeMath.CAP_G * 1e5 * G * 1.0001, "pull never above the cap");
        // 4. jerk: the hook jumps 1 m up at 60 m/s for one publication - capped
        Body j = hang(1e5, 0, 600); clock += (long) (DT * 1e9);
        double[] jr = rope(j, 0, new WheelVec(0, 11, 0), new WheelVec(0, 60, 0), j.comShip.add(new WheelVec(0, 1.5, 0)), 3, clock, null);
        ok(f(jr).length() <= CraneRopeMath.CAP_G * 1e5 * G * 1.0001 && f(jr).length() > 2 * 1e5 * G, "a jerk is capped at 4 load weights (" + f(jr).length() + ")");
        // 5. set down: the hook lowered until the load rests on the ground - the rope goes slack, no pull
        Body d = hang(1e5, 0, 300); WheelVec hd = new WheelVec(0, 10, 0); double lastPull = -1;
        for (int k = 0; k < 900; k++) { clock += (long) (DT * 1e9); if (hd.y > 5) hd = hd.add(new WheelVec(0, -0.01, 0));
            double[] r = rope(d, 0, hd, new WheelVec(0, hd.y > 5 ? -0.6 : 0, 0), d.comShip.add(new WheelVec(0, 1.5, 0)), 3, clock, null);
            lastPull = f(r).length(); d.step(f(r).add(gravity(d)).add(ground(d, 1.5)), t(r)); }
        ok(lastPull == 0 && Math.abs(d.com.y - 1.5) < 0.1, "set down: rope slack, no pull, load on the ground (" + lastPull + ")");
        // 6. pseudo-contact pushes the load out along the normal, and stops when it is out
        Body c = new Body(new WheelVec(0, 5, 0), new WheelVec(1000, 64, 1000), 1e5, 2);
        CraneLoadContact in = new CraneLoadContact(new WheelVec(1, 0, 0), 3, 0, 0);
        for (int k = 0; k < 30; k++) { clock += (long) (DT * 1e9); in = new CraneLoadContact(new WheelVec(1, 0, 0), 3, 0, clock);
            double[] r = rope(c, 0, WheelVec.ZERO, WheelVec.ZERO, WheelVec.ZERO, -1, clock, in); c.step(f(r), t(r)); }
        double vOut = c.v.x;
        for (int k = 0; k < 30; k++) { clock += (long) (DT * 1e9); double[] r = rope(c, 0, WheelVec.ZERO, WheelVec.ZERO, WheelVec.ZERO, -1, clock, null); c.step(f(r), t(r)); }
        ok(vOut > 0.3 && Math.abs(c.v.x - vOut) < 1e-9, "pseudo-contact pushes out along its normal, then stops (" + vOut + ")");
        // 6b. take-up (hook already at the top): the load rests on the ground with its sling just straight; the sling
        // shortens 0.1 per game tick (2 blocks/s) for 2 s - the load comes up about as much and settles hanging
        Body u = new Body(new WheelVec(0, 1.5, 0), new WheelVec(1000, 64, 1000), 2e4, 2);
        WheelVec uh = new WheelVec(0, 10, 0), ua = u.comShip.add(new WheelVec(0, 1.5, 0));
        double sling = 10 - 3.0;
        for (int k = 0; k < 120; k++) { clock += (long) (DT * 1e9); double[] r = rope(u, 0, uh, WheelVec.ZERO, ua, sling, clock, null);
            u.step(f(r).add(gravity(u)).add(ground(u, 1.5)), t(r)); }
        double before = u.com.y;
        for (int k = 0; k < 900; k++) { clock += (long) (DT * 1e9); if (k % 3 == 0 && k < 120) sling -= 0.1;
            double[] r = rope(u, 0, uh, WheelVec.ZERO, ua, sling, clock, null); u.step(f(r).add(gravity(u)).add(ground(u, 1.5)), t(r)); }
        ok(Math.abs(before - 1.5) < 0.05 && u.com.y > 1.5 + 3.5 && u.v.length() < 0.02,
           "taking up the sling lifts a resting load and it settles (" + before + " -> " + u.com.y + ")");
        // 6c. crane on a parked / static ship: no physics snapshot of it (user 11-03: "钢索一直是软的，只有我把原车抬起来才硬
        // 一次") - the main thread's world hook point pulls, the ship counts as fixed and gets no reaction
        long parked = 991;
        Body ps = hang(1e4, 0, 1);
        WheelVec pHook = new WheelVec(0, 10, 0), pAttach = ps.comShip.add(new WheelVec(0, 1.5, 0));
        double[] pd = new double[CraneLoadStep.DIAG_LEN];
        for (int k = 0; k < 1200; k++) { clock += (long) (DT * 1e9);
            Map<UUID, CraneLoadLink> pl = new HashMap<>();
            pl.put(new UUID(3, 4), new CraneLoadLink(parked, new WheelVec(77, 88, 99), WheelVec.ZERO, pHook, WheelVec.ZERO,
                    new WheelVec[] {pAttach}, new double[] {3}, clock));
            double[] r = CraneLoadStep.step(ps.st(), pl, null, clock, pd);
            ps.step(f(r).add(gravity(ps)), t(r)); }
        double pStretch = pHook.sub(ps.st().toWorld(pAttach)).length() - 3;
        ok(Math.abs(pStretch - G / (CraneRopeMath.OMEGA * CraneRopeMath.OMEGA)) < 0.03 && ps.v.length() < 0.01
           && DeckRegistry.drainReaction(parked) == null && pd[CraneLoadStep.D_NO_SNAPSHOT] == 1,
           "parked crane ship: the world hook point holds the load (stretch " + pStretch + "), no reaction, probe counts it");
        // ...but a link without a world hook point (nothing to fall back on) pulls nothing
        Map<UUID, CraneLoadLink> nl = new HashMap<>();
        nl.put(new UUID(5, 6), new CraneLoadLink(parked, pHook, WheelVec.ZERO, new WheelVec[] {pAttach}, new double[] {1}, clock));
        double[] nr = CraneLoadStep.step(ps.st(), nl, null, clock, null);
        ok(nr != null && f(nr).length() == 0, "no snapshot and no world point: no pull (never a shipyard point as world)");
        // 7. crane on a ship: the ship takes the opposite pull at its hook (sinks and heels toward the boom), any mass ratio
        for (double ratio : new double[] {0.2, 1, 10}) {
            double mB = 1e5, mA = ratio * mB; long aid = 77;
            Body A = new Body(new WheelVec(0, 0, 0), new WheelVec(5000, 64, 5000), mA, 5);
            WheelVec hookLocal = A.comShip.add(new WheelVec(6, 8, 0));
            WheelVec hw = A.st().toWorld(hookLocal);
            Body B = new Body(hw.sub(new WheelVec(0, 4 + 1.5 + 0.05, 0)), new WheelVec(1000, 64, 1000), mB, 2);
            double kb = mA * Math.pow(2 * Math.PI * 0.3, 2), cb = 2 * 0.7 * mA * 2 * Math.PI * 0.3;
            double kr = A.I * Math.pow(2 * Math.PI * 0.25, 2), cr = 2 * 0.7 * A.I * 2 * Math.PI * 0.25;
            boolean fin = true; double vmax = 0;
            for (int k = 0; k < 3600; k++) {
                clock += (long) (DT * 1e9);
                DeckRegistry.publish(aid, A.st(), clock);
                double[] rx = DeckRegistry.drainReaction(aid);
                WheelVec fa = new WheelVec(0, mA * G - kb * A.com.y - cb * A.v.y, 0).add(gravity(A));
                WheelVec rot = new WheelVec(2 * A.q[0], 2 * A.q[1], 2 * A.q[2]);
                WheelVec ta = rot.mul(-kr).sub(A.w.mul(cr));
                if (rx != null) { fa = fa.add(new WheelVec(rx[0], rx[1], rx[2])); ta = ta.add(new WheelVec(rx[3], rx[4], rx[5])); }
                A.step(fa, ta);
                double[] r = rope(B, aid, hookLocal, WheelVec.ZERO, B.comShip.add(new WheelVec(0, 1.5, 0)), 4, clock, null);
                B.step(f(r).add(gravity(B)), t(r));
                fin &= A.com.finite() && B.com.finite(); vmax = Math.max(vmax, Math.max(A.v.length(), B.v.length()));
            }
            double sink = -A.com.y, want = mB * G / kb;
            ok(fin && vmax < 100, "ratio " + ratio + ": stays finite and bounded (vmax " + vmax + ")");
            ok(Math.abs(sink - want) < 0.25 * want, "ratio " + ratio + ": crane ship takes the load (sinks " + sink + " vs " + want + ")");
            ok(A.q[2] < -1e-4, "ratio " + ratio + ": heels toward the boom (qz " + A.q[2] + ")");
            ok(B.v.length() < 0.05, "ratio " + ratio + ": load settles (" + B.v.length() + ")");
        }
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

LOAD_MUTATIONS = [
    ("CraneRopeMath", "swing damping pushes", "WheelVec f = dir.mul(t).add(rel.reject(dir).mul(swing));", "WheelVec f = dir.mul(t).add(rel.reject(dir).mul(-swing));", "CraneLoadStep"),
    ("CraneRopeMath", "no damping along the rope", "double k = mEff * OMEGA * OMEGA, c = 2.0 * ZETA * mEff * OMEGA;", "double k = mEff * OMEGA * OMEGA, c = 0.0;", None),
    ("CraneRopeMath", "softer rope", "OMEGA = 2.0 * Math.PI * 1.2", "OMEGA = 2.0 * Math.PI * 0.6", None),
    ("CraneRopeMath", "no cap", "return pull <= cap || pull <= 0.0 ? 1.0 : cap / pull;", "return 1.0;", None),
    ("CraneRopeMath", "crane mass ignored", "return craneMass * loadMass / (craneMass + loadMass);", "return loadMass;", None),
    ("CraneRopeMath", "rope pushes", "if (stretch <= 0.0 || mEff <= 0.0) {", "if (mEff <= 0.0) {", None),
    ("CraneLoadStep", "reaction the wrong way", "DeckRegistry.addReaction(rShip[i], rForce[i].mul(-scale), rPoint[i]);", "DeckRegistry.addReaction(rShip[i], rForce[i].mul(scale), rPoint[i]);", None),
    ("CraneLoadStep", "contact pulls in", "WheelVec push = contact.normal.mul(mB * acc);", "WheelVec push = contact.normal.mul(-mB * acc);", None),
    ("CraneLoadStep", "parked crane ship pulls nothing", "} else if (link.craneShip <= 0 || link.hookWorld != null) {", "} else if (link.craneShip <= 0) {", None),
    ("CraneLoadStep", "parked crane ship takes a reaction", "reactShip = link.craneShip;", "reactShip = link.craneShip;\n\t\t\t} else if (link.craneShip > 0 && link.hookWorld != null) { reactShip = link.craneShip; hookW = link.hookWorld; hookV = link.hookWorldVel; mA = 0.0;", None),
]


def run_load(sources):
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
        (t / "LoadHarness.java").write_text(LOAD_HARNESS, encoding="utf-8")
        files.append(str(t / "LoadHarness.java"))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-400:]
        return subprocess.run([java, "-cp", str(t / "out"), "LoadHarness"], capture_output=True, text=True, timeout=240).stdout


lres = run_load(LOAD_SRC)
if lres is None:
    print("skip: no javac/java (load sim)")
else:
    for line in lres.splitlines():
        if line.startswith("FAIL") or line.startswith("compile"):
            print("  load", line)
    check("HARNESS fails=0" in lres, "LIFT-2 load simulation passes (real CraneLoadStep / CraneRopeMath / DeckRegistry)")
    for file, name, a, b, alt in LOAD_MUTATIONS:
        target = alt or file
        check(a in LOAD_SRC[target], "load mutation site present: " + name)
        srcs = dict(LOAD_SRC)
        srcs[target] = srcs[target].replace(a, b)
        out = run_load(srcs)
        check(out is not None and "HARNESS fails=0" not in out, "load mutation caught: " + name)

# ---- server rules ----
ch = body(OPS_R, "public static void clickHook(ServerPlayer p, AbstractContraptionEntity hookLevel, BlockPos local) {")
check("!ctrl.hoist()" in ch and ch.count("OrdinanceTelCargoOps.toggle(hookLevel, local, p);") == 2,
      "a hook block that is not a hook level, or sneak with no ropes: the C2 grab / release as before")
check("p.isShiftKeyDown()" in ch and "ctrl.ropes().clear();" in ch and 'say(p, "released");' in ch, "sneak: let every rope go")
check('held.hookId.equals(hookLevel.getUUID())' in ch and 'say(p, "back");' in ch, "click the hook holding its rope: put it back")
check("ctrl.ropes().size() + holders(hookLevel.getUUID()) >= MAX_LEGS" in ch and "HELD.put(" in ch and 'say(p, "take");' in ch,
      "pull a rope (at most 4 per hook, held ones included)")
check(ch.count("tel.sendData();") >= 3, "every change goes out in the turret packet")
rc = body(OPS_R, "public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {")
check("event.getLevel().isClientSide()" in rc and "HELD.get(sp.getUUID())" in rc and "event.setCanceled(true);" in rc
      and "event.getHitVec().getLocation()" in rc, "server: a held rope takes the block click (no use / placement), hit point kept")
at = body(OPS_R, "private static void attach(ServerPlayer p, Level level, CraneRopeHold held, BlockPos clicked, Vec3 hit) {")
check("VsPhysics.shipAt(level, clicked)" in at and 'say(p, "not_ship");' in at, "only onto a VS craft")
check("VsPhysics.shipAt(level, held.telPos)" in at and 'say(p, "own_ship");' in at, "never onto the ship the crane stands on")
check("d > MAX_ROPE" in at and "ctrl.ropes().size() >= MAX_LEGS" in at, "at most 24 blocks, at most 4 ropes")
check("ctrl.ropes().add(new CraneRopeLeg(hit, Math.max(0.5, d), targetId));" in at and "VsPhysics.pointToWorld(target, hit, false)" in at,
      "hooked at the craft's shipyard point (rides the craft), rope = current distance")
tk = body(OPS_R, "public static void tick(OrdinanceTelBlockEntity tel) {")
check("HOLD_RANGE" in tk and "HELD.remove(e.getKey());" in tk, "a held rope drops when its player is gone or walks off")
check("PlayerLoggedOutEvent" in OPS_R and "PlayerChangedDimensionEvent" in OPS_R, "dropped on logout / level change")
hw = body(OPS_R, "public static Vec3 hookWorld(Level level, BlockPos telPos, Entity hookLevel) {")
check("VsPhysics.shipAt(level, telPos)" in hw and "VsPhysics.pointToWorld(crane, p, false)" in hw,
      "hook point to the world: through the crane ship's transform when the crane stands on a ship")
ws = body(OPS_R, "public static ListTag writeSync(OrdinanceTelBlockEntity tel) {")
check('t.putUUID("Hook"' in ws and 't.put("Legs"' in ws and 't.put("Holders", holders);' in ws, "sync: per hook its ropes and holders")
check('t.putDouble("L", length);' in LEG and 't.putLong("Ship", shipId);' in LEG and "CraneRopeOps.MAX_LEGS" in LEG, "rope data")
# ---- storage / sync / entry points ----
check('NBT_HOOK_LEGS = "TelHookLegs"' in CTRL and "t.put(NBT_HOOK_LEGS, com.yourname.radaraddon.crane.CraneRopeLeg.saveAll(ropes));" in CTRL
      and CTRL.count("CraneRopeLeg.loadAll(") >= 2, "ropes saved with the hook level (new key TelHookLegs), read on restore and load")
check('compound.put("TelHookRopes", com.yourname.radaraddon.crane.CraneRopeOps.writeSync(this));' in TELBE
      and 'ropeSync = compound.getList("TelHookRopes"' in TELBE and "CraneRopeHolding.noteSync(getBlockPos(), ropeSync);" in TELBE,
      "turret client packet carries the ropes (new key TelHookRopes)")
check("com.yourname.radaraddon.crane.CraneRopeOps.tick(this);" in body(TELBE, "public void tick() {"), "turret tick drops stale holds")
check("CraneRopeOps.clickHook(sp, contraptionEntity, localPos);" in INTER, "right click on the hook goes to the rope rules")
check("if (!com.yourname.radaraddon.crane.CraneRopeOps.releaseAll(root, p)) {" in GUN, "seat M: let the ropes go first, else C2")
check("net.minecraft.client" not in HOLDING and "public static boolean holds(UUID player)" in HOLDING,
      "holder state reachable from common code carries no client classes")
check("CraneRopeHolding.holds(mc.player.getUUID())" in CLI and "event.setCanceled(true);" in CLI and "Dist.CLIENT" in CLI,
      "client: no local use / placement while holding a rope (the packet still goes to the server)")
# ---- probe ----
hs = body(OPS, "private static void hoistServer(")
hw = body(OPS, "private static String hoistBlockedWhy(")
check('String why = hoistBlockedWhy(world, host, child, ctrl, next - len);' in hs
      and "if (hoistShipBlocked(world, host, child, ctrl, delta)) {" in hw, "lowering also asks the world / ship probe")
hb = body(OPS, "static boolean hoistShipBlocked(")
check("VsPhysics.pointToWorld(crane, p, false)" in hb and "WorldShipRayClip.clip(world, p, to, skip)" in hb
      and "VsPhysics.directionToWorld(crane, new Vec3(0, -1, 0), false)" in hb,
      "bottom samples to the world (crane ship transform), rayed along the turret's down, own ship skipped")
check("held.contains(hit.shipId())" in hb and "WorldShipRayClip.clipWorld(world, p, to)" in hb,
      "a craft this hook holds does not stop it (it is being set down); the ground under it does")
check("rays >= HOIST_RAYS" in hb, "bounded rays per step")
# ---- rendering ----
check("slingRopes(be, n, pt, vc, ms.last().pose(), origin);" in REN and "if (top.y - bottom.y >= 0.02) {" in REN,
      "slings drawn for every hook level, also with the hoist rope fully in")
sl = body(REN, "static void slingRopes(net.minecraft.world.level.Level level")  # RIG-5: the shared overload, the old one hands over
check("VsPhysics.pointToWorld(craft, leg.attach, true)" in sl and "toFrame(crane, w)" in sl and "directionToLocal(crane, g, true)" in sl,
      "craft point: its render transform to the world, then into the crane ship's frame; gravity likewise")
check("p.getPosition(pt)" in sl and "#h" in sl, "a held rope runs to the holder's hand")
check("new CraneRopeSim(SLING_NODES)" in REN and "sim.step(" in REN and "pruneSims();" in sl, "micro-physics per rope, idle ones dropped")
# ---- LIFT-2 wiring ----
LIFT = (J / "crane/CraneLiftOps.java").read_text(encoding="utf-8")
IND = (J / "vs2/VsCraneLoadInducer.java").read_text(encoding="utf-8")
STEP = LOAD_SRC["CraneLoadStep"]
REG = (J / "vs2/CraneLoadRegistry.java").read_text(encoding="utf-8")
tb = body(TELBE, "public void tick() {")
check("com.yourname.radaraddon.crane.CraneLiftOps.tick(this);" in tb
      and tb.index("CraneRopeOps.tick(this);") < tb.index("CraneLiftOps.tick(this);"),
      "turret tick publishes the ropes' pull (after the hold bookkeeping)")
ph = body(LIFT, "private static void publishHook(")
check("CraneLoadRegistry.publish(id, hook.getUUID(), new CraneLoadLink(craneId, wv(p), wv(vel), pw == null ? null : wv(pw)," in ph
      and "Vec3 pw = crane == null ? p : VsPhysics.pointToWorld(crane, p, false);" in ph and "VsPhysics.wake(crane)" not in ph
      and "CraneLoadRegistry.withdraw(gone, hook.getUUID());" in ph,
      "per hook and craft: publish every tick, withdraw what it let go")
check("id == craneId" in ph and "VsPhysics.shipId(craft) != id" in ph, "never pulls the crane's own ship or a stale id")
check("VsCraneLoadInducer.getOrCreate(craft) != null;" in ph and "VsDeckInducer.getOrCreate(crane);" in ph,
      "craft gets the pulling inducer, a crane ship the reaction inducer")
check("VsPhysics.wake(craft);" in ph and "VsPhysics.wake(crane)" not in ph and "% 20L" not in ph,
      "the craft kept awake every tick (QoS auto freeze); the crane's own ship left as it is (parked = fixed base)")
ct = body(LIFT, "private static void contact(")
check("samples++ >= CONTACT_SAMPLES" in ct and "WorldShipRayClip.hasCollisionVoxel(level, p, craftId)" in ct
      and "VsPhysics.pointToWorld(crane, p, false)" in ct and "box.contains(p)" in ct,
      "pseudo-contact: bounded crane block samples, to the world, inside the craft's voxels")
check("CraneLoadRegistry.clear();" in body(LIFT, "public static void onServerStopped(") and "ServerStoppedEvent" in LIFT,
      "static tables cleared when the server stops")
check("if (tel != null && com.yourname.radaraddon.crane.CraneLiftOps.loadResting(world, tel.getBlockPos(), child, ctrl)) {" in hw,
      "lowering stops once the craft is set down (every rope slack)")
lr = body(LIFT, "public static boolean loadResting(")
check("ctrl.ropes().isEmpty()" in lr and "h.distanceTo(w) >= leg.length - SLACK" in lr, "resting = ropes exist and all are slack")
af = body(IND, "public void applyForces(")
check("if (physShip.isStatic()) {" in af and "CraneLoadStep.step(b, links, contact, now, probe)" in af
      and "applyInvariantForce" in af and "applyInvariantTorque" in af and "VsDeckInducer.readBody(physShip)" in af,
      "craft inducer: skips static, real body (physShip mass), runs CraneLoadStep, applies force + torque")
check("s.setAttachment(VsCraneLoadInducer.class, created);" in IND and "saveAttachment" not in IND,
      "inducer is a transient attachment (nothing new saved on the ship)")
check("org.valkyrienskies" not in STEP and "net.minecraft" not in STEP, "CraneLoadStep stays pure (the simulator runs it)")
tu = body(LIFT, "static boolean takeUp(")
check("ctrl.hauling(level.getGameTime())" in tu and "ctrl.angle() > ctrl.min() + 1.0E-3F" in tu
      and "Math.max(MIN_SLING, leg.length - step)" in tu and "TelescopicBoomMath.clampSlew(ctrl.slew()) / 20.0" in tu,
      "take-up: only hauling in with the hook fully up; every sling shortens at the hoist speed, down to MIN_SLING")
lt = body(LIFT, "public static void tick(")
check(lt.index("takeUp(level, OrdinanceTelNestOps.controlOf(hook))") < lt.index("publishHook(level, hook, crane, craneId, now, crafts);")
      and "level.getGameTime() % TAKE_UP_SYNC == 0L : was != null" in lt and "tel.sendData();" in lt,
      "take-up before publishing; turret packet every few ticks while it runs and once when it stops")
check("public void setHaul(boolean on, long gameTime) {" in CTRL and "return hoist && gameTime <= haulUntil;" in CTRL
      and "HAUL_HOLD_TICKS = 20L" in CTRL and "haul" not in body(CTRL, "public CompoundTag save() {"),
      "haul-in command lapses by itself (a removed drive cannot keep shortening), not saved")
lm = body(LIFT, "public static double liftedMass(")
check("VsPhysics.inertiaMass(craft)" in lm and "seen.add(leg.shipId)" in lm and "loadResting(level, tel.getBlockPos(), hook, ctrl)" in lm,
      "LIFT-3 load: real inertia mass, each craft once, nothing while set down")
check("VsPhysics.mass(" not in LIFT, "never the fake 100 t VsPhysics.mass")
check("STALE_NANOS = 3_000_000_000L" in REG and "nowNanos - link.nanos <= STALE_NANOS" in REG
      and "nowNanos - c.nanos > CONTACT_STALE_NANOS" in REG and "CONTACT_STALE_NANOS = 250_000_000L" in REG,
      "a crane that stops ticking lets go after 3 s (lag spikes no longer drop the load); contact is fresh or nothing")
# ---- probe (user 11-03: "你打了探针没有") ----
pr = body(LIFT, "private static void probe(")
check('"[crane-probe] hook "' in pr and "CraneLoadRegistry.probeOf(id)" in pr and "(gt + hook.getId()) % PROBE_TICKS != 0L" in pr
      and "stretch" in pr and "physHook" in pr and "mass(main)" in pr and "LOG.info(sb.toString());" in pr,
      "probe: one line per hook every 2 s - lengths vs real distances, masses, the physics step's own numbers")
check("CraneLoadRegistry.probe(id, probe);" in IND and "CraneLoadStep.step(b, links, contact, now, probe)" in IND
      and "probe[CraneLoadRegistry.P_STATIC] = physShip.isStatic() ? 1 : 0;" in IND,
      "the craft inducer records every step (static or not) for the probe")
check("Arrays.fill(diag, 0, Math.min(diag.length, DIAG_LEN), 0.0)" in STEP, "step fills only its own probe slots")
# ---- resources ----
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = [f"message.radaraddon.crane_rope.{k}" for k in ("take", "back", "full", "released", "dropped", "not_ship",
                                                           "own_ship", "too_far", "attached")]
    missing = [k for k in keys if k not in d]
    check(not missing, f"{lang}: rope messages {missing}")
check((ROOT / "docs/ai/tasks/2026-11-03-crane-lift.md").exists(), "task card LIFT")

print(f"test_crane_lift: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
