package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-1: one span-wise row of a wing panel. Ship coordinates relative to the bounds' minimum corner (blocks). Which end is the
 * leading edge is decided at run time by the sign of the velocity on the chord axis ({@code nose} = +1: the nose is towards
 * +chord). Pure data.
 */
public final class WingStrip {
	/** Span coordinate of the row's middle. */
	public final float span;
	/** Chord coordinates of the row's two ends: the low end of its lowest cell and the high end of its highest cell. */
	public final float chordMin, chordMax;
	/** Upper-surface height (along the normal axis) at the low-chord and the high-chord end. */
	public final float topAtMin, topAtMax;

	public WingStrip(float span, float chordMin, float chordMax, float topAtMin, float topAtMax) {
		this.span = span;
		this.chordMin = chordMin;
		this.chordMax = chordMax;
		this.topAtMin = topAtMin;
		this.topAtMax = topAtMax;
	}

	public float leading(int nose) { return nose >= 0 ? chordMax : chordMin; }

	public float trailing(int nose) { return nose >= 0 ? chordMin : chordMax; }

	public float topLeading(int nose) { return nose >= 0 ? topAtMax : topAtMin; }

	public float topTrailing(int nose) { return nose >= 0 ? topAtMin : topAtMax; }

	public float chord() { return chordMax - chordMin; }
}
