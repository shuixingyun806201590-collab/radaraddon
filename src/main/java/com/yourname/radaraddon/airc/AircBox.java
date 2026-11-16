package com.yourname.radaraddon.airc;

/** AIRC: an axis-aligned box of grid cells, {@code [x0,x1) x [y0,y1) x [z0,z1)} (grid coordinates, 1 cell = 1 m). Immutable, top-level. */
public final class AircBox {
	public final int x0, y0, z0, x1, y1, z1;

	public AircBox(int x0, int y0, int z0, int x1, int y1, int z1) {
		this.x0 = x0;
		this.y0 = y0;
		this.z0 = z0;
		this.x1 = x1;
		this.y1 = y1;
		this.z1 = z1;
	}

	public int sx() {
		return x1 - x0;
	}

	public int sy() {
		return y1 - y0;
	}

	public int sz() {
		return z1 - z0;
	}

	public long volume() {
		return (long) (x1 - x0) * (y1 - y0) * (z1 - z0);
	}

	public boolean contains(int x, int y, int z) {
		return x >= x0 && x < x1 && y >= y0 && y < y1 && z >= z0 && z < z1;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof AircBox b && b.x0 == x0 && b.y0 == y0 && b.z0 == z0 && b.x1 == x1 && b.y1 == y1 && b.z1 == z1;
	}

	@Override
	public int hashCode() {
		return ((((x0 * 31 + y0) * 31 + z0) * 31 + x1) * 31 + y1) * 31 + z1;
	}

	@Override
	public String toString() {
		return "[" + x0 + "," + y0 + "," + z0 + " .. " + x1 + "," + y1 + "," + z1 + ")";
	}
}
