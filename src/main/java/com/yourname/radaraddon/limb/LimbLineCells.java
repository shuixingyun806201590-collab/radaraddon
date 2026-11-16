package com.yourname.radaraddon.limb;

/**
 * LIMB-1 layout form for {@link LimbChain}: only the base's line, {@code line[k - 1]} = kind of cell k (a shorter array
 * ends it), every joint a 1x1 hinge. Pure. Top-level class.
 */
public final class LimbLineCells implements LimbCells {
	private final int[] line;

	public LimbLineCells(int[] line) {
		this.line = line.clone();
	}

	@Override
	public int kind(int k, int a, int b) {
		return a == 0 && b == 0 && k >= 1 && k <= line.length ? line[k - 1] : LimbChain.END;
	}

	@Override
	public int[] hinge(int k, int a, int b) {
		return kind(k, a, b) == LimbChain.JOINT ? new int[] {1, 0, 0, 0} : null;
	}
}
