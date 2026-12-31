package com.yourname.radaraddon.campaign;

import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProvinceSurveyTest {
    private final CampaignSiegeData siege = new CampaignSiegeData();
    private final CampaignTerritory territory = siege.territory;
    private final CampaignSavedData data = new CampaignSavedData();
    private final CampaignCityData cities = new CampaignCityData();
    private final CampaignRegion region = new CampaignRegion();

    public ProvinceSurveyTest() {
        region.x = new double[]{0,512,512,0};
        region.z = new double[]{0,0,512,512};
        data.regions.add(region);
        cities.state[4] = CampaignCityData.BUILT;
        cities.radius[4] = 64;
        cities.x[4] = cities.z[4] = 80;
    }

    @After public void stop() { ProvinceSurvey.stop(); }

    private void prepare(long tick) { territory.prepare(cities, data, siege, null, tick); }

    @Test public void plannerBacklogDoesNotBlockFirstSurveyOrRescan() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        var blocked = CampaignCityBuild.pool().submit(() -> { release.await(5, TimeUnit.SECONDS); return true; });
        try {
            assertTrue(ProvinceSurvey.workers().submit(() -> Thread.currentThread().isDaemon()).get(2, TimeUnit.SECONDS));
            prepare(10);
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (!territory.ready(4) && System.nanoTime() < end) {
                Thread.sleep(2);
                prepare(11);
            }
            assertTrue(territory.ready(4));
            assertFalse(blocked.isDone());
            cities.x[4]++;
            prepare(12);
            assertTrue(territory.ready(4));
            assertTrue(territory.canLaunch(4,12));
        } finally { release.countDown(); }
    }

    @Test public void savedControlRemainsReadableWhileRefreshing() {
        var grid = new ProvinceGrid(region, null, new int[]{4,80,80,64}, 1);
        grid.set(grid.index(240,240), true);
        var root = new CompoundTag();
        var state = new CompoundTag();
        state.put("grid0", grid.snapshot());
        state.put("grid1", new CompoundTag());
        root.put("territory92", state);
        territory.load(root, Set.of());
        prepare(10);
        assertTrue(territory.ready(4));
        assertFalse(territory.ready(1));
        assertTrue(territory.controls(0, 4, new Vec3(240,0,240)));
        assertFalse(territory.controls(0, 4, new Vec3(16,0,16)));
        assertTrue(territory.canLaunch(4,10));
        territory.forget(4);
        assertFalse(territory.controls(0, 4, new Vec3(240,0,240)));
    }

    @Test public void failedScanBacksOffWithoutGrantingTerritoryAndCanRecover() throws Exception {
        double[] original = region.x;
        region.x = new double[0];
        prepare(10);
        assertFalse(territory.canLaunch(4,49));
        assertTrue(territory.canLaunch(4,50));
        assertFalse(territory.canLaunch(1,50));
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!territory.canLaunch(4,10) && System.nanoTime() < end) {
            Thread.sleep(2);
            prepare(10);
        }
        assertTrue(territory.canLaunch(4,10));
        assertFalse(territory.ready(4));
        region.x = original;
        for(int tick=11;tick<210;tick++)prepare(tick);
        assertFalse(territory.ready(4));
        prepare(210);
        end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!territory.ready(4) && System.nanoTime() < end) {
            Thread.sleep(2);
            prepare(211);
        }
        assertTrue(territory.ready(4));
    }

    @Test public void largeNewRegionsDownsampleButPreviousCellsSurvive() {
        region.x = new double[]{0,32767,32767,0};
        region.z = new double[]{0,0,16383,16383};
        int[] sites = {4,80,80,64};
        var fresh = new ProvinceGrid(region,null,sites,2);
        assertTrue(fresh.step>32);
        assertTrue(fresh.district.length<=262144);
        var old = new ProvinceGrid(region,null,sites,3,32);
        assertEquals(524288,old.district.length);
        old.set(old.index(240,240),true);
        assertTrue(ProvinceGrid.validSnapshot(old.snapshot()));
        var restored = new ProvinceGrid(region,null,sites,4,old.step);
        restored.restore(old.snapshot(),new java.util.BitSet());
        assertTrue(restored.controls(240,240));
    }
}
