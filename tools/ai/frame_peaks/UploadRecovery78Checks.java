package com.yourname.radaraddon.client.perf;

/** Standalone, no game or GL context required. Run with -ea. */
public final class UploadRecovery78Checks {
    public static void main(String[] args) {
        long t = 10_000_000_000L;
        UploadBackoff.observe(48000,false,1_999_999L,t);
        assert !UploadBackoff.mappedAt(48000,t);
        UploadBackoff.observe(48000,false,254_982_000L,t);
        assert UploadBackoff.mappedAt(48000,t);
        assert UploadBackoff.mappedAt(32768,t);
        assert UploadBackoff.mappedAt(65536,t);
        assert !UploadBackoff.mappedAt(65536,t+120_000_000L);
        assert !UploadBackoff.mappedAt(512,t);
        assert UploadBackoff.mappedAt(131073,t);
        assert !UploadBackoff.mappedAt(524289,t);
        assert !UploadBackoff.mappedAt(48000,t+400_000_000L);
        t+=1_000_000_000L;
        UploadBackoff.observe(48000,true,3_000_000L,t);
        UploadBackoff.mappedResult(48000,true,999_999,t+1);
        assert UploadBackoff.mappedAt(48000,t+2);
        UploadBackoff.mappedResult(48000,false,20_000,t+3);
        UploadBackoff.observe(48000,true,6_000_000L,t+4);
        assert !UploadBackoff.mappedAt(48000,t+5);
        t+=600_000_000L;
        UploadBackoff.observe(48000,true,3_000_000L,t);
        assert UploadBackoff.mappedAt(48000,t);
        UploadBackoff.mappedResult(48000,true,1_000_000,t+1);
        assert !UploadBackoff.mappedAt(48000,t+2);
        assert UploadBackoff.drainMapped()==2;
        assert UploadBackoff.drainMapped()==0;

        AtlasBudget.frame(true);
        AtlasBudget.begin(0);
        assert !AtlasBudget.exhaustedAt(849_999);
        assert AtlasBudget.end(850_000) == 850_000;
        assert !AtlasBudget.exhausted();
        AtlasBudget.begin(1_000_000);
        assert AtlasBudget.exhaustedAt(1_000_000);
        assert AtlasBudget.exhausted();
        assert AtlasBudget.end(1_000_100) == 100;
        AtlasBudget.frame(true);
        AtlasBudget.begin(2_000_000);
        assert !AtlasBudget.exhaustedAt(2_000_000);
        AtlasBudget.frame(false);
        assert !AtlasBudget.exhausted();
        System.out.println("PASS frame78 mapped fallback, cooldown and interpolation budget");
    }
}
