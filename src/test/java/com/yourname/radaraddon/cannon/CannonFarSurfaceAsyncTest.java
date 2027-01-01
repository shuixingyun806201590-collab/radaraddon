package com.yourname.radaraddon.cannon;

import java.util.ArrayDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static com.yourname.radaraddon.cannon.CannonFarSurface.*;
import static org.junit.Assert.*;

public class CannonFarSurfaceAsyncTest {
    @Test(timeout=7000) public void blockedGeneratorDoesNotHoldTickOrDuplicateWork() throws Exception {
        var budget = new Budget();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var thread = new AtomicReference<Thread>();
        Thread server = Thread.currentThread();
        var terrain = new CannonFarSurface(budget,63,320,(x,z)->UNKNOWN,(x,z)->{
            calls.incrementAndGet();
            thread.set(Thread.currentThread());
            started.countDown();
            try {
                if (!release.await(4, TimeUnit.SECONDS)) return UNKNOWN;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return UNKNOWN;
            }
            return 102;
        });
        try {
            var a = new Vec3(-6,120,6);
            var b = new Vec3(-6,80,6);
            assertTrue(terrain.first(a,b,1).pending());
            assertTrue(started.await(2,TimeUnit.SECONDS));
            assertNotSame(server, thread.get());
            for (int i=0;i<1000;i++) {
                budget.beginTick();
                assertTrue(terrain.first(a,b,1).pending());
            }
            assertEquals(1,calls.get());
            release.countDown();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            Contact hit;
            do {
                budget.beginTick();
                hit = terrain.first(a,b,1);
                Thread.yield();
            } while (hit.pending() && System.nanoTime()<end);
            assertFalse(hit.pending());
            assertEquals(102,hit.point().y,0);
            assertEquals(pack(102,63),terrain.column(-2,1));
            assertEquals(1,calls.get());
        } finally {
            release.countDown();
            terrain.detach();
            budget.close();
        }
    }

    @Test public void onlyTickPublishesAndInvalidatedAnswersCannotReplaceNewRequests() {
        var jobs = new ArrayDeque<Runnable>();
        var budget = new Budget(jobs::add);
        var height = new AtomicInteger(71);
        var terrain = new CannonFarSurface(budget,63,320,(x,z)->z<0 ? 88 : UNKNOWN,
                (x,z)->height.getAndIncrement());
        assertEquals(pack(88,63),terrain.column(-1,-1));
        assertTrue(jobs.isEmpty());
        assertEquals(UNKNOWN,terrain.column(-1,0));
        jobs.remove().run();
        assertEquals(UNKNOWN,terrain.column(-1,0));
        assertTrue(jobs.isEmpty());
        terrain.invalidate(-1,0);
        assertEquals(UNKNOWN,terrain.column(-1,0));
        budget.beginTick();
        assertEquals(UNKNOWN,terrain.column(-1,0));
        jobs.remove().run();
        budget.beginTick();
        assertEquals(pack(72,63),terrain.column(-1,0));
        assertTrue(jobs.isEmpty());
        assertEquals(UNKNOWN,terrain.column(0,0));
        terrain.detach();
        jobs.remove().run();
        budget.beginTick();
        assertEquals(73,height.get());
    }

    @Test public void newlyAvailableTerrainWinsOverQueuedAndCompletedPredictions() {
        var jobs = new ArrayDeque<Runnable>();
        var budget = new Budget(jobs::add);
        var cached = new AtomicInteger(UNKNOWN);
        var terrain = new CannonFarSurface(budget,63,320,(x,z)->cached.get(),(x,z)->79);
        for (int i=0;i<=PER_TICK;i++) assertEquals(UNKNOWN,terrain.column(i,0));
        assertEquals(PER_TICK,jobs.size());
        while (!jobs.isEmpty()) jobs.remove().run();
        cached.set(81);
        budget.beginTick();
        assertTrue(jobs.isEmpty());
        cached.set(UNKNOWN);
        for (int i=0;i<=PER_TICK;i++) assertEquals(pack(81,63),terrain.column(i,0));
    }

    @Test public void saturatedBacklogIsBoundedAcrossLevelsAndReleasesOnDetach() {
        var jobs = new ArrayDeque<Runnable>();
        var budget = new Budget(jobs::add);
        var a = new CannonFarSurface(budget,63,320,(x,z)->UNKNOWN,(x,z)->63);
        var b = new CannonFarSurface(budget,63,320,(x,z)->UNKNOWN,(x,z)->75);
        for (int i=0;i<AutocannonBallisticsManager.LIMIT;i++) assertEquals(UNKNOWN,a.column(i,0));
        for (int i=0;i<100;i++) budget.beginTick();
        assertEquals(2*PER_TICK,jobs.size());
        assertEquals(UNKNOWN,b.column(0,0));
        a.detach();
        while (!jobs.isEmpty()) jobs.remove().run();
        budget.beginTick();
        assertTrue(jobs.isEmpty());
        assertEquals(UNKNOWN,b.column(0,0));
        jobs.remove().run();
        budget.beginTick();
        assertEquals(pack(75,63),b.column(0,0));
        assertTrue(jobs.isEmpty());
    }
}
