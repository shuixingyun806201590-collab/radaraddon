package com.yourname.radaraddon.airc;

/**
 * AIRC: the still-water attitude of a hull (height, heel, trim where lift equals weight and no torque is left) and its stability
 * (righting arm, metacentric height) from {@link AircHydro}, for the damage-control screen, the takeover check and the tests. The
 * water volumes are fixed while the attitude is searched, so the water moves to the low side inside its units and the free-surface
 * loss is in the answer. Not for the physics step (many hydrostatic evaluations a call). One instance per hull and thread; top-level.
 */
public final class AircStability {
	private final AircTopology t;
	private final double[] water, level;
	private final double mass, cx, cy, cz, density, envelope, flooded;
	private final int longAxis;
	private final AircForce f = new AircForce();
	private final double[] arm = new double[3];

	/**
	 * @param water    m3 of water in each pool (not changed)
	 * @param mass     kg
	 * @param density  kg/m3 the sea counts for (1000 * the hull's buoyancy scale)
	 * @param longAxis 0 = the hull lies along grid x, 2 = along grid z
	 */
	public AircStability(AircTopology t, double[] water, double mass, double cx, double cy, double cz, double density, int longAxis) {
		if (!(mass > 0) || !(density > 0)) throw new IllegalArgumentException("mass " + mass + " density " + density);
		this.t = t;
		this.water = water;
		this.level = new double[t.pools()];
		this.mass = mass;
		this.cx = cx;
		this.cy = cy;
		this.cz = cz;
		this.density = density;
		this.longAxis = longAxis == 2 ? 2 : 0;
		this.envelope = t.envelopeVolume();
		double w = 0;
		for (int q = 0; q < Math.min(t.pools(), water.length); q++) if (water[q] > 0) w += Math.min(water[q], t.poolVolume[q]);
		this.flooded = w;
	}

	/** The most hydrostatic evaluations one {@link #solve} may spend. */
	public static final int MAX_EVALUATIONS = 6000;
	private static final double CAPSIZED_UP = Math.cos(Math.toRadians(80));
	private int evaluations;

	/**
	 * r[0] = (lift - weight) / weight; r[1], r[2] = the torques that do work on the heel and on the trim, as arms in metres (torque /
	 * weight). The heel turns the hull about its own long axis, the trim then turns it about the other horizontal axis of the world,
	 * so r[1] is the torque about the ship's long axis and r[2] the torque about that world axis (seen in ship axes: with the hull on
	 * its side, the ship's own second axis is vertical and carries no torque at all).
	 */
	public void residual(double height, double heel, double trim, double[] r) {
		evaluations++;
		AircPose p = AircPose.ofAngles(heel, trim, longAxis, cx, cy, cz, height);
		AircHydro.buoyancy(t, p, f);
		AircHydro.floodWeight(t, water, p, level, f);
		f.armCross(p, cx, cy, cz, arm);
		double k = density / mass, ch = Math.cos(heel), sh = Math.sin(heel);
		r[0] = k * f.netVol() - 1;
		if (longAxis == 0) {
			r[1] = k * arm[0];
			r[2] = k * (arm[1] * sh + arm[2] * ch);
		} else {
			r[1] = k * arm[2];
			r[2] = k * (arm[0] * ch - arm[1] * sh);
		}
	}

	/** kg the hull can still carry. */
	public double reserve() {
		return density * (envelope - flooded) - mass;
	}

	/**
	 * The height at which lift equals weight for fixed angles: Newton with the waterplane as the slope, inside a bisection bracket
	 * (the lift only falls as the hull rises).
	 */
	public double heightFor(double heel, double trim) {
		AircPose p = AircPose.ofAngles(heel, trim, longAxis, cx, cy, cz, 0);
		double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
		for (int c = 0; c < 8; c++) {
			double h = p.height((c & 1) != 0 ? t.nx : 0, (c & 2) != 0 ? t.ny : 0, (c & 4) != 0 ? t.nz : 0);
			lo = Math.min(lo, h);
			hi = Math.max(hi, h);
		}
		// at a: the whole grid is under water (lift >= weight when it floats); at b: all of it above
		double a = -hi - 1, b = -lo + 1, m = 0.5 * (a + b);
		double[] r = new double[3];
		for (int i = 0; i < 200 && b - a > 1.0e-13; i++) {
			residual(m, heel, trim, r);
			if (Math.abs(r[0]) < 1.0e-14) return m;
			if (r[0] > 0) a = m;
			else b = m;
			// d r0 / d height = -density * waterplane / mass
			double slope = density * f.waterplane / mass;
			double next = slope > 0 ? m + r[0] / slope : Double.NaN;
			m = next > a && next < b ? next : 0.5 * (a + b);
		}
		return m;
	}

	/** The attitude at rest, started from upright (or from {@code guess}). */
	public AircEquilibrium solve(AircEquilibrium guess) {
		AircEquilibrium e = new AircEquilibrium();
		e.reserve = reserve();
		e.floats = e.reserve > 0;
		if (!e.floats) return e;
		double heel = guess != null && guess.floats ? guess.heel : 0, trim = guess != null && guess.floats ? guess.trim : 0;
		double h = heightFor(heel, trim);
		double[] r = new double[3], rp = new double[3], rm = new double[3], k = new double[9];
		final double dh = 1.0e-5, da = 1.0e-6;
		evaluations = 0;
		for (int it = 0; it < 400; it++) {
			if (evaluations > MAX_EVALUATIONS) {
				e.exhausted = true;
				break;
			}
			e.iterations = it + 1;
			residual(h, heel, trim, r);
			// K = -dr/dq, the stiffness: columns height, heel, trim
			for (int c = 0; c < 3; c++) {
				double step = c == 0 ? dh : da;
				residual(h + (c == 0 ? step : 0), heel + (c == 1 ? step : 0), trim + (c == 2 ? step : 0), rp);
				residual(h - (c == 0 ? step : 0), heel - (c == 1 ? step : 0), trim - (c == 2 ? step : 0), rm);
				for (int row = 0; row < 3; row++) k[row * 3 + c] = -(rp[row] - rm[row]) / (2 * step);
			}
			// restoring = positive definite (leading minors). The angles are judged at free heave: heeling at constant displacement,
			// the stiffness that counts is k44 - k41 k14 / k11, not k44 alone
			double det = k[0] * (k[4] * k[8] - k[5] * k[7]) - k[1] * (k[3] * k[8] - k[5] * k[6]) + k[2] * (k[3] * k[7] - k[4] * k[6]);
			double heelStiff = k[0] > 0 ? k[4] - k[1] * k[3] / k[0] : k[4], trimStiff = k[0] > 0 ? k[8] - k[2] * k[6] / k[0] : k[8];
			boolean restoring = k[0] > 0 && heelStiff > 0 && trimStiff > 0 && det > 0;
			boolean small = Math.abs(r[0]) < 1.0e-10 && Math.abs(r[1]) < 1.0e-9 && Math.abs(r[2]) < 1.0e-9;
			if (small && restoring) {
				e.converged = true;
				e.stable = true;
				break;
			}
			if (!restoring) {
				// on a crest of the energy (negative stiffness): walk down it, the torque says which way; dead level, pick a side
				if (!(heelStiff > 0)) heel += (r[1] < 0 ? -1 : 1) * 0.02;
				if (!(trimStiff > 0)) trim += (r[2] < 0 ? -1 : 1) * 0.02;
				if (heelStiff > 0 && trimStiff > 0) heel += (r[1] < 0 ? -1 : 1) * 0.02;
				if (Math.abs(heel) > 2 * Math.PI || Math.abs(trim) > Math.PI) break;
				h = heightFor(heel, trim);
				continue;
			}
			double[] d = solve3(k, r);
			if (d == null) break;
			double s = 1;
			s = Math.min(s, 0.5 / Math.max(0.5, Math.abs(d[0])));
			s = Math.min(s, 0.1 / Math.max(0.1, Math.abs(d[1])));
			s = Math.min(s, 0.1 / Math.max(0.1, Math.abs(d[2])));
			double norm = norm(r);
			boolean moved = false;
			for (int bt = 0; bt < 12; bt++) {
				residual(h + s * d[0], heel + s * d[1], trim + s * d[2], rp);
				if (norm(rp) < norm || norm < 1.0e-18) {
					h += s * d[0];
					heel += s * d[1];
					trim += s * d[2];
					moved = true;
					break;
				}
				s *= 0.5;
			}
			if (!moved) {
				// at rounding level
				e.converged = norm < 1.0e-12;
				e.stable = e.converged;
				break;
			}
		}
		e.height = h;
		// the same attitude within one turn
		heel = Math.IEEEremainder(heel, 2 * Math.PI);
		e.heel = heel;
		e.trim = trim;
		e.evaluations = evaluations;
		AircPose p = AircPose.ofAngles(heel, trim, longAxis, cx, cy, cz, h);
		// by heel, by trim or by both: the hull's up is more than 80 degrees off the world's
		e.capsized = p.uy < CAPSIZED_UP;
		AircHydro.buoyancy(t, p, f);
		e.displaced = f.dispVol;
		return e;
	}

	/**
	 * The righting arm (m) at {@code heel} added to the attitude, at the height where lift equals weight, trim kept: positive = the
	 * hull comes back. It is the righting moment over the whole displacement's weight (the hull and the water in it), as a naval
	 * architect's GZ.
	 */
	public double gz(AircEquilibrium at, double heel) {
		double[] r = new double[3];
		double a = at.heel + heel;
		residual(heightFor(a, at.trim), a, at.trim, r);
		return -r[1] * mass / (mass + density * flooded);
	}

	/** The metacentric height (m) at the attitude: the slope of the righting arm, by a central difference of half a degree. */
	public double gm(AircEquilibrium at) {
		double d = Math.toRadians(0.5);
		return (gz(at, d) - gz(at, -d)) / (2 * d);
	}

	private static double norm(double[] r) {
		return r[0] * r[0] + r[1] * r[1] + r[2] * r[2];
	}

	/** k * d = r by Cramer's rule; null when singular. */
	private static double[] solve3(double[] k, double[] r) {
		double a = k[0], b = k[1], c = k[2], d = k[3], e = k[4], f = k[5], g = k[6], h = k[7], i = k[8];
		double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
		if (!(Math.abs(det) > 1.0e-300) || !Double.isFinite(det)) return null;
		double x = (r[0] * (e * i - f * h) - b * (r[1] * i - f * r[2]) + c * (r[1] * h - e * r[2])) / det;
		double y = (a * (r[1] * i - f * r[2]) - r[0] * (d * i - f * g) + c * (d * r[2] - r[1] * g)) / det;
		double z = (a * (e * r[2] - r[1] * h) - b * (d * r[2] - r[1] * g) + r[0] * (d * h - e * g)) / det;
		return new double[]{x, y, z};
	}
}
