package com.yourname.radaraddon.ai;

import java.util.HashMap;

/** 进入和退出阈值不同，选定后至少保持 {@link TacticalConfig#HOLD_TICKS}。 */
public final class TacticalUtility {
	private static final HashMap<String, HashMap<Long, Hold>> WORLDS = new HashMap<>();

	private TacticalUtility() {
	}

	public static TacticalOrder decide(String world, long ship, long tick, TacticalSample sample) {
		if (world == null || ship <= 0L || sample == null) return TacticalOrder.CONTINUE;
		Hold hold = hold(world, ship);
		if (hold.order == TacticalOrder.DISENGAGE) {
			if (tick - hold.since < TacticalConfig.HOLD_TICKS) return TacticalOrder.DISENGAGE;
			if (!exitDisengage(sample)) return TacticalOrder.DISENGAGE;
		} else if (hold.order != null && tick - hold.since < TacticalConfig.HOLD_TICKS) {
			return hold.order;
		}
		TacticalOrder next = score(sample);
		if (hold.order != next) hold.since = tick;
		hold.order = next;
		return next;
	}

	public static TacticalOrder current(String world, long ship) {
		if (world == null || ship <= 0L) return TacticalOrder.CONTINUE;
		HashMap<Long, Hold> ships = WORLDS.get(world);
		if (ships == null) return TacticalOrder.CONTINUE;
		Hold hold = ships.get(ship);
		return hold == null || hold.order == null ? TacticalOrder.CONTINUE : hold.order;
	}

	public static void clearShip(String world, long ship) {
		if (world == null) return;
		HashMap<Long, Hold> ships = WORLDS.get(world);
		if (ships != null) ships.remove(ship);
	}

	public static void clearWorld(String world) {
		if (world != null) WORLDS.remove(world);
	}

	public static void clearAll() {
		WORLDS.clear();
	}

	private static TacticalOrder score(TacticalSample sample) {
		if (sample.damageRatio >= TacticalConfig.DISENGAGE_ENTER_DAMAGE
				|| sample.ammo <= TacticalConfig.DISENGAGE_ENTER_AMMO
				|| sample.recentDamage >= TacticalConfig.ENTER_RECENT) {
			return TacticalOrder.DISENGAGE;
		}
		if (sample.friends <= 0 && sample.damageRatio >= TacticalConfig.REGROUP_ENTER_DAMAGE) {
			return TacticalOrder.REGROUP;
		}
		return TacticalOrder.CONTINUE;
	}

	private static boolean exitDisengage(TacticalSample sample) {
		return sample.damageRatio < TacticalConfig.DISENGAGE_EXIT_DAMAGE
				&& sample.ammo >= TacticalConfig.DISENGAGE_EXIT_AMMO
				&& sample.recentDamage < TacticalConfig.EXIT_RECENT;
	}

	private static Hold hold(String world, long ship) {
		HashMap<Long, Hold> ships = WORLDS.get(world);
		if (ships == null) {
			ships = new HashMap<>();
			WORLDS.put(world, ships);
		}
		Hold hold = ships.get(ship);
		if (hold == null) {
			hold = new Hold();
			ships.put(ship, hold);
		}
		return hold;
	}

	private static final class Hold {
		private TacticalOrder order;
		private long since = Long.MIN_VALUE;
	}
}
