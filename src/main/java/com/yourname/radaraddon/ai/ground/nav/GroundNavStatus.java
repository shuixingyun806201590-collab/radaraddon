package com.yourname.radaraddon.ai.ground.nav;

/** Route / search status values (ints so the tick path never allocates or switches on enums). */
public final class GroundNavStatus {
	/** Still working (time-sliced). */
	public static final int SEARCHING = 0;
	/** Reached the (possibly snapped) goal. */
	public static final int FOUND = 1;
	/** Goal unreachable: the route ends at the reachable cell closest to it. */
	public static final int PARTIAL = 2;
	/** No passable cell around the start, or nothing reachable at all. */
	public static final int NO_PATH = 3;

	private GroundNavStatus() {
	}

	public static String name(int s) {
		switch (s) {
			case SEARCHING: return "SEARCHING";
			case FOUND: return "FOUND";
			case PARTIAL: return "PARTIAL";
			default: return "NO_PATH";
		}
	}
}
