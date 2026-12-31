package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadColumnGate;
import com.yourname.radaraddon.campaign.road.RoadPlanner;
import com.yourname.radaraddon.campaign.road.RoadPlanGuard;
import com.yourname.radaraddon.world.FlightWorkPressure;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;

/**
 * One zone's planner. A reviewed detached generator supplies the worker directly.
 * Other generator types use async chunk scans with a gate only for already loaded unsaved heightmaps.
 */
final class CampaignRoadJob {
    static final long WORKER_SLICE_NS = 10_000_000L;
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
    final CampaignRoadSource source;
    private final RoadColumnGate gate;
    private final CampaignRoadLevelTerrain live;
    private long interruptedAt;

    CampaignRoadJob(int zone, RoadPlanner planner, Thread thread, CampaignRoadSource source, long startedAt, RoadPlanGuard guard) {
        this.source = source;
        this.gate = source.gate();
        this.live = source.live();
        this.guard = guard;
        this.zone = zone;
        this.planner = planner;
        this.thread = thread;
        this.startedAt = startedAt;
    }

    private boolean missingHeightmap;

    boolean waitingForHeightmap() { return missingHeightmap; }

    static long heightRetryTicks(int attempt) {
        return 20L * (attempt <= 1 ? 60 : attempt == 2 ? 120 : 300);
    }

    /** Only the server thread schedules retries and reports missing terrain. */
    void run() {
        try {
            CityPlanningSlice allocations = null;
            while (!superseded && !Thread.currentThread().isInterrupted()) {
                if (FlightWorkPressure.backgroundLevel() == 0) allocations = null;
                else if (allocations == null) {
                    allocations = new CityPlanningSlice();
                    allocations.run(); // baseline before the first pressured step
                }
                // The archive already waits for IO. Counting the wait as CPU would sleep twice.
                if (gate != null) {
                    if (planner.step(WORKER_SLICE_NS)) break;
                    if (allocations != null && !superseded) allocations.run();
                    continue;
                }
                // A non-final step consumes at least WORKER_SLICE_NS. Include its
                // usual flight/spare-core rest in the allocation window. Keep any
                // extra wait out of the next CPU batch so it cannot compound.
                try (CampaignPlanningBudget ignored = CampaignPlanningBudget.open()) {
                    if (planner.step(WORKER_SLICE_NS)) break;
                    CampaignPlanningBudget.roadCheckpoint(spareCore);
                }
                if (allocations != null && !superseded) allocations.run();
            }
            if (!failed && !superseded && Thread.currentThread().isInterrupted()) { failed = true; if (error.isEmpty()) error = "interrupted"; } // planner.step ends early on interrupt
        } catch (CampaignRoadLevelTerrain.MissingHeightmap waiting) {
            missingHeightmap = true;
            failed = true;
            error = waiting.getMessage();
        } catch (java.util.concurrent.CancellationException stopped) {
            if (!superseded && !failed) { failed = true; error = stopped.toString(); }
        } catch (Throwable t) {
            failed = true;
            error = t.toString();
            RadarAddonMod.LOGGER.error("Campaign road planning for zone {} failed", zone, t);
        } finally {
            done = true;
        }
    }

    void serve() {
        if (gate == null || done || failed || superseded) return;
        gate.serve(live);
    }

    long hardTimeoutMs() { return 2 * CampaignRoads.HARD_TIMEOUT_MS; }

    boolean done() { return done; }

    boolean failed() { return failed; }

    String error() { return error; }

    boolean needsServer() { return gate != null; }

    RoadGraph result() { return planner.result(); }

    void cancel() {
        superseded = true;
        thread.interrupt();
    }

    /** Hard timeout: stop the worker and end as failed (CampaignRoads.finishJob logs it and schedules the retry). */
    void timeout(String why) {
        interruptedAt = System.nanoTime();
        error = why;
        failed = true;
        thread.interrupt();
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

    String mode() {
        return source.mode()+(source.terrain() instanceof CampaignRoadArchive archive
                ?" 扫描 "+archive.scans()+" 已加载快照 "+gate.calls()+" 次/"+gate.costNanos()/1_000_000+" ms":"");
    }

    /** One status line: mode, edges, stage and its progress, probes (ms each), A* expansions, elapsed, CPU share, ETA, stall flag. */
    String progress() {
        double ms = msPerProbe(), cpu = cpuShare();
        long eta = etaSeconds();
        return mode() + " 边 " + planner.pairsDone() + "/" + planner.pairsTotal()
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
        long activeMs = elapsedMs();
        if (activeMs >= hardTimeoutMs() && !failed) {
            String why = "timeout after " + elapsedMs() / 1000 + " s (" + probes() + " probes, " + planner.pairsDone() + "/" + planner.pairsTotal() + " edges, stage " + planner.stage() + ")";
            RadarAddonMod.LOGGER.error("Campaign roads: zone {} planning {}", zone, why);
            timeout(why);
        } else if (failed && !done && interruptedAt != 0 && now - interruptedAt >= 30_000_000_000L) {
            // the worker did not answer the interrupt (blocked inside the generator?): let the zone queue move on without it
            RadarAddonMod.LOGGER.error("Campaign roads: zone {} planning worker ignored the interrupt ({}); abandoned", zone, thread == null ? "-" : thread.getState());
            done = true;
        }
    }
}
