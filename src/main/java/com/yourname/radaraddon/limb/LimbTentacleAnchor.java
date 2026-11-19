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

	public LimbTentacleAnchor(int kind, double sx, double sy, double sz, double wx, double wy, double wz, double nx, double ny, double nz, double slack, long nanos) {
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
		double k = m * OMEGA * OMEGA, c = 2.0 * ZETA * m * OMEGA, max = MAX_WEIGHTS * m * g;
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
}
