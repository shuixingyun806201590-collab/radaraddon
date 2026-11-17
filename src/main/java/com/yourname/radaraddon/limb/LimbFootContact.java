package com.yourname.radaraddon.limb;

/**
 * LIMB-3 (user 11-17 「组装成一个vs实体 然后做一个测试的四足步行机 看能否行走」): one foot on the ground, one physics step.
 * The foot is a sphere (centre p, radius r, world frame) moving at v; the ground under it is flat at height h.
 * <ul>
 *   <li>Normal: penetration d = h − (p<sub>y</sub> − r); N = k·d − c·v<sub>y</sub>, never pulling, at most
 *       {@code maxN}. k from the static load (sag {@link #SAG}).</li>
 *   <li>Friction: a velocity constraint toward the foot standing still plus a soft spring to where it first touched
 *       (the anchor, world x / z): F<sub>t</sub> = −κ<sub>v</sub>·m<sub>t</sub>/dt·v − κ<sub>p</sub>·m<sub>t</sub>/dt²·(p − a),
 *       at most μN; past that the foot slides and the anchor follows it. A planted foot the leg sweeps backward therefore
 *       pushes its ship forward. Off the ground the anchor is let go.</li>
 *   <li>Effective masses (m<sub>n</sub> vertical, m<sub>t</sub> sideways) at the foot, {@link #effMass}: the feet hang
 *       metres below the body's centre of mass, so sideways the body answers with a fraction of its mass (offline walker:
 *       4 m below a 5 x 2 x 8 block body, 3.5 t of 40 t). Gains set from the whole mass made the roll mode reverse its
 *       sign every 1/60 s step (feet scuffing sideways at 7 m/s, the body yawing off); the friction gains therefore
 *       scale with m<sub>t</sub> / dt and the normal damping is capped at half m<sub>n</sub> / dt - the same rule as the
 *       wheels' (VW-4: friction never reverses the slip within one step).</li>
 * </ul>
 * Plain doubles, no game classes: the offline walker test runs exactly this. Top-level class.
 */
public final class LimbFootContact {
	/** Static load sag (m) the normal stiffness is set for, damping ratio, friction coefficient, peak load / static load. */
	public static final double SAG = 0.05, DAMPING = 1.0, MU = 0.9, PEAK = 3.0, G = 9.81;
	/** Friction: share of the slip velocity removed per step, share of the anchor offset pulled back per step². */
	public static final double KAPPA_V = 0.3, KAPPA_P = 0.05;
	/**
	 * R2: deeper than this (blocks) the foot is not on that ground but beside it - in a step, a wall, a tree trunk (the
	 * ground is one column's top; a foot swung into the next column up is "under" it by up to a block): no force (it
	 * would have shoved the body a block up), the foot passes until it comes down on a top. A foot on its ground sinks
	 * {@link #SAG} at static load, a hard landing a few tenths.
	 */
	public static final double MAX_DEPTH = 0.8;
	/**
	 * R2: a contact whose normal points up at least this much (cosine) holds the foot like ground (a top, a rounded
	 * edge: normal force up, friction); a steeper one is a side (a step's riser, a log, a wall, a trunk): pushed straight
	 * out along the normal, no friction.
	 */
	public static final double UP_COS = 0.7;

	private LimbFootContact() {}

	/**
	 * R3d: what one of {@code feet} feet's friction takes of the body: its effective mass (mT) divided by this. Each foot's
	 * friction ({@link #KAPPA_V}, {@link #KAPPA_P}) corrects the slip of the whole body at that point as if it held it
	 * alone - tuned on four legs (1 up to four feet); n feet down correct n times that a physics step (six: 1.8 of the
	 * slip; eight 2.4). Real client: a hexapod standing after a walk rocked front to back (the front feet's load and the
	 * hind feet's took turns every few ticks) and slid 0.4 m/s along its heading, an octopod 0.3; offline (the body's
	 * velocity read within the same step) it held.
	 */
	public static double frictionShare(int feet) {
		return Math.max(1.0, (feet - 1) / 3.0);
	}

	/** {k, c, maxN} for a foot of a body of mass m standing on {@code support} feet. */
	public static double[] gains(double mass, int support) {
		int n = Math.max(1, support);
		double w = mass * G / n, k = w / SAG, c = 2.0 * DAMPING * Math.sqrt(k * mass / n);
		return new double[] {k, c, PEAK * w};
	}

	/**
	 * Effective mass of the body at a point r (from its centre of mass, world) along unit direction (nx, ny, nz):
	 * 1 / (1/m + (r × n)·I⁻¹(r × n)); {@code invI} world-frame inverse inertia, row major (null = translation only).
	 */
	public static double effMass(double mass, double[] invI, double[] r, double nx, double ny, double nz) {
		double inv = 1.0 / mass;
		if (invI != null) {
			double cx = r[1] * nz - r[2] * ny, cy = r[2] * nx - r[0] * nz, cz = r[0] * ny - r[1] * nx;
			double ix = invI[0] * cx + invI[1] * cy + invI[2] * cz, iy = invI[3] * cx + invI[4] * cy + invI[5] * cz,
					iz = invI[6] * cx + invI[7] * cy + invI[8] * cz;
			inv += Math.max(0.0, cx * ix + cy * iy + cz * iz);
		}
		return 1.0 / inv;
	}

	/**
	 * R2: the foot (sphere, centre p, radius r, world) against the block columns around it ({@code tops}: 3 x 3 column tops,
	 * world y, row major (dz + 1) * 3 + (dx + 1) around column cx / cz, NaN = none). Each column is a box up to its top;
	 * the nearest point of each box to the centre gives a contact where it is closer than r:
	 * <ul>
	 *   <li>contacts facing up ({@link #UP_COS}): the deepest is the foot's ground - {@link #step(double[], double[], double,
	 *       double, double[], double, double, double, double[])} with the flat ground that gives the same depth (a foot on
	 *       a step's edge rests on the rounded edge, not on the column under its centre);</li>
	 *   <li>a centre inside a column (below its top): that column's top, unless deeper than {@link #MAX_DEPTH};</li>
	 *   <li>side contacts: the deepest pushes the foot straight out, N = k·d − c·(v·n), at most the peak load, no
	 *       friction (offline: a stance foot that slid a fifth of a block into a log's column stood on nothing, the
	 *       corner dropped and the walker fell; a swinging foot that hits a riser now stubs on it instead of passing
	 *       into it).</li>
	 * </ul>
	 */
	public static double[] step(double[] p, double[] v, int cx, int cz, double[] tops, double radius, double[] gains, double mN, double mT,
			double dt, double[] anchor) {
		double up = Double.NaN, side = 0.0, nx = 0.0, ny = 0.0, nz = 0.0;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				double h = tops == null || tops.length < 9 ? Double.NaN : tops[(dz + 1) * 3 + dx + 1];
				if (!Double.isFinite(h)) {
					continue;
				}
				double x0 = cx + dx, z0 = cz + dz;
				double qx = Math.max(x0, Math.min(x0 + 1.0, p[0])), qz = Math.max(z0, Math.min(z0 + 1.0, p[2])), qy = Math.min(p[1], h);
				double ex = p[0] - qx, ey = p[1] - qy, ez = p[2] - qz;
				double dist = Math.sqrt(ex * ex + ey * ey + ez * ez);
				if (dist == 0.0) {
					// centre inside the column (or on its top): its top is the ground (too deep: beside it, see MAX_DEPTH)
					if (!(h - (p[1] - radius) > MAX_DEPTH)) {
						up = Double.isFinite(up) ? Math.max(up, h) : h;
					}
					continue;
				}
				if (dist >= radius) {
					continue;
				}
				double d = radius - dist;
				if (ey / dist >= UP_COS) {
					double g = p[1] - radius + d;
					up = Double.isFinite(up) ? Math.max(up, g) : g;
				} else if (d > side) {
					side = d;
					nx = ex / dist;
					ny = ey / dist;
					nz = ez / dist;
				}
			}
		}
		double[] f = step(p, v, up, radius, gains, mN, mT, dt, anchor);
		if (side > 0.0) {
			double c = Math.min(gains[1], 0.5 * mT / dt);
			double n = Math.min(gains[2], Math.max(0.0, gains[0] * side - c * (v[0] * nx + v[1] * ny + v[2] * nz)));
			f[0] += n * nx;
			f[1] += n * ny;
			f[2] += n * nz;
		}
		return f;
	}

	/**
	 * Force on the body at the foot {fx, fy, fz} (world frame); {@code anchor} {x, z, set (1 / 0)} is the foot's
	 * friction anchor, kept between steps (updated here). Ground height NaN = no ground under the foot. {@code mN} /
	 * {@code mT}: effective masses at the foot (vertical / sideways), dt: the physics step (s).
	 */
	public static double[] step(double[] p, double[] v, double ground, double radius, double[] gains, double mN, double mT, double dt,
			double[] anchor) {
		double d = Double.isFinite(ground) ? ground - (p[1] - radius) : -1.0;
		if (!(d > 0.0) || d > MAX_DEPTH) {
			anchor[2] = 0.0;
			return new double[] {0.0, 0.0, 0.0};
		}
		double c = Math.min(gains[1], 0.5 * mN / dt);
		double n = Math.min(gains[2], Math.max(0.0, gains[0] * d - c * v[1]));
		if (anchor[2] == 0.0) {
			anchor[0] = p[0];
			anchor[1] = p[2];
			anchor[2] = 1.0;
		}
		double cv = KAPPA_V * mT / dt, kp = KAPPA_P * mT / (dt * dt);
		double fx = -kp * (p[0] - anchor[0]) - cv * v[0], fz = -kp * (p[2] - anchor[1]) - cv * v[2];
		double ft = Math.hypot(fx, fz), cap = MU * n;
		if (ft > cap) {
			// sliding: as much friction as there is, the anchor moves to where that much would hold it
			double s = ft > 0.0 ? cap / ft : 0.0;
			fx *= s;
			fz *= s;
			anchor[0] = p[0] + (fx + cv * v[0]) / kp;
			anchor[1] = p[2] + (fz + cv * v[2]) / kp;
		}
		return new double[] {fx, n, fz};
	}
}
