package com.yourname.radaraddon.limb.art;

/**
 * LIMB-4 (user 11-17 「趁早把刚做完的铰链推上去吧」): where each moving body of the approved hinge (art/limb/preview/hinge.html
 * @4aff4b53, 「基本满意了」) stands for a joint angle - the preview's own {@code hingeRig()} / {@code pose()}, in Java. Pure (no
 * game classes): the offline test runs exactly this against the preview's numbers on three.js (tools/ai/limb/hinge_pose_fixture.json).
 * <p>
 * Frame (the preview's): blocks from the pivot (the hinge cell's centre), +y toward the child (along the leg), +z forward
 * (the segment's up), pin along x. Bodies: {@link #P} the previous block and what is bolted to it; {@link #F} the fork
 * (yaws about z: {@code R(z, −yaw)}); {@link #L} the link (pitches about x after the yaw: the joint's child); {@link #LEVER} the
 * crank keyed on the pin; the two pitch cylinders (barrel from the fork's back pin, rod into the crank's pin) and, with a yaw,
 * the two yaw cylinders. The game's pitch and yaw are the preview's (+pitch lifts the tip, the yaw as LimbKinematics:
 * Q = Q前 · R(上, −偏航) · R(右, 俯仰)). Matrices: 4x4, column-major (three.js / JOML order). Top-level class.
 */
public final class LimbHingePose {
	public static final int P = 0, F = 1, L = 2, LEVER = 3, BARREL_L = 4, ROD_L = 5, BARREL_R = 6, ROD_R = 7, YB0 = 8, YR0 = 9, YB1 = 10,
			YR1 = 11, COUNT = 12;
	public static final String[] NAMES = {"P", "F", "L", "LEVER", "BARREL_L", "ROD_L", "BARREL_R", "ROD_R", "YB0", "YR0", "YB1", "YR1"};

	/** The cylinders' back pin (blocks: y, z), the crank's radius (blocks), its angle at pitch 0 (deg), the rod length (blocks). */
	private final double fy, fz, rM, phi0, rod;
	/**
	 * v14 (user 11-17 in game: 「怎么往外凸出这么大一坨」): flipped - the cylinders ride on the link (their back pin in its frame)
	 * and push a crank fixed to the fork; else (the first approved look) they ride on the fork and push a crank on the link.
	 */
	private final boolean flip;
	/** Yaw cylinders (px, the preview's cell frame): anchors on the previous part, ears on the cradle; rod length (px). */
	private final double[][] yawA, yawB;
	private final double yawRod;

	/**
	 * @param f the fork's back pin {y, z} (blocks); {@code yawA} / {@code yawB}: the yaw cylinders' ends (px), empty for none
	 */
	public LimbHingePose(double[] f, double rM, double phi0Deg, double rod, double[][] yawA, double[][] yawB, double yawRodPx) {
		this(f, rM, phi0Deg, rod, yawA, yawB, yawRodPx, false);
	}

	public LimbHingePose(double[] f, double rM, double phi0Deg, double rod, double[][] yawA, double[][] yawB, double yawRodPx, boolean flip) {
		this.flip = flip;
		this.fy = f[0];
		this.fz = f[1];
		this.rM = rM;
		this.phi0 = phi0Deg;
		this.rod = rod;
		this.yawA = yawA;
		this.yawB = yawB;
		this.yawRod = yawRodPx;
	}

	public boolean hasYaw() {
		return yawA.length > 0;
	}

	/** The body matrices (root = {@link #P}) at {@code pitchDeg} / {@code yawDeg}; null for a body this hinge has not. */
	public double[][] bodies(double pitchDeg, double yawDeg) {
		double th = Math.toRadians(pitchDeg), yw = -Math.toRadians(yawDeg);
		double[][] m = new double[COUNT][];
		m[P] = identity();
		m[F] = rotZ(yw);
		m[L] = mul(m[F], rotX(th));
		m[LEVER] = mul(flip ? m[F] : m[L], rotX(Math.toRadians(phi0)));
		// pitch cylinders, in the frame they ride in (the fork; flipped: the link): from the back pin F to the crank's pin M,
		// which turns with the pitch (flipped: seen from the link, back by it)
		double phi = Math.toRadians(phi0) + (flip ? -th : th);
		double[] ride = flip ? m[L] : m[F];
		double[] fp = {0.0, fy, fz}, mp = {0.0, rM * Math.cos(phi), rM * Math.sin(phi)};
		double[] d = sub(mp, fp);
		normalize(d);
		double[] q = fromUnitVectors(new double[] {0.0, 1.0, 0.0}, d);
		double[] barrel = mul(translate(fp), rotQ(q));
		double[] rodM = mul(translate(addScaled(mp, d, -rod)), rotQ(q));
		m[BARREL_L] = mul(ride, barrel);
		m[BARREL_R] = mul(ride, barrel);
		m[ROD_L] = mul(ride, rodM);
		m[ROD_R] = mul(ride, rodM);
		// yaw cylinders, in the root frame: anchor fixed, ear turned with the cradle about z
		for (int i = 0; i < yawA.length && i < 2; i++) {
			double[] a = {(yawA[i][0] - 8.0) / 16.0, (yawA[i][1] - 8.0) / 16.0, (yawA[i][2] - 8.0) / 16.0};
			double[] b0 = {(yawB[i][0] - 8.0) / 16.0, (yawB[i][1] - 8.0) / 16.0, (yawB[i][2] - 8.0) / 16.0};
			double[] b = {b0[0] * Math.cos(yw) - b0[1] * Math.sin(yw), b0[0] * Math.sin(yw) + b0[1] * Math.cos(yw), b0[2]};
			double[] e = sub(b, a);
			normalize(e);
			double[] qy = fromUnitVectors(new double[] {0.0, 1.0, 0.0}, e);
			m[i == 0 ? YB0 : YB1] = mul(translate(a), rotQ(qy));
			m[i == 0 ? YR0 : YR1] = mul(translate(addScaled(b, e, -yawRod / 16.0)), rotQ(qy));
		}
		return m;
	}

	/** As {@link #bodies}, relative to the link {@link #L} (the joint's child: the part the hinge block turns with). */
	public double[][] inChild(double pitchDeg, double yawDeg) {
		double[][] m = bodies(pitchDeg, yawDeg);
		double[] inv = invertRigid(m[L]);
		double[][] out = new double[COUNT][];
		for (int i = 0; i < COUNT; i++) {
			out[i] = m[i] == null ? null : mul(inv, m[i]);
		}
		return out;
	}

	/** The pitch cylinder's length (blocks) at {@code pitchDeg} (the preview's pose() return value). */
	public double cylinderLength(double pitchDeg) {
		double phi = Math.toRadians(phi0 + (flip ? -pitchDeg : pitchDeg));
		return Math.hypot(rM * Math.cos(phi) - fy, rM * Math.sin(phi) - fz);
	}

	/**
	 * LIMB-4 (R3h, user 11-18 「让玩家自己正放反放铰链」): a wide-angle joint placed to bend up is the one bending down turned over
	 * about the leg (+y, through the pivot): its bodies are {@code R(y, π) · m} for {@code m} at the negated angles
	 * ({@link #bodies} / {@link #inChild} at −pitch, −yaw) - the same joint frame, the mechanism on the other side.
	 */
	public static double[][] turnedOver(double[][] m) {
		double[] r = {-1, 0, 0, 0, 0, 1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1};
		double[][] out = new double[m.length][];
		for (int i = 0; i < m.length; i++) {
			out[i] = m[i] == null ? null : mul(r, m[i]);
		}
		return out;
	}

	/** The preview's frame into a south-authored block model's (blocks from the cell centre): x → −x, y → z, z → y. */
	public static double[] toModel() {
		return new double[] {-1, 0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 1};
	}

	// ---- 4x4 column-major ---------------------------------------------------------------------------------------------

	public static double[] identity() {
		return new double[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
	}

	public static double[] translate(double[] t) {
		double[] m = identity();
		m[12] = t[0];
		m[13] = t[1];
		m[14] = t[2];
		return m;
	}

	public static double[] rotX(double a) {
		double c = Math.cos(a), s = Math.sin(a);
		return new double[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1};
	}

	public static double[] rotY(double a) {
		double c = Math.cos(a), s = Math.sin(a);
		return new double[] {c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1};
	}

	public static double[] rotZ(double a) {
		double c = Math.cos(a), s = Math.sin(a);
		return new double[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
	}

	/** Rotation of the unit quaternion {x, y, z, w}. */
	public static double[] rotQ(double[] q) {
		double x = q[0], y = q[1], z = q[2], w = q[3];
		return new double[] {1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 0,
				2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w), 0,
				2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y), 0, 0, 0, 0, 1};
	}

	public static double[] mul(double[] a, double[] b) {
		return mulInto(a,b,new double[16]);
	}

	/** Output is owned by the caller and must not alias either input. */
	static double[] mulInto(double[] a, double[] b, double[] o) {
		for (int c = 0; c < 4; c++) {
			for (int r = 0; r < 4; r++) {
				double s = 0.0;
				for (int k = 0; k < 4; k++) {
					s += a[k * 4 + r] * b[c * 4 + k];
				}
				o[c * 4 + r] = s;
			}
		}
		return o;
	}

	/** Inverse of a rotation + translation. */
	public static double[] invertRigid(double[] m) {
		double[] o = identity();
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 3; c++) {
				o[c * 4 + r] = m[r * 4 + c];
			}
		}
		for (int r = 0; r < 3; r++) {
			o[12 + r] = -(o[r] * m[12] + o[4 + r] * m[13] + o[8 + r] * m[14]);
		}
		return o;
	}

	/** {@code m} applied to the point {@code p}. */
	public static double[] apply(double[] m, double x, double y, double z) {
		return new double[] {m[0] * x + m[4] * y + m[8] * z + m[12], m[1] * x + m[5] * y + m[9] * z + m[13], m[2] * x + m[6] * y + m[10] * z + m[14]};
	}

	/** {@code m}'s rotation applied to the direction {@code v}. */
	public static double[] applyDir(double[] m, double x, double y, double z) {
		return new double[] {m[0] * x + m[4] * y + m[8] * z, m[1] * x + m[5] * y + m[9] * z, m[2] * x + m[6] * y + m[10] * z};
	}

	/** three.js Quaternion.setFromUnitVectors (the short arc from {@code a} to {@code b}), as {x, y, z, w}. */
	static double[] fromUnitVectors(double[] a, double[] b) {
		double r = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + 1.0;
		double x, y, z, w;
		if (r < 1.0e-6) {
			r = 0.0;
			if (Math.abs(a[0]) > Math.abs(a[2])) {
				x = -a[1];
				y = a[0];
				z = 0.0;
			} else {
				x = 0.0;
				y = -a[2];
				z = a[1];
			}
		} else {
			x = a[1] * b[2] - a[2] * b[1];
			y = a[2] * b[0] - a[0] * b[2];
			z = a[0] * b[1] - a[1] * b[0];
		}
		w = r;
		double n = Math.sqrt(x * x + y * y + z * z + w * w);
		return new double[] {x / n, y / n, z / n, w / n};
	}

	private static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	private static double[] addScaled(double[] a, double[] d, double k) {
		return new double[] {a[0] + d[0] * k, a[1] + d[1] * k, a[2] + d[2] * k};
	}

	private static void normalize(double[] v) {
		double n = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
		if (n > 1.0e-12) {
			v[0] /= n;
			v[1] /= n;
			v[2] /= n;
		}
	}
}
