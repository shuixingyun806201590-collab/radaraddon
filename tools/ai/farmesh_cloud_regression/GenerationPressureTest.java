package com.yourname.radaraddon.client.perf;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Arrays;

/** Replay a flight CSV (single flip/poll) with synthetic monotonic time. No FPS extrapolation. */
public class GenerationPressureTest {
    static int checks;
    static void check(boolean value) {
        if (!value) throw new AssertionError("check " + checks);
        checks++;
    }
    public static void main(String... args) throws Exception {
        long t = System.nanoTime();
        GenerationPressure.update(t, 90, 1, .98, 20);
        check(!GenerationPressure.busy(4));
        GenerationPressure.update(t, 25, 20, .95, 1);
        check(!GenerationPressure.busy(4));
        GenerationPressure.update(t, 25, 20, .60, 9);
        check(!GenerationPressure.busy(4));
        GenerationPressure.update(t, 25, 20, .84, 7);
        check(!GenerationPressure.busy(1) && GenerationPressure.busy(2));
        GenerationPressure.update(t, 25, 20, .95, 8);
        check(!GenerationPressure.busy(0) && GenerationPressure.busy(1));
        GenerationPressure.update(t + 2_000_000_000L, 80, 0, .65, 1);
        check(GenerationPressure.busy(1));
        GenerationPressure.update(t + 3_000_000_000L, 80, 0, .65, 1);
        check(!GenerationPressure.busy(1) && GenerationPressure.busy(2));
        GenerationPressure.update(t + 5_000_000_000L, 80, 0, .65, 1);
        check(!GenerationPressure.busy(2));
        GenerationPressure.frame(false,t);
        GenerationPressure.update(t-5_000_000_000L, 20, 15, .95, 9);
        check(!GenerationPressure.busy(1));
        GenerationPressure.update(t, 20, 15, .95, 9);
        GenerationPressure.frame(false,t);
        check(!GenerationPressure.busy(4));
        GenerationPressure.update(t, 50, 6, .83, 4.0, false);
        check(!GenerationPressure.busy(3));
        GenerationPressure.update(t, 50, 6, .83, 4.0, true);
        check(!GenerationPressure.busy(0) && GenerationPressure.busy(1));
        check(GenerationPressure.drainContention()==1 && GenerationPressure.drainContention()==0);
        GenerationPressure.frame(false,t);
        GenerationPressure.update(t, 50, 6, .83, 2.0, true);
        check(!GenerationPressure.busy(1) && GenerationPressure.busy(2));
        GenerationPressure.frame(false,t);
        GenerationPressure.update(t, 50, 6, .83, 1.0, true);
        check(!GenerationPressure.busy(2));
        GenerationPressure.update(t, 50, 6, .60, 7.0, true);
        check(!GenerationPressure.busy(2));
        GenerationPressure.frame(false,t);
        System.out.println(checks+" admission checks OK");
        if (args.length == 0) return;
        var input = new BufferedReader(new InputStreamReader(System.in));
        var names = Arrays.asList(input.readLine().split(","));
        int gc = names.indexOf("gc_n"), heap = names.indexOf("heap_used_mb");
        int count=0, late=0, windows=0, mild=0, severe=0, first=-1;
        double dt=0, n=0;
        for (String line; (line=input.readLine())!=null; ) {
            String[] v=line.split(",");
            double ms = Double.parseDouble(v[1]);
            dt+=ms; count++; if (ms>=33) late++;
            n+=Double.parseDouble(v[gc]);
            if (dt<1000) continue;
            t+=(long)(dt*1e6);
            GenerationPressure.update(t,count,late,Double.parseDouble(v[heap])/Double.parseDouble(args[0]),n*1000/dt);
            if (GenerationPressure.busy(1)) severe++;
            else if (GenerationPressure.busy(2)) mild++;
            if (first<0 && mild+severe>0) first=(int)(Double.parseDouble(v[0])/1000);
            windows++; count=late=0; dt=n=0;
        }
        System.out.printf("windows=%d cap2=%d cap1=%d first=%ds%n",windows,mild,severe,first);
    }
}
