#!/usr/bin/env python3
"""RIG-9 (PL-013 flat crane): climbable crane ropes - the real CraneRopeClimbMath through javac (card section 4 items
1-8, with the review 8 cases), mutations that must be caught, and source checks of the wiring (item 9).
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
MATH = (J / "crane/CraneRopeClimbMath.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.crane;
import static com.yourname.radaraddon.crane.CraneRopeClimbMath.*;
public class ClimbHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static boolean near(double a, double b, double e) { return Math.abs(a - b) < e; }
    static double[] v(double x, double y, double z) { return new double[] {x, y, z}; }
    static double[] add(double[] a, double[] b) { return v(a[0] + b[0], a[1] + b[1], a[2] + b[2]); }
    /** brute force: rope sampled finely against the axis sampled finely */
    /** brute force: the distance is convex along the rope - ternary search to 1e-12 */
    static double brute(double[] a, double[] b, double[] p, double[] q) {
        double lo = 0, hi = 1;
        for (int i = 0; i < 300; i++) {
            double m1 = lo + (hi - lo) / 3, m2 = hi - (hi - lo) / 3;
            if (pt(a, b, p, q, m1) <= pt(a, b, p, q, m2)) hi = m2; else lo = m1;
        }
        return pt(a, b, p, q, (lo + hi) / 2);
    }
    static double pt(double[] a, double[] b, double[] p, double[] q, double s) {
        double[] r = lerp(b, a, s);
        double[] d = sub(q, p);
        double t = clamp(dot(sub(r, p), d) / Math.max(1e-12, dot(d, d)));
        return Math.sqrt(dist2(r, lerp(p, q, t)));
    }
    /** rotate (x, z) about the origin by a right-hand angle th (radians) about +Y */
    static double[] rotY(double[] p, double[] c, double th) {
        double x = p[0] - c[0], z = p[2] - c[2], co = Math.cos(th), si = Math.sin(th);
        return v(c[0] + x * co + z * si, p[1], c[2] - x * si + z * co);
    }
    public static void main(String[] x) {
        // 1. closest
        double[] top = v(0, 10, 0), bot = v(0, 2, 0);
        double[] r = toPlayer(top, bot, v(0.3, 4, 0));
        ok(near(r[2], 0.3, 1e-9) && r[2] <= GRAB, "1. vertical rope 0.3 off: distance 0.3, grabbable");
        r = toPlayer(top, bot, v(0, 4, 0.5));
        ok(near(r[2], 0.5, 1e-9) && r[2] > GRAB, "1. vertical rope 0.5 off: distance 0.5, not grabbable");
        ok(near(r[0], (4 + 0.9 - 2) / 8.0, 1e-9), "1. parallel: the axis middle projected (t from the bottom)");
        double[][][] cases = {
            {v(0, 10, 0), v(3, 2, 1), v(1.2, 4, 0.6), v(1.2, 5.6, 0.6)},     // slanted rope through the body
            {v(0, 10, 0), v(0, 6, 0), v(0.2, 2, 0), v(0.2, 3.6, 0)},         // rope end above the head
            {v(0, 1, 0), v(0, -3, 0), v(0.2, 2, 0.1), v(0.2, 3.6, 0.1)},     // rope end below the feet
            {v(-2, 5, -2), v(4, 1, 3), v(0.5, 2, 0.5), v(0.5, 3.6, 0.5)},
            {v(0, 9, 0), v(0, 1, 0), v(0.25, 3, 0.1), v(0.25, 4.6, 0.1)},    // parallel inside
        };
        for (int i = 0; i < cases.length; i++) {
            double[][] c = cases[i];
            double d = closest(c[0], c[1], c[2], c[3])[2];
            ok(near(d, brute(c[0], c[1], c[2], c[3]), 1e-6), "1. case " + i + " matches brute force: " + d + " vs " + brute(c[0], c[1], c[2], c[3]));
        }
        // 2. follow (hoist rope): slew 10 deg about the base axis at x = -20 (review 8: t0 = 0.4, offset (0.3, 0.1))
        double[] axis = v(-20, 0, 0);
        double[] pos = v(0.3, 5.2, 0.1);
        double th = Math.toRadians(10);
        double[] a1 = rotY(top, axis, th), b1 = rotY(bot, axis, th);
        double dYaw = -10;   // right-hand +10 deg about +Y = MC yaw -10
        double[] d = follow(top, bot, a1, b1, true, pos, dYaw);
        double[] want = rotY(pos, axis, th);   // the whole rig (rope and the player beside it) turned
        double[] got = add(pos, d);
        ok(near(got[0], want[0], 1e-9) && near(got[1], want[1], 1e-9) && near(got[2], want[2], 1e-9),
            "2. slew: the player turns with the rope (point moved + offset turned)");
        ok(d[3] == 0, "2. slew: not pressed");
        d = follow(top, bot, top, v(0, 3, 0), true, v(0.3, 5.2, 0.1), 0);
        ok(near(d[1], 1, 1e-9) && near(d[0], 0, 1e-12) && near(d[2], 0, 1e-12) && d[3] == 0, "2. haul in 1 (hook up 1, top fixed): player up 1");
        d = follow(top, bot, top, v(0, 1, 0), true, v(0.3, 5.2, 0.1), 0);
        ok(near(d[1], -1, 1e-9), "2. pay out 1: player down 1");
        // player 7 above the hook (length 8); hook up 2 -> length 6, room 6 - TOP_GAP = 4.1 above the new hook (y 4)
        d = follow(top, bot, top, v(0, 4, 0), true, v(0, 9, 0), 0);
        ok(near(9 + d[1], 4 + (6 - TOP_GAP), 1e-9) && d[3] == 1, "2. haul in past the room: pressed down to length - TOP_GAP (flagged)");
        // 3. follow (sling): fraction kept
        double[] eye = v(0, 10, 0), att = v(4, 2, 0);
        double[] eye1 = v(1, 11, 0), att1 = v(4, 1, 2);
        double[] p3 = lerp(att, eye, 0.25);
        d = follow(eye, att, eye1, att1, false, p3, 0);
        double[] w3 = lerp(att1, eye1, 0.25);
        got = add(p3, d);
        ok(near(got[0], w3[0], 1e-9) && near(got[1], w3[1], 1e-9) && near(got[2], w3[2], 1e-9), "3. sling: the same fraction");
        d = follow(eye, att, eye1, att1, true, p3, 0);
        got = add(p3, d);
        ok(!(near(got[0], w3[0], 1e-6) && near(got[1], w3[1], 1e-6) && near(got[2], w3[2], 1e-6)), "3. (hoist rule differs from the sling rule here)");
        // 4. yaw: hook +X turned right-hand +th about +Y
        double[] hx0 = v(1, 0, 0), hx1 = rotY(hx0, v(0, 0, 0), th);
        double dy = wrap(yawOf(hx1[0], hx1[2]) - yawOf(hx0[0], hx0[2]));
        ok(near(dy, -10, 1e-9), "4. right-hand +10 deg about +Y is MC yaw -10 (" + dy + ")");
        double[] o = v(0.25, 0, -0.1);
        double[] o1 = rotYaw(o[0], o[2], dy);
        double rel0 = wrap(yawOf(o[0], o[2]) - yawOf(hx0[0], hx0[2])), rel1 = wrap(yawOf(o1[0], o1[1]) - yawOf(hx1[0], hx1[2]));
        ok(near(rel0, rel1, 1e-9), "4. the offset keeps its bearing to the boom");
        ok(near(wrap(190), -170, 1e-12) && near(wrap(-190), 170, 1e-12) && near(wrap(-180), -180, 1e-12), "4. wrap");
        // 5. grab rules (review 3 / 7 / 10)
        double any = Double.NEGATIVE_INFINITY;
        ok(grab(0.3, false, false, 0, 3, 0, any), "5. in the air near: grab");
        ok(!grab(0.3, false, false, 0, 0.3, 0, any), "5. in the air with the rope below the knee (a hop by a sling's attach point): no grab");
        ok(!grab(0.3, true, false, 1, 3, 0, any), "5. on the ground, no keys: no grab");
        ok(grab(0.3, true, true, 0.9, 1.0, 0, any), "5. on the ground walking at it, chest high: grab");
        ok(!grab(0.3, true, true, -0.5, 1.0, 0, any), "5. walking away from it: no grab");
        ok(!grab(0.3, true, true, 0.9, 0.5, 0, any), "5. a sling's low end on the deck (rope below feet + 0.9): no grab");
        ok(!grab(0.46, false, true, 1, 3, 0, any), "5. beyond GRAB: no grab");
        ok(!grab(Double.NaN, false, true, 1, 3, 0, any), "5. NaN distance: no grab");
        ok(!grab(0.3, false, false, 0, 3, 0, minFeet(true, 0.5)) && grab(0.3, false, false, 0, 3, 0.4, minFeet(true, 0.5)),
            "5. hoist rope: feet more than FOOT_UNDER under the hook top (inside the hook) - no grab; on it - grab");
        ok(minFeet(false, 5) == Double.NEGATIVE_INFINITY, "5. slings: no feet floor");
        // review 3: a steep slanted rope passing 0.3 beside the shins - the segment-to-axis closest point is at the feet, the
        // rope point nearest the chest is at chest height
        double[] sa = v(0.3, 6, 1.8), sb = v(0.3, -3, -0.9), f0 = v(0, 0, 0);
        double[] cs = toPlayer(sa, sb, f0);
        double closestY = lerp(sb, sa, cs[0])[1], ry = ropeY(sa, sb, f0);
        ok(cs[2] <= GRAB && closestY < CHEST - CHEST_TOL, "5. (the closest point alone would say: below the chest, " + closestY + ")");
        ok(near(ry, 1.8 / 2.18, 1e-9) && grab(cs[2], true, true, 1, ry, 0, any), "5. slanted rope at the chest: grab (ropeY " + ry + ")");
        // 6. hold, taut
        double[] h = hold(0.5, 0.2);
        double hx = 0.5 + h[0], hz = 0.2 + h[1];
        ok(near(Math.sqrt(hx * hx + hz * hz), HOLD, 1e-12) && near(hz / hx, 0.4, 1e-12), "6. hold pulls back to HOLD along the offset");
        h = hold(0.1, 0.1);
        ok(h[0] == 0 && h[1] == 0, "6. inside HOLD: no pull");
        ok(taut(9.75, 10) && taut(10.2, 10) && !taut(9.65, 10), "6. taut: chord >= length - 0.3 (review 4: CraneLiftOps.SLACK)");
        // review 2: backing off straight at the ladder's 0.15 a tick from HOLD lets go in one tick
        double off = HOLD, ticks = 0;
        while (off <= LET_GO_BACK && ticks < 20) { off += 0.15; ticks++; }
        ok(ticks == 1 && LET_GO_BACK < GRAB, "6. back off from HOLD at 0.15/tick: let go after " + ticks + " tick(s)");
        // 7. closed loop: radius 20, 30 deg/s for 100 ticks
        double[] ra = v(0, 12, 20), rb = v(0, 4, 20);
        double[] pl = v(0.2, 6, 20.15);
        double[] ax = v(0, 0, 0);
        double yaw = 0, worst = 0, bear0 = Double.NaN, bearDrift = 0;
        double[] hd = v(1, 0, 0);
        for (int t = 0; t < 100; t++) {
            double step = Math.toRadians(30.0 / 20.0);
            double[] na = rotY(ra, ax, step), nb = rotY(rb, ax, step), nh = rotY(hd, v(0, 0, 0), step);
            double dyw = wrap(yawOf(nh[0], nh[2]) - yawOf(hd[0], hd[2]));
            double[] mv = follow(ra, rb, na, nb, true, pl, dyw);
            pl = add(pl, mv);
            yaw += dyw;
            double[] c = toPlayer(na, nb, pl);
            double[] onRope = lerp(nb, na, c[0]);
            double[] hh = hold(pl[0] - onRope[0], pl[2] - onRope[2]);
            pl = v(pl[0] + hh[0], pl[1], pl[2] + hh[1]);
            worst = Math.max(worst, toPlayer(na, nb, pl)[2]);
            double[] on2 = lerp(nb, na, toPlayer(na, nb, pl)[0]);
            double bear = wrap(yawOf(pl[0] - on2[0], pl[2] - on2[2]) - yawOf(nh[0], nh[2]));
            if (Double.isNaN(bear0)) bear0 = bear;
            bearDrift = Math.max(bearDrift, Math.abs(wrap(bear - bear0)));
            ra = na; rb = nb; hd = nh;
        }
        ok(worst <= HOLD + 1e-9, "7. 100 ticks of slew: never more than HOLD off the rope (" + worst + ")");
        ok(near(yaw, -150, 1e-6), "7. 150 deg of right-hand slew: yaw -150 (" + yaw + ")");
        ok(bearDrift < 1e-6, "7. the player keeps their bearing to the boom (review 8; drift " + bearDrift + " deg)");
        System.out.println(fails == 0 ? "HARNESS OK" : "HARNESS FAILS " + fails);
    }
}

"""


def run(math):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        d = t / "com/yourname/radaraddon/crane"
        d.mkdir(parents=True)
        (d / "CraneRopeClimbMath.java").write_text(math, encoding="utf-8")
        (d / "ClimbHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(d / "CraneRopeClimbMath.java"), str(d / "ClimbHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.ClimbHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(MATH)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile:"):
        print(line)
check("HARNESS OK" in res, "items 1-7 on the real CraneRopeClimbMath")

# 8. mutations must be caught
MUTANTS = [
    ("hoist rope keeps the fraction (not the distance from the hook)", "\t\tif (hoist) {\n\t\t\tdouble room", "\t\tif (false) {\n\t\t\tdouble room"),
    ("dYaw sign flipped", "rotYaw(pos[0] - q0[0], pos[2] - q0[2], dYaw)", "rotYaw(pos[0] - q0[0], pos[2] - q0[2], -dYaw)"),
    ("offset not turned", "rotYaw(pos[0] - q0[0], pos[2] - q0[2], dYaw)", "rotYaw(pos[0] - q0[0], pos[2] - q0[2], 0.0)"),
    ("back-off threshold back to GRAB (review 2)", "LET_GO_BACK = HOLD + 0.05;", "LET_GO_BACK = GRAB;"),
    ("SLACK back to 0.15 (review 4)", "SLACK = 0.3;", "SLACK = 0.15;"),
    ("ropeY = the closest point's (review 3)", "return b[1] + d[1] * t;", "return b[1] + d[1] * closest(a, b, new double[] {feet[0], feet[1] + AXIS_LO, feet[2]}, new double[] {feet[0], feet[1] + AXIS_HI, feet[2]})[0];"),
    ("air grab without the knee rule (review 7)", ": ropeY >= feetY + KNEE;", ": true;"),
    ("no TOP_GAP press", "pressed = t0 * l0 > room;", "pressed = false; room = Double.MAX_VALUE;"),
]
for name, old, new in MUTANTS:
    if MATH.count(old) != 1:
        check(False, "8. mutant site missing: " + name)
        continue
    out = run(MATH.replace(old, new))
    check(out is not None and "HARNESS" in out and "HARNESS OK" not in out, "8. mutant caught: " + name)

# 9. source checks
def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


climb = rd("crane/CraneRopeClimb.java")
client = rd("client/CraneRopeClimbClient.java")
grip = rd("crane/CraneRopeGrip.java")
seg = rd("crane/CraneRopeSeg.java")
cc = rd("contraption/ContraptionClimb.java")
be = rd("crane/rig/CraneBaseBlockEntity.java")
lift = rd("crane/CraneLiftOps.java")
cl = cc.split("public static boolean climbing(LivingEntity e) {", 1)[1].split("\n    }\n", 1)[0]
check(0 <= cl.find("CraneRopeClimb.climbing(p)") < cl.find("LAST_ID[side] == e.getId()") and cl.find("p.isPassenger()") < cl.find("CraneRopeClimb.climbing(p)"),
      "9. ContraptionClimb asks the ropes after its exclusions, before its cache")
tk = be.split("\tpublic void tick() {", 1)[1].split("\n\t}\n", 1)[0]
g = tk.find("!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {")
check(0 <= g < tk.find("CraneRopeClimb.track(this);") < tk.find("CraneRigKinematics.solve("), "9. base tick: track(this) after the live / assembled guard")
check(tk.rfind("e.setPose(") < tk.find("CraneRopeClimb.posed(this);") < tk.find("if (!client && level instanceof ServerLevel sl) {"),
      "9. base tick: posed(this) right after the parts were posed (review 1)")
check(be.count("sendData();") == 4, "9. RIG-2 sync: sendData(); still 4 times")
for name, src in (("CraneRopeClimb", climb), ("CraneRopeClimbClient", client), ("CraneRopeGrip", grip), ("CraneRopeSeg", seg),
                  ("CraneRopeClimbMath", MATH)):
    decl = re.findall(r"^\s*(?:public |private |protected |static |final |abstract )*(?:class|record|enum|interface) \w+", src, re.M)
    check(len(decl) == 1 and ("class " + name) in decl[0] and "new Runnable" not in src, "9. " + name + ": one top-level class")
check("value = Dist.CLIENT" in client and "net.minecraft.client" not in climb + grip + seg + MATH, "9. client handler client-only; common classes carry no client classes")
check("DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.CraneRopeClimbClient.posed(base))" in climb,
      "9. the client follow is reached through DistExecutor only")
check("import net.minecraft" not in MATH and "import " not in MATH, "9. CraneRopeClimbMath is pure")
check('"f_9737_"' in climb and "aboveGroundMissing = true;" in climb and "LOGGER.warn(" in climb and "catch (RuntimeException | IllegalAccessException ex)" in climb,
      "9. fly-kick counter reset as BoardingLadderEntity (f_9737_, warn once)")
check("isInWater()" in climb and "isSwimming()" in climb and "isFallFlying()" in climb, "9. not in water / swimming / gliding (review 9)")
check("CraneRopeClimbMath.SERVER_DROP" in climb and "LAST_Y.put(sp, sp.getY());" in climb, "9. server: falling fast past a rope still hurts (review 6)")
check("SERVER_SEGS_TICK" in climb, "9. server segments once per level and tick (review 5)")
check("TRACKED[0].clear();" in climb and "TRACKED[1].clear();" in climb and "CraneRopeClimb.clearClient();" in client and "LevelEvent.Unload" in climb,
      "9. static state cleared: server stop, client logout / level unload (review 11)")
m1 = re.search(r"SLACK = ([0-9.]+);", MATH)
m2 = re.search(r"public static final double SLACK = ([0-9.]+);", lift)
check(m1 and m2 and float(m1.group(1)) == float(m2.group(1)), "9. taut slack is CraneLiftOps.SLACK (review 4)")
new = climb + client + grip + seg + MATH
check(not re.search(r"\.put(?:Int|Long|Double|Float|String|UUID|Boolean)?\(\"", new) and "SimpleChannel" not in new
      and "PacketDistributor" not in new and "registerMessage" not in new, "9. no new NBT keys, no packets")
# semantic, not against a fixed commit (an integration line adds its own mixins): no mixin entry or mixin class is about
# the crane ropes; the climb goes through the two existing contraption-ladder mixins only
mx = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
entries = [e for k in ("mixins", "client", "server") for e in mx.get(k, [])]
mixin_src = "".join(p.read_text(encoding="utf-8") for p in (J / "mixin").rglob("*.java"))
check(not any("Rope" in e for e in entries) and "CraneRope" not in mixin_src
      and "MixinLivingEntityContraptionClimb" in mx["mixins"] and "client.MixinLocalPlayerContraptionLadder" in mx["client"],
      "9. no new mixin: the ropes climb through the existing contraption-ladder mixins")
check('"Holders"' not in climb and 'getList("Legs", Tag.TAG_COMPOUND)' in climb, "9. client slings from Legs only (rope ends held by players are not slings)")
check("MoverType.SHULKER" in client and "MoverType.SELF" not in client, "9. follow / hold moves collide with the world, never as SELF (no forced climb)")
print(f"test_crane_rope_climb: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
