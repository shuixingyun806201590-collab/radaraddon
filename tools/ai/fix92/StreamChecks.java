package com.yourname.radaraddon.world;
import java.util.UUID;
public final class StreamChecks {
    public static void main(String[] args) {
        UUID host=UUID.randomUUID(), other=UUID.randomUUID();
        long t=10_000_000_000L;
        for (int test=0; test<4; test++) {
            TerrainPacing.frame(t,true,host,true);
            TerrainPacing.frame(++t,false,host,true);
            int frames=test==1 ? 25 : 5;
            for (int i=0; i<frames; i++) {
                if(test!=0) for(int j=1;j<=2;j++) TerrainPacing.packet(50_000,t+j);
                t+=250_000_000L/frames;
                TerrainPacing.frame(t,false,host,test!=2);
            }
            assert TerrainPacing.streaming(t)==(test==3);
        }
        FlightFramePressure.frame(host,t);
        assert FlightFramePressure.forFlight(host,t,100,0,true)==2;
        assert FlightFramePressure.forFlight(host,t,47,0,true)==0;
        assert FlightFramePressure.forFlight(host,t,128,-1,true)==0;
        assert FlightFramePressure.forFlight(host,t,Double.NaN,0,true)==0;
        assert FlightFramePressure.forFlight(other,t,128,0,true)==0;
        assert TerrainPacing.outerBatch(host,t,8,0)==2;
        assert TerrainPacing.outerBatch(host,t,8,24)==4;
        assert TerrainPacing.outerBatch(host,t,8,64)==6;
        assert TerrainPacing.aheadBudget(host,t,8)==1;
        assert TerrainPacing.outerBatch(other,t,8,0)==8;
        assert TerrainPacing.aheadBudget(null,t,8)==8;
        assert !TerrainPacing.streaming(t+550_000_000L);
        TerrainPacing.frame(t+1,false,other,true);
        assert !TerrainPacing.streaming(t+1);
        System.out.println("PASS stream trigger, heap, arrival, latency, headroom, owner, expiry and swap");
    }
}
