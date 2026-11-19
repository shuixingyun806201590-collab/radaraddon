package com.yourname.radaraddon.limb;

/**
 * LIMB-14c: the way round for a reach for a mob (LimbTentacle: not a ship grab - card LIMB-14c) now that no segment may
 * pass through a block. The IK steers
 * the segments off blocks only near where they are (real client L: the arm on the cube's top went down its north face
 * for a villager south of it and stuck under the hull, 3.8 short). Two things on top:
 * <ul>
 * <li>the straight way from the claw to the point runs through a block → over it first (a point above, see
 * {@link #overY});</li>
 * <li>no nearer for {@link #STUCK_TICKS} ticks while the point is in reach → back the way it came (the joint angles of
 * the reach so far, newest first), then over.</li>
 * </ul>
 * Pure (no game classes): the offline IK test drives it. All points in the limb's frame (blocks from the base).
 */
public final class LimbTentacleWay {
	/** The joint angles kept (one a tick, the newest this many). */
	public static final int MAX = 200;
	/** Going back: this many kept ticks a tick (the servo follows; corners cut by at most this). */
	public static final int BACK_STEP = 2;
	/** No nearer by {@link #GAIN} for this many ticks, still {@link #MISS} off and in reach: stuck. */
	public static final int STUCK_TICKS = 20;
	public static final double GAIN = 0.1, MISS = 0.75;
	/** The point moved this far: its progress counted afresh (a walking mob). */
	public static final double MOVED = 1.0;
	/** Ways round in one reach at most (back, over, then higher). */
	public static final int TRIES = 2;
	/**
	 * The straight way tested every {@link #SIGHT_STEP} but the last / first {@link #SIGHT_END}, at the claw's height and
	 * {@link #SIGHT_LOW} under it (the arm is a block thick); blocked deeper than {@link #SIGHT_DEPTH} (real client L: the
	 * way grazed the hull's edge 0.1 deep, was let be, and the arm went down the far face).
	 */
	public static final double SIGHT_STEP = 0.5, SIGHT_END = 1.0, SIGHT_DEPTH = 0.05, SIGHT_LOW = 0.5;
	/**
	 * A reach is solved from the real joints, this many IK steps a tick and no restart from the straight limb: the asked pose
	 * stays near where the arm is, so the way it goes is the steered one (real client L: a restart asked 158 degrees off on
	 * the first hinge, the arm swung back over the hull's far side and stuck again).
	 */
	public static final int ROUNDS = 4;
	/** The point over is kept within this share of the reach from the base. */
	public static final double OVER_REACH = 0.85;

	private final double[][] ring = new double[MAX][];
	private int head, n;
	private double best = Double.POSITIVE_INFINITY;
	private double[] bestAt;
	private int still;

	public void clear() {
		head = 0;
		n = 0;
		forget();
	}

	/** Progress counted afresh (a new aim). */
	public void forget() {
		best = Double.POSITIVE_INFINITY;
		bestAt = null;
		still = 0;
	}

	public int size() {
		return n;
	}

	/** This tick's joint angles (copied). */
	public void push(double[] v) {
		double[] r = ring[head];
		if (r == null || r.length != v.length) {
			r = new double[v.length];
			ring[head] = r;
		}
		System.arraycopy(v, 0, r, 0, v.length);
		head = (head + 1) % MAX;
		n = Math.min(n + 1, MAX);
	}

	/** Back {@code k} kept ticks: the oldest of them (null: none left); they are dropped. */
	public double[] back(int k) {
		double[] p = null;
		for (int i = 0; i < k && n > 0; i++) {
			head = (head - 1 + MAX) % MAX;
			p = ring[head];
			n--;
		}
		return p;
	}

	/**
	 * One tick's progress toward {@code aim} (the claw {@code miss} off it); true when stuck: no nearer by {@link #GAIN}
	 * for {@link #STUCK_TICKS} ticks, still more than {@link #MISS} off and the point within {@code reach} of the base.
	 */
	public boolean stuck(double[] aim, double miss, double reach) {
		if (bestAt == null || dist(bestAt, aim) > MOVED) {
			bestAt = aim.clone();
			best = miss;
			still = 0;
			return false;
		}
		if (miss < best - GAIN) {
			best = miss;
			still = 0;
			return false;
		}
		still++;
		return still >= STUCK_TICKS && miss > MISS && Math.sqrt(aim[0] * aim[0] + aim[1] * aim[1] + aim[2] * aim[2]) < reach;
	}

	/** The straight way from {@code a} to {@code b} runs through a block (its ends but {@link #SIGHT_END} not tested). */
	public static boolean blocked(LimbTentacleSolid solid, double[] a, double[] b) {
		double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
		double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
		for (double u = SIGHT_END; u < l - SIGHT_END; u += SIGHT_STEP) {
			for (double low = 0.0; low <= SIGHT_LOW; low += SIGHT_LOW) {
				double[] o = solid.out(a[0] + dx * u / l, a[1] + dy * u / l - low, a[2] + dz * u / l);
				if (o != null && o[3] > SIGHT_DEPTH) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * How high (the limb frame's y) to go over on the way to {@code t}: {@code up} above the highest of the point, the claw
	 * {@code g} and the base - the way over a hull the base is on - kept within {@link #OVER_REACH} of the reach, never
	 * below {@code up} over the point.
	 */
	public static double overY(double[] t, double[] g, double reach, double up) {
		double y = Math.max(Math.max(t[1], g == null ? 0.0 : g[1]), 0.0) + up;
		double h = Math.hypot(t[0], t[2]), r = OVER_REACH * reach;
		double cap = h < r ? Math.sqrt(r * r - h * h) : 0.0;
		return Math.max(t[1] + up, Math.min(y, cap));
	}

	private static double dist(double[] a, double[] b) {
		double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}
}
