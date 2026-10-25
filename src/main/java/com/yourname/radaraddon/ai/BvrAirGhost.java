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
		// The ace (FV-80): TAOV's own AI flies and targets (it hunts players on foot too; ours picks VS ships only, user 10-25 "更笨了"),
		// AcePilot adds the figures, guns and afterburner, AiContraptions the control surfaces. Noted from this every-tick ai_air hook:
		// the AI manager's hasPlayersAround is not asked often enough to keep them alive. By the blueprint TAOV put on the hull now
		// (AiInfoName), not a name saved by ship id: pooled hulls come back with other blueprints on the same id.
		String blueprint = AiInfoName.of(ship);
		if (com.yourname.radaraddon.campaign.AcePilot.BLUEPRINT_NAME.equals(blueprint)) {
			com.yourname.radaraddon.campaign.AcePilot.note(sl, myId, blueprint);
			AiContraptions.ensure(sl, myId, blueprint);
		} else if (!blueprint.isEmpty()) {
			com.yourname.radaraddon.campaign.AcePilot.drop(sl, myId, ship, blueprint);
			AiContraptions.strip(sl, myId, blueprint);
		}
		boolean run = shouldRun(sl, pos, myId, gt);
		AiGunWhy.note(sl, myId, ship, blueprint, run ? "the fighter AI (ai_air hook)" : "TAOV or its own brain block");
		if (!run) return;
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
		// The "-2" side hunts the ace (user 10-25 "本来就是让 FV80 打 noxes2"): a gun-only noxes2 has no racks, so TAOV flew it, and TAOV
		// leaves AIs of its own team alone; with an ace within ACE_HUNT our fighter AI flies it (it picks DsNoxesSpar rivals first).
		boolean hunter = !scan.brain && !scan.gear && aceRival(sl, myId)
				&& com.yourname.radaraddon.campaign.AcePilot.aceNear(sl, VS2ReflectionHelper.getShipPos(VS2ReflectionHelper.getShipManagingPos(sl, pos)), ACE_HUNT);
		if (scan.brain || !scan.gear && !hunter) {
			removePilot(myId, sl);
			WORLDS.put(myId, sl);
			FIT_AT.put(myId, gt);
			FIT.put(myId, FIT_SKIP);
			return false;
		}
		FIT.put(myId, FIT_RUN);
		return true;
	}

	static final double ACE_HUNT = 2000;

	private static boolean aceRival(ServerLevel sl, long myId) {
		String me = com.yourname.radaraddon.deadlystrike.DsNoxesSpar.label(sl, myId);
		return com.yourname.radaraddon.deadlystrike.DsNoxesSpar.rivals(me, com.yourname.radaraddon.campaign.AcePilot.BLUEPRINT_NAME);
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
