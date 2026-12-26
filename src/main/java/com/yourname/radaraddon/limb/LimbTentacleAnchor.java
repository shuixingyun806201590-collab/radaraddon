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
    /** Compression commanded beyond a confirmed brace contact. Contact stays on the real surface. */
    private final double compression;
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
	/**
	 * LIMB-14: a two-ship rope's most pull, as a share of the heavier ship's weight - LIMB-14c: only where the heavier ship is
	 * the one held and it is not lifted (a slam, a pinned hold): it is not tipped up.
	 */
	public static final double PAIR_HEAVIER = 0.4;
	/**
	 * LIMB-14c (user 11-19: a heavier ship grabbed, 「抓住了目标船」, and neither ship moved): a lift between two ships pulls
	 * at most this much of the lighter one's weight - the lighter one is always lifted (0.4 of the heavier's left the two
	 * held still whenever they were within 2.5 times of each other).
	 */
	public static final double LIFT_LIGHTER = 1.5;
	/**
	 * LIMB-14c: a two-ship hold's force changes at most this much from one physics step to the next (the ship's weights) - a
	 * rope's and an arm's give: a ship driving off against the rope held both at their caps, and the damper swung the pull
	 * between its cap and nothing step by step with every shake of the other ship (real client Q: 0.71 of the hull's weight a
	 * step, the hull shaken - user 11-19 「目标VS实体在移动的话 本体VS会鬼畜」); 6 weights a second, up to the cap in a few ticks.
	 */
	public static final double PAIR_SLEW = 0.1;

	/** LIMB-14c: a hold between two ships (a rope or a lift: a share of the mass, a cap, or the other ship read live). */
	public boolean pair() {
		return other >= 0L || scale < 1.0 || kind == GRIP && Double.isFinite(capKg);
	}

	/** LIMB-14c: the other end's motion is carried on this long at most past when it was told (s; a held ship stopped telling). */
	public static final double AGE_MAX = 0.15;

	/**
	 * LIMB-14c (user 11-19 「然后目标VS实体在移动的话 本体VS会鬼畜」): the hold's point moves at this (world, blocks/s) - the
	 * other ship's point, told 20 times a second while the physics steps faster: carried on with it between (AGE_MAX at
	 * most), and the damper works on the speed between the two (a moving ship's point jumped at each tick and the hull was
	 * shaken by the spring, its own speed damped as if the other end stood still). Zero: a world point.
	 */
	public final double tvx, tvy, tvz;
	/**
	 * LIMB-14c: the hold is a point of another ship - {@link #other} (its id; -1: none), at {@link #ox} in its shipyard, plus
	 * {@link #fx} in this ship's own shipyard frame (turned as this ship turns). The physics reads that ship's pose and speed
	 * as of its last physics step (VsFootInducer#live) and takes the hold from there; told only 20 times a second, a hard-pulled
	 * ship's speed ran stale and the damper swung the rope between its cap and nothing each tick (real client Q: 0.67 of the
	 * hull's weight a physics step). Without that ship's step: {@link #wx} and {@link #tvx} as told.
	 */
	public final long other;
	public final double ox, oy, oz, fx, fy, fz;

	public LimbTentacleAnchor(int kind, double sx, double sy, double sz, double wx, double wy, double wz, double nx, double ny, double nz, double slack, long nanos) {
		this(kind, sx, sy, sz, wx, wy, wz, nx, ny, nz, slack, nanos, 1, 1.0, Double.NaN, 0, 0, 0, -1L, null, null, 0);
    }

    static LimbTentacleAnchor brace(double sx,double sy,double sz,double wx,double wy,double wz,
                                     double nx,double ny,double nz,double preload,long nanos) {
        return new LimbTentacleAnchor(BRACE,sx,sy,sz,wx,wy,wz,nx,ny,nz,0,nanos,1,1,Double.NaN,
                0,0,0,-1L,null,null,Math.max(0,Math.min(.85,fin(preload))));
	}

	/** LIMB-14c: this anchor held on ship {@code id}'s shipyard point {@code o}, plus {@code f} in this ship's frame (see {@link #other}). */
	public LimbTentacleAnchor on(long id, double ox, double oy, double oz, double fx, double fy, double fz) {
		return new LimbTentacleAnchor(kind, sx, sy, sz, wx, wy, wz, nx, ny, nz, slack, nanos, share, scale, capKg, tvx, tvy, tvz, id, new double[] {ox, oy, oz},
				new double[] {fx, fy, fz}, compression);
	}

	/**
	 * LIMB-14: a hang at {@code s} (shipyard) toward {@code w} (world) on a rope between two ships ({@link #scale});
	 * LIMB-14c: {@code w} moving at {@code tv} (world blocks/s).
	 */
	public static LimbTentacleAnchor pairHang(double sx, double sy, double sz, double wx, double wy, double wz, double slack, long nanos, double scale,
			double capKg, double tvx, double tvy, double tvz) {
		double sc = Double.isFinite(scale) ? Math.max(1.0e-3, Math.min(1.0, scale)) : 1.0;
		return new LimbTentacleAnchor(HANG, sx, sy, sz, wx, wy, wz, 0, 1, 0, slack, nanos, 1, sc, capKg > 0.0 ? capKg : Double.NaN, fin(tvx), fin(tvy), fin(tvz), -1L,
				null, null, 0);
	}

	/**
	 * LIMB-14c (user 11-19 「如果目标重力比本体vs大的话被举起的反而是vs本体」): a lift between two ships, the held one heavier -
	 * point {@code s} (shipyard) held at {@code w} (world, moving at {@code tv}) both ways, a spring of {@code scale} of the
	 * mass (the pair's reduced mass), at most {@code capKg} of weight: the hull's base raised over the ship it holds, that
	 * ship's hold pushed back as much. Not a hold on the world (VsFootInducer#worldHolds: a cap).
	 */
	public static LimbTentacleAnchor pairLift(double sx, double sy, double sz, double wx, double wy, double wz, long nanos, double scale, double capKg, double tvx,
			double tvy, double tvz) {
		double sc = Double.isFinite(scale) ? Math.max(1.0e-3, Math.min(1.0, scale)) : 1.0;
		return new LimbTentacleAnchor(GRIP, sx, sy, sz, wx, wy, wz, 0, 1, 0, 0, nanos, 1, sc, capKg > 0.0 ? capKg : 1.0e-9, fin(tvx), fin(tvy), fin(tvz), -1L, null,
				null, 0);
	}

	/** LIMB-12: a crawling grip of the base at {@code s} (shipyard) toward {@code w} (world), one of {@code share}. */
	public static LimbTentacleAnchor gripAnchor(double sx, double sy, double sz, double wx, double wy, double wz, int share, long nanos) {
		return new LimbTentacleAnchor(GRIP, sx, sy, sz, wx, wy, wz, 0, 1, 0, 0, nanos, Math.max(1, share), 1.0, Double.NaN, 0, 0, 0, -1L, null, null, 0);
	}

	private static double fin(double v) {
		return Double.isFinite(v) ? v : 0.0;
	}

	private LimbTentacleAnchor(int kind, double sx, double sy, double sz, double wx, double wy, double wz, double nx, double ny, double nz, double slack, long nanos, int share,
			double scale, double capKg, double tvx, double tvy, double tvz, long other, double[] o, double[] f, double compression) {
        this.compression=compression;
		this.other = other;
		this.ox = o == null ? 0 : fin(o[0]);
		this.oy = o == null ? 0 : fin(o[1]);
		this.oz = o == null ? 0 : fin(o[2]);
		this.fx = f == null ? 0 : fin(f[0]);
		this.fy = f == null ? 0 : fin(f[1]);
		this.fz = f == null ? 0 : fin(f[2]);
		this.tvx = tvx;
		this.tvy = tvy;
		this.tvz = tvz;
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
		return force(px, py, pz, vx, vy, vz, m, g, 0.0);
	}

	/**
	 * {@link #force} {@code age} seconds after the hold was told (LIMB-14c): the hold's point carried on at {@link #tvx}
	 * (AGE_MAX at most), the damper on the speed relative to it.
	 */
	public double[] force(double px, double py, double pz, double vx, double vy, double vz, double m, double g, double age) {
		double a = Double.isFinite(age) ? Math.max(0.0, Math.min(AGE_MAX, age)) : 0.0;
		return forceAt(px, py, pz, vx, vy, vz, m, g, wx + tvx * a, wy + tvy * a, wz + tvz * a, tvx, tvy, tvz);
	}

	/**
	 * LIMB-14c: {@link #force} with the hold at world point h moving at hv (the other ship's point as of its last physics step:
	 * VsFootInducer#live); the damper on the speed relative to it. Pure.
	 */
	public double[] forceAt(double px, double py, double pz, double vx, double vy, double vz, double m, double g, double hx, double hy, double hz, double hvx, double hvy,
			double hvz) {
		vx -= hvx;
		vy -= hvy;
		vz -= hvz;
		if (kind == GRIP) {
			if (Double.isFinite(capKg)) {
				return lift(px, py, pz, vx, vy, vz, hx, hy, hz, m * scale, capKg * g);   // LIMB-14c: a lift between two ships
			}
			return grip(px, py, pz, vx, vy, vz, hx, hy, hz, m, g, share);
		}
		double ms = m * scale;   // LIMB-14: a rope between two ships: the pair's reduced mass
		double k = ms * OMEGA * OMEGA, c = 2.0 * ZETA * ms * OMEGA, max = MAX_WEIGHTS * ms * g;
		if (Double.isFinite(capKg)) {
			max = capKg * g;   // LIMB-14c: the lighter one lifted (LIFT_LIGHTER), or the heavier held one never tipped (PAIR_HEAVIER)
		}
		double dx = hx - px, dy = hy - py, dz = hz - pz;
		if (kind == BRACE) {
			double pen = dx * nx + dy * ny + dz * nz + compression;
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
	 * LIMB-14c: a two-ship lift's spring and damper both ways at point b (moving at v relative to the hold) toward t: mass
	 * {@code ms} at OMEGA, ZETA, at most {@code max} (force). Pure.
	 */
	public static double[] lift(double bx, double by, double bz, double vx, double vy, double vz, double tx, double ty, double tz, double ms, double max) {
		double k = ms * OMEGA * OMEGA, c = 2.0 * ZETA * ms * OMEGA;
		double fx = k * (tx - bx) - c * vx, fy = k * (ty - by) - c * vy, fz = k * (tz - bz) - c * vz;
		double f = Math.sqrt(fx * fx + fy * fy + fz * fz);
		if (f > max && f > 0.0) {
			fx *= max / f;
			fy *= max / f;
			fz *= max / f;
		}
		return new double[] {fx, fy, fz};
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
