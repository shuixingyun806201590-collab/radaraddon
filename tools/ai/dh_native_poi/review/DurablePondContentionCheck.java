package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPondDependencies;
import com.yourname.radaraddon.campaign.city.CityPondDependencyAccess;
import com.yourname.radaraddon.campaign.city.CityPondPos;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareBackend;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Actual scheduler + actual durable pond dependency state, mirroring BUILDING cities' base-chunk renewal. */
public final class DurablePondContentionCheck implements DhGroundObjectPrepareBackend<Object>, CityPondDependencyAccess<Object> {
    private final Object world = new Object();
    private final DhGroundObjectPrepareQueue<Object> queue = new DhGroundObjectPrepareQueue<>(this);
    private long tick;
    private int dependencyAcquires;
    public boolean wanted(Object w, int x, int z) { return true; }
    public boolean captured(Object w, int x, int z) { return true; }
    public double millisPerTick(Object w) { return 1; }
    public CompletableFuture<Boolean> acquire(Object w, int x, int z, long ticket, boolean actual) {
        if (x >= 100) dependencyAcquires++;
        return CompletableFuture.completedFuture(true);
    }
    public void ready(Object w, int x, int z, long now) {}
    public void release(Object w, int x, int z, long ticket) {}
    public void failure(Object w, int x, int z, Throwable failure) { throw new AssertionError(failure); }
    public boolean prepare(Object w, long chunk, UUID owner) {
        int x = (int) chunk, z = (int) (chunk >> 32);
        return queue.offer(w, x, z, 1, tick, owner) && queue.holdsReady(w, x, z, owner, tick);
    }
    public void release(Object w, long chunk, UUID owner) { queue.releaseOwner(w, (int) chunk, (int) (chunk >> 32), owner); }
    private void run() {
        int cities = 2 + DhGroundObjectPrepareQueue.MAX_READY; // default native concurrency plus resident allowance
        UUID[] owners = new UUID[cities];
        @SuppressWarnings("unchecked") CityPondDependencies<Object>[] ponds = new CityPondDependencies[cities];
        for (int i = 0; i < cities; i++) { owners[i] = UUID.randomUUID(); ponds[i] = new CityPondDependencies<>(this); }
        for (tick = 0; tick < 12; tick++) {
            for (int i = 0; i < cities; i++) prepare(world, i, owners[i]);
            queue.tick(tick, 2, 35);
        }
        if (queue.activeCount() != cities) throw new AssertionError("base leases were not established");
        for (; tick < 1012; tick++) {
            for (int i = 0; i < cities; i++) {
                // CampaignCityBuild.build claims the task chunk before beforeChunk restores/advances its durable fill.
                prepare(world, i, owners[i]);
                ponds[i].begin(world, i, tick, true);
                ponds[i].missing(new CityPondPos((100 + i) * 16, 63, 0));
                if (ponds[i].refusal() != null) throw new AssertionError("durable intent unexpectedly abandoned");
            }
            queue.tick(tick, 2, 35);
        }
        System.out.println("active=" + queue.activeCount() + " pending=" + queue.pendingCount()
                + " dependencyAcquires=" + dependencyAcquires + " after1000Ticks=true");
        if (dependencyAcquires == 0) throw new AssertionError("all durable pond cities hold base chunks while their required next chunks starve");
    }
    public static void main(String[] args) { new DurablePondContentionCheck().run(); }
}
