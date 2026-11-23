package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-1: a panel's tip: on the outer edge of its outermost strip, a quarter chord behind the strip's chord middle (towards the
 * trailing edge, which depends on the nose sign at run time). Ship coordinates relative to the bounds' minimum corner. Pure data.
 */
public final class WingTip {
	/** Span coordinate of the outer edge of the outermost strip. */
	public final float span;
	public final float chordMin, chordMax;
	/** Upper-surface height there (the higher of the strip's two ends). */
	public final float top;

	public WingTip(float span, float chordMin, float chordMax, float top) {
		this.span = span;
		this.chordMin = chordMin;
		this.chordMax = chordMax;
		this.top = top;
	}

	/** Chord coordinate of the tip point for this nose sign. */
	public float chord(int nose) {
		float mid = (chordMin + chordMax) * .5f, quarter = (chordMax - chordMin) * .25f;
		return nose >= 0 ? mid - quarter : mid + quarter;
	}
}
