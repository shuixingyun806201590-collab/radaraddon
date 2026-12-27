package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.client.perf.GenerationPressure;
import static com.yourname.radaraddon.dhground.DhGroundMemoryGuard.*;

/** Replay OS samples without creating actual system pressure. Run with -ea. */
public final class MemoryGuardChecks {
    public static void main(String[] args) {
        long sec = 1_000_000_000L;
        var p = new DhGroundMemoryGuard.Policy();
        assert p.update(sec, -1, -1, 500, 1024) == 0;
        assert p.update(sec, -1, -1, 955, 1024) == 1;
        p.reset();
        // 150s at the production 2Hz cadence. Include exact headroom limits and a swapless host.
        for (long available : new long[]{20582, 4096, -1}) {
            clear();
            for (int i = 0; i <= 300; i++) {
                long used = 920 + 10 * (i % 7);
                publish(sec + i * sec/2, available == 20582 ? 7357 : 2048, available, used, 1000);
                assert !critical() && !emergency() && baseRoom();
                assert readSpacing(pressure(), false, false) <= sec/4;
            }
        }
        clear();
        // A single frame stall, or a healthy post-collection floor, cannot stop the mesh.
        for (int i=0; i<20; i++)
            assert p.update(sec+i*sec/2,7357,20582,980,1000,true,i<4 ? 980 : 920) == 1;
        for (int i=0; i<6; i++)
            assert p.update(11*sec+i*sec/2,7357,20582,980,1000,true,975) == (i<5 ? 1 : 2);
        for (int i=0; i<7; i++)
            assert p.update(14*sec+i*sec/2,7357,20582,980,1000,false,975) == (i<6 ? 2 : 1);
        for (int i=0; i<7; i++)
            assert p.update(18*sec+i*sec/2,7357,20582,920,1000) == (i<6 ? 1 : 0);
        assert p.update(22*sec,7357,2048,500,1000) == 2;
        System.out.println("PASS 3 x 150s, 92..98% heap, GC floor, slow-frame and 2->1->0 recovery");
        p.reset();
        assert p.update(sec, 8000, 5000, 500, 1024) == 1;
        assert p.update(sec, 8000, 0, 500, 1024) == 2;
        p.reset();
        assert p.update(sec, 1024, -1, 500, 1024) == 2;
        assert p.update(sec * 10, 8192, 16384, 500, 1024) == 2;
        assert p.update(sec * 20, 8192, 16384, 500, 1024) == 2;
        for (int i = 0; i < 30; i++) assert p.update((21+i)*sec, 1536, 16384, 500, 1024) == 2;

        clear();
        assert tick(sec, 1728990000L, 374520000L);
        System.out.println(status());
        assert slow(sec) && slow(3*sec-1) && !slow(3*sec);
        assert previewQuota(0, true, true) == 0 && previewQuota(0, false, true) == 1;
        assert previewQuota(0, false, false) == 4;
        assert readSpacing(0, true, false) == sec/2 && readSpacing(0, false, false) == 0;
        clear();
        assert publish(sec, 141, 0, 10392, 15360);
        assert critical() && !baseRoom() && previewQuota(pressure(), false, false) == 0;
        publish(sec,2111,1336,8826,18432);
        assert critical() && baseRoom() && previewQuota(pressure(), false, false) == 0;
        publish(sec,1441,533,13098,18432);
        assert critical() && !baseRoom();
        publish(sec,639,3072,100,18432);
        assert critical() && !baseRoom();
        publish(sec,640,768,17409,18432);
        assert critical() && !baseRoom();
        publish(sec,640,768,17408,18432);
        assert critical() && baseRoom();
        assert readSpacing(pressure(), false, false) == Long.MAX_VALUE;
        assert !GenerationPressure.busy(0);
        assert GenerationPressure.busy(1) != Boolean.getBoolean("radaraddon.disableDhGenerationPacing");
        for (int i = 0; i < 6; i++) {
            publish(2*sec+i*sec/2, 4096, 8192, 500, 1024);
            assert critical();
        }
        assert publish(5*sec, 4096, 8192, 500, 1024);
        assert pressure() == 1 && previewQuota(pressure(), false, false) == 0;
        for (int i = 0; i < 7; i++) publish(6*sec+i*sec/2, 4096, 8192, 500, 1024);
        assert pressure() == 0 && !GenerationPressure.busy(1);
        publish(10*sec, 141, 0, 500, 1024);
        clear();
        assert pressure() == 0 && !slow(sec) && !GenerationPressure.busy(4);
        System.out.println("PASS 46164, independent commit and RAM, slow frames, two-step recovery, DH admission, logout");
    }
}
