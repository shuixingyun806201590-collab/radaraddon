package com.yourname.radaraddon.vehicle.building.client;

import java.util.concurrent.atomic.AtomicInteger;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.Test;
import static org.junit.Assert.*;

public class StructureCacheTest {
    @Test public void motionTiltsAroundTheHingeThenDropsInWorldSpace() {
        var transform = new Matrix4f();
        FallingStructureRenderer.applyMotion(transform, -3, Math.PI/2, 1, 0);
        var tip = transform.transformPosition(0, 4, 0, new Vector3f());
        assertEquals(4, tip.x, 1e-5);
        assertEquals(-3, tip.y, 1e-5);
        assertEquals(0, tip.z, 1e-5);
        FallingStructureRenderer.applyMotion(transform.identity(), -5, 0, 0, 0);
        assertEquals(-1, transform.transformPosition(0, 4, 0, tip).y, 1e-5);
    }

    @Test public void renderReplayRemovalAndWorldOrResourceCleanup() {
        var cache = new StructureCache<Object,AtomicInteger>(AtomicInteger::new, AtomicInteger::incrementAndGet);
        Object e = new Object();
        var mesh = cache.get(e);
        for (int frame = 0; frame < 80; frame++) assertSame(mesh, cache.get(e));
        cache.remove(e);
        cache.remove(e);
        assertEquals(1, mesh.get());
        var fresh = cache.get(e);
        assertNotSame(mesh, fresh);
        var other = cache.get(new Object());
        cache.clear();
        cache.clear();
        assertEquals(1, fresh.get());
        assertEquals(1, other.get());
        assertNotSame(fresh, cache.get(e));
    }

    @Test public void overlapReleasesOnlyLeastRecentlyUsedMesh() {
        var cache = new StructureCache<Integer,AtomicInteger>(AtomicInteger::new, AtomicInteger::incrementAndGet);
        var first = cache.get(0);
        var second = cache.get(1);
        for (int i = 2; i < StructureCache.LIMIT; i++) cache.get(i);
        assertSame(first, cache.get(0));
        cache.get(StructureCache.LIMIT);
        assertEquals(0, first.get());
        assertEquals(1, second.get());
        cache.clear();
        assertEquals(1, first.get());
        assertEquals(1, second.get());
    }
}
