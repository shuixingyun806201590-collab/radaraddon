package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class SoldierBodiesTest {
    @Before @After public void clear(){SoldierPathBudget.clear();}

    private static List<Integer> candidates(){
        var sorted=new ArrayList<Integer>();
        double[] ranks=new double[SoldierPathBudget.NPC_CANDIDATES];
        for(int i=40;i>=1;i--){
            SoldierBodies.insert(sorted,ranks,i,i*i);
            SoldierBodies.insert(sorted,ranks,i,i*i);
        }
        assertEquals(16,sorted.size());
        for(int i=0;i<16;i++)assertEquals(i+1,sorted.get(i).intValue());
        return sorted;
    }

    @Test public void fourHiddenDoNotExcludeTheNextVisibleTargets(){
        var seen=new ArrayList<Integer>();
        SoldierBodies.scan(candidates(),40,80,i->i>4 && seen.add(i));
        assertEquals(List.of(5,6,7),seen);
        assertEquals(7,SoldierPathBudget.rays(40));
    }

    @Test public void openStreetDoesNotReserveAnEntireShortlist(){
        var seen=new ArrayList<Integer>();
        SoldierBodies.scan(candidates(),50,0,seen::add);
        assertEquals(List.of(1,2,3),seen);
        assertEquals(3,SoldierPathBudget.rays(50));
        SoldierBodies.scan(candidates(),51,0,i->false);
        assertEquals(16,SoldierPathBudget.rays(51));
    }

    @Test public void worldBudgetStopsScanBeforeTheNextRay(){
        assertTrue(SoldierPathBudget.ray(60,SoldierPathBudget.RAYS_PER_TICK-2,0));
        var checked=new ArrayList<Integer>();
        SoldierBodies.scan(candidates(),60,0,i->{checked.add(i);return false;});
        assertEquals(List.of(1,2),checked);
        assertEquals(SoldierPathBudget.RAYS_PER_TICK,SoldierPathBudget.rays(60));
    }

    @Test public void bodiesOnTheShotOutrankEvenACrowdedNearSidewalk(){
        var sorted=new ArrayList<Integer>();
        double[] ranks=new double[SoldierFire.NPC_BODIES];
        double[] o={0,1.3,0},d={0,0,1},box=new double[6];
        for(int i=1;i<=40;i++){
            var b=new AABB(1,0,i,1.6,1.8,i+.6);
            SoldierBodies.insert(sorted,ranks,i,SoldierBodies.shotRank(o,d,b,80,box));
        }
        for(int i:new int[]{71,53,59}){
            var b=new AABB(-.3,0,i,.3,1.8,i+.6);
            SoldierBodies.insert(sorted,ranks,i,SoldierBodies.shotRank(o,d,b,80,box));
        }
        assertEquals(SoldierFire.NPC_BODIES,sorted.size());
        assertEquals(List.of(53,59,71),sorted.subList(0,3));
        assertEquals(52.9,ranks[0],1e-6);
    }
}
