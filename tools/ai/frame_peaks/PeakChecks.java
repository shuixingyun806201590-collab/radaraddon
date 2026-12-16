package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.client.perf.MeshBudget;
import com.yourname.radaraddon.world.FlightRadiusState;
import com.yourname.radaraddon.world.TerrainPacing;
import java.util.UUID;

public class PeakChecks {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var ctor = RailTickBudget.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        RailTickBudget rail = ctor.newInstance();
        check(rail.delay(7,0,true,false)>0);
        for (int i=1;i<80;i++) check(rail.delay(7,i,false,true)>0);
        check(rail.delay(8,1,false,true)>0);
        check(rail.delay(7,80,false,true)==0);
        check(rail.delay(8,81,false,true)>0);
        check(rail.delay(8,82,false,false)==0);
        check(rail.delay(9,0,false,true)>0 && rail.delay(9,9,false,false)==0);
        var me = UUID.randomUUID();
        long n = 1;
        TerrainPacing.frame(n,false,me,true);
        for(int i=0;i<12;i++) TerrainPacing.arrival();
        TerrainPacing.frame(n+=16_000_000,false,me,true);
        check(TerrainPacing.recent(n)==1);
        TerrainPacing.frame(n+=51_000_000,false,me,true);
        check(TerrainPacing.localPlayer(me,n)==2);
        check(TerrainPacing.localPlayer(UUID.randomUUID(),n)==0);
        check(TerrainPacing.integrated(n+600_000_000)==0);
        for(int i=0;i<30;i++) TerrainPacing.frame(n+=16_000_000,false,me,true);
        check(TerrainPacing.recent(n)==1);
        for(int i=0;i<40;i++) TerrainPacing.frame(n+=16_000_000,false,me,true);
        check(TerrainPacing.recent(n)==0);
        TerrainPacing.upload(9_000_000);
        TerrainPacing.frame(n+=16_000_000,false,me,false);
        check(TerrainPacing.recent(n)==2);
        TerrainPacing.frame(n+=16_000_000,true,null,false);
        check(TerrainPacing.recent(n)==0 && TerrainPacing.integrated(n)==0);
        for(int tier=0;tier<=2;tier++) {
            MeshBudget b = new MeshBudget();
            b.begin(1,false,false,tier);
            int max = tier==0?500:tier==1?4:2;
            for(int lane=0;lane<3;lane++) {
                boolean urgent=lane==0, first=lane==1;
                int jobs=0;
                while(jobs<500 && !b.defer(urgent,first,2)) {
                    jobs++; b.prepared(urgent,first);
                }
                check(jobs==(tier==0 && urgent?8:max));
            }
            b.begin(1,true,true,tier);
            for(int i=0;i<400;i++){check(!b.defer(false,false,9000000));b.prepared(false,false);}
            FlightRadiusState r = new FlightRadiusState(13,0);
            r.gearUp(0);
            for(int i=1;i<=300;i++) {
                r.step(i,true,true,0,50,13,5,7,600,50,10,2,5,TerrainPacing.restoreInterval(5,tier),false,false);
                if(i==1) check(r.effective==2);
            }
            check(r.effective==13 && !r.active(13));
            check(TerrainPacing.outerLimit(24,tier)==(24>>tier));
        }
        System.out.println("PASS rail retry, expiry, terrain bursts, isolation, FIFO budgets, forced updates and radius recovery");
    }
}
