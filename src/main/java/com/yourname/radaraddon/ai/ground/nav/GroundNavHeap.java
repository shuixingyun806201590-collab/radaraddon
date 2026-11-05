package com.yourname.radaraddon.ai.ground.nav;

/**
 * Binary min-heap of open nodes for the searches, ordered by f and then by push sequence (first pushed wins), so equal costs resolve the
 * same way on every run. Entries carry the g they were pushed with; a popped entry whose g no longer matches the node's is stale and
 * skipped (lazy deletion). Grows by doubling; {@link #clear()} keeps the arrays.
 */
final class GroundNavHeap {
	double[] f;
	double[] g;
	long[] seq;
	int[] node;
	int size;
	private long next;

	GroundNavHeap(int capacity) {
		f = new double[capacity];
		g = new double[capacity];
		seq = new long[capacity];
		node = new int[capacity];
	}

	boolean isEmpty() {
		return size == 0;
	}

	void clear() {
		size = 0;
	}

	private boolean less(int a, int b) {
		return f[a] < f[b] || (f[a] == f[b] && seq[a] < seq[b]);
	}

	private void swap(int a, int b) {
		double t = f[a];
		f[a] = f[b];
		f[b] = t;
		t = g[a];
		g[a] = g[b];
		g[b] = t;
		long s = seq[a];
		seq[a] = seq[b];
		seq[b] = s;
		int n = node[a];
		node[a] = node[b];
		node[b] = n;
	}

	void push(int n, double gCost, double fCost) {
		if (size == f.length) {
			int c = f.length * 2;
			double[] nf = new double[c], ng = new double[c];
			long[] ns = new long[c];
			int[] nn = new int[c];
			System.arraycopy(f, 0, nf, 0, size);
			System.arraycopy(g, 0, ng, 0, size);
			System.arraycopy(seq, 0, ns, 0, size);
			System.arraycopy(node, 0, nn, 0, size);
			f = nf;
			g = ng;
			seq = ns;
			node = nn;
		}
		int i = size++;
		f[i] = fCost;
		g[i] = gCost;
		seq[i] = next++;
		node[i] = n;
		while (i > 0) {
			int p = (i - 1) >> 1;
			if (!less(i, p)) break;
			swap(i, p);
			i = p;
		}
	}

	int peekNode() {
		return node[0];
	}

	double peekG() {
		return g[0];
	}

	double peekF() {
		return f[0];
	}

	void pop() {
		size--;
		if (size == 0) return;
		swap(0, size);
		int i = 0;
		while (true) {
			int l = 2 * i + 1, r = l + 1, m = i;
			if (l < size && less(l, m)) m = l;
			if (r < size && less(r, m)) m = r;
			if (m == i) break;
			swap(i, m);
			i = m;
		}
	}
}
