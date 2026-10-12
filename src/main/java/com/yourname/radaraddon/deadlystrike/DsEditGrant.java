package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 程序库远程打开编辑的短时授权。顶层类，禁止做成内部 record。
 */
public final class DsEditGrant {

	private static final long TTL_MS = 5L * 60L * 1000L;
	private static final ConcurrentHashMap<UUID, Long> UNTIL = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<UUID, BlockPos> POS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<UUID, Long> SHIP = new ConcurrentHashMap<>();

	private DsEditGrant() {
	}

	public static void remember(UUID id, BlockPos pos, long shipId) {
		if (id == null || pos == null) {
			return;
		}
		UNTIL.put(id, System.currentTimeMillis() + TTL_MS);
		POS.put(id, pos.immutable());
		if (shipId > 0L) {
			SHIP.put(id, shipId);
		}
	}

	public static boolean allowed(UUID id, BlockPos pos) {
		if (id == null || pos == null) {
			return false;
		}
		Long until = UNTIL.get(id);
		if (until == null || until < System.currentTimeMillis()) {
			forget(id);
			return false;
		}
		BlockPos granted = POS.get(id);
		return granted != null && granted.equals(pos);
	}

	public static void forget(UUID id) {
		if (id == null) {
			return;
		}
		UNTIL.remove(id);
		POS.remove(id);
		SHIP.remove(id);
	}
}
