package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;

import java.util.concurrent.ConcurrentHashMap;

/** Server-side edit generation for a console. Not stored in the block, so it does not fight the V2 envelope. */
public final class DsHostGeneration {

	private static final ConcurrentHashMap<String, Integer> GEN = new ConcurrentHashMap<>();

	private DsHostGeneration() {}

	public static int current(String dimension, long shipId, BlockPos pos) {
		Integer value = GEN.get(key(dimension, shipId, pos));
		return value == null ? 0 : value;
	}

	public static int bump(String dimension, long shipId, BlockPos pos) {
		String id = key(dimension, shipId, pos);
		return GEN.merge(id, 1, Integer::sum);
	}

	private static String key(String dimension, long shipId, BlockPos pos) {
		int x = pos == null ? 0 : pos.getX();
		int y = pos == null ? 0 : pos.getY();
		int z = pos == null ? 0 : pos.getZ();
		return (dimension == null ? "" : dimension) + "|" + shipId + "|" + x + "," + y + "," + z;
	}
}
