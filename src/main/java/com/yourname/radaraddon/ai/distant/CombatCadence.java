package com.yourname.radaraddon.ai.distant;

/** Scheduling for optional wing assessments and periodic radar pictures. Flight and hit ticks do not use it. */
public final class CombatCadence {
    private CombatCadence() {}

    static boolean assessWing(int band, boolean urgent, long tick, long shipId, long lastAssessment) {
        if (urgent || band <= 0 || tick < lastAssessment) return true;
        int interval = band == 1 ? 4 : 8;
        // The latest scheduled slot at or before this call. Missed slots cause one assessment,
        // including when the caller always runs on a different phase.
        int ticksSinceSlot = Math.floorMod(Math.floorMod(tick, interval) - Math.floorMod(shipId, interval), interval);
        return tick - ticksSinceSlot > lastAssessment;
    }

    public static int pictureInterval(int band, boolean urgent, int normalInterval) {
        if (urgent || band <= 0) return normalInterval;
        return Math.max(normalInterval, band == 1 ? 20 : 40);
    }
}
