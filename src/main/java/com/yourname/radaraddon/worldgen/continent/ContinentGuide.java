package com.yourname.radaraddon.worldgen.continent;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * TERR-2 (card 3.1): the continent guide map of one world, immutable (world-gen threads read it without locks). Pure Java.
 * <ul><li>Fields on a {@link ContinentGuideBuilder#C}-block grid, read bilinearly between cell centres: the distance to the guide
 * coast ({@link #coast}, + inland; mountain ranges read further inland), the erosion target ({@link #erosion}), the humidity and
 * temperature biases ({@link #vegBias}, {@link #tempBias}) and the plateau lift in blocks ({@link #lift}).</li>
 * <li>River courses: a point every 4 blocks or less with width and water level, grouped in reaches; found by {@link #river} in
 * {@link #BUCKET}-block buckets (card 2: an exact distance to the course; a 16-block distance grid missed narrow rivers).</li></ul>
 * Saved in {@code data/radaraddon_continent.bin} ({@link #write}/{@link #read}, {@link #VERSION}); once written it never changes.
 */
public final class ContinentGuide {
	/** File format and algorithm version: bump when {@link ContinentGuideBuilder} changes. RULE (Fable review 11-24): a bump must
	 *  keep reading every older version (old worlds keep their own guide; an unreadable version leaves a seam in the zone). */
	public static final int VERSION = 2;
	/** Versions this build reads (v1: five fields, v2 adds the slide field; the data carries each algorithm's result). */
	static boolean readable(int v) { return v == 1 || v == 2; }
	static final int MAGIC = 0x52434731;   // "RCG1"
	/** River lookup bucket (blocks); the nearest point is searched in the 3 x 3 buckets around a column. */
	public static final int BUCKET = 96;
	/** Bank reach beyond the channel edge that the terrain reads (blocks; card 3.3 banks fall 1 in 2). */
	public static final double BANK_REACH = 48.0;
	/** Field values beyond the guide grid: deep sea, plains erosion, no bias, no lift. */
	static final float OUT_COAST = -5000f, OUT_EROSION = 0.4f;

	private static final java.util.concurrent.atomic.AtomicLong IDS = new java.util.concurrent.atomic.AtomicLong();
	/** Unique per instance (per-thread caches compare this instead of holding the guide). */
	public final long id = IDS.incrementAndGet();
	public final long seed;
	private final double[] xs, zs;
	public final double x0, z0;
	public final int nx, nz;
	public final float cell;
	private final float[] coast, ero, vb, tb, lift, slide;
	private final float[] rx, rz, rw, rl;
	private final int[] reachStart;
	// derived (not saved): river buckets and the "near a river" flag per guide cell
	private final int bx0, bz0, bnx, bnz;
	private final int[] bStart, bIdx;
	private final boolean[] near;

	ContinentGuide(long seed, double[] xs, double[] zs, double x0, double z0, int nx, int nz, float cell, float[] coast, float[] ero,
			float[] vb, float[] tb, float[] lift, float[] slide, float[] rx, float[] rz, float[] rw, float[] rl, int[] reachStart) {
		this.seed = seed; this.xs = xs.clone(); this.zs = zs.clone(); this.x0 = x0; this.z0 = z0; this.nx = nx; this.nz = nz; this.cell = cell;
		this.coast = coast; this.ero = ero; this.vb = vb; this.tb = tb; this.lift = lift; this.slide = slide;
		this.rx = rx; this.rz = rz; this.rw = rw; this.rl = rl; this.reachStart = reachStart.length == 0 ? new int[]{0} : reachStart;
		bx0 = (int) Math.floor(x0 / BUCKET); bz0 = (int) Math.floor(z0 / BUCKET);
		bnx = (int) Math.floor((x0 + nx * cell) / BUCKET) - bx0 + 1; bnz = (int) Math.floor((z0 + nz * cell) / BUCKET) - bz0 + 1;
		int nb = bnx * bnz;
		int[] count = new int[nb + 1];
		int[] key = new int[rx.length];
		for (int i = 0; i < rx.length; i++) {
			int b = bucket(rx[i], rz[i]);
			key[i] = b;
			if (b >= 0) count[b + 1]++;
		}
		for (int b = 0; b < nb; b++) count[b + 1] += count[b];
		bStart = count.clone();
		bIdx = new int[count[nb]];
		int[] fill = Arrays.copyOf(count, nb);
		for (int i = 0; i < rx.length; i++) if (key[i] >= 0) bIdx[fill[key[i]]++] = i;
		near = new boolean[nx * nz];
		double half = cell * Math.sqrt(0.5);
		for (int i = 0; i < rx.length; i++) {
			double r = rw[i] / 2 + BANK_REACH + half + 1;
			int ix0 = (int) Math.floor((rx[i] - r - x0) / cell), ix1 = (int) Math.floor((rx[i] + r - x0) / cell);
			int iz0 = (int) Math.floor((rz[i] - r - z0) / cell), iz1 = (int) Math.floor((rz[i] + r - z0) / cell);
			for (int z = Math.max(0, iz0); z <= Math.min(nz - 1, iz1); z++)
				for (int x = Math.max(0, ix0); x <= Math.min(nx - 1, ix1); x++) near[z * nx + x] = true;
		}
	}

	private int bucket(double x, double z) {
		int bx = (int) Math.floor(x / BUCKET) - bx0, bz = (int) Math.floor(z / BUCKET) - bz0;
		if (bx < 0 || bz < 0 || bx >= bnx || bz >= bnz) return -1;
		return bz * bnx + bx;
	}

	public double[] polygonX() { return xs.clone(); }
	public double[] polygonZ() { return zs.clone(); }

	/** True when the guide was built for this polygon. */
	public boolean matches(long seed, double[] xs, double[] zs) {
		return this.seed == seed && Arrays.equals(this.xs, xs) && Arrays.equals(this.zs, zs);
	}

	private double sample(float[] a, double x, double z, float outside) {
		double fx = (x - x0) / cell - 0.5, fz = (z - z0) / cell - 0.5;
		int i = (int) Math.floor(fx), k = (int) Math.floor(fz);
		if (i < 0 || k < 0 || i >= nx - 1 || k >= nz - 1) return outside;
		double tx = fx - i, tz = fz - k;
		int o = k * nx + i;
		double a0 = a[o] + (a[o + 1] - a[o]) * tx, a1 = a[o + nx] + (a[o + nx + 1] - a[o + nx]) * tx;
		return a0 + (a1 - a0) * tz;
	}

	/** Distance to the guide coast (blocks, + inland, - at sea; mountain ranges read further inland). */
	public double coast(double x, double z) { return sample(coast, x, z, OUT_COAST); }
	public double erosion(double x, double z) { return sample(ero, x, z, OUT_EROSION); }
	public double vegBias(double x, double z) { return sample(vb, x, z, 0f); }
	public double tempBias(double x, double z) { return sample(tb, x, z, 0f); }
	/** Plateau lift in blocks. */
	public double lift(double x, double z) { return sample(lift, x, z, 0f); }

	/** Card v2: how far up (blocks) the overworld top slide (vanilla y240..256) is moved here: only on the landmark range. */
	public double slide(double x, double z) { return sample(slide, x, z, 0f); }

	public boolean hasRivers() { return rx.length > 0; }

	/** Fast reject: false when no river channel or bank can reach (x, z). */
	public boolean nearRiver(double x, double z) {
		int i = (int) Math.floor((x - x0) / cell), k = (int) Math.floor((z - z0) / cell);
		if (i < 0 || k < 0 || i >= nx || k >= nz) return false;
		return near[k * nx + i];
	}

	/**
	 * Nearest river point to (x, z): {@code out = {distance, width, water level}}; false when none is near ({@link #nearRiver}
	 * false or no point in the 3 x 3 buckets).
	 */
	public boolean river(double x, double z, double[] out) {
		if (!nearRiver(x, z)) return false;
		int bx = (int) Math.floor(x / BUCKET) - bx0, bz = (int) Math.floor(z / BUCKET) - bz0;
		double best = Double.MAX_VALUE;
		int bi = -1;
		for (int dz = -1; dz <= 1; dz++) {
			int zz = bz + dz;
			if (zz < 0 || zz >= bnz) continue;
			for (int dx = -1; dx <= 1; dx++) {
				int xx = bx + dx;
				if (xx < 0 || xx >= bnx) continue;
				int b = zz * bnx + xx;
				for (int q = bStart[b], e = bStart[b + 1]; q < e; q++) {
					int i = bIdx[q];
					double ddx = rx[i] - x, ddz = rz[i] - z, d = ddx * ddx + ddz * ddz;
					if (d < best || (d == best && i < bi)) { best = d; bi = i; }
				}
			}
		}
		if (bi < 0) return false;
		out[0] = Math.sqrt(best); out[1] = rw[bi]; out[2] = rl[bi];
		return true;
	}

	// ---- river course access (offline checks, tests)
	public int riverPoints() { return rx.length; }
	public int reaches() { return reachStart.length - 1; }
	public int reachStart(int r) { return reachStart[r]; }
	public int reachEnd(int r) { return reachStart[r + 1]; }
	public float pointX(int i) { return rx[i]; }
	public float pointZ(int i) { return rz[i]; }
	public float pointWidth(int i) { return rw[i]; }
	public float pointLevel(int i) { return rl[i]; }

	/** Approximate memory (bytes): fields, river points, buckets and flags. */
	public long bytes() {
		return 6L * 4 * coast.length + 16L * rx.length + 4L * (bStart.length + bIdx.length + reachStart.length) + near.length;
	}

	public void write(DataOutputStream o) throws IOException {
		o.writeInt(MAGIC);
		o.writeInt(VERSION);
		o.writeLong(seed);
		o.writeInt(xs.length);
		for (int i = 0; i < xs.length; i++) { o.writeDouble(xs[i]); o.writeDouble(zs[i]); }
		o.writeDouble(x0); o.writeDouble(z0); o.writeInt(nx); o.writeInt(nz); o.writeFloat(cell);
		for (float[] a : new float[][]{coast, ero, vb, tb, lift, slide}) for (float v : a) o.writeFloat(v);
		o.writeInt(rx.length);
		for (int i = 0; i < rx.length; i++) { o.writeFloat(rx[i]); o.writeFloat(rz[i]); o.writeFloat(rw[i]); o.writeFloat(rl[i]); }
		o.writeInt(reachStart.length);
		for (int v : reachStart) o.writeInt(v);
	}

	/** Reads a guide; null when the file is another version (the caller keeps that file and generates nothing new from it). */
	public static ContinentGuide read(DataInputStream in) throws IOException {
		if (in.readInt() != MAGIC) throw new IOException("not a continent guide file");
		int ver = in.readInt();
		if (!readable(ver)) return null;
		long seed = in.readLong();
		int nv = in.readInt();
		if (nv < 3 || nv > 4096) throw new IOException("bad polygon size " + nv);
		double[] xs = new double[nv], zs = new double[nv];
		for (int i = 0; i < nv; i++) { xs[i] = in.readDouble(); zs[i] = in.readDouble(); }
		double x0 = in.readDouble(), z0 = in.readDouble();
		int nx = in.readInt(), nz = in.readInt();
		float cell = in.readFloat();
		if (nx <= 1 || nz <= 1 || (long) nx * nz > 16_000_000L || cell <= 0) throw new IOException("bad grid " + nx + "x" + nz);
		float[][] f = new float[ver >= 2 ? 6 : 5][nx * nz];
		for (float[] a : f) for (int i = 0; i < a.length; i++) a[i] = in.readFloat();
		int np = in.readInt();
		if (np < 0 || np > 4_000_000) throw new IOException("bad river point count " + np);
		float[] rx = new float[np], rz = new float[np], rw = new float[np], rl = new float[np];
		for (int i = 0; i < np; i++) { rx[i] = in.readFloat(); rz[i] = in.readFloat(); rw[i] = in.readFloat(); rl[i] = in.readFloat(); }
		int nr = in.readInt();
		if (nr < 1 || nr > np + 1) throw new IOException("bad reach count " + nr);
		int[] rs = new int[nr];
		for (int i = 0; i < nr; i++) rs[i] = in.readInt();
		float[] slide = ver >= 2 ? f[5] : new float[nx * nz];   // v1 files: no slide field
		return new ContinentGuide(seed, xs, zs, x0, z0, nx, nz, cell, f[0], f[1], f[2], f[3], f[4], slide, rx, rz, rw, rl, rs);
	}

	@Override
	public String toString() {
		return String.format("continent guide v%d %dx%d every %.0f, %d river points in %d reaches, %.1f MB", VERSION, nx, nz, cell,
				rx.length, reaches(), bytes() / 1048576.0);
	}
}
