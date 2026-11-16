package com.yourname.radaraddon.airc.game;

import java.util.concurrent.ConcurrentHashMap;

/**
 * AIRC-3: what the server last said of each ship's water, kept until the client's own tick takes it (the network thread puts,
 * the client thread takes; the newest message of a ship replaces the one before).
 */
public final class AircInbox {
	private static final ConcurrentHashMap<Long, AircWaterPacket> LATEST = new ConcurrentHashMap<>();

	private AircInbox() {
	}

	static void put(AircWaterPacket p) {
		if (LATEST.size() > 4096) LATEST.clear();
		LATEST.put(p.shipId, p);
	}

	/** The newest message of a ship, left in place (a client whose cut of the hull is not ready yet reads it again later). */
	static AircWaterPacket peek(long shipId) {
		return LATEST.get(shipId);
	}

	static void take(long shipId, AircWaterPacket p) {
		LATEST.remove(shipId, p);
	}

	public static void clear() {
		LATEST.clear();
	}
}
