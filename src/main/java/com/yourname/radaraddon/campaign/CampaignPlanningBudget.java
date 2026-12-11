package com.yourname.radaraddon.campaign;

import java.util.concurrent.locks.LockSupport;

/** Cooperative pacing for detached background planning, never for server/render-thread work. */
final class CampaignPlanningBudget implements AutoCloseable {
    private static final long BATCH_NS = 10_000_000L;
    private static final ThreadLocal<CampaignPlanningBudget> ACTIVE = new ThreadLocal<>();
    private long resumedAt = System.nanoTime();

    private CampaignPlanningBudget() {}

    static CampaignPlanningBudget open() {
        if (ACTIVE.get() != null) throw new IllegalStateException("nested planning budget");
        CampaignPlanningBudget budget = new CampaignPlanningBudget();
        ACTIVE.set(budget);
        return budget;
    }

    static void checkpoint() {
        CampaignPlanningBudget budget = ACTIVE.get();
        if (budget == null || Thread.currentThread().isInterrupted()) return;
        long now = System.nanoTime(), worked = now - budget.resumedAt;
        if (worked < BATCH_NS) return;
        // Match each active batch with rest. Charge overruns too; no work/result is discarded.
        long end = now + worked;
        long remaining = worked;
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
