package com.yourname.radaraddon.limb;

/**
 * LIMB-3 R2: the heading a walk should have (degrees in the world, north 0, east 90): straight on, or turning at the rate
 * asked ({@link #ask}) from where the ship was when it was asked. Every leg's {@link LimbLegControl#turn} holds the ship to
 * {@link #target}. Pure: the base block entity keeps one per leg (saved with its gait), the offline walker
 * ({@code tools/ai/test_limb_walk.py}) one for the walk. Top-level class.
 *
 * <p>A turn runs from the ship's heading at the ask, not from where the last turn should have got to: the ship lags a turn
 * it cannot follow as fast as asked (the walk's speed caps it, {@link LimbAdapt#fit}) by up to {@link LimbAdapt#LEAD_MAX},
 * and a turn ended on that lead turned on by as much (real game R2: asked to stop at 85-90 degrees, it went to 107).
 */
public final class LimbHeading {
	/** Deg/s asked (+ right, clockwise from above). */
	public double rate;
	/** The heading the walk should have at {@link #from} (degrees); NaN = the ship's, taken on the next {@link #target}. */
	public double ref = Double.NaN;
	/** Game time (ticks) {@link #rate} runs from. */
	public long from;

	/** A new walk from game time {@code start}: straight on, from the ship's heading then. */
	public void reset(long start) {
		rate = 0.0;
		ref = Double.NaN;
		from = start;
	}

	/**
	 * Asks {@code degPerSecond} (0 = straight on) from game time {@code now}, from where the ship is then. The rate already
	 * asked changes nothing (straight on keeps the heading it holds). False if not finite.
	 */
	public boolean ask(double degPerSecond, long now) {
		if (!Double.isFinite(degPerSecond)) {
			return false;
		}
		if (degPerSecond != rate || !Double.isFinite(ref)) {
			rate = degPerSecond;
			ref = Double.NaN;
			from = now;
		}
		return true;
	}

	/**
	 * The heading the walk should have at game time {@code now}, the ship's walking direction at {@code heading} (degrees):
	 * at most {@link LimbAdapt#LEAD_MAX} ahead of / behind it. NaN heading: NaN (no ship).
	 */
	public double target(long now, double heading) {
		if (!Double.isFinite(heading)) {
			return Double.NaN;
		}
		if (!Double.isFinite(ref)) {
			ref = heading;
			from = now;
		}
		double turned = rate * Math.max(0L, now - from) / 20.0;
		ref = LimbAdapt.wrap(ref + LimbAdapt.leadCorrection(ref + turned, heading));
		return ref + turned;
	}
}
