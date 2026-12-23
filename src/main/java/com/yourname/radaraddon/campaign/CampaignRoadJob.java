package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadPlanner;
import com.yourname.radaraddon.campaign.road.RoadPlanGuard;
import com.yourname.radaraddon.world.FlightWorkPressure;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;

/**
 * One zone's planning run. On a vanilla noise world the planner runs to completion on its own daemon thread (pure data, its own
 * generator copy, no level access); otherwise it is stepped on the server thread MAIN_SLICE_NS per tick. Top-level class.
 * RD-2: live progress for /campaign roads status (probes, ms per probe, A* expansions, stage, ETA, worker CPU share) and the
 * watchdog CampaignRoads runs on it (progress log, stall warning with the worker's stack, hard timeout → failed branch).
 */
final class CampaignRoadJob {
    static final long WORKER_SLICE_NS = 10_000_000L, MAIN_SLICE_NS = 1_500_000L;
    /**
     * Server-thread planning (a non-vanilla generator: no worker): average nanos a tick it may take. One A* step can probe tens of
     * noise columns (~2.5 ms each) past MAIN_SLICE_NS - spark 4uorewmQQ7 (11-06): 74 % of the server thread, TPS 12 - so the
     * overrun is a debt paid back by skipped ticks; the average stays at this, a single step is one short spike.
     */
    static final long MAIN_BUDGET_NS = 5_000_000L;
    /** Hard timeout of a server-thread job (it runs at a tenth of a tick, not on its own core like the worker). */
    static final long MAIN_HARD_TIMEOUT_MS = 90 * 60_000L;
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    final int zone;
    final long startedAt;
    final long startedNanos = System.nanoTime();
    final RoadPlanner planner;
    final RoadPlanGuard guard;
    // Server-side snapshot. Never read the worker's mutable graph during construction.
    final java.util.Set<Integer> retained=new java.util.HashSet<>();
    private final Thread thread;
    CampaignRoadNoise noise;
    volatile boolean spareCore, superseded;
    boolean previewLive;
    int publishWait;
    private volatile boolean done, failed;
    private volatile String error = "";
    /** Watchdog state (server thread only). */
    private long lastWork = -1, lastWorkNanos = System.nanoTime(), nextLogNanos = System.nanoTime() + 60_000_000_000L;
    private boolean stallWarned, budgetWarned;
    /** Server-thread nanos used past MAIN_BUDGET_NS, paid back one MAIN_BUDGET_NS per skipped tick (server thread only). */
    private long debtNanos;

    CampaignRoadJob(int zone, RoadPlanner planner, Thread thread, long startedAt, RoadPlanGuard guard) {
        this.guard = guard;
        this.zone = zone;
        this.planner = planner;
        this.thread = thread;
        this.startedAt = startedAt;
    }

    /** Worker body: step until complete; any throwable ends the job as failed (logged with its stack, nothing swallowed). */
    void run() {
        try {
            CityPlanningSlice allocations = null;
            while (!superseded && !Thread.currentThread().isInterrupted()) {
                if (FlightWorkPressure.backgroundLevel() == 0) allocations = null;
                else if (allocations == null) {
                    allocations = new CityPlanningSlice();
                    allocations.run(); // baseline before the first pressured step
                }
                // A non-final step consumes at least WORKER_SLICE_NS. Include its
                // usual flight/spare-core rest in the allocation window. Keep any
                // extra wait out of the next CPU batch so it cannot compound.
                try (CampaignPlanningBudget ignored = CampaignPlanningBudget.open()) {
                    if (planner.step(WORKER_SLICE_NS)) break;
                    CampaignPlanningBudget.checkpoint(spareCore);
                }
                if (allocations != null && !superseded) allocations.run();
            }
            if (!failed && Thread.currentThread().isInterrupted()) { failed = true; if (error.isEmpty()) error = "interrupted"; } // planner.step ends early on interrupt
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
        if (superseded) { done = true; return; }
        if (debtNanos > 0) { debtNanos -= MAIN_BUDGET_NS; return; }   // pay back the last overrun: this tick plans nothing
        long t0 = System.nanoTime();
        try { if (planner.holdSlice(true).step(MAIN_SLICE_NS)) done = true; }
        catch (RuntimeException t) { failed = true; error = t.toString(); done = true; RadarAddonMod.LOGGER.error("Campaign road planning for zone {} failed", zone, t); }
        debtNanos += Math.max(0L, System.nanoTime() - t0 - MAIN_BUDGET_NS);
    }

    /** The hard timeout for this job: the worker's, or the longer server-thread one. */
    // The detached worker now rests between batches; retain its original approximate amount of active planning time.
    long hardTimeoutMs() { return thread != null ? 2 * CampaignRoads.HARD_TIMEOUT_MS : MAIN_HARD_TIMEOUT_MS; }

    boolean done() { return done; }

    boolean failed() { return failed; }

    String error() { return error; }

    boolean async() { return thread != null; }

    RoadGraph result() { return planner.result(); }

    void cancel() { if (thread != null) thread.interrupt(); }

    /** Hard timeout: stop the worker and end as failed (CampaignRoads.finishJob logs it and schedules the retry). */
    void timeout(String why) {
        error = why;
        failed = true;
        if (thread != null) thread.interrupt();
        else done = true;
    }

    long elapsedMs() { return (System.nanoTime() - startedNanos) / 1_000_000; }

    int probes() { return planner.heights().probes(); }

    /** Mean generator probe (noise column) time, ms; NaN before the first. */
    double msPerProbe() {
        int n = probes();
        return n == 0 ? Double.NaN : planner.heights().probeNanos() / 1e6 / n;
    }

    /** Worker CPU time / wall time since start (0..1); -1 when unknown (server-thread job or no thread CPU clock). */
    double cpuShare() {
        if (thread == null || !THREADS.isThreadCpuTimeSupported()) return -1;
        try {
            long cpu = THREADS.getThreadCpuTime(thread.getId());
            long wall = System.nanoTime() - startedNanos;
            return cpu < 0 || wall <= 0 ? -1 : Math.min(1, cpu / (double) wall);
        } catch (UnsupportedOperationException ex) { return -1; }
    }

    /** Seconds still to go by the fraction done so far; -1 while too early to tell. */
    long etaSeconds() {
        double f = planner.fraction();
        if (f < 0.03) return -1;
        return Math.round(elapsedMs() / 1000.0 * (1 - f) / f);
    }

    /** Milliseconds since the planner last fetched a probe or expanded an A* node (watchdog). */
    long idleMs() {
        long work = (long) probes() + planner.expansionsSoFar() + planner.pairsDone();
        long now = System.nanoTime();
        if (work != lastWork) { lastWork = work; lastWorkNanos = now; }
        return (now - lastWorkNanos) / 1_000_000;
    }

    boolean stalled() { return !done && idleMs() >= CampaignRoads.STALL_MS; }

    /** One status line: mode, edges, stage and its progress, probes (ms each), A* expansions, elapsed, CPU share, ETA, stall flag. */
    String progress() {
        double ms = msPerProbe(), cpu = cpuShare();
        long eta = etaSeconds();
        return (async() ? "后台线程" : "主线程时间片") + " 边 " + planner.pairsDone() + "/" + planner.pairsTotal()
                + " 阶段 " + planner.stage() + " 总进度 " + Math.round(planner.fraction() * 100) + "%"
                + " 探针 " + probes() + (Double.isNaN(ms) ? "" : String.format("（%.2f ms/针）", ms))
                + (noise == null ? "" : " 复用地形 " + noise.reused())
                + " A* " + planner.expansionsSoFar() + " 已用 " + elapsedMs() / 1000 + " s"
                + (cpu >= 0 ? " CPU " + Math.round(cpu * 100) + "%" : "")
                + " 预计还要 " + (eta < 0 ? "?" : eta + " s")
                + (stalled() ? " 【卡住？" + idleMs() / 1000 + " s 无进展】" : "");
    }

    /**
     * Server-thread watchdog, called every tick the job runs: a progress line each minute, one warning (with the worker's stack
     * and state) when nothing moved for STALL_MS, one when the job passes SOFT_BUDGET_MS, and the hard timeout.
     */
    void watch() {
        long now = System.nanoTime();
        if (now >= nextLogNanos) {
            nextLogNanos = now + 60_000_000_000L;
            RadarAddonMod.LOGGER.info("Campaign roads: zone {} planning … {}", zone, progress());
        }
        if (stalled() && !stallWarned) {
            stallWarned = true;
            Throwable where = new Throwable("road planner worker stack (not an error)");
            if (thread != null) where.setStackTrace(thread.getStackTrace());
            RadarAddonMod.LOGGER.warn("Campaign roads: zone {} planning made no progress for {} s (worker {}): {}", zone, idleMs() / 1000,
                    thread == null ? "server thread" : thread.getState(), progress(), where);
        }
        if (!budgetWarned && elapsedMs() >= CampaignRoads.SOFT_BUDGET_MS) {
            budgetWarned = true;
            RadarAddonMod.LOGGER.warn("Campaign roads: zone {} planning over its {} s budget: {}", zone, CampaignRoads.SOFT_BUDGET_MS / 1000, progress());
        }
        if (elapsedMs() >= hardTimeoutMs() && !failed) {
            String why = "timeout after " + elapsedMs() / 1000 + " s (" + probes() + " probes, " + planner.pairsDone() + "/" + planner.pairsTotal() + " edges, stage " + planner.stage() + ")";
            RadarAddonMod.LOGGER.error("Campaign roads: zone {} planning {}", zone, why);
            timeout(why);
        } else if (failed && !done && elapsedMs() >= hardTimeoutMs() + 30_000) {
            // the worker did not answer the interrupt (blocked inside the generator?): let the zone queue move on without it
            RadarAddonMod.LOGGER.error("Campaign roads: zone {} planning worker ignored the interrupt ({}); abandoned", zone, thread == null ? "-" : thread.getState());
            done = true;
        }
    }
}
