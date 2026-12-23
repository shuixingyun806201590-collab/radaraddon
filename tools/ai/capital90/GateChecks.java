package com.yourname.radaraddon.debug;

public final class GateChecks {
    public static void main(String[] args) {
        long t=1_000_000_000L;
        assert !StallCaptureGate.acquire(t,120_000_000L,990,1000,false);
        assert !StallCaptureGate.acquire(t,80_000_000L,950,1000,true);
        assert !StallCaptureGate.acquire(t,350_000_000L,500,1000,true);
        assert !StallCaptureGate.acquire(t,1_500_000_000L,500,1000,false);
        assert StallCaptureGate.acquire(t,150_000_000L,750,1000,false);
        assert !StallCaptureGate.acquire(t+1,150_000_000L,400,1000,false);
        StallCaptureGate.leave(t,t+30_000_000);
        assert !StallCaptureGate.acquire(t+29_000_000_000L,100,400,1000,false);
        assert StallCaptureGate.acquire(t+31_000_000_000L,100,400,1000,false);
        AirCombatProbe.enable(true);
        long before=AllocationMeter.start();
        long[] row=new long[AirCombatProbe.WORDS];
        assert before<0 || AllocationMeter.delta(before)>0;
        AirCombatProbe.drain(row,0);
        assert (row[16]>>>32)==(before<0?0:1);
        System.out.println("PASS allocation counter and cross-worker stack gate");
    }
}
