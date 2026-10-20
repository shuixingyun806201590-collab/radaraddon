package com.yourname.radaraddon.ai;

import java.util.HashMap;

/** 每 tick 仍最多处理 32 艘，下一 tick 从上次停下的位置继续。 */
public final class ShipBrainCursor {
	private static final HashMap<String, Integer> CURSOR = new HashMap<>();

	private ShipBrainCursor() {
	}

	public static int start(int count, int cursor) {
		if (count <= 0) return 0;
		int at = cursor % count;
		return at < 0 ? at + count : at;
	}

	public static int advance(int count, int start, int processed) {
		if (count <= 0) return 0;
		if (processed <= 0) return start(count, start);
		return (start(count, start) + processed) % count;
	}

	public static int cursor(String world) {
		if (world == null) return 0;
		Integer at = CURSOR.get(world);
		return at == null ? 0 : at;
	}

	public static void remember(String world, int cursor) {
		if (world != null) CURSOR.put(world, cursor);
	}

	public static void clearWorld(String world) {
		if (world != null) CURSOR.remove(world);
	}

	public static void clearAll() {
		CURSOR.clear();
	}
}
