package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadArea;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Server-thread planner terrain (fallback for non-vanilla generators): loaded chunks answer from their heightmaps, anything
 * else from CampaignTerrain's memoised generator probe. Never loads a chunk. Only RoadColumnGate.serve may request a planner column on a tick.
 */
final class CampaignRoadLevelTerrain implements RoadTerrain {
    private final ServerLevel level;
    private final RoadArea area;

    CampaignRoadLevelTerrain(ServerLevel level, RoadArea area) {
        this.level = level;
        this.area = area;
    }

    @Override public int floor(int x, int z) {
        var c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c != null) return c.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15) + 1;
        return CampaignTerrain.genHeight(level, x, z, Heightmap.Types.OCEAN_FLOOR_WG);
    }

    @Override public int surface(int x, int z) {
        var c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c != null) return c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
        return CampaignTerrain.genHeight(level, x, z, Heightmap.Types.WORLD_SURFACE_WG);
    }

    /** CAMP-PERF B: both heights at once: a loaded chunk's two heightmaps, else one generator column for both. */
    @Override public int[] column(int x, int z) {
        var c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c != null) return new int[]{c.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15) + 1, c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1};
        return CampaignTerrain.genColumn(level, x, z);
    }

    @Override public boolean blocked(int x, int z) { return area.blocked(x, z); }

    @Override public double[][] nodeObstacles() { return area.nodeObstacles.toArray(new double[0][]); }
}
