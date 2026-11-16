package com.yourname.radaraddon.airc;

/**
 * AIRC-2b: what the water in a hull becomes when the hull has been cut into pools anew (a block was placed or broken): how
 * many cells each new pool shares with each old one. The water of an old pool is taken as spread evenly over its cells, so a
 * new pool gets of it the share of the cells it took over; the water of cells that are no longer inside is gone. Found on
 * the background thread (it walks every cell); applied by the thread that owns the state, with the water as it is then.
 * Immutable, no Minecraft types.
 */
public final class AircCarry {
	private final int[] newPool, oldPool, shared;
	private final int count;

	private AircCarry(int[] newPool, int[] oldPool, int[] shared, int count) {
		this.newPool = newPool;
		this.oldPool = oldPool;
		this.shared = shared;
		this.count = count;
	}

	public static AircCarry between(AircTopology old, AircTopology neu) {
		final int oldPools = old.pools();
		int size = 64;
		long[] keys = new long[size];
		int[] vals = new int[size];
		int used = 0;
		final int dx = neu.ox - old.ox, dy = neu.oy - old.oy, dz = neu.oz - old.oz;
		for (int y = 0; y < neu.ny; y++) {
			int oy = y + dy;
			if (oy < 0 || oy >= old.ny) continue;
			for (int z = 0; z < neu.nz; z++) {
				int oz = z + dz;
				if (oz < 0 || oz >= old.nz) continue;
				long runKey = -1;
				int run = 0;
				for (int x = 0; x <= neu.nx; x++) {
					long key = -1;
					int ox = x + dx;
					if (x < neu.nx && ox >= 0 && ox < old.nx) {
						int nu = neu.cellUnit[neu.index(x, y, z)];
						if (nu >= 0) {
							int ou = old.cellUnit[old.index(ox, oy, oz)];
							if (ou >= 0) key = (long) neu.unitPool[nu] * oldPools + old.unitPool[ou];
						}
					}
					if (key == runKey) {
						run++;
						continue;
					}
					if (runKey >= 0) {
						// a row's stretch of one pair of pools: one entry of the table
						if (2 * (used + 1) > size) {
							long[] k2 = new long[size * 2];
							int[] v2 = new int[size * 2];
							for (int i = 0; i < size; i++) {
								if (vals[i] == 0) continue;
								int h = slot(keys[i], size * 2);
								while (v2[h] != 0) h = (h + 1) & (size * 2 - 1);
								k2[h] = keys[i];
								v2[h] = vals[i];
							}
							keys = k2;
							vals = v2;
							size *= 2;
						}
						int h = slot(runKey, size);
						while (vals[h] != 0 && keys[h] != runKey) h = (h + 1) & (size - 1);
						if (vals[h] == 0) {
							keys[h] = runKey;
							used++;
						}
						vals[h] += run;
					}
					runKey = key;
					run = 1;
				}
			}
		}
		int[] np = new int[used], op = new int[used], sh = new int[used];
		int n = 0;
		for (int i = 0; i < size; i++) {
			if (vals[i] == 0) continue;
			np[n] = (int) (keys[i] / oldPools);
			op[n] = (int) (keys[i] % oldPools);
			sh[n++] = vals[i];
		}
		return new AircCarry(np, op, sh, n);
	}

	private static int slot(long key, int size) {
		long h = key * 0x9E3779B97F4A7C15L;
		return (int) (h >>> 40) & (size - 1);
	}

	/**
	 * Fills `to` (a state of the new pools) from what `from` holds in the old ones. Water and gas both go over by the share of
	 * the cells: a pool that keeps its cells keeps its water, its gas and so its pressure (a diving bell stays a diving bell
	 * when a door somewhere on board is shut), and one that loses cells loses water and gas alike. Cells that were in no pool
	 * before (a block was broken) come with gas at the pressure of the pool they join.
	 */
	public void apply(AircTopology old, AircState from, AircTopology neu, AircState to) {
		double[] w = to.water, a = to.air;
		double[] kept = new double[w.length];
		java.util.Arrays.fill(w, 0);
		java.util.Arrays.fill(a, 0);
		for (int i = 0; i < count; i++) {
			double share = shared[i] / old.poolVolume[oldPool[i]];
			w[newPool[i]] += from.volume(old, oldPool[i]) * share;
			a[newPool[i]] += Math.max(from.air[oldPool[i]], 0) * share;
			kept[newPool[i]] += shared[i];
		}
		for (int q = 0; q < w.length; q++) {
			double cap = neu.poolVolume[q], fresh = Math.max(cap - kept[q], 0), room = kept[q] - w[q];
			// the pressure of what came over (with the solver's own floor, so a full pool reads one atmosphere)
			double floor = 1.0e-6 * cap, pressure = room > -floor ? (a[q] + floor) / (Math.max(room, 0) + floor) : 1;
			if (!(pressure > 0.05)) pressure = 0.05;
			if (pressure > 50) pressure = 50;
			a[q] += fresh * pressure;
			if (w[q] > cap) w[q] = cap;
		}
		to.touch();
	}

	/** Cells the new pool q shares with old pools in all (for the checks). */
	public int sharedCells(int q) {
		int sum = 0;
		for (int i = 0; i < count; i++) if (newPool[i] == q) sum += shared[i];
		return sum;
	}
}
