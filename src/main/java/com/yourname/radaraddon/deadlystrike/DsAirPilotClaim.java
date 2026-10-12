package com.yourname.radaraddon.deadlystrike;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 一艘船同一拍只跑一个空战飞行员，避免两块脑 / 幽灵脑各打一套。
 */
public final class DsAirPilotClaim {

	private static final ConcurrentHashMap<Long, Long> TICK = new ConcurrentHashMap<>();

	private DsAirPilotClaim() {
	}

	public static boolean tryOnce(long shipId, long gameTime) {
		if (shipId <= 0L) {
			return false;
		}
		Long prev = TICK.put(shipId, gameTime);
		return prev == null || prev != gameTime;
	}
}
