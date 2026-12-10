import com.yourname.radaraddon.dhground.DhGroundObjectPrepareBackend;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Run unchanged against the pre-fix and current production queue classes; only backend results are fixtures. */
public final class ReadyLeaseCounterexample {
    private static final class Backend implements DhGroundObjectPrepareBackend<Object> {
        boolean captured = true; int releases;
        final CompletableFuture<Boolean> future = new CompletableFuture<>();
        public boolean wanted(Object world, int x, int z) { return true; }
        public boolean captured(Object world, int x, int z) { return captured; }
        public double millisPerTick(Object world) { return 0; }
        public CompletableFuture<Boolean> acquire(Object world, int x, int z, long token, boolean actual) { return future; }
        public void ready(Object world, int x, int z, long tick) { }
        public void release(Object world, int x, int z, long token) { releases++; }
        public void failure(Object world, int x, int z, Throwable failure) { throw new AssertionError(failure); }
    }
    public static void main(String[] args) {
        Object world = new Object(); UUID city = new UUID(1, 2); Backend backend = new Backend();
        DhGroundObjectPrepareQueue<Object> queue = new DhGroundObjectPrepareQueue<>(backend);
        queue.offer(world, 1, 1, 0, 1, city); queue.tick(1, 1, 35); backend.future.complete(true); queue.tick(2, 1, 35);
        for (int tick = 20; tick <= 300; tick += 20) { queue.offer(world, 1, 1, 0, tick, city); queue.tick(tick, 1, 35); }
        if (!queue.holdsReady(world, 1, 1, city, 300) || backend.releases != 0) throw new AssertionError("lease fixture setup invalid");
        backend.captured = false; queue.releaseOwner(world, 1, 1, city); queue.tick(301, 1, 35);
        System.out.println("READY_LATE_EDIT captured=" + backend.captured + " active=" + queue.activeCount()
                + " releases=" + backend.releases + " timeout=" + queue.timedOut);
        if (queue.activeCount() != 1 || backend.releases != 0 || queue.timedOut != 0)
            throw new AssertionError("ready lease released before final edit confirmation");
        backend.captured = true; queue.tick(325, 1, 35);
        if (queue.activeCount() != 0 || backend.releases != 1) throw new AssertionError("confirmed edit did not release once");
        System.out.println("READY_LEASE_COUNTEREXAMPLE_PASS current-generation edit retained until confirmed");
    }
}
