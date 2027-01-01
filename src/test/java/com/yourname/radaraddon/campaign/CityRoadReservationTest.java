package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.city.CitySiting;
import com.yourname.radaraddon.campaign.city.CityTerrain;
import com.yourname.radaraddon.worldgen.continent.TrunkSegment;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import org.junit.Test;
import static com.yourname.radaraddon.worldgen.continent.CityRoadFixture.network;
import static com.yourname.radaraddon.worldgen.continent.TrunkSegment.*;
import static org.junit.Assert.*;

public class CityRoadReservationTest {
    private static TrunkSegment line(int x,int z,int u,int v,int tier) {
        return new TrunkSegment(x,z,u,v,70,70,0,tier==RAIL,null,tier);
    }

    @Test public void existingTownKeepsAConnectedStreetGridBesideRoadAndRail() {
        int radius=120, n=CityHeights.span(radius), ex=-132;
        var h=new CityHeights(-n/2,-n/2,n,63);
        Arrays.fill(h.ground,70);
        var net=network(line(ex,-300,ex,300,HIGHWAY),line(93,-300,93,300,RAIL),
                line(-300,-97,300,-97,RURAL));
        CampaignCityBuild.reserveRoads(net,h,ex,0);
        assertTrue(h.blocked(ex,0));
        assertFalse(h.blocked(ex+8,0));
        assertTrue(h.blocked(ex+8,6));
        CityParams p=new CityParams();
        p.radius=radius;
        p.trunkStreets=true;
        p.trunkEntrance=true;
        var plan=CityPlanner.plan(h,p,0,0,ex,0,70,1234L);
        assertTrue("houses="+plan.houses.size()+" "+plan.log,plan.houses.size()>=20);
        for(var house:plan.houses) {
            int[] r=house.rect;
            for(int x=r[0];x<=r[2];x++) for(int z=r[1];z<=r[3];z++)
                if(net.reserved(x,z,0)) fail("house lot over corridor at "+x+","+z);
        }
        for(long cell:plan.street.keySet())
            assertFalse(net.reserved(CityPlan.cellX(cell),CityPlan.cellZ(cell),0));
        assertTrue(CampaignCityBuild.clearsRoads(net,plan));
        assertConnected(plan,CityPlan.cell(ex+8,0));
        // The pre-index check must veto a complete layout if a new corridor crosses a lot.
        int[] r=plan.houses.get(0).rect;
        var changed=network(line(r[0],r[1],r[2]+1,r[1],RAIL));
        assertFalse(CampaignCityBuild.clearsRoads(changed,plan));
    }

    @Test public void frozenV56ReplaysTheOriginalWriteOrder() {
        assertTrue(CityPlanner.compatible(56));
        int radius=96,n=CityHeights.span(radius);
        var h=new CityHeights(-n/2,-n/2,n,63);
        Arrays.fill(h.ground,70);
        for(int i=-96;i<=96;i++) h.reserveRoad(85+i/16,i,7,-108,0);
        var p=new CityParams();
        p.radius=radius;
        p.trunkStreets=true;
        CityPlanner.forVersion(p,56);
        var plan=CityPlanner.plan(h,p,0,0,-108,0,70,1234L);
        assertEquals(29,plan.houses.size());
        assertEquals(8843,plan.street.size());
        assertEquals(258460,plan.size());
        // Ordered position/state signature measured on the unmodified v56 planner.
        long[] hash={0};
        plan.forEach((x,y,z,name)->hash[0]=31*hash[0]+CityPlan.pack(x,y,z)+name.hashCode());
        assertEquals(6849038229510773756L,hash[0]);
    }

    private static void assertConnected(CityPlan plan,long gate) {
        var remaining=new HashSet<>(plan.street.keySet());
        assertTrue("street must reach the edge of the road",remaining.remove(gate));
        var pending=new ArrayDeque<Long>();
        pending.add(gate);
        int[][] steps={{1,0},{-1,0},{0,1},{0,-1}};
        while(!pending.isEmpty()) {
            long c=pending.removeFirst();
            for(int[] step:steps) {
                long next=CityPlan.cell(CityPlan.cellX(c)+step[0],CityPlan.cellZ(c)+step[1]);
                if(remaining.remove(next)) pending.add(next);
            }
        }
        assertEquals("unreachable street cells",0,remaining.size());
    }

    @Test public void clippedDiagonalSurveyPreservesTheFullRailVergeAndOlderVetoes() {
        var net=network(line(-501,-480,200,310,RAIL),line(-254,-301,38,11,NATIONAL),
                line(-500,-91,505,-139,RURAL));
        var h=new CityHeights(-199,-213,173,63);
        h.blocked.add(CityPlan.cell(-198,-45));
        CampaignCityBuild.reserveRoads(net,h,-150,-84);
        for(int x=h.x0;x<h.x0+h.size;x++) for(int z=h.z0;z<h.z0+h.size;z++) {
            if(net.reserved(x,z,0) || net.reserved(x,z,2) && net.nearest(x,z,14,true)!=null)
                assertTrue(h.blocked(x,z));
        }
        assertTrue(h.blocked(-198,-45));
        for(long cell:h.blocked) {
            assertTrue(CityPlan.cellX(cell)>=h.x0 && CityPlan.cellX(cell)<h.x0+h.size);
            assertTrue(CityPlan.cellZ(cell)>=h.z0 && CityPlan.cellZ(cell)<h.z0+h.size);
        }
    }

    @Test public void railOnlyAndSecondaryCorridorsVetoOtherwiseGoodSites() {
        var road=line(-1100,280,1100,280,HIGHWAY);
        var rail=line(-950,-140,950,-140,RAIL);
        var both=network(road,rail);
        assertTrue(CampaignCities.roadAccess(network(road),0,0,120)>0);
        assertTrue(CampaignCities.roadAccess(network(rail),0,0,120)<0);
        assertTrue(CampaignCities.roadAccess(both,0,0,120)<0);
        assertTrue(CampaignCities.roadAccess(both,0,25,120)>0);
        assertTrue(CampaignCities.roadAccess(both,0,25,150)<0);
        CityTerrain flat=new CityTerrain(){
            @Override public double accessBonus(int x,int z,int radius){return CampaignCities.roadAccess(both,x,z,radius);}
            @Override public int ground(int x,int z){return 70;}
            @Override public int water(int x,int z){return Integer.MIN_VALUE;}
            @Override public int seaLevel(){return 63;}
        };
        assertTrue(Double.isNaN(CitySiting.score(flat,0,0,120)));
        assertTrue(Double.isFinite(CitySiting.score(flat,0,25,120)));
    }
}
