package com.yourname.radaraddon.transition.rail;

/**
 * CVBG-RAIL-2 §3.3 (card review H1): which rails a change at one node re-shapes, and to what. The window is the line
 * read up to {@link #HALF} nodes each way from the changed node; an end of the window is "cut" when the read stopped at
 * that limit or at an unloaded chunk (not at the line's real end). A node is written when it is at most
 * {@link RampShape#REACH} from the changed node and at least REACH from every cut end (the distance counted from the last
 * node read): its shape then does not depend on anything outside the window, so after any sequence of placements and
 * removals the blocks equal the whole line's {@link RampShape#shape}. Pure; top-level class.
 */
public final class RampWindow {

	/** Nodes read each way from the changed node. */
	public static final int HALF = 2 * RampShape.REACH;

	private RampWindow() {}

	/**
	 * The new state of every node of the window ({@code heights}, {@code trigger} = index of the changed node), or -1 for a
	 * node not to write.
	 */
	public static int[] writes(int[] heights, int trigger, boolean cutLow, boolean cutHigh) {
		int n = heights.length;
		int[] shape = RampShape.shape(heights);
		int[] out = new int[n];
		for (int i = 0; i < n; i++) {
			boolean near = Math.abs(i - trigger) <= RampShape.REACH;
			boolean clearLow = !cutLow || i >= RampShape.REACH;
			boolean clearHigh = !cutHigh || n - 1 - i >= RampShape.REACH;
			out[i] = near && clearLow && clearHigh ? shape[i] : -1;
		}
		return out;
	}
}
