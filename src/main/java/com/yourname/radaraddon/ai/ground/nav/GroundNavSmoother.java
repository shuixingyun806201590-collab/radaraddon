package com.yourname.radaraddon.ai.ground.nav;

import com.yourname.radaraddon.ai.ground.GroundModel;

/**
 * Turns a cell path into a drivable {@link GroundRoute} (PL-007 L3 "路径平滑成可行轨迹"):
 * <ol>
 * <li>string pulling (time-sliced, each line sample is one expansion unit): greedy line-of-sight shortcuts over the map, a segment being
 * clear when every sample half a cell apart has the hull's clearance and allows the segment's direction on its slope (the "straight
 * up, never across" rule survives smoothing) and when its sampled cost is within {@code shortcutTolerance} of the cell path it replaces
 * (so a shortcut never cuts a road bend through soft ground or a slope), capped at {@code reach} metres so corridor widths stay local;
 * a straight line the slope rule forbids is replaced by a V through an apex beside the midpoint (two long legs instead of a one-cell
 * zigzag);</li>
 * <li>fillets: every corner sharper than 5° gets a circular arc at the fastest speed whose turn radius ({@link GroundModel#turnRadius})
 * fits the legs and whose samples are clear; the arc's points carry that speed as cap. A corner where no arc fits stays sharp with a
 * 1 m/s cap (a near-pivot; the follower turns in place when the heading error is large);</li>
 * <li>trajectory profile: segments are cut to ≤ 4 m pieces; each vertex gets the smallest of the top speed, the corner cap, the grade
 * cap ({@link GroundNavRules#slopeSpeed}), the grade-change cap (|Δgradient| to the vertex ~6 m ahead: 0.4 of tan over that window is a
 * crest or foot worth a full stop-and-crawl, so cap = top x (1 - |Δ|/0.4) with a 0.3 floor), the corridor cap (half-width within a
 * metre of the need: 50 %), and 0 at the end; then a backward pass with the brake deceleration and a forward pass with the acceleration
 * so the caps are reachable (the follower still brakes toward the cap ahead).</li>
 * </ol>
 */
public final class GroundNavSmoother {
	private final GroundNavMap map;
	private final GroundNavRules rules;
	private final GroundModel model;
	public double reach = 64.0, cutLength = 4.0, gradeChangeFull = 0.4;
	// input
	private double[] px, pz;
	private int n;
	// string pulling state
	private double[] qx, qz;
	private int m, i, j;
	private boolean pulled;
	private int need8;
	private final double[] pt = new double[2];

	GroundNavSmoother(GroundNavMap map, GroundNavRules rules) {
		this.map = map;
		this.rules = rules;
		this.model = rules.model;
	}

	/** Cost prefix sums along the input path (cell costs with the rules, direction of travel), for cost-aware shortcuts. */
	private double[] prefix = new double[0];
	/** A shortcut is taken only when its cost is at most this factor of the path cost it replaces (plus half a metre). */
	public double shortcutTolerance = 1.05, shortcutSlackPerMeter = 0.02;
	private long tick;

	/** Starts smoothing the point list (world coordinates, already including the exact start / goal points). */
	void begin(double[] x, double[] z, int count, int need8, long tick) {
		px = x;
		pz = z;
		n = count;
		this.need8 = need8;
		this.tick = tick;
		if (prefix.length < n) prefix = new double[n + 16];
		prefix[0] = 0.0;
		for (int k = 1; k < n; k++) prefix[k] = prefix[k - 1] + segmentCost(px[k - 1], pz[k - 1], px[k], pz[k]);
		qx = new double[Math.max(2, n)];
		qz = new double[Math.max(2, n)];
		m = 1;
		qx[0] = px[0];
		qz[0] = pz[0];
		i = 0;
		j = 1;
		pullStep = 0;
		pulled = n < 2;
		if (pulled && n == 1) {
			qx[1] = px[0];
			qz[1] = pz[0];
			m = 2;
		}
	}

	/**
	 * Advances string pulling under the budget; true when the pulled polyline is complete. From vertex i the farthest visible vertex is
	 * found by doubling the step and then bisecting (visibility is treated as monotonic along the path, the usual string-pulling
	 * approximation), so a 64 m shortcut costs about seven line checks instead of sixty.
	 */
	boolean pull(GroundNavBudget budget) {
		if (pulled) return true;
		while (i < n - 1) {
			if (!budget.expandLeft() || !budget.timeLeft()) return false;
			if (pullStep == 0) {
				// doubling phase: j is the last known visible vertex, try i + 2 * (j - i)
				int cand = Math.min(n - 1, i + Math.max(4, 2 * (j - i)));
				if (cand <= j) {
					pullStep = 1;
					lo = j;
					hi = Math.min(n - 1, j + Math.max(1, j - i));
					continue;
				}
				if (!budget.expandLeft(worstCost(i, cand))) return false;
				if (visible(i, cand, budget)) {
					j = cand;
					if (cand == n - 1) {
						pullStep = 2;
					}
				} else {
					pullStep = 1;
					lo = j;
					hi = cand;
				}
			} else if (pullStep == 1) {
				// bisection between lo (visible) and hi (not visible)
				if (hi - lo <= 1) {
					j = lo;
					pullStep = 2;
					continue;
				}
				int mid = (lo + hi) >>> 1;
				if (!budget.expandLeft(worstCost(i, mid))) return false;
				if (visible(i, mid, budget)) lo = mid;
				else hi = mid;
			} else {
				// emit: the final (i, j) shortcut may be a V; re-check it to recover the apex (one more line check)
				if (j > i + 1 && !budget.expandLeft(worstCost(i, j))) return false;
				if (j > i + 1 && visible(i, j, budget) && !Double.isNaN(apexX)) {
					if (m + 2 > qx.length) {
						qx = java.util.Arrays.copyOf(qx, qx.length * 2);
						qz = java.util.Arrays.copyOf(qz, qz.length * 2);
					}
					qx[m] = apexX;
					qz[m] = apexZ;
					m++;
				}
				if (m + 1 > qx.length) {
					qx = java.util.Arrays.copyOf(qx, qx.length * 2);
					qz = java.util.Arrays.copyOf(qz, qz.length * 2);
				}
				qx[m] = px[j];
				qz[m] = pz[j];
				m++;
				i = j;
				j = i + 1;
				pullStep = 0;
				if (i >= n - 1) break;
			}
		}
		pulled = true;
		return true;
	}

	private int pullStep, lo, hi;

	/** Expansion units one line check costs (about four cell lookups per unit) and the worst case of {@link #visible} (1 + 2 x V tries). */
	private static int lineUnits(double dist) {
		return (int) Math.ceil(dist / 2.0) + 1;
	}

	private int worstCost(int a, int b) {
		double dist = GroundNavMath.hypot(px[b] - px[a], pz[b] - pz[a]);
		if (dist > reach) return 0;
		return lineUnits(dist) * (1 + 2 * V_TAN.length);
	}

	/**
	 * Shortcut check from vertex a to vertex b within reach, charged to the budget: the straight line must be clear and cost no more than
	 * the path it replaces; when the straight line is not allowed (typically a cross slope the cell path zigzags across), a V through an
	 * apex beside the midpoint is tried instead (lateral offsets from 1 m outward), so a staircase of one-cell diagonals becomes two
	 * long legs at the steepest allowed angle. The apex of the last successful check is left in apexX / apexZ (NaN for a straight line).
	 */
	private boolean visible(int a, int b, GroundNavBudget budget) {
		double dist = GroundNavMath.hypot(px[b] - px[a], pz[b] - pz[a]);
		if (dist > reach) return false;
		budget.expand(lineUnits(dist));
		double allowed = (prefix[b] - prefix[a]) * shortcutTolerance + shortcutSlackPerMeter * dist + 0.5;
		apexX = Double.NaN;
		if (map.lineClear(px[a], pz[a], px[b], pz[b], need8)) {
			if (segmentCost(px[a], pz[a], px[b], pz[b]) <= allowed) return true;
			return false;
		}
		if (b - a < 2) return false;
		double mx = 0.5 * (px[a] + px[b]), mz = 0.5 * (pz[a] + pz[b]);
		double nx = -(pz[b] - pz[a]) / dist, nz = (px[b] - px[a]) / dist;
		for (int side = 1; side >= -1; side -= 2) {
			for (int k = 0; k < V_TAN.length; k++) {
				double off = 0.5 * dist * V_TAN[k];
				double ax = mx + nx * off * side, az = mz + nz * off * side;
				budget.expand(lineUnits(dist));
				if (!map.lineClear(px[a], pz[a], ax, az, need8) || !map.lineClear(ax, az, px[b], pz[b], need8)) continue;
				if (!apexTurnOk(ax, az, GroundNavMath.headingOf(ax - px[a], az - pz[a]), GroundNavMath.headingOf(px[b] - ax, pz[b] - az))) continue;
				double cost = segmentCost(px[a], pz[a], ax, az) + segmentCost(ax, az, px[b], pz[b]);
				if (cost > allowed) continue;
				apexX = ax;
				apexZ = az;
				return true;
			}
		}
		return false;
	}

	/** Smallest interpolated clearance (eighths) of the four hull corners at a pose. */
	private double cornerClearance(double x, double z, double h) {
		double fx = Math.sin(h) * rules.halfLength, fz = Math.cos(h) * rules.halfLength;
		double rx = -Math.cos(h) * rules.halfWidth, rz = Math.sin(h) * rules.halfWidth;
		double m = map.clearInterp(x + fx + rx, z + fz + rz);
		m = Math.min(m, map.clearInterp(x + fx - rx, z + fz - rz));
		m = Math.min(m, map.clearInterp(x - fx + rx, z - fz + rz));
		return Math.min(m, map.clearInterp(x - fx - rx, z - fz - rz));
	}

	/**
	 * True when the turn at the apex between legs of headings h1 and h2 can be made on the apex cell's slope: on a slope steeper than the
	 * side limit the hull must never face across it, so both legs have to point into the same half (both uphill or both downhill) and the
	 * turn passes through the fall line.
	 */
	private boolean apexTurnOk(double ax, double az, double h1, double h2) {
		double gx = map.gradXAt(ax, az), gz = map.gradZAt(ax, az);
		if (GroundNavMath.hypot(gx, gz) <= rules.sideLimit()) return true;
		double a1 = GroundNavRules.along(Math.sin(h1), Math.cos(h1), gx, gz), a2 = GroundNavRules.along(Math.sin(h2), Math.cos(h2), gx, gz);
		return a1 * a2 > 0.0;
	}

	/** Apex offsets of the V shortcut as tan of the leg angle: 15°, 25°, 35°, 45°, 55°. */
	private static final double[] V_TAN = { 0.268, 0.466, 0.700, 1.0, 1.428 };

	private double apexX = Double.NaN, apexZ;

	/** Cost of driving the straight segment a-b (samples every half metre with the rules' edge cost plus stuck penalties; +inf when a sample is unbuilt). */
	private double segmentCost(double ax, double az, double bx, double bz) {
		double dx = bx - ax, dz = bz - az, len = GroundNavMath.hypot(dx, dz);
		if (len < 1.0e-9) return 0.0;
		double ux = dx / len, uz = dz / len;
		int k = (int) Math.ceil(len / 0.5);
		double step = len / k, sum = 0.0;
		for (int i = 1; i <= k; i++) {
			double t = (double) i / k;
			double x = ax + dx * t, z = az + dz * t;
			int e = map.clear8At(x, z);
			if (e < 0) return Double.POSITIVE_INFINITY;
			double c = rules.edgeCost(step, ux, uz, map.gradXAt(x, z), map.gradZAt(x, z), map.classAt(x, z), e / 8.0, 0.0);
			if (c == Double.POSITIVE_INFINITY) return c;
			if (map.roadEdgeAt(x, z)) c *= rules.roadEdgeCost;
			if (map.penaltyCount() > 0) c += step * map.penaltyAt(x, z, tick);
			sum += c;
		}
		return sum;
	}

	/** Fillets and profiles the pulled polyline into the route (one call, bounded work). */
	void finish(GroundRoute r) {
		// 1. fillets
		double[] ox = new double[m * 40 + 2], oz = new double[m * 40 + 2], ov = new double[m * 40 + 2];
		int k = 0;
		double top = model.maxSpeed();
		ox[0] = qx[0];
		oz[0] = qz[0];
		ov[0] = top;
		k = 1;
		for (int v = 1; v + 1 < m; v++) {
			k = fillet(ox[k - 1], oz[k - 1], qx[v], qz[v], qx[v + 1], qz[v + 1], ox, oz, ov, k, top);
		}
		ox[k] = qx[m - 1];
		oz[k] = qz[m - 1];
		ov[k] = top;
		k++;
		// 2. cut long segments
		int total = 0;
		for (int a = 0; a + 1 < k; a++) total += Math.max(1, (int) Math.ceil(GroundNavMath.hypot(ox[a + 1] - ox[a], oz[a + 1] - oz[a]) / cutLength));
		total += 1;
		double[] rx = new double[total], rz = new double[total], rv = new double[total];
		int w = 0;
		for (int a = 0; a + 1 < k; a++) {
			int pieces = Math.max(1, (int) Math.ceil(GroundNavMath.hypot(ox[a + 1] - ox[a], oz[a + 1] - oz[a]) / cutLength));
			for (int p = 0; p < pieces; p++) {
				double t = (double) p / pieces;
				rx[w] = ox[a] + (ox[a + 1] - ox[a]) * t;
				rz[w] = oz[a] + (oz[a + 1] - oz[a]) * t;
				rv[w] = p == 0 ? ov[a] : Math.min(ov[a], ov[a + 1]);
				w++;
			}
		}
		rx[w] = ox[k - 1];
		rz[w] = oz[k - 1];
		rv[w] = ov[k - 1];
		w++;
		r.x = rx;
		r.z = rz;
		r.vCap = rv;
		r.finishGeometry();
		int cnt = r.n();
		// 3. heights, grade caps, corridor
		for (int a = 0; a < cnt; a++) {
			double hh = map.heightAt(rx[a], rz[a]);
			r.y[a] = Double.isNaN(hh) ? 0.0 : hh;
		}
		double[] along = new double[cnt];
		for (int a = 0; a < cnt; a++) {
			int b = a + 1 < cnt ? a + 1 : a, c = a > 0 ? a - 1 : a;
			double dx = rx[b] - rx[c], dz = rz[b] - rz[c], len = GroundNavMath.hypot(dx, dz);
			if (len < 1.0e-9) {
				along[a] = 0.0;
				continue;
			}
			along[a] = (map.gradXAt(rx[a], rz[a]) * dx + map.gradZAt(rx[a], rz[a]) * dz) / len;
			double cap = rules.slopeSpeed(along[a]);
			if (cap < rv[a]) rv[a] = cap;
		}
		for (int a = 0; a < cnt; a++) {
			// grade change toward the vertex ~6 m ahead (crest / foot): slow before it
			int b = a;
			while (b + 1 < cnt && r.s[b + 1] - r.s[a] <= 6.0) b++;
			double d = Math.abs(along[b] - along[a]);
			double cap = top * Math.max(0.3, 1.0 - d / gradeChangeFull);
			if (cap < rv[a]) rv[a] = cap;
		}
		for (int a = 0; a + 1 < cnt; a++) {
			double c = map.minClearAlong(rx[a], rz[a], rx[a + 1], rz[a + 1]);
			r.halfWidth[a] = c < 0.0 ? rules.clearNeed - 0.5 : Math.max(0.0, c - 0.5);
			if (r.halfWidth[a] < rules.clearNeed - 0.5 + 1.0) {
				double cap = 0.5 * top;
				if (cap < rv[a]) rv[a] = cap;
				if (cap < rv[a + 1]) rv[a + 1] = cap;
			}
		}
		rv[cnt - 1] = 0.0;
		// 3b. end trimming: pull the end back (≤ half a hull + 1 m) until the hull standing there, aligned with the last segment, has its
		// corners clear (a PARTIAL end at an unknown boundary or a goal against a wall is otherwise unreachable by the hull centre)
		if (cnt >= 2) {
			double endH = GroundNavMath.headingOf(rx[cnt - 1] - rx[cnt - 2], rz[cnt - 1] - rz[cnt - 2]);
			double maxBack = rules.halfLength + 1.0, backed = 0.0;
			double ex = rx[cnt - 1], ez = rz[cnt - 1];
			while (backed < maxBack && cornerClearance(ex, ez, endH) < (0.5 + 0.3) * 8.0) {
				ex -= Math.sin(endH) * 0.5;
				ez -= Math.cos(endH) * 0.5;
				backed += 0.5;
			}
			if (backed > 0.0 && GroundNavMath.hypot(ex - rx[cnt - 2], ez - rz[cnt - 2]) > 0.3) {
				rx[cnt - 1] = ex;
				rz[cnt - 1] = ez;
				r.finishGeometry();
			}
		}
		// 4. backward (brake) and forward (accel) passes
		double brake = model.brakeDecel, accel = model.accel;
		for (int a = cnt - 2; a >= 0; a--) {
			double ds = r.s[a + 1] - r.s[a];
			double allowed = Math.sqrt(rv[a + 1] * rv[a + 1] + 2.0 * brake * ds);
			if (allowed < rv[a]) rv[a] = allowed;
		}
		for (int a = 1; a < cnt; a++) {
			double ds = r.s[a] - r.s[a - 1];
			double allowed = Math.sqrt(rv[a - 1] * rv[a - 1] + 2.0 * accel * ds);
			if (allowed < rv[a]) rv[a] = allowed;
		}
		r.goalX = rx[cnt - 1];
		r.goalZ = rz[cnt - 1];
	}

	/** Appends the corner (prev -> corner -> next) as an arc or the corner itself; returns the new count. */
	private int fillet(double ax, double az, double cx, double cz, double bx, double bz, double[] ox, double[] oz, double[] ov, int k, double top) {
		double h1 = GroundNavMath.headingOf(cx - ax, cz - az), h2 = GroundNavMath.headingOf(bx - cx, bz - cz);
		double turn = GroundNavMath.wrap(h2 - h1);
		double theta = Math.abs(turn);
		if (theta < Math.toRadians(5.0)) {
			ox[k] = cx;
			oz[k] = cz;
			ov[k] = top;
			return k + 1;
		}
		double l1 = GroundNavMath.hypot(cx - ax, cz - az), l2 = GroundNavMath.hypot(bx - cx, bz - cz);
		double tanHalf = Math.tan(theta * 0.5);
		double dMax = 0.5 * Math.min(l1, l2);
		double[] fr = { 1.0, 0.75, 0.5, 0.35, 0.2 };
		for (int c = 0; c < fr.length; c++) {
			double v = top * fr[c];
			double radius = model.turnRadius(v);
			if (radius < 0.5) radius = 0.5;
			double d = radius * tanHalf;
			if (d > dMax) {
				d = dMax;
				radius = d / tanHalf;
				double vr = Math.sqrt(radius * model.lateralAccel);
				if (vr < v) v = vr;
			}
			if (radius < 0.5) continue;
			int kk = arc(cx, cz, h1, h2, d, radius, ox, oz, ov, k, v);
			if (kk > 0) return kk;
		}
		ox[k] = cx;
		oz[k] = cz;
		ov[k] = 1.0;
		return k + 1;
	}

	/** Samples the fillet arc (every ~1 m, at least 4 points) checking clearance and slope direction; 0 when it does not fit. */
	private int arc(double cx, double cz, double h1, double h2, double d, double radius, double[] ox, double[] oz, double[] ov, int k, double v) {
		double turn = GroundNavMath.wrap(h2 - h1);
		double theta = Math.abs(turn);
		double ux = Math.sin(h1), uz = Math.cos(h1);
		double tx = cx - ux * d, tz = cz - uz * d;
		double sgn = turn > 0.0 ? 1.0 : -1.0;
		// centre: perpendicular from the tangent point toward the inside of the turn
		double pxx = Math.cos(h1) * sgn, pzz = -Math.sin(h1) * sgn;
		double ccx = tx + pxx * radius, ccz = tz + pzz * radius;
		int steps = (int) Math.ceil(radius * theta / 1.0);
		if (steps < 4) steps = 4;
		if (steps > 36) steps = 36;
		int kk = k;
		for (int s = 0; s <= steps; s++) {
			double h = h1 + turn * s / steps;
			double sx = ccx - Math.cos(h) * sgn * radius, sz = ccz + Math.sin(h) * sgn * radius;
			if (!map.drivable(sx, sz, Math.sin(h), Math.cos(h), need8)) return 0;
			if (kk >= ox.length) return 0;
			ox[kk] = sx;
			oz[kk] = sz;
			ov[kk] = v;
			kk++;
		}
		return kk;
	}
}
