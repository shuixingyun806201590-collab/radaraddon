package com.yourname.radaraddon.transition;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * CVBG-RAIL-1 gate-2 re-review R1: the order cells are written back into a shipyard - every non-brittle cell first,
 * then the brittle ones (Create's own two passes in addBlocksToWorld). A brittle block (redstone wire, diodes, rails,
 * torches...) written before the block under it checks its support in {@code onPlace} / {@code neighborChanged} and
 * removes itself. Stable within each group. Pure Java; top-level class.
 */
public final class WriteOrder {

	private WriteOrder() {}

	public static <T> List<T> brittleLast(Collection<T> cells, Predicate<T> brittle) {
		List<T> out = new ArrayList<>(cells.size());
		List<T> later = new ArrayList<>();
		for (T c : cells) {
			if (brittle.test(c)) {
				later.add(c);
			} else {
				out.add(c);
			}
		}
		out.addAll(later);
		return out;
	}
}
