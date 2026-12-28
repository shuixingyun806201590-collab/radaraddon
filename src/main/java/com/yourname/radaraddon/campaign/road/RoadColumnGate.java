package com.yourname.radaraddon.campaign.road;

import java.util.concurrent.CancellationException;
import java.util.concurrent.locks.LockSupport;

/**
 * Single producer (planner) and single consumer (server). Only the server is ever
 * given the live terrain. Waiting here suspends the planner even in non-resumable
 * phases such as waterSpans and link profiling. The tick thread never waits.
 */
public final class RoadColumnGate implements RoadTerrain {
    public static final long BUDGET_NS = 250_000L;
    private final RoadArea area;
    private final Thread worker;
    private volatile boolean pending;
    private int x, z;
    private int[] answer;
    private RuntimeException error;
    private long debt, calls, cost;

    public RoadColumnGate(RoadArea area, Thread worker) {
        this.area = area;
        this.worker = worker;
    }

    @Override public int[] column(int x, int z) {
        if (Thread.currentThread() != worker) throw new IllegalStateException("not the road planner");
        this.x = x;
        this.z = z;
        pending = true;
        while (pending) {
            if (worker.isInterrupted()) throw new CancellationException("road job stopped");
            LockSupport.park(this);
        }
        if (error != null) throw error;
        return answer;
    }

    @Override public int floor(int x,int z) { return column(x,z)[0]; }
    @Override public int surface(int x,int z) { return column(x,z)[1]; }
    @Override public boolean blocked(int x,int z) { return area.blocked(x,z); }
    @Override public double[][] nodeObstacles() { return area.nodeObstacles.toArray(new double[0][]); }

    /** Server tick. No saved-up credit or catch-up bursts. At most one column across all planner phases. */
    public void serve(RoadTerrain live) {
        if (debt > 0) { debt -= BUDGET_NS; return; }
        if (!pending || worker.isInterrupted()) return;
        long start = System.nanoTime();
        try {
            answer = live.column(x,z);
        } catch (RuntimeException failure) {
            error = failure;
        } finally {
            long elapsed = System.nanoTime() - start;
            calls++;
            cost += elapsed;
            debt = Math.max(0, debt + elapsed - BUDGET_NS);
            pending = false;
            LockSupport.unpark(worker);
        }
    }

    public long calls() { return calls; }
    public long costNanos() { return cost; }
}
