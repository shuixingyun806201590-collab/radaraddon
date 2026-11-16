package com.yourname.radaraddon.transition.rail;

import java.util.Arrays;

/**
 * CVBG-RAIL-1 §3.10 (review H7): the carriage entity's own state, encoded as one double[] and one long[] (the path) so
 * the entity's NBT keys stay few and the offline test can check the round trip field by field. Pure; top-level class.
 */
public final class RailCarriageState {

	public static final byte SETTLING = 0, ON_RAIL = 1;
	/** Layout version of {@link #encode}; a newer one is refused on read (logged by the entity). */
	public static final int VERSION = 1;

	public byte mode = SETTLING;
	/** Path position of the anchor (blocks) and speed (m/s). */
	public double u, v;
	/** Settling: game time it started; start / end pose. */
	public long settleStart;
	public double[] e0 = new double[3], q0 = {1, 0, 0, 0}, e1 = new double[3], q1 = {1, 0, 0, 0};
	/** Quarter turn chosen on install. */
	public int k;
	/** kg. */
	public double mass;
	/** The ship's rail block's local axis (0 = X, 2 = Z). */
	public int localAxis;
	public RailPath path;

	/** Length of {@link #encode}. */
	public static final int LENGTH = 1 + 1 + 2 + 1 + 3 + 4 + 3 + 4 + 1 + 1 + 1;

	public double[] encode() {
		double[] d = new double[LENGTH];
		int i = 0;
		d[i++] = VERSION;
		d[i++] = mode;
		d[i++] = u;
		d[i++] = v;
		d[i++] = settleStart;
		for (double x : e0) d[i++] = x;
		for (double x : q0) d[i++] = x;
		for (double x : e1) d[i++] = x;
		for (double x : q1) d[i++] = x;
		d[i++] = k;
		d[i++] = mass;
		d[i++] = localAxis;
		return d;
	}

	public long[] encodePath() {
		return path == null ? new long[0] : path.encode();
	}

	/** Null if {@code d} is not a layout this version reads. */
	public static RailCarriageState decode(double[] d, long[] pathData) {
		if (d == null || d.length != LENGTH || (int) d[0] != VERSION) {
			return null;
		}
		RailCarriageState s = new RailCarriageState();
		int i = 1;
		s.mode = (byte) d[i++];
		s.u = d[i++];
		s.v = d[i++];
		s.settleStart = (long) d[i++];
		for (int j = 0; j < 3; j++) s.e0[j] = d[i++];
		for (int j = 0; j < 4; j++) s.q0[j] = d[i++];
		for (int j = 0; j < 3; j++) s.e1[j] = d[i++];
		for (int j = 0; j < 4; j++) s.q1[j] = d[i++];
		s.k = (int) d[i++];
		s.mass = d[i++];
		s.localAxis = (int) d[i++];
		s.path = pathData == null || pathData.length < 5 ? null : RailPath.decode(pathData);
		if (s.path != null && Double.isFinite(s.u)) {
			s.path = s.path.cutAt(s.u);          // an old path across a single-cell peak (RAIL-2 §3.2, card review M3)
		}
		return s;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof RailCarriageState s && Arrays.equals(encode(), s.encode())
				&& Arrays.equals(encodePath(), s.encodePath());
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(encode()) * 31 + Arrays.hashCode(encodePath());
	}
}
