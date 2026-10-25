package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.DsMountedGuns;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.Map;

/**
 * Guns of every TAOV AI aircraft (user 10-25 "noxes2 也没使用机炮"; the 10-25 log had no nose-gun line, so the hull was likely flown by
 * TAOV, whose ai_weapon fires real rounds from the gun boxes too): every CHECK ticks per hull the boxes are filled when empty
 * (AiGunStock), and every LOG ticks one line says who flies it, how many gun stations it has, the rounds in them and why the last gun
 * asked to fire did not. Called from BvrAirGhost (every ai_air tick). Top-level class.
 */
public final class AiGunWhy {
	private AiGunWhy() {}

	static final long CHECK = 200, LOG = 600;
	private static final Map<Long, Long> NEXT = new HashMap<>(), LOGGED = new HashMap<>();

	public static void note(ServerLevel level, long sid, Object ship, String blueprint, String pilot) {
		if (level == null || sid <= 0 || blueprint == null || blueprint.isEmpty()) return;
		long now = level.getGameTime();
		Long next = NEXT.get(sid);
		if (next != null && now < next && next - now <= CHECK) return;
		if (NEXT.size() > 256) NEXT.clear();
		NEXT.put(sid, now + CHECK);
		int rounds = AiGunStock.rounds(level, ship);
		Long last = LOGGED.get(sid);
		if (last != null && now - last < LOG && now >= last) return;
		if (LOGGED.size() > 256) LOGGED.clear();
		LOGGED.put(sid, now);
		RadarAddonMod.LOGGER.info("AI fighter guns: ship {} ({}) flown by {}, gun stations {}, rounds {}, last miss '{}'",
				sid, blueprint, pilot, DsMountedGuns.guns(level, ship), rounds, DsMountedGuns.lastMiss);
	}
}
