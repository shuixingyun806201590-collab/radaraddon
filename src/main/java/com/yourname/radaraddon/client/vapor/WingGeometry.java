package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-1: a ship's extracted wings. Axes are ship axes (0 = x, 1 = y, 2 = z); coordinates are ship coordinates relative to the
 * shipyard bounds' minimum corner, in blocks. {@code panels[LEFT]} or {@code panels[RIGHT]} may be null (one-sided wing). Pure
 * data; {@link #NONE} is the cached "not an aircraft" answer.
 */
public final class WingGeometry {
	public static final WingGeometry NONE = new WingGeometry(-1, -1, -1, new int[3], new int[3], new WingPanel[2]);

	public final int normalAxis, chordAxis, spanAxis;
	/** The ship's size in blocks on each axis. */
	public final int[] size;
	/** Wing cells found per candidate normal axis (before the 1.3 preference for y). */
	public final int[] wingCells;
	public final WingPanel[] panels;

	public WingGeometry(int normalAxis, int chordAxis, int spanAxis, int[] size, int[] wingCells, WingPanel[] panels) {
		this.normalAxis = normalAxis;
		this.chordAxis = chordAxis;
		this.spanAxis = spanAxis;
		this.size = size;
		this.wingCells = wingCells;
		this.panels = panels;
	}

	public boolean isEmpty() { return normalAxis < 0 || (panels[0] == null && panels[1] == null); }

	/** A rescan may retain a previous tip while the part now has no usable axes
	 * or has a different panel. Never join old wing coordinates to a new frame. */
	boolean ownsTip(WingPanel panel) {
		return panel != null && panel.tip != null && !isEmpty()
			&& (panels[0] == panel || panels[1] == panel)
			&& normalAxis < 3 && chordAxis >= 0 && chordAxis < 3 && spanAxis >= 0 && spanAxis < 3
			&& normalAxis != chordAxis && normalAxis != spanAxis && chordAxis != spanAxis;
	}

	public int panelCount() { return (panels[0] != null ? 1 : 0) + (panels[1] != null ? 1 : 0); }

	public int totalArea() {
		int a = 0;
		for (WingPanel p : panels) if (p != null) a += p.area();
		return a;
	}

	/** Writes the ship-relative point for (normal, chord, span) coordinates into {@code out} as x, y, z. */
	public void local(float n, float c, float s, float[] out) {
		out[normalAxis] = n;
		out[chordAxis] = c;
		out[spanAxis] = s;
	}
}
