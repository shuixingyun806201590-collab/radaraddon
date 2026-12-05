package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.distant.CombatRetention;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.combat.ShipDamageLedger;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

/** 游戏侧只负责取出世界、队伍和船的大小，判断都在纯逻辑里。 */
public final class TacticalWing {
	private TacticalWing() {
	}

	public static String world(ServerLevel level) {
		if (level == null) return "level";
		try {
			return level.dimension().location().toString();
		} catch (Throwable t) {
			return "level-" + System.identityHashCode(level);
		}
	}

	public static long team(ServerLevel level, long shipId) {
		if (shipId <= 0L) return 0L;
		try {
			if (ArenaTeamRegistry.isActive()) {
				ArenaSide side = ArenaTeamRegistry.resolveShipSide(shipId, null);
				if (side == ArenaSide.BLUE) return 1L;
				if (side == ArenaSide.RED) return 2L;
			}
		} catch (Throwable ignored) {
		}
		try {
			int iff = IffRegistry.get(level, shipId);
			if (iff != 0) return iff;
		} catch (Throwable ignored) {
		}
		return shipId;
	}

	public static TacticalOrder assess(ServerLevel level, long shipId, int ammo, double range) {
		if (level == null || shipId <= 0L) return TacticalOrder.CONTINUE;
		long tick = time(level);
		double safeRange = range < 0.0 ? 0.0 : range;
		String world = world(level);
		double ratio = ShipDamageLedger.damageRatio(world, shipId, tick);
		double recent = ShipDamageLedger.recentMass(world, shipId, tick);
		boolean urgent = ammo <= TacticalConfig.DISENGAGE_ENTER_AMMO || recent > 0.0
				|| (range >= 0.0 && range <= BvrRadarGate.SCAN_RANGE);
		if (!CombatRetention.assessWing(level, shipId, urgent, tick)) return TacticalUtility.current(world, shipId);
		TacticalSample sample = new TacticalSample(ratio, ammo, 1.0, safeRange, 0.0, recent, friends(level, shipId));
		return TacticalBrain.assess(world, shipId, tick, sample);
	}

	public static long claim(ServerLevel level, long shipId, long targetId) {
		if (level == null || shipId <= 0L || targetId <= 0L) return 0L;
		return TacticalBrain.claim(world(level), team(level, shipId), shipId, targetId, large(level, targetId), time(level));
	}

	public static void release(ServerLevel level, long shipId) {
		if (level == null) return;
		TargetReservations.releaseShip(world(level), shipId);
	}

	public static void clearWorld(ServerLevel level) {
		String world = world(level);
		TacticalUtility.clearWorld(world);
		TargetReservations.clearWorld(world);
		TeamContactTable.clearWorld(world);
		TacticalBudget.clearWorld(world);
		ShipBrainCursor.clearWorld(world);
	}

	public static void clearAll() {
		TacticalBrain.clearAll();
	}

	private static long time(ServerLevel level) {
		try {
			return level.getGameTime();
		} catch (Throwable t) {
			return 0L;
		}
	}

	private static int friends(ServerLevel level, long shipId) {
		long team = team(level, shipId);
		int count = 0;
		try {
			for (VsShipCache.CachedShip ship : VsShipCache.all(level)) {
				if (ship == null || ship.id() <= 0L || ship.id() == shipId) continue;
				if (team(level, ship.id()) == team) count++;
			}
		} catch (Throwable ignored) {
			return 0;
		}
		return count;
	}

	private static boolean large(ServerLevel level, long shipId) {
		try {
			Object ship = VS2ReflectionHelper.getShipById(level, shipId);
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null) return false;
			double span = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
			return span >= TacticalConfig.LARGE_SPAN;
		} catch (Throwable t) {
			return false;
		}
	}
}
