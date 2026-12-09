package com.yourname.radaraddon.dhground;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * FM2-1b adaptive cells (11-25, card §3h; with meshAdaptive, tier 0 only): a tile's split flags and the samples its split cells
 * and their neighbours draw with (DhGroundSplit). Immutable.
 * <ul>
 * <li>split: cells -1 to N both ways ((N + 2)^2 flags, the ring the neighbours' own: DhGroundSplit.flags).</li>
 * <li>edgeX: the middle of the edge from corner (i, j) to (i + 1, j), i 0 to N - 1, j 0 to N: had where cell (i, j) or (i, j - 1)
 * is split (one of them is the cell north of the edge, the other south).</li>
 * <li>edgeZ: the middle of the edge from corner (i, j) to (i, j + 1), i 0 to N, j 0 to N - 1: had where cell (i, j) or (i - 1, j)
 * is split.</li>
 * <li>sub: cell (i, j)'s sub-cells' middles, k 0 SW, 1 SE, 2 NW, 3 NE: had where the cell is split.</li>
 * </ul>
 * Where not had: DhGroundTile.NONE. Sent (and kept on disk) as the flags, then the had samples only, in that order, each as its
 * difference from a guess (a signed byte, or -128 and the short). No game types (tested offline).
 */
public final class DhGroundFine {
	public static final int N = DhGroundTile.N, F = N + 2;
	public final boolean[] split;
	public final short[] edgeX, edgeZ, sub;
	/** Water's highest block at sampled edge middles; null: generator sea fallback, NO_WATER: known dry. */
	public final short[] waterX, waterZ;

	public DhGroundFine(boolean[] split, short[] edgeX, short[] edgeZ, short[] sub) {
		this(split, edgeX, edgeZ, sub, null, null);
	}

	public DhGroundFine(boolean[] split, short[] edgeX, short[] edgeZ, short[] sub, short[] waterX, short[] waterZ) {
		if (split.length != F * F || edgeX.length != N * (N + 1) || edgeZ.length != (N + 1) * N || sub.length != N * N * 4) throw new IllegalArgumentException("rough ground fine samples");
		if ((waterX == null) != (waterZ == null) || waterX != null && (waterX.length != N * (N + 1) || waterZ.length != (N + 1) * N)) throw new IllegalArgumentException("rough ground fine water");
		this.split = split;
		this.edgeX = edgeX;
		this.edgeZ = edgeZ;
		this.sub = sub;
		this.waterX = waterX;
		this.waterZ = waterZ;
	}

	/** Keeps the same ground arrays; completed fine samples are not mutated after publication. */
	public DhGroundFine withWater(short[] waterX, short[] waterZ) {
		return new DhGroundFine(split, edgeX, edgeZ, sub, waterX, waterZ);
	}

	/** Cell (i, j), -1 to N, split? */
	public boolean split(int i, int j) {
		return split[(i + 1) * F + j + 1];
	}

	public boolean hasEdgeX(int i, int j) {
		return split(i, j) || split(i, j - 1);
	}

	public boolean hasEdgeZ(int i, int j) {
		return split(i, j) || split(i - 1, j);
	}

	public static int edgeXAt(int i, int j) {
		return i * (N + 1) + j;
	}

	public static int edgeZAt(int i, int j) {
		return i * N + j;
	}

	public static int subAt(int i, int j, int k) {
		return (i * N + j) * 4 + k;
	}

	/** The cells split, of the tile's own (0 to N - 1 both ways). */
	public int splitCells() {
		int n = 0;
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (split(i, j)) n++;
		return n;
	}

	/** The guess a sample is sent as a difference from: the edge's two corners' mean; a sub-cell's corner and the cell's middle's. */
	static int guessEdgeX(DhGroundTile t, int i, int j) {
		return mean(t.corner(i, j), t.corner(i + 1, j));
	}

	static int guessEdgeZ(DhGroundTile t, int i, int j) {
		return mean(t.corner(i, j), t.corner(i, j + 1));
	}

	static int guessSub(DhGroundTile t, int i, int j, int k) {
		return mean(t.corner(i + (k & 1), j + (k >> 1)), t.heights[DhGroundTile.at(i, j)]);
	}

	private static int mean(int a, int b) {
		if (a == DhGroundTile.NONE || b == DhGroundTile.NONE) return a == DhGroundTile.NONE ? (b == DhGroundTile.NONE ? 0 : b) : a;
		return Math.floorDiv(a + b, 2);
	}

	private static void put(DataOutput out, int v, int guess) throws IOException {
		int d = v - guess;
		if (v != DhGroundTile.NONE && d > -128 && d < 128) out.writeByte(d);
		else {
			out.writeByte(-128);
			out.writeShort(v);
		}
	}

	private static short get(DataInput in, int guess) throws IOException {
		int d = in.readByte();
		return d == -128 ? in.readShort() : (short) (guess + d);
	}

	/** Tile t's fine samples: flags, ground samples, then optional water at the same sampled edges (at most 288 bytes). */
	public static void write(DataOutput out, DhGroundTile t) throws IOException {
		DhGroundFine f = t.fine;
		byte[] bits = new byte[(F * F + 7) / 8];
		for (int k = 0; k < F * F; k++) if (f.split[k]) bits[k >> 3] |= (byte) (1 << (k & 7));
		out.write(bits);
		for (int i = 0; i < N; i++) for (int j = 0; j <= N; j++) if (f.hasEdgeX(i, j)) put(out, f.edgeX[edgeXAt(i, j)], guessEdgeX(t, i, j));
		for (int i = 0; i <= N; i++) for (int j = 0; j < N; j++) if (f.hasEdgeZ(i, j)) put(out, f.edgeZ[edgeZAt(i, j)], guessEdgeZ(t, i, j));
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (f.split(i, j)) for (int k = 0; k < 4; k++) put(out, f.sub[subAt(i, j, k)], guessSub(t, i, j, k));
		out.writeBoolean(f.waterX != null);
		if (f.waterX != null) {
			for (int i = 0; i < N; i++) for (int j = 0; j <= N; j++) if (f.hasEdgeX(i, j)) out.writeShort(f.waterX[edgeXAt(i, j)]);
			for (int i = 0; i <= N; i++) for (int j = 0; j < N; j++) if (f.hasEdgeZ(i, j)) out.writeShort(f.waterZ[edgeZAt(i, j)]);
		}
	}

	/** What {@link #write} wrote, for tile t (its corners and heights already read). */
	public static DhGroundFine read(DataInput in, DhGroundTile t) throws IOException {
		byte[] bits = new byte[(F * F + 7) / 8];
		in.readFully(bits);
		boolean[] split = new boolean[F * F];
		for (int k = 0; k < F * F; k++) split[k] = (bits[k >> 3] >> (k & 7) & 1) != 0;
		short[] ex = filled(N * (N + 1)), ez = filled((N + 1) * N), sub = filled(N * N * 4);
		DhGroundFine f = new DhGroundFine(split, ex, ez, sub);
		for (int i = 0; i < N; i++) for (int j = 0; j <= N; j++) if (f.hasEdgeX(i, j)) ex[edgeXAt(i, j)] = get(in, guessEdgeX(t, i, j));
		for (int i = 0; i <= N; i++) for (int j = 0; j < N; j++) if (f.hasEdgeZ(i, j)) ez[edgeZAt(i, j)] = get(in, guessEdgeZ(t, i, j));
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (f.split(i, j)) for (int k = 0; k < 4; k++) sub[subAt(i, j, k)] = get(in, guessSub(t, i, j, k));
		int water = in.readUnsignedByte();
		if (water == 0) return f;
		if (water != 1) throw new IOException("rough ground fine water flag " + water);
		short[] wx = new short[N * (N + 1)], wz = new short[(N + 1) * N];
		java.util.Arrays.fill(wx, DhGroundTile.NO_WATER);
		java.util.Arrays.fill(wz, DhGroundTile.NO_WATER);
		for (int i = 0; i < N; i++) for (int j = 0; j <= N; j++) if (f.hasEdgeX(i, j)) wx[edgeXAt(i, j)] = in.readShort();
		for (int i = 0; i <= N; i++) for (int j = 0; j < N; j++) if (f.hasEdgeZ(i, j)) wz[edgeZAt(i, j)] = in.readShort();
		return f.withWater(wx, wz);
	}

	static short[] filled(int n) {
		short[] s = new short[n];
		java.util.Arrays.fill(s, DhGroundTile.NONE);
		return s;
	}

	/**
	 * Tile t's fine samples worked out: its flags (DhGroundSplit.flags or flagsByEdges on `h`, the column heights the corners were sampled
	 * with), the edge middles and sub-cell middles they need, from `h`. Places: edge (i, j)-(i+1, j)'s middle at
	 * (x0 + i c + c/2, z0 + j c); sub-cell k of cell (i, j) at (x0 + i c + c/4 + (k&1) c/2, z0 + j c + c/4 + (k>>1) c/2).
	 */
	public static DhGroundFine make(java.util.function.IntBinaryOperator h, DhGroundTile t, double threshold, boolean shore) {
		return make(h, t, threshold, shore, false);
	}

	/** `edges`: by DhGroundSplit's edge rule (the server's; threshold the edge middles' offset), else its full rule. */
	public static DhGroundFine make(java.util.function.IntBinaryOperator h, DhGroundTile t, double threshold, boolean shore, boolean edges) {
		return make(h, t, threshold, shore, edges, null);
	}

	/** With the edge rule's answers kept across tiles in `cache` (DhGroundSplit.flagsByEdges). */
	public static DhGroundFine make(java.util.function.IntBinaryOperator h, DhGroundTile t, double threshold, boolean shore, boolean edges, java.util.Map<Long, Boolean> cache) {
		int c = t.cell(), x0 = t.tx * t.size(), z0 = t.tz * t.size();
		boolean[] split = edges ? DhGroundSplit.flagsByEdges(h, t.tx, t.tz, N, c, threshold, t.sea, cache) : DhGroundSplit.flags(h, t.tx, t.tz, N, c, threshold, shore, t.sea);
		short[] ex = filled(N * (N + 1)), ez = filled((N + 1) * N), sub = filled(N * N * 4);
		DhGroundFine f = new DhGroundFine(split, ex, ez, sub);
		for (int i = 0; i < N; i++) for (int j = 0; j <= N; j++) if (f.hasEdgeX(i, j)) ex[edgeXAt(i, j)] = (short) h.applyAsInt(x0 + i * c + c / 2, z0 + j * c);
		for (int i = 0; i <= N; i++) for (int j = 0; j < N; j++) if (f.hasEdgeZ(i, j)) ez[edgeZAt(i, j)] = (short) h.applyAsInt(x0 + i * c, z0 + j * c + c / 2);
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (f.split(i, j)) for (int k = 0; k < 4; k++)
			sub[subAt(i, j, k)] = (short) h.applyAsInt(x0 + i * c + c / 4 + (k & 1) * c / 2, z0 + j * c + c / 4 + (k >> 1) * c / 2);
		return f;
	}
}

