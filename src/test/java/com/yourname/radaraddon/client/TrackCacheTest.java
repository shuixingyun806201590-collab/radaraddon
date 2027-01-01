package com.yourname.radaraddon.client;

import java.util.Map;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrackCacheTest {
    @After public void release() {
        TrackPlateCache.clear();
        GiantTrackRenderer.clear();
    }

    @Test public void unloadEvictsOnlyItsRowAndReloadResetsAdmission() {
        Object first = new Object(), other = new Object();
        TrackPlateCache.clear();
        assertNotNull(TrackPlateCache.row(first, 7, 100, 32));
        assertNull(TrackPlateCache.row(other, 9, 100, 32)); // queued behind ship 7
        assertNotNull(TrackPlateCache.row(other, 9, 101, 32));
        TrackPlateCache.remove(first);
        assertNull(TrackPlateCache.existing(first));
        assertNotNull(TrackPlateCache.existing(other));

        assertNull(TrackPlateCache.row(first, 7, 101, 32));
        TrackPlateCache.clear();
        assertNull(TrackPlateCache.existing(other));
        assertNull(TrackPlateCache.existing(first));
        // Even with the same clock and an old pending ship the new world gets a grant.
        assertNotNull(TrackPlateCache.row(other, 12, 101, 32));
        TrackPlateCache.clear();
        assertNotNull(TrackPlateCache.row(first, 7, 102, 32));
    }

    @Test public void transferringLeaderDoesNotReuseThePreviousHullLayout() {
        Object leader = new Object();
        TrackPlateCache.clear();
        var before = TrackPlateCache.row(leader, 7, 100, 32);
        assertNotNull(before);
        var after = TrackPlateCache.row(leader, 8, 101, 32);
        assertNotNull(after);
        assertNotSame(before, after);
    }

    @Test public void giantReloadDropsLoopsGeometryAndMissingLookups() throws ReflectiveOperationException {
        Object key = new Object();
        var maps = java.util.List.of(cache(GiantTrackRenderer.class, "loops"),
                cache(GiantMeshes.class, "CACHE"), cache(GiantMeshes.class, "MISSING"));
        for (var map : maps) map.put(key, null);
        GiantTrackRenderer.clear();
        for (var map : maps) assertTrue(map.isEmpty());
    }

    @SuppressWarnings("unchecked")
    private static Map<Object,Object> cache(Class<?> owner, String name) throws ReflectiveOperationException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<Object,Object>)field.get(null);
    }
}
