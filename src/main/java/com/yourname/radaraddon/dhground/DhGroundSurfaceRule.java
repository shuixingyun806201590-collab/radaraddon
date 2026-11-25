package com.yourname.radaraddon.dhground;

/**
 * FM2-1b / FM2-1a §7.3 (11-25): a column's ground and water from its runs of blocks, top down, one rule for the loaded world
 * (L0, DhGroundTruth) and Distant Horizons' data (L1, DhGroundDhTerrain), so that both give the same surface at the same place.
 * No game types (tools/ai/test_dh_ground.py runs it as it is).
 * <ol>
 * <li>Air is passed over.</li>
 * <li>Leaves and logs: the trees' are not ground; passed over (LEAVES), the ground the first other run under them.</li>
 * <li>Liquid on top: its top is the water's face (WATER), the ground the first solid run under it (the bed).</li>
 * <li>A thin solid run (OVERHANG_THICK blocks or less; 11-25: 4 took a natural three-block crust over a cave for a bridge) with OVERHANG_AIR or more blocks of air right under it and something
 * under that (a bridge, a deck, a roof): not the ground (OVERHANG); the ground worked out again from under the air. A thicker
 * one is the ground: the ground over a cave (L0 bench 11-25: with no bound on the thickness, caves under the ground were taken
 * for the ground, the mesh 4 to 10 blocks low on average, p95 30 to 68); a thick floating island too.</li>
 * <li>A snow layer (SNOW, THIN blocks or less) is not ground of its own: on leaves or logs it is passed over with them; on a
 * solid run, the ground is that run's top, the material snow (SNOW). (L0 bench 11-25, against generated chunks: a snow layer
 * raised the ground a block; snow on a canopy was taken for the ground.)</li>
 * </ol>
 */
public final class DhGroundSurfaceRule {
	private DhGroundSurfaceRule() {
	}

	/** Kinds of a run. */
	public static final int AIR = 0, LIQUID = 1, LEAVES = 2, LOG = 3, SNOW = 4, SOLID = 5;
	/** Flags of the result. */
	public static final int F_WATER = 1, F_LEAVES = 2, F_OVERHANG = 4, F_SNOW = 8, F_NONE = 16;
	/** Air under a run, at the least, for that run to be over the ground (a bridge, an island, a roof). */
	public static final int OVERHANG_AIR = 8;
	/** A run this thick or less can be over the ground (a bridge, a deck, a roof); a thicker one is the ground. */
	public static final int OVERHANG_THICK = 2;
	/** A run this thick or less right on another is one with it. */
	public static final int THIN = 1;
	/** No water. */
	public static final int NO_WATER = Integer.MIN_VALUE;

	/**
	 * The column's runs top down: run k from bottom[k] to top[k] (blocks, both in), of kind[k]; n runs. Returns {ground (the
	 * top block's y; NO_WATER where there is none at all), water (the liquid's top y, or NO_WATER), flags}.
	 */
	public static int[] surface(int[] bottom, int[] top, int[] kind, int n) {
		return from(bottom, top, kind, n, 0, NO_WATER, 0);
	}

	/**
	 * Visual foliage evidence, separate from the bare ground and water rule.
	 * Returns {ground, water, flags, canopyTop}. No canopy is NO_WATER.
	 * A leaf run must actually exist above dry ground; logs alone, snow,
	 * underwater vegetation, and an overhang are not evidence of a crown.
	 * Keep the original three-element surface() API for L0/disk/network callers.
	 */
	public static int[] surfaceWithCanopy(int[] bottom, int[] top, int[] kind, int n) {
		return java.util.Arrays.copyOf(surfaceWithCanopyProfile(bottom,top,kind,n),4);
	}

	/** Same legacy four fields, followed by lowest measured leaf Y and the
	 * count of occupied leaf blocks in the column. Gaps are not leaves:
	 * span and occupied thickness are distinct. No additional DH query.
	 * Data only, not a horizontal forest coverage estimate.
	 */
	public static int[] surfaceWithCanopyProfile(int[] bottom,int[] top,int[] kind,int n) {
		int[] base=surface(bottom,top,kind,n);
		int canopy=NO_WATER, lower=NO_WATER, occupied=0;
		if(base[0]!=NO_WATER && base[1]==NO_WATER && (base[2]&F_OVERHANG)==0 && (base[2]&F_LEAVES)!=0) {
			// Bitset of the 64 supported levels above ground; overlapping
			// DH runs cannot double-count occupied thickness.
			long bits=0L;
			for(int k=0;k<n;k++) {
				if(top[k]<=base[0]) break;
				if(kind[k]!=LEAVES || top[k]<bottom[k]) continue;
				long hi=(long)top[k]-base[0];
				if(hi<1 || hi>64) continue;
				int lo=(int)Math.max(1L,(long)bottom[k]-base[0]);
				long mask=(-1L << (lo-1)) & (-1L >>> (64-(int)hi));
				bits|=mask;
			}
			if(bits!=0) {
				canopy=base[0]+64-Long.numberOfLeadingZeros(bits);
				lower=base[0]+1+Long.numberOfTrailingZeros(bits);
				occupied=Long.bitCount(bits);
			}
		}
		return new int[]{base[0],base[1],base[2],canopy,lower,occupied};
	}

	private static int[] from(int[] bottom, int[] top, int[] kind, int n, int k, int water, int flags) {
		boolean first = true;
		for (; k < n; k++) {
			int kd = kind[k];
			if (kd == AIR) continue;
			if (kd == LEAVES || kd == LOG) {
				flags |= F_LEAVES;
				first = false;
				continue;
			}
			if (kd == LIQUID) {
				if (water == NO_WATER) water = top[k];
				flags |= F_WATER;
				first = false;
				continue;
			}
			// (solid or snow) a snow layer is not ground of its own (an eighth of a block and up): on leaves or logs, passed over
			// with them; on the ground, the ground the run under it, the material snow (L0 bench 11-25: a block too high there)
			int last = k;
			if (kd == SNOW && top[k] - bottom[k] + 1 <= THIN && k + 1 < n && bottom[k] == top[k + 1] + 1) {
				int under = kind[k + 1];
				if (under == LEAVES || under == LOG) continue;
				if (under == SOLID) {
					flags |= F_SNOW;
					k++;
					last = k;
				}
			} else if (kd == SNOW) flags |= F_SNOW;
			int ground = top[k];
			// (the topmost solid only, and not under water or trees: over OVERHANG_AIR of air with something under it, it is over the ground)
			if (first && last + 2 < n + 1) {
				int air = last + 1;
				if (air < n && kind[air] == AIR && top[air] - bottom[air] + 1 >= OVERHANG_AIR && air + 1 < n && top[k] - bottom[last] + 1 <= OVERHANG_THICK) {
					return from(bottom, top, kind, n, air + 1, water, (flags & ~F_SNOW) | F_OVERHANG);
				}
			}
			return new int[] {ground, water, flags};
		}
		return new int[] {NO_WATER, water, flags | F_NONE};
	}
}
