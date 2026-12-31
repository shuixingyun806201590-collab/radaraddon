package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadArea;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** Last resort for unknown terrain. Only copy existing heightmaps; never load, prime or generate. */
final class CampaignRoadLevelTerrain implements RoadTerrain {
    private final ServerLevel level;
    private final RoadArea area;
    private final CampaignRoadArchive archive;

    CampaignRoadLevelTerrain(ServerLevel level, RoadArea area, CampaignRoadArchive archive) {
        this.level=level; this.area=area; this.archive=archive;
    }

    static final class MissingHeightmap extends IllegalStateException {
        MissingHeightmap(int x, int z) {
            super("路网等待完整高度图，缺少已生成区块 " + (x >> 4) + "," + (z >> 4));
        }
    }

    @Override public int floor(int x,int z){return column(x,z)[0];}
    @Override public int surface(int x,int z){return column(x,z)[1];}
    @Override public int[] column(int x,int z) {
        if(!level.getServer().isSameThread())throw new IllegalStateException("live snapshot off server");
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null||!chunk.hasPrimedHeightmap(Heightmap.Types.OCEAN_FLOOR)||!chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE))
            throw new MissingHeightmap(x,z);
        return archive.supply(x,z,chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR).getRawData().clone(),
                chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE).getRawData().clone());
    }

    @Override public boolean blocked(int x, int z) { return area.blocked(x, z); }

    @Override public double[][] nodeObstacles() { return area.nodeObstacles.toArray(new double[0][]); }
}
