package com.yourname.radaraddon.worldgen.zone;

/**
 * TERR-1 (card 3.2): the zone's signed distance to its border, tabulated once at server start (after the zone is read, before
 * any chunk is generated). Positive outside, negative inside, in blocks, clamped to +-{@link #CLAMP}. Immutable: world-gen
 * threads read it without locks.
 * <p>Layout: the zone's bounding box grown by {@link #FAR} is cut into {@link #BLOCK}-wide square blocks. A block whose every
 * point is farther than {@link #FAR} from the border keeps only a flag (all inside / all outside, value -CLAMP / +CLAMP); every
 * other block keeps a {@link #CELL}-block grid of distances (short) and is read by bilinear interpolation. Points beyond the
 * grown box are all outside.
 * <p>Card v3: CELL 8 (16 missed the true distance by up to 3.1 blocks where the polygon's medial axis crosses a cell near a
 * vertex; 8 by up to 2.1), grids only for blocks within FAR = 512 of the border, error limit &lt; 4 blocks (the field returns the
 * input exactly from d = 240, 16 blocks short of the band edge). Memory: see {@link #bytes()}.
 */
public final class ZoneDistanceTable {
	public static final int BLOCK = 256, CELL = 8, FAR = 512, CLAMP = 2048;
	static final int PER = BLOCK / CELL, SIDE = PER + 1;
	/** How far one density array can reach from its first point (vanilla: a cell or a column; 2 chunks of slack). */
	public static final double ARRAY_REACH = 32.0;
	/** TERR-0 zone_blend band when a data file gives none (kept for the registered sample function). */
	public static final double DEFAULT_BAND = 128.0;

	/** Cap on gridded blocks, about 64 MB of grids (review ②): a zone needing more is not tabulated. */
	public static final int MAX_GRID_BLOCKS = (int) ((64L << 20) / (SIDE * SIDE * 2L + 16));

	private static final short ALL_OUT = Short.MAX_VALUE, ALL_IN = Short.MIN_VALUE;

	private final int bx0, bz0, nbx, nbz;
	/** Per block: null = flagged (see {@link #flags}), else SIDE*SIDE distances, x-major within a row of z. */
	private final short[][] grids;
	private final short[] flags;
	private final double minX, minZ, maxX, maxZ;

	/** The signed distance the table is built from (CampaignSingleZone.signedDistance over the zone's vertices). */
	public interface Source {
		double signedDistance(double x, double z);
	}

	private ZoneDistanceTable(int bx0, int bz0, int nbx, int nbz, short[][] grids, short[] flags) {
		this.bx0 = bx0; this.bz0 = bz0; this.nbx = nbx; this.nbz = nbz; this.grids = grids; this.flags = flags;
		minX = (double) bx0 * BLOCK; minZ = (double) bz0 * BLOCK;
		maxX = minX + (double) nbx * BLOCK; maxZ = minZ + (double) nbz * BLOCK;
	}

	/** Builds the table for a polygon (its vertices give the bounding box; {@code sd} gives the distance). */
	public static ZoneDistanceTable build(double[] xs, double[] zs, Source sd) {
		return build(xs, zs, sd, 0);
	}

	static ZoneDistanceTable build(double[] xs, double[] zs, Source sd, int padding) {
		double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
		for (int i = 0; i < xs.length; i++) {
			x0 = Math.min(x0, xs[i]); x1 = Math.max(x1, xs[i]); z0 = Math.min(z0, zs[i]); z1 = Math.max(z1, zs[i]);
		}
		x0 -= padding; z0 -= padding; x1 += padding; z1 += padding;
		int bx0 = Math.floorDiv((int) Math.floor(x0) - FAR, BLOCK), bz0 = Math.floorDiv((int) Math.floor(z0) - FAR, BLOCK);
		int bx1 = Math.floorDiv((int) Math.ceil(x1) + FAR, BLOCK), bz1 = Math.floorDiv((int) Math.ceil(z1) + FAR, BLOCK);
		int nbx = bx1 - bx0 + 1, nbz = bz1 - bz0 + 1;
		double halfDiag0 = BLOCK * Math.sqrt(0.5);
		long need = 0;
		for (int i = 0; i < nbx; i++)
			for (int k = 0; k < nbz; k++) {
				double c = sd.signedDistance((double) (bx0 + i) * BLOCK + BLOCK / 2.0, (double) (bz0 + k) * BLOCK + BLOCK / 2.0);
				if (Math.abs(c) <= FAR + halfDiag0) need++;
			}
		if (need > MAX_GRID_BLOCKS)
			throw new IllegalStateException(need + " gridded blocks needed, cap " + MAX_GRID_BLOCKS + " (about 64 MB)");
		short[][] grids = new short[nbx * nbz][];
		short[] flags = new short[nbx * nbz];
		double halfDiag = BLOCK * Math.sqrt(0.5);
		for (int i = 0; i < nbx; i++) {
			for (int k = 0; k < nbz; k++) {
				double ox = (double) (bx0 + i) * BLOCK, oz = (double) (bz0 + k) * BLOCK;
				double c = sd.signedDistance(ox + BLOCK / 2.0, oz + BLOCK / 2.0);
				// the distance is 1-Lipschitz: |centre| > FAR + half diagonal means every point of the block is farther than FAR
				if (c > FAR + halfDiag) { flags[i * nbz + k] = ALL_OUT; continue; }
				if (c < -FAR - halfDiag) { flags[i * nbz + k] = ALL_IN; continue; }
				short[] g = new short[SIDE * SIDE];
				for (int gz = 0; gz < SIDE; gz++)
					for (int gx = 0; gx < SIDE; gx++) {
						double d = sd.signedDistance(ox + gx * CELL, oz + gz * CELL);
						g[gz * SIDE + gx] = (short) Math.round(Math.max(-CLAMP, Math.min(CLAMP, d)));
					}
				grids[i * nbz + k] = g;
			}
		}
		return new ZoneDistanceTable(bx0, bz0, nbx, nbz, grids, flags);
	}

	/** Signed distance at (x, z): outside positive, inside negative, clamped to +-CLAMP. */
	public double distance(double x, double z) {
		if (x < minX || z < minZ || x >= maxX || z >= maxZ) return CLAMP;
		double fx = x - minX, fz = z - minZ;
		int i = (int) (fx / BLOCK), k = (int) (fz / BLOCK);
		int b = i * nbz + k;
		short[] g = grids[b];
		if (g == null) return flags[b] == ALL_IN ? -CLAMP : CLAMP;
		double lx = (fx - (double) i * BLOCK) / CELL, lz = (fz - (double) k * BLOCK) / CELL;
		int cx = Math.min((int) lx, PER - 1), cz = Math.min((int) lz, PER - 1);
		double tx = lx - cx, tz = lz - cz;
		int o = cz * SIDE + cx;
		double a = g[o] + (g[o + 1] - g[o]) * tx;
		double c = g[o + SIDE] + (g[o + SIDE + 1] - g[o + SIDE]) * tx;
		return a + (c - a) * tz;
	}

	/** True when the point lies in a flagged block or beyond the grown box (no interpolation; distance is +-CLAMP). */
	public boolean flagged(double x, double z) {
		if (x < minX || z < minZ || x >= maxX || z >= maxZ) return true;
		return grids[(int) ((x - minX) / BLOCK) * nbz + (int) ((z - minZ) / BLOCK)] == null;
	}

	public int gridBlocks() {
		int n = 0;
		for (short[] g : grids) if (g != null) n++;
		return n;
	}

	/** Approximate memory of the table in bytes (grids + flags + block array). */
	public long bytes() {
		return (long) gridBlocks() * (SIDE * SIDE * 2L + 16) + grids.length * (2L + 8);
	}

	public int blocks() {
		return grids.length;
	}

	// ---- TERR-0 zone_blend helpers (depth = distance inside the border, positive inside) ----

	public double depth(double x, double z) {
		return -distance(x, z);
	}

	/** The TERR-0 band: the zone file no longer carries one, so the density function's own value is used. */
	public double band(double fallback) {
		return fallback;
	}

	/** TERR-0 blend weight in [0, 1]: 0 outside the border, 1 deeper inside than {@code band}, smoothstep between. */
	public double weight(double x, double z, double band) {
		double d = depth(x, z);
		if (d <= 0.0) return 0.0;
		if (d >= band) return 1.0;
		double s = d / band;
		return s * s * (3.0 - 2.0 * s);
	}

	public boolean farOutside(double x, double z, double margin) {
		return depth(x, z) < -margin;
	}

	public boolean deepInside(double x, double z, double band, double margin) {
		return depth(x, z) > band + margin;
	}

	@Override
	public String toString() {
		return String.format("zone distance table x %.0f..%.0f z %.0f..%.0f, %d blocks of %d, %d gridded every %d, %.1f MB",
				minX, maxX, minZ, maxZ, grids.length, BLOCK, gridBlocks(), CELL, bytes() / 1048576.0);
	}
}
