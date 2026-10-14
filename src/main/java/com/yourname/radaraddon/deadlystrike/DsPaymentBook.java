package com.yourname.radaraddon.deadlystrike;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Payment records for one world. Pending and stuck rows are never trimmed. */
public final class DsPaymentBook {
	public static final int PER_PLAYER = 64;
	public static final int WORLD = 2048;
	public static final long SETTLE_KEEP = 7L * 24000L;
	private final LinkedHashMap<String, DsPaymentRecord> rows = new LinkedHashMap<>();

	public DsPaymentRecord find(String requestId) {
		return requestId == null ? null : rows.get(requestId);
	}

	public List<DsPaymentRecord> all() {
		return List.copyOf(rows.values());
	}

	public void put(DsPaymentRecord row) {
		if (row == null || row.requestId.isBlank()) return;
		rows.remove(row.requestId);
		rows.put(row.requestId, row);
		cap();
	}

	public void trim(long now) {
		List<String> drop = new ArrayList<>();
		for (DsPaymentRecord row : rows.values()) {
			if (kept(row)) continue;
			if (row.gameTime > 0 && now > row.gameTime && now - row.gameTime > SETTLE_KEEP) drop.add(row.requestId);
		}
		for (String id : drop) rows.remove(id);
		cap();
	}

	private void cap() {
		while (rows.size() > WORLD) {
			String oldest = oldestSettled(null);
			if (oldest == null) break;
			rows.remove(oldest);
		}
		List<String> players = new ArrayList<>();
		for (DsPaymentRecord row : rows.values()) {
			if (!players.contains(row.player)) players.add(row.player);
		}
		for (String player : players) {
			while (countSettled(player) > PER_PLAYER) {
				String oldest = oldestSettled(player);
				if (oldest == null) break;
				rows.remove(oldest);
			}
		}
	}

	private static boolean kept(DsPaymentRecord row) {
		return "BIND_PENDING".equals(row.phase) || "STUCK".equals(row.phase);
	}

	private int countSettled(String player) {
		int n = 0;
		for (DsPaymentRecord row : rows.values()) {
			if (player.equals(row.player) && !kept(row)) n++;
		}
		return n;
	}

	private String oldestSettled(String player) {
		for (DsPaymentRecord row : rows.values()) {
			if (kept(row)) continue;
			if (player == null || player.equals(row.player)) return row.requestId;
		}
		return null;
	}
}
