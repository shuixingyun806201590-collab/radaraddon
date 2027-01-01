package com.yourname.radaraddon.bread.block;

import org.junit.Test;

import static org.junit.Assert.*;

public class BreadHmgTickerTest {
    @Test public void restoredShotTimeKeepsThreeTickSpacingEvenWithDuplicateCalls() {
        long last=100;
        int shots=0;
        for(long now=100;now<=109;now++) {
            for(int call=0;call<2;call++) {
                if(BreadHmgRules.cooled(now,last,3)) {
                    last=now;
                    shots++;
                }
            }
        }
        assertEquals(3,shots);
        assertEquals(109,last);
        assertFalse(BreadHmgRules.cooled(99,100,3));
        assertTrue(BreadHmgRules.cooled(0,Long.MIN_VALUE,3));
    }

    @Test public void unattendedGunUsesItsOwnBoxAndOnlyFiresWhilePowered() {
        int belt=BreadHmgRules.reloadTake(0,1,0);
        assertEquals(150,belt);
        assertEquals(0,BreadHmgRules.reloadTake(belt,1,0));
        assertTrue(BreadHmgRules.mayFire(true,false,belt,false,false));
        assertFalse(BreadHmgRules.mayFire(false,true,belt,false,false));
        assertFalse(BreadHmgRules.mayFire(true,false,belt,true,false));
        assertFalse(BreadHmgRules.mayFire(true,false,belt,false,true));
        assertFalse(BreadHmgRules.mayFire(true,false,0,false,false));
    }
}
