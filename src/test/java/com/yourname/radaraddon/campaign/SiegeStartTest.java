package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeCity;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeSeeds;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.*;

public class SiegeStartTest {
    private static final int SLOT=4;
    private final CampaignSiegeData siege=new CampaignSiegeData();
    private final CampaignCityData cd=new CampaignCityData();
    private final CampaignSavedData d=new CampaignSavedData();

    public SiegeStartTest(){
        cd.state[SLOT]=CampaignCityData.BUILT;
        cd.radius[SLOT]=200;
        cd.ey[SLOT]=64;
        CampaignCitySiege.startLayout(siege,SLOT,Math.PI/2);
    }

    @After public void reset(){CampaignCitySiege.clear();}

    private SiegeSectors at(long tick,boolean immediate){
        d.clock=tick;
        return CampaignCitySiege.sectors(d,cd,siege,SLOT,immediate);
    }

    // Keep the real worker occupied without asking the test VM to generate a whole town.
    private void queued(CompletableFuture<CityPlan> plan) throws Exception {
        var field=CampaignCitySiege.class.getDeclaredField("REPLAN");
        field.setAccessible(true);
        ((CompletableFuture<?>[])field.get(null))[SLOT]=plan;
    }

    @Test(timeout=5000) public void pendingPlanCannotBlockCirclesOrReload() throws Exception {
        var release=new CountDownLatch(1);
        var job=CampaignCityBuild.pool().submit(()->release.await(8,TimeUnit.SECONDS));
        var pending=new CompletableFuture<CityPlan>();
        try {
            queued(pending);
            assertNull(at(0,false));
            assertNull(at(59,false));
            var sec=at(60,false);
            assertEquals(5,sec.zones.size());
            assertTrue(sec.zones.get(0).z>0);
            assertSame(sec,at(80,false));
            int[] saved=siege.seeds.get(SLOT);
            assertArrayEquals(SiegeSeeds.pack(sec.zones),saved);
            assertFalse(pending.isDone());
            assertFalse(job.isDone());
            CampaignCitySiege.clear();
            assertArrayEquals(saved,SiegeSeeds.pack(CampaignCitySiege.cutFromSeeds(siege,cd,SLOT).zones));
            assertFalse(job.isDone());
            pending.complete(new CityPlan(0,0,200));
            assertSame(CampaignCitySiege.cutFromSeeds(siege,cd,SLOT),at(90,false));
        } finally {release.countDown();}
    }

    @Test public void alreadyPresentStartsImmediately() throws Exception {
        var pending=new CompletableFuture<CityPlan>();
        queued(pending);
        var sec=at(0,true);
        assertEquals(5,sec.zones.size());
        assertFalse(pending.isDone());
        assertFalse(siege.territory.ready(SLOT));
        var late=new CityPlan(0,0,200);
        late.street.put(CityPlan.cell(0,0),72);
        pending.complete(late);
        assertSame(sec,at(100,false));
        assertEquals(64,sec.zones.get(2).level);
    }

    @Test public void availableStreetMapAndFiveSecondScoringArePreserved() throws Exception {
        var plan=new CityPlan(0,0,200);
        plan.street.put(CityPlan.cell(0,0),72);
        queued(CompletableFuture.completedFuture(plan));
        var sec=at(0,true);
        assertEquals(72,sec.zones.get(2).level);
        SiegeCity city=SiegeCity.of(SLOT,false,sec,0,0,1);
        city.conquest=true;
        city.cap[2].holder=SiegeCapture.OURS;
        city.cap[2].v=1;
        assertEquals(1800,city.remainingSec,0);
        int[] team={0,0,1,0,0}, enemies=new int[5];
        city.step(team,enemies,true,true,4);
        assertEquals(0,city.scoreOurs);
        city.step(team,enemies,true,true,1);
        assertEquals(1,city.scoreOurs);
        assertEquals(1795,city.remainingSec,0);
    }

    @Test public void missingOrFailedStreetPlanFallsBackWithoutWaiting() throws Exception {
        cd.radius[SLOT]=120;
        assertEquals(3,at(0,false).zones.size());
        CampaignCitySiege.startLayout(siege,SLOT,0);
        queued(CompletableFuture.failedFuture(new IllegalStateException("test failure")));
        assertEquals(3,at(0,false).zones.size());
    }

    @Test public void brokenSeedsRestoreAxisTimerAndScore(){
        var sec=at(0,true);
        SiegeCity original=SiegeCity.of(SLOT,false,sec,0,0,1);
        original.headquarters(0,0,200,Math.PI/2);
        original.conquest=true;
        original.cap[1].holder=SiegeCapture.OURS;
        original.scoreOurs=75;
        original.scoreFoe=42;
        original.remainingSec=948;
        int[] state=original.pack();
        siege.siege.put(SLOT,state);
        for(int[] damaged:new int[][]{null,new int[]{1,2},SiegeSeeds.pack(SiegeSeeds.fallback(0,0,120,64))}){
            CampaignCitySiege.clear();
            if(damaged==null)siege.seeds.remove(SLOT);
            else siege.seeds.put(SLOT,damaged);
            var restored=CampaignCitySiege.cutFromSeeds(siege,cd,SLOT);
            assertArrayEquals(SiegeSeeds.pack(sec.zones),SiegeSeeds.pack(restored.zones));
            SiegeCity city=SiegeCity.of(SLOT,false,restored,0,0,1);
            assertTrue(city.unpack(state));
            assertArrayEquals(state,city.pack());
        }
    }
}
