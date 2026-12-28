package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.IffShipDevices;
import com.yourname.radaraddon.block.entity.GroundEwBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * IFF-1: the IFF code of a place. On a VS hull it is the hull's IffRegistry code. On the ground (IffRegistry is keyed by hull only)
 * it is the code of the nearest IFF-capable device block (search / tracking / airborne radar, CIWS, tactical radio, ground EW) within
 * {@link #AREA_R} blocks that has a non-zero code: a ground ECS console, APS, CIWS or launcher takes the code its own radar site was
 * bound to. Only a fixed EW mast may cover a wider pad. Exact position keys avoid leaking a nearby station's
 * code across a cell boundary. Loaded block entities only, never generate a chunk for IFF.
 * Server thread. Top-level class.
 */
public final class StationIff {
	public static final int AREA_R = 32;
	static final long CACHE_TICKS = 20;
	static final int EW_R = 64;
	private static long nextMissLog;
	private static final Map<ResourceKey<Level>, Map<Long, long[]>> CACHE = new ConcurrentHashMap<>();

	private StationIff() {
	}

	/** The code at a position: the hull's code on a hull, else the ground area code. 0 = none. */
	public static int at(ServerLevel level, BlockPos pos) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 0;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		if (ship != null) {
			long id = VS2ReflectionHelper.getShipId(ship);
			return id == 0L ? 0 : IffRegistry.get(level, id);
		}
		return area(level, pos);
	}

	/** The ground area code (nearest non-zero device, EW up to EW_R), cached. 0 = none. */
	public static int area(ServerLevel level, BlockPos pos) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 0;
		long now = level.getGameTime();
		long cell = pos.asLong();
		Map<Long, long[]> map = CACHE.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
		long[] hit = map.get(cell);
		if (hit != null && now - hit[0] >= 0 && now - hit[0] < CACHE_TICKS) return (int) hit[1];
		int code = scan(level, pos);
		if (map.size() > 4096) map.clear();
		map.put(cell, new long[]{now, code});
		return code;
	}

	private static int scan(ServerLevel level, BlockPos pos) {
		int best = 0, missing = 0, uncoded = 0;
		double bestD = Double.POSITIVE_INFINITY;
		int cx0 = (pos.getX() - EW_R) >> 4, cx1 = (pos.getX() + EW_R) >> 4;
		int cz0 = (pos.getZ() - EW_R) >> 4, cz1 = (pos.getZ() + EW_R) >> 4;
		for (int cx = cx0; cx <= cx1; cx++) {
			for (int cz = cz0; cz <= cz1; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) { missing++; continue; }
				// Server thread, read-only. Do not copy every chunk's block entity list on each miss.
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be == null || be.isRemoved()) continue;
					double d = be.getBlockPos().distSqr(pos);
					if (d >= bestD || !covers(d, be instanceof GroundEwBlockEntity)) continue;
					int code = codeOf(be);
					if (code <= 0) { if (code == 0) uncoded++; continue; }
					bestD = d;
					best = code;
				}
			}
		}
		long now = level.getGameTime();
		if (best == 0 && (now >= nextMissLog || now < nextMissLog - 200)) {
			nextMissLog = now + 200;
			com.yourname.radaraddon.RadarAddonMod.LOGGER.debug(
					"[IFF] areaCode=0 dim={} pos={} reason={} radius={} ewRadius={} unsetDevices={} unloadedChunks={}",
					level.dimension().location(), pos, uncoded > 0 ? "no_nonzero_code" : "no_device_in_loaded_range",
					AREA_R, EW_R, uncoded, missing);
		}
		return best;
	}

	static boolean covers(double squared, boolean groundEw) {
		int radius = groundEw ? EW_R : AREA_R;
		return squared <= radius * radius;
	}

	private static int codeOf(BlockEntity be) {
		if (be instanceof GroundEwBlockEntity ew) return ew.iffCode();
		return IffShipDevices.codeOf(be);
	}

	public static void clearDimension(ResourceKey<Level> dim) {
		if (dim != null) CACHE.remove(dim);
	}
}
