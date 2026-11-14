package com.yourname.radaraddon.client;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PC-6, client: who is hooked onto a static line cable here (from the cables' synced block entities): player -> the
 * cable's packed block position. For the worn pack (T5PackLayer leaves the stowed line off) and the door pose
 * (ParachutePose). Plain java.util state, filled through DistExecutor; cleared on logout. Top-level class.
 */
public final class StaticLineClient {
	private StaticLineClient() {}

	private static final Map<UUID, Long> HOOKED = new HashMap<>();

	/** A cable's synced hooks: exactly {@code ids} are on cable {@code cable} now. */
	public static void hooks(long cable, Collection<UUID> ids) {
		HOOKED.values().removeIf(v -> v == cable);
		for (UUID id : ids) {
			HOOKED.put(id, cable);
		}
	}

	/** A cable gone (broken, unloaded). */
	public static void forget(long cable) {
		HOOKED.values().removeIf(v -> v == cable);
	}

	public static boolean hooked(UUID id) {
		return HOOKED.containsKey(id);
	}

	public static void clear() {
		HOOKED.clear();
	}
}
