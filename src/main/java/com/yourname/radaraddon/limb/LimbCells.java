package com.yourname.radaraddon.limb;

/**
 * LIMB-2: what {@link LimbChain} reads of the cells in front of a limb base, in limb coordinates relative to the base:
 * {@code k} cells along the limb (its facing), {@code a} to its right, {@code b} up. The assembler answers from the
 * world, the offline test from tables. Top-level type.
 */
public interface LimbCells {
	/** {@link LimbChain#END} / BLOCK / JOINT / BAD_JOINT. */
	int kind(int k, int a, int b);

	/** For a JOINT cell: {size, ik, ia, ib} - its hinge's size and its place in it (LimbHingeShape cells); else null. */
	int[] hinge(int k, int a, int b);
}
