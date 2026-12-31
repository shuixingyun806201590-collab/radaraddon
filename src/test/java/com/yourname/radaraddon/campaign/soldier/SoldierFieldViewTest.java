package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.soldier.client.SoldierStride;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.network.SiegeFxPacket.*;

public class SoldierFieldViewTest {
    @Test public void fullStrideAndLowAlternatingSlicesLoopWithoutIdleDrift(){
        int[] starts={SoldierStride.WALK,SoldierStride.LOW,SoldierStride.CRAWL,SoldierStride.READY};
        for(int stance=0;stance<4;stance++){
            int count=stance==0?4:2;
            for(int i=0;i<128;i++){
                double phase=i/64.;
                assertEquals(starts[stance]+(i%64)*count/64,SoldierStride.frame(stance,false,false,phase,true));
                assertEquals(stance,SoldierStride.frame(stance,false,false,phase,false));
            }
        }
        assertTrue(SoldierStride.cycleLength(2)<SoldierStride.cycleLength(1));
        assertTrue(SoldierStride.cycleLength(1)<SoldierStride.cycleLength(0));
    }

    @Test public void snapshotIdentityOffsetsEvenRegularlySpacedSquads(){
        for(int spacing:new int[]{1,8}){
            int[] seen=new int[4];
            for(int i=0;i<64;i++){
                int id=1234+i*spacing;
                double phase=SoldierStride.phase(id);
                assertTrue(phase>=0 && phase<1);
                assertEquals(phase,SoldierStride.phase(id),0);
                seen[SoldierStride.frame(0,false,false,phase,true)-SoldierStride.WALK]++;
            }
            for(int n:seen)assertTrue(n>=8);
        }
    }

    @Test public void recoilAndShoulderingPreserveStanceAndStayInsideCache(){
        int[] aimed={3,SoldierStride.KNEEL_AIM,SoldierStride.PRONE_AIM,3};
        boolean[] seen=new boolean[SoldierStride.SIZE];
        for(int stance=0;stance<4;stance++){
            int kick=SoldierStride.KICK+(stance==3?0:stance);
            assertEquals(kick,SoldierStride.frame(stance,true,true,.1,true));
            assertEquals(kick,SoldierStride.frame(stance,false,true,.6,false));
            assertEquals(aimed[stance],SoldierStride.frame(stance,true,false,.2,false));
            assertEquals(stance,SoldierStride.frame(stance,false,false,.3,false));
            for(int flags=0;flags<8;flags++)for(int i=0;i<4;i++)
                seen[SoldierStride.frame(stance,(flags&1)!=0,(flags&2)!=0,.25*i,(flags&4)!=0)]=true;
        }
        for(boolean used:seen)assertTrue(used);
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
