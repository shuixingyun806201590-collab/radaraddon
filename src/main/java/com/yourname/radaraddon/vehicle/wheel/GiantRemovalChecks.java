package com.yourname.radaraddon.vehicle.wheel;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/** Same-tick removal fan-out. A slot collision only costs an extra vanilla check. */
final class GiantRemovalChecks {
	private static final ThreadLocal<GiantRemovalChecks> LOCAL = ThreadLocal.withInitial(GiantRemovalChecks::new);
	private static final int SLOT_BITS = 7, SLOTS = 1 << SLOT_BITS;

	private WeakReference<Object> owner = new WeakReference<>(null);
	private long tick;
	private final long[] roots = new long[SLOTS], masks = new long[SLOTS];
	private final Object[] blocks = new Object[SLOTS], facings = new Object[SLOTS];

	static GiantRemovalChecks current(Object level, long tick) {
		GiantRemovalChecks checks = LOCAL.get();
		boolean changed = checks.owner.get() != level;
		if (changed || checks.tick != tick) {
			if (changed) checks.owner = new WeakReference<>(level);
			checks.tick = tick;
			Arrays.fill(checks.masks, 0L);
		}
		return checks;
	}

	static long siblings(int parts, int removed) {
		return ((1L << parts) - 1L) & ~(1L << removed);
	}

	private static int slot(long root) {
		// Shipyard roots share low (Y) bits.
		return (Long.hashCode(root) * 0x9e3779b9) >>> (Integer.SIZE - SLOT_BITS);
	}

	long covered(long root, Object block, Object facing) {
		int i = slot(root);
		return roots[i] == root && blocks[i] == block && facings[i] == facing ? masks[i] : 0;
	}

	void mark(long root, Object block, Object facing, long added) {
		int i = slot(root);
		masks[i] = covered(root, block, facing) | added;
		roots[i] = root;
		blocks[i] = block;
		facings[i] = facing;
	}
}
