package com.yourname.radaraddon.transition;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * CVBG-RAIL-1 gate-2 re-review R1: the order cells are written back into a shipyard, as ranks - the caller ranks
 * carved pumpkins first, then every non-brittle cell, the brittle ones last (Create's own two passes in
 * addBlocksToWorld). A brittle block (redstone wire, diodes, rails, torches...) written before the block under it checks
 * its support in {@code onPlace} / {@code neighborChanged} and removes itself. Stable within a rank. Pure Java;
 * top-level class.
 */
public final class WriteOrder {

	private WriteOrder() {}

	/**
	 * Stable order by rank (lower first). Gate-2 round 3 (N2): a carved pumpkin / jack o'lantern goes first - its
	 * {@code onPlace} builds a golem when the pattern under it is already complete.
	 */
	public static <T> List<T> byRank(Collection<T> cells, java.util.function.ToIntFunction<T> rank) {
		List<T> out = new ArrayList<>(cells);
		out.sort(java.util.Comparator.comparingInt(rank));   // List.sort is stable
		return out;
	}
}
