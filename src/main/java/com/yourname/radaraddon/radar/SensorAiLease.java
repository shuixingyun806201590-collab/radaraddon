package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.ai.distant.CombatRetention;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.concurrent.ConcurrentHashMap;

/**
 * AI 船扫描租约：TTL 内让远距传感器继续跑。不进存档、不进网络。
 * 顶层类，禁止做成内部类型。
 */
public final class SensorAiLease {

	public static final int TTL = 100;

	private static final ConcurrentHashMap<Long, Long> UNTIL = new ConcurrentHashMap<>();

	private SensorAiLease() {
	}

	public static void grant(long shipId, long now) {
		if (shipId <= 0L) {
			return;
		}
		UNTIL.put(shipId, now + TTL);
	}

	public static boolean active(long shipId, long now) {
		if (shipId <= 0L) {
			return false;
		}
		Long until = UNTIL.get(shipId);
		if (until == null) {
			return false;
		}
		if (until <= now) {
			UNTIL.remove(shipId, until);
			return false;
		}
		return true;
	}

	public static void release(long shipId) {
		if (shipId <= 0L) {
			return;
		}
		UNTIL.remove(shipId);
	}

	public static boolean coversPos(ServerLevel sl, BlockPos pos) {
		if (sl == null || pos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		if (ship == null) {
			return false;
		}
		long id = VS2ReflectionHelper.getShipId(ship);
		return active(id, sl.getGameTime()) || CombatRetention.active(sl, id);
	}
}
