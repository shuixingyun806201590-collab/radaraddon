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

	// ---- VFX-HIT-2 -------------------------------------------------------------------------------------------------

	/** Exit walk (card 3.2): step, longest walk, how far to look for the first solid cell, exit when the hit block is gone. */
	public static final double EXIT_STEP = 0.25, EXIT_MAX = 8.0, EXIT_LOOK = 1.5, EXIT_GONE = 0.5;
	public static final int FACE_UNKNOWN = -1;

	/**
	 * Back face of the armour a round went through, as a distance along its direction from the hit point (blocks), or -1
	 * when there is none: no direction, still solid after {@link #EXIT_MAX}, or an unloaded cell on the way. When no solid
	 * cell is met within {@link #EXIT_LOOK} (the plate it went through is already gone) the exit is {@link #EXIT_GONE}.
	 */
	public static double exitDistance(double px, double py, double pz, double[] dir, HitVfxCells cells) {
		double[] d = unit(dir[0], dir[1], dir[2]);
		if (!known(d) || cells == null) return -1;
		boolean inside = false;
		for (double t = 0.05; t <= EXIT_MAX; t += EXIT_STEP) {
			int c = cells.at((int) Math.floor(px + d[0] * t), (int) Math.floor(py + d[1] * t), (int) Math.floor(pz + d[2] * t));
			if (c == HitVfxCells.UNLOADED) return -1;
			if (!inside) {
				if (c == HitVfxCells.SOLID) inside = true;
				else if (t > EXIT_LOOK) return EXIT_GONE;
			} else if (c != HitVfxCells.SOLID) {
				return t;
			}
		}
		return -1;
	}

	/** Exit on the wire: 1/16 block, 0..254; 255 = none. */
	public static int qExit(double t) {
		if (!(t >= 0) || !Double.isFinite(t)) return 255;
		return (int) Math.min(254, Math.round(t * 16.0));
	}

	public static double dqExit(int b) {
		int v = b & 255;
		return v == 255 ? -1 : v / 16.0;
	}

	/**
	 * Block face (vanilla Direction 3D data value: down 0, up 1, north 2, south 3, west 4, east 5) of a normal that is
	 * axis-aligned (one component at least 0.99), else {@link #FACE_UNKNOWN}.
	 */
	public static int face(double[] n) {
		if (n == null) return FACE_UNKNOWN;
		if (Math.abs(n[1]) >= 0.99) return n[1] > 0 ? 1 : 0;
		if (Math.abs(n[2]) >= 0.99) return n[2] > 0 ? 3 : 2;
		if (Math.abs(n[0]) >= 0.99) return n[0] > 0 ? 5 : 4;
		return FACE_UNKNOWN;
	}

	/** Face of the axis a vector runs along most, if that component is at least {@code min} of a unit vector; else unknown. */
	public static int dominantFace(double[] v, double min) {
		double[] u = unit(v[0], v[1], v[2]);
		if (!known(u)) return FACE_UNKNOWN;
		double ax = Math.abs(u[0]), ay = Math.abs(u[1]), az = Math.abs(u[2]);
		if (ay >= ax && ay >= az) return ay >= min ? (u[1] > 0 ? 1 : 0) : FACE_UNKNOWN;
		if (az >= ax) return az >= min ? (u[2] > 0 ? 3 : 2) : FACE_UNKNOWN;
		return ax >= min ? (u[0] > 0 ? 5 : 4) : FACE_UNKNOWN;
	}

	/** Unit normal of a face (see {@link #face}); null when unknown. */
	public static double[] faceNormal(int face) {
		switch (face) {
			case 0: return new double[]{0, -1, 0};
			case 1: return new double[]{0, 1, 0};
			case 2: return new double[]{0, 0, -1};
			case 3: return new double[]{0, 0, 1};
			case 4: return new double[]{-1, 0, 0};
			case 5: return new double[]{1, 0, 0};
			default: return null;
		}
	}

	/** Face tangents (u, v) with u x v = the face normal, so a quad a-b-c-d over +u, +v winds towards the outside. */
	public static double[][] faceAxes(int face) {
		double[] x = {1, 0, 0}, y = {0, 1, 0}, z = {0, 0, 1};
		switch (face) {
			case 5: return new double[][]{y, z};   // +X = Y x Z
			case 4: return new double[][]{z, y};   // -X = Z x Y
			case 1: return new double[][]{z, x};   // +Y = Z x X
			case 0: return new double[][]{x, z};   // -Y = X x Z
			case 3: return new double[][]{x, y};   // +Z = X x Y
			case 2: return new double[][]{y, x};   // -Z = Y x X
			default: return null;
		}
	}

	/**
	 * Decal centre along one face tangent: the hit point's coordinate, kept inside [cell, cell + 1] (the hit block's cell on
	 * that axis) by the half size, so a decal never hangs over the face's edge. Half sizes above 0.48 count as 0.48.
	 */
	public static double clampOnFace(double coord, double half, int cell) {
		double h = Math.min(0.48, Math.max(0.0, half));
		return Math.max(cell + h, Math.min(cell + 1 - h, coord));
	}

	/** How far a point may lie off a face plane and still count as on it ({@link #nearestFace}). */
	public static final double FACE_SNAP = 0.1;

	/**
	 * VFX-HIT-2 review 8.1-2: the face of block cell (bx, by, bz) a hit point lies on, for sources that know the struck block but
	 * not the face (RCWS, soldiers). The closest of the six face planes, among the faces turned against the incoming direction
	 * when that is known, if within {@link #FACE_SNAP} of the point; else {@link #FACE_UNKNOWN}. Point, cell and direction in one
	 * frame (the shipyard on a ship).
	 */
	public static int nearestFace(double px, double py, double pz, int bx, int by, int bz, double[] dir) {
		if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)) return FACE_UNKNOWN;
		double[] d = dir == null ? new double[]{0, 0, 0} : unit(dir[0], dir[1], dir[2]);
		boolean kd = known(d);
		double[] off = {py - by, by + 1 - py, pz - bz, bz + 1 - pz, px - bx, bx + 1 - px};   // distance to each face plane, face order
		int best = FACE_UNKNOWN;
		double bd = Double.POSITIVE_INFINITY;
		for (int f = 0; f < 6; f++) {
			if (kd && dot(faceNormal(f), d) >= 0) continue;   // a face the round could not have come in through
			double a = Math.abs(off[f]);
			if (a < bd) {
				bd = a;
				best = f;
			}
		}
		return bd <= FACE_SNAP ? best : FACE_UNKNOWN;
	}

	/**
	 * VFX-HIT-2 review 8.1-1: the far side of a sphere (centre c, radius r) along a ray from p, as a distance; -1 when the ray misses
	 * it or has no direction. The ground-turret armour is a sphere of radius 0.75 per contraption block, and those blocks are not in
	 * any level the exit walk can read, so a turret penetration's spall starts at the back of the struck block's sphere.
	 */
	public static double sphereExit(double[] p, double[] c, double[] dir, double r) {
		double[] u = unit(dir[0], dir[1], dir[2]);
		if (!known(u) || !(r > 0)) return -1;
		double[] f = {p[0] - c[0], p[1] - c[1], p[2] - c[2]};
		double b = dot(f, u), cc = dot(f, f) - r * r;
		double disc = b * b - cc;
		if (!(disc >= 0)) return -1;
		double t = -b + Math.sqrt(disc);
		return t >= 0 ? t : -1;
	}

	/** a + (b - a) t, normalised (t in [0, 1]). */
	public static double[] blend(double[] a, double[] b, double t) {
		return unit(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t);
	}
}
