package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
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

import java.util.Arrays;
import java.util.EnumSet;

import static net.minecraft.world.level.levelgen.Heightmap.Types.*;
import static org.junit.Assert.*;

public class ContinentHeightmapTest {
    private static MappedRegistry<Biome> biomes;
    private static TerrainWorldSnapshot snapshot;

    @BeforeClass public static void prepare() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Forge normally initializes fluid and motion-blocking state caches on registry freeze.
        for (var rock : WonderColumn.Rock.values()) WonderSurface.state(rock).initCache();
        Blocks.GRAVEL.defaultBlockState().initCache();
        biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        biomes.register(Biomes.PLAINS, new Biome.BiomeBuilder().temperature(.8f).downfall(.4f)
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                        .skyColor(0).build()).build(), Lifecycle.stable());
        // One inland wonder, with a river at (8,8) in a separate chunk.
        double[] xs = {0, 1280, 1280, 0}, zs = {0, 0, 1280, 1280};
        float[] coast = new float[16], flat = new float[16];
        Arrays.fill(coast, 700);
        var guide = new ContinentGuide(4, 0, xs, zs, 0, 0, 4, 4, 320, coast, flat, flat, flat, flat, flat,
                new float[]{8}, new float[]{8}, new float[]{12}, new float[]{80}, new int[]{0, 1}, new ContinentLake[0]);
        var owner = new Object();
        TerrainWorldSnapshot.begin(owner, 0);
        try {
            TerrainWorldSnapshot.publish(owner, 0, ZoneDistanceTable.build(xs, zs, (x,z) -> -2048), guide);
            snapshot = TerrainWorldSnapshot.capture(owner, 0);
        } finally {
            TerrainWorldSnapshot.end(owner);
        }
    }

    private static ProtoChunk terrain(int x, int z, int groundY) {
        var chunk = new ProtoChunk(new ChunkPos(x >> 4, z >> 4), UpgradeData.EMPTY,
                LevelHeightAccessor.create(-64, 384), biomes, null);
        chunk.setStatus(ChunkStatus.CARVERS);
        var section = chunk.getSection(chunk.getSectionIndex(groundY));
        for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++)
            section.setBlockState(dx, groundY & 15, dz, Blocks.STONE.defaultBlockState());
        return chunk;
    }

    private static ProtoChunk perchedWater(int x, int z, int groundY) {
        var chunk = terrain(x, z, groundY);
        chunk.setBlockState(new BlockPos(x, 96, z), Blocks.WATER.defaultBlockState(), false);
        Heightmap.primeHeightmaps(chunk, EnumSet.of(WORLD_SURFACE_WG, OCEAN_FLOOR_WG, WORLD_SURFACE));
        assertEquals(96, chunk.getHeight(WORLD_SURFACE, x, z));
        return chunk;
    }

    @Test public void liveNeighbourMapSkipsTreesFencesAndRoofWithoutCreatingGenerationMaps() {
        var part = terrain(16, 0, 64);
        var pos = new BlockPos.MutableBlockPos();
        for (var block : new net.minecraft.world.level.block.Block[]{
                Blocks.OAK_LOG, Blocks.OAK_LEAVES, Blocks.OAK_FENCE, Blocks.BRICKS}) {
            block.defaultBlockState().initCache();
            part.getSection(part.getSectionIndex(68)).setBlockState(0, 4, 0, block.defaultBlockState());
            Heightmap.primeHeightmaps(part, EnumSet.of(OCEAN_FLOOR));
            assertEquals(68, part.getHeight(OCEAN_FLOOR, 0, 0));
            var type = TerraceSurface.primed(part, OCEAN_FLOOR_WG, OCEAN_FLOOR);
            assertSame(OCEAN_FLOOR, type);
            assertEquals(64, TerraceSurface.naturalY(part, type, pos, 16, 0));
            assertFalse(part.hasPrimedHeightmap(OCEAN_FLOOR_WG));
        }
        Heightmap.primeHeightmaps(part, EnumSet.of(OCEAN_FLOOR_WG));
        assertSame(OCEAN_FLOOR_WG, TerraceSurface.primed(part, OCEAN_FLOOR_WG, OCEAN_FLOOR));
        assertEquals(64, TerraceSurface.naturalY(part, OCEAN_FLOOR_WG, pos, 16, 0));
    }

    @Test public void wonderAloneClearsPerchedWaterAndRefreshesExistingMaps() {
        var site = WonderLayout.forGuide(snapshot.guide()).at(672, 672, 300);
        var haven = site.haven();
        int x = haven.wx(70, 15), z = haven.wz(70, 15);
        var column = new WonderColumn();
        column.sample(site, x, z, 1);
        assertTrue(column.waterTop > column.bed() && column.waterTop < 96);
        var direct = perchedWater(x, z, column.bed());
        assertTrue(WonderSurface.finish(direct, snapshot));
        assertTrue(direct.getBlockState(new BlockPos(x, 96, z)).isAir());
        assertFalse(ContinentGenerationSurface.fillWater(direct, snapshot));

        var chunk = perchedWater(x, z, column.bed());
        // A section write above the wonder ceiling leaves all three existing maps stale.
        // Normal ProtoChunk.setBlockState writes would automatically maintain both WG maps.
        int dx = (x + 1) & 15, dz = z & 15;
        chunk.getSection(chunk.getSectionIndex(319)).setBlockState(dx, 15, dz, Blocks.STONE.defaultBlockState());
        assertEquals(column.bed(), chunk.getHeight(WORLD_SURFACE_WG, dx, dz));
        assertTrue(ContinentGenerationSurface.afterCarvers(chunk, snapshot));
        assertEquals(column.waterTop, chunk.getHeight(WORLD_SURFACE, x, z));
        assertEquals(column.waterTop, chunk.getHeight(WORLD_SURFACE_WG, x, z));
        assertEquals(column.bed(), chunk.getHeight(OCEAN_FLOOR_WG, x, z));
        for (var type : EnumSet.of(WORLD_SURFACE_WG, OCEAN_FLOOR_WG, WORLD_SURFACE))
            assertEquals(type.name(), 319, chunk.getHeight(type, dx, dz));
    }

    @Test public void riverAloneRefreshesSurfaceAndRepeatingItReportsNoChange() {
        var chunk = terrain(8, 8, 56);
        assertFalse(WonderSurface.finish(chunk, snapshot));
        assertEquals(56, chunk.getHeight(WORLD_SURFACE, 8, 8));
        assertTrue(ContinentGenerationSurface.afterCarvers(chunk, snapshot));
        assertEquals(80, chunk.getHeight(WORLD_SURFACE, 8, 8));
        assertEquals(80, chunk.getHeight(WORLD_SURFACE_WG, 8, 8));
        int bed = chunk.getHeight(OCEAN_FLOOR_WG, 8, 8);
        assertTrue(chunk.getBlockState(new BlockPos(8, bed, 8)).is(Blocks.GRAVEL));
        assertFalse(ContinentGenerationSurface.afterCarvers(chunk, snapshot));
    }

    @Test public void exposedCanyonFloorMatchesMeshAndSkipsWaterAndBuildings() {
        var site = WonderGeologyTest.danxia();
        var guide = WonderGeologyTest.GUIDE;
        var table = WonderGeologyTest.TABLE;
        int x = site.x() + (int)Math.round(.95 * site.radius()), z = site.z(), y = 135;
        int step = (z & 15) <= 13 ? 1 : -1;
        var ground = new BlockPos(x,y,z);
        var roof = ground.offset(0,0,step);
        var pond = ground.offset(0,0,step*2);
        var chunk = terrain(x,z,y-1);
        Blocks.BRICKS.defaultBlockState().initCache();
        chunk.setBlockState(ground, Blocks.GRASS_BLOCK.defaultBlockState(), false);
        chunk.setBlockState(roof, Blocks.BRICKS.defaultBlockState(), false);
        chunk.setBlockState(pond, Blocks.WATER.defaultBlockState(), false);
        Heightmap.primeHeightmaps(chunk, EnumSet.of(WORLD_SURFACE_WG, OCEAN_FLOOR_WG));
        var owner = new Object();
        TerrainWorldSnapshot.begin(owner, guide.seed);
        try {
            TerrainWorldSnapshot.publish(owner, guide.seed, table, guide);
            assertTrue(WonderSurface.finish(chunk, TerrainWorldSnapshot.capture(owner, guide.seed)));
        } finally {
            TerrainWorldSnapshot.end(owner);
        }
        var rock = WonderApproach.rock(WonderApproach.stone(2,site,x,y,z,WonderApproach.edge(site,x,z)));
        assertSame(WonderSurface.state(rock),chunk.getBlockState(ground));
        assertEquals(WonderMesh.rgb(rock),new WonderMesh(guide,table).colour(x,z,y,1));
        assertTrue(chunk.getBlockState(roof).is(Blocks.BRICKS));
        assertTrue(chunk.getBlockState(pond).is(Blocks.WATER));
    }
}
