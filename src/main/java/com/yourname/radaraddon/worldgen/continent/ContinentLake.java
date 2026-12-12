package com.yourname.radaraddon.worldgen.continent;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** Immutable v3 lake basin. All heights and shore geometry are part of the saved guide. */
public final class ContinentLake {
	public final double x, z, radiusX, radiusZ, angle, level, depth, shore, rim, phase;
	public final boolean mountain;
	private final double cos, sin;

	public ContinentLake(double x, double z, double radiusX, double radiusZ, double angle,
			double level, double depth, double shore, double rim, double phase, boolean mountain) {
		if (!Double.isFinite(x + z + radiusX + radiusZ + angle + level + depth + shore + rim + phase)
				|| radiusX < 64 || radiusZ < 64 || radiusX > 2048 || radiusZ > 2048
				|| level < 63 || level > 290 || depth < 2 || depth > 128 || shore < 16 || shore > 512 || rim < 0 || rim > 64)
			throw new IllegalArgumentException("invalid continent lake basin");
		this.x = x; this.z = z; this.radiusX = radiusX; this.radiusZ = radiusZ; this.angle = angle;
		this.level = Math.floor(level); this.depth = depth; this.shore = shore; this.rim = rim; this.phase = phase;
		this.mountain = mountain; cos = StrictMath.cos(angle); sin = StrictMath.sin(angle);
	}

	/** The same low frequency irregular coastline is used for sampling, density and water placement. */
	public double shoreFactor(double theta) {
		return 1 + 0.085 * StrictMath.sin(theta * 3 + phase) + 0.045 * StrictMath.sin(theta * 5 - phase * 0.7);
	}

	/** Negative inside the water, measured in blocks along the smaller ellipse radius. */
	public double edge(double wx, double wz) {
		double dx = wx - x, dz = wz - z;
		double u = (dx * cos + dz * sin) / radiusX, v = (-dx * sin + dz * cos) / radiusZ;
		double q = Math.hypot(u, v) / shoreFactor(StrictMath.atan2(v, u));
		return (q - 1) * Math.min(radiusX, radiusZ);
	}

	public double bed(double edge) {
		double q = Math.max(0, 1 + edge / Math.min(radiusX, radiusZ));
		double d = depth - (depth - 1) * ContinentShaping.smoothstep(0.55, 1, q);
		return Math.floor(level - Math.max(1, d));
	}

	/** Builder-only exact footprint test. A river disk may touch the lake although its centre is still on dry land. */
	boolean intersectsWaterDisk(double wx, double wz, double radius) {
		if (Math.abs(wx - x) > reach() + radius || Math.abs(wz - z) > reach() + radius) return false;
		if (edge(wx, wz) <= 0) return true;
		// Find the closest point on the smooth periodic shore. 64 brackets cover its highest harmonic (five);
		// the local golden search then resolves tangencies without claiming neighbouring independent channels.
		final int samples = 64;
		double step = Math.PI * 2 / samples, best = Double.MAX_VALUE, theta = 0;
		for (int i = 0; i < samples; i++) {
			double a = i * step, d = shoreDistanceSquared(wx, wz, a);
			if (d < best) { best = d; theta = a; }
		}
		double lo = theta - step, hi = theta + step, ratio = 0.6180339887498949;
		double a = hi - (hi - lo) * ratio, b = lo + (hi - lo) * ratio;
		double da = shoreDistanceSquared(wx, wz, a), db = shoreDistanceSquared(wx, wz, b);
		for (int i = 0; i < 20; i++) {
			if (da < db) { hi = b; b = a; db = da; a = hi - (hi - lo) * ratio; da = shoreDistanceSquared(wx, wz, a); }
			else { lo = a; a = b; da = db; b = lo + (hi - lo) * ratio; db = shoreDistanceSquared(wx, wz, b); }
		}
		return Math.min(best, Math.min(da, db)) <= radius * radius + 1e-6;
	}

	private double shoreDistanceSquared(double wx, double wz, double theta) {
		double dx = rimX(theta) - wx, dz = rimZ(theta) - wz;
		return dx * dx + dz * dz;
	}

	/** Conservative square bound, also includes the complete taper of the bank. */
	public double reach() { return Math.max(radiusX, radiusZ) * 1.13 + shore * Math.max(radiusX, radiusZ) / Math.min(radiusX, radiusZ); }

	public double rimX(double theta) {
		double u = radiusX * shoreFactor(theta) * StrictMath.cos(theta);
		double v = radiusZ * shoreFactor(theta) * StrictMath.sin(theta);
		return x + u * cos - v * sin;
	}

	public double rimZ(double theta) {
		double u = radiusX * shoreFactor(theta) * StrictMath.cos(theta);
		double v = radiusZ * shoreFactor(theta) * StrictMath.sin(theta);
		return z + u * sin + v * cos;
	}

	void write(DataOutputStream o) throws IOException {
		for (double v : new double[]{x, z, radiusX, radiusZ, angle, level, depth, shore, rim, phase}) o.writeDouble(v);
		o.writeBoolean(mountain);
	}

	static ContinentLake read(DataInputStream in) throws IOException {
		double[] v = new double[10];
		for (int i = 0; i < v.length; i++) v[i] = in.readDouble();
		boolean mountain = in.readBoolean();
		try { return new ContinentLake(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], mountain); }
		catch (IllegalArgumentException e) { throw new IOException("bad saved continent lake", e); }
	}
}
