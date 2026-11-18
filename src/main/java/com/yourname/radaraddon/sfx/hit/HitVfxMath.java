package com.yourname.radaraddon.sfx.hit;

/**
 * VFX-HIT-1 vector helpers (pure Java, no Minecraft types; card 3.4). Vectors are double[3].
 */
public final class HitVfxMath {
	/** CBC 5.8.2 AbstractCannonProjectile.clipAndDamage BOUNCE: next = v - n (n.v) * 1.7. */
	public static final double CBC_ELASTICITY = 1.7;

	private HitVfxMath() {}

	/** Wire quantisation of a unit component: signed byte, x127 (card 3.2). */
	public static byte q(double v) {
		if (!Double.isFinite(v)) return 0;
		long r = Math.round(v * 127.0);
		return (byte) Math.max(-127, Math.min(127, r));
	}

	public static float dq(int b) {
		return (byte) b / 127f;
	}

	public static double len(double[] v) {
		return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
	}

	public static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	/** Unit vector, or {0,0,0} when too short / not finite. */
	public static double[] unit(double x, double y, double z) {
		double l = Math.sqrt(x * x + y * y + z * z);
		if (!(l > 1.0e-6) || !Double.isFinite(l)) return new double[]{0, 0, 0};
		return new double[]{x / l, y / l, z / l};
	}

	public static boolean known(double[] v) {
		return len(v) > 0.5;
	}

	/**
	 * The face normal the effects come off: unknown -> the reverse of the incoming direction (or up when that is unknown too);
	 * always facing back against the incoming direction.
	 */
	public static double[] fixNormal(double[] dir, double[] n) {
		double[] d = unit(dir[0], dir[1], dir[2]);
		double[] m = unit(n[0], n[1], n[2]);
		if (!known(m)) m = known(d) ? new double[]{-d[0], -d[1], -d[2]} : new double[]{0, 1, 0};
		if (known(d) && dot(m, d) > 0) m = new double[]{-m[0], -m[1], -m[2]};
		return m;
	}

	/** Incoming direction: as given, or into the face when unknown. */
	public static double[] fixDir(double[] dir, double[] fixedNormal) {
		double[] d = unit(dir[0], dir[1], dir[2]);
		return known(d) ? d : new double[]{-fixedNormal[0], -fixedNormal[1], -fixedNormal[2]};
	}

	/** CBC's bounce direction (unit); falls back to the normal when the result vanishes. */
	public static double[] reflect(double[] d, double[] n) {
		double k = dot(n, d) * CBC_ELASTICITY;
		double[] r = unit(d[0] - n[0] * k, d[1] - n[1] * k, d[2] - n[2] * k);
		return known(r) ? r : new double[]{n[0], n[1], n[2]};
	}

	/** Two unit vectors perpendicular to a (and to each other). */
	public static double[][] basis(double[] a) {
		double[] h = Math.abs(a[1]) < 0.9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0};
		double[] u = unit(a[1] * h[2] - a[2] * h[1], a[2] * h[0] - a[0] * h[2], a[0] * h[1] - a[1] * h[0]);
		double[] v = new double[]{a[1] * u[2] - a[2] * u[1], a[2] * u[0] - a[0] * u[2], a[0] * u[1] - a[1] * u[0]};
		return new double[][]{u, v};
	}

	/**
	 * Uniform random direction within {@code halfAngle} (radians) of {@code axis}; u1, u2 in [0, 1).
	 * halfAngle = pi/2 gives the hemisphere.
	 */
	public static double[] cone(double[] axis, double halfAngle, double u1, double u2) {
		double cosMax = Math.cos(Math.max(0.0, Math.min(Math.PI, halfAngle)));
		double c = 1.0 - u1 * (1.0 - cosMax);
		double s = Math.sqrt(Math.max(0.0, 1.0 - c * c));
		double phi = u2 * 2.0 * Math.PI;
		double[][] b = basis(axis);
		double x = Math.cos(phi) * s, y = Math.sin(phi) * s;
		return unit(axis[0] * c + b[0][0] * x + b[1][0] * y,
				axis[1] * c + b[0][1] * x + b[1][1] * y,
				axis[2] * c + b[0][2] * x + b[1][2] * y);
	}

	/** a + (b - a) t, normalised (t in [0, 1]). */
	public static double[] blend(double[] a, double[] b, double t) {
		return unit(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t);
	}
}
