package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightCapture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;

/** Only the worker gets terrain. The live reader is exclusively for a missing saved heightmap. */
record CampaignRoadSource(RoadTerrain terrain, CampaignRoadNoise noise, RoadColumnGate gate,
                          CampaignRoadLevelTerrain live, String mode) {
    static CampaignRoadSource capture(ServerLevel level, RoadArea area, Thread owner) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("road capture off server thread");
        var generator = level.getChunkSource().getGenerator();
        if (generator.getClass()==FlatLevelSource.class) {
            var layers=((FlatLevelSource)generator).settings().getLayers();
            int min=level.getMinBuildHeight(), floor=min, surface=min;
            for(int i=0;i<Math.min(layers.size(),level.getHeight());i++) {
                var block=layers.get(i);
                if(block==null)continue;
                if(Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(block))floor=min+i+1;
                if(Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(block))surface=min+i+1;
            }
            return new CampaignRoadSource(new Flat(area,floor,surface),null,null,null,"后台 平坦层快照");
        }
        String why;
        try {
            var recipe=AmmoVanillaHeightCapture.roadRecipe(level);
            var noise=CampaignRoadNoise.capture(level,area,owner,recipe);
            if(noise!=null)return new CampaignRoadSource(noise,noise,null,null,"后台 噪声快照 "+recipe.detail());
            why=recipe.detail();
        } catch (RuntimeException badRecipe) {
            why=generator.getClass().getName()+" capture "+badRecipe.getClass().getName();
        }
        var gate=new RoadColumnGate(area,owner);
        var archive=new CampaignRoadArchive(level.getChunkSource().chunkScanner(),gate,owner,level.getMinBuildHeight(),level.getHeight());
        return new CampaignRoadSource(archive,null,gate,new CampaignRoadLevelTerrain(level,area,archive),
                "后台 异步高度图，回退原因 "+why);
    }

    private record Flat(RoadArea area,int floor,int surface) implements RoadTerrain {
        public int floor(int x,int z){return floor;}
        public int surface(int x,int z){return surface;}
        public boolean blocked(int x,int z){return area.blocked(x,z);}
        public double[][] nodeObstacles(){return area.nodeObstacles.toArray(new double[0][]);}
    }
}
