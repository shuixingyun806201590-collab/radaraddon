package com.yourname.radaraddon.world;

import java.util.UUID;

public final class CapitalChecks {
    public static void main(String[] args) {
        UUID host=UUID.randomUUID(), other=UUID.randomUUID();
        long t=10_000_000_000L;
        TerrainPacing.frame(t,false,host,false);
        TerrainPacing.packet(2_499_999,t+1);
        assert TerrainPacing.renderPressure(t+2)==0;
        TerrainPacing.packet(1,t+3);
        assert TerrainPacing.renderPressure(t+4)==1;
        assert TerrainPacing.outerBatch(host,t+4,8,0)==4;
        TerrainPacing.packet(3_500_000,t+5);
        assert TerrainPacing.renderPressure(t+6)==2;
        assert TerrainPacing.outerBatch(host,t+6,8,0)==2;
        assert TerrainPacing.outerBatch(host,t+6,8,24)==4;
        assert TerrainPacing.outerBatch(host,t+6,8,64)==6;
        assert TerrainPacing.outerBatch(host,t+6,1,64)==1;
        assert TerrainPacing.outerBatch(other,t+7,8,0)==8;
        assert TerrainPacing.outerBatch(host,t+300_000_005L,8,0)==8;
        TerrainPacing.frame(t+10_000_000,true,host,true);
        assert TerrainPacing.outerBatch(host,t+11_000_000,8,0)==8;
        System.out.println("PASS shared decode budget, headroom, expiry, host and reset");
    }
}
