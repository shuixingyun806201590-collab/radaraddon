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

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * IFF-1: the IFF code of a place. On a VS hull it is the hull's IffRegistry code. On the ground (IffRegistry is keyed by hull only)
 * it is the code of the nearest IFF-capable device block (search / tracking / airborne radar, CIWS, tactical radio, ground EW) within
 * {@link #AREA_R} blocks that has a non-zero code: a ground ECS console, APS, CIWS or launcher takes the code its own radar site was
 * bound to. Reads only block entities already present in loaded chunks; cached per 8-block cell for {@link #CACHE_TICKS}.
 * Server thread. Top-level class.
 */
public final class StationIff {
	public static final int AREA_R = 32;
	static final long CACHE_TICKS = 100;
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

	/** The ground area code (nearest non-zero device code within AREA_R), cached. 0 = none. */
	public static int area(ServerLevel level, BlockPos pos) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 0;
		long now = level.getGameTime();
		long cell = BlockPos.asLong(pos.getX() >> 3, pos.getY() >> 3, pos.getZ() >> 3);
		Map<Long, long[]> map = CACHE.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
		long[] hit = map.get(cell);
		if (hit != null && now - hit[0] >= 0 && now - hit[0] < CACHE_TICKS) return (int) hit[1];
		int code = scan(level, pos);
		if (map.size() > 4096) map.clear();
		map.put(cell, new long[]{now, code});
		return code;
	}

	private static int scan(ServerLevel level, BlockPos pos) {
		int best = 0;
		double bestD = (double) AREA_R * AREA_R + 1;
		int cx0 = (pos.getX() - AREA_R) >> 4, cx1 = (pos.getX() + AREA_R) >> 4;
		int cz0 = (pos.getZ() - AREA_R) >> 4, cz1 = (pos.getZ() + AREA_R) >> 4;
		for (int cx = cx0; cx <= cx1; cx++) {
			for (int cz = cz0; cz <= cz1; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				for (BlockEntity be : new ArrayList<>(chunk.getBlockEntities().values())) {
					if (be == null || be.isRemoved()) continue;
					int code = codeOf(be);
					if (code <= 0) continue;
					double d = be.getBlockPos().distSqr(pos);
					if (d < bestD) {
						bestD = d;
						best = code;
					}
				}
			}
		}
		return best;
	}

	private static int codeOf(BlockEntity be) {
		if (be instanceof GroundEwBlockEntity ew) return ew.iffCode();
		int c = IffShipDevices.codeOf(be);
		return c == Integer.MIN_VALUE ? 0 : c;
	}

	public static void clearDimension(ResourceKey<Level> dim) {
		if (dim != null) CACHE.remove(dim);
	}
}
