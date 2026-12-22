package com.yourname.radaraddon.campaign;

/** Per physical life. The pilot may still be active even if it ended short or is reversing in a loop. */
final class FrontDriveWatch {
    private long at = Long.MIN_VALUE;
    private double best;

    void reset() { at = Long.MIN_VALUE; }

    boolean stalled(long now, double distance) {
        if (at == Long.MIN_VALUE || now < at || distance < best - 1.5) {
            best = distance;
            at = now;
        }
        return now - at >= 120;
    }
}
