package com.yourname.radaraddon.dhground;

/**
 * DH-B2-P0: how many a second of some running counts, over the last ten seconds, for status lines and the log. Fed once
 * a second with the totals as they are; no game types (tools/ai/test_dh_ground.py runs it as it is).
 */
public final class DhGroundRate {
	public static final int SECONDS = 10;
	private final long[][] ring;
	private final long[] at = new long[SECONDS + 1];
	private int head, filled;

	public DhGroundRate(int counts) {
		ring = new long[SECONDS + 1][counts];
	}

	/** The totals now (ns, as many as were said). */
	public void sample(long now, long... totals) {
		head = (head + 1) % ring.length;
		System.arraycopy(totals, 0, ring[head], 0, Math.min(totals.length, ring[head].length));
		at[head] = now;
		if (filled < ring.length) filled++;
	}

	/** Each count a second, over the time between the oldest sample kept and the newest; zeros before two samples. */
	public double[] perSecond() {
		double[] out = new double[ring[0].length];
		if (filled < 2) return out;
		int oldest = (head - (filled - 1) + ring.length) % ring.length;
		double seconds = (at[head] - at[oldest]) / 1e9;
		if (!(seconds > 0)) return out;
		for (int i = 0; i < out.length; i++) out[i] = (ring[head][i] - ring[oldest][i]) / seconds;
		return out;
	}

	public void forget() {
		filled = 0;
	}
}
