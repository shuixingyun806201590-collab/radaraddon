#!/usr/bin/env python3
"""PC-1 parachute (user 11-10: "做降落伞 ... 建模动画又要好看流畅 又要建模风格符合mc 但是又不能过于像素").

The real ParachuteMath / ParachuteShape through javac:
  flight - the opening shock spread out (no dead stop, at most MAX_PULL a tick against free fall), the steady glide,
  dive / brake, turns (A turns left, the canopy banks into the turn, a turn sinks faster), the flare (nearly no sink for
  about a second, a stall if held), landing damage only for an unopened / stalled-hard touchdown, never hovering;
  shape - smooth all the way (no canopy point jumps more than JUMP in a quarter tick through the pull, the inflation,
  flight and the collapse), symmetric, cells touching when open, filling from the middle out with a small overshoot,
  breathing small, the collapse lying forward and low.
Mutants must be caught. The demo page's JS port (build_parachute_demo.SHAPE_JS) is run on the same samples and must
match number for number. Source checks: the vehicle (vanilla's multiplayer path, no packets), landing / cut-away on the
server, no fall damage handed on, the item rules, the renderer, the pose mixin, registry and assets.
Run: python tools/ai/test_parachute.py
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
SRC = {k: (J / k).read_text(encoding="utf-8") for k in ("parachute/ParachuteMath.java", "parachute/ParachuteShape.java")}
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

public final class ChuteHarness {
	static int fails;
	static void ok(boolean c, String m) { if (!c) { fails++; if (fails < 20) System.out.println("FAIL " + m); } }
	static final double JUMP = 0.45;

	static double[] fall(int ticks) { double vy = 0; for (int t = 0; t < ticks; t++) vy = (vy - 0.08) * 0.98; return ParachuteMath.start(0.1, vy, 0.0, 0.0); }
	static double[] steady() { double[] s = fall(20); for (int t = 1; t <= 120; t++) ParachuteMath.step(s, 0, 0, false, t); return s; }
	static double horiz(double[] s) { return Math.hypot(s[ParachuteMath.VX], s[ParachuteMath.VZ]); }
	/** Blocks fallen after the pull (after a free fall of fallTicks) until the sink is under HARD_LANDING. */
	static double lost(int fallTicks) { double[] s = fall(fallTicks); double y = 0; for (int t = 1; t <= 200; t++) { ParachuteMath.step(s, 0, 0, false, t); y -= s[ParachuteMath.VY]; if (-s[ParachuteMath.VY] < ParachuteMath.HARD_LANDING) return y; } return 999; }

	/** Every sampled skin point of the canopy (framed), plus the bag centre while there is one. */
	static double[][] pts(double deploy, double time, double collapse, double pitch, double bank) {
		java.util.List<double[]> out = new java.util.ArrayList<>();
		if (deploy >= ParachuteShape.INFLATE_FROM) for (int i = 0; i < ParachuteShape.CELLS; i++) {
			double[] c = ParachuteShape.cell(i, deploy, time, collapse);
			for (double s : new double[] {-1, 0, 1}) for (double x : new double[] {0, 0.3, 0.6, 1}) for (boolean top : new boolean[] {true, false})
				out.add(ParachuteShape.place(c, s, x, top, time, pitch, bank, collapse, ParachuteShape.drape(collapse)));
		}
		return out.toArray(new double[0][]);
	}
	static double dist(double[] a, double[] b) { double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2]; return Math.sqrt(x * x + y * y + z * z); }

	public static void main(String[] a) {
		// 1. opening after 5 s of free fall (near terminal speed): spread out, never a dead stop
		double[] s = fall(100);
		double v0 = s[ParachuteMath.VY], maxPull = 0, prevVy = v0;
		int settled = -1;
		for (int t = 1; t <= 120; t++) {
			double[] before = s.clone();
			ParachuteMath.step(s, 0, 0, false, t);
			double free = (before[ParachuteMath.VY] - ParachuteMath.GRAVITY) * ParachuteMath.AIR_DRAG;
			maxPull = Math.max(maxPull, s[ParachuteMath.VY] - free);
			if (settled < 0 && Math.abs(s[ParachuteMath.VY] + ParachuteMath.SINK) < 0.02) settled = t;
		}
		ok(v0 < -3.0, "1. fell fast first " + v0);
		ok(maxPull <= ParachuteMath.MAX_PULL + 1e-9 && maxPull > ParachuteMath.MAX_PULL - 0.01, "1. pull against free fall capped (opening shock): " + maxPull);
		ok(settled > 20 && settled < 90, "1. settles to the canopy's sink in 1-4.5 s: tick " + settled);
		ok(ParachuteMath.open(ParachuteMath.BAG_TICKS) == 0 && ParachuteMath.open(ParachuteMath.DEPLOY_TICKS) == 1 && ParachuteMath.open(12) > 0.6 && ParachuteMath.open(12) < 0.8,
				"1. opening curve: nothing while the bag goes up, bites quickly, full at DEPLOY_TICKS");
		// 1b. braked soon (a jump from a low helicopter is survivable), from a terminal-speed fall still spread out
		double l10 = lost(10), l20 = lost(20), l100 = lost(100);
		ok(l10 < 10.5 && l20 < 13.5 && l100 < 36 && l20 > 6, "1b. blocks fallen after the pull until the sink is safe: " + l10 + " / " + l20 + " / " + l100);
		// 2. steady glide along the heading (yaw 0: +z)
		double[] g = steady();
		ok(Math.abs(g[ParachuteMath.VY] + ParachuteMath.SINK) < 0.005 && Math.abs(g[ParachuteMath.VZ] - ParachuteMath.GLIDE) < 0.005
				&& Math.abs(g[ParachuteMath.VX]) < 0.005, "2. steady: sink 0.2, glide 0.3 along the heading " + g[ParachuteMath.VY] + " " + g[ParachuteMath.VZ]);
		// 3. dive / brake
		double[] w = steady(); for (int t = 0; t < 80; t++) ParachuteMath.step(w, 1, 0, false, 200 + t);
		double[] b = steady(); for (int t = 0; t < 80; t++) ParachuteMath.step(b, -1, 0, false, 200 + t);
		ok(-w[ParachuteMath.VY] > 0.25 && horiz(w) > 0.38 && -b[ParachuteMath.VY] < 0.17 && horiz(b) < 0.16, "3. W dives, S brakes");
		// 4. A turns left (MC yaw goes down), the canopy banks left (+), a turn sinks faster
		double[] l = steady(); for (int t = 0; t < 60; t++) ParachuteMath.step(l, 0, 1, false, 200 + t);
		ok(l[ParachuteMath.YAW_RATE] < -3.5 && ParachuteMath.bank(l[ParachuteMath.YAW_RATE]) > 20, "4. A: left turn, bank left " + l[ParachuteMath.YAW_RATE]);
		ok(-l[ParachuteMath.VY] > ParachuteMath.SINK + 0.05 && -l[ParachuteMath.VY] <= ParachuteMath.SINK + ParachuteMath.TURN_SINK + 0.01, "4. a turn sinks faster");
		double[] r = steady(); for (int t = 0; t < 60; t++) ParachuteMath.step(r, 0, -1, false, 200 + t);
		ok(r[ParachuteMath.YAW_RATE] > 3.5 && ParachuteMath.bank(r[ParachuteMath.YAW_RATE]) < -20, "4. D: right turn, bank right");
		// 5. flare: nearly no sink for about a second, then a stall if held
		double[] f = steady(); double minSink = 9; int low = 0;
		for (int t = 0; t < 40; t++) { ParachuteMath.step(f, 0, 0, true, 300 + t); double sk = -f[ParachuteMath.VY]; minSink = Math.min(minSink, sk); if (sk < 0.1) low++; }
		ok(minSink < 0.08 && low >= 6 && low <= 25, "5. flare: sink to " + minSink + ", low for " + low + " ticks");
		ok(-f[ParachuteMath.VY] > 0.25, "5. held too long: stall " + -f[ParachuteMath.VY]);
		for (int t = 0; t < 120; t++) ParachuteMath.step(f, 0, 0, false, 400 + t);
		ok(f[ParachuteMath.FLARE] > 0.99, "5. flare energy comes back");
		// 6. landing damage: canopy flight is safe, an unopened fall is not
		ok(ParachuteMath.landingDamage(ParachuteMath.SINK) == 0 && ParachuteMath.landingDamage(ParachuteMath.STALL_SINK) == 0
				&& ParachuteMath.landingDamage(ParachuteMath.SINK + ParachuteMath.TURN_SINK + 0.07) == 0 && ParachuteMath.landingDamage(1.0) > 10,
				"6. landing damage only for a hard touchdown");
		// 7. never hovering: every input but a flare sinks at least MIN_SINK
		for (double fw : new double[] {-1, 0, 1}) for (double st : new double[] {-1, 0, 1}) {
			double[] h = steady(); for (int t = 0; t < 80; t++) ParachuteMath.step(h, fw, st, false, 200 + t);
			ok(-h[ParachuteMath.VY] >= ParachuteMath.MIN_SINK, "7. sinks with fw " + fw + " st " + st);
		}
		// 8. shape: smooth through the pull, inflation, flight and collapse
		double worst = 0, worstAt = -1;
		double[][] prev = null;
		for (double t = 0; t <= 60; t += 0.25) {
			double[][] p = pts(t, t, 0, 0, 0);
			if (prev != null && prev.length == p.length) for (int k = 0; k < p.length; k++) { double d = dist(p[k], prev[k]); if (d > worst) { worst = d; worstAt = t; } }
			prev = p;
		}
		ok(worst <= JUMP, "8. opening and flight smooth: largest step in a quarter tick " + worst + " at " + worstAt);
		prev = null; worst = 0;
		for (double c = 0; c <= 1.0; c += 1.0 / (32 * 4)) {
			double[][] p = pts(80, 80 + c * 32, c, 0, 0);
			if (prev != null) for (int k = 0; k < p.length; k++) worst = Math.max(worst, dist(p[k], prev[k]));
			prev = p;
		}
		ok(worst <= JUMP, "8. collapse smooth: largest step in a quarter tick " + worst);
		// the canopy appears out of the bag, not elsewhere
		double[] bag = ParachuteShape.bag(ParachuteShape.INFLATE_FROM);
		double[] mid = ParachuteShape.cell(ParachuteShape.CELLS / 2, ParachuteShape.INFLATE_FROM, 0, 0);
		ok(bag != null && Math.hypot(bag[1] - mid[1], bag[2] - mid[2]) < 1.2, "8. cells start at the bag");
		ok(ParachuteShape.bag(ParachuteShape.BAG_TICKS) == null, "8. bag gone once the canopy is out");
		// 9. symmetric; full open: the arc and touching cells
		for (int i = 0; i < ParachuteShape.CELLS; i++) {
			double[] c1 = ParachuteShape.cell(i, 40, 0, 0), c2 = ParachuteShape.cell(ParachuteShape.CELLS - 1 - i, 40, 0, 0);
			ok(Math.abs(c1[0] + c2[0]) < 1e-9 && Math.abs(c1[1] - c2[1]) < 1e-9 && Math.abs(c1[3] + c2[3]) < 1e-9, "9. symmetric cell " + i);
		}
		double[] outer = ParachuteShape.cell(ParachuteShape.CELLS - 1, 40, 0, 0);
		ok(Math.abs(outer[3] - ParachuteShape.ARC) < 1e-6, "9. open arc to " + ParachuteShape.ARC + " deg");
		double gap = 0;
		for (int i = 0; i + 1 < ParachuteShape.CELLS; i++) {
			double[] c1 = ParachuteShape.cell(i, 40, 0, 0), c2 = ParachuteShape.cell(i + 1, 40, 0, 0);
			gap = Math.max(gap, dist(ParachuteShape.point(c1, 1, 0.3, true, 0), ParachuteShape.point(c2, -1, 0.3, true, 0)));
		}
		ok(gap < 0.12, "9. neighbouring cells touch: largest gap " + gap);
		// 10. fills from the middle out, overshoot small, breathing small
		double half = (ParachuteShape.INFLATE_FROM + ParachuteShape.FULL_TICKS) / 2;
		ok(ParachuteShape.fill(ParachuteShape.CELLS / 2, half) > ParachuteShape.fill(0, half) + 0.2, "10. the middle fills first");
		double maxFill = 0; for (double t = 0; t < 40; t += 0.25) for (int i = 0; i < ParachuteShape.CELLS; i++) maxFill = Math.max(maxFill, ParachuteShape.fill(i, t));
		ok(maxFill > 1.02 && maxFill < 1.1, "10. a small overshoot as it snaps open " + maxFill);
		double wmin = 9, wmax = 0; for (double t = 40; t < 200; t += 0.5) { double wd = ParachuteShape.cell(4, 40, t, 0)[ParachuteShape.WIDTH]; wmin = Math.min(wmin, wd); wmax = Math.max(wmax, wd); }
		ok(wmax / wmin - 1 < 0.03 && wmax / wmin - 1 > 0.005, "10. breathing: " + (wmax / wmin - 1));
		// 11. collapse: landed, a sheet lying flat on the ground in front of the jumper (not a wall of ribs standing up)
		double hi = -9, lo = 9, zsum = 0, zmin = 9, xmin = 9, xmax = -9; double[][] down = pts(80, 120, 1.0, 0, 0);
		for (double[] p : down) { hi = Math.max(hi, p[1]); lo = Math.min(lo, p[1]); zsum += p[2]; zmin = Math.min(zmin, p[2]); xmin = Math.min(xmin, p[0]); xmax = Math.max(xmax, p[0]); }
		ok(lo >= -ParachuteShape.SHOULDER && hi < -ParachuteShape.SHOULDER + 0.3, "11. lying flat on the ground: " + lo + ".." + hi);
		ok(zsum / down.length > 1.5 && zmin > 0.8 && xmax - xmin > 3.5, "11. spread out in front of the jumper: forward " + zsum / down.length + ", nearest " + zmin + ", wide " + (xmax - xmin));
		// on the way down it has tipped forward, still off the ground
		double[][] tip = pts(80, 100, 0.45, 0, 0); double midHi = -9, midZ = 0;
		for (double[] p : tip) { midHi = Math.max(midHi, p[1]); midZ += p[2]; }
		ok(midHi > 0.5 && midZ / tip.length > 1.5, "11. tipping forward on the way down: top " + midHi + ", forward " + midZ / mid.length);
		// 12. lines about LINE long when open
		double lmin = 9, lmax = 0;
		for (int i = 0; i < ParachuteShape.CELLS; i++) { double[] c = ParachuteShape.cell(i, 40, 0, 0); double[] p = ParachuteShape.point(c, 0, 0.38, false, 0);
			double[] rs = ParachuteShape.riser(p[0] >= 0 ? 1 : -1); double d = dist(p, rs); lmin = Math.min(lmin, d); lmax = Math.max(lmax, d); }
		ok(lmin > ParachuteShape.LINE - 0.6 && lmax < ParachuteShape.LINE + 0.6, "12. lines " + lmin + ".." + lmax);
		// 13. bank: + leans the canopy to +x (the left); pitch: + the top forward and the nose down
		double[] top = ParachuteShape.frame(new double[] {0, ParachuteShape.LINE, 0}, 0, 20);
		ok(top[0] > 1.0, "13. bank + leans to +x (left)");
		double[] fwd = ParachuteShape.frame(new double[] {0, ParachuteShape.LINE, 0}, 10, 0), nose = ParachuteShape.frame(new double[] {0, 0, 1}, 10, 0);
		ok(fwd[2] > 0.5 && nose[1] < -0.1, "13. pitch +: the top forward, the nose down");
		// 14. nothing NaN
		boolean finite = true;
		for (double t = 0; t < 40; t += 0.5) for (double c = 0; c <= 1; c += 0.1) for (double[] p : pts(t, t, c, 8, -25)) for (double v : p) finite &= Double.isFinite(v);
		ok(finite, "14. finite everywhere");
		System.out.println("HARNESS fails=" + fails);
	}
}
"""

MUTATIONS = [
    ("opening shock not capped", ("parachute/ParachuteMath.java", "if (e > MAX_PULL) {", "if (false) {")),
    ("no opening drag (slow to brake)", ("parachute/ParachuteMath.java", "double follow = Math.min(FOLLOW_MAX, FOLLOW + OPEN_DRAG * Math.max(0.0, miss - DRAG_FROM));", "double follow = FOLLOW;")),
    ("opening eases in (slow to bite)", ("parachute/ParachuteMath.java", "return 1.0 - (1.0 - p) * (1.0 - p);", "return p * p * (3.0 - 2.0 * p);")),
    ("flare never runs out", ("parachute/ParachuteMath.java", "s[FLARE] = Math.max(0.0, s[FLARE] - FLARE_SPEND);", "s[FLARE] = 1.0;")),
    ("turn does not sink", ("parachute/ParachuteMath.java", "sink += TURN_SINK * Math.min(1.0, Math.abs(s[YAW_RATE]) / TURN_MAX);", "")),
    ("bank the wrong way", ("parachute/ParachuteMath.java", "return clamp(-yawRate * 7.0, -32.0, 32.0);", "return clamp(yawRate * 7.0, -32.0, 32.0);")),
    ("hovering allowed", ("parachute/ParachuteMath.java", "sink = Math.max(sink, MIN_SINK);", "sink = Math.max(sink, 0.0) * 0.1;")),
    ("all cells fill at once", ("parachute/ParachuteShape.java", "public static final double OUTWARD = 0.35;", "public static final double OUTWARD = 0.0;")),
    ("pops open (no easing)", ("parachute/ParachuteShape.java", "double c1 = 0.9, c3 = c1 + 1.0, t = q - 1.0;\n\t\treturn q <= 0 ? 0.0 : 1.0 + c3 * t * t * t + c1 * t * t;",
                               "return q <= 0 ? 0.0 : 1.0;")),
    ("pitch the wrong way", ("parachute/ParachuteShape.java", "double y = p[1] * ca - p[2] * sa, z = p[1] * sa + p[2] * ca;",
                             "double y = p[1] * ca + p[2] * sa, z = -p[1] * sa + p[2] * ca;")),
    ("collapse never tips", ("parachute/ParachuteShape.java", "return 75.0 * smooth(clamp(collapse / 0.7, 0.0, 1.0));", "return 0.0;")),
    ("landed canopy never lies down", ("parachute/ParachuteShape.java", "return smooth(clamp((collapse - 0.25) / 0.75, 0.0, 1.0));", "return 0.0;")),
    ("lies on the jumper", ("parachute/ParachuteShape.java", "public static final double FLAT_HALF = 1.9, FLAT_Z = 2.6;", "public static final double FLAT_HALF = 1.9, FLAT_Z = 0.0;")),
    ("cells apart", ("parachute/ParachuteShape.java", "* spread * (0.42 + 0.58 * Math.min(1.0, e)) * 1.03;", "* spread * (0.42 + 0.58 * Math.min(1.0, e)) * 0.85;")),
]


# The demo page's port (build_parachute_demo.SHAPE_JS) against the real classes: the same sampled flight and shape,
# number for number - the web page shows what the game draws and flies.
SAMPLE = r"""
package com.yourname.radaraddon.parachute;

public final class ChuteSample {
	static final StringBuilder out = new StringBuilder();
	static void put(String tag, double... v) { out.append(tag); for (double x : v) out.append(' ').append(x); out.append('\n'); }
	public static void main(String[] a) {
		double vy = 0; for (int t = 0; t < 30; t++) vy = (vy - 0.08) * 0.98;
		double[] s = ParachuteMath.start(0.2, vy, -0.1, 33.0);
		double[] fw = {0, 1, -1}, sw = {0, 1, -1, 0.5};
		for (int t = 1; t <= 400; t++) { ParachuteMath.step(s, fw[(t / 37) % 3], sw[(t / 53) % 4], t % 90 > 75, t); put("s" + t, s); }
		for (double t = -1; t <= 30; t += 0.75) put("open", t, ParachuteMath.open(t));
		for (double k = 0; k <= 1.2; k += 0.05) put("dmg", k, ParachuteMath.landingDamage(k));
		for (double r = -6; r <= 6; r += 0.5) put("bank", r, ParachuteMath.bank(r), ParachuteMath.wrap(r * 97));
		double[] ds = {0, 1.5, 3, 4, 5.5, 7, 10, 13.25, 18, 22, 30, 60}, cs = {0, 0.3, 0.6, 1}, sp = {-1, -0.5, 0, 1}, xs = {0, 0.1, 0.5, 1};
		double[][] pb = {{0, 0}, {8, 20}, {-12, -25}};
		for (int di = 0; di < ds.length; di++) for (int ci = 0; ci < cs.length; ci++) {
			double d = ds[di], c = cs[ci], time = d * 1.7 + c * 9;
			double[] b = ParachuteShape.bag(d);
			put("bag" + di, b == null ? new double[] {-999} : b);
			put("cp" + ci, ParachuteShape.collapsePitch(c), ParachuteShape.drape(c));
			for (int i = 0; i < ParachuteShape.CELLS; i++) {
				double[] cl = ParachuteShape.cell(i, d, time, c);
				put("cell" + i, cl);
				put("fill" + i, ParachuteShape.fill(i, d));
				for (double q : sp) for (double x : xs) for (int top = 0; top < 2; top++) for (double[] f : pb)
					put("p", ParachuteShape.place(cl, q, x, top == 1, time, f[0], f[1], c, ParachuteShape.drape(c)));
			}
		}
		put("riser", ParachuteShape.riser(-1)); put("riser", ParachuteShape.riser(1));
		System.out.print(out);
	}
}
"""
SAMPLE_JS = r"""
const out = [];
const put = (tag, v) => out.push(tag + v.map(x => ' ' + x).join(''));
let vy = 0; for (let t = 0; t < 30; t++) vy = (vy - 0.08) * 0.98;
const s = PM.start(0.2, vy, -0.1, 33.0), fw = [0, 1, -1], sw = [0, 1, -1, 0.5];
for (let t = 1; t <= 400; t++) { PM.step(s, fw[Math.floor(t / 37) % 3], sw[Math.floor(t / 53) % 4], t % 90 > 75, t); put('s' + t, s); }
for (let t = -1; t <= 30; t += 0.75) put('open', [t, PM.open(t)]);
for (let k = 0; k <= 1.2; k += 0.05) put('dmg', [k, PM.landingDamage(k)]);
for (let r = -6; r <= 6; r += 0.5) put('bank', [r, PM.bank(r), PM.wrap(r * 97)]);
const ds = [0, 1.5, 3, 4, 5.5, 7, 10, 13.25, 18, 22, 30, 60], cs = [0, 0.3, 0.6, 1], sp = [-1, -0.5, 0, 1], xs = [0, 0.1, 0.5, 1], pb = [[0, 0], [8, 20], [-12, -25]];
ds.forEach((d, di) => cs.forEach((c, ci) => {
  const time = d * 1.7 + c * 9, b = PS.bag(d);
  put('bag' + di, b === null ? [-999] : b);
  put('cp' + ci, [PS.collapsePitch(c), PS.drape(c)]);
  for (let i = 0; i < PS.CELLS; i++) {
    const cl = PS.cell(i, d, time, c);
    put('cell' + i, cl); put('fill' + i, [PS.fill(i, d)]);
    for (const q of sp) for (const x of xs) for (let top = 0; top < 2; top++) for (const f of pb)
      put('p', PS.place(cl, q, x, top === 1, time, f[0], f[1], c, PS.drape(c)));
  }
}));
put('riser', PS.riser(-1)); put('riser', PS.riser(1));
process.stdout.write(out.join('\n') + '\n');
"""


def run_js(shape_js):
    node = shutil.which("node")
    if not node:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        f = Path(tmp) / "sample.js"
        f.write_text(shape_js + SAMPLE_JS, encoding="utf-8")
        return subprocess.run([node, str(f)], capture_output=True, text=True, timeout=120).stdout


def compare(java_out, js_out):
    """None when the two agree number for number (1e-9), else the first difference."""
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


def run(srcs, main="ChuteHarness"):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in dict(srcs, **{"parachute/ChuteHarness.java": HARNESS, "parachute/ChuteSample.java": SAMPLE}).items():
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
for line in res.splitlines()[:20]:
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line)
check("HARNESS fails=0" in res, "flight and shape on the real ParachuteMath / ParachuteShape")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    out = run(dict(SRC, **{rel: SRC[rel].replace(old, new, 1)})) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))
sys.path.insert(0, str(ROOT / "tools/ai"))
from build_parachute_demo import SHAPE_JS  # noqa: E402
js = run_js(SHAPE_JS)
if js is None:
    print("SKIP: no node (demo port not compared)")
else:
    diff = compare(run(SRC, "ChuteSample") or "", js)
    check(diff is None, f"24. the demo's JS port flies and draws as the Java classes: {diff}")
    drifted = run_js(SHAPE_JS.replace("GLIDE = 0.30,", "GLIDE = 0.31,", 1))
    check(compare(run(SRC, "ChuteSample") or "", drifted or "") is not None, "24. the comparison catches a drifted port")


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


def body(text, head):
    i = text.index(head)
    return text[i:text.index("\n\t}\n", i)]


for rel in ("parachute/ParachuteMath.java", "parachute/ParachuteShape.java"):
    check("import " not in SRC[rel], f"{rel} is pure")
NEW = {n: rd(p) for n, p in (("ParachuteMath", "parachute/ParachuteMath.java"), ("ParachuteShape", "parachute/ParachuteShape.java"),
                             ("ParachuteEntity", "parachute/ParachuteEntity.java"), ("ParachuteItem", "parachute/ParachuteItem.java"),
                             ("ParachuteRegistry", "parachute/ParachuteRegistry.java"), ("ParachuteEvents", "parachute/ParachuteEvents.java"),
                             ("ParachuteRenderer", "client/ParachuteRenderer.java"), ("ParachuteClientSetup", "client/ParachuteClientSetup.java"),
                             ("ParachuteClientInput", "client/ParachuteClientInput.java"), ("ParachutePose", "client/ParachutePose.java"))}
for name, src in NEW.items():
    decl = re.findall(r"^\s*(?:public |private |protected |static |final |abstract )*(?:class|record|enum|interface) \w+", src, re.M)
    check(len(decl) == 1 and ("class " + name) in decl[0], f"15. {name}: one top-level class")
common = "".join(NEW[n] for n in ("ParachuteMath", "ParachuteShape", "ParachuteEntity", "ParachuteItem", "ParachuteRegistry", "ParachuteEvents"))
check("net.minecraft.client" not in common, "15. common classes carry no client classes")
check("SimpleChannel" not in common and "registerMessage" not in common and "PacketDistributor" not in common,
      "15. no packets of our own (vanilla's vehicle moves and entity tracking)")
E = NEW["ParachuteEntity"]
check("setNoGravity(true);" in E and "public boolean shouldRiderSit() {\n\t\treturn false;" in E, "16. no vanilla gravity (no floating-vehicle kick); hanging, not sitting")
check("return rider instanceof Player p ? p.isLocalPlayer() : !level().isClientSide();" in E
      and "if (isControlledByLocalInstance() && getControllingPassenger() != null) {\n\t\t\t\tfly();" in E,
      "16. flown by the rider's own client (vanilla sends the vehicle moves), the server sims only a riderless canopy")
check("ParachuteMath.step(flight, fwd, strafe, jump, age);" in body(E, "private void fly() {") and "move(MoverType.SELF, v);" in body(E, "private void fly() {"),
      "16. the flight is ParachuteMath")
fl = body(E, "private void fly() {")
check("Vec3 v = rider != null ? rider.getDeltaMovement() : getDeltaMovement();" in fl and "k = d > SNAP_MAX ? SNAP_MAX / d : 1.0;" in fl
      and "setPos(getX() + dx * k, getY() + dy * k, getZ() + dz * k);" in fl and "setOldPosAndRot();" in fl
      and fl.index("setPos(getX() + dx * k") < fl.index("flight = ParachuteMath.start(") and "SNAP_MAX = 6.0;" in E,
      "16. opens from the jumper as their client has them (a server's player has no real speed and lags a fast fall), within vanilla's 10-block vehicle move")
sf = body(E, "private void serverFlying() {")
check("onGroundProbe() || stillMoves >= STILL_LANDED || isInWater() || isInLava()" in sf and "land((Player) rider);" in sf and "setState(CUT);" in sf, "17. server: lands on ground / water / lava; rider gone = cut away")
check("!level().noCollision(this, getBoundingBox().move(0.0, -GROUND_PROBE, 0.0))" in body(E, "private boolean onGroundProbe() {"),
      "17. server ground is probed (onGround is not kept for a client-moved vehicle)")
mv = body(E, "public void move(MoverType type, Vec3 delta) {")
check("type == MoverType.PLAYER && !level().isClientSide()" in mv and "moveSink = Math.max(moveSink, -delta.y);" in mv and "super.move(type, delta);" in mv
      and "sink0 = moveSink;" in sf and "yo - getY()" not in E and "stillMoves = delta.lengthSqr() < 1.0E-6 ? stillMoves + 1 : 0;" in mv
      and "stillMoves >= STILL_LANDED" in sf,
      "17. touchdown sink from the client's moves as the server applies them (they land before the tick: yo - getY() reads 0); a client stopped on a VS deck has landed")
ld = body(E, "private void land(Player rider) {")
check(ld.find("setState(LANDED);") < ld.find("ejectPassengers();") and "rider.resetFallDistance();" in ld
      and "ParachuteMath.landingDamage(sink)" in ld, "17. landed before the eject (the dismount guard lets it go), fall reset, hard landings hurt")
check("public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {\n\t\treturn false;" in E and "resetFallDistance();" in body(E, "public void tick() {"),
      "17. the parachute's own fall is never handed to the rider")
check("public void lerpTo(" in E and "lerp();" in E, "17. others interpolate the tracked moves")
check("return getBoundingBox().inflate(5.0, 1.0, 5.0).expandTowards(0.0, 7.0, 0.0);" in E, "17. not culled by the jumper's box")
EV = NEW["ParachuteEvents"]
check("event.getLevel().isClientSide() || !event.isDismounting()" in EV and "!p.isAlive() || p.isRemoved() || !p.isShiftKeyDown()" in EV
      and "chute.state() != ParachuteEntity.FLYING" in EV and "if (!chute.cutAway(event.getLevel().getGameTime())) {\n\t\t\tevent.setCanceled(true);" in EV,
      "18. sneak cuts away only after CUT_HOLD; landing, death and leaving dismount freely")
IT = NEW["ParachuteItem"]
check("return !p.onGround() && !p.isPassenger() && !p.isInWater()" in IT and "ParachuteEntity.deploy(level, player, getColor(stack));" in IT
      and "if (!level.isClientSide()) {" in body(IT, "public InteractionResultHolder<ItemStack> use(") and "implements DyeableLeatherItem" in IT,
      "19. used in the air (server spawns, dyeable)")
RR = NEW["ParachuteRenderer"]
check("ParachuteShape.cell(i, deploy, time, collapse)" in RR and "ParachuteShape.place(cell, s, x, top, time, pitch, bank, collapse, drape)" in RR
      and "double drape = landed ? ParachuteShape.drape(collapse) : 0.0;" in RR
      and "e.deployTicks(pt)" in RR and "e.collapse(pt)" in RR and "e.bank(pt)" in RR and "Mth.rotLerp(pt, e.yRotO, e.getYRot())" in RR,
      "20. renderer: the shared shape, everything interpolated with the partial tick")
check("double[] c = top ? cross(ds, dk) : cross(dk, ds);" in RR, "20. smooth normals from the surface")
MX = json.loads((RES / "mixins.radaraddon.json").read_text(encoding="utf-8"))
check("client.MixinHumanoidModelParachute" in MX["client"] and "ParachutePose.apply(" in rd("mixin/client/MixinHumanoidModelParachute.java")
      and '@At("TAIL")' in rd("mixin/client/MixinHumanoidModelParachute.java"), "21. hanging pose after vanilla's (client mixin)")
REG = NEW["ParachuteRegistry"]
check('ITEMS.register("parachute"' in REG and 'ENTITIES.register("parachute"' in REG and "com.yourname.radaraddon.parachute.ParachuteRegistry.register(bus);" in rd("RadarAddonMod.java"),
      "22. new ids only, registered")
for m in ("textures/entity/parachute_canopy.png", "textures/item/parachute.png", "textures/item/parachute_straps.png", "models/item/parachute.json"):
    check((RES / "assets/radaraddon" / m).exists(), "22. asset " + m)
check((RES / "data/radaraddon/recipes/parachute.json").exists(), "22. recipe")
for lang in ("en_us", "zh_cn"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    check(all(k in d for k in ("item.radaraddon.parachute", "item.radaraddon.parachute.tip1", "item.radaraddon.parachute.tip2", "entity.radaraddon.parachute")),
          f"22. {lang}")
cv = Image.open(RES / "assets/radaraddon/textures/entity/parachute_canopy.png").convert("RGB")
lum = [sum(cv.getpixel((x, y))) / 3 for x in range(32) for y in range(64)]
check(cv.size == (64, 64) and min(lum) > 180 and max(lum) - min(lum) < 60, "23. canopy fabric: light, low contrast (the dye shows; not noisy)")
check(cv.getpixel((61, 61)) == cv.getpixel((62, 62)) and sum(cv.getpixel((61, 61))) > 700, "23. plain corner for lines / bag")
print(f"test_parachute: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
