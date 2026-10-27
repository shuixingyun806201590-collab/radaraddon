package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 同一艘 VS 船上的无人机挂架和操作站。只记已经在 tick 的方块，不扫未加载区块。
 */
public final class WingmanRackIndex {

	private static final Map<Long, ConcurrentHashMap<Long, Boolean>> RACKS = new ConcurrentHashMap<>();
	private static final Map<Long, ConcurrentHashMap<Long, Boolean>> STATIONS = new ConcurrentHashMap<>();

	private WingmanRackIndex() {}

	public static void noteRack(ServerLevel level, BlockPos pos) {
		note(RACKS, level, pos);
	}

	public static void noteStation(ServerLevel level, BlockPos pos) {
		note(STATIONS, level, pos);
	}

	public static void forgetRack(ServerLevel level, BlockPos pos) {
		forget(RACKS, level, pos);
	}

	public static void forgetStation(ServerLevel level, BlockPos pos) {
		forget(STATIONS, level, pos);
	}

	/** 关服：船 id / 坐标不能带进下一个存档 */
	public static void clearAll() {
		RACKS.clear();
		STATIONS.clear();
	}

	public static List<BlockPos> racksOnShip(ServerLevel level, long shipId) {
		return list(RACKS, level, shipId, true);
	}

	public static BlockPos stationOnShip(ServerLevel level, long shipId) {
		List<BlockPos> found = list(STATIONS, level, shipId, false);
		return found.isEmpty() ? null : found.get(0);
	}

	private static void note(Map<Long, ConcurrentHashMap<Long, Boolean>> table, ServerLevel level, BlockPos pos) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		if (ship == null) return;
		long shipId = VS2ReflectionHelper.getShipId(ship);
		if (shipId == 0L) return;
		table.computeIfAbsent(shipId, k -> new ConcurrentHashMap<>()).put(pos.asLong(), Boolean.TRUE);
	}

	private static void forget(Map<Long, ConcurrentHashMap<Long, Boolean>> table, ServerLevel level, BlockPos pos) {
		if (pos == null) return;
		long packed = pos.asLong();
		if (level != null && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
			if (ship != null) {
				long shipId = VS2ReflectionHelper.getShipId(ship);
				ConcurrentHashMap<Long, Boolean> map = table.get(shipId);
				if (map != null) {
					map.remove(packed);
					if (map.isEmpty()) table.remove(shipId, map);
				}
				return;
			}
		}
		for (ConcurrentHashMap<Long, Boolean> map : table.values()) {
			map.remove(packed);
		}
	}

	private static List<BlockPos> list(Map<Long, ConcurrentHashMap<Long, Boolean>> table, ServerLevel level,
									   long shipId, boolean rack) {
		List<BlockPos> out = new ArrayList<>();
		if (level == null || shipId == 0L) return out;
		ConcurrentHashMap<Long, Boolean> map = table.get(shipId);
		if (map == null) return out;
		for (Long packed : map.keySet()) {
			if (packed == null) continue;
			BlockPos pos = BlockPos.of(packed);
			if (!level.isLoaded(pos)) continue;
			boolean ok = rack
					? level.getBlockState(pos).getBlock() instanceof LoyalWingmanRackBlock
					: level.getBlockState(pos).getBlock() instanceof DroneStationBlock;
			if (!ok) {
				map.remove(packed);
				continue;
			}
			out.add(pos);
			if (out.size() >= DroneStationIndex.MAX_SLOTS) break;
		}
		if (map.isEmpty()) table.remove(shipId, map);
		return out;
	}
}
