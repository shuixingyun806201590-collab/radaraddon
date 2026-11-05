package com.yourname.radaraddon;

/**
 * RLV-2: when a rack round is clear of its own launch ship. Pure math, no Minecraft / VS types (javac-testable).
 *
 * <p>The round now spawns at the rack seat, i.e. inside its own pylon. Noclip may end only after
 * {@link #MIN_TICKS} AND once no own-ship voxel lies within {@link #RADIUS} blocks of the round's body
 * (one body length {@link #BODY_LEN} ahead and behind along its velocity), measured against the ship's pose of
 * THIS tick. Two more effects are covered by further probe segments:
 * <ul>
 *   <li>the VS physics thread may run up to {@link #LEAD_TICKS} ticks ahead of the game tick: the hull really is
 *   {@code l} ticks further on;</li>
 *   <li>a hull faster than the round (stale inherited speed, afterburner, a turn swinging a wing) closes in on it: the
 *   segments follow the round's path relative to the hull for {@link #LOOKAHEAD_TICKS} ticks.</li>
 * </ul>
 * The hull's motion is the ship's rigid motion of this tick (VS velocity, omega, centre of mass), extrapolated
 * exactly (rotation, not "point velocity at the round": a turning ship's point velocity 20 blocks out is not its
 * velocity at the wing). Ship acceleration is unknown (0); the round's own gravity is included.
 *
 * <p>Probe coordinates are the ship's own (shipyard) frame: the caller transforms the segment end points once and the
 * probe only reads block states, so no per-point world-to-ship transform is needed.
 */
public final class LaunchClearance {
	/** Same as {@code BreadMissileVsSafety.EJECT_NOCLIP_TICKS}: never end noclip before this. */
	public static final int MIN_TICKS = 8;
	/** Hard cap for the hold: a round that sits near its own hull this long ends noclip anyway (own hits stay ignored). */
	public static final int MAX_HOLD_TICKS = 100;
	/** TC-2 (user 11-03): 3 s after launch a blast with the launch ship within 2 blocks is the launch ship's (desync). */
	public static final int OWN_BLAST_TICKS = OwnShipGuard.BLAST_TICKS;
	/** Rack model bodies are 44-48 px long (2.75-3.0 blocks). */
	public static final double BODY_LEN = 3.0;
	/** "2 格内". */
	public static final double RADIUS = 2.0;
	/** Physics may lead the game tick by this many ticks. */
	public static final int LEAD_TICKS = 4;
	/** TC-2: ... or lag behind it by this many (user 11-03: "领先/落后 1–3 tick"); swept by the blast backstop only. */
	public static final int LAG_TICKS = 3;
	/** Look this far ahead along the round's path relative to the hull. */
	public static final int LOOKAHEAD_TICKS = 10;
	public static final double LOOKAHEAD_MAX = 16.0;

	private LaunchClearance() {}

	/** Reads one block of the ship (shipyard integer coordinates). */
	public interface Probe {
		boolean solid(int x, int y, int z);
	}

	/**
	 * World-frame probe segments (pairs {ax,ay,az,bx,by,bz}) for a round at {@code p} with velocity {@code v} and its
	 * own acceleration {@code g} (gravity while unpowered), all per tick. For every physics lead l (0..LEAD_TICKS) a
	 * polyline over k = 0..LOOKAHEAD_TICKS through the hull points (as of now, {@link ShipRigidMotion#back}) that
	 * would be where the round is k ticks on; plus the body segment itself. Non-finite input gives none.
	 */
	public static double[] segments(double px, double py, double pz, double vx, double vy, double vz,
			double gx, double gy, double gz, ShipRigidMotion ship) {
		if (!finite(px, py, pz, vx, vy, vz)) return new double[0];
		if (!finite(gx, gy, gz)) {
			gx = 0.0;
			gy = 0.0;
			gz = 0.0;
		}
		ShipRigidMotion m = ship == null ? ShipRigidMotion.STILL : ship;
		double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
		double nx = 0.0, ny = 0.0, nz = 0.0;
		if (len > 1.0e-6) {
			nx = vx / len;
			ny = vy / len;
			nz = vz / len;
		}
		// Steps of the look-ahead: at most LOOKAHEAD_MAX blocks of travel relative to the hull.
		double[] rv = m.pointVelocity(px, py, pz);
		double rel = Math.sqrt((vx - rv[0]) * (vx - rv[0]) + (vy - rv[1]) * (vy - rv[1]) + (vz - rv[2]) * (vz - rv[2]));
		int kMax = LOOKAHEAD_TICKS;
		if (rel * kMax > LOOKAHEAD_MAX) kMax = Math.max(1, (int) Math.floor(LOOKAHEAD_MAX / rel));
		double[] out = new double[6 * (1 + (LEAD_TICKS + 1) * kMax)];
		int o = put(out, 0, px - nx * BODY_LEN, py - ny * BODY_LEN, pz - nz * BODY_LEN,
				px + nx * BODY_LEN, py + ny * BODY_LEN, pz + nz * BODY_LEN);
		for (int l = 0; l <= LEAD_TICKS; l++) {
			double[] prev = m.back(px, py, pz, l);
			for (int k = 1; k <= kMax; k++) {
				double h = 0.5 * k * k;
				double[] q = m.back(px + vx * k + gx * h, py + vy * k + gy * h, pz + vz * k + gz * h, k + l);
				o = put(out, o, prev[0], prev[1], prev[2], q[0], q[1], q[2]);
				prev = q;
			}
		}
		return out;
	}

	/** Blast check: the point itself and, per physics lead, the hull points (as of now) that are really there. */
	public static double[] blastSegments(double px, double py, double pz, ShipRigidMotion ship) {
		if (!finite(px, py, pz)) return new double[0];
		ShipRigidMotion m = ship == null ? ShipRigidMotion.STILL : ship;
		double[] out = new double[6 * (LEAD_TICKS + LAG_TICKS)];
		double[] prev = { px, py, pz };
		int o = 0;
		for (int l = 1; l <= LEAD_TICKS; l++) {
			double[] q = m.back(px, py, pz, l);
			o = put(out, o, prev[0], prev[1], prev[2], q[0], q[1], q[2]);
			prev = q;
		}
		// TC-2: a lagging physics pose (hull still where the game pose was l ticks ago) is swept the other way.
		prev = new double[] { px, py, pz };
		for (int l = 1; l <= LAG_TICKS; l++) {
			double[] q = m.back(px, py, pz, -l);
			o = put(out, o, prev[0], prev[1], prev[2], q[0], q[1], q[2]);
			prev = q;
		}
		return out;
	}

	/**
	 * True when some solid block's unit box comes within {@code radius} of any of the segments (given in the probe's
	 * frame, pairs of points). Long segments are cut into 1-block pieces and only the blocks around each piece are
	 * looked at; stops at the first hit.
	 */
	public static boolean anySolidNear(Probe probe, double[] seg, double radius) {
		if (probe == null || seg == null || seg.length < 6 || !(radius >= 0.0)) return false;
		for (int i = 0; i + 5 < seg.length; i += 6) {
			double ax = seg[i], ay = seg[i + 1], az = seg[i + 2];
			double bx = seg[i + 3], by = seg[i + 4], bz = seg[i + 5];
			if (!finite(ax, ay, az, bx, by, bz)) continue;
			double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
			// A runaway segment (bad transform) is not scanned.
			if (len > 64.0) continue;
			int pieces = Math.max(1, (int) Math.ceil(len));
			for (int j = 0; j < pieces; j++) {
				double f0 = (double) j / pieces, f1 = (double) (j + 1) / pieces;
				if (pieceNear(probe, ax + (bx - ax) * f0, ay + (by - ay) * f0, az + (bz - az) * f0,
						ax + (bx - ax) * f1, ay + (by - ay) * f1, az + (bz - az) * f1, radius)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean pieceNear(Probe probe, double ax, double ay, double az, double bx, double by, double bz,
			double radius) {
		int x0 = (int) Math.floor(Math.min(ax, bx) - radius), x1 = (int) Math.floor(Math.max(ax, bx) + radius);
		int y0 = (int) Math.floor(Math.min(ay, by) - radius), y1 = (int) Math.floor(Math.max(ay, by) + radius);
		int z0 = (int) Math.floor(Math.min(az, bz) - radius), z1 = (int) Math.floor(Math.max(az, bz) + radius);
		double r2 = radius * radius;
		double reach = radius + 0.8661; // + half the cube diagonal: a box within r has its centre within this
		double reach2 = reach * reach;
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					if (centreDist2(ax, ay, az, bx, by, bz, x + 0.5, y + 0.5, z + 0.5) > reach2) continue;
					if (!probe.solid(x, y, z)) continue;
					if (segBoxDist2(ax, ay, az, bx, by, bz, x, y, z) <= r2) return true;
				}
			}
		}
		return false;
	}

	/**
	 * Squared distance from segment AB to the unit box [x,x+1]x[y,y+1]x[z,z+1]. Convex in t, so a ternary search on
	 * the segment parameter converges to it.
	 */
	static double segBoxDist2(double ax, double ay, double az, double bx, double by, double bz, int x, int y, int z) {
		double lo = 0.0, hi = 1.0;
		for (int k = 0; k < 24; k++) {
			double m1 = lo + (hi - lo) / 3.0, m2 = hi - (hi - lo) / 3.0;
			if (pointBox2(ax + (bx - ax) * m1, ay + (by - ay) * m1, az + (bz - az) * m1, x, y, z)
					<= pointBox2(ax + (bx - ax) * m2, ay + (by - ay) * m2, az + (bz - az) * m2, x, y, z)) {
				hi = m2;
			} else {
				lo = m1;
			}
		}
		double t = (lo + hi) * 0.5;
		return pointBox2(ax + (bx - ax) * t, ay + (by - ay) * t, az + (bz - az) * t, x, y, z);
	}

	static double centreDist2(double ax, double ay, double az, double bx, double by, double bz, double x, double y,
			double z) {
		double dx = bx - ax, dy = by - ay, dz = bz - az;
		double l2 = dx * dx + dy * dy + dz * dz;
		double t = l2 < 1.0e-12 ? 0.0 : ((x - ax) * dx + (y - ay) * dy + (z - az) * dz) / l2;
		t = t < 0.0 ? 0.0 : (t > 1.0 ? 1.0 : t);
		double ex = ax + dx * t - x, ey = ay + dy * t - y, ez = az + dz * t - z;
		return ex * ex + ey * ey + ez * ez;
	}

	static double pointBox2(double px, double py, double pz, int x, int y, int z) {
		double dx = px < x ? x - px : (px > x + 1 ? px - (x + 1) : 0.0);
		double dy = py < y ? y - py : (py > y + 1 ? py - (y + 1) : 0.0);
		double dz = pz < z ? z - pz : (pz > z + 1 ? pz - (z + 1) : 0.0);
		return dx * dx + dy * dy + dz * dz;
	}

	/**
	 * Noclip stays on: always before {@link #MIN_TICKS}; after that, for a round with a launch ship, until clear (at
	 * most {@link #MAX_HOLD_TICKS}). A ground launch (no ship) keeps the plain short window.
	 */
	public static boolean holdNoclip(int tickCount, boolean hasLaunchShip, boolean clear) {
		if (tickCount < MIN_TICKS) return true;
		return hasLaunchShip && tickCount < MAX_HOLD_TICKS && !clear;
	}

	/**
	 * TC-2 rule 4: separation instead of a fixed tick. Release once clear AND the round's distance from its seat in the
	 * launch ship's frame grows ({@link OwnShipGuard#holdNoclip}); capped at {@link #MAX_HOLD_TICKS}.
	 */
	public static boolean holdNoclip(int tickCount, boolean hasLaunchShip, boolean clear, double prevSeatDist, double seatDist) {
		if (!hasLaunchShip) return holdNoclip(tickCount, false, clear);
		return tickCount < MAX_HOLD_TICKS && OwnShipGuard.holdNoclip(tickCount, clear, prevSeatDist, seatDist);
	}

	public static boolean ownBlastWindow(int tickCount) {
		return tickCount >= 0 && tickCount < OWN_BLAST_TICKS;
	}

	private static int put(double[] out, int o, double ax, double ay, double az, double bx, double by, double bz) {
		out[o] = ax;
		out[o + 1] = ay;
		out[o + 2] = az;
		out[o + 3] = bx;
		out[o + 4] = by;
		out[o + 5] = bz;
		return o + 6;
	}

	private static boolean finite(double... v) {
		for (double d : v) {
			if (!Double.isFinite(d)) return false;
		}
		return true;
	}
}
