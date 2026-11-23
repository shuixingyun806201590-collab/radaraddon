package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-3D: an aircraft's wing strips in the aero frame (x = chord towards the nose, y = up, z = span; blocks), the input of
 * {@link VaporAero}. Strip i spans z in [z - halfWidth, z + halfWidth], runs from the leading edge {@code xLe} (larger x) to the
 * trailing edge {@code xTe}, with its upper surface at {@code y}; {@code side} is 0 (left, z below the aircraft's middle) or
 * 1. Pure data.
 */
public final class VaporWing {
	public final int count;
	public final double[] z, halfWidth, xLe, xTe, y;
	public final int[] side;

	public VaporWing(int capacity) {
		z = new double[capacity];
		halfWidth = new double[capacity];
		xLe = new double[capacity];
		xTe = new double[capacity];
		y = new double[capacity];
		side = new int[capacity];
		count = capacity;
	}

	public void set(int i, double z, double halfWidth, double xLe, double xTe, double y, int side) {
		this.z[i] = z;
		this.halfWidth[i] = halfWidth;
		this.xLe[i] = xLe;
		this.xTe[i] = xTe;
		this.y[i] = y;
		this.side[i] = side;
	}

	public double chord(int i) { return xLe[i] - xTe[i]; }

	public double area() {
		double a = 0;
		for (int i = 0; i < count; i++) a += chord(i) * 2 * halfWidth[i];
		return a;
	}
}
