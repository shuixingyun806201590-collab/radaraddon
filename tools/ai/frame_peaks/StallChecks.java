package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.world.FlightReadScope;

public class StallChecks {
    public static void main(String[] args) throws Exception {
        Object a=new Object(), b=new Object();
        Object outer=FlightReadScope.enterLocation(a);
        Object inner=FlightReadScope.enterLocation(b);
        assert FlightReadScope.location(b) && !FlightReadScope.location(a) && !FlightReadScope.weather(b);
        FlightReadScope.leaveLocation(inner);
        boolean[] leak={false};
        Thread worker=new Thread(()->leak[0]=FlightReadScope.location(a));
        worker.start(); worker.join();
        assert !leak[0] && FlightReadScope.location(a);
        FlightReadScope.leaveLocation(outer);
        assert !FlightReadScope.location(a) && !FlightReadScope.location(null);

        long n=10_000_000_000L;
        UploadBackoff.observe(131073,true,150_000_000L,n);
        assert !UploadBackoff.avoid(500,n);
        UploadBackoff.observe(54000,true,130_000_000L,n);
        assert UploadBackoff.avoid(4096,n+1) && !UploadBackoff.avoid(131073,n+1);
        assert !UploadBackoff.avoid(4096,n+2_000_000_000L);
        UploadBackoff.observe(8192,true,30_000_000L,n);
        UploadBackoff.observe(4096,false,15_000_000L,n+1);
        assert !UploadBackoff.avoid(8192,n+2) && UploadBackoff.drain()==1;
        RenderPacing.entities(20_000_000,n);
        assert RenderPacing.entityPressure(n+1)==2 && RenderPacing.entityPressure(n+90_000_000L)==0;
        RenderPacing.entities(10_000_000,n+91_000_000L);
        assert RenderPacing.entityPressure(n+92_000_000L)==1;
        RenderPacing.frame(n+93_000_000L,true);
        assert RenderPacing.entityPressure(n+93_000_001L)==0;
        for (boolean immediate:new boolean[]{true,false}) {
            MeshBudget budget=new MeshBudget();
            budget.begin(n,immediate,false);
            for(int i=0;i<4;i++) {
                assert !budget.defer(false,true,n+5);
                budget.prepared(false,true);
                budget.shipPrepared();
            }
            assert budget.defer(false,true,n+6)!=immediate;
            assert !budget.defer(false,false,n+20_000_000L);
            assert !budget.defer(true,false,n+20_000_000L);
        }
        System.out.println("PASS scoped reads, upload recovery, pressure expiry, mesh fairness");
    }
}
