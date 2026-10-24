package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.DsMountedGuns;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;

import java.util.HashSet;
import java.util.Set;

/**
 * Gun rounds on a hull for the fighter AI's nose gun, filling a TAOV AI fighter's empty boxes first (user 10-25 "noxes 也不打机炮"):
 * a /cai-spawned or pooled hull comes with its gun boxes empty, since TAOV counts its own virtual rounds and the nose gun fires real
 * ones; the campaign gunships had the same (fdaf6c45). Only hulls TAOV's AI network names (AiInfoName); players' ships are left as
 * they are. Top-level class.
 */
public final class AiGunStock {
	private AiGunStock() {}

	static final int MIN = 16;
	private static final Set<Long> LOGGED = new HashSet<>();

	/** DsMountedGuns.ammunition after topping an empty TAOV AI hull up to MIN; -1 with no gun stations. */
	public static int rounds(ServerLevel level, Object ship) {
		int rounds = DsMountedGuns.ammunition(level, ship);
		if (rounds != 0 || level == null) return rounds;
		String blueprint = AiInfoName.of(ship);
		if (blueprint.isEmpty() || DsMountedGuns.stock(level, ship, MIN) <= 0) return rounds;
		rounds = DsMountedGuns.ammunition(level, ship);
		long id = VS2ReflectionHelper.getShipId(ship);
		if (LOGGED.size() > 256) LOGGED.clear();
		if (LOGGED.add(id)) RadarAddonMod.LOGGER.info("AI fighter nose gun: empty magazines on ship {} ({}) stocked, {} rounds now", id, blueprint, rounds);
		return rounds;
	}
}
