package com.yourname.radaraddon.ai.ground.tac;

import java.util.ArrayList;
import java.util.List;

/**
 * GV-4 L6 march network (pure): vertices and polyline edges of a road graph (the game builds it from RD-1's {@code CampaignRoadQuery.graph}:
 * usable edges with their coarse centre points; the bench from a synthetic road). {@link #waypoints} turns start → goal into a list of
 * waypoints every {@code step} m along the shortest vertex route (Dijkstra on edge lengths) from the vertex nearest the start to the one
 * nearest the goal, then the goal itself; the GV-2 planner does the fine routing between waypoints (road cells are cheap for it, so the
 * column stays on the road). Off the network (no vertex within {@code snap} m) the route is just the goal. Top-level class.
 */
public final class GroundRoadGraph {
	public final List<double[]> vertices = new ArrayList<>();
	/** Edge i: a, b vertex indices and the polyline a → b (x, z pairs). */
	public final List<int[]> edgeEnds = new ArrayList<>();
	public final List<double[]> edgeLines = new ArrayList<>();

	public int addVertex(double x, double z) {
		vertices.add(new double[] {x, z});
		return vertices.size() - 1;
	}

	/** Polyline points (x0, z0, x1, z1, …) from vertex a to vertex b; a straight edge passes null. */
	public void addEdge(int a, int b, double[] line) {
		if (line == null || line.length < 4) {
			double[] va = vertices.get(a), vb = vertices.get(b);
			line = new double[] {va[0], va[1], vb[0], vb[1]};
		}
		edgeEnds.add(new int[] {a, b});
		edgeLines.add(line);
	}

	public void clear() {
		vertices.clear();
		edgeEnds.clear();
		edgeLines.clear();
	}

	public int nearestVertex(double x, double z, double snap) {
		int best = -1;
		double bd = snap * snap;
		for (int i = 0; i < vertices.size(); i++) {
			double[] v = vertices.get(i);
			double d = (v[0] - x) * (v[0] - x) + (v[1] - z) * (v[1] - z);
			if (d <= bd) {
				bd = d;
				best = i;
			}
		}
		return best;
	}

	static double length(double[] line) {
		double s = 0.0;
		for (int i = 2; i + 1 < line.length; i += 2) s += Math.hypot(line[i] - line[i - 2], line[i + 1] - line[i - 1]);
		return s;
	}

	/** Shortest vertex route (edge indices in order) or null. */
	public int[] route(int from, int to) {
		int n = vertices.size();
		if (from < 0 || to < 0 || from >= n || to >= n) return null;
		double[] dist = new double[n];
		int[] prevEdge = new int[n];
		boolean[] done = new boolean[n];
		java.util.Arrays.fill(dist, Double.POSITIVE_INFINITY);
		java.util.Arrays.fill(prevEdge, -1);
		dist[from] = 0.0;
		for (int it = 0; it < n; it++) {
			int u = -1;
			for (int i = 0; i < n; i++) if (!done[i] && dist[i] < Double.POSITIVE_INFINITY && (u < 0 || dist[i] < dist[u])) u = i;
			if (u < 0 || u == to) break;
			done[u] = true;
			for (int e = 0; e < edgeEnds.size(); e++) {
				int[] ab = edgeEnds.get(e);
				int v = ab[0] == u ? ab[1] : ab[1] == u ? ab[0] : -1;
				if (v < 0 || done[v]) continue;
				double nd = dist[u] + length(edgeLines.get(e));
				if (nd < dist[v]) {
					dist[v] = nd;
					prevEdge[v] = e;
				}
			}
		}
		if (dist[to] == Double.POSITIVE_INFINITY) return null;
		List<Integer> rev = new ArrayList<>();
		int v = to;
		while (v != from) {
			int e = prevEdge[v];
			if (e < 0) return null;
			rev.add(e);
			int[] ab = edgeEnds.get(e);
			v = ab[0] == v ? ab[1] : ab[0];
		}
		int[] out = new int[rev.size()];
		for (int i = 0; i < out.length; i++) out[i] = rev.get(out.length - 1 - i);
		return out;
	}

	/**
	 * Waypoints (x, z pairs) from (sx, sz) to (gx, gz): along the road route sampled every {@code step} m, ending with the goal.
	 * Without a usable network the single waypoint is the goal.
	 */
	public double[] waypoints(double sx, double sz, double gx, double gz, double step, double snap) {
		int a = nearestVertex(sx, sz, snap), b = nearestVertex(gx, gz, snap);
		int[] r = a >= 0 && b >= 0 && a != b ? route(a, b) : null;
		if (r == null) return new double[] {gx, gz};
		List<Double> pts = new ArrayList<>();
		int at = a;
		double carry = 0.0;
		for (int e : r) {
			int[] ab = edgeEnds.get(e);
			double[] line = edgeLines.get(e);
			boolean forward = ab[0] == at;
			int m = line.length / 2;
			double px = line[forward ? 0 : 2 * m - 2], pz = line[forward ? 1 : 2 * m - 1];
			for (int k = 1; k < m; k++) {
				int idx = forward ? k : m - 1 - k;
				double qx = line[2 * idx], qz = line[2 * idx + 1];
				double seg = Math.hypot(qx - px, qz - pz);
				double s = carry;
				while (s + step <= seg) {
					s += step;
					double f = s / seg;
					pts.add(px + (qx - px) * f);
					pts.add(pz + (qz - pz) * f);
				}
				carry = s - seg;
				px = qx;
				pz = qz;
			}
			at = forward ? ab[1] : ab[0];
			double[] v = vertices.get(at);
			if (pts.size() < 2 || Math.hypot(pts.get(pts.size() - 2) - v[0], pts.get(pts.size() - 1) - v[1]) > step * 0.3) {
				pts.add(v[0]);
				pts.add(v[1]);
			}
		}
		pts.add(gx);
		pts.add(gz);
		double[] out = new double[pts.size()];
		for (int i = 0; i < out.length; i++) out[i] = pts.get(i);
		return out;
	}
}
