package com.yourname.radaraddon;

/**
 * RLV-2: a ship's rigid motion over the next few ticks (pure, javac-testable): centre of mass {@code c} (world),
 * linear velocity {@code v} (blocks/tick) and angular velocity {@code w} (rad/tick), both as of this game tick.
 * Acceleration is unknown and taken as 0.
 */
public final class ShipRigidMotion {
	public final double cx, cy, cz, vx, vy, vz, wx, wy, wz;

	public ShipRigidMotion(double cx, double cy, double cz, double vx, double vy, double vz, double wx, double wy,
			double wz) {
		boolean ok = finite(cx, cy, cz);
		this.cx = ok ? cx : 0.0;
		this.cy = ok ? cy : 0.0;
		this.cz = ok ? cz : 0.0;
		boolean okv = finite(vx, vy, vz);
		this.vx = okv ? vx : 0.0;
		this.vy = okv ? vy : 0.0;
		this.vz = okv ? vz : 0.0;
		boolean okw = finite(wx, wy, wz);
		this.wx = okw ? wx : 0.0;
		this.wy = okw ? wy : 0.0;
		this.wz = okw ? wz : 0.0;
	}

	public static final ShipRigidMotion STILL = new ShipRigidMotion(0, 0, 0, 0, 0, 0, 0, 0, 0);

	/** Where a hull point now at {@code x} is after {@code tau} ticks. */
	public double[] forward(double x, double y, double z, double tau) {
		double[] r = rotate(x - cx, y - cy, z - cz, wx * tau, wy * tau, wz * tau);
		return new double[] { cx + vx * tau + r[0], cy + vy * tau + r[1], cz + vz * tau + r[2] };
	}

	/** The hull point that will be at {@code q} after {@code tau} ticks, as it is now. */
	public double[] back(double qx, double qy, double qz, double tau) {
		double[] r = rotate(qx - cx - vx * tau, qy - cy - vy * tau, qz - cz - vz * tau, -wx * tau, -wy * tau, -wz * tau);
		return new double[] { cx + r[0], cy + r[1], cz + r[2] };
	}

	/** Point velocity (blocks/tick) at a world point: v + w x r. */
	public double[] pointVelocity(double x, double y, double z) {
		double rx = x - cx, ry = y - cy, rz = z - cz;
		return new double[] { vx + wy * rz - wz * ry, vy + wz * rx - wx * rz, vz + wx * ry - wy * rx };
	}

	/** Rodrigues rotation of (x,y,z) by the rotation vector (ax,ay,az) (axis * angle). */
	static double[] rotate(double x, double y, double z, double ax, double ay, double az) {
		double th = Math.sqrt(ax * ax + ay * ay + az * az);
		if (th < 1.0e-12) return new double[] { x, y, z };
		double kx = ax / th, ky = ay / th, kz = az / th;
		double c = Math.cos(th), s = Math.sin(th);
		double dot = kx * x + ky * y + kz * z;
		double cxp = ky * z - kz * y, cyp = kz * x - kx * z, czp = kx * y - ky * x;
		return new double[] { x * c + cxp * s + kx * dot * (1 - c), y * c + cyp * s + ky * dot * (1 - c),
				z * c + czp * s + kz * dot * (1 - c) };
	}

	private static boolean finite(double a, double b, double c) {
		return Double.isFinite(a) && Double.isFinite(b) && Double.isFinite(c);
	}
}
