package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Async base-height prefetch. Disabled until an explicit enable.
 * Two workers, 128 pending keys, 1024 cached chunks per dimension.
 * Results are approximate ceilings and never make a terrain query exact.
 */
public final class AmmoBaseHeightService {
    public static final int WORKERS = 2;
    public static final int MAX_PENDING = 128;
    public static final int MAX_CACHE = 1024;
    public static final int GRID = 9;
    public static final double LOOKAHEAD_SECONDS = 2.0;

    private static final LinkedBlockingDeque<AmmoHeightJob> QUEUE = new LinkedBlockingDeque<>(MAX_PENDING);
    private static final BlockingQueue<AmmoHeightSample> RESULTS = new ArrayBlockingQueue<>(MAX_PENDING);
    private static final Map<ServerLevel, AmmoHeightDimension> LEVELS = new IdentityHashMap<>();
    private static final ConcurrentHashMap<Integer, AmmoHeightDimension> BY_ID = new ConcurrentHashMap<>();
    private static volatile int pendingCount;
    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);
    private static final AtomicInteger STARTED = new AtomicInteger();
    private static volatile boolean enabled;
    private static volatile boolean chunkFreeEnabled;

    private AmmoBaseHeightService() {}

    public static boolean enabled() { return enabled; }

    public static void setEnabled(boolean on) {
        enabled = on;
        if (on) ensureStarted();
        else if (!chunkFreeEnabled) discardAll();
    }

    /** HSE-FLY-1 owns a separate admission switch, not the existing logical-ammo switch. */
    public static void setChunkFreeEnabled(boolean on) {
        chunkFreeEnabled = on;
        if (on) ensureStarted();
        else if (!enabled) discardAll();
    }

    private static boolean running() { return enabled || chunkFreeEnabled; }

    public static int workers() { return STARTED.get(); }

    public static boolean supported(ServerLevel level) {
        if (!enabled || level == null) return false;
        prepare(level);
        AmmoHeightDimension dim = LEVELS.get(level);
        return dim != null && dim.column != null;
    }

    /** Binds a reviewed vanilla column when the dimension fingerprint changes. */
    public static void prepare(ServerLevel level) {
        if (enabled) prepareInternal(level);
    }

    private static void prepareInternal(ServerLevel level) {
        if (!running() || level == null) return;
        AmmoTerrainProvider.requireThread(level);
        int fingerprint = AmmoVanillaHeightCapture.fingerprint(level);
        AmmoHeightDimension dim = dimension(level);
        if (dim.lastFingerprint == fingerprint) return;
        dim.lastFingerprint = fingerprint;
        // A transition to an unsupported generator must revoke the old sampler too.
        invalidate(dim);
        if (fingerprint == 0) return;
        AmmoHeightCapture capture = AmmoVanillaHeightCapture.tryCapture(level);
        if (capture == null) return;
        bind(level, capture.column(), capture.configVersion());
    }

    public static void bind(ServerLevel level, AmmoHeightColumn column, int configVersion) {
        if (level == null || column == null) return;
        AmmoTerrainProvider.requireThread(level);
        AmmoHeightDimension dim = dimension(level);
        if (dim.column != null && dim.configVersion != configVersion) {
            invalidate(dim);
        }
        dim.configVersion = configVersion;
        dim.column = column;
    }

    /** False is backpressure, a disabled service, or an unsupported dimension. It is not clear air. */
    public static boolean offer(ServerLevel level, int chunkX, int chunkZ) {
        if (!enabled || level == null) return false;
        prepareInternal(level);
        return enqueue(level, chunkX, chunkZ, false, false) >= 0;
    }

    /** Native flight remains enabled when the separate logical-ammunition runtime is disabled. */
    public static boolean offerChunkFree(ServerLevel level, int chunkX, int chunkZ) {
        if (!chunkFreeEnabled || level == null) return false;
        prepareInternal(level);
        return enqueue(level, chunkX, chunkZ, true, false) >= 0;
    }

    /**
     * Enqueue speculative chunks up to two seconds ahead. Under sustained pressure only the near prefix is queued.
     * Velocity is blocks/second. Unsampled gaps stay unknown.
     * @return how many new keys were queued
     */
    public static int prefetch(ServerLevel level, Vec3 position, Vec3 velocity) {
        return enabled ? prefetchInternal(level, position, velocity) : 0;
    }

    public static int prefetchChunkFree(ServerLevel level, Vec3 position, Vec3 velocity) {
        return chunkFreeEnabled ? prefetchInternal(level, position, velocity) : 0;
    }

    /** Called once before traversing native flight entries, on the owning server thread. */
    public static void prepareChunkFreePass(ServerLevel level) {
        if (chunkFreeEnabled) prepareInternal(level);
    }

    /** Velocity here is the native entity delta in blocks/tick. The pass already prepared the dimension. */
    public static AmmoHeightSample surfaceForMotion(ServerLevel level, Vec3 position, Vec3 delta) {
        if (!chunkFreeEnabled || !finite(position)) return null;
        if (finite(delta)) {
            double scale = 20 * LOOKAHEAD_SECONDS;
            double x = position.x + delta.x * scale, z = position.z + delta.z * scale;
            if (Math.abs(x) <= 3.0e7 && Math.abs(z) <= 3.0e7 && Math.abs(position.x) <= 3.0e7
                    && Math.abs(position.z) <= 3.0e7 && Double.isFinite(position.y + delta.y * scale))
                walk(level, position, x, z);
        }
        AmmoHeightDimension dim = LEVELS.get(level);
        return dim == null ? null : dim.cache.getAndMoveToLast(ChunkPos.asLong(chunk(position.x), chunk(position.z)));
    }

    private static int prefetchInternal(ServerLevel level, Vec3 position, Vec3 velocity) {
        if (!running() || level == null || !finite(position) || !finite(velocity)) return 0;
        prepareInternal(level);
        AmmoTerrainProvider.requireThread(level);
        double scale = LOOKAHEAD_SECONDS;
        Vec3 to = new Vec3(position.x + velocity.x * scale,
                position.y + velocity.y * scale, position.z + velocity.z * scale);
        if (!finite(to) || Math.abs(to.x) > 3.0e7 || Math.abs(to.z) > 3.0e7
                || Math.abs(position.x) > 3.0e7 || Math.abs(position.z) > 3.0e7) return 0;
        return walk(level, position, to.x, to.z);
    }

    public static AmmoHeightSample lookup(ServerLevel level, int chunkX, int chunkZ) {
        return enabled ? lookupInternal(level, chunkX, chunkZ) : null;
    }

    public static AmmoHeightSample lookupChunkFree(ServerLevel level, int chunkX, int chunkZ) {
        return chunkFreeEnabled ? lookupInternal(level, chunkX, chunkZ) : null;
    }

    /** Owning server thread, after prepareChunkFreePass/drain; the inner sweep must not re-prepare each column. */
    public static AmmoHeightSample peekChunkFree(ServerLevel level, int chunkX, int chunkZ) {
        if (!chunkFreeEnabled) return null;
        AmmoHeightDimension dim=LEVELS.get(level);
        if(dim==null) return null;
        AmmoHeightSample sample=dim.cache.getAndMoveToLast(ChunkPos.asLong(chunkX,chunkZ));
        return sample!=null && sample.generation()==dim.generation.get()
                && sample.configVersion()==dim.configVersion ? sample : null;
    }

    private static AmmoHeightSample lookupInternal(ServerLevel level, int chunkX, int chunkZ) {
        if (!running() || level == null) return null;
        AmmoTerrainProvider.requireThread(level);
        prepareInternal(level);
        drain(level);
        AmmoHeightDimension dim = LEVELS.get(level);
        if (dim == null) return null;
        AmmoHeightSample sample = dim.cache.getAndMoveToLast(ChunkPos.asLong(chunkX, chunkZ));
        if (sample == null || sample.generation() != dim.generation.get()
                || sample.configVersion() != dim.configVersion) return null;
        return sample;
    }

    /** Never {@link TerrainConfidence#EXACT}. A stored ceiling is only approximate. */
    public static TerrainConfidence confidence(ServerLevel level, int chunkX, int chunkZ) {
        return lookup(level, chunkX, chunkZ) == null ? TerrainConfidence.UNKNOWN : TerrainConfidence.APPROXIMATE;
    }

    public static void drain(ServerLevel level) {
        if (level != null) AmmoTerrainProvider.requireThread(level);
        AmmoHeightSample sample;
        int applied = 0;
        while (applied++ < 256 && (sample = RESULTS.poll()) != null) apply(sample);
    }

    public static int pending(ServerLevel level) {
        AmmoHeightDimension dim = level == null ? null : LEVELS.get(level);
        if (dim == null) return 0;
        return dim.pending.size();
    }

    public static int cached(ServerLevel level) {
        AmmoHeightDimension dim = level == null ? null : LEVELS.get(level);
        return dim == null ? 0 : dim.cache.size();
    }

    public static long rejected(ServerLevel level) {
        AmmoHeightDimension dim = level == null ? null : LEVELS.get(level);
        return dim == null ? 0 : dim.rejected;
    }

    public static long unsupported(ServerLevel level) {
        AmmoHeightDimension dim = level == null ? null : LEVELS.get(level);
        return dim == null ? 0 : dim.unsupported;
    }

    public static long discarded(ServerLevel level) {
        AmmoHeightDimension dim = level == null ? null : LEVELS.get(level);
        return dim == null ? 0 : dim.discarded;
    }

    public static boolean idle() {
        return pendingCount == 0 && QUEUE.isEmpty() && RESULTS.isEmpty();
    }

    public static void discard(ServerLevel level) {
        if (level == null) return;
        AmmoHeightDimension dim = LEVELS.remove(level);
        if (dim == null) return;
        invalidate(dim);
        BY_ID.remove(dim.id);
    }

    public static void discardAll() {
        for (AmmoHeightDimension dim : BY_ID.values()) dim.generation.incrementAndGet();
        BY_ID.clear();
        LEVELS.clear();
        pendingCount = 0;
        QUEUE.clear();
        RESULTS.clear();
    }

    static AmmoHeightDimension dimension(int id) { return BY_ID.get(id); }

    static int localColumn(int index) { return index == GRID - 1 ? 15 : index * 2; }

    private static void ensureStarted() {
        if (STARTED.get() >= WORKERS) return;
        synchronized (AmmoBaseHeightService.class) {
            while (STARTED.get() < WORKERS) {
                int index = STARTED.get();
                Thread thread = new Thread(new AmmoHeightWorker(QUEUE, RESULTS, index != 0), "radaraddon-base-height-" + index);
                thread.setDaemon(true);
                thread.start();
                STARTED.incrementAndGet();
            }
        }
    }

    private static AmmoHeightDimension dimension(ServerLevel level) {
        AmmoHeightDimension dim = LEVELS.get(level);
        if (dim != null) return dim;
        dim = new AmmoHeightDimension(NEXT_ID.getAndIncrement());
        LEVELS.put(level, dim);
        BY_ID.put(dim.id, dim);
        return dim;
    }

    /** 1 queued, 0 already pending or cached, -1 rejected or unsupported. */
    private static int enqueue(ServerLevel level, int chunkX, int chunkZ) {
        return enqueue(level, chunkX, chunkZ, false, true);
    }

    /** Actual swept columns precede speculative two-second lookahead; never wait or add workers. */
    private static int enqueue(ServerLevel level, int chunkX, int chunkZ, boolean urgent, boolean speculative) {
        return enqueue(level, chunkX, chunkZ, urgent, speculative, true);
    }

    /**
     * A corridor visit drains worker completions at its start/end, not for each
     * one of up to 128 crossed columns. The urgent single-chunk entry still
     * drains every time. Results remain approximate; exact hit logic unchanged.
     */
    private static int enqueue(ServerLevel level, int chunkX, int chunkZ,
                               boolean urgent, boolean speculative, boolean drainResults) {
        if (!running() || level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return -1;
        AmmoTerrainProvider.requireThread(level);
        if (Math.abs((long) chunkX) > 1_875_000L || Math.abs((long) chunkZ) > 1_875_000L) {
            dimension(level).rejected++;
            return -1;
        }
        // Bulk prefetch normally drains only at corridor boundaries. Near the
        // pending limit, however, harvest any worker completions before deciding
        // to reject a corridor column: an in-flight missile must not lose useful
        // future height samples merely because the 128-key queue filled mid-walk.
        if (drainResults || pendingCount >= MAX_PENDING - 16) drain(level);
        AmmoHeightDimension dim = dimension(level);
        if (dim.column == null) {
            dim.unsupported++;
            return -1;
        }
        long chunk = ChunkPos.asLong(chunkX, chunkZ);
        AmmoHeightSample cached = dim.cache.getAndMoveToLast(chunk);
        if (cached != null && cached.generation() == dim.generation.get()
                && cached.configVersion() == dim.configVersion) return 0;
        if (dim.pending.contains(chunk)) {
            if (urgent || !speculative) {
                // At most 128 entries, server thread is the sole producer. A running job is not duplicated.
                for (AmmoHeightJob queued : QUEUE) {
                    if (queued.dimensionId() == dim.id && queued.chunkKey() == chunk
                            && queued.generation() == dim.generation.get()) {
                        if ((urgent || queued.speculative()) && QUEUE.remove(queued)) QUEUE.addFirst(queued.promoted());
                        break;
                    }
                }
            }
            return 0;
        }
        if (pendingCount >= (speculative ? MAX_PENDING - 16 : MAX_PENDING)) {
            dim.rejected++;
            return -1;
        }
        dim.pending.add(chunk);
        pendingCount++;
        AmmoHeightJob job = new AmmoHeightJob(dim.id, chunk, chunkX, chunkZ, dim.generation.get(),
                dim.configVersion, dim.column, speculative);
        if (!(urgent ? QUEUE.offerFirst(job) : QUEUE.offerLast(job))) {
            dim.pending.remove(chunk);
            pendingCount--;
            dim.rejected++;
            return -1;
        }
        return 1;
    }

    private static int walk(ServerLevel level, Vec3 from, double toX, double toZ) {
        if (!running() || level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 0;
        // Only walk() enqueues speculative work. Keep the original endpoint validation,
        // full 9x9 samples, and every explicit urgent request. A cache miss stays unknown.
        double fraction = com.yourname.radaraddon.world.FlightWorkPressure.predictionFraction();
        if (fraction < 1.0) {
            toX = from.x + (toX - from.x) * fraction;
            toZ = from.z + (toZ - from.z) * fraction;
        }
        // Bulk admission is a single server-thread sweep; only the producer
        // looks at pending keys. Keep a second drain so surfaceForMotion can
        // observe completions that happened while admitting this corridor.
        drain(level);
        int accepted = 0;
        double dx = toX - from.x, dz = toZ - from.z;
        int cx = chunk(from.x), cz = chunk(from.z);
        int sx = Double.compare(dx, 0), sz = Double.compare(dz, 0);
        double tx = boundary(from.x, dx, cx, sx);
        double tz = boundary(from.z, dz, cz, sz);
        double dtx = sx == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dx);
        double dtz = sz == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dz);
        double entered = 0;
        for (int n = 0; n < MAX_PENDING; n++) {
            int status = enqueue(level, cx, cz, false, true, false);
            if (status > 0) accepted++;
            if (status < 0) break;
            double exited = Math.min(1.0, Math.min(tx, tz));
            if (entered >= 1.0 || (exited >= 1.0 && tx > 1.0 && tz > 1.0)) break;
            boolean crossX = tx <= tz, crossZ = tz <= tx;
            if (crossX && crossZ && sx != 0 && sz != 0) {
                int sideX = enqueue(level, cx + sx, cz, false, true, false);
                if (sideX > 0) accepted++;
                if (sideX < 0) break;
                int sideZ = enqueue(level, cx, cz + sz, false, true, false);
                if (sideZ > 0) accepted++;
                if (sideZ < 0) break;
            }
            if (crossX) { cx += sx; tx += dtx; }
            if (crossZ) { cz += sz; tz += dtz; }
            entered = exited;
        }
        drain(level);
        return accepted;
    }

    private static void apply(AmmoHeightSample sample) {
        AmmoHeightDimension dim = BY_ID.get(sample.dimensionId());
        if (dim != null && sample.generation() == dim.generation.get() && dim.pending.remove(sample.chunkKey())) pendingCount--;
        if (dim == null || sample.generation() != dim.generation.get()
                || sample.configVersion() != dim.configVersion || sample.maxHeight() == Integer.MIN_VALUE) {
            if (dim != null) dim.discarded++;
            return;
        }
        dim.cache.putAndMoveToLast(sample.chunkKey(), sample);
        dim.completed++;
        if (dim.cache.size() > MAX_CACHE) dim.cache.removeFirst();
    }

    private static void dropPending(AmmoHeightDimension dim) {
        pendingCount -= dim.pending.size();
        dim.pending.clear();
        int dimensionId = dim.id;
        QUEUE.removeIf(job -> job.dimensionId() == dimensionId);
        RESULTS.removeIf(sample -> sample.dimensionId() == dimensionId);
    }

    private static void invalidate(AmmoHeightDimension dim) {
        dim.generation.incrementAndGet();
        dim.cache.clear();
        dim.column = null;
        dropPending(dim);
    }

    private static boolean finite(Vec3 point) {
        return point != null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }

    private static int chunk(double block) { return (int) Math.floor(block) >> 4; }

    private static double boundary(double block, double delta, int chunk, int step) {
        if (step == 0) return Double.POSITIVE_INFINITY;
        return Math.max(0, (((step > 0 ? chunk + 1 : chunk) * 16.0) - block) / delta);
    }
}
