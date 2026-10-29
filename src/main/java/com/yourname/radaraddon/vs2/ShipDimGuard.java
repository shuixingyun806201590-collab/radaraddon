package com.yourname.radaraddon.vs2;

import java.util.HashMap;
import java.util.Map;

/**
 * DIM-1 (user 10-29 "我们的ch53ai直升机刷在了不该出现的工业区维度"): VS's ship world spans every dimension, so a ship id found through the
 * overworld may be a hull parked or flown in another one. Pure rules, no Minecraft types (VsPhysics reads the ids, callers log):
 * <ul>
 * <li>{@link #foreign}: elsewhere only when both VS dimension ids are known and differ. Unknown never counts (a failed reflection must not
 * exile every campaign hull).</li>
 * <li>{@link #note}: the [DIM-1] log line at most once a minute per ship and source.</li>
 * </ul>
 * Top-level class.
 */
public final class ShipDimGuard {
	private ShipDimGuard() {}

	/** One [DIM-1] line per ship and source this often (ms). */
	public static final long LOG_GAP_MS = 60_000L;
	private static final Map<String, Long> LAST = new HashMap<>();

	/** "minecraft:dimension:radaraddon:industry" (VS id) and "radaraddon:industry" (registry key) both become "radaraddon:industry". */
	public static String norm(String dim) {
		if (dim == null) return "";
		String d = dim.trim();
		if (d.startsWith("minecraft:dimension:")) d = d.substring("minecraft:dimension:".length());
		if (d.startsWith("ResourceKey[") && d.endsWith("]")) { // ResourceKey.toString(): "ResourceKey[minecraft:dimension / radaraddon:industry]"
			int slash = d.lastIndexOf(" / ");
			d = slash < 0 ? d : d.substring(slash + 3, d.length() - 1).trim();
		}
		return d;
	}

	/** The ship's dimension is known, the level's is known, and they differ. */
	public static boolean foreign(String shipDim, String levelDim) {
		String a = norm(shipDim), b = norm(levelDim);
		return !a.isEmpty() && !b.isEmpty() && !a.equals(b);
	}

	/** True when a [DIM-1] line for this ship and source may be written now. */
	public static synchronized boolean note(long shipId, String source, long nowMs) {
		String key = shipId + "|" + source;
		Long last = LAST.get(key);
		if (last != null && nowMs - last < LOG_GAP_MS) return false;
		if (LAST.size() > 256) LAST.clear();
		LAST.put(key, nowMs);
		return true;
	}
}
