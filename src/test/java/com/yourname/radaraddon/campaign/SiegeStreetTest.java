package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.*;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.util.List;
import static org.junit.Assert.*;

public class SiegeStreetTest {
    private static final SiegeTerrain TOWN=new SiegeTerrain(){
        public int height(int x,int z){return 70;}
        public int priority(int x,int z){
            if(x*x+z*z<=18*18)return 4;
            return Math.abs(x%28)<=4 || Math.abs(z%28)<=4?3:0;
        }
    };

    private static SiegeSectors town(int n){
        return SiegeSectors.circles(SiegeSeeds.layout(TOWN,0,0,320,0,320,List.of(),null,null,n));
    }

    private static void plan(SiegeCommander cmd,SiegeCity city,SiegeSectors sec,SiegeTally tally,Vec3 at){
        cmd.begin();
        for(int i=0;i<20;i++)cmd.observe(i,at.x,at.z);
        cmd.plan(city,sec,tally,new int[city.sectors]);
    }

    @Test public void bothArmiesKeepTwoSquadsPerPointAndSendTheRestThroughTown(){
        for(int n=3;n<=5;n++){
            var sec=town(n);
            var formation=new SiegeFormation(sec,TOWN);
            var city=SiegeCity.of(0,false,sec,0,0,1);
            city.conquest=true;
            int[] seeds=SiegeSeeds.pack(sec.zones),saved=city.pack();
            var tally=new SiegeTally(n);
            plan(city.ours,city,sec,tally,new Vec3(320,71,0));
            plan(city.foe,city,sec,tally,new Vec3(-320,71,0));
            formation.advance(city);
            for(boolean ally:new boolean[]{true,false}){
                var cmd=ally?city.ours:city.foe;
                int[] direct=new int[n];
                int urban=0,reserves=0,plaza=0;
                for(int id=0;id<20;id++){
                    Vec3 point=formation.streetGoal(ally,cmd,id);
                    if(point==null){direct[cmd.target(id)]++;continue;}
                    assertSame(point,formation.streetGoal(ally,cmd,id));
                    int rank=TOWN.priority((int)Math.floor(point.x),(int)Math.floor(point.z));
                    assertTrue(rank>=3);
                    if(rank==4)plaza++;
                    if(cmd.target(id)<0)reserves++;
                    urban++;
                }
                for(int count:direct)assertEquals(2,count);
                assertEquals(20-2*n,urban);
                assertEquals(n==3?5:0,reserves);
                assertTrue(plaza>0);
                assertNull(formation.streetGoal(ally,cmd,1234));
            }
            assertArrayEquals(seeds,SiegeSeeds.pack(sec.zones));
            assertArrayEquals(saved,city.pack());
        }
    }

    @Test public void securePatrolLeavesTheSquareAndReturnsToAnAttackedPoint(){
        var sec=town(5);
        var formation=new SiegeFormation(sec,TOWN);
        var city=SiegeCity.of(0,false,sec,0,0,1);
        city.conquest=true;
        for(var cap:city.cap){cap.holder=1;cap.v=1;}
        var tally=new SiegeTally(5);
        var cmd=city.ours;
        plan(cmd,city,sec,tally,new Vec3(320,71,0));
        formation.advance(city);
        int id=0;
        while(id<20 && (cmd.target(id)!=0 || formation.streetGoal(true,cmd,id)==null))id++;
        assertTrue(id<20);
        Vec3 first=formation.streetGoal(true,cmd,id);
        boolean onStreet=false;
        for(int step=0;step<4;step++){
            Vec3 next=formation.streetGoal(true,cmd,id);
            if(Math.hypot(next.x,next.z)>45)onStreet=true;
            city.clock++;
            plan(cmd,city,sec,tally,next);
            formation.advance(city);
            assertEquals(0,cmd.target(id));
            assertNotEquals(next,formation.streetGoal(true,cmd,id));
        }
        assertNotNull(first);
        assertTrue(onStreet);
        tally.enemies[0]=1;
        city.clock++;
        plan(cmd,city,sec,tally,first);
        formation.advance(city);
        assertEquals(0,cmd.target(id));
        assertNull(formation.streetGoal(true,cmd,id));
    }

    @Test public void oldOuterRingSaveKeepsBothSidesInTheRealCentreEvenAfterAllPointsSeeCombat(){
        int cx=1152,cz=-1728;
        SiegeTerrain terrain=new SiegeTerrain(){
            public int height(int x,int z){return 70;}
            public int priority(int x,int z){return TOWN.priority(x-cx,z-cz);}
        };
        var old=new java.util.ArrayList<SiegeZone>();
        for(int k=0;k<5;k++){
            double angle=2*Math.PI*k/5;
            old.add(new SiegeZone(k==2?SiegeZone.SQUARE:SiegeZone.HOME,"ABCDE".substring(k,k+1),
                    cx+(int)Math.round(205*Math.cos(angle)),cz+(int)Math.round(205*Math.sin(angle)),70));
        }
        var sec=SiegeSectors.circles(SiegeSeeds.layout(terrain,cx,cz,320,0,320,old,null,null,5));
        assertArrayEquals(SiegeSeeds.pack(old),SiegeSeeds.pack(sec.zones));
        var formation=new SiegeFormation(sec,terrain);
        var city=SiegeCity.of(0,false,sec,cx,cz,1);
        city.conquest=true;
        var tally=new SiegeTally(5);
        java.util.Arrays.fill(tally.players,1);
        java.util.Arrays.fill(tally.enemies,1);
        for(boolean ally:new boolean[]{true,false}){
            SiegeCommander cmd=ally?city.ours:city.foe;
            plan(cmd,city,sec,tally,new Vec3(cx+(ally?320:-320),71,cz));
            formation.advance(city);
            int atSquare=0;
            for(int i=0;i<20;i++){
                Vec3 p=formation.streetGoal(ally,cmd,i);
                if(p!=null && Math.hypot(p.x-cx,p.z-cz)<20)atSquare++;
            }
            assertTrue(atSquare>=5);
            // Even when the assault elements arrive, one squad per contested point keeps patrolling.
            cmd.begin();
            for(int i=0;i<20;i++){
                var target=sec.zones.get(cmd.target(i));
                cmd.observe(i,target.x,target.z);
            }
            city.clock++;
            cmd.plan(city,sec,tally,new int[5]);
            formation.advance(city);
            int patrolling=0;
            for(int i=0;i<20;i++)if(formation.streetGoal(ally,cmd,i)!=null)patrolling++;
            assertEquals(5,patrolling);
        }
        assertArrayEquals(SiegeSeeds.pack(old),SiegeSeeds.pack(sec.zones));
    }

    @Test public void anAssaultDoesNotLoopAndInvalidGroundOrDefenceUsesOriginalGoals(){
        var sec=town(5);
        var formation=new SiegeFormation(sec,TOWN);
        var city=SiegeCity.of(0,false,sec,0,0,1);
        var tally=new SiegeTally(5);
        var base=new Vec3(-320,71,0);
        plan(city.foe,city,sec,tally,base);
        formation.advance(city);
        for(int i=0;i<20;i++)assertNull(formation.streetGoal(false,city.foe,i));
        city.conquest=true;
        plan(city.foe,city,sec,tally,base);
        formation.advance(city);
        var blocked=new SiegeFormation(sec,(x,z)->Integer.MIN_VALUE);
        blocked.advance(city);
        for(int i=0;i<20;i++)assertNull(blocked.streetGoal(false,city.foe,i));
        for(int step=0;step<4;step++){
            city.clock+=600;
            plan(city.foe,city,sec,tally,base);
            formation.advance(city);
        }
        for(int i=0;i<20;i++)assertNull(formation.streetGoal(false,city.foe,i));
    }
}
