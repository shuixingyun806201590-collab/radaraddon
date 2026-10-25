package com.yourname.radaraddon.ai.tac;

/** Small immutable 3-vector (world frame, metres / m/s) for the tactical core: no Minecraft types, mirrored in tools/ai/tac_viewer.html. */
public final class TacV {
	public static final TacV ZERO = new TacV(0, 0, 0), UP = new TacV(0, 1, 0);
	public final double x, y, z;

	public TacV(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public TacV add(TacV o) {
		return new TacV(x + o.x, y + o.y, z + o.z);
	}

	public TacV sub(TacV o) {
		return new TacV(x - o.x, y - o.y, z - o.z);
	}

	public TacV scale(double k) {
		return new TacV(x * k, y * k, z * k);
	}

	public double dot(TacV o) {
		return x * o.x + y * o.y + z * o.z;
	}

	public TacV cross(TacV o) {
		return new TacV(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
	}

	public double len() {
		return Math.sqrt(x * x + y * y + z * z);
	}

	/** Unit vector; ZERO when shorter than 1e-9. */
	public TacV unit() {
		double l = len();
		return l < 1.0e-9 ? ZERO : scale(1.0 / l);
	}

	/** Horizontal part (y = 0). */
	public TacV flat() {
		return new TacV(x, 0, z);
	}

	public boolean finite() {
		return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
	}

	/** Angle to o in radians (0 when either is zero). */
	public double angle(TacV o) {
		double a = len(), b = o.len();
		if (a < 1.0e-9 || b < 1.0e-9) return 0.0;
		return Math.acos(Math.max(-1.0, Math.min(1.0, dot(o) / (a * b))));
	}

	/** Rotated about world up by rad (right-handed: +rad turns +X toward -Z). */
	public TacV yaw(double rad) {
		double c = Math.cos(rad), s = Math.sin(rad);
		return new TacV(x * c + z * s, y, -x * s + z * c);
	}

	@Override
	public String toString() {
		return "(" + Math.round(x) + "," + Math.round(y) + "," + Math.round(z) + ")";
	}
}
