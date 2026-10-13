package com.yourname.radaraddon.deadlystrike.learn;

/** Schema 1 range. Unknown stays unknown and is never stored as zero. */
public final class DsLearnRange {

	public static final int SCHEMA = 1;
	public static final double UNKNOWN = Double.NaN;

	private DsLearnRange() {}

	public static boolean known(double range) {
		return Double.isFinite(range) && range >= 0.0;
	}

	public static double encode(double raw) {
		return known(raw) ? raw : UNKNOWN;
	}
}
