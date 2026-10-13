package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.deadlystrike.DsAirPilotClaim;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 蓝图飞机经常没带脑方块。从 TAOV {@code ai_air} tick 挂上同一套空战脑。
 * 顶层类，勿写内部 record。
 */
public final class BvrAirGhost {

	private static final ConcurrentHashMap<Long, FighterAirPilot> PILOTS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, ServerLevel> WORLDS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> LAST_TICK = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> FIT_AT = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Byte> FIT = new ConcurrentHashMap<>();
	private static final int FIT_TTL = 40;
	private static final byte FIT_SKIP = 0;
	private static final byte FIT_RUN = 1;

	private BvrAirGhost() {}

	public static boolean isPiloted(long shipId) {
		return shipId > 0L && PILOTS.containsKey(shipId);
	}

	public static void tickFromAiBase(Object beObj) {
		if (!(beObj instanceof BlockEntity be)) return;
		if (!(be.getLevel() instanceof ServerLevel sl)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (!isAirClass(be)) return;
		BlockPos pos = be.getBlockPos();
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		if (ship == null) return;
		long myId = VS2ReflectionHelper.getShipId(ship);
		if (myId == 0L) return;
		ServerLevel previous = WORLDS.get(myId);
		if (previous != null && previous != sl) removePilot(myId, previous);
		long gt = sl.getGameTime();
		WORLDS.put(myId, sl);
		if (!shouldRun(sl, pos, myId, gt)) return;
		if (!DsAirPilotClaim.tryOnce(myId, gt)) return;
		LAST_TICK.put(myId, gt);
		FighterAirPilot pilot = PILOTS.computeIfAbsent(myId, k -> new FighterAirPilot());
		WORLDS.put(myId, sl);
		pilot.tick(sl, pos, ship, myId);
		if ((gt & 255L) == 0L) prune(sl);
	}

	private static boolean shouldRun(ServerLevel sl, BlockPos pos, long myId, long gt) {
		Long at = FIT_AT.get(myId);
		if (at != null && gt - at < FIT_TTL) {
			Byte f = FIT.get(myId);
			return f != null && f == FIT_RUN;
		}
		BvrAirFitScan scan = BvrAirFitScan.scan(sl, pos);
		FIT_AT.put(myId, gt);
		if (scan.brain || !scan.gear) {
			removePilot(myId, sl);
			WORLDS.put(myId, sl);
			FIT_AT.put(myId, gt);
			FIT.put(myId, FIT_SKIP);
			return false;
		}
		FIT.put(myId, FIT_RUN);
		return true;
	}

	private static boolean isAirClass(Object be) {
		if (be == null) return false;
		String n = be.getClass().getName();
		return n.contains(".ai_air.") || n.contains(".experimental_ai.AiAir");
	}

	public static void prune(ServerLevel sl) {
		Iterator<Map.Entry<Long, FighterAirPilot>> it = PILOTS.entrySet().iterator();
		while (it.hasNext()) {
			long id = it.next().getKey();
			Long last = LAST_TICK.get(id);
			if (WORLDS.get(id) == sl && (VS2ReflectionHelper.getLoadedShipById(sl, id) == null
					|| last == null || sl.getGameTime() - last > FIT_TTL)) {
				removePilot(id, sl);
			}
		}
	}

	private static void removePilot(long id, ServerLevel level) {
		FighterAirPilot pilot = PILOTS.remove(id);
		if (pilot != null) pilot.onRemoved(level, null);
		WORLDS.remove(id);
		LAST_TICK.remove(id);
		FIT_AT.remove(id);
		FIT.remove(id);
	}

	public static void closeWorld(ServerLevel level) {
		for (long id : WORLDS.keySet()) if (WORLDS.get(id) == level) removePilot(id, level);
	}

	public static void closeAll() {
		for (long id : WORLDS.keySet()) removePilot(id, WORLDS.get(id));
	}
}
