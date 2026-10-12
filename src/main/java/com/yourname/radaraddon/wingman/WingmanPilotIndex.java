package com.yourname.radaraddon.wingman;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 玩家正在用哪座站操作哪架僚机（开火 / EO）。顶层类。
 */
public final class WingmanPilotIndex {

	private static final Map<UUID, BlockPos> STATION = new ConcurrentHashMap<>();
	private static final Map<UUID, UUID> WINGMAN = new ConcurrentHashMap<>();
	private static final Map<UUID, BlockPos> LOCAL_POD = new ConcurrentHashMap<>();

	private WingmanPilotIndex() {}

	public static void openStation(UUID player, BlockPos station, @Nullable UUID wingman) {
		if (player == null || station == null) return;
		STATION.put(player, station.immutable());
		if (wingman != null) WINGMAN.put(player, wingman);
		else WINGMAN.remove(player);
	}

	public static void enterEo(UUID player, BlockPos station, UUID wingman, BlockPos localPod) {
		openStation(player, station, wingman);
		if (localPod != null) LOCAL_POD.put(player, localPod.immutable());
	}

	public static void exitEo(UUID player) {
		if (player == null) return;
		LOCAL_POD.remove(player);
	}

	public static void clear(UUID player) {
		if (player == null) return;
		STATION.remove(player);
		WINGMAN.remove(player);
		LOCAL_POD.remove(player);
	}

	@Nullable
	public static BlockPos stationOf(UUID player) {
		return player == null ? null : STATION.get(player);
	}

	@Nullable
	public static UUID wingmanOf(UUID player) {
		return player == null ? null : WINGMAN.get(player);
	}

	@Nullable
	public static BlockPos localPodOf(UUID player) {
		return player == null ? null : LOCAL_POD.get(player);
	}
}
