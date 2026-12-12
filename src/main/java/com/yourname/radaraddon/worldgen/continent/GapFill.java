package com.yourname.radaraddon.worldgen.continent;

/**
 * TERR-2 (card 3.3) gap filler, per column (pure Java; {@link ContinentFillGapsFeature} runs it on the world, the offline bench on
 * base columns): air gaps of at most {@link #MAX_GAP} blocks whose top lies within {@link #DEPTH} blocks under the surface are
 * filled with the block under the gap.
 */
public final class GapFill {
	/** Card 3.3 start values 20 and 12; MAX_GAP raised to 16 (offline seed 12345: one 6-block ledge over a 13-block gap stayed visible). */
	public static final int DEPTH = 20, MAX_GAP = 16;
	/** A surface cap at most this thick over a gap taller than MAX_GAP whose side is open (a neighbour's surface lower than the
	 *  gap's top) is removed (a floating slab; offline seed 42 with the inland tilt: a 1-block slab over 18 blocks of air). Not
	 *  on flat ground: there no neighbour is lower, so no pit is dug. */
	public static final int THIN_CAP = 4;

	private GapFill() {}

	/** One column as the gap filler sees it (the feature reads the world; the offline bench reads a base column). */
	public interface Column {
		boolean air(int y);
		/** Solid, no fluid: a gap over it may be filled with it. */
		boolean fillable(int y);
		void copy(int fromY, int toY);
		/** Sets air. */
		void clear(int y);
		/** Lowest top solid block of the four horizontal neighbours. */
		int neighbourMinTop();
	}

	/** Fills the gaps of one land column whose top solid block is {@code top}; true when something was filled. */
	public static boolean fillColumn(Column c, int top, int minY) {
		return fillColumn(c, top, minY, null);
	}

	/** As above; {@code removed[0]} (when given) counts removed caps. */
	public static boolean fillColumn(Column c, int top, int minY, int[] removed) {
		// Both the cap and the material copied into a void must be geological ground. The old implementation accepted
		// leaves/roofs as a cap and filled the air between a tree crown and its grass block with a vertical dirt wall.
		if (!c.fillable(top)) return false;
		boolean any = false;
		int nMin = Integer.MIN_VALUE;
		for (int guard = 0; guard < 8; guard++) {          // thin floating caps: remove, then look again from the new surface
			int t = 0;
			while (t <= THIN_CAP && top - t > minY && !c.air(top - t)) {
				if (!c.fillable(top - t)) return any;
				t++;
			}
			if (t > THIN_CAP || !c.fillable(top - t + 1)) break;
			int gap = 0;
			while (top - t - gap > minY && c.air(top - t - gap)) gap++;
			if (gap <= MAX_GAP) break;
			if (nMin == Integer.MIN_VALUE) nMin = c.neighbourMinTop();
			if (nMin >= top - t) break;                         // side closed: not exposed, leave it
			if (removed != null) removed[0]++;
			for (int y = top - t + 1; y <= top; y++) c.clear(y);
			any = true;
			top = top - t - gap;
			if (!c.fillable(top)) return any;
			// back up to the lowest neighbour: a step, never a pit (tanks drive here)
			for (int y = top + 1; y <= nMin; y++) c.copy(top, y);
			top = Math.max(top, nMin);
		}
		int y = top - 1;
		while (y >= top - DEPTH && y > minY) {
			if (!c.air(y)) { y--; continue; }
			int runTop = y, bottom = y;
			while (bottom - 1 > minY && runTop - (bottom - 1) < MAX_GAP + 1 && c.air(bottom - 1)) bottom--;
			int len = runTop - bottom + 1;
			if (len <= MAX_GAP && c.fillable(runTop + 1) && c.fillable(bottom - 1)) {
				for (int yy = bottom; yy <= runTop; yy++) c.copy(bottom - 1, yy);
				any = true;
			}
			y = bottom - 2;
		}
		return any;
	}

}
