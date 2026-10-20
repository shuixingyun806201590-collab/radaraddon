package com.yourname.radaraddon.deadlystrike.v2;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** A new hull stays inert until its deployment reaches READY. */
public final class DsStagingGate {
	private static final Set<Long> HELD = ConcurrentHashMap.newKeySet();

	private DsStagingGate() {
	}

	public static void hold(long shipId) {
		if (shipId > 0L) {
			HELD.add(shipId);
		}
	}

	public static void release(long shipId) {
		HELD.remove(shipId);
	}

	public static boolean blocks(long shipId) {
		return shipId > 0L && HELD.contains(shipId);
	}

	public static void clear() {
		HELD.clear();
	}
}
