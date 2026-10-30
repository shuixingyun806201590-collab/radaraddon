package com.yourname.radaraddon.ai.ground.camp;

/**
 * GV-5 L8: a node's T-72 group (CampaignVehicles: about five tanks round one point) split into GV-2 platoons of at most
 * {@code max} tanks, as even as possible (5 → 3 + 2, 6 → 3 + 3, 7 → 4 + 3, 8 → 4 + 4, 9 → 3 + 3 + 3). The caller sorts the group by contact
 * id first, so the split and the ranks are the same every time (a reload or a dead tank's replacement never reshuffles the others more
 * than the size change needs). Pure Java, top-level class.
 */
public final class GroundCampPlatoons {
	private GroundCampPlatoons() {
	}

	/** Platoon sizes for {@code n} tanks (empty for n ≤ 0). */
	public static int[] sizes(int n, int max) {
		if (n <= 0) return new int[0];
		int m = Math.max(1, max), k = (n + m - 1) / m, base = n / k, extra = n % k;
		int[] out = new int[k];
		for (int i = 0; i < k; i++) out[i] = base + (i < extra ? 1 : 0);
		return out;
	}

	/**
	 * Platoon index and rank of each of {@code n} tanks in sorted order: {@code out[2i]} = platoon, {@code out[2i+1]} = rank (0 = leader).
	 */
	public static int[] assign(int n, int max) {
		int[] s = sizes(n, max), out = new int[2 * Math.max(0, n)];
		int i = 0;
		for (int p = 0; p < s.length; p++) {
			for (int r = 0; r < s[p]; r++, i++) {
				out[2 * i] = p;
				out[2 * i + 1] = r;
			}
		}
		return out;
	}
}
