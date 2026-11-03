import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundTerrain;

/**
 * Synthetic voxel terrain of the GV-2 harness: a 1 m grid over [x0, x0+w) x [z0, z0+h) with height, class and water depth per column,
 * a change counter per chunk (bumped by every edit, like the game's block-change hook), and NaN / UNKNOWN outside a loaded rectangle.
 * Deterministic value noise with a fixed seed. Queries are counted so the harness can report terrain cost.
 */
final class SynthTerrain implements GroundTerrain {
	final int x0, z0, w, h;
	final float[] hgt;
	final byte[] cls, depth;
	/** Columns the simulated vehicle cannot move through although the terrain reports them open (hidden mud trap for the stuck test). */
	final boolean[] trap;
	/**
	 * GV-13 crushable obstacles standing on the column (a fence / garden wall the tracks break): the approach speed (m/s) they need
	 * (NaN = none) and their height over {@link #hgt}. The nav sees CRUSH at the ground height; the simulation sees the wall until
	 * {@link #crushAt} breaks it.
	 */
	final float[] crushNeed, wall;
	long crushed;
	final java.util.HashMap<Long, Integer> versions = new java.util.HashMap<>();
	int lx0 = Integer.MIN_VALUE, lz0 = Integer.MIN_VALUE, lx1 = Integer.MAX_VALUE, lz1 = Integer.MAX_VALUE;
	/** Unloaded rectangles inside the loaded area: {x0, z0, x1, z1} (half-open). */
	final java.util.List<int[]> unknownRects = new java.util.ArrayList<>();
	long queries;
	/** True distance (chamfer units of 1/3 cell) to the nearest hard column, for the clearance metric. */
	int[] hardDist;
	final double fordLimit;

	SynthTerrain(int x0, int z0, int w, int h, double fordLimit) {
		this.x0 = x0;
		this.z0 = z0;
		this.w = w;
		this.h = h;
		this.fordLimit = fordLimit;
		hgt = new float[w * h];
		cls = new byte[w * h];
		depth = new byte[w * h];
		trap = new boolean[w * h];
		java.util.Arrays.fill(hgt, 64f);
		java.util.Arrays.fill(cls, (byte) GroundCell.OPEN);
		crushNeed = new float[w * h];
		wall = new float[w * h];
		java.util.Arrays.fill(crushNeed, Float.NaN);
	}

	boolean inside(int x, int z) {
		return x >= x0 && z >= z0 && x < x0 + w && z < z0 + h;
	}

	int idx(int x, int z) {
		return (z - z0) * w + (x - x0);
	}

	boolean loaded(int x, int z) {
		if (!(x >= lx0 && x < lx1 && z >= lz0 && z < lz1)) return false;
		for (int[] r : unknownRects) if (x >= r[0] && x < r[2] && z >= r[1] && z < r[3]) return false;
		return true;
	}

	SynthTerrain unknownRect(int ax, int az, int bx, int bz) {
		unknownRects.add(new int[] { ax, az, bx, bz });
		return this;
	}

	@Override
	public double height(int x, int z) {
		queries++;
		if (!inside(x, z) || !loaded(x, z)) return Double.NaN;
		return hgt[idx(x, z)];
	}

	@Override
	public int cellClass(int x, int z) {
		if (!inside(x, z) || !loaded(x, z)) return GroundCell.UNKNOWN;
		int i = idx(x, z);
		return Float.isNaN(crushNeed[i]) ? cls[i] : GroundCell.CRUSH;
	}

	@Override
	public double waterDepth(int x, int z) {
		if (!inside(x, z) || !loaded(x, z)) return 0.0;
		int i = idx(x, z);
		return Float.isNaN(crushNeed[i]) ? depth[i] * 0.25 : crushNeed[i];
	}

	/** GV-13: a crushable obstacle {@code height} m tall needing {@code need} m/s over [ax, bx) x [az, bz). */
	SynthTerrain crushWall(int ax, int az, int bx, int bz, double height, double need) {
		for (int z = Math.max(az, z0); z < Math.min(bz, z0 + h); z++) for (int x = Math.max(ax, x0); x < Math.min(bx, x0 + w); x++) {
			crushNeed[idx(x, z)] = (float) need;
			wall[idx(x, z)] = (float) height;
			bump(x, z);
		}
		return this;
	}

	/** GV-13: the obstacle on the column the point is in, if one stands there: its needed speed, else NaN. */
	double crushNeedAt(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!inside(bx, bz)) return Double.NaN;
		return crushNeed[idx(bx, bz)];
	}

	/** GV-13: the tracks broke the obstacle on this column (the game's crush + block-change hook): gone, chunk version bumped. */
	boolean crushAt(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!inside(bx, bz)) return false;
		int i = idx(bx, bz);
		if (Float.isNaN(crushNeed[i])) return false;
		crushNeed[i] = Float.NaN;
		wall[i] = 0f;
		crushed++;
		bump(bx, bz);
		return true;
	}

	/** Height of what stands on the column for the simulation and the sight (ground + a standing crushable obstacle). */
	double standing(int i) {
		return hgt[i] + wall[i];
	}

	@Override
	public int version(int cx, int cz) {
		Integer v = versions.get(((long) cx << 32) ^ (cz & 0xffffffffL));
		return v == null ? 0 : v;
	}

	void bump(int x, int z) {
		long k = ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xffffffffL);
		versions.merge(k, 1, Integer::sum);
	}

	/** True column height for the simulation (NaN outside the grid); a standing crushable obstacle counts. */
	double trueHeight(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!inside(bx, bz)) return Double.NaN;
		return standing(idx(bx, bz));
	}

	int trueClass(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!inside(bx, bz) || !loaded(bx, bz)) return GroundCell.UNKNOWN;
		return cls[idx(bx, bz)];
	}

	double trueDepth(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!inside(bx, bz)) return 0.0;
		return depth[idx(bx, bz)] * 0.25;
	}

	boolean trueTrap(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!inside(bx, bz)) return false;
		return trap[idx(bx, bz)];
	}

	/** Hard for the simulation: hard class, water deeper than the ford limit, or outside the grid. */
	boolean hard(int x, int z) {
		if (!inside(x, z) || !loaded(x, z)) return true;
		int i = idx(x, z);
		if (GroundCell.hard(cls[i]) || !Float.isNaN(crushNeed[i])) return true;   // GV-2 harness sim: a standing obstacle is not crushed
		return cls[i] == GroundCell.WATER && depth[i] * 0.25 > fordLimit + 1e-6;
	}

	/** Windowed gradient (±2 cells over open columns) like the map's. */
	double gradient(double x, double z, boolean axisX) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		double num = 0, den = 0;
		for (int k = 1; k <= 2; k++) {
			int ax = axisX ? bx + k : bx, az = axisX ? bz : bz + k, cx = axisX ? bx - k : bx, cz2 = axisX ? bz : bz - k;
			boolean va = inside(ax, az) && !hard(ax, az), vb = inside(cx, cz2) && !hard(cx, cz2), v0 = inside(bx, bz) && !hard(bx, bz);
			if (va && vb) {
				num += hgt[idx(ax, az)] - hgt[idx(cx, cz2)];
				den += 2 * k;
			} else if (va && v0) {
				num += hgt[idx(ax, az)] - hgt[idx(bx, bz)];
				den += k;
			} else if (vb && v0) {
				num += hgt[idx(bx, bz)] - hgt[idx(cx, cz2)];
				den += k;
			}
		}
		return den == 0 ? 0 : num / den;
	}

	/** Distance (m) from a point to the nearest hard column face (chamfer, cap 10 m), via {@link #computeHardDist}. */
	double clearance(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!inside(bx, bz)) return 0;
		if (hardDist[idx(bx, bz)] > 6) return Math.max(0, hardDist[idx(bx, bz)] / 3.0 - 0.5);
		// within two cells of a hard column: the exact distance from the point to the nearest hard column's square
		double best = Double.POSITIVE_INFINITY;
		for (int dz = -2; dz <= 2; dz++) {
			for (int dx = -2; dx <= 2; dx++) {
				int cx = bx + dx, cz = bz + dz;
				if (!inside(cx, cz) || !hard(cx, cz)) continue;
				double ex = Math.max(0.0, Math.max(cx - x, x - (cx + 1))), ez = Math.max(0.0, Math.max(cz - z, z - (cz + 1)));
				double d = Math.sqrt(ex * ex + ez * ez);
				if (d < best) best = d;
			}
		}
		return best == Double.POSITIVE_INFINITY ? Math.max(0, hardDist[idx(bx, bz)] / 3.0 - 0.5) : best;
	}

	void computeHardDist() {
		if (hardDist == null) hardDist = new int[w * h];
		int cap = 30;
		for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) hardDist[z * w + x] = hard(x + x0, z + z0) ? 0 : cap;
		for (int z = 0; z < h; z++) {
			for (int x = 0; x < w; x++) {
				int i = z * w + x, d = hardDist[i];
				if (d == 0) continue;
				if (x > 0) d = Math.min(d, hardDist[i - 1] + 3);
				if (z > 0) {
					d = Math.min(d, hardDist[i - w] + 3);
					if (x > 0) d = Math.min(d, hardDist[i - w - 1] + 4);
					if (x + 1 < w) d = Math.min(d, hardDist[i - w + 1] + 4);
				}
				hardDist[i] = d;
			}
		}
		for (int z = h - 1; z >= 0; z--) {
			for (int x = w - 1; x >= 0; x--) {
				int i = z * w + x, d = hardDist[i];
				if (d == 0) continue;
				if (x + 1 < w) d = Math.min(d, hardDist[i + 1] + 3);
				if (z + 1 < h) {
					d = Math.min(d, hardDist[i + w] + 3);
					if (x + 1 < w) d = Math.min(d, hardDist[i + w + 1] + 4);
					if (x > 0) d = Math.min(d, hardDist[i + w - 1] + 4);
				}
				hardDist[i] = d;
			}
		}
		// grid edge counts as hard
		for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) {
			int e = Math.min(Math.min(x, z), Math.min(w - 1 - x, h - 1 - z));
			hardDist[z * w + x] = Math.min(hardDist[z * w + x], (e + 1) * 3);
		}
	}

	// ------------------------------------------------------------------ builders (all deterministic)

	/** Value noise in [-1, 1] at (x, z) with cell size s and seed. */
	static double noise(double x, double z, double s, long seed) {
		double fx = x / s, fz = z / s;
		int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
		double tx = fx - ix, tz = fz - iz;
		tx = tx * tx * (3 - 2 * tx);
		tz = tz * tz * (3 - 2 * tz);
		double a = lattice(ix, iz, seed), b = lattice(ix + 1, iz, seed), c = lattice(ix, iz + 1, seed), d = lattice(ix + 1, iz + 1, seed);
		return (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
	}

	static double lattice(int x, int z, long seed) {
		long k = x * 374761393L + z * 668265263L + seed * 982451653L;
		k = (k ^ (k >>> 13)) * 1274126177L;
		k ^= k >>> 16;
		return ((k & 0xffff) / 32767.5) - 1.0;
	}

	SynthTerrain hills(double amplitude, double wavelength, long seed) {
		for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) {
			double n = noise(x + x0, z + z0, wavelength, seed) * 0.7 + noise(x + x0, z + z0, wavelength * 0.37, seed + 7) * 0.3;
			hgt[z * w + x] = (float) Math.round(64 + amplitude * n);
		}
		return this;
	}

	/** Smooth (non-integer) hills: height rounded to quarter blocks so the slope reads as a slope, not as stairs. */
	SynthTerrain smoothHills(double amplitude, double wavelength, long seed) {
		for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) {
			double n = noise(x + x0, z + z0, wavelength, seed) * 0.7 + noise(x + x0, z + z0, wavelength * 0.37, seed + 7) * 0.3;
			hgt[z * w + x] = (float) (Math.round((64 + amplitude * n) * 4) / 4.0);
		}
		return this;
	}

	/** A ridge along z (constant x profile): Gaussian of height amp, half-width sigma, centred on x = cx. */
	SynthTerrain ridgeX(double cx, double amp, double sigma) {
		for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) {
			double d = (x + x0 + 0.5 - cx) / sigma;
			hgt[z * w + x] += (float) (amp * Math.exp(-0.5 * d * d));
		}
		return this;
	}

	/** GV-11 (user 11-02: MC ground rises in whole blocks, path mods stall on the 1 m steps): every column floored to a whole block. */
	SynthTerrain blocky() {
		for (int i = 0; i < hgt.length; i++) hgt[i] = (float) Math.floor(hgt[i]);
		return this;
	}

	/** Plane slope: height += gx * (x - xr) + gz * (z - zr). */
	SynthTerrain slope(double gx, double gz, double xr, double zr) {
		for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) hgt[z * w + x] += (float) (gx * (x + x0 + 0.5 - xr) + gz * (z + z0 + 0.5 - zr));
		return this;
	}

	SynthTerrain fill(int ax, int az, int bx, int bz, int c) {
		for (int z = Math.max(az, z0); z < Math.min(bz, z0 + h); z++) for (int x = Math.max(ax, x0); x < Math.min(bx, x0 + w); x++) {
			cls[idx(x, z)] = (byte) c;
			bump(x, z);
		}
		return this;
	}

	SynthTerrain raise(int ax, int az, int bx, int bz, double dh) {
		for (int z = Math.max(az, z0); z < Math.min(bz, z0 + h); z++) for (int x = Math.max(ax, x0); x < Math.min(bx, x0 + w); x++) {
			hgt[idx(x, z)] += (float) dh;
			bump(x, z);
		}
		return this;
	}

	SynthTerrain setHeight(int ax, int az, int bx, int bz, double y) {
		for (int z = Math.max(az, z0); z < Math.min(bz, z0 + h); z++) for (int x = Math.max(ax, x0); x < Math.min(bx, x0 + w); x++) {
			hgt[idx(x, z)] = (float) y;
			bump(x, z);
		}
		return this;
	}

	SynthTerrain water(int ax, int az, int bx, int bz, double d) {
		for (int z = Math.max(az, z0); z < Math.min(bz, z0 + h); z++) for (int x = Math.max(ax, x0); x < Math.min(bx, x0 + w); x++) {
			int i = idx(x, z);
			cls[i] = (byte) GroundCell.WATER;
			depth[i] = (byte) Math.min(63, Math.round(d * 4));
			hgt[i] -= (float) d;
			bump(x, z);
		}
		return this;
	}

	SynthTerrain disc(double cx, double cz, double r, int c) {
		for (int z = (int) Math.floor(cz - r); z <= cz + r; z++) for (int x = (int) Math.floor(cx - r); x <= cx + r; x++) {
			if (!inside(x, z)) continue;
			double dx = x + 0.5 - cx, dz = z + 0.5 - cz;
			if (dx * dx + dz * dz <= r * r) {
				cls[idx(x, z)] = (byte) c;
				bump(x, z);
			}
		}
		return this;
	}

	/** Crater: bowl of depth d and radius r (steep walls where the slope exceeds the climb limit). */
	SynthTerrain crater(double cx, double cz, double r, double d) {
		for (int z = (int) Math.floor(cz - r); z <= cz + r; z++) for (int x = (int) Math.floor(cx - r); x <= cx + r; x++) {
			if (!inside(x, z)) continue;
			double dx = x + 0.5 - cx, dz = z + 0.5 - cz, q = Math.sqrt(dx * dx + dz * dz) / r;
			if (q <= 1.0) {
				hgt[idx(x, z)] -= (float) Math.round(d * (1 - q * q));
				bump(x, z);
			}
		}
		return this;
	}

	/** Trees: trunk column plus a canopy ring, at pseudo-random positions with the given density (per 100 m²), keeping clear of the keep rectangle. */
	SynthTerrain forest(double density, long seed, int kx0, int kz0, int kx1, int kz1) {
		int n = (int) (w * h / 100.0 * density);
		for (int i = 0; i < n; i++) {
			double rx = (lattice(i, 1, seed) + 1) * 0.5, rz = (lattice(i, 2, seed) + 1) * 0.5;
			int tx = x0 + (int) (rx * w), tz = z0 + (int) (rz * h);
			if (tx >= kx0 && tx < kx1 && tz >= kz0 && tz < kz1) continue;
			disc(tx + 0.5, tz + 0.5, 1.6, GroundCell.TREE);
		}
		return this;
	}

	/** Loads only the rectangle; everything else is UNKNOWN. */
	SynthTerrain loadedRect(int ax, int az, int bx, int bz) {
		lx0 = ax;
		lz0 = az;
		lx1 = bx;
		lz1 = bz;
		return this;
	}
}
