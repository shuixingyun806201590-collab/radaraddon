import com.yourname.radaraddon.ColdEject;
import com.yourname.radaraddon.LaunchClearance;
import com.yourname.radaraddon.ShipRigidMotion;
import com.yourname.radaraddon.bread.procedures.RackSeat;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * RLV-2 offline stand-in: a rigid "aircraft" made of voxels, a rack round spawned at the rack seat, the old and the new
 * noclip-end rule, and a VS physics thread that runs {@code lead} ticks ahead of the game tick. Calls the real
 * production class {@link LaunchClearance} (pure). Prints one line per check: "PASS ..." / "FAIL ...".
 *
 * Event = after noclip ended, the round's per-tick path comes within the arrow half-width (0.25) of a TRUE hull voxel
 * (pose of tick+lead): that is an own-ship impact the impact filters would have to catch (and an AbstractArrow that
 * sticks / bursts next to its own hull).
 */
public final class RlvSim {
	static int fails = 0;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "PASS " : "FAIL ") + what);
		if (!ok) fails++;
	}

	// ---- ship model -------------------------------------------------------------------------------------------
	static final Set<Long> HULL = new HashSet<>();

	static long key(int x, int y, int z) {
		return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (long) (z + 512);
	}

	static void box(int x0, int y0, int z0, int x1, int y1, int z1) {
		for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) HULL.add(key(x, y, z));
	}

	static boolean solid(int x, int y, int z) {
		return HULL.contains(key(x, y, z));
	}

	static {
		box(-1, 0, -9, 0, 1, 9);   // fuselage 2x2, nose +z
		box(-7, 0, -1, 6, 0, 2);   // wing
		box(3, -1, 1, 3, -1, 1);   // rack pylon block (the round's seat is in here)
		box(-4, 0, -9, 3, 0, -8);  // tailplane
		box(-1, 2, -9, 0, 4, -7);  // fin
		box(-3, -1, 0, -3, -1, 0); // other wing pylon (loaded)
	}

	/** Rack block (yard) and the seat inside it. */
	static final int RX = 3, RY = -1, RZ = 1;

	// ---- pose: P(t) + R(theta(t)) * yard, rotation about the ship's x axis through the origin -----------------
	static final class Motion {
		double[] p0, v, a;   // blocks, blocks/tick, blocks/tick^2
		double th0, om;      // pitch angle and rate (rad, rad/tick)
		Motion(double[] p0, double[] v, double[] a, double th0, double om) {
			this.p0 = p0; this.v = v; this.a = a; this.th0 = th0; this.om = om;
		}
		double th(double t) { return th0 + om * t; }
		double[] pos(double t) {
			return new double[] { p0[0] + v[0] * t + .5 * a[0] * t * t, p0[1] + v[1] * t + .5 * a[1] * t * t,
					p0[2] + v[2] * t + .5 * a[2] * t * t };
		}
		double[] toWorld(double t, double x, double y, double z) {
			double c = Math.cos(th(t)), s = Math.sin(th(t));
			double[] p = pos(t);
			return new double[] { p[0] + x, p[1] + y * c - z * s, p[2] + y * s + z * c };
		}
		double[] toYard(double t, double wx, double wy, double wz) {
			double c = Math.cos(th(t)), s = Math.sin(th(t));
			double[] p = pos(t);
			double dx = wx - p[0], dy = wy - p[1], dz = wz - p[2];
			return new double[] { dx, dy * c + dz * s, -dy * s + dz * c };
		}
		/** What the server reads from VS at game tick t: centre, velocity, omega (no acceleration). */
		ShipRigidMotion rigid(double t) {
			double[] c = pos(t);
			return new ShipRigidMotion(c[0], c[1], c[2], v[0] + a[0] * t, v[1] + a[1] * t, v[2] + a[2] * t, om, 0, 0);
		}
		/** Point velocity at world point w at time t (blocks/tick). */
		double[] pointVel(double t, double[] w) {
			double[] p = pos(t);
			double ry = w[1] - p[1], rz = w[2] - p[2];
			// omega = (om,0,0): omega x r = (0, -om*rz, om*ry)
			return new double[] { v[0] + a[0] * t, v[1] + a[1] * t - om * rz, v[2] + a[2] * t + om * ry };
		}
		double[] dirToWorld(double t, double x, double y, double z) {
			double c = Math.cos(th(t)), s = Math.sin(th(t));
			return new double[] { x, y * c - z * s, y * s + z * c };
		}
	}

	static boolean pointNearTrue(Motion m, double t, double[] w, double pad) {
		double[] y = m.toYard(t, w[0], w[1], w[2]);
		int x0 = (int) Math.floor(y[0] - pad), x1 = (int) Math.floor(y[0] + pad);
		int y0 = (int) Math.floor(y[1] - pad), y1 = (int) Math.floor(y[1] + pad);
		int z0 = (int) Math.floor(y[2] - pad), z1 = (int) Math.floor(y[2] + pad);
		for (int x = x0; x <= x1; x++) for (int yy = y0; yy <= y1; yy++) for (int z = z0; z <= z1; z++) {
			if (!solid(x, yy, z)) continue;
			double dx = Math.max(0, Math.max(x - y[0], y[0] - (x + 1)));
			double dy = Math.max(0, Math.max(yy - y[1], y[1] - (yy + 1)));
			double dz = Math.max(0, Math.max(z - y[2], y[2] - (z + 1)));
			if (dx * dx + dy * dy + dz * dz <= pad * pad) return true;
		}
		return false;
	}

	/** The production occupancy probe (BreadMissileVsSafety.occupyingShip): pos, pos-0.25y, pos+0.4n, server pose. */
	static boolean occupying(Motion m, double t, double[] p, double[] v) {
		if (pointNearTrue(m, t, p, 0.0)) return true;
		if (pointNearTrue(m, t, new double[] { p[0], p[1] - .25, p[2] }, 0.0)) return true;
		double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
		if (l > 1e-4) {
			return pointNearTrue(m, t, new double[] { p[0] + v[0] / l * .4, p[1] + v[1] / l * .4, p[2] + v[2] / l * .4 }, 0.0);
		}
		return false;
	}

	/** New rule: LaunchClearance.anySolidNear on the server's view (pose of THIS tick). */
	static boolean clearNew(Motion m, double t, double[] p, double[] v) {
		double[] seg = LaunchClearance.segments(p[0], p[1], p[2], v[0], v[1], v[2], 0, -0.05, 0, m.rigid(t));
		double[] yard = new double[seg.length];
		for (int i = 0; i + 2 < seg.length; i += 3) {
			double[] y = m.toYard(t, seg[i], seg[i + 1], seg[i + 2]);
			yard[i] = y[0]; yard[i + 1] = y[1]; yard[i + 2] = y[2];
		}
		return !LaunchClearance.anySolidNear(RlvSim::solid, yard, LaunchClearance.RADIUS);
	}

	/** Returns {events, noclipEndTick}. rule: 0 = old (8 ticks or occupying), 1 = new. */
	static int[] run(Motion m, double inheritFrac, int lead, int rule) {
		return run(m, inheritFrac, lead, rule, false);
	}

	/** Yard position of the round at ignition (tick 10) from the last run. */
	static double[] lastRelAtIgnite;
	static boolean lastEjected;
	static double lastSlide;
	/** Speed added on the first motor tick, and the largest turn of the velocity in one motor tick (deg), last run. */
	static double lastFirstBoost, lastMaxTurnDeg;

	/**
	 * eject=true: RLV-3 production launch (ColdEject): platform velocity + EJECT_BPT along the hull's down when the
	 * platform is fast enough, freefall drag fix, ignition alignment, no gravity once lit (mod: setNoGravity(true)).
	 */
	static int[] run(Motion m, double inheritFrac, int lead, int rule, boolean eject) {
		double[] seat = { RX + .5 + 0 * RackSeat.ALONG, RY + RackSeat.DROP_Y, RZ + .5 + RackSeat.ALONG };
		double[] p = m.toWorld(0, seat[0], seat[1], seat[2]);
		double[] ax = m.dirToWorld(0, 0, -0.025, 1); // rack facing +z, small pitch bias
		double al = Math.sqrt(ax[0] * ax[0] + ax[1] * ax[1] + ax[2] * ax[2]);
		ax = new double[] { ax[0] / al, ax[1] / al, ax[2] / al };
		double[] sv = m.pointVel(0, p);
		double[] v = new double[3];
		double[] plat = { sv[0] * inheritFrac, sv[1] * inheritFrac, sv[2] * inheritFrac };
		boolean ej = eject && ColdEject.allowed(1.0, false); // airborne under the hull, drop path free (no ground here)
		lastEjected = ej;
		if (ej) {
			double[] down = m.dirToWorld(0, 0, -1, 0);
			double slide = ColdEject.slideBpt(plat[0] * ax[0] + plat[1] * ax[1] + plat[2] * ax[2]);
			lastSlide = slide;
			v = ColdEject.releaseVelocity(plat[0], plat[1], plat[2], down[0], down[1], down[2], ax[0], ax[1], ax[2], slide);
		} else {
			for (int i = 0; i < 3; i++) {
				v[i] = ax[i] * 2.0 + plat[i] + ax[i] * 0.32; // shoot(2) + inertia + barrel boost
				p[i] += ax[i] * 0.55;
			}
		}
		boolean noclip = true;
		int events = 0, end = -1, first = -1, near = 0;
		lastFirstBoost = 0;
		lastMaxTurnDeg = 0;
		for (int t = 1; t <= LaunchClearance.MAX_HOLD_TICKS + 40; t++) {
			double[] prev = p.clone();
			for (int i = 0; i < 3; i++) p[i] += v[i];
			if (!noclip) {
				for (int k = 0; k <= 10; k++) {
					double f = k / 10.0;
					double[] w = { prev[0] + (p[0] - prev[0]) * f, prev[1] + (p[1] - prev[1]) * f, prev[2] + (p[2] - prev[2]) * f };
					if (pointNearTrue(m, t + lead, w, 0.25)) {
						events++;
						if (first < 0) first = t;
						if (t - end <= LaunchClearance.LOOKAHEAD_TICKS) near++;
						break;
					}
				}
			}
			for (int i = 0; i < 3; i++) v[i] *= ColdEject.ARROW_DRAG;
			if (!(ej && t > 10)) v[1] -= 0.05;
			if (ej && t <= 10) for (int i = 0; i < 3; i++) v[i] *= ColdEject.freefallDragFix();
			if (ej && t == 10) v = ColdEject.igniteVelocity(v[0], v[1], v[2], ax[0], ax[1], ax[2]);
			if (ej && t > 10 && t <= 10 + ColdEject.BOOST_TICKS) {
				double sp0 = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
				double[] n = ColdEject.motorStep(v[0], v[1], v[2], ax[0], ax[1], ax[2], Math.pow(5, 0.1), t - 10,
						Double.POSITIVE_INFINITY);
				double sp1 = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
				if (t == 11) lastFirstBoost = sp1 - sp0;
				double cos = (v[0] * n[0] + v[1] * n[1] + v[2] * n[2]) / Math.max(1e-9, sp0 * sp1);
				lastMaxTurnDeg = Math.max(lastMaxTurnDeg, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cos)))));
				v = n;
			} else if (t > 10) for (int i = 0; i < 3; i++) v[i] += ax[i] * 0.12;
			if (t == 10) lastRelAtIgnite = m.toYard(t, p[0], p[1], p[2]);
			if (noclip) {
				boolean occ = occupying(m, t, p, v);
				boolean keep = rule == 0 ? (t < 8 || occ)
						: (LaunchClearance.holdNoclip(t, true, t < LaunchClearance.MIN_TICKS || clearNew(m, t, p, v)) || occ);
				if (!keep) { noclip = false; end = t; }
			}
		}
		return new int[] { events, end, first, near };
	}

	public static void main(String[] args) {
		// --- seat constants ---
		check(RackSeat.ALONG == 0.0 && RackSeat.DROP_Y > 0.0 && RackSeat.DROP_Y < 0.6,
				String.format(Locale.ROOT, "seat: along=%.2f dropY=%.2f (block centre, body height)", RackSeat.ALONG, RackSeat.DROP_Y));
		System.out.println(String.format(Locale.ROOT, "SEAT %.4f %.4f", RackSeat.ALONG, RackSeat.DROP_Y));

		// --- unit checks of the real clearance math ---
		LaunchClearance.Probe one = (x, y, z) -> x == 0 && y == 0 && z == 0;
		check(LaunchClearance.anySolidNear(one, new double[] { 2.9, .5, .5, 2.9, .5, .5 }, 2.0), "near: voxel 1.9 away is within 2");
		check(!LaunchClearance.anySolidNear(one, new double[] { 3.1, .5, .5, 3.1, .5, .5 }, 2.0), "near: voxel 2.1 away is clear");
		check(LaunchClearance.anySolidNear(one, new double[] { -5, 2.5, .5, 5, 2.5, .5 }, 2.0), "near: segment passing 1.5 above is within 2");
		check(!LaunchClearance.anySolidNear(one, new double[] { Double.NaN, 0, 0, 0, 0, 0 }, 2.0), "near: NaN segment is skipped");
		ShipRigidMotion zero = ShipRigidMotion.STILL;
		double[] seg = LaunchClearance.segments(0, 0, 0, 2, 0, 0, 0, 0, 0, zero);
		check(seg[0] == -LaunchClearance.BODY_LEN && seg[3] == LaunchClearance.BODY_LEN,
				"segments: one body length ahead and behind along the velocity");
		double[] seg2 = LaunchClearance.segments(0, 0, 0, 1, 0, 0, 0, 0, 0, new ShipRigidMotion(0, 0, 0, 3, 0, 0, 0, 0, 0));
		int last = seg2.length - 6;
		int kMax = (int) Math.floor(LaunchClearance.LOOKAHEAD_MAX / 2.0); // |rel| = 2 b/t
		check(Math.abs(seg2[last + 3] - (1.0 * kMax - 3.0 * (kMax + LaunchClearance.LEAD_TICKS))) < 1e-9 && seg2[last + 3] < 0,
				"segments: with physics lead, the round's path relative to a faster hull (backwards): " + seg2[last + 3]);
		double[] seg3 = LaunchClearance.segments(0, 0, 0, 40, 0, 0, 0, 0, 0, zero);
		check(seg3.length == 6 * (1 + (LaunchClearance.LEAD_TICKS + 1)), "segments: look-ahead capped (one step at 40 b/t)");
		check(LaunchClearance.segments(Double.NaN, 0, 0, 0, 0, 0, 0, 0, 0, zero).length == 0, "segments: non-finite position gives none");
		ShipRigidMotion spin = new ShipRigidMotion(0, 0, 0, 1, 0, 0, 0.1, 0, 0);
		double[] f = spin.forward(0, 0, 10, 3);
		double[] b = spin.back(f[0], f[1], f[2], 3);
		check(Math.abs(b[0]) < 1e-9 && Math.abs(b[1]) < 1e-9 && Math.abs(b[2] - 10) < 1e-9 && Math.abs(f[1] + 10 * Math.sin(0.3)) < 1e-9,
				"rigid motion: forward/back are exact inverses with rotation (not point velocity at the round)");
		double[] bl = LaunchClearance.blastSegments(0, 0, 0, new ShipRigidMotion(0, 0, 0, 2, 0, 0, 0, 0, 0));
		// TC-2 (user 11-03): the backstop also sweeps a lagging physics pose (LAG_TICKS) after the leading one.
		check(bl.length == 6 * (LaunchClearance.LEAD_TICKS + LaunchClearance.LAG_TICKS)
				&& bl[6 * LaunchClearance.LEAD_TICKS - 3] == -2 * LaunchClearance.LEAD_TICKS
				&& bl[bl.length - 3] == 2 * LaunchClearance.LAG_TICKS,
				"blast: hull points that are really at the blast with the physics lead / lag");
		check(LaunchClearance.holdNoclip(7, false, true) && !LaunchClearance.holdNoclip(8, false, false),
				"hold: ground launch keeps the plain 8-tick window");
		check(LaunchClearance.holdNoclip(8, true, false) && !LaunchClearance.holdNoclip(8, true, true),
				"hold: ship launch at >= 8 ticks holds until clear");
		check(!LaunchClearance.holdNoclip(LaunchClearance.MAX_HOLD_TICKS, true, false), "hold: capped");
		// TC-2 (user 11-03): 3 s, not 5 s.
		check(LaunchClearance.ownBlastWindow(59) && !LaunchClearance.ownBlastWindow(60), "blast window: 3 s (TC-2)");

		// --- scenario sweep ---
		int scen = 0, oldBad = 0, newBad = 0, oldNear = 0, newNear = 0, oldNearP = 0, newNearP = 0;
		int oldEvents = 0, newEvents = 0;
		StringBuilder worst = new StringBuilder(), cand = new StringBuilder();
		double[] speeds = { 0.0, 1.5, 3.0, 5.0 };          // 0..100 m/s
		double[] inherit = { 1.0, 0.5, 0.0 };               // 0 = stale VS speed: carrier faster than the round
		double[] sinks = { -1.0, 0.0, 0.6 };                // vertical, blocks/tick
		double[] accel = { 0.0, 0.03, 0.15 };               // 0.03 ~ 1.2 g afterburner; 0.15 = 6 g (beyond any jet)
		double[] pitch = { -0.10, -0.04, 0.0, 0.04, 0.10 }; // rad/tick (0.1 rad/tick = 115 deg/s, high-g)
		int[] leads = { 0, 1, 2, 3 };
		for (double sp : speeds) for (double inh : inherit) for (double sk : sinks) for (double ac : accel)
			for (double om : pitch) for (int lead : leads) {
				Motion m = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, sk, sp }, new double[] { 0, 0, ac }, 0.0, om);
				int[] o = run(m, inh, lead, 0);
				int[] n = run(m, inh, lead, 1);
				scen++;
				if (o[0] > 0) oldBad++;
				if (o[3] > 0) oldNear++;
				if (n[3] > 0) newNear++;
				if (ac < 0.1) { if (o[3] > 0) oldNearP++; if (n[3] > 0) newNearP++; }
				if (n[3] > 0 && ac < 0.1) System.out.println(String.format(Locale.ROOT,
						"NEARP sp=%.1f inh=%.1f sink=%.1f acc=%.2f om=%.2f lead=%d ev=%d end=%d first=%d", sp, inh, sk, ac, om, lead, n[0], n[1], n[2]));
				if (n[0] > 0) newBad++;
				if (ac < 0.1 && o[3] > 0 && n[0] == 0 && cand.length() < 400) cand.append(String.format(Locale.ROOT,
						" [sp=%.1f inh=%.1f sink=%.1f acc=%.2f om=%.2f lead=%d old_ev=%d@%d]", sp, inh, sk, ac, om, lead, o[0], o[2]));
				if (n[3] > 0) {
					if (worst.length() < 600) worst.append(String.format(Locale.ROOT,
							" [sp=%.1f inh=%.1f sink=%.1f acc=%.2f om=%.2f lead=%d ev=%d end=%d first=%d]", sp, inh, sk, ac, om, lead, n[0], n[1], n[2]));
				}
				oldEvents += o[0];
				newEvents += n[0];
			}
		int oldLate = 0, newLate = 0;
		for (double sp : speeds) for (double inh : inherit) for (double sk : sinks) for (double ac : accel)
			for (double om : pitch) for (int lead : leads) {
				Motion m = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, sk, sp }, new double[] { 0, 0, ac }, 0.0, om);
				int[] o = run(m, inh, lead, 0), n = run(m, inh, lead, 1);
				if (o[0] > o[3]) oldLate++;
				if (n[0] > n[3]) {
					newLate++;
					if (ac < 0.1 && Math.abs(om) < 0.05 && worst.length() < 1200) worst.append(String.format(Locale.ROOT,
							" LATE[sp=%.1f inh=%.1f sink=%.1f acc=%.2f om=%.2f lead=%d first=%d end=%d]", sp, inh, sk, ac, om, lead, n[2], n[1]));
				}
			}
		System.out.println("SWEEP scenarios=" + scen + " eject_contact old=" + oldNear + " new=" + newNear
				+ " | any_contact old=" + oldBad + " new=" + newBad + " | later_reencounter old=" + oldLate + " new=" + newLate + worst);
		check(oldNear > 0, "sweep: the old 8-tick/point rule ends noclip with the seat round still at its own hull (" + oldNear + "/" + scen + ")");
		System.out.println("SWEEP_PLAUSIBLE (accel <= 0.03 b/t^2 ~ 1.2 g) eject_contact old=" + oldNearP + " new=" + newNearP
				+ " | 6 g group old=" + (oldNear - oldNearP) + " new=" + (newNear - newNearP));
		check(oldNearP > 0, "sweep: old rule fails in the plausible group too (" + oldNearP + ")");
		check(newNearP == 0, "sweep: the new rule never ends noclip within 10 ticks of an own-hull contact, up to 1.2 g"
				+ " afterburner, 115 deg/s pitch, physics 0-3 ticks ahead, stale inertia (" + newNearP + ")");
		System.out.println("OLD_ONLY" + cand);
		check(newNear - newNearP < oldNear - oldNearP, "sweep: 6 g extreme group (beyond any jet; documented limit): fewer than the old rule ("
				+ (newNear - newNearP) + " < " + (oldNear - oldNearP) + ")");
		check(newBad <= oldBad && newLate <= oldLate, "sweep: no more own-hull contacts than the old rule at any time");

		// --- named scenarios from the card ---
		// 60 m/s, sinking 20 m/s, 1.2 g afterburner, VS speed half stale (carrier faster than the round), physics 3 ahead.
		Motion faster = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, -1.0, 3.0 }, new double[] { 0, 0, 0.03 }, 0, 0.04);
		int[] fo = run(faster, 0.5, 3, 0), fn = run(faster, 0.5, 3, 1);
		System.out.println("FASTER old=" + fo[0] + " contacts (first t=" + fo[2] + ", noclip end " + fo[1] + ") new=" + fn[0] + " (end " + fn[1] + ")");
		check(fo[0] > 0 && fn[0] == 0, "carrier faster than the round, physics 3 ticks ahead: old touches own hull, new does not");
		// 60 m/s, 0.1 rad/tick (115 deg/s) pitch, VS speed half stale, physics 3 ahead.
		Motion pull = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, 0, 3.0 }, new double[] { 0, 0, 0 }, 0, -0.10);
		int[] po = run(pull, 0.5, 3, 0), pn = run(pull, 0.5, 3, 1);
		System.out.println("PULL old=" + po[0] + " contacts (first t=" + po[2] + ", noclip end " + po[1] + ") new=" + pn[0] + " (end " + pn[1] + ")");
		check(po[0] > 0 && pn[0] == 0, "high-g pitch at 60 m/s, physics 3 ticks ahead: old touches own hull, new does not");
		Motion still = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, 0, 0 }, new double[] { 0, 0, 0 }, 0, 0);
		int[] sn = run(still, 1.0, 0, 1);
		check(sn[1] >= LaunchClearance.MIN_TICKS && sn[1] < 20, "parked aircraft: noclip ends soon after 8 ticks (" + sn[1] + ")");

		// --- RLV-3 cold eject ---
		check(ColdEject.slideBpt(0) == ColdEject.SLIDE_MAX_BPT && ColdEject.slideBpt(1.0) == 0.0 && ColdEject.slideBpt(5) == 0.0
				&& Math.abs(ColdEject.slideBpt(0.5) - 0.3) < 1e-12, "slide (RLV-6): 12 m/s off the rail when hovering, none from 20 m/s");
		double prod = 1;
		for (int k = 1; k <= ColdEject.BOOST_TICKS; k++) prod *= ColdEject.rampFactor(Math.pow(5, 0.1), k);
		check(Math.abs(prod - 5.0) < 1e-9 && ColdEject.rampFactor(Math.pow(5, 0.1), 1) < 1.04,
				"motor ramp (RLV-6): same x5 over the 10 boost ticks, first tick +3% instead of +17%");
		double[] ms = ColdEject.motorStep(0, -1, 2, 0, 0, 1, 2.0, ColdEject.BOOST_TICKS, Double.POSITIVE_INFINITY);
		check(ms[0] == 0 && ms[1] == -1 && ms[2] > 2, "motor (RLV-6): added speed goes along the rack axis, not the drop");
		check(ColdEject.allowed(1, false) && !ColdEject.allowed(1, true) && !ColdEject.allowed(0.3, false)
				&& !ColdEject.allowed(-1, false), "eject (RLV-4/6): not with the drop path blocked, not rolled past 60 deg / inverted");
		double[] rv = ColdEject.releaseVelocity(3, 0, 0, 0, -2, 0);
		check(rv[0] == 3 && Math.abs(rv[1] + ColdEject.EJECT_BPT) < 1e-12, "eject: platform velocity + 4 m/s down, nothing along the rack");
		double[] iv = ColdEject.igniteVelocity(0, -1, 3, 0, 0, 1);
		check(Math.abs(Math.hypot(iv[1], iv[2]) - Math.hypot(1, 3)) < 1e-9 && iv[1] > -1 && iv[1] < 0
				&& ColdEject.IGNITE_ALIGN > 0 && ColdEject.IGNITE_ALIGN <= 0.25,
				"eject: ignition keeps speed and turns the path partly (<= 25%) toward the rack axis");
		Motion lvl = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, 0, 3.0 }, new double[] { 0, 0, 0 }, 0, 0);
		run(lvl, 1.0, 0, 1, false);
		double[] relMod = lastRelAtIgnite;
		run(lvl, 1.0, 0, 1, true);
		double[] relEj = lastRelAtIgnite;
		System.out.println(String.format(Locale.ROOT, "IGNITE_REL level 60 m/s: mod (y %.1f, ahead %.1f)  eject (y %.1f, ahead %.1f)",
				relMod[1] - (RY + RackSeat.DROP_Y), relMod[2] - (RZ + .5), relEj[1] - (RY + RackSeat.DROP_Y), relEj[2] - (RZ + .5)));
		check(relMod[2] - (RZ + .5) > 10, "eject baseline: the rail launch is 10+ blocks ahead of the rack at ignition (thrown)");
		check(relEj[1] - (RY + RackSeat.DROP_Y) < -2.0 && Math.abs(relEj[2] - (RZ + .5)) < 3.0,
				"eject: at ignition the round is 2+ blocks under the rack and within 3 blocks fore/aft (dropped, not thrown)");
		// RLV-6 hover (user 11-03 tested hovering): slide off the rail and drop, then a curved, gently starting motor.
		Motion hover = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, 0, 0 }, new double[] { 0, 0, 0 }, 0, 0);
		run(hover, 1.0, 0, 1, false);
		double hoverModFirst = lastFirstBoost; // rail mode has no motorStep: measure the old first boost directly
		double[] relHoverMod = lastRelAtIgnite;
		int[] hv = run(hover, 1.0, 0, 1, true);
		double[] relHover = lastRelAtIgnite;
		System.out.println(String.format(Locale.ROOT,
				"HOVER rail: ahead %.1f below %.1f at ignition | eject: slide %.2f b/t, ahead %.1f below %.1f, first motor tick +%.3f b/t (old x5^0.1 on 2.3 b/t: +%.3f), max turn %.1f deg/tick",
				relHoverMod[2] - (RZ + .5), -(relHoverMod[1] - (RY + RackSeat.DROP_Y)), lastSlide, relHover[2] - (RZ + .5),
				-(relHover[1] - (RY + RackSeat.DROP_Y)), lastFirstBoost, 2.3 * (Math.pow(5, 0.1) - 1), lastMaxTurnDeg));
		check(hv[0] == 0 && relHover[2] - (RZ + .5) > 2 && relHover[2] - (RZ + .5) < 8 && -(relHover[1] - (RY + RackSeat.DROP_Y)) > 2,
				"hover: slides 2-8 blocks off the rail and drops 2+ blocks before ignition, no own-hull contact");
		check(lastFirstBoost < 0.1 && lastMaxTurnDeg > 0.5 && lastMaxTurnDeg < 15,
				"hover: motor starts gently (< 0.1 b/t first tick) and the path curves out of the drop (0.5-15 deg a tick)");
		int ejNear = 0, ejNearFault = 0, ejScen = 0, ejUsed = 0;
		for (double sp : speeds) for (double inh : inherit) for (double sk : sinks) for (double ac : accel)
			for (double om : pitch) for (int lead : leads) {
				if (ac > 0.1) continue;
				Motion m = new Motion(new double[] { 0, 100, 0 }, new double[] { 0, sk, sp }, new double[] { 0, 0, ac }, 0.0, om);
				int[] n = run(m, inh, lead, 1, true);
				ejScen++;
				if (lastEjected) ejUsed++;
				if (n[3] > 0) { if (inh >= 1.0) ejNear++; else ejNearFault++;
					if (inh >= 1.0) System.out.println(String.format(Locale.ROOT, "EJ_FAIL sp=%.1f inh=%.1f sink=%.1f acc=%.2f om=%.2f lead=%d ev=%d end=%d first=%d ej=%b", sp, inh, sk, ac, om, lead, n[0], n[1], n[2], lastEjected)); }
			}
		System.out.println("EJECT_SWEEP (<=1.2 g) scenarios=" + ejScen + " ejected=" + ejUsed + " eject_contact(VS speed read right)=" + ejNear
				+ " eject_contact(VS speed read 50%/0%, fault injection)=" + ejNearFault);
		check(ejUsed > 0 && ejNear == 0, "eject + clearance rule: no own-hull contact within 10 ticks of noclip end (VS speed read right)");
		check(ejNearFault <= 12, "eject, VS speed misread (fault injection): at most 12/960 late contacts (own hits are ignored, 5 s own-blast cancel)");

		System.out.println(fails == 0 ? "SIM PASS" : "SIM FAIL " + fails);
		System.exit(fails == 0 ? 0 : 1);
	}
}
