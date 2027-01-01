package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import static org.junit.Assert.*;

public class WonderAtmosphereTest {
    @Rule public TemporaryFolder local = new TemporaryFolder();

    @Test public void onlyDawnAndRainLeaveAValleyBank() {
        var state = new WonderAtmosphereState();
        for (int i=0;i<90;i++) state.tick(6000,0,false,false);
        assertEquals(0,state.mist(),0);
        for (int i=0;i<90;i++) state.tick(23990,0,false,false);
        assertTrue(state.mist()>.95);
        for (int i=0;i<100;i++) state.tick(2300,0,false,false);
        assertEquals(0,state.mist(),0);
        for (int i=0;i<160;i++) state.tick(6000,.5f,false,false);
        assertEquals(0,state.mist(),0);
        for (int i=0;i<2400;i++) state.tick(6000,0,false,false);
        assertTrue(state.mist()>.5);
        for (int i=0;i<660;i++) state.tick(6000,0,false,false);
        assertEquals(0,state.mist(),0);
        for (int i=0;i<160;i++) state.tick(6000,.5f,false,false);
        state.tick(6000,0,false,true);
        for (int i=0;i<160;i++) state.tick(6000,0,false,false);
        assertEquals(0,state.mist(),0);
    }

    @Test public void alertsSuppressCaptionsAndSmallParticlesWithoutClearingMist() {
        var state = new WonderAtmosphereState();
        for (int i=0;i<100;i++) state.tick(0,0,false,false);
        state.combat();
        assertTrue(state.suppressed());
        for (int i=0;i<120;i++) state.tick(0,0,true,false);
        assertTrue(state.suppressed());
        assertTrue(state.mist()>.95);
        for (int i=0;i<65;i++) state.tick(0,0,false,false);
        assertFalse(state.suppressed());
        assertEquals(1,WonderAtmosphereState.stride(16_000_000));
        assertEquals(2,WonderAtmosphereState.stride(16_000_001));
        assertEquals(0,WonderAtmosphereState.alpha(0),0);
        assertEquals(1,WonderAtmosphereState.alpha(25),0);
        assertEquals(0,WonderAtmosphereState.alpha(70),0);
    }

    @Test public void everySiteIsDiscoveredOnceInACircularEnvelopeEvenAtBit63() {
        var sites = new WonderLandmark[64];
        for (int i=0;i<64;i++) sites[i] = new WonderLandmark(i,i*2000,72,0,216,180,0,0,0);
        long seen = 0;
        for (int i=0;i<64;i++) {
            assertNull(WonderAtmosphereState.entered(sites,i*2000+600,600,seen));
            assertSame(sites[i], WonderAtmosphereState.entered(sites,i*2000+666,0,seen));
            seen |= 1L << i;
            assertNull(WonderAtmosphereState.entered(sites,i*2000,0,seen));
        }
        assertEquals(-1L,seen);
    }

    @Test(timeout=8000) public void journalCoalescesAndIsolatesSaves() throws Exception {
        var root=local.getRoot().toPath();
        var journal=new WonderVisits();
        journal.open(root,100);
        while (!journal.ready()) Thread.sleep(1);
        for (int i=0;i<64;i+=3) journal.mark(i);
        long expected = journal.seen();
        journal.close();
        assertEquals(8,Files.size(root.resolve("radaraddon/wonder-visits/64.bin")));
        journal.open(root,101);
        while (!journal.ready()) Thread.sleep(1);
        assertEquals(0,journal.seen());
        journal.open(root,100);
        while (!journal.ready()) Thread.sleep(1);
        assertEquals(expected,journal.seen());
        journal.close();
    }
}
