package com.yourname.radaraddon.ai.acm.train;

import java.util.List;

/**
 * Training fitness of one candidate over its valid rounds (ABORT rounds never reach here). Higher is better.
 * Pure, top-level.
 *
 * <pre>
 *   n        = valid rounds
 *   K, L     = total kills, total losses
 *   A, H     = AAMs launched, AAMs that hit           hitRate  = H / A        (0 when A = 0)
 *   I, S     = enemy missiles inbound, survived      survival = S / I        (1 when I = 0)
 *   share    = sum engagementTicks / sum fightTicks  (0 when no fight ticks)
 *   never    = fraction of rounds with no shot, no kill and never inside engagement range
 *   apk      = A / max(K, 1)                          (ammo per kill)
 *
 *   fitness = W_KILL * K/n - W_LOSS * L/n
 *           + W_HIT * hitRate + W_SURVIVE * survival
 *           + W_ENGAGE * share
 *           - W_DISENGAGE * max(0, ENGAGE_MIN - share) / ENGAGE_MIN
 *           - W_NEVER * never
 *           - W_AMMO * min(AMMO_CAP, max(0, apk - AMMO_FREE))
 * </pre>
 * Losses weigh more than kills so trading 1:1 recklessly does not pay; the engagement terms (PL-007 risk 2)
 * make "never fight" score below an even trade, and the ammo term punishes spraying missiles that miss.
 */
public final class AcmFitness {
	/** Per kill per round. */
	public static final double W_KILL = 10.0;
	/** Per loss per round (more than a kill: survive first). */
	public static final double W_LOSS = 12.0;
	/** AAM hit rate 0..1. */
	public static final double W_HIT = 4.0;
	/** Inbound missile survival rate 0..1. */
	public static final double W_SURVIVE = 3.0;
	/** Engagement time share 0..1 (time with an enemy within BenchAcmTally.ENGAGE_RANGE). */
	public static final double W_ENGAGE = 6.0;
	/** Below this engagement share the disengage penalty ramps in. */
	public static final double ENGAGE_MIN = 0.15;
	/** Full penalty at zero engagement share. */
	public static final double W_DISENGAGE = 5.0;
	/** Per never-engaged round fraction. */
	public static final double W_NEVER = 8.0;
	/** Per extra missile per kill above AMMO_FREE. */
	public static final double W_AMMO = 0.75;
	/** Missiles per kill that cost nothing (two-shot doctrine). */
	public static final double AMMO_FREE = 2.0;
	/** Cap of the ammo term (in missiles per kill above AMMO_FREE). */
	public static final double AMMO_CAP = 8.0;
	/** Score of a candidate with no valid round at all (every round aborted). */
	public static final double NO_DATA = -1000.0;

	private AcmFitness() {
	}

	public static double score(List<AcmRoundResult> rounds) {
		if (rounds == null || rounds.isEmpty()) return NO_DATA;
		int n = 0;
		long k = 0;
		long l = 0;
		long a = 0;
		long h = 0;
		long in = 0;
		long s = 0;
		long eng = 0;
		long fight = 0;
		int never = 0;
		for (AcmRoundResult r : rounds) {
			if (r == null) continue;
			n++;
			k += r.kills;
			l += r.losses;
			a += r.launched;
			h += r.hits;
			in += r.inbound;
			s += r.survived;
			eng += r.engagementTicks;
			fight += r.fightTicks;
			if (r.neverEngaged()) never++;
		}
		if (n == 0) return NO_DATA;
		double hitRate = a > 0 ? (double) h / a : 0.0;
		double survival = in > 0 ? (double) s / in : 1.0;
		double share = fight > 0 ? Math.min(1.0, (double) eng / fight) : 0.0;
		double apk = (double) a / Math.max(k, 1L);
		double f = W_KILL * k / n - W_LOSS * l / n;
		f += W_HIT * hitRate + W_SURVIVE * survival;
		f += W_ENGAGE * share;
		f -= W_DISENGAGE * Math.max(0.0, ENGAGE_MIN - share) / ENGAGE_MIN;
		f -= W_NEVER * never / (double) n;
		f -= W_AMMO * Math.min(AMMO_CAP, Math.max(0.0, apk - AMMO_FREE));
		return f;
	}
}
