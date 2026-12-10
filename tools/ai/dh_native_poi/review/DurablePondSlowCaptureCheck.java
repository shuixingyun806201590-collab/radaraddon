package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPondDependencies;
import com.yourname.radaraddon.campaign.city.CityPondDependencyAccess;
import com.yourname.radaraddon.campaign.city.CityPondPos;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareBackend;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Independent actual queue/dependency check when DH never confirms capture; not a substitute for the Build caller test. */
public final class DurablePondSlowCaptureCheck implements DhGroundObjectPrepareBackend<Object>, CityPondDependencyAccess<Object> {
    private final Object world = new Object();
    private final DhGroundObjectPrepareQueue<Object> queue = new DhGroundObjectPrepareQueue<>(this);
    private long tick;
    private int maxActive, maxPending, fills;

    public boolean wanted(Object w, int x, int z) { return true; }
    public boolean captured(Object w, int x, int z) { return false; }
    public double millisPerTick(Object w) { return 1; }
    public CompletableFuture<Boolean> acquire(Object w, int x, int z, long ticket, boolean actual) {
        if (!actual) throw new AssertionError("a fill must request an actual world chunk");
        return CompletableFuture.completedFuture(true);
    }
    public void ready(Object w, int x, int z, long now) {}
    public void release(Object w, int x, int z, long ticket) {}
    public void failure(Object w, int x, int z, Throwable failure) { throw new AssertionError(failure); }
    public boolean prepare(Object w, long chunk, UUID owner) {
        return queue.offer(w, (int) chunk, (int) (chunk >> 32), 1, tick, owner)
                && queue.holdsReady(w, (int) chunk, (int) (chunk >> 32), owner, tick);
    }
    public void release(Object w, long chunk, UUID owner) {
        queue.releaseOwner(w, (int) chunk, (int) (chunk >> 32), owner);
    }

    private void run(int cities) {
        UUID[] bases = new UUID[cities];
        @SuppressWarnings("unchecked") CityPondDependencies<Object>[] deps = new CityPondDependencies[cities];
        int[] cursor = new int[cities];
        for (int i = 0; i < cities; i++) { bases[i] = UUID.randomUUID(); deps[i] = new CityPondDependencies<>(this); }
        for (tick = 0; tick < 20; tick++) {
            for (int i = 0; i < cities; i++) prepare(world, i, bases[i]);
            queue.tick(tick, 2, 35);
        }
        if (queue.activeCount() != 6) throw new AssertionError("resident queue was not full before the fill transition");
        for (; tick < 2000 && fills < cities * 2; tick++) {
            for (int i = 0; i < cities; i++) {
                // Mirrors the reviewed resumePending boundary: retire construction before holding the actual fill position.
                release(world, i, bases[i]);
                if (cursor[i] == 2) continue;
                deps[i].begin(world, i, tick, true);
                CityPondPos next = new CityPondPos((100 + 100 * cursor[i] + i) * 16, 63, 0);
                if (deps[i].holdFill(next)) { cursor[i]++; fills++; }
                if (deps[i].requestedCount() != 1 || deps[i].refusal() != null)
                    throw new AssertionError("durable fill must retain intent and at most one current dependency");
                if (cursor[i] == 2) deps[i].release();
            }
            queue.tick(tick, 2, 35);
            maxActive = Math.max(maxActive, queue.activeCount()); maxPending = Math.max(maxPending, queue.pendingCount());
            if (queue.activeCount() > 6) throw new AssertionError("resident bound exceeded");
        }
        if (fills != cities * 2) throw new AssertionError("unconfirmed capture prevented finite progress: " + fills);
        long completedAt = tick;
        for (int i = 0; i < DhGroundObjectPrepareQueue.COPY_TICKS + 2; i++, tick++) queue.tick(tick, 2, 35);
        if (queue.activeCount() != 0 || queue.pendingCount() != 0) throw new AssertionError("released leases did not drain after finite grace");
        System.out.println("PASS cities=" + cities + " fills=" + fills + " completedTick=" + completedAt
                + " maxActive=" + maxActive + " maxPending=" + maxPending + " capturedAlwaysFalse=true drained=true");
    }
    public static void main(String[] args) {
        new DurablePondSlowCaptureCheck().run(6);
        new DurablePondSlowCaptureCheck().run(8);
    }
}
