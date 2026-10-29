package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadPlanner;

/**
 * One zone's planning run. On a vanilla noise world the planner runs to completion on its own daemon thread (pure data, its own
 * generator copy, no level access); otherwise it is stepped on the server thread MAIN_SLICE_NS per tick. Top-level class.
 */
final class CampaignRoadJob {
    static final long WORKER_SLICE_NS = 50_000_000L, MAIN_SLICE_NS = 1_500_000L;
    final int zone;
    final long startedAt;
    final RoadPlanner planner;
    private final Thread thread;
    private volatile boolean done, failed;
    private volatile String error = "";

    CampaignRoadJob(int zone, RoadPlanner planner, Thread thread, long startedAt) {
        this.zone = zone;
        this.planner = planner;
        this.thread = thread;
        this.startedAt = startedAt;
    }

    /** Worker body: step until complete; any throwable ends the job as failed (logged with its stack, nothing swallowed). */
    void run() {
        try {
            while (!planner.step(WORKER_SLICE_NS)) if (Thread.currentThread().isInterrupted()) { failed = true; error = "interrupted"; break; }
        } catch (Throwable t) {
            failed = true;
            error = t.toString();
            RadarAddonMod.LOGGER.error("Campaign road planning for zone {} failed", zone, t);
        } finally {
            done = true;
        }
    }

    /** Server-thread stepping (no worker). */
    void stepMain() {
        if (thread != null || done) return;
        try { if (planner.step(MAIN_SLICE_NS)) done = true; }
        catch (RuntimeException t) { failed = true; error = t.toString(); done = true; RadarAddonMod.LOGGER.error("Campaign road planning for zone {} failed", zone, t); }
    }

    boolean done() { return done; }

    boolean failed() { return failed; }

    String error() { return error; }

    boolean async() { return thread != null; }

    RoadGraph result() { return planner.result(); }

    void cancel() { if (thread != null) thread.interrupt(); }

    String progress() { return (async() ? "worker" : "server-thread") + " " + planner.pairsDone() + "/" + planner.pairsTotal() + " edges"; }
}
