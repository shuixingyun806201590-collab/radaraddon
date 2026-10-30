package com.yourname.radaraddon.ai.ground.camp;

import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;

/**
 * GV-5 L8: the coarse march of a virtual platoon (no physics, no chunks): a polyline from where the platoon stands to its goal along
 * the zone's RD-1 road graph ({@link GroundRoadGraph#waypoints}), walked at {@link GroundCampRules#virtualRoad} (a road route) or
 * {@link GroundCampRules#virtualOff} (no route: straight across country); the leader is at arc length {@link #s}, follower k at
 * {@code s − k·columnGap} (a column behind it on the same line). Advanced once a second by the campaign; never touches the world.
 * Pure Java, top-level class.
 */
public final class GroundVirtualMarch {
	private double[] path = new double[0];
	private double[] cum = new double[0];
	public double s, length;
	public boolean road;
	public double goalX = Double.NaN, goalZ = Double.NaN;

	public boolean active() {
		return path.length >= 4;
	}

	public void clear() {
		path = new double[0];
		cum = new double[0];
		s = length = 0.0;
		road = false;
		goalX = goalZ = Double.NaN;
	}

	/** New march from (sx, sz) to (gx, gz); {@code roads} may be null (straight line). */
	public void plan(GroundRoadGraph roads, double sx, double sz, double gx, double gz, GroundCampRules r) {
		double[] wp = roads == null ? new double[] {gx, gz} : roads.waypoints(sx, sz, gx, gz, r.marchStep, r.marchSnap);
		path = new double[wp.length + 2];
		path[0] = sx;
		path[1] = sz;
		System.arraycopy(wp, 0, path, 2, wp.length);
		int n = path.length / 2;
		cum = new double[n];
		for (int i = 1; i < n; i++) cum[i] = cum[i - 1] + Math.hypot(path[2 * i] - path[2 * i - 2], path[2 * i + 1] - path[2 * i - 1]);
		length = cum[n - 1];
		s = 0.0;
		road = wp.length > 2;
		goalX = gx;
		goalZ = gz;
	}

	public double speed(GroundCampRules r) {
		return road ? r.virtualRoad : r.virtualOff;
	}

	public void advance(double seconds, GroundCampRules r) {
		if (!active()) return;
		s = Math.min(length, s + speed(r) * seconds);
	}

	public boolean arrived() {
		return active() && s >= length - 1.0e-6;
	}

	/** Point at arc length {@code along} (clamped): out = {x, z, nav heading atan2(dx, dz)}. */
	public void at(double along, double[] out) {
		int n = path.length / 2;
		if (n == 0) {
			out[0] = out[1] = Double.NaN;
			out[2] = 0.0;
			return;
		}
		if (n == 1) {
			out[0] = path[0];
			out[1] = path[1];
			out[2] = 0.0;
			return;
		}
		double a = Math.max(0.0, Math.min(length, along));
		int i = 1;
		while (i < n - 1 && cum[i] < a) i++;
		double seg = cum[i] - cum[i - 1];
		double f = seg > 1.0e-9 ? (a - cum[i - 1]) / seg : 1.0;
		double x0 = path[2 * i - 2], z0 = path[2 * i - 1], x1 = path[2 * i], z1 = path[2 * i + 1];
		out[0] = x0 + (x1 - x0) * f;
		out[1] = z0 + (z1 - z0) * f;
		out[2] = Math.atan2(x1 - x0, z1 - z0);
	}

	/** Where tank {@code rank} of the column stands now. */
	public void member(int rank, GroundCampRules r, double[] out) {
		at(s - rank * r.columnGap, out);
	}
}
