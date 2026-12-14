#!/usr/bin/env python3
"""PC-4 retro-rocket parachute for VS tanks (user 11-12 "那就再做一个火箭反推的降落伞吧 主要应用在vs坦克实体 降落").

The real RetroMath through javac, flown the way RetroCanopyEntity flies it (one force per tick, the physics in six
substeps under it):
  drops of 8 t to 250 t from 200 m: deploys on the fast fall, the opening never past MAX_PULL_G net, the steady sink
  (8 m/s up to 60 t, faster as sqrt of the mass over it), the rockets light only metres up, burn under BURN_TICKS at no more
  than 3 g, touch down under 1 m/s, never climb; two packs share a heavy tank; a late redstone pull still lands it
  survivably; a short drop or a slow descent never deploys;
  righting: a tilted, spinning hull comes upright, damped, on its own inertia or a heavier one (never unstable at 20 Hz);
Mutants must be caught. Source checks: VS only through VsPhysics (forces, torque, probes), the live-level check first,
top-level classes, the transient entity respawned by the pack, the client drawing on its own render of the ship,
registry / assets / lang / recipe / loot.
Run: python tools/ai/test_retro_chute.py
"""
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
SRC = {"parachute/RetroMath.java": (J / "parachute/RetroMath.java").read_text(encoding="utf-8")}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.parachute;

public final class RetroHarness {
	static int fails;
	static void ok(boolean c, String m) { if (!c) { fails++; if (fails < 25) System.out.println("FAIL " + m); } }
	static final double G = RetroMath.G, DT = 0.05;
	static final int SUB = 6;

	/** One drop, as RetroCanopyEntity flies it. Out: deployTick, sinkBeforeFire, fireHeight, burnTicks, touchV, maxOpenDecel, maxBurnDecel, maxVy, cutTick. */
	static double[] drop(double mass, int packs, double y0, double v0, int forceDeployAt) {
		double y = y0, vy = v0, share = mass / packs;
		int fast = 0, age = -1, burn = 0, firedAt = -1, cutAt = -1, touch = 0;
		boolean down = false;
		double cutH = -1, deployT = -1;
		boolean firing = false, braked = false;
		double sinkBefore = 0, fireH = -1, maxOpen = 0, maxBurn = 0, maxVy = -1e9, touchV = 99;
		for (int t = 0; t < 4000; t++) {
			double h = y;
			if (age < 0) {
				fast = vy < RetroMath.FALL_TRIGGER ? fast + 1 : 0;
				if (t == forceDeployAt || RetroMath.shouldDeploy(fast, h)) { age = 0; deployT = t; }
			} else {
				age++;
			}
			double fy = -mass * G;
			if (age >= 0 && cutAt < 0) {
				double[] d = RetroMath.drag(new double[] {0, vy, 0}, share, RetroMath.open(age));
				double thrust = 0;
				thrust = !braked && age > RetroMath.BAG_TICKS ? RetroMath.rocket(share, vy, h, d[1]) : 0;
				if (thrust > 0) {
					if (firedAt < 0) { firedAt = t; fireH = h; sinkBefore = -vy; }
					firing = true;
					if (++burn > RetroMath.BURN_TICKS) { braked = true; firing = false; }
				} else if (firing) {
					firing = false;
					braked = vy >= -RetroMath.STOP_SPEED;
				}
				fy += packs * (d[1] + thrust);
				double a = fy / mass;
				maxOpen = Math.max(maxOpen, packs * d[1] / mass - G);           // what the canopies alone give, net
				if (firing || thrust > 0) maxBurn = Math.max(maxBurn, a);
				touch = RetroMath.touched(h, vy) ? touch + 1 : 0;
				if (touch >= RetroMath.TOUCH_TICKS && age > RetroMath.DEPLOY_TICKS) { cutAt = t; cutH = h; }
			}
			if (age > 0) maxVy = Math.max(maxVy, vy);
			if (down) {
				if (cutAt >= 0 || t > 400 + (age < 0 ? 0 : age)) break;
				continue;                                                   // resting on the ground (the hull's contact)
			}
			for (int s = 0; s < SUB && !down; s++) {
				vy += fy / mass * DT / SUB;
				y += vy * DT / SUB;
				if (y <= 0) { touchV = -vy; y = 0; vy = 0; down = true; }
			}
		}
		return new double[] {deployT, sinkBefore, fireH, burn, touchV, maxOpen, maxBurn, maxVy, cutAt, cutH};
	}

	/** Free fall from rest: the speed after n ticks. */
	static double freeFall(int n) { return -G * DT * n; }

	/** Righting about one level axis: tilt (rad) after secs, the most it swung past upright, the largest tilt seen. */
	static double[] right(double tilt, double spin, double iEst, double iReal, double secs) {
		double th = tilt, w = spin, over = 0, max = Math.abs(tilt);
		for (int t = 0; t < secs / DT; t++) {
			double[] up = {0, Math.cos(th), Math.sin(th)};
			double tau = RetroMath.upright(up, new double[] {w, 0, 0}, iEst)[0];
			for (int s = 0; s < SUB; s++) { w += tau / iReal * DT / SUB; th += w * DT / SUB; }
			if (Math.signum(th) != Math.signum(tilt)) over = Math.max(over, Math.abs(th));
			max = Math.max(max, Math.abs(th));
		}
		return new double[] {Math.abs(th), over, max};
	}

	public static void main(String[] a) {
		// R1: drops of every size from 200 m
		for (double m : new double[] {8000, 30000, 60000, 120000, 250000}) {
			double[] r = drop(m, 1, 200, 0, -1);
			String n = " m=" + (int) m;
			ok(r[0] > 0 && r[0] < 40, "R1 deploys on the fast fall" + n + " at " + r[0]);
			ok(Math.abs(r[1] - RetroMath.sink(m)) < 0.03 * RetroMath.sink(m), "R1 steady sink before the burn" + n + ": " + r[1] + " vs " + RetroMath.sink(m));
			ok(r[5] <= RetroMath.MAX_PULL_G * G + 1e-6, "R1 the opening never past MAX_PULL_G net" + n + ": " + r[5]);
			double v = RetroMath.sink(m), want = Math.max(RetroMath.MIN_FIRE_HEIGHT, v * v / (2 * RetroMath.A_FIRE));
			ok(r[2] >= RetroMath.MIN_FIRE_HEIGHT && r[2] > 0.99 * want && r[2] < want + RetroMath.FIRE_MARGIN + 1.0,
					"R1 the braking starts at least 80 m up, as its own sink asks (" + want + " m)" + n + ": " + r[2]);
			ok(r[3] >= 0.8 * 2 * want / v * 20 && r[3] <= RetroMath.BURN_TICKS, "R1 one even burn all the way down (2 h / sink)" + n + ": " + r[3]);
			ok(r[6] <= 0.6 * G, "R1 a gentle burn (under 0.6 g)" + n + ": " + r[6]);
			ok(r[4] < 1.0 && r[4] > 0.2, "R1 the rockets bring it onto the ground at walking pace" + n + ": " + r[4]);
			ok(r[7] <= 0.05, "R1 never climbs" + n + ": " + r[7]);
			ok(r[8] > 0 && r[9] == 0.0, "R1 the canopies cut away once it rests on the ground, not before" + n + ": " + r[9]);
		}
		ok(RetroMath.sink(8000) == RetroMath.DESIGN_SINK && RetroMath.sink(60000) == RetroMath.DESIGN_SINK, "R1 the design sink up to the design mass");
		ok(Math.abs(RetroMath.sink(240000) - 16.0) < 1e-9 && RetroMath.sink(250000) > RetroMath.sink(120000), "R1 heavier sinks faster, as sqrt of the mass over");
		// R2: two packs share a 120 t tank: it sinks as 60 t under one
		double[] two = drop(120000, 2, 200, 0, -1);
		ok(Math.abs(two[1] - RetroMath.DESIGN_SINK) < 0.03 * RetroMath.DESIGN_SINK && two[4] < 1.0 && two[7] <= 0.05,
				"R2 two packs: the design sink, braked once, no climb: " + two[1] + " / " + two[4]);
		// R3: a late redstone pull, 40 m up at 25 m/s: still down survivably, no climb
		double[] late = drop(60000, 1, 40, -25, 0);
		ok(late[4] < 2.0 && late[7] <= 0.05, "R3 late pull lands under 2 m/s: " + late[4]);
		double[] hard = drop(60000, 1, 150, -45, 0);
		ok(hard[5] <= RetroMath.MAX_PULL_G * G + 1e-6 && hard[5] > 3.0 * G && hard[4] < 1.0,
				"R3 a 45 m/s opening is held at MAX_PULL_G net, then lands as usual: " + hard[5] + " / " + hard[4]);
		// R4 / R5: never on a short drop or a slow descent
		ok(drop(60000, 1, 15, 0, -1)[0] < 0, "R4 a 15 m drop never deploys");
		double[] pass = drop(60000, 1, 200, 0, -1);
		ok(pass[8] > 0 && RetroMath.TOUCH_TICKS >= 3, "R9 passing near the ground is not down: it rests TOUCH_TICKS first");
		ok(drop(60000, 1, 200, -5, -1)[0] > 0 && drop(60000, 1, 200, 0, -1)[0] >= RetroMath.FALL_TICKS && !RetroMath.shouldDeploy(RetroMath.FALL_TICKS, RetroMath.MIN_HEIGHT - 0.1)
				&& !RetroMath.shouldDeploy(RetroMath.FALL_TICKS - 1, 100), "R4 needs both the fast fall for FALL_TICKS and the height");
		double hold = -5;
		int fastTicks = 0;
		for (int t = 0; t < 100; t++) fastTicks = hold < RetroMath.FALL_TRIGGER ? fastTicks + 1 : 0;
		ok(fastTicks == 0, "R5 a slow descent (5 m/s) is no fall");
		// R6: the thrust law
		ok(RetroMath.thrust(60000, -0.2, 1.0, 0) == 0 && RetroMath.thrust(60000, 1.0, 1.0, 0) == 0, "R6 no thrust once it stopped sinking (never lifts)");
		ok(RetroMath.thrust(60000, -8, 1.8, 600000) > 0 && RetroMath.thrust(60000, -30, 0.05, 0) == 60000 * (G + RetroMath.A_MAX), "R6 thrust on, capped at A_MAX");
		ok(RetroMath.thrust(60000, -8, 100, 2e6) == 0, "R6 never negative");
		ok(Math.abs(RetroMath.thrust(60000, -8, 2.0, 600000) - (60000 * (G + (64 - 0.25) / 4.0) - 600000)) < 1e-6,
				"R6 asks the braking that lands it at LAND_SPEED, on top of the weight the canopies leave");
		ok(RetroMath.thrust(60000, -0.4, 0.5, 0) < 60000 * G, "R6 slower than LAND_SPEED near the ground: less than the weight (settles, never hovers)");
		ok(!RetroMath.shouldFire(-8, 81) && RetroMath.shouldFire(-8, 80.3) && !RetroMath.shouldFire(-0.1, 0.2), "R6 lights 80 m up at a slow sink, still sinking");
		ok(RetroMath.fireLead(-8) == 10.0 && RetroMath.fireLead(-16) == 5.0 && RetroMath.fireLead(-40) == 5.0,
				"R6 the lead from its own sink: the time to fall 80 m, or half the A_FIRE burn when that is longer");
		ok(RetroMath.shouldFire(-40, 200) && !RetroMath.shouldFire(-40, 201) && RetroMath.shouldFire(-16, 80) && !RetroMath.shouldFire(-16, 81),
				"R6 lights when the time left at its sink comes down to the lead");
		ok(RetroMath.rocket(60000, -8, 81, 600000) == 0 && RetroMath.rocket(60000, -8, 80, 600000) > 0 && RetroMath.rocket(60000, -8, 80, 3e6) == 0,
				"R6 the rockets push only within the lead, idle when the canopies brake enough");
		// R7: righting on the box inertia, a heavier hull, never unstable
		for (double k : new double[] {1, 2}) {
			double[] r = right(Math.toRadians(30), 0.5, 1e6, 1e6 * k, 10);
			ok(r[0] < Math.toRadians(2), "R7 comes upright, I x" + k + ": " + Math.toDegrees(r[0]));
			ok(r[1] < Math.toRadians(6), "R7 hardly swings past, I x" + k + ": " + Math.toDegrees(r[1]));
			ok(r[2] < Math.toRadians(40), "R7 never tips further, I x" + k + ": " + Math.toDegrees(r[2]));
		}
		double[] heavy = right(Math.toRadians(30), 0.5, 1e6, 5e6, 20);   // a hull five times the box estimate: slower, still settles
		ok(heavy[0] < Math.toRadians(2) && heavy[2] < Math.toRadians(60), "R7 a far heavier hull still settles: " + Math.toDegrees(heavy[0]) + " / " + Math.toDegrees(heavy[2]));
		double[] fast = right(Math.toRadians(30), 0, 1e6, 1e6, 1.5);
		ok(fast[0] < Math.toRadians(15), "R7 more than half way in 1.5 s: " + Math.toDegrees(fast[0]));
		double[] yaw = RetroMath.upright(new double[] {0, 1, 0}, new double[] {0, 1.0, 0}, 1e6);
		ok(yaw[1] < 0 && yaw[0] == 0 && yaw[2] == 0, "R7 upright: only damps a twist");
		ok(Math.abs(RetroMath.inertia(12000, 3, 2, 8) - 12000 * (4 + 9) / 12.0) < 1e-6 && RetroMath.inertia(1000, 0.2, 0.2, 0.2) == 1000 * 2 / 12.0,
				"R7 inertia: a solid box about its shorter level side, at least a block");
		// R8: the opening and the drag
		ok(RetroMath.open(RetroMath.BAG_TICKS) == 0 && RetroMath.open(RetroMath.DEPLOY_TICKS) == 1
				&& Math.abs(RetroMath.open((RetroMath.BAG_TICKS + RetroMath.DEPLOY_TICKS) / 2.0) - 0.75) < 1e-9, "R8 opens after the lines stretch, quick then easing");
		double[] d0 = RetroMath.drag(new double[] {0, -20, 0}, 60000, 0), d1 = RetroMath.drag(new double[] {3, -8, 0}, 60000, 1);
		double[] dh = RetroMath.drag(new double[] {3, -8, 0}, 60000, 0.5);
		ok(Math.abs(dh[1] - 0.5 * d1[1]) < 1e-6 && Math.abs(dh[0] - 0.5 * d1[0]) < 1e-6, "R8 half open, half the drag");
		ok(d0[1] == 0 && d1[1] > 0 && d1[0] < 0 && Math.abs(Math.hypot(d1[0], d1[1]) - 60000 * G * (73.0 / 64.0)) < 1e-6, "R8 drag against the whole velocity, the weight at the steady sink");
		// R9: down
		ok(RetroMath.touched(0.1, -0.1) && !RetroMath.touched(0.1, -0.5) && !RetroMath.touched(0.3, -0.05), "R9 down: resting on the ground, not settling onto it");
		System.out.println("HARNESS fails=" + fails);
		System.out.println("SAMPLE " + java.util.Arrays.toString(drop(60000, 1, 200, 0, -1)) + " " + java.util.Arrays.toString(drop(250000, 1, 200, 0, -1)));
	}
}
"""

MUTATIONS = [
    ("sink linear in the mass", ("parachute/RetroMath.java", "DESIGN_SINK * Math.sqrt(Math.max(1.0, mass / DESIGN_MASS))", "DESIGN_SINK * Math.max(1.0, mass / DESIGN_MASS)")),
    ("opening pull uncapped", ("parachute/RetroMath.java", "mass * G * (1.0 + MAX_PULL_G))", "mass * G * (1.0 + 40.0))")),
    ("drag not opened gradually", ("parachute/RetroMath.java", "(speed / vt) * (speed / vt) * open,", "(speed / vt) * (speed / vt),")),
    ("rockets light early", ("parachute/RetroMath.java", "A_FIRE = 4.0", "A_FIRE = 1.0")),
    ("rockets light late", ("parachute/RetroMath.java", "A_FIRE = 4.0", "A_FIRE = 22.0")),
    ("lead from a fixed sink", ("parachute/RetroMath.java", "return Math.max(v / (2.0 * A_FIRE), MIN_FIRE_HEIGHT / Math.max(v, STOP_SPEED));", "return Math.max(8.0 / (2.0 * A_FIRE), MIN_FIRE_HEIGHT / 8.0);")),
    ("braking starts low", ("parachute/RetroMath.java", "MIN_FIRE_HEIGHT = 80.0;", "MIN_FIRE_HEIGHT = 20.0;")),
    ("rockets never idle", ("parachute/RetroMath.java", "return shouldFire(vy, height) ? thrust(mass, vy, height, dragUp) : 0.0;", "return thrust(mass, vy, height, dragUp);")),
    ("braking doubled", ("parachute/RetroMath.java", "/ (2.0 * Math.max(height, 0.05));", "/ (1.0 * Math.max(height, 0.05));")),
    ("canopy drag left out of the thrust", ("parachute/RetroMath.java", "mass * (G + need) - dragUp", "mass * (G + need)")),
    ("thrust on while rising", ("parachute/RetroMath.java", "if (vy >= -STOP_SPEED) {\n\t\t\treturn 0.0;", "if (vy >= STOP_SPEED) {\n\t\t\treturn 0.0;")),
    ("thrust uncapped", ("parachute/RetroMath.java", "0.0, mass * (G + A_MAX));", "0.0, mass * (G + 400.0));")),
    ("touched while fast", ("parachute/RetroMath.java", "height <= TOUCH && vy > -TOUCH_SPEED", "height <= TOUCH")),
    ("deploys with no height", ("parachute/RetroMath.java", "fastTicks >= FALL_TICKS && height >= MIN_HEIGHT", "fastTicks >= FALL_TICKS")),
    ("righting the wrong way", ("parachute/RetroMath.java", "double cx = -up[2], cz = up[0]", "double cx = up[2], cz = -up[0]")),
    ("righting underdamped", ("parachute/RetroMath.java", "UPRIGHT_KD = 2.8", "UPRIGHT_KD = 0.3")),
    ("righting too weak", ("parachute/RetroMath.java", "UPRIGHT_KP = 2.0", "UPRIGHT_KP = 0.2")),
    ("inertia on the longer side", ("parachute/RetroMath.java", "Math.min(sx, sz)", "Math.max(sx, sz)")),
    ("opening linear", ("parachute/RetroMath.java", "return 1.0 - (1.0 - p) * (1.0 - p);", "return p;")),
    ("cut on the first touch", ("parachute/RetroMath.java", "TOUCH_TICKS = 5;", "TOUCH_TICKS = 1;")),
    ("lands at a stop, high", ("parachute/RetroMath.java", "LAND_SPEED = 0.5;", "LAND_SPEED = 0.0;")),
]


def run(srcs, main="RetroHarness"):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in dict(srcs, **{"parachute/RetroHarness.java": HARNESS}).items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1500:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.parachute." + main],
                              capture_output=True, text=True, timeout=300).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile") or line.startswith("SAMPLE"):
        print("  harness", line[:400])
check("HARNESS fails=0" in res, "drops, the burn and the righting on the real RetroMath")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    out = run(dict(SRC, **{rel: SRC[rel].replace(old, new, 1)})) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))


SAMPLE = r"""
package com.yourname.radaraddon.parachute;

public final class RetroSample {
	static StringBuilder out = new StringBuilder();
	static void put(String k, double... v) { out.append(k); for (double x : v) out.append(' ').append(x); out.append('\n'); }
	static void put(String k, boolean b) { put(k, b ? 1.0 : 0.0); }
	public static void main(String[] a) {
		for (double m : new double[] {500, 8000, 60000, 61000, 250000}) put("sink", RetroMath.sink(m));
		for (double t = -1; t <= 34; t += 0.75) put("open", RetroMath.open(t));
		for (double[] v : new double[][] {{0, -20, 0}, {3, -8, 1}, {9, -12, 0}, {0, -45, 0}, {0, 0, 0}})
			for (double o : new double[] {0, 0.3, 1}) for (double m : new double[] {8000, 60000, 250000}) put("drag", RetroMath.drag(v, m, o));
		for (int f = 3; f <= 6; f++) for (double h : new double[] {5, 19.9, 20, 64}) put("dep", RetroMath.shouldDeploy(f, h));
		for (double vy : new double[] {-40, -16.3, -8, -2, -0.31, -0.2, 1}) for (double h : new double[] {0.03, 0.4, 1.8, 1.84, 6, 8.2, 8.5, 30, 79.9, 80.3, 80.6, 120, 200}) {
			put("fire", RetroMath.shouldFire(vy, h)); put("touch", RetroMath.touched(h, vy)); put("lead", RetroMath.fireLead(vy));
			for (double d : new double[] {0, 6e5, 3e6}) { put("thrust", RetroMath.thrust(60000, vy, h, d)); put("rocket", RetroMath.rocket(60000, vy, h, d)); } }
		for (double[] b : new double[][] {{8, 3, 5}, {3, 2, 8}, {0.2, 0.2, 0.2}, {20, 9, 12}}) put("inertia", RetroMath.inertia(60000, b[0], b[1], b[2]));
		for (double th = -2.5; th <= 2.5; th += 0.37) for (double w : new double[] {-0.4, 0, 0.9}) {
			put("up", RetroMath.upright(new double[] {-Math.sin(th) * 0.6, Math.cos(th), Math.sin(th) * 0.8}, new double[] {w, -w * 0.5, w * 0.2}, 2.5e5)); }
		put("up0", RetroMath.upright(new double[] {0, 1, 0}, new double[] {0.1, 0.2, 0.3}, 0.5));
		System.out.print(out);
	}
}
"""

SAMPLE_JS = r"""
const out = [];
const fmt = x => { if (Number.isInteger(x)) return x.toFixed(1); return String(x); };
const put = (k, ...v) => out.push(k + v.map(x => ' ' + fmt(typeof x === 'boolean' ? (x ? 1 : 0) : x)).join(''));
const putA = (k, a) => put(k, ...a);
for (const m of [500, 8000, 60000, 61000, 250000]) put('sink', RM.sink(m));
for (let t = -1; t <= 34; t += 0.75) put('open', RM.open(t));
for (const v of [[0, -20, 0], [3, -8, 1], [9, -12, 0], [0, -45, 0], [0, 0, 0]])
  for (const o of [0, 0.3, 1]) for (const m of [8000, 60000, 250000]) putA('drag', RM.drag(v, m, o));
for (let f = 3; f <= 6; f++) for (const h of [5, 19.9, 20, 64]) put('dep', RM.shouldDeploy(f, h));
for (const vy of [-40, -16.3, -8, -2, -0.31, -0.2, 1]) for (const h of [0.03, 0.4, 1.8, 1.84, 6, 8.2, 8.5, 30, 79.9, 80.3, 80.6, 120, 200]) {
  put('fire', RM.shouldFire(vy, h)); put('touch', RM.touched(h, vy)); put('lead', RM.fireLead(vy));
  for (const d of [0, 6e5, 3e6]) { put('thrust', RM.thrust(60000, vy, h, d)); put('rocket', RM.rocket(60000, vy, h, d)); } }
for (const b of [[8, 3, 5], [3, 2, 8], [0.2, 0.2, 0.2], [20, 9, 12]]) put('inertia', RM.inertia(60000, b[0], b[1], b[2]));
for (let th = -2.5; th <= 2.5; th += 0.37) for (const w of [-0.4, 0, 0.9])
  putA('up', RM.upright([-Math.sin(th) * 0.6, Math.cos(th), Math.sin(th) * 0.8], [w, -w * 0.5, w * 0.2], 2.5e5));
putA('up0', RM.upright([0, 1, 0], [0.1, 0.2, 0.3], 0.5));
process.stdout.write(out.join('\n') + '\n');
"""


def run_sample(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in dict(srcs, **{"parachute/RetroSample.java": SAMPLE}).items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.parachute.RetroSample"], capture_output=True, text=True).stdout


def run_js(shape_js):
    node = shutil.which("node")
    if not node:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        f = Path(tmp) / "sample.js"
        f.write_text(shape_js + SAMPLE_JS, encoding="utf-8")
        return subprocess.run([node, str(f)], capture_output=True, text=True, timeout=120).stdout


def compare(java_out, js_out):
    a, b = java_out.strip().splitlines(), js_out.strip().splitlines()
    if len(a) != len(b) or not a:
        return f"lines {len(a)} vs {len(b)}"
    for n, (la, lb) in enumerate(zip(a, b)):
        ta, tb = la.split(), lb.split()
        if ta[0] != tb[0] or len(ta) != len(tb):
            return f"line {n}: {la!r} vs {lb!r}"
        for x, y in zip(ta[1:], tb[1:]):
            if abs(float(x) - float(y)) > 1e-9 * max(1.0, abs(float(x))):
                return f"line {n} ({ta[0]}): {la!r} vs {lb!r}"
    return None


sys.path.insert(0, str(ROOT / "tools/ai"))
from build_parachute_demo import PAGE, SHAPE_JS  # noqa: E402
js = run_js(SHAPE_JS)
if js is None:
    print("SKIP: no node (demo port not compared)")
else:
    java_s = run_sample(SRC)
    diff = compare(java_s, js)
    check(diff is None, f"D1 the demo's JS RetroMath flies as the Java: {diff}")
    drifted = run_js(SHAPE_JS.replace("A_FIRE = 4.0,", "A_FIRE = 4.1,", 1))
    check(compare(java_s, drifted or "") is not None, "D1 the comparison catches a drifted port (firing height)")
    drifted2 = run_js(SHAPE_JS.replace("UPRIGHT_KD = 2.8;", "UPRIGHT_KD = 2.81;", 1))
    check(compare(java_s, drifted2 or "") is not None, "D1 the comparison catches a drifted port (righting)")
check('data-mode="tank"' in PAGE and "function tankTick()" in PAGE and "RM.rocket(m, T.v[1], h, d[1])" in PAGE
      and "T.burn > 0 && T.v[1] >= -RM.STOP_SPEED ? 'braked' : 'open'" in PAGE
      and "RM.upright(" in PAGE and "T.touch >= RM.TOUCH_TICKS" in PAGE, "D2 the demo's tank mode flies by RM as RetroCanopyEntity does")
DEMO = (ROOT / "tools/ai/build_parachute_demo.py").read_text(encoding="utf-8")
check('[uri(f"rocketmissiletrail_3_{i}") for i in range(1, 9)]' in DEMO and '[uri(f"newsmoke_2_{i}") for i in range(4, 28)]' in DEMO
      and "fxSpawn('flame'" in PAGE and "fxSpawn('smoke'" in PAGE and "fxSpawn('dust'" in PAGE and "if (T.flash) {" in PAGE
      and "smoke: t => Math.min(1, Math.max(0.15, 0.1 + 1.2 * t))" in PAGE and "flameSpeed: t => 0.6 + 0.6 * Math.min(1, Math.max(0, t))" in PAGE
      and "keep = p.kind === 'smoke' ? 0.96 : 0.9" in PAGE, "D2 r5 the demo's exhaust as RetroExhaust / RetroPlumeParticle, on the same bread frames")


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


def body(text, head):
    i = text.index(head)
    return text[i:text.index("\n\t}\n", i)]


check("import " not in SRC["parachute/RetroMath.java"], "RetroMath is pure")
CE, CB, CBE = rd("parachute/RetroCanopyEntity.java"), rd("parachute/RetroChuteBlock.java"), rd("parachute/RetroChuteBlockEntity.java")
CR, REG, CS = rd("client/RetroCanopyRenderer.java"), rd("parachute/ParachuteRegistry.java"), rd("client/ParachuteClientSetup.java")
EX, PP = rd("parachute/RetroExhaust.java"), rd("client/RetroPlumeParticle.java")
for name, src in (("RetroCanopyEntity", CE), ("RetroChuteBlock", CB), ("RetroChuteBlockEntity", CBE), ("RetroCanopyRenderer", CR), ("RetroExhaust", EX),
                  ("RetroPlumeParticle", PP)):
    check(src.count(" class ") == 1 and "record " not in src and "enum " not in src, f"S1 {name}: one top-level class, nothing nested")
    check("VS2ReflectionHelper" not in src and "VSCompat" not in src and "org.valkyrienskies" not in src, f"S1 {name}: VS only through VsPhysics")
    check("catch (" not in src, f"S1 {name}: no swallowed exceptions")
pl = body(CE, "private void pull(Object ship) {")
check(pl.index("VsPhysics.wake(ship);") < pl.index("VsPhysics.applyForce(") and "VsPhysics.applyForce(ship, applier, new Vec3(drag[0], drag[1] + thrust, drag[2]));" in pl and "VsPhysics.applyTorque(ship, applier," in pl
      and "VsPhysics.inertiaMass(ship) / packs" in pl and "VsPhysics.linearVelocity(ship)" in pl and "VsPhysics.angularVelocity(ship)" in pl,
      "S2 the canopies and rockets push the ship through VsPhysics (real mass, shared between packs)")
check("RetroMath.drag(" in pl and "RetroMath.open(age)" in pl and "st != BRAKED && age > RetroMath.BAG_TICKS ? RetroMath.rocket(mass, v.y, height, drag[1]) : 0.0" in pl
      and "RetroMath.upright(" in pl and "RetroMath.inertia(mass," in pl and "++burn > RetroMath.BURN_TICKS" in pl
      and "burn > 0 && v.y >= -RetroMath.STOP_SPEED ? BRAKED : OPEN" in pl, "S2 flown by RetroMath as the tests fly it (lead from its own sink, idle, fuel)")
check("touchTicks = RetroMath.touched(height, v.y) ? touchTicks + 1 : 0;" in pl and "touchTicks >= RetroMath.TOUCH_TICKS && age > RetroMath.DEPLOY_TICKS" in pl
      and "height < BRAKED_LOW" in pl,
      "S2 cut away only when down (never in the air)")
check("c -> c.shipId == shipId && c.state() != CUT" in pl, "S2 packs on one ship share it")
ab = body(CE, "public static double airBelow(Level level, Object ship) {")
check("WorldShipRayClip.clip(level, from, to, VsPhysics.shipId(ship))" in ab and "to = from.subtract(0.0, PROBE_RANGE, 0.0)" in ab and "VsPhysics.worldBounds(ship)" in ab,
      "S3 the probes: a ray under the hull to the ground or another ship, its own ship skipped")
check("WorldShipRayClip.clipFluid(level, from, to)" in ab and "h = Math.min(h, from.y - water.getLocation().y + 0.05);" in ab,
      "S3 over water the probes see the surface, not the bed")
tk = body(CE, "public void tick() {")
check(tk.index("!VsPhysics.isLiveLevel(level())") < tk.index("VsPhysics.shipAt("), "S4 live level checked before any ship lookup")
check("instanceof RetroChuteBlockEntity" in tk and "cut(getY());" in tk, "S4 the pack or its ship gone: the canopies let go")
check("public boolean shouldBeSaved() {\n\t\treturn false;" in CE and "buf.writeLong(shipId);" in CE and "buf.writeBlockPos(attach);" in CE
      and "buf.writeVarInt(age);" in CE and "age = buf.readVarInt();" in CE and "implements IEntityAdditionalSpawnData" in CE,
      "S5 transient; the ship, the pack and the age ride in the spawn data")
st = body(CBE, "private void serverTick(ServerLevel level, BlockState state) {")
check("RetroMath.shouldDeploy(fastTicks, RetroCanopyEntity.airBelow(level, ship))" in st and "v.y < RetroMath.FALL_TRIGGER" in st
      and "pulse && ship != null" in st, "S6 the pack deploys on the fast fall with air below, or a redstone pulse, only on a ship")
check("RetroCanopyEntity.deploy(level, ship, worldPosition, color, RetroMath.DEPLOY_TICKS)" in st and "level.getEntity(canopy)" in st
      and "spent();" in st, "S6 a canopy lost to a reload is put back open while airborne, else the pack is spent")
check(body(CBE, "public static void tick(").count("VsPhysics.isLiveLevel(sl)") == 1, "S6 the block entity checks the live level first")
check('tag.putBoolean("Deployed", deployed);' in CBE and 'tag.putUUID("Canopy", canopy);' in CBE and 'tag.putInt("Color", color);' in CBE,
      "S6 its own new NBT keys")
us = body(CB, "public InteractionResult use(")
check("held.is(ParachuteRegistry.HEAVY_CARGO_CHUTE.get())" in us and "!player.getAbilities().instabuild" in us and "held.shrink(1);" in us
      and "state.setValue(PACKED, true)" in us and "displayClientMessage(" in us, "S7 spent: a heavy cargo chute packs it again; else its state")
check("be.pulse();" in body(CB, "public void neighborChanged(") and "powered && state.getValue(PACKED)" in CB, "S7 redstone: the rising edge")
native, draw = CR.split("static void draw(", 1)
rr = native[native.index("public void render("):]
shared = draw.split("\n\t}\n", 1)[0]
rv, packet = rd("client/RetroView.java"), rd("parachute/RetroViewPacket.java")
check("RANGE_SQ=2000*2000" in packet and "PacketDistributor.NEAR" in packet and "2000,e.level().dimension()" in packet
      and "sq <= RetroViewPacket.RANGE_SQ" in CE and "RetroViewPacket.RANGE_SQ" in rv, "S8 2 km canopy visibility")
check("world.getEntity(p.id()) instanceof RetroCanopyEntity)continue" in rv and "dt>16" in rv and "it.remove()" in rv
      and "RetroCanopyRenderer.draw(" in rv, "S8 skip tracked canopies and expire stale remote samples")
check("draw(ms,buffers,light,canopyLight,at,ship,e.liftPoints(),e.color(),e.deployTicks(pt)," in rr
      and "e.collapse(pt),e.groundY()" in rr, "S8 native renderer forwards ship anchors and ground to shared draw")
check("VsPhysics.isLiveLevel(e.level()) ? VsPhysics.shipAt(e.level(), e.attach()) : null" in rr, "S8 the renderer checks the live level first")
check("RetroCanopyEntity.attachWorld(ship, e.attach(), true)" in rr and "ms.translate(at.x-base.x,at.y-base.y,at.z-base.z);" in rr.replace(" ", ""),
      "S8 drawn on this client's render of the ship (never trailing the tank)")
check("RoundCanopyDraw.drawCluster(" in shared and "ms.scale((float) k, (float) k, (float) k);" in shared and "rocketPack(" in shared
      and "probes(" in shared and "if (!cut && ship != null && lb != null) {" in shared, "S8 the cluster a size up, the rocket pack, the probes until cut")
check("FLAME" not in CR and "LightTexture" not in CR and "ParticleTypes" not in CE and "sendParticles" not in CE,
      "S8 no flames of our own: the exhaust is the bread arsenal's particles")
check("ParachuteRegistry.RETRO_FLAME.get()" in EX and "ParachuteRegistry.RETRO_SMOKE.get()" in EX and "ParachuteRegistry.RETRO_DUST.get()" in EX
      and "MissileSmokeBudget.tryReserve(level, now, e.getId(), x, y, z, 1, SMOKE_LIFE)" in EX and "VsPhysics.isLiveLevel(level) ? VsPhysics.shipAt(level, e.attach()) : null" in EX
      and "RetroCanopyEntity.attachWorld(ship, e.attach(), true)" in EX, "S8 exhaust: flame, smoke and dust, budgeted, at the pack as this client draws the ship")
ex = body(EX, "static void tick(RetroCanopyEntity e) {")
check("for (int k = flamesPerNozzle(thr); k > 0; k--) {" in ex and "double speed = flameSpeed(thr);" in ex and "r.nextDouble() < smoke" in ex
      and "double drop = exit.y - e.groundY(), reach = reach(thr);" in ex and "Math.atan2(sz, sx)" in ex,
      "S8 r5 exhaust: a flame cone down each canted jet (more, faster with thrust), smoke as the propellant burnt, dust in a lobe a nozzle once the jets reach the ground")
check("RetroExhaust.flash(this);" in CE and "if (level().isClientSide() && state() == FIRING) {\n\t\t\t\tflash = true;" in CE, "S8 r5 the ignition burst on the rockets lighting")
check("return kind == FLAME ? 15728880 : super.getLightColor(partialTick);" in PP and "ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT" in PP
      and "kind != FLAME && yd < 0.0 && level.getBlockState(BlockPos.containing(x, y + yd - 0.3, z)).blocksMotion()" in PP
      and "setSprite(sprites.get(age, lifetime));" in PP and "keep = kind == SMOKE ? 0.96 : 0.9" in PP,
      "S8 r5 the plume particle: flame full bright; smoke and dust slow to the wind, spread along the ground, fade; frames over its life")
check("e.registerSpriteSet(ParachuteRegistry.RETRO_FLAME.get(), s -> RetroPlumeParticle.provider(s, RetroPlumeParticle.FLAME));" in CS
      and "RetroPlumeParticle.SMOKE" in CS and "RetroPlumeParticle.DUST" in CS, "S8 r5 the providers registered")
PJ = RES / "assets/radaraddon/particles"
for name, frames in (("retro_flame", [f"rocketmissiletrail_3_{i}" for i in range(1, 9)]), ("retro_smoke", [f"newsmoke_2_{i}" for i in range(4, 28)]),
                     ("retro_dust", [f"newsmoke_2_{i}" for i in range(4, 28)])):
    tex = json.loads((PJ / f"{name}.json").read_text())["textures"]
    check(tex == ["radaraddon:" + f for f in frames] and all((RES / "assets/radaraddon/textures/particle" / f"{f}.png").exists() for f in frames),
          f"S8 r5 {name}: the bread arsenal's own frames, no new texture")
check(all(f'PARTICLES.register("{n}", () -> new SimpleParticleType(true))' in REG for n in ("retro_flame", "retro_smoke", "retro_dust"))
      and "PARTICLES.register(bus);" in REG, "S9 r5 new particle ids, registered")
tk2 = body(CE, "public void tick() {")
check("if (state() == FIRING) {" in tk2 and tk2.index("if (state() == FIRING) {") < tk2.index("RetroExhaust.tick(this);") and tk2.index("if (level().isClientSide()) {") < tk2.index("RetroExhaust.tick(this);")
      < tk2.index("if (!VsPhysics.isLiveLevel(level())) {"),
      "S8 the exhaust from the entity's client tick while pushing (not the render loop)")
check("MianbaosModernwarfareModSounds.MISSILELAUNCH.get()" in pl, "S8 the arsenal's launch sound when the rockets light")
lp = body(CE, "static Vec3 liftPoint(")
check("!level.getBlockState(p.set(x, y, z)).isAir()" in lp and "for (int y = top; y >= bottom; y--) {" in lp and "in <= LIFT_INSET" in lp
      and "VsPhysics.pointToWorld(ship, lift[i], true)" in CR, "S8 slings to the hull's corner blocks (not the box's empty corners)")
check(lp.index("if (!level.hasChunk(x >> 4, z >> 4)) {") < lp.index("level.getBlockState("), "S8 PERF-4: a column not loaded is air (no read loads a chunk)")
check("getBlockState" not in CR and "tankCorners(lift, ship, at, raise, k)" in shared
      and "if (lift == null || tickCount % LIFT_REFRESH == 0) {\n\t\t\t\tlift = findLift();" in body(CE, "public void tick() {"),
      "S8 the corner blocks are looked for in the client tick now and then, never in the render loop")
check("public static final double SCALE = 1.6, LIFT = 10.0, RAISE = LIFT - RoundShape.CONFLUENCE * SCALE;" in CE
      and "ms.translate(0.0, raise, 0.0);" in shared and "(w.y - at.y - raise) / k" in CR and "(groundY - at.y - raise) / k" in shared
      and "new double[] {0.0, raise, 0.0}" in shared and "return new Vec3(at.x, at.y + RetroCanopyEntity.LIFT - EXIT, at.z);" in EX,
      "S8 the rocket pack 10 m over the tank on long slings (cluster, slings, ground, pack and exhaust all raised alike)")
check("TANK.LIFT - RS.CONFLUENCE * TANK.SCALE" in PAGE and "cy = at[1] + TANK.LIFT - 1.0" in PAGE, "D2 the demo hangs the rocket pack as high")
check("static final double PROBE_LEN = 1.5;" in CR, "S8 the probes: short altimeter heads (the firing height comes from the sink)")
check('BLOCKS.register("retro_chute", RetroChuteBlock::new)' in REG and 'ITEMS.register("retro_chute"' in REG and 'BES.register("retro_chute"' in REG
      and 'ENTITIES.register("retro_canopy"' in REG and "BLOCKS.register(bus);" in REG and "BES.register(bus);" in REG, "S9 new ids only, registered")
check("ParachuteRegistry.RETRO_CANOPY.get(), RetroCanopyRenderer::new" in CS, "S9 renderer registered")
A = RES / "assets/radaraddon"
bs = json.loads((A / "blockstates/retro_chute.json").read_text())
check(set(bs["variants"]) == {"packed=true", "packed=false"}, "S10 blockstate: packed / spent")
for m in ("retro_chute", "retro_chute_spent"):
    mj = json.loads((A / f"models/block/{m}.json").read_text())
    for ref in mj["textures"].values():
        check((A / "textures" / (ref.split(":")[1] + ".png")).exists(), f"S10 {m}: texture {ref}")
check(json.loads((A / "models/item/retro_chute.json").read_text())["parent"] == "radaraddon:block/retro_chute", "S10 item model")
for f in ("retro_chute_canvas", "retro_chute_strap", "retro_chute_soot"):
    im = Image.open(A / f"textures/block/{f}.png")
    check(im.size == (16, 16), f"S10 {f}: 16 x 16")
for lang in ("en_us", "zh_cn"):
    L = json.loads((A / f"lang/{lang}.json").read_text(encoding="utf-8"))
    for k in ("block.radaraddon.retro_chute", "block.radaraddon.retro_chute.tip", "block.radaraddon.retro_chute.tip2", "entity.radaraddon.retro_canopy",
              "block.radaraddon.retro_chute.state.armed", "block.radaraddon.retro_chute.state.no_ship", "block.radaraddon.retro_chute.state.deployed",
              "block.radaraddon.retro_chute.state.spent"):
        check(k in L, f"S11 {lang}: {k}")
check(json.loads((A / "lang/zh_cn.json").read_text(encoding="utf-8"))["block.radaraddon.retro_chute"] == "火箭反推伞包", "S11 its Chinese name")
D = RES / "data/radaraddon"
rc = json.loads((D / "recipes/retro_chute.json").read_text())
check(rc["result"]["item"] == "radaraddon:retro_chute" and rc["key"]["H"]["item"] == "radaraddon:heavy_cargo_chute", "S12 recipe: from a heavy cargo chute")
lt = json.dumps(json.loads((D / "loot_tables/blocks/retro_chute.json").read_text()))
check('"packed": "true"' in lt and "minecraft:iron_block" in lt, "S12 a spent pack drops its iron, not a fresh pack")
print(f"test_retro_chute: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
