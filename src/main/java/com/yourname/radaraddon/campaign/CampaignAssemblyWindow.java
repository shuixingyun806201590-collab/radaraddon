package com.yourname.radaraddon.campaign;

/** An empty pool is replenished on a different tick from blueprint writes. */
final class CampaignAssemblyWindow {
    static final int MAX_WAIT = 3;
    private CampaignAssemblyWindow() {}

    static boolean canWarm(boolean movingPilot, int flightPressure) {
        return !movingPilot && flightPressure == 0;
    }

    static boolean mayWait(long now, long deadline, boolean mate) {
        return !mate && (deadline < 0 || now < deadline);
    }

    static long deadline(long now, long previous) {
        // Pool churn, even a newly created blank on every tick, must never
        // extend the wait. At expiry let TAOV use its normal repair path.
        return previous < 0 ? now + MAX_WAIT : previous;
    }
}
