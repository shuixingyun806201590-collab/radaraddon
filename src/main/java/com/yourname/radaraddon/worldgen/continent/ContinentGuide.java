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
	/** Version of the guide algorithm, {@link ContinentShaping} and the pack contents together (Fable re-review 11-24). RULE:
	 *  once a world is created with a version, all three are frozen for it; a change bumps the version and keeps the old
	 *  version's whole algorithm (guide, shaping, pack), not only its file reader. An unreadable version leaves a seam. */
	public static final int DEEP_OCEAN = 9;
	public static final int VERSION = 9;
	// A negative polygon count is impossible in the original deep-ocean v9 format.
	private static final int TRUNK_HEADER = 0xD4524B01;
	private final ContinentTrunkNet trunks;
	public boolean v9() { return trunks != null; }
	public ContinentTrunkNet trunks() { return trunks == null ? ContinentTrunkNet.EMPTY : trunks; }
	public static final int WILDLANDS = 8;
	public static final int ARTISAN_TREES = 7;
	public static final int FORESTS = 6;
	/** The v4 binary layout is shared, but only worlds born on v5 or later use the new surface and ocean. */
	public static final int TERRACES = 5;
	public static final int LEGACY_VERSION = 2;
	/** Geometry version belongs to this saved world, not to the installed jar. */
	public final int version;
	/** V2 original courses, V3 inland lakes, V4 submerged outlets. V3 and V4 share the disk layout. */
	static boolean readable(int v) { return v == LEGACY_VERSION || v == 3 || v == 4 || v == TERRACES || v == FORESTS || v == ARTISAN_TREES || v == WILDLANDS || v == VERSION; }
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
	private final ContinentLake[] lakes;
	private final ContinentLakeIndex lakeIndex;
	private final int riverBucketReach;

	ContinentGuide(long seed, double[] xs, double[] zs, double x0, double z0, int nx, int nz, float cell, float[] coast, float[] ero,
			float[] vb, float[] tb, float[] lift, float[] slide, float[] rx, float[] rz, float[] rw, float[] rl, int[] reachStart) {
		this(LEGACY_VERSION, seed, xs, zs, x0, z0, nx, nz, cell, coast, ero, vb, tb, lift, slide, rx, rz, rw, rl, reachStart, new ContinentLake[0]);
	}

	ContinentGuide(int version, long seed, double[] xs, double[] zs, double x0, double z0, int nx, int nz, float cell, float[] coast, float[] ero,
			float[] vb, float[] tb, float[] lift, float[] slide, float[] rx, float[] rz, float[] rw, float[] rl, int[] reachStart, ContinentLake[] lakes) {
		this(version,seed,xs,zs,x0,z0,nx,nz,cell,coast,ero,vb,tb,lift,slide,rx,rz,rw,rl,reachStart,lakes,null,false);
	}

	ContinentGuide(int version, long seed, double[] xs, double[] zs, double x0, double z0, int nx, int nz, float cell, float[] coast, float[] ero,
			float[] vb, float[] tb, float[] lift, float[] slide, float[] rx, float[] rz, float[] rw, float[] rl, int[] reachStart, ContinentLake[] lakes,
			ContinentTrunkNet saved, boolean plan) {
		this(version,seed,xs,zs,x0,z0,nx,nz,cell,coast,ero,vb,tb,lift,slide,rx,rz,rw,rl,reachStart,lakes,saved,plan,null);
	}

	ContinentGuide(int version, long seed, double[] xs, double[] zs, double x0, double z0, int nx, int nz, float cell, float[] coast, float[] ero,
			float[] vb, float[] tb, float[] lift, float[] slide, float[] rx, float[] rz, float[] rw, float[] rl, int[] reachStart, ContinentLake[] lakes,
			ContinentTrunkNet saved, boolean plan, ContinentGuideBuilder.Ground survey) {
		if (!readable(version)) throw new IllegalArgumentException("unsupported continent guide version " + version);
		this.version = version; this.lakes = lakes.clone(); this.lakeIndex = new ContinentLakeIndex(this.lakes);
		double maxReach = 0;
		for (float width : rw) maxReach = Math.max(maxReach, width / 2 + ContinentShaping.waterBank(width));
		riverBucketReach = version < 3 ? 1 : Math.max(1, (int) Math.ceil(maxReach / BUCKET));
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
			double r = rw[i] / 2 + (version < 3 ? BANK_REACH : ContinentShaping.waterBank(rw[i])) + half + 1;
			int ix0 = (int) Math.floor((rx[i] - r - x0) / cell), ix1 = (int) Math.floor((rx[i] + r - x0) / cell);
			int iz0 = (int) Math.floor((rz[i] - r - z0) / cell), iz1 = (int) Math.floor((rz[i] + r - z0) / cell);
			for (int z = Math.max(0, iz0); z <= Math.min(nz - 1, iz1); z++)
				for (int x = Math.max(0, ix0); x <= Math.min(nx - 1, ix1); x++) near[z * nx + x] = true;
		}
		for (ContinentLake l : this.lakes) {
			double r = l.reach() + half + 1;
			int ix0 = (int) Math.floor((l.x - r - x0) / cell), ix1 = (int) Math.floor((l.x + r - x0) / cell);
			int iz0 = (int) Math.floor((l.z - r - z0) / cell), iz1 = (int) Math.floor((l.z + r - z0) / cell);
			for (int z = Math.max(0, iz0); z <= Math.min(nz - 1, iz1); z++)
				for (int x = Math.max(0, ix0); x <= Math.min(nx - 1, ix1); x++) near[z * nx + x] = true;
		}
		trunks = plan && version == VERSION ? TrunkPlanner.plan(this, survey) : saved;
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
		for (int dz = -riverBucketReach; dz <= riverBucketReach; dz++) {
			int zz = bz + dz;
			if (zz < 0 || zz >= bnz) continue;
			for (int dx = -riverBucketReach; dx <= riverBucketReach; dx++) {
				int xx = bx + dx;
				if (xx < 0 || xx >= bnx) continue;
				int b = zz * bnx + xx;
				for (int q = bStart[b], e = bStart[b + 1]; q < e; q++) {
					int i = bIdx[q];
					double ddx = rx[i] - x, ddz = rz[i] - z, d = ddx * ddx + ddz * ddz;
					if (version >= 3 && bi >= 0) {
						double limit = best + rw[i] / 2;
						if (limit < 0 || d > limit * limit) continue;
					}
					double score = version < 3 ? d : Math.sqrt(d) - rw[i] / 2;
					if (score < best || (score == best && i < bi)) { best = score; bi = i; }
				}
			}
		}
		if (bi < 0) return false;
		out[0] = version < 3 ? Math.sqrt(best) : Math.hypot(rx[bi] - x, rz[bi] - z); out[1] = rw[bi]; out[2] = rl[bi];
		return true;
	}

	public boolean hasWater() { return hasRivers() || lakes.length > 0; }
	public boolean nearWater(double x, double z) { return nearRiver(x, z); }
	public int lakes() { return lakes.length; }
	public ContinentLake lake(int index) { return lakes[index]; }

	/**
	 * Shared river/lake column: {signed shore distance (negative in water), bed Y, integer water level,
	 * bank reach, bank rim rise (negative for submerged estuary banks), kind (1 river, 2 lake)}. No world reads or temporary allocations.
	 * Lake interiors have one level; the river wins outside the lake to cut its outlet through the rim.
	 */
	public boolean water(double x, double z, double[] out) {
		if (out.length < 6) throw new IllegalArgumentException("water scratch requires six values");
		if (!nearWater(x, z)) return false;
		boolean found = river(x, z, out);
		if (found) {
			double distance = out[0], width = out[1], level = Math.floor(Math.max(63, out[2]));
			double edge = distance - width / 2, bank = version < 3 ? BANK_REACH : ContinentShaping.waterBank(width);
			found = edge < bank;
			out[0] = edge; out[1] = version < 3 ? ContinentShaping.bedY(level, width) : ContinentShaping.waterBed(level, width, distance);
			out[2] = level; out[3] = bank; out[4] = 0; out[5] = 1;
			if (found && version >= 4) {
				double sea = level == 63 ? ContinentShaping.smoothstep(24, 194, -coast(x, z)) : 0;
				// Break up the mechanically constant shoreline without moving a centreline or widening into a lake.
				double shelf = ContinentShaping.shelf(seed, x, z) * Math.min(4.5, width * .045);
				out[0] += shelf * ContinentShaping.smoothstep(-width * .22, 0, edge);
				out[4] = -16 * sea;
				if (sea > .02) out[2] = 62; // overworld seaLevel is the first AIR block
				out[1] = Math.min(Math.floor(out[2] - 1 + out[4]), ContinentShaping.waterBed(out[2], width, distance + out[0] - edge));
			}
		}
		int b = lakeIndex.bucket(x, z);
		if (b >= 0) for (int q = lakeIndex.start[b]; q < lakeIndex.start[b + 1]; q++) {
			ContinentLake l = lakes[lakeIndex.indices[q]];
			double edge = l.edge(x, z);
			if (edge >= l.shore) continue;
			if (edge < 0 || !found || (out[0] >= 0 && edge / l.shore < out[0] / out[3])) {
				double bed = l.bed(edge);
				if (edge < 0 && found && out[0] < 0 && out[2] == l.level) bed = Math.min(bed, out[1]);
				out[0] = edge; out[1] = bed; out[2] = l.level; out[3] = l.shore; out[4] = l.rim; out[5] = 2;
				found = true;
			}
		}
		return found;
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
		return 6L * 4 * coast.length + 16L * rx.length + 4L * (bStart.length + bIdx.length + reachStart.length) + near.length + 88L * lakes.length + lakeIndex.bytes();
	}

	public void write(DataOutputStream o) throws IOException {
		o.writeInt(MAGIC);
		o.writeInt(version);
		o.writeLong(seed);
		if (v9()) o.writeInt(TRUNK_HEADER);
		o.writeInt(xs.length);
		for (int i = 0; i < xs.length; i++) { o.writeDouble(xs[i]); o.writeDouble(zs[i]); }
		o.writeDouble(x0); o.writeDouble(z0); o.writeInt(nx); o.writeInt(nz); o.writeFloat(cell);
		for (float[] a : new float[][]{coast, ero, vb, tb, lift, slide}) for (float v : a) o.writeFloat(v);
		o.writeInt(rx.length);
		for (int i = 0; i < rx.length; i++) { o.writeFloat(rx[i]); o.writeFloat(rz[i]); o.writeFloat(rw[i]); o.writeFloat(rl[i]); }
		o.writeInt(reachStart.length);
		for (int v : reachStart) o.writeInt(v);
		if (version >= 3) { o.writeInt(lakes.length); for (ContinentLake l : lakes) l.write(o); }
		if (v9()) trunks.write(o);
	}

	/** Reads a guide; null when the file is another version (the caller keeps that file and generates nothing new from it). */
	public static ContinentGuide read(DataInputStream in) throws IOException {
		if (in.readInt() != MAGIC) throw new IOException("not a continent guide file");
		int ver = in.readInt();
		if (!readable(ver)) return null;
		long seed = in.readLong();
		int nv = in.readInt();
		boolean network = ver == VERSION && nv == TRUNK_HEADER;
		if (network) nv = in.readInt();
		if (nv < 3 || nv > 4096) throw new IOException("bad polygon size " + nv);
		double[] xs = new double[nv], zs = new double[nv];
		for (int i = 0; i < nv; i++) { xs[i] = in.readDouble(); zs[i] = in.readDouble(); }
		double x0 = in.readDouble(), z0 = in.readDouble();
		int nx = in.readInt(), nz = in.readInt();
		float cell = in.readFloat();
		if (nx <= 1 || nz <= 1 || (long) nx * nz > 16_000_000L || cell <= 0) throw new IOException("bad grid " + nx + "x" + nz);
		float[][] f = new float[6][nx * nz];
		for (float[] a : f) for (int i = 0; i < a.length; i++) a[i] = in.readFloat();
		int np = in.readInt();
		if (np < 0 || np > 4_000_000) throw new IOException("bad river point count " + np);
		float[] rx = new float[np], rz = new float[np], rw = new float[np], rl = new float[np];
		for (int i = 0; i < np; i++) { rx[i] = in.readFloat(); rz[i] = in.readFloat(); rw[i] = in.readFloat(); rl[i] = in.readFloat(); }
		int nr = in.readInt();
		if (nr < 1 || nr > np + 1) throw new IOException("bad reach count " + nr);
		int[] rs = new int[nr];
		for (int i = 0; i < nr; i++) rs[i] = in.readInt();
		ContinentLake[] lakes = new ContinentLake[0];
		if (ver >= 3) {
			int nl = in.readInt();
			if (nl < 0 || nl > 64) throw new IOException("bad lake count " + nl);
			lakes = new ContinentLake[nl];
			for (int i = 0; i < nl; i++) lakes[i] = ContinentLake.read(in);
			for (int i = 0; i < np; i++) if (!Float.isFinite(rx[i]) || !Float.isFinite(rz[i]) || !Float.isFinite(rw[i])
					|| !Float.isFinite(rl[i]) || rw[i] < 1 || rw[i] > 256 || rl[i] < 63 || rl[i] > 319)
				throw new IOException("invalid river point " + i);
			if (rs[0] != 0 || rs[nr - 1] != np) throw new IOException("invalid river reach endpoints");
			for (int i = 1; i < nr; i++) if (rs[i] < rs[i - 1]) throw new IOException("unordered river reaches");
		}
		return new ContinentGuide(ver, seed, xs, zs, x0, z0, nx, nz, cell, f[0], f[1], f[2], f[3], f[4], f[5], rx, rz, rw, rl, rs, lakes, network ? ContinentTrunkNet.read(in) : null, false);
	}

	@Override
	public String toString() {
		return String.format("continent guide v%d %dx%d every %.0f, %d river points in %d reaches, %.1f MB", version, nx, nz, cell,
				rx.length, reaches(), bytes() / 1048576.0);
	}
}
