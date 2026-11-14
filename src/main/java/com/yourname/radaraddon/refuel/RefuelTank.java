package com.yourname.radaraddon.refuel;

/**
 * AR-1: one side of a transfer, as {@link RefuelTransfer#settle} sees it (mB). Implemented over the block's own inner
 * tank, never over its outward fluid capability (that may be drain-only or filtered). The probe side is bound to the
 * fluid the pod offers this tick: holding a different fluid it accepts nothing (any fluid, one at a time - user 11-13).
 * Top-level type; no game classes.
 */
public interface RefuelTank {
	/** How much {@link #drain} would give of {@code max}. */
	int simDrain(int max);

	/** Takes up to {@code max} out; returns what was taken. */
	int drain(int max);

	/** How much {@link #fill} would take of {@code amount}. */
	int simFill(int amount);

	/** Puts up to {@code amount} in; returns what was taken. */
	int fill(int amount);
}
