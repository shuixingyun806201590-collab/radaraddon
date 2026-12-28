package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.world.FlightWorkPressure;

import java.util.concurrent.locks.LockSupport;

/** Cooperative pacing for detached background planning, never for server/render-thread work. */
final class CampaignPlanningBudget implements AutoCloseable {
    private static final long BATCH_NS = 10_000_000L;
    private static final long FLIGHT_REST_CAP_NS = 80_000_000L;
    private static final ThreadLocal<CampaignPlanningBudget> ACTIVE = new ThreadLocal<>();
    private long resumedAt = System.nanoTime();

    private CampaignPlanningBudget() {}

    static CampaignPlanningBudget open() {
        if (ACTIVE.get() != null) throw new IllegalStateException("nested planning budget");
        CampaignPlanningBudget budget = new CampaignPlanningBudget();
        ACTIVE.set(budget);
        return budget;
    }

    /**
     * Active low-flight combat reserves more CPU time for simulation and rendering.
     * This only paces detached planners: it never cancels a calculation or changes a result.
     * A single expensive generator call still rests for at least its original worked time.
     */
    static long restNanos(long worked, boolean lowFlight) {
        if (worked <= 0) return 0L;
        if (!lowFlight) return worked;
        long weighted = worked > Long.MAX_VALUE / 4 ? Long.MAX_VALUE : worked * 4;
        return Math.max(worked, Math.min(FLIGHT_REST_CAP_NS, weighted));
    }

    static long restNanos(long worked, boolean lowFlight, boolean spareCore) {
        return spareCore && !lowFlight ? Math.max(0, worked / 8) : restNanos(worked, lowFlight);
    }

    static void checkpoint() { checkpoint(false); }

    static void checkpoint(boolean spareCore) { checkpoint(spareCore, false); }

    static void roadCheckpoint(boolean spareCore) { checkpoint(spareCore, true); }

    private static void checkpoint(boolean spareCore,boolean road) {
        CampaignPlanningBudget budget = ACTIVE.get();
        if (budget == null || Thread.currentThread().isInterrupted()) return;
        long now = System.nanoTime(), worked = now - budget.resumedAt;
        if (worked < BATCH_NS) return;
        // Keep the original 1:1 pacing outside active low flight; charge overruns.
        boolean flight = FlightWorkPressure.active();
        int pressure = com.yourname.radaraddon.world.BackgroundBudget.LIVE.band();
        // Roads have a single worker. With no pressure, let the OS schedule it.
        // On smaller/busier hosts leave a short slice for simulation. City pacing is unchanged.
        long rest = road && !flight && pressure == 0 ? (spareCore ? 0L : Math.min(1_000_000L,worked/8))
                : restNanos(worked, flight || pressure >= 2, spareCore && pressure == 0);
        long end = now + rest;
        long remaining = rest;
        while (remaining > 0 && !Thread.currentThread().isInterrupted()) {
            LockSupport.parkNanos(remaining);
            remaining = end - System.nanoTime();
        }
        budget.resumedAt = System.nanoTime();
    }

    @Override public void close() {
        if (ACTIVE.get() != this) throw new IllegalStateException("planning budget closed on wrong thread");
        ACTIVE.remove();
    }
}
