package com.yourname.radaraddon.campaign;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class DailyTrenchSiteTest {
    @BeforeClass public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test public void buildBoundsIncludeTheFullSupportAndExcludeWorldCeiling() {
        assertTrue(DailyTrenchSite.fits(-44, 42, -64, 320));
        assertFalse(DailyTrenchSite.fits(-45, 42, -64, 320));
        assertTrue(DailyTrenchSite.fits(277, 42, -64, 320));
        assertFalse(DailyTrenchSite.fits(278, 42, -64, 320));
        assertFalse(DailyTrenchSite.fits(Integer.MAX_VALUE, 42, -64, 320));
        assertFalse(DailyTrenchSite.fits(Integer.MIN_VALUE, 42, -64, 320));
    }

    @Test public void surveyAcceptsNaturalCoverAndRejectsConstructionAndWater() {
        assertTrue(DailyTrenchSite.soil(Blocks.GRASS_BLOCK.defaultBlockState()));
        assertTrue(DailyTrenchSite.soil(Blocks.SANDSTONE.defaultBlockState()));
        assertTrue(DailyTrenchSite.vegetation(Blocks.GRASS.defaultBlockState(), false));
        assertTrue(DailyTrenchSite.vegetation(Blocks.AIR.defaultBlockState(), false));
        assertFalse(DailyTrenchSite.vegetation(Blocks.OAK_LOG.defaultBlockState(), false));
        assertFalse(DailyTrenchSite.foliage(Blocks.OAK_LEAVES.defaultBlockState()
                .setValue(BlockStateProperties.PERSISTENT, true)));
        for (var block : List.of(Blocks.WATER, Blocks.CHEST, Blocks.OAK_PLANKS, Blocks.STRIPPED_OAK_LOG)) {
            assertFalse(DailyTrenchSite.soil(block.defaultBlockState()));
            assertFalse(DailyTrenchSite.vegetation(block.defaultBlockState(), true));
        }
    }

    @Test public void installRequiresEmptyEditableLoadedCellsAndChecksEachColumnOnlyOnce() {
        var root = new BlockPos(-17, 72, 15);
        var offsets = List.of(BlockPos.ZERO, new BlockPos(0, 1, 0), new BlockPos(1, 1, 1));
        var corner = root.offset(1, 1, 1);
        var site = new DailyTrenchSite() {
            int columns;
            boolean occupied, protectedCell;
            BlockState cornerState = Blocks.AIR.defaultBlockState();

            public int surface(int x, int z) { throw new AssertionError(); }
            public boolean allowed(int x, int z) { columns++; return true; }
            public BlockState read(BlockPos p) { return p.equals(corner) ? cornerState : Blocks.AIR.defaultBlockState(); }
            public boolean editable(BlockPos p, BlockState s) { return !protectedAt(p); }
            public boolean protectedAt(BlockPos p) { return protectedCell && corner.equals(p); }
            public boolean occupied(BlockPos p) { return occupied && corner.equals(p); }
            public boolean write(BlockPos p, BlockState state) { throw new AssertionError(); }
        };
        assertTrue(DailyDefense.clearForInstall(site, root, offsets));
        assertEquals(2, site.columns);
        site.protectedCell = true;
        assertFalse(DailyDefense.clearForInstall(site, root, offsets));
        site.protectedCell = false;
        site.occupied = true;
        assertFalse(DailyDefense.clearForInstall(site, root, offsets));
        site.occupied = false;
        site.cornerState = Blocks.GRASS.defaultBlockState();
        assertFalse(DailyDefense.clearForInstall(site, root, offsets));
        site.cornerState = null;
        assertFalse(DailyDefense.clearForInstall(site, root, offsets));
    }
}
