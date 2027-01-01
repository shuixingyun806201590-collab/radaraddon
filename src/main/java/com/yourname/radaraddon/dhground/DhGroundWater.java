package com.yourname.radaraddon.dhground;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * Water at the same columns as the ground. Values are the highest water BLOCK y, including elevated continent rivers;
 * a rendered face is one block above it plus the existing small face offset. NO_WATER is explicitly dry, including a
 * true old-world column below a predicted river. Null arrays retain the ordinary generator's sea fallback.
 *
 * The four corners, middle and any existing adaptive edge samples form four to eight triangles. Wet/dry edges use their two
 * endpoints, so adjoining tiles agree. Geometry and colour/depth queries use those very triangles. No game types, noise
 * calls, chunk access, or per-vertex allocations.
 */
public final class DhGroundWater {
	private DhGroundWater() {}

	/** At most eight clipped quadrilaterals, each two triangles of three (x,y,z) vertices in tile-cell coordinates. */
	public static final int VERTEX_DOUBLES = 144;
	private static final ThreadLocal<double[]> NODES = ThreadLocal.withInitial(() -> new double[36]);
	private static final ThreadLocal<double[]> POLYGON = ThreadLocal.withInitial(() -> new double[12]);
	private static final ThreadLocal<double[]> QUERY = ThreadLocal.withInitial(() -> new double[VERTEX_DOUBLES]);

	public static boolean local(DhGroundTile t) {
		return t.cornerWater != null || t.heightWater != null || t.cornerFrom != null || t.heightFrom != null
				|| t.fine != null && t.fine.waterX != null;
	}

	public static double face(int waterTop) {
		return waterTop == DhGroundTile.NO_WATER ? Double.NaN : DhGroundColours.waterFace(waterTop + 1);
	}

	public static short seaTop(int ground, int sea) {
		return ground != DhGroundTile.NONE && DhGroundColours.water(ground, sea) ? (short) (sea - 1) : DhGroundTile.NO_WATER;
	}

	public static short cornerTop(DhGroundTile t, int i, int j) {
		int k = (i + 1) * DhGroundTile.CORNERS + j + 1;
		if (t.cornerWater != null) return t.cornerWater[k];
		if (t.cornerFrom != null && t.cornerFrom[k] < 2) return DhGroundTile.NO_WATER;
		double g = DhGroundMeshMath.corner(t, i, j);
		return Double.isNaN(g) ? DhGroundTile.NO_WATER : seaTop((int) g - 1, t.sea);
	}

	public static short middleTop(DhGroundTile t, int i, int j) {
		int k = DhGroundTile.at(i, j);
		if (t.heightWater != null) return t.heightWater[k];
		if (t.heightFrom != null && t.heightFrom[k] < 2) return DhGroundTile.NO_WATER;
		return seaTop(t.height(i, j), t.sea);
	}

	public static short[] corners(DhGroundTile t) {
		if (t.corners == null) return null;
		short[] out = new short[t.corners.length];
		for (int i = -1; i <= DhGroundTile.N + 1; i++) for (int j = -1; j <= DhGroundTile.N + 1; j++)
			out[(i + 1) * DhGroundTile.CORNERS + j + 1] = cornerTop(t, i, j);
		return out;
	}

	public static short[] middles(DhGroundTile t) {
		short[] out = new short[t.heights.length];
		for (int i = -1; i <= DhGroundTile.N; i++) for (int j = -1; j <= DhGroundTile.N; j++)
			out[DhGroundTile.at(i, j)] = middleTop(t, i, j);
		return out;
	}

	/**
	 * Coarse centre hits surrounded by dry banks otherwise form separate diamonds. Request the actual
	 * shared edge samples through the existing adaptive lattice, including the neighbour ring so both
	 * tiles agree. Do not change a supplied split, any measured column or the ordinary sea-only path.
	 */
	static DhGroundFine channelSplits(DhGroundTile t, short[] cw, short[] hw) {
		DhGroundFine old = t.fine;
		if (t.tier == 0 || t.heightFrom != null || t.cornerFrom != null) return old;
		int n = DhGroundTile.N, row = DhGroundTile.CORNERS;
		DhGroundFine out = old;
		for (int i = -1; i <= n; i++) for (int j = -1; j <= n; j++) {
			int m = DhGroundTile.at(i, j), level = hw[m];
			if (level == t.sea - 1 || t.heights[m] == DhGroundTile.NONE || level <= t.heights[m]
					|| old != null && old.split(i, j)) continue;
			int a = (i + 1) * row + j + 1;
			boolean sw = cw[a] == DhGroundTile.NO_WATER, nw = cw[a + 1] == DhGroundTile.NO_WATER;
			boolean ne = cw[a + row + 1] == DhGroundTile.NO_WATER, se = cw[a + row] == DhGroundTile.NO_WATER;
			if (!(sw && nw || nw && ne || ne && se || se && sw)) continue;
			if (out == old) out = old == null ? new DhGroundFine(new boolean[DhGroundFine.F * DhGroundFine.F],
					DhGroundFine.filled(n * (n + 1)), DhGroundFine.filled(n * (n + 1)), DhGroundFine.filled(4 * n * n))
					: new DhGroundFine(old.split.clone(), old.edgeX.clone(), old.edgeZ.clone(), old.sub.clone());
			out.split[m] = true;
			if (i >= 0 && j >= 0 && i < n && j < n) for (int k = 0; k < 4; k++)
				out.sub[DhGroundFine.subAt(i, j, k)] = (short) DhGroundFine.guessSub(t, i, j, k);
		}
		return out;
	}

	/** Water triangles for one cell, written as x,y,z triples; returns the number of vertices. */
	public static int vertices(DhGroundTile t, int i, int j, double[] out) {
		if (out.length < VERTEX_DOUBLES) throw new IllegalArgumentException("water vertex buffer");
		double[] v = NODES.get();
		node(v, 0, i, j, face(cornerTop(t, i, j)), DhGroundMeshMath.corner(t, i, j));
		node(v, 1, i, j + 1, face(cornerTop(t, i, j + 1)), DhGroundMeshMath.corner(t, i, j + 1));
		node(v, 2, i + 1, j + 1, face(cornerTop(t, i + 1, j + 1)), DhGroundMeshMath.corner(t, i + 1, j + 1));
		node(v, 3, i + 1, j, face(cornerTop(t, i + 1, j)), DhGroundMeshMath.corner(t, i + 1, j));
		node(v, 4, i + 0.5, j + 0.5, face(middleTop(t, i, j)), DhGroundMeshMath.mid(t, i, j));
		int edges = 0;
		DhGroundFine f = t.fine;
		if (f != null && f.waterX != null && i >= 0 && j >= 0 && i < DhGroundTile.N && j < DhGroundTile.N) {
			if (f.hasEdgeZ(i, j) && edge(v, 5, i, j + 0.5, f.waterZ, f.edgeZ, DhGroundFine.edgeZAt(i, j))) edges |= 1;
			if (f.hasEdgeX(i, j + 1) && edge(v, 6, i + 0.5, j + 1, f.waterX, f.edgeX, DhGroundFine.edgeXAt(i, j + 1))) edges |= 2;
			if (f.hasEdgeZ(i + 1, j) && edge(v, 7, i + 1, j + 0.5, f.waterZ, f.edgeZ, DhGroundFine.edgeZAt(i + 1, j))) edges |= 4;
			if (f.hasEdgeX(i, j) && edge(v, 8, i + 0.5, j, f.waterX, f.edgeX, DhGroundFine.edgeXAt(i, j))) edges |= 8;
		}
		// An observation may drop the prediction's fine lattice. Join adjacent wet middles only
		// on unsampled edges where the drawn ground already admits the interpolated water level.
		if (t.tier > 0 && t.heightWater != null && edges != 15 && !Double.isNaN(v[18])
				&& v[18] != DhGroundColours.waterFace(t.sea) && i >= 0 && j >= 0 && i < DhGroundTile.N && j < DhGroundTile.N) {
			for (int side = 0; side < 4; side++) {
				int a = side * 4, b = (side + 1 & 3) * 4;
				if ((edges & 1 << side) != 0 || !Double.isNaN(v[a + 2]) || !Double.isNaN(v[b + 2])) continue;
				int x = i + (side == 0 ? -1 : side == 2 ? 1 : 0);
				int z = j + (side == 1 ? 1 : side == 3 ? -1 : 0);
				int water = middleTop(t, x, z);
				if (water == DhGroundTile.NO_WATER || water == t.sea - 1 || water <= t.height(x, z)) continue;
				double y = (v[18] + face(water)) * 0.5, ground = (v[a + 3] + v[b + 3]) * 0.5;
				if (y <= ground) continue;
				node(v, side + 5, (v[a] + v[b]) * 0.5, (v[a + 1] + v[b + 1]) * 0.5, y, ground);
				edges |= 1 << side;
			}
		}
		// Full flat water stays two triangles, preserving the ordinary ocean geometry budget.
		boolean flat = !Double.isNaN(v[2]), any = false;
		for (int k = 0; k < 9; k++) {
			if (k >= 5 && (edges & 1 << (k - 5)) == 0) continue;
			any |= !Double.isNaN(v[k * 4 + 2]);
			flat &= v[k * 4 + 2] == v[2];
		}
		if (!any) return 0;
		if (flat) {
			copy(v, 0, out, 0); copy(v, 1, out, 1); copy(v, 2, out, 2);
			copy(v, 2, out, 3); copy(v, 3, out, 4); copy(v, 0, out, 5);
			return 6;
		}
		int count = 0;
		for (int k = 0; k < 4; k++) {
			if ((edges & 1 << k) == 0) count = triangle(v, k, (k + 1) & 3, 4, out, count);
			else {
				count = triangle(v, k, k + 5, 4, out, count);
				count = triangle(v, k + 5, (k + 1) & 3, 4, out, count);
			}
		}
		return count;
	}

	private static boolean edge(double[] v, int k, double x, double z, short[] water, short[] ground, int index) {
		if (ground[index] == DhGroundTile.NONE) return false;
		node(v, k, x, z, face(water[index]), ground[index] + 1);
		return true;
	}

	private static void copy(double[] nodes, int node, double[] out, int vertex) {
		out[vertex * 3] = nodes[node * 4]; out[vertex * 3 + 1] = nodes[node * 4 + 2]; out[vertex * 3 + 2] = nodes[node * 4 + 1];
	}

	private static void node(double[] v, int k, double x, double z, double y, double ground) {
		k *= 4;
		v[k] = x; v[k + 1] = z; v[k + 2] = y > ground ? y : Double.NaN; v[k + 3] = ground;
	}

	private static int triangle(double[] v, int a, int b, int c, double[] out, int count) {
		double[] p = POLYGON.get();
		int n = 0;
		for (int k = 0; k < 3; k++) {
			int here = (k == 0 ? a : k == 1 ? b : c) * 4;
			int next = (k == 0 ? b : k == 1 ? c : a) * 4;
			boolean wet = !Double.isNaN(v[here + 2]), nextWet = !Double.isNaN(v[next + 2]);
			if (wet) { p[n++] = v[here]; p[n++] = v[here + 2]; p[n++] = v[here + 1]; }
			if (wet == nextWet) continue;
			int w = wet ? here : next, d = wet ? next : here;
			double y = v[w + 2], gw = v[w + 3], gd = v[d + 3];
			// A dry true sample can be below the river. Stop halfway to it rather than flooding that known dry column.
			double f = gd > y && gd > gw ? Math.max(0, Math.min(1, (y - gw) / (gd - gw))) : 0.5;
			p[n++] = v[w] + (v[d] - v[w]) * f;
			p[n++] = y;
			p[n++] = v[w + 1] + (v[d + 1] - v[w + 1]) * f;
		}
		for (int k = 3; k + 3 < n; k += 3) {
			System.arraycopy(p, 0, out, count * 3, 3); count++;
			System.arraycopy(p, k, out, count * 3, 3); count++;
			System.arraycopy(p, k + 3, out, count * 3, 3); count++;
		}
		return count;
	}

	/** Face at this place, or NaN where no water triangle covers the actual ground surface. */
	public static double surface(DhGroundTile t, double fx, double fz) {
		double ground = DhGroundColours.height(t, fx, fz) + 1;
		if (!local(t)) return ground < DhGroundColours.waterFace(t.sea) ? DhGroundColours.waterFace(t.sea) : Double.NaN;
		int i = Math.max(-1, Math.min(DhGroundTile.N, (int) Math.floor(fx)));
		int j = Math.max(-1, Math.min(DhGroundTile.N, (int) Math.floor(fz)));
		// The last interior cell owns the tile's exact edge; its adaptive edge midpoint is not in the unsampled ring cell.
		if (fx == DhGroundTile.N) i--;
		if (fz == DhGroundTile.N) j--;
		double[] out = QUERY.get();
		int n = vertices(t, i, j, out);
		return covered(out, n, fx, fz, ground);
	}

	/** Same triangles as surface(), once per cell including its halo, reusing the colour pass's exact ground. */
	static void sampleGrid(DhGroundTile t, double[] heights, double[] water, int wide, int margin, int stride) {
		double[] out = QUERY.get();
		double step = 1.0 / stride;
		for (int i = -1; i <= DhGroundTile.N; i++) for (int j = -1; j <= DhGroundTile.N; j++) {
			int n = vertices(t, i, j, out);
			int x = margin + i * stride, z = margin + j * stride;
			int endX = Math.min(x + stride, wide), endZ = Math.min(z + stride, wide);
			for (int a = Math.max(x, 0); a < endX; a++) {
				int start = a * wide + Math.max(z, 0), end = a * wide + endZ;
				if (n == 0) {
					java.util.Arrays.fill(water, start, end, Double.NaN);
					continue;
				}
				double fx = (a - margin + 0.5) * step;
				for (int k = start; k < end; k++) {
					double fz = (k - a * wide - margin + 0.5) * step;
					water[k] = covered(out, n, fx, fz, heights[k] + 1);
				}
			}
		}
	}

	private static double covered(double[] out, int n, double fx, double fz, double ground) {
		for (int k = 0; k < n * 3; k += 9) {
			double ax = out[k], az = out[k + 2], bx = out[k + 3], bz = out[k + 5], cx = out[k + 6], cz = out[k + 8];
			double den = (bz - cz) * (ax - cx) + (cx - bx) * (az - cz);
			if (Math.abs(den) < 1e-12) continue;
			double a = ((bz - cz) * (fx - cx) + (cx - bx) * (fz - cz)) / den;
			double b = ((cz - az) * (fx - cx) + (ax - cx) * (fz - cz)) / den;
			double c = 1 - a - b;
			if (a < -1e-9 || b < -1e-9 || c < -1e-9) continue;
			double y = out[k + 1] * a + out[k + 4] * b + out[k + 7] * c;
			if (y > ground) return y;
		}
		return Double.NaN;
	}

	/** Depth measured with the existing convention (sea number minus top solid block). Zero for dry samples. */
	public static double depth(DhGroundTile t, double fx, double fz) {
		double y = surface(t, fx, fz);
		return Double.isNaN(y) ? 0 : Math.max(0, y - DhGroundColours.FACE_OVER - DhGroundColours.height(t, fx, fz));
	}

	/** Fixed, bounded layout shared by packet and predicted-tile disk cache. */
	public static void write(DataOutput out, DhGroundTile t) throws IOException {
		int flags = (t.cornerWater == null ? 0 : 1) | (t.heightWater == null ? 0 : 2)
				| (t.cornerFrom == null ? 0 : 4) | (t.heightFrom == null ? 0 : 8);
		out.writeByte(flags);
		if (t.cornerWater != null) for (short v : t.cornerWater) out.writeShort(v);
		if (t.heightWater != null) for (short v : t.heightWater) out.writeShort(v);
		if (t.cornerFrom != null) out.write(t.cornerFrom);
		if (t.heightFrom != null) out.write(t.heightFrom);
	}

	public static DhGroundTile read(DataInput in, DhGroundTile t) throws IOException {
		int flags = in.readUnsignedByte();
		if ((flags & ~15) != 0 || t.corners == null && (flags & 5) != 0) throw new IOException("rough ground water flags " + flags);
		short[] cw = (flags & 1) == 0 ? null : shorts(in, DhGroundTile.CORNERS * DhGroundTile.CORNERS);
		short[] hw = (flags & 2) == 0 ? null : shorts(in, DhGroundTile.LATTICE * DhGroundTile.LATTICE);
		byte[] cf = (flags & 4) == 0 ? null : sources(in, DhGroundTile.CORNERS * DhGroundTile.CORNERS);
		byte[] hf = (flags & 8) == 0 ? null : sources(in, DhGroundTile.LATTICE * DhGroundTile.LATTICE);
		return t.withSamples(t.heights, t.corners, hf, cf, cw, hw);
	}

	private static short[] shorts(DataInput in, int n) throws IOException {
		short[] values = new short[n];
		for (int k = 0; k < n; k++) values[k] = in.readShort();
		return values;
	}

	private static byte[] sources(DataInput in, int n) throws IOException {
		byte[] values = new byte[n];
		in.readFully(values);
		for (byte v : values) if (v < 0 || v > 2) throw new IOException("rough ground source " + v);
		return values;
	}
}
