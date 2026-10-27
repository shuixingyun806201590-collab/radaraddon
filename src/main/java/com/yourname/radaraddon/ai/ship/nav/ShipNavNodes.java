package com.yourname.radaraddon.ai.ship.nav;

/**
 * Node table of one {@link ShipNavSearch}: dense append-only arrays (cost, parent, closed flag, cell) indexed by insertion order, so a
 * node's index never changes once handed to the heap, plus an open-addressing hash table from packed cell key to index that is the
 * only thing rebuilt when the table grows. No boxing, no iteration order dependence.
 */
final class ShipNavNodes {
	long[] keys;
	int[] cx, cz, parent;
	double[] g;
	boolean[] closed;
	int size;
	private int[] table;
	private int mask;

	ShipNavNodes(int capacity) {
		keys = new long[capacity];
		cx = new int[capacity];
		cz = new int[capacity];
		parent = new int[capacity];
		g = new double[capacity];
		closed = new boolean[capacity];
		int c = 16;
		while (c < capacity * 2) c <<= 1;
		table = new int[c];
		java.util.Arrays.fill(table, -1);
		mask = c - 1;
	}

	static long key(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xffffffffL);
	}

	private static int hash(long k) {
		k ^= k >>> 33;
		k *= 0xff51afd7ed558ccdL;
		k ^= k >>> 33;
		k *= 0xc4ceb9fe1a85ec53L;
		k ^= k >>> 33;
		return (int) k;
	}

	/** Index of the node for key, or -1. */
	int find(long key) {
		int i = hash(key) & mask;
		while (table[i] >= 0) {
			if (keys[table[i]] == key) return table[i];
			i = (i + 1) & mask;
		}
		return -1;
	}

	/** Index of the node for key, inserting it (cost +inf, no parent) when absent. */
	int get(long key, int x, int z) {
		int i = hash(key) & mask;
		while (table[i] >= 0) {
			if (keys[table[i]] == key) return table[i];
			i = (i + 1) & mask;
		}
		if (size == keys.length) grow();
		int n = size++;
		keys[n] = key;
		cx[n] = x;
		cz[n] = z;
		parent[n] = -1;
		g[n] = Double.POSITIVE_INFINITY;
		closed[n] = false;
		if ((size + 1) * 2 > table.length) rehash(table.length * 2);
		i = hash(key) & mask;
		while (table[i] >= 0) i = (i + 1) & mask;
		table[i] = n;
		return n;
	}

	private void grow() {
		int c = keys.length * 2;
		long[] nk = new long[c];
		int[] nx = new int[c], nz = new int[c], np = new int[c];
		double[] ng = new double[c];
		boolean[] nc = new boolean[c];
		System.arraycopy(keys, 0, nk, 0, size);
		System.arraycopy(cx, 0, nx, 0, size);
		System.arraycopy(cz, 0, nz, 0, size);
		System.arraycopy(parent, 0, np, 0, size);
		System.arraycopy(g, 0, ng, 0, size);
		System.arraycopy(closed, 0, nc, 0, size);
		keys = nk;
		cx = nx;
		cz = nz;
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
}
