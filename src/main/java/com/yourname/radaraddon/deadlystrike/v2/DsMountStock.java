package com.yourname.radaraddon.deadlystrike.v2;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Weapon cooldown and ammo for one ship and one mount. A new brain hash does not clear this.
 */
public final class DsMountStock {
	private static final ConcurrentHashMap<String, int[]> STOCK = new ConcurrentHashMap<>();

	private DsMountStock() {
	}

	public static void remember(long shipId, String mount, int cooldown, int ammo) {
		if (shipId == 0L || mount == null || mount.isBlank()) return;
		STOCK.put(key(shipId, mount), new int[] {Math.max(0, cooldown), ammo});
	}

	public static int[] read(long shipId, String mount) {
		int[] have = STOCK.get(key(shipId, mount));
		return have == null ? null : have.clone();
	}

	public static void release(long shipId) {
		String prefix = shipId + ":";
		STOCK.keySet().removeIf(key -> key.startsWith(prefix));
	}

	public static void clear() {
		STOCK.clear();
	}

	private static String key(long shipId, String mount) {
		return shipId + ":" + mount;
	}
}
