package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrackRowWatchTest {
    @After public void cleanup() {
        GiantClientIndex.clear();
        TrackRowWatch.clear();
    }

    @Test public void withdrawnRowAndUnloadPreserveOtherShipsAndDimensions() {
        var key = ResourceKey.<Level>createRegistryKey(new ResourceLocation("radaraddon", "world"));
        var a = ResourceKey.create(key, new ResourceLocation("radaraddon", "a"));
        var b = ResourceKey.create(key, new ResourceLocation("radaraddon", "b"));
        TrackRowWatch.report(11, 20, a);
        TrackRowWatch.report(11, 21, a);
        TrackRowWatch.report(12, 20, b);
        TrackRowWatch.report(11, 20, null);
        assertArrayEquals(new long[]{21}, TrackRowWatch.rows(11));
        TrackRowWatch.unload(a);
        assertEquals(0, TrackRowWatch.disabled(11));
        assertEquals(1, TrackRowWatch.disabled(12));
        TrackRowWatch.forget(12);
        assertEquals(0, TrackRowWatch.disabled(12));
    }

    @Test public void giantMasterCanRepublishIdenticalLayoutAfterReload() {
        var root = new BlockPos(12, 4, 9);
        var master = root.west();
        var layout = new GiantLayout(Direction.NORTH, 0, 0, 0, new GiantKind[]{GiantKind.ROAD},
                new int[]{0}, new int[]{0}, new BlockPos[]{root});
        int old = GiantClientIndex.generation();
        GiantClientIndex.register(master, layout);
        assertEquals(master, GiantClientIndex.master(root));
        GiantClientIndex.clear();
        assertFalse(GiantClientIndex.drawn(root));
        assertNotEquals(old, GiantClientIndex.generation());
        GiantClientIndex.register(master, layout);
        assertTrue(GiantClientIndex.drawn(root));
        GiantClientIndex.unregister(master);
        assertFalse(GiantClientIndex.drawn(root));
    }
}
