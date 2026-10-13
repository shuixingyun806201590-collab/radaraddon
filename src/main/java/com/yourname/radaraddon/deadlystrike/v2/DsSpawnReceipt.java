package com.yourname.radaraddon.deadlystrike.v2;

import java.util.concurrent.ConcurrentHashMap;

/** One-shot proof that a survival quote was charged. The exchange cannot mint this itself. */
public final class DsSpawnReceipt {
	private static final ConcurrentHashMap<String, Boolean> CHARGED = new ConcurrentHashMap<>();

	private DsSpawnReceipt() {
	}

	public static void mark(String player, String request) {
		if (player == null || request == null || player.isBlank() || request.isBlank()) {
			return;
		}
		CHARGED.put(player + "\0" + request, Boolean.TRUE);
	}

	public static boolean consume(String player, String request) {
		if (player == null || request == null) {
			return false;
		}
		return CHARGED.remove(player + "\0" + request) != null;
	}

	public static void clear() {
		CHARGED.clear();
	}
}
