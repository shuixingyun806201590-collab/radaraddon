package com.yourname.radaraddon.ai.acm;

/** Small vector helpers for the pure ACM classes (double[3] results, no Minecraft types). */
public final class AcmGeo {
	private AcmGeo() {
	}

	public static double[] norm(double x, double y, double z) {
		double l = Math.sqrt(x * x + y * y + z * z);
		if (!(l > 1.0e-9) || !Double.isFinite(l)) return new double[] {0.0, 0.0, 1.0};
		return new double[] {x / l, y / l, z / l};
	}

	public static double[] horiz(double x, double z) {
		double l = Math.hypot(x, z);
		if (!(l > 1.0e-9) || !Double.isFinite(l)) return new double[] {0.0, 0.0, 1.0};
		return new double[] {x / l, 0.0, z / l};
	}

	/** Horizontal unit direction from (x,z) heading combined with a climb slope dy (dy = tan(pitch)). */
	public static double[] withSlope(double hx, double hz, double dy) {
		double[] h = horiz(hx, hz);
		return norm(h[0], dy, h[2]);
	}

	/** Rotate a horizontal vector by deg (positive = from +x toward +z). */
	public static double[] rotateY(double x, double z, double deg) {
		double r = Math.toRadians(deg);
		double c = Math.cos(r);
		double s = Math.sin(r);
		return horiz(x * c - z * s, x * s + z * c);
	}

	/** Horizontal perpendicular of (bx,bz) that needs the least turn from the nose (nx,nz). */
	public static double[] beamSide(double bx, double bz, double nx, double nz) {
		double[] p1 = horiz(-bz, bx);
		double[] p2 = horiz(bz, -bx);
		double d1 = p1[0] * nx + p1[2] * nz;
		double d2 = p2[0] * nx + p2[2] * nz;
		return d1 >= d2 ? p1 : p2;
	}

	/** Same as {@link #beamSide} but the reference is horizontal velocity; falls back to the nose if nearly still. */
	public static double[] beamSideVel(double bx, double bz, AcmSelf s) {
		if (s == null) {
			return beamSide(bx, bz, 1.0, 0.0);
		}
		double hx = s.vx;
		double hz = s.vz;
		if (Math.hypot(hx, hz) < 1.0e-6) {
			hx = s.nx;
			hz = s.nz;
		}
		return beamSide(bx, bz, hx, hz);
	}

	/** Cosine between the nose and the direction to a point. */
	public static double noseDot(AcmSelf s, double tx, double ty, double tz) {
		double[] u = norm(tx - s.x, ty - s.y, tz - s.z);
		double[] n = norm(s.nx, s.ny, s.nz);
		return u[0] * n[0] + u[1] * n[1] + u[2] * n[2];
	}

	public static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : (v > hi ? hi : v);
	}

	/** Slope that heads for altitude wantY over roughly {@code over} blocks, limited to [lo, hi]. */
	public static double slopeTo(double y, double wantY, double over, double lo, double hi) {
		return clamp((wantY - y) / Math.max(1.0, over), lo, hi);
	}
}
