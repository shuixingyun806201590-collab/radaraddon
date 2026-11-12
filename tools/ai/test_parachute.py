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
SRC = {k: (J / k).read_text(encoding="utf-8") for k in ("parachute/ParachuteMath.java", "parachute/ParachuteShape.java", "parachute/RoundShape.java")}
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
	static final double RGROUND = -ParachuteShape.SHOULDER + 0.03;
	/** Sampled points of the round canopy as drawn (landed: draped onto RGROUND). */
	static double[][] rpts(double deploy, double time, double collapse, double pitch, double bank) {
		java.util.List<double[]> out = new java.util.ArrayList<>();
		if (deploy >= RoundShape.INFLATE_FROM) for (int g : new int[] {0, 3, 7, 12, 18, 23}) for (double u : new double[] {0, 0.5, 1})
			for (double sv : new double[] {0, 0.25, 0.5, 0.75, 1}) for (boolean outer : new boolean[] {true, false})
				out.add(RoundShape.place(g, u, sv, outer, deploy, time, pitch, bank, collapse, RoundShape.drape(collapse), RGROUND));
		return out.toArray(new double[0][]);
	}
	static double rr(double[] p) { return Math.hypot(p[0], p[2]); }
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
		// ---- R. the round paratrooper canopy (PC-2) and the cargo canopy ----
		double[] rs = fall(20); for (int t = 1; t <= 150; t++) ParachuteMath.stepRound(rs, 0, 0, t);
		ok(Math.abs(rs[ParachuteMath.VY] + ParachuteMath.ROUND_SINK) < 0.01 && Math.abs(horiz(rs) - ParachuteMath.ROUND_DRIFT) < 0.01 && horiz(rs) < 0.1,
				"R1. round: sinks about 5 blocks a second, drifts a little: " + rs[ParachuteMath.VY] + " / " + horiz(rs));
		double[] rw = rs.clone(); for (int t = 0; t < 80; t++) ParachuteMath.stepRound(rw, 1, 0, 200 + t);
		double[] rb = rs.clone(); for (int t = 0; t < 80; t++) ParachuteMath.stepRound(rb, -1, 0, 200 + t);
		ok(horiz(rw) > 0.12 && horiz(rb) < 0.02, "R2. round: front risers slip it forward, rear ones hold it: " + horiz(rw) + " / " + horiz(rb));
		double[] ra = rs.clone(); for (int t = 0; t < 60; t++) ParachuteMath.stepRound(ra, 0, 1, 200 + t);
		ok(ra[ParachuteMath.YAW_RATE] < -1.4 && ra[ParachuteMath.YAW_RATE] > -1.7 && -ra[ParachuteMath.VY] > ParachuteMath.ROUND_SINK + 0.01
				&& -ra[ParachuteMath.VY] < ParachuteMath.ROUND_SINK + ParachuteMath.ROUND_TURN_SINK + 0.006, "R3. round: A turns left slowly and sinks a little more " + ra[ParachuteMath.YAW_RATE]);
		ok(ParachuteMath.landingDamage(ParachuteMath.ROUND_SINK + ParachuteMath.ROUND_TURN_SINK) == 0 && ParachuteMath.landingDamage(ParachuteMath.CARGO_SINK) == 0,
				"R4. a round canopy lands safely");
		double[] ro = fall(20); double ry = 0; int rt = 0;
		for (int t = 1; t <= 200; t++) { ParachuteMath.stepRound(ro, 0, 0, t); ry -= ro[ParachuteMath.VY]; if (-ro[ParachuteMath.VY] < ParachuteMath.HARD_LANDING) { rt = t; break; } }
		ok(rt > 0 && ry < 13.5, "R5. round opens as quickly as the paraglider: " + ry + " blocks");
		double[] cg = ParachuteMath.start(0.45, 0.05, 0.0, 0.0), freeC = cg.clone();
		ParachuteMath.stepCargo(cg, -3);
		ok(Math.abs(cg[ParachuteMath.VY] - (freeC[ParachuteMath.VY] - 0.08) * 0.98) < 1e-12 && Math.abs(cg[ParachuteMath.VX] - 0.45 * 0.98) < 1e-12,
				"R6. cargo: free fall until the static line pulls");
		for (int t = 0; t < 140; t++) ParachuteMath.stepCargo(cg, t);
		ok(Math.abs(cg[ParachuteMath.VY] + ParachuteMath.CARGO_SINK) < 0.01 && horiz(cg) < 0.01, "R6. cargo: then straight down at CARGO_SINK " + cg[ParachuteMath.VY] + " / " + horiz(cg));
		// shape: smooth through the pull, streamer, inflation, descent and collapse
		double rworst = 0, rwAt = -1; double[][] rprev = null;
		for (double t = 0; t <= 60; t += 0.25) {
			double[][] q = rpts(t, t, 0, 0, 0);
			if (rprev != null && rprev.length == q.length) for (int k = 0; k < q.length; k++) { double d = dist(q[k], rprev[k]); if (d > rworst) { rworst = d; rwAt = t; } }
			rprev = q;
		}
		ok(rworst <= JUMP, "R7. round opening smooth: largest step in a quarter tick " + rworst + " at " + rwAt);
		rprev = null; rworst = 0;
		for (double c = 0; c <= 1.0; c += 1.0 / (32 * 4)) {
			double[][] q = rpts(80, 80 + c * 32, c, 0, 0);
			if (rprev != null) for (int k = 0; k < q.length; k++) rworst = Math.max(rworst, dist(q[k], rprev[k]));
			rprev = q;
		}
		ok(rworst <= JUMP, "R7. round collapse smooth: " + rworst);
		double[] rbag = RoundShape.bag(RoundShape.INFLATE_FROM), rapex = RoundShape.point(0, 0.5, 0, true, RoundShape.INFLATE_FROM, 0, 0);
		ok(rbag != null && dist(new double[] {rbag[0], rbag[1], rbag[2]}, rapex) < 0.6, "R7. the canopy comes out of the bag");
		// open: the dimensions, an open vent, lines about LINE long, the skirt round
		double[] seam = RoundShape.point(0, 0, 1, true, 60, 0, 0), apex = RoundShape.point(0, 0.5, 0, true, 60, 0, 0);
		ok(Math.abs(rr(seam) - RoundShape.SKIRT_R) < 0.15 && Math.abs(apex[1] - RoundShape.SKIRT_Y - RoundShape.CROWN) < 0.2 && rr(apex) > 0.3,
				"R8. open: skirt radius " + rr(seam) + ", crown " + (apex[1] - RoundShape.SKIRT_Y) + ", vent " + rr(apex));
		double wide = 0, wideY = 0; for (double sv = 0; sv <= 1; sv += 0.05) { double[] q = RoundShape.point(0, 0, sv, true, 60, 0, 0); if (rr(q) > wide) { wide = rr(q); wideY = q[1]; } }
		ok(wide > rr(seam) + 0.2 && wideY > seam[1] + 0.4 && (apex[1] - seam[1]) / (2 * wide) > 0.32 && (apex[1] - seam[1]) / (2 * wide) < 0.45,
				"R8. a flat lens, widest above the mouth, the skirt drawn in under it (the reference photos): widest " + wide + " at " + wideY + ", height / width " + (apex[1] - seam[1]) / (2 * wide));
		double lmn = 9, lmx = 0, smn = 9, smx = 0;
		for (int gi = 0; gi < RoundShape.GORES; gi++) {
			int[] q = RoundShape.riserOf(gi); double[] sp = RoundShape.point(gi, 0, 1, false, 60, 0, 0), mid2 = RoundShape.point(gi, 0.5, 1, true, 60, 0, 0);
			double d = dist(sp, RoundShape.riser(q[0], q[1])); lmn = Math.min(lmn, d); lmx = Math.max(lmx, d);
			smn = Math.min(smn, rr(mid2)); smx = Math.max(smx, rr(mid2));
			ok(sp[0] * q[0] >= -1e-6 && sp[2] * q[1] >= -1e-6, "R8. gore " + gi + " lines run to the riser of its quarter");
		}
		ok(lmn > RoundShape.LINE - 0.5 && lmx < RoundShape.LINE + 0.5, "R8. lines " + lmn + ".." + lmx);
		ok(smx / smn < 1.05, "R8. the skirt is round: " + smx / smn);
		double gm = rr(RoundShape.point(5, 0.5, 0.7, true, 60, 0, 0)), gs = rr(RoundShape.point(5, 0, 0.7, true, 60, 0, 0));
		ok(gm > gs + 0.1, "R8. gores bulge between the seams " + gm + " / " + gs);
		// inflation: a streamer, the apex first (a mushroom), a small overshoot, breathing
		double[] st = RoundShape.point(0, 0.5, 0, true, RoundShape.FILL_FROM, 0, 0);
		double stMax = 0; for (double sv = 0; sv <= 1; sv += 0.1) stMax = Math.max(stMax, rr(RoundShape.point(0, 0.5, sv, true, RoundShape.FILL_FROM, 0, 0)));
		ok(st[1] > RoundShape.SKIRT_Y + RoundShape.CROWN + 1.0 && stMax < 0.6, "R9. out of the bag: a long thin streamer, apex at " + st[1]);
		double rhalf = RoundShape.FILL_FROM + 0.35 * (RoundShape.FULL_TICKS - RoundShape.FILL_FROM);
		double ap = RoundShape.fill(0.0, rhalf), sk = RoundShape.fill(1.0, rhalf);
		ok(ap > sk + 0.3, "R9. the apex fills first: " + ap + " / " + sk);
		double over = 0; for (double t = 0; t < 60; t += 0.25) over = Math.max(over, rr(RoundShape.point(2, 0.5, 1, true, t, 0, 0)) / rr(RoundShape.point(2, 0.5, 1, true, 60, 0, 0)));
		ok(over > 1.02 && over < 1.12, "R9. a small overshoot as the mouth snaps open: " + over);
		double bmn = 9, bmx = 0; for (double t = 0; t < 200; t += 0.5) { double r0 = rr(RoundShape.point(2, 0.5, 1, true, 60, t, 0)); bmn = Math.min(bmn, r0); bmx = Math.max(bmx, r0); }
		ok(bmx / bmn - 1 > 0.01 && bmx / bmn - 1 < 0.09, "R9. breathing: " + (bmx / bmn - 1));
		// collapse: tipped downwind on the way, then a sheet flat on the ground ahead
		double rhi = -9, rlo = 9, rz = 0, rzmin = 9, rxmin = 9, rxmax = -9; double[][] rdown = rpts(80, 120, 1.0, 0, 0);
		for (double[] q : rdown) { rhi = Math.max(rhi, q[1]); rlo = Math.min(rlo, q[1]); rz += q[2]; rzmin = Math.min(rzmin, q[2]); rxmin = Math.min(rxmin, q[0]); rxmax = Math.max(rxmax, q[0]); }
		ok(rlo >= RGROUND - 1e-9 && rhi < RGROUND + 0.35, "R10. landed round canopy lies flat: " + rlo + ".." + rhi);
		ok(rz / rdown.length > 1.5 && rzmin > 1.5 && rxmax - rxmin > 3.5, "R10. ahead of the jumper, spread out: " + rz / rdown.length + ", nearest " + rzmin + ", wide " + (rxmax - rxmin));
		double[][] rtip = rpts(80, 100, 0.4, 0, 0); double rtz = 0, rtHi = -9; for (double[] q : rtip) { rtz += q[2]; rtHi = Math.max(rtHi, q[1]); }
		ok(rtz / rtip.length > 1.5 && rtHi > 0.5, "R10. tipping downwind on the way down: forward " + rtz / rtip.length + ", top " + rtHi);
		double[] sw0 = RoundShape.swing(50, 0), sw1 = RoundShape.swing(50, 60);
		ok(sw0[0] == 0 && sw0[1] == 0 && Math.abs(sw1[0]) <= 5 && Math.abs(sw1[1]) <= 3.5, "R11. the load swings only once the canopy is open, a few degrees");
		boolean rfin = true;
		for (double t = 0; t < 40; t += 0.5) for (double c = 0; c <= 1; c += 0.1) for (double[] q : rpts(t, t, c, 6, -12)) for (double v : q) rfin &= Double.isFinite(v);
		ok(rfin, "R12. finite everywhere");
		clusterChecks();
		System.out.println("HARNESS fails=" + fails);
	}

	/** K. a heavy airdrop: a cluster of three canopies (PC-3). */
	static void clusterChecks() {
		// ---- K. a heavy airdrop: a cluster of three canopies (PC-3) ----
		double[] kc = ParachuteMath.start(0.3, 0.05, 0.0, 0.0); for (int t = -10; t < 140; t++) ParachuteMath.stepCluster(kc, t);
		ok(Math.abs(kc[ParachuteMath.VY] + ParachuteMath.CLUSTER_SINK) < 0.01 && horiz(kc) < 0.01 && ParachuteMath.landingDamage(ParachuteMath.CLUSTER_SINK) == 0,
				"K1. cluster: straight down at CLUSTER_SINK " + kc[ParachuteMath.VY]);
		// open: each canopy keeps to its own third round the axis (they never cut into each other), over time
		// open: each canopy keeps to its own third round the axis - pressed flat against a neighbour, never into it - over time
		boolean apart = true; String apartAt = ""; int pressed = 0;
		for (double t = 0; t < 200; t += 3) for (int k = 0; k < RoundShape.CLUSTER; k++) for (int g = 0; g < RoundShape.GORES; g += 2)
			for (double u : new double[] {0, 0.5}) for (double sv : new double[] {0, 0.5, 0.8, 1}) for (boolean o : new boolean[] {true, false}) {
				double[] q = RoundShape.clusterPlace(k, g, u, sv, o, 80, t, 0, 0, 0, 0, -1);
				double h = 2 * Math.PI * k / RoundShape.CLUSTER, along = q[0] * Math.sin(h) + q[2] * Math.cos(h), across = q[0] * Math.cos(h) - q[2] * Math.sin(h);
				double toBoundary = (Math.sqrt(3) * along - Math.abs(across)) / 2;
				if (toBoundary < 0.05) { apart = false; apartAt = k + "/" + g + "/" + sv + " @" + t + ": " + toBoundary; }
				if (toBoundary < 0.1) pressed++;
			}
		ok(apart, "K2. the three canopies never cut into each other (each in its own third): " + apartAt);
		ok(pressed > 20, "K2. ... yet close enough to press on each other (the pressed faces of the reference photos): " + pressed);
		double[] crown0 = RoundShape.clusterPlace(0, 0, 0.5, 0, true, 80, 0, 0, 0, 0, 0, -1);
		ok(crown0[1] > 11 && crown0[1] < 15 && crown0[2] > 2.5 && crown0[2] < 6, "K2. splayed a little outward, high on long lines: crown at " + crown0[1] + " / " + crown0[2]);
		// they open a little apart: the third behind the first half way through
		double kh = 20; double f0 = RoundShape.fill(1.0, RoundShape.clusterDeploy(0, kh)), f2 = RoundShape.fill(1.0, RoundShape.clusterDeploy(2, kh));
		ok(f0 > f2 + 0.15, "K3. they open a little apart: " + f0 + " / " + f2);
		// smooth through the pulls, the inflations and the collapse
		double kw = 0; double[][] kprev = null;
		for (double t = 0; t <= 60; t += 0.25) {
			java.util.List<double[]> q = new java.util.ArrayList<>();
			for (int k = 0; k < 3; k++) { if (RoundShape.clusterDeploy(k, t) < RoundShape.INFLATE_FROM) { for (int i = 0; i < 18; i++) q.add(new double[] {0, 0, 0}); continue; }
				for (int g : new int[] {0, 8, 16}) for (double sv : new double[] {0, 0.5, 1}) for (boolean o : new boolean[] {true, false}) q.add(RoundShape.clusterPlace(k, g, 0.5, sv, o, t, t, 0, 0, 0, 0, -1)); }
			double[][] qa = q.toArray(new double[0][]);
			if (kprev != null) for (int i = 0; i < qa.length; i++) if (!(kprev[i][0] == 0 && kprev[i][1] == 0 && kprev[i][2] == 0)) kw = Math.max(kw, dist(qa[i], kprev[i]));
			kprev = qa;
		}
		ok(kw <= JUMP, "K4. cluster opening smooth: " + kw);
		kw = 0; kprev = null;
		for (double c = 0; c <= 1.0; c += 1.0 / 128) {
			java.util.List<double[]> q = new java.util.ArrayList<>();
			for (int k = 0; k < 3; k++) for (int g : new int[] {0, 8, 16}) for (double sv : new double[] {0, 0.5, 1}) q.add(RoundShape.clusterPlace(k, g, 0.5, sv, true, 80, 80 + c * 32, 0, 0, c, RoundShape.drape(c), -0.97));
			double[][] qa = q.toArray(new double[0][]);
			if (kprev != null) for (int i = 0; i < qa.length; i++) kw = Math.max(kw, dist(qa[i], kprev[i]));
			kprev = qa;
		}
		ok(kw <= JUMP, "K4. cluster collapse smooth: " + kw);
		for (int k = 0; k < 3; k++) {
			double[] kb = RoundShape.clusterBag(k, RoundShape.clusterDeploy(-k, RoundShape.INFLATE_FROM), 0, 0, 0), kp = RoundShape.clusterPlace(k, 0, 0.5, 0, true, RoundShape.INFLATE_FROM + k * RoundShape.CLUSTER_STAGGER, 0, 0, 0, 0, 0, -1);
			ok(kb != null && dist(new double[] {kb[0], kb[1], kb[2]}, kp) < 0.8, "K4. canopy " + k + " comes out of its bag");
			double[] b0 = RoundShape.clusterBag(k, k * RoundShape.CLUSTER_STAGGER, 0, 0, 0);
			ok(b0 != null && Math.abs(b0[1] - 0.4) < 1e-9 && Math.abs(b0[0]) < 1e-9, "K4. bag " + k + " starts on the load");
		}
		// lines: each canopy's to its link about its line length, the riser extension to the confluence
		double kl = RoundShape.LINE * RoundShape.CLUSTER_SCALE, kmn = 99, kmx = 0;
		for (int k = 0; k < 3; k++) { double[] lk = RoundShape.clusterLink(k, 0, 0, 0, 0, -1.0E10);
			ok(Math.abs(dist(lk, new double[] {0, RoundShape.CONFLUENCE, 0}) - RoundShape.CLUSTER_EXT) < 1e-6, "K5. riser extension " + k);
			for (int g = 0; g < RoundShape.GORES; g += 3) { double d = dist(lk, RoundShape.clusterPlace(k, g, 0, 1, false, 80, 0, 0, 0, 0, 0, -1)); kmn = Math.min(kmn, d); kmx = Math.max(kmx, d); } }
		ok(kmn > kl - 0.5 && kmx < kl + 0.5, "K5. cluster lines " + kmn + ".." + kmx);
		// landed: three heaps, flat, each outward its own way, clear of the load
		boolean kflat = true, kclear = true; double[] mx = new double[3], mz = new double[3];
		for (int k = 0; k < 3; k++) { int n = 0;
			for (int g = 0; g < RoundShape.GORES; g += 2) for (double sv : new double[] {0, 0.5, 1}) for (boolean o : new boolean[] {true, false}) {
				double[] q = RoundShape.clusterPlace(k, g, 0.5, sv, o, 80, 120, 0, 0, 1.0, RoundShape.drape(1.0), -0.97);
				kflat &= q[1] >= -0.97 - 1e-9 && q[1] < -0.97 + 0.35; kclear &= Math.hypot(q[0], q[2]) > 1.3; mx[k] += q[0]; mz[k] += q[2]; n++; }
			mx[k] /= n; mz[k] /= n; }
		ok(kflat && kclear, "K6. landed: three heaps lying flat, clear of the load");
		boolean kdir = true; for (int k = 0; k < 3; k++) { double home = 2 * Math.PI * k / 3, ang = Math.atan2(mx[k], mz[k]); kdir &= Math.abs(Math.atan2(Math.sin(ang - home), Math.cos(ang - home))) < 0.3; }
		ok(kdir, "K6. each heap lies outward its own way");
		boolean kfin = true;
		for (double t = 0; t < 40; t += 0.5) for (double c = 0; c <= 1; c += 0.1) for (int k = 0; k < 3; k++) for (double v : RoundShape.clusterPlace(k, 5, 0.3, 0.6, true, t, t, 3, -4, c, RoundShape.drape(c), -0.97)) kfin &= Double.isFinite(v);
		ok(kfin, "K7. finite everywhere");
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
    ("round glides", ("parachute/ParachuteMath.java", "ROUND_SINK = 0.25, ROUND_DRIFT = 0.06,", "ROUND_SINK = 0.25, ROUND_DRIFT = 0.30,")),
    ("round turns like a wing", ("parachute/ParachuteMath.java", "ROUND_HOLD = 0.0, ROUND_TURN = 1.6,", "ROUND_HOLD = 0.0, ROUND_TURN = 4.0,")),
    ("cargo drifts", ("parachute/ParachuteMath.java", "return pull(s, 0.0, -CARGO_SINK, 0.0, open(ticks));", "return pull(s, 0.2, -CARGO_SINK, 0.0, open(ticks));")),
    ("round fills from the skirt", ("parachute/RoundShape.java", "(inflation(deploy) - APEX_FIRST * s)", "(inflation(deploy) - APEX_FIRST * (1.0 - s))")),
    ("no streamer", ("parachute/RoundShape.java", "yStream = skirtStream + (1.0 - s) * SLANT * 0.9 * q;", "yStream = skirtStream;")),
    ("round pops open", ("parachute/RoundShape.java", "double c1 = 0.9, c3 = c1 + 1.0, t = q - 1.0;\n\t\treturn q <= 0 ? 0.0 : 1.0 + c3 * t * t * t + c1 * t * t;",
                         "return q <= 0 ? 0.0 : 1.0;")),
    ("round lies on the jumper", ("parachute/RoundShape.java", "public static final double FLAT_W = 1.8, FLAT_Z = 1.9, FLAT_LEN = 3.6;", "public static final double FLAT_W = 1.8, FLAT_Z = -1.0, FLAT_LEN = 3.6;")),
    ("round stays up", ("parachute/RoundShape.java", "return smooth(clamp((collapse - 0.2) / 0.8, 0.0, 1.0));", "return 0.0;")),
    ("lines to the wrong riser", ("parachute/RoundShape.java", "return new int[] {Math.sin(th) >= -1e-9 ? 1 : -1, Math.cos(th) >= -1e-9 ? 1 : -1};",
                                 "return new int[] {Math.cos(th) >= -1e-9 ? 1 : -1, Math.sin(th) >= -1e-9 ? 1 : -1};")),
    ("cluster not splayed", ("parachute/RoundShape.java", "CLUSTER_SCALE = 1.0, CLUSTER_TILT = 18.0,", "CLUSTER_SCALE = 1.0, CLUSTER_TILT = 0.0,")),
    ("cluster splayed apart (never touching)", ("parachute/RoundShape.java", "CLUSTER_SCALE = 1.0, CLUSTER_TILT = 18.0,", "CLUSTER_SCALE = 1.0, CLUSTER_TILT = 45.0,")),
    ("canopies cut into each other", ("parachute/RoundShape.java", "ParachuteShape.frame(keepToThird(k, clusterFrame(k, p, clusterTilt(k, time, collapse))), pitch, bank);",
                                      "ParachuteShape.frame(clusterFrame(k, p, clusterTilt(k, time, collapse)), pitch, bank);")),
    ("deep bowl canopy", ("parachute/RoundShape.java", "public static final double VENT = 0.17, SKIRT = 2.0;", "public static final double VENT = 0.17, SKIRT = 1.4;")),
    ("cluster opens at once", ("parachute/RoundShape.java", "return deploy - k * CLUSTER_STAGGER;", "return deploy;")),
    ("heaps all one way", ("parachute/RoundShape.java", "double a = 2.0 * Math.PI * k / CLUSTER, ca = Math.cos(a), sa = Math.sin(a);\n\t\treturn new double[] {x * ca + z * sa, ground + f[1], -x * sa + z * ca};",
                           "double a = 0.0, ca = Math.cos(a), sa = Math.sin(a);\n\t\treturn new double[] {x * ca + z * sa, ground + f[1], -x * sa + z * ca};")),
    ("cluster drifts", ("parachute/ParachuteMath.java", "return pull(s, 0.0, -CLUSTER_SINK, 0.0, open(ticks));", "return pull(s, 0.15, -CLUSTER_SINK, 0.0, open(ticks));")),
    ("cluster bags off the load", ("parachute/RoundShape.java", "lerp(0.4, end[1], q)", "lerp(3.0, end[1], q)")),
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
		double[] r = ParachuteMath.start(0.1, vy, 0.2, -40.0);
		for (int t = 1; t <= 300; t++) { ParachuteMath.stepRound(r, fw[(t / 41) % 3], sw[(t / 29) % 4], t); put("r" + t, r); }
		double[] cg = ParachuteMath.start(0.45, 0.05, -0.2, 10.0);
		for (int t = -6; t <= 120; t++) { ParachuteMath.stepCargo(cg, t); put("c" + t, cg); }
		double[] rds = {0, 2, 4.5, 5, 6.25, 8, 9.5, 12, 15.75, 20, 26, 60}, rcs = {0, 0.15, 0.45, 0.8, 1}, rus = {0, 0.4, 1}, rss = {0, 0.3, 0.85, 1};
		for (int di = 0; di < rds.length; di++) for (int ci = 0; ci < rcs.length; ci++) {
			double d = rds[di], c = rcs[ci], time = d * 1.3 + c * 7;
			double[] b = RoundShape.bag(d);
			put("rbag" + di, b == null ? new double[] {-999} : b);
			put("rsw" + di, RoundShape.swing(time, d));
			put("rcp" + ci, RoundShape.collapsePitch(c), RoundShape.drape(c));
			for (int g = 0; g < RoundShape.GORES; g += 5) for (double u : rus) for (double sv : rss) for (int o = 0; o < 2; o++) for (double[] f : pb) {
				put("rp", RoundShape.place(g, u, sv, o == 1, d, time, f[0], f[1], c, RoundShape.drape(c), -1.42));
				put("rf", RoundShape.fill(sv, d));
			}
		}
		for (int g = 0; g < RoundShape.GORES; g++) { int[] q = RoundShape.riserOf(g); put("ro" + g, q[0], q[1]); }
		double[] cl = ParachuteMath.start(0.3, 0.05, 0.1, 0.0);
		for (int t = -4; t <= 120; t++) { ParachuteMath.stepCluster(cl, t); put("k" + t, cl); }
		for (int di = 0; di < rds.length; di++) for (int ci = 0; ci < rcs.length; ci++) {
			double d = rds[di] + 4, c = rcs[ci], time = d * 1.1 + c * 5;
			for (int k = 0; k < RoundShape.CLUSTER; k++) {
				double[] b = RoundShape.clusterBag(k, d, time, 3, -2);
				put("kb" + k, b == null ? new double[] {-999} : b);
				put("kl" + k, RoundShape.clusterLink(k, time, 3, -2, c, c > 0 ? -0.97 : -1.0E10));
				for (int g = 0; g < RoundShape.GORES; g += 7) for (double u : rus) for (double sv : rss) for (int o = 0; o < 2; o++) {
					put("kp", RoundShape.clusterPlace(k, g, u, sv, o == 1, d, time, 3, -2, c, RoundShape.drape(c), -0.97));
					put("kf", RoundShape.clusterFlat(k, g, u, sv, o == 1, -0.97));
				}
			}
		}
		put("rr", RoundShape.riser(-1, 1)); put("rr", RoundShape.riser(1, -1));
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
const r = PM.start(0.1, vy, 0.2, -40.0);
for (let t = 1; t <= 300; t++) { PM.stepRound(r, fw[Math.floor(t / 41) % 3], sw[Math.floor(t / 29) % 4], t); put('r' + t, r); }
const cg = PM.start(0.45, 0.05, -0.2, 10.0);
for (let t = -6; t <= 120; t++) { PM.stepCargo(cg, t); put('c' + t, cg); }
const rds = [0, 2, 4.5, 5, 6.25, 8, 9.5, 12, 15.75, 20, 26, 60], rcs = [0, 0.15, 0.45, 0.8, 1], rus = [0, 0.4, 1], rss = [0, 0.3, 0.85, 1];
rds.forEach((d, di) => rcs.forEach((c, ci) => {
  const time = d * 1.3 + c * 7, b = RS.bag(d);
  put('rbag' + di, b === null ? [-999] : b);
  put('rsw' + di, RS.swing(time, d));
  put('rcp' + ci, [RS.collapsePitch(c), RS.drape(c)]);
  for (let g = 0; g < RS.GORES; g += 5) for (const u of rus) for (const sv of rss) for (let o = 0; o < 2; o++) for (const f of pb) {
    put('rp', RS.place(g, u, sv, o === 1, d, time, f[0], f[1], c, RS.drape(c), -1.42));
    put('rf', [RS.fill(sv, d)]);
  }
}));
for (let g = 0; g < RS.GORES; g++) put('ro' + g, RS.riserOf(g));
const cl = PM.start(0.3, 0.05, 0.1, 0.0);
for (let t = -4; t <= 120; t++) { PM.stepCluster(cl, t); put('k' + t, cl); }
rds.forEach((d0, di) => rcs.forEach((c, ci) => {
  const d = d0 + 4, time = d * 1.1 + c * 5;
  for (let k = 0; k < RS.CLUSTER; k++) {
    const b = RS.clusterBag(k, d, time, 3, -2);
    put('kb' + k, b === null ? [-999] : b);
    put('kl' + k, RS.clusterLink(k, time, 3, -2, c, c > 0 ? -0.97 : -1.0E10));
    for (let g = 0; g < RS.GORES; g += 7) for (const u of rus) for (const sv of rss) for (let o = 0; o < 2; o++) {
      put('kp', RS.clusterPlace(k, g, u, sv, o === 1, d, time, 3, -2, c, RS.drape(c), -0.97));
      put('kf', RS.clusterFlat(k, g, u, sv, o === 1, -0.97));
    }
  }
}));
put('rr', RS.riser(-1, 1)); put('rr', RS.riser(1, -1));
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


for rel in ("parachute/ParachuteMath.java", "parachute/ParachuteShape.java", "parachute/RoundShape.java"):
    check("import " not in SRC[rel], f"{rel} is pure")
NEW = {n: rd(p) for n, p in (("ParachuteMath", "parachute/ParachuteMath.java"), ("ParachuteShape", "parachute/ParachuteShape.java"),
                             ("ParachuteEntity", "parachute/ParachuteEntity.java"), ("ParachuteItem", "parachute/ParachuteItem.java"),
                             ("ParachuteRegistry", "parachute/ParachuteRegistry.java"), ("ParachuteEvents", "parachute/ParachuteEvents.java"),
                             ("ParachuteRenderer", "client/ParachuteRenderer.java"), ("ParachuteClientSetup", "client/ParachuteClientSetup.java"),
                             ("ParachuteClientInput", "client/ParachuteClientInput.java"), ("ParachutePose", "client/ParachutePose.java"),
                             ("RoundShape", "parachute/RoundShape.java"), ("CargoChuteItem", "parachute/CargoChuteItem.java"),
                             ("AirdropCrateItem", "parachute/AirdropCrateItem.java"), ("AirdropCrateEntity", "parachute/AirdropCrateEntity.java"),
                             ("RoundCanopyDraw", "client/RoundCanopyDraw.java"), ("AirdropCrateRenderer", "client/AirdropCrateRenderer.java"),
                             ("AirdropPayload", "parachute/AirdropPayload.java"))}
for name, src in NEW.items():
    decl = re.findall(r"^\s*(?:public |private |protected |static |final |abstract )*(?:class|record|enum|interface) \w+", src, re.M)
    check(len(decl) == 1 and ("class " + name) in decl[0], f"15. {name}: one top-level class")
common = "".join(NEW[n] for n in ("ParachuteMath", "ParachuteShape", "ParachuteEntity", "ParachuteItem", "ParachuteRegistry", "ParachuteEvents",
                                    "RoundShape", "CargoChuteItem", "AirdropCrateItem", "AirdropCrateEntity", "AirdropPayload"))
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
check("return getBoundingBox().inflate(5.0, 1.0, 5.0).expandTowards(0.0, 8.5, 0.0);" in E, "17. not culled by the jumper's box")
EV = NEW["ParachuteEvents"]
check("event.getLevel().isClientSide() || !event.isDismounting()" in EV and "!p.isAlive() || p.isRemoved() || !p.isShiftKeyDown()" in EV
      and "chute.state() != ParachuteEntity.FLYING" in EV and "if (!chute.cutAway(event.getLevel().getGameTime())) {\n\t\t\tevent.setCanceled(true);" in EV,
      "18. sneak cuts away only after CUT_HOLD; landing, death and leaving dismount freely")
IT = NEW["ParachuteItem"]
check("return !p.onGround() && !p.isPassenger() && !p.isInWater()" in IT and "ParachuteEntity.deploy(level, player, getColor(stack), kind);" in IT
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
check(all(f'ITEMS.register("{n}"' in REG for n in ("paraglider", "parachute", "cargo_chute", "heavy_cargo_chute", "airdrop_crate"))
      and 'ENTITIES.register("parachute"' in REG and 'ENTITIES.register("airdrop_crate"' in REG
      and 'register("paraglider", () -> new ParachuteItem(ParachuteEntity.GLIDER))' in REG and 'register("parachute", () -> new ParachuteItem(ParachuteEntity.ROUND))' in REG
      and "com.yourname.radaraddon.parachute.ParachuteRegistry.register(bus);" in rd("RadarAddonMod.java"),
      "22. new ids only, registered: the square wing is the paraglider, the round canopy the parachute (user 11-11)")
ITEMS_ART = {"paraglider": "paraglider_straps", "parachute": "parachute_straps", "cargo_chute": "cargo_chute_rig", "heavy_cargo_chute": "heavy_cargo_chute_rig",
             "airdrop_crate": "airdrop_crate_wood"}
for item, layer1 in ITEMS_ART.items():
    for m in (f"textures/item/{item}.png", f"textures/item/{layer1}.png", f"models/item/{item}.json"):
        check((RES / "assets/radaraddon" / m).exists(), "22. asset " + m)
check((RES / "assets/radaraddon/textures/entity/parachute_canopy.png").exists(), "22. canopy fabric")
for r in ("paraglider", "parachute", "cargo_chute", "heavy_cargo_chute"):
    rj = json.loads((RES / f"data/radaraddon/recipes/{r}.json").read_text(encoding="utf-8"))
    check(rj["result"]["item"] == f"radaraddon:{r}", f"22. recipe {r}")
pats = [tuple(json.loads((RES / f"data/radaraddon/recipes/{r}.json").read_text(encoding="utf-8"))["pattern"]) for r in ("paraglider", "parachute", "cargo_chute", "heavy_cargo_chute")]
check(len(set(pats)) == 4, "22. four different recipes")
check("radaraddon:cargo_chute" in (RES / "data/radaraddon/recipes/heavy_cargo_chute.json").read_text(encoding="utf-8"), "22. the heavy chute is made from three cargo chutes")
for lang in ("en_us", "zh_cn"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = [f"item.radaraddon.{n}{t}" for n in ("paraglider", "parachute", "cargo_chute", "heavy_cargo_chute", "airdrop_crate") for t in ("", ".tip1", ".tip2")]
    keys += ["item.radaraddon.airdrop_crate.holds_pair", "item.radaraddon.airdrop_crate.cluster"]
    check(all(k in d for k in keys + ["item.radaraddon.airdrop_crate.holds", "entity.radaraddon.parachute", "entity.radaraddon.airdrop_crate"]), f"22. {lang}")
check(json.loads((RES / "assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))["item.radaraddon.paraglider"] == "滑翔伞", "22. the square wing is called 滑翔伞")
# PC-2: the round canopy and the airdrop
check("private static final EntityDataAccessor<Byte> KIND" in E and 'tag.putByte("Kind", kind());' in E and "entityData.set(KIND, kind == ROUND ? ROUND : GLIDER);" in E,
      "25. a jumper's canopy carries its kind (synced, saved)")
check("ParachuteMath.stepRound(flight, fwd, strafe, age);" in fl and fl.index("if (round) {") < fl.index("ParachuteMath.stepRound("), "25. the round canopy flies ParachuteMath.stepRound")
for n in ("ParachuteEntity", "AirdropCrateEntity"):
    src = NEW[n]
    check("implements IEntityAdditionalSpawnData" in src and "buf.writeVarInt(age);" in src and "age = buf.readVarInt();" in src,
          f"25. {n}: a client that first sees it mid-air gets its age (the canopy is not drawn opening again)")
check("if (e.kind() == ParachuteEntity.ROUND) {" in RR and "RoundCanopyDraw.draw(" in RR and "RoundShape.swing(time, deploy)" in RR, "25. renderer: the round canopy for the round kind, swinging")
RD = NEW["RoundCanopyDraw"]
check("RoundShape.place(g, u, s, outer, deploy, time, pitch, bank, collapse, drape, ground)" in RD and "RoundShape.riserOf(g)" in RD
      and "outer ? ParachuteRenderer.cross(ds, du) : ParachuteRenderer.cross(du, ds)" in RD, "25. round canopy drawn from RoundShape, two skins lit their own way, lines by quarter")
PO = NEW["ParachutePose"]
check("boolean round = chute.kind() == ParachuteEntity.ROUND;" in PO, "25. a paratrooper's grip on the risers, feet together")
CC = NEW["CargoChuteItem"]
pk = body(CC, "public InteractionResult useOn(UseOnContext ctx) {")
tk = body(CC, "static CompoundTag take(Level level, BlockPos pos) {")
check("return heavy || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE;" in CC and "return state.is(Blocks.BARREL);" in CC,
      "26. the cargo chute packs a single chest or barrel; the heavy one a double chest too")
check(tk.index("be.saveWithoutMetadata()") < tk.index("c.clearContent();"), "26. contents read, then cleared (nothing drops, nothing doubles)")
check(pk.index("CompoundTag data = take(level, pos), data2 = pos2 != null ? take(level, pos2) : null;") < pk.index("level.removeBlock(pos2, false);")
      < pk.index("level.removeBlock(pos, false);"), "26. both halves taken before either block goes")
check("pos2 = pos.relative(ChestBlock.getConnectedDirection(state));" in pk and "!state2.is(state.getBlock())" in pk
      and "!mayTake(player, level, pos2, ctx)" in pk and "heavy ? RoundShape.CLUSTER : 1" in pk, "26. a double chest: its joined other half, protection checked there too; three canopies for the heavy chute")
check("player.mayUseItemAt(pos" in CC and "level.mayInteract(player, pos)" in CC and "if (!level.isClientSide()) {" in pk, "26. respects protection; the server packs")
PL = NEW["AirdropPayload"]
check("return !pair() || level.getBlockState(p2).canBeReplaced() && ground.test(p2);" in PL and "placeOne(level, pos.offset(dx, 0, dz), state2, data2);" in PL
      and 'tag.putInt("Dx", dx);' in PL and 'tag.put("Data2", data2);' in PL, "26. a double chest goes down whole or not at all, as it stood")
AE = NEW["AirdropCrateEntity"]
af = body(AE, "private void fly() {")
check("ParachuteMath.stepCluster(flight, ticks);" in af and "ParachuteMath.stepCargo(flight, ticks);" in af and "move(MoverType.SELF, v);" in af
      and "getY() <= throwY - (cluster ? CLUSTER_DROP : STATIC_DROP) || age >= STATIC_MAX" in af and "entityData.set(OPENED, age);" in af
      and "onGround() || isInWater() || isInLava() || still >= STILL_LANDED" in af and "if (level().isClientSide()) {\n\t\t\tlerp();\n\t\t\treturn;" in AE,
      "27. the server flies the crate (free fall, the static line by the drop, one canopy or the cluster); clients interpolate")
al = body(AE, "private void land() {")
check("if (!isInLava()) {" in al and "p.fits(level, q, b -> water || onWorldGround(b))" in al and "p.place(level, spot);" in al
      and "item.setInvulnerable(true);" in al and "item.setUnlimitedLifetime();" in al and "AirdropCrateItem.of(p)" in al,
      "27. lands as the chest (both halves) on the world's ground or in water; else a crate item that cannot burn or despawn")
check("return !level().getBlockState(below).getCollisionShape(level(), below).isEmpty();" in AE, "27. the world's own ground (a ship's deck is air in the world)")
check("public boolean hurt(DamageSource source, float amount) {\n\t\treturn false;" in AE and "public boolean isPushable() {\n\t\treturn false;" in AE
      and "payload.write(p);" in AE and 'tag.put("Payload", p);' in AE and "private static final EntityDataAccessor<Byte> CANOPIES" in AE,
      "27. the crate cannot be destroyed and saves what it holds; its canopy count synced")
AI = NEW["AirdropCrateItem"]
check("level.noCollision(" in body(AI, "public InteractionResultHolder<ItemStack> use(") and "crate.carry(payload(stack));" in AI
      and "payload.place(level, pos);" in body(AI, "public InteractionResult useOn(UseOnContext ctx) {") and "payload.fits(level, pos," in AI
      and "stacksTo(1)" in AI, "27. the crate item: thrown into the air, or put back on a block (a double chest only where both halves fit)")
AR = NEW["AirdropCrateRenderer"]
check("renderSingleBlock(e.block()" in AR and "renderSingleBlock(second" in AR and "RoundCanopyDraw.draw(" in AR and "RoundCanopyDraw.drawCluster(" in AR
      and "if (!landed) {" in AR and "Axis" not in AR, "27. the crate drawn as its own blocks (unturned, as it will stand), one canopy or the cluster over it")
rg = body(AR, "static void rigging(")
check("Blocks.SPRUCE_SLAB" in rg and "Blocks.WHITE_WOOL" in rg and "if (deploy < 0.0) {" in rg and "rigging(e, ms, buffers, light, off, second != null, deploy);" in AR,
      "28. rigged as the reference photos' bundles: a skid board, webbing straps, the packed chutes on top until the line pulls")
check("RenderType.entityCutoutNoCull(RoundCanopyDraw.TEX)" in AR and "RenderType.entityCutoutNoCull(RoundCanopyDraw.TEX)" in RR
      and 'textures/entity/round_canopy.png' in NEW["RoundCanopyDraw"], "28. round canopies wear their own fabric (fine radial seams)")
rc = Image.open(RES / "assets/radaraddon/textures/entity/round_canopy.png").convert("RGB")
rl = [sum(rc.getpixel((x, y))) / 3 for x in range(32) for y in range(64)]
seams = sum(1 for x in range(32) if sum(rc.getpixel((x, 30))) / 3 < 205)
check(rc.size == (64, 64) and min(rl) > 180 and max(rl) - min(rl) < 60 and seams == 4 and rc.getpixel((61, 61)) == rc.getpixel((62, 62)),
      "28. round fabric: light, low contrast, four seams a drawn gore (the photos' many narrow gores), a plain corner")
RD2 = NEW["RoundCanopyDraw"]
check("RoundShape.clusterPlace(k, g, u, s, outer, deploy, time, pitch, bank, collapse, drape, ground)" in RD2 and "RoundShape.clusterLink(" in RD2
      and "RoundShape.clusterBag(" in RD2 and "for (double[] corner : corners) {" in RD2, "27. the cluster drawn from RoundShape: canopies, lines to the links, riser extensions, slings")
cv = Image.open(RES / "assets/radaraddon/textures/entity/parachute_canopy.png").convert("RGB")
lum = [sum(cv.getpixel((x, y))) / 3 for x in range(32) for y in range(64)]
check(cv.size == (64, 64) and min(lum) > 180 and max(lum) - min(lum) < 60, "23. canopy fabric: light, low contrast (the dye shows; not noisy)")
check(cv.getpixel((61, 61)) == cv.getpixel((62, 62)) and sum(cv.getpixel((61, 61))) > 700, "23. plain corner for lines / bag")
print(f"test_parachute: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
