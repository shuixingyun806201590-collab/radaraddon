package com.yourname.radaraddon.deadlystrike;

/** Listing local groups must not delete an older AGM file. */
public final class DsGroupPreserve {

	private DsGroupPreserve() {}

	public static boolean mayDeleteWhileListing(String fileName) {
		return false;
	}
}
