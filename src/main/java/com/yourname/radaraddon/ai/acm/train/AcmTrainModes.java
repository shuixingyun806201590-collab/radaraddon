package com.yourname.radaraddon.ai.acm.train;

/**
 * Per-round craft-per-side for {@code /radar_acm train}, same idea as {@link AcmTrainRanges}: the round seed
 * picks once, not every tick. 1 / 2 / 3 → 1v1 / 2v2 / 3v3. Pure, top-level.
 */
public final class AcmTrainModes {
	public static final int[] SIDES = {1, 2, 3};

	private AcmTrainModes() {
	}

	public static int count() {
		return SIDES.length;
	}

	public static int at(int index) {
		if (index < 0 || index >= SIDES.length) return 1;
		return SIDES[index];
	}

	/** Same seed → same 1/2/3; offset so it is not locked to the opening-gap draw. */
	public static int pick(long seed) {
		return at(new AcmRng(seed + 17L).nextInt(SIDES.length));
	}

	public static String label(int perSide) {
		int n = perSide < 1 ? 1 : (perSide > 3 ? 3 : perSide);
		return n + "v" + n;
	}
}
