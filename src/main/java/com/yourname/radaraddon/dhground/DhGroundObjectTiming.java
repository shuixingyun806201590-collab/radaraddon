package com.yourname.radaraddon.dhground;

/** Per-world timing in server ticks. No wall clocks or per-request sample allocation.
 * Loading starts when the ticket/probe starts. Queue age must not move our target
 * outward: the queued coordinates themselves are rescored against current position. */
final class DhGroundObjectTiming {
    private long samples;
    private int queue, loading, capture, forecast;

    void complete(long wait, long load, long copy) {
        queue = average(queue, wait);
        loading = average(loading, load);
        capture = average(capture, copy);
        int elapsed = (int)Math.max(1, Math.min(80, load + copy));
        // Respond to a rising service time quickly, back off more gently.
        if (samples++ == 0) forecast = elapsed;
        else if (elapsed > forecast) forecast += (elapsed - forecast + 1) / 2;
        else forecast -= (forecast - elapsed + 7) / 8;
    }

    private int average(int current, long ticks) {
        int value = (int)Math.max(0, Math.min(2048, ticks)) * 16;
        return samples == 0 ? value : current + (value - current) / 8;
    }

    int ticks() { return forecast; }

    String status() {
        return " latencyN=" + samples + " queueT=" + (queue + 8) / 16 + " loadT=" + (loading + 8) / 16
                + " captureT=" + (capture + 8) / 16 + " predictT=" + forecast;
    }
}
