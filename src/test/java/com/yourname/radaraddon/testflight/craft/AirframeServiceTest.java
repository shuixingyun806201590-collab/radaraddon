package com.yourname.radaraddon.testflight.craft;

import static org.junit.Assert.*;
import org.junit.Test;

public class AirframeServiceTest {
    @Test public void aParkedKnockoutRetainsDamageAcrossSeatsAndRecoversWithoutNewBlocks() {
        long id=901872;
        try {
            var hp=AirframeHealth.board(id,8000);
            hp.cannonHit(10,1.2);
            hp.disable(10);
            assertFalse(hp.crashed());
            assertTrue(hp.destroyed());
            assertSame(hp,AirframeHealth.board(id,8000));
            assertEquals(0,hp.thrustScale(),0);
            hp.cannonHit(35,.06);
            for(int tick=36;tick<85;tick++)assertEquals(0,hp.sample(tick,8000,true));
            assertEquals(0,hp.hp(),0);
            for(int t=0;t<200;t++){
                int cue=hp.sample(85+t,8000,true);
                assertEquals(t==0?AirframeHealth.START:t==199?AirframeHealth.END:t%20==0?AirframeHealth.USE:0,cue);
                assertEquals(0,hp.sample(85+t,8000,true));
                if(t<199){
                    assertTrue(hp.disabled());
                    assertEquals(0,hp.thrustScale(),0);
                    assertFalse(hp.warnOnce());
                }
            }
            assertFalse(hp.disabled());
            assertFalse(hp.destroyed());
            assertEquals(1,hp.hp(),0);
            assertEquals(1,hp.thrustScale(),0);
            assertEquals(0,hp.sample(285,8000,true));
        } finally {AirframeHealth.forget(id);}
    }

    @Test public void smokeAndSoundFollowPartialRepairsMovementAndNewHits() {
        var hp=new AirframeHealth();
        hp.restore(10000);
        hp.cannonHit(1,.75);
        assertTrue(hp.heavy());
        assertTrue(hp.warnOnce());
        for(int t=2;t<101;t++)assertEquals(0,hp.sample(t,10000,false));
        assertEquals(AirframeHealth.START,hp.sample(101,10000,true));
        for(int t=102;t<=140;t++)hp.sample(t,10000,true);
        assertEquals(.45,hp.hp(),1e-8);
        assertTrue(hp.light());
        assertFalse(hp.heavy());
        for(int t=141;t<=180;t++)assertEquals(0,hp.sample(t,10000,false));
        assertEquals(.45,hp.hp(),1e-8);
        assertEquals(AirframeHealth.START,hp.sample(181,10000,true));
        hp.cannonHit(182,.10);
        assertEquals(.355,hp.hp(),1e-8);
        for(int t=182;t<232;t++)assertEquals(0,hp.sample(t,10000,true));
        assertEquals(.355,hp.hp(),1e-8);
        assertEquals(AirframeHealth.START,hp.sample(232,10000,true));
        for(int t=233;t<360;t++)hp.sample(t,10000,true);
        assertEquals(AirframeHealth.END,hp.sample(360,10000,true));
        assertEquals(1,hp.hp(),0);
        assertFalse(hp.heavy() || hp.light() || hp.recent(360));
        hp.cannonHit(361,.65);
        assertTrue(hp.warnOnce());
    }

    @Test public void lightDamageRepairsInThreeSecondsAndRebasesMass() {
        var hp=new AirframeHealth();
        hp.restore(10000);
        hp.damage(1,false,5);
        hp.cannonHit(1,.30);
        hp.sample(2,9000,false);
        assertEquals(.70,hp.hp(),1e-8);
        for(int t=51;t<110;t++)hp.sample(t,9000,true);
        assertEquals(AirframeHealth.END,hp.sample(110,9000,true));
        hp.cannonHit(111,.01);
        hp.sample(112,8595,false);
        assertEquals(.9,hp.hp(),1e-8);
    }

    @Test public void anAirborneLossCannotRepairOrTurnIntoGroundDamage() {
        var hp=new AirframeHealth();
        hp.restore(10000);
        hp.crash();
        hp.disable(10);
        for(int t=0;t<400;t++)assertEquals(0,hp.sample(t,10000,true));
        hp.restore(10000);
        assertTrue(hp.crashed() && hp.destroyed());
        assertFalse(hp.disabled());
    }
}
