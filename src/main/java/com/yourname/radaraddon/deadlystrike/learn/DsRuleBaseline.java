package com.yourname.radaraddon.deadlystrike.learn;

/**
 * Fixed-seed rule baseline for one fighter. Not a trained model and not wired into the pilot.
 * The same picture always returns the same action.
 */
public final class DsRuleBaseline {

	public static final int SCHEMA = 1;
	/** One stored decision per ship, tick, and generation. Enforced by {@link DsRuleSchedule}. */
	public static final int DECISIONS_PER_TICK = 1;
	public static final int SCRIPT_SEED = 1;

	private DsRuleBaseline() {}

	public static DsRuleAction choose(boolean lost, boolean threatened, boolean closing, boolean gunReady,
			boolean aligned, boolean ammo, double range) {
		if (lost) {
			return DsRuleAction.SWITCH_TARGET;
		}
		if (!usableRange(range)) {
			return DsRuleAction.CONTINUE;
		}
		if (threatened && range < 250.0) {
			return DsRuleAction.BREAK_OFF;
		}
		if (threatened && !closing) {
			return DsRuleAction.REFORM;
		}
		if (gunReady && ammo && range <= 400.0) {
			return aligned ? DsRuleAction.GUN : DsRuleAction.HOLD_FIRE;
		}
		return DsRuleAction.CONTINUE;
	}

	static boolean usableRange(double range) {
		return Double.isFinite(range) && range >= 0.0;
	}

	/** Eight pictures. Seed is accepted so the fixture stays pinned; the rules do not roll dice. */
	public static DsRuleAction script(int seed, int step) {
		if (seed != SCRIPT_SEED) {
			throw new IllegalArgumentException("seed");
		}
		return switch (step) {
			case 0 -> choose(false, false, true, false, false, true, 1200.0);
			case 1 -> choose(false, false, true, true, false, true, 300.0);
			case 2 -> choose(false, false, true, true, true, true, 300.0);
			case 3 -> choose(false, true, true, true, true, true, 180.0);
			case 4 -> choose(false, true, false, false, false, true, 800.0);
			case 5 -> choose(true, false, false, true, true, true, 300.0);
			case 6 -> choose(false, false, true, true, true, false, 200.0);
			case 7 -> choose(false, false, false, false, false, true, 1500.0);
			default -> throw new IllegalArgumentException("step");
		};
	}
}
