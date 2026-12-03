package com.yourname.radaraddon.radar;

/** Two broad-search dwells followed by one focused-track dwell, using one query per dwell. */
public final class AirborneScanSchedule {
    private AirborneScanSchedule() {}

    public static boolean trackDwell(long tick, int dwellTicks) {
        long dwell = Math.max(1, dwellTicks);
        return Math.floorMod(Math.floorDiv(tick, dwell), 3L) == 2L;
    }

    /** Logical search time pauses throughout the tracking slot, so no search bar is skipped. */
    public static double searchTick(double tick, int dwellTicks) {
        if (!Double.isFinite(tick)) return 0.0;
        double dwell = Math.max(1, dwellTicks);
        double cycle = Math.floor(tick / (3.0 * dwell));
        double phase = tick - cycle * 3.0 * dwell;
        return cycle * 2.0 * dwell + Math.min(phase, 2.0 * dwell);
    }

    /** Worst full-volume revisit including tracking interruptions, rounded to complete dwells. */
    public static int mixedFrameTicks(int searchFrameTicks, int dwellTicks) {
        long dwell = Math.max(1, dwellTicks);
        long search = Math.max(dwell, searchFrameTicks);
        long slots = (search + dwell - 1) / dwell;
        long mixed = (slots + (slots + 1) / 2) * dwell;
        return (int) Math.min(Integer.MAX_VALUE, mixed);
    }
}
