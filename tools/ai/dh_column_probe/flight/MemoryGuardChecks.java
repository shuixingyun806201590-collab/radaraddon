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
        // Windows headroom alone must not readmit optional work on a full heap.
        assert p.update(sec, 8000, 8000, 18100, 18432) == 1;
        assert p.update(sec*6, 8000, 8000, 18100, 18432) == 1;
        assert p.update(sec*7, 8000, 8000, 18100, 18432) == 1;
        assert p.update(sec*8, 8000, 8000, 18100, 18432) == 2;
        for(int i=9;i<20;i++)assert p.update(sec*i, 8000, 8000, 17000, 18432) == 2;
        for(int i=20;i<30;i++)p.update(sec*i, 8000, 8000, 13000, 18432);
        assert p.update(sec*30, 8000, 8000, 13000, 18432) == 0;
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
