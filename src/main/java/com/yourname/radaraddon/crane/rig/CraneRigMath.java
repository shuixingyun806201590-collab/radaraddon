package com.yourname.radaraddon.crane.rig;

/**
 * RIG-0 (PL-013 flat crane): orientation maths for a crane part, plain doubles - no JOML, no game classes - so the
 * offline test runs exactly this. Conventions (fixed by the RIG-0 card, checked against Create 0.5.1 bytecode):
 * <ul>
 *   <li>A part's rotation R maps its local frame to the world (about the pivot, its local block (0,0,0) centre):
 *       applyRotation(v) = R·v, reverseRotation(v) = Rᵀ·v.</li>
 *   <li>Create's collision matrix ({@code ContraptionRotationState.asMatrix} = Rx(−x)·Ry(−y)·Rz(−z), world → local) must
 *       be Rᵀ, so the state's angles (x, y, z) solve Rz(z)·Ry(y)·Rx(x) = R.</li>
 *   <li>Of the two solutions: one that is a pure yaw (x = z = 0) always wins - otherwise Create treats the part as
 *       tilted ({@code hasVerticalRotation}) and stops grounding players standing on it; then the one nearest the last
 *       tick's angles (Create turns a seated player's view by the yRotation change, so a branch jump would swing it);
 *       with no history, the smaller |x| + |z|.</li>
 * </ul>
 * Quaternions are {w, x, y, z}; matrices row-major double[9]; angles in degrees. Top-level class.
 */
public final class CraneRigMath {
	private CraneRigMath() {}

	/** |cos y| below this: gimbal lock (y = ±90°), x is set to 0. */
	static final double GIMBAL = 1.0e-9;

	public static final double[] IDENTITY = {1.0, 0.0, 0.0, 0.0};

	/** Rotation of {@code deg} degrees about the axis (ax, ay, az) (any length &gt; 0; identity if zero). */
	public static double[] axisAngle(double ax, double ay, double az, double deg) {
		double n = Math.sqrt(ax * ax + ay * ay + az * az);
		if (n < 1.0e-12 || !Double.isFinite(n) || !Double.isFinite(deg)) {
			return IDENTITY.clone();
		}
		double h = Math.toRadians(deg) * 0.5, s = Math.sin(h) / n;
		return new double[] {Math.cos(h), ax * s, ay * s, az * s};
	}

	/** a·b (apply b first, then a). */
	public static double[] mul(double[] a, double[] b) {
		return new double[] {
				a[0] * b[0] - a[1] * b[1] - a[2] * b[2] - a[3] * b[3],
				a[0] * b[1] + a[1] * b[0] + a[2] * b[3] - a[3] * b[2],
				a[0] * b[2] - a[1] * b[3] + a[2] * b[0] + a[3] * b[1],
				a[0] * b[3] + a[1] * b[2] - a[2] * b[1] + a[3] * b[0]};
	}

	public static double[] conjugate(double[] q) {
		return new double[] {q[0], -q[1], -q[2], -q[3]};
	}

	/** Unit length (identity for a zero or non-finite quaternion). */
	public static double[] normalize(double[] q) {
		double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
		if (!(n > 1.0e-12) || !Double.isFinite(n)) {
			return IDENTITY.clone();
		}
		return new double[] {q[0] / n, q[1] / n, q[2] / n, q[3] / n};
	}

	/** Shortest-arc spherical interpolation, t in [0, 1]; the result is unit length. */
	public static double[] slerp(double[] a, double[] b, double t) {
		double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
		double[] e = b;
		if (dot < 0.0) {
			dot = -dot;
			e = new double[] {-b[0], -b[1], -b[2], -b[3]};
		}
		double wa, wb;
		if (dot > 0.9995) {
			wa = 1.0 - t;
			wb = t;
		} else {
			double th = Math.acos(Math.min(1.0, dot)), s = Math.sin(th);
			wa = Math.sin((1.0 - t) * th) / s;
			wb = Math.sin(t * th) / s;
		}
		return normalize(new double[] {wa * a[0] + wb * e[0], wa * a[1] + wb * e[1], wa * a[2] + wb * e[2],
				wa * a[3] + wb * e[3]});
	}

	/** Rotation matrix R of a unit quaternion (row-major). */
	public static double[] matrix(double[] q) {
		double w = q[0], x = q[1], y = q[2], z = q[3];
		return new double[] {
				1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y),
				2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x),
				2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)};
	}

	/** Unit quaternion of a rotation matrix (row-major). */
	public static double[] quaternion(double[] m) {
		double tr = m[0] + m[4] + m[8];
		double w, x, y, z;
		if (tr > 0.0) {
			double s = Math.sqrt(tr + 1.0) * 2.0;
			w = 0.25 * s;
			x = (m[7] - m[5]) / s;
			y = (m[2] - m[6]) / s;
			z = (m[3] - m[1]) / s;
		} else if (m[0] > m[4] && m[0] > m[8]) {
			double s = Math.sqrt(1.0 + m[0] - m[4] - m[8]) * 2.0;
			w = (m[7] - m[5]) / s;
			x = 0.25 * s;
			y = (m[1] + m[3]) / s;
			z = (m[2] + m[6]) / s;
		} else if (m[4] > m[8]) {
			double s = Math.sqrt(1.0 + m[4] - m[0] - m[8]) * 2.0;
			w = (m[2] - m[6]) / s;
			x = (m[1] + m[3]) / s;
			y = 0.25 * s;
			z = (m[5] + m[7]) / s;
		} else {
			double s = Math.sqrt(1.0 + m[8] - m[0] - m[4]) * 2.0;
			w = (m[3] - m[1]) / s;
			x = (m[2] + m[6]) / s;
			y = (m[5] + m[7]) / s;
			z = 0.25 * s;
		}
		return normalize(new double[] {w, x, y, z});
	}

	/** R·v (local → world, about the pivot). */
	public static double[] rotate(double[] q, double vx, double vy, double vz) {
		double[] m = matrix(q);
		return new double[] {m[0] * vx + m[1] * vy + m[2] * vz, m[3] * vx + m[4] * vy + m[5] * vz,
				m[6] * vx + m[7] * vy + m[8] * vz};
	}

	/** Rᵀ·v (world → local, about the pivot). */
	public static double[] unrotate(double[] q, double vx, double vy, double vz) {
		double[] m = matrix(q);
		return new double[] {m[0] * vx + m[3] * vy + m[6] * vz, m[1] * vx + m[4] * vy + m[7] * vz,
				m[2] * vx + m[5] * vy + m[8] * vz};
	}

	/**
	 * Create collision angles {x, y, z} (degrees) for rotation R: Rz(z)·Ry(y)·Rx(x) = R, i.e. Create's
	 * Rx(−x)·Ry(−y)·Rz(−z) = Rᵀ. The solution with the smaller |x| + |z| is returned; at gimbal lock x = 0.
	 */
	public static double[] createAngles(double[] q) {
		return createAngles(q, null);
	}

	/** As {@link #createAngles(double[])}, keeping to the branch nearest {@code prev} (null: none) unless one is a pure yaw. */
	public static double[] createAngles(double[] q, double[] prev) {
		double[] m = matrix(q);
		double sy = Math.max(-1.0, Math.min(1.0, -m[6]));
		double y = Math.asin(sy), cy = Math.cos(y);
		if (Math.abs(cy) < GIMBAL) {
			// x and z turn about the same axis: put it all into z (R01 = -sin z, R11 = cos z when x = 0)
			double z = Math.atan2(-m[1], m[4]);
			return new double[] {0.0, Math.toDegrees(y), wrap(Math.toDegrees(z))};
		}
		double x = Math.toDegrees(Math.atan2(m[7], m[8]));
		double z = Math.toDegrees(Math.atan2(m[3], m[0]));
		double yd = Math.toDegrees(y);
		double x2 = wrap(x + 180.0), y2 = wrap(180.0 - yd), z2 = wrap(z + 180.0);
		x = wrap(x);
		z = wrap(z);
		double[] a = {x, wrap(yd), z}, b = {x2, y2, z2};
		boolean yawA = Math.abs(x) + Math.abs(z) < 1.0e-6, yawB = Math.abs(x2) + Math.abs(z2) < 1.0e-6;
		if (yawA != yawB) {
			return yawA ? a : b;
		}
		if (prev != null) {
			return distance(b, prev) < distance(a, prev) - 1.0e-9 ? b : a;
		}
		return Math.abs(x2) + Math.abs(z2) < Math.abs(x) + Math.abs(z) - 1.0e-9 ? b : a;
	}

	/** Sum of the wrapped differences of two angle triples. */
	static double distance(double[] a, double[] b) {
		return Math.abs(wrap(a[0] - b[0])) + Math.abs(wrap(a[1] - b[1])) + Math.abs(wrap(a[2] - b[2]));
	}

	/** The matrix Create builds from angles {x, y, z}: Rx(−x)·Ry(−y)·Rz(−z) (row-major); equals Rᵀ for createAngles. */
	public static double[] createMatrix(double[] a) {
		return mul3(mul3(rx(-a[0]), ry(-a[1])), rz(-a[2]));
	}

	/** The 24 right-angle rotations (signed permutation matrices with determinant +1), row-major. */
	static final double[][] QUARTERS = quarters();

	/** Nearest of the 24 right-angle rotations to q (largest Σ M_ij·R_ij, i.e. smallest Frobenius distance). */
	public static double[] snapQuarter(double[] q) {
		double[] m = matrix(q);
		double[] best = QUARTERS[0];
		double bestScore = Double.NEGATIVE_INFINITY;
		for (double[] c : QUARTERS) {
			double score = 0.0;
			for (int i = 0; i < 9; i++) {
				score += c[i] * m[i];
			}
			if (score > bestScore) {
				bestScore = score;
				best = c;
			}
		}
		return quaternion(best);
	}

	private static double[][] quarters() {
		int[][] perms = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
		double[][] out = new double[24][];
		int n = 0;
		for (int[] p : perms) {
			for (int signs = 0; signs < 8; signs++) {
				double[] m = new double[9];
				for (int r = 0; r < 3; r++) {
					m[r * 3 + p[r]] = ((signs >> r) & 1) == 0 ? 1.0 : -1.0;
				}
				if (det(m) > 0.0) {
					out[n++] = m;
				}
			}
		}
		return out;
	}

	/**
	 * A single-axis whole quarter turn: {axis (0 = X, 1 = Y, 2 = Z), quarters (1..3)}, {-1, 0} for identity, null for
	 * anything else (two axes, or not a right angle within 0.01°).
	 */
	public static int[] singleAxisQuarter(double[] q) {
		double[] u = normalize(q);
		if (u[0] < 0.0) {
			u = new double[] {-u[0], -u[1], -u[2], -u[3]};
		}
		double tol = Math.sin(Math.toRadians(0.01) * 0.5);
		if (Math.abs(u[1]) < tol && Math.abs(u[2]) < tol && Math.abs(u[3]) < tol) {
			return new int[] {-1, 0};
		}
		for (int a = 0; a < 3; a++) {
			boolean other = false;
			for (int b = 0; b < 3; b++) {
				if (b != a && Math.abs(u[b + 1]) >= tol) {
					other = true;
				}
			}
			if (other) {
				continue;
			}
			double deg = Math.toDegrees(2.0 * Math.atan2(u[a + 1], u[0]));
			double quarters = deg / 90.0;
			long k = Math.round(quarters);
			if (Math.abs(quarters - k) * 90.0 < 0.01) {
				int qk = (int) Math.floorMod(k, 4L);
				return qk == 0 ? new int[] {-1, 0} : new int[] {a, qk};
			}
		}
		return null;
	}

	/** Largest |a - b| over the entries of two row-major matrices. */
	public static double maxDiff(double[] a, double[] b) {
		double d = 0.0;
		for (int i = 0; i < 9; i++) {
			d = Math.max(d, Math.abs(a[i] - b[i]));
		}
		return d;
	}

	public static double[] transpose(double[] m) {
		return new double[] {m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]};
	}

	/** Angle folded into (-180, 180]. */
	public static double wrap(double deg) {
		double d = deg % 360.0;
		if (d <= -180.0) {
			d += 360.0;
		} else if (d > 180.0) {
			d -= 360.0;
		}
		return d;
	}

	static double[] rx(double deg) {
		double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
		return new double[] {1, 0, 0, 0, c, -s, 0, s, c};
	}

	static double[] ry(double deg) {
		double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
		return new double[] {c, 0, s, 0, 1, 0, -s, 0, c};
	}

	static double[] rz(double deg) {
		double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
		return new double[] {c, -s, 0, s, c, 0, 0, 0, 1};
	}

	static double[] mul3(double[] a, double[] b) {
		double[] o = new double[9];
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 3; c++) {
				o[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c];
			}
		}
		return o;
	}

	static double det(double[] m) {
		return m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]);
	}
}
