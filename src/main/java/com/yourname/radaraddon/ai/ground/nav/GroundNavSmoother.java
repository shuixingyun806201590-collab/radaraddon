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
 * cap ({@link GroundNavRules#slopeSpeed}), on a grade over {@code steepTan} the bend cap {@code steepYaw} / curvature (GV-20), the grade-change cap (|Δgradient| to the vertex ~6 m ahead: 0.4 of tan over that window is a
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
	/** GV-20: how far (m) a car's route vertex may move across the route toward the middle of a narrow passage ({@link #centre}). */
	public double centreShift = 1.5;
	/** GV-20: the most a car's route offset grows per metre along the route (tan 8°). */
	public double centreSlope = 0.14;
	/** GV-20: car routes pull and fillet at the car's full centre need first ({@link #full8}); false = the relaxed search need only. */
	public boolean twoLevel = true;
	/** GV-20: car fillets keep the car's turning radius and merge two corners whose legs are too short for it ({@link #fillet} strict). */
	public boolean carFillets = true;
	private boolean[] opin = new boolean[0];
	// input
	private double[] px, pz;
	private int n;
	// string pulling state
	private double[] qx, qz;
	private int m, i, j;
	private boolean pulled;
	private int need8;
	/**
	 * GV-20 (car): the clearance the pulling and the fillets try first — the car's centre need, over the relaxed search need it falls back
	 * to only where the full need gets no further than the next vertex. Pulled at the relaxed need alone, a line round a town corner hugged
	 * the inside lamp post at 29 / 8 cell while the local layer holds the hull centre at 33 / 8: the car could not follow it (braked to a
	 * stop, "route blocked", replanned the same line). Tanks: the two are the same.
	 */
	private int full8, pullNeed;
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
		full8 = model.car() && twoLevel ? Math.max(need8, rules.clearNeed8) : need8;
		pullNeed = full8;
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
				if (j <= i + 1 && pullNeed != need8) {
					// the full need sees no further than the next vertex: pull this stretch at the search's relaxed need
					pullNeed = need8;
					j = i + 1;
					pullStep = 0;
					continue;
				}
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
				pullNeed = full8;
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
		if (map.lineClear(px[a], pz[a], px[b], pz[b], pullNeed)) {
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
				if (!map.lineClear(px[a], pz[a], ax, az, pullNeed) || !map.lineClear(ax, az, px[b], pz[b], pullNeed)) continue;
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
		opin = new boolean[ox.length];
		int k = 0;
		double top = model.maxSpeed();
		ox[0] = qx[0];
		oz[0] = qz[0];
		ov[0] = top;
		k = 1;
		for (int v = 1; v + 1 < m; v++) {
			if (model.car() && carFillets) {
				// GV-20: a car's arc has at least its turning radius; where the legs are too short for that, the corner and the next one
				// make one wider turn about the crossing of the outer legs
				int kk = fillet(ox[k - 1], oz[k - 1], qx[v], qz[v], qx[v + 1], qz[v + 1], ox, oz, ov, k, top, true);
				if (kk >= 0) {
					k = kk;
					continue;
				}
				if (v + 2 < m && crossing(ox[k - 1], oz[k - 1], qx[v], qz[v], qx[v + 1], qz[v + 1], qx[v + 2], qz[v + 2])
						&& map.lineClear(ox[k - 1], oz[k - 1], crossX, crossZ, need8) && map.lineClear(crossX, crossZ, qx[v + 2], qz[v + 2], need8)) {
					kk = fillet(ox[k - 1], oz[k - 1], crossX, crossZ, qx[v + 2], qz[v + 2], ox, oz, ov, k, top, true);
					if (kk >= 0) {
						k = kk;
						v++;
						continue;
					}
				}
			}
			k = fillet(ox[k - 1], oz[k - 1], qx[v], qz[v], qx[v + 1], qz[v + 1], ox, oz, ov, k, top, false);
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
		boolean[] rpin = new boolean[total];
		int w = 0;
		for (int a = 0; a + 1 < k; a++) {
			int pieces = Math.max(1, (int) Math.ceil(GroundNavMath.hypot(ox[a + 1] - ox[a], oz[a + 1] - oz[a]) / cutLength));
			for (int p = 0; p < pieces; p++) {
				double t = (double) p / pieces;
				rx[w] = ox[a] + (ox[a + 1] - ox[a]) * t;
				rz[w] = oz[a] + (oz[a + 1] - oz[a]) * t;
				rv[w] = p == 0 ? ov[a] : Math.min(ov[a], ov[a + 1]);
				rpin[w] = p == 0 && opin[a];
				w++;
			}
		}
		rx[w] = ox[k - 1];
		rz[w] = oz[k - 1];
		rv[w] = ov[k - 1];
		w++;
		if (model.car() && centreShift > 0.0) centre(rx, rz, rpin, w);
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
		// GV-20: a bend on a steep grade at the driver's steep-slope yaw rate (the turn over the two segments meeting at the vertex: the
		// route is cut to ≤ 4 m and fillet arcs are sampled every ~1 m, so this is the arc's curvature; a wider window under-reads an S on a
		// ramp). The grade the hull pitches to is the steepest within half a hull + 1 m: a bend at the foot of a ramp is taken still pitched.
		// Tracked only: a car's bend is bounded by its turning circle, not its yaw rate, and slowed to a crawl on a ramp it does worse
		// (GV-20 bench: river bridge / town / long cut lost with the cap on the wheeled IFV)
		if (rules.steepYaw > 0.0 && !model.car())
			for (int a = 1, lo = 0, hi = 0; a + 1 < cnt; a++) {
				double reachS = rules.halfLength + 1.0, steep = 0.0;
				while (r.s[a] - r.s[lo] > reachS) lo++;
				while (hi + 1 < cnt && r.s[hi + 1] - r.s[a] <= reachS) hi++;
				for (int b = lo; b <= hi; b++) steep = Math.max(steep, Math.abs(along[b]));
				if (steep <= rules.steepTan) continue;
				double h1 = GroundNavMath.headingOf(rx[a] - rx[a - 1], rz[a] - rz[a - 1]), h2 = GroundNavMath.headingOf(rx[a + 1] - rx[a], rz[a + 1] - rz[a]);
				double ds = 0.5 * (r.s[a + 1] - r.s[a - 1]), turn = Math.abs(GroundNavMath.wrap(h2 - h1));
				if (ds < 1.0e-6 || turn < 1.0e-3) continue;
				double cap = Math.max(1.0, rules.steepYaw * ds / turn);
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

	/**
	 * GV-20 (car): moves each inner vertex of the cut route across the route, at most {@link #centreShift} metres, to where the
	 * interpolated clearance is largest, when it stands within a cell of the car's centre need ({@code clearNeed8 + 8}). The car's route
	 * search and string pulling keep the relaxed {@code routeNeed8} (half a cell under the need: 9-wide bridges and bores), so in a
	 * 9-wide town street (lamp posts, awnings) the pulled line ran a metre off the middle and the 7 m hull, already a metre off, drove its
	 * corner into a lamp post. Fillet arcs, sharp corners and the two ends stay put ({@code pin}); an offset grows at most
	 * {@link #centreSlope} per metre from the nearest pinned vertex and between neighbours (a lane change, no kink: pushed toward a
	 * junction's open middle, a fillet's ends made the turn sharper than the car could follow); a shifted segment that is not clear at the
	 * pulling need puts both ends back.
	 */
	private void centre(double[] rx, double[] rz, boolean[] pin, int w) {
		if (w < 3) return;
		int want = rules.clearNeed8 + 8;
		double[] off = new double[w], nx = new double[w], nz = new double[w], s = new double[w];
		for (int a = 1; a < w; a++) s[a] = s[a - 1] + GroundNavMath.hypot(rx[a] - rx[a - 1], rz[a] - rz[a - 1]);
		int steps = (int) Math.floor(centreShift / 0.25 + 1.0e-9);
		boolean any = false;
		for (int a = 1; a + 1 < w; a++) {
			if (pin[a]) continue;
			double dx = rx[a + 1] - rx[a - 1], dz = rz[a + 1] - rz[a - 1], len = GroundNavMath.hypot(dx, dz);
			if (len < 1.0e-6) continue;
			nx[a] = dz / len;
			nz[a] = -dx / len;
			if (map.clear8At(rx[a], rz[a]) < 0) continue;
			double best = map.clearInterp(rx[a], rz[a]);
			if (best >= want) continue;
			double bo = 0.0;
			for (int q = 1; q <= steps; q++) {
				for (int sgn = -1; sgn <= 1; sgn += 2) {
					double o = 0.25 * q * sgn, x = rx[a] + nx[a] * o, z = rz[a] + nz[a] * o;
					if (map.clear8At(x, z) < need8) continue;
					double c = map.clearInterp(x, z);
					if (c > best + 0.5) {
						best = c;
						bo = o;
					}
				}
			}
			off[a] = bo;
			if (bo != 0.0) any = true;
		}
		if (!any) return;
		// slope limit: from the nearest pinned vertex (either side) and between neighbours
		double last = 0.0;
		for (int a = 0; a < w; a++) {
			if (a == 0 || a == w - 1 || pin[a]) last = s[a];
			double lim = centreSlope * (s[a] - last);
			off[a] = Math.max(-lim, Math.min(lim, off[a]));
		}
		last = s[w - 1];
		for (int a = w - 1; a >= 0; a--) {
			if (a == 0 || a == w - 1 || pin[a]) last = s[a];
			double lim = centreSlope * (last - s[a]);
			off[a] = Math.max(-lim, Math.min(lim, off[a]));
		}
		for (int a = 1; a < w; a++) {
			double lim = centreSlope * (s[a] - s[a - 1]);
			off[a] = Math.max(off[a - 1] - lim, Math.min(off[a - 1] + lim, off[a]));
		}
		for (int a = w - 2; a >= 0; a--) {
			double lim = centreSlope * (s[a + 1] - s[a]);
			off[a] = Math.max(off[a + 1] - lim, Math.min(off[a + 1] + lim, off[a]));
		}
		double[] sx = new double[w], sz = new double[w];
		for (int a = 0; a < w; a++) {
			boolean fixed = a == 0 || a == w - 1 || pin[a];
			sx[a] = fixed ? rx[a] : rx[a] + nx[a] * off[a];
			sz[a] = fixed ? rz[a] : rz[a] + nz[a] * off[a];
		}
		for (int pass = 0; pass < 8; pass++) {
			boolean changed = false;
			for (int a = 0; a + 1 < w; a++) {
				boolean moved = sx[a] != rx[a] || sz[a] != rz[a] || sx[a + 1] != rx[a + 1] || sz[a + 1] != rz[a + 1];
				if (!moved || map.lineClear(sx[a], sz[a], sx[a + 1], sz[a + 1], need8)) continue;
				sx[a] = rx[a];
				sz[a] = rz[a];
				sx[a + 1] = rx[a + 1];
				sz[a + 1] = rz[a + 1];
				changed = true;
			}
			if (!changed) break;
		}
		System.arraycopy(sx, 0, rx, 0, w);
		System.arraycopy(sz, 0, rz, 0, w);
	}

	private double crossX, crossZ;

	/**
	 * GV-20: the crossing of line a→c (ahead of c) with line b→e (before b) into crossX / crossZ: the corner of one turn replacing the two at
	 * c and b. False when the lines are near parallel, the crossing is not ahead of c and behind e, or it lies more than 10 m from c.
	 */
	private boolean crossing(double ax, double az, double cx, double cz, double bx, double bz, double ex, double ez) {
		double ux = cx - ax, uz = cz - az, wx = ex - bx, wz = ez - bz;
		double lu = GroundNavMath.hypot(ux, uz), lw = GroundNavMath.hypot(wx, wz);
		if (lu < 1.0e-6 || lw < 1.0e-6) return false;
		ux /= lu;
		uz /= lu;
		wx /= lw;
		wz /= lw;
		double den = ux * wz - uz * wx;
		if (Math.abs(den) < 0.05) return false;
		double t = ((bx - cx) * wz - (bz - cz) * wx) / den;
		double s = ((bx - cx) * uz - (bz - cz) * ux) / den;
		if (t < 0.0 || t > 10.0 || s > lw) return false;
		crossX = cx + ux * t;
		crossZ = cz + uz * t;
		return true;
	}

	/**
	 * Appends the corner (prev -> corner -> next) as an arc or the corner itself; returns the new count. {@code strict} (GV-20, car): only
	 * arcs of at least the car's turning radius ({@link GroundModel#minTurnRadius}), the whole incoming leg usable (the previous corner is
	 * already done), −1 when none fits — a tighter arc the 12 m car cannot steer ran it wide into a plaza's far side.
	 */
	private int fillet(double ax, double az, double cx, double cz, double bx, double bz, double[] ox, double[] oz, double[] ov, int k, double top, boolean strict) {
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
		double dMax = strict ? Math.min(l1, 0.5 * l2) : 0.5 * Math.min(l1, l2);
		double[] fr = { 1.0, 0.75, 0.5, 0.35, 0.2 };
		for (int pass = full8 != need8 ? 0 : 1; pass < 2; pass++)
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
			if (strict && radius < model.minTurnRadius() - 1.0e-6) continue;
			int kk = arc(cx, cz, h1, h2, d, radius, ox, oz, ov, k, v, pass == 0 ? full8 : need8);
			if (kk > 0) {
				for (int q = k; q < kk; q++) opin[q] = true;
				return kk;
			}
		}
		if (strict) return -1;
		ox[k] = cx;
		oz[k] = cz;
		ov[k] = 1.0;
		opin[k] = true;
		return k + 1;
	}

	/** Samples the fillet arc (every ~1 m, at least 4 points) checking clearance and slope direction; 0 when it does not fit. */
	private int arc(double cx, double cz, double h1, double h2, double d, double radius, double[] ox, double[] oz, double[] ov, int k, double v, int need) {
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
			if (!map.drivable(sx, sz, Math.sin(h), Math.cos(h), need)) return 0;
			if (kk >= ox.length) return 0;
			ox[kk] = sx;
			oz[kk] = sz;
			ov[kk] = v;
			kk++;
		}
		return kk;
	}
}
