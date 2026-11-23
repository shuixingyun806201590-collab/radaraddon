package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-1: one main wing (left = the low-span side of the ship's span middle, right = the high side). Strips run from the root
 * to the tip. {@code cells} are the panel's wing cells as (chord, span) block pairs with their upper-surface heights, kept for the
 * debug outline. Pure data.
 */
public final class WingPanel {
	public static final int LEFT = 0, RIGHT = 1;

	public final int side;
	public final WingStrip[] strips;
	public final WingTip tip;
	public final int[] cells;
	public final float[] tops;

	public WingPanel(int side, WingStrip[] strips, WingTip tip, int[] cells, float[] tops) {
		this.side = side;
		this.strips = strips;
		this.tip = tip;
		this.cells = cells;
		this.tops = tops;
	}

	public int area() { return tops.length; }
}
