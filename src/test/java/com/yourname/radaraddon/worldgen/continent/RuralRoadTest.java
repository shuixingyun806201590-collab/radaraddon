package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.campaign.CampaignRoadStyle;
import com.yourname.radaraddon.campaign.road.RoadKind;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class RuralRoadTest {
    private static MappedRegistry<Biome> biomes;
    private static final int Y = 72;

    public static MappedRegistry<Biome> registry() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var result = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        // Order matches DIRT, GRAVEL, STONE, SAND, SNOW, BADLANDS, SWAMP, TAIGA, SAVANNA.
        for (var key : List.of(Biomes.PLAINS, Biomes.STONY_PEAKS, Biomes.JUNGLE, Biomes.DESERT,
                Biomes.SNOWY_PLAINS, Biomes.BADLANDS, Biomes.SWAMP, Biomes.TAIGA, Biomes.SAVANNA)) {
            result.register(key, new Biome.BiomeBuilder().temperature(.8f).downfall(.4f)
                    .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY)
                    .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                            .skyColor(0).build()).build(), Lifecycle.stable());
        }
        result.freeze();
        return result;
    }

    @BeforeClass public static void prepare() {
        biomes = registry();
        for (var block : List.of(Blocks.STONE, Blocks.GRASS_BLOCK, Blocks.GRASS, Blocks.OAK_LEAVES, Blocks.DIRT,
                Blocks.SAND, Blocks.RED_SAND, Blocks.SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE,
                Blocks.TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.RED_SANDSTONE, Blocks.STONE_BRICKS,
                Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE,
                Blocks.MOSS_BLOCK, Blocks.PACKED_MUD, Blocks.MUD_BRICKS, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT,
                Blocks.DIRT_PATH, Blocks.GRAVEL, Blocks.ANDESITE, Blocks.PODZOL, Blocks.SNOW_BLOCK)) {
            block.defaultBlockState().initCache();
        }
    }

    private static ProtoChunk chunk(int cx, int cz, int ground) {
        var c = new ProtoChunk(new ChunkPos(cx,cz), UpgradeData.EMPTY, LevelHeightAccessor.create(-64,384), biomes, null);
        c.setStatus(ChunkStatus.CARVERS);
        c.fillBiomesFromNoise((qx,qy,qz,sampler) -> biomes.getHolder(
                qy == (Y >> 2) ? Math.floorMod(qx, biomes.size()) : 0).orElseThrow(), null);
        var pos = new BlockPos.MutableBlockPos();
        for (int x = cx*16; x < cx*16+16; x++) for (int z = cz*16; z < cz*16+16; z++)
            for (int y = Y-1; y <= ground; y++) c.setBlockState(pos.set(x,y,z),Blocks.STONE.defaultBlockState(),false);
        return c;
    }

    private static TrunkSegment road(int dz) {
        return new TrunkSegment(-96, -dz, 96, dz, Y, Y, 0, false, null, TrunkSegment.RURAL);
    }

    @Test public void nativeNineWideSectionsUseAllNineLegacyPalettesAcrossQuartAndChunkEdges() {
        var segment = road(0);
        var guide = TrunkNetworkTest.flat(new ContinentTrunkNet(List.of(segment)));
        assertEquals(4, segment.half());
        int styles = 0;
        var p = new BlockPos.MutableBlockPos();
        for (int cx = -2; cx <= 1; cx++) for (int cz = -1; cz <= 0; cz++) {
            var c = chunk(cx,cz,Y);
            assertTrue(TrunkSurface.place(c,guide));
            for (int x = cx*16; x < cx*16+16; x++) for (int z = cz*16; z < cz*16+16; z++) {
                int side = Math.abs(z);
                var actual = c.getBlockState(p.set(x,Y,z));
                if (side > 4) { assertTrue(actual.is(Blocks.STONE)); continue; }
                int style = Math.floorMod(x >> 2, biomes.size());
                assertEquals(style, CampaignRoadStyle.style(c.getNoiseBiome(x >> 2,Y >> 2,z >> 2)));
                styles |= 1 << style;
                int op = side == 4 ? RoadKind.OP_SHOULDER : side == 3 ? RoadKind.OP_SURFACE_EDGE : RoadKind.OP_SURFACE;
                assertEquals(CampaignRoadStyle.block(style,op,x,Y,z,side == 2 ? 1 : side,63),actual);
                assertFalse(actual.is(Blocks.POLISHED_DEEPSLATE) || actual.is(Blocks.WHITE_CONCRETE));
            }
        }
        assertEquals(0x1ff,styles);
    }

    @Test public void fiveByFiveVehicleKeepsItsEntireFootprintOnTheObliqueDeckAtChunkBoundaries() {
        for (int dz : new int[]{-96,-72,39,96}) {
            var segment = road(dz);
            var net = new ContinentTrunkNet(List.of(segment));
            var guide = TrunkNetworkTest.flat(net);
            var chunks = new ProtoChunk[4];
            for (int cx = -1; cx <= 0; cx++) for (int cz = -1; cz <= 0; cz++) {
                var c = chunk(cx,cz,Y+3);
                chunks[(cx+1)*2+cz+1] = c;
                assertTrue(TrunkSurface.place(c,guide));
            }
            var p = new BlockPos.MutableBlockPos();
            for (int mid = -13; mid <= 13; mid++) for (int dx = -2; dx <= 2; dx++) for (int offset = -2; offset <= 2; offset++) {
                int x = mid+dx, z = (int)Math.round(mid*dz/96.0)+offset;
                var c = chunks[((x>>4)+1)*2+(z>>4)+1];
                assertEquals(Y,net.surfaceY(x,z));
                assertTrue(segment.ruralSide(x,z) <= 3);
                assertFalse(c.getBlockState(p.set(x,Y,z)).isAir());
                for (int h = 1; h <= 6; h++) assertTrue(c.getBlockState(p.set(x,Y+h,z)).isAir());
            }
        }
    }

    @Test public void cutsHaveALevelVergeThenGradedLocalTopsoilAndClearOnlyNearbyGrowth() {
        var guide = TrunkNetworkTest.flat(new ContinentTrunkNet(List.of(road(0))));
        var c = chunk(0,0,Y+4);
        var p = new BlockPos.MutableBlockPos();
        for (int z : new int[]{5,7}) c.setBlockState(p.set(12,Y+8,z),Blocks.OAK_LEAVES.defaultBlockState(),false);
        c.setBlockState(p.set(12,Y+5,15),Blocks.OAK_LEAVES.defaultBlockState(),false);
        c.setBlockState(p.set(12,Y+5,6),Blocks.GRASS.defaultBlockState(),false);
        assertTrue(TrunkSurface.place(c,guide));
        // Match ContinentGenerationSurface.afterCarvers. CARVERS only maintains the later heightmap set.
        Heightmap.primeHeightmaps(c, java.util.EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG));
        for (int z = 5; z <= 7; z++) {
            int bank = z <= 6 ? Y : Y+1;
            assertEquals(bank,c.getHeight(Heightmap.Types.WORLD_SURFACE_WG,12,z));
            assertTrue(c.getBlockState(p.set(12,bank,z)).is(Blocks.SAND));
        }
        assertTrue(c.getBlockState(p.set(12,Y+5,15)).is(Blocks.OAK_LEAVES));
    }

    @Test public void undergroundSectionsExcludeLivingVergeAndSnow() {
        for (int style=0; style<biomes.size(); style++) for (int side=0; side<=4; side++) for (int x=-32; x<=32; x++) {
            var state = CampaignRoadStyle.rural(style,x,Y,side,side,true);
            assertFalse(state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MOSS_BLOCK)
                    || state.is(Blocks.PODZOL) || state.is(Blocks.SNOW_BLOCK));
        }
    }
}
