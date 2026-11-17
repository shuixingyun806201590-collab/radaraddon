package com.yourname.radaraddon.vehicle.tree;

import java.util.Arrays;

/** TC-1 {@link TreeScan} 用的 int 动态数组（每 3 个一格 x, y, z；免得装箱）。顶层类，纯 Java。 */
final class TreeIntList {
	private int[] a = new int[48];
	private int n;

	void add3(int x, int y, int z) {
		if (n + 3 > a.length) a = Arrays.copyOf(a, a.length * 2);
		a[n++] = x;
		a[n++] = y;
		a[n++] = z;
	}

	int get(int i) { return a[i]; }

	int size() { return n; }
}
