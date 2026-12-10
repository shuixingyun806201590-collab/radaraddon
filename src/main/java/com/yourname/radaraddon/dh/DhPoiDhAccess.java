package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.RadarAddonMod;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Optional native DH publication. Tick methods enqueue work or read local state only.
 * No DH class is linked in a signature, no database/config is written directly, and no
 * success state claims that DH has stored, delivered or rendered the buildings.
 * The caller owns FULL chunk leases and must keep their lifetime bounded independently.
 * If a foreign call ignores interruption, its sole daemon may retain its current
 * world/chunk until it returns or the process exits; queued references are cancelled.
 */
public final class DhPoiDhAccess implements AutoCloseable {
    private static final int MAX_TRACKED_LEVELS = 16;
    private static final AtomicLong IDS = new AtomicLong();
    private static DhPoiDhAccess instance;
    private static boolean absent;

    private final Object lock = new Object();
    private final DhPoiDhBridge bridge;
    private final LongSupplier clock;
    private final ThreadPoolExecutor executor;
    private final IdentityHashMap<ServerLevel, DhPoiDhLevelState> worlds = new IdentityHashMap<>();
    private final long operationTimeout;
    private final long queueTimeout;
    private final long lookupCooldown;
    private DhPoiDhTask active;
    private boolean closed;
    private boolean poisoned;
    private String serviceDetail = "DH level discovery has not run";
    private long warnedAt = Long.MIN_VALUE;

    /** Does not initialise or call DH. The first ready() call schedules real discovery. */
    public static synchronized Optional<DhPoiDhAccess> optional() {
        if (absent) return Optional.empty();
        if (instance != null) {
            synchronized (instance.lock) {
                // A hung foreign call is never replaced with a new worker, even on reconnect.
                if (instance.poisoned || !instance.closed || !instance.executor.isTerminated()) {
                    return Optional.of(instance);
                }
            }
        }
        try {
            ClassLoader loader = DhPoiDhAccess.class.getClassLoader();
            Class.forName("com.seibel.distanthorizons.api.DhApi", false, loader);
            instance = new DhPoiDhAccess(new DhPoiReflectiveDhBridge(loader), System::nanoTime,
                    16, TimeUnit.SECONDS.toNanos(5), TimeUnit.SECONDS.toNanos(10), TimeUnit.SECONDS.toNanos(1));
            return Optional.of(instance);
        } catch (ClassNotFoundException missing) {
            absent = true;
            return Optional.empty();
        } catch (LinkageError unsupported) {
            absent = true;
            RadarAddonMod.LOGGER.warn("DH POI adapter could not load the optional public API", unsupported);
            return Optional.empty();
        }
    }

    DhPoiDhAccess(DhPoiDhBridge bridge, LongSupplier clock, int queueCapacity,
            long operationTimeout, long queueTimeout, long lookupCooldown) {
        if (queueCapacity < 1 || operationTimeout <= 0 || queueTimeout <= 0 || lookupCooldown < 0) {
            throw new IllegalArgumentException("Invalid bounded DH worker settings");
        }
        this.bridge = bridge;
        this.clock = clock;
        this.operationTimeout = operationTimeout;
        this.queueTimeout = queueTimeout;
        this.lookupCooldown = lookupCooldown;
        long workerId = IDS.incrementAndGet();
        executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), runnable -> {
                    Thread thread = new Thread(runnable, "radaraddon-dh-poi-" + workerId);
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    /** Nonblocking. Schedules discovery even when the first answer is false. */
    public boolean ready(ServerLevel level) {
        if (level == null) return false;
        synchronized (lock) {
            maintainLocked();
            if (closed) return false;
            DhPoiDhLevelState world = worldLocked(level);
            if (world == null) return false;
            long now = clock.getAsLong();
            if (world.discovery == null && (!world.lookupAttempted || now - world.nextLookup >= 0)) {
                world.lookupAttempted = true;
                world.nextLookup = now + lookupCooldown;
                DhPoiDhTask task = new DhPoiDhTask(this, world, null, 0, null, now);
                world.discovery = task;
                if (!enqueueLocked(task)) world.discovery = null;
            }
            return world.ready;
        }
    }

    /**
     * Queue a stable, already-built real LevelChunk. This does not request or load chunks.
     * Retain a finite caller-owned lease after SUBMITTED_UNCONFIRMED; a grace period is
     * only a processing opportunity, not proof that DH finished using the chunk.
     */
    public DhPoiPublishHandle publish(ServerLevel level, LevelChunk chunk) {
        DhPoiPublishHandle handle = new DhPoiPublishHandle(IDS.incrementAndGet());
        if (level == null || chunk == null || chunk.getLevel() != level) {
            handle.finish(DhPoiPublishState.REJECTED, "Expected a real chunk belonging to the supplied server level");
            return handle;
        }
        long chunkPos = chunk.getPos().toLong();
        synchronized (lock) {
            maintainLocked();
            if (closed) {
                handle.finish(DhPoiPublishState.UNAVAILABLE, serviceDetail);
                return handle;
            }
            DhPoiDhLevelState world = worldLocked(level);
            if (world == null) {
                handle.finish(DhPoiPublishState.REJECTED, "DH POI tracked-level limit reached");
                return handle;
            }
            DhPoiDhTask existing = world.publications.get(chunkPos);
            if (existing != null && !existing.handle.terminal()) {
                if (existing.chunk == chunk) return existing.handle;
                handle.finish(DhPoiPublishState.REJECTED, "Another live chunk object at this position is already queued");
                return handle;
            }
            DhPoiDhTask task = new DhPoiDhTask(this, world, chunk, chunkPos, handle, clock.getAsLong());
            world.publications.put(chunkPos, task);
            if (!enqueueLocked(task)) world.publications.remove(chunkPos, task);
            return handle;
        }
    }

    /** Drives timeout checks without querying DH or its database. */
    public DhPoiPublishState poll(DhPoiPublishHandle handle) {
        if (handle == null) return DhPoiPublishState.UNAVAILABLE;
        synchronized (lock) { maintainLocked(); }
        return handle.state();
    }

    public String detail() {
        synchronized (lock) { maintainLocked(); return serviceDetail; }
    }

    /** Local lifecycle state only. Callers may retry optional() after a normal close;
     * its factory still quarantines poisoned or physically running workers. */
    public boolean isClosed() {
        synchronized (lock) { return closed; }
    }

    /** Drops references and queued work for exactly this world identity. */
    public void cancelLevel(ServerLevel level) {
        synchronized (lock) {
            DhPoiDhLevelState world = worlds.remove(level);
            if (world != null) cancelWorldLocked(world, "Server level unloaded or POI work was cancelled");
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (closed) return;
            closed = true;
            serviceDetail = "DH POI adapter closed; no client visibility was confirmed";
            for (DhPoiDhLevelState world : worlds.values()) cancelWorldLocked(world, serviceDetail);
            worlds.clear();
            executor.shutdownNow();
        }
    }

    private DhPoiDhLevelState worldLocked(ServerLevel level) {
        DhPoiDhLevelState existing = worlds.get(level);
        if (existing != null) return existing;
        if (worlds.size() >= MAX_TRACKED_LEVELS) return null;
        DhPoiDhLevelState created = new DhPoiDhLevelState(level);
        worlds.put(level, created);
        return created;
    }

    private boolean enqueueLocked(DhPoiDhTask task) {
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException full) {
            task.cancel(DhPoiPublishState.REJECTED, "Bounded DH API queue is full or closed; retry later");
            serviceDetail = "Bounded DH API queue is full or closed";
            warnLocked("DH POI API queue rejected work", full);
            return false;
        }
    }

    private void maintainLocked() {
        long now = clock.getAsLong();
        if (active != null && now - active.startedAt >= operationTimeout && !closed) {
            poisoned = true;
            closed = true;
            serviceDetail = "DH API call timed out; worker quarantined until game restart";
            active.cancel(DhPoiPublishState.TIMED_OUT, serviceDetail);
            for (DhPoiDhLevelState world : worlds.values()) cancelWorldLocked(world, serviceDetail);
            worlds.clear();
            // Interrupt is advisory. A foreign call that ignores it keeps this sole daemon;
            // shutdown forbids creating replacement workers or accumulating fresh queries.
            executor.shutdownNow();
            warnLocked(serviceDetail, new IllegalStateException("External DH operation exceeded its deadline"));
            return;
        }
        if (executor.getQueue().isEmpty()) return;
        for (Runnable item : new ArrayList<>(executor.getQueue())) {
            if (item instanceof DhPoiDhTask task && now - task.enqueuedAt >= queueTimeout) {
                executor.remove(task);
                task.cancel(DhPoiPublishState.TIMED_OUT, "DH request expired before the worker could start it");
                forgetLocked(task);
            }
        }
    }

    private void cancelWorldLocked(DhPoiDhLevelState world, String reason) {
        world.valid = false;
        world.ready = false;
        if (world.discovery != null) {
            executor.remove(world.discovery);
            world.discovery.cancel(DhPoiPublishState.CANCELLED, reason);
            world.discovery = null;
        }
        for (DhPoiDhTask task : world.publications.values()) {
            executor.remove(task);
            task.cancel(DhPoiPublishState.CANCELLED, reason);
        }
        world.publications.clear();
        world.level = null;
    }

    private void forgetLocked(DhPoiDhTask task) {
        if (task.handle == null) {
            if (task.world.discovery == task) task.world.discovery = null;
        } else {
            task.world.publications.remove(task.chunkPos, task);
        }
        task.chunk = null;
    }

    void execute(DhPoiDhTask task) {
        ServerLevel level;
        LevelChunk chunk;
        synchronized (lock) {
            maintainLocked();
            if (closed || task.cancelled || !task.world.valid) { forgetLocked(task); return; }
            if (clock.getAsLong() - task.enqueuedAt >= queueTimeout) {
                task.cancel(DhPoiPublishState.TIMED_OUT, "DH request expired before execution");
                forgetLocked(task);
                return;
            }
            active = task;
            task.startedAt = clock.getAsLong();
            level = task.world.level;
            chunk = task.chunk;
            if (task.handle != null) task.handle.running();
        }
        try {
            DhPoiDhContext context = bridge.select(level);
            synchronized (lock) {
                maintainLocked();
                if (closed || task.cancelled || !task.world.valid) return;
                task.world.ready = context != null;
                task.world.nextLookup = clock.getAsLong() + lookupCooldown;
                serviceDetail = context == null ? "DH has no writable loaded wrapper for this server world"
                        : "DH public API and exact server world are available; client visibility is unconfirmed";
                if (task.handle == null) return;
                if (context == null) {
                    task.handle.finish(DhPoiPublishState.UNAVAILABLE, serviceDetail);
                    return;
                }
            }
            DhPoiDhReply reply = bridge.publish(context, level, chunk);
            synchronized (lock) {
                maintainLocked();
                if (closed || task.cancelled || !task.world.valid) return;
                if (reply == null) throw new IllegalStateException("DH bridge returned no reply");
                task.handle.finish(reply.accepted() ? DhPoiPublishState.SUBMITTED_UNCONFIRMED
                        : DhPoiPublishState.FAILED, reply.detail());
                if (!reply.accepted()) {
                    task.world.ready = false;
                    warnLocked(reply.detail(), new IllegalStateException("DH rejected POI publication"));
                }
            }
        } catch (Throwable failure) {
            synchronized (lock) {
                if (!task.cancelled && task.world.valid) {
                    Throwable cause = failure instanceof InvocationTargetException && failure.getCause() != null
                            ? failure.getCause() : failure;
                    task.world.ready = false;
                    serviceDetail = "DH public API failure: " + cause.getClass().getSimpleName();
                    if (task.handle != null) task.handle.finish(DhPoiPublishState.FAILED, serviceDetail);
                    warnLocked(serviceDetail, cause);
                }
                if (failure instanceof VirtualMachineError || failure instanceof ThreadDeath) {
                    poisoned = true;
                    closed = true;
                    serviceDetail = "DH worker stopped after a fatal external failure";
                    for (DhPoiDhLevelState world : worlds.values()) cancelWorldLocked(world, serviceDetail);
                    worlds.clear();
                    executor.shutdownNow();
                }
            }
            if (failure instanceof VirtualMachineError error) throw error;
            if (failure instanceof ThreadDeath death) throw death;
        } finally {
            synchronized (lock) {
                if (active == task) active = null;
                forgetLocked(task);
            }
        }
    }

    private void warnLocked(String phase, Throwable failure) {
        long now = clock.getAsLong();
        if (warnedAt == Long.MIN_VALUE || now - warnedAt >= TimeUnit.SECONDS.toNanos(10)) {
            warnedAt = now;
            RadarAddonMod.LOGGER.warn("DH POI native adapter: " + phase, failure);
        }
    }
}

final class DhPoiDhLevelState {
    ServerLevel level;
    boolean valid = true;
    boolean ready;
    boolean lookupAttempted;
    long nextLookup;
    DhPoiDhTask discovery;
    final Map<Long, DhPoiDhTask> publications = new HashMap<>();

    DhPoiDhLevelState(ServerLevel level) { this.level = level; }
}

final class DhPoiDhTask implements Runnable {
    final DhPoiDhAccess owner;
    final DhPoiDhLevelState world;
    LevelChunk chunk;
    final long chunkPos;
    final DhPoiPublishHandle handle;
    final long enqueuedAt;
    long startedAt;
    boolean cancelled;

    DhPoiDhTask(DhPoiDhAccess owner, DhPoiDhLevelState world, LevelChunk chunk,
            long chunkPos, DhPoiPublishHandle handle, long enqueuedAt) {
        this.owner = owner;
        this.world = world;
        this.chunk = chunk;
        this.chunkPos = chunkPos;
        this.handle = handle;
        this.enqueuedAt = enqueuedAt;
    }

    void cancel(DhPoiPublishState state, String detail) {
        cancelled = true;
        chunk = null;
        if (handle != null) handle.finish(state, detail);
    }

    @Override
    public void run() { owner.execute(this); }
}
