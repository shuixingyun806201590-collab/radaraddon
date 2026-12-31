package com.yourname.radaraddon.campaign.soldier;

import java.util.function.IntBinaryOperator;
import org.junit.Test;

import static org.junit.Assert.*;

public class SoldierStreetRelayTest implements SoldierGround {
    private int missingX=Integer.MAX_VALUE;
    private int probes;
    private boolean closed;
    private static final IntBinaryOperator FIELD=(x,z)->SoldierStreetRelay.UNKNOWN;

    public boolean loaded(int x,int z){return (x>>4)!=missingX;}
    public boolean solid(int x,int y,int z){return y<65;}
    public boolean standable(int x,int y,int z){
        assertTrue(loaded(x,z));
        probes++;
        return !closed && y==65;
    }

    @Test public void onlyLongOrdersUseShortForwardLegs(){
        assertNull(SoldierStreetRelay.pick(this,0,65,0,48,0,48,0,FIELD,(x,z)->65));
        assertEquals(0,probes);
        for(int degrees=0;degrees<360;degrees+=11)for(int turn=0;turn<5;turn++){
            double a=Math.toRadians(degrees),x=-377.7,z=-50.2;
            double gx=x+49*Math.cos(a),gz=z+49*Math.sin(a);
            int[] p=SoldierStreetRelay.pick(this,x,65,z,gx,gz,48,turn,FIELD,(u,v)->65);
            assertNotNull(p);
            double leg=Math.hypot(p[0]+.5-x,p[2]+.5-z);
            assertTrue(leg>=32 && leg<=45);
            assertTrue(Math.hypot(gx-p[0]-.5,gz-p[2]-.5)<49);
        }
    }

    @Test public void choosePavementAroundBlockedFrontAndChangeSidesOnRetry(){
        IntBinaryOperator street=(x,z)->Math.abs(z)<4?SoldierStreetRelay.BLOCKED:
                z>9?64:SoldierStreetRelay.UNKNOWN;
        int[] p=SoldierStreetRelay.pick(this,.5,65,.5,500,.5,48,0,street,(x,z)->65);
        assertNotNull(p);
        assertTrue(p[2]>9);
        int[] left=SoldierStreetRelay.pick(this,.5,65,.5,500,.5,48,1,FIELD,(x,z)->65);
        int[] right=SoldierStreetRelay.pick(this,.5,65,.5,500,.5,48,2,FIELD,(x,z)->65);
        assertTrue(left[2]>0 && right[2]<0);
    }

    @Test public void unloadedChunkShrinksTheWholeNavigationWindow(){
        assertEquals(48,SoldierStreetRelay.range(this,0,0));
        missingX=3;
        int range=SoldierStreetRelay.range(this,0,0);
        assertEquals(39,range);
        int[] p=SoldierStreetRelay.pick(this,.5,65,.5,300,0,range,0,FIELD,(x,z)->65);
        assertNotNull(p);
        assertTrue(p[0]>=32 && p[0]<range);
        missingX=-3;
        assertEquals(0,SoldierStreetRelay.range(this,0,0));
        missingX=2;
        assertNull(SoldierStreetRelay.pick(this,.5,65,.5,300,0,48,0,FIELD,(x,z)->{
            assertTrue(loaded(x,z));
            return SoldierStreetRelay.BLOCKED;
        }));
    }

    @Test public void avoidRooftopsAndNeverFallBackToTheDistantDestination(){
        assertNull(SoldierStreetRelay.pick(this,0,65,0,640,0,48,0,(x,z)->64,(x,z)->68));
        assertNull(SoldierStreetRelay.pick(this,0,65,0,640,0,48,0,FIELD,(x,z)->90));
        assertEquals(0,probes);
        closed=true;
        assertNull(SoldierStreetRelay.pick(this,0,65,0,640,0,48,0,FIELD,(x,z)->65));
        assertTrue(probes>0 && probes<=27);
    }
}
