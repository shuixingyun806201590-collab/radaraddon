package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectDemandPacket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/**
 * Observed objects, independent of the procedural heightfield and its truth-colour switch.
 * Client/render thread owns all state except the single immutable worker handoff.
 * A 64-block group publishes its buffers and exact 16-block coverage together.
 */
public final class DhGroundObjectClient {
    static final int MAX_CHUNKS = 4096, MAX_GROUPS = 192;
    static final long MAX_CPU_BYTES = 64L << 20, MAX_GPU_BYTES = 64L << 20;
    private static final Object GATE = new Object();
    private static final LinkedHashMap<Long, DhGroundObjectChunk> CACHE = new LinkedHashMap<>();
    private static final Map<Long, Long> VERSIONS = new HashMap<>();
    private static final Set<Long> DIRTY = new HashSet<>();
    private static final Set<Long> WAITING_ROOM = new HashSet<>();
    private static final LinkedHashSet<Long> HIDDEN_MISSING = new LinkedHashSet<>();
    private static final AtomicBoolean RELOAD_PENDING = new AtomicBoolean();
    private static final Map<Long, DhGroundObjectLive> LIVE = new HashMap<>();
    private static final List<DhGroundObjectLive> DRAW = new ArrayList<>();
    private static final Matrix4f MV = new Matrix4f(), CLIP = new Matrix4f();
    private static final FrustumIntersection FRUSTUM = new FrustumIntersection();
    private static DhGroundDhCoverageAtlas priorityAtlas;
    private static Vec3 priorityCamera;
    private static float priorityDhRadius;
    private static long priorityFingerprint, priorityAt;
    private static float policyDhRadius;
    private static int policyVanillaDistance = -1;
    private static ClientLevel world;
    private static Object connection;
    private static Object lastDemandConnection;
    private static Vec3 camera = Vec3.ZERO;
    private static Vec3 subscriptionAnchor = Vec3.ZERO;
    private static long sessionEpoch = -1, subscription = 1, serial, cpuBytes, gpuBytes;
    private static long cameraGroup = Long.MIN_VALUE;
    private static volatile long generation;
    private static ThreadPoolExecutor worker;
    private static boolean busy, uploadBlocked, demandEnabled, advertisedEnabled;
    private static int heartbeat, coverageCount, lastDraws, subscriptionRadius, demandSpacing = 10;
    private static int missingScanLeft;
    private static boolean coverageReplay;
    private static volatile DhGroundObjectJob completed;
    private static DhGroundObjectBuilt ready;
    private static DhGroundObjectUpload staging;
    private static long received, stale, evicted, committed, failed, cancelled, drawn;

    private DhGroundObjectClient() {}

    /** Called only after the packet hook verified the connection captured by its network context. */
    public static void accept(String dimension, long epoch, long token, DhGroundObjectChunk chunk) {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled(mc) || token != subscription || mc.level != world
                || !mc.level.dimension().location().toString().equals(dimension)
                || currentConnection(mc) != connection || epoch < 0) { stale++; return; }
        if (sessionEpoch != epoch) {
            if (sessionEpoch >= 0 && epoch < sessionEpoch) { stale++; return; }
            // A new authoritative world session never inherits another session's chunks.
            clearData();
            sessionEpoch = epoch;
        }
        if (Math.abs((long) chunk.chunkX) > 1875000 || Math.abs((long) chunk.chunkZ) > 1875000
                || !nearChunk(chunk.chunkX, chunk.chunkZ, camera, DhGroundConfig.meshObjectsRadius() + 128)) return;
        DhGroundObjectChunk old = CACHE.get(chunk.key());
        if (old != null && old.revision >= chunk.revision) { stale++; return; }
        long bytes = bytes(chunk);
        long replacedBytes = old == null ? 0 : bytes(old);
        while ((old == null && CACHE.size() >= MAX_CHUNKS) || cpuBytes - replacedBytes + bytes > MAX_CPU_BYTES) {
            DhGroundObjectChunk victim = null;
            double farthest = chunkScore(chunk.chunkX, chunk.chunkZ, camera);
            for (DhGroundObjectChunk cached : CACHE.values()) {
                if (cached == old) continue;
                double distance = chunkScore(cached.chunkX, cached.chunkZ, camera);
                if (distance >= farthest) { farthest = distance; victim = cached; }
            }
            // A farther arrival cannot push the nearby city/forest out of the bounded cache.
            if (victim == null) { rememberHidden(chunk.chunkX, chunk.chunkZ); return; }
            CACHE.remove(victim.key()); cpuBytes -= bytes(victim); evicted++;
            rememberHidden(victim.chunkX, victim.chunkZ);
            changed(group(victim.chunkX, victim.chunkZ));
        }
        if (old != null) { CACHE.remove(chunk.key()); cpuBytes -= replacedBytes; }
        CACHE.put(chunk.key(), chunk);
        HIDDEN_MISSING.remove(chunk.key());
        cpuBytes += bytes;
        changed(group(chunk.chunkX, chunk.chunkZ));
        received++;
    }

    /** Client tick, also called while disabled so a lease is explicitly retired once. */
    static void tick(Minecraft mc, Vec3 position) {
        Object nowConnection = currentConnection(mc);
        if (RELOAD_PENDING.getAndSet(false) || world != mc.level || connection != nowConnection) {
            forget();
            world = mc.level;
            connection = nowConnection;
        }
        camera = position;
        if (nowConnection != lastDemandConnection) demandSpacing = 10;
        else if (demandSpacing < 10) demandSpacing++;
        boolean on = enabled(mc);
        if (on) scanHiddenMissing();
        if (on && demandEnabled && heartbeat > 0) heartbeat--;
        int requestedRadius = DhGroundConfig.meshObjectsRadius();
        double sx = position.x - subscriptionAnchor.x, sz = position.z - subscriptionAnchor.z;
        boolean refresh = on && demandEnabled && demandSpacing >= 10
                && (coverageReplay || sx * sx + sz * sz >= 256.0 * 256.0 || subscriptionRadius != requestedRadius);
        if (refresh) {
            // The server restarts its nearest-first replay, including equal revisions this cache may have evicted.
            // Existing same-world CPU/GPU truth remains visible during this soft refresh.
            subscription++;
            heartbeat = 0;
        }
        if (nowConnection != null && DhGroundNetwork.CHANNEL.isRemotePresent(mc.getConnection().getConnection())) {
            if (on && demandSpacing >= 10 && (!demandEnabled || heartbeat <= 0)) {
                DhGroundNetwork.CHANNEL.sendToServer(new DhGroundObjectDemandPacket(true, requestedRadius, subscription));
                if (!demandEnabled || refresh) { subscriptionAnchor = position; subscriptionRadius = requestedRadius; }
                if (!demandEnabled || refresh) { coverageReplay = false; missingScanLeft = 0; HIDDEN_MISSING.clear(); }
                demandEnabled = true; heartbeat = 40;
                advertisedEnabled = true;
                demandSpacing = 0; lastDemandConnection = nowConnection;
            } else if (!on && advertisedEnabled && lastDemandConnection == nowConnection && demandSpacing >= 10) {
                DhGroundNetwork.CHANNEL.sendToServer(new DhGroundObjectDemandPacket(false, DhGroundConfig.meshObjectsRadius(), subscription));
                demandEnabled = false;
                advertisedEnabled = false;
                demandSpacing = 0; lastDemandConnection = nowConnection;
            }
        }
        if (!on) {
            if (!CACHE.isEmpty() || !LIVE.isEmpty() || ready != null || staging != null || busy) {
                clearData(); subscription++;
            }
            return;
        }
        prune();
        long currentGroup = group((int) Math.floor(position.x / 16), (int) Math.floor(position.z / 16));
        if (currentGroup != cameraGroup) {
            cameraGroup = currentGroup;
            // Revisit already received CPU snapshots after GPU eviction without requiring a newer server revision.
            for (long key : WAITING_ROOM) if (hasMembers(key)) DIRTY.add(key);
            WAITING_ROOM.clear();
        }
        takeCompleted();
        if (!uploadBlocked && !busy && completed == null && ready == null && staging == null) startBuild();
    }

    private static boolean enabled(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.getConnection() != null
                && DhGroundConfig.client() && DhGroundConfig.meshObjects() && DhGroundMesh.on()
                && !mc.level.dimensionType().hasCeiling();
    }

    private static Object currentConnection(Minecraft mc) {
        return mc.getConnection() == null ? null : mc.getConnection().getConnection();
    }

    private static long bytes(DhGroundObjectChunk chunk) { return 64L + (DhGroundObjectChunk.COLUMNS + 1) * 4L + chunk.size() * 9L; }
    private static long group(int cx, int cz) { return DhGroundObjectChunk.key(Math.floorDiv(cx, 4), Math.floorDiv(cz, 4)); }
    private static double distance(long group, Vec3 cam) {
        double dx = DhGroundObjectChunk.x(group) * 64.0 + 32 - cam.x;
        double dz = DhGroundObjectChunk.z(group) * 64.0 + 32 - cam.z;
        return dx * dx + dz * dz;
    }
    private static boolean nearChunk(int cx, int cz, Vec3 cam, int radius) {
        double dx = Math.max(0, Math.abs(cx * 16.0 + 8 - cam.x) - 8);
        double dz = Math.max(0, Math.abs(cz * 16.0 + 8 - cam.z) - 8);
        return dx * dx + dz * dz <= (double) radius * radius;
    }
    private static double chunkDistance(int cx, int cz, Vec3 cam) {
        double x = cx * 16.0 + 8 - cam.x, z = cz * 16.0 + 8 - cam.z;
        return x * x + z * z;
    }
    private static double chunkScore(int cx, int cz, Vec3 cam) {
        return chunkDistance(cx, cz, cam) + (externallyOwned(cx, cz) ? 1e18 : 0);
    }
    private static void rememberHidden(int cx, int cz) {
        if (!externallyOwned(cx, cz)) return;
        long key = DhGroundObjectChunk.key(cx, cz);
        HIDDEN_MISSING.remove(key); HIDDEN_MISSING.add(key);
        if (HIDDEN_MISSING.size() > MAX_CHUNKS) HIDDEN_MISSING.remove(HIDDEN_MISSING.iterator().next());
    }
    private static void scanHiddenMissing() {
        // Only a global coverage policy shrink arms this bounded scan. Ordinary movement/compiled chunk churn
        // must not restart the server's far spiral every ten ticks.
        for (int n = 0; n < 128 && missingScanLeft > 0 && !HIDDEN_MISSING.isEmpty(); n++, missingScanLeft--) {
            long key = HIDDEN_MISSING.iterator().next();
            HIDDEN_MISSING.remove(key);
            int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
            if (CACHE.containsKey(key) || !nearChunk(cx, cz, camera, DhGroundConfig.meshObjectsRadius() + 128)) continue;
            if (!externallyOwned(cx, cz)) { coverageReplay = true; missingScanLeft = 0; return; }
            HIDDEN_MISSING.add(key);
        }
    }
    private static boolean externallyOwned(int cx, int cz) {
        // A previous frame may inform residency for at most one second; it never creates or removes a draw mask.
        if (priorityAtlas == null || priorityCamera == null || System.nanoTime() - priorityAt > 1_000_000_000L) return false;
        int owners = priorityAtlas.owners(cx, cz);
        if ((owners & 2) != 0) return true;
        if ((owners & 1) == 0 || priorityDhRadius <= 0) return false;
        double x = Math.max(Math.abs(cx * 16.0 - priorityCamera.x), Math.abs(cx * 16.0 + 16 - priorityCamera.x));
        double z = Math.max(Math.abs(cz * 16.0 - priorityCamera.z), Math.abs(cz * 16.0 + 16 - priorityCamera.z));
        return x * x + z * z < (double) priorityDhRadius * priorityDhRadius;
    }
    private static double groupScore(long group, Vec3 cam, long[] liveMembers) {
        boolean any = false, covered = true;
        if (liveMembers != null) {
            for (long member : liveMembers) {
                any = true;
                if (!externallyOwned(DhGroundObjectChunk.x(member), DhGroundObjectChunk.z(member))) { covered = false; break; }
            }
        } else {
            int x = DhGroundObjectChunk.x(group) * 4, z = DhGroundObjectChunk.z(group) * 4;
            for (int dx = 0; dx < 4 && covered; dx++) for (int dz = 0; dz < 4; dz++) {
                if (!CACHE.containsKey(DhGroundObjectChunk.key(x + dx, z + dz))) continue;
                any = true;
                if (!externallyOwned(x + dx, z + dz)) { covered = false; break; }
            }
        }
        return distance(group, cam) + (any && covered ? 1e18 : 0);
    }

    /** Actual R/G proofs, from the same successfully uploaded atlas the ensuing draw uses. No DH database queries. */
    static void priorityCoverage(DhGroundDhCoverageAtlas atlas, Vec3 at, float dhRadius, int vanillaDistance) {
        long fingerprint = atlas == null ? 0 : atlas.externalFingerprint();
        boolean changed = fingerprint != priorityFingerprint || dhRadius != priorityDhRadius;
        boolean policyShrank = atlas != null && policyVanillaDistance >= 0
                && (dhRadius < policyDhRadius || (vanillaDistance >= 0 && vanillaDistance < policyVanillaDistance));
        if (atlas != null && vanillaDistance >= 0) { policyDhRadius = dhRadius; policyVanillaDistance = vanillaDistance; }
        priorityAtlas = atlas; priorityCamera = at; priorityDhRadius = dhRadius;
        priorityFingerprint = fingerprint; priorityAt = System.nanoTime();
        if (changed) {
            for (long key : WAITING_ROOM) if (hasMembers(key)) DIRTY.add(key);
            WAITING_ROOM.clear();
        }
        if (policyShrank) missingScanLeft = HIDDEN_MISSING.size();
    }
    private static boolean nearGroup(long key, Vec3 cam, int radius) {
        double dx = Math.max(0, Math.abs(DhGroundObjectChunk.x(key) * 64.0 + 32 - cam.x) - 32);
        double dz = Math.max(0, Math.abs(DhGroundObjectChunk.z(key) * 64.0 + 32 - cam.z) - 32);
        return dx * dx + dz * dz <= (double) radius * radius;
    }

    private static void changed(long group) {
        WAITING_ROOM.remove(group);
        if (!LIVE.containsKey(group) && !hasMembers(group)) {
            DIRTY.remove(group); VERSIONS.remove(group); return;
        }
        VERSIONS.put(group, ++serial);
        DIRTY.add(group);
    }

    private static boolean hasMembers(long group) {
        int x = DhGroundObjectChunk.x(group) * 4, z = DhGroundObjectChunk.z(group) * 4;
        for (int dx = 0; dx < 4; dx++) for (int dz = 0; dz < 4; dz++)
            if (CACHE.containsKey(DhGroundObjectChunk.key(x + dx, z + dz))) return true;
        return false;
    }

    private static DhGroundObjectChunk[] members(long group) {
        int x = DhGroundObjectChunk.x(group) * 4, z = DhGroundObjectChunk.z(group) * 4;
        DhGroundObjectChunk[] chunks = new DhGroundObjectChunk[16];
        for (int dx = 0; dx < 4; dx++) for (int dz = 0; dz < 4; dz++)
            chunks[dx * 4 + dz] = CACHE.get(DhGroundObjectChunk.key(x + dx, z + dz));
        return chunks;
    }

    private static void prune() {
        int reach = DhGroundConfig.meshObjectsRadius();
        Iterator<Map.Entry<Long, DhGroundObjectChunk>> cache = CACHE.entrySet().iterator();
        while (cache.hasNext()) {
            DhGroundObjectChunk chunk = cache.next().getValue();
            if (nearChunk(chunk.chunkX, chunk.chunkZ, camera, reach + 128)) continue;
            cache.remove(); cpuBytes -= bytes(chunk); evicted++;
            changed(group(chunk.chunkX, chunk.chunkZ));
        }
        Iterator<Map.Entry<Long, DhGroundObjectLive>> live = LIVE.entrySet().iterator();
        while (live.hasNext()) {
            DhGroundObjectLive shown = live.next().getValue();
            if (nearGroup(shown.group, camera, reach + 64)) continue;
            live.remove(); retire(shown);
            if (hasMembers(shown.group)) { DIRTY.remove(shown.group); WAITING_ROOM.add(shown.group); }
            else { DIRTY.remove(shown.group); VERSIONS.remove(shown.group); WAITING_ROOM.remove(shown.group); }
        }
    }

    private static void startBuild() {
        long nearest = 0;
        double best = Double.POSITIVE_INFINITY;
        for (long key : DIRTY) {
            double d = groupScore(key, camera, null);
            if (d < best) { best = d; nearest = key; }
        }
        if (!Double.isFinite(best)) return;
        DhGroundObjectJob job = new DhGroundObjectJob(generation, nearest, VERSIONS.get(nearest), members(nearest));
        if (worker == null) worker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1), task -> {
                    Thread thread = new Thread(task, "radaraddon-far-objects");
                    thread.setDaemon(true); thread.setPriority(Thread.NORM_PRIORITY - 1); return thread;
                });
        busy = true;
        try {
            worker.execute(() -> {
                try { job.built = DhGroundObjectMeshBuild.build(job.generation, job.group, job.version, job.chunks,
                        () -> generation != job.generation); }
                catch (RuntimeException failure) { job.failure = failure; }
                synchronized (GATE) {
                    if (job.generation == generation) { completed = job; busy = false; }
                    else if (job.built != null) job.built.release();
                }
            });
        } catch (RuntimeException failure) {
            busy = false;
            if (++failed == 1) RadarAddonMod.LOGGER.warn("[DhGround] Object build submission failed; retaining live geometry", failure);
        }
    }

    private static boolean current(long epoch, long group, long version) {
        return epoch == generation && java.util.Objects.equals(VERSIONS.get(group), version);
    }

    private static void takeCompleted() {
        DhGroundObjectJob job;
        synchronized (GATE) { job = completed; completed = null; }
        if (job == null) return;
        if (!current(job.generation, job.group, job.version)) {
            if (job.built != null) job.built.release();
            cancelled++; return;
        }
        if (job.failure != null) {
            DIRTY.remove(job.group); // Retry when the observed content changes, not every tick on an over-budget group.
            if (!(job.failure instanceof CancellationException) && ++failed == 1)
                RadarAddonMod.LOGGER.warn("[DhGround] Object mesh build failed or exceeded its budget; retaining live geometry", job.failure);
            return;
        }
        ready = job.built;
    }

    /** One bounded GPU operation in FarMesh's shared upload budget, never a second unbounded upload loop. */
    static boolean uploadStep() {
        if (uploadBlocked || !enabled(Minecraft.getInstance())) return false;
        long started = System.nanoTime();
        try {
            if (staging == null) {
                DhGroundObjectBuilt candidate = ready;
                if (candidate == null) return false;
                ready = null;
                if (!current(candidate.generation, candidate.group, candidate.version)) { candidate.release(); cancelled++; return true; }
                if (!makeRoom(candidate)) {
                    candidate.release(); DIRTY.remove(candidate.group); WAITING_ROOM.add(candidate.group); return true;
                }
                staging = new DhGroundObjectUpload(candidate);
            }
            DhGroundObjectUpload upload = staging;
            if (!current(upload.built.generation, upload.built.group, upload.built.version)) { abortStaging(); cancelled++; return true; }
            if (upload.next < upload.built.parts.size()) {
                DhGroundObjectBufferPart part = upload.built.parts.get(upload.next);
                VertexBuffer buffer = null;
                boolean entered = false, succeeded = false;
                try {
                    buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                    buffer.bind();
                    entered = true;
                    buffer.upload(part.rendered);
                    succeeded = true;
                    part.rendered = null; // Successful vanilla upload consumes this CPU result.
                    DhGroundObjectMeshBuild.recycle(part.builder);
                    int error = org.lwjgl.opengl.GL11.glGetError();
                    if (error != org.lwjgl.opengl.GL11.GL_NO_ERROR) {
                        uploadBlocked = true;
                        throw new IllegalStateException("Object buffer upload GL error " + error);
                    }
                    upload.parts.add(new DhGroundObjectGpuPart(buffer, part.bounds, part.water, part.bytes));
                    upload.uploadedBytes += part.bytes;
                    upload.next++;
                    DhGroundFrameClock.uploaded(part.bytes);
                } catch (RuntimeException failure) {
                    if (buffer != null) close(buffer);
                    if (entered && !succeeded) {
                        // A modded throwing upload may already have consumed it. Never double-release/reuse that builder.
                        part.rendered = null;
                        uploadBlocked = true;
                    }
                    abortStaging();
                    if (++failed == 1) RadarAddonMod.LOGGER.warn("[DhGround] Object upload failed; retaining old coverage and geometry", failure);
                    return true;
                } finally { VertexBuffer.unbind(); }
            }
            if (upload.next == upload.built.parts.size()) {
                DhGroundObjectLive replacement = new DhGroundObjectLive(upload.built.group, upload.built.chunks,
                        upload.parts, upload.uploadedBytes);
                DhGroundObjectLive old = LIVE.put(replacement.group, replacement);
                gpuBytes += replacement.bytes;
                if (old != null) retire(old);
                DIRTY.remove(replacement.group);
                staging = null;
                if (replacement.chunks.length == 0) { LIVE.remove(replacement.group); VERSIONS.remove(replacement.group); }
                if ((old != null && replacement.bytes < old.bytes) || replacement.chunks.length == 0) {
                    // Actual committed capacity was released. Wake cached candidates even while the camera is stationary;
                    // do not do this while evicting for an incoming group, which would thrash the same victims.
                    for (long key : WAITING_ROOM) if (hasMembers(key)) DIRTY.add(key);
                    WAITING_ROOM.clear();
                }
                committed++;
            }
            return true;
        } finally { DhGroundFrameClock.sub(DhGroundFrameClock.UPLOAD, System.nanoTime() - started); }
    }

    private static boolean makeRoom(DhGroundObjectBuilt candidate) {
        while (gpuBytes + candidate.bytes > MAX_GPU_BYTES || (!LIVE.containsKey(candidate.group) && LIVE.size() >= MAX_GROUPS)) {
            DhGroundObjectLive victim = null;
            double farthest = groupScore(candidate.group, camera, candidate.chunks);
            for (DhGroundObjectLive shown : LIVE.values()) {
                if (shown.group == candidate.group) continue;
                double d = groupScore(shown.group, camera, shown.chunks);
                if (d >= farthest) { farthest = d; victim = shown; }
            }
            if (victim == null) return false;
            LIVE.remove(victim.group); retire(victim); evicted++;
            if (hasMembers(victim.group)) WAITING_ROOM.add(victim.group);
        }
        return true;
    }

    private static void abortStaging() {
        DhGroundObjectUpload abandoned = staging;
        staging = null;
        if (abandoned == null) return;
        for (DhGroundObjectGpuPart part : abandoned.parts) close(part.buffer());
        abandoned.built.release();
    }

    /** Same prepared set is used by the ownership atlas and the subsequent object draw. */
    static int prepareCoverage(Vec3 cam) {
        DRAW.clear(); coverageCount = 0;
        Minecraft mc = Minecraft.getInstance();
        if (!enabled(mc) || mc.level != world || currentConnection(mc) != connection) return 0;
        int reach = DhGroundConfig.meshObjectsRadius();
        for (DhGroundObjectLive shown : LIVE.values()) {
            if (!nearGroup(shown.group, cam, reach)) continue;
            DRAW.add(shown); coverageCount += shown.chunks.length;
        }
        return coverageCount;
    }

    static void copyCoverage(int[] target, int offset) {
        for (DhGroundObjectLive shown : DRAW) for (long key : shown.chunks) {
            target[offset++] = DhGroundObjectChunk.x(key) * 16;
            target[offset++] = DhGroundObjectChunk.z(key) * 16;
            target[offset++] = 16;
        }
    }

    static int draw(ShaderInstance shader, Matrix4f view, Matrix4f projection, Vec3 cam,
            boolean afterPack, boolean waterPass, boolean compositePass, float curve, float curveFrom) {
        int calls = 0;
        shader.safeGetUniform("FarObject").set(1f);
        try {
            for (DhGroundObjectLive shown : DRAW) {
                float x = (float) (DhGroundObjectChunk.x(shown.group) * 64.0 - cam.x);
                float z = (float) (DhGroundObjectChunk.z(shown.group) * 64.0 - cam.z);
                Matrix4f mv = MV.set(view).translate(x, (float) -cam.y, z);
                FRUSTUM.set(CLIP.set(projection).mul(mv), false);
                shader.safeGetUniform("FarOrigin").set(x, (float) -cam.y, z);
                for (DhGroundObjectGpuPart part : shown.parts) {
                    if (compositePass && part.water() != waterPass) continue;
                    if (!afterPack && part.bounds() != null && !part.bounds().visible(FRUSTUM, x, z, curve, curveFrom)) continue;
                    part.buffer().bind();
                    if (afterPack) DhGroundMeshAfterPack.draw(part.buffer(), mv, projection, shader);
                    else part.buffer().drawWithShader(mv, projection, shader);
                    calls++;
                }
            }
        } finally {
            shader.safeGetUniform("FarObject").set(0f);
            VertexBuffer.unbind();
        }
        lastDraws = calls; drawn += calls;
        return calls;
    }

    private static void close(VertexBuffer buffer) {
        try { buffer.close(); }
        catch (RuntimeException failure) {
            if (++failed == 1) RadarAddonMod.LOGGER.warn("[DhGround] Object buffer retirement failed", failure);
        }
    }
    private static void retire(DhGroundObjectLive shown) {
        gpuBytes -= shown.bytes;
        for (DhGroundObjectGpuPart part : shown.parts) close(part.buffer());
    }

    private static void clearData() {
        synchronized (GATE) {
            generation++;
            if (completed != null && completed.built != null) completed.built.release();
            completed = null; busy = false;
            if (worker != null) worker.getQueue().clear();
        }
        if (ready != null) { ready.release(); ready = null; }
        abortStaging();
        for (DhGroundObjectLive shown : LIVE.values()) retire(shown);
        CACHE.clear(); VERSIONS.clear(); DIRTY.clear(); WAITING_ROOM.clear(); HIDDEN_MISSING.clear(); LIVE.clear(); DRAW.clear();
        cpuBytes = gpuBytes = 0; coverageCount = 0; uploadBlocked = false;
        cameraGroup = Long.MIN_VALUE;
        priorityAtlas = null; priorityCamera = null; priorityFingerprint = 0; priorityAt = 0; priorityDhRadius = 0;
        policyDhRadius = 0; policyVanillaDistance = -1;
        missingScanLeft = 0; coverageReplay = false;
    }

    /** Shader reload callbacks never retire GL resources or change a live queue from the callback thread. */
    static void resourceReloaded() { RELOAD_PENDING.set(true); }

    static void forget() {
        clearData();
        subscription++;
        world = null; connection = null; sessionEpoch = -1;
        demandEnabled = false; heartbeat = 0;
    }

    static String status() {
        return "; observed objects " + (DhGroundConfig.meshObjects() ? "on" : "off") + " chunks " + CACHE.size()
                + "/" + MAX_CHUNKS + " live groups " + LIVE.size() + "/" + MAX_GROUPS + " drawn parts " + lastDraws
                + " CPU/GPU MiB " + (cpuBytes / 1048576.0) + "/" + (gpuBytes / 1048576.0)
                + " received " + received + " committed " + committed + " stale " + stale + " evicted " + evicted
                + " failed " + failed + " cancelled " + cancelled + " draws " + drawn
                + " pending " + DIRTY.size() + " waiting for residency " + WAITING_ROOM.size()
                + (uploadBlocked ? " upload quarantined until reset" : "");
    }
}
