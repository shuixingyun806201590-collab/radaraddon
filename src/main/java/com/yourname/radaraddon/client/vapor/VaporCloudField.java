package com.yourname.radaraddon.client.vapor;

import java.util.Arrays;

/**
 * Continuous visual cloud over the rear half of an aircraft, in the same aero coordinates as {@link VaporAeroResult}.
 * The physical cooling field decides strength; this field preserves the full, fuselage-bridging envelope used by puffs.
 * Built on the worker from the original wing strips, never from the capped/random emission points. Arrays are owned by
 * this result and are read-only after publication. Bounds and spacing depend on wing geometry, not on cloud strength.
 */
public final class VaporCloudField {
	public static final int MAX_DIMENSION = 80, MAX_POINTS = 160_000;
	private static final double GRID_EPSILON = 1e-6;
	private static final VaporCloudField EMPTY = new VaporCloudField(1, 1, 1, 0, 0, 0, 1, 1, 0, new float[1], 0);
	public final int nx, ny, nz;
	public final double ox, oy, oz, h;
	/** Maximum wing chord (blocks), for choosing cloud-detail and extinction scales. */
	public final double scale;
	public final float strength;
	/** Grid samples, indexed (k * ny + j) * nx + i; finite 0..1. Do not mutate after publication. */
	public final float[] density;
	private final double mass;

	private VaporCloudField(int nx, int ny, int nz, double ox, double oy, double oz, double h, double scale,
			float strength, float[] density, double mass) {
		this.nx = nx; this.ny = ny; this.nz = nz;
		this.ox = ox; this.oy = oy; this.oz = oz; this.h = h; this.scale = scale;
		this.strength = strength; this.density = density; this.mass = mass;
	}

	public static VaporCloudField empty() { return EMPTY; }
	public int index(int i, int j, int k) { return (k * ny + j) * nx + i; }
	public boolean isEmpty() { return mass <= 0; }
	/** Integral of the sampled density, in block cubed; also useful for deterministic field validation. */
	public double total() { return mass; }

	/** Clear-air field with identical coordinates, for decay when no further worker result will be submitted. */
	VaporCloudField cleared() {
		return isEmpty() ? this : new VaporCloudField(nx, ny, nz, ox, oy, oz, h, scale, 0, new float[density.length], 0);
	}

	public float at(int i, int j, int k) {
		return i < 0 || j < 0 || k < 0 || i >= nx || j >= ny || k >= nz ? 0 : density[index(i, j, k)];
	}

	/**
	 * Only grid coordinates are compared here; the caller must also check main part identity/version and aero axes.
	 * The tiny tolerance admits round-off from a rigid aircraft's world-to-local round trip, not a visibly moved grid.
	 */
	public boolean sameGrid(VaporCloudField other) {
		if (other == null || nx != other.nx || ny != other.ny || nz != other.nz) return false;
		double tolerance = Math.min(h, other.h) * GRID_EPSILON;
		return Math.abs(ox - other.ox) <= tolerance && Math.abs(oy - other.oy) <= tolerance
				&& Math.abs(oz - other.oz) <= tolerance && Math.abs(h - other.h) <= tolerance
				&& Math.abs(scale - other.scale) <= tolerance;
	}

	/**
	 * Snapshot a running transition on {@code target}'s grid, only when another result interrupts it. A null start means
	 * clear air. Sampling in aero coordinates also handles tolerated floating-point differences between the two grids.
	 */
	static VaporCloudField blended(VaporCloudField start, VaporCloudField target, double amount) {
		double a = Double.isFinite(amount) ? clamp(amount) : 0;
		if (a >= 1) return target;
		if (a <= 0 && start != null && start.sameGrid(target)) return start;
		float[] values = new float[target.density.length];
		double mass = 0;
		for (int k = 1; k < target.nz - 1; k++) for (int j = 1; j < target.ny - 1; j++) for (int i = 1; i < target.nx - 1; i++) {
			int n = target.index(i, j, k);
			double before = start == null ? 0 : start.sample(target.ox + i * target.h, target.oy + j * target.h, target.oz + k * target.h);
			float value = (float) mix(before, target.density[n], a);
			values[n] = value;
			mass += value;
		}
		float strength = (float) mix(start == null ? 0 : start.strength, target.strength, a);
		return new VaporCloudField(target.nx, target.ny, target.nz, target.ox, target.oy, target.oz,
				target.h, target.scale, strength, values, mass * target.h * target.h * target.h);
	}

	/** Trilinear density at an aero-space point. Outside the zero-bordered grid is clear air. */
	public float sample(double x, double y, double z) {
		double gx = (x - ox) / h, gy = (y - oy) / h, gz = (z - oz) / h;
		// Positive bounds reject NaN and both infinities; all eight neighbours are in bounds.
		if (!(gx >= 0 && gx < nx - 1 && gy >= 0 && gy < ny - 1 && gz >= 0 && gz < nz - 1)) return 0;
		int i = (int) gx, j = (int) gy, k = (int) gz;
		double fx = gx - i, fy = gy - j, fz = gz - k;
		int lo = index(i, j, k), hi = lo + nx * ny;
		double a = mix(density[lo], density[lo + 1], fx), b = mix(density[lo + nx], density[lo + nx + 1], fx);
		double c = mix(density[hi], density[hi + 1], fx), d = mix(density[hi + nx], density[hi + nx + 1], fx);
		return (float) mix(mix(a, b, fy), mix(c, d, fy), fz);
	}

	/** Builds a bounded isotropic grid. A valid wing retains the same all-zero grid when its strength reaches zero. */
	public static VaporCloudField build(VaporWing wing, double requestedStrength) {
		VaporWing w = validWing(wing);
		if (w.count == 0) return EMPTY;
		double strength = Double.isFinite(requestedStrength) ? clamp(requestedStrength) : 0;
		Integer[] order = new Integer[w.count];
		double zLo = Double.POSITIVE_INFINITY, zHi = Double.NEGATIVE_INFINITY, root = 0;
		double xLo = Double.POSITIVE_INFINITY, xHi = Double.NEGATIVE_INFINITY;
		double yLo = Double.POSITIVE_INFINITY, yHi = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < w.count; i++) {
			order[i] = i;
			zLo = Math.min(zLo, w.z[i] - w.halfWidth[i]); zHi = Math.max(zHi, w.z[i] + w.halfWidth[i]);
			xLo = Math.min(xLo, w.xTe[i]); xHi = Math.max(xHi, w.xLe[i]);
			yLo = Math.min(yLo, w.y[i]); yHi = Math.max(yHi, w.y[i]);
			root = Math.max(root, w.chord(i));
		}
		Arrays.sort(order, (p, q) -> Double.compare(w.z[p], w.z[q]));
		// Full-strength F-15 envelope, independent of the particular result's strength.
		xLo -= .8 * root;
		yLo += .15;
		yHi += .15 + .36 * root;
		double span = zHi - zLo, width = xHi - xLo, height = yHi - yLo;
		double longest = Math.max(span, Math.max(width, height));
		if (!Double.isFinite(longest) || longest <= 0 || !Double.isFinite(root) || root <= 0) return EMPTY;
		double h = Math.max(.05, longest / (MAX_DIMENSION - 4));
		int nx, ny, nz;
		while (true) {
			nx = dimension(width, h); ny = dimension(height, h); nz = dimension(span, h);
			long points = (long) nx * ny * nz;
			if (nx <= MAX_DIMENSION && ny <= MAX_DIMENSION && nz <= MAX_DIMENSION && points <= MAX_POINTS) break;
			h *= Math.max(1.01, Math.cbrt((double) points / MAX_POINTS));
		}
		double ox = xLo - h, oy = yLo - h, oz = zLo - h;
		// Reject unrepresentable bounds/integrals; there is no arbitrary aircraft-size limit here.
		if (!Double.isFinite(ox) || !Double.isFinite(oy) || !Double.isFinite(oz)
				|| !Double.isFinite(h * h * h * MAX_POINTS)) return EMPTY;
		float[] density = new float[nx * ny * nz];
		double mass = 0;
		if (strength > 0) {
			double half = Math.max(.5, span * .5), zc = zLo + span * .5;
			double cover = .45 + .55 * strength, front = .3 - .2 * strength;
			double aft = (.2 + .6 * strength) * root, thick = (.5 + .5 * strength) * root;
			double[] section = new double[3];
			// The outer grid layer stays exactly zero, so interpolation cannot expose an atlas/grid boundary.
			for (int k = 1; k < nz - 1; k++) {
				double z = oz + k * h, u = Math.abs(z - zc) / half;
				if (u >= 1 || !section(w, order, z, section)) continue;
				double ws = smooth((cover + .12 - u) / .3) * smooth((1 - u) / .14);
				if (ws <= 0) continue;
				double le = section[0], te = section[1], bottom = section[2] + .15;
				double xf = le - front * (le - te), xb = te - aft * Math.sqrt(Math.max(0, 1 - u * u));
				if (xf <= xb) continue;
				for (int i = 1; i < nx - 1; i++) {
					double x = ox + i * h;
					if (x <= xb || x >= xf) continue;
					double t = (xf - x) / (xf - xb);
					double wx = smooth(t / .2) * smooth((1 - t) / .08)
							* (x >= te ? 1 : Math.pow(clamp(1 - (te - x) / Math.max(1e-6, te - xb)), 1.3));
					double hgt = (.06 + .3 * t) * thick, base = strength * ws * wx * (.45 + .55 * t);
					if (base <= 0 || hgt <= 0) continue;
					for (int j = 1; j < ny - 1; j++) {
						double y = oy + j * h;
						// Integrate the smooth vertical profile over a grid cell. A thin leading-edge cloud then survives
						// even if its height is below h, without inflating its integrated density or making a solid floor.
						double lo = clamp((y - .5 * h - bottom) / hgt), hi = clamp((y + .5 * h - bottom) / hgt);
						double d = base * hgt / h * verticalIntegral(lo, hi);
						float value = (float) clamp(d);
						density[(k * ny + j) * nx + i] = value;
						mass += value;
					}
				}
			}
		}
		return new VaporCloudField(nx, ny, nz, ox, oy, oz, h, root, (float) strength, density, mass * h * h * h);
	}

	private static int dimension(double extent, double h) {
		// extent / (extent / 76) can round to 76.00000000000001. A raw ceil then adds an entire cell and makes an
		// unchanged aircraft fail sameGrid on its next result. Use the same sub-cell tolerance as sameGrid; the +3
		// still leaves a complete zero border beyond the envelope, including when the ratio is just above an integer.
		return Math.max(3, (int) Math.ceil(Math.max(0, extent / h - GRID_EPSILON)) + 3);
	}

	/**
	 * Continuous visual span profile: interpolate strip centres instead of switching abruptly at adjacent strip edges.
	 * The legacy emission and physical model keep their original section function. At duplicate stations the envelope
	 * contains the contributing strips, while the gap across the fuselage is bridged by the same interpolation.
	 */
	private static boolean section(VaporWing w, Integer[] order, double z, double[] out) {
		int below = -1, above = -1;
		for (int index : order) {
			if (w.z[index] <= z) below = index;
			else { above = index; break; }
		}
		if (below < 0) {
			int first = order[0];
			if (z < w.z[first] - w.halfWidth[first]) return false;
			station(w, order, w.z[first], out);
			return true;
		}
		if (above < 0) {
			int last = order[order.length - 1];
			if (z > w.z[last] + w.halfWidth[last]) return false;
			station(w, order, w.z[last], out);
			return true;
		}
		double left = w.z[below], right = w.z[above];
		station(w, order, left, out);
		double le = out[0], te = out[1], y = out[2];
		station(w, order, right, out);
		double a = smooth((z - left) / (right - left));
		out[0] = mix(le, out[0], a); out[1] = mix(te, out[1], a); out[2] = mix(y, out[2], a);
		return true;
	}

	private static void station(VaporWing w, Integer[] order, double z, double[] out) {
		double le = -Double.MAX_VALUE, te = Double.MAX_VALUE, y = -Double.MAX_VALUE;
		for (int index : order) {
			if (w.z[index] != z) continue;
			le = Math.max(le, w.xLe[index]); te = Math.min(te, w.xTe[index]); y = Math.max(y, w.y[index]);
		}
		out[0] = le; out[1] = te; out[2] = y;
	}

	/** Copies only usable strips, so later mutations of the input snapshot cannot alter a published visual field. */
	private static VaporWing validWing(VaporWing in) {
		if (in == null) return new VaporWing(0);
		int n = 0;
		for (int i = 0; i < in.count; i++) if (validStrip(in, i)) n++;
		VaporWing out = new VaporWing(n);
		for (int i = 0, k = 0; i < in.count; i++) if (validStrip(in, i))
			out.set(k++, in.z[i], in.halfWidth[i], in.xLe[i], in.xTe[i], in.y[i], in.side[i]);
		return out;
	}

	private static boolean validStrip(VaporWing w, int i) {
		return Double.isFinite(w.z[i]) && Double.isFinite(w.halfWidth[i]) && w.halfWidth[i] > 0
				&& Double.isFinite(w.xLe[i]) && Double.isFinite(w.xTe[i]) && w.xLe[i] > w.xTe[i]
				&& Double.isFinite(w.y[i]);
	}

	private static double verticalIntegral(double lo, double hi) {
		if (hi <= lo) return 0;
		// Split at the two smoothstep joins. Four-point Gauss integration is exact for each degree-four piece.
		double sum = 0;
		if (lo < .12) sum += integrateVertical(lo, Math.min(hi, .12));
		if (hi > .12 && lo < .72) sum += integrateVertical(Math.max(lo, .12), Math.min(hi, .72));
		if (hi > .72) sum += integrateVertical(Math.max(lo, .72), hi);
		return sum;
	}

	private static double integrateVertical(double lo, double hi) {
		if (hi <= lo) return 0;
		double mid = (lo + hi) * .5, half = (hi - lo) * .5;
		return half * (.3478548451374538 * (vertical(mid - half * .8611363115940526) + vertical(mid + half * .8611363115940526))
				+ .6521451548625461 * (vertical(mid - half * .3399810435848563) + vertical(mid + half * .3399810435848563)));
	}

	private static double vertical(double y) { return smooth(y / .12) * smooth((1 - y) / .28) * (1 - .45 * y); }
	private static double smooth(double t) { t = clamp(t); return t * t * (3 - 2 * t); }
	private static double clamp(double t) { return Math.max(0, Math.min(1, t)); }
	private static double mix(double a, double b, double t) { return a + (b - a) * t; }
}
