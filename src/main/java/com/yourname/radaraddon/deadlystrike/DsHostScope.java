package com.yourname.radaraddon.deadlystrike;

/** Which other console may receive a stamp. A missing yard is not permission to scan neighbors. */
public final class DsHostScope {

	private DsHostScope() {}

	public static boolean sameShip(long sourceShip, long hostShip) {
		return sourceShip > 0L && hostShip == sourceShip;
	}

	public static boolean include(boolean yardKnown, long sourceShip, long hostShip) {
		return yardKnown && sameShip(sourceShip, hostShip);
	}
}
