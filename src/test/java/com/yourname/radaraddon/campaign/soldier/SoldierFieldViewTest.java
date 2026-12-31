package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.soldier.client.SoldierStride;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.network.SiegeFxPacket.*;

public class SoldierFieldViewTest {
    @Test public void eightStepsAndIdle(){
        for(int stance:new int[]{0,1,3}){
            boolean[] used=new boolean[SoldierStride.SIZE];
            int base=stance==3?SoldierStride.READY:stance==1?SoldierStride.LOW:SoldierStride.WALK;
            for(int i=0;i<8;i++){
                int frame=SoldierStride.frame(stance,false,.3*i+.02,true);
                assertEquals(base+i,frame);
                assertFalse(used[frame]);used[frame]=true;
                assertEquals(stance,SoldierStride.frame(stance,false,i,false));
            }
            assertEquals(base,SoldierStride.frame(stance,false,2.42,true));
        }
    }

    @Test public void fireDoesNotLiftProneOrCrouchedBodies(){
        assertEquals(3,SoldierStride.frame(0,true,0,false));
        assertEquals(SoldierStride.READY,SoldierStride.frame(0,true,0,true));
        assertEquals(1,SoldierStride.frame(1,true,0,false));
        assertEquals(2,SoldierStride.frame(2,true,0,true));
    }

    @Test public void preserveNearbyFireSlotsAndCooldowns(){
        var budget=new BattleBudget();
        for(int i=0;i<100;i++)assertEquals(i<2,budget.allow(1,SHOT,0,true));
        assertTrue(budget.allow(1,SHOT,0));
        assertTrue(budget.allow(1,SHOT,0));
        assertFalse(budget.allow(1,SHOT,0));
        assertTrue(budget.allow(1,SHOT,MG));
        assertTrue(budget.allow(1,SHOT,MG));
        assertFalse(budget.allow(1,SHOT,MG));
        assertTrue(budget.allow(2,SHOT,0,true));
        assertTrue(budget.allow(2,WHISTLE,0));
        assertFalse(budget.allow(261,WHISTLE,0));
        assertTrue(budget.allow(262,WHISTLE,0));
    }
}
