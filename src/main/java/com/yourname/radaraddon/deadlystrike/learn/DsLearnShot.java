package com.yourname.radaraddon.deadlystrike.learn;

/** Lead time accepted by the fighter gun path. Longer predictions are not fired. */
public final class DsLearnShot {

	public static final double MAX_LEAD_SECONDS = 1.0;

	private DsLearnShot() {
	}

	public static boolean legal(double seconds) {
		return Double.isFinite(seconds) && seconds >= 0.0 && seconds <= MAX_LEAD_SECONDS;
	}
}
