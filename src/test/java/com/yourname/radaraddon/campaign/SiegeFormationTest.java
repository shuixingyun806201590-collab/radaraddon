package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.*;
import org.junit.Test;

import java.util.HashSet;
import static org.junit.Assert.*;

public class SiegeFormationTest {
    private static void check(int size,int count){
        SiegeTerrain flat=(x,z)->70;
        var layout=SiegeSeeds.layout(flat,0,0,size,0,size,java.util.List.of(),null,null,count);
        assertNotNull(layout);
        var sec=SiegeSectors.circles(layout);
        assertEquals(count,sec.zones.size());
        var formation=new SiegeFormation(sec,flat);
        for(boolean ally:new boolean[]{false,true}){
            var pads=new HashSet<>();
            for(int i=0;i<20;i++)assertTrue(pads.add(formation.goal(ally,-1,i)));
        }
        for(int k=0;k<count;k++){
            var centre=sec.zones.get(k);
            if(size>=300)assertEquals(k==count/2?38:34,sec.radius[k]);
            for(int j=0;j<k;j++){
                var neighbour=sec.zones.get(j);
                assertTrue(Math.hypot(centre.x-neighbour.x,centre.z-neighbour.z)>sec.radius[j]+sec.radius[k]+5);
            }
            var posts=new HashSet<>();
            for(boolean ally:new boolean[]{false,true})for(int i=0;i<5;i++){
                var post=formation.goal(ally,k,i);
                assertTrue(posts.add(post));
                var route=formation.patrol(ally,k,i);
                assertEquals(3,route.size());
                for(double[] point:route){
                    for(int a=0;a<8;a++){
                        double angle=a*Math.PI/4;
                        assertTrue(sec.withinWatch(k,point[0]+3*Math.cos(angle),point[1]+3*Math.sin(angle)));
                    }
                }
            }
            assertFalse(sec.withinWatch(k,centre.x+.5+sec.radius[k]*.76,centre.z+.5));
        }
    }

    @Test public void formationsUseDistinctArcsAndStayInsideWatchLimit(){
        check(180,3);
        check(300,3);
        check(380,4);
        check(550,5);
    }
}
