package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectDemandPacket;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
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
    static final long MAX_CPU_BYTES = 64L << 20, MAX_GPU_BYTES = 32L << 20;
    private static DhGroundObjectPageCache baked = new DhGroundObjectPageCache();
    private static final Object GATE = new Object();
    // Mix both halves of packed X/Z keys, retaining insertion order for deterministic eviction.
    private static final Long2ObjectLinkedOpenHashMap<DhGroundObjectChunk> CACHE = new Long2ObjectLinkedOpenHashMap<>();
    // Detached network snapshots only. Match the server watch's count and byte limits.
    private static final int MAX_INCOMING = 128;
    private static final long MAX_INCOMING_BYTES = 4L << 20;
    private static final Long2ObjectLinkedOpenHashMap<DhGroundObjectChunk> INCOMING = new Long2ObjectLinkedOpenHashMap<>(MAX_INCOMING);
    private static long incomingBytes;
    private static boolean replayDropped;
    private static final Set<Long> AUTHORITATIVE = new HashSet<>(), FINE_REJECTED = new HashSet<>();
    private static final DhGroundObjectFirstPage FIRST = new DhGroundObjectFirstPage();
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
    static final DhGroundObjectFlightScan FLIGHT = new DhGroundObjectFlightScan();
    private static boolean tracking, memoryHeld;
    private static final DhGroundObjectVictims VICTIMS = new DhGroundObjectVictims();
    private static long previousFrame, previousWork, heldTicks;
    private static Vec3 camera = Vec3.ZERO;
    private static Vec3 subscriptionAnchor = Vec3.ZERO;
    private static long sessionEpoch = -1, subscription = 1, serial, cpuBytes, gpuBytes;
    private static long cameraGroup = Long.MIN_VALUE;
    private static volatile long generation;
    private static ThreadPoolExecutor worker;
    private static int invalidUploads;
    private static boolean busy, uploadBlocked, demandEnabled, advertisedEnabled;
    private static int heartbeat, coverageCount, lastDraws, subscriptionRadius, demandSpacing = 10;
    private static int missingScanLeft, uploadLane;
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
        enqueue(chunk);
    }

    private static void enqueue(DhGroundObjectChunk chunk) {
        long key = chunk.key();
        DhGroundObjectChunk previous = INCOMING.get(key);
        // A transient revision-zero preview must never displace a full snapshot. A busy key keeps its FIFO slot.
        if (previous != null && previous.revision >= chunk.revision) { stale++; return; }
        INCOMING.put(key, chunk);
        incomingBytes += bytes(chunk) - (previous == null ? 0 : bytes(previous));
        while (INCOMING.size() > MAX_INCOMING || incomingBytes > MAX_INCOMING_BYTES) {
            incomingBytes -= bytes(INCOMING.removeFirst());
            replayDropped = true;
        }
    }

    private static void drainIncoming() {
        long start = System.nanoTime();
        for (int n = 0; n < 8 && !INCOMING.isEmpty(); n++) {
            if (n != 0 && System.nanoTime() - start >= 500_000L) break;
            DhGroundObjectChunk chunk = INCOMING.removeFirst();
            incomingBytes -= bytes(chunk);
            // Recheck the current camera, source authority and both cache revisions at consumption.
            if (store(chunk, chunk.revision != 0, null) && chunk.revision == 0) previews++;
        }
        // The server remembers delivered revisions. Request one normal replay after a burst has drained.
        if (replayDropped && INCOMING.isEmpty()) { coverageReplay = true; replayDropped = false; }
    }

    private static void clearIncoming() {
        INCOMING.clear(); incomingBytes = 0; replayDropped = false;
    }

    /** Main-thread handoff from a read-only DH worker. Independent source revisions never supersede server truth. */
    public static boolean acceptImported(ClientLevel expectedWorld, Object expectedConnection, DhGroundObjectChunk chunk) {
        return acceptImported(expectedWorld, expectedConnection, chunk, null);
    }
    static boolean acceptImported(ClientLevel expectedWorld, Object expectedConnection, DhGroundObjectChunk chunk,
            DhGroundObjectCoarseChunk prepared) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || !enabled(mc) || expectedWorld != world || mc.level != world
                || expectedConnection != connection || currentConnection(mc) != connection) { stale++; return false; }
        return store(chunk, false, prepared);
    }

    /** Observed retained data or actual external draw proof; this never treats a DH repository hit as drawn geometry. */
    public static boolean hasObserved(int chunkX, int chunkZ) {
        long key = DhGroundObjectChunk.key(chunkX, chunkZ);
        if (externallyOwned(chunkX, chunkZ) || FINE_REJECTED.contains(key)) return true;
        DhGroundObjectChunk local = CACHE.get(key);
        if (local != null) return local.revision > 0;
        if (!DhGroundObjectCoarse.contains(chunkX, chunkZ)) return false;
        if (DhGroundObjectCoarse.authoritative(chunkX, chunkZ)) return true; // the authoritative replay owns refinement
        // A DH-only session must import full detail again when a formerly distant retained LOD approaches the camera.
        return chunkDistance(chunkX, chunkZ, camera) > 512.0 * 512.0 && !DhGroundObjectCoarse.needsDetail(chunkX, chunkZ, camera);
    }

    private static final Long2ObjectLinkedOpenHashMap<DhGroundObjectChunk> AIR = new Long2ObjectLinkedOpenHashMap<>();
    private static boolean airActive, airReady;
    private static long previews;
    static String flightStatus() {
        return "surfaces=" + previews + " queue=" + AIR.size() + " " + DhGroundObjectDhSource.status()
                + DhGroundObjectAirBridge.status() + " heldTicks=" + heldTicks
                + " early=" + FIRST.partial() + "/" + DhGroundObjectCoarse.earlyCommits() + aheadCoverage();
    }

    private static int sampleTick, aheadSamples, worstMissing, worstCached, worstTotal;

    /** Short gaps between log frames matter too. Use the last published atlas;
     * distinguish absent data from cached columns still awaiting a GPU owner. */
    private static String aheadCoverage() {
        String now = sampleAhead(true);
        String interval = aheadSamples == 0 ? "" : " probes=" + aheadSamples + " worstMissing=" + worstMissing
                + "/" + worstTotal + " cachedAtWorst=" + worstCached;
        aheadSamples = worstMissing = worstCached = worstTotal = 0;
        return now + interval;
    }

    private static String sampleAhead(boolean report) {
        if (!FLIGHT.moving() || !hasPriorityCoverage()) return " ahead=off";
        int detail = 0, coarse = 0, total = 0, cached = 0, roofs = 0;
        for (int ahead = 128; ahead <= Math.min(1024, DhGroundConfig.meshObjectsRadius()); ahead += 64) {
            for (int side = -64; side <= 64; side += 64) {
                long key = FLIGHT.sampleChunk(ahead, side);
                int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
                int owner = priorityAtlas.owners(cx, cz);
                if ((owner & 4) != 0 || ownsColumn(cx, cz)) {
                    detail++;
                    if (report && (owner & 4) != 0 && !ownsColumn(cx, cz) && DhGroundObjectRoofs.shown(cx, cz)) roofs++;
                }
                else if ((owner & 8) != 0) coarse++;
                else if (CACHE.containsKey(key) || DhGroundObjectCoarse.contains(cx, cz)) cached++;
                total++;
            }
        }
        int missing = total - detail - coarse;
        if (aheadSamples++ == 0 || missing > worstMissing) {
            worstMissing = missing; worstCached = cached; worstTotal = total;
        }
        if (!report) return "";
        return " ahead=" + detail + "+" + coarse + "/" + total + " aheadRoof=" + roofs;
    }

    private static void airTick(boolean on, Vec3 position) {
        boolean limited = DhGroundUploadPacer.limitedDh(DhGroundFrameClock.lastWhole(), DhGroundFrameClock.wholeMedian());
        airReady = DhGroundObjectAirBridge.tick(world, world == null ? 0 : world.getMinBuildHeight(), position.x, position.z, limited, on);
        if (airActive && !on) {
            AIR.clear();
            DhGroundObjectAirBridge.clear();
        }
        airActive = on;
        if (!airReady || !on || DhGroundMemoryGuard.critical()) return;
        long until = System.nanoTime() + (limited ? 200_000L : 600_000L);
        for (int n = 0; n < (limited ? 1 : 4) && !AIR.isEmpty() && System.nanoTime() < until; n++) {
            DhGroundObjectChunk chunk = AIR.get(AIR.firstLongKey());
            if (world != null && DhGroundObjectAirColumns.openSea(chunk,world.getSeaLevel())) {
                AIR.removeFirst();
                DhGroundObjectAirBridge.openSea(chunk.key(),chunk.revision);
                continue;
            }
            if (!DhGroundObjectMaterials.prepare(new DhGroundObjectChunk[]{chunk})) break;
            AIR.removeFirst();
            var materials = DhGroundObjectMaterials.snapshot();
            DhGroundObjectAirBridge.put(chunk.key(), new DhGroundObjectAirColumns(chunk, i -> DhGroundObjectMaterials.airColor(
                    materials, chunk.material(i), DhGroundObjectChunk.UP, chunk.color(i), chunk.tintKind(i))));
        }
    }

    private static boolean store(DhGroundObjectChunk chunk, boolean authoritative,
            DhGroundObjectCoarseChunk prepared) {
        if (Math.abs((long) chunk.chunkX) > 1875000 || Math.abs((long) chunk.chunkZ) > 1875000
                || !nearChunk(chunk.chunkX, chunk.chunkZ, camera, DhGroundConfig.meshObjectsRadius() + 128)) return false;
        if (DhGroundObjectCoarse.stale(chunk, authoritative)) { stale++; return false; }
        DhGroundObjectChunk old = CACHE.get(chunk.key());
        boolean oldAuthority = AUTHORITATIVE.contains(chunk.key());
        if (old != null && ((oldAuthority && !authoritative)
                || (oldAuthority == authoritative && old.revision >= chunk.revision))) { stale++; return false; }
        // Retain real coarse geometry BEFORE any near-detail eviction. The lower-detail ring has its own bounded memory.
        boolean coarseAccepted = DhGroundObjectCoarse.accept(chunk, authoritative, camera, prepared);
        // Only server snapshots and zero-revision previews, never our read-only DH import. Fine objects may already be hidden by DH.
        if ((authoritative || chunk.revision == 0) && airReady && chunk.minY == world.getMinBuildHeight() && chunk.maxY - chunk.minY < 4096) {
            AIR.put(chunk.key(), chunk);
            if (AIR.size() > 48) AIR.removeFirst();
        }
        if (externallyOwned(chunk.chunkX, chunk.chunkZ) && old == null) {
            rememberHidden(chunk.chunkX, chunk.chunkZ); received++; return coarseAccepted;
        }
        long bytes = bytes(chunk);
        long replacedBytes = old == null ? 0 : bytes(old);
        // Packets and imports share the same camera and atlas until the next
        // tick or visibility update. Invalidate the shortlist on replacement.
        if (old != null) VICTIMS.clear();
        while ((old == null && CACHE.size() >= MAX_CHUNKS) || cpuBytes - replacedBytes + bytes > MAX_CPU_BYTES) {
            double farthest = chunkScore(chunk.chunkX, chunk.chunkZ, camera);
            if (VICTIMS.empty()) {
                boolean covered = hasPriorityCoverage();
                for (DhGroundObjectChunk cached : CACHE.values()) {
                    if (cached == old) continue;
                    int x = cached.chunkX, z = cached.chunkZ;
                    VICTIMS.offer(cached, FLIGHT.priority(x * 16.0 + 8 - camera.x, z * 16.0 + 8 - camera.z)
                            + (covered && ownsColumn(x, z) ? 1e18 : 0));
                }
            }
            DhGroundObjectChunk victim = VICTIMS.take(farthest);
            if (victim == null) {
                if (old != null) VICTIMS.clear(); // this shortlist excluded the old snapshot
                if (coarseAccepted && old != null) {
                    // The new truth fits its parent but not this fine working set. Do not rebuild the stale fine
                    // snapshot over that parent forever; keep its LIVE VBO until committedReplacement permits retirement.
                    CACHE.remove(chunk.key()); AUTHORITATIVE.remove(chunk.key()); cpuBytes -= replacedBytes; evicted++;
                    changed(group(chunk.chunkX, chunk.chunkZ));
                }
                rememberHidden(chunk.chunkX, chunk.chunkZ);
                if (FINE_REJECTED.size() < MAX_CHUNKS) FINE_REJECTED.add(chunk.key());
                return coarseAccepted;
            }
            CACHE.remove(victim.key()); AUTHORITATIVE.remove(victim.key()); cpuBytes -= bytes(victim); evicted++;
            rememberHidden(victim.chunkX, victim.chunkZ);
            changed(group(victim.chunkX, victim.chunkZ));
        }
        if (old != null) { CACHE.remove(chunk.key()); cpuBytes -= replacedBytes; }
        CACHE.put(chunk.key(), chunk);
        if (!VICTIMS.empty())
            VICTIMS.admitted(chunk, chunkScore(chunk.chunkX, chunk.chunkZ, camera));
        if (authoritative) AUTHORITATIVE.add(chunk.key()); else AUTHORITATIVE.remove(chunk.key());
        HIDDEN_MISSING.remove(chunk.key()); FINE_REJECTED.remove(chunk.key());
        cpuBytes += bytes;
        long key = group(chunk.chunkX, chunk.chunkZ);
        if (old == null) dirty(key); else changed(key);
        received++; return true;
    }

    // One visual budget per drawn frame. With no AFTER_SKY event, make progress
    // at least once per 100 ms instead of wedging a shader pack or a loading screen.
    static boolean advanceFrame(long frame, long now) {
        if (frame != 0 && previousFrame == frame && now - previousWork < 100_000_000L) {
            heldTicks++;
            return false;
        }
        previousFrame = frame;
        previousWork = now;
        return true;
    }

    /** Client tick, also called while disabled so a lease is explicitly retired once. */
    static void tick(Minecraft mc, Vec3 position) {
        Object nowConnection = currentConnection(mc);
        if (RELOAD_PENDING.getAndSet(false) || world != mc.level || connection != nowConnection) {
            forget();
            world = mc.level;
            connection = nowConnection;
        }
        VICTIMS.clear();
        camera = position;
        if (nowConnection != lastDemandConnection) demandSpacing = 10;
        else if (demandSpacing < 10) demandSpacing++;
        boolean on = enabled(mc);
        boolean advance = on && advanceFrame(DhGroundFrameClock.frameStamp(), System.nanoTime());
        if (advance || !on) airTick(on, position);
        if (advance) scanHiddenMissing();
        if (on && demandEnabled && heartbeat > 0) heartbeat--;
        int requestedRadius = DhGroundConfig.meshObjectsRadius();
        double sx = position.x - subscriptionAnchor.x, sz = position.z - subscriptionAnchor.z;
        boolean refresh = on && demandEnabled && demandSpacing >= 10
                && (coverageReplay || sx * sx + sz * sz >= 256.0 * 256.0 || subscriptionRadius != requestedRadius);
        if (refresh) {
            // The server restarts its nearest-first replay, including equal revisions this cache may have evicted.
            // Existing same-world CPU/GPU truth remains visible during this soft refresh.
            clearIncoming();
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
            if (!INCOMING.isEmpty() || !CACHE.isEmpty() || !LIVE.isEmpty() || DhGroundObjectDhSource.hasData() || DhGroundObjectCoarse.hasData() || ready != null || staging != null || busy) {
                clearData(); subscription++;
            }
            return;
        }
        // Subscription heartbeat, disconnection and teardown above still run every tick.
        // A running job retains its own instance. Never mutate its LRU from the client.
        if (DhGroundMemoryGuard.pressure() != 0) baked = null;
        else if (baked == null) baked = new DhGroundObjectPageCache();
        if (!advance) return;
        boolean critical = DhGroundMemoryGuard.critical();
        if (memoryHeld && !critical) {
            // Retry deferred residents once, even for a stationary camera. The DH reader
            // keeps its bounded handoff during a hold and will resume on this same tick.
            wakeWaiting();
            DhGroundObjectCoarse.coverageChanged();
        }
        memoryHeld = critical;
        FLIGHT.position(position.x, position.z, tracking);
        tracking = true;
        if (!critical) drainIncoming();
        if (++sampleTick >= 5) { sampleTick = 0; sampleAhead(false); }
        DhGroundObjectShadows.tick(position);
        DhGroundObjectDhSource.tick(world, connection, position, requestedRadius);
        DhGroundObjectCoarse.tick(position);
        prune();
        long currentGroup = group((int) Math.floor(position.x / 16), (int) Math.floor(position.z / 16));
        if (currentGroup != cameraGroup) {
            cameraGroup = currentGroup; FINE_REJECTED.clear();

            // CPU candidates and GPU-only deferred retirements both need another opportunity.
            wakeWaiting();
        }
        takeCompleted();
        if (!critical && !uploadBlocked && !busy && completed == null && ready == null && staging == null) startBuild();
    }

    private static boolean enabled(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.getConnection() != null
                && DhGroundConfig.client() && DhGroundConfig.meshObjects() && DhGroundMesh.on()
                && !mc.level.dimensionType().hasCeiling();
    }

    /** Retire the old object subscription immediately when leaving legacy mode or the connection. */
    static void stopDemand(Minecraft mc) {
        Object current = currentConnection(mc);
        if (advertisedEnabled && current != null && current == lastDemandConnection
                && mc.getConnection().getConnection().isConnected()
                && DhGroundNetwork.CHANNEL.isRemotePresent(mc.getConnection().getConnection())) {
            DhGroundNetwork.CHANNEL.sendToServer(new DhGroundObjectDemandPacket(false, DhGroundConfig.meshObjectsRadius(), subscription));
        }
        advertisedEnabled = demandEnabled = false;
        lastDemandConnection = null;
        heartbeat = 0;
        demandSpacing = 10;
    }

    private static Object currentConnection(Minecraft mc) {
        return mc.getConnection() == null ? null : mc.getConnection().getConnection();
    }

    private static long bytes(DhGroundObjectChunk chunk) { return chunk.estimatedBytes(); }
    private static long group(int cx, int cz) { return DhGroundObjectChunk.key(Math.floorDiv(cx, 4), Math.floorDiv(cz, 4)); }
    private static double distance(long group, Vec3 cam) {
        double dx = DhGroundObjectChunk.x(group) * 64.0 + 32 - cam.x;
        double dz = DhGroundObjectChunk.z(group) * 64.0 + 32 - cam.z;
        return FLIGHT.priority(dx, dz);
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
        return FLIGHT.priority(cx * 16.0 + 8 - cam.x, cz * 16.0 + 8 - cam.z)
                + (externallyOwned(cx, cz) ? 1e18 : 0);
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
    static boolean externallyOwned(int cx, int cz) {
        // A previous frame may inform residency for at most one second; it never creates or removes a draw mask.
        return hasPriorityCoverage() && ownsColumn(cx, cz);
    }
    static boolean hasPriorityCoverage() {
        return priorityAtlas != null && priorityCamera != null && System.nanoTime() - priorityAt <= 1_000_000_000L;
    }
    static boolean ownsColumn(int cx, int cz) {
        int owners = priorityAtlas.owners(cx, cz);
        if ((owners & 2) != 0) return true;
        if ((owners & 1) == 0 || priorityDhRadius <= 0) return false;
        double x = Math.max(Math.abs(cx * 16.0 - priorityCamera.x), Math.abs(cx * 16.0 + 16 - priorityCamera.x));
        double z = Math.max(Math.abs(cz * 16.0 - priorityCamera.z), Math.abs(cz * 16.0 + 16 - priorityCamera.z));
        return x * x + z * z < (double) priorityDhRadius * priorityDhRadius;
    }
    private static double groupScore(long group, Vec3 cam, long[] liveMembers) {
        if (!hasPriorityCoverage()) return distance(group, cam);
        boolean any = false, covered = true;
        if (liveMembers != null) {
            for (long member : liveMembers) {
                any = true;
                if (!ownsColumn(DhGroundObjectChunk.x(member), DhGroundObjectChunk.z(member))) { covered = false; break; }
            }
        } else {
            int x = DhGroundObjectChunk.x(group) * 4, z = DhGroundObjectChunk.z(group) * 4;
            for (int dx = 0; dx < 4 && covered; dx++) for (int dz = 0; dz < 4; dz++) {
                if (!CACHE.containsKey(DhGroundObjectChunk.key(x + dx, z + dz))) continue;
                any = true;
                if (!ownsColumn(x + dx, z + dz)) { covered = false; break; }
            }
        }
        return distance(group, cam) + (any && covered ? 1e18 : 0);
    }

    /** Actual R/G proofs, from the same successfully uploaded atlas the ensuing draw uses. No DH database queries. */
    static void priorityCoverage(DhGroundDhCoverageAtlas atlas, Vec3 at, float dhRadius, int vanillaDistance) {
        VICTIMS.clear();
        long fingerprint = atlas == null ? 0 : atlas.externalFingerprint();
        boolean changed = fingerprint != priorityFingerprint || dhRadius != priorityDhRadius;
        boolean policyShrank = atlas != null && policyVanillaDistance >= 0
                && (dhRadius < policyDhRadius || (vanillaDistance >= 0 && vanillaDistance < policyVanillaDistance));
        if (atlas != null && vanillaDistance >= 0) { policyDhRadius = dhRadius; policyVanillaDistance = vanillaDistance; }
        priorityAtlas = atlas; priorityCamera = at; priorityDhRadius = dhRadius;
        priorityFingerprint = fingerprint; priorityAt = System.nanoTime();
        if (changed) {
            DhGroundObjectCoarse.coverageChanged();
            wakeWaiting();
        }
        if (policyShrank) missingScanLeft = HIDDEN_MISSING.size();
    }
    private static boolean nearGroup(long key, Vec3 cam, int radius) {
        double dx = Math.max(0, Math.abs(DhGroundObjectChunk.x(key) * 64.0 + 32 - cam.x) - 32);
        double dz = Math.max(0, Math.abs(DhGroundObjectChunk.z(key) * 64.0 + 32 - cam.z) - 32);
        return dx * dx + dz * dz <= (double) radius * radius;
    }

    private static void changed(long group) { FIRST.invalidate(group); dirty(group); }
    private static void forgetGroup(long group) {
        FIRST.invalidate(group);
        DIRTY.remove(group);
        WAITING_ROOM.remove(group);
        VERSIONS.remove(group);
    }

    // Both distance pruning and GPU pressure can retire the last copy of a group.
    private static void afterEviction(long group) {
        if (!hasMembers(group) || !VERSIONS.containsKey(group)) {
            forgetGroup(group);
            return;
        }
        DIRTY.remove(group);
        WAITING_ROOM.add(group);
    }

    private static void dirty(long group) {
        if (!LIVE.containsKey(group) && !hasMembers(group)) {
            forgetGroup(group); return;
        }
        WAITING_ROOM.remove(group);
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

    private static Vec3 lastPrune;
    private static int pruneRadius, pruneDelay;
    private static void prune() {
        int reach = DhGroundConfig.meshObjectsRadius();
        // Keep the exact visibility checks. Eviction has a 64/128-block margin.
        if(lastPrune!=null && reach==pruneRadius && pruneDelay++<9){
            double dx=camera.x-lastPrune.x,dz=camera.z-lastPrune.z;
            if(dx*dx+dz*dz<16*16)return;
        }
        lastPrune=camera;pruneRadius=reach;pruneDelay=0;
        Iterator<DhGroundObjectChunk> cache = CACHE.values().iterator();
        while (cache.hasNext()) {
            DhGroundObjectChunk chunk = cache.next();
            if (nearChunk(chunk.chunkX, chunk.chunkZ, camera, reach + 128)) continue;
            VICTIMS.clear();
            cache.remove(); AUTHORITATIVE.remove(chunk.key()); cpuBytes -= bytes(chunk); evicted++;
            changed(group(chunk.chunkX, chunk.chunkZ));
        }
        // Closing a VBO can stall the driver. Keep deferred groups accounted in LIVE and
        // gpuBytes. prepareCoverage still excludes distant groups, makeRoom enforces the cap.
        int retired=0;
        Iterator<Map.Entry<Long, DhGroundObjectLive>> live = LIVE.entrySet().iterator();
        while (live.hasNext()) {
            DhGroundObjectLive shown = live.next().getValue();
            if (nearGroup(shown.group, camera, reach + 64)) continue;
            if(retired>=2){lastPrune=null;break;}
            live.remove(); retire(shown);retired++;
            afterEviction(shown.group);
        }
    }

    private static void startBuild() {
        long nearest = 0;
        double best = Double.POSITIVE_INFINITY;
        Iterator<Long> candidates = DIRTY.iterator();
        while (candidates.hasNext()) {
            long key = candidates.next();
            // Coverage only increases the score. Defer checking a losing group until it
            // can actually win, preserving equal-distance order and rechecking on demand.
            if (distance(key, camera) >= best) continue;
            double d = groupScore(key, camera, null);
            if (d >= 1e18) {
                candidates.remove();
                if (VERSIONS.containsKey(key)) WAITING_ROOM.add(key);
                else WAITING_ROOM.remove(key);
                continue;
            }
            if (d < best) { best = d; nearest = key; }
        }
        if (!Double.isFinite(best)) return;
        Long version = VERSIONS.get(nearest);
        if (version == null) {
            forgetGroup(nearest);
            return;
        }
        DhGroundObjectChunk[] chunks = members(nearest);
        if (!DhGroundObjectMaterials.prepare(chunks)) return;
        DhGroundObjectJob job = new DhGroundObjectJob(generation, nearest, version, chunks);
        job.materials = DhGroundObjectMaterials.snapshot();
        job.sources = new byte[job.chunks.length];
        for (int i = 0; i < job.chunks.length; i++) if (job.chunks[i] != null)
            job.sources[i] = AUTHORITATIVE.contains(job.chunks[i].key()) ? DhGroundObjectProof.SERVER : DhGroundObjectProof.DH;
        if (worker == null) worker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1), task -> {
                    Thread thread = new Thread(task, "radaraddon-far-objects");
                    thread.setDaemon(true); thread.setPriority(Thread.NORM_PRIORITY - 1); return thread;
                });
        FIRST.begin(nearest, job.version, !LIVE.containsKey(nearest));
        boolean compact = DhGroundObjectQuadGpu.available();
        var pages = baked;
        busy = true;
        try {
            worker.execute(() -> {
                try { job.built = compact
                        ? DhGroundObjectQuads.build(job, () -> generation != job.generation, pages)
                        : DhGroundObjectMeshBuild.build(job.generation, job.group, job.version, job.chunks,
                        () -> generation != job.generation, job.materials, job.sources); }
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
        return epoch == generation && FIRST.current(group, version, VERSIONS.get(group));
    }

    private static void takeCompleted() {
        DhGroundObjectJob job;
        synchronized (GATE) { job = completed; completed = null; }
        if (job == null) return;
        if (!current(job.generation, job.group, job.version)
                || (job.failure != null && !java.util.Objects.equals(VERSIONS.get(job.group), job.version))) {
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
        DhGroundDhCoverageTexture.invalidatePair();
        if (!enabled(Minecraft.getInstance())) return false;
        // Each caller still consumes only one of FarMesh's four global slots, irrespective of detail layer.
        for (int tries = 0; tries < 4; tries++) {
            int lane = uploadLane++ & 3;
            if (lane == 0) { if (uploadFineStep()) return true; continue; }
            long started = System.nanoTime();
            try {
                if (lane == 3) {
                    if (DhGroundObjectRoofs.upload()) return true;
                } else if (lane == 1 ? DhGroundObjectCoarse.uploadStep() : DhGroundObjectShadows.uploadStep()) return true;
            } finally { DhGroundFrameClock.sub(DhGroundFrameClock.UPLOAD, System.nanoTime() - started); }
        }
        return false;
    }
    private static boolean uploadFineStep() {
        if (uploadBlocked || !enabled(Minecraft.getInstance())) return false;
        long started = System.nanoTime();
        try {
            if (staging == null) {
                DhGroundObjectBuilt candidate = ready;
                if (candidate == null) return false;
                if (!current(candidate.generation, candidate.group, candidate.version)) { ready = null; candidate.release(); cancelled++; return true; }
                if (!DhGroundObjectCoarse.prepareFine(candidate.chunks)) return false;
                ready = null;
                if (!makeRoom(candidate)) {
                    candidate.release(); DhGroundObjectCoarse.releaseFine(candidate.chunks);
                    if (java.util.Objects.equals(VERSIONS.get(candidate.group), candidate.version)) {
                        DIRTY.remove(candidate.group); WAITING_ROOM.add(candidate.group);
                    }
                    return true;
                }
                staging = new DhGroundObjectUpload(candidate);
            }
            DhGroundObjectUpload upload = staging;
            if (!current(upload.built.generation, upload.built.group, upload.built.version)) { abortStaging(); cancelled++; return true; }
            if (upload.next < upload.built.parts.size()) {
                DhGroundObjectBufferPart part = upload.built.parts.get(upload.next);
                if (part.packed != null) {
                    try {
                        FarObjectUploadErrors.before("quads");
                        var packed = DhGroundObjectQuadGpu.upload(part.packed);
                        upload.parts.add(new DhGroundObjectGpuPart(null, part.bounds, part.water, part.bytes, packed));
                        upload.uploadedBytes += part.bytes;
                        upload.next++;
                        DhGroundFrameClock.uploaded(part.bytes);
                    } catch (RuntimeException failure) {
                        DhGroundObjectQuadGpu.disable(failure);
                        abortStaging(); // DIRTY remains set, rebuild on the legacy path.
                        return true;
                    }
                } else {
                    VertexBuffer buffer = null;
                    boolean entered = false, succeeded = false;
                    try {
                        FarObjectUploadErrors.before("fine");
                        buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                        buffer.bind();
                        entered = true;
                        buffer.upload(part.rendered);
                        succeeded = true;
                        part.rendered = null; // Successful vanilla upload consumes this CPU result.
                        DhGroundObjectMeshBuild.recycle(part.builder);
                        int error = org.lwjgl.opengl.GL11.glGetError();
                        if (error != org.lwjgl.opengl.GL11.GL_NO_ERROR) {
                            // A consumed buffer cannot be retried. Isolate a rejected group until its
                            // content changes. Consecutive driver failures still trip the global guard.
                            if (error == org.lwjgl.opengl.GL11.GL_INVALID_OPERATION && ++invalidUploads < 3)
                                DIRTY.remove(upload.built.group);
                            else uploadBlocked = true;
                            throw new IllegalStateException("Object buffer upload GL error " + error + " group=" + upload.built.group
                                    + " blocked=" + uploadBlocked);
                        }
                        invalidUploads = 0;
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
            }
            if (upload.next == upload.built.parts.size()) {
                if (!canRetire(LIVE.get(upload.built.group), upload.built)) {
                    long group = upload.built.group;
                    abortStaging(); DIRTY.remove(group); WAITING_ROOM.add(group); return true;
                }
                DhGroundObjectLive replacement = new DhGroundObjectLive(upload.built.group, upload.built.chunks,
                        upload.parts, upload.uploadedBytes, upload.built.surfaceChunks, upload.built.proof);
                DhGroundObjectLive old = LIVE.put(replacement.group, replacement);
                gpuBytes += replacement.bytes;
                if (old != null) retire(old);
                finishBuild(replacement.group, upload.built.version, replacement.chunks.length == 0);
                staging = null;
                if ((old != null && replacement.bytes < old.bytes) || replacement.chunks.length == 0) {
                    // Actual committed capacity was released. Wake cached candidates even while the camera is stationary;
                    // do not do this while evicting for an incoming group, which would thrash the same VICTIMS.
                    wakeWaiting();
                }
                committed++;
            }
            return true;
        } finally { DhGroundFrameClock.sub(DhGroundFrameClock.UPLOAD, System.nanoTime() - started); }
    }

    /** One gate protects capacity victims, omitted members, and newly masked authoritative parent members. */
    private static boolean canRetire(DhGroundObjectLive previous, DhGroundObjectBuilt replacement) {
        if (replacement != null) for (long key : replacement.chunks) {
            boolean alreadyFine = false;
            if (previous != null) for (long old : previous.chunks) if (old == key) { alreadyFine = true; break; }
            if (!alreadyFine && !DhGroundObjectCoarse.allowsFine(key, replacement.proof)) return false;
        }
        if (previous == null) return true;
        for (long key : previous.chunks) {
            boolean retained = false;
            if (replacement != null) for (long next : replacement.chunks) if (next == key) { retained = true; break; }
            if (retained) {
                if (!replacement.proof.replaces(previous.proof, key)) return false;
            } else if (!DhGroundObjectCoarse.committedReplacement(key, previous.proof, camera)) return false;
        }
        return true;
    }
    private static void finishBuild(long group, long version, boolean empty) {
        if (empty) LIVE.remove(group);
        // A first page can finish after new chunks arrive. Even an empty old page
        // must leave the newer revision queued for the next build.
        if (!FIRST.complete(group, version, VERSIONS.get(group))) return;
        if (empty) forgetGroup(group);
        else {
            DIRTY.remove(group);
            WAITING_ROOM.remove(group);
        }
    }

    /** A real committed parent can unblock deferred candidates without a new packet or camera movement. */
    static void parentCommitted() {
        wakeWaiting();
    }
    /** Every wake source must preserve LIVE-only groups whose CPU samples have already been evicted. */
    private static void wakeWaiting() {
        for (long key : WAITING_ROOM) {
            if (VERSIONS.containsKey(key) && (hasMembers(key) || LIVE.containsKey(key))) DIRTY.add(key);
        }
        WAITING_ROOM.clear();
    }
    private static boolean makeRoom(DhGroundObjectBuilt candidate) {
        if (!canRetire(LIVE.get(candidate.group), candidate)) return false;
        while (gpuBytes + candidate.bytes > MAX_GPU_BYTES || (!LIVE.containsKey(candidate.group) && LIVE.size() >= MAX_GROUPS)) {
            DhGroundObjectLive victim = null;
            double farthest = groupScore(candidate.group, camera, candidate.chunks);
            for (DhGroundObjectLive shown : LIVE.values()) {
                if (shown.group == candidate.group || !canRetire(shown, null)) continue;
                double d = groupScore(shown.group, camera, shown.chunks);
                if (d >= farthest) { farthest = d; victim = shown; }
            }
            if (victim == null) return false;
            LIVE.remove(victim.group); retire(victim); evicted++;
            afterEviction(victim.group);
        }
        return true;
    }

    private static void abortStaging() {
        DhGroundObjectUpload abandoned = staging;
        staging = null;
        if (abandoned == null) return;
        for (DhGroundObjectGpuPart part : abandoned.parts) close(part);
        abandoned.built.release();
        DhGroundObjectCoarse.releaseFine(abandoned.built.chunks);
    }

    /** Same prepared set is used by the ownership atlas and the subsequent object draw. */
    static int prepareCoverage(Vec3 cam) { return prepareCoverage(cam, DhGroundDhCoverageAtlas.MAX_RECTANGLES); }
    static int prepareCoverage(Vec3 cam, int capacity) {
        DRAW.clear(); DhGroundObjectCoarse.clearPrepared(); DhGroundObjectRoofs.clearPrepared(); coverageCount = 0;
        Minecraft mc = Minecraft.getInstance();
        if (!enabled(mc) || mc.level != world || currentConnection(mc) != connection) return 0;
        int reach = DhGroundConfig.meshObjectsRadius();
        for (DhGroundObjectLive shown : LIVE.values()) {
            if (!nearGroup(shown.group, cam, reach)) continue;
            DRAW.add(shown); coverageCount += shown.chunks.length;
        }
        int coarse = DhGroundObjectCoarse.prepareCoverage(cam);
        coverageCount += DhGroundObjectRoofs.prepare(cam, reach, LIVE, capacity - coverageCount - coarse);
        return coverageCount + coarse;
    }

    static int fineCoverageCount() { return coverageCount; }

    static void copyCoverage(int[] target, int offset) {
        for (DhGroundObjectLive shown : DRAW) for (long key : shown.chunks) {
            target[offset++] = DhGroundObjectChunk.x(key) * 16;
            target[offset++] = DhGroundObjectChunk.z(key) * 16;
            target[offset++] = 16;
        }
        offset = DhGroundObjectRoofs.copy(target, offset);
        DhGroundObjectCoarse.copyCoverage(target, offset);
    }

    static int draw(ShaderInstance shader, Matrix4f view, Matrix4f projection, Vec3 cam,
            boolean afterPack, boolean waterPass, boolean compositePass, float curve, float curveFrom) {
        int calls = 0;
        DhGroundObjectBatch.begin(compositePass, afterPack);
        shader.safeGetUniform("FarObject").set(1f);
        shader.safeGetUniform("FarObjectLod").set(0f);
        try {
            for (int groupIndex = 0; groupIndex < DRAW.size(); groupIndex++) {
                DhGroundObjectLive shown = DRAW.get(groupIndex);
                if (groupScore(shown.group, cam, shown.chunks) >= 1e18) continue;
                float x = (float) (DhGroundObjectChunk.x(shown.group) * 64.0 - cam.x);
                float z = (float) (DhGroundObjectChunk.z(shown.group) * 64.0 - cam.z);
                Matrix4f mv = MV.set(view).translate(x, (float) -cam.y, z);
                FRUSTUM.set(CLIP.set(projection).mul(mv), false);
                shader.safeGetUniform("FarOrigin").set(x, (float) -cam.y, z);
                for (int i = 0; i < shown.parts.size(); i++) {
                    DhGroundObjectGpuPart part = shown.parts.get(i);
                    if (compositePass && (part.packed() != null
                            ? !(waterPass ? part.packed().water : part.packed().solid) : part.water() != waterPass)) continue;
                    if (!afterPack && part.bounds() != null && !part.bounds().visible(FRUSTUM, x, z, curve, curveFrom)) continue;
                    if (part.packed() != null) {
                        DhGroundObjectBatch.draw(part.packed(), mv, projection, shader, afterPack, false);
                        calls++;
                        continue;
                    }
                    DhGroundObjectBatch.flush();
                    part.buffer().bind();
                    if (afterPack) DhGroundMeshAfterPack.draw(part.buffer(), mv, projection, shader);
                    else part.buffer().drawWithShader(mv, projection, shader);
                    calls++;
                }
            }
            DhGroundObjectBatch.flush();
            calls += DhGroundObjectRoofs.draw(shader, view, projection, cam, afterPack, waterPass, compositePass, curve, curveFrom);
            DhGroundObjectBatch.flush();
            calls += DhGroundObjectCoarse.draw(shader, view, projection, cam, afterPack, waterPass, compositePass, curve, curveFrom);
        } finally {
            DhGroundObjectBatch.flush();
            shader.safeGetUniform("FarObjectLod").set(0f);
            shader.safeGetUniform("FarObject").set(0f);
            VertexBuffer.unbind();
        }
        lastDraws = calls; drawn += calls;
        return calls;
    }

    static DhGroundObjectChunk cachedSnapshot(int x, int z) { return CACHE.get(DhGroundObjectChunk.key(x, z)); }
    static boolean fullyDetailed(long key) {
        var live = LIVE.get(key);
        return live != null && live.chunks.length == 16;
    }
    static boolean hasFineInPage(long page) {
        for (long key : LIVE.keySet()) if (Math.floorDiv(DhGroundObjectChunk.x(key), 4) == DhGroundObjectChunk.x(page)
                && Math.floorDiv(DhGroundObjectChunk.z(key), 4) == DhGroundObjectChunk.z(page)) return true;
        return false;
    }
    static void close(DhGroundObjectGpuPart part) {
        if (part.packed() != null) part.packed().close();
        else close(part.buffer());
    }
    private static void close(VertexBuffer buffer) {
        try { buffer.close(); }
        catch (RuntimeException failure) {
            if (++failed == 1) RadarAddonMod.LOGGER.warn("[DhGround] Object buffer retirement failed", failure);
        }
    }
    private static void retire(DhGroundObjectLive shown) {
        DhGroundObjectCoarse.releaseFine(shown.chunks);
        gpuBytes -= shown.bytes;
        for (DhGroundObjectGpuPart part : shown.parts) close(part);
    }

    private static void clearData() {
        DhGroundDhCoverageTexture.invalidatePair();
        clearIncoming();
        previousFrame = previousWork = heldTicks = 0;
        sampleTick = aheadSamples = worstMissing = worstCached = worstTotal = 0;
        VICTIMS.clear();
        tracking = memoryHeld = false;
        FLIGHT.position(0, 0, false);
        AIR.clear(); previews = 0; DhGroundObjectAirBridge.clear();
        lastPrune=null;
        synchronized (GATE) {
            generation++;
            if (completed != null && completed.built != null) completed.built.release();
            completed = null; busy = false;
            if (worker != null) worker.getQueue().clear();
        }
        if (ready != null) { ready.release(); ready = null; }
        abortStaging();
        for (DhGroundObjectLive shown : LIVE.values()) retire(shown);
        DhGroundObjectDhSource.clear(); DhGroundObjectCoarse.clear(); DhGroundObjectShadows.clear(); DhGroundObjectMaterials.reset();
        baked = new DhGroundObjectPageCache();
        DhGroundObjectQuadGpu.reset();
        FIRST.clear();
        CACHE.clear(); AUTHORITATIVE.clear(); FINE_REJECTED.clear(); VERSIONS.clear(); DIRTY.clear(); WAITING_ROOM.clear(); HIDDEN_MISSING.clear(); LIVE.clear(); DRAW.clear();
        cpuBytes = gpuBytes = 0; coverageCount = 0; uploadLane = invalidUploads = 0; uploadBlocked = false;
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
        if (Minecraft.getInstance().level != world) DhGroundObjectAirBridge.detach();
        airReady = false;
        world = null; connection = null; sessionEpoch = -1;
        demandEnabled = false; heartbeat = 0;
    }

    static String status() {
        var pages = baked;
        return "; observed objects " + (DhGroundConfig.meshObjects() ? "on" : "off") + " chunks " + CACHE.size()
                + "/" + MAX_CHUNKS + " live groups " + LIVE.size() + "/" + MAX_GROUPS + " drawn parts " + lastDraws
                + " CPU/GPU MiB " + (cpuBytes / 1048576.0) + "/" + (gpuBytes / 1048576.0)
                + " received " + received + " committed " + committed + " stale " + stale + " evicted " + evicted
                + " failed " + failed + " cancelled " + cancelled + " draws " + drawn
                + " pending " + DIRTY.size() + " waiting for residency " + WAITING_ROOM.size()
                + (uploadBlocked ? " upload quarantined until reset" : "")
                + (pages == null ? " quadCache=paused" : pages.status()) + "; " + DhGroundObjectCoarse.status() + "; " + DhGroundObjectMaterials.status()
                + "; " + DhGroundObjectShadows.status() + "; " + DhGroundObjectDhSource.status() + DhGroundObjectAirBridge.status();
    }
}
