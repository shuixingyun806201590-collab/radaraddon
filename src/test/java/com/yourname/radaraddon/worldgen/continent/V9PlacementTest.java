package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.data.worldgen.features.FeatureUtils;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.RandomPatchFeature;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;
import java.util.Optional;
import static org.junit.Assert.*;

public class V9PlacementTest {
    @BeforeClass public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static TerrainWorldSnapshot snapshot(boolean modern) {
        var roads = new ContinentTrunkNet(List.of(new TrunkSegment(-120,0,120,0,65,65,0,false,null),
                new TrunkSegment(-120,60,120,60,65,65,0,true,null)));
        var guide = V9SceneryTest.coast(modern,.4f,false,roads);
        double[] xs={-256,256,256,-256}, zs={-256,-256,256,256};
        var owner = new Object();
        TerrainWorldSnapshot.begin(owner,0);
        try {
            TerrainWorldSnapshot.publish(owner,0, ZoneDistanceTable.build(xs,zs,(x,z)->-2048),guide,xs,zs);
            return TerrainWorldSnapshot.capture(owner,0);
        } finally { TerrainWorldSnapshot.end(owner); }
    }

    private static boolean allowed(TerrainWorldSnapshot snapshot,Object feature,Block block,int z) {
        assertTrue(feature instanceof RandomPatchFeature);
        var conf = FeatureUtils.simplePatchConfiguration(Feature.SIMPLE_BLOCK,
                new SimpleBlockConfiguration(BlockStateProvider.simple(block)));
        var random = RandomSource.create(34);
        var ctx = new FeaturePlaceContext<>(Optional.empty(),null,null,random,new BlockPos(56,70,z),conf);
        boolean result = WildlandPattern.allowPatch(feature,ctx,snapshot);
        assertEquals(RandomSource.create(34).nextLong(),random.nextLong());
        return result;
    }

    @Test public void allVanillaFlowerPatchPathsAreCoveredWithoutChangingTheNativeRng() {
        var old = snapshot(false);
        var modern = snapshot(true);
        assertTrue(allowed(old,Feature.FLOWER,Blocks.POPPY,14));
        assertTrue(allowed(old,Feature.NO_BONEMEAL_FLOWER,Blocks.LILY_OF_THE_VALLEY,0));
        assertFalse(allowed(modern,Feature.FLOWER,Blocks.POPPY,99));
        assertFalse(allowed(modern,Feature.NO_BONEMEAL_FLOWER,Blocks.LILY_OF_THE_VALLEY,99));
        for (var block : List.of(Blocks.SUNFLOWER,Blocks.PEONY,Blocks.LILAC,Blocks.ROSE_BUSH)) {
            assertFalse(allowed(modern,Feature.RANDOM_PATCH,block,99));
            assertTrue(allowed(old,Feature.RANDOM_PATCH,block,99));
        }
    }

    @Test public void nativePatchSpreadCannotReachRoadOrRailFromTheVerge() {
        var g = snapshot(true);
        for (int z : new int[]{0, 9, -9, 60, 69, 51})
            assertFalse(allowed(g, Feature.RANDOM_PATCH, Blocks.GRASS,z));
        assertTrue(allowed(g,Feature.RANDOM_PATCH,Blocks.GRASS,30));
        assertTrue(allowed(g,Feature.RANDOM_PATCH,Blocks.FERN,-80));
        assertEquals(Blocks.ALLIUM,WildlandPattern.plant(WildlandField.HEATHER << 4));
        assertEquals(Blocks.CORNFLOWER,WildlandPattern.plant(WildlandField.BLUE << 4));
        assertEquals(Blocks.DANDELION,WildlandPattern.plant(WildlandField.DANDELION << 4));
    }
}
