package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsBlueprintService;
import com.yourname.radaraddon.deadlystrike.v2.DsBrainSpec;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** One draft per player and ship. Missing brains are not replaced with a default bomber. */
public final class DsWorkbenchHost {

	private static final Map<String, DsBlueprintService> SESSIONS = new HashMap<>();

	private DsWorkbenchHost() {
	}

	public static DsBlueprintService open(UUID player, long shipId, DsBrainSpec spec) {
		if (player == null || shipId <= 0L) {
			return null;
		}
		String key = player + "|" + shipId;
		DsBlueprintService existing = SESSIONS.get(key);
		if (existing != null) {
			return existing;
		}
		if (spec == null) return null;
        DsBlueprintService created = new DsBlueprintService(spec);
		SESSIONS.put(key, created);
		return created;
	}

    public static void drop(UUID player, long shipId) { SESSIONS.remove(player + "|" + shipId); }

	public static void drop(long shipId) {
		String tail = "|" + shipId;
		Iterator<String> it = SESSIONS.keySet().iterator();
		while (it.hasNext()) {
			if (it.next().endsWith(tail)) {
				it.remove();
			}
		}
	}

	public static void clear() {
		SESSIONS.clear();
	}
}
