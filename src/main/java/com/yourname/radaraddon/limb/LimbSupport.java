package com.yourname.radaraddon.limb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * LIMB-3 R3d (user 11-17 「做双足和4足6足8足和更多足的 … 玩家无论怎么搭建 系统自动自适应控制」): which feet a walker of any
 * number of legs, placed anyhow, keeps down when - from where its feet stand (walk frame: x along the walk, y to its
 * right, the centre of mass at the origin):
 * <ul>
 *   <li>{@link #margin}: how far the centre of mass is inside the support polygon of the feet down (blocks; negative =
 *       outside it; two feet: minus its distance from the line between them - a trot's diagonal pair holds the body on
 *       that line).</li>
 *   <li>{@link #gaitMargin}: the least margin over a cycle of a gait (each leg's phase, the duty, the stride: a foot down
 *       runs from half a stride ahead to half a stride behind its place).</li>
 *   <li>{@link #alternate}: the two groups that take turns (phases 0 / ½) with the best margin - a quadruped's diagonal
 *       pairs, a hexapod's tripods, an octopod's tetrapods.</li>
 *   <li>{@link #wave}: one leg up at a time, in the order with the best margin (a quadruped's crawl, a hexapod's wave), or
 *       mirror pairs across the walk up together ({@link #together}: an octopod's crawl).</li>
 * </ul>
 * Pure (no game classes). Top-level class.
 */
public final class LimbSupport {
	/** Samples over a cycle for {@link #gaitMargin}. */
	public static final int SAMPLES = 40;
	/** Legs past this many: {@link #wave} orders them back to front, side by side, instead of trying every order. */
	public static final int SEARCH_MAX = 8;

	private LimbSupport() {}

	/**
	 * Signed distance (blocks) of point (cx, cy) inside the convex hull of the points {@code x}/{@code y} where {@code use}
	 * (null = all): positive inside (to the nearest edge), negative outside (minus the distance to the hull); one point
	 * or points on a line: minus the distance to them. None: −∞.
	 */
	public static double margin(double[] x, double[] y, boolean[] use, double cx, double cy) {
		List<double[]> p = new ArrayList<>();
		for (int i = 0; i < x.length && i < y.length; i++) {
			if ((use == null || use[i]) && Double.isFinite(x[i]) && Double.isFinite(y[i])) {
				p.add(new double[] {x[i], y[i]});
			}
		}
		if (p.isEmpty()) {
			return Double.NEGATIVE_INFINITY;
		}
		List<double[]> h = hull(p);
		if (h.size() == 1) {
			return -Math.hypot(cx - h.get(0)[0], cy - h.get(0)[1]);
		}
		if (h.size() == 2) {
			return -segment(cx, cy, h.get(0), h.get(1));
		}
		boolean inside = true;
		double nearest = Double.POSITIVE_INFINITY;
		for (int k = 0; k < h.size(); k++) {
			double[] a = h.get(k), b = h.get((k + 1) % h.size());
			// the hull runs counter-clockwise: inside is left of every edge
			double cross = (b[0] - a[0]) * (cy - a[1]) - (b[1] - a[1]) * (cx - a[0]);
			if (cross < 0.0) {
				inside = false;
			}
			nearest = Math.min(nearest, segment(cx, cy, a, b));
		}
		return inside ? nearest : -nearest;
	}

	/** Distance from (cx, cy) to segment a-b. */
	static double segment(double cx, double cy, double[] a, double[] b) {
		double dx = b[0] - a[0], dy = b[1] - a[1], len = dx * dx + dy * dy;
		double t = len > 1.0e-12 ? Math.max(0.0, Math.min(1.0, ((cx - a[0]) * dx + (cy - a[1]) * dy) / len)) : 0.0;
		return Math.hypot(cx - (a[0] + t * dx), cy - (a[1] + t * dy));
	}

	/** Convex hull, counter-clockwise (x right, y up as drawn), collinear points dropped (monotone chain). */
	static List<double[]> hull(List<double[]> pts) {
		double[][] p = pts.toArray(new double[0][]);
		Arrays.sort(p, (u, v) -> u[0] != v[0] ? Double.compare(u[0], v[0]) : Double.compare(u[1], v[1]));
		List<double[]> h = new ArrayList<>();
		for (int pass = 0; pass < 2; pass++) {
			int start = h.size();
			for (int i = 0; i < p.length; i++) {
				double[] q = p[pass == 0 ? i : p.length - 1 - i];
				while (h.size() >= start + 2 && cross(h.get(h.size() - 2), h.get(h.size() - 1), q) <= 1.0e-12) {
					h.remove(h.size() - 1);
				}
				h.add(q);
			}
			h.remove(h.size() - 1);
		}
		if (h.isEmpty()) {
			h.add(p[0]);
		}
		// all points the same / on a line: the two ends
		if (h.size() == 2 && Math.hypot(h.get(0)[0] - h.get(1)[0], h.get(0)[1] - h.get(1)[1]) < 1.0e-9) {
			h.remove(1);
		}
		return h;
	}

	private static double cross(double[] o, double[] a, double[] b) {
		return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
	}

	/**
	 * The least margin ({@link #margin}, around the origin) over a cycle of a gait: leg i down while (t + phase[i]) mod 1 <
	 * {@code duty}, its foot then {@code stride}·(½ − (that) / duty) along the walk from its place (x[i], y[i]); sampled
	 * {@link #SAMPLES} times a cycle.
	 */
	public static double gaitMargin(double[] x, double[] y, double[] phase, double duty, double stride) {
		int n = x.length;
		double worst = Double.POSITIVE_INFINITY;
		double[] fx = new double[n];
		boolean[] down = new boolean[n];
		for (int s = 0; s < SAMPLES; s++) {
			double t = (s + 0.5) / SAMPLES;
			for (int i = 0; i < n; i++) {
				double c = t + phase[i];
				c -= Math.floor(c);
				down[i] = c < duty;
				fx[i] = x[i] + (down[i] ? stride * (0.5 - c / duty) : 0.0);
			}
			worst = Math.min(worst, margin(fx, y, down, 0.0, 0.0));
		}
		return worst;
	}

	/**
	 * Two groups taking turns (phase 0 / ½), each at least two legs: the split with the best {@link #gaitMargin} at
	 * {@code duty} (a trot's) and {@code stride}, the evener group sizes when as good (within a hundredth of a block);
	 * {phases..., margin}. Fewer than four legs: null.
	 */
	public static double[] alternate(double[] x, double[] y, double duty, double stride) {
		int n = x.length;
		if (n < 4 || n > 16) {
			return null;
		}
		double best = Double.NEGATIVE_INFINITY;
		double[] bestPhase = null;
		double[] phase = new double[n];
		// leg 0 always in the first group: every split once
		for (int mask = 0; mask < 1 << (n - 1); mask++) {
			int a = 1 + Integer.bitCount(mask);
			if (a < 2 || n - a < 2) {
				continue;
			}
			phase[0] = 0.0;
			for (int i = 1; i < n; i++) {
				phase[i] = (mask >> (i - 1) & 1) != 0 ? 0.0 : 0.5;
			}
			double m = gaitMargin(x, y, phase, duty, stride);
			if (m > best + 1.0e-2 || m > best - 1.0e-2 && bestPhase != null && Math.abs(2 * a - n) < Math.abs(2 * count(bestPhase) - n)) {
				best = Math.max(best, m);
				bestPhase = phase.clone();
			}
		}
		if (bestPhase == null) {
			return null;
		}
		double[] out = Arrays.copyOf(bestPhase, n + 1);
		out[n] = best;
		return out;
	}

	private static int count(double[] phase) {
		int c = 0;
		for (double p : phase) {
			c += p == 0.0 ? 1 : 0;
		}
		return c;
	}

	/** Two feet within this (blocks) of each other's mirror image across the walk are a pair ({@link #mirror}). */
	public static final double MIRROR_TOL = 0.6;
	/** A crawl lifts mirror pairs together only if, the feet where they stand, every pair's turn keeps this margin (blocks). */
	public static final double PAIR_MIN = 0.3;

	/**
	 * Each foot's mirror image across the walk (x the same within {@link #MIRROR_TOL}, y opposite): its index, −1 none (a
	 * foot on the walk's line has none).
	 */
	public static int[] mirror(double[] x, double[] y) {
		int n = x.length;
		int[] m = new int[n];
		Arrays.fill(m, -1);
		for (int i = 0; i < n; i++) {
			if (m[i] >= 0 || Math.abs(y[i]) < MIRROR_TOL / 2) {
				continue;
			}
			int best = -1;
			double d = MIRROR_TOL;
			for (int j = 0; j < n; j++) {
				double e = Math.hypot(x[j] - x[i], y[j] + y[i]);
				if (j != i && m[j] < 0 && Math.abs(y[j]) >= MIRROR_TOL / 2 && e < d) {
					d = e;
					best = j;
				}
			}
			if (best >= 0) {
				m[i] = best;
				m[best] = i;
			}
		}
		return m;
	}

	/**
	 * How many legs a crawl lifts at a time: a mirror pair (2) when more than four legs all pair off as mirror images across
	 * the walk and some order of the pairs keeps the body up ({@link #PAIR_MIN}, the feet where they stand); else one.
	 * A pair across the walk leaves the push on both sides even; offline (no steering) an octopod crawling in mirror pairs
	 * walked dead straight (0.00°, feet slipping 0.86 m/s), in diagonal pairs it yawed −5.6° in 20 s (1.7 m/s), one leg at a
	 * time +11.0° (2.1 m/s).
	 */
	public static int together(double[] x, double[] y) {
		int n = x.length;
		if (n <= 4) {
			return 1;
		}
		for (int p : mirror(x, y)) {
			if (p < 0) {
				return 1;
			}
		}
		double[] w = wave(x, y, 1.0 - 0.8 / ((n + 1) / 2), 0.0, 2);
		return w != null && w[n] >= PAIR_MIN ? 2 : 1;
	}

	/** One leg up at a time: {@link #wave(double[], double[], double, double, int)} with one leg a turn. */
	public static double[] wave(double[] x, double[] y, double duty, double stride) {
		return wave(x, y, duty, stride, 1);
	}

	/**
	 * A crawl's phases: {@code together} 1 - one leg up at a time, the order (phases k/n in the order the legs lift) with
	 * the best {@link #gaitMargin} (every order up to {@link #SEARCH_MAX} legs; more: back to front, the sides taking turns);
	 * 2 - mirror pairs ({@link #mirror}) up together, every order of the pairs (legs without a mirror: null). {phases...,
	 * margin}. Fewer than four legs: null.
	 */
	public static double[] wave(double[] x, double[] y, double duty, double stride, int together) {
		int n = x.length;
		if (n < 4) {
			return null;
		}
		double[] bestPhase = null;
		double best = Double.NEGATIVE_INFINITY;
		if (together >= 2) {
			int[] m = mirror(x, y);
			List<int[]> pairs = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				if (m[i] < 0) {
					return null;
				}
				if (m[i] > i) {
					pairs.add(new int[] {i, m[i]});
				}
			}
			int turns = pairs.size();
			int[] rest = new int[turns - 1];
			for (int i = 0; i < rest.length; i++) {
				rest[i] = i + 1;
			}
			do {
				double[] phase = new double[n];
				for (int j = 0; j < turns; j++) {
					int pj = j == 0 ? 0 : rest[j - 1];
					for (int leg : pairs.get(pj)) {
						phase[leg] = phaseAt(j, turns);
					}
				}
				double g = gaitMargin(x, y, phase, duty, stride);
				if (g > best + 1.0e-9) {
					best = g;
					bestPhase = phase;
				}
			} while (rest.length > 0 && nextPermutation(rest));
		} else if (n <= SEARCH_MAX) {
			// leg 0 lifts first: every order once (the rest permuted)
			int[] rest = new int[n - 1];
			for (int i = 0; i < rest.length; i++) {
				rest[i] = i + 1;
			}
			do {
				double[] phase = new double[n];
				phase[0] = phaseAt(0, n);
				for (int i = 0; i < rest.length; i++) {
					phase[rest[i]] = phaseAt(i + 1, n);
				}
				double g = gaitMargin(x, y, phase, duty, stride);
				if (g > best + 1.0e-9) {
					best = g;
					bestPhase = phase;
				}
			} while (nextPermutation(rest));
		} else {
			// each side back to front, the sides taking turns (left, right, left, ...)
			List<Integer> left = new ArrayList<>(), right = new ArrayList<>(), seq = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				(y[i] < 0 ? left : right).add(i);
			}
			left.sort((a, b) -> Double.compare(x[a], x[b]));
			right.sort((a, b) -> Double.compare(x[a], x[b]));
			for (int i = 0; i < Math.max(left.size(), right.size()); i++) {
				if (i < left.size()) {
					seq.add(left.get(i));
				}
				if (i < right.size()) {
					seq.add(right.get(i));
				}
			}
			bestPhase = new double[n];
			for (int i = 0; i < n; i++) {
				bestPhase[seq.get(i)] = phaseAt(i, n);
			}
			best = gaitMargin(x, y, bestPhase, duty, stride);
		}
		if (bestPhase == null) {
			return null;
		}
		double[] out = Arrays.copyOf(bestPhase, n + 1);
		out[n] = best;
		return out;
	}

	/** The k-th leg to lift (of n) lifts k/n of a cycle after the first: its phase. */
	static double phaseAt(int k, int n) {
		double p = 1.0 - (double) k / n;
		return p >= 1.0 ? 0.0 : p;
	}

	/** Lexicographic next permutation in place; false after the last. */
	static boolean nextPermutation(int[] a) {
		int i = a.length - 2;
		while (i >= 0 && a[i] >= a[i + 1]) {
			i--;
		}
		if (i < 0) {
			return false;
		}
		int j = a.length - 1;
		while (a[j] <= a[i]) {
			j--;
		}
		int t = a[i];
		a[i] = a[j];
		a[j] = t;
		for (int l = i + 1, r = a.length - 1; l < r; l++, r--) {
			t = a[l];
			a[l] = a[r];
			a[r] = t;
		}
		return true;
	}
}
