package com.yourname.radaraddon.campaign;

import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import com.yourname.radaraddon.worldgen.continent.TrunkSegment;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.EnumSet;
import static org.junit.Assert.*;

/** No game instance, chunk provider, tickets, player world or DH installation. */
public class LoadedRoadTest {
    private static MappedRegistry<Biome> biomes;

    @BeforeClass public static void boot(){
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        biomes=new MappedRegistry<>(Registries.BIOME,Lifecycle.stable(),false);
        biomes.register(Biomes.PLAINS,new Biome.BiomeBuilder().temperature(.8f).downfall(.4f)
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0)
                        .waterFogColor(0).skyColor(0).build()).build(),Lifecycle.stable());
        for(Block b:new Block[]{Blocks.AIR,Blocks.STONE,Blocks.GRASS_BLOCK,Blocks.WATER,Blocks.GLASS,
                Blocks.OAK_PLANKS,Blocks.CHEST,Blocks.GRAVEL,Blocks.POLISHED_ANDESITE,Blocks.DEEPSLATE_TILES,
                Blocks.POLISHED_DEEPSLATE,Blocks.WHITE_CONCRETE,Blocks.DIRT})b.defaultBlockState().initCache();
    }

    private static ProtoChunk surface(int x,int z,Block below,Block top,Block above){
        var chunk=new ProtoChunk(new ChunkPos(x>>4,z>>4),UpgradeData.EMPTY,
                LevelHeightAccessor.create(-64,384),biomes,null);
        chunk.setBlockState(new BlockPos(x,69,z),below.defaultBlockState(),false);
        chunk.setBlockState(new BlockPos(x,70,z),top.defaultBlockState(),false);
        chunk.setBlockState(new BlockPos(x,71,z),above.defaultBlockState(),false);
        Heightmap.primeHeightmaps(chunk,EnumSet.of(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES));
        return chunk;
    }

    private static TrunkSegment line(int tier){
        return new TrunkSegment(-32,0,32,0,70,70,0,tier==TrunkSegment.RAIL,null,tier);
    }

    @Test public void oncePerColumnWithAllFourWidthsAndNegativeCoordinates(){
        var pos=new BlockPos.MutableBlockPos();
        for(int tier:new int[]{TrunkSegment.HIGHWAY,TrunkSegment.NATIONAL,TrunkSegment.RURAL,TrunkSegment.RAIL}){
            var s=line(tier);
            int x=-7;
            for(int z=-s.half()-1;z<=s.half()+1;z++){
                var c=surface(x,z,Blocks.STONE,Blocks.GRASS_BLOCK,Blocks.AIR);
                Block next=CampaignLoadedRoads.candidate(c,pos,s,x,z);
                if(Math.abs(z)>s.half()){assertNull(next);continue;}
                Block expected=tier==TrunkSegment.RURAL?Blocks.POLISHED_DEEPSLATE:
                        Math.abs(z)==s.half()?Blocks.POLISHED_ANDESITE:s.rail()?Blocks.GRAVEL:
                                z==0?Blocks.WHITE_CONCRETE:Blocks.DEEPSLATE_TILES;
                assertSame(expected,next);
                assertEquals(new BlockPos(x,70,z),pos);
                c.setBlockState(pos,next.defaultBlockState(),false);
                assertNull(CampaignLoadedRoads.candidate(c,pos,s,x,z));
                assertTrue(c.getBlockState(new BlockPos(x,69,z)).is(Blocks.STONE));
            }
        }
    }

    @Test public void craterFluidBuildingAndAdjacentChunkAreUntouched(){
        var p=new BlockPos.MutableBlockPos();
        var road=line(TrunkSegment.NATIONAL);
        for(Block old:new Block[]{Blocks.AIR,Blocks.WATER,Blocks.GLASS,Blocks.CHEST,Blocks.OAK_PLANKS}){
            var c=surface(0,0,Blocks.STONE,old,Blocks.AIR);
            assertNull(CampaignLoadedRoads.candidate(c,p,road,0,0));
        }
        for(Block obstruction:new Block[]{Blocks.CHEST,Blocks.GLASS,Blocks.WATER}){
            assertNull(CampaignLoadedRoads.candidate(surface(0,0,Blocks.STONE,Blocks.DIRT,obstruction),p,road,0,0));
            assertNull(CampaignLoadedRoads.candidate(surface(0,0,obstruction,Blocks.DIRT,Blocks.AIR),p,road,0,0));
        }
        var c=surface(0,0,Blocks.STONE,Blocks.DIRT,Blocks.AIR);
        assertNull(CampaignLoadedRoads.candidate(c,p,road,16,0));
        var span=new TrunkBridgeSpan(-32,0,32,0,70,35,TrunkBridgeSpan.H1);
        assertNull(CampaignLoadedRoads.candidate(c,p,new TrunkSegment(-32,0,32,0,70,70,0,false,span),0,0));
    }

    @Test public void exactProjectionIsSharedByObliqueSegments(){
        var s=new TrunkSegment(-27,-35,33,45,70,70,7,false,null,TrunkSegment.HIGHWAY);
        assertEquals(50,CampaignLoadedRoads.station(s,3,5));
        assertEquals(5,CampaignLoadedRoads.lateral(s,-1,8));
        assertTrue(CampaignLoadedRoads.inside(s,-1,8));
        assertFalse(CampaignLoadedRoads.inside(s,-5,11));
        assertFalse(CampaignLoadedRoads.inside(null,0,0));
    }

    @Test public void duplicateWatchDoesNotResetCursorAndRealEditBypassesDebounce(){
        var pending=new LoadedRoadQueue();
        pending.offer(-12,1,false);
        var first=pending.rotate();
        first.cursor=83;
        pending.offer(-12,2,false);
        pending.offer(-12,3,true);
        assertEquals(1,pending.size());
        assertSame(first,pending.rotate());
        assertEquals(83,first.cursor);
        assertTrue(first.edited);
        pending.finish(-12,4,true);
        pending.offer(-12,5,false);
        assertNull(pending.rotate());
        pending.offer(-12,6,true);
        assertNotNull(pending.rotate());
        pending.unload(-12);
        pending.offer(-12,7,false);
        assertFalse(pending.rotate().edited);
    }

    @Test public void cursorRotatesAndRealWritesWinUnderSaturation(){
        var pending=new LoadedRoadQueue();
        for(int i=0;i<LoadedRoadQueue.CAP+3;i++)pending.offer(i,1,false);
        assertEquals(LoadedRoadQueue.CAP,pending.size());
        assertEquals(0,pending.rotate().key);
        assertEquals(1,pending.rotate().key);
        pending.offer(-1,2,true);
        assertEquals(LoadedRoadQueue.CAP,pending.size());
        assertEquals(4,pending.dropped);
        assertEquals(3,pending.rotate().key);
        pending.clear();
        assertNull(pending.rotate());
    }
}
