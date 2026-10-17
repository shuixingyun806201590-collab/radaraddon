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
 *   time     = mean timeTerm: kill in the first EARLY_TICKS (2 min) → +W_EARLY (fixed);
 *              after that, -W_LATE * (t-EARLY_TICKS)/(FIGHT_CAP-EARLY_TICKS) (later = more);
 *              no kill in the first half → 0; 4 min timeout → full late penalty
 *   exhaust  = mean launched/rack of rounds we survived with inbound and a known enemy rack
 *   try      = mean of (kinds held ≥ TRY_MIN_TICKS) / 3   High Yo-Yo / lag / scissors
 *   gun      = mean of min(1, gunHits / GUN_CAP)          nose-gun / autocannon hits on the enemy
 *   coop     = mean coopKills                             enemy craft that 2+ friendlies damaged
 *
 *   fitness = W_KILL * K/n - W_LOSS * L/n
 *           + W_HIT * hitRate + W_SURVIVE * survival
 *           + W_ENGAGE * share
 *           - W_DISENGAGE * max(0, ENGAGE_MIN - share) / ENGAGE_MIN
 *           - W_NEVER * never
 *           - W_AMMO * min(AMMO_CAP, max(0, apk - AMMO_FREE))
 *           + time/n + exhaust/n + try/n + gun/n + W_COOP * coop/n
 * </pre>
 * Losses weigh more than kills so trading 1:1 recklessly does not pay; the engagement terms (PL-007 risk 2)
 * make "never fight" score below an even trade, and the ammo term punishes spraying missiles that miss.
 * Time: finishing in the first 2 min is a fixed bonus (10 s and 1:50 score the same); lingering into the
 * second 2 min costs more the later it is, capped at 4 min. Both weights stay below a kill, and the full
 * late penalty stays below dying ({@link #W_LOSS}) so dragging is still better than crashing out.
 * Trying the new BFM cards is a smaller bonus (capped, by distinct cards, not raw ticks) so looping one mode
 * cannot beat a kill. Gun hits reward landing rounds (accuracy), not spraying: extra hits past {@link #GUN_CAP}
 * add nothing, and the whole term stays below a kill.
 */
public final class AcmFitness {
	/** Per kill per round. */
	public static final double W_KILL = 10.0;
	/** Per loss per round (more than a kill: survive first). */
	public static final double W_LOSS = 12.0;
	/** AAM hit rate 0..1. */
	public static final double W_HIT = 5.0;
	/** Inbound missile survival rate 0..1. */
	public static final double W_SURVIVE = 4.0;
	/** Fixed bonus when the first kill is inside the first 2 min. Smaller than a kill. */
	public static final double W_EARLY = 3.0;
	/** Late-drag penalty over the second 2 min (full at FIGHT_CAP). Smaller than a kill and than dying. */
	public static final double W_LATE = 4.0;
	/** Old name of {@link #W_EARLY}; same number so old comments still compile. */
	public static final double W_TTK = 3.0;
	/** First-half length (2 min at 20 tps). */
	public static final int EARLY_TICKS = 2400;
	/** Training fight cap (4 min); same as AcmTrainer.TRAIN_FIGHT_TICKS. */
	public static final int FIGHT_CAP = 4800;
	/** @deprecated same as {@link #FIGHT_CAP}; kept so old comments still compile. */
	public static final double TTK_CAP = 4800.0;
	/** Survive and force the enemy to spend their starting AAM rack (0..1 of that rack). */
	public static final double W_EXHAUST = 2.5;
	/** Distinct new-card kinds actually flown this round (0..1 of three). */
	public static final double W_TRY = 2.5;
	/** Gun hits on the enemy (0..1 after GUN_CAP). Accuracy, not volume. */
	public static final double W_GUN = 4.0;
	/** Hits that fill the gun term; more hits do not raise the score. */
	public static final double GUN_CAP = 8.0;
	/**
	 * Per cooperative kill (2+ friendlies damaged that victim). On top of {@link #W_KILL}, so a shared kill
	 * pays both the kill and this; still below a second solo kill. Both teammates already share the team
	 * kill count; this extra is what trains them to shoot the same bandit.
	 */
	public static final double W_COOP = 3.0;
	/** Hold at least this many ticks (same as AcmBfm.MIN_HOLD_TICKS) before a card counts as tried. */
	public static final int TRY_MIN_TICKS = 12;
	/** High Yo-Yo, lag, scissors. */
	public static final int TACTIC_KINDS = 3;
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
		double time = 0.0;
		double exhaust = 0.0;
		double tried = 0.0;
		double gun = 0.0;
		long coop = 0;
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
			coop += r.coopKills;
			if (r.neverEngaged()) never++;
			time += timeTerm(r);
			exhaust += exhaustTerm(r);
			tried += tryTerm(r);
			gun += gunTerm(r);
		}
		if (n == 0) return NO_DATA;
		double hitRate = a > 0 ? (double) h / a : 0.0;
		double survival = in > 0 ? (double) s / in : 1.0;
		double share = fight > 0 ? Math.min(1.0, (double) eng / fight) : 0.0;
		double apk = (double) a / Math.max(k, 1L);
		double nk = 0.0, nl = 0.0, nc = 0.0;
        for (AcmRoundResult r : rounds) if (r != null) {
            nk += (double) r.kills / r.perSide;
            nl += (double) r.losses / r.perSide;
            nc += (double) r.coopKills / r.perSide;
        }
        double f = W_KILL * nk / n - W_LOSS * nl / n;
		f += W_HIT * hitRate + W_SURVIVE * survival;
		f += W_ENGAGE * share;
		f -= W_DISENGAGE * Math.max(0.0, ENGAGE_MIN - share) / ENGAGE_MIN;
		f -= W_NEVER * never / (double) n;
		f -= W_AMMO * Math.min(AMMO_CAP, Math.max(0.0, apk - AMMO_FREE));
		f += time / n + exhaust / n + tried / n + gun / n;
		f += W_COOP * nc / n;
		return f;
	}

	/**
	 * Two-phase clock. Kill at t ≤ {@link #EARLY_TICKS}: +{@link #W_EARLY} (fixed). After that, a late
	 * penalty that grows to {@link #W_LATE} at {@link #FIGHT_CAP}. No kill in the first half: 0.
	 * Timeout / drag to 4 min: full late penalty. t = firstKillTick if a kill is known, else fightTicks.
	 */
	public static double timeTerm(AcmRoundResult r) {
		if (r == null) return 0.0;
		int t;
		if (r.kills > 0) {
			t = r.firstKillTick >= 0 ? r.firstKillTick : r.fightTicks;
		} else {
			t = r.fightTicks;
		}
		if (t < 0) t = 0;
		if (t <= EARLY_TICKS) {
			return r.kills > 0 ? W_EARLY : 0.0;
		}
		double span = FIGHT_CAP - EARLY_TICKS;
		double frac = Math.min(1.0, (t - EARLY_TICKS) / span);
		return -W_LATE * frac;
	}

	/** @deprecated name of {@link #timeTerm}. */
	public static double ttkTerm(AcmRoundResult r) {
		return timeTerm(r);
	}

	/** 0 unless we survived, something inbound, they fired, and we know their starting rack. */
	public static double exhaustTerm(AcmRoundResult r) {
		if (r == null || r.losses > 0 || r.inbound <= 0 || r.enemyLaunched <= 0 || r.enemyAmmo <= 0) return 0.0;
		return W_EXHAUST * Math.min(1.0, (double) r.enemyLaunched / r.enemyAmmo);
	}

	/**
	 * Distinct new cards held ≥ {@link #TRY_MIN_TICKS}. Extra ticks on the same card do not add; three cards
	 * cap at {@link #W_TRY}. Below a kill so farming scissors cannot replace winning.
	 */
	public static double tryTerm(AcmRoundResult r) {
		if (r == null) return 0.0;
		int n = 0;
		if (r.yoyoTicks >= TRY_MIN_TICKS) n++;
		if (r.lagTicks >= TRY_MIN_TICKS) n++;
		if (r.scissorsTicks >= TRY_MIN_TICKS) n++;
		return W_TRY * n / (double) TACTIC_KINDS;
	}

	/**
	 * Gun hits on the enemy, saturating at {@link #GUN_CAP}. Missing spray scores 0; a long rattle on a parked
	 * target cannot beat a kill.
	 */
	public static double gunTerm(AcmRoundResult r) {
		if (r == null || r.gunHits <= 0) return 0.0;
		return W_GUN * Math.min(1.0, r.gunHits / GUN_CAP);
	}
}
