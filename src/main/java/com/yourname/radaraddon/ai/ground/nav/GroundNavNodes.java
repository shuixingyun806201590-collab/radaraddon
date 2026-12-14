package com.yourname.radaraddon.ai.ground.nav;

/**
 * Node table of one search: dense append-only arrays (key, two int coordinates, cost, parent, closed flag) indexed by insertion order,
 * so a node's index never changes once handed to the heap (ship-nav lesson: a rehash that moved indices made parent chains loop), plus
 * an open-addressing hash table from key to index that is the only thing rebuilt on growth. {@link #clear()} keeps the arrays for the
 * next search.
 */
final class GroundNavNodes {
	long[] keys;
	int[] a, b, parent;
	double[] g;
	boolean[] closed;
	int size;
	private int[] table;
	private int mask;

	GroundNavNodes(int capacity) {
		keys = new long[capacity];
		a = new int[capacity];
		b = new int[capacity];
		parent = new int[capacity];
		g = new double[capacity];
		closed = new boolean[capacity];
		int c = 16;
		while (c < capacity * 2) c <<= 1;
		table = new int[c];
		java.util.Arrays.fill(table, -1);
		mask = c - 1;
	}

	void clear() {
		if (size == 0) return;
		size = 0;
		java.util.Arrays.fill(table, -1);
	}

	private static int hash(long k) {
		k ^= k >>> 33;
		k *= 0xff51afd7ed558ccdL;
		k ^= k >>> 33;
		k *= 0xc4ceb9fe1a85ec53L;
		k ^= k >>> 33;
		return (int) k;
	}

	/** Index of the node, or the complemented free slot until the next insertion. */
	int probe(long key) {
		int i = hash(key) & mask;
		while (table[i] >= 0) {
			if (keys[table[i]] == key) return table[i];
			i = (i + 1) & mask;
		}
		return ~i;
	}

	/** Index of the node for key, inserting it (cost +inf, no parent) when absent. */
	int get(long key, int x, int z) {
		int found = probe(key);
		return found >= 0 ? found : insert(key, x, z, found);
	}

	int insert(long key, int x, int z, int probe) {
		if (size == keys.length) grow();
		int n = size++;
		keys[n] = key;
		a[n] = x;
		b[n] = z;
		parent[n] = -1;
		g[n] = Double.POSITIVE_INFINITY;
		closed[n] = false;
		if ((size + 1) * 2 > table.length) rehash(table.length * 2);
		else table[~probe] = n; // rehash already inserted all size entries, including n
		return n;
	}

	private void grow() {
		int c = keys.length * 2;
		long[] nk = new long[c];
		int[] nx = new int[c], nz = new int[c], np = new int[c];
		double[] ng = new double[c];
		boolean[] nc = new boolean[c];
		System.arraycopy(keys, 0, nk, 0, size);
		System.arraycopy(a, 0, nx, 0, size);
		System.arraycopy(b, 0, nz, 0, size);
		System.arraycopy(parent, 0, np, 0, size);
		System.arraycopy(g, 0, ng, 0, size);
		System.arraycopy(closed, 0, nc, 0, size);
		keys = nk;
		a = nx;
		b = nz;
		parent = np;
		g = ng;
		closed = nc;
	}

	private void rehash(int c) {
		table = new int[c];
		java.util.Arrays.fill(table, -1);
		mask = c - 1;
		for (int n = 0; n < size; n++) {
			int i = hash(keys[n]) & mask;
			while (table[i] >= 0) i = (i + 1) & mask;
			table[i] = n;
		}
	}

	/** Bytes held by the arrays (for the memory report). */
	long bytes() {
		return keys.length * 8L + a.length * 4L * 3 + g.length * 8L + closed.length + table.length * 4L;
	}
}
