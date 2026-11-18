package com.yourname.radaraddon.vs2;

import java.util.HashMap;
import java.util.Map;

/**
 * VSPEED-1: what {@link OverspeedGuard} keeps of one fast crewed ship (server thread; read by /radar_overspeed). `held`: the lane
 * chunks (packed) carrying our ticket and the game tick it was last added or refreshed. Top-level class.
 */
public final class OverspeedShipState {
	public final long id;
	final Map<Long, Long> held = new HashMap<>();
	int slowTicks, inflight, laneSize, newThisSecond, newPerSecond, wallsPerSecond, notices;
	long lastRefresh = Long.MIN_VALUE / 2, lastSecond = Long.MIN_VALUE / 2, lastCrew = Long.MIN_VALUE / 2;
	double speed, allowed = Double.POSITIVE_INFINITY, room = Double.POSITIVE_INFINITY, limitedShare, maxNetDecel;

	OverspeedShipState(long id) {
		this.id = id;
	}
}
