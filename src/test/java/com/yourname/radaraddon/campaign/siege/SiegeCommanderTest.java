package com.yourname.radaraddon.campaign.siege;

import java.util.ArrayList;
import org.junit.Test;

import static org.junit.Assert.*;

public class SiegeCommanderTest {
    private static SiegeSectors map(int n){
        var zones=new ArrayList<SiegeZone>();
        for(int i=0;i<n;i++)zones.add(new SiegeZone(i==n/2?SiegeZone.SQUARE:SiegeZone.HOME,
                "",(i-n/2)*100,0,64));
        return SiegeSectors.circles(zones);
    }

    private static int[] muster(SiegeCommander commander,SiegeCity city,SiegeSectors map,
                                int count,int[] armor,boolean reverse){
        commander.begin();
        for(int j=0;j<count;j++){
            int id=reverse?count-1-j:j;
            // Two observations of one partially loaded squad are still one unit.
            commander.observe(id,id*3,400);
            commander.observe(id,id*3,402);
        }
        commander.plan(city,map,new SiegeTally(city.sectors),armor);
        int[] counts=new int[city.sectors];
        for(int i=0;i<count;i++){
            int p=commander.target(i);
            if(p>=0)counts[p]++;
        }
        return counts;
    }

    @Test public void twentyPerSideFillThreeFourOrFivePointsWithoutSharingAFormationSlot(){
        for(int n=3;n<=5;n++){
            var sec=map(n);
            var city=SiegeCity.of(0,false,sec,0,0,1);
            for(var cmd:new SiegeCommander[]{city.ours,city.foe}){
                int[] counts=muster(cmd,city,sec,21,new int[n],false);
                assertEquals(20,cmd.strength);
                assertEquals(-1,cmd.stagingSlot(20));
                int limit=n==5?4:5;
                for(int count:counts)assertEquals(limit,count);
                int[] targets=new int[20],slots=new int[20];
                boolean[][] taken=new boolean[n][limit];
                for(int i=0;i<20;i++){
                    targets[i]=cmd.target(i);
                    slots[i]=cmd.frontageSlot(i);
                    if(targets[i]<0){assertEquals(-1,slots[i]);continue;}
                    assertFalse(taken[targets[i]][slots[i]]);
                    taken[targets[i]][slots[i]]=true;
                }
                city.clock++;
                muster(cmd,city,sec,20,new int[n],true);
                for(int i=0;i<20;i++){
                    assertEquals(i,cmd.stagingSlot(i));
                    assertEquals(targets[i],cmd.target(i));
                    assertEquals(slots[i],cmd.frontageSlot(i));
                }
                cmd.begin();
                for(int i=20;i>0;i--)cmd.observe(i,0,400);
                cmd.plan(city,sec,new SiegeTally(n),new int[n]);
                assertEquals(20,cmd.strength);
                assertEquals(0,cmd.stagingSlot(20));
                assertEquals(-1,cmd.stagingSlot(0));
                for(int i=1;i<20;i++)assertEquals(i,cmd.stagingSlot(i));
            }
        }
    }

    @Test public void reserveEachHeldPointBeforeSendingReinforcements(){
        var sec=map(5);
        for(int side:new int[]{SiegeCapture.OURS,SiegeCapture.FOE}){
            var city=SiegeCity.of(0,false,sec,0,0,2);
            var cmd=side>0?city.ours:city.foe;
            for(int p:new int[]{0,3})city.cap[p].holder=side;
            city.cap[0].v=side;
            city.cap[3].v=side*.5;
            int[] armor={0,8,0,0,0};
            assertArrayEquals(new int[]{1,0,0,1,0},muster(cmd,city,sec,2,armor,false));
            int[] counts=muster(cmd,city,sec,11,armor,true);
            assertEquals(2,counts[0]);
            assertTrue(counts[3]>=2);
            assertTrue(counts[1]>=2);
            int guard=cmd.target(0)==0?0:1;
            city.clock=120;
            int[] shift={0,0,9,0,0};
            counts=muster(cmd,city,sec,6,shift,false);
            assertTrue(counts[0]>=1 && counts[3]>=1);
            assertEquals(0,cmd.target(guard));
        }
    }

    @Test public void preserveCommittedAssaultUntilItArrivesOrCommitmentExpires(){
        var sec=map(5);
        var city=SiegeCity.of(0,false,sec,0,0,3);
        var cmd=city.ours;
        int[] first={0,5,0,0,0},next={0,0,0,5,0};
        int[] initial=muster(cmd,city,sec,7,first,false);
        assertEquals(3,initial[1]);
        city.clock=12;
        assertArrayEquals(initial,muster(cmd,city,sec,7,next,true));
        city.clock=80;
        int[] after=muster(cmd,city,sec,7,next,true);
        assertEquals(3,after[3]);
        city.clock=160;
        cmd.begin();
        for(int i=0;i<7;i++)cmd.observe(i,sec.zones.get(cmd.target(i)).x,0);
        cmd.plan(city,sec,new SiegeTally(5),first);
        assertEquals(3,java.util.stream.IntStream.range(0,7).filter(i->cmd.target(i)==3).count());
    }

    @Test public void contestedFrontGetsOneMoreSquadWithoutStrippingTheRear(){
        var sec=map(5);
        for(int side:new int[]{1,-1}){
            var city=SiegeCity.of(0,false,sec,0,0,3);
            var cmd=side>0?city.ours:city.foe;
            city.cap[0].holder=side;
            city.cap[0].v=side;
            int[] counts=muster(cmd,city,sec,20,new int[]{0,0,8,0,0},false);
            assertEquals(5,counts[2]);
            assertTrue(counts[0]>=2);
            assertEquals(20,java.util.Arrays.stream(counts).sum());
        }
    }

    @Test public void twentySeparatePadsStayReservedUntilTimeout(){
        var sec=map(3);
        var city=SiegeCity.of(0,false,sec,0,0,4);
        var cmd=city.foe;
        muster(cmd,city,sec,0,new int[3],false);
        for(int ring:new int[]{14,6})for(int i=0;i<ring;i++){
            double radius=ring==14?32:16,angle=2*Math.PI*i/ring;
            double x=radius*Math.cos(angle),z=radius*Math.sin(angle);
            assertTrue(cmd.free(x,z));
            cmd.reserve(x,z);
        }
        assertFalse(cmd.free(32,0));
        assertFalse(cmd.free(16,0));
        city.clock=15;
        muster(cmd,city,sec,0,new int[3],false);
        assertTrue(cmd.free(32,0));
    }
}
