package com.yourname.radaraddon.campaign.road;

/**
 * CAMP-PERF B: the road job's column memo, (x, z) -> {floor, surface}, open addressing on primitive longs (it was a
 * HashMap of boxed keys and int[] values: hashing and boxing showed in spark under RoadHeights.fine). Grows, never forgets
 * (one job). Not thread-safe: one job's thread. Pure Java.
 */
public final class RoadColumnMemo {
	private static final long EMPTY = Long.MIN_VALUE;
	private long[] keys = new long[1 << 12];
	private long[] values = new long[1 << 12];
	private int size;

	public RoadColumnMemo() {
		java.util.Arrays.fill(keys, EMPTY);
	}

	private static int slot(long key, int mask) {
		long h = key * 0x9E3779B97F4A7C15L;
		return (int) (h ^ h >>> 32) & mask;
	}

	/** {floor, surface}, a fresh array; null when not known. */
	public int[] get(long key) {
		int mask = keys.length - 1;
		for (int i = slot(key, mask); ; i = i + 1 & mask) {
			long k = keys[i];
			if (k == EMPTY) return null;
			if (k == key) return new int[] {(int) (values[i] >> 32), (int) values[i]};
		}
	}

	public void put(long key, int floor, int surface) {
		if (key == EMPTY) key = EMPTY + 1; // (the one key that cannot be held: x = -2^31, z = 0; its neighbour's column stands in)
		if ((size + 1) * 2 > keys.length) grow();
		int mask = keys.length - 1;
		for (int i = slot(key, mask); ; i = i + 1 & mask) {
			if (keys[i] == EMPTY) {
				keys[i] = key;
				values[i] = (long) floor << 32 | (surface & 0xFFFFFFFFL);
				size++;
				return;
			}
			if (keys[i] == key) {
				values[i] = (long) floor << 32 | (surface & 0xFFFFFFFFL);
				return;
			}
		}
	}

	public int size() {
		return size;
	}

	private void grow() {
		long[] ok = keys, ov = values;
		keys = new long[ok.length * 2];
		values = new long[ok.length * 2];
		java.util.Arrays.fill(keys, EMPTY);
		int mask = keys.length - 1;
		for (int j = 0; j < ok.length; j++) {
			if (ok[j] == EMPTY) continue;
			int i = slot(ok[j], mask);
			while (keys[i] != EMPTY) i = i + 1 & mask;
			keys[i] = ok[j];
			values[i] = ov[j];
		}
	}
}
