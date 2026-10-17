package com.yourname.radaraddon.ai.acm.train;

/**
 * Per-round opening distance for {@code /radar_acm train}. Pure, top-level.
 *
 * <p>TAOV {@code AIManagerBlockEntity.expireDistance} default is <b>550</b>
 * ({@code ManagerControlProperty} in TAOV 0.7.21). That is the auto-kill-AI range:
 * no player within 550 → OUT_OF_RANGE discard ("Mama, I just killed a ship").
 * Our intercept is {@code MixinAIManagerFarKeep} + {@code AiFarKeep}: aircraft get
 * {@code hasPlayersAround=true} and {@code setExpireDistance(8000)}. We do not
 * change 550, do not disable kill-AI, and do not shrink the circle to keep 500 m.
 *
 * <p>Requested two-plane <b>horizontal gaps</b> (metres = blocks, not a radius):
 * 500, 800, 1500, 1800, 2000. Hosted training still uses {@code HOSTED_HALF_M=400}
 * (800 m) as the default scene; each training round then rescales around the
 * midpoint to the gap picked here. Plane-to-player on hosted = gap / 2.
 *
 * <p>A requested gap is dropped if it is {@code < 550} (smaller than TAOV expire).
 * <b>500 is excluded.</b> Remaining: 800, 1500, 1800, 2000. Gaps whose half-distance
 * from the player exceeds 550 (1500+) still spawn because FarKeep already intercepts
 * the too-far kill (expire=8000). {@code islandSpawnProtectionRange} source default
 * 500 is island-centric spawn, not this two-plane filter (it would coincidentally
 * also drop 500).
 *
 * <p>The pick uses this round's seed once; it is not redrawn every tick.
 */
public final class AcmTrainRanges {
	/** TAOV ManagerControlProperty expireDistance; auto-kill when the player is farther than this. */
	public static final double TAOV_EXPIRE_M = 550.0;
	/** AiFarKeep intercept; not modified by training. */
	public static final double FAR_KEEP_EXPIRE_M = 8000.0;
	/** User-requested opening gaps (two-plane spacing). */
	public static final double[] ASKED_M = {500.0, 800.0, 1500.0, 1800.0, 2000.0};

	private AcmTrainRanges() {
	}

	public static boolean allowed(double gapM) {
		return gapM >= TAOV_EXPIRE_M;
	}

	public static int allowedCount() {
		int n = 0;
		for (int i = 0; i < ASKED_M.length; i++) {
			if (allowed(ASKED_M[i])) n++;
		}
		return n;
	}

	public static double allowedAt(int index) {
		int k = 0;
		double last = 800.0;
		for (int i = 0; i < ASKED_M.length; i++) {
			if (!allowed(ASKED_M[i])) continue;
			last = ASKED_M[i];
			if (k == index) return ASKED_M[i];
			k++;
		}
		return last;
	}

	/** Same seed → same gap; not redrawn per tick. */
	public static double pick(long seed) {
		int n = allowedCount();
		if (n <= 0) return 800.0;
		return allowedAt(new AcmRng(seed).nextInt(n));
	}
}
