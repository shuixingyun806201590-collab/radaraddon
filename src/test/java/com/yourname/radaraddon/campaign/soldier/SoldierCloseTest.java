package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.*;

public class SoldierCloseTest {
    private static final Vec3 EYE = new Vec3(0,1.62,0), AIM = new Vec3(0,1.1,10);

    @Test public void threeNearestDistinctContactsIncludeTwelveBlocks() {
        String[] out = new String[3];
        double[] ranks = new double[3];
        int n = SoldierBodies.insertClose(out,ranks,0,"edge",144);
        assertEquals(1,n);
        assertEquals(1,SoldierBodies.insertClose(out,ranks,n,"outside",144.01));
        assertEquals(1,SoldierBodies.insertClose(out,ranks,n,"invalid",Double.NaN));
        n = SoldierBodies.insertClose(out,ranks,n,"first",1);
        n = SoldierBodies.insertClose(out,ranks,n,"second",4);
        n = SoldierBodies.insertClose(out,ranks,n,"first",1);
        n = SoldierBodies.insertClose(out,ranks,n,"third",9);
        assertEquals(3,n);
        assertArrayEquals(new String[]{"first","second","third"},out);
        assertArrayEquals(new double[]{1,4,9},ranks,0);
    }

    @Test public void reuseStartsWithAnEmptyRankingAndHandlesTies() {
        String[] out = new String[2];
        double[] ranks = {0,1,4};
        int n = SoldierBodies.insertClose(out,ranks,0,"left",9);
        n = SoldierBodies.insertClose(out,ranks,n,"right",9);
        assertEquals(2,SoldierBodies.insertClose(out,ranks,n,"far",25));
        assertArrayEquals(new String[]{"left","right"},out);
        assertEquals(0,SoldierBodies.insertClose(new String[0],ranks,0,"none",9));
    }

    @Test public void narrowStreetAndProneMateDoNotShutDownEveryRifle() {
        assertFalse(SoldierBodies.crosses(EYE,AIM,new AABB(.36,0,4,.96,1.8,4.6),true));
        assertFalse(SoldierBodies.crosses(EYE,AIM,new AABB(-.3,0,4,.3,.64,4.6),true));
        assertTrue(SoldierBodies.crosses(EYE,AIM,new AABB(-.3,0,4,.3,1.8,4.6),true));
        assertTrue(SoldierBodies.crosses(EYE,AIM,new AABB(.08,0,4,.68,1.8,4.6),true));
    }

    @Test public void shoulderAndRaisedMuzzleFollowTheirOwnHeight() {
        var crouching = new AABB(-.3,0,1,.3,1.28,1.6);
        assertTrue(SoldierBodies.crosses(EYE,AIM,crouching,true));
        assertFalse(SoldierBodies.crosses(EYE,AIM,crouching,false));
    }

    @Test public void behindEitherEndpointAndAwayFromDiagonalAreClear() {
        assertFalse(SoldierBodies.crosses(EYE,AIM,new AABB(-.3,0,-1,.3,1.8,-.4),true));
        assertFalse(SoldierBodies.crosses(EYE,AIM,new AABB(-.3,0,10.2,.3,1.8,10.8),true));
        var diagonal = new Vec3(-7,1,7);
        assertTrue(SoldierBodies.crosses(EYE,diagonal,new AABB(-3.3,0,2.7,-2.7,1.8,3.3),true));
        assertFalse(SoldierBodies.crosses(EYE,diagonal,new AABB(-3.3,0,4,-2.7,1.8,4.6),true));
        assertFalse(SoldierBodies.crosses(EYE,EYE,new AABB(-.3,0,-.3,.3,1.8,.3),false));
    }
}
