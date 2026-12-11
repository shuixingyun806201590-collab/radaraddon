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

    public static double maxMspt(double configured, boolean lowFlight) {
        return ENABLED && lowFlight ? Math.min(configured, LOW_FLIGHT_MAX_MSPT) : configured;
    }
}
