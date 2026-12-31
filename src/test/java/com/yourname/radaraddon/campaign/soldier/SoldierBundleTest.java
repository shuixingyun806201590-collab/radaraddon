package com.yourname.radaraddon.campaign.soldier;

import org.junit.Test;
import static org.junit.Assert.*;

public class SoldierBundleTest {
    @Test public void shortRangeAndReloadWindow(){
        for(boolean reload:new boolean[]{false,true}){
            assertFalse(SoldierGrenadeRules.bundleRange(3.999,reload));
            assertTrue(SoldierGrenadeRules.bundleRange(4,reload));
            assertTrue(SoldierGrenadeRules.bundleRange(18,reload));
            assertEquals(reload,SoldierGrenadeRules.bundleRange(18.01,reload));
            assertEquals(reload,SoldierGrenadeRules.bundleRange(20,reload));
            assertFalse(SoldierGrenadeRules.bundleRange(20.001,reload));
            assertFalse(SoldierGrenadeRules.bundleRange(Double.NaN,reload));
        }
        assertFalse(SoldierGrenadeRules.range(4,0));
    }
    @Test public void neutralAndAlliedHullsAreProtected(){
        for(int soldier=-1;soldier<=1;soldier++)for(int armor=-1;armor<=1;armor++)
            assertEquals(soldier==1 && armor==-1 || soldier==0 && armor==1,
                    SoldierGrenadeRules.hostileHull(soldier,armor));
    }
    @Test public void raisedAimReachableBeforeFuse(){
        for(int distance:new int[]{4,9,18,20}){
            var lob=SoldierGrenadeBallistics.lob(distance,.3,false);
            assertNotNull(lob);
            assertTrue(lob[2]<SoldierGrenadeBallistics.FUSE);
            var landing=SoldierGrenadeBallistics.land(lob[0],lob[1],.3);
            assertEquals(distance,landing[0],.02);
        }
    }
    @Test public void failedOrDuplicateReleaseDoesNotSpendAnotherRound(){
        var state=new SoldierGrenadeState();
        state.provision(true);
        state.begin(1);state.cancel(2);
        assertEquals(2,state.ammo());
        assertTrue(state.begin(100));
        long now=100+SoldierGrenadePose.RELEASE;
        assertTrue(state.commitRelease(now));
        assertFalse(state.commitRelease(now));
        assertEquals(1,state.ammo());
        state.restore(0,0,now);
        assertFalse(state.provision(true));assertFalse(state.ready(now+999));
    }
    @Test public void halfStepFirstAndClearanceRequired(){
        assertEquals(1,FieldWorks.rise(i->true,i->i>=1));
        assertEquals(0,FieldWorks.rise(i->false,i->i>=1));
        assertEquals(0,FieldWorks.rise(i->true,i->true));
        assertEquals(2,FieldWorks.rise(i->true,i->i>=2));
    }
}
