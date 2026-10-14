package com.yourname.radaraddon.ai;

/** 把效用、预约和预算接在一起。不读世界。 */
public final class TacticalBrain {
	private TacticalBrain() {
	}

	public static TacticalOrder assess(String world, long ship, long tick, TacticalSample sample) {
		if (!TacticalBudget.allow(world, tick)) return TacticalUtility.current(world, ship);
		long started = System.nanoTime();
		TacticalOrder order = TacticalUtility.decide(world, ship, tick, sample);
		TacticalBudget.note(world, tick, System.nanoTime() - started);
		return order;
	}

	public static TacticalOrder assess(String world, long ship, long tick, TacticalSample sample, long elapsedNanos) {
		if (!TacticalBudget.allow(world, tick)) return TacticalUtility.current(world, ship);
		TacticalOrder order = TacticalUtility.decide(world, ship, tick, sample);
		TacticalBudget.note(world, tick, elapsedNanos);
		return order;
	}

	public static long claim(String world, long team, long ship, long target, boolean large, long tick) {
		if (target <= 0L) return 0L;
		return TargetReservations.tryReserve(world, team, target, ship, tick, large) ? target : 0L;
	}

	public static void clearAll() {
		TacticalUtility.clearAll();
		TargetReservations.clearAll();
		TeamContactTable.clearAll();
		TacticalBudget.clearAll();
		ShipBrainCursor.clearAll();
	}
}
