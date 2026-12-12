package com.yourname.radaraddon.worldgen.continent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/** Sparse immutable lake buckets. Lookup allocates nothing and never scans the world's lake list. */
final class ContinentLakeIndex {
	private static final int CELL = 256;
	final long[] keys;
	final int[] start, indices;

	ContinentLakeIndex(ContinentLake[] lakes) {
		TreeMap<Long, ArrayList<Integer>> buckets = new TreeMap<>();
		for (int i = 0; i < lakes.length; i++) {
			ContinentLake l = lakes[i]; double r = l.reach();
			int x0 = cell(l.x - r), x1 = cell(l.x + r), z0 = cell(l.z - r), z1 = cell(l.z + r);
			for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++)
				buckets.computeIfAbsent(key(x, z), ignored -> new ArrayList<>()).add(i);
		}
		keys = new long[buckets.size()]; start = new int[keys.length + 1];
		int count = 0; for (ArrayList<Integer> list : buckets.values()) count += list.size();
		indices = new int[count]; int b = 0, j = 0;
		for (Map.Entry<Long, ArrayList<Integer>> e : buckets.entrySet()) {
			keys[b] = e.getKey(); start[b++] = j;
			for (int i : e.getValue()) indices[j++] = i;
		}
		start[b] = j;
	}

	private static int cell(double x) { return (int) Math.floor(x / CELL); }
	private static long key(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }
	int bucket(double x, double z) { return Arrays.binarySearch(keys, key(cell(x), cell(z))); }
	long bytes() { return 8L * keys.length + 4L * (start.length + indices.length); }
}
