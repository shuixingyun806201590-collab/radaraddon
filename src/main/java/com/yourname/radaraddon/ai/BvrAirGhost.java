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
		long gt = sl.getGameTime();
		if (!shouldRun(sl, pos, myId, gt)) return;
		if (!DsAirPilotClaim.tryOnce(myId, gt)) return;
		LAST_TICK.put(myId, gt);
		FighterAirPilot pilot = PILOTS.computeIfAbsent(myId, k -> new FighterAirPilot());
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
			FIT.put(myId, FIT_SKIP);
			PILOTS.remove(myId);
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
	private static void prune(ServerLevel sl) {
		Iterator<Map.Entry<Long, Long>> it = FIT_AT.entrySet().iterator();
		while (it.hasNext()) {
			long id = it.next().getKey();
			if (VS2ReflectionHelper.getShipById(sl, id) == null) {
				it.remove();
				PILOTS.remove(id);
				LAST_TICK.remove(id);
				FIT.remove(id);
			}
		}
	}

	public static void clearAll() {
		PILOTS.clear();
		LAST_TICK.clear();
		FIT_AT.clear();
		FIT.clear();
	}
}
