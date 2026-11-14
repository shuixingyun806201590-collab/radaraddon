package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.ParachuteShape;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PC-6, client: who is in a landing roll and since when (game time) - started by a round canopy's touchdown
 * (ParachuteEntity, through DistExecutor), drawn by LandingRollRender from ParachuteShape.landingRoll. Plain java.util
 * state; cleared on logout. Top-level class.
 */
public final class LandingRoll {
	private LandingRoll() {}

	private static final Map<UUID, Long> START = new HashMap<>();

	public static void start(UUID id, long gameTime) {
		START.put(id, gameTime);
	}

	/** Ticks into {@code id}'s roll at this frame, or -1 (none, or over - then forgotten). */
	public static double ticks(UUID id, long gameTime, float pt) {
		Long s = START.get(id);
		if (s == null) {
			return -1.0;
		}
		double t = gameTime - s + pt;
		if (t >= ParachuteShape.ROLL_TICKS || t < -2.0) {
			START.remove(id);
			return -1.0;
		}
		return Math.max(0.0, t);
	}

	public static void clear() {
		START.clear();
	}
}
