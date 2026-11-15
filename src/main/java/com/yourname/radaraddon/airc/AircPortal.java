package com.yourname.radaraddon.airc;

/**
 * AIRC: an opening, a rectangle of cell faces on the grid plane {@code axis = plane} between the unit on its negative side ({@link #a})
 * and the unit on its positive side ({@link #b}); {@link #EXTERIOR} on either side is the sea / the atmosphere. The rectangle spans
 * {@code [u0,u1) x [v0,v1)} in the two other axes, in the order (y, z) for axis 0, (x, z) for axis 1, (x, y) for axis 2. Immutable.
 */
public final class AircPortal {
	public static final int EXTERIOR = -1;
	public final int axis, plane, u0, v0, u1, v1, a, b;

	public AircPortal(int axis, int plane, int u0, int v0, int u1, int v1, int a, int b) {
		this.axis = axis;
		this.plane = plane;
		this.u0 = u0;
		this.v0 = v0;
		this.u1 = u1;
		this.v1 = v1;
		this.a = a;
		this.b = b;
	}

	public int area() {
		return (u1 - u0) * (v1 - v0);
	}

	public boolean exterior() {
		return a == EXTERIOR || b == EXTERIOR;
	}

	/** The grid axis of the rectangle's u (0 = x, 1 = y, 2 = z). */
	public int uAxis() {
		return axis == 0 ? 1 : 0;
	}

	/** The grid axis of the rectangle's v. */
	public int vAxis() {
		return axis == 2 ? 1 : 2;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof AircPortal p && p.axis == axis && p.plane == plane && p.u0 == u0 && p.v0 == v0 && p.u1 == u1 && p.v1 == v1 && p.a == a
				&& p.b == b;
	}

	@Override
	public int hashCode() {
		return ((((((axis * 31 + plane) * 31 + u0) * 31 + v0) * 31 + u1) * 31 + v1) * 31 + a) * 31 + b;
	}

	@Override
	public String toString() {
		return "portal{axis=" + axis + " plane=" + plane + " [" + u0 + "," + v0 + " .. " + u1 + "," + v1 + ") " + a + "|" + b + "}";
	}
}
