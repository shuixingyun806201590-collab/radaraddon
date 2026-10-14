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
	private static final ConcurrentHashMap<UUID, String> DIM = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<UUID, Integer> GEN = new ConcurrentHashMap<>();

	private DsEditGrant() {
	}

	public static void remember(UUID id, BlockPos pos, long shipId) {
		remember(id, pos, shipId, "", Integer.MIN_VALUE);
	}

	public static void remember(UUID id, BlockPos pos, long shipId, String dimension, int hostGeneration) {
		if (id == null || pos == null) {
			return;
		}
		UNTIL.put(id, System.currentTimeMillis() + TTL_MS);
		POS.put(id, pos.immutable());
		if (shipId > 0L) {
			SHIP.put(id, shipId);
		} else {
			SHIP.remove(id);
		}
		if (dimension != null && !dimension.isBlank()) {
			DIM.put(id, dimension);
		} else {
			DIM.remove(id);
		}
		if (hostGeneration != Integer.MIN_VALUE) {
			GEN.put(id, hostGeneration);
		} else {
			GEN.remove(id);
		}
	}

	public static boolean matches(UUID id, BlockPos pos, long shipId, String dimension, int hostGeneration) {
		if (!allowed(id, pos)) {
			return false;
		}
		Long ship = SHIP.get(id);
		if (ship != null && ship > 0L && ship != shipId) {
			return false;
		}
		String dim = DIM.get(id);
		if (dim != null && !dim.isBlank() && (dimension == null || !dim.equals(dimension))) {
			return false;
		}
		Integer gen = GEN.get(id);
		return gen == null || gen == hostGeneration;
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
		DIM.remove(id);
		GEN.remove(id);
	}
}
