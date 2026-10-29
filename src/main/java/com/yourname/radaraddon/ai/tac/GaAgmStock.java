package com.yourname.radaraddon.ai.tac;

/**
 * The ground-attack AI's virtual AGM rounds (JH-2, user 10-29: "脱离/盘旋时按时间逐发补回（建议每 20 s 补 1 发，可配置），不做成无限"):
 * ROUNDS at most; while the aircraft is out of a pass (EGRESS or ORBIT) one round comes back every
 * {@link #every} s (`/radar_ai strike agm_refill <s>`, server-wide, back to DEFAULT_EVERY on server stop). The clock runs only while
 * refilling and keeps its part-second through a pass. Before: a full reload only after GaPilot.REFILL_IDLE (30) s with no target, so an
 * aircraft that kept attacking never got one back. Pure (no Minecraft types), top-level.
 */
public final class GaAgmStock {
	public static final int ROUNDS = 8;
	public static final double DEFAULT_EVERY = 20, MIN_EVERY = 1, MAX_EVERY = 3600;
	/** Seconds a round, for every GA aircraft (GaCommands). */
	private static double every = DEFAULT_EVERY;

	public int rounds = ROUNDS;
	/** Seconds refilled toward the next round. */
	public double clock;

	public static double every() {
		return every;
	}

	/** false when out of [MIN_EVERY, MAX_EVERY] (unchanged). */
	public static boolean setEvery(double s) {
		if (!Double.isFinite(s) || s < MIN_EVERY || s > MAX_EVERY) return false;
		every = s;
		return true;
	}

	static void reset() {
		every = DEFAULT_EVERY;
	}

	/** Phases a round comes back in: off the pass (not DIVE / LOFT / UTURN / TOSS, nor approach, patrol, dodging or pulling up). */
	public static boolean refills(GaMode phase) {
		return phase == GaMode.EGRESS || phase == GaMode.ORBIT;
	}

	/** A safety/formation override must not reload under the previous attack phase. */
	public boolean tick(GaMode phase, GaMode actual, double dt) {
		return phase == actual && tick(actual, dt);
	}

	/** One tick of dt s in {@code phase}; true when a round came back. */
	public boolean tick(GaMode phase, double dt) {
		if (rounds >= ROUNDS) {
			rounds = ROUNDS;
			clock = 0;
			return false;
		}
		if (!refills(phase) || !Double.isFinite(dt) || dt <= 0) return false;
		clock += dt;
		if (clock + 1e-9 < every) return false;
		clock -= every;
		rounds++;
		if (rounds >= ROUNDS) clock = 0;
		return true;
	}

	/** One round fired (false when there was none). */
	public boolean take() {
		if (rounds <= 0) return false;
		rounds--;
		return true;
	}
}
