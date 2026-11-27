package com.yourname.radaraddon.dhground.client;

import java.util.concurrent.ConcurrentHashMap;

/** Atlas assignments have a single render-thread writer. Mesh workers read them for each vertex. */
final class DhGroundAtlasSlots {
	private final ConcurrentHashMap<Long, Integer> slots = new ConcurrentHashMap<>();
	private final ThreadLocal<DhGroundUvLookup> last = ThreadLocal.withInitial(DhGroundUvLookup::new);
	private volatile long revision;

	int uvSlot(long key) {
		DhGroundUvLookup lookup = last.get();
		long version = revision;
		if (lookup.revision != version || lookup.key != key) {
			Integer slot = slots.get(key);
			lookup.slot = slot == null ? 0 : slot;
			lookup.key = key;
			lookup.revision = version;
		}
		return lookup.slot;
	}

	Integer get(long key) {
		return slots.get(key);
	}

	void put(long key, int slot) {
		slots.put(key, slot);
		revision++;
	}

	Integer remove(long key) {
		Integer previous = slots.remove(key);
		if (previous != null) revision++;
		return previous;
	}

	void clear() {
		slots.clear();
		revision++;
	}
}

final class DhGroundUvLookup {
	long revision = -1;
	long key;
	int slot;
}
