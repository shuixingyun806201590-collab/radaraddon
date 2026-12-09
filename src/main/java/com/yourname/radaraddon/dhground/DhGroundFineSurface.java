package com.yourname.radaraddon.dhground;

/**
 * Shared, pure adaptive-ground geometry. The server's colours and the client's mesh use the same templates, sampled
 * vertices, sub-cell fan rule and diagonal fallback. No density sampling; shapes for one immutable tile are cached per
 * thread, and the finite template set is allocated once.
 */
public final class DhGroundFineSurface {
	private static final int[][] SPLIT = new int[16][], EDGE = new int[16][];
	private static final int[] FAN = DhGroundSplit.triangles(false, 0, true, 0);
	static {
		for (int bits = 0; bits < 16; bits++) {
			SPLIT[bits] = DhGroundSplit.triangles(true, 0, false, bits);
			EDGE[bits] = DhGroundSplit.triangles(false, bits, false, 0);
		}
	}
	private static final ThreadLocal<DhGroundFineSurface> LAST = ThreadLocal.withInitial(DhGroundFineSurface::new);
	private DhGroundTile tile;
	private final int[] cells = new int[DhGroundTile.N * DhGroundTile.N];
	private DhGroundFineSurface() {}

	public static int[] template(boolean split, int mask, boolean fan, int subFans) {
		return split ? SPLIT[subFans] : mask == 0 && fan ? FAN : EDGE[mask];
	}

	/** Same packing as the client: split | edge mask << 1 | sub-fan bits << 5. */
	public static int cell(DhGroundTile t, int i, int j) {
		DhGroundFineSurface last = LAST.get();
		if (last.tile != t) {
			last.tile = t;
			DhGroundFine f = t.fine;
			for (int x = 0; x < DhGroundTile.N; x++) for (int z = 0; z < DhGroundTile.N; z++) {
				int packed = 0;
				if (f != null) {
					boolean split = f.split(x, z);
					int mask = DhGroundSplit.mask(split, f.split(x, z - 1), f.split(x + 1, z), f.split(x, z + 1), f.split(x - 1, z));
					int subs = 0;
					if (split) for (int k = 0; k < 4; k++) if (subFan(t, x, z, k)) subs |= 1 << k;
					packed = (split ? 1 : 0) | mask << 1 | subs << 5;
				}
				last.cells[x * DhGroundTile.N + z] = packed;
			}
		}
		return last.cells[i * DhGroundTile.N + j];
	}

	public static double sample(DhGroundTile t, int i, int j, int u, int v) {
		if (u % 4 == 0 && v % 4 == 0) return DhGroundMeshMath.corner(t, i + u / 4, j + v / 4);
		if (u == 2 && v == 2) return DhGroundMeshMath.mid(t, i, j);
		DhGroundFine f = t.fine;
		if (f == null) return Double.NaN;
		if (v % 4 == 0 && u == 2) return over(f.edgeX[DhGroundFine.edgeXAt(i, j + v / 4)]);
		if (u % 4 == 0 && v == 2) return over(f.edgeZ[DhGroundFine.edgeZAt(i + u / 4, j)]);
		if (u % 2 == 1 && v % 2 == 1) return over(f.sub[DhGroundFine.subAt(i, j, (u >> 1) + (v >> 1) * 2)]);
		return Double.NaN;
	}

	private static double over(short height) { return height == DhGroundTile.NONE ? Double.NaN : height + 1; }

	public static boolean subFan(DhGroundTile t, int i, int j, int k) {
		int du = k & 1, dv = k >> 1;
		double a = sample(t, i, j, du * 2, dv * 2), b = sample(t, i, j, du * 2 + 2, dv * 2);
		double d = sample(t, i, j, du * 2, dv * 2 + 2), e = sample(t, i, j, du * 2 + 2, dv * 2 + 2);
		double m = sample(t, i, j, du * 2 + 1, dv * 2 + 1);
		if (Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(d) || Double.isNaN(e) || Double.isNaN(m)) return false;
		double sea = DhGroundColours.waterFace(t.sea);
		if (m < sea && a < sea && b < sea && d < sea && e < sea) return false;
		return Math.abs(m - (a + b + d + e) / 4) > DhGroundMeshMath.FAN_EPS * (t.cell() / 2.0) / 8.0;
	}

	public static final int SAMPLE = 0, DIAGONAL = 1, SUB_DIAGONAL = 16;
	public static int kind(int u, int v, boolean split, int subs, boolean fan) {
		if (u == 2 && v == 2) return split || fan ? SAMPLE : DIAGONAL;
		if (u % 2 == 1 && v % 2 == 1) {
			int k = (u >> 1) + (v >> 1) * 2;
			return (subs >> k & 1) != 0 ? SAMPLE : SUB_DIAGONAL | k;
		}
		return SAMPLE;
	}

	public static double drawn(DhGroundTile t, int i, int j, int packed, int u, int v) {
		boolean split = (packed & 1) != 0;
		int kind = kind(u, v, split, packed >> 5 & 15, split || DhGroundMeshMath.fan(t, i, j));
		if (kind == SAMPLE) return sample(t, i, j, u, v);
		if (kind == DIAGONAL) return (sample(t, i, j, 0, 0) + sample(t, i, j, 4, 4)) / 2;
		int k = kind & 15, du = (k & 1) * 2, dv = (k >> 1) * 2;
		return (sample(t, i, j, du, dv) + sample(t, i, j, du + 2, dv + 2)) / 2;
	}

	/** Actual fine triangle surface in tile-cell coordinates, including its shared edge midpoints. */
	public static double surface(DhGroundTile t, double fx, double fz) {
		if (t.fine == null || fx < 0 || fz < 0 || fx > DhGroundTile.N || fz > DhGroundTile.N)
			return DhGroundMeshMath.surfaceAt(t, fx, fz);
		int i = Math.min(DhGroundTile.N - 1, (int) Math.floor(fx)), j = Math.min(DhGroundTile.N - 1, (int) Math.floor(fz));
		int packed = cell(t, i, j);
		if (packed == 0) return DhGroundMeshMath.surfaceAt(t, fx, fz);
		boolean split = (packed & 1) != 0;
		int[] tr = template(split, packed >> 1 & 15, split || DhGroundMeshMath.fan(t, i, j), packed >> 5 & 15);
		double fu = (fx - i) * 4, fv = (fz - j) * 4;
		for (int q = 0; q + 5 < tr.length; q += 6) {
			double u0 = tr[q], v0 = tr[q + 1], u1 = tr[q + 2], v1 = tr[q + 3], u2 = tr[q + 4], v2 = tr[q + 5];
			double den = (u1 - u0) * (v2 - v0) - (u2 - u0) * (v1 - v0);
			if (den == 0) continue;
			double w1 = ((fu - u0) * (v2 - v0) - (u2 - u0) * (fv - v0)) / den;
			double w2 = ((u1 - u0) * (fv - v0) - (fu - u0) * (v1 - v0)) / den;
			if (w1 < -1e-9 || w2 < -1e-9 || w1 + w2 > 1 + 1e-9) continue;
			double h0 = drawn(t, i, j, packed, tr[q], tr[q + 1]), h1 = drawn(t, i, j, packed, tr[q + 2], tr[q + 3]);
			double h2 = drawn(t, i, j, packed, tr[q + 4], tr[q + 5]);
			return h0 + w1 * (h1 - h0) + w2 * (h2 - h0);
		}
		return Double.NaN;
	}
}
