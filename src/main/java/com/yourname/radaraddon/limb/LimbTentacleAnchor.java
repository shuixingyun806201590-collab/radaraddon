package com.yourname.radaraddon.limb;

/**
 * LIMB-10 C: a tentacle's hold on the world for one server tick, as the main thread hands it to its ship's physics thread
 * (VsFootInducer#putAnchor): {@link #BRACE} - the claw pressed on the ground, pushing the hull away from it along the
 * ground's normal (never pulling; sliding held back up to {@link #FRICTION} of the push); {@link #HANG} - the claw shut on
 * a ceiling or wall block, pulling the hull toward it when further than {@link #slack} (a rope: never pushing). The claw's
 * point in the ship's own frame (shipyard), the hold's point in the world, when it was published (System.nanoTime; the
 * physics drops it after LimbFootSpec#STALE_NANOS). Immutable, plain data. Top-level class.
 */
public final class LimbTentacleAnchor {
	public static final int BRACE = 1, HANG = 2;
	/**
	 * LIMB-12: a crawling arm's grip - its base (the ship point) pulled toward where the hull's target pose puts it (the
	 * world point), both ways, the claw shut on a hold (LimbCrawlPlan keeps that hold within reach). {@link #grip}.
	 */
	public static final int GRIP = 3;
	/** LIMB-12: a grip's most force (ship weights; each grip). */
	public static final double GRIP_WEIGHTS = 1.5;
	/** The most sideways push a brace holds, as a share of its push. */
	public static final double FRICTION = 0.8;
	/** Spring rate as an angular frequency of the ship's own mass (rad/s), its damping ratio, the most force (ship weights). */
	public static final double OMEGA = 9.0, ZETA = 0.8, MAX_WEIGHTS = 2.5;

	public final int kind;
	/** The claw's point, shipyard (blocks). */
	public final double sx, sy, sz;
	/** The hold's point, world (blocks), and the surface's outward normal (unit; a brace pushes along it). */
	public final double wx, wy, wz, nx, ny, nz;
	/** A hang's free length (blocks). */
	public final double slack;
	public final long nanos;
	/** LIMB-12: GRIP - how many grips share the hull (each a 1/share part of its mass). */
	public final int share;
	/**
	 * LIMB-14 (user 11-19 「取消抓取vs目标对重力的限制 只不过如果目标重力比本体vs大的话被举起的反而是vs本体」): a hang between two
	 * ships - one held, one holding - is one rope pulling both ways; each side's spring, damper and cap use this share of
	 * its own mass, the other ship's over both (so each sees the pair's reduced mass): the lighter one moves. 1: alone.
	 */
	public final double scale;
	/**
	 * LIMB-14: a rope between two ships pulls at most this much (kg of weight; NaN: no such cap) - {@link #PAIR_HEAVIER} of the
	 * heavier ship's weight, so the lighter one is the one that moves: the heavier one is neither lifted nor tipped (real
	 * client: with only the reduced mass's cap a 1411 t box held by a 685 t walker was tipped up 1.2 and the walker overturned).
	 */
	public final double capKg;
	/** LIMB-14: a two-ship rope's most pull, as a share of the heavier ship's weight. */
	public static final double PAIR_HEAVIER = 0.4;

	public LimbTentacleAnchor(int kind, double sx, double sy, double sz, double wx, double wy, double wz, double nx, double ny, double nz, double slack, long nanos) {
		this(kind, sx, sy, sz, wx, wy, wz, nx, ny, nz, slack, nanos, 1, 1.0, Double.NaN);
	}

	/** LIMB-14: a hang at {@code s} (shipyard) toward {@code w} (world) on a rope between two ships ({@link #scale}). */
	public static LimbTentacleAnchor pairHang(double sx, double sy, double sz, double wx, double wy, double wz, double slack, long nanos, double scale,
			double capKg) {
		double sc = Double.isFinite(scale) ? Math.max(1.0e-3, Math.min(1.0, scale)) : 1.0;
		return new LimbTentacleAnchor(HANG, sx, sy, sz, wx, wy, wz, 0, 1, 0, slack, nanos, 1, sc, capKg > 0.0 ? capKg : Double.NaN);
	}

	/** LIMB-12: a crawling grip of the base at {@code s} (shipyard) toward {@code w} (world), one of {@code share}. */
	public static LimbTentacleAnchor gripAnchor(double sx, double sy, double sz, double wx, double wy, double wz, int share, long nanos) {
		return new LimbTentacleAnchor(GRIP, sx, sy, sz, wx, wy, wz, 0, 1, 0, 0, nanos, Math.max(1, share), 1.0, Double.NaN);
	}

	private LimbTentacleAnchor(int kind, double sx, double sy, double sz, double wx, double wy, double wz, double nx, double ny, double nz, double slack, long nanos, int share,
			double scale, double capKg) {
		this.share = share;
		this.scale = scale;
		this.capKg = capKg;
		this.kind = kind;
		this.sx = sx;
		this.sy = sy;
		this.sz = sz;
		this.wx = wx;
		this.wy = wy;
		this.wz = wz;
		this.nx = nx;
		this.ny = ny;
		this.nz = nz;
		this.slack = slack;
		this.nanos = nanos;
	}

	/**
	 * The force on the ship at the claw (world, N per unit mass of blocks as VS counts them) for the claw at world point p
	 * moving at v, the ship's mass m and gravity g: a brace's push along the normal by how far the claw is past the surface
	 * (spring and damper, never negative) with the sliding damped within FRICTION of it; a hang's pull along the rope by how
	 * far past its slack (never pushing). Capped at MAX_WEIGHTS of the ship's weight. Pure: the offline test runs it.
	 */
	public double[] force(double px, double py, double pz, double vx, double vy, double vz, double m, double g) {
		if (kind == GRIP) {
			return grip(px, py, pz, vx, vy, vz, wx, wy, wz, m, g, share);
		}
		double ms = m * scale;   // LIMB-14: a rope between two ships: the pair's reduced mass
		double k = ms * OMEGA * OMEGA, c = 2.0 * ZETA * ms * OMEGA, max = MAX_WEIGHTS * ms * g;
		if (Double.isFinite(capKg)) {
			max = Math.min(max, capKg * g);   // LIMB-14: never lifts or tips the heavier of two ships
		}
		double dx = wx - px, dy = wy - py, dz = wz - pz;
		if (kind == BRACE) {
			double pen = dx * nx + dy * ny + dz * nz;   // how far the claw is behind the surface (into the ground)
			if (pen <= 0.0) {
				return new double[3];
			}
			double vn = vx * nx + vy * ny + vz * nz;
			double fn = Math.min(max, Math.max(0.0, k * pen - c * vn));
			double tx = vx - vn * nx, ty = vy - vn * ny, tz = vz - vn * nz;
			double ft = c * Math.sqrt(tx * tx + ty * ty + tz * tz), cap = FRICTION * fn;
			double s = ft > cap && ft > 1.0e-9 ? cap / ft : 1.0;
			return new double[] {fn * nx - c * tx * s, fn * ny - c * ty * s, fn * nz - c * tz * s};
		}
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (d <= slack || d < 1.0e-9) {
			return new double[3];
		}
		double ux = dx / d, uy = dy / d, uz = dz / d;
		double vr = vx * ux + vy * uy + vz * uz;   // + moving toward the hold (the damper eases the pull then)
		double f = Math.min(max, Math.max(0.0, k * (d - slack) - c * vr));
		return new double[] {f * ux, f * uy, f * uz};
	}

	/**
	 * LIMB-12: a crawling grip's pull on the hull at the arm's base (world point b moving at v) toward where the hull's
	 * target pose puts the base (t): a spring and damper both ways (the claw shut on its hold), each of {@code n} grips
	 * holding a 1/n share of the hull's mass at OMEGA, ZETA (as a hang's), at most GRIP_WEIGHTS of the hull's weight. Pure.
	 */
	public static double[] grip(double bx, double by, double bz, double vx, double vy, double vz, double tx, double ty, double tz, double m, double g, int n) {
		double share = m / Math.max(1, n);
		double k = share * OMEGA * OMEGA, c = 2.0 * ZETA * share * OMEGA, max = GRIP_WEIGHTS * m * g;
		double fx = k * (tx - bx) - c * vx, fy = k * (ty - by) - c * vy, fz = k * (tz - bz) - c * vz;
		double f = Math.sqrt(fx * fx + fy * fy + fz * fz);
		if (f > max) {
			fx *= max / f;
			fy *= max / f;
			fz *= max / f;
		}
		return new double[] {fx, fy, fz};
	}
}
