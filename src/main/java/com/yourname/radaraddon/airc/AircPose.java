package com.yourname.radaraddon.airc;

/**
 * AIRC: where the sea surface is, seen from the hull: {@code h(x) = ux*x + uy*y + uz*z + h0} is the height of the grid point x above the
 * sea surface (negative = under water); (ux,uy,uz) is the world's up in grid axes (a unit vector). Immutable, top-level.
 */
public final class AircPose {
	public final double ux, uy, uz, h0;

	public AircPose(double ux, double uy, double uz, double h0) {
		double n = Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (!(n > 0) || !Double.isFinite(n) || !Double.isFinite(h0)) throw new IllegalArgumentException("pose " + ux + "," + uy + "," + uz + "," + h0);
		this.ux = ux / n;
		this.uy = uy / n;
		this.uz = uz / n;
		this.h0 = h0;
	}

	public double height(double x, double y, double z) {
		return ux * x + uy * y + uz * z + h0;
	}

	/**
	 * A hull heeled by {@code heel} (rad, right-handed about its long axis) and trimmed by {@code trim} (rad, about the other horizontal
	 * axis; the heel is applied first), its point (cx,cy,cz) (grid coordinates, usually the centre of mass) {@code height} above the sea.
	 * {@code longAxis} 0 = the hull lies along grid x, 2 = along grid z.
	 */
	public static AircPose ofAngles(double heel, double trim, int longAxis, double cx, double cy, double cz, double height) {
		double ch = Math.cos(heel), sh = Math.sin(heel), ct = Math.cos(trim), st = Math.sin(trim);
		double ux, uy, uz;
		if (longAxis == 0) {
			ux = st;
			uy = ct * ch;
			uz = -ct * sh;
		} else {
			ux = ct * sh;
			uy = ct * ch;
			uz = -st;
		}
		return new AircPose(ux, uy, uz, height - (ux * cx + uy * cy + uz * cz));
	}

	/**
	 * From a ship-to-world rotation quaternion (x, y, z, w): the grid point (cx,cy,cz) is at world height {@code worldY}, the sea surface
	 * at world height {@code seaY}.
	 */
	public static AircPose ofQuaternion(double qx, double qy, double qz, double qw, double cx, double cy, double cz, double worldY, double seaY) {
		// the second row of the rotation matrix = the world's up in ship axes
		double ux = 2 * (qx * qy + qw * qz), uy = 1 - 2 * (qx * qx + qz * qz), uz = 2 * (qy * qz - qw * qx);
		return new AircPose(ux, uy, uz, worldY - seaY - (ux * cx + uy * cy + uz * cz));
	}
}
