package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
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
		return shipId;
	}

	public static TacticalOrder assess(ServerLevel level, long shipId, int ammo, double range) {
		if (level == null || shipId <= 0L) return TacticalOrder.CONTINUE;
		long tick = time(level);
		double safeRange = range < 0.0 ? 0.0 : range;
		TacticalSample sample = new TacticalSample(0.0, ammo, 1.0, safeRange, 0.0, 0.0, 1);
		long started = System.nanoTime();
		return TacticalBrain.assess(world(level), shipId, tick, sample, System.nanoTime() - started);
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
