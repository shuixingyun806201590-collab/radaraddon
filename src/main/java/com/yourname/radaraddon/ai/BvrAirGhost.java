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
		if (myId == 0L || com.yourname.radaraddon.campaign.CampaignFlightRuntime.schedules(sl, myId)) return;
		driveCampaign(sl, pos, ship, myId);
	}

	public static boolean drivenNow(ServerLevel level,long id) {
		return WORLDS.get(id)==level && LAST_TICK.getOrDefault(id,Long.MIN_VALUE)==level.getGameTime();
	}

	public static void detachCampaign(ServerLevel level, long id) {
		if (WORLDS.get(id) == level) removePilot(id, level);
	}

	/** Same fit, ownership and once-per-tick gates for campaign and ordinary craft. */
	public static void driveCampaign(ServerLevel sl, BlockPos pos, Object ship, long myId) {
		ServerLevel previous = WORLDS.get(myId);
		if (previous != null && previous != sl) removePilot(myId, previous);
		long gt = sl.getGameTime();
		WORLDS.put(myId, sl);
		// The ace (FV-80) only: AcePilot adds its figures, AiContraptions its control surfaces. Recognised by the blueprint TAOV carries
		// on the hull now (AiInfoName); every other hull goes on exactly as before.
		String blueprint = AiInfoName.of(ship);
		if (com.yourname.radaraddon.campaign.AcePilot.BLUEPRINT_NAME.equals(blueprint)) {
			com.yourname.radaraddon.campaign.AcePilot.note(sl, myId, blueprint);
			AiContraptions.ensure(sl, myId, blueprint);
		}
		if (!shouldRun(sl, pos, myId, gt)) return;
		if (!DsAirPilotClaim.tryOnce(myId, gt)) return;
		LAST_TICK.put(myId, gt);
		com.yourname.radaraddon.deadlystrike.DsRtbWhy.seen(sl, myId);
		FighterAirPilot pilot = PILOTS.computeIfAbsent(myId, k -> new FighterAirPilot());
		WORLDS.put(myId, sl);
		pilot.tick(sl, pos, ship, myId);
		if ((gt & 255L) == 0L) prune(sl);
	}

	private static boolean shouldRun(ServerLevel sl, BlockPos pos, long myId, long gt) {
		Long at = FIT_AT.get(myId);
		// gt < at：换存档后 gameTime 变小，旧缓存不能永久有效
		if (at != null && gt >= at && gt - at < FIT_TTL) {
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

	/** FIT_AT 覆盖所有扫过的船（含 SKIP，那些不在 PILOTS 里） */
	public static void prune(ServerLevel sl) {
		Iterator<Map.Entry<Long, Long>> it = FIT_AT.entrySet().iterator();
		while (it.hasNext()) {
			long id = it.next().getKey();
			if (WORLDS.get(id) != null && WORLDS.get(id) != sl) continue;
			Long last = LAST_TICK.get(id);
			boolean gone = VS2ReflectionHelper.getLoadedShipById(sl, id) == null
					&& VS2ReflectionHelper.getShipById(sl, id) == null;
			boolean stale = last == null || sl.getGameTime() - last > FIT_TTL;
			if (gone || stale) {
				it.remove();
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

	public static void clearAll() {
		closeAll();
		PILOTS.clear();
		LAST_TICK.clear();
		FIT_AT.clear();
		FIT.clear();
		WORLDS.clear();
	}
}
