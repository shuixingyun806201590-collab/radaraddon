package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.ai.tac.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.campaign.SquadThreatMemory.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BattlefieldTacticsTest {
    static Contact mark(String name,Threat type,int x,long t){
        Vec3 pos=new Vec3(x,0,0);
        return new Contact(name,-1,null,0,BlockPos.containing(pos),type,t,Vec3.ZERO,pos,false);
    }
    @Test public void memoryAge(){
        Contact c=mark("one",Threat.INFANTRY_SQUAD,25,50);
        assertEquals(1,c.confidence(149),1e-6);
        assertEquals(.85,c.confidence(150),1e-6);
        assertTrue(c.confidence(649)>=.2 && c.confidence(650)<.2);
    }
    @Test public void priorityAndLease(){
        var b=new AirStrikeRequestBoard();
        var p=mark("p",Threat.PLAYER_HOSTILE,380,1);
        var a=mark("a",Threat.ARMOR,60,1);
        b.post(a);b.post(p);
        assertEquals(p.position(),b.claim(1,1,Vec3.ZERO,false,null,false));
        assertEquals(a.position(),b.claim(1,2,Vec3.ZERO,true,null,false));
        b.post(mark("p",Threat.PLAYER_HOSTILE,390,498));
        assertNull(b.claim(500,2,Vec3.ZERO,true,new Vec3(390,0,0),true));
        assertEquals(new Vec3(390,0,0),b.claim(501,2,Vec3.ZERO,true,null,false));
        assertNull(b.claim(1010,4,Vec3.ZERO,false,null,false));
    }
    @Test public void scoreWeights(){
        assertEquals(.30,TacticalBuildingScorer.score(1,0,0,0),1e-8);
        assertEquals(.30,TacticalBuildingScorer.score(0,1,0,0),1e-8);
        assertEquals(.25,TacticalBuildingScorer.score(0,0,1,0),1e-8);
        assertEquals(.15,TacticalBuildingScorer.score(0,0,0,1),1e-8);
    }
    @Test public void lowCover(){
        var g=new SoldierGround(){
            public boolean solid(int x,int y,int z){return x==4 && y==0 && z==0;}
            public boolean standable(int x,int y,int z){return y==0 && !solid(x,y,z);}
        };
        assertArrayEquals(new int[]{3,0,0},SoldierCover.find(g,0,0,0,20,0,false,0,0));
        assertFalse(SoldierCover.covered(g,3,0,0,-20,0));
    }
    static GaPicture flight(boolean city){
        GaPicture p=new GaPicture();p.city=city;p.hasTarget=true;p.pos=new TacV(0,130,430);
        p.vel=new TacV(0,0,55);p.nose=new TacV(0,0,1);p.agl=p.aglNear=p.aglAhead=130;
        return p;
    }
    @Test public void orbitInCityOnly(){
        for(boolean city:new boolean[]{false,true}){
            var m=new GaMemory();m.phase=GaMode.EGRESS;m.phaseSince=0;
            var p=flight(city);p.t=8;
            GaPlanner.plan(p,m);
            assertEquals(city?GaMode.ORBIT:GaMode.EGRESS,m.phase);
            if(city){
                p.t=20.1;p.pos=new TacV(0,130,900);p.nose=new TacV(0,0,-1);
                GaPlanner.plan(p,m);assertEquals(GaMode.DIVE,m.phase);
            }
        }
    }
    @Test public void diveThresholdAndTerrain(){
        for(int range:new int[]{940,960}){
            var p=flight(true);p.pos=new TacV(0,130,-range);var m=new GaMemory();
            GaPlanner.plan(p,m);
            assertEquals(range>950?GaMode.APPROACH:GaMode.DIVE,m.phase);
            p.aglNear=p.aglAhead=2;p.t=.05;
            assertEquals(GaMode.FLOOR,GaPlanner.plan(p,m).mode);
        }
    }

    @Test public void passIntervalsWithBoundedTurn(){
        // Flat terrain, 55 blocks/s cruise and a 24 degree/s turn cap. Ignore the first inbound leg.
        double min=1000,max=0;
        for(int i=0;i<8;i++){
            var p=flight(true);p.pos=new TacV(0,130,-900);p.gun=true;p.cruise=55;
            var m=new GaMemory();double last=0,angle=i*Math.PI/4;
            for(int step=0;step<4000 && m.passes<5;step++){
                p.t=step*.05;p.agl=p.aglNear=p.aglAhead=p.pos.y;
                p.entry=m.phase==GaMode.ORBIT?new TacV(900*Math.sin(angle),130,900*Math.cos(angle)):null;
                int before=m.passes;
                GaCommand c=GaPlanner.plan(p,m);
                if(m.passes>before){
                    if(before>0){min=Math.min(min,p.t-last);max=Math.max(max,p.t-last);}
                    assertTrue(p.pos.flat().len()<205);
                    last=p.t;
                }
                double yaw=Math.atan2(p.nose.x,p.nose.z),d=Math.atan2(c.dir.x,c.dir.z)-yaw;
                double arc=Math.toRadians(24)*.05;
                yaw+=Math.max(-arc,Math.min(arc,Math.atan2(Math.sin(d),Math.cos(d))));
                double pitch=Math.asin(p.nose.y);
                pitch+=Math.max(-arc,Math.min(arc,Math.asin(c.dir.y)-pitch));
                p.nose=new TacV(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
                p.vel=p.nose.scale(c.speed);p.pos=p.pos.add(p.vel.scale(.05));
            }
            assertEquals(5,m.passes);
        }
        System.out.printf("32 passes, interval %.2f..%.2f s%n",min,max);
        assertTrue(min>=25 && max<=40);
    }
}
