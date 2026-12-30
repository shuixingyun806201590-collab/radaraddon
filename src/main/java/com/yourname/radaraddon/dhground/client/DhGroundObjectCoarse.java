package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/** Persistent lower-detail ring, independent of the fine 4096-chunk working set. No generated or missing columns are invented. */
final class DhGroundObjectCoarse {
    static final int MAX_CHUNKS = 262144, MAX_GROUPS = 1024;
    static final long MAX_CPU_BYTES = 64L << 20, MAX_GPU_BYTES = 32L << 20;
    private static final Object GATE = new Object();
    // Mix both halves of packed X/Z keys, retaining insertion order for deterministic eviction.
    private static final Long2ObjectLinkedOpenHashMap<DhGroundObjectCoarseChunk> CACHE = new Long2ObjectLinkedOpenHashMap<>();
    private static final Map<Long, DhGroundObjectLive> LIVE = new HashMap<>();
    private static final DhGroundObjectFirstPage FIRST = new DhGroundObjectFirstPage();
    // Includes every LIVE page and every CPU-only candidate. Rotate this index, never draw or eviction order.
    private static final Long2ObjectLinkedOpenHashMap<Long> VERSIONS = new Long2ObjectLinkedOpenHashMap<>();
    private static final ArrayDeque<DhGroundObjectLive> CLOSING = new ArrayDeque<>(2);
    private static final Map<Long, Integer> STEPS = new HashMap<>(), MINIMUM_STEP = new HashMap<>();
    // Do not publish a desired LOD until the complete replacement is on the GPU.
    private static final Map<Long, Integer> MASKS = new HashMap<>();
    private static final Set<Long> FINE_PARENTS = new HashSet<>();
    private static final Set<Long> DIRTY = new HashSet<>(), WAITING = new HashSet<>();
    private static final java.util.LinkedHashSet<Long> EXPANDED = new java.util.LinkedHashSet<>();
    private static final List<DhGroundObjectLive> DRAW = new ArrayList<>();
    private static final Matrix4f MV = new Matrix4f(), CLIP = new Matrix4f();
    private static final FrustumIntersection FRUSTUM = new FrustumIntersection();
    private static ThreadPoolExecutor worker;
    private static volatile long generation;
    private static volatile DhGroundObjectCoarseJob completed;
    private static boolean busy, blocked;
    private static DhGroundObjectBuilt ready;
    private static int readyStep, stagingStep, readyMask, stagingMask;
    private static boolean upgraded;
    private static DhGroundObjectUpload staging;
    private static long serial, cpuBytes, gpuBytes, committed, rejected;
    private static Vec3 camera = Vec3.ZERO;
    private static long cameraPage = Long.MIN_VALUE;
    private static long pruneAfter = Long.MIN_VALUE; // outside valid packed chunk coordinates
    private static Vec3 pruneAt;
    private static int pruneDelay, pruneRadius, pagesLeft;
    private static boolean sweeping;
    private static int closingPart, surfaceCoverage;
    private static long downgrades;
    private DhGroundObjectCoarse() {}

    static DhGroundObjectCoarseChunk cached(int x, int z) { return CACHE.get(DhGroundObjectChunk.key(x, z)); }
    /** Only an in-range published GPU page is a replacement; CPU/ready/staging records are not proof. */
    static boolean committedReplacement(long chunk, DhGroundObjectProof previous, Vec3 at) {
        long key = page(DhGroundObjectChunk.x(chunk), DhGroundObjectChunk.z(chunk));
        DhGroundObjectLive live = LIVE.get(key);
        return live != null && near(key, at, DhGroundConfig.meshObjectsRadius()) && live.proof.replaces(previous, chunk);
    }
    /** Resident GPU identity remains authoritative outside today's draw radius: the camera can re-enter next frame. */
    static boolean allowsFine(long chunk, DhGroundObjectProof candidate) {
        long key = page(DhGroundObjectChunk.x(chunk), DhGroundObjectChunk.z(chunk));
        DhGroundObjectLive live = LIVE.get(key);
        if (live != null)
            for (long member : live.chunks) if (member == chunk) return candidate.replaces(live.proof, chunk);
        return true;
    }
    static int protectedMask(long group) {
        int x = DhGroundObjectChunk.x(group), z = DhGroundObjectChunk.z(group);
        var live = LIVE.get(page(x * 4, z * 4));
        return live == null ? 0 : live.proof.protectedMask(x, z);
    }
    static boolean contains(int x, int z) { return CACHE.containsKey(DhGroundObjectChunk.key(x, z)); }
    static boolean hasData() { return !CACHE.isEmpty() || !VERSIONS.isEmpty() || !CLOSING.isEmpty() || busy || ready != null || staging != null; }
    static boolean stale(DhGroundObjectChunk chunk, boolean authoritative) {
        DhGroundObjectCoarseChunk old = CACHE.get(chunk.key());
        return old != null && ((old.authoritative && !authoritative)
                || (old.authoritative == authoritative && chunk.revision < old.revision));
    }
    static boolean authoritative(int x, int z) {
        DhGroundObjectCoarseChunk c = CACHE.get(DhGroundObjectChunk.key(x, z)); return c != null && c.authoritative;
    }
    static boolean needsDetail(int cx, int cz, Vec3 at) {
        DhGroundObjectCoarseChunk c = CACHE.get(DhGroundObjectChunk.key(cx, cz));
        return c != null && c.compact && detailed(cx, cz, at, false);
    }
    private static boolean detailed(int cx, int cz, Vec3 at, boolean retaining) {
        // Do not ask for larger working sets when the existing memory guard is stressed.
        if (DhGroundConfig.meshVisualUpgrade() && DhGroundMemoryGuard.pressure() == 0) {
            if (!retaining && cpuBytes >= MAX_CPU_BYTES * 7 / 8 && chunkDistance(cx, cz, at) > 896.0 * 896.0)
                return false;
            return DhGroundObjectLod.detailed(cx >> 2, cz >> 2, at.x, at.z, retaining);
        }
        double d = chunkDistance(cx, cz, at);
        return retaining ? d <= 1024.0 * 1024.0 : d < 896.0 * 896.0;
    }
    static boolean newer(DhGroundObjectChunk chunk, boolean authoritative) {
        DhGroundObjectCoarseChunk old = CACHE.get(chunk.key());
        return old == null || (authoritative && !old.authoritative)
                || (authoritative == old.authoritative && chunk.revision > old.revision);
    }
    static boolean accept(DhGroundObjectChunk chunk, boolean authoritative, Vec3 at) {
        return accept(chunk, authoritative, at, null);
    }
    static boolean accept(DhGroundObjectChunk chunk, boolean authoritative, Vec3 at, DhGroundObjectCoarseChunk prepared) {
        DhGroundObjectCoarseChunk previous = CACHE.get(chunk.key());
        boolean compact = !detailed(chunk.chunkX, chunk.chunkZ, at, true);
        boolean refine = previous != null && previous.compact && !compact && previous.authoritative == authoritative && chunk.revision == previous.revision;
        if (!newer(chunk, authoritative) && !refine) return false;
        // A DH worker may provide the four detached samples. Residency, material
        // preparation and publication still belong to this thread and the live camera.
        DhGroundObjectCoarseChunk candidate = prepared == null
                ? new DhGroundObjectCoarseChunk(chunk, authoritative, compact)
                : compact ? prepared.compacted() : prepared;
        DhGroundObjectCoarseChunk old = CACHE.get(chunk.key());
        long replaced = old == null ? 0 : old.bytes;
        int attempts = 0;
        while ((old == null && CACHE.size() >= MAX_CHUNKS) || cpuBytes - replaced + candidate.bytes > MAX_CPU_BYTES) {
            if (++attempts > 8) { rejected++; return false; }
            // Reclaim spatial detail before losing an already known world column. Each compact record still preserves
            // one complete real vertical column, all its air gaps, source identity and exact per-chunk ownership.
            DhGroundObjectCoarseChunk compress = null; double compressionDistance = -1;
            int scanned = 0;
            for (long key : EXPANDED) {
                if (++scanned > 128) break;
                DhGroundObjectCoarseChunk cached = CACHE.get(key);
                if (cached == old || cached == null || cached.compact) continue;
                double distance = chunkDistance(cached.chunkX, cached.chunkZ, at);
                if (distance > compressionDistance) { compressionDistance = distance; compress = cached; }
            }
            if (!candidate.compact && chunkDistance(candidate.chunkX, candidate.chunkZ, at) >= compressionDistance) {
                candidate = candidate.compacted(); continue;
            }
            if (compress != null) {
                DhGroundObjectCoarseChunk smaller = compress.compacted(); CACHE.put(smaller.key(), smaller); EXPANDED.remove(smaller.key());
                cpuBytes += smaller.bytes - compress.bytes; changed(page(smaller.chunkX, smaller.chunkZ)); continue;
            }
            DhGroundObjectCoarseChunk victim = null; double worst = chunkDistance(chunk.chunkX, chunk.chunkZ, at);
            scanned = 0;
            for (DhGroundObjectCoarseChunk cached : CACHE.values()) {
                if (++scanned > 128) break;
                if (cached == old) continue;
                double distance = chunkDistance(cached.chunkX, cached.chunkZ, at);
                if (distance >= worst) { worst = distance; victim = cached; }
            }
            if (victim == null) { rejected++; return false; }
            evict(victim);
        }
        CACHE.put(chunk.key(), candidate); cpuBytes += candidate.bytes - replaced;
        if (candidate.compact) EXPANDED.remove(chunk.key()); else EXPANDED.add(chunk.key());
        long key = page(chunk.chunkX, chunk.chunkZ);
        if (old == null) dirty(key); else changed(key);
        DhGroundObjectShadows.accept(chunk, candidate, at);
        return true;
    }
    static void tick(Vec3 at) {
        camera = at;
        prune();
        boolean upgrade = DhGroundConfig.meshVisualUpgrade();
        if (upgraded != upgrade) {
            upgraded = upgrade;
            // Keep LIVE and its ownership until each replacement commits. Rebuild through
            // the same single worker and upload pacer, including any staged old-mode pages.
            MINIMUM_STEP.clear();
            for (long key : VERSIONS.keySet()) changed(key);
            cameraPage = Long.MIN_VALUE;
        }
        int spacing = upgraded ? 64 : 256;
        long page = DhGroundObjectChunk.key((int) Math.floor(at.x / spacing), (int) Math.floor(at.z / spacing));
        if (page != cameraPage) {
            cameraPage = page;
            DIRTY.addAll(WAITING); WAITING.clear();
            for (long key : LIVE.keySet()) {
                if (DIRTY.contains(key)) continue; // start() samples the latest camera
                int old = STEPS.getOrDefault(key, 8), mask = mask(key, old), next = stepForMask(key, mask);
                if (old != next || (upgraded && next == 8 && mask != MASKS.getOrDefault(key, 0))) changed(key);
            }
        }
        DhGroundObjectCoarseJob job;
        synchronized (GATE) { job = completed; completed = null; }
        if (job != null) {
            if (!current(job.generation, job.group, job.version)
                    || (job.failure != null && !java.util.Objects.equals(VERSIONS.get(job.group), job.version))) { if (job.built != null) job.built.release(); }
            else if (job.failure != null) {
                if (!degrade(job.group, job.step)) {
                    DIRTY.remove(job.group); WAITING.add(job.group);
                    if (++rejected == 1) RadarAddonMod.LOGGER.warn("[DhGround] Coarse object page failed; keeping complete previous page", job.failure);
                }
            } else if (job.built.bytes > pageQuota() && !FINE_PARENTS.contains(job.group) && degrade(job.group, job.step)) {
                job.built.release();
            } else { ready = job.built; readyStep = job.step; readyMask = job.detailMask; }
        }
        if (!DhGroundMemoryGuard.critical() && !blocked && !busy && completed == null && ready == null && staging == null) start();
    }
    static void coverageChanged() { DIRTY.addAll(WAITING); WAITING.clear(); }
    private static long pageQuota() {
        double radius = DhGroundConfig.meshObjectsRadius() + 362.0;
        long pages = Math.max(1, (long) Math.ceil(Math.PI * radius * radius / (256.0 * 256.0)));
        return Math.max(16384, MAX_GPU_BYTES * 3 / 4 / pages);
    }
    private static boolean degrade(long key, int previous) {
        int maximum = FINE_PARENTS.contains(key) ? 16 : 256;
        if (previous >= maximum) return false;
        MINIMUM_STEP.put(key, Math.min(maximum, previous * 2)); changed(key); downgrades++; return true;
    }
    /** Fine masks may only cut through a page with per-chunk seam skirts. Keep an existing wide parent until it is ready. */
    static boolean prepareFine(long[] chunks) {
        boolean ready = true;
        for (long chunk : chunks) {
            long key = page(DhGroundObjectChunk.x(chunk), DhGroundObjectChunk.z(chunk));
            if (FINE_PARENTS.add(key) && MINIMUM_STEP.getOrDefault(key, 8) > 16) { MINIMUM_STEP.put(key, 16); changed(key); }
            DhGroundObjectLive live = LIVE.get(key);
            if (live != null && STEPS.getOrDefault(key, 8) > 16) {
                if (!DIRTY.contains(key) && !WAITING.contains(key)) changed(key);
                ready = false;
            }
        }
        return ready;
    }
    static void releaseFine(long[] chunks) {
        for (long chunk : chunks) {
            long key = page(DhGroundObjectChunk.x(chunk), DhGroundObjectChunk.z(chunk));
            if (!DhGroundObjectClient.hasFineInPage(key)) FINE_PARENTS.remove(key);
        }
    }
    private static long page(int cx, int cz) { return DhGroundObjectChunk.key(Math.floorDiv(cx, 16), Math.floorDiv(cz, 16)); }
    private static double distance(long page, Vec3 at) {
        double x = DhGroundObjectChunk.x(page) * 256.0 + 128 - at.x, z = DhGroundObjectChunk.z(page) * 256.0 + 128 - at.z;
        return x * x + z * z;
    }
    private static double chunkDistance(int x, int z, Vec3 at) { double dx = x * 16.0 + 8 - at.x, dz = z * 16.0 + 8 - at.z; return dx * dx + dz * dz; }
    private static boolean near(long key, Vec3 at, int radius) {
        double x = Math.max(0, Math.abs(DhGroundObjectChunk.x(key) * 256.0 + 128 - at.x) - 128);
        double z = Math.max(0, Math.abs(DhGroundObjectChunk.z(key) * 256.0 + 128 - at.z) - 128);
        return x * x + z * z <= (double) radius * radius;
    }
    private static int mask(long key, int previous) {
        if (upgraded) return DhGroundObjectLod.mask(DhGroundObjectChunk.x(key), DhGroundObjectChunk.z(key),
                camera.x, camera.z, MASKS.getOrDefault(key, DhGroundObjectLod.ALL));
        double split = previous >= 16 ? 896 : 1024;
        return distance(key, camera) > split * split ? 0 : DhGroundObjectLod.ALL;
    }
    private static int stepForMask(long key, int mask) {
        return Math.max(mask == 0 ? 16 : 8, MINIMUM_STEP.getOrDefault(key, 8));
    }
    private static int step(long key, int previous) {
        return stepForMask(key, mask(key, previous));
    }
    private static void changed(long key) { FIRST.invalidate(key); dirty(key); }
    private static void dirty(long key) { VERSIONS.put(key, Long.valueOf(++serial)); DIRTY.add(key); WAITING.remove(key); }
    private static DhGroundObjectCoarseChunk[] members(long key) {
        DhGroundObjectCoarseChunk[] chunks = new DhGroundObjectCoarseChunk[256];
        int x = DhGroundObjectChunk.x(key) * 16, z = DhGroundObjectChunk.z(key) * 16;
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) chunks[dx * 16 + dz] = CACHE.get(DhGroundObjectChunk.key(x + dx, z + dz));
        return chunks;
    }
    private static boolean externallyCovered(long key) {
        return externallyCovered(key, null);
    }
    private static boolean externallyCovered(long key, long[] liveMembers) {
        if (!DhGroundObjectClient.hasPriorityCoverage()) return false;
        if (liveMembers != null) {
            for (long member : liveMembers) if (!DhGroundObjectClient.ownsColumn(DhGroundObjectChunk.x(member), DhGroundObjectChunk.z(member))) return false;
            return liveMembers.length > 0;
        }
        int x = DhGroundObjectChunk.x(key) * 16, z = DhGroundObjectChunk.z(key) * 16; boolean any = false;
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
            if (!CACHE.containsKey(DhGroundObjectChunk.key(x + dx, z + dz))) continue;
            any = true; if (!DhGroundObjectClient.ownsColumn(x + dx, z + dz)) return false;
        }
        return any;
    }
    private static void start() {
        long nearest = 0; double best = Double.POSITIVE_INFINITY;
        int reach = DhGroundConfig.meshObjectsRadius() + 256;
        Iterator<Long> it = DIRTY.iterator();
        while (it.hasNext()) {
            long key = it.next();
            if (!near(key, camera, reach)) continue; // cleanup of a distant page can span several ticks
            // Skip up to 256 member lookups for pages that cannot beat this candidate.
            double score = DhGroundObjectClient.FLIGHT.priority(DhGroundObjectChunk.x(key) * 256.0 + 128 - camera.x,
                    DhGroundObjectChunk.z(key) * 256.0 + 128 - camera.z);
            if (score >= best) continue;
            if (LIVE.containsKey(key)) score += 1e12;
            if (score >= best) continue;
            if (externallyCovered(key)) { it.remove(); WAITING.add(key); continue; }
            best = score; nearest = key;
        }
        if (!Double.isFinite(best)) return;
        DhGroundObjectCoarseChunk[] chunks = members(nearest);
        if (!DhGroundObjectMaterials.prepare(chunks)) return;
        int oldStep = STEPS.getOrDefault(nearest, 8);
        int mask = mask(nearest, oldStep);
        int detail = stepForMask(nearest, mask);
        // A single compact record no longer demotes all 255 neighbours. Its four
        // slots already alias the same observed column, even on the 8-block grid.
        if (!upgraded) for (DhGroundObjectCoarseChunk chunk : chunks)
            if (chunk != null && chunk.compact) { detail = Math.max(16, detail); break; }
        boolean packed = upgraded && DhGroundObjectQuadGpu.available();
        if (FINE_PARENTS.contains(nearest)) detail = Math.min(16, detail);
        DhGroundObjectCoarseJob job = new DhGroundObjectCoarseJob(generation, nearest, VERSIONS.get(nearest), chunks,
                DhGroundObjectMaterials.snapshot(), detail, mask);
        if (worker == null) worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1), task -> {
            Thread thread = new Thread(task, "radaraddon-far-object-lod"); thread.setDaemon(true); thread.setPriority(Thread.NORM_PRIORITY - 1); return thread;
        });
        FIRST.begin(nearest, job.version, !LIVE.containsKey(nearest));
        busy = true;
        try {
            worker.execute(() -> {
                try { job.built = DhGroundObjectMeshBuild.coarse(job.generation, job.group, job.version, job.chunks, () -> generation != job.generation, job.materials, job.step, job.detailMask, packed); }
                catch (RuntimeException failure) { job.failure = failure; }
                synchronized (GATE) {
                    if (generation == job.generation) { completed = job; busy = false; }
                    else if (job.built != null) job.built.release();
                }
            });
        } catch (RuntimeException failure) {
            busy = false;
            if (++rejected == 1) RadarAddonMod.LOGGER.warn("[DhGround] Coarse worker submission failed; keeping complete previous page", failure);
        }
    }
    private static boolean current(long gen, long key, long version) { return gen == generation && FIRST.current(key, version, VERSIONS.get(key)); }
    static boolean uploadStep() {
        if (blocked) return false;
        if (staging == null) {
            if (ready == null) return false;
            DhGroundObjectBuilt candidate = ready; ready = null;
            if (!current(candidate.generation, candidate.group, candidate.version)) { candidate.release(); return true; }
            if (!makeRoom(candidate)) {
                candidate.release();
                if (java.util.Objects.equals(VERSIONS.get(candidate.group), candidate.version)) { DIRTY.remove(candidate.group); WAITING.add(candidate.group); }
                return true;
            }
            staging = new DhGroundObjectUpload(candidate); stagingStep = readyStep; stagingMask = readyMask;
        }
        DhGroundObjectUpload upload = staging;
        if (!current(upload.built.generation, upload.built.group, upload.built.version)) { abort(); return true; }
        if (upload.next < upload.built.parts.size()) {
            DhGroundObjectBufferPart part = upload.built.parts.get(upload.next);
            if (part.packed != null) {
                try {
                    FarObjectUploadErrors.before("coarse quads");
                    var packed = DhGroundObjectQuadGpu.upload(part.packed);
                    upload.parts.add(new DhGroundObjectGpuPart(null, part.bounds, part.water, part.bytes, packed));
                    upload.uploadedBytes += part.bytes; upload.next++; DhGroundFrameClock.uploaded(part.bytes);
                } catch (RuntimeException failure) {
                    DhGroundObjectQuadGpu.disable(failure);
                    abort(); rejected++; // Rebuild the still-dirty page as a regular VBO.
                    return true;
                }
            } else {
                VertexBuffer buffer = null; boolean entered = false, success = false;
                try {
                    FarObjectUploadErrors.before("coarse");
                    buffer = new VertexBuffer(VertexBuffer.Usage.STATIC); buffer.bind(); entered = true;
                    buffer.upload(part.rendered); success = true; part.rendered = null; DhGroundObjectMeshBuild.recycle(part.builder);
                    int error = org.lwjgl.opengl.GL11.glGetError();
                    if (error != org.lwjgl.opengl.GL11.GL_NO_ERROR) throw new IllegalStateException("Coarse object upload GL error " + error);
                    upload.parts.add(new DhGroundObjectGpuPart(buffer, part.bounds, part.water, part.bytes));
                    upload.uploadedBytes += part.bytes; upload.next++; DhGroundFrameClock.uploaded(part.bytes);
                } catch (RuntimeException failure) {
                    if (buffer != null) buffer.close();
                    if (entered && !success) part.rendered = null;
                    blocked = true; abort(); rejected++;
                    RadarAddonMod.LOGGER.warn("[DhGround] Coarse upload failed; old page retained until resource reset", failure);
                    return true;
                } finally { VertexBuffer.unbind(); }
            }
        }
        if (upload.next == upload.built.parts.size()) {
            DhGroundObjectLive replacement = new DhGroundObjectLive(upload.built.group, upload.built.chunks, upload.parts, upload.uploadedBytes, upload.built.surfaceChunks, upload.built.proof);
            DhGroundObjectLive old = LIVE.put(replacement.group, replacement); gpuBytes += replacement.bytes;
            if (old != null) retire(old);
            if (old != null && replacement.bytes < old.bytes) { DIRTY.addAll(WAITING); WAITING.clear(); }
            STEPS.put(replacement.group, stagingStep);
            MASKS.put(replacement.group, stagingMask);
            boolean latest = FIRST.complete(replacement.group, upload.built.version, VERSIONS.get(replacement.group));
            if (latest) DIRTY.remove(replacement.group);
            staging = null; committed++;
            DhGroundObjectClient.parentCommitted();
            if (replacement.chunks.length == 0) {
                // An empty first build may finish after new neighbours arrived. Keep their version and DIRTY together.
                if (latest) VERSIONS.remove(replacement.group);
                LIVE.remove(replacement.group); STEPS.remove(replacement.group); MASKS.remove(replacement.group);
                MINIMUM_STEP.remove(replacement.group); FINE_PARENTS.remove(replacement.group);
            }
        }
        return true;
    }
    private static boolean makeRoom(DhGroundObjectBuilt candidate) {
        DhGroundObjectLive previous = LIVE.get(candidate.group);
        if (previous != null) {
            java.util.BitSet included = new java.util.BitSet(256);
            for (long key : candidate.chunks) included.set(Math.floorMod(DhGroundObjectChunk.x(key), 16) * 16 + Math.floorMod(DhGroundObjectChunk.z(key), 16));
            for (long key : previous.chunks) if (!included.get(Math.floorMod(DhGroundObjectChunk.x(key), 16) * 16 + Math.floorMod(DhGroundObjectChunk.z(key), 16))
                    || !candidate.proof.replaces(previous.proof, key)) {
                // CPU pressure can retire samples without retiring their already published truth. Wait for complete
                // source replay instead of replacing the page with holes that would expose the old predicted hills.
                return false;
            }
        }
        if (gpuBytes + candidate.bytes <= MAX_GPU_BYTES && (LIVE.containsKey(candidate.group) || LIVE.size() < MAX_GROUPS)) return true;
        // First simplify this candidate. Then simplify an existing farther parent atomically; never punch a known hole.
        if (degrade(candidate.group, readyStep)) return false;
        DhGroundObjectLive victim = null; double farthest = -1;
        for (DhGroundObjectLive live : LIVE.values()) {
            int maximum = FINE_PARENTS.contains(live.group) ? 16 : 256;
            if (live.group == candidate.group || STEPS.getOrDefault(live.group, 8) >= maximum) continue;
            double d = distance(live.group, camera);
            if (d > farthest) { victim = live; farthest = d; }
        }
        if (victim != null) degrade(victim.group, STEPS.getOrDefault(victim.group, 8));
        return false;
    }
    private static void retire(DhGroundObjectLive live) { gpuBytes -= live.bytes; for (DhGroundObjectGpuPart part : live.parts) DhGroundObjectClient.close(part); }
    private static void abort() {
        DhGroundObjectUpload upload = staging; staging = null; if (upload == null) return;
        for (DhGroundObjectGpuPart part : upload.parts) DhGroundObjectClient.close(part); upload.built.release();
    }
    private static void evict(DhGroundObjectCoarseChunk victim) {
        pruneDelay = 0;
        long key = victim.key();
        if (key == pruneAfter) {
            var keys = CACHE.keySet().iterator(key);
            keys.previousLong();
            pruneAfter = keys.hasPrevious() ? keys.previousLong() : Long.MIN_VALUE;
        }
        CACHE.remove(key); EXPANDED.remove(key); cpuBytes -= victim.bytes; changed(page(victim.chunkX, victim.chunkZ));
    }
    private static void prune() {
        int radius = DhGroundConfig.meshObjectsRadius();
        // At rest retain the old 20-tick cadence. Never pause an unfinished sweep or restart its cursor on motion.
        if (pruneDelay > 0) pruneDelay--;
        boolean stationary = pruneAt != null && radius == pruneRadius && pruneAt.x == camera.x && pruneAt.z == camera.z;
        if (!sweeping) {
            if (pruneDelay > 0 && stationary) return;
            pruneAt = camera; pruneRadius = radius; pruneDelay = 20; pagesLeft = VERSIONS.size();
        }
        long start = System.nanoTime();
        double limit = (radius + 512.0) * (radius + 512.0);
        // Resume after the last retained key, even across rehashes. Never keep an iterator between ticks.
        var keys = pruneAfter == Long.MIN_VALUE ? CACHE.keySet().iterator() : CACHE.keySet().iterator(pruneAfter);
        long lastGroup = Long.MIN_VALUE;
        for (int n = 0, removed = 0; n < 4096 && removed < 128 && keys.hasNext(); n++) {
            if ((n & 31) == 0 && n != 0 && System.nanoTime() - start >= 300_000L) break;
            long key = keys.nextLong();
            int x = DhGroundObjectChunk.x(key), z = DhGroundObjectChunk.z(key);
            long group = page(x, z);
            if (chunkDistance(x, z, camera) < limit) {
                pruneAfter = key;
                // A turn back can bring retained samples into range after their GPU page was retired.
                if (lastGroup != group && !VERSIONS.containsKey(group)) dirty(group);
                lastGroup = group;
                continue;
            }
            cpuBytes -= CACHE.get(key).bytes;
            keys.remove(); EXPANDED.remove(key); removed++;
            if (VERSIONS.containsKey(group)) changed(group);
        }
        sweeping = keys.hasNext();
        if (!sweeping) pruneAfter = Long.MIN_VALUE;

        // Always advance the independent page sweep, even if all of the CPU slice was needed.
        int visits = Math.min(128, VERSIONS.size());
        pagesLeft -= visits;
        for (int n = visits; n > 0; n--) {
            long key = VERSIONS.firstLongKey();
            boolean live = LIVE.containsKey(key);
            boolean retained = near(key, camera, radius + (live ? 256 : 512));
            if (retained || (live && CLOSING.size() >= 2)) {
                if (!retained) pagesLeft = VERSIONS.size(); // revisit the deferred retirements
                VERSIONS.getAndMoveToLast(key);
                continue;
            }
            if (live) CLOSING.addLast(LIVE.remove(key));
            FIRST.invalidate(key); VERSIONS.removeFirst(); DIRTY.remove(key); WAITING.remove(key);
            STEPS.remove(key); MASKS.remove(key); MINIMUM_STEP.remove(key); FINE_PARENTS.remove(key);
        }
        closeRetired(4);
        sweeping |= pagesLeft > 0 || !CLOSING.isEmpty();
    }
    // A single page can contain many VBOs. Keep it charged against the GPU cap until its final close.
    private static void closeRetired(int allowance) {
        while (!CLOSING.isEmpty()) {
            DhGroundObjectLive page = CLOSING.peekFirst();
            while (closingPart < page.parts.size()) {
                if (allowance-- == 0) return;
                DhGroundObjectClient.close(page.parts.get(closingPart++));
            }
            gpuBytes -= page.bytes;
            CLOSING.removeFirst(); closingPart = 0;
        }
    }
    static void clearPrepared() { DRAW.clear(); surfaceCoverage = 0; }
    static int surfaceCoverage() { return surfaceCoverage; }
    static int prepareCoverage(Vec3 at) {
        DRAW.clear(); int count = 0; surfaceCoverage = 0;
        for (DhGroundObjectLive live : LIVE.values()) if (near(live.group, at, DhGroundConfig.meshObjectsRadius())) {
            DRAW.add(live); count += live.chunks.length; surfaceCoverage += live.surfaceChunks;
        }
        return count;
    }
    static void copyCoverage(int[] target, int offset) {
        for (int empty = 0; empty < 2; empty++) for (DhGroundObjectLive live : DRAW) {
            int begin = empty == 0 ? 0 : live.surfaceChunks, end = empty == 0 ? live.surfaceChunks : live.chunks.length;
            for (int i = begin; i < end; i++) {
                long key = live.chunks[i];
                target[offset++] = DhGroundObjectChunk.x(key) * 16; target[offset++] = DhGroundObjectChunk.z(key) * 16; target[offset++] = 16;
            }
        }
    }
    static int draw(ShaderInstance shader, Matrix4f view, Matrix4f projection, Vec3 camera,
            boolean afterPack, boolean waterPass, boolean compositePass, float curve, float curveFrom) {
        shader.safeGetUniform("FarObjectLod").set(1f); int calls = 0;
        for (int groupIndex = 0; groupIndex < DRAW.size(); groupIndex++) {
            DhGroundObjectLive live = DRAW.get(groupIndex);
            if (externallyCovered(live.group, live.chunks)) continue;
            float x = (float) (DhGroundObjectChunk.x(live.group) * 256.0 - camera.x), z = (float) (DhGroundObjectChunk.z(live.group) * 256.0 - camera.z);
            Matrix4f mv = MV.set(view).translate(x, (float) -camera.y, z); FRUSTUM.set(CLIP.set(projection).mul(mv), false);
            shader.safeGetUniform("FarOrigin").set(x, (float) -camera.y, z);
            for (int i = 0; i < live.parts.size(); i++) {
                DhGroundObjectGpuPart part = live.parts.get(i);
                if (compositePass && (part.packed() != null
                        ? !(waterPass ? part.packed().water : part.packed().solid) : part.water() != waterPass)) continue;
                if (!afterPack && part.bounds() != null && !part.bounds().visible(FRUSTUM, x, z, curve, curveFrom)) continue;
                if (part.packed() != null) DhGroundObjectBatch.draw(part.packed(), mv, projection, shader, afterPack, false);
                else {
                    DhGroundObjectBatch.flush();
                    part.buffer().bind();
                    if (afterPack) DhGroundMeshAfterPack.draw(part.buffer(), mv, projection, shader); else part.buffer().drawWithShader(mv, projection, shader);
                }
                calls++;
            }
        }
        shader.safeGetUniform("FarObjectLod").set(0f); return calls;
    }
    static void clear() {
        synchronized (GATE) {
            generation++; if (completed != null && completed.built != null) completed.built.release(); completed = null; busy = false;
            if (worker != null) worker.getQueue().clear();
        }
        if (ready != null) { ready.release(); ready = null; } abort();
        closeRetired(Integer.MAX_VALUE);
        pruneAfter = Long.MIN_VALUE;
        pruneAt = null; pruneDelay = pagesLeft = 0; sweeping = false;
        for (DhGroundObjectLive live : LIVE.values()) retire(live);
        FIRST.clear();
        CACHE.clear(); EXPANDED.clear(); LIVE.clear(); DIRTY.clear(); WAITING.clear(); VERSIONS.clear(); STEPS.clear(); MASKS.clear(); MINIMUM_STEP.clear(); FINE_PARENTS.clear(); DRAW.clear();
        cpuBytes = gpuBytes = 0; blocked = false; cameraPage = Long.MIN_VALUE;
    }
    static long earlyCommits() { return FIRST.partial(); }
    static String status() { return "LOD8..256 chunks " + CACHE.size() + " pages " + LIVE.size() + " CPU/GPU MiB " + cpuBytes / 1048576.0 + "/" + gpuBytes / 1048576.0 + " commits " + committed + " reductions " + downgrades + " rejects " + rejected; }
}
