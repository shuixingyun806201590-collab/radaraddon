package com.yourname.radaraddon.campaign;

import java.util.function.LongSupplier;

/** Cooperative work only. One expensive callback can exceed a slice, so measure it too. */
final class AssemblySlices {
    interface Work { boolean step() throws ReflectiveOperationException; }
    private final LongSupplier time;
    long spent, peak, worst;
    int steps, slices;

    AssemblySlices(LongSupplier time) { this.time = time; }

    boolean run(Work job, long nanos, int limit) throws ReflectiveOperationException {
        if (nanos <= 0 || limit <= 0) return false;
        long start = time.getAsLong(), last = start;
        slices++;
        try {
            for (int i=0; i<limit; i++) {
                boolean done = job.step();
                long now = time.getAsLong();
                steps++;
                worst = Math.max(worst, now - last);
                last = now;
                if (done) return true;
                if (now - start >= nanos) break;
            }
            return false;
        } finally {
            long elapsed = time.getAsLong() - start;
            spent += elapsed;
            peak = Math.max(peak, elapsed);
        }
    }
}
