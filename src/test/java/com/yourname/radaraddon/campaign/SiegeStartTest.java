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
        cd.heights[SLOT]=new com.yourname.radaraddon.campaign.city.CityHeights(-220,-220,441,63);
        java.util.Arrays.fill(cd.heights[SLOT].ground,64);
        CampaignCitySiege.startLayout(siege,SLOT,Math.PI/2);
    }

    @After public void reset(){CampaignCitySiege.clear();}

    private SiegeSectors at(long tick,boolean immediate){
        d.clock=tick;
        return CampaignCitySiege.sectors(null,d,cd,siege,SLOT,immediate);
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
            assertArrayEquals(saved,SiegeSeeds.pack(CampaignCitySiege.cutFromSeeds(null,siege,cd,SLOT).zones));
            assertFalse(job.isDone());
            pending.complete(new CityPlan(0,0,200));
            assertSame(CampaignCitySiege.cutFromSeeds(null,siege,cd,SLOT),at(90,false));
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
        java.util.Arrays.fill(cd.heights[SLOT].ground,71);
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
        cd.heights[SLOT]=null;
        cd.charts[SLOT]=new net.minecraft.nbt.CompoundTag();
        cd.charts[SLOT].putInt("extent",168);
        cd.charts[SLOT].putByteArray("tile",new byte[OperationGeometry.SIZE*OperationGeometry.SIZE]);
        assertEquals(3,at(0,false).zones.size());
        CampaignCitySiege.startLayout(siege,SLOT,0);
        queued(CompletableFuture.failedFuture(new IllegalStateException("test failure")));
        assertEquals(3,at(0,false).zones.size());
    }

    @Test public void brokenSeedsRestoreAxisTimerAndScore(){
        var sec=at(0,true);
        SiegeCity original=SiegeCity.of(SLOT,false,sec,0,0,1);
        original.conquest=true;
        original.cap[1].holder=SiegeCapture.OURS;
        original.scoreOurs=75;
        original.scoreFoe=42;
        original.remainingSec=948;
        int[] state=original.pack();
        siege.siege.put(SLOT,state);
        for(int[] damaged:new int[][]{null,new int[]{1,2},SiegeSeeds.pack(sec.zones.subList(0,3))}){
            CampaignCitySiege.clear();
            if(damaged==null)siege.seeds.remove(SLOT);
            else siege.seeds.put(SLOT,damaged);
            var restored=CampaignCitySiege.cutFromSeeds(null,siege,cd,SLOT);
            assertArrayEquals(SiegeSeeds.pack(sec.zones),SiegeSeeds.pack(restored.zones));
            SiegeCity city=SiegeCity.of(SLOT,false,restored,0,0,1);
            assertTrue(city.unpack(state));
            assertArrayEquals(state,city.pack());
        }
    }

    @Test public void fourObjectivesAndAsymmetricBasesSurviveReload() throws Exception {
        cd.radius[SLOT]=140;
        queued(CompletableFuture.completedFuture(null));
        var sec=at(0,true);
        assertEquals(4,sec.zones.size());
        var city=SiegeCity.of(SLOT,false,sec,0,0,1);
        city.friendlyHqX+=2;
        city.scoreOurs=44;
        city.remainingSec=736;
        int[] saved=city.pack();
        assertEquals(4,SiegeCity.savedCount(saved));
        siege.siege.put(SLOT,saved);
        CampaignCitySiege.clear();
        var again=CampaignCitySiege.cutFromSeeds(null,siege,cd,SLOT);
        assertEquals(4,again.zones.size());
        var copy=SiegeCity.of(SLOT,false,again,0,0,1);
        assertTrue(copy.restore(saved,again.layout));
        assertArrayEquals(saved,copy.pack());
        assertArrayEquals(SiegeSeeds.pack(sec.zones),SiegeSeeds.pack(again.zones));
    }

    @Test public void floodedLegacySitesMoveWithoutLosingTally() throws Exception {
        queued(CompletableFuture.completedFuture(null));
        var sec=at(0,true);
        var city=SiegeCity.of(SLOT,false,sec,0,0,1);
        city.scoreOurs=128;city.scoreFoe=44;city.remainingSec=650;
        city.cap[2].holder=SiegeCapture.OURS;
        int[] saved=city.pack();
        siege.siege.put(SLOT,saved);
        CampaignCitySiege.clear();
        var map=cd.heights[SLOT];
        for(int x=-200;x<=200;x++)for(int z=-200;z<=200;z++)
            if(z>48 || x>92)map.set(x,z,41,63);
        var repaired=CampaignCitySiege.cutFromSeeds(null,siege,cd,SLOT);
        assertNotNull(repaired);
        var copy=SiegeCity.of(SLOT,false,repaired,0,0,1);
        assertTrue(copy.restore(saved,repaired.layout));
        assertFalse(map.wet(copy.friendlyHqX,copy.friendlyHqZ));
        assertFalse(map.wet(copy.enemyHqX,copy.enemyHqZ));
        for(var point:repaired.zones)assertFalse(map.wet(point.x,point.z));
        assertEquals(128,copy.scoreOurs);
        assertEquals(44,copy.scoreFoe);
        assertEquals(650,copy.remainingSec,0);
        assertEquals(SiegeCapture.OURS,copy.cap[copy.sectors/2].holder);
    }

    @Test public void smallerTownKeepsClockAndCentreOwnership() throws Exception {
        queued(CompletableFuture.completedFuture(null));
        var original=SiegeCity.of(SLOT,false,at(0,true),0,0,1);
        original.cap[2].holder=SiegeCapture.OURS;
        original.scoreFoe=31;
        original.remainingSec=450;
        int[] saved=original.pack();
        cd.radius[SLOT]=120;
        CampaignCitySiege.startLayout(siege,SLOT,0);
        queued(CompletableFuture.completedFuture(null));
        var sec=at(5,true);
        var reduced=SiegeCity.of(SLOT,false,sec,0,0,1);
        assertTrue(reduced.restore(saved,sec.layout));
        assertEquals(3,reduced.sectors);
        assertEquals(SiegeCapture.OURS,reduced.cap[1].holder);
        assertEquals(450,reduced.remainingSec,0);
        assertEquals(31,reduced.scoreFoe);
    }

    @Test public void noEvidenceCannotStartAnOceanBattle() throws Exception {
        cd.heights[SLOT]=null;
        queued(CompletableFuture.completedFuture(null));
        assertNull(at(0,true));
        assertFalse(siege.seeds.containsKey(SLOT));
    }
}
