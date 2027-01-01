package com.yourname.radaraddon.campaign.siege;

import org.junit.Test;
import static org.junit.Assert.*;

public class SiegeDeploymentTest {
    @Test public void defendersUseEnemyArcAndKeepAllSafetyVetoes(){
        var layout=SiegeSeeds.layout((x,z)->70,0,0,320,0);
        assertNotNull(layout);
        var town=new SiegeTankTown(1,SiegeSectors.circles(layout));
        town.cx=town.cz=.5;town.radius=320;
        double[] primary={88,44};
        double[] regular=SiegeSpotCheck.deployment(town,primary,false);
        double[] heavy=SiegeSpotCheck.deployment(town,primary,true);
        assertEquals(heavy.length+2,regular.length);
        assertEquals(88,regular[0],0);
        assertEquals(layout.enemy.x+.5,heavy[0],0);
        var pad=new SiegeRoadPad(11,11,7,5,5);
        for(int i=2;i<heavy.length;i+=2){
            int x=(int)Math.floor(heavy[i]),z=(int)Math.floor(heavy[i+1]);
            assertTrue(pad.rearClear(town,x,z));
            assertFalse(pad.rearClear(town,-x,-z));
        }
        assertFalse(pad.rearClear(town,layout.friendly.x,layout.friendly.z));
        assertFalse(pad.rearClear(town,0,0));
        assertEquals(SiegeSpotCheck.OUTSIDE,SiegeSpotCheck.location(false,60,60,60));
        assertEquals(SiegeSpotCheck.PLAYER,SiegeSpotCheck.location(true,60,60,39));
        assertEquals(SiegeSpotCheck.OK,SiegeSpotCheck.location(true,60,60,40));
        assertEquals(SiegeSpotCheck.NODE,SiegeSpotCheck.location(true,46,60,60));
        assertEquals(SiegeSpotCheck.SPAWN,SiegeSpotCheck.location(true,60,46,60));
    }

    @Test public void clearanceIsForEveryColumnAndUnloadedIsNeverAPad(){
        var pad=new SiegeRoadPad(11,11,7,5,5);
        var p=SiegeSpotPatch.around(0,0,0,pad.reach());
        var counts=new int[SiegeSpotCheck.CODE.length];
        assertEquals(Integer.MIN_VALUE,pad.floor(p,0,0,64,2,counts));
        assertEquals(1,counts[SiegeSpotCheck.UNLOADED]);
        for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)p.set(x,z,64,true,80);
        assertEquals(64,pad.floor(p,0,0,64));
        p.set(6,6,64,true,69);
        assertEquals(Integer.MIN_VALUE,pad.floor(p,0,0,64,2,counts));
        assertEquals(1,counts[SiegeSpotCheck.COVERED]);
        p.set(6,6,62,true,80);
        assertEquals(Integer.MIN_VALUE,pad.floor(p,0,0,64,1,counts));
        assertEquals(1,counts[SiegeSpotCheck.UNEVEN]);
        assertEquals(64,pad.floor(p,0,0,64,2,counts));
        p.set(6,6,64,false,80);
        assertEquals(Integer.MIN_VALUE,pad.floor(p,0,0,64,2,counts));
        assertEquals(1,counts[SiegeSpotCheck.ROOF]);
    }
}
