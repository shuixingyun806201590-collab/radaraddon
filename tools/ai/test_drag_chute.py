#!/usr/bin/env python3
"""PC-5 fighter drag chute (user 11-12 "那就正好做一下飞机用的减速伞", "主要是看战斗机的", "贴图不要做的太脏").

The real DragChuteMath and CrossShape (with RoundShape) through javac:
  the design numbers (one canopy 1.2 g on a 30 t jet at 60 m/s, falling off only linearly below KNEE - r2 / r3 "感觉减速的
  时间太长了", "可能还要快一点"), landing rolls the way DragCanopyEntity pulls (one
  canopy and a pair, 30 t and 12 t, from 72 m/s): auto-deploy after the gear has been down GROUND_TICKS, never reverses,
  never more than MAX_G a canopy nor half the speed in a tick, let go at taxi speed, a pair rolls shorter; opened too
  fast it tears; the pull behind the centre turns the tail back into the track; the trail sags when slow and is kept over
  the floor (heading kept); the cruciform canopy: closed crown, open corner slots, about 5 m across on 6.4 m lines, a
  narrow streamer before filling, the bag only while pulled.
Mutants must be caught. The web demo's JS port (DM, XS) is compared with the Java number for number. Source checks:
VS only through VsPhysics (wake, then force / torque), the live-level check first, top-level classes, the transient
entity (kind / side in the spawn data, the ground under it synced), the pair splayed, the shared stream for server and
client, registry / assets / lang / recipes / loot, clean textures (few flat colours).
Run: python tools/ai/test_drag_chute.py
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
SRC = {rel: (J / rel).read_text(encoding="utf-8") for rel in
       ("parachute/DragChuteMath.java", "parachute/CrossShape.java", "parachute/RoundShape.java", "parachute/ParachuteShape.java")}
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

public final class DragHarness {
	static int fails;
	static void ok(boolean c, String m) { if (!c) { fails++; if (fails < 25) System.out.println("FAIL " + m); } }
	static final double G = DragChuteMath.G, DT = DragChuteMath.DT, MU = 0.04;

	/** One landing roll as DragChuteBlockEntity + DragCanopyEntity run it (pulled at once if {@code pulse}). Out: deployTick, releaseTick, roll, maxDecelG, minV, maxTickLoss, vAtRelease, vAtDeploy, torn. */
	static double[] roll(double mass, int canopies, double v0, boolean pulse) {
		double v = v0, x = 0, maxG = 0, minV = 1e9, maxLoss = 0, vRel = -1, vDep = -1, torn = 0;
		int ground = 0, age = pulse ? 0 : -1, slow = 0, deployT = pulse ? 0 : -1, relT = -1;
		if (pulse) vDep = v0;
		for (int t = 0; t < 20000 && v > 0; t++) {
			if (age < 0) {
				if (v < DragChuteMath.V_AUTO) ground = 0; else if (t % 2 == 0) ground += 2;
				if (DragChuteMath.autoDeploy(ground, v)) { age = 0; deployT = t; vDep = v; }
			}
			double f = 0;
			if (age >= 0 && relT < 0) {
				age++;
				if (DragChuteMath.tears(v, age)) { relT = t; vRel = v; torn = 1; }
				else {
					double[] d = DragChuteMath.drag(new double[] {v, 0, 0}, mass, DragChuteMath.open(age));
					f = d[0] * canopies;
					ok(d[1] == 0 && d[2] == 0 && d[0] <= 0, "drag against the motion");
					ok(-d[0] <= DragChuteMath.MAX_G * G * mass + 1e-6, "one canopy never past MAX_G");
					slow = v < DragChuteMath.V_RELEASE && age > DragChuteMath.FULL_TICKS ? slow + 1 : 0;
					if (DragChuteMath.release(slow)) { relT = t; vRel = v; }
				}
			}
			double a = f / mass - MU * G, nv = Math.max(0, v + a * DT);
			maxLoss = Math.max(maxLoss, -f / mass * DT / v);
			maxG = Math.max(maxG, -f / mass / G);
			x += nv * DT; v = nv; minV = Math.min(minV, v);
		}
		return new double[] {deployT, relT, x, maxG, minV, maxLoss, vRel, vDep, torn};
	}

	static double len(double[] p) { return Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]); }
	static double dist(double[] a, double[] b) { return len(new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}); }

	public static void main(String[] a) {
		// R1 the design: one canopy, 30 t at 60 m/s: 12 m/s^2; below KNEE linear in the speed
		double[] d = DragChuteMath.drag(new double[] {60, 0, 0}, 30000, 1.0);
		ok(Math.abs(-d[0] / 30000 - 12.0) < 1e-9, "R1 one canopy 1.2 g at 60 m/s for 30 t: " + (-d[0] / 30000));
		ok(Math.abs(DragChuteMath.K - 100.0) < 1e-9, "R1 K");
		double[] d20 = DragChuteMath.drag(new double[] {20, 0, 0}, 30000, 1.0), d10 = DragChuteMath.drag(new double[] {10, 0, 0}, 30000, 1.0);
		ok(Math.abs(d20[0] - DragChuteMath.K * DragChuteMath.KNEE * -20) < 1e-6 && Math.abs(d20[0] / d10[0] - 2.0) < 1e-9,
				"R1 below KNEE the pull falls off linearly (the chute stands in for the brakes)");
		// R2 landing rolls
		double[] one = roll(30000, 1, 72, false), two = roll(30000, 2, 72, false), light = roll(12000, 1, 72, false);
		for (double[] r : new double[][] {one, two, light}) {
			ok(r[0] >= DragChuteMath.GROUND_TICKS - 2 && r[0] <= DragChuteMath.GROUND_TICKS + 2, "R2 deploys GROUND_TICKS after touchdown: " + r[0]);
			ok(r[8] == 0, "R2 a 72 m/s landing never tears it");
			ok(r[1] > 0, "R2 let go before it stops");
			ok(r[6] < DragChuteMath.V_RELEASE && r[6] > 3, "R2 let go at taxi speed: " + r[6]);
			ok(r[4] >= 0, "R2 never reverses");
			ok(r[5] <= 0.5 + 1e-9, "R2 never more than half the speed in a tick: " + r[5]);
			ok(r[3] <= DragChuteMath.MAX_G * 2 + 1e-9, "R2 a pair never past 2 MAX_G");
		}
		ok(one[2] > 330 && one[2] < 450, "R2 one canopy, 30 t from 72 m/s: about 380 m to taxi speed (no brakes): " + one[2]);
		ok(one[1] * DT < 15 && two[1] * DT < 9, "R2 to taxi speed in about 13 s (one), 7.5 s (a pair): " + one[1] * DT + " / " + two[1] * DT);
		ok(two[2] < one[2] * 0.75, "R2 a pair rolls much shorter: " + two[2] + " vs " + one[2]);
		ok(light[2] < one[2], "R2 a lighter jet stops shorter on the same canopy");
		ok(two[3] > one[3] * 1.6, "R2 a pair pulls about twice: " + two[3] + " vs " + one[3]);
		// R3 tearing: too fast while opening only
		ok(DragChuteMath.tears(95, 10) && !DragChuteMath.tears(95, 27) && !DragChuteMath.tears(85, 10), "R3 tears only opened too fast");
		double[] fastLand = roll(30000, 1, 100, false), pulled = roll(30000, 1, 100, true);
		ok(fastLand[7] <= DragChuteMath.V_TEAR && fastLand[8] == 0, "R3 landing at 100 m/s: armed, it waits until 90 m/s and holds: " + fastLand[7]);
		ok(pulled[8] == 1 && pulled[1] <= DragChuteMath.FULL_TICKS, "R3 pulled by redstone at 100 m/s: torn away while opening");
		// R4 the gates
		ok(!DragChuteMath.autoDeploy(9, 60) && DragChuteMath.autoDeploy(10, 60) && !DragChuteMath.autoDeploy(20, 14.9) && !DragChuteMath.autoDeploy(20, 90.1),
				"R4 autoDeploy: the gear down 10 ticks, 15..90 m/s");
		ok(!DragChuteMath.release(9) && DragChuteMath.release(10), "R4 release after SLOW_TICKS");
		ok(DragChuteMath.open(8) == 0 && DragChuteMath.open(26) == 1 && DragChuteMath.open(30) == 1, "R4 open: 0 at FILL_FROM, 1 at FULL_TICKS");
		for (double t = 8; t < 26; t += 0.5) ok(DragChuteMath.open(t + 0.5) >= DragChuteMath.open(t), "R4 open never goes back");
		ok(Math.abs(-DragChuteMath.drag(new double[] {1, 0, 0}, 2, 1)[0] - 2 * 1 * 0.5 / DT) < 1e-9, "R4 a tick never takes off more than half the speed (a 2 kg toy at 1 m/s)");
		ok(DragChuteMath.drag(new double[] {0, 0, 0}, 30000, 1)[0] == 0 && DragChuteMath.drag(new double[] {30, 0, 0}, 30000, 0)[0] == 0, "R4 no drag at rest or packed");
		// R5 the torque is r x f; the pull behind the centre turns the tail back into the track (unit inertia)
		double[] tq = DragChuteMath.torque(new double[] {-10, 0.5, 1.5}, new double[] {-1000, 20, 3});
		ok(Math.abs(tq[0] - (0.5 * 3 - 1.5 * 20)) < 1e-9 && Math.abs(tq[1] - (1.5 * -1000 - -10 * 3)) < 1e-9 && Math.abs(tq[2] - (-10 * 20 - 0.5 * -1000)) < 1e-9, "R5 r x f");
		for (double side : new double[] {-1.5, 1.5}) {
			double[] r = {-10, 0.5, side}, f = {-1000, 0, 0}, tau = DragChuteMath.torque(r, f);
			double[] vTail = {tau[1] * r[2] - tau[2] * r[1], tau[2] * r[0] - tau[0] * r[2], tau[0] * r[1] - tau[1] * r[0]};
			ok(vTail[2] * side < 0, "R5 the tail swings back toward the track: side " + side);
		}
		// R6 the trail: full at speed (ride up), sagging and emptying when slow; kept over the floor, heading kept
		double[] fast = DragChuteMath.trail(new double[] {-1, 0, 0}, 40, 0.2), slow = DragChuteMath.trail(new double[] {-1, 0, 0}, 4, 0.2);
		ok(fast[1] > 0 && Math.abs(fast[0] + 1) < 1e-9, "R6 at speed it rides up the wake");
		ok(slow[1] < 0 && Math.abs(slow[0]) < 1, "R6 slow it sags and empties");
		double[] u = DragChuteMath.overFloor(new double[] {-0.6, -0.5, 0.18}, 2.0, 0.0, 7.6, 2.5);
		ok(Math.abs(len(u) - 1) < 1e-9 && Math.abs(u[1] - (0.0 + 2.5 - 2.0) / 7.6) < 1e-9, "R6 kept over the floor: " + u[1]);
		ok(Math.abs(u[2] / u[0] - 0.18 / -0.6) < 1e-9, "R6 the heading across kept");
		double[] high = DragChuteMath.overFloor(new double[] {-0.6, -0.5, 0}, 40.0, 0.0, 7.6, 2.5);
		ok(Math.abs(high[1] + 0.5 / Math.sqrt(0.61)) < 1e-9, "R6 high up it is left alone");
		double[] none = DragChuteMath.overFloor(new double[] {-0.6, -0.5, 0}, 2.0, Double.NaN, 7.6, 2.5);
		ok(none[1] < -0.6, "R6 nothing under it: left alone");
		// X1 the cruciform canopy, open
		double dep = 40, time = 40, maxR = 0;
		for (int arm = 0; arm < 4; arm++) for (int i = 0; i <= 8; i++) for (int j = 0; j <= 24; j++) {
			double[] p = CrossShape.point(arm, i / 8.0, j / 24.0, true, dep, time);
			maxR = Math.max(maxR, Math.hypot(p[0], p[2]));
		}
		ok(maxR * 2 > 4.4 && maxR * 2 < 5.6, "X1 about 5 m across (Su-27 photos): " + maxR * 2);
		ok(Math.abs(len(CrossShape.point(0, 0.5, 1.0, false, dep, 0)) - CrossShape.LINE) < 0.15, "X1 the lines LINE to the skirt's middle");
		ok(CrossShape.apex(dep, 0)[1] > CrossShape.SKIRT_Y + CrossShape.DEPTH, "X1 the crown is the far end");
		for (int arm = 0; arm < 4; arm++) for (double s : new double[] {0.05, 0.15, 0.25, CrossShape.CROWN_S}) {
			double[] e1 = CrossShape.point(arm, 1.0, s, true, dep, 0), e2 = CrossShape.point((arm + 1) % 4, 0.0, s, true, dep, 0);
			ok(dist(e1, e2) < 1e-9, "X1 the crown closed on its diagonals: arm " + arm + " s " + s);
		}
		double gapMid = dist(CrossShape.point(0, 1.0, CrossShape.CROWN_S + (1 - CrossShape.CROWN_S) * 0.6, true, dep, 0),
				CrossShape.point(1, 0.0, CrossShape.CROWN_S + (1 - CrossShape.CROWN_S) * 0.6, true, dep, 0));
		ok(gapMid > 0.5 && gapMid < 1.3, "X1 the corner slots open down the walls: " + gapMid);
		for (int j = 1; j < 24; j++) {
			double s = j / 24.0;
			double[] o = CrossShape.point(2, 0.5, s, true, dep, 0), in = CrossShape.point(2, 0.5, s, false, dep, 0);
			ok(s <= CrossShape.CROWN_S ? o[1] > in[1] : Math.hypot(o[0], o[2]) > Math.hypot(in[0], in[2]), "X1 the inner skin inside");
		}
		// X2 the timeline: the bag while pulled, a narrow streamer, the crown first
		ok(CrossShape.bag(0) != null && CrossShape.bag(RoundShape.BAG_TICKS) == null, "X2 the bag only while pulled");
		double streamR = 0;
		for (int j = 0; j <= 10; j++) { double[] p = CrossShape.point(1, 0.5, j / 10.0, true, 7.9, 0); streamR = Math.max(streamR, Math.hypot(p[0], p[2])); }
		ok(streamR < 0.25, "X2 a narrow streamer before filling: " + streamR);
		double[] crownEarly = CrossShape.point(0, 0.5, CrossShape.CROWN_S, true, 13, 0), skirtEarly = CrossShape.point(0, 0.5, 1.0, true, 13, 0);
		ok(Math.hypot(crownEarly[0], crownEarly[2]) > Math.hypot(skirtEarly[0], skirtEarly[2]), "X2 the crown fills first");
		ok(CrossShape.rowS(0, 3, 9) == 0 && Math.abs(CrossShape.rowS(3, 3, 9) - CrossShape.CROWN_S) < 1e-12 && Math.abs(CrossShape.rowS(12, 3, 9) - 1) < 1e-12, "X2 rows");
		// M1 (r4 "主要是感觉帧数低") the drawn motion: smooth in time, small, with the airspeed, gone at a standstill
		double maxSway = 0, maxJump = 0, maxPulse = 0;
		for (double tt = 0; tt < 400; tt += 0.05) {
			double[] a1 = DragChuteMath.sway(tt, 60, 1.3), a2 = DragChuteMath.sway(tt + 0.05, 60, 1.3);
			maxSway = Math.max(maxSway, Math.hypot(a1[0], a1[1]));
			maxJump = Math.max(maxJump, Math.hypot(a2[0] - a1[0], a2[1] - a1[1]));
			maxPulse = Math.max(maxPulse, Math.abs(DragChuteMath.pulse(tt, 60, 0.4)));
		}
		ok(maxSway > Math.toRadians(1.5) && maxSway < Math.toRadians(5.0), "M1 it sways a few degrees at speed: " + Math.toDegrees(maxSway));
		ok(maxJump < Math.toRadians(0.15), "M1 smooth: a twentieth of a tick moves it under 0.15 deg: " + Math.toDegrees(maxJump));
		ok(maxPulse > 0.02 && maxPulse < 0.05, "M1 it breathes a few percent: " + maxPulse);
		double[] still = DragChuteMath.sway(123, 0, 2);
		ok(still[0] == 0 && still[1] == 0 && DragChuteMath.pulse(77, 0, 1) == 0, "M1 still at a standstill");
		double[] s1 = DragChuteMath.sway(50, 60, 0.7), s2 = DragChuteMath.sway(50, 60, 0.7 + 3.8);
		ok(Math.hypot(s1[0] - s2[0], s1[1] - s2[1]) > 1e-3, "M1 a pair sways out of step");
		ok(DragChuteMath.ease(0, 3) == 0 && DragChuteMath.ease(-1, 3) == 0 && Math.abs(DragChuteMath.ease(3, 3) - (1 - Math.exp(-1))) < 1e-12
				&& Math.abs((1 - DragChuteMath.ease(1, 3)) * (1 - DragChuteMath.ease(2, 3)) - (1 - DragChuteMath.ease(3, 3))) < 1e-12,
				"M1 easing: none for no time, the same whatever the frame rate (1 + 2 ticks = 3 ticks)");
		// M2 the cruciform canopy's fabric moves in the wake: the walls ripple, the edges flap
		double[] w0 = CrossShape.point(1, 0.5, 0.7, true, 40, 10), w1 = CrossShape.point(1, 0.5, 0.7, true, 40, 12);
		double[] e0 = CrossShape.point(1, 1.0, 0.7, true, 40, 10), e1 = CrossShape.point(1, 1.0, 0.7, true, 40, 11);
		ok(dist(w0, w1) > 0.01 && dist(w0, w1) < 0.25 && dist(e0, e1) > 0.02 && dist(e0, e1) < 0.3, "M2 the walls ripple, the edges flap: " + dist(w0, w1) + " / " + dist(e0, e1));
		// H1 (r5) the HUD drag chute handle: out - jettison; else packed - deploy; else spent; no housing - nothing
		ok(DragChuteMath.hudAction(0, 0, 0) == DragChuteMath.HUD_NONE, "H1 no housing: nothing");
		ok(DragChuteMath.hudAction(1, 0, 1) == DragChuteMath.HUD_DEPLOY && DragChuteMath.hudAction(2, 0, 2) == DragChuteMath.HUD_DEPLOY, "H1 packed: deploy");
		ok(DragChuteMath.hudAction(1, 1, 0) == DragChuteMath.HUD_JETTISON && DragChuteMath.hudAction(2, 1, 1) == DragChuteMath.HUD_JETTISON,
				"H1 a chute out: the handle again jettisons (before deploying the other)");
		ok(DragChuteMath.hudAction(2, 0, 0) == DragChuteMath.HUD_SPENT, "H1 all spent");
		System.out.println("ROLL " + one[2] + " " + two[2] + " " + light[2]);
		System.out.println("HARNESS fails=" + fails);
	}
}
"""

MUTATIONS = [
    ("drag pushes", ("parachute/DragChuteMath.java", "return new double[] {-v[0] / speed * f,", "return new double[] {v[0] / speed * f,")),
    ("no tick cap", ("parachute/DragChuteMath.java", "mass * speed * 0.5 / DT", "mass * speed * 5.0 / DT")),
    ("design decel", ("parachute/DragChuteMath.java", "DESIGN_DECEL = 12.0;", "DESIGN_DECEL = 8.0;")),
    ("pure v^2 again", ("parachute/DragChuteMath.java", "K * Math.max(speed, KNEE) * speed * open", "K * speed * speed * open")),
    ("tears late", ("parachute/DragChuteMath.java", "return ticks <= FULL_TICKS && speed > V_TEAR;", "return speed > V_TEAR;")),
    ("deploys too fast", ("parachute/DragChuteMath.java", " && speed <= V_TEAR;", ";")),
    ("lets go at once", ("parachute/DragChuteMath.java", "return slowTicks >= SLOW_TICKS;", "return slowTicks >= 1;")),
    ("sags up", ("parachute/DragChuteMath.java", "dir[1] * s - 0.8 * (1.0 - s) + ride", "dir[1] * s + 0.8 * (1.0 - s) + ride")),
    ("into the ground", ("parachute/DragChuteMath.java", "if (u[1] >= min || h < 1.0E-9) {", "if (true) {")),
    ("torque sign", ("parachute/DragChuteMath.java", "return new double[] {r[1] * f[2] - r[2] * f[1],", "return new double[] {r[2] * f[1] - r[1] * f[2],")),
    ("crown open", ("parachute/CrossShape.java", "across = a * HALF * l;", "across = a * HALF;")),
    ("slots shut", ("parachute/CrossShape.java", "SPREAD = 0.55,", "SPREAD = 1.6,")),
    ("streamer wide", ("parachute/CrossShape.java", "double rStream = 0.1 + 0.06 * (1.0 - s);", "double rStream = 0.6 + 0.06 * (1.0 - s);")),
    ("skin outside", ("parachute/CrossShape.java", "				radial -= SKIN;", "				radial += SKIN;")),
    ("sways wildly", ("parachute/DragChuteMath.java", "SWAY_CONE = 0.05,", "SWAY_CONE = 0.5,")),
    ("sways at rest", ("parachute/DragChuteMath.java", "shake = clamp(speed / 40.0, 0.0, 1.0);", "shake = 1.0;")),
    ("pulses hard", ("parachute/DragChuteMath.java", "PULSE = 0.025;", "PULSE = 0.25;")),
    ("eases by frames", ("parachute/DragChuteMath.java", "1.0 - Math.exp(-dtTicks / tau);", "Math.min(1.0, dtTicks / tau);")),
    ("still fabric", ("parachute/CrossShape.java", "RIPPLE = 0.05, FLAP = 0.08;", "RIPPLE = 0.0, FLAP = 0.0;")),
    ("handle deploys over a chute out", ("parachute/DragChuteMath.java", "		if (out > 0) {\n			return HUD_JETTISON;", "		if (out > 0 && packed == 0) {\n			return HUD_JETTISON;")),
    ("handle with no housing", ("parachute/DragChuteMath.java", "		if (housings <= 0) {\n			return HUD_NONE;", "		if (housings < 0) {\n			return HUD_NONE;")),
    ("spent deploys", ("parachute/DragChuteMath.java", "return packed > 0 ? HUD_DEPLOY : HUD_SPENT;", "return HUD_DEPLOY;")),
]


def run(srcs, name, text, main):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, body in dict(srcs, **{f"parachute/{name}.java": text}).items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1500:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.parachute." + main],
                              capture_output=True, text=True, timeout=300).stdout


res = run(SRC, "DragHarness", HARNESS, "DragHarness")
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile") or line.startswith("ROLL"):
        print("  harness", line[:400])
check("HARNESS fails=0" in res, "landing rolls, the gates, the trail and the cruciform canopy on the real DragChuteMath / CrossShape")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    out = run(dict(SRC, **{rel: SRC[rel].replace(old, new, 1)}), "DragHarness", HARNESS, "DragHarness") or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))


SAMPLE = r"""
package com.yourname.radaraddon.parachute;

public final class DragSample {
	static StringBuilder out = new StringBuilder();
	static void put(String k, double... v) { out.append(k); for (double x : v) out.append(' ').append(x); out.append('\n'); }
	static void put(String k, boolean b) { put(k, b ? 1.0 : 0.0); }
	public static void main(String[] a) {
		for (double t = -1; t <= 30; t += 0.75) put("open", DragChuteMath.open(t));
		for (double[] v : new double[][] {{60, 0, 0}, {-12, 3, 40}, {95, -2, 1}, {0.3, 0, 0}, {0, 0, 0}})
			for (double o : new double[] {0, 0.4, 1}) for (double m : new double[] {800, 30000, 200000}) put("drag", DragChuteMath.drag(v, m, o));
		for (double s : new double[] {0, 14.9, 15, 60, 90, 90.1}) for (int g = 8; g <= 12; g += 2) { put("auto", DragChuteMath.autoDeploy(g, s)); put("tear", DragChuteMath.tears(s, g * 2.5)); }
		for (int k = 8; k <= 11; k++) put("rel", DragChuteMath.release(k));
		for (double s : new double[] {0, 3, 11.9, 12, 40}) { put("fill", DragChuteMath.fill(s)); put("trail", DragChuteMath.trail(new double[] {-0.96, 0, 0.28}, s, 0.2)); }
		for (double y : new double[] {-0.8, -0.1, 0.3}) for (double at : new double[] {1, 2, 3.5, 40}) for (double fl : new double[] {Double.NaN, 0, 62.5})
			put("floor", DragChuteMath.overFloor(new double[] {-0.7, y, 0.2}, at, fl, 7.6, 2.5));
		put("torque", DragChuteMath.torque(new double[] {-10, 0.5, 1.5}, new double[] {-1000, 20, 3}));
		for (double dep : new double[] {0, 4, 6, 7, 9, 13, 18, 26, 40}) for (int arm = 0; arm < 4; arm++)
			for (double u : new double[] {0, 0.3, 0.5, 1}) for (double s : new double[] {0, 0.1, CrossShape.CROWN_S, 0.5, 0.8, 1}) for (boolean o : new boolean[] {true, false})
				put("x", CrossShape.point(arm, u, s, o, dep, dep * 1.3 + arm));
		for (double dep : new double[] {0, 2, 5.9, 6, 30}) { double[] b = CrossShape.bag(dep); put("bag", b == null ? new double[] {-1} : b); }
		put("apex", CrossShape.apex(20, 7));
		put("pilot", CrossShape.pilot(new double[] {0.1, 8.5, -0.2}, 33));
		for (int j = 0; j <= 12; j++) put("row", CrossShape.rowS(j, 3, 9));
		for (double tt : new double[] {0, 3.3, 47.1, 200}) for (double sp : new double[] {0, 12, 45, 80}) {
			put("sway", DragChuteMath.sway(tt, sp, 0.7)); put("pulse", DragChuteMath.pulse(tt, sp, 2.6)); }
		for (double dt : new double[] {-1, 0, 0.4, 1, 5}) put("ease", DragChuteMath.ease(dt, 2.5));
		put("const", CrossShape.CROWN_S, CrossShape.SKIRT_R, CrossShape.SKIRT_Y, DragChuteMath.K);
		System.out.print(out);
	}
}
"""

SAMPLE_JS = r"""
const out = [];
const fmt = x => { if (Number.isInteger(x)) return x.toFixed(1); if (Number.isNaN(x)) return 'NaN'; return String(x); };
const put = (k, ...v) => out.push(k + v.map(x => ' ' + fmt(typeof x === 'boolean' ? (x ? 1 : 0) : x)).join(''));
const putA = (k, a) => put(k, ...a);
for (let t = -1; t <= 30; t += 0.75) put('open', DM.open(t));
for (const v of [[60, 0, 0], [-12, 3, 40], [95, -2, 1], [0.3, 0, 0], [0, 0, 0]])
  for (const o of [0, 0.4, 1]) for (const m of [800, 30000, 200000]) putA('drag', DM.drag(v, m, o));
for (const s of [0, 14.9, 15, 60, 90, 90.1]) for (let g = 8; g <= 12; g += 2) { put('auto', DM.autoDeploy(g, s)); put('tear', DM.tears(s, g * 2.5)); }
for (let k = 8; k <= 11; k++) put('rel', DM.release(k));
for (const s of [0, 3, 11.9, 12, 40]) { put('fill', DM.fill(s)); putA('trail', DM.trail([-0.96, 0, 0.28], s, 0.2)); }
for (const y of [-0.8, -0.1, 0.3]) for (const at of [1, 2, 3.5, 40]) for (const fl of [NaN, 0, 62.5]) putA('floor', DM.overFloor([-0.7, y, 0.2], at, fl, 7.6, 2.5));
putA('torque', DM.torque([-10, 0.5, 1.5], [-1000, 20, 3]));
for (const dep of [0, 4, 6, 7, 9, 13, 18, 26, 40]) for (let arm = 0; arm < 4; arm++)
  for (const u of [0, 0.3, 0.5, 1]) for (const s of [0, 0.1, XS.CROWN_S, 0.5, 0.8, 1]) for (const o of [true, false])
    putA('x', XS.point(arm, u, s, o, dep, dep * 1.3 + arm));
for (const dep of [0, 2, 5.9, 6, 30]) { const b = XS.bag(dep); putA('bag', b === null ? [-1] : b); }
putA('apex', XS.apex(20, 7));
putA('pilot', XS.pilot([0.1, 8.5, -0.2], 33));
for (let j = 0; j <= 12; j++) put('row', XS.rowS(j, 3, 9));
for (const tt of [0, 3.3, 47.1, 200]) for (const sp of [0, 12, 45, 80]) { putA('sway', DM.sway(tt, sp, 0.7)); put('pulse', DM.pulse(tt, sp, 2.6)); }
for (const dt of [-1, 0, 0.4, 1, 5]) put('ease', DM.ease(dt, 2.5));
put('const', XS.CROWN_S, XS.SKIRT_R, XS.SKIRT_Y, DM.K);
process.stdout.write(out.join('\n') + '\n');
"""


def run_js(js):
    node = shutil.which("node")
    if not node:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        f = Path(tmp) / "sample.js"
        f.write_text(js + SAMPLE_JS, encoding="utf-8")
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
            fx, fy = float(x), float(y)
            if fx != fx and fy != fy:
                continue
            if abs(fx - fy) > 1e-9 * max(1.0, abs(fx)):
                return f"line {n} ({ta[0]}): {la!r} vs {lb!r}"
    return None


sys.path.insert(0, str(ROOT / "tools/ai"))
from build_parachute_demo import SHAPE_JS  # noqa: E402
from build_drag_chute_demo import DRAG_JS, PAGE  # noqa: E402
js = run_js(SHAPE_JS + DRAG_JS)
if js is None:
    print("SKIP: no node (demo port not compared)")
else:
    java_s = run(SRC, "DragSample", SAMPLE, "DragSample")
    diff = compare(java_s, js)
    check(diff is None, f"D1 the demo's JS DragChuteMath / CrossShape run as the Java: {diff}")
    for old, new in (("DESIGN_DECEL = 12.0;", "DESIGN_DECEL = 12.1;"), ("KNEE = 60.0;", "KNEE = 61.0;"), ("SWAY_CONE = 0.05,", "SWAY_CONE = 0.051,"),
                     ("RIPPLE = 0.05, FLAP = 0.08;", "RIPPLE = 0.051, FLAP = 0.08;"), ("FLARE = 1.2,", "FLARE = 1.21,"), ("- 0.8 * (1.0 - s) + ride", "- 0.81 * (1.0 - s) + ride")):
        drifted = run_js(SHAPE_JS + DRAG_JS.replace(old, new, 1))
        check(DRAG_JS.count(old) == 1 and compare(java_s, drifted or "") is not None, f"D1 the comparison catches a drifted port ({old})")
check('data-mode="single"' in PAGE and 'data-mode="twin"' in PAGE and "DM.autoDeploy(S.groundTicks, S.v)" in PAGE
      and "DM.drag(v, MASS, DM.open(c.age))" in PAGE and "DM.release(c.slowTicks)" in PAGE and "DM.tears(speed, c.age)" in PAGE
      and "function stream(kind, dir, speed, atY, floor)" in PAGE and "XS.point(arm" in PAGE and "RS.place(g" in PAGE
      and "RISER_ROUND = 5.5, RISER_CROSS = 0.4, SPLAY = 0.29" in PAGE and "ROUND_XZ = 0.64, ROUND_Y = 1.1" in PAGE
      and "easeDrawn(c, time);" in PAGE and "DM.sway(time, Math.min(speed, time * 3.0), seed)" in PAGE and "DM.pulse(time, speed, seed)" in PAGE,
      "D2 the demo runs the housing, the canopies and the drawing as the game does")


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


def body(text, head):
    i = text.index(head)
    j = text.index("\n\t}\n", i)
    return text[i:j]


MATH, CROSS = SRC["parachute/DragChuteMath.java"], SRC["parachute/CrossShape.java"]
check("import " not in MATH and "import " not in CROSS, "S1 DragChuteMath and CrossShape are pure")
ENT, BE, BLK = rd("parachute/DragCanopyEntity.java"), rd("parachute/DragChuteBlockEntity.java"), rd("parachute/DragChuteBlock.java")
REN, XD, REG, CS = rd("client/DragCanopyRenderer.java"), rd("client/CrossCanopyDraw.java"), rd("parachute/ParachuteRegistry.java"), rd("client/ParachuteClientSetup.java")
FILES = {"DragCanopyEntity": ENT, "DragChuteBlockEntity": BE, "DragChuteBlock": BLK, "DragCanopyRenderer": REN, "CrossCanopyDraw": XD,
         "DragChuteMath": MATH, "CrossShape": CROSS}
for n, t in FILES.items():
    check(not re.search(r"valkyrienskies|org\.joml\.Vector3d|ShipForcesInducer|getShipObjectWorld", t), f"S2 {n}: VS only through VsPhysics")
    decls = re.findall(r"^\s*(?:public |private |protected |static |final |abstract )*(?:class|interface|enum|record) \w+", t, re.M)
    check(len(decls) == 1, f"S3 {n}: one top-level class, nothing nested ({len(decls)})")
pull = body(ENT, "	private void pull(Object ship) {")
check(pull.index("VsPhysics.wake(ship);") < pull.index("VsPhysics.applyForce(ship, applier,") < pull.index("VsPhysics.applyTorque(ship, applier,"),
      "S4 the pull: wake, then the force, then the torque, all through VsPhysics")
tick = body(ENT, "	public void tick() {")
check(tick.index("VsPhysics.isLiveLevel(level())") < tick.index("flyFree()") < tick.index("pull(ship)"), "S4 the live level checked first")
check("public boolean shouldBeSaved() {\n\t\treturn false;" in ENT, "S5 the canopy entity is not saved")
check("buf.writeByte(kind);" in ENT and "buf.writeByte(side);" in ENT and "kind = buf.readByte();" in ENT and "side = buf.readByte();" in ENT,
      "S5 the kind and the side ride in the spawn data")
check("FLOOR = SynchedEntityData.defineId" in ENT and "WorldShipRayClip.clip(level(), mid.add(0.0, 2.0, 0.0), mid.add(0.0, -40.0, 0.0), shipId)" in ENT
      and "if (age % FLOOR_EVERY == 0) {" in ENT, "S5 the ground under the canopy probed (skipping its own aircraft) and synced")
check("Vec3 d = stream(kind, dir(), speed(), getY(), floor());" in ENT and "DragCanopyEntity.stream(e.kind(), d," in REN,
      "S6 the server lets go along the same stream the client draws (no jump at release)")
check("setDir(splayed(ship, v.scale(-1.0 / speed)));" in pull and "face.getClockWise().getNormal()" in ENT and "side * SPLAY" in ENT,
      "S6 a pair splayed either side, across the aircraft")
check("new int[] {-1, 1} : new int[] {0}" in BE and "twin ? DragCanopyEntity.CROSS : DragCanopyEntity.ROUND" in BE and 'tag.put("Canopies", list);' in BE
      and "open.forEach(DragCanopyEntity::jettison);" in BE, "S7 the twin housing deploys a cruciform pair, the single one round canopy; all tracked and jettisoned")
check("held.is(twin ? ParachuteRegistry.HEAVY_CARGO_CHUTE.get() : ParachuteRegistry.CARGO_CHUTE.get())" in BLK
      and 'Component.translatable(getDescriptionId() + ".state." + key)' in BLK, "S7 repacked by its own chute; messages under its own id")
check("e.easeDrawn(time);" in REN and "double speed = e.drawSpeed(), seed = e.getId() * 0.618;" in REN and "Vec3 d = e.drawDir(), at, conf;" in REN
      and "e.drawFloor()" in REN and "DragChuteMath.sway(time, Math.min(speed, time * 3.0), seed)" in REN and "DragChuteMath.pulse(time, speed, seed)" in REN
      and not re.search(r"e\.(speed|dir|floor)\(\)", REN) and "public void easeDrawn(double now) {" in ENT,
      "S8 r4: the renderer draws only eased values (no 20 Hz steps), swaying and breathing smoothly in time")
check("DragCanopyEntity.exitWorld(ship, e.attach(), e.face(), true)" in REN and "CrossCanopyDraw.draw(" in REN and "RoundCanopyDraw.draw(" in REN
      and "ms.translate(0.0, REST_LIFT, 0.0);" in REN and "CrossCanopyDraw.pilotChute(" in REN, "S8 the renderer: the ship's render transform, both kinds, the pilot chute, lying flat")
check('BLOCKS.register("drag_chute", () -> new DragChuteBlock(false))' in REG and 'BLOCKS.register("twin_drag_chute", () -> new DragChuteBlock(true))' in REG
      and "DragChuteBlockEntity::new, DRAG_CHUTE.get(), TWIN_DRAG_CHUTE.get()" in REG and 'ENTITIES.register("drag_canopy"' in REG
      and "DragCanopyRenderer::new" in CS, "S9 registry and renderer registration")

A = RES / "assets/radaraddon"
for name in ("drag_chute", "twin_drag_chute"):
    bs = json.loads((A / f"blockstates/{name}.json").read_text(encoding="utf-8"))["variants"]
    check(len(bs) == 8 and all((A / "models/block" / (v["model"].split("/")[-1] + ".json")).exists() for v in bs.values()), f"A1 {name}: 8 variants, models exist")
    check((A / f"models/item/{name}.json").exists(), f"A1 {name}: item model")
    for lang in ("en_us", "zh_cn"):
        L = json.loads((A / f"lang/{lang}.json").read_text(encoding="utf-8"))
        keys = [f"block.radaraddon.{name}", f"block.radaraddon.{name}.tip", f"block.radaraddon.{name}.tip2"] + \
               [f"block.radaraddon.{name}.state.{k}" for k in ("armed", "armed_no_ship", "disarmed", "deployed", "spent")] + ["entity.radaraddon.drag_canopy"]
        check(all(k in L for k in keys), f"A2 {name} {lang} lang")
    r = json.loads((RES / f"data/radaraddon/recipes/{name}.json").read_text(encoding="utf-8"))
    check(r["result"]["item"] == f"radaraddon:{name}", f"A3 {name} recipe")
    lt = json.dumps(json.loads((RES / f"data/radaraddon/loot_tables/blocks/{name}.json").read_text(encoding="utf-8")))
    check(f'"radaraddon:{name}"' in lt and '"packed": "true"' in lt and "minecraft:iron_ingot" in lt, f"A3 {name} loot: packed drops itself, spent its iron")
for tex in ("drag_canopy", "drag_canopy_cross"):
    im = Image.open(A / f"textures/entity/{tex}.png").convert("RGBA")
    px = im.load()
    clear = sum(1 for y in range(64) for x in range(32) if px[x, y][3] == 0)
    check(im.size == (64, 64) and px[61, 61] == (244, 243, 239, 255) and 150 < clear < 900, f"A4 {tex}: 64x64, the ribbon gaps clear ({clear}), the plain corner")
    check(im.getcolors(6) is not None, f"A5 {tex}: clean - a few flat colours (user: 贴图不要做的太脏)")
for tex in ("drag_chute_shell", "drag_chute_door", "drag_chute_rim", "drag_chute_bay"):
    im = Image.open(A / f"textures/block/{tex}.png").convert("RGBA")
    check(im.getcolors(5) is not None, f"A5 {tex}: clean - a few flat colours")
for name in ("drag_chute", "drag_chute_spent", "twin_drag_chute", "twin_drag_chute_spent"):
    m = (A / f"models/block/{name}.json").read_text(encoding="utf-8")
    check("retro_chute_soot" not in m and "telescopic_boom_steel" not in m, f"A5 {name}: its own clean textures")

# r5: the airborne radar HUD's drag chute key (user 11-12 "给它开个快捷键给机载雷达hud使用")
KB, HTR, HGC = rd("client/KeyBindings.java"), rd("client/screen/HeadTrackRenderer.java"), rd("client/hmd/HudGearClient.java")
NET, PKT, HUD, MOD = rd("parachute/DragChuteNetwork.java"), rd("parachute/DragChuteHudPacket.java"), rd("parachute/DragChuteHud.java"), rd("RadarAddonMod.java")
check('"key.radaraddon.hud_chute",\n            InputConstants.Type.KEYSYM,\n            GLFW.GLFW_KEY_BACKSPACE,' in KB and "event.register(HUD_CHUTE);" in KB,
      "K1 the HUD chute key: Backspace by default, registered")
binds = re.findall(r"GLFW\.GLFW_KEY_BACKSPACE", "".join((J / f).read_text(encoding="utf-8") for f in (
    "client/KeyBindings.java", "client/ecs2/Ecs2Keys.java", "client/eventveh/EventVehKeys.java", "client/eo/EoKeys.java", "client/observer/ObserverKeys.java", "client/rcws/RcwsKeys.java")))
check(len(binds) == 1, f"K1 no other key of the mod defaults to Backspace ({len(binds)})")
check(HTR.count("KeyBindings.HUD_CHUTE.consumeClick()") == 2 and "com.yourname.radaraddon.client.hmd.HudGearClient.chute(activeRadarPos);" in HTR,
      "K2 the HUD reads the key (and drains it when another view has the keys)")
check("DragChuteNetwork.sendToServer(new com.yourname.radaraddon.parachute.DragChuteHudPacket(radarPos))" in HGC, "K2 the client sends the handle on the drag chute channel")
check('new ResourceLocation("radaraddon", "drag_chute")' in NET and 'PROTOCOL = "1";' in NET and "NetworkDirection.PLAY_TO_SERVER" in NET
      and "DragChuteNetwork.register();" in MOD, "K3 its own channel radaraddon:drag_chute, protocol 1, C2S, registered at setup")
cat_net = (J / "network/CatapultNetwork.java").read_text(encoding="utf-8")
check('PROTOCOL = "3";' in cat_net and "DragChute" not in cat_net and "HUD_CHUTE" not in (J / "vehicle/catapult/CatapultHud.java").read_text(encoding="utf-8")
      and "drag" not in (J / "network/RadarAddonNetwork.java").read_text(encoding="utf-8").lower(), "K3 the drag chute stays off the main and catapult channels")
check("ExistingBlockEntities.radarAction(sender, pkt.pos)" in PKT and "AirborneRadarBlockEntity.heldFor(sender.getUUID())" in PKT
      and "ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)" in PKT and "DragChuteHud.pull(sender, be);" in PKT,
      "K4 the server finds the radar and checks the player is at it, as the catapult HUD actions do")
pull_body = body(HUD, "	public static void pull(ServerPlayer player, BlockEntity radar) {")
check("VsPhysics.isLiveLevel(level)" in pull_body and "DragChuteMath.hudAction(packs.size(), out, packed)" in pull_body
      and pull_body.count(".forEach(DragChuteBlockEntity::pulse)") == 2, "K4 live level first; the handle decided by DragChuteMath.hudAction; each housing pulsed as redstone does")
scan = body(HUD, "	static List<DragChuteBlockEntity> housings(ServerLevel level, Object ship) {")
check("VsPhysics.localBounds(ship)" in scan and scan.index("level.hasChunk(cx, cz)") < scan.index("level.getChunk(cx, cz)") and "MAX_CHUNKS" in scan,
      "K4 only the loaded chunks in the aircraft's shipyard box are read (never loads a chunk)")
for lang in ("en_us", "zh_cn"):
    L = json.loads((A / f"lang/{lang}.json").read_text(encoding="utf-8"))
    check(all(k in L for k in ["key.radaraddon.hud_chute"] + [f"radaraddon.drag_chute.hud_{k}" for k in ("deploy", "jettison", "spent", "none")])
          and "Backspace" in L["block.radaraddon.drag_chute.tip2"] and "Backspace" in L["block.radaraddon.twin_drag_chute.tip2"], f"K5 {lang}: key name, messages, tooltips")
print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
