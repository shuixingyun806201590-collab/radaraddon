package com.yourname.radaraddon.deadlystrike.learn;

/** What the fighter is allowed to propose. A missing gun cannot become a gun. */
public final class DsLearnMask {

	private DsLearnMask() {
	}

	public static boolean gun(boolean aligned, boolean ammo, double range) {
		return aligned && ammo && DsLearnRange.known(range) && range <= 400.0;
	}
}
