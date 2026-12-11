package com.yourname.radaraddon.world;

/**
 * Admission policy for optional DH/POI visual FULL-chunk preparation only.
 * A low-flying player needs CPU/IO for near-field chunks, VS physics and combat.
 * Do not apply this policy to collision/munition/real-player chunk tickets.
 *
 * The existing bounded preparation queue always processes completion, timeouts,
 * owner lease renewal and release before considering these *new-start* budgets.
 */
public final class FlightVisualBudget {
    private static final boolean ENABLED =
            !"false".equalsIgnoreCase(System.getProperty("radaraddon.lowFlightVisualAdmit"));
    private static final int LOW_FLIGHT_STARTS = 1;
    private static final double LOW_FLIGHT_MAX_MSPT = 24.0;

    private FlightVisualBudget() {}

    public static int concurrency(int configured, boolean lowFlight) {
        return ENABLED && lowFlight ? Math.min(configured, LOW_FLIGHT_STARTS) : configured;
    }

    /**
     * The two visual producers have staggered 10-second recovery ticks: even
     * under sustained low-flight pressure, one optional FULL request can make
     * progress if the original configured MSPT budget would allow it.
     * Other ticks keep the tighter 24 ms low-flight admission threshold.
     */
    public static double maxMspt(double configured, boolean lowFlight, long tick, int recoveryPhase) {
        if (!ENABLED || !lowFlight) return configured;
        if (Math.floorMod(tick, 200L) == recoveryPhase) return configured;
        return Math.min(configured, LOW_FLIGHT_MAX_MSPT);
    }
}
